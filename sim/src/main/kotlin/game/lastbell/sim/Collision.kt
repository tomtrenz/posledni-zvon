package game.lastbell.sim

import game.lastbell.core.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** An upright box that moves. [x], [y], [z] is the point between the feet. */
internal class Body(val radius: Float, val height: Float) {
    var x = 0f
    var y = 0f
    var z = 0f
    var yaw = 0f
    var vx = 0f
    var vy = 0f
    var vz = 0f
    var grounded = false
    var ground: RuntimeSolid? = null

    private var oldX = 0f
    private var oldY = 0f
    private var oldZ = 0f
    private var oldYaw = 0f

    val position: Vec3 get() = Vec3(x, y, z)

    /** Keeps the pose before a substep so that snapshots can blend towards the current one. */
    fun remember() { oldX = x; oldY = y; oldZ = z; oldYaw = yaw }

    fun teleport(to: Vec3, facing: Float) {
        x = to.x; y = to.y; z = to.z; yaw = wrapAngle(facing)
        vx = 0f; vy = 0f; vz = 0f
        grounded = false
        ground = null
        remember()
    }

    fun blended(t: Float) = Vec3(lerp(oldX, x, t), lerp(oldY, y, t), lerp(oldZ, z, t))
    fun blendedYaw(t: Float) = wrapAngle(oldYaw + wrapAngle(yaw - oldYaw) * t)
}

/**
 * Swept movement along one axis at a time. A solid that already overlaps the body never blocks it,
 * so nobody can get locked inside geometry. Call [gather] before moving a body.
 */
internal class Collider(private val field: SolidField) {
    val near = ArrayList<RuntimeSolid>(48)

    fun gather(b: Body, range: Float) {
        near.clear()
        val r = b.radius + range
        for (i in field.all.indices) {
            val s = field.all[i]
            if (s.active && s.maxX > b.x - r && s.minX < b.x + r && s.maxZ > b.z - r && s.minZ < b.z + r &&
                s.maxY > b.y - range && s.minY < b.y + b.height + range
            ) near.add(s)
        }
    }

    private fun meetsX(b: Body, s: RuntimeSolid) = b.x + b.radius > s.minX + SKIN && b.x - b.radius < s.maxX - SKIN
    private fun meetsY(b: Body, s: RuntimeSolid) = b.y + b.height > s.minY + SKIN && b.y < s.maxY - SKIN
    private fun meetsZ(b: Body, s: RuntimeSolid) = b.z + b.radius > s.minZ + SKIN && b.z - b.radius < s.maxZ - SKIN

    /** Moves by at most [d]; returns the solid that stopped the body. */
    fun moveX(b: Body, d: Float): RuntimeSolid? {
        var allowed = d
        var hit: RuntimeSolid? = null
        for (i in near.indices) {
            val s = near[i]
            if (!meetsY(b, s) || !meetsZ(b, s)) continue
            if (d > 0f) {
                val gap = s.minX - (b.x + b.radius)
                if (gap > -SKIN && gap < allowed) { allowed = max(gap, 0f); hit = s }
            } else if (d < 0f) {
                val gap = s.maxX - (b.x - b.radius)
                if (gap < SKIN && gap > allowed) { allowed = min(gap, 0f); hit = s }
            }
        }
        b.x += allowed
        return hit
    }

    fun moveZ(b: Body, d: Float): RuntimeSolid? {
        var allowed = d
        var hit: RuntimeSolid? = null
        for (i in near.indices) {
            val s = near[i]
            if (!meetsY(b, s) || !meetsX(b, s)) continue
            if (d > 0f) {
                val gap = s.minZ - (b.z + b.radius)
                if (gap > -SKIN && gap < allowed) { allowed = max(gap, 0f); hit = s }
            } else if (d < 0f) {
                val gap = s.maxZ - (b.z - b.radius)
                if (gap < SKIN && gap > allowed) { allowed = min(gap, 0f); hit = s }
            }
        }
        b.z += allowed
        return hit
    }

    fun moveY(b: Body, d: Float): RuntimeSolid? {
        if (d <= 0f) {
            val floor = groundBelow(b, -d)
            if (floor != null) b.y = floor.maxY else b.y += d
            return floor
        }
        var allowed = d
        var hit: RuntimeSolid? = null
        for (i in near.indices) {
            val s = near[i]
            if (!meetsX(b, s) || !meetsZ(b, s)) continue
            val gap = s.minY - (b.y + b.height)
            if (gap > -SKIN && gap < allowed) { allowed = max(gap, 0f); hit = s }
        }
        b.y += allowed
        return hit
    }

