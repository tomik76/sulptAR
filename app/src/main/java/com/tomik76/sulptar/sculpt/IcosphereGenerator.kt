package com.tomik76.sulptar.sculpt

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object IcosphereGenerator {
    fun generate(radiusMeters: Float, subdivisions: Int): SculptMeshData {
        val clampedSubdivisions = subdivisions.coerceIn(0, 5)
        val vertices = ArrayList<Float>(12 * 3)
        val normals = ArrayList<Float>(12 * 3)

        fun addUnitVertex(x: Float, y: Float, z: Float): Int {
            val len = max(sqrt(x * x + y * y + z * z), 1e-6f)
            val nx = x / len
            val ny = y / len
            val nz = z / len
            normals.add(nx)
            normals.add(ny)
            normals.add(nz)
            vertices.add(nx * radiusMeters)
            vertices.add(ny * radiusMeters)
            vertices.add(nz * radiusMeters)
            return (vertices.size / 3) - 1
        }

        val t = ((1.0 + sqrt(5.0)) / 2.0).toFloat()

        // 12 vertices of a regular icosahedron
        addUnitVertex(-1f,  t,  0f) // 0
        addUnitVertex( 1f,  t,  0f) // 1
        addUnitVertex(-1f, -t,  0f) // 2
        addUnitVertex( 1f, -t,  0f) // 3

        addUnitVertex( 0f, -1f,  t) // 4
        addUnitVertex( 0f,  1f,  t) // 5
        addUnitVertex( 0f, -1f, -t) // 6
        addUnitVertex( 0f,  1f, -t) // 7

        addUnitVertex( t,  0f, -1f) // 8
        addUnitVertex( t,  0f,  1f) // 9
        addUnitVertex(-t,  0f, -1f) // 10
        addUnitVertex(-t,  0f,  1f) // 11

        // 20 outward-facing CCW triangles
        var faces = intArrayOf(
            0, 11, 5,
            0, 5, 1,
            0, 1, 7,
            0, 7, 10,
            0, 10, 11,

            1, 5, 9,
            5, 11, 4,
            11, 10, 2,
            10, 7, 6,
            7, 1, 8,

            3, 9, 4,
            3, 4, 2,
            3, 2, 6,
            3, 6, 8,
            3, 8, 9,

            4, 9, 5,
            2, 4, 11,
            6, 2, 10,
            8, 6, 7,
            9, 8, 1
        )

        val midpointCache = HashMap<Long, Int>()

        fun getMidpointIndex(i1: Int, i2: Int): Int {
            val low = min(i1, i2).toLong()
            val high = max(i1, i2).toLong()
            val key = (low shl 32) or (high and 0xFFFFFFFFL)
            midpointCache[key]?.let { return it }

            val b1 = i1 * 3
            val b2 = i2 * 3
            val mx = (normals[b1] + normals[b2]) * 0.5f
            val my = (normals[b1 + 1] + normals[b2 + 1]) * 0.5f
            val mz = (normals[b1 + 2] + normals[b2 + 2]) * 0.5f
            val idx = addUnitVertex(mx, my, mz)
            midpointCache[key] = idx
            return idx
        }

        repeat(clampedSubdivisions) {
            val triCount = faces.size / 3
            val nextFaces = IntArray(triCount * 4 * 3)
            var cursor = 0
            for (f in 0 until triCount) {
                val i0 = faces[f * 3]
                val i1 = faces[f * 3 + 1]
                val i2 = faces[f * 3 + 2]

                val m01 = getMidpointIndex(i0, i1)
                val m12 = getMidpointIndex(i1, i2)
                val m20 = getMidpointIndex(i2, i0)

                nextFaces[cursor++] = i0;  nextFaces[cursor++] = m01; nextFaces[cursor++] = m20
                nextFaces[cursor++] = i1;  nextFaces[cursor++] = m12; nextFaces[cursor++] = m01
                nextFaces[cursor++] = i2;  nextFaces[cursor++] = m20; nextFaces[cursor++] = m12
                nextFaces[cursor++] = m01; nextFaces[cursor++] = m12; nextFaces[cursor++] = m20
            }
            faces = nextFaces
        }

        val vertexCount = vertices.size / 3
        val triangleCount = faces.size / 3

        return SculptMeshData(
            positions = vertices.toFloatArray(),
            normals = normals.toFloatArray(),
            indices = faces,
            vertexCount = vertexCount,
            triangleCount = triangleCount
        )
    }
}
