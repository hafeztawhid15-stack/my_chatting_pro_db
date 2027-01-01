import { Hono } from 'hono';
import { Env } from './config/env';
import { createSupabaseDb } from './database/supabase';
import { AppVariables } from './middleware/auth';
import { handleWorkerError } from './middleware/errorHandler';
import { aiRoutes } from './modules/ai/ai.routes';
import { authRoutes } from './modules/auth/auth.routes';
import { callsRoutes } from './modules/calls/calls.routes';
import { conversationsRoutes } from './modules/conversations/conversations.routes';
import { groupsRoutes } from './modules/groups/groups.routes';
import { mediaRoutes } from './modules/media/media.routes';
import { messagesRoutes } from './modules/messages/messages.routes';
import { notificationsRoutes } from './modules/notifications/notifications.routes';
import { ownerRoutes } from './modules/owner/owner.routes';
import { privacyRoutes } from './modules/privacy/privacy.routes';
import { privateChatRoutes } from './modules/private-chat/privateChat.routes';
import { profilesRoutes } from './modules/profiles/profiles.routes';
import { reportsRoutes } from './modules/reports/reports.routes';
import { runScheduledRetentionCleanup } from './modules/retention/retention.service';
import { usersRoutes } from './modules/users/users.routes';
import { wallpapersRoutes } from './modules/wallpapers/wallpapers.routes';
import { warningsRoutes } from './modules/warnings/warnings.routes';
import { verifyJwt } from './security/jwt';
import { isBackblazeConfigured } from './storage/backblazeStorage';
import { extractCloudflareApproxGeo } from './utils/geo';
import { getSystemServerStatus } from './modules/system/systemStatus';
import { getEmailConfigStatus } from './modules/auth/email.service';

export { UserRealtimeCoordinator } from './durable-objects/UserRealtimeCoordinator';
export { ConversationCoordinator } from './durable-objects/ConversationCoordinator';

const app = new Hono<{ Bindings: Env; Variables: AppVariables }>();

app.use('*', async (c, next) => {
  await next();
  c.header('X-Content-Type-Options', 'nosniff');
  c.header('Referrer-Policy', 'no-referrer');
  if (
    c.req.path.startsWith('/v1/auth/') ||
    c.req.path.startsWith('/v1/owner') ||
    c.req.path.startsWith('/v1/private-chat') ||
    c.req.path.startsWith('/v1/ai')
  ) {
    c.header('Cache-Control', 'no-store');
  }
});

app.onError((err, c) => handleWorkerError(err, c));

app.get('/health', (c) => {
  return c.json({
    service: 'my-chatting-pro-api',
    platform: 'cloudflare-workers-supabase',
    database: 'supabase-postgresql',
    storage: isBackblazeConfigured(c.env)
      ? 'backblaze-b2-with-supabase-fallback'
      : 'supabase-private-storage',
    ai: c.env.GEMINI_API_KEY?.trim() ? 'gtsacm-ai-ready' : 'missing-gemini-key',
    emailOtp: getEmailConfigStatus(c.env),
    environment: c.env.ENVIRONMENT,
    timestampMs: Date.now(),
  });
});

app.get('/v1/system/status', async (c) => {
  const db = createSupabaseDb(c.env);
  const status = await getSystemServerStatus(db);
  let isOwner = false;
  const authHeader = c.req.header('Authorization');
  if (authHeader && authHeader.startsWith('Bearer ')) {
    try {
      const token = authHeader.slice(7).trim();
      const payload = await verifyJwt(token, c.env.JWT_ACCESS_SECRET, 'access');
      if (payload) {
        const session = await db.verifyActiveSession(payload.sid, payload.sub);
        if (session && session.revoked_at_ms === null && session.account_status === 'active') {
          const allowlist = (c.env.OWNER_USER_IDS ?? '')
            .split(',')
            .map((v) => v.trim())
            .filter(Boolean);
          isOwner = session.user_role === 'owner' || allowlist.includes(payload.sub);
        }
      }
    } catch {
      isOwner = false;
    }
  }
  c.header('Cache-Control', 'no-store');
  return c.json({ ...status, isOwner });
});

