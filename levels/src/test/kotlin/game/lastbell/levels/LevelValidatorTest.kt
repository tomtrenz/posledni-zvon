package game.lastbell.levels

import game.lastbell.core.LevelSpec
import game.lastbell.core.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Makes sure that the validator notices what it is there to notice. */
class LevelValidatorTest {
    /** Two platforms on side 0, the second one from [from] and [top] high, with the goal on it. */
    private fun twoPlatforms(
        from: Float,
        top: Float = 0f,
        thick: Float = 3f,
        more: LevelBuilder.() -> Unit = {},
    ): LevelSpec = level("test", "Test") {
        spawn(side = 0, u = -5f, top = 0f)
        platform(side = 0, u = -6f..0f, top = 0f)
        platform(side = 0, u = from..(from + 4f), top = top, thick = thick)
        more()
        goal(from + 3f, top, 10f)
    }

    private fun problems(level: LevelSpec) = LevelValidator(level).validate()

    private fun assertReports(text: String, level: LevelSpec) {
        val found = problems(level)
        assertTrue(found.any { text in it }) { "expected \"$text\" in $found" }
    }

    @Test
    fun `accepts the limits themselves`() {
        assertEquals(emptyList<String>(), problems(twoPlatforms(from = 3.3f)))
        assertEquals(emptyList<String>(), problems(twoPlatforms(from = 0f, top = 2.8f)))
    }

    @Test
    fun `rejects a wide gap`() = assertReports("gap", twoPlatforms(from = 3.6f))

    @Test
    fun `rejects a high climb`() = assertReports("climb", twoPlatforms(from = 0f, top = 3f, thick = 4f))

    @Test
    fun `rejects a ledge without a wall`() =
        assertReports("no wall", twoPlatforms(from = 1f, top = 2f, thick = 0.5f))

    @Test
    fun `rejects a low ceiling`() = assertReports(
        "above solid",
        twoPlatforms(from = 1f) { block(Vec3(-4f, 2.5f, 8f), Vec3(-2f, 3f, 12f)) },
    )

    @Test
    fun `rejects a blocked route`() = assertReports(
        "blocked",
        twoPlatforms(from = 1f) { block(Vec3(-3f, 0f, 8f), Vec3(-2f, 2f, 12f)) },
    )

    @Test
    fun `rejects things out of reach`() {
        assertReports("letter", twoPlatforms(from = 1f) {
            extra(side = 0, u = -6f..-4f, top = 0f, depth = 2f, out = 9f) { letter(u = -5f, out = 9f) }
        })
        assertReports("checkpoint", twoPlatforms(from = 1f) {
            extra(side = 0, u = -6f..-4f, top = 0f, depth = 2f, out = 9f) { checkpoint(u = -5f, out = 9f) }
        })
    }

    @Test
    fun `rejects repeated ids`() {
        val level = twoPlatforms(from = 1f)
        assertReports("repeated solid", level.copy(solids = level.solids + level.solids.first()))
    }

    @Test
    fun `judges a mover at both ends`() {
        fun ferryOver(distance: Float) = level("test", "Test") {
            spawn(side = 0, u = -9f, top = 0f)
            platform(side = 0, u = -10f..-6f, top = 0f)
            ferry(side = 0, u = -4f..-2f, top = 0f, distance = distance, period = 5f)
            platform(side = 0, u = 5f..9f, top = 0f)
            goal(8f, 0f, 10f)
        }
        assertEquals(emptyList<String>(), problems(ferryOver(5f)))
        assertReports("gap", ferryOver(2f))
    }
}
