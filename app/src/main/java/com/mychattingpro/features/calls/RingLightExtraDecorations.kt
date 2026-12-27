package com.mychattingpro.features.calls

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun DrawScope.drawEidMubarakDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val gold = Color(0xFFFFE082)
    val deepGold = Color(0xFFF59E0B)
    val emerald = Color(0xFF065F46)

    // Twin facing golden crescents at top corners + center star medallion
    listOf(
        Offset(24.dp.toPx(), 24.dp.toPx()),
        Offset(size.width - 24.dp.toPx(), 24.dp.toPx())
    ).forEachIndexed { idx, pt ->
        val dir = if (idx == 0) 1f else -1f
        rotate(degrees = sway * 4f * dir, pivot = pt) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(gold.copy(alpha = 0.6f * alpha), Color.Transparent),
                    center = pt,
                    radius = 22.dp.toPx()
                ),
                radius = 22.dp.toPx(),
                center = pt
            )
            drawCrescentMoon(
                center = pt,
                radius = 10.dp.toPx(),
                color = gold.copy(alpha = alpha),
                cutoutColor = emerald.copy(alpha = 0.94f * alpha)
            )
        }
    }

    // Ornate diamond stars along perimeter
    val points = listOf(
        Offset(size.width * 0.5f, 13.dp.toPx()),
        Offset(size.width * 0.30f, 12.dp.toPx()),
        Offset(size.width * 0.70f, 12.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.32f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.38f),
        Offset(12.dp.toPx(), size.height * 0.64f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.68f),
        Offset(size.width * 0.5f, size.height - 13.dp.toPx()),
        Offset(24.dp.toPx(), size.height - 24.dp.toPx()),
        Offset(size.width - 24.dp.toPx(), size.height - 24.dp.toPx())
    )
    points.forEachIndexed { idx, pt ->
        val p = (sin(twinkle + idx * 0.75f) + 1f) * 0.5f
        drawSparkleStar(
            center = pt,
            radius = (4.5f + 3.2f * p).dp.toPx(),
            color = (if (idx % 2 == 0) gold else Color.White).copy(alpha = (0.55f + 0.45f * p) * alpha)
        )
        if (idx == 0 || idx == 7) {
            drawCircle(
                color = deepGold.copy(alpha = 0.5f * alpha),
                radius = (9f + 2f * p).dp.toPx(),
                center = pt,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
    }
}

internal fun DrawScope.drawWinterSnowDecorations(alpha: Float, twinkle: Float, sway: Float, huePhase: Float) {
    val iceWhite = Color(0xFFF0F9FF)
    val frostBlue = Color(0xFF7DD3FC)

    val flakes = listOf(
        Triple(Offset(20.dp.toPx(), 24.dp.toPx()), 11.dp.toPx(), 1f),
        Triple(Offset(size.width - 20.dp.toPx(), 28.dp.toPx()), 11.dp.toPx(), -1f),
        Triple(Offset(13.dp.toPx(), size.height * 0.34f + sway * 5.dp.toPx()), 8.5.dp.toPx(), 1f),
        Triple(Offset(size.width - 13.dp.toPx(), size.height * 0.42f - sway * 5.dp.toPx()), 8.5.dp.toPx(), -1f),
        Triple(Offset(13.dp.toPx(), size.height * 0.66f - sway * 4.dp.toPx()), 8.dp.toPx(), 1f),
        Triple(Offset(size.width - 13.dp.toPx(), size.height * 0.72f + sway * 4.dp.toPx()), 8.dp.toPx(), -1f),
        Triple(Offset(24.dp.toPx(), size.height - 24.dp.toPx()), 10.dp.toPx(), 1f),
        Triple(Offset(size.width - 24.dp.toPx(), size.height - 24.dp.toPx()), 10.dp.toPx(), -1f)
    )
    flakes.forEachIndexed { idx, (pt, radius, dir) ->
        val rot = huePhase * 0.35f * dir + idx * 25f
        rotate(degrees = rot, pivot = pt) {
            drawSnowflake(
                center = pt,
                radius = radius,
                color = (if (idx % 2 == 0) iceWhite else frostBlue).copy(alpha = 0.92f * alpha)
            )
        }
    }

    // Frost shimmer dots
    for (i in 0..9) {
        val t = i / 9f
        val pt = if (i % 2 == 0) Offset(size.width * (0.15f + t * 0.7f), 11.dp.toPx())
        else Offset(size.width * (0.15f + t * 0.7f), size.height - 11.dp.toPx())
        val p = (sin(twinkle + i * 0.9f) + 1f) * 0.5f
        drawCircle(
            color = iceWhite.copy(alpha = (0.4f + 0.55f * p) * alpha),
            radius = (1.8f + 1.8f * p).dp.toPx(),
            center = pt
        )
    }
}

internal fun DrawScope.drawSakuraDecorations(alpha: Float, twinkle: Float, sway: Float, huePhase: Float) {
    val petalLight = Color(0xFFFFE4EC)
    val petalPink = Color(0xFFF9A8D4)
    val coreGold = Color(0xFFFDE68A)

    val blossoms = listOf(
        Offset(22.dp.toPx(), 24.dp.toPx()) to 11.dp.toPx(),
        Offset(size.width - 22.dp.toPx(), 24.dp.toPx()) to 11.dp.toPx(),
        Offset(12.dp.toPx(), size.height * 0.35f + sway * 4.dp.toPx()) to 9.dp.toPx(),
        Offset(size.width - 12.dp.toPx(), size.height * 0.45f - sway * 4.dp.toPx()) to 9.dp.toPx(),
        Offset(22.dp.toPx(), size.height - 24.dp.toPx()) to 10.dp.toPx(),
        Offset(size.width - 22.dp.toPx(), size.height - 24.dp.toPx()) to 10.dp.toPx(),
        Offset(size.width * 0.5f, 13.dp.toPx()) to 8.5.dp.toPx()
    )
    blossoms.forEachIndexed { idx, (pt, radius) ->
        val dir = if (idx % 2 == 0) 1f else -1f
        rotate(degrees = huePhase * 0.18f * dir + idx * 18f, pivot = pt) {
            drawSakuraFlower(
                center = pt,
                radius = radius,
                petalColor = (if (idx % 2 == 0) petalLight else petalPink).copy(alpha = 0.94f * alpha),
                centerColor = coreGold.copy(alpha = 0.92f * alpha)
            )
        }
    }

    // Soft floating petals along edges
    listOf(
        Offset(size.width * 0.28f, 13.dp.toPx() + sway * 2.5.dp.toPx()),
        Offset(size.width * 0.72f, 13.dp.toPx() - sway * 2.5.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.62f + sin(twinkle) * 4.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.68f - sin(twinkle) * 4.dp.toPx())
    ).forEachIndexed { idx, pt ->
        rotate(degrees = sway * 22f + idx * 45f, pivot = pt) {
            drawOval(
                color = petalPink.copy(alpha = 0.85f * alpha),
                topLeft = Offset(pt.x - 5.dp.toPx(), pt.y - 2.8.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(10.dp.toPx(), 5.6.dp.toPx())
            )
        }
    }
}

internal fun DrawScope.drawRoyalGoldDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val crownGold = Color(0xFFFFD54F)
    val champagne = Color(0xFFFFF8E1)

    // Top-center regal crown
    drawCrown(
        center = Offset(size.width * 0.5f, 16.dp.toPx() + sway * 1.2.dp.toPx()),
        width = 28.dp.toPx(),
        height = 14.dp.toPx(),
        color = crownGold.copy(alpha = 0.96f * alpha),
        gemColor = champagne.copy(alpha = alpha)
    )

    // Luxury corner diamond flares
    val corners = listOf(
        Offset(18.dp.toPx(), 18.dp.toPx()),
        Offset(size.width - 18.dp.toPx(), 18.dp.toPx()),
        Offset(18.dp.toPx(), size.height - 18.dp.toPx()),
        Offset(size.width - 18.dp.toPx(), size.height - 18.dp.toPx())
    )
    corners.forEachIndexed { idx, pt ->
        val p = (sin(twinkle + idx * 1.1f) + 1f) * 0.5f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(champagne.copy(alpha = 0.85f * alpha), crownGold.copy(alpha = 0.35f * alpha), Color.Transparent),
                center = pt,
                radius = (16f + 6f * p).dp.toPx()
            ),
            radius = (16f + 6f * p).dp.toPx(),
            center = pt
        )
        drawSparkleStar(
            center = pt,
            radius = (6.5f + 2.5f * p).dp.toPx(),
            color = champagne.copy(alpha = (0.7f + 0.3f * p) * alpha)
        )
    }

    // Side shimmer diamonds
    listOf(
        Offset(11.dp.toPx(), size.height * 0.35f),
        Offset(size.width - 11.dp.toPx(), size.height * 0.35f),
        Offset(11.dp.toPx(), size.height * 0.65f),
        Offset(size.width - 11.dp.toPx(), size.height * 0.65f)
    ).forEachIndexed { idx, pt ->
        val p = (sin(twinkle * 1.2f + idx * 0.8f) + 1f) * 0.5f
        drawSparkleStar(
            center = pt,
            radius = (4.2f + 2.8f * p).dp.toPx(),
            color = crownGold.copy(alpha = (0.55f + 0.45f * p) * alpha)
        )
    }
}

