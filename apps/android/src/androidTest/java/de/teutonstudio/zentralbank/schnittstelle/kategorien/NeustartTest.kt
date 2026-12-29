package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.KapitelLernpartie
import de.teutonstudio.zentralbank.anwendung.Rundenverlauf
import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NeustartTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rundeAusDerGespeichertenPartieAuswaehlen() {
        val original = GespeichertesSpiel(17, KapitelLernpartie.start())
        val verlauf = Rundenverlauf(original)
        val daten = listOf(original.zuUebersicht())
        var geladen: Int? = null
        compose.setContent {
            CZBTheme {
                SpielLaden({}, { _, _ -> error("Falsche Ladeaktion") }, {}, daten,
                    importieren = { error("Keine Datei gewählt") },
                    exportieren = { _, _ -> error("Keine Datei gewählt") },
                    verlaufLaden = { verlauf },
                    beiRunde = { _, runde -> geladen = runde })
            }
        }
        compose.onNodeWithText("Importieren").assertIsEnabled()
        compose.onNodeWithText("Exportieren").assertIsNotEnabled()
        compose.onNodeWithText("Spielnummer: 17").performClick()
        compose.onNodeWithText("Exportieren").performClick()
        compose.onNodeWithText("Spielstand exportieren?").assertIsDisplayed()
        compose.onNodeWithText("Abbrechen").performClick()
        compose.onNodeWithText("Runde laden").performClick()
        compose.onNodeWithText("Runde 0 · Neu starten").assertDoesNotExist()
        compose.onNodeWithText("Runde 104").performClick()
        compose.runOnIdle { assertEquals(104, geladen) }
    }

    @Test fun defekterVerlaufErlaubtNurDenNeustartMitVorhandenerRundeNull() {
        val alt = SpielstandUebersicht(24L, listOf("Anna"), 0, "Verlauf unlesbar", hatRundeNull = true)
        var id = -1L
        compose.setContent {
            CZBTheme {
                SpielLaden({}, { _, _ -> error("Fortsetzen gesperrt") }, {},
                    listOf(alt, alt.copy(id = 25L, hatRundeNull = false)), beiNeustart = { id = it })
            }
        }
        compose.onNodeWithText("Spielnummer: 24").performClick()
        compose.onNodeWithText("Weiter").assertIsNotEnabled()
        compose.onNodeWithText("Als Netzwerkpartie fortsetzen").assertDoesNotExist()
        compose.onNodeWithText("Neu starten").performClick()
        compose.runOnIdle { assertEquals(24L, id) }
        compose.onNodeWithText("Spielnummer: 25").performClick()
        compose.onNodeWithText("Neu starten").assertDoesNotExist()
    }
}
