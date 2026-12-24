package game.lastbell.render

import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import game.lastbell.core.Hazard
import game.lastbell.core.Surface
import game.lastbell.core.WorldState
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Settings shared by everything drawn with the painted material. */
internal fun MaterialInstance.painted(rim: Float, wear: Float) = apply {
    setParameter("lamp", 0f, 0f, 0f)
    setParameter("flash", 0f, 0f, 0f, 0f)
    setParameter("rim", rim)
    setParameter("wear", wear)
}

/** The level itself: walls, boards, movers, hazards, lanterns, letters, bell and town. */
internal class LevelScene(
    private val gpu: GpuScope,
    materials: MaterialLibrary,
    atmosphere: Atmosphere,
    private val geometry: LevelGeometry,
    private val quality: RenderQuality,
) {
    private val level = geometry.level
    private val index = geometry.index
    private val matrix = FloatArray(16)

    private class Loose(val solid: Int, val entity: Int) { var shown = true }
    private class Swinging(val hazard: Hazard, val slot: Int, val entity: Int)
    private class Lantern(val material: MaterialInstance) { var glow = 0f }

    private val loose = ArrayList<Loose>()
    private val hazards = ArrayList<Swinging>()
    private val lanterns = ArrayList<Lantern>()
    private val letters = IntArray(level.letters.size)
    private val letterShown = BooleanArray(level.letters.size) { true }
    private var bell = 0
    private var fleet = 0
    private var lamp = 0
    private var lampAt = -1

    init {
        val surfaces = HashMap<Surface, MaterialInstance>()
        for (surface in Surface.entries) {
            materials[MaterialSpecs.nameOf(surface)]?.let { surfaces[surface] = gpu.instance(it).also(atmosphere::bindNoise) }
        }
        for ((surface, mesh) in geometry.fixed) surfaces[surface]?.let { gpu.renderable(gpu.upload(mesh), it) }
        for (piece in geometry.loose) surfaces[piece.surface]?.let {
            loose += Loose(index.indexOf(piece.id), gpu.renderable(gpu.upload(piece.mesh), it))
        }
        materials[MaterialSpecs.PAINTED]?.let { painted ->
            val plain = gpu.instance(painted).painted(rim = 0f, wear = 1f)
            gpu.renderable(gpu.upload(geometry.props), plain)
            val far = DrawOptions(castShadows = false, receiveShadows = false, priority = 5)
            gpu.renderable(gpu.upload(geometry.town), plain, far)
            fleet = gpu.renderable(gpu.upload(geometry.fleet), plain, far)
            val moving = gpu.instance(painted).painted(rim = 0.10f, wear = 0f)
            for (model in geometry.hazards) {
                val slot = level.hazards.indexOfFirst { it.id == model.hazard.id }
                hazards += Swinging(model.hazard, slot, gpu.renderable(gpu.upload(model.mesh), moving))
            }
            bell = gpu.renderable(gpu.upload(geometry.bell), moving)
            val lanternMesh = gpu.upload(geometry.lantern)
            geometry.lanternPlaces.forEachIndexed { i, at ->
                val own = gpu.instance(painted).painted(rim = 0.05f, wear = 0f)
                val entity = gpu.renderable(lanternMesh, own)
                gpu.place(entity, Mat4.placed(matrix, at.x, at.y, at.z, level.checkpoints[i].yaw))
                lanterns += Lantern(own)
            }
            val letterMesh = gpu.upload(geometry.letter)
            val airy = DrawOptions(castShadows = false)
            for (i in letters.indices) letters[i] = gpu.renderable(letterMesh, moving, airy)
        }
        if (quality.lampLight && geometry.lanternPlaces.isNotEmpty()) {
            lamp = gpu.entity()
            LightManager.Builder(LightManager.Type.POINT)
                .color(Palette.lamp.r, Palette.lamp.g, Palette.lamp.b)
                .intensityCandela(0f)
                .falloff(9f)
                .position(0f, -1000f, 0f)
                .build(gpu.engine, lamp)
            gpu.show(lamp, true)
        }
    }

    fun update(state: WorldState, clock: Float, sinceBell: Float, dt: Float) {
        for (i in loose.indices) placeLoose(loose[i], clock)
        for (i in hazards.indices) placeHazard(hazards[i], state)
        placeLetters(state, clock)
        lightLanterns(state, clock, dt)
        if (bell != 0) {
            val swing = if (sinceBell < 0f) 0.014f * sin(clock * 0.9f)
            else 0.36f * exp(-sinceBell * 0.22f) * sin(sinceBell * 2.9f)
            val p = geometry.bellPivot
            gpu.place(bell, Mat4.hanging(matrix, p.x, p.y, p.z, 0f, swing))
        }
        if (fleet != 0) gpu.place(fleet, Mat4.placed(matrix, 0f, state.waterY + 0.18f * sin(clock * 0.7f), 0f))
    }

    private fun placeLoose(l: Loose, clock: Float) {
        val i = l.solid
        val visible = index.isPresent(i)
        if (visible != l.shown) {
            l.shown = visible
            gpu.show(l.entity, visible)
        }
        if (!visible) return
        var x = index.offset(i, 0)
        var y = index.offset(i, 1)
        var z = index.offset(i, 2)
        val solid = index.solids[i]
        var tilt = 0f
        if (index.isShaking(i)) {
            x += 0.014f * sin(clock * 61f)
            z += 0.014f * sin(clock * 53f + 1f)
            y -= 0.012f + 0.010f * sin(clock * 47f)
            tilt = 0.012f * sin(clock * 39f)
        } else if (solid.collapseAfter != null && y < 0f) {
            // Falling boards tip over, each to its own side.
            tilt = min(1.1f, -y * 0.16f) * if (solid.id % 2 == 0) 1f else -1f
        }
        // Turn about the board's own middle; its mesh is in level coordinates.
        val c = solid.box.center
        val cs = cos(tilt)
        val sn = sin(tilt)
        Mat4.identity(matrix)
        matrix[5] = cs; matrix[6] = sn; matrix[9] = -sn; matrix[10] = cs
        matrix[12] = x
        matrix[13] = y + c.y - (cs * c.y - sn * c.z)
        matrix[14] = z + c.z - (sn * c.y + cs * c.z)
        gpu.place(l.entity, matrix)
    }

    private fun placeHazard(s: Swinging, state: WorldState) {
        val value = valueOf(state, s.hazard.id, s.slot)
        when (val h = s.hazard) {
            is Hazard.SwingingAnchor -> gpu.place(s.entity, Mat4.hanging(matrix, h.pivot.x, h.pivot.y, h.pivot.z, h.swingYaw, value))
            is Hazard.Capstan -> gpu.place(s.entity, Mat4.placed(matrix, h.center.x, h.center.y, h.center.z, value))
            is Hazard.SteamVent -> Unit
        }
    }

    /** Hazard states normally come in level order; [slot] is where to look first. */
    private fun valueOf(state: WorldState, id: Int, slot: Int): Float {
        val list = state.hazards
        if (slot in list.indices && list[slot].id == id) return list[slot].value
        for (i in list.indices) if (list[i].id == id) return list[i].value
        return 0f
    }

    private fun placeLetters(state: WorldState, clock: Float) {
        for (i in letters.indices) {
            if (letters[i] == 0) continue
            val visible = i !in state.collectedLetters
            if (visible != letterShown[i]) {
                letterShown[i] = visible
                gpu.show(letters[i], visible)
            }
            if (!visible) continue
            val at = level.letters[i]
            gpu.place(letters[i], Mat4.placed(matrix, at.x, at.y + 0.07f * sin(clock * 1.8f + i), at.z, clock * 1.1f + i * 0.9f, 1.25f))
        }
    }

    private fun lightLanterns(state: WorldState, clock: Float, dt: Float) {
        var active = -1
        for (i in level.checkpoints.indices) if (level.checkpoints[i].id == state.checkpointId) active = i
        for (i in lanterns.indices) {
            val l = lanterns[i]
            val target = if (i == active) 5.5f else if (i < active) 2.6f else 0.10f
            l.glow = damp(l.glow, target, 5f, dt)
            val g = l.glow * (0.94f + 0.06f * sin(clock * 9f + i * 2f) * sin(clock * 5.3f))
            l.material.setParameter("lamp", Palette.lamp.r * g, Palette.lamp.g * g, Palette.lamp.b * g)
        }
        if (lamp == 0) return
        val lights = gpu.engine.lightManager
        val instance = lights.getInstance(lamp)
        if (active != lampAt) {
            lampAt = active
            val at = geometry.lanternPlaces.getOrNull(max(active, 0))
            if (at != null) lights.setPosition(instance, at.x, at.y + 1.5f, at.z)
        }
        val power = if (active < 0) 0f else 1.6f * lanterns.getOrElse(active) { return }.glow
        lights.setIntensityCandela(instance, power * (0.95f + 0.05f * sin(clock * 13f)))
    }
}
