package com.mychattingpro.features.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.mychattingpro.core.security.SafeLogger
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

enum class AiVoiceStyle(val speechRate: Float, val pitch: Float) {
    CHAT(speechRate = 0.96f, pitch = 1.00f),
    AUDIO_CALL(speechRate = 0.92f, pitch = 1.00f),
    VIDEO_CALL(speechRate = 1.00f, pitch = 1.00f)
}

internal data class VoiceSelection(
    val voice: Voice?,
    val detectedBaseGender: AiVoiceGender?,
    val hasTrueOppositeGenderPair: Boolean
)

/**
 * Reliable multilingual Male & Female speech engine for GTSACM AI.
 *
 * Strategy:
 * 1) Deduplicates `-local` / `-network` Google TTS variants by speaker base ID so Male & Female
 *    never accidentally map to the exact same speaker.
 * 2) Uses real opposite-gender TTS voices whenever installed (including known Google TTS speaker IDs).
 * 3) When a language only has ONE installed speaker (e.g. Bengali `bn-BD` on many devices),
 *    synthesizes clean audio via `synthesizeToFile` and applies REAL DSP pitch shifting via
 *    `MediaPlayer` + `PlaybackParams` — because many neural TTS engines ignore `TextToSpeech.setPitch()`.
 */
class GtsacmAiSpeechHelper(
    context: Context,
    private val onSpeakingFinished: (utteranceId: String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playToken = AtomicLong(0L)

    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null

    @Volatile
    private var isReady = false
    private var pendingSpeak: (() -> Unit)? = null
    private var lastAppliedVoiceName: String? = null

    // Tracks active synthesis-to-file request so MediaPlayer shifts pitch and finishes the real utterance.
    private var pendingSynth: PendingSynthRequest? = null

    private data class PendingSynthRequest(
        val token: Long,
        val synthId: String,
        val realUtteranceId: String,
        val text: String,
        val outputFile: File,
        val speed: Float,
        val pitch: Float
    )

    init {
        tts = TextToSpeech(appContext) { status ->
            isReady = status == TextToSpeech.SUCCESS
            if (isReady) {
                tts?.setSpeechRate(1.0f)
                tts?.setPitch(1.0f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == null) return
                        mainHandler.post { handleTtsDone(utteranceId) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == null) return
                        mainHandler.post { handleTtsError(utteranceId) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId == null) return
                        mainHandler.post { handleTtsError(utteranceId) }
                    }
                })
                pendingSpeak?.let { action ->
                    pendingSpeak = null
                    mainHandler.post(action)
                }
            }
        }
    }

    fun speak(
        text: String,
        utteranceId: String = UUID.randomUUID().toString(),
        style: AiVoiceStyle = AiVoiceStyle.CHAT,
        preferredLocale: Locale? = null,
        gender: AiVoiceGender = AiVoiceGender.FEMALE
    ): String {
        val cleaned = stripForSpeech(text)
        if (cleaned.isBlank()) {
            mainHandler.post { onSpeakingFinished(utteranceId) }
            return utteranceId
        }

        val action: () -> Unit = {
            stopActivePlaybackAndSynth()
            val token = playToken.incrementAndGet()
            val engine = tts
            if (engine != null && isReady) {
                val locale = preferredLocale ?: detectBestLocale(cleaned)
                val selection = applyBestVoiceForLocale(engine, locale, gender)
                val (speed, pitch, useDspShift) = computePlaybackParams(
                    style = style,
                    requestedGender = gender,
                    selection = selection
                )
                SafeLogger.d(
                    "GtsacmAiTTS",
                    "speak lang=${locale.language} req=$gender voice=${selection.voice?.name} base=${selection.detectedBaseGender} pair=${selection.hasTrueOppositeGenderPair} dsp=$useDspShift pitch=$pitch"
                )
                if (useDspShift) {
                    synthesizeAndPlayWithPitchShift(
                        engine = engine,
                        token = token,
                        realUtteranceId = utteranceId,
                        text = cleaned,
                        speed = speed,
                        pitch = pitch
                    )
                } else {
                    engine.setSpeechRate(speed)
                    engine.setPitch(pitch)
                    engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                }
            } else {
                onSpeakingFinished(utteranceId)
            }
        }

        if (isReady) {
            mainHandler.post(action)
        } else {
            pendingSpeak = action
        }
        return utteranceId
    }

    private fun synthesizeAndPlayWithPitchShift(
        engine: TextToSpeech,
        token: Long,
        realUtteranceId: String,
        text: String,
        speed: Float,
        pitch: Float
    ) {
        val tempFile = File(appContext.cacheDir, "gtsacm_ai_tts_${token}.wav")
        val synthId = "synth_${token}_${UUID.randomUUID()}"
        val request = PendingSynthRequest(
            token = token,
            synthId = synthId,
            realUtteranceId = realUtteranceId,
            text = text,
            outputFile = tempFile,
            speed = speed,
            pitch = pitch
        )
        pendingSynth = request
        activeTempFile = tempFile

        // Keep TTS neutral (1.0f) so MediaPlayer PlaybackParams applies the pitch ONCE without double-shifting.
        engine.setSpeechRate(1.0f)
        engine.setPitch(1.0f)
        val result = runCatching {
            engine.synthesizeToFile(text, Bundle(), tempFile, synthId)
        }.getOrDefault(TextToSpeech.ERROR)

        if (result != TextToSpeech.SUCCESS) {
            pendingSynth = null
            deleteFileQuietly(tempFile)
            if (activeTempFile == tempFile) activeTempFile = null
            fallbackDirectSpeak(engine, text, speed, pitch, realUtteranceId)
        }
    }

    private fun handleTtsDone(utteranceId: String) {
        val synth = pendingSynth
        if (synth != null && synth.synthId == utteranceId) {
            pendingSynth = null
            if (synth.token != playToken.get()) {
                deleteFileQuietly(synth.outputFile)
                return
            }
            playShiftedAudioFile(synth)
        } else {
            onSpeakingFinished(utteranceId)
        }
    }

    private fun handleTtsError(utteranceId: String) {
        val synth = pendingSynth
        if (synth != null && synth.synthId == utteranceId) {
            pendingSynth = null
            deleteFileQuietly(synth.outputFile)
            if (activeTempFile == synth.outputFile) activeTempFile = null
            if (synth.token != playToken.get()) return
            val engine = tts
            if (engine != null && isReady) {
                fallbackDirectSpeak(engine, synth.text, synth.speed, synth.pitch, synth.realUtteranceId)
            } else {
                onSpeakingFinished(synth.realUtteranceId)
            }
        } else {
            onSpeakingFinished(utteranceId)
        }
    }

    private fun playShiftedAudioFile(req: PendingSynthRequest) {
        if (!req.outputFile.exists() || req.outputFile.length() < 64L) {
            deleteFileQuietly(req.outputFile)
            val engine = tts
            if (engine != null && isReady) {
                fallbackDirectSpeak(engine, req.text, req.speed, req.pitch, req.realUtteranceId)
            } else {
                onSpeakingFinished(req.realUtteranceId)
            }
            return
        }

        val player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(req.outputFile.absolutePath)
                setOnCompletionListener { mp ->
                    if (mediaPlayer === mp) {
                        releaseMediaPlayer()
                    } else {
                        runCatching { mp.release() }
                    }
                    deleteFileQuietly(req.outputFile)
                    if (req.token == playToken.get()) {
                        onSpeakingFinished(req.realUtteranceId)
                    }
                }
                setOnErrorListener { mp, _, _ ->
                    if (mediaPlayer === mp) {
                        releaseMediaPlayer()
                    } else {
                        runCatching { mp.release() }
                    }
                    deleteFileQuietly(req.outputFile)
                    if (req.token == playToken.get()) {
                        val engine = tts
                        if (engine != null && isReady) {
                            fallbackDirectSpeak(engine, req.text, req.speed, req.pitch, req.realUtteranceId)
                        } else {
                            onSpeakingFinished(req.realUtteranceId)
                        }
                    }
                    true
                }
                prepare()
                val params = PlaybackParams()
                    .setPitch(req.pitch.coerceIn(0.55f, 1.65f))
                    .setSpeed(req.speed.coerceIn(0.75f, 1.35f))
                    .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_DEFAULT)
                playbackParams = params
                if (!isPlaying) {
                    start()
                }
            }
        }.getOrNull()

        if (player != null) {
            mediaPlayer = player
            activeTempFile = req.outputFile
        } else {
            deleteFileQuietly(req.outputFile)
            val engine = tts
            if (engine != null && isReady) {
                fallbackDirectSpeak(engine, req.text, req.speed, req.pitch, req.realUtteranceId)
            } else {
                onSpeakingFinished(req.realUtteranceId)
            }
        }
    }

    private fun fallbackDirectSpeak(
        engine: TextToSpeech,
        text: String,
        speed: Float,
        pitch: Float,
        utteranceId: String
    ) {
        runCatching {
            engine.setSpeechRate(speed.coerceIn(0.75f, 1.30f))
            engine.setPitch(pitch.coerceIn(0.55f, 1.55f))
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }.onFailure {
            onSpeakingFinished(utteranceId)
        }
    }

    private fun applyBestVoiceForLocale(
        engine: TextToSpeech,
        targetLocale: Locale,
        gender: AiVoiceGender
    ): VoiceSelection {
        val selection = selectBestVoiceWithMeta(engine, targetLocale, gender)
        val chosen = selection.voice
        if (chosen != null) {
            if (chosen.name != lastAppliedVoiceName) {
                val applied = runCatching { engine.voice = chosen }.isSuccess
                if (applied) {
                    lastAppliedVoiceName = chosen.name
                }
            }
            return selection
        }

        val availability = runCatching { engine.isLanguageAvailable(targetLocale) }
            .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (availability == TextToSpeech.LANG_AVAILABLE ||
            availability == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
            availability == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
        ) {
            runCatching { engine.language = targetLocale }
            lastAppliedVoiceName = null
        } else if (targetLocale.language == "bn") {
            val indiaBn = Locale("bn", "IN")
            val indiaAvail = runCatching { engine.isLanguageAvailable(indiaBn) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (indiaAvail >= TextToSpeech.LANG_AVAILABLE) {
                runCatching { engine.language = indiaBn }
                lastAppliedVoiceName = null
            }
        }
        return selection
    }

    private fun stopActivePlaybackAndSynth() {
        playToken.incrementAndGet()
        pendingSynth?.let { req ->
            deleteFileQuietly(req.outputFile)
        }
        pendingSynth = null
        releaseMediaPlayer()
        activeTempFile?.let(::deleteFileQuietly)
        activeTempFile = null
        runCatching { tts?.stop() }
    }

    private fun releaseMediaPlayer() {
        val mp = mediaPlayer ?: return
        mediaPlayer = null
        runCatching {
            if (mp.isPlaying) mp.stop()
        }
        runCatching { mp.release() }
    }

    private fun deleteFileQuietly(file: File) {
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    fun stop() {
        pendingSpeak = null
        mainHandler.post { stopActivePlaybackAndSynth() }
    }

    fun release() {
        pendingSpeak = null
        lastAppliedVoiceName = null
        stopActivePlaybackAndSynth()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }

    companion object {
        private val FEMALE_NAME_REGEX = Regex("(^|[-_\\s.#])(female|woman|girl|lady|f)($|[-_\\s.#\\d])")
        private val MALE_NAME_REGEX = Regex("(^|[-_\\s.#])(male|man|boy|gentleman|m)($|[-_\\s.#\\d])")
        private val VARIANT_SUFFIX_REGEX = Regex("-(local|network|embedded|legacy)$")

        // Known Google Speech Services speaker IDs mapped to their real voice gender.
        private val GOOGLE_FEMALE_SPEAKER_IDS = setOf(
            "ban", "bnf", "bna",
            "sfg", "tpc", "tpf", "iob", "iog", "gba", "gbc", "gbg", "rjs", "ena", "enc", "afa", "afc",
            "hia", "hic", "hif",
            "arz", "ara", "arc",
            "urd", "urf",
            "esf", "esa", "frf", "fra", "def", "dea", "ptf", "pta", "ruf", "rua",
            "zhf", "zfa", "jaf", "kof", "koa", "id-id-x-idc", "idc", "idf"
        )
        private val GOOGLE_MALE_SPEAKER_IDS = setOf(
            "bnm", "bnb",
            "tpd", "iol", "iom", "gbb", "gbd", "enb", "end", "afb", "afd",
            "hib", "hid", "hie",
            "ard", "are", "arb",
            "urm", "ura",
            "esm", "esb", "frm", "frb", "dem", "deb", "ptm", "ptb", "rum", "rub",
            "zhm", "jam", "kom", "kob", "idd", "idm"
        )

        fun selectBestVoice(
            engine: TextToSpeech,
            targetLocale: Locale,
            gender: AiVoiceGender = AiVoiceGender.FEMALE
        ): Voice? = selectBestVoiceWithMeta(engine, targetLocale, gender).voice

        internal fun extractSpeakerBaseKey(voiceName: String): String {
            return voiceName.lowercase(Locale.ROOT).replace(VARIANT_SUFFIX_REGEX, "")
        }

        internal fun extractGoogleSpeakerToken(voiceName: String): String? {
            val base = extractSpeakerBaseKey(voiceName)
            // Format example: bn-bd-x-ban, en-us-x-tpd, hi-in-x-hia
            val match = Regex("-x-([a-z0-9]+)$").find(base)
            return match?.groupValues?.get(1)
        }

        internal fun classifyVoiceGender(voice: Voice): AiVoiceGender? {
            val featuresJoined = voice.features
                ?.joinToString(" ") { it.lowercase(Locale.ROOT) }
                .orEmpty()
            val nameLower = voice.name.lowercase(Locale.ROOT)

            // 1) Check explicit female tokens FIRST so "female" never false-matches "male".
            if (featuresJoined.contains("female") ||
                featuresJoined.contains("gender=f") ||
                nameLower.contains("female") ||
                FEMALE_NAME_REGEX.containsMatchIn(nameLower)
            ) {
                return AiVoiceGender.FEMALE
            }
            if (featuresJoined.contains("male") ||
                featuresJoined.contains("gender=m") ||
                Regex("\\bmale\\b").containsMatchIn(nameLower) ||
                MALE_NAME_REGEX.containsMatchIn(nameLower)
            ) {
                return AiVoiceGender.MALE
            }

            // 2) Check known Google TTS speaker IDs (e.g. `en-us-x-tpd` = male, `bn-bd-x-ban` = female).
            val token = extractGoogleSpeakerToken(nameLower)
            if (token != null) {
                if (token in GOOGLE_FEMALE_SPEAKER_IDS) return AiVoiceGender.FEMALE
                if (token in GOOGLE_MALE_SPEAKER_IDS) return AiVoiceGender.MALE
            }
            return null
        }

        internal fun selectBestVoiceWithMeta(
            engine: TextToSpeech,
            targetLocale: Locale,
            gender: AiVoiceGender
        ): VoiceSelection {
            val availableVoices = runCatching { engine.voices }.getOrNull().orEmpty()
            if (availableVoices.isEmpty()) {
                return VoiceSelection(null, detectedBaseGender = null, hasTrueOppositeGenderPair = false)
            }

            val targetLang = targetLocale.language.lowercase(Locale.ROOT)
            val targetCountry = targetLocale.country.uppercase(Locale.ROOT)

            val installedForLocale = availableVoices.filter { voice ->
                val vLang = voice.locale?.language?.lowercase(Locale.ROOT).orEmpty()
                val langMatch = vLang == targetLang ||
                    (targetLang == "fil" && vLang == "tl") ||
                    (targetLang == "tl" && vLang == "fil") ||
                    (targetLang == "id" && vLang == "in")
                val notInstalled = voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true ||
                    voice.features?.contains("notInstalled") == true
                langMatch && !notInstalled
            }
            if (installedForLocale.isEmpty()) {
                return VoiceSelection(null, detectedBaseGender = null, hasTrueOppositeGenderPair = false)
            }

            // Deduplicate `-local` and `-network` variants by speaker base key, keeping the best variant per speaker.
            val uniqueSpeakers = installedForLocale
                .groupBy { extractSpeakerBaseKey(it.name) }
                .values
                .mapNotNull { group -> group.maxByOrNull { scoreVoice(it, targetLang, targetCountry) } }
                .sortedWith(
                    compareByDescending<Voice> { scoreVoice(it, targetLang, targetCountry) }
                        .thenBy { it.name }
                )

            val maleSpeakers = uniqueSpeakers.filter { classifyVoiceGender(it) == AiVoiceGender.MALE }
            val femaleSpeakers = uniqueSpeakers.filter { classifyVoiceGender(it) == AiVoiceGender.FEMALE }
            val hasTruePair = maleSpeakers.isNotEmpty() && femaleSpeakers.isNotEmpty()

            if (gender == AiVoiceGender.MALE && maleSpeakers.isNotEmpty()) {
                val chosen = maleSpeakers.first()
                return VoiceSelection(
                    voice = chosen,
                    detectedBaseGender = AiVoiceGender.MALE,
                    hasTrueOppositeGenderPair = hasTruePair
                )
            }
            if (gender == AiVoiceGender.FEMALE && femaleSpeakers.isNotEmpty()) {
                val chosen = femaleSpeakers.first()
                return VoiceSelection(
                    voice = chosen,
                    detectedBaseGender = AiVoiceGender.FEMALE,
                    hasTrueOppositeGenderPair = hasTruePair
                )
            }

            // Fallback: pick the single best distinct speaker for this language; DSP pitch shift will guarantee
            // an unmistakable Male vs Female voice even when only one speaker exists (e.g., Bengali bn-BD).
            val chosen = uniqueSpeakers.firstOrNull()
            val detectedBase = chosen?.let(::classifyVoiceGender) ?: when (targetLang) {
                // Google TTS default single voice in South Asian locales is typically female.
                "bn", "hi", "ta", "te", "mr", "ur" -> AiVoiceGender.FEMALE
                else -> null
            }
            return VoiceSelection(
                voice = chosen,
                detectedBaseGender = detectedBase,
                hasTrueOppositeGenderPair = false
            )
        }

        /**
         * Returns Triple(speed, pitch, useDspPitchShift).
         * Always routes through real `MediaPlayer` DSP pitch shifting whenever Male & Female
         * don't have two genuinely distinct installed opposite-gender speakers.
         */
        internal fun computePlaybackParams(
            style: AiVoiceStyle,
            requestedGender: AiVoiceGender,
            selection: VoiceSelection
        ): Triple<Float, Float, Boolean> {
            // Case 1: Device has a real matching speaker for the requested gender AND an opposite-gender pair exists.
            if (selection.hasTrueOppositeGenderPair && selection.detectedBaseGender == requestedGender) {
                return when (requestedGender) {
                    AiVoiceGender.MALE -> Triple(
                        (style.speechRate * 0.97f).coerceIn(0.80f, 1.20f),
                        0.96f,
                        false
                    )
                    AiVoiceGender.FEMALE -> Triple(
                        (style.speechRate * 1.00f).coerceIn(0.80f, 1.20f),
                        1.03f,
                        false
                    )
                }
            }

            // Case 2: Device only has ONE speaker gender (or unknown speaker gender).
            // Use real MediaPlayer PlaybackParams DSP pitch shifting so Male and Female ALWAYS sound unmistakably different!
            val baseGender = selection.detectedBaseGender
            return when {
                baseGender == AiVoiceGender.FEMALE && requestedGender == AiVoiceGender.MALE -> Triple(
                    (style.speechRate * 0.94f).coerceIn(0.80f, 1.15f),
                    0.68f, // Deep natural male register derived from female speaker
                    true
                )
                baseGender == AiVoiceGender.FEMALE && requestedGender == AiVoiceGender.FEMALE -> Triple(
                    (style.speechRate * 1.00f).coerceIn(0.85f, 1.20f),
                    1.05f, // Natural warm female register
                    false
                )
                baseGender == AiVoiceGender.MALE && requestedGender == AiVoiceGender.FEMALE -> Triple(
                    (style.speechRate * 1.02f).coerceIn(0.85f, 1.20f),
                    1.34f, // Bright female register derived from male speaker
                    true
                )
                baseGender == AiVoiceGender.MALE && requestedGender == AiVoiceGender.MALE -> Triple(
                    (style.speechRate * 0.96f).coerceIn(0.80f, 1.15f),
                    0.95f, // Natural male register
                    false
                )
                // Base gender unknown -> strong symmetric separation (~1.68x ratio) so they never sound identical.
                requestedGender == AiVoiceGender.MALE -> Triple(
                    (style.speechRate * 0.94f).coerceIn(0.80f, 1.15f),
                    0.74f,
                    true
                )
                else -> Triple(
                    (style.speechRate * 1.02f).coerceIn(0.85f, 1.20f),
                    1.24f,
                    true
                )
            }
        }

        private fun scoreVoice(voice: Voice, targetLang: String, targetCountry: String): Int {
            var score = 0
            score += when {
                voice.quality >= Voice.QUALITY_VERY_HIGH -> 500
                voice.quality >= Voice.QUALITY_HIGH -> 420
                voice.quality >= Voice.QUALITY_NORMAL -> 260
                else -> 120
            }

            val voiceCountry = voice.locale?.country?.uppercase(Locale.ROOT).orEmpty()
            if (targetCountry.isNotBlank() && voiceCountry == targetCountry) {
                score += 65
            } else if (targetLang == "bn" && voiceCountry == "IN") {
                score += 35
            }

            if (!voice.isNetworkConnectionRequired) {
                score += 55
            }

            val nameLower = voice.name.lowercase(Locale.ROOT)
            if (nameLower.contains("natural") || nameLower.contains("neural") || nameLower.contains("wavenet")) {
                score += 80
            }
            if (nameLower.contains("local") || nameLower.contains("x-")) {
                score += 25
            }
            if (nameLower.contains("legacy") || nameLower.contains("old")) {
                score -= 90
            }
            return score
        }

        fun detectBestLocale(text: String): Locale {
            var bnCount = 0
            var arCount = 0
            var hiCount = 0
            var taCount = 0
            var teCount = 0
            var thCount = 0
            var ruCount = 0
            var jaCount = 0
            var koCount = 0
            var zhCount = 0
            for (ch in text) {
                when (ch.code) {
                    in 0x0980..0x09FF -> bnCount++
                    in 0x0600..0x06FF -> arCount++
                    in 0x0900..0x097F -> hiCount++
                    in 0x0B80..0x0BFF -> taCount++
                    in 0x0C00..0x0C7F -> teCount++
                    in 0x0E00..0x0E7F -> thCount++
                    in 0x0400..0x04FF -> ruCount++
                    in 0x3040..0x30FF -> jaCount++
                    in 0xAC00..0xD7AF -> koCount++
                    in 0x4E00..0x9FFF -> zhCount++
                }
            }
            return when {
                bnCount >= 2 -> Locale("bn", "BD")
                arCount >= 2 -> Locale("ar")
                hiCount >= 2 -> Locale("hi", "IN")
                taCount >= 2 -> Locale("ta", "IN")
                teCount >= 2 -> Locale("te", "IN")
                thCount >= 2 -> Locale("th", "TH")
                ruCount >= 2 -> Locale("ru", "RU")
                jaCount >= 2 -> Locale("ja", "JP")
                koCount >= 2 -> Locale("ko", "KR")
                zhCount >= 2 -> Locale("zh", "CN")
                else -> Locale.US
            }
        }

        fun stripForSpeech(raw: String): String {
            return raw
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("https?://\\S+"), " ")
                .replace(Regex("\\*\\*|__|~~|`"), "")
                .replace(Regex("^#+\\s*", RegexOption.MULTILINE), "")
                .replace(Regex("^[-*•]\\s+", RegexOption.MULTILINE), "")
                .replace(Regex("[*_]+"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
