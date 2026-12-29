package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.*
import org.junit.Assert.*
import org.junit.Test

class AufbauhinweiseTest {
    private val stand = Standortbewertung(1, 1, 1, true)

    @Test fun empfehlungErklaertSelbstversorgungUndBaukosten() {
        val (essen, holz) = stand.kettentipps(emptyList())
        assertEquals("Acker innen · Brauerei außen", essen.titel)
        assertTrue("2 Getreide" in essen.grund && "1 Nahrung" in essen.grund)
        assertEquals("Förster innen · Schreiner außen",holz.titel)
        assertTrue("2 Bretter und 1 Ziegel" in holz.grund && "Schreiner 2 Bretter" in holz.grund)
    }

    @Test fun aussenringUndFehlenderPlatzAendernDieEmpfehlung() {
        val (essen, holz) = stand.copy(acker = 2, wald = 2).kettentipps(emptyList())
        assertTrue("jede zweite Runde" in essen.grund)
        assertTrue("1 Stamm" in holz.grund && "Marktplatz" in holz.grund)
        assertTrue("Marktplatz" in stand.copy(vollstaendig = false).kettentipps(emptyList()).single().titel)
    }

    @Test fun brauereiInnenWirdBeruecksichtigt() {
        val markt = KartenEcke(0,0)
        val ich = SpielerId("A")
        val bauten = listOf(Bau(1,ich,BAHNHOF,ecke=markt), Bau(2,ich,BRAUEREI,feld=angrenzendeFelder(markt).first()))
        assertEquals("Brauerei nach außen", stand.kettentipps(bauten).first().titel)
    }

    @Test fun spielbilderDeckenJedeWareUndJedenBetriebAb() {
        for (ware in Rohstoff.entries) assertEquals(ware.rohstoffIconPfad(), spielbilder(ware.titel()).single().second)
        for (typ in BauteilTyp.entries) {
            assertEquals(typ.name, typ.bauteilIconPfadOderNull(), spielbilder(typ.bezeichnung()).single().second)
            assertTrue(typ.name, spielbilder(Bau(1, SpielerId("A"), typ).name).isNotEmpty())
        }
    }

    @Test fun einheitenStandorteUndWarenWerdenUnterschieden() {
        val text = "Ritter, Panzer, Marktplatz, Bahnhof, Goldgrube, Gold und Gold. Goldstandard"
        assertEquals(listOf(R.drawable.katalog_ritter, R.drawable.katalog_panzer, R.drawable.katalog_marktplatz,
            R.drawable.verwaltungsstandort_bahnhof, R.drawable.katalog_grube, R.drawable.rohstoff_gold,
            R.drawable.rohstoff_gold), spielbilder(text).map { it.second })
    }
}
