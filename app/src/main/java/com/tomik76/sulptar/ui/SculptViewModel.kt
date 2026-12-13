package com.tomik76.sulptar.ui

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import com.google.android.filament.Engine
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Pose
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
import kotlin.math.abs
import kotlin.math.sqrt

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
    private var lastSculptTickMs = 0L
    private var pinchLatched = false
    private var handStrokeWasActive = false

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

    fun onArFrame(frame: Frame, anchorPose: Pose?) {
        val isTracking = frame.camera.trackingState == TrackingState.TRACKING
        updateTrackingState(isTracking)

        val rotationDegrees = computeDisplayRotationFromFrame(frame)

        if (hasNewDetection.getAndSet(false)) {
            val detection = pendingDetection.get()
            val landmarks = detection?.landmarks
            val detRotation = detection?.rotationDegrees ?: rotationDegrees

            val (rawGesture, confidence) = if (landmarks != null) {
                GestureClassifier.classify(landmarks)
            } else {
                Pair(HandGesture.NONE, 0f)
            }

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

            var cursorPoint = pose.indexTipWorld?.let { WorldPoint(it[0], it[1], it[2]) }
            val handDetected = cursorPoint != null && landmarks != null
            val pinchActive = handDetected && pinchLatched

            val currentState = _uiState.value
            val nowMs = SystemClock.uptimeMillis()
            var meshEdited = false

            if (currentState.isClayPlaced && anchorPose != null && pinchActive && cursorPoint != null) {
                if (!handStrokeWasActive) {
                    brushEngine.beginStroke()
                    handStrokeWasActive = true
                    lastSculptTickMs = nowMs - 16L
                }
                val dt = ((nowMs - lastSculptTickMs).coerceIn(8L, 45L)) / 1000f
                lastSculptTickMs = nowMs

                val localTip = worldToClayLocal(cursorPoint.x, cursorPoint.y, cursorPoint.z, anchorPose)
                meshEdited = brushEngine.applyBrush(localTip, currentState.activeBrush, dt)

                // If 3D depth of fingertip is slightly off in Z while aimed directly at the clay,
                // snap the sculpt point along the camera->fingertip ray onto the front clay surface.
                if (!meshEdited && isTracking) {
                    val camWorld = frame.camera.displayOrientedPose.transformPoint(floatArrayOf(0f, 0f, 0f))
                    val originLocal = worldToClayLocal(camWorld[0], camWorld[1], camWorld[2], anchorPose)
                    val rx = localTip[0] - originLocal[0]
                    val ry = localTip[1] - originLocal[1]
                    val rz = localTip[2] - originLocal[2]
                    val rayLen = sqrt(rx * rx + ry * ry + rz * rz)
                    if (rayLen > 1e-4f) {
                        val dirNorm = floatArrayOf(rx / rayLen, ry / rayLen, rz / rayLen)
                        val hitLocal = intersectRayWithClayMesh(originLocal, dirNorm)
                        if (hitLocal != null) {
                            val hx = hitLocal[0] - originLocal[0]
                            val hy = hitLocal[1] - originLocal[1]
                            val hz = hitLocal[2] - originLocal[2]
                            val hitDist = sqrt(hx * hx + hy * hy + hz * hz)
                            if (abs(hitDist - rayLen) <= HAND_RAY_SNAP_DEPTH_TOLERANCE_M) {
                                meshEdited = brushEngine.applyBrush(hitLocal, currentState.activeBrush, dt)
                                if (meshEdited) {
                                    val snappedWorld = clayLocalToWorld(hitLocal, anchorPose)
                                    cursorPoint = WorldPoint(snappedWorld[0], snappedWorld[1], snappedWorld[2])
                                }
                            }
                        }
                    }
                }
            } else if (handStrokeWasActive) {
                brushEngine.endStroke()
                handStrokeWasActive = false
            }

            val mesh = brushEngine.currentMesh
            _uiState.update { state ->
                val statusText = when {
                    !state.isClayPlaced -> state.trackingStatus
                    state.isTouchSculptMode -> "Touch Sculpt ON — drag directly on clay"
                    meshEdited -> "Sculpting (${state.activeBrush.mode.name})!"
                    pinchActive -> "Pinch active — touch clay to sculpt"
                    handDetected -> "Hand detected — pinch on clay to sculpt"
                    else -> "Clay placed! Show hand or enable Touch mode"
                }
                state.copy(
                    isHandDetected = handDetected,
                    isPinchActive = pinchActive,
                    handGesture = pose.gesture,
                    handCursorWorld = cursorPoint,
                    trackingStatus = statusText,
                    vertexCount = mesh.vertexCount,
                    triangleCount = mesh.triangleCount,
                    canUndo = brushEngine.canUndo(),
                    canRedo = brushEngine.canRedo(),
                    meshRevision = if (meshEdited) state.meshRevision + 1L else state.meshRevision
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

    fun beginTouchStroke() {
        brushEngine.beginStroke()
        lastSculptTickMs = SystemClock.uptimeMillis() - 16L
    }

    fun endTouchStroke() {
        brushEngine.endStroke()
    }

    fun sculptFromScreenDrag(
        frame: Frame,
        anchorPose: Pose,
        normX: Float,
        normY: Float
    ) {
        val state = _uiState.value
        if (!state.isClayPlaced || frame.camera.trackingState != TrackingState.TRACKING) return

        val viewCoords = floatArrayOf(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
        val ndcCoords = FloatArray(2)
        frame.transformCoordinates2d(
            Coordinates2d.VIEW_NORMALIZED,
            viewCoords,
            Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
            ndcCoords
        )

        val projMatrix = FloatArray(16)
        frame.camera.getProjectionMatrix(projMatrix, 0, 0.05f, 10.0f)
        val p0 = projMatrix[0].let { if (abs(it) > 1e-5f) it else 1f }
        val p5 = projMatrix[5].let { if (abs(it) > 1e-5f) it else 1f }
        val p8 = projMatrix[8]
        val p9 = projMatrix[9]

        val dirCamX = (ndcCoords[0] + p8) / p0
        val dirCamY = (ndcCoords[1] + p9) / p5
        val dirCamZ = -1f
        val dLen = sqrt(dirCamX * dirCamX + dirCamY * dirCamY + dirCamZ * dirCamZ).coerceAtLeast(1e-6f)

        val camPose = frame.camera.displayOrientedPose
        val rayOriginWorld = camPose.transformPoint(floatArrayOf(0f, 0f, 0f))
        val rayTipWorld = camPose.transformPoint(
            floatArrayOf(dirCamX / dLen, dirCamY / dLen, dirCamZ / dLen)
        )

        val originLocal = worldToClayLocal(rayOriginWorld[0], rayOriginWorld[1], rayOriginWorld[2], anchorPose)
        val tipLocal = worldToClayLocal(rayTipWorld[0], rayTipWorld[1], rayTipWorld[2], anchorPose)
        val dirLocal = floatArrayOf(
            tipLocal[0] - originLocal[0],
            tipLocal[1] - originLocal[1],
            tipLocal[2] - originLocal[2]
        )

        val hitLocal = intersectRayWithClayMesh(originLocal, dirLocal) ?: return
        val nowMs = SystemClock.uptimeMillis()
        val dt = ((nowMs - lastSculptTickMs).coerceIn(8L, 45L)) / 1000f
        lastSculptTickMs = nowMs

        if (brushEngine.applyBrush(hitLocal, state.activeBrush, dt)) {
            updateStateFromEngine()
        }
    }

    private fun computeDisplayRotationFromFrame(frame: Frame): Int {
        val inPts = floatArrayOf(0.5f, 0.5f, 1.0f, 0.5f)
        val outPts = FloatArray(4)
        frame.transformCoordinates2d(
            Coordinates2d.IMAGE_NORMALIZED,
            inPts,
            Coordinates2d.VIEW_NORMALIZED,
            outPts
        )
        val dx = outPts[2] - outPts[0]
        val dy = outPts[3] - outPts[1]
        return if (abs(dx) >= abs(dy)) {
            if (dx >= 0f) 0 else 180
        } else {
            if (dy > 0f) 90 else 270
        }
    }

    private fun worldToClayLocal(wx: Float, wy: Float, wz: Float, anchorPose: Pose): FloatArray {
        val anchorLocal = anchorPose.inverse().transformPoint(floatArrayOf(wx, wy, wz))
        return floatArrayOf(
            anchorLocal[0],
            anchorLocal[1] - CLAY_RADIUS_METERS,
            anchorLocal[2]
        )
    }

    private fun clayLocalToWorld(localPt: FloatArray, anchorPose: Pose): FloatArray {
        return anchorPose.transformPoint(
            floatArrayOf(localPt[0], localPt[1] + CLAY_RADIUS_METERS, localPt[2])
        )
    }

    private fun intersectRayWithClayMesh(origin: FloatArray, dir: FloatArray): FloatArray? {
        val mesh = brushEngine.currentMesh
        val pos = mesh.positions
        val idx = mesh.indices
        var bestT = Float.POSITIVE_INFINITY

        val ox = origin[0]; val oy = origin[1]; val oz = origin[2]
        val dx = dir[0]; val dy = dir[1]; val dz = dir[2]

        for (t in 0 until mesh.triangleCount) {
            val base = t * 3
            val b0 = idx[base] * 3
            val b1 = idx[base + 1] * 3
            val b2 = idx[base + 2] * 3

            val v0x = pos[b0]; val v0y = pos[b0 + 1]; val v0z = pos[b0 + 2]
            val e1x = pos[b1] - v0x; val e1y = pos[b1 + 1] - v0y; val e1z = pos[b1 + 2] - v0z
            val e2x = pos[b2] - v0x; val e2y = pos[b2 + 1] - v0y; val e2z = pos[b2 + 2] - v0z

            val px = dy * e2z - dz * e2y
            val py = dz * e2x - dx * e2z
            val pz = dx * e2y - dy * e2x
            val det = e1x * px + e1y * py + e1z * pz
            if (det < 1e-6f) continue

            val invDet = 1f / det
            val tx = ox - v0x; val ty = oy - v0y; val tz = oz - v0z
            val u = (tx * px + ty * py + tz * pz) * invDet
            if (u < 0f || u > 1f) continue

            val qx = ty * e1z - tz * e1y
            val qy = tz * e1x - tx * e1z
            val qz = tx * e1y - ty * e1x
            val v = (dx * qx + dy * qy + dz * qz) * invDet
            if (v < 0f || u + v > 1f) continue

            val hitT = (e2x * qx + e2y * qy + e2z * qz) * invDet
            if (hitT > 0.01f && hitT < bestT) {
                bestT = hitT
            }
        }

        if (!bestT.isFinite()) return null
        return floatArrayOf(
            ox + dx * bestT,
            oy + dy * bestT,
            oz + dz * bestT
        )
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

    fun toggleTouchSculptMode() {
        _uiState.update { state ->
            val nextTouch = !state.isTouchSculptMode
            val status = if (state.isClayPlaced) {
                if (nextTouch) "Touch Sculpt ON — drag directly on clay"
                else "Clay placed! Show hand or enable Touch mode"
            } else {
                state.trackingStatus
            }
            state.copy(isTouchSculptMode = nextTouch, trackingStatus = status)
        }
    }

    fun setStatusMessage(message: String) {
        _uiState.update { it.copy(trackingStatus = message) }
    }

    fun placeClay() {
        _uiState.update {
            it.copy(
                isClayPlaced = true,
                trackingStatus = if (it.isTouchSculptMode) {
                    "Touch Sculpt ON — drag directly on clay"
                } else {
                    "Clay placed! Show hand or enable Touch mode"
                }
            )
        }
    }

    fun resetClay() {
        val fresh = IcosphereGenerator.generate(CLAY_RADIUS_METERS, CLAY_SUBDIVISIONS)
        brushEngine.reset(fresh)
        handStrokeWasActive = false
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
        private const val HAND_RAY_SNAP_DEPTH_TOLERANCE_M = 0.16f
    }
}
