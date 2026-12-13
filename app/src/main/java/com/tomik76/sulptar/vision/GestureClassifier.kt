package com.tomik76.sulptar.vision

import com.tomik76.sulptar.model.HandGesture

object GestureClassifier {
    fun classify(landmarks21: List<FloatArray>): Pair<HandGesture, Float> {
        // TODO(sulptAR): Implement gesture classification (open palm, pinch sculpt, fist grab) from 21 hand landmarks.
        return Pair(HandGesture.NONE, 0.0f)
    }
}
