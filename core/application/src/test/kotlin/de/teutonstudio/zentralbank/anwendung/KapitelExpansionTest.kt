package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import org.junit.Assert.*
import org.junit.Test

class KapitelExpansionTest {
    private val ich=SpielerId("Bot")
    private val partner=SpielerId("Partner")
    private val mitte=KartenEcke(0,0)
    private val innen=angrenzendeFelder(mitte)
    private val rand=KartenHexagon(mitte,2).felder()-innen.toSet()
    private val markt=Bau(1,ich,BAHNHOF,ecke=mitte,lager=mapOf(BRETTER to 10,ZIEGEL to 6,NAHRUNG to 6,STAMM to 1))
    private val grundlage=listOf(
        Bau(2,ich,FOERSTER,feld=innen[0]), Bau(3,ich,ACKERBAU,feld=innen[1]),
        Bau(4,ich,LEHMINE,feld=innen[2]), Bau(5,ich,SCHREINER,feld=rand[0]),
        Bau(6,ich,ZIEGELBRENNER,feld=rand[1]), Bau(7,ich,BRAUEREI,feld=rand[2]),
    )
    private val ausbau=listOf(
        Bau(8,ich,VIEHHOF,feld=innen[3]), Bau(9,ich,METZGER,feld=rand[3]),
        Bau(10,ich,LAGER,feld=rand[4]), Bau(11,ich,WINDMUEHLE,feld=rand[5]),
    )
    private val insel=KartenHexagon(radius=7)
    private val welt=Spielkarte(id="insel",name="Insel",hexagon=KartenHexagon(radius=10),
        gelaendefelder=insel.felder().map {
            val wald=it==innen[0] || mitte.ring(it)>2
            GelaendeFeld(it,if (wald) GelaendeTyp.WALD else if (it==innen[2]) GelaendeTyp.GEBIRGE else GelaendeTyp.EBENE)
        },vorkommen=listOf(RohstoffVorkommen(innen[2],VorkommensArt.LEHM)))

    private fun mitErz(vararg erze: Pair<KartenFeld,VorkommensArt>): Spielkarte {
        val felder=erze.toMap()
        return welt.copy(gelaendefelder=welt.gelaendefelder.map {
            if (it.position in felder) GelaendeFeld(it.position,GelaendeTyp.GEBIRGE) else it
        },vorkommen=welt.vorkommen+erze.map { (f,art) -> RohstoffVorkommen(f,art) })
    }

    private fun sitzung(bauten: List<Bau>, fahrten: List<Fahrt> = emptyList(), truppen: List<Truppe> = emptyList(),
                        karte: Spielkarte=welt, standard: Standard=Standard.ROHSTOFF, kutschen: Int=0): SpielSitzung {
        val kurse=grundwaren.map { Kurs(it,Bruch.von(1),GOLD,Bruch.von(1)) }
        val k=Kapitelstand(standard,mapOf(ich to Reich(frei=mapOf(KUTSCHE to kutschen)),partner to Reich()),
            bauten,fahrten,truppen=truppen,nummer=30,handel=Tauschbuch(kurse=kurse),gold=Goldbilanz(entdeckt=true))
        val lager=Rohstoff.entries.associateWith { w -> bauten.sumOf { it.bestand(w) } }.filterValues { it>0 }
        return SpielSitzung(SpielZustand(karte=karte,kapitel=k,aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            spieler=listOf(Spieler(ich,"Bot",rohstoffe=lager,steuerung=SpielerSteuerung.BOT),Spieler(partner,"Partner"))))
    }

    @Test fun schnellstartMitUndOhneVollesGoldlagerErschliesstZweitenMarkt() {
        for (seed in listOf(1L,8L)) {
            val start=erstelleSchnellspiel(seed)
            val s=SpielSitzung(start.copy(spieler=start.spieler.map { it.copy(steuerung=SpielerSteuerung.BOT) }))
            val bots=BotKoordinator(s)
            repeat(21*start.spieler.size) { assertTrue(s.botFortschritt.meldung,bots.schritt()) }
            assertEquals(20,s.zustand.rundenzähler)
            val k=requireNotNull(s.zustand.kapitel)
            for (p in start.spieler) {
                val maerkte=k.von(p.id).filter { it.ecke!=null && !it.hafen && !it.imBau && it.versorgt }
                assertTrue("Karte $seed, ${p.name}",maerkte.size>=2)
                assertTrue(maerkte.all { it.id in k.netz(maerkte.first()) })
            }
        }
    }

