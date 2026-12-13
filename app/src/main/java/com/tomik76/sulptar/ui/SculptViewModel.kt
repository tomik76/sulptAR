package com.tomik76.sulptar.ui

import androidx.lifecycle.ViewModel
import com.tomik76.sulptar.model.BrushConfig
import com.tomik76.sulptar.model.BrushMode
import com.tomik76.sulptar.model.SculptUiState
import com.tomik76.sulptar.sculpt.IcosphereGenerator
import com.tomik76.sulptar.sculpt.SculptBrushEngine
import com.tomik76.sulptar.render.DynamicClayMeshHolder
import com.tomik76.sulptar.sculpt.ObjExporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SculptViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SculptUiState())
    val uiState: StateFlow<SculptUiState> = _uiState.asStateFlow()

    val initialMesh = IcosphereGenerator.generate(0.15f, 2)
    val brushEngine = SculptBrushEngine(initialMesh)
    val meshHolder = DynamicClayMeshHolder()

    init {
        updateStateFromEngine()
    }

    fun setBrushMode(mode: BrushMode) {
        _uiState.update { state ->
            val newBrush = state.activeBrush.copy(mode = mode)
            state.copy(activeBrush = newBrush)
        }
    }

    fun setBrushRadius(radiusMeters: Float) {
        _uiState.update { state ->
            val newBrush = state.activeBrush.copy(radiusMeters = radiusMeters)
            state.copy(activeBrush = newBrush)
        }
    }

    fun setBrushStrength(strength: Float) {
        _uiState.update { state ->
            val newBrush = state.activeBrush.copy(strength = strength)
            state.copy(activeBrush = newBrush)
        }
    }

    fun toggleMirrorX() {
        _uiState.update { state ->
            val newBrush = state.activeBrush.copy(mirrorX = !state.activeBrush.mirrorX)
            state.copy(activeBrush = newBrush)
        }
    }

    fun placeClay() {
        // TODO(sulptAR): Handle placing clay anchor in AR world space.
        _uiState.update { it.copy(isClayPlaced = true, trackingStatus = "Clay placed. Use pinch gesture to sculpt.") }
    }

    fun resetClay() {
        val fresh = IcosphereGenerator.generate(0.15f, 2)
        brushEngine.reset(fresh)
        updateStateFromEngine()
        _uiState.update { it.copy(trackingStatus = "Clay reset.") }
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

    private fun updateStateFromEngine() {
        val mesh = brushEngine.currentMesh
        _uiState.update {
            it.copy(
                vertexCount = mesh.vertexCount,
                triangleCount = mesh.triangleCount,
                canUndo = brushEngine.canUndo(),
                canRedo = brushEngine.canRedo()
            )
        }
    }
}
