package game.lastbell.levels

import game.lastbell.core.Aabb
import game.lastbell.core.LevelSpec
import game.lastbell.core.Solid
import game.lastbell.core.Vec3
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Limits from docs/DESIGN.md. Inside [maxGap] and [maxClimb] every combination is reachable:
 * after 3.3 m of flight the feet are still 1.4 m up, and a ledge catches from 2.2 m below.
 */
data class Limits(
    val maxGap: Float = 3.3f,
    val maxClimb: Float = 2.8f,
    val maxDrop: Float = 4f,
    val step: Float = 0.3f,
    val headroom: Float = 3f,
    val maxSolids: Int = 139,
    /** Rises above this may end on the ledge, so they need a wall under it. */
    val plainJump: Float = 1.2f,
    val bodyRadius: Float = 0.35f,
    val bodyHeight: Float = 1.7f,
    val letterReach: Float = 2f,
)

/** Checks a level without simulating it. An empty list means the level is sound. */
class LevelValidator(private val level: LevelSpec, private val limits: Limits = Limits()) {

    /** A solid with the places it can be boarded or left: one if fixed, both extremes if it moves. */
    private class Footing(val solid: Solid, val places: List<Aabb>, val moves: Boolean) {
        val low = places.minOf { it.top }
        val high = places.maxOf { it.top }
        val swept = between(
            Vec3(places.minOf { it.min.x }, places.minOf { it.min.y }, places.minOf { it.min.z }),
            Vec3(places.maxOf { it.max.x }, places.maxOf { it.max.y }, places.maxOf { it.max.z }),
        )
    }

    private val footings: List<Footing> =
        level.solids.map { Footing(it, listOf(it.box), moves = false) } +
            level.movers.map { mover ->
                val box = mover.solid.box
                Footing(mover.solid, listOf(box, Aabb(box.center + mover.travel, box.half)), moves = true)
            }

    private val reachable: Set<Footing> by lazy(::findReachable)
    private val problems = mutableListOf<String>()

    fun validate(): List<String> {
        problems.clear()
        checkIds()
        if (footings.size > limits.maxSolids) problems += "${footings.size} solids, limit is ${limits.maxSolids}"
        checkRoute()
        checkHeadroom()
        checkPlacements()
        return problems.toList()
    }

    private fun checkIds() {
        fun unique(what: String, ids: List<Int>) {
            val repeated = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (repeated.isNotEmpty()) problems += "repeated $what ids $repeated"
        }
        unique("solid", footings.map { it.solid.id })
        unique("hazard", level.hazards.map { it.id })
        unique("enemy", level.enemies.map { it.id })
        unique("checkpoint", level.checkpoints.map { it.id })
    }

    // --- Route ----------------------------------------------------------------------------------

    private fun checkRoute() {
        val route = level.route
        if (route.size < 2) {
            problems += "route has ${route.size} points"
            return
        }
        if ((route.first() - level.spawn).length > 0.5f) problems += "route does not start at the spawn"
        if ((route.last() - level.goal).length > 0.5f) problems += "route does not end at the goal"
        route.forEachIndexed { i, p -> if (under(p).isEmpty()) problems += "route point $i ${p.text} has no floor" }
        for (i in 1 until route.size) checkLeg(i, route[i - 1], route[i])
    }

    private fun checkLeg(index: Int, from: Vec3, to: Vec3) {
        val name = "leg $index ${from.text} -> ${to.text}"
        val starts = under(from)
        val ends = under(to)
        if (starts.isEmpty() || ends.isEmpty()) return // already reported as a missing floor
        if (starts.any { (a, _) -> ends.any { (b, _) -> a === b } }) {
            // One fixed floor, or a ride on a mover. Only a fixed floor can have something in the way.
            if (starts.none { it.first.moves }) checkClear(name, from, to, starts.map { it.first })
            return
        }

        val gap = starts.minOf { (_, a) -> ends.minOf { (_, b) -> gapAlong(from, to, a, b) } }
        val rise = to.y - from.y
        if (gap > limits.maxGap + EPS) problems += "$name: gap $gap m"
        if (rise > limits.maxClimb + EPS) problems += "$name: climb $rise m"
        if (rise < -limits.maxDrop - EPS) problems += "$name: drop ${-rise} m"
        if (ends.none { (_, b) -> hasWall(b, from.y) }) problems += "$name: no wall under the ledge"
        checkClear(name, from, to, (starts + ends).map { it.first })
    }

    /** A solid in the way at body height, other than the two that the leg connects. */
    private fun checkClear(name: String, from: Vec3, to: Vec3, own: List<Footing>) {
        val feet = max(from.y, to.y)
        val steps = max(1, ceil((to - from).horizontal.length / 0.2f).toInt())
        val blocking = footings.filter { other ->
            !other.moves && own.none { it === other } && (0..steps).any { i ->
                val p = from + (to - from) * (i.toFloat() / steps)
                bodyHits(Vec3(p.x, feet, p.z), other.solid.box)
            }
        }
        blocking.forEach { problems += "$name: blocked by solid ${it.solid.id}" }
    }

    /** Length of the straight line [from]..[to] that lies over neither box. */
    private fun gapAlong(from: Vec3, to: Vec3, a: Aabb, b: Aabb): Float {
        val leaves = overlap(from, to, a)?.endInclusive ?: 0f
        val lands = overlap(from, to, b)?.start ?: 1f
        return max(0f, lands - leaves) * (to - from).horizontal.length
    }

