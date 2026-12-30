package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.height
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.fachlogik.ablauf.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import de.teutonstudio.zentralbank.spielbrett.BetrachtungsTransformationsStatus
import de.teutonstudio.zentralbank.spielbrett.LocalPartieKamera
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RundenrueckblickUiTest {
    @get:Rule val compose=createComposeRule()
    private val ich=SpielerId("C")
    private val ort=KartenOrt.Ecke(KartenEcke(5,2))
    private fun bau(typ: BauteilTyp,n: Int)=Rundenaktion(BAU,ort,typ,nummer=n)
    private val handel=Rundenaktion(STEGTAUSCH,geben=Rohstoff.BRETTER,menge=3,nehmen=Rohstoff.ZIEGEL,gegenmenge=2)
    private val fahrt=Rundenaktion(VERBINDEN,ort,fahrzeug=Fahrzeug.KUTSCHE,von=KartenOrt.Ecke(KartenEcke(3,2)))
    private val marsch=Rundenaktion(MARSCH,ort,fahrzeug=Fahrzeug.RITTER,menge=3)
    private val r=Rundenrueckblick(ich,51,15,listOf(
        Zugbericht(ich,"Carlos",false,SpielerFarbe.GRUEN,14,listOf(bau(BauteilTyp.FOERSTER,12),fahrt,handel,
            bau(BauteilTyp.LAGER,15),bau(BauteilTyp.VIEHHOF,14),fahrt,bau(BauteilTyp.SCHREINER,16))),
        Zugbericht(SpielerId("B"),"Bernd",true,SpielerFarbe.VIOLETT,14,listOf(bau(BauteilTyp.LAGER,18),marsch,marsch)),
        Zugbericht(SpielerId("A"),"Alexander",false,SpielerFarbe.ORANGE,15,
            listOf(handel,bau(BauteilTyp.SCHREINER,27),marsch,handel,handel)),
        Zugbericht(SpielerId("W"),"Wilhelm",true,SpielerFarbe.BLAU,15,listOf(fahrt,bau(BauteilTyp.ZIEGELBRENNER,24),handel))
    ),"Carlos")

    private fun bild(name: String) {
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")!="true") return
        val bitmap=compose.onNodeWithTag("rueckblick").captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
    }

    @Test fun vierStartaufstellungenBehaltenBeimAnsichtswechselDieFensterhoehe() {
        val start=r.copy(runde=1,zuege=r.zuege.map { z ->
            z.copy(runde=0,bot=z.spieler!=ich,aktionen=startgebaeude.mapIndexed { i,typ -> bau(typ,i+1) })
        })
        compose.setContent {
            CZBTheme {
                Box(Modifier.fillMaxSize().testTag("brett"))
                Rundenwechsel(start,true,lokal=true) { fail("Kein Kartensprung") }
            }
        }
        compose.onNodeWithText("4 Züge · 28 Aktionen",substring=true).assertIsDisplayed()
        val hoehe=compose.onNodeWithTag("brett").getUnclippedBoundsInRoot().height
        val fenster=compose.onNode(isDialog())
        fenster.assertHeightIsAtLeast(hoehe)
        val weiter=compose.onNodeWithText("Zum Zug")
        val position=weiter.assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNode(hasText("Carlos") and hasClickAction()).performClick()
        compose.onNodeWithText("Einzelzüge").assertIsDisplayed()
        fenster.assertHeightIsAtLeast(hoehe)
        compose.onNodeWithText("Vergleich").performClick()
        assertEquals(position,weiter.getUnclippedBoundsInRoot())
        weiter.performClick()
        fenster.assertDoesNotExist()
    }

    @Test fun vergleichFilterScrollenUndStandort() {
        var stand by mutableStateOf(r)
        var ziel: KartenOrt?=null
        compose.setContent { CZBTheme { Rundenwechsel(stand,true,lokal=false) { ziel=it } } }
        compose.onNodeWithText("Rundenrückblick").assertIsDisplayed()
        bild("vergleich")
        val bauten=hasAnyAncestor(hasTestTag("rueckblick-0-BAUTEN"))
        val weitere=bauten and hasText("+",substring=true)
        compose.onNode(weitere,useUnmergedTree=true).performClick()
        compose.onNodeWithTag("rueckblick-filter-BAUTEN").assertIsSelected()
        compose.onNodeWithTag("rueckblick-filter-MILITAER").assertIsNotEnabled()
        compose.onNodeWithText("4 von 7 Aktionen",substring=true).assertIsDisplayed()
        compose.onNodeWithTag("rueckblick-filter-TRANSPORT").performClick()
        compose.onNodeWithText("2 von 7 Aktionen",substring=true).assertIsDisplayed()
        compose.onNodeWithTag("rueckblick-filter-ALLE").performClick()
        bild("details")
        compose.onNodeWithTag("rueckblick-liste").performScrollToIndex(6)
        compose.onNodeWithText("№ 16",substring=true).assertIsDisplayed()
        compose.onNodeWithTag("rueckblick-filter-BAUTEN").performClick()
        bild("filter")
        compose.onNodeWithText("Vergleich",substring=true).performClick()
        compose.onNode(weitere,useUnmergedTree=true).performClick()
        compose.onAllNodesWithTag("rueckblick-wo",useUnmergedTree=true)[0].performClick()
        compose.runOnIdle { assertEquals(ort,ziel); stand=stand.copy(name="Carlos II") }
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        compose.runOnIdle { stand=stand.copy(zugId=55) }
        compose.onNodeWithText("Rundenrückblick").assertIsDisplayed()
        compose.onAllNodes(bauten and hasTestTag("rueckblick-wo"),useUnmergedTree=true)[0].performClick()
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        compose.runOnIdle { stand=stand.copy(zugId=59) }
        compose.onNodeWithText("Zum Zug").performClick()
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
    }

    @Test fun amSelbenTabletErstUebergebenBeiBotzuegenDirektOeffnen() {
        var stand by mutableStateOf(r)
        compose.setContent { CZBTheme { Rundenwechsel(stand,true,lokal=true) {} } }
        compose.onNodeWithText("Gerät an Carlos übergeben").assertIsDisplayed()
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        compose.onNodeWithText("Rückblick öffnen").performClick()
        compose.onNodeWithText("Zum Zug").performClick()
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        compose.runOnIdle { stand=r.copy(zugId=55,zuege=r.zuege.filter { it.bot || it.spieler==ich }) }
        compose.onNodeWithTag("rueckblick").assertIsDisplayed()
    }

    @Test fun standortUnterbrichtDenAutomatischenReichsblick() {
        val kamera=BetrachtungsTransformationsStatus()
        val hex=KartenHexagon(radius=9)
        val a=SpielerId("A")
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(ich,"Carlos")),karte=welt,
            zugStatus=ZugStatus(50,a,ZugPhase.Zug),kapitel=Kapitelstand(nummer=3,reiche=mapOf(a to Reich(),ich to Reich()),
                bauten=listOf(Bau(1,a,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0)),
                    Bau(2,ich,BauteilTyp.BAHNHOF,ecke=KartenEcke(-6,0)))))
        var stand by mutableStateOf(z)
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme {
                CompositionLocalProvider(LocalPartieKamera provides kamera) {
                    KameraZumReich(kamera,stand)
                    KlassischerRundenwechsel(r.takeIf { stand.aktiverSpieler==ich },true,hex,lokal=false) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(80)
        compose.runOnIdle { stand=z.copy(aktiverSpieler=ich,zugStatus=ZugStatus(51,ich,ZugPhase.Zug)) }
        compose.mainClock.advanceTimeBy(112)
        val ziel=compose.runOnIdle { ort.nahblick(hex,kamera.transformation) }
        compose.onAllNodesWithTag("rueckblick-wo",useUnmergedTree=true)[0].performClick()
        compose.mainClock.advanceTimeBy(650)
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(ziel.fokusX,kamera.fokusX,0.001f)
            assertEquals(ziel.fokusZ,kamera.fokusZ,0.001f)
            assertEquals(ziel.zoom,kamera.zoom,0.001f)
        }
    }

    @Test fun netzwerkWechseltVomWartenZumBestaetigtenZug() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val hex=KartenHexagon(radius=9)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) },gitterringe=true,nahrungskette=true)
        val markt=Bau(1,a,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(
            Rohstoff.NAHRUNG to 6,Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 3,Rohstoff.STAMM to 2))
        val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=welt,
            zugStatus=ZugStatus(1,a,ZugPhase.Zug),kapitel=Kapitelstand(nummer=3,reiche=mapOf(a to Reich(),b to Reich()),
                bauten=listOf(markt,Bau(2,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(6,0),lager=mapOf(Rohstoff.NAHRUNG to 6)))))
        val spiel=SpielAblauf(z)
        fun sicht()=de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
            .fuerSpieler(spiel.zustand,b).copy(rueckblick=spiel.rueckblickFuer(b))
        var ui by mutableStateOf(SpielUiZustand(sicht(),1))
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme { WlanPartieHud(ui,{ fail("Nur Rückblick") },{}) } }
        fun warte(tag: String) {
            compose.waitUntil(30_000) {
                compose.mainClock.advanceTimeBy(80)
                compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size==1
            }
        }
        warte("netzwerk-zug")
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        val feld=angrenzendeFelder(KartenEcke(0,0)).first()
        for (auftrag in listOf(Auftrag(BAU,bau=BauteilTyp.LAGER,feld=feld),Auftrag(ENDE))) {
            KapitelRegeln.schritt(spiel.zustand,spiel.zustand.auftrag(auftrag)).ereignisse.forEach {
                spiel.ereignisAnwenden(it).getOrThrow()
            }
        }
        compose.runOnIdle { ui=SpielUiZustand(sicht(),3) }
        warte("rueckblick")
        compose.onNode(hasText("Anna") and hasAnyAncestor(hasTestTag("rueckblick"))).assertIsDisplayed()
        compose.onNodeWithTag("rueckblick-wo",useUnmergedTree=true).performClick()
        compose.mainClock.advanceTimeBy(650)
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
        compose.onNodeWithTag("netzwerk-zug").assertTextEquals("Du bist am Zug")
        compose.runOnIdle { ui=ui.copy(revision=4) }
        compose.mainClock.advanceTimeBy(80)
        compose.onNodeWithTag("rueckblick").assertDoesNotExist()
    }
}
