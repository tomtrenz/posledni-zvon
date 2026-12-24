package game.lastbell.render

import game.lastbell.core.ActorState
import game.lastbell.core.CameraPose
import game.lastbell.core.Pose
import game.lastbell.core.SolidState
import game.lastbell.core.Vec3
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WorldTest {
    private val index = SolidIndex(testLevel)

    @Test
    fun `camera looks along the pose and sits behind the player`() {
        val rig = CameraRig(index)
        rig.update(Vec3(40f, 0f, 40f), CameraPose(0.8f, -0.3f, 5f), -7f, 0.016f)
        val forward = Vec3(-rig.matrix[8], -rig.matrix[9], -rig.matrix[10])
        assertTrue(forward.horizontal.normalized().dot(Vec3.fromYaw(0.8f)) > 0.999f)
        assertTrue(forward.y < -0.2f, "negative pitch looks down")
        assertTrue(rig.eyeY > 2f)
    }

    @Test
    fun `camera stays on the player's side of a wall`() {
        val rig = CameraRig(index)
        // Facing the sea with the tower behind: the wall is 0.6 m from her back.
        repeat(60) { rig.update(Vec3(0f, 0f, 8.1f), CameraPose(3.14159f, -0.1f, 5f), -7f, 0.016f) }
        assertTrue(rig.eyeZ > 7.5f, "eye at ${rig.eyeZ} is inside the tower")
    }

    @Test
    fun `camera stays above the water`() {
        val rig = CameraRig(index)
        rig.update(Vec3(40f, 0f, 40f), CameraPose(0f, 0.35f, 5f), 0.5f, 0.016f)
        assertTrue(rig.eyeY >= 0.94f)
    }

    @Test
    fun `solids follow their state`() {
        val i = index.indexOf(6)
        index.update(listOf(SolidState(6, Vec3(0f, 3f, 0f), shaking = true, present = false)))
        assertEquals(3f, index.offset(i, 1))
        assertTrue(index.isShaking(i))
        assertFalse(index.isPresent(i))
        index.update(emptyList())
        assertEquals(0f, index.offset(i, 1))
        assertTrue(index.isPresent(i))
    }

    @Test
    fun `foam surrounds what stands in the water`() {
        val out = FloatArray(16)
        index.standingInWater(-3f, 0f, 10f, out, 4)
        assertEquals(7.5f, out[2]) // the tower
        assertEquals(0.2f, out[6]) // the mast
        assertEquals(1e4f, out[8])
    }

    @Test
    fun `trim marks open edges only`() {
        val ledges = LedgeFinder.find(index)
        val quay = ledges.filter { it.solidId == 2 }
        assertTrue(quay.any { it.outZ > 0f }, "the sea side can be grabbed")
        assertTrue(quay.none { it.outZ < 0f }, "the tower side cannot")
        assertTrue(ledges.none { it.solidId == 1 }, "the tower top is out of reach")
    }

    @Test
    fun `bind pose leaves vertices alone`() {
        val s = Skeleton(Mira.rig)
        s.solve(Pose3(Mira.rig.size))
        val p = FloatArray(3)
        for (j in 0 until Mira.rig.size) {
            s.point(j, 0.1f, 0.2f, 0.3f, p)
            assertEquals(0.1f, p[0], 1e-5f); assertEquals(0.2f, p[1], 1e-5f); assertEquals(0.3f, p[2], 1e-5f)
        }
    }

    @Test
    fun `every pose of every character stays finite and near the body`() {
        for (model in listOf(Mira, Diver, Harbourmaster)) {
            val motion = CharacterMotion(model)
            var x = 0f
            for (pose in Pose.entries) for (i in 0 until 90) {
                if (pose == Pose.RUN) x += 0.1f
                val windup = if (pose == Pose.IDLE) i / 90f else 0f
                motion.update(ActorState(1, Vec3(x, 0f, 0f), i * 0.02f, pose, i / 60f, 3, windup), 1f / 60)
                for (v in motion.skeleton.palette) assertTrue(v.isFinite() && abs(v) < 6f, "$model $pose: $v")
            }
        }
    }

    @Test
    fun `particles come and go`() {
        val pool = ParticlePool(8)
        repeat(20) { pool.seed.reset(ParticleShape.PUFF, 0f, 1f, 0f); pool.seed.life = 0.5f; pool.spawn() }
        val out = java.nio.FloatBuffer.allocate(8 * 4 * ParticlePool.FLOATS)
        pool.step(0.1f, -10f)
        assertEquals(8, pool.write(out, 1f, 0f, 0f, 0f, 1f, 0f))
        pool.step(1f, -10f)
        out.clear()
        assertEquals(0, pool.write(out, 1f, 0f, 0f, 0f, 1f, 0f))
    }
}
