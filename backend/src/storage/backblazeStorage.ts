import { Env } from '../config/env';
import { ApiError } from '../middleware/errorHandler';
import { createSupabaseStorage, resolveStorageBucket, StorageClient } from './supabaseStorage';

export const B2_BUCKET_PREFIX = 'b2:';
const B2_AUTH_ENDPOINT = 'https://api.backblazeb2.com/b2api/v3/b2_authorize_account';
const B2_AUTH_CACHE_TTL_MS = 12 * 60 * 60 * 1000;
const B2_MAX_SIGNED_URL_TTL_SECONDS = 604800; // 7 days (Backblaze B2 maximum)

export type BackblazeEnvFields = Pick<
  Env,
  'B2_KEY_ID' | 'B2_APPLICATION_KEY' | 'B2_BUCKET_NAME' | 'B2_BUCKET_ID'
>;

export function isBackblazeConfigured(
  env: Pick<Env, 'B2_KEY_ID' | 'B2_APPLICATION_KEY' | 'B2_BUCKET_NAME'>
): boolean {
  return Boolean(
    env.B2_KEY_ID?.trim() &&
      env.B2_APPLICATION_KEY?.trim() &&
      env.B2_BUCKET_NAME?.trim()
  );
}

export function isB2BucketTag(bucket: string): boolean {
  return bucket.startsWith(B2_BUCKET_PREFIX);
}

export function formatB2BucketTag(bucketName: string): string {
  return `${B2_BUCKET_PREFIX}${bucketName.trim()}`;
}

export function stripB2BucketPrefix(bucketOrTag: string): string {
  return isB2BucketTag(bucketOrTag)
    ? bucketOrTag.slice(B2_BUCKET_PREFIX.length).trim()
    : bucketOrTag.trim();
}

/**
 * Resolves the storage bucket identifier for NEW media uploads.
 * When Backblaze B2 secrets are configured, new uploads are tagged with `b2:<bucketName>`
 * so existing Supabase Storage rows keep reading/deleting cleanly with zero DB migration.
 */
export function resolveActiveStorageBucket(
  env: Pick<Env, 'SUPABASE_STORAGE_BUCKET' | 'B2_KEY_ID' | 'B2_APPLICATION_KEY' | 'B2_BUCKET_NAME'>
): string {
  if (isBackblazeConfigured(env)) {
    return formatB2BucketTag(env.B2_BUCKET_NAME!);
  }
  return resolveStorageBucket(env);
}

export function normalizeB2ObjectPath(objectPath: string): string {
  const segments = objectPath.split('/').filter((seg) => seg.length > 0);
  if (segments.length === 0) {
    throw new ApiError(400, 'invalid_storage_path', 'Storage object path cannot be empty.');
  }
  for (const seg of segments) {
    if (seg === '.' || seg === '..') {
      throw new ApiError(400, 'invalid_storage_path', 'Storage object path contains invalid segment.');
    }
  }
  return segments.join('/');
}

export function encodeB2Path(objectPath: string): string {
  const normalized = normalizeB2ObjectPath(objectPath);
  return normalized
    .split('/')
    .map((seg) => encodeURIComponent(seg))
    .join('/');
}

async function computeSha1Hex(bytes: ArrayBuffer): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-1', bytes);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

interface B2AuthSession {
  accountId: string;
  authorizationToken: string;
  apiUrl: string;
  downloadUrl: string;
  defaultBucketId: string | null;
  fetchedAtMs: number;
}

interface B2AuthorizeResponse {
  accountId?: string;
  authorizationToken?: string;
  apiUrl?: string;
  downloadUrl?: string;
  allowed?: {
    bucketId?: string | null;
    bucketName?: string | null;
  };
  apiInfo?: {
    storageApi?: {
      apiUrl?: string;
      downloadUrl?: string;
      bucketId?: string | null;
      bucketName?: string | null;
    };
  };
}

interface B2ListBucketsResponse {
  buckets?: Array<{
    bucketId?: string;
    bucketName?: string;
  }>;
}

