package game.lastbell.render

import game.lastbell.core.Pose
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The courier: short petrol coat, mustard satchel, copper bun, coral scarf, boat hook in the right
 * hand. She faces -Z, her right hand is on +X, the origin lies between her feet.
 */
internal object Mira : CharacterModel {
    override val scale = 1f
    override val strideLength = 2.5f
    override val middle = 0.95f

    private const val SCARF_POINTS = 7
    private const val SCARF_LINK = 0.115f
    private const val ARM_X = 0.185f
    private const val LEG_X = 0.088f

    private val joints = RigBuilder()
    private val hips = joints.joint(-1, 0f, 0.92f, 0f)
    private val spine = joints.joint(hips, 0f, 1.02f, 0f)
    private val chest = joints.joint(spine, 0f, 1.16f, 0f)
    private val neck = joints.joint(chest, 0f, 1.35f, 0.005f)
    private val head = joints.joint(neck, 0f, 1.41f, 0f)
    private val armL = joints.joint(chest, -ARM_X, 1.29f, 0f)
    private val foreL = joints.joint(armL, -ARM_X - 0.02f, 1.05f, 0f)
    private val handL = joints.joint(foreL, -ARM_X - 0.03f, 0.82f, 0f)
    private val armR = joints.joint(chest, ARM_X, 1.29f, 0f)
    private val foreR = joints.joint(armR, ARM_X + 0.02f, 1.05f, 0f)
    private val handR = joints.joint(foreR, ARM_X + 0.03f, 0.82f, 0f)
    private val legL = joints.joint(hips, -LEG_X, 0.88f, 0f)
    private val shinL = joints.joint(legL, -LEG_X, 0.49f, 0f)
    private val footL = joints.joint(shinL, -LEG_X, 0.10f, 0f)
    private val legR = joints.joint(hips, LEG_X, 0.88f, 0f)
    private val shinR = joints.joint(legR, LEG_X, 0.49f, 0f)
    private val footR = joints.joint(shinR, LEG_X, 0.10f, 0f)
    private val satchel = joints.joint(hips, -0.17f, 1.04f, 0.05f)
    private val flapFront = joints.joint(hips, 0f, 0.99f, -0.06f)
    private val flapBack = joints.joint(hips, 0f, 0.99f, 0.06f)
    private val scarf = IntArray(SCARF_POINTS).also { ids ->
        for (i in ids.indices) ids[i] = joints.joint(if (i == 0) chest else ids[i - 1], 0.045f, 1.335f - i * SCARF_LINK, 0.115f)
    }
    override val rig = joints.build()

    override fun animator(): Animator = MiraAnimator()

    override fun mesh(): MeshData = MeshBuilder(skinned = true).run {
        legs()
        coat()
        head()
        for (side in intArrayOf(-1, 1)) arm(side)
        satchel()
        scarf()
        boatHook()
        build()
    }

    // --- Model ----------------------------------------------------------------------------------

    private fun MeshBuilder.legs() {
        for (side in intArrayOf(-1, 1)) {
            val x = side * LEG_X
            val leg = if (side < 0) legL else legR
            val shin = if (side < 0) shinL else shinR
            val foot = if (side < 0) footL else footR
            paint(Palette.trousers, 0.85f)
            limb(x, 0.88f, 0f, x, 0.49f, -0.012f, x, 0.13f, 0.008f, 0.088f, 0.062f, 0.050f, leg, shin)
            paint(Palette.leather, 0.5f)
            bind(shin)
            lathe2(x, 0.004f, floatArrayOf(0.050f, 0.06f, 0.058f, 0.14f, 0.066f, 0.27f, 0.072f, 0.315f, 0.072f, 0.315f, 0.060f, 0.330f))
            paint(Palette.leather * 1.5f, 0.55f)
            lathe2(x, 0.004f, floatArrayOf(0.066f, 0.268f, 0.078f, 0.272f, 0.080f, 0.312f, 0.070f, 0.322f))
            bind(foot, shin, 0.15f)
            paint(Palette.leather, 0.5f)
            ellipsoid(x, 0.072f, -0.045f, 0.056f, 0.060f, 0.118f, 14, 9)
            paint(Palette.ink, 0.8f)
            box(x, 0.016f, -0.042f, 0.050f, 0.016f, 0.112f, 0.014f)
        }
    }

