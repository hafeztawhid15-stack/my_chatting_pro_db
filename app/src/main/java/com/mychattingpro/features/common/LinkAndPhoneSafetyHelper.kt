package com.mychattingpro.features.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.R
import com.mychattingpro.core.common.findActivity
import java.net.URI
import java.util.Locale

enum class LinkSafetyLevel {
    SAFE,
    CAUTION,
    DANGEROUS
}

data class LinkSafetyResult(
    val originalInput: String,
    val normalizedUrl: String,
    val host: String,
    val level: LinkSafetyLevel,
    val isValidWebUrl: Boolean,
    val reasons: List<String>
)

sealed interface MessageToken {
    data class Plain(val text: String) : MessageToken
    data class Url(val display: String, val url: String) : MessageToken
    data class Phone(val display: String, val dialNumber: String) : MessageToken
}

object LinkAndPhoneSafetyHelper {

    private val DANGEROUS_SCHEMES = setOf("javascript:", "data:", "file:", "content:", "intent:", "vbscript:", "about:")

    private val URL_REGEX = Regex(
        """(?i)\b((?:https?://|www\.)[^\s<>"'`{}\[\]|\\^]+)"""
    )

    // Matches Bangladesh mobile numbers (01XXXXXXXXX, +8801XXXXXXXXX, 8801XXXXXXXXX with optional spaces/dashes)
    // and general international phone numbers (+XXXXXXXXXXX, 7 to 15 digits with optional spaces/dashes).
    // Carefully avoids years (2026), clock times (12:30), or short IDs.
    private val PHONE_REGEX = Regex(
        """(?<![\w:/.-])(\+?\d{1,3}[\s-]?\(?\d{2,4}\)?[\s-]?\d{3,4}[\s-]?\d{3,4}|\+?880[\s-]?1[3-9]\d{2}[\s-]?\d{6}|01[3-9]\d{2}[\s-]?\d{6}|01[3-9]\d{8})(?![\w./-])"""
    )

    private val IPV4_REGEX = Regex("""^\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}$""")

    private val HIGH_RISK_TLDS = setOf(
        "xyz", "top", "click", "gq", "tk", "ml", "cf", "ga", "buzz", "loan",
        "work", "support", "rest", "zip", "mov", "quest", "sbs", "cfd", "icu",
        "cyou", "monster", "club", "info", "cam", "lat", "kim", "pw"
    )

