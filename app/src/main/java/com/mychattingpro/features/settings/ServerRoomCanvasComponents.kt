package com.mychattingpro.features.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal data class ServerRoomPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val panel: Color,
    val panelElevated: Color,
    val panelBorder: Color,
    val innerBezel: Color,
    val nodeTileBg: Color,
    val towerTop: Color,
    val towerBottom: Color,
    val towerSide: Color,
    val towerCap: Color,
    val bladeSlotBg: Color,
    val bladeLouver: Color,
    val fanHousingBg: Color,
    val fanBladeOnline: Color,
    val fanBladeOffline: Color,
    val rivetColor: Color,
    val online: Color,
    val onlineGlow: Color,
    val onlineSecondary: Color,
    val onlineText: Color,
    val offline: Color,
    val offlineGlow: Color,
    val offlineSecondary: Color,
    val offlineText: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val switchBezelOuter: List<Color>,
    val switchOnTrack: List<Color>,
    val switchOffTrack: List<Color>,
    val switchOnLabel: Color,
    val switchOffLabel: Color,
    val switchPuckOuter: List<Color>,
    val switchPuckInner: List<Color>,
    val gridAlpha: Float,
    val glowAlphaOnline: Float,
    val glowAlphaOffline: Float
)

internal fun serverRoomPalette(isDark: Boolean): ServerRoomPalette = if (isDark) {
    ServerRoomPalette(
        isDark = true,
        bgTop = Color(0xFF03060C),
        bgMid = Color(0xFF071120),
        bgBottom = Color(0xFF020408),
        panel = Color(0xFF0B1424),
        panelElevated = Color(0xFF101C31),
        panelBorder = Color(0xFF20324F),
        innerBezel = Color(0xFF070E1A),
        nodeTileBg = Color(0xFF08101E),
        towerTop = Color(0xFF1B2A42),
        towerBottom = Color(0xFF0A111D),
        towerSide = Color(0xFF060C16),
        towerCap = Color(0xFF283C5C),
        bladeSlotBg = Color(0xFF050A12),
        bladeLouver = Color(0xFF1E304B),
        fanHousingBg = Color(0xFF04080F),
        fanBladeOnline = Color(0xFF64748B),
        fanBladeOffline = Color(0xFF273449),
        rivetColor = Color(0xFF334155),
        online = Color(0xFF10B981),
        onlineGlow = Color(0xFF34D399),
        onlineSecondary = Color(0xFF06B6D4),
        onlineText = Color(0xFF6EE7B7),
        offline = Color(0xFFEF4444),
        offlineGlow = Color(0xFFF97316),
        offlineSecondary = Color(0xFFDC2626),
        offlineText = Color(0xFFFCA5A5),
        textPrimary = Color(0xFFF8FAFC),
        textMuted = Color(0xFF94A3B8),
        switchBezelOuter = listOf(Color(0xFF293952), Color(0xFF0F172A), Color(0xFF1E293B)),
        switchOnTrack = listOf(Color(0xFF022C22), Color(0xFF065F46), Color(0xFF047857)),
        switchOffTrack = listOf(Color(0xFF3B0707), Color(0xFF7F1D1D), Color(0xFF450A0A)),
        switchOnLabel = Color(0xFFA7F3D0),
        switchOffLabel = Color(0xFFFECACA),
        switchPuckOuter = listOf(Color(0xFF3B4D6B), Color(0xFF111827)),
        switchPuckInner = listOf(Color(0xFF1E2B40), Color(0xFF090F1A)),
        gridAlpha = 0.11f,
        glowAlphaOnline = 0.24f,
        glowAlphaOffline = 0.24f
    )
} else {
    ServerRoomPalette(
        isDark = false,
        bgTop = Color(0xFFF4F8FC),
        bgMid = Color(0xFFE7EFF8),
        bgBottom = Color(0xFFDCE6F3),
        panel = Color(0xFFFFFFFF),
        panelElevated = Color(0xFFF8FAFC),
        panelBorder = Color(0xFFCBD5E1),
        innerBezel = Color(0xFFF1F5F9),
        nodeTileBg = Color(0xFFF1F5F9),
        towerTop = Color(0xFFFFFFFF),
        towerBottom = Color(0xFFE2E8F0),
        towerSide = Color(0xFFCBD5E1),
        towerCap = Color(0xFFF8FAFC),
        bladeSlotBg = Color(0xFFEFF4FA),
        bladeLouver = Color(0xFFCBD5E1),
        fanHousingBg = Color(0xFFE2E8F0),
        fanBladeOnline = Color(0xFF475569),
        fanBladeOffline = Color(0xFF94A3B8),
        rivetColor = Color(0xFF94A3B8),
        online = Color(0xFF059669),
        onlineGlow = Color(0xFF10B981),
        onlineSecondary = Color(0xFF0284C7),
        onlineText = Color(0xFF047857),
        offline = Color(0xFFDC2626),
        offlineGlow = Color(0xFFEA580C),
        offlineSecondary = Color(0xFFB91C1C),
        offlineText = Color(0xFFB91C1C),
        textPrimary = Color(0xFF0F172A),
        textMuted = Color(0xFF475569),
        switchBezelOuter = listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1), Color(0xFFE2E8F0)),
        switchOnTrack = listOf(Color(0xFF047857), Color(0xFF059669), Color(0xFF0D9488)),
        switchOffTrack = listOf(Color(0xFF991B1B), Color(0xFFDC2626), Color(0xFFEA580C)),
        switchOnLabel = Color(0xFFECFDF5),
        switchOffLabel = Color(0xFFFEF2F2),
        switchPuckOuter = listOf(Color(0xFFFFFFFF), Color(0xFFCBD5E1)),
        switchPuckInner = listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0)),
        gridAlpha = 0.14f,
        glowAlphaOnline = 0.14f,
        glowAlphaOffline = 0.14f
    )
}

