package game.lastbell.sim

import game.lastbell.core.Hazard
import game.lastbell.core.Mover
import game.lastbell.core.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Everything that moves as a pure function of time, and the exact shapes that hurt.
 * Shared by the simulation and the route bot, so both always agree.
 * Capstan arms point along Vec3.fromYaw(value) and the opposite way.
 */
object Motion {
    /** Steam is visible this long before it burns. */
    const val STEAM_GRACE = 0.2f
    const val CAPSTAN_BAR_HALF = 0.12f

    /** Forgiving hurt shape, slimmer than the collision body. */
    private const val HURT_RADIUS = 0.28f
    private const val HURT_HEIGHT = 1.6f

    private fun cycle(time: Double, period: Float, phase: Float): Double {
        val c = time / max(period, 0.01f) + phase
        return c - floor(c)
    }

    fun moverOffset(mover: Mover, time: Double): Vec3 {
        val t = 0.5 - 0.5 * cos(2.0 * PI * cycle(time, mover.period, mover.phase))
        return mover.travel * t.toFloat()
    }

    /** Angle from straight down; positive swings towards Vec3.fromYaw(swingYaw). */
    fun anchorAngle(anchor: Hazard.SwingingAnchor, time: Double): Float =
        (anchor.amplitude * sin(2.0 * PI * cycle(time, anchor.period, anchor.phase))).toFloat()

    fun anchorPosition(anchor: Hazard.SwingingAnchor, angle: Float): Vec3 =
        anchor.pivot + Vec3.fromYaw(anchor.swingYaw) * (sin(angle) * anchor.length) +
            Vec3(0f, -cos(angle) * anchor.length, 0f)

    /** Seconds since the vent last opened. It is on while this is below onSeconds. */
    private fun steamClock(vent: Hazard.SteamVent, time: Double): Float {
        val period = vent.onSeconds + vent.offSeconds
        return (cycle(time, period, vent.phase) * period).toFloat()
    }

    fun steamOn(vent: Hazard.SteamVent, time: Double): Boolean = steamClock(vent, time) < vent.onSeconds

    fun capstanAngle(capstan: Hazard.Capstan, time: Double): Float =
        ((capstan.radiansPerSecond * time) % (2.0 * PI)).toFloat()

    /** The number published in HazardState.value. */
    fun value(hazard: Hazard, time: Double): Float = when (hazard) {
        is Hazard.SwingingAnchor -> anchorAngle(hazard, time)
        is Hazard.SteamVent -> if (steamOn(hazard, time)) 1f else 0f
        is Hazard.Capstan -> capstanAngle(hazard, time)
    }

    /** Whether the hazard would hurt somebody standing at [feet]. */
    fun touches(hazard: Hazard, time: Double, feet: Vec3, margin: Float = 0f): Boolean = when (hazard) {
        is Hazard.SwingingAnchor -> {
            val at = anchorPosition(hazard, anchorAngle(hazard, time))
            val dy = at.y - at.y.coerceIn(feet.y + HURT_RADIUS, feet.y + HURT_HEIGHT - HURT_RADIUS)
            val dx = at.x - feet.x
            val dz = at.z - feet.z
            sqrt(dx * dx + dy * dy + dz * dz) < Hazard.ANCHOR_RADIUS + HURT_RADIUS + margin
        }

        is Hazard.SteamVent -> {
            val clock = steamClock(hazard, time)
            val burning = clock >= STEAM_GRACE - margin && clock < hazard.onSeconds + margin
            burning && feet.y < hazard.base.y + hazard.height + margin &&
                feet.y + HURT_HEIGHT > hazard.base.y - margin &&
                length2(feet.x - hazard.base.x, feet.z - hazard.base.z) < Hazard.STEAM_RADIUS + HURT_RADIUS + margin
        }

        is Hazard.Capstan -> {
            val bar = hazard.center.y + Hazard.CAPSTAN_BAR_HEIGHT
            if (feet.y > bar + CAPSTAN_BAR_HALF + margin || feet.y + HURT_HEIGHT < bar - CAPSTAN_BAR_HALF - margin) {
                false
            } else {
                val arm = Vec3.fromYaw(capstanAngle(hazard, time))
                val dx = feet.x - hazard.center.x
                val dz = feet.z - hazard.center.z
                val along = dx * arm.x + dz * arm.z
                val aside = abs(dx * arm.z - dz * arm.x)
                val past = max(0f, abs(along) - hazard.radius)
                length2(aside, past) < CAPSTAN_BAR_HALF + HURT_RADIUS + margin
            }
        }
    }

    /** Horizontal direction in which a hit throws the player. Never zero. */
    fun pushDirection(hazard: Hazard, time: Double, feet: Vec3, facing: Float): Vec3 {
        val away = when (hazard) {
            is Hazard.SwingingAnchor -> {
                val swing = anchorAngle(hazard, time + 0.01) - anchorAngle(hazard, time)
                Vec3.fromYaw(hazard.swingYaw) * (if (swing >= 0f) 1f else -1f)
            }

            is Hazard.SteamVent -> (feet - hazard.base).horizontal
            is Hazard.Capstan -> {
                val out = (feet - hazard.center).horizontal
                // Positive yaw turns -Z towards -X, so the tangent of (x, z) is (z, -x).
                val spin = if (hazard.radiansPerSecond >= 0f) 1f else -1f
                Vec3(out.z * spin, 0f, -out.x * spin) + out * 0.4f
            }
        }
        val unit = away.normalized()
        return if (unit == Vec3.ZERO) Vec3.fromYaw(facing) * -1f else unit
    }

    /** Horizontal reach of the hazard around [origin]; useful for a quick rejection. */
    fun reach(hazard: Hazard): Float = when (hazard) {
        is Hazard.SwingingAnchor ->
            hazard.length * sin(min(abs(hazard.amplitude), (PI / 2).toFloat())) + Hazard.ANCHOR_RADIUS
        is Hazard.SteamVent -> Hazard.STEAM_RADIUS
        is Hazard.Capstan -> hazard.radius + CAPSTAN_BAR_HALF
    }

    fun origin(hazard: Hazard): Vec3 = when (hazard) {
        is Hazard.SwingingAnchor -> hazard.pivot
        is Hazard.SteamVent -> hazard.base
        is Hazard.Capstan -> hazard.center
    }
}