    /** Highest floor within [reach] under the feet; on a tie the one under the body's centre. */
    fun groundBelow(b: Body, reach: Float): RuntimeSolid? {
        var best: RuntimeSolid? = null
        for (i in near.indices) {
            val s = near[i]
            val drop = b.y - s.maxY
            if (drop < -SKIN || drop > reach || !meetsX(b, s) || !meetsZ(b, s)) continue
            val current = best
            if (current == null || s.maxY > current.maxY + SKIN ||
                (s.maxY > current.maxY - SKIN && s.covers(b.x, b.z) && !current.covers(b.x, b.z))
            ) best = s
        }
        return best
    }

    /** Slides along walls and, when [canStep], walks up low steps. Blocked velocity is cancelled. */
    fun walk(b: Body, dx: Float, dz: Float, canStep: Boolean) {
        val startX = b.x
        val wallX = moveX(b, dx)
        if (wallX != null && !(canStep && stepUp(b, wallX, dx - (b.x - startX), 0f))) b.vx = 0f
        val startZ = b.z
        val wallZ = moveZ(b, dz)
        if (wallZ != null && !(canStep && stepUp(b, wallZ, 0f, dz - (b.z - startZ)))) b.vz = 0f
    }

    private fun stepUp(b: Body, step: RuntimeSolid, restX: Float, restZ: Float): Boolean {
        val rise = step.maxY - b.y
        if (rise <= 0f || rise > PlayerTuning.STEP_UP + SKIN) return false
        // Move at least a little over the edge, otherwise a slow walker would slip back.
        val x = b.x + sign(restX) * max(abs(restX), MIN_STEP)
        val z = b.z + sign(restZ) * max(abs(restZ), MIN_STEP)
        if (!fits(x, step.maxY, z, b.radius, b.height)) return false
        b.x = x; b.y = step.maxY; b.z = z
        return true
    }

    fun fits(x: Float, y: Float, z: Float, radius: Float, height: Float): Boolean {
        for (i in near.indices) {
            val s = near[i]
            if (x + radius > s.minX + SKIN && x - radius < s.maxX - SKIN &&
                z + radius > s.minZ + SKIN && z - radius < s.maxZ - SKIN &&
                y + height > s.minY + SKIN && y < s.maxY - SKIN
            ) return false
        }
        return true
    }

    /** Shoves the body out of moving solids by the shortest way. [except] is the one it rides. */
    fun pushOut(b: Body, except: RuntimeSolid?) {
        for (i in near.indices) {
            val s = near[i]
            if (s.mover == null || s === except || !meetsX(b, s) || !meetsY(b, s) || !meetsZ(b, s)) continue
            val px = if (b.x < (s.minX + s.maxX) / 2) s.minX - (b.x + b.radius) else s.maxX - (b.x - b.radius)
            val pz = if (b.z < (s.minZ + s.maxZ) / 2) s.minZ - (b.z + b.radius) else s.maxZ - (b.z - b.radius)
            val up = s.maxY - b.y
            val down = s.minY - (b.y + b.height)
            val py = if (up < -down) up else down
            if (abs(py) <= abs(px) && abs(py) <= abs(pz)) moveY(b, py)
            else if (abs(px) <= abs(pz)) moveX(b, px)
            else moveZ(b, pz)
        }
    }

    /** Whether a straight line meets no solid. */
    fun clear(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Boolean {
        for (i in near.indices) {
            val s = near[i]
            var enter = 0f
            var exit = 1f
            for (axis in 0..2) {
                val from = if (axis == 0) ax else if (axis == 1) ay else az
                val delta = (if (axis == 0) bx else if (axis == 1) by else bz) - from
                val low = if (axis == 0) s.minX else if (axis == 1) s.minY else s.minZ
                val high = if (axis == 0) s.maxX else if (axis == 1) s.maxY else s.maxZ
                if (abs(delta) < 1e-5f) {
                    if (from <= low || from >= high) { enter = 1f; exit = 0f }
                } else {
                    val t0 = (low - from) / delta
                    val t1 = (high - from) / delta
                    enter = max(enter, min(t0, t1))
                    exit = min(exit, max(t0, t1))
                }
            }
            if (enter < exit) return false
        }
        return true
    }

    companion object {
        /** Contact tolerance; larger than float error at level coordinates. */
        const val SKIN = 0.002f
        private const val MIN_STEP = 0.02f
    }
}