internal fun DrawScope.drawOceanWaveDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val foam = Color(0xFFE0F2FE)
    val aqua = Color(0xFF22D3EE)

    // Floating iridescent bubbles along edges
    val bubbles = listOf(
        Triple(Offset(14.dp.toPx(), size.height * 0.22f + sway * 5.dp.toPx()), 7.5.dp.toPx(), 0),
        Triple(Offset(size.width - 14.dp.toPx(), size.height * 0.26f - sway * 5.dp.toPx()), 8.dp.toPx(), 1),
        Triple(Offset(12.dp.toPx(), size.height * 0.48f - sway * 4.dp.toPx()), 5.5.dp.toPx(), 2),
        Triple(Offset(size.width - 12.dp.toPx(), size.height * 0.54f + sway * 4.dp.toPx()), 6.dp.toPx(), 3),
        Triple(Offset(15.dp.toPx(), size.height * 0.74f + sway * 4.dp.toPx()), 7.dp.toPx(), 4),
        Triple(Offset(size.width - 15.dp.toPx(), size.height * 0.78f - sway * 4.dp.toPx()), 7.5.dp.toPx(), 5),
        Triple(Offset(size.width * 0.30f, 13.dp.toPx() + sway * 2.dp.toPx()), 5.5.dp.toPx(), 6),
        Triple(Offset(size.width * 0.70f, 13.dp.toPx() - sway * 2.dp.toPx()), 5.5.dp.toPx(), 7)
    )
    bubbles.forEach { (pt, r, idx) ->
        val p = 0.88f + 0.14f * sin(twinkle + idx * 0.7f)
        drawCircle(
            color = aqua.copy(alpha = 0.26f * alpha),
            radius = r * p,
            center = pt
        )
        drawCircle(
            color = foam.copy(alpha = 0.85f * alpha),
            radius = r * p,
            center = pt,
            style = Stroke(width = 1.4.dp.toPx())
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.8f * alpha),
            radius = r * 0.24f,
            center = Offset(pt.x - r * 0.3f, pt.y - r * 0.3f)
        )
    }
}

