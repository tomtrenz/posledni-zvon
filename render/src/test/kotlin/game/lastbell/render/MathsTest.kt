package game.lastbell.render

import game.lastbell.core.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MathsTest {
    @Test
    fun `quaternion carries plus z onto the normal`() {
        val q = FloatArray(4)
        for (i in 0..20) for (j in 0..20) {
            val a = -HALF_PI + PI.toFloat() * i / 20
            val b = TAU * j / 20
            val n = Vec3(cos(a) * cos(b), sin(a), cos(a) * sin(b))
            normalToQuaternion(n.x, n.y, n.z, q)
            assertTrue(q[3] > 0f)
            // The same formula as toTangentFrame() in Filament's shaders.
            val x = 2f * (q[0] * q[2] + q[3] * q[1])
            val y = 2f * (q[1] * q[2] - q[3] * q[0])
            val z = 1f - 2f * (q[0] * q[0] + q[1] * q[1])
            assertEquals(0f, (Vec3(x, y, z) - n).length, 2e-3f)
        }
    }

    @Test
    fun `a hanging thing swings the way its yaw points`() {
        val m = Mat4.hanging(FloatArray(16), 1f, 2f, 3f, 0.7f, 0.4f)
        val expected = Vec3(1f, 2f, 3f) + Vec3.fromYaw(0.7f) * (sin(0.4f) * 5f) + Vec3(0f, -cos(0.4f) * 5f, 0f)
        val end = Vec3(m[4] * -5f + m[12], m[5] * -5f + m[13], m[6] * -5f + m[14])
        assertEquals(0f, (end - expected).length, 1e-4f)
    }

    @Test
    fun `placed turns forward into the yaw direction`() {
        val m = Mat4.placed(FloatArray(16), 0f, 0f, 0f, 1.1f)
        assertEquals(0f, (Vec3(-m[8], -m[9], -m[10]) - Vec3.fromYaw(1.1f)).length, 1e-5f)
    }

    @Test
    fun `angles wrap into half a turn`() {
        assertEquals(0f, wrapAngle(-TAU), 1e-5f)
        assertEquals(-0.5f, wrapAngle(TAU - 0.5f), 1e-5f)
        assertTrue(abs(wrapAngle(100f)) <= PI.toFloat() + 1e-4f)
    }

    @Test
    fun `noise tiles without a seam`() {
        for (i in 0..50) {
            val v = i / 50f
            assertEquals(TileNoise.fbm(0f, v, 4, 5, 3), TileNoise.fbm(1f, v, 4, 5, 3), 1e-4f)
        }
    }

    @Test
    fun `noise has a full chain of mip levels`() {
        val levels = NoiseTexture.levels()
        assertEquals(NoiseTexture.LEVELS, levels.size)
        assertEquals(4, levels.last().remaining())
    }
}
