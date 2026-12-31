import { Context, Hono } from 'hono';
import { Env } from '../../config/env';
import { ApiError } from '../../middleware/errorHandler';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import { rateLimitMiddleware } from '../../middleware/rateLimit';
import { recordAuditLog } from '../../security/audit';
import { sha256Hex, timingSafeEqualBytes } from '../../security/jwt';
import { computeIsFreshlyOnline } from '../../utils/presence';
import { dispatchSecurityAlert } from '../notifications/pushDispatcher';
import { getSystemServerStatus, setSystemStatusCache } from '../system/systemStatus';

const encoder = new TextEncoder();

export const ownerRoutes = new Hono<{ Bindings: Env; Variables: AppVariables }>();

function formatOwnerPhone(phoneE164: string): string {
  const cleaned = (phoneE164 ?? '').trim();
  return cleaned.length > 0 ? cleaned : '—';
}

function parseOwnerAllowlist(raw: string | undefined): string[] {
  if (!raw) return [];
  return raw
    .split(',')
    .map((id) => id.trim())
    .filter(Boolean);
}

function sanitizeOwnerNote(raw: string | undefined, maxLen = 240): string | null {
  if (typeof raw !== 'string') return null;
  const cleaned = raw
    .replace(/[\u0000-\u001F\u007F]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, maxLen);
  return cleaned.length > 0 ? cleaned : null;
}

async function assertOwnerAuthorized(
  c: Context<{ Bindings: Env; Variables: AppVariables }>,
  auditPrefix: string
) {
  const auth = c.get('auth');
  const db = c.get('db');
  const clientIp = c.req.header('CF-Connecting-IP');

  const allowlist = parseOwnerAllowlist(c.env.OWNER_USER_IDS);
  const isAuthorizedOwner = auth.userRole === 'owner' || allowlist.includes(auth.userId);
  if (!isAuthorizedOwner) {
    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: `${auditPrefix}_forbidden_non_owner`,
      outcome: 'blocked',
      ip: clientIp,
    });
    throw new ApiError(
      403,
      'owner_access_denied',
      'Access denied. Only verified owner accounts can view Owner Monitor.'
    );
  }

  const configuredKey = c.env.OWNER_MONITOR_KEY?.trim() ?? '';
  if (!configuredKey) {
    throw new ApiError(
      503,
      'owner_monitor_not_configured',
      'OWNER_MONITOR_KEY secret is not configured on Cloudflare Worker.'
    );
  }

  const providedKey = c.req.header('X-Owner-Key')?.trim() ?? '';
  if (!providedKey) {
    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: `${auditPrefix}_missing_key`,
      outcome: 'blocked',
      ip: clientIp,
    });
    throw new ApiError(403, 'invalid_owner_key', 'Owner Monitor Key is required.');
  }

  const [expectedHash, providedHash] = await Promise.all([
    sha256Hex(configuredKey),
    sha256Hex(providedKey),
  ]);

  const match = timingSafeEqualBytes(encoder.encode(expectedHash), encoder.encode(providedHash));
  if (!match) {
    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: `${auditPrefix}_denied`,
      outcome: 'blocked',
      ip: clientIp,
    });
    throw new ApiError(403, 'invalid_owner_key', 'Incorrect Owner Monitor Key.');
  }

  return { auth, db, clientIp, allowlist };
}

/**
 * Owner-only App Usage & Active Users endpoint.
 * Defense-in-depth authorization:
 * 1. Valid authenticated JWT & active Supabase session (`authMiddleware`)
 * 2. IP + User scoped sliding-window rate limit
 * 3. Server-side Owner Identity Verification (`users.role = 'owner'` OR `OWNER_USER_IDS` allowlist)
 * 4. Constant-time `X-Owner-Key` secret verification (`OWNER_MONITOR_KEY`)
 * 5. Mandatory audit logging & owner-only full phone output — never exposes PIN hashes or message contents.
 */
