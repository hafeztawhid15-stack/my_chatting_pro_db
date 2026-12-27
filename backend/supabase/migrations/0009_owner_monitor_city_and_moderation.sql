-- ============================================================================
-- MY CHATTING PRO — Owner Monitor Approx City & Account Moderation (Migration 0009)
-- Privacy-safe Cloudflare edge city/country + User Reports + Permanent Phone Ban
-- ============================================================================

-- 1. Allow 'suspended' status on public.users
DO $$
DECLARE
    constraint_rec RECORD;
BEGIN
    FOR constraint_rec IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'public.users'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%account_status%'
    LOOP
        EXECUTE format('ALTER TABLE public.users DROP CONSTRAINT IF EXISTS %I', constraint_rec.conname);
    END LOOP;
END $$;

ALTER TABLE public.users
    ADD CONSTRAINT users_account_status_check
    CHECK (account_status IN ('active', 'suspended', 'deleted'));

-- 2. Approximate network city & country on public.user_profiles (Cloudflare edge only, zero GPS)
ALTER TABLE public.user_profiles
    ADD COLUMN IF NOT EXISTS approx_city TEXT,
    ADD COLUMN IF NOT EXISTS approx_country TEXT,
    ADD COLUMN IF NOT EXISTS approx_location_updated_at_ms BIGINT;

-- 3. Extend public.reports for owner moderation workflow
DO $$
DECLARE
    constraint_rec RECORD;
BEGIN
    FOR constraint_rec IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'public.reports'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) ILIKE '%status%'
    LOOP
        EXECUTE format('ALTER TABLE public.reports DROP CONSTRAINT IF EXISTS %I', constraint_rec.conname);
    END LOOP;
END $$;

ALTER TABLE public.reports
    ADD CONSTRAINT reports_status_check
    CHECK (status IN ('open', 'reviewed', 'resolved', 'dismissed'));

ALTER TABLE public.reports
    ADD COLUMN IF NOT EXISTS resolved_at_ms BIGINT,
    ADD COLUMN IF NOT EXISTS resolved_by_user_id TEXT,
    ADD COLUMN IF NOT EXISTS resolution_note TEXT;

CREATE INDEX IF NOT EXISTS idx_reports_target_status
    ON public.reports (target_user_id, status, created_at_ms DESC);

-- 4. Permanent banned phone numbers registry (survives session revocation / deletion)
CREATE TABLE IF NOT EXISTS public.banned_phones (
    phone_e164 TEXT PRIMARY KEY,
    user_id TEXT,
    reason TEXT,
    banned_at_ms BIGINT NOT NULL,
    banned_by_user_id TEXT
);

CREATE INDEX IF NOT EXISTS idx_banned_phones_at ON public.banned_phones (banned_at_ms DESC);

ALTER TABLE public.banned_phones ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.banned_phones FROM anon, authenticated;
DROP POLICY IF EXISTS deny_all_banned_phones ON public.banned_phones;
CREATE POLICY deny_all_banned_phones
    ON public.banned_phones
    FOR ALL
    TO anon, authenticated
    USING (FALSE)
    WITH CHECK (FALSE);