    private fun MeshBuilder.lathe2(x: Float, z: Float, profile: FloatArray) = pushed { move(x, 0f, z); lathe(profile, 14) }

    private fun MeshBuilder.coat() {
        // Trunk: hips to shoulders in one skin, soft between the three joints of the back.
        val trunk = floatArrayOf(
            0.142f, 0.955f, 0.146f, 1.00f, 0.142f, 1.05f, 0.150f, 1.12f, 0.163f, 1.20f, 0.166f, 1.26f, 0.150f, 1.315f, 0.105f, 1.35f, 0.055f, 1.37f,
        )
        paint(Palette.petrol, 0.78f)
        pushed {
            scale(1.10f, 1f, 0.78f)
            lathe(trunk, 22) { ring, _, _ ->
                when (ring) {
                    0 -> bind(hips)
                    1 -> bind(hips, spine, 0.5f)
                    2 -> bind(spine)
                    3 -> bind(spine, chest, 0.5f)
                    else -> bind(chest)
                }
            }
        }
        // Skirt: the front and back halves swing with the legs.
        val skirt = floatArrayOf(0.146f, 1.02f, 0.160f, 0.95f, 0.182f, 0.86f, 0.205f, 0.77f, 0.218f, 0.715f)
        paint(Palette.petrol * 0.92f, 0.8f)
        pushed {
            scale(1.08f, 1f, 0.88f)
            // Upside down profile, so walk it from the hem upwards.
            val up = FloatArray(skirt.size) { val i = skirt.size / 2 - 1 - it / 2; skirt[i * 2 + it % 2] }
            lathe(up, 26) { ring, x, z ->
                val t = 1f - ring / 4f
                bindSkirt(x, z, t)
                paint(if (ring == 0) Palette.petrolDark else Palette.petrol * 0.92f, 0.8f)
            }
        }
        // Collar, belt, buttons.
        bind(chest)
        paint(Palette.petrolDark, 0.75f)
        pushed { move(0f, 1.352f, 0.004f); scale(1.05f, 1f, 0.92f); torus(0f, 0f, 0f, 0.078f, 0.026f, 18, 7) }
        bind(hips, spine, 0.4f)
        paint(Palette.leather, 0.5f)
        pushed { scale(1.10f, 1f, 0.80f); lathe(floatArrayOf(0.148f, 0.985f, 0.155f, 0.990f, 0.155f, 1.022f, 0.147f, 1.027f), 22) }
        paint(Palette.brass, 0.3f, metal = true)
        box(0f, 1.006f, -0.124f, 0.026f, 0.021f, 0.008f, 0.005f)
        for (i in 0..3) for (s in intArrayOf(-1, 1)) {
            val y = 1.075f + i * 0.062f
            bind(if (i < 1) spine else chest)
            ellipsoid(s * 0.045f, y, -(0.1105f + 0.013f * min(1f, i * 0.45f)), 0.0115f, 0.0115f, 0.007f, 8, 5)
        }
    }

    private fun MeshBuilder.bindSkirt(x: Float, z: Float, t: Float) {
        val hang = smoothstep(0f, 0.55f, t)
        // Across the seam both halves share the vertex, so the coat never tears.
        if (abs(z) < 0.35f && t > 0.55f) bind(flapFront, flapBack, 0.5f + z / 0.7f)
        else bind(hips, if (z < 0f) flapFront else flapBack, hang * (0.35f + 0.65f * min(1f, abs(z) * 1.6f)))
    }

    private fun MeshBuilder.arm(side: Int) {
        val arm = if (side < 0) armL else armR
        val fore = if (side < 0) foreL else foreR
        val hand = if (side < 0) handL else handR
        paint(Palette.petrol, 0.78f)
        limb(
            side * ARM_X * 0.96f, 1.285f, 0f, side * (ARM_X + 0.02f), 1.05f, 0.006f, side * (ARM_X + 0.03f), 0.875f, 0f,
            0.066f, 0.050f, 0.045f, arm, fore,
        )
        bind(fore)
        paint(Palette.petrolDark, 0.75f)
        pushed { move(side * (ARM_X + 0.029f), 0f, 0f); lathe(floatArrayOf(0.044f, 0.865f, 0.056f, 0.868f, 0.058f, 0.925f, 0.047f, 0.932f), 14) }
        bind(hand)
        paint(Palette.skin, 0.6f)
        val x = side * (ARM_X + 0.031f)
        ellipsoid(x, 0.812f, -0.004f, 0.028f, 0.048f, 0.036f, 10, 7)
        // Curled fingers and a thumb: enough of a grip from three metres away.
        ellipsoid(x - side * 0.016f, 0.780f, -0.014f, 0.027f, 0.026f, 0.034f, 10, 6)
        ellipsoid(x - side * 0.012f, 0.818f, -0.036f, 0.012f, 0.026f, 0.014f, 8, 5)
    }

