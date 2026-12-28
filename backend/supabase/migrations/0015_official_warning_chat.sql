-- ============================================================================
-- MY CHATTING PRO — Official "Tawhid Sheikh" Warning Chat (Migration 0015)
-- Safe additive migration:
-- 1. Creates `public.official_warnings` to store Owner-sent warnings delivered
--    directly into every user's official "Tawhid Sheikh" chat (NOT notifications).
-- 2. Supports strictly ONE reply per warning (text and/or compressed image) via
--    conditional update (`replied_at_ms IS NULL`).
-- 3. Enables RLS with deny-all policy for anon/authenticated (service_role only).
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.official_warnings (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    warned_by_user_id TEXT,
    report_id TEXT,
    message TEXT NOT NULL,
    created_at_ms BIGINT NOT NULL,
    read_at_ms BIGINT,
    reply_text TEXT,
    reply_image_base64 TEXT,
    reply_image_mime TEXT,
    replied_at_ms BIGINT
);

CREATE INDEX IF NOT EXISTS idx_official_warnings_user_created
    ON public.official_warnings(user_id, created_at_ms DESC);

CREATE INDEX IF NOT EXISTS idx_official_warnings_created
    ON public.official_warnings(created_at_ms DESC);

ALTER TABLE public.official_warnings ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS deny_all_official_warnings ON public.official_warnings;
CREATE POLICY deny_all_official_warnings
    ON public.official_warnings
    FOR ALL
    TO anon, authenticated
    USING (FALSE)
    WITH CHECK (FALSE);
