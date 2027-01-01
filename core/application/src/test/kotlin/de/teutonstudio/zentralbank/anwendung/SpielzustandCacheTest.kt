package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.WarenkorbGeaendert
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.Spieler
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SpielzustandCacheTest {
    private val anna = SpielerId("Anna")
    private val bert = SpielerId("Bert")
    private val start = SpielZustand(spieler = listOf(Spieler(anna, "Anna"), Spieler(bert, "Bert")))
    private fun warenkorb(anzahl: Int) = WarenkorbGeaendert(mapOf(Rohstoff.BRETTER to anzahl))

    @Test fun gleicherStandWirdAuchNachAenderungDesArbeitsbereichsNurEinmalBerechnet() {
        val spiel = GespeichertesSpiel(1, start, listOf(warenkorb(2)))
        val json = Json { encodeDefaults = true; classDiscriminator = "art" }
        val archiv = json.encodeToString(GespeichertesSpiel.serializer(), spiel)
        val stand = spiel.aktuellerZustand()
        val mitFenster = spiel.mitMetadaten(mapOf("Bert" to SpielerArbeitsbereichDatensatz(revision = 8)))
        assertSame(stand, spiel.aktuellerZustand())
        assertSame(stand, mitFenster.sitzung().zustand)
        assertEquals(archiv, json.encodeToString(GespeichertesSpiel.serializer(), spiel))
        val geladen = json.decodeFromString(GespeichertesSpiel.serializer(), archiv)
        assertEquals(stand, geladen.aktuellerZustand())
        assertNotSame(stand, geladen.aktuellerZustand())
    }

    @Test fun andereEreignisseBeiGleicherRevisionVerwerfenDieVorlage() {
        val verlauf = mutableListOf<SpielEreignis>(warenkorb(1))
        val spiel = GespeichertesSpiel(1, start, verlauf)
        val erster = spiel.aktuellerZustand()
        val zweig = spiel.copy(ereignisse = listOf(warenkorb(2)))
        assertEquals(spiel.revision, zweig.revision)
        assertEquals(2, zweig.sitzung().zustand.warenkorb[Rohstoff.BRETTER])
        verlauf[0] = warenkorb(3)
        assertEquals(3, spiel.aktuellerZustand().warenkorb[Rohstoff.BRETTER])
        assertEquals(1, erster.warenkorb[Rohstoff.BRETTER])
        assertSame(spiel.aktuellerZustand(), spiel.sitzung().zustand)
    }

    @Test fun gespeicherteSitzungTeiltWederRuecknahmenNochAenderungenDesZugverlaufs() {
        val zug = listOf(SpielEreignis.ProzugBegonnen(1), SpielEreignis.ProzugErfolgreichAbgeschlossen(1),
            SpielEreignis.ZugBeendet)
        val original = SpielSitzung(start, zug)
        val spiel = original.alsGespeichertesSpiel(1)
        assertSame(original.zustand, spiel.aktuellerZustand())
        val kopie = spiel.sitzung()
        val referenz = SpielSitzung(start, zug)
        assertNotNull(referenz.rueckblickFuer(bert))
        original.rueckgaengig()
        assertTrue(original.alsGespeichertesSpiel(2).sitzung().wiederholen().isFailure)
        assertEquals(referenz.rueckblickFuer(bert), kopie.rueckblickFuer(bert))
        kopie.rueckgaengig()
        assertNull(kopie.rueckblickFuer(bert))
        assertEquals(referenz.zustand, spiel.aktuellerZustand())
        assertEquals(referenz.rundenZustaende(), spiel.sitzung().rundenZustaende())
        assertEquals(referenz.rueckblickFuer(bert), spiel.sitzung().rueckblickFuer(bert))
        assertEquals(referenz.zustand, kopie.wiederholen().getOrThrow())
    }
}