ownerRoutes.get(
  '/activity',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_activity',
    maxRequests: 25,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp, allowlist } = await assertOwnerAuthorized(c, 'owner.activity');

    const rawSearch = (c.req.query('q') ?? '').trim().slice(0, 64);
    const rawStatus = (c.req.query('status') ?? 'all').trim().toLowerCase();
    const statusFilter: 'all' | 'online' | 'suspended' =
      rawStatus === 'online' || rawStatus === 'suspended' ? rawStatus : 'all';
    const pageRaw = Number.parseInt(c.req.query('page') ?? '1', 10);
    const limitRaw = Number.parseInt(c.req.query('limit') ?? '20', 10);
    const page = Number.isFinite(pageRaw) && pageRaw >= 1 ? pageRaw : 1;
    const limit = Number.isFinite(limitRaw) ? Math.min(Math.max(limitRaw, 1), 50) : 20;
    const offset = (page - 1) * limit;

    const now = Date.now();
    const last24hCutoff = now - 24 * 60 * 60 * 1000;

    if (typeof db.purgeExpiredResolvedReports === 'function') {
      const purgeReportsPromise = db.purgeExpiredResolvedReports(now).catch(() => undefined);
      try {
        c.executionCtx.waitUntil(purgeReportsPromise);
      } catch {
        void purgeReportsPromise;
      }
    }

    const snapshot = await db.getOwnerActivitySnapshot({
      search: rawSearch.length > 0 ? rawSearch : null,
      statusFilter,
      limit,
      offset,
      last24hCutoff,
      nowMs: now,
    });

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.activity_viewed',
      outcome: 'success',
      ip: clientIp,
      meta: { page, limit, statusFilter, hasSearch: rawSearch.length > 0 },
    });

    const mappedUsers = snapshot.users.map((row) => {
      const isSelf = row.user_id === auth.userId;
      const isEffectiveOwner =
        row.user_role === 'owner' || allowlist.includes(row.user_id) || isSelf;
      return {
        userId: row.user_id,
        displayName: row.display_name,
        countryIso2: row.country_iso2,
        maskedPhone: formatOwnerPhone(row.phone_e164),
        accountStatus: row.account_status ?? 'active',
        userRole: isEffectiveOwner ? 'owner' : (row.user_role ?? 'user'),
        isSelf,
        isOnline:
          row.account_status === 'suspended'
            ? false
            : computeIsFreshlyOnline(row.is_online, row.last_seen_ms, now),
      lastSeenMs: row.last_seen_ms,
      createdAtMs: row.created_at_ms,
      approxCity: row.approx_city ?? null,
      approxCountry: row.approx_country ?? null,
      approxLocationUpdatedAtMs: row.approx_location_updated_at_ms ?? null,
      banReason: row.ban_reason ?? null,
      bannedAtMs: row.banned_at_ms ?? null,
      latestDeviceName: row.latest_device_name ?? 'Android Device',
      latestPlatform: row.latest_platform ?? 'android',
      latestAppVersion: row.latest_app_version ?? '1.0.0',
      activeSessionCount: row.active_session_count,
      openReportsCount: row.open_reports_count ?? 0,
      };
    });

    return c.json({
      summary: {
        totalRegisteredUsers: snapshot.summary.total_registered_users ?? 0,
        currentlyOnlineUsers: snapshot.summary.currently_online_users ?? 0,
        activeLast24hUsers: snapshot.summary.active_last_24h_users ?? 0,
        activeSessionsCount: snapshot.summary.active_sessions_count ?? 0,
        suspendedUsersCount: snapshot.summary.suspended_users_count ?? 0,
        openReportsCount: snapshot.summary.open_reports_count ?? 0,
        generatedAtMs: now,
      },
      pagination: {
        page,
        limit,
        totalCount: snapshot.total_count ?? mappedUsers.length,
        hasMore: offset + mappedUsers.length < (snapshot.total_count ?? 0),
      },
      users: mappedUsers,
    });
  }
);

