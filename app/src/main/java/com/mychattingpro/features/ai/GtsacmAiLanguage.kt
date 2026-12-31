package com.mychattingpro.features.ai

import android.content.Context
import java.util.Locale

data class AiLanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val countryName: String,
    val flagEmoji: String,
    val speechLocaleTag: String,
    val callGreeting: String
) {
    val isAuto: Boolean get() = code == CODE_AUTO

    fun toLocaleOrNull(): Locale? {
        if (isAuto || speechLocaleTag.isBlank()) return null
        return Locale.forLanguageTag(speechLocaleTag)
    }

    companion object {
        const val CODE_AUTO = "auto"
        const val DEFAULT_BENGALI_CALL_GREETING =
            "আসসালামু আলাইকুম, আমি GTSACM AI। বলুন, কীভাবে সাহায্য করতে পারি?"

        val AUTO = AiLanguageOption(
            code = CODE_AUTO,
            nativeName = "Auto",
            englishName = "Auto (Bengali)",
            countryName = "Bangladesh",
            flagEmoji = "🌐",
            speechLocaleTag = "bn-BD",
            callGreeting = DEFAULT_BENGALI_CALL_GREETING
        )

        /** 25 selectable spoken & chat languages with native names and country flags */
        val LANGUAGES: List<AiLanguageOption> = listOf(
            AiLanguageOption("bn", "বাংলা", "Bengali", "Bangladesh", "🇧🇩", "bn-BD", DEFAULT_BENGALI_CALL_GREETING),
            AiLanguageOption("en", "English", "English", "United States", "🇺🇸", "en-US", "Assalamu Alaikum! I am GTSACM AI. Tell me, how can I help you?"),
            AiLanguageOption("ar", "العربية", "Arabic", "Saudi Arabia", "🇸🇦", "ar", "السلام عليكم! أنا GTSACM AI. تفضل، كيف يمكنني مساعدتك؟"),
            AiLanguageOption("hi", "हिन्दी", "Hindi", "India", "🇮🇳", "hi-IN", "अस्सलामु अलैकुम! मैं GTSACM AI हूँ। बताइए, मैं आपकी क्या मदद कर सकता हूँ?"),
            AiLanguageOption("ur", "اردو", "Urdu", "Pakistan", "🇵🇰", "ur-PK", "السلام علیکم! میں GTSACM AI ہوں۔ فرمائیے، میں آپ کی کیا مدد کر سکتا ہوں؟"),
            AiLanguageOption("es", "Español", "Spanish", "Spain", "🇪🇸", "es-ES", "¡Assalamu Alaikum! Soy GTSACM AI. Dime, ¿cómo puedo ayudarte?"),
            AiLanguageOption("fr", "Français", "French", "France", "🇫🇷", "fr-FR", "Assalamu Alaikum ! Je suis GTSACM AI. Dites-moi, comment puis-je vous aider ?"),
            AiLanguageOption("de", "Deutsch", "German", "Germany", "🇩🇪", "de-DE", "Assalamu Alaikum! Ich bin GTSACM AI. Sag mir, wie kann ich dir helfen?"),
            AiLanguageOption("pt", "Português", "Portuguese", "Brazil", "🇧🇷", "pt-BR", "Assalamu Alaikum! Eu sou GTSACM AI. Diga, como posso ajudar você?"),
            AiLanguageOption("ru", "Русский", "Russian", "Russia", "🇷🇺", "ru-RU", "Ассаламу алейкум! Я GTSACM AI. Скажите, чем я могу помочь?"),
            AiLanguageOption("zh", "中文", "Chinese", "China", "🇨🇳", "zh-CN", "你好！我是 GTSACM AI。请告诉我，我能帮你什么？"),
            AiLanguageOption("ja", "日本語", "Japanese", "Japan", "🇯🇵", "ja-JP", "アッサラーム・アライクム！私はGTSACM AIです。何かお手伝いできますか？"),
            AiLanguageOption("ko", "한국어", "Korean", "South Korea", "🇰🇷", "ko-KR", "앗살라무 알라이쿰! 저는 GTSACM AI입니다. 무엇을 도와드릴까요?"),
            AiLanguageOption("tr", "Türkçe", "Turkish", "Turkey", "🇹🇷", "tr-TR", "Selamün Aleyküm! Ben GTSACM AI. Söyleyin, size nasıl yardımcı olabilirim?"),
            AiLanguageOption("id", "Bahasa Indonesia", "Indonesian", "Indonesia", "🇮🇩", "id-ID", "Assalamu Alaikum! Saya GTSACM AI. Katakan, ada yang bisa saya bantu?"),
            AiLanguageOption("ms", "Bahasa Melayu", "Malay", "Malaysia", "🇲🇾", "ms-MY", "Assalamu Alaikum! Saya GTSACM AI. Beritahu saya, bagaimana saya boleh membantu?"),
            AiLanguageOption("th", "ไทย", "Thai", "Thailand", "🇹🇭", "th-TH", "อัสลามุอะลัยกุม! ฉันคือ GTSACM AI บอกมาได้เลยว่าให้ช่วยอะไรได้บ้าง?"),
            AiLanguageOption("vi", "Tiếng Việt", "Vietnamese", "Vietnam", "🇻🇳", "vi-VN", "Assalamu Alaikum! Tôi là GTSACM AI. Hãy cho tôi biết tôi có thể giúp gì cho bạn?"),
            AiLanguageOption("it", "Italiano", "Italian", "Italy", "🇮🇹", "it-IT", "Assalamu Alaikum! Sono GTSACM AI. Dimmi, come posso aiutarti?"),
            AiLanguageOption("nl", "Nederlands", "Dutch", "Netherlands", "🇳🇱", "nl-NL", "Assalamu Alaikum! Ik ben GTSACM AI. Vertel, hoe kan ik je helpen?"),
            AiLanguageOption("fa", "فارسی", "Persian", "Iran", "🇮🇷", "fa-IR", "السلام علیکم! من GTSACM AI هستم. بفرمایید چطور می‌توانم کمکتان کنم؟"),
            AiLanguageOption("ta", "தமிழ்", "Tamil", "India", "🇮🇳", "ta-IN", "அஸ்ஸலாமு அலைக்கும்! நான் GTSACM AI. சொல்லுங்கள், நான் எப்படி உதவ முடியும்?"),
            AiLanguageOption("te", "తెలుగు", "Telugu", "India", "🇮🇳", "te-IN", "అస్సలాము అలైకుమ్! నేను GTSACM AI. చెప్పండి, నేను ఎలా సహాయం చేయగలను?"),
            AiLanguageOption("mr", "मराठी", "Marathi", "India", "🇮🇳", "mr-IN", "अस्सलामु अलैकुम! मी GTSACM AI आहे. सांगा, मी कशी मदत करू शकतो?"),
            AiLanguageOption("tl", "Filipino", "Filipino", "Philippines", "🇵🇭", "fil-PH", "Assalamu Alaikum! Ako si GTSACM AI. Sabihin mo, paano kita matutulungan?")
        )

        val ALL_OPTIONS: List<AiLanguageOption> = listOf(AUTO) + LANGUAGES

        fun fromCode(code: String?): AiLanguageOption {
            val normalized = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return ALL_OPTIONS.firstOrNull { it.code == normalized } ?: AUTO
        }
    }
}

