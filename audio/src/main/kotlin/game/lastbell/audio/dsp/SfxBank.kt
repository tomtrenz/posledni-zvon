package game.lastbell.audio.dsp

/** A [Patch] inside an effect, started [delay] seconds after the effect begins. */
internal class Layer(
    val patch: Patch, val delay: Float = 0f, val gain: Float = 1f, val pitch: Float = 1f,
)

/** Every one-shot effect. To add one, add an entry here and play it from SceneDirector. */
internal enum class Sfx(vararg val layers: Layer) {
    STEP_STONE(Layer(Bank.stoneStep), Layer(Bank.grit, delay = 0.022f, gain = 0.6f)),
    STEP_WOOD(Layer(Bank.woodStep)),
    STEP_COPPER(Layer(Bank.copperStep)),
    STEP_PLASTER(Layer(Bank.plasterStep), Layer(Bank.grit, delay = 0.012f)),
    JUMP(Layer(Bank.cloth), Layer(Bank.stoneStep, gain = 0.5f, pitch = 0.9f)),
    LAND(Layer(Bank.bodyThump), Layer(Bank.cloth, delay = 0.01f, gain = 0.5f, pitch = 0.7f)),
    LAND_HARD(
        Layer(Bank.bodyThump, gain = 1.3f, pitch = 0.8f),
        Layer(Bank.rubble, delay = 0.03f),
        Layer(Bank.cloth, delay = 0.02f, gain = 0.7f, pitch = 0.6f),
    ),
    SWING(Layer(Bank.whoosh)),
    HIT_PLAYER(
        Layer(Bank.bodyThump, gain = 1.2f, pitch = 1.15f),
        Layer(Bank.slap),
        Layer(Bank.gasp, delay = 0.05f),
    ),
    HIT_BRASS(Layer(Bank.brass), Layer(Bank.brassClick)),
    ENEMY_DOWN(
        Layer(Bank.brass, gain = 1f, pitch = 0.72f),
        Layer(Bank.vent, delay = 0.08f),
        Layer(Bank.brass, delay = 0.34f, gain = 0.6f, pitch = 0.9f),
        Layer(Bank.bodyThump, delay = 0.36f, gain = 1.4f, pitch = 0.7f),
        Layer(Bank.rattle, delay = 0.4f),
        Layer(Bank.brass, delay = 0.62f, gain = 0.35f, pitch = 1.25f),
        Layer(Bank.brass, delay = 0.81f, gain = 0.2f, pitch = 1.5f),
    ),
    /** A ratchet winding up ever faster, about as long as the warning before a strike (0.55 s). */
    WINDUP(
        Layer(Bank.pressure),
        Layer(Bank.ratchet, pitch = 0.85f),
        Layer(Bank.ratchet, delay = 0.17f, pitch = 0.95f),
        Layer(Bank.ratchet, delay = 0.30f, pitch = 1.06f),
        Layer(Bank.ratchet, delay = 0.39f, gain = 1.1f, pitch = 1.18f),
        Layer(Bank.ratchet, delay = 0.46f, gain = 1.2f, pitch = 1.32f),
    ),
    LANTERN(
        Layer(Bank.ignite),
        Layer(Bank.glass, delay = 0.12f, pitch = 1f),
        Layer(Bank.glass, delay = 0.30f, gain = 0.8f, pitch = 1.4983f),
        Layer(Bank.glass, delay = 0.52f, gain = 0.6f, pitch = 2f),
    ),
    LETTER(
        Layer(Bank.paper),
        Layer(Bank.glass, delay = 0.10f, gain = 0.6f, pitch = 1.4983f),
        Layer(Bank.glass, delay = 0.21f, gain = 0.6f, pitch = 2.2449f),
    ),
    PLANK_CRACK(
        Layer(Bank.crack),
        Layer(Bank.woodStep, gain = 1.5f, pitch = 0.7f),
        Layer(Bank.crack, delay = 0.07f, gain = 0.6f, pitch = 1.2f),
        Layer(Bank.crack, delay = 0.19f, gain = 0.45f, pitch = 0.85f),
    ),
    DROWN(
        Layer(Bank.splash),
        Layer(Bank.undertow, delay = 0.15f),
        Layer(Bank.bubble, delay = 0.45f, pitch = 1f),
        Layer(Bank.bubble, delay = 0.58f, gain = 0.8f, pitch = 1.3f),
        Layer(Bank.bubble, delay = 0.80f, gain = 0.9f, pitch = 0.85f),
        Layer(Bank.bubble, delay = 0.93f, gain = 0.6f, pitch = 1.5f),
        Layer(Bank.bubble, delay = 1.25f, gain = 0.6f, pitch = 1.1f),
        Layer(Bank.bubble, delay = 1.60f, gain = 0.4f, pitch = 1.7f),
    ),

