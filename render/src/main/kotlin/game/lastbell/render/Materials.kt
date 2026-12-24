package game.lastbell.render

import android.util.Log
import com.google.android.filament.Engine
import com.google.android.filament.Material
import com.google.android.filament.filamat.MaterialBuilder
import game.lastbell.core.Surface
import java.io.File
import java.nio.ByteBuffer

internal const val TAG = "LastBellRender"

/** A material as source: [describe] adds everything that differs from the common settings. */
internal class MaterialSpec(
    val name: String,
    /** Changes whenever the result would; part of the cache key together with [MaterialCompiler.VERSION]. */
    source: String,
    val skinned: Boolean = false,
    val describe: MaterialBuilder.() -> MaterialBuilder,
) {
    val fileName = "$name-${Integer.toHexString(source.hashCode())}.filamat"
}

internal object MaterialSpecs {
    const val PAINTED = "painted"
    const val SEA = "sea"
    const val SKY = "sky"
    const val PARTICLES = "particles"

    fun nameOf(surface: Surface) = "surface-" + SurfaceStyle.of(surface).name

    private val noise = MaterialBuilder.SamplerType.SAMPLER_2D

    val all: List<MaterialSpec> = Surface.entries.map { surface ->
        val style = SurfaceStyle.of(surface)
        MaterialSpec(nameOf(surface), style.fragment + SurfaceStyle.vertex) {
            shading(MaterialBuilder.Shading.LIT)
                .parameter("noise", noise)
                .require(MaterialBuilder.VertexAttribute.COLOR)
                .require(MaterialBuilder.VertexAttribute.UV0)
                .variable(MaterialBuilder.Variable.CUSTOM0, "objectPosition")
                .materialVertex(SurfaceStyle.vertex)
                .material(style.fragment)
        }
    } + listOf(
        MaterialSpec(PAINTED, PaintedShader.fragment, skinned = true) {
            shading(MaterialBuilder.Shading.LIT)
                .parameter("lamp", MaterialBuilder.UniformType.FLOAT3)
                .parameter("flash", MaterialBuilder.UniformType.FLOAT4)
                .parameter("rim", MaterialBuilder.UniformType.FLOAT)
                .parameter("wear", MaterialBuilder.UniformType.FLOAT)
                .require(MaterialBuilder.VertexAttribute.COLOR)
                .require(MaterialBuilder.VertexAttribute.UV0)
                .doubleSided(true)
                .material(PaintedShader.fragment)
        },
        MaterialSpec(SEA, SeaShader.vertex + SeaShader.fragment) {
            shading(MaterialBuilder.Shading.UNLIT)
                .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                .depthWrite(true)
                .parameter("noise", noise)
                .parameter("foam", SeaShader.FOAM_BOXES, MaterialBuilder.UniformType.FLOAT4)
                .materialVertex(SeaShader.vertex)
                .material(SeaShader.fragment)
        },
        MaterialSpec(SKY, SkyShader.fragment) {
            shading(MaterialBuilder.Shading.UNLIT)
                .culling(MaterialBuilder.CullingMode.NONE)
                .depthWrite(false)
                .parameter("noise", noise)
                .material(SkyShader.fragment)
        },
        MaterialSpec(PARTICLES, ParticleShader.fragment) {
            shading(MaterialBuilder.Shading.UNLIT)
                .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                .culling(MaterialBuilder.CullingMode.NONE)
                .depthWrite(false)
                .parameter("noise", noise)
                .require(MaterialBuilder.VertexAttribute.COLOR)
                .require(MaterialBuilder.VertexAttribute.UV0)
                .material(ParticleShader.fragment)
        },
    )
}

/**
 * Compiles materials on the phone and keeps the packages in the cache directory. Independent of any
 * Engine, so it runs on a worker thread.
 */
internal class MaterialCompiler(cacheDir: File) {
    private val folder = File(cacheDir, FOLDER_PREFIX + VERSION)

    init {
        cacheDir.listFiles { f -> f.name.startsWith(FOLDER_PREFIX) && f.name != folder.name }?.forEach { it.deleteRecursively() }
        folder.mkdirs()
    }

