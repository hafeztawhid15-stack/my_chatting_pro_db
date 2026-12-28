package com.mychattingpro.features.settings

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

@Composable
internal fun BoxOpenLatchButton(
    isOpen: Boolean,
    accentGlow: Color,
    isOnline: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(
        if (isOpen) R.string.server_room_box_close else R.string.server_room_box_open
    )
    val chipBg by animateColorAsState(
        targetValue = if (isOpen) Color(0xFF0E2A1E) else Color(0xFF0E5E2D),
        animationSpec = tween(260),
        label = "latch_bg"
    )
    val borderCol by animateColorAsState(
        targetValue = if (isOnline) accentGlow.copy(alpha = 0.72f) else Color(0xFFEF4444).copy(alpha = 0.68f),
        animationSpec = tween(260),
        label = "latch_border"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 34.dp, color = accentGlow),
                onClick = onClick
            )
            .testTag("server_room_box_open_button"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 2.dp, bottomEnd = 2.dp),
            color = chipBg,
            border = BorderStroke(1.2.dp, borderCol),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (isOnline) Color(0xFF4ADE80) else Color(0xFFF87171)
                        )
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFF1FDF5),
                    letterSpacing = 0.6.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun EmergencyBeaconLight(
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "emergency_beacon")
    val strobePulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 480, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "strobe_pulse"
    )
    val sweepAngle by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "strobe_sweep"
    )
    val ripplePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alert_ripple"
    )
    val beaconDesc = stringResource(
        if (isOnline) R.string.server_room_power_on else R.string.server_room_power_off
    )

    Box(
        modifier = modifier
            .size(width = 72.dp, height = 56.dp)
            .semantics { contentDescription = beaconDesc }
            .testTag("server_room_emergency_beacon"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f

            // Heavy steel pedestal base bolted flush onto the top rim of the green switch box
            val baseH = 13.dp.toPx()
            val baseW = 48.dp.toPx()
            val baseTop = h - baseH
            val domeW = 36.dp.toPx()
            val domeH = 34.dp.toPx()
            val domeCenterY = baseTop - domeH * 0.44f
            val bulbCenter = Offset(cx, domeCenterY + 2.dp.toPx())

            // Active emergency red strobe beams & room-wide alert halo when server is OFF
            if (!isOnline) {
                val intensity = 0.45f + 0.55f * strobePulse
                val beamLen = 148.dp.toPx()
                val beamHalfSpread = 22.dp.toPx()
                val swing = sweepAngle * 18.dp.toPx()

                // Left & right sweeping strobe light cones rising across the dark ceiling
                val leftBeam = Path().apply {
                    moveTo(bulbCenter.x, bulbCenter.y)
                    lineTo(bulbCenter.x - beamLen + swing, bulbCenter.y - beamLen * 0.52f - beamHalfSpread)
                    lineTo(bulbCenter.x - beamLen + swing, bulbCenter.y - beamLen * 0.14f + beamHalfSpread)
                    close()
                }
                val rightBeam = Path().apply {
                    moveTo(bulbCenter.x, bulbCenter.y)
                    lineTo(bulbCenter.x + beamLen + swing, bulbCenter.y - beamLen * 0.52f - beamHalfSpread)
                    lineTo(bulbCenter.x + beamLen + swing, bulbCenter.y - beamLen * 0.14f + beamHalfSpread)
                    close()
                }
                drawPath(
                    path = leftBeam,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFF2D2D).copy(alpha = 0.42f * intensity),
                            Color(0xFFEF4444).copy(alpha = 0.14f * intensity),
                            Color.Transparent
                        ),
                        center = bulbCenter,
                        radius = beamLen
                    )
                )
                drawPath(
                    path = rightBeam,
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFF2D2D).copy(alpha = 0.42f * intensity),
                            Color(0xFFEF4444).copy(alpha = 0.14f * intensity),
                            Color.Transparent
                        ),
                        center = bulbCenter,
                        radius = beamLen
                    )
                )

                // Large pulsing atmospheric red spill illuminating the top of the box
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFF3B30).copy(alpha = 0.68f * intensity),
                            Color(0xFFEF4444).copy(alpha = 0.28f * intensity),
                            Color(0xFF991B1B).copy(alpha = 0.08f * intensity),
                            Color.Transparent
                        ),
                        center = bulbCenter,
                        radius = 78.dp.toPx()
                    ),
                    radius = 78.dp.toPx(),
                    center = bulbCenter
                )

                // Expanding concentric warning ripple ring
                val ringRadius = 18.dp.toPx() + 42.dp.toPx() * ripplePhase
                drawCircle(
                    color = Color(0xFFFF453A).copy(alpha = (1f - ripplePhase) * 0.65f),
                    radius = ringRadius,
                    center = bulbCenter,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Glass warning dome path (rounded industrial strobe cap)
            val domeLeft = cx - domeW / 2f
            val domeTop = baseTop - domeH + 2.dp.toPx()
            val domePath = Path().apply {
                moveTo(domeLeft, baseTop + 1.dp.toPx())
                lineTo(domeLeft, domeTop + domeW * 0.50f)
                cubicTo(
                    domeLeft, domeTop - 2.dp.toPx(),
                    domeLeft + domeW, domeTop - 2.dp.toPx(),
                    domeLeft + domeW, domeTop + domeW * 0.50f
                )
                lineTo(domeLeft + domeW, baseTop + 1.dp.toPx())
                close()
            }

            // Dome tinted glass fill
            drawPath(
                path = domePath,
                brush = if (!isOnline) {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFFF8A80).copy(alpha = 0.78f + 0.20f * strobePulse),
                            Color(0xFFEF4444).copy(alpha = 0.85f + 0.15f * strobePulse),
                            Color(0xFF991B1B)
                        ),
                        startY = domeTop,
                        endY = baseTop
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF7F1D1D).copy(alpha = 0.52f),
                            Color(0xFF450A0A).copy(alpha = 0.68f),
                            Color(0xFF270707).copy(alpha = 0.84f)
                        ),
                        startY = domeTop,
                        endY = baseTop
                    )
                }
            )

            // Fresnel horizontal glass lens ridges inside dome
            for (r in 1..3) {
                val ry = domeTop + domeH * (0.28f + r * 0.19f)
                drawLine(
                    color = if (!isOnline) {
                        Color.White.copy(alpha = 0.28f + 0.22f * strobePulse)
                    } else {
                        Color(0xFFFCA5A5).copy(alpha = 0.14f)
                    },
                    start = Offset(domeLeft + 3.dp.toPx(), ry),
                    end = Offset(domeLeft + domeW - 3.dp.toPx(), ry),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Inner bulb / reflector core
            if (!isOnline) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f * (0.5f + 0.5f * strobePulse)),
                            Color(0xFFFFD166).copy(alpha = 0.78f * (0.4f + 0.6f * strobePulse)),
                            Color(0xFFFF2D2D).copy(alpha = 0.45f),
                            Color.Transparent
                        ),
                        center = bulbCenter,
                        radius = 16.dp.toPx()
                    ),
                    radius = 16.dp.toPx(),
                    center = bulbCenter
                )
            } else {
                drawCircle(
                    color = Color(0xFF991B1B).copy(alpha = 0.55f),
                    radius = 6.dp.toPx(),
                    center = bulbCenter
                )
                drawCircle(
                    color = Color(0xFFFCA5A5).copy(alpha = 0.22f),
                    radius = 2.5.dp.toPx(),
                    center = bulbCenter
                )
            }

            // Curved specular glass reflection along left edge of dome
            val shinePath = Path().apply {
                moveTo(domeLeft + 5.5.dp.toPx(), baseTop - 5.dp.toPx())
                quadraticTo(
                    domeLeft + 4.dp.toPx(), domeTop + 10.dp.toPx(),
                    cx - 4.dp.toPx(), domeTop + 4.dp.toPx()
                )
            }
            drawPath(
                path = shinePath,
                color = Color.White.copy(alpha = if (!isOnline) 0.75f else 0.34f),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Crisp dome outline
            drawPath(
                path = domePath,
                color = if (!isOnline) Color(0xFFFFB4AB).copy(alpha = 0.85f) else Color(0xFF64748B).copy(alpha = 0.55f),
                style = Stroke(width = 1.3.dp.toPx(), join = StrokeJoin.Round)
            )

            // Heavy metallic mounting flange collar bolted flush onto the box top rim
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFF0F172A), Color(0xFF475569), Color(0xFF1E293B), Color(0xFF0F172A)),
                    startX = cx - baseW / 2f,
                    endX = cx + baseW / 2f
                ),
                topLeft = Offset(cx - baseW / 2f, baseTop),
                size = Size(baseW, baseH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            // Chrome top bezel ring where glass dome seats
            drawRoundRect(
                color = Color(0xFF94A3B8).copy(alpha = 0.65f),
                topLeft = Offset(cx - baseW / 2f + 3.dp.toPx(), baseTop),
                size = Size(baseW - 6.dp.toPx(), 2.8.dp.toPx()),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
            // Status micro-LED + mounting bolts on pedestal base
            drawCircle(
                color = Color(0xFF94A3B8),
                radius = 1.8.dp.toPx(),
                center = Offset(cx - baseW / 2f + 7.dp.toPx(), baseTop + baseH * 0.62f)
            )
            drawCircle(
                color = Color(0xFF94A3B8),
                radius = 1.8.dp.toPx(),
                center = Offset(cx + baseW / 2f - 7.dp.toPx(), baseTop + baseH * 0.62f)
            )
            drawCircle(
                color = if (!isOnline) {
                    Color(0xFFFF453A).copy(alpha = 0.65f + 0.35f * strobePulse)
                } else {
                    Color(0xFF4ADE80).copy(alpha = 0.85f)
                },
                radius = 2.6.dp.toPx(),
                center = Offset(cx, baseTop + baseH * 0.62f)
            )
            // Base rim highlight
            drawRoundRect(
                color = if (!isOnline) Color(0xFFEF4444).copy(alpha = 0.55f) else Color(0xFF475569).copy(alpha = 0.65f),
                topLeft = Offset(cx - baseW / 2f, baseTop),
                size = Size(baseW, baseH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

@Composable
internal fun IndustrialConduitWires(
    isOnline: Boolean,
    powerFraction: Float,
    accentGlow: Color,
    isTop: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = if (isTop) "wire_top" else "wire_bottom")
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wire_pulse"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f

        val spacing = (w * 0.22f).coerceIn(16.dp.toPx(), 26.dp.toPx())
        val cableXs = listOf(cx - spacing, cx, cx + spacing)
        val baseColors = listOf(Color(0xFF1F2937), Color(0xFF991B1B), Color(0xFF1E293B))
        val rimColors = listOf(Color(0xFF475569), Color(0xFFDC2626), Color(0xFF334155))

        cableXs.forEachIndexed { idx, x ->
            val maxDrift = if (w < 120.dp.toPx()) 9.dp.toPx() else 18.dp.toPx()
            val drift = when (idx) {
                0 -> if (isTop) -maxDrift * 0.72f else -maxDrift
                1 -> if (isTop) maxDrift * 0.25f else -maxDrift * 0.20f
                else -> if (isTop) maxDrift * 0.88f else maxDrift
            }
            val startX = if (isTop) x + drift else x
            val startY = 0f
            val endX = if (isTop) x else x + drift
            val endY = h

            val path = Path().apply {
                moveTo(startX, startY)
                cubicTo(
                    startX, h * 0.42f,
                    endX, h * 0.58f,
                    endX, endY
                )
            }
            // Shadow stroke
            drawPath(
                path = path,
                color = Color.Black.copy(alpha = 0.55f),
                style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            )
            // Outer insulated sheath
            drawPath(
                path = path,
                color = baseColors[idx],
                style = Stroke(width = 6.5.dp.toPx(), cap = StrokeCap.Round)
            )
            // Specular highlight along rubber jacket
            drawPath(
                path = path,
                color = rimColors[idx].copy(alpha = 0.65f),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            )

            // Rubber grommet bushing bolted flush at box entry edge (zero gap!)
            val grommetX = x
            val grommetY = if (isTop) h - 2.dp.toPx() else 2.dp.toPx()
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(grommetX - 6.dp.toPx(), grommetY - 3.dp.toPx()),
                size = Size(12.dp.toPx(), 6.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF475569).copy(alpha = 0.6f),
                topLeft = Offset(grommetX - 6.dp.toPx(), grommetY - 3.dp.toPx()),
                size = Size(12.dp.toPx(), 6.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                style = Stroke(width = 0.8.dp.toPx())
            )

            // Traveling electrical energy pulse dot when online
            if (isOnline && powerFraction > 0.1f) {
                val t = if (isTop) (pulse + idx * 0.33f) % 1f else 1f - ((pulse + idx * 0.33f) % 1f)
                val inv = 1f - t
                val p1x = startX
                val p1y = h * 0.42f
                val p2x = endX
                val p2y = h * 0.58f
                val px = inv * inv * inv * startX + 3 * inv * inv * t * p1x + 3 * inv * t * t * p2x + t * t * t * endX
                val py = inv * inv * inv * startY + 3 * inv * inv * t * p1y + 3 * inv * t * t * p2y + t * t * t * endY
                drawCircle(
                    color = accentGlow.copy(alpha = 0.45f * powerFraction),
                    radius = 5.5.dp.toPx(),
                    center = Offset(px, py)
                )
                drawCircle(
                    color = Color(0xFFA7F3D0).copy(alpha = 0.92f * powerFraction),
                    radius = 2.2.dp.toPx(),
                    center = Offset(px, py)
                )
            }
        }
    }
}

@Composable
internal fun GreenSwitchBoxDoor(
    isOnline: Boolean,
    accentGlow: Color,
    onToggleDoor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "door_sheen")
    val sheen by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "enamel_sheen"
    )
    val ledPulse by infinite.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isOnline) 1500 else 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "door_led"
    )
    val openDesc = stringResource(R.string.server_room_box_open)
    val doorShape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .shadow(
                elevation = 18.dp,
                shape = doorShape,
                ambientColor = Color.Black,
                spotColor = if (isOnline) Color(0xFF10B981) else Color(0xFFEF4444)
            )
            .clip(doorShape)
            .semantics { contentDescription = openDesc }
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color.White.copy(alpha = 0.35f)),
                onClick = onToggleDoor
            )
            .testTag("server_room_green_door")
    ) {
        // Full enameled green stamped steel door surface
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // 1. Outer molded green steel shell
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF28CC62),
                        Color(0xFF17A34A),
                        Color(0xFF0E7A35),
                        Color(0xFF085223)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                ),
                size = size,
                cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx())
            )

            // 2. Inner recessed perimeter groove
            val pad = 11.dp.toPx()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF1FB855), Color(0xFF138E3E), Color(0xFF0C682C))
                ),
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2f, h - pad * 2f),
                cornerRadius = CornerRadius(15.dp.toPx(), 15.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF073E1B).copy(alpha = 0.55f),
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2f, h - pad * 2f),
                cornerRadius = CornerRadius(15.dp.toPx(), 15.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF6EF09A).copy(alpha = 0.34f),
                topLeft = Offset(pad + 1.5.dp.toPx(), pad + 1.5.dp.toPx()),
                size = Size(w - pad * 2f - 3.dp.toPx(), h - pad * 2f - 3.dp.toPx()),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )

            // 3. Raised vertical center ridge (signature shape from user's photo!)
            val ridgeLeft = w * 0.27f
            val ridgeWidth = w * 0.46f
            val ridgeTop = pad + 4.dp.toPx()
            val ridgeH = h - (pad + 4.dp.toPx()) * 2f
            drawRoundRect(
                color = Color(0xFF053315).copy(alpha = 0.42f),
                topLeft = Offset(ridgeLeft + 3.dp.toPx(), ridgeTop + 2.dp.toPx()),
                size = Size(ridgeWidth, ridgeH),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF2ED468),
                        Color(0xFF1BB350),
                        Color(0xFF169943),
                        Color(0xFF0E7432)
                    ),
                    startX = ridgeLeft,
                    endX = ridgeLeft + ridgeWidth
                ),
                topLeft = Offset(ridgeLeft, ridgeTop),
                size = Size(ridgeWidth, ridgeH),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF7AF5A4).copy(alpha = 0.32f),
                topLeft = Offset(ridgeLeft + 1.dp.toPx(), ridgeTop + 1.dp.toPx()),
                size = Size(ridgeWidth - 2.dp.toPx(), ridgeH - 2.dp.toPx()),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                style = Stroke(width = 1.1.dp.toPx())
            )

            // 4. Upper arched dove emblem (matching the stamped crest in photo 2!)
            val archW = ridgeWidth * 0.62f
            val archH = archW * 1.10f
            val archCx = ridgeLeft + ridgeWidth / 2f
            val archTop = ridgeTop + 26.dp.toPx()
            val archPath = Path().apply {
                moveTo(archCx - archW / 2f, archTop + archH)
                lineTo(archCx - archW / 2f, archTop + archW / 2f)
                cubicTo(
                    archCx - archW / 2f, archTop - archH * 0.04f,
                    archCx + archW / 2f, archTop - archH * 0.04f,
                    archCx + archW / 2f, archTop + archW / 2f
                )
                lineTo(archCx + archW / 2f, archTop + archH)
                close()
            }
            drawPath(
                path = archPath,
                color = Color(0xFF0A4E22).copy(alpha = 0.34f)
            )
            drawPath(
                path = archPath,
                color = Color(0xFF063717).copy(alpha = 0.55f),
                style = Stroke(width = 2.2.dp.toPx(), join = StrokeJoin.Round)
            )
            drawPath(
                path = archPath,
                color = Color(0xFF74F29F).copy(alpha = 0.38f),
                style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round)
            )
            drawEmbossedDove(
                cx = archCx,
                cy = archTop + archH * 0.55f,
                scale = archW * 0.36f
            )

            // 5. Recessed center nameplate plate with live glowing status jewel
            val plateW = ridgeWidth * 0.72f
            val plateH = 54.dp.toPx()
            val plateLeft = archCx - plateW / 2f
            val plateTop = h * 0.56f
            drawRoundRect(
                color = Color(0xFF08421C).copy(alpha = 0.52f),
                topLeft = Offset(plateLeft, plateTop),
                size = Size(plateW, plateH),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF0F7433), Color(0xFF199E47), Color(0xFF117E37))
                ),
                topLeft = Offset(plateLeft + 2.dp.toPx(), plateTop + 2.dp.toPx()),
                size = Size(plateW - 4.dp.toPx(), plateH - 4.dp.toPx()),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF6CF09A).copy(alpha = 0.32f),
                topLeft = Offset(plateLeft + 2.dp.toPx(), plateTop + 2.dp.toPx()),
                size = Size(plateW - 4.dp.toPx(), plateH - 4.dp.toPx()),
                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )

            // Live jewel indicator LED centered in recessed plate
            val ledCenter = Offset(archCx, plateTop + plateH / 2f)
            val ledCore = if (isOnline) Color(0xFF4ADE80) else Color(0xFFEF4444)
            val ledHalo = if (isOnline) Color(0xFF22C55E) else Color(0xFFDC2626)
            drawCircle(
                color = Color(0xFF062511),
                radius = 12.dp.toPx(),
                center = ledCenter
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ledHalo.copy(alpha = 0.72f * ledPulse),
                        Color.Transparent
                    ),
                    center = ledCenter,
                    radius = 24.dp.toPx()
                ),
                radius = 24.dp.toPx(),
                center = ledCenter
            )
            drawCircle(
                color = ledCore.copy(alpha = 0.85f + 0.15f * ledPulse),
                radius = 7.dp.toPx(),
                center = ledCenter
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.78f),
                radius = 2.4.dp.toPx(),
                center = Offset(ledCenter.x - 2.dp.toPx(), ledCenter.y - 2.dp.toPx())
            )

            // 6. Vertical ON ↑ OFF embossed directional arrow bar on right panel
            val rightColCx = w * 0.855f
            val arrowTop = h * 0.44f
            val arrowBottom = h * 0.62f
            drawLine(
                color = Color(0xFF063A19).copy(alpha = 0.55f),
                start = Offset(rightColCx + 1.dp.toPx(), arrowTop),
                end = Offset(rightColCx + 1.dp.toPx(), arrowBottom),
                strokeWidth = 5.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = if (isOnline) Color(0xFF86EFAC).copy(alpha = 0.82f) else Color(0xFF4ADE80).copy(alpha = 0.35f),
                start = Offset(rightColCx, arrowTop),
                end = Offset(rightColCx, arrowBottom),
                strokeWidth = 3.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Tiny upward chevron head inside groove
            val headPath = Path().apply {
                moveTo(rightColCx - 5.dp.toPx(), arrowTop + 7.dp.toPx())
                lineTo(rightColCx, arrowTop)
                lineTo(rightColCx + 5.dp.toPx(), arrowTop + 7.dp.toPx())
            }
            drawPath(
                path = headPath,
                color = if (isOnline) Color(0xFFBBF7D0) else Color(0xFF4ADE80).copy(alpha = 0.4f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 7. Three steel barrel hinges mounted on the LEFT edge
            val hingeYs = listOf(h * 0.19f, h * 0.50f, h * 0.81f)
            hingeYs.forEach { hy ->
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0xFF94A3B8), Color(0xFF334155), Color(0xFF64748B))
                    ),
                    topLeft = Offset(0f, hy - 18.dp.toPx()),
                    size = Size(8.5.dp.toPx(), 36.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawLine(
                    color = Color(0xFFE2E8F0).copy(alpha = 0.55f),
                    start = Offset(2.5.dp.toPx(), hy - 15.dp.toPx()),
                    end = Offset(2.5.dp.toPx(), hy + 15.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 8. Corner stamped steel rivets
            val rivetPts = listOf(
                Offset(22.dp.toPx(), 22.dp.toPx()),
                Offset(w - 22.dp.toPx(), 22.dp.toPx()),
                Offset(22.dp.toPx(), h - 22.dp.toPx()),
                Offset(w - 22.dp.toPx(), h - 22.dp.toPx())
            )
            rivetPts.forEach { pt ->
                drawCircle(Color(0xFF063B19).copy(alpha = 0.65f), 4.dp.toPx(), Offset(pt.x + 1f, pt.y + 1f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF7CF5A7), Color(0xFF13863C)),
                        center = Offset(pt.x - 1.dp.toPx(), pt.y - 1.dp.toPx()),
                        radius = 4.dp.toPx()
                    ),
                    radius = 3.2.dp.toPx(),
                    center = pt
                )
            }

            // 9. Diagonal glossy enamel light sweep
            val sx = w * sheen
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    start = Offset(sx - 44.dp.toPx(), 0f),
                    end = Offset(sx + 44.dp.toPx(), h)
                )
            )

            // 10. Molded outer bevel border
            drawRoundRect(
                color = Color(0xFF7AF5A4).copy(alpha = 0.42f),
                topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()),
                cornerRadius = CornerRadius(21.dp.toPx(), 21.dp.toPx()),
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        // Crisp embossed industrial markings mirroring photo 2
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 22.dp)
        ) {
            // Left stamped specifications column: 15A / D.P. / 250V
            Column(
                modifier = Modifier
                    .weight(0.27f)
                    .fillMaxHeight()
                    .padding(top = 80.dp, bottom = 54.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                EmbossedMetalText("15A")
                EmbossedMetalText("D.P.")
                EmbossedMetalText("250V")
            }

            // Center ridge space (keeps dove + recessed LED unobstructed)
            Box(
                modifier = Modifier
                    .weight(0.46f)
                    .fillMaxHeight()
            )

            // Right stamped switch position labels: ON / OFF
            Column(
                modifier = Modifier
                    .weight(0.27f)
                    .fillMaxHeight()
                    .padding(top = 80.dp, bottom = 54.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                EmbossedMetalText(
                    text = "ON",
                    color = if (isOnline) Color(0xFFDCFCE7) else Color(0xFF86EFAC).copy(alpha = 0.48f)
                )
                EmbossedMetalText(
                    text = "OFF",
                    color = if (!isOnline) Color(0xFFFEE2E2) else Color(0xFF86EFAC).copy(alpha = 0.42f)
                )
            }
        }
    }
}

