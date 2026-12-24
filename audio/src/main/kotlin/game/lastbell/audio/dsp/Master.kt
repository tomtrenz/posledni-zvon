package game.lastbell.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.tanh

/** Four-line feedback delay network: the damp stone space around the tower. */
internal class Reverb(sampleRate: Float, t60: Float = 2.4f) {
    private val lengths = IntArray(4) { (BASE[it] * sampleRate / 48000f).toInt() }
    private val lines = Array(4) { FloatArray(lengths[it]) }
    private val feedback = FloatArray(4) { decayPerSample(t60, sampleRate / lengths[it]) }
    private val pos = IntArray(4)
    private val damp = FloatArray(4)
    private val dampK = 1f - exp(-2f * PI.toFloat() * 3400f / sampleRate)

    fun render(send: FloatArray, l: FloatArray, r: FloatArray) {
        val a = lines[0]
        val b = lines[1]
        val c = lines[2]
        val d = lines[3]
        for (i in 0 until BLOCK) {
            damp[0] += dampK * (a[pos[0]] - damp[0])
            damp[1] += dampK * (b[pos[1]] - damp[1])
            damp[2] += dampK * (c[pos[2]] - damp[2])
            damp[3] += dampK * (d[pos[3]] - damp[3])
            val va = damp[0] * feedback[0]
            val vb = damp[1] * feedback[1]
            val vc = damp[2] * feedback[2]
            val vd = damp[3] * feedback[3]
            l[i] += 0.6f * (va + vc)
            r[i] += 0.6f * (vb + vd)
            // Half a Hadamard matrix preserves energy, so the loop decays for any feedback < 1.
            val x = send[i]
            a[pos[0]] = x + 0.5f * (va + vb + vc + vd)
            b[pos[1]] = x + 0.5f * (va - vb + vc - vd)
            c[pos[2]] = 0.5f * (va + vb - vc - vd) - x
            d[pos[3]] = 0.5f * (va - vb - vc + vd) - x
            for (n in 0..3) if (++pos[n] == lengths[n]) pos[n] = 0
        }
    }

    private companion object { val BASE = intArrayOf(1433, 1789, 2203, 2687) }
}

/** Muffles everything when the player is under water. */
internal class Muffler(sampleRate: Float) {
    private val left = Svf()
    private val right = Svf()
    private val mix = Ramp(0.12f, sampleRate)

    init {
        left.tune(420f, 0.7f, sampleRate)
        right.tune(420f, 0.7f, sampleRate)
    }

    fun process(amount: Float, l: FloatArray, r: FloatArray) {
        mix.begin(amount)
        var m = mix.value
        for (i in 0 until BLOCK) {
            left.process(l[i])
            right.process(r[i])
            l[i] += (left.low - l[i]) * m
            r[i] += (right.low - r[i]) * m
            m += mix.step
        }
        mix.end()
    }
}

/** DC blocker, gain-riding limiter and a soft clipper that catches what the limiter misses. */
internal class Limiter(sampleRate: Float) {
    private val dcR = 1f - 2f * PI.toFloat() * 12f / sampleRate
    private val attack = 1f - exp(-1f / (0.0012f * sampleRate))
    private val release = 1f - exp(-1f / (0.18f * sampleRate))
    private var xl = 0f
    private var xr = 0f
    private var yl = 0f
    private var yr = 0f
    private var env = 0f

    fun process(l: FloatArray, r: FloatArray) {
        for (i in 0 until BLOCK) {
            yl = l[i] - xl + dcR * yl
            xl = l[i]
            yr = r[i] - xr + dcR * yr
            xr = r[i]
            val peak = max(abs(yl), abs(yr))
            env += (peak - env) * (if (peak > env) attack else release)
            val gain = if (env > THRESHOLD) THRESHOLD / env else 1f
            l[i] = softClip(yl * gain)
            r[i] = softClip(yr * gain)
        }
    }

    companion object {
        const val THRESHOLD = 0.72f
        private const val KNEE = 0.78f
        const val CEILING = 0.97f

        /** Transparent below the knee; approaches but never exceeds [CEILING]. */
        fun softClip(x: Float): Float {
            val a = abs(x)
            if (a <= KNEE) return x
            val y = KNEE + (CEILING - KNEE) * tanh((a - KNEE) / (CEILING - KNEE))
            return if (x < 0f) -y else y
        }
    }
}
