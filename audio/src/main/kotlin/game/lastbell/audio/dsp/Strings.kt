package game.lastbell.audio.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Plucked string: a short noise burst circulating in a tuned, damped delay line. */
internal class PluckVoice(private val sampleRate: Float) : PooledVoice() {
    private val line = FloatArray((sampleRate / LOWEST_HZ).toInt() + 4)
    private val rng = Rng(1)
    private var length = 1
    private var frac = 0f
    private var damp = 0.3f
    private var loop = 0f
    private var write = 0
    private var previous = 0f
    private var framesLeft = 0
    private var attackGain = 0f

    /** [bright] is 0 (felt) to 1 (bare wire). */
    fun start(hz: Float, velocity: Float, pan: Float, seconds: Float, bright: Float, send: Float, seed: Int) {
        val f = max(hz, LOWEST_HZ + 1f)
        rng.reseed(seed)
        begin(velocity, pan, send, 1)
        // The averaging filter delays the loop by about `damp` samples.
        damp = 0.5f - 0.38f * bright
        val period = sampleRate / f - damp
        length = period.toInt()
        frac = period - length
        loop = 10f.pow(-3f / (f * seconds))
        framesLeft = (seconds * 1.5f * sampleRate).toInt()
        previous = 0f
        attackGain = 0f
        excite(bright)
    }

    private fun excite(bright: Float) {
        for (i in line.indices) line[i] = 0f
        val k = 0.12f + 0.6f * bright
        var lp = 0f
        var mean = 0f
        for (i in 0 until length) {
            lp += k * (rng.signed() - lp)
            line[i] = lp
            mean += lp
        }
        mean /= length
        // Plucking at about a fifth of the string hollows the tone.
        val pick = max(1, length / 5)
        for (i in length - 1 downTo 0) {
            val other = if (i >= pick) line[i - pick] else line[i - pick + length]
            line[i] = (line[i] - mean) - 0.7f * (other - mean)
        }
        mean = 0f
        for (i in 0 until length) mean += line[i]
        mean /= length
        var peak = 1e-6f
        for (i in 0 until length) {
            line[i] -= mean
            peak = max(peak, abs(line[i]))
        }
        for (i in 0 until length) line[i] /= peak
        write = length
    }

    override fun render(l: FloatArray, r: FloatArray, send: FloatArray, scratch: FloatArray) {
        val size = line.size
        for (i in 0 until BLOCK) {
            var a = write - length
            if (a < 0) a += size
            var b = a - 1
            if (b < 0) b += size
            val current = line[a] * (1f - frac) + line[b] * frac
            line[write] = ((1f - damp) * current + damp * previous) * loop
            previous = current
            if (++write == size) write = 0
            scratch[i] = current * attackGain
            attackGain = min(1f, attackGain + 0.02f)
        }
        framesLeft -= BLOCK
        if (framesLeft <= 0) release(2048)
        emit(scratch, 0, l, r, send)
        if (level < 1e-5f) active = false
    }

    private companion object { const val LOWEST_HZ = 40f }
}

/** Bowed string: two slightly detuned saws, late vibrato, a dark filter and a breath of rosin. */
internal class BowVoice(private val sampleRate: Float) : PooledVoice() {
    private val rng = Rng(1)
    private val filter = Svf()
    private var hz = 100f
    private var phaseA = 0f
    private var phaseB = 0f
    private var detune = 1f
    private var vibratoPhase = 0f
    private var vibratoRate = 5f
    private var bright = 1f
    private var attack = 1f
    private var hold = 1f
    private var releaseTime = 1f
    private var time = 0f
    private var env = 0f

    fun start(
        hz: Float, velocity: Float, pan: Float, attack: Float, hold: Float, release: Float,
        bright: Float, send: Float, seed: Int,
    ) {
        rng.reseed(seed)
        begin(velocity, pan, send, 1)
        this.hz = min(hz, sampleRate * 0.1f)
        this.attack = attack
        this.hold = hold
        releaseTime = release
        this.bright = bright
        phaseA = rng.unit()
        phaseB = rng.unit()
        detune = 1f + rng.range(0.0015f, 0.0032f)
        vibratoPhase = rng.unit()
        vibratoRate = rng.range(4.5f, 5.4f)
        time = 0f
        env = 0f
        filter.reset()
    }

    private fun envelope(t: Float): Float = when {
        t < attack -> smoothstep(0f, attack, t)
        t < attack + hold -> 1f
        else -> (1f - (t - attack - hold) / releaseTime).coerceAtLeast(0f).let { it * it }
    }

    override fun render(l: FloatArray, r: FloatArray, send: FloatArray, scratch: FloatArray) {
        time += BLOCK / sampleRate
        val target = envelope(time)
        val step = (target - env) / BLOCK
        vibratoPhase += vibratoRate * BLOCK / sampleRate
        if (vibratoPhase >= 1f) vibratoPhase -= 1f
        val depth = 0.0035f * smoothstep(0.35f, 1.4f, time)
        val f = hz * (1f + depth * sin(2f * PI.toFloat() * vibratoPhase))
        val da = f / sampleRate
        val db = da * detune
        filter.tune(min(f * (2.2f + 3.2f * bright * target), 3600f), 0.75f, sampleRate)
        for (i in 0 until BLOCK) {
            filter.process(saw(phaseA, da) + saw(phaseB, db) + 0.06f * rng.signed())
            phaseA += da
            if (phaseA >= 1f) phaseA -= 1f
            phaseB += db
            if (phaseB >= 1f) phaseB -= 1f
            scratch[i] = 0.5f * filter.low * env
            env += step
        }
        env = target
        emit(scratch, 0, l, r, send)
        if (time >= attack + hold + releaseTime) active = false
    }

    /** Saw with polynomial smoothing of its jump, which keeps aliasing low. */
    private fun saw(p: Float, dt: Float): Float {
        var y = 2f * p - 1f
        if (p < dt) {
            val t = p / dt
            y -= t + t - t * t - 1f
        } else if (p > 1f - dt) {
            val t = (p - 1f) / dt
            y -= t * t + t + t + 1f
        }
        return y
    }
}
