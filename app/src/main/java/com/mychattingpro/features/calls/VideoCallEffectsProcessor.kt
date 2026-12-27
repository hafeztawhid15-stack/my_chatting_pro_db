package com.mychattingpro.features.calls

import androidx.annotation.StringRes
import com.example.R
import org.webrtc.JavaI420Buffer
import org.webrtc.VideoFrame
import org.webrtc.VideoProcessor
import org.webrtc.VideoSink
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class VideoEffectPreset(
    @StringRes val labelResId: Int,
    val badgeColorHex: Long,
    val defaultGlow: Float
) {
    NONE(R.string.effect_none, 0xFF64748B, 0.0f),
    FACE_GLOW(R.string.effect_face_glow, 0xFFFDE68A, 0.72f),
    SOFT_SKIN(R.string.effect_soft_skin, 0xFFFBCFE8, 0.68f),
    ROSE_BLUSH(R.string.effect_rose_blush, 0xFFF472B6, 0.55f),
    GOLDEN_HOUR(R.string.effect_golden_hour, 0xFFF59E0B, 0.55f),
    COOL_CRISP(R.string.effect_cool_crisp, 0xFF38BDF8, 0.45f),
    NEON_VIBE(R.string.effect_neon_vibe, 0xFFC084FC, 0.45f),
    VINTAGE_FILM(R.string.effect_vintage_film, 0xFFD97706, 0.35f),
    SPARKLE_AURA(R.string.effect_sparkle_aura, 0xFF2DD4BF, 0.60f),
    SUNGLASSES(R.string.effect_sunglasses, 0xFF1E293B, 0.45f),
    HEART_CROWN(R.string.effect_heart_crown, 0xFFEC4899, 0.55f),
    HALO_ANGEL(R.string.effect_halo_angel, 0xFFFACC15, 0.65f)
}

/**
 * Real-time I420 YUV VideoProcessor for WebRTC camera frames.
 * Applies Snapchat-style face glow, skin smoothing, beauty/color grading,
 * and orientation-aware AR overlays to both local preview and remote peer video.
 */
class VideoCallEffectsProcessor : VideoProcessor {

    @Volatile
    private var sink: VideoSink? = null

    @Volatile
    var preset: VideoEffectPreset = VideoEffectPreset.NONE

    @Volatile
    var glowIntensity: Float = 0.0f

    @Volatile
    var lowLightBoost: Boolean = false

    private var scratchY = ByteArray(0)
    private var scratchYCopy = ByteArray(0)
    private var scratchU = ByteArray(0)
    private var scratchV = ByteArray(0)

    fun updateEffect(newPreset: VideoEffectPreset, newGlow: Float) {
        preset = newPreset
        glowIntensity = newGlow.coerceIn(0f, 1f)
    }

    fun updateLowLightBoost(enabled: Boolean) {
        lowLightBoost = enabled
    }

    override fun setSink(sink: VideoSink?) {
        this.sink = sink
    }

    override fun onCapturerStarted(success: Boolean) = Unit

    override fun onCapturerStopped() = Unit

