package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class OrtsringBedienungTest {
    @get:Rule val compose=createComposeRule()
    private val ich=SpielerId("A")
    private val e=KartenEcke(0,0)
    private val feld=angrenzendeFelder(e).first()

    private fun zustand(k: Kapitelstand) = SpielZustand(spieler=listOf(Spieler(ich,"A",geldkonto=Geld.mark(1))),aktiverSpieler=ich,
        marktpreise=Rohstoff.entries.associateWith { Geld.mark(10) },
        kapitel=k.copy(reiche=mapOf(ich to Reich(ertraege=listOf(mapOf(Rohstoff.BRETTER to 1))))))

    @Test fun industriehafenStelltAlleDreiEinheitenDirektAuf() {
        val hafen=Bau(1,ich,BauteilTyp.HAFEN,ecke=e,modern=true)
        val k=Kapitelstand(Standard.GOLDSTANDARD,bauten=listOf(hafen),reiche=mapOf(ich to Reich()))
        val gewaehlt=mutableListOf<Fahrzeug>()
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(350.dp,260.dp)) {
                    Gebaeudering(Offset.Zero,PaddingValues(),zustand(k),hafen,true,{ fail() },{ fail() },
                        aufstellen={ gewaehlt+=it })
                }
            }
        }
        val typen=listOf(Fahrzeug.PANZER,Fahrzeug.PYROMANE,Fahrzeug.KRIEGSSCHIFF)
        for (typ in typen) compose.onNodeWithTag("rekrutieren-${typ.name}").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(typen,gewaehlt) }
    }

    @Test fun hafenZeigtSchienenUndFuhrparkMitFreienFahrzeugen() {
        val hafen=Bau(1,ich,BauteilTyp.HAFEN,ecke=e,modern=true)
        val hbf=Bau(2,ich,BauteilTyp.HAUPTBAHNHOF,ecke=KartenEcke(6,0),modern=true)
        val reich=Reich(frei=mapOf(Fahrzeug.FRACHTER to 1))
        val k=Kapitelstand(Standard.GOLDSTANDARD,bauten=listOf(hafen,hbf),reiche=mapOf(ich to reich))
        val z=zustand(k).copy(kapitel=k)
        var wahl: Fahrzeug?=null
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(350.dp,260.dp)) {
                    Gebaeudering(Offset.Zero,PaddingValues(),z,hafen,true,{ fail() },{ fail() },
                        aufstellen={ fail() },schienen={ fail() },verbinden={ wahl=it })
                }
            }
        }
        compose.onNodeWithText("Schienenpfad bauen").assertIsDisplayed()
        compose.onNodeWithText("Abreißen").assertIsDisplayed()
        compose.onNodeWithText("Fuhrpark").performClick()
        compose.onNodeWithText("Lkw einsetzen · 0 frei").assertIsNotEnabled()
        compose.onNodeWithText("Frachter einsetzen · 1 frei").performClick()
        compose.runOnIdle { assertEquals(Fahrzeug.FRACHTER,wahl) }
    }

    @Test fun reichFuehrtZumBauUndBestaetigtAufgabeErstAufNachfrage() {
        val markt=Bau(1,ich,BauteilTyp.BAHNHOF,ecke=e)
        val z=zustand(Kapitelstand(bauten=listOf(markt)))
        val auftraege=mutableListOf<Auftrag>()
        var gewaehlt: Bau?=null
        compose.setContent {
            CZBTheme {
                Reichsansicht(z,z.spieler.first(),null,true,Reichsseite.GEBAEUDE,"",{},
                    { auftraege.add(it) },null,{}, {},{ gewaehlt=it },{ fail() },{ _,_ -> fail() },{ fail() })
            }
        }
        compose.onNodeWithTag("reich-bau-1").performClick()
        compose.runOnIdle { assertEquals(markt,gewaehlt) }
        compose.onNodeWithTag("reich-VERKEHR").performScrollTo().performClick()
        compose.onNodeWithText("Freier Fuhrpark").assertIsDisplayed()
        compose.onNodeWithTag("reich-DIPLOMATIE").performScrollTo().performClick()
        compose.onNodeWithText("Aufgeben …").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(auftraege.isEmpty()) }
        compose.onNodeWithText("Endgültig aufgeben").performClick()
        compose.runOnIdle { assertEquals(listOf(Auftrag(Vorgang.AUFGEBEN)),auftraege) }
    }

    @Test fun imFriedenFuehrtDieReichsansichtZumPartnerUndZuSeinenTruppen() {
        val b=SpielerId("B")
        val markt=Bau(1,ich,BauteilTyp.BAHNHOF,ecke=e)
        val steg=Bau(2,b,BauteilTyp.HAFEN,ecke=KartenEcke(4,0))
        val ritter=Truppe(3,b,Fahrzeug.RITTER,KartenEcke(2,0))
        val k=Kapitelstand(bauten=listOf(markt,steg),truppen=listOf(ritter),
            schutzbuendnisse=setOf(SpielerPaar.aus(ich,b)),reiche=mapOf(ich to Reich(),b to Reich()))
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(b,"Bert")),kapitel=k,
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)),aktiverSpieler=b)
        var ziel: KartenOrt?=null
        compose.setContent {
            CZBTheme {
                Reichsansicht(z,z.spieler.first(),null,false,Reichsseite.TRUPPEN,"",{},
                    { fail() },null,{}, { ziel=it },{ fail() },{ fail() },{ _,_ -> fail() },{ fail() })
            }
        }
        compose.waitUntil(5000) { compose.onAllNodesWithTag("reich-lage").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("reich-lage").performClick()
        compose.onNodeWithTag("reich-partner-0").assertTextContains("Bert · Schutzbündnis")
            .assertTextContains("2 Kanten").performClick()
        compose.runOnIdle { assertEquals(steg.kartenziel(),ziel) }
        compose.onNodeWithTag("reich-frontliste").performScrollToNode(hasTestTag("reich-verbuendet-0-0"))
        compose.onNodeWithTag("reich-verbuendet-0-0").assertTextContains("Bert · 1 Ritter")
            .assertTextContains("1 Kante").performClick()
        compose.runOnIdle { assertEquals(ritter.kartenziel(),ziel) }
    }

    @Test fun eigenerBetriebZeigtErtragUndPausiertDirektAmBrett() {
        val b=Bau(2,ich,BauteilTyp.SCHREINER,feld=feld)
        val k=Kapitelstand(bauten=listOf(Bau(1,ich,BauteilTyp.BAHNHOF,ecke=e),b))
        var auftrag: Auftrag?=null
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(350.dp,260.dp)) {
                    Gebaeudering(Offset.Zero,PaddingValues(),zustand(k),b,true,{ fail() },{ auftrag=it })
                }
            }
        }
        compose.onNodeWithText(b.titel()).assertIsDisplayed()
        compose.onNodeWithContentDescription(Rohstoff.BRETTER.titel()).assertIsDisplayed()
        compose.onNodeWithText("Gebäude").assertDoesNotExist()
        compose.onNodeWithText("Abreißen").assertIsDisplayed()
        compose.onNodeWithText("Produktion pausieren").performClick()
        compose.runOnIdle { assertEquals(Auftrag(Vorgang.PAUSE,b.id),auftrag) }
    }

    @Test fun lagerAmRandZeigtBestandUndBlaettertDurchAlleWaren() {
        val bestand=grundwaren.take(5).mapIndexed { i,w -> w to i+1 }.toMap()
        val lager=Bau(2,ich,BauteilTyp.LAGER,feld=feld,lager=bestand)
        var wahl: Rohstoff?=null
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(350.dp,220.dp)) {
                    Gebaeudering(Offset.Zero,PaddingValues(),zustand(Kapitelstand()),lager,true,{ wahl=it },{ fail() })
                }
            }
        }
        lager.lagerinhalt().entries.forEachIndexed { index,(w,n) ->
            if (index==3) compose.onNodeWithText("Weiter · 1/2").performClick()
            compose.onNodeWithText("$n × ${w.titel()}").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(w,wahl) }
        }
    }

    @Test fun bankringSendetFilialeUndAusgewaehltenPlatz() {
        val bank=Bau(2,ich,BauteilTyp.GESCHAEFTSBANK,feld=feld,modern=true)
        val k=Kapitelstand(Standard.FIAT,bauten=listOf(Bau(1,ich,BauteilTyp.HAUPTBAHNHOF,ecke=e,modern=true),bank))
        var auftrag: Auftrag?=null
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(360.dp,220.dp)) {
                    Gebaeudering(Offset(2000f,2000f),PaddingValues(),zustand(k),bank,true,{ fail() },{ auftrag=it })
                }
            }
        }
        compose.onNodeWithText("Platz 3\nNeue Anleihe ausgeben").assertIsDisplayed().performClick()
        compose.onNodeWithText("Anleihe ausgeben").performClick()
        compose.runOnIdle {
            assertEquals(Vorgang.ANLEIHE,auftrag?.vorgang)
            assertEquals(bank.id,auftrag?.id)
            assertEquals(3,auftrag?.ziel)
            assertEquals(80,auftrag?.zinsBp)
        }
    }

    @Test fun lagerMitBaumenueAmRandLaesstSichVerwaltenUndAbreissen() {
        val lager=Bau(2,ich,BauteilTyp.LAGER,feld=feld,lager=mapOf(Rohstoff.BRETTER to 1))
        var verwaltet=false
        var auftrag: Auftrag?=null
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(450.dp,340.dp)) {
                    Gebaeudering(Offset.Zero,PaddingValues(),zustand(Kapitelstand()),lager,true,
                        { verwaltet=it==null },{ auftrag=it })
                }
            }
        }
        compose.onNodeWithText("${lager.name} · 1/",substring=true).assertIsDisplayed().performClick()
        compose.onNodeWithText("Abreißen").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(verwaltet)
            assertEquals(Vorgang.ABRISS,auftrag?.vorgang)
            assertEquals(lager.id,auftrag?.id)
        }
    }

    @Test fun fremdesGebaeudeZeigtBesitzerUndPassendenNamenAufFeldUndEcke() {
        val partner=SpielerId("B")
        val steg=Bau(2,partner,BauteilTyp.HAFEN,ecke=e)
        val muehle=Bau(3,partner,BauteilTyp.WINDMUEHLE,feld=feld)
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(partner,"Alexander")),
            kapitel=Kapitelstand(bauten=listOf(steg,muehle),reiche=mapOf(ich to Reich(),partner to Reich())))
        val ziel=androidx.compose.runtime.mutableStateOf<KartenOrt>(KartenOrt.Feld(feld))
        var geschlossen=false
        compose.setContent {
            CZBTheme {
                Box(Modifier.size(350.dp,220.dp)) {
                    Diplomatiering(Offset.Zero,PaddingValues(),z,ich,listOf(partner),ziel.value,{ geschlossen=true },{},{},{ fail() })
                }
            }
        }
        compose.onNodeWithText("Alexander").assertIsDisplayed()
        compose.onNodeWithText("Windmühle № 3").assertIsDisplayed()
        compose.onNodeWithText("Handel anbieten").assertIsDisplayed()
        compose.runOnIdle { ziel.value=KartenOrt.Ecke(e) }
        compose.onNodeWithText("Windmühle № 3").assertDoesNotExist()
        compose.onNodeWithText("Steg № 2").assertIsDisplayed()
        compose.runOnIdle { ziel.value=KartenOrt.Kante(feld.kanten().first()) }
        compose.onNodeWithText("Steg № 2").assertDoesNotExist()
        compose.onNodeWithText("Alexander").performClick()
        compose.runOnIdle { assertTrue(geschlossen) }
    }

    @Test fun kriegBrauchtBestaetigungUndHandelUebernimmtDasReich() {
        val partner=SpielerId("B")
        val z=SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(partner,"Bert")),
            kapitel=Kapitelstand(reiche=mapOf(ich to Reich(),partner to Reich())))
        var gesendet: Auftrag?=null
        var an: SpielerId?=null
        compose.setContent {
            CZBTheme {
                Diplomatiering(Offset.Zero,PaddingValues(),z,ich,listOf(partner),null,{},{ an=it },{ gesendet=it },{ fail() })
            }
        }
        compose.onNodeWithText("Krieg erklären").performClick()
        compose.onNodeWithText("Abbrechen").performClick()
        compose.onNodeWithText("Handel anbieten").performClick()
        compose.runOnIdle {
            assertNull(gesendet)
            assertEquals(partner,an)
        }
    }

    @Test fun feindlicherRingBietetEroberungUndPluenderungMitPassenderMengeAn() {
        val partner = SpielerId("B")
        val markt = Bau(1,ich,BauteilTyp.BAHNHOF,ecke=KartenEcke(-6,0),lager=mapOf(Rohstoff.LEHM to 18))
        val fremd = Bau(2,partner,BauteilTyp.BAHNHOF,ecke=KartenEcke(6,0))
        val hof = Bau(3,partner,BauteilTyp.VIEHHOF,feld=feld)
        val huette = Bau(4,partner,BauteilTyp.LAGER,feld=angrenzendeFelder(e).last(),lager=mapOf(Rohstoff.GOLD to 5))
        val z = SpielZustand(spieler=listOf(Spieler(ich,"Anna"),Spieler(partner,"Bert")),
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=5)),
            kapitel=Kapitelstand(bauten=listOf(markt,fremd,hof,huette),reiche=mapOf(ich to Reich(),partner to Reich()),
                truppen=listOf(Truppe(5,ich,Fahrzeug.RITTER,e)),kriege=listOf(Krieg(ich,partner)),
                fahrten=listOf(Fahrt(2,3,Fahrzeug.KUTSCHE))))
        val ziel = androidx.compose.runtime.mutableStateOf(KartenOrt.Feld(feld))
        val angriff = androidx.compose.runtime.mutableStateOf<Angriff?>(null)
        var auftrag: Auftrag? = null
        compose.setContent {
            CZBTheme {
                Diplomatiering(Offset.Zero,PaddingValues(),z,ich,listOf(partner),ziel.value,{},{},{ fail() }) {
                    angriff.value=it
                }
                angriff.value?.let { a ->
                    Angriffsdialog(z,a,{ angriff.value=null }) { auftrag=it; angriff.value=null }
                }
            }
        }
        compose.onNodeWithText("Erobern").performClick()
        compose.onNodeWithTag("angriff-bestaetigen").performClick()
        compose.runOnIdle {
            assertEquals(Auftrag(Vorgang.EROBERN,5,3),auftrag)
            ziel.value=KartenOrt.Feld(requireNotNull(huette.feld))
        }
        compose.onNodeWithText("Plündern").performClick()
        compose.onNodeWithText("Menge · bis 2").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("3")
        compose.onNodeWithTag("angriff-bestaetigen").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("1")
        compose.onNodeWithTag("angriff-bestaetigen").performClick()
        compose.runOnIdle { assertEquals(Auftrag(Vorgang.PLUENDERN,5,4,geben=Rohstoff.GOLD),auftrag) }
    }
}
