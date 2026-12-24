package game.lastbell.render

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Vertices and indices laid out for the GPU, with their bounds. Immutable after [MeshBuilder.build]. */
internal class MeshData(
    val vertices: ByteBuffer,
    val vertexCount: Int,
    val indices: ByteBuffer,
    val indexCount: Int,
    val wideIndices: Boolean,
    val skinned: Boolean,
    val min: FloatArray,
    val max: FloatArray,
) {
    companion object {
        const val STRIDE = 32
        const val SKINNED_STRIDE = 40
        const val TANGENT_OFFSET = 12
        const val COLOR_OFFSET = 20
        const val UV_OFFSET = 24
        const val BONE_OFFSET = 32
        const val WEIGHT_OFFSET = 36
    }
}

/**
 * Collects triangles. A small state machine: set the transform, paint and bones, then call shapes.
 *
 * Every vertex carries a colour, an occlusion value and two free numbers whose meaning belongs to
 * the material: see [paint] for painted things and [surface] for level surfaces.
 */
internal class MeshBuilder(private val skinned: Boolean = false) {
    var vertexCount = 0
        private set
    var indexCount = 0
        private set

    private var positions = FloatArray(3 * 1024)
    private var normals = FloatArray(3 * 1024)
    private var colors = FloatArray(4 * 1024)
    private var extras = FloatArray(2 * 1024)
    private var bones = FloatArray(3 * 1024)
    private var indices = IntArray(6 * 1024)

    private var red = 1f
    private var green = 1f
    private var blue = 1f
    var occlusion = 1f
    private var extraX = 0f
    private var extraY = 0f
    private var bone0 = 0
    private var bone1 = 0
    private var weight1 = 0f

    private var matrix = Mat4.identity()
    private val stack = ArrayDeque<FloatArray>()

    // --- State ----------------------------------------------------------------------------------

    /**
     * For the painted material. [glow] multiplies the colour as emitted light; a negative glow is
     * scaled by the material's lamp parameter, so it can be switched and pulsed.
     */
    fun paint(color: Rgb, roughness: Float = 0.7f, metal: Boolean = false, glow: Float = 0f) {
        tint(color)
        extraX = roughness.coerceIn(0f, 1f) + if (metal) 2f else 0f
        extraY = glow
    }

    /** For surface materials. See [SurfaceMark]; [direction] turns wood grain by a quarter. */
    fun surface(tint: Rgb, mark: Float, direction: Float) {
        tint(tint)
        extraX = mark
        extraY = direction
    }

    fun tint(color: Rgb) { red = color.r; green = color.g; blue = color.b }

    fun bind(bone: Int, second: Int = bone, weight: Float = 0f) {
        bone0 = bone; bone1 = second; weight1 = clamp01(weight)
    }

    inline fun pushed(block: MeshBuilder.() -> Unit) {
        push()
        block()
        pop()
    }

    fun push() { stack.addLast(matrix.copyOf()) }
    fun pop() { matrix = stack.removeLast() }

    fun move(x: Float, y: Float, z: Float) = apply(Mat4.identity().also { it[12] = x; it[13] = y; it[14] = z })

    fun scale(x: Float, y: Float = x, z: Float = x) =
        apply(Mat4.identity().also { it[0] = x; it[5] = y; it[10] = z })

    fun turnX(a: Float) = apply(Mat4.identity().also { it[5] = cos(a); it[6] = sin(a); it[9] = -sin(a); it[10] = cos(a) })
    fun turnY(a: Float) = apply(Mat4.identity().also { it[0] = cos(a); it[2] = -sin(a); it[8] = sin(a); it[10] = cos(a) })
    fun turnZ(a: Float) = apply(Mat4.identity().also { it[0] = cos(a); it[1] = sin(a); it[4] = -sin(a); it[5] = cos(a) })

    private fun apply(m: FloatArray) {
        val out = FloatArray(16)
        Mat4.multiply(out, matrix, m)
        matrix = out
    }

    private val mirrored: Boolean
        get() {
            val m = matrix
            return m[0] * (m[5] * m[10] - m[6] * m[9]) - m[4] * (m[1] * m[10] - m[2] * m[9]) +
                m[8] * (m[1] * m[6] - m[2] * m[5]) < 0f
        }

    // --- Geometry -------------------------------------------------------------------------------

