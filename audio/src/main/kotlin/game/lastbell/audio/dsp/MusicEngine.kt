package game.lastbell.audio.dsp

/** Plays the notes of a [Composer] on fixed pools of strings. */
internal class MusicEngine(private val sampleRate: Float, seed: Int) : NoteSink {
    private val rng = Rng(seed xor 0x3C6E)
    private val composer = Composer(seed, this)
    private val plucks = VoicePool(Array(12) { PluckVoice(sampleRate) })
    private val bows = VoicePool(Array(12) { BowVoice(sampleRate) })
    private val pulses = VoicePool(Array(3) { PatchVoice(sampleRate) })
    private val water = Ramp(1.6f, sampleRate)
    private val threat = Ramp(1.0f, sampleRate)
    private var mood = Mood.PLAYING
    private var untilTick = 0.8f * sampleRate

    val activeVoices: Int get() = plucks.activeCount + bows.activeCount + pulses.activeCount

    fun render(c: ControlBus, l: FloatArray, r: FloatArray, send: FloatArray) {
        val w = water.advance(c.get(Ctl.WATER).coerceIn(0f, 1f))
        val t = threat.advance(c.get(Ctl.THREAT).coerceIn(0f, 1f))
        val next = when (c.get(Ctl.MOOD).toInt()) {
            Mood.WON.ordinal -> Mood.WON
            Mood.DROWNED.ordinal -> Mood.DROWNED
            else -> Mood.PLAYING
        }
        if (next != mood) {
            mood = next
            untilTick = 0f
        }
        untilTick -= BLOCK
        if (untilTick <= 0f) untilTick += composer.advance(mood, w, t) * sampleRate
        plucks.render(l, r, send)
        bows.render(l, r, send)
        pulses.render(l, r, send)
    }

    override fun pluck(midi: Int, velocity: Float, pan: Float, seconds: Float, bright: Float) {
        plucks.claim(1)
            ?.start(midiToHz(midi.toFloat()), velocity, pan, seconds, bright, 0.35f, rng.nextInt())
    }

    override fun bow(midi: Int, velocity: Float, pan: Float, attack: Float, hold: Float, release: Float) {
        bows.claim(1)
            ?.start(midiToHz(midi.toFloat()), velocity, pan, attack, hold, release, 0.8f, 0.4f, rng.nextInt())
    }

    override fun pulse(velocity: Float) {
        pulses.claim(1)?.start(Bank.pulse, velocity, 0f, 1f, 0, rng.nextInt())
    }

    override fun hush() {
        bows.releaseAll((1.2f * sampleRate).toInt())
        plucks.releaseAll((2f * sampleRate).toInt())
    }
}
