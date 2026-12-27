package com.mychattingpro.features.media

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.mychattingpro.core.common.AppError
import com.mychattingpro.data.repository.AppException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

data class PreparedMediaFile(
    val file: File,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int? = null,
    val height: Int? = null
)

object MediaUploadHelper {

    const val MAX_UPLOAD_BYTES: Long = 50L * 1024L * 1024L
    const val MAX_DIRECT_UPLOAD_BYTES: Long = 500L * 1024L * 1024L
    private const val MAX_IMAGE_BYTES: Long = 10L * 1024L * 1024L
    private val apkExtensions = setOf("apk", "xapk", "apks", "apkm")
    private val dangerousExtensions = setOf("apk", "xapk", "apks", "apkm", "exe", "bat", "cmd", "sh", "msi", "zip", "rar")
    private val directImageMimes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")

    fun computeBubbleAspectRatio(width: Int?, height: Int?): Float? {
        if (width == null || height == null || width <= 0 || height <= 0) return null
        return (width.toFloat() / height.toFloat()).coerceIn(0.6f, 1.9f)
    }

    fun isDangerousFile(filename: String): Boolean {
        val ext = filename.substringAfterLast('.', "").lowercase()
        return ext in dangerousExtensions
    }

    fun isApkFile(filename: String, mimeType: String? = null): Boolean {
        val ext = filename.substringAfterLast('.', "").lowercase()
        if (ext in apkExtensions) return true
        return mimeType?.equals("application/vnd.android.package-archive", ignoreCase = true) == true
    }

