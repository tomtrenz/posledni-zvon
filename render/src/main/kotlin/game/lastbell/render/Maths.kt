package game.lastbell.render

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

internal const val TAU = (2.0 * PI).toFloat()
internal const val HALF_PI = (PI / 2.0).toFloat()

internal fun clamp01(x: Float) = if (x < 0f) 0f else if (x > 1f) 1f else x
internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun smoothstep(a: Float, b: Float, x: Float): Float {
    val t = clamp01((x - a) / (b - a))
    return t * t * (3f - 2f * t)
}

/** Moves towards [target] at the same pace for any frame rate. */
internal fun damp(value: Float, target: Float, rate: Float, dt: Float) =
    target + (value - target) * exp(-rate * dt)

internal fun wrapAngle(a: Float): Float = a - TAU * floor((a + PI.toFloat()) / TAU)

/** Piecewise smooth curve through four keys, without allocating. */
internal fun keys(
    t: Float, t0: Float, v0: Float, t1: Float, v1: Float, t2: Float, v2: Float, t3: Float, v3: Float,
): Float = when {
    t <= t1 -> lerp(v0, v1, smoothstep(t0, t1, t))
    t <= t2 -> lerp(v1, v2, smoothstep(t1, t2, t))
    else -> lerp(v2, v3, smoothstep(t2, t3, t))
}

/** Column-major 4x4 matrices, as Filament expects. */
internal object Mat4 {
    fun identity(m: FloatArray = FloatArray(16)): FloatArray {
        m.fill(0f)
        m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f
        return m
    }

    /** [out] must differ from [a] and [b]. */
    fun multiply(out: FloatArray, a: FloatArray, b: FloatArray) {
        for (c in 0..3) for (r in 0..3) {
            out[c * 4 + r] = a[r] * b[c * 4] + a[4 + r] * b[c * 4 + 1] +
                a[8 + r] * b[c * 4 + 2] + a[12 + r] * b[c * 4 + 3]
        }
    }

    /** Translation, then a turn by [yaw] about Y, then uniform [scale]. */
    fun placed(out: FloatArray, x: Float, y: Float, z: Float, yaw: Float = 0f, scale: Float = 1f): FloatArray {
        val c = cos(yaw) * scale
        val s = sin(yaw) * scale
        out[0] = c; out[1] = 0f; out[2] = -s; out[3] = 0f
        out[4] = 0f; out[5] = scale; out[6] = 0f; out[7] = 0f
        out[8] = s; out[9] = 0f; out[10] = c; out[11] = 0f
        out[12] = x; out[13] = y; out[14] = z; out[15] = 1f
        return out
    }

    /**
     * Translation, a turn by [yaw], then a tilt by [swing]. Something hanging down at swing 0 moves
     * towards Vec3.fromYaw(yaw) as swing grows.
     */
    fun hanging(out: FloatArray, x: Float, y: Float, z: Float, yaw: Float, swing: Float): FloatArray {
        val cy = cos(yaw); val sy = sin(yaw)
        val cs = cos(swing); val ss = sin(swing)
        out[0] = cy; out[1] = 0f; out[2] = -sy; out[3] = 0f
        out[4] = sy * ss; out[5] = cs; out[6] = cy * ss; out[7] = 0f
        out[8] = sy * cs; out[9] = -ss; out[10] = cy * cs; out[11] = 0f
        out[12] = x; out[13] = y; out[14] = z; out[15] = 1f
        return out
    }
}

/**
 * Writes the quaternion that turns +Z onto the unit normal. Filament reads the handedness of the
 * tangent frame from the sign of w, so w stays above zero.
 */
internal fun normalToQuaternion(nx: Float, ny: Float, nz: Float, out: FloatArray) {
    if (nz < -0.9999f) {
        out[0] = 1f; out[1] = 0f; out[2] = 0f; out[3] = 1e-4f
        return
    }
    val x = -ny
    val y = nx
    val w = 1f + nz
    val l = 1f / sqrt(x * x + y * y + w * w)
    out[0] = x * l; out[1] = y * l; out[2] = 0f; out[3] = w * l
}

/** Smooth noise that repeats every [period] cells. */
internal object TileNoise {
    private fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    fun value(x: Float, y: Float, period: Int, seed: Int): Float {
        val fx = floor(x); val fy = floor(y)
        val ix = fx.toInt(); val iy = fy.toInt()
        val tx = x - fx; val ty = y - fy
        val sx = tx * tx * (3f - 2f * tx); val sy = ty * ty * (3f - 2f * ty)
        val x0 = ix.mod(period); val x1 = (ix + 1).mod(period)
        val y0 = iy.mod(period); val y1 = (iy + 1).mod(period)
        return lerp(
            lerp(hash(x0, y0, seed), hash(x1, y0, seed), sx),
            lerp(hash(x0, y1, seed), hash(x1, y1, seed), sx), sy,
        )
    }

    /** [u] and [v] in 0..1 cover the whole tile; the result is about 0..1. */
    fun fbm(u: Float, v: Float, cells: Int, octaves: Int, seed: Int): Float {
        var sum = 0f
        var weight = 0.5f
        var total = 0f
        var period = cells
        for (o in 0 until octaves) {
            sum += weight * value(u * period, v * period, period, seed + o)
            total += weight
            weight *= 0.5f
            period *= 2
        }
        return sum / total
    }
}

/** A damped spring towards zero, pushed from outside. */
internal class Spring(private val stiffness: Float, private val damping: Float, private val limit: Float) {
    var value = 0f
        private set
    private var speed = 0f

    fun step(push: Float, dt: Float): Float {
        speed += (push - stiffness * value - damping * speed) * dt
        value += speed * dt
        if (abs(value) > limit) {
            value = if (value > 0f) limit else -limit
            speed = 0f
        }
        return value
    }

    fun reset() { value = 0f; speed = 0f }
}