    @Test fun marktErschliesstBeiHolzueberschussEineNeueGrube() {
        val feld=angrenzendeFelder(KartenEcke(10,0)).first()
        val karte=mitErz(feld to VorkommensArt.EISENERZ)
        val wald=rand[6]
        val land=karte.copy(gelaendefelder=karte.gelaendefelder.map {
            if (it.position==wald) GelaendeFeld(wald,GelaendeTyp.WALD) else it
        })
        val s=sitzung(listOf(markt)+grundlage+ausbau+Bau(12,ich,FOERSTER,feld=wald),karte=land)
        s.erweitern()
        val k=s.zustand.kapitel!!
        val neu=k.von(ich).single { it.id!=markt.id && it.typ==BAHNHOF }
        val grube=k.von(ich).single { it.typ==EISENMINE }
        assertEquals(feld,grube.feld)
        assertEquals(neu.id,k.zugang(grube)?.id)
        assertEquals(Fahrt(markt.id,neu.id,KUTSCHE),k.fahrten.single())
    }

    private fun SpielSitzung.erweitern() {
        rohstoffAusbau(ich,requireNotNull(zustand.kapitelsicht(ich).kapitel)) { w ->
            zustand.spieler.first().rohstoffe.getOrDefault(w,0)
        }
    }

    @Test fun einFreierProduktionsringReichtAuchOhneErzUndEingesparteFahrten() {
        val wald=rand[6]
        val land=welt.copy(gelaendefelder=welt.gelaendefelder.map {
            if (it.position==wald) GelaendeFeld(wald,GelaendeTyp.WALD) else it
        })
        val s=sitzung(listOf(markt)+grundlage+ausbau+Bau(12,ich,FOERSTER,feld=wald),karte=land)
        s.erweitern()
        val k=s.zustand.kapitel!!
        val neu=k.von(ich).single { it.typ==BAHNHOF && it.id!=markt.id }
        assertEquals(Fahrt(markt.id,neu.id,KUTSCHE),k.fahrten.single())
        assertEquals(2,k.von(ich).count { it.typ==FOERSTER })
    }

    @Test fun weitererMarktMitHolzUndZubringerBleibtNachFertigstellungVersorgt() {
        val s=sitzung(listOf(markt)+grundlage+ausbau)
        assertTrue(s.kapitelBotZug())
        val k=s.zustand.kapitel!!
        val neu=k.von(ich).single { it.id!=markt.id && it.typ==BAHNHOF }
        assertTrue(neu.imBau)
        assertTrue(mitte.gitterAbstand(neu.ecke!!) in 4L..9L)
        assertEquals(Fahrt(markt.id,neu.id,KUTSCHE),k.fahrten.single())
        assertTrue(k.von(ich).any { it.typ==FOERSTER && k.zugang(it)?.id==neu.id })
        s.aktionAnwenden(s.zustand.auftrag(Auftrag(ENDE))).getOrThrow()
        val fertig=s.zustand.kapitel!!
        assertTrue(neu.id in fertig.netz(markt))
        assertTrue(s.zustand.kapitelZugplan().versorgung.values.all { it })
        assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
    }

    @Test fun stegeErweiternEinBestehendesNetzAuchVorDemGoldwechsel() {
        val weiterer=Bau(12,ich,BAHNHOF,ecke=KartenEcke(8,0))
        val steg=Bau(13,ich,HAFEN,ecke=KartenEcke(-14,0))
        val foerster=listOf(weiterer,steg).mapIndexed { i,b -> Bau(14+i,ich,FOERSTER,
            feld=angrenzendeFelder(b.ecke!!).first { it in welt.landNachPosition }) }
        val betriebe=listOf(Bau(16,ich,LAGER,feld=rand[6]),Bau(17,ich,LAGER,feld=rand[7]),Bau(18,ich,LAGER,feld=rand[8]))
        val s=sitzung(listOf(markt,weiterer,steg)+grundlage+ausbau+foerster+betriebe,
            listOf(Fahrt(1,12,KUTSCHE),Fahrt(1,13,KUTSCHE)))
        s.erweitern()
        val k=s.zustand.kapitel!!
        val neu=k.von(ich).single { it.hafen && it.id!=steg.id }
        assertTrue(welt.kueste(neu.ecke!!))
        assertTrue(k.fahrten.any { it.nach==neu.id && it.von in k.netz(markt) && it.mittel==KUTSCHE })
        assertTrue(k.bau(1).bestand(BRETTER)>=markt.hauptbahnhofKosten.getValue(BRETTER))
    }

