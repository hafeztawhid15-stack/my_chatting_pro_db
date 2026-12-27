package com.mychattingpro.features.calls

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class RingLightStyle(
    @StringRes val labelResId: Int,
    val swatchColors: List<Color>,
    val accentTextColor: Color
) {
    NORMAL(
        labelResId = R.string.call_ring_light_normal,
        swatchColors = listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0)),
        accentTextColor = Color(0xFF0A2421)
    ),
    RAMADAN(
        labelResId = R.string.call_ring_light_ramadan,
        swatchColors = listOf(Color(0xFF047857), Color(0xFFFBBF24), Color(0xFFFEF3C7)),
        accentTextColor = Color(0xFF052E16)
    ),
    BIRTHDAY(
        labelResId = R.string.call_ring_light_birthday,
        swatchColors = listOf(Color(0xFFFF4081), Color(0xFFFFD740), Color(0xFF00E5FF)),
        accentTextColor = Color(0xFF3B0764)
    ),
    NEON_RGB(
        labelResId = R.string.call_ring_light_rgb,
        swatchColors = listOf(Color(0xFF00E5FF), Color(0xFF9C27B0), Color(0xFFFF1744)),
        accentTextColor = Color(0xFFFFFFFF)
    ),
    ROMANTIC_ROSE(
        labelResId = R.string.call_ring_light_rose,
        swatchColors = listOf(Color(0xFFFFF1F2), Color(0xFFF472B6), Color(0xFFEC4899)),
        accentTextColor = Color(0xFF500724)
    ),
    GOLDEN_SUNSET(
        labelResId = R.string.call_ring_light_golden,
        swatchColors = listOf(Color(0xFFFFFBEB), Color(0xFFFBBF24), Color(0xFFFB923C)),
        accentTextColor = Color(0xFF451A03)
    ),
    EID_MUBARAK(
        labelResId = R.string.call_ring_light_eid,
        swatchColors = listOf(Color(0xFF065F46), Color(0xFFFFE082), Color(0xFFF59E0B)),
        accentTextColor = Color(0xFF052E16)
    ),
    WINTER_SNOW(
        labelResId = R.string.call_ring_light_winter,
        swatchColors = listOf(Color(0xFFE0F2FE), Color(0xFF7DD3FC), Color(0xFF0284C7)),
        accentTextColor = Color(0xFF0C4A6E)
    ),
    SAKURA_BLOSSOM(
        labelResId = R.string.call_ring_light_sakura,
        swatchColors = listOf(Color(0xFFFFF1F2), Color(0xFFF9A8D4), Color(0xFFF472B6)),
        accentTextColor = Color(0xFF831843)
    ),
    ROYAL_GOLD(
        labelResId = R.string.call_ring_light_royal_gold,
        swatchColors = listOf(Color(0xFFFFF8E1), Color(0xFFFFD54F), Color(0xFFB45309)),
        accentTextColor = Color(0xFF451A03)
    ),
    OCEAN_WAVE(
        labelResId = R.string.call_ring_light_ocean,
        swatchColors = listOf(Color(0xFF0EA5E9), Color(0xFF22D3EE), Color(0xFF0F766E)),
        accentTextColor = Color(0xFF083344)
    ),
    GALAXY_STARS(
        labelResId = R.string.call_ring_light_galaxy,
        swatchColors = listOf(Color(0xFF312E81), Color(0xFF9333EA), Color(0xFFEC4899)),
        accentTextColor = Color(0xFFFFFFFF)
    ),
    AUTUMN_LEAVES(
        labelResId = R.string.call_ring_light_autumn,
        swatchColors = listOf(Color(0xFFFBBF24), Color(0xFFEA580C), Color(0xFFB91C1C)),
        accentTextColor = Color(0xFF450A0A)
    ),
    FIREWORKS_PARTY(
        labelResId = R.string.call_ring_light_fireworks,
        swatchColors = listOf(Color(0xFF1E1B4B), Color(0xFFFFD740), Color(0xFFFF4081)),
        accentTextColor = Color(0xFFFFFFFF)
    ),
    EMERALD_FOREST(
        labelResId = R.string.call_ring_light_forest,
        swatchColors = listOf(Color(0xFFA7F3D0), Color(0xFF10B981), Color(0xFF065F46)),
        accentTextColor = Color(0xFF022C22)
    ),
    CANDY_PASTEL(
        labelResId = R.string.call_ring_light_candy,
        swatchColors = listOf(Color(0xFFF9A8D4), Color(0xFFC4B5FD), Color(0xFF99F6E4)),
        accentTextColor = Color(0xFF4A044E)
    );

    fun next(): RingLightStyle {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    fun previous(): RingLightStyle {
        val list = entries
        return list[(ordinal - 1 + list.size) % list.size]
    }
}

