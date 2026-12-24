package game.lastbell.sim

import game.lastbell.core.ActorState
import game.lastbell.core.EnemyKind
import game.lastbell.core.GameEvent
import game.lastbell.core.LevelSpec
import game.lastbell.core.Vec3
import kotlin.math.abs

/** The whole crowd: takes turns striking, keeps bodies apart and receives the player's swings. */
internal class EnemySystem(
    level: LevelSpec,
    private val collider: Collider,
    field: SolidField,
    private val events: MutableList<GameEvent>,
) : TargetFinder {
    private val actors = level.enemies.map { EnemyActor(it, collider, field) }
    private var sinceStrike = STRIKE_SPACING

    /** True when nobody guards the bell any more. */
    val bellIsFree: Boolean get() = actors.none { it.spawn.kind == EnemyKind.HARBOURMASTER && it.alive }

    private val mayStrike: (Float) -> Boolean = { inSeconds ->
        sinceStrike + inSeconds >= STRIKE_SPACING &&
            actors.none { a -> a.strikeIn.let { it != null && abs(it - inSeconds) < STRIKE_SPACING } }
    }

    fun remember() { for (i in actors.indices) actors[i].body.remember() }
    fun ride() { for (i in actors.indices) actors[i].ride() }

    /** Living enemies go home with full health; defeated ones stay down. */
    fun regroup() {
        for (a in actors) a.reset()
        sinceStrike = STRIKE_SPACING
    }

    fun tick(dt: Float, player: PlayerController, hostile: Boolean) {
        sinceStrike += dt
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.tick(dt, player, hostile, mayStrike)) continue
            sinceStrike = 0f
            if (!a.reaches(player)) continue
            val dx = player.body.x - a.body.x
            val dz = player.body.z - a.body.z
            val d = length2(dx, dz)
            val ahead = Vec3.fromYaw(a.body.yaw)
            val pushX = if (d > 0.05f) dx / d else ahead.x
            val pushZ = if (d > 0.05f) dz / d else ahead.z
            player.damage(pushX, pushZ, WorldTuning.STRIKE_PUSH, 0f)
        }
        spread(dt)
    }

    /** Enemies do not stand inside each other. */
    private fun spread(dt: Float) {
        for (i in actors.indices) for (j in i + 1 until actors.size) {
            val a = actors[i]
            val b = actors[j]
            if (!a.alive || !b.alive || abs(a.body.y - b.body.y) > 1f) continue
            val dx = b.body.x - a.body.x
            val dz = b.body.z - a.body.z
            val d = length2(dx, dz)
            if (d >= a.traits.radius + b.traits.radius + 0.2f) continue
            val nx = if (d > 0.01f) dx / d else 1f
            val nz = if (d > 0.01f) dz / d else 0f
            collider.gather(a.body, 2.5f)
            a.push(-nx * dt, -nz * dt)
            collider.gather(b.body, 2.5f)
            b.push(nx * dt, nz * dt)
        }
    }

    /**
     * The player slides around enemies, except while dodging, which passes through. In the air the
     * enemy gives way instead, so one standing at the rim cannot bounce a jump into the sea.
     */
    fun block(dt: Float, player: PlayerController) {
        if (player.dodging || player.onWall) return
        val p = player.body
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive || p.y >= a.body.y + a.traits.height || p.y + p.height <= a.body.y) continue
            val dx = p.x - a.body.x
            val dz = p.z - a.body.z
            val d = length2(dx, dz)
            val overlap = p.radius + a.traits.radius - d
            if (overlap <= 0f) continue
            val shove = minOf(overlap, PUSH_SPEED * dt)
            val nx = if (d > 0.01f) dx / d else 1f
            val nz = if (d > 0.01f) dz / d else 0f
            if (!p.grounded) {
                collider.gather(a.body, 2.5f)
                a.push(-nx * shove, -nz * shove)
                continue
            }
            collider.gather(p, 2f)
            collider.moveX(p, nx * shove)
            collider.moveZ(p, nz * shove)
        }
    }

    /** Resolves a landed swing against everybody in front of the player. */
    fun receiveSwing(player: PlayerController) {
        val p = player.body
        collider.gather(p, 3.5f)
        val facing = Vec3.fromYaw(p.yaw)
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive || abs(a.body.y - p.y) > SWING_RISE) continue
            val dx = a.body.x - p.x
            val dz = a.body.z - p.z
            val d = length2(dx, dz)
            if (d > PlayerTuning.ATTACK_REACH + a.traits.radius) continue
            if (d > 0.9f && (dx * facing.x + dz * facing.z) / d < SWING_COS) continue
            if (!collider.clear(p.x, p.y + 1f, p.z, a.body.x, a.body.y + 1f, a.body.z)) continue
            a.takeHit(p.x, p.z, events)
        }
    }

    /** Aim assist: the nearest enemy roughly where the player points. */
    override fun find(from: Body, dirX: Float, dirZ: Float): Body? {
        var best: Body? = null
        var bestScore = Float.MAX_VALUE
        for (i in actors.indices) {
            val a = actors[i]
            if (!a.alive || abs(a.body.y - from.y) > SWING_RISE) continue
            val dx = a.body.x - from.x
            val dz = a.body.z - from.z
            val d = length2(dx, dz)
            if (d > PlayerTuning.ASSIST_RANGE) continue
            val dot = if (d < 0.05f) 1f else (dx * dirX + dz * dirZ) / d
            if (dot < PlayerTuning.ASSIST_COS && d > 1.1f) continue
            val score = d + (1f - dot)
            if (score < bestScore) { bestScore = score; best = a.body }
        }
        return best
    }

    fun snapshot(blend: Float): List<ActorState> = actors.map { it.snapshot(blend) }

    private companion object {
        /** Least time between two landing strikes of different enemies. */
        const val STRIKE_SPACING = 0.45f
        const val PUSH_SPEED = 7f
        const val SWING_RISE = 1.5f
        const val SWING_COS = 0.3f
    }
}
