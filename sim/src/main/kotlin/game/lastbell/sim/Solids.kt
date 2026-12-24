package game.lastbell.sim

import game.lastbell.core.GameEvent
import game.lastbell.core.LevelSpec
import game.lastbell.core.Mover
import game.lastbell.core.Solid
import game.lastbell.core.SolidState
import game.lastbell.core.Vec3

/** A level solid with its current place. [stepX]..[stepZ] is how far it moved in this substep. */
internal class RuntimeSolid(val spec: Solid, val mover: Mover?) {
    private enum class Crumble { FIRM, SHAKING, FALLEN }

    private val baseMin = spec.box.min
    private val baseMax = spec.box.max
    private var crumble = Crumble.FIRM
    private var crumbleTime = 0f

    var minX = baseMin.x; private set
    var minY = baseMin.y; private set
    var minZ = baseMin.z; private set
    var maxX = baseMax.x; private set
    var maxY = baseMax.y; private set
    var maxZ = baseMax.z; private set
    var stepX = 0f; private set
    var stepY = 0f; private set
    var stepZ = 0f; private set

    /** False while a plank has fallen away; nothing collides with it then. */
    val active: Boolean get() = crumble != Crumble.FALLEN

    init { if (mover != null) { place(Motion.moverOffset(mover, 0.0)); haltStep() } }

    private fun place(o: Vec3) {
        val x = baseMin.x + o.x
        val y = baseMin.y + o.y
        val z = baseMin.z + o.z
        stepX = x - minX; stepY = y - minY; stepZ = z - minZ
        minX = x; minY = y; minZ = z
        maxX = baseMax.x + o.x; maxY = baseMax.y + o.y; maxZ = baseMax.z + o.z
    }

    private fun haltStep() { stepX = 0f; stepY = 0f; stepZ = 0f }

    fun advance(time: Double, dt: Float, player: Body) {
        if (mover != null) place(Motion.moverOffset(mover, time))
        when (crumble) {
            Crumble.FIRM -> return
            Crumble.SHAKING -> {
                crumbleTime += dt
                if (crumbleTime >= (spec.collapseAfter ?: 0f)) { crumble = Crumble.FALLEN; crumbleTime = 0f }
            }
            Crumble.FALLEN -> {
                crumbleTime += dt
                if (crumbleTime >= WorldTuning.PLANK_RETURN && !overlaps(player)) restore()
            }
        }
    }

    /** Weight on the solid. Returns true when that is what starts it cracking. */
    fun press(): Boolean {
        if (spec.collapseAfter == null || crumble != Crumble.FIRM) return false
        crumble = Crumble.SHAKING
        crumbleTime = 0f
        return true
    }

    fun restore() { crumble = Crumble.FIRM; crumbleTime = 0f }

    fun overlaps(b: Body): Boolean =
        b.x + b.radius > minX && b.x - b.radius < maxX && b.z + b.radius > minZ && b.z - b.radius < maxZ &&
            b.y + b.height > minY && b.y < maxY

    fun covers(x: Float, z: Float): Boolean = x >= minX && x <= maxX && z >= minZ && z <= maxZ

    /** State as seen [lag] seconds ago, or null when it sits exactly where the level put it. */
    fun snapshot(time: Double, lag: Float): SolidState? {
        var offset = if (mover != null) Motion.moverOffset(mover, time) else Vec3.ZERO
        var present = true
        if (crumble == Crumble.FALLEN) {
            val t = maxOf(0f, crumbleTime - lag)
            present = t < WorldTuning.PLANK_VISIBLE_FALL
            offset += Vec3(0f, -0.5f * WorldTuning.PLANK_FALL_GRAVITY * t * t, 0f)
        }
        val shaking = crumble == Crumble.SHAKING
        if (present && !shaking && offset.x == 0f && offset.y == 0f && offset.z == 0f) return null
        return SolidState(spec.id, offset, shaking, present)
    }
}

/** All solids of the level in a fixed order. A mover replaces a plain solid with the same id. */
internal class SolidField(level: LevelSpec) {
    val all: List<RuntimeSolid>

    init {
        val moving = level.movers.map { it.solid.id }.toSet()
        all = level.movers.map { RuntimeSolid(it.solid, it) } +
            level.solids.filter { it.id !in moving }.map { RuntimeSolid(it, null) }
    }

    fun advance(time: Double, dt: Float, player: Body) {
        for (i in all.indices) all[i].advance(time, dt, player)
    }

    fun press(solid: RuntimeSolid, events: MutableList<GameEvent>) {
        if (solid.press()) events += GameEvent.PlankCracked(solid.spec.id)
    }

    fun restoreAll() { for (i in all.indices) all[i].restore() }

    fun snapshot(time: Double, lag: Float): List<SolidState> {
        val out = ArrayList<SolidState>()
        for (i in all.indices) all[i].snapshot(time, lag)?.let(out::add)
        return out
    }
}