data class AiListPreview(
    val lastActivityAtMs: Long = 0L,
    val lastMessagePreview: String = "",
    val isCallSession: Boolean = false,
    val lastMessageIsUser: Boolean = false,
    val lastMessageStatus: String = "READ"
)

enum class AiVoiceGender(val code: String) {
    FEMALE("female"),
    MALE("male");

    companion object {
        fun fromCode(code: String?): AiVoiceGender {
            val normalized = code?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return if (normalized == MALE.code) MALE else FEMALE
        }
    }
}

data class AiModelOption(
    val id: String,
    val shortLabel: String,
    val displayName: String,
    val categoryLabel: String,
    val shortLabelRes: Int,
    val displayNameRes: Int,
    val descriptionRes: Int
) {
    companion object {
        const val ID_FAST = "fast"
        const val ID_ULTRA_FAST = "ultra_fast"
        const val ID_MEGA_FAST = "mega_fast"

        val FAST = AiModelOption(
            id = ID_FAST,
            shortLabel = "Fast",
            displayName = "Fast",
            categoryLabel = "Smart & Fast",
            shortLabelRes = com.example.R.string.gtsacm_ai_model_fast_name,
            displayNameRes = com.example.R.string.gtsacm_ai_model_fast_name,
            descriptionRes = com.example.R.string.gtsacm_ai_model_fast_desc
        )

        val ULTRA_FAST = AiModelOption(
            id = ID_ULTRA_FAST,
            shortLabel = "Ultra Fast",
            displayName = "Ultra Fast",
            categoryLabel = "Extra Fast",
            shortLabelRes = com.example.R.string.gtsacm_ai_model_ultra_fast_name,
            displayNameRes = com.example.R.string.gtsacm_ai_model_ultra_fast_name,
            descriptionRes = com.example.R.string.gtsacm_ai_model_ultra_fast_desc
        )

        val MEGA_FAST = AiModelOption(
            id = ID_MEGA_FAST,
            shortLabel = "Mega Fast",
            displayName = "Mega Fast",
            categoryLabel = "Max Speed",
            shortLabelRes = com.example.R.string.gtsacm_ai_model_mega_fast_name,
            displayNameRes = com.example.R.string.gtsacm_ai_model_mega_fast_name,
            descriptionRes = com.example.R.string.gtsacm_ai_model_mega_fast_desc
        )

        val DEFAULT = FAST

        val ALL_MODELS: List<AiModelOption> = listOf(
            FAST,
            ULTRA_FAST,
            MEGA_FAST
        )

        fun fromId(id: String?): AiModelOption {
            val cleaned = id?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when (cleaned) {
                ID_FAST, "gemini-3.8-flash", "gemini-3.7-flash", "gemini-3.6-flash", "gemini-2.5-flash" -> FAST
                ID_ULTRA_FAST, "gemini-3.5-flash-lite", "gemini-2.5-flash-lite" -> ULTRA_FAST
                ID_MEGA_FAST, "gemini-4-hydrogen", "gemini-flash-latest" -> MEGA_FAST
                else -> DEFAULT
            }
        }
    }
}

