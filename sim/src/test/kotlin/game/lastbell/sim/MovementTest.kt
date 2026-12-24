package game.lastbell.sim

import game.lastbell.core.GameEvent
import game.lastbell.core.GameInput
import game.lastbell.core.Mover
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs

class MovementTest {
    private val jump = NOTHING.copy(jump = true)

    @Test
    fun `runs at six metres per second towards where the camera looks`() {
        val p = Player(stage(floor()))
        p.hold(FORWARD, 0.5f)
        val from = p.at
        p.hold(FORWARD, 1f)
        assertEquals(-6f, p.at.z - from.z, 0.05f)
        assertEquals(0f, p.at.x, 0.01f)
        assertEquals(Pose.RUN, p.me.pose)
    }

    @Test
    fun `stick right goes right of the camera at any yaw`() {
        for (yaw in listOf(0f, 1f, PI.toFloat() / 2, -2.5f)) {
            val p = Player(stage(floor()))
            p.hold(GameInput(moveX = 1f, cameraYaw = yaw), 0.6f)
            val forward = Vec3.fromYaw(yaw)
            assertTrue(p.at.dot(Vec3(-forward.z, 0f, forward.x)) > 2.5f, "yaw $yaw went to ${p.at}")
            assertEquals(0f, p.at.dot(forward), 0.01f)
            assertTrue(Vec3.fromYaw(p.me.yaw).dot(p.at.normalized()) > 0.99f, "faces where it runs")
        }
    }

    @Test
    fun `half a stick walks at half speed`() {
        val p = Player(stage(floor()))
        p.hold(GameInput(moveY = 0.5f), 0.5f)
        val from = p.at.z
        p.hold(GameInput(moveY = 0.5f), 1f)
        assertEquals(-3f, p.at.z - from, 0.05f)
    }

    @Test
    fun `jump is 1_68 m high`() {
        val p = Player(stage(floor()), frame = 1f / 120f)
        var top = 0f
        p.frame(jump)
        repeat(120) { p.frame(NOTHING); top = maxOf(top, p.at.y) }
        assertEquals(1.68f, top, 0.02f)
        assertEquals(0f, p.at.y, 1e-4f)
        assertEquals(1, p.count<GameEvent.Jumped>())
        assertEquals(1, p.count<GameEvent.Landed>())
    }

    @Test
    fun `running jump flies about 4_7 m`() {
        val p = Player(stage(floor()), frame = 1f / 120f)
        p.hold(FORWARD, 1f)
        val from = p.at.z
        p.frame(FORWARD.copy(jump = true))
        p.until(FORWARD) { !it.airborne }
        assertEquals(4.7f, from - p.at.z, 0.15f)
    }

    @Test
    fun `clears the widest gap allowed in levels`() {
        val p = Player(stage(slab(1, -2f..2f, -2f..4f, 0f), slab(2, -2f..2f, -12f..-5.3f, 0f)))
        p.until(FORWARD) { it.at.z < -1.8f }
        p.frame(FORWARD.copy(jump = true))
        p.until(FORWARD) { !it.airborne }
        p.frame(FORWARD) // the picture trails the rules by up to one substep
        assertEquals(0f, p.at.y, 1e-3f)
        assertTrue(p.at.z < -5f)
    }

    @Test
    fun `coyote time allows a jump just after the edge but not later`() {
        fun jumpAfter(delay: Float): Int {
            val p = Player(stage(slab(1, -2f..2f, -2f..2f, 0f)), frame = 1f / 120f)
            p.until(FORWARD) { it.at.y < -0.0001f }
            p.hold(FORWARD, delay)
            p.frame(FORWARD.copy(jump = true))
            p.hold(FORWARD, 0.1f)
            return p.count<GameEvent.Jumped>()
        }
        assertEquals(1, jumpAfter(0.06f))
        assertEquals(0, jumpAfter(0.14f))
    }

    @Test
    fun `no second jump in the air`() {
        val p = Player(stage(floor()))
        p.frame(jump)
        p.frame(NOTHING)
        p.frame(jump)
        p.hold(NOTHING, 0.3f)
        assertEquals(1, p.count<GameEvent.Jumped>())
    }

