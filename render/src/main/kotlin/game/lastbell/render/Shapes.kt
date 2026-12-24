package game.lastbell.render

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Building blocks for every procedural model. All of them respect the builder's transform.

private val AXIS_B = intArrayOf(1, 2, 0)
private val AXIS_C = intArrayOf(2, 0, 1)

/**
 * A box whose edges are cut by [bevel]. Normals run smoothly across the cut, so edges catch light
 * like rounded ones for the price of 44 triangles. [foot] darkens the lower rim.
 */
internal fun MeshBuilder.box(
    cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float,
    bevel: Float = 0.03f, foot: Float = 1f, topTint: Rgb? = null, sideTint: Rgb? = null,
) {
    val b = min(bevel, 0.45f * min(hx, min(hy, hz)))
    val h = floatArrayOf(hx, hy, hz)
    val c = floatArrayOf(cx, cy, cz)
    val ids = IntArray(24)
    val p = FloatArray(3)
    val keep = occlusion
    for (corner in 0..7) for (axis in 0..2) {
        for (k in 0..2) {
            val s = if (corner shr k and 1 == 1) 1f else -1f
            p[k] = c[k] + s * if (k == axis) h[k] else h[k] - b
        }
        val s = if (corner shr axis and 1 == 1) 1f else -1f
        val upper = corner shr 1 and 1 == 1
        occlusion = if (upper) keep else keep * foot
        if (axis == 1 && upper) topTint?.let(::tint) else sideTint?.let(::tint)
        ids[corner * 3 + axis] = vertex(
            p[0], p[1], p[2],
            if (axis == 0) s else 0f, if (axis == 1) s else 0f, if (axis == 2) s else 0f,
        )
    }
    occlusion = keep
    for (a in 0..2) {
        val u = AXIS_B[a]
        val v = AXIS_C[a]
        for (side in 0..1) {
            val base = side shl a
            val q0 = ids[base * 3 + a]
            val q1 = ids[(base or (1 shl u)) * 3 + a]
            val q2 = ids[(base or (1 shl u) or (1 shl v)) * 3 + a]
            val q3 = ids[(base or (1 shl v)) * 3 + a]
            if (side == 1) quad(q0, q1, q2, q3) else quad(q3, q2, q1, q0)
        }
        // The four edges running along v, between faces a and u.
        for (sa in 0..1) for (su in 0..1) {
            val low = (sa shl a) or (su shl u)
            val high = low or (1 shl v)
            if (sa == su) quad(ids[low * 3 + a], ids[low * 3 + u], ids[high * 3 + u], ids[high * 3 + a])
            else quad(ids[high * 3 + a], ids[high * 3 + u], ids[low * 3 + u], ids[low * 3 + a])
        }
    }
    for (corner in 0..7) {
        val i = corner * 3
        val odd = (corner and 1) xor (corner shr 1 and 1) xor (corner shr 2 and 1)
        if (odd == 1) triangle(ids[i], ids[i + 1], ids[i + 2]) else triangle(ids[i], ids[i + 2], ids[i + 1])
    }
}

/**
 * Turns a profile of (radius, height) pairs around the Y axis. The outside is to the right of the
 * direction of travel, so go upwards for an outer skin. Repeat a point to get a sharp crease.
 * [onVertex] runs before each vertex and may change paint or bones.
 */
internal fun MeshBuilder.lathe(
    profile: FloatArray, segments: Int = 16, onVertex: ((ring: Int, x: Float, z: Float) -> Unit)? = null,
) {
    val rings = profile.size / 2
    val first = vertexCount
    for (i in 0 until rings) {
        val before = if (i > 0 && !same(profile, i, i - 1)) i - 1 else i
        val after = if (i < rings - 1 && !same(profile, i, i + 1)) i + 1 else i
        val dr = profile[after * 2] - profile[before * 2]
        val dy = profile[after * 2 + 1] - profile[before * 2 + 1]
        val l = max(1e-6f, sqrt(dr * dr + dy * dy))
        for (j in 0..segments) {
            val a = TAU * j / segments
            val x = cos(a)
            val z = sin(a)
            onVertex?.invoke(i, x, z)
            val r = profile[i * 2]
            vertex(r * x, profile[i * 2 + 1], r * z, dy / l * x, -dr / l, dy / l * z)
        }
    }
    stitch(first, rings, segments, flip = false) { same(profile, it, it + 1) }
}