internal fun DrawScope.drawGalaxyStarsDecorations(alpha: Float, twinkle: Float, huePhase: Float) {
    val starWhite = Color(0xFFFFFFFF)
    val nebulaPink = Color(0xFFF472B6)
    val nebulaCyan = Color(0xFF67E8F9)

    // Twinkling starfield around all 4 borders
    val starPts = listOf(
        Offset(18.dp.toPx(), 18.dp.toPx()),
        Offset(size.width * 0.28f, 12.dp.toPx()),
        Offset(size.width * 0.50f, 13.dp.toPx()),
        Offset(size.width * 0.72f, 12.dp.toPx()),
        Offset(size.width - 18.dp.toPx(), 18.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.28f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.32f),
        Offset(12.dp.toPx(), size.height * 0.52f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.58f),
        Offset(12.dp.toPx(), size.height * 0.76f),
        Offset(size.width - 12.dp.toPx(), size.height * 0.78f),
        Offset(18.dp.toPx(), size.height - 18.dp.toPx()),
        Offset(size.width * 0.50f, size.height - 12.dp.toPx()),
        Offset(size.width - 18.dp.toPx(), size.height - 18.dp.toPx())
    )
    starPts.forEachIndexed { idx, pt ->
        val p = (sin(twinkle + idx * 0.85f) + 1f) * 0.5f
        val col = when (idx % 3) {
            0 -> starWhite
            1 -> nebulaCyan
            else -> nebulaPink
        }
        drawSparkleStar(
            center = pt,
            radius = (4.0f + 4.0f * p).dp.toPx(),
            color = col.copy(alpha = (0.45f + 0.55f * p) * alpha)
        )
    }

    // Orbiting nebula glow beads in top/bottom
    val progress = (huePhase % 360f) / 360f
    val cometX = size.width * (0.12f + progress * 0.76f)
    val cometPos = Offset(cometX, 12.dp.toPx())
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(Color.Transparent, nebulaCyan.copy(alpha = 0.8f * alpha)),
            startX = cometX - 38.dp.toPx(),
            endX = cometX
        ),
        start = Offset(cometX - 38.dp.toPx(), 12.dp.toPx()),
        end = cometPos,
        strokeWidth = 2.6.dp.toPx(),
        cap = StrokeCap.Round
    )
    drawCircle(color = Color.White.copy(alpha = alpha), radius = 3.6.dp.toPx(), center = cometPos)
}

