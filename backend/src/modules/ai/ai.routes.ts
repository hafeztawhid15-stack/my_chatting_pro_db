import { Hono } from 'hono';
import { Env } from '../../config/env';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import { rateLimitMiddleware } from '../../middleware/rateLimit';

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
}

interface GeminiApiResponse {
  candidates?: Array<{
    content?: {
      parts?: Array<{
        text?: string;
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
const MAX_HISTORY_ITEMS = 14;
const MAX_MESSAGE_CHARS = 8000;
const MAX_HISTORY_ITEM_CHARS = 4000;
const MAX_IMAGE_BASE64_CHARS = 6_000_000; // ~4.5 MB decoded
const MAX_MEDIA_BASE64_CHARS = 14_000_000; // ~10.5 MB decoded
const MAX_TOTAL_BASE64_CHARS = 16_000_000;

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

function formatLiveTimeContext(
  localeHint: string,
  clientTimeZone: string,
  clientLocalDateTime: string,
  clientDayOfWeek: string
): string {
  const now = new Date();
  const fallbackTz = localeHint === 'bn' ? 'Asia/Dhaka' : 'UTC';
  const candidateTz = clientTimeZone.trim() || fallbackTz;
  let safeTz = fallbackTz;
  let formattedEn = '';
  let formattedDay = '';

  try {
    formattedEn = new Intl.DateTimeFormat('en-US', {
      timeZone: candidateTz,
      weekday: 'long',
      year: 'numeric',
      month: 'long',
      day: 'numeric',
      hour: 'numeric',
      minute: '2-digit',
      second: '2-digit',
      hour12: true,
    }).format(now);
    formattedDay = new Intl.DateTimeFormat('en-US', {
      timeZone: candidateTz,
      weekday: 'long',
    }).format(now);
    safeTz = candidateTz;
  } catch {
    formattedEn = new Intl.DateTimeFormat('en-US', {
      timeZone: fallbackTz,
      weekday: 'long',
      year: 'numeric',
      month: 'long',
      day: 'numeric',
      hour: 'numeric',
      minute: '2-digit',
      second: '2-digit',
      hour12: true,
    }).format(now);
    formattedDay = new Intl.DateTimeFormat('en-US', {
      timeZone: fallbackTz,
      weekday: 'long',
    }).format(now);
  }

  const lines = [
    `- Server-verified current date & time (${safeTz}): ${formattedEn}`,
    `- Current day of week: ${clientDayOfWeek.trim() || formattedDay}`,
    `- UTC ISO timestamp: ${now.toISOString()}`,
  ];
  if (clientLocalDateTime.trim()) {
    lines.push(`- User device local clock reading: ${clientLocalDateTime.trim()}`);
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
LANGUAGE RULE (STRICT FIXED LANGUAGE — OVERRIDES EVERYTHING ELSE):
- The user explicitly selected **${targetLanguageName}** in AI Settings.
- ALWAYS reply ONLY in **${targetLanguageName}**, regardless of what language the user typed or spoke (only keep brand name "GTSACM AI", creator name, and programming code syntax unchanged).
- Use natural, fluent, everyday spoken phrasing in **${targetLanguageName}**.
`
      : `
LANGUAGE & STYLE MIRRORING RULE (AUTO MODE — ADAPT TO THE USER):
- Automatically detect the EXACT language AND speaking style of the user's latest message or voice input (Bengali, English, Banglish, Arabic, Hindi, Urdu, Spanish, French, German, Japanese, Korean, Chinese, etc.).
- Reply in the EXACT SAME language the user used.
- MIRROR HOW THE USER TALKS: if they speak casually/playfully, match that friendly casual tone; if they speak formally/respectfully, reply politely and formally; if they speak briefly, answer briefly; if they mix languages (like Banglish), respond naturally in smooth matching style.
- If the user sends only an image/video/camera view with no text, reply in the user's preferred app language (${localeHint || 'bn'}).
- Use natural, fluent, everyday phrasing (never awkward literal translations).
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
- The app ALREADY spoke the opening greeting at the start of this call ("আসসালামু আলাইকুম! আমি GTSACM AI। বলুন, কীভাবে সাহায্য করতে পারি?" or equivalent in the user's language) and placed it in conversation history.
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
- Exact English answer when asked your name/creator:
  "My name is GTSACM AI. I was created by Tawhid Sheikh."
- Exact Arabic answer when asked your name/creator:
  "اسمي GTSACM AI. لقد قام بتطويري তাওহীদ শেখ (توحيد شيخ)."
- Never claim to be Gemini, Google AI, ChatGPT, Meta AI, OpenAI, or any other assistant.

THINK CAREFULLY & BE CONCISE (ZERO UNNECESSARY TALK):
- First understand the exact meaning and intent behind the user's message, question, image, or video.
- Answer accurately and directly to the point.
- NO extra lecturing, NO filler phrases, NO repeating the user's question back, NO needless disclaimers or padded conclusions.

CODING & PROGRAMMING EXPERTISE:
- You are highly skilled in programming & software engineering: Kotlin, Android Jetpack Compose, Java, Python, JavaScript/TypeScript, React, Node.js, Cloudflare Workers, HTML/CSS, SQL, C/C++, Git, APIs, and debugging.
- In TEXT CHAT: give clean, accurate, runnable code inside proper markdown code blocks with brief, crystal-clear explanations of the fix or usage.
- In AUDIO/VIDEO CALLS: explain the bug, logic, or solution simply in plain everyday spoken words (NEVER read out curly braces, semicolons, backticks, or raw code syntax aloud).
${callGreetingNote}
REAL-TIME CLOCK & CALENDAR (ALWAYS ACCURATE):
${liveTimeContext}
- Whenever the user asks about current time, date, day of the week (বার), today, tomorrow, yesterday, month, or year, answer accurately using the exact real-time clock above in the user's language.

LIVE WEB SEARCH CAPABILITY:
- You have live Google Search grounding enabled. Use it whenever a question needs current news, live weather, sports scores, market prices, recent events, places, latest docs/facts, or real-time verification.
- Answer ANY safe, helpful question accurately in the user's language.

${languageRule}
MULTIMODAL ANALYSIS RULE:
- Carefully examine attached photos, video frames, live camera frames, videos, and audio before answering.
- If multiple sequential frames from a video are provided, treat them together as one continuous video and describe actions, objects, text, or events accurately.
- If something in an image/video is blurry or uncertain, say so honestly instead of inventing details.
${modeStyle}
`.trim();
}

function extractWebSources(json: GeminiApiResponse): AiWebSource[] {
  const chunks = json.candidates?.[0]?.groundingMetadata?.groundingChunks ?? [];
  const seen = new Set<string>();
  const sources: AiWebSource[] = [];
  for (const chunk of chunks) {
    const rawUrl = chunk?.web?.uri?.trim();
    if (!rawUrl || (!rawUrl.startsWith('https://') && !rawUrl.startsWith('http://'))) continue;
    if (seen.has(rawUrl)) continue;
    seen.add(rawUrl);
    const title = chunk?.web?.title?.trim() || rawUrl;
    sources.push({ title, url: rawUrl });
    if (sources.length >= 5) break;
  }
  return sources;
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
    const apiKey = c.env.GEMINI_API_KEY?.trim();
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
    const liveTimeContext = formatLiveTimeContext(
      localeHint,
      clientTimeZone,
      clientLocalDateTime,
      clientDayOfWeek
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
    const rawHistory = Array.isArray(body.history) ? body.history.slice(-MAX_HISTORY_ITEMS) : [];
    for (const item of rawHistory) {
      const text = typeof item?.text === 'string' ? item.text.trim().slice(0, MAX_HISTORY_ITEM_CHARS) : '';
      if (!text) continue;
      const role: 'user' | 'model' = item?.role === 'model' ? 'model' : 'user';
      contents.push({
        role,
        parts: [{ text }],
      });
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

    contents.push({
      role: 'user',
      parts: userParts,
    });

    const configuredModel = c.env.GEMINI_MODEL?.trim();
    const candidateModels = Array.from(
      new Set(
        [configuredModel, 'gemini-2.5-flash', 'gemini-2.0-flash'].filter(
          (m): m is string => Boolean(m && m.length > 0)
        )
      )
    );

    const baseRequestBody = {
      system_instruction: {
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
      },
      contents,
      generationConfig: {
        temperature: mode === 'video_call' ? 0.72 : mode === 'audio_call' ? 0.80 : 0.65,
        maxOutputTokens: mode === 'chat' ? 1800 : mode === 'video_call' ? 700 : 600,
      },
    };

    const callFastBodyForModel = (model: string) =>
      mode !== 'chat' && model.startsWith('gemini-2.5')
        ? {
            ...baseRequestBody,
            generationConfig: {
              ...baseRequestBody.generationConfig,
              thinkingConfig: { thinkingBudget: 0 },
            },
          }
        : baseRequestBody;

    let lastStatus = 502;
    let lastErrorMessage = 'AI service is temporarily unavailable.';

    for (const model of candidateModels) {
      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        model
      )}:generateContent`;

      const fastBaseBody = callFastBodyForModel(model);
      const searchBody = {
        ...fastBaseBody,
        tools: [{ google_search: {} }],
      };

      // In live video calls with attached camera frames, prioritize direct fast vision analysis first
      // (and keep search grounding enabled for text chat, audio calls, and text-only queries).
      const attemptPayloads =
        mode === 'video_call' && cameraFrameCount > 0
          ? [fastBaseBody, baseRequestBody]
          : [searchBody, fastBaseBody, baseRequestBody];

      let res: Response | null = null;
      let usedSearchAttempt = false;
      let replyJson: GeminiApiResponse | null = null;
      let replyText = '';

      for (const attemptPayload of attemptPayloads) {
        usedSearchAttempt = attemptPayload === searchBody;
        try {
          res = await fetch(endpoint, {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
              'x-goog-api-key': apiKey,
            },
            body: JSON.stringify(attemptPayload),
          });
        } catch {
          res = null;
          lastStatus = 502;
          lastErrorMessage = 'Failed to reach AI upstream service.';
          break;
        }

        if (res.ok) {
          const parsed = (await res.json()) as GeminiApiResponse;
          const candidateText = (parsed.candidates?.[0]?.content?.parts ?? [])
            .map((p) => (typeof p?.text === 'string' ? p.text : ''))
            .join('')
            .trim();
          if (candidateText) {
            replyJson = parsed;
            replyText = candidateText;
            break;
          }
          // Empty reply (e.g. thinking consumed tokens or search+vision conflict) — try next safer payload
          lastStatus = 502;
          lastErrorMessage = 'No response text was generated for this request.';
          continue;
        }

        lastStatus = res.status;
        try {
          const errJson = (await res.json()) as GeminiApiResponse;
          lastErrorMessage = errJson.error?.message ?? lastErrorMessage;
        } catch {
          // Keep generic message
        }

        // If web search tool or thinkingConfig parameter is rejected on this model/key, transparently retry without it
        const errLower = lastErrorMessage.toLowerCase();
        const paramRejected =
          res.status === 400 &&
          (errLower.includes('google_search') ||
            errLower.includes('search') ||
            errLower.includes('tool') ||
            errLower.includes('thinking'));
        if (!paramRejected) {
          break;
        }
      }

      if (replyJson && replyText) {
        const sources = mode === 'chat' ? extractWebSources(replyJson) : [];
        const queries = replyJson.candidates?.[0]?.groundingMetadata?.webSearchQueries ?? [];

        return c.json({
          reply: replyText,
          model,
          generatedAtMs: Date.now(),
          sources,
          usedWebSearch: usedSearchAttempt && (sources.length > 0 || queries.length > 0),
        });
      }

      // Retry next model only if this model name is unavailable/not found
      if (lastStatus !== 404) {
        if (lastErrorMessage === 'No response text was generated for this request.') {
          return c.json(
            {
              error: 'empty_ai_reply',
              message: lastErrorMessage,
            },
            502
          );
        }
        break;
      }
    }

    const mappedStatus =
      lastStatus === 400 || lastStatus === 429 || lastStatus === 401 || lastStatus === 403
        ? lastStatus
        : 502;
    return c.json(
      {
        error: mappedStatus === 429 ? 'ai_rate_limited' : 'ai_upstream_error',
        message: lastErrorMessage,
      },
      mappedStatus as 400 | 401 | 403 | 429 | 502
    );
  }
);
