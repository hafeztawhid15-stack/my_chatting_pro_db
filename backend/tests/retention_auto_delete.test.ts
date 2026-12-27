import { describe, expect, it } from 'vitest';
import type { Env } from '../src/config/env';
import type { DatabaseClient } from '../src/database/supabase';
import { MediaService } from '../src/modules/media/media.service';
import { wipeUserMediaAndChats } from '../src/modules/privacy/privacy.routes';
import {
  maybeRunThrottledRetentionCleanup,
  runRetentionCleanup,
  runScheduledRetentionCleanup,
} from '../src/modules/retention/retention.service';
import type { StorageClient } from '../src/storage/supabaseStorage';

describe('Retention Removal & Per-User All-Data Wipe System', () => {
  it('never deletes messages, media, or calls automatically', async () => {
    let listCalled = 0;
    let purgeCalled = 0;
    let storageDeleteCalled = 0;

    const db = {
      listExpiredNonProfileMediaObjects: async () => {
        listCalled += 1;
        return [];
      },
      purgeExpiredRetentionData: async () => {
        purgeCalled += 1;
        return { deletedMessages: 99, deletedCalls: 99, deletedMediaRows: 99 };
      },
    } as unknown as DatabaseClient;

    const storage = {
      deleteObjects: async () => {
        storageDeleteCalled += 1;
      },
    } as unknown as StorageClient;

    const res = await runRetentionCleanup(db, storage, Date.now());
    expect(res).toEqual({
      deletedStorageFiles: 0,
      deletedMessages: 0,
      deletedCalls: 0,
      deletedMediaRows: 0,
    });
    expect(listCalled).toBe(0);
    expect(purgeCalled).toBe(0);
    expect(storageDeleteCalled).toBe(0);

    const scheduledRes = await runScheduledRetentionCleanup({} as Env);
    expect(scheduledRes.deletedMessages).toBe(0);
    expect(await maybeRunThrottledRetentionCleanup({} as Env)).toBeNull();
  });

  it('keeps chat videos, images, and profile avatars accessible well beyond 20 days', async () => {
    const oldCreatedMs = Date.now() - 120 * 24 * 60 * 60 * 1000;

    const db = {
      findMediaObjectById: async (mediaId: string) => {
        if (mediaId === 'old-video') {
          return {
            id: 'old-video',
            owner_user_id: 'user-a',
            conversation_id: 'conv-1',
            category: 'video',
            storage_bucket: 'my-chatting-pro-media',
            storage_path: 'conversations/conv-1/videos/old-video.mp4',
            original_filename: 'clip.mp4',
            mime_type: 'video/mp4',
            size_bytes: 2048,
            upload_status: 'completed',
            created_at_ms: oldCreatedMs,
          };
        }
        if (mediaId === 'old-avatar') {
          return {
            id: 'old-avatar',
            owner_user_id: 'user-a',
            conversation_id: null,
            category: 'profile',
            storage_bucket: 'my-chatting-pro-media',
            storage_path: 'users/user-a/profile/old-avatar.jpg',
            original_filename: 'avatar.jpg',
            mime_type: 'image/jpeg',
            size_bytes: 1024,
            upload_status: 'completed',
            created_at_ms: oldCreatedMs,
          };
        }
        return null;
      },
      isUserBlockedBy: async () => false,
      getUserConversationPrivacyState: async () => ({
        isConversationPrivate: false,
        userMovedToPrivate: false,
        deletedAtMs: null,
      }),
      listConversationMemberIds: async () => ['user-a', 'user-b'],
      isBlockedBetween: async () => false,
    } as unknown as DatabaseClient;

    const storage = {
      createSignedUrl: async (_bucket: string, path: string) =>
        `https://storage.example.test/signed/${path}`,
    } as unknown as StorageClient;

    const env = {
      MEDIA_URL_TTL_SECONDS: '300',
      MEDIA_SIGNING_SECRET: 'test-signing-secret-123456',
      SUPABASE_STORAGE_BUCKET: 'my-chatting-pro-media',
    } as unknown as Env;

    const mediaService = new MediaService(env, db, storage);

    const videoSigned = await mediaService.issueSignedDownloadUrl('old-video', 'user-b');
    expect(videoSigned.mediaId).toBe('old-video');
    expect(videoSigned.downloadUrl).toContain('old-video.mp4');

    const avatarSigned = await mediaService.issueSignedDownloadUrl('old-avatar', 'user-b');
    expect(avatarSigned.mediaId).toBe('old-avatar');
    expect(avatarSigned.downloadUrl).toContain('old-avatar.jpg');
  });

  it('wipes all non-profile storage objects, chats, and calls for the requesting user on demand', async () => {
    const deletedBuckets: Array<{ bucket: string; paths: string[] }> = [];
    const wipeCalls: Array<{ userId: string; mediaIds: string[]; nowMs: number }> = [];

    const db = {
      listUserNonProfileMediaPaths: async (userId: string) => {
        expect(userId).toBe('user-a');
        return [
          {
            id: 'm-img-1',
            storage_bucket: 'my-chatting-pro-media',
            storage_path: 'conversations/c1/images/m-img-1.jpg',
          },
          {
            id: 'm-vid-2',
            storage_bucket: '',
            storage_path: 'conversations/c2/videos/m-vid-2.mp4',
          },
        ];
      },
      wipeAllUserMediaAndChats: async (userId: string, purgedMediaIds: string[], nowMs: number) => {
        wipeCalls.push({ userId, mediaIds: purgedMediaIds, nowMs });
        return {
          wipedAtMs: nowMs,
          clearedConversations: 4,
          deletedCalls: 7,
          deletedMediaObjects: purgedMediaIds.length,
        };
      },
    } as unknown as DatabaseClient;

    const storage = {
      deleteObjects: async (bucket: string, paths: string[]) => {
        deletedBuckets.push({ bucket, paths });
      },
    } as unknown as StorageClient;

    const result = await wipeUserMediaAndChats(
      { SUPABASE_STORAGE_BUCKET: 'my-chatting-pro-media' },
      db,
      storage,
      'user-a',
      1_900_000_000_000
    );

    expect(deletedBuckets).toEqual([
      {
        bucket: 'my-chatting-pro-media',
        paths: [
          'conversations/c1/images/m-img-1.jpg',
          'conversations/c2/videos/m-vid-2.mp4',
        ],
      },
    ]);
    expect(wipeCalls).toEqual([
      {
        userId: 'user-a',
        mediaIds: ['m-img-1', 'm-vid-2'],
        nowMs: 1_900_000_000_000,
      },
    ]);
    expect(result).toEqual({
      wipedAtMs: 1_900_000_000_000,
      clearedConversations: 4,
      deletedCalls: 7,
      deletedMediaObjects: 2,
    });
  });
});
