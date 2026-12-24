package game.lastbell.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Continuous sounds. Each adds one [BLOCK] to the stereo buses, steered by [ControlBus]. */
internal class Ambience(sampleRate: Float, seed: Int) {
    private val sea = SeaAndWind(sampleRate, seed)
    private val steam = SteamHiss(sampleRate, seed xor 0x51EA)
    private val creaks = Array(Ctl.CREAK_SLOTS) { AnchorCreak(it, sampleRate, seed + 7919 * (it + 1)) }

    fun render(c: ControlBus, l: FloatArray, r: FloatArray, send: FloatArray) {
        sea.render(c, l, r)
        steam.render(c, l, r)
        for (creak in creaks) creak.render(c, l, r, send)
    }
}

/** Slow oscillator evaluated once per block. */
private class Lfo(hz: Float, sampleRate: Float, private var phase: Float) {
    private val step = hz * BLOCK / sampleRate

    /** 0..1 */
    fun next(): Float {
        phase += step
        if (phase >= 1f) phase -= 1f
        return 0.5f + 0.5f * sin(TWO_PI * phase)
    }
}

/** Swell, foam and gusting wind, all growing as the water nears the player. */
internal class SeaAndWind(private val sampleRate: Float, seed: Int) {
    private val rngL = Rng(seed + 1)
    private val rngR = Rng(seed + 2)
    private val swellL = Svf()
    private val swellR = Svf()
    private val foamL = Svf()
    private val foamR = Svf()
    private val windL = Svf()
    private val windR = Svf()
    private val waveA = Lfo(0.093f, sampleRate, 0.1f)
    private val waveB = Lfo(0.061f, sampleRate, 0.6f)
    private val waveSide = Lfo(0.037f, sampleRate, 0.3f)
    private val gustA = Lfo(0.071f, sampleRate, 0.8f)
    private val gustB = Lfo(0.173f, sampleRate, 0.4f)
    private val near = Ramp(0.8f, sampleRate)
    private val seaGain = Ramp(0.25f, sampleRate)
    private val foamGain = Ramp(0.25f, sampleRate)
    private val windGain = Ramp(0.25f, sampleRate)

    init {
        foamL.tune(2600f, 0.7f, sampleRate)
        foamR.tune(2600f, 0.7f, sampleRate)
    }

    fun render(c: ControlBus, l: FloatArray, r: FloatArray) {
        val water = near.advance(c.get(Ctl.WATER).coerceIn(0f, 1f))
        val high = c.get(Ctl.ALTITUDE).coerceIn(0f, 1f)
        val wave = 0.6f * waveA.next() + 0.4f * waveB.next()
        val side = waveSide.next() - 0.5f
        val gust = 0.65f * gustA.next() + 0.35f * gustB.next()

        val cutoff = 260f + 420f * wave + 700f * water
        swellL.tune(cutoff * (1f + 0.15f * side), 0.75f, sampleRate)
        swellR.tune(cutoff * (1f - 0.15f * side), 0.75f, sampleRate)
        val howl = 330f + 420f * gust + 160f * water
        windL.tune(howl, 3.2f, sampleRate)
        windR.tune(howl * 1.13f, 3.2f, sampleRate)

        seaGain.begin((0.14f + 0.42f * water * water) * (0.45f + 0.55f * wave))
        foamGain.begin((0.005f + 0.05f * water * water) * wave * wave)
        windGain.begin((0.07f + 0.05f * high + 0.13f * water) * (0.25f + 0.75f * gust * gust))
        var s = seaGain.value
        var f = foamGain.value
        var w = windGain.value
        val left = 1f + 0.35f * side
        val right = 1f - 0.35f * side
        for (i in 0 until BLOCK) {
            val nl = rngL.signed()
            val nr = rngR.signed()
            swellL.process(nl)
            swellR.process(nr)
            foamL.process(nl)
            foamR.process(nr)
            // Swapped sources keep the wind from sounding glued to the waves.
            windL.process(nr)
            windR.process(nl)
            l[i] += (swellL.low * s + foamL.high * f) * left + windL.band * w
            r[i] += (swellR.low * s + foamR.high * f) * right + windR.band * w
            s += seaGain.step
            f += foamGain.step
            w += windGain.step
        }
        seaGain.end()
        foamGain.end()
        windGain.end()
    }
}

