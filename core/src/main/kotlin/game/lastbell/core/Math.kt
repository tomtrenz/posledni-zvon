package game.lastbell.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Metres, Y up, right-handed. Yaw 0 looks towards -Z; positive yaw turns left. */
data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    val length: Float get() = sqrt(dot(this))
    val horizontal: Vec3 get() = Vec3(x, 0f, z)
    fun normalized(): Vec3 = length.let { if (it < 1e-5f) ZERO else this * (1f / it) }

    companion object {
        val ZERO = Vec3()
        fun fromYaw(yaw: Float) = Vec3(-sin(yaw), 0f, -cos(yaw))
    }
}

data class Aabb(val center: Vec3, val half: Vec3) {
    val min: Vec3 get() = center - half
    val max: Vec3 get() = center + half
    val top: Float get() = center.y + half.y
}
