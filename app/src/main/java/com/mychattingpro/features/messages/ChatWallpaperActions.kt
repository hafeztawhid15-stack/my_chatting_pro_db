package com.mychattingpro.features.messages

import android.app.WallpaperManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class SystemWallpaperTarget {
    HOME,
    LOCK
}

enum class WallpaperExportTarget {
    GALLERY,
    DOWNLOADS
}

/**
 * Client-side mirror of the backend wallpaper content filter so blocked deity/religious
 * queries are rejected immediately on the device without spending API quota, and every
 * category/wallpaper item is double-checked before display.
 */
object ChatWallpaperSafetyFilter {
    private val blockedPhrases = listOf(
        "hindu", "hinduism", "hanuman", "hanumanji", "bajrang", "bajrangbali",
        "pawanputra", "maruti", "anjaneya", "sankatmochan", "mahaveer", "kesari",
        "shiva", "shivji", "shankar", "mahadev", "mahakal", "bholenath", "bhole",
        "shambhu", "nataraj", "nataraja", "rudra", "shivling", "lingam", "trishul",
        "damru", "nilkanth", "neelkanth", "kailash", "parameshwar", "paramatma",
        "krishna", "krishnaji", "radha", "kanha", "govind", "govinda", "gopal",
        "murlidhar", "radhakrishna", "radhe", "shyam", "khatu", "khatushyam",
        "vrindavan", "mathura", "dwarka", "iskcon", "hare krishna", "hare rama",
        "rama", "ramji", "sita", "raghunath", "ayodhya", "ramayan", "ramayana",
        "mahabharat", "mahabharata", "ganesh", "ganesha", "ganeshji", "ganpati",
        "bappa", "vinayak", "lambodar", "gajanana", "durga", "durgaji", "navdurga",
        "kali", "kaliji", "mahakali", "bhawani", "ambe", "amba", "chamunda",
        "lakshmi", "lakshmiji", "laxmi", "saraswati", "parvati", "gauri", "vishnu",
        "narayan", "narayana", "brahma", "kartikeya", "murugan", "ayyappa",
        "venkateswara", "venkatesh", "balaji", "jagannath", "tirupati", "shirdi",
        "saibaba", "sai baba", "vaishno", "narasimha", "bhairav", "bhairava",
        "bhairavi", "santoshi", "meenakshi", "sudarshan",
        "devi", "devta", "devotional", "bhakti", "bhagwan", "bhagwat", "ishwar",
        "prabhu", "deity", "deities", "goddess", "mythology", "mythological",
        "temple", "mandir", "puja", "pooja", "pujari", "aarti", "arti", "mantra",
        "shloka", "stotra", "chalisa", "bhajan", "kirtan", "satsang", "prasad",
        "swastik", "swastika", "tilak", "rudraksha", "yantra", "sanatan", "sanatana",
        "dharma", "hindutva", "spiritual", "spirituality", "religion", "religious",
        "sacred", "divine", "worship", "prayer", "praying", "idol", "statue",
        "diwali", "deepavali", "navratri", "shivratri", "mahashivratri", "janmashtami",
        "ganeshchaturthi", "dussehra", "vijayadashami", "sawan", "shravan", "kumbh",
        "kedarnath", "badrinath", "varanasi", "kashi", "haridwar", "rishikesh",
        "somnath", "rameshwaram", "ujjain", "pashupatinath", "chhath",
        "buddha", "buddhism", "buddhist", "jesus", "christ", "christian", "christianity",
        "church", "crucifix", "virgin mary", "mother mary", "allah", "allahu", "quran",
        "kaaba", "mecca", "medina", "mosque", "masjid", "namaz", "ramadan",
        "gurudwara", "waheguru", "nanak", "jain", "tirthankar", "saint", "monk",
        "priest", "cathedral", "bible", "gospel", "rosary", "tarot", "zodiac",
        "astrology", "horoscope", "occult", "satan", "satanic", "demon", "devil",
        "witch", "witchcraft", "nsfw", "nude", "nudity", "naked", "erotic", "lingerie",
        "bikini", "sexy", "waifu", "hentai", "ecchi", "playboy", "sensual", "swimsuit",
        // Bengali terms
        "হনুমান", "শিব", "মহাদেব", "ভোলে", "রাম", "সীতা", "কৃষ্ণ", "রাধা",
        "গণেশ", "দুর্গা", "কালী", "লক্ষ্মী", "সরস্বতী", "বিষ্ণু", "ব্রহ্মা", "ভগবান",
        "দেবতা", "দেবী", "দেবদেবী", "মন্দির", "পূজা", "পূজো", "আরতি", "মন্ত্র", "ধর্ম", "ধর্মীয়",
        "christmas", "xmas", "santa", "easter", "nativity", "krismas"
    )

