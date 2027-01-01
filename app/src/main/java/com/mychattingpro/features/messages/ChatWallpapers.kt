package com.mychattingpro.features.messages

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.R
import com.mychattingpro.core.security.EncryptedTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class WallpaperPattern {
    STARS,
    AURORA,
    WAVES,
    DIAMONDS,
    CIRCLES,
    DIAGONAL_SILK,
    BOTANICAL,
    GRID,
    MOUNTAINS,
    BOKEH,
    HEXAGONS,
    ARCS,
    DOTS,
    DUNES,
    PRISM
}

data class ChatWallpaperOption(
    val id: String,
    @StringRes val nameRes: Int,
    val baseStart: Color,
    val baseMid: Color,
    val baseEnd: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val pattern: WallpaperPattern,
    val isDark: Boolean
)

/**
 * 25 handcrafted procedural wallpapers rendered via Compose Canvas so they stay razor-sharp
 * on every screen size with zero APK bloat.
 */
object ChatWallpaperCatalog {
    const val DEFAULT_ID = "default"

    val ALL: List<ChatWallpaperOption> = listOf(
        ChatWallpaperOption(
            "wp_01", R.string.wallpaper_01,
            Color(0xFF0A1220), Color(0xFF10203A), Color(0xFF0B172B),
            Color(0xFF7EC8FF), Color(0xFFCFE8FF), WallpaperPattern.STARS, true
        ),
        ChatWallpaperOption(
            "wp_02", R.string.wallpaper_02,
            Color(0xFF062326), Color(0xFF0C3B3E), Color(0xFF0A1E33),
            Color(0xFF3EF2C8), Color(0xFF68A6FF), WallpaperPattern.AURORA, true
        ),
        ChatWallpaperOption(
            "wp_03", R.string.wallpaper_03,
            Color(0xFF0E3342), Color(0xFF154E5E), Color(0xFF0B2531),
            Color(0xFF56C9D6), Color(0xFF8BE2EA), WallpaperPattern.WAVES, true
        ),
        ChatWallpaperOption(
            "wp_04", R.string.wallpaper_04,
            Color(0xFF2B1D36), Color(0xFF5A2E4C), Color(0xFF8F4C4C),
            Color(0xFFFFB27D), Color(0xFFFFDC9A), WallpaperPattern.DUNES, true
        ),
        ChatWallpaperOption(
            "wp_05", R.string.wallpaper_05,
            Color(0xFF0C2318), Color(0xFF133A28), Color(0xFF0A1E15),
            Color(0xFF4ED190), Color(0xFF9BE7BC), WallpaperPattern.BOTANICAL, true
        ),
        ChatWallpaperOption(
            "wp_06", R.string.wallpaper_06,
            Color(0xFF102A26), Color(0xFF19423B), Color(0xFF0B1F1C),
            Color(0xFFE0BA6B), Color(0xFF65C7AF), WallpaperPattern.DIAMONDS, true
        ),
        ChatWallpaperOption(
            "wp_07", R.string.wallpaper_07,
            Color(0xFF181126), Color(0xFF2E1E4A), Color(0xFF130D1F),
            Color(0xFFA982FF), Color(0xFFFF8FC7), WallpaperPattern.BOKEH, true
        ),
        ChatWallpaperOption(
            "wp_08", R.string.wallpaper_08,
            Color(0xFF12161E), Color(0xFF1C2330), Color(0xFF10141C),
            Color(0xFF4CE0D2), Color(0xFF5A8BFF), WallpaperPattern.GRID, true
        ),
        ChatWallpaperOption(
            "wp_09", R.string.wallpaper_09,
            Color(0xFF161C24), Color(0xFF273444), Color(0xFF121820),
            Color(0xFF7CA4C7), Color(0xFFC2D7EB), WallpaperPattern.MOUNTAINS, true
        ),
        ChatWallpaperOption(
            "wp_10", R.string.wallpaper_10,
            Color(0xFF1A1412), Color(0xFF2B201C), Color(0xFF140F0E),
            Color(0xFFD8AF6E), Color(0xFFF3D5A3), WallpaperPattern.ARCS, true
        ),
        ChatWallpaperOption(
            "wp_11", R.string.wallpaper_11,
            Color(0xFF0A1B33), Color(0xFF13335E), Color(0xFF091628),
            Color(0xFF60A9FF), Color(0xFFA6D1FF), WallpaperPattern.HEXAGONS, true
        ),
        ChatWallpaperOption(
            "wp_12", R.string.wallpaper_12,
            Color(0xFF2C1322), Color(0xFF4B1E38), Color(0xFF210E1A),
            Color(0xFFFF88B5), Color(0xFFFFC1D8), WallpaperPattern.DIAGONAL_SILK, true
        ),
        ChatWallpaperOption(
            "wp_13", R.string.wallpaper_13,
            Color(0xFF141E22), Color(0xFF1F3036), Color(0xFF0F181B),
            Color(0xFF7DE0D4), Color(0xFFA7BFFF), WallpaperPattern.PRISM, true
        ),
        ChatWallpaperOption(
            "wp_14", R.string.wallpaper_14,
            Color(0xFFEAF7F3), Color(0xFFD6EFE8), Color(0xFFE5F4F0),
            Color(0xFF1B8A72), Color(0xFF5FBFA8), WallpaperPattern.BOTANICAL, false
        ),
        ChatWallpaperOption(
            "wp_15", R.string.wallpaper_15,
            Color(0xFFE8F1FC), Color(0xFFD4E5FA), Color(0xFFECF3FC),
            Color(0xFF2E6CC4), Color(0xFF7AAAE8), WallpaperPattern.WAVES, false
        ),
        ChatWallpaperOption(
            "wp_16", R.string.wallpaper_16,
            Color(0xFFFFF1E8), Color(0xFFFDE0CF), Color(0xFFFFEFE6),
            Color(0xFFD96B43), Color(0xFFF2A47C), WallpaperPattern.DUNES, false
        ),
        ChatWallpaperOption(
            "wp_17", R.string.wallpaper_17,
            Color(0xFFF2ECFA), Color(0xFFE4D8F5), Color(0xFFF5F0FC),
            Color(0xFF6B46B8), Color(0xFFA788E0), WallpaperPattern.CIRCLES, false
        ),
        ChatWallpaperOption(
            "wp_18", R.string.wallpaper_18,
            Color(0xFFFDF6E8), Color(0xFFF6E7CE), Color(0xFFFAF1DF),
            Color(0xFFB38136), Color(0xFFD9B26C), WallpaperPattern.DIAMONDS, false
        ),
        ChatWallpaperOption(
            "wp_19", R.string.wallpaper_19,
            Color(0xFFEDF6E8), Color(0xFFDCECD2), Color(0xFFEBF4E6),
            Color(0xFF427D35), Color(0xFF83B872), WallpaperPattern.ARCS, false
        ),
        ChatWallpaperOption(
            "wp_20", R.string.wallpaper_20,
            Color(0xFFFDEEF3), Color(0xFFF9DAE6), Color(0xFFFCEEF2),
            Color(0xFFC24775), Color(0xFFE88CAF), WallpaperPattern.BOKEH, false
        ),
        ChatWallpaperOption(
            "wp_21", R.string.wallpaper_21,
            Color(0xFFF3EFEA), Color(0xFFE6DED4), Color(0xFFF0ECE6),
            Color(0xFF7D6B5A), Color(0xFFB39E8A), WallpaperPattern.DOTS, false
        ),
        ChatWallpaperOption(
            "wp_22", R.string.wallpaper_22,
            Color(0xFFEAF6FA), Color(0xFFD5ECF3), Color(0xFFE6F4F9),
            Color(0xFF1F7B91), Color(0xFF6AB5C7), WallpaperPattern.MOUNTAINS, false
        ),
        ChatWallpaperOption(
            "wp_23", R.string.wallpaper_23,
            Color(0xFF1F1630), Color(0xFF34224E), Color(0xFF191228),
            Color(0xFF4EF0FF), Color(0xFFC26CFF), WallpaperPattern.AURORA, true
        ),
        ChatWallpaperOption(
            "wp_24", R.string.wallpaper_24,
            Color(0xFF282018), Color(0xFF433322), Color(0xFF201912),
            Color(0xFFFFBC6B), Color(0xFFD98448), WallpaperPattern.HEXAGONS, true
        ),
        ChatWallpaperOption(
            "wp_25", R.string.wallpaper_25,
            Color(0xFF0E1D1B), Color(0xFF16302D), Color(0xFF0A1615),
            Color(0xFF4ED9C6), Color(0xFFB9A86A), WallpaperPattern.DIAGONAL_SILK, true
        )
    )

