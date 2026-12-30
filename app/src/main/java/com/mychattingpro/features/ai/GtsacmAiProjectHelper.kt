package com.mychattingpro.features.ai

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Serializable
data class AiProjectFile(
    val path: String,
    val content: String,
    val language: String = ""
)

@Serializable
data class AiProjectBundle(
    val name: String,
    val type: String = "software",
    val files: List<AiProjectFile> = emptyList(),
    val previewHtml: String? = null,
    val nextSteps: String = ""
)

object GtsacmAiProjectHelper {
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val PROJECT_BLOCK_REGEX = Regex("```gtsacm_project\\s*\\r?\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val JSON_PROJECT_FALLBACK_REGEX = Regex("```json\\s*\\r?\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val GENERIC_CODE_BLOCK_REGEX = Regex("```([a-zA-Z0-9_+#.-]*)\\r?\\n([\\s\\S]*?)```")

    /**
     * Parses a structured `gtsacm_project` JSON bundle from an AI reply.
     * Falls back to `json` project objects or assembling named multi-file code blocks so users can always inspect & download ZIP.
     * Returns (cleanProseTextWithoutRawJson, parsedBundleOrNull).
     */
    fun extractProjectFromReply(rawReply: String): Pair<String, AiProjectBundle?> {
        if (rawReply.isBlank()) return "" to null

        val match = PROJECT_BLOCK_REGEX.find(rawReply)
            ?: JSON_PROJECT_FALLBACK_REGEX.findAll(rawReply).firstOrNull { candidate ->
                val body = candidate.groupValues[1]
                body.contains("\"files\"") && body.contains("\"path\"") && body.contains("\"content\"")
            }
        if (match != null) {
            val rawJson = match.groupValues[1].trim()
            val parsed = parseProjectJson(rawJson)
            if (parsed != null && parsed.files.isNotEmpty()) {
                val prose = buildString {
                    val before = rawReply.substring(0, match.range.first).trim()
                    val after = rawReply.substring(match.range.last + 1).trim()
                    if (before.isNotEmpty()) append(before)
                    if (after.isNotEmpty()) {
                        if (isNotEmpty()) append("\n\n")
                        append(after)
                    }
                }.trim()
                return prose to parsed
            }
        }

        // Fallback: detect multiple explicitly named code blocks (e.g., `index.html` / `styles.css` / `app.js`)
        val fallbackBundle = parseFallbackNamedFiles(rawReply)
        if (fallbackBundle != null) {
            return rawReply to fallbackBundle
        }
        return rawReply to null
    }

    private fun parseProjectJson(rawJson: String): AiProjectBundle? {
        return runCatching {
            val elem = jsonParser.parseToJsonElement(rawJson) as? JsonObject ?: return@runCatching null
            val rawName = elem["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val safeName = sanitizeFolderName(rawName.ifBlank { "gtsacm_project" })
            val rawType = elem["type"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val filesArray = elem["files"] as? JsonArray ?: return@runCatching null

            val files = filesArray.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val rawPath = obj["path"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val safePath = sanitizeRelativeFilePath(rawPath) ?: return@mapNotNull null
                val content = obj["content"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val lang = obj["language"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.ifBlank { inferLanguageFromPath(safePath) }
                    ?: inferLanguageFromPath(safePath)
                AiProjectFile(path = safePath, content = content, language = lang)
            }.distinctBy { it.path.lowercase(Locale.ROOT) }

            if (files.isEmpty()) return@runCatching null

            val inferredType = when {
                rawType.contains("web") || rawType.contains("html") || rawType.contains("site") -> "website"
                rawType.contains("android") || rawType.contains("kotlin") -> "android"
                files.any { it.path.endsWith(".html", ignoreCase = true) } -> "website"
                files.any { it.path.endsWith(".kt", ignoreCase = true) || it.path.endsWith("AndroidManifest.xml", ignoreCase = true) } -> "android"
                else -> "software"
            }

            val rawPreview = elem["previewHtml"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals("null", ignoreCase = true)
            }
            val builtPreview = when {
                rawPreview != null -> rawPreview
                inferredType == "website" -> buildInlinedWebPreview(files)
                else -> null
            }

            val nextSteps = elem["nextSteps"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            AiProjectBundle(
                name = safeName,
                type = inferredType,
                files = files,
                previewHtml = builtPreview,
                nextSteps = nextSteps
            )
        }.getOrNull()
    }

    private fun parseFallbackNamedFiles(rawReply: String): AiProjectBundle? {
        val matches = GENERIC_CODE_BLOCK_REGEX.findAll(rawReply).toList()
        if (matches.size < 2) return null

        val fileNameRegex = Regex("([a-zA-Z0-9_./-]+\\.(?:html|css|js|mjs|ts|tsx|jsx|json|kt|java|xml|kts|py|php|sql|md|txt|gradle))", RegexOption.IGNORE_CASE)
        val extracted = mutableListOf<AiProjectFile>()
        val usedPaths = mutableSetOf<String>()

        matches.forEachIndexed { idx, match ->
            val lang = match.groupValues[1].trim().lowercase(Locale.ROOT)
            val code = match.groupValues[2].trimEnd('\r', '\n')
            if (code.isBlank()) return@forEachIndexed
            val lookbackStart = (match.range.first - 140).coerceAtLeast(0)
            val beforeSnippet = rawReply.substring(lookbackStart, match.range.first)
            val candidateName = fileNameRegex.findAll(beforeSnippet).lastOrNull()?.groupValues?.get(1)
            val path = sanitizeRelativeFilePath(candidateName.orEmpty())
                ?: defaultFilenameForLang(lang, idx + 1)
            val key = path.lowercase(Locale.ROOT)
            if (usedPaths.add(key)) {
                extracted.add(
                    AiProjectFile(
                        path = path,
                        content = code,
                        language = lang.ifBlank { inferLanguageFromPath(path) }
                    )
                )
            }
        }

        if (extracted.size < 2) return null
        val isWeb = extracted.any { it.path.endsWith(".html", ignoreCase = true) }
        val isAndroid = extracted.any {
            it.path.endsWith(".kt", ignoreCase = true) ||
                it.path.endsWith("AndroidManifest.xml", ignoreCase = true)
        }
        val type = when {
            isWeb -> "website"
            isAndroid -> "android"
            else -> "software"
        }
        return AiProjectBundle(
            name = "gtsacm_ai_project",
            type = type,
            files = extracted,
            previewHtml = if (isWeb) buildInlinedWebPreview(extracted) else null,
            nextSteps = ""
        )
    }

    /**
     * Inlines referenced local CSS and JS files into `index.html` so WebView Live Preview
     * renders websites & web apps accurately with zero broken relative paths.
     */
    fun buildInlinedWebPreview(files: List<AiProjectFile>): String? {
        val htmlFile = files.firstOrNull {
            it.path.equals("index.html", ignoreCase = true) ||
                it.path.endsWith("/index.html", ignoreCase = true)
        } ?: files.firstOrNull {
            it.path.endsWith(".html", ignoreCase = true)
        } ?: return null

        var html = htmlFile.content
        val baseDir = htmlFile.path.substringBeforeLast('/', "")

        fun findReferencedFile(rawRef: String): AiProjectFile? {
            val cleaned = rawRef.trim().substringBefore('?').substringBefore('#').removePrefix("./")
            if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true) || cleaned.startsWith("//")) {
                return null
            }
            val resolved = if (baseDir.isNotEmpty() && !cleaned.contains('/')) "$baseDir/$cleaned" else cleaned
            return files.firstOrNull {
                it.path.equals(resolved, ignoreCase = true) ||
                    it.path.equals(cleaned, ignoreCase = true) ||
                    it.path.substringAfterLast('/').equals(cleaned.substringAfterLast('/'), ignoreCase = true)
            }
        }

        // Inline <link rel="stylesheet" href="...">
        val linkRegex = Regex(
            "<link[^>]*rel=[\"']stylesheet[\"'][^>]*href=[\"']([^\"']+)[\"'][^>]*>|<link[^>]*href=[\"']([^\"']+)[\"'][^>]*rel=[\"']stylesheet[\"'][^>]*>",
            RegexOption.IGNORE_CASE
        )
        html = linkRegex.replace(html) { m ->
            val href = m.groupValues[1].ifBlank { m.groupValues[2] }
            val cssFile = findReferencedFile(href)
            if (cssFile != null) "<style>\n${cssFile.content}\n</style>" else m.value
        }

        // Inline <script src="..."></script>
        val scriptRegex = Regex(
            "<script[^>]*src=[\"']([^\"']+)[\"'][^>]*>\\s*</script>",
            RegexOption.IGNORE_CASE
        )
        html = scriptRegex.replace(html) { m ->
            val src = m.groupValues[1]
            val jsFile = findReferencedFile(src)
            if (jsFile != null) "<script>\n${jsFile.content}\n</script>" else m.value
        }

        return html
    }

    suspend fun createShareableZipFile(
        context: Context,
        bundle: AiProjectBundle
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val downloadsCacheDir = File(context.cacheDir, "downloads").apply { mkdirs() }
            val folderName = sanitizeFolderName(bundle.name.ifBlank { "gtsacm_project" })
            val zipFile = File(downloadsCacheDir, "${folderName}.zip")
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                val seenEntries = mutableSetOf<String>()
                bundle.files.forEach { projectFile ->
                    val safeRel = sanitizeRelativeFilePath(projectFile.path) ?: return@forEach
                    val entryPath = "$folderName/$safeRel"
                    if (!seenEntries.add(entryPath.lowercase(Locale.ROOT))) return@forEach
                    zos.putNextEntry(ZipEntry(entryPath))
                    zos.write(projectFile.content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                if (bundle.nextSteps.isNotBlank()) {
                    val guidePath = "$folderName/NEXT_STEPS_GUIDE.txt"
                    if (seenEntries.add(guidePath.lowercase(Locale.ROOT))) {
                        zos.putNextEntry(ZipEntry(guidePath))
                        zos.write(bundle.nextSteps.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                }
            }
            if (zipFile.exists() && zipFile.length() > 0L) zipFile else null
        }.getOrNull()
    }

    suspend fun saveZipToDownloads(
        context: Context,
        bundle: AiProjectBundle
    ): File? = withContext(Dispatchers.IO) {
        val zipFile = createShareableZipFile(context, bundle) ?: return@withContext null
        val displayName = zipFile.name
        val saved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/GTSACM AI")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out ->
                    zipFile.inputStream().use { input -> input.copyTo(out) }
                } ?: run {
                    resolver.delete(uri, null, null)
                    return@runCatching false
                }
                val doneValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
                true
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "GTSACM AI")
                    .apply { mkdirs() }
                val dest = File(dir, displayName)
                zipFile.copyTo(dest, overwrite = true)
                dest.exists() && dest.length() > 0L
            }
        }.getOrDefault(false)
        if (saved) zipFile else null
    }

    fun shareZipFile(context: Context, zipFile: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, zipFile.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, zipFile.name).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun sanitizeFolderName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[^a-zA-Z0-9_-]+"), "_")
            .trim('_', '-')
            .take(48)
        return cleaned.ifBlank { "gtsacm_project" }
    }

    fun sanitizeRelativeFilePath(raw: String): String? {
        val normalized = raw.trim()
            .replace('\\', '/')
            .replace("\u0000", "")
            .trimStart('/')
        if (normalized.isBlank()) return null
        val segments = normalized.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty() || segments.any { it == ".." }) return null
        return segments.joinToString("/")
    }

    fun inferLanguageFromPath(path: String): String {
        return when (path.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "html", "htm" -> "html"
            "css" -> "css"
            "js", "mjs", "cjs" -> "javascript"
            "ts", "tsx" -> "typescript"
            "kt", "kts" -> "kotlin"
            "java" -> "java"
            "xml" -> "xml"
            "json" -> "json"
            "py" -> "python"
            "php" -> "php"
            "sql" -> "sql"
            "md" -> "markdown"
            "gradle" -> "gradle"
            else -> "text"
        }
    }

    private fun defaultFilenameForLang(lang: String, index: Int): String {
        return when (lang) {
            "html" -> if (index == 1) "index.html" else "page_$index.html"
            "css" -> "styles.css"
            "javascript", "js" -> "app.js"
            "typescript", "ts" -> "app.ts"
            "kotlin", "kt" -> "MainActivity.kt"
            "java" -> "MainActivity.java"
            "xml" -> "layout_$index.xml"
            "python", "py" -> "main.py"
            "json" -> "config.json"
            "sql" -> "schema.sql"
            "php" -> "index.php"
            else -> "file_$index.txt"
        }
    }
}