interface B2GetUploadUrlResponse {
  bucketId?: string;
  uploadUrl?: string;
  authorizationToken?: string;
}

interface B2DownloadAuthResponse {
  authorizationToken?: string;
}

interface B2ListFileVersionsResponse {
  files?: Array<{
    fileId?: string;
    fileName?: string;
    contentLength?: number;
  }>;
  nextFileName?: string | null;
  nextFileId?: string | null;
}

export interface B2DirectUploadTarget {
  uploadUrl: string;
  authorizationToken: string;
  encodedFileName: string;
}

const authCache = new Map<string, B2AuthSession>();
const bucketIdCache = new Map<string, string>();

export function resetB2AuthCacheForTests(): void {
  authCache.clear();
  bucketIdCache.clear();
}

/**
 * Private-bucket Backblaze B2 Native API (b2api/v3) client using Web Standard fetch & crypto.
 * Requires zero external npm packages and runs natively on Cloudflare Workers.
 */
export class BackblazeB2StorageClient implements StorageClient {
  private readonly keyId: string;
  private readonly applicationKey: string;
  private readonly defaultBucketName: string;
  private readonly configuredBucketId: string | null;
  private readonly cacheKey: string;

  constructor(options: {
    keyId: string;
    applicationKey: string;
    bucketName: string;
    bucketId?: string | null;
  }) {
    this.keyId = options.keyId.trim();
    this.applicationKey = options.applicationKey.trim();
    this.defaultBucketName = options.bucketName.trim();
    this.configuredBucketId = options.bucketId?.trim() || null;

    if (!this.keyId || !this.applicationKey || !this.defaultBucketName) {
      throw new Error('B2_KEY_ID, B2_APPLICATION_KEY, and B2_BUCKET_NAME are required for Backblaze B2.');
    }
    this.cacheKey = `${this.keyId}:${this.defaultBucketName}`;
  }

  private async authorize(forceRefresh = false): Promise<B2AuthSession> {
    const cached = authCache.get(this.cacheKey);
    if (!forceRefresh && cached && Date.now() - cached.fetchedAtMs < B2_AUTH_CACHE_TTL_MS) {
      return cached;
    }

    const credentials = btoa(`${this.keyId}:${this.applicationKey}`);
    const res = await fetch(B2_AUTH_ENDPOINT, {
      method: 'GET',
      headers: {
        Authorization: `Basic ${credentials}`,
      },
    });

    if (!res.ok) {
      const detail = await res.text().catch(() => '');
      if (res.status === 401 || res.status === 403) {
        throw new ApiError(
          502,
          'storage_permission_denied',
          'Backblaze B2 rejected application key credentials.'
        );
      }
      throw new ApiError(
        502,
        'storage_auth_failed',
        `Backblaze B2 authorization failed (${res.status}): ${detail.slice(0, 140)}`
      );
    }

    const payload = (await res.json()) as B2AuthorizeResponse;
    const storageApi = payload.apiInfo?.storageApi;
    const apiUrl = (storageApi?.apiUrl ?? payload.apiUrl ?? '').replace(/\/+$/, '');
    const downloadUrl = (storageApi?.downloadUrl ?? payload.downloadUrl ?? '').replace(/\/+$/, '');
    const accountId = payload.accountId?.trim() ?? '';
    const authorizationToken = payload.authorizationToken?.trim() ?? '';
    const allowedBucketId = storageApi?.bucketId ?? payload.allowed?.bucketId ?? null;

    if (!apiUrl || !downloadUrl || !accountId || !authorizationToken) {
      throw new ApiError(502, 'storage_auth_failed', 'Backblaze B2 authorization response was incomplete.');
    }

    const session: B2AuthSession = {
      accountId,
      authorizationToken,
      apiUrl,
      downloadUrl,
      defaultBucketId: this.configuredBucketId ?? (allowedBucketId?.trim() || null),
      fetchedAtMs: Date.now(),
    };
    authCache.set(this.cacheKey, session);
    if (session.defaultBucketId) {
      bucketIdCache.set(`${this.cacheKey}:${this.defaultBucketName}`, session.defaultBucketId);
    }
    return session;
  }

