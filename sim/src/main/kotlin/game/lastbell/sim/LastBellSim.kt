package game.lastbell.sim

import game.lastbell.core.GameEvent
import game.lastbell.core.GameInput
import game.lastbell.core.GameSim
import game.lastbell.core.LevelSpec
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState

/**
 * The game rules without any graphics. Runs at a fixed 120 Hz whatever the frame rate is; [state]
 * is blended between the last two substeps, so motion stays smooth on any display.
 *
 * Buttons are remembered until a substep has used them, so a press on a very short frame is not
 * lost, and a long frame uses it only once.
 */
class LastBellSim(override val level: LevelSpec) : GameSim {
    private val events = ArrayList<GameEvent>()
    private val intent = Intent()
    private var world = World(level, events)
    private var pending = 0.0

    override var state: WorldState = world.snapshot(1f)
        private set

    override fun step(dt: Float, input: GameInput): List<GameEvent> {
        steer(input)
        if (dt > 0f) pending += minOf(dt, WorldTuning.MAX_FRAME).toDouble()
        while (pending >= WorldTuning.STEP - ROUNDING) {
            pending -= WorldTuning.STEP
            world.tick(intent)
            intent.releaseButtons()
        }
        state = world.snapshot((pending / WorldTuning.STEP).toFloat().coerceIn(0f, 1f))
        if (events.isEmpty()) return emptyList()
        val out = events.toList()
        events.clear()
        return out
    }

    override fun respawn() {
        world.respawn()
        settle()
    }

    override fun restart() {
        world = World(level, events)
        settle()
    }

    private fun settle() {
        events.clear()
        intent.clear()
        pending = 0.0
        state = world.snapshot(1f)
    }

    private fun steer(input: GameInput) {
        val forward = Vec3.fromYaw(input.cameraYaw)
        // Right of the camera is forward turned by -90 degrees.
        var x = forward.x * input.moveY - forward.z * input.moveX
        var z = forward.z * input.moveY + forward.x * input.moveX
        val length = length2(x, z)
        if (length >= PlayerTuning.STICK_DEADZONE) {
            if (length > 1f) { x /= length; z /= length }
            intent.strength = minOf(length, 1f)
        } else {
            x = 0f
            z = 0f
            intent.strength = 0f
        }
        intent.x = x
        intent.z = z
        intent.jump = intent.jump || input.jump
        intent.attack = intent.attack || input.attack
        intent.dodge = intent.dodge || input.dodge
    }

    private companion object {
        /** Lets float frame times such as 1/60 s yield exactly two substeps. */
        const val ROUNDING = 1e-6
    }
}
