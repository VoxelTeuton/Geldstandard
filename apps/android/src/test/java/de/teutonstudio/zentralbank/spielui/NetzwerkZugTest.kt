package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.adapter.json.ArbeitsspeicherSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.PhasenPlan
import de.teutonstudio.zentralbank.netzwerk.SpielNetzwerkDienst
import de.teutonstudio.zentralbank.protokoll.*
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NetzwerkZugTest {
    private val start = Kuestenprobe.start()
    private val bruno = Kuestenprobe.bruno
    private val clara = Kuestenprobe.clara

    @Test fun zugendeWechseltBeideAnzeigenErstNachBestaetigung() = runBlocking {
        val ablage = ArbeitsspeicherSpielAblage()
        ablage.spielSpeichern(GespeichertesSpiel(8, start, seed = 12))
        val host = SpielNetzwerkDienst(ablage)
        suspend fun anmelden(name: String) = host.beitreten(8, SpielBeitretenAnfrageDto(spielerName = name)).sessionToken
        val eins = anmelden("Bruno")
        val zwei = anmelden("Clara")
        suspend fun anzeige(token: String) = host.beobachten(8, token).run { beobachtung.netzwerkZug(plan) }
        assertEquals("Du bist am Zug", anzeige(eins).text)
        assertEquals("Bruno ist am Zug", anzeige(zwei).text)
        host.aktionAusfuehren(8, eins, AktionAusfuehrenAnfrageDto(aktion = SpielAktion.ZugBeenden.zuDto(),
            expectedRevision = 0, commandId = "wechsel"))
        assertEquals("Clara ist am Zug", anzeige(eins).text)
        assertEquals("Du bist am Zug", anzeige(zwei).text)
        assertEquals(anzeige(eins).zugId, anzeige(zwei).zugId)
    }

    @Test fun vorschauNimmtZugwechselNichtVorweg() {
        val sicht = BeobachtungsAuswertung.fuerSpieler(start, bruno)
        val vorschau = sicht.copy(zug = sicht.zug!!.copy(aktiverSpieler = clara, zugId = 35))
        val plan = PhasenPlan(bruno, 34, ZugPhase.Zug, 0)
        val zug = vorschau.netzwerkZug(plan)
        assertEquals(bruno, zug.spieler)
        assertEquals(34L, zug.zugId)
        assertTrue(zug.eigenerZug)
    }

    @Test fun anzeigenameSpielendeUndFehlendeDaten() {
        val z = start.copy(spieler = start.spieler.map { if (it.id == bruno) it.copy(name = "Alexander") else it })
        val sicht = BeobachtungsAuswertung.fuerSpieler(z, clara)
        assertEquals("Alexander ist am Zug", sicht.netzwerkZug().text)
        assertEquals("Warte auf Zugstatus", sicht.copy(zug = null).netzwerkZug().text)
        assertEquals("Zugstatus nicht aktuell", sicht.netzwerkZug(veraltet = true).text)
        val ende = SpielErgebnis(bruno, listOf(bruno, clara), emptySet(), SpielEndeGrund.REGULAERER_SIEG, 15)
        assertEquals("Spiel beendet", sicht.copy(ergebnis = ende).netzwerkZug().text)
    }
}
