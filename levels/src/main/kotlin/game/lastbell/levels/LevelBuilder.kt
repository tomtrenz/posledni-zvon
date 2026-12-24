package game.lastbell.levels

import game.lastbell.core.Aabb
import game.lastbell.core.Checkpoint
import game.lastbell.core.EnemyKind
import game.lastbell.core.EnemySpawn
import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Mover
import game.lastbell.core.Solid
import game.lastbell.core.Surface
import game.lastbell.core.Tide
import game.lastbell.core.Vec3
import kotlin.math.PI

@DslMarker
annotation class LevelDsl

/** Describes a level from the bottom up; the route follows the order in which the path is laid. */
fun level(id: String, title: String, ring: Ring = Ring(), build: LevelBuilder.() -> Unit): LevelSpec =
    LevelBuilder(id, title, ring).apply(build).build()

@LevelDsl
class LevelBuilder internal constructor(
    private val id: String,
    private val title: String,
    private val ring: Ring,
) {
    var tide = Tide()

    private var lastId = 0
    private var spawn: Vec3? = null
    private var spawnYaw = 0f
    private var goal: Vec3? = null
    private val solids = mutableListOf<Solid>()
    private val movers = mutableListOf<Mover>()
    private val hazards = mutableListOf<Hazard>()
    private val enemies = mutableListOf<EnemySpawn>()
    private val checkpoints = mutableListOf<Checkpoint>()
    private val letters = mutableListOf<Vec3>()
    private val route = mutableListOf<Vec3>()

    /** Ids are unique across everything in the level and start at 1. */
    private fun nextId() = ++lastId

    // --- The path -------------------------------------------------------------------------------

    /**
     * A platform on the ring, and the next stretch of the route. Without [out] it is flush with the
     * tower wall. A platform to climb onto needs [thick] at least equal to the climb.
     * [lane] moves the route sideways, for example around a capstan.
     */
    fun platform(
        side: Int,
        u: Span,
        top: Float,
        depth: Float = ring.width,
        out: Float = ring.flush(depth),
        thick: Float = 0.6f,
        surface: Surface = Surface.STONE,
        collapseAfter: Float? = null,
        lane: Float = out,
        contents: PlatformScope.() -> Unit = {},
    ) {
        solids += Solid(nextId(), ring.box(side, u, top, thick, depth, out), surface, collapseAfter)
        walk(side, u, top, lane)
        PlatformScope(this, side, top).contents()
    }

    /** Old boards that fall [collapseAfter] seconds after the first step. */
    fun plank(
        side: Int, u: Span, top: Float,
        depth: Float = 2.4f, out: Float = 0f, collapseAfter: Float = 0.9f,
        contents: PlatformScope.() -> Unit = {},
    ) = platform(side, u, top, depth, out, 0.25f, Surface.WOOD, collapseAfter, contents = contents)

    /** Carries the player [distance] metres along the path and back. */
    fun ferry(side: Int, u: Span, top: Float, distance: Float, period: Float, depth: Float = 3f, out: Float = 0f) =
        mover(ring.box(side, u, top, 0.4f, depth, out), ring.along(side, distance), period)

    /** Carries the player [height] metres up and back. */
    fun lift(side: Int, u: Span, top: Float, height: Float, period: Float, depth: Float = 3f) =
        mover(ring.box(side, u, top, 0.3f, depth, ring.flush(depth)), Vec3(0f, height, 0f), period)

    /** Both extremes go on the route: board at the first point, leave at the second. */
    private fun mover(box: Aabb, travel: Vec3, period: Float) {
        movers += Mover(Solid(nextId(), box, Surface.COPPER), travel, period)
        val deck = Vec3(box.center.x, box.top, box.center.z)
        route += deck
        route += deck + travel
    }

    private fun walk(side: Int, u: Span, top: Float, lane: Float) {
        val stops = when {
            ring.radius in u -> listOf(u.start + EDGE, ring.radius)
            u.length <= 3f -> listOf(u.middle)
            else -> listOf(u.start + EDGE, u.endInclusive - EDGE)
        }
        val startsHere = route.size == 1 // on the first platform the spawn already is the entry
        stops.drop(if (startsHere) 1 else 0).forEach { route += ring.point(side, it, top, lane) }
    }

    /** A route point off the ring. */
    fun waypoint(x: Float, y: Float, z: Float) {
        route += Vec3(x, y, z)
    }

    // --- Off the path ---------------------------------------------------------------------------

    /** Any other solid, given by its corners. */
    fun block(from: Vec3, to: Vec3, surface: Surface = Surface.STONE) {
        solids += Solid(nextId(), Aabb((from + to) * 0.5f, (to - from) * 0.5f), surface)
    }

    /** A solid on the ring that the route does not visit. */
    fun extra(
        side: Int, u: Span, top: Float, depth: Float,
        out: Float = ring.flush(depth), thick: Float = 0.6f, surface: Surface = Surface.STONE,
        contents: PlatformScope.() -> Unit = {},
    ) {
        solids += Solid(nextId(), ring.box(side, u, top, thick, depth, out), surface)
        PlatformScope(this, side, top).contents()
    }

    /** A letter in the crow's nest of a sunken ship, on a mast that rises from the sea bed. */
    fun crowsNest(side: Int, u: Span, top: Float, out: Float) {
        extra(side, u, top, depth = 2f, out = out, thick = 0.4f, surface = Surface.WOOD) { letter(u.middle, out) }
        val mast = (u.middle - 0.2f)..(u.middle + 0.2f)
        extra(side, mast, top - 0.4f, 0.4f, out, thick = top - 0.4f - SEA_BED, surface = Surface.WOOD)
    }

    fun spawn(side: Int, u: Float, top: Float) {
        spawn = ring.point(side, u, top)
        spawnYaw = ring.forwardYaw(side)
        route += ring.point(side, u, top)
    }

    fun harbourmaster(x: Float, y: Float, z: Float, yaw: Float) {
        enemies += EnemySpawn(nextId(), EnemyKind.HARBOURMASTER, Vec3(x, y, z), yaw)
    }

    /** The bell; also the last point of the route. */
    fun goal(x: Float, y: Float, z: Float) {
        goal = Vec3(x, y, z)
        route += Vec3(x, y, z)
    }

    internal fun build() = LevelSpec(
        id, title,
        spawn = requireNotNull(spawn) { "level $id has no spawn" },
        spawnYaw = spawnYaw,
        solids = solids.toList(),
        movers = movers.toList(),
        hazards = hazards.toList(),
        enemies = enemies.toList(),
        checkpoints = checkpoints.toList(),
        letters = letters.toList(),
        goal = requireNotNull(goal) { "level $id has no goal" },
        tide = tide,
        route = route.toList(),
    )

    /** Things that stand on a platform. Positions are the same `u` and `out` as on its side. */
    @LevelDsl
    class PlatformScope internal constructor(
        private val level: LevelBuilder,
        private val side: Int,
        private val top: Float,
    ) {
        private val ring = level.ring


        fun checkpoint(u: Float, out: Float = 0f) {
            level.checkpoints += Checkpoint(level.nextId(), ring.point(side, u, top, out), ring.forwardYaw(side))
        }

        /** Faces the player coming up the path. */
        fun diver(u: Float, out: Float = 0f) {
            val yaw = ring.forwardYaw(side) + PI.toFloat()
            level.enemies += EnemySpawn(level.nextId(), EnemyKind.DIVER, ring.point(side, u, top, out), yaw)
        }

        fun letter(u: Float, out: Float = 0f) {
            level.letters += ring.point(side, u, top + 0.9f, out)
        }

        fun steam(u: Float, out: Float = 0f, on: Float = 1.2f, off: Float = 1.8f, phase: Float = 0f) {
            level.hazards += Hazard.SteamVent(level.nextId(), ring.point(side, u, top, out), 2.6f, on, off, phase)
        }

        /** [center][Hazard.Capstan.center] is on the deck; positive [speed] is counter-clockwise from above. */
        fun capstan(u: Float, out: Float, radius: Float, speed: Float) {
            level.hazards += Hazard.Capstan(level.nextId(), ring.point(side, u, top, out), radius, speed)
        }

        /** Swings across the path under a bracket that sticks out of the tower wall. */
        fun anchor(u: Float, out: Float = 0.5f, period: Float = 2.8f, phase: Float = 0f) {
            val pivotY = top + ANCHOR_CLEARANCE + ANCHOR_LENGTH
            val reach = ring.radius + out + 0.4f - ring.wall
            level.solids += Solid(
                level.nextId(),
                ring.box(side, (u - 0.25f)..(u + 0.25f), pivotY + 0.4f, 0.4f, reach, ring.flush(reach)),
                Surface.COPPER,
            )
            level.hazards += Hazard.SwingingAnchor(
                level.nextId(), ring.point(side, u, pivotY, out), ANCHOR_LENGTH,
                ring.acrossYaw(side), ANCHOR_SWING, period, phase,
            )
        }
    }

    private companion object {
        /** How far from a platform's edge the route touches down and takes off. */
        const val EDGE = 0.8f
        const val SEA_BED = -12f
        const val ANCHOR_LENGTH = 4f
        const val ANCHOR_CLEARANCE = 0.8f

        /** Radians. The anchor travels 2.4 m to each side: clear of a narrow bridge and of the wall. */
        const val ANCHOR_SWING = 0.65f
    }
}