ownerRoutes.get(
  '/reports',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_reports',
    maxRequests: 25,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp, allowlist } = await assertOwnerAuthorized(c, 'owner.reports');

    const rawStatus = (c.req.query('status') ?? 'open').trim().toLowerCase();
    const status =
      rawStatus === 'open' ||
      rawStatus === 'reviewed' ||
      rawStatus === 'resolved' ||
      rawStatus === 'dismissed' ||
      rawStatus === 'all'
        ? rawStatus
        : 'open';
    const pageRaw = Number.parseInt(c.req.query('page') ?? '1', 10);
    const limitRaw = Number.parseInt(c.req.query('limit') ?? '25', 10);
    const page = Number.isFinite(pageRaw) && pageRaw >= 1 ? pageRaw : 1;
    const limit = Number.isFinite(limitRaw) ? Math.min(Math.max(limitRaw, 1), 50) : 25;
    const offset = (page - 1) * limit;

    if (typeof db.purgeExpiredResolvedReports === 'function') {
      await db.purgeExpiredResolvedReports(Date.now()).catch(() => undefined);
    }

    const snapshot = await db.getOwnerReportsSnapshot({
      status,
      limit,
      offset,
    });

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.reports_viewed',
      outcome: 'success',
      ip: clientIp,
      meta: { status, page, limit },
    });

    const mappedReports = (snapshot.reports ?? []).map((row) => {
      const targetIsSelf = row.target_user_id === auth.userId;
      const targetIsOwner =
        targetIsSelf ||
        allowlist.includes(row.target_user_id) ||
        (row as { target_user_role?: string }).target_user_role === 'owner';
      return {
        reportId: row.report_id,
        reporterUserId: row.reporter_user_id,
        reporterName: row.reporter_name,
        reporterMaskedPhone: formatOwnerPhone(row.reporter_phone_e164),
        targetUserId: row.target_user_id,
        targetName: row.target_name,
        targetMaskedPhone: formatOwnerPhone(row.target_phone_e164),
        targetAccountStatus: row.target_account_status,
        targetIsOwner,
        targetIsSelf,
        targetCountryIso2: row.target_country_iso2 ?? null,
        targetApproxCity: row.target_approx_city ?? null,
        targetApproxCountry: row.target_approx_country ?? null,
        messageId: row.message_id ?? null,
        reason: row.reason,
        details: row.details ?? null,
        status: row.status,
        createdAtMs: row.created_at_ms,
        resolvedAtMs: row.resolved_at_ms ?? null,
        resolutionNote: row.resolution_note ?? null,
      };
    });

    return c.json({
      openCount: snapshot.open_count ?? 0,
      pagination: {
        page,
        limit,
        totalCount: snapshot.total_count ?? mappedReports.length,
        hasMore: offset + mappedReports.length < (snapshot.total_count ?? 0),
      },
      reports: mappedReports,
    });
  }
);

ownerRoutes.post(
  '/reports/:reportId/status',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_report_mutate',
    maxRequests: 30,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp } = await assertOwnerAuthorized(c, 'owner.report_status');
    const reportId = (c.req.param('reportId') ?? '').trim();
    if (!reportId) {
      throw new ApiError(400, 'invalid_report_id', 'Report ID is required.');
    }

    const body = await c.req
      .json<{ status?: string; note?: string }>()
      .catch(() => ({ status: undefined, note: undefined }));
    const rawStatus = (body.status ?? '').trim().toLowerCase();
    if (
      rawStatus !== 'open' &&
      rawStatus !== 'reviewed' &&
      rawStatus !== 'resolved' &&
      rawStatus !== 'dismissed'
    ) {
      throw new ApiError(400, 'invalid_report_status', 'Invalid report status.');
    }

    const nowMs = Date.now();
    const note = sanitizeOwnerNote(body.note, 240);
    const updated = await db.updateReportStatus({
      reportId,
      status: rawStatus,
      adminUserId: auth.userId,
      note,
      nowMs,
    });
    if (!updated) {
      throw new ApiError(404, 'report_not_found', 'Report not found.');
    }

    if (typeof db.purgeExpiredResolvedReports === 'function') {
      const purgeReportsPromise = db.purgeExpiredResolvedReports(nowMs).catch(() => undefined);
      try {
        c.executionCtx.waitUntil(purgeReportsPromise);
      } catch {
        void purgeReportsPromise;
      }
    }

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.report_updated',
      outcome: 'success',
      ip: clientIp,
      meta: { reportId, status: rawStatus },
    });

    return c.json({ ok: true, reportId, status: rawStatus });
  }
);