    fun findById(id: String?): ChatWallpaperOption? {
        if (id.isNullOrBlank() || id == DEFAULT_ID) return null
        return ALL.firstOrNull { it.id == id }
    }
}

@Composable
fun ChatWallpaperBackground(
    wallpaper: ChatWallpaperOption,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(wallpaper.baseStart, wallpaper.baseMid, wallpaper.baseEnd),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
        )
        when (wallpaper.pattern) {
            WallpaperPattern.STARS -> drawStars(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.AURORA -> drawAurora(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.WAVES -> drawWaves(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.DIAMONDS -> drawDiamonds(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.CIRCLES -> drawCircles(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.DIAGONAL_SILK -> drawDiagonalSilk(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.BOTANICAL -> drawBotanical(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.GRID -> drawTechGrid(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.MOUNTAINS -> drawMountains(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.BOKEH -> drawBokeh(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.HEXAGONS -> drawHexagons(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.ARCS -> drawArcs(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.DOTS -> drawDots(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.DUNES -> drawDunes(wallpaper.accent, wallpaper.secondaryAccent)
            WallpaperPattern.PRISM -> drawPrisms(wallpaper.accent, wallpaper.secondaryAccent)
        }
    }
}

private fun DrawScope.drawStars(accent: Color, secondary: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
            center = Offset(size.width * 0.78f, size.height * 0.2f),
            radius = size.minDimension * 0.65f
        ),
        center = Offset(size.width * 0.78f, size.height * 0.2f),
        radius = size.minDimension * 0.65f
    )
    var seed = 17
    fun nextFloat(): Float {
        seed = (seed * 1103515245 + 12345) and 0x7fffffff
        return seed / 2147483647f
    }
    repeat(48) { idx ->
        val x = nextFloat() * size.width
        val y = nextFloat() * size.height
        val r = 1.2f + nextFloat() * (if (idx % 7 == 0) 3.4f else 1.8f)
        drawCircle(
            color = (if (idx % 3 == 0) accent else secondary).copy(alpha = 0.16f + nextFloat() * 0.26f),
            radius = r,
            center = Offset(x, y)
        )
    }
}

private fun DrawScope.drawAurora(accent: Color, secondary: Color) {
    val centers = listOf(
        Triple(Offset(size.width * 0.2f, size.height * 0.18f), accent, 0.26f),
        Triple(Offset(size.width * 0.85f, size.height * 0.42f), secondary, 0.24f),
        Triple(Offset(size.width * 0.35f, size.height * 0.78f), accent, 0.20f)
    )
    centers.forEach { (c, col, alpha) ->
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = alpha), Color.Transparent),
                center = c,
                radius = size.maxDimension * 0.52f
            ),
            center = c,
            radius = size.maxDimension * 0.52f
        )
    }
    val ribbon = Path().apply {
        moveTo(-20f, size.height * 0.32f)
        cubicTo(
            size.width * 0.28f, size.height * 0.16f,
            size.width * 0.65f, size.height * 0.48f,
            size.width + 20f, size.height * 0.28f
        )
    }
    drawPath(ribbon, color = accent.copy(alpha = 0.16f), style = Stroke(width = size.minDimension * 0.09f))
}

private fun DrawScope.drawWaves(accent: Color, secondary: Color) {
    val count = 6
    for (i in 0 until count) {
        val baseY = size.height * (0.14f + i * 0.15f)
        val amp = size.height * (0.03f + (i % 2) * 0.018f)
        val path = Path().apply {
            moveTo(0f, baseY)
            cubicTo(
                size.width * 0.25f, baseY - amp,
                size.width * 0.72f, baseY + amp,
                size.width, baseY - amp * 0.35f
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(
            path = path,
            color = (if (i % 2 == 0) accent else secondary).copy(alpha = 0.055f + i * 0.012f)
        )
    }
}

private fun DrawScope.drawDiamonds(accent: Color, secondary: Color) {
    val step = (size.minDimension / 5.5f).coerceIn(28f, 92f)
    var row = 0
    var y = 0f
    while (y <= size.height + step) {
        val xOffset = if (row % 2 == 0) 0f else step / 2f
        var x = -step + xOffset
        while (x <= size.width + step) {
            val path = Path().apply {
                moveTo(x, y - step * 0.38f)
                lineTo(x + step * 0.38f, y)
                lineTo(x, y + step * 0.38f)
                lineTo(x - step * 0.38f, y)
                close()
            }
            drawPath(
                path = path,
                color = accent.copy(alpha = 0.11f),
                style = Stroke(width = 1.6f)
            )
            drawCircle(
                color = secondary.copy(alpha = 0.09f),
                radius = step * 0.07f,
                center = Offset(x, y)
            )
            x += step
        }
        y += step * 0.85f
        row++
    }
}

private fun DrawScope.drawCircles(accent: Color, secondary: Color) {
    val radii = listOf(0.18f, 0.32f, 0.48f, 0.66f)
    radii.forEachIndexed { idx, frac ->
        drawCircle(
            color = (if (idx % 2 == 0) accent else secondary).copy(alpha = 0.10f),
            radius = size.minDimension * frac,
            center = Offset(size.width * 0.82f, size.height * 0.18f),
            style = Stroke(width = 2.2f)
        )
        drawCircle(
            color = (if (idx % 2 == 0) secondary else accent).copy(alpha = 0.08f),
            radius = size.minDimension * (frac * 0.85f),
            center = Offset(size.width * 0.15f, size.height * 0.84f),
            style = Stroke(width = 2f)
        )
    }
}

private fun DrawScope.drawDiagonalSilk(accent: Color, secondary: Color) {
    val spacing = (size.minDimension / 7f).coerceIn(22f, 70f)
    var x = -size.height
    var idx = 0
    while (x < size.width + size.height) {
        drawLine(
            color = (if (idx % 2 == 0) accent else secondary).copy(alpha = 0.09f),
            start = Offset(x, 0f),
            end = Offset(x + size.height * 0.65f, size.height),
            strokeWidth = if (idx % 3 == 0) 3.5f else 1.5f
        )
        x += spacing
        idx++
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.18f), Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.35f),
            radius = size.maxDimension * 0.5f
        ),
        center = Offset(size.width * 0.5f, size.height * 0.35f),
        radius = size.maxDimension * 0.5f
    )
}

private fun DrawScope.drawBotanical(accent: Color, secondary: Color) {
    val leaves = listOf(
        Triple(Offset(size.width * 0.12f, size.height * 0.18f), 32f, 0.16f),
        Triple(Offset(size.width * 0.88f, size.height * 0.28f), -42f, 0.14f),
        Triple(Offset(size.width * 0.18f, size.height * 0.68f), 48f, 0.13f),
        Triple(Offset(size.width * 0.82f, size.height * 0.78f), -26f, 0.17f),
        Triple(Offset(size.width * 0.52f, size.height * 0.45f), 14f, 0.08f)
    )
    leaves.forEachIndexed { idx, (center, deg, alpha) ->
        val w = size.minDimension * 0.26f
        val h = size.minDimension * 0.50f
        rotate(deg, pivot = center) {
            val leaf = Path().apply {
                moveTo(center.x, center.y - h / 2f)
                cubicTo(center.x + w, center.y - h * 0.2f, center.x + w, center.y + h * 0.2f, center.x, center.y + h / 2f)
                cubicTo(center.x - w, center.y + h * 0.2f, center.x - w, center.y - h * 0.2f, center.x, center.y - h / 2f)
                close()
            }
            drawPath(leaf, color = (if (idx % 2 == 0) accent else secondary).copy(alpha = alpha))
            drawLine(
                color = accent.copy(alpha = alpha * 1.3f),
                start = Offset(center.x, center.y - h * 0.45f),
                end = Offset(center.x, center.y + h * 0.45f),
                strokeWidth = 1.6f
            )
        }
    }
}

private fun DrawScope.drawTechGrid(accent: Color, secondary: Color) {
    val step = (size.minDimension / 8f).coerceIn(20f, 56f)
    var x = 0f
    while (x <= size.width) {
        drawLine(accent.copy(alpha = 0.075f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        x += step
    }
    var y = 0f
    while (y <= size.height) {
        drawLine(secondary.copy(alpha = 0.075f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += step
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.16f), Color.Transparent),
            center = Offset(size.width * 0.72f, size.height * 0.25f),
            radius = size.minDimension * 0.7f
        ),
        center = Offset(size.width * 0.72f, size.height * 0.25f),
        radius = size.minDimension * 0.7f
    )
}

private fun DrawScope.drawMountains(accent: Color, secondary: Color) {
    drawCircle(
        color = secondary.copy(alpha = 0.18f),
        radius = size.minDimension * 0.16f,
        center = Offset(size.width * 0.76f, size.height * 0.22f)
    )
    val layers = listOf(
        Triple(0.60f, 0.42f, 0.09f),
        Triple(0.72f, 0.56f, 0.13f),
        Triple(0.84f, 0.68f, 0.18f)
    )
    layers.forEachIndexed { idx, (baseFrac, peakFrac, alpha) ->
        val path = Path().apply {
            moveTo(0f, size.height)
            lineTo(0f, size.height * baseFrac)
            lineTo(size.width * (0.24f + idx * 0.08f), size.height * peakFrac)
            lineTo(size.width * (0.55f - idx * 0.05f), size.height * (baseFrac + 0.02f))
            lineTo(size.width * (0.78f - idx * 0.06f), size.height * (peakFrac + 0.04f))
            lineTo(size.width, size.height * baseFrac)
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, color = (if (idx % 2 == 0) accent else secondary).copy(alpha = alpha))
    }
}

private fun DrawScope.drawBokeh(accent: Color, secondary: Color) {
    val orbs = listOf(
        Triple(Offset(0.18f, 0.20f), 0.22f, accent),
        Triple(Offset(0.78f, 0.16f), 0.16f, secondary),
        Triple(Offset(0.62f, 0.46f), 0.26f, accent),
        Triple(Offset(0.24f, 0.62f), 0.18f, secondary),
        Triple(Offset(0.80f, 0.78f), 0.24f, accent),
        Triple(Offset(0.38f, 0.88f), 0.14f, secondary)
    )
    orbs.forEach { (frac, rFrac, col) ->
        val c = Offset(size.width * frac.x, size.height * frac.y)
        val r = size.minDimension * rFrac
        drawCircle(color = col.copy(alpha = 0.09f), radius = r, center = c)
        drawCircle(color = col.copy(alpha = 0.14f), radius = r * 0.92f, center = c, style = Stroke(width = 1.6f))
    }
}

private fun DrawScope.drawHexagons(accent: Color, secondary: Color) {
    val r = (size.minDimension / 8.5f).coerceIn(18f, 52f)
    val dx = r * 1.75f
    val dy = r * 1.52f
    var row = 0
    var y = 0f
    while (y <= size.height + r) {
        var x = if (row % 2 == 0) 0f else dx / 2f
        while (x <= size.width + r) {
            val hex = Path().apply {
                for (i in 0..5) {
                    val angle = (PI / 3.0 * i + PI / 6.0).toFloat()
                    val px = x + r * 0.76f * cos(angle)
                    val py = y + r * 0.76f * sin(angle)
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(hex, color = (if (row % 2 == 0) accent else secondary).copy(alpha = 0.095f), style = Stroke(width = 1.4f))
            x += dx
        }
        y += dy
        row++
    }
}

private fun DrawScope.drawArcs(accent: Color, secondary: Color) {
    val step = (size.minDimension / 4f).coerceIn(36f, 110f)
    var y = 0f
    var row = 0
    while (y <= size.height + step) {
        val xShift = if (row % 2 == 0) 0f else step / 2f
        var x = -step + xShift
        while (x <= size.width + step) {
            drawCircle(
                color = (if (row % 2 == 0) accent else secondary).copy(alpha = 0.095f),
                radius = step * 0.55f,
                center = Offset(x, y),
                style = Stroke(width = 1.8f)
            )
            x += step
        }
        y += step * 0.58f
        row++
    }
}

private fun DrawScope.drawDots(accent: Color, secondary: Color) {
    val step = (size.minDimension / 9f).coerceIn(18f, 44f)
    var row = 0
    var y = step / 2f
    while (y < size.height) {
        var x = if (row % 2 == 0) step / 2f else step
        while (x < size.width) {
            drawCircle(
                color = (if ((row + (x / step).toInt()) % 2 == 0) accent else secondary).copy(alpha = 0.16f),
                radius = if (row % 3 == 0) 3.4f else 2.2f,
                center = Offset(x, y)
            )
            x += step
        }
        y += step
        row++
    }
}

private fun DrawScope.drawDunes(accent: Color, secondary: Color) {
    drawCircle(
        color = secondary.copy(alpha = 0.24f),
        radius = size.minDimension * 0.18f,
        center = Offset(size.width * 0.5f, size.height * 0.24f)
    )
    for (i in 0 until 5) {
        val yStart = size.height * (0.40f + i * 0.12f)
        val path = Path().apply {
            moveTo(0f, yStart)
            quadraticTo(
                size.width * (if (i % 2 == 0) 0.35f else 0.65f),
                yStart - size.height * 0.08f,
                size.width,
                yStart + size.height * 0.03f
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(path, color = (if (i % 2 == 0) accent else secondary).copy(alpha = 0.075f + i * 0.02f))
    }
}

private fun DrawScope.drawPrisms(accent: Color, secondary: Color) {
    val shapes = listOf(
        Triple(Offset(0.16f, 0.22f), 0.24f, 18f),
        Triple(Offset(0.84f, 0.34f), 0.28f, -24f),
        Triple(Offset(0.32f, 0.72f), 0.22f, 38f),
        Triple(Offset(0.76f, 0.80f), 0.20f, -15f)
    )
    shapes.forEachIndexed { idx, (frac, sFrac, deg) ->
        val c = Offset(size.width * frac.x, size.height * frac.y)
        val side = size.minDimension * sFrac
        rotate(deg, pivot = c) {
            drawRoundRect(
                color = (if (idx % 2 == 0) accent else secondary).copy(alpha = 0.08f),
                topLeft = Offset(c.x - side / 2f, c.y - side / 2f),
                size = Size(side, side),
                cornerRadius = CornerRadius(side * 0.2f, side * 0.2f)
            )
            drawRoundRect(
                color = (if (idx % 2 == 0) secondary else accent).copy(alpha = 0.14f),
                topLeft = Offset(c.x - side / 2f, c.y - side / 2f),
                size = Size(side, side),
                cornerRadius = CornerRadius(side * 0.2f, side * 0.2f),
                style = Stroke(width = 1.6f)
            )
        }
    }
}

data class ChatSharedSettings(
    val wallpaperId: String = ChatWallpaperCatalog.DEFAULT_ID,
    val wallpaperImageUrl: String = "",
    val wallpaperTitle: String = "",
    val wallpaperDim: Float = DEFAULT_WALLPAPER_DIM,
    val wallpaperBlurDp: Float = DEFAULT_WALLPAPER_BLUR_DP,
    val pendingWallpaperSync: Boolean = false,
    val disappearingSeconds: Int = 0,
    val disappearingSinceMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val updatedByUserId: String = ""
) {
    val isRemotePhotoWallpaper: Boolean
        get() = wallpaperId.startsWith("nw:") && wallpaperImageUrl.startsWith("https://")

    val isLocalPhotoWallpaper: Boolean
        get() = wallpaperId.startsWith("local:")

    val hasAnyWallpaper: Boolean
        get() = isLocalPhotoWallpaper || isRemotePhotoWallpaper || ChatWallpaperCatalog.findById(wallpaperId) != null

    companion object {
        const val DEFAULT_WALLPAPER_DIM = 0.14f
        const val DEFAULT_WALLPAPER_BLUR_DP = 6f
        val ALLOWED_TIMERS = listOf(0, 86400, 604800, 2592000)

        fun timerLabel(context: Context, seconds: Int): String = when (seconds) {
            86400 -> context.getString(R.string.disappearing_24h)
            604800 -> context.getString(R.string.disappearing_7d)
            2592000 -> context.getString(R.string.disappearing_30d)
            else -> context.getString(R.string.disappearing_off)
        }
    }
}

data class NexWallCategory(
    val id: String,
    val name: String,
    val slug: String,
    val wallpaperCount: Int = 0,
    val coverImageUrl: String? = null
)

data class NexWallWallpaperItem(
    val id: String,
    val categoryId: String,
    val title: String,
    val imageUrl: String,
    val thumbnailUrl: String,
    val resolution: String = ""
)

data class NexWallCategoriesResponse(
    val configured: Boolean,
    val categories: List<NexWallCategory>,
    val rateLimited: Boolean = false
)

data class NexWallWallpapersResponse(
    val configured: Boolean,
    val items: List<NexWallWallpaperItem>,
    val currentPage: Int,
    val lastPage: Int,
    val total: Int,
    val rateLimited: Boolean = false,
    val blocked: Boolean = false
)

/**
 * Permanent offline file store for photo wallpapers under internal filesDir/chat_wallpapers.
 * Once a NexWall photo wallpaper is chosen or received, it renders instantly offline forever.
 */
object ChatWallpaperOfflineStore {
    private const val DIR_NAME = "chat_wallpapers"
    private const val META_PREFS = "mcp_saved_wallpapers_meta"
    private const val KEY_ITEMS = "saved_items_json"
    private const val MAX_SAVED_ITEMS = 40

    private fun dir(context: Context): java.io.File =
        java.io.File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    private fun metaPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)

    private fun safeKey(wallpaperId: String): String =
        wallpaperId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifBlank { "wp" }

    fun fileForWallpaper(context: Context, wallpaperId: String): java.io.File =
        java.io.File(dir(context), "${safeKey(wallpaperId)}.img")

    fun findLocalFile(context: Context, wallpaperId: String): java.io.File? {
        if (!wallpaperId.startsWith("nw:") && !wallpaperId.startsWith("local:")) return null
        val f = fileForWallpaper(context, wallpaperId)
        return f.takeIf { it.exists() && it.length() > 1024L }
    }

    /**
     * Copies a user-selected gallery image into internal filesDir/chat_wallpapers,
     * validates it as a real decodable image, fixes EXIF rotation, and downscales huge photos
     * so the chat screen stays crisp and 60fps offline forever.
     */
    suspend fun savePickedLocalImage(
        context: Context,
        uri: android.net.Uri,
        title: String = ""
    ): Pair<String, java.io.File>? = withContext(Dispatchers.IO) {
        val resolver = context.applicationContext.contentResolver
        val mime = resolver.getType(uri)
        if (mime != null && !mime.startsWith("image/")) return@withContext null

        val maxRawBytes = 20L * 1024L * 1024L
        val id = "local:${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}"
        val target = fileForWallpaper(context, id)
        val rawTemp = java.io.File(target.parentFile, "${target.name}.raw.tmp")
        val outTemp = java.io.File(target.parentFile, "${target.name}.tmp")

        runCatching {
            val copiedBytes = resolver.openInputStream(uri)?.use { input ->
                java.io.FileOutputStream(rawTemp).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxRawBytes) error("Image too large")
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                    total
                }
            } ?: return@runCatching null

            if (copiedBytes < 128L) return@runCatching null

            val bounds = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            android.graphics.BitmapFactory.decodeFile(rawTemp.absolutePath, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatching null

            val maxDim = 2048
            var sampleSize = 1
            while (srcW / sampleSize > maxDim * 2 || srcH / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }
            val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            var bitmap = android.graphics.BitmapFactory.decodeFile(rawTemp.absolutePath, decodeOpts)
                ?: return@runCatching null

            val rotationDeg = runCatching {
                java.io.FileInputStream(rawTemp).use { fis ->
                    val exif = android.media.ExifInterface(fis)
                    when (
                        exif.getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL
                        )
                    ) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }
            }.getOrDefault(0f)

            val longest = maxOf(bitmap.width, bitmap.height)
            val scale = if (longest > maxDim) maxDim.toFloat() / longest.toFloat() else 1f
            if (rotationDeg != 0f || scale < 0.999f) {
                val matrix = android.graphics.Matrix().apply {
                    if (scale < 0.999f) postScale(scale, scale)
                    if (rotationDeg != 0f) postRotate(rotationDeg)
                }
                val transformed = android.graphics.Bitmap.createBitmap(
                    bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
                )
                if (transformed !== bitmap) {
                    bitmap.recycle()
                    bitmap = transformed
                }
            }

            java.io.FileOutputStream(outTemp).use { output ->
                if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, output)) {
                    bitmap.recycle()
                    return@runCatching null
                }
                output.flush()
            }
            bitmap.recycle()

            if (outTemp.exists() && outTemp.length() > 1024L) {
                if (target.exists()) target.delete()
                if (!outTemp.renameTo(target)) {
                    outTemp.copyTo(target, overwrite = true)
                    outTemp.delete()
                }
                recordMeta(context, id, "", title.ifBlank { "My Photo" })
                id to target
            } else {
                null
            }
        }.also {
            rawTemp.delete()
            if (outTemp.exists()) outTemp.delete()
        }.getOrNull()
    }

    suspend fun downloadAndSave(
        context: Context,
        okHttpClient: OkHttpClient,
        wallpaperId: String,
        imageUrl: String,
        title: String
    ): java.io.File? = withContext(Dispatchers.IO) {
        if (!wallpaperId.startsWith("nw:") || !imageUrl.startsWith("https://")) return@withContext null
        val target = fileForWallpaper(context, wallpaperId)
        if (target.exists() && target.length() > 1024L) {
            recordMeta(context, wallpaperId, imageUrl, title)
            return@withContext target
        }
        val temp = java.io.File(target.parentFile, "${target.name}.tmp")
        runCatching {
            val req = Request.Builder().url(imageUrl).get().build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body ?: return@runCatching null
                body.byteStream().use { input ->
                    java.io.FileOutputStream(temp).use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
            }
            if (temp.exists() && temp.length() > 1024L) {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                recordMeta(context, wallpaperId, imageUrl, title)
                target
            } else {
                temp.delete()
                null
            }
        }.getOrElse {
            temp.delete()
            null
        }
    }

    private fun recordMeta(context: Context, wallpaperId: String, imageUrl: String, title: String) {
        val prefs = metaPrefs(context)
        val existing = loadSavedList(context).toMutableList()
        existing.removeAll { it.id == wallpaperId }
        existing.add(
            0,
            NexWallWallpaperItem(
                id = wallpaperId,
                categoryId = "",
                title = title.ifBlank { "Wallpaper" },
                imageUrl = imageUrl,
                thumbnailUrl = imageUrl
            )
        )
        val trimmed = existing.take(MAX_SAVED_ITEMS)
        val arr = org.json.JSONArray()
        trimmed.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("imageUrl", item.imageUrl)
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    fun loadSavedList(context: Context): List<NexWallWallpaperItem> {
        val raw = metaPrefs(context).getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            val result = mutableListOf<NexWallWallpaperItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val url = obj.optString("imageUrl").trim()
                val isLocal = id.startsWith("local:")
                if (id.isEmpty()) continue
                if (!isLocal && !url.startsWith("https://")) continue
                val localFile = findLocalFile(context, id) ?: continue
                result.add(
                    NexWallWallpaperItem(
                        id = id,
                        categoryId = "",
                        title = obj.optString("title", "Wallpaper").ifBlank { "Wallpaper" },
                        imageUrl = if (isLocal) "" else url,
                        thumbnailUrl = localFile.absolutePath
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }
}

/**
 * Authenticated client for the Cloudflare Worker NexWall proxy.
 * Uses a light in-memory TTL cache to preserve the NexWall Free tier 100 req/day quota.
 */
object NexWallWallpaperClient {
    private const val CATEGORIES_CACHE_MS = 12L * 60L * 60L * 1000L
    private const val FEED_CACHE_MS = 30L * 60L * 1000L

    private var cachedCategories: Pair<Long, NexWallCategoriesResponse>? = null
    private val cachedFeeds = object : LinkedHashMap<String, Pair<Long, NexWallWallpapersResponse>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, NexWallWallpapersResponse>>?): Boolean =
            size > 24
    }

    suspend fun fetchCategories(
        okHttpClient: OkHttpClient,
        baseUrl: String,
        tokenStore: EncryptedTokenStore,
        forceRefresh: Boolean = false
    ): Result<NexWallCategoriesResponse> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedCategories?.let { (ts, data) ->
                if (now - ts < CATEGORIES_CACHE_MS) return@withContext Result.success(data)
            }
        }
        runCatching {
            val token = tokenStore.getSession()?.accessToken ?: error("Missing session token")
            val url = "${baseUrl.trimEnd('/')}/v1/wallpapers/categories"
            val req = Request.Builder()
                .url(url)
                .get()
                .header("Authorization", "Bearer $token")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = JSONObject(raw)
                val configured = obj.optBoolean("configured", false)
                val rateLimited = obj.optBoolean("rateLimited", false)
                val arr = obj.optJSONArray("categories")
                val list = mutableListOf<NexWallCategory>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val id = item.optString("id").trim()
                        val name = item.optString("name").trim()
                        if (id.isEmpty() || name.isEmpty()) continue
                        val cover = if (item.isNull("coverImageUrl")) null else item.optString("coverImageUrl").takeIf { it.startsWith("https://") }
                        list.add(
                            NexWallCategory(
                                id = id,
                                name = name,
                                slug = item.optString("slug"),
                                wallpaperCount = item.optInt("wallpaperCount", 0),
                                coverImageUrl = cover
                            )
                        )
                    }
                }
                NexWallCategoriesResponse(configured, list, rateLimited).also { parsed ->
                    if (parsed.configured && !parsed.rateLimited && parsed.categories.isNotEmpty()) {
                        cachedCategories = now to parsed
                    }
                }
            }
        }
    }

    suspend fun fetchWallpapers(
        okHttpClient: OkHttpClient,
        baseUrl: String,
        tokenStore: EncryptedTokenStore,
        categoryId: String = "",
        search: String = "",
        page: Int = 1,
        perPage: Int = 20
    ): Result<NexWallWallpapersResponse> = withContext(Dispatchers.IO) {
        val cleanCat = categoryId.trim()
        val cleanSearch = search.trim()
        val cacheKey = "$cleanCat|${cleanSearch.lowercase()}|$page|$perPage"
        val now = System.currentTimeMillis()
        synchronized(cachedFeeds) {
            cachedFeeds[cacheKey]?.let { (ts, data) ->
                if (now - ts < FEED_CACHE_MS) return@withContext Result.success(data)
            }
        }
        runCatching {
            val token = tokenStore.getSession()?.accessToken ?: error("Missing session token")
            val queryParams = buildList {
                if (cleanCat.isNotEmpty()) add("categoryId=${java.net.URLEncoder.encode(cleanCat, "UTF-8")}")
                if (cleanSearch.length >= 2) add("search=${java.net.URLEncoder.encode(cleanSearch, "UTF-8")}")
                add("page=$page")
                add("perPage=$perPage")
                add("sort=popular")
            }.joinToString("&")
            val url = "${baseUrl.trimEnd('/')}/v1/wallpapers?$queryParams"
            val req = Request.Builder()
                .url(url)
                .get()
                .header("Authorization", "Bearer $token")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = JSONObject(raw)
                val configured = obj.optBoolean("configured", false)
                val rateLimited = obj.optBoolean("rateLimited", false)
                val blocked = obj.optBoolean("blocked", false)
                val arr = obj.optJSONArray("items")
                val list = mutableListOf<NexWallWallpaperItem>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val id = item.optString("id").trim()
                        val imageUrl = item.optString("imageUrl").trim()
                        if (id.isEmpty() || !imageUrl.startsWith("https://")) continue
                        val thumbUrl = item.optString("thumbnailUrl").trim()
                            .takeIf { it.startsWith("https://") } ?: imageUrl
                        list.add(
                            NexWallWallpaperItem(
                                id = id,
                                categoryId = item.optString("categoryId"),
                                title = item.optString("title", "Wallpaper").ifBlank { "Wallpaper" },
                                imageUrl = imageUrl,
                                thumbnailUrl = thumbUrl,
                                resolution = item.optString("resolution")
                            )
                        )
                    }
                }
                NexWallWallpapersResponse(
                    configured = configured,
                    items = list,
                    currentPage = obj.optInt("currentPage", page),
                    lastPage = obj.optInt("lastPage", page),
                    total = obj.optInt("total", list.size),
                    rateLimited = rateLimited,
                    blocked = blocked
                ).also { parsed ->
                    if (parsed.configured && !parsed.rateLimited) {
                        synchronized(cachedFeeds) {
                            cachedFeeds[cacheKey] = now to parsed
                        }
                    }
                }
            }
        }
    }
}

