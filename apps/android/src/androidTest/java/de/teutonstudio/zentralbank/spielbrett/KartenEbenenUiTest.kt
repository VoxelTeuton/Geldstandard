package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import org.junit.Rule
import org.junit.Test

class KartenEbenenUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun mehrereHakenUndGrundkarteBleibenBeimWiederherstellenErhalten() {
        val test = StateRestorationTester(compose)
        test.setContent {
            CZBTheme {
                val ebenen = rememberSaveable(stateSaver = KartenEbenen.speicher) { mutableStateOf(KartenEbenen()) }
                val drehung = rememberKartenDrehung(remember { BetrachtungsTransformationsStatus() })
                val steuerung = remember { KartenSteuerung(ebenen, null, WirtschaftsKartenAuswahl(), drehung) }
                Box(Modifier.fillMaxSize()) {
                    EigeneKartenleiste(steuerung, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        val taste = compose.onNodeWithTag("karten-ansichtsmodus")
        val wirtschaft = compose.onNodeWithTag("kartenebene:WIRTSCHAFTLICH")
        val strategie = compose.onNodeWithTag("kartenebene:STRATEGISCH")
        val militaer = compose.onNodeWithTag("kartenebene:MILITAERISCH")
        val schliessen = compose.onNodeWithContentDescription("Kartenebenen schließen")
        taste.assertTextEquals("Wirtschaftlich").performClick()
        wirtschaft.assertIsOn()
        strategie.assertIsOff().performClick().assertIsOn()
        militaer.assertIsOff().performClick().assertIsOn()
        wirtschaft.assertIsOn().performClick().assertIsOff()
        schliessen.performClick()
        test.emulateSavedInstanceStateRestore()
        taste.assertTextEquals("2 Ebenen").performClick()
        wirtschaft.assertIsOff()
        strategie.assertIsOn().performClick()
        militaer.assertIsOn().performClick()
        schliessen.performClick()
        test.emulateSavedInstanceStateRestore()
        taste.assertTextEquals("Grundkarte").performClick()
        wirtschaft.assertIsOff()
        strategie.assertIsOff()
        militaer.assertIsOff()
    }
}
