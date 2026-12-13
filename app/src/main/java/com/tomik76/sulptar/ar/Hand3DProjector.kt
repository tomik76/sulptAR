package com.tomik76.sulptar.ar

import com.google.ar.core.Frame
import com.tomik76.sulptar.model.Hand3DPose
import com.tomik76.sulptar.model.HandGesture

class Hand3DProjector {
    fun project(
        landmarks21: List<FloatArray>?,
        gesture: HandGesture,
        confidence: Float,
        frame: Frame?
    ): Hand3DPose {
        // TODO(sulptAR): Unproject 2D hand landmarks into 3D AR world space using ARCore frame, camera pose, intrinsics, and depth data.
        // Apply Exponential Moving Average (EMA) smoothing for jitter reduction.
        return Hand3DPose(
            indexTipWorld = null,
            pinchDistanceNormalized = 1.0f,
            gesture = gesture,
            confidence = confidence
        )
    }
}
