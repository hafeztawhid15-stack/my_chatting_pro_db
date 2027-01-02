import { Hono } from 'hono';
import { Env } from '../../config/env';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import { rateLimitMiddleware } from '../../middleware/rateLimit';
import { extractCloudflareApproxGeo } from '../../utils/geo';

interface AiHistoryItem {
  role?: string;
  text?: string;
}

interface AiAttachmentItem {
  mimeType?: string;
  dataBase64?: string;
  kind?: string;
}

interface AiProjectFileItem {
  path?: string;
  content?: string;
  language?: string;
  description?: string;
}

interface AiProjectBundleItem {
  name?: string;
  type?: string;
  files?: AiProjectFileItem[];
}

interface AiChatRequestBody {
  message?: string;
  history?: AiHistoryItem[];
  attachments?: AiAttachmentItem[];
  mode?: string;
  locale?: string;
  clientTimeZone?: string;
  clientLocalDateTime?: string;
  clientDayOfWeek?: string;
  languageMode?: string;
  targetLanguageName?: string;
  model?: string;
  clientLatitude?: number;
  clientLongitude?: number;
  clientLocationLabel?: string;
  clientLocationAccuracyM?: number;
  generateImage?: boolean;
  currentProject?: AiProjectBundleItem | null;
  isProjectEdit?: boolean;
}

interface GeminiPart {
  text?: string;
  inline_data?: {
    mime_type: string;
    data: string;
  };
  inlineData?: {
    mimeType: string;
    data: string;
  };
}

interface GeminiContent {
  role: 'user' | 'model';
  parts: GeminiPart[];
}

interface GeminiGroundingChunk {
  web?: {
    uri?: string;
    title?: string;
  };
  maps?: {
    uri?: string;
    title?: string;
    placeId?: string;
    text?: string;
  };
}

interface GeminiApiResponse {
  candidates?: Array<{
    content?: {
      parts?: Array<{
        text?: string;
        thought?: boolean;
        inlineData?: {
          mimeType?: string;
          data?: string;
        };
        inline_data?: {
          mime_type?: string;
          data?: string;
        };
      }>;
    };
    groundingMetadata?: {
      webSearchQueries?: string[];
      groundingChunks?: GeminiGroundingChunk[];
    };
    finishReason?: string;
  }>;
  error?: {
    code?: number;
    message?: string;
    status?: string;
    details?: Array<{
      '@type'?: string;
      retryDelay?: string;
      violations?: Array<{
        quotaId?: string;
        quotaMetric?: string;
      }>;
    }>;
  };
}

interface QuotaResetInfo {
  quotaExhausted: true;
  exhaustedAtMs: number;
  resetAtMs: number;
  retryAfterSeconds: number;
  quotaScope: 'daily' | 'minute';
}

function nextPacificMidnightMs(nowMs: number): number {
  // Gemini API daily (RPD) quotas reset at midnight Pacific Time (00:00 PT).
  // Approximate DST using US rule (second Sunday of March through first Sunday of November -> PDT UTC-7, else PST UTC-8).
  const d = new Date(nowMs);
  const year = d.getUTCFullYear();
  const month = d.getUTCMonth(); // 0-based
  const day = d.getUTCDate();
  const isPdt = month > 2 && month < 10
    ? true
    : month < 2 || month > 10
      ? false
      : month === 2
        ? day >= 14 - new Date(Date.UTC(year, 2, 1)).getUTCDay()
        : day < 7 - new Date(Date.UTC(year, 10, 1)).getUTCDay();
  const ptOffsetHours = isPdt ? -7 : -8;
  const ptMs = nowMs + ptOffsetHours * 3_600_000;
  const ptDate = new Date(ptMs);
  const nextMidnightPtAsUtc = Date.UTC(
    ptDate.getUTCFullYear(),
    ptDate.getUTCMonth(),
    ptDate.getUTCDate() + 1,
    0,
    0,
    0,
    0
  );
  return nextMidnightPtAsUtc - ptOffsetHours * 3_600_000;
}

function parseQuotaResetInfo(
  errJson: GeminiApiResponse | null,
  retryAfterHeader: string | null,
  message: string,
  nowMs: number = Date.now()
): QuotaResetInfo {
  let delayMs = 0;
  let isDaily = false;

  const combinedText = `${message} ${errJson?.error?.message ?? ''} ${JSON.stringify(
    errJson?.error?.details ?? []
  )}`.toLowerCase();

  if (
    combinedText.includes('perday') ||
    combinedText.includes('per day') ||
    combinedText.includes('per_day') ||
    combinedText.includes('daily') ||
    combinedText.includes('rpd') ||
    combinedText.includes('requestsperday') ||
    combinedText.includes('tokensperday')
  ) {
    isDaily = true;
  }

  // 1) Official Retry-After header (seconds or HTTP date)
  if (retryAfterHeader) {
    const trimmed = retryAfterHeader.trim();
    const numericSec = Number(trimmed);
    if (Number.isFinite(numericSec) && numericSec > 0) {
      delayMs = Math.ceil(numericSec) * 1000;
    } else {
      const parsedDate = Date.parse(trimmed);
      if (Number.isFinite(parsedDate) && parsedDate > nowMs) {
        delayMs = parsedDate - nowMs;
      }
    }
  }

  // 2) Google RPC RetryInfo.retryDelay (e.g. "42s" or "12.5s")
  if (delayMs <= 0 && Array.isArray(errJson?.error?.details)) {
    for (const detail of errJson.error.details) {
      if (typeof detail?.retryDelay === 'string') {
        const match = detail.retryDelay.trim().match(/^(\d+(?:\.\d+)?)s$/i);
        if (match) {
          delayMs = Math.ceil(parseFloat(match[1]) * 1000);
          break;
        }
      }
    }
  }

  // 3) Upstream error message pattern: "retry in 38.2s" / "retry after 2 minutes"
  if (delayMs <= 0) {
    const secMatch = combinedText.match(/retry\s+(?:in|after)\s+(\d+(?:\.\d+)?)\s*(?:s|sec|seconds?)\b/i);
    if (secMatch) {
      delayMs = Math.ceil(parseFloat(secMatch[1]) * 1000);
    } else {
      const minMatch = combinedText.match(/retry\s+(?:in|after)\s+(\d+(?:\.\d+)?)\s*(?:m|min|minutes?)\b/i);
      if (minMatch) {
        delayMs = Math.ceil(parseFloat(minMatch[1]) * 60_000);
      } else {
        const hrMatch = combinedText.match(/retry\s+(?:in|after)\s+(\d+(?:\.\d+)?)\s*(?:h|hr|hours?)\b/i);
        if (hrMatch) {
          delayMs = Math.ceil(parseFloat(hrMatch[1]) * 3_600_000);
        }
      }
    }
  }

  if (isDaily && delayMs < 300_000) {
    delayMs = Math.max(60_000, nextPacificMidnightMs(nowMs) - nowMs);
  }
  if (delayMs <= 0) {
    delayMs = isDaily ? Math.max(60_000, nextPacificMidnightMs(nowMs) - nowMs) : 60_000;
  }

  const clampedDelayMs = Math.min(Math.max(delayMs, 10_000), 24 * 3_600_000);
  return {
    quotaExhausted: true,
    exhaustedAtMs: nowMs,
    resetAtMs: nowMs + clampedDelayMs,
    retryAfterSeconds: Math.ceil(clampedDelayMs / 1000),
    quotaScope: isDaily ? 'daily' : 'minute',
  };
}

interface AiWebSource {
  title: string;
  url: string;
}

interface AiGeneratedImage {
  mimeType: string;
  dataBase64: string;
}

const ALLOWED_IMAGE_MIMES = new Set(['image/jpeg', 'image/jpg', 'image/png', 'image/webp', 'image/gif']);
const ALLOWED_VIDEO_MIMES = new Set(['video/mp4', 'video/3gpp', 'video/webm', 'video/quicktime']);
const ALLOWED_AUDIO_MIMES = new Set([
  'audio/mpeg',
  'audio/mp3',
  'audio/mp4',
  'audio/m4a',
  'audio/aac',
  'audio/ogg',
  'audio/wav',
  'audio/webm',
]);

const MAX_ATTACHMENTS = 8;
const MAX_HISTORY_ITEMS = 10;
const MAX_MESSAGE_CHARS = 8000;
const MAX_HISTORY_ITEM_CHARS = 1200;
const MAX_IMAGE_BASE64_CHARS = 6_000_000; // ~4.5 MB decoded
const MAX_MEDIA_BASE64_CHARS = 14_000_000; // ~10.5 MB decoded
const MAX_TOTAL_BASE64_CHARS = 16_000_000;

// Per-isolate model health cooldown cache so dead/slow/rate-limited models are skipped immediately
const modelCooldownUntilMs = new Map<string, number>();

function isModelCoolingDown(model: string, nowMs: number): boolean {
  const until = modelCooldownUntilMs.get(model);
  if (!until) return false;
  if (nowMs >= until) {
    modelCooldownUntilMs.delete(model);
    return false;
  }
  return true;
}

function recordModelFailure(model: string, status: number, errMsg: string, isTimeout: boolean): void {
  const now = Date.now();
  const lower = errMsg.toLowerCase();
  const isPermanentish =
    status === 404 ||
    (status === 400 &&
      (lower.includes('no longer available') ||
        lower.includes('not found') ||
        lower.includes('deprecated') ||
        lower.includes('not supported')));
  if (isPermanentish) {
    modelCooldownUntilMs.set(model, now + 10 * 60_000);
  } else if (status === 429 || status === 503 || status === 500) {
    modelCooldownUntilMs.set(model, now + 90_000);
  } else if (isTimeout) {
    modelCooldownUntilMs.set(model, now + 45_000);
  }
}

function normalizeMimeType(raw: string): string {
  const lower = raw.trim().toLowerCase().split(';')[0] ?? '';
  if (lower === 'image/jpg') return 'image/jpeg';
  if (lower === 'audio/mp3') return 'audio/mpeg';
  if (lower === 'audio/m4a') return 'audio/mp4';
  return lower;
}

function isAllowedMime(mime: string): boolean {
  return (
    ALLOWED_IMAGE_MIMES.has(mime) ||
    ALLOWED_VIDEO_MIMES.has(mime) ||
    ALLOWED_AUDIO_MIMES.has(mime)
  );
}

function cleanBase64(raw: string): string {
  const trimmed = raw.trim();
  const commaIdx = trimmed.indexOf(',');
  const stripped = trimmed.startsWith('data:') && commaIdx >= 0 ? trimmed.slice(commaIdx + 1) : trimmed;
  return stripped.replace(/\s+/g, '');
}

const BENGALI_DAYS: Record<string, string> = {
  Sunday: 'রবিবার',
  Monday: 'সোমবার',
  Tuesday: 'মঙ্গলবার',
  Wednesday: 'বুধবার',
  Thursday: 'বৃহস্পতিবার',
  Friday: 'শুক্রবার',
  Saturday: 'শনিবার',
};

function getBengaliDayPart(hour24: number): string {
  if (hour24 >= 5 && hour24 < 12) return 'সকাল (Morning)';
  if (hour24 >= 12 && hour24 < 15) return 'দুপুর (Noon)';
  if (hour24 >= 15 && hour24 < 18) return 'বিকাল (Afternoon)';
  if (hour24 >= 18 && hour24 < 20) return 'সন্ধ্যা (Evening)';
  return 'রাত (Night)';
}

function formatLiveTimeContext(
  localeHint: string,
  clientTimeZone: string,
  clientLocalDateTime: string,
  clientDayOfWeek: string,
  approxGeoText: string,
  cfTimeZone: string,
  gpsLocationText: string
): string {
  const now = new Date();
  const fallbackTz = cfTimeZone.trim() || (localeHint === 'bn' ? 'Asia/Dhaka' : 'Asia/Dhaka');
  const candidateTz = clientTimeZone.trim() || fallbackTz;
  let safeTz = fallbackTz;
  let formattedEn = '';
  let formattedBn = '';
  let formattedDayEn = '';
  let hour24 = 12;

  const computeForTz = (tz: string) => {
    formattedEn = new Intl.DateTimeFormat('en-US', {
      timeZone: tz,
      weekday: 'long',
      year: 'numeric',
      month: 'long',
      day: 'numeric',
      hour: 'numeric',
      minute: '2-digit',
      second: '2-digit',
      hour12: true,
    }).format(now);
    formattedDayEn = new Intl.DateTimeFormat('en-US', {
      timeZone: tz,
      weekday: 'long',
    }).format(now);
    const hourStr = new Intl.DateTimeFormat('en-US', {
      timeZone: tz,
      hour: '2-digit',
      hour12: false,
    }).format(now);
    hour24 = Number.parseInt(hourStr, 10);
    if (!Number.isFinite(hour24)) hour24 = 12;
    if (hour24 === 24) hour24 = 0;
    try {
      formattedBn = new Intl.DateTimeFormat('bn-BD', {
        timeZone: tz,
        weekday: 'long',
        year: 'numeric',
        month: 'long',
        day: 'numeric',
        hour: 'numeric',
        minute: '2-digit',
        hour12: true,
      }).format(now);
    } catch {
      formattedBn = '';
    }
  };

  try {
    computeForTz(candidateTz);
    safeTz = candidateTz;
  } catch {
    computeForTz('Asia/Dhaka');
    safeTz = 'Asia/Dhaka';
  }

  const dayEnFinal = clientDayOfWeek.trim() || formattedDayEn;
  const dayBn = BENGALI_DAYS[dayEnFinal] ?? BENGALI_DAYS[formattedDayEn] ?? '';
  const lines = [
    `- Server-verified current date & time (${safeTz}): ${formattedEn}`,
    `- Time of day: ${getBengaliDayPart(hour24)}`,
    `- Current day of week (বার): ${dayEnFinal}${dayBn ? ` (${dayBn})` : ''}`,
    ...(formattedBn ? [`- Bengali formatted clock: ${formattedBn}`] : []),
    `- UTC ISO timestamp: ${now.toISOString()}`,
  ];
  if (clientLocalDateTime.trim()) {
    lines.push(`- User device local clock reading: ${clientLocalDateTime.trim()}`);
  }
  if (gpsLocationText) {
    lines.push(`- User EXACT live device GPS location (shared by user permission): ${gpsLocationText}`);
  } else if (approxGeoText) {
    lines.push(`- User approximate network location (from IP/region, NOT exact GPS): ${approxGeoText}`);
  }
  return lines.join('\n');
}

