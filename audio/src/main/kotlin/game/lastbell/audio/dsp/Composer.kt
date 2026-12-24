package game.lastbell.audio.dsp

/** What the story is doing. The order is part of the [Ctl.MOOD] protocol. */
internal enum class Mood { PLAYING, DROWNED, WON }

/** Receives notes from [Composer]. Pitches are MIDI numbers, times are seconds. */
internal interface NoteSink {
    fun pluck(midi: Int, velocity: Float, pan: Float, seconds: Float, bright: Float)
    fun bow(midi: Int, velocity: Float, pan: Float, attack: Float, hold: Float, release: Float)
    fun pulse(velocity: Float)

    /** Lets the sustained notes die away before a new section. */
    fun hush()
}

/**
 * Writes the score as it plays, one eighth note of a slow 6/8 at a time. Harmony wanders over a
 * weighted graph of chords around D minor. A small random motif returns, moved and thinned, so
 * the music has memory without a fixed tune. Danger adds layers; winning leads through G major
 * to D major, where the last bell's partials belong.
 */
internal class Composer(seed: Int, private val sink: NoteSink) {
    private val rng = Rng(seed)
    private var mood = Mood.PLAYING
    private var tick = 0
    private var chord = 0
    private val motifTick = IntArray(MOTIF_MAX)
    private val motifStep = IntArray(MOTIF_MAX)
    private var motifSize = 0
    private var anchor = 5
    private var resting = true
    private var side = 0.3f

    /** Plays the current eighth note and returns the seconds until the next one. */
    fun advance(mood: Mood, water: Float, threat: Float): Float {
        if (mood != this.mood) enter(mood)
        val length = when (mood) {
            Mood.PLAYING -> 0.43f - 0.10f * maxOf(water, threat)
            Mood.DROWNED -> 0.5f
            Mood.WON -> 0.44f
        }
        when (mood) {
            Mood.PLAYING -> {
                if (tick % CHORD_TICKS == 0) changeChord(length)
                accompany()
                melody(water, threat)
                waterLayer(water)
                threatLayer(threat)
            }
            Mood.DROWNED -> if (tick % 24 == 0) {
                sink.bow(38, 0.16f, -0.2f, 1.5f, 7f, 3f)
                sink.bow(45, 0.10f, 0.2f, 2f, 6.5f, 3f)
            }
            Mood.WON -> resolve(length)
        }
        tick++
        return length * rng.range(0.985f, 1.015f)
    }

    private fun enter(next: Mood) {
        sink.hush()
        mood = next
        tick = 0
        chord = 0
        motifSize = 0
        resting = false
    }

    private fun changeChord(length: Float) {
        if (tick > 0) {
            var pick = rng.below(16)
            val row = NEXT_CHORD[chord]
            for (i in row.indices) {
                pick -= row[i]
                if (pick < 0) { chord = i; break }
            }
        }
        val span = CHORD_TICKS * length
        val root = 38 + ROOT[chord]
        sink.bow(root, 0.15f, -0.25f, 1.1f, span - 1.1f, 1.8f)
        sink.bow(root + 7, 0.09f, 0.25f, 1.6f, span - 1.6f, 1.8f)
        if (rng.chance(0.45f)) {
            sink.bow(62 + tone(rng.below(3)), 0.07f, rng.range(-0.5f, 0.5f), 1.9f, span * 0.35f, 2.4f)
        }
    }

    /** Sparse low plucks that rock like a moored boat. */
    private fun accompany() {
        val root = 50 + ROOT[chord]
        when (tick % 6) {
            0 -> if (rng.chance(0.8f)) sink.pluck(root, vary(0.24f), -0.2f, 4f, 0.35f)
            3 -> if (rng.chance(0.4f)) sink.pluck(root + 7, vary(0.15f), 0.1f, 3f, 0.35f)
            4 -> if (rng.chance(0.25f)) sink.pluck(root + 12, vary(0.12f), 0.25f, 3f, 0.4f)
        }
    }

    private fun melody(water: Float, threat: Float) {
        val t = tick % PHRASE_TICKS
        if (t == 0) {
            resting = tick == 0 || (!resting && rng.chance(0.45f))
            if (motifSize == 0 || rng.chance(0.35f)) inventMotif()
            anchor = (anchor + rng.below(5) - 2).coerceIn(2, 8)
            side = -side
        }
        // A fight leaves the melody less room.
        if (resting || threat > 0.75f) return
        for (i in 0 until motifSize) {
            if (motifTick[i] != t || rng.chance(0.12f)) continue
            var midi = scaleNote((anchor + motifStep[i]).coerceIn(0, 12))
            if (t % 3 == 0) midi = nearestChordTone(midi)
            sink.pluck(midi, vary(0.27f + 0.05f * water), side, 4.5f, 0.55f)
        }
    }

    private fun inventMotif() {
        motifSize = 0
        var t = rng.below(3)
        var step = 0
        while (t < PHRASE_TICKS - 3 && motifSize < MOTIF_MAX) {
            motifTick[motifSize] = t
            motifStep[motifSize] = step
            motifSize++
            t += GAPS[rng.below(GAPS.size)]
            step = (step + LEAPS[rng.below(LEAPS.size)]).coerceIn(-4, 5)
        }
    }

