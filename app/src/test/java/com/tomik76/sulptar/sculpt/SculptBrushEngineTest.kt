package com.tomik76.sulptar.sculpt

import com.tomik76.sulptar.model.BrushConfig
import com.tomik76.sulptar.model.BrushMode
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale
import kotlin.math.sqrt

class SculptBrushEngineTest {
    @Test
    fun testInitialMeshAndUndoInvariants() {
        val mesh = IcosphereGenerator.generate(0.1f, 1)
        val engine = SculptBrushEngine(mesh)

        assertNotNull(engine.currentMesh)
        assertEquals(42, engine.currentMesh.vertexCount)
        assertEquals(80, engine.currentMesh.triangleCount)
        assertFalse(engine.canUndo())
        assertFalse(engine.canRedo())
        assertFalse(engine.undo())
    }

    @Test
    fun testPushAndStrokeUndoRedo() {
        val mesh = IcosphereGenerator.generate(0.12f, 2)
        val engine = SculptBrushEngine(mesh)
        val initialSnapshot = engine.currentMesh.deepCopy()

        val brush = BrushConfig(mode = BrushMode.PUSH, radiusMeters = 0.06f, strength = 0.8f)
        val tip = floatArrayOf(0f, 0.12f, 0f)

        engine.beginStroke()
        assertTrue(engine.applyBrush(tip, brush, 0.016f))
        assertTrue(engine.applyBrush(tip, brush, 0.016f))
        engine.endStroke()

        // Only 1 undo entry per stroke
        assertTrue(engine.canUndo())
        assertFalse(engine.canRedo())

        // Top vertex should have moved outward (> 0.12)
        val maxY = maxAbsY(engine.currentMesh.positions)
        assertTrue("Expected pushed mesh maxY > 0.12f, got $maxY", maxY > 0.12f)

        assertTrue(engine.undo())
        assertEquals(initialSnapshot, engine.currentMesh)
        assertFalse(engine.canUndo())
        assertTrue(engine.canRedo())

        assertTrue(engine.redo())
        assertTrue(maxAbsY(engine.currentMesh.positions) > 0.12f)
    }

    @Test
    fun testCarvePullSmoothPinchAndMirrorX() {
        val mesh = IcosphereGenerator.generate(0.12f, 2)
        val engine = SculptBrushEngine(mesh)

        val carveMirror = BrushConfig(
            mode = BrushMode.CARVE,
            radiusMeters = 0.05f,
            strength = 0.8f,
            mirrorX = true
        )
        assertTrue(engine.applyBrush(floatArrayOf(0.10f, 0.06f, 0f), carveMirror, 0.02f))

        // Both +X and -X regions should have been indented (< 0.12 radius)
        val leftMinDist = closestRadiusNear(engine.currentMesh.positions, -0.10f, 0.06f, 0f)
        val rightMinDist = closestRadiusNear(engine.currentMesh.positions, 0.10f, 0.06f, 0f)
        assertTrue(leftMinDist < 0.1199f)
        assertTrue(rightMinDist < 0.1199f)

        assertTrue(
            engine.applyBrush(
                floatArrayOf(0f, 0.12f, 0f),
                BrushConfig(mode = BrushMode.PULL, radiusMeters = 0.06f, strength = 0.7f),
                0.02f
            )
        )
        assertTrue(
            engine.applyBrush(
                floatArrayOf(0f, 0.12f, 0f),
                BrushConfig(mode = BrushMode.SMOOTH, radiusMeters = 0.06f, strength = 0.7f),
                0.02f
            )
        )
        assertTrue(
            engine.applyBrush(
                floatArrayOf(0f, 0.12f, 0f),
                BrushConfig(mode = BrushMode.PINCH, radiusMeters = 0.06f, strength = 0.7f),
                0.02f
            )
        )
    }

    @Test
    fun testObjExporterUsesDotDecimalsRegardlessOfLocale() {
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale("pl", "PL"))
            val mesh = IcosphereGenerator.generate(0.12f, 1)
            val obj = ObjExporter.exportToObj(mesh)
            assertTrue(obj.contains("v 0."))
            assertTrue(obj.contains("vn "))
            assertTrue(obj.contains("f 1//1 "))
            assertFalse(obj.contains(","))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    private fun maxAbsY(positions: FloatArray): Float {
        var maxY = 0f
        for (i in 1 until positions.size step 3) {
            if (positions[i] > maxY) maxY = positions[i]
        }
        return maxY
    }

    private fun closestRadiusNear(positions: FloatArray, tx: Float, ty: Float, tz: Float): Float {
        var bestDist = Float.POSITIVE_INFINITY
        var bestRadius = 0f
        for (i in positions.indices step 3) {
            val dx = positions[i] - tx
            val dy = positions[i + 1] - ty
            val dz = positions[i + 2] - tz
            val d = dx * dx + dy * dy + dz * dz
            if (d < bestDist) {
                bestDist = d
                bestRadius = sqrt(
                    positions[i] * positions[i] +
                        positions[i + 1] * positions[i + 1] +
                        positions[i + 2] * positions[i + 2]
                )
            }
        }
        return bestRadius
    }
}
