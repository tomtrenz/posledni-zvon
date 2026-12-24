package game.lastbell.render

import game.lastbell.core.Hazard
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Small models. Each one documents where its origin is. */
internal object Props {
    /** Origin at the foot. The glass follows the material's lamp parameter. */
    fun lantern(): MeshData = MeshBuilder().run {
        paint(Palette.iron, 0.5f, metal = true)
        lathe(floatArrayOf(0f, 0f, 0.19f, 0f, 0.19f, 0f, 0.19f, 0.05f, 0.10f, 0.10f, 0.045f, 0.20f, 0.035f, 1.25f, 0.07f, 1.30f, 0.13f, 1.34f, 0.13f, 1.34f, 0f, 1.34f), 12)
        paint(Palette.lamp, 0.2f, glow = -1f)
        lathe(floatArrayOf(0f, 1.35f, 0.085f, 1.36f, 0.115f, 1.48f, 0.095f, 1.62f, 0f, 1.64f), 12)
        paint(Palette.copper, 0.35f, metal = true)
        for (i in 0..3) pushed {
            turnY(TAU * i / 4 + 0.4f)
            rod(0.125f, 1.33f, 0f, 0.125f, 1.66f, 0f, 0.012f, 5)
        }
        lathe(floatArrayOf(0.17f, 1.64f, 0.15f, 1.69f, 0.06f, 1.78f, 0.03f, 1.84f, 0f, 1.85f), 12)
        torusUpright(1.90f, 0.045f, 0.010f)
        build()
    }

    /** Origin at the centre; faces ±Z. */
    fun letter(): MeshData = MeshBuilder().run {
        paint(Palette.paper, 0.7f, glow = 0.35f)
        box(0f, 0f, 0f, 0.21f, 0.14f, 0.012f, 0.008f)
        for (s in 0..1) pushed {
            if (s == 1) turnY(PI.toFloat())
            paint(Palette.paper * 0.72f, 0.7f, glow = 0.25f)
            polygon(-0.20f, 0.13f, 0.0135f, 0f, -0.015f, 0.022f, 0.20f, 0.13f, 0.0135f)
            paint(Palette.coral, 0.35f, glow = 0.9f)
            pushed {
                move(0f, -0.01f, 0.02f)
                turnX(HALF_PI)
                cylinder(0f, 0f, 0f, 0.014f, 0.042f, segments = 12)
            }
        }
        build()
    }

    /** Origin at the pivot, hanging down. Stays within the hazard's radius around its end. */
    fun anchor(h: Hazard.SwingingAnchor): MeshData = MeshBuilder().run {
        val r = Hazard.ANCHOR_RADIUS
        val end = -h.length
        paint(Palette.iron * 0.9f, 0.5f, metal = true)
        val top = end + r * 0.95f
        val links = ((-0.02f - top) / 0.135f).toInt()
        val pitch = (-0.02f - top) / links
        for (i in 0 until links) pushed {
            move(0f, -0.02f - (i + 0.5f) * pitch, 0f)
            if (i % 2 == 0) turnY(HALF_PI)
            turnX(HALF_PI)
            scale(0.62f, 1f, 1f)
            torus(0f, 0f, 0f, pitch * 0.62f, 0.020f, 10, 5)
        }
        pushed { move(0f, end + r * 0.84f, 0f); turnX(HALF_PI); torus(0f, 0f, 0f, r * 0.13f, 0.022f, 12, 6) }
        paint(Palette.iron, 0.42f, metal = true)
        box(0f, end - r * 0.04f, 0f, 0.052f, r * 0.78f, 0.052f, 0.02f)
        paint(Palette.woodDark * 1.5f, 0.8f)
        rod(0f, end + r * 0.55f, -r * 0.70f, 0f, end + r * 0.55f, r * 0.70f, 0.045f)
        paint(Palette.iron, 0.42f, metal = true)
        val steps = 10
        val arc = FloatArray((steps + 1) * 3)
        val radii = FloatArray(steps + 1)
        for (i in 0..steps) {
            val a = lerp(-1.15f, 1.15f, i / steps.toFloat())
            arc[i * 3] = sin(a) * r * 0.86f
            arc[i * 3 + 1] = end - cos(a) * r * 0.86f
            radii[i] = lerp(0.030f, 0.066f, cos(a * 1.2f))
        }
        tube(arc, radii, 8, side = floatArrayOf(0f, 0f, 1f))
        paint(Palette.coral, 0.45f, glow = 0.18f)
        for (s in intArrayOf(-1, 1)) pushed {
            move(s * r * 0.76f, end - r * 0.32f, 0f)
            turnZ(s * 0.45f)
            box(0f, 0f, 0f, 0.028f, 0.095f, 0.085f, 0.02f)
        }
        build()
    }

