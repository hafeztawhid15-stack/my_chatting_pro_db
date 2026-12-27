-- ============================================================================
-- MY CHATTING PRO — 4-Step Email OTP PIN Reset (Migration 0012)
-- Safe additive migration:
-- 1. Adds nullable lowercase `email` column to `public.users` with partial unique index.
-- 2. Creates `public.pin_reset_otps` for strictly 60-second hashed OTP codes,
--    attempt limits, and single-use reset token consumption.
-- 3. Enables RLS with deny-all policy for anon/authenticated (service_role only).
-- ============================================================================

ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS email TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_email_lower
    ON public.users (LOWER(email))
    WHERE email IS NOT NULL AND BTRIM(email) <> '';

CREATE TABLE IF NOT EXISTS public.pin_reset_otps (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    phone_e164 TEXT NOT NULL,
    email TEXT NOT NULL,
    otp_hash TEXT NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    expires_at_ms BIGINT NOT NULL,
    used_at_ms BIGINT,
    reset_completed_at_ms BIGINT,
    created_at_ms BIGINT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pin_reset_otps_user_created
    ON public.pin_reset_otps (user_id, created_at_ms DESC);

CREATE INDEX IF NOT EXISTS idx_pin_reset_otps_phone_created
    ON public.pin_reset_otps (phone_e164, created_at_ms DESC);

ALTER TABLE public.pin_reset_otps ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS deny_all_pin_reset_otps ON public.pin_reset_otps;
CREATE POLICY deny_all_pin_reset_otps
    ON public.pin_reset_otps
    FOR ALL
    TO anon, authenticated
    USING (FALSE)
    WITH CHECK (FALSE);
