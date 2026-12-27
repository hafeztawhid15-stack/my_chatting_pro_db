package com.mychattingpro.features.ai

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.YuvImage
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Size
import android.view.Display
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private data class CachedCameraFrame(
    val nv21: ByteArray,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val mirrorHorizontal: Boolean,
    val capturedAtElapsedMs: Long
)

class GtsacmCameraController {
    @Volatile
    internal var textureView: TextureView? = null

    @Volatile
    private var latestFrame: CachedCameraFrame? = null

    @Volatile
    private var sensorOrientation: Int = 90

    @Volatile
    private var isFrontCameraActive: Boolean = true

    @Volatile
    private var appContext: Context? = null

    private val lastFrameCopyMs = AtomicLong(0L)

    internal fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    internal fun updateCameraMetadata(sensorOrientationDeg: Int, isFront: Boolean) {
        sensorOrientation = sensorOrientationDeg
        isFrontCameraActive = isFront
    }

    internal fun clearFrames() {
        latestFrame = null
        lastFrameCopyMs.set(0L)
    }

    internal fun onYuvImageAvailable(image: Image) {
        val now = SystemClock.elapsedRealtime()
        // Throttle full YUV buffer copies so preview stays smooth and GC stays quiet.
        if (latestFrame != null && now - lastFrameCopyMs.get() < FRAME_SAMPLE_INTERVAL_MS) {
            return
        }
        val nv21 = yuv420ToNv21(image) ?: return
        val rotation = computeFrameRotationDegrees(
            sensorOrientation = sensorOrientation,
            displayRotation = currentDisplayRotation(appContext),
            isFrontCamera = isFrontCameraActive
        )
        latestFrame = CachedCameraFrame(
            nv21 = nv21,
            width = image.width,
            height = image.height,
            rotationDegrees = rotation,
            mirrorHorizontal = isFrontCameraActive,
            capturedAtElapsedMs = now
        )
        lastFrameCopyMs.set(now)
    }

    suspend fun captureFrameBase64(maxDim: Int = 768, quality: Int = 78): String? {
        // 1) Prefer the live ImageReader buffer — works even when TextureView.getBitmap() fails or returns black.
        val cached = latestFrame
        if (cached != null && SystemClock.elapsedRealtime() - cached.capturedAtElapsedMs <= MAX_FRAME_AGE_MS) {
            val encodedFromBuffer = withContext(Dispatchers.Default) {
                encodeCachedFrame(cached, maxDim = maxDim, quality = quality)
            }
            if (!encodedFromBuffer.isNullOrBlank()) {
                return encodedFromBuffer
            }
        }

        // 2) Fallback to TextureView bitmap snapshot (checked to avoid completely black frames).
        val bitmap = withContext(Dispatchers.Main.immediate) {
            val tv = textureView ?: return@withContext null
            if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return@withContext null
            val longest = max(tv.width, tv.height).toFloat()
            val scale = if (longest > maxDim) maxDim / longest else 1f
            val targetW = max(1, (tv.width * scale).roundToInt())
            val targetH = max(1, (tv.height * scale).roundToInt())
            runCatching { tv.getBitmap(targetW, targetH) }.getOrNull()
        } ?: return null

        return withContext(Dispatchers.Default) {
            runCatching {
                if (isBitmapCompletelyBlank(bitmap)) {
                    null
                } else {
                    GtsacmAiMediaHelper.bitmapToJpegBase64(bitmap, maxDim = maxDim, quality = quality)
                }
            }.also {
                runCatching { bitmap.recycle() }
            }.getOrNull()
        }
    }

