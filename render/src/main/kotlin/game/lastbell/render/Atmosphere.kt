package game.lastbell.render

import com.google.android.filament.Box
import com.google.android.filament.ColorGrading
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import java.nio.ByteBuffer
import kotlin.math.abs

/** Pixels made on the worker thread for [Atmosphere]. */
internal class SkyPixels {
    val noise: List<ByteBuffer> = NoiseTexture.levels()
    val cube: List<ByteBuffer> = List(SkyModel.CUBE_LEVELS, SkyModel::cubeLevel)
}

/**
 * What stays the same from level to level: sun, ambient light, fog, lens and the shared noise
 * texture. The sky dome and the sea are drawn here too, because they belong to the light.
 */
internal class Atmosphere(private val host: FilamentHost, private val settings: RenderQuality, pixels: SkyPixels) {
    private val engine = host.engine
    private val view = host.view
    private val gpu = GpuScope(engine, host.scene)
    private val sampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT,
    ).apply { setAnisotropy(if (settings == RenderQuality.LOW) 1f else 4f) }

    private val noise = gpu.texture(
        Texture.Builder()
            .width(NoiseTexture.SIZE).height(NoiseTexture.SIZE).levels(NoiseTexture.LEVELS)
            .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8)
            .build(engine),
    )
    private val cube = gpu.texture(
        Texture.Builder()
            .width(SkyModel.CUBE_SIZE).height(SkyModel.CUBE_SIZE).levels(SkyModel.CUBE_LEVELS)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP).format(Texture.InternalFormat.RGBA16F)
            .build(engine),
    )
    private val ambient: IndirectLight
    private val grading: ColorGrading
    private val fog = View.FogOptions()
    private var fogHeight = Float.MAX_VALUE

    init {
        pixels.noise.forEachIndexed { level, data ->
            noise.setImage(engine, level, Texture.PixelBufferDescriptor(data, Texture.Format.RGBA, Texture.Type.UBYTE))
        }
        pixels.cube.forEachIndexed { level, data ->
            val size = SkyModel.CUBE_SIZE shr level
            val faces = Texture.PixelBufferDescriptor(data, Texture.Format.RGBA, Texture.Type.FLOAT)
            cube.setImage(engine, level, 0, 0, 0, size, size, 6, faces)
        }
        ambient = IndirectLight.Builder()
            .reflections(cube)
            .irradiance(2, SkyModel.ambient)
            .intensity(1f)
            .build(engine)
        host.scene.indirectLight = ambient
        sun()
        grading = ColorGrading.Builder()
            .quality(ColorGrading.QualityLevel.MEDIUM)
            .toneMapper(ToneMapper.ACESLegacy())
            .exposure(0.10f)
            .contrast(1.05f)
            .vibrance(1.12f)
            .build(engine)
        view.colorGrading = grading
        lens()
    }

    private fun sun() {
        val d = Palette.sunDirection
        val c = Palette.sunLight
        val shadows = LightManager.ShadowOptions().apply {
            mapSize = settings.shadowMapSize
            shadowCascades = settings.shadowCascades
            shadowFar = 46f
            stable = true
            constantBias = 0.002f
            normalBias = 1.2f
        }
        val entity = gpu.entity()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(c.r, c.g, c.b)
            .intensity(Palette.SUN_INTENSITY)
            .direction(-d[0], -d[1], -d[2])
            .castShadows(true)
            .shadowOptions(shadows)
            .build(engine, entity)
        host.scene.addEntity(entity)
    }

    private fun lens() {
        view.bloomOptions = View.BloomOptions().apply {
            enabled = settings.bloom
            strength = 0.13f
            resolution = settings.bloomResolution
            levels = 6
            threshold = true
            quality = View.QualityLevel.LOW
        }
        view.vignetteOptions = View.VignetteOptions().apply {
            enabled = true
            midPoint = 0.62f
            roundness = 0.6f
            feather = 0.75f
            color = floatArrayOf(0.02f, 0.03f, 0.05f, 1f)
        }
        view.multiSampleAntiAliasingOptions = View.MultiSampleAntiAliasingOptions().apply {
            enabled = settings.msaa > 1
            sampleCount = settings.msaa
        }
        view.antiAliasing = if (settings.fxaa) View.AntiAliasing.FXAA else View.AntiAliasing.NONE
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply {
            enabled = settings.dynamicResolution
            minScale = 0.6f
            homogeneousScaling = true
            quality = View.QualityLevel.MEDIUM
        }
        view.ambientOcclusionOptions = View.AmbientOcclusionOptions().apply {
            enabled = settings.ambientOcclusion
            radius = 0.45f
            intensity = 1.1f
        }
        view.renderQuality = View.RenderQuality().apply { hdrColorBuffer = View.QualityLevel.MEDIUM }
        // Shadow variants other than PCF are left out of the materials.
        view.shadowType = View.ShadowType.PCF
        view.isShadowingEnabled = true
        fog.apply {
            enabled = true
            distance = 12f
            density = 0.0105f
            heightFalloff = 0.045f
            maximumOpacity = 0.97f
            color = floatArrayOf(0.92f, 0.94f, 1f)
            // Fog takes the colour of the sky behind it, so far roofs sink into the sunset.
            skyColor = cube
        }
    }

    /** Hands the shared noise texture to a material that has a `noise` parameter. */
    fun bindNoise(m: MaterialInstance) = m.setParameter("noise", noise, sampler)

    fun update(time: Float, waterY: Float, bellX: Float, bellZ: Float, bellRadius: Float, bellStrength: Float) {
        // The noise tiles every few metres, so a long session cannot wear out the float precision.
        view.setMaterialGlobal(0, time % 3600f, waterY, 0.55f, 0f)
        view.setMaterialGlobal(1, bellX, bellZ, bellRadius, bellStrength)
        if (abs(waterY - fogHeight) > 0.2f) {
            fogHeight = waterY
            fog.height = waterY
            view.fogOptions = fog
        }
    }

    fun destroy() {
        fog.skyColor = null
        view.fogOptions = View.FogOptions()
        view.colorGrading = null
        host.scene.indirectLight = null
        engine.destroyColorGrading(grading)
        engine.destroyIndirectLight(ambient)
        gpu.destroy()
    }
}

