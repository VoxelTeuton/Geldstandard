package de.teutonstudio.zentralbank.netzwerk

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.protokoll.NetzwerkStandDto
import de.teutonstudio.zentralbank.protokoll.StandAbgleichDto
import de.teutonstudio.zentralbank.schnittstelle.kategorien.Hauptmenü
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBOracleRechnerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SpielstandAbgleichTest {
    @get:Rule val compose = createComposeRule()

    @Test fun menueZeigtDieInstallierteVersion() {
        compose.setContent {
            CZBOracleRechnerTheme { Hauptmenü({}, {}, {}, {}) }
        }
        compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}  ·  Build ${BuildConfig.VERSION_CODE}")
            .assertIsDisplayed()
    }

    @Test fun fehlendeMenschenUndSpeicherbestaetigungSindAufDemGastSichtbar() {
        val stand = NetzwerkStandDto("e0a55c4a", 8, 15, 527, "96d78af1b7")
        val status = StandAbgleichDto(stand, listOf("Alexander", "Carlos"), listOf("Alexander"),
            listOf("Carlos"), emptyList(), false)
        val ui = mutableStateOf(WlanMehrspielerZustand(gemeinsam = true, abgleich = status,
            gast = true, teilnehmer = listOf("Carlos")))
        var verlassen = false
        compose.setContent {
            CZBOracleRechnerTheme { SpielstandAbgleich(ui.value) { verlassen = true } }
        }
        compose.onNodeWithText("Spiel 8 · Runde 15 · Stand 527").assertIsDisplayed()
        compose.onNodeWithText("Noch nicht verbunden · Alexander").assertIsDisplayed()
        compose.onNodeWithText("Diesen Spielstand fortsetzen").assertIsNotEnabled()
        compose.runOnIdle {
            ui.value = ui.value.copy(gespeichert = stand, abgleich = status.copy(
                fehlen = emptyList(), speichern = emptyList(), bestaetigen = listOf("Carlos")))
        }
        compose.onNodeWithText("Alle Geräte haben denselben Spielstand gespeichert.").assertIsDisplayed()
        compose.onNodeWithText("Diesen Spielstand fortsetzen").assertIsEnabled()
        compose.onNodeWithText("Verbindung verlassen").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(verlassen) }
    }
}