    /** Three tolls of the last bell; the second and third come from further away. */
    BELL(
        Layer(Bank.bell),
        Layer(Bank.bellStrike),
        Layer(Bank.bell, delay = 4.6f, gain = 0.62f),
        Layer(Bank.bellStrike, delay = 4.6f, gain = 0.5f),
        Layer(Bank.bell, delay = 9.4f, gain = 0.4f),
        Layer(Bank.bellStrike, delay = 9.4f, gain = 0.25f),
    );

    companion object { val all: Array<Sfx> = values() }
}

/** Sound design data. Frequencies in Hz, times in seconds. */
internal object Bank {
    // Footsteps: a short heel thump, a surface-specific body and a little noise.
    val stoneStep = Patch(
        freqs = floatArrayOf(128f, 410f, 960f), amps = floatArrayOf(0.5f, 0.12f, 0.05f),
        decays = floatArrayOf(0.09f, 0.04f, 0.025f), detune = 0.08f, glideFrom = 1.5f, glideTime = 0.012f,
        noise = NoiseSpec(amp = 0.75f, from = 2100f, to = 1200f, sweep = 0.05f, q = 0.7f, decay = 0.055f),
        gain = 0.55f, send = 0.22f, pitchVar = 0.09f, gainVar = 0.22f, priority = 0,
    )
    val grit = Patch(
        noise = NoiseSpec(
            amp = 0.5f, from = 4200f, to = 3200f, q = 0.9f, decay = 0.022f, bursts = 4, span = 0.06f,
        ),
        gain = 0.28f, send = 0.1f, pitchVar = 0.15f, gainVar = 0.4f, priority = 0,
    )
    val woodStep = Patch(
        freqs = floatArrayOf(176f, 342f, 588f, 1040f), amps = floatArrayOf(0.6f, 0.4f, 0.22f, 0.08f),
        decays = floatArrayOf(0.2f, 0.13f, 0.08f, 0.04f), detune = 0.06f, glideFrom = 1.12f, glideTime = 0.02f,
        noise = NoiseSpec(amp = 0.35f, from = 900f, to = 500f, sweep = 0.05f, q = 0.8f, decay = 0.05f),
        gain = 0.42f, send = 0.16f, pitchVar = 0.08f, gainVar = 0.2f, priority = 0,
    )
    val copperStep = Patch(
        freqs = floatArrayOf(232f, 517f, 861f, 1390f, 2210f, 3150f),
        amps = floatArrayOf(0.4f, 0.32f, 0.24f, 0.16f, 0.1f, 0.05f),
        decays = floatArrayOf(0.34f, 0.42f, 0.3f, 0.22f, 0.15f, 0.1f), detune = 0.03f,
        noise = NoiseSpec(amp = 0.35f, from = 2600f, q = 0.8f, decay = 0.03f),
        gain = 0.32f, send = 0.26f, pitchVar = 0.06f, gainVar = 0.2f, priority = 0,
    )
    val plasterStep = Patch(
        freqs = floatArrayOf(150f), amps = floatArrayOf(0.35f), decays = floatArrayOf(0.06f),
        glideFrom = 1.4f, glideTime = 0.012f,
        noise = NoiseSpec(amp = 0.9f, from = 1100f, to = 700f, sweep = 0.06f, q = 0.6f, decay = 0.075f),
        gain = 0.5f, send = 0.14f, pitchVar = 0.1f, gainVar = 0.22f, priority = 0,
    )

    // Body and cloth.
    val cloth = Patch(
        noise = NoiseSpec(
            amp = 1f, from = 620f, to = 1700f, sweep = 0.16f, q = 1f, attack = 0.035f, decay = 0.2f,
        ),
        gain = 0.42f, send = 0.08f, pitchVar = 0.12f,
    )
    val bodyThump = Patch(
        freqs = floatArrayOf(84f, 168f, 251f), amps = floatArrayOf(0.8f, 0.45f, 0.18f),
        decays = floatArrayOf(0.2f, 0.13f, 0.08f), glideFrom = 1.9f, glideTime = 0.022f,
        noise = NoiseSpec(amp = 0.9f, from = 700f, to = 260f, sweep = 0.08f, q = 0.7f, lowpass = 0.6f, decay = 0.1f),
        gain = 0.6f, send = 0.2f,
    )
    val slap = Patch(
        noise = NoiseSpec(amp = 1f, from = 1500f, to = 800f, sweep = 0.05f, q = 0.9f, decay = 0.07f),
        gain = 0.6f, send = 0.18f,
    )
    val gasp = Patch(
        noise = NoiseSpec(
            amp = 1f, from = 1250f, to = 780f, sweep = 0.2f, q = 3.2f, attack = 0.03f, decay = 0.3f,
        ),
        gain = 0.4f, send = 0.12f,
    )
    val rubble = Patch(
        noise = NoiseSpec(
            amp = 1f, from = 1500f, to = 900f, sweep = 0.3f, q = 1.1f, decay = 0.05f, bursts = 8, span = 0.35f,
        ),
        gain = 0.42f, send = 0.2f, pitchVar = 0.15f,
    )
    val whoosh = Patch(
        noise = NoiseSpec(
            amp = 1.4f, from = 380f, to = 1500f, sweep = 0.19f, q = 2.4f, attack = 0.1f, decay = 0.17f,
        ),
        gain = 0.75f, send = 0.1f, pitchVar = 0.12f,
    )

