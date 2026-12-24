package game.lastbell.render

import game.lastbell.core.EnemyKind
import game.lastbell.core.Pose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Which model plays which enemy. */
internal object Cast {
    fun of(kind: EnemyKind): CharacterModel = when (kind) {
        EnemyKind.DIVER -> Diver
        EnemyKind.HARBOURMASTER -> Harbourmaster
    }
}

/** Colours of a clockwork figure. */
internal class Livery(
    val shell: Rgb, val shellMetal: Boolean, val shellRoughness: Float,
    val band: Rgb, val dark: Rgb, val trim: Rgb,
)

/**
 * Shared body plan of the clockwork figures: barrel, round helmet with a porthole, short legs, one
 * slim arm and one heavy arm on +X. Faces -Z, origin between the feet, about 1.8 m tall.
 */
internal abstract class Automaton(protected val livery: Livery, chainLinks: Int) : CharacterModel {
    override val strideLength = 1.5f
    override val middle = 1.0f

    protected val joints = RigBuilder()
    val hips = joints.joint(-1, 0f, 0.58f, 0f)
    val body = joints.joint(hips, 0f, 0.72f, 0f)
    val head = joints.joint(body, 0f, 1.30f, 0f)
    val armL = joints.joint(body, -0.43f, 1.14f, 0f)
    val foreL = joints.joint(armL, -0.47f, 0.88f, 0f)
    val armR = joints.joint(body, 0.46f, 1.14f, 0f)
    val foreR = joints.joint(armR, 0.52f, 0.84f, 0f)
    val legL = joints.joint(hips, -0.18f, 0.55f, 0f)
    val shinL = joints.joint(legL, -0.18f, 0.31f, 0f)
    val legR = joints.joint(hips, 0.18f, 0.55f, 0f)
    val shinR = joints.joint(legR, 0.18f, 0.31f, 0f)
    val valve = joints.joint(head, 0f, 1.82f, 0f)
    val chain = IntArray(chainLinks).also { ids ->
        for (i in ids.indices) ids[i] = joints.joint(if (i == 0) foreR else ids[i - 1], 0.54f, 0.50f - i * CHAIN_LINK, 0f)
    }
    override val rig by lazy(LazyThreadSafetyMode.NONE) { joints.build() }

    override fun animator(): Animator = AutomatonAnimator(this)

    // --- Parts ----------------------------------------------------------------------------------

    protected fun MeshBuilder.shell(k: Float = 1f) = paint(livery.shell * k, livery.shellRoughness, livery.shellMetal)
    protected fun MeshBuilder.band() = paint(livery.band, 0.32f, metal = true)
    protected fun MeshBuilder.dark() = paint(livery.dark, 0.55f, metal = true)

    protected fun MeshBuilder.barrel() {
        bind(body)
        shell()
        lathe(
            floatArrayOf(
                0.20f, 0.585f, 0.30f, 0.60f, 0.345f, 0.68f, 0.385f, 0.82f, 0.400f, 0.95f, 0.385f, 1.08f, 0.330f, 1.20f, 0.24f, 1.275f, 0.15f, 1.30f,
            ), 28,
        )
        band()
        for ((y, r) in listOf(0.70f to 0.352f, 0.95f to 0.401f, 1.17f to 0.350f)) {
            lathe(floatArrayOf(r - 0.01f, y - 0.035f, r + 0.014f, y - 0.026f, r + 0.014f, y + 0.026f, r - 0.01f, y + 0.035f), 28)
            for (i in 0 until 14) {
                val a = TAU * (i + 0.5f) / 14
                ellipsoid(cos(a) * (r + 0.013f), y, sin(a) * (r + 0.013f), 0.014f, 0.014f, 0.014f, 6, 4)
            }
        }
        // Boiler gauge on the chest and a tank with two hoses on the back.
        dark()
        pushed { move(0.13f, 1.06f, -0.355f); turnX(-HALF_PI + 0.22f); cylinder(0f, 0f, 0f, 0.05f, 0.070f, segments = 16) }
        paint(Palette.paper, 0.4f, glow = 0.35f)
        pushed { move(0.13f, 1.072f, -0.408f); turnX(-HALF_PI + 0.22f); cylinder(0f, 0f, 0f, 0.004f, 0.055f, segments = 16, bevel = 0.001f) }
        shell(0.75f)
        for (s in intArrayOf(-1, 1)) {
            pushed { move(s * 0.13f, 0f, 0.40f); lathe(floatArrayOf(0f, 0.72f, 0.07f, 0.735f, 0.105f, 0.79f, 0.105f, 1.09f, 0.07f, 1.15f, 0f, 1.165f), 14) }
            paint(Palette.ink.mix(Palette.leather, 0.5f), 0.6f)
            tube(
                floatArrayOf(s * 0.13f, 1.14f, 0.40f, s * 0.16f, 1.27f, 0.42f, s * 0.21f, 1.39f, 0.34f, s * 0.225f, 1.47f, 0.20f, s * 0.21f, 1.50f, 0.10f),
                floatArrayOf(0.032f, 0.034f, 0.034f, 0.034f, 0.032f), 8,
            ) { i -> bind(body, head, i / 4f) }
            bind(body)
            shell(0.75f)
        }
    }