ownerRoutes.post(
  '/users/:userId/warn',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_warn_user',
    maxRequests: 25,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp, allowlist } = await assertOwnerAuthorized(c, 'owner.warn');
    const targetUserId = (c.req.param('userId') ?? '').trim();
    if (!targetUserId) {
      throw new ApiError(400, 'invalid_user_id', 'Target user ID is required.');
    }

    const target = await db.findUserModerationTarget(targetUserId);
    if (!target) {
      throw new ApiError(404, 'user_not_found', 'Target user was not found.');
    }
    if (target.role === 'owner' || allowlist.includes(target.id) || target.id === auth.userId) {
      throw new ApiError(403, 'cannot_moderate_owner', 'Owner accounts cannot be moderated.');
    }

    const body = await c.req
      .json<{ message?: string; reportId?: string }>()
      .catch(() => ({ message: undefined, reportId: undefined }));

    const warningMessage =
      sanitizeOwnerNote(body.message, 240) ??
      'Official warning: A safety report was reviewed against your account. Repeated violations will permanently suspend and block your phone number.';
    const reportId = sanitizeOwnerNote(body.reportId, 80);

    const warningId = crypto.randomUUID();
    const nowMs = Date.now();

    await db.insertOfficialWarning({
      id: warningId,
      userId: target.id,
      warnedByUserId: auth.userId,
      reportId,
      message: warningMessage,
      createdAtMs: nowMs,
    });
    const purgePromise = db.purgeExpiredOfficialWarnings(nowMs).catch(() => undefined);
    try {
      c.executionCtx.waitUntil(purgePromise);
    } catch {
      void purgePromise;
    }

    await recordAuditLog(db, {
      userId: target.id,
      eventType: 'owner.user_warned',
      outcome: 'success',
      ip: clientIp,
      meta: {
        warningId,
        warningMessage,
        warnedByUserId: auth.userId,
        reportId: reportId ?? '',
      },
    });

    if (reportId) {
      await db
        .updateReportStatus({
          reportId,
          status: 'reviewed',
          adminUserId: auth.userId,
          note: `Warning sent: ${warningMessage}`.slice(0, 240),
          nowMs,
        })
        .catch(() => undefined);
    }

    // Push realtime WS-only event to user's official "Tawhid Sheikh" chat (NO system notification)
    try {
      const stub = c.env.USER_COORDINATOR.get(
        c.env.USER_COORDINATOR.idFromName(target.id)
      );
      const pushPromise = stub.fetch('https://do.internal/internal/push', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          eventId: crypto.randomUUID(),
          type: 'official.warning',
          timestampMs: nowMs,
          payload: {
            warningId,
            message: warningMessage,
            createdAtMs: nowMs,
          },
        }),
      });
      try {
        c.executionCtx.waitUntil(pushPromise.catch(() => undefined));
      } catch {
        await pushPromise.catch(() => undefined);
      }
    } catch {
      // Warning is already persisted in Supabase; user will see it on refresh/open
    }

    return c.json({
      ok: true,
      warningId,
      userId: target.id,
      warningMessage,
      createdAtMs: nowMs,
    });
  }
);

ownerRoutes.get(
  '/warnings',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_list_warnings',
    maxRequests: 60,
    windowMs: 60_000,
    blockMs: 120_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { db } = await assertOwnerAuthorized(c, 'owner.warnings');
    const nowMs = Date.now();
    await db.purgeExpiredOfficialWarnings(nowMs).catch(() => undefined);
    const rows = await db.listAllOfficialWarningsForOwner(120, nowMs);
    const warnings = rows.map((row) => {
      const profileRaw = row.users?.user_profiles;
      const profile = Array.isArray(profileRaw) ? profileRaw[0] : profileRaw;
      const displayName =
        profile?.display_name && profile.display_name.trim().length > 0
          ? profile.display_name.trim()
          : 'User';
      return {
        id: row.id,
        userId: row.user_id,
        userDisplayName: displayName,
        userMaskedPhone: formatOwnerPhone(row.users?.phone_e164 ?? ''),
        userAvatarMediaId: profile?.avatar_media_id ?? null,
        reportId: row.report_id ?? null,
        message: row.message,
        createdAtMs: Number(row.created_at_ms ?? 0),
        readAtMs:
          row.read_at_ms !== null && row.read_at_ms !== undefined ? Number(row.read_at_ms) : null,
        replyText: row.reply_text ?? null,
        replyImageBase64: row.reply_image_base64 ?? null,
        replyImageMime: row.reply_image_mime ?? null,
        repliedAtMs:
          row.replied_at_ms !== null && row.replied_at_ms !== undefined
            ? Number(row.replied_at_ms)
            : null,
      };
    });
    return c.json({ warnings });
  }
);