private fun same(p: FloatArray, a: Int, b: Int) =
    abs(p[a * 2] - p[b * 2]) < 1e-6f && abs(p[a * 2 + 1] - p[b * 2 + 1]) < 1e-6f

private inline fun MeshBuilder.stitch(first: Int, rings: Int, segments: Int, flip: Boolean, skip: (Int) -> Boolean) {
    val row = segments + 1
    for (i in 0 until rings - 1) {
        if (skip(i)) continue
        for (j in 0 until segments) {
            val a = first + i * row + j
            if (flip) quad(a, a + 1, a + row + 1, a + row) else quad(a + 1, a, a + row, a + row + 1)
        }
    }
}

/** An ellipsoid centred on the given point. */
internal fun MeshBuilder.ellipsoid(
    cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, segments: Int = 14, rings: Int = 9,
) = pushed {
    move(cx, cy, cz)
    scale(rx, ry, rz)
    lathe(FloatArray((rings + 1) * 2) {
        val a = -HALF_PI + Math.PI.toFloat() * (it / 2) / rings
        if (it % 2 == 0) max(0f, cos(a)) else sin(a)
    }, segments)
}

internal fun MeshBuilder.cylinder(
    cx: Float, y0: Float, cz: Float, y1: Float, r0: Float, r1: Float = r0, segments: Int = 14, bevel: Float = 0.015f,
) = pushed {
    move(cx, 0f, cz)
    val b = min(bevel, 0.4f * min(max(r0, r1), y1 - y0))
    lathe(
        floatArrayOf(
            0f, y0, max(0f, r0 - b), y0, max(0f, r0 - b), y0, r0, y0 + b,
            r1, y1 - b, max(0f, r1 - b), y1, max(0f, r1 - b), y1, 0f, y1,
        ),
        segments,
    )
}

/**
 * A tube through [points] (x, y, z triples) with one radius per point. [flat] below one squashes it
 * across; [side] is the direction that stays wide. Ends taper shut where the radius is zero.
 */
internal fun MeshBuilder.tube(
    points: FloatArray, radii: FloatArray, segments: Int = 8, flat: Float = 1f,
    side: FloatArray = floatArrayOf(1f, 0f, 0f), onRing: ((Int) -> Unit)? = null,
) {
    val count = points.size / 3
    val first = vertexCount
    var ux = side[0]; var uy = side[1]; var uz = side[2]
    for (i in 0 until count) {
        val p = max(0, i - 1) * 3
        val n = min(count - 1, i + 1) * 3
        var tx = points[n] - points[p]; var ty = points[n + 1] - points[p + 1]; var tz = points[n + 2] - points[p + 2]
        val tl = 1f / max(1e-6f, sqrt(tx * tx + ty * ty + tz * tz))
        tx *= tl; ty *= tl; tz *= tl
        // Carry the side vector along, so the tube never twists.
        var d = ux * tx + uy * ty + uz * tz
        if (abs(d) > 0.98f) { ux = 0f; uy = if (abs(ty) < 0.9f) 1f else 0f; uz = 1f - uy; d = uy * ty + uz * tz }
        ux -= d * tx; uy -= d * ty; uz -= d * tz
        val ul = 1f / max(1e-6f, sqrt(ux * ux + uy * uy + uz * uz))
        ux *= ul; uy *= ul; uz *= ul
        val vx = ty * uz - tz * uy; val vy = tz * ux - tx * uz; val vz = tx * uy - ty * ux
        onRing?.invoke(i)
        val r = radii[i]
        val slope = (radii[min(count - 1, i + 1)] - radii[max(0, i - 1)]) * tl
        for (j in 0..segments) {
            val a = TAU * j / segments
            val c = cos(a)
            val s = sin(a)
            val o = i * 3
            vertex(
                points[o] + r * (ux * c + vx * s * flat),
                points[o + 1] + r * (uy * c + vy * s * flat),
                points[o + 2] + r * (uz * c + vz * s * flat),
                ux * c * flat + vx * s - tx * slope,
                uy * c * flat + vy * s - ty * slope,
                uz * c * flat + vz * s - tz * slope,
            )
        }
    }
    stitch(first, count, segments, flip = true) { false }
}

