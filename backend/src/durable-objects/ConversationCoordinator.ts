import { DurableObject } from 'cloudflare:workers';
import { Env } from '../config/env';
import { RealtimeEnvelope } from '../websocket/events';

import {
  isBlockedText,
  isSafeExternalImageUrl,
  isValidNexWallWallpaperId,
} from '../modules/wallpapers/wallpapers.filter';

interface SharedConversationSettings {
  wallpaperId: string;
  wallpaperImageUrl: string;
  wallpaperTitle: string;
  updatedAtMs: number;
  updatedByUserId: string;
}

const DEFAULT_SHARED_SETTINGS: SharedConversationSettings = {
  wallpaperId: 'default',
  wallpaperImageUrl: '',
  wallpaperTitle: '',
  updatedAtMs: 0,
  updatedByUserId: '',
};

const ALLOWED_WALLPAPER_IDS = new Set<string>([
  'default',
  'wp_01', 'wp_02', 'wp_03', 'wp_04', 'wp_05',
  'wp_06', 'wp_07', 'wp_08', 'wp_09', 'wp_10',
  'wp_11', 'wp_12', 'wp_13', 'wp_14', 'wp_15',
  'wp_16', 'wp_17', 'wp_18', 'wp_19', 'wp_20',
  'wp_21', 'wp_22', 'wp_23', 'wp_24', 'wp_25',
]);

/**
 * Per-Conversation Durable Object acting as an authoritative fan-out coordinator
 * to ensure sequential event ordering, idempotent dispatch to member UserRealtimeCoordinators,
 * and shared per-conversation wallpaper visible to both members.
 */
export class ConversationCoordinator extends DurableObject<Env> {
  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (url.pathname === '/internal/settings' && request.method === 'GET') {
      const saved = await this.ctx.storage.get<SharedConversationSettings>('sharedSettings');
      return Response.json({
        wallpaperId: saved?.wallpaperId ?? DEFAULT_SHARED_SETTINGS.wallpaperId,
        wallpaperImageUrl: saved?.wallpaperImageUrl ?? '',
        wallpaperTitle: saved?.wallpaperTitle ?? '',
        updatedAtMs: saved?.updatedAtMs ?? 0,
        updatedByUserId: saved?.updatedByUserId ?? '',
      });
    }

    if (url.pathname === '/internal/settings' && request.method === 'POST') {
      const body = (await request.json()) as {
        conversationId: string;
        memberIds: string[];
        updatedByUserId: string;
        wallpaperId?: string;
        wallpaperImageUrl?: string | null;
        wallpaperTitle?: string | null;
      };
      const existing =
        (await this.ctx.storage.get<SharedConversationSettings>('sharedSettings')) ??
        DEFAULT_SHARED_SETTINGS;
      const nowMs = Date.now();

      let nextWallpaperId = existing.wallpaperId;
      let nextImageUrl = existing.wallpaperImageUrl ?? '';
      let nextTitle = existing.wallpaperTitle ?? '';

      if (typeof body.wallpaperId === 'string') {
        const candidateId = body.wallpaperId.trim();
        if (ALLOWED_WALLPAPER_IDS.has(candidateId)) {
          nextWallpaperId = candidateId;
          nextImageUrl = '';
          nextTitle = '';
        } else if (
          isValidNexWallWallpaperId(candidateId) &&
          typeof body.wallpaperImageUrl === 'string' &&
          isSafeExternalImageUrl(body.wallpaperImageUrl.trim())
        ) {
          const cleanTitle = typeof body.wallpaperTitle === 'string'
            ? body.wallpaperTitle.trim().slice(0, 80)
            : '';
          if (!isBlockedText(cleanTitle) && !isBlockedText(body.wallpaperImageUrl)) {
            nextWallpaperId = candidateId;
            nextImageUrl = body.wallpaperImageUrl.trim();
            nextTitle = cleanTitle;
          }
        }
      }

      const next: SharedConversationSettings = {
        wallpaperId: nextWallpaperId,
        wallpaperImageUrl: nextImageUrl,
        wallpaperTitle: nextTitle,
        updatedAtMs: nowMs,
        updatedByUserId: body.updatedByUserId,
      };
      await this.ctx.storage.put('sharedSettings', next);

      const envelope: RealtimeEnvelope = {
        eventId: `conv_settings_${nowMs}_${crypto.randomUUID()}`,
        type: 'conversation.updated',
        timestampMs: nowMs,
        payload: {
          kind: 'shared_settings',
          conversationId: body.conversationId,
          wallpaperId: next.wallpaperId,
          wallpaperImageUrl: next.wallpaperImageUrl,
          wallpaperTitle: next.wallpaperTitle,
          updatedAtMs: next.updatedAtMs,
          updatedByUserId: next.updatedByUserId,
        },
      };

      const memberIds = Array.isArray(body.memberIds) ? body.memberIds : [];
      await Promise.all(
        memberIds.map(async (memberId) => {
          const stub = this.env.USER_COORDINATOR.get(this.env.USER_COORDINATOR.idFromName(memberId));
          await stub.fetch('https://do.internal/internal/push', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(envelope),
          });
        })
      );

      return Response.json(next);
    }

    if (url.pathname === '/internal/fanout' && request.method === 'POST') {
      const body = (await request.json()) as {
        memberIds: string[];
        envelope: RealtimeEnvelope;
        memberIsPrivate?: Record<string, boolean>;
      };

      const seenEvent = await this.ctx.storage.get<boolean>(`dedup:${body.envelope.eventId}`);
      if (seenEvent) {
        return Response.json({ ok: true, deduplicated: true });
      }
      await this.ctx.storage.put(`dedup:${body.envelope.eventId}`, true);

      const dispatches = body.memberIds.map(async (memberId) => {
        const stub = this.env.USER_COORDINATOR.get(this.env.USER_COORDINATOR.idFromName(memberId));
        let envelopeToSend = body.envelope;
        if (body.memberIsPrivate && Object.prototype.hasOwnProperty.call(body.memberIsPrivate, memberId)) {
          const isPriv = Boolean(body.memberIsPrivate[memberId]);
          const payload = { ...(body.envelope.payload as Record<string, unknown>), isPrivate: isPriv };
          if (payload.message && typeof payload.message === 'object') {
            payload.message = { ...(payload.message as Record<string, unknown>), isPrivate: isPriv };
          }
          envelopeToSend = { ...body.envelope, payload };
        }
        await stub.fetch('https://do.internal/internal/push', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(envelopeToSend),
        });
      });

      await Promise.all(dispatches);
      return Response.json({ ok: true, deduplicated: false });
    }

    return new Response('Not found', { status: 404 });
  }
}
