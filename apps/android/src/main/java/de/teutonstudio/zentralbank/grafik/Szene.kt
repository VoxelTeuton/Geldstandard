package de.teutonstudio.zentralbank.grafik

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import dev.romainguy.kotlin.math.Quaternion
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject

internal object Rust3D {
    init { System.loadLibrary("brett3d") }
    external fun camera(input: FloatArray, result: FloatArray)
    external fun open()
    external fun close()
    external fun upload(id: Int, kind: Int, a: Int, b: Int, bytes: ByteArray, indices: IntArray)
    external fun frame(input: FloatArray, updates: ByteBuffer, count: Int): Int
}

private val ids = AtomicInteger()
private val emptyBytes = ByteArray(0)
private val emptyIndices = IntArray(0)
internal class Geometry(val kind: Int = 0, val a: Int = 0, val b: Int = 0,
                        val bytes: ByteArray = emptyBytes, val indices: IntArray = emptyIndices) {
    val id = ids.incrementAndGet()
    data class Vertex(val position: Position, val normal: Direction = Direction(y = 1f),
                      val uvCoordinate: UvCoordinate? = null)
    companion object {
        fun mesh(vertices: List<Vertex>, indices: List<Int>): Geometry {
            val data = ByteBuffer.allocate(vertices.size * 32).order(ByteOrder.nativeOrder())
            for ((p,n,uv) in vertices) {
                data.putFloat(p.x).putFloat(p.y).putFloat(p.z)
                data.putFloat(n.x).putFloat(n.y).putFloat(n.z)
                data.putFloat(uv?.x ?: 0f).putFloat(uv?.y ?: 0f)
            }
            return Geometry(bytes = data.array(), indices = indices.toIntArray())
        }
    }
}

internal enum class Shader(val code: Int) {
    LIT(0), UNLIT(1), MODEL(2), WATER(3), OCEAN(5), FOAM(6), FLOOD(7), PATH(8), BEAM(9), SPOT(11)
}

internal class MaterialInstance(val shader: Shader, var color: Color = Color.White,
                                val metallic: Float = 0f, val roughness: Float = .8f,
                                val mode: Float = 0f) {
    var value = 0f
}
internal class MaterialLoader(val engine: Engine) {
    fun createColorInstance(color: Color, metallic: Float = 0f, roughness: Float = .8f) =
        MaterialInstance(Shader.LIT, color, metallic, roughness)
    fun createUnlitColorInstance(color: Color) = MaterialInstance(Shader.UNLIT, color)
}

internal class ModelLoader(private val context: Context) {
    private val cache = mutableMapOf<String, Geometry>()
    fun createModelInstance(path: String) = cache.getOrPut(path) {
        Geometry(kind = 1, bytes = context.assets.open(path).use { it.readBytes() })
    }
}

/** Only interactive cutscenes need the clip length on Android. Decode the
 * accessors' time bounds from the header, never the animation curves. */
internal val Geometry.duration: Float
    get() {
        val length = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        val header = JSONObject(String(bytes, 20, length, Charsets.UTF_8))
        val samplers = header.optJSONArray("animations")?.optJSONObject(0)?.getJSONArray("samplers") ?: return 0f
        val accessors = header.getJSONArray("accessors")
        return (0 until samplers.length()).maxOfOrNull { i ->
            accessors.getJSONObject(samplers.getJSONObject(i).getInt("input")).getJSONArray("max").getDouble(0).toFloat()
        } ?: 0f
    }

internal class Light {
    var intensity = 12000f
    var color = Color.White
    var lightDirection = Direction(-.45f, -.8f, -.4f)
}

/** The UI thread only submits changed nodes. Matching layout in scene::Update. */
internal class GeometryNode(val geometry: Geometry?, val materialInstance: MaterialInstance? = null) {
    val id = ids.incrementAndGet()
    var parent = 0
    var position = Position()
    var rotation = Rotation()
    var orientation: Quaternion? = null
    var scale = Scale(1f)
    var isVisible = true
    var isShadowCaster = true
    var turret = 0f
    var time = 0f
    var mode: Float? = null
    var tint: Color? = null
    var priority = 7f
    var onFrame: ((Long) -> Unit)? = null
    private val last = ByteBuffer.allocate(STRIDE).order(ByteOrder.nativeOrder())
    private var initialized = false

