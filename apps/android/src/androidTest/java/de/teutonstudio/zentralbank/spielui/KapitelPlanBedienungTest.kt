package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.PhasenRohstoffBestand
import de.teutonstudio.zentralbank.schnittstelle.kategorien.Rohstoffleiste
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class KapitelPlanBedienungTest {
    @get:Rule val compose = createComposeRule()
    private val ich = SpielerId("A")
    private val markt = Bau(1,ich,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0))
    private val k = Kapitelstand(reiche=mapOf(ich to Reich()),bauten=listOf(markt))

    private fun nachPruefung(tag: String) {
        compose.waitUntil(timeoutMillis=5000) {
            compose.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        val taste=compose.onNodeWithTag(tag)
        if (tag=="tausch-unterschreiben") taste.performScrollTo()
        taste.assertIsEnabled().performClick()
        if (tag=="markt-buchen") compose.onNodeWithTag("markt-bestaetigen").performClick()
    }

    @Test fun fiatkarteZeigtReserveUndDieUebrigenVoraussetzungen() {
        compose.setContent {
            CZBTheme { FiatstandardKarte(Fiatausblick(840,160,5,false,true),kompakt=false) }
        }
        compose.onNodeWithTag("fiatstandard-fortschritt",useUnmergedTree=true).assertIsDisplayed()
        compose.onNodeWithTag("fiatstandard-karte").performClick()
        compose.onNodeWithText("Mindestens ein Reich muss alle Gebäude renovieren.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Schließen").performClick()
    }

    @Test fun kapitelwechselZeigenDeckungUndDekretNacheinander() {
        val standard=androidx.compose.runtime.mutableStateOf(Standard.GOLDSTANDARD)
        // Die Baustellen laufen in Schleife. Nur bis zum jeweiligen Dialog fortschalten.
        compose.mainClock.autoAdvance=false
        fun warteAufSzene(tag: String) {
            compose.waitUntil(20_000) {
                compose.mainClock.advanceTimeBy(80)
                compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        compose.setContent {
            CZBTheme {
                Kapitelwechsel(k.copy(standard=standard.value,muenzamt=Muenzamt(listOf(Praegung(0)))),ich) { standard.value=Standard.FIAT }
            }
        }
        warteAufSzene("muenzbaustelle")
        compose.onNodeWithTag("muenzbaustelle").assertIsDisplayed()
        compose.onNodeWithTag("kapitel-weiter").assertIsEnabled()
        compose.onNodeWithText("Erste Prägung · 1 kg Gold je Münze").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("kapitel-weiter").performClick()
        warteAufSzene("zentralbankbaustelle")
        compose.onNodeWithTag("muenzbaustelle").assertDoesNotExist()
        compose.onNodeWithTag("zentralbankbaustelle").assertIsDisplayed()
        compose.onNodeWithText("1 Goldmark → 1 Mark").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Zur Kenntnis nehmen").assertIsDisplayed()
    }

    @Test fun goldkarteStehtUeberDemZugplanUndOeffnetDieGoldentwicklung() {
        val ausblick = Goldausblick(Bruch.von(2,100),5,emptyList(),53,1)
        var geoeffnet = false
        compose.setContent {
            CZBTheme {
                val seiten = rememberSpielseiten(ich)
                androidx.compose.runtime.LaunchedEffect(seiten) { seiten.offen=Zusatzseite.ZUGPLAN }
                BrettMitZugplan(androidx.compose.foundation.layout.PaddingValues(),seiten,
                    plan={ androidx.compose.material3.Text("Vorrat") },
                    ausblick=ausblick,goldOeffnen={ geoeffnet=true }) { }
            }
        }
        val karte = compose.onNodeWithTag("goldstandard-karte")
        val plan = compose.onNodeWithTag("zugplan-karte")
        assertTrue(karte.fetchSemanticsNode().boundsInRoot.bottom <= plan.fetchSemanticsNode().boundsInRoot.top)
        compose.onNodeWithText("Goldstandard in ca. 53 Runden",useUnmergedTree=true).assertIsDisplayed()
        compose.onNodeWithTag("goldstandard-fortschritt",useUnmergedTree=true).assertIsDisplayed()
        karte.performClick()
        compose.runOnIdle { assertTrue(geoeffnet) }
    }

    @Test fun stegBietetTrotzGoldvorratUndKursNurAndereWarenAn() {
        val bestand = mapOf(Rohstoff.BRETTER to 10,Rohstoff.STAMM to 2,Rohstoff.GOLD to 3)
        val steg = markt.copy(typ=BauteilTyp.HAFEN,lager=bestand)
        val buch = Tauschbuch(kurse=listOf(Kurs(Rohstoff.BRETTER,Bruch.von(3),Rohstoff.GOLD,Bruch.von(1)),
            Kurs(Rohstoff.BRETTER,Bruch.von(3),Rohstoff.ZIEGEL,Bruch.von(1))))
        val z = SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=bestand)),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)),
            kapitel=k.copy(bauten=listOf(steg,steg.copy(id=2,ecke=KartenEcke(4,0))),handel=buch),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        var gesendet: Auftrag? = null
        compose.setContent { CZBTheme { KapitelMarkt(z,ich,true,"",{},aussen=true) { gesendet=it } } }
        if (compose.onAllNodesWithText("Auswahl prüfen").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Auswahl prüfen").performClick()
        compose.onNodeWithTag("steg-plaetze").assertTextContains("4 von 4",substring=true)
        compose.onNodeWithText("Gold importieren").assertDoesNotExist()
        compose.onNodeWithText("Gold exportieren").assertDoesNotExist()
        compose.onNodeWithTag("steg-aufschlag").assertTextContains("+1 Bretter",substring=true)
        compose.onNodeWithTag("steg-plus").performScrollTo().performClick()
        compose.onNodeWithTag("tauschverhaeltnis").performScrollTo().assertTextEquals("4 : 1")
        nachPruefung("markt-buchen")
        compose.runOnIdle {
            assertEquals(Auftrag(Vorgang.STEGTAUSCH,1,geben=Rohstoff.BRETTER,nehmen=Rohstoff.ZIEGEL,menge=2),gesendet)
        }
    }

    @Test fun stegZeigtAchtzigEisenGegenFuenfzehnZiegelMitGekuerztemVerhaeltnis() {
        val ecke=requireNotNull(markt.ecke)
        val voll=mapOf(Rohstoff.EISEN to 20)
        val steg=markt.copy(typ=BauteilTyp.HAFEN,lager=voll)
        val speicher=angrenzendeFelder(ecke).take(3).mapIndexed { i,f ->
            Bau(i+2,ich,BauteilTyp.LAGER,feld=f,lager=voll)
        }
        val buch=Tauschbuch(kurse=listOf(Kurs(Rohstoff.EISEN,Bruch.von(15),Rohstoff.ZIEGEL,Bruch.von(3))))
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=mapOf(Rohstoff.EISEN to 80))),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)),
            kapitel=k.copy(bauten=listOf(steg)+speicher,handel=buch,gold=Goldbilanz(entdeckt=true)),
            zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        var gesendet: Auftrag?=null
        compose.setContent { CZBTheme { KapitelMarkt(z,ich,true,"",{},aussen=true) { gesendet=it } } }
        val eisen=Rohstoff.EISEN.titel()
        compose.onNodeWithTag("geben").performScrollTo().performClick()
        compose.onNodeWithTag("waren-liste").performScrollToNode(hasText(eisen))
        compose.onNodeWithText(eisen).performClick()
        if (compose.onAllNodesWithText("Auswahl prüfen").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Auswahl prüfen").performClick()
        repeat(4) { compose.onNodeWithTag("steg-plus").performScrollTo().performClick() }
        compose.onNodeWithTag("steg-abgabe").performScrollTo().assertTextEquals("80")
        compose.onNodeWithTag("steg-erhalt").performScrollTo().assertTextEquals("15")
        compose.onNodeWithText("15 : 3").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("tauschverhaeltnis").performScrollTo().assertTextEquals("16 : 3")
        nachPruefung("markt-buchen")
        compose.runOnIdle {
            assertEquals(Auftrag(Vorgang.STEGTAUSCH,1,geben=Rohstoff.EISEN,nehmen=Rohstoff.ZIEGEL,menge=5),gesendet)
        }
    }

    @Test fun viehhofZeigtFehlendenPlatzUndOeffnetSeinLager() {
        val hex = KartenHexagon(radius=3)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val voll = markt.copy(lager=mapOf(Rohstoff.NAHRUNG to 6,Rohstoff.LEHM to 12,Rohstoff.STAMM to 1))
        val hof = Bau(60,ich,BauteilTyp.VIEHHOF,feld=angrenzendeFelder(requireNotNull(markt.ecke)).first())
        val z = SpielZustand(spieler=listOf(Spieler(ich,"Anna")),karte=welt,alleinspiel=true,
            kapitel=k.copy(bauten=listOf(voll,hof)),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        var geoeffnet: Bau? = null
        compose.setContent {
            CZBTheme { KapitelPlan(z,z.spieler.first(),z.kapitelZugplan(),"",{}) { geoeffnet=it } }
        }
        compose.onNodeWithText("Lagernetz · Marktplatz № 1").assertExists()
        compose.onNodeWithText("Lager öffnen").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(voll,geoeffnet) }
    }

    @Test fun fixkostenZeigenStandortUndBetreuteBetriebeOhneDenPlanZuSchliessen() {
        val hex=KartenHexagon(radius=5)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val e=requireNotNull(markt.ecke)
        val feld=angrenzendeFelder(e).first()
        val hof=Bau(2,ich,BauteilTyp.VIEHHOF,feld=feld)
        val steg=Bau(3,ich,BauteilTyp.HAFEN,ecke=KartenEcke(6,0))
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna")),karte=welt,alleinspiel=true,
            kapitel=k.copy(bauten=listOf(markt,hof,steg)),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        val ziele=mutableListOf<KartenOrt>()
        compose.setContent { CZBTheme { KapitelPlan(z,z.spieler.first(),z.kapitelZugplan(),"",{},{ ziele+=it }) {} } }
        fun tippe(tag: String) {
            compose.onNodeWithTag("kapitel-zugplan").performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performScrollTo().performClick()
        }
        tippe("plan-Fixkosten")
        tippe("standort-1")
        tippe("betreuung-1")
        tippe("betreut-2")
        tippe("standort-3")
        tippe("plan-Erträge")
        tippe("betrieb-2")
        compose.runOnIdle {
            assertEquals(listOf(KartenOrt.Ecke(e),KartenOrt.Feld(feld),KartenOrt.Ecke(requireNotNull(steg.ecke)),
                KartenOrt.Feld(feld)),ziele)
        }
    }

    @Test fun ertraegeUndVerarbeitungKlappenUnabhaengigAuf() {
        val hex = KartenHexagon(radius=3)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val felder = angrenzendeFelder(requireNotNull(markt.ecke))
        val hof = Bau(2,ich,BauteilTyp.VIEHHOF,feld=felder[0],imBau=true)
        val schreinerei = Bau(3,ich,BauteilTyp.SCHREINER,feld=felder[1])
        val z = SpielZustand(spieler=listOf(Spieler(ich,"Anna")),karte=welt,alleinspiel=true,
            kapitel=k.copy(bauten=listOf(markt.copy(lager=mapOf(Rohstoff.NAHRUNG to 1,Rohstoff.STAMM to 2)),
                hof,schreinerei)),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        compose.setContent { CZBTheme { KapitelPlan(z,z.spieler.first(),z.kapitelZugplan(),"",{}) {} } }
        fun klappen(titel: String) {
            compose.onNodeWithTag("kapitel-zugplan").performScrollToNode(hasTestTag("plan-$titel"))
            compose.onNodeWithTag("plan-$titel").performClick()
        }
        klappen("Erträge")
        compose.onNodeWithText(hof.titel(),useUnmergedTree=true).assertExists()
        compose.onNodeWithText(schreinerei.titel(),useUnmergedTree=true).assertDoesNotExist()
        compose.onNodeWithTag("kapitel-zugplan").performScrollToNode(hasTestTag("plan-Verarbeitung"))
        fun menge(bereich: String, spalte: String, wert: String) = compose.onNode(
            hasText(wert) and hasAnyAncestor(hasTestTag("plan-$spalte")) and hasAnyAncestor(hasTestTag(bereich)),
            useUnmergedTree=true).assertExists()
        menge("plan-Verarbeitung","Soll","1")
        menge("plan-Verarbeitung","Haben","2")
        klappen("Verarbeitung")
        klappen("Erträge")
        compose.onNodeWithText(hof.titel(),useUnmergedTree=true).assertDoesNotExist()
        compose.onNodeWithText(schreinerei.titel(),useUnmergedTree=true).assertExists()
        menge("betrieb-3","Soll","1")
        menge("betrieb-3","Haben","2")
    }

    @Test fun ereignisseUndSaldoZeigenNurDieGebuchteReparatur() {
        val felder=angrenzendeFelder(requireNotNull(markt.ecke))
        val bauten=felder.take(2).mapIndexed { i,feld -> Bau(2+i,ich,BauteilTyp.LAGER,feld=feld) }
        val lager=mapOf(Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 2)
        val reich=Reich(vorfaelle=listOf(Vorfall(0,Vorfallart.WALDBRAND,bauten)))
        val start=SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),alleinspiel=true,
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)),
            kapitel=k.copy(nummer=4,reiche=mapOf(ich to reich),
                bauten=listOf(markt.copy(lager=lager))+bauten.map { it.copy(zerstoert=true) }),
            zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        val spiel=androidx.compose.runtime.mutableStateOf(start)
        fun buchen(a: Auftrag) {
            val z=spiel.value
            spiel.value=KapitelRegeln.schritt(z,z.auftrag(a)).zustand
        }
        compose.setContent {
            val z=spiel.value
            CZBTheme { KapitelPlan(z,z.spieler.first(),z.kapitelZugplan(),"",::buchen) {} }
        }
        val plan=compose.onNodeWithTag("kapitel-zugplan")
        fun zeile(titel: String): SemanticsNodeInteraction {
            plan.performScrollToNode(hasTestTag("plan-$titel"))
            return compose.onNodeWithTag("plan-$titel")
        }
        fun spalte(titel: String, seite: String) = compose.onNode(
            hasTestTag("plan-$seite") and hasAnyAncestor(hasTestTag("plan-$titel")),useUnmergedTree=true)
        zeile("Ereignisse").performClick()
        spalte("Ereignisse","Soll").assertDoesNotExist()
        compose.runOnIdle { buchen(Auftrag(Vorgang.REPARIEREN,2)) }
        zeile("Ereignisse").assertTextContains("2").assertTextContains("1")
        compose.onNodeWithTag("ereigniskosten-2",useUnmergedTree=true).assertExists()
        compose.onNodeWithTag("ereigniskosten-3",useUnmergedTree=true).assertDoesNotExist()
        zeile("Saldo").performScrollTo().assertIsDisplayed()
        for (menge in listOf("1","2")) compose.onNode(hasText(menge) and
            hasAnyAncestor(hasTestTag("plan-Soll")) and hasAnyAncestor(hasTestTag("plan-Saldo")),
            useUnmergedTree=true).assertExists()
        zeile("Baupläne").performClick()
        spalte("Baupläne","Soll").assertDoesNotExist()
        compose.onNode(hasText("Pausieren") or hasContentDescription("Pausieren")).performScrollTo().performClick()
        zeile("Ereignisse")
        spalte("Ereignisse","Soll").assertDoesNotExist()
        zeile("Saldo")
        compose.onNode(hasText("–") and hasAnyAncestor(hasTestTag("plan-Saldo")) and
            hasAnyAncestor(hasTestTag("plan-Soll")),useUnmergedTree=true).assertExists()
    }

    @Test fun tauschMitSymbolenUndGetrenntenMengenOhneGeld() {
        val hex=KartenHexagon(radius=3)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val bestand=mapOf(Rohstoff.BRETTER to 4)
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=bestand)),karte=welt,alleinspiel=true,
            kapitel=k.copy(bauten=listOf(markt.copy(lager=bestand))),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        var gesendet: Auftrag? = null
        compose.setContent { CZBTheme { KapitelMarkt(z,ich,true,"",{}) { gesendet=it } } }
        compose.onNodeWithTag("markt-KAUF").assertDoesNotExist()
        compose.onNodeWithTag("markt:gesamtpreis").assertDoesNotExist()
        compose.onNodeWithTag("geben").assertIsDisplayed()
        compose.onNodeWithTag("nehmen").assertIsDisplayed()
        compose.onAllNodesWithText("Auswahl prüfen").fetchSemanticsNodes().takeIf { it.isNotEmpty() }?.let {
            compose.onNodeWithText("Auswahl prüfen").performClick()
        }
        compose.onNodeWithTag("geben-minus").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("geben-plus").performScrollTo().performClick()
        compose.onNodeWithTag("nehmen-plus").performScrollTo().performClick()
        compose.onNodeWithTag("tauschverhaeltnis").performScrollTo().assertTextEquals("1 : 1")
        compose.onNodeWithTag("nehmen-plus").performScrollTo().performClick()
        compose.onNodeWithTag("tauschverhaeltnis").assertTextEquals("2 : 3")
        compose.onNodeWithTag("kurs-sperren").performScrollTo().performClick()
        compose.onNodeWithTag("geben-plus").performScrollTo().performClick()
        compose.onNodeWithTag("geben-menge").assertTextEquals("4")
        compose.onNodeWithTag("nehmen-menge").assertTextEquals("6")
        compose.onNodeWithTag("nehmen-minus").performScrollTo().performClick()
        compose.onNodeWithTag("geben-menge").assertTextEquals("2")
        compose.onNodeWithTag("nehmen-menge").assertTextEquals("3")
        nachPruefung("markt-buchen")
        compose.runOnIdle {
            assertEquals(Auftrag(Vorgang.ANGEBOT,geben=Rohstoff.BRETTER,nehmen=Rohstoff.ZIEGEL,menge=2,gegenmenge=3),gesendet)
        }
    }

    @Test fun geldkapitelZeigenNurDieJeweiligeWaehrungUndWechselnDieKaufseite() {
        val standard=androidx.compose.runtime.mutableStateOf(Standard.GOLDSTANDARD)
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna",geldkonto=Geld.mark(12))),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)),
            marktpreise=mapOf(Rohstoff.BRETTER to Geld.cent(250)),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        compose.setContent {
            CZBTheme { KapitelMarkt(z.copy(kapitel=k.copy(standard=standard.value)),ich,true,"",{}) { fail() } }
        }
        compose.onNodeWithTag("geld-GOLDSTANDARD").assertExists()
        compose.onNodeWithTag("tauschverhaeltnis").assertDoesNotExist()
        compose.onNodeWithTag("markt-plus").performScrollTo().performClick()
        compose.onNodeWithTag("markt:gesamtpreis").assertTextEquals("5,00")
        compose.onNodeWithTag("markt-VERKAUF").performScrollTo().performClick()
        compose.onNodeWithTag("geben").assertExists()
        compose.onNodeWithTag("nehmen").assertDoesNotExist()
        compose.runOnIdle { standard.value=Standard.FIAT }
        compose.onNodeWithTag("geld-FIAT").assertExists()
        compose.onNodeWithTag("geld-GOLDSTANDARD").assertDoesNotExist()
        compose.onNodeWithTag("tauschverhaeltnis").assertDoesNotExist()
        compose.onNodeWithTag("nehmen").assertExists()
        compose.onNodeWithTag("markt:gesamtpreis").assertTextEquals("2,50")
    }

    @Test fun schnelleKlicksVorDemNaechstenFrameBleibenVollstaendig() {
        val voll=mapOf(Rohstoff.BRETTER to 20)
        val speicher=angrenzendeFelder(requireNotNull(markt.ecke)).take(3).mapIndexed { i,f ->
            Bau(i+2,ich,BauteilTyp.LAGER,feld=f,lager=voll)
        }
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=mapOf(Rohstoff.BRETTER to 80))),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)),alleinspiel=true,
            kapitel=k.copy(bauten=listOf(markt.copy(lager=voll))+speicher),zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        var gesendet: Auftrag?=null
        compose.setContent { CZBTheme { KapitelMarkt(z,ich,true,"",{}) { gesendet=it } } }
        if (compose.onAllNodesWithText("Auswahl prüfen").fetchSemanticsNodes().isNotEmpty())
            compose.onNodeWithText("Auswahl prüfen").performClick()
        fun klick(tag: String)=requireNotNull(compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        compose.waitUntil(timeoutMillis=5000) {
            compose.onAllNodes(hasTestTag("markt-buchen") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        val buchen=klick("markt-buchen")
        val geben=klick("geben-plus")
        val nehmen=klick("nehmen-plus")
        compose.runOnIdle {
            repeat(100) { geben() }
            repeat(14) { nehmen() }
            buchen()
            assertNull(gesendet)
        }
        compose.onNodeWithTag("geben-menge").assertTextEquals("101")
        compose.onNodeWithTag("nehmen-menge").assertTextEquals("15")
        compose.waitUntil(timeoutMillis=5000) {
            compose.onAllNodesWithText("80 von 101 verplanbar",substring=true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("markt-buchen").assertIsNotEnabled()
        val minus=klick("geben-minus")
        compose.runOnIdle { repeat(21) { minus() } }
        compose.onNodeWithTag("geben-menge").assertTextEquals("80")
        compose.onNodeWithTag("tauschverhaeltnis").assertTextEquals("16 : 3")
        nachPruefung("markt-buchen")
        compose.runOnIdle {
            assertEquals(Auftrag(Vorgang.ANGEBOT,geben=Rohstoff.BRETTER,nehmen=Rohstoff.ZIEGEL,menge=80,gegenmenge=15),gesendet)
        }
    }

    @Test fun wlanPartnerAntwortetDirektUndDerAnbieterSiehtDasGegenangebot() {
        val b=SpielerId("B")
        val basis=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(b,"Bert")),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=5)),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            kapitel=k.copy(nummer=3,reiche=mapOf(ich to Reich(),b to Reich()),bauten=listOf(
                markt.copy(lager=mapOf(Rohstoff.BRETTER to 4)),
                markt.copy(id=2,besitzer=b,ecke=KartenEcke(4,0),lager=mapOf(Rohstoff.ZIEGEL to 4)))))
        val anfrage=Tauschwahl(Rohstoff.BRETTER,Rohstoff.ZIEGEL).angebot(2,1,b).copy(unterschrift="AA")
        val spiel=androidx.compose.runtime.mutableStateOf(KapitelRegeln.schritt(basis,basis.auftrag(anfrage)).zustand)
        val wer=androidx.compose.runtime.mutableStateOf(b)
        compose.setContent {
            val stand=spiel.value
            val id=wer.value
            CZBTheme { Handelsdialog(stand.kapitelsicht(id),id,listOf(id.wert)) { antwort ->
                spiel.value=KapitelRegeln.schritt(stand,stand.auftrag(antwort).copy(spieler=id)).zustand
            } }
        }
        compose.onNodeWithText("Handelsangebot von Anna").assertIsDisplayed()
        compose.onNodeWithTag("handel-annehmen").assertIsEnabled()
        compose.onNodeWithTag("handel-ablehnen").assertIsEnabled()
        compose.onNodeWithTag("handel-gegenangebot").performClick()
        compose.onNodeWithTag("gegen-geben-plus").performScrollTo().performClick()
        compose.onNodeWithText("Kürzel eingeben").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("BB")
        nachPruefung("tausch-unterschreiben")
        compose.runOnIdle {
            assertEquals(b,spiel.value.kapitel!!.angebote.single().von)
            assertEquals(ich,spiel.value.aktiverSpieler)
            wer.value=ich
        }
        compose.onNodeWithText("Gegenangebot von Bert").assertIsDisplayed()
        compose.onNodeWithTag("handel-ablehnen").performClick()
        compose.onNodeWithText("Handel abgelehnt.").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(spiel.value.kapitel!!.angebote.isEmpty())
            assertEquals(basis.kapitel!!.bauten,spiel.value.kapitel!!.bauten)
        }
    }

    @Test fun amGemeinsamenGeraetErledigtAblehnenDenHandelOhneOffenesAngebot() {
        val b=SpielerId("B")
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(b,"Bert")),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=5)),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            kapitel=k.copy(reiche=mapOf(ich to Reich(),b to Reich()),bauten=listOf(
                markt.copy(lager=mapOf(Rohstoff.BRETTER to 4)),
                markt.copy(id=2,besitzer=b,ecke=KartenEcke(4,0),lager=mapOf(Rohstoff.ZIEGEL to 4)))))
        compose.setContent {
            CZBTheme { KapitelMarkt(z,ich,true,"",{},vorauswahl=b) { fail("Kein Angebot erwartet") } }
        }
        compose.onNodeWithTag("markt-buchen").assertDoesNotExist()
        nachPruefung("markt-direkt")
        compose.onNodeWithText("Kürzel eingeben").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performScrollTo().performTextInput("AA")
        nachPruefung("tausch-unterschreiben")
        compose.onNodeWithTag("vertrag-ablehnen").performScrollTo().performClick()
        compose.onNodeWithText("Handel abgelehnt.").assertExists()
    }

    @Test fun direktesGegenangebotVerwirftDieErsteUnterschrift() {
        val b=SpielerId("B")
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(b,"Bert")),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=5)),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            kapitel=k.copy(reiche=mapOf(ich to Reich(),b to Reich()),bauten=listOf(
                markt.copy(lager=mapOf(Rohstoff.BRETTER to 4)),
                markt.copy(id=2,besitzer=b,ecke=KartenEcke(4,0),lager=mapOf(Rohstoff.ZIEGEL to 4)))))
        val angebot=Tauschwahl(Rohstoff.BRETTER,Rohstoff.ZIEGEL).angebot(2,1,b)
        var gesendet: Auftrag?=null
        compose.setContent {
            CZBTheme { Tauschvertrag(z,ich,Tauschgespraech(angebot,direkt=true),true,{}) { gesendet=it } }
        }
        fun signiere(zeichen: String) {
            compose.onNodeWithText("Kürzel eingeben").performScrollTo().performClick()
            // Nach dem Scrollen kann Compose die Unterschriftszeile neu aufgebaut haben.
            compose.onNode(hasSetTextAction()).performScrollTo()
            compose.onNode(hasSetTextAction()).performTextReplacement(zeichen)
            nachPruefung("tausch-unterschreiben")
        }
        signiere("AA")
        compose.onNodeWithTag("vertrag-gegenangebot").performScrollTo().performClick()
        compose.onNodeWithTag("gegen-geben-plus").performScrollTo().performClick()
        signiere("BB")
        compose.onNodeWithTag("tausch-unterschreiben").assertIsNotEnabled()
        compose.runOnIdle { assertNull(gesendet) }
        signiere("A2")
        compose.runOnIdle {
            assertEquals(angebot.copy(vorgang=Vorgang.DIREKTTAUSCH,gegenmenge=2,unterschrift="A2",gegenzeichnung="BB"),gesendet)
        }
    }

    @Test fun vomEigenenGefechtsberichtZurKarteUndMarschAusZugplanEntfernen() {
        val b=SpielerId("B")
        val start=requireNotNull(markt.ecke)
        val ziel=KartenEcke(2,0)
        val vorrat=mapOf(Rohstoff.NAHRUNG to 5)
        val ritter=(2..4).map { Truppe(it,ich,Fahrzeug.RITTER,start) }
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=vorrat),Spieler(b,"Bert")),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3),
                gelaendefelder=angrenzendeFelder(start).map { GelaendeFeld(it,GelaendeTyp.EBENE) }),
            kapitel=k.copy(nummer=6,reiche=k.reiche+(b to Reich()),kriege=listOf(Krieg(ich,b)),
                bauten=listOf(markt.copy(lager=vorrat)),truppen=ritter+Truppe(5,b,Fahrzeug.RITTER,ziel)))
        val marsch=z.marschauftrag(ritter.first(),KartenOrt.Ecke(ziel))
        val stand=KapitelRegeln.schritt(z,z.auftrag(marsch)).zustand
        val bericht=androidx.compose.runtime.mutableStateOf(true)
        var angezeigt: KartenOrt?=null
        var gesendet: Auftrag?=null
        compose.setContent {
            CZBTheme {
                if (bericht.value) Kriegsbericht(stand,ich,stand.kriegsbericht(ich),
                    { bericht.value=false },{},{ angezeigt=it })
                else Buchungsgruppe(stand,stand.planposten(ich),true,
                    zeigen={ fail("Ein Entfernen darf keinen Kartensprung auslösen.") },senden={ gesendet=it })
            }
        }
        compose.onNodeWithText("Du · Angriff").assertExists()
        compose.onNodeWithText("Bert · Verteidigung").assertExists()
        compose.onNodeWithText("3 übrig").assertExists()
        compose.onNodeWithText("1 verloren").assertExists()
        compose.onNodeWithText("Auf der Karte zeigen").performScrollTo().performClick()
        compose.onNodeWithTag("plan-Konfrontation").performClick()
        compose.onNodeWithTag("marsch-entfernen-0").performClick()
        compose.runOnIdle {
            assertEquals(KartenOrt.Ecke(ziel),angezeigt)
            assertEquals(stand.planvorschau(Vorgang.PLAN_ENTFERNEN,0).befehl,gesendet)
            val neu=KapitelRegeln.schritt(stand,stand.auftrag(requireNotNull(gesendet))).zustand
            assertEquals(z.kapitel!!.truppen,neu.kapitel!!.truppen)
            assertTrue(neu.kriegsbericht(ich).isEmpty())
        }
    }

    @Test fun kooperationZeigtBeideWarenUndDieGesamtmengen() {
        val b=SpielerId("B")
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(b,"Bert")),kapitel=k)
        val a=Tauschwahl(Rohstoff.BRETTER,Rohstoff.ZIEGEL).angebot(4,2,b).copy(vorgang=Vorgang.ANNEHMEN)
        compose.setContent { CZBTheme { Buchungsgruppe(z,listOf(Planposten(a),Planposten(a)),false) } }
        compose.onNodeWithTag("plan-Kooperation").performClick()
        compose.onNodeWithTag("buchung-1").assertDoesNotExist()
        val zeile=hasAnyAncestor(hasTestTag("buchung-0"))
        for (w in listOf(Rohstoff.BRETTER,Rohstoff.ZIEGEL))
            compose.onNode(zeile and hasContentDescription(w.titel()),useUnmergedTree=true).assertIsDisplayed()
        for (n in listOf("8","4","Bert"))
            compose.onNode(zeile and hasText(n),useUnmergedTree=true).assertIsDisplayed()
    }

    @Test fun warnungZeigtDieErsteFehlrundeUndLaesstDenSpielerZurueck() {
        val l = Versorgungsluecke(setOf(1),Rohstoff.NAHRUNG,1,0,2,2)
        val plan = KapitelZugplan(mapOf(1 to true),emptyMap(),emptyMap(),emptyMap(),emptyMap(),listOf(l),null)
        var weiter = false
        var beendet = false
        compose.setContent {
            CZBTheme { FixkostenWarnung(plan,k,4,{ weiter=true },{ beendet=true }) }
        }
        compose.onNodeWithText("Ab Runde 7",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Weiterplanen").performClick()
        compose.runOnIdle { assertTrue(weiter); assertFalse(beendet) }
        compose.onNodeWithText("Trotzdem beenden").performClick()
        compose.runOnIdle { assertTrue(beendet) }
    }

    @Test fun planZeigtStartUndEndeMitGetrenntenKostenzeilen() {
        val anfang = mapOf(Rohstoff.BRETTER to 4)
        val ende = mapOf(Rohstoff.BRETTER to 1)
        val plan = PhasenRohstoffBestand(ich,1L,ZugPhase.Zug,anfang,anfang,ende)
        compose.setContent {
            CZBTheme {
                Column {
                    Rohstoffleiste("Bestand",null,plan,kapitel=k) { 0 }
                    PlanZeile("Fixkosten",Zeichen.Pruefen,markt.fixkosten(),1) { }
                    PlanZeile("Baupläne",Zeichen.Bauen,mapOf(Rohstoff.BRETTER to 3),1) { }
                }
            }
        }
        compose.onNodeWithText("Start").assertIsDisplayed()
        compose.onNodeWithText("Plan").assertIsDisplayed()
        compose.onNodeWithTag("rohstoff-bestand:BRETTER").performScrollTo()
        compose.onNodeWithTag("rohstoff-start:BRETTER",useUnmergedTree=true).assertTextEquals("4")
        compose.onNodeWithTag("rohstoff-plan:BRETTER",useUnmergedTree=true).assertTextEquals("1")
        compose.onNodeWithTag("plan-Fixkosten").assertIsDisplayed()
        compose.onNodeWithTag("plan-Baupläne").assertIsDisplayed()
    }
}