/**
 * Local SharedPreferences cache + authenticated HTTP sync client for per-conversation
 * shared wallpaper (built-in or filtered NexWall photo) and one-sided auto-delete timer.
 */
object ChatSharedSettingsStore {
    private const val PREFS_NAME = "mcp_chat_shared_settings"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCached(context: Context, conversationId: String): ChatSharedSettings {
        val p = prefs(context)
        val raw = p.getString("conv_$conversationId", null) ?: return ChatSharedSettings()
        return runCatching {
            val obj = JSONObject(raw)
            ChatSharedSettings(
                wallpaperId = obj.optString("wallpaperId", ChatWallpaperCatalog.DEFAULT_ID)
                    .ifBlank { ChatWallpaperCatalog.DEFAULT_ID },
                wallpaperImageUrl = obj.optString("wallpaperImageUrl", ""),
                wallpaperTitle = obj.optString("wallpaperTitle", ""),
                wallpaperDim = obj.optDouble("wallpaperDim", ChatSharedSettings.DEFAULT_WALLPAPER_DIM.toDouble())
                    .toFloat()
                    .coerceIn(0f, 0.55f),
                wallpaperBlurDp = obj.optDouble("wallpaperBlurDp", ChatSharedSettings.DEFAULT_WALLPAPER_BLUR_DP.toDouble())
                    .toFloat()
                    .coerceIn(0f, 18f),
                pendingWallpaperSync = obj.optBoolean("pendingWallpaperSync", false),
                disappearingSeconds = obj.optInt("disappearingSeconds", 0),
                disappearingSinceMs = obj.optLong("disappearingSinceMs", 0L),
                updatedAtMs = obj.optLong("updatedAtMs", 0L),
                updatedByUserId = obj.optString("updatedByUserId", "")
            )
        }.getOrDefault(ChatSharedSettings())
    }

