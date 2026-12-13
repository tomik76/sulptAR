package com.tomik76.sulptar.sculpt

import org.junit.Assert.*
import org.junit.Test

class SculptBrushEngineTest {
    @Test
    fun testInitialMeshAndUndoInvariants() {
        val mesh = IcosphereGenerator.generate(0.1f, 1)
        val engine = SculptBrushEngine(mesh)

        assertNotNull(engine.currentMesh)
        assertEquals(4, engine.currentMesh.vertexCount)
        assertFalse(engine.canUndo())
        assertFalse(engine.canRedo())

        // Test undo when stack empty returns false
        assertFalse(engine.undo())
    }
}
