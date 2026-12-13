package com.tomik76.sulptar.model

enum class BrushMode {
    PUSH,
    PULL,
    CARVE,
    SMOOTH,
    PINCH
}

data class BrushConfig(
    val mode: BrushMode = BrushMode.PUSH,
    val radiusMeters: Float = 0.045f,
    val strength: Float = 0.55f,
    val mirrorX: Boolean = false
)

enum class HandGesture {
    NONE,
    OPEN_PALM,
    PINCH_SCULPT,
    FIST_GRAB
}

data class WorldPoint(
    val x: Float,
    val y: Float,
    val z: Float
)

data class Hand3DPose(
    val indexTipWorld: FloatArray?,
    val pinchDistanceNormalized: Float,
    val gesture: HandGesture,
    val confidence: Float
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Hand3DPose

        if (indexTipWorld != null) {
            if (other.indexTipWorld == null) return false
            if (!indexTipWorld.contentEquals(other.indexTipWorld)) return false
        } else if (other.indexTipWorld != null) return false
        if (pinchDistanceNormalized != other.pinchDistanceNormalized) return false
        if (gesture != other.gesture) return false
        if (confidence != other.confidence) return false

        return true
    }

    override fun hashCode(): Int {
        var result = indexTipWorld?.contentHashCode() ?: 0
        result = 31 * result + pinchDistanceNormalized.hashCode()
        result = 31 * result + gesture.hashCode()
        result = 31 * result + confidence.hashCode()
        return result
    }
}

data class SculptUiState(
    val isClayPlaced: Boolean = false,
    val isTouchSculptMode: Boolean = false,
    val activeBrush: BrushConfig = BrushConfig(),
    val trackingStatus: String = "Scanning surfaces...",
    val isHandDetected: Boolean = false,
    val isPinchActive: Boolean = false,
    val handGesture: HandGesture = HandGesture.NONE,
    val handCursorWorld: WorldPoint? = null,
    val fps: Int = 0,
    val vertexCount: Int = 0,
    val triangleCount: Int = 0,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val meshRevision: Long = 0L
)
