package de.teutonstudio.zentralbank.spielui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class KapitelFriedensangebotTest {
    @get:Rule val compose=createComposeRule()

    @Test fun warenkorbAnbietenUndMengenJeRundeAendern() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),kriege=listOf(Krieg(a,b)))
        val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),kapitel=k)
        var gesendet: Goldauflage?=null
        compose.setContent { MaterialTheme { Friedensangebot(z,a,b,{}) { gesendet=it } } }
        compose.onNodeWithTag("gold-anbieten").performClick()
        compose.onNodeWithText("Warenkorb").performScrollTo().performClick()
        compose.onNodeWithText("Angebot senden").assertIsNotEnabled()
        compose.onNodeWithTag("friedensware-LEHM").performScrollTo().performClick()
        compose.onNodeWithTag("friedensware-WOLLE").performScrollTo().performClick()
        compose.onNodeWithTag("friedensrate-LEHM-plus").performScrollTo().performClick()
        compose.onNodeWithTag("friedensdauer-minus").performScrollTo().performClick()
        compose.onNodeWithText("Angebot senden").performClick()
        compose.runOnIdle { assertEquals(Goldauflage(a,0,4,mapOf(Rohstoff.LEHM to 2,Rohstoff.WOLLE to 1)),gesendet) }
    }

    @Test fun eingehendeForderungNenntZahlerUndUebernimmtKorbBeiAnnahme() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),kriege=listOf(Krieg(a,b)))
        val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),kapitel=k)
        val rate=Goldauflage(a,0,3,mapOf(Rohstoff.LEHM to 1,Rohstoff.MEHL to 1))
        val v=Vertragsangebot(3,b,a,Vorgang.FRIEDENSANGEBOT,goldauflage=rate)
        var antwort: Auftrag?=null
        compose.setContent { MaterialTheme { Vertragsdialog(z,v) { antwort=it } } }
        compose.onNodeWithText("Bert fordert",substring=true).assertExists()
        compose.onNodeWithText("Anna → Bert").assertExists()
        compose.onNodeWithText("Warenkorb für 3 Runden").assertExists()
        compose.onNodeWithText("Annehmen").performClick()
        compose.runOnIdle { assertEquals(v.antwort(true),antwort) }
    }

    @Test fun forderungUndLaufzeitAktualisierenDieLastVorDemSenden() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val reich=Reich(ertraege=List(5) { mapOf(Rohstoff.GOLD to 2) })
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to reich),kriege=listOf(Krieg(a,b)),
            bauten=listOf(Bau(1,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(Rohstoff.GOLD to 10))))
        val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),kapitel=k)
        var gesendet: Goldauflage?=null
        compose.setContent { MaterialTheme { Friedensangebot(z,a,b,{}) { gesendet=it } } }
        compose.onNodeWithTag("gold-fordern").performClick()
        compose.onNodeWithTag("friedenslast").assertTextContains("25 %",substring=true)
        compose.onNodeWithTag("friedensgold-plus").performClick()
        compose.onNodeWithTag("friedenslast").assertTextContains("50 %",substring=true)
        compose.onNodeWithTag("friedensdauer-minus").performClick()
        compose.onNodeWithTag("friedenslast").assertTextContains("44,44 %",substring=true)
        compose.onNodeWithText("Angebot senden").performClick()
        compose.runOnIdle { assertEquals(Goldauflage(b,2,4),gesendet) }
    }
}
