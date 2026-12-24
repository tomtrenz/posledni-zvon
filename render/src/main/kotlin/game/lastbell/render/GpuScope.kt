package game.lastbell.render

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.VertexBuffer

internal class GpuMesh(val vertices: VertexBuffer, val indices: IndexBuffer, val bounds: Box)

/** How a mesh takes part in a frame. */
internal class DrawOptions(
    val castShadows: Boolean = true,
    val receiveShadows: Boolean = true,
    val culling: Boolean = true,
    val fog: Boolean = true,
    /** 0 is drawn first, 7 last. */
    val priority: Int = 4,
    val bones: Int = 0,
    val bounds: Box? = null,
)

/**
 * Owns GPU objects that live and die together: everything made here goes away in [destroy], in the
 * order the engine asks for. Component instances are looked up on each use because Filament may
 * reorder them between frames.
 */
internal class GpuScope(val engine: Engine, private val scene: Scene) {
    private val entities = ArrayList<Int>()
    private val instances = ArrayList<MaterialInstance>()
    private val meshes = ArrayList<GpuMesh>()
    private val textures = ArrayList<Texture>()

    fun upload(data: MeshData): GpuMesh {
        val stride = if (data.skinned) MeshData.SKINNED_STRIDE else MeshData.STRIDE
        val builder = VertexBuffer.Builder()
            .bufferCount(1)
            .vertexCount(data.vertexCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, stride)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, MeshData.TANGENT_OFFSET, stride)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 0, VertexBuffer.AttributeType.UBYTE4, MeshData.COLOR_OFFSET, stride)
            .normalized(VertexBuffer.VertexAttribute.COLOR)
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, MeshData.UV_OFFSET, stride)
        if (data.skinned) {
            builder
                .attribute(VertexBuffer.VertexAttribute.BONE_INDICES, 0, VertexBuffer.AttributeType.UBYTE4, MeshData.BONE_OFFSET, stride)
                .attribute(VertexBuffer.VertexAttribute.BONE_WEIGHTS, 0, VertexBuffer.AttributeType.UBYTE4, MeshData.WEIGHT_OFFSET, stride)
                .normalized(VertexBuffer.VertexAttribute.BONE_WEIGHTS)
        }
        val vertices = builder.build(engine)
        vertices.setBufferAt(engine, 0, data.vertices)
        val indices = IndexBuffer.Builder()
            .indexCount(data.indexCount)
            .bufferType(if (data.wideIndices) IndexBuffer.Builder.IndexType.UINT else IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        indices.setBuffer(engine, data.indices)
        val lo = data.min
        val hi = data.max
        val bounds = Box(
            (lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2,
            // Never empty, or Filament refuses the renderable.
            (hi[0] - lo[0]) / 2 + 0.01f, (hi[1] - lo[1]) / 2 + 0.01f, (hi[2] - lo[2]) / 2 + 0.01f,
        )
        return track(vertices, indices, bounds)
    }

    fun track(vertices: VertexBuffer, indices: IndexBuffer, bounds: Box) = GpuMesh(vertices, indices, bounds).also(meshes::add)

    fun texture(texture: Texture): Texture = texture.also(textures::add)

    fun instance(material: Material): MaterialInstance = material.createInstance().also(instances::add)

    fun entity(): Int = EntityManager.get().create().also(entities::add)

    fun renderable(mesh: GpuMesh, material: MaterialInstance, o: DrawOptions = DrawOptions()): Int {
        val entity = entity()
        val builder = RenderableManager.Builder(1)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, mesh.vertices, mesh.indices)
            .material(0, material)
            .boundingBox(o.bounds ?: mesh.bounds)
            .culling(o.culling)
            .castShadows(o.castShadows)
            .receiveShadows(o.receiveShadows)
            .fog(o.fog)
            .priority(o.priority)
        if (o.bones > 0) builder.skinning(o.bones)
        builder.build(engine, entity)
        scene.addEntity(entity)
        return entity
    }

    fun place(entity: Int, matrix: FloatArray) {
        val transforms = engine.transformManager
        transforms.setTransform(transforms.getInstance(entity), matrix)
    }

    fun show(entity: Int, visible: Boolean) = if (visible) scene.addEntity(entity) else scene.remove(entity)

    fun destroy() {
        val manager = EntityManager.get()
        for (e in entities) {
            scene.remove(e)
            engine.destroyEntity(e)
            manager.destroy(e)
        }
        instances.forEach(engine::destroyMaterialInstance)
        for (m in meshes) {
            engine.destroyVertexBuffer(m.vertices)
            engine.destroyIndexBuffer(m.indices)
        }
        textures.forEach(engine::destroyTexture)
        entities.clear(); instances.clear(); meshes.clear(); textures.clear()
    }
}
