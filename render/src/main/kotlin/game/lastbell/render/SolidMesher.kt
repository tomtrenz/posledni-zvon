package game.lastbell.render

import game.lastbell.core.Solid
import game.lastbell.core.Surface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** Draws one solid within its collision box. Vertices stay in level coordinates. */
internal object SolidMesher {
    private const val BOARD = 0.27f

    /** A thin wooden solid rising from the sea bed: the mast of a sunken ship. */
    fun isMast(s: Solid, seaLevel: Float): Boolean {
        val b = s.box
        return s.surface == Surface.WOOD && max(b.half.x, b.half.z) < 0.45f && b.half.y > 2f && b.min.y < seaLevel
    }

    fun add(into: MeshBuilder, s: Solid, ledges: List<Ledge>, seaLevel: Float) {
        val random = Random(s.id * 7919)
        val shade = 0.88f + 0.12f * random.nextFloat()
        val tint = Rgb(shade, shade * (0.96f + 0.04f * random.nextFloat()), shade * (0.93f + 0.07f * random.nextFloat()))
        val b = s.box
        when {
            isMast(s, seaLevel) -> mast(into, s, tint)
            s.surface == Surface.WOOD && b.half.y <= 0.35f -> boards(into, s, tint, random)
            s.surface == Surface.WOOD && b.half.y > 2.5f * max(b.half.x, b.half.z) -> post(into, s, tint)
            else -> block(into, s, tint)
        }
        for (ledge in ledges) if (ledge.solidId == s.id) trim(into, ledge)
    }

    private fun block(into: MeshBuilder, s: Solid, tint: Rgb) {
        val b = s.box
        val c = b.center
        val mark = if (s.surface == Surface.WOOD) SurfaceMark.GROOVES else SurfaceMark.PLAIN
        val direction = if (b.half.x > b.half.z) 0f else 1f
        into.surface(tint, mark, direction)
        val lip = s.surface == Surface.STONE && b.half.y > 0.2f && min(b.half.x, b.half.z) > 0.6f
        if (!lip) {
            into.box(c.x, c.y, c.z, b.half.x, b.half.y, b.half.z, if (min(b.half.x, b.half.z) > 3f) 0.09f else 0.05f, 0.75f)
            return
        }
        // A cap slab over a slightly narrower body: the shadow under the lip draws the edge.
        val cap = min(0.13f, b.half.y * 0.45f)
        into.box(c.x, b.top - cap, c.z, b.half.x, cap, b.half.z, 0.06f, 0.85f)
        val body = b.half.y - cap
        into.surface(tint * 0.9f, mark, direction)
        into.box(c.x, b.top - 2 * cap - body, c.z, b.half.x - 0.09f, body + 0.02f, b.half.z - 0.09f, 0.06f, 0.55f)
    }

    /** Separate boards laid across the shorter way, on two bearers. */
    private fun boards(into: MeshBuilder, s: Solid, tint: Rgb, random: Random) {
        val b = s.box
        val c = b.center
        val rotten = s.collapseAfter != null
        val acrossX = b.half.x >= b.half.z // boards lie side by side along x
        val span = if (acrossX) b.half.x else b.half.z
        val length = if (acrossX) b.half.z else b.half.x
        val count = max(2, (2 * span / BOARD).roundToInt())
        val width = 2 * span / count
        val thick = min(0.045f, b.half.y * 0.6f)
        val mark = if (rotten) SurfaceMark.CRACKED else SurfaceMark.PLAIN
        for (i in 0 until count) {
            val at = -span + (i + 0.5f) * width
            val shade = 0.80f + 0.20f * random.nextFloat()
            into.surface(tint * shade, mark, if (acrossX) 1f else 0f)
            val short = random.nextFloat() * if (rotten) 0.16f else 0.05f
            val slide = (random.nextFloat() - 0.5f) * short
            val sink = random.nextFloat() * if (rotten) 0.018f else 0.006f
            into.pushed {
                move(c.x + if (acrossX) at else slide, b.top - thick - sink, c.z + if (acrossX) slide else at)
                if (rotten) turnY((random.nextFloat() - 0.5f) * 0.05f)
                val w = width / 2 - 0.012f
                val l = length - short / 2
                box(0f, 0f, 0f, if (acrossX) w else l, thick, if (acrossX) l else w, 0.016f, 0.7f)
            }
        }
        val deep = b.half.y - thick
        into.surface(tint * 0.62f, SurfaceMark.PLAIN, if (acrossX) 0f else 1f)
        for (side in intArrayOf(-1, 1)) {
            val o = side * length * 0.62f
            into.box(
                c.x + if (acrossX) 0f else o, c.y - thick, c.z + if (acrossX) o else 0f,
                if (acrossX) span * 0.97f else 0.08f, max(0.03f, deep), if (acrossX) 0.08f else span * 0.97f, 0.02f, 0.6f,
            )
        }
    }

    private fun post(into: MeshBuilder, s: Solid, tint: Rgb) {
        val b = s.box
        val c = b.center
        into.surface(tint, SurfaceMark.PLAIN, 2f)
        into.box(c.x, c.y, c.z, b.half.x * 0.86f, b.half.y, b.half.z * 0.86f, 0.05f, 0.7f)
        for (y in floatArrayOf(b.min.y + 0.14f, b.top - 0.14f)) {
            into.box(c.x, y, c.z, b.half.x, 0.14f, b.half.z, 0.04f)
        }
    }

    private fun mast(into: MeshBuilder, s: Solid, tint: Rgb) {
        val b = s.box
        val r = min(b.half.x, b.half.z)
        into.surface(tint, SurfaceMark.PLAIN, 2f)
        into.cylinder(b.center.x, b.min.y, b.center.z, b.top, r, r * 0.82f, 12)
    }

    private fun trim(into: MeshBuilder, l: Ledge) {
        into.surface(Rgb(1f, 1f, 1f), SurfaceMark.TRIM, 0f)
        val hx = max(abs(l.x1 - l.x0) / 2, 0.03f)
        val hz = max(abs(l.z1 - l.z0) / 2, 0.03f)
        into.box((l.x0 + l.x1) / 2 + l.outX * 0.005f, l.y - 0.032f, (l.z0 + l.z1) / 2 + l.outZ * 0.005f, hx, 0.045f, hz, 0.018f)
    }
}