    private fun MeshBuilder.head() {
        bind(neck)
        paint(Palette.skin * 0.92f, 0.6f)
        pushed { move(0f, 0f, 0.006f); lathe(floatArrayOf(0.052f, 1.32f, 0.047f, 1.37f, 0.052f, 1.43f), 12) }
        bind(head)
        paint(Palette.skin, 0.58f)
        ellipsoid(0f, 1.500f, -0.008f, 0.118f, 0.140f, 0.130f, 22, 14)
        ellipsoid(0f, 1.415f, -0.056f, 0.056f, 0.034f, 0.056f, 12, 8) // chin
        ellipsoid(0f, 1.478f, -0.140f, 0.015f, 0.022f, 0.018f, 8, 6) // nose
        for (s in intArrayOf(-1, 1)) {
            paint(Palette.skin.mix(Palette.coral, 0.35f), 0.6f)
            ellipsoid(s * 0.062f, 1.462f, -0.108f, 0.024f, 0.016f, 0.012f, 8, 5)
            paint(Palette.paper, 0.3f)
            ellipsoid(s * 0.047f, 1.508f, -0.121f, 0.021f, 0.024f, 0.012f, 10, 7)
            paint(Palette.ink, 0.15f)
            ellipsoid(s * 0.046f, 1.507f, -0.128f, 0.0135f, 0.0175f, 0.009f, 10, 7)
            paint(Palette.paper, 0.2f, glow = 0.8f)
            ellipsoid(s * 0.046f - 0.005f, 1.514f, -0.1365f, 0.0038f, 0.0045f, 0.002f, 6, 4)
            paint(Palette.copperHair * 0.55f, 0.8f)
            pushed { move(s * 0.048f, 1.548f, -0.125f); turnZ(-s * 0.12f); box(0f, 0f, 0f, 0.024f, 0.0055f, 0.007f, 0.004f) }
        }
        paint(Palette.coral * 0.55f, 0.5f)
        ellipsoid(0f, 1.438f, -0.121f, 0.023f, 0.005f, 0.008f, 8, 5)
        // Hair: a cap, two side locks, a fringe swept to one side, and the bun.
        paint(Palette.copperHair, 0.42f)
        ellipsoid(0f, 1.545f, 0.024f, 0.136f, 0.128f, 0.142f, 22, 12)
        ellipsoid(0f, 1.470f, 0.052f, 0.118f, 0.100f, 0.098f, 16, 10)
        for (s in intArrayOf(-1, 1)) pushed {
            move(s * 0.114f, 1.500f, -0.048f)
            turnZ(s * 0.10f)
            ellipsoid(0f, 0f, 0f, 0.021f, 0.070f, 0.032f, 9, 7)
        }
        pushed { move(0.030f, 1.590f, -0.096f); turnZ(-0.38f); ellipsoid(0f, 0f, 0f, 0.090f, 0.031f, 0.036f, 14, 8) }
        pushed { move(-0.066f, 1.582f, -0.084f); turnZ(0.70f); ellipsoid(0f, 0f, 0f, 0.050f, 0.024f, 0.034f, 10, 7) }
        pushed {
            move(0f, 1.672f, 0.072f)
            turnX(0.42f)
            ellipsoid(0f, 0f, 0f, 0.070f, 0.058f, 0.070f, 16, 10)
            paint(Palette.copperHair * 1.15f, 0.4f)
            torus(0f, -0.010f, 0f, 0.054f, 0.024f, 16, 7)
            paint(Palette.brass, 0.3f, metal = true)
            rod(-0.105f, 0.012f, 0.012f, 0.105f, -0.010f, -0.012f, 0.007f, 6)
        }
    }

