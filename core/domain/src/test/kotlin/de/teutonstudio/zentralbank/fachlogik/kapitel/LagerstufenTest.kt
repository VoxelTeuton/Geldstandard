package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LagerstufenTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val e=KartenEcke(0,0)
    private val innen=angrenzendeFelder(e)
    private val hex=KartenHexagon(radius=6)
    private val welt=Spielkarte(formatVersion=AKTUELLE_KARTEN_FORMAT_VERSION,id="test",name="Land",
        hexagon=hex,gitterringe=true,nahrungskette=true,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,if (it==innen[1]) GelaendeTyp.WALD else GelaendeTyp.EBENE) },
        vorkommen=listOf(RohstoffVorkommen(innen[0],VorkommensArt.LEHM)))
    private val markt=Bau(1,b,BAHNHOF,ecke=e,lager=mapOf(BRETTER to 10,ZIEGEL to 8))
    private val huette=Bau(2,b,LAGER,feld=innen[2],lager=mapOf(NAHRUNG to 19))
    private val k=Kapitelstand(bauten=listOf(markt,huette),nummer=3,reiche=mapOf(a to Reich(),b to Reich()))
    private val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=welt,aktiverSpieler=b,
        zugStatus=ZugStatus(2,b,ZugPhase.Zug),kapitel=k)

    private fun SpielZustand.tue(v: Vorgang): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(Auftrag(v,2)))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }

    @Test fun einDreieckEinBestandUndDreiStufen() {
        val zwei=z.tue(AUSBAU)
        val drei=zwei.tue(AUSBAU)
        assertEquals(listOf(20,40,60),listOf(z,zwei,drei).map { it.kapitel!!.bau(2).platz })
        assertEquals(2,drei.kapitel!!.bauten.size)
        assertEquals(6,drei.kapitel.bau(1).lager[BRETTER])
        assertThrows(IllegalArgumentException::class.java) { drei.tue(AUSBAU) }
        for (alt in listOf(z,zwei,drei)) {
            val stand=alt.kapitel!!
            val hbf=stand.bau(1).copy(typ=HAUPTBAHNHOF,modern=true,lager=markt.lager)
            val gold=alt.copy(kapitel=stand.copy(standard=Standard.GOLDSTANDARD,
                bauten=listOf(hbf,stand.bau(2)),bauverlauf=null))
            assertThrows(IllegalArgumentException::class.java) { gold.tue(AUSBAU) }
            val halle=gold.tue(RENOVIEREN)
            val stock=halle.tue(AUSBAU)
            val voll=stock.tue(AUSBAU)
            assertEquals(listOf(80,120,160),listOf(halle,stock,voll).map { it.kapitel!!.bau(2).platz })
            assertThrows(IllegalArgumentException::class.java) { voll.tue(AUSBAU) }
            val geladen=Json.decodeFromString(SpielZustand.serializer(),Json.encodeToString(SpielZustand.serializer(),voll))
            assertEquals(huette.copy(modern=true,lagerstufe=3),geladen.kapitel!!.bau(2))
            assertEquals(3,geladen.kapitel.bau(1).lager[BRETTER])
        }
    }

    @Test fun empfehlungNurFuerFreieDreiInnenfelder() {
        val start=z.copy(spielabschnitt=Spielabschnitt.RUNDE_NULL,kapitel=k.copy(bauten=emptyList()),
            rundeNullRestbestand=mapOf(b to startgebaeude.associateWith { 1 }))
        assertTrue(e in start.standortempfehlungen())
        val aussen=ringFelder(e).first { e.ring(it)==2 }
        for (feld in listOf(aussen,innen[1])) {
            val karte=welt.copy(vorkommen=listOf(RohstoffVorkommen(feld,VorkommensArt.LEHM)))
            assertFalse(e in start.copy(karte=karte).standortempfehlungen())
        }
        assertTrue(start.copy(kapitel=k).standortempfehlungen().isEmpty())
        assertTrue(start.copy(kapitel=k.copy(bauten=listOf(markt.copy(besitzer=a)))).standortempfehlungen().isEmpty())
        assertTrue(z.standortempfehlungen().isEmpty())
    }
}
