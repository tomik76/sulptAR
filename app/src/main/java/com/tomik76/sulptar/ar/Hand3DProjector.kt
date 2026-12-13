package com.tomik76.sulptar.ar

import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import com.tomik76.sulptar.model.Hand3DPose
import com.tomik76.sulptar.model.HandGesture
import com.tomik76.sulptar.vision.GestureClassifier
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

class Hand3DProjector {
    private var smoothedWorld: FloatArray? = null
    private var smoothedDepthMeters: Float? = null
    private var missedFrames = 0

    fun reset() {
        smoothedWorld = null
        smoothedDepthMeters = null
        missedFrames = 0
    }

    fun project(
        landmarks21: List<FloatArray>?,
        gesture: HandGesture,
        confidence: Float,
        frame: Frame?,
        rotationDegrees: Int = 90
    ): Hand3DPose {
        if (landmarks21 == null || landmarks21.size < 21 || frame == null ||
            frame.camera.trackingState != TrackingState.TRACKING
        ) {
            missedFrames++
            if (missedFrames > MAX_MISSED_FRAMES) {
                reset()
                return Hand3DPose(
                    indexTipWorld = null,
                    pinchDistanceNormalized = 1.0f,
                    gesture = HandGesture.NONE,
                    confidence = 0.0f
                )
            }
            return Hand3DPose(
                indexTipWorld = smoothedWorld?.clone(),
                pinchDistanceNormalized = 1.0f,
                gesture = if (missedFrames <= 2) HandGesture.OPEN_PALM else HandGesture.NONE,
                confidence = 0.0f
            )
        }

        missedFrames = 0

        val wristRaw = unrotateToRawNormalized(landmarks21[0], rotationDegrees)
        val indexMcpRaw = unrotateToRawNormalized(landmarks21[5], rotationDegrees)
        val indexTipRaw = unrotateToRawNormalized(landmarks21[8], rotationDegrees)
        val middleMcpRaw = unrotateToRawNormalized(landmarks21[9], rotationDegrees)
        val pinkyMcpRaw = unrotateToRawNormalized(landmarks21[17], rotationDegrees)

        val intrinsics = frame.camera.imageIntrinsics
        val dims = intrinsics.imageDimensions
        val imgW = dims[0].toFloat().coerceAtLeast(1f)
        val imgH = dims[1].toFloat().coerceAtLeast(1f)
        val fx = intrinsics.focalLength[0].coerceAtLeast(1f)
        val fy = intrinsics.focalLength[1].coerceAtLeast(1f)
        val cx = intrinsics.principalPoint[0]
        val cy = intrinsics.principalPoint[1]

        // 1. Estimate hand distance from known adult palm dimensions (~9.5cm height / ~8cm width)
        val palmHeightPx = hypot((wristRaw[0] - middleMcpRaw[0]) * imgW, (wristRaw[1] - middleMcpRaw[1]) * imgH)
        val palmWidthPx = hypot((indexMcpRaw[0] - pinkyMcpRaw[0]) * imgW, (indexMcpRaw[1] - pinkyMcpRaw[1]) * imgH)
        val scalePxPerMeter = max(palmHeightPx / PALM_HEIGHT_METERS, palmWidthPx / PALM_WIDTH_METERS)
        val fAvg = (fx + fy) * 0.5f
        val zPalm = if (scalePxPerMeter > 12f) {
            (fAvg / scalePxPerMeter).coerceIn(MIN_HAND_DEPTH_M, MAX_HAND_DEPTH_M)
        } else {
            DEFAULT_HAND_DEPTH_M
        }

        // 2. Refine with ARCore Depth API if available and consistent with palm scale
        val zArDepth = sampleArDepthMeters(frame, indexTipRaw[0], indexTipRaw[1])
        val rawZ = if (zArDepth != null && abs(zArDepth - zPalm) < 0.30f) {
            0.65f * zArDepth + 0.35f * zPalm
        } else {
            zPalm
        }

        val zSmoothed = smoothedDepthMeters?.let { prevZ ->
            prevZ + DEPTH_EMA_ALPHA * (rawZ - prevZ)
        } ?: rawZ
        smoothedDepthMeters = zSmoothed

        // 3. Unproject CPU image coordinates -> ARCore camera space (+X right, +Y up, -Z forward) -> world space
        val px = indexTipRaw[0] * imgW
        val py = indexTipRaw[1] * imgH
        val camPoint = floatArrayOf(
            ((px - cx) / fx) * zSmoothed,
            -((py - cy) / fy) * zSmoothed,
            -zSmoothed
        )
        val rawWorld = frame.camera.pose.transformPoint(camPoint)

        // 4. Adaptive EMA smoothing in 3D world space
        val smoothed = smoothedWorld?.let { prev ->
            val jump = hypot3(
                rawWorld[0] - prev[0],
                rawWorld[1] - prev[1],
                rawWorld[2] - prev[2]
            )
            val alpha = if (jump > 0.06f) 0.55f else 0.32f
            floatArrayOf(
                prev[0] + alpha * (rawWorld[0] - prev[0]),
                prev[1] + alpha * (rawWorld[1] - prev[1]),
                prev[2] + alpha * (rawWorld[2] - prev[2])
            )
        } ?: rawWorld

        smoothedWorld = smoothed

        return Hand3DPose(
            indexTipWorld = smoothed.clone(),
            pinchDistanceNormalized = GestureClassifier.computePinchRatio(landmarks21),
            gesture = gesture,
            confidence = confidence
        )
    }

