package game.lastbell.render

import com.google.android.filament.Box
import com.google.android.filament.IndexBuffer
import com.google.android.filament.RenderableManager
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Draws a [ParticlePool] with one call. */
internal class ParticleView(
    private val gpu: GpuScope, materials: MaterialLibrary, atmosphere: Atmosphere, private val pool: ParticlePool,
) {
    private val bytes = pool.capacity * 4 * STRIDE
    // The driver thread reads a buffer some frames after it was handed over, so they take turns.
    private val buffers = Array(5) { ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()) }
    private val floats = Array(buffers.size) { buffers[it].asFloatBuffer() }
    private var turn = 0
    private val mesh = quads()
    private val entity = materials[MaterialSpecs.PARTICLES]?.let {
        gpu.renderable(
            mesh, gpu.instance(it).also(atmosphere::bindNoise),
            DrawOptions(castShadows = false, receiveShadows = false, culling = false, priority = 6),
        )
    }
    private var shown = true

    private fun quads(): GpuMesh {
        val vertices = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(pool.capacity * 4)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, STRIDE)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.FLOAT4, 12, STRIDE)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 28, STRIDE)
            .build(gpu.engine)
        val data = ByteBuffer.allocateDirect(pool.capacity * 12).order(ByteOrder.nativeOrder())
        for (i in 0 until pool.capacity) {
            val v = i * 4
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) data.putShort((v + k).toShort())
        }
        data.flip()
        val indices = IndexBuffer.Builder()
            .indexCount(pool.capacity * 6)
            .bufferType(IndexBuffer.Builder.IndexType.USHORT)
            .build(gpu.engine)
        indices.setBuffer(gpu.engine, data)
        return gpu.track(vertices, indices, Box(0f, 0f, 0f, 500f, 500f, 500f))
    }

    fun update(camera: CameraRig) {
        val e = entity ?: return
        val m = camera.matrix
        val out = floats[turn]
        out.clear()
        val count = pool.write(out, m[0], m[1], m[2], m[4], m[5], m[6])
        val visible = count > 0
        if (visible != shown) {
            shown = visible
            gpu.show(e, visible)
        }
        if (!visible) return
        val buffer = buffers[turn]
        turn = (turn + 1) % buffers.size
        val used = count * 4 * STRIDE
        buffer.clear()
        buffer.limit(used)
        mesh.vertices.setBufferAt(gpu.engine, 0, buffer, 0, used)
        val manager = gpu.engine.renderableManager
        manager.setGeometryAt(
            manager.getInstance(e), 0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertices, mesh.indices, 0, count * 6,
        )
    }

    private companion object { const val STRIDE = ParticlePool.FLOATS * 4 }
}
