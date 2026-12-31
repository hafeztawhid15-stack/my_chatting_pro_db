package com.mychattingpro.features.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.annotation.DrawableRes
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable unit quaternion for gimbal-lock-free 3D trackball globe rotation
 * in every direction (up, down, left, right, diagonal, and Z-axis twist).
 */
internal data class GlobeQuaternion(
    val w: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    fun normalized(): GlobeQuaternion {
        val len = sqrt(w * w + x * x + y * y + z * z)
        return if (len > 1e-6f) {
            val inv = 1f / len
            GlobeQuaternion(w * inv, x * inv, y * inv, z * inv)
        } else {
            IDENTITY
        }
    }

    operator fun times(other: GlobeQuaternion): GlobeQuaternion = GlobeQuaternion(
        w = w * other.w - x * other.x - y * other.y - z * other.z,
        x = w * other.x + x * other.w + y * other.z - z * other.y,
        y = w * other.y - x * other.z + y * other.w + z * other.x,
        z = w * other.z + x * other.y - y * other.x + z * other.w
    )

    /** Smoothly interpolates toward identity orientation (used when pinning a country). */
    fun slerpTowardIdentity(fraction: Float): GlobeQuaternion {
        val t = fraction.coerceIn(0f, 1f)
        val q = normalized()
        val sign = if (q.w < 0f) -1f else 1f
        val cw = (q.w * sign).coerceIn(-1f, 1f)
        val cx = q.x * sign
        val cy = q.y * sign
        val cz = q.z * sign
        if (cw > 0.9995f) {
            return GlobeQuaternion(
                w = cw + (1f - cw) * t,
                x = cx * (1f - t),
                y = cy * (1f - t),
                z = cz * (1f - t)
            ).normalized()
        }
        val theta = acos(cw)
        val sinTheta = sin(theta)
        val w0 = sin((1f - t) * theta) / sinTheta
        val w1 = sin(t * theta) / sinTheta
        return GlobeQuaternion(
            w = w0 * cw + w1,
            x = w0 * cx,
            y = w0 * cy,
            z = w0 * cz
        ).normalized()
    }

    /**
     * Converts the inverse quaternion (conjugate) to a 3x3 rotation matrix (row-major)
     * so we can sample the Earth texture continuously for any screen pixel on the sphere.
     */
    fun toInverseMatrix(out: FloatArray) {
        val q = normalized()
        val qx = -q.x
        val qy = -q.y
        val qz = -q.z
        val qw = q.w
        val xx = qx * qx
        val yy = qy * qy
        val zz = qz * qz
        val xy = qx * qy
        val xz = qx * qz
        val yz = qy * qz
        val wx = qw * qx
        val wy = qw * qy
        val wz = qw * qz

        out[0] = 1f - 2f * (yy + zz)
        out[1] = 2f * (xy - wz)
        out[2] = 2f * (xz + wy)
        out[3] = 2f * (xy + wz)
        out[4] = 1f - 2f * (xx + zz)
        out[5] = 2f * (yz - wx)
        out[6] = 2f * (xz - wy)
        out[7] = 2f * (yz + wx)
        out[8] = 1f - 2f * (xx + yy)
    }

    companion object {
        val IDENTITY = GlobeQuaternion(1f, 0f, 0f, 0f)

        fun fromAxisAngle(ax: Float, ay: Float, az: Float, angleRad: Float): GlobeQuaternion {
            val len = sqrt(ax * ax + ay * ay + az * az)
            if (len < 1e-6f || kotlin.math.abs(angleRad) < 1e-7f) return IDENTITY
            val inv = 1f / len
            val half = angleRad * 0.5f
            val s = sin(half)
            return GlobeQuaternion(
                w = cos(half),
                x = ax * inv * s,
                y = ay * inv * s,
                z = az * inv * s
            ).normalized()
        }
    }
}

/**
 * Fast, allocation-free 3D spherical Earth renderer using the bundled photorealistic satellite
 * artwork (`img_real_earth_space`). Renders a true seamless circular sphere at 60/120fps with
 * zero flat-disc edge collapse in any direction (up, down, left, right, diagonal, or twist).
 */
