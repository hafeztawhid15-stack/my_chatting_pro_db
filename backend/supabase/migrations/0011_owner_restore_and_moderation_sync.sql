-- ============================================================================
-- MY CHATTING PRO — Owner Monitor Restore / Unban & Filter Sync (Migration 0011)
-- Safe additive migration:
-- 1. Adds status filter ('all' | 'online' | 'suspended') + ban reason/timestamp
--    to public.get_owner_activity_snapshot
-- 2. Adds public.get_owner_banned_phones_snapshot (lists permanently banned numbers
--    even if their user account was deleted)
-- 3. Adds public.unban_phone_and_restore_tx (atomically lifts phone ban + restores
--    suspended account)
-- ============================================================================

DROP FUNCTION IF EXISTS public.get_owner_activity_snapshot(TEXT, INTEGER, INTEGER, BIGINT, BIGINT);
DROP FUNCTION IF EXISTS public.get_owner_activity_snapshot(TEXT, INTEGER, INTEGER, BIGINT, BIGINT, TEXT);

CREATE OR REPLACE FUNCTION public.get_owner_activity_snapshot(
    p_search TEXT DEFAULT NULL,
    p_limit INTEGER DEFAULT 20,
    p_offset INTEGER DEFAULT 0,
    p_last_24h_cutoff BIGINT DEFAULT 0,
    p_now_ms BIGINT DEFAULT 0,
    p_status_filter TEXT DEFAULT 'all'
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
            bp.reason AS ban_reason,
            bp.banned_at_ms,
            (SELECT d.device_name FROM public.devices d WHERE d.user_id = u.id ORDER BY d.last_active_ms DESC LIMIT 1) AS latest_device_name,
            (SELECT d.platform FROM public.devices d WHERE d.user_id = u.id ORDER BY d.last_active_ms DESC LIMIT 1) AS latest_platform,
            (SELECT d.app_version FROM public.devices d WHERE d.user_id = u.id ORDER BY d.last_active_ms DESC LIMIT 1) AS latest_app_version,
            (SELECT COUNT(*)::INTEGER FROM public.sessions s WHERE s.user_id = u.id AND s.revoked_at_ms IS NULL AND s.expires_at_ms > p_now_ms) AS active_session_count,
            (SELECT COUNT(*)::INTEGER FROM public.reports r WHERE r.target_user_id = u.id AND r.status = 'open') AS open_reports_count
        FROM public.users u
        JOIN public.user_profiles p ON p.user_id = u.id
        LEFT JOIN public.banned_phones bp
          ON bp.phone_e164 = u.phone_e164 OR bp.user_id = u.id
        WHERE u.account_status IN ('active', 'suspended')
          AND (
              COALESCE(NULLIF(BTRIM(p_status_filter), ''), 'all') = 'all'
              OR (p_status_filter = 'online' AND u.account_status = 'active' AND p.is_online = TRUE)
              OR (p_status_filter = 'suspended' AND (u.account_status = 'suspended' OR bp.phone_e164 IS NOT NULL))
          )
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

-- List all permanently banned phone numbers (including orphaned rows whose user record was deleted)
CREATE OR REPLACE FUNCTION public.get_owner_banned_phones_snapshot(
    p_search TEXT DEFAULT NULL,
    p_limit INTEGER DEFAULT 25,
    p_offset INTEGER DEFAULT 0
)
RETURNS JSONB
LANGUAGE sql
SECURITY DEFINER
SET search_path = public
AS $$
    WITH filtered_bans AS (
        SELECT
            bp.phone_e164,
            COALESCE(bp.user_id, u.id) AS user_id,
            COALESCE(p.display_name, 'Deleted / Blocked Number') AS display_name,
            COALESCE(u.country_iso2, '') AS country_iso2,
            COALESCE(u.account_status, 'banned_only') AS account_status,
            bp.reason,
            bp.banned_at_ms
        FROM public.banned_phones bp
        LEFT JOIN public.users u
          ON u.phone_e164 = bp.phone_e164 OR (bp.user_id IS NOT NULL AND u.id = bp.user_id)
        LEFT JOIN public.user_profiles p
          ON p.user_id = u.id
        WHERE (
            p_search IS NULL
            OR BTRIM(p_search) = ''
            OR bp.phone_e164 ILIKE '%' || BTRIM(p_search) || '%'
            OR COALESCE(p.display_name, '') ILIKE '%' || BTRIM(p_search) || '%'
            OR COALESCE(bp.reason, '') ILIKE '%' || BTRIM(p_search) || '%'
            OR COALESCE(u.country_iso2, '') ILIKE '%' || BTRIM(p_search) || '%'
        )
    ),
    total_cnt AS (
        SELECT COUNT(*)::INTEGER AS cnt FROM filtered_bans
    ),
    paged_bans AS (
        SELECT *
        FROM filtered_bans
        ORDER BY banned_at_ms DESC, phone_e164 ASC
        LIMIT GREATEST(1, LEAST(p_limit, 50))
        OFFSET GREATEST(0, p_offset)
    )
    SELECT jsonb_build_object(
        'total_count', (SELECT cnt FROM total_cnt),
        'banned_phones', COALESCE((SELECT jsonb_agg(to_jsonb(paged_bans.*)) FROM paged_bans), '[]'::jsonb)
    );
$$;

-- Atomically unban phone number AND reactivate user account if suspended
CREATE OR REPLACE FUNCTION public.unban_phone_and_restore_tx(
    p_phone_e164 TEXT DEFAULT NULL,
    p_user_id TEXT DEFAULT NULL,
    p_now_ms BIGINT DEFAULT 0
)
RETURNS TABLE (
    unbanned_phone_e164 TEXT,
    restored_user_id TEXT,
    account_status TEXT
)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_phone TEXT;
    v_user_id TEXT;
    v_status TEXT;
BEGIN
    v_phone := NULLIF(BTRIM(COALESCE(p_phone_e164, '')), '');
    v_user_id := NULLIF(BTRIM(COALESCE(p_user_id, '')), '');

    IF v_phone IS NULL AND v_user_id IS NULL THEN
        RETURN;
    END IF;

    IF v_phone IS NULL AND v_user_id IS NOT NULL THEN
        SELECT u.phone_e164 INTO v_phone
        FROM public.users u
        WHERE u.id = v_user_id
        LIMIT 1;
    END IF;

    IF v_phone IS NULL AND v_user_id IS NOT NULL THEN
        SELECT bp.phone_e164 INTO v_phone
        FROM public.banned_phones bp
        WHERE bp.user_id = v_user_id
        LIMIT 1;
    END IF;

    IF v_user_id IS NULL AND v_phone IS NOT NULL THEN
        SELECT u.id INTO v_user_id
        FROM public.users u
        WHERE u.phone_e164 = v_phone
        LIMIT 1;
    END IF;

    DELETE FROM public.banned_phones bp
    WHERE (v_phone IS NOT NULL AND bp.phone_e164 = v_phone)
       OR (v_user_id IS NOT NULL AND bp.user_id = v_user_id);

    IF v_user_id IS NOT NULL THEN
        UPDATE public.users u
        SET account_status = 'active',
            updated_at_ms = p_now_ms
        WHERE u.id = v_user_id
          AND u.account_status = 'suspended';

        SELECT u.account_status INTO v_status
        FROM public.users u
        WHERE u.id = v_user_id;
    END IF;

    unbanned_phone_e164 := v_phone;
    restored_user_id := v_user_id;
    account_status := COALESCE(v_status, 'unbanned');
    RETURN NEXT;
END;
$$;
