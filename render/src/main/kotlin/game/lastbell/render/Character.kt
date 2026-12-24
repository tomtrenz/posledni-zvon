package game.lastbell.render

import game.lastbell.core.ActorState
import game.lastbell.core.Pose
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What an animator may know about its body. Filled by [CharacterMotion]; read only for others. */
internal class MotionInput {
    var pose = Pose.IDLE
    /** Seconds in the pose, from the simulation. */
    var time = 0f
    /** Seconds the character has existed, for breathing and wind. */
    var clock = 0f
    var dt = 0f
    var windup = 0f
    /** Smoothed ground speed and the running phase in radians, driven by distance covered. */
    var speed = 0f
    var stride = 0f
    /** Smoothed acceleration in the model's own axes; -z is forward. */
    var pushX = 0f
    var pushY = 0f
    var pushZ = 0f
    var turnRate = 0f
    var celebrating = false
    // Place in the world.
    var x = 0f
    var y = 0f
    var z = 0f
    var yaw = 0f
    var scale = 1f

    /** Turns a model-space point into the world. */
    fun toWorld(p: FloatArray) {
        val c = cos(yaw) * scale
        val s = sin(yaw) * scale
        val px = p[0]
        val pz = p[2]
        p[0] = x + c * px + s * pz
        p[1] = y + scale * p[1]
        p[2] = z - s * px + c * pz
    }

    fun toModel(p: FloatArray) {
        val dx = p[0] - x
        val dz = p[2] - z
        val c = cos(yaw) / scale
        val s = sin(yaw) / scale
        p[0] = c * dx - s * dz
        p[1] = (p[1] - y) / scale
        p[2] = s * dx + c * dz
    }
}

/**
 * A kind of character: its joints, its mesh and how it moves. To add an enemy, write one of these
 * and list it in [Cast].
 */
internal interface CharacterModel {
    val rig: Rig
    val scale: Float
    /** Metres covered by two steps. */
    val strideLength: Float
    /** Height of the middle of the body, for effects. */
    val middle: Float
    fun mesh(): MeshData
    fun animator(): Animator
}

internal interface Animator {
    /** Writes the joint angles for the current pose into [out], which arrives cleared. */
    fun pose(m: MotionInput, out: Pose3)
    /** Seconds over which the given pose fades in. */
    fun fade(pose: Pose): Float
    /** Moves cloth and chains after the skeleton is solved. */
    fun follow(m: MotionInput, skeleton: Skeleton) {}
    fun reset() {}
}

/** Runs one character: measures its motion, mixes poses and solves the skeleton. No Filament here. */
internal class CharacterMotion(model: CharacterModel) {
    val skeleton = Skeleton(model.rig)
    val input = MotionInput().also { it.scale = model.scale }
    private val strideLength = model.strideLength
    private val animator = model.animator()
    private val shown = Pose3(model.rig.size)
    private val from = Pose3(model.rig.size)
    private val target = Pose3(model.rig.size)
    private var fade = 1f
    private var fadeTime = 0.1f
    private var started = false
    private var velocityX = 0f
    private var velocityY = 0f
    private var velocityZ = 0f

    fun update(a: ActorState, dt: Float) {
        val m = input
        val dx = a.position.x - m.x
        val dy = a.position.y - m.y
        val dz = a.position.z - m.z
        val jumped = dx * dx + dy * dy + dz * dz > 9f
        if (!started || jumped) restart(a)
        else if (dt > 1e-4f) measure(dx, dy, dz, wrapAngle(a.yaw - m.yaw), dt)
        m.x = a.position.x; m.y = a.position.y; m.z = a.position.z
        m.yaw = a.yaw
        m.dt = dt
        m.clock += dt
        // The warning builds smoothly but ends at once: the blow must not look late.
        m.windup = if (a.windup > m.windup) damp(m.windup, a.windup, 24f, dt) else a.windup
        if (a.pose == Pose.RUN) m.stride += TAU * m.speed * dt / strideLength
        if (a.pose != m.pose || a.poseTime + 0.02f < m.time) {
            shown.unwind()
            from.copyFrom(shown)
            fade = 0f
            fadeTime = animator.fade(a.pose)
        }
        m.pose = a.pose
        m.time = a.poseTime
        fade = min(1f, fade + dt / fadeTime)

        target.clear()
        animator.pose(m, target)
        if (fade >= 1f) shown.copyFrom(target) else shown.mix(from, target, fade * fade * (3f - 2f * fade))
        skeleton.solve(shown)
        animator.follow(m, skeleton)
    }

