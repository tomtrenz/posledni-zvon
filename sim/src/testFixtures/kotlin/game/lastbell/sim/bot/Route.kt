package game.lastbell.sim.bot

import game.lastbell.core.LevelSpec
import game.lastbell.core.Vec3

internal fun flat(a: Vec3, b: Vec3): Float = (b - a).horizontal.length

/** The level's route with the solid under each point worked out once. */
internal class Route(level: LevelSpec, terrain: Terrain) {
    private val points = level.route.ifEmpty { listOf(level.spawn, level.goal) }
    private val owners = points.map(terrain::ownerOf)

    val last: Int get() = points.lastIndex
    fun point(i: Int): Vec3 = points[i.coerceIn(0, last)]
    fun owner(i: Int): Footing? = owners[i.coerceIn(0, last)]

    fun closestTo(p: Vec3): Int = points.indices.minByOrNull { (points[it] - p).length } ?: 0

    /** Where somebody running along the route from [from] would be after [distance] metres. */
    fun ahead(from: Vec3, target: Int, distance: Float): Vec3 {
        var at = from
        var left = distance
        var i = target
        while (true) {
            // Boarding and leaving a mover cannot be predicted, so the forecast ends there.
            if (owner(i)?.mover != null) return at
            val next = point(i)
            val leg = flat(at, next)
            if (leg >= left) return if (leg < 0.01f) at else at + (next - at) * (left / leg)
            at = next
            left -= leg
            if (i >= last) return at
            i++
        }
    }
}
