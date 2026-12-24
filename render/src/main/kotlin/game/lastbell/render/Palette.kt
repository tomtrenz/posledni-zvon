package game.lastbell.render

import kotlin.math.pow
import kotlin.math.sqrt

/** Linear colour. Values above one glow. */
internal class Rgb(val r: Float, val g: Float, val b: Float) {
    operator fun times(s: Float) = Rgb(r * s, g * s, b * s)
    fun mix(o: Rgb, t: Float) = Rgb(r + (o.r - r) * t, g + (o.g - g) * t, b + (o.b - b) * t)
    val glsl: String get() = "vec3($r, $g, $b)"
}

/** Converts a 0xRRGGBB screen colour to linear light. */
internal fun srgb(hex: Int): Rgb {
    fun channel(shift: Int): Float {
        val c = ((hex shr shift) and 0xFF) / 255f
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }
    return Rgb(channel(16), channel(8), channel(0))
}

/** The whole look in one place. Exposure is 1, so light values are plain multipliers. */
internal object Palette {
    // Light. The sun stands a little higher than the painted sunset, or nothing would be lit.
    val sunDirection: FloatArray = unit(-0.62f, 0.40f, 0.70f)
    val sunLight = srgb(0xFFC39C)
    const val SUN_INTENSITY = 6.4f

    // Sky, from the horizon up.
    val horizonSun = Rgb(1.45f, 0.52f, 0.25f)
    val horizonAway = Rgb(0.46f, 0.27f, 0.31f)
    val skyMid = Rgb(0.27f, 0.22f, 0.33f)
    val skyTop = Rgb(0.040f, 0.095f, 0.165f)
    val sunGlow = Rgb(1.9f, 0.86f, 0.36f)
    val cloudShade = Rgb(0.125f, 0.115f, 0.185f)
    val cloudLit = Rgb(1.75f, 0.66f, 0.38f)

    // Sea.
    val seaDeep = Rgb(0.007f, 0.060f, 0.075f)
    val seaShallow = Rgb(0.020f, 0.230f, 0.235f)
    val foam = Rgb(0.70f, 0.84f, 0.80f)

    // Surfaces.
    val stoneDark = srgb(0x86643E)
    val stoneLight = srgb(0xC7A06C)
    val stoneTop = srgb(0xEBCF9C)
    val mortar = srgb(0x5E4632)
    val woodDark = srgb(0x4A3021)
    val woodLight = srgb(0x9C6D43)
    val woodTop = srgb(0xC29A6B)
    val copper = srgb(0xC47A4A)
    val verdigris = srgb(0x5FA08C)
    val plasterDark = srgb(0xB08258)
    val plasterLight = srgb(0xD8B587)
    val algae = srgb(0x1F4A3C)
    val coral = srgb(0xFF6E50)

    // Characters and props.
    val petrol = srgb(0x1C6A72)
    val petrolDark = srgb(0x124850)
    val mustard = srgb(0xE8B13F)
    val copperHair = srgb(0xC8622E)
    val skin = srgb(0xD79A74)
    val trousers = srgb(0x35323F)
    val leather = srgb(0x5A3722)
    val iron = srgb(0x4A5058)
    val brass = srgb(0xD9A548)
    val brassDark = srgb(0x7E5526)
    val patina = srgb(0x4E9A84)
    val patinaDark = srgb(0x24584F)
    val paper = srgb(0xF6E7CB)
    val ink = srgb(0x231C22)
    val lamp = srgb(0xFFC46B)
    val alarm = srgb(0xFF5A36)

    private fun unit(x: Float, y: Float, z: Float): FloatArray {
        val l = sqrt(x * x + y * y + z * z)
        return floatArrayOf(x / l, y / l, z / l)
    }
}