    private fun waterLayer(water: Float) {
        if (water < 0.2f) return
        val t = tick % 6
        if (t == 0) sink.pulse(0.55f * water)
        if (t == 3) sink.pulse(0.34f * water)
        if (water > 0.5f) {
            val note = 50 + ROOT[chord] + if (t % 2 == 0) 0 else 7
            sink.bow(note, 0.13f * water, if (t % 2 == 0) -0.4f else 0.4f, 0.05f, 0.1f, 0.22f)
        }
        if (water > 0.8f && t == 0) sink.bow(74 + tone(1), 0.06f, 0f, 0.8f, 0.6f, 1.2f)
    }

    private fun threatLayer(threat: Float) {
        if (threat < 0.2f) return
        val root = 38 + ROOT[chord]
        when (tick % 6) {
            0 -> {
                sink.pluck(root, vary(0.42f * threat), -0.1f, 1.1f, 0.7f)
                if (threat > 0.6f) sink.bow(root, 0.24f * threat, 0f, 0.04f, 0.18f, 0.5f)
            }
            2 -> sink.pluck(root + 12, vary(0.27f * threat), 0.2f, 0.7f, 0.7f)
            3 -> sink.pluck(root, vary(0.34f * threat), -0.1f, 0.9f, 0.7f)
            5 -> sink.pluck(root + 7, vary(0.3f * threat), 0.2f, 0.7f, 0.7f)
        }
        if (threat > 0.6f && tick % 6 == 3) sink.pulse(0.4f * threat)
    }

    private fun resolve(length: Float) {
        when {
            tick == 0 -> warmChord(43, 47, 12 * length)
            tick == 12 -> warmChord(38, 42, 24 * length)
            tick in 13..20 -> sink.pluck(ARPEGGIO[tick - 13], vary(0.3f), (tick - 17) * 0.12f, 5f, 0.5f)
            tick >= 36 -> {
                val t = (tick - 36) % 48
                if (t == 0) warmChord(43, 47, 24 * length)
                if (t == 24) warmChord(38, 42, 24 * length)
                // Only notes shared with, or gentle against, both chords.
                if (t % 3 == 0 && rng.chance(0.4f)) {
                    sink.pluck(WARM[rng.below(WARM.size)], vary(0.2f), rng.range(-0.5f, 0.5f), 5f, 0.45f)
                }
            }
        }
    }

    /** Root, fifth, third and octave spread wide; [third] is given an octave below where it sounds. */
    private fun warmChord(root: Int, third: Int, span: Float) {
        sink.bow(root, 0.17f, -0.2f, 0.9f, span - 0.9f, 2.5f)
        sink.bow(root + 7, 0.12f, 0.2f, 1.1f, span - 1.1f, 2.5f)
        sink.bow(third + 12, 0.11f, -0.45f, 1.3f, span - 1.3f, 2.5f)
        sink.bow(root + 24, 0.08f, 0.45f, 1.6f, span - 1.6f, 2.5f)
    }

    private fun vary(v: Float): Float = v * rng.range(0.82f, 1.12f)
    private fun tone(i: Int): Int = (ROOT[chord] + THIRDS[chord * 3 + i]) % 12

    private fun nearestChordTone(midi: Int): Int {
        for (d in 0..4) {
            if (isChordTone(midi - d)) return midi - d
            if (isChordTone(midi + d)) return midi + d
        }
        return midi
    }

    private fun isChordTone(midi: Int): Boolean {
        val pc = (midi - 38) % 12
        return pc == tone(0) || pc == tone(1) || pc == tone(2)
    }

    private fun scaleNote(degree: Int): Int = 62 + 12 * (degree / SCALE.size) + SCALE[degree % SCALE.size]

    private companion object {
        const val CHORD_TICKS = 12
        const val PHRASE_TICKS = 24
        const val MOTIF_MAX = 7
        val SCALE = intArrayOf(0, 2, 3, 5, 7, 10)

        // Dm, F, Gm, Am, Bb, C and G major, as semitones above D.
        val ROOT = intArrayOf(0, 3, 5, 7, 8, 10, 5)
        val THIRDS = intArrayOf(0, 3, 7, 0, 4, 7, 0, 3, 7, 0, 3, 7, 0, 4, 7, 0, 4, 7, 0, 4, 7)

        // Each row sums to 16.
        val NEXT_CHORD = arrayOf(
            intArrayOf(1, 3, 3, 2, 4, 1, 2),
            intArrayOf(4, 0, 2, 2, 3, 4, 1),
            intArrayOf(6, 2, 0, 4, 1, 3, 0),
            intArrayOf(6, 2, 3, 0, 4, 0, 1),
            intArrayOf(3, 4, 4, 2, 0, 3, 0),
            intArrayOf(5, 4, 0, 4, 2, 0, 1),
            intArrayOf(8, 2, 0, 4, 0, 2, 0),
        )
        val GAPS = intArrayOf(1, 2, 3, 3, 4, 5, 6)
        val LEAPS = intArrayOf(-3, -2, -1, -1, 1, 1, 2, 4)
        val ARPEGGIO = intArrayOf(50, 57, 62, 66, 69, 74, 78, 81)
        val WARM = intArrayOf(62, 66, 69, 71, 74, 78, 81)
    }
}