    private fun encodeCachedFrame(frame: CachedCameraFrame, maxDim: Int, quality: Int): String? {
        return runCatching {
            val yuvImage = YuvImage(frame.nv21, ImageFormat.NV21, frame.width, frame.height, null)
            val rawOut = ByteArrayOutputStream()
            val ok = yuvImage.compressToJpeg(Rect(0, 0, frame.width, frame.height), 86, rawOut)
            if (!ok) return@runCatching null
            val jpegBytes = rawOut.toByteArray()
            val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return@runCatching null

            val transformed = try {
                if (frame.rotationDegrees != 0 || frame.mirrorHorizontal) {
                    val matrix = Matrix().apply {
                        if (frame.rotationDegrees != 0) {
                            postRotate(frame.rotationDegrees.toFloat())
                        }
                        if (frame.mirrorHorizontal) {
                            postScale(-1f, 1f)
                        }
                    }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                } else {
                    decoded
                }
            } catch (_: Throwable) {
                decoded
            }
            if (transformed !== decoded) {
                runCatching { decoded.recycle() }
            }

            try {
                if (isBitmapCompletelyBlank(transformed)) {
                    null
                } else {
                    GtsacmAiMediaHelper.bitmapToJpegBase64(transformed, maxDim = maxDim, quality = quality)
                }
            } finally {
                runCatching { transformed.recycle() }
            }
        }.getOrNull()
    }

    companion object {
        private const val FRAME_SAMPLE_INTERVAL_MS = 400L
        private const val MAX_FRAME_AGE_MS = 3_500L

        internal fun currentDisplayRotation(context: Context?): Int {
            val displayManager = context?.getSystemService(DisplayManager::class.java)
            return displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        }

        internal fun displayRotationDegrees(surfaceRotation: Int): Int = when (surfaceRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }

        internal fun computeFrameRotationDegrees(
            sensorOrientation: Int,
            displayRotation: Int,
            isFrontCamera: Boolean
        ): Int {
            val deviceDeg = displayRotationDegrees(displayRotation)
            return if (isFrontCamera) {
                (sensorOrientation + deviceDeg) % 360
            } else {
                (sensorOrientation - deviceDeg + 360) % 360
            }
        }

        private fun isBitmapCompletelyBlank(bitmap: Bitmap): Boolean {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return true
            val stepX = max(1, w / 8)
            val stepY = max(1, h / 8)
            var brightOrVariedSamples = 0
            var totalSamples = 0
            var firstPixel: Int? = null
            var hasVariation = false
            var y = stepY / 2
            while (y < h) {
                var x = stepX / 2
                while (x < w) {
                    val pixel = bitmap.getPixel(x, y)
                    if (firstPixel == null) {
                        firstPixel = pixel
                    } else if (pixel != firstPixel) {
                        hasVariation = true
                    }
                    val a = (pixel ushr 24) and 0xFF
                    val r = (pixel ushr 16) and 0xFF
                    val g = (pixel ushr 8) and 0xFF
                    val b = pixel and 0xFF
                    if (a > 10 && (r + g + b) > 12) {
                        brightOrVariedSamples++
                    }
                    totalSamples++
                    x += stepX
                }
                y += stepY
            }
            if (totalSamples == 0) return true
            // Treat fully transparent/pitch-black solid frames as blank; allow dim low-light scenes with real variation.
            return brightOrVariedSamples == 0 && !hasVariation
        }

        private fun yuv420ToNv21(image: Image): ByteArray? {
            return runCatching {
                val width = image.width
                val height = image.height
                val ySize = width * height
                val uvSize = width * height / 2
                val nv21 = ByteArray(ySize + uvSize)

                val yPlane = image.planes[0]
                val uPlane = image.planes[1]
                val vPlane = image.planes[2]

                val yBuffer = yPlane.buffer
                val yRowStride = yPlane.rowStride
                val yPixelStride = yPlane.pixelStride
                var pos = 0
                if (yPixelStride == 1 && yRowStride == width) {
                    yBuffer.position(0)
                    yBuffer.get(nv21, 0, ySize)
                    pos = ySize
                } else {
                    for (row in 0 until height) {
                        val rowStart = row * yRowStride
                        for (col in 0 until width) {
                            nv21[pos++] = yBuffer.get(rowStart + col * yPixelStride)
                        }
                    }
                }

                val chromaHeight = height / 2
                val chromaWidth = width / 2
                val vBuffer = vPlane.buffer
                val uBuffer = uPlane.buffer
                val vRowStride = vPlane.rowStride
                val uRowStride = uPlane.rowStride
                val vPixelStride = vPlane.pixelStride
                val uPixelStride = uPlane.pixelStride

                for (row in 0 until chromaHeight) {
                    val vRowStart = row * vRowStride
                    val uRowStart = row * uRowStride
                    for (col in 0 until chromaWidth) {
                        nv21[pos++] = vBuffer.get(vRowStart + col * vPixelStride)
                        nv21[pos++] = uBuffer.get(uRowStart + col * uPixelStride)
                    }
                }
                nv21
            }.getOrNull()
        }
    }
}

