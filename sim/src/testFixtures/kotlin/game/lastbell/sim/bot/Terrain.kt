package game.lastbell.sim.bot

import game.lastbell.core.LevelSpec
import game.lastbell.core.Mover
import game.lastbell.core.Solid
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import game.lastbell.sim.Motion
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A solid as the bot sees it, at any time. */
internal class Footing(val solid: Solid, val mover: Mover?) {
    private val baseMin = solid.box.min
    private val baseMax = solid.box.max
    var present = true
    var shaking = false

    private fun offset(time: Double) = if (mover == null) Vec3.ZERO else Motion.moverOffset(mover, time)
    fun low(time: Double): Vec3 = baseMin + offset(time)
    fun high(time: Double): Vec3 = baseMax + offset(time)
    fun top(time: Double): Float = baseMax.y + offset(time).y

    fun covers(x: Float, z: Float, time: Double, margin: Float = 0f): Boolean {
        val o = offset(time)
        return x >= baseMin.x + o.x - margin && x <= baseMax.x + o.x + margin &&
            z >= baseMin.z + o.z - margin && z <= baseMax.z + o.z + margin
    }

    /** The place on top closest to [p], at least [inset] from the rim where there is room. */
    fun nearest(p: Vec3, time: Double, inset: Float): Vec3 {
        val a = low(time)
        val b = high(time)
        val ix = min(inset, (b.x - a.x) / 2)
        val iz = min(inset, (b.z - a.z) / 2)
        return Vec3(p.x.coerceIn(a.x + ix, b.x - ix), b.y, p.z.coerceIn(a.z + iz, b.z - iz))
    }

    fun gapTo(other: Footing, time: Double): Float {
        val a0 = low(time)
        val a1 = high(time)
        val b0 = other.low(time)
        val b1 = other.high(time)
        val dx = max(0f, max(a0.x, b0.x) - min(a1.x, b1.x))
        val dz = max(0f, max(a0.z, b0.z) - min(a1.z, b1.z))
        return sqrt(dx * dx + dz * dz)
    }
}

/** What the bot knows about the ground. Built from public data only, like a player's eyes. */
internal class Terrain(level: LevelSpec) {
    private val footings: List<Footing>
    var time = 0.0
        private set

    init {
        val moving = level.movers.map { it.solid.id }.toSet()
        footings = level.movers.map { Footing(it.solid, it) } +
            level.solids.filter { it.id !in moving }.map { Footing(it, null) }
    }

    fun refresh(state: WorldState) {
        time = state.time.toDouble()
        for (f in footings) {
            val s = state.solids.find { it.id == f.solid.id }
            f.shaking = s?.shaking == true
            // A plank that hangs lower than the level says has already come loose.
            f.present = s == null || (s.present && (f.mover != null || s.offset.y > -0.01f))
        }
    }

    /** Highest floor under a point whose top lies between [low] and [high]. */
    fun floorAt(x: Float, z: Float, low: Float, high: Float, margin: Float = 0f): Footing? =
        footings.filter { it.present && it.top(time) in low..high && it.covers(x, z, time, margin) }
            .maxByOrNull { it.top(time) }

    fun standingOn(p: Vec3): Footing? =
        floorAt(p.x, p.z, p.y - 0.25f, p.y + 0.15f) ?: floorAt(p.x, p.z, p.y - 0.25f, p.y + 0.15f, margin = 0.34f)

    /** The solid a route point belongs to; movers match anywhere along their travel. */
    fun ownerOf(point: Vec3): Footing? {
        val fixed = footings
            .filter { it.mover == null && it.covers(point.x, point.z, 0.0, 0.05f) && point.y - it.top(0.0) in -0.3f..1.2f }
            .minByOrNull { abs(point.y - it.top(0.0)) }
        if (fixed != null) return fixed
        return footings.filter { it.mover != null }.find { f ->
            val period = f.mover!!.period.toDouble()
            (0..60).any { i ->
                val t = period * i / 60
                f.covers(point.x, point.z, t, 0.3f) && point.y - f.top(t) in -0.5f..1.2f
            }
        }
    }

    /** How far the obstacle just ahead rises above the feet, or null when the way is free. */
    fun wallAhead(p: Vec3, dirX: Float, dirZ: Float, reach: Float): Float? {
        val x = p.x + dirX * reach
        val z = p.z + dirZ * reach
        var rise = 0f
        for (f in footings) {
            if (!f.present) continue
            val top = f.top(time)
            if (top <= p.y + 0.31f || f.low(time).y >= p.y + 1.65f || !f.covers(x, z, time, 0.34f)) continue
            rise = max(rise, top - p.y)
        }
        return if (rise > 0f) rise else null
    }
}
