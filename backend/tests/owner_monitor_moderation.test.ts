import { describe, expect, it, vi, beforeEach } from 'vitest';
import { Hono } from 'hono';
import { Env } from '../src/config/env';
import { DatabaseClient } from '../src/database/supabase';
import { AppVariables } from '../src/middleware/auth';
import { handleWorkerError } from '../src/middleware/errorHandler';
import { AuthService } from '../src/modules/auth/auth.service';
import { hashPin } from '../src/modules/auth/pin.crypto';
import { ownerRoutes } from '../src/modules/owner/owner.routes';
import { signJwt } from '../src/security/jwt';
import { extractCloudflareApproxGeo } from '../src/utils/geo';

const TEST_ENV: Env = {
  ENVIRONMENT: 'test',
  SUPABASE_URL: 'https://example.supabase.co',
  SUPABASE_SERVICE_ROLE_KEY: 'service-role-test',
  JWT_ACCESS_SECRET: 'access-secret-test-key-minimum-32-chars!',
  JWT_REFRESH_SECRET: 'refresh-secret-test-key-minimum-32-chars!',
  PIN_PEPPER: 'pepper-secret-test-key-minimum-32-chars!',
  ACCESS_TOKEN_TTL_SECONDS: '900',
  REFRESH_TOKEN_TTL_SECONDS: '2592000',
  MEDIA_URL_TTL_SECONDS: '900',
  MEDIA_SIGNING_SECRET: 'media-signing-secret-test-32-chars!',
  ALLOWED_STUN_URL: 'stun:stun.cloudflare.com:3478',
  MAX_IMAGE_BYTES: '10485760',
  MAX_VIDEO_BYTES: '52428800',
  MAX_AUDIO_BYTES: '15728640',
  MAX_FILE_BYTES: '52428800',
  R2_MEDIA_BUCKET: {} as unknown as R2Bucket,
  USER_COORDINATOR: {} as unknown as DurableObjectNamespace,
  CONVERSATION_COORDINATOR: {} as unknown as DurableObjectNamespace,
  OWNER_MONITOR_KEY: 'super-secret-owner-key-123',
  OWNER_USER_IDS: 'owner-1',
};

