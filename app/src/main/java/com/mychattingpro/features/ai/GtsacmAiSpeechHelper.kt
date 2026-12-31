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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

enum class AiVoiceStyle(val speechRate: Float, val pitch: Float) {
    CHAT(speechRate = 0.96f, pitch = 1.00f),
    AUDIO_CALL(speechRate = 0.92f, pitch = 1.00f),
    VIDEO_CALL(speechRate = 1.00f, pitch = 1.00f)
}

internal data class VoiceSelection(
    val voice: Voice?,
    val detectedBaseGender: AiVoiceGender?,
    val hasTrueOppositeGenderPair: Boolean,
    val isExplicitOsGender: Boolean = false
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
    private val neuralTtsFetcher: (suspend (text: String, gender: AiVoiceGender) -> ByteArray?)? = null,
    private val onSpeakingFinished: (utteranceId: String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val playToken = AtomicLong(0L)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var tts: TextToSpeech? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null
    private var neuralFetchJob: Job? = null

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
        val pitch: Float,
        val requestedGender: AiVoiceGender,
        val autoMeasurePitch: Boolean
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

        val fetcher = neuralTtsFetcher
        if (fetcher != null && cleaned.length <= MAX_NEURAL_TTS_CHARS) {
            mainHandler.post {
                stopActivePlaybackAndSynth()
                val token = playToken.incrementAndGet()
                neuralFetchJob = ioScope.launch {
                    val wavBytes = runCatching { fetcher(cleaned, gender) }.getOrNull()
                    if (token != playToken.get()) return@launch
                    if (wavBytes != null && isValidWavBytes(wavBytes)) {
                        val tempFile = File(appContext.cacheDir, "gtsacm_ai_neural_${token}.wav")
                        val wrote = runCatching { tempFile.writeBytes(wavBytes) }.isSuccess
                        if (wrote && token == playToken.get()) {
                            mainHandler.post {
                                if (token != playToken.get()) {
                                    deleteFileQuietly(tempFile)
                                    return@post
                                }
                                startNeuralMediaPlayer(
                                    token = token,
                                    tempFile = tempFile,
                                    realUtteranceId = utteranceId,
                                    text = cleaned,
                                    style = style,
                                    preferredLocale = preferredLocale,
                                    gender = gender
                                )
                            }
                            return@launch
                        } else {
                            deleteFileQuietly(tempFile)
                        }
                    }
                    // Neural TTS unavailable (offline, not yet deployed, or quota) — fall back silently to local TTS.
                    mainHandler.post {
                        if (token != playToken.get()) return@post
                        queueOrRunLocalSpeak(
                            token = token,
                            cleaned = cleaned,
                            utteranceId = utteranceId,
                            style = style,
                            preferredLocale = preferredLocale,
                            gender = gender
                        )
                    }
                }
            }
            return utteranceId
        }

        val action: () -> Unit = {
            stopActivePlaybackAndSynth()
            val token = playToken.incrementAndGet()
            runLocalSpeakNow(
                token = token,
                cleaned = cleaned,
                utteranceId = utteranceId,
                style = style,
                preferredLocale = preferredLocale,
                gender = gender
            )
        }

        if (isReady) {
            mainHandler.post(action)
        } else {
            pendingSpeak = action
        }
        return utteranceId
    }

    private fun queueOrRunLocalSpeak(
        token: Long,
        cleaned: String,
        utteranceId: String,
        style: AiVoiceStyle,
        preferredLocale: Locale?,
        gender: AiVoiceGender
    ) {
        if (isReady) {
            runLocalSpeakNow(token, cleaned, utteranceId, style, preferredLocale, gender)
        } else {
            pendingSpeak = {
                if (token == playToken.get()) {
                    runLocalSpeakNow(token, cleaned, utteranceId, style, preferredLocale, gender)
                }
            }
        }
    }

    private fun runLocalSpeakNow(
        token: Long,
        cleaned: String,
        utteranceId: String,
        style: AiVoiceStyle,
        preferredLocale: Locale?,
        gender: AiVoiceGender
    ) {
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
                "localSpeak lang=${locale.language} req=$gender voice=${selection.voice?.name} base=${selection.detectedBaseGender} pair=${selection.hasTrueOppositeGenderPair} explicit=${selection.isExplicitOsGender} dsp=$useDspShift pitch=$pitch"
            )
            if (useDspShift) {
                synthesizeAndPlayWithPitchShift(
                    engine = engine,
                    token = token,
                    realUtteranceId = utteranceId,
                    text = cleaned,
                    speed = speed,
                    pitch = pitch,
                    requestedGender = gender,
                    autoMeasurePitch = !(selection.hasTrueOppositeGenderPair && selection.isExplicitOsGender)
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

    private fun startNeuralMediaPlayer(
        token: Long,
        tempFile: File,
        realUtteranceId: String,
        text: String,
        style: AiVoiceStyle,
        preferredLocale: Locale?,
        gender: AiVoiceGender
    ) {
        val player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener { mp ->
                    if (mediaPlayer === mp) {
                        releaseMediaPlayer()
                    } else {
                        runCatching { mp.release() }
                    }
                    deleteFileQuietly(tempFile)
                    if (activeTempFile === tempFile) activeTempFile = null
                    if (token == playToken.get()) {
                        onSpeakingFinished(realUtteranceId)
                    }
                }
                setOnErrorListener { mp, _, _ ->
                    if (mediaPlayer === mp) {
                        releaseMediaPlayer()
                    } else {
                        runCatching { mp.release() }
                    }
                    deleteFileQuietly(tempFile)
                    if (activeTempFile === tempFile) activeTempFile = null
                    if (token == playToken.get()) {
                        queueOrRunLocalSpeak(token, text, realUtteranceId, style, preferredLocale, gender)
                    }
                    true
                }
                prepare()
                start()
            }
        }.getOrNull()

        if (player != null) {
            mediaPlayer = player
            activeTempFile = tempFile
        } else {
            deleteFileQuietly(tempFile)
            queueOrRunLocalSpeak(token, text, realUtteranceId, style, preferredLocale, gender)
        }
    }

    private fun synthesizeAndPlayWithPitchShift(
        engine: TextToSpeech,
        token: Long,
        realUtteranceId: String,
        text: String,
        speed: Float,
        pitch: Float,
        requestedGender: AiVoiceGender,
        autoMeasurePitch: Boolean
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
            pitch = pitch,
            requestedGender = requestedGender,
            autoMeasurePitch = autoMeasurePitch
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

        if (req.autoMeasurePitch) {
            Thread {
                val measuredHz = estimateWavMedianPitchHz(req.outputFile)
                val tunedPitch = resolveNaturalPitch(
                    measuredHz = measuredHz,
                    requestedGender = req.requestedGender,
                    fallbackPitch = req.pitch
                )
                SafeLogger.d(
                    "GtsacmAiTTS",
                    "autoPitch req=${req.requestedGender} measuredHz=$measuredHz fallback=${req.pitch} tuned=$tunedPitch"
                )
                mainHandler.post {
                    if (req.token != playToken.get()) {
                        deleteFileQuietly(req.outputFile)
                        return@post
                    }
                    startShiftedMediaPlayer(req, tunedPitch)
                }
            }.start()
        } else {
            startShiftedMediaPlayer(req, req.pitch)
        }
    }

    private fun startShiftedMediaPlayer(req: PendingSynthRequest, targetPitch: Float) {
        if (!req.outputFile.exists() || req.outputFile.length() < 64L) {
            deleteFileQuietly(req.outputFile)
            val engine = tts
            if (engine != null && isReady) {
                fallbackDirectSpeak(engine, req.text, req.speed, targetPitch, req.realUtteranceId)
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
                            fallbackDirectSpeak(engine, req.text, req.speed, targetPitch, req.realUtteranceId)
                        } else {
                            onSpeakingFinished(req.realUtteranceId)
                        }
                    }
                    true
                }
                prepare()
                start()
                val clampedPitch = targetPitch.coerceIn(0.78f, 1.50f)
                val clampedSpeed = req.speed.coerceIn(0.82f, 1.24f)
                val needsShift = kotlin.math.abs(clampedPitch - 1.0f) >= 0.03f ||
                    kotlin.math.abs(clampedSpeed - 1.0f) >= 0.03f
                if (needsShift) {
                    runCatching {
                        playbackParams = PlaybackParams()
                            .setPitch(clampedPitch)
                            .setSpeed(clampedSpeed)
                            .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_DEFAULT)
                    }.onFailure { err ->
                        SafeLogger.d("GtsacmAiTTS", "playbackParams failed: ${err.message}")
                    }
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
                fallbackDirectSpeak(engine, req.text, req.speed, targetPitch, req.realUtteranceId)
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
        neuralFetchJob?.cancel()
        neuralFetchJob = null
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
        ioScope.cancel()
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }

    companion object {
        private const val MAX_NEURAL_TTS_CHARS = 1200
        private val FEMALE_NAME_REGEX = Regex("(^|[-_\\s.#])(female|woman|girl|lady|f)($|[-_\\s.#\\d])")
        private val MALE_NAME_REGEX = Regex("(^|[-_\\s.#])(male|man|boy|gentleman|m)($|[-_\\s.#\\d])")
        private val VARIANT_SUFFIX_REGEX = Regex("-(local|network|embedded|legacy)$")

        private fun isValidWavBytes(bytes: ByteArray): Boolean {
            if (bytes.size < 100) return false
            val riff = String(bytes, 0, 4, Charsets.US_ASCII)
            val wave = String(bytes, 8, 4, Charsets.US_ASCII)
            return riff == "RIFF" && wave == "WAVE"
        }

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

        internal fun classifyVoiceGenderWithConfidence(voice: Voice): Pair<AiVoiceGender, Boolean>? {
            val featuresJoined = voice.features
                ?.joinToString(" ") { it.lowercase(Locale.ROOT) }
                .orEmpty()
            val nameLower = voice.name.lowercase(Locale.ROOT)

            // 1) Explicit OS/feature female tokens FIRST so "female" never false-matches "male".
            if (featuresJoined.contains("female") ||
                featuresJoined.contains("gender=f") ||
                nameLower.contains("female") ||
                FEMALE_NAME_REGEX.containsMatchIn(nameLower)
            ) {
                return AiVoiceGender.FEMALE to true
            }
            if (featuresJoined.contains("male") ||
                featuresJoined.contains("gender=m") ||
                Regex("\\bmale\\b").containsMatchIn(nameLower) ||
                MALE_NAME_REGEX.containsMatchIn(nameLower)
            ) {
                return AiVoiceGender.MALE to true
            }

            // 2) Fallback heuristic using known Google TTS speaker IDs (lower confidence — still measure F0).
            val token = extractGoogleSpeakerToken(nameLower)
            if (token != null) {
                if (token in GOOGLE_FEMALE_SPEAKER_IDS) return AiVoiceGender.FEMALE to false
                if (token in GOOGLE_MALE_SPEAKER_IDS) return AiVoiceGender.MALE to false
            }
            return null
        }

        internal fun classifyVoiceGender(voice: Voice): AiVoiceGender? =
            classifyVoiceGenderWithConfidence(voice)?.first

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

            val classified = uniqueSpeakers.map { it to classifyVoiceGenderWithConfidence(it) }
            val maleSpeakers = classified.filter { it.second?.first == AiVoiceGender.MALE }
            val femaleSpeakers = classified.filter { it.second?.first == AiVoiceGender.FEMALE }
            val hasTruePair = maleSpeakers.isNotEmpty() && femaleSpeakers.isNotEmpty()

            if (gender == AiVoiceGender.MALE && maleSpeakers.isNotEmpty()) {
                val (chosen, meta) = maleSpeakers.first()
                return VoiceSelection(
                    voice = chosen,
                    detectedBaseGender = AiVoiceGender.MALE,
                    hasTrueOppositeGenderPair = hasTruePair,
                    isExplicitOsGender = meta?.second == true
                )
            }
            if (gender == AiVoiceGender.FEMALE && femaleSpeakers.isNotEmpty()) {
                val (chosen, meta) = femaleSpeakers.first()
                return VoiceSelection(
                    voice = chosen,
                    detectedBaseGender = AiVoiceGender.FEMALE,
                    hasTrueOppositeGenderPair = hasTruePair,
                    isExplicitOsGender = meta?.second == true
                )
            }

            // Fallback: pick the single best distinct speaker for this language; DSP pitch shift + F0 detection
            // will guarantee a clean, lighter Male vs Female voice even when only one speaker exists.
            val chosenPair = classified.firstOrNull()
            val chosen = chosenPair?.first
            val detectedBase = chosenPair?.second?.first ?: when (targetLang) {
                // Google TTS default single voice in South Asian locales is typically female.
                "bn", "hi", "ta", "te", "mr", "ur" -> AiVoiceGender.FEMALE
                else -> null
            }
            return VoiceSelection(
                voice = chosen,
                detectedBaseGender = detectedBase,
                hasTrueOppositeGenderPair = false,
                isExplicitOsGender = chosenPair?.second?.second == true
            )
        }

        /**
         * Returns Triple(speed, pitch, useDspPitchShift).
         * Always routes through real `MediaPlayer` DSP pitch shifting whenever Male & Female
         * don't have two genuinely distinct OS-verified opposite-gender speakers.
         */
        internal fun computePlaybackParams(
            style: AiVoiceStyle,
            requestedGender: AiVoiceGender,
            selection: VoiceSelection
        ): Triple<Float, Float, Boolean> {
            // Case 1: Device explicitly reports both an installed male AND female speaker for this language.
            if (selection.hasTrueOppositeGenderPair &&
                selection.isExplicitOsGender &&
                selection.detectedBaseGender == requestedGender
            ) {
                return when (requestedGender) {
                    AiVoiceGender.MALE -> Triple(
                        (style.speechRate * 0.99f).coerceIn(0.86f, 1.18f),
                        1.04f, // Crisp, light, natural male voice (never heavy/thick)
                        false
                    )
                    AiVoiceGender.FEMALE -> Triple(
                        (style.speechRate * 1.02f).coerceIn(0.88f, 1.20f),
                        1.08f, // Sweet, bright, slender female voice
                        false
                    )
                }
            }

            // Case 2: Only one speaker (or ambiguous gender like Bengali `bn-BD` across phones/emulators).
            // Always route BOTH Male and Female through MediaPlayer DSP shifting + real WAV F0 pitch detection
            // so Male is never heavy/booming and Female is unmistakably light & feminine.
            val baseGender = selection.detectedBaseGender
            return when {
                requestedGender == AiVoiceGender.MALE -> {
                    val fallbackPitch = when (baseGender) {
                        AiVoiceGender.MALE -> 1.06f
                        AiVoiceGender.FEMALE -> 0.80f
                        null -> 0.94f
                    }
                    Triple(
                        (style.speechRate * 0.98f).coerceIn(0.86f, 1.16f),
                        fallbackPitch,
                        true
                    )
                }
                else -> {
                    val fallbackPitch = when (baseGender) {
                        AiVoiceGender.MALE -> 1.42f
                        AiVoiceGender.FEMALE -> 1.14f
                        null -> 1.32f
                    }
                    Triple(
                        (style.speechRate * 1.02f).coerceIn(0.88f, 1.20f),
                        fallbackPitch,
                        true
                    )
                }
            }
        }

        internal fun resolveNaturalPitch(
            measuredHz: Float?,
            requestedGender: AiVoiceGender,
            fallbackPitch: Float
        ): Float {
            if (measuredHz == null || measuredHz !in 70f..340f) {
                return fallbackPitch.coerceIn(0.78f, 1.50f)
            }
            return when (requestedGender) {
                AiVoiceGender.MALE -> {
                    if (measuredHz < 162f) {
                        // Underlying voice is already male — lift gently so it sounds clean & light, never thick/heavy.
                        (142f / measuredHz).coerceIn(0.95f, 1.18f)
                    } else {
                        // Underlying voice is female — lower smoothly to a pleasant, lighter male tone.
                        (146f / measuredHz).coerceIn(0.78f, 0.90f)
                    }
                }
                AiVoiceGender.FEMALE -> {
                    if (measuredHz < 165f) {
                        // Underlying voice is male — shift cleanly upward to a sweet, bright, slender female voice.
                        (232f / measuredHz).coerceIn(1.36f, 1.50f)
                    } else {
                        // Underlying voice is already female — lift subtly for a light, clear, pleasant tone.
                        (238f / measuredHz).coerceIn(1.06f, 1.18f)
                    }
                }
            }
        }

        /**
         * Fast, allocation-light median fundamental frequency (F0 in Hz) estimator for 16-bit PCM WAV files.
         * Allows automatic gender-accurate pitch shifting regardless of device/emulator TTS speaker naming.
         */
        internal fun estimateWavMedianPitchHz(wavFile: File): Float? = runCatching {
            val bytes = wavFile.inputStream().use { input ->
                val maxRead = 192 * 1024 // Enough for ~2-4 seconds at 16-24kHz mono 16-bit
                val buffer = ByteArray(maxRead)
                var total = 0
                while (total < maxRead) {
                    val read = input.read(buffer, total, maxRead - total)
                    if (read <= 0) break
                    total += read
                }
                if (total < 44) return@runCatching null
                buffer.copyOf(total)
            }
            if (bytes.size < 44) return@runCatching null
            fun u16(off: Int): Int =
                (bytes[off].toInt() and 0xFF) or ((bytes[off + 1].toInt() and 0xFF) shl 8)
            fun u32(off: Int): Int =
                (bytes[off].toInt() and 0xFF) or
                    ((bytes[off + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[off + 2].toInt() and 0xFF) shl 16) or
                    ((bytes[off + 3].toInt() and 0xFF) shl 24)
            fun ascii4(off: Int): String =
                String(bytes, off, 4, Charsets.US_ASCII)

            if (ascii4(0) != "RIFF" || ascii4(8) != "WAVE") return@runCatching null

            var audioFormat = 0
            var channels = 1
            var sampleRate = 0
            var bitsPerSample = 0
            var dataOffset = -1
            var dataSize = 0
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val chunkId = ascii4(pos)
                val chunkSize = u32(pos + 4)
                val bodyStart = pos + 8
                if (chunkSize < 0) break
                if (chunkId == "fmt " && bodyStart + 16 <= bytes.size) {
                    audioFormat = u16(bodyStart)
                    channels = u16(bodyStart + 2).coerceAtLeast(1)
                    sampleRate = u32(bodyStart + 4)
                    bitsPerSample = u16(bodyStart + 14)
                } else if (chunkId == "data") {
                    dataOffset = bodyStart
                    dataSize = chunkSize.coerceAtMost((bytes.size - bodyStart).coerceAtLeast(0))
                    break
                }
                val padded = chunkSize + (chunkSize and 1)
                pos = bodyStart + padded
            }

            if (audioFormat != 1 || bitsPerSample != 16 || sampleRate !in 8000..48000 || dataOffset < 0 || dataSize < 1024) {
                return@runCatching null
            }

            val bytesPerFrame = 2 * channels
            val totalFrames = dataSize / bytesPerFrame
            val maxSamples = (sampleRate * 3).coerceAtMost(totalFrames)
            if (maxSamples < sampleRate / 5) return@runCatching null

            val samples = FloatArray(maxSamples)
            for (i in 0 until maxSamples) {
                val sampleOff = dataOffset + i * bytesPerFrame
                if (sampleOff + 1 >= bytes.size) break
                val rawShort = ((bytes[sampleOff + 1].toInt() shl 8) or (bytes[sampleOff].toInt() and 0xFF)).toShort()
                samples[i] = rawShort / 32768f
            }

            val frameLen = (sampleRate * 0.040f).toInt().coerceAtLeast(320)
            val hopLen = (sampleRate * 0.025f).toInt().coerceAtLeast(200)
            val minLag = (sampleRate / 320f).toInt().coerceAtLeast(20)
            val maxLag = (sampleRate / 75f).toInt().coerceAtMost(frameLen - 2)
            if (minLag >= maxLag) return@runCatching null

            val correlations = FloatArray(maxLag + 1)
            val detectedHz = ArrayList<Float>(24)
            var start = 0
            while (start + frameLen < maxSamples && detectedHz.size < 20) {
                var energy = 0f
                for (i in 0 until frameLen) {
                    val v = samples[start + i]
                    energy += v * v
                }
                val rms = kotlin.math.sqrt(energy / frameLen)
                if (rms > 0.035f) {
                    var bestCorr = 0f
                    var zeroLag = 0f
                    val winLen = frameLen - maxLag
                    for (i in 0 until winLen) {
                        val v = samples[start + i]
                        zeroLag += v * v
                    }
                    if (zeroLag > 0.0001f) {
                        for (lag in minLag..maxLag) {
                            var corr = 0f
                            var lagEnergy = 0f
                            for (i in 0 until winLen) {
                                val a = samples[start + i]
                                val b = samples[start + i + lag]
                                corr += a * b
                                lagEnergy += b * b
                            }
                            val denom = kotlin.math.sqrt(zeroLag * lagEnergy)
                            val norm = if (denom > 0.0001f) corr / denom else 0f
                            correlations[lag] = norm
                            if (norm > bestCorr) {
                                bestCorr = norm
                            }
                        }
                        if (bestCorr >= 0.45f) {
                            // Pick the first local peak >= 88% of global max to prevent octave-halving errors (2T/3T).
                            val threshold = bestCorr * 0.88f
                            var chosenLag = -1
                            for (lag in minLag..maxLag) {
                                val c = correlations[lag]
                                if (c >= threshold) {
                                    val prev = if (lag > minLag) correlations[lag - 1] else -1f
                                    val next = if (lag < maxLag) correlations[lag + 1] else -1f
                                    if (c >= prev && c >= next) {
                                        chosenLag = lag
                                        break
                                    }
                                }
                            }
                            if (chosenLag > 0) {
                                val hz = sampleRate.toFloat() / chosenLag.toFloat()
                                if (hz in 75f..320f) {
                                    detectedHz.add(hz)
                                }
                            }
                        }
                    }
                }
                start += hopLen
            }

            if (detectedHz.size < 3) return@runCatching null
            detectedHz.sort()
            detectedHz[detectedHz.size / 2]
        }.getOrNull()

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
