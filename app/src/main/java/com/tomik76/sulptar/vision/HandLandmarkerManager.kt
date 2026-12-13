package com.tomik76.sulptar.vision

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

class HandLandmarkerManager(
    private val onHandResult: (landmarks21: List<FloatArray>?, rotationDegrees: Int) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private val isProcessing = AtomicBoolean(false)

    @Volatile
    private var lastDispatchedRotation = 90
    private var lastTimestampMs = 0L

    private var argbPixels = IntArray(0)
    private val pingPongBitmaps = arrayOfNulls<Bitmap>(2)
    private var bitmapWidth = 0
    private var bitmapHeight = 0
    private var pingPongIdx = 0

    fun initialize(context: Context) {
        if (handLandmarker != null) return

        handLandmarker = buildLandmarker(context, Delegate.GPU)
            ?: buildLandmarker(context, Delegate.CPU)
    }

    private fun buildLandmarker(context: Context, delegate: Delegate): HandLandmarker? {
        return try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET_PATH)
                .setDelegate(delegate)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { result: HandLandmarkerResult, _ ->
                    try {
                        val landmarks = result.landmarks()
                        if (landmarks.isEmpty()) {
                            onHandResult(null, lastDispatchedRotation)
                        } else {
                            val hand = landmarks[0].map { lm ->
                                floatArrayOf(lm.x(), lm.y(), lm.z())
                            }
                            onHandResult(hand, lastDispatchedRotation)
                        }
                    } finally {
                        isProcessing.set(false)
                    }
                }
                .setErrorListener { error ->
                    Log.w(TAG, "MediaPipe HandLandmarker error: ${error.message}")
                    isProcessing.set(false)
                }
                .build()

            HandLandmarker.createFromOptions(context, options)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to init HandLandmarker with delegate=$delegate: ${t.message}")
            null
        }
    }

    fun canAcceptFrame(): Boolean {
        return handLandmarker != null && !isProcessing.get()
    }

    fun detectAsync(image: Image, timestampMs: Long, rotationDegrees: Int) {
        val landmarker = handLandmarker
        if (landmarker == null || !isProcessing.compareAndSet(false, true)) {
            image.close()
            return
        }

        try {
            val normalizedRot = ((rotationDegrees % 360) + 360) % 360
            val step = if (image.width >= 960) 2 else 1
            val srcW = image.width / step
            val srcH = image.height / step
            if (srcW <= 0 || srcH <= 0) {
                isProcessing.set(false)
                return
            }

            // Pre-rotate into upright display orientation so MediaPipe sees exact screen orientation
            val outW = if (normalizedRot == 90 || normalizedRot == 270) srcH else srcW
            val outH = if (normalizedRot == 90 || normalizedRot == 270) srcW else srcH

            ensureBuffers(outW, outH)
            yuv420ToUprightArgb(image, srcW, srcH, outW, outH, step, normalizedRot, argbPixels)

            pingPongIdx = (pingPongIdx + 1) and 1
            val bmp = pingPongBitmaps[pingPongIdx]!!
            bmp.setPixels(argbPixels, 0, outW, 0, 0, outW, outH)

            val mpImage = BitmapImageBuilder(bmp).build()
            val imageOptions = ImageProcessingOptions.builder()
                .setRotationDegrees(0)
                .build()

            val safeTimestamp = max(timestampMs, lastTimestampMs + 1L)
            lastTimestampMs = safeTimestamp
            lastDispatchedRotation = normalizedRot

            landmarker.detectAsync(mpImage, imageOptions, safeTimestamp)
        } catch (t: Throwable) {
            Log.w(TAG, "detectAsync failed: ${t.message}")
            isProcessing.set(false)
        } finally {
            image.close()
        }
    }

    fun close() {
        runCatching { handLandmarker?.close() }
        handLandmarker = null
        isProcessing.set(false)
        for (i in pingPongBitmaps.indices) {
            pingPongBitmaps[i]?.recycle()
            pingPongBitmaps[i] = null
        }
        argbPixels = IntArray(0)
        bitmapWidth = 0
        bitmapHeight = 0
    }

    private fun ensureBuffers(width: Int, height: Int) {
        val count = width * height
        if (argbPixels.size != count) {
            argbPixels = IntArray(count)
        }
        if (bitmapWidth != width || bitmapHeight != height || pingPongBitmaps[0] == null) {
            for (i in pingPongBitmaps.indices) {
                pingPongBitmaps[i]?.recycle()
                pingPongBitmaps[i] = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            }
            bitmapWidth = width
            bitmapHeight = height
        }
    }

    private fun yuv420ToUprightArgb(
        image: Image,
        srcW: Int,
        srcH: Int,
        outW: Int,
        outH: Int,
        step: Int,
        rotationDegrees: Int,
        outPixels: IntArray
    ) {
        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()
        if (yLimit <= 0 || uLimit <= 0 || vLimit <= 0) return

        var outIdx = 0
        for (dstY in 0 until outH) {
            for (dstX in 0 until outW) {
                val sx: Int
                val sy: Int
                when (rotationDegrees) {
                    90 -> {
                        sx = dstY
                        sy = (srcH - 1) - dstX
                    }
                    180 -> {
                        sx = (srcW - 1) - dstX
                        sy = (srcH - 1) - dstY
                    }
                    270 -> {
                        sx = (srcW - 1) - dstY
                        sy = dstX
                    }
                    else -> {
                        sx = dstX
                        sy = dstY
                    }
                }

                val rawX = sx * step
                val rawY = sy * step
                val yIdx = (rawY * yRowStride + rawX * yPixelStride).coerceIn(0, yLimit - 1)
                val uvRow = rawY shr 1
                val uvCol = rawX shr 1
                val uIdx = (uvRow * uRowStride + uvCol * uPixelStride).coerceIn(0, uLimit - 1)
                val vIdx = (uvRow * vRowStride + uvCol * vPixelStride).coerceIn(0, vLimit - 1)

                val yVal = yBuf.get(yIdx).toInt() and 0xFF
                val uVal = (uBuf.get(uIdx).toInt() and 0xFF) - 128
                val vVal = (vBuf.get(vIdx).toInt() and 0xFF) - 128

                val r = (yVal + ((1436 * vVal) shr 10)).coerceIn(0, 255)
                val g = (yVal - ((354 * uVal + 732 * vVal) shr 10)).coerceIn(0, 255)
                val b = (yVal + ((1815 * uVal) shr 10)).coerceIn(0, 255)

                outPixels[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    companion object {
        private const val TAG = "HandLandmarkerManager"
        private const val MODEL_ASSET_PATH = "hand_landmarker.task"
    }
}