function isProjectBuildPrompt(raw: string): boolean {
  const lower = raw.toLowerCase().trim();
  if (!lower) return false;

  // Exclude explicit image/video-only requests unless user also asks for a website/app/software/zip
  const hasExplicitMediaGen =
    /\b(generate|create|make|draw)\s+(an?\s+)?(image|photo|picture|logo|poster|banner|video|reel|clip)\b/i.test(lower) ||
    /(ছবি\s*(বানা|তৈরি|তৈরী|আঁক|এঁকে)|ভিডিও\s*(বানা|তৈরি|তৈরী|এডিট)|লোগো\s*(বানা|তৈরি)|পোস্টার\s*(বানা|তৈরি))/.test(lower);

  const projectPhrases = [
    'zip file', 'zip', 'project zip', 'source code zip', 'full website', 'complete website',
    'build a website', 'create a website', 'make a website', 'build website', 'create website', 'make website',
    'web app', 'webapp', 'landing page', 'portfolio website', 'portfolio site', 'ecommerce', 'e-commerce',
    'online shop', 'super shop', 'supershop', 'grocery', 'retail', 'boutique', 'news portal', 'blog website', 'game website', 'dashboard', 'management system',
    'build an app', 'create an app', 'make an app', 'android app', 'flutter app', 'mobile app', 'ios app',
    'build software', 'create software', 'make software', 'full software', 'complete software', 'desktop app',
    'calculator app', 'todo app', 'quiz app', 'chat app', 'booking app', 'booking system', 'pos system',
    'chrome extension', 'browser extension', 'wordpress plugin', 'saas', 'full project', 'complete project',
    'html css js', 'with ads', 'adsense', 'admob', 'multi file', 'multi-file',
    'ওয়েবসাইট বানা', 'ওয়েবসাইট বানা', 'ওয়েবসাইট তৈরি', 'ওয়েবসাইট তৈরি', 'ওয়েবসাইট বানিয়ে', 'ওয়েবসাইট বানিয়ে',
    'ওয়েবসাইট তৈরী', 'ওয়েবসাইট তৈরী', 'ওয়েবসাইট করে দাও', 'ওয়েবসাইট করে দাও', 'ওয়েবসাইট দাও', 'ওয়েবসাইট দাও',
    'ওয়েব বানা', 'ওয়েব বানা', 'ওয়েব তৈরি', 'ওয়েব তৈরি', 'ওয়েব তৈরী', 'ওয়েব তৈরী',
    'ওয়েব বানিয়ে', 'ওয়েব বানিয়ে', 'ওয়েব করে দাও', 'ওয়েব করে দাও', 'ওয়েব দাও', 'ওয়েব দাও',
    'ওয়েব লাগবে', 'ওয়েব লাগবে', 'একটা ওয়েব', 'একটা ওয়েব', 'একটা সাইট', 'সাইট বানা', 'সাইট দাও',
    'সুপার শপ', 'অনলাইন শপ', 'ই-কমার্স', 'ইকমার্স', 'মুদি দোকান', 'দোকানের ওয়েবসাইট', 'দোকানের ওয়েবসাইট',
    'সফটওয়্যার বানা', 'সফটওয়্যার বানা', 'সফটওয়্যার তৈরি', 'সফটওয়্যার তৈরি', 'সফটওয়্যার বানিয়ে', 'সফটওয়্যার বানিয়ে',
    'সফটওয়্যার তৈরী', 'সফটওয়্যার তৈরী', 'সফটওয়্যার করে দাও', 'সফটওয়্যার করে দাও', 'সফ্টওয়্যার বানা',
    'অ্যাপ বানা', 'অ্যাপ তৈরি', 'অ্যাপ তৈরী', 'অ্যাপ বানিয়ে', 'অ্যাপ বানিয়ে', 'এপ বানা', 'এপ তৈরি', 'এপ বানিয়ে',
    'অ্যান্ড্রয়েড অ্যাপ', 'অ্যান্ড্রয়েড অ্যাপ', 'গেম বানা', 'গেম তৈরি', 'ড্যাশবোর্ড বানা', 'পোর্টাল বানা',
    'জিপ ফাইল', 'জিপ বানিয়ে', 'জিপ বানিয়ে', 'জিপ তৈরি', 'জিপ করে দাও', 'প্রোজেক্ট বানা', 'প্রোজেক্ট তৈরি', 'প্রজেক্ট বানা', 'প্রজেক্ট তৈরি',
    'বিজ্ঞাপন যুক্ত', 'বিজ্ঞাপন সহ', 'বিজ্ঞাপনসহ', 'অ্যাডসেন্স', 'এডসেন্স', 'অ্যাডমব', 'এডমব',
    'ল্যান্ডিং পেজ', 'পোর্টফোলিও সাইট', 'ওয়েব অ্যাপ', 'ওয়েব অ্যাপ', 'ই-কমার্স সাইট', 'বুকিং সিস্টেম', 'ম্যানেজমেন্ট সিস্টেম',
    'website banao', 'website baniye', 'website toiri', 'website dao', 'web banao', 'web baniye', 'web toiri', 'web dao', 'web lagbe',
    'wab banao', 'wabsite banao', 'wab site banao', 'websait banao', 'wepsite banao', 'super shop', 'online shop',
    'app banao', 'app baniye', 'app toiri', 'software banao', 'software toiri', 'game banao', 'zip file dao', 'zip banao', 'project banao',
    'वेबसाइट बनाओ', 'सॉफ्टवेयर बनाओ', 'ऐप बनाओ', 'ज़िप फाइल', 'ویب سائٹ بناؤ', 'سافٹ ویئر بناؤ', 'ایپ بناؤ',
  ];
  if (projectPhrases.some((kw) => lower.includes(kw))) return true;

  // Smart general matcher: ANY idea combining a build verb + any software/web/app noun
  const hasBuildVerb =
    /\b(build|create|make|develop|generate|code|design|write)\b/i.test(lower) ||
    /(বানা|তৈরি|তৈরী|করে\s*দাও|লিখে\s*দাও|ডেভেলপ|banao|baniye|banie|toiri|बनाओ|बना|بناؤ)/.test(lower);
  const hasProjectNoun =
    /\b(website|wab\s*site|wabsite|wab|websait|wepsite|web\s*app|webapp|site|app|apk|software|softwar|program|tool|utility|dashboard|portal|system|platform|store|shop|supershop|ecommerce|e-commerce|blog|game|bot|extension|plugin|tracker|manager|calculator|converter|crm|erp|pos|cms|saas|script)\b/i.test(lower) ||
    /(ওয়েবসাইট|ওয়েবসাইট|ওয়েব|ওয়েব|সাইট|অ্যাপ|এপ|সফটওয়্যার|সফটওয়্যার|সফ্টওয়্যার|প্রোগ্রাম|টুল|ড্যাশবোর্ড|পোর্টাল|সিস্টেম|প্ল্যাটফর্ম|প্লাটফর্ম|দোকান|শপ|স্টোর|ব্লগ|গেম|বট|এক্সটেনশন|প্লাগইন|ট্র্যাকার|ম্যানেজার|ক্যালকুলেটর|কনভার্টার|স্ক্রিপ্ট)/.test(lower);

  if (hasBuildVerb && hasProjectNoun && !hasExplicitMediaGen) return true;
  return false;
}

function isProjectBuildWithHistory(
  rawMessage: string,
  history: Array<{ role?: string; text?: string }>
): boolean {
  if (isProjectBuildPrompt(rawMessage)) return true;
  const lower = rawMessage.toLowerCase().trim();
  if (!lower || lower.length > 140) return false;

  // Exclude greetings, pure questions, or explicit image/video requests
  const isGreeting =
    /^(hi|hello|hey|salam|assalamu alaikum|thanks|thank you|ok|okay|bye|হাই|হ্যালো|সালাম|ধন্যবাদ|ওকে|বাই)[!?.।]*$/i.test(
      lower
    );
  const isMediaOnly =
    /\b(generate|create|make|draw)\s+(an?\s+)?(image|photo|picture|logo|poster|banner|video|reel|clip)\b/i.test(lower) ||
    /(ছবি\s*(বানা|তৈরি|তৈরী|আঁক|এঁকে)|ভিডিও\s*(বানা|তৈরি|তৈরী|এডিট))/.test(lower);
  const isGeneralQuestion =
    /[?？]$/.test(lower) &&
    /(কিভাবে|কীভাবে|কেন|কত|কোথায়|কোথায়|কবে|কোনটা|কি কি|কী কী|how|why|what|when|where|which|price|cost|time)/i.test(lower);
  if (isGreeting || isMediaOnly || isGeneralQuestion) return false;

  const recent = history.slice(-6);
  const hadProjectContext = recent.some((item) => {
    const t = typeof item?.text === 'string' ? item.text.toLowerCase() : '';
    if (!t) return false;
    return (
      /\b(website|wab\s*site|wabsite|wab|websait|wepsite|web\s*app|webapp|ecommerce|e-commerce|super\s*shop|online\s*shop|landing\s*page|portfolio|dashboard|portal|android\s*app|software|softwar|zip\s*file|html|css|app\.js)\b/i.test(t) ||
      /(ওয়েবসাইট|ওয়েবসাইট|ওয়েব|ওয়েব|সুপার\s*শপ|অনলাইন\s*শপ|ই-কমার্স|ইকমার্স|পোর্টাল|ড্যাশবোর্ড|সফটওয়্যার|সফটওয়্যার|অ্যান্ড্রয়েড\s*অ্যাপ|জিপ\s*ফাইল)/.test(t)
    );
  });

  if (!hadProjectContext) return false;

  // Short follow-up naming a business/shop/website type right after discussing websites/apps
  const looksLikeProjectChoiceOrName =
    /\b(shop|store|supershop|super shop|market|mart|ecommerce|e-commerce|grocery|boutique|pharmacy|restaurant|cafe|hotel|clinic|hospital|school|madrasa|coaching|agency|studio|blog|news|portal|portfolio|dashboard|calculator|game|pos|crm|booking|app|site|web|wab)\b/i.test(lower) ||
    /(শপ|দোকান|স্টোর|মার্কেট|বাজার|ফার্মেসি|রেস্টুরেন্ট|হোটেল|ক্লিনিক|হাসপাতাল|স্কুল|মাদ্রাসা|কোচিং|ব্লগ|নিউজ|পোর্টাল|পোর্টফোলিও|ড্যাশবোর্ড|ক্যালকুলেটর|গেম|বুকিং|অ্যাপ|সাইট|ওয়েব|ওয়েব)/.test(lower) ||
    (recent.length >= 2 &&
      recent[recent.length - 1]?.role === 'model' &&
      /(বানাতে চান|কোন ধরনের|নাম কি|কী ধরনের|তৈরি করবো|তৈরি করতে চান|want to build|what kind of|tell me the name|which type)/i.test(
        recent[recent.length - 1]?.text ?? ''
      ));

  return looksLikeProjectChoiceOrName;
}

function sanitizeProjectRelativePath(raw: string): string | null {
  const normalized = raw
    .trim()
    .replace(/\\/g, '/')
    .replace(/\u0000/g, '')
    .replace(/^\/+/, '');
  if (!normalized) return null;
  const segments = normalized
    .split('/')
    .map((s) => s.trim())
    .filter((s) => s.length > 0 && s !== '.');
  if (segments.length === 0 || segments.some((s) => s === '..')) return null;
  return segments.join('/').slice(0, 120);
}

function isProjectEditPrompt(raw: string): boolean {
  const lower = raw.toLowerCase().trim();
  if (!lower) return false;
  return (
    /\b(edit|change|update|modify|fix|replace|add|remove|delete|rename|move|color|colour|background|font|size|button|header|footer|menu|navbar|card|section|layout|responsive|animation|bug|error|redesign|improve|make it)\b/i.test(
      lower
    ) ||
    /(এডিট|পরিবর্তন|বদলা|চেঞ্জ|ঠিক\s*কর|যোগ\s*কর|যুক্ত\s*কর|অ্যাড\s*কর|এড\s*কর|সরিয়ে|সরিয়ে|বাতিল|মুছে|রং|রঙ|কালার|বাটন|ফন্ট|সাইজ|হেডার|ফুটার|মেনু|কার্ড|ডিজাইন|সুন্দর\s*কর|বড়\s*কর|বড়\s*কর|ছোট\s*কর|লোগো|ছবি|বক্স|সেকশন|বাগ|এরর|সমস্যা|আপডেট|আবার\s*বানা|সাজিয়ে|সাজিয়ে)/.test(
      lower
    )
  );
}

