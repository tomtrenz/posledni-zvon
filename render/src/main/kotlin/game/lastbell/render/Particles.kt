package game.lastbell.render

import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Everything a new particle needs. One shared object is refilled for each [ParticlePool.spawn]. */
internal class ParticleSeed {
    var shape = ParticleShape.PUFF
    var x = 0f; var y = 0f; var z = 0f
    var vx = 0f; var vy = 0f; var vz = 0f
    var life = 1f
    var size = 0.1f
    var grow = 0f
    var gravity = 0f
    var drag = 0f
    var spin = 0f
    var red = 1f; var green = 1f; var blue = 1f
    /** 1 covers what is behind it, 0 only adds light. */
    var cover = 1f
    var opacity = 1f
    /** Seconds before it appears. */
    var delay = 0f

    fun color(c: Rgb, strength: Float = 1f) { red = c.r * strength; green = c.g * strength; blue = c.b * strength }

    fun reset(shape: ParticleShape, x: Float, y: Float, z: Float) {
        this.shape = shape
        this.x = x; this.y = y; this.z = z
        vx = 0f; vy = 0f; vz = 0f
        life = 1f; size = 0.1f; grow = 0f; gravity = 0f; drag = 0f; spin = 0f
        red = 1f; green = 1f; blue = 1f
        cover = 1f; opacity = 1f; delay = 0f
    }
}

/** A fixed number of particles in flat arrays. When full, new ones replace the oldest slots. */
internal class ParticlePool(val capacity: Int) {
    private val shape = IntArray(capacity)
    private val px = FloatArray(capacity); private val py = FloatArray(capacity); private val pz = FloatArray(capacity)
    private val vx = FloatArray(capacity); private val vy = FloatArray(capacity); private val vz = FloatArray(capacity)
    private val age = FloatArray(capacity)
    private val life = FloatArray(capacity) // zero marks a free slot
    private val size = FloatArray(capacity); private val grow = FloatArray(capacity)
    private val gravity = FloatArray(capacity); private val drag = FloatArray(capacity)
    private val turn = FloatArray(capacity); private val spin = FloatArray(capacity)
    private val red = FloatArray(capacity); private val green = FloatArray(capacity); private val blue = FloatArray(capacity)
    private val cover = FloatArray(capacity); private val opacity = FloatArray(capacity)
    private var cursor = 0
    private val random = Random(5)
    private val quads = FloatArray(capacity * 4 * FLOATS)

    val seed = ParticleSeed()

    fun random(): Float = random.nextFloat()
    fun signed(): Float = random.nextFloat() * 2f - 1f

    fun clear() = life.fill(0f)

    fun spawn() {
        val i = cursor
        cursor = (cursor + 1) % capacity
        val s = seed
        shape[i] = s.shape.ordinal
        px[i] = s.x; py[i] = s.y; pz[i] = s.z
        vx[i] = s.vx; vy[i] = s.vy; vz[i] = s.vz
        age[i] = -s.delay
        life[i] = max(0.02f, s.life)
        size[i] = s.size; grow[i] = s.grow
        gravity[i] = s.gravity; drag[i] = s.drag
        spin[i] = s.spin
        turn[i] = if (s.spin != 0f) random.nextFloat() * TAU else 0f
        red[i] = s.red; green[i] = s.green; blue[i] = s.blue
        cover[i] = s.cover; opacity[i] = s.opacity
    }

    fun step(dt: Float, waterY: Float) {
        for (i in 0 until capacity) {
            if (life[i] <= 0f) continue
            age[i] += dt
            if (age[i] < 0f) continue
            if (age[i] >= life[i]) { life[i] = 0f; continue }
            val keep = exp(-drag[i] * dt)
            vx[i] *= keep; vz[i] *= keep
            vy[i] = vy[i] * keep - gravity[i] * dt
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; pz[i] += vz[i] * dt
            size[i] += grow[i] * dt
            turn[i] += spin[i] * dt
            if (py[i] < waterY - 0.1f && gravity[i] > 1f) life[i] = 0f
        }
    }

    /**
     * Writes one quad per visible particle for a camera with the given right and up axes, and
     * returns how many. [FLOATS] numbers per vertex: position, premultiplied colour, shape and uv.
     */
    fun write(out: FloatBuffer, rx: Float, ry: Float, rz: Float, ux: Float, uy: Float, uz: Float): Int {
        var n = 0
        var count = 0
        for (i in 0 until capacity) {
            if (life[i] <= 0f || age[i] < 0f) continue
            val t = age[i] / life[i]
            // In quickly, out slowly.
            val a = opacity[i] * min(1f, t * 8f) * (1f - t * t)
            val s = max(0.001f, size[i])
            var ax: Float; var ay: Float; var az: Float
            var bx: Float; var by: Float; var bz: Float
            if (shape[i] == ParticleShape.RING.ordinal) {
                ax = s; ay = 0f; az = 0f // rings lie flat
                bx = 0f; by = 0f; bz = -s
            } else {
                var c = cos(turn[i])
                var w = sin(turn[i])
                var length = s
                if (shape[i] == ParticleShape.SPARK.ordinal && spin[i] == 0f) {
                    // Sparks stretch along their path across the screen.
                    val sx = vx[i] * rx + vy[i] * ry + vz[i] * rz
                    val sy = vx[i] * ux + vy[i] * uy + vz[i] * uz
                    val speed = sqrt(sx * sx + sy * sy)
                    if (speed > 0.5f) { c = sx / speed; w = sy / speed; length = s * min(5f, 1f + speed * 0.35f) }
                }
                val thin = if (shape[i] == ParticleShape.SPLINTER.ordinal) 0.28f * s else s
                ax = (rx * c + ux * w) * length; ay = (ry * c + uy * w) * length; az = (rz * c + uz * w) * length
                bx = (ux * c - rx * w) * thin; by = (uy * c - ry * w) * thin; bz = (uz * c - rz * w) * thin
            }
            val u = shape[i] * 2f
            for (corner in 0..3) {
                val x = if (corner == 0 || corner == 3) -1f else 1f
                val y = if (corner < 2) -1f else 1f
                quads[n++] = px[i] + ax * x + bx * y
                quads[n++] = py[i] + ay * x + by * y
                quads[n++] = pz[i] + az * x + bz * y
                quads[n++] = red[i] * a; quads[n++] = green[i] * a; quads[n++] = blue[i] * a
                quads[n++] = cover[i] * a
                quads[n++] = u + if (x > 0f) 1f else 0f
                quads[n++] = if (y > 0f) 1f else 0f
            }
            count++
        }
        out.put(quads, 0, n)
        return count
    }

    companion object { const val FLOATS = 9 }
}