internal fun DrawScope.drawAutumnLeavesDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val palette = listOf(
        Color(0xFFF59E0B),
        Color(0xFFEA580C),
        Color(0xFFDC2626),
        Color(0xFFFBBF24)
    )
    val leaves = listOf(
        Offset(20.dp.toPx(), 24.dp.toPx()),
        Offset(size.width - 20.dp.toPx(), 26.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.34f + sway * 5.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.42f - sway * 5.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.66f - sway * 4.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.70f + sway * 4.dp.toPx()),
        Offset(22.dp.toPx(), size.height - 24.dp.toPx()),
        Offset(size.width - 22.dp.toPx(), size.height - 24.dp.toPx()),
        Offset(size.width * 0.5f, 13.dp.toPx())
    )
    leaves.forEachIndexed { idx, pt ->
        val col = palette[idx % palette.size]
        val rot = sway * 16f * (if (idx % 2 == 0) 1f else -1f) + idx * 32f
        val scale = 0.92f + 0.10f * sin(twinkle + idx)
        rotate(degrees = rot, pivot = pt) {
            drawLeaf(center = pt, sizePx = 10.dp.toPx() * scale, color = col.copy(alpha = 0.92f * alpha))
        }
    }
}

internal fun DrawScope.drawFireworksDecorations(alpha: Float, twinkle: Float, huePhase: Float) {
    val palette = listOf(
        Color(0xFFFFD740),
        Color(0xFFFF4081),
        Color(0xFF00E5FF),
        Color(0xFF69F0AE)
    )
    val bursts = listOf(
        Offset(22.dp.toPx(), 22.dp.toPx()) to 0f,
        Offset(size.width - 22.dp.toPx(), 22.dp.toPx()) to 1.6f,
        Offset(22.dp.toPx(), size.height - 22.dp.toPx()) to 3.1f,
        Offset(size.width - 22.dp.toPx(), size.height - 22.dp.toPx()) to 4.7f,
        Offset(size.width * 0.5f, 14.dp.toPx()) to 2.2f
    )
    bursts.forEachIndexed { idx, (center, offset) ->
        val phase = ((twinkle + offset) % (2f * PI.toFloat())) / (2f * PI.toFloat())
        val radius = (8f + 16f * phase).dp.toPx()
        val burstAlpha = (1f - phase * 0.65f).coerceIn(0f, 1f) * alpha
        val col = palette[idx % palette.size]
        rotate(degrees = huePhase * 0.2f + idx * 20f, pivot = center) {
            for (r in 0..9) {
                val angle = r * (2.0 * PI / 10.0)
                val inner = Offset(
                    center.x + (radius * 0.35f * cos(angle)).toFloat(),
                    center.y + (radius * 0.35f * sin(angle)).toFloat()
                )
                val outer = Offset(
                    center.x + (radius * cos(angle)).toFloat(),
                    center.y + (radius * sin(angle)).toFloat()
                )
                drawLine(
                    color = col.copy(alpha = burstAlpha),
                    start = inner,
                    end = outer,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.White.copy(alpha = burstAlpha),
                    radius = 1.6.dp.toPx(),
                    center = outer
                )
            }
        }
    }
}

