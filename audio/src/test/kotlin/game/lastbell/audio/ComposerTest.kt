package game.lastbell.audio

import game.lastbell.audio.dsp.Composer
import game.lastbell.audio.dsp.Mood
import game.lastbell.audio.dsp.NoteSink
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ComposerTest {
    private class Recorder : NoteSink {
        val notes = mutableListOf<Int>()
        val log = StringBuilder()
        var count = 0
        override fun pluck(midi: Int, velocity: Float, pan: Float, seconds: Float, bright: Float) {
            notes += midi
            count++
            log.append("p$midi,$velocity;")
        }
        override fun bow(midi: Int, velocity: Float, pan: Float, attack: Float, hold: Float, release: Float) {
            assertTrue(attack > 0f && hold > 0f && release > 0f)
            notes += midi
            count++
            log.append("b$midi;")
        }
        override fun pulse(velocity: Float) {
            count++
            log.append("x;")
        }
        override fun hush() { log.append("h;") }
    }

    private fun play(seed: Int, water: Float, threat: Float) = Recorder().also { sink ->
        val composer = Composer(seed, sink)
        repeat(480) { assertTrue(composer.advance(Mood.PLAYING, water, threat) in 0.2f..0.7f) }
    }

    @Test
    fun `notes stay in the scale and in range`() {
        // D minor with both B flat and B natural.
        val allowed = setOf(2, 4, 5, 7, 9, 10, 11, 0)
        for (seed in 0..20) for (note in play(seed, 1f, 0.7f).notes) {
            assertTrue(note % 12 in allowed && note in 36..90, "note $note")
        }
    }

    @Test
    fun `danger adds layers`() {
        for (seed in 0..20) {
            val calm = play(seed, 0f, 0f).count
            assertTrue(calm in 60..480, "calm music should be sparse: $calm notes in 480 ticks")
            assertTrue(play(seed, 1f, 0f).count > calm * 1.5f)
            assertTrue(play(seed, 0f, 1f).count > calm * 1.2f)
        }
    }

    @Test
    fun `win resolves to a major chord`() {
        for (seed in 0..20) {
            val sink = Recorder()
            val composer = Composer(seed, sink)
            repeat(50) { composer.advance(Mood.PLAYING, 1f, 1f) }
            sink.notes.clear()
            repeat(300) { composer.advance(Mood.WON, 1f, 1f) }
            // D, F sharp, G, A, B and nothing from the minor side.
            assertTrue(sink.notes.all { it % 12 in setOf(2, 6, 7, 9, 11) }, "${sink.notes}")
            assertTrue(sink.notes.any { it % 12 == 6 })
        }
    }

    @Test
    fun `seed decides the piece`() {
        assertEquals(play(4, 0.3f, 0.3f).log.toString(), play(4, 0.3f, 0.3f).log.toString())
        assertNotEquals(play(4, 0.3f, 0.3f).log.toString(), play(5, 0.3f, 0.3f).log.toString())
    }
}