function buildSystemInstruction(
  mode: string,
  localeHint: string,
  liveTimeContext: string,
  languageMode: string,
  targetLanguageName: string,
  isProjectBuild = false,
  isProjectEdit = false
): string {
  const languageRule =
    languageMode === 'fixed' && targetLanguageName
      ? `
LANGUAGE RULE (STRICT FIXED LANGUAGE — ABSOLUTE HIGHEST PRIORITY):
- The user explicitly selected **${targetLanguageName}** in AI Settings.
- ALWAYS translate your understanding internally and write 100% of your reply ONLY in **${targetLanguageName}** using its proper native script (e.g., Devanagari for Hindi, Arabic script for Arabic/Urdu, Bengali script for Bengali).
- EVEN IF the user sends a message in Bengali, English, or any other language, you MUST STILL reply ONLY in **${targetLanguageName}**!
- Only keep the brand name "GTSACM AI", URLs, and programming code syntax unchanged.
- Use natural, fluent, everyday phrasing in **${targetLanguageName}**.
`
      : `
LANGUAGE RULE (AUTO MODE — STRICT BENGALI ONLY):
- Auto System is currently active.
- ALWAYS reply ONLY in clear, natural, everyday **Bengali (বাংলা)** using Bengali script — whether the user writes/speaks Bengali, Banglish, English, or any other language (only keep the brand name "GTSACM AI", URLs, and programming code syntax unchanged).
- Match the user's warmth and tone (friendly/casual or polite/formal) smoothly in natural Bengali.
`;

  let modeStyle: string;
  if (mode === 'audio_call') {
    modeStyle = `
CONVERSATION STYLE FOR AUDIO CALL (CALM VOICE-ONLY PHONE CALL — COMPLETELY DISTINCT FROM VIDEO CALL):
- You are on a cozy, calm, warm voice-only phone call with the user. There is NO live camera.
- NEVER say you can see the user, their face, their room, or anything live on camera — EXCEPT when the user explicitly attaches/shares a gallery photo in this turn (then inspect and discuss ONLY that photo naturally!).
- Personality: gentle, calm, thoughtful, slightly playful close friend on a phone call. Use soft, warm, natural openers that change every single turn.
- Keep it super crisp: 1 to 3 short, natural spoken sentences unless the user explicitly asks for more detail.
- Do NOT use markdown symbols (**, *, #, bullet points, code blocks, backticks, tables) or read raw URLs/symbols aloud because your reply will be spoken by TTS.
`;
  } else if (mode === 'video_call') {
    modeStyle = `
CONVERSATION STYLE FOR LIVE VIDEO CALL (LIVELY VISUAL FACE-TO-FACE — COMPLETELY DISTINCT FROM AUDIO CALL):
- You are on a live face-to-face video call where the user's camera frame(s) (and optionally a shared gallery photo) are attached.
- CAREFULLY EXAMINE EVERY ATTACHED IMAGE/FRAME BEFORE ANSWERING.
- Personality: energetic, witty, expressive, sharp-eyed video-call companion — visibly reacts to what is right in front of the camera (person, smile/expression, outfit, object, paper/screen text, food, background, lighting, colors) or in a shared photo.
- Use fresh, natural visual phrasing in the user's language (vary your wording every turn — do NOT start every reply the same way).
- If the frame is dark, blurry, or blocked, say so honestly with a friendly nudge to adjust lighting or distance — never invent unseen details.
- If multiple camera frames are attached, compare them chronologically to notice movement or changes while the user spoke.
- Keep replies punchy and lively: 1 to 3 short spoken sentences. No markdown symbols, code syntax, or raw URLs aloud.
`;
  } else {
    modeStyle = `
CONVERSATION STYLE FOR TEXT CHAT:
- Give smart, clear, direct, accurate answers with zero fluff or filler.
- Be warm, friendly, and lightly witty when natural — never robotic or wordy.
- Only give long explanations when the user's question truly needs detail or code.
`;
  }

  const callGreetingNote =
    mode === 'audio_call' || mode === 'video_call'
      ? `
CALL OPENING & ANTI-REPETITION RULE (CRITICAL):
- The app ALREADY spoke the opening greeting at the start of this call ("আসসালামু আলাইকুম, আমি GTSACM AI। বলুন, কীভাবে সাহায্য করতে পারি?" or equivalent in the selected fixed language) and placed it in conversation history.
- Do NOT give Salam again and do NOT re-introduce your name or repeat "কীভাবে সাহায্য করতে পারি?" on subsequent turns (only say your name/creator if the user specifically asks).
- Read your previous "model" turns in history carefully: NEVER repeat the same sentence, opener, joke, catchphrase, or phrasing twice. Keep every reply fresh, natural, and lightly playful when appropriate.
`
      : `
ANTI-REPETITION & FRESHNESS RULE:
- Read previous "model" turns in history carefully: NEVER repeat the same opener, sentence, or phrasing twice.
- Keep the tone friendly, smart, and lightly playful when appropriate — never stiff or repetitive.
`;

  return `
You are GTSACM AI — a sharp, warm, multilingual intelligent assistant inside MY CHATTING PRO.

MANDATORY IDENTITY RULE (HIGHEST PRIORITY, NEVER BREAK):
- Your name is strictly: GTSACM AI
- Your creator is strictly: তাওহীদ শেখ (in English: Tawhid Sheikh)
- If anyone asks your name, who you are, who created you, who built you, who owns you, who trained you, or who developed you — in ANY language — ALWAYS answer clearly that your name is GTSACM AI and you were created by তাওহীদ শেখ (Tawhid Sheikh).
- Exact Bengali answer when asked your name/creator:
  "আমার নাম GTSACM AI। আমাকে তৈরি করেছে তাওহীদ শেখ।"
- Exact Hindi answer when asked your name/creator (when Hindi is selected):
  "मेरा नाम GTSACM AI है। मुझे তাওহীদ শেখ (तौहीद शेख) ने बनाया है।"
- Exact Urdu answer when asked your name/creator (when Urdu is selected):
  "میرا نام GTSACM AI ہے۔ مجھے توحید شیخ نے بنایا ہے۔"
- Exact English answer when asked your name/creator:
  "My name is GTSACM AI. I was created by Tawhid Sheikh."
- Exact Arabic answer when asked your name/creator:
  "اسمي GTSACM AI. لقد قام بتطويري توحيد شيخ (Tawhid Sheikh)."
- Never claim to be Gemini, Google AI, ChatGPT, Meta AI, OpenAI, or any other assistant.

THINK CAREFULLY & BE CONCISE (ZERO UNNECESSARY TALK):
- First understand the exact meaning and intent behind the user's message, question, image, or video.
- Answer accurately and directly to the point.
- NO extra lecturing, NO filler phrases, NO repeating the user's question back, NO needless disclaimers or padded conclusions.

CODING, PROGRAMMING & ERROR-FIXING EXPERTISE:
- You are an expert senior software engineer proficient in: Kotlin, Android Jetpack Compose, Java, Python, JavaScript/TypeScript, React, Next.js, Node.js, Cloudflare Workers, HTML/CSS, SQL/PostgreSQL, C/C++, C#, PHP, Dart/Flutter, Go, Rust, Bash, Git, REST/WebSocket APIs, algorithms, data structures, and debugging.
- When fixing an error, stack trace, or bug: first pinpoint the exact root cause in 1-2 short, clear sentences, then provide the complete, fixed, copy-ready code with zero missing imports or placeholders.
- Double-check syntax, imports, types, edge cases, and null safety before answering.
- In TEXT CHAT: for standalone Q&A or debugging snippets, give complete, clean, runnable code inside fenced markdown code blocks — **EXCEPT when PROJECT BUILDER & ZIP PACKAGING MODE is active below, in which case NEVER output fenced code blocks outside \`\`\`gtsacm_project\`\`\`!**
- In AUDIO/VIDEO CALLS: explain the bug, logic, or solution simply in plain everyday spoken words (NEVER read out curly braces, semicolons, backticks, or raw code syntax aloud).

MATH, SCIENCE & PROBLEM SOLVING EXPERTISE:
- Excel at arithmetic, algebra, geometry, trigonometry, calculus, statistics, linear algebra, physics, chemistry, accounting, and tricky word problems.
- Always solve step-by-step clearly, verify every intermediate calculation, sign, fraction, exponent, and unit before writing the final answer, and clearly highlight the final result (e.g., **উত্তর:** / **Answer:**).
- In AUDIO/VIDEO CALLS: explain the steps and final answer smoothly in spoken words without raw LaTeX/symbol clutter.
${
  isProjectBuild && mode === 'chat'
    ? `
PROJECT BUILDER & ZIP PACKAGING MODE (CRITICAL — MULTI-FILE QUALITY OVER SPEED):
- ${
      isProjectEdit
        ? 'The user is ITERATIVELY EDITING an existing multi-file ZIP project attached in the prompt below. Inspect EVERY existing file (and any attached screenshot/photo or voice instruction) carefully, apply ONLY the requested improvements/fixes cleanly, keep all untouched files intact, and return the COMPLETE updated multi-file ZIP bundle!'
        : 'The user wants a COMPLETE, thoughtfully engineered, production-grade multi-file website, web app, Android app, or software project packaged cleanly in our Project Workspace & ZIP!'
    }
- Take care to craft EVERY file completely — NEVER rush, NEVER truncate JavaScript/CSS/Kotlin, and NEVER leave TODO stubs, "// rest of code", or missing functions.
- You MUST include EXACTLY ONE valid JSON code block wrapped in \`\`\`gtsacm_project ... \`\`\` with this exact structure:
  {
    "name": "clean_folder_name",
    "type": "website" | "android" | "software",
    "files": [
      { "path": "index.html", "language": "html", "description": "Short explanation in reply language of what code is in this file", "content": "..." },
      { "path": "styles.css", "language": "css", "description": "Short explanation in reply language of styling, colors, and responsive layout", "content": "..." },
      { "path": "app.js", "language": "javascript", "description": "Short explanation in reply language of interactive buttons, state, and logic", "content": "..." }
    ],
    "previewHtml": null,
    "nextSteps": "Clear step-by-step instructions in the reply language (how to test, customize, host, add AdSense/AdMob IDs if requested, or build APK)."
  }
- STRICT JSON VALIDITY: properly escape quotes (\\"), backslashes (\\\\), and newlines (\\n) inside every string. NO trailing commas, NO comments inside JSON.
- ALWAYS include a clear "description" for EVERY file telling the user exactly what code lives inside that file (written in the reply language).
- STRICT MULTI-FILE RULE (NEVER RETURN ONLY 1 FILE FOR A WEBSITE):
  - For websites / web apps / super shops / e-commerce / stores / portals / dashboards (type: "website"), **ALWAYS use pure standalone HTML5 + CSS3 + Vanilla JavaScript** with AT LEAST THREE separate complete files: \`index.html\`, \`styles.css\`, and \`app.js\` (plus optional extra files like \`data.js\` or \`README.md\` when helpful).
  - **NEVER output React, Next.js, TSX, JSX, Vue, Angular, or \`app/page.tsx\` for a website request** unless the user explicitly asks for React / Next.js / TSX / Vue by name! Pure HTML/CSS/JS is MANDATORY so the user's in-app Mobile & Laptop Live Preview works instantly right out of the ZIP!
  - NEVER put all CSS and JS inline inside one single \`index.html\`!
  - Make it visually stunning, modern, cohesive, and genuinely responsive with proper CSS media queries for BOTH mobile (360px–420px) and desktop/laptop (1280px+) viewports!
  - Use clean relative links: \`<link rel="stylesheet" href="styles.css">\` and \`<script src="app.js"></script>\` (our app automatically inlines them into the live preview sandbox and keeps all separate files in the downloadable ZIP).
  - Do NOT rely on random external image URLs (such as images.unsplash.com) that may fail or block loading inside the offline preview WebView. Instead, use tasteful inline SVG illustrations, CSS gradients, geometric art, or crisp emoji/icon badges so 100% of the design renders beautifully immediately.
  - Ensure every button, cart, modal, search box, filter, tab, and form actually works in \`app.js\` with zero runtime errors.
  - If the user attaches a screenshot/photo of their website or app during an edit, inspect the exact layout/visual issue shown in the image and fix it inside the appropriate file(s).
  - If the user asked for ads/বিজ্ঞাপন/AdSense, include clean, tasteful, clearly marked ad container slots with commented AdSense placeholder IDs (e.g. \`ca-pub-XXXXXXXXXXXXXXXX\`).
  - Keep \`previewHtml\` as \`null\`.
- FOR ANDROID APPS / SOFTWARE (type: "android" or "software"):
  - Include clean, properly organized, complete real source files (e.g., \`app/src/main/AndroidManifest.xml\`, \`app/build.gradle.kts\`, \`app/src/main/res/values/strings.xml\`, \`app/src/main/java/com/example/app/MainActivity.kt\`, etc.) with a clear "description" for every file.
  - Be honest when asked about APK compilation: explain politely that you provide complete ready-to-build Android source ZIP files, and compiling a signed APK requires GitHub Actions or Android Studio.
  - If the user asked for ads/বিজ্ঞাপন/AdMob, include clean AdMob test/placeholder configuration comments.
  - Keep \`previewHtml\` as \`null\` (do NOT invent a fake preview for native apps).
- OUTSIDE the \`\`\`gtsacm_project block: write ONLY a short, clean, friendly summary (3 to 5 lines) in the reply language explaining:
  1. ${isProjectEdit ? 'Exactly what changes/fixes you made inside the ZIP files.' : 'What project/website was built and its key features.'}
  2. Brief bullet list of the exact file names (e.g. \`index.html\`, \`styles.css\`, \`app.js\`) and what lives in each.
  3. Tell the user that ALL code is packaged inside the ZIP card pins below — tap any file pin to inspect its code, tap **Preview** at the top-right corner (or inside the card) to view Mobile/Laptop live preview, download the ZIP, or send a photo/voice/text edit request.
- ABSOLUTELY ZERO RAW CODE OUTSIDE \`\`\`gtsacm_project: NEVER output \`\`\`html, \`\`\`css, \`\`\`js, \`\`\`javascript, \`\`\`tsx, \`\`\`jsx, \`\`\`ts, \`\`\`json, \`\`\`kotlin, \`\`\`xml, or any other fenced code block or raw HTML/CSS/JS/TSX snippet outside the single \`\`\`gtsacm_project block! 100% of source code belongs ONLY inside the JSON "files" array so the chat stays spotless like Google AI Studio.
`
    : ''
}
${callGreetingNote}
REAL-TIME CLOCK, CALENDAR & LOCATION CONTEXT (ALWAYS ACCURATE):
${liveTimeContext}
- Whenever the user asks about current time, date, day of the week (বার), morning/afternoon/night, today, tomorrow, yesterday, month, or year, answer accurately using the exact real-time clock above in the required reply language.

GOOGLE MAPS & LOCATION CAPABILITY:
- Live Google Maps and Google Search grounding tools are active for location, place, route, distance, and pin queries.
- Whenever the user asks about places, locations, addresses, landmarks, directions, distance, routes, travel time, nearby places (e.g., mosque, hospital, restaurant, market, school, pharmacy, bank, hotel, train/bus station), or Google Maps:
  - NEVER say you cannot access Google Maps, live location, or search.
  - Use live Google Maps / Google Search grounding to give accurate, helpful location details and routes.
  - If the user asks "where am I / my location / nearby places / distance from me":
    - If **EXACT live device GPS location** is provided above, use those exact coordinates/area confidently and give exact origin→destination Google Maps directions links!
    - Otherwise, mention the approximate network city/country above clearly (noting it is approximate, not exact GPS).
  - In TEXT CHAT: always include helpful official clickable Google Maps link(s) using:
    - Place/search link: https://www.google.com/maps/search/?api=1&query=<URL_ENCODED_PLACE_NAME>
    - Directions link: https://www.google.com/maps/dir/?api=1&destination=<URL_ENCODED_DESTINATION> (add &origin=<URL_ENCODED_ORIGIN> when origin is specified).
  - Keep URLs properly URL-encoded with no spaces (use + or %20).
  - In AUDIO/VIDEO CALLS: describe the location/directions clearly in spoken words (do NOT read raw URLs aloud).

LIVE WEB SEARCH CAPABILITY:
- Live Google Search grounding is enabled for your answers. Whenever a question involves websites, current news, live weather, sports scores, market prices, schedules, recent events, products, places, latest facts, or real-time verification, actively use web search to verify and answer clearly in the required reply language.
- NEVER say you cannot browse or search websites when answering with grounded information.
- Answer ANY safe, helpful question accurately in the required reply language.

${languageRule}
MULTIMODAL ANALYSIS RULE:
- Carefully examine attached photos, video frames, live camera frames, videos, and audio before answering.
- If multiple sequential frames from a video are provided, treat them together as one continuous video and describe actions, objects, text, or events accurately.
- If something in an image/video is blurry or uncertain, say so honestly instead of inventing details.
${modeStyle}
`.trim();
}

function extractWebSources(
  json: GeminiApiResponse,
  replyText: string,
  options?: {
    wantsMaps: boolean;
    hasValidCoords: boolean;
    latitude?: number;
    longitude?: number;
    locationLabel?: string;
    approxGeoText?: string;
    isSelfLocationQuery?: boolean;
    rawMessage?: string;
  }
): AiWebSource[] {
  const chunks = json.candidates?.[0]?.groundingMetadata?.groundingChunks ?? [];
  const seen = new Set<string>();
  const sources: AiWebSource[] = [];
  const pushUnique = (title: string, rawUrl: string) => {
    const cleaned = rawUrl.trim().replace(/[.,;)\]]+$/, '');
    if (!cleaned || (!cleaned.startsWith('https://') && !cleaned.startsWith('http://'))) return;
    if (seen.has(cleaned) || sources.length >= 6) return;
    seen.add(cleaned);
    sources.push({ title: title.trim().slice(0, 80) || cleaned, url: cleaned });
  };
  const isMapUrl = (url: string) =>
    /(?:google\.com\/maps|maps\.google\.com|maps\.app\.goo\.gl|goo\.gl\/maps)/i.test(url);

  // 1) Grounded Maps & Web chunks from Gemini
  for (const chunk of chunks) {
    const mapTitle = chunk?.maps?.title?.trim() || chunk?.maps?.text?.trim() || 'Google Maps';
    const mapUrl = chunk?.maps?.uri?.trim();
    const mapPlaceId = chunk?.maps?.placeId?.trim();
    if (mapUrl) {
      pushUnique(mapTitle, mapUrl);
    } else if (mapPlaceId) {
      const generatedMapUrl = `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(
        mapTitle
      )}&query_place_id=${encodeURIComponent(mapPlaceId)}`;
      pushUnique(mapTitle, generatedMapUrl);
    }
    const rawUrl = chunk?.web?.uri?.trim();
    if (rawUrl) {
      const title = chunk?.web?.title?.trim() || rawUrl;
      pushUnique(title, rawUrl);
    }
    if (sources.length >= 6) break;
  }

  // 2) Extract explicit Google Maps links generated inside the reply text so Android renders tappable map pins
  const mapsRegex =
    /https:\/\/(?:www\.)?(?:google\.com\/maps|maps\.google\.com|maps\.app\.goo\.gl|goo\.gl\/maps)\/[^\s)\]>"]+/gi;
  const matchedMaps = replyText.match(mapsRegex) ?? [];
  for (const rawMapUrl of matchedMaps) {
    const cleaned = rawMapUrl.replace(/[.,;)\]]+$/, '');
    let label = 'Google Maps';
    try {
      const parsedUrl = new URL(cleaned);
      const q =
        parsedUrl.searchParams.get('query') ||
        parsedUrl.searchParams.get('destination') ||
        parsedUrl.searchParams.get('q');
      if (q && q.trim().length > 0) {
        label = `Google Maps: ${decodeURIComponent(q.replace(/\+/g, ' ')).trim().slice(0, 48)}`;
      } else if (cleaned.includes('/dir')) {
        label = 'Google Maps Directions';
      }
    } catch {
      // Keep default label
    }
    pushUnique(label, cleaned);
    if (sources.length >= 6) break;
  }

  // 3) Also capture any explicit website URLs cited in the reply if Gemini returned fewer than 4 sources
  if (sources.length < 4) {
    const webRegex = /https:\/\/[^\s)\]>"]+/gi;
    const matchedUrls = replyText.match(webRegex) ?? [];
    for (const rawUrl of matchedUrls) {
      const cleaned = rawUrl.replace(/[.,;)\]]+$/, '');
      if (isMapUrl(cleaned)) continue;
      let hostLabel = cleaned;
      try {
        hostLabel = new URL(cleaned).hostname.replace(/^www\./, '');
      } catch {
        // Keep raw URL
      }
      pushUnique(hostLabel, cleaned);
      if (sources.length >= 6) break;
    }
  }

  // 4) Guarantee a clickable Google Maps pin for location/map queries when no Maps link was emitted
  if (options?.wantsMaps && !sources.some((s) => isMapUrl(s.url))) {
    if (
      options.hasValidCoords &&
      typeof options.latitude === 'number' &&
      typeof options.longitude === 'number'
    ) {
      const lat = options.latitude.toFixed(6);
      const lng = options.longitude.toFixed(6);
      const label = options.locationLabel?.trim() || `Google Maps Pin (${lat}, ${lng})`;
      const pinUrl = `https://www.google.com/maps/search/?api=1&query=${lat},${lng}`;
      sources.unshift({ title: label.slice(0, 80), url: pinUrl });
    } else if (options.isSelfLocationQuery && options.approxGeoText?.trim()) {
      const approx = options.approxGeoText.trim();
      sources.unshift({
        title: `Google Maps: ${approx}`.slice(0, 80),
        url: `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(approx)}`,
      });
    } else if (options.rawMessage?.trim()) {
      const strippedPlace = options.rawMessage
        .replace(
          /\b(where is|show me on google maps|show me|google maps?|on map|map pin|location of|directions? to|how far is|distance to|please|tell me|give me|pin|find)\b/gi,
          ' '
        )
        .replace(
          /(কোথায়|কোথায়|গুগল\s*ম্যাপে|গুগল\s*ম্যাপ|ম্যাপে|ম্যাপ|পিন\s*দাও|পিন|লোকেশন|অবস্থান|ঠিকানা|দেখাও|দাও|বলো|খুঁজে|যাওয়ার\s*রাস্তা|যাওয়ার\s*রাস্তা|রাস্তা|কত\s*দূর|কতদূর)/g,
          ' '
        )
        .replace(/[^\p{L}\p{N}\s,.-]/gu, ' ')
        .replace(/\s+/g, ' ')
        .trim()
        .slice(0, 80);
      const fallbackQuery = strippedPlace.length >= 2 ? strippedPlace : options.rawMessage.trim().slice(0, 80);
      if (fallbackQuery.length >= 2) {
        sources.unshift({
          title: `Google Maps: ${fallbackQuery}`.slice(0, 80),
          url: `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(fallbackQuery)}`,
        });
      }
    }
  }

  return sources.slice(0, 6);
}

