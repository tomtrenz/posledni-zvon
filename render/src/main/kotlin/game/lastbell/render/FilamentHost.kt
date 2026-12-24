package game.lastbell.render

import android.content.Context
import android.util.Log
import android.view.Surface
import android.view.SurfaceView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.FilamentHelper
import com.google.android.filament.android.UiHelper
import kotlin.math.min

/** Engine, surface, view and camera. Survives losing and regaining the surface any number of times. */
internal class FilamentHost(context: Context, private val surfaceView: SurfaceView, private val quality: RenderQuality) {
    // OpenGL ES is the one backend that every phone and the emulator share.
    val engine: Engine = Engine.create(Engine.Backend.OPENGL)
    val renderer: Renderer = engine.createRenderer()
    val scene: Scene = engine.createScene()
    val view: View = engine.createView()
    val camera: Camera = engine.createCamera(EntityManager.get().create())

    private val display = DisplayHelper(context)
    private val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var swapChain: SwapChain? = null
    private var askedWidth = 0
    private var askedHeight = 0
    private var failureReported = false
    private var released = false

    private val layoutListener = android.view.View.OnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
        // Not from inside the layout pass, which setFixedSize would restart.
        v.post { fit(right - left, bottom - top) }
    }

    val hasSurface: Boolean get() = swapChain != null && ui.isReadyToRender

    init {
        view.scene = scene
        view.camera = camera
        camera.setExposure(1f)
        val sky = Palette.skyMid
        renderer.clearOptions = Renderer.ClearOptions().apply {
            setClearColor(sky.r.toDouble() * 0.5, sky.g.toDouble() * 0.5, sky.b.toDouble() * 0.5, 1.0)
            clear = true
        }
        ui.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let(engine::destroySwapChain)
                swapChain = engine.createSwapChain(surface, ui.swapChainFlags)
                surfaceView.display?.let { display.attach(renderer, it) }
            }

            override fun onDetachedFromSurface() {
                display.detach()
                swapChain?.let {
                    engine.destroySwapChain(it)
                    // Android may free the surface as soon as this returns.
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                if (width <= 0 || height <= 0) return
                view.viewport = Viewport(0, 0, width, height)
                val aspect = width.toDouble() / height
                camera.setProjection(if (aspect >= 1.0) 52.0 else 72.0, aspect, NEAR, FAR, Camera.Fov.VERTICAL)
                FilamentHelper.synchronizePendingFrames(engine)
            }
        }
        surfaceView.addOnLayoutChangeListener(layoutListener)
        ui.attachTo(surfaceView)
        if (surfaceView.width > 0) fit(surfaceView.width, surfaceView.height)
    }

    /** Limits the picture size; the display hardware enlarges it for free. */
    private fun fit(width: Int, height: Int) {
        if (released || width <= 0 || height <= 0) return
        val scale = min(1f, quality.maxHeight / min(width, height).toFloat())
        // Even sizes, because half-size effects divide them again.
        val w = (width * scale).toInt() and 1.inv()
        val h = (height * scale).toInt() and 1.inv()
        if (w == askedWidth && h == askedHeight || w < 2 || h < 2) return
        askedWidth = w
        askedHeight = h
        ui.setDesiredSize(w, h)
    }

    fun draw() {
        val target = swapChain ?: return
        if (!ui.isReadyToRender) return
        if (!failureReported && engine.hasUnrecoverableFailure()) {
            failureReported = true
            Log.e(TAG, "The graphics driver reported a failure it cannot recover from")
        }
        // False means the GPU is behind; dropping this frame lets it catch up.
        if (renderer.beginFrame(target)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    /** Gives up the surface first, so that nothing is drawn while resources disappear. */
    fun releaseSurface() {
        released = true
        surfaceView.removeOnLayoutChangeListener(layoutListener)
        ui.detach()
    }

    /** Call after every scope and material is gone. */
    fun destroy() {
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyScene(scene)
        val entity = camera.entity
        engine.destroyCameraComponent(entity)
        EntityManager.get().destroy(entity)
        engine.destroy()
    }

    private companion object {
        const val NEAR = 0.12
        const val FAR = 520.0

        init { Filament.init() }
    }
}