    private fun MeshBuilder.satchel() {
        // The strap runs over the right shoulder, close to the coat.
        paint(Palette.leather * 1.3f, 0.6f)
        bind(chest)
        val strap = floatArrayOf(
            -0.175f, 1.02f, -0.052f, -0.125f, 1.09f, -0.112f, -0.040f, 1.185f, -0.140f, 0.050f, 1.275f, -0.128f, 0.105f, 1.342f, -0.070f,
            0.120f, 1.368f, 0.0f, 0.100f, 1.335f, 0.082f, 0.040f, 1.255f, 0.132f, -0.050f, 1.155f, 0.134f, -0.130f, 1.070f, 0.108f, -0.180f, 1.02f, 0.062f,
        )
        tube(strap, FloatArray(strap.size / 3) { 0.017f }, 6, flat = 0.4f, side = floatArrayOf(0f, 1f, 0f)) { i ->
            val y = strap[i * 3 + 1]
            bind(spine, chest, smoothstep(1.03f, 1.17f, y))
        }
        bind(satchel)
        paint(Palette.mustard, 0.65f)
        box(-0.232f, 0.905f, 0.012f, 0.050f, 0.095f, 0.132f, 0.030f, 0.8f)
        paint(Palette.mustard * 0.82f, 0.6f)
        box(-0.262f, 0.945f, 0.012f, 0.026f, 0.066f, 0.137f, 0.018f)
        paint(Palette.leather, 0.5f)
        for (s in intArrayOf(-1, 1)) box(-0.288f, 0.905f, 0.012f + s * 0.07f, 0.005f, 0.062f, 0.013f, 0.004f)
        paint(Palette.brass, 0.3f, metal = true)
        for (s in intArrayOf(-1, 1)) box(-0.294f, 0.872f, 0.012f + s * 0.07f, 0.005f, 0.014f, 0.019f, 0.004f)
        paint(Palette.paper, 0.7f) // a letter that does not quite fit
        pushed { move(-0.228f, 1.000f, -0.035f); turnX(0.16f); box(0f, 0f, 0f, 0.005f, 0.036f, 0.062f, 0.003f) }
    }

    private fun MeshBuilder.scarf() {
        bind(chest, neck, 0.35f)
        paint(Palette.coral, 0.85f)
        for (k in 0..1) pushed {
            move(0f, 1.365f + k * 0.036f, 0.004f)
            turnZ(if (k == 0) 0.10f else -0.12f)
            scale(1f, 0.82f, 0.96f)
            torus(0f, 0f, 0f, 0.092f - k * 0.008f, 0.037f, 20, 9)
        }
        val perLink = 3
        val rings = (SCARF_POINTS - 1) * perLink + 1
        val points = FloatArray(rings * 3)
        val radii = FloatArray(rings)
        for (i in 0 until rings) {
            points[i * 3] = 0.045f
            points[i * 3 + 1] = 1.335f - i * SCARF_LINK / perLink
            points[i * 3 + 2] = 0.115f
            radii[i] = lerp(0.036f, 0.066f, i / (rings - 1f))
        }
        radii[rings - 1] = 0f
        tube(points, radii, 10, flat = 0.20f) { i ->
            val link = min(SCARF_POINTS - 2, i / perLink)
            bind(scarf[link], scarf[link + 1], (i - link * perLink) / perLink.toFloat())
            // Two pale stripes near the end.
            val stripe = i in rings - 5..rings - 4 || i == rings - 2
            paint(if (stripe) Palette.paper else Palette.coral, 0.85f)
        }
    }

    /** Lies across the palm, pointing forward when the arm hangs. */
    private fun MeshBuilder.boatHook() {
        bind(handR)
        val x = ARM_X + 0.014f
        val y = 0.792f
        paint(Palette.woodLight * 1.15f, 0.6f)
        rod(x, y, 0.42f, x, y, -0.86f, 0.0145f, 8)
        paint(Palette.coral, 0.6f)
        pushed { move(x, y, 0.30f); turnX(HALF_PI); cylinder(0f, -0.05f, 0f, 0.05f, 0.0175f, segments = 10, bevel = 0.004f) }
        paint(Palette.iron * 1.3f, 0.3f, metal = true)
        pushed { move(x, y, -0.83f); turnX(-HALF_PI); lathe(floatArrayOf(0.021f, -0.07f, 0.025f, 0f, 0.017f, 0.06f, 0f, 0.23f), 10) }
        val hook = FloatArray(9 * 3)
        val radii = FloatArray(9)
        for (i in 0..8) {
            val a = i / 8f * 3.7f
            hook[i * 3] = x
            hook[i * 3 + 1] = y - 0.062f + 0.062f * cos(a)
            hook[i * 3 + 2] = -0.875f - 0.062f * sin(a)
            radii[i] = lerp(0.014f, 0.003f, i / 8f)
        }
        tube(hook, radii, 7)
    }