@Composable
internal fun ServerRoomBackdropCanvas(
    isOnline: Boolean,
    powerFraction: Float,
    accentColor: Color,
    accentGlow: Color,
    secondaryAccent: Color,
    palette: ServerRoomPalette,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "backdrop_motion")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_drift"
    )
    val beamPulse by infinite.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beam_pulse"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Overhead volumetric ceiling skylight cones
        val beamAlpha = (if (palette.isDark) 0.14f else 0.08f) * beamPulse
        val leftBeam = Path().apply {
            moveTo(w * 0.12f, 0f)
            lineTo(w * 0.34f, 0f)
            lineTo(w * 0.56f, h * 0.62f)
            lineTo(w * 0.02f, h * 0.62f)
            close()
        }
        drawPath(
            path = leftBeam,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentGlow.copy(alpha = beamAlpha),
                    secondaryAccent.copy(alpha = beamAlpha * 0.35f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = h * 0.62f
            )
        )
        val rightBeam = Path().apply {
            moveTo(w * 0.66f, 0f)
            lineTo(w * 0.88f, 0f)
            lineTo(w * 0.98f, h * 0.62f)
            lineTo(w * 0.44f, h * 0.62f)
            close()
        }
        drawPath(
            path = rightBeam,
            brush = Brush.verticalGradient(
                colors = listOf(
                    secondaryAccent.copy(alpha = beamAlpha * 0.9f),
                    accentColor.copy(alpha = beamAlpha * 0.3f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = h * 0.62f
            )
        )

        // Central ambient power pool glow
        val glowCenter = Offset(w * 0.5f, h * 0.54f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = (if (isOnline) palette.glowAlphaOnline else palette.glowAlphaOffline) * beamPulse),
                    secondaryAccent.copy(alpha = if (palette.isDark) 0.06f else 0.03f),
                    Color.Transparent
                ),
                center = glowCenter,
                radius = size.minDimension * 0.95f
            ),
            center = glowCenter,
            radius = size.minDimension * 0.95f
        )

        // Perspective server-floor grid with flowing light strips
        val horizonY = h * 0.68f
        val gridColor = accentColor.copy(alpha = palette.gridAlpha)
        for (i in -5..5) {
            val sx = w * 0.5f + i * w * 0.055f
            val ex = w * 0.5f + i * w * 0.23f
            drawLine(
                color = if (i == 0) accentGlow.copy(alpha = gridColor.alpha * 1.6f) else gridColor,
                start = Offset(sx, horizonY),
                end = Offset(ex, h),
                strokeWidth = if (i == 0) 1.8.dp.toPx() else 1.dp.toPx()
            )
        }
        for (step in 0..5) {
            val t = ((step / 6f) + drift * 0.16f) % 1f
            val eased = t * t
            val y = horizonY + (h - horizonY) * eased
            drawLine(
                color = gridColor.copy(alpha = 0.03f + eased * 0.12f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Subtle floating energy motes drifting upward (or dim settling down when offline)
        val particleCount = 14
        for (i in 0 until particleCount) {
            val seed = (i * 0.37f) % 1f
            val px = w * (0.08f + ((i * 0.173f) % 0.84f)) +
                sin((drift * 2f * PI + i).toDouble()).toFloat() * 8.dp.toPx()
            val travel = (drift + seed) % 1f
            val py = if (isOnline) h * (0.95f - travel * 0.88f) else h * (0.12f + travel * 0.80f)
            val pAlpha = sin(travel * PI).toFloat() * (if (palette.isDark) 0.52f else 0.34f)
            val pRadius = (1.5f + (i % 3) * 0.9f).dp.toPx()
            drawCircle(
                color = (if (i % 2 == 0) accentGlow else secondaryAccent).copy(alpha = pAlpha),
                radius = pRadius,
                center = Offset(px, py)
            )
        }
    }
}

@Composable
internal fun ServerVaultCanvas(
    isOnline: Boolean,
    powerFraction: Float,
    accentColor: Color,
    accentGlow: Color,
    secondaryAccent: Color,
    palette: ServerRoomPalette,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "vault_motion")
    val fanPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fan_phase"
    )
    val packetFlow by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "packet_flow"
    )
    val scanSweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_sweep"
    )
    val blinkWave by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "blink_wave"
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val rgbHuePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rgb_hue_phase"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val scopeHeight = 36.dp.toPx()
        val towerAreaH = h - scopeHeight - 14.dp.toPx()
        val gap = (w * 0.14f).coerceAtLeast(38.dp.toPx())
        val rackW = ((w - gap - 22.dp.toPx()) / 2f).coerceAtLeast(86.dp.toPx())
        val leftX = (w - (rackW * 2f + gap)) / 2f
        val rightX = leftX + rackW + gap
        val rackTop = 14.dp.toPx()
        val rackH = towerAreaH - rackTop
        val busX = w / 2f

        // Overhead power bridge rail
        val bridgeY = rackTop - 6.dp.toPx()
        drawLine(
            color = palette.panelBorder,
            start = Offset(leftX + rackW * 0.25f, bridgeY),
            end = Offset(rightX + rackW * 0.75f, bridgeY),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = accentGlow.copy(alpha = if (isOnline) 0.75f else 0.28f),
            start = Offset(leftX + rackW * 0.25f, bridgeY),
            end = Offset(rightX + rackW * 0.75f, bridgeY),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = accentColor.copy(alpha = 0.55f),
            start = Offset(leftX + rackW * 0.5f, bridgeY),
            end = Offset(leftX + rackW * 0.5f, rackTop + 4.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )
        drawLine(
            color = accentColor.copy(alpha = 0.55f),
            start = Offset(rightX + rackW * 0.5f, bridgeY),
            end = Offset(rightX + rackW * 0.5f, rackTop + 4.dp.toPx()),
            strokeWidth = 2.dp.toPx()
        )

        // Central quantum core spine linking both monoliths
        drawRoundRect(
            color = palette.innerBezel,
            topLeft = Offset(busX - 5.dp.toPx(), rackTop + 8.dp.toPx()),
            size = Size(10.dp.toPx(), rackH - 12.dp.toPx()),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        )
        drawLine(
            color = accentColor.copy(alpha = if (isOnline) 0.52f else 0.22f),
            start = Offset(busX, rackTop + 14.dp.toPx()),
            end = Offset(busX, rackTop + rackH - 8.dp.toPx()),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Horizontal fiber cross-links & animated packets
        for (row in 0..3) {
            val ly = rackTop + rackH * (0.16f + row * 0.22f)
            drawLine(
                color = palette.panelBorder,
                start = Offset(leftX + rackW, ly),
                end = Offset(rightX, ly),
                strokeWidth = 3.dp.toPx()
            )
            drawLine(
                color = accentGlow.copy(alpha = if (isOnline) 0.50f else 0.16f),
                start = Offset(leftX + rackW, ly),
                end = Offset(rightX, ly),
                strokeWidth = 1.2.dp.toPx()
            )
            if (powerFraction > 0.1f) {
                val frac = (packetFlow + row * 0.27f) % 1f
                val px = if (row % 2 == 0) {
                    leftX + rackW + (rightX - (leftX + rackW)) * frac
                } else {
                    rightX - (rightX - (leftX + rackW)) * frac
                }
                drawCircle(
                    color = secondaryAccent.copy(alpha = 0.85f * powerFraction),
                    radius = 2.6.dp.toPx(),
                    center = Offset(px, ly)
                )
            }
        }

        // Comet data packets shooting along the central quantum spine
        if (powerFraction > 0.08f) {
            val spineTop = rackTop + 14.dp.toPx()
            val spineBottom = rackTop + rackH - 8.dp.toPx()
            val spineLen = spineBottom - spineTop
            for (p in 0..3) {
                val frac = (packetFlow + p * 0.25f) % 1f
                val py = if (p % 2 == 0) spineTop + spineLen * frac else spineBottom - spineLen * frac
                val tailDir = if (p % 2 == 0) -1f else 1f
                val c = if (p % 2 == 0) accentGlow else secondaryAccent
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(c.copy(alpha = 0.85f * powerFraction), Color.Transparent),
                        startY = py,
                        endY = py + tailDir * 18.dp.toPx()
                    ),
                    start = Offset(busX, py),
                    end = Offset(busX, py + tailDir * 18.dp.toPx()),
                    strokeWidth = 3.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = c.copy(alpha = 0.95f * powerFraction),
                    radius = 3.6.dp.toPx(),
                    center = Offset(busX, py)
                )
            }
        }

        // Curved fiber-optic conduits from bottom of towers into oscilloscope / power bus
        val scopeTop = towerAreaH + 6.dp.toPx()
        val leftCable = Path().apply {
            moveTo(leftX + rackW * 0.55f, rackTop + rackH)
            cubicTo(
                leftX + rackW * 0.55f, scopeTop + 2.dp.toPx(),
                busX - 24.dp.toPx(), scopeTop - 4.dp.toPx(),
                busX - 6.dp.toPx(), scopeTop
            )
        }
        val rightCable = Path().apply {
            moveTo(rightX + rackW * 0.45f, rackTop + rackH)
            cubicTo(
                rightX + rackW * 0.45f, scopeTop + 2.dp.toPx(),
                busX + 24.dp.toPx(), scopeTop - 4.dp.toPx(),
                busX + 6.dp.toPx(), scopeTop
            )
        }
        drawPath(
            path = leftCable,
            color = accentGlow.copy(alpha = if (isOnline) 0.58f else 0.18f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = rightCable,
            color = secondaryAccent.copy(alpha = if (isOnline) 0.58f else 0.18f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )

        // Left & Right 3D Monolith Server Towers
        drawMonolithTower(
            left = leftX,
            top = rackTop,
            width = rackW,
            height = rackH,
            sideOnLeft = true,
            accentColor = accentColor,
            accentGlow = accentGlow,
            secondaryAccent = secondaryAccent,
            palette = palette,
            isOnline = isOnline,
            powerFraction = powerFraction,
            fanAngle = fanPhase * powerFraction,
            rgbHue = rgbHuePhase,
            blinkWave = blinkWave,
            scanFrac = scanSweep,
            phaseOffset = 0f
        )
        drawMonolithTower(
            left = rightX,
            top = rackTop,
            width = rackW,
            height = rackH,
            sideOnLeft = false,
            accentColor = accentColor,
            accentGlow = accentGlow,
            secondaryAccent = secondaryAccent,
            palette = palette,
            isOnline = isOnline,
            powerFraction = powerFraction,
            fanAngle = -fanPhase * powerFraction * 0.92f,
            rgbHue = (rgbHuePhase + 140f) % 360f,
            blinkWave = blinkWave,
            scanFrac = 1f - scanSweep,
            phaseOffset = 1.9f
        )

        // Bottom live telemetry heartbeat oscilloscope strip
        drawOscilloscopeStrip(
            left = leftX - 4.dp.toPx(),
            top = scopeTop,
            width = (rightX + rackW) - leftX + 8.dp.toPx(),
            height = scopeHeight,
            isOnline = isOnline,
            powerFraction = powerFraction,
            accentColor = accentColor,
            accentGlow = accentGlow,
            secondaryAccent = secondaryAccent,
            palette = palette,
            wavePhase = wavePhase
        )
    }
}