    protected fun MeshBuilder.helmet() {
        bind(head)
        band()
        lathe(floatArrayOf(0.20f, 1.27f, 0.265f, 1.285f, 0.275f, 1.325f, 0.24f, 1.355f), 24)
        shell(1.08f)
        ellipsoid(0f, 1.535f, 0f, 0.275f, 0.268f, 0.275f, 28, 18)
        // Porthole: the lit glass is the warning before a blow.
        porthole(0f, 1.545f, 0f, 0.265f, 0.145f, 1f)
        for (s in intArrayOf(-1, 1)) porthole(s * HALF_PI, 1.545f, 0f, 0.262f, 0.075f, 0.55f)
        bind(valve)
        dark()
        cylinder(0f, 1.79f, 0f, 1.85f, 0.045f, 0.035f, 12)
        band()
        torus(0f, 1.865f, 0f, 0.055f, 0.013f, 16, 6)
        for (i in 0..1) pushed { move(0f, 1.865f, 0f); turnY(i * HALF_PI); rod(-0.055f, 0f, 0f, 0.055f, 0f, 0f, 0.008f, 5) }
    }

    private fun MeshBuilder.porthole(turn: Float, y: Float, tilt: Float, out: Float, r: Float, glow: Float) = pushed {
        move(0f, y, 0f)
        turnY(turn)
        turnX(-HALF_PI + tilt) // the axis points forward now
        band()
        torus(0f, out - 0.012f, 0f, r, r * 0.20f, 24, 8)
        for (i in 0..5) {
            val a = TAU * (i + 0.5f) / 6
            ellipsoid(cos(a) * r, out + r * 0.17f, sin(a) * r, r * 0.09f, r * 0.08f, r * 0.09f, 6, 4)
        }
        paint(Palette.lamp, 0.15f, glow = -glow)
        lathe(floatArrayOf(r * 0.92f, out - 0.02f, r * 0.70f, out + r * 0.12f, r * 0.35f, out + r * 0.21f, 0f, out + r * 0.24f), 20)
        if (r > 0.1f) {
            dark()
            rod(-r, out + r * 0.20f, 0f, r, out + r * 0.20f, 0f, 0.010f, 6)
            rod(0f, out + r * 0.20f, -r, 0f, out + r * 0.20f, r, 0.010f, 6)
        }
    }

    protected fun MeshBuilder.legs() {
        bind(hips)
        dark()
        lathe(floatArrayOf(0.10f, 0.50f, 0.25f, 0.53f, 0.27f, 0.60f, 0.22f, 0.65f), 20)
        for (side in intArrayOf(-1, 1)) {
            val leg = if (side < 0) legL else legR
            val shin = if (side < 0) shinL else shinR
            val x = side * 0.18f
            dark()
            limb(x, 0.55f, 0f, x, 0.31f, -0.01f, x, 0.15f, 0f, 0.105f, 0.095f, 0.095f, leg, shin)
            band()
            bind(leg, shin, 0.5f)
            ellipsoid(x, 0.32f, -0.075f, 0.062f, 0.062f, 0.040f, 12, 7)
            bind(shin)
            shell(0.9f)
            pushed { move(x, 0f, 0f); lathe(floatArrayOf(0.098f, 0.09f, 0.125f, 0.11f, 0.120f, 0.215f, 0.100f, 0.235f), 16) }
            ellipsoid(x, 0.085f, -0.065f, 0.120f, 0.085f, 0.185f, 16, 9)
            dark()
            box(x, 0.022f, -0.060f, 0.120f, 0.022f, 0.185f, 0.018f)
        }
    }

