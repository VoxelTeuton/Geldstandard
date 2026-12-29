package de.teutonstudio.zentralbank.spielbrett

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.VertexBuffer
import io.github.sceneview.math.Direction
import io.github.sceneview.math.normalToTangent
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.safeDestroyIndexBuffer
import io.github.sceneview.safeDestroyVertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Farbige Böden und Vegetation kommen in begrenzten Gruppen direkt zu Filament.
 * Drei Positionswerte und ein normalisiertes 16-Bit-Quaternion je Vertex. */
internal class LandschaftsPuffer(mesh: GelaendeMeshDaten) {
    private val schritt = 3 * Float.SIZE_BYTES + 4 * Short.SIZE_BYTES
    private val punkte = ByteBuffer.allocate(mesh.ecken.size * schritt).order(ByteOrder.nativeOrder())
    // Lange Gebirgsketten teilen Sättel über Gruppengrenzen hinweg.
    private val kurz = mesh.ecken.size <= 65536
    private val indizes = ByteBuffer.allocate(mesh.indizes.size * if (kurz) Short.SIZE_BYTES else Int.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
    private val anzahl = mesh.indizes.size
    private val grenzen: Box

    init {
        val start = mesh.ecken.first().position
        var minX = start.x
        var minY = start.y
        var minZ = start.z
        var maxX = start.x
        var maxY = start.y
        var maxZ = start.z
        for ((p, n) in mesh.ecken) {
            val q = normalToTangent(Direction(n.x, n.y, n.z))
            punkte.putFloat(p.x).putFloat(p.y).putFloat(p.z)
            punkte.putShort(q.x.normiert()).putShort(q.y.normiert()).putShort(q.z.normiert()).putShort(q.w.normiert())
            minX = minOf(minX, p.x)
            minY = minOf(minY, p.y)
            minZ = minOf(minZ, p.z)
            maxX = maxOf(maxX, p.x)
            maxY = maxOf(maxY, p.y)
            maxZ = maxOf(maxZ, p.z)
        }
        grenzen = Box(
            (minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2,
            (maxX - minX) / 2, (maxY - minY) / 2, (maxZ - minZ) / 2,
        )
        if (kurz) for (index in mesh.indizes) indizes.putShort(index.toShort())
        else for (index in mesh.indizes) indizes.putInt(index)
        punkte.flip()
        indizes.flip()
    }

    private fun Float.normiert() = (coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort()

    fun knoten(engine: Engine, material: MaterialInstance): RenderableNode {
        val vb = VertexBuffer.Builder().bufferCount(1).vertexCount(punkte.remaining() / schritt)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, schritt)
            // Für das einfarbige Material genügt die XY-Projektion als UV0 im selben Puffer.
            .attribute(VertexBuffer.VertexAttribute.UV0, 0, VertexBuffer.AttributeType.FLOAT2, 0, schritt)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 0, VertexBuffer.AttributeType.SHORT4, 3 * Float.SIZE_BYTES, schritt)
            .normalized(VertexBuffer.VertexAttribute.TANGENTS)
            .build(engine)
        vb.setBufferAt(engine, 0, punkte)
        val ib = IndexBuffer.Builder().indexCount(anzahl)
            .bufferType(if (kurz) IndexBuffer.Builder.IndexType.USHORT else IndexBuffer.Builder.IndexType.UINT)
            .build(engine)
        ib.setBuffer(engine, indizes)
        return object : RenderableNode(
            engine = engine, primitiveCount = 1, boundingBox = grenzen, materialInstances = listOf(material),
            builder = { geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib) },
        ) {
            override fun destroy() {
                super.destroy()
                engine.safeDestroyVertexBuffer(vb)
                engine.safeDestroyIndexBuffer(ib)
            }
        }
    }
}