    private fun restart(a: ActorState) {
        started = true
        fade = 1f
        velocityX = 0f; velocityY = 0f; velocityZ = 0f
        input.apply {
            speed = 0f; pushX = 0f; pushY = 0f; pushZ = 0f; turnRate = 0f
            pose = a.pose; time = a.poseTime
        }
        animator.reset()
    }

    private fun measure(dx: Float, dy: Float, dz: Float, turn: Float, dt: Float) {
        val m = input
        val vx = dx / dt; val vy = dy / dt; val vz = dz / dt
        val ax = (vx - velocityX) / dt; val ay = (vy - velocityY) / dt; val az = (vz - velocityZ) / dt
        velocityX = vx; velocityY = vy; velocityZ = vz
        val c = cos(m.yaw); val s = sin(m.yaw)
        m.pushX = damp(m.pushX, (c * ax - s * az).coerceIn(-60f, 60f), 14f, dt)
        m.pushY = damp(m.pushY, ay.coerceIn(-60f, 60f), 14f, dt)
        m.pushZ = damp(m.pushZ, (s * ax + c * az).coerceIn(-60f, 60f), 14f, dt)
        m.turnRate = damp(m.turnRate, (turn / dt).coerceIn(-12f, 12f), 12f, dt)
        m.speed = damp(m.speed, sqrt(vx * vx + vz * vz), 16f, dt)
    }
}

/**
 * An arm or a leg through three joints, bending softly at the middle one. [upper] and [lower] are
 * the joints that move its two halves.
 */
internal fun MeshBuilder.limb(
    x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float,
    r0: Float, r1: Float, r2: Float, upper: Int, lower: Int, segments: Int = 12, onRing: ((Float) -> Unit)? = null,
) {
    val rings = 12
    val total = rings + 1 + 4
    val points = FloatArray(total * 3)
    val radii = FloatArray(total)
    val along = FloatArray(total) // -1 at the first joint, 0 at the bend, 1 at the end
    for (i in 0 until total) {
        val k = i - 2
        val s = (-1f + 2f * k / rings).coerceIn(-1f, 1f)
        along[i] = s
        val t = if (s < 0f) s + 1f else s
        val first = s < 0f
        points[i * 3] = if (first) lerp(x0, x1, t) else lerp(x1, x2, t)
        points[i * 3 + 1] = if (first) lerp(y0, y1, t) else lerp(y1, y2, t)
        points[i * 3 + 2] = if (first) lerp(z0, z1, t) else lerp(z1, z2, t)
        radii[i] = if (first) lerp(r0, r1, t) else lerp(r1, r2, t)
    }
    // Round both ends off.
    val down = if (y2 < y0) -1f else 1f
    for (e in 0..1) {
        val outer = if (e == 0) 0 else total - 1
        val inner = if (e == 0) 1 else total - 2
        val r = if (e == 0) r0 else r2
        val away = if (e == 0) -down else down
        points[outer * 3 + 1] += away * r
        points[inner * 3 + 1] += away * r * 0.72f
        radii[outer] = 0f
        radii[inner] = r * 0.70f
    }
    tube(points, radii, segments) { i ->
        bind(upper, lower, smoothstep(-0.34f, 0.34f, along[i]))
        onRing?.invoke(along[i])
    }
}