    // --- Movement -------------------------------------------------------------------------------

    private class MiraAnimator : Animator {
        private val cloth = ClothChain(SCARF_POINTS, SCARF_LINK)
        private val bagSwing = Spring(120f, 7f, 0.9f)
        private val bagSide = Spring(110f, 7f, 0.5f)
        private val hem = Spring(90f, 8f, 0.8f)
        private val point = FloatArray(3)
        private val next = FloatArray(3)

        override fun fade(pose: Pose) = when (pose) {
            Pose.ATTACK, Pose.DODGE, Pose.HURT -> 0.05f
            Pose.JUMP, Pose.HANG, Pose.CLIMB -> 0.09f
            Pose.FALL -> 0.20f
            else -> 0.14f
        }

        override fun reset() {
            cloth.reset(); bagSwing.reset(); bagSide.reset(); hem.reset()
        }

        override fun pose(m: MotionInput, out: Pose3) {
            when (m.pose) {
                Pose.IDLE -> if (m.celebrating) celebrate(m, out) else idle(m, out)
                Pose.RUN -> run(m, out)
                Pose.JUMP -> jump(m, out)
                Pose.FALL -> fall(m, out)
                Pose.HANG -> hang(m, out)
                Pose.CLIMB -> climb(m, out)
                Pose.DODGE -> roll(m, out)
                Pose.ATTACK -> strike(m, out)
                Pose.HURT -> hurt(m, out)
                Pose.DEAD -> collapse(m, out)
            }
            // The coat opens for whichever leg is ahead.
            val ahead = max(out.angles[legL * 3], out.angles[legR * 3])
            val behind = min(out.angles[legL * 3], out.angles[legR * 3])
            val lift = hem.step(m.pushY * -1.2f + m.speed * 4.5f, min(m.dt, 0.033f))
            out.set(flapFront, (ahead * 0.66f).coerceIn(-0.2f, 1.25f))
            out.set(flapBack, (behind * 0.62f - max(0f, lift) * 0.55f).coerceIn(-1.1f, 0.3f))
            val step = min(m.dt, 0.033f)
            val run = if (m.pose == Pose.RUN) sin(m.stride * 2f) * 9f else 0f
            out.set(satchel, bagSwing.step(m.pushZ * 1.6f + run, step), 0f, bagSide.step(m.pushX * -0.9f + m.turnRate * 2.5f, step) - 0.03f)
        }

        /** Staff arm resting: elbow bent so the hook stands beside the shoulder. */
        private fun carry(out: Pose3, swing: Float) {
            out.set(armR, 0.02f + swing * 0.30f, -0.10f, 0.16f)
            out.set(foreR, 1.42f + swing * 0.12f)
            out.set(handR, 0.10f, 0f, -0.05f)
        }

        private fun idle(m: MotionInput, out: Pose3) {
            val breath = sin(m.clock * 1.9f)
            val sway = sin(m.clock * 0.8f)
            out.y = -0.008f + breath * 0.004f
            out.x = sway * 0.010f
            out.set(hips, 0f, 0.10f, sway * 0.018f)
            out.set(spine, 0.02f, -0.02f, -sway * 0.025f)
            out.set(chest, 0.015f + breath * 0.018f, -0.04f)
            out.set(neck, -0.02f)
            out.set(head, 0.02f + breath * 0.010f, 0.16f * sin(m.clock * 0.43f) - 0.05f, sway * 0.03f)
            out.set(armL, 0.06f + breath * 0.02f, 0f, -0.14f)
            out.set(foreL, 0.26f)
            carry(out, breath * 0.05f)
            out.set(legL, 0.07f, 0f, -0.04f); out.set(shinL, -0.07f)
            out.set(legR, -0.04f, -0.12f, 0.07f); out.set(shinR, -0.05f); out.set(footR, 0.06f)
        }

