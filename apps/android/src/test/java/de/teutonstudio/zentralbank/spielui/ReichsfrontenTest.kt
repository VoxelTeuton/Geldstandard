package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import org.junit.Assert.*
import org.junit.Test

class ReichsfrontenTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val hex=KartenHexagon(radius=9)
    private val markt=Bau(1,a,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0))
    private val anderer=markt.copy(id=2,besitzer=b,ecke=KartenEcke(10,0))
    private val gruppe=(3..5).map { Truppe(it,b,Fahrzeug.RITTER,KartenEcke(6,0)) }
    private val k=Kapitelstand(reiche=mapOf(a to Reich(), b to Reich(), c to Reich()),
        bauten=listOf(markt,anderer),kriege=listOf(Krieg(b,a)),
        truppen=gruppe+Truppe(6,a,Fahrzeug.RITTER,KartenEcke(2,0))+
            Truppe(7,c,Fahrzeug.PANZER,KartenEcke(-2,0)))
    private val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"),Spieler(c,"Cara")),
        aktiverSpieler=c,kapitel=k,karte=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) }))

    @Test fun vordersteKanteWieAufDemBrettUndDreiRitterAlsEineGruppe() {
        val brett=z.kapitelbrett()
        val lage=z.reichslage(a,brett)
        val front=frontverlaeufe(brett,listOf(Konflikt(b,a)),0,null,k).single()
        assertTrue(lage.fronten.isNotEmpty())
        assertEquals(front.grenzen.minOf { minOf(markt.ecke!!.gitterAbstand(it.kante.anfang),
            markt.ecke!!.gitterAbstand(it.kante.ende)) },lage.fronten.first().abstand!!.kanten)
        assertTrue(lage.fronten.all { e -> e.spieler==b && front.grenzen.any { KartenOrt.Kante(it.kante)==e.ort } })
        assertEquals(gruppe,lage.feinde.single().truppen)
        assertEquals(Standortabstand(markt,3),lage.feinde.single().abstand)
        assertEquals(3,lage.staerke)
        assertTrue(lage.partner.isEmpty())
        assertEquals(Reichslage(),z.reichslage(c))
    }

    @Test fun schutzbuendnisImFriedenBleibtSichtbarUndVerwendetJeweilsDenNaechstenOrt() {
        val steg=markt.copy(id=8,typ=BauteilTyp.HAFEN,ecke=KartenEcke(8,0))
        val stand=k.copy(kriege=emptyList(),schutzbuendnisse=setOf(SpielerPaar.aus(a,b)),
            bauten=k.bauten+steg+steg.copy(id=9,ecke=KartenEcke(6,0),zerstoert=true))
        val lage=z.copy(kapitel=stand).reichslage(a)
        assertFalse(lage.imKrieg)
        assertTrue(lage.feinde.isEmpty())
        val partner=lage.partner.single()
        assertTrue(partner.schutzbuendnis)
        assertEquals(anderer,partner.standort)
        assertEquals(Standortabstand(steg,1),partner.abstand)
        assertEquals("1 Kante",partner.abstand!!.text)
        assertEquals(gruppe,partner.truppen.single().truppen)
        assertEquals(Standortabstand(steg,1),partner.truppen.single().abstand)
        val leer=z.copy(kapitel=stand.copy(bauten=listOf(markt),truppen=emptyList())).reichslage(a)
        assertEquals(b,leer.partner.single().spieler)
        assertNull(leer.partner.single().standort)
        assertTrue(leer.partner.single().truppen.isEmpty())
    }

    @Test fun internationaleAllianzTrenntPartnerUndAngreiferAuchOhneLandfront() {
        val stand=k.copy(kriege=listOf(Krieg(b,a,true),Krieg(b,c,true)),bauten=emptyList())
        val lage=z.copy(kapitel=stand,karte=z.karte!!.copy(gelaendefelder=emptyList())).reichslage(a)
        assertEquals(setOf(b),lage.ohneLandfront)
        assertEquals(b,lage.feinde.single().spieler)
        assertNull(lage.feinde.single().abstand)
        assertFalse(lage.partner.single().schutzbuendnis)
        assertEquals(c,lage.partner.single().truppen.single().spieler)
    }

    @Test fun kugelMisstBisZumNahenEndeDerSeekanteUndSortiertNachEntfernung() {
        val netz=Kugelnetz.R30
        val f=netz.feld(103)
        val start=f.ecken().first()
        val e=f.ecken()[1]
        val fern=benachbarteEcken(e).first { start.gitterAbstand(it)==2L }
        val kante=KartenKante.zwischen(e,fern)
        val ort=markt.copy(ecke=start)
        val schiff=Truppe(10,b,Fahrzeug.KRIEGSSCHIFF,fern,kante=kante)
        val welt=Spielkarte(id="r30",name="R30",hexagon=KartenHexagon(radius=netz.seite,kugel=true),
            gelaendefelder=listOf(GelaendeFeld(f,GelaendeTyp.EBENE)))
        val stand=k.copy(bauten=listOf(ort),truppen=listOf(gruppe.first().copy(ecke=fern),schiff))
        val lage=z.copy(karte=welt,kapitel=stand).reichslage(a)
        assertEquals(listOf(1L,2L),lage.feinde.map { it.abstand!!.kanten })
        assertEquals(KartenOrt.Kante(kante),lage.feinde.first().ort)
    }

    @Test fun getrennteAbschnitteMitJeZweiUfernBleibenGetrennt() {
        val luecken=setOf(angrenzendeFelder(KartenEcke(-8,0)).first(),angrenzendeFelder(KartenEcke(8,0)).first())
        val grenzen=luecken.flatMap { f ->
            listOf(FrontKante(f.kanten()[0],f,a,false),FrontKante(f.kanten()[1],f,b,false))
        }
        val teile=Frontverlauf(grenzen,luecken).abschnitte()
        assertEquals(listOf(2,2),teile.map { it.size })
        assertEquals(grenzen.map { it.kante }.toSet(),teile.flatten().toSet())
    }
}
