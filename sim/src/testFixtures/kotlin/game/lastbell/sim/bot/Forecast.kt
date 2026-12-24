package game.lastbell.sim.bot

import game.lastbell.core.Hazard
import game.lastbell.core.Vec3
import game.lastbell.sim.Motion
import kotlin.math.abs

/** Looks a moment into the future of every hazard along an imagined path. */
internal class Forecast(private val hazards: List<Hazard>) {

    /** Whether some hazard can ever reach this spot. Everywhere else is a good place to wait. */
    fun exposed(p: Vec3): Boolean = hazards.any { h ->
        val d = (p - Motion.origin(h)).horizontal
        when (h) {
            is Hazard.SwingingAnchor -> {
                val along = Vec3.fromYaw(h.swingYaw)
                p.y < h.pivot.y && h.pivot.y - p.y < h.length + 3f &&
                    abs(d.dot(along)) < Motion.reach(h) + ROOM &&
                    abs(d.x * along.z - d.z * along.x) < Hazard.ANCHOR_RADIUS + ROOM
            }
            is Hazard.SteamVent -> p.y - h.base.y in -1.7f..h.height && d.length < Motion.reach(h) + ROOM
            is Hazard.Capstan -> p.y - h.center.y in -1.7f..1.5f && d.length < Motion.reach(h) + ROOM
        }
    }

    /** Seconds until the path is hit, or null when nothing happens for [horizon] seconds. */
    fun firstHit(now: Double, horizon: Float, path: (Float) -> Vec3): Float? {
        var t = 0f
        while (t <= horizon) {
            if (hitAt(now + t, path(t))) return t
            t += TICK
        }
        return null
    }

    /**
     * Like [firstHit], but follows the path until it is out of the next hazard's range again:
     * once in there, stopping is not an option.
     */
    fun firstHitUntilClear(now: Double, path: (Float) -> Vec3): Float? {
        var t = 0f
        var entered = false
        var calm = 0
        while (t <= LONGEST) {
            val feet = path(t)
            if (exposed(feet)) { entered = true; calm = 0 } else calm++
            if (hitAt(now + t, feet)) return t
            if (entered && calm >= 3 || !entered && t > APPROACH) return null
            t += TICK
        }
        return null
    }

    private fun hitAt(time: Double, feet: Vec3) = hazards.any { h ->
        flat(Motion.origin(h), feet) < Motion.reach(h) + 1f && Motion.touches(h, time, feet, MARGIN)
    }

    companion object {
        const val SPEED = 6f
        private const val TICK = 0.04f
        private const val APPROACH = 0.5f
        private const val LONGEST = 4f
        private const val MARGIN = 0.12f
        private const val ROOM = 0.55f

        /** Height above the take-off point [t] seconds into a jump. */
        fun arc(t: Float): Float = maxOf(0f, 8.6f * t - 11f * t * t)
    }
}
