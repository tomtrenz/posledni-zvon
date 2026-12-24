package game.lastbell.render

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Joints with parents before children. In the bind pose every joint is unrotated. */
internal class Rig(private val parents: IntArray, val bind: FloatArray) {
    val size = parents.size
    fun parent(joint: Int) = parents[joint]

    init {
        require(bind.size == size * 3)
        parents.forEachIndexed { i, p -> require(p < i) { "joint $i comes before its parent" } }
    }
}

/** Collects joints for a [Rig] and hands out their numbers. */
internal class RigBuilder {
    private val parents = ArrayList<Int>()
    private val bind = ArrayList<Float>()

    fun joint(parent: Int, x: Float, y: Float, z: Float): Int {
        parents += parent
        bind += x; bind += y; bind += z
        return parents.size - 1
    }

    fun build() = Rig(parents.toIntArray(), bind.toFloatArray())
}

/** Joint angles in radians plus a shift of the whole body. Plain numbers, so poses can be mixed. */
internal class Pose3(joints: Int) {
    val angles = FloatArray(joints * 3)
    var x = 0f
    var y = 0f
    var z = 0f

    fun clear() { angles.fill(0f); x = 0f; y = 0f; z = 0f }

    fun set(joint: Int, x: Float, y: Float = 0f, z: Float = 0f) {
        angles[joint * 3] = x; angles[joint * 3 + 1] = y; angles[joint * 3 + 2] = z
    }

    fun add(joint: Int, x: Float, y: Float = 0f, z: Float = 0f) {
        angles[joint * 3] += x; angles[joint * 3 + 1] += y; angles[joint * 3 + 2] += z
    }

    fun copyFrom(o: Pose3) {
        o.angles.copyInto(angles)
        x = o.x; y = o.y; z = o.z
    }

    fun mix(from: Pose3, to: Pose3, t: Float) {
        for (i in angles.indices) angles[i] = lerp(from.angles[i], to.angles[i], t)
        x = lerp(from.x, to.x, t); y = lerp(from.y, to.y, t); z = lerp(from.z, to.z, t)
    }

    /** Drops whole turns, so that a finished roll does not unwind while mixing. */
    fun unwind() { for (i in angles.indices) angles[i] = wrapAngle(angles[i]) }
}

/** Turns a [Pose3] into the matrix palette for skinning. Reuses its arrays. */
internal class Skeleton(val rig: Rig) {
    /** One column-major 4x4 matrix per joint, bind pose to posed model space. */
    val palette = FloatArray(rig.size * 16)
    private val rotation = FloatArray(rig.size * 9) // column-major 3x3
    private val origin = FloatArray(rig.size * 3)

    fun solve(pose: Pose3) {
        val b = rig.bind
        for (i in 0 until rig.size) {
            val p = rig.parent(i)
            val o = i * 9
            val ax = pose.angles[i * 3]; val ay = pose.angles[i * 3 + 1]; val az = pose.angles[i * 3 + 2]
            val cx = cos(ax); val sx = sin(ax)
            val cy = cos(ay); val sy = sin(ay)
            val cz = cos(az); val sz = sin(az)
            // Ry * Rx * Rz
            val m0 = cy * cz + sy * sx * sz; val m1 = cx * sz; val m2 = -sy * cz + cy * sx * sz
            val m3 = -cy * sz + sy * sx * cz; val m4 = cx * cz; val m5 = sy * sz + cy * sx * cz
            val m6 = sy * cx; val m7 = -sx; val m8 = cy * cx
            if (p < 0) {
                rotation[o] = m0; rotation[o + 1] = m1; rotation[o + 2] = m2
                rotation[o + 3] = m3; rotation[o + 4] = m4; rotation[o + 5] = m5
                rotation[o + 6] = m6; rotation[o + 7] = m7; rotation[o + 8] = m8
                origin[i * 3] = b[i * 3] + pose.x
                origin[i * 3 + 1] = b[i * 3 + 1] + pose.y
                origin[i * 3 + 2] = b[i * 3 + 2] + pose.z
            } else {
                val q = p * 9
                for (r in 0..2) {
                    val a = rotation[q + r]; val c = rotation[q + 3 + r]; val d = rotation[q + 6 + r]
                    rotation[o + r] = a * m0 + c * m1 + d * m2
                    rotation[o + 3 + r] = a * m3 + c * m4 + d * m5
                    rotation[o + 6 + r] = a * m6 + c * m7 + d * m8
                    origin[i * 3 + r] = origin[p * 3 + r] + a * (b[i * 3] - b[p * 3]) +
                        c * (b[i * 3 + 1] - b[p * 3 + 1]) + d * (b[i * 3 + 2] - b[p * 3 + 2])
                }
            }
            write(i)
        }
    }

