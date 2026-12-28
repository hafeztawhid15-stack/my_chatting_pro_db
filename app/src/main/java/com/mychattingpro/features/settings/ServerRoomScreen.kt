package com.mychattingpro.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.mychattingpro.core.common.AppError

@Composable
fun ServerRoomScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenOwnerMonitor: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val palette = remember(isDark) { serverRoomPalette(isDark) }
    val isOnline = uiState.serverIsOnline
    var pendingTargetOnline by remember { mutableStateOf<Boolean?>(null) }
    var isBoxOpen by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        viewModel.loadServerStatus()
    }

    val accentColor by animateColorAsState(
        targetValue = if (isOnline) palette.online else palette.offline,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "room_accent"
    )
    val accentGlow by animateColorAsState(
        targetValue = if (isOnline) palette.onlineGlow else palette.offlineGlow,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "room_accent_glow"
    )
    val secondaryAccent by animateColorAsState(
        targetValue = if (isOnline) palette.onlineSecondary else palette.offlineSecondary,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "room_accent_secondary"
    )
    val statusTextColor by animateColorAsState(
        targetValue = if (isOnline) palette.onlineText else palette.offlineText,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "room_status_text"
    )
    val powerFraction by animateFloatAsState(
        targetValue = if (isOnline) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "power_fraction"
    )

    // 3D hinged front door angle: 0° closed -> -108° swung open to the left
    val doorAngle by animateFloatAsState(
        targetValue = if (isBoxOpen) -108f else 0f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessLow
        ),
        label = "box_door_rotation"
    )
    val doorAlpha by animateFloatAsState(
        targetValue = if (isBoxOpen) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (isBoxOpen) 420 else 280,
            delayMillis = if (isBoxOpen) 160 else 0,
            easing = FastOutSlowInEasing
        ),
        label = "box_door_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.bgTop, palette.bgMid, palette.bgBottom)
                )
            )
    ) {
        ServerRoomBackdropCanvas(
            isOnline = isOnline,
            powerFraction = powerFraction,
            accentColor = accentColor,
            accentGlow = accentGlow,
            secondaryAccent = secondaryAccent,
            palette = palette,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal icon-only top bar (high-contrast pill buttons stay visible over dark/strobe backdrop)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xE60F172A),
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.45f)),
                    shadowElevation = 6.dp
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("server_room_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xE60F172A),
                    border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.45f)),
                    shadowElevation = 6.dp
                ) {
                    IconButton(
                        onClick = { viewModel.loadServerStatus() },
                        enabled = !uiState.isLoadingServerStatus && !uiState.isTogglingServerStatus,
                        modifier = Modifier.testTag("server_room_refresh_button")
                    ) {
                        if (uiState.isLoadingServerStatus) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.action_retry),
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            // Centered industrial switch box assembly
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 430.dp)
                        .padding(start = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Flush top-rim deck: Power conduits (left) + Emergency Beacon Light (center) + Latch (right)
                    // Non-overlapping Row keeps every touch target clear on narrow screens and large font scales
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 54.dp)
                            .height(56.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            contentAlignment = Alignment.BottomStart
                        ) {
                            IndustrialConduitWires(
                                isOnline = isOnline,
                                powerFraction = powerFraction,
                                accentGlow = accentGlow,
                                isTop = true,
                                modifier = Modifier
                                    .padding(start = 10.dp)
                                    .width(68.dp)
                                    .height(54.dp)
                            )
                        }

                        EmergencyBeaconLight(
                            isOnline = isOnline
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            contentAlignment = Alignment.BottomEnd
                        ) {
                            BoxOpenLatchButton(
                                isOpen = isBoxOpen,
                                accentGlow = accentGlow,
                                isOnline = isOnline,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isBoxOpen = !isBoxOpen
                                },
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                    }

                    // Switch Box Body + Right Side Red Lever Switch
                    val boxHeight = 420.dp
                    val boxShape = RoundedCornerShape(24.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(boxHeight),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Main enclosure frame (housing interior racks + hinged green front door)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(boxHeight)
                        ) {
                            // Outer steel box chassis backing (always visible as enclosure rim)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .shadow(
                                        elevation = 22.dp,
                                        shape = boxShape,
                                        ambientColor = Color.Black,
                                        spotColor = accentColor
                                    )
                                    .clip(boxShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                Color(0xFF198740),
                                                Color(0xFF0E5E2B),
                                                Color(0xFF073A1A)
                                            )
                                        )
                                    )
                                    .border(
                                        width = 2.dp,
                                        color = if (isOnline) Color(0xFF4ADE80).copy(alpha = 0.55f)
                                        else Color(0xFFEF4444).copy(alpha = 0.52f),
                                        shape = boxShape
                                    )
                                    .padding(9.dp)
                            ) {
                                // Deep dark interior cavity containing ALL original animations!
                                val cavityShape = RoundedCornerShape(17.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(cavityShape)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color(0xFF050B16),
                                                    Color(0xFF081426),
                                                    Color(0xFF040912)
                                                )
                                            )
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = accentColor.copy(alpha = if (isOnline) 0.45f else 0.30f),
                                            shape = cavityShape
                                        )
                                ) {
                                    // Subtle inner corner bolts inside enclosure
                                    Canvas(modifier = Modifier.matchParentSize()) {
                                        val pad = 10.dp.toPx()
                                        val pts = listOf(
                                            Offset(pad, pad),
                                            Offset(size.width - pad, pad),
                                            Offset(pad, size.height - pad),
                                            Offset(size.width - pad, size.height - pad)
                                        )
                                        pts.forEach { pt ->
                                            drawCircle(Color(0xFF334155), 3.dp.toPx(), pt)
                                            drawCircle(Color(0xFF0F172A), 1.3.dp.toPx(), pt)
                                        }
                                    }

                                    // Original Server Vault animations mounted cleanly INSIDE the box!
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 10.dp, vertical = 14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        ServerVaultCanvas(
                                            isOnline = isOnline,
                                            powerFraction = powerFraction,
                                            accentColor = accentColor,
                                            accentGlow = accentGlow,
                                            secondaryAccent = secondaryAccent,
                                            palette = serverRoomPalette(isDark = true),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                        )

                                        Spacer(modifier = Modifier.height(10.dp))

                                        // 4 Live Equalizer Node Telemetry Tiles in a spacious 2x2 grid so Bengali labels read crisply
                                        val darkCabinetPalette = remember { serverRoomPalette(isDark = true) }
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                TelemetryNodeTile(
                                                    title = stringResource(R.string.server_room_node_api),
                                                    isOnline = isOnline,
                                                    phaseOffset = 0.0f,
                                                    accentColor = accentColor,
                                                    secondaryAccent = secondaryAccent,
                                                    palette = darkCabinetPalette,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TelemetryNodeTile(
                                                    title = stringResource(R.string.server_room_node_db),
                                                    isOnline = isOnline,
                                                    phaseOffset = 1.1f,
                                                    accentColor = accentColor,
                                                    secondaryAccent = secondaryAccent,
                                                    palette = darkCabinetPalette,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                TelemetryNodeTile(
                                                    title = stringResource(R.string.server_room_node_rt),
                                                    isOnline = isOnline,
                                                    phaseOffset = 2.2f,
                                                    accentColor = accentColor,
                                                    secondaryAccent = secondaryAccent,
                                                    palette = darkCabinetPalette,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TelemetryNodeTile(
                                                    title = stringResource(R.string.server_room_node_media),
                                                    isOnline = isOnline,
                                                    phaseOffset = 3.3f,
                                                    accentColor = accentColor,
                                                    secondaryAccent = secondaryAccent,
                                                    palette = darkCabinetPalette,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // 3D Hinged Green Industrial Front Cover Door (swings open on left hinge!)
                            if (doorAlpha > 0.01f) {
                                GreenSwitchBoxDoor(
                                    isOnline = isOnline,
                                    accentGlow = accentGlow,
                                    onToggleDoor = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        isBoxOpen = !isBoxOpen
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                            rotationY = doorAngle
                                            cameraDistance = 14f * density
                                            alpha = doorAlpha
                                        }
                                )
                            }
                        }

                        // Right-side red industrial lever switch (attached flush to box!)
                        SideRedLeverSwitch(
                            isOnline = isOnline,
                            isBusy = uiState.isTogglingServerStatus,
                            accentGlow = accentGlow,
                            onTogglePower = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                pendingTargetOnline = !isOnline
                            },
                            modifier = Modifier.height(boxHeight)
                        )
                    }

                    // Bottom industrial power cables exiting box
                    IndustrialConduitWires(
                        isOnline = isOnline,
                        powerFraction = powerFraction,
                        accentGlow = accentGlow,
                        isTop = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 54.dp)
                            .height(42.dp)
                    )
                }
            }

            // Compact backend status notice / error banner ONLY when present
            uiState.ownerNotice?.let { notice ->
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.10f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            uiState.ownerError?.let { err ->
                val needsUnlock = err is AppError.InvalidOwnerKey ||
                    err is AppError.OwnerAccessDenied ||
                    !uiState.hasSavedOwnerKey
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.offline.copy(alpha = if (palette.isDark) 0.16f else 0.10f),
                    border = BorderStroke(1.dp, palette.offline.copy(alpha = 0.50f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = err.toLocalizedMessage(context),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.offlineText,
                            textAlign = TextAlign.Center
                        )
                        if (needsUnlock) {
                            TextButton(
                                onClick = onOpenOwnerMonitor,
                                modifier = Modifier.testTag("server_room_unlock_key_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.owner_unlock_btn),
                                    color = palette.textPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    val confirmTarget = pendingTargetOnline
    if (confirmTarget != null) {
        val turningOff = !confirmTarget
        AlertDialog(
            onDismissRequest = { pendingTargetOnline = null },
            containerColor = palette.panel,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textMuted,
            icon = {
                Icon(
                    imageVector = if (turningOff) Icons.Rounded.WarningAmber else Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = if (turningOff) palette.offline else palette.online
                )
            },
            title = {
                Text(
                    text = stringResource(
                        if (turningOff) R.string.server_room_confirm_off_title
                        else R.string.server_room_confirm_on_title
                    ),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(
                        if (turningOff) R.string.server_room_confirm_off_body
                        else R.string.server_room_confirm_on_body
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingTargetOnline = null
                        viewModel.toggleServerStatus(confirmTarget)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (turningOff) palette.offline else palette.online,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("server_room_confirm_action_button")
                ) {
                    Text(
                        text = stringResource(
                            if (turningOff) R.string.server_room_confirm_off_btn
                            else R.string.server_room_confirm_on_btn
                        ),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingTargetOnline = null },
                    modifier = Modifier.testTag("server_room_cancel_action_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = palette.textMuted
                    )
                }
            }
        )
    }
}

@Composable
private fun TelemetryNodeTile(
    title: String,
    isOnline: Boolean,
    phaseOffset: Float,
    accentColor: Color,
    secondaryAccent: Color,
    palette: ServerRoomPalette,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "eq_$title")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eq_phase"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.nodeTileBg,
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isOnline) 0.30f else 0.22f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Canvas(modifier = Modifier.size(width = 24.dp, height = 12.dp)) {
                val barW = 4.2.dp.toPx()
                val gap = 4.0.dp.toPx()
                for (b in 0..2) {
                    val hFrac = if (isOnline) {
                        0.32f + 0.68f * ((kotlin.math.sin(phase + phaseOffset + b * 1.4f) + 1f) * 0.5f)
                    } else {
                        0.20f
                    }
                    val bh = size.height * hFrac
                    val bx = b * (barW + gap) + 1.dp.toPx()
                    drawRoundRect(
                        color = if (b == 1 && isOnline) secondaryAccent else accentColor,
                        topLeft = Offset(bx, size.height - bh),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(
                    if (isOnline) R.string.server_room_state_active
                    else R.string.server_room_state_paused
                ),
                style = MaterialTheme.typography.labelSmall,
                color = if (isOnline) palette.onlineText else palette.offlineText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}