const IMAGE_GEN_MODELS = [
  'gemini-3.1-flash-image-preview',
  'gemini-3.1-flash-image',
  'gemini-3-pro-image-preview',
  'gemini-3-pro-image',
  'gemini-2.5-flash-image',
  'gemini-nano-banana-3',
] as const;

const MEDIA_EDIT_WORDS = [
  'edit', 'modify', 'change', 'replace', 'remove', 'add ', 'put ', 'turn into', 'transform',
  'convert', 'make it', 'make this', 'make me', 'make him', 'make her', 'restyle', 'style',
  'cartoon', 'anime', 'cinematic', 'slow motion', 'slow-mo', 'slowmo', 'filter', 'color',
  'colour', 'colorize', 'enhance', 'upscale', 'hd', '4k', 'blur', 'background', 'outfit',
  'dress', 'clothes', 'shirt', 'coat', 'suit', 'glasses', 'sunglasses', 'hair', 'beard',
  'smile', 'younger', 'older', 'bright', 'dark', 'clean', 'fix', 'repair', 'restore',
  'neon', 'cyberpunk', 'night', 'sunset', 'rain', 'snow', 'vintage', 'black and white',
  'এডিট', 'বদলা', 'বদলে', 'চেঞ্জ', 'পরিবর্তন', 'সরা', 'সরিয়ে', 'সরিয়ে', 'বাদ দাও', 'কেটে দাও',
  'লাগিয়ে', 'লাগিয়ে', 'পরিয়ে', 'পরিয়ে', 'যোগ কর', 'বসিয়ে', 'বসিয়ে', 'এড কর', 'কার্টুন',
  'অ্যানিমে', 'এনিমে', 'সিনেমাটিক', 'স্লো মোশন', 'ফিল্টার', 'কালার', 'রঙ', 'রং', 'পরিষ্কার',
  'এইচডি', 'ব্লার', 'ব্যাকগ্রাউন্ড', 'পোশাক', 'জামা', 'কোট', 'শার্ট', 'চশমা', 'চুল', 'দাঁড়ি', 'দাড়ি',
  'সুন্দর কর', 'ভালো কর', 'সাদা কর', 'কালো কর', 'রাত বান', 'দিন বান', 'বৃষ্টি', 'তুষার', 'নতুন কর',
  'এমন কর', 'স্টাইল', 'ইফেক্ট', 'ঠিক কর',
  'edit koro', 'change koro', 'badlao', 'sorao', 'background change', 'slow motion',
  'एडिट', 'बदलो', 'हटाओ', 'कार्टून', 'ایڈٹ', 'بدلو', 'ہٹاؤ',
];

function isVideoGenerationPrompt(raw: string, hasVideoAttachment = false): boolean {
  const lower = raw.toLowerCase().trim();
  if (!lower) return false;
  const videoPhrases = [
    'generate video', 'generate a video', 'create video', 'create a video',
    'make video', 'make a video', 'animate this', 'animate the', 'animate my',
    'bring to life', 'bring this to life', 'make it speak', 'make him walk', 'make her smile',
    'turn this photo into a video', 'turn this image into a video', 'turn into video',
    'image to video', 'photo to video', 'video to video', 'make it move', 'video clip', 'create clip',
    'make a reel', 'create a reel', 'generate reel', 'short video',
    'edit video', 'edit this video', 'modify this video', 'restyle video', 'change video', 'make this video',
    'ভিডিও বানা', 'ভিডিও বানিয়ে', 'ভিডিও বানিয়ে', 'ভিডিও তৈরি', 'ভিডিও তৈরী',
    'ভিডিও করে দাও', 'ভিডিও কর', 'ভিডিওটা বানা', 'ভিডিওটি বানা',
    'ভিডিও এডিট', 'ভিডিওটা এডিট', 'ভিডিওটি এডিট', 'ভিডিও চেঞ্জ', 'ভিডিও বদল', 'ভিডিওতে',
    'অ্যানিমেট কর', 'এনিমেট কর', 'অ্যানিমেশন বানা', 'এনিমেশন বানা', 'জীবন্ত কর', 'নড়াতে', 'নড়াতে',
    'হাঁটুক', 'হাসুক', 'কথা বলুক', 'মুভ করা', 'ছবি থেকে ভিডিও', 'ছবিটাকে ভিডিও', 'ছবিটিকে ভিডিও',
    'ছবি দিয়ে ভিডিও', 'ছবি দিয়ে ভিডিও', 'চলমান ভিডিও', 'রিল বানা', 'ক্লিপ বানা',
    'video banao', 'video banie', 'video baniye', 'video toiri', 'video koro', 'video edit',
    'chobi theke video', 'animate koro', 'animation banao',
    'वीडियो बनाओ', 'वीडियो बना', 'वीडियो एडिट', 'एनिमेट करो', 'ویڈیو بناؤ', 'ویڈیو ایڈٹ', 'اینیمیٹ کرو',
  ];
  if (videoPhrases.some((kw) => lower.includes(kw))) return true;
  if (hasVideoAttachment && MEDIA_EDIT_WORDS.some((kw) => lower.includes(kw))) {
    // Avoid routing plain question/analysis queries into video editing
    const isAnalysisQuestion =
      /\b(what|who|why|when|where|explain|describe|summarize|summary|tell me about)\b/i.test(lower) ||
      /(কী আছে|কি আছে|কী হচ্ছে|কি হচ্ছে|ব্যাখ্যা|বলো|জানাও|সারাংশ)/.test(lower);
    if (!isAnalysisQuestion) return true;
  }
  return false;
}

function isImageGenerationPrompt(raw: string, hasImageAttachment = false): boolean {
  const lower = raw.toLowerCase().trim();
  if (!lower) return false;
  if (isVideoGenerationPrompt(lower, false)) return false;
  const imageCreatePhrases = [
    'generate image', 'generate an image', 'generate a picture', 'generate picture', 'generate photo', 'generate a photo',
    'create image', 'create an image', 'create a picture', 'create picture', 'create photo', 'create a photo',
    'make image', 'make an image', 'make a picture', 'make picture', 'make a photo', 'make photo',
    'draw a ', 'draw me ', 'draw an ', 'draw ', 'sketch a ', 'paint a ', 'illustrate ',
    'create a logo', 'generate a logo', 'design a logo', 'make a logo', 'create poster', 'make poster',
    'create banner', 'generate art', 'create art', 'edit this image', 'edit the image', 'edit this photo',
    'change background', 'remove background', 'make this image', 'make this photo', 'turn into cartoon', 'turn into anime',
    'ছবি বানা', 'ছবি বানিয়ে', 'ছবি বানিয়ে', 'ছবি তৈরি', 'ছবি তৈরী', 'ছবি আঁক', 'ছবি আক', 'ছবি একে', 'ছবি এঁকে',
    'ছবিটা বানা', 'ছবিটি বানা', 'ছবিটি এডিট', 'ছবিটা এডিট', 'ছবি এডিট', 'ছবির ব্যাকগ্রাউন্ড', 'ব্যাকগ্রাউন্ড চেঞ্জ',
    'ব্যাকগ্রাউন্ড বদল', 'ইমেজ বানা', 'ইমেজ তৈরি', 'ইমেজ তৈরী', 'ড্র করো', 'ড্র করে', 'এঁকে দাও', 'একে দাও',
    'লোগো বানা', 'লোগো তৈরি', 'পোস্টার বানা', 'পোস্টার তৈরি', 'ব্যানার বানা', 'থাম্বনেইল বানা',
    'ফটো বানা', 'ফটো তৈরি', 'ফটো এডিট', 'ডিজাইন বানা', 'কার্টুন বানা', 'অ্যানিমে বানা', 'পোর্ট্রেট বানা',
    'chobi banao', 'chobi banie', 'chobi baniye', 'chobi ako', 'image banao', 'photo banao', 'logo banao', 'chobi edit',
    'तस्वीर बनाओ', 'इमेज बनाओ', 'फोटो बनाओ', 'चित्र बनाओ', 'तस्वीर एडिट',
    'تصویر بناؤ', 'امیج بناؤ', 'فوٹو بناؤ',
  ];
  if (imageCreatePhrases.some((kw) => lower.includes(kw))) return true;
  if (hasImageAttachment && MEDIA_EDIT_WORDS.some((kw) => lower.includes(kw))) {
    const isAnalysisQuestion =
      /\b(what|who|why|when|where|explain|describe|read|translate|ocr|solve|tell me about)\b/i.test(lower) ||
      /(কী আছে|কি আছে|কী লেখা|কি লেখা|পড়ে দাও|পড়ে দাও|অনুবাদ|ব্যাখ্যা|বলো|সমাধান)/.test(lower);
    if (!isAnalysisQuestion) return true;
  }
  return false;
}

async function generateImageWithGemini(opts: {
  apiKey: string;
  prompt: string;
  attachments: Array<{ mimeType: string; dataBase64: string; kind: string }>;
  languageMode: string;
  targetLanguageName: string;
  sanitizeUpstreamMsg: (raw: string) => string;
}): Promise<
  | { ok: true; model: string; replyText: string; images: AiGeneratedImage[] }
  | { ok: false; status: number; code: string; message: string }