@Composable
fun RingLightOverlay(
    style: RingLightStyle,
    alpha: Float,
    modifier: Modifier = Modifier
) {
    if (alpha <= 0.01f) return

    val infinite = rememberInfiniteTransition(label = "ring_light_anim")
    val huePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_hue"
    )
    val twinklePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_twinkle"
    )
    val swayPhase by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ring_sway"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("call_ring_light_overlay")
    ) {
        val borderPx = 22.dp.toPx()
        val cornerPx = 34.dp.toPx()
        val innerLeft = borderPx.coerceAtMost(size.width * 0.25f)
        val innerTop = borderPx.coerceAtMost(size.height * 0.25f)
        val innerWidth = (size.width - innerLeft * 2f).coerceAtLeast(1f)
        val innerHeight = (size.height - innerTop * 2f).coerceAtLeast(1f)

        val framePath = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            addRoundRect(
                RoundRect(
                    left = innerLeft,
                    top = innerTop,
                    right = innerLeft + innerWidth,
                    bottom = innerTop + innerHeight,
                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                )
            )
        }

        val frameBrush = buildRingLightBrush(
            style = style,
            alpha = alpha,
            huePhase = huePhase,
            size = size
        )

        // Primary illuminated perimeter frame
        drawPath(path = framePath, brush = frameBrush)

        // Soft layered inner glow around all 4 edges
        val glowSteps = listOf(
            12.dp.toPx() to 0.72f,
            24.dp.toPx() to 0.40f,
            38.dp.toPx() to 0.16f
        )
        glowSteps.forEach { (strokePx, stepAlpha) ->
            val inset = innerLeft + strokePx * 0.35f
            val glowW = (size.width - inset * 2f).coerceAtLeast(1f)
            val glowH = (size.height - inset * 2f).coerceAtLeast(1f)
            val glowBrush = buildRingLightBrush(
                style = style,
                alpha = alpha * stepAlpha,
                huePhase = huePhase,
                size = size
            )
            drawRoundRect(
                brush = glowBrush,
                topLeft = Offset(inset, inset),
                size = Size(glowW, glowH),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                style = Stroke(width = strokePx)
            )
        }

        // Theme-specific decorative perimeter motifs (center stays completely clear)
        when (style) {
            RingLightStyle.NORMAL -> Unit
            RingLightStyle.RAMADAN -> drawRamadanDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.BIRTHDAY -> drawBirthdayDecorations(alpha, twinklePhase, swayPhase, huePhase)
            RingLightStyle.NEON_RGB -> drawNeonCornerFlares(alpha, huePhase, twinklePhase)
            RingLightStyle.ROMANTIC_ROSE -> drawRomanticRoseDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.GOLDEN_SUNSET -> drawGoldenSunsetDecorations(alpha, twinklePhase, huePhase)
            RingLightStyle.EID_MUBARAK -> drawEidMubarakDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.WINTER_SNOW -> drawWinterSnowDecorations(alpha, twinklePhase, swayPhase, huePhase)
            RingLightStyle.SAKURA_BLOSSOM -> drawSakuraDecorations(alpha, twinklePhase, swayPhase, huePhase)
            RingLightStyle.ROYAL_GOLD -> drawRoyalGoldDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.OCEAN_WAVE -> drawOceanWaveDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.GALAXY_STARS -> drawGalaxyStarsDecorations(alpha, twinklePhase, huePhase)
            RingLightStyle.AUTUMN_LEAVES -> drawAutumnLeavesDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.FIREWORKS_PARTY -> drawFireworksDecorations(alpha, twinklePhase, huePhase)
            RingLightStyle.EMERALD_FOREST -> drawEmeraldForestDecorations(alpha, twinklePhase, swayPhase)
            RingLightStyle.CANDY_PASTEL -> drawCandyPastelDecorations(alpha, twinklePhase, swayPhase)
        }
    }
}

