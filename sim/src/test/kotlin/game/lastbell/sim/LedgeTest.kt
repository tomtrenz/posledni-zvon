package game.lastbell.sim

import game.lastbell.core.Mover
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LedgeTest {
    private val jumpIn = FORWARD.copy(jump = true)

    /** A wall [rise] m high, half a metre in front of the player. */
    private fun atWall(rise: Float) =
        Player(stage(floor(), slab(2, -3f..3f, -20f..-0.9f, rise, thick = rise)))

    /** Hangs without climbing: the stick is released as soon as the ledge is caught. */
    private fun hanging(): Player {
        val p = atWall(2.6f)
        p.frame(jumpIn)
        p.until(FORWARD, 1f) { it.me.pose == Pose.HANG }
        p.hold(NOTHING, 0.4f)
        assertEquals(Pose.HANG, p.me.pose)
        return p
    }

    private fun reachesTop(rise: Float): Boolean {
        val p = atWall(rise)
        p.frame(jumpIn)
        p.hold(FORWARD, 2f)
        return p.at.y > rise - 0.01f
    }

    @Test
    fun `climbs everything levels may ask for`() {
        for (rise in listOf(0.5f, 1f, 1.5f, 1.65f, 1.75f, 2f, 2.4f, 2.8f)) assertTrue(reachesTop(rise), "rise $rise")
    }

    @Test
    fun `cannot climb what is out of reach`() {
        // The best jump lifts the feet 1.68 m and hands reach 2.2 m above them.
        assertFalse(reachesTop(4f))
    }

    @Test
    fun `an edge that the jump clears is not grabbed`() {
        val p = atWall(1.4f)
        p.frame(jumpIn)
        repeat(60) { p.frame(FORWARD); assertFalse(p.me.pose == Pose.HANG || p.me.pose == Pose.CLIMB) }
        assertEquals(1.4f, p.at.y, 1e-3f)
    }

    @Test
    fun `no grab with the back to the wall`() {
        val p = Player(stage(floor(), slab(2, -3f..3f, 0.9f..6f, 2.6f, thick = 2.6f)))
        p.frame(NOTHING.copy(jump = true))
        repeat(60) { p.frame(NOTHING); assertFalse(p.me.pose == Pose.HANG) }
    }

    @Test
    fun `no grab when something stands on the ledge`() {
        val p = Player(
            stage(floor(), slab(2, -3f..3f, -6f..-0.9f, 2.4f, 2.4f), slab(3, -3f..3f, -6f..-0.9f, 4.4f, 2f)),
        )
        p.frame(jumpIn)
        repeat(60) { p.frame(FORWARD); assertFalse(p.me.pose == Pose.HANG) }
    }

    @Test
    fun `hangs still until told otherwise, facing the wall`() {
        val p = hanging()
        val y = p.at.y
        p.hold(NOTHING, 1f)
        assertEquals(y, p.at.y, 1e-3f)
        assertEquals(2.6f - 1.85f, y, 0.02f)
        assertEquals(0f, p.me.yaw, 0.01f)
    }

    @Test
    fun `stick towards the wall and jump both climb in 0_45 s`() {
        for (input in listOf(FORWARD, NOTHING.copy(jump = true))) {
            val p = hanging()
            p.frame(input)
            assertEquals(Pose.CLIMB, p.me.pose)
            val took = p.until { it.me.pose != Pose.CLIMB }
            assertEquals(0.45f, took, 0.04f)
            assertEquals(2.6f, p.at.y, 1e-3f)
        }
    }

    @Test
    fun `stick away drops and does not catch again at once`() {
        val p = hanging()
        p.frame(BACK)
        assertEquals(Pose.FALL, p.me.pose)
        p.hold(NOTHING, 0.6f)
        assertEquals(0f, p.at.y, 1e-3f)
    }

    @Test
    fun `hangs on a moving platform`() {
        val mover = Mover(slab(2, -3f..3f, -4f..-0.9f, 2.6f, 0.6f), Vec3(4f, 1f, 0f), 6f)
        val p = Player(stage(floor()).copy(movers = listOf(mover)))
        p.frame(jumpIn)
        p.until(FORWARD, 1f) { it.me.pose == Pose.HANG }
        p.hold(NOTHING, 0.3f)
        val held = p.at - p.state.solids.single().offset
        p.hold(NOTHING, 1f)
        assertTrue((p.at - p.state.solids.single().offset - held).length < 0.03f)
    }
}
