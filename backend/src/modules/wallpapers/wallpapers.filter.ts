/**
 * Strict allow-list + block-list filter for NexWall wallpapers & categories.
 * Ensures only clean scenic, nature, vehicle, architecture, abstract, and everyday
 * wallpapers can appear while strictly blocking religious, deity, idol, temple,
 * devotional, occult, and adult content.
 */

const BLOCKED_PHRASES: string[] = [
  'hindu', 'hinduism', 'hanuman', 'bajrang', 'bajrangbali', 'pawanputra', 'maruti',
  'shiva', 'shankar', 'mahadev', 'mahakal', 'bholenath', 'nataraj', 'nataraja',
  'rudra', 'shivling', 'lingam', 'trishul', 'damru', 'nilkanth', 'neelkanth',
  'krishna', 'radha', 'kanha', 'govind', 'govinda', 'gopal', 'murlidhar',
  'radhakrishna', 'radhe', 'shyam', 'khatu', 'vrindavan', 'mathura', 'dwarka',
  'iskcon', 'rama', 'sita', 'raghunath', 'ayodhya', 'ramayan', 'ramayana',
  'mahabharat', 'mahabharata', 'ganesh', 'ganesha', 'ganpati', 'bappa', 'vinayak',
  'lambodar', 'gajanana', 'durga', 'kali', 'mahakali', 'bhawani', 'ambe', 'amba',
  'lakshmi', 'laxmi', 'saraswati', 'parvati', 'gauri', 'vishnu', 'narayan',
  'narayana', 'brahma', 'kartikeya', 'murugan', 'ayyappa', 'venkateswara',
  'venkatesh', 'balaji', 'jagannath', 'tirupati', 'shirdi', 'saibaba', 'vaishno',
  'devi', 'devta', 'devotional', 'bhakti', 'bhagwan', 'bhagwat', 'ishwar',
  'prabhu', 'deity', 'deities', 'goddess', 'mythology', 'mythological',
  'temple', 'mandir', 'puja', 'pooja', 'aarti', 'arti', 'mantra', 'shloka',
  'stotra', 'chalisa', 'swastik', 'swastika', 'tilak', 'rudraksha', 'yantra',
  'sanatan', 'sanatana', 'dharma', 'spiritual', 'spirituality', 'religion',
  'religious', 'sacred', 'divine', 'worship', 'prayer', 'praying', 'idol',
  'statue', 'diwali', 'deepavali', 'navratri', 'shivratri', 'mahashivratri',
  'janmashtami', 'ganeshchaturthi', 'dussehra', 'vijayadashami', 'sawan',
  'shravan', 'kumbh', 'kedarnath', 'badrinath', 'varanasi', 'kashi', 'haridwar',
  'rishikesh', 'somnath', 'rameshwaram', 'ujjain', 'pashupatinath', 'chhath',
  'buddha', 'buddhism', 'buddhist', 'jesus', 'christ', 'christian', 'christianity',
  'church', 'crucifix', 'virgin mary', 'saint', 'monk', 'priest', 'cathedral',
  'bible', 'gospel', 'rosary', 'tarot', 'zodiac', 'astrology', 'horoscope',
  'occult', 'satan', 'satanic', 'demon', 'devil', 'witch', 'witchcraft',
  'skull', 'horror', 'gore', 'bloody', 'violence', 'weapon',
  'nsfw', 'nude', 'nudity', 'naked', 'erotic', 'lingerie', 'bikini', 'sexy',
  'waifu', 'hentai', 'ecchi', 'adult only', 'playboy', 'sensual', 'glamour',
  'babes', 'hot girl', 'hot girls', 'model bikini', 'swimsuit',
  'hanumanji', 'shivji', 'ganeshji', 'krishnaji', 'ramji', 'durgaji', 'kaliji', 'lakshmiji',
  'anjaneya', 'sankatmochan', 'mahaveer', 'kesari', 'shambhu', 'bhole', 'kailash',
  'parameshwar', 'paramatma', 'hare krishna', 'hare rama', 'narasimha', 'narshima',
  'bhairav', 'bhairava', 'bhairavi', 'chamunda', 'navdurga', 'mahagauri', 'siddhidatri',
  'santoshi', 'kalka', 'sheetla', 'khatushyam', 'meenakshi', 'sudarshan', 'sai baba',
  'jesus christ', 'mother mary', 'allah', 'allahu', 'quran', 'kaaba', 'mecca', 'medina',
  'mosque', 'masjid', 'namaz', 'ramadan', 'gurudwara', 'waheguru', 'nanak', 'jain',
  'tirthankar', 'hindutva', 'pujari', 'bhajan', 'kirtan', 'satsang', 'prasad',
  'হনুমান', 'শিব', 'মহাদেব', 'ভোলে', 'রাম', 'সীতা', 'কৃষ্ণ', 'রাধা',
  'গণেশ', 'দুর্গা', 'কালী', 'লক্ষ্মী', 'সরস্বতী', 'বিষ্ণু', 'ব্রহ্মা', 'ভগবান',
  'দেবতা', 'দেবী', 'দেবদেবী', 'মন্দির', 'পূজা', 'পূজো', 'আরতি', 'মন্ত্র', 'ধর্ম', 'ধর্মীয়',
  'christmas', 'xmas', 'santa', 'easter', 'nativity', 'krismas', 'cristhmas'
];

