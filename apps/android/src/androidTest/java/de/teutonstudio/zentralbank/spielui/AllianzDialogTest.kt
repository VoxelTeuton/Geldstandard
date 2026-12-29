package de.teutonstudio.zentralbank.spielui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AllianzDialogTest {
    @get:Rule val compose = createComposeRule()
    private val a = SpielerId("A")
    private val b = SpielerId("B")
    private val c = SpielerId("C")
    private val aufruf = Allianzaufruf(a,b)
    private val z = SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"),Spieler(c,"Cara")),
        kapitel=Kapitelstand(reiche=mapOf(a to Reich(verdraengt=listOf(b)),c to Reich(aufrufe=listOf(aufruf)))))

    @Test fun warnungBeimAngreifer() {
        compose.setContent { CZBTheme { AllianzDialog(z,a) { fail() } } }
        val text = "Die Internationale Gemeinschaft ist entsetzt über deinen Genozid"
        compose.onNodeWithText(text).assertIsDisplayed()
        compose.onNodeWithText("Verstanden").performClick()
        compose.onNodeWithText(text).assertDoesNotExist()
    }

    @Test fun beitreten() = antwort(true)
    @Test fun ablehnen() = antwort(false)

    private fun antwort(ja: Boolean) {
        var gesendet: Auftrag? = null
        compose.setContent { CZBTheme { AllianzDialog(z,c) { gesendet=it } } }
        compose.onNodeWithText("Allianz gegen Anna").assertIsDisplayed()
        compose.onNodeWithText("Austritt und Frieden ausgeschlossen",substring=true).assertIsDisplayed()
        compose.onNodeWithText(if (ja) "Allianz beitreten" else "Ablehnen").performClick()
        compose.runOnIdle { assertEquals(aufruf.antwort(ja),gesendet) }
    }
}