    /** The part of the line, as 0..1, that lies over [box] seen from above. */
    private fun overlap(from: Vec3, to: Vec3, box: Aabb): Span? {
        var start = 0f
        var end = 1f
        fun clip(origin: Float, delta: Float, low: Float, high: Float): Boolean {
            if (abs(delta) < 1e-6f) return origin in (low - EPS)..(high + EPS)
            val t1 = (low - origin) / delta
            val t2 = (high - origin) / delta
            start = max(start, min(t1, t2))
            end = min(end, max(t1, t2))
            return start <= end
        }
        val over = clip(from.x, to.x - from.x, box.min.x, box.max.x) && clip(from.z, to.z - from.z, box.min.z, box.max.z)
        return if (over) start..end else null
    }

    // --- Headroom -------------------------------------------------------------------------------

    private fun checkHeadroom() {
        for (floor in reachable) for (other in footings) {
            if (other === floor || !overlapsFromAbove(floor.swept, other.swept)) continue
            val bottom = other.swept.min.y
            val inTheWay = if (other.moves) {
                bottom < floor.high + limits.headroom - EPS && other.swept.top > floor.low + EPS
            } else {
                // A solid that starts at floor level is a wall or a block, not a ceiling.
                bottom > floor.low + limits.step + EPS && bottom < floor.high + limits.headroom - EPS
            }
            if (inTheWay) problems += "solid ${other.solid.id} leaves ${bottom - floor.low} m above solid ${floor.solid.id}"
        }
    }

    private fun overlapsFromAbove(a: Aabb, b: Aabb): Boolean =
        min(a.max.x, b.max.x) - max(a.min.x, b.min.x) > 0.05f && min(a.max.z, b.max.z) - max(a.min.z, b.min.z) > 0.05f

    // --- Things placed in the level -------------------------------------------------------------

    private fun checkPlacements() {
        checkStanding("spawn", level.spawn)
        checkStanding("goal", level.goal)
        level.checkpoints.forEach { checkStanding("checkpoint ${it.id}", it.position) }
        level.enemies.forEach { checkStanding("enemy ${it.id}", it.position) }
        level.letters.forEachIndexed { i, p ->
            val near = reachable.any { f -> f.places.any { covers(it, p, 0f) && p.y - it.top in -EPS..limits.letterReach } }
            if (!near) problems += "letter $i ${p.text} cannot be reached"
        }
        val highest = level.route.maxOfOrNull { it.y } ?: return
        if (level.goal.y < highest - EPS) problems += "goal is not at the top of the route"
    }

    /** On fixed ground that never falls, reachable, with the whole body over it and nothing inside the body. */
    private fun checkStanding(what: String, at: Vec3) {
        val floor = reachable.find { f ->
            !f.moves && f.solid.collapseAfter == null &&
                covers(f.solid.box, at, limits.bodyRadius) && abs(f.solid.box.top - at.y) < FLOOR
        }
        if (floor == null) problems += "$what ${at.text} is not on reachable firm ground"
        footings.filter { !it.moves && it !== floor && bodyHits(at, it.solid.box) }
            .forEach { problems += "$what ${at.text} is inside solid ${it.solid.id}" }
    }

    // --- Geometry -------------------------------------------------------------------------------

    private fun findReachable(): Set<Footing> {
        val found = LinkedHashSet<Footing>()
        val queue = ArrayDeque(under(level.spawn).map { it.first })
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (found.add(next)) queue += footings.filter { it !in found && canReach(next, it) }
        }
        return found
    }

    private fun canReach(from: Footing, to: Footing): Boolean = from.places.any { a ->
        to.places.any { b ->
            val rise = b.top - a.top
            rise <= limits.maxClimb + EPS && rise >= -limits.maxDrop - EPS &&
                distance(a, b) <= limits.maxGap + EPS && hasWall(b, a.top)
        }
    }

    private fun hasWall(target: Aabb, feet: Float): Boolean =
        target.top - feet <= limits.plainJump + EPS || target.min.y <= feet + limits.step + EPS

    private fun distance(a: Aabb, b: Aabb): Float = hypot(
        max(0f, max(a.min.x, b.min.x) - min(a.max.x, b.max.x)),
        max(0f, max(a.min.z, b.min.z) - min(a.max.z, b.max.z)),
    )

    /** Everything whose top is right under [p], with the place where it is. */
    private fun under(p: Vec3): List<Pair<Footing, Aabb>> = footings.flatMap { footing ->
        footing.places.filter { covers(it, p, 0f) && abs(it.top - p.y) < FLOOR }.map { footing to it }
    }

    private fun covers(box: Aabb, p: Vec3, margin: Float): Boolean =
        abs(p.x - box.center.x) <= box.half.x - margin + EPS && abs(p.z - box.center.z) <= box.half.z - margin + EPS

    /** Whether a body with its feet at [feet] touches [box]; low steps do not count. */
    private fun bodyHits(feet: Vec3, box: Aabb): Boolean =
        abs(feet.x - box.center.x) < box.half.x + limits.bodyRadius - EPS &&
            abs(feet.z - box.center.z) < box.half.z + limits.bodyRadius - EPS &&
            box.top > feet.y + limits.step + EPS && box.min.y < feet.y + limits.bodyHeight

    private val Vec3.text get() = "(%.1f, %.1f, %.1f)".format(java.util.Locale.ROOT, x, y, z)

    private companion object {
        const val EPS = 0.01f
        const val FLOOR = 0.05f

        fun between(min: Vec3, max: Vec3) = Aabb((min + max) * 0.5f, (max - min) * 0.5f)
    }
}
