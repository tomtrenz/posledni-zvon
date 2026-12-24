package game.lastbell.audio

import game.lastbell.audio.dsp.BLOCK
import game.lastbell.audio.dsp.BowVoice
import game.lastbell.audio.dsp.CommandQueue
import game.lastbell.audio.dsp.ControlBus
import game.lastbell.audio.dsp.Ctl
import game.lastbell.audio.dsp.Limiter
import game.lastbell.audio.dsp.Mood
import game.lastbell.audio.dsp.PluckVoice
import game.lastbell.audio.dsp.PooledVoice
import game.lastbell.audio.dsp.Sfx
import game.lastbell.audio.dsp.SynthEngine
import game.lastbell.audio.dsp.VoicePool
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

class DspTest {
    private val rate = 48_000

    private fun SynthEngine.seconds(s: Float): FloatArray {
        val frames = (s * rate).toInt()
        return FloatArray(frames * 2).also { render(it, frames) }
    }

    private fun rms(a: FloatArray): Float {
        var sum = 0.0
        for (x in a) sum += x * x
        return sqrt(sum / a.size).toFloat()
    }

    private fun assertClean(a: FloatArray, what: String) {
        var sum = 0.0
        for (x in a) {
            if (!x.isFinite() || abs(x) > Limiter.CEILING) throw AssertionError("$what: sample $x")
            sum += x
        }
        assertTrue(abs(sum / a.size) < 0.003, "$what: DC offset ${sum / a.size}")
    }

    /** Music off and the ambience as quiet as it gets. */
    private fun effectsOnly(seed: Int = 5) = SynthEngine(rate, seed).apply { controls.set(Ctl.MUSIC, 0f) }

    @Test
    fun `every effect is audible, clean and ends`() {
        val quiet = effectsOnly().apply { seconds(0.5f) }.seconds(1f)
        for (sfx in Sfx.all) {
            // Past the fade-in, which would swallow a short sound.
            val engine = effectsOnly().apply { seconds(0.5f) }
            engine.commands.play(sfx)
            val start = engine.seconds(1f)
            assertClean(start, sfx.name)
            // The ambience has its own generators, so subtracting it leaves the effect.
            val alone = FloatArray(start.size) { start[it] - quiet[it] }
            assertTrue(alone.maxOf { abs(it) } > 0.03f, "${sfx.name} is inaudible")
            engine.seconds(if (sfx == Sfx.BELL) 47f else 6f)
            assertEquals(0, engine.activeEffects, "${sfx.name} never ends")
        }
    }

    @Test
    fun `bell rings long`() {
        val engine = effectsOnly()
        engine.commands.play(Sfx.BELL)
        engine.seconds(14f)
        val late = engine.seconds(1f)
        val quiet = effectsOnly().apply { seconds(14f) }.seconds(1f)
        assertTrue(rms(FloatArray(late.size) { late[it] - quiet[it] }) > 0.01f)
    }

    @Test
    fun `worst case mix stays inside the ceiling`() {
        val engine = SynthEngine(rate, 9)
        engine.controls.set(Ctl.MUSIC, 1f)
        engine.controls.set(Ctl.WATER, 1f)
        engine.controls.set(Ctl.THREAT, 1f)
        engine.controls.set(Ctl.STEAM_L, 1f)
        engine.controls.set(Ctl.STEAM_R, 1f)
        for (s in 0 until Ctl.CREAK_SLOTS) {
            engine.controls.set(Ctl.CREAK_L + s, 1f)
            engine.controls.set(Ctl.CREAK_R + s, 1f)
            engine.controls.set(Ctl.CREAK_SPEED + s, 0.6f)
        }
        repeat(40) {
            for (sfx in Sfx.all) engine.commands.play(sfx, 2f, if (it % 2 == 0) -1f else 1f)
            assertClean(engine.seconds(0.25f), "flood")
        }
    }

    @Test
    fun `score is clean in every mood`() {
        for (mood in Mood.entries) for (danger in 0..2) {
            val engine = SynthEngine(rate, 100 + danger)
            engine.controls.set(Ctl.MOOD, mood.ordinal.toFloat())
            engine.controls.set(Ctl.WATER, danger / 2f)
            engine.controls.set(Ctl.THREAT, danger / 2f)
            assertClean(engine.seconds(20f), "$mood $danger")
            assertTrue(engine.activeMusicVoices > 0)
        }
    }

    @Test
    fun `same seed gives the same output and chunk size does not matter`() {
        fun run(seed: Int, chunk: Int): FloatArray {
            val engine = SynthEngine(rate, seed)
            engine.commands.play(Sfx.PLANK_CRACK)
            engine.controls.set(Ctl.WATER, 0.7f)
            val total = 96_000
            val out = FloatArray(total * 2)
            val part = FloatArray(chunk * 2)
            var at = 0
            while (at < total) {
                val n = minOf(chunk, total - at)
                engine.render(part, n)
                part.copyInto(out, at * 2, 0, n * 2)
                at += n
            }
            return out
        }
        val first = run(77, 192)
        assertArrayEquals(first, run(77, 192))
        assertArrayEquals(first, run(77, 1001))
        assertFalse(first.contentEquals(run(78, 192)))
    }

