package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot

class FlutmeerTest {
    @Test fun buchtUndAuflaufTeilenAlleInnerenKanten() {
        val (stand,fall)=Ereignisbeispiel.Flutwelle.beispiel(modern=false)
        val ort=stand.ereignisort(fall.betriebe,fall.umgebung,flut=true)
        assertTrue(ort.felder.keys.count { it !in stand.karte!!.landNachPosition }>1)
        assertFalse(ort.gelaende.any { it.asset==SpielbrettModellAsset.GELAENDE_WASSER })
        val meer=requireNotNull(ort.flutmeer)
        val kanten=mutableMapOf<Pair<Int,Int>,Int>()
        for ((a,b,c) in meer.indizes.chunked(3)) {
            if (meer.ecken[a].position.y<0 || meer.ecken[b].position.y<0 || meer.ecken[c].position.y<0) continue
            for ((i,j) in listOf(a to b,b to c,c to a)) {
                val k=minOf(i,j) to maxOf(i,j)
                kanten[k]=kanten.getOrDefault(k,0)+1
            }
        }
        for ((k,zahl) in kanten) {
            val a=meer.ecken[k.first].uvCoordinate!!
            val b=meer.ecken[k.second].uvCoordinate!!
            if (a.y>.0001f || b.y>.0001f) assertEquals("Offene Kante im Meer $k",2,zahl)
        }
        assertTrue(meer.ecken.any { it.uvCoordinate!!.x < -.5f })
        assertTrue(meer.ecken.any { it.uvCoordinate!!.x > .5f })
    }

    @Test fun auchEineEinzelneWasserzelleTrifftDenBetriebAusAllenRichtungen() {
        val (stand,fall)=Ereignisbeispiel.Flutwelle.beispiel(modern=true)
        for (hex in listOf(KartenHexagon(radius=3),KartenHexagon(radius=Kugelnetz.R30.seite,kugel=true))) {
            val feld=if (hex.kugel) Kugelnetz.R30.feld(0) else fall.betriebe.single().feld!!
            val ziel=fall.betriebe.single().copy(feld=feld)
            for (kante in feld.kanten()) {
                val see=angrenzendeFelder(kante).single { it!=feld }
                val welt=Spielkarte(id="ufer",name="Ufer",hexagon=hex,
                    gelaendefelder=hex.felder().filterNot { it==see }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
                val ort=stand.copy(karte=welt).ereignisort(listOf(ziel),flut=true)
                val meer=requireNotNull(ort.flutmeer)
                assertFalse(ort.landschaft.any { it.first==Kugelmeer.farbe })
                assertEquals(ort.kueste,meer.ursprung)
                val d=ort.ziele.single()-meer.ursprung
                assertEquals(hypot(d.x,d.z),2f/3f*meer.laengsmass,.0001f)
                assertTrue(meer.ecken.any { it.position.x<0f && it.uvCoordinate!!.x<-.25f })
                assertTrue(meer.ecken.filter { it.uvCoordinate!!.x<-.01f }.all { it.position.x<0.2f })
            }
        }
    }

    @Test fun nurDieAbgeloesteGischtBleibtEinEigenesModell() {
        val daten=File("src/main/assets/ereignisse/brecher.glb").readBytes()
        val laenge=ByteBuffer.wrap(daten).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        val glb=Json.parseToJsonElement(String(daten,20,laenge,Charsets.UTF_8)).jsonObject
        val knoten=glb.getValue("nodes").jsonArray
        assertTrue(knoten.isNotEmpty() && knoten.all {
            it.jsonObject.getValue("name").jsonPrimitive.content.startsWith("Kammgischt")
        })
        assertTrue(File("../../engine/src/shaders/flut.frag").length()>0)
    }
}
