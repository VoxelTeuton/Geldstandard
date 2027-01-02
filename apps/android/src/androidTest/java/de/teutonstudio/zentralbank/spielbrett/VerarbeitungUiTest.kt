package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.gebaeudeKatalogziel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.Laufgrenze
import de.teutonstudio.zentralbank.schnittstelle.kategorien.Spielmenü
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VerarbeitungUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun gebaeudeLegendeZeigtSymboleUndSchaltetAlleStandorteEinesTyps() {
        val (bank, links, rechts) = (0..2).map { KartenOrt.Feld(KartenFeld(it, 0, DreieckHaelfte.OBEN)) }
        val karten = listOf<KartenOrt>(bank, links, rechts).associateWith { ort ->
            val titel = if (ort == bank) "Geschäftsbank" else "Stahlwerk"
            WeltkartenInhalt(WirtschaftsSchwebekarte(ort, titel, emptyMap(), emptyMap()),
                bank = GeschaeftsbankBestand.LEER.takeIf { ort == bank }, katalog = gebaeudeKatalogziel(null, titel))
        }
        compose.setContent {
            val filter = remember { GebaeudeFilter() }
            CZBTheme {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val punkte = karten.keys.mapIndexed { i, ort ->
                        ort to GebaeudeAnker(Offset(constraints.maxWidth * (i + 1) / 4f, constraints.maxHeight * .5f), 12f)
                    }.toMap()
                    GebaeudeAnzeigen(rememberUpdatedState(punkte), PaddingValues(), emptyMap(),
                        karten.filter { (ort, karte) -> filter.zeigt(ort, karte.katalog?.eintrag?.id) },
                        emptyMap(), emptyList(), {}, { false }, {}, Modifier.fillMaxSize(), filter, karten)
                }
            }
        }
        compose.onNodeWithTag("bank-anleihen").assertDoesNotExist()
        compose.onAllNodesWithTag("weltkarte").assertCountEquals(2)
        compose.onNodeWithText("Anzeigen · 1/2").performClick()
        compose.onNodeWithTag("anzeigen-symbol:STAHLFABRIK", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("anzeigen-symbol:GESCHAEFTSBANK", useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("Stahlwerk") and hasAnyAncestor(isPopup())).performClick()
        compose.onAllNodesWithTag("weltkarte").assertCountEquals(0)
        compose.onNodeWithText("Anzeigen · 0/2").assertExists()
        compose.onNodeWithText("Geschäftsbank").performClick()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithTag("bank-anleihen").assertIsDisplayed()
    }

    @Test fun metzgerPlantProTippGenauEinenLaufUndDeaktiviertBeideRezepte() {
        val stand = Kuestenprobe.start()
        val feld = angrenzendeFelder(Kuestenprobe.ost).first()
        val ort = KartenOrt.Feld(feld)
        val grenzen = mutableStateOf(Laufgrenze(feld, Kuestenprobe.ost, BauteilTyp.METZGER, 2, 0))
        val rezepte = listOf(Rohstoff.FISCH, Rohstoff.FLEISCH).map {
            SpielAktion.VerarbeitungAusfuehren(34, feld, zutat = it)
        }
        val geplant = mutableListOf<SpielAktion>()
        compose.setContent {
            CZBTheme {
                Spielmenü(stand, "", null, {}, {}, {}, beiKategorie = {}, laufgrenzen = listOf(grenzen.value),
                    beiAutomatik = {
                        assertEquals(feld, it.betrieb?.feld)
                        grenzen.value = grenzen.value.copy(automatik = it.art ==
                            de.teutonstudio.zentralbank.fachlogik.planung.Bereichsauftrag.Art.AUTOMATIK_AN)
                    }) { rand ->
                    val aktiv = LocalVerarbeitung.current
                    if (aktiv != null) BoxWithConstraints(Modifier.fillMaxSize()) {
                        val punkt = GebaeudeAnker(Offset(constraints.maxWidth * .5f, constraints.maxHeight * .5f), 12f)
                        GebaeudeAnzeigen(rememberUpdatedState(mapOf(ort to punkt)), rand, mapOf(ort to aktiv.single()),
                            emptyMap(), emptyMap(), rezepte, {
                                geplant += it
                                grenzen.value = grenzen.value.copy(benutzt = geplant.size)
                            }, { false }, {}, Modifier.fillMaxSize())
                    }
                }
            }
        }
        compose.onNodeWithTag("spiel-bereich:AKTIONEN").performClick()
        compose.onNodeWithTag("verarbeitung").performClick()
        compose.onNodeWithText("2×").assertIsDisplayed()
        compose.onNodeWithTag("anzeigen-filter").performClick()
        compose.onNodeWithTag("anzeigen-symbol:METZGER", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Metzgerei").performClick()
        compose.onNodeWithText("2×").assertDoesNotExist()
        compose.onNodeWithText("Metzgerei").performClick()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText("2×").assertIsDisplayed()
        val fisch = compose.onNodeWithTag("rezept:$feld:FISCH")
        val fleisch = compose.onNodeWithTag("rezept:$feld:FLEISCH")
        fisch.performClick()
        compose.onNodeWithText("1×").assertIsDisplayed()
        fleisch.performClick()
        compose.onNodeWithText("0×").assertIsDisplayed()
        fisch.assertIsNotEnabled()
        fleisch.assertIsNotEnabled()
        compose.onNodeWithTag("automatik:$feld").assertIsOff().performClick().assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { assertEquals(rezepte, geplant) }
    }
}
