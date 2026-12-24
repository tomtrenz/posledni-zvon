package game.lastbell.audio.dsp

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** One slot of a [VoicePool]. Subclasses fill a mono scratch buffer and pass it to [emit]. */
internal abstract class PooledVoice {
    var active = false
        protected set
    var priority = 1
        protected set

    /** Recent peak, used to pick a voice to steal. */
    var level = 0f
        protected set
    var lastL = 0f
        private set
    var lastR = 0f
        private set

    private var gainL = 0f
    private var gainR = 0f
    private var gainSend = 0f
    private var fade = 1f
    private var fadeStep = 0f

    abstract fun render(l: FloatArray, r: FloatArray, send: FloatArray, scratch: FloatArray)

    protected fun begin(gain: Float, pan: Float, send: Float, priority: Int) {
        gainL = gain * panLeft(pan)
        gainR = gain * panRight(pan)
        gainSend = gain * send
        this.priority = priority
        fade = 1f
        fadeStep = 0f
        lastL = 0f
        lastR = 0f
        level = 1f
        active = true
    }

    /** Fades out over [frames] and then ends. */
    open fun release(frames: Int) { if (active && fadeStep == 0f) fadeStep = -1f / max(1, frames) }

    protected fun emit(
        scratch: FloatArray, from: Int, l: FloatArray, r: FloatArray, send: FloatArray,
    ) {
        var peak = 0f
        var f = fade
        var s = 0f
        for (i in from until BLOCK) {
            s = scratch[i] * f
            f += fadeStep
            if (f < 0f) f = 0f
            val a = abs(s)
            if (a > peak) peak = a
            l[i] += s * gainL
            r[i] += s * gainR
            send[i] += s * gainSend
        }
        fade = f
        lastL = s * gainL
        lastR = s * gainR
        level = peak * max(gainL, gainR)
        if (f <= 0f) active = false
    }
}

/**
 * Fixed set of voices. When all are busy the least important, quietest one is replaced and
 * its last output value is faded out separately, so stealing does not click.
 */
internal class VoicePool<V : PooledVoice>(private val voices: Array<V>) {
    private var residueL = 0f
    private var residueR = 0f
    private val scratch = FloatArray(BLOCK)

    val activeCount: Int
        get() {
            var n = 0
            for (v in voices) if (v.active) n++
            return n
        }

    /** A voice ready to be started, or null when every voice outranks [priority]. */
    fun claim(priority: Int): V? {
        var best: V? = null
        for (v in voices) {
            if (!v.active) return v
            if (v.priority > priority) continue
            val b = best
            if (b == null || v.priority < b.priority ||
                (v.priority == b.priority && v.level < b.level)
            ) best = v
        }
        if (best != null) {
            residueL += best.lastL
            residueR += best.lastR
        }
        return best
    }

    fun render(l: FloatArray, r: FloatArray, send: FloatArray) {
        for (v in voices) if (v.active) v.render(l, r, send, scratch)
        if (abs(residueL) + abs(residueR) > 1e-5f) {
            for (i in 0 until BLOCK) {
                l[i] += residueL
                r[i] += residueR
                residueL *= 0.985f
                residueR *= 0.985f
            }
        } else {
            residueL = 0f
            residueR = 0f
        }
    }

    fun releaseAll(frames: Int) { for (v in voices) v.release(frames) }
}

/** A burst, or a scatter of bursts, of filtered noise whose cutoff moves [from] -> [to] Hz. */
internal class NoiseSpec(
    val amp: Float,
    val from: Float,
    val to: Float = from,
    val sweep: Float = 0.1f,
    val q: Float = 0.8f,
    /** 0 = band-pass, 1 = low-pass. */
    val lowpass: Float = 0f,
    val attack: Float = 0.001f,
    val decay: Float = 0.1f,
    val bursts: Int = 1,
    /** Seconds over which the extra bursts are scattered. */
    val span: Float = 0f,
)

/** Immutable description of a struck or blown sound: decaying partials plus optional noise. */
internal class Patch(
    val freqs: FloatArray = FloatArray(0),
    val amps: FloatArray = FloatArray(0),
    /** Seconds for each partial to fall by 60 dB. */
    val decays: FloatArray = FloatArray(0),
    /** Random detuning of each partial, as a fraction. */
    val detune: Float = 0f,
    /** Pitch starts at this ratio and settles to 1 with time constant [glideTime]. */
    val glideFrom: Float = 1f,
    val glideTime: Float = 0.03f,
    val attack: Float = 0.0006f,
    val noise: NoiseSpec? = null,
    val gain: Float = 1f,
    val send: Float = 0.15f,
    val pitchVar: Float = 0.05f,
    val gainVar: Float = 0.15f,
    val priority: Int = 1,
) {
    init {
        require(freqs.size == amps.size && freqs.size == decays.size)
        require(freqs.size <= PatchVoice.MAX_PARTIALS)
    }
}

/** Plays a [Patch]. Partials are decaying complex rotations, so no sine is computed per sample. */
internal class PatchVoice(private val sampleRate: Float) : PooledVoice() {
    private val rng = Rng(1)
    private val svf = Svf()
    private val re = FloatArray(MAX_PARTIALS)
    private val im = FloatArray(MAX_PARTIALS)
    private val rotC = FloatArray(MAX_PARTIALS)
    private val rotS = FloatArray(MAX_PARTIALS)
    private val omega = FloatArray(MAX_PARTIALS)
    private val radius = FloatArray(MAX_PARTIALS)
    private var partials = 0

