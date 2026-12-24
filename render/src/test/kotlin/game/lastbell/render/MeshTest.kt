package game.lastbell.render

import game.lastbell.core.Hazard
import game.lastbell.core.Surface
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MeshTest {
    /** Front faces must agree with their normals, or parts of a model vanish or light up inside out. */
    private fun assertFacing(name: String, m: MeshBuilder) {
        var wrong = 0
        var total = 0
        for (t in 0 until m.indexCount step 3) {
            val a = m.index(t); val b = m.index(t + 1); val c = m.index(t + 2)
            fun p(v: Int, axis: Int) = m.position(v, axis)
            val ux = p(b, 0) - p(a, 0); val uy = p(b, 1) - p(a, 1); val uz = p(b, 2) - p(a, 2)
            val vx = p(c, 0) - p(a, 0); val vy = p(c, 1) - p(a, 1); val vz = p(c, 2) - p(a, 2)
            val x = uy * vz - uz * vy; val y = uz * vx - ux * vz; val z = ux * vy - uy * vx
            val l = sqrt(x * x + y * y + z * z)
            if (l < 1e-7f) continue
            total++
            val n = (0..2).map { m.normal(a, it) + m.normal(b, it) + m.normal(c, it) }
            if (x * n[0] + y * n[1] + z * n[2] < 0f) wrong++
        }
        assertEquals(0, wrong, "$name: $wrong of $total triangles face the wrong way")
    }

    private fun shape(block: MeshBuilder.() -> Unit) = MeshBuilder().apply(block)

    @Test
    fun `basic shapes face outwards`() {
        assertFacing("box", shape { box(0f, 0f, 0f, 1f, 2f, 3f, 0.2f) })
        assertFacing("ellipsoid", shape { ellipsoid(1f, 0f, 0f, 1f, 2f, 0.5f) })
        assertFacing("torus", shape { torus(0f, 0f, 0f, 1f, 0.2f) })
        assertFacing("cylinder", shape { cylinder(0f, 0f, 0f, 1f, 1f, 0.5f) })
        assertFacing("rod", shape { rod(0f, 0f, 0f, 1f, 2f, 3f, 0.1f) })
        assertFacing("gable", shape { gable(0f, 0f, 0f, 2f, 1f, 1f, Palette.coral, Palette.coral) })
        assertFacing("pane", shape { archPane(0.5f, 1f, 0f) })
        assertFacing("frame", shape { archFrame(0.5f, 1f, 0.1f, 0.05f) })
        assertFacing("sea", shape { lathe(floatArrayOf(5f, 0f, 2f, 0f, 0f, 0f), 12) })
    }

    @Test
    fun `mirroring keeps faces outwards`() {
        assertFacing("mirrored", shape { scale(-1f, 1f, 1f); box(1f, 0f, 0f, 1f, 1f, 1f); ellipsoid(0f, 3f, 0f, 1f, 1f, 1f) })
    }

    @Test
    fun `a box keeps to its size`() {
        val d = shape { box(1f, 2f, 3f, 0.5f, 0.25f, 1f, 0.1f) }.build()
        assertEquals(0.5f, d.min[0], 1e-6f); assertEquals(1.5f, d.max[0], 1e-6f)
        assertEquals(1.75f, d.min[1], 1e-6f); assertEquals(4f, d.max[2], 1e-6f)
    }

    /** Height of the lowest and the reach of every vertex for which [pick] holds. */
    private fun vertices(d: MeshData, visit: (x: Float, y: Float, z: Float) -> Unit) {
        val stride = d.vertices.limit() / d.vertexCount
        for (i in 0 until d.vertexCount) visit(
            d.vertices.getFloat(i * stride), d.vertices.getFloat(i * stride + 4), d.vertices.getFloat(i * stride + 8),
        )
    }

    @Test
    fun `hazards are never drawn larger than they hurt`() {
        val anchor = testLevel.hazards[0] as Hazard.SwingingAnchor
        vertices(Props.anchor(anchor)) { x, y, z ->
            val dy = y + anchor.length
            // Above the anchor there is only the chain.
            if (dy < Hazard.ANCHOR_RADIUS) assertTrue(sqrt(x * x + dy * dy + z * z) <= Hazard.ANCHOR_RADIUS, "anchor at $x $dy $z")
            else assertTrue(abs(x) < 0.08f && abs(z) < 0.08f)
        }
        val capstan = testLevel.hazards[2] as Hazard.Capstan
        vertices(Props.capstan(capstan)) { x, y, z ->
            assertTrue(sqrt(x * x + z * z) <= capstan.radius + 1e-3f)
            if (sqrt(x * x + z * z) > 0.28f) assertTrue(abs(y - Hazard.CAPSTAN_BAR_HEIGHT) <= 0.12f)
        }
    }

    @Test
    fun `a whole level builds`() {
        val g = LevelGeometry(testLevel, RenderQuality.LOW)
        assertEquals(setOf(3, 6), g.loose.map { it.id }.toSet())
        assertTrue(g.fixed.keys.containsAll(listOf(Surface.STONE, Surface.PLASTER, Surface.WOOD)))
        assertEquals(1, g.lanternPlaces.size)
        assertEquals(2, g.hazards.size)
    }

    @Test
    fun `characters have sensible sizes`() {
        for ((model, height) in listOf(Mira to 1.75f, Diver to 1.88f, Harbourmaster to 1.88f)) {
            val d = model.mesh()
            assertEquals(height, d.max[1], 0.09f)
            // The Harbourmaster's chain hangs below the floor until it is simulated.
            if (model !== Harbourmaster) assertTrue(d.min[1] > -0.02f, "feet at ${d.min[1]}")
            assertTrue(model.rig.size <= 255)
        }
    }
}
