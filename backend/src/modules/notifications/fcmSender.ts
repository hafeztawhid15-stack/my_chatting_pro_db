import { Env } from '../../config/env';

interface FcmCredentials {
  projectId: string;
  clientEmail: string;
  privateKeyPem: string;
}

export interface FcmTarget {
  userId: string;
  deviceId: string;
  token: string;
}

interface CachedAccessToken {
  cacheKey: string;
  token: string;
  expiresAtMs: number;
}

let cachedAccessToken: CachedAccessToken | null = null;

function parseFcmCredentials(env: Env): FcmCredentials | null {
  const rawJson = env.FCM_SERVICE_ACCOUNT_JSON?.trim();
  if (rawJson) {
    try {
      const parsed = JSON.parse(rawJson) as {
        project_id?: string;
        client_email?: string;
        private_key?: string;
      };
      const projectId = parsed.project_id?.trim();
      const clientEmail = parsed.client_email?.trim();
      const privateKeyPem = parsed.private_key?.replace(/\\n/g, '\n').trim();
      if (projectId && clientEmail && privateKeyPem) {
        return { projectId, clientEmail, privateKeyPem };
      }
    } catch {
      return null;
    }
  }

  const projectId = env.FCM_PROJECT_ID?.trim();
  const clientEmail = env.FCM_CLIENT_EMAIL?.trim();
  const privateKeyPem = env.FCM_PRIVATE_KEY?.replace(/\\n/g, '\n').trim();
  if (projectId && clientEmail && privateKeyPem) {
    return { projectId, clientEmail, privateKeyPem };
  }

  return null;
}

export function isFcmConfigured(env: Env): boolean {
  return parseFcmCredentials(env) !== null;
}

function base64UrlEncode(input: Uint8Array | string): string {
  const bytes =
    typeof input === 'string' ? new TextEncoder().encode(input) : input;
  let binary = '';
  for (let i = 0; i < bytes.length; i += 1) {
    binary += String.fromCharCode(bytes[i]!);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const stripped = pem
    .replace(/-----BEGIN [A-Z ]+-----/g, '')
    .replace(/-----END [A-Z ]+-----/g, '')
    .replace(/\s+/g, '');
  const binary = atob(stripped);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getGoogleAccessToken(creds: FcmCredentials): Promise<string | null> {
  const cacheKey = `${creds.projectId}:${creds.clientEmail}`;
  const nowMs = Date.now();
  if (
    cachedAccessToken &&
    cachedAccessToken.cacheKey === cacheKey &&
    cachedAccessToken.expiresAtMs - 60_000 > nowMs
  ) {
    return cachedAccessToken.token;
  }

  const nowSec = Math.floor(nowMs / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: creds.clientEmail,
      scope: 'https://www.googleapis.com/auth/firebase.messaging',
      aud: 'https://oauth2.googleapis.com/token',
      iat: nowSec,
      exp: nowSec + 3600,
    })
  );
  const signingInput = `${header}.${claim}`;

  const cryptoKey = await crypto.subtle.importKey(
    'pkcs8',
    pemToArrayBuffer(creds.privateKeyPem),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const signature = await crypto.subtle.sign(
    'RSASSA-PKCS1-v1_5',
    cryptoKey,
    new TextEncoder().encode(signingInput)
  );
  const assertion = `${signingInput}.${base64UrlEncode(new Uint8Array(signature))}`;

  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${encodeURIComponent(assertion)}`,
    signal: AbortSignal.timeout(4500),
  });

  if (!res.ok) return null;

  const data = (await res.json()) as { access_token?: string; expires_in?: number };
  if (!data.access_token) return null;

  cachedAccessToken = {
    cacheKey,
    token: data.access_token,
    expiresAtMs: nowMs + Math.max(300, (data.expires_in ?? 3600) - 120) * 1000,
  };
  return data.access_token;
}

/**
 * Converts a push payload object into FCM HTTP v1 string-only `data` map.
 * Undefined/null entries are omitted cleanly.
 */
function toFcmDataMap(payload: Record<string, unknown>): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(payload)) {
    if (v === undefined || v === null) continue;
    out[k] = typeof v === 'string' ? v : String(v);
  }
  return out;
}

/**
 * Sends high-priority data-only FCM HTTP v1 notifications using Web Crypto RS256.
 * No-ops gracefully when FCM secrets are not yet configured.
 */
export async function sendFcmDataMessages(
  env: Env,
  targets: FcmTarget[],
  payload: Record<string, unknown>,
  options: {
    ttlSeconds?: number;
    collapseKey?: string;
    onUnregistered?: (target: FcmTarget) => Promise<void>;
  } = {}
): Promise<void> {
  if (targets.length === 0) return;
  const creds = parseFcmCredentials(env);
  if (!creds) return;

  const accessToken = await getGoogleAccessToken(creds).catch(() => null);
  if (!accessToken) return;

  const dataMap = toFcmDataMap(payload);
  const ttl = `${Math.max(10, Math.min(2_419_200, Math.floor(options.ttlSeconds ?? 86_400)))}s`;
  const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(creds.projectId)}/messages:send`;

  await Promise.allSettled(
    targets.map(async (target) => {
      const androidBlock: Record<string, unknown> = {
        priority: 'high',
        ttl,
      };
      if (options.collapseKey) {
        androidBlock.collapse_key = options.collapseKey;
      }

      const res = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${accessToken}`,
        },
        body: JSON.stringify({
          message: {
            token: target.token,
            data: dataMap,
            android: androidBlock,
          },
        }),
        signal: AbortSignal.timeout(4500),
      });

      if ((res.status === 404 || res.status === 400) && options.onUnregistered) {
        const text = await res.text().catch(() => '');
        if (
          res.status === 404 ||
          text.includes('UNREGISTERED') ||
          text.includes('NOT_FOUND')
        ) {
          await options.onUnregistered(target).catch(() => undefined);
        }
      }
    })
  );
}
