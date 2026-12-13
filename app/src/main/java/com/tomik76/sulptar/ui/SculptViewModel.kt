package com.tomik76.sulptar.ui

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import com.google.android.filament.Engine
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import com.tomik76.sulptar.ar.Hand3DProjector
import com.tomik76.sulptar.model.BrushMode
import com.tomik76.sulptar.model.HandGesture
import com.tomik76.sulptar.model.SculptUiState
import com.tomik76.sulptar.model.WorldPoint
import com.tomik76.sulptar.render.DynamicClayMeshHolder
import com.tomik76.sulptar.sculpt.IcosphereGenerator
import com.tomik76.sulptar.sculpt.ObjExporter
import com.tomik76.sulptar.sculpt.SculptBrushEngine
import com.tomik76.sulptar.vision.GestureClassifier
import com.tomik76.sulptar.vision.HandLandmarkerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class SculptViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SculptUiState())
    val uiState: StateFlow<SculptUiState> = _uiState.asStateFlow()

    val initialMesh = IcosphereGenerator.generate(CLAY_RADIUS_METERS, CLAY_SUBDIVISIONS)
    val brushEngine = SculptBrushEngine(initialMesh)
    val meshHolder = DynamicClayMeshHolder()

    private val hand3DProjector = Hand3DProjector()
    private val pendingDetection = AtomicReference<PendingHandDetection?>(null)
    private val hasNewDetection = AtomicBoolean(false)
    private var lastInferenceDispatchMs = 0L
    private var pinchLatched = false

    private val handLandmarkerManager = HandLandmarkerManager { landmarks, rotationDegrees ->
        pendingDetection.set(PendingHandDetection(landmarks, rotationDegrees))
        hasNewDetection.set(true)
    }

    init {
        updateStateFromEngine()
    }

    fun initHandTracking(context: Context) {
        handLandmarkerManager.initialize(context.applicationContext)
    }

    override fun onCleared() {
        super.onCleared()
        handLandmarkerManager.close()
    }

    fun initializeGpuMesh(engine: Engine) {
        meshHolder.initialize(engine, brushEngine.currentMesh)
    }

    fun syncGpuMesh(engine: Engine) {
        meshHolder.updateVertices(engine, brushEngine.currentMesh)
    }

    fun disposeGpuMesh(engine: Engine) {
        meshHolder.dispose(engine)
    }

    fun onArFrame(frame: Frame, rotationDegrees: Int) {
        val isTracking = frame.camera.trackingState == TrackingState.TRACKING
        updateTrackingState(isTracking)

        if (hasNewDetection.getAndSet(false)) {
            val detection = pendingDetection.get()
            val landmarks = detection?.landmarks
            val detRotation = detection?.rotationDegrees ?: rotationDegrees

            val (rawGesture, confidence) = if (landmarks != null) {
                GestureClassifier.classify(landmarks)
            } else {
                Pair(HandGesture.NONE, 0f)
            }

            // Pinch hysteresis so sculpting doesn't flicker near threshold
            pinchLatched = if (landmarks != null) {
                val pinchRatio = GestureClassifier.computePinchRatio(landmarks)
                if (pinchLatched) {
                    pinchRatio < GestureClassifier.PINCH_EXIT_RATIO
                } else {
                    pinchRatio < GestureClassifier.PINCH_ENTER_RATIO
                }
            } else {
                false
            }

            val effectiveGesture = if (pinchLatched) HandGesture.PINCH_SCULPT else rawGesture
            val pose = hand3DProjector.project(
                landmarks21 = landmarks,
                gesture = effectiveGesture,
                confidence = confidence,
                frame = frame,
                rotationDegrees = detRotation
            )

            val cursorPoint = pose.indexTipWorld?.let { WorldPoint(it[0], it[1], it[2]) }
            val handDetected = cursorPoint != null && landmarks != null
            val pinchActive = handDetected && pinchLatched

            _uiState.update { state ->
                val statusText = when {
                    !state.isClayPlaced -> state.trackingStatus
                    pinchActive -> "Pinch active (${state.activeBrush.mode.name})"
                    handDetected -> "Hand detected — pinch thumb & index to sculpt"
                    else -> "Clay placed! Show your hand to the camera"
                }
                state.copy(
                    isHandDetected = handDetected,
                    isPinchActive = pinchActive,
                    handGesture = pose.gesture,
                    handCursorWorld = cursorPoint,
                    trackingStatus = statusText
                )
            }
        }

        val nowMs = SystemClock.uptimeMillis()
        if (isTracking &&
            handLandmarkerManager.canAcceptFrame() &&
            nowMs - lastInferenceDispatchMs >= HAND_INFERENCE_INTERVAL_MS
        ) {
            val image = try {
                frame.acquireCameraImage()
            } catch (_: NotYetAvailableException) {
                null
            } catch (_: Exception) {
                null
            }

            if (image != null) {
                lastInferenceDispatchMs = nowMs
                handLandmarkerManager.detectAsync(image, nowMs, rotationDegrees)
            }
        }
    }

    private fun updateTrackingState(isTracking: Boolean) {
        val current = _uiState.value
        if (current.isClayPlaced) return
        val nextStatus = if (isTracking) {
            "Tap a surface to place clay"
        } else {
            "Move phone slowly to scan surfaces..."
        }
        if (current.trackingStatus != nextStatus) {
            _uiState.update { it.copy(trackingStatus = nextStatus) }
        }
    }

    fun setBrushMode(mode: BrushMode) {
        _uiState.update { state ->
            state.copy(activeBrush = state.activeBrush.copy(mode = mode))
        }
    }

    fun setBrushRadius(radiusMeters: Float) {
        _uiState.update { state ->
            state.copy(activeBrush = state.activeBrush.copy(radiusMeters = radiusMeters))
        }
    }

    fun setBrushStrength(strength: Float) {
        _uiState.update { state ->
            state.copy(activeBrush = state.activeBrush.copy(strength = strength))
        }
    }

    fun toggleMirrorX() {
        _uiState.update { state ->
            state.copy(activeBrush = state.activeBrush.copy(mirrorX = !state.activeBrush.mirrorX))
        }
    }

    fun placeClay() {
        _uiState.update {
            it.copy(
                isClayPlaced = true,
                trackingStatus = "Clay placed! Show your hand to the camera"
            )
        }
    }

    fun resetClay() {
        val fresh = IcosphereGenerator.generate(CLAY_RADIUS_METERS, CLAY_SUBDIVISIONS)
        brushEngine.reset(fresh)
        updateStateFromEngine(
            isClayPlaced = false,
            trackingStatus = "Tap a surface to place clay"
        )
    }

    fun undo() {
        if (brushEngine.undo()) {
            updateStateFromEngine()
        }
    }

    fun redo() {
        if (brushEngine.redo()) {
            updateStateFromEngine()
        }
    }

    fun exportObj(): String {
        return ObjExporter.exportToObj(brushEngine.currentMesh)
    }

    private fun updateStateFromEngine(
        isClayPlaced: Boolean? = null,
        trackingStatus: String? = null
    ) {
        val mesh = brushEngine.currentMesh
        _uiState.update { state ->
            state.copy(
                isClayPlaced = isClayPlaced ?: state.isClayPlaced,
                trackingStatus = trackingStatus ?: state.trackingStatus,
                vertexCount = mesh.vertexCount,
                triangleCount = mesh.triangleCount,
                canUndo = brushEngine.canUndo(),
                canRedo = brushEngine.canRedo(),
                meshRevision = state.meshRevision + 1L
            )
        }
    }

    private data class PendingHandDetection(
        val landmarks: List<FloatArray>?,
        val rotationDegrees: Int
    )

    companion object {
        const val CLAY_RADIUS_METERS = 0.12f
        const val CLAY_SUBDIVISIONS = 4
        private const val HAND_INFERENCE_INTERVAL_MS = 33L
    }
}