    private var delay = 0
    private var age = 0f
    private var attackGain = 0f
    private var attackStep = 1f
    private var glide = 1f
    private var glideTime = 0.03f

    private var noise: NoiseSpec? = null
    private var pitch = 1f
    private var env = 0f
    private var envPeak = 0f
    private var envAttack = 0f
    private var envDecay = 0f
    private var rising = false
    private var burstsLeft = 0
    private var nextBurst = 0

    fun start(p: Patch, gain: Float, pan: Float, pitch: Float, delayFrames: Int, seed: Int) {
        rng.reseed(seed)
        val tune = pitch * (1f + p.pitchVar * rng.signed())
        begin(p.gain * gain * (1f + p.gainVar * rng.signed()), pan, p.send, p.priority)
        this.pitch = tune
        delay = delayFrames
        age = 0f
        attackGain = 0f
        attackStep = 1f / max(1f, p.attack * sampleRate)
        glide = p.glideFrom
        glideTime = p.glideTime
        partials = 0
        for (i in p.freqs.indices) {
            val w = TWO_PI * p.freqs[i] * tune * (1f + p.detune * rng.signed()) / sampleRate
            if (w * max(1f, glide) > NYQUIST_GUARD) continue
            val n = partials++
            omega[n] = w
            radius[n] = decayPerSample(p.decays[i], sampleRate)
            // Starts at a zero crossing with a random polarity: no step, and a lower peak.
            re[n] = if (rng.chance(0.5f)) p.amps[i] else -p.amps[i]
            im[n] = 0f
        }
        tunePartials(glide)

        noise = p.noise
        svf.reset()
        env = 0f
        burstsLeft = 0
        p.noise?.let {
            envAttack = 1f / max(1f, it.attack * sampleRate)
            envDecay = decayPerSample(it.decay, sampleRate)
            envPeak = 1f
            rising = true
            burstsLeft = it.bursts - 1
            nextBurst = burstGap(it)
        }
    }

    /** A voice that has not sounded yet is simply cancelled. */
    override fun release(frames: Int) { if (delay > 0) active = false else super.release(frames) }

    private fun burstGap(n: NoiseSpec): Int =
        if (n.bursts <= 1) 0
        else (n.span * sampleRate / (n.bursts - 1) * rng.range(0.3f, 1.7f)).toInt()

    private fun tunePartials(ratio: Float) {
        for (i in 0 until partials) {
            rotC[i] = radius[i] * cos(omega[i] * ratio)
            rotS[i] = radius[i] * sin(omega[i] * ratio)
        }
    }

    override fun render(l: FloatArray, r: FloatArray, send: FloatArray, scratch: FloatArray) {
        if (delay >= BLOCK) { delay -= BLOCK; return }
        val from = delay
        delay = 0
        for (i in 0 until BLOCK) scratch[i] = 0f

        if (glide != 1f) {
            var ratio = 1f + (glide - 1f) * exp(-age / glideTime)
            if (abs(ratio - 1f) < 0.002f) { ratio = 1f; glide = 1f }
            tunePartials(ratio)
        }
        var alive = false
        for (p in 0 until partials) {
            var x = re[p]
            var y = im[p]
            if (x * x + y * y < SILENCE) continue
            alive = true
            val c = rotC[p]
            val s = rotS[p]
            for (i in from until BLOCK) {
                val nx = x * c - y * s
                y = x * s + y * c
                x = nx
                scratch[i] += y
            }
            re[p] = x
            im[p] = y
        }
        val n = noise
        if (n != null) {
            if (rising || env > 1e-4f || burstsLeft > 0) {
                alive = true
                renderNoise(n, scratch, from)
            }
        }
        if (attackGain < 1f) {
            for (i in from until BLOCK) {
                scratch[i] *= attackGain
                attackGain = (attackGain + attackStep).coerceAtMost(1f)
            }
        }
        age += (BLOCK - from) / sampleRate
        if (age > MAX_SECONDS) super.release(4096)
        emit(scratch, from, l, r, send)
        if (!alive) active = false
    }

    private fun renderNoise(n: NoiseSpec, scratch: FloatArray, from: Int) {
        val t = (age / n.sweep).coerceAtMost(1f)
        svf.tune(n.from * (n.to / n.from).pow(t) * pitch, n.q, sampleRate)
        val lp = n.lowpass
        val bp = 1f - lp
        for (i in from until BLOCK) {
            if (burstsLeft > 0 && --nextBurst <= 0) {
                burstsLeft--
                nextBurst = burstGap(n)
                envPeak = max(env, rng.range(0.35f, 1f))
                rising = true
            }
            if (rising) {
                env += envAttack
                if (env >= envPeak) { env = envPeak; rising = false }
            } else {
                env *= envDecay
            }
            svf.process(rng.signed())
            scratch[i] += (svf.band * bp + svf.low * lp) * env * n.amp
        }
    }

    companion object {
        const val MAX_PARTIALS = 16
        const val MAX_SECONDS = 36f
        private const val SILENCE = 1e-9f
        private const val NYQUIST_GUARD = 2.8f
    }
}