    fun saveCached(context: Context, conversationId: String, settings: ChatSharedSettings) {
        val obj = JSONObject().apply {
            put("wallpaperId", settings.wallpaperId)
            put("wallpaperImageUrl", settings.wallpaperImageUrl)
            put("wallpaperTitle", settings.wallpaperTitle)
            put("wallpaperDim", settings.wallpaperDim.toDouble())
            put("wallpaperBlurDp", settings.wallpaperBlurDp.toDouble())
            put("pendingWallpaperSync", settings.pendingWallpaperSync)
            put("disappearingSeconds", settings.disappearingSeconds)
            put("disappearingSinceMs", settings.disappearingSinceMs)
            put("updatedAtMs", settings.updatedAtMs)
            put("updatedByUserId", settings.updatedByUserId)
        }
        prefs(context).edit().putString("conv_$conversationId", obj.toString()).apply()
    }

    fun updateLocalWallpaperDim(context: Context, conversationId: String, dim: Float): ChatSharedSettings {
        val clamped = dim.coerceIn(0f, 0.55f)
        val current = loadCached(context, conversationId)
        val next = current.copy(wallpaperDim = clamped)
        saveCached(context, conversationId, next)
        return next
    }

    fun updateLocalWallpaperBlur(context: Context, conversationId: String, blurDp: Float): ChatSharedSettings {
        val clamped = blurDp.coerceIn(0f, 18f)
        val current = loadCached(context, conversationId)
        val next = current.copy(wallpaperBlurDp = clamped)
        saveCached(context, conversationId, next)
        return next
    }

