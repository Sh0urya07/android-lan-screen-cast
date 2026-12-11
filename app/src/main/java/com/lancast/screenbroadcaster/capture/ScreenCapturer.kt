package com.lancast.screenbroadcaster.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import com.lancast.screenbroadcaster.model.BroadcastConfig
import com.lancast.screenbroadcaster.model.StreamImageFormat
import com.lancast.screenbroadcaster.network.FrameBroadcaster
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures the Android display via [MediaProjection] + [VirtualDisplay] + [ImageReader],
 * compresses frames to JPEG at the configured FPS/scale, and publishes them to [FrameBroadcaster].
 */
class ScreenCapturer(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val config: BroadcastConfig,
    private val broadcaster: FrameBroadcaster,
    private val hasActiveViewers: () -> Boolean,
    private val onDimensionsChanged: (Int, Int) -> Unit,
    private val onFpsUpdated: (Int) -> Unit
) {

    private data class CaptureMetrics(
        val width: Int,
        val height: Int,
        val densityDpi: Int
    )

    private val running = AtomicBoolean(false)
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var displayManager: DisplayManager? = null

    private var currentWidth = 0
    private var currentHeight = 0
    private var currentDensity = 0

    private var lastFrameTimeMs = 0L
    private var fpsWindowStartMs = 0L
    private var fpsFrameCount = 0
    private var hasPublishedFirstFrame = false

    private var reusableBitmap: Bitmap? = null
    private val jpegBuffer = ByteArrayOutputStream(128 * 1024)

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (running.get()) {
                handler?.post { resizeIfNeeded() }
            }
        }
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return

        val thread = HandlerThread("LanScreenCapture").apply { start() }
        handlerThread = thread
        val captureHandler = Handler(thread.looper)
        handler = captureHandler

        val metrics = computeCaptureMetrics()
        currentWidth = metrics.width
        currentHeight = metrics.height
        currentDensity = metrics.densityDpi
        onDimensionsChanged(currentWidth, currentHeight)

        val reader = createImageReader(currentWidth, currentHeight, captureHandler)
        imageReader = reader

        virtualDisplay = mediaProjection.createVirtualDisplay(
            "LanScreenCastDisplay",
            currentWidth,
            currentHeight,
            currentDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler
        )

        displayManager = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)?.also {
            it.registerDisplayListener(displayListener, captureHandler)
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return

        displayManager?.unregisterDisplayListener(displayListener)
        displayManager = null

        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        reusableBitmap?.recycle()
        reusableBitmap = null

        handlerThread?.quitSafely()
        handlerThread = null
        handler = null
        onFpsUpdated(0)
    }

    private fun createImageReader(width: Int, height: Int, captureHandler: Handler): ImageReader {
        return ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ reader ->
                if (running.get()) {
                    processNextImage(reader)
                }
            }, captureHandler)
        }
    }

    private fun resizeIfNeeded() {
        if (!running.get()) return
        val metrics = computeCaptureMetrics()
        if (metrics.width == currentWidth && metrics.height == currentHeight) return

        currentWidth = metrics.width
        currentHeight = metrics.height
        currentDensity = metrics.densityDpi
        onDimensionsChanged(currentWidth, currentHeight)

        val captureHandler = handler ?: return
        val oldReader = imageReader
        val newReader = createImageReader(currentWidth, currentHeight, captureHandler)
        imageReader = newReader
        virtualDisplay?.resize(currentWidth, currentHeight, currentDensity)
        virtualDisplay?.surface = newReader.surface
        oldReader?.close()
    }

    private fun processNextImage(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            val nowMs = SystemClock.elapsedRealtime()
            val minIntervalMs = 1000L / config.sanitizedFps
            if (hasPublishedFirstFrame && (nowMs - lastFrameTimeMs) < minIntervalMs) {
                return
            }
            if (hasPublishedFirstFrame && !hasActiveViewers()) {
                return
            }

            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            if (pixelStride <= 0) return

            val width = image.width
            val height = image.height
            val rowPadding = rowStride - pixelStride * width
            val paddedWidth = width + rowPadding / pixelStride

            val bitmap = obtainBitmap(paddedWidth, height)
            bitmap.copyPixelsFromBuffer(buffer)

            val outputBitmap = if (paddedWidth != width) {
                Bitmap.createBitmap(bitmap, 0, 0, width, height)
            } else {
                bitmap
            }

            jpegBuffer.reset()
            val compressFormat = when (config.imageFormat) {
                StreamImageFormat.PNG -> Bitmap.CompressFormat.PNG
                StreamImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
            }
            outputBitmap.compress(compressFormat, config.sanitizedQuality, jpegBuffer)
            if (outputBitmap !== bitmap) {
                outputBitmap.recycle()
            }

            broadcaster.publish(
                jpegBytes = jpegBuffer.toByteArray(),
                width = width,
                height = height,
                mimeType = config.imageFormat.mimeType
            )
            hasPublishedFirstFrame = true
            lastFrameTimeMs = nowMs

            if (fpsWindowStartMs == 0L) {
                fpsWindowStartMs = nowMs
            }
            fpsFrameCount += 1
            val elapsed = nowMs - fpsWindowStartMs
            if (elapsed >= 1000L) {
                val measuredFps = ((fpsFrameCount * 1000L) / elapsed).toInt()
                onFpsUpdated(measuredFps)
                fpsWindowStartMs = nowMs
                fpsFrameCount = 0
            }
        } catch (_: Exception) {
            // Drop malformed frame during rotation or teardown.
        } finally {
            image.close()
        }
    }

    private fun obtainBitmap(width: Int, height: Int): Bitmap {
        val existing = reusableBitmap
        if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
            return existing
        }
        existing?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            reusableBitmap = it
        }
    }

    @Suppress("DEPRECATION")
    private fun computeCaptureMetrics(): CaptureMetrics {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val rawWidth: Int
        val rawHeight: Int
        val densityDpi: Int

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            rawWidth = bounds.width()
            rawHeight = bounds.height()
            densityDpi = context.resources.configuration.densityDpi
        } else {
            val metrics = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(metrics)
            rawWidth = metrics.widthPixels
            rawHeight = metrics.heightPixels
            densityDpi = metrics.densityDpi
        }

        val scale = config.sanitizedScale
        val scaledWidth = makeEven((rawWidth * scale).toInt()).coerceAtLeast(2)
        val scaledHeight = makeEven((rawHeight * scale).toInt()).coerceAtLeast(2)
        return CaptureMetrics(scaledWidth, scaledHeight, densityDpi)
    }

    private fun makeEven(value: Int): Int = if (value % 2 == 0) value else value - 1
}