    @Test
    fun `jump pressed shortly before landing is remembered`() {
        fun pressBefore(landing: Float): Int {
            val p = Player(stage(floor()), frame = 1f / 120f)
            p.frame(jump)
            p.hold(NOTHING, 2f * 8.6f / 22f - landing)
            p.frame(jump)
            p.hold(NOTHING, 0.3f)
            return p.count<GameEvent.Jumped>()
        }
        assertEquals(2, pressBefore(0.09f))
        assertEquals(1, pressBefore(0.2f))
    }

    @Test
    fun `walks up a low step but not a higher one`() {
        fun endsAt(rise: Float): Vec3 {
            val p = Player(stage(floor(), slab(2, -3f..3f, -8f..-2f, rise)))
            p.hold(FORWARD, 1f)
            return p.at
        }
        assertEquals(0.3f, endsAt(0.3f).y, 1e-3f)
        assertTrue(endsAt(0.3f).z < -3f)
        assertEquals(0f, endsAt(0.45f).y, 1e-3f)
        assertEquals(-2f + 0.35f, endsAt(0.45f).z, 0.01f)
    }

    @Test
    fun `steps down without leaving the ground`() {
        val p = Player(stage(slab(1, -2f..2f, -1f..2f, 0f), slab(2, -2f..2f, -6f..-1f, -0.3f)))
        repeat(40) { p.frame(FORWARD); assertFalse(p.airborne) }
        assertEquals(-0.3f, p.at.y, 1e-3f)
    }

    @Test
    fun `slides along a wall`() {
        val p = Player(stage(floor(), slab(2, -20f..20f, -4f..-2f, 4f, thick = 4f)))
        p.hold(GameInput(moveX = 0.7f, moveY = 0.7f), 1.5f)
        assertEquals(-1.65f, p.at.z, 0.01f)
        assertTrue(p.at.x > 4f)
    }

    @Test
    fun `never sinks through thin floor even after a long fall`() {
        val p = Player(stage(slab(1, -2f..2f, -2f..2f, 0f, thick = 0.1f), spawn = Vec3(0f, 8f, 0f)))
        p.hold(NOTHING, 2f)
        assertEquals(0f, p.at.y, 1e-3f)
    }

    @Test
    fun `movers carry the player in every direction`() {
        for (travel in listOf(Vec3(6f, 0f, 0f), Vec3(0f, 0f, -6f), Vec3(0f, 5f, 0f), Vec3(3f, 4f, 2f))) {
            val level = stage().copy(movers = listOf(Mover(slab(1, -1.5f..1.5f, -1.5f..1.5f, 0f, 0.4f), travel, 4f)))
            val p = Player(level)
            repeat(240) {
                p.frame(NOTHING)
                val offset = p.state.solids.firstOrNull()?.offset ?: Vec3.ZERO
                assertTrue((p.at - offset).length < 0.03f, "left behind on $travel at ${p.at}, mover $offset")
            }
        }
    }

    @Test
    fun `a mover pushes instead of passing through`() {
        val pusher = Mover(slab(2, -2f..2f, -4f..-1f, 2f, 1.9f), Vec3(0f, 0f, 3f), 4f)
        val p = Player(stage(floor()).copy(movers = listOf(pusher)))
        p.hold(NOTHING, 2f)
        assertEquals(2f + 0.35f, p.at.z, 0.05f)
    }

    @Test
    fun `dodge covers 3_2 m in 0_4 s`() {
        val p = Player(stage(floor()), frame = 1f / 120f)
        p.frame(FORWARD.copy(dodge = true))
        assertEquals(Pose.DODGE, p.me.pose)
        val took = p.until { it.me.pose != Pose.DODGE }
        assertEquals(0.4f, took, 0.02f)
        assertEquals(3.2f, abs(p.at.z), 0.1f)
    }

    @Test
    fun `steps sound every 2_1 m`() {
        val p = Player(stage(floor()))
        p.hold(FORWARD, 2f)
        assertEquals((abs(p.at.z) / 2.1f).toInt(), p.count<GameEvent.Step>())
    }
}
