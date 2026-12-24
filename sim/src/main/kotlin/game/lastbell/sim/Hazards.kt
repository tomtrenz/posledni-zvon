package game.lastbell.sim

import game.lastbell.core.Hazard
import game.lastbell.core.HazardState

/** Applies hazard shapes from [Motion] to the player. A new hazard only needs its branch there. */
internal class HazardSystem(private val hazards: List<Hazard>) {
    private val origins = hazards.map(Motion::origin)
    private val reaches = FloatArray(hazards.size) { Motion.reach(hazards[it]) + 1f }

    fun tick(time: Double, player: PlayerController) {
        val b = player.body
        for (i in hazards.indices) {
            if (length2(b.x - origins[i].x, b.z - origins[i].z) > reaches[i]) continue
            val hazard = hazards[i]
            val feet = b.position
            if (!Motion.touches(hazard, time, feet)) continue
            val push = Motion.pushDirection(hazard, time, feet, b.yaw)
            player.damage(push.x, push.z, WorldTuning.HAZARD_PUSH, WorldTuning.HAZARD_POP)
        }
    }

    fun snapshot(time: Double): List<HazardState> = hazards.map { HazardState(it.id, Motion.value(it, time)) }
}
