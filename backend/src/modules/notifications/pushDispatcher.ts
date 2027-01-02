import { Env } from '../../config/env';
import { DatabaseClient } from '../../database/supabase';
import { RealtimeEnvelope } from '../../websocket/events';
import { sendFcmDataMessages } from './fcmSender';

export interface UnifiedPushHint {
  category: 'message' | 'call' | 'security' | 'account';
  title: string;
  body: string;
  eventId: string;
  eventType?: string;
  conversationId?: string;
  messageId?: string;
  senderName?: string;
  callId?: string;
  callerId?: string;
  callerName?: string;
  callerAvatarMediaId?: string | null;
  callType?: 'audio' | 'video';
  callStatus?: string;
  alertType?: string;
  warningMessage?: string;
  isPrivate?: boolean;
}

/**
 * Dispatches real-time events via Cloudflare Durable Objects AND optional
 * UnifiedPush HTTPS endpoints (zero Firebase).
 */
export async function dispatchUserEventAndPush(
  env: Env,
  db: DatabaseClient,
  userId: string,
  envelope: RealtimeEnvelope,
  pushHint?: UnifiedPushHint,
  scheduleBackground?: (promise: Promise<unknown>) => void
): Promise<void> {
  const stub = env.USER_COORDINATOR.get(env.USER_COORDINATOR.idFromName(userId));
  await stub.fetch('https://do.internal/internal/push', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(envelope),
  });

  if (!pushHint) return;

  const pushPromise = dispatchExternalPushOnly(env, db, userId, pushHint);
  if (scheduleBackground) {
    scheduleBackground(pushPromise);
  } else {
    await pushPromise;
  }
}

export async function dispatchExternalPushOnly(
  env: Env,
  db: DatabaseClient,
  userId: string,
  pushHint: UnifiedPushHint
): Promise<void> {
  if (typeof db.listNotificationEndpointsForUser !== 'function') return;

  try {
    const endpoints = await db.listNotificationEndpointsForUser(userId);
    if (!endpoints || endpoints.length === 0) return;

    const nowMs = Date.now();
    const isPrivate = Boolean(pushHint.isPrivate);
    const safeTitle = isPrivate ? 'MY CHATTING PRO' : pushHint.title;
    const safeBody = isPrivate ? 'New encrypted private update' : pushHint.body;
    const safeConversationId = isPrivate ? undefined : pushHint.conversationId;

    const httpsTargets = endpoints.filter(
      (e) => e.transport === 'unified_push' && e.endpoint_url && e.endpoint_url.startsWith('https://')
    );
    const fcmTargets = endpoints
      .filter((e) => e.transport === 'fcm' && e.endpoint_url && e.endpoint_url.trim().length >= 20)
      .map((e) => ({
        userId: e.user_id,
        deviceId: e.device_id,
        token: e.endpoint_url!.trim(),
      }));

    if (httpsTargets.length === 0 && fcmTargets.length === 0) return;

    const payloadObject: Record<string, unknown> = {
      eventId: pushHint.eventId,
      eventType: pushHint.eventType ?? '',
      category: pushHint.category,
      title: safeTitle,
      body: safeBody,
      conversationId: safeConversationId,
      messageId: isPrivate ? undefined : pushHint.messageId,
      senderName: isPrivate ? undefined : pushHint.senderName,
      callId: pushHint.callId,
      callType: pushHint.callType,
      callStatus: pushHint.callStatus,
      callerId: pushHint.callerId,
      callerName: pushHint.callerName,
      callerAvatarMediaId: pushHint.callerAvatarMediaId,
      alertType: pushHint.alertType,
      warningMessage: pushHint.warningMessage,
      isPrivate,
      timestampMs: nowMs,
    };

    const tasks: Promise<unknown>[] = [];

    if (httpsTargets.length > 0) {
      const serialized = JSON.stringify(payloadObject);
      tasks.push(
        ...httpsTargets.map((ep) =>
          fetch(ep.endpoint_url!, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: serialized,
          })
        )
      );
    }

    if (fcmTargets.length > 0) {
      const isCallInvite = pushHint.eventType === 'call.invite' || (pushHint.category === 'call' && !pushHint.callStatus);
      tasks.push(
        sendFcmDataMessages(env, fcmTargets, payloadObject, {
          ttlSeconds: isCallInvite ? 30 : 86_400,
          collapseKey: isCallInvite && pushHint.callId ? `call_${pushHint.callId}` : undefined,
          onUnregistered: async (target) => {
            if (typeof db.deleteNotificationEndpoint === 'function') {
              await db.deleteNotificationEndpoint(target.userId, target.deviceId);
            }
          },
        })
      );
    }

    await Promise.allSettled(tasks);
  } catch {
    // Non-blocking best-effort external push delivery
  }
}

export async function dispatchSecurityAlert(
  env: Env,
  db: DatabaseClient,
  userId: string,
  subType:
    | 'new_login'
    | 'login_pin_changed'
    | 'login_pin_reset'
    | 'recovery_code_updated'
    | 'session_revoked'
    | 'logout_all_devices'
    | 'suspicious_login_attempt'
    | 'account_deleted'
    | 'account_warning'
    | 'account_suspended',
  detail: Record<string, string | number | boolean> = {}
): Promise<void> {
  const now = Date.now();
  const eventId = `sec:${subType}:${now}:${crypto.randomUUID().slice(0, 8)}`;
  const envelope: RealtimeEnvelope = {
    eventId,
    type: 'security.alert',
    timestampMs: now,
    payload: {
      alertType: subType,
      subType,
      ...detail,
      atMs: now,
    },
  };

  const customMessage =
    typeof detail.warningMessage === 'string' && detail.warningMessage.trim().length > 0
      ? detail.warningMessage.trim()
      : null;

  const pushTitle =
    subType === 'account_suspended'
      ? 'Account Suspended'
      : subType === 'account_warning'
        ? 'Account Warning'
        : 'Security Alert';

  const pushBody =
    customMessage ??
    (subType === 'account_suspended'
      ? 'Your account has been suspended and this phone number is permanently blocked.'
      : subType === 'account_warning'
        ? 'Official warning from MY CHATTING PRO administration. Please follow safety rules.'
        : `Account security activity: ${subType.replace(/_/g, ' ')}`);

  await dispatchUserEventAndPush(env, db, userId, envelope, {
    category: 'security',
    eventType: 'security.alert',
    alertType: subType,
    warningMessage: customMessage ?? undefined,
    title: pushTitle,
    body: pushBody,
    eventId,
  }).catch(() => undefined);
}
