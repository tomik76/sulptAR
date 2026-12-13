package com.tomik76.sulptar.render

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.VertexBuffer
import com.tomik76.sulptar.sculpt.SculptMeshData
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class DynamicClayMeshHolder {
    var vertexBuffer: VertexBuffer? = null
        private set
    var indexBuffer: IndexBuffer? = null
        private set
    var boundingBox: Box = Box(0f, 0f, 0f, 0.2f, 0.2f, 0.2f)
        private set

    private var allocatedVertexCount = 0
    private var allocatedIndexCount = 0
    private var ringCursor = 0
    private var positionRing: Array<FloatBuffer> = emptyArray()
    private var tangentRing: Array<FloatBuffer> = emptyArray()
    private var tangentScratch: FloatArray = FloatArray(0)

    fun initialize(engine: Engine, mesh: SculptMeshData) {
        if (mesh.vertexCount <= 0 || mesh.indices.isEmpty()) return

        dispose(engine)

        allocatedVertexCount = mesh.vertexCount
        allocatedIndexCount = mesh.indices.size
        ringCursor = 0

        positionRing = Array(RING_SIZE) { allocateFloatBuffer(mesh.vertexCount * 3) }
        tangentRing = Array(RING_SIZE) { allocateFloatBuffer(mesh.vertexCount * 4) }
        tangentScratch = FloatArray(mesh.vertexCount * 4)

        val uvBuffer = allocateFloatBuffer(mesh.vertexCount * 2)
        for (i in 0 until mesh.vertexCount) {
            val base = i * 3
            val x = mesh.positions[base]
            val y = mesh.positions[base + 1]
            val z = mesh.positions[base + 2]
            val len = sqrt(x * x + y * y + z * z)
            if (len > 1e-6f) {
                val u = (atan2(z, x) / (2.0 * PI)).toFloat() + 0.5f
                val ny = (y / len).coerceIn(-1f, 1f)
                val v = (acos(ny) / PI).toFloat()
                uvBuffer.put(u)
                uvBuffer.put(v)
            } else {
                uvBuffer.put(0.5f)
                uvBuffer.put(0.5f)
            }
        }
        uvBuffer.flip()

        val vb = VertexBuffer.Builder()
            .vertexCount(mesh.vertexCount)
            .bufferCount(3)
            .attribute(
                VertexBuffer.VertexAttribute.POSITION,
                SLOT_POSITION,
                VertexBuffer.AttributeType.FLOAT3,
                0,
                3 * Float.SIZE_BYTES
            )
            .attribute(
                VertexBuffer.VertexAttribute.TANGENTS,
                SLOT_TANGENTS,
                VertexBuffer.AttributeType.FLOAT4,
                0,
                4 * Float.SIZE_BYTES
            )
            .attribute(
                VertexBuffer.VertexAttribute.UV0,
                SLOT_UV0,
                VertexBuffer.AttributeType.FLOAT2,
                0,
                2 * Float.SIZE_BYTES
            )
            .build(engine)

        vb.setBufferAt(engine, SLOT_UV0, uvBuffer)

        val idxBuf = ByteBuffer
            .allocateDirect(mesh.indices.size * Int.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
        idxBuf.put(mesh.indices)
        idxBuf.flip()

        val ib = IndexBuffer.Builder()
            .indexCount(mesh.indices.size)
            .bufferType(IndexBuffer.Builder.IndexType.UINT)
            .build(engine)
        ib.setBuffer(engine, idxBuf)

        vertexBuffer = vb
        indexBuffer = ib

        uploadDynamicAttributes(engine, vb, mesh)
    }

    fun updateVertices(engine: Engine, mesh: SculptMeshData) {
        if (mesh.vertexCount <= 0 || mesh.indices.isEmpty()) return

        val vb = vertexBuffer
        if (vb == null || mesh.vertexCount != allocatedVertexCount || mesh.indices.size != allocatedIndexCount) {
            initialize(engine, mesh)
            return
        }

        uploadDynamicAttributes(engine, vb, mesh)
    }

    fun dispose(engine: Engine) {
        vertexBuffer?.let { runCatching { engine.destroyVertexBuffer(it) } }
        indexBuffer?.let { runCatching { engine.destroyIndexBuffer(it) } }
        vertexBuffer = null
        indexBuffer = null
        allocatedVertexCount = 0
        allocatedIndexCount = 0
        positionRing = emptyArray()
        tangentRing = emptyArray()
        tangentScratch = FloatArray(0)
    }

    private fun uploadDynamicAttributes(engine: Engine, vb: VertexBuffer, mesh: SculptMeshData) {
        ringCursor = (ringCursor + 1) % RING_SIZE

        val posBuf = positionRing[ringCursor]
        posBuf.clear()
        posBuf.put(mesh.positions, 0, mesh.vertexCount * 3)
        posBuf.flip()
        vb.setBufferAt(engine, SLOT_POSITION, posBuf)

        for (i in 0 until mesh.vertexCount) {
            val nBase = i * 3
            val qBase = i * 4
            packNormalToTangentQuaternion(
                nxIn = mesh.normals[nBase],
                nyIn = mesh.normals[nBase + 1],
                nzIn = mesh.normals[nBase + 2],
                out = tangentScratch,
                outOffset = qBase
            )
        }

        val tanBuf = tangentRing[ringCursor]
        tanBuf.clear()
        tanBuf.put(tangentScratch, 0, mesh.vertexCount * 4)
        tanBuf.flip()
        vb.setBufferAt(engine, SLOT_TANGENTS, tanBuf)

        updateBoundingBox(mesh)
    }

    private fun updateBoundingBox(mesh: SculptMeshData) {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        val pos = mesh.positions
        for (i in 0 until mesh.vertexCount) {
            val base = i * 3
            val x = pos[base]
            val y = pos[base + 1]
            val z = pos[base + 2]
            minX = min(minX, x)
            minY = min(minY, y)
            minZ = min(minZ, z)
            maxX = max(maxX, x)
            maxY = max(maxY, y)
            maxZ = max(maxZ, z)
        }

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val hx = max((maxX - minX) * 0.5f, 0.01f)
        val hy = max((maxY - minY) * 0.5f, 0.01f)
        val hz = max((maxZ - minZ) * 0.5f, 0.01f)
        boundingBox = Box(cx, cy, cz, hx, hy, hz)
    }

    private fun allocateFloatBuffer(floatCount: Int): FloatBuffer {
        return ByteBuffer
            .allocateDirect(floatCount * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
    }

    companion object {
        private const val SLOT_POSITION = 0
        private const val SLOT_TANGENTS = 1
        private const val SLOT_UV0 = 2
        private const val RING_SIZE = 3

        internal fun packNormalToTangentQuaternion(
            nxIn: Float,
            nyIn: Float,
            nzIn: Float,
            out: FloatArray,
            outOffset: Int
        ) {
            val nLen = sqrt(nxIn * nxIn + nyIn * nyIn + nzIn * nzIn)
            val nx: Float
            val ny: Float
            val nz: Float
            if (nLen > 1e-6f) {
                val inv = 1f / nLen
                nx = nxIn * inv
                ny = nyIn * inv
                nz = nzIn * inv
            } else {
                nx = 0f
                ny = 1f
                nz = 0f
            }

            // Pick a reference vector not collinear with N, then T = normalize(up x N)
            val upX: Float
            val upY: Float
            val upZ: Float
            if (abs(nz) < 0.999f) {
                upX = 0f; upY = 0f; upZ = 1f
            } else {
                upX = 1f; upY = 0f; upZ = 0f
            }

            val rawTx = upY * nz - upZ * ny
            val rawTy = upZ * nx - upX * nz
            val rawTz = upX * ny - upY * nx
            val tInv = 1f / max(sqrt(rawTx * rawTx + rawTy * rawTy + rawTz * rawTz), 1e-6f)
            val tx = rawTx * tInv
            val ty = rawTy * tInv
            val tz = rawTz * tInv

            // B = N x T -> guarantees right-handed orthonormal frame [T | B | N]
            val bx = ny * tz - nz * ty
            val by = nz * tx - nx * tz
            val bz = nx * ty - ny * tx

            // Rotation matrix columns: col0=T, col1=B, col2=N
            val m00 = tx; val m01 = bx; val m02 = nx
            val m10 = ty; val m11 = by; val m12 = ny
            val m20 = tz; val m21 = bz; val m22 = nz

            val trace = m00 + m11 + m22
            var qx: Float
            var qy: Float
            var qz: Float
            var qw: Float

            if (trace > 0f) {
                val s = 2f * sqrt(trace + 1f)
                qw = 0.25f * s
                qx = (m21 - m12) / s
                qy = (m02 - m20) / s
                qz = (m10 - m01) / s
            } else if (m00 > m11 && m00 > m22) {
                val s = 2f * sqrt(1f + m00 - m11 - m22)
                qw = (m21 - m12) / s
                qx = 0.25f * s
                qy = (m01 + m10) / s
                qz = (m02 + m20) / s
            } else if (m11 > m22) {
                val s = 2f * sqrt(1f + m11 - m00 - m22)
                qw = (m02 - m20) / s
                qx = (m01 + m10) / s
                qy = 0.25f * s
                qz = (m12 + m21) / s
            } else {
                val s = 2f * sqrt(1f + m22 - m00 - m11)
                qw = (m10 - m01) / s
                qx = (m02 + m20) / s
                qy = (m12 + m21) / s
                qz = 0.25f * s
            }

            val qInv = 1f / max(sqrt(qx * qx + qy * qy + qz * qz + qw * qw), 1e-6f)
            out[outOffset] = qx * qInv
            out[outOffset + 1] = qy * qInv
            out[outOffset + 2] = qz * qInv
            out[outOffset + 3] = qw * qInv
        }
    }
}