        private fun celebrate(m: MotionInput, out: Pose3) {
            idle(m, out)
            val up = smoothstep(0.1f, 0.6f, m.time)
            out.set(armR, 2.75f * up, 0f, 0.22f)
            out.set(foreR, 0.25f + 1.1f * (1f - up))
            out.set(handR, -1.35f * up)
            out.set(head, 0.32f * up, 0.1f)
            out.set(chest, 0.14f * up)
        }

        private fun run(m: MotionInput, out: Pose3) {
            val effort = (m.speed / 6f).coerceIn(0.35f, 1.1f)
            val s = sin(m.stride)
            val c = cos(m.stride)
            out.y = -0.045f + 0.055f * abs(c) * effort
            out.set(hips, -0.08f * effort, 0.16f * s * effort, 0.04f * c)
            out.set(spine, -0.10f * effort, -0.10f * s * effort)
            out.set(chest, -0.10f * effort, -0.18f * s * effort, -0.03f * c - 0.05f * m.turnRate.coerceIn(-3f, 3f))
            out.set(neck, 0.10f * effort)
            out.set(head, 0.14f * effort, 0.12f * s * effort)
            leg(out, legL, shinL, footL, s, c, effort)
            leg(out, legR, shinR, footR, -s, -c, effort)
            out.set(armL, -0.95f * s * effort + 0.10f, 0f, -0.16f)
            out.set(foreL, 1.35f - 0.35f * s * effort)
            carry(out, 1.5f * s * effort)
        }

        private fun leg(out: Pose3, leg: Int, shin: Int, foot: Int, s: Float, c: Float, effort: Float) {
            out.set(leg, (0.98f * s + 0.16f) * effort)
            out.set(shin, -(0.22f + 1.45f * max(0f, c) * (0.65f + 0.35f * -s)) * effort)
            out.set(foot, (0.18f * s - 0.55f * max(0f, -s) * max(0f, c)) * effort)
        }

        private fun jump(m: MotionInput, out: Pose3) {
            val u = smoothstep(0f, 0.16f, m.time)
            out.set(hips, -0.10f)
            out.set(spine, -0.04f + 0.08f * u)
            out.set(chest, 0.10f * u, 0.12f)
            out.set(head, 0.18f * u)
            out.set(legL, 1.15f * u); out.set(shinL, -1.35f * u); out.set(footL, -0.35f * u)
            out.set(legR, -0.42f * u); out.set(shinR, -0.42f * u); out.set(footR, -0.55f * u)
            out.set(armL, 1.75f * u, 0f, -0.42f); out.set(foreL, 0.75f)
            out.set(armR, -0.45f * u, 0f, 0.55f); out.set(foreR, 1.15f)
        }

        private fun fall(m: MotionInput, out: Pose3) {
            val flap = sin(m.clock * 11f) * 0.10f * smoothstep(0.1f, 0.6f, m.time)
            out.set(hips, -0.06f)
            out.set(chest, -0.06f)
            out.set(head, -0.16f)
            out.set(legL, 0.62f); out.set(shinL, -0.95f); out.set(footL, -0.25f)
            out.set(legR, 0.08f); out.set(shinR, -0.55f); out.set(footR, -0.35f)
            out.set(armL, 0.55f + flap, 0f, -1.25f - flap); out.set(foreL, 0.55f)
            out.set(armR, 0.35f - flap, 0f, 1.05f + flap); out.set(foreR, 0.95f)
        }

        private fun hang(m: MotionInput, out: Pose3) {
            val sway = sin(m.clock * 2.1f) * 0.05f
            val settle = sin(m.time * 9f) * exp(-m.time * 4f) * 0.22f
            out.set(hips, 0.06f + settle * 0.5f, 0f, sway)
            out.set(chest, 0.05f)
            out.set(neck, 0.10f); out.set(head, 0.30f)
            out.set(armL, 2.98f, 0f, -0.05f - sway); out.set(foreL, 0.14f)
            out.set(armR, 2.98f, 0f, 0.05f - sway); out.set(foreR, 0.14f); out.set(handR, -0.2f)
            out.set(legL, 0.20f + settle); out.set(shinL, -0.48f - settle); out.set(footL, -0.45f)
            out.set(legR, 0.04f + settle * 0.7f); out.set(shinR, -0.26f); out.set(footR, -0.5f)
        }