ownerRoutes.delete(
  '/warnings/:warningId',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_delete_warning',
    maxRequests: 30,
    windowMs: 60_000,
    blockMs: 120_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp } = await assertOwnerAuthorized(c, 'owner.warning_delete');
    const warningId = (c.req.param('warningId') ?? '').trim();
    if (!warningId) {
      throw new ApiError(400, 'invalid_warning_id', 'Warning ID is required.');
    }

    const deleted = await db.deleteOfficialWarningById(warningId);
    if (!deleted) {
      throw new ApiError(404, 'warning_not_found', 'Warning not found.');
    }

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.warning_deleted',
      outcome: 'success',
      ip: clientIp,
      meta: {
        warningId,
        targetUserId: deleted.user_id,
      },
    });

    // Trigger realtime refresh of the target user's official "Tawhid Sheikh" chat
    try {
      const stub = c.env.USER_COORDINATOR.get(
        c.env.USER_COORDINATOR.idFromName(deleted.user_id)
      );
      const pushPromise = stub.fetch('https://do.internal/internal/push', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          eventId: crypto.randomUUID(),
          type: 'official.warning',
          timestampMs: Date.now(),
          payload: {
            warningId,
            deleted: true,
          },
        }),
      });
      try {
        c.executionCtx.waitUntil(pushPromise.catch(() => undefined));
      } catch {
        await pushPromise.catch(() => undefined);
      }
    } catch {
      // Deletion already succeeded in Supabase
    }

    return c.json({ ok: true, warningId });
  }
);

ownerRoutes.post(
  '/users/:userId/suspend',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_suspend_user',
    maxRequests: 20,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp, allowlist } = await assertOwnerAuthorized(c, 'owner.suspend');
    const targetUserId = (c.req.param('userId') ?? '').trim();
    if (!targetUserId) {
      throw new ApiError(400, 'invalid_user_id', 'Target user ID is required.');
    }

    const target = await db.findUserModerationTarget(targetUserId);
    if (!target) {
      throw new ApiError(404, 'user_not_found', 'Target user was not found.');
    }
    if (target.role === 'owner' || allowlist.includes(target.id) || target.id === auth.userId) {
      throw new ApiError(403, 'cannot_suspend_owner', 'Owner accounts cannot be suspended.');
    }

    const body = await c.req
      .json<{ reason?: string; reportId?: string }>()
      .catch(() => ({ reason: undefined, reportId: undefined }));

    const reason =
      sanitizeOwnerNote(body.reason, 240) ??
      'Account suspended for safety violations. Your phone number has been permanently blocked from creating a new account.';
    const reportId = sanitizeOwnerNote(body.reportId, 80);
    const now = Date.now();

    const suspended = await db.suspendUserAccountTx({
      targetUserId: target.id,
      bannedByUserId: auth.userId,
      reason,
      reportId,
      nowMs: now,
    });
    if (!suspended) {
      throw new ApiError(404, 'user_not_found', 'Target user was not found.');
    }

    // Dispatch urgent suspension + permanent phone block warning to DO & UnifiedPush while endpoints exist
    await dispatchSecurityAlert(c.env, db, target.id, 'account_suspended', {
      warningMessage: reason,
      deviceName: reason,
      permanentPhoneBan: true,
    });

    await db.deleteAllNotificationEndpointsForUser(target.id).catch(() => undefined);

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.user_suspended',
      outcome: 'success',
      ip: clientIp,
      meta: {
        targetUserId: target.id,
        permanentPhoneBan: true,
        reason,
        reportId: reportId ?? '',
      },
    });

    return c.json({
      ok: true,
      userId: target.id,
      accountStatus: 'suspended',
      permanentPhoneBan: true,
    });
  }
);

