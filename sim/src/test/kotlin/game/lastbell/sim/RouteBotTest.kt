package game.lastbell.sim

import game.lastbell.core.Checkpoint
import game.lastbell.core.EnemyKind
import game.lastbell.core.EnemySpawn
import game.lastbell.core.Hazard
import game.lastbell.core.Mover
import game.lastbell.core.Solid
import game.lastbell.core.Vec3
import game.lastbell.sim.bot.RouteBot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RouteBotTest {
    private fun course(solids: List<Solid>, route: List<Vec3>) =
        stage(*solids.toTypedArray(), goal = route.last()).copy(route = route)

    /** Every obstacle of the game in one straight line towards -Z. */
    private val course = course(
        listOf(
            slab(1, -2f..2f, -4f..2f, 0f),
            slab(2, -2f..2f, -12f..-7f, 0.4f),
            slab(3, -2f..2f, -18f..-12f, 3.2f, 3f),
            slab(4, -1f..1f, -21f..-18.6f, 3.2f, 0.25f, collapseAfter = 0.9f),
            slab(5, -2f..2f, -34f..-21.6f, 3.2f),
            slab(6, -4f..4f, -62f..-45f, 5.2f),
        ),
        listOf(
            Vec3.ZERO, Vec3(0f, 0f, -3.2f), Vec3(0f, 0.4f, -7.8f), Vec3(0f, 0.4f, -11.2f), Vec3(0f, 3.2f, -12.8f),
            Vec3(0f, 3.2f, -17.2f), Vec3(0f, 3.2f, -19.8f), Vec3(0f, 3.2f, -22.4f), Vec3(0f, 3.2f, -33.2f),
            Vec3(0f, 3.2f, -37f), Vec3(0f, 5.2f, -42f), Vec3(0f, 5.2f, -46f), Vec3(0f, 5.2f, -58f),
        ),
    ).copy(
        movers = listOf(Mover(slab(20, -1.5f..1.5f, -38.5f..-35.5f, 3.2f, 0.4f), Vec3(0f, 2f, -5f), 6f)),
        hazards = listOf(
            Hazard.SteamVent(30, Vec3(0f, 3.2f, -25f), 2.6f, 1.2f, 1.8f),
            Hazard.SwingingAnchor(31, Vec3(0f, 8f, -30f), 4f, 1.57f, 0.65f, 2.8f),
        ),
        enemies = listOf(
            EnemySpawn(40, EnemyKind.DIVER, Vec3(0f, 0.4f, -10f), 3.14f),
            EnemySpawn(41, EnemyKind.HARBOURMASTER, Vec3(0f, 5.2f, -55f), 3.14f),
        ),
        checkpoints = listOf(Checkpoint(50, Vec3(0f, 3.2f, -14f), 0f), Checkpoint(51, Vec3(0f, 5.2f, -46.5f), 0f)),
    )

    @Test
    fun `finishes a course with every obstacle at any frame rate`() {
        for (fps in listOf(30, 45, 60, 90, 120)) {
            val result = RouteBot(LastBellSim(course), RouteBot.Settings(frame = 1f / fps)).run()
            assertTrue(result.success, "$fps fps: $result\n${result.log.joinToString("\n")}")
            assertTrue(result.deaths <= 2, "$fps fps: $result\n${result.log.joinToString("\n")}")
        }
    }

    @Test
    fun `reports where it got stuck`() {
        val wall = course(
            listOf(slab(1, -2f..2f, -8f..2f, 0f), slab(2, -2f..2f, -5f..-4f, 6f, 6f)),
            listOf(Vec3.ZERO, Vec3(0f, 0f, -2f), Vec3(0f, 0f, -7f)),
        )
        val result = RouteBot(LastBellSim(wall), RouteBot.Settings(patience = 10f)).run()
        assertFalse(result.success)
        assertEquals("stuck", result.reason)
        assertEquals(2, result.stuckIndex)
        assertTrue(result.stuckPosition!!.z > -4f)
    }
}
