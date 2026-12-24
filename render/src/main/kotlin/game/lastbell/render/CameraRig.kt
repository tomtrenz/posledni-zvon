package game.lastbell.render

import game.lastbell.core.CameraPose
import game.lastbell.core.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Third-person camera. [CameraPose.yaw] and [CameraPose.pitch] give the direction of view (negative
 * pitch looks down) and [CameraPose.distance] the space behind the player's shoulders.
 */
internal class CameraRig(private val solids: SolidIndex) {
    var eyeX = 0f; private set
    var eyeY = 0f; private set
    var eyeZ = 0f; private set

    /** Column-major camera-to-world matrix. */
    val matrix = Mat4.identity()

    private var focusX = 0f
    private var focusY = 0f
    private var focusZ = 0f
    private var distance = 0f
    private var trauma = 0f
    private var clock = 0f
    private var started = false

    /** 0..1; repeated knocks add up but never exceed 1. */
    fun shake(amount: Float) { trauma = max(trauma, minOf(1f, trauma * 0.5f + amount)) }

    fun cut() { started = false }

    fun update(player: Vec3, pose: CameraPose, waterY: Float, dt: Float) {
        val aimY = player.y + EYE_HEIGHT
        val dx = player.x - focusX
        val dy = aimY - focusY
        val dz = player.z - focusZ
        if (!started || dx * dx + dy * dy + dz * dz > 36f) {
            started = true
            focusX = player.x; focusY = aimY; focusZ = player.z
            distance = pose.distance
        } else {
            focusX = damp(focusX, player.x, 16f, dt)
            focusZ = damp(focusZ, player.z, 16f, dt)
            // Small hops barely lift the view; falls are followed at once.
            focusY = damp(focusY, aimY, if (dy < 0f) 14f else 6.5f, dt)
            focusY = focusY.coerceIn(aimY - 1.5f, aimY + 1.1f)
        }

        val cp = cos(pose.pitch)
        val fx = -sin(pose.yaw) * cp
        val fy = sin(pose.pitch)
        val fz = -cos(pose.yaw) * cp

        val room = solids.sweep(focusX, focusY, focusZ, -fx * pose.distance, -fy * pose.distance, -fz * pose.distance, RADIUS)
        val free = max(MIN_DISTANCE, room * pose.distance)
        // In at once, or the wall would cut through the picture; out gently.
        distance = if (free < distance) damp(distance, free, 28f, dt) else damp(distance, free, 3.5f, dt)
        distance = minOf(distance, free + 0.1f)

        eyeX = focusX - fx * distance
        eyeY = focusY - fy * distance
        eyeZ = focusZ - fz * distance
        // With a wall at her back the view rises over her head instead of going through it.
        val rise = OVERHEAD * (1f - smoothstep(0.7f, 2.4f, distance))
        if (rise > 0.01f) eyeY += rise * solids.sweep(eyeX, eyeY, eyeZ, 0f, rise, 0f, 0.15f)
        eyeY = max(eyeY, waterY + 0.45f)

        clock += dt
        trauma = max(0f, trauma - dt * 1.7f)
        val k = trauma * trauma
        val shakeX = k * 0.045f * (sin(clock * 47f) + 0.6f * sin(clock * 31f + 1f))
        val shakeY = k * 0.040f * (sin(clock * 53f + 2f) + 0.6f * sin(clock * 37f))
        val roll = k * 0.030f * sin(clock * 41f + 4f)
        aim(focusX - eyeX + fx * 2f, focusY - eyeY + fy * 2f, focusZ - eyeZ + fz * 2f, shakeX, shakeY, roll)
    }

    private fun aim(dx: Float, dy: Float, dz: Float, shakeX: Float, shakeY: Float, roll: Float) {
        val l = 1f / kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        var bx = -dx * l; var by = -dy * l; var bz = -dz * l
        if (abs(by) > 0.995f) { by = 0.995f * if (by > 0) 1f else -1f }
        val h = 1f / kotlin.math.sqrt(bx * bx + bz * bz)
        // right = up x back
        val rx = bz * h
        val rz = -bx * h
        val ux = by * rz
        val uy = bz * rx - bx * rz
        val uz = -by * rx
        bx += rx * shakeX + ux * shakeY; by += uy * shakeY; bz += rz * shakeX + uz * shakeY
        val c = cos(roll)
        val s = sin(roll)
        val m = matrix
        // Shake and roll are tiny, so the axes are squared up again from back and up.
        var x0 = rx * c + ux * s; var x1 = uy * s; var x2 = rz * c + uz * s
        val bl = 1f / kotlin.math.sqrt(bx * bx + by * by + bz * bz)
        bx *= bl; by *= bl; bz *= bl
        val d = x0 * bx + x1 * by + x2 * bz
        x0 -= d * bx; x1 -= d * by; x2 -= d * bz
        val xl = 1f / kotlin.math.sqrt(x0 * x0 + x1 * x1 + x2 * x2)
        x0 *= xl; x1 *= xl; x2 *= xl
        m[0] = x0; m[1] = x1; m[2] = x2; m[3] = 0f
        m[4] = by * x2 - bz * x1; m[5] = bz * x0 - bx * x2; m[6] = bx * x1 - by * x0; m[7] = 0f
        m[8] = bx; m[9] = by; m[10] = bz; m[11] = 0f
        m[12] = eyeX; m[13] = eyeY; m[14] = eyeZ; m[15] = 1f
    }

    private companion object {
        const val EYE_HEIGHT = 1.38f
        const val RADIUS = 0.28f
        const val MIN_DISTANCE = 0.12f
        const val OVERHEAD = 0.66f
    }
}
