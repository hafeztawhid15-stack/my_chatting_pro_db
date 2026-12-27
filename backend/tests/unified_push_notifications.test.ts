import { afterEach, describe, expect, it, vi } from 'vitest';
import { dispatchUserEventAndPush, dispatchExternalPushOnly } from '../src/modules/notifications/pushDispatcher';
import { notificationsRoutes } from '../src/modules/notifications/notifications.routes';
import type { Env } from '../src/config/env';
import type { DatabaseClient } from '../src/database/supabase';

describe('Zero-Firebase UnifiedPush & Cloudflare notification dispatch', () => {
  const originalFetch = globalThis.fetch;

  afterEach(() => {
    globalThis.fetch = originalFetch;
    vi.restoreAllMocks();
  });

  it('dispatches Cloudflare DO event + UnifiedPush HTTPS payload for incoming calls', async () => {
    const webhookRequests: Array<{ url: string; body: Record<string, unknown> }> = [];
    const doEvents: Array<Record<string, unknown>> = [];

    globalThis.fetch = vi.fn(async (input: string | URL | Request, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === 'https://ntfy.example.com/topic-call-wake') {
        webhookRequests.push({
          url,
          body: JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>,
        });
        return new Response('ok', { status: 200 });
      }
      throw new Error(`Unexpected fetch URL: ${url}`);
    }) as unknown as typeof fetch;

    const fakeEnv = {
      USER_COORDINATOR: {
        idFromName: (name: string) => name,
        get: () => ({
          fetch: async (_reqUrl: string, init?: RequestInit) => {
            doEvents.push(JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>);
            return new Response(JSON.stringify({ ok: true }), { status: 200 });
          },
        }),
      },
    } as unknown as Env;

    const fakeDb = {
      listNotificationEndpointsForUser: async () => [
        {
          id: 'ep1',
          user_id: 'user-2',
          device_id: 'dev-1',
          transport: 'unified_push',
          endpoint_url: 'https://ntfy.example.com/topic-call-wake',
          updated_at_ms: Date.now(),
        },
        {
          id: 'ep2',
          user_id: 'user-2',
          device_id: 'dev-2',
          transport: 'websocket_foreground',
          endpoint_url: null,
          updated_at_ms: Date.now(),
        },
      ],
    } as unknown as DatabaseClient;

    await dispatchUserEventAndPush(
      fakeEnv,
      fakeDb,
      'user-2',
      {
        eventId: 'call_invite:call-99',
        type: 'call.invite',
        timestampMs: 1_700_000_000_000,
        payload: { callId: 'call-99' },
      },
      {
        category: 'call',
        eventType: 'call.invite',
        title: 'Incoming Video Call',
        body: 'Alice is calling you',
        eventId: 'call_invite:call-99',
        conversationId: 'conv-1',
        callId: 'call-99',
        callerId: 'user-1',
        callerName: 'Alice',
        callType: 'video',
      }
    );

    expect(doEvents.length).toBe(1);
    expect(doEvents[0]?.type).toBe('call.invite');
    expect(webhookRequests.length).toBe(1);
    expect(webhookRequests[0]?.body).toMatchObject({
      eventType: 'call.invite',
      category: 'call',
      callId: 'call-99',
      callerId: 'user-1',
      callerName: 'Alice',
      callType: 'video',
      isPrivate: false,
    });
  });

  it('redacts Private Chat fields in UnifiedPush notifications', async () => {
    const payloads: Array<Record<string, unknown>> = [];

    globalThis.fetch = vi.fn(async (_input: string | URL | Request, init?: RequestInit) => {
      payloads.push(JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>);
      return new Response('ok', { status: 200 });
    }) as unknown as typeof fetch;

    const fakeEnv = {} as unknown as Env;
    const fakeDb = {
      listNotificationEndpointsForUser: async () => [
        {
          id: 'ep1',
          user_id: 'u2',
          device_id: 'd1',
          transport: 'unified_push',
          endpoint_url: 'https://ntfy.example.com/private-wake',
          updated_at_ms: Date.now(),
        },
      ],
    } as unknown as DatabaseClient;

    await dispatchExternalPushOnly(fakeEnv, fakeDb, 'u2', {
      category: 'message',
      eventType: 'message.new',
      title: 'Secret Sender',
      body: 'Top secret text',
      conversationId: 'conv-secret',
      messageId: 'msg-secret',
      senderName: 'Secret Sender',
      eventId: 'msg:msg-secret',
      isPrivate: true,
    });

    expect(payloads.length).toBe(1);
    const payload = payloads[0]!;
    expect(payload.isPrivate).toBe(true);
    expect(payload.title).toBe('MY CHATTING PRO');
    expect(String(payload.body)).not.toContain('Top secret text');
    expect(payload.conversationId).toBeUndefined();
    expect(payload.messageId).toBeUndefined();
    expect(payload.senderName).toBeUndefined();
  });

  it('validates unified_push and websocket_foreground endpoints on /endpoints route', async () => {
    const upserted: Array<{ transport: string; endpointUrl: string | null }> = [];
    const fakeDb = {
      verifyActiveSession: async () => ({
        id: 's1',
        user_id: 'u1',
        device_id: 'd1',
        revoked_at_ms: null,
        account_status: 'active',
        user_role: 'user',
      }),
      upsertNotificationEndpoint: async (input: { transport: string; endpointUrl: string | null }) => {
        upserted.push({ transport: input.transport, endpointUrl: input.endpointUrl });
      },
      deleteNotificationEndpoint: async () => undefined,
    } as unknown as DatabaseClient;

    const supabaseMod = await import('../src/database/supabase');
    vi.spyOn(supabaseMod, 'createSupabaseDb').mockReturnValue(
      fakeDb as unknown as ReturnType<typeof supabaseMod.createSupabaseDb>
    );
    const { signJwt } = await import('../src/security/jwt');
    const { handleWorkerError } = await import('../src/middleware/errorHandler');
    const { Hono } = await import('hono');

    const secret = 'test-access-secret-1234567890-abcdef';
    const token = await signJwt({ sub: 'u1', did: 'd1', sid: 's1', typ: 'access' }, secret, 60);

    const app = new Hono<{ Bindings: Env }>();
    app.onError(handleWorkerError);
    app.route('/', notificationsRoutes);

    const fakeEnv = {
      JWT_ACCESS_SECRET: secret,
      SUPABASE_URL: 'https://example.supabase.co',
      SUPABASE_SERVICE_ROLE_KEY: 'service-role-key',
    } as unknown as Env;

    const wsRes = await app.request(
      'http://localhost/endpoints',
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ transport: 'websocket_foreground' }),
      },
      fakeEnv
    );
    expect(wsRes.status).toBe(200);

    const upRes = await app.request(
      'http://localhost/endpoints',
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          transport: 'unified_push',
          endpointUrl: 'https://ntfy.sh/mychattingpro-topic',
        }),
      },
      fakeEnv
    );
    expect(upRes.status).toBe(200);
    expect(upserted).toEqual([
      { transport: 'websocket_foreground', endpointUrl: null },
      { transport: 'unified_push', endpointUrl: 'https://ntfy.sh/mychattingpro-topic' },
    ]);

    const badUpRes = await app.request(
      'http://localhost/endpoints',
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          transport: 'unified_push',
          endpointUrl: 'http://insecure.example.com/topic',
        }),
      },
      fakeEnv
    );
    expect(badUpRes.status).toBe(400);
  });
});
