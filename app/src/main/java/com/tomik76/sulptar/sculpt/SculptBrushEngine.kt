package com.tomik76.sulptar.sculpt

import com.tomik76.sulptar.model.BrushConfig
import com.tomik76.sulptar.model.BrushMode
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

class SculptBrushEngine(initialMesh: SculptMeshData) {
    var currentMesh: SculptMeshData = initialMesh
        private set

    private val undoStack = ArrayDeque<SculptMeshData>()
    private val redoStack = ArrayDeque<SculptMeshData>()
    private val maxHistorySize = 20

    private var strokeActive = false
    private var strokeSnapshotCaptured = false

    private var cachedVertexCount = -1
    private var cachedTriangleCount = -1
    private var vertexNeighbors: Array<IntArray> = emptyArray()
    private var smoothScratchPositions = FloatArray(0)
    private var affectedIndices = IntArray(0)
    private var affectedFalloffs = FloatArray(0)

    fun beginStroke() {
        strokeActive = true
        strokeSnapshotCaptured = false
    }

    fun endStroke() {
        strokeActive = false
        strokeSnapshotCaptured = false
    }

    fun applyBrush(worldHitOrTipLocal: FloatArray, brush: BrushConfig, deltaSeconds: Float): Boolean {
        if (worldHitOrTipLocal.size < 3 || currentMesh.vertexCount <= 0) return false

        val radius = brush.radiusMeters.coerceIn(0.01f, 0.25f)
        val strength = brush.strength.coerceIn(0.05f, 1.0f)
        val dt = deltaSeconds.coerceIn(0.001f, 0.05f)

        ensureTopologyBuffers()

        val modifiedPrimary = applySingleCenter(
            centerX = worldHitOrTipLocal[0],
            centerY = worldHitOrTipLocal[1],
            centerZ = worldHitOrTipLocal[2],
            brush = brush,
            radius = radius,
            strength = strength,
            dt = dt
        )

        var modifiedMirror = false
        if (brush.mirrorX && abs(worldHitOrTipLocal[0]) > 0.002f) {
            modifiedMirror = applySingleCenter(
                centerX = -worldHitOrTipLocal[0],
                centerY = worldHitOrTipLocal[1],
                centerZ = worldHitOrTipLocal[2],
                brush = brush,
                radius = radius,
                strength = strength,
                dt = dt
            )
        }

        if (modifiedPrimary || modifiedMirror) {
            recomputeNormals()
            return true
        }
        return false
    }

