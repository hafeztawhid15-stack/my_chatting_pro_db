export interface Env {
  USER_COORDINATOR: DurableObjectNamespace;
  CONVERSATION_COORDINATOR: DurableObjectNamespace;

  ENVIRONMENT: string;
  SUPABASE_STORAGE_BUCKET?: string;
  ACCESS_TOKEN_TTL_SECONDS: string;
  REFRESH_TOKEN_TTL_SECONDS: string;
  MEDIA_URL_TTL_SECONDS: string;
  MAX_IMAGE_BYTES: string;
  MAX_VIDEO_BYTES: string;
  MAX_AUDIO_BYTES: string;
  MAX_FILE_BYTES: string;
  ALLOWED_STUN_URL: string;

  // Worker Secrets (stored via `wrangler secret put` or `.dev.vars`, never in client APK)
  SUPABASE_URL: string;
  SUPABASE_SERVICE_ROLE_KEY: string;
  JWT_ACCESS_SECRET: string;
  JWT_REFRESH_SECRET: string;
  PIN_PEPPER: string;
  MEDIA_SIGNING_SECRET: string;
  OWNER_MONITOR_KEY?: string;
  OWNER_USER_IDS?: string;

  // Optional Backblaze B2 private-bucket storage secrets (preferred over Supabase Storage when configured)
  B2_KEY_ID?: string;
  B2_APPLICATION_KEY?: string;
  B2_BUCKET_NAME?: string;
  B2_BUCKET_ID?: string;

  // Optional dedicated TURN server credentials
  CLOUDFLARE_TURN_TOKEN_ID?: string;
  CLOUDFLARE_TURN_API_TOKEN?: string;
  TURNIX_API_TOKEN?: string;
  STATIC_TURN_URLS?: string;
  STATIC_TURN_USERNAME?: string;
  STATIC_TURN_CREDENTIAL?: string;

  // Optional GTSACM AI (Gemini API) secret stored in Cloudflare Worker Secrets
  GEMINI_API_KEY?: string;
  GEMINI_MODEL?: string;

  // Optional Email OTP secrets for 4-step PIN reset (Brevo or Resend via Cloudflare Worker Secrets)
  BREVO_API_KEY?: string;
  RESEND_API_KEY?: string;
  EMAIL_FROM?: string;
  EMAIL_FROM_NAME?: string;

  // Optional Firebase Cloud Messaging (FCM HTTP v1) push secrets via Cloudflare Worker Secrets.
  // Recommended: paste the entire Firebase Service Account JSON into FCM_SERVICE_ACCOUNT_JSON.
  FCM_SERVICE_ACCOUNT_JSON?: string;
  FCM_PROJECT_ID?: string;
  FCM_CLIENT_EMAIL?: string;
  FCM_PRIVATE_KEY?: string;

  // Optional NexWall Wallpaper API secret (stored in Cloudflare Worker Secrets only, never in APK)
  NEXWALL_API_KEY?: string;
}

export interface AuthContext {
  userId: string;
  deviceId: string;
  sessionId: string;
  userRole: 'user' | 'owner';
}

export function getIntEnv(value: string | undefined, fallback: number): number {
  if (!value) return fallback;
  const parsed = Number.parseInt(value, 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
}