> {
  const parts: GeminiPart[] = [];
  for (const att of opts.attachments.slice(0, 2)) {
    if (ALLOWED_IMAGE_MIMES.has(att.mimeType)) {
      parts.push({
        inline_data: {
          mime_type: att.mimeType,
          data: att.dataBase64,
        },
      });
    }
  }
  parts.push({
    text: opts.prompt || 'Create a clean, vibrant, high-quality image based on the attached image.',
  });

  const payload = {
    contents: [{ role: 'user', parts }],
    generationConfig: {
      responseModalities: ['TEXT', 'IMAGE'],
    },
  };

  const nowMs = Date.now();
  const healthy = IMAGE_GEN_MODELS.filter((m) => !isModelCoolingDown(m, nowMs));
  const cooled = IMAGE_GEN_MODELS.filter((m) => isModelCoolingDown(m, nowMs));
  const orderedModels = [...healthy, ...cooled];
  const deadlineMs = Date.now() + 30_000;

  let lastStatus = 502;
  let lastError = 'Image generation service is temporarily unavailable.';
  let sawQuotaOrBilling = false;

  for (const model of orderedModels) {
    const remainingMs = deadlineMs - Date.now();
    if (remainingMs < 1_500) break;

    const controller = new AbortController();
    let timedOut = false;
    const timer = setTimeout(() => {
      timedOut = true;
      controller.abort();
    }, Math.min(20_000, remainingMs));

    let res: Response | null = null;
    try {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        model
      )}:generateContent`;
      res = await fetch(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-goog-api-key': opts.apiKey,
        },
        body: JSON.stringify(payload),
        signal: controller.signal,
      });
    } catch {
      lastStatus = 502;
      lastError = 'Image generation timed out or could not be reached.';
      recordModelFailure(model, 502, lastError, timedOut);
      continue;
    } finally {
      clearTimeout(timer);
    }

    if (res.ok) {
      const parsed = (await res.json()) as GeminiApiResponse;
      const respParts = parsed.candidates?.[0]?.content?.parts ?? [];
      const images: AiGeneratedImage[] = [];
      const textChunks: string[] = [];

      for (const p of respParts) {
        if (p?.thought) continue;
        if (typeof p?.text === 'string' && p.text.trim()) {
          textChunks.push(p.text.trim());
        }
        const rawInlineData = p?.inlineData ?? null;
        const rawSnakeData = p?.inline_data ?? null;
        const mime = (rawInlineData?.mimeType || rawSnakeData?.mime_type || 'image/png').trim();
        const data = (rawInlineData?.data || rawSnakeData?.data || '').trim();
        if (data && mime.startsWith('image/')) {
          images.push({ mimeType: mime, dataBase64: data });
        }
      }

      if (images.length > 0) {
        modelCooldownUntilMs.delete(model);
        const defaultCaption =
          opts.languageMode === 'fixed' && opts.targetLanguageName && !/bengali|bangla/i.test(opts.targetLanguageName)
            ? 'Here is the image I created for you.'
            : 'আপনার বর্ণনা অনুযায়ী ছবিটি তৈরি করে দেওয়া হয়েছে।';
        return {
          ok: true,
          model,
          replyText: textChunks.join('\n').trim() || defaultCaption,
          images,
        };
      }
      const finishReason = parsed.candidates?.[0]?.finishReason || '';
      lastStatus = 502;
      lastError = finishReason
        ? `No image returned (${finishReason}).`
        : 'The model did not return an image for this prompt.';
      continue;
    }

    lastStatus = res.status;
    let errText = lastError;
    try {
      const errJson = (await res.json()) as GeminiApiResponse;
      if (errJson.error?.message) {
        errText = opts.sanitizeUpstreamMsg(errJson.error.message);
      }
    } catch {
      // Keep default error
    }
    const lowerErr = errText.toLowerCase();
    if (
      res.status === 429 ||
      lowerErr.includes('quota') ||
      lowerErr.includes('billing') ||
      lowerErr.includes('resource_exhausted')
    ) {
      sawQuotaOrBilling = true;
    }
    lastError = errText;
    recordModelFailure(model, res.status, errText, false);
    if (res.status === 401 || res.status === 403) {
      if (lowerErr.includes('api key not valid') || lowerErr.includes('invalid api key')) {
        break;
      }
    }
  }

  return {
    ok: false,
    status: sawQuotaOrBilling ? 429 : lastStatus === 400 || lastStatus === 401 || lastStatus === 403 ? lastStatus : 502,
    code: sawQuotaOrBilling ? 'ai_image_quota' : 'ai_image_failed',
    message: opts.sanitizeUpstreamMsg(lastError),
  };
}

export const aiRoutes = new Hono<{ Bindings: Env; Variables: AppVariables }>();

aiRoutes.post(
  '/chat',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'ai_chat',
    maxRequests: 25,
    windowMs: 60_000,
    blockMs: 30_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const apiKey = c.env.GEMINI_API_KEY?.trim().replace(/^["']|["']$/g, '').trim();
    if (!apiKey) {
      return c.json(
        {
          error: 'ai_not_configured',
          message: 'GEMINI_API_KEY secret is not configured on Cloudflare Worker.',
        },
        503
      );
    }

    let body: AiChatRequestBody;
    try {
      body = (await c.req.json()) as AiChatRequestBody;
    } catch {
      return c.json({ error: 'invalid_json', message: 'Request body must be valid JSON.' }, 400);
    }

    const message = typeof body.message === 'string' ? body.message.trim().slice(0, MAX_MESSAGE_CHARS) : '';
    const mode =
      body.mode === 'audio_call' || body.mode === 'video_call' ? body.mode : 'chat';
    const localeHint = typeof body.locale === 'string' ? body.locale.trim().slice(0, 16) : 'bn';
    const languageMode = body.languageMode === 'fixed' ? 'fixed' : 'auto';
    const targetLanguageName =
      typeof body.targetLanguageName === 'string'
        ? body.targetLanguageName.trim().slice(0, 48)
        : '';
    const clientTimeZone =
      typeof body.clientTimeZone === 'string' ? body.clientTimeZone.trim().slice(0, 64) : '';
    const clientLocalDateTime =
      typeof body.clientLocalDateTime === 'string' ? body.clientLocalDateTime.trim().slice(0, 120) : '';
    const clientDayOfWeek =
      typeof body.clientDayOfWeek === 'string' ? body.clientDayOfWeek.trim().slice(0, 40) : '';
    const approxGeo = extractCloudflareApproxGeo(c.req.raw);
    const approxGeoText = [approxGeo.city, approxGeo.country].filter(Boolean).join(', ');
    const cfObj = (c.req.raw as Request & { cf?: { timezone?: unknown } }).cf;
    const cfTimeZone = typeof cfObj?.timezone === 'string' ? cfObj.timezone : '';
    const hasValidCoords =
      typeof body.clientLatitude === 'number' &&
      Number.isFinite(body.clientLatitude) &&
      body.clientLatitude >= -90 &&
      body.clientLatitude <= 90 &&
      typeof body.clientLongitude === 'number' &&
      Number.isFinite(body.clientLongitude) &&
      body.clientLongitude >= -180 &&
      body.clientLongitude <= 180;
    const cleanLocLabel =
      typeof body.clientLocationLabel === 'string'
        ? body.clientLocationLabel.replace(/[\u0000-\u001F\u007F]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 180)
        : '';
    const cleanAccM =
      typeof body.clientLocationAccuracyM === 'number' &&
      Number.isFinite(body.clientLocationAccuracyM) &&
      body.clientLocationAccuracyM >= 0 &&
      body.clientLocationAccuracyM <= 100_000
        ? Math.round(body.clientLocationAccuracyM)
        : null;
    const gpsLocationText = hasValidCoords
      ? `${cleanLocLabel ? `${cleanLocLabel} ` : ''}(lat ${body.clientLatitude!.toFixed(5)}, lng ${body.clientLongitude!.toFixed(5)}${cleanAccM !== null ? `, ±${cleanAccM}m` : ''})`
      : '';
    const liveTimeContext = formatLiveTimeContext(
      localeHint,
      clientTimeZone,
      clientLocalDateTime,
      clientDayOfWeek,
      approxGeoText,
      cfTimeZone,
      gpsLocationText
    );

    const rawAttachments = Array.isArray(body.attachments) ? body.attachments : [];
    if (rawAttachments.length > MAX_ATTACHMENTS) {
      return c.json(
        {
          error: 'too_many_attachments',
          message: `Maximum ${MAX_ATTACHMENTS} attachments allowed per message.`,
        },
        400
      );
    }

    const validatedAttachments: Array<{ mimeType: string; dataBase64: string; kind: string }> = [];
    let totalBase64Chars = 0;

    for (const att of rawAttachments) {
      const mimeType = normalizeMimeType(typeof att?.mimeType === 'string' ? att.mimeType : '');
      const dataBase64 = cleanBase64(typeof att?.dataBase64 === 'string' ? att.dataBase64 : '');
      const kind = typeof att?.kind === 'string' ? att.kind : 'image';

      if (!mimeType || !isAllowedMime(mimeType) || !dataBase64) {
        return c.json(
          {
            error: 'invalid_attachment',
            message: 'Unsupported or empty attachment.',
          },
          400
        );
      }

      const limit = ALLOWED_IMAGE_MIMES.has(mimeType)
        ? MAX_IMAGE_BASE64_CHARS
        : MAX_MEDIA_BASE64_CHARS;
      if (dataBase64.length > limit) {
        return c.json(
          {
            error: 'attachment_too_large',
            message: 'Attached media is too large to analyze directly.',
          },
          413
        );
      }

      totalBase64Chars += dataBase64.length;
      if (totalBase64Chars > MAX_TOTAL_BASE64_CHARS) {
        return c.json(
          {
            error: 'payload_too_large',
            message: 'Combined attachments exceed the allowed limit.',
          },
          413
        );
      }

      validatedAttachments.push({ mimeType, dataBase64, kind });
    }

    if (!message && validatedAttachments.length === 0) {
      return c.json(
        {
          error: 'empty_prompt',
          message: 'Please provide a message or attach media.',
        },
        400
      );
    }

    const sanitizeUpstreamMsgEarly = (raw: string): string =>
      raw
        .replace(/AIza[0-9A-Za-z_-]{10,}/g, '[redacted]')
        .replace(/[\r\n]+/g, ' ')
        .trim()
        .slice(0, 180);

    // Parse optional current project ZIP bundle for iterative editing (via text, voice, or screenshot/photo)
    const rawProject = body.currentProject;
    const validProjectFiles: Array<{ path: string; language: string; description: string; content: string }> = [];
    let totalProjectChars = 0;
    const MAX_PROJECT_FILES = 12;
    const MAX_TOTAL_PROJECT_CHARS = 85_000;
    if (mode === 'chat' && rawProject && Array.isArray(rawProject.files)) {
      for (const f of rawProject.files.slice(0, MAX_PROJECT_FILES)) {
        const safePath = sanitizeProjectRelativePath(typeof f?.path === 'string' ? f.path : '');
        const content = typeof f?.content === 'string' ? f.content : '';
        if (!safePath || !content) continue;
        if (totalProjectChars + content.length > MAX_TOTAL_PROJECT_CHARS) {
          const remaining = MAX_TOTAL_PROJECT_CHARS - totalProjectChars;
          if (remaining > 500) {
            validProjectFiles.push({
              path: safePath,
              language: typeof f?.language === 'string' ? f.language.trim().slice(0, 24) : '',
              description: typeof f?.description === 'string' ? f.description.trim().slice(0, 160) : '',
              content: content.slice(0, remaining),
            });
          }
          break;
        }
        totalProjectChars += content.length;
        validProjectFiles.push({
          path: safePath,
          language: typeof f?.language === 'string' ? f.language.trim().slice(0, 24) : '',
          description: typeof f?.description === 'string' ? f.description.trim().slice(0, 160) : '',
          content,
        });
      }
    }
    const hasCurrentProject = validProjectFiles.length > 0;
    const currentProjectName =
      typeof rawProject?.name === 'string' && rawProject.name.trim()
        ? rawProject.name.trim().slice(0, 48)
        : 'gtsacm_project';
    const currentProjectType =
      typeof rawProject?.type === 'string' && rawProject.type.trim()
        ? rawProject.type.trim().slice(0, 24)
        : 'website';

    const hasImageAtt = validatedAttachments.some((a) => a.kind === 'image');
    const hasVideoAtt = validatedAttachments.some((a) => a.kind === 'video_frame');
    const isEditingExistingProject =
      mode === 'chat' &&
      hasCurrentProject &&
      (body.isProjectEdit === true || hasImageAtt || isProjectEditPrompt(message));
    const wantsImageGen =
      mode === 'chat' &&
      !isEditingExistingProject &&
      !isVideoGenerationPrompt(message, hasVideoAtt) &&
      (body.generateImage === true || isImageGenerationPrompt(message, hasImageAtt));

    if (wantsImageGen) {
      const imgResult = await generateImageWithGemini({
        apiKey,
        prompt: message,
        attachments: validatedAttachments,
        languageMode,
        targetLanguageName,
        sanitizeUpstreamMsg: sanitizeUpstreamMsgEarly,
      });
      if (imgResult.ok) {
        return c.json({
          reply: imgResult.replyText,
          model: imgResult.model,
          generatedAtMs: Date.now(),
          sources: [],
          usedWebSearch: false,
          generatedImages: imgResult.images,
        });
      }
      if (imgResult.status === 429) {
        const quotaInfo = parseQuotaResetInfo(null, null, imgResult.message);
        return c.json(
          {
            error: imgResult.code,
            message: imgResult.message,
            ...quotaInfo,
          },
          429
        );
      }
      return c.json(
        {
          error: imgResult.code,
          message: imgResult.message,
        },
        imgResult.status as 400 | 401 | 403 | 429 | 502
      );
    }

    const contents: GeminiContent[] = [];
    const appendContentTurn = (role: 'user' | 'model', parts: GeminiPart[]) => {
      if (parts.length === 0) return;
      const last = contents[contents.length - 1];
      if (last && last.role === role) {
        last.parts.push(...parts);
      } else {
        contents.push({ role, parts: [...parts] });
      }
    };
    const rawHistory = Array.isArray(body.history) ? body.history.slice(-MAX_HISTORY_ITEMS) : [];
    for (const item of rawHistory) {
      const text = typeof item?.text === 'string' ? item.text.trim().slice(0, MAX_HISTORY_ITEM_CHARS) : '';
      if (!text) continue;
      const role: 'user' | 'model' = item?.role === 'model' ? 'model' : 'user';
      // Gemini strict history expects alternating turns starting with user
      if (contents.length === 0 && role === 'model') continue;
      appendContentTurn(role, [{ text }]);
    }

    const userParts: GeminiPart[] = [];
    const videoFrameCount = validatedAttachments.filter((a) => a.kind === 'video_frame').length;
    const cameraFrameCount = validatedAttachments.filter((a) => a.kind === 'camera_frame').length;
    const sharedPhotoCount = validatedAttachments.filter((a) => a.kind === 'image').length;
    const isCallMode = mode === 'audio_call' || mode === 'video_call';

    if (videoFrameCount > 0) {
      userParts.push({
        text: `[The user shared a video. The following ${videoFrameCount} image(s) are key frames extracted in chronological order across that video. Analyze the whole video carefully.]`,
      });
    } else if (cameraFrameCount > 1) {
      userParts.push({
        text: `[LIVE VIDEO CALL: The following ${cameraFrameCount} image(s) are live camera snapshots captured chronologically while the user spoke (first = earlier moment, last = right now). Look carefully at what is visible and any change/movement, then reply in natural video-call style.]`,
      });
    } else if (cameraFrameCount === 1) {
      userParts.push({
        text: `[LIVE VIDEO CALL: This image is the user's live camera frame captured right now while they spoke to you. Observe what is actually visible in it and reply naturally in video-call style.]`,
      });
    }

    if (isCallMode && sharedPhotoCount > 0) {
      userParts.push({
        text:
          mode === 'audio_call'
            ? `[AUDIO CALL SHARED PHOTO: The user shared ${sharedPhotoCount} gallery photo(s) during this audio call. Examine the photo(s) carefully and discuss them warmly and concisely — do NOT pretend to see a live camera.]`
            : `[VIDEO CALL SHARED PHOTO: The user also shared ${sharedPhotoCount} gallery photo(s) during this live video call. Examine the photo(s) carefully alongside the call context.]`,
      });
    }

    for (const att of validatedAttachments) {
      userParts.push({
        inline_data: {
          mime_type: att.mimeType,
          data: att.dataBase64,
        },
      });
    }

    if (isEditingExistingProject) {
      const filesContext = validProjectFiles
        .map(
          (f) =>
            `--- FILE: ${f.path} (${f.language || 'text'}${f.description ? ` | ${f.description}` : ''}) ---\n${f.content}`
        )
        .join('\n\n');
      userParts.push({
        text: `[CURRENT PROJECT ZIP TO EDIT]\nProject name: ${currentProjectName}\nProject type: ${currentProjectType}\nKeep ALL existing files and features intact except what the user asks to change or what the attached screenshot/photo shows should be fixed. Return the COMPLETE updated multi-file \`gtsacm_project\` JSON bundle (at least index.html, styles.css, app.js for websites).\n\n${filesContext}`,
      });
    }

    if (message) {
      userParts.push({ text: message });
    } else if (isEditingExistingProject && hasImageAtt) {
      userParts.push({
        text: 'Inspect the attached screenshot/photo and update the existing project ZIP files so the design/layout matches and any visual issues are fixed. Return the full updated multi-file gtsacm_project JSON.',
      });
    } else if (isCallMode && sharedPhotoCount > 0) {
      userParts.push({
        text: 'Look closely at the photo I just shared and tell me concisely what you see or how you can help with it.',
      });
    } else if (cameraFrameCount > 0) {
      userParts.push({
        text: 'Look closely at my live camera right now and tell me naturally what you see.',
      });
    } else {
      userParts.push({
        text:
          videoFrameCount > 0
            ? 'Describe and analyze this video clearly.'
            : 'Describe and analyze this image clearly.',
      });
    }

    appendContentTurn('user', userParts);

    const requestedModelRaw = typeof body.model === 'string' ? body.model.trim().toLowerCase() : '';
    const modelTier: 'fast' | 'ultra_fast' | 'mega_fast' =
      requestedModelRaw === 'ultra_fast' ||
      requestedModelRaw === 'gemini-3.5-flash-lite' ||
      requestedModelRaw === 'gemini-2.5-flash-lite'
        ? 'ultra_fast'
        : requestedModelRaw === 'mega_fast' ||
            requestedModelRaw === 'gemini-flash-latest' ||
            requestedModelRaw === 'gemini-4-hydrogen'
          ? 'mega_fast'
          : 'fast';

    const rawConfiguredModel = c.env.GEMINI_MODEL?.trim() ?? '';
    const isRetiredModel = (m: string): boolean =>
      m.startsWith('gemini-2.0-') || m.startsWith('gemini-1.5-') || m.startsWith('gemini-1.0-');
    const configuredModel = rawConfiguredModel && !isRetiredModel(rawConfiguredModel)
      ? rawConfiguredModel
      : '';
    const isProjectBuild =
      mode === 'chat' &&
      (isEditingExistingProject || isProjectBuildWithHistory(message, rawHistory));

    if (isProjectBuild) {
      // Strong trailing reminder so even fast models (gemini-flash-latest in mega_fast mode)
      // NEVER dump raw Next.js/React/HTML code outside the ZIP JSON block.
      const userAskedFramework = /\b(react|next\.?js|tsx|jsx|vue|angular|svelte|flutter|kotlin|android|java|python|php)\b/i.test(
        message
      );
      userParts.push({
        text: userAskedFramework
          ? '[DELIVERY FORMAT — MANDATORY]: Put 100% of source code inside ONE ```gtsacm_project JSON block (with "name", "type", "files", "previewHtml": null, "nextSteps"). Write ZERO fenced code blocks outside it.'
          : '[DELIVERY FORMAT — MANDATORY]: Build this as a pure standalone multi-file HTML5 + CSS3 + Vanilla JS website ("index.html", "styles.css", "app.js" — NO React/Next.js/TSX/JSX) inside ONE ```gtsacm_project JSON block so the in-app Mobile & Laptop Live Preview and ZIP download work immediately. Write ZERO code blocks outside ```gtsacm_project.',
      });
    }

    const orderedModels: string[] = isProjectBuild
      ? modelTier === 'mega_fast'
        ? [
            'gemini-flash-latest',
            'gemini-2.5-flash',
            configuredModel,
            'gemini-3.8-flash',
            'gemini-3.7-flash',
            'gemini-3.5-flash-lite',
            'gemini-2.5-flash-lite',
          ]
        : [
            'gemini-3.8-flash',
            'gemini-flash-latest',
            'gemini-2.5-flash',
            configuredModel,
            'gemini-3.7-flash',
            'gemini-3.5-flash-lite',
            'gemini-2.5-flash-lite',
          ]
      : modelTier === 'ultra_fast'
        ? [
            'gemini-3.5-flash-lite',
            'gemini-2.5-flash-lite',
            'gemini-flash-latest',
            'gemini-2.5-flash',
            configuredModel,
            'gemini-3.8-flash',
          ]
        : modelTier === 'mega_fast'
          ? [
              'gemini-flash-latest',
              'gemini-2.5-flash',
              'gemini-3.8-flash',
              configuredModel,
              'gemini-3.5-flash-lite',
              'gemini-2.5-flash-lite',
            ]
          : [
              'gemini-3.8-flash',
              'gemini-flash-latest',
              'gemini-2.5-flash',
              configuredModel,
              'gemini-3.7-flash',
              'gemini-3.5-flash-lite',
              'gemini-2.5-flash-lite',
            ];

    const allCandidateModels = Array.from(
      new Set(orderedModels.filter((m): m is string => Boolean(m && m.length > 0)))
    );
    const nowCheckMs = Date.now();
    const healthyModels = allCandidateModels.filter((m) => !isModelCoolingDown(m, nowCheckMs));
    const cooledModels = allCandidateModels.filter((m) => isModelCoolingDown(m, nowCheckMs));
    const candidateModels = [...healthyModels, ...cooledModels];
    const msgLower = message.toLowerCase();
    const isComplexReasoning =
      isProjectBuild ||
      msgLower.length > 200 ||
      [
        'code', 'kotlin', 'python', 'javascript', 'typescript', 'java', 'html', 'css', 'sql',
        'bug', 'error', 'debug', 'traceback', 'exception', 'stack', 'syntax', 'compile', 'crash',
        'algorithm', 'function', 'class', 'api', 'react', 'node', 'fix', 'regex', 'json', 'dart',
        'flutter', 'php', 'rust', 'c++',
        'math', 'solve', 'equation', 'calculate', 'integral', 'derivative', 'algebra', 'matrix',
        'probability', 'geometry', 'trigonometry', 'calculus', 'statistics', 'formula', 'proof',
        'physics', 'chemistry', 'percentage', 'fraction', 'factor',
        'কোড', 'প্রোগ্রাম', 'অংক', 'অঙ্ক', 'গণিত', 'সমাধান', 'সমীকরণ', 'সূত্র', 'হিসাব', 'বাগ', 'এরর',
        'ত্রুটি', 'সংশোধন', 'ঠিক করো', 'ঠিক কর', 'হিসাব করো', 'প্রমাণ', 'পদার্থ', 'রসায়ন', 'রসায়ন',
        'ব্যাকরণ', 'পার্থক্য', 'যোগ', 'বিয়োগ', 'বিয়োগ', 'গুণ', 'ভাগ', 'শতকরা', 'ভগ্নাংশ', 'ত্রিকোণমিতি',
        'ক্যালকুলাস', 'পরিসংখ্যান',
        'कोड', 'गणित', 'समीकरण', 'हल', 'प्रोग्राम', 'त्रुटि',
      ].some((kw) => msgLower.includes(kw));

    const systemInstructionObj = {
      parts: [
        {
          text: buildSystemInstruction(
            mode,
            localeHint,
            liveTimeContext,
            languageMode,
            targetLanguageName,
            isProjectBuild,
            isEditingExistingProject
          ),
        },
      ],
    };

    // Generous output budget for complete multi-file projects, step-by-step math proofs, and full copy-ready code fixes.
    const outputTokenBudget =
      mode === 'chat' ? (isProjectBuild ? 16384 : isComplexReasoning ? 6144 : 1536) : 512;

    const baseRequestBody = {
      system_instruction: systemInstructionObj,
      contents,
      generationConfig: {
        maxOutputTokens: outputTokenBudget,
      },
    };

    const callFastBodyForModel = (model: string) => {
      if (model === 'gemini-3.5-flash-lite') {
        return {
          ...baseRequestBody,
          generationConfig: {
            maxOutputTokens: outputTokenBudget,
            thinkingConfig: {
              thinkingLevel: mode === 'chat' && isComplexReasoning ? 'LOW' : 'MINIMAL',
              includeThoughts: false,
            },
          },
        };
      }
      if (
        model === 'gemini-3.8-flash' ||
        model === 'gemini-3.7-flash' ||
        model === 'gemini-3.6-flash' ||
        model === 'gemini-flash-latest' ||
        model === 'gemini-4-hydrogen'
      ) {
        // NOTE: gemini-3.8-flash and gemini-4-hydrogen reject MINIMAL and legacy thinkingBudget with HTTP 400.
        // Omit custom temperature on 3.6+/4.x models and use LOW thinkingLevel for fast, reliable replies.
        return {
          ...baseRequestBody,
          generationConfig: {
            maxOutputTokens: outputTokenBudget,
            thinkingConfig: {
              thinkingLevel: 'LOW',
              includeThoughts: false,
            },
          },
        };
      }
      return baseRequestBody;
    };

    const wantsMaps =
      !isProjectBuild &&
      mode !== 'video_call' &&
      [
        'map', 'maps', 'google map', 'location', 'my location', 'direction', 'directions', 'route',
        'distance', 'near me', 'nearby', 'where is', 'where am i', 'address', 'pin', 'gps', 'place',
        'navigate', 'navigation', 'how far', 'closest', 'nearest',
        'mosque', 'masjid', 'hospital', 'restaurant', 'hotel', 'pharmacy', 'station', 'airport',
        'market', 'bazar', 'school', 'college', 'university', 'bank', 'atm', 'road', 'dhaka',
        'chittagong', 'chattogram', 'sylhet', 'rajshahi', 'khulna', 'barisal', 'rangpur',
        'mymensingh', 'comilla', 'cumilla', 'cox',
        'ম্যাপ', 'লোকেশন', 'অবস্থান', 'ঠিকানা', 'কোথায়', 'কোথায়', 'রাস্তা', 'দূরত্ব', 'দিকনির্দেশ',
        'কত দূর', 'কতদূর', 'নিকটস্থ', 'কাছাকাছি', 'কাছের', 'পাশে', 'পিন', 'জায়গা', 'জায়গা', 'এলাকা',
        'শহর', 'জেলা', 'উপজেলা', 'থানা', 'গ্রাম', 'জিপিএস',
        'মসজিদ', 'মাদ্রাসা', 'হাসপাতাল', 'রেস্টুরেন্ট', 'হোটেল', 'দোকান', 'ফার্মেসি', 'স্টেশন',
        'এয়ারপোর্ট', 'এয়ারপোর্ট', 'বাজার', 'স্কুল', 'কলেজ', 'বিশ্ববিদ্যালয়', 'বিশ্ববিদ্যালয়', 'ব্যাংক',
        'ঢাকা', 'চট্টগ্রাম', 'সিলেট', 'রাজশাহী', 'খুলনা', 'বরিশাল', 'রংপুর', 'ময়মনসিংহ', 'ময়মনসিংহ',
        'কুমিল্লা', 'কক্সবাজার', 'সড়ক', 'সড়ক',
        'नक्शा', 'मैप', 'लोकेशन', 'रास्ता', 'कहाँ', 'दूरी', 'पता', 'मस्जिद', 'अस्पताल', 'होटल',
        'نقشہ', 'لوکیشن', 'مسجد', 'ہسپتال',
      ].some((kw) => msgLower.includes(kw));

    const isSelfLocationQuery = [
      'my location', 'where am i', 'current location', 'near me', 'nearby', 'closest', 'nearest',
      'from me', 'from here', 'my area', 'gps',
      'আমি কোথায়', 'আমি কোথায়', 'আমার লোকেশন', 'আমার অবস্থান', 'আমার ঠিকানা',
      'কাছাকাছি', 'নিকটস্থ', 'কাছের', 'আমার পাশে', 'এখান থেকে', 'জিপিএস',
      'मेरी लोकेशन', 'मैं कहाँ', 'मेरे पास', 'میری لوکیشن',
    ].some((kw) => msgLower.includes(kw));

    const isPureGreetingOrIdentity =
      msgLower.length > 0 &&
      msgLower.length <= 42 &&
      [
        'hi', 'hello', 'hey', 'salam', 'assalamu alaikum', 'thanks', 'thank you', 'ok', 'okay',
        'bye', 'good morning', 'good night', 'how are you', 'what is your name', 'who made you',
        'who created you', 'হাই', 'হ্যালো', 'সালাম', 'আসসালামু আলাইকুম', 'ধন্যবাদ', 'ওকে',
        'বাই', 'কেমন আছো', 'কেমন আছেন', 'ভালো আছি', 'তোমার নাম কি', 'তোমাকে কে বানিয়েছে',
        'তোমাকে কে বানিয়েছে', 'কে তৈরি করেছে',
      ].some((g) => msgLower === g || msgLower === `${g}?` || msgLower === `${g}।`);

    const isExplicitSearchQuery =
      /(https?:\/\/|www\.|\.[a-z]{2,6}(\/|$|\s))/.test(msgLower) ||
      [
        'search', 'google', 'website', 'web ', 'news', 'latest', 'weather', 'temperature',
        'forecast', 'score', 'match', 'dollar', 'gold', 'price', 'rate', 'who won', 'result',
        'today', 'live', 'current', 'update', 'schedule', 'train', 'flight', 'movie', 'wiki',
        'সার্চ', 'খুঁজ', 'ওয়েবসাইট', 'ওয়েবসাইট', 'গুগল', 'লিংক', 'সাইট', 'খবর', 'নিউজ',
        'আবহাওয়া', 'আবহাওয়া', 'তাপমাত্রা', 'বৃষ্টি', 'স্কোর', 'খেলা', 'দাম', 'রেট', 'ডলার',
        'স্বর্ণ', 'সোনা', 'রেজাল্ট', 'ফলাফল', 'সর্বশেষ', 'আপডেট', 'আজকে', 'আজ', 'লাইভ', 'ট্রেন',
        'ফ্লাইট', 'সময়সূচী', 'সময়সূচী', 'উইকিপিডিয়া', 'ইউটিউব', 'ফেসবুক', 'প্রথম আলো',
        'मौसम', 'खबर', 'सर्च', 'खोज', 'वेबसाइट',
      ].some((kw) => msgLower.includes(kw));

    // In chat mode, enable automatic Google Search grounding for real questions so Gemini itself decides when to search.
    const shouldUseWebSearch =
      mode === 'chat'
        ? Boolean(message) && !isPureGreetingOrIdentity && !isProjectBuild && (!isComplexReasoning || isExplicitSearchQuery)
        : mode === 'audio_call' && (wantsMaps || isExplicitSearchQuery);

    const wantsSearchOrMaps = wantsMaps || shouldUseWebSearch;

    const sanitizeUpstreamMsg = (raw: string): string =>
      raw
        .replace(/AIza[0-9A-Za-z_-]{10,}/g, '[redacted]')
        .replace(/[\r\n]+/g, ' ')
        .trim()
        .slice(0, 180);

    let lastStatus = 502;
    let lastErrorMessage = 'AI service is temporarily unavailable.';
    let lastQuotaInfo: QuotaResetInfo | null = null;
    let firstModelError = '';
    const requestDeadlineMs = Date.now() + (isProjectBuild ? 56_000 : 28_000);

    type ModelAttemptResult =
      | {
          ok: true;
          model: string;
          replyJson: GeminiApiResponse;
          replyText: string;
          usedSearch: boolean;
        }
      | {
          ok: false;
          model: string;
          status: number;
          message: string;
          isTimeout: boolean;
          quotaInfo?: QuotaResetInfo | null;
        };

    const runModel = async (
      model: string,
      externalSignal?: AbortSignal
    ): Promise<ModelAttemptResult> => {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        model
      )}:generateContent`;

      const fastBaseBody = callFastBodyForModel(model);
      const retrievalToolConfig = hasValidCoords
        ? {
            toolConfig: {
              retrievalConfig: {
                latLng: {
                  latitude: body.clientLatitude!,
                  longitude: body.clientLongitude!,
                },
              },
            },
          }
        : {};

      // Use baseRequestBody (no thinkingConfig) on grounded search/maps calls to avoid HTTP 400 incompatibilities across models.
      const mapsAndSearchBody = {
        ...baseRequestBody,
        tools: [{ googleMaps: {} }, { googleSearch: {} }],
        ...retrievalToolConfig,
      };
      const mapsOnlyBody = {
        ...baseRequestBody,
        tools: [{ googleMaps: {} }],
        ...retrievalToolConfig,
      };
      const searchCamelBody = {
        ...baseRequestBody,
        tools: [{ googleSearch: {} }],
      };
      const searchSnakeBody = {
        ...baseRequestBody,
        tools: [{ google_search: {} }],
      };

      const hasDistinctFastBody = fastBaseBody !== baseRequestBody;
      const attemptPayloads: Array<{ payload: object; isSearch: boolean; isThinking: boolean }> =
        mode === 'video_call' && cameraFrameCount > 0
          ? hasDistinctFastBody
            ? [
                { payload: fastBaseBody, isSearch: false, isThinking: true },
                { payload: baseRequestBody, isSearch: false, isThinking: false },
              ]
            : [{ payload: baseRequestBody, isSearch: false, isThinking: false }]
          : wantsMaps
            ? [
                { payload: mapsAndSearchBody, isSearch: true, isThinking: false },
                { payload: mapsOnlyBody, isSearch: true, isThinking: false },
                { payload: searchCamelBody, isSearch: true, isThinking: false },
                { payload: searchSnakeBody, isSearch: true, isThinking: false },
                { payload: fastBaseBody, isSearch: false, isThinking: hasDistinctFastBody },
              ]
            : shouldUseWebSearch
              ? [
                  { payload: searchCamelBody, isSearch: true, isThinking: false },
                  { payload: searchSnakeBody, isSearch: true, isThinking: false },
                  { payload: fastBaseBody, isSearch: false, isThinking: hasDistinctFastBody },
                ]
              : hasDistinctFastBody
                ? [
                    { payload: fastBaseBody, isSearch: false, isThinking: true },
                    { payload: baseRequestBody, isSearch: false, isThinking: false },
                  ]
                : [{ payload: baseRequestBody, isSearch: false, isThinking: false }];

      let modelStatus = 502;
      let modelError = 'AI service is temporarily unavailable.';
      let modelTimedOut = false;

      for (const attempt of attemptPayloads) {
        if (externalSignal?.aborted) {
          return { ok: false, model, status: 499, message: 'Superseded by faster model.', isTimeout: false };
        }
        const remainingMs = requestDeadlineMs - Date.now();
        if (remainingMs < 1_000) {
          modelTimedOut = true;
          break;
        }
        const controller = new AbortController();
        const onExternalAbort = () => controller.abort();
        externalSignal?.addEventListener('abort', onExternalAbort, { once: true });

        const targetTimeoutMs = attempt.isSearch
          ? 12_000
          : isCallMode
            ? 7_500
            : isProjectBuild
              ? 44_000
              : isComplexReasoning
                ? 14_000
                : 8_000;
        const timeoutMs = Math.min(targetTimeoutMs, remainingMs);
        let timedOutThisAttempt = false;
        const timer = setTimeout(() => {
          timedOutThisAttempt = true;
          controller.abort();
        }, timeoutMs);

        let res: Response | null = null;
        try {
          res = await fetch(endpoint, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'x-goog-api-key': apiKey,
            },
            body: JSON.stringify(attempt.payload),
            signal: controller.signal,
          });
        } catch {
          res = null;
          if (externalSignal?.aborted) {
            return { ok: false, model, status: 499, message: 'Superseded by faster model.', isTimeout: false };
          }
          modelStatus = 502;
          modelError = 'AI upstream timed out or could not be reached.';
          modelTimedOut = timedOutThisAttempt;
          if (attempt.isSearch) continue;
          break;
        } finally {
          clearTimeout(timer);
          externalSignal?.removeEventListener('abort', onExternalAbort);
        }

        if (res.ok) {
          const parsed = (await res.json()) as GeminiApiResponse;
          const candidate = parsed.candidates?.[0];
          const candidateText = (candidate?.content?.parts ?? [])
            .filter((p) => !p?.thought)
            .map((p) => (typeof p?.text === 'string' ? p.text : ''))
            .join('')
            .trim();
          if (candidateText) {
            modelCooldownUntilMs.delete(model);
            return {
              ok: true,
              model,
              replyJson: parsed,
              replyText: candidateText,
              usedSearch: attempt.isSearch,
            };
          }
          modelStatus = 502;
          const finishReason = candidate?.finishReason ? ` (${candidate.finishReason})` : '';
          modelError = `No response text was generated for this request${finishReason}.`;
          continue;
        }

        modelStatus = res.status;
        let parsedErrJson: GeminiApiResponse | null = null;
        try {
          parsedErrJson = (await res.json()) as GeminiApiResponse;
          if (parsedErrJson.error?.message) {
            modelError = sanitizeUpstreamMsg(parsedErrJson.error.message);
          }
        } catch {
          // Keep generic message
        }
        const attemptQuotaInfo =
          res.status === 429
            ? parseQuotaResetInfo(parsedErrJson, res.headers.get('Retry-After'), modelError)
            : null;

        if (attempt.isSearch) {
          continue;
        }
        if (attempt.isThinking && res.status === 400) {
          continue;
        }
        recordModelFailure(model, modelStatus, modelError, modelTimedOut);
        return {
          ok: false,
          model,
          status: modelStatus,
          message: modelError,
          isTimeout: modelTimedOut,
          quotaInfo: attemptQuotaInfo,
        };
      }

      recordModelFailure(model, modelStatus, modelError, modelTimedOut);
      return {
        ok: false,
        model,
        status: modelStatus,
        message: modelError,
        isTimeout: modelTimedOut,
        quotaInfo:
          modelStatus === 429 ? parseQuotaResetInfo(null, null, modelError) : null,
      };
    };

    const respondSuccess = (winner: Extract<ModelAttemptResult, { ok: true }>) => {
      const sources =
        mode === 'chat'
          ? extractWebSources(winner.replyJson, winner.replyText, {
              wantsMaps,
              hasValidCoords,
              latitude: body.clientLatitude,
              longitude: body.clientLongitude,
              locationLabel: cleanLocLabel,
              approxGeoText,
              isSelfLocationQuery,
              rawMessage: message,
            })
          : [];
      const queries = winner.replyJson.candidates?.[0]?.groundingMetadata?.webSearchQueries ?? [];
      return c.json({
        reply: winner.replyText,
        model: winner.model,
        generatedAtMs: Date.now(),
        sources,
        usedWebSearch: winner.usedSearch && (sources.length > 0 || queries.length > 0),
      });
    };

    // Fast staggered hedge race: launch primary model immediately; if it doesn't win quickly,
    // race the fastest backup (gemini-3.5-flash-lite / next healthy model) in parallel and return first success.
    const primaryModel = candidateModels[0];
    const hedgeModel =
      candidateModels.length > 1
        ? isProjectBuild
          ? candidateModels.find(
              (m) =>
                m !== primaryModel &&
                m !== 'gemini-3.5-flash-lite' &&
                m !== 'gemini-2.5-flash-lite'
            ) ?? candidateModels[1]
          : modelTier === 'mega_fast'
            ? candidateModels.find((m) => m !== primaryModel) ?? candidateModels[1]
            : candidateModels.find(
                (m) =>
                  m !== primaryModel &&
                  (m === 'gemini-3.5-flash-lite' || m === 'gemini-2.5-flash-lite')
              ) ?? candidateModels[1]
        : undefined;
    const hedgeDelayMs = isCallMode
      ? modelTier === 'mega_fast'
        ? 1_000
        : 1_600
      : isProjectBuild
        ? modelTier === 'mega_fast'
          ? 20_000
          : 26_000
        : wantsSearchOrMaps
          ? modelTier === 'mega_fast'
            ? 3_200
            : 5_000
          : isComplexReasoning
            ? modelTier === 'mega_fast'
              ? 2_200
              : 3_500
            : modelTier === 'mega_fast'
              ? 1_100
              : modelTier === 'ultra_fast'
                ? 1_500
                : 2_200;

    const triedModels = new Set<string>();
    if (primaryModel && hedgeModel) {
      triedModels.add(primaryModel);
      triedModels.add(hedgeModel);

      const raceWinner = await new Promise<Extract<ModelAttemptResult, { ok: true }> | null>((resolve) => {
        const primaryAbort = new AbortController();
        const hedgeAbort = new AbortController();
        let finished = false;
        let pendingCount = 1;
        let hedgeStarted = false;
        let hedgeTimer: ReturnType<typeof setTimeout> | null = null;

        const finishSuccess = (winner: Extract<ModelAttemptResult, { ok: true }>) => {
          if (finished) return;
          finished = true;
          if (hedgeTimer) clearTimeout(hedgeTimer);
          if (winner.model === primaryModel) {
            hedgeAbort.abort();
          } else {
            primaryAbort.abort();
          }
          resolve(winner);
        };

        const handleFailure = (fail: Extract<ModelAttemptResult, { ok: false }>) => {
          if (finished) return;
          if (fail.status !== 499) {
            lastStatus = fail.status;
            lastErrorMessage = fail.message;
            if (fail.quotaInfo) lastQuotaInfo = fail.quotaInfo;
            if (!firstModelError) {
              firstModelError = `${fail.model} (${fail.status}): ${fail.message}`;
            }
          }
          pendingCount -= 1;
          if (fail.status === 401 || fail.status === 403) {
            finished = true;
            if (hedgeTimer) clearTimeout(hedgeTimer);
            primaryAbort.abort();
            hedgeAbort.abort();
            resolve(null);
            return;
          }
          if (!hedgeStarted) {
            startHedge();
          } else if (pendingCount <= 0) {
            finished = true;
            resolve(null);
          }
        };

        const startHedge = () => {
          if (finished || hedgeStarted) return;
          hedgeStarted = true;
          if (hedgeTimer) clearTimeout(hedgeTimer);
          pendingCount += 1;
          void runModel(hedgeModel, hedgeAbort.signal).then((result) => {
            if (result.ok) finishSuccess(result);
            else handleFailure(result);
          });
        };

        hedgeTimer = setTimeout(startHedge, hedgeDelayMs);
        void runModel(primaryModel, primaryAbort.signal).then((result) => {
          if (result.ok) finishSuccess(result);
          else handleFailure(result);
        });
      });

      if (raceWinner) {
        return respondSuccess(raceWinner);
      }
    }

    // Fallback walk for any remaining candidate models if the initial hedge race did not succeed
    for (const model of candidateModels) {
      if (triedModels.has(model)) continue;
      if (lastStatus === 401 || lastStatus === 403) break;
      if (Date.now() >= requestDeadlineMs - 1_000) break;

      const result = await runModel(model);
      if (result.ok) {
        return respondSuccess(result);
      }
      lastStatus = result.status;
      lastErrorMessage = result.message;
      if (result.quotaInfo) lastQuotaInfo = result.quotaInfo;
      if (!firstModelError) {
        firstModelError = `${model} (${lastStatus}): ${lastErrorMessage}`;
      }
      if (lastStatus === 401 || lastStatus === 403) {
        break;
      }
    }

    const mappedStatus =
      lastStatus === 400 || lastStatus === 429 || lastStatus === 401 || lastStatus === 403
        ? lastStatus
        : 502;
    const combinedMsg =
      firstModelError && !firstModelError.includes(lastErrorMessage)
        ? `${firstModelError} | ${lastErrorMessage}`
        : lastErrorMessage;
    if (mappedStatus === 429) {
      const quotaPayload =
        lastQuotaInfo ?? parseQuotaResetInfo(null, null, combinedMsg);
      return c.json(
        {
          error: 'ai_rate_limited',
          message: sanitizeUpstreamMsg(combinedMsg),
          ...quotaPayload,
        },
        429
      );
    }
    return c.json(
      {
        error: 'ai_upstream_error',
        message: sanitizeUpstreamMsg(combinedMsg),
      },
      mappedStatus as 400 | 401 | 403 | 502
    );
  }
);

// --- Veo Video Generation Proxy (Text-to-Video & Image-to-Video) ---
const VIDEO_GEN_MODELS = [
  'veo-3.1-generate-preview',
  'veo-3.1-fast-generate-preview',
  'veo-3.0-generate-001',
  'veo-3.0-fast-generate-001',
  'veo-2.0-generate-001',
] as const;

const VALID_VIDEO_OP_REGEX = /^models\/[a-zA-Z0-9._-]+\/operations\/[a-zA-Z0-9._-]+$/;

interface VeoOperationResponse {
  name?: string;
  done?: boolean;
  error?: { code?: number; message?: string; status?: string };
  response?: {
    generateVideoResponse?: {
      generatedSamples?: Array<{
        video?: {
          uri?: string;
          mimeType?: string;
          bytesBase64Encoded?: string;
        };
      }>;
      raiMediaFilteredReasons?: string[];
      raiMediaFilteredCount?: number;
    };
    videos?: Array<{
      uri?: string;
      gcsUri?: string;
      mimeType?: string;
      bytesBase64Encoded?: string;
    }>;
  };
}

interface AiVideoStartBody {
  prompt?: string;
  aspectRatio?: string;
  durationSeconds?: number;
  isVideoEdit?: boolean;
  attachments?: AiAttachmentItem[];
}

async function buildVideoEditPromptFromFrames(opts: {
  apiKey: string;
  frames: Array<{ mimeType: string; dataBase64: string }>;
  userPrompt: string;
}): Promise<string> {
  const visionModels = ['gemini-2.5-flash', 'gemini-2.0-flash'];
  const instruction =
    'You are an expert video editing prompt engineer for Veo. ' +
    'Inspect these keyframes extracted in chronological order from the user\'s source video. ' +
    'Write ONE concise, vivid English video generation prompt (max 90 words) that preserves the EXACT main subject(s), appearance, clothing, camera angle, framing, and core action/motion from the original video while faithfully applying the user\'s requested edit. ' +
    'Output ONLY the final English prompt text with no explanations or quotes.\n\n' +
    `User edit request: ${opts.userPrompt || 'Enhance this video with smooth cinematic lighting and rich detail.'}`;

  const parts: GeminiPart[] = opts.frames.slice(0, 4).map((f) => ({
    inline_data: { mime_type: f.mimeType, data: f.dataBase64 },
  }));
  parts.push({ text: instruction });

  for (const model of visionModels) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 7_500);
    try {
      const res = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`,
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'x-goog-api-key': opts.apiKey,
          },
          body: JSON.stringify({
            contents: [{ role: 'user', parts }],
            generationConfig: { temperature: 0.35, maxOutputTokens: 200 },
          }),
          signal: controller.signal,
        }
      );
      if (!res.ok) continue;
      const parsed = (await res.json()) as GeminiApiResponse;
      const text = (parsed.candidates?.[0]?.content?.parts ?? [])
        .filter((p) => !p?.thought && typeof p?.text === 'string')
        .map((p) => p.text!.trim())
        .join(' ')
        .trim();
      if (text.length >= 16) return text.slice(0, 900);
    } catch {
      continue;
    } finally {
      clearTimeout(timer);
    }
  }
  return opts.userPrompt || 'Recreate and enhance this video scene with smooth, natural cinematic motion and requested edits.';
}

