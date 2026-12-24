package game.lastbell.render

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Slaník under water: roofs, spires and a lighthouse that the fog and the tide take one by one. */
internal class Town(private val x: Float, private val z: Float, private val seaLevel: Float) {
    private val random = Random(41)
    private val mesh = MeshBuilder()

    private val walls = arrayOf(srgb(0xC9A97E), srgb(0xB98C74), srgb(0x9FA79C), srgb(0xD6BD94), srgb(0xA9786A))
    private val roofs = arrayOf(srgb(0x8E4432), srgb(0x6F3B38), srgb(0x4B4A5A), srgb(0xA0573A), srgb(0x5B3E40))

    fun build(): MeshData {
        houses(26, 27f, 48f, 2.2f, 6.5f)
        houses(34, 48f, 90f, 3f, 9f)
        houses(30, 90f, 150f, 5f, 14f)
        for (i in 0 until 5) at(0.7f + i * 1.31f, 46f + 17f * i) { spire(10f + 4f * ((i * 3) % 5)) }
        at(2.55f, 120f) { lighthouse() }
        return mesh.build()
    }

    private inline fun at(angle: Float, distance: Float, block: MeshBuilder.() -> Unit) = mesh.pushed {
        move(this@Town.x + cos(angle) * distance, seaLevel, this@Town.z + sin(angle) * distance)
        turnY(-angle + PI.toFloat() / 2f + (random.nextFloat() - 0.5f) * 0.9f)
        block()
    }

    private fun houses(count: Int, near: Float, far: Float, low: Float, high: Float) {
        for (i in 0 until count) {
            val angle = TAU * (i + 0.7f * random.nextFloat()) / count
            at(angle, near + (far - near) * random.nextFloat()) { house(low + (high - low) * random.nextFloat() * random.nextFloat()) }
        }
    }

    /** [eaves] is how far the wall top stands above the starting sea level. */
    private fun MeshBuilder.house(eaves: Float) {
        val hx = 2.4f + random.nextFloat() * 2.6f
        val hz = 2.0f + random.nextFloat() * 1.3f
        val wall = walls[random.nextInt(walls.size)]
        val roof = roofs[random.nextInt(roofs.size)] * (0.8f + 0.4f * random.nextFloat())
        turnZ((random.nextFloat() - 0.5f) * 0.09f)
        paint(wall, 0.95f)
        box(0f, eaves - 6f, 0f, hx, 6f, hz, 0.06f, 0.6f)
        val height = hz * (0.75f + 0.45f * random.nextFloat())
        gable(0f, eaves, 0f, hx, hz, height, wall, roof)
        paint(wall * 0.7f, 0.95f)
        box(hx * 0.5f, eaves + height * 0.75f, hz * 0.3f, 0.32f, height * 0.55f, 0.32f, 0.04f)
        if (random.nextFloat() < 0.6f) dormer(eaves, hz, height, roof)
        for (side in 0..1) pushed {
            if (side == 1) turnY(PI.toFloat())
            var y = eaves - 1.5f
            while (y > -1.2f) {
                val columns = (hx / 1.1f).toInt()
                for (k in 0 until columns) window(-hx + (k + 0.5f) * 2 * hx / columns, y, hz + 0.02f)
                y -= 2.3f
            }
        }
    }

    private fun MeshBuilder.dormer(eaves: Float, hz: Float, height: Float, roof: Rgb) = pushed {
        move(-0.8f, eaves + height * 0.28f, hz * 0.62f)
        paint(roof * 0.8f, 0.9f)
        box(0f, 0.35f, 0f, 0.55f, 0.55f, 0.6f, 0.05f)
        window(0f, 0.38f, 0.62f)
    }

    private fun MeshBuilder.window(wx: Float, wy: Float, wz: Float) {
        val lit = random.nextFloat() < 0.42f
        paint(Palette.woodDark, 0.8f)
        polygon(wx - 0.38f, wy - 0.53f, wz, wx + 0.38f, wy - 0.53f, wz, wx + 0.38f, wy + 0.53f, wz, wx - 0.38f, wy + 0.53f, wz)
        paint(
            if (lit) Palette.lamp.mix(Palette.coral, random.nextFloat() * 0.4f) else Rgb(0.03f, 0.05f, 0.07f), 0.3f,
            glow = if (lit) 2.2f + 2f * random.nextFloat() else 0f,
        )
        for (s in -1..1 step 2) polygon(
            wx + s * 0.17f - 0.14f, wy - 0.45f, wz + 0.02f, wx + s * 0.17f + 0.14f, wy - 0.45f, wz + 0.02f,
            wx + s * 0.17f + 0.14f, wy + 0.45f, wz + 0.02f, wx + s * 0.17f - 0.14f, wy + 0.45f, wz + 0.02f,
        )
    }

