package game.lastbell.core

/** One frame of player intent. Buttons are edges: true only on the frame they are pressed. */
data class GameInput(
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val cameraYaw: Float = 0f,
    val jump: Boolean = false,
    val attack: Boolean = false,
    val dodge: Boolean = false,
)

enum class Phase { PLAYING, DROWNED, WON }
enum class Pose { IDLE, RUN, JUMP, FALL, HANG, CLIMB, DODGE, ATTACK, HURT, DEAD }

data class ActorState(
    val id: Int,
    val position: Vec3,
    val yaw: Float,
    val pose: Pose,
    /** Seconds spent in [pose]; drives animation. */
    val poseTime: Float,
    val health: Int,
    /** 0..1 warning before a strike lands. */
    val windup: Float = 0f,
)

data class SolidState(val id: Int, val offset: Vec3, val shaking: Boolean, val present: Boolean)

/** [value] is the anchor or capstan angle in radians, or 1/0 for steam on/off. */
data class HazardState(val id: Int, val value: Float)

/** Immutable snapshot. Renderer, HUD, phone map and audio read only this. */
data class WorldState(
    val time: Float,
    val phase: Phase,
    val player: ActorState,
    val enemies: List<ActorState>,
    /** Only solids that differ from their [LevelSpec] placement. */
    val solids: List<SolidState>,
    val hazards: List<HazardState>,
    val waterY: Float,
    val checkpointId: Int?,
    val collectedLetters: Set<Int>,
)

sealed interface GameEvent {
    data class Step(val at: Vec3, val surface: Surface) : GameEvent
    data class Landed(val at: Vec3, val speed: Float) : GameEvent
    data class Hit(val at: Vec3, val onPlayer: Boolean) : GameEvent
    data class EnemyDown(val id: Int, val at: Vec3) : GameEvent
    data class CheckpointLit(val id: Int) : GameEvent
    data class LetterFound(val index: Int) : GameEvent
    data class PlankCracked(val solidId: Int) : GameEvent
    data object Jumped : GameEvent
    data object Swung : GameEvent
    data object Drowned : GameEvent
    data object BellRung : GameEvent
}
