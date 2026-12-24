package game.lastbell.render

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import android.view.SurfaceView
import game.lastbell.core.CameraPose
import game.lastbell.core.GameEvent
import game.lastbell.core.GameRenderer
import game.lastbell.core.LevelSpec
import game.lastbell.core.WorldState
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Draws the game with Filament. Construct it and call every method on the main thread.
 *
 * Materials and meshes are prepared on a worker thread. Until they are ready, [render] only clears
 * the screen; the first start after an install takes longer because materials are compiled then.
 */
class FilamentGameRenderer(
    context: Context,
    surfaceView: SurfaceView,
    val quality: RenderQuality = defaultQuality(context),
) : GameRenderer {
    private val host = FilamentHost(context, surfaceView, quality)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "render-prepare").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val compiler = MaterialCompiler(context.cacheDir)

    private class Shared(val packages: Map<String, ByteArray>, val sky: SkyPixels)
    private class Prepared(val geometry: LevelGeometry, val cast: CastMeshes)

    private var sharedJob: Future<Shared>? = worker.submit(Callable { Shared(compiler.load(MaterialSpecs.all), SkyPixels()) })
    private var levelJob: Future<Prepared>? = null

    private var materials: MaterialLibrary? = null
    private var atmosphere: Atmosphere? = null
    private var stage: Stage? = null
    private var released = false

    /** False while the current level is still being prepared, and forever if that failed. */
    val isReady: Boolean get() = stage != null && levelJob == null

    override fun load(level: LevelSpec) {
        check(!released) { "renderer was released" }
        levelJob?.cancel(false)
        levelJob = worker.submit(Callable { Prepared(LevelGeometry(level, quality), CastMeshes(level)) })
    }

    override fun render(state: WorldState, camera: CameraPose, events: List<GameEvent>, dt: Float) {
        if (released) return
        prepare()
        // Without a surface nothing consumes GPU commands, so none are issued.
        if (!host.hasSurface) return
        stage?.update(state, camera, events, dt.coerceIn(0f, 0.1f))
        host.draw()
    }

    override fun release() {
        if (released) return
        released = true
        sharedJob = null
        levelJob = null
        worker.shutdownNow()
        host.releaseSurface()
        stage?.destroy()
        stage = null
        atmosphere?.destroy()
        materials?.destroy()
        host.destroy()
    }

    /** Moves finished work from the worker onto the GPU. */
    private fun prepare() {
        sharedJob?.takeIf { it.isDone }?.let { job ->
            sharedJob = null
            val shared = finished(job, "materials") ?: return
            materials = MaterialLibrary(host.engine, shared.packages, compiler)
            atmosphere = Atmosphere(host, quality, shared.sky)
        }
        val materials = materials ?: return
        val atmosphere = atmosphere ?: return
        levelJob?.takeIf { it.isDone }?.let { job ->
            levelJob = null
            val prepared = finished(job, "level") ?: return
            stage?.destroy()
            stage = Stage(host, materials, atmosphere, prepared.geometry, prepared.cast, quality)
        }
    }

    private fun <T> finished(job: Future<T>, what: String): T? =
        runCatching { job.get() }.onFailure { Log.e(TAG, "Preparing $what failed; the screen stays empty", it) }.getOrNull()

    private companion object {
        fun defaultQuality(context: Context): RenderQuality {
            if (Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish")) return RenderQuality.LOW
            val manager = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem / (1L shl 30)
            return when {
                manager.isLowRamDevice || memory < 3 -> RenderQuality.LOW
                memory < 7 -> RenderQuality.MEDIUM
                else -> RenderQuality.HIGH
            }
        }
    }
}

/** One loaded level on the GPU and the order in which its parts are updated. */
private class Stage(
    private val host: FilamentHost,
    materials: MaterialLibrary,
    private val atmosphere: Atmosphere,
    private val geometry: LevelGeometry,
    cast: CastMeshes,
    quality: RenderQuality,
) {
    private val gpu = GpuScope(host.engine, host.scene)
    private val camera = CameraRig(geometry.index)
    private val effects = Effects(geometry.level, quality, camera)
    private val backdrop = Backdrop(gpu, materials, atmosphere, geometry)
    private val level = LevelScene(gpu, materials, atmosphere, geometry, quality)
    private val actors = ActorScene(gpu, materials, geometry.level, cast)
    private val particles = ParticleView(gpu, materials, atmosphere, effects.pool)
    private var clock = 0f
    private var lastTime = 0f

    fun update(state: WorldState, pose: CameraPose, events: List<GameEvent>, dt: Float) {
        clock += dt
        // Time running backwards means the level was started again.
        if (state.time < lastTime - 0.001f) { effects.reset(); camera.cut() }
        lastTime = state.time

        geometry.index.update(state.solids)
        for (i in events.indices) {
            effects.onEvent(events[i], state)
            actors.onEvent(events[i], state)
        }
        effects.update(state, dt)
        actors.update(state, clock, dt)
        level.update(state, clock, effects.sinceBell, dt)
        camera.update(state.player.position, pose, state.waterY, dt)
        host.camera.setModelMatrix(camera.matrix)
        backdrop.update(camera, state.player.position.x, state.player.position.z, state.waterY, geometry.index)
        particles.update(camera)
        val goal = geometry.level.goal
        atmosphere.update(clock, state.waterY, goal.x, goal.z, effects.bellRadius, effects.bellStrength)
    }

    fun destroy() = gpu.destroy()
}