    private fun write(i: Int) {
        val o = i * 9
        val k = i * 16
        val bx = rig.bind[i * 3]; val by = rig.bind[i * 3 + 1]; val bz = rig.bind[i * 3 + 2]
        for (r in 0..2) {
            palette[k + r] = rotation[o + r]
            palette[k + 4 + r] = rotation[o + 3 + r]
            palette[k + 8 + r] = rotation[o + 6 + r]
            palette[k + 12 + r] = origin[i * 3 + r] -
                rotation[o + r] * bx - rotation[o + 3 + r] * by - rotation[o + 6 + r] * bz
        }
        palette[k + 3] = 0f; palette[k + 7] = 0f; palette[k + 11] = 0f; palette[k + 15] = 1f
    }

    /** Where a point of the bind pose is now, in model space. */
    fun point(joint: Int, x: Float, y: Float, z: Float, out: FloatArray) {
        val k = joint * 16
        for (r in 0..2) out[r] = palette[k + r] * x + palette[k + 4 + r] * y + palette[k + 8 + r] * z + palette[k + 12 + r]
    }

    /**
     * Places a joint by hand: at (x, y, z), with its bind-pose downward axis along the given
     * direction. Used for cloth and chains.
     */
    fun hang(joint: Int, x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float) {
        val l = 1f / sqrt(dx * dx + dy * dy + dz * dz + 1e-12f)
        val yx = -dx * l; val yy = -dy * l; val yz = -dz * l
        // Keep the wide side across the body: x stays as close to the model's x axis as it can.
        var xx = 1f - yx * yx; var xy = -yx * yy; var xz = -yx * yz
        val n = sqrt(xx * xx + xy * xy + xz * xz)
        if (n < 1e-3f) { xx = 0f; xy = 0f; xz = 1f } else { xx /= n; xy /= n; xz /= n }
        val o = joint * 9
        rotation[o] = xx; rotation[o + 1] = xy; rotation[o + 2] = xz
        rotation[o + 3] = yx; rotation[o + 4] = yy; rotation[o + 5] = yz
        rotation[o + 6] = xy * yz - xz * yy; rotation[o + 7] = xz * yx - xx * yz; rotation[o + 8] = xx * yy - xy * yx
        origin[joint * 3] = x; origin[joint * 3 + 1] = y; origin[joint * 3 + 2] = z
        write(joint)
    }
}

/** A hanging chain of points simulated in world space, so that running and turning drag it along. */
internal class ClothChain(private val count: Int, private val link: Float) {
    private val now = FloatArray(count * 3)
    private val before = FloatArray(count * 3)
    private var started = false

    fun x(i: Int) = now[i * 3]
    fun y(i: Int) = now[i * 3 + 1]
    fun z(i: Int) = now[i * 3 + 2]

    fun reset() { started = false }

    /**
     * [ax]..[az] is where the first point is held; the body is an upright cylinder at [bx], [bz]
     * that the chain may not enter. Wind is in metres per second squared.
     */
    fun step(
        ax: Float, ay: Float, az: Float, bx: Float, bz: Float, bodyRadius: Float,
        windX: Float, windY: Float, windZ: Float, gravity: Float, dt: Float,
    ) {
        if (!started) {
            for (i in 0 until count) {
                now[i * 3] = ax; now[i * 3 + 1] = ay - i * link; now[i * 3 + 2] = az
            }
            now.copyInto(before)
            started = true
        }
        if (dt > 0f) {
            val keep = 1f - minOf(0.5f, 2.6f * dt)
            for (i in 1 until count) {
                val o = i * 3
                move(o, windX, dt, keep)
                move(o + 1, windY - gravity, dt, keep)
                move(o + 2, windZ, dt, keep)
            }
        }
        for (pass in 0 until 5) {
            now[0] = ax; now[1] = ay; now[2] = az
            for (i in 1 until count) {
                val o = i * 3
                val p = o - 3
                val dx = now[o] - now[p]; val dy = now[o + 1] - now[p + 1]; val dz = now[o + 2] - now[p + 2]
                val d = sqrt(dx * dx + dy * dy + dz * dz) + 1e-6f
                val pull = (d - link) / d
                val mine = if (i == 1) 1f else 0.5f
                now[o] -= dx * pull * mine; now[o + 1] -= dy * pull * mine; now[o + 2] -= dz * pull * mine
                if (i > 1) {
                    now[p] += dx * pull * 0.5f; now[p + 1] += dy * pull * 0.5f; now[p + 2] += dz * pull * 0.5f
                }
                val rx = now[o] - bx; val rz = now[o + 2] - bz
                val r = sqrt(rx * rx + rz * rz)
                if (r < bodyRadius && r > 1e-4f) {
                    now[o] = bx + rx / r * bodyRadius
                    now[o + 2] = bz + rz / r * bodyRadius
                }
            }
        }
    }

    private fun move(k: Int, force: Float, dt: Float, keep: Float) {
        val v = (now[k] - before[k]) * keep
        before[k] = now[k]
        now[k] += v + force * dt * dt
    }
}
