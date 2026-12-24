package game.lastbell.audio.dsp

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray

/** Indices into [ControlBus]. */
internal object Ctl {
    const val MASTER = 0
    const val MUSIC = 1
    const val EFFECTS = 2

    /** 0 = water far below, 1 = water at the player's feet. */
    const val WATER = 3

    /** 0 = no enemy near, 1 = the boss is within reach. */
    const val THREAT = 4

    /** One of [Mood]'s ordinals. */
    const val MOOD = 5

    /** 0..1, how high above the starting tide the player is. */
    const val ALTITUDE = 6
    const val STEAM_L = 7
    const val STEAM_R = 8

    const val CREAK_SLOTS = 4
    const val CREAK_L = 9
    const val CREAK_R = CREAK_L + CREAK_SLOTS

    /** Angular speed of the anchor, 0..1 of its own maximum. */
    const val CREAK_SPEED = CREAK_R + CREAK_SLOTS
    const val COUNT = CREAK_SPEED + CREAK_SLOTS
}

/** Latest-value controls, written by any thread and read by the audio thread without locks. */
internal class ControlBus {
    private val bits = AtomicIntegerArray(Ctl.COUNT)

    init {
        set(Ctl.MASTER, 1f)
        set(Ctl.MUSIC, 0.8f)
        set(Ctl.EFFECTS, 1f)
    }

    /** Values that are not finite are ignored, so bad game state can never reach the filters. */
    fun set(index: Int, value: Float) {
        if (value.isFinite()) bits.lazySet(index, value.toRawBits())
    }

    fun get(index: Int): Float = Float.fromBits(bits.get(index))
}

/**
 * Queue of one-shot sounds with one producer (the game thread) and one consumer (the audio
 * thread). It never blocks: when it is full, the sound is dropped.
 */
internal class CommandQueue(capacityPowerOfTwo: Int = 128) {
    private val mask = capacityPowerOfTwo - 1
    private val ids = IntArray(capacityPowerOfTwo)
    private val gains = FloatArray(capacityPowerOfTwo)
    private val pans = FloatArray(capacityPowerOfTwo)
    private val pitches = FloatArray(capacityPowerOfTwo)
    private val head = AtomicInteger()
    private val tail = AtomicInteger()

    // Filled by poll() and read only by the consumer.
    var id = 0
        private set
    var gain = 0f
        private set
    var pan = 0f
        private set
    var pitch = 1f
        private set

    init { require(capacityPowerOfTwo > 0 && capacityPowerOfTwo and mask == 0) }

    fun play(sfx: Sfx, gain: Float = 1f, pan: Float = 0f, pitch: Float = 1f): Boolean {
        if (!gain.isFinite() || !pan.isFinite() || !pitch.isFinite() || gain <= 0.002f) return false
        return push(sfx.ordinal, gain.coerceAtMost(2f), pan, pitch.coerceIn(0.25f, 4f))
    }

    /** Cancels sounds that are pending or still ringing, for a level restart. */
    fun fadeEffects(): Boolean = push(FADE_EFFECTS, 0f, 0f, 1f)

    private fun push(id: Int, gain: Float, pan: Float, pitch: Float): Boolean {
        val t = tail.get()
        if (t - head.get() > mask) return false
        val i = t and mask
        ids[i] = id
        gains[i] = gain
        pans[i] = pan
        pitches[i] = pitch
        tail.lazySet(t + 1)
        return true
    }

    fun poll(): Boolean {
        val h = head.get()
        if (h == tail.get()) return false
        val i = h and mask
        id = ids[i]
        gain = gains[i]
        pan = pans[i]
        pitch = pitches[i]
        head.lazySet(h + 1)
        return true
    }

    companion object { const val FADE_EFFECTS = -1 }
}
