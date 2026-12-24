package game.lastbell.render

import game.lastbell.core.LevelSpec
import game.lastbell.core.Mover
import game.lastbell.core.Solid
import game.lastbell.core.Surface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Detail that has no collision: windows, courses, corner stones, clocks, struts, rigging.
 * Nothing here sticks out far enough from a wall to look like something to stand on.
 */
internal class Architecture(
    private val level: LevelSpec,
    private val index: SolidIndex,
    private val stone: MeshBuilder,
    private val wood: MeshBuilder,
    private val painted: MeshBuilder,
) {
    private val walls = index.solids.filter { min(it.box.half.x, it.box.half.z) > 3f && it.box.half.y > 5f }
    private val random = Random(1889)

    fun build() {
        walls.forEach(::facade)
        index.solids.forEach { s ->
            when {
                SolidMesher.isMast(s, level.tide.startY) -> rigging(s)
                s.box.half.y <= 0.55f && s.id !in index.moving -> support(s)
            }
        }
        level.movers.forEach(::rail)
    }

    // --- The tower ------------------------------------------------------------------------------

    private fun facade(wall: Solid) {
        val b = wall.box
        val c = b.center
        stone.surface(Rgb(0.96f, 0.94f, 0.92f), SurfaceMark.PLAIN, 0f)
        val storey = 4.6f
        var y = b.top - storey
        while (y > b.min.y + 1f) {
            stone.box(c.x, y, c.z, b.half.x + 0.09f, 0.15f, b.half.z + 0.09f, 0.05f, 0.7f)
            y -= storey
        }
        stone.box(c.x, b.top - 0.62f, c.z, b.half.x + 0.10f, 0.13f, b.half.z + 0.10f, 0.05f, 0.7f)
        corners(wall)

        for (side in 0..3) {
            val half = if (side % 2 == 0) b.half.x else b.half.z
            val out = if (side % 2 == 0) b.half.z else b.half.x
            val turn = side * HALF_PI
            dentils(c.x, b.top - 0.88f, c.z, half, out, turn)
            val clock = clock(wall, half, out, turn)
            var foot = b.top - storey + 1.15f
            while (foot > level.tide.startY - 1f) {
                for (column in -1..1) {
                    val at = column * half * 0.60f
                    val inClock = clock && column == 0 && foot > b.top - 6.5f
                    if (!inClock && open(c.x, c.z, at, out, turn, 0.95f, foot - 0.35f, foot + 2.25f)) window(c.x, foot, c.z, at, out, turn)
                }
                foot -= storey
            }
        }
    }

    /** Whether a patch of wall is free of anything that would cover it. */
    private fun open(cx: Float, cz: Float, at: Float, out: Float, turn: Float, half: Float, y0: Float, y1: Float): Boolean {
        val s = sin(turn); val k = cos(turn)
        val x0 = cx + (at - half) * k + (out + 0.05f) * s
        val x1 = cx + (at + half) * k + (out + 0.8f) * s
        val z0 = cz - (at - half) * s + (out + 0.05f) * k
        val z1 = cz - (at + half) * s + (out + 0.8f) * k
        return !index.occupied(min(x0, x1), y0, min(z0, z1), max(x0, x1), y1, max(z0, z1))
    }

    private fun corners(wall: Solid) {
        val b = wall.box
        var y = b.min.y + 0.35f
        var long = true
        while (y < b.top - 1.1f) {
            for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
                val shade = 0.84f + 0.14f * random.nextFloat()
                stone.surface(Rgb(shade, shade * 0.98f, shade * 0.95f), SurfaceMark.PLAIN, 0f)
                val lx = if (long) 0.62f else 0.36f
                val lz = if (long) 0.36f else 0.62f
                stone.box(
                    b.center.x + sx * (b.half.x - lx + 0.055f), y, b.center.z + sz * (b.half.z - lz + 0.055f),
                    lx, 0.33f, lz, 0.035f,
                )
            }
            long = !long
            y += 0.68f
        }
    }

    private fun dentils(cx: Float, y: Float, cz: Float, half: Float, out: Float, turn: Float) = stone.pushed {
        surface(Rgb(0.88f, 0.86f, 0.84f), SurfaceMark.PLAIN, 0f)
        move(cx, y, cz)
        turnY(turn)
        val count = (half * 2 / 0.75f).toInt()
        for (i in 0 until count) box(-half + (i + 0.5f) * 2 * half / count, 0f, out + 0.03f, 0.15f, 0.14f, 0.07f, 0.03f, 0.7f)
    }

    private fun window(cx: Float, y: Float, cz: Float, at: Float, out: Float, turn: Float) = painted.pushed {
        move(cx, y, cz)
        turnY(turn)
        move(at, 0f, out)
        val lit = random.nextFloat() < 0.5f
        val glass = if (lit) Palette.lamp.mix(Palette.coral, random.nextFloat() * 0.35f) else Rgb(0.035f, 0.055f, 0.075f)
        // Deeper towards the edge of the reveal, brightest low down where the lamp stands.
        paint(glass, 0.25f, glow = if (lit) 0.8f + random.nextFloat() * 0.8f else 0f)
        archPane(0.52f, 1.15f, 0.012f)
        paint(Palette.stoneLight * 0.9f, 0.9f)
        archFrame(0.58f, 1.15f, 0.10f, 0.09f)
        box(0f, -0.09f, 0.02f, 0.80f, 0.09f, 0.10f, 0.03f)
        paint(Palette.woodDark, 0.8f)
        box(0f, 0.82f, 0.02f, 0.03f, 0.82f, 0.025f, 0.01f)
        for (bar in floatArrayOf(0.55f, 1.12f)) box(0f, bar, 0.02f, 0.52f, 0.024f, 0.022f, 0.01f)
        if (random.nextFloat() < 0.45f) {
            // Shutters folded back against the wall.
            paint(Palette.petrol.mix(Palette.verdigris, random.nextFloat()) * 0.8f, 0.8f)
            for (s in intArrayOf(-1, 1)) pushed {
                move(s * 0.96f, 0.62f, 0.05f)
                turnZ((random.nextFloat() - 0.5f) * 0.05f)
                box(0f, 0f, 0f, 0.24f, 0.62f, 0.022f, 0.012f)
                for (k in -2..2) box(0f, k * 0.23f, 0.025f, 0.19f, 0.03f, 0.012f, 0.01f)
            }
        }
    }

    /** A big dial near the top of every side that has room for one. It stopped when the storm came. */
    private fun clock(wall: Solid, half: Float, out: Float, turn: Float): Boolean {
        val b = wall.box
        val r = min(1.55f, half * 0.3f)
        val y = b.top - 3.5f
        if (!open(b.center.x, b.center.z, 0f, out, turn, r + 0.3f, y - r - 0.2f, y + r + 0.2f)) return false
        painted.pushed {
            move(b.center.x, y, b.center.z)
            turnY(turn)
            move(0f, 0f, out)
            turnX(HALF_PI) // the dial's axis now points out of the wall
            paint(Palette.paper, 0.6f, glow = 0.35f)
            cylinder(0f, 0f, 0f, 0.05f, r * 0.97f, segments = 40)
            paint(Palette.copper, 0.35f, metal = true)
            torus(0f, 0.05f, 0f, r, 0.11f, 40, 8)
            torus(0f, 0.05f, 0f, r * 0.62f, 0.022f, 36, 5)
            paint(Palette.ink, 0.5f)
            for (i in 0..11) pushed {
                turnY(TAU * i / 12)
                box(0f, 0.06f, r * 0.80f, if (i % 3 == 0) 0.05f else 0.025f, 0.015f, r * 0.10f, 0.008f)
            }
            hand(1.25f, r * 0.74f, 0.035f)
            hand(-2.2f, r * 0.50f, 0.05f)
            paint(Palette.brass, 0.3f, metal = true)
            ellipsoid(0f, 0.1f, 0f, 0.09f, 0.05f, 0.09f, 10, 6)
        }
        return true
    }

    private fun MeshBuilder.hand(angle: Float, length: Float, width: Float) = pushed {
        turnY(angle)
        box(0f, 0.09f, length * 0.42f, width, 0.012f, length * 0.58f, 0.008f)
        box(0f, 0.09f, length * 0.80f, width * 2f, 0.013f, length * 0.06f, 0.008f)
    }

    // --- What holds the path up -----------------------------------------------------------------

    /** Struts under a thin platform that meets a wall, or beams reaching out to one that does not. */
    private fun support(s: Solid) {
        val b = s.box
        for (wall in walls) {
            val w = wall.box
            for (side in 0..3) {
                val alongX = side % 2 == 0 // side 0 = +z, 1 = +x, 2 = -z, 3 = -x of the wall
                val sign = if (side < 2) 1f else -1f
                val face = if (alongX) w.center.z + sign * w.half.z else w.center.x + sign * w.half.x
                val near = if (alongX) b.center.z - sign * b.half.z else b.center.x - sign * b.half.x
                val depth = 2 * if (alongX) b.half.z else b.half.x
                val gap = (near - face) * sign
                val span = if (alongX) b.half.x else b.half.z
                val middle = if (alongX) b.center.x else b.center.z
                val reach = (if (alongX) w.half.x else w.half.z) - 0.3f
                val wallMiddle = if (alongX) w.center.x else w.center.z
                if (gap < -0.2f || gap > 4f || span > 7f || s.surface == Surface.COPPER && depth < 1.2f) continue
                for (k in intArrayOf(-1, 1)) {
                    if (span < 0.4f && k > 0) continue
                    val at = middle + k * max(0f, span - 0.35f)
                    if (abs(at - wallMiddle) > reach) continue
                    val under = b.min.y
                    val far = gap + depth * 0.72f
                    wood.surface(Rgb(0.72f, 0.70f, 0.68f), SurfaceMark.PLAIN, if (alongX) 1f else 0f)
                    beam(alongX, at, face, sign, -0.05f, under - 0.10f, gap + depth * 0.94f, under - 0.10f, 0.085f)
                    beam(alongX, at, face, sign, 0f, under - 0.35f - far * 0.42f, far, under - 0.16f, 0.07f)
                }
                return
            }
        }
    }

    /** A square beam in the plane across the wall, from (distance, height) to (distance, height). */
    private fun beam(
        alongX: Boolean, at: Float, face: Float, sign: Float, d0: Float, y0: Float, d1: Float, y1: Float, half: Float,
    ) = wood.pushed {
        val d = (d0 + d1) / 2
        val y = (y0 + y1) / 2
        val length = sqrt((d1 - d0) * (d1 - d0) + (y1 - y0) * (y1 - y0))
        val slope = kotlin.math.atan2(y1 - y0, d1 - d0)
        if (alongX) {
            move(at, y, face + sign * d)
            turnX(-slope * sign)
            box(0f, 0f, 0f, half, half, length / 2, 0.02f, 0.7f)
        } else {
            move(face + sign * d, y, at)
            turnZ(slope * sign)
            box(0f, 0f, 0f, length / 2, half, half, 0.02f, 0.7f)
        }
    }

    /** The rail or guide chains that show where a mover goes. */
    private fun rail(m: Mover) {
        val b = m.solid.box
        val t = m.travel
        painted.paint(Palette.iron, 0.45f, metal = true)
        if (abs(t.y) > max(abs(t.x), abs(t.z))) {
            for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
                val x = b.center.x + sx * (b.half.x + 0.08f)
                val z = b.center.z + sz * (b.half.z + 0.08f)
                painted.rod(x, b.min.y - 1.2f, z, x, b.top + t.y + 2.4f, z, 0.035f)
            }
            painted.paint(Palette.brass, 0.35f, metal = true)
            for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) {
                painted.ellipsoid(b.center.x + sx * (b.half.x + 0.08f), b.top + t.y + 2.4f, b.center.z + sz * (b.half.z + 0.08f), 0.09f, 0.09f, 0.09f, 8, 6)
            }
        } else {
            val alongX = abs(t.x) > abs(t.z)
            for (side in intArrayOf(-1, 1)) {
                val o = side * 0.7f * if (alongX) b.half.z else b.half.x
                val x = b.center.x + if (alongX) 0f else o
                val z = b.center.z + if (alongX) o else 0f
                val ex = if (alongX) (if (t.x > 0) 1f else -1f) * b.half.x else 0f
                val ez = if (alongX) 0f else (if (t.z > 0) 1f else -1f) * b.half.z
                painted.rod(x - ex, b.min.y - 0.12f, z - ez, x + t.x + ex, b.min.y - 0.12f, z + t.z + ez, 0.06f)
            }
        }
    }

    // --- Sunken ships ---------------------------------------------------------------------------

    private fun rigging(mast: Solid) {
        val b = mast.box
        val x = b.center.x
        val z = b.center.z
        val yaw = random.nextFloat() * PI.toFloat()
        val dx = cos(yaw)
        val dz = -sin(yaw)
        // Yards are thin and tilted, and carry rags: nobody should try to land on them.
        for (k in 0..1) {
            val y = b.top - 1.7f - k * 2.6f
            if (y < level.tide.startY + 1f) break
            val half = 1.5f + k * 0.5f
            val tilt = (random.nextFloat() - 0.5f) * 0.5f
            painted.paint(Palette.woodDark * 1.4f, 0.85f)
            painted.rod(x - dx * half, y - tilt, z - dz * half, x + dx * half, y + tilt, z + dz * half, 0.055f)
            painted.paint(Palette.paper * 0.55f, 0.95f)
            rag(x + dx * half * 0.2f, y + tilt * 0.2f, z + dz * half * 0.2f, x + dx * half * 0.9f, y + tilt * 0.9f, z + dz * half * 0.9f, 1.1f + random.nextFloat())
        }
        // Stays run down into the sea.
        painted.paint(Palette.leather * 0.7f, 0.95f)
        for (k in 0..3) {
            val a = yaw + k * HALF_PI + 0.5f
            painted.rod(x, b.top - 0.25f, z, x + cos(a) * 2.6f, b.min.y + 2f, z - sin(a) * 2.6f, 0.016f, 4)
        }
        // A pennant at the masthead, in the colour of the letters' seal.
        painted.paint(Palette.coral, 0.8f, glow = 0.12f)
        rag(x, b.top - 0.5f, z, x + dx * 0.9f, b.top - 0.62f, z + dz * 0.9f, 0.3f)
        hull(x, z, yaw)
    }

    /** Torn cloth hanging from a line, visible from both sides. */
    private fun rag(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, drop: Float) {
        val steps = 5
        for (i in 0 until steps) {
            val a = i / steps.toFloat()
            val b = (i + 1) / steps.toFloat()
            val da = drop * (0.55f + 0.45f * sin(i * 2.1f + x0))
            val db = drop * (0.55f + 0.45f * sin((i + 1) * 2.1f + x0))
            val ax = lerp(x0, x1, a); val ay = lerp(y0, y1, a); val az = lerp(z0, z1, a)
            val bx = lerp(x0, x1, b); val by = lerp(y0, y1, b); val bz = lerp(z0, z1, b)
            painted.polygon(ax, ay, az, ax, ay - da, az, bx, by - db, bz, bx, by, bz)
            painted.polygon(bx, by, bz, bx, by - db, bz, ax, ay - da, az, ax, ay, az)
        }
    }

    private fun hull(x: Float, z: Float, yaw: Float) = painted.pushed {
        move(x, level.tide.startY - 0.55f, z)
        turnY(yaw + HALF_PI)
        turnZ(0.16f)
        turnX(0.10f)
        paint(Palette.woodDark * 1.2f, 0.85f)
        ellipsoid(0f, -0.4f, 0f, 1.25f, 1.1f, 3.8f, 14, 8)
        paint(Palette.petrolDark, 0.7f)
        pushed { scale(1f, 1f, 2.9f); torus(0f, 0.15f, 0f, 1.22f, 0.10f, 24, 6) }
    }
}