  private async resolveBucketId(session: B2AuthSession, bucketName: string): Promise<string> {
    const cleanName = stripB2BucketPrefix(bucketName) || this.defaultBucketName;
    const bucketCacheKey = `${this.cacheKey}:${cleanName}`;
    const cachedId = bucketIdCache.get(bucketCacheKey);
    if (cachedId) return cachedId;

    if (cleanName === this.defaultBucketName && session.defaultBucketId) {
      bucketIdCache.set(bucketCacheKey, session.defaultBucketId);
      return session.defaultBucketId;
    }

    const res = await fetch(`${session.apiUrl}/b2api/v3/b2_list_buckets`, {
      method: 'POST',
      headers: {
        Authorization: session.authorizationToken,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        accountId: session.accountId,
        bucketName: cleanName,
      }),
    });

    if (!res.ok) {
      const detail = await res.text().catch(() => '');
      if (res.status === 401 || res.status === 403) {
        throw new ApiError(
          502,
          'storage_permission_denied',
          `Backblaze B2 key lacks permission to look up bucket "${cleanName}". Set B2_BUCKET_ID if using a restricted key.`
        );
      }
      throw new ApiError(
        502,
        'storage_bucket_missing',
        `Backblaze B2 bucket lookup failed (${res.status}): ${detail.slice(0, 140)}`
      );
    }