private fun DrawScope.drawMonolithTower(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    sideOnLeft: Boolean,
    accentColor: Color,
    accentGlow: Color,
    secondaryAccent: Color,
    palette: ServerRoomPalette,
    isOnline: Boolean,
    powerFraction: Float,
    fanAngle: Float,
    rgbHue: Float,
    blinkWave: Float,
    scanFrac: Float,
    phaseOffset: Float
) {
    val depth = 7.dp.toPx()
    val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())

    // 3D side extrusion bevel
    val sideLeft = if (sideOnLeft) left - depth * 0.55f else left + depth * 0.55f
    drawRoundRect(
        color = palette.towerSide,
        topLeft = Offset(sideLeft, top + 3.dp.toPx()),
        size = Size(width, height - 2.dp.toPx()),
        cornerRadius = corner
    )

    // Main brushed chassis
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(palette.towerTop, palette.towerBottom)
        ),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = corner
    )

    // Metallic top cap highlight strip
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, accentGlow.copy(alpha = 0.85f), Color.Transparent),
            startX = left + 8.dp.toPx(),
            endX = left + width - 8.dp.toPx()
        ),
        start = Offset(left + 8.dp.toPx(), top + 2.dp.toPx()),
        end = Offset(left + width - 8.dp.toPx(), top + 2.dp.toPx()),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Chassis rim border
    drawRoundRect(
        color = accentColor.copy(alpha = if (isOnline) 0.52f else 0.30f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = corner,
        style = Stroke(width = 1.3.dp.toPx())
    )

    // Vertical holographic scanline sweep inside tower glass
    if (powerFraction > 0.1f) {
        val sy = top + 12.dp.toPx() + (height - 24.dp.toPx()) * scanFrac
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    accentGlow.copy(alpha = (if (palette.isDark) 0.16f else 0.10f) * powerFraction),
                    Color.Transparent
                ),
                startY = sy - 16.dp.toPx(),
                endY = sy + 16.dp.toPx()
            ),
            topLeft = Offset(left + 3.dp.toPx(), (sy - 16.dp.toPx()).coerceAtLeast(top)),
            size = Size(width - 6.dp.toPx(), 32.dp.toPx())
        )
    }

    // 4 hot-swap blade slots
    val slotPad = 9.dp.toPx()
    val slotH = 22.dp.toPx()
    val slotGap = 6.dp.toPx()
    for (i in 0..3) {
        val sy = top + 12.dp.toPx() + i * (slotH + slotGap)
        drawRoundRect(
            color = palette.bladeSlotBg,
            topLeft = Offset(left + slotPad, sy),
            size = Size(width - slotPad * 2f, slotH),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
        )
        drawRoundRect(
            color = palette.panelBorder.copy(alpha = 0.65f),
            topLeft = Offset(left + slotPad, sy),
            size = Size(width - slotPad * 2f, slotH),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx())
        )
        // Drive bay louver bars
        for (l in 0..1) {
            val lx = left + slotPad + 7.dp.toPx()
            val ly = sy + 7.dp.toPx() + l * 7.dp.toPx()
            drawLine(
                color = palette.bladeLouver,
                start = Offset(lx, ly),
                end = Offset(lx + width * 0.36f, ly),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        // Activity LED cluster
        for (d in 0..2) {
            val wave = ((sin(blinkWave + phaseOffset + i * 1.3f + d * 1.7f) + 1f) * 0.5f)
            val ledAlpha = if (isOnline) {
                0.30f + 0.70f * wave
            } else {
                if (d == 0) 0.25f + 0.55f * wave else 0.14f
            }
            val ledColor = if (isOnline && d == 2) secondaryAccent else accentGlow
            val cx = left + width - slotPad - 8.dp.toPx() - d * 8.dp.toPx()
            val cy = sy + slotH / 2f
            drawCircle(
                color = ledColor.copy(alpha = ledAlpha * 0.38f),
                radius = 5.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawCircle(
                color = ledColor.copy(alpha = ledAlpha),
                radius = 2.4.dp.toPx(),
                center = Offset(cx, cy)
            )
        }
    }

    // Bottom ARGB/RGB cooling turbine fan
    val lowerBayTop = top + 122.dp.toPx()
    val lowerBayHeight = (top + height - lowerBayTop).coerceAtLeast(48.dp.toPx())
    val maxFanRFromHeight = (lowerBayHeight * 0.5f - 10.dp.toPx()).coerceAtLeast(18.dp.toPx())
    val fanRadius = (width * 0.27f).coerceAtMost(35.dp.toPx()).coerceAtMost(maxFanRFromHeight)
    val fanCenter = Offset(left + width / 2f, lowerBayTop + lowerBayHeight / 2f)

    val rgbPower = powerFraction.coerceIn(0f, 1f)
    val rgbGlowA = rgbColor(rgbHue, saturation = 0.96f, value = 1f)
    val rgbGlowB = rgbColor(rgbHue + 120f, saturation = 0.96f, value = 1f)
    val rgbGlowC = rgbColor(rgbHue + 240f, saturation = 0.96f, value = 1f)
    val rgbSweepColors = listOf(
        rgbColor(rgbHue, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower),
        rgbColor(rgbHue + 60f, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower),
        rgbColor(rgbHue + 120f, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower),
        rgbColor(rgbHue + 180f, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower),
        rgbColor(rgbHue + 240f, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower),
        rgbColor(rgbHue + 300f, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower),
        rgbColor(rgbHue, 0.96f, 1f, alpha = 0.25f + 0.75f * rgbPower)
    )

    // Soft ambient RGB light spill onto the brushed tower face
    val spillRadius = fanRadius + 18.dp.toPx()
    drawCircle(
        brush = Brush.radialGradient(
            colors = if (isOnline) {
                listOf(
                    rgbGlowA.copy(alpha = (if (palette.isDark) 0.34f else 0.22f) * rgbPower),
                    rgbGlowB.copy(alpha = (if (palette.isDark) 0.16f else 0.10f) * rgbPower),
                    Color.Transparent
                )
            } else {
                listOf(
                    accentGlow.copy(alpha = 0.18f),
                    Color.Transparent
                )
            },
            center = fanCenter,
            radius = spillRadius
        ),
        radius = spillRadius,
        center = fanCenter
    )

    // Dark recessed turbine cavity so RGB lights pop vividly in both Light & Dark mode
    val chamberBg = if (palette.isDark) Color(0xFF040812) else Color(0xFF141D2E)
    drawCircle(
        color = chamberBg,
        radius = fanRadius + 4.5.dp.toPx(),
        center = fanCenter
    )

    // Inner ambient RGB chamber wash behind the blades
    drawCircle(
        brush = Brush.radialGradient(
            colors = if (isOnline) {
                listOf(
                    rgbGlowB.copy(alpha = 0.42f * rgbPower),
                    rgbGlowC.copy(alpha = 0.26f * rgbPower),
                    rgbGlowA.copy(alpha = 0.14f * rgbPower),
                    Color.Transparent
                )
            } else {
                listOf(
                    accentColor.copy(alpha = 0.20f),
                    Color.Transparent
                )
            },
            center = fanCenter,
            radius = fanRadius + 3.dp.toPx()
        ),
        radius = fanRadius + 3.dp.toPx(),
        center = fanCenter
    )

    // Orbiting outer tachometer arcs in cycling RGB colors
    val arcR = fanRadius + 8.dp.toPx()
    val arcTopLeft = Offset(fanCenter.x - arcR, fanCenter.y - arcR)
    val arcSize = Size(arcR * 2f, arcR * 2f)
    val sweepAngle = if (isOnline) 108f else 46f
    drawArc(
        color = (if (isOnline) rgbGlowA else accentGlow).copy(alpha = 0.30f + 0.62f * rgbPower),
        startAngle = fanAngle * 0.42f,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )
    drawArc(
        color = (if (isOnline) rgbGlowC else secondaryAccent).copy(alpha = 0.26f + 0.56f * rgbPower),
        startAngle = fanAngle * 0.42f + 180f,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )

    // Primary full-spectrum ARGB outer diffuser ring
    if (isOnline || rgbPower > 0.05f) {
        drawCircle(
            brush = Brush.sweepGradient(
                colors = rgbSweepColors,
                center = fanCenter
            ),
            radius = fanRadius + 3.5.dp.toPx(),
            center = fanCenter,
            style = Stroke(width = 4.2.dp.toPx())
        )
        // Bright inner specular edge of the RGB diffuser ring
        drawCircle(
            brush = Brush.sweepGradient(
                colors = rgbSweepColors.map { it.copy(alpha = it.alpha * 0.85f) },
                center = fanCenter
            ),
            radius = fanRadius + 0.8.dp.toPx(),
            center = fanCenter,
            style = Stroke(width = 1.6.dp.toPx())
        )
    } else {
        drawCircle(
            color = accentColor.copy(alpha = 0.55f),
            radius = fanRadius + 3.5.dp.toPx(),
            center = fanCenter,
            style = Stroke(width = 3.2.dp.toPx())
        )
    }

    // 7 curved illuminated ARGB turbine blades
    val bladeCount = 7
    rotate(degrees = fanAngle, pivot = fanCenter) {
        for (b in 0 until bladeCount) {
            val baseAngleRad = b * (2.0 * PI / bladeCount)
            val curveAngleRad = baseAngleRad + 0.42
            val innerR = 6.5.dp.toPx()
            val outerR = fanRadius * 0.88f
            val midR = fanRadius * 0.50f

            val sx = fanCenter.x + (innerR * cos(baseAngleRad)).toFloat()
            val sy = fanCenter.y + (innerR * sin(baseAngleRad)).toFloat()
            val cx1 = fanCenter.x + (midR * cos(baseAngleRad - 0.18)).toFloat()
            val cy1 = fanCenter.y + (midR * sin(baseAngleRad - 0.18)).toFloat()
            val ex = fanCenter.x + (outerR * cos(curveAngleRad)).toFloat()
            val ey = fanCenter.y + (outerR * sin(curveAngleRad)).toFloat()
            val cx2 = fanCenter.x + (midR * 1.12f * cos(curveAngleRad + 0.24)).toFloat()
            val cy2 = fanCenter.y + (midR * 1.12f * sin(curveAngleRad + 0.24)).toFloat()
            val sx2 = fanCenter.x + (innerR * cos(baseAngleRad + 0.52)).toFloat()
            val sy2 = fanCenter.y + (innerR * sin(baseAngleRad + 0.52)).toFloat()

            val bladePath = Path().apply {
                moveTo(sx, sy)
                quadraticTo(cx1, cy1, ex, ey)
                quadraticTo(cx2, cy2, sx2, sy2)
                close()
            }

            val bladeHue = (rgbHue + b * (360f / bladeCount)) % 360f
            val bladeInnerCol = if (isOnline) {
                rgbColor(bladeHue, saturation = 0.90f, value = 0.95f, alpha = 0.45f + 0.48f * rgbPower)
            } else {
                palette.fanBladeOffline.copy(alpha = 0.72f)
            }
            val bladeTipCol = if (isOnline) {
                rgbColor((bladeHue + 40f) % 360f, saturation = 0.98f, value = 1f, alpha = 0.55f + 0.45f * rgbPower)
            } else {
                accentColor.copy(alpha = 0.35f)
            }

            drawPath(
                path = bladePath,
                brush = Brush.linearGradient(
                    colors = listOf(bladeInnerCol, bladeTipCol),
                    start = Offset(sx, sy),
                    end = Offset(ex, ey)
                )
            )
            // Crisp neon leading edge along each blade
            drawLine(
                color = if (isOnline) {
                    rgbColor((bladeHue + 20f) % 360f, saturation = 0.65f, value = 1f, alpha = 0.92f * rgbPower)
                } else {
                    palette.fanBladeOffline
                },
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = 1.3.dp.toPx(),
                cap = StrokeCap.Round
            )
            // Tiny glowing tip LED on every blade when running
            if (isOnline && rgbPower > 0.1f) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.78f * rgbPower),
                    radius = 1.6.dp.toPx(),
                    center = Offset(ex, ey)
                )
            }
        }
    }

    // Center turbine hub with RGB halo ring and bright core
    drawCircle(
        color = Color(0xFF0A101D),
        radius = 9.2.dp.toPx(),
        center = fanCenter
    )
    drawCircle(
        color = if (isOnline) rgbGlowA.copy(alpha = 0.95f * rgbPower) else accentColor.copy(alpha = 0.55f),
        radius = 9.2.dp.toPx(),
        center = fanCenter,
        style = Stroke(width = 1.8.dp.toPx())
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = if (isOnline) {
                listOf(
                    Color.White.copy(alpha = 0.95f * rgbPower),
                    rgbGlowB.copy(alpha = 0.90f * rgbPower),
                    rgbGlowC.copy(alpha = 0.25f * rgbPower)
                )
            } else {
                listOf(accentGlow.copy(alpha = 0.55f), accentColor.copy(alpha = 0.25f))
            },
            center = fanCenter,
            radius = 6.2.dp.toPx()
        ),
        radius = 6.2.dp.toPx(),
        center = fanCenter
    )
}

