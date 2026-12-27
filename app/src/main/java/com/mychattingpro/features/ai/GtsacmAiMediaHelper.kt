package com.mychattingpro.features.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import com.mychattingpro.core.network.AiAttachmentDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
data class AiWebSource(
    val title: String,
    val url: String
)

@Serializable
data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val thumbnailPath: String? = null,
    val isVideo: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
    val sources: List<AiWebSource> = emptyList(),
    val deliveryStatus: String = "READ"
)

@Serializable
data class AiChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val messages: List<AiChatMessage> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val isCallSession: Boolean = false,
    val isVideoCall: Boolean = false
)

@Serializable
data class AiSessionsState(
    val activeSessionId: String? = null,
    val sessions: List<AiChatSession> = emptyList()
)

data class StagedAiMedia(
    val uri: Uri,
    val mimeType: String,
    val isVideo: Boolean
)

data class PreparedAiMedia(
    val attachments: List<AiAttachmentDto>,
    val thumbnailPath: String?,
    val isVideo: Boolean
)

object GtsacmAiMediaHelper {
    private const val SESSIONS_FILE = "gtsacm_ai_sessions.json"
    private const val LEGACY_HISTORY_FILE = "gtsacm_ai_history.json"
    private const val THUMBS_DIR = "gtsacm_ai_thumbs"
    private const val MAX_SESSIONS_SAVED = 50
    private const val MAX_MESSAGES_PER_SESSION = 80

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun loadSessionsState(context: Context): AiSessionsState = withContext(Dispatchers.IO) {
        val sessionsFile = File(context.filesDir, SESSIONS_FILE)
        if (sessionsFile.exists()) {
            val loaded = runCatching {
                val raw = sessionsFile.readText()
                if (raw.isBlank()) null else json.decodeFromString<AiSessionsState>(raw)
            }.getOrNull()
            if (loaded != null) {
                val sorted = loaded.sessions.sortedByDescending { it.updatedAtMs }
                val activeId = loaded.activeSessionId
                    ?.takeIf { id -> sorted.any { it.id == id } }
                    ?: sorted.firstOrNull()?.id
                return@withContext AiSessionsState(activeSessionId = activeId, sessions = sorted)
            }
        }

        // Seamless migration from legacy single-chat file if present
        val legacyFile = File(context.filesDir, LEGACY_HISTORY_FILE)
        if (legacyFile.exists()) {
            val legacyMessages = runCatching {
                val raw = legacyFile.readText()
                if (raw.isBlank()) emptyList() else json.decodeFromString<List<AiChatMessage>>(raw)
            }.getOrDefault(emptyList())
            if (legacyMessages.isNotEmpty()) {
                val firstUser = legacyMessages.firstOrNull { it.isUser }
                val autoTitle = buildSessionTitle(
                    text = firstUser?.text.orEmpty(),
                    isVideo = firstUser?.isVideo == true,
                    hasMedia = firstUser?.thumbnailPath != null
                )
                val migratedSession = AiChatSession(
                    title = autoTitle,
                    messages = legacyMessages.takeLast(MAX_MESSAGES_PER_SESSION),
                    createdAtMs = legacyMessages.firstOrNull()?.timestampMs ?: System.currentTimeMillis(),
                    updatedAtMs = legacyMessages.lastOrNull()?.timestampMs ?: System.currentTimeMillis()
                )
                val state = AiSessionsState(
                    activeSessionId = migratedSession.id,
                    sessions = listOf(migratedSession)
                )
                saveSessionsState(context, state)
                runCatching { legacyFile.delete() }
                return@withContext state
            }
        }

        AiSessionsState()
    }

    suspend fun saveSessionsState(context: Context, state: AiSessionsState) = withContext(Dispatchers.IO) {
        val trimmedSessions = state.sessions
            .sortedByDescending { it.updatedAtMs }
            .take(MAX_SESSIONS_SAVED)
            .map { session ->
                if (session.messages.size > MAX_MESSAGES_PER_SESSION) {
                    session.copy(messages = session.messages.takeLast(MAX_MESSAGES_PER_SESSION))
                } else {
                    session
                }
            }
        val activeId = state.activeSessionId?.takeIf { id ->
            id.isNotBlank() && trimmedSessions.any { it.id == id }
        } ?: state.activeSessionId
        val normalized = AiSessionsState(activeSessionId = activeId, sessions = trimmedSessions)
        runCatching {
            File(context.filesDir, SESSIONS_FILE).writeText(json.encodeToString(normalized))
        }
        val latest = trimmedSessions.firstOrNull()
        val store = GtsacmAiSettingsStore(context)
        if (latest != null && latest.messages.isNotEmpty()) {
            val lastMsg = latest.messages.lastOrNull()
            val preview = lastMsg?.text
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
            store.saveListPreview(
                lastActivityAtMs = latest.updatedAtMs,
                lastMessagePreview = preview,
                isCallSession = latest.isCallSession,
                lastMessageIsUser = lastMsg?.isUser == true,
                lastMessageStatus = lastMsg?.deliveryStatus ?: "READ"
            )
        } else {
            store.clearListPreview()
        }
    }

    suspend fun deleteThumbnails(paths: Collection<String?>) = withContext(Dispatchers.IO) {
        paths.filterNotNull().filter { it.isNotBlank() }.forEach { path ->
            runCatching { File(path).delete() }
        }
    }

