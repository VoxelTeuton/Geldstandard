package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class StrategiebuchTest {
    private val ich = SpielerId("A")
    private val ecke = KartenEcke(0, 0)
    private val innen = angrenzendeFelder(ecke)
    private val hex = KartenHexagon(radius = 4)
    private val welt = Spielkarte(id = "test", name = "Land", hexagon = hex,
        gelaendefelder = hex.felder().map { GelaendeFeld(it, if (it == innen[2]) GelaendeTyp.WALD else GelaendeTyp.EBENE) })

    private fun start(freieStaemme: Int): SpielZustand {
        // Ein zusätzlicher Stamm und eine Nahrung sind für den Markt reserviert.
        val lager = mapOf(BRETTER to 2, ZIEGEL to 3, STAMM to freieStaemme + 1, NAHRUNG to 1)
        val markt = Bau(1, ich, BAHNHOF, ecke = ecke, lager = lager)
        return SpielZustand(spieler = listOf(Spieler(ich, "Anna")), karte = welt, alleinspiel = true,
            aktiverSpieler = ich, zugStatus = ZugStatus(1, ich, ZugPhase.Zug),
            kapitel = Kapitelstand(nummer = 2, reiche = mapOf(ich to Reich()), bauten = listOf(markt)))
    }

    private fun SpielZustand.baue(typ: BauteilTyp, platz: KartenFeld) =
        KapitelRegeln.schritt(this, auftrag(Auftrag(Vorgang.BAU, bau = typ, feld = platz))).zustand

    @Test fun kutschenzielUndAbzugAendernDasLagernetz() {
        assertEquals(Anschluss(setOf(FOERSTER), 1, false), Ritteruebungen.erschliessen(Kutschenweg.DIREKT))
        assertEquals(Anschluss(setOf(FOERSTER, ACKERBAU), 1, true), Ritteruebungen.erschliessen(Kutschenweg.ECKE))
        assertEquals(Anschluss(setOf(FOERSTER, ACKERBAU, GOLDMINE), 2, true), Ritteruebungen.erschliessen(Kutschenweg.KETTE))
        assertEquals(Anschluss(setOf(FOERSTER), 1, false), Ritteruebungen.erschliessen(Kutschenweg.DIREKT, abziehen = true))
        assertEquals(Anschluss(emptySet(), 0, false), Ritteruebungen.erschliessen(Kutschenweg.ECKE, abziehen = true))
        assertEquals(Anschluss(emptySet(), 0, false), Ritteruebungen.erschliessen(Kutschenweg.KETTE, abziehen = true))
    }

    @Test fun abfangbeispielZeigtKostenKriegUndVerlusteAuchAnDerselbenEcke() {
        for (kanten in 0..3) {
            assertEquals(Zugriff(1, kanten, false, 0), Ritteruebungen.abfangen(Eskorte.KEINE, kanten))
            assertEquals(Zugriff(2, 2 * kanten, true, 1), Ritteruebungen.abfangen(Eskorte.WACHE, kanten))
            assertNull(Ritteruebungen.abfangen(Eskorte.PANZERWACHE, kanten))
        }
    }

    @Test fun beispielEntsprichtDemVerplanbarenVorratInBeidenRingen() {
        val aussen = hex.felder().first { ecke.ring(it) == 2 }
        for (platz in listOf(innen[0], aussen)) for (staemme in 0..2) {
            val stand = start(staemme).baue(SCHREINER, platz)
            val bretter = schreinerBeispiel(staemme, platz == innen[0])
            assertEquals(mapOf(BRETTER to bretter, ZIEGEL to 2), stand.planbarerVorrat(holzbau.keys))
        }
    }

    @Test fun schreinerErmoeglichtZweiWeitereBautenDieErstInDerFolgerundeLiefern() {
        val stand = start(2).baue(SCHREINER, innen[0]).baue(ACKERBAU, innen[1]).baue(FOERSTER, innen[2])
        val k = requireNotNull(stand.kapitel)
        assertEquals(2, stand.kapitelZugplan().rezepte.getValue(2).size)
        assertTrue(k.bau(3).imBau && k.bau(4).imBau)
        assertEquals(mapOf(BRETTER to 0, ZIEGEL to 0), stand.planbarerVorrat(holzbau.keys))
        val folge = KapitelRegeln.schritt(stand, stand.auftrag(Auftrag(Vorgang.ENDE))).zustand.kapitel!!
        assertEquals(2, folge.laufzahl(folge.bau(3)))
        assertEquals(2, folge.laufzahl(folge.bau(4)))
    }
}