describe('Owner Monitor City/Country + Moderation + Permanent Phone Ban', () => {
  let doEvents: Array<{ url: string; body: any }>;
  let bannedPhones: Map<string, { reason: string; bannedAtMs: number; userId: string | null }>;
  let usersById: Map<
    string,
    {
      id: string;
      phone_e164: string;
      role: string;
      account_status: string;
      display_name: string;
      country_iso2: string;
      pin_hash: string;
      approx_city: string | null;
      approx_country: string | null;
      approx_location_updated_at_ms: number | null;
    }
  >;
  let reports: Array<any>;
  let auditLogs: Array<any>;
  let activeSessionsCountByUser: Map<string, number>;
  let deletedPushUsers: string[];

  beforeEach(async () => {
    doEvents = [];
    bannedPhones = new Map();
    deletedPushUsers = [];
    auditLogs = [];
    const pinHash = await hashPin('12345', TEST_ENV.PIN_PEPPER);

    usersById = new Map([
      [
        'owner-1',
        {
          id: 'owner-1',
          phone_e164: '+8801700000001',
          role: 'owner',
          account_status: 'active',
          display_name: 'TAWHID SHAKH',
          country_iso2: 'BD',
          pin_hash: pinHash,
          approx_city: 'Dhaka',
          approx_country: 'BD',
          approx_location_updated_at_ms: 1730000000000,
        },
      ],
      [
        'user-1',
        {
          id: 'user-1',
          phone_e164: '+8801711111111',
          role: 'user',
          account_status: 'active',
          display_name: 'Karim',
          country_iso2: 'BD',
          pin_hash: pinHash,
          approx_city: 'Chattogram',
          approx_country: 'BD',
          approx_location_updated_at_ms: 1730000000000,
        },
      ],
    ]);

    activeSessionsCountByUser = new Map([
      ['owner-1', 1],
      ['user-1', 2],
    ]);

    reports = [
      {
        report_id: 'rep-1',
        reporter_user_id: 'owner-1',
        reporter_name: 'TAWHID SHAKH',
        reporter_phone_e164: '+8801700000001',
        target_user_id: 'user-1',
        target_name: 'Karim',
        target_phone_e164: '+8801711111111',
        target_account_status: 'active',
        target_approx_city: 'Chattogram',
        target_approx_country: 'BD',
        message_id: null,
        reason: 'harassment',
        details: 'Abusive messages sent repeatedly',
        status: 'open',
        created_at_ms: 1730000001000,
        resolved_at_ms: null,
        resolution_note: null,
      },
    ];
  });

  function createFakeDb(): DatabaseClient {
    return {
      verifyActiveSession: async (sid: string, uid: string) => {
        const u = usersById.get(uid);
        if (!u) return null;
        return {
          id: sid,
          user_id: uid,
          device_id: 'dev-1',
          revoked_at_ms: null,
          expires_at_ms: Date.now() + 3600_000,
          user_role: u.role,
          account_status: u.account_status,
        };
      },
      consumeRateLimit: async () => ({ allowed: true, retryAfterSeconds: 0 }),
      insertAuditLog: async (entry: any) => {
        auditLogs.push({
          ...entry,
          meta: entry.metaJson ?? null,
        });
      },
      listSecurityAlertsForUser: async (userId: string) => {
        return auditLogs
          .filter((a) => a.userId === userId && a.eventType === 'owner.user_warned')
          .map((a) => ({
            id: a.id,
            event_type: a.eventType,
            outcome: a.outcome,
            meta_json: a.meta,
            created_at_ms: a.createdAtMs,
            session_id: null,
            revoked_at_ms: null,
          }));
      },
      listNotificationEndpointsForUser: async () => [],
      listActiveUserSessions: async () => [],
      deleteAllNotificationEndpointsForUser: async (uid: string) => {
        deletedPushUsers.push(uid);
      },
      getOwnerActivitySnapshot: async ({ statusFilter }: { statusFilter?: string }) => {
        const allUsers = Array.from(usersById.values());
        const list = allUsers.filter((u) => {
          if (statusFilter === 'suspended') return u.account_status === 'suspended';
          if (statusFilter === 'online') return u.account_status === 'active';
          return true;
        });
        return {
          summary: {
            total_registered_users: allUsers.length,
            currently_online_users: allUsers.filter((u) => u.account_status === 'active').length,
            active_last_24h_users: allUsers.length,
            active_sessions_count:
              (activeSessionsCountByUser.get('owner-1') ?? 0) +
              (activeSessionsCountByUser.get('user-1') ?? 0),
            suspended_users_count: allUsers.filter((u) => u.account_status === 'suspended').length,
            open_reports_count: reports.filter((r) => r.status === 'open').length,
          },
          total_count: list.length,
          users: list.map((u) => {
            const ban = bannedPhones.get(u.phone_e164);
            return {
              user_id: u.id,
              display_name: u.display_name,
              country_iso2: u.country_iso2,
              phone_e164: u.phone_e164,
              account_status: u.account_status,
              user_role: u.role,
              is_online: u.account_status === 'active',
              last_seen_ms: Date.now(),
              created_at_ms: 1720000000000,
              approx_city: u.approx_city,
              approx_country: u.approx_country,
              approx_location_updated_at_ms: u.approx_location_updated_at_ms,
              latest_device_name: 'Pixel 9',
              latest_platform: 'android',
              latest_app_version: '1.0.0',
              active_session_count: activeSessionsCountByUser.get(u.id) ?? 0,
              open_reports_count: reports.filter(
                (r) => r.target_user_id === u.id && r.status === 'open'
              ).length,
              ban_reason: ban?.reason ?? null,
              banned_at_ms: ban?.bannedAtMs ?? null,
            };
          }),
        };
      },
      getOwnerBannedPhonesSnapshot: async () => {
        const banned_phones = Array.from(bannedPhones.entries()).map(([phone, ban]) => {
          const user = ban.userId ? usersById.get(ban.userId) : undefined;
          return {
            phone_e164: phone,
            reason: ban.reason,
            banned_at_ms: ban.bannedAtMs,
            user_id: user?.id ?? ban.userId,
            display_name: user?.display_name ?? null,
            country_iso2: user?.country_iso2 ?? null,
            account_status: user?.account_status ?? null,
          };
        });
        return { total_count: banned_phones.length, banned_phones };
      },
      listAllBannedPhones: async () => {
        return Array.from(bannedPhones.entries()).map(([phone, ban]) => ({
          phone_e164: phone,
          user_id: ban.userId,
        }));
      },
      unbanPhoneAndRestoreTx: async ({ phoneE164, userId }: { phoneE164?: string | null; userId?: string | null }) => {
        let matchedPhone = phoneE164 ?? null;
        if (!matchedPhone && userId) {
          matchedPhone = usersById.get(userId)?.phone_e164 ?? null;
        }
        const existed = matchedPhone ? bannedPhones.delete(matchedPhone) : false;
        const targetUid = userId ?? (matchedPhone ? Array.from(usersById.values()).find((u) => u.phone_e164 === matchedPhone)?.id : null) ?? null;
        if (targetUid) {
          const u = usersById.get(targetUid);
          if (u) u.account_status = 'active';
        }
        return {
          unbanned_phone_e164: existed ? matchedPhone : null,
          restored_user_id: targetUid,
          account_status: targetUid ? 'active' : 'unbanned',
        };
      },
      getOwnerReportsSnapshot: async ({ status }: { status: string }) => {
        const filtered =
          status === 'all' ? reports : reports.filter((r) => r.status === status);
        return {
          open_count: reports.filter((r) => r.status === 'open').length,
          total_count: filtered.length,
          reports: filtered,
        };
      },
      updateReportStatus: async ({ reportId, status, note, nowMs }: any) => {
        const r = reports.find((item) => item.report_id === reportId);
        if (!r) return false;
        r.status = status;
        r.resolution_note = note ?? r.resolution_note;
        r.resolved_at_ms = status === 'resolved' || status === 'dismissed' ? nowMs : null;
        return true;
      },
      findUserModerationTarget: async (uid: string) => {
        const u = usersById.get(uid);
        if (!u) return null;
        return {
          id: u.id,
          phone_e164: u.phone_e164,
          role: u.role,
          account_status: u.account_status,
        };
      },
      suspendUserAccountTx: async ({ targetUserId, reportId, nowMs, reason }: any) => {
        const u = usersById.get(targetUserId);
        if (!u) return false;
        u.account_status = 'suspended';
        bannedPhones.set(u.phone_e164, { reason, bannedAtMs: nowMs, userId: u.id });
        activeSessionsCountByUser.set(targetUserId, 0);
        for (const r of reports) {
          if (r.target_user_id === targetUserId && (r.status === 'open' || r.status === 'reviewed')) {
            r.status = 'resolved';
            r.resolved_at_ms = nowMs;
            r.resolution_note = reason;
            r.target_account_status = 'suspended';
          }
          if (reportId && r.report_id === reportId) {
            r.status = 'resolved';
          }
        }
        return true;
      },
      unsuspendUserAccountTx: async ({ targetUserId }: any) => {
        const u = usersById.get(targetUserId);
        if (!u) return false;
        u.account_status = 'active';
        bannedPhones.delete(u.phone_e164);
        for (const r of reports) {
          if (r.target_user_id === targetUserId) {
            r.target_account_status = 'active';
          }
        }
        return true;
      },
      isPhoneBanned: async (phoneE164: string) => {
        const ban = bannedPhones.get(phoneE164);
        return ban ? { reason: ban.reason } : null;
      },
      findAnyUserByPhone: async (phoneE164: string) => {
        for (const u of usersById.values()) {
          if (u.phone_e164 === phoneE164) {
            return { id: u.id, account_status: u.account_status };
          }
        }
        return null;
      },
      findActiveUserByPhone: async (phoneE164: string) => {
        for (const u of usersById.values()) {
          if (u.phone_e164 === phoneE164 && u.account_status === 'active') {
            return {
              id: u.id,
              phone_e164: u.phone_e164,
              country_iso2: u.country_iso2,
              calling_code: '+880',
              pin_hash: u.pin_hash,
              failed_login_count: 0,
              locked_until_ms: null,
              role: u.role,
              account_status: u.account_status,
            };
          }
        }
        return null;
      },
      getUserProfileBasic: async (uid: string) => {
        const u = usersById.get(uid);
        if (!u) return null;
        return {
          display_name: u.display_name,
          about: '',
          avatar_media_id: null,
        };
      },
      updateUserApproxLocation: async (uid: string, city: string | null, country: string | null, atMs: number) => {
        const u = usersById.get(uid);
        if (u) {
          u.approx_city = city;
          u.approx_country = country;
          u.approx_location_updated_at_ms = atMs;
        }
      },
      completeLoginSession: async () => undefined,
      resetPinFailureState: async () => undefined,
    } as unknown as DatabaseClient;
  }

  it('extractCloudflareApproxGeo sanitizes city/country headers cleanly without GPS or invalid country codes', () => {
    const req1 = new Request('https://api.example.com/v1/ws', {
      headers: { 'CF-IPCountry': 'bd' },
    }) as Request & { cf?: any };
    req1.cf = { city: '  Dhaka\n ', country: 'bd' };
    expect(extractCloudflareApproxGeo(req1)).toEqual({ city: 'Dhaka', country: 'BD' });

    const reqTor = new Request('https://api.example.com/v1/ws', {
      headers: { 'CF-IPCountry': 'T1' },
    });
    expect(extractCloudflareApproxGeo(reqTor)).toEqual({ city: null, country: null });

    const reqUnknown = new Request('https://api.example.com/v1/ws', {
      headers: { 'CF-IPCountry': 'XX' },
    });
    expect(extractCloudflareApproxGeo(reqUnknown)).toEqual({ city: null, country: null });
  });

  it('supports activity city/country, report review, warn alert, permanent phone ban on suspend, and unsuspend', async () => {
    const fakeDb = createFakeDb();
    const doNamespace = {
      idFromName: (name: string) => name,
      get: () => ({
        fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
          const url = typeof input === 'string' ? input : input instanceof URL ? input.toString() : input.url;
          let parsed: any = null;
          if (typeof init?.body === 'string') {
            parsed = JSON.parse(init.body);
          } else if (input instanceof Request) {
            parsed = await input.json().catch(() => null);
          }
          doEvents.push({ url, body: parsed });
          return new Response(JSON.stringify({ ok: true }), { status: 200 });
        },
      }),
    } as unknown as DurableObjectNamespace;

    const env: Env = {
      ...TEST_ENV,
      USER_COORDINATOR: doNamespace,
    };

    const app = new Hono<{ Bindings: Env; Variables: AppVariables }>();
    app.onError((err, c) => handleWorkerError(err, c));
    app.use('/v1/owner/*', async (c, next) => {
      c.set('db', fakeDb);
      const authHeader = c.req.header('Authorization') ?? '';
      if (authHeader.startsWith('Bearer ')) {
        const token = authHeader.slice(7).trim();
        // Inject auth from token subject directly using same helper
        const { verifyJwt } = await import('../src/security/jwt');
        const payload = await verifyJwt(token, env.JWT_ACCESS_SECRET, 'access');
        if (!payload) return c.json({ error: 'unauthorized' }, 401);
        const u = usersById.get(payload.sub);
        if (!u) return c.json({ error: 'unauthorized' }, 401);
        c.set('auth', {
          userId: u.id,
          deviceId: payload.did,
          sessionId: payload.sid,
          userRole: u.role === 'owner' ? 'owner' : 'user',
        });
      }
      await next();
    });
    // Mount owner routes without repeating full Supabase authMiddleware DB instantiation
    // Wait: ownerRoutes attaches authMiddleware which calls createSupabaseDb(c.env).
    // Let's spy on supabase.createSupabaseDb or test the route directly via module spy.
    const supabaseMod = await import('../src/database/supabase');
    const spy = vi.spyOn(supabaseMod, 'createSupabaseDb').mockReturnValue(fakeDb as any);
    app.route('/v1/owner', ownerRoutes);

    const ownerToken = await signJwt(
      { sub: 'owner-1', did: 'd-owner', sid: 's-owner', typ: 'access' },
      env.JWT_ACCESS_SECRET,
      600
    );

    const ownerHeaders = {
      Authorization: `Bearer ${ownerToken}`,
      'X-Owner-Key': env.OWNER_MONITOR_KEY!,
      'Content-Type': 'application/json',
    };

    // 1. Activity snapshot returns approxCity, approxCountry, accountStatus, and openReportsCount
    const actRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/activity', { headers: ownerHeaders }),
      env
    );
    expect(actRes.status).toBe(200);
    const actJson: any = await actRes.json();
    expect(actJson.summary.openReportsCount).toBe(1);
    expect(actJson.summary.suspendedUsersCount).toBe(0);
    const karim = actJson.users.find((u: any) => u.userId === 'user-1');
    expect(karim.approxCity).toBe('Chattogram');
    expect(karim.approxCountry).toBe('BD');
    expect(karim.openReportsCount).toBe(1);

    // 2. Reports queue lists open reports with target coarse city/country
    const repRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/reports?status=open', { headers: ownerHeaders }),
      env
    );
    expect(repRes.status).toBe(200);
    const repJson: any = await repRes.json();
    expect(repJson.openCount).toBe(1);
    expect(repJson.reports[0].targetApproxCity).toBe('Chattogram');

    // 3. Warn user dispatches account_warning alert + records owner.user_warned audit log
    const warnRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/users/user-1/warn', {
        method: 'POST',
        headers: ownerHeaders,
        body: JSON.stringify({ message: 'Please stop harassing members.', reportId: 'rep-1' }),
      }),
      env
    );
    expect(warnRes.status).toBe(200);
    expect(doEvents.some((e) => e.body?.payload?.alertType === 'account_warning')).toBe(true);

    const authService = new AuthService(env, fakeDb);
    const alerts = await authService.listSecurityAlerts('user-1', 'sess-1');
    expect(alerts.some((a) => a.alertType === 'account_warning' && a.deviceName === 'Please stop harassing members.')).toBe(true);

    // 4. Cannot suspend owner account
    const selfSuspendRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/users/owner-1/suspend', {
        method: 'POST',
        headers: ownerHeaders,
        body: JSON.stringify({ reason: 'Test' }),
      }),
      env
    );
    expect(selfSuspendRes.status).toBe(403);
    expect(((await selfSuspendRes.json()) as any).error).toBe('cannot_suspend_owner');

    // 5. Suspend user: bans phone, emits account_suspended BEFORE deleting endpoints, marks report resolved
    const suspendRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/users/user-1/suspend', {
        method: 'POST',
        headers: ownerHeaders,
        body: JSON.stringify({ reason: 'Confirmed harassment report', reportId: 'rep-1' }),
      }),
      env
    );
    expect(suspendRes.status).toBe(200);
    const suspendJson: any = await suspendRes.json();
    expect(suspendJson.accountStatus).toBe('suspended');
    expect(suspendJson.permanentPhoneBan).toBe(true);
    expect(doEvents.some((e) => e.body?.payload?.alertType === 'account_suspended')).toBe(true);
    expect(deletedPushUsers).toContain('user-1');

    // 6. Permanently banned phone cannot check-phone, register, or log in
    await expect(
      authService.checkPhoneAvailable({ phone: '+8801711111111' })
    ).rejects.toMatchObject({ statusCode: 403, code: 'account_suspended' });

    await expect(
      authService.register({
        phone: '+8801711111111',
        countryIso2: 'BD',
        callingCode: '+880',
        pin: '12345',
        confirmPin: '12345',
        displayName: 'New Try',
      })
    ).rejects.toMatchObject({ statusCode: 403, code: 'account_suspended' });

    await expect(
      authService.login({ phone: '+8801711111111', pin: '12345' })
    ).rejects.toMatchObject({ statusCode: 403, code: 'account_suspended' });

    // 6b. Owner can inspect suspended users & banned phones registry (with masked phone & banId)
    const suspActRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/activity?status=suspended', { headers: ownerHeaders }),
      env
    );
    expect(suspActRes.status).toBe(200);
    const suspActJson: any = await suspActRes.json();
    expect(suspActJson.users).toHaveLength(1);
    expect(suspActJson.users[0].banReason).toBe('Confirmed harassment report');

    const bannedRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/banned-phones', { headers: ownerHeaders }),
      env
    );
    expect(bannedRes.status).toBe(200);
    const bannedJson: any = await bannedRes.json();
    expect(bannedJson.pagination.totalCount).toBe(1);
    expect(bannedJson.bannedPhones[0].banId).toBeTruthy();
    expect(bannedJson.bannedPhones[0].maskedPhone).not.toContain('+8801711111111');

    // 7. Owner unbans phone via /banned-phones/unban (works even without raw phone in client) -> restores login
    const unbanRes = await app.fetch(
      new Request('https://api.example.com/v1/owner/banned-phones/unban', {
        method: 'POST',
        headers: ownerHeaders,
        body: JSON.stringify({ banId: bannedJson.bannedPhones[0].banId, userId: 'user-1' }),
      }),
      env
    );
    expect(unbanRes.status).toBe(200);
    const loginAfter = await authService.login({ phone: '+8801711111111', pin: '12345' });
    expect(loginAfter.user.id).toBe('user-1');

    spy.mockRestore();
  });
});