    override fun onFrameCaptured(frame: VideoFrame) {
        val currentSink = sink ?: return
        val activePreset = preset
        val activeGlow = glowIntensity.coerceIn(0f, 1f)
        val activeLowLight = lowLightBoost

        if (activePreset == VideoEffectPreset.NONE && activeGlow <= 0.01f && !activeLowLight) {
            currentSink.onFrame(frame)
            return
        }

        val i420 = runCatching { frame.buffer.toI420() }.getOrNull()
        if (i420 == null) {
            currentSink.onFrame(frame)
            return
        }

        var outBuffer: VideoFrame.I420Buffer? = null
        try {
            val w = i420.width
            val h = i420.height
            val uvW = (w + 1) / 2
            val uvH = (h + 1) / 2
            val ySize = w * h
            val uvSize = uvW * uvH

            if (scratchY.size < ySize) {
                scratchY = ByteArray(ySize)
                scratchYCopy = ByteArray(ySize)
            }
            if (scratchU.size < uvSize) {
                scratchU = ByteArray(uvSize)
                scratchV = ByteArray(uvSize)
            }

            copyPlane(i420.dataY, i420.strideY, scratchY, w, h)
            copyPlane(i420.dataU, i420.strideU, scratchU, uvW, uvH)
            copyPlane(i420.dataV, i420.strideV, scratchV, uvW, uvH)

            VideoEffectYuvEngine.processFrameInPlace(
                y = scratchY,
                yScratch = scratchYCopy,
                u = scratchU,
                v = scratchV,
                width = w,
                height = h,
                rotationDegrees = frame.rotation,
                preset = activePreset,
                glowIntensity = activeGlow,
                timestampNs = frame.timestampNs,
                lowLightBoost = activeLowLight
            )

            outBuffer = JavaI420Buffer.allocate(w, h)
            writePlane(scratchY, w, h, outBuffer.dataY, outBuffer.strideY)
            writePlane(scratchU, uvW, uvH, outBuffer.dataU, outBuffer.strideU)
            writePlane(scratchV, uvW, uvH, outBuffer.dataV, outBuffer.strideV)

            val outFrame = VideoFrame(outBuffer, frame.rotation, frame.timestampNs)
            currentSink.onFrame(outFrame)
            outFrame.release()
        } catch (_: Throwable) {
            outBuffer?.release()
            currentSink.onFrame(frame)
        } finally {
            i420.release()
        }
    }

    private fun copyPlane(src: ByteBuffer, stride: Int, dst: ByteArray, width: Int, height: Int) {
        val dup = src.duplicate()
        if (stride == width) {
            dup.position(0)
            dup.get(dst, 0, width * height)
        } else {
            for (row in 0 until height) {
                dup.position(row * stride)
                dup.get(dst, row * width, width)
            }
        }
    }

    private fun writePlane(src: ByteArray, width: Int, height: Int, dst: ByteBuffer, stride: Int) {
        val dup = dst.duplicate()
        if (stride == width) {
            dup.position(0)
            dup.put(src, 0, width * height)
        } else {
            for (row in 0 until height) {
                dup.position(row * stride)
                dup.put(src, row * width, width)
            }
        }
    }
}

/**
 * Pure Kotlin planar YUV420 transformation engine (fast, zero-allocation, JVM-testable).
 */
object VideoEffectYuvEngine {

