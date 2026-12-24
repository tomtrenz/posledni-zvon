package game.lastbell.sim

import game.lastbell.core.Tide

/** Rising sea. Hurries when the player is far above it and holds back when it is close. */
internal class TideModel(private val spec: Tide) {
    private var level = spec.startY.toDouble()
    val y: Float get() = level.toFloat()

    fun tick(dt: Float, playerY: Float) {
        val far = (playerY - y - WorldTuning.TIDE_NEAR) / (WorldTuning.TIDE_FAR - WorldTuning.TIDE_NEAR)
        val t = far.coerceIn(0f, 1f)
        level += (lerp(spec.slowest, spec.fastest, t * t) * dt).toDouble()
    }

    fun drowns(feetY: Float): Boolean = y - feetY >= WorldTuning.DROWN_DEPTH

    /** The sea never jumps up on respawn, it only sinks. */
    fun lowerBelow(checkpointY: Float) {
        level = minOf(level, (checkpointY - WorldTuning.RESPAWN_WATER_DROP).toDouble())
    }
}