internal fun DrawScope.drawEmeraldForestDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val leafGreen = Color(0xFF34D399)
    val deepLeaf = Color(0xFF059669)
    val firefly = Color(0xFFFEF08A)

    // Corner botanical leaves
    listOf(
        Offset(22.dp.toPx(), 22.dp.toPx()) to 35f,
        Offset(size.width - 22.dp.toPx(), 22.dp.toPx()) to -35f,
        Offset(22.dp.toPx(), size.height - 22.dp.toPx()) to 145f,
        Offset(size.width - 22.dp.toPx(), size.height - 22.dp.toPx()) to -145f
    ).forEachIndexed { idx, (pt, angle) ->
        rotate(degrees = angle + sway * 6f * (if (idx % 2 == 0) 1f else -1f), pivot = pt) {
            drawLeaf(center = pt, sizePx = 11.dp.toPx(), color = (if (idx % 2 == 0) leafGreen else deepLeaf).copy(alpha = 0.94f * alpha))
        }
    }

    // Glowing floating fireflies along the frame
    val fireflies = listOf(
        Offset(size.width * 0.30f, 12.dp.toPx() + sway * 3.dp.toPx()),
        Offset(size.width * 0.50f, 14.dp.toPx() - sway * 2.dp.toPx()),
        Offset(size.width * 0.70f, 12.dp.toPx() + sway * 3.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.36f + sway * 4.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.44f - sway * 4.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.68f - sway * 4.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.72f + sway * 4.dp.toPx())
    )
    fireflies.forEachIndexed { idx, pt ->
        val p = (sin(twinkle + idx * 1.15f) + 1f) * 0.5f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(firefly.copy(alpha = (0.7f + 0.3f * p) * alpha), leafGreen.copy(alpha = 0.25f * alpha), Color.Transparent),
                center = pt,
                radius = (8f + 5f * p).dp.toPx()
            ),
            radius = (8f + 5f * p).dp.toPx(),
            center = pt
        )
        drawCircle(color = Color.White.copy(alpha = (0.6f + 0.4f * p) * alpha), radius = 2.2.dp.toPx(), center = pt)
    }
}

internal fun DrawScope.drawCandyPastelDecorations(alpha: Float, twinkle: Float, sway: Float) {
    val pastelPalette = listOf(
        Color(0xFFF9A8D4), // Pink
        Color(0xFFC4B5FD), // Lavender
        Color(0xFF99F6E4), // Mint
        Color(0xFFFDE68A), // Butter
        Color(0xFFFDBA74)  // Peach
    )
    val spots = listOf(
        Offset(20.dp.toPx(), 20.dp.toPx()),
        Offset(size.width - 20.dp.toPx(), 20.dp.toPx()),
        Offset(size.width * 0.34f, 12.dp.toPx() + sway * 2.dp.toPx()),
        Offset(size.width * 0.66f, 12.dp.toPx() - sway * 2.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.32f + sway * 3.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.38f - sway * 3.dp.toPx()),
        Offset(12.dp.toPx(), size.height * 0.62f - sway * 3.dp.toPx()),
        Offset(size.width - 12.dp.toPx(), size.height * 0.66f + sway * 3.dp.toPx()),
        Offset(20.dp.toPx(), size.height - 20.dp.toPx()),
        Offset(size.width - 20.dp.toPx(), size.height - 20.dp.toPx())
    )
    spots.forEachIndexed { idx, pt ->
        val col = pastelPalette[idx % pastelPalette.size]
        val p = (sin(twinkle + idx * 0.9f) + 1f) * 0.5f
        if (idx % 2 == 0) {
            drawSparkleStar(
                center = pt,
                radius = (5.0f + 2.8f * p).dp.toPx(),
                color = Color.White.copy(alpha = (0.7f + 0.3f * p) * alpha)
            )
        } else {
            drawCircle(
                color = col.copy(alpha = 0.78f * alpha),
                radius = (5.0f + 2.2f * p).dp.toPx(),
                center = pt
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f * alpha),
                radius = 1.8.dp.toPx(),
                center = Offset(pt.x - 1.8.dp.toPx(), pt.y - 1.8.dp.toPx())
            )
        }
    }
}