    @Test
    fun `strings are in tune and end`() {
        for (hz in floatArrayOf(73.42f, 146.83f, 293.66f, 587.33f, 1046.5f)) {
            val pluck = PluckVoice(rate.toFloat())
            pluck.start(hz, 0.5f, 0f, 2f, 0.5f, 0f, 3)
            assertEquals(1f, measuredHz(pluck, hz) / hz, 0.006f, "pluck $hz")
            val bow = BowVoice(rate.toFloat())
            bow.start(hz, 0.5f, 0f, 0.05f, 1f, 0.2f, 1f, 0f, 3)
            assertEquals(1f, measuredHz(bow, hz) / hz, 0.006f, "bow $hz")
        }
        val pool = VoicePool(arrayOf(PluckVoice(rate.toFloat())))
        pool.claim(1)!!.start(200f, 0.5f, 0f, 0.5f, 0.5f, 0f, 3)
        val bus = FloatArray(BLOCK)
        repeat(rate / BLOCK) { pool.render(bus, FloatArray(BLOCK), FloatArray(BLOCK)) }
        assertEquals(0, pool.activeCount)
    }

    /** Pitch by autocorrelation around the expected period, refined with a parabola. */
    private fun measuredHz(voice: PooledVoice, expected: Float): Float {
        val blocks = 300
        val signal = FloatArray(blocks * BLOCK)
        val l = FloatArray(BLOCK)
        for (b in 0 until blocks) {
            l.fill(0f)
            voice.render(l, FloatArray(BLOCK), FloatArray(BLOCK), FloatArray(BLOCK))
            l.copyInto(signal, b * BLOCK)
        }
        fun match(lag: Int): Double {
            var s = 0.0
            for (i in 6000 until signal.size - 1000) s += signal[i] * signal[i - lag]
            return s
        }
        val period = (rate / expected).toInt()
        val best = (period * 9 / 10..period * 11 / 10 + 1).maxBy { match(it) }
        val a = match(best - 1)
        val b = match(best)
        val c = match(best + 1)
        return (rate / (best + 0.5 * (a - c) / (a - 2 * b + c))).toFloat()
    }

    @Test
    fun `stealing a voice does not click`() {
        fun largestStep(notes: Int): Float {
            val pool = VoicePool(arrayOf(BowVoice(rate.toFloat())))
            var previous = 0f
            var largest = 0f
            repeat(3000) { block ->
                if (block % (3000 / notes) == 0) {
                    pool.claim(1)!!.start(110f, 0.5f, 0f, 0.1f, 9f, 1f, 0.5f, 0f, block)
                }
                val l = FloatArray(BLOCK)
                pool.render(l, FloatArray(BLOCK), FloatArray(BLOCK))
                for (x in l) {
                    largest = maxOf(largest, abs(x - previous))
                    previous = x
                }
            }
            return largest
        }
        assertTrue(largestStep(50) < 1.5f * largestStep(1))
    }

    @Test
    fun `fade reaches exact silence and returns`() {
        val engine = SynthEngine(rate, 1)
        engine.controls.set(Ctl.WATER, 1f)
        engine.seconds(1f)
        engine.fadeTo(0f)
        engine.seconds(0.1f)
        assertTrue(engine.faded)
        assertEquals(0f, rms(engine.seconds(0.1f)))
        engine.fadeTo(1f)
        engine.seconds(0.1f)
        assertTrue(rms(engine.seconds(0.2f)) > 0.001f)
    }

    @Test
    fun `volumes are separate`() {
        val engine = SynthEngine(rate, 1)
        engine.controls.set(Ctl.EFFECTS, 0f)
        engine.controls.set(Ctl.MUSIC, 0f)
        engine.commands.play(Sfx.HIT_BRASS)
        engine.seconds(6f)
        assertTrue(rms(engine.seconds(1f)) < 1e-4f)
        engine.controls.set(Ctl.MUSIC, 1f)
        assertTrue(rms(engine.seconds(6f)) > 1e-3f)
    }

    @Test
    fun `restart cancels the pending tolls`() {
        val engine = effectsOnly()
        engine.commands.play(Sfx.BELL)
        engine.seconds(1f)
        engine.commands.fadeEffects()
        engine.seconds(0.5f)
        assertEquals(0, engine.activeEffects)
    }

    @Test
    fun `bad numbers never reach the mixer`() {
        val controls = ControlBus()
        controls.set(Ctl.WATER, 0.5f)
        controls.set(Ctl.WATER, Float.NaN)
        assertEquals(0.5f, controls.get(Ctl.WATER))
        val queue = CommandQueue(4)
        assertFalse(queue.play(Sfx.JUMP, Float.NaN))
        repeat(4) { assertTrue(queue.play(Sfx.JUMP)) }
        assertFalse(queue.play(Sfx.JUMP), "a full queue drops instead of blocking")
        repeat(4) { assertTrue(queue.poll()) }
        assertFalse(queue.poll())
    }
}
