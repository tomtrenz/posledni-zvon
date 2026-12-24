package game.lastbell.sim.bot

import game.lastbell.core.GameEvent
import game.lastbell.core.GameSim
import game.lastbell.core.Phase
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import java.util.Locale

/**
 * Plays a level by following [game.lastbell.core.LevelSpec.route] through the public [GameSim]
 * interface, with the same buttons as a person. It proves that a level can be finished; it does
 * not play well or look for letters.
 */
class RouteBot(private val sim: GameSim, private val settings: Settings = Settings()) {

    data class Settings(
        val frame: Float = 1f / 60f,
        val maxSeconds: Float = 900f,
        val maxDeaths: Int = 10,
        /** Gives up after this long without reaching another route point. */
        val patience: Float = 60f,
    )

    data class Result(
        val success: Boolean,
        /** Simulated time, including retries. */
        val seconds: Float,
        val deaths: Int,
        val hitsTaken: Int,
        /** The route point the bot was heading for when it gave up; null on success. */
        val stuckIndex: Int?,
        val stuckPosition: Vec3?,
        val reason: String,
        /** One line per route point, hit, death and checkpoint. */
        val log: List<String>,
    ) {
        override fun toString(): String =
            "RouteBot ${if (success) "finished" else "failed: $reason"} after %.1f s, ".format(Locale.ROOT, seconds) +
                "$deaths deaths, $hitsTaken hits" +
                (if (success) "" else ", heading for point $stuckIndex from $stuckPosition")
    }

    private val terrain = Terrain(sim.level)
    private val forecast = Forecast(sim.level.hazards)
    private val navigator = Navigator(sim.level, terrain, forecast)
    private val fighter = Fighter(sim.level, terrain, forecast)

    private val log = ArrayList<String>()
    private var seconds = 0f
    private var deaths = 0
    private var hits = 0
    private var sinceProgress = 0f
    private var idle = 0f
    private var retreat = 0f

    /** Restarts the simulation and plays until the bell rings or the bot gives up. */
    fun run(): Result {
        sim.restart()
        log.clear()
        seconds = 0f; deaths = 0; hits = 0
        resume()
        while (true) {
            if (sim.state.phase == Phase.WON) return result(true, "")
            if (sim.state.phase == Phase.DROWNED) {
                deaths++
                note("died")
                if (deaths > settings.maxDeaths) return result(false, "too many deaths")
                sim.respawn()
                resume()
            }
            if (seconds > settings.maxSeconds) return result(false, "out of time")
            if (sinceProgress > settings.patience) return result(false, "stuck")
            val command = think()
            sim.step(settings.frame, command.toInput()).forEach(::observe)
            seconds += settings.frame
        }
    }

    private fun think(): Command {
        val state = sim.state
        val me = state.player
        terrain.refresh(state)
        sinceProgress += settings.frame
        if (navigator.advance(state)) {
            sinceProgress = 0f
            idle = 0f
            note("point ${navigator.target}")
        }

        val fight = if (navigator.grounded(me.pose) || me.pose == Pose.ATTACK) {
            fighter.decide(state, settings.frame)
        } else null
        if (fight != null) { idle = 0f; return fight }

        if (navigator.atEnd && !fighter.guardsAlive(state) && navigator.grounded(me.pose) &&
            flat(me.position, sim.level.goal) < 2f
        ) return Command(attack = true)

        val command = navigator.decide(state, settings.frame)
        return unstick(command, me.position)
    }

    /** If running does not get anywhere, back off a little and try again. */
    private fun unstick(command: Command, p: Vec3): Command {
        if (retreat > 0f) {
            retreat -= settings.frame
            val away = (p - navigator.goalPoint).horizontal.normalized()
            val next = p + away * 0.6f
            val floor = terrain.floorAt(next.x, next.z, p.y - 0.35f, p.y + 0.35f)
            return if (floor != null) Command(away.x, away.z) else Command.STAY
        }
        idle = if (navigator.waiting) 0f else idle + settings.frame
        if (idle > 6f) {
            idle = 0f
            retreat = 0.5f
            note("retry")
        }
        return command
    }

    private fun resume() {
        terrain.refresh(sim.state)
        navigator.resume(sim.state.player.position)
        fighter.forget()
        sinceProgress = 0f; idle = 0f; retreat = 0f
    }

    private fun observe(event: GameEvent) {
        when (event) {
            is GameEvent.Hit -> if (event.onPlayer) { hits++; note("hit, health ${sim.state.player.health}") }
            is GameEvent.EnemyDown -> note("enemy ${event.id} down")
            is GameEvent.CheckpointLit -> note("checkpoint ${event.id}")
            is GameEvent.BellRung -> note("bell")
            else -> Unit
        }
    }

    private fun note(what: String) {
        val s = sim.state
        val p = s.player.position
        log += "%6.1f s  (%.1f, %.1f, %.1f) water %.1f  -> %d  %s"
            .format(Locale.ROOT, s.time, p.x, p.y, p.z, s.waterY, navigator.target, what)
    }

    private fun result(success: Boolean, reason: String) = Result(
        success = success,
        seconds = seconds,
        deaths = deaths,
        hitsTaken = hits,
        stuckIndex = if (success) null else navigator.target,
        stuckPosition = if (success) null else sim.state.player.position,
        reason = reason,
        log = log.toList(),
    )
}
