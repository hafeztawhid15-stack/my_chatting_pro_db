import { Hono } from 'hono';
import { Env } from '../../config/env';
import { UniqueViolationError } from '../../database/supabase';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import { rateLimitMiddleware } from '../../middleware/rateLimit';
import { ApiError } from '../../middleware/errorHandler';
import { recordAuditLog } from '../../security/audit';
import { dispatchUserEventAndPush } from '../notifications/pushDispatcher';

export const reportsRoutes = new Hono<{ Bindings: Env; Variables: AppVariables }>();

const ALLOWED_REPORT_REASONS: Record<string, string> = {
  spam: 'Spam',
  abuse: 'Abuse',
  harassment: 'Harassment',
  other: 'Other',
};

reportsRoutes.post(
  '/',
  authMiddleware,
  rateLimitMiddleware({ prefix: 'abuse_report', maxRequests: 10, windowMs: 300_000, keyScope: 'ip_and_user' }),
  async (c) => {
    const auth = c.get('auth');
    const db = c.get('db');
    const body = await c.req.json<{
      targetUserId?: string;
      messageId?: string | null;
      reason?: string;
      details?: string | null;
    }>();

    const targetUserId = (body.targetUserId ?? '').trim();
    const rawReason = (body.reason ?? '').trim().slice(0, 64);
    const normalizedReason = ALLOWED_REPORT_REASONS[rawReason.toLowerCase()] ?? (rawReason ? 'Other' : '');

    if (!targetUserId || !normalizedReason) {
      throw new ApiError(400, 'invalid_report', 'Target user ID and report reason are required.');
    }
    if (targetUserId === auth.userId) {
      throw new ApiError(400, 'invalid_report', 'You cannot report your own account.');
    }

    if (typeof db.findUserModerationTarget === 'function') {
      const targetUser = await db.findUserModerationTarget(targetUserId).catch(() => null);
      if (!targetUser) {
        throw new ApiError(404, 'user_not_found', 'Reported user was not found.');
      }
    }

    const reportId = crypto.randomUUID();
    const nowMs = Date.now();
    let isDuplicate = false;
    try {
      await db.insertReport({
        id: reportId,
        reporterId: auth.userId,
        targetUserId,
        messageId: body.messageId ?? null,
        reason: normalizedReason,
        details: body.details ? body.details.trim().slice(0, 500) : null,
        createdAtMs: nowMs,
      });
    } catch (err) {
      if (err instanceof UniqueViolationError) {
        isDuplicate = true;
      } else {
        throw err;
      }
    }

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'safety.report_submitted',
      outcome: 'success',
      ip: c.req.header('CF-Connecting-IP'),
      meta: { hasMessageId: Boolean(body.messageId), reason: normalizedReason, deduplicated: isDuplicate },
    });

    if (!isDuplicate) {
      const ownerIds = (c.env.OWNER_USER_IDS ?? '')
        .split(',')
        .map((id) => id.trim())
        .filter((id) => id.length > 0 && id !== auth.userId);
      if (ownerIds.length > 0 && c.env.USER_COORDINATOR) {
        await Promise.allSettled(
          ownerIds.map((ownerId) =>
            dispatchUserEventAndPush(
              c.env,
              db,
              ownerId,
              {
                eventId: `owner_rep:${reportId}`,
                type: 'owner.report_new',
                timestampMs: nowMs,
                payload: {
                  reportId,
                  reason: normalizedReason,
                },
              },
              {
                category: 'account',
                eventType: 'owner.report_new',
                title: 'New Safety Report',
                body: `New ${normalizedReason} report submitted. Open Owner Monitor to review.`,
                eventId: `owner_rep:${reportId}`,
              }
            ).catch(() => undefined)
          )
        );
      }
    }

    return c.json({ reportId, status: 'open', reason: normalizedReason }, isDuplicate ? 200 : 201);
  }
);