    @Test fun ritterBuendeltZweiAussenbetriebeOhneFreieKutsche() {
        val fern=angrenzendeFelder(KartenEcke(6,0)).filter { mitte.ring(it)>2 }.take(2)
        val bauten=listOf(markt.copy(lager=mapOf(BRETTER to 5,ZIEGEL to 3,NAHRUNG to 9,WOLLE to 1,EISEN to 1)),
            Bau(8,ich,EISENMINE,feld=fern[0]),Bau(9,ich,KOHLEMINE,feld=fern[1]))+grundlage
        val karte=mitErz(fern[0] to VorkommensArt.EISENERZ,fern[1] to VorkommensArt.KOHLE)
        val s=sitzung(bauten,listOf(Fahrt(1,8,KUTSCHE),Fahrt(1,9,KUTSCHE)),karte=karte)
        s.erweitern()
        val k=s.zustand.kapitel!!
        val bruecke=k.handelsbruecken.values.single()
        assertEquals(Fahrt(1,bruecke.ritter.id,KUTSCHE),k.fahrten.single())
        assertEquals(1,k.reiche.getValue(ich).frei.getValue(KUTSCHE))
        for (id in 8..9) {
            assertEquals(bruecke,k.ritterring(k.bau(id)))
            assertEquals(1,k.zugang(k.bau(id))?.id)
            assertEquals(1,k.laufzahl(k.bau(id)))
        }
        assertTrue(s.zustand.kapitelZugplan().versorgung.getValue(1))
        assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
    }

    @Test fun eineWacheErschliesstDenMiniRingOhneMarschUndOhneAnwerbung() {
        val wache=Truppe(20,ich,RITTER,KartenEcke(8,0))
        val s=sitzung(listOf(markt)+grundlage,truppen=listOf(wache))
        s.erweitern()
        val k=s.zustand.kapitel!!
        assertEquals(listOf(wache),k.truppen)
        assertEquals(Fahrt(markt.id,wache.id,KUTSCHE),k.fahrten.single())
        val wald=k.von(ich).single { it.id>=30 }
        assertEquals(FOERSTER,wald.typ)
        assertEquals(wache,k.ritterring(wald)?.ritter)
        assertTrue(mitte.ring(wald.feld!!)>markt.radius)
        assertEquals(markt.id,k.zugang(wald)?.id)
    }

    @Test fun neueGrubeAmRitterBenoetigtKeineZweiteKutsche() {
        val wache=Truppe(20,ich,RITTER,KartenEcke(12,0))
        val ziel=angrenzendeFelder(wache.ecke).first()
        val karte=mitErz(ziel to VorkommensArt.GOLD)
        val zuleitung=Fahrt(markt.id,wache.id,KUTSCHE)
        val s=sitzung(listOf(markt)+grundlage,listOf(zuleitung),listOf(wache),karte)
        assertTrue(s.baueErsatzmine(ich,listOf(ziel)))
        val k=s.zustand.kapitel!!
        assertEquals(listOf(zuleitung),k.fahrten)
        assertEquals(wache,k.ritterring(k.bau(30))?.ritter)
        assertEquals(markt.id,k.zugang(k.bau(30))?.id)
    }

    @Test fun nachWegfallDesRittersWirdEineFreieKutscheAuchOhneBauholzGenutzt() {
        val feld=angrenzendeFelder(KartenEcke(8,0)).first()
        val grube=Bau(8,ich,KOHLEMINE,feld=feld)
        val s=sitzung(listOf(markt.copy(lager=markt.lager-BRETTER),grube)+grundlage,
            karte=mitErz(feld to VorkommensArt.KOHLE),kutschen=1)
        assertNull(s.zustand.kapitel!!.zugang(grube))
        s.erweitern()
        assertEquals(Fahrt(markt.id,grube.id,KUTSCHE),s.zustand.kapitel!!.fahrten.single())
    }