private fun applyTextureTransform(
    textureView: TextureView?,
    previewSize: Size,
    displayRotation: Int
) {
    val tv = textureView ?: return
    val viewW = tv.width.toFloat()
    val viewH = tv.height.toFloat()
    if (viewW <= 0f || viewH <= 0f) return

    val matrix = Matrix()
    val centerX = viewW / 2f
    val centerY = viewH / 2f

    if (displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270) {
        val bufferW = previewSize.width.toFloat()
        val bufferH = previewSize.height.toFloat()
        val scale = maxOf(viewH / bufferH, viewW / bufferW)
        matrix.setScale(scale * bufferW / viewW, scale * bufferH / viewH, centerX, centerY)
        val degrees = if (displayRotation == Surface.ROTATION_90) 270f else 90f
        matrix.postRotate(degrees, centerX, centerY)
    } else {
        val scaleX = previewSize.height.toFloat() / viewW
        val scaleY = previewSize.width.toFloat() / viewH
        val scale = maxOf(scaleX, scaleY)
        matrix.setScale(scale / scaleX, scale / scaleY, centerX, centerY)
        if (displayRotation == Surface.ROTATION_180) {
            matrix.postRotate(180f, centerX, centerY)
        }
    }
    tv.setTransform(matrix)
}

@SuppressLint("MissingPermission")
@Composable
fun GtsacmCameraPreview(
    controller: GtsacmCameraController,
    useFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    controller.attachContext(context)

    var availableTexture by remember { mutableStateOf<SurfaceTexture?>(null) }
    var viewSize by remember { mutableStateOf(Size(0, 0)) }
    var selectedPreviewSize by remember { mutableStateOf(Size(1280, 720)) }
    var cameraDevice by remember { mutableStateOf<CameraDevice?>(null) }
    var captureSession by remember { mutableStateOf<CameraCaptureSession?>(null) }
    var imageReader by remember { mutableStateOf<ImageReader?>(null) }
    val sessionToken = remember { AtomicInteger(0) }

    val cameraThread = remember {
        HandlerThread("gtsacm_ai_camera").apply { start() }
    }
    val cameraHandler = remember(cameraThread) { Handler(cameraThread.looper) }

    fun closeCamera() {
        sessionToken.incrementAndGet()
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
        controller.clearFrames()
    }

    DisposableEffect(Unit) {
        onDispose {
            closeCamera()
            controller.textureView = null
            runCatching { cameraThread.quitSafely() }
        }
    }

    // Recompute transform on layout resize without tearing down and reopening the camera.
    LaunchedEffect(viewSize, selectedPreviewSize) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            applyTextureTransform(
                textureView = controller.textureView,
                previewSize = selectedPreviewSize,
                displayRotation = GtsacmCameraController.currentDisplayRotation(context)
            )
        }
    }

    LaunchedEffect(availableTexture, useFrontCamera) {
        val surfaceTexture = availableTexture ?: return@LaunchedEffect
        closeCamera()
        val activeToken = sessionToken.incrementAndGet()

        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@LaunchedEffect
        val targetLens = if (useFrontCamera) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val cameraId = runCatching {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetLens
            } ?: manager.cameraIdList.firstOrNull()
        }.getOrNull() ?: return@LaunchedEffect

        val characteristics = runCatching { manager.getCameraCharacteristics(cameraId) }.getOrNull()
        val actualFacing = characteristics?.get(CameraCharacteristics.LENS_FACING)
        val isFrontActual = actualFacing == CameraCharacteristics.LENS_FACING_FRONT
        val sensorOrientation = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        controller.updateCameraMetadata(sensorOrientationDeg = sensorOrientation, isFront = isFrontActual)

        val streamMap = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val previewSize = streamMap?.getOutputSizes(SurfaceTexture::class.java)
            ?.minByOrNull { size -> abs((size.width * size.height) - (1280 * 720)) }
            ?: Size(1280, 720)
        selectedPreviewSize = previewSize

        val analysisSize = streamMap?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.filter { it.width <= 1280 && it.height <= 960 }
            ?.minByOrNull { size -> abs((size.width * size.height) - (640 * 480)) }
            ?: Size(640, 480)

        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        applyTextureTransform(
            textureView = controller.textureView,
            previewSize = previewSize,
            displayRotation = GtsacmCameraController.currentDisplayRotation(context)
        )

        val previewSurface = Surface(surfaceTexture)
        val reader = runCatching {
            ImageReader.newInstance(analysisSize.width, analysisSize.height, ImageFormat.YUV_420_888, 2).apply {
                setOnImageAvailableListener({ r ->
                    val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    try {
                        if (sessionToken.get() == activeToken) {
                            controller.onYuvImageAvailable(img)
                        }
                    } finally {
                        runCatching { img.close() }
                    }
                }, cameraHandler)
            }
        }.getOrNull()
        imageReader = reader

        fun startSession(device: CameraDevice, surfaces: List<Surface>, includeReader: Boolean) {
            if (sessionToken.get() != activeToken) {
                runCatching { device.close() }
                return
            }
            val requestBuilder = runCatching {
                device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(previewSurface)
                    if (includeReader && reader != null) {
                        addTarget(reader.surface)
                    }
                    set(
                        CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    )
                    set(
                        CaptureRequest.CONTROL_AE_MODE,
                        CaptureRequest.CONTROL_AE_MODE_ON
                    )
                }
            }.getOrNull() ?: return

            @Suppress("DEPRECATION")
            runCatching {
                device.createCaptureSession(
                    surfaces,
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            if (sessionToken.get() != activeToken) {
                                runCatching { session.close() }
                                return
                            }
                            captureSession = session
                            runCatching {
                                session.setRepeatingRequest(requestBuilder.build(), null, cameraHandler)
                            }
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            // Some legacy hardware refuses 2 repeating surfaces; gracefully fall back to preview-only.
                            if (includeReader && sessionToken.get() == activeToken) {
                                startSession(device, listOf(previewSurface), includeReader = false)
                            }
                        }
                    },
                    cameraHandler
                )
            }
        }

        runCatching {
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        if (sessionToken.get() != activeToken) {
                            runCatching { device.close() }
                            return
                        }
                        cameraDevice = device
                        val targets = if (reader != null) {
                            listOf(previewSurface, reader.surface)
                        } else {
                            listOf(previewSurface)
                        }
                        startSession(device, targets, includeReader = reader != null)
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        runCatching { device.close() }
                        if (cameraDevice === device) cameraDevice = null
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        runCatching { device.close() }
                        if (cameraDevice === device) cameraDevice = null
                    }
                },
                cameraHandler
            )
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                controller.textureView = this
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        viewSize = Size(width, height)
                        availableTexture = surface
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        viewSize = Size(width, height)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        availableTexture = null
                        closeCamera()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                }
            }
        },
        modifier = modifier
    )
}
