package game.lastbell.sim

import game.lastbell.core.Vec3
import kotlin.math.max
import kotlin.math.min

/** A grabbed edge. Offsets are relative to the solid, so the hold follows moving platforms. */
internal class Ledge(
    val solid: RuntimeSolid,
    /** Horizontal unit vector pointing from the player into the wall. */
    val inX: Float, val inZ: Float,
    private val hangDX: Float, private val hangDZ: Float,
    private val standDX: Float, private val standDZ: Float,
) {
    val hangX: Float get() = solid.minX + hangDX
    val hangZ: Float get() = solid.minZ + hangDZ
    val standX: Float get() = solid.minX + standDX
    val standZ: Float get() = solid.minZ + standDZ
    val edgeY: Float get() = solid.maxY
}

internal object LedgeFinder {
    private const val SIDE_SLACK = 0.2f
    private const val SIDE_INSET = 0.25f
    private const val STAND_INSET = 0.42f
    private const val LIFT = 0.01f

    /** The edge the airborne body faces and can hold, or null. */
    fun find(collider: Collider, b: Body, wishX: Float, wishZ: Float): Ledge? {
        val facing = Vec3.fromYaw(b.yaw)
        val rise = if (b.vy > 0f) b.vy * b.vy / (2f * PlayerTuning.GRAVITY) else 0f
        var best: Ledge? = null
        var bestDot = PlayerTuning.LEDGE_FACING
        for (i in collider.near.indices) {
            val s = collider.near[i]
            val above = s.maxY - b.y
            if (above < PlayerTuning.LEDGE_MIN || above > PlayerTuning.LEDGE_MAX) continue
            // A jump that will clear the edge anyway should land on it, not stop to hang.
            if (rise > above + 0.05f) continue
            for (side in 0..3) {
                val inX = if (side == 0) 1f else if (side == 1) -1f else 0f
                val inZ = if (side == 2) 1f else if (side == 3) -1f else 0f
                val dot = facing.x * inX + facing.z * inZ
                if (dot <= bestDot || wishX * inX + wishZ * inZ < -0.3f) continue
                val ledge = trySide(collider, b, s, inX, inZ) ?: continue
                best = ledge
                bestDot = dot
            }
        }
        return best
    }

    private fun trySide(collider: Collider, b: Body, s: RuntimeSolid, inX: Float, inZ: Float): Ledge? {
        val alongX = inZ != 0f
        val gap = when {
            inX > 0f -> s.minX - (b.x + b.radius)
            inX < 0f -> (b.x - b.radius) - s.maxX
            inZ > 0f -> s.minZ - (b.z + b.radius)
            else -> (b.z - b.radius) - s.maxZ
        }
        if (gap < -0.02f || gap > PlayerTuning.LEDGE_REACH) return null

        val low = if (alongX) s.minX else s.minZ
        val high = if (alongX) s.maxX else s.maxZ
        val side = if (alongX) b.x else b.z
        if (side < low - SIDE_SLACK || side > high + SIDE_SLACK) return null
        val held = if (high - low <= 2f * SIDE_INSET) (low + high) / 2f
        else side.coerceIn(low + SIDE_INSET, high - SIDE_INSET)

        val depth = if (alongX) s.maxZ - s.minZ else s.maxX - s.minX
        val inset = min(STAND_INSET, max(depth / 2f, 0.05f))
        val hangX = if (alongX) held else if (inX > 0f) s.minX - b.radius else s.maxX + b.radius
        val hangZ = if (!alongX) held else if (inZ > 0f) s.minZ - b.radius else s.maxZ + b.radius
        val standX = if (alongX) held else if (inX > 0f) s.minX + inset else s.maxX - inset
        val standZ = if (!alongX) held else if (inZ > 0f) s.minZ + inset else s.maxZ - inset

        val top = s.maxY + LIFT
        val free = collider.fits(standX, top, standZ, b.radius, b.height) &&
            collider.fits(hangX, top, hangZ, b.radius, b.height) &&
            collider.fits(hangX, b.y, hangZ, b.radius, b.height)
        if (!free) return null
        return Ledge(s, inX, inZ, hangX - s.minX, hangZ - s.minZ, standX - s.minX, standZ - s.minZ)
    }
}