@Composable
private fun EmbossedMetalText(
    text: String,
    color: Color = Color(0xFFBCFACF).copy(alpha = 0.85f)
) {
    Box {
        Text(
            text = text,
            color = Color(0xFF042F13).copy(alpha = 0.72f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.offset(x = 1.dp, y = 1.2.dp)
        )
        Text(
            text = text,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.6.sp,
            textAlign = TextAlign.Center
        )
    }
}

private fun DrawScope.drawEmbossedDove(
    cx: Float,
    cy: Float,
    scale: Float
) {
    val bird = Path().apply {
        // Tail to body
        moveTo(cx - scale * 0.92f, cy + scale * 0.36f)
        quadraticTo(cx - scale * 0.38f, cy + scale * 0.32f, cx + scale * 0.16f, cy + scale * 0.18f)
        // Breast & head
        quadraticTo(cx + scale * 0.56f, cy - scale * 0.04f, cx + scale * 0.44f, cy - scale * 0.36f)
        // Beak
        lineTo(cx + scale * 0.80f, cy - scale * 0.44f)
        lineTo(cx + scale * 0.40f, cy - scale * 0.22f)
        // Neck back to upper wing
        quadraticTo(cx + scale * 0.20f, cy - scale * 0.14f, cx + scale * 0.12f, cy - scale * 0.46f)
        // Soaring wing tip
        quadraticTo(cx - scale * 0.14f, cy - scale * 0.88f, cx - scale * 0.52f, cy - scale * 0.62f)
        quadraticTo(cx - scale * 0.30f, cy - scale * 0.26f, cx - scale * 0.34f, cy + scale * 0.02f)
        // Lower folded wing to tail
        quadraticTo(cx - scale * 0.66f, cy + scale * 0.02f, cx - scale * 0.92f, cy + scale * 0.36f)
        close()
    }
    // Olive branch tip above beak (subtle stamp detail)
    val twig = Path().apply {
        moveTo(cx + scale * 0.72f, cy - scale * 0.40f)
        lineTo(cx + scale * 0.96f, cy - scale * 0.78f)
    }

    // Shadow bevel
    drawPath(
        path = bird,
        color = Color(0xFF042D12).copy(alpha = 0.65f),
        style = Stroke(width = 3.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Metallic raised fill & edge
    drawPath(
        path = bird,
        color = Color(0xFF28C65F).copy(alpha = 0.75f)
    )
    drawPath(
        path = bird,
        color = Color(0xFF9DF7BA).copy(alpha = 0.55f),
        style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = twig,
        color = Color(0xFF9DF7BA).copy(alpha = 0.55f),
        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
    )
}

@Composable
internal fun SideRedLeverSwitch(
    isOnline: Boolean,
    isBusy: Boolean,
    accentGlow: Color,
    onTogglePower: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 0f = UP (ON), 1f = DOWN (OFF)
    val leverPos by animateFloatAsState(
        targetValue = if (isOnline) 0f else 1f,
        animationSpec = spring(
            dampingRatio = 0.56f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "side_red_lever_pos"
    )
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val stateLabel = stringResource(
        if (isOnline) R.string.server_room_power_on else R.string.server_room_power_off
    )

    Box(
        modifier = modifier
            .width(54.dp)
            .semantics { contentDescription = stateLabel }
            .clickable(
                enabled = !isBusy,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 40.dp, color = accentGlow),
                onClick = onTogglePower
            )
            .pointerInput(isOnline, isBusy) {
                if (isBusy) return@pointerInput
                var dragTriggered = false
                detectVerticalDragGestures(
                    onDragStart = {
                        dragAccum = 0f
                        dragTriggered = false
                    },
                    onDragEnd = {
                        dragAccum = 0f
                        dragTriggered = false
                    },
                    onDragCancel = {
                        dragAccum = 0f
                        dragTriggered = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        if (dragTriggered) return@detectVerticalDragGestures
                        dragAccum += dragAmount
                        if (isOnline && dragAccum > 58f) {
                            dragAccum = 0f
                            dragTriggered = true
                            onTogglePower()
                        } else if (!isOnline && dragAccum < -58f) {
                            dragAccum = 0f
                            dragTriggered = true
                            onTogglePower()
                        }
                    }
                )
            }
            .testTag("server_room_master_switch"),
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pivotX = 11.dp.toPx()
            val pivotY = h * 0.56f

            // Heavy steel mounting bracket bolted to right side of green box
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF475569), Color(0xFF1E293B), Color(0xFF334155))
                ),
                topLeft = Offset(0f, pivotY - 22.dp.toPx()),
                size = Size(16.dp.toPx(), 44.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            // Pivot nut/bolt
            drawCircle(Color(0xFF0F172A), 7.5.dp.toPx(), Offset(pivotX, pivotY))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFE2E8F0), Color(0xFF64748B)),
                    center = Offset(pivotX - 2.dp.toPx(), pivotY - 2.dp.toPx()),
                    radius = 6.dp.toPx()
                ),
                radius = 5.5.dp.toPx(),
                center = Offset(pivotX, pivotY)
            )

            // Smooth handle vertical travel: UP (ON) <-> DOWN (OFF) with zero snap
            val gripH = 66.dp.toPx()
            val gripW = 19.dp.toPx()
            val topGripCenterY = pivotY - 76.dp.toPx()
            val bottomGripCenterY = pivotY + 76.dp.toPx()
            val gripCenterY = topGripCenterY + (bottomGripCenterY - topGripCenterY) * leverPos
            val gripTop = gripCenterY - gripH / 2f
            val handleX = 24.dp.toPx()
            val gripLeft = handleX - gripW / 2f + 1.5.dp.toPx()

            // Glowing status aura around red grip
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isOnline) Color(0xFF22C55E) else Color(0xFFEF4444)).copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(handleX, gripCenterY),
                    radius = 44.dp.toPx()
                ),
                radius = 44.dp.toPx(),
                center = Offset(handleX, gripCenterY)
            )

            // Chrome steel lever crank arm connecting pivot to red grip
            val armEndY = pivotY + (gripCenterY - pivotY) * 0.62f
            drawLine(
                color = Color.Black.copy(alpha = 0.45f),
                start = Offset(pivotX + 2.dp.toPx(), pivotY + 2.dp.toPx()),
                end = Offset(handleX + 2.dp.toPx(), armEndY + 2.dp.toPx()),
                strokeWidth = 9.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color(0xFFCBD5E1), Color(0xFF64748B), Color(0xFFE2E8F0)),
                    startX = pivotX - 4.dp.toPx(),
                    endX = handleX + 4.dp.toPx()
                ),
                start = Offset(pivotX, pivotY),
                end = Offset(handleX, armEndY),
                strokeWidth = 7.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Drop shadow
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.52f),
                topLeft = Offset(gripLeft + 2.dp.toPx(), gripTop + 3.dp.toPx()),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
            )
            // Molded glossy red body
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF991B1B),
                        Color(0xFFEF4444),
                        Color(0xFFDC2626),
                        Color(0xFF7F1D1D)
                    ),
                    startX = gripLeft,
                    endX = gripLeft + gripW
                ),
                topLeft = Offset(gripLeft, gripTop),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
            )
            // Vertical specular shine highlight
            drawLine(
                color = Color(0xFFFCA5A5).copy(alpha = 0.72f),
                start = Offset(gripLeft + 5.dp.toPx(), gripTop + 7.dp.toPx()),
                end = Offset(gripLeft + 5.dp.toPx(), gripTop + gripH - 7.dp.toPx()),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Subtle molded grip ribs
            for (r in 1..4) {
                val ry = gripTop + gripH * (r / 5f)
                drawLine(
                    color = Color(0xFF7F1D1D).copy(alpha = 0.48f),
                    start = Offset(gripLeft + 3.dp.toPx(), ry),
                    end = Offset(gripLeft + gripW - 3.dp.toPx(), ry),
                    strokeWidth = 1.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            // Crisp outline
            drawRoundRect(
                color = Color(0xFFFCA5A5).copy(alpha = 0.35f),
                topLeft = Offset(gripLeft, gripTop),
                size = Size(gripW, gripH),
                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
            // Molded end collar caps on both ends of grip
            drawRoundRect(
                color = Color(0xFF450A0A),
                topLeft = Offset(gripLeft - 1.dp.toPx(), gripTop),
                size = Size(gripW + 2.dp.toPx(), 5.5.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            drawRoundRect(
                color = Color(0xFF450A0A),
                topLeft = Offset(gripLeft - 1.dp.toPx(), gripTop + gripH - 5.5.dp.toPx()),
                size = Size(gripW + 2.dp.toPx(), 5.5.dp.toPx()),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
            // Re-draw pivot cap cleanly in front when arm passes over
            drawCircle(Color(0xFF0F172A), 6.dp.toPx(), Offset(pivotX, pivotY))
            drawCircle(
                color = if (isOnline) Color(0xFF4ADE80) else Color(0xFFF87171),
                radius = 2.6.dp.toPx(),
                center = Offset(pivotX, pivotY)
            )
        }

        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(start = 10.dp)
                    .size(22.dp),
                strokeWidth = 2.4.dp,
                color = accentGlow
            )
        }
    }
}
