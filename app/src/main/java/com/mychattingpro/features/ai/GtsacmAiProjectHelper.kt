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
    val language: String = "",
    val description: String = ""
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

    private val PROJECT_BLOCK_REGEX = Regex("```gtsacm_project[\\t ]*\\r?\\n?([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val PROJECT_BLOCK_UNCLOSED_REGEX = Regex("```gtsacm_project[\\t ]*\\r?\\n?([\\s\\S]+)$", RegexOption.IGNORE_CASE)
    private val JSON_PROJECT_FALLBACK_REGEX = Regex("```json[\\t ]*\\r?\\n?([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val JSON_PROJECT_UNCLOSED_REGEX = Regex("```json[\\t ]*\\r?\\n?(\\{[\\s\\S]+)$", RegexOption.IGNORE_CASE)
    private val GENERIC_CODE_BLOCK_REGEX = Regex("```([^\\r\\n`]*)\\r?\\n([\\s\\S]*?)```")
    private val UNCLOSED_CODE_BLOCK_REGEX = Regex("```([^\\r\\n`]*)\\r?\\n([\\s\\S]+)$")

    /**
     * Parses a structured `gtsacm_project` JSON bundle from an AI reply.
     * Falls back to `json` project objects, unclosed/truncated project JSON,
     * named multi-file code blocks, or a standalone HTML page.
     * Strips ALL raw code/JSON blocks from the chat prose so the bubble stays spotless.
     */
    fun extractProjectFromReply(rawReply: String): Pair<String, AiProjectBundle?> {
        if (rawReply.isBlank()) return "" to null

        val match = PROJECT_BLOCK_REGEX.find(rawReply)
            ?: JSON_PROJECT_FALLBACK_REGEX.findAll(rawReply).firstOrNull { candidate ->
                val body = candidate.groupValues[1]
                body.contains("\"files\"") && body.contains("\"path\"") && body.contains("\"content\"")
            }
            ?: PROJECT_BLOCK_UNCLOSED_REGEX.find(rawReply)
            ?: JSON_PROJECT_UNCLOSED_REGEX.findAll(rawReply).firstOrNull { candidate ->
                val body = candidate.groupValues[1]
                body.contains("\"files\"") && body.contains("\"path\"") && body.contains("\"content\"")
            }

        if (match != null) {
            val rawJson = match.groupValues[1].trim()
            val parsed = repairAndParseProjectJson(rawJson)
            if (parsed != null && parsed.files.isNotEmpty()) {
                val prose = buildString {
                    val before = rawReply.substring(0, match.range.first).trim()
                    val after = if (match.range.last + 1 < rawReply.length) {
                        rawReply.substring(match.range.last + 1).trim()
                    } else {
                        ""
                    }
                    if (before.isNotEmpty()) append(before)
                    if (after.isNotEmpty()) {
                        if (isNotEmpty()) append("\n\n")
                        append(after)
                    }
                }.trim()
                return stripResidualCodeForProjectChat(prose) to parsed
            }
        }

        // Raw unfenced JSON project object containing "files", "path", and "content"
        val rawJsonObjectStart = rawReply.indexOf('{')
        if (rawJsonObjectStart >= 0) {
            val tail = rawReply.substring(rawJsonObjectStart)
            if (tail.contains("\"files\"") && tail.contains("\"path\"") && tail.contains("\"content\"")) {
                val parsed = repairAndParseProjectJson(tail)
                if (parsed != null && parsed.files.isNotEmpty()) {
                    val before = rawReply.substring(0, rawJsonObjectStart).trim()
                    return stripResidualCodeForProjectChat(before) to parsed
                }
            }
        }

        // Fallback: detect multiple explicitly named code blocks (e.g., index.html / styles.css / app.js)
        // OR a single complete standalone HTML document (even if unclosed).
        val fallbackResult = parseFallbackNamedFiles(rawReply)
        if (fallbackResult != null) {
            return stripResidualCodeForProjectChat(fallbackResult.first) to fallbackResult.second
        }

        // Last-resort fallback: raw unfenced <!DOCTYPE html> ... </html> or <html> ... </html>
        val rawHtmlFallback = parseRawUnfencedHtml(rawReply)
        if (rawHtmlFallback != null) {
            return stripResidualCodeForProjectChat(rawHtmlFallback.first) to rawHtmlFallback.second
        }
        return rawReply to null
    }

    /**
     * Strips any lingering fenced code blocks, raw `gtsacm_project` JSON fragments,
     * or unfenced HTML documents from chat prose once a project ZIP card is attached.
     */
    fun stripResidualCodeForProjectChat(prose: String): String {
        if (prose.isBlank()) return ""
        var cleaned = prose
        cleaned = PROJECT_BLOCK_REGEX.replace(cleaned, "")
        cleaned = PROJECT_BLOCK_UNCLOSED_REGEX.replace(cleaned, "")
        cleaned = GENERIC_CODE_BLOCK_REGEX.replace(cleaned, "")
        cleaned = UNCLOSED_CODE_BLOCK_REGEX.replace(cleaned, "")
        cleaned = Regex("(<!DOCTYPE\\s+html[\\s\\S]*?</html>|<html\\b[\\s\\S]*?</html>)", RegexOption.IGNORE_CASE)
            .replace(cleaned, "")
        cleaned = Regex("```[a-zA-Z0-9_+#.-]*").replace(cleaned, "")
        cleaned = cleaned.lines()
            .filterNot { line ->
                val trimmed = line.trim().lowercase(Locale.ROOT)
                trimmed.matches(
                    Regex("^(?:\\*\\*|#+|\\d+[.)]|//|/\\*|<!--)?\\s*`?[a-z0-9_./-]+\\.(?:html|htm|css|js|mjs|ts|tsx|jsx|kt|java|xml|py|php|sql|json|kts|gradle)`?\\s*:?\\s*(?:\\*\\*|\\*/|-->)?$")
                )
            }
            .joinToString("\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return cleaned
    }

    /**
     * Automatically splits a single monolithic HTML file containing inline `<style>` and/or `<script>`
     * blocks into separate `index.html`, `styles.css`, and `app.js` files so users always get
     * clear clickable file pins and a proper multi-file ZIP package.
     */
    fun ensureMultiFileBundle(bundle: AiProjectBundle): AiProjectBundle {
        val splitFiles = autoSplitSingleHtmlIntoFiles(bundle.files)
        if (splitFiles === bundle.files || splitFiles.size == bundle.files.size) {
            return bundle
        }
        val preview = buildInlinedWebPreview(splitFiles) ?: bundle.previewHtml
        return bundle.copy(
            type = "website",
            files = splitFiles,
            previewHtml = preview
        )
    }

    fun autoSplitSingleHtmlIntoFiles(files: List<AiProjectFile>): List<AiProjectFile> {
        if (files.size != 1) return files
        val single = files[0]
        val isHtml = single.path.endsWith(".html", ignoreCase = true) ||
            single.path.endsWith(".htm", ignoreCase = true)
        if (!isHtml) return files

        val cssParts = mutableListOf<String>()
        val jsParts = mutableListOf<String>()
        var html = single.content

        val styleRegex = Regex("<style\\b[^>]*>([\\s\\S]*?)</style>", RegexOption.IGNORE_CASE)
        val hasStyles = styleRegex.containsMatchIn(html)
        if (hasStyles) {
            html = styleRegex.replace(html) { match ->
                val css = match.groupValues[1].trim()
                if (css.length >= 12) {
                    cssParts.add(css)
                    ""
                } else {
                    match.value
                }
            }
        }

        val inlineScriptRegex = Regex("<script\\b([^>]*)>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE)
        val srcAttrRegex = Regex("\\bsrc\\s*=", RegexOption.IGNORE_CASE)
        val typeJsonRegex = Regex("\\btype\\s*=\\s*[\"']application/(?:ld\\+)?json[\"']", RegexOption.IGNORE_CASE)
        html = inlineScriptRegex.replace(html) { match ->
            val attrs = match.groupValues[1]
            val body = match.groupValues[2].trim()
            if (srcAttrRegex.containsMatchIn(attrs) || typeJsonRegex.containsMatchIn(attrs) || body.length < 12) {
                match.value
            } else {
                jsParts.add(body)
                ""
            }
        }

        if (cssParts.isEmpty() && jsParts.isEmpty()) {
            return files
        }

        val combinedCss = cssParts.joinToString("\n\n").trim()
        val combinedJs = jsParts.joinToString("\n\n").trim()
        val htmlName = if (single.path.contains('/')) single.path else "index.html"

        // Inject clean relative links into the split HTML so both Live Preview and local unzip work natively
        if (combinedCss.isNotEmpty() && !html.contains("href=\"styles.css\"", ignoreCase = true) && !html.contains("href='styles.css'", ignoreCase = true)) {
            val headClose = Regex("</head>", RegexOption.IGNORE_CASE).find(html)
            html = if (headClose != null) {
                html.replaceRange(headClose.range, "    <link rel=\"stylesheet\" href=\"styles.css\">\n</head>")
            } else {
                "<link rel=\"stylesheet\" href=\"styles.css\">\n$html"
            }
        }
        if (combinedJs.isNotEmpty() && !html.contains("src=\"app.js\"", ignoreCase = true) && !html.contains("src='app.js'", ignoreCase = true)) {
            val bodyClose = Regex("</body>", RegexOption.IGNORE_CASE).find(html)
            html = if (bodyClose != null) {
                html.replaceRange(bodyClose.range, "    <script src=\"app.js\"></script>\n</body>")
            } else {
                "$html\n<script src=\"app.js\"></script>"
            }
        }
        html = html.replace(Regex("\\n{3,}"), "\n\n").trim()

        val result = mutableListOf(
            AiProjectFile(
                path = htmlName,
                content = html,
                language = "html",
                description = single.description
            )
        )
        if (combinedCss.isNotEmpty()) {
            result.add(
                AiProjectFile(
                    path = "styles.css",
                    content = combinedCss,
                    language = "css"
                )
            )
        }
        if (combinedJs.isNotEmpty()) {
            result.add(
                AiProjectFile(
                    path = "app.js",
                    content = combinedJs,
                    language = "javascript"
                )
            )
        }
        return result
    }

    private fun parseRawUnfencedHtml(rawReply: String): Pair<String, AiProjectBundle>? {
        val docMatch = Regex("(<!DOCTYPE\\s+html[\\s\\S]*?</html>|<html\\b[\\s\\S]*?</html>)", RegexOption.IGNORE_CASE)
            .find(rawReply) ?: return null
        val rawHtml = docMatch.value.trim()
        if (rawHtml.length < 80) return null

        val prose = buildString {
            val before = rawReply.substring(0, docMatch.range.first).trim()
            val after = rawReply.substring(docMatch.range.last + 1).trim()
            if (before.isNotEmpty()) append(before)
            if (after.isNotEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append(after)
            }
        }.trim()

        val splitFiles = autoSplitSingleHtmlIntoFiles(
            listOf(AiProjectFile(path = "index.html", content = rawHtml, language = "html"))
        )
        return prose to AiProjectBundle(
            name = "gtsacm_website",
            type = "website",
            files = splitFiles,
            previewHtml = buildInlinedWebPreview(splitFiles),
            nextSteps = ""
        )
    }

    /**
     * Always resolves a playable preview HTML for website bundles, even if `previewHtml`
     * was saved as null in an older chat message.
     */
    fun resolvePreviewHtml(bundle: AiProjectBundle): String? {
        val explicit = bundle.previewHtml?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("null", ignoreCase = true)
        }
        if (explicit != null) {
            return ensureHtmlDocumentWrapper(explicit)
        }
        return buildInlinedWebPreview(bundle.files)
    }

    fun hasWebPreview(bundle: AiProjectBundle): Boolean {
        return !resolvePreviewHtml(bundle).isNullOrBlank()
    }

    fun totalLineCount(bundle: AiProjectBundle): Int {
        return bundle.files.sumOf { file -> file.content.lines().size }
    }

    fun inferFileDescription(file: AiProjectFile, isBengali: Boolean): String {
        val explicit = file.description.trim()
        if (explicit.isNotEmpty()) return explicit
        val nameLower = file.path.substringAfterLast('/').lowercase(Locale.ROOT)
        val ext = nameLower.substringAfterLast('.', "")
        return when {
            nameLower == "index.html" -> if (isBengali) "মূল পেজ, কাঠামো ও লেআউট" else "Main page structure & layout"
            ext == "html" || ext == "htm" -> if (isBengali) "ওয়েব পেজ ও কনটেন্ট কাঠামো" else "Web page markup & content"
            ext == "css" -> if (isBengali) "রঙ, ফন্ট, ডিজাইন ও রেসপন্সিভ স্টাইল" else "Colors, design & responsive styling"
            ext == "js" || ext == "mjs" || ext == "cjs" -> if (isBengali) "বাটন, ফাংশন ও ইন্টারঅ্যাক্টিভ লজিক" else "Interactive buttons & app logic"
            ext == "ts" || ext == "tsx" -> if (isBengali) "টাইপস্ক্রিপ্ট লজিক ও কম্পোনেন্ট" else "TypeScript logic & components"
            nameLower == "androidmanifest.xml" -> if (isBengali) "অ্যাপের অনুমতি ও কনফিগারেশন" else "App permissions & configuration"
            nameLower.endsWith("build.gradle.kts") || ext == "gradle" -> if (isBengali) "লাইব্রেরি ও বিল্ড সেটিংস" else "Dependencies & build settings"
            nameLower == "strings.xml" -> if (isBengali) "অ্যাপের সব লেখা ও লেবেল" else "UI text labels & strings"
            ext == "xml" -> if (isBengali) "রিসোর্স ও লেআউট ফাইল" else "Resource & layout XML"
            ext == "kt" -> if (isBengali) "অ্যান্ড্রয়েড স্ক্রিন ও মূল কোড" else "Android Kotlin source code"
            ext == "java" -> if (isBengali) "জাভা সোর্স কোড ও লজিক" else "Java source code & logic"
            ext == "py" -> if (isBengali) "পাইথন স্ক্রিপ্ট ও ব্যাকএন্ড লজিক" else "Python script & backend logic"
            ext == "php" -> if (isBengali) "সার্ভার ও ডেটাবেস লজিক" else "Server-side PHP logic"
            ext == "sql" -> if (isBengali) "ডেটাবেস টেবিল ও কুয়েরি" else "Database schema & queries"
            ext == "json" -> if (isBengali) "সেটিংস ও ডেটা কনফিগারেশন" else "Settings & JSON configuration"
            ext == "md" || ext == "txt" -> if (isBengali) "নির্দেশনা ও ডকুমেন্টেশন" else "Guide & documentation"
            else -> if (isBengali) "প্রোজেক্ট সোর্স ফাইল" else "Project source file"
        }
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
                val desc = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                AiProjectFile(path = safePath, content = content, language = lang, description = desc)
            }.distinctBy { it.path.lowercase(Locale.ROOT) }

            if (files.isEmpty()) return@runCatching null

            val inferredType = when {
                rawType.contains("web") || rawType.contains("html") || rawType.contains("site") -> "website"
                rawType.contains("android") || rawType.contains("kotlin") -> "android"
                files.any { it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".htm", ignoreCase = true) } -> "website"
                files.any { it.path.endsWith(".kt", ignoreCase = true) || it.path.endsWith("AndroidManifest.xml", ignoreCase = true) } -> "android"
                else -> "software"
            }

            val normalizedFiles = if (inferredType == "website") autoSplitSingleHtmlIntoFiles(files) else files
            val rawPreview = elem["previewHtml"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf {
                it.isNotEmpty() && !it.equals("null", ignoreCase = true)
            }
            val builtPreview = when {
                rawPreview != null -> ensureHtmlDocumentWrapper(rawPreview)
                inferredType == "website" -> buildInlinedWebPreview(normalizedFiles)
                else -> null
            }

            val nextSteps = elem["nextSteps"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            AiProjectBundle(
                name = safeName,
                type = inferredType,
                files = normalizedFiles,
                previewHtml = builtPreview,
                nextSteps = nextSteps
            )
        }.getOrNull()
    }

    private fun repairAndParseProjectJson(rawJson: String): AiProjectBundle? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return null

        parseProjectJson(trimmed)?.let { return it }

        // Trim any prose before first '{' or after last '}' and remove trailing commas
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            val sliced = trimmed.substring(firstBrace, lastBrace + 1)
                .replace(Regex(",\\s*([}\\]])"), "$1")
            parseProjectJson(sliced)?.let { return it }
        }

        // Loose state-machine extractor for truncated or slightly malformed JSON containing "path" & "content"
        return extractProjectBundleLoosely(trimmed)
    }

    private fun extractProjectBundleLoosely(rawJson: String): AiProjectBundle? {
        val files = mutableListOf<AiProjectFile>()
        val usedPaths = mutableSetOf<String>()
        val pathRegex = Regex("\"path\"\\s*:\\s*\"([^\"]{1,160})\"")
        val contentKeyRegex = Regex("\"content\"\\s*:\\s*\"")
        val langRegex = Regex("\"language\"\\s*:\\s*\"([^\"]{1,40})\"")
        val descRegex = Regex("\"description\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

        val pathMatches = pathRegex.findAll(rawJson).toList()
        pathMatches.forEachIndexed { idx, pathMatch ->
            val safePath = sanitizeRelativeFilePath(pathMatch.groupValues[1]) ?: return@forEachIndexed
            val windowEnd = if (idx + 1 < pathMatches.size) pathMatches[idx + 1].range.first else rawJson.length
            val objSlice = rawJson.substring(pathMatch.range.first, windowEnd)
            val contentStartMatch = contentKeyRegex.find(objSlice) ?: return@forEachIndexed
            val contentStart = contentStartMatch.range.last + 1
            val decoded = decodeLooseJsonString(objSlice, contentStart)
            if (decoded.isBlank()) return@forEachIndexed

            val key = safePath.lowercase(Locale.ROOT)
            if (usedPaths.add(key)) {
                val lang = langRegex.find(objSlice)?.groupValues?.get(1)?.trim()
                    ?.ifBlank { inferLanguageFromPath(safePath) }
                    ?: inferLanguageFromPath(safePath)
                val desc = descRegex.find(objSlice)?.groupValues?.get(1)?.let { unescapeJsonString(it) }.orEmpty()
                files.add(AiProjectFile(path = safePath, content = decoded, language = lang, description = desc))
            }
        }

        if (files.isEmpty()) return null

        val nameMatch = Regex("\"name\"\\s*:\\s*\"([^\"]{1,80})\"").find(rawJson)
        val typeMatch = Regex("\"type\"\\s*:\\s*\"([^\"]{1,30})\"").find(rawJson)
        val nextStepsMatch = Regex("\"nextSteps\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(rawJson)
        val safeName = sanitizeFolderName(nameMatch?.groupValues?.get(1)?.trim().orEmpty().ifBlank { "gtsacm_project" })
        val rawType = typeMatch?.groupValues?.get(1)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val inferredType = when {
            rawType.contains("web") || rawType.contains("html") || rawType.contains("site") -> "website"
            rawType.contains("android") || rawType.contains("kotlin") -> "android"
            files.any { it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".htm", ignoreCase = true) } -> "website"
            files.any { it.path.endsWith(".kt", ignoreCase = true) || it.path.endsWith("AndroidManifest.xml", ignoreCase = true) } -> "android"
            else -> "software"
        }
        val normalizedFiles = if (inferredType == "website") autoSplitSingleHtmlIntoFiles(files) else files
        return AiProjectBundle(
            name = safeName,
            type = inferredType,
            files = normalizedFiles,
            previewHtml = if (inferredType == "website") buildInlinedWebPreview(normalizedFiles) else null,
            nextSteps = nextStepsMatch?.groupValues?.get(1)?.let { unescapeJsonString(it) }.orEmpty()
        )
    }

    private fun decodeLooseJsonString(source: String, startIndex: Int): String {
        val sb = StringBuilder()
        var i = startIndex
        while (i < source.length) {
            val ch = source[i]
            if (ch == '\\' && i + 1 < source.length) {
                val next = source[i + 1]
                when (next) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'u' -> {
                        if (i + 5 < source.length) {
                            val hex = source.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                            } else {
                                sb.append(next); i += 2
                            }
                        } else {
                            sb.append(next); i += 2
                        }
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else if (ch == '"') {
                // Only treat as string terminator if followed by whitespace + ',' / '}' / ']' or EOF
                val lookAhead = source.substring(i + 1).trimStart()
                if (lookAhead.isEmpty() || lookAhead[0] == ',' || lookAhead[0] == '}' || lookAhead[0] == ']') {
                    break
                }
                // Likely an unescaped quote inside HTML/JS attribute; keep it and continue
                sb.append(ch)
                i += 1
            } else {
                sb.append(ch)
                i += 1
            }
        }
        return sb.toString()
    }

    private fun unescapeJsonString(raw: String): String {
        return decodeLooseJsonString("$raw\"", 0)
    }

    private fun parseFallbackNamedFiles(rawReply: String): Pair<String, AiProjectBundle>? {
        val closedMatches = GENERIC_CODE_BLOCK_REGEX.findAll(rawReply).toList()
        val allMatches = if (closedMatches.isNotEmpty()) {
            val tailStart = closedMatches.last().range.last + 1
            val tailUnclosed = if (tailStart < rawReply.length) {
                UNCLOSED_CODE_BLOCK_REGEX.find(rawReply, startIndex = tailStart)
            } else null
            if (tailUnclosed != null) {
                closedMatches + listOf(tailUnclosed)
            } else {
                closedMatches
            }
        } else {
            val singleUnclosed = UNCLOSED_CODE_BLOCK_REGEX.find(rawReply)
            if (singleUnclosed != null) listOf(singleUnclosed) else emptyList()
        }
        if (allMatches.isEmpty()) return null

        val fileNameRegex = Regex("([a-zA-Z0-9_./-]+\\.(?:html|htm|css|js|mjs|ts|tsx|jsx|json|kt|java|xml|kts|py|php|sql|md|txt|gradle))", RegexOption.IGNORE_CASE)
        val extracted = mutableListOf<AiProjectFile>()
        val usedPaths = mutableSetOf<String>()

        allMatches.forEachIndexed { idx, match ->
            val infoHeader = match.groupValues[1].trim()
            val headerTokens = infoHeader.split(Regex("\\s+")).filter { it.isNotBlank() }
            val rawLangToken = headerTokens.firstOrNull().orEmpty().lowercase(Locale.ROOT)
            val lang = if (rawLangToken.contains('.')) {
                inferLanguageFromPath(rawLangToken)
            } else {
                rawLangToken
            }
            val code = match.groupValues[2].trimEnd('\r', '\n')
            if (code.isBlank() || rawLangToken == "gtsacm_project") return@forEachIndexed

            // 1) Filename right in the fence info header (e.g. ```html index.html or ```index.html)
            val headerFileName = fileNameRegex.find(infoHeader)?.groupValues?.get(1)
            // 2) Filename in first 2 lines comment inside the snippet (e.g. <!-- index.html -->, /* styles.css */, // app.js)
            val topLines = code.lineSequence().take(2).joinToString("\n")
            val innerCommentFileName = fileNameRegex.find(topLines)?.groupValues?.get(1)
            // 3) Filename in the 220-character lookback before the fence
            val safeRangeStart = match.range.first.coerceIn(0, rawReply.length)
            val lookbackStart = (safeRangeStart - 220).coerceAtLeast(0)
            val beforeSnippet = rawReply.substring(lookbackStart, safeRangeStart)
            val lookbackFileName = fileNameRegex.findAll(beforeSnippet).lastOrNull()?.groupValues?.get(1)

            val candidateName = headerFileName ?: innerCommentFileName ?: lookbackFileName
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

        val isSingleStandaloneHtml = extracted.size == 1 &&
            (extracted[0].path.endsWith(".html", ignoreCase = true) || extracted[0].path.endsWith(".htm", ignoreCase = true)) &&
            (extracted[0].content.contains("<html", ignoreCase = true) ||
                extracted[0].content.contains("<!doctype", ignoreCase = true) ||
                extracted[0].content.contains("<body", ignoreCase = true) ||
                extracted[0].content.contains("<style", ignoreCase = true) ||
                extracted[0].content.contains("<div", ignoreCase = true))

        val isSingleSubstantialAppFile = extracted.size == 1 && run {
            val single = extracted[0]
            val lineCount = single.content.lines().size
            val ext = single.path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val isAppExt = ext in setOf("tsx", "jsx", "ts", "js", "mjs", "css", "kt", "java", "py", "php", "xml", "sql")
            val hasStructure = single.content.contains("export default", ignoreCase = false) ||
                single.content.contains("function ", ignoreCase = false) ||
                single.content.contains("class ", ignoreCase = false) ||
                single.content.contains("fun ", ignoreCase = false) ||
                single.content.contains("return (", ignoreCase = false) ||
                single.content.contains("<div", ignoreCase = true) ||
                single.content.contains("<header", ignoreCase = true) ||
                single.content.contains("import React", ignoreCase = true)
            isAppExt && (lineCount >= 12 || (single.content.length >= 260 && hasStructure))
        }

        if (extracted.size < 2 && !isSingleStandaloneHtml && !isSingleSubstantialAppFile) return null

        val isWeb = extracted.any { it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".htm", ignoreCase = true) }
        val isAndroid = extracted.any {
            it.path.endsWith(".kt", ignoreCase = true) ||
                it.path.endsWith("AndroidManifest.xml", ignoreCase = true)
        }
        val type = when {
            isWeb -> "website"
            isAndroid -> "android"
            else -> "software"
        }

        val finalFiles = if (isWeb) autoSplitSingleHtmlIntoFiles(extracted) else extracted
        return stripResidualCodeForProjectChat(rawReply) to AiProjectBundle(
            name = "gtsacm_ai_project",
            type = type,
            files = finalFiles,
            previewHtml = if (isWeb) buildInlinedWebPreview(finalFiles) else null,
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
            it.path.endsWith(".html", ignoreCase = true) || it.path.endsWith(".htm", ignoreCase = true)
        } ?: return null

        var html = htmlFile.content
        val baseDir = htmlFile.path.substringBeforeLast('/', "")
        val inlinedPaths = mutableSetOf<String>()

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

        // Inline <link ... rel="stylesheet" ... href="..."> regardless of attribute order
        val linkTagRegex = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        val relStylesheetRegex = Regex("rel\\s*=\\s*[\"']stylesheet[\"']", RegexOption.IGNORE_CASE)
        val hrefRegex = Regex("href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        html = linkTagRegex.replace(html) { m ->
            val tag = m.value
            if (!relStylesheetRegex.containsMatchIn(tag)) return@replace tag
            val href = hrefRegex.find(tag)?.groupValues?.get(1).orEmpty()
            val cssFile = findReferencedFile(href)
            if (cssFile != null) {
                inlinedPaths.add(cssFile.path.lowercase(Locale.ROOT))
                "<style>\n${cssFile.content}\n</style>"
            } else {
                tag
            }
        }

        // Inline <script ... src="..."></script> regardless of extra attributes (defer/async/type)
        val scriptTagRegex = Regex("<script\\b([^>]*)>\\s*</script>", RegexOption.IGNORE_CASE)
        val srcRegex = Regex("\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        html = scriptTagRegex.replace(html) { m ->
            val attrs = m.groupValues[1]
            val src = srcRegex.find(attrs)?.groupValues?.get(1).orEmpty()
            val jsFile = findReferencedFile(src)
            if (jsFile != null) {
                inlinedPaths.add(jsFile.path.lowercase(Locale.ROOT))
                "<script>\n${jsFile.content}\n</script>"
            } else {
                m.value
            }
        }

        // Safety fallback: inject any unlinked local CSS/JS files so styling & button logic still run.
        val extraCss = files.filter {
            it.path.endsWith(".css", ignoreCase = true) && it.path.lowercase(Locale.ROOT) !in inlinedPaths
        }
        val extraJs = files.filter {
            (it.path.endsWith(".js", ignoreCase = true) || it.path.endsWith(".mjs", ignoreCase = true)) &&
                it.path.lowercase(Locale.ROOT) !in inlinedPaths
        }

        html = ensureHtmlDocumentWrapper(html)

        if (extraCss.isNotEmpty()) {
            val cssBlock = extraCss.joinToString("\n") { "<style>\n${it.content}\n</style>" }
            val headEnd = Regex("</head>", RegexOption.IGNORE_CASE).find(html)
            html = if (headEnd != null) {
                html.replaceRange(headEnd.range, "$cssBlock\n</head>")
            } else {
                "$cssBlock\n$html"
            }
        }

        if (extraJs.isNotEmpty()) {
            val jsBlock = extraJs.joinToString("\n") { "<script>\n${it.content}\n</script>" }
            val bodyEnd = Regex("</body>", RegexOption.IGNORE_CASE).find(html)
            html = if (bodyEnd != null) {
                html.replaceRange(bodyEnd.range, "$jsBlock\n</body>")
            } else {
                "$html\n$jsBlock"
            }
        }

        return html
    }

    private fun ensureHtmlDocumentWrapper(rawHtml: String): String {
        val trimmed = rawHtml.trim()
        if (trimmed.isEmpty()) return trimmed
        val hasHtmlTag = trimmed.contains("<html", ignoreCase = true)
        val hasHeadTag = trimmed.contains("<head", ignoreCase = true)
        val hasViewport = trimmed.contains("name=\"viewport\"", ignoreCase = true) ||
            trimmed.contains("name='viewport'", ignoreCase = true)
        val defaultMeta = "<meta charset=\"UTF-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">"

        return when {
            !hasHtmlTag -> {
                "<!DOCTYPE html>\n<html lang=\"bn\">\n<head>\n$defaultMeta\n</head>\n<body>\n$trimmed\n</body>\n</html>"
            }
            !hasHeadTag -> {
                val m = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).find(trimmed)
                if (m != null) trimmed.replaceRange(m.range, "${m.value}\n<head>\n$defaultMeta\n</head>")
                else trimmed
            }
            !hasViewport -> {
                val m = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(trimmed)
                if (m != null) trimmed.replaceRange(m.range, "${m.value}\n$defaultMeta")
                else trimmed
            }
            else -> trimmed
        }
    }

    suspend fun createShareableZipFile(
        context: Context,
        bundle: AiProjectBundle
    ): File? = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedBundle = ensureMultiFileBundle(bundle)
            val downloadsCacheDir = File(context.cacheDir, "downloads").apply { mkdirs() }
            val folderName = sanitizeFolderName(normalizedBundle.name.ifBlank { "gtsacm_project" })
            val zipFile = File(downloadsCacheDir, "${folderName}.zip")
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                val seenEntries = mutableSetOf<String>()
                normalizedBundle.files.forEach { projectFile ->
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
            "tsx" -> "app/page.tsx"
            "jsx" -> "App.jsx"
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
