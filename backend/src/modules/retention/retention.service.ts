import { Env } from '../../config/env';
import { createSupabaseDb, DatabaseClient } from '../../database/supabase';
import { StorageClient } from '../../storage/supabaseStorage';

export interface RetentionCleanupResult {
  deletedStorageFiles: number;
  deletedMessages: number;
  deletedCalls: number;
  deletedMediaRows: number;
}

export function computeRetentionCutoffMs(nowMs = Date.now()): number {
  return Math.max(0, Math.trunc(nowMs));
}

/**
 * Automatic 20-day deletion of user messages, media, and calls has been removed.
 * Data is retained until the user explicitly deletes it.
 * Exception: official "Tawhid Sheikh" warning chat messages/replies/photos auto-delete after 3 days.
 */
export async function runRetentionCleanup(
  _db: Pick<DatabaseClient, 'listExpiredNonProfileMediaObjects' | 'purgeExpiredRetentionData'>,
  _storage: Pick<StorageClient, 'deleteObjects'>,
  _nowMs = Date.now(),
  _options?: { maxBatches?: number; batchSize?: number }
): Promise<RetentionCleanupResult> {
  return {
    deletedStorageFiles: 0,
    deletedMessages: 0,
    deletedCalls: 0,
    deletedMediaRows: 0,
  };
}

export async function runScheduledRetentionCleanup(
  env: Env,
  nowMs = Date.now()
): Promise<RetentionCleanupResult> {
  try {
    const db = createSupabaseDb(env);
    await Promise.allSettled([
      db.purgeExpiredOfficialWarnings(nowMs),
      db.purgeExpiredResolvedReports(nowMs),
    ]);
  } catch {
    // Best-effort cleanup; next scheduled run or owner endpoint fetch will retry.
  }
  return {
    deletedStorageFiles: 0,
    deletedMessages: 0,
    deletedCalls: 0,
    deletedMediaRows: 0,
  };
}

export function maybeRunThrottledRetentionCleanup(
  _env: Env,
  _minIntervalMs = 0,
  _nowMs = Date.now()
): Promise<RetentionCleanupResult | null> {
  return Promise.resolve(null);
}

export function resetRetentionThrottleForTests(): void {
  // No-op: automatic retention cleanup is disabled.
}
