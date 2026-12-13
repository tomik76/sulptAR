package com.tomik76.sulptar.sculpt

data class SculptMeshData(
    val positions: FloatArray,
    val normals: FloatArray,
    val indices: IntArray,
    val vertexCount: Int,
    val triangleCount: Int
) {
    fun deepCopy(): SculptMeshData {
        return SculptMeshData(
            positions = positions.clone(),
            normals = normals.clone(),
            indices = indices.clone(),
            vertexCount = vertexCount,
            triangleCount = triangleCount
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as SculptMeshData

        if (vertexCount != other.vertexCount) return false
        if (triangleCount != other.triangleCount) return false
        if (!positions.contentEquals(other.positions)) return false
        if (!normals.contentEquals(other.normals)) return false
        if (!indices.contentEquals(other.indices)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = positions.contentHashCode()
        result = 31 * result + normals.contentHashCode()
        result = 31 * result + indices.contentHashCode()
        result = 31 * result + vertexCount
        result = 31 * result + triangleCount
        return result
    }
}
