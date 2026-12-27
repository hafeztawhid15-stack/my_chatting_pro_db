package com.mychattingpro.core.localization

import java.util.Locale

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val flagEmoji: String,
    val isRtl: Boolean
) {
    BENGALI("bn", "বাংলা", "🇧🇩", false),
    ENGLISH("en", "English", "🇬🇧", false),
    ARABIC("ar", "العربية", "🇸🇦", true),
    URDU("ur", "اردو", "🇵🇰", true),
    CHINESE("zh", "中文", "🇨🇳", false),
    KOREAN("ko", "한국어", "🇰🇷", false),
    HINDI("hi", "हिन्दी", "🇮🇳", false),
    JAPANESE("ja", "日本語", "🇯🇵", false),
    VIETNAMESE("vi", "Tiếng Việt", "🇻🇳", false),
    RUSSIAN("ru", "Русский", "🇷🇺", false),
    FRENCH("fr", "Français", "🇫🇷", false),
    SPANISH_ARGENTINA("es-AR", "Español (Argentina)", "🇦🇷", false),
    PORTUGUESE_BRAZIL("pt-BR", "Português (Brasil)", "🇧🇷", false),
    PORTUGUESE("pt-PT", "Português (Portugal)", "🇵🇹", false),
    DUTCH("nl", "Nederlands", "🇳🇱", false),
    GERMAN("de", "Deutsch", "🇩🇪", false),
    ITALIAN("it", "Italiano", "🇮🇹", false),
    MALAY("ms", "Bahasa Melayu", "🇲🇾", false),
    NEPALI("ne", "नेपाली", "🇳🇵", false),
    ARABIC_BAHRAIN("ar-BH", "العربية (البحرين)", "🇧🇭", true),
    MALAY_BRUNEI("ms-BN", "Bahasa Melayu (Brunei)", "🇧🇳", false),
    ARABIC_QATAR("ar-QA", "العربية (قطر)", "🇶🇦", true),
    ARABIC_UAE("ar-AE", "العربية (الإمارات)", "🇦🇪", true),
    ARABIC_KUWAIT("ar-KW", "العربية (الكويت)", "🇰🇼", true),

    // Requested additions
    INDONESIAN("id", "Bahasa Indonesia", "🇮🇩", false),
    SPANISH_SPAIN("es-ES", "Español (España)", "🇪🇸", false),
    CROATIAN("hr", "Hrvatski", "🇭🇷", false),
    POLISH("pl", "Polski", "🇵🇱", false),
    FINNISH("fi", "Suomi", "🇫🇮", false),
    ICELANDIC("is", "Íslenska", "🇮🇸", false),
    IRISH("ga", "Gaeilge", "🇮🇪", false),
    SPANISH_COSTA_RICA("es-CR", "Español (Costa Rica)", "🇨🇷", false),
    ENGLISH_AUSTRALIA("en-AU", "English (Australia)", "🇦🇺", false),
    GERMAN_AUSTRIA("de-AT", "Deutsch (Österreich)", "🇦🇹", false),
    AFRIKAANS("af", "Afrikaans", "🇿🇦", false),
    KOREAN_NORTH("ko-KP", "조선말 (조선)", "🇰🇵", false),
    THAI("th", "ไทย", "🇹🇭", false),
    HEBREW("he", "עברית", "🇮🇱", true),
    TAMIL("ta", "தமிழ்", "🇮🇳", false),

    // Additional major world languages
    TURKISH("tr", "Türkçe", "🇹🇷", false),
    PERSIAN("fa", "فارسی", "🇮🇷", true),
    UKRAINIAN("uk", "Українська", "🇺🇦", false),
    SWEDISH("sv", "Svenska", "🇸🇪", false),
    GREEK("el", "Ελληνικά", "🇬🇷", false),
    FILIPINO("tl", "Filipino", "🇵🇭", false),
    SWAHILI("sw", "Kiswahili", "🇰🇪", false),
    ROMANIAN("ro", "Română", "🇷🇴", false),
    CZECH("cs", "Čeština", "🇨🇿", false),
    HUNGARIAN("hu", "Magyar", "🇭🇺", false);

    val displayLabelWithFlag: String
        get() = "$flagEmoji $nativeLabel"

    val speechLocaleTag: String
        get() = when (this) {
            BENGALI -> "bn-BD"
            ENGLISH -> "en-US"
            ARABIC -> "ar"
            URDU -> "ur-PK"
            CHINESE -> "zh-CN"
            KOREAN -> "ko-KR"
            HINDI -> "hi-IN"
            JAPANESE -> "ja-JP"
            VIETNAMESE -> "vi-VN"
            RUSSIAN -> "ru-RU"
            FRENCH -> "fr-FR"
            SPANISH_ARGENTINA -> "es-AR"
            PORTUGUESE_BRAZIL -> "pt-BR"
            PORTUGUESE -> "pt-PT"
            DUTCH -> "nl-NL"
            GERMAN -> "de-DE"
            ITALIAN -> "it-IT"
            MALAY -> "ms-MY"
            NEPALI -> "ne-NP"
            ARABIC_BAHRAIN -> "ar-BH"
            MALAY_BRUNEI -> "ms-BN"
            ARABIC_QATAR -> "ar-QA"
            ARABIC_UAE -> "ar-AE"
            ARABIC_KUWAIT -> "ar-KW"
            INDONESIAN -> "id-ID"
            SPANISH_SPAIN -> "es-ES"
            CROATIAN -> "hr-HR"
            POLISH -> "pl-PL"
            FINNISH -> "fi-FI"
            ICELANDIC -> "is-IS"
            IRISH -> "ga-IE"
            SPANISH_COSTA_RICA -> "es-CR"
            ENGLISH_AUSTRALIA -> "en-AU"
            GERMAN_AUSTRIA -> "de-AT"
            AFRIKAANS -> "af-ZA"
            KOREAN_NORTH -> "ko-KP"
            THAI -> "th-TH"
            HEBREW -> "he-IL"
            TAMIL -> "ta-IN"
            TURKISH -> "tr-TR"
            PERSIAN -> "fa-IR"
            UKRAINIAN -> "uk-UA"
            SWEDISH -> "sv-SE"
            GREEK -> "el-GR"
            FILIPINO -> "fil-PH"
            SWAHILI -> "sw-KE"
            ROMANIAN -> "ro-RO"
            CZECH -> "cs-CZ"
            HUNGARIAN -> "hu-HU"
        }

    fun toLocale(): Locale = when (this) {
        BENGALI -> Locale.forLanguageTag("bn-BD")
        ENGLISH -> Locale.ENGLISH
        ARABIC -> Locale.forLanguageTag("ar")
        URDU -> Locale.forLanguageTag("ur-PK")
        CHINESE -> Locale.forLanguageTag("zh-CN")
        KOREAN -> Locale.forLanguageTag("ko-KR")
        HINDI -> Locale.forLanguageTag("hi-IN")
        JAPANESE -> Locale.forLanguageTag("ja-JP")
        VIETNAMESE -> Locale.forLanguageTag("vi-VN")
        RUSSIAN -> Locale.forLanguageTag("ru-RU")
        FRENCH -> Locale.forLanguageTag("fr-FR")
        SPANISH_ARGENTINA -> Locale.forLanguageTag("es-AR")
        PORTUGUESE_BRAZIL -> Locale.forLanguageTag("pt-BR")
        PORTUGUESE -> Locale.forLanguageTag("pt-PT")
        DUTCH -> Locale.forLanguageTag("nl-NL")
        GERMAN -> Locale.forLanguageTag("de-DE")
        ITALIAN -> Locale.forLanguageTag("it-IT")
        MALAY -> Locale.forLanguageTag("ms-MY")
        NEPALI -> Locale.forLanguageTag("ne-NP")
        ARABIC_BAHRAIN -> Locale.forLanguageTag("ar-BH")
        MALAY_BRUNEI -> Locale.forLanguageTag("ms-BN")
        ARABIC_QATAR -> Locale.forLanguageTag("ar-QA")
        ARABIC_UAE -> Locale.forLanguageTag("ar-AE")
        ARABIC_KUWAIT -> Locale.forLanguageTag("ar-KW")
        INDONESIAN -> Locale.forLanguageTag("id-ID")
        SPANISH_SPAIN -> Locale.forLanguageTag("es-ES")
        CROATIAN -> Locale.forLanguageTag("hr-HR")
        POLISH -> Locale.forLanguageTag("pl-PL")
        FINNISH -> Locale.forLanguageTag("fi-FI")
        ICELANDIC -> Locale.forLanguageTag("is-IS")
        IRISH -> Locale.forLanguageTag("ga-IE")
        SPANISH_COSTA_RICA -> Locale.forLanguageTag("es-CR")
        ENGLISH_AUSTRALIA -> Locale.forLanguageTag("en-AU")
        GERMAN_AUSTRIA -> Locale.forLanguageTag("de-AT")
        AFRIKAANS -> Locale.forLanguageTag("af-ZA")
        KOREAN_NORTH -> Locale.forLanguageTag("ko-KP")
        THAI -> Locale.forLanguageTag("th-TH")
        HEBREW -> Locale.forLanguageTag("he-IL")
        TAMIL -> Locale.forLanguageTag("ta-IN")
        TURKISH -> Locale.forLanguageTag("tr-TR")
        PERSIAN -> Locale.forLanguageTag("fa-IR")
        UKRAINIAN -> Locale.forLanguageTag("uk-UA")
        SWEDISH -> Locale.forLanguageTag("sv-SE")
        GREEK -> Locale.forLanguageTag("el-GR")
        FILIPINO -> Locale.forLanguageTag("tl-PH")
        SWAHILI -> Locale.forLanguageTag("sw-KE")
        ROMANIAN -> Locale.forLanguageTag("ro-RO")
        CZECH -> Locale.forLanguageTag("cs-CZ")
        HUNGARIAN -> Locale.forLanguageTag("hu-HU")
    }

    companion object {
        fun fromCode(code: String?): AppLanguage {
            val normalized = code?.trim()?.replace('_', '-')?.takeIf { it.isNotEmpty() }
                ?: return ENGLISH
            entries.firstOrNull { it.code.equals(normalized, ignoreCase = true) }?.let {
                return it
            }
            val base = normalized.substringBefore('-').lowercase(Locale.ROOT)
            return when (base) {
                "in" -> INDONESIAN
                "iw" -> HEBREW
                "fil" -> FILIPINO
                "es" -> when {
                    normalized.endsWith("ar", ignoreCase = true) -> SPANISH_ARGENTINA
                    normalized.endsWith("cr", ignoreCase = true) -> SPANISH_COSTA_RICA
                    else -> SPANISH_SPAIN
                }
                "pt" -> if (normalized.endsWith("br", ignoreCase = true)) PORTUGUESE_BRAZIL else PORTUGUESE
                "en" -> if (normalized.endsWith("au", ignoreCase = true)) ENGLISH_AUSTRALIA else ENGLISH
                "de" -> if (normalized.endsWith("at", ignoreCase = true)) GERMAN_AUSTRIA else GERMAN
                "ko" -> if (normalized.endsWith("kp", ignoreCase = true)) KOREAN_NORTH else KOREAN
                else -> entries.firstOrNull {
                    it.code.substringBefore('-').equals(base, ignoreCase = true)
                } ?: ENGLISH
            }
        }
    }
}