ownerRoutes.post(
  '/users/:userId/unsuspend',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_unsuspend_user',
    maxRequests: 20,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp } = await assertOwnerAuthorized(c, 'owner.unsuspend');
    const targetUserId = (c.req.param('userId') ?? '').trim();
    if (!targetUserId) {
      throw new ApiError(400, 'invalid_user_id', 'Target user ID is required.');
    }

    const now = Date.now();
    let restored = await db.unsuspendUserAccountTx({
      targetUserId,
      nowMs: now,
    });
    if (!restored && typeof db.unbanPhoneAndRestoreTx === 'function') {
      const txRes = await db.unbanPhoneAndRestoreTx({
        userId: targetUserId,
        nowMs: now,
      });
      if (txRes && (txRes.unbanned_phone_e164 || txRes.restored_user_id)) {
        restored = {
          user_id: txRes.restored_user_id ?? targetUserId,
          phone_e164: txRes.unbanned_phone_e164 ?? '',
        };
      }
    }
    if (!restored) {
      throw new ApiError(404, 'user_not_found', 'Target user was not found.');
    }

    // Remove the restored user's resolved/dismissed reports immediately once fixed
    if (typeof db.deleteResolvedReportsForUser === 'function') {
      await db.deleteResolvedReportsForUser(targetUserId).catch(() => undefined);
    }

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.user_unsuspended',
      outcome: 'success',
      ip: clientIp,
      meta: {
        targetUserId,
      },
    });

    return c.json({
      ok: true,
      userId: targetUserId,
      accountStatus: 'active',
      permanentPhoneBan: false,
    });
  }
);

ownerRoutes.get(
  '/banned-phones',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_banned_phones',
    maxRequests: 25,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp } = await assertOwnerAuthorized(c, 'owner.banned_phones');

    const rawSearch = (c.req.query('q') ?? '').trim().slice(0, 64);
    const pageRaw = Number.parseInt(c.req.query('page') ?? '1', 10);
    const limitRaw = Number.parseInt(c.req.query('limit') ?? '25', 10);
    const page = Number.isFinite(pageRaw) && pageRaw >= 1 ? pageRaw : 1;
    const limit = Number.isFinite(limitRaw) ? Math.min(Math.max(limitRaw, 1), 50) : 25;
    const offset = (page - 1) * limit;

    const snapshot =
      typeof db.getOwnerBannedPhonesSnapshot === 'function'
        ? await db.getOwnerBannedPhonesSnapshot({
            search: rawSearch.length > 0 ? rawSearch : null,
            limit,
            offset,
          })
        : { total_count: 0, banned_phones: [] };

    const mapped = await Promise.all(
      (snapshot.banned_phones ?? []).map(async (row) => ({
        banId: await sha256Hex(row.phone_e164),
        userId: row.user_id ?? null,
        displayName: row.display_name || 'Blocked Phone',
        countryIso2: row.country_iso2 ?? '',
        maskedPhone: formatOwnerPhone(row.phone_e164),
        accountStatus: row.account_status ?? 'banned_only',
        reason: row.reason ?? null,
        bannedAtMs: row.banned_at_ms ?? 0,
      }))
    );

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.banned_phones_viewed',
      outcome: 'success',
      ip: clientIp,
      meta: { page, limit, hasSearch: rawSearch.length > 0, count: mapped.length },
    });

    return c.json({
      pagination: {
        page,
        limit,
        totalCount: snapshot.total_count ?? mapped.length,
        hasMore: offset + mapped.length < (snapshot.total_count ?? 0),
      },
      bannedPhones: mapped,
    });
  }
);