    // Brass automata.
    val brass = Patch(
        freqs = floatArrayOf(318f, 471f, 664f, 815f, 1078f, 1391f, 1846f, 2433f, 3190f),
        amps = floatArrayOf(0.34f, 0.4f, 0.32f, 0.26f, 0.22f, 0.17f, 0.12f, 0.08f, 0.05f),
        decays = floatArrayOf(0.9f, 1.25f, 0.95f, 0.8f, 0.6f, 0.46f, 0.32f, 0.22f, 0.15f),
        detune = 0.012f, gain = 0.42f, send = 0.3f, pitchVar = 0.06f, priority = 2,
    )
    val brassClick = Patch(
        noise = NoiseSpec(amp = 1f, from = 3400f, to = 1500f, sweep = 0.03f, q = 0.7f, decay = 0.045f),
        gain = 0.5f, send = 0.15f, priority = 2,
    )
    val rattle = Patch(
        freqs = floatArrayOf(902f, 1430f, 2310f), amps = floatArrayOf(0.12f, 0.1f, 0.06f),
        decays = floatArrayOf(0.5f, 0.35f, 0.2f), detune = 0.05f,
        noise = NoiseSpec(
            amp = 1f, from = 2700f, to = 1300f, sweep = 0.7f, q = 2.4f, decay = 0.045f, bursts = 13, span = 0.75f,
        ),
        gain = 0.5f, send = 0.25f, priority = 2,
    )
    val vent = Patch(
        noise = NoiseSpec(
            amp = 1f, from = 5200f, to = 1700f, sweep = 0.9f, q = 0.8f, attack = 0.03f, decay = 1.1f,
        ),
        gain = 0.26f, send = 0.2f, priority = 2,
    )

    val ratchet = Patch(
        freqs = floatArrayOf(742f, 1187f, 1963f), amps = floatArrayOf(0.3f, 0.24f, 0.14f),
        decays = floatArrayOf(0.07f, 0.05f, 0.03f), detune = 0.02f,
        noise = NoiseSpec(amp = 1f, from = 2900f, to = 1700f, sweep = 0.02f, q = 0.9f, decay = 0.025f),
        gain = 0.55f, send = 0.14f, pitchVar = 0.02f, gainVar = 0.08f, priority = 3,
    )
    val pressure = Patch(
        noise = NoiseSpec(
            amp = 1f, from = 900f, to = 3600f, sweep = 0.5f, q = 1.4f, attack = 0.32f, decay = 0.2f,
        ),
        gain = 0.3f, send = 0.12f, priority = 3,
    )

    // Rewards, tuned to the score's home note D.
    val glass = Patch(
        freqs = floatArrayOf(587.33f, 588.6f, 1174.7f, 1768f, 2402f, 3310f),
        amps = floatArrayOf(0.3f, 0.26f, 0.2f, 0.09f, 0.06f, 0.03f),
        decays = floatArrayOf(1.9f, 2.1f, 1.2f, 0.7f, 0.45f, 0.25f),
        attack = 0.003f, gain = 0.34f, send = 0.45f, pitchVar = 0.001f, gainVar = 0.1f, priority = 2,
    )
    val ignite = Patch(
        noise = NoiseSpec(
            amp = 1.2f, from = 300f, to = 950f, sweep = 0.25f, q = 0.8f, lowpass = 0.5f,
            attack = 0.05f, decay = 0.5f,
        ),
        gain = 0.55f, send = 0.2f, priority = 2,
    )
    val paper = Patch(
        noise = NoiseSpec(
            amp = 1f, from = 3600f, to = 5400f, sweep = 0.3f, q = 1f, attack = 0.004f, decay = 0.05f,
            bursts = 6, span = 0.24f,
        ),
        gain = 0.4f, send = 0.1f, pitchVar = 0.1f, priority = 2,
    )

