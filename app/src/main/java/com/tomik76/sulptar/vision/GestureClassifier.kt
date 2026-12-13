package com.tomik76.sulptar.vision

import com.tomik76.sulptar.model.HandGesture
import kotlin.math.hypot
import kotlin.math.max

object GestureClassifier {
    private const val WRIST = 0
    private const val THUMB_TIP = 4
    private const val INDEX_MCP = 5
    private const val INDEX_PIP = 6
    private const val INDEX_TIP = 8
    private const val MIDDLE_MCP = 9
    private const val MIDDLE_PIP = 10
    private const val MIDDLE_TIP = 12
    private const val RING_PIP = 14
    private const val RING_TIP = 16
    private const val PINKY_MCP = 17
    private const val PINKY_PIP = 18
    private const val PINKY_TIP = 20

    const val PINCH_ENTER_RATIO = 0.38f
    const val PINCH_EXIT_RATIO = 0.50f

    fun computePinchRatio(landmarks21: List<FloatArray>): Float {
        if (landmarks21.size < 21) return 1.0f
        val scale = palmReferenceScale(landmarks21)
        return dist2D(landmarks21[THUMB_TIP], landmarks21[INDEX_TIP]) / scale
    }

    fun classify(landmarks21: List<FloatArray>): Pair<HandGesture, Float> {
        if (landmarks21.size < 21) return Pair(HandGesture.NONE, 0.0f)

        val pinchRatio = computePinchRatio(landmarks21)
        if (pinchRatio < PINCH_ENTER_RATIO) {
            val confidence = (1f - (pinchRatio / PINCH_ENTER_RATIO) * 0.35f).coerceIn(0.65f, 1.0f)
            return Pair(HandGesture.PINCH_SCULPT, confidence)
        }

        val indexExt = isFingerExtended(landmarks21, INDEX_TIP, INDEX_PIP)
        val middleExt = isFingerExtended(landmarks21, MIDDLE_TIP, MIDDLE_PIP)
        val ringExt = isFingerExtended(landmarks21, RING_TIP, RING_PIP)
        val pinkyExt = isFingerExtended(landmarks21, PINKY_TIP, PINKY_PIP)

        return if (!indexExt && !middleExt && !ringExt && !pinkyExt) {
            Pair(HandGesture.FIST_GRAB, 0.85f)
        } else {
            Pair(HandGesture.OPEN_PALM, 0.85f)
        }
    }

    private fun palmReferenceScale(lm: List<FloatArray>): Float {
        val palmHeight = dist2D(lm[WRIST], lm[MIDDLE_MCP])
        val palmWidth = dist2D(lm[INDEX_MCP], lm[PINKY_MCP])
        return max(max(palmHeight, palmWidth), 0.04f)
    }

    private fun isFingerExtended(lm: List<FloatArray>, tipIdx: Int, pipIdx: Int): Boolean {
        val wristToTip = dist2D(lm[WRIST], lm[tipIdx])
        val wristToPip = dist2D(lm[WRIST], lm[pipIdx])
        return wristToTip > wristToPip * 1.10f
    }

    private fun dist2D(a: FloatArray, b: FloatArray): Float {
        return hypot(a[0] - b[0], a[1] - b[1])
    }
}
