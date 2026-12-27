export interface ApproxGeoLocation {
  city: string | null;
  country: string | null;
}

/**
 * Extracts coarse network city & country purely from Cloudflare edge metadata
 * (`request.cf` / `CF-IPCountry`). Never collects GPS coordinates or raw IPs.
 */
export function extractCloudflareApproxGeo(req: Request): ApproxGeoLocation {
  const cf = (
    req as Request & { cf?: { city?: unknown; region?: unknown; country?: unknown } }
  ).cf;
  const rawCity =
    typeof cf?.city === 'string' && cf.city.trim().length > 0
      ? cf.city
      : (req.headers.get('CF-IPCity') ?? '').trim().length > 0
        ? (req.headers.get('CF-IPCity') ?? '')
        : typeof cf?.region === 'string'
          ? cf.region
          : '';
  const cleanCity = rawCity
    .replace(/[\u0000-\u001F\u007F]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 80);

  const rawCountry =
    (typeof cf?.country === 'string' ? cf.country : req.headers.get('CF-IPCountry') ?? '')
      .trim()
      .toUpperCase();

  const cleanCountry =
    /^[A-Z]{2}$/.test(rawCountry) && rawCountry !== 'XX' && rawCountry !== 'T1'
      ? rawCountry
      : null;

  return {
    city: cleanCity.length > 0 ? cleanCity : null,
    country: cleanCountry,
  };
}
