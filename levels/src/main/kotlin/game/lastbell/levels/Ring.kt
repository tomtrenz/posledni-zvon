package game.lastbell.levels

import game.lastbell.core.Aabb
import game.lastbell.core.Vec3
import kotlin.math.PI

/** A stretch along one side of the tower, for example `-5.5f..2f`. */
typealias Span = ClosedFloatingPointRange<Float>

/**
 * The square path around a tower. A place on it is a side (0..3), a position `u` along that side
 * and an offset `out` away from the tower. Growing `u` always leads on to the next side:
 * `u = radius` on one side is the same corner as `u = -radius` on the next.
 */
class Ring(val radius: Float = 10f, val width: Float = 5f) {
    /** Distance from the tower axis to its wall. */
    val wall: Float get() = radius - width / 2

    fun point(side: Int, u: Float, y: Float, out: Float = 0f): Vec3 {
        val r = radius + out
        return when (side) {
            0 -> Vec3(u, y, r)
            1 -> Vec3(r, y, -u)
            2 -> Vec3(-u, y, -r)
            3 -> Vec3(-r, y, u)
            else -> error("side must be 0..3, was $side")
        }
    }

    fun box(side: Int, u: Span, top: Float, thick: Float, depth: Float, out: Float): Aabb {
        val along = u.length / 2
        val across = depth / 2
        val half = if (side % 2 == 0) Vec3(along, thick / 2, across) else Vec3(across, thick / 2, along)
        return Aabb(point(side, u.middle, top - thick / 2, out), half)
    }

    /** The `out` that puts something [depth] deep flush against the tower wall. */
    fun flush(depth: Float): Float = (depth - width) / 2

    /** Yaw of someone walking the path upwards. */
    fun forwardYaw(side: Int): Float = (side - 1) * HALF_PI

    /** Yaw of the line across the path, from the open sea to the tower. */
    fun acrossYaw(side: Int): Float = side * HALF_PI

    /** Horizontal shift by [distance] along the path. */
    fun along(side: Int, distance: Float): Vec3 = point(side, distance, 0f) - point(side, 0f, 0f)

    private companion object {
        const val HALF_PI = (PI / 2).toFloat()
    }
}

internal val Span.length: Float get() = endInclusive - start
internal val Span.middle: Float get() = (start + endInclusive) / 2
