import { Hono } from 'hono';
import { Env } from '../../config/env';
import { AppVariables, authMiddleware } from '../../middleware/auth';
import {
  isBlockedText,
  isSafeCategory,
  isSafeExternalImageUrl,
  isSafeWallpaperItem,
  RawNexWallWallpaper,
} from './wallpapers.filter';

const NEXWALL_BASE = 'https://nexwall.kodnextech.com/api/developer/v1';
const CATEGORIES_TTL_SECONDS = 12 * 60 * 60; // 12 hours — protects Free tier 100 req/day quota
const FEED_TTL_SECONDS = 2 * 60 * 60; // 2 hours
const SEARCH_TTL_SECONDS = 30 * 60; // 30 minutes

export interface SafeWallpaperCategory {
  id: string;
  name: string;
  slug: string;
  wallpaperCount: number;
  coverImageUrl: string | null;
}

export interface SafeWallpaperItem {
  id: string;
  categoryId: string;
  title: string;
  imageUrl: string;
  thumbnailUrl: string;
  resolution: string;
}

interface CategoriesCacheEntry {
  expiresAtMs: number;
  categories: SafeWallpaperCategory[];
}

interface FeedCacheEntry {
  expiresAtMs: number;
  payload: unknown;
}

// Per-isolate fast in-memory cache layered behind Cloudflare Cache API
let memoryCategoriesCache: CategoriesCacheEntry | null = null;
let inFlightCategoriesPromise: Promise<{
  ok: boolean;
  status: number;
  categories: SafeWallpaperCategory[];
}> | null = null;
const memoryFeedCache = new Map<string, FeedCacheEntry>();
const MAX_FEED_CACHE_ENTRIES = 60;

function trimFeedCache(): void {
  if (memoryFeedCache.size <= MAX_FEED_CACHE_ENTRIES) return;
  const now = Date.now();
  for (const [k, v] of memoryFeedCache.entries()) {
    if (v.expiresAtMs <= now) memoryFeedCache.delete(k);
  }
  while (memoryFeedCache.size > MAX_FEED_CACHE_ENTRIES) {
    const oldest = memoryFeedCache.keys().next().value;
    if (oldest === undefined) break;
    memoryFeedCache.delete(oldest);
  }
}

async function fetchEdgeCachedJson(
  cacheKeyUrl: string,
  ttlSeconds: number,
  loader: () => Promise<{ ok: boolean; status: number; data: unknown }>
): Promise<{ ok: boolean; status: number; data: unknown }> {
  const cache = typeof caches !== 'undefined' ? caches.default : null;
  const cacheReq = new Request(cacheKeyUrl, { method: 'GET' });
  if (cache) {
    const cached = await cache.match(cacheReq);
    if (cached) {
      try {
        return { ok: true, status: 200, data: await cached.json() };
      } catch {
        // fall through to reload
      }
    }
  }
  const result = await loader();
  if (result.ok && cache) {
    const resp = new Response(JSON.stringify(result.data), {
      status: 200,
      headers: {
        'Content-Type': 'application/json',
        'Cache-Control': `public, max-age=${ttlSeconds}`,
      },
    });
    await cache.put(cacheReq, resp).catch(() => undefined);
  }
  return result;
}

