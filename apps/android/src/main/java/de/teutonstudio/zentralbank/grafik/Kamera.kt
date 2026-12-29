package de.teutonstudio.zentralbank.grafik

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import dev.romainguy.kotlin.math.*

internal typealias Position = Float3
internal typealias Scale = Float3
internal typealias Rotation = Float3
internal typealias Direction = Float3
internal typealias Size = Float3
internal typealias Transform = Mat4
internal typealias UvCoordinate = Float2

/** Rust produces both matrices in one call. Gestures and Compose overlays use
 * the exact same projection as the next GPU frame, even during a resize. */
internal open class CameraNode {
    var position = Position(z = 8f)
    var target = Position()
        private set
    private var up = Direction(y = 1f)
    var near = .05f
    var far = 10_000f
    var viewport = IntSize.Zero
        set(value) {
            if (value != field) {
                field = value
                updateProjection()
            }
        }
    private var lens = floatArrayOf(28f, 1f, 0f, 0f, 0f)
    private var previous: FloatArray? = null
    val matrices = FloatArray(32)
    private lateinit var clip: Mat4
    private lateinit var inverse: Mat4
    val matrix get() = clip

    open fun updateProjection(focalLength: Double = 28.0, near: Float = this.near,
                              far: Float = this.far, aspect: Double = viewport.width.toDouble() / viewport.height) {
        if (aspect.isFinite() && aspect > 0) {
            lens = floatArrayOf(focalLength.toFloat(), aspect.toFloat(), 0f, 0f, 0f)
            refresh()
        }
    }

    fun orthographic(left: Double, right: Double, bottom: Double, top: Double, near: Double, far: Double) {
        lens = floatArrayOf(left.toFloat(), right.toFloat(), bottom.toFloat(), top.toFloat(), 1f)
        this.near = near.toFloat()
        this.far = far.toFloat()
        refresh()
    }

    fun lookAt(targetWorldPosition: Position, upDirection: Direction) {
        target = targetWorldPosition
        up = upDirection
        updateProjection()
    }

    private fun refresh() {
        val args = floatArrayOf(position.x, position.y, position.z, target.x, target.y, target.z,
            up.x, up.y, up.z, lens[0], lens[1], lens[2], lens[3], near, far, lens[4])
        if (args.contentEquals(previous)) return
        Rust3D.camera(args, matrices)
        fun mat(i: Int) = Mat4(
            Float4(matrices[i], matrices[i+1], matrices[i+2], matrices[i+3]),
            Float4(matrices[i+4], matrices[i+5], matrices[i+6], matrices[i+7]),
            Float4(matrices[i+8], matrices[i+9], matrices[i+10], matrices[i+11]),
            Float4(matrices[i+12], matrices[i+13], matrices[i+14], matrices[i+15]),
        )
        clip = mat(0)
        inverse = mat(16)
        previous = args
    }

    fun worldToScreen(p: Position): Offset? {
        if (previous == null || viewport.width == 0 || viewport.height == 0) return null
        val v = clip * Float4(p, 1f)
        if (v.w <= near) return null
        return Offset((.5f + .5f*v.x/v.w)*viewport.width, (.5f - .5f*v.y/v.w)*viewport.height)
    }

    fun screenToRay(x: Float, y: Float): Ray? {
        if (previous == null || viewport.width == 0 || viewport.height == 0) return null
        val p = inverse * Float4(2*x/viewport.width-1, 1-2*y/viewport.height, -1f, 1f)
        val dx = p.x/p.w - position.x
        val dy = p.y/p.w - position.y
        val dz = p.z/p.w - position.z
        val length = kotlin.math.sqrt(dx*dx + dy*dy + dz*dz)
        return Ray(position, Direction(dx/length, dy/length, dz/length))
    }
}