/** One hiss shared by all vents: SceneDirector sums their positions into a left and right gain. */
internal class SteamHiss(private val sampleRate: Float, seed: Int) {
    private val rng = Rng(seed)
    private val body = Svf()
    private val air = Svf()
    private val flutter = Lfo(6.3f, sampleRate, 0f)
    private val left = Ramp(0.05f, sampleRate)
    private val right = Ramp(0.05f, sampleRate)

    init { air.tune(3200f, 0.7f, sampleRate) }

    fun render(c: ControlBus, l: FloatArray, r: FloatArray) {
        val tl = c.get(Ctl.STEAM_L)
        val tr = c.get(Ctl.STEAM_R)
        if (tl + tr + left.value + right.value < 1e-4f) return
        body.tune(1150f + 260f * flutter.next(), 1.3f, sampleRate)
        left.begin(tl)
        right.begin(tr)
        var gl = left.value
        var gr = right.value
        for (i in 0 until BLOCK) {
            val n = rng.signed()
            body.process(n)
            air.process(n)
            val s = 0.55f * body.band + 0.22f * air.high
            l[i] += s * gl
            r[i] += s * gr
            gl += left.step
            gr += right.step
        }
        left.end()
        right.end()
    }
}

/**
 * Creak and rush of one anchor. Its shackle sticks and slips: a jittered train of ticks, faster
 * with speed, rings three short resonances. A low rush of air follows the fastest part.
 */
internal class AnchorCreak(private val slot: Int, private val sampleRate: Float, seed: Int) {
    private val rng = Rng(seed)
    private val air = Svf()
    private val left = Ramp(0.06f, sampleRate)
    private val right = Ramp(0.06f, sampleRate)
    private val speed = Ramp(0.05f, sampleRate)
    private val re = FloatArray(3)
    private val im = FloatArray(3)
    private val rotC = FloatArray(3)
    private val rotS = FloatArray(3)
    private val strength = floatArrayOf(0.5f, 0.38f, 0.2f)
    private var untilTick = 0f

    init {
        val hz = floatArrayOf(338f, 742f, 1385f)
        val t60 = floatArrayOf(0.13f, 0.09f, 0.05f)
        val body = 1f + 0.06f * rng.signed()
        for (i in 0..2) {
            val w = 2f * PI.toFloat() * hz[i] * body / sampleRate
            val radius = decayPerSample(t60[i], sampleRate)
            rotC[i] = radius * cos(w)
            rotS[i] = radius * sin(w)
        }
    }

    fun render(c: ControlBus, l: FloatArray, r: FloatArray, send: FloatArray) {
        val tl = c.get(Ctl.CREAK_L + slot)
        val tr = c.get(Ctl.CREAK_R + slot)
        if (tl + tr + left.value + right.value < 1e-4f) return
        val v = speed.advance(c.get(Ctl.CREAK_SPEED + slot).coerceIn(0f, 1f))
        // Loudest while the chain takes the load, quiet when the anchor hangs still at the ends.
        val creak = smoothstep(0.08f, 0.45f, v) * (1f - 0.55f * smoothstep(0.7f, 1f, v))
        val rush = 0.9f * v.pow(3)
        val meanGap = sampleRate / (16f + 46f * v)
        air.tune(190f + 420f * v, 0.9f, sampleRate)
        left.begin(tl)
        right.begin(tr)
        var gl = left.value
        var gr = right.value
        for (i in 0 until BLOCK) {
            untilTick -= 1f
            if (untilTick <= 0f) {
                untilTick += meanGap * rng.range(0.7f, 1.3f)
                val hit = creak * rng.range(0.5f, 1f)
                for (m in 0..2) re[m] += strength[m] * hit
            }
            var s = 0f
            for (m in 0..2) {
                val x = re[m] * rotC[m] - im[m] * rotS[m]
                im[m] = re[m] * rotS[m] + im[m] * rotC[m]
                re[m] = x
                s += im[m]
            }
            air.process(rng.signed())
            s = s * 0.3f + air.low * rush
            l[i] += s * gl
            r[i] += s * gr
            send[i] += s * 0.12f * (gl + gr)
            gl += left.step
            gr += right.step
        }
        left.end()
        right.end()
    }
}