    /** Origin on the floor under the axle; the bar lies along Z. */
    fun capstan(h: Hazard.Capstan): MeshData = MeshBuilder().run {
        val y = Hazard.CAPSTAN_BAR_HEIGHT
        paint(Palette.woodDark * 1.3f, 0.75f)
        lathe(floatArrayOf(0f, 0f, 0.27f, 0f, 0.27f, 0f, 0.27f, 0.10f, 0.19f, 0.18f, 0.18f, 0.36f, 0.25f, y - 0.11f, 0.25f, y + 0.08f, 0.21f, y + 0.12f, 0.21f, y + 0.12f, 0f, y + 0.12f), 16)
        paint(Palette.copper, 0.35f, metal = true)
        torus(0f, 0.13f, 0f, 0.245f, 0.022f, 16, 6)
        torus(0f, y - 0.10f, 0f, 0.245f, 0.022f, 16, 6)
        ellipsoid(0f, y + 0.12f, 0f, 0.09f, 0.05f, 0.09f, 10, 6)
        for (s in 0..1) pushed {
            if (s == 1) turnY(PI.toFloat())
            paint(Palette.woodLight, 0.7f)
            rod(0f, y, 0f, 0f, y, h.radius * 0.80f, 0.075f, 9)
            // The dangerous end is painted, like everything that needs to be seen in time.
            paint(Palette.coral, 0.45f, glow = 0.16f)
            rod(0f, y, h.radius * 0.76f, 0f, y, h.radius, 0.10f, 10)
        }
        build()
    }

    /** Added to the static props, on the floor. */
    fun vent(into: MeshBuilder, h: Hazard.SteamVent) = into.pushed {
        move(h.base.x, h.base.y, h.base.z)
        paint(Palette.copper * 0.9f, 0.4f, metal = true)
        torus(0f, 0.015f, 0f, Hazard.STEAM_RADIUS * 0.86f, 0.045f, 24, 6)
        paint(Palette.ink, 0.9f)
        cylinder(0f, -0.02f, 0f, 0.012f, Hazard.STEAM_RADIUS * 0.84f, segments = 24, bevel = 0.004f)
        paint(Palette.iron, 0.5f, metal = true)
        for (k in -3..3) {
            val x = k * 0.16f
            val half = kotlin.math.sqrt(0.33f - x * x)
            box(x, 0.022f, 0f, 0.028f, 0.016f, half, 0.008f)
        }
    }

