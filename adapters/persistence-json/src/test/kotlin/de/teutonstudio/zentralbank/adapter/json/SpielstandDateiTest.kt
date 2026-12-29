package de.teutonstudio.zentralbank.adapter.json

import de.teutonstudio.zentralbank.anwendung.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.auftrag
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class SpielstandDateiTest {
    private fun archiv(): GespeichertesSpiel {
        val sitzung = SpielSitzung(KapitelLernpartie.start())
        for (auftrag in KapitelLernpartie.schritte.flatten()) {
            sitzung.aktionAnwenden(sitzung.zustand.auftrag(auftrag)).getOrThrow()
        }
        return sitzung.alsGespeichertesSpiel(17, 42, mapOf("Anna" to SpielerArbeitsbereichDatensatz(3)))
    }

    @Test fun importBehältKapitelVerlaufUndVergibtKeineFremdeId() {
        val original = archiv()
        val datei = ByteArrayOutputStream()
        SpielstandDatei.schreiben(original, datei)
        val kopie = SpielstandDatei.lesen(datei.toByteArray().inputStream())
        assertEquals(original.copy(id = 0), kopie)
        assertEquals(KapitelLernpartie.stand(2), Rundenverlauf(kopie).abRunde(105).aktuellerZustand())
    }

    @Test fun falscheVersionFalscherDateitypUndDefekterVerlaufWerdenAbgelehnt() {
        val original = archiv()
        val format = original.zuJsonFormat()
        fun pruefe(text: String) {
            assertThrows(Exception::class.java) { SpielstandDatei.lesen(text.byteInputStream()) }
        }
        pruefe("""{"formatVersion":4,"id":"karte","name":"Insel"}""")
        pruefe(spielstandJson.encodeToString(format.copy(schemaVersion = 999)))
        pruefe(spielstandJson.encodeToString(format.copy(ereignisse = format.ereignisse.drop(2))))
        pruefe(spielstandJson.encodeToString(format.copy(engineVersion = "unbekannt")))
    }
}