    protected fun MeshBuilder.slimArm() {
        bind(body)
        band()
        ellipsoid(-0.42f, 1.14f, 0f, 0.095f, 0.095f, 0.095f, 14, 9)
        dark()
        limb(-0.43f, 1.13f, 0f, -0.47f, 0.88f, 0f, -0.48f, 0.68f, 0f, 0.058f, 0.050f, 0.048f, armL, foreL, 10)
        bind(foreL)
        shell()
        pushed { move(-0.478f, 0f, 0f); lathe(floatArrayOf(0.050f, 0.68f, 0.068f, 0.69f, 0.070f, 0.80f, 0.052f, 0.82f), 14) }
        // A claw of three fingers.
        dark()
        for (i in 0..2) pushed {
            move(-0.48f, 0.66f, 0f)
            turnY(TAU * i / 3f)
            tube(
                floatArrayOf(0f, 0.02f, 0.02f, 0f, -0.04f, 0.052f, 0f, -0.10f, 0.045f, 0f, -0.135f, 0.010f),
                floatArrayOf(0.018f, 0.018f, 0.014f, 0f), 6,
            )
        }
    }

    protected fun MeshBuilder.heavyArm() {
        bind(body)
        band()
        ellipsoid(0.44f, 1.15f, 0f, 0.150f, 0.145f, 0.150f, 18, 11)
        shell(0.95f)
        limb(0.47f, 1.13f, 0f, 0.52f, 0.84f, 0f, 0.54f, 0.62f, 0f, 0.098f, 0.105f, 0.125f, armR, foreR, 14)
        bind(foreR)
        band()
        pushed { move(0.535f, 0f, 0f); lathe(floatArrayOf(0.118f, 0.595f, 0.142f, 0.605f, 0.142f, 0.655f, 0.122f, 0.665f), 18) }
        // Piston beside the elbow.
        dark()
        bind(armR, foreR, 0.5f)
        rod(0.60f, 1.00f, 0.07f, 0.63f, 0.72f, 0.07f, 0.024f, 8)
    }

    companion object { const val CHAIN_LINK = 0.13f }
}

/** Brass diver with a hammer. Three hits. */
internal object Diver : Automaton(
    Livery(Palette.brass, true, 0.36f, Palette.copper, Palette.brassDark, Palette.lamp), chainLinks = 0,
) {
    override val scale = 1f

    override fun mesh(): MeshData = MeshBuilder(skinned = true).run {
        legs(); barrel(); helmet(); slimArm(); heavyArm()
        bind(foreR)
        paint(Palette.woodDark * 1.4f, 0.75f)
        rod(0.54f, 0.66f, 0f, 0.54f, 0.24f, 0f, 0.036f, 9)
        // Hammer head lies fore and aft, so it leads the blow when the arm comes down.
        paint(Palette.iron, 0.4f, metal = true)
        pushed {
            move(0.54f, 0.30f, 0f)
            turnX(HALF_PI)
            lathe(floatArrayOf(0f, -0.235f, 0.105f, -0.230f, 0.118f, -0.20f, 0.118f, -0.13f, 0.082f, -0.10f, 0.082f, 0.10f, 0.118f, 0.13f, 0.118f, 0.20f, 0.105f, 0.230f, 0f, 0.235f), 18)
            band()
            torus(0f, 0.115f, 0f, 0.100f, 0.014f, 18, 6)
            torus(0f, -0.115f, 0f, 0.100f, 0.014f, 18, 6)
        }
        build()
    }
}