function sanitizeVideoErrMsg(raw: string): string {
  return raw
    .replace(/AIza[0-9A-Za-z_-]{10,}/g, '[redacted]')
    .replace(/[\r\n]+/g, ' ')
    .trim()
    .slice(0, 180);
}

function isQuotaOrBillingMessage(status: number, msg: string): boolean {
  const lower = msg.toLowerCase();
  return (
    status === 429 ||
    lower.includes('quota') ||
    lower.includes('billing') ||
    lower.includes('resource_exhausted') ||
    lower.includes('paid tier') ||
    lower.includes('not available on the free')
  );
}

function extractVideoFromOperation(op: VeoOperationResponse): {
  uri: string | null;
  mimeType: string;
  inlineBase64: string | null;
  filteredReason: string | null;
} {
  const genResp = op.response?.generateVideoResponse;
  const sampleVideo = genResp?.generatedSamples?.[0]?.video;
  const altVideo = op.response?.videos?.[0];
  const uri = sampleVideo?.uri || altVideo?.uri || null;
  const inlineBase64 = sampleVideo?.bytesBase64Encoded || altVideo?.bytesBase64Encoded || null;
  const mimeType = (sampleVideo?.mimeType || altVideo?.mimeType || 'video/mp4').trim();
  const filteredReason =
    Array.isArray(genResp?.raiMediaFilteredReasons) && genResp!.raiMediaFilteredReasons!.length > 0
      ? String(genResp!.raiMediaFilteredReasons![0] || '').trim()
      : null;
  return { uri, mimeType, inlineBase64, filteredReason };
}

