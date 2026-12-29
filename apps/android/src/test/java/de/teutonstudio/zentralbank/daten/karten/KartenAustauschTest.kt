package de.teutonstudio.zentralbank.daten.karten

import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KartenAustauschTest {
    @get:Rule val ordner = TemporaryFolder()

    @Test fun wiederholterImportSpeichertUnabhaengigeKopienMitAllenKartendaten() = runBlocking {
        val ablage = KartenAblage(ordner.root, ordner.root) { error("Kein Bildzugriff erwartet") }
        val karte = erstelleSchnellspiel(42).karte!!.alsVorlage()
        val original = ablage.eigeneKarteSpeichern(karte, null)
        val ziel = ByteArrayOutputStream()
        ablage.exportieren(original, ziel)
        val kopien = List(2) { ablage.importieren(ziel.toByteArray().inputStream()) }
        assertEquals(3, (kopien + original).map { it.id }.distinct().size)
        for (kopie in kopien) assertEquals(original, kopie.copy(id = original.id))
        val geladen = ablage.alleKartenLaden().filter { it.quelle == KartenQuelle.EIGENE_KARTE }
        assertEquals((kopien + original).toSet(), geladen.map { it.vorlage }.toSet())
    }

    @Test fun ungueltigeDateienLegenKeineKarteAn() = runBlocking {
        val ablage = KartenAblage(ordner.root, ordner.root) { error("Kein Bildzugriff erwartet") }
        for (text in listOf("""{"spielId":"7"}""", """{"formatVersion":999,"id":"x","name":"A"}""", "{")) {
            assertTrue(runCatching { ablage.importieren(text.byteInputStream()) }.isFailure)
        }
        assertTrue(ordner.root.listFiles()!!.isEmpty())
    }
}