    const data = (await res.json()) as B2ListBucketsResponse;
    const matched = data.buckets?.find((b) => b.bucketName === cleanName && b.bucketId)?.bucketId;
    if (!matched) {
      throw new ApiError(502, 'storage_bucket_missing', `Backblaze B2 bucket "${cleanName}" was not found.`);
    }
    bucketIdCache.set(bucketCacheKey, matched);
    return matched;
  }

  private async requestUploadUrl(session: B2AuthSession, bucketId: string): Promise<{
    uploadUrl: string;
    authorizationToken: string;
  }> {
    const res = await fetch(`${session.apiUrl}/b2api/v3/b2_get_upload_url`, {
      method: 'POST',
      headers: {
        Authorization: session.authorizationToken,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ bucketId }),
    });

    if (res.status === 401) {
      throw new Error('B2_TOKEN_EXPIRED');
    }

    if (!res.ok) {
      const detail = await res.text().catch(() => '');
      if (res.status === 403) {
        throw new ApiError(502, 'storage_permission_denied', 'Backblaze B2 rejected upload URL permission.');
      }
      throw new ApiError(
        502,
        'storage_upload_failed',
        `Backblaze B2 get_upload_url failed (${res.status}): ${detail.slice(0, 140)}`
      );
    }

    const data = (await res.json()) as B2GetUploadUrlResponse;
    if (!data.uploadUrl || !data.authorizationToken) {
      throw new ApiError(502, 'storage_upload_failed', 'Backblaze B2 upload URL response was incomplete.');
    }
    return {
      uploadUrl: data.uploadUrl,
      authorizationToken: data.authorizationToken,
    };
  }

  /**
   * Issues a temporary Backblaze B2 upload target so Android can stream large APK/files
   * directly to B2 without hitting Cloudflare Worker memory or HTTP body size limits.
   */
  async getUploadTarget(bucket: string, objectPath: string): Promise<B2DirectUploadTarget> {
    const encodedFileName = encodeB2Path(objectPath);
    for (let attempt = 0; attempt < 2; attempt++) {
      const session = await this.authorize(attempt > 0);
      const bucketId = await this.resolveBucketId(session, bucket);
      try {
        const target = await this.requestUploadUrl(session, bucketId);
        return {
          uploadUrl: target.uploadUrl,
          authorizationToken: target.authorizationToken,
          encodedFileName,
        };
      } catch (err) {
        if (err instanceof Error && err.message === 'B2_TOKEN_EXPIRED' && attempt === 0) {
          continue;
        }
        throw err;
      }
    }
    throw new ApiError(502, 'storage_upload_failed', 'Backblaze B2 upload URL request failed.');
  }

  /**
   * Verifies that a direct-uploaded file exists in B2 and returns its recorded byte length.
   */
  async verifyUploadedObject(
    bucket: string,
    objectPath: string
  ): Promise<{ exists: boolean; sizeBytes: number }> {
    const normalizedPath = normalizeB2ObjectPath(objectPath);
    for (let attempt = 0; attempt < 2; attempt++) {
      const session = await this.authorize(attempt > 0);
      const bucketId = await this.resolveBucketId(session, bucket);
      const res = await fetch(`${session.apiUrl}/b2api/v3/b2_list_file_versions`, {
        method: 'POST',
        headers: {
          Authorization: session.authorizationToken,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          bucketId,
          startFileName: normalizedPath,
          prefix: normalizedPath,
          maxFileCount: 5,
        }),
      });
      if (res.status === 401 && attempt === 0) {
        continue;
      }
      if (!res.ok) {
        throw new ApiError(502, 'storage_upload_failed', `Backblaze B2 verification failed (${res.status}).`);
      }
      const data = (await res.json()) as B2ListFileVersionsResponse;
      const exact = (data.files ?? []).find((f) => f.fileName === normalizedPath && f.fileId);
      if (!exact) {
        return { exists: false, sizeBytes: 0 };
      }
      return {
        exists: true,
        sizeBytes: Number.isFinite(exact.contentLength) ? Number(exact.contentLength) : 0,
      };
    }
    return { exists: false, sizeBytes: 0 };
  }

  async uploadObject(
    bucket: string,
    objectPath: string,
    bytes: ArrayBuffer,
    mimeType: string
  ): Promise<void> {
    const encodedName = encodeB2Path(objectPath);
    const sha1Hex = await computeSha1Hex(bytes);
    const contentType = mimeType.trim() || 'b2/x-auto';

    let lastStatus = 0;
    let lastDetail = '';

    for (let attempt = 0; attempt < 2; attempt++) {
      const session = await this.authorize(attempt > 0);
      const bucketId = await this.resolveBucketId(session, bucket);

      let uploadTarget: { uploadUrl: string; authorizationToken: string };
      try {
        uploadTarget = await this.requestUploadUrl(session, bucketId);
      } catch (err) {
        if (err instanceof Error && err.message === 'B2_TOKEN_EXPIRED' && attempt === 0) {
          continue;
        }
        throw err;
      }

      const uploadRes = await fetch(uploadTarget.uploadUrl, {
        method: 'POST',
        headers: {
          Authorization: uploadTarget.authorizationToken,
          'X-Bz-File-Name': encodedName,
          'Content-Type': contentType,
          'Content-Length': String(bytes.byteLength),
          'X-Bz-Content-Sha1': sha1Hex,
        },
        body: bytes,
      });

      if (uploadRes.ok) {
        return;
      }

      lastStatus = uploadRes.status;
      lastDetail = await uploadRes.text().catch(() => '');

      // Per Backblaze B2 spec, retry once with a fresh upload URL on 401/500/503.
      if ((uploadRes.status === 401 || uploadRes.status === 500 || uploadRes.status === 503) && attempt === 0) {
        continue;
      }
      break;
    }

    if (lastStatus === 401 || lastStatus === 403) {
      throw new ApiError(502, 'storage_permission_denied', 'Backblaze B2 rejected file upload credentials.');
    }
    if (lastStatus === 404) {
      throw new ApiError(502, 'storage_bucket_missing', 'Backblaze B2 bucket was not found.');
    }
    if (lastStatus === 413) {
      throw new ApiError(413, 'media_too_large', 'Uploaded file exceeds storage bucket limit.');
    }
    throw new ApiError(
      502,
      'storage_upload_failed',
      `Backblaze B2 upload failed (${lastStatus}): ${lastDetail.slice(0, 140)}`
    );
  }

  async createSignedUrl(
    bucket: string,
    objectPath: string,
    expiresInSeconds: number
  ): Promise<string> {
    const cleanBucket = stripB2BucketPrefix(bucket) || this.defaultBucketName;
    const normalizedPath = normalizeB2ObjectPath(objectPath);
    const encodedPath = encodeB2Path(normalizedPath);
    const validDurationInSeconds = Math.min(
      Math.max(Math.trunc(expiresInSeconds), 1),
      B2_MAX_SIGNED_URL_TTL_SECONDS
    );

    for (let attempt = 0; attempt < 2; attempt++) {
      const session = await this.authorize(attempt > 0);
      const bucketId = await this.resolveBucketId(session, cleanBucket);

      const res = await fetch(`${session.apiUrl}/b2api/v3/b2_get_download_authorization`, {
        method: 'POST',
        headers: {
          Authorization: session.authorizationToken,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          bucketId,
          fileNamePrefix: normalizedPath,
          validDurationInSeconds,
        }),
      });

      if (res.status === 401 && attempt === 0) {
        continue;
      }

      if (!res.ok) {
        const detail = await res.text().catch(() => '');
        if (res.status === 401 || res.status === 403) {
          throw new ApiError(502, 'storage_permission_denied', 'Backblaze B2 rejected download authorization.');
        }
        if (res.status === 404) {
          throw new ApiError(404, 'media_object_missing', 'Private media file no longer exists in storage.');
        }
        throw new ApiError(
          502,
          'storage_download_failed',
          `Backblaze B2 signed URL failed (${res.status}): ${detail.slice(0, 140)}`
        );
      }

      const data = (await res.json()) as B2DownloadAuthResponse;
      const downloadToken = data.authorizationToken?.trim();
      if (!downloadToken) {
        throw new ApiError(502, 'storage_download_failed', 'Backblaze B2 download token response was empty.');
      }

      return `${session.downloadUrl}/file/${encodeURIComponent(cleanBucket)}/${encodedPath}?Authorization=${encodeURIComponent(downloadToken)}`;
    }

    throw new ApiError(502, 'storage_download_failed', 'Backblaze B2 signed URL request failed.');
  }

  async downloadObject(
    bucket: string,
    objectPath: string,
    rangeHeader: string | null
  ): Promise<Response> {
    const cleanBucket = stripB2BucketPrefix(bucket) || this.defaultBucketName;
    const encodedPath = encodeB2Path(objectPath);

    for (let attempt = 0; attempt < 2; attempt++) {
      const session = await this.authorize(attempt > 0);
      const headers: Record<string, string> = {
        Authorization: session.authorizationToken,
      };
      if (rangeHeader) {
        headers['Range'] = rangeHeader;
      }

      const res = await fetch(
        `${session.downloadUrl}/file/${encodeURIComponent(cleanBucket)}/${encodedPath}`,
        {
          method: 'GET',
          headers,
        }
      );

      if (res.status === 401 && attempt === 0) {
        continue;
      }
      return res;
    }

    return new Response('Storage authorization expired', { status: 502 });
  }

  async deleteObjects(bucket: string, objectPaths: string[]): Promise<void> {
    if (objectPaths.length === 0) return;

    let session: B2AuthSession;
    let bucketId: string;
    try {
      session = await this.authorize(false);
      bucketId = await this.resolveBucketId(session, bucket);
    } catch {
      return;
    }

    for (const rawPath of objectPaths) {
      let normalizedPath: string;
      try {
        normalizedPath = normalizeB2ObjectPath(rawPath);
      } catch {
        continue;
      }

      try {
        let startFileName: string | null = normalizedPath;
        let startFileId: string | null = null;
        let guard = 0;

        while (startFileName === normalizedPath && guard < 10) {
          guard += 1;
          const body: Record<string, unknown> = {
            bucketId,
            startFileName,
            prefix: normalizedPath,
            maxFileCount: 100,
          };
          if (startFileId) {
            body['startFileId'] = startFileId;
          }

          let listRes = await fetch(`${session.apiUrl}/b2api/v3/b2_list_file_versions`, {
            method: 'POST',
            headers: {
              Authorization: session.authorizationToken,
              'Content-Type': 'application/json',
            },
            body: JSON.stringify(body),
          });

          if (listRes.status === 401) {
            session = await this.authorize(true);
            listRes = await fetch(`${session.apiUrl}/b2api/v3/b2_list_file_versions`, {
              method: 'POST',
              headers: {
                Authorization: session.authorizationToken,
                'Content-Type': 'application/json',
              },
              body: JSON.stringify(body),
            });
          }

          if (!listRes.ok) break;

          const data = (await listRes.json()) as B2ListFileVersionsResponse;
          const matching = (data.files ?? []).filter(
            (f) => f.fileName === normalizedPath && f.fileId
          );

          for (const version of matching) {
            await fetch(`${session.apiUrl}/b2api/v3/b2_delete_file_version`, {
              method: 'POST',
              headers: {
                Authorization: session.authorizationToken,
                'Content-Type': 'application/json',
              },
              body: JSON.stringify({
                fileId: version.fileId,
                fileName: version.fileName,
              }),
            }).catch(() => undefined);
          }

          startFileName = data.nextFileName ?? null;
          startFileId = data.nextFileId ?? null;
        }
      } catch {
        // Best-effort cleanup matching SupabaseStorageClient.deleteObjects semantics
      }
    }
  }
}