    @Test fun ohneHolznachschubKeinUngedeckterStandortUndKeinFahrzeugkauf() {
        val knapp=welt.copy(gelaendefelder=welt.gelaendefelder.map {
            if (it.position in innen) it else GelaendeFeld(it.position,GelaendeTyp.EBENE)
        })
        val s=sitzung(listOf(markt)+grundlage+ausbau,karte=knapp)
        val vorher=s.zustand
        s.erweitern()
        assertEquals(vorher,s.zustand)
        assertTrue(s.fachEreignisse.isEmpty())
    }

    @Test fun aussenmarktWirdMitGleisUndErsterBetriebsrundeUmgestellt() {
        val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=mapOf(BRETTER to 12,STAHL to 8,KOHLE to 12,NAHRUNG to 8))
        val alt=Bau(2,ich,BAHNHOF,ecke=KartenEcke(8,0),versorgt=false,lager=umbau+BAHNHOF.verbrauch)
        val s=sitzung(listOf(hbf,alt),standard=Standard.FIAT)
        s.nebenstandortAnschliessen(hbf)
        val k=s.zustand.kapitel!!
        assertTrue(k.bau(alt.id).modern)
        assertEquals(BAHN,k.fahrten.single().mittel)
        assertTrue(s.zustand.kapitelZugplan().versorgung.values.all { it })
        val leer=sitzung(listOf(hbf,alt.copy(lager=emptyMap())),standard=Standard.FIAT)
        leer.nebenstandortAnschliessen(hbf)
        assertTrue(leer.fachEreignisse.isEmpty())
    }

    @Test fun ersteKohlequelleHatBeiKnappheitVorrangVorDerUmbaureserve() {
        fun bautKohlewerk(kohle: Int): Boolean {
            val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=SYNTHETIK_KOHLEWERK.kosten+
                mapOf(KOHLE to kohle,NAHRUNG to 6,STAMM to 6))
            val aussen=Bau(2,ich,BAHNHOF,ecke=KartenEcke(8,0))
            val s=sitzung(listOf(hbf,aussen),listOf(Fahrt(1,2,KUTSCHE)),standard=Standard.GOLDSTANDARD)
            assertTrue(s.kapitelBotZug())
            return s.zustand.kapitel!!.von(ich).any { it.typ==SYNTHETIK_KOHLEWERK }
        }
        assertTrue(bautKohlewerk(4))
        assertFalse(bautKohlewerk(12))
    }

    @Test fun vorDemWegfallDerKutscheBleibenBaustoffeUndEineRationAmMarkt() {
        val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=mapOf(BRETTER to 8,ZIEGEL to 5,KOHLE to 8,NAHRUNG to 7,STAMM to 2))
        val alt=Bau(2,ich,BAHNHOF,ecke=KartenEcke(8,0),lager=mapOf(BRETTER to 4))
        val s=sitzung(listOf(hbf,alt),listOf(Fahrt(1,2,KUTSCHE)),standard=Standard.GOLDSTANDARD)
        s.standortVorrat(ich)
        val plan=s.zustand.kapitelZugplan()
        assertTrue(plan.versorgung.values.all { it })
        val lager=plan.lagerNachPlan.single { it.id==alt.id }
        for ((w,n) in umbau+BAHNHOF.verbrauch) assertEquals(w.name,n,lager.bestand(w))
        assertEquals(11,plan.lagerNachPlan.single { it.id==hbf.id }.bestand(BRETTER))
    }

    @Test fun zweiterStegWirdUeberDenVersorgtenHafenAngebunden() {
        val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=mapOf(STAHL to 2,KOHLE to 12,NAHRUNG to 6,SCHWEROEL to 3))
        val hafen=Bau(2,ich,HAFEN,ecke=KartenEcke(-14,0),modern=true,schiene=true)
        val steg=Bau(3,ich,HAFEN,ecke=KartenEcke(14,0),lager=umbau,versorgt=false)
        val bahn=Fahrt(hbf.id,hafen.id,BAHN,welt.strecke(mitte,hafen.ecke!!))
        val s=sitzung(listOf(hbf,hafen,steg),listOf(bahn),standard=Standard.FIAT)
        s.nebenstandortAnschliessen(hbf)
        val k=s.zustand.kapitel!!
        assertTrue(k.bau(steg.id).modern)
        val frachter=k.fahrten.single { it.mittel==FRACHTER }
        assertEquals(steg.id,frachter.gegenstelle(hafen.id))
        assertTrue(frachter.weg.isNotEmpty())
        assertTrue(steg.id in k.netz(hbf))
        assertTrue(s.zustand.kapitelZugplan().versorgung.values.all { it })
    }
}
