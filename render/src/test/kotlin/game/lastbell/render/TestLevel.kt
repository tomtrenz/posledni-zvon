package game.lastbell.render

import game.lastbell.core.Aabb
import game.lastbell.core.Checkpoint
import game.lastbell.core.EnemyKind
import game.lastbell.core.EnemySpawn
import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Mover
import game.lastbell.core.Solid
import game.lastbell.core.Surface
import game.lastbell.core.Vec3

/** A tower with one of everything. Also shows the least a level has to provide. */
internal val testLevel = LevelSpec(
    id = "test", title = "Test", spawn = Vec3(0f, 0f, 10f), spawnYaw = 0f,
    solids = listOf(
        Solid(1, Aabb(Vec3(0f, 5f, 0f), Vec3(7.5f, 15f, 7.5f)), Surface.PLASTER),
        Solid(2, Aabb(Vec3(0f, -0.3f, 10f), Vec3(4f, 0.3f, 2.5f)), Surface.STONE),
        Solid(3, Aabb(Vec3(6f, 0.9f, 10f), Vec3(1.2f, 0.125f, 1.2f)), Surface.WOOD, collapseAfter = 0.9f),
        Solid(4, Aabb(Vec3(-4f, -6f, 15f), Vec3(0.2f, 6f, 0.2f)), Surface.WOOD),
        Solid(5, Aabb(Vec3(-4f, 0.2f, 15f), Vec3(1f, 0.2f, 1f)), Surface.WOOD),
    ),
    movers = listOf(Mover(Solid(6, Aabb(Vec3(10f, 2f, 0f), Vec3(1.5f, 0.2f, 1.5f)), Surface.COPPER), Vec3(0f, 5f, 0f), 7f)),
    hazards = listOf(
        Hazard.SwingingAnchor(10, Vec3(0f, 5f, 10f), 4f, 0f, 0.65f, 2.8f),
        Hazard.SteamVent(11, Vec3(-2f, 0f, 10f), 2.6f, 1.2f, 1.8f),
        Hazard.Capstan(12, Vec3(2f, 0f, 10f), 2.5f, 1.1f),
    ),
    enemies = listOf(
        EnemySpawn(20, EnemyKind.DIVER, Vec3(2f, 0f, 10f), 0f),
        EnemySpawn(21, EnemyKind.HARBOURMASTER, Vec3(0f, 20f, 0f), 0f),
    ),
    checkpoints = listOf(Checkpoint(30, Vec3(-1f, 0f, 10f), 0f)),
    letters = listOf(Vec3(-4f, 1.3f, 15f)),
    goal = Vec3(0f, 20f, 3f),
)
