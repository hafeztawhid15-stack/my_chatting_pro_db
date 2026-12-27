import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  BackblazeB2StorageClient,
  encodeB2Path,
  HybridStorageClient,
  isBackblazeConfigured,
  resetB2AuthCacheForTests,
  resolveActiveStorageBucket,
} from '../src/storage/backblazeStorage';
import type { StorageClient } from '../src/storage/supabaseStorage';

afterEach(() => {
  resetB2AuthCacheForTests();
  vi.restoreAllMocks();
});

describe('Backblaze B2 Storage & Hybrid Routing', () => {
  it('detects Backblaze B2 configuration and tags active upload bucket', () => {
    expect(
      isBackblazeConfigured({
        B2_KEY_ID: '',
        B2_APPLICATION_KEY: 'app-key',
        B2_BUCKET_NAME: 'my-bucket',
      })
    ).toBe(false);

    expect(
      resolveActiveStorageBucket({
        SUPABASE_STORAGE_BUCKET: 'my-chatting-pro-media',
      })
    ).toBe('my-chatting-pro-media');

    const env = {
      SUPABASE_STORAGE_BUCKET: 'my-chatting-pro-media',
      B2_KEY_ID: 'key-id-123',
      B2_APPLICATION_KEY: 'app-key-secret',
      B2_BUCKET_NAME: 'my-chatting-pro-b2',
    };
    expect(isBackblazeConfigured(env)).toBe(true);
    expect(resolveActiveStorageBucket(env)).toBe('b2:my-chatting-pro-b2');
  });

  it('encodes B2 paths safely and rejects traversal segments', () => {
    expect(encodeB2Path('conversations/c1/images/my photo.jpg')).toBe(
      'conversations/c1/images/my%20photo.jpg'
    );
    expect(() => encodeB2Path('conversations/../secret.txt')).toThrow(/invalid segment/i);
  });

  it('uploads, signs URLs, streams Range requests, and deletes exact versions via Backblaze B2 API v3', async () => {
    const calls: Array<{ url: string; method: string; headers: Headers; body: unknown }> = [];

    const mockFetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url =
        typeof input === 'string'
          ? input
          : input instanceof URL
            ? input.toString()
            : input.url;
      const method = init?.method ?? 'GET';
      const headers = new Headers(init?.headers);
      calls.push({ url, method, headers, body: init?.body });

      if (url.endsWith('/b2api/v3/b2_authorize_account')) {
        return new Response(
          JSON.stringify({
            accountId: 'acc-1',
            authorizationToken: 'auth-tok-1',
            apiInfo: {
              storageApi: {
                apiUrl: 'https://api005.backblazeb2.com',
                downloadUrl: 'https://f005.backblazeb2.com',
                bucketId: 'bucket-id-1',
                bucketName: 'my-chatting-pro-b2',
              },
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } }
        );
      }

      if (url.endsWith('/b2api/v3/b2_get_upload_url')) {
        return new Response(
          JSON.stringify({
            bucketId: 'bucket-id-1',
            uploadUrl: 'https://pod-005.backblazeb2.com/b2api/v3/b2_upload_file/bucket-id-1/upload-1',
            authorizationToken: 'upload-tok-1',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } }
        );
      }

      if (url.includes('/b2_upload_file/')) {
        return new Response(JSON.stringify({ fileId: 'file-v1' }), { status: 200 });
      }

      if (url.endsWith('/b2api/v3/b2_get_download_authorization')) {
        return new Response(
          JSON.stringify({ authorizationToken: 'dl-tok-xyz' }),
          { status: 200, headers: { 'Content-Type': 'application/json' } }
        );
      }

      if (url.includes('/file/my-chatting-pro-b2/')) {
        return new Response('part', {
          status: 206,
          headers: {
            'Content-Range': 'bytes 0-3/10',
            'Content-Length': '4',
          },
        });
      }

      if (url.endsWith('/b2api/v3/b2_list_file_versions')) {
        return new Response(
          JSON.stringify({
            files: [
              { fileId: 'fid-exact', fileName: 'conversations/c1/videos/v1.mp4' },
              { fileId: 'fid-other', fileName: 'conversations/c1/videos/v1.mp4.bak' },
            ],
            nextFileName: null,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } }
        );
      }

      if (url.endsWith('/b2api/v3/b2_delete_file_version')) {
        return new Response(JSON.stringify({ fileId: 'fid-exact' }), { status: 200 });
      }

      return new Response('not found', { status: 404 });
    });

    vi.stubGlobal('fetch', mockFetch);

    const client = new BackblazeB2StorageClient({
      keyId: 'key-1',
      applicationKey: 'secret-1',
      bucketName: 'my-chatting-pro-b2',
    });

    const bytes = new Uint8Array(new TextEncoder().encode('hello')).buffer;
    await client.uploadObject('b2:my-chatting-pro-b2', 'conversations/c1/videos/v1.mp4', bytes, 'video/mp4');

    const signed = await client.createSignedUrl(
      'b2:my-chatting-pro-b2',
      'conversations/c1/videos/v1.mp4',
      300
    );
    expect(signed).toBe(
      'https://f005.backblazeb2.com/file/my-chatting-pro-b2/conversations/c1/videos/v1.mp4?Authorization=dl-tok-xyz'
    );

    const rangeRes = await client.downloadObject(
      'b2:my-chatting-pro-b2',
      'conversations/c1/videos/v1.mp4',
      'bytes=0-3'
    );
    expect(rangeRes.status).toBe(206);
    expect(rangeRes.headers.get('Content-Range')).toBe('bytes 0-3/10');

    await client.deleteObjects('b2:my-chatting-pro-b2', ['conversations/c1/videos/v1.mp4']);

    // Authorize called only once thanks to auth session caching
    const authCalls = calls.filter((c) => c.url.endsWith('/b2_authorize_account'));
    expect(authCalls).toHaveLength(1);

    // Upload sends SHA-1 hash and encoded filename
    const uploadCall = calls.find((c) => c.url.includes('/b2_upload_file/'));
    expect(uploadCall?.headers.get('X-Bz-File-Name')).toBe('conversations/c1/videos/v1.mp4');
    expect(uploadCall?.headers.get('X-Bz-Content-Sha1')).toMatch(/^[a-f0-9]{40}$/);

    // Delete only removes the exact fileName match, never prefix collision
    const deleteCalls = calls.filter((c) => c.url.endsWith('/b2_delete_file_version'));
    expect(deleteCalls).toHaveLength(1);
    expect(JSON.parse(String(deleteCalls[0]?.body))).toEqual({
      fileId: 'fid-exact',
      fileName: 'conversations/c1/videos/v1.mp4',
    });
  });

  it('routes b2: buckets to Backblaze B2 and legacy buckets to Supabase Storage', async () => {
    const log: string[] = [];
    const makeStub = (label: string): StorageClient => ({
      uploadObject: async (b) => {
        log.push(`${label}:upload:${b}`);
      },
      createSignedUrl: async (b) => {
        log.push(`${label}:sign:${b}`);
        return `https://${label}.test/file`;
      },
      downloadObject: async (b) => {
        log.push(`${label}:download:${b}`);
        return new Response(label, { status: 200 });
      },
      deleteObjects: async (b) => {
        log.push(`${label}:delete:${b}`);
      },
    });

    const hybrid = new HybridStorageClient(makeStub('supabase'), makeStub('b2'));
    const bytes = new ArrayBuffer(1);

    await hybrid.uploadObject('b2:my-chatting-pro-b2', 'a.jpg', bytes, 'image/jpeg');
    await hybrid.createSignedUrl('my-chatting-pro-media', 'old.jpg', 300);
    await hybrid.downloadObject('b2:my-chatting-pro-b2', 'a.jpg', null);
    await hybrid.deleteObjects('my-chatting-pro-media', ['old.jpg']);

    expect(log).toEqual([
      'b2:upload:b2:my-chatting-pro-b2',
      'supabase:sign:my-chatting-pro-media',
      'b2:download:b2:my-chatting-pro-b2',
      'supabase:delete:my-chatting-pro-media',
    ]);

    const supabaseOnly = new HybridStorageClient(makeStub('supabase'), null);
    await expect(
      supabaseOnly.downloadObject('b2:my-chatting-pro-b2', 'a.jpg', null)
    ).rejects.toThrow(/Backblaze B2 credentials/i);
  });
});