app.use('/v1/*', async (c, next) => {
  const path = c.req.path;
  // Always keep status check, Owner Monitor controls, and Owner login/refresh/logout/PIN-reset accessible
  if (
    path === '/v1/system/status' ||
    path.startsWith('/v1/owner') ||
    path === '/v1/auth/check-phone' ||
    path === '/v1/auth/login' ||
    path === '/v1/auth/refresh' ||
    path === '/v1/auth/logout' ||
    path === '/v1/auth/pin/reset' ||
    path === '/v1/auth/pin/reset/request-otp' ||
    path === '/v1/auth/pin/reset/verify-otp' ||
    path === '/v1/auth/pin/reset/confirm'
  ) {
    await next();
    return;
  }

  const db = createSupabaseDb(c.env);
  const status = await getSystemServerStatus(db);
  if (!status.isOnline) {
    return c.json(
      {
        error: 'maintenance_mode',
        message: 'Service temporarily paused by owner for safety.',
        updatedAtMs: status.updatedAtMs,
      },
      503
    );
  }
  await next();
});

app.route('/v1/auth', authRoutes);
app.route('/v1/users', usersRoutes);
app.route('/v1/profiles', profilesRoutes);
app.route('/v1/conversations', conversationsRoutes);
app.route('/v1/messages', messagesRoutes);
app.route('/v1/groups', groupsRoutes);
app.route('/v1/media', mediaRoutes);
app.route('/v1/calls', callsRoutes);
app.route('/v1/privacy', privacyRoutes);
app.route('/v1/reports', reportsRoutes);
app.route('/v1/notifications', notificationsRoutes);
app.route('/v1/owner', ownerRoutes);
app.route('/v1/private-chat', privateChatRoutes);
app.route('/v1/ai', aiRoutes);
app.route('/v1/wallpapers', wallpapersRoutes);
app.route('/v1/warnings', warningsRoutes);

/**
 * Authenticated WebSocket entry point routed to per-user Durable Object.
 */
app.get('/v1/ws', async (c) => {
  if (c.req.header('Upgrade')?.toLowerCase() !== 'websocket') {
    return c.json({ error: 'upgrade_required', message: 'Expected WebSocket upgrade.' }, 426);
  }

  const authHeader = c.req.header('Authorization');
  const bearerToken =
    authHeader && authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : null;
  if (!bearerToken) {
    return c.json({ error: 'unauthorized', message: 'Bearer token required for WebSocket.' }, 401);
  }

  const payload = await verifyJwt(bearerToken, c.env.JWT_ACCESS_SECRET, 'access');
  if (!payload) {
    return c.json({ error: 'unauthorized', message: 'Invalid or expired access token.' }, 401);
  }

  const db = createSupabaseDb(c.env);
  const session = await db.verifyActiveSession(payload.sid, payload.sub);
  if (!session || session.revoked_at_ms !== null) {
    return c.json({ error: 'session_revoked', message: 'Session is revoked.' }, 401);
  }
  if (session.account_status === 'suspended') {
    return c.json(
      {
        error: 'account_suspended',
        message: 'Your account has been suspended and this phone number is permanently blocked.',
      },
      403
    );
  }
  if (session.account_status !== 'active') {
    return c.json({ error: 'session_revoked', message: 'Session is revoked.' }, 401);
  }

  const approxGeo = extractCloudflareApproxGeo(c.req.raw);
  if (approxGeo.city || approxGeo.country) {
    const geoPromise = db
      .updateUserApproxLocation(payload.sub, approxGeo.city, approxGeo.country, Date.now())
      .catch(() => undefined);
    try {
      c.executionCtx.waitUntil(geoPromise);
    } catch {
      void geoPromise;
    }
  }

  const stub = c.env.USER_COORDINATOR.get(c.env.USER_COORDINATOR.idFromName(payload.sub));
  const headers = new Headers(c.req.raw.headers);
  headers.set('X-Auth-User-Id', payload.sub);
  headers.set('X-Auth-Device-Id', payload.did);
  headers.set('X-Auth-Session-Id', payload.sid);

  const forwarded = new Request(c.req.url, {
    method: 'GET',
    headers,
  });

  return stub.fetch(forwarded);
});

export default {
  fetch: app.fetch,
  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(runScheduledRetentionCleanup(env));
  },
};