/**
 * Routes media operations per row based on `storage_bucket`:
 * - Rows prefixed with `b2:` are handled by Backblaze B2.
 * - Existing/legacy rows without `b2:` stay transparently on Supabase Storage.
 */
export class HybridStorageClient implements StorageClient {
  constructor(
    private readonly supabase: StorageClient,
    private readonly backblaze: StorageClient | null
  ) {}

  private pickClient(bucket: string): StorageClient {
    if (isB2BucketTag(bucket)) {
      if (!this.backblaze) {
        throw new ApiError(
          502,
          'storage_not_configured',
          'Backblaze B2 credentials are not configured on the server.'
        );
      }
      return this.backblaze;
    }
    return this.supabase;
  }

  uploadObject(
    bucket: string,
    objectPath: string,
    bytes: ArrayBuffer,
    mimeType: string
  ): Promise<void> {
    return this.pickClient(bucket).uploadObject(bucket, objectPath, bytes, mimeType);
  }

  createSignedUrl(
    bucket: string,
    objectPath: string,
    expiresInSeconds: number
  ): Promise<string> {
    return this.pickClient(bucket).createSignedUrl(bucket, objectPath, expiresInSeconds);
  }

  downloadObject(
    bucket: string,
    objectPath: string,
    rangeHeader: string | null
  ): Promise<Response> {
    return this.pickClient(bucket).downloadObject(bucket, objectPath, rangeHeader);
  }

