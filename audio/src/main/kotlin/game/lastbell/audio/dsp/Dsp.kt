package game.lastbell.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/** Frames per internal block. Controls are read and filters retuned once per block. */
internal const val BLOCK = 64
internal const val TWO_PI = (2.0 * PI).toFloat()

/** Per-sample factor that falls by 60 dB in [t60] seconds. */
internal fun decayPerSample(t60: Float, sampleRate: Float): Float =
    10f.pow(-3f / (t60 * sampleRate))

internal fun midiToHz(midi: Float): Float = 440f * 2f.pow((midi - 69f) / 12f)

internal fun smoothstep(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Equal-power gains for a pan of -1 (left) to 1 (right). */
internal fun panLeft(pan: Float): Float = cos((pan.coerceIn(-1f, 1f) + 1f) * (PI.toFloat() / 4f))
internal fun panRight(pan: Float): Float = sin((pan.coerceIn(-1f, 1f) + 1f) * (PI.toFloat() / 4f))

/** Small xorshift generator: seedable, allocation-free and good enough for noise. */
internal class Rng(seed: Int) {
    private var s = 1

    init { reseed(seed) }

    fun reseed(seed: Int) {
        var x = seed * -1640531527 + 0x2545F491
        x = x xor (x ushr 15)
        s = if (x == 0) 0x1B873593 else x
    }

    fun nextInt(): Int {
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        return s
    }

    /** -1..1, the white noise source. */
    fun signed(): Float = nextInt() * 4.656613E-10f

    /** 0..1, never 1. */
    fun unit(): Float = (nextInt() ushr 8) * 5.9604645E-8f
    fun range(from: Float, to: Float): Float = from + (to - from) * unit()
    fun below(n: Int): Int = (nextInt() ushr 1) % n
    fun chance(p: Float): Boolean = unit() < p
}

/** Trapezoidal state-variable filter; stays stable while its cutoff is swept. */
internal class Svf {
    private var ic1 = 0f
    private var ic2 = 0f
    private var k = 1f
    private var a1 = 1f
    private var a2 = 0f
    private var a3 = 0f

    var low = 0f
        private set

    /** Unity gain at the centre frequency. */
    var band = 0f
        private set
    var high = 0f
        private set

    fun tune(hz: Float, q: Float, sampleRate: Float) {
        val g = tan(PI.toFloat() * hz.coerceIn(10f, sampleRate * 0.45f) / sampleRate)
        k = 1f / q
        a1 = 1f / (1f + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    fun process(x: Float) {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2f * v1 - ic1
        ic2 = 2f * v2 - ic2
        low = v2
        band = k * v1
        high = x - k * v1 - v2
    }

    fun reset() { ic1 = 0f; ic2 = 0f; low = 0f; band = 0f; high = 0f }
}

/**
 * Smooths a control value: call [begin] once per block, then add [step] per sample
 * starting from [value], then call [end].
 */
internal class Ramp(seconds: Float, sampleRate: Float, initial: Float = 0f) {
    private val k = 1f - exp(-BLOCK / (seconds * sampleRate))
    var value = initial
        private set
    var step = 0f
        private set

    fun begin(target: Float) { step = (target - value) * k / BLOCK }
    fun end() { value += step * BLOCK }

    /** For values that are only needed once per block. */
    fun advance(target: Float): Float { begin(target); end(); return value }
}