// Short tokens matched strictly on word boundaries so normal words (e.g. panorama, program, room, freedom) stay allowed.
const BLOCKED_SHORT_WORDS: RegExp[] = [
  /\bom\b/i,
  /\baum\b/i,
  /\bshiv\b/i,
  /\bshiva\b/i,
  /\bram\b/i,
  /\brama\b/i,
  /\bsita\b/i,
  /\bgod\b/i,
  /\bgods\b/i,
  /\bgoddess\b/i,
  /\bkali\b/i,
  /\bsai\b/i,
  /\bmata\b/i,
  /\bmaa\b/i,
  /\bbaba\b/i,
  /\bpuja\b/i,
  /\bpooja\b/i,
  /\bholy\b/i,
  /\bzen\b/i,
  /\bcross\b/i,
  /\bangel\b/i,
  /\bangels\b/i,
  /\bshani\b/i,
  /\bsurya\b/i,
  /\bindra\b/i,
  /\bagni\b/i,
  /\bnandi\b/i,
  /\byama\b/i,
  /\bpujari\b/i,
  /\bhindu\b/i,
  /\bbhakti\b/i,
  /\bdiya\b/i,
  /\blotus\b/i,
  /\bconch\b/i,
  /\bshankh\b/i,
  /\bchakra\b/i,
  /\byoga\b/i,
  /\bmeditation\b/i,
  /\bmantra\b/i,
  /\bguru\b/i,
  /\bswami\b/i,
  /\bsadhu\b/i,
  /\bbrahman\b/i,
  /\bseksi\b/i,
  /\bsex\b/i,
  /\bporn\b/i,
  /\bbikini\b/i,
  /\bholi\b/i,
  /\bdiwali\b/i,
  /\bnavratri\b/i,
  /\baarti\b/i,
  /\bmandir\b/i,
  /\btemple\b/i
];

// Normalized word-boundary regexes for multi-char blocked phrases
const BLOCKED_PHRASE_REGEXES: RegExp[] = BLOCKED_PHRASES.map((phrase) => {
  const escaped = phrase.replace(/[.*+?^${}()|[\]\\]/g, '\\$&').replace(/\s+/g, '[\\s\\-_]+');
  return new RegExp(`(?:^|[^a-z0-9])${escaped}(?:$|[^a-z0-9])`, 'i');
});

// Strict allow-list for NexWall categories: only clean scenic/object/design categories pass.
const SAFE_CATEGORY_ALLOWLIST: RegExp =
  /\b(nature|landscape|scenery|scenic|forest|jungle|woods|mountain|mountains|hill|hills|peak|peaks|valley|ocean|sea|beach|coast|wave|waves|river|lake|waterfall|waterfalls|sky|cloud|clouds|sunset|sunrise|twilight|dusk|dawn|night|star|stars|starry|galaxy|nebula|space|cosmos|planet|moon|aurora|desert|dune|dunes|sand|rain|rainy|storm|snow|ice|winter|autumn|fall|spring|summer|flower|flowers|floral|botanical|plant|plants|tree|trees|leaf|leaves|garden|meadow|car|cars|vehicle|vehicles|auto|automotive|supercar|supercars|hypercar|sportscar|sports car|race|racing|bike|bikes|motorcycle|motorbike|bicycle|truck|airplane|aviation|ship|boat|yacht|train|road|highway|street|travel|adventure|city|cities|cityscape|urban|architecture|building|buildings|bridge|skyline|tower|abstract|minimal|minimalist|minimalism|gradient|gradients|geometric|geometry|texture|textures|pattern|patterns|dark|amoled|black|white|monochrome|pastel|aesthetic|color|colors|colorful|neon|cyber|cyberpunk|futuristic|tech|technology|sci-fi|scifi|3d|render|digital|illustration|art|painting|watercolor|vector|graphic|bokeh|light|lights|glow|fire|water|drop|drops|macro|wildlife|animal|animals|bird|birds|cat|cats|dog|dogs|horse|horses|pony|stallion|mustang|equestrian|fish|butterfly|marine|aquatic|coffee|tea|food|fruit|fruits|drink|book|books|library|vintage|retro|marble|wood|metal|glass|crystal|weather|earth|world|island|tropical|canyon|cave|harbor|port|lighthouse|sports)\b/i;

