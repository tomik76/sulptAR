package com.tomik76.sulptar.sculpt

import com.tomik76.sulptar.model.BrushConfig
import java.util.ArrayDeque

class SculptBrushEngine(initialMesh: SculptMeshData) {
    var currentMesh: SculptMeshData = initialMesh
        private set

    private val undoStack = ArrayDeque<SculptMeshData>()
    private val redoStack = ArrayDeque<SculptMeshData>()
    private val maxHistorySize = 20

    fun applyBrush(worldHitOrTipLocal: FloatArray, brush: BrushConfig, deltaSeconds: Float): Boolean {
        // TODO(sulptAR): Implement vertex deformation math for push, pull, carve, smooth, pinch brushes.
        // Save state to undoStack before modifying.
        return false
    }

    fun undo(): Boolean {
        // TODO(sulptAR): Implement undo functionality moving state from undoStack to redoStack.
        if (undoStack.isEmpty()) return false
        redoStack.push(currentMesh.deepCopy())
        currentMesh = undoStack.pop()
        return true
    }

    fun redo(): Boolean {
        // TODO(sulptAR): Implement redo functionality moving state from redoStack to undoStack.
        if (redoStack.isEmpty()) return false
        undoStack.push(currentMesh.deepCopy())
        currentMesh = redoStack.pop()
        return true
    }

    fun reset(newMesh: SculptMeshData) {
        // TODO(sulptAR): Reset mesh and clear undo/redo stacks.
        undoStack.clear()
        redoStack.clear()
        currentMesh = newMesh
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun canRedo(): Boolean = redoStack.isNotEmpty()

    private fun pushStateForUndo() {
        // TODO(sulptAR): Push currentMesh deep copy onto undoStack, capping at maxHistorySize.
        if (undoStack.size >= maxHistorySize) {
            // remove oldest
            val deque = ArrayDeque(undoStack.take(maxHistorySize - 1))
            undoStack.clear()
            undoStack.addAll(deque)
        }
        undoStack.push(currentMesh.deepCopy())
        redoStack.clear()
    }
}
