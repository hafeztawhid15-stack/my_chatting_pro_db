import { Hono } from 'hono';
import { Env } from '../../config/env';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import { ApiError } from '../../middleware/errorHandler';
import { rateLimitMiddleware } from '../../middleware/rateLimit';

export const warningsRoutes = new Hono<{ Bindings: Env; Variables: AppVariables }>();

const ALLOWED_IMAGE_MIMES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const MAX_REPLY_TEXT_LEN = 1000;
const MAX_IMAGE_BASE64_LEN = 900_000;

function sanitizeReplyText(raw: unknown): string | null {
  if (typeof raw !== 'string') return null;
  const cleaned = raw
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .trim()
    .slice(0, MAX_REPLY_TEXT_LEN);
  return cleaned.length > 0 ? cleaned : null;
}

warningsRoutes.get('/', authMiddleware, async (c) => {
  const auth = c.get('auth');
  const db = c.get('db');
  const nowMs = Date.now();
  await db.purgeExpiredOfficialWarnings(nowMs).catch(() => undefined);
  const rows = await db.listOfficialWarningsForUser(auth.userId, 100, nowMs);
  const warnings = rows.map((row) => ({
    id: row.id,
    message: row.message,
    createdAtMs: Number(row.created_at_ms ?? 0),
    readAtMs: row.read_at_ms !== null && row.read_at_ms !== undefined ? Number(row.read_at_ms) : null,
    replyText: row.reply_text ?? null,
    replyImageBase64: row.reply_image_base64 ?? null,
    replyImageMime: row.reply_image_mime ?? null,
    repliedAtMs:
      row.replied_at_ms !== null && row.replied_at_ms !== undefined
        ? Number(row.replied_at_ms)
        : null,
  }));
  const unreadCount = warnings.filter((w) => w.readAtMs === null).length;
  return c.json({ warnings, unreadCount });
});

warningsRoutes.post('/read', authMiddleware, async (c) => {
  const auth = c.get('auth');
  const db = c.get('db');
  await db.markOfficialWarningsReadForUser(auth.userId, Date.now());
  return c.json({ ok: true });
});

warningsRoutes.post(
  '/:warningId/reply',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'warning_reply',
    maxRequests: 15,
    windowMs: 60_000,
    blockMs: 120_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const auth = c.get('auth');
    const db = c.get('db');
    const warningId = (c.req.param('warningId') ?? '').trim();
    if (!warningId) {
      throw new ApiError(400, 'invalid_warning_id', 'Warning ID is required.');
    }

    const body = await c.req
      .json<{ text?: string; imageBase64?: string; imageMime?: string }>()
      .catch(() => ({ text: undefined, imageBase64: undefined, imageMime: undefined }));

    const replyText = sanitizeReplyText(body.text);
    let replyImageBase64: string | null = null;
    let replyImageMime: string | null = null;

    if (typeof body.imageBase64 === 'string' && body.imageBase64.trim().length > 0) {
      const cleanedBase64 = body.imageBase64.replace(/\s+/g, '').trim();
      if (cleanedBase64.length > MAX_IMAGE_BASE64_LEN) {
        throw new ApiError(413, 'image_too_large', 'Photo is too large. Please choose a smaller photo.');
      }
      if (!/^[A-Za-z0-9+/=]+$/.test(cleanedBase64)) {
        throw new ApiError(400, 'invalid_image', 'Invalid photo data.');
      }
      const rawMime = typeof body.imageMime === 'string' ? body.imageMime.trim().toLowerCase() : 'image/jpeg';
      replyImageMime = ALLOWED_IMAGE_MIMES.has(rawMime) ? rawMime : 'image/jpeg';
      replyImageBase64 = cleanedBase64;
    }

    if (!replyText && !replyImageBase64) {
      throw new ApiError(400, 'empty_reply', 'Please write a message or attach a photo.');
    }

    const nowMs = Date.now();
    const result = await db.submitOfficialWarningReply({
      warningId,
      userId: auth.userId,
      replyText,
      replyImageBase64,
      replyImageMime,
      repliedAtMs: nowMs,
    });

    if (result.status === 'not_found') {
      throw new ApiError(404, 'warning_not_found', 'Warning not found.');
    }
    if (result.status === 'already_replied') {
      throw new ApiError(409, 'already_replied', 'You have already replied to this warning.');
    }

    return c.json({
      ok: true,
      warning: {
        id: result.row.id,
        message: result.row.message,
        createdAtMs: Number(result.row.created_at_ms ?? 0),
        readAtMs:
          result.row.read_at_ms !== null && result.row.read_at_ms !== undefined
            ? Number(result.row.read_at_ms)
            : null,
        replyText: result.row.reply_text ?? null,
        replyImageBase64: result.row.reply_image_base64 ?? null,
        replyImageMime: result.row.reply_image_mime ?? null,
        repliedAtMs:
          result.row.replied_at_ms !== null && result.row.replied_at_ms !== undefined
            ? Number(result.row.replied_at_ms)
            : nowMs,
      },
    });
  }
);
