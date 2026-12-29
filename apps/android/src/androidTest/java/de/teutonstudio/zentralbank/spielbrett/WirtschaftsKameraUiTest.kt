package de.teutonstudio.zentralbank.spielbrett

import android.graphics.Rect
import android.graphics.Color as PixelFarbe
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.MainActivity
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
import de.teutonstudio.zentralbank.fachlogik.beobachtung.*
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.kapitelStart
import de.teutonstudio.zentralbank.fachlogik.kapitel.kapitelsicht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug
import de.teutonstudio.zentralbank.fachlogik.kapitel.Bau
import de.teutonstudio.zentralbank.fachlogik.kapitel.Goldbilanz
import de.teutonstudio.zentralbank.fachlogik.kapitel.KapitelRegeln
import de.teutonstudio.zentralbank.fachlogik.kapitel.Kapitelstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard
import de.teutonstudio.zentralbank.fachlogik.kapitel.Reich
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielui.KapitelSpiel
import de.teutonstudio.zentralbank.schnittstelle.kategorien.Spielmenü
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBOracleRechnerTheme
import de.teutonstudio.zentralbank.spielui.SpielUiZustand
import de.teutonstudio.zentralbank.spielui.WlanPartieHud
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class WirtschaftsKameraUiTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun erweiterterGlobusWechseltInRundeNullDieKameraUndBehaeltDieAuswahl() {
        val karte = KartenRessourcen.vorlage("globus-6-kontinental-erweitert.json").alsSpielkarte()
        pruefeGrosskarte(karte)
    }

    @Test
    fun doppelterGlobusMitVierfacherFlaeche() {
        val vorlage = KartenRessourcen.vorlage("globus-6-kontinental-erweitert.json").alsSpielkarte()
        val r = vorlage.hexagon.radius
        val land = listOf(-r,r).flatMap { dx ->
            vorlage.gelaendefelder.map { it.copy(position=it.position.copy(spalte=it.position.spalte+dx)) }
        }
        val vorkommen = listOf(-r,r).flatMap { dx ->
            vorlage.vorkommen.map { it.copy(position=it.position.copy(spalte=it.position.spalte+dx)) }
        }
        val spezial = listOf(-r,r).flatMap { dx ->
            vorlage.spezialfelder.map { it.copy(mittelpunkt=KartenEcke(it.mittelpunkt.x+2*dx,it.mittelpunkt.y)) }
        }
        pruefeGrosskarte(vorlage.copy(id="gross",name="Doppelter Globus",hexagon=vorlage.hexagon.copy(radius=2*r),
            gelaendefelder=land, vorkommen=vorkommen, spezialfelder=spezial))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun pruefeGrosskarte(karte: Spielkarte) {
        val ich = SpielerId("A")
        var z by mutableStateOf(SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(SpielerId("B"),"Bert")),
            karte=karte).kapitelStart().kapitelsicht(ich))
        val vorher = Spielbrett3DInstrumentierung.anzahlGelaendeAufbauten()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ z=KapitelRegeln.schritt(z,it).zustand },{})
                    }
                }
            } }
            val frist = SystemClock.uptimeMillis() + 45000
            while (Spielbrett3DInstrumentierung.anzahlGelaendeAufbauten()==vorher && SystemClock.uptimeMillis()<frist)
                SystemClock.sleep(100)
            val feld = angrenzendeFelder(karte.hexagon.zentrum).first()
            fun punkt() = requireNotNull(projiziereFeld(scenario,feld))
            fun wechsle(titel: String) {
                val start = punkt()
                tippe(warteAuf(titel,{ it.text?.takeIf { text -> text.toString()==titel } }))
                val ende = SystemClock.uptimeMillis()+5000
                while (start==punkt() && SystemClock.uptimeMillis()<ende) SystemClock.sleep(100)
                assertTrue(start!=punkt())
            }
            warteAuf("Runde 0")
            wechsle("Karte")
            tippe(warteAuf("Vorschlag"))
            warteAuf("bauoption:BAHNHOF",{ it.viewIdResourceName })
            wechsle("Brett")
            tippe(warteAuf("bauoption:BAHNHOF",{ it.viewIdResourceName }))
            tippe(warteAuf("Zurück",{ it.text?.takeIf { text -> text.toString()=="Zurück" } }))
            tippe(warteAuf("Bau zurücknehmen",{ it.text?.takeIf { text -> text.toString()=="Bau zurücknehmen" } }))
            warteAuf("0/7")
            scenario.onActivity {
                assertTrue(z.kapitel!!.bauten.isEmpty())
                assertTrue(z.kapitel!!.reiche.getValue(ich).zugbuch.isEmpty())
            }
            assertEquals(vorher+1,Spielbrett3DInstrumentierung.anzahlGelaendeAufbauten())
            val r = Runtime.getRuntime()
            android.util.Log.i("GlobusStart", "${karte.hexagon.anzahlFelder} Felder, ${karte.gelaendefelder.size} Land, Heap ${(r.totalMemory()-r.freeMemory())/1048576} von ${r.maxMemory()/1048576} MiB")
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun eigeneEckgebaeudeOeffnenDenPassendenRing() {
        val ich = SpielerId("A")
        val hex = KartenHexagon(radius=5)
        val karte = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.NAHRUNG to 6, Rohstoff.BRETTER to 4, Rohstoff.WOLLE to 1)
        val orte = listOf(BauteilTyp.BAHNHOF,BauteilTyp.GROSSBAHNHOF,BauteilTyp.HAFEN).mapIndexed { i,typ ->
            Bau(i+1,ich,typ,ecke=KartenEcke(4*(i-1),0),lager=if(i==0) lager else emptyMap())
        }
        var z by mutableStateOf(SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),karte=karte,alleinspiel=true,
            kapitel=Kapitelstand(reiche=mapOf(ich to Reich()),bauten=orte,nummer=4),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug)))
        fun element(tag: String) = warteAuf(tag,{ it.viewIdResourceName })
        var ursprung = Offset.Zero
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().safeDrawingPadding()
                        .onGloballyPositioned { ursprung=it.positionOnScreen() }
                        .semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ z=KapitelRegeln.schritt(z,it).zustand },{})
                    }
                }
            } }
            warteAuf("Zug beenden")
            fun waehle(b: Bau) {
                automation.waitForIdle(300,3000)
                var mitte: Offset? = null
                val frist = SystemClock.uptimeMillis()+5000
                while (mitte==null && SystemClock.uptimeMillis()<frist) {
                    scenario.onActivity {
                        mitte = Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(KartenOrt.Ecke(b.ecke!!))
                            ?.plus(ursprung)
                    }
                    if (mitte==null) SystemClock.sleep(100)
                }
                val punkt = requireNotNull(mitte) { "Keine Projektion für ${b.name}" }
                tippe(punkt.x,punkt.y)
            }
            for (ort in orte) {
                waehle(ort)
                element("kutschenring")
                element("markt-kutschen")
                element("markt-umzug")
                element("markt-abriss")
                element("markt-details")
                tippe(element("markt-bauen"))
                element("rekrutieren-PYROMANE")
                tippe(warteAuf("Schließen"))
            }
            waehle(orte.first())
            tippe(element("markt-umzug"))
            element("umziehen:-6:0")
            tippe(element("marsch-abbrechen"))
            waehle(orte.first())
            tippe(element("markt-bauen"))
            tippe(element("kutsche-bauen"))
            tippe(element("markt-zurueck"))
            tippe(element("markt-kutschen"))
            element("kutsche:4")
            scenario.onActivity { assertEquals(4,z.kapitel!!.reiche.getValue(ich).frei[Fahrzeug.KUTSCHE]) }
            tippe(warteAuf("Schließen"))
            schalteEbenen("Wirtschaftlich", "Strategisch", "Wirtschaftlich")
            waehle(orte.first())
            tippe(element("markt-kutschen"))
            tippe(element("kutsche:1"))
            waehle(orte.last())
            waehle(orte.last())
            tippe(element("markt-kutschen"))
            element("fahrt:1:kutsche")
            tippe(warteAuf("Schließen"))

            schalteEbenen("Strategisch", "Militärisch", "Strategisch")
            waehle(orte[1])
            element("kutschenring")
            tippe(warteAuf("Schließen"))

            val modern = listOf(BauteilTyp.HAUPTBAHNHOF,BauteilTyp.BAHNHOF,BauteilTyp.GROSSBAHNHOF,
                BauteilTyp.HAFEN,BauteilTyp.GROSSHAFEN).mapIndexed { i,typ ->
                Bau(i+1,ich,typ,ecke=KartenEcke(4*(i-2),0),modern=true)
            }
            scenario.onActivity {
                z = z.copy(kapitel=Kapitelstand(Standard.GOLDSTANDARD,reiche=mapOf(ich to Reich()),bauten=modern,nummer=6))
            }
            for (ort in modern) {
                waehle(ort)
                element("ortsring")
                warteAuf("Schienenpfad bauen")
                if (ort.typ!=BauteilTyp.HAUPTBAHNHOF) warteAuf("Abreißen")
                else assertTrue(suche(automation.rootInActiveWindow,"Abreißen") { it.text }==null)
                tippe(warteAuf("${ort.name} № ${ort.id} schließen",{ it.contentDescription }))
            }

            schalteEbenen("Militärisch", "Wirtschaftlich", "Militärisch")
            val steg = orte.last()
            val ziel = orte.first().copy(typ=BauteilTyp.HAFEN)
            val markt = orte[1].copy(ecke=KartenEcke(0,4))
            val kueste = karte.copy(gelaendefelder=karte.gelaendefelder.filter { it.position.zeile>=0 })
            scenario.onActivity {
                z = z.copy(karte=kueste,kapitel=Kapitelstand(bauten=listOf(ziel,markt,steg),nummer=4,
                    reiche=mapOf(ich to Reich(frei=mapOf(Fahrzeug.KUTSCHE to 2)))))
            }
            waehle(steg)
            tippe(element("markt-bauen"))
            tippe(element("segelboot-bauen"))
            tippe(element("markt-zurueck"))
            tippe(element("markt-segelboote"))
            tippe(element("segelboot:1"))
            waehle(markt)
            warteAuf("Wähle einen anderen eigenen Steg.")
            warteAuf("Segelboot 1")
            tippe(warteAuf("Wechseln"))
            tippe(element("markt-segelboote"))
            tippe(element("segelboot:1"))
            waehle(ziel)
            waehle(steg)
            tippe(element("markt-kutschen"))
            tippe(element("kutsche:2"))
            waehle(ziel)
            waehle(steg)
            tippe(element("markt-segelboote"))
            element("fahrt:1:segelboot")
            tippe(element("markt-zurueck"))
            tippe(element("markt-kutschen"))
            element("fahrt:1:kutsche")
            element("kutsche:1")
            scenario.onActivity { assertEquals(2,z.kapitel!!.fahrten.single { it.mittel==Fahrzeug.KUTSCHE }.fahrzeugNr) }
            tippe(element("markt-zurueck"))
            foto("Fahrzeugring.png")
            tippe(warteAuf("Schließen"))
            tippe(element("kapitel-plan-taste"))
            element("doppelverbindung:1:3")
            warteAuf("Doppelverbindung")
            foto("Doppelverbindung.png")
            tippe(warteAufKarteninhalt("Zugplan schließen"))
            waehle(ziel)
            tippe(element("markt-segelboote"))
            tippe(element("fahrt:3:segelboot"))
            tippe(warteAuf("Fahrt beenden"))
            element("segelboot:1")
            tippe(element("markt-zurueck"))
            tippe(element("markt-kutschen"))
            element("fahrt:3:kutsche")
            scenario.onActivity { assertEquals(Fahrzeug.KUTSCHE,z.kapitel!!.fahrten.single().mittel) }
            tippe(warteAuf("Schließen"))
            val partner = SpielerId("B")
            val fremd = markt.copy(besitzer=partner)
            scenario.onActivity {
                z=z.copy(spieler=z.spieler+Spieler(partner,"Alexander"),alleinspiel=false,
                    kapitel=Kapitelstand(bauten=listOf(ziel,fremd,steg),nummer=4,
                        reiche=mapOf(ich to Reich(),partner to Reich())))
            }
            waehle(fremd)
            warteAuf("Großmarktplatz № 2")
            warteAuf("Alexander")
            warteAuf("Handel anbieten")
            foto("FremdesGebaeude.png")
            tippe(warteAuf("Großmarktplatz № 2"))
        }
    }

    private fun foto(datei: String) {
        if (InstrumentationRegistry.getArguments().getString("fotos")!="1") return
        automation.waitForIdle(400,3000)
        SystemClock.sleep(450)
        val bild = requireNotNull(automation.takeScreenshot())
        InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput(datei,0).use {
            bild.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun truppenAmMarktplatzAufstellenUndAufDemBrettBewegen() {
        val ich = SpielerId("A")
        val hex = KartenHexagon(radius=4)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.NAHRUNG to 8, Rohstoff.WOLLE to 1, Rohstoff.EISEN to 1, Rohstoff.BRETTER to 1)
        val start = KartenEcke(0,0)
        val markt = Bau(1,ich,BauteilTyp.BAHNHOF,ecke=start,lager=lager)
        var z by mutableStateOf(SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),karte=welt,alleinspiel=true,
            kapitel=Kapitelstand(reiche=mapOf(ich to Reich()),bauten=listOf(markt),nummer=2,gold=Goldbilanz(entdeckt=true)),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug)))
        fun element(tag: String) = warteAuf(tag,{ it.viewIdResourceName })
        var ursprung = Offset.Zero
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().safeDrawingPadding()
                        .onGloballyPositioned { ursprung=it.positionOnScreen() }
                        .semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ z=KapitelRegeln.schritt(z,it).zustand },{})
                    }
                }
            } }
            // Der einzelne Markt des Tests hat keine eigene Nahrungsproduktion.
            tippe(warteAuf("Später"))
            warteAuf("Zug beenden")
            automation.waitForIdle(500,5000)
            var ort: Offset? = null
            scenario.onActivity { ort=Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(KartenOrt.Ecke(start))?.plus(ursprung) }
            tippe(ort!!.x,ort!!.y)
            tippe(element("markt-bauen"))
            element("rekrutieren-PYROMANE")
            if (InstrumentationRegistry.getArguments().getString("fotos")=="1") SystemClock.sleep(1800)
            foto("Standort.png")
            tippe(element("rekrutieren-RITTER"))
            val aufgestellt=KartenEcke(2,0)
            val anfang=KartenKante.zwischen(start,aufgestellt)
            val ziel=KartenEcke(6,0)
            val ende=KartenKante.zwischen(KartenEcke(4,0),ziel)
            val platz=element("aufstellen:2:0")
            foto("Platzierung.png")
            tippe(platz)
            automation.waitForIdle(400,3000)
            scenario.onActivity {
                assertEquals(anfang,z.kapitel!!.truppen.single().kante)
                assertEquals(aufgestellt,z.kapitel!!.truppen.single().ecke)
            }
            fun figur(ecke: KartenEcke) {
                automation.waitForIdle(500,5000)
                var mitte: Offset? = null
                scenario.onActivity {
                    mitte=Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(KartenOrt.Ecke(ecke))?.plus(ursprung)
                }
                val punkt=requireNotNull(mitte)
                tippe(punkt.x,punkt.y)
            }
            fun zielkante(kante: KartenKante) {
                val (a,b)=angrenzendeFelder(kante).map { requireNotNull(projiziereFeld(scenario,it)) }
                val mitte=(a+b)/2f+ursprung
                tippe(mitte.x,mitte.y)
            }
            figur(aufgestellt)
            element("truppenring")
            tippe(element("ritter-kutschen"))
            element("kutsche:1")
            tippe(element("kutsche-bauen"))
            element("kutsche:4")
            foto("RitterKutschen.png")
            tippe(warteAuf("Zurück zum Ritter",{ it.contentDescription }))
            tippe(element("truppe-bewegen"))
            element("marschleiste")
            zielkante(ende)
            warteAuf("2 Kanten")
            element("marsch-bestaetigen")
            foto("RitterVorschau.png")
            tippe(element("marsch-abbrechen"))
            automation.waitForIdle(300,3000)
            scenario.onActivity {
                assertEquals(aufgestellt,z.kapitel!!.truppen.single().ecke)
                assertEquals(6,z.spieler.first().rohstoffe[Rohstoff.NAHRUNG])
            }
            figur(aufgestellt)
            tippe(element("truppe-bewegen"))
            zielkante(ende)
            tippe(element("marsch-bestaetigen"))
            automation.waitForIdle(400,3000)
            scenario.onActivity {
                val k=z.kapitel!!
                val t=k.truppen.single()
                assertEquals(ziel,t.ecke)
                assertEquals(ende,t.kante)
                assertEquals(4,z.spieler.first().rohstoffe[Rohstoff.NAHRUNG])
                assertEquals(2,k.reiche.getValue(ich).zugbuch.last().menge)
            }
            if (suche(automation.rootInActiveWindow,"Später") { it.text }!=null) tippe(warteAuf("Später"))
            foto("RitterBrett.png")
            schalteEbenen("Wirtschaftlich", "Militärisch")
            warteAuf("2 Ebenen")
            tippe(warteAuf("Karte",{ it.text?.takeIf { text -> text.toString()=="Karte" } }))
            automation.waitForIdle(500,5000)
            element("militaerkarte")
            foto("RitterKarte.png")
            scenario.onActivity {
                val k=z.kapitel!!
                val t=k.truppen.single()
                z=z.copy(kapitel=k.copy(truppen=listOf(t,t.copy(id=3)),nummer=4))
            }
            figur(ziel)
            tippe(element("truppe-bewegen"))
            element("marschleiste")
            tippe(warteAuf("−"))
            zielkante(KartenKante.zwischen(KartenEcke(-4,0),KartenEcke(-6,0)))
            warteAuf("Es fehlen 2 Nahrung")
            assertFalse(requireNotNull(suche(automation.rootInActiveWindow,"marsch-bestaetigen") {
                it.viewIdResourceName
            }).isEnabled)
            zielkante(anfang)
            warteAuf("3 Kanten")
            tippe(element("marsch-bestaetigen"))
            automation.waitForIdle(400,3000)
            scenario.onActivity {
                assertEquals(mapOf(2 to start,3 to ziel),z.kapitel!!.truppen.associate { it.id to it.ecke })
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun kapitelBauringUndZugplanBleibenGemeinsamBedienbar() {
        val ich = SpielerId("A")
        val hex = KartenHexagon(radius=3)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.NAHRUNG to 6,Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 3)
        val markt = Bau(1,ich,BauteilTyp.BAHNHOF,ecke=KartenEcke(-2,0),lager=lager)
        val z = SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),karte=welt,alleinspiel=true,
            kapitel=Kapitelstand(reiche=mapOf(ich to Reich()),bauten=listOf(markt),nummer=2),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug))
        fun element(tag: String) = warteAuf(tag,{ it.viewIdResourceName })
        fun fehlt(tag: String) = assertTrue(tag,suche(automation.rootInActiveWindow,tag) { it.viewIdResourceName }==null)
        fun foto(name: String) {
            automation.waitForIdle(250,3000)
            if (InstrumentationRegistry.getArguments().getString("fotos")!="1") return
            // Die 3D-Oberfläche lädt noch, wenn die ersten Compose-Elemente schon bedienbar sind.
            if (name=="Zugplan-rechts") SystemClock.sleep(1200)
            val bild = requireNotNull(automation.takeScreenshot())
            InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("$name.png",0).use {
                bild.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
            bild.recycle()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ error("Kein Bau oder Zugabschluss erwartet") },{ error("Partie verlassen") })
                    }
                }
            } }
            tippe(warteAuf("Später")) // Nahrungswarnung des einzelnen Markts
            val taste = element("kapitel-plan-taste")
            fehlt("spiel-bauen")
            fehlt("zugplan-karte")
            warteAuf("Zug beenden")
            automation.waitForIdle(500,5000)
            val feld = requireNotNull(projiziereFeld(scenario,KartenFeld(0,0,DreieckHaelfte.UNTEN)))
            tippe(feld.x,feld.y)
            val gruppe = "bauoption:Landwirtschaft"
            element(gruppe)
            tippe(taste)
            val rechts = element("zugplan-karte")
            val nachLinks = warteAufKarteninhalt("Zugplan linksbündig")
            val nachRechts = warteAufKarteninhalt("Zugplan rechtsbündig")
            val schliessen = warteAufKarteninhalt("Zugplan schließen")
            assertTrue(nachLinks.right <= nachRechts.left && nachRechts.right <= schliessen.left)
            assertTrue(element(gruppe).right <= rechts.left || element(gruppe).top >= rechts.bottom)
            foto("Zugplan-rechts")
            tippe(element(gruppe))
            warteAufKarteninhalt("Zurück zu den Baugruppen")
            tippe(warteAufKarteninhalt("Zugplan linksbündig"))
            val links = warteAuf("zugplan-karte",{ it.viewIdResourceName }) { it.left < rechts.left }
            val hof = element("bauoption:VIEHHOF")
            assertTrue(hof.left >= links.right || hof.top >= links.bottom)
            foto("Zugplan-links")
            tippe(warteAufKarteninhalt("Zurück zu den Baugruppen"))
            element(gruppe)
            tippe(warteAufKarteninhalt("Bauring schließen"))
            automation.waitForIdle(250,3000)
            fehlt("bauring")
            tippe(warteAufKarteninhalt("Zugplan schließen"))
            automation.waitForIdle(250,3000)
            fehlt("zugplan-karte")
            tippe(taste)
            assertEquals(links,element("zugplan-karte"))
            tippe(warteAufKarteninhalt("Zugplan rechtsbündig"))
            warteAuf("zugplan-karte",{ it.viewIdResourceName }) { it == rechts }
            tippe(taste)
            automation.waitForIdle(250,3000)
            fehlt("zugplan-karte")
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun bauZuruecknehmenGibtBaustoffeImLaufendenZugFrei() {
        val ich = SpielerId("A")
        val hex = KartenHexagon(radius=3)
        val feld = KartenFeld(0,0,DreieckHaelfte.UNTEN)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.NAHRUNG to 6,Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 3)
        val markt = Bau(1,ich,BauteilTyp.BAHNHOF,ecke=KartenEcke(-2,0),lager=lager)
        var z by mutableStateOf(SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),karte=welt,alleinspiel=true,
            kapitel=Kapitelstand(reiche=mapOf(ich to Reich()),bauten=listOf(markt),nummer=2),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug)))
        fun element(tag: String) = warteAuf(tag,{ it.viewIdResourceName })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ z=KapitelRegeln.schritt(z,it).zustand },{ error("Partie verlassen") })
                    }
                }
            } }
            warteAuf("Zug beenden")
            automation.waitForIdle(500,5000)
            val pos = requireNotNull(projiziereFeld(scenario,feld))
            tippe(pos.x,pos.y)
            tippe(element("bauoption:Landwirtschaft"))
            tippe(element("bauoption:VIEHHOF"))
            automation.waitForIdle(300,3000)
            scenario.onActivity { assertEquals(2,z.kapitel!!.bauten.size) }
            tippe(pos.x,pos.y)
            tippe(warteAuf("Abreißen"))
            warteAuf("Die dafür eingesetzten Rohstoffe")
            tippe(warteAuf("Bau zurücknehmen",{ it.text?.takeIf { text -> text.toString()=="Bau zurücknehmen" } }))
            automation.waitForIdle(300,3000)
            scenario.onActivity {
                assertEquals(listOf(markt),z.kapitel!!.bauten)
                assertEquals(lager,z.spieler.first().rohstoffe)
                assertTrue(z.kapitel!!.reiche.getValue(ich).zugbuch.isEmpty())
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun abrissImRingErstNachDialogUndErneutBeimFortsetzen() {
        val ich = SpielerId("A")
        val hex = KartenHexagon(radius=3)
        val feld = KartenFeld(0,0,DreieckHaelfte.UNTEN)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.NAHRUNG to 6)
        val markt = Bau(1,ich,BauteilTyp.BAHNHOF,ecke=KartenEcke(-2,0),lager=lager)
        val betrieb = Bau(2,ich,BauteilTyp.SCHREINER,feld=feld)
        var z by mutableStateOf(SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),karte=welt,alleinspiel=true,
            kapitel=Kapitelstand(reiche=mapOf(ich to Reich()),bauten=listOf(markt,betrieb),nummer=3),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug)))
        fun element(tag: String) = warteAuf(tag,{ it.viewIdResourceName })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ z=KapitelRegeln.schritt(z,it).zustand },{ error("Partie verlassen") })
                    }
                }
            } }
            tippe(warteAuf("Später")) // Nahrungswarnung des einzelnen Markts
            warteAuf("Zug beenden")
            automation.waitForIdle(500,5000)
            val pos = requireNotNull(projiziereFeld(scenario,feld))
            tippe(pos.x,pos.y)
            tippe(warteAuf("Abreißen"))
            warteAuf("Schreiner № 2 abreißen?")
            tippe(warteAuf("Abbrechen"))
            scenario.onActivity {
                assertEquals(betrieb,z.kapitel!!.bau(2))
                assertTrue(z.kapitel!!.reiche.getValue(ich).zugbuch.isEmpty())
            }
            tippe(warteAuf("Abreißen"))
            val ok = warteAuf("Abriss bestätigen")
            if (InstrumentationRegistry.getArguments().getString("fotos")=="1") {
                automation.waitForIdle(250,3000)
                val bild = requireNotNull(automation.takeScreenshot())
                InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("Abriss.png",0).use {
                    bild.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                }
                bild.recycle()
            }
            tippe(ok)
            automation.waitForIdle(250,3000)
            scenario.onActivity { assertEquals(listOf(markt),z.kapitel!!.bauten) }
            tippe(element("kapitel-plan-taste"))
            tippe(element("plan-Baupläne"))
            warteAuf("Abriss · Schreiner № 2")
            fun plantaste(titel: String) = warteAuf(titel,{ it.text ?: it.contentDescription })
            tippe(plantaste("Pausieren"))
            tippe(plantaste("Fortsetzen"))
            warteAuf("Abriss bestätigen")
            scenario.onActivity { assertEquals(betrieb,z.kapitel!!.bau(2)) }
            tippe(warteAuf("Abriss bestätigen"))
            plantaste("Pausieren")
            scenario.onActivity { assertEquals(listOf(markt),z.kapitel!!.bauten) }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun stifttasteUndSchienenentwurfMitVerschiebbaremZwischenpunkt() {
        val ich = SpielerId("A")
        val hex = KartenHexagon(radius=5)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.BRETTER to 12,Rohstoff.STAHL to 12,Rohstoff.NAHRUNG to 9,Rohstoff.KOHLE to 6)
        val bahnhof = Bau(1,ich,BauteilTyp.HAUPTBAHNHOF,ecke=KartenEcke(-4,0),modern=true,lager=lager)
        var z by mutableStateOf(SpielZustand(spieler=listOf(Spieler(ich,"Anna",rohstoffe=lager)),karte=welt,alleinspiel=true,
            kapitel=Kapitelstand(standard=de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.GOLDSTANDARD,
                reiche=mapOf(ich to Reich()),bauten=listOf(bahnhof),nummer=2),
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug)))
        fun element(tag: String) = warteAuf(tag,{ it.viewIdResourceName })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId=true }) {
                        KapitelSpiel(z,ich,{ z=KapitelRegeln.schritt(z,it).zustand },{ error("Partie verlassen") })
                    }
                }
            } }
            warteAuf("Zug beenden")
            automation.waitForIdle(500,5000)
            fun ecke(e: KartenEcke) = angrenzendeFelder(e).map { requireNotNull(projiziereFeld(scenario,it)) }
                .reduce(Offset::plus)/6f
            fun stift(pos: Offset,aktion: Int,taste: Boolean=false) {
                val zeit = SystemClock.uptimeMillis()
                val stift = MotionEvent.PointerProperties().apply { id=0; toolType=MotionEvent.TOOL_TYPE_STYLUS }
                val punkt = MotionEvent.PointerCoords().apply { x=pos.x; y=pos.y }
                val event = MotionEvent.obtain(zeit,zeit,aktion,1,arrayOf(stift),arrayOf(punkt),0,
                    if (taste) MotionEvent.BUTTON_STYLUS_PRIMARY else 0,1f,1f,0,0,InputDevice.SOURCE_STYLUS,0)
                try { scenario.onActivity { it.dispatchGenericMotionEvent(event) } }
                finally { event.recycle() }
            }
            val feld = requireNotNull(projiziereFeld(scenario,KartenFeld(0,0,DreieckHaelfte.UNTEN)))
            stift(feld,MotionEvent.ACTION_HOVER_ENTER)
            stift(feld,MotionEvent.ACTION_HOVER_MOVE)
            automation.waitForIdle(150,1500)
            assertTrue(suche(automation.rootInActiveWindow,"bauring") { it.viewIdResourceName }==null)
            stift(feld,MotionEvent.ACTION_BUTTON_PRESS,true)
            element("bauoption:Landwirtschaft")
            stift(feld,MotionEvent.ACTION_BUTTON_RELEASE)
            stift(feld,MotionEvent.ACTION_HOVER_EXIT)
            tippe(warteAufKarteninhalt("Bauring schließen"))
            automation.waitForIdle(250,3000)
            val von = ecke(bahnhof.ecke!!)
            val nach = ecke(KartenEcke(4,0))
            val griff = ecke(KartenEcke(0,0))
            val umweg = ecke(KartenEcke(1,-2))
            stift(von,MotionEvent.ACTION_HOVER_ENTER)
            stift(von+Offset(1f,0f),MotionEvent.ACTION_HOVER_MOVE,true)
            stift(von+Offset(2f,0f),MotionEvent.ACTION_HOVER_MOVE,true)
            stift(von,MotionEvent.ACTION_HOVER_EXIT)
            tippe(warteAuf("Schienenpfad bauen"))
            element("streckenplan")
            tippe(nach.x,nach.y)
            warteAuf("4 neue Abschnitte")
            tippe(element("strecke-abbrechen"))
            scenario.onActivity { assertTrue(z.kapitel!!.reiche.getValue(ich).zugbuch.isEmpty()) }
            tippe(von.x,von.y)
            tippe(warteAuf("Schienenpfad bauen"))
            element("streckenplan")
            tippe(nach.x,nach.y)
            warteAuf("4 neue Abschnitte")
            automation.waitForIdle(250,3000)
            val start = SystemClock.uptimeMillis()
            for (i in 0..6) {
                val punkt = griff + (umweg-griff)*(i/6f)
                val aktion = when(i) { 0 -> MotionEvent.ACTION_DOWN; 6 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
                val event = MotionEvent.obtain(start,SystemClock.uptimeMillis(),aktion,punkt.x,punkt.y,0)
                    .apply { source=InputDevice.SOURCE_TOUCHSCREEN }
                try { assertTrue(automation.injectInputEvent(event,true)) } finally { event.recycle() }
                SystemClock.sleep(24)
            }
            warteAuf("5 neue Abschnitte")
            scenario.onActivity { assertTrue(z.kapitel!!.reiche.getValue(ich).zugbuch.isEmpty()) }
            if (InstrumentationRegistry.getArguments().getString("fotos")=="1") {
                val bild = requireNotNull(automation.takeScreenshot())
                InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("Schienenpfad.png",0).use {
                    bild.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                }
                bild.recycle()
            }
            tippe(element("strecke-bestaetigen"))
            automation.waitForIdle(250,3000)
            scenario.onActivity {
                val k = z.kapitel!!
                assertEquals(5,k.offeneGleise.single().weg.size)
                assertEquals(listOf(KartenEcke(1,-2)),k.reiche.getValue(ich).zugbuch.single().via)
            }
            tippe(element("kapitel-plan-taste"))
            tippe(element("plan-Baupläne"))
            warteAuf("Schienen · Hauptbahnhof")
            tippe(warteAufKarteninhalt("Zugplan schließen"))
            automation.waitForIdle(250,3000)
            val kante = z.kapitel!!.offeneGleise.single().weg[2]
            val mitte = (ecke(kante.anfang)+ecke(kante.ende))/2f
            tippe(mitte.x,mitte.y)
            tippe(warteAuf("Abreißen"))
            warteAuf("Gesamten Schienenpfad abreißen?")
            warteAuf("Entfernte Abschnitte · 5 von 5")
            scenario.onActivity { assertEquals(1,z.kapitel!!.offeneGleise.size) }
            tippe(warteAuf("Abriss bestätigen"))
            automation.waitForIdle(250,3000)
            scenario.onActivity {
                val k = z.kapitel!!
                assertTrue(k.offeneGleise.isEmpty())
                assertEquals(1,k.bauten.size)
                assertEquals(2,k.reiche.getValue(ich).zugbuch.size)
            }
        }
    }

    @Test
    fun zugBeendenZeigtErstNachBestaetigungDasNaechsteReich() {
        val a = SpielerId("A")
        val b = SpielerId("B")
        val hex = KartenHexagon(radius=5)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val lager = mapOf(Rohstoff.NAHRUNG to 6)
        val markt = Bau(1,a,BauteilTyp.BAHNHOF,ecke=KartenEcke(-4,0),lager=lager)
        var z by mutableStateOf(SpielZustand(
            spieler=listOf(Spieler(a,"Anna",rohstoffe=lager),Spieler(b,"Bert",rohstoffe=lager)),karte=welt,
            kapitel=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),nummer=3,
                bauten=listOf(markt,markt.copy(id=2,besitzer=b,ecke=KartenEcke(4,0)))),
            aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug)))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme=false) {
                    KapitelSpiel(z,requireNotNull(z.aktiverSpieler),{ z=KapitelRegeln.schritt(z,it).zustand },
                        { error("Partie verlassen") })
                }
            } }
            val mitte = KartenFeld(0,0,DreieckHaelfte.UNTEN)
            fun feldX() = requireNotNull(projiziereFeld(scenario,mitte)).x
            val ende = warteAuf("Zug beenden")
            automation.waitForIdle(500,5000)
            val vorher = feldX()
            // Ein neuer Plan bei geschlossenem Zugplan darf die Warnung nicht vom Knopf abkoppeln.
            scenario.onActivity {
                val k = z.kapitel!!
                val neu = markt.copy(lager=mapOf(Rohstoff.NAHRUNG to 3))
                z=z.copy(kapitel=k.copy(bauten=listOf(neu,k.bau(2))),
                    spieler=listOf(z.spieler.first().copy(rohstoffe=neu.lager),z.spieler.last()))
            }
            automation.waitForIdle(400,3000)
            tippe(ende)
            warteAuf("Lager nach diesem Zug · 2")
            tippe(warteAuf("Weiterplanen"))
            warteAuf("Zug beenden")
            assertEquals(vorher,feldX(),1f)
            tippe(ende)
            tippe(warteAuf("Trotzdem beenden"))
            warteAuf("Bert")
            val frist = SystemClock.uptimeMillis()+5000
            while (feldX() > vorher-100f) {
                check(SystemClock.uptimeMillis()<frist) { "Die Kamera ist bei Anna geblieben." }
                SystemClock.sleep(50)
            }
            scenario.onActivity { assertEquals(b,z.aktiverSpieler) }
            tippe(warteAuf("Zugplan"))
            tippe(warteAuf("Zug beenden"))
            warteAuf("Lager nach diesem Zug · 5")
            tippe(warteAuf("Trotzdem beenden"))
            warteAuf("Anna")
            scenario.onActivity { assertEquals(a,z.aktiverSpieler) }
        }
    }

    @Test
    fun frachterUndBohrinselUeberDieOrtslisteVerbinden() {
        val stand = Kuestenprobe.mitWasseroel(schiff = false)
        val bau = Bauzustand()
        val uebernommen = mutableListOf<SpielEreignis>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    Spielmenü(stand, "", null, {}, {}, {}, modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        baut = bau.offen, beiBauen = { bau.oeffnen() }) { frei ->
                        KartenSpielBildschirm(stand, {}, {}, {}, kompakteZentrale = true, bau = bau,
                            spielrandFreiraum = frei, beiBauplanAusLager = { uebernommen.addAll(it.flatten()); true })
                    }
                }
            } }
            fun druecke(text: String) {
                tippe(warteAuf(text, { k -> k.text?.takeIf { k.isEnabled && it.toString().startsWith(text) } }))
                automation.waitForIdle(250, 3000)
            }
            druecke("Bauen")
            druecke("Frachter & Öl")
            druecke("Hafen (0, 0)")
            druecke("Frachter bauen")
            warteAuf("Bauplan (1)")
            druecke("Frachter & Öl")
            druecke("Bohrinseln")
            druecke("Wasseröl")
            druecke("Bohrinsel")
            warteAuf("Bauplan (2)")
            druecke("Frachter & Öl")
            druecke("Hafen (0, 0)")
            druecke("Frachter einsetzen")
            druecke("Ziele")
            druecke("Bohrinseln")
            druecke("Bohrinsel · 0 Rohöl")
            druecke("Bauplan (3)")
            druecke("Aus Lager in den Zugplan")
            scenario.onActivity {
                assertEquals(3, uebernommen.size)
                val aktion = (uebernommen.last() as SpielEreignis.OffshoreAusgefuehrt).aktion
                assertEquals(SpielAktion.Offshore.OelauftragSetzen(Kuestenprobe.bruno,
                    Kuestenprobe.wasserOel, Kuestenprobe.ost, "frachter-1"), aktion)
            }
        }
    }

    @Test
    fun hafenZeigtFrachtroutenUndPanzerFaehrtMitDemFrachter() {
        val probe = Kuestenprobe.mitWasseroel()
        val karte = requireNotNull(probe.karte)
        val ost = Kuestenprobe.ost
        val west = Kuestenprobe.west
        val spieler = Kuestenprobe.bruno
        val start = karte.belegung.kanten.first().position
        val ziel = KartenKante.zwischen(west, KartenEcke(-9, -2))
        val wasserweg = requireNotNull(karte.kuerzesterWasserweg(ost, west))
        val haefen = karte.belegung.ecken.map { if (it.position == ost) it.copy(typ = EckGebaeudeTyp.GROSSHAFEN) else it } +
            EckBelegung(west, EckGebaeudeTyp.HAFEN, spieler)
        val oel = Frachter("frachter-2", spieler, ost)
        val spiel = probe.copy(
            karte = karte.copy(belegung = karte.belegung.copy(ecken = haefen,
                seewege = listOf(SeewegBelegung(probe.flotte.single().id, ost, west, spieler, FrachtRichtung.BEIDE)),
                kriegseinheiten = listOf(KriegsEinheitBelegung("p", KriegsEinheitTyp.PANZER, spieler, ort = KartenOrt.Kante(start))))),
            bohrinseln = listOf(Bohrinsel(Kuestenprobe.wasserOel, spieler)),
            flotte = probe.flotte + oel,
            naechsteSeewegNummer = 3,
            oelauftraege = listOf(Oelauftrag(oel.id, spieler, Kuestenprobe.wasserOel, ost, true)),
            spieler = probe.spieler.map { it.copy(rohstoffe = mapOf(Rohstoff.DIESEL to 2, Rohstoff.SCHWEROEL to wasserweg.size)) },
        )
        val empfangen = java.util.concurrent.LinkedBlockingQueue<SpielEreignis>()
        var kamera: BetrachtungsTransformationsStatus? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    Spielmenü(spiel, "", null, {}, {}, {}, modifier = Modifier.fillMaxSize().safeDrawingPadding()) { frei ->
                        kamera = LocalPartieKamera.current
                        KartenSpielBildschirm(spiel, { empfangen.add(it) }, {}, {},
                            kompakteZentrale = true, spielrandFreiraum = frei)
                    }
                }
            } }
            warteAuf("Wirtschaftlich")
            val ursprung = IntArray(2)
            scenario.onActivity {
                it.findViewById<View>(android.R.id.content).getLocationOnScreen(ursprung)
                requireNotNull(kamera).setze(BetrachtungsTransformation(zoom = 1.65f, neigungGrad = 90f, fokusX = -3f))
            }
            fun tippeHafen() {
                automation.waitForIdle(300, 5000)
                var ort = Offset.Zero
                scenario.onActivity {
                    ort = requireNotNull(Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(KartenOrt.Ecke(ost)))
                }
                tippe(ursprung[0] + ort.x, ursprung[1] + ort.y)
            }
            fun tippeKante(kante: KartenKante) {
                val (a, b) = angrenzendeFelder(kante).map { requireNotNull(projiziereFeld(scenario, it)) }
                val mitte = (a + b) / 2f
                tippe(ursprung[0] + mitte.x, ursprung[1] + mitte.y)
            }
            fun pruefeFahrspuren(hafenGewaehlt: Boolean) {
                // Das Pfadmaterial korrigiert die Farben vor der Tonwertkorrektur der 3D-Szene.
                // Nur auf dem Wasser zwischen den projizierten Zielen zählen, fern von Küste und HUD.
                val ende = SystemClock.uptimeMillis() + 15_000
                var gold = 0
                var tuerkis = 0
                do {
                    SystemClock.sleep(300)
                    var links = Offset.Zero
                    var rechts = Offset.Zero
                    var insel = Offset.Zero
                    scenario.onActivity {
                        val hafen = Spielbrett3DInstrumentierung.bauwerkProjektion ?: return@onActivity
                        links = hafen(KartenOrt.Ecke(west)) ?: return@onActivity
                        rechts = hafen(KartenOrt.Ecke(ost)) ?: return@onActivity
                        insel = Spielbrett3DInstrumentierung.feldProjektion?.invoke(Kuestenprobe.wasserOel)
                            ?: return@onActivity
                    }
                    if (insel.y <= rechts.y || links.x >= rechts.x || rechts.x >= insel.x) continue
                    val bild = requireNotNull(automation.takeScreenshot())
                    fun anzahl(von: Offset, bis: Offset, rot: IntRange, gruen: IntRange, blau: IntRange): Int {
                        val wasser = Rect(von.x.toInt(), (rechts.y + (insel.y - rechts.y) * .22f).toInt(),
                            bis.x.toInt(), insel.y.toInt())
                        wasser.offset(ursprung[0], ursprung[1])
                        if (!wasser.intersect(0, 0, bild.width, bild.height)) return 0
                        val pixel = IntArray(wasser.width() * wasser.height())
                        bild.getPixels(pixel, 0, wasser.width(), wasser.left, wasser.top, wasser.width(), wasser.height())
                        return pixel.count {
                            PixelFarbe.red(it) in rot && PixelFarbe.green(it) in gruen && PixelFarbe.blue(it) in blau
                        }
                    }
                    gold = anzahl(rechts, insel, 220..255, 180..220, 70..115)
                    tuerkis = anzahl(links, rechts, 80..160, 200..240, 200..245)
                    bild.recycle()
                    if (gold > 100 && (tuerkis > 100) == hafenGewaehlt) return
                } while (SystemClock.uptimeMillis() < ende)
                error("Fahrspuren am Hafen (gewählt=$hafenGewaehlt): $gold goldene und $tuerkis türkise Pixel.")
            }
            pruefeFahrspuren(hafenGewaehlt = false)
            tippeHafen()
            pruefeFahrspuren(hafenGewaehlt = true)
            tippe(warteAuf("Wirtschaftlich"))
            tippe(warteAuf("Handelsweginfo"))
            warteAuf("Handelsweg wählen")
            tippeHafen()
            warteAuf("2 Frachtrouten am Hafen")
            schalteEbenen("Handelsweginfo", "Militärisch")
            warteAuf("2 Ebenen")
            warteAuf("2 Frachtrouten am Hafen")
            schalteEbenen("2 Ebenen", "Wirtschaftlich")
            warteAuf("Militärisch")
            automation.waitForIdle(300, 5000)
            tippeKante(start)
            tippe(warteAuf("1 Truppe bewegen"))
            warteAuf("Zielkante wählen")
            tippeKante(ziel)
            warteAuf("1 Panzer · ${wasserweg.size + 1} Kanten")
            warteAufKarteninhalt("${wasserweg.size} × Schweröl")
            warteAufKarteninhalt("2 × Diesel")
            tippe(warteAuf("Bestätigen"))
            val zug = empfangen.poll(5, java.util.concurrent.TimeUnit.SECONDS) as SpielEreignis.KriegsEinheitenBewegt
            assertEquals(wasserweg + ziel, zug.weg)
        }
    }

    @Test
    fun militaeransichtZeigtSpielerfarbenAufKarteUndBrett() = pruefeMilitaeransicht(wlan = false)

    @Test
    fun wlanMilitaeransichtZeigtSpielerfarbenAufKarteUndBrett() = pruefeMilitaeransicht(wlan = true)

    @Test
    fun truppeBewegtSichNachEinemTippenAufDasFernziel() {
        val probe = militaerProbe()
        val route = probeBewegung()
        val karte = requireNotNull(probe.karte)
        val belegung = karte.belegung
        val truppe = belegung.kriegseinheiten.single { it.position == route.weg.last() }
        val spiel = probe.copy(
            spieler = probe.spieler.map { it.copy(rohstoffe = mapOf(Rohstoff.DIESEL to 13)) },
            karte = karte.copy(
                gelaendefelder = karte.gelaendefelder.map {
                    if (it.position in angrenzendeFelder(route.start)) GelaendeFeld(it.position, GelaendeTyp.GEBIRGE) else it
                },
                belegung = belegung.copy(
                    kanten = belegung.kanten + KantenBelegung(route.weg[1], erbautVon = truppe.besitzer),
                    kriegseinheiten = belegung.kriegseinheiten + truppe.copy(id = "zweite"),
                ),
            ),
        )
        val empfangen = java.util.concurrent.LinkedBlockingQueue<SpielEreignis>()
        var kamera: BetrachtungsTransformationsStatus? = null
        var ursprung=Offset.Zero
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    Spielmenü(spiel, "", null, {}, {}, {}, modifier = Modifier.fillMaxSize().safeDrawingPadding()) { freiraum ->
                        kamera = LocalPartieKamera.current
                        KartenSpielBildschirm(spiel, { empfangen.add(it) }, {}, {},
                            modifier=Modifier.onGloballyPositioned { ursprung=it.positionOnScreen() },
                            kompakteZentrale = true, spielrandFreiraum = freiraum)
                    }
                }
            } }
            schalteEbenen("Wirtschaftlich", "Militärisch")
            warteAuf("2 Ebenen")
            tippe(warteAuf("Karte", { it.text?.takeIf { text -> text.toString() == "Karte" } }))
            automation.waitForIdle(300, 5000)
            scenario.onActivity {
                requireNotNull(kamera).setze(BetrachtungsTransformation(zoom = 2.13f, neigungGrad = 90f, fokusZ = -2f))
            }
            automation.waitForIdle(500, 5000)
            fun tippeKante(kante: KartenKante) {
                val (a, b) = angrenzendeFelder(kante).map { requireNotNull(projiziereFeld(scenario, it)) }
                val mitte = (a + b) / 2f
                tippe(ursprung.x + mitte.x, ursprung.y + mitte.y)
            }
            tippeKante(route.weg.last())
            foto("Panzerauswahl.png")
            tippe(warteAuf("2 Truppen bewegen"))
            warteAuf("Zielkante wählen")
            tippeKante(route.start)
            warteAuf("2 Panzer · 3 Kanten")
            val schiene = warteAuf("Schiene")
            val gelaende = warteAuf("Gelände")
            val gebirge = warteAuf("Gebirge")
            assertTrue(schiene.top < gelaende.top && gelaende.top < gebirge.top)
            for ((zeile, menge) in listOf(schiene to 1, gelaende to 3, gebirge to 9, warteAuf("Gesamt") to 13)) {
                val verbrauch = warteAufKarteninhalt("$menge × Diesel")
                assertTrue(verbrauch.bottom >= zeile.top && verbrauch.top <= zeile.bottom)
            }
            assertEquals(null, suche(automation.rootInActiveWindow, "Diesel") { it.text })
            if (InstrumentationRegistry.getArguments().getString("fotos") == "1") {
                automation.waitForIdle(300, 5000)
                val bild = requireNotNull(automation.takeScreenshot())
                InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("Kosten.png", 0).use {
                    bild.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                bild.recycle()
            }
            tippe(warteAuf("Bestätigen"))
            val zug = empfangen.poll(5, java.util.concurrent.TimeUnit.SECONDS) as SpielEreignis.KriegsEinheitenBewegt
            assertEquals(route.weg.dropLast(1).reversed() + route.start, zug.weg)
        }
    }

    private fun pruefeMilitaeransicht(wlan: Boolean) {
        val spiel = militaerProbe()
        val bewegungen = listOf(probeBewegung())
        val ui = if (wlan) SpielUiZustand(beobachtung = BeobachtungsAuswertung.fuerSpieler(
            spiel, Kuestenprobe.bruno, mitMilitaer = true), geplanteBewegungen = bewegungen) else null
        val instrumentierung = InstrumentationRegistry.getInstrumentation()
        var kamera: BetrachtungsTransformationsStatus? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    val rahmen = Modifier.fillMaxSize().safeDrawingPadding()
                    if (ui != null) WlanPartieHud(ui, {}, {}, modifier = rahmen)
                    else Spielmenü(spiel, "", null, {}, {}, {}, modifier = rahmen) { freiraum ->
                        kamera = LocalPartieKamera.current
                        KartenSpielBildschirm(spiel, {}, {}, {}, kompakteZentrale = true, spielrandFreiraum = freiraum,
                            geplanteBewegungen = bewegungen)
                    }
                }
            } }
            fun foto(name: String, blick: BetrachtungsTransformation) {
                if (!wlan) scenario.onActivity { requireNotNull(kamera).setze(blick) }
                automation.waitForIdle(300, 5000)
                val ende = SystemClock.uptimeMillis() + 15000
                val ursprung = IntArray(2)
                scenario.onActivity { it.findViewById<View>(android.R.id.content).getLocationOnScreen(ursprung) }
                do {
                    SystemClock.sleep(400)
                    val bild = automation.takeScreenshot() ?: continue
                    val pixel = IntArray(bild.width * bild.height)
                    bild.getPixels(pixel, 0, bild.width, 0, 0, bild.width, bild.height)
                    // Die 3D-Oberfläche und Compose werden getrennt veröffentlicht. Beide
                    // äußeren Landfelder müssen bereits an der aktuellen Kameraposition liegen.
                    val land = listOf(-6, 5).all { spalte ->
                        val ort = projiziereFeld(scenario, KartenFeld(0, spalte, DreieckHaelfte.UNTEN)) ?: return@all false
                        val x = ursprung[0] + ort.x.toInt()
                        val y = ursprung[1] + ort.y.toInt()
                        if (x !in 0 until bild.width || y !in 0 until bild.height) return@all false
                        val farbe = pixel[y * bild.width + x]
                        android.graphics.Color.green(farbe) > android.graphics.Color.blue(farbe)
                    }
                    val sichtbar = land && pixel.count { it == 0xFF3F6FAF.toInt() } > 150 &&
                        pixel.count { it == 0xFFA85D00.toInt() } > 150
                    if (sichtbar && !wlan && InstrumentationRegistry.getArguments().getString("fotos") == "1") {
                        instrumentierung.targetContext.openFileOutput(name, 0).use {
                            bild.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                        }
                    }
                    bild.recycle()
                    if (sichtbar) return
                } while (SystemClock.uptimeMillis() < ende)
                error("Die beiden Spielerfarben und der erwartete Kartenausschnitt sind nicht gemeinsam sichtbar.")
            }
            schalteEbenen("Wirtschaftlich", "Militärisch", "Wirtschaftlich")
            warteAuf("Militärisch")
            foto("Brett.png", BetrachtungsTransformation(zoom = 1.78f, neigungGrad = 48f, azimutGrad = 7f, fokusZ = -2f))
            if (!wlan) {
                pruefePfadfahrt(scenario, requireNotNull(kamera))
                val vorher = requireNotNull(kamera).transformation
                tippe(warteAufKarteninhalt("Brett um 15° nach rechts drehen"))
                warteAuf("22°")
                automation.waitForIdle(250, 5000)
                scenario.onActivity { assertEquals(vorher.copy(azimutGrad = 22f), requireNotNull(kamera).transformation) }
            }
            tippe(warteAuf("Karte", { it.text?.takeIf { text -> text.toString() == "Karte" } }))
            automation.waitForIdle(250, 5000)
            foto("Karte.png", BetrachtungsTransformation(zoom = 2.13f, neigungGrad = 90f, fokusZ = -2f))
            schalteEbenen("Militärisch", "Strategisch", "Wirtschaftlich")
            schalteEbenen("3 Ebenen", "Strategisch", "Militärisch")
            tippe(warteAuf("Wirtschaftlich"))
            tippe(warteAuf("Handelsweginfo"))
            warteAuf("Handelsweg wählen")
            foto("Handelsnetz.png", BetrachtungsTransformation(zoom = 1.8f, neigungGrad = 90f, fokusZ = -2f))
            if (!wlan) {
                tippe(warteAuf("Hafen (-4, 4) → Hafen (-12, 4)"))
                warteAuf("Offen", { it.text?.takeIf { text -> text.toString() == "Offen" } })
                automation.waitForIdle(200, 3000)
                pruefePfadfahrt(scenario, requireNotNull(kamera), mitAuswahl = true)
            }
        }
    }

    /** Während der Bewegung prüfen, ohne wie bei den Standbildern auf ein passendes Bild zu warten. */
    private fun pruefePfadfahrt(
        scenario: ActivityScenario<MainActivity>,
        kamera: BetrachtungsTransformationsStatus,
        mitAuswahl: Boolean = false,
    ) {
        val start = kamera.transformation
        var schritt = 0
        lateinit var brett: View
        val fahrt = object : Runnable {
            override fun run() {
                kamera.setze(start.copy(fokusX = start.fokusX + .65f * sin(++schritt * .13f)))
                brett.postOnAnimation(this)
            }
        }
        scenario.onActivity {
            brett = it.findViewById(android.R.id.content)
            brett.postOnAnimation(fahrt)
        }
        try {
            repeat(6) { index ->
                SystemClock.sleep(60)
                val bild = requireNotNull(automation.takeScreenshot())
                val pixel = IntArray(bild.width * bild.height)
                bild.getPixels(pixel, 0, bild.width, 0, 0, bild.width, bild.height)
                bild.recycle()
                assertTrue("Pfade bei Kamerafahrt in Bild $index ausgeblendet",
                    pixel.count { it == 0xFF3F6FAF.toInt() } > 150 && pixel.count { it == 0xFFA85D00.toInt() } > 150)
                if (mitAuswahl) assertTrue("Ausgewählte Route in Bild $index ausgeblendet",
                    pixel.count { it == 0xFF63DDE1.toInt() } > 80)
            }
        } finally {
            scenario.onActivity {
                brett.removeCallbacks(fahrt)
                kamera.setze(start)
            }
        }
        assertTrue("Kamera hat sich nicht bewegt", schritt > 1)
    }

    @Test
    fun karteWechseltLokalInDieDraufsichtUndZurueck() = pruefeDraufsicht(wlan = false)

    @Test
    fun bauUndAktionsleisteBehaltenZoomUndKartenausschnitt() {
        val spiel = Kuestenprobe.mitWasseroel()
        val bau = Bauzustand()
        var kamera: BetrachtungsTransformationsStatus? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    Spielmenü(spiel, "", null, {}, {}, {}, modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        baut = bau.offen, beiBauen = { if (bau.offen) bau.minimieren() else bau.oeffnen() },
                        beiKategorie = {}) { frei ->
                        kamera = LocalPartieKamera.current
                        KartenSpielBildschirm(spiel, {}, {}, {}, kompakteZentrale = true, bau = bau,
                            spielrandFreiraum = frei)
                    }
                }
            } }
            fun druecke(text: String) = tippe(warteAuf(text, { k -> k.text?.takeIf { it.toString() == text } }))
            druecke("Karte")
            warteAufKarteninhalt("Karte um 15° nach links drehen")
            scenario.onActivity {
                val blick = requireNotNull(kamera)
                blick.zoome(1.7f)
                blick.dreheUmFokus(23f, 0f)
                blick.verschiebeInEbene(.5f, .25f)
            }
            // Zwei projizierte Feldmitten prüfen auch den tatsächlichen Maßstab der 3D-Szene.
            fun punkte(): List<Offset> {
                automation.waitForIdle(300, 5000)
                return listOf(-2, 2).map { zeile ->
                    requireNotNull(projiziereFeld(scenario, KartenFeld(zeile, 1 - zeile / 2, DreieckHaelfte.UNTEN)))
                }
            }
            val vorher = punkte()
            fun pruefe(schritt: String) {
                val jetzt = punkte()
                for (i in vorher.indices) assertTrue("$schritt verschiebt Feld $i von ${vorher[i]} nach ${jetzt[i]}",
                    (jetzt[i] - vorher[i]).getDistance() < 1f)
            }
            druecke("Aktionen")
            warteAuf("Verarbeitung")
            pruefe("Aktionen öffnen")
            druecke("Aktionen")
            pruefe("Aktionen schließen")
            druecke("Bauen")
            warteAuf("Bauplan (0)")
            pruefe("Bauen öffnen")
            tippe(warteAufKarteninhalt("Baumodus minimieren"))
            pruefe("Bauen minimieren")
        }
    }

    @Test
    fun karteWechseltImWlanInDieDraufsichtUndZurueck() = pruefeDraufsicht(wlan = true)

    private fun pruefeDraufsicht(wlan: Boolean) {
        val spiel = Kuestenprobe.start()
        val ui = SpielUiZustand(beobachtung = BeobachtungsAuswertung.fuerSpieler(spiel, Kuestenprobe.bruno))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    val rahmen = Modifier.fillMaxSize().safeDrawingPadding()
                    if (wlan) WlanPartieHud(ui, {}, {}, modifier = rahmen) else {
                        Spielmenü(spiel, "", null, {}, {}, {}, modifier = rahmen) { freiraum ->
                            KartenSpielBildschirm(spiel, {}, {}, {}, kompakteZentrale = true, spielrandFreiraum = freiraum)
                        }
                    }
                }
            } }
            fun taste(text: String) = warteAuf(text, { knoten -> knoten.text?.takeIf { it.toString() == text } })
            // Gleich weit rechts von der Mittelachse, aber in unterschiedlichen Zeilen.
            fun feld(zeile: Int) = requireNotNull(projiziereFeld(scenario,
                KartenFeld(zeile, 1 - zeile / 2, DreieckHaelfte.UNTEN)))
            val brett = taste("Brett")
            val karte = taste("Karte")
            assertTrue(brett.right <= karte.left && karte.right <= taste("Handel").left)
            fun pruefeLeiste(ziel: String) {
                val aktionen = taste("Aktionen")
                val ansicht = taste("Wirtschaftlich")
                val links = warteAufKarteninhalt("$ziel um 15° nach links drehen")
                val rechts = warteAufKarteninhalt("$ziel um 15° nach rechts drehen")
                assertTrue(aktionen.right <= ansicht.left && ansicht.right <= links.left && links.right <= rechts.left)
                for (taste in listOf(ansicht, links, rechts)) {
                    assertTrue("$ziel liegt außerhalb der unteren Leiste", aktionen.centerY() in taste.top..taste.bottom)
                }
            }
            val szene = Rect()
            scenario.onActivity { it.findViewById<View>(android.R.id.content).getGlobalVisibleRect(szene) }
            tippe(brett)
            pruefeLeiste("Brett")
            val ansichtsTaste = taste("Wirtschaftlich")
            tippe(ansichtsTaste)
            val strategisch = taste("Strategisch")
            val militaerisch = taste("Militärisch")
            assertTrue(strategisch.right <= militaerisch.left)
            assertTrue(strategisch.centerY() in militaerisch.top..militaerisch.bottom)
            assertTrue(strategisch.bottom <= ansichtsTaste.top)
            // Ein Klick außerhalb schließt nur die zweite Leiste und wechselt nicht die Kamera.
            tippe(karte)
            pruefeLeiste("Brett")
            tippe(ansichtsTaste)
            taste("Strategisch")
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            pruefeLeiste("Brett")
            tippe(ansichtsTaste)
            tippe(taste("Strategisch"))
            tippe(taste("Militärisch"))
            if (!wlan) foto("Kartenebenen.png")
            tippe(warteAufKarteninhalt("Kartenebenen schließen"))
            taste("Aktionen")
            val neueTaste = taste("3 Ebenen")
            assertEquals(ansichtsTaste.centerY(), neueTaste.centerY())
            schalteEbenen("3 Ebenen", "Wirtschaftlich", "Strategisch", "Militärisch")
            schalteEbenen("Grundkarte", "Wirtschaftlich")
            pruefeLeiste("Brett")
            automation.waitForIdle(150, 5000)
            val vorher = feld(-2)
            assertTrue(abs(vorher.x - feld(2).x) > 1f)
            tippe(warteAufKarteninhalt("Brett um 15° nach links drehen"))
            taste("345°")
            automation.waitForIdle(250, 5000)
            val gedreht = feld(-2)
            assertTrue((gedreht - vorher).getDistance() > 1f)
            tippe(karte)
            pruefeLeiste("Karte")
            taste("0°")
            automation.waitForIdle(150, 5000)
            val oben = feld(-2)
            val unten = feld(2)
            assertEquals(oben.x, unten.x, .5f)
            assertTrue(oben.y < unten.y)
            if (wlan) {
                tippe(taste("Handel"))
                warteAuf("Handelsgüter")
                tippe(taste("Schließen"))
                automation.waitForIdle(150, 5000)
                assertTrue((feld(-2) - oben).getDistance() < 1f)
            }
            pinchMitDrift(szene, auseinanderziehen = true)
            automation.waitForIdle(150, 5000)
            assertEquals(feld(-2).x, feld(2).x, .5f)
            assertTrue(feld(2).y - feld(-2).y > unten.y - oben.y)
            fun pruefeWinkel(erwartet: Float) {
                val ende = SystemClock.uptimeMillis() + 3000
                var grad: Float
                do {
                    SystemClock.sleep(40)
                    val achse = feld(2) - feld(-2)
                    grad = Math.toDegrees(atan2(-achse.x, achse.y).toDouble()).toFloat()
                } while (abs(grad - erwartet) > .2f && SystemClock.uptimeMillis() < ende)
                assertEquals(erwartet, grad, .2f)
            }
            val links = warteAufKarteninhalt("Karte um 15° nach links drehen")
            val rechts = warteAufKarteninhalt("Karte um 15° nach rechts drehen")
            tippe(links)
            pruefeWinkel(-15f)
            repeat(2) { tippe(rechts) }
            pruefeWinkel(15f)
            val anfang = feld(-2)
            zieheMitMaus(szene, 120f, -60f)
            automation.waitForIdle(150, 5000)
            val verschiebung = feld(-2) - anfang
            assertEquals(120f, verschiebung.x, 2f)
            assertEquals(-60f, verschiebung.y, 2f)
            zweiFinger(szene, drehung = 21f) { pruefeWinkel(36f) }
            pruefeWinkel(30f)
            val karteNachGeste = listOf(feld(-2), feld(2))
            tippe(brett)
            taste("345°")
            automation.waitForIdle(250, 5000)
            assertTrue((feld(-2) - gedreht).getDistance() > 1f)
            tippe(warteAufKarteninhalt("Brett um 15° nach rechts drehen"))
            taste("0°")
            automation.waitForIdle(250, 5000)
            assertTrue((feld(-2) - vorher).getDistance() > 1f)
            tippe(karte)
            pruefeWinkel(30f)
            assertTrue((feld(-2) - karteNachGeste[0]).getDistance() < 1f)
            assertTrue((feld(2) - karteNachGeste[1]).getDistance() < 1f)
        }
    }

    @Test
    fun bauplanungMitRingUndDirekterSchienenfolge() {
        val probe = Kuestenprobe.start(stahl = 10)
        val karte = requireNotNull(probe.karte)
        val feld = KartenFeld(-2, 0, DreieckHaelfte.UNTEN)
        val zustand = probe.copy(
            spieler = probe.spieler.map { it.copy(rohstoffe = Rohstoff.entries.associateWith { art -> art.ordinal + 10 }) },
            karte = karte.copy(vorkommen = listOf(
                RohstoffVorkommen(KartenFeld(-3, 4, DreieckHaelfte.UNTEN), VorkommensArt.EISENERZ),
                RohstoffVorkommen(KartenFeld(-2, 4, DreieckHaelfte.UNTEN), VorkommensArt.LEHM),
            ), gelaendefelder = karte.gelaendefelder.map {
                val x = it.position.zeile + it.position.spalte * 2
                when {
                    it.position == feld -> it
                    x < -3 -> it.copy(gelaende = GelaendeTyp.WALD)
                    x >= 5 || it.position.zeile <= -5 -> it.copy(gelaende = GelaendeTyp.GEBIRGE)
                    else -> it
                }
            }),
        )
        val bau = Bauzustand()
        var ursprung = Offset.Zero
        val uebernommen = AtomicInteger()
        var kamera: BetrachtungsTransformationsStatus? = null
        fun foto(name: String) {
            if (InstrumentationRegistry.getArguments().getString("fotos") != "1") return
            automation.waitForIdle(400, 4000)
            var bild = requireNotNull(automation.takeScreenshot())
            if (name == "Wirtschaft" || name == "Strategisch") {
                // Die Leiste kann schon reagieren, bevor Filament nach dem Kamerawechsel
                // das Meer und die Küste der Testkarte vollständig gezeichnet hat.
                val frist = SystemClock.uptimeMillis() + 10_000
                while (true) {
                    var wasser = 0
                    var land = 0
                    for (y in bild.height / 4 until bild.height * 3 / 4 step 8) {
                        for (x in 0 until bild.width step 8) {
                            val pixel = bild.getPixel(x, y)
                            val blau = android.graphics.Color.blue(pixel)
                            val gruen = android.graphics.Color.green(pixel)
                            if (blau - gruen > 25) wasser++
                            if (gruen - blau > 30) land++
                        }
                    }
                    // Beim Zielzoom belegt die Insel den größten Teil der Bildmitte.
                    // Zuvor liegt noch ein herausgezoomtes Bild im Surface-Puffer.
                    val proben = (bild.width / 8) * (bild.height / 16)
                    if (wasser > proben / 20 && land > proben / 4) break
                    bild.recycle()
                    check(SystemClock.uptimeMillis() < frist) { "Gelände oder Wasser fehlt in $name" }
                    SystemClock.sleep(150)
                    bild = requireNotNull(automation.takeScreenshot())
                }
            }
            InstrumentationRegistry.getInstrumentation().targetContext.openFileOutput("$name.png", 0).use {
                bild.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            bild.recycle()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = false) {
                    Spielmenü(zustand, "", null, {}, {}, {}, modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        baut = bau.offen, beiBauen = { if (bau.offen) bau.minimieren() else bau.oeffnen() }) { frei ->
                        kamera = LocalPartieKamera.current
                        KartenSpielBildschirm(zustand, {}, {}, {}, kompakteZentrale = true, bau = bau,
                            modifier = Modifier.onGloballyPositioned { ursprung = it.positionOnScreen() },
                            spielrandFreiraum = frei, beiBauplanAusLager = { uebernommen.addAndGet(it.flatten().size); true },
                            beiKartenWerkzeugAusgewaehlt = { _, _ -> error("Einzelentwurf geöffnet") })
                    }
                }
            } }
            fun taste(text: String) = warteAuf(text, { k -> k.text?.takeIf { it.toString() == text } })
            fun zentrieren(neigung: Float) {
                val vorher = requireNotNull(projiziereFeld(scenario, feld))
                scenario.onActivity {
                    requireNotNull(kamera).setze(BetrachtungsTransformation(
                        zoom = if (neigung == 90f) 2.45f else 2.8f, neigungGrad = neigung, fokusZ = -3f))
                }
                // Filament veröffentlicht die neue Projektion erst im nächsten gerenderten Frame.
                val frist = SystemClock.uptimeMillis() + 10_000
                while ((requireNotNull(projiziereFeld(scenario, feld)) - vorher).getDistance() < 5f) {
                    check(SystemClock.uptimeMillis() < frist) { "Die Kamera hat sich nicht bewegt" }
                    SystemClock.sleep(50)
                }
                automation.waitForIdle(400, 5000)
            }
            fun waehle(p: Offset) = tippe(ursprung.x + p.x, ursprung.y + p.y)
            fun kante(a: KartenEcke, b: KartenEcke) {
                val (p, q) = angrenzendeFelder(KartenKante.zwischen(a, b)).map {
                    requireNotNull(projiziereFeld(scenario, it))
                }
                val punkt = (p + q) / 2f
                waehle(punkt)
                automation.waitForIdle(400, 5000)
                scenario.onActivity {
                    if (!bau.strecke) assertEquals("Ziel bei $punkt", KartenOrt.Kante(KartenKante.zwischen(a, b)), bau.ort)
                }
            }
            tippe(taste("Bauen"))
            warteAuf("Feld, Kante oder Ecke antippen")
            zentrieren(48f)
            waehle(requireNotNull(projiziereFeld(scenario, feld)))
            warteAuf("Bauwerk auswählen")
            foto("Ringmenue")
            tippe(warteAufKarteninhalt("Geschäftsbank"))
            warteAuf("Bauplan (1)")
            scenario.onActivity { assertEquals(SpielKartenWerkzeug.GESCHAEFTSBANK, bau.auftraege.single().werkzeug) }
            tippe(warteAufKarteninhalt("Rückgängig"))
            warteAuf("Feld, Kante oder Ecke antippen")
            waehle(requireNotNull(projiziereFeld(scenario, feld)))
            tippe(warteAufKarteninhalt("Landwirtschaft"))
            foto("Landwirtschaft")
            tippe(warteAufKarteninhalt("Viehhof"))
            assertEquals(0, uebernommen.get())
            warteAuf("Bauplan (1)")
            tippe(warteAufKarteninhalt("Baumodus minimieren"))
            tippe(taste("Karte"))
            tippe(taste("Bauen"))
            warteAuf("Bauplan (1)")
            zentrieren(90f)
            foto("Wirtschaft")
            kante(KartenEcke(0, 0), KartenEcke(-2, 0))
            warteAuf("Anschlusskante antippen")
            foto("Kuestenkante")
            scenario.onActivity { assertFalse(bau.auftraege.last().bruecke) }
            assertEquals(null, suche(automation.rootInActiveWindow, "Vormerken") { it.text })
            tippe(warteAufKarteninhalt("Rückgängig"))
            warteAuf("Feld, Kante oder Ecke antippen")
            kante(KartenEcke(0, 0), KartenEcke(-1, -2))
            warteAuf("Anschlusskante antippen")
            automation.waitForIdle(400, 5000)
            foto("Schienen")
            kante(KartenEcke(-1, -2), KartenEcke(-3, -2))
            tippe(taste("Bauplan (2)"))
            warteAuf("2. Strecke · 2 Schienen")
            warteAuf("(0, 0) – (-3, -2)")
            warteAuf("Baukosten · 2 × Bretter, 2 × Stahl")
            foto("Strecke")
            tippe(taste("Kanten anzeigen"))
            warteAuf("Kante (-3, -2) – (-1, -2)")
            tippe(warteAufKarteninhalt("Vorhaben 2 entfernen"))
            warteAuf("Bauplan · 1 Vorhaben")
            scenario.onActivity { assertEquals(SpielKartenWerkzeug.VIEHHOF, bau.auftraege.single().werkzeug) }
            tippe(taste("Zur Karte"))
            warteAuf("Feld, Kante oder Ecke antippen")
            kante(KartenEcke(0, 0), KartenEcke(-1, -2))
            tippe(taste("Strecke beenden"))
            kante(KartenEcke(-1, -2), KartenEcke(-3, -2))
            tippe(taste("Bauplan (3)"))
            tippe(warteAufKarteninhalt("Vorhaben 2 entfernen"))
            warteAuf("Ein späteres Vorhaben benötigt diesen Schritt")
            scenario.onActivity { assertEquals(3, bau.auftraege.size) }
            tippe(taste("Zur Karte"))
            tippe(warteAufKarteninhalt("Rückgängig"))
            warteAuf("Bauplan (2)")
            warteAuf("Feld, Kante oder Ecke antippen")
            tippe(taste("Bauplan (2)"))
            warteAuf("Aus Lager in den Zugplan")
            foto("Bauplan")
            assertEquals(0, uebernommen.get())
            tippe(taste("Aus Lager in den Zugplan"))
            automation.waitForIdle(400, 5000)
            assertEquals(2, uebernommen.get())
            scenario.onActivity { assertTrue(bau.auftraege.isEmpty() && !bau.offen) }
            schalteEbenen("Wirtschaftlich", "Strategisch", "Wirtschaftlich")
            warteAuf("Strategisch")
            foto("Strategisch")
        }
    }

    @Test
    fun festeRichtungenUndBeidePoleSindAmBrettSichtbar() {
        val hexagon = KartenHexagon(radius = 3)
        val pol = KartenFeld(0, 0, DreieckHaelfte.UNTEN)
        val ausrichtung = androidx.compose.runtime.mutableStateOf(KartenAusrichtung())
        val kamera = BetrachtungsTransformationsStatus()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = true) {
                    Spielbrett3D(Spielbrett3DModell(hexagon, himmelsausrichtung = ausrichtung.value),
                        Modifier.fillMaxSize(), betrachtungsStatus = kamera, spielDarstellung = true)
                }
            } }
            warteAuf("N", { it.text?.takeIf { text -> text.toString() == "N" } })
            scenario.onActivity { ausrichtung.value = KartenAusrichtung(KartenHimmelsmodus.NORDPOL, pol) }
            val nord = warteAuf("Nordpol")
            scenario.onActivity {
                kamera.setze(kamera.transformation.copy(azimutGrad = 100f))
            }
            warteAuf("Nordpol", { it.text }) { it != nord }
            scenario.onActivity { ausrichtung.value = KartenAusrichtung(KartenHimmelsmodus.SUEDPOL, pol) }
            warteAuf("Südpol")
        }
    }

    @Test
    fun startbauErscheintBeimTippenUndVerschwindetBeimZweitenTippen() {
        val hexagon = KartenHexagon(radius = 3)
        val spieler = SpielerId("Anna")
        val bank = BauteilTyp.GESCHAEFTSBANK
        val stand = SpielZustand(
            spieler = listOf(Spieler(spieler, "Anna")),
            karte = Spielkarte(id = "startbau-ui", name = "Startbau", hexagon = hexagon,
                gelaendefelder = hexagon.felder().map { GelaendeFeld(it, GelaendeTyp.EBENE) }),
            spielabschnitt = Spielabschnitt.RUNDE_NULL,
            rundeNullRestbestand = mapOf(spieler to mapOf(bank to 1)),
        )
        val bestaetigt = AtomicInteger()
        val feld = KartenFeld(0, -1, DreieckHaelfte.UNTEN)
        val gelaendeVorher = Spielbrett3DInstrumentierung.anzahlGelaendeAufbauten()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = true) {
                    KartenSpielBildschirm(stand, {}, {}, {}, kompakteZentrale = true,
                        beiBauplanAusLager = { bestaetigt.addAndGet(it.size); true })
                }
            } }
            warteAuf("0 platziert · 1 offen")
            val frist = SystemClock.uptimeMillis() + 10_000
            while (Spielbrett3DInstrumentierung.anzahlGelaendeAufbauten() <= gelaendeVorher && SystemClock.uptimeMillis() < frist) {
                SystemClock.sleep(50)
            }
            val spielfeld = IntArray(2)
            scenario.onActivity { it.findViewById<View>(android.R.id.content).getLocationOnScreen(spielfeld) }
            val ziel = requireNotNull(projiziereFeld(scenario, feld))
            fun tippeFeld() = tippe(spielfeld[0] + ziel.x, spielfeld[1] + ziel.y)
            tippeFeld()
            warteAuf("1 platziert · 0 offen")
            assertEquals(0, bestaetigt.get())
            tippeFeld()
            warteAuf("0 platziert · 1 offen")
            tippeFeld()
            warteAuf("1 platziert · 0 offen")
            tippe(warteAuf("Aufstellung bestätigen"))
            warteAuf("0 platziert · 1 offen")
            assertEquals(1, bestaetigt.get())
        }
    }

    @Test
    fun banktafelOeffnetFilialdetailsMitAnschlussUndAnleihen() = pruefeBankdetails(false)

    @Test
    fun wlanBanktafelOeffnetFilialdetailsMitAnschlussUndAnleihen() = pruefeBankdetails(true)

    private fun pruefeBankdetails(wlan: Boolean) {
        val hexagon = KartenHexagon(radius = 3)
        val feld = KartenFeld(0, 0, DreieckHaelfte.UNTEN)
        val anna = SpielerId("anna")
        val anleihe = Anleihe(AnleiheId("anleihe-7"), anna, Geld.mark(100), 500, 8, emissionsRunde = 1)
        val stand = SpielZustand(spieler = listOf(Spieler(anna, "Anna"), Spieler(SpielerId("bert"), "Bert")),
            bankUndOffshoreRegelnAktiv = true, rundenzähler = 4,
            anleihen = mapOf(anleihe.id to anleihe), bankAnleihen = listOf(anleihe.id),
            anleiheBankstandorte = mapOf(anleihe.id to feld),
            karte = Spielkarte(id = "bank", name = "Bank", hexagon = hexagon, gitterringe = true,
                gelaendefelder = hexagon.felder().map { GelaendeFeld(it, GelaendeTyp.EBENE) },
                belegung = KartenBelegung(
                    ecken = listOf(EckBelegung(KartenEcke(0, 0), EckGebaeudeTyp.HAUPTBAHNHOF, anna)),
                    felder = listOf(FeldBelegung(feld, FeldAnlage.Geschaeftsbank)))))
        val ui = SpielUiZustand(beobachtung = BeobachtungsAuswertung.fuerSpieler(stand, anna, mitBankdetails = true))
        val register = AtomicInteger()
        val draufsicht = BetrachtungsTransformationsStatus(BetrachtungsTransformation(
            neigungGrad = BetrachtungsTransformation.DRAUFSICHT_GRAD, azimutGrad = 60f,
        ))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = true) {
                    if (wlan) {
                        CompositionLocalProvider(LocalPartieKamera provides draufsicht) {
                            de.teutonstudio.zentralbank.spielui.SpielUiBildschirm(ui, {}, Modifier.fillMaxSize(),
                                beiAnleihenregisterOeffnen = { register.incrementAndGet() })
                        }
                    } else {
                        KartenSpielBildschirm(stand, {}, {}, {}, kompakteZentrale = true,
                            beiAnleihenregisterOeffnen = { register.incrementAndGet() })
                    }
                }
            } }
            requireNotNull(projiziereFeld(scenario, feld))
            val ort = KartenOrt.Feld(feld)
            val spielfeld = IntArray(2)
            val ansicht = Rect()
            var bankPixel: Offset? = null
            scenario.onActivity {
                val inhalt = it.findViewById<View>(android.R.id.content)
                inhalt.getLocationOnScreen(spielfeld)
                ansicht.set(spielfeld[0], spielfeld[1], spielfeld[0] + inhalt.width, spielfeld[1] + inhalt.height)
                bankPixel = Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(ort)
            }
            val mitte = requireNotNull(bankPixel)
            fun tippeBank() = tippe(spielfeld[0] + mitte.x, spielfeld[1] + mitte.y)
            assertTrue(suche(automation.rootInActiveWindow, "1 Anleihe") { it.contentDescription } == null)
            tippeBank()
            warteAufKarteninhalt("1 Anleihe")
            de.teutonstudio.zentralbank.bankTestbild(if (wlan) "bank-draufsicht" else "bank-mit-tafel")
            tippeBank()
            warteBisKarteAusAnsicht(scenario, ort, ansicht, spielfeld)
            if (!wlan) de.teutonstudio.zentralbank.bankTestbild("bank-ohne-tafel")
            tippeBank()
            tippe(warteAufKarteninhalt("1 Anleihe"))
            warteAuf("Hauptbahnhof (0, 0) · Anna")
            warteAuf("Halteslots · 1 belegt · 2 frei")
            warteAuf("Maximale Laufzeit · 15 Runden")
            warteAuf("Anna · anleihe-7")
            warteAuf("100,00 ℳ · 5,00 % Zins · fällig in Runde 10")
            de.teutonstudio.zentralbank.bankTestbild(if (wlan) "bankdetails-wlan" else "bankdetails")
            tippe(warteAuf("Anleihenregister"))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertEquals(1, register.get())
            if (!wlan) {
                tippe(warteAufKarteninhalt("Katalog: Geschäftsbank"))
                warteAuf("Regelbuch")
                warteAuf("Sondervermögen in Mark")
                warteAuf("Unvermögen")
                warteAuf("Tilgung")
                if (suche(automation.rootInActiveWindow, "Neuverschuldung") { it.text } == null) {
                    var bereich = suche(automation.rootInActiveWindow, "Tilgung") { it.text }
                    while (bereich != null && !bereich.isScrollable) bereich = bereich.parent
                    bereich?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }
                warteAuf("Neuverschuldung")
                de.teutonstudio.zentralbank.bankTestbild("bankregeln")
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun geschaeftsbankZeigtNurDenBestandUndOeffnetDasRegister() {
        val hexagon = KartenHexagon(radius = 3)
        val geometrie = berechneSpielbrettGeometrie(hexagon)
        val dreieck = geometrie.dreiecke.minBy { it.mittelpunkt.let { p -> p.x * p.x + p.z * p.z } }
        val feld = dreieck.position.zuKartenFeld()
        val ort = KartenOrt.Feld(feld)
        val kamera = BetrachtungsTransformationsStatus()
        var modell by mutableStateOf(Spielbrett3DModell(hexagon, feldObjekte = listOf(FeldObjektAuflage(
            dreieck.position, SpielObjektTyp("Geschäftsbank", Color.Green, SpielObjektForm.GESCHAEFTSBANK,
                bankBestand = GeschaeftsbankBestand(8, Geld.cent(1_234)),
                infos = listOf(SpielObjektInfoEintrag("Kosten", "3 × Bretter", mapOf(Rohstoff.BRETTER to 3)))),
        ))))
        val registerAufrufe = AtomicInteger()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = true) {
                    Spielbrett3D(modell, Modifier.fillMaxSize().semantics { testTagsAsResourceId = true },
                        betrachtungsStatus = kamera, spielDarstellung = true, zeigeAnsichtsmodi = true,
                        beiAnleihenregisterOeffnen = { registerAufrufe.incrementAndGet() })
                }
            } }
            warteAuf("Wirtschaftlich")
            requireNotNull(projiziereFeld(scenario, feld))
            assertTrue(suche(automation.rootInActiveWindow, "8 Anleihen") { it.contentDescription } == null)
            val spielfeld = IntArray(2)
            val ansicht = Rect()
            scenario.onActivity {
                val inhalt = it.findViewById<View>(android.R.id.content)
                inhalt.getLocationOnScreen(spielfeld)
                ansicht.set(spielfeld[0], spielfeld[1], spielfeld[0] + inhalt.width, spielfeld[1] + inhalt.height)
            }
            fun tippeBank() {
                var bankMitte = Offset.Zero
                scenario.onActivity {
                    val punkt = requireNotNull(Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(ort))
                    bankMitte = punkt
                }
                tippe(spielfeld[0] + bankMitte.x, spielfeld[1] + bankMitte.y)
            }
            tippeBank()
            val bestand = warteAufKarteninhalt("8 Anleihen")
            assertEquals(bestand, warteAufKarteninhalt("Rundenzinsen: 12,34 ℳ"))
            tippe(bestand)
            scenario.onActivity {
                val bank = modell.feldObjekte.single()
                modell = modell.copy(feldObjekte = listOf(bank.copy(typ = bank.typ.copy(
                    bankBestand = GeschaeftsbankBestand(80, Geld.cent(123_456), modellstufe = 3),
                    modellAsset = SpielbrettModellAsset.GESCHAEFTSBANK_VIELE_ANLEIHEN,
                ))))
            }
            val aktualisiert = warteAufKarteninhalt("80 Anleihen")
            val anker = warteAufProjektion(scenario, ort)
            val blick = kamera.transformation
            scenario.onActivity {
                kamera.setze(blick.copy(zoom = 1.65f, azimutGrad = 100f, neigungGrad = 48f, fokusX = 0.6f))
            }
            warteAufProjektion(scenario, ort) { (it - anker).getDistance() > 5f }
            val versetzt = warteAufKarteninhalt("80 Anleihen") { it != aktualisiert }
            assertEquals(bestand.width(), versetzt.width())
            assertEquals(bestand.height(), versetzt.height())
            scenario.onActivity { kamera.verschiebeInEbene(30f, 0f) }
            warteBisKarteAusAnsicht(scenario, ort, ansicht, spielfeld)
            scenario.onActivity { kamera.setze(blick) }
            warteAufKarteninhalt("80 Anleihen")

            schalteEbenen("Wirtschaftlich", "Militärisch", "Wirtschaftlich")
            warteAufKarteninhalt("80 Anleihen")
            tippeBank()
            warteBisKarteAusAnsicht(scenario, ort, ansicht, spielfeld)
            tippeBank()
            warteAufKarteninhalt("80 Anleihen")
            assertEquals(1, registerAufrufe.get())
            assertTrue(suche(automation.rootInActiveWindow, "Rohstoffkosten") { it.contentDescription } == null)
            assertTrue(suche(automation.rootInActiveWindow, "Objektdetails") { it.text } == null)
            tippe(warteAufKarteninhalt("Katalog: Geschäftsbank"))
            warteAuf("Regelbuch")
            warteAuf("Ausgabe")
            warteAuf("Tilgung")
        }
    }

    @Test
    fun fuenfzigKartenansichtswechselBindenUndLoesenDieVorkommen() {
        val hexagon = KartenHexagon(radius = 12)
        val felder = berechneSpielbrettGeometrie(hexagon).dreiecke
        val arten = listOf(VorkommensArt.KOHLE, VorkommensArt.EISENERZ, VorkommensArt.LEHM, VorkommensArt.ROHOEL)
        val vorkommen = List(48) { index ->
            val art = arten[index % arten.size]
            FeldObjektAuflage(felder[index * 17].position, SpielObjektTyp(art.anzeigeName, Color.Gray,
                SpielObjektForm.MARKIERUNG, modellAsset = SpielbrettModellAsset.fuerVorkommen(art)))
        }
        val ebene = DreieckTyp("Ebene", Color.Green, modellAsset = SpielbrettModellAsset.SPIEL_GELAENDE_EBENE)
        val modell = Spielbrett3DModell(hexagon, auflagen = felder.map { DreieckAuflage(it.position, ebene) },
            feldObjekte = vorkommen, zeigeWasserFlaeche = true)
        val bild = AtomicReference<Pair<KartenEbenen, Int>>()
        fun warteAufBild(ebenen: KartenEbenen, schritt: Int) {
            // Öl wird als gemeinsame Fläche gezeichnet. Die übrigen 36 Vorkommen sind GLBs.
            val erwartet = ebenen to (if (KartenAnsicht.STRATEGISCH in ebenen.aktiv) 36 else 0)
            val ende = SystemClock.uptimeMillis() + 20_000
            while (bild.get() != erwartet && SystemClock.uptimeMillis() < ende) SystemClock.sleep(30)
            assertEquals("Kartenbild nach Wechsel $schritt", erwartet, bild.get())
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    Spielbrett3DInstrumentierung.beiKartenbild = { ansicht, anzahl -> bild.set(ansicht to anzahl) }
                    activity.setContent {
                        CZBOracleRechnerTheme(darkTheme = true) {
                            Spielbrett3D(modell, Modifier.fillMaxSize().safeDrawingPadding(),
                                spielDarstellung = true, zeigeAnsichtsmodi = true)
                        }
                    }
                }
                // Alle acht Kombinationen in einer geöffneten Leiste, einschließlich der Grundkarte.
                val folge = listOf(KartenAnsicht.STRATEGISCH, KartenAnsicht.MILITAERISCH,
                    KartenAnsicht.STRATEGISCH, KartenAnsicht.WIRTSCHAFTLICH)
                var aktuell = KartenEbenen()
                warteAufBild(aktuell, 0)
                tippe(warteAuf(aktuell.titel))
                warteAufKarteninhalt("Kartenebenen schließen")
                repeat(50) { index ->
                    val ziel = folge[index % folge.size]
                    tippe(warteAuf(ziel.titel))
                    aktuell = aktuell.umschalten(ziel)
                    warteAufBild(aktuell, index + 1)
                }
                tippe(warteAufKarteninhalt("Kartenebenen schließen"))
                warteAuf(aktuell.titel)
                scenario.onActivity { assertFalse(it.isFinishing) }
            } finally {
                scenario.onActivity { Spielbrett3DInstrumentierung.beiKartenbild = null }
            }
        }
    }

    @Test
    fun baukostenFolgenDemBauwerkUndDieAnsichtWechselt() {
        val hexagon = KartenHexagon(radius = 3)
        val geometrie = berechneSpielbrettGeometrie(hexagon)
        val dreieck = geometrie.dreiecke.minBy { it.mittelpunkt.let { p -> p.x * p.x + p.z * p.z } }
        val feld = dreieck.position.zuKartenFeld()
        val ort = KartenOrt.Feld(feld)
        val station = KartenEcke(2, 0)
        val spieler = setOf("Anna")
        val modell = Spielbrett3DModell(hexagon, eckObjekte = listOf(EckObjektAuflage(
            station, SpielObjektTyp("Hauptbahnhof", Color.Green, SpielObjektForm.HAUPTBAHNHOF, spieler = spieler),
        )), feldObjekte = listOf(FeldObjektAuflage(
            dreieck.position,
            SpielObjektTyp("Stahlwerk", Color.Green, SpielObjektForm.ABBAUEINHEIT, infos = listOf(
                SpielObjektInfoEintrag("Gebäude", "Stahlwerk"),
                SpielObjektInfoEintrag("Produktion", "2 Läufe"),
                SpielObjektInfoEintrag("Kosten", "3 × Bretter", mapOf(Rohstoff.BRETTER to 3)),
            ), spieler = spieler),
        )))
        val zone = ZonenBeobachtung(
            feld.ecken().first(), EckGebaeudeTyp.BAHNHOF, ZonenVerbindung.ANGESCHLOSSEN,
            ZonenVersorgung.VERSORGT, null, emptyMap(), emptyMap(), emptyMap(), listOf(
                GebaeudeWirtschaft(ort, "STAHLFABRIK", mapOf(Rohstoff.STAHL to 2),
                    mapOf(Rohstoff.KOHLE to 1), WirtschaftsBuchung.MOEGLICH),
            ),
        )
        var wirtschaft by mutableStateOf(WirtschaftsBeobachtung(WirtschaftsStand(listOf(zone), emptyMap())))
        val kamera = BetrachtungsTransformationsStatus(BetrachtungsTransformation(
            zoom = 1.65f, fokusX = dreieck.mittelpunkt.x, fokusZ = dreieck.mittelpunkt.z,
        ))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                CZBOracleRechnerTheme(darkTheme = true) {
                    Spielbrett3D(modell, Modifier.fillMaxSize(), betrachtungsStatus = kamera,
                        spielDarstellung = true, zeigeAnsichtsmodi = true, wirtschaft = wirtschaft)
                }
            } }
            warteAuf("Wirtschaftlich")
            val spielfeld = IntArray(2)
            var stationPixel: Offset? = null
            scenario.onActivity {
                it.findViewById<View>(android.R.id.content).getLocationOnScreen(spielfeld)
                stationPixel = Spielbrett3DInstrumentierung.bauwerkProjektion?.invoke(KartenOrt.Ecke(station))
            }
            val stationsmitte = requireNotNull(stationPixel)
            tippe(spielfeld[0] + stationsmitte.x, spielfeld[1] + stationsmitte.y)
            warteAufKarteninhalt("Hauptbahnhof")
            scenario.onActivity { assertEquals(null, Spielbrett3DInstrumentierung.wirtschaftsProjektion?.invoke(ort)) }
            val ziel = requireNotNull(projiziereFeld(scenario, feld))
            tippe(spielfeld[0] + ziel.x, spielfeld[1] + ziel.y)
            val kosten = "Rohstoffkosten: 3 × Bretter"
            val vorher = warteAufKarteninhalt(kosten)
            assertEquals(vorher, warteAufKarteninhalt("Ertrag · 2 Stahl"))
            assertEquals(vorher, warteAufKarteninhalt("Verbrauch · 1 Kohle"))
            warteAufKarteninhalt("Hauptbahnhof")
            tippe(warteAufKarteninhalt("Katalog: Hauptbahnhof"))
            warteAuf("Regelbuch")
            warteAuf("Ausgangspunkt des Aufbaus")
            tippe(warteAuf("Schließen"))
            val anker = warteAufProjektion(scenario, ort)
            scenario.onActivity {
                kamera.setze(kamera.transformation.copy(zoom = 2.15f, fokusX = dreieck.mittelpunkt.x + 1.2f, azimutGrad = 39f))
            }
            warteAufProjektion(scenario, ort) { (it - anker).getDistance() > 5f }
            val versetzt = warteAufKarteninhalt(kosten) { it != vorher }
            assertEquals(vorher.width(), versetzt.width())
            assertEquals(vorher.height(), versetzt.height())
            scenario.onActivity {
                val mehrErtrag = Rohstoff.entries.associateWith { 9876 }
                wirtschaft = WirtschaftsBeobachtung(WirtschaftsStand(listOf(zone.copy(
                    gebaeude = zone.gebaeude.map { it.copy(plus = mehrErtrag) },
                )), emptyMap()))
            }
            val mehrZeilen = warteAufKarteninhalt("Ertrag · 9876")
            assertEquals(versetzt.width(), mehrZeilen.width())
            assertEquals(versetzt.height(), mehrZeilen.height())
            schalteEbenen("Wirtschaftlich", "Strategisch")
            warteAuf("Produktion")
            warteAufKarteninhalt(kosten)
            schalteEbenen("2 Ebenen", "Wirtschaftlich")
            warteAuf("Produktion")
            assertTrue(suche(automation.rootInActiveWindow, kosten) { it.contentDescription } == null)
            schalteEbenen("Strategisch", "Militärisch", "Strategisch")
            warteAuf("Militärisch")
        }
    }

    @Test
    fun karteBleibtBeimKameraOrbitAuswaehlbar() {
        val hexagon = KartenHexagon(radius = 3)
        val ecke = KartenEcke(2, 0)
        val spieler = SpielerId("Anna")
        val karte = Spielkarte(
            id = "wirtschafts-ui", name = "Wirtschaftsprüfung", hexagon = hexagon,
            gelaendefelder = angrenzendeFelder(ecke).map { GelaendeFeld(it, GelaendeTyp.EBENE) },
            belegung = KartenBelegung(ecken = listOf(EckBelegung(ecke, EckGebaeudeTyp.HAUPTBAHNHOF, spieler))),
        )
        val zone = ZonenBeobachtung(
            ecke, EckGebaeudeTyp.HAUPTBAHNHOF, ZonenVerbindung.ANGESCHLOSSEN,
            ZonenVersorgung.SELBSTVERSORGER, null, mapOf(Rohstoff.KOHLE to 6), emptyMap(), emptyMap(),
            listOf(GebaeudeWirtschaft(KartenOrt.Ecke(ecke), "Hauptbahnhof", emptyMap(),
                mapOf(Rohstoff.KOHLE to 3), WirtschaftsBuchung.GEBUCHT)),
        )
        val wirtschaft = WirtschaftsBeobachtung(WirtschaftsStand(listOf(zone), zone.saldo))
        val kamera = BetrachtungsTransformationsStatus()
        val modell = karte.zu3DModell()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CZBOracleRechnerTheme(darkTheme = true) {
                        Spielbrett3D(modell, Modifier.fillMaxSize(), betrachtungsStatus = kamera,
                            spielDarstellung = true, wirtschaft = wirtschaft)
                    }
                }
            }
            tippe(warteAuf("Wirtschaft"))
            tippe(warteAuf("Reichskreise"))
            val ort = KartenOrt.Ecke(ecke)
            val vorher = warteAufProjektion(scenario, ort)
            scenario.onActivity {
                kamera.setze(kamera.transformation.copy(zoom = 1.65f, azimutGrad = 100f, neigungGrad = 48f))
            }
            warteAufProjektion(scenario, ort) { (it - vorher).getDistance() > 2f }
            tippe(warteAufKarteninhalt("Hauptbahnhof\n"))
            warteAuf("Hauptbahnhof · Abrechnung")
            warteAuf("Zonensaldo")
            warteAufKarteninhalt("Zonensaldo · Ertrag · 6 Kohle")
            tippe(warteAuf("Schließen"))
            warteAufKarteninhalt("Hauptbahnhof")
        }
    }

    // SceneView continues drawing even when Compose itself has no pending work.
    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun projiziereFeld(scenario: ActivityScenario<MainActivity>, feld: KartenFeld): Offset? {
        val frist = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < frist) {
            var punkt: Offset? = null
            scenario.onActivity { punkt = Spielbrett3DInstrumentierung.feldProjektion?.invoke(feld) }
            punkt?.let { return it }
            SystemClock.sleep(100)
        }
        return null
    }

    private fun warteAufProjektion(
        scenario: ActivityScenario<MainActivity>,
        ort: KartenOrt,
        passt: (Offset) -> Boolean = { true },
    ): Offset {
        val ende = SystemClock.uptimeMillis() + 10_000
        var position: Offset? = null
        while (SystemClock.uptimeMillis() < ende) {
            scenario.onActivity { position = Spielbrett3DInstrumentierung.wirtschaftsProjektion?.invoke(ort) }
            position?.takeIf(passt)?.let { return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("Die Kamera liefert keine passende Kartenprojektion. Letzte Position $position")
    }

    private fun warteBisKarteAusAnsicht(
        scenario: ActivityScenario<MainActivity>,
        ort: KartenOrt,
        ansicht: Rect,
        spielfeld: IntArray,
    ) {
        val ende = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < ende) {
            var anker: Offset? = null
            scenario.onActivity { anker = Spielbrett3DInstrumentierung.wirtschaftsProjektion?.invoke(ort) }
            val liegtImBild = anker?.let {
                ansicht.contains((spielfeld[0] + it.x).toInt(), (spielfeld[1] + it.y).toInt())
            } == true
            val karteSichtbar = suche(automation.rootInActiveWindow, "Rundenzinsen:") { it.contentDescription } != null
            if (!liegtImBild && !karteSichtbar) return
            SystemClock.sleep(100)
        }
        throw AssertionError("Die Banktafel ist weiterhin sichtbar.")
    }

    private fun schalteEbenen(titel: String, vararg ebenen: String) {
        tippe(warteAuf(titel, { it.text?.takeIf { text -> text.toString() == titel } }))
        warteAufKarteninhalt("Kartenebenen schließen")
        for (ebene in ebenen) tippe(warteAuf(ebene))
        tippe(warteAufKarteninhalt("Kartenebenen schließen"))
    }

    private fun warteAuf(text: String): Rect = warteAuf(text, { it.text })

    private fun warteAufKarteninhalt(text: String, passt: (Rect) -> Boolean = { true }): Rect =
        warteAuf(text, { it.contentDescription }, passt)

    private fun warteAuf(text: String, inhalt: (AccessibilityNodeInfo) -> CharSequence?,
                        passt: (Rect) -> Boolean = { true }): Rect {
        val ende = SystemClock.uptimeMillis() + 15_000
        var letztePosition: Rect? = null
        while (SystemClock.uptimeMillis() < ende) {
            suche(automation.rootInActiveWindow, text, inhalt)?.let { knoten ->
                knoten.refresh()
                val position = Rect().also(knoten::getBoundsInScreen)
                letztePosition = position
                if (!position.isEmpty && passt(position)) return position
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Im 3D-Spielbrett fehlt die erwartete Anzeige: $text, letzte Position $letztePosition")
    }

    private fun suche(knoten: AccessibilityNodeInfo?, text: String,
                      inhalt: (AccessibilityNodeInfo) -> CharSequence?): AccessibilityNodeInfo? {
        if (knoten == null || !knoten.refresh()) return null
        if (knoten.isVisibleToUser && inhalt(knoten)?.contains(text) == true) return knoten
        for (index in 0 until knoten.childCount) {
            suche(knoten.getChild(index), text, inhalt)?.let { return it }
        }
        return null
    }

    private fun tippe(position: Rect) {
        tippe(position.exactCenterX(), position.exactCenterY())
    }

    private fun tippe(x: Float, y: Float) {
        val zeit = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { aktion ->
            val ereignis = MotionEvent.obtain(zeit, SystemClock.uptimeMillis(), aktion, x, y, 0)
                .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try {
                assertTrue(automation.injectInputEvent(ereignis, true))
            } finally {
                ereignis.recycle()
            }
        }
    }

    private fun zieheMitMaus(ansicht: Rect, dx: Float, dy: Float) {
        val start = SystemClock.uptimeMillis()
        val maus = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP).forEach { aktion ->
            val gedrueckt = aktion != MotionEvent.ACTION_UP
            val punkt = MotionEvent.PointerCoords().apply {
                x = ansicht.exactCenterX() + if (aktion == MotionEvent.ACTION_DOWN) 0f else dx
                y = ansicht.exactCenterY() + if (aktion == MotionEvent.ACTION_DOWN) 0f else dy
                pressure = if (gedrueckt) 1f else 0f
            }
            val ereignis = MotionEvent.obtain(start, SystemClock.uptimeMillis(), aktion, 1,
                arrayOf(maus), arrayOf(punkt), 0, if (gedrueckt) MotionEvent.BUTTON_PRIMARY else 0,
                1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
            try {
                assertTrue(automation.injectInputEvent(ereignis, true))
            } finally {
                ereignis.recycle()
            }
        }
    }

    private fun pinchMitDrift(ansicht: Rect, auseinanderziehen: Boolean) =
        zweiFinger(ansicht, auseinanderziehen)

    private fun zweiFinger(ansicht: Rect, auseinanderziehen: Boolean? = null, drehung: Float = 0f,
                           vorLoslassen: () -> Unit = {}) {
        val mitteX = ansicht.exactCenterX()
        val mitteY = ansicht.top + ansicht.height() * 0.72f
        val abstand = minOf(ansicht.width(), ansicht.height()) * 0.06f
        val start = SystemClock.uptimeMillis()
        val zeiger = Array(2) { index -> MotionEvent.PointerProperties().apply {
            id = index
            toolType = MotionEvent.TOOL_TYPE_FINGER
        } }
        fun sende(aktion: Int, anzahl: Int, anteil: Float) {
            val spreizung = when (auseinanderziehen) {
                true -> anteil
                false -> 1f - anteil
                null -> 0f
            }
            val winkel = Math.toRadians((anteil * drehung).toDouble())
            val punkte = Array(anzahl) { index -> MotionEvent.PointerCoords().apply {
                val radius = abstand * (if (index == 0) -1f else 1f + 1.2f * spreizung)
                x = mitteX + radius * cos(winkel).toFloat()
                y = mitteY + radius * sin(winkel).toFloat() + abstand * 0.25f * spreizung
                pressure = 1f
                size = 1f
            } }
            val ereignis = MotionEvent.obtain(start, SystemClock.uptimeMillis(), aktion, anzahl,
                zeiger, punkte, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try {
                assertTrue(automation.injectInputEvent(ereignis, true))
            } finally {
                ereignis.recycle()
            }
        }
        val zweiterZeiger = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        sende(MotionEvent.ACTION_DOWN, 1, 0f)
        sende(MotionEvent.ACTION_POINTER_DOWN or zweiterZeiger, 2, 0f)
        repeat(8) { schritt ->
            SystemClock.sleep(16)
            sende(MotionEvent.ACTION_MOVE, 2, (schritt + 1) / 8f)
        }
        vorLoslassen()
        sende(MotionEvent.ACTION_POINTER_UP or zweiterZeiger, 2, 1f)
        sende(MotionEvent.ACTION_UP, 1, 1f)
    }
}