private fun rgbColor(
    hueDeg: Float,
    saturation: Float = 0.92f,
    value: Float = 1f,
    alpha: Float = 1f
): Color {
    val h = ((hueDeg % 360f) + 360f) % 360f
    return Color.hsv(h, saturation, value, alpha)
}

private fun DrawScope.drawOscilloscopeStrip(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    isOnline: Boolean,
    powerFraction: Float,
    accentColor: Color,
    accentGlow: Color,
    secondaryAccent: Color,
    palette: ServerRoomPalette,
    wavePhase: Float
) {
    drawRoundRect(
        color = palette.innerBezel,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
    )
    drawRoundRect(
        color = accentColor.copy(alpha = if (isOnline) 0.36f else 0.26f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )

    val padX = 12.dp.toPx()
    val midY = top + height / 2f
    // Baseline reference rule
    drawLine(
        color = palette.panelBorder.copy(alpha = 0.65f),
        start = Offset(left + padX, midY),
        end = Offset(left + width - padX, midY),
        strokeWidth = 1.dp.toPx()
    )

    val span = width - padX * 2f
    val steps = 42
    val wavePath = Path()
    for (s in 0..steps) {
        val f = s / steps.toFloat()
        val x = left + padX + span * f
        val envelope = sin(f * PI).toFloat()
        val y = if (isOnline) {
            val primary = sin(f * 14f - wavePhase) * 7.5.dp.toPx()
            val harmonic = sin(f * 28f - wavePhase * 1.6f) * 2.5.dp.toPx()
            midY + (primary + harmonic) * envelope * (0.2f + 0.8f * powerFraction)
        } else {
            val subtle = sin(f * 6f - wavePhase * 0.5f) * 1.6.dp.toPx() * envelope
            midY + subtle
        }
        if (s == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
    }

    drawPath(
        path = wavePath,
        brush = Brush.horizontalGradient(
            colors = listOf(accentColor, accentGlow, secondaryAccent, accentGlow, accentColor),
            startX = left + padX,
            endX = left + width - padX
        ),
        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}