    private val SHORTENER_DOMAINS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "cutt.ly", "rb.gy", "is.gd",
        "shorturl.at", "goo.gl", "ow.ly", "buff.ly", "tiny.cc", "rebrand.ly",
        "short.io", "s.id", "v.gd", "lnkd.in", "shrtco.de"
    )

    private val DANGEROUS_DOWNLOAD_EXTS = listOf(
        ".apk", ".exe", ".bat", ".cmd", ".scr", ".msi", ".vbs", ".ps1", ".jar", ".dmg"
    )

    private val PHISHING_KEYWORDS = listOf(
        "verify", "login", "signin", "sign-in", "log-in", "account", "secure",
        "update", "kyc", "suspend", "blocked", "unlock", "recover", "confirm",
        "bonus", "free", "claim", "prize", "winner", "reward", "gift", "giveaway",
        "lottery", "offer", "cashback", "otp", "pin", "password", "passcode",
        "bank", "wallet", "airdrop", "crypto", "jackpot", "urgent",
        "বোনাস", "লটারি", "পুরস্কার", "ফ্রি", "অফার", "টাকা", "পিন", "ওটিপি"
    )

    // Brand keyword -> official domain suffixes allowed to legitimately use that brand name.
    private val BRAND_OFFICIAL_DOMAINS: Map<String, List<String>> = mapOf(
        "bkash" to listOf("bkash.com", "bka.sh"),
        "nagad" to listOf("nagad.com.bd"),
        "rocket" to listOf("dutchbanglabank.com"),
        "upay" to listOf("upaybd.com"),
        "daraz" to listOf("daraz.com.bd", "daraz.com"),
        "pathao" to listOf("pathao.com"),
        "shohoz" to listOf("shohoz.com"),
        "islami" to listOf("islamibankbd.com"),
        "bracbank" to listOf("bracbank.com"),
        "sonalibank" to listOf("sonalibank.com.bd"),
        "dutchbangla" to listOf("dutchbanglabank.com"),
        "google" to listOf("google.com", "google.com.bd", "googleapis.com", "googleusercontent.com", "g.co", "youtu.be"),
        "gmail" to listOf("google.com", "gmail.com"),
        "youtube" to listOf("youtube.com", "youtu.be", "google.com"),
        "facebook" to listOf("facebook.com", "fb.com", "fb.watch", "fb.me", "meta.com"),
        "whatsapp" to listOf("whatsapp.com", "wa.me"),
        "instagram" to listOf("instagram.com", "ig.me"),
        "telegram" to listOf("telegram.org", "t.me"),
        "tiktok" to listOf("tiktok.com", "vm.tiktok.com"),
        "paypal" to listOf("paypal.com", "paypal.me"),
        "amazon" to listOf("amazon.com", "amzn.to", "amazon.in"),
        "apple" to listOf("apple.com", "icloud.com"),
        "microsoft" to listOf("microsoft.com", "live.com", "outlook.com", "office.com"),
        "netflix" to listOf("netflix.com"),
        "binance" to listOf("binance.com"),
        "imo" to listOf("imo.im")
    )

    private val TRUSTED_COMMON_DOMAINS = setOf(
        "google.com", "google.com.bd", "youtube.com", "youtu.be", "facebook.com",
        "fb.com", "fb.watch", "whatsapp.com", "wa.me", "instagram.com", "telegram.org",
        "t.me", "tiktok.com", "wikipedia.org", "github.com", "microsoft.com", "apple.com",
        "amazon.com", "bkash.com", "nagad.com.bd", "daraz.com.bd", "prothomalo.com",
        "bbc.com", "bbc.co.uk", "thedailystar.net", "bdnews24.com", "play.google.com",
        "sites.google.com", "drive.google.com", "docs.google.com", "maps.google.com",
        "linkedin.com", "x.com", "twitter.com", "reddit.com", "openai.com", "cloudflare.com"
    )

    fun analyzeUrl(rawInput: String, isBengali: Boolean): LinkSafetyResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return LinkSafetyResult(
                originalInput = rawInput,
                normalizedUrl = "",
                host = "",
                level = LinkSafetyLevel.DANGEROUS,
                isValidWebUrl = false,
                reasons = listOf(
                    if (isBengali) "কোনো লিংক দেওয়া হয়নি।" else "No link was entered."
                )
            )
        }

        val lowerInput = trimmed.lowercase(Locale.ROOT)
        if (DANGEROUS_SCHEMES.any { lowerInput.startsWith(it) }) {
            return LinkSafetyResult(
                originalInput = rawInput,
                normalizedUrl = trimmed,
                host = "",
                level = LinkSafetyLevel.DANGEROUS,
                isValidWebUrl = false,
                reasons = listOf(
                    if (isBengali) "এই ধরনের স্ক্রিপ্ট বা লোকাল ফাইল লিংক নিরাপদ নয়।"
                    else "This script or local file link scheme is unsafe."
                )
            )
        }

        val withScheme = when {
            lowerInput.startsWith("http://") || lowerInput.startsWith("https://") -> trimmed
            lowerInput.startsWith("www.") || (trimmed.contains('.') && !trimmed.contains(' ')) -> "https://$trimmed"
            else -> {
                return LinkSafetyResult(
                    originalInput = rawInput,
                    normalizedUrl = trimmed,
                    host = "",
                    level = LinkSafetyLevel.DANGEROUS,
                    isValidWebUrl = false,
                    reasons = listOf(
                        if (isBengali) "এটি সঠিক ওয়েব লিংক নয়। দয়া করে পুরো লিংকটি পেস্ট করুন।"
                        else "This does not look like a valid web link. Please paste the full URL."
                    )
                )
            }
        }

        val parsedUri = runCatching { URI(withScheme) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = parsedUri?.host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
        val rawAuthority = parsedUri?.rawAuthority.orEmpty()
        val pathAndQuery = ((parsedUri?.path.orEmpty()) + "?" + (parsedUri?.query.orEmpty())).lowercase(Locale.ROOT)
        val port = parsedUri?.port ?: -1

        if ((scheme != "http" && scheme != "https") || host.isBlank() || !host.contains('.')) {
            return LinkSafetyResult(
                originalInput = rawInput,
                normalizedUrl = withScheme,
                host = host,
                level = LinkSafetyLevel.DANGEROUS,
                isValidWebUrl = false,
                reasons = listOf(
                    if (isBengali) "লিংকের ঠিকানাটি (ডোমেইন) সঠিক নয় বা সন্দেহজনকভাবে তৈরি করা হয়েছে।"
                    else "The link domain is invalid or malformed."
                )
            )
        }

        val dangerReasons = mutableListOf<String>()
        val cautionReasons = mutableListOf<String>()

        // 1. Userinfo "@" spoofing trick (e.g. https://bkash.com@evil.xyz)
        if (rawAuthority.contains('@') || withScheme.substringBefore("/", missingDelimiterValue = withScheme).contains('@')) {
            dangerReasons.add(
                if (isBengali) "লিংকে '@' চিহ্ন দিয়ে আসল ওয়েবসাইটের নাম লুকানোর চেষ্টা করা হয়েছে।"
                else "Uses '@' trick to disguise the real destination website."
            )
        }

        // 2. Direct IP address host
        if (IPV4_REGEX.matches(host) || host.contains(':')) {
            dangerReasons.add(
                if (isBengali) "নামের বদলে সরাসরি IP নম্বর ব্যবহার করা হয়েছে — এটি প্রায়ই ভুয়া বা ফিশিং লিংক হয়।"
                else "Uses a raw IP address instead of a proper domain name."
            )
        }

        // 3. Punycode / Homoglyph lookalike attack
        if (host.contains("xn--")) {
            dangerReasons.add(
                if (isBengali) "লিংকে নকল অক্ষর (Punycode) ব্যবহার করা হয়েছে, যা আসল সাইটের মতো দেখতে ভুয়া সাইট হতে পারে।"
                else "Contains punycode characters that may impersonate a trusted site."
            )
        }

        // 4. Dangerous executable/APK file download
        val purePath = parsedUri?.path?.lowercase(Locale.ROOT).orEmpty()
        val matchedExt = DANGEROUS_DOWNLOAD_EXTS.firstOrNull { purePath.endsWith(it) }
        if (matchedExt != null) {
            val isOfficialStore = hostMatchesDomain(host, "play.google.com") || hostMatchesDomain(host, "github.com")
            if (!isOfficialStore) {
                dangerReasons.add(
                    if (isBengali) "এই লিংক থেকে সরাসরি ক্ষতিকর ফাইল ($matchedExt) ডাউনলোড হতে পারে — সাবধান থাকুন।"
                    else "Links directly to an executable/app file ($matchedExt) from an unverified source."
                )
            }
        }

        // 5. Brand impersonation / fake lookalike domain (boundary-safe to prevent false positives)
        val domainTokens = host.split('.', '-').filter { it.isNotBlank() }
        BRAND_OFFICIAL_DOMAINS.forEach { (brand, officialDomains) ->
            val mentionsBrand = domainTokens.any { token ->
                token == brand ||
                    (brand.length >= 4 && token.contains(brand)) ||
                    (token.startsWith(brand) && token.removePrefix(brand).all { it.isDigit() })
            }
            if (mentionsBrand) {
                val isLegitOfficial = officialDomains.any { hostMatchesDomain(host, it) }
                if (!isLegitOfficial) {
                    val prettyBrand = brand.replaceFirstChar { it.titlecase(Locale.ROOT) }
                    dangerReasons.add(
                        if (isBengali) "এটি '$prettyBrand'-এর আসল ওয়েবসাইট নয়! নকল নাম ব্যবহার করে প্রতারণার চেষ্টা হতে পারে।"
                        else "Impersonates '$prettyBrand' using an unofficial domain ($host)."
                    )
                }
            }
        }

        // 6. High-risk free/spam TLDs
        val tld = host.substringAfterLast('.', "")
        if (tld in HIGH_RISK_TLDS) {
            cautionReasons.add(
                if (isBengali) "এই ডোমেইন এক্সটেনশন (.$tld) প্রায়ই ভুয়া বা প্রতারণামূলক লিংকে বেশি ব্যবহৃত হয়।"
                else "Uses a high-risk domain extension (.$tld) commonly seen in scam links."
            )
        }

        // 7. URL shorteners hide the real destination
        if (SHORTENER_DOMAINS.any { hostMatchesDomain(host, it) }) {
            cautionReasons.add(
                if (isBengali) "এটি একটি শর্ট লিংক — আসল ওয়েবসাইটটি লুকানো আছে। না চিনলে ওপেন করবেন না।"
                else "This is a shortened URL that hides the real destination."
            )
        }

        // 8. Unencrypted HTTP
        if (scheme == "http") {
            cautionReasons.add(
                if (isBengali) "এই লিংকে নিরাপদ HTTPS নেই (সাধারণ HTTP) — কোনো পাসওয়ার্ড বা তথ্য দেবেন না।"
                else "Uses unencrypted HTTP instead of secure HTTPS."
            )
        }

        // 9. Non-standard port
        if (port != -1 && port != 80 && port != 443) {
            cautionReasons.add(
                if (isBengali) "অস্বাভাবিক পোর্ট নম্বর (:$port) ব্যবহার করা হয়েছে।"
                else "Uses a non-standard port (:$port)."
            )
        }

        // 10. Excessive subdomains (e.g. a.b.c.d.evil.com)
        val domainLabels = host.split('.').filter { it.isNotBlank() }
        if (domainLabels.size >= 5) {
            cautionReasons.add(
                if (isBengali) "লিংকে অস্বাভাবিকভাবে অনেকগুলো সাব-ডোমেইন আছে, যা বিভ্রান্ত করার জন্য ব্যবহৃত হতে পারে।"
                else "Contains unusually many subdomains to disguise the real host."
            )
        }

        // 11. Phishing/scam keywords in host or path (for non-trusted domains)
        val isTrustedDomain = TRUSTED_COMMON_DOMAINS.any { hostMatchesDomain(host, it) }
        if (!isTrustedDomain) {
            val matchedKeywords = PHISHING_KEYWORDS.filter { kw ->
                host.contains(kw) || pathAndQuery.contains(kw)
            }.distinct()
            if (matchedKeywords.isNotEmpty()) {
                val sampleKw = matchedKeywords.take(3).joinToString(", ")
                if (matchedKeywords.size >= 2 || tld in HIGH_RISK_TLDS || scheme == "http") {
                    dangerReasons.add(
                        if (isBengali) "ফিশিং বা প্রতারণামূলক শব্দ পাওয়া গেছে ($sampleKw) — কোনো পিন, ওটিপি বা পাসওয়ার্ড দেবেন না।"
                        else "Suspicious phishing/scam keywords found ($sampleKw)."
                    )
                } else {
                    cautionReasons.add(
                        if (isBengali) "সন্দেহজনক শব্দ পাওয়া গেছে ($sampleKw) — যাচাই না করে তথ্য দেবেন না।"
                        else "Contains sensitive keyword ($sampleKw); verify before entering any data."
                    )
                }
            }
        }

        // 12. Excessive hyphens / very long obfuscated URL
        if (host.count { it == '-' } >= 4 || withScheme.length > 260) {
            cautionReasons.add(
                if (isBengali) "লিংকটি অস্বাভাবিকভাবে দীর্ঘ বা অনেক হাইফেনযুক্ত।"
                else "The URL is unusually long or heavily hyphenated."
            )
        }

        val finalLevel = when {
            dangerReasons.isNotEmpty() -> LinkSafetyLevel.DANGEROUS
            cautionReasons.size >= 2 -> LinkSafetyLevel.DANGEROUS
            cautionReasons.isNotEmpty() -> LinkSafetyLevel.CAUTION
            else -> LinkSafetyLevel.SAFE
        }

        val allReasons = (dangerReasons + cautionReasons).ifEmpty {
            listOf(
                if (isTrustedDomain) {
                    if (isBengali) "পরিচিত ও বিশ্বস্ত HTTPS ওয়েবসাইট — কোনো ঝুঁকিপূর্ণ চিহ্ন পাওয়া যায়নি।"
                    else "Known trusted HTTPS domain with no suspicious indicators found."
                } else {
                    if (isBengali) "নিরাপদ HTTPS লিংক — প্রাথমিক পরীক্ষায় কোনো ভুয়া বা ঝুঁকিপূর্ণ চিহ্ন পাওয়া যায়নি।"
                    else "Secure HTTPS link — no obvious phishing or scam signs detected."
                }
            )
        }

        return LinkSafetyResult(
            originalInput = rawInput,
            normalizedUrl = withScheme,
            host = host,
            level = finalLevel,
            isValidWebUrl = true,
            reasons = allReasons
        )
    }

    private fun hostMatchesDomain(host: String, domain: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        val d = domain.lowercase(Locale.ROOT)
        return h == d || h.endsWith(".$d")
    }

    /**
     * Splits message text into Plain, Url, and Phone tokens cleanly with zero overlapping ranges.
     */
    fun parseMessageInteractiveTokens(text: String): List<MessageToken> {
        if (text.isBlank()) return emptyList()

        data class MatchSpan(val start: Int, val end: Int, val token: MessageToken)

        val spans = mutableListOf<MatchSpan>()

        // 1) Detect URLs first (highest priority)
        URL_REGEX.findAll(text).forEach { match ->
            var rawUrl = match.value
            var endIdx = match.range.last + 1
            // Strip common trailing punctuation from URL display
            while (rawUrl.isNotEmpty() && rawUrl.last() in charArrayOf('.', ',', '!', '?', ';', ':', ')', ']', '।')) {
                if (rawUrl.last() == ')' && rawUrl.count { it == '(' } >= rawUrl.count { it == ')' }) {
                    break
                }
                rawUrl = rawUrl.dropLast(1)
                endIdx -= 1
            }
            if (rawUrl.length >= 4 && rawUrl.contains('.')) {
                val normalized = if (rawUrl.lowercase(Locale.ROOT).startsWith("http://") ||
                    rawUrl.lowercase(Locale.ROOT).startsWith("https://")
                ) {
                    rawUrl
                } else {
                    "https://$rawUrl"
                }
                spans.add(MatchSpan(match.range.first, endIdx, MessageToken.Url(rawUrl, normalized)))
            }
        }

        fun overlapsExisting(start: Int, end: Int): Boolean {
            return spans.any { start < it.end && end > it.start }
        }

        // 2) Detect phone numbers outside URL ranges
        PHONE_REGEX.findAll(text).forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            if (overlapsExisting(start, end)) return@forEach
            val display = match.value.trim()
            val digitsOnly = display.filter { it.isDigit() }
            // Valid mobile/phone numbers have 7 to 15 digits (avoid short numbers, years, or IDs)
            if (digitsOnly.length !in 7..15) return@forEach
            // Avoid matching plain IP-like strings or dates (e.g., 2026-12-31)
            if (display.matches(Regex("""^\d{4}-\d{1,2}-\d{1,2}$"""))) return@forEach
            if (display.matches(Regex("""^\d{1,2}-\d{1,2}-\d{4}$"""))) return@forEach
            // For numbers without '+' and not starting with '0', require at least 10 digits to avoid order IDs
            val startsWithPlus = display.startsWith("+")
            val startsWithZero = display.startsWith("0")
            if (!startsWithPlus && !startsWithZero && digitsOnly.length < 10) return@forEach

            val dialNumber = normalizeDialNumber(display)
            if (dialNumber.length >= 7) {
                spans.add(MatchSpan(start, end, MessageToken.Phone(display, dialNumber)))
            }
        }

        if (spans.isEmpty()) {
            return listOf(MessageToken.Plain(text))
        }

        spans.sortBy { it.start }
        val result = mutableListOf<MessageToken>()
        var cursor = 0
        for (span in spans) {
            if (span.start < cursor) continue
            if (span.start > cursor) {
                result.add(MessageToken.Plain(text.substring(cursor, span.start)))
            }
            result.add(span.token)
            cursor = span.end
        }
        if (cursor < text.length) {
            result.add(MessageToken.Plain(text.substring(cursor)))
        }
        return result
    }

    fun normalizeDialNumber(raw: String): String {
        val cleaned = raw.trim()
        val hasPlus = cleaned.startsWith("+")
        val digits = cleaned.filter { it.isDigit() }
        return if (hasPlus) "+$digits" else digits
    }

    fun openSafeBrowser(context: Context, rawUrl: String) {
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val safeUrl = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            DANGEROUS_SCHEMES.any { lower.startsWith(it) } -> return
            else -> "https://$trimmed"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            if (context.findActivity() == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(
                context,
                context.getString(R.string.err_no_browser),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun openDialPad(context: Context, rawPhone: String) {
        val cleanNumber = normalizeDialNumber(rawPhone)
        if (cleanNumber.isBlank()) return
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanNumber")).apply {
            if (context.findActivity() == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(
                context,
                context.getString(R.string.dialpad_open_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