        private fun climb(m: MotionInput, out: Pose3) {
            val t = m.time / 0.45f
            out.set(hips, keys(t, 0f, 0f, 0.45f, -0.55f, 0.75f, -0.35f, 1f, 0f))
            out.set(chest, keys(t, 0f, 0f, 0.45f, -0.25f, 0.8f, -0.10f, 1f, 0f))
            out.set(head, keys(t, 0f, 0.30f, 0.45f, 0.45f, 0.8f, 0.2f, 1f, 0f))
            val arm = keys(t, 0f, 2.95f, 0.35f, 1.75f, 0.70f, 0.30f, 1f, 0.05f)
            out.set(armL, arm, 0f, -0.20f); out.set(foreL, keys(t, 0f, 0.15f, 0.35f, 1.1f, 0.70f, 0.15f, 1f, 0.25f))
            out.set(armR, arm, 0f, 0.20f); out.set(foreR, keys(t, 0f, 0.15f, 0.35f, 1.1f, 0.70f, 0.40f, 1f, 1.3f))
            out.set(legL, keys(t, 0f, 0.2f, 0.45f, 1.70f, 0.75f, 1.10f, 1f, 0.05f))
            out.set(shinL, keys(t, 0f, -0.45f, 0.45f, -1.95f, 0.75f, -1.25f, 1f, -0.05f))
            out.set(legR, keys(t, 0f, 0f, 0.45f, 0.10f, 0.75f, 0.60f, 1f, 0f))
            out.set(shinR, keys(t, 0f, -0.2f, 0.45f, -0.70f, 0.75f, -1.10f, 1f, -0.05f))
        }

        /** A roll forward around the hips, which drop to half their height. */
        private fun roll(m: MotionInput, out: Pose3) {
            val t = clamp01(m.time / 0.40f)
            val tuck = keys(t, 0f, 0f, 0.22f, 1f, 0.72f, 1f, 1f, 0f)
            out.y = -0.52f * tuck
            out.set(hips, -TAU * smoothstep(0.04f, 0.94f, t))
            out.set(spine, -0.55f * tuck)
            out.set(chest, -0.50f * tuck)
            out.set(neck, -0.35f * tuck); out.set(head, -0.45f * tuck)
            out.set(legL, 2.05f * tuck); out.set(shinL, -2.25f * tuck)
            out.set(legR, 1.85f * tuck); out.set(shinR, -2.15f * tuck)
            out.set(armL, 1.15f * tuck, 0f, 0.25f * tuck); out.set(foreL, 1.45f * tuck + 0.2f)
            out.set(armR, 0.70f * tuck, 0f, 0.10f); out.set(foreR, 1.35f)
        }

        /** The hook comes over the shoulder and lands at 0.16 s, when the simulation counts the hit. */
        private fun strike(m: MotionInput, out: Pose3) {
            val t = m.time
            val turn = keys(t, 0f, 0f, 0.07f, -0.75f, 0.17f, 0.70f, 0.42f, 0.10f)
            out.y = keys(t, 0f, 0f, 0.07f, -0.02f, 0.17f, -0.13f, 0.42f, -0.01f)
            out.z = keys(t, 0f, 0f, 0.07f, 0.05f, 0.17f, -0.10f, 0.42f, 0f)
            out.set(hips, keys(t, 0f, 0f, 0.07f, 0.06f, 0.17f, -0.18f, 0.42f, 0f), turn * 0.45f)
            out.set(spine, keys(t, 0f, 0f, 0.07f, 0.08f, 0.17f, -0.20f, 0.42f, 0f), turn * 0.25f)
            out.set(chest, keys(t, 0f, 0f, 0.07f, 0.12f, 0.17f, -0.22f, 0.42f, 0f), turn * 0.45f)
            out.set(head, 0.08f, -turn * 0.75f)
            out.set(armR, keys(t, 0f, 0.3f, 0.07f, 2.55f, 0.17f, 1.10f, 0.42f, 0.15f), 0f, keys(t, 0f, 0.15f, 0.07f, 0.35f, 0.17f, 0.05f, 0.42f, 0.15f))
            out.set(foreR, keys(t, 0f, 1.4f, 0.07f, 1.35f, 0.17f, 0.12f, 0.42f, 1.3f))
            out.set(handR, keys(t, 0f, 0f, 0.07f, 0.35f, 0.17f, -1.15f, 0.42f, 0.05f))
            out.set(armL, keys(t, 0f, 0f, 0.07f, 0.9f, 0.17f, -0.55f, 0.42f, 0f), 0f, -0.35f); out.set(foreL, 0.85f)
            val lunge = keys(t, 0f, 0f, 0.07f, 0.25f, 0.17f, 1f, 0.42f, 0f)
            out.set(legL, 0.80f * lunge); out.set(shinL, -0.70f * lunge); out.set(footL, 0.05f * lunge)
            out.set(legR, -0.58f * lunge); out.set(shinR, -0.22f * lunge); out.set(footR, 0.30f * lunge)
        }