    fun processFrameInPlace(
        y: ByteArray,
        yScratch: ByteArray,
        u: ByteArray,
        v: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        preset: VideoEffectPreset,
        glowIntensity: Float,
        timestampNs: Long,
        lowLightBoost: Boolean = false
    ) {
        if (width <= 2 || height <= 2) return
        val yCount = width * height
        val uvW = (width + 1) / 2
        val uvH = (height + 1) / 2
        val glow = glowIntensity.coerceIn(0f, 1f)

        val effectiveSmooth = when (preset) {
            VideoEffectPreset.SOFT_SKIN -> (0.55f + glow * 0.45f).coerceIn(0f, 1f)
            VideoEffectPreset.FACE_GLOW,
            VideoEffectPreset.ROSE_BLUSH,
            VideoEffectPreset.HALO_ANGEL,
            VideoEffectPreset.HEART_CROWN -> (0.35f + glow * 0.50f).coerceIn(0f, 1f)
            VideoEffectPreset.NONE -> glow * 0.65f
            else -> glow * 0.50f
        }

        // Step 1: Fast edge-preserving beauty skin smoothing on Y plane
        if (effectiveSmooth > 0.05f) {
            System.arraycopy(y, 0, yScratch, 0, yCount)
            val mixNum = (effectiveSmooth * 180f).toInt().coerceIn(0, 210)
            val invMix = 256 - mixNum
            for (row in 1 until height - 1) {
                val rowOff = row * width
                val prevOff = rowOff - width
                val nextOff = rowOff + width
                val uvRowOff = (row shr 1) * uvW
                for (col in 1 until width - 1) {
                    val idx = rowOff + col
                    val center = yScratch[idx].toInt() and 0xFF
                    // Only smooth mid-tone/skin-range pixels strongly to keep eyes/hair crisp
                    val uvIdx = uvRowOff + (col shr 1)
                    val uVal = u[uvIdx].toInt() and 0xFF
                    val vVal = v[uvIdx].toInt() and 0xFF
                    val isLikelySkin = center in 45..235 && uVal in 80..136 && vVal in 126..178
                    if (!isLikelySkin && effectiveSmooth < 0.7f) continue

                    val avg = ((yScratch[idx - 1].toInt() and 0xFF) +
                        (yScratch[idx + 1].toInt() and 0xFF) +
                        (yScratch[prevOff + col].toInt() and 0xFF) +
                        (yScratch[nextOff + col].toInt() and 0xFF) +
                        (center shl 2)) shr 3
                    // Preserve sharp edges (eyes, brows, glasses, lips)
                    if (abs(avg - center) < 26) {
                        val lift = if (isLikelySkin) (glow * 14f).toInt() else (glow * 6f).toInt()
                        y[idx] = (((center * invMix + avg * mixNum) shr 8) + lift).coerceIn(0, 255).toByte()
                    }
                }
            }
        }

        // Step 2: Luminance + Face Glow Center Spotlight + Tone Curve
        val liftBase = when (preset) {
            VideoEffectPreset.FACE_GLOW -> (12f + glow * 28f).toInt()
            VideoEffectPreset.HALO_ANGEL -> (14f + glow * 26f).toInt()
            VideoEffectPreset.SOFT_SKIN -> (8f + glow * 20f).toInt()
            VideoEffectPreset.ROSE_BLUSH -> (6f + glow * 16f).toInt()
            VideoEffectPreset.GOLDEN_HOUR -> (6f + glow * 14f).toInt()
            VideoEffectPreset.COOL_CRISP -> (8f + glow * 14f).toInt()
            VideoEffectPreset.SPARKLE_AURA -> (8f + glow * 18f).toInt()
            VideoEffectPreset.VINTAGE_FILM -> -4
            VideoEffectPreset.NEON_VIBE -> 4
            VideoEffectPreset.NONE -> (glow * 22f).toInt()
            else -> (glow * 16f).toInt()
        }

        val cx = width * 0.5f
        val cy = height * 0.5f
        val invRadiusSq = 1f / ((cx * cx + cy * cy).coerceAtLeast(1f))
        val applyPortraitGlow = glow > 0.05f || preset == VideoEffectPreset.FACE_GLOW ||
            preset == VideoEffectPreset.HALO_ANGEL || preset == VideoEffectPreset.VINTAGE_FILM

        if (liftBase != 0 || applyPortraitGlow || preset == VideoEffectPreset.NEON_VIBE || lowLightBoost) {
            for (row in 0 until height) {
                val dy = row - cy
                val dySq = dy * dy
                val rowOff = row * width
                for (col in 0 until width) {
                    val idx = rowOff + col
                    var luma = y[idx].toInt() and 0xFF
                    if (applyPortraitGlow) {
                        val dx = col - cx
                        val distNorm = ((dx * dx + dySq) * invRadiusSq).coerceIn(0f, 1f)
                        val centerFalloff = (1f - distNorm).coerceIn(0f, 1f)
                        if (preset == VideoEffectPreset.VINTAGE_FILM) {
                            luma = (luma + liftBase - (distNorm * 34f).toInt())
                        } else {
                            val faceHalo = (centerFalloff * (10f + glow * 22f)).toInt()
                            luma = luma + liftBase + faceHalo
                        }
                    } else {
                        luma += liftBase
                    }

                    if (lowLightBoost) {
                        val clamped = luma.coerceIn(0, 255)
                        luma = clamped + ((255 - clamped) * 26) / 255 + 6
                    }

                    if (preset == VideoEffectPreset.NEON_VIBE) {
                        luma = 128 + ((luma - 128) * 115 / 100)
                    } else if (preset == VideoEffectPreset.SOFT_SKIN || preset == VideoEffectPreset.FACE_GLOW) {
                        // Gentle shadow lift + highlight softness for radiant look
                        if (luma < 140) {
                            luma += ((140 - luma) * (0.10f + glow * 0.14f)).toInt()
                        }
                    }
                    y[idx] = luma.coerceIn(0, 255).toByte()
                }
            }
        }

        // Step 3: Chrominance / Color Mood Grading on U & V planes
        val uShift: Int
        val vShift: Int
        val chromaGainPct: Int
        when (preset) {
            VideoEffectPreset.NONE -> {
                uShift = 0; vShift = if (glow > 0.2f) 2 else 0; chromaGainPct = 100
            }
            VideoEffectPreset.FACE_GLOW -> {
                uShift = -4; vShift = 6; chromaGainPct = 106
            }
            VideoEffectPreset.SOFT_SKIN -> {
                uShift = -2; vShift = 4; chromaGainPct = 102
            }
            VideoEffectPreset.ROSE_BLUSH -> {
                uShift = 3; vShift = 16; chromaGainPct = 114
            }
            VideoEffectPreset.GOLDEN_HOUR -> {
                uShift = -18; vShift = 18; chromaGainPct = 116
            }
            VideoEffectPreset.COOL_CRISP -> {
                uShift = 16; vShift = -12; chromaGainPct = 106
            }
            VideoEffectPreset.NEON_VIBE -> {
                uShift = 18; vShift = 20; chromaGainPct = 135
            }
            VideoEffectPreset.VINTAGE_FILM -> {
                uShift = -16; vShift = 12; chromaGainPct = 68
            }
            VideoEffectPreset.SPARKLE_AURA -> {
                uShift = 6; vShift = 8; chromaGainPct = 112
            }
            VideoEffectPreset.SUNGLASSES -> {
                uShift = 4; vShift = -2; chromaGainPct = 108
            }
            VideoEffectPreset.HEART_CROWN -> {
                uShift = 2; vShift = 10; chromaGainPct = 110
            }
            VideoEffectPreset.HALO_ANGEL -> {
                uShift = -6; vShift = 7; chromaGainPct = 105
            }
        }

        if (uShift != 0 || vShift != 0 || chromaGainPct != 100) {
            val uvCount = uvW * uvH
            for (i in 0 until uvCount) {
                val su = (u[i].toInt() and 0xFF) - 128
                val sv = (v[i].toInt() and 0xFF) - 128
                val nu = 128 + (su * chromaGainPct / 100) + uShift
                val nv = 128 + (sv * chromaGainPct / 100) + vShift
                u[i] = nu.coerceIn(0, 255).toByte()
                v[i] = nv.coerceIn(0, 255).toByte()
            }
        }

        // Step 4: Orientation-aware Snapchat AR Overlays
        when (preset) {
            VideoEffectPreset.SPARKLE_AURA -> drawSparkleAura(y, u, v, width, height, uvW, rotationDegrees, timestampNs)
            VideoEffectPreset.SUNGLASSES -> drawSunglassesOverlay(y, u, v, width, height, uvW, rotationDegrees)
            VideoEffectPreset.HEART_CROWN -> drawHeartCrownOverlay(y, u, v, width, height, uvW, rotationDegrees, timestampNs)
            VideoEffectPreset.HALO_ANGEL -> drawHaloOverlay(y, u, v, width, height, uvW, rotationDegrees, timestampNs)
            else -> Unit
        }
    }