-- 5. Update Owner Monitor Snapshot RPC (includes approx_city/approx_country, account_status, open reports count)
CREATE OR REPLACE FUNCTION public.get_owner_activity_snapshot(
    p_search TEXT DEFAULT NULL,
    p_limit INTEGER DEFAULT 20,
    p_offset INTEGER DEFAULT 0,
    p_last_24h_cutoff BIGINT DEFAULT 0,
    p_now_ms BIGINT DEFAULT 0
)
RETURNS JSONB
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
    WITH summary_stats AS (
        SELECT
            (SELECT COUNT(*)::INTEGER FROM public.users WHERE account_status IN ('active', 'suspended')) AS total_registered_users,
            (SELECT COUNT(*)::INTEGER FROM public.user_profiles p JOIN public.users u ON u.id = p.user_id WHERE u.account_status = 'active' AND p.is_online = TRUE) AS currently_online_users,
            (SELECT COUNT(*)::INTEGER FROM public.user_profiles p JOIN public.users u ON u.id = p.user_id WHERE u.account_status = 'active' AND p.last_seen_ms >= p_last_24h_cutoff) AS active_last_24h_users,
            (SELECT COUNT(*)::INTEGER FROM public.sessions s JOIN public.users u ON u.id = s.user_id WHERE u.account_status = 'active' AND s.revoked_at_ms IS NULL AND s.expires_at_ms > p_now_ms) AS active_sessions_count,
            (SELECT COUNT(*)::INTEGER FROM public.users WHERE account_status = 'suspended') AS suspended_users_count,
            (SELECT COUNT(*)::INTEGER FROM public.reports WHERE status = 'open') AS open_reports_count
    ),
    filtered_users AS (
        SELECT
            u.id AS user_id,
            p.display_name,
            u.country_iso2,
            u.phone_e164,
            u.account_status,
            u.role AS user_role,
            p.is_online,
            p.last_seen_ms,
            u.created_at_ms,
            p.approx_city,
            p.approx_country,
            p.approx_location_updated_at_ms,
            (SELECT d.device_name FROM public.devices d WHERE d.user_id = u.id ORDER BY d.last_active_ms DESC LIMIT 1) AS latest_device_name,
            (SELECT d.platform FROM public.devices d WHERE d.user_id = u.id ORDER BY d.last_active_ms DESC LIMIT 1) AS latest_platform,
            (SELECT d.app_version FROM public.devices d WHERE d.user_id = u.id ORDER BY d.last_active_ms DESC LIMIT 1) AS latest_app_version,
            (SELECT COUNT(*)::INTEGER FROM public.sessions s WHERE s.user_id = u.id AND s.revoked_at_ms IS NULL AND s.expires_at_ms > p_now_ms) AS active_session_count,
            (SELECT COUNT(*)::INTEGER FROM public.reports r WHERE r.target_user_id = u.id AND r.status = 'open') AS open_reports_count
        FROM public.users u
        JOIN public.user_profiles p ON p.user_id = u.id
        WHERE u.account_status IN ('active', 'suspended')
          AND (
              p_search IS NULL
              OR BTRIM(p_search) = ''
              OR p.display_name ILIKE '%' || BTRIM(p_search) || '%'
              OR u.country_iso2 ILIKE '%' || BTRIM(p_search) || '%'
              OR u.phone_e164 ILIKE '%' || BTRIM(p_search) || '%'
              OR COALESCE(p.approx_city, '') ILIKE '%' || BTRIM(p_search) || '%'
              OR COALESCE(p.approx_country, '') ILIKE '%' || BTRIM(p_search) || '%'
              OR u.account_status ILIKE '%' || BTRIM(p_search) || '%'
          )
    ),
    total_cnt AS (
        SELECT COUNT(*)::INTEGER AS cnt FROM filtered_users
    ),
    paged_users AS (
        SELECT *
        FROM filtered_users
        ORDER BY is_online DESC, COALESCE(last_seen_ms, created_at_ms) DESC
        LIMIT GREATEST(1, LEAST(p_limit, 50))
        OFFSET GREATEST(0, p_offset)
    )
    SELECT jsonb_build_object(
        'summary', jsonb_build_object(
            'total_registered_users', (SELECT total_registered_users FROM summary_stats),
            'currently_online_users', (SELECT currently_online_users FROM summary_stats),
            'active_last_24h_users', (SELECT active_last_24h_users FROM summary_stats),
            'active_sessions_count', (SELECT active_sessions_count FROM summary_stats),
            'suspended_users_count', (SELECT suspended_users_count FROM summary_stats),
            'open_reports_count', (SELECT open_reports_count FROM summary_stats)
        ),
        'total_count', (SELECT cnt FROM total_cnt),
        'users', COALESCE((SELECT jsonb_agg(to_jsonb(paged_users.*)) FROM paged_users), '[]'::jsonb)
    );
$$;

-- 6. Owner Reports Queue Snapshot RPC
CREATE OR REPLACE FUNCTION public.get_owner_reports_snapshot(
    p_status TEXT DEFAULT 'open',
    p_limit INTEGER DEFAULT 25,
    p_offset INTEGER DEFAULT 0
)
RETURNS JSONB
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
    WITH counts AS (
        SELECT
            (SELECT COUNT(*)::INTEGER FROM public.reports WHERE status = 'open') AS open_count
    ),
    filtered_reports AS (
        SELECT
            r.id AS report_id,
            r.reporter_id AS reporter_user_id,
            COALESCE(rp.display_name, 'Deleted User') AS reporter_name,
            COALESCE(ru.phone_e164, '') AS reporter_phone_e164,
            r.target_user_id,
            COALESCE(tp.display_name, 'Unknown User') AS target_name,
            COALESCE(tu.phone_e164, '') AS target_phone_e164,
            COALESCE(tu.account_status, 'deleted') AS target_account_status,
            tp.approx_city AS target_approx_city,
            tp.approx_country AS target_approx_country,
            r.message_id,
            r.reason,
            r.details,
            r.status,
            r.created_at_ms,
            r.resolved_at_ms,
            r.resolution_note
        FROM public.reports r
        LEFT JOIN public.users ru ON ru.id = r.reporter_id
        LEFT JOIN public.user_profiles rp ON rp.user_id = r.reporter_id
        LEFT JOIN public.users tu ON tu.id = r.target_user_id
        LEFT JOIN public.user_profiles tp ON tp.user_id = r.target_user_id
        WHERE (
            p_status IS NULL
            OR p_status = 'all'
            OR r.status = p_status
        )
    ),
    total_cnt AS (
        SELECT COUNT(*)::INTEGER AS cnt FROM filtered_reports
    ),
    paged_reports AS (
        SELECT *
        FROM filtered_reports
        ORDER BY created_at_ms DESC, report_id DESC
        LIMIT GREATEST(1, LEAST(p_limit, 50))
        OFFSET GREATEST(0, p_offset)
    )
    SELECT jsonb_build_object(
        'open_count', (SELECT open_count FROM counts),
        'total_count', (SELECT cnt FROM total_cnt),
        'reports', COALESCE((SELECT jsonb_agg(to_jsonb(paged_reports.*)) FROM paged_reports), '[]'::jsonb)
    );
