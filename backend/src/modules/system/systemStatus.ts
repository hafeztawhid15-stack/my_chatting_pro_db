import { DatabaseClient } from '../../database/supabase';

export interface SystemServerStatus {
  isOnline: boolean;
  updatedAtMs: number;
}

const CACHE_TTL_MS = 3_000;

let cachedStatus: { value: SystemServerStatus; expiresAtMs: number } | null = null;

export function invalidateSystemStatusCache(): void {
  cachedStatus = null;
}

export async function getSystemServerStatus(db: DatabaseClient): Promise<SystemServerStatus> {
  const now = Date.now();
  if (cachedStatus && cachedStatus.expiresAtMs > now) {
    return cachedStatus.value;
  }

  let value: SystemServerStatus = { isOnline: true, updatedAtMs: 0 };
  if (typeof db.getSystemServerOnline === 'function') {
    try {
      const row = await db.getSystemServerOnline();
      value = {
        isOnline: Boolean(row.is_online),
        updatedAtMs: Number.isFinite(row.updated_at_ms) ? row.updated_at_ms : 0,
      };
    } catch {
      // Fail open if migration 0013 has not been executed yet so live app is never bricked
      value = { isOnline: true, updatedAtMs: 0 };
    }
  }

  cachedStatus = {
    value,
    expiresAtMs: now + CACHE_TTL_MS,
  };
  return value;
}

export function setSystemStatusCache(value: SystemServerStatus): void {
  cachedStatus = {
    value,
    expiresAtMs: Date.now() + CACHE_TTL_MS,
  };
}