async function loadSafeCategories(apiKey: string): Promise<{
  ok: boolean;
  status: number;
  categories: SafeWallpaperCategory[];
}> {
  const now = Date.now();
  if (memoryCategoriesCache && memoryCategoriesCache.expiresAtMs > now) {
    return { ok: true, status: 200, categories: memoryCategoriesCache.categories };
  }
  if (inFlightCategoriesPromise) {
    return inFlightCategoriesPromise;
  }

  const promise = (async () => {
    const res = await fetchEdgeCachedJson(
      'https://cache.internal/nexwall/v1/categories/safe-v3',
      CATEGORIES_TTL_SECONDS,
      async () => {
        const upstream = await fetch(`${NEXWALL_BASE}/categories`, {
          method: 'GET',
          headers: {
            Authorization: `Bearer ${apiKey}`,
            Accept: 'application/json',
          },
        });
        if (!upstream.ok) {
          return { ok: false, status: upstream.status, data: null };
        }
        const raw = (await upstream.json()) as {
          data?: Array<{
            id?: string | number;
            name?: string;
            slug?: string;
            wallpaper_count?: number;
            cover_image_url?: string;
          }>;
        };
        const items = Array.isArray(raw?.data) ? raw.data : [];
        const filtered: SafeWallpaperCategory[] = [];
        for (const cat of items) {
          const id = cat?.id != null ? String(cat.id).trim() : '';
          const name = typeof cat?.name === 'string' ? cat.name.trim() : '';
          const slug = typeof cat?.slug === 'string' ? cat.slug.trim() : '';
          if (!id || !name) continue;
          if (!isSafeCategory(name, slug)) continue;
          const rawCover =
            typeof cat.cover_image_url === 'string' && isSafeExternalImageUrl(cat.cover_image_url)
              ? cat.cover_image_url
              : null;
          let cover: string | null = rawCover;
          if (cover) {
            try {
              if (isBlockedText(new URL(cover).pathname)) cover = null;
            } catch {
              cover = null;
            }
          }
          filtered.push({
            id,
            name,
            slug,
            wallpaperCount: typeof cat.wallpaper_count === 'number' ? cat.wallpaper_count : 0,
            coverImageUrl: cover,
          });
        }
        return { ok: true, status: 200, data: filtered };
      }
    );

    if (!res.ok || !Array.isArray(res.data)) {
      return { ok: false, status: res.status || 502, categories: [] };
    }

    const categories = res.data as SafeWallpaperCategory[];
    memoryCategoriesCache = {
      expiresAtMs: Date.now() + CATEGORIES_TTL_SECONDS * 1000,
      categories,
    };
    return { ok: true, status: 200, categories };
  })();

  inFlightCategoriesPromise = promise;
  try {
    return await promise;
  } finally {
    if (inFlightCategoriesPromise === promise) {
      inFlightCategoriesPromise = null;
    }
  }
}

export const wallpapersRoutes = new Hono<{ Bindings: Env; Variables: AppVariables }>();

wallpapersRoutes.get('/categories', authMiddleware, async (c) => {
  const apiKey = c.env.NEXWALL_API_KEY?.trim();
  if (!apiKey) {
    return c.json({
      configured: false,
      categories: [],
      message: 'NEXWALL_API_KEY not configured yet.',
    });
  }

  const result = await loadSafeCategories(apiKey);
  if (!result.ok) {
    return c.json(
      {
        configured: true,
        categories: [],
        rateLimited: result.status === 429,
        message:
          result.status === 429
            ? 'Daily wallpaper API limit reached. Please try again later.'
            : 'Could not load categories right now.',
      },
      200
    );
  }

  c.header('Cache-Control', 'private, max-age=3600');
  return c.json({
    configured: true,
    categories: result.categories,
  });
});