/** A straight rod with rounded ends. */
internal fun MeshBuilder.rod(
    x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, r: Float, segments: Int = 7,
) {
    val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
    val k = r * 0.7f / max(1e-4f, sqrt(dx * dx + dy * dy + dz * dz))
    tube(
        floatArrayOf(
            x0, y0, z0, x0 + dx * 1e-3f, y0 + dy * 1e-3f, z0 + dz * 1e-3f, x0 + dx * k, y0 + dy * k, z0 + dz * k,
            x1 - dx * k, y1 - dy * k, z1 - dz * k, x1 - dx * 1e-3f, y1 - dy * 1e-3f, z1 - dz * 1e-3f, x1, y1, z1,
        ),
        floatArrayOf(0f, r * 0.7f, r, r, r * 0.7f, 0f), segments,
    )
}

/** A ring in the XZ plane. */
internal fun MeshBuilder.torus(
    cx: Float, cy: Float, cz: Float, radius: Float, thickness: Float, segments: Int = 18, around: Int = 7,
) = pushed {
    move(cx, cy, cz)
    lathe(FloatArray((around + 1) * 2) {
        val a = TAU * (it / 2) / around
        if (it % 2 == 0) radius + thickness * cos(a) else thickness * sin(a)
    }, segments)
}

/** A flat polygon given counter-clockwise, x, y, z per corner. */
internal fun MeshBuilder.polygon(vararg p: Float) {
    val ax = p[3] - p[0]; val ay = p[4] - p[1]; val az = p[5] - p[2]
    val bx = p[6] - p[0]; val by = p[7] - p[1]; val bz = p[8] - p[2]
    val nx = ay * bz - az * by; val ny = az * bx - ax * bz; val nz = ax * by - ay * bx
    val first = vertexCount
    for (i in 0 until p.size / 3) vertex(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], nx, ny, nz)
    for (i in 1 until p.size / 3 - 1) triangle(first, first + i, first + i + 1)
}

/** A gabled roof over a rectangle, with the ridge along X and closed gables. */
internal fun MeshBuilder.gable(cx: Float, y: Float, cz: Float, hx: Float, hz: Float, height: Float, wall: Rgb, roof: Rgb) = pushed {
    move(cx, y, cz)
    val o = 0.35f
    val drop = height * o / hz
    paint(roof, 0.8f)
    for (s in 0..1) pushed {
        if (s == 1) turnY(Math.PI.toFloat())
        polygon(-hx - o, -drop, hz + o, hx + o, -drop, hz + o, hx + o, height, 0f, -hx - o, height, 0f)
        polygon(-hx - o, -drop - 0.12f, hz + o, hx + o, -drop - 0.12f, hz + o, hx + o, -drop, hz + o, -hx - o, -drop, hz + o)
    }
    paint(wall, 0.9f)
    polygon(hx, 0f, hz, hx, 0f, -hz, hx, height, 0f)
    polygon(-hx, 0f, -hz, -hx, 0f, hz, -hx, height, 0f)
}

/** An upright pane with a round top, facing +Z, its foot centred on the origin. */
internal fun MeshBuilder.archPane(halfWidth: Float, straight: Float, z: Float, steps: Int = 10) {
    val centre = vertex(0f, straight * 0.6f, z, 0f, 0f, 1f)
    val first = vertexCount
    vertex(-halfWidth, 0f, z, 0f, 0f, 1f)
    vertex(halfWidth, 0f, z, 0f, 0f, 1f)
    for (i in 0..steps) {
        val a = Math.PI.toFloat() * i / steps
        vertex(halfWidth * cos(a), straight + halfWidth * sin(a), z, 0f, 0f, 1f)
    }
    val last = vertexCount - 1
    for (i in first until last) triangle(centre, i, i + 1)
    triangle(centre, last, first)
}

/** The raised frame around [archPane]. */
internal fun MeshBuilder.archFrame(halfWidth: Float, straight: Float, width: Float, depth: Float, steps: Int = 10) {
    val points = FloatArray((steps + 3) * 3)
    points[0] = halfWidth; points[1] = 0f
    for (i in 0..steps) {
        val a = Math.PI.toFloat() * i / steps
        points[(i + 1) * 3] = halfWidth * cos(a)
        points[(i + 1) * 3 + 1] = straight + halfWidth * sin(a)
    }
    points[(steps + 2) * 3] = -halfWidth
    tube(points, FloatArray(steps + 3) { width }, 6, depth / width)
}