    fun resolveFileMimeType(filename: String, mimeType: String?): String {
        val ext = filename.substringAfterLast('.', "").lowercase()
        if (ext == "apk") return "application/vnd.android.package-archive"
        val clean = mimeType?.trim().orEmpty()
        if (clean.isNotBlank() && clean != "application/octet-stream") return clean
        return when (ext) {
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt" -> "text/plain"
            "csv" -> "text/csv"
            "json" -> "application/json"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    suspend fun computeSha1Hex(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-1")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    private fun openUriStream(context: Context, uri: Uri): InputStream? {
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    return FileInputStream(f)
                }
            }
        }
        return runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
    }

    suspend fun prepareImageForUpload(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1600,
        quality: Int = 82
    ): PreparedMediaFile = withContext(Dispatchers.IO) {
        val originalName = runCatching { queryDisplayName(context, uri) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "photo_${UUID.randomUUID()}.jpg"
        val inferredMime = inferMimeType(context, uri, originalName, "jpg").lowercase()
        val tempDir = File(context.cacheDir, "temp_media").apply { mkdirs() }
        val stagedFile = File(tempDir, "stage_${UUID.randomUUID()}.tmp")
        val outFile = File(tempDir, "img_${UUID.randomUUID()}.jpg")

        try {
            val stream = openUriStream(context, uri)
                ?: throw AppException(AppError.StorageFailure)
            stream.use { input ->
                FileOutputStream(stagedFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (!stagedFile.exists() || stagedFile.length() <= 0L) {
                throw AppException(AppError.EmptyMediaFile)
            }
        } catch (t: Throwable) {
            stagedFile.delete()
            if (t is AppException) throw t
            throw AppException(AppError.StorageFailure)
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(stagedFile.absolutePath, bounds)
        val orientation = runCatching {
            ExifInterface(stagedFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val rawW = bounds.outWidth.takeIf { it > 0 }
        val rawH = bounds.outHeight.takeIf { it > 0 }
        val rotated90 = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270

        // Preserve animated GIFs or already-valid raw images if bitmap decode isn't needed/fails
        if (inferredMime == "image/gif" && stagedFile.length() <= MAX_IMAGE_BYTES) {
            val gifFile = File(tempDir, "img_${UUID.randomUUID()}.gif")
            if (stagedFile.renameTo(gifFile)) {
                return@withContext PreparedMediaFile(
                    file = gifFile,
                    filename = originalName.substringBeforeLast('.') + ".gif",
                    mimeType = "image/gif",
                    sizeBytes = gifFile.length(),
                    width = rawW,
                    height = rawH
                )
            }
        }

        var sampleSize = 1
        while (bounds.outWidth > 0 && bounds.outHeight > 0 &&
            (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension)
        ) {
            sampleSize *= 2
        }

        var decoded: Bitmap? = runCatching {
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(stagedFile.absolutePath, decodeOpts)
        }.getOrNull()

        if (decoded == null) {
            decoded = runCatching {
                val fallbackOpts = BitmapFactory.Options().apply {
                    inSampleSize = (sampleSize * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(stagedFile.absolutePath, fallbackOpts)
            }.getOrNull()
        }

        if (decoded == null) {
            if (inferredMime in directImageMimes && stagedFile.length() <= MAX_IMAGE_BYTES) {
                val normalizedMime = if (inferredMime == "image/jpg") "image/jpeg" else inferredMime
                val ext = when (normalizedMime) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "jpg"
                }
                val directFile = File(tempDir, "img_${UUID.randomUUID()}.$ext")
                if (stagedFile.renameTo(directFile)) {
                    return@withContext PreparedMediaFile(
                        file = directFile,
                        filename = originalName.substringBeforeLast('.') + ".$ext",
                        mimeType = normalizedMime,
                        sizeBytes = directFile.length(),
                        width = if (rotated90) rawH else rawW,
                        height = if (rotated90) rawW else rawH
                    )
                }
            }
            stagedFile.delete()
            outFile.delete()
            throw AppException(AppError.StorageFailure)
        }

        val orientedBitmap = applyExifOrientation(decoded, orientation)
        val outWidth = orientedBitmap.width.takeIf { it > 0 }
        val outHeight = orientedBitmap.height.takeIf { it > 0 }

        try {
            FileOutputStream(outFile).use { fos ->
                if (!orientedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)) {
                    throw AppException(AppError.StorageFailure)
                }
            }
            if (!outFile.exists() || outFile.length() <= 0L) {
                throw AppException(AppError.EmptyMediaFile)
            }
        } catch (t: Throwable) {
            outFile.delete()
            if (t is AppException) throw t
            throw AppException(AppError.StorageFailure)
        } finally {
            stagedFile.delete()
            if (orientedBitmap !== decoded) {
                decoded.recycle()
            }
            orientedBitmap.recycle()
        }

        val jpegName = originalName.substringBeforeLast('.') + ".jpg"
        PreparedMediaFile(
            file = outFile,
            filename = jpegName,
            mimeType = "image/jpeg",
            sizeBytes = outFile.length(),
            width = outWidth,
            height = outHeight
        )
    }

    suspend fun copyUriToTempFile(
        context: Context,
        uri: Uri,
        fallbackExtension: String = "bin"
    ): PreparedMediaFile = withContext(Dispatchers.IO) {
        val displayName = runCatching { queryDisplayName(context, uri) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "attachment_${UUID.randomUUID()}.$fallbackExtension"
        val mimeType = inferMimeType(context, uri, displayName, fallbackExtension)
        val tempDir = File(context.cacheDir, "temp_media").apply { mkdirs() }
        val safeTempName = "upload_${UUID.randomUUID()}_${displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
        val outFile = File(tempDir, safeTempName)

        try {
            val stream = openUriStream(context, uri) ?: throw AppException(AppError.StorageFailure)
            stream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (!outFile.exists() || outFile.length() <= 0L) {
                throw AppException(AppError.EmptyMediaFile)
            }
        } catch (t: Throwable) {
            outFile.delete()
            if (t is AppException) throw t
            throw AppException(AppError.StorageFailure)
        }

        var mediaWidth: Int? = null
        var mediaHeight: Int? = null
        if (mimeType.startsWith("video/", ignoreCase = true)) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(outFile.absolutePath)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (w != null && h != null && w > 0 && h > 0) {
                        if (rot == 90 || rot == 270) {
                            mediaWidth = h
                            mediaHeight = w
                        } else {
                            mediaWidth = w
                            mediaHeight = h
                        }
                    }
                } finally {
                    retriever.release()
                }
            }
        }

        PreparedMediaFile(
            file = outFile,
            filename = displayName,
            mimeType = mimeType,
            sizeBytes = outFile.length(),
            width = mediaWidth,
            height = mediaHeight
        )
    }

    fun needsLegacyGalleryPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q

    fun hasGalleryWritePermission(context: Context): Boolean {
        if (!needsLegacyGalleryPermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun saveMediaFileToGallery(
        context: Context,
        sourceFile: File,
        isVideo: Boolean,
        preferredFilename: String,
        mimeType: String? = null
    ): Uri = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("Source media file is missing or empty")
        }
        val defaultExt = if (isVideo) "mp4" else "jpg"
        val resolvedMime = normalizeGalleryMimeType(mimeType, preferredFilename, isVideo)
        val extFromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)
            ?.takeIf { it.isNotBlank() }
            ?: defaultExt
        val safeName = sanitizeGalleryFilename(preferredFilename, extFromMime)
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collectionUri = if (isVideo) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val subDir = if (isVideo) {
                "${Environment.DIRECTORY_MOVIES}/MY CHATTING PRO"
            } else {
                "${Environment.DIRECTORY_PICTURES}/MY CHATTING PRO"
            }
            val values = ContentValues().apply {
                if (isVideo) {
                    put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Video.Media.MIME_TYPE, resolvedMime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, subDir)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                } else {
                    put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                    put(MediaStore.Images.Media.MIME_TYPE, resolvedMime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, subDir)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val itemUri = resolver.insert(collectionUri, values)
                ?: throw IOException("Unable to create MediaStore entry")
            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        val buffer = ByteArray(32 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                } ?: throw IOException("Unable to open gallery output stream")

                values.clear()
                if (isVideo) {
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                } else {
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, values, null, null)
                itemUri
            } catch (t: Throwable) {
                resolver.delete(itemUri, null, null)
                throw t
            }
        } else {
            val dirType = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
            @Suppress("DEPRECATION")
            val publicDir = if (hasGalleryWritePermission(context)) {
                File(Environment.getExternalStoragePublicDirectory(dirType), "MY CHATTING PRO")
            } else {
                null
            }
            val targetDir = when {
                publicDir != null && (publicDir.exists() || publicDir.mkdirs()) -> publicDir
                else -> context.getExternalFilesDir(dirType)
                    ?: File(context.filesDir, if (isVideo) "saved_videos" else "saved_pictures")
            }
            targetDir.mkdirs()
            val outFile = uniqueTargetFile(targetDir, safeName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf(resolvedMime),
                    null
                )
            }
            Uri.fromFile(outFile)
        }
    }

    suspend fun saveImageToGallery(
        context: Context,
        imageBytes: ByteArray,
        preferredFilename: String,
        mimeType: String = "image/jpeg"
    ): Uri = withContext(Dispatchers.IO) {
        val tempDir = File(context.cacheDir, "temp_media").apply { mkdirs() }
        val tempFile = File(tempDir, "save_img_${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(tempFile).use { it.write(imageBytes) }
            saveMediaFileToGallery(
                context = context,
                sourceFile = tempFile,
                isVideo = false,
                preferredFilename = preferredFilename,
                mimeType = mimeType
            )
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Saves any downloaded document/APK file into the user's public Downloads/MY CHATTING PRO folder.
     * Uses zero-permission MediaStore.Downloads on Android 10+ (API 29+).
     */
    suspend fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        preferredFilename: String,
        mimeType: String? = null
    ): Uri = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("Source file is missing or empty")
        }
        val resolvedMime = resolveFileMimeType(preferredFilename, mimeType)
        val defaultExt = preferredFilename.substringAfterLast('.', "bin").ifBlank { "bin" }
        val safeName = sanitizeGalleryFilename(preferredFilename, defaultExt)
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MY CHATTING PRO")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Unable to create Downloads entry")
            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                } ?: throw IOException("Unable to open Downloads output stream")

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                itemUri
            } catch (t: Throwable) {
                resolver.delete(itemUri, null, null)
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val publicDir = if (hasGalleryWritePermission(context)) {
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MY CHATTING PRO")
            } else {
                null
            }
            val targetDir = when {
                publicDir != null && (publicDir.exists() || publicDir.mkdirs()) -> publicDir
                else -> context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads")
            }
            targetDir.mkdirs()
            val outFile = uniqueTargetFile(targetDir, safeName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf(resolvedMime),
                    null
                )
            }
            Uri.fromFile(outFile)
        }
    }

    suspend fun getOrExtractVideoThumbnailFromUri(
        context: Context,
        uri: Uri,
        cacheKeyHint: String? = null
    ): File? = withContext(Dispatchers.IO) {
        val thumbDir = File(context.cacheDir, "video_thumbs").apply { mkdirs() }
        val key = sha256Hex(cacheKeyHint ?: uri.toString())
        val thumbFile = File(thumbDir, "$key.jpg")
        if (thumbFile.exists() && thumbFile.length() > 0L) {
            return@withContext thumbFile
        }
        extractThumbnailIntoFile(thumbFile) { retriever ->
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
        }
    }

    suspend fun getOrExtractVideoThumbnailForMessage(
        context: Context,
        mediaId: String?,
        localUri: String?,
        okHttpClient: OkHttpClient?,
        authenticatedMediaUrl: String?,
        signedUrlProvider: (suspend () -> String?)? = null
    ): File? = withContext(Dispatchers.IO) {
        val rawKey = mediaId?.takeIf { it.isNotBlank() }
            ?: localUri?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        com.mychattingpro.core.common.OfflineMediaCache.findThumbFile(context, rawKey)?.let {
            return@withContext it
        }
        val thumbFile = com.mychattingpro.core.common.OfflineMediaCache.thumbFile(context, rawKey)

        // 1. Local file or content URI (e.g. just-sent outgoing videos)
        if (!localUri.isNullOrBlank()) {
            val parsed = runCatching { Uri.parse(localUri) }.getOrNull()
            if (parsed != null) {
                val localResult = extractThumbnailIntoFile(thumbFile) { retriever ->
                    if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
                        val f = File(parsed.path!!)
                        if (!f.exists() || f.length() <= 0L) error("Missing local video")
                        retriever.setDataSource(f.absolutePath)
                    } else {
                        retriever.setDataSource(context, parsed)
                    }
                }
                if (localResult != null) return@withContext localResult
            }
        }

        if (mediaId.isNullOrBlank()) return@withContext null

        // 2. Durable offline MP4 (or legacy cacheDir MP4) if already downloaded
        com.mychattingpro.core.common.OfflineMediaCache.findVideoFile(context, mediaId, null)?.let { cachedVideo ->
            val cachedResult = extractThumbnailIntoFile(thumbFile) { retriever ->
                retriever.setDataSource(cachedVideo.absolutePath)
            }
            if (cachedResult != null) return@withContext cachedResult
        }

        val persistentVideo = com.mychattingpro.core.common.OfflineMediaCache.videoFile(context, mediaId)

        // 3. Remote HTTPS signed URL (MediaMetadataRetriever uses native HTTP byte-range)
        val signedUrl = runCatching { signedUrlProvider?.invoke() }.getOrNull()?.takeIf { it.isNotBlank() }
        if (signedUrl != null) {
            val remoteResult = extractThumbnailIntoFile(thumbFile) { retriever ->
                retriever.setDataSource(signedUrl, emptyMap())
            }
            if (remoteResult != null) return@withContext remoteResult
        }

        // 4. Fallback: download via authenticated OkHttpClient into durable offline storage, then extract locally
        if (okHttpClient != null) {
            val downloadUrl = authenticatedMediaUrl ?: signedUrl
            if (!downloadUrl.isNullOrBlank() && downloadStreamToFile(okHttpClient, downloadUrl, persistentVideo)) {
                val downloadedResult = extractThumbnailIntoFile(thumbFile) { retriever ->
                    retriever.setDataSource(persistentVideo.absolutePath)
                }
                if (downloadedResult != null) return@withContext downloadedResult
            }
        }

        null
    }

    private fun extractThumbnailIntoFile(
        targetThumbFile: File,
        configureDataSource: (MediaMetadataRetriever) -> Unit
    ): File? {
        val tempFile = File(targetThumbFile.parentFile, "${targetThumbFile.name}.tmp")
        val retriever = MediaMetadataRetriever()
        var frame: Bitmap? = null
        return try {
            configureDataSource(retriever)
            frame = extractBestVideoFrame(retriever)
            val bitmap = frame ?: return null
            FileOutputStream(tempFile).use { fos ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 84, fos)) {
                    return null
                }
                fos.flush()
            }
            if (tempFile.exists() && tempFile.length() > 0L) {
                if (targetThumbFile.exists()) targetThumbFile.delete()
                if (!tempFile.renameTo(targetThumbFile)) {
                    tempFile.copyTo(targetThumbFile, overwrite = true)
                    tempFile.delete()
                }
                targetThumbFile
            } else {
                tempFile.delete()
                null
            }
        } catch (_: Throwable) {
            tempFile.delete()
            null
        } finally {
            runCatching { frame?.recycle() }
            runCatching { retriever.release() }
        }
    }

    private fun extractBestVideoFrame(retriever: MediaMetadataRetriever): Bitmap? {
        val timestampsUs = longArrayOf(500_000L, 100_000L, 0L)
        for (ts in timestampsUs) {
            val candidate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    retriever.getScaledFrameAtTime(
                        ts,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        720,
                        720
                    )
                }.getOrNull()
            } else {
                runCatching {
                    retriever.getFrameAtTime(ts, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
            }
            if (candidate != null && candidate.width > 0 && candidate.height > 0) {
                return downscaleBitmapIfNeeded(candidate, 720)
            }
        }
        return runCatching { retriever.frameAtTime }.getOrNull()
            ?.takeIf { it.width > 0 && it.height > 0 }
            ?.let { downscaleBitmapIfNeeded(it, 720) }
    }

    private fun downscaleBitmapIfNeeded(source: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDim) return source
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (scaled !== source) {
            source.recycle()
        }
        return scaled
    }

    private fun downloadStreamToFile(okHttpClient: OkHttpClient, url: String, target: File): Boolean {
        val tempFile = File(target.parentFile, "${target.name}.thumb.tmp")
        return runCatching {
            okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val body = resp.body ?: return false
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            }
            if (tempFile.exists() && tempFile.length() > 0L) {
                if (target.exists()) target.delete()
                if (!tempFile.renameTo(target)) {
                    tempFile.copyTo(target, overwrite = true)
                    tempFile.delete()
                }
                true
            } else {
                tempFile.delete()
                false
            }
        }.getOrElse {
            tempFile.delete()
            false
        }
    }

    private fun normalizeGalleryMimeType(mimeType: String?, filename: String, isVideo: Boolean): String {
        val clean = mimeType?.trim()?.lowercase().orEmpty()
        if (isVideo) {
            if (clean.startsWith("video/") && clean != "video/*") return clean
            return when (filename.substringAfterLast('.', "").lowercase()) {
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                "3gp" -> "video/3gpp"
                else -> "video/mp4"
            }
        } else {
            if (clean == "image/jpg") return "image/jpeg"
            if (clean.startsWith("image/") && clean != "image/*") return clean
            return when (filename.substringAfterLast('.', "").lowercase()) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "image/jpeg"
            }
        }
    }

    private fun sanitizeGalleryFilename(preferredFilename: String, defaultExt: String): String {
        val cleaned = preferredFilename.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (cleaned.isBlank()) return "MCP_${System.currentTimeMillis()}.$defaultExt"
        return if ('.' in cleaned && cleaned.substringAfterLast('.').isNotBlank()) {
            cleaned
        } else {
            "$cleaned.$defaultExt"
        }
    }

    private fun uniqueTargetFile(directory: File, filename: String): File {
        var candidate = File(directory, filename)
        if (!candidate.exists()) return candidate
        val base = filename.substringBeforeLast('.')
        val ext = filename.substringAfterLast('.', "")
        var counter = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_$counter.$ext" else "${base}_$counter"
            candidate = File(directory, nextName)
            counter++
        }
        return candidate
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun inferMimeType(
        context: Context,
        uri: Uri,
        displayName: String,
        fallbackExtension: String
    ): String {
        val resolved = context.contentResolver.getType(uri)
        if (!resolved.isNullOrBlank() && resolved != "application/octet-stream") {
            return resolved
        }
        val ext = displayName.substringAfterLast('.', fallbackExtension).lowercase()
        return when (ext) {
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "amr" -> "audio/amr"
            "3gp" -> "audio/3gpp"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "xapk", "apks", "apkm", "rar" -> "application/octet-stream"
            "zip" -> "application/zip"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }
}
