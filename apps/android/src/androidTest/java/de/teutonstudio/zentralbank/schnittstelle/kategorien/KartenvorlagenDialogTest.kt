package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.daten.karten.KartenEintrag
import de.teutonstudio.zentralbank.daten.karten.KartenQuelle
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHexagon
import de.teutonstudio.zentralbank.fachlogik.modell.KartenVorlage
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelnetz
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class KartenvorlagenDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun kategorienKlappenUnabhaengigUndBehaltenDieAuswahl() {
        val planet = KartenVorlage(id = "eigene-1", name = "Mond",
            hexagon = KartenHexagon(radius = Kugelnetz.R30.seite, kugel = true))
        val karte = KartenVorlage(id = "eigene-2", name = "Insel")
        val eintraege = listOf(planet, karte).map { KartenEintrag(it, KartenQuelle.EIGENE_KARTE) }
        var auswahl by mutableStateOf(karte.id)
        compose.setContent {
            MaterialTheme {
                KartenvorlagenListe(eintraege, auswahl, { auswahl = it.vorlage.id }, mitKategorien = true)
            }
        }

        compose.onNodeWithText("Insel").assertIsDisplayed()
        compose.onNodeWithText("Mond").assertDoesNotExist()
        compose.onNodeWithText("Planeten").performClick()
        compose.onNodeWithText("Mond").performClick()
        compose.onNodeWithText("Insel").assertIsDisplayed()
        compose.onNodeWithText("Karten").performClick()
        compose.onNodeWithText("Insel").assertDoesNotExist()
        compose.onNodeWithText("Gewählt: Mond").assertIsDisplayed()
        compose.onNodeWithText("Planeten").performClick()
        compose.onNodeWithText("Mond").assertDoesNotExist()
        compose.onNodeWithText("Karten").performClick()
        compose.onNodeWithText("Insel").assertIsDisplayed()
        compose.onNodeWithText("Planeten").performClick()
        compose.onNodeWithText("Gewählt: Mond").assertIsDisplayed()
    }

    @Test
    fun erdkugelZeigtBeideHalbkugelnUndDrehtUeberDenNullmeridian() {
        val erde = KartenRessourcen.vorlage("kugel-erde.json")
        compose.setContent { MaterialTheme { Startvorschau(erde) } }
        compose.waitUntil(10000) {
            compose.onAllNodesWithContentDescription("Blick nach Westen").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Blick nach Westen").performClick()
        compose.onNodeWithContentDescription("Südhalbkugel zeigen").performClick()
        compose.onNodeWithContentDescription("Planetenvorschau ${erde.name}, Südhalbkugel, Ansicht 6 von 6")
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("Blick nach Osten").performClick()
        compose.onNodeWithContentDescription("Nordhalbkugel zeigen").performClick()
        compose.onNodeWithContentDescription("Planetenvorschau ${erde.name}, Nordhalbkugel, Ansicht 1 von 6")
            .assertIsDisplayed()
    }

    @Test
    fun kugelglobusBietetVierPlanetenradienAn() {
        val eintraege = KartenRessourcen.vorlagenDateien.filter { it.startsWith("kugel-") }.map {
            KartenEintrag(KartenRessourcen.vorlage(it), KartenQuelle.VORLAGE)
        }
        var auswahl: KartenEintrag? = null
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    KartenvorlagenListe(eintraege, null, { auswahl = it })
                }
            }
        }
        for ((radius,felder) in listOf(30 to 5120L, 60 to 20480L, 120 to 81920L, 240 to 327680L)) {
            compose.onNodeWithText("Kugelglobus").performClick()
            compose.onNodeWithText("Kugelglobus · Planetenradius").assertIsDisplayed()
            compose.onNode(hasScrollAction() and hasAnyAncestor(isDialog()))
                .performScrollToNode(hasText("Radius $radius"))
            compose.onNodeWithText("Radius $radius").performClick()
            compose.runOnIdle { assertEquals(felder, auswahl?.vorlage?.hexagon?.anzahlFelder) }
        }
    }

    @Test
    fun telefonAuswahlZeigtOrdnerDannAufloesungenMitEmpfehlung() {
        val eintraege = KartenRessourcen.vorlagenDateien.map {
            KartenEintrag(KartenRessourcen.vorlage(it), KartenQuelle.VORLAGE)
        }
        var ausgewaehlt: String? = null
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp)) {
                    KartenvorlagenListe(eintraege, null, { ausgewaehlt = it.vorlage.id })
                }
            }
        }
        compose.onNodeWithText("Globus").assertIsDisplayed()
        compose.onNodeWithText("Kompakt").assertDoesNotExist()
        compose.onNodeWithContentDescription("Kartenvorschau Europa – Kompakt").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Amerikanischer Doppelkontinent"))
        compose.onNodeWithText("Amerikanischer Doppelkontinent").performClick()
        compose.onNodeWithText("Empfohlen: 3–4 Spieler").assertIsDisplayed()
        compose.onNode(hasScrollAction() and hasAnyAncestor(isDialog()))
            .performScrollToNode(hasText("Mittel"))
        compose.onNodeWithContentDescription("Kartenvorschau Amerikanischer Doppelkontinent – Mittel")
            .performScrollTo().performClick()
        compose.runOnIdle { assertEquals("vorlage-amerika-3-mittel", ausgewaehlt) }
        compose.onNodeWithText("Amerikanischer Doppelkontinent · Auflösung").assertDoesNotExist()

        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Westeros"))
        compose.onNodeWithText("Westeros").performClick()
        compose.onNodeWithText("Westeros · Auflösung").assertIsDisplayed()
        compose.onNode(hasScrollAction() and hasAnyAncestor(isDialog()))
            .performScrollToNode(hasText("Kontinental"))
        compose.onNodeWithText("Kontinental").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("vorlage-westeros-5-kontinental", ausgewaehlt) }

        compose.onNodeWithText("Westeros").performClick()
        compose.onNode(hasScrollAction() and hasAnyAncestor(isDialog()))
            .performScrollToNode(hasText("Kontinental erweitert"))
        compose.onNodeWithText("8 Goldvorkommen", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Kontinental erweitert").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("vorlage-westeros-6-kontinental-erweitert", ausgewaehlt) }
    }
}
