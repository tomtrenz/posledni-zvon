package game.lastbell.render

import com.google.android.filament.Box
import com.google.android.filament.MaterialInstance
import game.lastbell.core.ActorState
import game.lastbell.core.GameEvent
import game.lastbell.core.LevelSpec
import game.lastbell.core.Phase
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Character meshes by model, built on the worker thread. */
internal class CastMeshes(level: LevelSpec) {
    val meshes: Map<CharacterModel, MeshData> =
        (level.enemies.map { Cast.of(it.kind) } + Mira).distinct().associateWith { it.mesh() }
}

/** One character on the screen: one skinned mesh, one draw. */
internal class ActorView(
    private val gpu: GpuScope, private val model: CharacterModel, mesh: GpuMesh, private val material: MaterialInstance,
) {
    val motion = CharacterMotion(model)
    private val entity = gpu.renderable(
        mesh, material,
        // Generous, because cloth and limbs leave the bounds of the bind pose.
        DrawOptions(bones = model.rig.size, bounds = Box(0f, 1f, 0f, 1.9f, 1.9f, 1.9f)),
    )
    private val matrix = FloatArray(16)
    private var shown = true
    private var flash = 0f
    private var flashColor = Palette.paper

    fun flash(color: Rgb) { flash = 0.85f; flashColor = color }

    fun hide() {
        if (shown) { shown = false; gpu.show(entity, false) }
    }

    /** [sink] lowers the whole figure, for wrecks on their way out. */
    fun update(state: ActorState, sink: Float, dt: Float) {
        if (!shown) { shown = true; gpu.show(entity, true) }
        motion.update(state, dt)
        val p = state.position
        gpu.place(entity, Mat4.placed(matrix, p.x, p.y - sink, p.z, state.yaw, model.scale))
        val manager = gpu.engine.renderableManager
        manager.setBonesAsMatrices(manager.getInstance(entity), motion.skeleton.palette, model.rig.size)
        flash *= exp(-9f * dt)
        material.setParameter("flash", flashColor.r, flashColor.g, flashColor.b, flash)
    }

    fun lamp(r: Float, g: Float, b: Float) = material.setParameter("lamp", r, g, b)
}

internal class ActorScene(
    private val gpu: GpuScope, materials: MaterialLibrary, private val level: LevelSpec, cast: CastMeshes,
) {
    private val player: ActorView?
    private val enemies: List<ActorView>
    private val seen = BooleanArray(level.enemies.size)

    init {
        val painted = materials[MaterialSpecs.PAINTED]
        if (painted == null) {
            player = null
            enemies = emptyList()
        } else {
            val uploaded = cast.meshes.mapValues { gpu.upload(it.value) }
            fun view(model: CharacterModel, rim: Float) =
                ActorView(gpu, model, uploaded.getValue(model), gpu.instance(painted).painted(rim, wear = 0f))
            player = view(Mira, 0.30f)
            enemies = level.enemies.map { view(Cast.of(it.kind), 0.22f) }
        }
    }

    fun onEvent(e: GameEvent, state: WorldState) {
        if (e !is GameEvent.Hit) return
        if (e.onPlayer) { player?.flash(Palette.coral); return }
        var best = -1
        var distance = 9f
        for (i in state.enemies.indices) {
            val d = squared(state.enemies[i].position, e.at)
            if (d < distance) { distance = d; best = i }
        }
        if (best >= 0) slot(state.enemies[best].id, best).let { if (it >= 0) enemies.getOrNull(it)?.flash(Palette.paper) }
    }

    fun update(state: WorldState, clock: Float, dt: Float) {
        player?.let {
            it.motion.input.celebrating = state.phase == Phase.WON
            it.update(state.player, 0f, dt)
        }
        seen.fill(false)
        for (i in state.enemies.indices) {
            val e = state.enemies[i]
            val k = slot(e.id, i)
            val view = enemies.getOrNull(k) ?: continue
            val gone = if (e.pose == Pose.DEAD) e.poseTime - WRECK_SECONDS else 0f
            if (gone > 1.5f) continue
            seen[k] = true
            view.update(e, max(0f, gone) * 0.9f, dt)
            light(view, e, clock)
        }
        for (k in enemies.indices) if (!seen[k]) enemies[k].hide()
    }

    /** The porthole: a steady lamp, blinding just before the blow, out when the machine is dead. */
    private fun light(view: ActorView, e: ActorState, clock: Float) {
        if (e.pose == Pose.DEAD) {
            val dying = max(0f, 1f - e.poseTime * 0.9f) * (0.6f + 0.4f * sin(clock * 41f))
            view.lamp(Palette.lamp.r * dying, Palette.lamp.g * dying, Palette.lamp.b * dying)
            return
        }
        val w = view.motion.input.windup
        val heat = smoothstep(0f, 0.5f, w)
        val pulse = if (w > 0.05f) 0.85f + 0.15f * sin(clock * (18f + 40f * w)) else 0.94f + 0.06f * sin(clock * 3f)
        val power = (1.5f + 11f * w * w) * pulse
        view.lamp(
            lerp(Palette.lamp.r, Palette.alarm.r, heat) * power,
            lerp(Palette.lamp.g, Palette.alarm.g, heat) * power,
            lerp(Palette.lamp.b, Palette.alarm.b, heat) * power,
        )
    }

    private fun slot(id: Int, hint: Int): Int {
        if (hint in level.enemies.indices && level.enemies[hint].id == id) return hint
        for (i in level.enemies.indices) if (level.enemies[i].id == id) return i
        return -1
    }

    private fun squared(a: Vec3, b: Vec3): Float {
        val x = a.x - b.x
        val y = a.y - b.y
        val z = a.z - b.z
        return x * x + y * y + z * z
    }

    private companion object { const val WRECK_SECONDS = 3f }
}