internal fun gtsacmUserStorageKey(userId: String): String? {
    val clean = userId.trim()
    if (clean.isEmpty()) return null
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(clean.toByteArray(Charsets.UTF_8))
    return digest.take(12).joinToString("") { "%02x".format(it) }
}

class GtsacmAiSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        clearLegacyUnscopedListPreview()
    }

    private fun clearLegacyUnscopedListPreview() {
        if (prefs.contains(KEY_LAST_ACTIVITY_MS) || prefs.contains(KEY_LAST_PREVIEW) ||
            prefs.contains(KEY_LAST_IS_CALL) || prefs.contains(KEY_LAST_IS_USER) ||
            prefs.contains(KEY_LAST_STATUS)
        ) {
            prefs.edit()
                .remove(KEY_LAST_ACTIVITY_MS)
                .remove(KEY_LAST_PREVIEW)
                .remove(KEY_LAST_IS_CALL)
                .remove(KEY_LAST_IS_USER)
                .remove(KEY_LAST_STATUS)
                .apply()
        }
    }

    fun loadLanguageCode(): String {
        return prefs.getString(KEY_AI_LANGUAGE, AiLanguageOption.CODE_AUTO)
            ?.takeIf { it.isNotBlank() }
            ?: AiLanguageOption.CODE_AUTO
    }

    fun saveLanguageCode(code: String) {
        val valid = AiLanguageOption.fromCode(code).code
        prefs.edit().putString(KEY_AI_LANGUAGE, valid).apply()
    }

    fun loadVoiceGenderCode(): String {
        return prefs.getString(KEY_AI_VOICE_GENDER, AiVoiceGender.FEMALE.code)
            ?.takeIf { it.isNotBlank() }
            ?: AiVoiceGender.FEMALE.code
    }

    fun saveVoiceGenderCode(code: String) {
        val valid = AiVoiceGender.fromCode(code).code
        prefs.edit().putString(KEY_AI_VOICE_GENDER, valid).apply()
    }

    fun loadModelId(): String {
        return prefs.getString(KEY_AI_MODEL_ID, AiModelOption.DEFAULT.id)
            ?.takeIf { it.isNotBlank() }
            ?: AiModelOption.DEFAULT.id
    }

    fun saveModelId(id: String) {
        val valid = AiModelOption.fromId(id).id
        prefs.edit().putString(KEY_AI_MODEL_ID, valid).apply()
    }

    fun loadListPreview(userId: String): AiListPreview {
        val userKey = gtsacmUserStorageKey(userId) ?: return AiListPreview()
        return AiListPreview(
            lastActivityAtMs = prefs.getLong("${KEY_LAST_ACTIVITY_MS}_$userKey", 0L),
            lastMessagePreview = prefs.getString("${KEY_LAST_PREVIEW}_$userKey", "").orEmpty(),
            isCallSession = prefs.getBoolean("${KEY_LAST_IS_CALL}_$userKey", false),
            lastMessageIsUser = prefs.getBoolean("${KEY_LAST_IS_USER}_$userKey", false),
            lastMessageStatus = prefs.getString("${KEY_LAST_STATUS}_$userKey", "READ").orEmpty().ifBlank { "READ" }
        )
    }

    fun saveListPreview(
        userId: String,
        lastActivityAtMs: Long,
        lastMessagePreview: String,
        isCallSession: Boolean,
        lastMessageIsUser: Boolean = false,
        lastMessageStatus: String = "READ"
    ) {
        val userKey = gtsacmUserStorageKey(userId) ?: return
        prefs.edit()
            .putLong("${KEY_LAST_ACTIVITY_MS}_$userKey", lastActivityAtMs.coerceAtLeast(0L))
            .putString("${KEY_LAST_PREVIEW}_$userKey", lastMessagePreview.take(120))
            .putBoolean("${KEY_LAST_IS_CALL}_$userKey", isCallSession)
            .putBoolean("${KEY_LAST_IS_USER}_$userKey", lastMessageIsUser)
            .putString("${KEY_LAST_STATUS}_$userKey", lastMessageStatus)
            .apply()
    }

    fun clearListPreview(userId: String) {
        val userKey = gtsacmUserStorageKey(userId) ?: return
        prefs.edit()
            .remove("${KEY_LAST_ACTIVITY_MS}_$userKey")
            .remove("${KEY_LAST_PREVIEW}_$userKey")
            .remove("${KEY_LAST_IS_CALL}_$userKey")
            .remove("${KEY_LAST_IS_USER}_$userKey")
            .remove("${KEY_LAST_STATUS}_$userKey")
            .apply()
    }

    fun loadQuotaStatus(): AiQuotaStatus? {
        val exhaustedAt = prefs.getLong(KEY_QUOTA_EXHAUSTED_AT_MS, 0L)
        val resetAt = prefs.getLong(KEY_QUOTA_RESET_AT_MS, 0L)
        if (exhaustedAt <= 0L || resetAt <= 0L) return null
        if (System.currentTimeMillis() >= resetAt) {
            clearQuotaStatus()
            return null
        }
        return AiQuotaStatus(
            exhaustedAtMs = exhaustedAt,
            resetAtMs = resetAt,
            isDaily = prefs.getBoolean(KEY_QUOTA_IS_DAILY, false),
            reason = prefs.getString(KEY_QUOTA_REASON, "").orEmpty()
        )
    }

    fun saveQuotaStatus(status: AiQuotaStatus) {
        prefs.edit()
            .putLong(KEY_QUOTA_EXHAUSTED_AT_MS, status.exhaustedAtMs)
            .putLong(KEY_QUOTA_RESET_AT_MS, status.resetAtMs)
            .putBoolean(KEY_QUOTA_IS_DAILY, status.isDaily)
            .putString(KEY_QUOTA_REASON, status.reason.take(200))
            .apply()
    }

    fun clearQuotaStatus() {
        prefs.edit()
            .remove(KEY_QUOTA_EXHAUSTED_AT_MS)
            .remove(KEY_QUOTA_RESET_AT_MS)
            .remove(KEY_QUOTA_IS_DAILY)
            .remove(KEY_QUOTA_REASON)
            .apply()
    }

    fun registerChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        const val PREFS_NAME = "gtsacm_ai_settings"
        const val KEY_AI_LANGUAGE = "ai_language_code"
        const val KEY_AI_VOICE_GENDER = "ai_voice_gender"
        const val KEY_AI_MODEL_ID = "ai_model_id"
        const val KEY_LAST_ACTIVITY_MS = "ai_last_activity_ms"
        const val KEY_LAST_PREVIEW = "ai_last_preview"
        const val KEY_LAST_IS_CALL = "ai_last_is_call"
        const val KEY_LAST_IS_USER = "ai_last_is_user"
        const val KEY_LAST_STATUS = "ai_last_status"
        const val KEY_QUOTA_EXHAUSTED_AT_MS = "ai_quota_exhausted_at_ms"
        const val KEY_QUOTA_RESET_AT_MS = "ai_quota_reset_at_ms"
        const val KEY_QUOTA_IS_DAILY = "ai_quota_is_daily"
        const val KEY_QUOTA_REASON = "ai_quota_reason"
    }
}

data class AiQuotaStatus(
    val exhaustedAtMs: Long,
    val resetAtMs: Long,
    val isDaily: Boolean = false,
    val reason: String = ""
)