    val crack = Patch(
        freqs = floatArrayOf(410f, 733f, 1290f, 2050f), amps = floatArrayOf(0.4f, 0.35f, 0.25f, 0.12f),
        decays = floatArrayOf(0.1f, 0.07f, 0.05f, 0.03f), detune = 0.12f, attack = 0.0002f,
        noise = NoiseSpec(
            amp = 1.3f, from = 2400f, to = 1100f, sweep = 0.06f, q = 0.7f, attack = 0.0003f, decay = 0.035f,
            bursts = 3, span = 0.035f,
        ),
        gain = 0.6f, send = 0.22f, pitchVar = 0.12f, priority = 2,
    )

    // Water.
    val splash = Patch(
        freqs = floatArrayOf(72f, 121f), amps = floatArrayOf(0.5f, 0.3f), decays = floatArrayOf(0.4f, 0.3f),
        glideFrom = 1.8f, glideTime = 0.06f,
        noise = NoiseSpec(
            amp = 1.6f, from = 2600f, to = 420f, sweep = 0.7f, q = 0.6f, lowpass = 0.4f,
            attack = 0.012f, decay = 1.1f,
        ),
        gain = 0.65f, send = 0.25f, priority = 3,
    )
    val undertow = Patch(
        noise = NoiseSpec(
            amp = 2.4f, from = 260f, to = 110f, sweep = 2f, q = 0.8f, lowpass = 1f, attack = 0.4f, decay = 2.6f,
        ),
        gain = 0.7f, send = 0.2f, priority = 3,
    )
    val bubble = Patch(
        freqs = floatArrayOf(520f, 1048f), amps = floatArrayOf(0.5f, 0.1f), decays = floatArrayOf(0.15f, 0.08f),
        glideFrom = 0.5f, glideTime = 0.07f, attack = 0.008f,
        gain = 0.45f, send = 0.3f, pitchVar = 0.2f, gainVar = 0.3f, priority = 3,
    )

    /**
     * The last bell. Its strike note is B, so the minor-third partial falls on D and the fifth on
     * F sharp: it belongs to the G major and D major chords that end the score. Close pairs beat
     * slowly; everything above the nominal is inharmonic.
     */
    private const val BELL_HZ = 246.94f
    val bell = Patch(
        freqs = floatArrayOf(
            0.5f, 0.5021f, 1f, 1.0024f, 1.189f, 1.1912f, 1.498f, 2f,
            2.0031f, 2.514f, 2.662f, 3.011f, 4.166f, 5.433f, 6.796f, 8.215f,
        ).scaled(BELL_HZ),
        amps = floatArrayOf(
            0.30f, 0.22f, 0.26f, 0.17f, 0.24f, 0.15f, 0.09f, 0.26f,
            0.16f, 0.12f, 0.08f, 0.11f, 0.09f, 0.06f, 0.04f, 0.025f,
        ),
        decays = floatArrayOf(
            34f, 32f, 22f, 21f, 18f, 17f, 11f, 10.5f,
            10f, 6.5f, 5.6f, 4.8f, 2.9f, 1.8f, 1.1f, 0.7f,
        ),
        attack = 0.0015f, gain = 0.52f, send = 0.4f, pitchVar = 0f, gainVar = 0f, priority = 5,
    )
    val bellStrike = Patch(
        freqs = floatArrayOf(1130f, 1717f, 2489f, 3370f, 4410f),
        amps = floatArrayOf(0.22f, 0.2f, 0.16f, 0.1f, 0.06f),
        decays = floatArrayOf(0.5f, 0.36f, 0.24f, 0.16f, 0.1f), detune = 0.01f,
        noise = NoiseSpec(amp = 1f, from = 2200f, to = 700f, sweep = 0.06f, q = 0.7f, decay = 0.09f),
        gain = 0.4f, send = 0.35f, pitchVar = 0f, gainVar = 0f, priority = 5,
    )

    /** The score's low pulse; its upper partials keep it audible on phone speakers. */
    val pulse = Patch(
        freqs = floatArrayOf(73.4f, 146.8f, 220f), amps = floatArrayOf(0.8f, 0.4f, 0.12f),
        decays = floatArrayOf(0.5f, 0.3f, 0.16f), glideFrom = 1.35f, glideTime = 0.03f, attack = 0.004f,
        noise = NoiseSpec(amp = 0.4f, from = 420f, to = 180f, sweep = 0.1f, lowpass = 1f, attack = 0.004f, decay = 0.12f),
        gain = 0.7f, send = 0.25f, pitchVar = 0f, gainVar = 0.05f,
    )

    private fun FloatArray.scaled(by: Float) = FloatArray(size) { this[it] * by }
}