ownerRoutes.post(
  '/banned-phones/unban',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_unban_phone',
    maxRequests: 25,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp } = await assertOwnerAuthorized(c, 'owner.unban_phone');

    const body = await c.req
      .json<{ banId?: string; userId?: string }>()
      .catch(() => ({ banId: undefined, userId: undefined }));

    const cleanBanId = (body.banId ?? '').trim();
    const cleanUserId = (body.userId ?? '').trim();
    if (!cleanBanId && !cleanUserId) {
      throw new ApiError(400, 'invalid_unban_target', 'A banned phone ID or user ID is required.');
    }

    let matchedPhone: string | null = null;
    let matchedUserId: string | null = cleanUserId || null;

    if (cleanBanId && typeof db.listAllBannedPhones === 'function') {
      const candidates = await db.listAllBannedPhones();
      for (const candidate of candidates) {
        const hash = await sha256Hex(candidate.phone_e164);
        if (hash === cleanBanId) {
          matchedPhone = candidate.phone_e164;
          if (!matchedUserId && candidate.user_id) {
            matchedUserId = candidate.user_id;
          }
          break;
        }
      }
      if (!matchedPhone && !matchedUserId) {
        throw new ApiError(404, 'user_not_found', 'Banned phone number entry was not found.');
      }
    }

    const now = Date.now();
    let finalUserId: string | null = matchedUserId;
    let finalStatus = 'active';

    if (typeof db.unbanPhoneAndRestoreTx === 'function') {
      const txRes = await db.unbanPhoneAndRestoreTx({
        phoneE164: matchedPhone,
        userId: matchedUserId,
        nowMs: now,
      });
      if (!txRes || (!txRes.unbanned_phone_e164 && !txRes.restored_user_id)) {
        throw new ApiError(404, 'user_not_found', 'Banned phone number entry was not found.');
      }
      finalUserId = txRes.restored_user_id ?? finalUserId;
      finalStatus = txRes.account_status || 'unbanned';
    } else if (matchedUserId) {
      const restored = await db.unsuspendUserAccountTx({ targetUserId: matchedUserId, nowMs: now });
      if (!restored) {
        throw new ApiError(404, 'user_not_found', 'Target user was not found.');
      }
    } else {
      throw new ApiError(404, 'user_not_found', 'Banned phone number entry was not found.');
    }

    // Remove the restored user's resolved/dismissed reports immediately once unbanned/fixed
    if (finalUserId && typeof db.deleteResolvedReportsForUser === 'function') {
      await db.deleteResolvedReportsForUser(finalUserId).catch(() => undefined);
    }

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: 'owner.phone_unbanned',
      outcome: 'success',
      ip: clientIp,
      meta: {
        restoredUserId: finalUserId ?? '',
        hasBanId: Boolean(cleanBanId),
      },
    });

    return c.json({
      ok: true,
      userId: finalUserId,
      accountStatus: finalStatus,
      permanentPhoneBan: false,
    });
  }
);

ownerRoutes.get(
  '/server-status',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_server_status_get',
    maxRequests: 30,
    windowMs: 60_000,
    blockMs: 120_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { db } = await assertOwnerAuthorized(c, 'owner.server_status_get');
    const status = await getSystemServerStatus(db);
    return c.json(status);
  }
);

ownerRoutes.post(
  '/server-status',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'owner_server_status_set',
    maxRequests: 20,
    windowMs: 60_000,
    blockMs: 300_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const { auth, db, clientIp } = await assertOwnerAuthorized(c, 'owner.server_status_set');
    const body = await c.req
      .json<{ isOnline?: boolean }>()
      .catch(() => ({ isOnline: undefined }));
    if (typeof body.isOnline !== 'boolean') {
      throw new ApiError(400, 'invalid_request', 'Boolean isOnline is required.');
    }

    const now = Date.now();
    if (typeof db.setSystemServerOnline !== 'function') {
      throw new ApiError(503, 'server_error', 'Server status storage unavailable.');
    }

    await db.setSystemServerOnline(body.isOnline, auth.userId, now);
    setSystemStatusCache({ isOnline: body.isOnline, updatedAtMs: now });

    await recordAuditLog(db, {
      userId: auth.userId,
      eventType: body.isOnline ? 'owner.server_restored' : 'owner.server_shutdown',
      outcome: 'success',
      ip: clientIp,
      meta: { isOnline: body.isOnline },
    });

    // Notify all currently online users immediately via Durable Objects (non-blocking)
    const broadcastTask = (async () => {
      try {
        const snapshot = await db.getOwnerActivitySnapshot({
          search: null,
          statusFilter: 'online',
          limit: 200,
          offset: 0,
          last24hCutoff: now - 24 * 60 * 60 * 1000,
          nowMs: now,
        });
        const envelope = {
          eventId: crypto.randomUUID(),
          type: 'system.maintenance',
          timestampMs: now,
          payload: {
            isOnline: body.isOnline,
            updatedAtMs: now,
          },
        };
        await Promise.allSettled(
          (snapshot.users ?? [])
            .filter((u) => u.user_id !== auth.userId)
            .map((u) => {
              const stub = c.env.USER_COORDINATOR.get(
                c.env.USER_COORDINATOR.idFromName(u.user_id)
              );
              return stub.fetch('https://do.internal/internal/push', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(envelope),
              });
            })
        );
      } catch {
        // Broadcast best-effort; REST middleware + status endpoint enforce shutdown reliably
      }
    })();

    try {
      c.executionCtx.waitUntil(broadcastTask);
    } catch {
      void broadcastTask;
    }

    return c.json({
      ok: true,
      isOnline: body.isOnline,
      updatedAtMs: now,
    });
  }
);


