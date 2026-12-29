package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KriegsschiffTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val hex=KartenHexagon(radius=6)
    private val welt=Spielkarte(id="test",name="Küste",hexagon=hex,
        gelaendefelder=hex.felder().filter { f -> f.ecken().all { it.y<=0 } }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val lager=mapOf(STAHL to 3,SCHWEROEL to 5)
    private val ort=KartenEcke(0,0)
    private val meer=KartenEcke(1,2)
    private val land=KartenEcke(1,-2)
    private val hafen=Bau(1,a,HAFEN,ecke=ort,modern=true,lager=lager)
    private val ziel=Bau(2,b,HAFEN,ecke=KartenEcke(4,0),modern=true)
    private val stand=Kapitelstand(standard=Standard.GOLDSTANDARD,reiche=mapOf(a to Reich(),b to Reich()),
        nummer=3,bauten=listOf(hafen,ziel),kriege=listOf(Krieg(a,b)))
    private val z=SpielZustand(spieler=listOf(Spieler(a,"Anna",rohstoffe=lager),Spieler(b,"Bert")),
        karte=welt,aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),kapitel=stand)
    private val bauen=Auftrag(EINHEIT,1,ecke=meer,fahrzeug=KRIEGSSCHIFF)

    private fun SpielZustand.buche(a: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(a))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }

    @Test fun kriegsschiffNurAmModernisiertenHafenAufFreierSeekante() {
        assertEquals(listOf(PANZER,PYROMANE,KRIEGSSCHIFF),stand.truppentypenAm(hafen))
        assertTrue(meer in z.aufstellecken(ort,KRIEGSSCHIFF))
        assertFalse(land in z.aufstellecken(ort,KRIEGSSCHIFF))
        for (k in listOf(stand.copy(standard=Standard.ROHSTOFF),stand.copy(bauten=listOf(hafen.copy(modern=false))),
            stand.copy(bauten=listOf(hafen.copy(typ=BAHNHOF))))) {
            assertFalse(KRIEGSSCHIFF in k.truppentypenAm(k.bau(1)))
            assertThrows(IllegalArgumentException::class.java) { z.copy(kapitel=k).buche(bauen) }
        }
        assertThrows(IllegalArgumentException::class.java) { z.buche(bauen.copy(ecke=land)) }
        val neu=z.buche(bauen)
        assertFalse(meer in neu.aufstellecken(ort,KRIEGSSCHIFF))
        assertThrows(IllegalArgumentException::class.java) { neu.buche(bauen) }
        val k=neu.kapitel!!
        assertEquals(KartenKante.zwischen(ort,meer),k.truppen.single().kante)
        assertEquals(3,k.bau(1).lager[SCHWEROEL])
        assertEquals(0,k.bau(1).lager.getOrDefault(STAHL,0))
    }

    @Test fun nurImKriegEndetDerAngriffAufEinSchiffMitBeidseitigemVerlust() {
        val neu=z.buche(bauen)
        val k=neu.kapitel!!
        val ost=KartenKante.zwischen(KartenEcke(3,2),ziel.ecke!!)
        val gegner=Truppe(4,b,KRIEGSSCHIFF,ost.anfang,kante=ost)
        val krieg=k.copy(truppen=k.truppen+gegner,nummer=5)
        val angriff=neu.marschauftrag(k.truppen.single(),KartenOrt.Kante(ost))
        assertThrows(IllegalArgumentException::class.java) {
            neu.copy(kapitel=krieg.copy(kriege=emptyList())).buche(angriff)
        }
        val ende=neu.copy(kapitel=krieg).buche(angriff).kapitel!!
        assertTrue(ende.truppen.isEmpty())
        val e=ende.reiche.getValue(b).kriegsbericht.single() as Kriegsereignis.Gefecht
        assertEquals(e,ende.reiche.getValue(a).kriegsbericht.single())
        assertEquals(listOf(Kampfgruppe(a,KRIEGSSCHIFF,1,1),Kampfgruppe(b,KRIEGSSCHIFF,1,1)),e.gruppen)
    }

    @Test fun seefahrtVonBeidenEndenSperrtImKriegDenHafen() {
        val neu=z.buche(bauen)
        val schiff=neu.kapitel!!.truppen.single()
        val west=KartenKante.zwischen(ort,KartenEcke(-1,2))
        val kehre=neu.marschauftrag(schiff,KartenOrt.Kante(west))
        assertEquals(ort,kehre.seestart)
        assertEquals(west,neu.buche(kehre).kapitel!!.truppen.single().kante)
        val ost=KartenKante.zwischen(KartenEcke(3,2),ziel.ecke!!)
        val fahrt=neu.marschauftrag(schiff,KartenOrt.Kante(ost))
        assertEquals(meer,fahrt.seestart)
        assertEquals(2,fahrt.marschbedarf)
        val unterwegs=neu.buche(fahrt)
        assertEquals(neu,unterwegs.buche(requireNotNull(unterwegs.marschRuecknahmen().single())))
        val k=unterwegs.kapitel!!
        assertEquals(1,k.bau(1).lager[SCHWEROEL])
        assertEquals(ost,k.truppen.single().kante)
        assertTrue(k.blockiert(ziel))
        assertFalse(k.copy(kriege=emptyList()).blockiert(ziel))
        assertTrue(k.angriffsoptionen(k.truppen.single(),1).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { neu.buche(kehre.copy(ecke=land)) }
        assertThrows(IllegalArgumentException::class.java) { neu.buche(fahrt.copy(via=emptyList())) }
        assertThrows(IllegalArgumentException::class.java) { neu.buche(fahrt.copy(seestart=land)) }
    }
}
