import { Env, getIntEnv } from '../../config/env';
import { LOCKOUT_DURATION_MS, MAX_PIN_ATTEMPTS_BEFORE_LOCK } from '../../config/constants';
import { DatabaseClient } from '../../database/supabase';
import { ApiError } from '../../middleware/errorHandler';
import { recordAuditLog } from '../../security/audit';
import { sha256Hex, signJwt, timingSafeEqualBytes, verifyJwt } from '../../security/jwt';
import {
  isValidFiveDigitPin,
  isValidSixDigitOtp,
  maskEmailAddress,
  normalizeEmail,
  normalizePhoneE164,
  sanitizeDisplayName,
} from '../../security/validation';
import { dispatchSecurityAlert } from '../notifications/pushDispatcher';
import { ApproxGeoLocation } from '../../utils/geo';
import { resolveEmailDeliveryConfig, sendPinResetOtpEmail } from './email.service';
import { hashPin, verifyPin } from './pin.crypto';

const PIN_RESET_OTP_TTL_MS = 60_000; // Strictly 1 minute (60 seconds)
const PIN_RESET_OTP_COOLDOWN_MS = 55_000;
const PIN_RESET_OTP_MAX_ATTEMPTS = 5;
const PIN_RESET_TOKEN_TTL_SECONDS = 300; // 5 minutes for Steps 3-4

function generateSixDigitOtp(): string {
  // Rejection sampling prevents modulo bias
  const buf = new Uint32Array(1);
  const limit = 4_294_000_000; // largest multiple of 1_000_000 <= 2^32
  let value = 0;
  do {
    crypto.getRandomValues(buf);
    value = buf[0] ?? 0;
  } while (value >= limit);
  return String(value % 1_000_000).padStart(6, '0');
}

