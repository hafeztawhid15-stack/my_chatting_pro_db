package com.mychattingpro.features.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Animated minimalist Owner Vault lock screen with a living radar-shield emblem,
 * key-verification spin animation, and shake feedback on invalid keys.
 */
@Composable
fun OwnerVaultGateContent(
    ownerKeyInput: String,
    showOwnerKey: Boolean,
    isVerifying: Boolean,
    errorText: String?,
    onKeyChange: (String) -> Unit,
    onToggleShowKey: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val errorColor = MaterialTheme.colorScheme.error
    val accent = if (errorText != null) errorColor else primary

    val infinite = rememberInfiniteTransition(label = "owner_vault_ambient")
    val slowSpin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vault_slow_spin"
    )
    val fastSpin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vault_fast_spin"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vault_pulse"
    )
    val keyBreath by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vault_key_breath"
    )

    // Subtle horizontal shake when key is invalid
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            listOf(-18f, 18f, -12f, 12f, -6f, 6f, 0f).forEach { target ->
                shakeOffset.animateTo(target, tween(durationMillis = 48, easing = LinearEasing))
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient radial vault glow behind the form
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.36f)
            val radius = size.minDimension * (0.58f + pulse * 0.08f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = if (isVerifying) 0.22f else 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Animated Vault Lock Emblem
            Box(
                modifier = Modifier.size(164.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val baseR = size.minDimension * 0.34f

                    // Expanding soft radar wave
                    val waveR = baseR + (size.minDimension * 0.16f) * pulse
                    drawCircle(
                        color = accent.copy(alpha = (1f - pulse) * (if (isVerifying) 0.42f else 0.24f)),
                        radius = waveR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Outer segmented rotating dial ring
                    val dialR = size.minDimension * 0.44f
                    val dialAngle = if (isVerifying) fastSpin else slowSpin
                    val segments = 12
                    for (i in 0 until segments) {
                        val a = (dialAngle + i * (360f / segments)) * (PI / 180.0)
                        val inner = dialR - if (i % 3 == 0) 9.dp.toPx() else 5.dp.toPx()
                        val start = Offset(
                            cx + (inner * cos(a)).toFloat(),
                            cy + (inner * sin(a)).toFloat()
                        )
                        val end = Offset(
                            cx + (dialR * cos(a)).toFloat(),
                            cy + (dialR * sin(a)).toFloat()
                        )
                        drawLine(
                            color = accent.copy(alpha = if (i % 3 == 0) 0.65f else 0.28f),
                            start = start,
                            end = end,
                            strokeWidth = if (i % 3 == 0) 2.5.dp.toPx() else 1.4.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Smooth sweep arc (accelerates brightly during key verification)
                    val arcSize = size.minDimension * 0.78f
                    val arcTopLeft = Offset(cx - arcSize / 2f, cy - arcSize / 2f)
                    drawArc(
                        color = accent.copy(alpha = 0.18f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = Size(arcSize, arcSize),
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawArc(
                        color = accent.copy(alpha = if (isVerifying) 0.95f else 0.65f),
                        startAngle = if (isVerifying) -fastSpin * 1.4f else slowSpin * 1.5f,
                        sweepAngle = if (isVerifying) 115f else 72f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = Size(arcSize, arcSize),
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // Glowing inner vault core
                val coreScale = if (isVerifying || ownerKeyInput.isNotEmpty()) keyBreath else 1f
                Surface(
                    shape = CircleShape,
                    color = if (errorText != null) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        primaryContainer
                    },
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .size(86.dp)
                        .graphicsLayer {
                            scaleX = coreScale
                            scaleY = coreScale
                        }
                        .border(
                            width = 1.5.dp,
                            color = accent.copy(alpha = 0.55f),
                            shape = CircleShape
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = when {
                                isVerifying -> 2
                                ownerKeyInput.isNotEmpty() -> 1
                                else -> 0
                            },
                            transitionSpec = {
                                (fadeIn(tween(220)) + scaleIn(initialScale = 0.72f)) togetherWith
                                    fadeOut(tween(180))
                            },
                            label = "vault_icon_switch"
                        ) { state ->
                            val icon = when (state) {
                                2 -> Icons.Rounded.LockOpen
                                1 -> Icons.Rounded.Key
                                else -> Icons.Rounded.Shield
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier
                                    .size(40.dp)
                                    .graphicsLayer {
                                        if (state == 2) rotationZ = sin(fastSpin * PI / 180.0).toFloat() * 14f
                                        if (state == 1) rotationZ = -22f
                                    }
                            )
                        }
                    }
                }
            }

            // Minimal crisp Owner Title (clutter-free)
            Text(
                text = stringResource(R.string.settings_owner_name),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Clean Key Input Field
            OutlinedTextField(
                value = ownerKeyInput,
                onValueChange = onKeyChange,
                label = { Text(stringResource(R.string.owner_key_label)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.85f)
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = primary,
                    unfocusedBorderColor = primary.copy(alpha = 0.42f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                visualTransformation = if (showOwnerKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(
                        onClick = onToggleShowKey,
                        modifier = Modifier.testTag("owner_key_visibility_toggle")
                    ) {
                        Icon(
                            imageVector = if (showOwnerKey) {
                                Icons.Rounded.VisibilityOff
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = stringResource(R.string.owner_key_label)
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("owner_key_input")
            )

            if (errorText != null) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = errorColor,
                    textAlign = TextAlign.Center
                )
            }

            // Sleek Unlock Button
            Button(
                onClick = onSubmit,
                enabled = !isVerifying,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("owner_unlock_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.owner_unlock_btn),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Slow, majestic 3D double-door vault opening overlay.
 * Once the Owner Monitor Key succeeds, the ornate central key slowly turns, warm
 * emerald-gold light builds along the seam, both heavy doors smoothly swing wide open
 * in 3D, and the camera glides straight through the doorway into the live dashboard.
 */
@Composable
fun OwnerVaultDoorOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val bgDeep = Color(0xFF020906)
    val doorDark = Color(0xFF06150F)
    val doorMid = Color(0xFF0E291F)
    val highlightGold = Color(0xFFE6FFF5)
    val trim = primary.copy(alpha = 0.78f)
    val density = LocalDensity.current.density

    val keyTurn = remember { Animatable(0f) }
    val haloGlow = remember { Animatable(0f) }
    val seamGlow = remember { Animatable(0f) }
    val badgeFade = remember { Animatable(1f) }
    val doorOpen = remember { Animatable(0f) }
    val walkThrough = remember { Animatable(0f) }
    val overlayFade = remember { Animatable(1f) }

    val motes = remember {
        listOf(
            Triple(0.46f, 0.32f, 2.4f),
            Triple(0.54f, 0.44f, 1.8f),
            Triple(0.48f, 0.58f, 2.9f),
            Triple(0.52f, 0.26f, 1.6f),
            Triple(0.43f, 0.49f, 2.1f),
            Triple(0.57f, 0.63f, 2.6f),
            Triple(0.50f, 0.72f, 1.9f),
            Triple(0.45f, 0.38f, 1.5f),
            Triple(0.55f, 0.35f, 2.2f),
            Triple(0.51f, 0.52f, 2.5f)
        )
    }

    LaunchedEffect(Unit) {
        // Stage 1: calm anticipation — halo wakes up & key slowly turns (0.0s -> 0.9s)
        val haloJob = launch {
            haloGlow.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing))
        }
        val keyJob = launch {
            delay(140L)
            keyTurn.animateTo(
                90f,
                tween(durationMillis = 780, easing = CubicBezierEasing(0.35f, 0.0f, 0.2f, 1.0f))
            )
        }
        haloJob.join()
        keyJob.join()

        // Stage 2: soft pause + center light seam blooms as lock disengages (0.9s -> 1.5s)
        val seamJob = launch {
            seamGlow.animateTo(1f, tween(durationMillis = 560, easing = FastOutSlowInEasing))
        }
        val badgeJob = launch {
            delay(180L)
            badgeFade.animateTo(0f, tween(durationMillis = 480, easing = FastOutSlowInEasing))
        }
        seamJob.join()
        badgeJob.join()

        // Stage 3 & 4: heavy 3D doors swing slowly open while camera glides inside
        val doorJob = launch {
            doorOpen.animateTo(
                1f,
                tween(durationMillis = 2050, easing = CubicBezierEasing(0.30f, 0.0f, 0.16f, 1.0f))
            )
        }
        val glideJob = launch {
            delay(820L)
            walkThrough.animateTo(
                1f,
                tween(durationMillis = 1550, easing = CubicBezierEasing(0.36f, 0.0f, 0.22f, 1.0f))
            )
        }
        val fadeJob = launch {
            delay(1750L)
            overlayFade.animateTo(
                0f,
                tween(durationMillis = 720, easing = FastOutSlowInEasing)
            )
        }
        doorJob.join()
        glideJob.join()
        fadeJob.join()
        onFinished()
    }

    // Subtle zoom-through so the user genuinely feels like walking past the open doors
    val portalScale = 1f + walkThrough.value * 0.34f
    val softVeilAlpha = ((1f - doorOpen.value * 0.72f) * 0.62f * overlayFade.value).coerceIn(0f, 0.65f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayFade.value }
            .testTag("owner_vault_door_overlay")
    ) {
        // Atmospheric inner veil so the dashboard gracefully reveals from soft light
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (softVeilAlpha > 0.01f) {
                drawRect(color = bgDeep.copy(alpha = softVeilAlpha))
            }

            // Warm volumetric light rays fanning out from the parting doorway
            val lightStrength = (seamGlow.value * 0.58f * (1f - walkThrough.value * 0.78f)).coerceIn(0f, 0.6f)
            if (lightStrength > 0.01f) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val raySpread = size.maxDimension * (0.26f + doorOpen.value * 0.62f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            highlightGold.copy(alpha = lightStrength * 0.55f),
                            primary.copy(alpha = lightStrength * 0.42f),
                            primary.copy(alpha = lightStrength * 0.12f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = raySpread
                    )
                )
            }

            // Gentle drifting light motes emerging through the open doorway
            if (doorOpen.value > 0.05f && walkThrough.value < 0.95f) {
                val moteFade = (doorOpen.value * (1f - walkThrough.value)).coerceIn(0f, 1f)
                motes.forEachIndexed { idx, (fx, fy, rDp) ->
                    val driftX = (fx - 0.5f) * doorOpen.value * 2.2f
                    val driftY = (if (idx % 2 == 0) -1f else 1f) * doorOpen.value * 0.06f
                    val cx = (fx + driftX) * size.width
                    val cy = (fy + driftY) * size.height
                    drawCircle(
                        color = highlightGold.copy(alpha = moteFade * (0.22f + (idx % 3) * 0.12f)),
                        radius = rDp.dp.toPx() * (1f + walkThrough.value * 0.8f),
                        center = Offset(cx, cy)
                    )
                }
            }
        }

        // Left & Right 3D Swinging Grand Doors (scaled gently outward during walk-through)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = portalScale
                    scaleY = portalScale
                }
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                VaultDoorLeaf(
                    isLeft = true,
                    doorDark = doorDark,
                    doorMid = doorMid,
                    bgDeep = bgDeep,
                    trim = trim,
                    seamGlow = seamGlow.value,
                    openProgress = doorOpen.value,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            rotationY = -108f * doorOpen.value
                            cameraDistance = 16f * density
                        }
                )
                VaultDoorLeaf(
                    isLeft = false,
                    doorDark = doorDark,
                    doorMid = doorMid,
                    bgDeep = bgDeep,
                    trim = trim,
                    seamGlow = seamGlow.value,
                    openProgress = doorOpen.value,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(1f, 0.5f)
                            rotationY = 108f * doorOpen.value
                            cameraDistance = 16f * density
                        }
                )
            }
        }

        // Luminous vertical center seam light building anticipation before doors part
        val beamVisibility = (seamGlow.value * (1f - doorOpen.value * 2.4f)).coerceIn(0f, 1f)
        if (beamVisibility > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width((2f + seamGlow.value * 10f + doorOpen.value * 18f).dp)
                    .fillMaxHeight()
                    .alpha(beamVisibility)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                primary.copy(alpha = 0.7f),
                                highlightGold,
                                primary.copy(alpha = 0.7f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // Ornate center circular vault lock medallion with slow key turn
        if (badgeFade.value > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(132.dp)
                    .graphicsLayer {
                        alpha = badgeFade.value
                        val pop = 0.94f + haloGlow.value * 0.06f + (1f - badgeFade.value) * 0.24f
                        scaleX = pop
                        scaleY = pop
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    // Soft breathing outer aura
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primary.copy(alpha = 0.48f * haloGlow.value),
                                primary.copy(alpha = 0.14f * haloGlow.value),
                                Color.Transparent
                            )
                        ),
                        radius = r * (1.05f + haloGlow.value * 0.25f)
                    )
                    // Deep core disc
                    drawCircle(
                        color = Color(0xFF05140E),
                        radius = r * 0.74f
                    )
                    // Outer metallic ring
                    drawCircle(
                        color = trim.copy(alpha = 0.45f + haloGlow.value * 0.45f),
                        radius = r * 0.74f,
                        style = Stroke(width = 2.6.dp.toPx())
                    )
                    // Inner subtle tick circle
                    drawCircle(
                        color = highlightGold.copy(alpha = 0.22f + haloGlow.value * 0.28f),
                        radius = r * 0.59f,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    // Smooth glowing progress arc tracking the key turn
                    drawArc(
                        color = highlightGold.copy(alpha = 0.92f),
                        startAngle = -90f,
                        sweepAngle = 360f * (keyTurn.value / 90f).coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = Offset(r * 0.26f, r * 0.26f),
                        size = Size(r * 1.48f, r * 1.48f),
                        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Icon(
                    imageVector = if (keyTurn.value > 68f) Icons.Rounded.LockOpen else Icons.Rounded.Key,
                    contentDescription = null,
                    tint = highlightGold,
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            rotationZ = keyTurn.value
                        }
                )
            }
        }
    }
}

@Composable
private fun VaultDoorLeaf(
    isLeft: Boolean,
    doorDark: Color,
    doorMid: Color,
    bgDeep: Color,
    trim: Color,
    seamGlow: Float,
    openProgress: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Rich vertical-and-horizontal metallic door leaf
        drawRect(
            brush = Brush.horizontalGradient(
                colors = if (isLeft) {
                    listOf(bgDeep, doorDark, doorMid)
                } else {
                    listOf(doorMid, doorDark, bgDeep)
                }
            )
        )

        // Subtle overhead lighting wash across each leaf
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.04f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.28f)
                )
            )
        )

        // Recessed upper & lower architectural panels with double bevel
        val padX = w * 0.14f
        val panelW = w - padX * 2f
        val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
        val innerCorner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        val inset = 7.dp.toPx()

        listOf(h * 0.10f to h * 0.31f, h * 0.59f to h * 0.31f).forEach { (top, height) ->
            drawRoundRect(
                color = bgDeep.copy(alpha = 0.56f),
                topLeft = Offset(padX, top),
                size = Size(panelW, height),
                cornerRadius = corner
            )
            drawRoundRect(
                color = trim.copy(alpha = 0.26f + seamGlow * 0.24f),
                topLeft = Offset(padX, top),
                size = Size(panelW, height),
                cornerRadius = corner,
                style = Stroke(width = 1.4.dp.toPx())
            )
            drawRoundRect(
                color = trim.copy(alpha = 0.12f + seamGlow * 0.16f),
                topLeft = Offset(padX + inset, top + inset),
                size = Size((panelW - inset * 2f).coerceAtLeast(1f), (height - inset * 2f).coerceAtLeast(1f)),
                cornerRadius = innerCorner,
                style = Stroke(width = 0.9.dp.toPx())
            )
        }

        // Sleek center horizontal trim bands
        listOf(0.455f, 0.545f).forEach { frac ->
            drawLine(
                color = trim.copy(alpha = 0.22f + seamGlow * 0.34f),
                start = Offset(0f, h * frac),
                end = Offset(w, h * frac),
                strokeWidth = 1.4.dp.toPx()
            )
        }

        // Sculpted corner rivets on each panel for metallic vault realism
        val rivetR = 2.dp.toPx()
        val rivetInset = 12.dp.toPx()
        listOf(h * 0.10f to h * 0.31f, h * 0.59f to h * 0.31f).forEach { (top, height) ->
            listOf(
                Offset(padX + rivetInset, top + rivetInset),
                Offset(padX + panelW - rivetInset, top + rivetInset),
                Offset(padX + rivetInset, top + height - rivetInset),
                Offset(padX + panelW - rivetInset, top + height - rivetInset)
            ).forEach { pt ->
                drawCircle(
                    color = trim.copy(alpha = 0.35f + seamGlow * 0.25f),
                    radius = rivetR,
                    center = pt
                )
            }
        }

        // Vertical sculpted metallic handle near the center seam
        val handleX = if (isLeft) w - 22.dp.toPx() else 15.dp.toPx()
        val handleH = h * 0.15f
        val handleTop = h * 0.425f
        drawRoundRect(
            color = bgDeep.copy(alpha = 0.8f),
            topLeft = Offset(handleX - 2.dp.toPx(), handleTop - 3.dp.toPx()),
            size = Size(11.dp.toPx(), handleH + 6.dp.toPx()),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        )
        drawRoundRect(
            color = trim.copy(alpha = 0.55f + seamGlow * 0.4f),
            topLeft = Offset(handleX, handleTop),
            size = Size(7.dp.toPx(), handleH),
            cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
        )

        // Glowing inner seam edge highlight
        val edgeX = if (isLeft) w - 2.dp.toPx() else 2.dp.toPx()
        drawLine(
            color = trim.copy(alpha = 0.42f + seamGlow * 0.58f),
            start = Offset(edgeX, 0f),
            end = Offset(edgeX, h),
            strokeWidth = 2.8.dp.toPx()
        )

        // Realistic 3D depth shading darkening the leaf slightly as it swings away from center light
        if (openProgress > 0.01f) {
            drawRect(color = Color.Black.copy(alpha = (openProgress * 0.42f).coerceIn(0f, 0.45f)))
        }
    }
}
