package de.teutonstudio.zentralbank.daten.zuordnung

import de.teutonstudio.zentralbank.adapter.json.SpielstandDatei
import de.teutonstudio.zentralbank.anwendung.KapitelLernpartie
import de.teutonstudio.zentralbank.anwendung.SpielSitzung
import de.teutonstudio.zentralbank.fachlogik.kapitel.auftrag
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class SpielstandAustauschTest {
    @Test fun roomUndTabellenansichtLadenDieImportiertePartie() {
        val sitzung = SpielSitzung(KapitelLernpartie.start())
        for (auftrag in KapitelLernpartie.schritte.flatten()) {
            sitzung.aktionAnwenden(sitzung.zustand.auftrag(auftrag)).getOrThrow()
        }
        val original = sitzung.alsGespeichertesSpiel(7, 42).zuEntitaet().zuGespeichertemSpiel()
        val datei = ByteArrayOutputStream()
        SpielstandDatei.schreiben(original, datei)
        val neu = SpielstandDatei.lesen(datei.toByteArray().inputStream())
        val (spiel, zeilen) = neu.startzustand.alsSchnellstartSpiel().zuSpeicherDaten()
        assertEquals(0L, spiel.spielID)
        assertEquals(0L, neu.id)
        val geladen = zeilen.zuSpiel(spiel.copy(spielID = 8), neu.startzustand.karte)
        assertEquals(listOf("Anna", "Bert"), geladen.spielerStringListe)
        val fachstand = neu.copy(id = 8).zuEntitaet().zuGespeichertemSpiel()
        assertEquals(sitzung.zustand, fachstand.sitzung().zustand)
        assertEquals(original.copy(id = 8), fachstand)
    }
}
