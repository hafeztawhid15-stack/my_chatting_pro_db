-- ============================================================================
-- MY CHATTING PRO — Owner Server Room Emergency Master Switch (Migration 0013)
-- Safe additive migration:
-- 1. Creates `public.system_settings` to persist the global ON/OFF server switch.
-- 2. Seeds `app_server_online = TRUE` so the app stays ON by default.
-- 3. Enables RLS with deny-all policy for anon/authenticated (service_role only).
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.system_settings (
    key TEXT PRIMARY KEY,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by_user_id TEXT,
    updated_at_ms BIGINT NOT NULL DEFAULT 0
);

INSERT INTO public.system_settings (key, is_enabled, updated_by_user_id, updated_at_ms)
VALUES ('app_server_online', TRUE, NULL, 0)
ON CONFLICT (key) DO NOTHING;

ALTER TABLE public.system_settings ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS deny_all_system_settings ON public.system_settings;
CREATE POLICY deny_all_system_settings
    ON public.system_settings
    FOR ALL
    TO anon, authenticated
    USING (FALSE)
    WITH CHECK (FALSE);