wallpapersRoutes.get('/', authMiddleware, async (c) => {
  const apiKey = c.env.NEXWALL_API_KEY?.trim();
  if (!apiKey) {
    return c.json({
      configured: false,
      items: [],
      currentPage: 1,
      lastPage: 1,
      total: 0,
      remainingRequestsToday: null,
    });
  }

  const categoryIdParam = (c.req.query('categoryId') ?? '').trim();
  const searchParam = (c.req.query('search') ?? '').trim().slice(0, 80);
  const pageRaw = Number.parseInt(c.req.query('page') ?? '1', 10);
  const perPageRaw = Number.parseInt(c.req.query('perPage') ?? '20', 10);
  const sortRaw = (c.req.query('sort') ?? 'popular').trim().toLowerCase();

  const page = Number.isFinite(pageRaw) ? Math.min(Math.max(pageRaw, 1), 50) : 1;
  const perPage = Number.isFinite(perPageRaw) ? Math.min(Math.max(perPageRaw, 1), 20) : 20;
  const sort = sortRaw === 'newest' || sortRaw === 'oldest' ? sortRaw : 'popular';

  // Block prohibited search queries immediately without burning a NexWall API call
  if (searchParam && isBlockedText(searchParam)) {
    return c.json({
      configured: true,
      blocked: true,
      items: [],
      currentPage: page,
      lastPage: page,
      total: 0,
      remainingRequestsToday: null,
    });
  }

  // Ensure safe categories allow-list is loaded before serving any feed
  const catRes = await loadSafeCategories(apiKey);
  if (!catRes.ok) {
    return c.json({
      configured: true,
      items: [],
      currentPage: page,
      lastPage: page,
      total: 0,
      rateLimited: catRes.status === 429,
      remainingRequestsToday: null,
    });
  }

  const safeCategoryIds = new Set(catRes.categories.map((cat) => cat.id));
  const safeCategoryNamesById = new Map(catRes.categories.map((cat) => [cat.id, cat.name]));

  // Validate requested categoryId against the safe allow-list
  if (categoryIdParam) {
    if (!/^[a-zA-Z0-9_-]{1,64}$/.test(categoryIdParam) || !safeCategoryIds.has(categoryIdParam)) {
      return c.json({
        configured: true,
        blocked: true,
        items: [],
        currentPage: page,
        lastPage: page,
        total: 0,
        remainingRequestsToday: null,
      });
    }
  }

  const cacheKeyParts = new URLSearchParams({
    cat: categoryIdParam || 'all',
    q: searchParam.toLowerCase(),
    p: String(page),
    pp: String(perPage),
    s: sort,
  });
  const cacheKeyUrl = `https://cache.internal/nexwall/v1/wallpapers/safe-v3?${cacheKeyParts.toString()}`;
  const now = Date.now();
  const memHit = memoryFeedCache.get(cacheKeyUrl);
  if (memHit && memHit.expiresAtMs > now) {
    c.header('Cache-Control', 'private, max-age=1800');
    return c.json(memHit.payload);
  }

  const ttlSeconds = searchParam ? SEARCH_TTL_SECONDS : FEED_TTL_SECONDS;
  const upstreamParams = new URLSearchParams({
    page: String(page),
    per_page: String(perPage),
    sort,
    type: 'image',
  });
  if (categoryIdParam) {
    upstreamParams.set('category_id', categoryIdParam);
  }
  if (searchParam.length >= 2) {
    upstreamParams.set('search', searchParam);
  }

  const res = await fetchEdgeCachedJson(cacheKeyUrl, ttlSeconds, async () => {
    const upstream = await fetch(`${NEXWALL_BASE}/wallpapers?${upstreamParams.toString()}`, {
      method: 'GET',
      headers: {
        Authorization: `Bearer ${apiKey}`,
        Accept: 'application/json',
      },
    });
    if (!upstream.ok) {
      return { ok: false, status: upstream.status, data: null };
    }
    const raw = (await upstream.json()) as {
      data?: RawNexWallWallpaper[];
      current_page?: number;
      last_page?: number;
      total?: number;
      remaining_requests_today?: number;
    };
    const rawItems = Array.isArray(raw?.data) ? raw.data : [];
    const safeItems: SafeWallpaperItem[] = [];
    for (const item of rawItems) {
      if (!isSafeWallpaperItem(item, safeCategoryIds, safeCategoryNamesById)) continue;
      const id = item.id != null ? String(item.id).trim() : '';
      const catId = item.category_id != null ? String(item.category_id).trim() : '';
      if (!id) continue;
      // Ensure selected category only shows wallpapers that actually belong to that category
      if (categoryIdParam && catId !== categoryIdParam) continue;
      const imageUrl = String(item.image_url);
      const thumbnailUrl =
        typeof item.thumbnail_url === 'string' && isSafeExternalImageUrl(item.thumbnail_url)
          ? item.thumbnail_url
          : imageUrl;
      const categoryName = safeCategoryNamesById.get(catId) ?? '';
      const rawTitle = (typeof item.title === 'string' && item.title.trim()) ||
        (typeof item.name === 'string' && item.name.trim()) ||
        categoryName ||
        'Wallpaper';
      safeItems.push({
        id: `nw:${id}`,
        categoryId: catId,
        title: rawTitle.slice(0, 80),
        imageUrl,
        thumbnailUrl,
        resolution: typeof item.resolution === 'string' ? item.resolution : '',
      });
    }

    const payload = {
      configured: true,
      items: safeItems,
      currentPage: typeof raw?.current_page === 'number' ? raw.current_page : page,
      lastPage: typeof raw?.last_page === 'number' ? raw.last_page : page,
      total: typeof raw?.total === 'number' ? raw.total : safeItems.length,
      remainingRequestsToday:
        typeof raw?.remaining_requests_today === 'number' ? raw.remaining_requests_today : null,
    };
    return { ok: true, status: 200, data: payload };
  });

  if (!res.ok || !res.data) {
    return c.json(
      {
        configured: true,
        items: [],
        currentPage: page,
        lastPage: page,
        total: 0,
        rateLimited: res.status === 429,
        remainingRequestsToday: null,
      },
      200
    );
  }

  trimFeedCache();
  memoryFeedCache.set(cacheKeyUrl, {
    expiresAtMs: now + ttlSeconds * 1000,
    payload: res.data,
  });

  c.header('Cache-Control', 'private, max-age=1800');
  return c.json(res.data);
});
