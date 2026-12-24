package game.lastbell.sim

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

internal const val TAU = (2.0 * PI).toFloat()
private const val HALF_TURN = PI.toFloat()

/** Inverse of Vec3.fromYaw for a horizontal direction. */
internal fun yawOf(dx: Float, dz: Float): Float = atan2(-dx, -dz)

internal fun wrapAngle(angle: Float): Float {
    var a = angle % TAU
    if (a > HALF_TURN) a -= TAU
    if (a < -HALF_TURN) a += TAU
    return a
}

internal fun turnTowards(from: Float, to: Float, maxDelta: Float): Float =
    wrapAngle(from + wrapAngle(to - from).coerceIn(-maxDelta, maxDelta))

internal fun approach(from: Float, to: Float, maxDelta: Float): Float =
    from + (to - from).coerceIn(-maxDelta, maxDelta)

internal fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

internal fun length2(x: Float, z: Float): Float = sqrt(x * x + z * z)