internal class EarthSphereRenderer(
    context: Context,
    @DrawableRes drawableResId: Int,
    val outputSize: Int = 160
) {
    private val srcWidth: Int
    private val srcHeight: Int
    private val srcPixels: IntArray
    private val dstPixels = IntArray(outputSize * outputSize)
    private val sphereIndices: IntArray
    private val sphereNx: FloatArray
    private val sphereNy: FloatArray
    private val sphereNz: FloatArray
    private val sphereRimLight: FloatArray
    private val invMatrix = FloatArray(9)

    val bitmap: Bitmap = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)

    init {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeResource(context.resources, drawableResId, opts)
        val scaled = if (decoded != null && (decoded.width > 512 || decoded.height > 512)) {
            Bitmap.createScaledBitmap(decoded, 512, 512, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        if (scaled != null) {
            srcWidth = scaled.width
            srcHeight = scaled.height
            srcPixels = IntArray(srcWidth * srcHeight)
            scaled.getPixels(srcPixels, 0, srcWidth, 0, 0, srcWidth, srcHeight)
            scaled.recycle()
        } else {
            srcWidth = 2
            srcHeight = 2
            srcPixels = intArrayOf(
                Color.rgb(18, 88, 172),
                Color.rgb(34, 130, 95),
                Color.rgb(14, 70, 148),
                Color.rgb(24, 112, 168)
            )
        }

        // Precompute unit sphere coordinates (right-handed: +X right, +Y up, +Z out of screen)
        val maxCount = outputSize * outputSize
        val tmpIdx = IntArray(maxCount)
        val tmpNx = FloatArray(maxCount)
        val tmpNy = FloatArray(maxCount)
        val tmpNz = FloatArray(maxCount)
        val tmpRim = FloatArray(maxCount)
        var count = 0

        val half = (outputSize - 1) * 0.5f
        val invHalf = 1f / half
        for (py in 0 until outputSize) {
            val screenY = (py - half) * invHalf
            for (px in 0 until outputSize) {
                val screenX = (px - half) * invHalf
                val r2 = screenX * screenX + screenY * screenY
                if (r2 <= 1f) {
                    val nz = sqrt((1f - r2).coerceAtLeast(0f))
                    tmpIdx[count] = py * outputSize + px
                    tmpNx[count] = screenX
                    tmpNy[count] = -screenY // +Y up
                    tmpNz[count] = nz
                    // Soft top-left sunlight + crisp subtle atmospheric Fresnel glow along limb
                    val sunDot = (screenX * -0.35f + (-screenY) * 0.35f + nz * 0.87f).coerceIn(0f, 1f)
                    val rim = (1f - nz) * (1f - nz)
                    tmpRim[count] = 0.78f + 0.24f * sunDot + 0.22f * rim
                    count++
                }
            }
        }
        sphereIndices = tmpIdx.copyOf(count)
        sphereNx = tmpNx.copyOf(count)
        sphereNy = tmpNy.copyOf(count)
        sphereNz = tmpNz.copyOf(count)
        sphereRimLight = tmpRim.copyOf(count)
    }

    /**
     * Updates [bitmap] in-place for the current 3D [orientation].
     * Uses C0-continuous spherical wrap so rotating past 90° in ANY direction keeps a
     * full rounded 3D planet with zero flat coin edge and zero seam tears.
     */
    fun render(orientation: GlobeQuaternion): Bitmap {
        orientation.toInverseMatrix(invMatrix)
        val m00 = invMatrix[0]; val m01 = invMatrix[1]; val m02 = invMatrix[2]
        val m10 = invMatrix[3]; val m11 = invMatrix[4]; val m12 = invMatrix[5]
        val m20 = invMatrix[6]; val m21 = invMatrix[7]; val m22 = invMatrix[8]

        // Sample strictly inside the circular Earth disc of img_real_earth_space.jpg
        val texCx = (srcWidth - 1) * 0.5f
        val texCy = (srcHeight - 1) * 0.5f
        val radiusPx = (minOf(srcWidth, srcHeight) * 0.392f)
        val maxX = srcWidth - 1
        val maxY = srcHeight - 1

        val n = sphereIndices.size
        for (i in 0 until n) {
            val nx = sphereNx[i]
            val ny = sphereNy[i]
            val nz = sphereNz[i]

            val rx = m00 * nx + m01 * ny + m02 * nz
            val ry = m10 * nx + m11 * ny + m12 * nz
            val rz = m20 * nx + m21 * ny + m22 * nz

            // Continuous wrap across back hemisphere (rz < 0) with gentle far-side depth shading
            val sx = (texCx + rx * radiusPx).toInt().coerceIn(0, maxX)
            val sy = (texCy - ry * radiusPx).toInt().coerceIn(0, maxY)
            val c = srcPixels[sy * srcWidth + sx]

            // Subtle depth cue on rear hemisphere + soft atmospheric glow on sphere limb
            val sideShade = if (rz >= 0f) {
                0.92f + 0.08f * rz
            } else {
                0.76f + 0.16f * (1f + rz).coerceIn(0f, 1f)
            }
            val light = sphereRimLight[i] * sideShade
            val atmBoost = ((1f - nz) * (1f - nz)) * 42f

            val r = (((c ushr 16) and 0xFF) * light + atmBoost * 0.25f).toInt().coerceIn(0, 255)
            val g = (((c ushr 8) and 0xFF) * light + atmBoost * 0.68f).toInt().coerceIn(0, 255)
            val b = ((c and 0xFF) * light + atmBoost * 1.15f).toInt().coerceIn(0, 255)

            // Smooth anti-aliased outer edge alpha
            val alpha = if (nz < 0.085f) {
                ((nz / 0.085f) * 255f).toInt().coerceIn(0, 255)
            } else {
                255
            }
            dstPixels[sphereIndices[i]] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
        }

        bitmap.setPixels(dstPixels, 0, outputSize, 0, 0, outputSize, outputSize)
        return bitmap
    }

    fun release() {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