async function computeOtpHashHex(otp: string, otpId: string, pepper: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    'raw',
    enc.encode(pepper),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('HMAC', key, enc.encode(`${otpId}:${otp}`));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

function hexToBytes(hex: string): Uint8Array {
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

export interface AuthTokenBundle {
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
  user: {
    id: string;
    phoneE164: string;
    displayName: string;
    about: string;
    avatarMediaId: string | null;
    phoneVerified: boolean;
  };
}

const DEFAULT_PERSISTENT_REFRESH_TTL_SECONDS = 31_536_000; // 365 days rolling session persistence

interface GraceRotatedBundle {
  rotatedAtMs: number;
  accessToken: string;
  refreshToken: string;
  expiresInSeconds: number;
}

const recentRefreshGrace = new Map<string, GraceRotatedBundle>();

export class AuthService {
  constructor(
    private readonly env: Env,
    private readonly db: DatabaseClient
  ) {}

  private async assertPhoneNotBanned(
    phoneE164: string,
    clientIp: string | null | undefined,
    auditEventType: string
  ): Promise<void> {
    if (typeof this.db.isPhoneBanned !== 'function') return;
    const banned = await this.db.isPhoneBanned(phoneE164);
    if (banned) {
      await recordAuditLog(this.db, {
        eventType: auditEventType,
        outcome: 'blocked',
        ip: clientIp,
      });
      const reasonText =
        typeof banned === 'object' && banned !== null && typeof banned.reason === 'string' && banned.reason.trim()
          ? ` Reason: ${banned.reason.trim()}`
          : '';
      throw new ApiError(
        403,
        'account_suspended',
        `This phone number has been permanently suspended and cannot create or access an account.${reasonText}`
      );
    }
  }

  private async saveApproxGeo(userId: string, approxGeo?: ApproxGeoLocation): Promise<void> {
    if (!approxGeo || (!approxGeo.city && !approxGeo.country)) return;
    if (typeof this.db.updateUserApproxLocation !== 'function') return;
    await this.db
      .updateUserApproxLocation(userId, approxGeo.city, approxGeo.country, Date.now())
      .catch(() => undefined);
  }

  async checkPhoneAvailable(input: {
    phone: string;
    clientIp?: string | null;
  }): Promise<{ available: boolean; phoneE164: string }> {
    const phoneE164 = normalizePhoneE164(input.phone);
    if (!phoneE164) {
      throw new ApiError(400, 'invalid_phone', 'Please provide a valid E.164 phone number.');
    }

    await this.assertPhoneNotBanned(phoneE164, input.clientIp, 'auth.check_phone_banned');

    const existing = await this.db.findAnyUserByPhone(phoneE164);
    if (existing) {
      if (existing.account_status === 'suspended') {
        await recordAuditLog(this.db, {
          userId: existing.id,
          eventType: 'auth.check_phone_suspended',
          outcome: 'blocked',
          ip: input.clientIp,
        });
        throw new ApiError(
          403,
          'account_suspended',
          'This phone number has been permanently suspended and cannot create or access an account.'
        );
      }
      await recordAuditLog(this.db, {
        userId: existing.id,
        eventType: 'auth.check_phone_duplicate',
        outcome: 'blocked',
        ip: input.clientIp,
      });
      return { available: false, phoneE164 };
    }
    return { available: true, phoneE164 };
  }

  async register(input: {
    phone: string;
    countryIso2: string;
    callingCode: string;
    pin: string;
    confirmPin: string;
    displayName?: string;
    email?: string;
    deviceName?: string;
    appVersion?: string;
    clientIp?: string | null;
    approxGeo?: ApproxGeoLocation;
  }): Promise<AuthTokenBundle> {
    const phoneE164 = normalizePhoneE164(input.phone);
    if (!phoneE164) {
      throw new ApiError(400, 'invalid_phone', 'Please provide a valid E.164 phone number.');
    }
    if (!isValidFiveDigitPin(input.pin)) {
      throw new ApiError(400, 'invalid_pin', 'PIN must be exactly 5 digits.');
    }
    if (input.pin !== input.confirmPin) {
      throw new ApiError(400, 'pin_mismatch', 'PIN confirmation does not match.');
    }
    const rawEmail = (input.email ?? '').trim();
    let cleanEmail: string | null = null;
    if (rawEmail.length > 0) {
      cleanEmail = normalizeEmail(rawEmail);
      if (!cleanEmail) {
        throw new ApiError(400, 'invalid_email', 'Please enter a valid email address.');
      }
      if (typeof this.db.findUserByEmail === 'function') {
        const emailOwner = await this.db.findUserByEmail(cleanEmail).catch(() => null);
        if (emailOwner) {
          throw new ApiError(
            409,
            'email_already_in_use',
            'This email address is already linked to another account.'
          );
        }
      }
    }

    await this.assertPhoneNotBanned(phoneE164, input.clientIp, 'auth.register_banned_phone_blocked');

    const existing = await this.db.findAnyUserByPhone(phoneE164);
    if (existing) {
      if (existing.account_status === 'suspended') {
        await recordAuditLog(this.db, {
          userId: existing.id,
          eventType: 'auth.register_suspended_blocked',
          outcome: 'blocked',
          ip: input.clientIp,
        });
        throw new ApiError(
          403,
          'account_suspended',
          'This phone number has been permanently suspended and cannot create a new account.'
        );
      }
      await recordAuditLog(this.db, {
        userId: existing.id,
        eventType: 'auth.register_duplicate_blocked',
        outcome: 'blocked',
        ip: input.clientIp,
      });
      throw new ApiError(
        409,
        'duplicate_account',
        'An account with this phone number already exists. You cannot create a second account with the same number.'
      );
    }

    const displayName =
      sanitizeDisplayName(input.displayName ?? '') ??
      `User ${phoneE164.slice(-4)}`;
    const userId = crypto.randomUUID();
    const deviceId = crypto.randomUUID();
    const sessionId = crypto.randomUUID();
    const now = Date.now();
    const pinHash = await hashPin(input.pin, this.env.PIN_PEPPER);

    const accessTtl = getIntEnv(this.env.ACCESS_TOKEN_TTL_SECONDS, 900);
    const refreshTtl = getIntEnv(this.env.REFRESH_TOKEN_TTL_SECONDS, DEFAULT_PERSISTENT_REFRESH_TTL_SECONDS);
    const accessToken = await signJwt(
      { sub: userId, did: deviceId, sid: sessionId, typ: 'access' },
      this.env.JWT_ACCESS_SECRET,
      accessTtl
    );
    const refreshToken = await signJwt(
      { sub: userId, did: deviceId, sid: sessionId, typ: 'refresh' },
      this.env.JWT_REFRESH_SECRET,
      refreshTtl
    );
    const refreshHash = await sha256Hex(refreshToken);

    try {
      await this.db.registerUserAccount({
        userId,
        phoneE164,
        countryIso2: input.countryIso2.toUpperCase().slice(0, 2),
        callingCode: input.callingCode.slice(0, 8),
        pinHash,
        displayName,
        deviceId,
        deviceName: (input.deviceName ?? 'Android Device').slice(0, 80),
        appVersion: (input.appVersion ?? '1.0.0').slice(0, 24),
        sessionId,
        refreshHash,
        expiresAtMs: now + refreshTtl * 1000,
        nowMs: now,
      });
    } catch (err) {
      if (err instanceof Error && err.name === 'UniqueViolationError') {
        throw new ApiError(
          409,
          'duplicate_account',
          'An account with this phone number already exists. You cannot create a second account with the same number.'
        );
      }
      throw err;
    }

    if (cleanEmail && typeof this.db.updateUserEmail === 'function') {
      await this.db.updateUserEmail(userId, cleanEmail, now).catch(() => undefined);
    }

    await this.saveApproxGeo(userId, input.approxGeo);

    await recordAuditLog(this.db, {
      userId,
      eventType: 'auth.register',
      outcome: 'success',
      ip: input.clientIp,
    });

    return {
      accessToken,
      refreshToken,
      expiresInSeconds: accessTtl,
      user: {
        id: userId,
        phoneE164,
        displayName,
        about: 'Available on MY CHATTING PRO',
        avatarMediaId: null,
        phoneVerified: false,
      },
    };
  }

  async login(input: {
    phone: string;
    pin: string;
    deviceName?: string;
    appVersion?: string;
    clientIp?: string | null;
    approxGeo?: ApproxGeoLocation;
  }): Promise<AuthTokenBundle> {
    const phoneE164 = normalizePhoneE164(input.phone);
    if (!phoneE164) {
      throw new ApiError(400, 'invalid_phone', 'Please provide a valid phone number.');
    }
    if (!isValidFiveDigitPin(input.pin)) {
      throw new ApiError(400, 'invalid_pin', 'PIN must be exactly 5 digits.');
    }

    await this.assertPhoneNotBanned(phoneE164, input.clientIp, 'auth.login_banned_phone_blocked');

    const user = await this.db.findActiveUserByPhone(phoneE164);
    if (!user) {
      const anyUser = await this.db.findAnyUserByPhone(phoneE164).catch(() => null);
      if (anyUser?.account_status === 'suspended') {
        await recordAuditLog(this.db, {
          userId: anyUser.id,
          eventType: 'auth.login_suspended_blocked',
          outcome: 'blocked',
          ip: input.clientIp,
        });
        throw new ApiError(
          403,
          'account_suspended',
          'Your account has been suspended and this phone number is permanently blocked.'
        );
      }
      await recordAuditLog(this.db, {
        eventType: 'auth.login_unknown_account',
        outcome: 'failure',
        ip: input.clientIp,
      });
      throw new ApiError(404, 'account_not_found', 'No account found for this phone number.');
    }

    const now = Date.now();
    if (user.locked_until_ms && user.locked_until_ms > now) {
      const retryAfterSeconds = Math.ceil((user.locked_until_ms - now) / 1000);
      await recordAuditLog(this.db, {
        userId: user.id,
        eventType: 'auth.login_locked',
        outcome: 'blocked',
        ip: input.clientIp,
      });
      throw new ApiError(429, 'account_locked', 'Too many wrong PIN attempts. Account temporarily locked.', {
        retryAfterSeconds,
      });
    }

    const pinValid = await verifyPin(input.pin, user.pin_hash, this.env.PIN_PEPPER);
    if (!pinValid) {
      const nextCount = user.failed_login_count + 1;
      const shouldLock = nextCount >= MAX_PIN_ATTEMPTS_BEFORE_LOCK;
      const multiplier = shouldLock ? Math.pow(2, Math.min(nextCount - MAX_PIN_ATTEMPTS_BEFORE_LOCK, 4)) : 1;
      const lockDurationMs = shouldLock ? LOCKOUT_DURATION_MS * multiplier : null;
      const lockedUntil = lockDurationMs !== null ? now + lockDurationMs : null;

      await this.db.recordFailedLogin(user.id, nextCount, lockedUntil, now);
      await recordAuditLog(this.db, {
        userId: user.id,
        eventType: 'auth.login_wrong_pin',
        outcome: 'failure',
        ip: input.clientIp,
        meta: { failedCount: nextCount, locked: shouldLock },
      });
      if (nextCount >= 3) {
        await dispatchSecurityAlert(this.env, this.db, user.id, 'suspicious_login_attempt', {
          failedCount: nextCount,
        });
      }
      if (shouldLock && lockDurationMs !== null) {
        throw new ApiError(429, 'account_locked', 'Account temporarily locked due to repeated invalid PIN attempts.', {
          retryAfterSeconds: Math.ceil(lockDurationMs / 1000),
        });
      }
      throw new ApiError(401, 'wrong_pin', 'Incorrect 5-digit PIN.');
    }

    const profile = await this.db.getUserProfileBasic(user.id);

    const deviceId = crypto.randomUUID();
    const sessionId = crypto.randomUUID();
    const accessTtl = getIntEnv(this.env.ACCESS_TOKEN_TTL_SECONDS, 900);
    const refreshTtl = getIntEnv(this.env.REFRESH_TOKEN_TTL_SECONDS, DEFAULT_PERSISTENT_REFRESH_TTL_SECONDS);
    const accessToken = await signJwt(
      { sub: user.id, did: deviceId, sid: sessionId, typ: 'access' },
      this.env.JWT_ACCESS_SECRET,
      accessTtl
    );
    const refreshToken = await signJwt(
      { sub: user.id, did: deviceId, sid: sessionId, typ: 'refresh' },
      this.env.JWT_REFRESH_SECRET,
      refreshTtl
    );
    const refreshHash = await sha256Hex(refreshToken);

    const cleanDeviceName = (input.deviceName ?? 'Android Device').slice(0, 80);
    const cleanAppVersion = (input.appVersion ?? '1.0.0').slice(0, 24);

    await this.db.completeLoginSession({
      userId: user.id,
      deviceId,
      deviceName: cleanDeviceName,
      appVersion: cleanAppVersion,
      sessionId,
      refreshHash,
      expiresAtMs: now + refreshTtl * 1000,
      nowMs: now,
    });

    await recordAuditLog(this.db, {
      userId: user.id,
      eventType: 'auth.login',
      outcome: 'success',
      ip: input.clientIp,
      meta: {
        deviceName: cleanDeviceName.slice(0, 60),
        appVersion: cleanAppVersion,
        sessionId,
        loginAtMs: now,
      },
    });

    await this.saveApproxGeo(user.id, input.approxGeo);

    await dispatchSecurityAlert(this.env, this.db, user.id, 'new_login', {
      deviceName: cleanDeviceName.slice(0, 60),
      appVersion: cleanAppVersion,
      sessionId,
      loginAtMs: now,
    });

    return {
      accessToken,
      refreshToken,
      expiresInSeconds: accessTtl,
      user: {
        id: user.id,
        phoneE164: user.phone_e164,
        displayName: profile?.display_name ?? 'MY CHATTING PRO User',
        about: profile?.about_text ?? 'Available on MY CHATTING PRO',
        avatarMediaId: profile?.avatar_media_id ?? null,
        phoneVerified: false,
      },
    };
  }

  async refresh(
    refreshToken: string,
    clientIp?: string | null,
    approxGeo?: ApproxGeoLocation
  ): Promise<{
    accessToken: string;
    refreshToken: string;
    expiresInSeconds: number;
  }> {
    const payload = await verifyJwt(refreshToken, this.env.JWT_REFRESH_SECRET, 'refresh');
    if (!payload) {
      throw new ApiError(401, 'invalid_refresh_token', 'Invalid or expired refresh token.');
    }

    const tokenHash = await sha256Hex(refreshToken);
    const session = await this.db.getSessionById(payload.sid);

    const now = Date.now();
    if (!session || session.revoked_at_ms !== null || session.expires_at_ms < now) {
      throw new ApiError(401, 'session_revoked', 'Session has expired or been revoked.');
    }

    if (typeof this.db.verifyActiveSession === 'function') {
      const activeState = await this.db.verifyActiveSession(session.id, session.user_id).catch(() => null);
      if (activeState?.account_status === 'suspended') {
        throw new ApiError(
          403,
          'account_suspended',
          'Your account has been suspended and this phone number is permanently blocked.'
        );
      }
      if (activeState && activeState.account_status !== 'active') {
        throw new ApiError(401, 'session_revoked', 'Session has expired or been revoked.');
      }
    }

    const graceKey = `${session.id}:${tokenHash}`;
    if (session.refresh_token_hash !== tokenHash) {
      const graceEntry = recentRefreshGrace.get(graceKey);
      if (graceEntry && now - graceEntry.rotatedAtMs <= 60_000) {
        return {
          accessToken: graceEntry.accessToken,
          refreshToken: graceEntry.refreshToken,
          expiresInSeconds: graceEntry.expiresInSeconds,
        };
      }
      // If another isolate rotated this session within the last 60s, return 409 conflict instead of revoking
      if (session.last_used_at_ms && now - session.last_used_at_ms <= 60_000) {
        throw new ApiError(409, 'refresh_conflict', 'Concurrent token refresh already completed.');
      }

      await recordAuditLog(this.db, {
        userId: session.user_id,
        eventType: 'auth.refresh_mismatch',
        outcome: 'blocked',
        ip: clientIp,
      });
      throw new ApiError(401, 'refresh_token_stale', 'Refresh token is stale. Please sign in again if problem persists.');
    }

    const accessTtl = getIntEnv(this.env.ACCESS_TOKEN_TTL_SECONDS, 900);
    const refreshTtl = getIntEnv(this.env.REFRESH_TOKEN_TTL_SECONDS, DEFAULT_PERSISTENT_REFRESH_TTL_SECONDS);
    const newAccessToken = await signJwt(
      { sub: session.user_id, did: session.device_id, sid: session.id, typ: 'access' },
      this.env.JWT_ACCESS_SECRET,
      accessTtl
    );
    const newRefreshToken = await signJwt(
      { sub: session.user_id, did: session.device_id, sid: session.id, typ: 'refresh' },
      this.env.JWT_REFRESH_SECRET,
      refreshTtl
    );
    const newRefreshHash = await sha256Hex(newRefreshToken);

    await this.db.rotateRefreshSession(session.id, newRefreshHash, now + refreshTtl * 1000, now);
    await this.saveApproxGeo(session.user_id, approxGeo);

    // Prune stale grace entries and record this rotation for 60s in-memory deduplication
    if (recentRefreshGrace.size > 500) {
      for (const [k, v] of recentRefreshGrace.entries()) {
        if (now - v.rotatedAtMs > 60_000) {
          recentRefreshGrace.delete(k);
        }
      }
    }
    recentRefreshGrace.set(graceKey, {
      rotatedAtMs: now,
      accessToken: newAccessToken,
      refreshToken: newRefreshToken,
      expiresInSeconds: accessTtl,
    });

    return {
      accessToken: newAccessToken,
      refreshToken: newRefreshToken,
      expiresInSeconds: accessTtl,
    };
  }

  async logout(sessionId: string, userId: string): Promise<void> {
    await this.db.revokeSessionById(sessionId, userId, Date.now());
  }

  async listActiveSessions(userId: string, currentSessionId: string): Promise<Array<{
    sessionId: string;
    deviceId: string;
    deviceName: string;
    platform: string;
    appVersion: string;
    lastUsedAtMs: number;
    createdAtMs: number;
    isCurrent: boolean;
  }>> {
    const rows = await this.db.listActiveUserSessions(userId, Date.now());
    return rows.map((row) => ({
      sessionId: row.session_id,
      deviceId: row.device_id,
      deviceName: row.device_name,
      platform: row.platform,
      appVersion: row.app_version,
      lastUsedAtMs: row.last_used_at_ms,
      createdAtMs: row.created_at_ms,
      isCurrent: row.session_id === currentSessionId,
    }));
  }

  async revokeSession(userId: string, targetSessionId: string): Promise<boolean> {
    const existing = await this.db.findSessionForRevoke(targetSessionId, userId);
    if (!existing) {
      return false;
    }
    await this.db.revokeSessionById(targetSessionId, userId, Date.now());
    await recordAuditLog(this.db, {
      userId,
      eventType: 'auth.session_revoked',
      outcome: 'success',
      meta: { targetSessionId },
    });
    await dispatchSecurityAlert(this.env, this.db, userId, 'session_revoked', {
      revokedSessionId: targetSessionId,
    });
    return true;
  }

  async listSecurityAlerts(
    userId: string,
    currentSessionId: string
  ): Promise<
    Array<{
      id: string;
      alertType: string;
      deviceName: string | null;
      sessionId: string | null;
      createdAtMs: number;
      isCurrentSession: boolean;
      isSessionActive: boolean;
    }>
  > {
    const [logs, activeSessions] = await Promise.all([
      this.db.listSecurityAlertsForUser(userId, 50),
      this.db.listActiveUserSessions(userId, Date.now()).catch(() => []),
    ]);
    const activeSessionIds = new Set(activeSessions.map((s) => s.session_id));
    const lastLogoutAllMs = logs.reduce(
      (max, row) => (row.event_type === 'auth.logout_all_devices' ? Math.max(max, row.created_at_ms) : max),
      0
    );
    const alerts: Array<{
      id: string;
      alertType: string;
      deviceName: string | null;
      sessionId: string | null;
      createdAtMs: number;
      isCurrentSession: boolean;
      isSessionActive: boolean;
    }> = [];

    for (const row of logs) {
      const meta = row.meta_json ?? {};
      const sessionId = typeof meta.sessionId === 'string' ? meta.sessionId : null;
      let deviceName = typeof meta.deviceName === 'string' ? meta.deviceName : null;
      const isCurrentSession = Boolean(sessionId && sessionId === currentSessionId);

      let alertType: string;
      if (row.event_type === 'auth.login') {
        // Only keep active other-device logins; once logged out or revoked, remove from alerts
        if (!sessionId || isCurrentSession || !activeSessionIds.has(sessionId)) continue;
        alertType = 'new_login';
      } else if (row.event_type === 'auth.login_wrong_pin' || row.event_type === 'auth.recovery_code_failed') {
        if (row.created_at_ms <= lastLogoutAllMs) continue;
        const failedCount = typeof meta.failedCount === 'number' ? meta.failedCount : 0;
        if (row.event_type === 'auth.login_wrong_pin' && failedCount < 3) continue;
        alertType = 'suspicious_login_attempt';
      } else if (row.event_type === 'auth.login_pin_changed') {
        if (row.created_at_ms <= lastLogoutAllMs) continue;
        alertType = 'login_pin_changed';
      } else if (row.event_type === 'auth.login_pin_reset_success') {
        if (row.created_at_ms <= lastLogoutAllMs) continue;
        alertType = 'login_pin_reset';
      } else if (row.event_type === 'owner.user_warned') {
        alertType = 'account_warning';
        const warningMessage = typeof meta.warningMessage === 'string' ? meta.warningMessage.trim() : '';
        deviceName = warningMessage.length > 0 ? warningMessage : null;
      } else {
        // Do not keep session_revoked / logout_all_devices as lingering alerts after logging out
        continue;
      }

      alerts.push({
        id: row.id,
        alertType,
        deviceName,
        sessionId,
        createdAtMs: row.created_at_ms,
        isCurrentSession,
        isSessionActive: sessionId ? activeSessionIds.has(sessionId) : false,
      });
    }

    return alerts;
  }

  async logoutAllDevices(
    userId: string,
    currentSessionId: string,
    currentDeviceId: string,
    keepCurrent: boolean,
    clientIp?: string | null
  ): Promise<{ revokedAll: boolean }> {
    const now = Date.now();
    await this.db.revokeAllUserSessions(userId, keepCurrent ? currentSessionId : null, now);
    if (!keepCurrent) {
      await this.db.deleteNotificationEndpoint(userId, currentDeviceId).catch(() => undefined);
    }
    await recordAuditLog(this.db, {
      userId,
      eventType: 'auth.logout_all_devices',
      outcome: 'success',
      ip: clientIp,
      meta: { keepCurrent },
    });
    await dispatchSecurityAlert(this.env, this.db, userId, 'logout_all_devices', {
      keepCurrent,
      keepSessionId: keepCurrent ? currentSessionId : '',
    });
    return { revokedAll: true };
  }

  async changeLoginPin(
    userId: string,
    currentSessionId: string,
    input: { currentPin: string; newPin: string; confirmNewPin: string },
    clientIp?: string | null
  ): Promise<{ updatedAtMs: number; revokedOtherSessions: boolean }> {
    if (!isValidFiveDigitPin(input.currentPin) || !isValidFiveDigitPin(input.newPin)) {
      throw new ApiError(400, 'invalid_pin', 'PIN must be exactly 5 digits.');
    }
    if (input.newPin !== input.confirmNewPin) {
      throw new ApiError(400, 'pin_mismatch', 'New PIN confirmation does not match.');
    }
    if (input.currentPin === input.newPin) {
      throw new ApiError(400, 'invalid_pin', 'New PIN must be different from your current PIN.');
    }

    const row = await this.db.findActiveUserPinHash(userId);
    if (!row) {
      throw new ApiError(404, 'account_not_found', 'Account not found.');
    }
    const valid = await verifyPin(input.currentPin, row.pin_hash, this.env.PIN_PEPPER);
    if (!valid) {
      await recordAuditLog(this.db, {
        userId,
        eventType: 'auth.pin_change_wrong_pin',
        outcome: 'failure',
        ip: clientIp,
      });
      throw new ApiError(401, 'wrong_pin', 'Current 5-digit PIN is incorrect.');
    }

    const now = Date.now();
    const newHash = await hashPin(input.newPin, this.env.PIN_PEPPER);
    await this.db.updateUserLoginPin(userId, newHash, now);
    // Invalidate other sessions so any older compromised session loses access
    await this.db.revokeAllUserSessions(userId, currentSessionId, now);

    await recordAuditLog(this.db, {
      userId,
      eventType: 'auth.login_pin_changed',
      outcome: 'success',
      ip: clientIp,
    });
    await dispatchSecurityAlert(this.env, this.db, userId, 'login_pin_changed');

    return { updatedAtMs: now, revokedOtherSessions: true };
  }

  async generateRecoveryCode(
    userId: string,
    currentPin: string,
    clientIp?: string | null
  ): Promise<{ recoveryCode: string; generatedAtMs: number }> {
    if (!isValidFiveDigitPin(currentPin)) {
      throw new ApiError(400, 'invalid_pin', 'Current 5-digit PIN is required.');
    }
    const row = await this.db.findActiveUserPinHash(userId);
    if (!row) {
      throw new ApiError(404, 'account_not_found', 'Account not found.');
    }
    const valid = await verifyPin(currentPin, row.pin_hash, this.env.PIN_PEPPER);
    if (!valid) {
      throw new ApiError(401, 'wrong_pin', 'Incorrect 5-digit PIN.');
    }

    const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    const rand = new Uint8Array(12);
    crypto.getRandomValues(rand);
    let rawCode = '';
    for (let i = 0; i < rand.length; i++) {
      rawCode += alphabet[rand[i]! % alphabet.length];
    }
    const formattedCode = `${rawCode.slice(0, 4)}-${rawCode.slice(4, 8)}-${rawCode.slice(8, 12)}`;
    const hash = await hashPin(rawCode, this.env.PIN_PEPPER);
    const now = Date.now();
    await this.db.setRecoveryCodeHash(userId, hash, now);

    await recordAuditLog(this.db, {
      userId,
      eventType: 'auth.recovery_code_generated',
      outcome: 'success',
      ip: clientIp,
    });
    await dispatchSecurityAlert(this.env, this.db, userId, 'recovery_code_updated');

    return { recoveryCode: formattedCode, generatedAtMs: now };
  }

  async resetLoginPinWithRecoveryCode(input: {
    phone: string;
    recoveryCode: string;
    newPin: string;
    confirmNewPin: string;
    deviceName?: string;
    appVersion?: string;
    clientIp?: string | null;
    approxGeo?: ApproxGeoLocation;
  }): Promise<AuthTokenBundle> {
    const phoneE164 = normalizePhoneE164(input.phone);
    if (!phoneE164) {
      throw new ApiError(400, 'invalid_phone', 'Please provide a valid phone number.');
    }
    if (!isValidFiveDigitPin(input.newPin)) {
      throw new ApiError(400, 'invalid_pin', 'New PIN must be exactly 5 digits.');
    }
    if (input.newPin !== input.confirmNewPin) {
      throw new ApiError(400, 'pin_mismatch', 'New PIN confirmation does not match.');
    }
    const normalizedCode = input.recoveryCode.replace(/[^a-zA-Z0-9]/g, '').toUpperCase();
    if (normalizedCode.length < 8) {
      throw new ApiError(400, 'invalid_recovery_code', 'Please enter a valid 12-character Recovery Code.');
    }

    await this.assertPhoneNotBanned(phoneE164, input.clientIp, 'auth.recovery_banned_phone_blocked');

    const user = await this.db.findUserRecoveryByPhone(phoneE164);
    if (!user) {
      const anyUser = await this.db.findAnyUserByPhone(phoneE164).catch(() => null);
      if (anyUser?.account_status === 'suspended') {
        throw new ApiError(
          403,
          'account_suspended',
          'Your account has been suspended and this phone number is permanently blocked.'
        );
      }
      throw new ApiError(404, 'account_not_found', 'No account found for this phone number.');
    }

    const now = Date.now();
    if (user.recovery_locked_until_ms && user.recovery_locked_until_ms > now) {
      const retryAfterSeconds = Math.ceil((user.recovery_locked_until_ms - now) / 1000);
      throw new ApiError(
        429,
        'account_locked',
        'Too many invalid recovery attempts. Recovery temporarily locked.',
        { retryAfterSeconds }
      );
    }

    if (!user.recovery_code_hash) {
      throw new ApiError(
        400,
        'recovery_code_not_set',
        'Recovery Code has not been generated for this account yet.'
      );
    }

    const codeValid = await verifyPin(normalizedCode, user.recovery_code_hash, this.env.PIN_PEPPER);
    if (!codeValid) {
      const nextCount = (user.recovery_failed_count ?? 0) + 1;
      const shouldLock = nextCount >= MAX_PIN_ATTEMPTS_BEFORE_LOCK;
      const lockedUntil = shouldLock ? now + LOCKOUT_DURATION_MS : null;
      await this.db.recordFailedRecoveryAttempt(user.id, nextCount, lockedUntil, now);
      await recordAuditLog(this.db, {
        userId: user.id,
        eventType: 'auth.recovery_code_failed',
        outcome: 'failure',
        ip: input.clientIp,
        meta: { failedCount: nextCount, locked: shouldLock },
      });
      await dispatchSecurityAlert(this.env, this.db, user.id, 'suspicious_login_attempt', {
        failedCount: nextCount,
      });
      if (shouldLock) {
        throw new ApiError(429, 'account_locked', 'Recovery temporarily locked due to invalid attempts.', {
          retryAfterSeconds: Math.ceil(LOCKOUT_DURATION_MS / 1000),
        });
      }
      throw new ApiError(401, 'invalid_recovery_code', 'Invalid Recovery Code.');
    }

    const newPinHash = await hashPin(input.newPin, this.env.PIN_PEPPER);
    await this.db.completeLoginPinRecovery(user.id, newPinHash, now);
    // Security: invalidate all prior active sessions before issuing a fresh session
    await this.db.revokeAllUserSessions(user.id, null, now);

    const profile = await this.db.getUserProfileBasic(user.id);
    const deviceId = crypto.randomUUID();
    const sessionId = crypto.randomUUID();
    const accessTtl = getIntEnv(this.env.ACCESS_TOKEN_TTL_SECONDS, 900);
    const refreshTtl = getIntEnv(this.env.REFRESH_TOKEN_TTL_SECONDS, DEFAULT_PERSISTENT_REFRESH_TTL_SECONDS);
    const accessToken = await signJwt(
      { sub: user.id, did: deviceId, sid: sessionId, typ: 'access' },
      this.env.JWT_ACCESS_SECRET,
      accessTtl
    );
    const refreshToken = await signJwt(
      { sub: user.id, did: deviceId, sid: sessionId, typ: 'refresh' },
      this.env.JWT_REFRESH_SECRET,
      refreshTtl
    );
    const refreshHash = await sha256Hex(refreshToken);

    const cleanDeviceName = (input.deviceName ?? 'Android Device').slice(0, 80);
    const cleanAppVersion = (input.appVersion ?? '1.0.0').slice(0, 24);

    await this.db.completeLoginSession({
      userId: user.id,
      deviceId,
      deviceName: cleanDeviceName,
      appVersion: cleanAppVersion,
      sessionId,
      refreshHash,
      expiresAtMs: now + refreshTtl * 1000,
      nowMs: now,
    });

    await this.saveApproxGeo(user.id, input.approxGeo);

    await recordAuditLog(this.db, {
      userId: user.id,
      eventType: 'auth.login_pin_reset_success',
      outcome: 'success',
      ip: input.clientIp,
      meta: {
        deviceName: cleanDeviceName.slice(0, 60),
        sessionId,
        loginAtMs: now,
      },
    });
    await dispatchSecurityAlert(this.env, this.db, user.id, 'login_pin_reset', {
      deviceName: cleanDeviceName.slice(0, 60),
      sessionId,
      loginAtMs: now,
    });

    return {
      accessToken,
      refreshToken,
      expiresInSeconds: accessTtl,
      user: {
        id: user.id,
        phoneE164: user.phone_e164,
        displayName: profile?.display_name ?? 'MY CHATTING PRO User',
        about: profile?.about_text ?? 'Available on MY CHATTING PRO',
        avatarMediaId: profile?.avatar_media_id ?? null,
        phoneVerified: false,
      },
    };
  }

  /**
   * Step 1 of 4-step Email OTP PIN Reset:
   * - Requires a registered active phone number (returns error immediately if missing/suspended/no email).
   * - Sends a CSPRNG 6-digit OTP ONLY to the email linked to that registered account.
   * - Enforces strict 60-second (1-minute) expiry and 55-second resend cooldown.
   */
  async requestPinResetOtp(input: {
    phone: string;
    clientIp?: string | null;
  }): Promise<{ ok: true; maskedEmail: string; expiresInSeconds: number; expiresAtMs: number }> {
    const phoneE164 = normalizePhoneE164(input.phone);
    if (!phoneE164) {
      throw new ApiError(400, 'invalid_phone', 'Please enter a valid registered phone number.');
    }

    await this.assertPhoneNotBanned(phoneE164, input.clientIp, 'auth.pin_otp_banned_phone_blocked');

    const user = await this.db.findUserPinResetByPhone(phoneE164);
    if (!user) {
      throw new ApiError(404, 'account_not_found', 'This phone number is not registered.');
    }
    if (user.account_status === 'suspended') {
      throw new ApiError(
        403,
        'account_suspended',
        'Your account has been suspended and this phone number is permanently blocked.'
      );
    }

    const email = normalizeEmail(user.email);
    if (!email) {
      throw new ApiError(
        400,
        'email_not_set',
        'No email address is linked to this account yet. Add an email in Profile or use your Recovery Code.'
      );
    }

    if (!resolveEmailDeliveryConfig(this.env)) {
      throw new ApiError(
        503,
        'email_not_configured',
        'Email OTP service is not configured yet on the server.'
      );
    }

    const now = Date.now();
    const lastSentAt = await this.db.getLatestPinResetOtpCreatedAt(phoneE164);
    if (lastSentAt !== null && now - lastSentAt < PIN_RESET_OTP_COOLDOWN_MS) {
      const retryAfterSeconds = Math.ceil((PIN_RESET_OTP_COOLDOWN_MS - (now - lastSentAt)) / 1000);
      throw new ApiError(
        429,
        'rate_limited',
        'Please wait before requesting a new OTP code.',
        { retryAfterSeconds }
      );
    }

    const otpCode = generateSixDigitOtp();
    const otpId = crypto.randomUUID();
    const otpHash = await computeOtpHashHex(otpCode, otpId, this.env.PIN_PEPPER);
    const expiresAtMs = now + PIN_RESET_OTP_TTL_MS;

    await this.db.invalidateActivePinResetOtps(user.id, now);
    await this.db.createPinResetOtp({
      id: otpId,
      userId: user.id,
      phoneE164,
      email,
      otpHash,
      expiresAtMs,
      createdAtMs: now,
    });

    try {
      await sendPinResetOtpEmail(this.env, email, otpCode);
    } catch (err) {
      await this.db.markPinResetOtpUsed(otpId, Date.now()).catch(() => undefined);
      throw err;
    }

    await recordAuditLog(this.db, {
      userId: user.id,
      eventType: 'auth.pin_reset_otp_sent',
      outcome: 'success',
      ip: input.clientIp,
    });

    return {
      ok: true,
      maskedEmail: maskEmailAddress(email),
      expiresInSeconds: 60,
      expiresAtMs,
    };
  }

  /**
   * Step 2 of 4-step Email OTP PIN Reset:
   * - Strictly rejects any OTP older than 60 seconds (410 otp_expired).
   * - Enforces max 5 wrong guesses before locking/invalidating the OTP.
   * - Returns a single-use short-lived signed resetToken for Steps 3-4.
   */
  async verifyPinResetOtp(input: {
    phone: string;
    otp: string;
    clientIp?: string | null;
  }): Promise<{ verified: true; resetToken: string; expiresInSeconds: number }> {
    const phoneE164 = normalizePhoneE164(input.phone);
    if (!phoneE164) {
      throw new ApiError(400, 'invalid_phone', 'Please enter a valid registered phone number.');
    }
    const cleanOtp = input.otp.trim();
    if (!isValidSixDigitOtp(cleanOtp)) {
      throw new ApiError(400, 'invalid_otp', 'Please enter the 6-digit OTP code from your email.');
    }

    const row = await this.db.getLatestUnusedPinResetOtp(phoneE164);
    if (!row) {
      throw new ApiError(410, 'otp_expired', 'OTP code has expired or is invalid. Please request a new OTP.');
    }

    const now = Date.now();
    if (now > row.expires_at_ms) {
      await this.db.markPinResetOtpUsed(row.id, now);
      throw new ApiError(
        410,
        'otp_expired',
        'OTP expired (1 minute limit exceeded). Please request a new OTP.'
      );
    }

    if (row.attempts >= PIN_RESET_OTP_MAX_ATTEMPTS) {
      await this.db.markPinResetOtpUsed(row.id, now);
      throw new ApiError(429, 'otp_locked', 'Too many wrong OTP attempts. Please request a new OTP.');
    }

    const candidateHash = await computeOtpHashHex(cleanOtp, row.id, this.env.PIN_PEPPER);
    const valid =
      candidateHash.length === row.otp_hash.length &&
      timingSafeEqualBytes(hexToBytes(candidateHash), hexToBytes(row.otp_hash));

    if (!valid) {
      const nextAttempts = row.attempts + 1;
      const locked = nextAttempts >= PIN_RESET_OTP_MAX_ATTEMPTS;
      await this.db.incrementPinResetOtpAttempts(row.id, nextAttempts, locked ? now : null);
      await recordAuditLog(this.db, {
        userId: row.user_id,
        eventType: 'auth.pin_reset_otp_failed',
        outcome: 'failure',
        ip: input.clientIp,
        meta: { attempts: nextAttempts, locked },
      });
      if (locked) {
        throw new ApiError(429, 'otp_locked', 'Too many wrong OTP attempts. Please request a new OTP.');
      }
      throw new ApiError(401, 'invalid_otp', 'Incorrect OTP code. Please check your email and try again.');
    }

    // Consume OTP immediately so it can never be verified twice
    await this.db.markPinResetOtpUsed(row.id, now);

    const resetToken = await signJwt(
      { sub: row.user_id, did: 'pin_reset', sid: row.id, typ: 'pin_reset' },
      this.env.JWT_ACCESS_SECRET,
      PIN_RESET_TOKEN_TTL_SECONDS
    );

    await recordAuditLog(this.db, {
      userId: row.user_id,
      eventType: 'auth.pin_reset_otp_verified',
      outcome: 'success',
      ip: input.clientIp,
    });

    return {
      verified: true,
      resetToken,
      expiresInSeconds: PIN_RESET_TOKEN_TTL_SECONDS,
    };
  }

  /**
   * Steps 3 & 4 of 4-step Email OTP PIN Reset:
   * - Validates single-use signed resetToken + new 5-digit PIN + confirmation match.
   * - Updates pin_hash, revokes all prior sessions, and signs the user in cleanly.
   */
  async confirmPinResetWithOtpToken(input: {
    resetToken: string;
    newPin: string;
    confirmNewPin: string;
    deviceName?: string;
    appVersion?: string;
    clientIp?: string | null;
    approxGeo?: ApproxGeoLocation;
  }): Promise<AuthTokenBundle> {
    if (!input.resetToken || input.resetToken.trim().length < 20) {
      throw new ApiError(401, 'otp_expired', 'PIN reset session expired. Please verify OTP again.');
    }
    if (!isValidFiveDigitPin(input.newPin)) {
      throw new ApiError(400, 'invalid_pin', 'New PIN must be exactly 5 digits.');
    }
    if (input.newPin !== input.confirmNewPin) {
      throw new ApiError(400, 'pin_mismatch', 'New PIN confirmation does not match.');
    }

    const payload = await verifyJwt(
      input.resetToken.trim(),
      this.env.JWT_ACCESS_SECRET,
      'pin_reset'
    );
    if (!payload) {
      throw new ApiError(401, 'otp_expired', 'PIN reset session expired. Please verify OTP again.');
    }

    const otpRow = await this.db.getPinResetOtpById(payload.sid);
    if (
      !otpRow ||
      otpRow.user_id !== payload.sub ||
      otpRow.used_at_ms === null ||
      otpRow.reset_completed_at_ms !== null
    ) {
      throw new ApiError(401, 'otp_expired', 'PIN reset token is invalid or already used.');
    }

    const user = await this.db.findUserPinResetByPhone(otpRow.phone_e164);
    if (!user || user.id !== payload.sub) {
      throw new ApiError(404, 'account_not_found', 'Account not found.');
    }
    if (user.account_status === 'suspended') {
      throw new ApiError(
        403,
        'account_suspended',
        'Your account has been suspended and this phone number is permanently blocked.'
      );
    }

    const now = Date.now();
    await this.db.markPinResetOtpCompleted(otpRow.id, now);

    const newPinHash = await hashPin(input.newPin, this.env.PIN_PEPPER);
    await this.db.completeLoginPinRecovery(user.id, newPinHash, now);
    await this.db.revokeAllUserSessions(user.id, null, now);

    const profile = await this.db.getUserProfileBasic(user.id);
    const deviceId = crypto.randomUUID();
    const sessionId = crypto.randomUUID();
    const accessTtl = getIntEnv(this.env.ACCESS_TOKEN_TTL_SECONDS, 900);
    const refreshTtl = getIntEnv(this.env.REFRESH_TOKEN_TTL_SECONDS, DEFAULT_PERSISTENT_REFRESH_TTL_SECONDS);
    const accessToken = await signJwt(
      { sub: user.id, did: deviceId, sid: sessionId, typ: 'access' },
      this.env.JWT_ACCESS_SECRET,
      accessTtl
    );
    const refreshToken = await signJwt(
      { sub: user.id, did: deviceId, sid: sessionId, typ: 'refresh' },
      this.env.JWT_REFRESH_SECRET,
      refreshTtl
    );
    const refreshHash = await sha256Hex(refreshToken);

    const cleanDeviceName = (input.deviceName ?? 'Android Device').slice(0, 80);
    const cleanAppVersion = (input.appVersion ?? '1.0.0').slice(0, 24);

    await this.db.completeLoginSession({
      userId: user.id,
      deviceId,
      deviceName: cleanDeviceName,
      appVersion: cleanAppVersion,
      sessionId,
      refreshHash,
      expiresAtMs: now + refreshTtl * 1000,
      nowMs: now,
    });

    await this.saveApproxGeo(user.id, input.approxGeo);

    await recordAuditLog(this.db, {
      userId: user.id,
      eventType: 'auth.login_pin_reset_success',
      outcome: 'success',
      ip: input.clientIp,
      meta: {
        method: 'email_otp',
        deviceName: cleanDeviceName.slice(0, 60),
        sessionId,
        loginAtMs: now,
      },
    });
    await dispatchSecurityAlert(this.env, this.db, user.id, 'login_pin_reset', {
      deviceName: cleanDeviceName.slice(0, 60),
      sessionId,
      loginAtMs: now,
    });

    return {
      accessToken,
      refreshToken,
      expiresInSeconds: accessTtl,
      user: {
        id: user.id,
        phoneE164: user.phone_e164,
        displayName: profile?.display_name ?? 'MY CHATTING PRO User',
        about: profile?.about_text ?? 'Available on MY CHATTING PRO',
        avatarMediaId: profile?.avatar_media_id ?? null,
        phoneVerified: false,
      },
    };
  }
}