        private fun hurt(m: MotionInput, out: Pose3) {
            val k = exp(-m.time * 5f) * smoothstep(0f, 0.04f, m.time)
            idle(m, out)
            out.y -= 0.06f * k
            out.add(hips, 0.25f * k)
            out.add(chest, 0.45f * k, 0.25f * k)
            out.add(head, -0.50f * k)
            out.add(armL, 0.75f * k, 0f, -0.95f * k)
            out.add(armR, 0.35f * k, 0f, 0.80f * k)
            out.add(legL, 0.55f * k); out.add(shinL, -0.60f * k)
            out.add(legR, -0.25f * k); out.add(shinR, -0.35f * k)
        }

        private fun collapse(m: MotionInput, out: Pose3) {
            val knees = smoothstep(0f, 0.35f, m.time)
            val down = smoothstep(0.25f, 0.85f, m.time)
            out.y = -0.40f * knees - 0.40f * down
            out.z = -0.10f * down
            out.set(hips, -1.45f * down, 0f, 0.12f * down)
            out.set(chest, -0.20f * knees + 0.15f * down, 0.2f * down)
            out.set(head, -0.35f * knees + 0.25f * down, 0.75f * down)
            out.set(legL, lerp(0.75f * knees, 0.08f, down)); out.set(shinL, -1.7f * knees + 1.55f * down)
            out.set(legR, lerp(0.55f * knees, 0.22f, down), 0f, 0.12f * down); out.set(shinR, -1.6f * knees + 1.1f * down)
            out.set(armL, 0.4f * knees + 1.5f * down, 0f, -0.35f - 0.5f * down); out.set(foreL, 0.5f)
            out.set(armR, 0.3f * knees + 0.9f * down, 0f, 0.35f + 0.3f * down); out.set(foreR, lerp(1.2f, 0.35f, down))
        }

        override fun follow(m: MotionInput, skeleton: Skeleton) {
            skeleton.point(chest, 0.045f, 1.335f, 0.115f, point)
            m.toWorld(point)
            val gust = 0.6f + 0.4f * sin(m.clock * 1.7f) + 0.3f * sin(m.clock * 4.3f)
            var step = min(m.dt, 0.05f)
            // Two half steps keep the cloth calm at low frame rates.
            val passes = if (step > 0.018f) 2 else 1
            step /= passes
            for (i in 0 until passes) {
                cloth.step(
                    point[0], point[1], point[2], m.x, m.z, 0.15f,
                    2.6f * gust + sin(m.clock * 7f) * 0.8f, 1.3f * gust, 1.4f * gust + cos(m.clock * 6f) * 0.8f, 8f, step,
                )
            }
            for (i in 0 until SCARF_POINTS) {
                val a = min(i, SCARF_POINTS - 2)
                next[0] = cloth.x(a + 1); next[1] = cloth.y(a + 1); next[2] = cloth.z(a + 1)
                m.toModel(next)
                point[0] = cloth.x(a); point[1] = cloth.y(a); point[2] = cloth.z(a)
                m.toModel(point)
                val dx = next[0] - point[0]; val dy = next[1] - point[1]; val dz = next[2] - point[2]
                if (i == a) skeleton.hang(scarf[i], point[0], point[1], point[2], dx, dy, dz)
                else skeleton.hang(scarf[i], next[0], next[1], next[2], dx, dy, dz)
            }
        }
    }

}