private fun buildRingLightBrush(
    style: RingLightStyle,
    alpha: Float,
    huePhase: Float,
    size: Size
): Brush {
    val a = alpha.coerceIn(0f, 1f)
    return when (style) {
        RingLightStyle.NORMAL -> Brush.linearGradient(
            colors = listOf(Color.White.copy(alpha = 0.98f * a), Color.White.copy(alpha = 0.95f * a))
        )
        RingLightStyle.RAMADAN -> Brush.linearGradient(
            colors = listOf(
                Color(0xFF047857).copy(alpha = 0.96f * a),
                Color(0xFFFDE68A).copy(alpha = 0.98f * a),
                Color(0xFFF59E0B).copy(alpha = 0.94f * a),
                Color(0xFF065F46).copy(alpha = 0.96f * a)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        RingLightStyle.BIRTHDAY -> Brush.sweepGradient(
            colors = listOf(
                Color(0xFFFF4081).copy(alpha = 0.96f * a),
                Color(0xFFFFD740).copy(alpha = 0.96f * a),
                Color(0xFF69F0AE).copy(alpha = 0.96f * a),
                Color(0xFF00E5FF).copy(alpha = 0.96f * a),
                Color(0xFF9C27B0).copy(alpha = 0.96f * a),
                Color(0xFFFF4081).copy(alpha = 0.96f * a)
            ),
            center = Offset(size.width / 2f, size.height / 2f)
        )
        RingLightStyle.NEON_RGB -> Brush.sweepGradient(
            colors = listOf(
                hsv(huePhase, 0.95f, 1f, 0.96f * a),
                hsv(huePhase + 60f, 0.95f, 1f, 0.96f * a),
                hsv(huePhase + 120f, 0.95f, 1f, 0.96f * a),
                hsv(huePhase + 180f, 0.95f, 1f, 0.96f * a),
                hsv(huePhase + 240f, 0.95f, 1f, 0.96f * a),
                hsv(huePhase + 300f, 0.95f, 1f, 0.96f * a),
                hsv(huePhase, 0.95f, 1f, 0.96f * a)
            ),
            center = Offset(size.width / 2f, size.height / 2f)
        )
        RingLightStyle.ROMANTIC_ROSE -> Brush.linearGradient(
            colors = listOf(
                Color(0xFFFFE4E6).copy(alpha = 0.98f * a),
                Color(0xFFF472B6).copy(alpha = 0.96f * a),
                Color(0xFFFFF1F2).copy(alpha = 0.98f * a),
                Color(0xFFEC4899).copy(alpha = 0.94f * a)
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        )
        RingLightStyle.GOLDEN_SUNSET -> Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFFBEB).copy(alpha = 0.98f * a),
                Color(0xFFFDE68A).copy(alpha = 0.96f * a),
                Color(0xFFF59E0B).copy(alpha = 0.95f * a),
                Color(0xFFFB923C).copy(alpha = 0.94f * a)
            )
        )
        RingLightStyle.EID_MUBARAK -> Brush.linearGradient(
            colors = listOf(
                Color(0xFF065F46).copy(alpha = 0.96f * a),
                Color(0xFFFFE082).copy(alpha = 0.98f * a),
                Color(0xFF047857).copy(alpha = 0.96f * a),
                Color(0xFFF59E0B).copy(alpha = 0.96f * a)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        RingLightStyle.WINTER_SNOW -> Brush.linearGradient(
            colors = listOf(
                Color(0xFFF0F9FF).copy(alpha = 0.98f * a),
                Color(0xFF7DD3FC).copy(alpha = 0.96f * a),
                Color(0xFF38BDF8).copy(alpha = 0.94f * a),
                Color(0xFFE0F2FE).copy(alpha = 0.98f * a)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        RingLightStyle.SAKURA_BLOSSOM -> Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFF1F2).copy(alpha = 0.98f * a),
                Color(0xFFFBCFE8).copy(alpha = 0.96f * a),
                Color(0xFFF9A8D4).copy(alpha = 0.95f * a),
                Color(0xFFFFE4EC).copy(alpha = 0.98f * a)
            )
        )
        RingLightStyle.ROYAL_GOLD -> Brush.linearGradient(
            colors = listOf(
                Color(0xFFFFF8E1).copy(alpha = 0.98f * a),
                Color(0xFFFFD54F).copy(alpha = 0.97f * a),
                Color(0xFFD97706).copy(alpha = 0.95f * a),
                Color(0xFFFFE082).copy(alpha = 0.98f * a)
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        )
        RingLightStyle.OCEAN_WAVE -> Brush.sweepGradient(
            colors = listOf(
                Color(0xFF0EA5E9).copy(alpha = 0.96f * a),
                Color(0xFF22D3EE).copy(alpha = 0.96f * a),
                Color(0xFF2DD4BF).copy(alpha = 0.96f * a),
                Color(0xFF0284C7).copy(alpha = 0.96f * a),
                Color(0xFF0EA5E9).copy(alpha = 0.96f * a)
            ),
            center = Offset(size.width / 2f, size.height / 2f)
        )
        RingLightStyle.GALAXY_STARS -> Brush.sweepGradient(
            colors = listOf(
                Color(0xFF312E81).copy(alpha = 0.96f * a),
                Color(0xFF7C3AED).copy(alpha = 0.96f * a),
                Color(0xFFEC4899).copy(alpha = 0.96f * a),
                Color(0xFF06B6D4).copy(alpha = 0.96f * a),
                Color(0xFF312E81).copy(alpha = 0.96f * a)
            ),
            center = Offset(size.width / 2f, size.height / 2f)
        )
        RingLightStyle.AUTUMN_LEAVES -> Brush.linearGradient(
            colors = listOf(
                Color(0xFFFDE68A).copy(alpha = 0.98f * a),
                Color(0xFFF59E0B).copy(alpha = 0.96f * a),
                Color(0xFFEA580C).copy(alpha = 0.95f * a),
                Color(0xFFB91C1C).copy(alpha = 0.95f * a)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        RingLightStyle.FIREWORKS_PARTY -> Brush.sweepGradient(
            colors = listOf(
                Color(0xFFFFD740).copy(alpha = 0.96f * a),
                Color(0xFFFF4081).copy(alpha = 0.96f * a),
                Color(0xFF312E81).copy(alpha = 0.96f * a),
                Color(0xFF00E5FF).copy(alpha = 0.96f * a),
                Color(0xFFFFD740).copy(alpha = 0.96f * a)
            ),
            center = Offset(size.width / 2f, size.height / 2f)
        )
        RingLightStyle.EMERALD_FOREST -> Brush.linearGradient(
            colors = listOf(
                Color(0xFFA7F3D0).copy(alpha = 0.98f * a),
                Color(0xFF34D399).copy(alpha = 0.96f * a),
                Color(0xFF059669).copy(alpha = 0.96f * a),
                Color(0xFF065F46).copy(alpha = 0.96f * a)
            ),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
        RingLightStyle.CANDY_PASTEL -> Brush.sweepGradient(
            colors = listOf(
                Color(0xFFF9A8D4).copy(alpha = 0.98f * a),
                Color(0xFFFDE68A).copy(alpha = 0.98f * a),
                Color(0xFF99F6E4).copy(alpha = 0.98f * a),
                Color(0xFFC4B5FD).copy(alpha = 0.98f * a),
                Color(0xFFFDBA74).copy(alpha = 0.98f * a),
                Color(0xFFF9A8D4).copy(alpha = 0.98f * a)
            ),
            center = Offset(size.width / 2f, size.height / 2f)
        )
    }
}

private fun DrawScope.drawRamadanDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val gold = Color(0xFFFFE57F)
    val warmGold = Color(0xFFFBBF24)
    val emerald = Color(0xFF064E3B)

    // Top-center golden crescent moon
    drawCrescentMoon(
        center = Offset(size.width * 0.5f, 22.dp.toPx()),
        radius = 12.dp.toPx(),
        color = gold.copy(alpha = alpha),
        cutoutColor = emerald.copy(alpha = 0.92f * alpha)
    )
    drawSparkleStar(
        center = Offset(size.width * 0.5f + 16.dp.toPx(), 16.dp.toPx()),
        radius = 5.5.dp.toPx() * (0.85f + 0.25f * sin(twinkle)),
        color = Color.White.copy(alpha = (0.7f + 0.3f * sin(twinkle)) * alpha)
    )

    // Hanging glowing Ramadan lanterns (fanoos) swaying gently at top left & right
    listOf(size.width * 0.14f to 1f, size.width * 0.86f to -1f).forEach { (lx, dir) ->
        val pivot = Offset(lx, 0f)
        rotate(degrees = sway * 5.5f * dir, pivot = pivot) {
            drawLine(
                color = gold.copy(alpha = 0.9f * alpha),
                start = pivot,
                end = Offset(lx, 26.dp.toPx()),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round
            )
            val bodyCenter = Offset(lx, 36.dp.toPx())
            // Lantern glow halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(warmGold.copy(alpha = 0.65f * alpha), Color.Transparent),
                    center = bodyCenter,
                    radius = 18.dp.toPx()
                ),
                radius = 18.dp.toPx(),
                center = bodyCenter
            )
            // Lantern hexagonal diamond body
            val lantern = Path().apply {
                moveTo(lx, 25.dp.toPx())
                lineTo(lx + 7.dp.toPx(), 32.dp.toPx())
                lineTo(lx + 5.dp.toPx(), 45.dp.toPx())
                lineTo(lx - 5.dp.toPx(), 45.dp.toPx())
                lineTo(lx - 7.dp.toPx(), 32.dp.toPx())
                close()
            }
            drawPath(lantern, color = emerald.copy(alpha = 0.92f * alpha))
            drawPath(lantern, color = gold.copy(alpha = alpha), style = Stroke(width = 1.6.dp.toPx()))
            // Warm inner flame light
            drawCircle(
                color = Color(0xFFFFF8E1).copy(alpha = (0.75f + 0.25f * sin(twinkle * 1.4f)) * alpha),
                radius = 3.2.dp.toPx(),
                center = bodyCenter
            )
        }
    }

    // Twinkling stars along left & right edges + bottom corners
    val starPoints = listOf(
        Offset(12.dp.toPx(), size.height * 0.28f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.34f),
        Offset(12.dp.toPx(), size.height * 0.56f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.62f),
        Offset(22.dp.toPx(), size.height - 20.dp.toPx()),
        Offset(size.width - 22.dp.toPx(), size.height - 20.dp.toPx()),
        Offset(size.width * 0.32f, 12.dp.toPx()),
        Offset(size.width * 0.68f, 12.dp.toPx())
    )
    starPoints.forEachIndexed { idx, pt ->
        val pulse = (sin(twinkle + idx * 0.9f) + 1f) * 0.5f
        drawSparkleStar(
            center = pt,
            radius = (4.2f + 2.8f * pulse).dp.toPx(),
            color = (if (idx % 2 == 0) gold else Color.White).copy(alpha = (0.45f + 0.55f * pulse) * alpha)
        )
    }
}

private fun DrawScope.drawBirthdayDecorations(
    alpha: Float,
    twinkle: Float,
    sway: Float,
    huePhase: Float
) {
    val palette = listOf(
        Color(0xFFFF4081),
        Color(0xFFFFD740),
        Color(0xFF00E5FF),
        Color(0xFF69F0AE),
        Color(0xFFB388FF)
    )

    // Festive floating corner balloons with delicate strings
    val balloons = listOf(
        Triple(Offset(20.dp.toPx(), 34.dp.toPx() + sway * 3.dp.toPx()), Color(0xFFFF4081), 1f),
        Triple(Offset(size.width - 20.dp.toPx(), 38.dp.toPx() - sway * 3.dp.toPx()), Color(0xFF00E5FF), -1f),
        Triple(Offset(22.dp.toPx(), size.height - 46.dp.toPx() - sway * 2.5.dp.toPx()), Color(0xFFFFD740), 1f),
        Triple(Offset(size.width - 22.dp.toPx(), size.height - 44.dp.toPx() + sway * 2.5.dp.toPx()), Color(0xFFB388FF), -1f)
    )
    balloons.forEach { (center, col, dir) ->
        drawLine(
            color = Color.White.copy(alpha = 0.72f * alpha),
            start = Offset(center.x, center.y + 10.dp.toPx()),
            end = Offset(center.x + dir * 2.dp.toPx(), center.y + 24.dp.toPx()),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawOval(
            color = col.copy(alpha = 0.94f * alpha),
            topLeft = Offset(center.x - 9.dp.toPx(), center.y - 11.dp.toPx()),
            size = Size(18.dp.toPx(), 22.dp.toPx())
        )
        // Specular highlight
        drawCircle(
            color = Color.White.copy(alpha = 0.55f * alpha),
            radius = 2.6.dp.toPx(),
            center = Offset(center.x - 3.dp.toPx(), center.y - 5.dp.toPx())
        )
    }

    // Animated confetti & sparkles around perimeter
    val confettiPositions = listOf(
        Offset(size.width * 0.25f, 12.dp.toPx()),
        Offset(size.width * 0.42f, 14.dp.toPx()),
        Offset(size.width * 0.58f, 11.dp.toPx()),
        Offset(size.width * 0.75f, 13.dp.toPx()),
        Offset(11.dp.toPx(), size.height * 0.24f),
        Offset(size.width - 11.dp.toPx(), size.height * 0.28f),
        Offset(12.dp.toPx(), size.height * 0.48f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.52f),
        Offset(11.dp.toPx(), size.height * 0.72f),
        Offset(size.width - 11.dp.toPx(), size.height * 0.76f),
        Offset(size.width * 0.30f, size.height - 12.dp.toPx()),
        Offset(size.width * 0.50f, size.height - 11.dp.toPx()),
        Offset(size.width * 0.70f, size.height - 12.dp.toPx())
    )
    confettiPositions.forEachIndexed { idx, base ->
        val col = palette[idx % palette.size]
        val bob = sin(twinkle + idx * 0.7f) * 3.dp.toPx()
        val pt = Offset(base.x, base.y + bob)
        if (idx % 3 == 0) {
            drawSparkleStar(
                center = pt,
                radius = 5.5.dp.toPx(),
                color = Color.White.copy(alpha = (0.7f + 0.3f * sin(twinkle + idx)) * alpha)
            )
        } else {
            rotate(degrees = huePhase * (if (idx % 2 == 0) 0.5f else -0.5f) + idx * 35f, pivot = pt) {
                drawRoundRect(
                    color = col.copy(alpha = 0.92f * alpha),
                    topLeft = Offset(pt.x - 4.5.dp.toPx(), pt.y - 2.2.dp.toPx()),
                    size = Size(9.dp.toPx(), 4.4.dp.toPx()),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }
        }
    }
}

private fun DrawScope.drawNeonCornerFlares(alpha: Float, huePhase: Float, twinkle: Float) {
    val corners = listOf(
        Offset(16.dp.toPx(), 16.dp.toPx()) to huePhase,
        Offset(size.width - 16.dp.toPx(), 16.dp.toPx()) to huePhase + 90f,
        Offset(size.width - 16.dp.toPx(), size.height - 16.dp.toPx()) to huePhase + 180f,
        Offset(16.dp.toPx(), size.height - 16.dp.toPx()) to huePhase + 270f
    )
    val pulse = 0.78f + 0.22f * sin(twinkle)
    corners.forEach { (pt, hue) ->
        val col = hsv(hue, 0.95f, 1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.8f * alpha), col.copy(alpha = 0.45f * alpha), Color.Transparent),
                center = pt,
                radius = 28.dp.toPx() * pulse
            ),
            radius = 28.dp.toPx() * pulse,
            center = pt
        )
    }
}

private fun DrawScope.drawRomanticRoseDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val heartPink = Color(0xFFFF4D8D)
    val softBlush = Color(0xFFFFC1E3)

    val hearts = listOf(
        Offset(22.dp.toPx(), 24.dp.toPx()) to 11.dp.toPx(),
        Offset(size.width - 22.dp.toPx(), 24.dp.toPx()) to 11.dp.toPx(),
        Offset(22.dp.toPx(), size.height - 24.dp.toPx()) to 10.dp.toPx(),
        Offset(size.width - 22.dp.toPx(), size.height - 24.dp.toPx()) to 10.dp.toPx(),
        Offset(size.width * 0.5f, 14.dp.toPx()) to 8.5.dp.toPx(),
        Offset(12.dp.toPx(), size.height * 0.42f + sway * 3.dp.toPx()) to 7.dp.toPx(),
        Offset(size.width - 12.dp.toPx(), size.height * 0.54f - sway * 3.dp.toPx()) to 7.dp.toPx()
    )
    hearts.forEachIndexed { idx, (pt, r) ->
        val pulse = 0.88f + 0.16f * sin(twinkle + idx * 0.8f)
        drawHeart(
            center = pt,
            sizePx = r * pulse,
            color = (if (idx % 2 == 0) heartPink else softBlush).copy(alpha = 0.92f * alpha)
        )
    }
}