/** Half as large again, green with age, in a coat of office, dragging a mooring chain. Eight hits. */
internal object Harbourmaster : Automaton(
    Livery(Palette.patina, false, 0.72f, Palette.brass, Palette.patinaDark, Palette.coral), chainLinks = 5,
) {
    override val scale = 1.5f

    override fun mesh(): MeshData = MeshBuilder(skinned = true).run {
        legs(); barrel(); helmet(); slimArm(); heavyArm()
        cap(); officeCoat(); chains()
        build()
    }

    /** A flat peaked cap riveted to the helmet. */
    private fun MeshBuilder.cap() {
        bind(head)
        paint(Palette.patinaDark, 0.6f)
        pushed {
            move(0f, 1.70f, 0.01f)
            turnX(0.10f)
            lathe(floatArrayOf(0.235f, -0.035f, 0.245f, 0.02f, 0.31f, 0.085f, 0.32f, 0.105f, 0.29f, 0.125f, 0f, 0.15f), 26)
            paint(Palette.brass, 0.3f, metal = true)
            torus(0f, 0.0f, 0f, 0.243f, 0.017f, 26, 6)
            paint(Palette.ink, 0.35f)
            pushed { move(0f, -0.03f, -0.16f); turnX(-0.22f); scale(1f, 0.10f, 0.85f); ellipsoid(0f, 0f, 0f, 0.215f, 0.215f, 0.215f, 20, 8) }
            paint(Palette.coral, 0.4f, glow = 0.35f)
            ellipsoid(0f, 0.055f, -0.285f, 0.038f, 0.044f, 0.022f, 10, 7)
        }
    }

    /** Epaulettes and split tails, so that the outline differs from a Diver's even in fog. */
    private fun MeshBuilder.officeCoat() {
        bind(body)
        for (s in intArrayOf(-1, 1)) {
            paint(Palette.brass, 0.35f, metal = true)
            pushed { move(s * 0.44f, 1.245f, 0f); turnZ(-s * 0.18f); scale(1f, 0.26f, 0.86f); ellipsoid(0f, 0f, 0f, 0.165f, 0.165f, 0.165f, 16, 8) }
            for (i in 0..8) {
                val a = PI.toFloat() * (i / 8f) - HALF_PI
                val x = s * (0.45f + 0.135f * cos(a))
                rod(x, 1.225f, 0.125f * sin(a), x + s * 0.012f, 1.125f, 0.130f * sin(a), 0.012f, 5)
            }
        }
        paint(Palette.patinaDark, 0.85f)
        for (s in intArrayOf(-1, 1)) {
            val first = vertexCount
            for (i in 0..5) for (j in 0..5) {
                val v = i / 5f
                val a = HALF_PI - s * (0.10f + 1.05f * j / 5f)
                val r = 0.372f + 0.15f * v + 0.012f * sin(j * 2.4f) * v
                bind(body, if (s > 0) legR else legL, 0.45f * v)
                vertex(cos(a) * r, 0.80f - 0.52f * v - 0.05f * v * (j % 2), sin(a) * r, cos(a), 0.2f, sin(a))
            }
            for (i in 0..4) for (j in 0..4) {
                val k = first + i * 6 + j
                if (s > 0) quad(k, k + 1, k + 7, k + 6) else quad(k + 1, k, k + 6, k + 7)
            }
        }
    }

    private fun MeshBuilder.chains() {
        paint(Palette.iron * 1.1f, 0.42f, metal = true)
        // A sash of links over the slim shoulder.
        bind(body)
        val links = 26
        for (i in 0 until links) {
            val a = TAU * i / links
            pushed {
                move(0f, 0.94f, 0f)
                turnZ(-0.62f)
                turnY(a)
                move(0.425f + 0.02f * abs(sin(a)), 0f, 0f)
                turnX(if (i % 2 == 0) 0f else HALF_PI)
                scale(1f, 1f, 1.5f)
                torus(0f, 0f, 0f, 0.036f, 0.013f, 9, 5)
            }
        }
        // The chain he swings, with a mooring weight at its end.
        for (i in chain.indices) {
            bind(chain[i])
            for (k in 0..1) pushed {
                move(0.54f, 0.50f - (i + 0.25f + 0.5f * k) * CHAIN_LINK, 0f)
                if (k == 0) turnY(HALF_PI)
                turnX(HALF_PI)
                scale(0.7f, 1f, 1f)
                torus(0f, 0f, 0f, 0.044f, 0.016f, 10, 5)
            }
        }
        bind(foreR)
        band()
        pushed { move(0.54f, 0.545f, 0f); turnX(HALF_PI); torus(0f, 0f, 0f, 0.062f, 0.020f, 14, 6) }
        bind(chain.last())
        paint(Palette.iron, 0.45f, metal = true)
        val foot = 0.50f - chain.size * CHAIN_LINK
        pushed {
            move(0.54f, foot, 0f)
            lathe(floatArrayOf(0f, -0.20f, 0.105f, -0.19f, 0.135f, -0.13f, 0.12f, -0.05f, 0.065f, 0f, 0.075f, 0.035f, 0f, 0.05f), 16)
            paint(Palette.coral, 0.5f, glow = 0.12f)
            lathe(floatArrayOf(0.130f, -0.145f, 0.139f, -0.13f, 0.130f, -0.095f), 16)
        }
    }
}

