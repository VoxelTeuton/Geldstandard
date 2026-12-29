package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBTheme
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BauauswahlLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun kutschenAmMarktplatzSindAuchAmKartenrandErreichbar() {
        val markt = KartenOrt.Ecke(KartenEcke(0, 0))
        val bau = Bauzustand().apply { tippen(markt) }
        var auswahl = 0
        val ort = de.teutonstudio.zentralbank.fachlogik.kapitel.Bau(1,SpielerId("A"),BauteilTyp.BAHNHOF,ecke=markt.position)
        val ring = Kutschenring(ort,(1..3).map { Ringfahrzeug(Fahrzeug.KUTSCHE,it) },
            { auswahl = it.nummer }, { auswahl = -1 }, { auswahl = -2 })
        val ebene = BauEbene(bau, null, true, PaddingValues(), kutschen = ring)
        val punkte = mutableStateOf<Baupunkte>(mapOf(markt to listOf(Offset(12f, 18f))))
        compose.setContent {
            CZBTheme { ebene.Zeichnen(punkte, Modifier.size(350.dp, 210.dp)) }
        }
        compose.onNodeWithTag("kutschenring").assertIsDisplayed()
        compose.onNodeWithTag("markt-segelboote").assertDoesNotExist()
        compose.onNodeWithTag("markt-kutschen").performClick()
        for (i in 1..3) {
            compose.onNodeWithTag("kutsche:$i").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(i, auswahl) }
        }
        compose.onNodeWithTag("kutsche:4").assertDoesNotExist()
        compose.onNodeWithTag("markt-zurueck").performClick()
        compose.onNodeWithTag("markt-bauen").performClick()
        compose.onNodeWithTag("segelboot-bauen").assertDoesNotExist()
        compose.onNodeWithTag("kutsche-bauen").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(-2, auswahl) }
        compose.onNodeWithTag("markt-zurueck").performClick()
        compose.onNodeWithTag("markt-details").performClick()
        compose.runOnIdle { assertEquals(-1, auswahl) }
    }

    @Test fun nurDerKleineMarktBietetDenAusbauUndBeideDenUmzugAn() {
        val markt = mutableStateOf(Bau(1,SpielerId("A"),BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0)))
        val auftraege = mutableListOf<Auftrag>()
        var umzuege = 0
        compose.setContent { CZBTheme {
            Kutschenring(markt.value,emptyList(),{},{},{ auftraege+=it },umziehen={ umzuege++ })
                .Zeichnen(Offset.Zero,PaddingValues())
        } }
        compose.onNodeWithTag("markt-umzug").performClick()
        compose.onNodeWithTag("markt-ausbau").performClick()
        compose.runOnIdle {
            assertEquals(listOf(Auftrag(Vorgang.AUSBAU,1)),auftraege)
            markt.value=markt.value.copy(typ=BauteilTyp.GROSSBAHNHOF)
        }
        compose.onNodeWithTag("markt-ausbau").assertDoesNotExist()
        compose.onNodeWithTag("markt-umzug").performClick()
        compose.runOnIdle { assertEquals(2,umzuege) }
    }

    @Test fun leererFuhrparkAmStegBietetNeubauAn() {
        val steg = Bau(1,SpielerId("A"),BauteilTyp.HAFEN,ecke=KartenEcke(0,0))
        var auftrag: Auftrag? = null
        val ring = Kutschenring(steg,emptyList(),{},{},{ auftrag=it })
        compose.setContent { CZBTheme { ring.Zeichnen(Offset(180f,150f),PaddingValues()) } }
        compose.onNodeWithTag("markt-kutschen").assertIsNotEnabled()
        compose.onNodeWithTag("markt-segelboote").assertIsNotEnabled()
        compose.onNodeWithTag("markt-ausbau").assertDoesNotExist()
        compose.onNodeWithTag("markt-bauen").performClick()
        compose.onNodeWithTag("kutsche:1").assertDoesNotExist()
        compose.onNodeWithTag("segelboot:1").assertDoesNotExist()
        compose.onNodeWithTag("kutsche-bauen").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Auftrag(Vorgang.FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE),auftrag) }
        compose.onNodeWithTag("segelboot-bauen").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Auftrag(Vorgang.FUHRPARK,fahrzeug=Fahrzeug.SEGELBOOT),auftrag) }
    }

    @Test fun jedeFahrtHatEineEigeneTasteUndGibtNurIhrFahrzeugFrei() {
        val steg = Bau(1,SpielerId("A"),BauteilTyp.HAFEN,ecke=KartenEcke(0,0))
        val markt = Bau(2,steg.besitzer,BauteilTyp.BAHNHOF,ecke=KartenEcke(6,0))
        val hof = Bau(3,steg.besitzer,BauteilTyp.VIEHHOF,feld=angrenzendeFelder(KartenEcke(0,12)).first())
        val ziel = steg.copy(id=4,ecke=KartenEcke(-6,0))
        val fahrzeuge = mutableStateOf(listOf(Ringfahrzeug(Fahrzeug.KUTSCHE,1,markt),
            Ringfahrzeug(Fahrzeug.SEGELBOOT,1,ziel),Ringfahrzeug(Fahrzeug.KUTSCHE,2,hof)))
        val auftraege = mutableListOf<Auftrag>()
        compose.setContent {
            CZBTheme {
                Kutschenring(steg,fahrzeuge.value,{},{},{ a ->
                    auftraege += a
                    fahrzeuge.value = fahrzeuge.value.map { if (it.ziel?.id==a.ziel) it.copy(ziel=null) else it }
                }).Zeichnen(Offset(180f,150f),PaddingValues())
            }
        }
        compose.onNodeWithTag("markt-kutschen").performClick()
        compose.onNodeWithTag("fahrt:4:segelboot").assertDoesNotExist()
        for (tag in listOf("fahrt:2:kutsche","fahrt:3:kutsche"))
            compose.onNodeWithTag(tag).assertIsDisplayed()
        compose.onNodeWithTag("fahrt:2:kutsche").performClick()
        compose.onNodeWithText("Steg № 1 ↔ Marktplatz № 2").assertIsDisplayed()
        compose.onNodeWithText("Schließen").performClick()
        compose.runOnIdle { assertTrue(auftraege.isEmpty()) }
        compose.onNodeWithTag("fahrt:3:kutsche").performClick()
        compose.onNodeWithText("Der Betrieb verliert seinen Anschluss.").assertIsDisplayed()
        compose.onNodeWithTag("fahrt-beenden:3:kutsche").performClick()
        compose.onNodeWithTag("kutsche:2").assertIsDisplayed()
        compose.onNodeWithTag("markt-zurueck").performClick()
        compose.onNodeWithTag("markt-segelboote").performClick()
        compose.onNodeWithTag("fahrt:2:kutsche").assertDoesNotExist()
        compose.onNodeWithTag("fahrt:4:segelboot").performClick()
        compose.onNodeWithTag("fahrt-beenden:4:segelboot").performClick()
        compose.onNodeWithTag("segelboot:1").assertIsDisplayed()
        compose.onNodeWithTag("markt-zurueck").performClick()
        compose.onNodeWithTag("markt-kutschen").performClick()
        compose.onNodeWithTag("fahrt:2:kutsche").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(Auftrag(Vorgang.KUTSCHENFAHRT_BEENDEN,1,3),
                Auftrag(Vorgang.SEGELFAHRT_BEENDEN,1,4)),auftraege)
        }
    }

    @Test fun kleinerStegringTrenntBauaktionenUndKutschen() {
        val steg = Bau(1,SpielerId("A"),BauteilTyp.HAFEN,ecke=KartenEcke(0,0))
        val truppen = listOf(Fahrzeug.RITTER,Fahrzeug.PYROMANE)
        val flotte = (1..3).map { Ringfahrzeug(Fahrzeug.KUTSCHE,it) }
        val gewaehlt = mutableListOf<Fahrzeug>()
        var auftrag: Auftrag? = null
        compose.setContent { CZBTheme { Box(Modifier.size(340.dp,240.dp)) {
            Kutschenring(steg,flotte,{},{},{ auftrag=it },truppen,{ gewaehlt+=it })
                .Zeichnen(Offset.Zero,PaddingValues())
        } } }
        compose.onNodeWithTag("rekrutieren-RITTER").assertDoesNotExist()
        compose.onNodeWithTag("markt-bauen").performClick()
        compose.onNodeWithTag("segelboot-bauen").assertIsDisplayed()
        compose.onNodeWithTag("kutsche-bauen").assertIsDisplayed()
        for (f in truppen) compose.onNodeWithTag("rekrutieren-${f.name}").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(truppen,gewaehlt) }
        compose.onNodeWithTag("markt-zurueck").performClick()
        compose.onNodeWithTag("markt-kutschen").performClick()
        for (f in flotte) compose.onNodeWithTag("kutsche:${f.nummer}").assertIsDisplayed()
        compose.onNodeWithTag("markt-zurueck").performClick()
        compose.onNodeWithTag("markt-umzug").assertIsDisplayed()
        compose.onNodeWithTag("markt-abriss").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Auftrag(Vorgang.ABRISS,steg.id,bau=steg.typ),auftrag) }
    }

    @Test fun auchAufKleinemRingBleibtJedesFahrzeugErreichbar() {
        val steg = Bau(1,SpielerId("A"),BauteilTyp.HAFEN,ecke=KartenEcke(0,0))
        val flotte = (1..11).map { Ringfahrzeug(Fahrzeug.SEGELBOOT,it) }
        val gewaehlt = mutableListOf<Ringfahrzeug>()
        compose.setContent { CZBTheme { Box(Modifier.size(340.dp,240.dp)) {
            Kutschenring(steg,flotte,{ gewaehlt+=it },{},{}).Zeichnen(Offset.Zero,PaddingValues())
        } } }
        compose.onNodeWithTag("markt-segelboote").performClick()
        for (i in 1..11) {
            compose.onNodeWithTag("segelboot-bauen").assertDoesNotExist()
            compose.onNodeWithTag("segelboot:$i").assertIsDisplayed().performClick()
            if (i%5==0 || i==11) compose.onNodeWithTag("kutschen-weiter").performClick()
        }
        compose.onNodeWithTag("segelboot:1").assertIsDisplayed()
        compose.runOnIdle { assertEquals(flotte,gewaehlt) }
    }

    @Test fun ritterBehaeltBauenUndLaufendeFahrtenAuchAufKleinemRing() {
        val ritter=Truppe(8,SpielerId("A"),Fahrzeug.RITTER,KartenEcke(4,0))
        val markt=Bau(1,ritter.besitzer,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0))
        val flotte=listOf(Ringfahrzeug(Fahrzeug.KUTSCHE,1,markt,zuleitung=true))+
            (2..7).map { Ringfahrzeug(Fahrzeug.KUTSCHE,it) }
        var auftrag: Auftrag?=null
        compose.setContent { CZBTheme { Box(Modifier.size(340.dp,240.dp)) {
            Kutschenring(ritter,flotte,{},{},{ auftrag=it }).Zeichnen(Offset.Zero,PaddingValues())
        } } }
        compose.onNodeWithTag("fahrt:1:kutsche").assertIsDisplayed()
        compose.onNodeWithTag("kutsche-bauen").assertIsDisplayed()
        compose.onNodeWithTag("kutschen-weiter").performClick()
        compose.onNodeWithTag("kutsche:7").assertIsDisplayed()
        compose.onNodeWithTag("kutsche-bauen").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Auftrag(Vorgang.FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE),auftrag) }
    }

    @Test fun militaerringVerwendetDieAngetippteEckeOhneGeoeffnetenGebaeudebau() {
        val ecke = KartenEcke(0,0)
        val ziel = benachbarteEcken(ecke).last()
        val ort = KartenOrt.Ecke(ziel)
        val bau = Bauzustand().apply { tippen(ort) }
        val befehl = Auftrag(Vorgang.EINHEIT,1,ecke=ziel,fahrzeug=Fahrzeug.RITTER)
        val option = Bauoption(SpielKartenWerkzeug.PANZER_BAUEN,einheit=befehl)
        val pruefung = BauortPruefung(Bauauswahl(listOf(option)),emptySet())
        var gesendet: Auftrag? = null
        val ebene = BauEbene(bau,pruefung,true,PaddingValues(),beiEinheit={ gesendet=it })
        val punkte = mutableStateOf<Baupunkte>(mapOf(ort to listOf(Offset(150f,80f))))
        compose.setContent { CZBTheme { ebene.Zeichnen(punkte,Modifier.size(500.dp,240.dp)) } }
        compose.onNodeWithTag("bauoption:PANZER").assertDoesNotExist()
        compose.onNodeWithTag("bauoption:RITTER").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(befehl,gesendet) }
    }

    @Test fun frachterIstAuchBeiFlachemSpielbrettSofortEinsetzbar() {
        val hafen = KartenOrt.Ecke(Kuestenprobe.ost)
        val bau = Bauzustand().apply { oeffnen(); tippen(hafen) }
        val auswahl = bauauswahl(Kuestenprobe.mitWasseroel(), hafen)
        val ebene = BauEbene(bau, BauortPruefung(auswahl, emptySet()), true, PaddingValues())
        val punkte = mutableStateOf<Baupunkte>(mapOf(hafen to listOf(Offset(120f, 60f))))
        compose.setContent {
            CZBTheme { ebene.Zeichnen(punkte, Modifier.size(600.dp, 210.dp)) }
        }
        compose.onNodeWithText("Frachter bauen").assertIsDisplayed()
        compose.onNodeWithText("Frachter einsetzen").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(hafen, bau.von)
            assertTrue(bau.auftraege.isEmpty())
        }
    }

    @Test fun kostenUndAuswahlBleibenVomBauortGetrennt() {
        val ecke = KartenEcke(0, 0)
        val ziel = KartenOrt.Ecke(ecke)
        val bau = Bauzustand().apply { oeffnen(); tippen(ziel) }
        val optionen = listOf(SpielKartenWerkzeug.HAFEN, SpielKartenWerkzeug.BAHNHOF).map { art ->
            val ereignis = SpielEreignis.EckGebaeudeGebaut(SpielerId("A"), ecke, EckGebaeudeTyp.valueOf(art.name))
            Bauoption(art, GeplanterBauauftrag(art, mapOf(Rohstoff.BRETTER to 3), ziel, ereignis))
        }
        val ebene = BauEbene(bau, BauortPruefung(Bauauswahl(optionen), emptySet()), true, PaddingValues())
        val anker = Offset(60f, 60f)
        val punkte = mutableStateOf<Baupunkte>(mapOf(ziel to listOf(anker)))
        val breit = mutableStateOf(true)
        compose.setContent {
            CZBTheme { ebene.Zeichnen(punkte, Modifier.size(if (breit.value) 800.dp else 380.dp, 420.dp)) }
        }
        val taste = compose.onNodeWithTag("bauoption:HAFEN")
        for (format in listOf(true, false)) {
            compose.runOnIdle { breit.value = format }
            val rahmen = taste.assertIsDisplayed().assertTextContains("3").fetchSemanticsNode().boundsInRoot
            assertFalse(rahmen.contains(anker))
            val gegenueber = compose.onNodeWithTag("bauoption:BAHNHOF").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertEquals(rahmen.center.y, gegenueber.center.y, 1f)
            assertTrue(rahmen.left > gegenueber.right)
        }
        taste.performClick()
        compose.runOnIdle { assertEquals(SpielKartenWerkzeug.HAFEN, bau.auftraege.single().werkzeug) }
    }
}
