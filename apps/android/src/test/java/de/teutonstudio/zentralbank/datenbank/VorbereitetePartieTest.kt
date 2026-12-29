package de.teutonstudio.zentralbank.datenbank

import org.junit.Assert.*
import org.junit.Test

class VorbereitetePartieTest {
    @Test fun neueNummerVerbindetBeideDatensaetzeOhneErneutesAbspielen() {
        val (spiel, archiv) = erstelleTestSpielstand()
        val neu = VorbereitetePartie(spiel, spiel.zuSpeicherDaten(), archiv.copy(id = 0, seed = 123))
        val angelegt = neu.mitSpielId(42L)
        assertSame(neu.sitzung, angelegt.sitzung)
        assertSame(neu.spiel, angelegt.spiel)
        assertEquals(42L, angelegt.daten.first.spielID)
        assertEquals(neu.fachstand.copy(id = 42L), angelegt.fachstand)
        assertEquals(TESTSPIEL_RUNDE, angelegt.vorschau.rundenzähler)
        assertThrows(IllegalStateException::class.java) { angelegt.mitSpielId(43L) }
        assertThrows(IllegalStateException::class.java) { neu.mitSpielId(-1L) }
    }

    @Test fun fremdeTabellenWerdenVorDemSitzungswechselAbgewiesen() {
        val (spiel, archiv) = erstelleTestSpielstand()
        val daten = spiel.zuSpeicherDaten()
        assertThrows(IllegalArgumentException::class.java) {
            VorbereitetePartie(spiel, daten, archiv.copy(id = 42L))
        }
    }
}
