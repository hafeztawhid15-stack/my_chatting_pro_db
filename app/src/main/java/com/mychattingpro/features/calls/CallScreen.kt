package com.mychattingpro.features.calls

import android.Manifest
import android.content.pm.PackageManager
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.mychattingpro.core.common.findActivity
import com.mychattingpro.core.localization.DateTimeFormatters
import com.mychattingpro.core.network.NetworkModule
import com.mychattingpro.features.common.PresenceBadge
import com.mychattingpro.features.common.UserAvatar
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import kotlin.math.roundToInt

@Composable
fun CallScreen(
    viewModel: CallViewModel,
    peerName: String,
    peerAvatarMediaId: String?,
    networkModule: NetworkModule,
    isInPipMode: Boolean = false,
    onUpdatePipState: (active: Boolean, isVideo: Boolean) -> Unit = { _, _ -> },
    onMinimizeCall: (isVideo: Boolean) -> Unit = {},
    onExitCall: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var didExit by remember { mutableStateOf(false) }
    var showEffectsTray by rememberSaveable { mutableStateOf(false) }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var lastInteractionTick by remember { mutableIntStateOf(0) }
    var showRingBadge by remember { mutableStateOf(false) }
    var ringBadgeTick by remember { mutableIntStateOf(0) }

    val canAutoHide = !(state.isIncoming && state.stage == WebRtcConnectionStage.RINGING) &&
        state.stage != WebRtcConnectionStage.FAILED &&
        state.stage != WebRtcConnectionStage.ENDED

    fun flashRingLightBadge() {
        showRingBadge = true
        ringBadgeTick++
    }

    LaunchedEffect(ringBadgeTick, state.isRingLightOn) {
        if (!state.isRingLightOn) {
            showRingBadge = false
            return@LaunchedEffect
        }
        if (!showRingBadge) return@LaunchedEffect
        delay(1_800L)
        showRingBadge = false
    }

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
            showEffectsTray = false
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
        showEffectsTray = false
    }

    fun exitCallOnce() {
        if (!didExit) {
            didExit = true
            onExitCall()
        }
    }

    val isOngoingCallStage = state.stage == WebRtcConnectionStage.CALLING ||
        state.stage == WebRtcConnectionStage.CONNECTING ||
        state.stage == WebRtcConnectionStage.CONNECTED ||
        state.stage == WebRtcConnectionStage.RECONNECTING

    BackHandler {
        if (isOngoingCallStage) {
            onMinimizeCall(state.isVideo)
        } else {
            viewModel.endCall { exitCallOnce() }
        }
    }

    val requiredPermissions = remember(state.isVideo) {
        if (state.isVideo) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    }

    var permissionsGranted by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    var showPermissionRationale by remember { mutableStateOf(!permissionsGranted) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val allOk = requiredPermissions.all { result[it] == true }
        permissionsGranted = allOk
        if (allOk) {
            viewModel.beginAfterPermissionsGranted()
        } else {
            viewModel.endCall { exitCallOnce() }
        }
    }

    LaunchedEffect(permissionsGranted) {
        if (permissionsGranted) {
            viewModel.beginAfterPermissionsGranted()
        }
    }

    var connectedAtMs by remember { mutableStateOf(0L) }
    LaunchedEffect(state.stage) {
        if (state.stage == WebRtcConnectionStage.CONNECTED && connectedAtMs <= 0L) {
            connectedAtMs = System.currentTimeMillis()
        }
        if (state.stage == WebRtcConnectionStage.ENDED) {
            ActiveCallService.stop(context)
            onUpdatePipState(false, false)
            exitCallOnce()
        } else if (state.stage == WebRtcConnectionStage.FAILED) {
            ActiveCallService.stop(context)
            onUpdatePipState(false, false)
        }
    }

    // Keep foreground microphone/camera service + notification controls synced during active calls
    LaunchedEffect(
        permissionsGranted,
        isOngoingCallStage,
        state.stage,
        state.isVideo,
        state.isMuted,
        state.isSpeakerOn,
        peerName,
        connectedAtMs
    ) {
        val activeWithPerm = permissionsGranted && isOngoingCallStage
        onUpdatePipState(activeWithPerm, state.isVideo)
        if (activeWithPerm) {
            ActiveCallService.startOrUpdate(
                context = context,
                peerName = peerName,
                isVideo = state.isVideo,
                isConnected = state.stage == WebRtcConnectionStage.CONNECTED,
                connectedAtMs = connectedAtMs,
                isMuted = state.isMuted,
                isSpeakerOn = state.isSpeakerOn
            )
        }
    }

    DisposableEffect(viewModel) {
        val bridge = object : ActiveCallBridge {
            override fun onNotificationToggleMute() {
                viewModel.toggleMute()
            }

            override fun onNotificationToggleSpeaker() {
                viewModel.toggleSpeaker()
            }

            override fun onNotificationEndCall() {
                viewModel.endCall {
                    ActiveCallService.stop(context)
                    onUpdatePipState(false, false)
                    exitCallOnce()
                }
            }
        }
        ActiveCallController.attach(bridge)
        onDispose {
            ActiveCallController.detach(bridge)
            onUpdatePipState(false, false)
            ActiveCallService.stop(context)
        }
    }

    val activity = remember(context) { context.findActivity() }
    val originalBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    val isRingLightActive = state.isVideo &&
        state.isRingLightOn &&
        permissionsGranted &&
        !(state.isIncoming && state.stage == WebRtcConnectionStage.RINGING)

    LaunchedEffect(isRingLightActive, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        val targetBrightness = if (isRingLightActive) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        } else {
            originalBrightness
        }
        if (lp.screenBrightness != targetBrightness) {
            lp.screenBrightness = targetBrightness
            window.attributes = lp
        }
    }

    val keepScreenAwake = state.isVideo && state.stage != WebRtcConnectionStage.ENDED
    LaunchedEffect(keepScreenAwake, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        if (keepScreenAwake) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { window ->
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = window.attributes
                if (lp.screenBrightness != originalBrightness) {
                    lp.screenBrightness = originalBrightness
                    window.attributes = lp
                }
            }
        }
    }

    val ringLightAlpha by animateFloatAsState(
        targetValue = if (isRingLightActive) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "call_ring_light_alpha"
    )

    if (showPermissionRationale && !permissionsGranted) {
        AlertDialog(
            onDismissRequest = {
                showPermissionRationale = false
                exitCallOnce()
            },
            title = {
                Text(
                    if (state.isVideo) stringResource(R.string.call_video)
                    else stringResource(R.string.call_audio)
                )
            },
            text = {
                Text(
                    if (state.isVideo) {
                        "${stringResource(R.string.perm_mic_rationale)}\n${stringResource(R.string.perm_camera_rationale)}"
                    } else {
                        stringResource(R.string.perm_mic_rationale)
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    permLauncher.launch(requiredPermissions)
                }) {
                    Text(stringResource(R.string.action_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPermissionRationale = false
                    exitCallOnce()
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A2421), Color(0xFF0D1514), Color(0xFF080D0C))
                )
            )
            .pointerInput(isRingLightActive, swipeThresholdPx) {
                if (!isRingLightActive) return@pointerInput
                var totalDrag = 0f
                var handledSwipe = false
                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDrag = 0f
                        handledSwipe = false
                    },
                    onDragEnd = {
                        totalDrag = 0f
                        handledSwipe = false
                    },
                    onDragCancel = {
                        totalDrag = 0f
                        handledSwipe = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        totalDrag += dragAmount
                        if (!handledSwipe && kotlin.math.abs(totalDrag) >= swipeThresholdPx) {
                            handledSwipe = true
                            change.consume()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (totalDrag < 0f) {
                                viewModel.nextRingLightStyle()
                            } else {
                                viewModel.previousRingLightStyle()
                            }
                            flashRingLightBadge()
                        }
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::toggleControls
            )
            .testTag("call_screen_root")
    ) {
        if (state.isVideo && permissionsGranted) {
            var isLocalVideoPrimary by rememberSaveable { mutableStateOf(false) }

            // Primary full-screen surface (default: Remote user)
            val primaryRenderer = remember {
                SurfaceViewRenderer(context).apply {
                    init(viewModel.webRtcManager.eglBase.eglBaseContext, null)
                    setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                    setEnableHardwareScaler(true)
                }
            }
            // Small floating corner PiP surface (TextureView so rounded corners clip cleanly on all devices)
            val pipRenderer = remember {
                TextureViewVideoRenderer(context, cornerRadiusDp = 20f).apply {
                    init(viewModel.webRtcManager.eglBase.eglBaseContext)
                }
            }

            LaunchedEffect(isLocalVideoPrimary, primaryRenderer, pipRenderer) {
                primaryRenderer.setMirror(isLocalVideoPrimary)
                pipRenderer.setMirror(!isLocalVideoPrimary)
                primaryRenderer.clearImage()
                pipRenderer.clearImage()
                if (isLocalVideoPrimary) {
                    viewModel.attachVideoSinks(local = primaryRenderer, remote = pipRenderer)
                } else {
                    viewModel.attachVideoSinks(local = pipRenderer, remote = primaryRenderer)
                }
            }

            DisposableEffect(primaryRenderer, pipRenderer) {
                onDispose {
                    viewModel.attachVideoSinks(null, null)
                    runCatching { pipRenderer.release() }
                    runCatching { primaryRenderer.release() }
                }
            }

            AndroidView(
                factory = { primaryRenderer },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("call_primary_video_surface")
            )

            // 6-design animated perimeter ring light (hidden in system PiP window)
            if (!isInPipMode) {
                RingLightOverlay(
                    style = state.ringLightStyle,
                    alpha = ringLightAlpha
                )
            }

            // Floating draggable & clickable PiP window (hidden inside system PiP window)
            val showPipWindow = !isInPipMode && (state.isCameraOn || isLocalVideoPrimary)
            if (showPipWindow) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val isNarrowScreen = maxWidth < 400.dp
                    val pipWidth = when {
                        isRingLightActive && isNarrowScreen -> 90.dp
                        isRingLightActive -> 102.dp
                        else -> 108.dp
                    }
                    val pipHeight = when {
                        isRingLightActive && isNarrowScreen -> 126.dp
                        isRingLightActive -> 142.dp
                        else -> 150.dp
                    }
                    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
                    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
                    val edgeMarginPx = with(density) { (if (isRingLightActive) 42.dp else 16.dp).toPx() }
                    val topClearancePx = if (isRingLightActive) {
                        maxOf(
                            statusBarTopPx + with(density) { 24.dp.toPx() },
                            with(density) { 64.dp.toPx() }
                        )
                    } else {
                        statusBarTopPx + with(density) { 24.dp.toPx() }
                    }
                    val bottomClearancePx = navBarBottomPx + with(density) {
                        (if (isRingLightActive) 136.dp else 116.dp).toPx()
                    }
                    val pipWidthPx = with(density) { pipWidth.toPx() }
                    val pipHeightPx = with(density) { pipHeight.toPx() }
                    val maxWidthPx = with(density) { maxWidth.toPx() }
                    val maxHeightPx = with(density) { maxHeight.toPx() }
                    val minX = edgeMarginPx
                    val maxX = (maxWidthPx - pipWidthPx - edgeMarginPx).coerceAtLeast(minX)
                    val minY = topClearancePx
                    val maxY = (maxHeightPx - pipHeightPx - bottomClearancePx).coerceAtLeast(minY)

                    var offsetX by remember { mutableFloatStateOf(Float.NaN) }
                    var offsetY by remember { mutableFloatStateOf(Float.NaN) }
                    val resolvedX = (if (offsetX.isNaN()) maxX else offsetX).coerceIn(minX, maxX)
                    val resolvedY = (if (offsetY.isNaN()) minY else offsetY).coerceIn(minY, maxY)
                    val pipShape = RoundedCornerShape(20.dp)

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(resolvedX.roundToInt(), resolvedY.roundToInt()) }
                            .size(width = pipWidth, height = pipHeight)
                            .clip(pipShape)
                            .background(Color.Black.copy(alpha = 0.72f))
                            .pointerInput(minX, maxX, minY, maxY) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val baseX = if (offsetX.isNaN()) maxX else offsetX
                                    val baseY = if (offsetY.isNaN()) minY else offsetY
                                    offsetX = (baseX + dragAmount.x).coerceIn(minX, maxX)
                                    offsetY = (baseY + dragAmount.y).coerceIn(minY, maxY)
                                }
                            }
                            .clickable {
                                isLocalVideoPrimary = !isLocalVideoPrimary
                                registerInteraction()
                            }
                            .testTag("call_pip_swap_container")
                    ) {
                        AndroidView(
                            factory = {
                                pipRenderer.apply {
                                    (parent as? ViewGroup)?.removeView(this)
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(pipShape)
                        )
                        // Draw border above the video surface so it remains crisp on all devices
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .border(
                                    width = 1.5.dp,
                                    color = Color.White.copy(alpha = 0.65f),
                                    shape = pipShape
                                )
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.56f),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = stringResource(R.string.call_swap_video),
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Top-left minimize/PiP button so users can step outside the app while keeping the call live
        if (!isInPipMode && isOngoingCallStage && (controlsVisible || !canAutoHide)) {
            FilledIconButton(
                onClick = {
                    registerInteraction()
                    onMinimizeCall(state.isVideo)
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 16.dp)
                    .size(48.dp)
                    .testTag("call_minimize_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.call_minimize_cd),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Transient ring light style badge pill shown when toggling or swiping designs
        AnimatedVisibility(
            visible = !isInPipMode && isRingLightActive && showRingBadge,
            enter = fadeIn(animationSpec = tween(180)) +
                slideInVertically(animationSpec = tween(180)) { -it / 2 },
            exit = fadeOut(animationSpec = tween(320)) +
                slideOutVertically(animationSpec = tween(320)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 128.dp)
        ) {
            val activeStyle = state.ringLightStyle
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = CircleShape,
                modifier = Modifier
                    .border(
                        width = 1.2.dp,
                        brush = Brush.horizontalGradient(activeStyle.swatchColors),
                        shape = CircleShape
                    )
                    .testTag("call_ring_light_style_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(activeStyle.swatchColors))
                    )
                    Text(
                        text = stringResource(activeStyle.labelResId),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Top caller info & status (auto-hides smoothly after 3s of inactivity; hidden in system PiP mode)
        if (!isInPipMode) Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (isRingLightActive) 56.dp else 48.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!state.isVideo || state.stage != WebRtcConnectionStage.CONNECTED) {
                UserAvatar(
                    displayName = peerName,
                    avatarMediaId = peerAvatarMediaId,
                    networkModule = networkModule,
                    size = if (state.isVideo && isRingLightActive) 80.dp else 96.dp,
                    isOnline = state.peerIsOnline == true,
                    showOfflineDot = state.peerIsOnline != null,
                    enablePreviewOnTap = false
                )
            }

            AnimatedVisibility(
                visible = controlsVisible || !canAutoHide,
                enter = fadeIn(animationSpec = tween(220)) +
                    slideInVertically(animationSpec = tween(220)) { -it / 3 },
                exit = fadeOut(animationSpec = tween(360)) +
                    slideOutVertically(animationSpec = tween(360)) { -it / 3 }
            ) {
                Column(
                    modifier = Modifier
                        .then(
                            if (!state.isVideo || state.stage != WebRtcConnectionStage.CONNECTED) {
                                Modifier.padding(top = 18.dp)
                            } else {
                                Modifier
                            }
                        )
                        .then(
                            if (isRingLightActive) {
                                Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(Color.Black.copy(alpha = 0.44f))
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                            } else {
                                Modifier
                            }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = peerName,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    if (state.peerIsOnline != null && state.stage != WebRtcConnectionStage.CONNECTED) {
                        Spacer(modifier = Modifier.height(6.dp))
                        PresenceBadge(
                            isOnline = state.peerIsOnline == true,
                            onDarkSurface = true,
                            modifier = Modifier.testTag("call_peer_presence_badge")
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    val stageLabel = when (state.stage) {
                        WebRtcConnectionStage.CALLING -> stringResource(R.string.call_calling)
                        WebRtcConnectionStage.RINGING -> {
                            if (state.isIncoming) {
                                if (state.isVideo) stringResource(R.string.call_incoming_video)
                                else stringResource(R.string.call_incoming_audio)
                            } else {
                                stringResource(R.string.call_ringing)
                            }
                        }
                        WebRtcConnectionStage.CONNECTING -> stringResource(R.string.call_connecting)
                        WebRtcConnectionStage.CONNECTED -> DateTimeFormatters.formatDuration(state.durationSeconds)
                        WebRtcConnectionStage.RECONNECTING -> stringResource(R.string.call_reconnecting)
                        WebRtcConnectionStage.FAILED -> state.error?.toLocalizedMessage(context) ?: stringResource(R.string.err_call)
                        WebRtcConnectionStage.ENDED -> stringResource(R.string.call_ended)
                        WebRtcConnectionStage.IDLE -> ""
                    }

                    Text(
                        text = stageLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFF9DF2E3)
                    )
                }
            }
        }

        // Bottom call controls + Snapchat-style Face Glow & Filters dock (hidden in system PiP mode)
        AnimatedVisibility(
            visible = !isInPipMode && (controlsVisible || !canAutoHide),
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
                if (state.isVideo && !(state.isIncoming && state.stage == WebRtcConnectionStage.RINGING)) {
                    AnimatedVisibility(
                        visible = showEffectsTray,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        VideoEffectsTray(
                            selectedEffect = state.selectedEffect,
                            glowIntensity = state.glowIntensity,
                            isRingLightOn = state.isRingLightOn,
                            ringLightStyle = state.ringLightStyle,
                            onSelectEffect = { preset ->
                                registerInteraction()
                                viewModel.selectVideoEffect(preset)
                            },
                            onGlowChanged = { value ->
                                registerInteraction()
                                viewModel.setGlowIntensity(value)
                            },
                            onToggleRingLight = {
                                registerInteraction()
                                val turningOn = !state.isRingLightOn
                                viewModel.toggleRingLight()
                                if (turningOn) flashRingLightBadge()
                            },
                            onSelectRingLightStyle = { style ->
                                registerInteraction()
                                viewModel.selectRingLightStyle(style)
                                flashRingLightBadge()
                            },
                            onClose = {
                                registerInteraction()
                                showEffectsTray = false
                            }
                        )
                    }

                    if (!showEffectsTray) {
                    val hasActiveEffect = state.selectedEffect != VideoEffectPreset.NONE || state.glowIntensity > 0.05f
                    Row(
                        modifier = Modifier.padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (hasActiveEffect) Color(0xFF14B8A6).copy(alpha = 0.88f) else Color.Black.copy(alpha = 0.56f),
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = if (hasActiveEffect) 0.7f else 0.25f),
                                    CircleShape
                                )
                                .clickable {
                                    registerInteraction()
                                    showEffectsTray = true
                                }
                                .testTag("call_effects_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = stringResource(R.string.call_effects_button),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (hasActiveEffect) {
                                        stringResource(state.selectedEffect.labelResId)
                                    } else {
                                        stringResource(R.string.call_effects_button)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }

                        Surface(
                            color = if (state.isRingLightOn) Color.White else Color.Black.copy(alpha = 0.56f),
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (state.isRingLightOn) 2.dp else 1.dp,
                                    brush = if (state.isRingLightOn) {
                                        Brush.horizontalGradient(state.ringLightStyle.swatchColors)
                                    } else {
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.25f),
                                                Color.White.copy(alpha = 0.25f)
                                            )
                                        )
                                    },
                                    shape = CircleShape
                                )
                                .clickable {
                                    registerInteraction()
                                    val turningOn = !state.isRingLightOn
                                    viewModel.toggleRingLight()
                                    if (turningOn) flashRingLightBadge()
                                }
                                .testTag("call_ring_light_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LightMode,
                                    contentDescription = stringResource(R.string.call_ring_light_cd),
                                    tint = if (state.isRingLightOn) Color(0xFF0A2421) else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (state.isRingLightOn) {
                                        stringResource(state.ringLightStyle.labelResId)
                                    } else {
                                        stringResource(R.string.call_ring_light_button)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (state.isRingLightOn) Color(0xFF0A2421) else Color.White
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                color = Color.Black.copy(alpha = 0.50f),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(vertical = 20.dp, horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.isIncoming && state.stage == WebRtcConnectionStage.RINGING) {
                        FilledIconButton(
                            onClick = { viewModel.rejectIncomingCall { exitCallOnce() } },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFD93B30)),
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .testTag("call_reject_button")
                        ) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = stringResource(R.string.call_reject), tint = Color.White)
                        }
                        FilledIconButton(
                            onClick = { viewModel.acceptIncomingCall() },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF16A34A)),
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .testTag("call_accept_button")
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = stringResource(R.string.call_accept), tint = Color.White)
                        }
                    } else {
                        FilledIconButton(
                            onClick = {
                                registerInteraction()
                                viewModel.toggleMute()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (state.isMuted) Color.White else Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("call_mute_button")
                        ) {
                            Icon(
                                imageVector = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = stringResource(R.string.call_mute),
                                tint = if (state.isMuted) Color.Black else Color.White
                            )
                        }

                        if (state.isVideo) {
                            FilledIconButton(
                                onClick = {
                                    registerInteraction()
                                    viewModel.toggleCamera()
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = if (!state.isCameraOn) Color.White else Color.White.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("call_camera_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (state.isCameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                                    contentDescription = stringResource(R.string.call_camera_off),
                                    tint = if (!state.isCameraOn) Color.Black else Color.White
                                )
                            }

                            FilledIconButton(
                                onClick = {
                                    registerInteraction()
                                    viewModel.switchCamera()
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = Color.White.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier
                                    .size(54.dp)
                                    .testTag("call_switch_camera_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Cameraswitch,
                                    contentDescription = stringResource(R.string.call_flip_camera),
                                    tint = Color.White
                                )
                            }
                        }

                        FilledIconButton(
                            onClick = {
                                registerInteraction()
                                viewModel.toggleSpeaker()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (state.isSpeakerOn) Color.White else Color.White.copy(alpha = 0.16f)
                            ),
                            modifier = Modifier
                                .size(54.dp)
                                .testTag("call_speaker_button")
                        ) {
                            Icon(
                                Icons.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.call_speaker),
                                tint = if (state.isSpeakerOn) Color.Black else Color.White
                            )
                        }

                        FilledIconButton(
                            onClick = { viewModel.endCall { exitCallOnce() } },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFD93B30)),
                            modifier = Modifier
                                .size(62.dp)
                                .testTag("call_end_button")
                        ) {
                            Icon(
                                Icons.Rounded.CallEnd,
                                contentDescription = stringResource(R.string.call_end),
                                tint = Color.White
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun VideoEffectsTray(
    selectedEffect: VideoEffectPreset,
    glowIntensity: Float,
    isRingLightOn: Boolean,
    ringLightStyle: RingLightStyle,
    onSelectEffect: (VideoEffectPreset) -> Unit,
    onGlowChanged: (Float) -> Unit,
    onToggleRingLight: () -> Unit,
    onSelectRingLightStyle: (RingLightStyle) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = Color(0xCC0D1413),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF9DF2E3),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.call_effects_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        color = if (isRingLightOn) Color.White else Color.White.copy(alpha = 0.14f),
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleRingLight)
                            .testTag("call_ring_light_tray_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LightMode,
                                contentDescription = stringResource(R.string.call_ring_light_cd),
                                tint = if (isRingLightOn) Color(0xFF0A2421) else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.call_ring_light_button),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isRingLightOn) Color(0xFF0A2421) else Color.White
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("call_effects_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = Color.White
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.call_glow_intensity),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Slider(
                    value = glowIntensity,
                    onValueChange = onGlowChanged,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF9DF2E3),
                        activeTrackColor = Color(0xFF14B8A6),
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("call_glow_slider")
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${(glowIntensity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF9DF2E3)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.call_ring_light_section_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(RingLightStyle.entries, key = { "ring_${it.name}" }) { style ->
                    val isSelected = isRingLightOn && ringLightStyle == style
                    Surface(
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.12f),
                        shape = CircleShape,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                brush = Brush.horizontalGradient(style.swatchColors),
                                shape = CircleShape
                            )
                            .clickable { onSelectRingLightStyle(style) }
                            .testTag("call_ring_light_style_${style.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(style.swatchColors))
                                    .border(0.8.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
                            )
                            Text(
                                text = stringResource(style.labelResId),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color(0xFF0A2421) else Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(VideoEffectPreset.entries, key = { it.name }) { preset ->
                    val isSelected = selectedEffect == preset
                    val lensColor = Color(preset.badgeColorHex)
                    val icon = when (preset) {
                        VideoEffectPreset.NONE -> Icons.Rounded.Visibility
                        VideoEffectPreset.FACE_GLOW -> Icons.Rounded.FaceRetouchingNatural
                        VideoEffectPreset.SOFT_SKIN -> Icons.Rounded.Spa
                        VideoEffectPreset.ROSE_BLUSH -> Icons.Rounded.Favorite
                        VideoEffectPreset.GOLDEN_HOUR -> Icons.Rounded.WbSunny
                        VideoEffectPreset.COOL_CRISP -> Icons.Rounded.Flare
                        VideoEffectPreset.NEON_VIBE -> Icons.Rounded.AutoAwesome
                        VideoEffectPreset.VINTAGE_FILM -> Icons.Rounded.FilterVintage
                        VideoEffectPreset.SPARKLE_AURA -> Icons.Rounded.AutoAwesome
                        VideoEffectPreset.SUNGLASSES -> Icons.Rounded.Visibility
                        VideoEffectPreset.HEART_CROWN -> Icons.Rounded.Favorite
                        VideoEffectPreset.HALO_ANGEL -> Icons.Rounded.WbSunny
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectEffect(preset) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("call_effect_${preset.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) lensColor.copy(alpha = 0.92f)
                                    else Color.White.copy(alpha = 0.14f)
                                )
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) Color.White else lensColor.copy(alpha = 0.7f),
                                    shape = CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = stringResource(preset.labelResId),
                                tint = if (isSelected && preset == VideoEffectPreset.FACE_GLOW) Color.Black else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(preset.labelResId),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color(0xFF9DF2E3) else Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}