    private fun MeshBuilder.spire(height: Float) {
        paint(walls[3] * 0.85f, 0.95f)
        box(0f, height / 2 - 4f, 0f, 1.9f, height / 2 + 4f, 1.9f, 0.08f, 0.6f)
        box(0f, height, 0f, 2.15f, 0.18f, 2.15f, 0.05f)
        for (s in 0..3) pushed {
            turnY(s * HALF_PI)
            move(0f, height - 2.4f, 1.92f)
            paint(if (s % 2 == 0) Palette.lamp else Palette.ink, 0.4f, glow = if (s % 2 == 0) 2.4f else 0f)
            archPane(0.55f, 1.0f, 0.01f, 6)
        }
        paint(Palette.patina * 0.8f, 0.8f)
        pushed {
            turnY(PI.toFloat() / 4f)
            lathe(floatArrayOf(2.9f, height + 0.15f, 1.5f, height + 1.6f, 0.75f, height + 3.8f, 0.06f, height + 8.5f), 8)
        }
        paint(Palette.brass, 0.3f, metal = true)
        ellipsoid(0f, height + 8.6f, 0f, 0.22f, 0.22f, 0.22f, 8, 6)
    }

    private fun MeshBuilder.lighthouse() {
        val top = 27f
        for (i in 0 until 6) {
            paint(if (i % 2 == 0) Palette.paper * 0.8f else Palette.coral * 0.7f, 0.9f)
            cylinder(0f, -6f + i * 5.5f, 0f, -6f + (i + 1) * 5.5f, 3.6f - i * 0.28f, 3.6f - (i + 1) * 0.28f, 20, 0.02f)
        }
        paint(Palette.iron, 0.6f)
        cylinder(0f, top, 0f, top + 0.4f, 2.6f, 2.6f, 20)
        paint(Palette.lamp, 0.2f, glow = 9f)
        cylinder(0f, top + 0.4f, 0f, top + 2.6f, 1.2f, 1.2f, 14)
        paint(Palette.patina, 0.7f)
        lathe(floatArrayOf(1.9f, top + 2.6f, 1.2f, top + 3.6f, 0.05f, top + 4.6f), 16)
    }

    companion object {
        /** Three boats waiting beyond the reef for the bell. The origin floats on the water. */
        fun fleet(x: Float, z: Float): MeshData {
            val m = MeshBuilder()
            for (i in 0..2) m.pushed {
                val angle = 5.4f + i * 0.16f
                move(x + cos(angle) * (105f + 14f * i), 0f, z + sin(angle) * (105f + 14f * i))
                turnY(0.6f + i * 0.5f)
                paint(Palette.petrolDark, 0.7f)
                ellipsoid(0f, 0.5f, 0f, 4.8f, 1.5f, 1.5f, 14, 8)
                paint(Palette.woodLight, 0.9f)
                box(0f, 1.6f, 0f, 3.6f, 0.2f, 1.2f, 0.08f)
                rod(0f, 1f, 0f, 0f, 9f, 0f, 0.12f)
                paint(Palette.paper * 0.55f, 0.95f)
                polygon(0.2f, 2.4f, 0f, 3.6f, 2.6f, 0f, 0.2f, 8.2f, 0f)
                polygon(3.6f, 2.6f, 0f, 0.2f, 2.4f, 0f, 0.2f, 8.2f, 0f)
                paint(Palette.lamp, 0.3f, glow = 9f)
                ellipsoid(0f, 9.2f, 0f, 0.35f, 0.35f, 0.35f, 8, 6)
                ellipsoid(-3.6f, 2.6f, 0f, 0.26f, 0.26f, 0.26f, 8, 6)
            }
            return m.build()
        }
    }
}
