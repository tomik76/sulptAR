package com.tomik76.sulptar.sculpt

object IcosphereGenerator {
    fun generate(radiusMeters: Float, subdivisions: Int): SculptMeshData {
        // TODO(sulptAR): Implement full icosphere subdivision generator algorithm.
        // Returning a simple placeholder tetrahedron/cube mesh for initial skeleton compilation.
        val r = radiusMeters
        val positions = floatArrayOf(
            0f, r, 0f,
            -r, -r, r,
            r, -r, r,
            0f, -r, -r
        )
        val normals = floatArrayOf(
            0f, 1f, 0f,
            -0.577f, -0.577f, 0.577f,
            0.577f, -0.577f, 0.577f,
            0f, -0.577f, -0.577f
        )
        val indices = intArrayOf(
            0, 1, 2,
            0, 2, 3,
            0, 3, 1,
            1, 3, 2
        )
        return SculptMeshData(
            positions = positions,
            normals = normals,
            indices = indices,
            vertexCount = 4,
            triangleCount = 4
        )
    }
}
