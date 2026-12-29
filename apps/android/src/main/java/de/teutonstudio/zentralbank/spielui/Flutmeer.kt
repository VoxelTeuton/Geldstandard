package de.teutonstudio.zentralbank.spielui

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import io.github.sceneview.SceneScope
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.UvCoordinate
import io.github.sceneview.math.Position
import io.github.sceneview.node.GeometryNode
import kotlin.math.hypot
import kotlin.math.sqrt

internal class Flutmeer(
    val ursprung: BrettPunkt, val laengsmass: Float,
    val ecken: List<Geometry.Vertex>, val indizes: List<Int>,
)

/** Ein Netz für die ganze Bucht. Es setzt sich unter dem Land fort, damit auch der
 * auflaufende und zurückfließende Schwall dieselben Punkte an der Küste benutzt. */
internal fun Spielkarte.flutmeer(raster: Ereignisraster, ufer: BrettPunkt, ziel: BrettPunkt): Flutmeer {
    val wasser=raster.felder.filterTo(hashSetOf()) { it !in landNachPosition || istTeichfeld(it) }
    val nachbarn=raster.felder.flatMap { f -> f.kanten().map { it to f } }.groupBy({ it.first },{ it.second })
    val aussen=nachbarn.filterValues { it.size==1 }.keys
    val kueste=nachbarn.filterValues { it.size==2 && (it[0] in wasser)!=(it[1] in wasser) }.keys
    fun strecken(kanten: Set<KartenKante>)=kanten.map { raster.punkt(it.anfang) to raster.punkt(it.ende) }
    val strand=strecken(kueste)
    val rand=strecken(aussen)
    fun abstand(p: BrettPunkt, linien: List<Pair<BrettPunkt,BrettPunkt>>) =
        sqrt(linien.minOfOrNull { (a,b) -> quadratischerAbstandZuStrecke(p,a,b) } ?: 9f)

    // Auch nach der Globusprojektion trifft die Front bei Bild 62 die Betriebsmitte.
    val d=ziel-ufer
    val richtung=d.einheit()
    val mass=hypot(d.x,d.z)/(GRUNDDREIECK_HOEHE/3f)
    val ecken=mutableListOf<Geometry.Vertex>()
    val indizes=mutableListOf<Int>()
    val punkte=hashMapOf<BrettPunkt,Int>()
    fun punkt(p: BrettPunkt, see: Boolean) = punkte.getOrPut(p) {
        val q=p-ufer
        val x=(q.x*richtung.x+q.z*richtung.z)/mass
        val z=q.z*richtung.x-q.x*richtung.z
        // U ist der vorzeichenbehaftete Uferabstand, V der Abstand zum Ausschnittrand.
        val s=abstand(p,strand)
        val u=when { s<.0001f -> 0f; see -> -s; else -> s }
        ecken.add(Geometry.Vertex(Position(x,0f,z),uvCoordinate=UvCoordinate(u,abstand(p,rand))))
        ecken.lastIndex
    }

    // Gleiche Teilung auf beiden Seiten jeder Kante, einschließlich der projizierten Kugeldreiecke.
    val n=48
    fun zwischen(a: BrettPunkt,b: BrettPunkt,i: Int)=(a*(n-i).toFloat()+b*i.toFloat())*(1f/n)
    for (feld in raster.felder) {
        val (a,b,c)=feld.ecken().map(raster::punkt)
        val see=feld in wasser
        var vorher=IntArray(0)
        for (i in 0..n) {
            val reihe=IntArray(n-i+1) { j ->
                val p=(a*(n-i-j).toFloat()+b*j.toFloat()+c*i.toFloat())*(1f/n)
                punkt(p,see)
            }
            if (i>0) for (j in reihe.indices) {
                indizes.add(vorher[j])
                indizes.add(vorher[j+1])
                indizes.add(reihe[j])
                if (j<reihe.lastIndex) {
                    indizes.add(vorher[j+1])
                    indizes.add(reihe[j+1])
                    indizes.add(reihe[j])
                }
            }
            vorher=reihe
        }
    }
    // Nur an der Schnittkante des Dioramas ist der Wasserkörper von der Seite sichtbar.
    val tiefe=if (hexagon.kugel) AUFLAGEN_HOEHE else MODELL_BODEN_DICKE*gelaendeModellSkalierung
    for (kante in aussen) if (nachbarn.getValue(kante).single() in wasser) {
        val a=raster.punkt(kante.anfang)
        val b=raster.punkt(kante.ende)
        var oben=0
        var unten=0
        for (i in 0..n) {
            val k=punkt(zwischen(a,b,i),true)
            val v=ecken[k]
            ecken.add(v.copy(position=Position(v.position.x,-tiefe,v.position.z)))
            val l=ecken.lastIndex
            if (i>0) indizes.addAll(listOf(oben,unten,k,k,unten,l))
            oben=k
            unten=l
        }
    }
    return Flutmeer(ufer,mass,ecken,indizes)
}

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.Flutwasser(meer: Flutmeer, uhr: Ereignisuhr) {
    val material=remember(materialLoader) {
        materialLoader.createInstance(materialLoader.createMaterial("licht/flut.filamat"))
    }
    val node=remember(engine,meer,material,uhr) {
        val geometrie=Geometry.Builder().vertices(meer.ecken).indices(meer.indizes).build(engine)
        GeometryNode(engine,geometrie,material).apply {
            isShadowCaster=false
            isShadowReceiver=false
            isTouchable=false
            collisionShape=null
            setCulling(false) // Die Höhe des Kamms entsteht erst im Vertexshader.
            onFrame={ nanos -> material.setParameter("bild",uhr.zeit(nanos,0f,4f)*30f) }
        }
    }
    NodeLifecycle(node,content=null)
}