    fun vertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Int {
        val i = vertexCount++
        if (vertexCount * 3 > positions.size) growVertices()
        val m = matrix
        positions[i * 3] = m[0] * x + m[4] * y + m[8] * z + m[12]
        positions[i * 3 + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
        positions[i * 3 + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
        // Normals turn with the cofactor matrix, so stretched shapes stay lit correctly.
        val sign = if (mirrored) -1f else 1f
        val wx = ((m[5] * m[10] - m[6] * m[9]) * nx + (m[2] * m[9] - m[1] * m[10]) * ny + (m[1] * m[6] - m[2] * m[5]) * nz) * sign
        val wy = ((m[6] * m[8] - m[4] * m[10]) * nx + (m[0] * m[10] - m[2] * m[8]) * ny + (m[2] * m[4] - m[0] * m[6]) * nz) * sign
        val wz = ((m[4] * m[9] - m[5] * m[8]) * nx + (m[1] * m[8] - m[0] * m[9]) * ny + (m[0] * m[5] - m[1] * m[4]) * nz) * sign
        val l = sqrt(wx * wx + wy * wy + wz * wz)
        val k = if (l < 1e-12f) 0f else 1f / l
        normals[i * 3] = wx * k
        normals[i * 3 + 1] = if (k == 0f) 1f else wy * k
        normals[i * 3 + 2] = wz * k
        colors[i * 4] = red; colors[i * 4 + 1] = green; colors[i * 4 + 2] = blue; colors[i * 4 + 3] = occlusion
        extras[i * 2] = extraX; extras[i * 2 + 1] = extraY
        bones[i * 3] = bone0.toFloat(); bones[i * 3 + 1] = bone1.toFloat(); bones[i * 3 + 2] = weight1
        return i
    }

    /** Counter-clockwise seen from the front. */
    fun triangle(a: Int, b: Int, c: Int) {
        if (indexCount + 3 > indices.size) indices = indices.copyOf(indices.size * 2)
        indices[indexCount++] = a
        indices[indexCount++] = if (mirrored) c else b
        indices[indexCount++] = if (mirrored) b else c
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        triangle(a, b, c)
        triangle(a, c, d)
    }

    private fun growVertices() {
        positions = positions.copyOf(positions.size * 2)
        normals = normals.copyOf(normals.size * 2)
        colors = colors.copyOf(colors.size * 2)
        extras = extras.copyOf(extras.size * 2)
        bones = bones.copyOf(bones.size * 2)
    }

    // --- Reading back, for tests ----------------------------------------------------------------

    fun position(vertex: Int, axis: Int) = positions[vertex * 3 + axis]
    fun normal(vertex: Int, axis: Int) = normals[vertex * 3 + axis]
    fun index(i: Int) = indices[i]

    // --- Output ---------------------------------------------------------------------------------

    fun build(): MeshData {
        check(vertexCount > 0) { "empty mesh" }
        val stride = if (skinned) MeshData.SKINNED_STRIDE else MeshData.STRIDE
        val vertices = ByteBuffer.allocateDirect(vertexCount * stride).order(ByteOrder.nativeOrder())
        val lo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val hi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        val q = FloatArray(4)
        for (i in 0 until vertexCount) {
            for (axis in 0..2) {
                val p = positions[i * 3 + axis]
                vertices.putFloat(p)
                lo[axis] = min(lo[axis], p)
                hi[axis] = max(hi[axis], p)
            }
            normalToQuaternion(normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2], q)
            for (k in 0..2) vertices.putShort((q[k] * 32767f).toInt().toShort())
            vertices.putShort(max(1, (q[3] * 32767f).toInt()).toShort())
            // Square root spends the eight bits where the eye sees them; shaders square it back.
            for (k in 0..2) vertices.put(unorm(sqrt(max(0f, colors[i * 4 + k]))))
            vertices.put(unorm(colors[i * 4 + 3]))
            vertices.putFloat(extras[i * 2]).putFloat(extras[i * 2 + 1])
            if (skinned) {
                vertices.put(bones[i * 3].toInt().toByte()).put(bones[i * 3 + 1].toInt().toByte()).put(0).put(0)
                val w = (bones[i * 3 + 2] * 255f + 0.5f).toInt()
                vertices.put((255 - w).toByte()).put(w.toByte()).put(0).put(0)
            }
        }
        vertices.flip()
        val wide = vertexCount > 65535
        val out = ByteBuffer.allocateDirect(indexCount * if (wide) 4 else 2).order(ByteOrder.nativeOrder())
        for (i in 0 until indexCount) if (wide) out.putInt(indices[i]) else out.putShort(indices[i].toShort())
        out.flip()
        return MeshData(vertices, vertexCount, out, indexCount, wide, skinned, lo, hi)
    }

    private fun unorm(x: Float): Byte = (clamp01(x) * 255f + 0.5f).toInt().toByte()
}

/** Values of the first free number on level surfaces. */
internal object SurfaceMark {
    const val PLAIN = 0f
    /** Wood drawn as boards with grooves, for solids too thick to build from boards. */
    const val GROOVES = 0.15f
    const val CRACKED = 0.4f
    /** Coral paint on an edge that can be grabbed. */
    const val TRIM = 1f
}
