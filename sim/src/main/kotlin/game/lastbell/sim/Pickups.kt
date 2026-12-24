package game.lastbell.sim

import game.lastbell.core.Checkpoint
import game.lastbell.core.GameEvent
import game.lastbell.core.LevelSpec
import kotlin.math.abs

/** Lanterns and letters. Progress here survives a respawn. */
internal class Pickups(private val level: LevelSpec, private val events: MutableList<GameEvent>) {
    private var reached = -1
    var letters: Set<Int> = emptySet(); private set
    val checkpoint: Checkpoint? get() = level.checkpoints.getOrNull(reached)

    fun tick(player: PlayerController) {
        val b = player.body
        // Only later lanterns count, so running back never loses progress.
        for (i in level.checkpoints.lastIndex downTo reached + 1) {
            val c = level.checkpoints[i]
            if (length2(b.x - c.position.x, b.z - c.position.z) <= WorldTuning.CHECKPOINT_RANGE &&
                abs(b.y - c.position.y) <= WorldTuning.CHECKPOINT_RISE
            ) {
                reached = i
                player.heal()
                events += GameEvent.CheckpointLit(c.id)
                break
            }
        }
        for (i in level.letters.indices) {
            if (i in letters) continue
            val at = level.letters[i]
            val dx = at.x - b.x
            val dy = at.y - at.y.coerceIn(b.y, b.y + b.height)
            val dz = at.z - b.z
            if (dx * dx + dy * dy + dz * dz <= WorldTuning.LETTER_RANGE * WorldTuning.LETTER_RANGE) {
                letters = letters + i
                events += GameEvent.LetterFound(i)
            }
        }
    }
}
