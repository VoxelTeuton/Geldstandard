package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.protokoll.*
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NetzwerkSpeicherTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun nurGebundeneGastgeberspieleWechselnZuAktivenPartien() {
        val speicher = NetzwerkSpeicher(temp.root)
        val lokal = SpielstandUebersicht(8, listOf("Ada", "Bruno"), 3)
        val test = lokal.copy(id = -1)
        val host = lokal.copy(id = 9)
        val defekt = lokal.copy(id = 10, ladeFehler = "Nicht lesbar")
        val spiele = listOf(test, host, lokal, defekt)
        temp.newFile("beitritt-${UUID.randomUUID()}.json")
        temp.newFile("host-8.json.tmp")
        assertTrue(speicher.livePartien(emptyList()).isEmpty())
        assertEquals(spiele, speicher.spielstaende(spiele, netzwerk = false))
        assertTrue(speicher.spielstaende(spiele, netzwerk = true).isEmpty())

        PartieAbgleich.datei(temp.root, host.id).writeText("{}")
        PartieAbgleich.datei(temp.root, defekt.id).writeText("defekt")
        assertEquals(listOf(test, lokal), speicher.spielstaende(spiele, netzwerk = false))
        assertEquals(listOf(host, defekt), speicher.spielstaende(spiele, netzwerk = true))
    }

    @Test fun gastgeberErkenntAlleEigenenPlaetzeUndNutztDenAktuellenZug() {
        val speicher = NetzwerkSpeicher(temp.root)
        val namen = listOf("Ada", "Bruno", "Clara")
        val zustand = SpielZustand(spieler = namen.map { Spieler(SpielerId(it), it) })
        val spiel = GespeichertesSpiel(42, zustand)
        val abgleich = PartieAbgleich(temp.root)
        val stand = abgleich.oeffnen(spiel, zustand)
        val eigene = namen.take(2)
        abgleich.anmelden(speicher.anmelden(stand, eigene, null), "lokal", eigene.toSet())
        val sicht = SpielBeobachtungAntwortDto(spielId = "42", spieler = "Ada", revision = stand.revision,
            beobachtung = BeobachtungsAuswertung.fuerSpieler(zustand, SpielerId("Ada")))
        val bereich = ArbeitsbereichAntwortDto(spielId = "42", spieler = "Ada", revision = 1, inhalt = JsonObject(emptyMap()))
        speicher.sichern(Beitritt(stand, eigene, false, namen), sicht, bereich)
        val daten = spiel.zuUebersicht()
        fun eintrag(amZug: String) = speicher.livePartien(listOf(daten.copy(spielerAmZug = amZug))).single()
        assertTrue(eintrag("Ada").meinZug)
        assertTrue(eintrag("Bruno").meinZug)
        assertFalse(eintrag("Clara").meinZug)
        assertNull(eintrag("Bruno").gastPartie)
        // Eine neue Partie mit der alten Nummer übernimmt keine alten Plätze.
        PartieAbgleich.datei(temp.root, 42).delete()
        assertFalse(eintrag("Ada").meinZug)
    }

    @Test fun gleicherSpielnummerBeiAnderemHostWirdKeinSitzZugeordnet() {
        val verzeichnis = temp.newFolder()
        val speicher = NetzwerkSpeicher(verzeichnis)
        val stand = NetzwerkStandDto(UUID.randomUUID().toString(), 8, 15, 527, "a")
        val carlos = listOf("Carlos")
        val erster = speicher.anmelden(stand, carlos, null)
        val z = SpielZustand(spieler = listOf("Carlos", "Alexander", "Bernd").map { Spieler(SpielerId(it), it) })
        val sicht = SpielBeobachtungAntwortDto(spielId = "8", spieler = "Carlos", revision = 527,
            beobachtung = BeobachtungsAuswertung.fuerSpieler(z, SpielerId("Carlos")))
        val bereich = ArbeitsbereichAntwortDto(spielId = "8", spieler = "Carlos", revision = 1, inhalt = JsonObject(emptyMap()))
        val eintrag = Beitritt(stand, carlos, true, listOf("Carlos", "Alexander"))
        speicher.sichern(eintrag, sicht, bereich)
        val neu = NetzwerkSpeicher(verzeichnis)
        val gast = neu.livePartien(emptyList()).single()
        assertTrue(gast.meinZug)
        assertEquals(stand.partie, gast.gastPartie)
        assertEquals("Carlos", gast.spiel.spielerAmZug)
        assertEquals(15, gast.spiel.runde)
        assertFalse(gast.copy(eigeneNamen = listOf("Alexander")).meinZug)
        assertFalse(gast.copy(spiel = gast.spiel.copy(beendet = true)).meinZug)
        assertEquals(eintrag, neu.gaeste().single())
        assertEquals(erster.copy(letzterStand = stand), neu.anmelden(stand, carlos, stand.partie))
        assertThrows(IllegalArgumentException::class.java) { neu.anmelden(stand, listOf("Alexander"), null) }
        assertThrows(IllegalArgumentException::class.java) { neu.anmelden(stand.copy(pruefsumme = "b"), carlos, null) }
        assertThrows(IllegalArgumentException::class.java) { neu.anmelden(stand.copy(revision = 526), carlos, null) }
        val andere = stand.copy(partie = UUID.randomUUID().toString())
        assertThrows(IllegalArgumentException::class.java) { neu.anmelden(andere, carlos, stand.partie) }
        assertNotEquals(erster.geraet, neu.anmelden(andere, carlos, null).geraet)
        val neuer = stand.copy(revision = 528)
        neu.sichern(eintrag.copy(stand = neuer), sicht.copy(revision = 528), bereich)
        assertThrows(IllegalStateException::class.java) { neu.sichern(eintrag, sicht, bereich) }
        assertEquals(neuer, NetzwerkSpeicher(verzeichnis).gaeste().single().stand)
    }
}