    /** Package bytes by material name. Materials that do not compile are missing and logged. */
    fun load(specs: List<MaterialSpec>): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        val missing = ArrayList<MaterialSpec>()
        for (spec in specs) {
            val cached = File(folder, spec.fileName)
            val bytes = if (cached.isFile && cached.length() > 0) runCatching { cached.readBytes() }.getOrNull() else null
            if (bytes != null) out[spec.name] = bytes else missing += spec
        }
        if (missing.isNotEmpty()) out += compile(missing)
        return out
    }

    /** Compiles again even if a cached package exists, for one that the engine refused. */
    fun recompile(spec: MaterialSpec): ByteArray? {
        File(folder, spec.fileName).delete()
        return compile(listOf(spec))[spec.name]
    }

    private fun compile(specs: List<MaterialSpec>): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        MaterialBuilder.init()
        try {
            for (spec in specs) {
                val start = System.nanoTime()
                val bytes = runCatching { compile(spec) }
                    .onFailure { Log.e(TAG, "Material '${spec.name}': compiler failed", it) }
                    .getOrNull() ?: continue
                Log.i(TAG, "Material '${spec.name}': ${bytes.size / 1024} KiB in ${(System.nanoTime() - start) / 1_000_000} ms")
                out[spec.name] = bytes
                store(spec, bytes)
            }
        } finally {
            MaterialBuilder.shutdown()
        }
        return out
    }

    private fun compile(spec: MaterialSpec): ByteArray? {
        var unused = Material.UserVariantFilterBit.VSM or Material.UserVariantFilterBit.SSR or
            Material.UserVariantFilterBit.STE or Material.UserVariantFilterBit.MOTION_VECTORS
        if (!spec.skinned) unused = unused or Material.UserVariantFilterBit.SKINNING
        val result = spec.describe(
            MaterialBuilder()
                .name(spec.name)
                .platform(MaterialBuilder.Platform.MOBILE)
                .targetApi(MaterialBuilder.TargetApi.OPENGL)
                .optimization(MaterialBuilder.Optimization.NONE)
                .flipUV(false)
                .variantFilter(unused),
        ).build()
        if (!result.isValid) {
            Log.e(TAG, "Material '${spec.name}' does not compile. The GLSL errors are above, under the tag Filament.")
            return null
        }
        val buffer = result.buffer
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }

    private fun store(spec: MaterialSpec, bytes: ByteArray) {
        runCatching {
            val temporary = File(folder, spec.fileName + ".tmp")
            temporary.writeBytes(bytes)
            check(temporary.renameTo(File(folder, spec.fileName))) { "rename failed" }
        }.onFailure { Log.w(TAG, "Material '${spec.name}' could not be cached", it) }
    }

    companion object {
        /** Raise the last number when the build settings above change; sources are hashed anyway. */
        const val VERSION = "1.82.0-1"
        private const val FOLDER_PREFIX = "filamat-"
    }
}

/** Compiled materials of one engine. */
internal class MaterialLibrary(
    private val engine: Engine,
    packages: Map<String, ByteArray>,
    compiler: MaterialCompiler,
) {
    private val materials = HashMap<String, Material>()

    init {
        for (spec in MaterialSpecs.all) {
            // A package can be refused when the cache is damaged. One that never compiled is not retried.
            val material = packages[spec.name]?.let { bytes ->
                create(spec.name, bytes) ?: compiler.recompile(spec)?.let { create(spec.name, it) }
            }
            if (material != null) materials[spec.name] = material
            else Log.e(TAG, "Material '${spec.name}' is unavailable; whatever uses it will not be drawn")
        }
    }

    private fun create(name: String, bytes: ByteArray): Material? =
        runCatching { Material.Builder().payload(ByteBuffer.wrap(bytes), bytes.size).build(engine) }
            .onFailure { Log.e(TAG, "Material '$name': the engine refused the package", it) }
            .getOrNull()

    operator fun get(name: String): Material? = materials[name]

    fun destroy() {
        materials.values.forEach(engine::destroyMaterial)
        materials.clear()
    }
}