    fun updateLocalDisappearing(context: Context, conversationId: String, seconds: Int): ChatSharedSettings {
        val validSeconds = if (seconds in ChatSharedSettings.ALLOWED_TIMERS) seconds else 0
        val current = loadCached(context, conversationId)
        val nextSince = when {
            validSeconds <= 0 -> 0L
            current.disappearingSeconds == validSeconds && current.disappearingSinceMs > 0L -> current.disappearingSinceMs
            else -> System.currentTimeMillis()
        }
        val next = current.copy(
            disappearingSeconds = validSeconds,
            disappearingSinceMs = nextSince
        )
        saveCached(context, conversationId, next)
        return next
    }

    fun applyRemoteWallpaper(
        context: Context,
        conversationId: String,
        wallpaperId: String,
        wallpaperImageUrl: String,
        wallpaperTitle: String,
        updatedAtMs: Long,
        updatedByUserId: String
    ): ChatSharedSettings {
        val current = loadCached(context, conversationId)
        val next = current.copy(
            wallpaperId = wallpaperId.ifBlank { ChatWallpaperCatalog.DEFAULT_ID },
            wallpaperImageUrl = wallpaperImageUrl,
            wallpaperTitle = wallpaperTitle,
            pendingWallpaperSync = false,
            updatedAtMs = updatedAtMs,
            updatedByUserId = updatedByUserId
        )
        saveCached(context, conversationId, next)
        return next
    }