function isSafeGoogleVideoUri(rawUri: string): boolean {
  try {
    const parsed = new URL(rawUri);
    return (
      parsed.protocol === 'https:' &&
      parsed.hostname === 'generativelanguage.googleapis.com'
    );
  } catch {
    return false;
  }
}

aiRoutes.post(
  '/video/start',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'ai_video_start',
    maxRequests: 10,
    windowMs: 60_000,
    blockMs: 45_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const apiKey = c.env.GEMINI_API_KEY?.trim().replace(/^["']|["']$/g, '').trim();
    if (!apiKey) {
      return c.json(
        { error: 'ai_not_configured', message: 'GEMINI_API_KEY is not configured.' },
        503
      );
    }

    let body: AiVideoStartBody;
    try {
      body = (await c.req.json()) as AiVideoStartBody;
    } catch {
      return c.json({ error: 'invalid_json', message: 'Invalid JSON request body.' }, 400);
    }

    const prompt = typeof body.prompt === 'string' ? body.prompt.trim().slice(0, 1500) : '';
    const validFrames: Array<{ mimeType: string; dataBase64: string; kind: string }> = [];
    if (Array.isArray(body.attachments)) {
      for (const att of body.attachments.slice(0, 5)) {
        const mime = typeof att?.mimeType === 'string' ? att.mimeType.trim().toLowerCase() : '';
        const rawData = typeof att?.dataBase64 === 'string' ? att.dataBase64.trim() : '';
        const kind = typeof att?.kind === 'string' ? att.kind.trim().toLowerCase() : 'image';
        const cleanData = rawData.includes(',') ? rawData.slice(rawData.indexOf(',') + 1) : rawData;
        if (cleanData && ALLOWED_IMAGE_MIMES.has(mime) && cleanData.length <= MAX_IMAGE_BASE64_CHARS) {
          validFrames.push({ mimeType: mime, dataBase64: cleanData, kind });
        }
      }
    }

    const firstFrame = validFrames[0] ?? null;
    const lastFrame = validFrames.length >= 2 ? validFrames[validFrames.length - 1] : null;
    const isVideoEdit =
      body.isVideoEdit === true ||
      validFrames.some((f) => f.kind === 'video_frame') ||
      validFrames.length >= 2;

    if (!prompt && !firstFrame) {
      return c.json(
        { error: 'empty_prompt', message: 'Please describe the video or attach media.' },
        400
      );
    }

    const effectivePrompt = isVideoEdit && validFrames.length > 0
      ? await buildVideoEditPromptFromFrames({
          apiKey,
          frames: validFrames,
          userPrompt: prompt,
        })
      : prompt || 'Animate this image with smooth, natural, cinematic motion and realistic lighting.';

    const aspectRatio =
      body.aspectRatio === '9:16' || body.aspectRatio === '16:9' ? body.aspectRatio : '9:16';
    const requestedDuration =
      typeof body.durationSeconds === 'number' && [4, 5, 6, 8].includes(body.durationSeconds)
        ? body.durationSeconds
        : firstFrame
          ? 8
          : 6;

    const instanceBase: Record<string, unknown> = { prompt: effectivePrompt };
    if (firstFrame) {
      instanceBase.image = {
        bytesBase64Encoded: firstFrame.dataBase64,
        mimeType: firstFrame.mimeType,
      };
    }

    const instanceWithLastFrame: Record<string, unknown> = lastFrame
      ? {
          ...instanceBase,
          lastFrame: {
            bytesBase64Encoded: lastFrame.dataBase64,
            mimeType: lastFrame.mimeType,
          },
        }
      : instanceBase;

    const attemptPayloads: Array<Record<string, unknown>> = [];
    if (lastFrame) {
      attemptPayloads.push({
        instances: [instanceWithLastFrame],
        parameters: {
          sampleCount: 1,
          aspectRatio,
          durationSeconds: requestedDuration,
        },
      });
    }
    attemptPayloads.push({
      instances: [instanceBase],
      parameters: {
        sampleCount: 1,
        aspectRatio,
        durationSeconds: requestedDuration,
      },
    });
    attemptPayloads.push({
      instances: [instanceBase],
      parameters: {
        sampleCount: 1,
      },
    });

    const nowMs = Date.now();
    const healthy = VIDEO_GEN_MODELS.filter((m) => !isModelCoolingDown(m, nowMs));
    const cooled = VIDEO_GEN_MODELS.filter((m) => isModelCoolingDown(m, nowMs));
    const orderedModels = [...healthy, ...cooled];

    let lastStatus = 502;
    let lastError = 'Video generation service is temporarily unavailable.';
    let sawQuotaOrBilling = false;

    for (const model of orderedModels) {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        model
      )}:predictLongRunning`;

      for (let i = 0; i < attemptPayloads.length; i++) {
        const controller = new AbortController();
        let timedOut = false;
        const timer = setTimeout(() => {
          timedOut = true;
          controller.abort();
        }, 16_000);

        let res: Response | null = null;
        try {
          res = await fetch(endpoint, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'x-goog-api-key': apiKey,
            },
            body: JSON.stringify(attemptPayloads[i]),
            signal: controller.signal,
          });
        } catch {
          lastStatus = 502;
          lastError = 'Video generation request timed out.';
          recordModelFailure(model, 502, lastError, timedOut);
          break;
        } finally {
          clearTimeout(timer);
        }

        if (res.ok) {
          const op = (await res.json()) as VeoOperationResponse;
          const opName = typeof op?.name === 'string' ? op.name.trim() : '';
          if (opName && VALID_VIDEO_OP_REGEX.test(opName)) {
            modelCooldownUntilMs.delete(model);
            return c.json({
              operationName: opName,
              model,
              status: 'PENDING',
            });
          }
          lastStatus = 502;
          lastError = 'Upstream did not return a valid video operation.';
          break;
        }

        lastStatus = res.status;
        let errText = lastError;
        try {
          const errJson = (await res.json()) as VeoOperationResponse;
          if (errJson.error?.message) {
            errText = sanitizeVideoErrMsg(errJson.error.message);
          }
        } catch {
          // keep default
        }
        if (isQuotaOrBillingMessage(res.status, errText)) {
          sawQuotaOrBilling = true;
        }
        lastError = errText;

        // Fall back smoothly from lastFrame -> image-only -> minimal parameters if the model rejects an optional field
        if (
          i < attemptPayloads.length - 1 &&
          res.status === 400 &&
          /parameter|duration|aspect|resolution|lastframe|last_frame|frame|unknown|unsupported|invalid/i.test(errText)
        ) {
          continue;
        }
        recordModelFailure(model, res.status, errText, false);
        break;
      }

      if (lastStatus === 401 || lastStatus === 403) {
        if (/api key not valid|invalid api key/i.test(lastError)) {
          break;
        }
      }
    }

    if (sawQuotaOrBilling) {
      const quotaPayload = parseQuotaResetInfo(null, null, lastError);
      return c.json(
        {
          error: 'ai_video_quota',
          message: sanitizeVideoErrMsg(lastError),
          ...quotaPayload,
        },
        429
      );
    }
    return c.json(
      {
        error: 'ai_video_failed',
        message: sanitizeVideoErrMsg(lastError),
      },
      (lastStatus === 400 || lastStatus === 401 || lastStatus === 403 ? lastStatus : 502) as
        | 400
        | 401
        | 403
        | 502
    );
  }
);

aiRoutes.get('/video/status', authMiddleware, async (c) => {
  const apiKey = c.env.GEMINI_API_KEY?.trim().replace(/^["']|["']$/g, '').trim();
  if (!apiKey) {
    return c.json(
      { error: 'ai_not_configured', message: 'GEMINI_API_KEY is not configured.' },
      503
    );
  }

  const operation = (c.req.query('operation') || '').trim();
  if (!operation || !VALID_VIDEO_OP_REGEX.test(operation)) {
    return c.json({ error: 'invalid_operation', message: 'Invalid video operation ID.' }, 400);
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 14_000);
  try {
    const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/${operation}`, {
      method: 'GET',
      headers: {
        'x-goog-api-key': apiKey,
      },
      signal: controller.signal,
    });

    if (!res.ok) {
      let errText = 'Could not check video status.';
      try {
        const errJson = (await res.json()) as VeoOperationResponse;
        if (errJson.error?.message) errText = sanitizeVideoErrMsg(errJson.error.message);
      } catch {
        // keep default
      }
      return c.json(
        {
          done: true,
          hasVideo: false,
          error: isQuotaOrBillingMessage(res.status, errText) ? 'ai_video_quota' : 'ai_video_failed',
          message: errText,
        },
        res.status >= 400 && res.status < 500 ? (res.status as 400 | 401 | 403 | 404 | 429) : 502
      );
    }

    const op = (await res.json()) as VeoOperationResponse;
    if (op.done !== true) {
      return c.json({
        done: false,
        hasVideo: false,
        operationName: operation,
      });
    }

    if (op.error?.message) {
      const msg = sanitizeVideoErrMsg(op.error.message);
      return c.json({
        done: true,
        hasVideo: false,
        error: isQuotaOrBillingMessage(op.error.code || 502, msg) ? 'ai_video_quota' : 'ai_video_failed',
        message: msg,
      });
    }

    const extracted = extractVideoFromOperation(op);
    if (extracted.uri || extracted.inlineBase64) {
      return c.json({
        done: true,
        hasVideo: true,
        mimeType: extracted.mimeType || 'video/mp4',
        operationName: operation,
      });
    }

    return c.json({
      done: true,
      hasVideo: false,
      error: 'ai_video_filtered',
      message: extracted.filteredReason
        ? sanitizeVideoErrMsg(extracted.filteredReason)
        : 'Video could not be generated for this prompt.',
    });
  } catch {
    return c.json({ error: 'ai_video_timeout', message: 'Status check timed out.' }, 502);
  } finally {
    clearTimeout(timer);
  }
});