    private val blockedShortWords = listOf(
        "om", "aum", "shiv", "shiva", "ram", "rama", "sita", "god", "gods", "goddess",
        "kali", "sai", "mata", "maa", "baba", "puja", "pooja", "holy", "zen", "cross",
        "angel", "angels", "shani", "surya", "indra", "agni", "nandi", "yama", "diya",
        "shankh", "chakra", "guru", "swami", "sadhu", "brahman", "sex", "porn", "holi"
    ).map { Regex("\\b$it\\b", RegexOption.IGNORE_CASE) }

    private val blockedPhraseRegexes = blockedPhrases.map { phrase ->
        val isAscii = phrase.all { it.code < 128 }
        if (isAscii) {
            val escaped = Regex.escape(phrase).replace("\\ ", "[\\s\\-_]+")
            Regex("(?:^|[^a-z0-9])$escaped(?:$|[^a-z0-9])", RegexOption.IGNORE_CASE)
        } else {
            Regex(Regex.escape(phrase))
        }
    }

    private val bengaliToEnglishTerms = listOf(
        "প্রাকৃতিক" to "nature",
        "প্রকৃতির" to "nature",
        "প্রকৃতি" to "nature",
        "মোটরসাইকেল" to "motorcycle",
        "জলপ্রপাত" to "waterfall",
        "সমুদ্রতট" to "beach",
        "সূর্যাস্ত" to "sunset",
        "সূর্যোদয়" to "sunrise",
        "মরুভূমি" to "desert",
        "অ্যামোলেড" to "amoled",
        "গ্র্যাডিয়েন্ট" to "gradient",
        "টেকনোলজি" to "technology",
        "প্রযুক্তি" to "technology",
        "প্রজাপতি" to "butterfly",
        "ভিন্টেজ" to "vintage",
        "অ্যানিমে" to "anime",
        "এনিমে" to "anime",
        "কার্টুন" to "illustration",
        "অ্যাবস্ট্রাক্ট" to "abstract",
        "মিনিমাল" to "minimal",
        "গ্যালাক্সি" to "galaxy",
        "মহাকাশ" to "space",
        "নেচার" to "nature",
        "ফ্লাওয়ার" to "flower",
        "ফ্লাওয়ার" to "flower",
        "ডার্ক" to "dark",
        "ব্ল্যাক" to "black",
        "হোয়াইট" to "white",
        "হোয়াইট" to "white",
        "নিয়ন" to "neon",
        "নিয়ন" to "neon",
        "সাইবার" to "cyberpunk",
        "বিচ" to "beach",
        "টেক" to "tech",
        "রেট্রো" to "retro",
        "থ্রিডি" to "3d",
        "গাড়ির" to "car",
        "গাড়ির" to "car",
        "গাড়ি" to "car",
        "গাড়ি" to "car",
        "কার" to "car",
        "বাইকের" to "bike",
        "বাইক" to "bike",
        "ঘোড়ার" to "horse",
        "ঘোড়ার" to "horse",
        "ঘোড়া" to "horse",
        "ঘোড়া" to "horse",
        "পাহাড়ের" to "mountain",
        "পাহাড়ের" to "mountain",
        "পাহাড়" to "mountain",
        "পাহাড়" to "mountain",
        "পর্বত" to "mountain",
        "সমুদ্রের" to "ocean",
        "সমুদ্র" to "ocean",
        "সাগরের" to "ocean",
        "সাগর" to "ocean",
        "আকাশের" to "sky",
        "আকাশ" to "sky",
        "নদীর" to "river",
        "নদী" to "river",
        "ঝর্ণা" to "waterfall",
        "ঝরনা" to "waterfall",
        "ফুলের" to "flower",
        "ফুল" to "flower",
        "বাগান" to "garden",
        "গাছের" to "tree",
        "গাছ" to "tree",
        "জঙ্গল" to "forest",
        "বন" to "forest",
        "সূর্যের" to "sunset",
        "সূর্য" to "sunset",
        "চাঁদের" to "moon",
        "চাঁদ" to "moon",
        "তারার" to "stars",
        "তারা" to "stars",
        "নক্ষত্র" to "stars",
        "রাতের" to "night",
        "রাত" to "night",
        "বৃষ্টির" to "rain",
        "বৃষ্টি" to "rain",
        "মেঘের" to "clouds",
        "মেঘ" to "clouds",
        "তুষার" to "snow",
        "বরফের" to "snow",
        "বরফ" to "snow",
        "শহরের" to "city",
        "শহর" to "city",
        "পাখির" to "bird",
        "পাখি" to "bird",
        "বিড়ালের" to "cat",
        "বিড়ালের" to "cat",
        "বিড়াল" to "cat",
        "বিড়াল" to "cat",
        "কুকুরের" to "dog",
        "কুকুর" to "dog",
        "বাঘের" to "tiger",
        "বাঘ" to "tiger",
        "সিংহের" to "lion",
        "সিংহ" to "lion",
        "মাছ" to "fish",
        "প্রাণী" to "animal",
        "রাস্তা" to "road",
        "সড়ক" to "road",
        "সড়ক" to "road",
        "বিমান" to "airplane",
        "নৌকা" to "boat",
        "জাহাজ" to "ship",
        "কালো" to "dark",
        "সাদা" to "white",
        "সবুজ" to "green",
        "নীল" to "blue",
        "লাল" to "red",
        "হলুদ" to "yellow",
        "গোলাপি" to "pink",
        "বেগুনি" to "purple",
        "আলো" to "light",
        "কফি" to "coffee",
        "বই" to "books",
        "খেলা" to "sports",
        "ক্রিকেট" to "cricket",
        "ফুটবল" to "football",
        "পৃথিবী" to "earth",
        "গ্রহ" to "planet",
        "স্পেস" to "space",
        "ওয়ালপেপার" to "",
        "ওয়েলপেপার" to "",
        "wallpaper" to ""
    )

