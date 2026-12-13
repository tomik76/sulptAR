package com.tomik76.sulptar.render

import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.VertexBuffer
import com.tomik76.sulptar.sculpt.SculptMeshData

class DynamicClayMeshHolder {
    var vertexBuffer: VertexBuffer? = null
        private set
    var indexBuffer: IndexBuffer? = null
        private set

    fun initialize(engine: Engine, mesh: SculptMeshData) {
        // TODO(sulptAR): Create Filament VertexBuffer and IndexBuffer from mesh data.
    }

    fun updateVertices(engine: Engine, mesh: SculptMeshData) {
        // TODO(sulptAR): Update Filament VertexBuffer buffer data in-place efficiently.
    }

    fun dispose(engine: Engine) {
        // TODO(sulptAR): Destroy VertexBuffer and IndexBuffer safely, releasing Filament resources.
        vertexBuffer = null
        indexBuffer = null
    }
}
