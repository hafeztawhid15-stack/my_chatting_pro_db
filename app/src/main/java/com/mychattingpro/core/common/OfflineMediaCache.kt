package com.mychattingpro.core.common

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Durable app-internal offline cache stored under `filesDir/offline_media` so Android
 * does not silently evict viewed photos, videos, voice notes, or video thumbnails under
 * low-storage cache sweeps. Falls back seamlessly to legacy `cacheDir` entries and local URIs.
 */
object OfflineMediaCache {

    private const val ROOT_DIR = "offline_media"
    const val IMAGES_DIR = "images"
    const val VIDEOS_DIR = "videos"
    const val VOICE_DIR = "voice"
    const val THUMBS_DIR = "thumbs"

    private val safeIdRegex = Regex("[^a-zA-Z0-9._-]")

    fun sanitizeKey(raw: String): String {
        val cleaned = raw.trim().replace(safeIdRegex, "_")
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            sha256Hex(raw)
        } else {
            cleaned.take(120)
        }
    }

    fun rootDir(context: Context): File =
        File(context.filesDir, ROOT_DIR).apply { mkdirs() }

    fun imageDiskCacheDir(context: Context): File =
        File(rootDir(context), IMAGES_DIR).apply { mkdirs() }

    fun videosDir(context: Context): File =
        File(rootDir(context), VIDEOS_DIR).apply { mkdirs() }

    fun voiceDir(context: Context): File =
        File(rootDir(context), VOICE_DIR).apply { mkdirs() }

    fun thumbsDir(context: Context): File =
        File(rootDir(context), THUMBS_DIR).apply { mkdirs() }

    fun localImageCopyDir(context: Context): File =
        File(rootDir(context), "sent_images").apply { mkdirs() }

    fun videoFile(context: Context, mediaId: String): File =
        File(videosDir(context), "${sanitizeKey(mediaId)}.mp4")

    fun voiceFile(context: Context, mediaId: String): File =
        File(voiceDir(context), "${sanitizeKey(mediaId)}.audio")

    fun sentImageFile(context: Context, mediaId: String, extension: String = "jpg"): File {
        val ext = extension.trim().trimStart('.').lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .ifBlank { "jpg" }
        return File(localImageCopyDir(context), "${sanitizeKey(mediaId)}.$ext")
    }

    fun thumbFile(context: Context, key: String): File =
        File(thumbsDir(context), "${sha256Hex(key)}.jpg")

    fun findExistingLocalUriFile(localUri: String?): File? {
        if (localUri.isNullOrBlank()) return null
        val parsed = runCatching { Uri.parse(localUri) }.getOrNull() ?: return null
        if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
            val f = File(parsed.path!!)
            if (f.exists() && f.length() > 0L) return f
        }
        return null
    }

    fun findImageFile(context: Context, mediaId: String?, localUri: String? = null): File? {
        findExistingLocalUriFile(localUri)?.let { return it }
        if (mediaId.isNullOrBlank()) return null
        val key = sanitizeKey(mediaId)
        val dir = localImageCopyDir(context)
        for (ext in listOf("jpg", "jpeg", "png", "webp", "gif")) {
            val candidate = File(dir, "$key.$ext")
            if (candidate.exists() && candidate.length() > 0L) return candidate
        }
        return null
    }

    fun findVideoFile(context: Context, mediaId: String?, localUri: String? = null): File? {
        findExistingLocalUriFile(localUri)?.let { return it }
        if (mediaId.isNullOrBlank()) return null
        val persistent = videoFile(context, mediaId)
        if (persistent.exists() && persistent.length() > 0L) return persistent
        val legacy = File(File(context.cacheDir, "video_cache"), "${sanitizeKey(mediaId)}.mp4")
        if (legacy.exists() && legacy.length() > 0L) return legacy
        return null
    }

    fun findVoiceFile(context: Context, mediaId: String?, localUri: String? = null): File? {
        findExistingLocalUriFile(localUri)?.let { return it }
        if (mediaId.isNullOrBlank()) return null
        val persistent = voiceFile(context, mediaId)
        if (persistent.exists() && persistent.length() > 0L) return persistent
        val legacy = File(File(context.cacheDir, "voice_cache"), "${sanitizeKey(mediaId)}.audio")
        if (legacy.exists() && legacy.length() > 0L) return legacy
        return null
    }

    fun findThumbFile(context: Context, key: String): File? {
        val persistent = thumbFile(context, key)
        if (persistent.exists() && persistent.length() > 0L) return persistent
        val legacy = File(File(context.cacheDir, "video_thumbs"), "${sha256Hex(key)}.jpg")
        if (legacy.exists() && legacy.length() > 0L) return legacy
        return null
    }

    fun saveCopyAtomically(source: File, target: File): File? {
        if (!source.exists() || source.length() <= 0L) return null
        if (source.absolutePath == target.absolutePath) return target
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.${java.util.UUID.randomUUID()}.cp.tmp")
        return runCatching {
            source.inputStream().use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
            }
            if (temp.exists() && temp.length() > 0L) {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                target
            } else {
                temp.delete()
                null
            }
        }.getOrElse {
            temp.delete()
            null
        }
    }

    fun deleteForMediaId(context: Context, mediaId: String?) {
        if (mediaId.isNullOrBlank()) return
        val key = sanitizeKey(mediaId)
        runCatching { videoFile(context, mediaId).delete() }
        runCatching { voiceFile(context, mediaId).delete() }
        runCatching { thumbFile(context, mediaId).delete() }
        val sentDir = localImageCopyDir(context)
        for (ext in listOf("jpg", "jpeg", "png", "webp", "gif")) {
            runCatching { File(sentDir, "$key.$ext").delete() }
        }
        runCatching { File(context.cacheDir, "video_cache/$key.mp4").delete() }
        runCatching { File(context.cacheDir, "voice_cache/$key.audio").delete() }
        runCatching { File(context.cacheDir, "video_thumbs/${sha256Hex(mediaId)}.jpg").delete() }
    }

    fun clearAll(context: Context): Long {
        val dir = File(context.filesDir, ROOT_DIR)
        if (!dir.exists()) return 0L
        return deleteRecursively(dir)
    }

    private fun deleteRecursively(target: File): Long {
        var bytes = 0L
        if (target.isDirectory) {
            target.listFiles()?.forEach { child ->
                bytes += deleteRecursively(child)
            }
            target.delete()
        } else if (target.isFile) {
            bytes += target.length()
            target.delete()
        }
        return bytes
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