    private fun portraitToBufferX(px: Float, py: Float, rotation: Int): Float = when (((rotation % 360) + 360) % 360) {
        90 -> py
        180 -> 1f - px
        270 -> 1f - py
        else -> px
    }

    private fun portraitToBufferY(px: Float, py: Float, rotation: Int): Float = when (((rotation % 360) + 360) % 360) {
        90 -> 1f - px
        180 -> 1f - py
        270 -> px
        else -> py
    }

    private fun plotColorDot(
        y: ByteArray,
        u: ByteArray,
        v: ByteArray,
        w: Int,
        h: Int,
        uvW: Int,
        bx: Int,
        by: Int,
        radius: Int,
        targetY: Int,
        targetU: Int,
        targetV: Int,
        alpha: Float
    ) {
        val invAlpha = 1f - alpha
        val rSq = radius * radius
        val minY = (by - radius).coerceAtLeast(0)
        val maxY = (by + radius).coerceAtMost(h - 1)
        val minX = (bx - radius).coerceAtLeast(0)
        val maxX = (bx + radius).coerceAtMost(w - 1)
        for (py in minY..maxY) {
            val dy = py - by
            val rowOff = py * w
            val uvRowOff = (py shr 1) * uvW
            for (px in minX..maxX) {
                val dx = px - bx
                if (dx * dx + dy * dy <= rSq) {
                    val idx = rowOff + px
                    val curY = y[idx].toInt() and 0xFF
                    y[idx] = (curY * invAlpha + targetY * alpha).toInt().coerceIn(0, 255).toByte()
                    if ((py and 1) == 0 && (px and 1) == 0) {
                        val uvIdx = uvRowOff + (px shr 1)
                        val curU = u[uvIdx].toInt() and 0xFF
                        val curV = v[uvIdx].toInt() and 0xFF
                        u[uvIdx] = (curU * invAlpha + targetU * alpha).toInt().coerceIn(0, 255).toByte()
                        v[uvIdx] = (curV * invAlpha + targetV * alpha).toInt().coerceIn(0, 255).toByte()
                    }
                }
            }
        }
    }

