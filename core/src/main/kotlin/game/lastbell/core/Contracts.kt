package game.lastbell.core

/** Deterministic: the same level, steps and inputs always give the same states. */
interface GameSim {
    val level: LevelSpec
    val state: WorldState
    fun step(dt: Float, input: GameInput): List<GameEvent>
    fun respawn()
    fun restart()
}

data class CameraPose(val yaw: Float, val pitch: Float, val distance: Float)

interface GameRenderer {
    fun load(level: LevelSpec)
    fun render(state: WorldState, camera: CameraPose, events: List<GameEvent>, dt: Float)
    fun release()
}

interface GameAudio {
    fun load(level: LevelSpec)
    /** Call every frame, also while paused. [cameraYaw] keeps stereo in line with the picture. */
    fun update(state: WorldState, events: List<GameEvent>, cameraYaw: Float)
    fun setPaused(paused: Boolean)
    fun release()
}
