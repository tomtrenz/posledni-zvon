package game.lastbell.core

/** Pure data. A new level is a new [LevelSpec]; no other module has to change. */
data class LevelSpec(
    val id: String,
    val title: String,
    val spawn: Vec3,
    val spawnYaw: Float,
    val solids: List<Solid>,
    val movers: List<Mover> = emptyList(),
    val hazards: List<Hazard> = emptyList(),
    val enemies: List<EnemySpawn> = emptyList(),
    val checkpoints: List<Checkpoint> = emptyList(),
    val letters: List<Vec3> = emptyList(),
    val goal: Vec3,
    val tide: Tide = Tide(),
    /** Ordered walkable points from spawn to goal, followed by the test bot. */
    val route: List<Vec3> = emptyList(),
)

enum class Surface { STONE, WOOD, COPPER, PLASTER }

data class Solid(
    val id: Int,
    val box: Aabb,
    val surface: Surface = Surface.STONE,
    /** Seconds from first step until it falls; null means it never does. */
    val collapseAfter: Float? = null,
)

/** Travels between [Solid.box] and box + [travel] and back once per [period] seconds. */
data class Mover(val solid: Solid, val travel: Vec3, val period: Float, val phase: Float = 0f)

/** Every `phase` in a level is a fraction (0..1) of one full cycle. */
sealed interface Hazard {
    val id: Int

    /** Swings from [pivot] along Vec3.fromYaw([swingYaw]); [amplitude] in radians. */
    data class SwingingAnchor(
        override val id: Int, val pivot: Vec3, val length: Float,
        val swingYaw: Float, val amplitude: Float, val period: Float, val phase: Float = 0f,
    ) : Hazard

    /** [base] lies on the floor. */
    data class SteamVent(
        override val id: Int, val base: Vec3, val height: Float,
        val onSeconds: Float, val offSeconds: Float, val phase: Float = 0f,
    ) : Hazard

    /** [center] lies on the floor; one bar runs through the axle, so two arms sweep round. */
    data class Capstan(
        override val id: Int, val center: Vec3, val radius: Float, val radiansPerSecond: Float,
    ) : Hazard

    /** Sizes that hurt. Draw hazards at these sizes, never larger. */
    companion object {
        const val ANCHOR_RADIUS = 0.55f
        const val STEAM_RADIUS = 0.7f
        const val CAPSTAN_BAR_HEIGHT = 0.55f
    }
}

enum class EnemyKind(val health: Int) { DIVER(3), HARBOURMASTER(8) }
data class EnemySpawn(val id: Int, val kind: EnemyKind, val position: Vec3, val yaw: Float)
data class Checkpoint(val id: Int, val position: Vec3, val yaw: Float)
data class Tide(val startY: Float = -7f, val slowest: Float = 0.07f, val fastest: Float = 0.6f)
