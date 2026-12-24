package game.lastbell.sim

import game.lastbell.core.Aabb
import game.lastbell.core.GameEvent
import game.lastbell.core.GameInput
import game.lastbell.core.LevelSpec
import game.lastbell.core.Pose
import game.lastbell.core.Solid
import game.lastbell.core.Tide
import game.lastbell.core.Vec3

internal const val FRAME = 1f / 60f

/** Forward is -Z, as with camera yaw 0. */
internal val FORWARD = GameInput(moveY = 1f)
internal val BACK = GameInput(moveY = -1f)
internal val NOTHING = GameInput()

/** A sea far below that practically does not rise. */
internal val CALM_SEA = Tide(startY = -40f, slowest = 0f, fastest = 0f)

/** A solid given by its corners in x and z and by its top. */
internal fun slab(
    id: Int, x: ClosedFloatingPointRange<Float>, z: ClosedFloatingPointRange<Float>,
    top: Float, thick: Float = 1f, collapseAfter: Float? = null,
) = Solid(
    id,
    Aabb(
        Vec3((x.start + x.endInclusive) / 2, top - thick / 2, (z.start + z.endInclusive) / 2),
        Vec3((x.endInclusive - x.start) / 2, thick / 2, (z.endInclusive - z.start) / 2),
    ),
    collapseAfter = collapseAfter,
)

internal fun floor(half: Float = 20f) = slab(1, -half..half, -half..half, top = 0f)

internal fun stage(vararg solids: Solid, spawn: Vec3 = Vec3.ZERO, goal: Vec3 = Vec3(0f, 0f, 500f)) =
    LevelSpec("test", "Test", spawn, 0f, solids.toList(), goal = goal, tide = CALM_SEA)

/** Runs a level frame by frame and remembers what happened. */
internal class Player(level: LevelSpec, private val frame: Float = FRAME) {
    val sim = LastBellSim(level)
    val events = ArrayList<GameEvent>()

    val state get() = sim.state
    val me get() = sim.state.player
    val at get() = me.position
    val airborne get() = me.pose == Pose.JUMP || me.pose == Pose.FALL

    init { hold(NOTHING, 0.1f); events.clear() }

    fun frame(input: GameInput): List<GameEvent> = sim.step(frame, input).also { events += it }

    fun hold(input: GameInput, seconds: Float) = repeat((seconds / frame + 0.5f).toInt()) { frame(input) }

    /** Repeats [input] until [done]; returns the seconds it took. Fails when it takes too long. */
    fun until(input: GameInput = NOTHING, limit: Float = 10f, done: (Player) -> Boolean): Float {
        var t = 0f
        while (!done(this)) {
            check(t < limit) { "nothing happened in $limit s, player $me" }
            frame(input)
            t += frame
        }
        return t
    }

    inline fun <reified E : GameEvent> count() = events.count { it is E }
}