private fun DrawScope.drawGoldenSunsetDecorations(alpha: Float, twinkle: Float, huePhase: Float) {
    val sunGold = Color(0xFFFFF8E1)
    val amber = Color(0xFFF59E0B)

    // Warm radiant corner sun-glows with slow rotating rays
    listOf(
        Offset(18.dp.toPx(), 18.dp.toPx()),
        Offset(size.width - 18.dp.toPx(), 18.dp.toPx())
    ).forEachIndexed { idx, center ->
        rotate(degrees = huePhase * 0.25f * (if (idx == 0) 1f else -1f), pivot = center) {
            for (r in 0..7) {
                val rad = r * (PI / 4.0)
                val end = Offset(
                    center.x + (24.dp.toPx() * cos(rad)).toFloat(),
                    center.y + (24.dp.toPx() * sin(rad)).toFloat()
                )
                drawLine(
                    color = sunGold.copy(alpha = 0.55f * alpha),
                    start = center,
                    end = end,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.95f * alpha), amber.copy(alpha = 0.5f * alpha), Color.Transparent),
                center = center,
                radius = 22.dp.toPx()
            ),
            radius = 22.dp.toPx(),
            center = center
        )
    }

    // Soft floating golden dust shimmer along edges
    val shimmer = listOf(
        Offset(size.width * 0.35f, 12.dp.toPx()),
        Offset(size.width * 0.65f, 12.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.36f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.44f),
        Offset(12.dp.toPx(), size.height * 0.68f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.72f)
    )
    shimmer.forEachIndexed { idx, pt ->
        val p = (sin(twinkle + idx * 1.1f) + 1f) * 0.5f
        drawSparkleStar(
            center = pt,
            radius = (3.8f + 2.6f * p).dp.toPx(),
            color = sunGold.copy(alpha = (0.45f + 0.5f * p) * alpha)
        )
    }
}

