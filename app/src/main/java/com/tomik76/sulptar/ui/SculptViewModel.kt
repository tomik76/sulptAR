package com.tomik76.sulptar.ui

import androidx.lifecycle.ViewModel
import com.google.android.filament.Engine
import com.tomik76.sulptar.model.BrushMode
import com.tomik76.sulptar.model.SculptUiState
import com.tomik76.sulptar.render.DynamicClayMeshHolder
import com.tomik76.sulptar.sculpt.IcosphereGenerator
import com.tomik76.sulptar.sculpt.ObjExporter
import com.tomik76.sulptar.sculpt.SculptBrushEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SculptViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SculptUiState())
    val uiState: StateFlow<SculptUiState> = _uiState.asStateFlow()

    val initialMesh = IcosphereGenerator.generate(CLAY_RADIUS_METERS, CLAY_SUBDIVISIONS)
    val brushEngine = SculptBrushEngine(initialMesh)
    val meshHolder = DynamicClayMeshHolder()

    init {
        updateStateFromEngine()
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

    fun updateTrackingState(isTracking: Boolean) {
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
                trackingStatus = "Clay placed! Ready for hand tracking."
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

    companion object {
        const val CLAY_RADIUS_METERS = 0.12f
        const val CLAY_SUBDIVISIONS = 4
    }
}
