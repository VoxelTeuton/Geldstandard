package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Direktes Packen im Landschafts-Worker ohne temporäre Vertex-Objekte. */
internal class LandschaftsPuffer(mesh: GelaendeMeshDaten) {
    private val geometry: Geometry
    init {
        val data = ByteBuffer.allocate(mesh.ecken.size * 32).order(ByteOrder.nativeOrder())
        for ((p,n) in mesh.ecken) {
            data.putFloat(p.x).putFloat(p.y).putFloat(p.z)
            data.putFloat(n.x).putFloat(n.y).putFloat(n.z)
            data.putFloat(p.x).putFloat(p.z)
        }
        geometry = Geometry(bytes = data.array(), indices = mesh.indizes.toIntArray())
    }

    fun knoten(material: MaterialInstance) = GeometryNode(geometry, material)
}
