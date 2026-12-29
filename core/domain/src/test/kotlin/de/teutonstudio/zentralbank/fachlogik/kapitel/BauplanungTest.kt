package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class BauplanungTest {
    private val a = SpielerId("A")
    private val b = SpielerId("B")
    private val ecke = KartenEcke(0,0)
    private val felder = angrenzendeFelder(ecke)
    private val hex = KartenHexagon(radius=6)
    private val welt = Spielkarte(id="test",name="Land",hexagon=hex,gitterringe=true,nahrungskette=true,
        gelaendefelder=hex.felder().filterNot { it==felder[1] }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val start = mapOf(NAHRUNG to 5,BRETTER to 4,ZIEGEL to 2,STAMM to 4,WOLLE to 2)
    private val markt = Bau(1,a,BAHNHOF,ecke=ecke,lager=start)
    private val basis = SpielZustand(spieler=listOf(Spieler(a,"Anna",rohstoffe=start),Spieler(b,"Bert")),
        karte=welt,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        kapitel=Kapitelstand(bauten=listOf(markt),nummer=2,reiche=mapOf(a to Reich(),b to Reich())))
    private val viehhof = Auftrag(BAU,bau=VIEHHOF,feld=felder[0])
    private val schreiner = Auftrag(BAU,bau=SCHREINER,feld=felder[3])
    private fun SpielZustand.tue(a: Auftrag): SpielZustand {
        val schritt = KapitelRegeln.schritt(this,auftrag(a))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }
    private fun SpielZustand.weiter() = tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
    private fun SpielZustand.laden() = Json.decodeFromString(SpielZustand.serializer(),Json.encodeToString(SpielZustand.serializer(),this))

    @Test fun fairnessZaehltNurAktiveNeubautenUndVerfaelltNachDreiEigenenZuegen() {
        val z = basis.copy(kapitel=basis.kapitel!!.copy(fairnessModus=true),rundenzähler=1)
        fun SpielZustand.expansion() = kapitel!!.reiche.getValue(a).expansion
        assertEquals(Expansion(),basis.tue(viehhof).expansion())
        val pause = z.tue(viehhof).tue(Auftrag(BAU_PAUSIEREN,0)).laden()
        assertEquals(Expansion(),pause.expansion())
        val gebaut = pause.tue(Auftrag(BAU_FORTSETZEN,0)).tue(schreiner).laden()
        assertEquals(Expansion(2),gebaut.expansion())
        assertEquals(Expansion(),gebaut.kapitelsicht(b).expansion())
        val danach = gebaut.weiter().laden()
        assertTrue(danach.kapitel!!.fairnessModus)
        assertEquals(Expansion(0,2),danach.expansion())
        assertEquals(Expansion(0,0,2),danach.weiter().expansion())
        assertEquals(Expansion(),danach.weiter().weiter().expansion())
    }

    @Test fun bahnhofErstNachBestaetigtemUmbauMarktBleibtFrei() {
        val bau=Auftrag(BAU,bau=BAHNHOF,ecke=KartenEcke(8,0))
        assertFalse(basis.tue(bau).kapitel!!.bau(2).modern)
        val lager=mapOf(BRETTER to 5,ZIEGEL to 4,STAHL to 3)
        val k=basis.kapitel!!.copy(standard=Standard.GOLDSTANDARD,bauten=listOf(markt.copy(lager=lager)))
        val z=basis.copy(kapitel=k)
        assertThrows(IllegalArgumentException::class.java) { z.tue(bau) }
        val wahl=z.tue(Auftrag(WAEHLEN,1))
        assertThrows(IllegalArgumentException::class.java) { wahl.tue(bau) }
        val neu=wahl.tue(Auftrag(BESTAETIGEN)).tue(bau).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.LKW))
        assertTrue(neu.kapitel!!.bau(2).modern)
        assertEquals(1,neu.kapitel!!.reiche.getValue(a).frei[Fahrzeug.LKW])
        assertTrue(KapitelRegeln.anwenden(z,KapitelGebucht(a,1,bau)).kapitel!!.bau(2).modern)
    }

    @Test fun oelanlagenBrauchenGenauFuenfStahl() {
        val feld = felder[0]
        val karte = welt.copy(vorkommen = listOf(RohstoffVorkommen(feld, VorkommensArt.ROHOEL)))
        for (standard in listOf(Standard.GOLDSTANDARD, Standard.FIAT)) {
            fun mitStahl(menge: Int): SpielZustand {
                val ort = markt.copy(modern = true, lager = start + (STAHL to menge))
                return basis.copy(karte = karte, kapitel = basis.kapitel!!.copy(standard = standard, bauten = listOf(ort)))
            }
            for (typ in listOf(BOHRTURM, RAFFINERIE, SYNTHETIK_RAFFINERIE)) {
                val bau = Auftrag(BAU, bau = typ, feld = feld)
                assertThrows(Rohstoffmangel::class.java) { mitStahl(4).tue(bau) }
                assertEquals(start, mitStahl(5).tue(bau).kapitel!!.bau(1).lager.filterValues { it > 0 })
            }
        }
    }

    @Test fun historischeStandorteBauenKeinePanzer() {
        val panzer=Auftrag(EINHEIT,1,fahrzeug=Fahrzeug.PANZER)
        for (typ in listOf(BAHNHOF,GROSSBAHNHOF,HAFEN)) for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT)) {
            val alt=markt.copy(typ=typ,lager=Fahrzeug.PANZER.truppenkosten)
            val k=basis.kapitel!!.copy(standard=standard,bauten=listOf(alt))
            val z=basis.copy(kapitel=k)
            assertEquals(listOf(Fahrzeug.PYROMANE),k.truppentypenAm(alt))
            assertThrows(IllegalArgumentException::class.java) { z.tue(panzer) }
            val modern=z.copy(kapitel=k.copy(bauten=listOf(alt.copy(modern=true))))
            assertEquals(Fahrzeug.PANZER,modern.tue(panzer).kapitel!!.truppen.single().mittel)
            assertEquals(Fahrzeug.PANZER,KapitelRegeln.anwenden(z,KapitelGebucht(a,1,panzer)).kapitel!!.truppen.single().mittel)
        }
    }

    @Test fun freieFelderInFremdenRingenSindAuchBeiBotsUndUeberschneidungenGesperrt() {
        val ort = KartenEcke(6,0)
        val k = basis.kapitel!!
        val beide = welt.landNachPosition.keys.first { ecke.ring(it)==2 && ort.ring(it)==2 }
        for (typ in listOf(BAHNHOF,HAFEN,GROSSBAHNHOF,GROSSHAFEN,HAUPTBAHNHOF)) {
            val fremd = Bau(2,b,typ,ecke=ort,modern=typ==HAUPTBAHNHOF)
            val stand = k.copy(bauten=listOf(markt,fremd),nummer=3)
            val z = basis.copy(kapitel=stand,spieler=listOf(basis.spieler.first(),Spieler(b,"Bot",steuerung=SpielerSteuerung.BOT)))
            val belegt = stand.bauten.belegteBaufelder(a)
            for (feld in welt.landNachPosition.keys) {
                val geschuetzt = ort.ring(feld)<=fremd.radius
                assertEquals(geschuetzt,stand.ringsperre(a,feld)!=null)
                assertEquals(geschuetzt,feld in belegt)
            }
            assertNotNull(stand.ringsperre(b,beide))
            for (ring in 1..fremd.radius) {
                val feld = welt.landNachPosition.keys.first { ort.ring(it)==ring }
                val fehler = assertThrows(IllegalArgumentException::class.java) { z.tue(schreiner.copy(feld=feld)) }
                assertTrue(fehler.message.orEmpty().contains("Ertragsring"))
            }
            assertThrows(IllegalArgumentException::class.java) { z.tue(schreiner.copy(feld=beide)) }
            val frei = welt.landNachPosition.keys.first { ort.ring(it)==fremd.radius+1 && ecke.ring(it)>2 }
            assertEquals(frei,z.tue(schreiner.copy(feld=frei)).kapitel!!.bau(3).feld)
        }
    }

    @Test fun fortsetzenPrueftDenAktuellenRingUndAlteBautenBleibenLadbar() {
        val ort = KartenEcke(6,0)
        val bau = schreiner.copy(feld=angrenzendeFelder(ort).first())
        val pause = basis.tue(bau).tue(Auftrag(BAU_PAUSIEREN,0))
        val k = pause.kapitel!!
        val neu = pause.copy(kapitel=k.copy(bauten=k.bauten+Bau(3,b,BAHNHOF,ecke=ort),nummer=4)).laden()
        assertThrows(IllegalArgumentException::class.java) { neu.tue(Auftrag(BAU_FORTSETZEN,0)) }
        val alt = KapitelGebucht(a,1,bau,planbarerBau=true)
        assertEquals(bau.feld,KapitelRegeln.anwenden(neu,alt).kapitel!!.bau(4).feld)
        assertThrows(IllegalArgumentException::class.java) { KapitelRegeln.anwenden(neu,alt.copy(ringschutz=true)) }
    }

    @Test fun stegZiehtEinmalAnDerKuesteUmUndBehaeltSeineFahrten() {
        val kueste=welt.copy(gelaendefelder=hex.felder().filter { it.zeile>=0 }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val links=KartenEcke(-8,0)
        val rechts=KartenEcke(8,0)
        val ziel=KartenEcke(2,0)
        val steg=markt.copy(typ=HAFEN)
        val fahrten=listOf(
            Fahrt(2,1,Fahrzeug.SEGELBOOT,requireNotNull(kueste.kuerzesterWasserweg(links,ecke)),1),
            Fahrt(1,3,Fahrzeug.SEGELBOOT,requireNotNull(kueste.kuerzesterWasserweg(ecke,rechts)),2),
            Fahrt(1,3,Fahrzeug.KUTSCHE,fahrzeugNr=1),
        )
        val z=basis.copy(karte=kueste,kapitel=basis.kapitel!!.copy(
            bauten=listOf(steg,Bau(2,a,HAFEN,ecke=links),Bau(3,a,HAFEN,ecke=rechts)),
            nummer=4,fahrten=fahrten,erinnerungen=fahrten))
        val umzug=Auftrag(UMZUG,1,ecke=ziel)
        val land=benachbarteEcken(ecke).first { !kueste.kueste(it) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(umzug.copy(ecke=land)) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(umzug.copy(ecke=KartenEcke(4,0))) }
        // Der schmale Landstreifen hat zwei Küsten, aber keinen Durchgang zwischen ihnen.
        val streifen=kueste.copy(gelaendefelder=kueste.gelaendefelder.filter { it.position.zeile==0 })
        val gegenkueste=KartenEcke(1,2)
        assertTrue(streifen.kueste(gegenkueste))
        assertNull(streifen.kuerzesterWasserweg(links,gegenkueste))
        val fehler=assertThrows(IllegalArgumentException::class.java) {
            z.copy(karte=streifen).tue(umzug.copy(ecke=gegenkueste))
        }
        assertTrue(fehler.message.orEmpty().contains("Seeweg"))
        val danach=z.tue(umzug)
        val k=danach.kapitel!!
        assertEquals(ziel,k.bau(1).ecke)
        assertEquals(4,k.bau(1).lager[NAHRUNG])
        assertEquals(listOf(
            fahrten[0].copy(weg=requireNotNull(kueste.kuerzesterWasserweg(links,ziel))),
            fahrten[1].copy(weg=requireNotNull(kueste.kuerzesterWasserweg(ziel,rechts))),
            fahrten[2]),k.fahrten)
        assertEquals(k.fahrten,k.erinnerungen)
        assertThrows(IllegalArgumentException::class.java) { danach.tue(umzug.copy(ecke=ecke)) }
    }

    @Test fun fremderGrossmarktSchuetztAuchRandEckenVorNeubauUndUmzug() {
        val fremd = Bau(2,b,GROSSBAHNHOF,ecke=KartenEcke(8,0))
        val k = basis.kapitel!!
        val z = basis.copy(kapitel=k.copy(bauten=k.bauten+fremd,nummer=3))
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(UMZUG,1,ecke=KartenEcke(2,0))) }
        val rand = KartenEcke(6,0)
        val weiter = z.copy(kapitel=k.copy(bauten=k.bauten+fremd.copy(ecke=KartenEcke(12,0)),nummer=3))
        val fehler = assertThrows(IllegalArgumentException::class.java) { weiter.tue(Auftrag(BAU,bau=BAHNHOF,ecke=rand)) }
        assertTrue(fehler.message.orEmpty().contains("Ertragsring"))
        assertEquals(KartenEcke(-2,0),z.tue(Auftrag(UMZUG,1,ecke=KartenEcke(-2,0))).kapitel!!.bau(1).ecke)
    }

    @Test fun neueSchienenUmgehenFremdeRingeUndLehnenZwischenpunkteDarinAb() {
        val spiel = bahnspiel()
        val k = spiel.kapitel!!
        val fremd = Bau(2,b,BAHNHOF,ecke=ecke)
        val z = spiel.copy(kapitel=k.copy(bauten=listOf(k.bau(1).copy(ecke=KartenEcke(-8,0)),fremd),nummer=3))
        val ziel = KartenEcke(8,0)
        val plan = z.schienenplan(1,ziel)
        assertTrue(plan.weg.size>8)
        assertTrue(plan.weg.all { kante -> listOf(kante.anfang,kante.ende).all { z.kapitel!!.ringsperre(a,ecke=it)==null } })
        assertEquals(plan.weg,z.tue(plan.auftrag).kapitel!!.offeneGleise.single().weg)
        assertThrows(IllegalArgumentException::class.java) { z.schienenplan(1,KartenEcke(-2,0)) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(plan.auftrag.copy(via=listOf(KartenEcke(2,0)))) }
    }

    @Test fun abrissBrauchtInJedemKapitelEineBestaetigungAuchNachPause() {
        for (standard in Standard.entries) {
            val betrieb = Bau(2,a,SCHREINER,feld=felder[3],modern=standard!=Standard.ROHSTOFF)
            val stand = basis.copy(kapitel=basis.kapitel!!.copy(standard=standard,bauten=listOf(markt,betrieb),nummer=3))
            val abriss = Auftrag(ABRISS,betrieb.id,bau=betrieb.typ)
            assertThrows(IllegalArgumentException::class.java) { stand.tue(abriss) }
            val danach = stand.tue(abriss.copy(bestaetigt=true)).laden()
            assertEquals(listOf(markt),danach.kapitel!!.bauten)
            assertEquals(ABRISS,danach.kapitel!!.reiche.getValue(a).zugbuch.single().vorgang)
            val pause = danach.tue(Auftrag(BAU_PAUSIEREN,0))
            assertEquals(betrieb,pause.kapitel!!.bau(betrieb.id))
            assertThrows(IllegalArgumentException::class.java) { pause.tue(Auftrag(BAU_FORTSETZEN,0)) }
            assertEquals(listOf(markt),pause.tue(Auftrag(BAU_FORTSETZEN,0,bestaetigt=true)).kapitel!!.bauten)
        }
    }

    @Test fun startabrissGibtNurDasGewaehlteGebaeudeZurueck() {
        val z = de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel(42)
        val ich = requireNotNull(z.aktiverSpieler)
        val platz = z.startvorschlag()!!
        var spiel = z.tue(Auftrag(BAU,ecke=platz.ecke,bau=BAHNHOF))
        for ((typ,feld) in platz.felder.entries.take(2)) spiel=spiel.tue(Auftrag(BAU,bau=typ,feld=feld))
        val bauten = spiel.kapitel!!.von(ich)
        assertThrows(IllegalArgumentException::class.java) { spiel.tue(Auftrag(ABRISS,bauten.first().id,bestaetigt=true)) }
        val ziel = bauten[1]
        val neu = spiel.tue(Auftrag(ABRISS,ziel.id,bestaetigt=true))
        assertEquals(bauten-ziel,neu.kapitel!!.von(ich))
        assertEquals(1,neu.rundeNullRestbestand!!.getValue(ich)[ziel.typ])
        assertTrue(neu.kapitel!!.reiche.getValue(ich).zugbuch.isEmpty())
        assertNotNull(neu.startvorschlag())
    }

    @Test fun gleicherZugStreichtNurDenNeubauUndGibtSeineKostenFrei() {
        val z = basis.tue(viehhof).tue(schreiner).laden()
        val abriss = Auftrag(ABRISS,2,bestaetigt=true)
        assertThrows(IllegalArgumentException::class.java) { z.tue(abriss.copy(bestaetigt=false)) }
        val neu = z.tue(abriss).laden()
        assertEquals(neu.kapitelsicht(a),z.kapitelsicht(a).tue(abriss))
        val k = neu.kapitel!!
        assertEquals(listOf(1,3), k.bauten.map { it.id })
        val reich = k.reiche.getValue(a)
        assertEquals(listOf(schreiner), reich.zugbuch)
        assertTrue(reich.pausierteBauten.isEmpty())
        assertEquals(holzbau,reich.bauaufwand)
        assertEquals(basis.tue(schreiner).spieler,neu.spieler)
        assertEquals(start,neu.tue(Auftrag(ABRISS,3,bestaetigt=true)).spieler.first().rohstoffe)
        assertEquals(4,neu.tue(viehhof).kapitel!!.bauten.last().id)
        // Alte Abrissereignisse ergeben beim Laden weiterhin die alte Buchung.
        val alt = KapitelRegeln.anwenden(z,KapitelGebucht(a,1,abriss,planbarerBau=true))
        assertEquals(ABRISS,alt.kapitel!!.reiche.getValue(a).zugbuch.last().vorgang)
    }

    @Test fun fortgesetzterNeubauLaesstSichMitNeuerNummerZuruecknehmen() {
        val z = basis.tue(viehhof).tue(Auftrag(BAU_PAUSIEREN,0)).tue(schreiner)
            .tue(Auftrag(BAU_FORTSETZEN,0)).laden()
        val neu = z.tue(Auftrag(ABRISS,4,bestaetigt=true))
        assertEquals(listOf(1,3),neu.kapitel!!.bauten.map { it.id })
        assertEquals(listOf(schreiner),neu.kapitel!!.reiche.getValue(a).zugbuch)
        assertEquals(basis.tue(schreiner).spieler,neu.spieler)
    }

    @Test fun ruecknahmeLoestBindungenOhneDenAnderenPlanZuStreichen() {
        val z = basis.tue(schreiner).tue(viehhof).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE))
        val abriss = Auftrag(ABRISS,2,bestaetigt=true)
        val neu = z.tue(abriss)
        assertTrue(neu.kapitel!!.reiche.getValue(a).vorgemerkt.isEmpty())
        assertEquals(1,neu.spieler.first().rohstoffe[BRETTER])
        val knapp = z.tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE))
        assertThrows(IllegalArgumentException::class.java) { knapp.tue(abriss) }
        val spaeter = basis.tue(viehhof).weiter().tue(abriss)
        assertEquals(ABRISS,spaeter.kapitel!!.reiche.getValue(a).zugbuch.single().vorgang)
    }

    @Test fun modernerStandortGibtBaustoffeZurueckUndLaesstOffenesGleisBestehen() {
        val welt = bahnspiel()
        val ziel = KartenEcke(8,0)
        val vorher = welt.tue(welt.schienenplan(1,ziel).auftrag)
        val gebaut = vorher.tue(Auftrag(BAU,bau=BAHNHOF,ecke=ziel))
        val neu = gebaut.tue(Auftrag(ABRISS,2,bestaetigt=true))
        assertEquals(vorher.spieler,neu.spieler)
        assertEquals(vorher.auslandskonto,neu.auslandskonto)
        assertEquals(vorher.kapitel!!.offeneGleise,neu.kapitel!!.offeneGleise)
        assertEquals(vorher.kapitel!!.reiche,neu.kapitel!!.reiche)
    }

    private fun bahnspiel(): SpielZustand {
        val lager = mapOf(BRETTER to 20,STAHL to 20,NAHRUNG to 6,KOHLE to 5,ZIEGEL to 8)
        return basis.copy(spieler=basis.spieler.map { if(it.id==a) it.copy(rohstoffe=lager) else it },
            kapitel=basis.kapitel!!.copy(standard=Standard.GOLDSTANDARD,
                bauten=listOf(markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=lager))))
    }

    @Test fun freiesGleisErstNachBestaetigungMitPauseUndSpaeteremAnschluss() {
        val z = bahnspiel()
        val ziel = KartenEcke(8,0)
        val plan = z.schienenplan(1,ziel)
        assertEquals(4,plan.neu)
        assertTrue(z.kapitel!!.schienen().isEmpty())
        assertTrue(z.kapitel!!.reiche.getValue(a).zugbuch.isEmpty())
        val gebaut = z.tue(plan.auftrag).laden()
        val k = gebaut.kapitel!!
        assertEquals(plan.weg,k.offeneGleise.single().weg)
        assertEquals(listOf(plan.auftrag),k.reiche.getValue(a).zugbuch)
        assertEquals(16,k.bau(1).lager[STAHL])
        assertEquals(16,k.bau(1).lager[BRETTER])
        assertTrue(k.fahrten.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { gebaut.schienenplan(1,ziel) }
        assertEquals(1,gebaut.schienenplan(1,KartenEcke(10,0)).neu)
        val pause = gebaut.tue(Auftrag(BAU_PAUSIEREN,0))
        assertTrue(pause.kapitel!!.schienen().isEmpty())
        assertEquals(20,pause.kapitel!!.bau(1).lager[STAHL])
        val weiter = pause.tue(Auftrag(BAU_FORTSETZEN,0))
        val anschluss = weiter.tue(Auftrag(BAU,bau=BAHNHOF,ecke=ziel)).kapitel!!
        assertTrue(anschluss.offeneGleise.isEmpty())
        assertTrue(anschluss.bau(2).schiene)
        assertEquals(Fahrt(1,2,Fahrzeug.BAHN,plan.weg),anschluss.fahrten.single())
    }

    @Test fun pfadabrissEntferntNurDieAusgewaehlteVerbindungUndLaesstGeteilteGleiseLiegen() {
        val z = bahnspiel()
        val kurz = z.tue(z.schienenplan(1,KartenEcke(4,0)).auftrag)
        val lang = kurz.tue(kurz.schienenplan(1,KartenEcke(8,0)).auftrag)
        val k = lang.kapitel!!
        val pfad = k.offeneGleise.last()
        assertEquals(2,k.entfallendeAbschnitte(pfad))
        val abriss = Auftrag(ABRISS,pfad.von,schienenpfad=pfad)
        assertThrows(IllegalArgumentException::class.java) { lang.tue(abriss) }
        val bestaetigt = abriss.copy(bestaetigt=true)
        val neu = lang.tue(bestaetigt).laden()
        assertEquals(k.bauten,neu.kapitel!!.bauten)
        assertEquals(k.offeneGleise.take(1),neu.kapitel!!.offeneGleise)
        assertEquals(kurz.kapitel!!.schienen(),neu.kapitel!!.schienen())
        assertEquals(bestaetigt,neu.kapitel!!.reiche.getValue(a).zugbuch.last())
        assertThrows(IllegalArgumentException::class.java) { neu.tue(bestaetigt) }
        val pause = neu.tue(Auftrag(BAU_PAUSIEREN,2))
        assertEquals(k.schienen(),pause.kapitel!!.schienen())
        val fort = pause.tue(Auftrag(BAU_FORTSETZEN,0,bestaetigt=true))
        assertEquals(neu.kapitel!!.schienen(),fort.kapitel!!.schienen())
    }

    @Test fun pfadabrissTrenntDieStandorteUndEntferntKeineGebaeude() {
        val z = bahnspiel()
        val k = z.kapitel!!
        val ziel = Bau(2,a,BAHNHOF,ecke=KartenEcke(8,0))
        val mitZiel = z.copy(kapitel=k.copy(bauten=k.bauten+ziel,nummer=3))
        val verbunden = mitZiel.tue(mitZiel.schienenplan(1,ziel.ecke!!).auftrag)
        val pfad = verbunden.kapitel!!.schienenpfade().single()
        val abriss = Auftrag(ABRISS,pfad.von,schienenpfad=pfad,bestaetigt=true)
        val getrennt = verbunden.tue(abriss).kapitel!!
        assertEquals(2,getrennt.bauten.size)
        assertFalse(getrennt.bau(2).schiene)
        assertTrue(getrennt.fahrten.isEmpty())
        val fremd = verbunden.copy(aktiverSpieler=b,zugStatus=ZugStatus(1,b,ZugPhase.Zug))
        assertThrows(IllegalArgumentException::class.java) { fremd.tue(abriss) }
    }

    @Test fun hafenIstSchienenstartUndZielAberFremdeStandorteSindGesperrt() {
        val z = bahnspiel()
        val hafen = Bau(2,a,HAFEN,ecke=KartenEcke(8,0),modern=true,lager=mapOf(BRETTER to 8,STAHL to 8))
        val k = z.kapitel!!
        val meer = KartenFeld(0,4,DreieckHaelfte.UNTEN)
        val kueste = welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position==meer })
        val spiel = z.copy(karte=kueste,kapitel=k.copy(bauten=k.bauten+hafen,nummer=3))
        val plan = spiel.schienenplan(2,ecke,listOf(KartenEcke(5,2)))
        assertEquals(1,plan.auftrag.ziel)
        assertEquals(5,plan.neu)
        assertEquals(plan.weg,spiel.tue(plan.auftrag).kapitel!!.fahrten.single().weg)
        assertTrue(spiel.tue(spiel.schienenplan(1,hafen.ecke!!).auftrag).kapitel!!.bau(2).schiene)
        val fremd = spiel.copy(kapitel=k.copy(bauten=k.bauten+hafen.copy(besitzer=b)))
        assertThrows(IllegalArgumentException::class.java) { fremd.schienenplan(1,hafen.ecke!!) }
        assertThrows(IllegalArgumentException::class.java) { fremd.tue(Auftrag(SCHIENEN,1,ecke=hafen.ecke)) }
        assertThrows(IllegalArgumentException::class.java) { spiel.schienenplan(1,KartenEcke(50,0)) }
        assertThrows(IllegalArgumentException::class.java) { basis.schienenplan(1,KartenEcke(4,0)) }
    }

    @Test fun neuesGebaeudeOhneEinsatzWartetDerSchreinerVerarbeitetSofort() {
        val z = basis.tue(viehhof).tue(schreiner)
        val plan = z.kapitelZugplan()
        assertNull(plan.rezepte[2])
        assertEquals(2,plan.rezepte.getValue(3).size)
        assertEquals(4,plan.bestand[BRETTER])
        assertFalse(FLEISCH in z.planbarerVorrat(setOf(FLEISCH)).filterValues { it>0 })
        val neu = z.weiter()
        assertEquals(plan.bestand,neu.spieler.first().rohstoffe)
        assertEquals(2,neu.kapitelZugplan().bestand[FLEISCH])
        val alt = KapitelRegeln.anwenden(basis,KapitelGebucht(a,1,viehhof))
        assertEquals(2,alt.kapitelZugplan().bestand[FLEISCH])
        assertEquals(setOf(VIEHHOF,ANGLER,ACKERBAU,FOERSTER,LEHMINE,GOLDMINE,EISENMINE,KOHLEMINE,BOHRTURM),
            BauteilTyp.entries.filter { it.ertragAbFolgerunde }.toSet())
    }

    @Test fun fischerVerbrauchtErstInDerFolgerundeWolle() {
        val feld = felder.first { welt.istFischerstandort(it) }
        val z = basis.tue(Auftrag(BAU,bau=ANGLER,feld=feld))
        assertEquals(2,z.kapitelZugplan().bestand[WOLLE])
        assertEquals(0,z.kapitel!!.laufzahl(z.kapitel!!.bau(2)))
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(VERARBEITEN,2)) }
        val neu = z.weiter()
        assertNull(neu.spieler.first().rohstoffe[FISCH])
        assertEquals(2,neu.tue(Auftrag(VERARBEITEN,2)).tue(Auftrag(VERARBEITEN,2)).kapitelZugplan().bestand[FISCH])
    }

    @Test fun pauseErhaeltAnderePlaeneUndUeberstehtSpeichernUndMehrereRunden() {
        val z = basis.tue(viehhof).tue(schreiner).tue(Auftrag(AUTO_AUS,3)).laden()
        val pause = z.tue(Auftrag(BAU_PAUSIEREN,0))
        assertEquals(pause.kapitelsicht(a),z.kapitelsicht(a).tue(Auftrag(BAU_PAUSIEREN,0)))
        val k = pause.kapitel!!
        assertEquals(listOf(1,3),k.bauten.map { it.id })
        assertEquals(holzbau,k.reiche.getValue(a).bauaufwand)
        assertEquals(2,pause.spieler.first().rohstoffe[BRETTER])
        assertTrue(pause.kapitelZugplan().rezepte.isEmpty())
        assertNull(pause.kapitelsicht(b).kapitel!!.bauverlauf)
        assertTrue(pause.kapitelsicht(b).kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty())
        val neu = pause.weiter().laden().weiter()
        assertNull(neu.kapitel!!.bauverlauf)
        assertEquals(listOf(viehhof.copy(id=2)),neu.kapitel!!.reiche.getValue(a).pausierteBauten)
        assertFalse(neu.kapitel!!.bauten.any { it.typ==VIEHHOF })
        val gebaut = neu.tue(Auftrag(BAU_FORTSETZEN,0))
        assertTrue(gebaut.kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty())
        assertTrue(gebaut.kapitel!!.bau(4).imBau)
        assertThrows(IllegalArgumentException::class.java) { gebaut.tue(Auftrag(BAU_FORTSETZEN,0)) }
        assertTrue(neu.tue(Auftrag(BAU_STREICHEN,0)).kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty())
    }

    @Test fun pauseGibtErtraegeFreiUndAbhaengigeAuftraegeBleibenGeschuetzt() {
        val z = basis.tue(schreiner).tue(viehhof).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE))
        assertEquals(1,z.kapitel!!.reiche.getValue(a).vorgemerkt.single().menge)
        // Ohne Schreiner reichen die eingesparten zwei Bretter für eine, aber nicht für drei Kutschen.
        val knapp = z.tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE))
        assertThrows(IllegalArgumentException::class.java) { knapp.tue(Auftrag(BAU_PAUSIEREN,0)) }
        val pause = z.tue(Auftrag(BAU_PAUSIEREN,2))
        assertTrue(pause.kapitel!!.reiche.getValue(a).vorgemerkt.isEmpty())
        assertEquals(3,pause.kapitel!!.reiche.getValue(a).frei[Fahrzeug.KUTSCHE])
        assertEquals(z.kapitelZugplan(),pause.tue(Auftrag(BAU_FORTSETZEN,0)).kapitelZugplan())
        val belegt = pause.tue(Auftrag(BAU_PAUSIEREN,1)).tue(viehhof)
        assertThrows(IllegalArgumentException::class.java) { belegt.tue(Auftrag(BAU_FORTSETZEN,1)) }
    }

    @Test fun kutschenfahrtBeendenTrenntNurDieGewaehlteStreckeUndGibtDasFahrzeugEinmalFrei() {
        val steg = Bau(2,a,HAFEN,ecke=KartenEcke(6,0))
        val hof = Bau(3,a,VIEHHOF,feld=welt.landNachPosition.keys.first { ecke.ring(it) in 4..6 && steg.ecke!!.ring(it)>2 })
        val k = basis.kapitel!!.copy(bauten=listOf(markt,steg,hof),nummer=4)
        val z = basis.copy(kapitel=k).tue(Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE))
            .tue(Auftrag(VERBINDEN,1,3,fahrzeug=Fahrzeug.KUTSCHE)).weiter().laden()
        val trennen = Auftrag(KUTSCHENFAHRT_BEENDEN,2,1)
        val neu = z.tue(trennen)
        val stand = neu.kapitel!!
        assertEquals(2,stand.reiche.getValue(a).frei[Fahrzeug.KUTSCHE])
        assertEquals(listOf(Fahrt(1,3,Fahrzeug.KUTSCHE)),stand.fahrten)
        assertEquals(stand.fahrten,stand.erinnerungen)
        assertFalse(2 in stand.netz(stand.bau(1)))
        assertThrows(IllegalArgumentException::class.java) { neu.tue(trennen) }
        val pause = neu.tue(Auftrag(BAU_PAUSIEREN)).laden()
        assertEquals(z.kapitel!!.fahrten,pause.kapitel!!.fahrten)
        assertEquals(1,pause.kapitel.reiche.getValue(a).frei[Fahrzeug.KUTSCHE])
        val frei = pause.tue(Auftrag(BAU_FORTSETZEN)).tue(Auftrag(KUTSCHENFAHRT_BEENDEN,1,3))
        assertNull(frei.kapitel!!.zugang(hof))
        assertEquals(3,frei.kapitel.reiche.getValue(a).frei[Fahrzeug.KUTSCHE])
        val erneut = frei.tue(Auftrag(VERBINDEN,2,1,fahrzeug=Fahrzeug.KUTSCHE))
        assertEquals(2,erneut.kapitel!!.reiche.getValue(a).frei[Fahrzeug.KUTSCHE])
    }

    @Test fun dieGewaehlteKutscheBehaeltIhreNummerAuchWennEineAndereFahrtEndet() {
        val links = Bau(2,a,HAFEN,ecke=KartenEcke(-6,0))
        val rechts = Bau(3,a,HAFEN,ecke=KartenEcke(6,0))
        val k = basis.kapitel!!.copy(bauten=listOf(markt,links,rechts),nummer=4)
        val fahren = Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE,fahrzeugNr=3)
        val start = basis.copy(kapitel=k)
        assertThrows(IllegalArgumentException::class.java) { start.tue(fahren.copy(fahrzeugNr=4)) }
        val erste = start.tue(fahren)
        assertThrows(IllegalArgumentException::class.java) { erste.tue(fahren.copy(ziel=3)) }
        val zweite = erste.tue(fahren.copy(ziel=3,fahrzeugNr=1)).laden()
        val frei = zweite.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,3,1)).kapitel!!
        assertEquals(listOf(null,null,Fahrt(1,2,Fahrzeug.KUTSCHE,fahrzeugNr=3)),
            frei.fahrzeugplaetze(a,Fahrzeug.KUTSCHE))
    }

    @Test fun windmuehleUndBaeckerBuchenGanzeLaeufeWieImZugplan() {
        fun versuch(zutat: Rohstoff, menge: Int, erwartet: Map<Rohstoff,Int>) {
            val vorrat = mapOf(NAHRUNG to 1,STAMM to 1,zutat to menge)
            val bauten = listOf(markt.copy(lager=vorrat),Bau(2,a,WINDMUEHLE,feld=felder[0]),Bau(3,a,BAECKER,feld=felder[3]))
            val z = basis.copy(kapitel=basis.kapitel!!.copy(bauten=bauten,nummer=4),
                spieler=basis.spieler.map { if(it.id==a) it.copy(rohstoffe=vorrat) else it })
            assertEquals(erwartet,z.kapitelZugplan().bestand.filterValues { it>0 })
            assertEquals(erwartet,z.tue(Auftrag(ENDE)).laden().kapitel!!.bau(1).lager.filterValues { it>0 })
        }
        versuch(GETREIDE,1,mapOf(NAHRUNG to 3))
        versuch(MEHL,1,mapOf(MEHL to 1))
        versuch(MEHL,2,mapOf(NAHRUNG to 3))
    }

    @Test fun paralleleFahrtenWarnenEinmalUndLassenSichGetrenntBeenden() {
        val kueste = welt.copy(gelaendefelder=welt.gelaendefelder.filter { it.position.zeile>=0 })
        val stege = listOf(Bau(2,a,HAFEN,ecke=KartenEcke(4,0)),Bau(3,a,HAFEN,ecke=KartenEcke(-4,0)))
        val k = basis.kapitel!!.copy(bauten=listOf(markt)+stege,nummer=4)
        val gebaut = basis.copy(kapitel=k,karte=kueste).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.SEGELBOOT))
        val land = Auftrag(VERBINDEN,2,3,fahrzeug=Fahrzeug.KUTSCHE,fahrzeugNr=2)
        val see = Auftrag(VERBINDEN,3,2,fahrzeug=Fahrzeug.SEGELBOOT,fahrzeugNr=1)
        for ((erste,zweite) in listOf(land to see,see to land)) {
            val einzeln = gebaut.tue(erste)
            assertTrue(einzeln.kapitelZugplan().doppelverbindungen.isEmpty())
            val beide = einzeln.tue(zweite).laden()
            val plan = beide.kapitelZugplan()
            assertNull(plan.hinweis)
            assertEquals(listOf(Doppelverbindung(2,3,2,1)),plan.doppelverbindungen)
            assertEquals(2,beide.tue(Auftrag(ENDE)).kapitel!!.fahrten.size)
            assertThrows(IllegalArgumentException::class.java) { beide.tue(land.copy(id=3,ziel=2,fahrzeugNr=1)) }
            assertThrows(IllegalArgumentException::class.java) { beide.tue(see.copy(id=2,ziel=3,fahrzeugNr=null)) }
            val pause = beide.tue(Auftrag(BAU_PAUSIEREN,2)).laden()
            assertTrue(pause.kapitelZugplan().doppelverbindungen.isEmpty())
            assertEquals(plan.doppelverbindungen,pause.tue(Auftrag(BAU_FORTSETZEN)).kapitelZugplan().doppelverbindungen)
            val trennen = if(zweite==see) SEGELFAHRT_BEENDEN else KUTSCHENFAHRT_BEENDEN
            val frei = beide.tue(Auftrag(trennen,zweite.ziel,zweite.id)).laden()
            assertEquals(erste.fahrzeug,frei.kapitel!!.fahrten.single().mittel)
            assertTrue(frei.kapitelZugplan().doppelverbindungen.isEmpty())
        }
    }

    @Test fun zugplanBehaeltFahrzeugnummernNachDemUmstiegAufModerneFahrzeuge() {
        val stege = listOf(Bau(2,a,HAFEN,ecke=KartenEcke(4,0)),Bau(3,a,HAFEN,ecke=KartenEcke(-4,0)))
        val stand = basis.kapitel!!.copy(bauten=listOf(markt)+stege,nummer=4,standard=Standard.GOLDSTANDARD,
            reiche=mapOf(a to Reich(frei=emptyMap()),b to Reich()),
            fahrten=listOf(Fahrt(2,3,Fahrzeug.KUTSCHE,fahrzeugNr=3),Fahrt(2,3,Fahrzeug.SEGELBOOT,fahrzeugNr=2)))
        assertEquals(listOf(Doppelverbindung(2,3,3,2)),basis.copy(kapitel=stand).kapitelZugplan().doppelverbindungen)
    }

    @Test fun segelbootVerbindetWeitEntfernteStegeNurBeiDurchgehendemSeeweg() {
        val karte = KartenHexagon(radius=24)
        val kueste = welt.copy(hexagon=karte,gelaendefelder=karte.felder().filter { it.zeile>=0 }
            .map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val west = Bau(2,a,HAFEN,ecke=KartenEcke(-40,0))
        val ost = Bau(3,a,HAFEN,ecke=KartenEcke(40,0))
        val k = basis.kapitel!!.copy(bauten=listOf(markt,west,ost),nummer=4)
        val gebaut = basis.copy(kapitel=k,karte=kueste).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.SEGELBOOT))
        val fahrt = Auftrag(VERBINDEN,2,3,fahrzeug=Fahrzeug.SEGELBOOT,fahrzeugNr=1)
        val zuWeit = assertThrows(IllegalArgumentException::class.java) { gebaut.tue(fahrt.copy(fahrzeug=Fahrzeug.KUTSCHE)) }
        assertTrue(zuWeit.message.orEmpty().contains("Segelboot"))
        val stand = gebaut.tue(fahrt).laden().kapitel!!
        val weg = stand.fahrten.single().weg
        assertTrue(weg.size>=40)
        assertEquals(kueste.kuerzesterWasserweg(west.ecke!!,ost.ecke!!),weg)
        assertTrue(ost.id in stand.netz(west))
        val getrennt = kueste.copy(gelaendefelder=karte.felder().filter { feld ->
            feld.zeile>=0 || feld.ecken().any { it.x==0 }
        }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val keinWeg = assertThrows(IllegalArgumentException::class.java) { gebaut.copy(karte=getrennt).tue(fahrt) }
        assertTrue(keinWeg.message.orEmpty().contains("Seeweg"))
    }

    @Test fun segelbootBauenVerbindenUndVomGegenstegAusFreigeben() {
        val steg = Bau(2,a,HAFEN,ecke=KartenEcke(6,0))
        val ziel = Bau(3,a,HAFEN,ecke=KartenEcke(-6,0))
        val kueste = welt.copy(gelaendefelder=welt.gelaendefelder.filter { it.position.zeile>=0 })
        val k = basis.kapitel!!.copy(bauten=listOf(markt,steg,ziel),nummer=4)
        val gebaut = basis.copy(kapitel=k,karte=kueste).tue(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.SEGELBOOT))
        assertEquals(3,gebaut.spieler.first().rohstoffe[BRETTER])
        assertEquals(1,gebaut.spieler.first().rohstoffe[WOLLE])
        val fahren = Auftrag(VERBINDEN,2,3,fahrzeug=Fahrzeug.SEGELBOOT,fahrzeugNr=1)
        assertThrows(IllegalArgumentException::class.java) { gebaut.tue(fahren.copy(ziel=1)) }
        val verbunden = gebaut.tue(Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE)).tue(fahren).laden()
        val trennen = Auftrag(SEGELFAHRT_BEENDEN,3,2)
        val stand = verbunden.kapitel!!
        assertTrue(stand.fahrten.last().weg.isNotEmpty())
        assertEquals(0,stand.reiche.getValue(a).frei[Fahrzeug.SEGELBOOT])
        assertTrue(verbunden.auftrag(trennen.copy(id=2,ziel=3)) in KapitelRegeln.aktionen(verbunden,a))
        assertThrows(IllegalArgumentException::class.java) { verbunden.tue(trennen.copy(id=1)) }
        val frei = verbunden.tue(trennen).laden()
        val neu = frei.kapitel!!
        assertEquals(listOf(Fahrt(1,2,Fahrzeug.KUTSCHE)),neu.fahrten)
        assertEquals(neu.fahrten,neu.erinnerungen)
        assertEquals(1,neu.reiche.getValue(a).frei[Fahrzeug.SEGELBOOT])
        assertEquals(2,neu.reiche.getValue(a).frei[Fahrzeug.KUTSCHE])
        assertThrows(IllegalArgumentException::class.java) { frei.tue(trennen) }
        val pause = frei.tue(Auftrag(BAU_PAUSIEREN,3)).laden()
        assertEquals(stand.fahrten,pause.kapitel!!.fahrten)
        assertEquals(stand.fahrten,pause.tue(Auftrag(BAU_FORTSETZEN)).tue(fahren).kapitel!!.fahrten)
    }

    @Test fun wederFremdeFahrtenNochSegelbooteGebenEineKutscheFrei() {
        val steg = Bau(2,a,HAFEN,ecke=KartenEcke(6,0))
        val hafen = Bau(3,a,HAFEN,ecke=KartenEcke(-6,0))
        val fremd = listOf(markt.copy(id=4,besitzer=b),steg.copy(id=5,besitzer=b))
        val k = basis.kapitel!!.copy(bauten=listOf(markt,steg,hafen)+fremd,nummer=6,
            fahrten=listOf(Fahrt(2,3,Fahrzeug.SEGELBOOT),Fahrt(4,5,Fahrzeug.KUTSCHE)))
        val z = basis.copy(kapitel=k)
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,2,3)) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,4,5)) }
    }

    @Test fun verplanteErtraegeSchuetzenDenAnschluss() {
        val feld = welt.landNachPosition.keys.first { ecke.ring(it) in 3..6 }
        val kauf = Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)
        val z = basis.tue(schreiner.copy(feld=feld)).tue(Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE))
            .tue(kauf).tue(kauf).tue(kauf)
        val fehler = assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,1,2)) }
        assertTrue(fehler.message.orEmpty().contains("bereits verplant"))
        assertEquals(1,z.kapitel!!.fahrten.size)
    }

    @Test fun ruecknahmeEntferntNurDieZumNeubauGehoerendePausierteFahrt() {
        val feld = welt.landNachPosition.keys.first { ecke.ring(it) in 3..6 }
        val z = basis.tue(viehhof).tue(Auftrag(BAU_PAUSIEREN,0)).tue(schreiner.copy(feld=feld))
            .tue(Auftrag(VERBINDEN,1,3,fahrzeug=Fahrzeug.KUTSCHE)).tue(Auftrag(AUTO_AUS,3))
        val abriss = Auftrag(ABRISS,3,bestaetigt=true)
        assertThrows(IllegalArgumentException::class.java) { z.tue(abriss) }
        val neu = z.tue(Auftrag(BAU_PAUSIEREN,1)).tue(abriss).laden()
        val reich = neu.kapitel!!.reiche.getValue(a)
        assertEquals(listOf(viehhof.copy(id=2)),reich.pausierteBauten)
        assertTrue(reich.zugbuch.isEmpty())
        assertTrue(reich.manuell.isEmpty())
        assertEquals(start,neu.spieler.first().rohstoffe)
    }

    @Test fun folgeauftragPausiertNurWennDieVerbindungWiederMoeglichWird() {
        val feld = welt.landNachPosition.keys.first { ecke.ring(it) in 3..6 }
        val fahrt=Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE)
        val z=basis.tue(schreiner.copy(feld=feld)).tue(fahrt).tue(Auftrag(AUTO_AUS,2)).laden()
        val pause=z.planvorschau(PLAN_PAUSIEREN,0)
        assertEquals(listOf(Planfolge(fahrt,true),Planfolge(Auftrag(AUTO_AUS,2),false)),pause.folgen)
        assertEquals(pause,z.kapitelsicht(a).planvorschau(PLAN_PAUSIEREN,0))
        assertThrows(IllegalArgumentException::class.java) { z.tue(pause.befehl.copy(bestaetigt=false)) }
        val pausiert=z.tue(pause.befehl).laden()
        val pausen=pausiert.kapitel!!.reiche.getValue(a).pausierteBauten
        assertEquals(listOf(BAU,VERBINDEN),pausen.map { it.vorgang })
        val streichen=pausiert.planvorschau(PLAN_STREICHEN,0)
        assertEquals(listOf(Planfolge(fahrt,false)),streichen.folgen)
        assertTrue(pausiert.tue(streichen.befehl).kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty())
        val neu=pausiert.tue(Auftrag(BAU_FORTSETZEN)).tue(Auftrag(BAU_FORTSETZEN))
        assertEquals(3,neu.kapitel!!.fahrten.single().nach)
        val fort=pausiert.baufortsetzung(0)
        assertEquals(listOf(0,1),fort.reihenfolge)
        assertEquals(fort,pausiert.kapitelsicht(a).baufortsetzung(0))
        assertTrue(pausiert.kapitelsicht(b).kapitel!!.reiche.getValue(a).pausengruppen.isEmpty())
        val alle=requireNotNull(fort.gemeinsam)
        assertThrows(IllegalArgumentException::class.java) { pausiert.tue(alle.copy(bestaetigt=false)) }
        assertEquals(neu,pausiert.tue(alle))
        assertEquals(neu,pausiert.tue(requireNotNull(pausiert.baufortsetzung(1).gemeinsam)))
        assertTrue(neu.kapitel!!.reiche.getValue(a).manuell.isEmpty())
        val spaeter=pausiert.weiter().laden()
        assertThrows(IllegalArgumentException::class.java) { spaeter.tue(alle) }
        val wieder=spaeter.tue(requireNotNull(spaeter.baufortsetzung(0).gemeinsam)).laden()
        assertEquals(feld,wieder.kapitel!!.bau(wieder.kapitel!!.fahrten.single().nach).feld)
        assertTrue(wieder.kapitel!!.reiche.getValue(a).pausengruppen.isEmpty())
        val entfernen=z.planvorschau(PLAN_ENTFERNEN,0)
        assertTrue(entfernen.folgen.none { it.pausieren })
        val frei=z.tue(entfernen.befehl)
        assertTrue(frei.kapitel!!.reiche.getValue(a).pausierteBauten.isEmpty())
        assertEquals(start,frei.spieler.first().rohstoffe)
    }

    @Test fun ruecknahmeDrehtKeineSpaeterePauseUmUndStreichtKeinenAnderenLauf() {
        val gebaeude=basis.tue(schreiner)
        val pause=Auftrag(PAUSE,2)
        val werk=gebaeude.tue(pause).tue(pause)
        val v=werk.planvorschau(PLAN_ENTFERNEN,1)
        assertEquals(listOf(Planfolge(pause,false)),v.folgen)
        assertFalse(werk.tue(v.befehl).kapitel!!.bau(2).pausiert)
        val lauf=Auftrag(VERARBEITEN,2)
        val zurueck=Auftrag(LAUF_ZURUECK,2)
        val z=gebaeude.tue(lauf).tue(lauf).tue(zurueck)
        assertTrue(z.planvorschau(PLAN_ENTFERNEN,1).folgen.isEmpty())
        val loeschen=z.planvorschau(PLAN_ENTFERNEN,2)
        assertEquals(listOf(Planfolge(zurueck,false)),loeschen.folgen)
        val neu=z.tue(loeschen.befehl)
        assertEquals(1,neu.kapitel!!.reiche.getValue(a).manuell.getValue(2).size)
    }

    @Test fun fehlendeBretterPausierenNurDenLetztenKauf() {
        val kauf=Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)
        val z=basis.tue(schreiner).tue(viehhof).tue(kauf).tue(kauf).tue(kauf)
        val v=z.planvorschau(PLAN_ENTFERNEN,0)
        assertEquals(listOf(Planfolge(kauf,true)),v.folgen)
        val neu=z.tue(v.befehl).laden()
        val r=neu.kapitel!!.reiche.getValue(a)
        assertEquals(listOf(kauf),r.pausierteBauten)
        assertEquals(listOf(viehhof,kauf,kauf),r.zugbuch)
    }

    @Test fun mitpausierterKaufBleibtVonIdentischenEinzelplaenenGetrennt() {
        val kauf=Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)
        val einzeln=basis.tue(kauf).tue(Auftrag(BAU_PAUSIEREN))
        val z=einzeln.tue(schreiner).tue(viehhof).tue(kauf).tue(kauf).tue(kauf)
        val knapp=z.tue(z.planvorschau(PLAN_PAUSIEREN,0).befehl).laden()
        // Die beiden aktiven Käufe haben zwischenzeitlich das Bauholz belegt.
        assertThrows(Rohstoffmangel::class.java) { knapp.tue(knapp.baufortsetzung(1).gemeinsam!!) }
        val pause=knapp.tue(knapp.planvorschau(PLAN_ENTFERNEN,0).befehl)
        assertNull(pause.baufortsetzung(0).gemeinsam)
        val gruppe=pause.baufortsetzung(1)
        assertEquals(listOf(1,2),gruppe.reihenfolge)
        val zusammen=pause.tue(requireNotNull(gruppe.gemeinsam))
        assertEquals(listOf(kauf),zusammen.kapitel!!.reiche.getValue(a).pausierteBauten)
        assertEquals(listOf(kauf,kauf,schreiner,kauf),zusammen.kapitel!!.reiche.getValue(a).zugbuch)
        val nurBau=pause.tue(gruppe.einzeln)
        assertNull(nurBau.baufortsetzung(1).gemeinsam)
        val gekuerzt=pause.tue(pause.planvorschau(PLAN_STREICHEN,0).befehl)
        assertEquals(listOf(0,1),gekuerzt.baufortsetzung(0).reihenfolge)
        assertThrows(IllegalArgumentException::class.java) { gekuerzt.tue(gruppe.gemeinsam!!) }
        val ohneKauf=gekuerzt.tue(gekuerzt.planvorschau(PLAN_STREICHEN,1).befehl)
        assertNull(ohneKauf.baufortsetzung(0).gemeinsam)
    }

    @Test fun keineTeilbuchungWennDieMitpausierteKutscheFehlt() {
        val feld=welt.landNachPosition.keys.first { ecke.ring(it) in 3..6 }
        val z=basis.tue(schreiner.copy(feld=feld)).tue(Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE))
        val pause=z.tue(z.planvorschau(PLAN_PAUSIEREN,0).befehl).weiter().laden()
        val k=pause.kapitel!!
        val r=k.reiche.getValue(a)
        val belegt=pause.copy(kapitel=k.copy(reiche=k.reiche+(a to r.copy(frei=emptyMap()))))
        val plan=belegt.baufortsetzung(0)
        assertThrows(IllegalArgumentException::class.java) { belegt.tue(plan.gemeinsam!!) }
        assertEquals(2,belegt.kapitel!!.reiche.getValue(a).pausierteBauten.size)
        assertEquals(1,belegt.kapitel!!.bauten.size)
        assertEquals(2,belegt.tue(plan.einzeln).kapitel!!.bauten.size)
    }

    @Test fun pausierteVerbindungFolgtDemFortgesetztenBau() {
        val feld = welt.landNachPosition.keys.first { ecke.ring(it) in 3..6 }
        val z = basis.tue(schreiner.copy(feld=feld))
            .tue(Auftrag(VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE)).tue(Auftrag(AUTO_AUS,2))
        val pause = z.tue(Auftrag(BAU_PAUSIEREN,1)).tue(Auftrag(BAU_PAUSIEREN,0))
        assertTrue(pause.kapitel!!.reiche.getValue(a).manuell.isEmpty())
        assertNull(pause.baufortsetzung(1).gemeinsam)
        val neu = pause.weiter().laden().tue(Auftrag(BAU_FORTSETZEN,1)).tue(Auftrag(BAU_FORTSETZEN,0))
        assertEquals(3,neu.kapitel!!.fahrten.single().nach)
        assertEquals(feld,neu.kapitel!!.bau(3).feld)
    }
}