/** Heavy, clockwork movement: weight first, then the limb. */
internal class AutomatonAnimator(private val a: Automaton) : Animator {
    private val cloth = if (a.chain.isEmpty()) null else ClothChain(a.chain.size + 1, Automaton.CHAIN_LINK * a.scale)
    private val wobble = Spring(140f, 5f, 0.35f)
    private val point = FloatArray(3)
    private val next = FloatArray(3)
    private var raised = 0f
    /** Seconds since the last blow came down. */
    private var sinceBlow = 10f

    override fun fade(pose: Pose) = when (pose) {
        Pose.HURT -> 0.04f
        Pose.ATTACK -> 0.10f
        else -> 0.18f
    }

    override fun reset() {
        cloth?.reset()
        wobble.reset()
        raised = 0f
        sinceBlow = 10f
    }

    override fun pose(m: MotionInput, out: Pose3) {
        if (raised > 0.5f && m.windup < 0.2f) sinceBlow = 0f else sinceBlow += m.dt
        raised = m.windup
        when (m.pose) {
            Pose.DEAD -> { topple(m, out); return }
            Pose.RUN -> walk(m, out)
            else -> stand(m, out)
        }
        if (m.pose == Pose.HURT) recoil(m, out)
        blow(m, out)
        val shake = wobble.step(m.pushZ * 0.9f, min(m.dt, 0.033f))
        out.add(a.head, shake * 0.5f)
        // The valve wheel spins up with the pressure.
        out.set(a.valve, 0f, m.clock * 0.6f + 9f * m.windup * m.windup)
    }

    private fun stand(m: MotionInput, out: Pose3) {
        val tick = sin(m.clock * 2.6f)
        out.y = -0.012f + 0.010f * tick
        out.set(a.body, 0.01f * tick, 0.04f * sin(m.clock * 0.9f))
        // The helmet turns in small clockwork steps.
        val look = sin(m.clock * 0.7f)
        out.set(a.head, 0f, 0.30f * smoothstep(-0.35f, 0.35f, look) - 0.15f)
        out.set(a.armL, 0.12f, 0f, -0.14f); out.set(a.foreL, 0.40f + 0.05f * tick)
        out.set(a.armR, 0.04f, 0f, 0.10f); out.set(a.foreR, 0.12f)
    }

    private fun walk(m: MotionInput, out: Pose3) {
        val s = sin(m.stride)
        val c = cos(m.stride)
        out.y = -0.03f + 0.045f * abs(c)
        out.set(a.hips, -0.05f, 0.14f * s, 0.10f * c)
        out.set(a.body, -0.04f, -0.22f * s, -0.05f * c)
        out.set(a.head, 0.05f, 0.10f * s, -0.04f * c)
        out.set(a.legL, 0.62f * s); out.set(a.shinL, -0.15f - 0.75f * max(0f, c))
        out.set(a.legR, -0.62f * s); out.set(a.shinR, -0.15f - 0.75f * max(0f, -c))
        out.set(a.armL, -0.45f * s, 0f, -0.18f); out.set(a.foreL, 0.55f)
        out.set(a.armR, 0.28f * s, 0f, 0.12f); out.set(a.foreR, 0.20f)
    }

