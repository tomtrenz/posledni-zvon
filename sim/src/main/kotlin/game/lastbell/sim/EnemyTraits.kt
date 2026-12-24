package game.lastbell.sim

import game.lastbell.core.EnemyKind

/** Everything that tells one kind of enemy from another. Distances are between body centres. */
internal class EnemyTraits(
    val radius: Float,
    val height: Float,
    val speed: Float,
    val turn: Float,
    /** Starts a strike when this close. */
    val engage: Float,
    /** The strike lands up to here. */
    val reach: Float,
    val windup: Float,
    val recover: Float,
    val stagger: Float,
    /** After a stagger, seconds before the next one is possible. */
    val poise: Float,
    /** Heavy enemies finish a strike they have started. */
    val steadyWindup: Boolean,
    val knockback: Float,
) {
    companion object {
        private val DIVER = EnemyTraits(
            radius = 0.45f, height = 1.8f, speed = 2.6f, turn = 6f, engage = 1.75f, reach = 2.2f,
            windup = 0.55f, recover = 0.9f, stagger = 0.5f, poise = 0f, steadyWindup = false, knockback = 3f,
        )
        private val HARBOURMASTER = EnemyTraits(
            radius = 0.65f, height = 2.6f, speed = 2.9f, turn = 5f, engage = 2.6f, reach = 3.1f,
            windup = 0.62f, recover = 1.0f, stagger = 0.35f, poise = 2.5f, steadyWindup = true, knockback = 1.5f,
        )

        fun of(kind: EnemyKind): EnemyTraits = when (kind) {
            EnemyKind.DIVER -> DIVER
            EnemyKind.HARBOURMASTER -> HARBOURMASTER
        }
    }
}
