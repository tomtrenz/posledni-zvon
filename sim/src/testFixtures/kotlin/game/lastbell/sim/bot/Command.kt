package game.lastbell.sim.bot

import game.lastbell.core.GameInput
import game.lastbell.core.Vec3

/** World-space wish of the bot. [toInput] uses camera yaw 0, where the stick maps to +X and -Z. */
internal data class Command(
    val x: Float = 0f,
    val z: Float = 0f,
    val jump: Boolean = false,
    val attack: Boolean = false,
    val dodge: Boolean = false,
) {
    fun toInput() = GameInput(moveX = x, moveY = -z, cameraYaw = 0f, jump = jump, attack = attack, dodge = dodge)

    companion object {
        val STAY = Command()

        /** Runs to a point and slows down in time to stop there. */
        fun towards(from: Vec3, to: Vec3, gain: Float = 0.9f): Command {
            val d = (to - from).horizontal
            val length = d.length
            if (length < 0.05f) return STAY
            val push = (length * gain).coerceIn(0.12f, 1f)
            return Command(d.x / length * push, d.z / length * push)
        }
    }
}