    private fun applySingleCenter(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        brush: BrushConfig,
        radius: Float,
        strength: Float,
        dt: Float
    ): Boolean {
        val pos = currentMesh.positions
        val norm = currentMesh.normals
        val vCount = currentMesh.vertexCount
        val rSq = radius * radius

        var hitCount = 0
        var avgNx = 0f
        var avgNy = 0f
        var avgNz = 0f

        for (i in 0 until vCount) {
            val base = i * 3
            val dx = pos[base] - centerX
            val dy = pos[base + 1] - centerY
            val dz = pos[base + 2] - centerZ
            val dSq = dx * dx + dy * dy + dz * dz
            if (dSq < rSq) {
                val dist = sqrt(dSq)
                val u = 1f - (dist / radius)
                val falloff = u * u * (3f - 2f * u) // smoothstep

                affectedIndices[hitCount] = i
                affectedFalloffs[hitCount] = falloff
                hitCount++

                avgNx += norm[base] * falloff
                avgNy += norm[base + 1] * falloff
                avgNz += norm[base + 2] * falloff
            }
        }

        if (hitCount == 0) return false

        if (!strokeActive || !strokeSnapshotCaptured) {
            pushStateForUndo()
            if (strokeActive) {
                strokeSnapshotCaptured = true
            }
        }

        val nLen = sqrt(avgNx * avgNx + avgNy * avgNy + avgNz * avgNz)
        val bnx: Float
        val bny: Float
        val bnz: Float
        if (nLen > 1e-6f) {
            val inv = 1f / nLen
            bnx = avgNx * inv
            bny = avgNy * inv
            bnz = avgNz * inv
        } else {
            val cLen = sqrt(centerX * centerX + centerY * centerY + centerZ * centerZ)
            if (cLen > 1e-6f) {
                bnx = centerX / cLen
                bny = centerY / cLen
                bnz = centerZ / cLen
            } else {
                bnx = 0f; bny = 1f; bnz = 0f
            }
        }

        val step = strength * radius * (dt * 12f).coerceAtMost(0.45f)

        when (brush.mode) {
            BrushMode.PUSH -> {
                for (k in 0 until hitCount) {
                    val v = affectedIndices[k]
                    val w = affectedFalloffs[k]
                    val base = v * 3
                    val d = step * w
                    pos[base] += bnx * d
                    pos[base + 1] += bny * d
                    pos[base + 2] += bnz * d
                }
            }

            BrushMode.CARVE -> {
                for (k in 0 until hitCount) {
                    val v = affectedIndices[k]
                    val w = affectedFalloffs[k]
                    val base = v * 3
                    val d = step * w
                    pos[base] -= bnx * d
                    pos[base + 1] -= bny * d
                    pos[base + 2] -= bnz * d
                }
            }

            BrushMode.PULL -> {
                val pullBlend = (strength * dt * 10f).coerceAtMost(0.50f)
                for (k in 0 until hitCount) {
                    val v = affectedIndices[k]
                    val w = affectedFalloffs[k] * pullBlend
                    val base = v * 3
                    pos[base] += (centerX - pos[base]) * w
                    pos[base + 1] += (centerY - pos[base + 1]) * w
                    pos[base + 2] += (centerZ - pos[base + 2]) * w
                }
            }

            BrushMode.SMOOTH -> {
                System.arraycopy(pos, 0, smoothScratchPositions, 0, vCount * 3)
                val relax = (strength * dt * 15f).coerceAtMost(0.65f)
                for (k in 0 until hitCount) {
                    val v = affectedIndices[k]
                    val neighbors = vertexNeighbors[v]
                    if (neighbors.isEmpty()) continue

                    var sx = 0f
                    var sy = 0f
                    var sz = 0f
                    for (nb in neighbors) {
                        val nbBase = nb * 3
                        sx += smoothScratchPositions[nbBase]
                        sy += smoothScratchPositions[nbBase + 1]
                        sz += smoothScratchPositions[nbBase + 2]
                    }
                    val invCount = 1f / neighbors.size
                    val avgX = sx * invCount
                    val avgY = sy * invCount
                    val avgZ = sz * invCount

                    val w = affectedFalloffs[k] * relax
                    val base = v * 3
                    pos[base] += (avgX - smoothScratchPositions[base]) * w
                    pos[base + 1] += (avgY - smoothScratchPositions[base + 1]) * w
                    pos[base + 2] += (avgZ - smoothScratchPositions[base + 2]) * w
                }
            }

            BrushMode.PINCH -> {
                val pinchBlend = (strength * dt * 9f).coerceAtMost(0.45f)
                val liftStep = step * 0.25f
                for (k in 0 until hitCount) {
                    val v = affectedIndices[k]
                    val w = affectedFalloffs[k]
                    val base = v * 3
                    val toCx = centerX - pos[base]
                    val toCy = centerY - pos[base + 1]
                    val toCz = centerZ - pos[base + 2]

                    // Project displacement onto tangent plane (remove normal component)
                    val dotN = toCx * bnx + toCy * bny + toCz * bnz
                    val tanX = toCx - dotN * bnx
                    val tanY = toCy - dotN * bny
                    val tanZ = toCz - dotN * bnz

                    val pScale = w * pinchBlend
                    val lScale = w * liftStep
                    pos[base] += tanX * pScale + bnx * lScale
                    pos[base + 1] += tanY * pScale + bny * lScale
                    pos[base + 2] += tanZ * pScale + bnz * lScale
                }
            }
        }

        return true
    }