    /** Raises the heavy arm with the warning, then brings it down fast and recovers slowly. */
    private fun blow(m: MotionInput, out: Pose3) {
        val lift = smoothstep(0f, 0.85f, m.windup)
        val quiver = if (m.windup > 0.7f) sin(m.clock * 60f) * 0.025f * m.windup else 0f
        if (lift > 0f) {
            mix(out, a.armR, 2.72f + quiver, 0f, 0.16f, lift)
            mix(out, a.foreR, 0.55f, 0f, 0f, lift)
            out.add(a.body, 0.16f * lift, -0.35f * lift)
            out.add(a.head, -0.10f * lift, 0.28f * lift)
            out.add(a.legR, -0.18f * lift); out.add(a.legL, 0.20f * lift); out.add(a.shinL, -0.16f * lift)
        }
        if (sinceBlow < 0.75f) {
            val down = 1f - smoothstep(0.30f, 0.75f, sinceBlow)
            val swing = lerp(2.72f, 0.80f, smoothstep(0f, 0.08f, sinceBlow))
            mix(out, a.armR, swing, 0f, 0.05f, down)
            mix(out, a.foreR, lerp(0.55f, 0.05f, smoothstep(0f, 0.08f, sinceBlow)), 0f, 0f, down)
            out.add(a.body, -0.34f * down * smoothstep(0f, 0.08f, sinceBlow), 0.30f * down)
            out.add(a.head, 0.18f * down)
            out.y -= 0.07f * down
            out.add(a.legL, 0.42f * down); out.add(a.shinL, -0.40f * down)
            out.add(a.legR, -0.25f * down); out.add(a.shinR, -0.15f * down)
        }
    }

    private fun mix(out: Pose3, joint: Int, x: Float, y: Float, z: Float, t: Float) {
        val o = joint * 3
        out.angles[o] = lerp(out.angles[o], x, t)
        out.angles[o + 1] = lerp(out.angles[o + 1], y, t)
        out.angles[o + 2] = lerp(out.angles[o + 2], z, t)
    }

    private fun recoil(m: MotionInput, out: Pose3) {
        val k = exp(-m.time * 6f)
        val ring = sin(m.time * 38f) * k
        out.add(a.hips, 0.14f * k)
        out.add(a.body, 0.20f * k, 0.18f * ring)
        out.add(a.head, -0.12f * k, 0.30f * ring, 0.15f * ring)
        out.add(a.armL, 0.5f * k, 0f, -0.6f * k)
        out.add(a.legL, 0.25f * k); out.add(a.shinL, -0.3f * k)
    }

    /** Sways, sits down on failing legs and rolls onto its back. */
    private fun topple(m: MotionInput, out: Pose3) {
        val sag = smoothstep(0f, 0.5f, m.time)
        val fall = smoothstep(0.35f, 1.0f, m.time)
        val bounce = if (m.time > 1f) sin((m.time - 1f) * 14f) * exp(-(m.time - 1f) * 6f) * 0.06f else 0f
        out.y = -0.16f * sag - 0.10f * fall
        out.z = 0.35f * fall
        out.set(a.hips, 1.42f * fall + bounce, 0.15f * fall, sin(m.time * 9f) * 0.10f * (1f - fall))
        out.set(a.head, -0.25f * sag + 0.35f * fall, 0.4f * fall)
        out.set(a.legL, 0.70f * sag - 0.35f * fall, 0f, -0.18f * fall); out.set(a.shinL, -0.95f * sag + 0.45f * fall)
        out.set(a.legR, 0.45f * sag - 0.05f * fall, 0f, 0.22f * fall); out.set(a.shinR, -0.75f * sag + 0.55f * fall)
        out.set(a.armL, -0.3f * sag, 0f, -0.35f * sag - 0.75f * fall); out.set(a.foreL, 0.5f)
        out.set(a.armR, -0.2f * sag, 0f, 0.25f * sag + 0.65f * fall); out.set(a.foreR, 0.2f)
    }

    override fun follow(m: MotionInput, skeleton: Skeleton) {
        val chain = cloth ?: return
        skeleton.point(a.foreR, 0.54f, 0.50f, 0f, point)
        m.toWorld(point)
        val step = min(m.dt, 0.04f) / 2f
        for (i in 0..1) chain.step(point[0], point[1], point[2], m.x, m.z, 0.42f * a.scale, 0f, 0f, 0f, 16f, step)
        for (i in a.chain.indices) {
            point[0] = chain.x(i); point[1] = chain.y(i); point[2] = chain.z(i)
            next[0] = chain.x(i + 1); next[1] = chain.y(i + 1); next[2] = chain.z(i + 1)
            m.toModel(point)
            m.toModel(next)
            // The weight lies on the floor rather than sinking into it.
            val floor = if (i == a.chain.size - 1) 0.20f else 0.03f
            val y0 = max(point[1], floor)
            val y1 = max(next[1], floor)
            skeleton.hang(a.chain[i], point[0], y0, point[2], next[0] - point[0], y1 - y0 - 1e-3f, next[2] - point[2])
        }
    }
}
