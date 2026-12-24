package game.lastbell.sim.bot

import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import game.lastbell.sim.Motion

/** Follows the route: runs, jumps gaps and walls, waits for movers, planks and hazards. */
internal class Navigator(level: LevelSpec, private val terrain: Terrain, private val forecast: Forecast) {
    private val route = Route(level, terrain)
    private val capstans = level.hazards.filterIsInstance<Hazard.Capstan>()
    private val longestPeriod = level.movers.maxOfOrNull { it.period } ?: 0f

    var target = 1; private set
    /** True while standing still on purpose. */
    var waiting = false; private set
    private var boarding = false
    private var held = 0f

    val atEnd: Boolean get() = target >= route.last
    val goalPoint: Vec3 get() = route.point(target)

    fun resume(p: Vec3) {
        target = minOf(route.closestTo(p) + 1, route.last)
        boarding = false
        held = 0f
    }

    fun grounded(pose: Pose) = pose == Pose.IDLE || pose == Pose.RUN

    /** Moves on to later points once reached. Returns true when that happened. */
    fun advance(state: WorldState): Boolean {
        val p = state.player.position
        if (!grounded(state.player.pose)) return false
        val here = terrain.standingOn(p)
        var moved = false
        while (target < route.last && reached(target, p, here)) { target++; moved = true }
        if (!moved && target + 1 <= route.last && route.owner(target + 1)?.mover == null &&
            reached(target + 1, p, here)
        ) { target = minOf(target + 2, route.last); moved = true }
        // Fell to a lower turn of the path: continue from there.
        if (!moved && route.point(target).y - p.y > 3.2f && here?.mover == null && route.owner(target)?.mover == null) {
            val back = minOf(route.closestTo(p) + 1, route.last)
            if (back < target) { target = back; moved = true }
        }
        if (moved) { boarding = false; held = 0f }
        return moved
    }

    private fun reached(i: Int, p: Vec3, here: Footing?): Boolean {
        val owner = route.owner(i)
        // Both ends of a mover's travel are on the route; being aboard counts for each.
        if (owner?.mover != null) return here === owner
        val at = route.point(i)
        return flat(at, p) < REACHED && p.y - at.y in -0.4f..0.9f
    }

    fun decide(state: WorldState, dt: Float): Command {
        val p = state.player.position
        waiting = false
        val aim = aimPoint(p)
        when (state.player.pose) {
            Pose.HANG -> return Command.STAY.copy(jump = true)
            Pose.CLIMB, Pose.DODGE, Pose.HURT, Pose.ATTACK, Pose.DEAD -> return Command.STAY
            Pose.JUMP, Pose.FALL -> return Command.towards(p, aim, gain())
            Pose.IDLE, Pose.RUN -> Unit
        }
        val here = terrain.standingOn(p)
        transfer(p, here)?.let { return it }
        return pickSafe(p, here, aim, dt)
    }

    /** Brakes early only where the path turns or something has to be waited for. */
    private fun gain(): Float {
        if (target >= route.last || route.owner(target)?.mover != null || route.owner(target + 1)?.mover != null) return 0.9f
        val before = (route.point(target) - route.point(target - 1)).horizontal.normalized()
        val after = (route.point(target + 1) - route.point(target)).horizontal.normalized()
        return if (before.dot(after) > 0.7f) 3f else 0.9f
    }

    private fun aimPoint(p: Vec3): Vec3 {
        val owner = route.owner(target) ?: return route.point(target)
        return if (owner.mover == null) route.point(target) else owner.nearest(p, terrain.time + 0.3, 1.0f)
    }

    /** Waits for the best moment to step on or off something that moves. Null means go. */
    private fun transfer(p: Vec3, here: Footing?): Command? {
        val there = route.owner(target) ?: return null
        if (here == null || here === there || (here.mover == null && there.mover == null)) { boarding = false; return null }
        if (boarding) return null
        val now = terrain.time
        val samples = (longestPeriod * 2 / 0.1f).toInt().coerceAtLeast(1)
        val best = (0..samples).minByOrNull { hopCost(here, there, now + it * 0.1) } ?: 0
        val bestTime = now + best * 0.1
        if (there.present && hopCost(here, there, now + 0.3) <= hopCost(here, there, bestTime) + 0.25f) {
            boarding = true
            return null
        }
        waiting = true
        // Wait at the rim that will be closest, but not on the way of anything that swings.
        val shift = here.low(now) - here.low(bestTime)
        val spot = here.nearest(there.nearest(p + (here.low(bestTime) - here.low(now)), bestTime, 0.9f), bestTime, 0.6f) + shift
        return Command.towards(p, spot)
    }