private fun DrawScope.drawSnowflake(center: Offset, radius: Float, color: Color) {
    val strokeW = 1.6.dp.toPx()
    for (i in 0..5) {
        val angle = i * (PI / 3.0)
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val tip = Offset(center.x + radius * dx, center.y + radius * dy)
        drawLine(color = color, start = center, end = tip, strokeWidth = strokeW, cap = StrokeCap.Round)
        val branchBase = Offset(center.x + radius * 0.58f * dx, center.y + radius * 0.58f * dy)
        val bLen = radius * 0.34f
        listOf(angle + 0.65, angle - 0.65).forEach { bAngle ->
            val bEnd = Offset(
                branchBase.x + bLen * cos(bAngle).toFloat(),
                branchBase.y + bLen * sin(bAngle).toFloat()
            )
            drawLine(color = color, start = branchBase, end = bEnd, strokeWidth = strokeW * 0.8f, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawSakuraFlower(
    center: Offset,
    radius: Float,
    petalColor: Color,
    centerColor: Color
) {
    for (i in 0..4) {
        val angle = i * 72f
        rotate(degrees = angle, pivot = center) {
            drawOval(
                color = petalColor,
                topLeft = Offset(center.x - radius * 0.34f, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 0.68f, radius * 0.92f)
            )
        }
    }
    drawCircle(color = centerColor, radius = radius * 0.24f, center = center)
}

private fun DrawScope.drawCrown(
    center: Offset,
    width: Float,
    height: Float,
    color: Color,
    gemColor: Color
) {
    val left = center.x - width / 2f
    val right = center.x + width / 2f
    val top = center.y - height / 2f
    val bottom = center.y + height / 2f
    val path = Path().apply {
        moveTo(left, bottom)
        lineTo(left, top + height * 0.25f)
        lineTo(center.x - width * 0.22f, center.y + height * 0.05f)
        lineTo(center.x, top)
        lineTo(center.x + width * 0.22f, center.y + height * 0.05f)
        lineTo(right, top + height * 0.25f)
        lineTo(right, bottom)
        close()
    }
    drawPath(path = path, color = color)
    drawCircle(color = gemColor, radius = 2.dp.toPx(), center = Offset(center.x, top))
    drawCircle(color = gemColor, radius = 1.6.dp.toPx(), center = Offset(left, top + height * 0.25f))
    drawCircle(color = gemColor, radius = 1.6.dp.toPx(), center = Offset(right, top + height * 0.25f))
}

private fun DrawScope.drawLeaf(center: Offset, sizePx: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - sizePx)
        quadraticTo(center.x + sizePx * 0.95f, center.y, center.x, center.y + sizePx)
        quadraticTo(center.x - sizePx * 0.95f, center.y, center.x, center.y - sizePx)
        close()
    }
    drawPath(path = path, color = color)
    drawLine(
        color = Color.White.copy(alpha = 0.45f),
        start = Offset(center.x, center.y - sizePx * 0.7f),
        end = Offset(center.x, center.y + sizePx * 0.7f),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round
    )
}
