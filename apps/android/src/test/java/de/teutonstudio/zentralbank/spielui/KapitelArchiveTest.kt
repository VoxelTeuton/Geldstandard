package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test

class KapitelArchiveTest {
    private val a = SpielerId("a")
    private val b = SpielerId("b")
    private val namen = mapOf(a to "Anna", b to "Bert")

    @Test fun einKaufIstFuerDieGegenseiteEinVerkaufZumSelbenPreis() {
        val beleg = KapitelHandelsbeleg(0, 1, Standard.GOLDSTANDARD, a, nehmen=Rohstoff.ZIEGEL,
            gegenmenge=3, betrag=Geld.cent(274), partner=b)
        val kauf = beleg.eintrag(0, a, namen)
        val verkauf = beleg.eintrag(0, b, namen)
        assertEquals(1, kauf.runde)
        assertEquals(Urkundenart.KAUF, kauf.art)
        assertEquals("2,74 GM → 3 Ziegel", kauf.parteien)
        assertEquals(Urkundenart.VERKAUF, verkauf.art)
        assertEquals("3 Ziegel → 2,74 GM", verkauf.parteien)
        assertEquals(kauf.waren, verkauf.waren)
        assertNotEquals(kauf.key, beleg.eintrag(1, a, namen).key)
    }

    @Test fun beideSeitenDesStegtauschsSindFilterbar() {
        val beleg = KapitelHandelsbeleg(2, 8, Standard.ROHSTOFF, a,
            Rohstoff.BRETTER, 15, Rohstoff.ZIEGEL, 6, ort=4)
        val eintrag = beleg.eintrag(0, a, namen)
        assertEquals(Urkundenart.STEG, eintrag.art)
        assertEquals(setOf(Rohstoff.BRETTER, Rohstoff.ZIEGEL), eintrag.waren)
        assertEquals("15 Bretter → 6 Ziegel", eintrag.parteien)
    }

    @Test fun statusUndAusgaberundeBleibenVomHeutigenGeldstandardUnabhaengig() {
        val ausgabe = AnleiheAusgabe(4, Standard.GOLDSTANDARD)
        val anleihe = Schuld(12, a, b, 7, Geld.mark(2), false, 500, ausgabe=ausgabe)
        val rueckstand = anleihe.copy(inVerzug=true)
        val bezahlt = anleihe.copy(ausgabe=ausgabe.copy(zahlungen=listOf(
            AnleiheZahlung(8, Standard.FIAT, Geld.cent(210), tilgung=true))))
        assertEquals(Urkundenart.LAUFEND, anleihe.eintrag(namen).art)
        assertEquals(Urkundenart.VERZUG, rueckstand.eintrag(namen).art)
        val eintrag = bezahlt.eintrag(namen)
        assertEquals(Urkundenart.GETILGT, eintrag.art)
        assertEquals(5, eintrag.runde)
        assertTrue(eintrag.parteien.contains("2,00 GM"))
    }
}
