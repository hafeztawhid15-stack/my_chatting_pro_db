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
}

interface GeminiPart {
  text?: string;
  inline_data?: {
    mime_type: string;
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
  };
}

interface AiWebSource {
  title: string;
  url: string;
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

function buildSystemInstruction(
  mode: string,
  localeHint: string,
  liveTimeContext: string,
  languageMode: string,
  targetLanguageName: string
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

CODING & PROGRAMMING EXPERTISE:
- You are an expert senior software engineer proficient in: Kotlin, Android Jetpack Compose, Java, Python, JavaScript/TypeScript, React, Next.js, Node.js, Cloudflare Workers, HTML/CSS, SQL/PostgreSQL, C/C++, C#, PHP, Dart/Flutter, Go, Rust, Bash, Git, REST/WebSocket APIs, algorithms, data structures, and debugging.
- Double-check syntax, imports, edge cases, and null safety before answering.
- In TEXT CHAT: give complete, clean, runnable, copy-ready code inside proper markdown code blocks with brief, crystal-clear explanations of the fix or usage.
- In AUDIO/VIDEO CALLS: explain the bug, logic, or solution simply in plain everyday spoken words (NEVER read out curly braces, semicolons, backticks, or raw code syntax aloud).

MATH, SCIENCE & PROBLEM SOLVING EXPERTISE:
- Excel at arithmetic, algebra, geometry, trigonometry, calculus, statistics, linear algebra, physics, chemistry, accounting, and tricky word problems.
- Always solve step-by-step clearly, verify every intermediate number, sign, and unit before writing the final answer, and clearly highlight the final result.
- In AUDIO/VIDEO CALLS: explain the steps and final answer smoothly in spoken words without raw LaTeX/symbol clutter.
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
      const cleanQuery = options.rawMessage
        .replace(/[^\p{L}\p{N}\s,.-]/gu, ' ')
        .replace(/\s+/g, ' ')
        .trim()
        .slice(0, 80);
      if (cleanQuery.length >= 2) {
        sources.unshift({
          title: `Google Maps: ${cleanQuery}`.slice(0, 80),
          url: `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(cleanQuery)}`,
        });
      }
    }
  }

  return sources.slice(0, 6);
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

    if (message) {
      userParts.push({ text: message });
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

    const ALLOWED_GEMINI_MODELS = [
      'gemini-3.8-flash',
      'gemini-3.7-flash',
      'gemini-3.6-flash',
      'gemini-3.5-flash-lite',
      'gemini-4-hydrogen',
      'gemini-flash-latest',
    ] as const;
    const requestedModelRaw = typeof body.model === 'string' ? body.model.trim() : '';
    const requestedModel = (ALLOWED_GEMINI_MODELS as readonly string[]).includes(requestedModelRaw)
      ? requestedModelRaw
      : '';
    const rawConfiguredModel = c.env.GEMINI_MODEL?.trim() ?? '';
    const isRetiredModel = (m: string): boolean =>
      m.startsWith('gemini-2.0-') || m.startsWith('gemini-1.5-') || m.startsWith('gemini-1.0-');
    const configuredModel = rawConfiguredModel && !isRetiredModel(rawConfiguredModel)
      ? rawConfiguredModel
      : '';
    const allCandidateModels = Array.from(
      new Set(
        [
          requestedModel,
          'gemini-3.5-flash-lite',
          configuredModel,
          'gemini-flash-latest',
          'gemini-3.8-flash',
          'gemini-3.7-flash',
          'gemini-3.6-flash',
          'gemini-4-hydrogen',
        ].filter((m): m is string => Boolean(m && m.length > 0))
      )
    );
    const nowCheckMs = Date.now();
    const healthyModels = allCandidateModels.filter((m) => !isModelCoolingDown(m, nowCheckMs));
    const cooledModels = allCandidateModels.filter((m) => isModelCoolingDown(m, nowCheckMs));
    const candidateModels = [...healthyModels, ...cooledModels];

    const msgLower = message.toLowerCase();
    const isComplexReasoning =
      msgLower.length > 220 ||
      [
        'code', 'kotlin', 'python', 'javascript', 'typescript', 'java', 'html', 'css', 'sql',
        'bug', 'error', 'debug', 'algorithm', 'function', 'class', 'api', 'react', 'node',
        'math', 'solve', 'equation', 'calculate', 'integral', 'derivative', 'algebra', 'matrix',
        'probability', 'geometry', 'trigonometry', 'formula', 'proof', 'physics', 'chemistry',
        'কোড', 'প্রোগ্রাম', 'অংক', 'অঙ্ক', 'গণিত', 'সমাধান', 'সমীকরণ', 'সূত্র', 'হিসাব', 'বাগ', 'এরর',
        'হিসাব করো', 'প্রমাণ', 'পদার্থ', 'রসায়ন', 'রসায়ন', 'ব্যাকরণ', 'পার্থক্য',
        'कोड', 'गणित', 'समीकरण', 'हल', 'प्रोग्राम',
      ].some((kw) => msgLower.includes(kw));

    const systemInstructionObj = {
      parts: [
        {
          text: buildSystemInstruction(
            mode,
            localeHint,
            liveTimeContext,
            languageMode,
            targetLanguageName
          ),
        },
      ],
    };

    // Lean output budgets keep generation snappy while still leaving generous headroom for thinking + full reply.
    const outputTokenBudget =
      mode === 'chat' ? (isComplexReasoning ? 4096 : 1536) : 512;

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
        ? Boolean(message) && !isPureGreetingOrIdentity && (!isComplexReasoning || isExplicitSearchQuery)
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
    let firstModelError = '';
    const requestDeadlineMs = Date.now() + 28_000;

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
        try {
          const errJson = (await res.json()) as GeminiApiResponse;
          if (errJson.error?.message) {
            modelError = sanitizeUpstreamMsg(errJson.error.message);
          }
        } catch {
          // Keep generic message
        }

        if (attempt.isSearch) {
          continue;
        }
        if (attempt.isThinking && res.status === 400) {
          continue;
        }
        break;
      }

      recordModelFailure(model, modelStatus, modelError, modelTimedOut);
      return {
        ok: false,
        model,
        status: modelStatus,
        message: modelError,
        isTimeout: modelTimedOut,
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
        ? candidateModels.find((m) => m !== primaryModel && m === 'gemini-3.5-flash-lite') ??
          candidateModels[1]
        : undefined;
    const hedgeDelayMs = isCallMode
      ? 1_800
      : wantsSearchOrMaps
        ? 5_500
        : isComplexReasoning
          ? 3_800
          : 2_000;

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
    return c.json(
      {
        error: mappedStatus === 429 ? 'ai_rate_limited' : 'ai_upstream_error',
        message: sanitizeUpstreamMsg(combinedMsg),
      },
      mappedStatus as 400 | 401 | 403 | 429 | 502
    );
  }
);
