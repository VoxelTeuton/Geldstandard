package de.teutonstudio.zentralbank.leistung

import android.os.Debug
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.daten.karten.KartenAblage
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBOracleRechnerTheme
import de.teutonstudio.zentralbank.spielbrett.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditorAblaufTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val ordner = TemporaryFolder()

    private fun warte(matcher: SemanticsMatcher) {
        compose.waitUntil(60_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun klick(text: String) {
        warte(hasText(text) and isEnabled())
        val knopf = compose.onNodeWithText(text)
        if (hasAnyAncestor(hasScrollAction()).matches(knopf.fetchSemanticsNode())) knopf.performScrollTo()
        knopf.performClick()
    }

    @Test fun ebene() = ablauf(null)
    @Test fun kugel30() = ablauf(Kugelnetz.R30)
    @Test fun kugel60() = ablauf(Kugelnetz.R60)
    @Test fun kugel120() = ablauf(Kugelnetz.R120)
    @Test fun kugel240() = ablauf(Kugelnetz.R240)

    private fun ablauf(netz: Kugelnetz?) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".uitest"))
        val ablage = KartenAblage(ordner.newFolder(), ordner.newFolder()) { context.contentResolver }
        val basis = runBlocking { ablage.eigeneKarteSpeichern(neueEditorKarte(netz), null) }
        var offen by mutableStateOf(true)
        var gespeichert by mutableStateOf<KartenVorlage?>(null)
        compose.setContent {
            CZBOracleRechnerTheme(darkTheme = false) {
                if (offen) KartenEditorDialog(basis, ablage, { offen = false }, { gespeichert = it; offen = false })
            }
        }
        klick("Malen")
        warte(hasContentDescription("Malfläche"))
        val karte = compose.onNodeWithContentDescription("Malfläche")
        karte.performTouchInput {
            pinch(center - Offset(50f, 0f), center + Offset(50f, 0f),
                center - Offset(80f, 0f), center + Offset(80f, 0f))
        }
        compose.onNodeWithText("Rückgängig").assertIsNotEnabled()
        val start = System.nanoTime()
        UiBildzeiten(dialog = true).use { messung ->
            karte.performTouchInput {
                val delta = Offset(minOf(width, height) * .22f, 7f)
                swipe(center - delta, center + delta, 360)
            }
            warte(hasText("Rückgängig") and isEnabled())
            warte(hasText("Gesichert"))
            messung.protokolliere("editor_${netz}_malen")
        }
        Log.i("UI_LASTTEST", "Editor $netz bis Sicherung ${(System.nanoTime() - start) / 1e6} ms, PSS ${Debug.getPss()} KiB")
        val gemalt = ablage.entwuerfe().single().laden().karte
        assertTrue(gemalt.landfelder.size > 1)
        klick("Rückgängig")
        compose.onNodeWithText("Rückgängig").assertIsNotEnabled()
        klick("Wiederholen")
        klick("Rahmen")
        warte(hasContentDescription("Rahmen zeichnen"))
        val rahmen = compose.onNodeWithContentDescription("Rahmen zeichnen")
        fun zeichnen() {
            rahmen.performTouchInput {
                val delta = Offset(minOf(width, height) * .21f, minOf(width, height) * .18f)
                swipe(center - delta, center + delta)
            }
            warte(hasText("Übernehmen") and isEnabled())
        }
        zeichnen()
        compose.onAllNodesWithText("Seed-Generator")[1].performScrollTo().performClick()
        warte(hasText("Übernehmen") and isEnabled())
        compose.onNodeWithText("Übernehmen").performScrollTo().performClick()
        zeichnen()
        androidx.test.espresso.Espresso.pressBack()
        klick("Weiter bearbeiten")
        klick("Abbrechen")
        klick("Entwurf behalten und schließen")
        compose.waitUntil(60_000) { !offen }
        compose.waitForIdle()
        val entwurf = ablage.entwuerfe().single().laden()
        assertNotNull(entwurf.stand.rahmen.umriss)
        assertEquals(Fuellung.SEED, entwurf.stand.rahmen.innen.art)
        assertEquals(basis, ablage.vergleichskarte(basis.id))
        fun oeffnen() {
            compose.runOnIdle { offen = true }
            klick("Prüfen und öffnen")
            warte(hasText("Nächste Änderung"))
        }
        oeffnen()
        klick("Gespeicherte Karte öffnen")
        warte(hasText("Werkzeuge ausblenden"))
        klick("Abbrechen")
        compose.waitUntil(60_000) { !offen }
        compose.waitForIdle()
        oeffnen()
        if (netz != null) {
            val vergleich = compose.onNodeWithContentDescription("Kugelvergleich")
            UiBildzeiten(dialog = true).use { messung ->
                repeat(3) {
                    vergleich.performTouchInput {
                        swipe(center - Offset(110f, 0f), center + Offset(110f, 0f))
                        pinch(center - Offset(50f, 0f), center + Offset(50f, 0f),
                            center - Offset(65f, 0f), center + Offset(65f, 0f))
                    }
                }
                messung.protokolliere("editor_${netz}_vergleich")
            }
        }
        klick("Nächste Änderung")
        klick("Entwurf fortsetzen")
        warte(hasText("Übernehmen") and isEnabled())
        compose.onNodeWithText("Neu zeichnen").performScrollTo().performClick()
        androidx.test.espresso.Espresso.pressBack()
        klick("Speichern und schließen")
        compose.waitUntil(60_000) { gespeichert != null }
        assertEquals(entwurf.karte, gespeichert)
        assertEquals(gespeichert, ablage.vergleichskarte(basis.id))
        assertTrue(ablage.entwuerfe().isEmpty())
    }
}
