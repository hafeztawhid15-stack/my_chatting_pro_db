package com.mychattingpro.features.calls

import android.content.Context
import android.graphics.Outline
import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Hardware-accelerated TextureView-backed WebRTC VideoSink for floating PiP previews.
 * Unlike SurfaceViewRenderer (which punches a sharp square hole through the window layer),
 * TextureView renders inside the standard View/Compose compositor so rounded corners,
 * borders, alpha blending, and Ring Light overlays clip smoothly on every Android version.
 */
class TextureViewVideoRenderer(
    context: Context,
    private val cornerRadiusDp: Float = 20f
) : TextureView(context), TextureView.SurfaceTextureListener, VideoSink {

    private val eglRenderer = EglRenderer("McpPipTextureRenderer")
    @Volatile
    private var isInitialized = false
    @Volatile
    private var isReleased = false

    init {
        isOpaque = false
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val radiusPx = cornerRadiusDp * view.resources.displayMetrics.density
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
            }
        }
        clipToOutline = true
        surfaceTextureListener = this
    }

    fun init(sharedContext: EglBase.Context) {
        if (isInitialized || isReleased) return
        eglRenderer.init(sharedContext, EglBase.CONFIG_PLAIN, GlRectDrawer())
        isInitialized = true
        val existingTexture = surfaceTexture
        if (isAvailable && existingTexture != null) {
            eglRenderer.createEglSurface(existingTexture)
            updateAspectRatio(width, height)
        }
    }

    fun setMirror(mirror: Boolean) {
        if (isReleased) return
        runCatching { eglRenderer.setMirror(mirror) }
    }

    fun clearImage() {
        if (isReleased) return
        runCatching { eglRenderer.clearImage() }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        surfaceTextureListener = null
        if (isInitialized) {
            runCatching { eglRenderer.release() }
        }
    }

    override fun onFrame(frame: VideoFrame) {
        if (!isInitialized || isReleased) return
        eglRenderer.onFrame(frame)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        invalidateOutline()
        updateAspectRatio(w, h)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (!isInitialized || isReleased) return
        eglRenderer.createEglSurface(surface)
        updateAspectRatio(width, height)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        updateAspectRatio(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        if (isInitialized && !isReleased) {
            val latch = CountDownLatch(1)
            runCatching {
                eglRenderer.releaseEglSurface { latch.countDown() }
                latch.await(150L, TimeUnit.MILLISECONDS)
            }
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun updateAspectRatio(w: Int, h: Int) {
        if (!isInitialized || isReleased || w <= 0 || h <= 0) return
        runCatching {
            eglRenderer.setLayoutAspectRatio(w.toFloat() / h.toFloat())
        }
    }
}
