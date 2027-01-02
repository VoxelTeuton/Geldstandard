package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class KapitelSzenenTest {
    @get:Rule val compose=createComposeRule()
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val links=KartenEcke(0,0)
    private val rechts=KartenEcke(8,0)
    private val hex=KartenHexagon(radius=9)
    private val lager=mapOf(GOLD to 6, BRETTER to 4, NAHRUNG to 3, STAMM to 3)
    private val k=Kapitelstand(nummer=12,reiche=listOf(a,b,c).associateWith { Reich() },
        bauten=listOf(Bau(1,a,BAHNHOF,ecke=links,lager=lager),
            Bau(2,a,GESCHAEFTSBANK,feld=angrenzendeFelder(links)[0],einlagen=mapOf(a to 9)),
            Bau(3,a,LAGER,feld=angrenzendeFelder(links)[1],lager=mapOf(ZIEGEL to 5,KOHLE to 4)),
            Bau(4,b,GROSSBAHNHOF,ecke=rechts),Bau(5,b,ACKERBAU,feld=angrenzendeFelder(rechts)[0]),
            Bau(6,b,BRAUEREI,feld=angrenzendeFelder(rechts)[2]),
            Bau(7,b,FOERSTER,feld=angrenzendeFelder(rechts)[4])))
    private val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"),Spieler(c,"Cara")),
        aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        karte=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().mapIndexed { i,f ->
                GelaendeFeld(f,if (i%2==0) GelaendeTyp.WALD else GelaendeTyp.EBENE)
            }),kapitel=k)

    private fun warte(matcher: SemanticsMatcher) {
        compose.waitUntil(20_000) {
            compose.mainClock.advanceTimeBy(80)
            compose.onAllNodes(matcher).fetchSemanticsNodes().size==1
        }
    }

    private fun bild(name: String, zeit: Long=600, ausschnitt: String?=null) {
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")!="true") return
        compose.mainClock.advanceTimeBy(zeit)
        android.os.SystemClock.sleep(if (zeit<200) 100 else 650)
        val test=InstrumentationRegistry.getInstrumentation()
        val foto=if (ausschnitt==null) test.uiAutomation.takeScreenshot()
            else compose.onNodeWithTag(ausschnitt).captureToImage().asAndroidBitmap()
        test.targetContext.cacheDir.resolve("szene-$name.png").outputStream().use {
            foto.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
        foto.recycle()
    }

    @Test fun netzwerkZeigtNamenUndWechseltZurEigenenZuganzeige() {
        val partie = z.copy(kapitel=k.copy(bauten=k.bauten.map { bau ->
            if (bau.id == 4) bau.copy(lager=mapOf(NAHRUNG to 12)) else bau
        }))
        var stand by mutableStateOf(partie)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val sicht = remember(stand) {
                de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung.fuerSpieler(stand,b)
            }
            CZBTheme { WlanPartieHud(SpielUiZustand(sicht,stand.zugStatus!!.zugId), { fail() }, {}) }
        }
        warte(hasTestTag("netzwerk-zug") and hasText("Anna ist am Zug"))
        compose.onNodeWithText("Ansicht: Bert").assertIsDisplayed()
        val anzeige = compose.onNodeWithTag("netzwerk-zug")
        anzeige.assertIsDisplayed().assertTextEquals("Anna ist am Zug")
        if (InstrumentationRegistry.getArguments().getString("szenenbilder") == "true") {
            android.os.SystemClock.sleep(4000)
        }
        bild("zug-anna")
        compose.runOnIdle { stand = partie.copy(aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug)) }
        warte(hasTestTag("netzwerk-zug") and hasText("Du bist am Zug"))
        anzeige.assertIsDisplayed().assertTextEquals("Du bist am Zug")
        bild("zug-bert")
        compose.onNodeWithText("Ansicht: Bert").assertIsDisplayed()
    }

    @Test fun zeitspielZeigtBeimWartenDieEigeneKarteUndAngeboteOhneAntwortrecht() {
        val auftrag = Auftrag(ANGEBOT,partner=b,geben=BRETTER,menge=2,nehmen=ZIEGEL,gegenmenge=3,unterschrift="AA")
        val gebot = Gebot(12,a,1,auftrag)
        val stand = z.copy(kapitel=k.copy(angebote=listOf(gebot)))
        assertTrue(stand.darfTauschAntworten(b,gebot))
        val sicht = de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung.fuerSpieler(stand,b)
        var abrufe = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CZBTheme {
                WlanPartieHud(SpielUiZustand(sicht), { fail("Fremder Zug") }, {},
                    geraeteSpieler=listOf(b.wert), zeitspielAktualisieren={ abrufe++ })
            }
        }
        warte(hasTestTag("zeitspiel-aktualisieren"))
        compose.onNodeWithText("Ansicht: Bert").assertIsDisplayed()
        compose.onNodeWithTag("zeitspiel-aktualisieren").assertTextEquals("Anna ist am Zug").performClick()
        compose.runOnIdle { assertEquals(1,abrufe) }
        compose.onNodeWithText("Zug beenden").assertDoesNotExist()
        compose.onNodeWithText("Karte").performScrollTo().performClick()
        compose.onNodeWithText("Handel").performScrollTo().performClick()
        warte(hasTestTag("handel-angebote"))
        compose.onNodeWithTag("handel-angebote").performClick()
        warte(hasTestTag("angebot-12"))
        compose.onNodeWithTag("angebot-12").performClick()
        warte(hasTestTag("markt-gegenangebot"))
        for (tag in listOf("markt-buchen","markt-ablehnen","markt-gegenangebot"))
            compose.onNodeWithTag(tag).assertIsNotEnabled()
    }

    @Test fun handelsseitenVomBrettBisZumZurueckgezogenenAngebot() {
        val kurs=Kurs(BRETTER,Bruch.von(2),ZIEGEL,Bruch.von(1))
        var stand by mutableStateOf(z.copy(spieler=z.spieler.map { if (it.id==a) it.copy(rohstoffe=lager) else it },
            kapitel=k.copy(handel=Tauschbuch(kurse=listOf(kurs)))))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme { KapitelSpiel(stand,a,{ stand=KapitelRegeln.schritt(stand,it).zustand },{}) }
        }
        fun tippen(tag: String) {
            warte(hasTestTag(tag) and isEnabled())
            compose.onNodeWithTag(tag).performClick()
            compose.mainClock.advanceTimeBy(300)
        }
        warte(hasText("Handel"))
        compose.onNodeWithText("Handel").performScrollTo().performClick()
        warte(hasTestTag("markt-buchen") and isEnabled())
        bild("handel-inland")
        compose.onNodeWithText("Übernehmen").performScrollTo().performClick()
        warte(hasText("2 : 1") and hasTestTag("tauschverhaeltnis"))
        tippen("handel-aussen")
        warte(hasTestTag("steg-plaetze"))
        bild("handel-ausland")
        tippen("handel-innen")
        warte(hasText("2 : 1") and hasTestTag("tauschverhaeltnis"))
        tippen("markt-buchen")
        compose.runOnIdle { assertTrue(stand.kapitel!!.angebote.isEmpty()) }
        tippen("markt-bestaetigen")
        warte(hasTestTag("angebot-12"))
        bild("handel-angebote")
        tippen("angebot-12")
        tippen("markt-buchen")
        compose.runOnIdle { assertTrue(stand.kapitel!!.angebote.isEmpty()) }
    }

    @Test fun goldmarkImInlandUndAmSteg() = geldhandel(Standard.GOLDSTANDARD)
    @Test fun markImInlandUndAmHafen() = geldhandel(Standard.FIAT)

    private fun geldhandel(standard: Standard) {
        val gold=standard==Standard.GOLDSTANDARD
        val konto=Geld.cent(6250)
        val amt=if (gold) Muenzamt(listOf(Praegung(0)),mapOf(a to Geldbeutel(mapOf(0 to konto)))) else null
        val hafen=Bau(8,a,HAFEN,ecke=KartenEcke(-8,0),modern=!gold)
        val stand=z.copy(spieler=z.spieler.map { if (it.id==a) it.copy(geldkonto=konto,rohstoffe=lager) else it },
            marktpreise=Rohstoff.entries.associateWith { Geld.cent(250) },
            kapitel=k.copy(standard=standard,muenzamt=amt,bauten=k.bauten+hafen))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme { KapitelSpiel(stand,a,{ fail("Nur die Vorschau ist geöffnet") },{}) }
        }
        warte(hasText("Handel"))
        compose.onNodeWithText("Handel").performScrollTo().performClick()
        warte(hasTestTag("geld-$standard"))
        compose.onNodeWithTag("tauschverhaeltnis").assertDoesNotExist()
        repeat(2) {
            compose.onNodeWithTag("markt-plus").performScrollTo().performClick()
            compose.mainClock.advanceTimeBy(200)
        }
        compose.onNodeWithTag("markt:gesamtpreis").assertTextEquals("7,50")
        bild("handel-$standard")
        compose.onNodeWithTag("handel-aussen").performScrollTo().performClick()
        warte(hasTestTag("markt-Import"))
        compose.onNodeWithTag("steg-plaetze").assertDoesNotExist()
        compose.onNodeWithTag("geld-$standard").assertExists()
        compose.onNodeWithTag("markt-Export").performScrollTo().performClick()
        warte(hasTestTag("geben"))
        compose.onNodeWithTag("nehmen").assertDoesNotExist()
    }

    @Test fun handelsUndAnleihenarchivVomBrettOeffnenUndFiltern() {
        val tausch=KapitelHandelsbeleg(1,4,Standard.ROHSTOFF,a,BRETTER,4,ZIEGEL,2,
            partner=b,unterschrift="AA",gegenzeichnung="BB")
        val import=KapitelHandelsbeleg(2,7,Standard.GOLDSTANDARD,a,nehmen=KOHLE,gegenmenge=2,
            betrag=Geld.cent(270),ort=8)
        val alt=Schuld(10,b,a,4,Geld.mark(2),false,500,
            ausgabe=AnleiheAusgabe(1,Standard.GOLDSTANDARD,listOf(AnleiheZahlung(3,Standard.FIAT,Geld.cent(210),true))))
        val neu=Schuld(11,a,null,6,Geld.mark(5),false,200,2,1,naechsterZins=5,
            ausgabe=AnleiheAusgabe(4,Standard.FIAT))
        val stand=z.copy(rundenzähler=4,aktiverSpieler=b,zugStatus=ZugStatus(14,b,ZugPhase.Zug),
            kapitel=k.copy(standard=Standard.FIAT,handelsarchiv=listOf(tausch,import),
                schulden=listOf(neu),getilgteAnleihen=listOf(alt))).kapitelsicht(a)
        // Das Brett zeichnet laufend. Bei angehaltener Testuhr auch den Bildlauf im Beleg takten.
        compose.mainClock.autoAdvance=false
        fun zeile(text: String) {
            warte(hasText(text))
            val ziel=compose.onNodeWithText(text)
            if (!ziel.isDisplayed()) {
                val papier=compose.onNode(hasScrollAction() and hasAnyDescendant(hasText(text)))
                val fenster=papier.fetchSemanticsNode().boundsInRoot
                val knoten=ziel.fetchSemanticsNode()
                val abstand=knoten.positionInRoot.y+knoten.size.height/2f-fenster.center.y
                papier.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f,abstand) }
                compose.mainClock.advanceTimeBy(800)
            }
            ziel.assertIsDisplayed()
        }
        compose.setContent {
            CZBTheme { KapitelSpiel(stand,a,{ fail("Das Archiv darf keine Buchung auslösen") },{}) }
        }
        warte(hasText("Handel"))
        compose.onNodeWithText("Handel").performScrollTo().performClick()
        warte(hasTestTag("handel-archiv"))
        compose.onNodeWithTag("handel-archiv").performScrollTo().performClick()
        warte(hasTestTag("archiv:Kapitel"))
        compose.onNodeWithTag("handel:1").assertDoesNotExist()
        compose.onNodeWithTag("archiv:Kapitel").performClick()
        warte(hasText("Alle Kapitel"))
        compose.onNodeWithText("Alle Kapitel").performClick()
        warte(hasTestTag("handel:1"))
        bild("handel-archiv")
        compose.onNodeWithTag("handel:1").performClick()
        zeile("2,70 GM")
        bild("handelsarchiv")
        if (compose.onAllNodesWithText("Zum Archiv").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithText("Zum Archiv").performClick()
            warte(hasTestTag("archiv:Rohstoff"))
        }
        compose.onNodeWithTag("archiv:Rohstoff").performClick()
        warte(hasText("Ziegel"))
        compose.onNodeWithText("Ziegel").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("handel:1").assertDoesNotExist()
        compose.onNodeWithTag("handel:0").performClick()
        zeile("Kürzel · BB")
        compose.onNodeWithText("Kürzel · AA").assertExists()
        compose.onNodeWithText("Finanzen").performScrollTo().performClick()
        warte(hasTestTag("finanzen-archiv"))
        compose.onNodeWithTag("finanzen-archiv").performClick()
        warte(hasText("Getilgt"))
        compose.onNodeWithText("Getilgt").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Bankanleihe № 11 · Runde 5").assertDoesNotExist()
        compose.onNodeWithText("Private Anleihe № 10 · Runde 2").performClick()
        warte(hasText("Nennwert · 2,00 GM"))
        zeile("Runde 4 · Tilgung inkl. offener Zinsen · 2,10 M")
        bild("anleihenarchiv")
    }

    @Test fun alteEinlageNurAbholenUndZurHuetteWechseln() {
        var stand by mutableStateOf(z)
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                SpielVollbildDialog("Vorräte",{},hauptseite=true,darstellung=Darstellung.TABELLE) {
                    KapitelVorraete(stand,a,stand.kapitelZugplan(),2,null,true,"",{},
                        { stand=KapitelRegeln.schritt(stand,stand.auftrag(it)).zustand },{})
                }
            }
        }
        warte(hasContentDescription("3D-Ansicht",substring=true))
        compose.onNodeWithText("Einlagern").assertDoesNotExist()
        compose.onNodeWithTag("einlage-plus").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("2 kg Gold abholen").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertEquals(7,stand.kapitel!!.bau(2).einlagen[a]) }
        compose.onNodeWithTag("lagerort-3").performClick()
        compose.mainClock.advanceTimeBy(500)
        warte(hasContentDescription("3D-Ansicht",substring=true))
        compose.onNodeWithTag("lagerware-ZIEGEL").assertExists()
        bild("huette")
        compose.onNodeWithTag("lager-plan").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("umlagern").assertDoesNotExist()
    }

    @Test fun industrieZeigtDenSchadenErstAufAbrufUndDasEreignisbuchBuchtNichts() {
        val mine=Bau(8,a,EISENMINE,feld=angrenzendeFelder(links)[3],modern=true)
        // Die Brauerei deckt den Eigenbedarf, damit keine unabhängige Nahrungswarnung vor dem Brett liegt.
        val markt=k.bau(1).copy(lager=lager+(GETREIDE to 4))
        val brauerei=Bau(9,a,BRAUEREI,feld=angrenzendeFelder(links)[4])
        val v=Vorfall(3,Vorfallart.MINENUNGLUECK,listOf(mine),umgebung=listOf(markt,brauerei))
        val stand=z.copy(rundenzähler=4,kapitel=k.copy(standard=Standard.GOLDSTANDARD,
            bauten=listOf(markt,brauerei,mine.copy(werksausfall=true),k.bau(4)),reiche=k.reiche+(a to Reich(vorfaelle=listOf(v)))))
        assertTrue(stand.kapitelZugplan().nahrungsluecken().isEmpty())
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme { KapitelSpiel(stand,a,{ fail("Das Lesen darf keine Aktion senden") },{}) }
        }
        warte(hasTestTag("kapitel-plan-taste"))
        compose.onNodeWithTag("vorfall").assertDoesNotExist()
        compose.onNodeWithTag("kapitel-plan-taste").performClick()
        warte(hasTestTag("kapitel-zugplan"))
        val plan=compose.onNodeWithTag("kapitel-zugplan")
        plan.performScrollToNode(hasTestTag("plan-Ereignisse"))
        compose.onNodeWithTag("vorfall-3").assertDoesNotExist()
        compose.onNodeWithTag("plan-Ereignisse").assertTextContains("Ereignisse (1)").performClick()
        compose.mainClock.advanceTimeBy(300)
        plan.performScrollToKey("ereignisse")
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("vorfall-3").performClick()
        warte(hasTestTag("minenunglueckszene"))
        drehungPruefen("minenunglueckszene")
        compose.onNodeWithText("Schließen").performClick()
        compose.mainClock.advanceTimeBy(400)
        val mehr=compose.onAllNodesWithText("Mehr").fetchSemanticsNodes().isNotEmpty()
        if (mehr) {
            compose.onNodeWithText("Mehr").performClick()
            warte(hasText("Bücher"))
        }
        compose.onNodeWithText("Bücher").performClick()
        warte(hasText("Strategiebuch"))
        compose.onNodeWithText("Strategiebuch").performScrollTo().performClick()
        warte(hasTestTag("strategie-ABFANGEN"))
        compose.onNodeWithTag("strategie-ABFANGEN").performScrollTo().performClick()
        warte(hasText("Mit Ritterwache · Kriegsrisiko"))
        bild("strategie-abfangen")
        warte(hasText("Ereignisbuch"))
        compose.onNodeWithText("Ereignisbuch").performScrollTo().performClick()
        warte(hasTestTag("ereignis-legende"))
        compose.onNodeWithTag("ereignis-legende").performScrollToNode(hasTestTag("buch-runde-3"))
        compose.onNodeWithTag("buch-runde-3").performClick()
        warte(hasTestTag("minenunglueckszene"))
        compose.onNodeWithTag("vorfall").assertDoesNotExist()
        compose.onNodeWithText("Runde 4 · Land").assertIsDisplayed()
    }

    @Test fun buchZeigtBeideBaustellenUndDieKriegsentscheidungenOhneAktion() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Ereignisbuch() } }
        val liste=compose.onNodeWithTag("ereignis-legende")
        for ((eintrag,szene) in listOf("GOLDSTANDARD" to "muenzbaustelle","FIAT" to "zentralbankbaustelle",
                "BRANDSTIFTUNG" to "kriegsszene","PROVOZIERT" to "kriegsszene",
                "UNPROVOZIERT" to "kriegsszene","UNTERLASSEN" to "kriegsszene")) {
            val tag="beispiel-$eintrag"
            liste.performScrollToKey(tag)
            warte(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
            warte(hasTestTag(szene))
            if (szene=="kriegsszene") warte(hasContentDescription("3D-Schauplatz geladen"))
            compose.onNodeWithTag(tag).assertIsSelected()
            compose.onNodeWithTag("kapitel-weiter").assertDoesNotExist()
            compose.onNodeWithText("Krieg erklären").assertDoesNotExist()
            bild("buch-$eintrag")
        }
    }

    @Test fun zugplanZeigtBeiEinemBrandBeideGebaeudebilderUndDieReparatur() {
        val bauten=listOf(k.bau(2),k.bau(3))
        val fall=Vorfall(0,Vorfallart.SABOTAGE,bauten,"Bert")
        val stand=z.copy(kapitel=k.copy(bauten=k.bauten.map { if (it in bauten) it.copy(zerstoert=true,abgebrannt=true) else it },
            reiche=k.reiche+(a to Reich(vorfaelle=listOf(fall)))))
        var geoeffnet: Bau?=null
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme {
            Zugereignisse(stand,a,stand.kapitelZugplan().copy(engpaesse=emptyList()),{},{},{},{ geoeffnet=it })
        } }
        compose.onNodeWithTag("plan-Ereignisse").assertTextContains("Ereignisse (1)").performClick()
        warte(hasTestTag("vorfall-0"))
        for (bau in bauten) compose.onNodeWithTag("vorfall-0-bild-${bau.id}",useUnmergedTree=true).assertIsDisplayed()
        bild("zugplan-brand")
        compose.onAllNodesWithText("Reparatur")[1].performClick()
        compose.runOnIdle { assertEquals(3,geoeffnet?.id) }
        compose.onNodeWithTag("vorfall-0").performClick()
        warte(hasTestTag("sabotageszene"))
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")=="true") {
            // Filament läuft mit der realen Bildzeit. Auch das zweite Haus soll schon eingestürzt sein.
            repeat(38) {
                compose.mainClock.advanceTimeBy(120)
                android.os.SystemClock.sleep(120)
            }
            bild("zugplan-brandszene",120)
        }
    }

    @Test fun ereignisbuchWechseltZwischenDenSpaltenAufDemselbenBlatt() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { BuecherDialog(startPrimitiv=true) {} } }
        warte(hasText("Ereignisbuch"))
        compose.onNodeWithText("Ereignisbuch").performClick()
        warte(hasTestTag("waldbrandszene"))
        compose.onNodeWithTag("beispiel-WALDBRAND").assertIsSelected()
        compose.onNodeWithText("Beispiel · Beide Zeitalter").assertIsDisplayed()
        val liste=compose.onNodeWithTag("ereignis-legende")
        val zeilen=listOf("WALDBRAND","FLUTWELLE","FORSTUNFALL","ERDBEBEN").map {
            compose.onNodeWithTag("beispiel-$it").fetchSemanticsNode().boundsInRoot
        }
        assertTrue(zeilen.zipWithNext().all { (a,b) -> a.bottom<=b.top })
        liste.performScrollToNode(hasTestTag("beispiel-SABOTAGE"))
        val links=compose.onNodeWithTag("beispiel-SABOTAGE-primitiv").fetchSemanticsNode().boundsInRoot
        val rechts=compose.onNodeWithTag("beispiel-SABOTAGE").fetchSemanticsNode().boundsInRoot
        assertTrue(zeilen.all { it.left==links.left && it.right==rechts.right })
        val szene=compose.onNodeWithTag("waldbrandszene").fetchSemanticsNode().boundsInRoot
        assertTrue(links.top==rechts.top && links.right<rechts.left && rechts.right<szene.left)
        val text=compose.onNodeWithText("Das Feuer beginnt",substring=true).fetchSemanticsNode().boundsInRoot
        assertTrue("Die Szene darf den Text nicht verdecken",szene.bottom<=text.top)
        bild("ereignisbuch")
        drehungPruefen("waldbrandszene")
        liste.performScrollToNode(hasTestTag("beispiel-MINENUNGLUECK"))
        for (art in listOf("WERKSUNFALL","MINENUNGLUECK")) {
            val feld=compose.onNodeWithTag("beispiel-$art").fetchSemanticsNode().boundsInRoot
            assertTrue(feld.left==rechts.left && feld.right==rechts.right)
        }
        compose.onNodeWithTag("beispiel-MINENUNGLUECK").performClick()
        warte(hasTestTag("minenunglueckszene"))
        compose.onNodeWithTag("beispiel-MINENUNGLUECK").assertIsSelected()
        compose.onNodeWithTag("waldbrandszene").assertDoesNotExist()
        compose.onNodeWithTag("beispiel").assertDoesNotExist()
        bild("ereignisbuch-industrie")
        compose.onNodeWithTag("beispiel-SABOTAGE").performClick()
        warte(hasTestTag("sabotageszene"))
        bild("ereignisbuch-sabotage")
    }

    @Test fun asteroideneinschlagZeigtDrehbarenKraterImEreignisbuch() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Ereignisbuch(startPrimitiv=true) } }
        val tag="beispiel-ASTEROIDENEINSCHLAG"
        compose.onNodeWithTag("ereignis-legende").performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
        warte(hasTestTag("asteroideneinschlagszene"))
        compose.onNodeWithTag(tag).assertIsSelected()
        compose.onNodeWithText("Beispiel · Beide Zeitalter").assertIsDisplayed()
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")=="true") {
            repeat(32) {
                compose.mainClock.advanceTimeBy(120)
                android.os.SystemClock.sleep(120)
            }
            bild("ereignisbuch-asteroideneinschlag")
        }
        drehungPruefen("asteroideneinschlagszene")
    }

    @Test fun strategiebuchVergleichtBauplaetzeUndBehaeltDasBeispielBeimBuchwechsel() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { BuecherDialog {} } }
        warte(hasText("Regelbuch"))
        compose.onNodeWithText("Regelbuch").assertIsSelected()
        compose.onNodeWithText("Strategiebuch").performScrollTo().performClick()
        warte(hasTestTag("strategie-BONUS"))
        bild("strategie-baufolge")
        compose.onNodeWithTag("strategie-BONUS").performScrollTo().performClick()
        warte(hasTestTag("strategie-ergebnis"))
        val ergebnis=compose.onNodeWithTag("strategie-ergebnis")
        ergebnis.performScrollTo().assertTextContains("4 Bretter und 2 Ziegel · 2 weitere Bauten")
        bild("strategie-ringbonus")
        compose.onNodeWithText("Äußerer Ring").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(200)
        ergebnis.assertTextContains("2 Bretter und 2 Ziegel · Ein weiterer Bau")
        compose.onNodeWithText("0").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(200)
        ergebnis.assertTextContains("0 Bretter und 2 Ziegel · Kein weiterer Bau")
        compose.onNodeWithText("Regelbuch").performScrollTo().performClick()
        warte(hasText("Regelbuch") and isSelected())
        ergebnis.assertDoesNotExist()
        compose.onNodeWithText("Strategiebuch").performScrollTo().performClick()
        warte(hasTestTag("strategie-ergebnis"))
        compose.onNodeWithText("Äußerer Ring").assertIsSelected()
        ergebnis.assertTextContains("0 Bretter und 2 Ziegel · Kein weiterer Bau")
    }

    @Test fun strategiebuchZeigtKutschenketteUndAbzug() {
        compose.setContent { CZBTheme(darkTheme=false) { Strategiebuch() } }
        compose.onNodeWithTag("strategie-ERSCHLIESSUNG").performScrollTo().performClick()
        compose.onNodeWithText("1 von 3 angeschlossen · 1 Kutsche").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Zum Ritter").performScrollTo().performClick()
        compose.onNodeWithText("2 von 3 angeschlossen · 1 Kutsche").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Bis zur Grube").performScrollTo().performClick()
        compose.onNodeWithText("3 von 3 angeschlossen · 2 Kutschen").performScrollTo().assertIsDisplayed()
        bild("strategie-erschliessung")
        compose.onNodeWithText("Ritter abziehen").performScrollTo().performClick()
        compose.onNodeWithText("0 von 3 angeschlossen · 0 Kutschen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Zurück zum Plan").performScrollTo().performClick()
        compose.onNodeWithText("3 von 3 angeschlossen · 2 Kutschen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Zum Förster").performScrollTo().performClick()
        compose.onNodeWithText("Ritter abziehen").performScrollTo().performClick()
        compose.onNodeWithText("1 von 3 angeschlossen · 1 Kutsche").performScrollTo().assertIsDisplayed()
    }

    @Test fun strategiebuchSpieltAbfangenMitUndOhneEskorteDurch() {
        compose.setContent { CZBTheme(darkTheme=false) { Strategiebuch() } }
        compose.onNodeWithTag("strategie-ABFANGEN").performScrollTo().performClick()
        compose.onNodeWithText("1 Ritter · 2 Nahrung").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Vor Ort").performScrollTo().performClick()
        compose.onNodeWithText("1 Ritter · 0 Nahrung").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Abfangen üben").performScrollTo().performClick()
        compose.onNodeWithText("Pyromane abgefangen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Der Frieden bleibt bestehen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Wachritter").performScrollTo().performClick()
        compose.onNodeWithText("Pyromane abgefangen").assertDoesNotExist()
        compose.onNodeWithText("2 Kanten").performScrollTo().performClick()
        compose.onNodeWithText("2 Ritter · 4 Nahrung").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Du würdest Krieg erklären").performScrollTo().assertIsDisplayed()
        bild("strategie-abfangen-wache")
        compose.onNodeWithText("Abfangen üben").performScrollTo().performClick()
        compose.onNodeWithText("Krieg · 1 Ritter verloren").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Zurück zum Plan").performScrollTo().performClick()
        compose.onNodeWithText("Panzer").performScrollTo().performClick()
        compose.onNodeWithText("Kein Zugriff möglich").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Abfangen üben").assertDoesNotExist()
    }

    @Test fun annektionZeigtDenBesitzerNachDemWiederaufbau() {
        compose.setContent { CZBTheme(darkTheme=false) { Strategiebuch() } }
        compose.onNodeWithTag("strategie-ANNEKTION").performScrollTo().performClick()
        compose.onNodeWithText("Industrieszenario").assertIsDisplayed()
        compose.onNodeWithText("Die Ruine ist neutral.", substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Du").performScrollTo().performClick()
        compose.onNodeWithText("Der Hafen gehört jetzt dir.", substring=true).performScrollTo().assertIsDisplayed()
        bild("strategie-annektion")
        compose.onNodeWithText("Der Gegner").performScrollTo().performClick()
        compose.onNodeWithText("Der bisherige Besitzer gewinnt den Hafen zurück", substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ein Dritter").performScrollTo().performClick()
        compose.onNodeWithText("Der Hafen gehört dem dritten Spieler.", substring=true).performScrollTo().assertIsDisplayed()
    }

    @Test fun genozidVergleichtLetztenStandortMitStegUndHauptbahnhof() {
        compose.setContent { CZBTheme(darkTheme=false) { Strategiebuch() } }
        compose.onNodeWithTag("strategie-GENOZID").performScrollTo().performClick()
        compose.onNodeWithText("Kapitelspiel · Goldstandard").assertIsDisplayed()
        compose.onNodeWithText("Du scheidest aus", substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Markt und Steg").performScrollTo().performClick()
        compose.onNodeWithText("Du bleibst in der Partie.", substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Hauptbahnhof").performScrollTo().performClick()
        compose.onNodeWithText("Er bleibt in deinem Besitz", substring=true).performScrollTo().assertIsDisplayed()
        bild("strategie-genozid")
    }

    @Test fun schmalesStrategiebuchZeigtAlleSeitenMitRueckweg() {
        compose.setContent { CZBTheme(darkTheme=true) { Box(Modifier.width(360.dp)) { Strategiebuch() } } }
        for (seite in Strategie.entries) {
            val taste=compose.onNodeWithTag("strategie-${seite.name}")
            taste.performScrollTo().performClick()
            compose.onNodeWithTag("strategie-liste").assertDoesNotExist()
            compose.onNodeWithText(seite.frage).assertIsDisplayed()
            if (seite == Strategie.ERSCHLIESSUNG) {
                compose.onNodeWithText("Bis zur Grube").performScrollTo().performClick()
                compose.onNodeWithText("3 von 3 angeschlossen · 2 Kutschen").performScrollTo().assertIsDisplayed()
            }
            if (seite == Strategie.ABFANGEN) {
                compose.onNodeWithText("3 Kanten").performScrollTo().performClick()
                compose.onNodeWithText("1 Ritter · 3 Nahrung").performScrollTo().assertIsDisplayed()
            }
            if (seite == Strategie.WACHE) {
                compose.onNodeWithText("2 von 6 Gebäuden geschützt").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("In der Mitte").performScrollTo().performClick()
                compose.onNodeWithText("6 von 6 Gebäuden geschützt").performScrollTo().assertIsDisplayed()
            }
            compose.onNodeWithText(seite.tipp).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Zur Liste").performClick()
            taste.assertIsSelected()
        }
    }

    @Test fun schmalesEreignisbuchWechseltZwischenLegendeUndSzene() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme { Box(Modifier.width(360.dp)) { Ereignisbuch() } } }
        warte(hasTestTag("beispiel-FLUTWELLE"))
        compose.onNodeWithTag("beispiel-FLUTWELLE").performClick()
        warte(hasTestTag("flutwelleszene"))
        compose.onNodeWithTag("ereignis-legende").assertDoesNotExist()
        compose.onNodeWithText("Zur Liste").performClick()
        warte(hasTestTag("ereignis-legende"))
        compose.onNodeWithTag("beispiel-FLUTWELLE").assertIsSelected()
    }

    private fun forstunfall(vorrat: Map<Rohstoff,Int>): SpielZustand {
        val forst=k.bau(7).copy(besitzer=a,feld=angrenzendeFelder(links)[3],zerstoert=true,forstunfallRunde=3)
        return z.copy(rundenzähler=4,kapitel=k.copy(bauten=listOf(k.bau(1).copy(lager=vorrat),forst,k.bau(4))))
    }

    @Test fun forstunfallZeigtDrehbareSzeneUndBuchtErstBeimNeubau() {
        val stand=forstunfall(lager+holzbau)
        val gesendet=mutableListOf<de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion>()
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                KapitelSpiel(stand,a,{ gesendet.add(it) },{})
            }
        }
        warte(hasTestTag("forstszene"))
        compose.onNodeWithText("Forsthaus zerstört").assertIsDisplayed()
        compose.onNodeWithText("Neu bauen").assertIsEnabled()
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")=="true") {
            repeat(10) {
                compose.mainClock.advanceTimeBy(160)
                android.os.SystemClock.sleep(175)
            }
            bild("forstunfall")
            bild("forstunfall-blick",900)
        }
        drehungPruefen("forstszene")
        assertTrue(gesendet.isEmpty())
        compose.onNodeWithText("Neu bauen").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("forstunfall").assertDoesNotExist()
        assertEquals(listOf(stand.auftrag(Auftrag(REPARIEREN,7))),gesendet)
    }

    @Test fun forstunfallOhneBaustoffeLaesstSichOhneBuchungSchliessen() {
        val stand=forstunfall(emptyMap())
        var geschlossen by mutableStateOf(false)
        val ebene=Spielebene()
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                val leisten=Spielleisten({}, {}, rememberSpielseiten(a), ebene)
                CompositionLocalProvider(LocalSpielleisten provides leisten) {
                    if (!geschlossen) ForstunfallDialog(stand,stand.kapitel!!.bau(7),{ geschlossen=true },{ fail("Keine Buchung erwartet") })
                }
            }
        }
        warte(hasTestTag("forstszene"))
        compose.runOnIdle {
            assertEquals(1,ebene.ereignisse)
            assertEquals(0,ebene.kinder)
        }
        compose.onNodeWithText("Neu bauen").assertIsNotEnabled()
        compose.onNodeWithText("Später").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle {
            assertTrue(geschlossen)
            assertEquals(0,ebene.ereignisse)
        }
    }

    private fun naturkrise(art: Naturgefahr, gebaeude: List<BauteilTyp>, vorrat: Map<Rohstoff,Int>): SpielZustand {
        val ziele=gebaeude.mapIndexed { i,typ -> Bau(7+i,a,typ,feld=angrenzendeFelder(links)[3+i]) }
        val schaden=ziele.map { it.copy(zerstoert=true,abgebrannt=art==Naturgefahr.WALDBRAND) }
        val karte=if (art==Naturgefahr.FLUTWELLE) {
            val feld=ziele.single().feld!!
            val ufer=feld.kanten().single { it.anfang!=links && it.ende!=links }
            val see=angrenzendeFelder(ufer).single { it!=feld }
            val welt=z.karte!!
            welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position==see })
        } else z.karte
        return z.copy(rundenzähler=4,karte=karte,kapitel=k.copy(
            reiche=k.reiche+(a to Reich(naturmeldung=Naturmeldung(art,ziele))),
            bauten=listOf(k.bau(1).copy(lager=vorrat),k.bau(4))+schaden))
    }

    private fun krisenszene(name: String) {
        val tag=name+"szene"
        warte(hasTestTag(tag))
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")=="true") {
            repeat(8) {
                compose.mainClock.advanceTimeBy(100)
                android.os.SystemClock.sleep(150)
            }
            bild(name,640)
            bild(name+"-verlauf",720)
        }
        drehungPruefen(tag)
    }

    private fun drehungPruefen(tag: String) {
        val szene=compose.onNodeWithTag(tag)
        fun winkel()=szene.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertEquals("0 Grad",winkel())
        szene.performTouchInput { swipeRight() }
        compose.mainClock.advanceTimeBy(400)
        assertNotEquals("0 Grad",winkel())
        compose.onNodeWithContentDescription("Ansicht zurücksetzen").performClick()
        compose.mainClock.advanceTimeBy(300)
        assertEquals("0 Grad",winkel())
    }

    @Test fun waldbrandLaesstBeideBetriebeEinzelnReparieren() {
        var stand by mutableStateOf(naturkrise(Naturgefahr.WALDBRAND,listOf(FOERSTER,SCHREINER),
            mapOf(BRETTER to 4,ZIEGEL to 2)))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                KapitelSpiel(stand,a,{ stand=KapitelRegeln.schritt(stand,it).zustand },{})
            }
        }
        krisenszene("waldbrand")
        compose.onNodeWithText("Waldbrand").assertIsDisplayed()
        compose.onNodeWithTag("krise-reparieren-8").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("Repariert").assertExists()
        assertTrue(stand.kapitel!!.bau(7).zerstoert)
        assertFalse(stand.kapitel!!.bau(8).zerstoert)
        assertEquals(holzbau,stand.kapitel!!.bau(1).lager)
        compose.onNodeWithTag("krise-reparieren-7").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithTag("waldbrandszene").assertDoesNotExist()
        assertFalse(stand.kapitel!!.bau(7).zerstoert)
    }

    @Test fun einzelnerWaldbrandZeigtNurDenGetroffenenBetrieb() {
        val stand=naturkrise(Naturgefahr.WALDBRAND,listOf(FOERSTER),holzbau)
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                KapitelSpiel(stand,a,{ fail("Keine Buchung erwartet") },{})
            }
        }
        warte(hasTestTag("waldbrandszene"))
        compose.onNodeWithTag("krise-reparieren-7").assertIsEnabled()
        compose.onAllNodesWithText("Reparieren").assertCountEquals(1)
        compose.onNodeWithText("Später").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("waldbrandszene").assertDoesNotExist()
    }

    @Test fun flutwelleZeigtFischerUndKannOhneBuchungVertagtWerden() {
        val stand=naturkrise(Naturgefahr.FLUTWELLE,listOf(ANGLER),emptyMap())
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                KapitelSpiel(stand,a,{ fail("Keine Buchung erwartet") },{})
            }
        }
        krisenszene("flutwelle")
        compose.onNodeWithText("Flutwelle").assertIsDisplayed()
        compose.onNodeWithText("Fischer № 7").assertExists()
        compose.onNodeWithTag("krise-reparieren-7").assertIsNotEnabled()
        compose.onNodeWithText("Später").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("flutwelleszene").assertDoesNotExist()
    }

    @Test fun kriegsmeldungIstDrehbarUndLoestKeineAktionAus() {
        var quittiert=false
        val kamera=BetrachtungsTransformationsStatus(BetrachtungsTransformation(azimutGrad=60f))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                CompositionLocalProvider(LocalPartieKamera provides kamera) {
                    Kriegserklaerung(z,z.kriegserklaerung(a,b).copy(an=c,anlass=Kriegsanlass.BEISTAND,partner=b),{ quittiert=true })
                }
            }
        }
        warte(hasTestTag("kriegsszene"))
        warte(hasContentDescription("3D-Schauplatz geladen"))
        bild("krieg")
        val szene=compose.onNodeWithTag("kriegsszene")
        fun winkel()=szene.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        val alt=winkel()
        assertEquals("60 Grad",alt)
        szene.performTouchInput { swipeRight() }
        compose.mainClock.advanceTimeBy(500)
        assertNotEquals(alt,winkel())
        compose.onNodeWithContentDescription("Ansicht zurücksetzen").performClick()
        compose.mainClock.advanceTimeBy(300)
        assertEquals(alt,winkel())
        assertEquals(60f,kamera.azimutGrad,.01f)
        compose.onNodeWithText("Verstanden").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle { assertTrue(quittiert) }
    }

    private val markt=Bau(22,b,BAHNHOF,ecke=KartenEcke(16,0))
    private val ecke=KartenEcke(14,0)
    private val acker=Bau(27,b,ACKERBAU,feld=angrenzendeFelder(KartenKante.zwischen(ecke,markt.ecke!!)).first())
    private val brand=Kriegsmeldung(b,a,Kriegsanlass.BRAND,schaden=listOf(27),brand=Brandort(
        Brandweg(k.bau(1).copy(lager=emptyMap()),listOf(links,KartenEcke(1,2),KartenEcke(3,2),
            KartenEcke(5,2),KartenEcke(7,2),KartenEcke(9,2),KartenEcke(11,2),KartenEcke(13,2),ecke)),
        markt,acker,listOf(27)))
    private val brandspiel=z.copy(kapitel=k.copy(bauten=k.bauten+markt+acker,truppen=listOf(
        Truppe(30,b,Fahrzeug.RITTER,KartenEcke(17,2)),Truppe(31,b,Fahrzeug.PANZER,rechts))))

    private val nachBrand=brandspiel.copy(aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug),
        kapitel=brandspiel.kapitel!!.let { stand ->
            val opfer=stand.reiche.getValue(b).copy(brandstiftungen=mapOf(a to z.rundenzähler),
                brandorte=mapOf(a to requireNotNull(brand.brand)))
            stand.copy(reiche=stand.reiche+(b to opfer))
        })

    @Test fun kriegsberichtBuendeltAngriffeUndLaesstDieBrandreaktionOffen() {
        val stand=nachBrand.kapitel!!
        val notizen=listOf(
            Kriegsereignis.Gefecht(0,c,rechts,listOf(Kampfgruppe(c,Fahrzeug.RITTER,3,2),Kampfgruppe(b,Fahrzeug.RITTER,2,2))),
            Kriegsereignis.Gebaeude(0,c,b,Gebaeudeangriff.ZERSTOERUNG,listOf("Brauerei № 6","Förster № 7"),Fahrzeug.PANZER),
            Kriegsereignis.Gebaeude(0,c,b,Gebaeudeangriff.EROBERUNG,listOf("Ackerbau № 5"),Fahrzeug.RITTER),
            Kriegsereignis.Gebaeude(0,a,b,Gebaeudeangriff.BRAND,listOf("Ackerbau № 27"),Fahrzeug.PYROMANE)
        )
        val reich=stand.reiche.getValue(b).copy(kriegsbericht=notizen)
        val spiel=nachBrand.copy(kapitel=stand.copy(reiche=stand.reiche+(b to reich),kriege=listOf(Krieg(c,b))))
        val zeilen=spiel.kriegsbericht(b)
        assertEquals(notizen,zeilen.map { it.ereignis })
        assertTrue(spiel.kriegsbericht(a).isEmpty())
        val gesendet=mutableListOf<Auftrag>()
        var geschlossen=false
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) { Kriegsbericht(spiel,b,zeilen,{ geschlossen=true },{ gesendet+=it }) }
        }
        warte(hasTestTag("kriegsbericht"))
        compose.onNodeWithText("4 Ereignisse").assertExists()
        compose.onNodeWithText("Cara hat Ackerbau № 5 erobert.").assertExists()
        compose.onNodeWithText("Anna hat deinen Ackerbau № 27 niedergebrannt.").assertExists()
        bild("kriegsbericht")
        compose.onNodeWithText("Schauplatz").performScrollTo().performClick()
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithText("Abbrechen").performClick()
        warte(hasTestTag("kriegsbericht"))
        compose.onNodeWithText("Krieg erklären").performScrollTo().performClick()
        compose.onNodeWithText("Verstanden").performClick()
        compose.runOnIdle {
            assertEquals(Auftrag(KRIEG,partner=a),gesendet.single())
            assertTrue(geschlossen)
        }
    }

    @Test fun brandmeldungErklaertDemVerursacherDenKrieg() {
        val m=nachBrand.brandreaktionen(b,auchImKrieg=true).single()
        var geschlossen by mutableStateOf(false)
        var stand by mutableStateOf(nachBrand)
        val gesendet=mutableListOf<Auftrag>()
        fun buchen(auftrag: Auftrag) {
            gesendet+=auftrag
            stand=KapitelRegeln.schritt(stand,stand.auftrag(auftrag)).zustand
        }
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                if (!geschlossen) Brandmeldung(stand,m,{ geschlossen=true },::buchen)
                else Box(Modifier.width(360.dp)) {
                    KapitelPlan(stand,stand.spieler.first { it.id==b },stand.kapitelZugplan(),"",::buchen) {}
                }
            }
        }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithText("Anna hat deinen Ackerbau № 27 niedergebrannt.").assertExists()
        bild("niedergebrannt")
        compose.onNodeWithText("Krieg erklären").performClick()
        warte(hasTestTag("plan-Konfrontation"))
        compose.runOnIdle {
            assertTrue(geschlossen)
            assertEquals(Auftrag(KRIEG,partner=a),gesendet.single())
            assertTrue(stand.kapitel!!.feinde(b,a))
        }
        compose.onNodeWithTag("plan-Konfrontation").assertTextContains("Krieg erklärt · Anna").performClick()
        warte(hasText("Nach Brandstiftung"))
        compose.onNodeWithTag("konfrontation-0").assertHeightIsEqualTo(48.dp)
        bild("zugplan-krieg-nach-brand",ausschnitt="kapitel-zugplan")
        compose.onNodeWithTag("krieg-entfernen-0").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("plan-Konfrontation").assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(stand.kapitel!!.feinde(b,a))
            assertEquals(m,stand.brandreaktionen(b).single())
        }
    }

    @Test fun brandmeldungImKriegInformiertOhneNeueKriegserklaerung() {
        val stand=nachBrand.copy(kapitel=nachBrand.kapitel!!.copy(kriege=listOf(Krieg(a,b))))
        val m=stand.brandreaktionen(b,auchImKrieg=true).single()
        var geschlossen=false
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) { Brandmeldung(stand,m,{ geschlossen=true },{ fail() }) }
        }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithText("Anna hat deinen Ackerbau № 27 niedergebrannt.").assertExists()
        compose.onNodeWithText("Krieg erklären").assertDoesNotExist()
        bild("brandkrieg")
        compose.onNodeWithText("Verstanden").performClick()
        compose.runOnIdle { assertTrue(geschlossen) }
    }

    @Test fun brandVerkuerztDenMarschUndZeigtNurNaheTruppen() {
        val p=requireNotNull(brandspiel.schauplatz(brand))
        assertEquals(1,p.links.id)
        assertEquals(22,p.rechts.id)
        assertTrue(p.verkuerzt)
        assertEquals(listOf(30),p.truppen.map { it.id })
        assertTrue(p.teile.count { it.asset.name.startsWith("GELAENDE_") }>48)
        assertTrue(p.weg.size in 4..7)
        assertEquals(5,p.uebergang?.kanten)
        var erklaert=false
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) { Kriegserklaerung(brandspiel,brand,{}) { erklaert=true } }
        }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithText("Nach der Brandstiftung durch Anna an deinem Ackerbau № 27 kannst du Krieg führen.").assertExists()
        bild("brand")
        compose.onNodeWithText("Krieg erklären").performClick()
        compose.runOnIdle { assertTrue(erklaert) }
        assertEquals("Nach der Brandstiftung durch deinen Pyromanen erklärt dir Bert den Krieg.",z.kriegstext(brand,false))
        val hilfe=z.kriegstext(brand.copy(anlass=Kriegsanlass.BEISTAND,an=c,partner=a),false)
        assertTrue(hilfe.contains("Anna (Aggressor)") && hilfe.contains("Bert (Verteidiger)"))
    }

    private val weg=listOf(KartenEcke(-6,8),KartenEcke(-5,6),KartenEcke(-4,4),KartenEcke(-3,2),
        KartenEcke(-2,0),KartenEcke(0,0),KartenEcke(2,0),KartenEcke(3,-2),KartenEcke(4,-4),KartenEcke(5,-6))
    private val steg=Bau(11,a,HAFEN,ecke=weg.first(),lager=lager)
    private val gross=Bau(12,b,GROSSBAHNHOF,ecke=KartenEcke(6,-8))
    private val brauerei=Bau(13,b,BRAUEREI,feld=angrenzendeFelder(KartenKante.zwischen(weg.last(),gross.ecke!!)).first())
    private val diagonal=z.copy(karte=z.karte!!.copy(gelaendefelder=z.karte!!.gelaendefelder.filterNot {
        it.position.ecken().sumOf { e -> e.x } < -18
    }),kapitel=k.copy(nummer=24,bauten=listOf(steg,gross,brauerei,
        Bau(14,b,ACKERBAU,feld=angrenzendeFelder(gross.ecke!!).first { it!=brauerei.feld }),
        Bau(15,a,ANGLER,feld=angrenzendeFelder(steg.ecke!!).first { f -> f.ecken().sumOf { it.x }>=-18 })),
        truppen=listOf(Truppe(20,a,Fahrzeug.RITTER,weg[1]),Truppe(21,b,Fahrzeug.RITTER,KartenEcke(8,-8)))))
    private val feuer=Kriegsmeldung(b,a,Kriegsanlass.BRAND,schaden=listOf(13),
        brand=Brandort(Brandweg(steg,weg),gross,brauerei,listOf(13)))

    private val suedost=KartenEcke(10,4)
    private val zweiKanten=z.copy(kapitel=k.copy(bauten=k.bauten.take(3)+
        k.bau(4).copy(ecke=suedost)+k.bau(5).copy(feld=angrenzendeFelder(suedost)[1])+
        k.bau(6).copy(feld=angrenzendeFelder(suedost)[4])))

    private fun meldung(name: String, m: Kriegsmeldung, vorschau: Boolean=false, stand: SpielZustand=diagonal) {
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) { Kriegserklaerung(stand,m,{},if (vorschau) ({}) else null) }
        }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithText(if (vorschau) "Krieg erklären" else "Verstanden").assertExists()
        bild(name)
    }

    @Test fun angriffVomStegAufGrossmarkt() {
        val p=diagonal.schauplatz(feuer)!!
        assertTrue(p.teile[0].ort.x<p.teile[1].ort.x && p.teile[0].ort.z>p.teile[1].ort.z)
        assertEquals(1,p.feuer.size)
        meldung("antwort",feuer)
        if (InstrumentationRegistry.getArguments().getString("brandfilm")=="true") {
            repeat(40) { bild("feuer$it",80) }
        }
    }

    @Test fun beistandNachBrand() = meldung("brandhilfe",feuer.copy(an=c,partner=a,anlass=Kriegsanlass.BEISTAND))
    @Test fun ohneGrund() = meldung("grundlos",zweiKanten.kriegserklaerung(a,b),stand=zweiKanten)
    @Test fun ohneGrundBestaetigen() = meldung("warnung",zweiKanten.kriegserklaerung(a,b),true,zweiKanten)
    @Test fun beistandOhneGrund() = meldung("hilfe",Kriegsmeldung(a,c,Kriegsanlass.BEISTAND,b))
    @Test fun beitritt() = meldung("beitritt",Kriegsmeldung(a,b,Kriegsanlass.BEITRITT,c))
    @Test fun allianz() = meldung("allianz",Kriegsmeldung(a,b,Kriegsanlass.ALLIANZ))

    @Test fun grenzkonfliktVorKrieg() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Kriegserklaerung(z,z.kriegserklaerung(a,b),{}) {} } }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        bild("grenzwarnung")
    }

    private fun abfangen(krieg: Boolean, eskorte: Boolean=false) {
        val pyro=Truppe(23,b,Fahrzeug.PYROMANE,weg[2])
        val truppen=diagonal.kapitel!!.truppen+pyro
        val wache=if (eskorte) listOf(Truppe(22,a,Fahrzeug.RITTER,weg[1]),
            Truppe(24,b,Fahrzeug.RITTER,pyro.ecke)) else emptyList()
        val stand=diagonal.copy(kapitel=diagonal.kapitel!!.copy(truppen=truppen+wache,nummer=25,
            kriege=if (krieg) listOf(Krieg(a,b)) else emptyList()))
        var auftrag: Auftrag?=null
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Pyromanenabwehr(stand,pyro,null,{},{}) { auftrag=it } } }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        warte(hasTestTag("pyromane-abfangen"))
        val erklaerung=eskorte && !krieg
        compose.onNodeWithTag("pyromane-abfangen").assertTextEquals(if (erklaerung) "Krieg erklären und abfangen" else "Abfangen")
        if (!krieg && !eskorte) {
            compose.onNodeWithText("ohne Kriegserklärung",substring=true).assertExists()
            compose.onNodeWithText("bereits mit Bert im Krieg",substring=true).assertDoesNotExist()
        }
        bild(when { krieg -> "zugriff"; eskorte -> "eskorte"; else -> "abfangen" })
        compose.onNodeWithTag("pyromane-abfangen").performClick()
        compose.runOnIdle { assertEquals(stand.abfangauftrag(pyro),auftrag) }
    }
    @Test fun abfangenImFrieden() = abfangen(false)
    @Test fun abfangenMitRittereskorte() = abfangen(false,eskorte=true)
    @Test fun abfangenImKrieg() = abfangen(true)

    @Test fun vorschauVorDemBrand() {
        val pyro=Truppe(23,a,Fahrzeug.PYROMANE,weg.last(),brandweg=Brandweg(steg,weg))
        val stand=diagonal.copy(kapitel=diagonal.kapitel!!.copy(truppen=listOf(pyro)))
        val aktion=requireNotNull(stand.angriff(brauerei,pyro,BRAND_LEGEN))
        assertNull(aktion.hinweis)
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Angriffsdialog(stand,aktion,{},{}) } }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithTag("angriff-bestaetigen").assertExists()
        bild("brandlegen")
    }

    @Test fun aufforderungZumKriegsbeitritt() {
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Vertragsdialog(diagonal,Vertragsangebot(1,c,a,KRIEGSBEITRITT,b)) {} } }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        bild("angebot")
    }

    private fun allianzDialog(warnung: Boolean) {
        val reiche=mapOf(a to Reich(verdraengt=listOf(c)),b to Reich(aufrufe=listOf(Allianzaufruf(a,c))))
        val kriege=if (warnung) listOf(Krieg(a,b,true)) else emptyList()
        val stand=diagonal.copy(kapitel=diagonal.kapitel!!.copy(reiche=reiche,kriege=kriege))
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { AllianzDialog(stand,if (warnung) a else b) {} } }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        bild(if (warnung) "allianzwarnung" else "aufruf")
    }
    @Test fun allianzwarnung() = allianzDialog(true)
    @Test fun allianzangebot() = allianzDialog(false)

    @Test fun marschwegBleibtBeimSchwenkenAufBrettUndKarteAufDerInsel() {
        val insel=KartenHexagon(radius=3).felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) }
        val stand=z.copy(karte=z.karte!!.copy(gelaendefelder=insel),kapitel=k.copy(bauten=emptyList()))
        val modell=stand.kapitelbrett()
        val weg=Marschweg((-4..4 step 2).map { KartenEcke(it,0) },androidx.compose.ui.graphics.Color.Magenta)
        val kamera=BetrachtungsTransformationsStatus(BetrachtungsTransformation(zoom=1.8f))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                Spielbrett3D(modell,betrachtungsStatus=kamera,spielDarstellung=true,marschwege=listOf(weg))
            }
        }
        warte(hasTestTag("frachtwege"))
        val test=InstrumentationRegistry.getInstrumentation()
        for ((name,neigung) in listOf("brett" to 38f,"karte" to 90f)) {
            compose.runOnIdle { kamera.setze(kamera.transformation.copy(neigungGrad=neigung,fokusX=-4f)) }
            compose.onNodeWithTag("frachtwege").assertIsDisplayed()
            // Gelände und Pfade werden asynchron vorbereitet. Nur vor dem Schwenk abwarten.
            compose.waitUntil(20_000) {
                compose.mainClock.advanceTimeBy(100)
                inselmitte(test.uiAutomation.takeScreenshot()) != null
            }
            val bilder=(-4..4).map { x ->
                compose.runOnUiThread { kamera.setzeFokus(x.toFloat(),0f) }
                compose.mainClock.advanceTimeByFrame()
                requireNotNull(inselmitte(test.uiAutomation.takeScreenshot())) { "Insel oder Marschweg fehlt in $name bei $x" }
            }
            assertTrue("Kamera hat sich in $name nicht bewegt",bilder.first()-bilder.last() > .1f)
            bild("marsch-$name")
        }
    }

    /** In derselben Bildzeile müssen sich die Mitte des magentafarbenen Wegs
     * und die Mitte zwischen beiden Ufern gemeinsam bewegen. */
    private fun inselmitte(foto: android.graphics.Bitmap): Float? {
        try {
            val breite=foto.width
            val zeile=IntArray(breite)
            for (y in foto.height*2/5..foto.height*3/5 step 2) {
                foto.getPixels(zeile,0,breite,0,y,breite,1)
                var links=breite
                var rechts=-1
                var wegLinks=breite
                var wegRechts=-1
                var weg=0
                for ((x,rgb) in zeile.withIndex()) {
                    val r=android.graphics.Color.red(rgb)
                    val g=android.graphics.Color.green(rgb)
                    val b=android.graphics.Color.blue(rgb)
                    if (r>150 && g<100 && b>150) {
                        wegLinks=minOf(wegLinks,x)
                        wegRechts=x
                        weg++
                    }
                    if (r>b+40 && g>b+30 && g>120) {
                        links=minOf(links,x)
                        rechts=x
                    }
                }
                if (weg<breite/10 || rechts-links<breite/5) continue
                val mitte=(links+rechts)/2f
                assertEquals("Weg und Insel versetzt",mitte,(wegLinks+wegRechts)/2f,breite*.012f)
                return mitte/breite
            }
            return null
        } finally {
            foto.recycle()
        }
    }

    @Test fun frontAmStegOhneTruppenOderFahrtenBleibtInAllenAnsichtenSichtbar() {
        val leiste=Kartenleiste()
        val land=hex.felder().filter { it.zeile>=-4 }.map { GelaendeFeld(it,GelaendeTyp.EBENE) }
        val stand=z.copy(karte=z.karte!!.copy(gelaendefelder=land),
            kapitel=k.copy(kriege=listOf(Krieg(a,c)),bauten=listOf(
                Bau(196,a,HAFEN,ecke=KartenEcke(2,-8)),Bau(15,c,BAHNHOF,ecke=KartenEcke(-1,6)))))
        val modell=stand.kapitelbrett()
        val lage=MilitaerLage.kapitel(stand)
        val kamera=BetrachtungsTransformationsStatus(BetrachtungsTransformation(zoom=1.8f,neigungGrad=54f))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                CompositionLocalProvider(LocalKartenleiste provides leiste) {
                    Spielbrett3D(modell,betrachtungsStatus=kamera,spielDarstellung=true,
                        zeigeAnsichtsmodi=true,militaer=lage)
                }
            }
        }
        val front=hasContentDescription("Frontlinie zwischen den Einflussgebieten")
        warte(front)
        compose.onNode(front).assertIsDisplayed()
        bild("stegfront",1800)
        for (ansicht in listOf(KartenAnsicht.STRATEGISCH, KartenAnsicht.WIRTSCHAFTLICH,
            KartenAnsicht.MILITAERISCH, KartenAnsicht.STRATEGISCH, KartenAnsicht.WIRTSCHAFTLICH)) {
            compose.runOnIdle { leiste.steuerung!!.umschalten(ansicht) }
            compose.mainClock.advanceTimeBy(300)
            warte(front)
            compose.onNode(front).assertIsDisplayed()
        }
    }

    @Test fun brandruineBleibtBeimWechselZurFrontSichtbar() {
        val leiste=Kartenleiste()
        val ring=KartenHexagon(radius=4)
        val ruine=Bau(8,a,SCHREINER,feld=angrenzendeFelder(links).last(),zerstoert=true,abgebrannt=true)
        val stand=z.copy(karte=z.karte!!.copy(hexagon=ring,gelaendefelder=ring.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) }),
            kapitel=k.copy(kriege=listOf(Krieg(a,b)),bauten=listOf(k.bau(1).copy(ecke=KartenEcke(-4,0)),
                k.bau(4).copy(ecke=KartenEcke(4,0)),ruine),
                truppen=listOf(Truppe(9,a,Fahrzeug.RITTER,KartenEcke(-2,0)),Truppe(10,b,Fahrzeug.RITTER,KartenEcke(2,0)))))
        val modell=stand.kapitelbrett()
        assertTrue(modell.feldObjekte.any { it.typ.abgebrannt })
        val lage=MilitaerLage.kapitel(stand)
        val kamera=BetrachtungsTransformationsStatus(BetrachtungsTransformation(zoom=2.4f,neigungGrad=54f))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                CompositionLocalProvider(LocalKartenleiste provides leiste) {
                    Spielbrett3D(modell,betrachtungsStatus=kamera,spielDarstellung=true,
                        zeigeAnsichtsmodi=true,militaer=lage)
                }
            }
        }
        compose.waitUntil(20_000) {
            compose.mainClock.advanceTimeBy(80)
            leiste.steuerung!=null
        }
        compose.runOnIdle { leiste.steuerung!!.umschalten(KartenAnsicht.MILITAERISCH) }
        warte(hasTestTag("militaerkarte"))
        compose.onNodeWithContentDescription("Frontlinie zwischen den Einflussgebieten").assertIsDisplayed()
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")=="true") {
            repeat(12) {
                compose.mainClock.advanceTimeBy(160)
                android.os.SystemClock.sleep(200)
            }
        }
        bild("front")
        compose.runOnIdle { leiste.steuerung!!.umschalten(KartenAnsicht.MILITAERISCH) }
        compose.mainClock.advanceTimeBy(400)
        warte(hasContentDescription("Frontlinie zwischen den Einflussgebieten"))
        bild("ruine")
    }

    @Test fun reichFiltertKarteUndLeisteGemeinsamUndLaesstDieKetteAbschalten() {
        val felder=angrenzendeFelder(links)
        val betriebe=listOf(ACKERBAU,WINDMUEHLE,BAECKER,FOERSTER,SCHREINER).mapIndexed { i,typ ->
            Bau(i+2,a,typ,feld=felder[i])
        }
        val kueste=z.karte!!.copy(gelaendefelder=z.karte!!.gelaendefelder.filter { it.position.zeile>=-2 })
        val stand=z.copy(karte=kueste,kapitel=k.copy(bauten=listOf(k.bau(1))+betriebe))
        val plan=KapitelZugplan(mapOf(1 to true),emptyMap(),betriebe.associate { it.id to it.typ.rezepte },
            emptyMap(),emptyMap(),emptyList(),null,standortkosten=mapOf(1 to Standortkosten(marktplatzbedarf)))
        var ziel: KartenOrt?=null
        compose.setContent { CZBTheme(darkTheme=false) {
            Reichsvorschau(stand,a,plan,{ fail() },{ ziel=it })
        } }
        warte(hasTestTag("reich-rohstofffilter"))
        compose.onNodeWithTag("reich-ort-5").performClick()
        compose.onNodeWithTag("reich-rohstofffilter").performClick()
        compose.onNodeWithTag("reich-ware-MEHL").performScrollTo().performClick()
        compose.onNodeWithTag("reich-produktionskette").assertIsSelected()
        compose.onNodeWithTag("reich-ort-5").assertDoesNotExist()
        compose.onNodeWithTag("reich-betrieb-5").assertDoesNotExist()
        compose.onNodeWithTag("reich-ort-2").assertIsDisplayed()
        compose.onNodeWithTag("reich-betrieb-2").assertIsDisplayed()
        bild("mehlkette")
        compose.onNodeWithTag("reich-produktionskette").performClick().assertIsNotSelected()
        compose.onNodeWithTag("reich-ort-2").assertDoesNotExist()
        compose.onNodeWithTag("reich-betrieb-2").assertDoesNotExist()
        compose.onNodeWithTag("reich-ort-4").assertIsDisplayed()
        compose.onNodeWithTag("reich-betrieb-3").performClick()
        compose.onNodeWithText("Auf Karte").performClick()
        compose.runOnIdle { assertEquals(KartenOrt.Feld(felder[1]),ziel) }
        compose.onNodeWithTag("reich-filter-loeschen").performClick()
        compose.onNodeWithTag("reich-ort-5").assertIsDisplayed()
        compose.onNodeWithTag("reich-betrieb-2").assertIsDisplayed()
    }

    @Test fun standortsaldoFasstKarteLeisteUndAuswahlZusammen() {
        val markt=k.bau(1)
        val steg=Bau(4,a,HAFEN,ecke=rechts)
        val grossmarkt=Bau(5,a,GROSSBAHNHOF,ecke=KartenEcke(-10,0))
        val orte=listOf(markt,steg,grossmarkt)
        val kueste=z.karte!!.copy(gelaendefelder=z.karte!!.gelaendefelder.filter { feld ->
            feld.position.ecken().all { it.x<6 || it.y>=0 }
        })
        fun ring(ort: Bau, start: Int, vararg typen: BauteilTyp): List<Bau> {
            val felder=angrenzendeFelder(ort.ecke!!).filter { it in kueste.landNachPosition }
            return typen.mapIndexed { i,typ -> Bau(start+i,a,typ,feld=felder[i]) }
        }
        val betriebe=ring(markt,2,FOERSTER,SCHREINER)+ring(steg,6,ACKERBAU,LEHMINE,VIEHHOF)+
            ring(grossmarkt,9,ACKERBAU,WINDMUEHLE,BAECKER,FOERSTER,LEHMINE,VIEHHOF)
        val kapitel=k.copy(bauten=orte+betriebe,fahrten=listOf(Fahrt(1,4,Fahrzeug.KUTSCHE),Fahrt(1,5,Fahrzeug.KUTSCHE)))
        val stand=z.copy(karte=kueste,kapitel=kapitel)
        val laeufe=betriebe.associate { it.id to it.typ.rezepte }+(2 to FOERSTER.rezepte+FOERSTER.rezepte)
        val plan=KapitelZugplan(orte.associate { it.id to true },emptyMap(),laeufe,
            emptyMap(),emptyMap(),emptyList(),null,standortkosten=kapitel.standortkosten(a))
        var ziel: KartenOrt?=null
        compose.setContent { CZBTheme(darkTheme=false) {
            Reichsansicht(stand,stand.spieler.first(),plan,true,Reichsseite.KARTE,"",{},
                senden={ fail() },allein=null,schliessen={},zeigen={ ziel=it },verwalten={ fail() },
                angreifen={ fail() },aufstellen={ _,_ -> fail() },bewegen={ fail() })
        } }
        val modus=compose.onNodeWithTag("reich-standortsaldo")
        warte(hasTestTag("reich-standortsaldo"))
        bild("gebaeudesaldo")
        compose.onNodeWithTag("reich-ort-2").performClick()
        modus.assertIsNotSelected().performClick().assertIsSelected()
        compose.onNodeWithTag("reich-ort-2").assertDoesNotExist()
        compose.onNodeWithTag("reich-schild-3").assertDoesNotExist()
        compose.onNodeWithTag("reich-betrieb-3").assertDoesNotExist()
        compose.onNodeWithTag("reich-schild-1").assertIsDisplayed().assertTextContains("−1").assertTextContains("+2")
        compose.onNodeWithTag("reich-betrieb-1").assertTextContains("−1").assertTextContains("+2")
        compose.onNodeWithTag("reich-schild-4").assertIsDisplayed().assertTextContains("−2")
        compose.onNodeWithTag("reich-schild-5").assertIsDisplayed().assertTextContains("+1")
        bild("standortsaldo")
        compose.onNodeWithTag("reich-GEBAEUDE").performScrollTo().performClick()
        compose.onNodeWithTag("reich-KARTE").performScrollTo().performClick()
        warte(hasTestTag("reich-standortsaldo"))
        modus.assertIsSelected()
        compose.onNodeWithTag("reich-ort-1").performClick()
        compose.onAllNodesWithText("+2").assertCountEquals(2)
        compose.onNodeWithText("Auf Karte").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(KartenOrt.Ecke(links),ziel) }
        compose.onNodeWithTag("reich-rohstofffilter").performClick()
        compose.onNodeWithTag("reich-ware-STAMM").performScrollTo().performClick()
        compose.onNodeWithTag("reich-produktionskette").performClick()
        compose.onNodeWithTag("reich-betrieb-1").assertTextContains("±0")
        modus.performScrollTo().performClick().assertIsNotSelected()
        compose.onNodeWithTag("reich-ort-2").assertIsDisplayed()
        compose.onNodeWithTag("reich-betrieb-2").assertIsDisplayed()
        compose.onNodeWithTag("reich-produktionskette").assertIsNotSelected()
    }

    @Test fun ritterBautBeiLeeremFuhrparkUndKannDieNeueKutscheSofortWaehlen() {
        val ritter=Truppe(8,a,Fahrzeug.RITTER,KartenEcke(-6,0))
        var stand by mutableStateOf(z.copy(kapitel=k.copy(truppen=listOf(ritter),
            reiche=k.reiche+(a to Reich(frei=emptyMap())))))
        var gewaehlt: Ringfahrzeug?=null
        compose.setContent { CZBTheme(darkTheme=false) {
            androidx.compose.foundation.layout.BoxWithConstraints {
                val fahrzeuge=stand.kapitel!!.ringfahrzeuge(ritter)
                Kutschenring(ritter,fahrzeuge,{ gewaehlt=it },{},{
                    stand=KapitelRegeln.schritt(stand,stand.auftrag(it)).zustand
                }).Zeichnen(Offset(constraints.maxWidth/2f,constraints.maxHeight/2f),PaddingValues())
            }
        } }
        compose.onNodeWithTag("kutsche:1").assertDoesNotExist()
        compose.onNodeWithTag("segelboot-bauen").assertDoesNotExist()
        compose.onNodeWithTag("kutsche-bauen").assertIsDisplayed().performClick()
        compose.onNodeWithTag("kutsche:1").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(3,stand.kapitel!!.bau(1).lager[BRETTER])
            assertEquals(Ringfahrzeug(Fahrzeug.KUTSCHE,1),gewaehlt)
        }
        bild("ritter-kutschen")
    }

    @Test fun stegringMitVierBautasten() {
        val ring=Kutschenring(steg,emptyList(),{},{},{},listOf(Fahrzeug.RITTER,Fahrzeug.PYROMANE))
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) {
            androidx.compose.foundation.layout.BoxWithConstraints {
                ring.Zeichnen(Offset(constraints.maxWidth/2f,constraints.maxHeight/2f),PaddingValues())
            }
        } }
        warte(hasTestTag("markt-bauen"))
        compose.onNodeWithTag("markt-bauen").performClick()
        warte(hasTestTag("rekrutieren-RITTER"))
        compose.onNodeWithTag("rekrutieren-PYROMANE").assertExists()
        bild("ring")
    }

    @Test fun grenzkonfliktZeigtDieUeberlappung() {
        val grenze=z.kriegserklaerung(a,b)
        assertEquals(Kriegsanlass.GRENZE,grenze.anlass)
        assertTrue(grenze.grenze!!.umstritten.isNotEmpty())
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Kriegserklaerung(z,grenze,{}) } }
        warte(hasContentDescription("3D-Schauplatz geladen"))
        compose.onNodeWithText("Grenzkonflikt").assertExists()
        bild("grenze")
    }

    @Test fun goldentwicklungZeigtVerlaufErtragUndStegbuchungen() {
        val runden=(0..23).map { i ->
            val n=i.toLong()
            Goldrunde(i,mapOf(
                a to Goldwerte(2*n+(if (i>=12) 8 else 0),if (i==0) 0 else 2,if (i==12) 8 else 0),
                b to Goldwerte((n-5).coerceAtLeast(0)*3-(if (i>=15) 9 else 0),if (i<=5) 0 else 3,0,if (i==15) 9 else 0),
                c to Goldwerte(n/2,n%2)))
        }
        val orte=listOf(k.bau(1).copy(lager=mapOf(GOLD to 60)),k.bau(4).copy(lager=mapOf(GOLD to 48)),
            Bau(10,c,HAFEN,ecke=KartenEcke(-6,0),lager=mapOf(GOLD to 11)))
        val verlauf=Goldverlauf(runden,mapOf(a to Goldwerte(ertrag=2,importiert=4),b to Goldwerte(ertrag=3)))
        val stand=z.copy(rundenzähler=24,kapitel=k.copy(bauten=orte,goldverlauf=verlauf))
        val ausblick=Goldausblick(Bruch.von(2,100),5,listOf(FISCH),53,6,mapOf(c to 1L))
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme(darkTheme=false) {
                var offen by remember { mutableStateOf(false) }
                GoldstandardKarte(ausblick,false) { offen=true }
                if (offen) Goldentwicklung(stand,ausblick) { offen=false }
            }
        }
        compose.onNodeWithTag("goldstandard-karte").performClick()
        warte(hasTestTag("goldgraph"))
        compose.onNodeWithText("Runde 25 · aktuell").assertExists()
        compose.onNodeWithText("Erwarteter Ertrag · Runde 25").assertDoesNotExist()
        bild("goldbestand")
        compose.onNodeWithTag("gold-ERTRAG").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("Ertrag in kg Gold je Spieler und Runde").assertExists()
        compose.onNodeWithText("Erwarteter Ertrag · Runde 25").assertIsDisplayed()
        bild("goldprognose")
        compose.onNodeWithTag("goldgraph").performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Aktuelle Runde").assertExists()
        compose.onNodeWithText("Erwarteter Ertrag · Runde 25").assertIsDisplayed()
        bild("goldertrag")
        compose.onNodeWithText("Aktuelle Runde").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 25 · aktuell").assertExists()
        compose.onNodeWithTag("gold-GESAMT").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("2,38 Ztr.").assertIsDisplayed()
        compose.onNodeWithText("119 kg").assertIsDisplayed()
        compose.onNodeWithText("6 kg").assertIsDisplayed()
        compose.onNodeWithText("5 kg gebucht · 1 kg ausstehend").assertIsDisplayed()
        compose.onNodeWithText("Prognose bis Runde 78").assertIsDisplayed()
        bild("goldgesamt")
        compose.onNodeWithContentDescription("Vorherige Runde").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 24").assertIsDisplayed()
        compose.onNodeWithText("110 kg").assertIsDisplayed()
        compose.onNodeWithText("Gesamtertrag").assertIsDisplayed()
        compose.onNodeWithText("5 kg gebucht · 1 kg ausstehend").assertDoesNotExist()
        compose.onNodeWithText("Prognose bis Runde 78").assertIsDisplayed()
        compose.onNodeWithText("Aktuelle Runde").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("Nächste Runde").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 26 · Prognose").assertExists()
        compose.onNodeWithText("120 kg").assertExists()
        compose.onNodeWithTag("gold-zielrunde").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 78 · Prognose · Inflationsziel").assertExists()
        compose.onNodeWithText("432 kg").assertExists()
        compose.onNodeWithContentDescription("Nächste Runde").assertIsNotEnabled()
        compose.onNodeWithTag("gold-BESTAND").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 25 · aktuell").assertExists()
        compose.onNodeWithTag("gold-BUCHUNGEN").performClick()
        warte(hasTestTag("goldbuchungen"))
        compose.onNodeWithText("Erwarteter Ertrag · Runde 25").assertDoesNotExist()
        compose.onNodeWithText("Import 4 · Export 0 · Saldo +4",useUnmergedTree=true).assertIsDisplayed()
        bild("goldbuchungen")
        compose.onNodeWithTag("goldbuchungen").performScrollToIndex(20)
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Anna").assertIsDisplayed()
        compose.onNodeWithTag("goldbuchungen").performScrollToIndex(12)
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Import 8 · Export 0 · Saldo +8",useUnmergedTree=true).performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 13").assertIsDisplayed()
        compose.onNodeWithText("Schließen").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag("goldentwicklung").assertDoesNotExist()
    }

    @Test fun goldbuchungenGruppierenBestandUndErtragJeSpielerInEinerRundenzeile() {
        val d=SpielerId("D")
        val spieler=listOf(Spieler(a,"Alexander"),Spieler(b,"Berta"),Spieler(c,"Caesar"),Spieler(d,"David"))
        val runden=(8..19).map { i ->
            val n=i.toLong()
            Goldrunde(i,mapOf(
                d to Goldwerte((n-12).coerceAtLeast(0)*2,if (i>=13) 2 else 0),
                c to Goldwerte(n-6,1),
                b to Goldwerte(bestand=4),
                a to Goldwerte((n-17).coerceAtLeast(0)*9+if (i>=17) 7 else 0,when {
                    i>17 -> 9
                    i==17 -> 7
                    else -> 0
                })))
        }
        val stand=z.copy(spieler=spieler,rundenzähler=20,kapitel=k.copy(goldverlauf=Goldverlauf(runden)))
        val ausblick=Goldausblick(null,5,emptyList(),null,12,erschliessungOffen=true)
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=true) { Goldentwicklung(stand,ausblick) {} } }
        compose.onNodeWithTag("gold-BUCHUNGEN").performClick()
        warte(hasTestTag("goldbuchungen"))
        spieler.forEach { compose.onNodeWithText(it.name).assertExists() }
        compose.onNodeWithText("∑ = Bestand").assertIsDisplayed()
        compose.onNodeWithText("Δ = Ertrag der Runde").assertIsDisplayed()
        compose.onAllNodesWithText("∑").assertCountEquals(spieler.size)
        compose.onAllNodesWithText("Δ").assertCountEquals(spieler.size)
        bild("gold-doppelspalten")
        compose.onNodeWithText("25",useUnmergedTree=true).performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Runde 20").assertIsDisplayed()
        compose.onNodeWithText("Aktuelle Runde").assertExists()
    }

    @Test fun goldbuchungenVerschiebenNamenUndWerteGemeinsamNebenDerRundennummer() {
        val spieler=(1..10).map { Spieler(SpielerId("S$it"),"Spieler $it") }
        val werte=spieler.withIndex().reversed().associate { (i,p) -> p.id to Goldwerte(101L+i,1) }
        val stand=z.copy(spieler=spieler,aktiverSpieler=spieler.first().id,rundenzähler=36,
            kapitel=k.copy(goldverlauf=Goldverlauf(listOf(Goldrunde(35,werte)))))
        val ausblick=Goldausblick(null,5,emptyList(),null,spieler.size.toLong())
        compose.setContent { CZBTheme { Goldentwicklung(stand,ausblick) {} } }
        compose.onNodeWithTag("gold-BUCHUNGEN").performClick()
        val runde=compose.onNodeWithText("36",useUnmergedTree=true)
        val links=runde.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left
        compose.onNodeWithText("Spieler 1").assertIsDisplayed()
        compose.onNodeWithText("101",useUnmergedTree=true).assertIsDisplayed()
        compose.onNodeWithText("Spieler 10").assertIsNotDisplayed()
        bild("gold-viele-spieler")
        compose.onNodeWithTag("goldbuchungen").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Spieler 10").assertIsDisplayed()
        compose.onNodeWithText("110",useUnmergedTree=true).assertIsDisplayed()
        assertEquals(links,runde.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left,1f)
    }

    @Test fun tippAmEndeDesGesamtgraphenZeigtDieErsteGoldstandardrunde() {
        val stand=z.copy(rundenzähler=56,kapitel=k.copy(bauten=listOf(k.bau(1).copy(lager=emptyMap(),grubengold=581))))
        val ausblick=Goldausblick(null,5,emptyList(),62,14,mapOf(a to 14L))
        compose.setContent { CZBTheme { Goldentwicklung(stand,ausblick) {} } }
        compose.onNodeWithTag("gold-GESAMT").performClick()
        compose.onNodeWithTag("goldgraph").performTouchInput { click(Offset(right-1,center.y)) }
        compose.onNodeWithText("Runde 119 · Prognose · Goldstandard").assertExists()
        compose.onNodeWithText("1449 kg").assertExists()
        compose.onNodeWithText("Aktuelle Runde").performClick()
        compose.onNodeWithText("Runde 57 · aktuell").assertExists()
        compose.onNodeWithText("581 kg").assertExists()
    }

    @Test fun erschliessungZeigtFoerderdauerUndDauerquelle() {
        val berichte=listOf(
            Goldmeldung(a,27,1,Goldereignis.ERRICHTET,fund=Goldfund(11,2)),
            Goldmeldung(b,28,1,Goldereignis.ERRICHTET,fund=Goldfund(null,1)),
        )
        compose.setContent { CZBTheme { Goldnachrichten(z,berichte,{},{}) } }
        compose.onNodeWithText("Anna hat Goldvorkommen erschlossen.").assertExists()
        compose.onNodeWithText("6 Förderrunden · 11 kg bei bis zu 2 kg je Runde").assertExists()
        compose.onNodeWithText("Unerschöpflich · 1 kg je Runde").assertExists()
    }

    @Test fun erschoepfteMineHatEigenenDialogMitStandortUndRestbestand() {
        val feld=angrenzendeFelder(rechts)[1]
        val mine=Bau(10,b,GOLDMINE,feld=feld,modern=true,grubengold=2)
        val meldungen=listOf(Goldmeldung(b,10,0,Goldereignis.ERSCHOEPFT,feld=feld),
            Goldmeldung(b,10,0,Goldereignis.INTEGRIERT,feld=feld))
        val stand=z.copy(kapitel=k.copy(bauten=k.bauten+mine,
            reiche=k.reiche+(a to Reich(goldmeldungen=meldungen))))
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme { KapitelSpiel(stand,a,{ fail() },{}) } }
        warte(hasText("Goldabbau"))
        compose.onNodeWithText("Goldmine erschöpft").assertDoesNotExist()
        compose.onNodeWithText("Verstanden").performClick()
        warte(hasText("Goldmine erschöpft"))
        compose.onNodeWithText("2 kg Gold zur Abholung",substring=true).assertExists()
        compose.onNodeWithText("Wo?").performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Goldmine erschöpft").assertDoesNotExist()
        compose.onNodeWithText("Goldabbau").assertDoesNotExist()
    }

    @Test fun goldmeldungenZeigenBeidePhasenJeGrube() {
        val berichte=Goldereignis.entries.mapIndexed { i,art -> Goldmeldung(if (i<2) a else b,27,i,art) }
        compose.mainClock.autoAdvance=false
        compose.setContent { CZBTheme(darkTheme=false) { Goldnachrichten(z,berichte,{},{}) } }
        warte(hasText("Goldabbau"))
        compose.onNodeWithText("Wo?").assertDoesNotExist()
        compose.onNodeWithText("Anna hat eine Goldgrube errichtet.").assertExists()
        compose.onNodeWithText("Anna hat den Goldabbau in seine Wirtschaft integriert.").assertExists()
        compose.onNodeWithText("Bert hat im Krieg eine Goldgrube erobert.").assertExists()
        compose.onNodeWithText("Bert hat eine eroberte Goldgrube in seine Wirtschaft integriert.").assertExists()
        bild("gold")
    }

    @Test fun ereignisseOhneMeldungenLassenSichFuerDasRisikoOeffnenUndSchliessen() {
        val stand=z.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD))
        compose.setContent {
            CZBTheme { Zugereignisse(stand,a,stand.kapitelZugplan().copy(engpaesse=emptyList()),{},{},{},{}) }
        }
        val zeile=compose.onNodeWithTag("plan-Ereignisse")
        zeile.assertTextContains("Ereignisse (0)").performClick()
        compose.onNodeWithText("Höhere Gewalt · Risiko",substring=true).assertExists()
        zeile.performClick()
        compose.onNodeWithText("Höhere Gewalt · Risiko",substring=true).assertDoesNotExist()
    }

    @Test fun zugplanOeffnetGoldErneutUndBietetSammelreparatur() {
        val grube=Bau(10,b,GOLDMINE,feld=angrenzendeFelder(rechts)[1])
        val ort=k.bau(4)
        val meldung=Goldmeldung(b,10,0,Goldereignis.INTEGRIERT,k.goldanschluss(z.karte!!,grube,ort))
        val ruine=Bau(11,a,FOERSTER,feld=angrenzendeFelder(links)[3],zerstoert=true)
        val stand=z.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD,bauten=k.bauten+grube+ruine,
            reiche=k.reiche+(a to Reich(goldmeldungen=listOf(meldung)))))
        val auftraege=mutableListOf<Auftrag>()
        var ziel: KartenOrt?=null
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme { Zugereignisse(stand,a,stand.kapitelZugplan(),{ auftraege.add(it) },{ ziel=it },{},{}) }
        }
        warte(hasTestTag("plan-Ereignisse"))
        compose.onNodeWithText("Goldabbau (1)").assertDoesNotExist()
        compose.onNodeWithTag("plan-Ereignisse").performClick()
        repeat(2) { i ->
            warte(hasText("Goldabbau (1)"))
            compose.onNodeWithText("Goldabbau (1)").performClick()
            warte(hasTestTag("goldgrubenszene"))
            compose.onNodeWithText("Ertragsringe",substring=true).assertExists()
            compose.onNodeWithText(if (i==0) "Verstanden" else "Wo?").performClick()
            compose.mainClock.advanceTimeBy(400)
        }
        assertEquals(grube.kartenziel(),ziel)
        assertTrue(auftraege.isEmpty())
        compose.onNodeWithText("Alle reparieren").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(Auftrag(ALLE_REPARIEREN)),auftraege) }
    }

    @Test fun woFaehrtZurAusgewaehltenBotGrubeUndBehaeltSieBeimKartenwechsel() {
        val gruben=listOf(1,3).map { i -> Bau(10+i,b,GOLDMINE,feld=angrenzendeFelder(rechts)[i]) }
        val stand=z.copy(kapitel=k.copy(bauten=k.bauten+gruben),
            spieler=z.spieler.map { if (it.id==b) it.copy(steuerung=SpielerSteuerung.BOT) else it })
        val berichte=gruben.map { Goldmeldung(b,it.id,0,Goldereignis.ERRICHTET) }
        lateinit var kameras: PartieKameras
        var offen by mutableStateOf(true)
        compose.mainClock.autoAdvance=false
        compose.setContent {
            CZBTheme {
                kameras=rememberPartieKameras()
                KameraZumReich(kameras.aktiv,stand)
                val zeigen=rememberPlankamera(kameras.aktiv,hex,1L)
                if (offen) Goldnachrichten(stand,berichte,zeigen) { offen=false }
            }
        }
        warte(hasText("Goldabbau"))
        compose.onNodeWithText("Verstanden").assertExists()
        compose.onNodeWithText("Schauplatz",substring=true).performClick()
        warte(hasText(gruben.last().titel()))
        compose.onNodeWithText(gruben.last().titel()).performClick()
        compose.mainClock.advanceTimeBy(300)
        if (InstrumentationRegistry.getArguments().getString("szenenbilder")=="true") {
            val laedt=SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
            warte(hasTestTag("goldgrubenszene") and !hasAnyDescendant(laedt))
        }
        bild("gold-wo")
        compose.onNodeWithText("Wo?").performClick()
        compose.mainClock.advanceTimeBy(650)
        compose.onNodeWithText("Goldabbau").assertDoesNotExist()
        val ziel=requireNotNull(gruben.last().kartenziel()).nahblick(hex,BetrachtungsTransformation())
        compose.runOnIdle {
            assertEquals(ziel,kameras.aktiv.transformation)
            kameras.waehle(true)
        }
        compose.mainClock.advanceTimeBy(650)
        compose.runOnIdle { assertEquals(ziel.copy(neigungGrad=90f),kameras.aktiv.transformation) }
    }

    @Test fun bauplanAendernUndKriegserklaerungGetrenntZuruecknehmen() {
        val ruine=Bau(10,a,LAGER,feld=angrenzendeFelder(links)[3],zerstoert=true)
        var breite by mutableStateOf(320.dp)
        var stand by mutableStateOf(z.copy(kapitel=k.copy(bauten=k.bauten+ruine)))
        fun buchen(auftrag: Auftrag) {
            stand=KapitelRegeln.schritt(stand,stand.auftrag(auftrag)).zustand
        }
        buchen(Auftrag(REPARIEREN,ruine.id))
        buchen(Auftrag(KRIEG,partner=b))
        compose.setContent {
            CZBTheme(darkTheme=true) {
                Box(Modifier.width(breite)) {
                    KapitelPlan(stand,stand.spieler.first(),stand.kapitelZugplan(),"",::buchen) {}
                }
            }
        }
        val plan=compose.onNodeWithTag("kapitel-zugplan")
        fun aufklappen(titel: String) {
            plan.performScrollToNode(hasTestTag("plan-$titel"))
            compose.onNodeWithTag("plan-$titel").performClick()
        }
        aufklappen("Baupläne")
        compose.onNodeWithTag("bauplan-0").assertHeightIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Pausieren").performScrollTo().performClick()
        compose.onNodeWithTag("pausiert-0").assertHeightIsEqualTo(48.dp)
        val fortsetzen=compose.onNodeWithContentDescription("Fortsetzen").performScrollTo()
        val position=fortsetzen.fetchSemanticsNode().boundsInRoot
        val text=compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
            and hasAnyAncestor(hasTestTag("pausiert-0")),useUnmergedTree=true)
        text.performTouchInput { swipeLeft() }
        assertTrue(text.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()>0f)
        assertEquals(position,fortsetzen.fetchSemanticsNode().boundsInRoot)
        aufklappen("Konfrontation")
        compose.onNodeWithTag("krieg-entfernen-0").performScrollTo().assertIsDisplayed()
        bild("zugplan-pausiert",ausschnitt="kapitel-zugplan")
        compose.runOnIdle { breite=600.dp }
        compose.onNodeWithTag("pausiert-0").assertHeightIsEqualTo(48.dp)
        bild("zugplan-breit",ausschnitt="kapitel-zugplan")
        compose.onNodeWithTag("krieg-entfernen-0").performClick()
        compose.runOnIdle {
            assertFalse(stand.kapitel!!.feinde(a,b))
            assertEquals(ruine.id,stand.kapitel!!.reiche.getValue(a).pausierteBauten.single().id)
        }
        fun taste(titel: String)=compose.onNode(hasText(titel) or hasContentDescription(titel))
        taste("Fortsetzen").performScrollTo().performClick()
        taste("Pausieren").performScrollTo().assertIsDisplayed()
        bild("zugplan-aktiv",ausschnitt="kapitel-zugplan")
        taste("Pausieren").performClick()
        taste("Streichen").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(stand.kapitel!!.bau(ruine.id).zerstoert)
            assertTrue(stand.kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty())
        }
    }

    @Test fun baupauseListetVerbindungUndBetriebsauftragGetrennt() {
        val markt=k.bau(1).copy(lager=lager+(ZIEGEL to 2))
        val welt=z.karte!!.copy(gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val feld=welt.landNachPosition.keys.first { links.ring(it) in 3..6 }
        var stand by mutableStateOf(z.copy(karte=welt,kapitel=k.copy(bauten=listOf(markt),nummer=2)))
        fun buchen(auftrag: Auftrag) {
            stand=KapitelRegeln.schritt(stand,stand.auftrag(auftrag)).zustand
        }
        buchen(Auftrag(BAU,bau=SCHREINER,feld=feld))
        buchen(Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE))
        buchen(Auftrag(AUTO_AUS,2))
        compose.setContent {
            CZBTheme(darkTheme=true) {
                Box(Modifier.width(600.dp)) {
                    KapitelPlan(stand,stand.spieler.first(),stand.kapitelZugplan(),"",::buchen) {}
                }
            }
        }
        compose.onNodeWithTag("plan-Baupläne").performClick()
        compose.onNodeWithTag("bau-pausieren-0").performScrollTo().performClick()
        compose.onNodeWithText("Wird pausiert").assertIsDisplayed()
        compose.onNodeWithText("Wird entfernt").assertIsDisplayed()
        compose.onNodeWithText("• Automatik aus",substring=true).assertIsDisplayed()
        bild("zugplan-pause-folgen")
        compose.onNodeWithTag("plan-folgen-bestaetigen").performClick()
        compose.runOnIdle {
            assertEquals(listOf(BAU,VERBINDEN),stand.kapitel!!.reiche.getValue(a).pausierteBauten.map { it.vorgang })
            assertTrue(stand.planposten(a).isEmpty())
        }
        compose.onNodeWithTag("pausiert-1").assertHeightIsEqualTo(48.dp)
        val pausiert=compose.runOnIdle { stand }
        fun fortsetzen()=compose.onNodeWithTag("bau-fortsetzen-0").performScrollTo().performClick()
        fortsetzen()
        compose.onNodeWithTag("plan-fortsetzung").assertIsDisplayed()
        compose.onNodeWithText("Mitpausierte Aufträge").assertIsDisplayed()
        compose.onNodeWithText("• Verbindung",substring=true).assertIsDisplayed()
        compose.onNodeWithText("• Automatik aus",substring=true).assertDoesNotExist()
        bild("zugplan-fortsetzen")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.runOnIdle { assertEquals(pausiert,stand) }
        compose.onNodeWithTag("bau-fortsetzen-1").performScrollTo().performClick()
        compose.onNodeWithTag("plan-einzeln-fortsetzen").assertDoesNotExist()
        compose.onNodeWithTag("plan-alle-fortsetzen").assertIsEnabled()
        compose.onNodeWithText("Abbrechen").performClick()
        fortsetzen()
        compose.onNodeWithTag("plan-alle-fortsetzen").performClick()
        compose.runOnIdle {
            val neu=stand.kapitel!!
            assertEquals(feld,neu.bau(neu.fahrten.single().nach).feld)
            assertTrue(neu.reiche.getValue(a).pausierteBauten.isEmpty())
            assertTrue(neu.reiche.getValue(a).manuell.isEmpty())
        }
        compose.onNodeWithTag("bauplan-1").assertHeightIsEqualTo(48.dp)
        bild("zugplan-fortgesetzt",ausschnitt="kapitel-zugplan")
        compose.runOnIdle {
            val kapitel=pausiert.kapitel!!
            val reich=kapitel.reiche.getValue(a).copy(frei=emptyMap())
            stand=pausiert.copy(kapitel=kapitel.copy(reiche=kapitel.reiche+(a to reich)))
        }
        fortsetzen()
        compose.onNodeWithTag("plan-alle-fortsetzen").assertIsNotEnabled()
        compose.onNodeWithText("Gemeinsames Fortsetzen nicht möglich",substring=true).assertIsDisplayed()
        compose.onNodeWithTag("plan-einzeln-fortsetzen").performClick()
        compose.runOnIdle {
            val neu=stand.kapitel!!
            assertTrue(neu.fahrten.isEmpty())
            assertEquals(feld,neu.bau(neu.reiche.getValue(a).pausierteBauten.single().ziel).feld)
            stand=pausiert
        }
        compose.onNodeWithTag("bau-streichen-0").performScrollTo().performClick()
        compose.onNodeWithText("Wird pausiert").assertDoesNotExist()
        compose.onNodeWithText("Wird entfernt").assertIsDisplayed()
        compose.onNodeWithTag("plan-folgen-bestaetigen").performClick()
        compose.runOnIdle { assertTrue(stand.kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty()) }
    }

    @Test fun kriegMitFolgenErstNachBestaetigungAusDemPlanEntfernen() {
        var stand by mutableStateOf(z)
        val senden=mutableListOf<Auftrag>()
        fun buchen(a: Auftrag) {
            stand=KapitelRegeln.schritt(stand,stand.auftrag(a)).zustand
        }
        buchen(Auftrag(KRIEG,partner=b))
        buchen(Auftrag(FRIEDENSANGEBOT,partner=b))
        buchen(Auftrag(KRIEGSBEITRITT,partner=c,gegen=b))
        val frei=Auftrag(FREIGEBEN,1,geben=BRETTER)
        buchen(frei)
        compose.setContent {
            CZBTheme(darkTheme=false) {
                Box(Modifier.width(600.dp)) {
                    KapitelPlan(stand,stand.spieler.first(),stand.kapitelZugplan(),"",{ senden.add(it); buchen(it) }) {}
                }
            }
        }
        val plan=compose.onNodeWithTag("kapitel-zugplan")
        plan.performScrollToNode(hasTestTag("plan-Konfrontation"))
        compose.onNodeWithTag("plan-Konfrontation").performClick()
        val entfernen=compose.onNodeWithTag("krieg-entfernen-0")
        entfernen.performScrollTo().performClick()
        compose.onNodeWithTag("plan-abhaengigkeiten").assertIsDisplayed()
        compose.onNodeWithText("• Frieden angeboten · Bert").assertIsDisplayed()
        compose.onNodeWithText("• Kriegsbeitritt angeboten · Cara · gegen Bert").assertIsDisplayed()
        bild("zugplan-folgen")
        compose.onNodeWithText("Abbrechen").performClick()
        compose.runOnIdle {
            assertTrue(senden.isEmpty())
            assertEquals(2,stand.kapitel!!.vertraege.size)
        }
        entfernen.performClick()
        compose.onNodeWithTag("plan-folgen-bestaetigen").performClick()
        compose.runOnIdle {
            assertTrue(senden.single().bestaetigt)
            assertTrue(stand.kapitel!!.vertraege.isEmpty())
            assertFalse(stand.kapitel!!.feinde(a,b))
            assertEquals(listOf(frei),stand.kapitel!!.reiche.getValue(a).zugbuch)
        }
        compose.onNodeWithTag("plan-Konfrontation").assertDoesNotExist()
    }

    @Test fun einzelnesAngebotUnterDerSummeEntfernenUndDirekttauschSperren() {
        val markt=k.bau(4).copy(lager=mapOf(ZIEGEL to 5))
        var stand by mutableStateOf(z.copy(kapitel=k.copy(bauten=k.bauten.map { if(it.id==4) markt else it })))
        fun buchen(a: Auftrag) {
            stand=KapitelRegeln.schritt(stand,stand.auftrag(a)).zustand
        }
        val gebot=Auftrag(ANGEBOT,geben=BRETTER,nehmen=ZIEGEL,partner=b)
        buchen(gebot)
        buchen(gebot.copy(menge=2))
        buchen(gebot.copy(vorgang=DIREKTTAUSCH,unterschrift="AA",gegenzeichnung="BB"))
        compose.setContent {
            CZBTheme(darkTheme=true) {
                Box(Modifier.width(360.dp)) {
                    KapitelPlan(stand,stand.spieler.first(),stand.kapitelZugplan(),"",::buchen) {}
                }
            }
        }
        compose.onNodeWithTag("kapitel-zugplan").performScrollToNode(hasTestTag("plan-Kooperation"))
        compose.onNodeWithTag("plan-Kooperation").performClick()
        compose.onNodeWithTag("einzelposten-0").performScrollTo().performClick()
        compose.onNodeWithTag("buchung-0").assertHeightIsEqualTo(48.dp)
        compose.onNodeWithTag("buchung-entfernen-1-gesperrt").performScrollTo().performClick()
        compose.onNodeWithText("Ein anderer Spieler hat bereits zugestimmt.").assertIsDisplayed()
        compose.onNodeWithText("Verstanden").performClick()
        bild("zugplan-einzelposten",ausschnitt="kapitel-zugplan")
        compose.onNodeWithTag("buchung-entfernen-0-0").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2,stand.kapitel!!.angebote.single().angebot.menge)
            assertEquals(1,stand.kapitel!!.handelsarchiv.size)
        }
        compose.onNodeWithTag("buchung-entfernen-0").performClick()
        compose.onNodeWithTag("buchung-entfernen-0-gesperrt").assertIsDisplayed()
    }

    @Test fun konfrontationEnthaeltEinzelneMaerscheUndKooperationDenGesamttausch() {
        val marsch=Auftrag(MARSCH,4,fahrzeug=Fahrzeug.RITTER,via=listOf(links),ecke=KartenEcke(2,0),geben=NAHRUNG)
        val tausch=Auftrag(STEGTAUSCH,1,geben=BRETTER,nehmen=ZIEGEL,menge=4,gegenmenge=2)
        val buch=listOf(marsch,tausch,marsch.copy(id=5),tausch.copy(id=4))
        compose.setContent { CZBTheme { Column {
            Buchungsgruppe(z,buch.filter { it.militaerisch }.map { Planposten(it) },true)
            Buchungsgruppe(z,buch.filterNot { it.militaerisch }.map { Planposten(it) },false)
        } } }
        compose.onNodeWithTag("plan-Konfrontation").performClick()
        compose.onNodeWithTag("plan-Kooperation").performClick()
        compose.onNodeWithTag("konfrontation-1").assertExists()
        compose.onNodeWithTag("buchung-1").assertDoesNotExist()
        compose.onNode(hasText("8") and hasAnyAncestor(hasTestTag("buchung-0")),useUnmergedTree=true).assertExists()
    }

    @Test fun zugplanRichtetBeideSpaltenAuchBeiEinseitigenBuchungenRechtsAus() {
        val tausch=Auftrag(DIREKTTAUSCH,partner=b,geben=LEHM,nehmen=ZIEGEL,menge=4,gegenmenge=2)
        val reich=Reich(zugbuch=listOf(tausch,tausch,tausch.copy(vorgang=ANGEBOT)))
        val felder=angrenzendeFelder(links)
        val betriebe=listOf(LEHMINE,FOERSTER,SCHREINER,BRAUEREI,ZIEGELBRENNER).mapIndexed { i,typ ->
            Bau(10+i,a,typ,feld=felder[i])
        }
        val stand=z.copy(kapitel=k.copy(reiche=k.reiche+(a to reich),bauten=listOf(k.bau(1))+betriebe))
        val rezepte=betriebe.zip(listOf(4,5,2,1,1)).associate { (bau,n) -> bau.id to List(n) { bau.typ.rezepte.first() } }
        val plan=KapitelZugplan(emptyMap(),emptyMap(),rezepte,emptyMap(),
            mapOf(LEHM to 3,ZIEGEL to 1,BRETTER to 1,STAMM to 2),emptyList(),null,
            standortkosten=mapOf(1 to Standortkosten(mapOf(NAHRUNG to 1,STAMM to 2))))
        var breite by mutableStateOf(600.dp)
        compose.setContent {
            CZBTheme(darkTheme=true) {
                androidx.compose.material3.Surface(Modifier.width(breite)) {
                    KapitelPlan(stand,stand.spieler.first(),plan,"",{}) {}
                }
            }
        }
        fun spalte(titel: String, seite: String, wert: String): Rect {
            compose.onNodeWithTag("kapitel-zugplan").performScrollToNode(hasTestTag("plan-$titel"))
            val spalte=hasTestTag("plan-$seite") and hasAnyAncestor(hasTestTag("plan-$titel"))
            val feld=compose.onNode(spalte,useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val zahl=compose.onNode(hasText(wert) and hasAnyAncestor(spalte),useUnmergedTree=true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals(feld.right,zahl.right,1f)
            return feld
        }
        for (dp in listOf(580,300)) {
            compose.runOnIdle { breite=(dp+20).dp }
            val soll=spalte("Kooperation","Soll","8")
            val haben=spalte("Kooperation","Haben","4")
            for ((titel,feld) in listOf("Soll" to soll,"Haben" to haben)) {
                val kopf=compose.onNodeWithText(titel,useUnmergedTree=true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertEquals(feld.right,kopf.right,1f)
                assertTrue(kopf.bottom<feld.top)
            }
            assertEquals(soll.width,haben.width,1f)
            assertTrue(soll.right<haben.left)
            assertEquals(soll.right,spalte("Fixkosten","Soll","2").right,1f)
            assertEquals(haben.right,spalte("Erträge","Haben","5").right,1f)
            assertEquals(soll.right,spalte("Verarbeitung","Soll","1").right,1f)
            assertEquals(haben.right,spalte("Saldo","Haben","2").right,1f)
            bild("zugplan-spalten-$dp",ausschnitt="kapitel-zugplan")
        }
    }
}