    private fun sampleArDepthMeters(frame: Frame, uRaw: Float, vRaw: Float): Float? {
        val depthImage = try {
            frame.acquireDepthImage16Bits()
        } catch (_: NotYetAvailableException) {
            null
        } catch (_: Exception) {
            null
        } ?: return null

        return try {
            val inCoords = floatArrayOf(uRaw.coerceIn(0f, 1f), vRaw.coerceIn(0f, 1f))
            val texCoords = FloatArray(2)
            frame.transformCoordinates2d(
                Coordinates2d.IMAGE_NORMALIZED,
                inCoords,
                Coordinates2d.TEXTURE_NORMALIZED,
                texCoords
            )

            val tx = texCoords[0]
            val ty = texCoords[1]
            if (tx !in 0f..1f || ty !in 0f..1f) return null

            val width = depthImage.width
            val height = depthImage.height
            val cx = (tx * (width - 1)).toInt().coerceIn(0, width - 1)
            val cy = (ty * (height - 1)).toInt().coerceIn(0, height - 1)

            val plane = depthImage.planes[0]
            val buf = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride

            var sumMeters = 0f
            var validCount = 0
            for (dy in -1..1) {
                val py = (cy + dy).coerceIn(0, height - 1)
                for (dx in -1..1) {
                    val px = (cx + dx).coerceIn(0, width - 1)
                    val byteOffset = py * rowStride + px * pixelStride
                    if (byteOffset + 1 < buf.limit()) {
                        val depthMm = buf.getShort(byteOffset).toInt() and 0xFFFF
                        val depthM = depthMm * 0.001f
                        if (depthM in MIN_HAND_DEPTH_M..MAX_DEPTH_SAMPLE_M) {
                            sumMeters += depthM
                            validCount++
                        }
                    }
                }
            }

            if (validCount > 0) sumMeters / validCount else null
        } catch (_: Exception) {
            null
        } finally {
            depthImage.close()
        }
    }

    private fun unrotateToRawNormalized(lm: FloatArray, rotationDegrees: Int): FloatArray {
        val uRot = lm[0]
        val vRot = lm[1]
        return when (((rotationDegrees % 360) + 360) % 360) {
            90 -> floatArrayOf(vRot, 1f - uRot)
            180 -> floatArrayOf(1f - uRot, 1f - vRot)
            270 -> floatArrayOf(1f - vRot, uRot)
            else -> floatArrayOf(uRot, vRot)
        }
    }

    private fun hypot3(dx: Float, dy: Float, dz: Float): Float {
        return kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
    }

    companion object {
        private const val MAX_MISSED_FRAMES = 5
        private const val PALM_HEIGHT_METERS = 0.095f
        private const val PALM_WIDTH_METERS = 0.080f
        private const val MIN_HAND_DEPTH_M = 0.16f
        private const val MAX_HAND_DEPTH_M = 1.15f
        private const val MAX_DEPTH_SAMPLE_M = 1.40f
        private const val DEFAULT_HAND_DEPTH_M = 0.45f
        private const val DEPTH_EMA_ALPHA = 0.28f
    }
}