/** Sky dome and sea of one level. Both travel with the camera or the player. */
internal class Backdrop(
    private val gpu: GpuScope, materials: MaterialLibrary, atmosphere: Atmosphere, level: LevelGeometry,
) {
    private val seaMaterial = materials[MaterialSpecs.SEA]?.let(gpu::instance)?.also(atmosphere::bindNoise)
    private val skyMaterial = materials[MaterialSpecs.SKY]?.let(gpu::instance)?.also(atmosphere::bindNoise)
    private val sea = seaMaterial?.let {
        gpu.renderable(
            gpu.upload(level.sea), it,
            DrawOptions(castShadows = false, receiveShadows = false, priority = 4, bounds = Box(0f, 0f, 0f, 420f, 2f, 420f)),
        )
    }
    private val sky = skyMaterial?.let {
        gpu.renderable(
            gpu.upload(level.sky), it,
            DrawOptions(castShadows = false, receiveShadows = false, culling = false, fog = false, priority = 7),
        )
    }
    private val foam = FloatArray(SeaShader.FOAM_BOXES * 4)
    private val matrix = FloatArray(16)

    fun update(camera: CameraRig, x: Float, z: Float, waterY: Float, solids: SolidIndex) {
        sky?.let { gpu.place(it, Mat4.placed(matrix, camera.eyeX, camera.eyeY, camera.eyeZ, 0f, 440f)) }
        // Whole-metre steps keep the grid from sliding under the waves.
        sea?.let { gpu.place(it, Mat4.placed(matrix, kotlin.math.round(x), waterY, kotlin.math.round(z))) }
        solids.standingInWater(waterY, x, z, foam, SeaShader.FOAM_BOXES)
        seaMaterial?.setParameter("foam", MaterialInstance.FloatElement.FLOAT4, foam, 0, SeaShader.FOAM_BOXES)
    }
}