    private fun endpoint(baseUrl: String, conversationId: String, isPrivate: Boolean): String {
        val prefix = if (isPrivate) "v1/private-chat/conversations" else "v1/conversations"
        return "${baseUrl.trimEnd('/')}/$prefix/$conversationId/shared-settings"
    }

    private fun parseAndMergeWallpaper(context: Context, conversationId: String, body: String): ChatSharedSettings {
        val obj = JSONObject(body)
        val wpId = obj.optString("wallpaperId", ChatWallpaperCatalog.DEFAULT_ID)
            .ifBlank { ChatWallpaperCatalog.DEFAULT_ID }
        val wpImageUrl = obj.optString("wallpaperImageUrl", "")
        val wpTitle = obj.optString("wallpaperTitle", "")
        val updatedAtMs = obj.optLong("updatedAtMs", 0L)
        val updatedByUserId = obj.optString("updatedByUserId", "")
        return applyRemoteWallpaper(context, conversationId, wpId, wpImageUrl, wpTitle, updatedAtMs, updatedByUserId)
    }

    suspend fun fetchRemoteWallpaper(
        context: Context,
        okHttpClient: OkHttpClient,
        baseUrl: String,
        tokenStore: EncryptedTokenStore,
        conversationId: String,
        isPrivate: Boolean
    ): Result<ChatSharedSettings> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenStore.getSession()?.accessToken
                ?: error("Missing session token")
            val req = Request.Builder()
                .url(endpoint(baseUrl, conversationId, isPrivate))
                .get()
                .header("Authorization", "Bearer $token")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseAndMergeWallpaper(context, conversationId, raw)
            }
        }
    }

    suspend fun updateRemoteWallpaper(
        context: Context,
        okHttpClient: OkHttpClient,
        baseUrl: String,
        tokenStore: EncryptedTokenStore,
        conversationId: String,
        isPrivate: Boolean,
        wallpaperId: String,
        wallpaperImageUrl: String = "",
        wallpaperTitle: String = ""
    ): Result<ChatSharedSettings> = withContext(Dispatchers.IO) {
        runCatching {
            val token = tokenStore.getSession()?.accessToken
                ?: error("Missing session token")
            val payload = JSONObject().apply {
                put("wallpaperId", wallpaperId)
                if (wallpaperId.startsWith("nw:")) {
                    put("wallpaperImageUrl", wallpaperImageUrl)
                    put("wallpaperTitle", wallpaperTitle)
                }
            }.toString()
            val req = Request.Builder()
                .url(endpoint(baseUrl, conversationId, isPrivate))
                .patch(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Authorization", "Bearer $token")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseAndMergeWallpaper(context, conversationId, raw)
            }
        }
    }
}