    private fun drawSparkleAura(
        y: ByteArray,
        u: ByteArray,
        v: ByteArray,
        w: Int,
        h: Int,
        uvW: Int,
        rotation: Int,
        timestampNs: Long
    ) {
        val phase = ((timestampNs / 120_000_000L) % 360L) * (Math.PI / 180.0)
        val points = arrayOf(
            0.20f to 0.22f,
            0.80f to 0.20f,
            0.14f to 0.45f,
            0.86f to 0.43f,
            0.26f to 0.14f,
            0.74f to 0.14f,
            0.18f to 0.68f,
            0.82f to 0.66f
        )
        val dotR = (minOf(w, h) / 68).coerceAtLeast(3)
        points.forEachIndexed { idx, (px, py) ->
            val twinkle = ((sin(phase + idx * 1.1) + 1.0) * 0.5).toFloat()
            val bx = (portraitToBufferX(px, py, rotation) * (w - 1)).toInt()
            val by = (portraitToBufferY(px, py, rotation) * (h - 1)).toInt()
            plotColorDot(
                y = y, u = u, v = v, w = w, h = h, uvW = uvW,
                bx = bx, by = by,
                radius = dotR + (twinkle * 3f).toInt(),
                targetY = 252, targetU = 112, targetV = 136,
                alpha = 0.45f + twinkle * 0.45f
            )
        }
    }

    private fun drawHaloOverlay(
        y: ByteArray,
        u: ByteArray,
        v: ByteArray,
        w: Int,
        h: Int,
        uvW: Int,
        rotation: Int,
        timestampNs: Long
    ) {
        val bob = (sin((timestampNs / 400_000_000.0)) * 0.012).toFloat()
        val steps = 44
        val dotR = (minOf(w, h) / 72).coerceAtLeast(3)
        for (s in 0 until steps) {
            val angle = (s.toFloat() / steps) * (Math.PI * 2.0)
            val px = 0.50f + (cos(angle) * 0.18f).toFloat()
            val py = 0.20f + bob + (sin(angle) * 0.042f).toFloat()
            val bx = (portraitToBufferX(px, py, rotation) * (w - 1)).toInt()
            val by = (portraitToBufferY(px, py, rotation) * (h - 1)).toInt()
            // Warm golden glowing halo (Y=242, U=62, V=146)
            plotColorDot(y, u, v, w, h, uvW, bx, by, dotR + 2, 238, 72, 145, 0.55f)
            plotColorDot(y, u, v, w, h, uvW, bx, by, dotR, 250, 62, 148, 0.85f)
        }
    }

