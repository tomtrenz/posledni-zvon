package game.lastbell.levels

import game.lastbell.core.EnemyKind
import game.lastbell.core.Hazard
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

class LevelsTest {
    @TestFactory
    fun `every level is sound`(): List<DynamicTest> = Levels.all.map { level ->
        dynamicTest(level.id) {
            val problems = LevelValidator(level).validate()
            assertTrue(problems.isEmpty()) { problems.joinToString("\n", prefix = "\n") }
        }
    }

    @Test
    fun `level ids are unique`() {
        assertEquals(Levels.all.size, Levels.all.map { it.id }.toSet().size)
    }

    @Test
    fun `zvonice has what the brief asks for`() {
        assertEquals(5, zvonice.checkpoints.size)
        assertEquals(10, zvonice.letters.size)
        assertEquals(1, zvonice.enemies.count { it.kind == EnemyKind.HARBOURMASTER })
        assertTrue(zvonice.enemies.any { it.kind == EnemyKind.DIVER })
        assertTrue(zvonice.hazards.any { it is Hazard.SteamVent })
        assertTrue(zvonice.hazards.any { it is Hazard.SwingingAnchor })
        assertTrue(zvonice.hazards.any { it is Hazard.Capstan })
        assertTrue(zvonice.movers.any { it.travel.y == 0f })
        assertTrue(zvonice.movers.any { it.travel.y > 0f })
    }

    @Test
    fun `zvonice ends on the tower roof`() {
        assertTrue(zvonice.goal.y >= 27.6f)
        assertTrue(zvonice.goal.x in -7.5f..7.5f && zvonice.goal.z in -7.5f..7.5f)
    }

    @Test
    fun `checkpoints climb with the route`() {
        val heights = zvonice.checkpoints.map { it.position.y }
        assertEquals(heights.sorted(), heights)
    }
}
