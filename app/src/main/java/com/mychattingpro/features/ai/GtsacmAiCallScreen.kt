package com.mychattingpro.features.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.mychattingpro.core.localization.AppLanguage
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private enum class AiCallPhase {
    PERMISSION_NEEDED,
    IDLE_TAP_TO_SPEAK,
    LISTENING,
    WAITING_PAUSE,
    THINKING,
    SPEAKING,
    MUTED
}

@Composable
fun GtsacmAiCallScreen(
    viewModel: GtsacmAiViewModel,
    initialVideo: Boolean,
    appLanguage: AppLanguage,
    onExitCall: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selectedAiLanguage by viewModel.selectedAiLanguage.collectAsStateWithLifecycle()
    val selectedVoiceGender by viewModel.selectedVoiceGender.collectAsStateWithLifecycle()

    var isVideoEnabled by remember { mutableStateOf(initialVideo) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(AiCallPhase.IDLE_TAP_TO_SPEAK) }
    var callSeconds by remember { mutableLongStateOf(0L) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    val cameraController = remember { GtsacmCameraController() }
    var earlyCameraFrame by remember { mutableStateOf<String?>(null) }
    var earlyCaptureJob by remember { mutableStateOf<Job?>(null) }
    var stagedCallPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var stagedCallPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var isPreparingPhoto by remember { mutableStateOf(false) }
    var hasGreeted by remember { mutableStateOf(false) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var isScreenActive by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteractionTick by remember { mutableIntStateOf(0) }

    fun hasAudioPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun hasCameraPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    var permissionsGranted by remember {
        mutableStateOf(
            hasAudioPermission() && (!initialVideo || hasCameraPermission())
        )
    }

    val startListeningRef = remember { mutableStateOf<() -> Unit>({}) }

    val speechHelper = remember(context) {
        GtsacmAiSpeechHelper(
            context = context,
            neuralTtsFetcher = viewModel::synthesizeAiSpeech
        ) {
            if (isScreenActive && !isMuted && phase == AiCallPhase.SPEAKING) {
                scope.launch {
                    delay(400L)
                    if (isScreenActive && !isMuted && phase == AiCallPhase.SPEAKING) {
                        startListeningRef.value()
                    }
                }
            }
        }
    }

    fun stopRecognizer() {
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
    }

    fun speakOpeningGreeting() {
        if (!isScreenActive || hasGreeted) return
        hasGreeted = true
        val greeting = if (!selectedAiLanguage.isAuto && selectedAiLanguage.callGreeting.isNotBlank()) {
            selectedAiLanguage.callGreeting
        } else {
            AiLanguageOption.DEFAULT_BENGALI_CALL_GREETING
        }
        viewModel.seedCallGreeting(greeting)
        statusNotice = null
        if (isMuted) {
            phase = AiCallPhase.MUTED
            return
        }
        phase = AiCallPhase.SPEAKING
        speechHelper.speak(
            text = greeting,
            style = if (isVideoEnabled) AiVoiceStyle.VIDEO_CALL else AiVoiceStyle.AUDIO_CALL,
            preferredLocale = selectedAiLanguage.toLocaleOrNull() ?: Locale("bn", "BD"),
            gender = selectedVoiceGender
        )
    }

    val callPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null || !isScreenActive) return@rememberLauncherForActivityResult
        stagedCallPhotoUri = uri
        stagedCallPhotoBase64 = null
        isPreparingPhoto = true
        statusNotice = null
        scope.launch {
            runCatching {
                GtsacmAiMediaHelper.prepareCallPhotoBase64(context, uri)
            }.onSuccess { base64 ->
                if (isScreenActive && stagedCallPhotoUri == uri) {
                    stagedCallPhotoBase64 = base64
                }
            }.onFailure {
                if (isScreenActive && stagedCallPhotoUri == uri) {
                    stagedCallPhotoUri = null
                    stagedCallPhotoBase64 = null
                    statusNotice = context.getString(R.string.gtsacm_ai_call_photo_error)
                }
            }
            if (isScreenActive) {
                isPreparingPhoto = false
            }
        }
    }

    fun sendTurnToAi(
        spoken: String,
        allowEmptyVisualInspect: Boolean = false,
        inspectStagedPhoto: Boolean = false
    ) {
        val cleaned = spoken.trim()
        val attachedPhoto = if (inspectStagedPhoto || cleaned.isNotBlank() || !allowEmptyVisualInspect) {
            stagedCallPhotoBase64
        } else {
            null
        }
        val canInspectVideo = allowEmptyVisualInspect && isVideoEnabled && hasCameraPermission()
        val canInspectPhoto = inspectStagedPhoto && !attachedPhoto.isNullOrBlank()
        if ((!canInspectVideo && !canInspectPhoto && cleaned.isBlank()) || !isScreenActive) {
            if (isScreenActive && !isMuted) {
                phase = AiCallPhase.IDLE_TAP_TO_SPEAK
            }
            return
        }
        val activeVideoTurn = isVideoEnabled && hasCameraPermission()
        if (!attachedPhoto.isNullOrBlank()) {
            stagedCallPhotoUri = null
            stagedCallPhotoBase64 = null
        }
        statusNotice = null
        val pendingEarlyJob = earlyCaptureJob
        val capturedEarlySnapshot = earlyCameraFrame
        earlyCameraFrame = null
        earlyCaptureJob = null
        phase = AiCallPhase.WAITING_PAUSE

        scope.launch {
            // Keep turn handoff crisp and natural without unnecessary wait.
            delay(if (activeVideoTurn) 200L else 350L)
            if (!isScreenActive || (isMuted && !allowEmptyVisualInspect && !canInspectPhoto)) return@launch

            phase = AiCallPhase.THINKING
            val frames = if (activeVideoTurn) {
                if (pendingEarlyJob?.isActive == true) {
                    runCatching { pendingEarlyJob.join() }
                }
                val capturedEarly = capturedEarlySnapshot ?: earlyCameraFrame
                earlyCameraFrame = null

                var finalFrame = cameraController.captureFrameBase64(maxDim = 768, quality = 78)
                var retryCount = 0
                // Wait briefly for camera warmup after call start or camera flip before giving up.
                while (finalFrame.isNullOrBlank() && capturedEarly.isNullOrBlank() && retryCount < 4) {
                    delay(220L)
                    if (!isScreenActive) return@launch
                    finalFrame = cameraController.captureFrameBase64(maxDim = 768, quality = 78)
                    retryCount++
                }

                buildList {
                    if (!capturedEarly.isNullOrBlank()) add(capturedEarly)
                    if (!finalFrame.isNullOrBlank() && finalFrame != capturedEarly) add(finalFrame)
                }
            } else {
                emptyList()
            }

            if (allowEmptyVisualInspect && !canInspectPhoto && frames.isEmpty()) {
                statusNotice = context.getString(R.string.gtsacm_ai_video_camera_unavailable)
                phase = AiCallPhase.IDLE_TAP_TO_SPEAK
                return@launch
            }

            val result = viewModel.sendCallTurn(
                spokenText = cleaned,
                cameraFramesBase64 = frames,
                isVideo = activeVideoTurn,
                sharedPhotoBase64 = attachedPhoto
            )
            if (!isScreenActive) return@launch

            result.onSuccess { reply ->
                phase = AiCallPhase.SPEAKING
                speechHelper.speak(
                    text = reply,
                    style = if (activeVideoTurn) AiVoiceStyle.VIDEO_CALL else AiVoiceStyle.AUDIO_CALL,
                    preferredLocale = selectedAiLanguage.toLocaleOrNull() ?: Locale("bn", "BD"),
                    gender = selectedVoiceGender
                )
            }.onFailure { err ->
                statusNotice = err.message ?: context.getString(R.string.gtsacm_ai_err_generic)
                phase = AiCallPhase.IDLE_TAP_TO_SPEAK
            }
        }
    }

    fun processSpokenTurn(spoken: String) = sendTurnToAi(spoken, allowEmptyVisualInspect = false)

    fun startListening() {
        if (!isScreenActive || isMuted || !hasAudioPermission()) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            statusNotice = context.getString(R.string.gtsacm_ai_voice_unavailable)
            phase = AiCallPhase.IDLE_TAP_TO_SPEAK
            return
        }

        speechHelper.stop()
        stopRecognizer()

        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        }

        val recognitionLocale = if (!selectedAiLanguage.isAuto && selectedAiLanguage.speechLocaleTag.isNotBlank()) {
            selectedAiLanguage.speechLocaleTag
        } else {
            "bn-BD"
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (isScreenActive && !isMuted) phase = AiCallPhase.LISTENING
            }

            override fun onBeginningOfSpeech() {
                if (isVideoEnabled && hasCameraPermission()) {
                    earlyCaptureJob?.cancel()
                    earlyCaptureJob = scope.launch {
                        earlyCameraFrame = cameraController.captureFrameBase64(maxDim = 640, quality = 74)
                    }
                }
            }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                if (phase == AiCallPhase.LISTENING) {
                    phase = AiCallPhase.WAITING_PAUSE
                }
            }

            override fun onError(error: Int) {
                if (!isScreenActive || isMuted) return
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        phase = AiCallPhase.IDLE_TAP_TO_SPEAK
                    }
                    else -> {
                        phase = AiCallPhase.IDLE_TAP_TO_SPEAK
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val best = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (best.isNotBlank()) {
                    processSpokenTurn(best)
                } else if (isScreenActive && !isMuted) {
                    phase = AiCallPhase.IDLE_TAP_TO_SPEAK
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                // Voice-only mode: spoken transcripts are intentionally never displayed as captions on screen
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognitionLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Generous silence thresholds so GTSACM AI listens patiently without cutting the user off
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_900L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_600L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1_200L)
        }

        phase = AiCallPhase.LISTENING
        runCatching { speechRecognizer?.startListening(intent) }.onFailure {
            phase = AiCallPhase.IDLE_TAP_TO_SPEAK
        }
    }

    startListeningRef.value = { startListening() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantedMap ->
        val audioOk = grantedMap[Manifest.permission.RECORD_AUDIO] == true || hasAudioPermission()
        val cameraOk = grantedMap[Manifest.permission.CAMERA] == true || hasCameraPermission()
        if (isVideoEnabled && !cameraOk) {
            isVideoEnabled = false
        }
        permissionsGranted = audioOk
        if (audioOk) {
            if (!hasGreeted) {
                speakOpeningGreeting()
            } else {
                startListening()
            }
        } else {
            phase = AiCallPhase.PERMISSION_NEEDED
        }
    }

    LaunchedEffect(Unit) {
        viewModel.resetCallHistory()
        val needed = buildList {
            if (!hasAudioPermission()) add(Manifest.permission.RECORD_AUDIO)
            if (initialVideo && !hasCameraPermission()) add(Manifest.permission.CAMERA)
        }
        if (needed.isEmpty()) {
            permissionsGranted = true
            delay(350L)
            speakOpeningGreeting()
        } else {
            phase = AiCallPhase.PERMISSION_NEEDED
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(permissionsGranted) {
        while (permissionsGranted) {
            delay(1_000L)
            callSeconds++
        }
    }

    val canAutoHide = permissionsGranted && phase != AiCallPhase.PERMISSION_NEEDED

    fun registerInteraction() {
        controlsVisible = true
        lastInteractionTick++
    }

    fun toggleControls() {
        if (!canAutoHide) {
            controlsVisible = true
            return
        }
        if (controlsVisible) {
            controlsVisible = false
        } else {
            registerInteraction()
        }
    }

    LaunchedEffect(canAutoHide, controlsVisible, lastInteractionTick) {
        if (!canAutoHide) {
            controlsVisible = true
            return@LaunchedEffect
        }
        if (!controlsVisible) return@LaunchedEffect
        delay(7_000L)
        controlsVisible = false
    }

    LaunchedEffect(statusNotice, stagedCallPhotoUri) {
        if (statusNotice != null || stagedCallPhotoUri != null) {
            registerInteraction()
        }
    }

    fun endCall() {
        isScreenActive = false
        stopRecognizer()
        speechHelper.release()
        onExitCall()
    }

    BackHandler { endCall() }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            isScreenActive = false
            earlyCaptureJob?.cancel()
            stopRecognizer()
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            speechHelper.release()
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "ai_call_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (phase == AiCallPhase.THINKING) 1400 else 950,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val phaseText = when (phase) {
        AiCallPhase.PERMISSION_NEEDED -> stringResource(R.string.gtsacm_ai_call_permission_needed)
        AiCallPhase.IDLE_TAP_TO_SPEAK -> stringResource(
            if (isVideoEnabled) R.string.gtsacm_ai_video_tap_to_speak
            else R.string.gtsacm_ai_call_tap_to_speak
        )
        AiCallPhase.LISTENING -> stringResource(
            if (isVideoEnabled) R.string.gtsacm_ai_video_listening
            else R.string.gtsacm_ai_call_listening
        )
        AiCallPhase.WAITING_PAUSE -> stringResource(
            if (isVideoEnabled) R.string.gtsacm_ai_video_pause
            else R.string.gtsacm_ai_call_pause
        )
        AiCallPhase.THINKING -> stringResource(
            if (isVideoEnabled) R.string.gtsacm_ai_video_thinking
            else R.string.gtsacm_ai_call_thinking
        )
        AiCallPhase.SPEAKING -> stringResource(
            if (isVideoEnabled) R.string.gtsacm_ai_video_speaking
            else R.string.gtsacm_ai_call_speaking
        )
        AiCallPhase.MUTED -> stringResource(R.string.gtsacm_ai_call_muted)
    }

    val durationFormatted = remember(callSeconds) {
        val m = callSeconds / 60
        val s = callSeconds % 60
        String.format("%02d:%02d", m, s)
    }

    val bgPrimary = MaterialTheme.colorScheme.surfaceContainerLowest
    val bgAccent = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val bgTertiary = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)

    val overlayScrimAlpha by animateFloatAsState(
        targetValue = if (controlsVisible || !canAutoHide) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "ai_call_scrim_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(colors = listOf(bgPrimary, bgAccent, bgTertiary, bgPrimary))
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::toggleControls
            )
            .testTag("gtsacm_ai_call_root")
    ) {
        if (isVideoEnabled && hasCameraPermission()) {
            GtsacmCameraPreview(
                controller = cameraController,
                useFrontCamera = useFrontCamera,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(overlayScrimAlpha)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.58f),
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.18f),
                                MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            // Header (auto-hides smoothly after 3s of inactivity)
            AnimatedVisibility(
                visible = controlsVisible || !canAutoHide,
                enter = fadeIn(animationSpec = tween(220)) +
                    slideInVertically(animationSpec = tween(220)) { -it / 2 },
                exit = fadeOut(animationSpec = tween(360)) +
                    slideOutVertically(animationSpec = tween(360)) { -it / 2 },
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = if (isVideoEnabled) {
                            "${stringResource(R.string.gtsacm_ai_video_call_title)} • $durationFormatted"
                        } else {
                            "${stringResource(R.string.gtsacm_ai_audio_call_title)} • $durationFormatted"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.gtsacm_ai_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isVideoEnabled && hasCameraPermission()) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = if (isVideoEnabled) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f)
                    },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isVideoEnabled) R.string.gtsacm_ai_video_mode_badge
                            else R.string.gtsacm_ai_audio_mode_badge
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isVideoEnabled) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                }
            }

            // Center orb + live wave (stays steady when chrome auto-hides)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 360.dp)
            ) {
                val activeAnim = phase == AiCallPhase.LISTENING ||
                    phase == AiCallPhase.THINKING ||
                    phase == AiCallPhase.SPEAKING

                Box(contentAlignment = Alignment.Center) {
                    if (activeAnim) {
                        Box(
                            modifier = Modifier
                                .size(if (isVideoEnabled) 132.dp else 188.dp)
                                .scale(pulseScale)
                                .alpha(0.32f)
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(if (isVideoEnabled) 26.dp else 36.dp)
                                )
                        )
                    }
                    GtsacmAiOrb(
                        size = if (isVideoEnabled) 114.dp else 168.dp,
                        pulsing = activeAnim
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                AnimatedVisibility(
                    visible = controlsVisible || !canAutoHide,
                    enter = fadeIn(animationSpec = tween(220)),
                    exit = fadeOut(animationSpec = tween(360))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                text = phaseText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                            )
                        }

                        AnimatedVisibility(visible = statusNotice != null) {
                            Text(
                                text = statusNotice.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                }

                if (phase == AiCallPhase.PERMISSION_NEEDED) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = {
                            val req = buildList {
                                add(Manifest.permission.RECORD_AUDIO)
                                if (initialVideo) add(Manifest.permission.CAMERA)
                            }
                            permissionLauncher.launch(req.toTypedArray())
                        },
                        modifier = Modifier.testTag("gtsacm_ai_call_grant_perm")
                    ) {
                        Text(stringResource(R.string.gtsacm_ai_allow_permission))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Voice-only animated wave indicator (no spoken text captions ever shown on screen)
                AnimatedVisibility(
                    visible = phase == AiCallPhase.SPEAKING || phase == AiCallPhase.LISTENING
                ) {
                    val barHeights = listOf(14f, 26f, 34f, 22f, 30f, 18f, 12f)
                    val waveScale by pulseTransition.animateFloat(
                        initialValue = 0.35f,
                        targetValue = 1.0f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(
                                durationMillis = if (phase == AiCallPhase.SPEAKING) 460 else 720,
                                easing = FastOutSlowInEasing
                            ),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "voice_wave"
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            barHeights.forEachIndexed { idx, base ->
                                val factor = if (idx % 2 == 0) waveScale else (1.35f - waveScale).coerceIn(0.3f, 1f)
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height((base * factor).dp)
                                        .background(
                                            color = if (phase == AiCallPhase.SPEAKING) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.tertiary
                                            },
                                            shape = RoundedCornerShape(2.dp)
                                        )
                                )
                            }
                        }
                    }
                }
            }

            // Bottom call controls (all >= 56dp touch targets; auto-hide smoothly after 3s)
            AnimatedVisibility(
                visible = controlsVisible || !canAutoHide,
                enter = fadeIn(animationSpec = tween(220)) +
                    slideInVertically(animationSpec = tween(220)) { it / 2 },
                exit = fadeOut(animationSpec = tween(360)) +
                    slideOutVertically(animationSpec = tween(360)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                AnimatedVisibility(visible = stagedCallPhotoUri != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 360.dp)
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                        ) {
                            AsyncImage(
                                model = stagedCallPhotoUri,
                                contentDescription = stringResource(R.string.gtsacm_ai_call_photo_ready),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(
                                        if (isPreparingPhoto) R.string.gtsacm_ai_call_photo_preparing
                                        else R.string.gtsacm_ai_call_photo_ready
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                            if (isPreparingPhoto) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .padding(horizontal = 8.dp)
                                        .size(18.dp)
                                )
                            } else {
                                TextButton(
                                    onClick = {
                                        stopRecognizer()
                                        speechHelper.stop()
                                        sendTurnToAi(
                                            spoken = "",
                                            allowEmptyVisualInspect = false,
                                            inspectStagedPhoto = true
                                        )
                                    },
                                    enabled = phase != AiCallPhase.THINKING && phase != AiCallPhase.WAITING_PAUSE,
                                    modifier = Modifier.testTag("gtsacm_ai_call_ask_photo")
                                ) {
                                    Text(stringResource(R.string.gtsacm_ai_call_photo_ask_btn))
                                }
                            }
                            IconButton(
                                onClick = {
                                    stagedCallPhotoUri = null
                                    stagedCallPhotoBase64 = null
                                    isPreparingPhoto = false
                                },
                                modifier = Modifier.testTag("gtsacm_ai_call_remove_photo")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.gtsacm_ai_call_photo_remove_cd)
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = permissionsGranted &&
                        phase != AiCallPhase.THINKING &&
                        phase != AiCallPhase.WAITING_PAUSE
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 10.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                registerInteraction()
                                callPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.gtsacm_ai_call_pick_photo_btn),
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = stringResource(R.string.gtsacm_ai_call_pick_photo_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                labelColor = MaterialTheme.colorScheme.secondary,
                                leadingIconContentColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier.testTag("gtsacm_ai_call_pick_photo")
                        )

                        if (isVideoEnabled && hasCameraPermission()) {
                            AssistChip(
                                onClick = {
                                    registerInteraction()
                                    stopRecognizer()
                                    speechHelper.stop()
                                    sendTurnToAi(spoken = "", allowEmptyVisualInspect = true)
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.gtsacm_ai_video_look_btn),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                                    labelColor = MaterialTheme.colorScheme.primary,
                                    leadingIconContentColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("gtsacm_ai_video_look_now")
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = {
                        registerInteraction()
                        isMuted = !isMuted
                        if (isMuted) {
                            stopRecognizer()
                            speechHelper.stop()
                            phase = AiCallPhase.MUTED
                        } else {
                            startListening()
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isMuted) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ),
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("gtsacm_ai_call_mute")
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.gtsacm_ai_call_mute_cd)
                    )
                }

                FilledIconButton(
                    onClick = {
                        registerInteraction()
                        if (!isMuted) {
                            speechHelper.stop()
                            startListening()
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("gtsacm_ai_call_speak_now")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = stringResource(R.string.gtsacm_ai_call_tap_to_speak)
                    )
                }

                if (initialVideo) {
                    FilledIconButton(
                        onClick = {
                            registerInteraction()
                            if (!isVideoEnabled && !hasCameraPermission()) {
                                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                            } else {
                                earlyCaptureJob?.cancel()
                                earlyCameraFrame = null
                                isVideoEnabled = !isVideoEnabled
                            }
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        ),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("gtsacm_ai_call_toggle_video")
                    ) {
                        Icon(
                            imageVector = if (isVideoEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            contentDescription = stringResource(R.string.gtsacm_ai_video_call_cd)
                        )
                    }

                    if (isVideoEnabled) {
                        FilledIconButton(
                            onClick = {
                                registerInteraction()
                                earlyCaptureJob?.cancel()
                                earlyCameraFrame = null
                                useFrontCamera = !useFrontCamera
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("gtsacm_ai_call_switch_camera")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = stringResource(R.string.gtsacm_ai_switch_camera_cd)
                            )
                        }
                    }
                }

                FilledIconButton(
                    onClick = { endCall() },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .size(62.dp)
                        .testTag("gtsacm_ai_call_end")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = stringResource(R.string.gtsacm_ai_end_call_cd),
                        modifier = Modifier.size(28.dp)
                    )
                }
                }
                }
            }
        }
    }
}
