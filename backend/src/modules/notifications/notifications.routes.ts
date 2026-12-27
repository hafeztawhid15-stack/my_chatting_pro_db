import { Hono } from 'hono';
import { Env } from '../../config/env';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import { ApiError } from '../../middleware/errorHandler';

export const notificationsRoutes = new Hono<{ Bindings: Env; Variables: AppVariables }>();

/**
 * Registers push/sync transports for a device:
 * - 'fcm': Optional Firebase Cloud Messaging (HTTP v1) registration token
 * - 'unified_push': Optional user-configured UnifiedPush HTTPS endpoint (e.g. ntfy)
 * - 'websocket_foreground': Active Cloudflare Durable Object WebSocket / Android Foreground Service
 */
notificationsRoutes.post('/endpoints', authMiddleware, async (c) => {
  const auth = c.get('auth');
  const db = c.get('db');
  const body = await c.req.json<{
    transport?: 'fcm' | 'unified_push' | 'websocket_foreground';
    endpointUrl?: string | null;
  }>();

  const transport =
    body.transport === 'fcm'
      ? 'fcm'
      : body.transport === 'unified_push'
        ? 'unified_push'
        : 'websocket_foreground';

  let storedEndpointUrl: string | null = null;

  if (transport === 'unified_push') {
    const cleanUrl = (body.endpointUrl ?? '').trim();
    if (!cleanUrl || !cleanUrl.startsWith('https://')) {
      throw new ApiError(400, 'invalid_endpoint', 'UnifiedPush endpoint must be a valid HTTPS URL.');
    }
    storedEndpointUrl = cleanUrl;
  } else if (transport === 'fcm') {
    const cleanToken = (body.endpointUrl ?? '').trim();
    if (!cleanToken || cleanToken.length < 20 || cleanToken.length > 4096 || /\s/.test(cleanToken)) {
      throw new ApiError(400, 'invalid_endpoint', 'FCM registration token is invalid.');
    }
    storedEndpointUrl = cleanToken;
  }

  await db.upsertNotificationEndpoint({
    id: crypto.randomUUID(),
    userId: auth.userId,
    deviceId: auth.deviceId,
    transport,
    endpointUrl: storedEndpointUrl,
    updatedAtMs: Date.now(),
  });

  return c.json({ ok: true, transport });
});

notificationsRoutes.delete('/endpoints', authMiddleware, async (c) => {
  const auth = c.get('auth');
  const db = c.get('db');
  await db.deleteNotificationEndpoint(auth.userId, auth.deviceId);
  return c.json({ ok: true });
});