  deleteObjects(bucket: string, objectPaths: string[]): Promise<void> {
    return this.pickClient(bucket).deleteObjects(bucket, objectPaths);
  }

  getDirectUploadTarget(bucket: string, objectPath: string): Promise<B2DirectUploadTarget | null> {
    if (isB2BucketTag(bucket) && this.backblaze instanceof BackblazeB2StorageClient) {
      return this.backblaze.getUploadTarget(bucket, objectPath);
    }
    return Promise.resolve(null);
  }

  verifyDirectUpload(bucket: string, objectPath: string): Promise<{ exists: boolean; sizeBytes: number } | null> {
    if (isB2BucketTag(bucket) && this.backblaze instanceof BackblazeB2StorageClient) {
      return this.backblaze.verifyUploadedObject(bucket, objectPath);
    }
    return Promise.resolve(null);
  }
}

export function createMediaStorage(
  env: Pick<Env, 'SUPABASE_URL' | 'SUPABASE_SERVICE_ROLE_KEY'> & BackblazeEnvFields
): StorageClient {
  const supabase = createSupabaseStorage(env);
  if (!isBackblazeConfigured(env)) {
    return new HybridStorageClient(supabase, null);
  }
  const backblaze = new BackblazeB2StorageClient({
    keyId: env.B2_KEY_ID!,
    applicationKey: env.B2_APPLICATION_KEY!,
    bucketName: env.B2_BUCKET_NAME!,
    bucketId: env.B2_BUCKET_ID,
  });
  return new HybridStorageClient(supabase, backblaze);
}
