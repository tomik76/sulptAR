package com.tomik76.sulptar.sculpt

import java.util.Locale

object ObjExporter {
    fun exportToObj(mesh: SculptMeshData): String {
        val sb = StringBuilder(mesh.vertexCount * 64 + mesh.triangleCount * 32)
        sb.append("# Wavefront OBJ exported from sulptAR\n")
        sb.append("o sculpt_clay\n")

        val pos = mesh.positions
        for (i in 0 until mesh.vertexCount) {
            val base = i * 3
            sb.append(
                String.format(
                    Locale.US,
                    "v %.6f %.6f %.6f\n",
                    pos[base],
                    pos[base + 1],
                    pos[base + 2]
                )
            )
        }

        val norm = mesh.normals
        for (i in 0 until mesh.vertexCount) {
            val base = i * 3
            sb.append(
                String.format(
                    Locale.US,
                    "vn %.6f %.6f %.6f\n",
                    norm[base],
                    norm[base + 1],
                    norm[base + 2]
                )
            )
        }

        val idx = mesh.indices
        for (t in 0 until mesh.triangleCount) {
            val base = t * 3
            val i0 = idx[base] + 1
            val i1 = idx[base + 1] + 1
            val i2 = idx[base + 2] + 1
            sb.append("f ")
                .append(i0).append("//").append(i0).append(' ')
                .append(i1).append("//").append(i1).append(' ')
                .append(i2).append("//").append(i2).append('\n')
        }

        return sb.toString()
    }
}
