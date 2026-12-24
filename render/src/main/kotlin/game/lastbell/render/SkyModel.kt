package game.lastbell.render

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** The sky gradient on the CPU: source of the reflection cubemap, fog colour and ambient light. */
internal object SkyModel {
    /** Where the painted sun touches the clouds: same bearing as the light, but low. */
    val sunset: FloatArray = Palette.sunDirection.let {
        val h = sqrt(it[0] * it[0] + it[2] * it[2])
        val y = 0.105f
        val k = sqrt(1f - y * y) / h
        floatArrayOf(it[0] * k, y, it[2] * k)
    }

    const val CUBE_SIZE = 64
    const val CUBE_LEVELS = 5

    /** Writes the colour seen along the unit vector into [out]. [blur] 0 is sharp, 1 is a soft wash. */
    fun sample(x: Float, y: Float, z: Float, blur: Float, out: FloatArray) {
        val sun = Palette.sunDirection
        val h = max(1e-4f, sqrt(x * x + z * z))
        val sh = sqrt(sun[0] * sun[0] + sun[2] * sun[2])
        val spread = 1f - blur * 0.6f
        val toSun = 0.5f + 0.5f * spread * (x * sun[0] + z * sun[2]) / (h * sh) * minOf(1f, h * 4f)
        val wide = blur * 0.45f
        val mid = smoothstep(-wide, 0.34f + wide, y)
        val top = smoothstep(0.16f - wide, 0.80f + wide, y)
        val below = smoothstep(wide, -0.22f - wide, y)
        val s = max(0f, x * sunset[0] + y * sunset[1] + z * sunset[2])
        val glow = 0.30f * s.pow(lerp(7f, 2.5f, blur)) * (1f - 0.4f * blur) + 0.55f * (1f - blur) * s.pow(60f)
        val sea = Palette.seaDeep * 1.6f
        for (i in 0..2) {
            var c = lerp(part(Palette.horizonAway, i), part(Palette.horizonSun, i), toSun * toSun)
            c = lerp(c, part(Palette.skyMid, i), mid)
            c = lerp(c, part(Palette.skyTop, i), top)
            c += part(Palette.sunGlow, i) * glow
            out[i] = lerp(c, part(sea, i), below)
        }
    }

    private fun part(c: Rgb, i: Int) = when (i) { 0 -> c.r; 1 -> c.g; else -> c.b }

    /** Six RGBA float faces of one mip level, in the order OpenGL expects them. */
    fun cubeLevel(level: Int): ByteBuffer {
        val size = CUBE_SIZE shr level
        val blur = level / (CUBE_LEVELS - 1f)
        val pixels = ByteBuffer.allocateDirect(size * size * 6 * 16).order(ByteOrder.nativeOrder())
        val c = FloatArray(3)
        for (face in 0..5) for (row in 0 until size) for (column in 0 until size) {
            val s = 2f * (column + 0.5f) / size - 1f
            val t = 2f * (row + 0.5f) / size - 1f
            val x: Float; val y: Float; val z: Float
            when (face) {
                0 -> { x = 1f; y = -t; z = -s }
                1 -> { x = -1f; y = -t; z = s }
                2 -> { x = s; y = 1f; z = t }
                3 -> { x = s; y = -1f; z = -t }
                4 -> { x = s; y = -t; z = 1f }
                else -> { x = -s; y = -t; z = -1f }
            }
            val k = 1f / sqrt(x * x + y * y + z * z)
            sample(x * k, y * k, z * k, blur, c)
            pixels.putFloat(c[0]).putFloat(c[1]).putFloat(c[2]).putFloat(1f)
        }
        pixels.flip()
        return pixels
    }

    /**
     * Ambient light as two bands of spherical harmonics in Filament's pre-scaled form: a constant
     * and one colour per axis (y, z, x). Tuned by eye rather than projected, because the shaded
     * sides of the tower must stay readable.
     */
    val ambient: FloatArray = run {
        val base = Rgb(0.44f, 0.40f, 0.47f)
        val up = Rgb(0.13f, 0.15f, 0.22f)
        val sun = Rgb(0.23f, 0.09f, 0.02f)
        val s = sunset
        floatArrayOf(
            base.r, base.g, base.b,
            up.r, up.g, up.b,
            sun.r * s[2], sun.g * s[2], sun.b * s[2],
            sun.r * s[0], sun.g * s[0], sun.b * s[0],
        )
    }
}

/**
 * One tiling texture feeds every shader: r = clouds and stains, g = fine grain,
 * b and a = slope of small ripples (0.5 is flat). Mip levels are built here as well.
 */
internal object NoiseTexture {
    const val SIZE = 256
    const val LEVELS = 9

    fun levels(): List<ByteBuffer> {
        val n = SIZE
        val base = ByteArray(n * n * 4)
        val ripple = FloatArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            ripple[y * n + x] = TileNoise.fbm(x / n.toFloat(), y / n.toFloat(), 8, 4, 71)
        }
        for (y in 0 until n) for (x in 0 until n) {
            val u = x / n.toFloat()
            val v = y / n.toFloat()
            val i = (y * n + x) * 4
            base[i] = pack(stretch(TileNoise.fbm(u, v, 4, 5, 11)))
            base[i + 1] = pack(stretch(TileNoise.fbm(u, v, 24, 3, 37)))
            val dx = ripple[y * n + (x + 1) % n] - ripple[y * n + (x + n - 1) % n]
            val dy = ripple[((y + 1) % n) * n + x] - ripple[((y + n - 1) % n) * n + x]
            base[i + 2] = pack(0.5f + dx * 4f)
            base[i + 3] = pack(0.5f + dy * 4f)
        }
        val out = ArrayList<ByteBuffer>(LEVELS)
        var level = base
        var size = n
        while (true) {
            out += ByteBuffer.allocateDirect(level.size).order(ByteOrder.nativeOrder()).put(level).also { it.flip() }
            if (size == 1) return out
            level = halve(level, size)
            size /= 2
        }
    }

    private fun halve(source: ByteArray, size: Int): ByteArray {
        val half = size / 2
        val out = ByteArray(half * half * 4)
        for (y in 0 until half) for (x in 0 until half) for (k in 0..3) {
            val a = (y * 2 * size + x * 2) * 4 + k
            val b = a + size * 4
            val sum = (source[a].toInt() and 255) + (source[a + 4].toInt() and 255) +
                (source[b].toInt() and 255) + (source[b + 4].toInt() and 255)
            out[(y * half + x) * 4 + k] = ((sum + 2) / 4).toByte()
        }
        return out
    }

    private fun stretch(x: Float) = clamp01((x - 0.5f) * 1.9f + 0.5f)
    private fun pack(x: Float): Byte = (clamp01(x) * 255f + 0.5f).toInt().toByte()
}