    private fun drawHeartCrownOverlay(
        y: ByteArray,
        u: ByteArray,
        v: ByteArray,
        w: Int,
        h: Int,
        uvW: Int,
        rotation: Int,
        timestampNs: Long
    ) {
        val bob = (sin(timestampNs / 320_000_000.0) * 0.010).toFloat()
        val centers = listOf(
            0.34f to (0.22f + bob),
            0.42f to (0.19f - bob),
            0.50f to (0.18f + bob),
            0.58f to (0.19f - bob),
            0.66f to (0.22f + bob)
        )
        val unit = (minOf(w, h) / 75).coerceAtLeast(3)
        for ((cxP, cyP) in centers) {
            val offsets = listOf(
                -0.014f to -0.008f,
                0.014f to -0.008f,
                0.0f to 0.010f
            )
            for ((ox, oy) in offsets) {
                val px = cxP + ox
                val py = cyP + oy
                val bx = (portraitToBufferX(px, py, rotation) * (w - 1)).toInt()
                val by = (portraitToBufferY(px, py, rotation) * (h - 1)).toInt()
                // Vibrant Snapchat pink/rose heart (Y=145, U=135, V=218)
                plotColorDot(y, u, v, w, h, uvW, bx, by, unit + 2, 152, 134, 214, 0.88f)
            }
        }
    }

    private fun drawSunglassesOverlay(
        y: ByteArray,
        u: ByteArray,
        v: ByteArray,
        w: Int,
        h: Int,
        uvW: Int,
        rotation: Int
    ) {
        val lensWidth = 0.145f
        val lensHeight = 0.062f
        val eyeY = 0.43f
        val leftEyeX = 0.39f
        val rightEyeX = 0.61f

        val step = 1f / (minOf(w, h).coerceAtLeast(180)).toFloat() * 1.4f
        // Draw bridge
        var bxP = 0.46f
        while (bxP <= 0.54f) {
            val bx = (portraitToBufferX(bxP, eyeY - 0.015f, rotation) * (w - 1)).toInt()
            val by = (portraitToBufferY(bxP, eyeY - 0.015f, rotation) * (h - 1)).toInt()
            plotColorDot(y, u, v, w, h, uvW, bx, by, 3, 28, 128, 128, 0.92f)
            bxP += step
        }

        fun drawLens(centerX: Float) {
            var py = eyeY - lensHeight * 0.5f
            while (py <= eyeY + lensHeight * 0.5f) {
                val dyNorm = (py - eyeY) / (lensHeight * 0.5f)
                var px = centerX - lensWidth * 0.5f
                while (px <= centerX + lensWidth * 0.5f) {
                    val dxNorm = (px - centerX) / (lensWidth * 0.5f)
                    if (dxNorm * dxNorm * 0.8f + dyNorm * dyNorm <= 1.05f) {
                        val bx = (portraitToBufferX(px, py, rotation) * (w - 1)).toInt()
                        val by = (portraitToBufferY(px, py, rotation) * (h - 1)).toInt()
                        val isGlint = abs(dxNorm + dyNorm + 0.55f) < 0.18f
                        if (isGlint) {
                            plotColorDot(y, u, v, w, h, uvW, bx, by, 2, 185, 148, 118, 0.72f)
                        } else {
                            plotColorDot(y, u, v, w, h, uvW, bx, by, 2, 26, 134, 126, 0.86f)
                        }
                    }
                    px += step
                }
                py += step
            }
        }
        drawLens(leftEyeX)
        drawLens(rightEyeX)
    }
}
