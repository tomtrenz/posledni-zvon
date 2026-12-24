package game.lastbell.ui

import game.lastbell.core.CameraPose
import game.lastbell.core.GameInput
import kotlin.math.PI
import kotlin.math.hypot

/** Collects touches on the main thread; the game loop calls [poll] once per frame. */
class Controls {
    private var moveX = 0f
    private var moveY = 0f
    private var jump = false
    private var attack = false
    private var dodge = false
    private var sinceLook = LOOK_REST
    private var pitch = DEFAULT_PITCH

    var yaw = 0f
        private set

    val camera: CameraPose get() = CameraPose(yaw, pitch, DISTANCE)

    fun reset(yaw: Float) {
        this.yaw = yaw
        pitch = DEFAULT_PITCH
        sinceLook = LOOK_REST
        releaseAll()
    }

    fun releaseAll() {
        moveX = 0f; moveY = 0f
        jump = false; attack = false; dodge = false
    }

    /** Stick deflection, -1..1 on both axes, up positive. */
    fun move(x: Float, y: Float) {
        val length = hypot(x, y)
        val scale = if (length < DEAD_ZONE) 0f else 1f / length.coerceAtLeast(1f)
        moveX = x * scale
        moveY = y * scale
    }

    fun look(dxDp: Float, dyDp: Float) {
        yaw = wrap(yaw - dxDp * LOOK_SPEED)
        pitch = (pitch - dyDp * LOOK_SPEED).coerceIn(-1.1f, 0.35f)
        sinceLook = 0f
    }

    fun pressJump() { jump = true }
    fun pressAttack() { attack = true }
    fun pressDodge() { dodge = true }

    fun poll(dt: Float): GameInput {
        sinceLook += dt
        // Steering sideways swings the camera round, so corners need only one thumb.
        if (sinceLook > LOOK_REST) yaw = wrap(yaw - moveX * AUTO_TURN * dt)
        return GameInput(moveX, moveY, yaw, jump, attack, dodge).also {
            jump = false; attack = false; dodge = false
        }
    }

    private fun wrap(a: Float): Float {
        val turn = (2 * PI).toFloat()
        val r = (a + PI.toFloat()).mod(turn)
        return r - PI.toFloat()
    }

    private companion object {
        const val DEAD_ZONE = 0.14f
        const val LOOK_SPEED = 0.0085f
        const val LOOK_REST = 0.8f
        const val AUTO_TURN = 1.5f
        const val DEFAULT_PITCH = -0.3f
        const val DISTANCE = 5.4f
    }
}
