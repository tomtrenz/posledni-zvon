package game.lastbell.render

import game.lastbell.core.LevelSpec
import game.lastbell.core.Solid
import game.lastbell.core.SolidState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Every solid of a level as flat arrays, with its current place. Queries do not allocate. */
internal class SolidIndex(level: LevelSpec) {
    /** Sorted by id. A mover's solid may or may not be listed among the plain solids as well. */
    val solids: List<Solid> =
        (level.movers.map { it.solid } + level.solids).distinctBy { it.id }.sortedBy { it.id }
    val moving: Set<Int> = level.movers.map { it.solid.id }.toSet()

    private val ids = IntArray(solids.size) { solids[it].id }
    private val center = FloatArray(solids.size * 3)
    private val half = FloatArray(solids.size * 3)
    private val offset = FloatArray(solids.size * 3)
    private val present = BooleanArray(solids.size) { true }
    private val shaking = BooleanArray(solids.size)

    init {
        solids.forEachIndexed { i, s ->
            center[i * 3] = s.box.center.x; center[i * 3 + 1] = s.box.center.y; center[i * 3 + 2] = s.box.center.z
            half[i * 3] = s.box.half.x; half[i * 3 + 1] = s.box.half.y; half[i * 3 + 2] = s.box.half.z
        }
    }

    fun indexOf(id: Int): Int = ids.binarySearch(id)

    fun offset(i: Int, axis: Int): Float = offset[i * 3 + axis]
    fun isPresent(i: Int): Boolean = present[i]
    fun isShaking(i: Int): Boolean = shaking[i]

    fun update(states: List<SolidState>) {
        offset.fill(0f)
        present.fill(true)
        shaking.fill(false)
        for (k in states.indices) {
            val s = states[k]
            val i = indexOf(s.id)
            if (i < 0) continue
            offset[i * 3] = s.offset.x; offset[i * 3 + 1] = s.offset.y; offset[i * 3 + 2] = s.offset.z
            present[i] = s.present
            shaking[i] = s.shaking
        }
    }

    /** Whether a box touches any solid other than [except], all in their level placement. */
    fun occupied(
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, except: Int = -1, alsoExcept: Int = -1,
    ): Boolean {
        for (i in ids.indices) {
            if (ids[i] == except || ids[i] == alsoExcept) continue
            val o = i * 3
            if (x1 > center[o] - half[o] && x0 < center[o] + half[o] &&
                y1 > center[o + 1] - half[o + 1] && y0 < center[o + 1] + half[o + 1] &&
                z1 > center[o + 2] - half[o + 2] && z0 < center[o + 2] + half[o + 2]
            ) return true
        }
        return false
    }

    /**
     * How far along a segment a ball of [radius] can travel, 0..1. Solids that already touch the
     * start are tested as if the ball were a point, so standing at a wall does not block the view.
     */
    fun sweep(
        x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, radius: Float,
    ): Float {
        var nearest = 1f
        for (i in ids.indices) {
            if (!present[i]) continue
            val hit = enter(i, x, y, z, dx, dy, dz, radius)
            val t = if (hit <= 0f) enter(i, x, y, z, dx, dy, dz, 0f) else hit
            if (t > 0f && t < nearest) nearest = t
        }
        return nearest
    }

    /** Entry time into a grown box; 0 when starting inside, 2 when missed. */
    private fun enter(i: Int, x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, grow: Float): Float {
        var near = 0f
        var far = 1f
        for (axis in 0..2) {
            val o = i * 3 + axis
            val c = center[o] + offset[o]
            val h = half[o] + grow
            val p = when (axis) { 0 -> x; 1 -> y; else -> z }
            val d = when (axis) { 0 -> dx; 1 -> dy; else -> dz }
            if (abs(d) < 1e-7f) {
                if (abs(p - c) > h) return 2f
            } else {
                val a = (c - h - p) / d
                val b = (c + h - p) / d
                near = max(near, min(a, b))
                far = min(far, max(a, b))
                if (near > far) return 2f
            }
        }
        return near
    }

    /**
     * Fills [out] with up to [limit] boxes standing in water of the given height, nearest first:
     * centre x, centre z, half x, half z. Unused places are moved far away.
     */
    fun standingInWater(waterY: Float, x: Float, z: Float, out: FloatArray, limit: Int) {
        for (slot in 0 until limit) {
            out[slot * 4] = 1e4f; out[slot * 4 + 1] = 1e4f; out[slot * 4 + 2] = 0f; out[slot * 4 + 3] = 0f
        }
        var previous = -1f
        var previousIndex = -1
        for (slot in 0 until limit) {
            var best = Float.MAX_VALUE
            var bestIndex = -1
            for (i in ids.indices) {
                val o = i * 3
                if (!present[i]) continue
                val cy = center[o + 1] + offset[o + 1]
                if (waterY < cy - half[o + 1] - 0.1f || waterY > cy + half[o + 1] + 0.15f) continue
                val ex = max(0f, abs(x - center[o] - offset[o]) - half[o])
                val ez = max(0f, abs(z - center[o + 2] - offset[o + 2]) - half[o + 2])
                val d = ex * ex + ez * ez
                val later = d > previous || (d == previous && i > previousIndex)
                if (later && d < best) { best = d; bestIndex = i }
            }
            if (bestIndex < 0) return
            val o = bestIndex * 3
            out[slot * 4] = center[o] + offset[o]
            out[slot * 4 + 1] = center[o + 2] + offset[o + 2]
            out[slot * 4 + 2] = half[o]
            out[slot * 4 + 3] = half[o + 2]
            previous = best
            previousIndex = bestIndex
        }
    }
}