    fun isBlockedText(input: String?): Boolean {
        if (input.isNullOrBlank()) return false
        val normalized = input.lowercase().replace(Regex("[-_./]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (blockedShortWords.any { it.containsMatchIn(normalized) }) return true
        return blockedPhraseRegexes.any { it.containsMatchIn(normalized) }
    }

    /**
     * Converts common Bengali wallpaper terms to English equivalents for NexWall search
     * (only call AFTER checking [isBlockedText] on the raw user input).
     */
    fun normalizeSearchQuery(rawQuery: String): String {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return ""
        val hasNonAscii = trimmed.any { it.code > 127 }
        if (!hasNonAscii) return trimmed
        var mapped = trimmed
        for ((bn, en) in bengaliToEnglishTerms) {
            if (mapped.contains(bn)) {
                mapped = mapped.replace(bn, en)
            }
        }
        return mapped.replace(Regex("\\s+"), " ").trim()
    }
}

/**
 * Resolves built-in Canvas styles or downloaded/local photo wallpapers into crisp Bitmaps
 * so users can set them on Home Screen, Lock Screen, download to Gallery / App local storage, or share.
 */
object ChatWallpaperExporter {

    private fun safeFileName(title: String): String {
        val cleaned = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').take(36)
        return "MCP_${cleaned.ifBlank { "Wallpaper" }}_${System.currentTimeMillis()}"
    }

    suspend fun resolveBitmap(
        context: Context,
        okHttpClient: OkHttpClient,
        wallpaperId: String,
        imageUrl: String,
        title: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        val builtIn = ChatWallpaperCatalog.findById(wallpaperId)
        if (builtIn != null) {
            return@withContext renderBuiltInBitmap(builtIn)
        }
        val localFile = ChatWallpaperOfflineStore.findLocalFile(context, wallpaperId)
        if (localFile != null && localFile.exists() && localFile.length() > 1024L) {
            return@withContext decodeSafeBitmap(localFile)
        }
        if (wallpaperId.startsWith("nw:") && imageUrl.startsWith("https://")) {
            return@withContext fetchRemoteBitmapInMemory(okHttpClient, imageUrl)
        }
        null
    }

    private fun fetchRemoteBitmapInMemory(okHttpClient: OkHttpClient, imageUrl: String): Bitmap? {
        return runCatching {
            val req = okhttp3.Request.Builder().url(imageUrl).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val bytes = resp.body?.bytes() ?: return@runCatching null
                if (bytes.size < 1024) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val maxDim = 2400
                var sample = 1
                while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                    sample *= 2
                }
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
        }.getOrNull()
    }

    private fun decodeSafeBitmap(file: File): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = 2400
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }.getOrNull()
    }

    suspend fun setSystemWallpaper(
        context: Context,
        bitmap: Bitmap,
        target: SystemWallpaperTarget
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val manager = WallpaperManager.getInstance(context.applicationContext)
            val flag = when (target) {
                SystemWallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                SystemWallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
            }
            manager.setBitmap(bitmap, null, true, flag)
            true
        }.getOrDefault(false)
    }

    suspend fun saveBitmapToAppStorage(
        context: Context,
        bitmap: Bitmap,
        wallpaperId: String,
        imageUrl: String,
        title: String
    ): File? = withContext(Dispatchers.IO) {
        val storeId = when {
            wallpaperId.startsWith("nw:") || wallpaperId.startsWith("local:") -> wallpaperId
            else -> "local:builtin_$wallpaperId"
        }
        val cleanUrl = if (storeId.startsWith("nw:")) imageUrl else ""
        ChatWallpaperOfflineStore.saveBitmapOffline(
            context = context,
            wallpaperId = storeId,
            bitmap = bitmap,
            imageUrl = cleanUrl,
            title = title
        )
    }

    suspend fun shareBitmap(
        context: Context,
        bitmap: Bitmap,
        title: String,
        chooserTitle: String
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.applicationContext.cacheDir, "temp_media").apply { mkdirs() }
            val outFile = File(tempDir, "${safeFileName(title)}.jpg")
            FileOutputStream(outFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) return@runCatching false
                out.flush()
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context.applicationContext,
                "${context.packageName}.fileprovider",
                outFile
            )
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = android.content.Intent.createChooser(intent, chooserTitle).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            true
        }.getOrDefault(false)
    }

    suspend fun saveBitmap(
        context: Context,
        bitmap: Bitmap,
        title: String,
        target: WallpaperExportTarget
    ): Uri? = withContext(Dispatchers.IO) {
        val fileName = "${safeFileName(title)}.jpg"
        val appCtx = context.applicationContext
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val (collection, relPath) = when (target) {
                    WallpaperExportTarget.GALLERY ->
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to
                            "${Environment.DIRECTORY_PICTURES}/MY CHATTING PRO"
                    WallpaperExportTarget.DOWNLOADS ->
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI to
                            "${Environment.DIRECTORY_DOWNLOADS}/MY CHATTING PRO"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = appCtx.contentResolver.insert(collection, values) ?: return@runCatching null
                appCtx.contentResolver.openOutputStream(uri)?.use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)) {
                        appCtx.contentResolver.delete(uri, null, null)
                        return@runCatching null
                    }
                    out.flush()
                } ?: run {
                    appCtx.contentResolver.delete(uri, null, null)
                    return@runCatching null
                }
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                appCtx.contentResolver.update(uri, doneValues, null, null)
                uri
            } else {
                val baseDir = when (target) {
                    WallpaperExportTarget.GALLERY ->
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    WallpaperExportTarget.DOWNLOADS ->
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                }
                val folder = File(baseDir, "MY CHATTING PRO").apply { mkdirs() }
                val dest = File(folder, fileName)
                FileOutputStream(dest).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)) {
                        dest.delete()
                        return@runCatching null
                    }
                    out.flush()
                }
                android.media.MediaScannerConnection.scanFile(
                    appCtx,
                    arrayOf(dest.absolutePath),
                    arrayOf("image/jpeg"),
                    null
                )
                Uri.fromFile(dest)
            }
        }.getOrNull()
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun renderBuiltInBitmap(wp: ChatWallpaperOption, width: Int = 1080, height: Int = 2400): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)
        val maxDim = maxOf(w, h)
        val accent = wp.accent.toArgb()
        val secondary = wp.secondaryAccent.toArgb()

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(wp.baseStart.toArgb(), wp.baseMid.toArgb(), wp.baseEnd.toArgb()),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }

        when (wp.pattern) {
            WallpaperPattern.STARS -> {
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.78f, h * 0.2f, minDim * 0.65f,
                        withAlpha(accent, 0.22f), android.graphics.Color.TRANSPARENT,
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(w * 0.78f, h * 0.2f, minDim * 0.65f, glow)
                var seed = 17
                fun nextFloat(): Float {
                    seed = (seed * 1103515245 + 12345) and 0x7fffffff
                    return seed / 2147483647f
                }
                repeat(52) { idx ->
                    val x = nextFloat() * w
                    val y = nextFloat() * h
                    val r = 2f + nextFloat() * (if (idx % 7 == 0) 6f else 3.2f)
                    paint.color = withAlpha(if (idx % 3 == 0) accent else secondary, 0.18f + nextFloat() * 0.28f)
                    canvas.drawCircle(x, y, r, paint)
                }
            }
            WallpaperPattern.AURORA -> {
                listOf(
                    Triple(w * 0.2f to h * 0.18f, accent, 0.26f),
                    Triple(w * 0.85f to h * 0.42f, secondary, 0.24f),
                    Triple(w * 0.35f to h * 0.78f, accent, 0.20f)
                ).forEach { (pt, col, a) ->
                    paint.shader = RadialGradient(
                        pt.first, pt.second, maxDim * 0.52f,
                        withAlpha(col, a), android.graphics.Color.TRANSPARENT,
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(pt.first, pt.second, maxDim * 0.52f, paint)
                }
                paint.shader = null
                val path = Path().apply {
                    moveTo(-20f, h * 0.32f)
                    cubicTo(w * 0.28f, h * 0.16f, w * 0.65f, h * 0.48f, w + 20f, h * 0.28f)
                }
                stroke.color = withAlpha(accent, 0.16f)
                stroke.strokeWidth = minDim * 0.09f
                canvas.drawPath(path, stroke)
            }
            WallpaperPattern.WAVES -> {
                for (i in 0 until 6) {
                    val baseY = h * (0.14f + i * 0.15f)
                    val amp = h * (0.03f + (i % 2) * 0.018f)
                    val path = Path().apply {
                        moveTo(0f, baseY)
                        cubicTo(w * 0.25f, baseY - amp, w * 0.72f, baseY + amp, w, baseY - amp * 0.35f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    paint.color = withAlpha(if (i % 2 == 0) accent else secondary, 0.055f + i * 0.012f)
                    canvas.drawPath(path, paint)
                }
            }
            WallpaperPattern.MOUNTAINS -> {
                paint.color = withAlpha(secondary, 0.18f)
                canvas.drawCircle(w * 0.76f, h * 0.22f, minDim * 0.16f, paint)
                listOf(
                    Triple(0.60f, 0.42f, 0.09f),
                    Triple(0.72f, 0.56f, 0.13f),
                    Triple(0.84f, 0.68f, 0.18f)
                ).forEachIndexed { idx, (baseF, peakF, a) ->
                    val path = Path().apply {
                        moveTo(0f, h)
                        lineTo(0f, h * baseF)
                        lineTo(w * (0.24f + idx * 0.08f), h * peakF)
                        lineTo(w * (0.55f - idx * 0.05f), h * (baseF + 0.02f))
                        lineTo(w * (0.78f - idx * 0.06f), h * (peakF + 0.04f))
                        lineTo(w, h * baseF)
                        lineTo(w, h)
                        close()
                    }
                    paint.color = withAlpha(if (idx % 2 == 0) accent else secondary, a)
                    canvas.drawPath(path, paint)
                }
            }
            WallpaperPattern.DUNES -> {
                paint.color = withAlpha(secondary, 0.24f)
                canvas.drawCircle(w * 0.5f, h * 0.24f, minDim * 0.18f, paint)
                for (i in 0 until 5) {
                    val yStart = h * (0.40f + i * 0.12f)
                    val path = Path().apply {
                        moveTo(0f, yStart)
                        quadTo(w * (if (i % 2 == 0) 0.35f else 0.65f), yStart - h * 0.08f, w, yStart + h * 0.03f)
                        lineTo(w, h)
                        lineTo(0f, h)
                        close()
                    }
                    paint.color = withAlpha(if (i % 2 == 0) accent else secondary, 0.075f + i * 0.02f)
                    canvas.drawPath(path, paint)
                }
            }
            WallpaperPattern.BOKEH -> {
                listOf(
                    Triple(0.18f to 0.20f, 0.22f, accent),
                    Triple(0.78f to 0.16f, 0.16f, secondary),
                    Triple(0.62f to 0.46f, 0.26f, accent),
                    Triple(0.24f to 0.62f, 0.18f, secondary),
                    Triple(0.80f to 0.78f, 0.24f, accent),
                    Triple(0.38f to 0.88f, 0.14f, secondary)
                ).forEach { (pt, rf, col) ->
                    val cx = w * pt.first
                    val cy = h * pt.second
                    val r = minDim * rf
                    paint.color = withAlpha(col, 0.09f)
                    canvas.drawCircle(cx, cy, r, paint)
                    stroke.color = withAlpha(col, 0.15f)
                    stroke.strokeWidth = 3f
                    canvas.drawCircle(cx, cy, r * 0.92f, stroke)
                }
            }
            WallpaperPattern.DIAMONDS, WallpaperPattern.HEXAGONS -> {
                val r = minDim / 7.5f
                val dx = r * 1.75f
                val dy = r * 1.52f
                var row = 0
                var y = 0f
                stroke.strokeWidth = 2.6f
                while (y <= h + r) {
                    var x = if (row % 2 == 0) 0f else dx / 2f
                    while (x <= w + r) {
                        val hex = Path().apply {
                            val sides = if (wp.pattern == WallpaperPattern.DIAMONDS) 4 else 6
                            for (i in 0 until sides) {
                                val angle = (2.0 * PI / sides * i + PI / 6.0).toFloat()
                                val px = x + r * 0.72f * cos(angle)
                                val py = y + r * 0.72f * sin(angle)
                                if (i == 0) moveTo(px, py) else lineTo(px, py)
                            }
                            close()
                        }
                        stroke.color = withAlpha(if (row % 2 == 0) accent else secondary, 0.11f)
                        canvas.drawPath(hex, stroke)
                        x += dx
                    }
                    y += dy
                    row++
                }
            }
            WallpaperPattern.CIRCLES, WallpaperPattern.ARCS -> {
                stroke.strokeWidth = 3.2f
                listOf(0.18f, 0.32f, 0.48f, 0.66f).forEachIndexed { idx, frac ->
                    stroke.color = withAlpha(if (idx % 2 == 0) accent else secondary, 0.11f)
                    canvas.drawCircle(w * 0.82f, h * 0.18f, minDim * frac, stroke)
                    stroke.color = withAlpha(if (idx % 2 == 0) secondary else accent, 0.09f)
                    canvas.drawCircle(w * 0.15f, h * 0.84f, minDim * (frac * 0.85f), stroke)
                }
            }
            WallpaperPattern.DIAGONAL_SILK, WallpaperPattern.GRID -> {
                val step = minDim / 7f
                stroke.strokeWidth = 2.5f
                var x = -h
                var idx = 0
                while (x < w + h) {
                    stroke.color = withAlpha(if (idx % 2 == 0) accent else secondary, 0.09f)
                    canvas.drawLine(x, 0f, x + h * 0.65f, h, stroke)
                    x += step
                    idx++
                }
            }
            WallpaperPattern.BOTANICAL -> {
                listOf(
                    Triple(w * 0.14f to h * 0.2f, 32f, 0.16f),
                    Triple(w * 0.86f to h * 0.28f, -42f, 0.14f),
                    Triple(w * 0.2f to h * 0.68f, 48f, 0.13f),
                    Triple(w * 0.82f to h * 0.78f, -26f, 0.17f)
                ).forEachIndexed { idx, (pt, deg, a) ->
                    val lw = minDim * 0.24f
                    val lh = minDim * 0.48f
                    canvas.save()
                    canvas.rotate(deg, pt.first, pt.second)
                    val leaf = Path().apply {
                        moveTo(pt.first, pt.second - lh / 2f)
                        cubicTo(pt.first + lw, pt.second - lh * 0.2f, pt.first + lw, pt.second + lh * 0.2f, pt.first, pt.second + lh / 2f)
                        cubicTo(pt.first - lw, pt.second + lh * 0.2f, pt.first - lw, pt.second - lh * 0.2f, pt.first, pt.second - lh / 2f)
                        close()
                    }
                    paint.color = withAlpha(if (idx % 2 == 0) accent else secondary, a)
                    canvas.drawPath(leaf, paint)
                    canvas.restore()
                }
            }
            WallpaperPattern.DOTS -> {
                val step = minDim / 9f
                var row = 0
                var y = step / 2f
                while (y < h) {
                    var x = if (row % 2 == 0) step / 2f else step
                    while (x < w) {
                        paint.color = withAlpha(if ((row + (x / step).toInt()) % 2 == 0) accent else secondary, 0.16f)
                        canvas.drawCircle(x, y, if (row % 3 == 0) 6f else 4f, paint)
                        x += step
                    }
                    y += step
                    row++
                }
            }
            WallpaperPattern.PRISM -> {
                listOf(
                    Triple(0.16f to 0.22f, 0.24f, 18f),
                    Triple(0.84f to 0.34f, 0.28f, -24f),
                    Triple(0.32f to 0.72f, 0.22f, 38f),
                    Triple(0.76f to 0.80f, 0.20f, -15f)
                ).forEachIndexed { idx, (pt, sf, deg) ->
                    val cx = w * pt.first
                    val cy = h * pt.second
                    val side = minDim * sf
                    canvas.save()
                    canvas.rotate(deg, cx, cy)
                    val rect = RectF(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f)
                    paint.color = withAlpha(if (idx % 2 == 0) accent else secondary, 0.08f)
                    canvas.drawRoundRect(rect, side * 0.2f, side * 0.2f, paint)
                    stroke.color = withAlpha(if (idx % 2 == 0) secondary else accent, 0.14f)
                    stroke.strokeWidth = 3f
                    canvas.drawRoundRect(rect, side * 0.2f, side * 0.2f, stroke)
                    canvas.restore()
                }
            }
        }
        return bmp
    }
}