    fun encode(): ByteBuffer {
        val m = materialInstance
        val c = tint ?: m?.color ?: Color.White
        val q = orientation
        val param = when (m?.shader) {
            Shader.FLOOD, Shader.PATH -> m.value
            else -> if (isShadowCaster) 1f else 0f
        }
        last.clear()
        last.putInt(id).putInt(parent).putInt(geometry?.id ?: 0).putInt(m?.shader?.code ?: 0)
        last.putFloat(position.x).putFloat(position.y).putFloat(position.z).putFloat(turret)
        if (q != null) last.putFloat(q.x).putFloat(q.y).putFloat(q.z).putFloat(q.w)
        else last.putFloat(rotation.x).putFloat(rotation.y).putFloat(rotation.z).putFloat(2f)
        last.putFloat(scale.x).putFloat(scale.y).putFloat(scale.z).putFloat(time)
        last.putFloat(c.red).putFloat(c.green).putFloat(c.blue).putFloat(c.alpha)
        last.putFloat(m?.metallic ?: 0f).putFloat(if (m?.shader == Shader.PATH) priority else m?.roughness ?: 0f)
        last.putFloat(mode ?: m?.mode ?: 0f).putFloat(if (isVisible) param else -1f)
        last.flip()
        initialized = true
        return last
    }
    companion object { const val STRIDE = 96 }
}

internal class Engine {
    val materialLoader = MaterialLoader(this)
    val main = Light()
    val fill = Light().apply { intensity = 1800f; lightDirection = Direction(.6f,-.5f,.5f) }
    var sky = Color.Transparent
    var ambient = 7500f
    var darkness = 0f
    var night = 0f
    var phase = 0f
    var shadows = false
    var simple = false
    val primitives = mutableMapOf<Triple<Int,Int,Int>, Geometry>()
    val nodes = linkedMapOf<Int, GeometryNode>()
    val changes = linkedSetOf<Int>()
    val animated = linkedSetOf<GeometryNode>()
    val references = mutableMapOf<Geometry, Int>()
    val uploads = linkedSetOf<Geometry>()
    val deletes = linkedSetOf<Int>()
    var wake: (() -> Unit)? = null

    fun attach(node: GeometryNode, parent: Int) {
        node.parent = parent
        nodes[node.id] = node
        node.geometry?.let { g ->
            if (references.getOrDefault(g, 0) == 0 && !deletes.remove(g.id)) uploads.add(g)
            references[g] = references.getOrDefault(g, 0) + 1
        }
        if (node.onFrame != null || node.time < 0f) animated.add(node)
        changed(node)
    }
    fun detach(node: GeometryNode) {
        if (nodes.remove(node.id) == null) return
        animated.remove(node)
        node.geometry?.let { g ->
            val n = references.getValue(g) - 1
            if (n > 0) references[g] = n
            else {
                references.remove(g)
                if (!uploads.remove(g)) deletes.add(g.id)
            }
        }
        changed(node)
    }
    fun changed(node: GeometryNode) {
        changes.add(node.id)
        wake?.invoke()
    }
    fun restore() {
        deletes.clear()
        uploads.addAll(references.keys)
        changes.addAll(nodes.keys)
    }
    fun prepare(nanos: Long, packet: Packet) {
        for (n in animated) {
            val tick = n.onFrame ?: continue
            tick(nanos)
            changes.add(n.id)
            if (n.parent != 0) changes.add(n.parent)
        }
        packet.ensureCapacity(changes.size)
        val out = packet.commands
        for (id in changes) {
            val n = nodes[id]
            if (n == null) {
                val end = out.position() + GeometryNode.STRIDE
                out.putInt(id).putInt(0).putInt(0).putInt(-1)
                out.position(end)
            } else out.put(n.encode())
        }
        changes.clear()
        packet.add.addAll(uploads)
        packet.remove.addAll(deletes)
        uploads.clear()
        deletes.clear()
    }
}

internal class Packet {
    val args = FloatArray(48)
    val add = ArrayList<Geometry>()
    val remove = ArrayList<Int>()
    var commands: ByteBuffer = ByteBuffer.allocateDirect(4096).order(ByteOrder.nativeOrder())
        private set
    fun ensureCapacity(count: Int) {
        val size = count * GeometryNode.STRIDE
        if (commands.capacity() < size) commands = ByteBuffer.allocateDirect(size + size/2).order(ByteOrder.nativeOrder())
        commands.clear()
    }
    fun render(): Int {
        for (id in remove) Rust3D.upload(id, -1, 0, 0, emptyBytes, emptyIndices)
        for (g in add) Rust3D.upload(g.id, g.kind, g.a, g.b, g.bytes, g.indices)
        remove.clear()
        add.clear()
        return Rust3D.frame(args, commands, commands.position()/GeometryNode.STRIDE)
    }
}
