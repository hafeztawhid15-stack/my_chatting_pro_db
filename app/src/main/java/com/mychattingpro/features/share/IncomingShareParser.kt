package com.mychattingpro.features.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import com.mychattingpro.domain.models.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class SharedMediaDraft(
    val uri: Uri,
    val stagedFile: File?,
    val displayName: String,
    val mimeType: String,
    val messageType: MessageType,
    val category: String,
    val sizeBytes: Long
)

data class IncomingSharePayload(
    val shareId: String = UUID.randomUUID().toString(),
    val sharedText: String?,
    val items: List<SharedMediaDraft>
) {
    val hasMedia: Boolean get() = items.isNotEmpty()
}

data class RawShareData(
    val sharedText: String?,
    val intentMimeType: String?,
    val uris: List<Uri>
)

object IncomingShareParser {

    const val EXTRA_SHARE_CONSUMED = "com.mychattingpro.extra.SHARE_CONSUMED"

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp")
    private val videoExtensions = setOf("mp4", "mkv", "mov", "3gp", "webm", "avi", "m4v")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "wav", "amr", "opus", "flac")

    fun isShareIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.getBooleanExtra(EXTRA_SHARE_CONSUMED, false)) return false
        val action = intent.action
        return action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE
    }

    fun extractRawShareData(intent: Intent?): RawShareData? {
        if (!isShareIntent(intent) || intent == null) return null

        val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
        var text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)

        val uris = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    uris.add(it)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.forEach {
                    uris.add(it)
                }
            }
        }

        // Fallback/supplement via ClipData for OEM galleries, browsers, and file managers
        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                item?.uri?.let { uris.add(it) }
                if (text.isNullOrBlank()) {
                    val clipText = item?.text?.toString()
                    if (!clipText.isNullOrBlank()) {
                        text = clipText
                    }
                }
            }
        }

        val combinedText = composeSharedText(subject, text)
        if (uris.isEmpty() && combinedText.isNullOrBlank()) {
            return null
        }

        return RawShareData(
            sharedText = combinedText,
            intentMimeType = intent.type,
            uris = uris.toList()
        )
    }

    fun markIntentConsumed(intent: Intent?) {
        intent?.putExtra(EXTRA_SHARE_CONSUMED, true)
    }

    fun composeSharedText(subject: String?, bodyText: String?): String? {
        val cleanSubject = subject?.trim()?.takeIf { it.isNotEmpty() }
        val cleanBody = bodyText?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            cleanSubject == null && cleanBody == null -> null
            cleanSubject == null -> cleanBody
            cleanBody == null -> cleanSubject
            cleanBody.contains(cleanSubject, ignoreCase = true) -> cleanBody
            else -> "$cleanSubject\n$cleanBody"
        }
    }

    fun classifyShareMimeType(mimeType: String?, filename: String?): Pair<MessageType, String> {
        val normalizedMime = mimeType?.trim()?.lowercase().orEmpty()
        val ext = filename?.substringAfterLast('.', "")?.trim()?.lowercase().orEmpty()

        return when {
            normalizedMime.startsWith("image/") || ext in imageExtensions ->
                MessageType.IMAGE to "image"
            normalizedMime.startsWith("video/") || ext in videoExtensions ->
                MessageType.VIDEO to "video"
            normalizedMime.startsWith("audio/") || ext in audioExtensions ->
                MessageType.AUDIO to "audio"
            else ->
                MessageType.FILE to "file"
        }
    }

    suspend fun stageRawShareData(context: Context, raw: RawShareData): IncomingSharePayload? =
        withContext(Dispatchers.IO) {
            val shareDir = File(context.cacheDir, "shared_incoming").apply { mkdirs() }
            val drafts = raw.uris.mapNotNull { sourceUri ->
                stageSingleUri(context, shareDir, sourceUri, raw.intentMimeType)
            }
            if (drafts.isEmpty() && raw.sharedText.isNullOrBlank()) {
                return@withContext null
            }
            IncomingSharePayload(
                sharedText = raw.sharedText,
                items = drafts
            )
        }

    fun cleanupStagedFiles(payload: IncomingSharePayload?) {
        if (payload == null) return
        payload.items.forEach { item ->
            runCatching { item.stagedFile?.delete() }
        }
    }

    private fun stageSingleUri(
        context: Context,
        shareDir: File,
        uri: Uri,
        intentMimeType: String?
    ): SharedMediaDraft? {
        var queriedName: String? = null
        var queriedSize = -1L

        if (uri.scheme == "file") {
            uri.path?.let { path ->
                val f = File(path)
                if (f.exists()) {
                    queriedName = f.name
                    queriedSize = f.length()
                }
            }
        } else {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) queriedName = cursor.getString(nameIdx)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            queriedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
        }

        val resolvedMime = resolveMimeType(context, uri, queriedName, intentMimeType)
        val ext = inferExtension(queriedName, resolvedMime)
        val rawBaseName = queriedName?.takeIf { it.isNotBlank() }
            ?: "shared_${System.currentTimeMillis()}.$ext"
        val finalDisplayName = if (rawBaseName.contains('.')) rawBaseName else "$rawBaseName.$ext"
        val safeDiskName = "${UUID.randomUUID()}_${finalDisplayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
        val targetFile = File(shareDir, safeDiskName)

        val copiedOk = runCatching {
            val stream = if (uri.scheme == "file") {
                uri.path?.let { File(it) }?.takeIf { it.exists() && it.canRead() }?.let { FileInputStream(it) }
            } else {
                context.contentResolver.openInputStream(uri)
            } ?: return@runCatching false

            stream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                }
            }
            targetFile.exists() && targetFile.length() > 0L
        }.getOrDefault(false)

        if (!copiedOk) {
            runCatching { targetFile.delete() }
            return null
        }

        val (messageType, category) = classifyShareMimeType(resolvedMime, finalDisplayName)
        return SharedMediaDraft(
            uri = Uri.fromFile(targetFile),
            stagedFile = targetFile,
            displayName = finalDisplayName,
            mimeType = resolvedMime,
            messageType = messageType,
            category = category,
            sizeBytes = targetFile.length().takeIf { it > 0L } ?: queriedSize.coerceAtLeast(0L)
        )
    }

    private fun resolveMimeType(
        context: Context,
        uri: Uri,
        displayName: String?,
        intentMimeType: String?
    ): String {
        val resolverType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!resolverType.isNullOrBlank() && resolverType != "application/octet-stream" && resolverType != "*/*") {
            return resolverType
        }
        val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
            when (ext) {
                "jpg", "jpeg" -> return "image/jpeg"
                "png" -> return "image/png"
                "webp" -> return "image/webp"
                "gif" -> return "image/gif"
                "mp4" -> return "video/mp4"
                "m4a" -> return "audio/mp4"
                "mp3" -> return "audio/mpeg"
                "pdf" -> return "application/pdf"
            }
        }
        val cleanIntentType = intentMimeType?.takeIf {
            it.isNotBlank() && !it.endsWith("/*") && it != "*/*" && it != "application/octet-stream"
        }
        if (cleanIntentType != null) return cleanIntentType

        return when (intentMimeType?.lowercase()) {
            "image/*" -> "image/jpeg"
            "video/*" -> "video/mp4"
            "audio/*" -> "audio/mp4"
            else -> "application/octet-stream"
        }
    }

    private fun inferExtension(displayName: String?, mimeType: String): String {
        val existing = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (existing.isNotEmpty() && existing.length <= 6 && existing != displayName?.lowercase()) {
            return existing
        }
        return MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.takeIf { it.isNotBlank() }
            ?: when {
                mimeType.startsWith("image/") -> "jpg"
                mimeType.startsWith("video/") -> "mp4"
                mimeType.startsWith("audio/") -> "m4a"
                mimeType == "application/pdf" -> "pdf"
                else -> "bin"
            }
    }
}