    private fun recomputeNormals() {
        val pos = currentMesh.positions
        val norm = currentMesh.normals
        val idx = currentMesh.indices
        val vCount = currentMesh.vertexCount
        val triCount = currentMesh.triangleCount

        norm.fill(0f)

        for (t in 0 until triCount) {
            val tBase = t * 3
            val i0 = idx[tBase]
            val i1 = idx[tBase + 1]
            val i2 = idx[tBase + 2]

            val b0 = i0 * 3
            val b1 = i1 * 3
            val b2 = i2 * 3

            val e1x = pos[b1] - pos[b0]
            val e1y = pos[b1 + 1] - pos[b0 + 1]
            val e1z = pos[b1 + 2] - pos[b0 + 2]

            val e2x = pos[b2] - pos[b0]
            val e2y = pos[b2 + 1] - pos[b0 + 1]
            val e2z = pos[b2 + 2] - pos[b0 + 2]

            val nx = e1y * e2z - e1z * e2y
            val ny = e1z * e2x - e1x * e2z
            val nz = e1x * e2y - e1y * e2x

            norm[b0] += nx; norm[b0 + 1] += ny; norm[b0 + 2] += nz
            norm[b1] += nx; norm[b1 + 1] += ny; norm[b1 + 2] += nz
            norm[b2] += nx; norm[b2 + 1] += ny; norm[b2 + 2] += nz
        }

        for (v in 0 until vCount) {
            val base = v * 3
            val nx = norm[base]
            val ny = norm[base + 1]
            val nz = norm[base + 2]
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                val inv = 1f / len
                norm[base] = nx * inv
                norm[base + 1] = ny * inv
                norm[base + 2] = nz * inv
            } else {
                norm[base] = 0f
                norm[base + 1] = 1f
                norm[base + 2] = 0f
            }
        }
    }

    private fun ensureTopologyBuffers() {
        val vCount = currentMesh.vertexCount
        val triCount = currentMesh.triangleCount
        if (vCount == cachedVertexCount && triCount == cachedTriangleCount) return

        cachedVertexCount = vCount
        cachedTriangleCount = triCount

        if (affectedIndices.size < vCount) {
            affectedIndices = IntArray(vCount)
            affectedFalloffs = FloatArray(vCount)
        }
        if (smoothScratchPositions.size < vCount * 3) {
            smoothScratchPositions = FloatArray(vCount * 3)
        }

        val sets = Array(vCount) { HashSet<Int>(8) }
        val idx = currentMesh.indices
        for (t in 0 until triCount) {
            val base = t * 3
            val i0 = idx[base]
            val i1 = idx[base + 1]
            val i2 = idx[base + 2]
            if (i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount) {
                sets[i0].add(i1); sets[i0].add(i2)
                sets[i1].add(i0); sets[i1].add(i2)
                sets[i2].add(i0); sets[i2].add(i1)
            }
        }
        vertexNeighbors = Array(vCount) { i -> sets[i].toIntArray() }
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        endStroke()
        redoStack.push(currentMesh.deepCopy())
        currentMesh = undoStack.pop()
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        endStroke()
        undoStack.push(currentMesh.deepCopy())
        currentMesh = redoStack.pop()
        return true
    }

    fun reset(newMesh: SculptMeshData) {
        endStroke()
        undoStack.clear()
        redoStack.clear()
        currentMesh = newMesh
        cachedVertexCount = -1
        cachedTriangleCount = -1
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun canRedo(): Boolean = redoStack.isNotEmpty()

    private fun pushStateForUndo() {
        while (undoStack.size >= maxHistorySize) {
            undoStack.removeLast()
        }
        undoStack.push(currentMesh.deepCopy())
        redoStack.clear()
    }
}
