package game.lastbell.sim.bot

import game.lastbell.core.ActorState
import game.lastbell.core.EnemyKind
import game.lastbell.core.LevelSpec
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import kotlin.math.PI
import kotlin.math.abs

/** Fights whatever comes close: strikes into openings, dodges at the last moment. */
internal class Fighter(level: LevelSpec, private val terrain: Terrain, private val forecast: Forecast) {
    private val kinds = level.enemies.associate { it.id to it.kind }
    private var boredom = 0f
    private var truce = 0f

    fun guardsAlive(state: WorldState) =
        state.enemies.any { it.health > 0 && kinds[it.id] == EnemyKind.HARBOURMASTER }

    fun forget() { boredom = 0f; truce = 0f }

    /** What to do about the nearest enemy, or null when it can be ignored. Call on the ground only. */
    fun decide(state: WorldState, dt: Float): Command? {
        truce = maxOf(0f, truce - dt)
        val me = state.player
        val foe = state.enemies
            .filter { it.health > 0 && abs(it.position.y - me.position.y) < 1.2f && flat(it.position, me.position) < NOTICE }
            .minByOrNull { flat(it.position, me.position) } ?: run { boredom = 0f; return null }
        val distance = flat(me.position, foe.position)
        val heavy = kinds[foe.id] == EnemyKind.HARBOURMASTER
        val busy = me.pose == Pose.ATTACK || me.pose == Pose.DODGE || me.pose == Pose.HURT

        if (foe.windup > 0f && distance < (if (heavy) 3.4f else 2.5f)) {
            val left = (1f - foe.windup) * WINDUP
            if (left <= 0.16f) return escape(me, foe)
            // A quick swing staggers a light enemy; a heavy one would finish its strike anyway.
            if (!heavy && !busy && left > 0.22f && distance < 2.3f) return swing(me, foe)
            if (heavy) return Command.STAY
        }
        if (truce > 0f) return null
        if (distance < (if (heavy) 2.5f else 2.3f)) {
            boredom = 0f
            return if (busy) Command.STAY else swing(me, foe)
        }

        if (!connected(me.position, foe.position)) { boredom = 0f; return null }
        boredom += dt
        if (boredom > PATIENCE) { boredom = 0f; truce = 5f; return null }
        val step = Command.towards(me.position, foe.position)
        return if (safeStep(me.position, foe.position)) step else Command.STAY
    }

    private fun swing(me: ActorState, foe: ActorState): Command =
        Command.towards(me.position, foe.position).copy(attack = true)

    /** Whether the straight line between the two stays on level floor. */
    private fun connected(from: Vec3, to: Vec3): Boolean = (1..9).all { i ->
        val p = from + (to - from) * (i / 10f)
        terrain.floorAt(p.x, p.z, from.y - 0.35f, from.y + 0.35f) != null
    }

    private fun safeStep(from: Vec3, to: Vec3): Boolean {
        val dir = (to - from).horizontal.normalized()
        val next = from + dir * 0.6f
        if (terrain.floorAt(next.x, next.z, from.y - 0.35f, from.y + 0.35f) == null) return false
        return forecast.firstHit(terrain.time, 0.6f) { t -> from + dir * (Forecast.SPEED * t) } == null
    }

    /** Dodges sideways if there is floor, otherwise any way that has some. */
    private fun escape(me: ActorState, foe: ActorState): Command {
        val away = (me.position - foe.position).horizontal.normalized().let { if (it == Vec3.ZERO) Vec3(1f, 0f, 0f) else it }
        for (degrees in TURNS) {
            val angle = (degrees * PI / 180).toFloat()
            val c = kotlin.math.cos(angle)
            val s = kotlin.math.sin(angle)
            val dir = Vec3(away.x * c - away.z * s, 0f, away.x * s + away.z * c)
            val open = (1..5).all { i ->
                val p = me.position + dir * (i * 0.75f)
                terrain.floorAt(p.x, p.z, me.position.y - 0.35f, me.position.y + 0.35f) != null &&
                    terrain.wallAhead(p, 0f, 0f, 0f) == null
            }
            if (open) return Command(dir.x, dir.z, dodge = true)
        }
        return swing(me, foe)
    }

    private companion object {
        const val NOTICE = 5f
        const val WINDUP = 0.58f
        const val PATIENCE = 6f
        val TURNS = listOf(80, -80, 110, -110, 50, -50, 20, -20, 140, -140, 180)
    }
}