$$;

-- 7. Atomic Suspend + Permanent Phone Number Ban RPC
CREATE OR REPLACE FUNCTION public.suspend_user_account_tx(
    p_target_user_id TEXT,
    p_banned_by_user_id TEXT,
    p_reason TEXT,
    p_report_id TEXT DEFAULT NULL,
    p_now_ms BIGINT DEFAULT 0
)
RETURNS TABLE (
    user_id TEXT,
    phone_e164 TEXT,
    user_role TEXT
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user RECORD;
    v_clean_reason TEXT;
BEGIN
    SELECT u.id, u.phone_e164, u.role, u.account_status
    INTO v_user
    FROM public.users u
    WHERE u.id = p_target_user_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN;
    END IF;

    IF v_user.role = 'owner' THEN
        RAISE EXCEPTION 'cannot_suspend_owner';
    END IF;

    v_clean_reason := NULLIF(BTRIM(COALESCE(p_reason, '')), '');

    UPDATE public.users
    SET account_status = 'suspended',
        updated_at_ms = p_now_ms
    WHERE id = p_target_user_id;

    UPDATE public.user_profiles
    SET is_online = FALSE,
        updated_at_ms = p_now_ms
    WHERE public.user_profiles.user_id = p_target_user_id;

    INSERT INTO public.banned_phones (phone_e164, user_id, reason, banned_at_ms, banned_by_user_id)
    VALUES (v_user.phone_e164, v_user.id, v_clean_reason, p_now_ms, p_banned_by_user_id)
    ON CONFLICT (phone_e164) DO UPDATE
    SET user_id = EXCLUDED.user_id,
        reason = EXCLUDED.reason,
        banned_at_ms = EXCLUDED.banned_at_ms,
        banned_by_user_id = EXCLUDED.banned_by_user_id;

    UPDATE public.sessions
    SET revoked_at_ms = p_now_ms
    WHERE public.sessions.user_id = p_target_user_id
      AND revoked_at_ms IS NULL;

    IF p_report_id IS NOT NULL AND BTRIM(p_report_id) <> '' THEN
        UPDATE public.reports
        SET status = 'resolved',
            resolved_at_ms = p_now_ms,
            resolved_by_user_id = p_banned_by_user_id,
            resolution_note = COALESCE(v_clean_reason, 'Account suspended and phone permanently blocked')
        WHERE id = p_report_id;
    END IF;

    UPDATE public.reports
    SET status = 'resolved',
        resolved_at_ms = p_now_ms,
        resolved_by_user_id = p_banned_by_user_id,
        resolution_note = COALESCE(v_clean_reason, 'Account suspended and phone permanently blocked')
    WHERE target_user_id = p_target_user_id
      AND status = 'open';

    user_id := v_user.id;
    phone_e164 := v_user.phone_e164;
    user_role := v_user.role;
    RETURN NEXT;
END;
$$;

-- 8. Atomic Unsuspend + Remove Permanent Phone Ban RPC
CREATE OR REPLACE FUNCTION public.unsuspend_user_account_tx(
    p_target_user_id TEXT,
    p_now_ms BIGINT DEFAULT 0
)
RETURNS TABLE (
    user_id TEXT,
    phone_e164 TEXT
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user RECORD;
BEGIN
    SELECT u.id, u.phone_e164
    INTO v_user
    FROM public.users u
    WHERE u.id = p_target_user_id
    FOR UPDATE;

    IF NOT FOUND THEN
        RETURN;
    END IF;

    UPDATE public.users
    SET account_status = 'active',
        updated_at_ms = p_now_ms
    WHERE id = p_target_user_id
      AND account_status = 'suspended';

    DELETE FROM public.banned_phones
    WHERE public.banned_phones.phone_e164 = v_user.phone_e164
       OR public.banned_phones.user_id = p_target_user_id;

    user_id := v_user.id;
    phone_e164 := v_user.phone_e164;
    RETURN NEXT;
END;
$$;