    /** Origin at the pivot. [drop] is the distance from the pivot down to the rim. */
    fun bell(drop: Float): MeshData = MeshBuilder().run {
        val s = drop / 1.9f
        scale(s)
        val rim = -1.9f
        paint(Palette.brass.mix(Palette.copper, 0.35f), 0.28f, metal = true)
        lathe(
            floatArrayOf(
                1.02f, rim, 1.08f, rim + 0.03f, 1.05f, rim + 0.12f, 0.92f, rim + 0.30f, 0.80f, rim + 0.55f, 0.70f, rim + 0.90f,
                0.64f, rim + 1.18f, 0.56f, rim + 1.36f, 0.38f, rim + 1.47f, 0.16f, rim + 1.51f, 0f, rim + 1.52f,
            ), 40,
        )
        paint(Palette.brassDark, 0.5f, metal = true)
        lathe(
            floatArrayOf(
                0f, rim + 1.40f, 0.34f, rim + 1.36f, 0.54f, rim + 1.18f, 0.60f, rim + 0.90f, 0.70f, rim + 0.55f, 0.84f, rim + 0.25f,
                0.95f, rim + 0.05f, 1.02f, rim,
            ), 32,
        )
        paint(Palette.brass, 0.25f, metal = true)
        for (y in floatArrayOf(0.16f, 0.24f)) torus(0f, rim + y, 0f, 1.02f - (y - 0.12f) * 0.72f, 0.018f, 40, 5)
        for (y in floatArrayOf(1.02f, 1.10f)) torus(0f, rim + y, 0f, 0.675f - (y - 1.02f) * 0.3f, 0.014f, 36, 5)
        // A band of small waves: the town's sign.
        for (i in 0 until 16) pushed {
            turnY(TAU * i / 16)
            move(0f, rim + 0.70f + 0.035f * (i % 2), 0.755f)
            ellipsoid(0f, 0f, 0f, 0.09f, 0.035f, 0.03f, 8, 5)
        }
        // Crown and headstock.
        for (i in 0..2) pushed {
            turnY(TAU * i / 3)
            move(0.10f, rim + 1.58f, 0f)
            turnX(HALF_PI)
            torus(0f, 0f, 0f, 0.11f, 0.035f, 12, 6)
        }
        paint(Palette.woodDark * 1.4f, 0.75f)
        box(0f, -0.13f, 0f, 0.55f, 0.13f, 0.13f, 0.03f)
        paint(Palette.iron, 0.45f, metal = true)
        for (k in intArrayOf(-1, 1)) box(k * 0.28f, -0.14f, 0f, 0.035f, 0.15f, 0.145f, 0.01f)
        rod(0f, rim + 1.40f, 0f, 0f, rim + 0.10f, 0f, 0.035f)
        ellipsoid(0f, rim + 0.10f, 0f, 0.14f, 0.17f, 0.14f, 12, 8)
        build()
    }

    /** The beam the bell hangs from, and a free-standing frame when the level has no roof over it. */
    fun bellFrame(into: MeshBuilder, x: Float, floor: Float, z: Float, pivotY: Float, roofed: Boolean) = into.pushed {
        move(x, 0f, z)
        paint(Palette.woodDark * 1.3f, 0.8f)
        box(0f, pivotY + 0.02f, 0f, 2.3f, 0.09f, 0.10f, 0.03f)
        if (roofed) return@pushed
        for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
            rod(sx * 2.1f, floor, sz * 1.7f, sx * 2.1f, pivotY + 0.3f, sz * 0.25f, 0.10f)
        }
        paint(Palette.patina, 0.7f)
        pushed {
            turnY(PI.toFloat() / 4)
            lathe(floatArrayOf(3.3f, pivotY + 0.3f, 1.7f, pivotY + 1.0f, 0.05f, pivotY + 2.4f), 4)
        }
    }

    private fun MeshBuilder.torusUpright(y: Float, radius: Float, thickness: Float) = pushed {
        move(0f, y, 0f)
        turnX(HALF_PI)
        torus(0f, 0f, 0f, radius, thickness, 12, 5)
    }

    /** A disc of sea around the origin, dense in the middle. Waves come from the shader. */
    fun sea(rings: Int, segments: Int): MeshData = MeshBuilder().run {
        val profile = FloatArray((rings + 1) * 2)
        for (i in 0..rings) {
            val t = 1f - i / rings.toFloat()
            profile[i * 2] = 420f * (0.06f * t + 0.94f * t * t * t * t)
        }
        lathe(profile, segments)
        build()
    }

    /** Seen from inside. */
    fun skyDome(): MeshData = MeshBuilder().run {
        ellipsoid(0f, 0f, 0f, 1f, 1f, 1f, 24, 14)
        build()
    }
}
