package game.lastbell.audio.dsp

/**
 * The whole mixer: effects, ambience, music, reverb and limiter. [render] belongs to the audio
 * thread and neither allocates nor locks; other threads talk to it through [controls] and
 * [commands]. Output depends only on the seed, the controls and the commands.
 */
internal class SynthEngine(sampleRate: Int, seed: Int) {
    val controls = ControlBus()
    val commands = CommandQueue()

    private val rate = sampleRate.toFloat()
    private val rng = Rng(seed)
    private val effects = VoicePool(Array(EFFECT_VOICES) { PatchVoice(rate) })
    private val ambience = Ambience(rate, seed xor 0x0CEA)
    private val music = MusicEngine(rate, seed xor 0x5C0E)
    private val reverb = Reverb(rate)
    private val muffler = Muffler(rate)
    private val limiter = Limiter(rate)
    private val masterGain = Ramp(0.05f, rate)
    private val musicGain = Ramp(0.05f, rate)
    private val effectsGain = Ramp(0.05f, rate)

    private val left = FloatArray(BLOCK)
    private val right = FloatArray(BLOCK)
    private val send = FloatArray(BLOCK)
    private val musicL = FloatArray(BLOCK)
    private val musicR = FloatArray(BLOCK)
    private val musicSend = FloatArray(BLOCK)
    private var taken = BLOCK

    private var fade = 0f
    private var fadeTarget = 1f
    private val fadeStep = 1f / (0.03f * rate)

    val activeEffects: Int get() = effects.activeCount
    val activeMusicVoices: Int get() = music.activeVoices

    /** True once a fade requested with [fadeTo] 0 has finished. Audio thread only. */
    val faded: Boolean get() = fade == 0f && fadeTarget == 0f

    /** Short fade used around pauses. Audio thread only. */
    fun fadeTo(target: Float) { fadeTarget = target }

    /** Writes [frames] interleaved stereo frames; any size gives the same stream. */
    fun render(out: FloatArray, frames: Int) {
        var done = 0
        while (done < frames) {
            if (taken == BLOCK) {
                renderBlock()
                taken = 0
            }
            val n = minOf(BLOCK - taken, frames - done)
            for (i in 0 until n) {
                out[2 * (done + i)] = left[taken + i]
                out[2 * (done + i) + 1] = right[taken + i]
            }
            taken += n
            done += n
        }
    }

    private fun renderBlock() {
        while (commands.poll()) startEffect()
        for (i in 0 until BLOCK) {
            left[i] = 0f
            right[i] = 0f
            send[i] = 0f
            musicL[i] = 0f
            musicR[i] = 0f
            musicSend[i] = 0f
        }
        effects.render(left, right, send)
        ambience.render(controls, left, right, send)
        music.render(controls, musicL, musicR, musicSend)

        effectsGain.begin(controls.get(Ctl.EFFECTS).coerceIn(0f, 1f))
        musicGain.begin(controls.get(Ctl.MUSIC).coerceIn(0f, 1f))
        var e = effectsGain.value
        var m = musicGain.value
        for (i in 0 until BLOCK) {
            left[i] = left[i] * e + musicL[i] * m
            right[i] = right[i] * e + musicR[i] * m
            send[i] = send[i] * e + musicSend[i] * m
            e += effectsGain.step
            m += musicGain.step
        }
        effectsGain.end()
        musicGain.end()

        reverb.render(send, left, right)
        val drowned = controls.get(Ctl.MOOD).toInt() == Mood.DROWNED.ordinal
        muffler.process(if (drowned) 0.9f else 0f, left, right)

        masterGain.begin(controls.get(Ctl.MASTER).coerceIn(0f, 1f))
        var g = masterGain.value
        for (i in 0 until BLOCK) {
            left[i] *= g
            right[i] *= g
            g += masterGain.step
        }
        masterGain.end()
        limiter.process(left, right)
        applyFade()
    }

    /** After the limiter, so a finished fade is exact silence. */
    private fun applyFade() {
        if (fade == 1f && fadeTarget == 1f) return
        for (i in 0 until BLOCK) {
            fade = if (fade < fadeTarget) minOf(fadeTarget, fade + fadeStep) else maxOf(fadeTarget, fade - fadeStep)
            left[i] *= fade
            right[i] *= fade
        }
    }

    private fun startEffect() {
        if (commands.id == CommandQueue.FADE_EFFECTS) {
            effects.releaseAll((0.25f * rate).toInt())
            return
        }
        for (layer in Sfx.all[commands.id].layers) {
            val voice = effects.claim(layer.patch.priority) ?: continue
            voice.start(
                layer.patch, commands.gain * layer.gain, commands.pan, commands.pitch * layer.pitch,
                (layer.delay * rate).toInt(), rng.nextInt(),
            )
        }
    }

    private companion object { const val EFFECT_VOICES = 28 }
}
