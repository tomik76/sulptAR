package com.tomik76.sulptar.vision

import android.content.Context
import android.media.Image
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.core.RunningMode

class HandLandmarkerManager {
    private var handLandmarker: HandLandmarker? = null

    fun initialize(context: Context) {
        // TODO(sulptAR): Initialize MediaPipe HandLandmarker with RunningMode.LIVE_STREAM and "hand_landmarker.task" asset.
    }

    fun detectAsync(image: Image, timestampMs: Long, rotationDegrees: Int) {
        // TODO(sulptAR): Convert Android Image (YUV_420_888) to MPImage and call handLandmarker?.detectAsync(...)
        // Ensure image.close() is called safely.
        try {
            // Placeholder
        } finally {
            image.close()
        }
    }

    fun close() {
        // TODO(sulptAR): Close and release handLandmarker resources.
        handLandmarker?.close()
        handLandmarker = null
    }
}
