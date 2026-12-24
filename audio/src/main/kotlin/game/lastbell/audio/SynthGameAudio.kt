package game.lastbell.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import game.lastbell.audio.dsp.Ctl
import game.lastbell.audio.dsp.SynthEngine
import game.lastbell.core.GameAudio
import game.lastbell.core.GameEvent
import game.lastbell.core.LevelSpec
import game.lastbell.core.WorldState
import java.util.concurrent.locks.LockSupport

/**
 * Synthesised sound for the game. It starts paused; `setPaused(false)` makes it audible.
 *
 * Call [load] and [update] from one thread. [update] may keep running while paused: levels follow
 * the state, but events are not saved up. [setPaused] and [release] belong to the main thread.
 * If the audio device cannot be opened, the game simply stays silent.
 */
class SynthGameAudio(
    context: Context,
    seed: Int = SystemClock.elapsedRealtimeNanos().toInt(),
) : GameAudio {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // The device's own rate and burst size are what make the low-latency path available.
    private val sampleRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
        ?.toIntOrNull()?.takeIf { it in 44_100..48_000 } ?: 48_000
    private val burst = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
        ?.toIntOrNull()?.takeIf { it in 48..1024 } ?: 256

    private val engine = SynthEngine(sampleRate, seed)
    private val director = SceneDirector(engine.controls, engine.commands)

    @Volatile private var running = true
    @Volatile private var paused = true
    @Volatile private var focusLost = false

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(::onFocusChange, Handler(Looper.getMainLooper()))
        .build()

    /** 0..1 */
    var musicVolume: Float
        get() = engine.controls.get(Ctl.MUSIC)
        set(value) = engine.controls.set(Ctl.MUSIC, value.coerceIn(0f, 1f))

    /** 0..1, effects and ambience. */
    var effectsVolume: Float
        get() = engine.controls.get(Ctl.EFFECTS)
        set(value) = engine.controls.set(Ctl.EFFECTS, value.coerceIn(0f, 1f))

    private val silent: Boolean get() = paused || focusLost
    private val thread = Thread(::runAudio, "last-bell-audio")

    init { thread.start() }

    /**
     * Tells the sound where hazards, checkpoints and floors are. Call it again for another level.
     */
    override fun load(level: LevelSpec) = director.load(level)

    override fun update(state: WorldState, events: List<GameEvent>, cameraYaw: Float) {
        if (running) director.update(state, events, cameraYaw, audible = !silent)
    }

    override fun setPaused(paused: Boolean) {
        if (!running) return
        if (paused) {
            if (!this.paused) audioManager.abandonAudioFocusRequest(focusRequest)
            this.paused = true
        } else if (this.paused || focusLost) {
            // Refused focus, for example during a phone call, keeps the game silent until the
            // next resume.
            focusLost = audioManager.requestAudioFocus(focusRequest) !=
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            engine.controls.set(Ctl.MASTER, 1f)
            this.paused = false
        }
        LockSupport.unpark(thread)
    }

    override fun release() {
        if (!running) return
        running = false
        LockSupport.unpark(thread)
        audioManager.abandonAudioFocusRequest(focusRequest)
        try {
            thread.join(500)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                focusLost = false
                engine.controls.set(Ctl.MASTER, 1f)
            }
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> focusLost = true
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> engine.controls.set(Ctl.MASTER, 0.3f)
        }
        LockSupport.unpark(thread)
    }

    private fun runAudio() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        while (running && silent) LockSupport.park(this)
        if (!running) return
        var track = openTrack() ?: return
        val buffer = FloatArray(burst * 2)
        var underruns = UNKNOWN
        var writes = 0
        try {
            track.play()
            while (running) {
                engine.fadeTo(if (silent) 0f else 1f)
                if (engine.faded) {
                    idle(track, buffer)
                    // Stopping may count as an underrun; it is no reason to add latency.
                    underruns = UNKNOWN
                    continue
                }
                engine.render(buffer, burst)
                val written = track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                if (written == AudioTrack.ERROR_DEAD_OBJECT) {
                    // The output device went away; a new track follows the new route.
                    track.release()
                    track = openTrack() ?: return
                    underruns = UNKNOWN
                    track.play()
                } else if (written < 0) {
                    Log.w(TAG, "Audio write failed: $written")
                    return
                }
                // Start tight and give the buffer one more burst whenever the device ran dry.
                if (++writes and 31 == 0) {
                    val now = track.underrunCount
                    if (underruns in 0 until now) track.setBufferSizeInFrames(track.bufferSizeInFrames + burst)
                    underruns = now
                }
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Audio stopped", e)
        } finally {
            track.release()
        }
    }

    /** Lets the faded-out sound leave the buffer, stops the device and sleeps until resumed. */
    private fun idle(track: AudioTrack, buffer: FloatArray) {
        buffer.fill(0f)
        var queued = 0
        while (queued < track.bufferSizeInFrames) {
            if (track.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING) <= 0) break
            queued += burst
        }
        track.pause()
        while (running && silent) LockSupport.park(this)
        if (running) track.play()
    }

    private fun openTrack(): AudioTrack? = try {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()
        val smallest = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT,
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(maxOf(smallest, burst * BUFFER_BURSTS * BYTES_PER_FRAME))
            .build()
        if (track.state == AudioTrack.STATE_INITIALIZED) {
            track.setBufferSizeInFrames(burst * START_BURSTS)
            track
        } else {
            track.release()
            null
        }
    } catch (e: UnsupportedOperationException) {
        Log.w(TAG, "No audio output", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "No audio output", e)
        null
    }

    private companion object {
        const val TAG = "LastBellAudio"
        const val UNKNOWN = -1
        const val BYTES_PER_FRAME = 8
        const val BUFFER_BURSTS = 12
        const val START_BURSTS = 3
    }
}