internal fun DrawScope.drawCrescentMoon(
    center: Offset,
    radius: Float,
    color: Color,
    cutoutColor: Color
) {
    drawCircle(color = color, radius = radius, center = center)
    drawCircle(
        color = cutoutColor,
        radius = radius * 0.80f,
        center = Offset(center.x + radius * 0.34f, center.y - radius * 0.14f)
    )
}

internal fun DrawScope.drawSparkleStar(center: Offset, radius: Float, color: Color) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawHeart(center: Offset, sizePx: Float, color: Color) {
    val w = sizePx
    val h = sizePx
    val path = Path().apply {
        moveTo(center.x, center.y + h * 0.65f)
        cubicTo(
            center.x - w * 1.15f, center.y + h * 0.05f,
            center.x - w * 0.85f, center.y - h * 0.85f,
            center.x, center.y - h * 0.22f
        )
        cubicTo(
            center.x + w * 0.85f, center.y - h * 0.85f,
            center.x + w * 1.15f, center.y + h * 0.05f,
            center.x, center.y + h * 0.65f
        )
        close()
    }
    drawPath(path = path, color = color)
}

private fun hsv(hue: Float, sat: Float, value: Float, alpha: Float = 1f): Color {
    val h = ((hue % 360f) + 360f) % 360f
    return Color.hsv(h, sat, value, alpha)
}