    private fun hopCost(from: Footing, to: Footing, time: Double): Float {
        val rise = to.top(time) - from.top(time)
        val climb = if (rise > 0.3f) (rise - 0.3f) * 1.5f else if (rise < -1f) (-rise - 1f) * 0.8f else 0f
        return from.gapTo(to, time) + climb
    }

    /** Goes if the whole crossing is safe, waits outside the hazard if not, and gets out if caught inside. */
    private fun pickSafe(p: Vec3, here: Footing?, aim: Vec3, dt: Float): Command {
        val go = run(p, aim)
        val now = terrain.time
        val goHit = runHit(p, now, Forecast.SPEED) ?: runHit(p, now, Forecast.SPEED * 0.87f)
        if (goHit == null) { held = 0f; return go }

        val leaping = nearCapstan(p) && landsOnFloor(p)
        val leapHit = if (!leaping) 0f else forecast.firstHitUntilClear(now) { t ->
            route.ahead(p, target, t * Forecast.SPEED) + Vec3(0f, Forecast.arc(t), 0f)
        }
        if (leapHit == null) return go.copy(jump = true)

        // Loose planks are no place to wait.
        val firm = here != null && !here.shaking && here.solid.collapseAfter == null
        held += dt
        if (!firm || held > MAX_HOLD) return go
        waiting = true
        if (!forecast.exposed(p)) return Command.STAY

        val stayHit = forecast.firstHit(now, 0.6f) { p } ?: return Command.STAY
        val back = route.point(target - 1)
        val away = (back - p).horizontal.normalized()
        val backFloor = terrain.floorAt(p.x + away.x, p.z + away.z, p.y - 0.4f, p.y + 0.4f) != null
        val backHit = if (!backFloor) 0f else forecast.firstHit(now, 0.6f) { t -> p + away * (Forecast.SPEED * t) } ?: 9f
        val hopHit = if (!nearCapstan(p)) 0f
        else forecast.firstHit(now, 0.9f) { t -> p + Vec3(0f, Forecast.arc(t), 0f) } ?: 9f
        val best = maxOf(maxOf(goHit, leapHit), maxOf(stayHit, backHit, hopHit))
        return when (best) {
            hopHit -> if (stayHit < 0.3f) Command(jump = true) else Command.STAY
            goHit -> go
            leapHit -> go.copy(jump = true)
            backHit -> Command.towards(p, back)
            else -> Command.STAY
        }
    }

    private fun runHit(p: Vec3, now: Double, speed: Float): Float? =
        forecast.firstHitUntilClear(now) { t -> route.ahead(p, target, t * speed) }

    private fun nearCapstan(p: Vec3) =
        capstans.any { flat(it.center, p) < Motion.reach(it) + 1.2f && p.y - it.center.y in -0.5f..1f }

    private fun landsOnFloor(p: Vec3): Boolean = (6..10).all { i ->
        val at = route.ahead(p, target, i * 0.5f)
        terrain.floorAt(at.x, at.z, at.y - 0.5f, at.y + 0.5f, margin = 0.1f) != null
    }

    /** One frame of running straight at [aim], with a jump where the floor ends or a wall begins. */
    private fun run(p: Vec3, aim: Vec3): Command {
        val go = Command.towards(p, aim, gain())
        val distance = flat(p, aim)
        if (distance < 0.3f) return go
        val dir = (aim - p).horizontal.normalized()
        val wall = terrain.wallAhead(p, dir.x, dir.z, 0.3f)
        if (wall != null && aim.y > p.y + 0.31f) return go.copy(jump = true)

        val edge = p + dir * 0.2f
        if (terrain.floorAt(edge.x, edge.z, p.y - 0.35f, p.y + 0.35f) != null) return go
        for (i in 3..58) {
            val s = i * 0.1f
            val top = terrain.floorAt(p.x + dir.x * s, p.z + dir.z * s, p.y - 9f, p.y + 2.9f)?.top(terrain.time) ?: continue
            // A lower floor right under the edge: just run off.
            return if (s < 0.8f && top < p.y - 0.35f) go else go.copy(jump = true)
        }
        // Nothing to land on, for example a plank that has just fallen. Hold on to the rim.
        waiting = true
        return Command.STAY
    }

    private companion object {
        const val REACHED = 0.7f
        const val MAX_HOLD = 12f
    }
}