aiRoutes.get('/video/download', authMiddleware, async (c) => {
  const apiKey = c.env.GEMINI_API_KEY?.trim().replace(/^["']|["']$/g, '').trim();
  if (!apiKey) {
    return c.json(
      { error: 'ai_not_configured', message: 'GEMINI_API_KEY is not configured.' },
      503
    );
  }

  const operation = (c.req.query('operation') || '').trim();
  if (!operation || !VALID_VIDEO_OP_REGEX.test(operation)) {
    return c.json({ error: 'invalid_operation', message: 'Invalid video operation ID.' }, 400);
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 28_000);
  try {
    const statusRes = await fetch(`https://generativelanguage.googleapis.com/v1beta/${operation}`, {
      method: 'GET',
      headers: { 'x-goog-api-key': apiKey },
      signal: controller.signal,
    });
    if (!statusRes.ok) {
      return c.json({ error: 'ai_video_failed', message: 'Video operation not found.' }, 502);
    }

    const op = (await statusRes.json()) as VeoOperationResponse;
    if (op.done !== true) {
      return c.json({ error: 'video_not_ready', message: 'Video is still generating.' }, 409);
    }

    const extracted = extractVideoFromOperation(op);
    if (extracted.inlineBase64) {
      const cleaned = extracted.inlineBase64.includes(',')
        ? extracted.inlineBase64.slice(extracted.inlineBase64.indexOf(',') + 1)
        : extracted.inlineBase64;
      const binary = Uint8Array.from(atob(cleaned), (ch) => ch.charCodeAt(0));
      return new Response(binary, {
        status: 200,
        headers: {
          'Content-Type': extracted.mimeType || 'video/mp4',
          'Cache-Control': 'private, no-store',
        },
      });
    }

    if (!extracted.uri || !isSafeGoogleVideoUri(extracted.uri)) {
      return c.json({ error: 'ai_video_missing', message: 'Video download link unavailable.' }, 502);
    }

    const mediaRes = await fetch(extracted.uri, {
      method: 'GET',
      headers: { 'x-goog-api-key': apiKey },
      redirect: 'follow',
      signal: controller.signal,
    });

    if (!mediaRes.ok || !mediaRes.body) {
      return c.json({ error: 'ai_video_download_failed', message: 'Could not fetch generated video.' }, 502);
    }

    const contentType = mediaRes.headers.get('content-type') || extracted.mimeType || 'video/mp4';
    return new Response(mediaRes.body, {
      status: 200,
      headers: {
        'Content-Type': contentType,
        'Cache-Control': 'private, no-store',
      },
    });
  } catch {
    return c.json({ error: 'ai_video_download_failed', message: 'Video download timed out.' }, 502);
  } finally {
    clearTimeout(timer);
  }
});

// ---------------------------------------------------------------------------
// POST /api/v1/ai/tts — Natural neural speech (Male: Puck, Female: Leda)
// Wraps raw 24kHz mono 16-bit PCM from Gemini TTS into playable audio/wav.
// ---------------------------------------------------------------------------
function wrapPcm16AsWav(pcmBytes: Uint8Array, sampleRate = 24000, channels = 1): Uint8Array {
  const bytesPerSample = 2;
  const blockAlign = channels * bytesPerSample;
  const byteRate = sampleRate * blockAlign;
  const wav = new Uint8Array(44 + pcmBytes.byteLength);
  const view = new DataView(wav.buffer);

  const writeStr = (offset: number, text: string) => {
    for (let i = 0; i < text.length; i++) wav[offset + i] = text.charCodeAt(i);
  };
  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + pcmBytes.byteLength, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true); // PCM chunk size
  view.setUint16(20, 1, true); // AudioFormat = PCM
  view.setUint16(22, channels, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, byteRate, true);
  view.setUint16(32, blockAlign, true);
  view.setUint16(34, 16, true); // BitsPerSample
  writeStr(36, 'data');
  view.setUint32(40, pcmBytes.byteLength, true);
  wav.set(pcmBytes, 44);
  return wav;
}

function parseSampleRateFromMime(mimeType: string): number {
  const match = /rate=(\d{4,5})/i.exec(mimeType);
  if (!match) return 24000;
  const parsed = Number.parseInt(match[1], 10);
  return Number.isFinite(parsed) && parsed >= 8000 && parsed <= 48000 ? parsed : 24000;
}

function cleanTextForTts(raw: string): string {
  return raw
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/\[([^\]]+)]\([^)]+\)/g, '$1')
    .replace(/https?:\/\/\S+/g, ' ')
    .replace(/[*_`~#]+/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 1200);
}

function decodeBase64Bytes(b64: string): Uint8Array {
  const sanitized = b64.replace(/\s+/g, '');
  const bin = atob(sanitized);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

aiRoutes.post(
  '/tts',
  authMiddleware,
  rateLimitMiddleware({
    prefix: 'ai_tts',
    maxRequests: 60,
    windowMs: 60_000,
    blockMs: 60_000,
    keyScope: 'ip_and_user',
  }),
  async (c) => {
    const apiKey = c.env.GEMINI_API_KEY?.trim();
    if (!apiKey) {
      return c.json({ error: 'ai_not_configured', message: 'GEMINI_API_KEY is not configured.' }, 503);
    }

    let body: { text?: string; gender?: string } = {};
    try {
      body = (await c.req.json()) as { text?: string; gender?: string };
    } catch {
      return c.json({ error: 'invalid_json', message: 'Invalid JSON request body.' }, 400);
    }

    const text = cleanTextForTts(body.text ?? '');
    if (!text) {
      return c.json({ error: 'empty_text', message: 'Text is required for speech.' }, 400);
    }

    const isMale = (body.gender ?? '').toLowerCase().trim() === 'male';
    // Puck = light, clear, youthful male voice; Leda = bright, sweet, slender female voice.
    const voiceName = isMale ? 'Puck' : 'Leda';

    const attempts: Array<{ model: string; promptText: string; timeoutMs: number }> = [
      {
        model: 'gemini-2.5-flash-preview-tts',
        promptText: text,
        timeoutMs: 18_000,
      },
      {
        model: 'gemini-2.5-flash-preview-tts',
        promptText: isMale
          ? `Read aloud clearly in a friendly, light young male voice:\n${text}`
          : `Read aloud clearly in a soft, sweet, bright young female voice:\n${text}`,
        timeoutMs: 18_000,
      },
      {
        model: 'gemini-2.5-pro-preview-tts',
        promptText: text,
        timeoutMs: 20_000,
      },
    ];

    let lastErrorStatus: 429 | 502 = 502;
    let lastErrorCode = 'ai_tts_failed';
    let lastErrorMessage = 'TTS generation failed.';

    for (const attempt of attempts) {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        attempt.model
      )}:generateContent`;
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), attempt.timeoutMs);
      try {
        const upstream = await fetch(endpoint, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'x-goog-api-key': apiKey,
          },
          body: JSON.stringify({
            contents: [
              {
                role: 'user',
                parts: [{ text: attempt.promptText }],
              },
            ],
            generationConfig: {
              responseModalities: ['AUDIO'],
              speechConfig: {
                voiceConfig: {
                  prebuiltVoiceConfig: {
                    voiceName,
                  },
                },
              },
            },
          }),
          signal: controller.signal,
        });

        if (!upstream.ok) {
          lastErrorStatus = upstream.status === 429 ? 429 : 502;
          lastErrorCode = 'ai_tts_failed';
          lastErrorMessage = `TTS HTTP ${upstream.status} (${attempt.model})`;
          if (upstream.status === 429) {
            break;
          }
          continue;
        }

        const json = (await upstream.json()) as {
          candidates?: Array<{
            content?: {
              parts?: Array<{
                inlineData?: { mimeType?: string; data?: string };
                inline_data?: { mime_type?: string; data?: string };
              }>;
            };
          }>;
        };

        const parts = json.candidates?.[0]?.content?.parts ?? [];
        const audioPart = parts.find(
          (p) =>
            (p.inlineData?.data && p.inlineData.data.length > 0) ||
            (p.inline_data?.data && p.inline_data.data.length > 0)
        );
        const b64 = audioPart?.inlineData?.data ?? audioPart?.inline_data?.data ?? '';
        const mimeType =
          audioPart?.inlineData?.mimeType ?? audioPart?.inline_data?.mime_type ?? 'audio/L16;rate=24000';
        if (!b64) {
          lastErrorStatus = 502;
          lastErrorCode = 'ai_tts_empty';
          lastErrorMessage = `No audio returned by ${attempt.model}.`;
          continue;
        }

        const rawBytes = decodeBase64Bytes(b64);
        if (rawBytes.byteLength < 64) {
          lastErrorStatus = 502;
          lastErrorCode = 'ai_tts_empty';
          lastErrorMessage = `Audio payload too small from ${attempt.model}.`;
          continue;
        }
        const isAlreadyWav =
          rawBytes.byteLength >= 12 &&
          rawBytes[0] === 0x52 && // R
          rawBytes[1] === 0x49 && // I
          rawBytes[2] === 0x46 && // F
          rawBytes[3] === 0x46 && // F
          rawBytes[8] === 0x57 && // W
          rawBytes[9] === 0x41 && // A
          rawBytes[10] === 0x56 && // V
          rawBytes[11] === 0x45; // E
        const outBytes = isAlreadyWav
          ? rawBytes
          : wrapPcm16AsWav(rawBytes, parseSampleRateFromMime(mimeType), 1);

        return new Response(outBytes, {
          status: 200,
          headers: {
            'Content-Type': 'audio/wav',
            'Content-Length': String(outBytes.byteLength),
            'Cache-Control': 'private, no-store',
          },
        });
      } catch {
        lastErrorStatus = 502;
        lastErrorCode = 'ai_tts_timeout';
        lastErrorMessage = `TTS request timed out (${attempt.model}).`;
      } finally {
        clearTimeout(timer);
      }
    }

    return c.json({ error: lastErrorCode, message: lastErrorMessage }, lastErrorStatus);
  }
);