    suspend fun clearAllSessionsAndThumbs(context: Context) = withContext(Dispatchers.IO) {
        runCatching { File(context.filesDir, SESSIONS_FILE).delete() }
        runCatching { File(context.filesDir, LEGACY_HISTORY_FILE).delete() }
        runCatching { File(context.filesDir, THUMBS_DIR).deleteRecursively() }
        GtsacmAiSettingsStore(context).clearListPreview()
    }

    fun buildSessionTitle(
        text: String,
        isVideo: Boolean,
        hasMedia: Boolean,
        fallbackPhoto: String = "Photo chat",
        fallbackVideo: String = "Video chat",
        fallbackDefault: String = "New Chat"
    ): String {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isNotBlank()) {
            return if (cleaned.length > 38) cleaned.take(38).trimEnd() + "…" else cleaned
        }
        return when {
            isVideo -> fallbackVideo
            hasMedia -> fallbackPhoto
            else -> fallbackDefault
        }
    }

    suspend fun prepareMedia(context: Context, staged: StagedAiMedia): PreparedAiMedia =
        withContext(Dispatchers.IO) {
            if (staged.isVideo) {
                prepareVideoFrames(context, staged.uri)
            } else {
                prepareSingleImage(context, staged.uri)
            }
        }

    suspend fun prepareCallPhotoBase64(context: Context, uri: Uri): String =
        withContext(Dispatchers.IO) {
            val decoded = decodeScaledBitmap(context, uri, maxDim = 896)
                ?: throw IllegalStateException("Could not read image")
            val rotated = applyExifRotationIfNeeded(context, uri, decoded)
            val base64 = bitmapToJpegBase64(rotated, maxDim = 896, quality = 78)
            if (rotated !== decoded) decoded.recycle()
            rotated.recycle()
            base64
        }

    private fun prepareSingleImage(context: Context, uri: Uri): PreparedAiMedia {
        val decoded = decodeScaledBitmap(context, uri, maxDim = 1024)
            ?: throw IllegalStateException("Could not read image")
        val rotated = applyExifRotationIfNeeded(context, uri, decoded)
        val base64 = bitmapToJpegBase64(rotated, maxDim = 1024, quality = 78)
        val thumbPath = saveThumbnail(context, rotated, maxDim = 420)
        if (rotated !== decoded) decoded.recycle()
        rotated.recycle()

        return PreparedAiMedia(
            attachments = listOf(
                AiAttachmentDto(
                    mimeType = "image/jpeg",
                    dataBase64 = base64,
                    kind = "image"
                )
            ),
            thumbnailPath = thumbPath,
            isVideo = false
        )
    }

    private fun prepareVideoFrames(context: Context, uri: Uri): PreparedAiMedia {
        val retriever = MediaMetadataRetriever()
        val attachments = mutableListOf<AiAttachmentDto>()
        var thumbnailPath: String? = null
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val targetCount = when {
                durationMs <= 0L -> 1
                durationMs < 4_000L -> 3
                durationMs < 15_000L -> 4
                else -> 5
            }

            val positionsUs = if (durationMs <= 0L || targetCount == 1) {
                listOf(0L)
            } else {
                (0 until targetCount).map { idx ->
                    val fraction = (idx + 0.5) / targetCount.toDouble()
                    (durationMs * 1000.0 * fraction).toLong()
                }
            }

            positionsUs.forEachIndexed { index, timeUs ->
                val rawFrame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: return@forEachIndexed
                val scaled = scaleBitmapDown(rawFrame, maxDim = 720)
                val base64 = bitmapToJpegBase64(scaled, maxDim = 720, quality = 70)
                attachments.add(
                    AiAttachmentDto(
                        mimeType = "image/jpeg",
                        dataBase64 = base64,
                        kind = "video_frame"
                    )
                )
                if (index == 0) {
                    thumbnailPath = saveThumbnail(context, scaled, maxDim = 420)
                }
                if (scaled !== rawFrame) scaled.recycle()
                rawFrame.recycle()
            }
        } finally {
            runCatching { retriever.release() }
        }

        if (attachments.isEmpty()) {
            throw IllegalStateException("Could not extract video frames")
        }

        return PreparedAiMedia(
            attachments = attachments,
            thumbnailPath = thumbnailPath,
            isVideo = true
        )
    }

    fun bitmapToJpegBase64(bitmap: Bitmap, maxDim: Int = 640, quality: Int = 72): String {
        val scaled = scaleBitmapDown(bitmap, maxDim)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val bytes = out.toByteArray()
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun saveThumbnail(context: Context, bitmap: Bitmap, maxDim: Int): String? {
        return runCatching {
            val dir = File(context.filesDir, THUMBS_DIR).apply { mkdirs() }
            val file = File(dir, "thumb_${UUID.randomUUID()}.jpg")
            val scaled = scaleBitmapDown(bitmap, maxDim)
            FileOutputStream(file).use { stream ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, stream)
            }
            if (scaled !== bitmap) scaled.recycle()
            file.absolutePath
        }.getOrNull()
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (origMax / sample > maxDim * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun applyExifRotationIfNeeded(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleBitmapDown(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        val longest = max(w, h)
        if (longest <= maxDim || longest <= 0) return source
        val ratio = maxDim.toFloat() / longest.toFloat()
        val newW = max(1, (w * ratio).roundToInt())
        val newH = max(1, (h * ratio).roundToInt())
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }
}
