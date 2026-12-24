package game.lastbell.render

import game.lastbell.core.Solid
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/** A stretch of a solid's top edge that a player could grab. Runs along X or Z at height [y]. */
internal class Ledge(
    val solidId: Int, val x0: Float, val z0: Float, val x1: Float, val z1: Float, val y: Float,
    val outX: Float, val outZ: Float,
)

/** Decides which edges get the coral trim, from the geometry alone. */
internal object LedgeFinder {
    /** Jump height plus the highest grab: anything further up cannot be reached from below. */
    private const val REACH = 3.9f
    private const val STEP = 0.4f

    fun find(index: SolidIndex): List<Ledge> = index.solids.filter { reachable(index, it) }.flatMap { along(index, it) }

    private fun reachable(index: SolidIndex, s: Solid): Boolean {
        val b = s.box
        if (minOf(b.half.x, b.half.z) < 0.24f) return false
        return index.solids.any { o ->
            val gapX = abs(o.box.center.x - b.center.x) - o.box.half.x - b.half.x
            val gapZ = abs(o.box.center.z - b.center.z) - o.box.half.z - b.half.z
            o.id != s.id && o.box.top > b.top - REACH && o.box.top < b.top + 6f && max(gapX, gapZ) < 4.5f
        }
    }

    private fun along(index: SolidIndex, s: Solid): List<Ledge> {
        val out = ArrayList<Ledge>()
        val b = s.box
        for (side in 0..3) {
            val nx = when (side) { 0 -> 1f; 1 -> -1f; else -> 0f }
            val nz = when (side) { 2 -> 1f; 3 -> -1f; else -> 0f }
            val length = 2f * if (nx != 0f) b.half.z else b.half.x
            val count = max(1, ceil(length / STEP).toInt())
            val step = length / count
            var start = -1
            for (i in 0..count) {
                val t = -length / 2 + (i + 0.5f) * step
                val x = b.center.x + nx * b.half.x + if (nx == 0f) t else 0f
                val z = b.center.z + nz * b.half.z + if (nz == 0f) t else 0f
                val open = i < count && free(index, s.id, x, z, b.top, nx, nz)
                if (open && start < 0) start = i
                if (!open && start >= 0) {
                    val from = -length / 2 + start * step
                    val to = -length / 2 + i * step
                    val ex = b.center.x + nx * b.half.x
                    val ez = b.center.z + nz * b.half.z
                    out += if (nx != 0f) Ledge(s.id, ex, b.center.z + from, ex, b.center.z + to, b.top, nx, nz)
                    else Ledge(s.id, b.center.x + from, ez, b.center.x + to, ez, b.top, nx, nz)
                    start = -1
                }
            }
        }
        return out
    }

    /** Room for a hanging body outside the edge, and nothing standing on it. */
    private fun free(index: SolidIndex, id: Int, x: Float, z: Float, top: Float, nx: Float, nz: Float): Boolean {
        val ox = x + nx * 0.25f
        val oz = z + nz * 0.25f
        if (index.occupied(ox - 0.02f, top - 1.0f, oz - 0.02f, ox + 0.02f, top + 0.1f, oz + 0.02f, id)) return false
        val ix = x - nx * 0.15f
        val iz = z - nz * 0.15f
        return !index.occupied(ix - 0.02f, top + 0.05f, iz - 0.02f, ix + 0.02f, top + 0.3f, iz + 0.02f, id)
    }
}
