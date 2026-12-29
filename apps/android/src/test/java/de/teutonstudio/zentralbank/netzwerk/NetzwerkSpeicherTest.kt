package de.teutonstudio.zentralbank.netzwerk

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