function normalizeText(value: string | null | undefined): string {
  if (!value) return '';
  return value
    .toLowerCase()
    .replace(/[-_./]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function isBlockedText(input: string | null | undefined): boolean {
  const normalized = normalizeText(input);
  if (!normalized) return false;
  for (const rx of BLOCKED_SHORT_WORDS) {
    if (rx.test(normalized)) return true;
  }
  for (const rx of BLOCKED_PHRASE_REGEXES) {
    if (rx.test(normalized)) return true;
  }
  return false;
}

export function isSafeCategory(name: string, slug: string): boolean {
  const combined = normalizeText(`${name} ${slug}`);
  if (!combined) return false;
  if (isBlockedText(combined)) return false;
  return SAFE_CATEGORY_ALLOWLIST.test(combined);
}

export interface RawNexWallWallpaper {
  id?: string | number;
  category_id?: string | number;
  title?: string;
  name?: string;
  image_url?: string;
  thumbnail_url?: string;
  resolution?: string;
  type?: string;
  tags?: unknown;
  category?: { id?: string | number; name?: string; slug?: string } | string;
}

export function isSafeExternalImageUrl(rawUrl: string | null | undefined): boolean {
  if (!rawUrl || rawUrl.length > 500) return false;
  let parsed: URL;
  try {
    parsed = new URL(rawUrl);
  } catch {
    return false;
  }
  if (parsed.protocol !== 'https:') return false;
  if (parsed.username || parsed.password) return false;
  const host = parsed.hostname.toLowerCase();
  if (!host || host === 'localhost' || host.endsWith('.local') || host.endsWith('.internal')) {
    return false;
  }
  // Reject IPv4 and IPv6 literals to guard against loopback/private metadata endpoints
  if (/^\d{1,3}(\.\d{1,3}){3}$/.test(host) || host.startsWith('[') || host.includes(':')) {
    return false;
  }
  return true;
}

export function isSafeWallpaperItem(
  item: RawNexWallWallpaper,
  safeCategoryIds: Set<string>,
  safeCategoryNamesById: Map<string, string>
): boolean {
  if (!item) return false;
  const type = typeof item.type === 'string' ? item.type.toLowerCase() : 'image';
  if (type !== 'image') return false;

  const nestedCatId =
    item.category && typeof item.category === 'object' && item.category.id != null
      ? String(item.category.id).trim()
      : '';
  const catId = (item.category_id != null ? String(item.category_id).trim() : '') || nestedCatId;
  if (safeCategoryIds.size > 0 && (!catId || !safeCategoryIds.has(catId))) {
    return false;
  }

  const imageUrl = typeof item.image_url === 'string' ? item.image_url : '';
  const thumbUrl = typeof item.thumbnail_url === 'string' ? item.thumbnail_url : imageUrl;
  if (!isSafeExternalImageUrl(imageUrl) || !isSafeExternalImageUrl(thumbUrl)) {
    return false;
  }

  const parts: string[] = [];
  if (typeof item.title === 'string') parts.push(item.title);
  if (typeof item.name === 'string') parts.push(item.name);
  if (catId && safeCategoryNamesById.has(catId)) {
    parts.push(safeCategoryNamesById.get(catId)!);
  }
  if (typeof item.category === 'string') {
    parts.push(item.category);
  } else if (item.category && typeof item.category === 'object') {
    if (typeof item.category.name === 'string') parts.push(item.category.name);
    if (typeof item.category.slug === 'string') parts.push(item.category.slug);
  }
  if (Array.isArray(item.tags)) {
    for (const t of item.tags) {
      if (typeof t === 'string') parts.push(t);
    }
  } else if (typeof item.tags === 'string') {
    parts.push(item.tags);
  }
  // Check URL path segments too (catches filenames like /hanuman-4k.jpg)
  try {
    parts.push(new URL(imageUrl).pathname);
  } catch {
    // already validated above
  }

  return !isBlockedText(parts.join(' '));
}

export function isValidNexWallWallpaperId(wallpaperId: string): boolean {
  return /^nw:[a-zA-Z0-9_-]{1,32}$/.test(wallpaperId);
}
