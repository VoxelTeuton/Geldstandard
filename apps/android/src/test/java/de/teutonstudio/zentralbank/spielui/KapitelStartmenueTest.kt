package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.anwendung.BotKoordinator
import de.teutonstudio.zentralbank.anwendung.SpielSitzung
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.spielbrett.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import org.junit.Assert.*
import org.junit.Test
import de.teutonstudio.zentralbank.schnittstelle.kategorien.finanzHinweis
import de.teutonstudio.zentralbank.schnittstelle.kategorien.entdeckt

class KapitelStartmenueTest {
    @Test fun prognoseUnterscheidetFehlendeTauschwegeUndFehlendeFoerderung() {
        val offen = Goldausblick(Bruch.von(2,100),5,listOf(Rohstoff.FISCH),53,1)
        assertEquals(50,offen.fortschritt)
        assertEquals("Inflationsziel in ca. 53 Runden",offen.prognosetext())
        val komplett = offen.copy(fehlendeWaren=emptyList())
        assertEquals("Goldstandard in ca. 53 Runden",komplett.prognosetext())
        assertEquals("Goldstandard ab nächster Runde",komplett.copy(rundenBisGrenze=1).prognosetext())
        assertEquals("Keine Goldförderung",offen.copy(rundenBisGrenze=null,foerderungProRunde=0).prognosetext())
    }

    @Test fun lokalerSpielstandZeigtAlleBotsUndGibtJedemEinenZug() {
        val start = erstelleSchnellspiel(42)
        val mensch = start.spieler.first().id
        val bots = start.spieler.filter { it.steuerung==SpielerSteuerung.BOT }
        assertTrue(bots.isNotEmpty())
        var spiel = SpielSitzung(start)
        fun laden() { spiel = spiel.alsGespeichertesSpiel(7).sitzung() }
        fun menschSpielt(auftrag: Auftrag) {
            assertEquals(mensch,spiel.zustand.aktiverSpieler)
            spiel.planungsAktionAnwenden(spiel.zustand.auftrag(auftrag)).getOrThrow()
        }
        val ort = requireNotNull(start.startvorschlag())
        menschSpielt(Auftrag(Vorgang.BAU,bau=BAHNHOF,ecke=ort.ecke))
        for ((typ,feld) in ort.felder) menschSpielt(Auftrag(Vorgang.BAU,bau=typ,feld=feld))
        menschSpielt(Auftrag(Vorgang.ENDE))
        BotKoordinator(spiel).pause(true)
        laden()
        assertFalse(BotKoordinator(spiel).schritt(interaktiv=true))
        BotKoordinator(spiel).pause(false)
        repeat(3) { runde ->
            if (runde>0) menschSpielt(Auftrag(Vorgang.ENDE))
            for (bot in bots) {
                laden()
                assertEquals(bot.id,spiel.zustand.aktiverSpieler)
                val zug = spiel.zustand.zugStatus!!.zugId
                val gespielt = BotKoordinator(spiel).schritt(interaktiv=true)
                assertTrue(spiel.botFortschritt.meldung,gespielt)
                assertEquals(zug+1,spiel.zustand.zugStatus!!.zugId)
                if (runde==0) assertEquals(7,spiel.zustand.kapitel!!.von(bot.id).size)
            }
            laden()
            assertEquals(mensch,spiel.zustand.aktiverSpieler)
            assertFalse(BotKoordinator(spiel).schritt(interaktiv=true))
            val brett = spiel.zustand.kapitelsicht(mensch).kapitelbrett()
            val namen = brett.eckObjekte.filter { it.typ.zeigtSpielername }.flatMap { it.typ.spieler }
            assertEquals(start.spieler.map { it.id.wert }.toSet(),namen.toSet())
            if (runde==0) {
                val z = spiel.zustand.kapitelsicht(mensch)
                val k = z.kapitel!!
                val markt = k.von(bots.first().id).single { it.ecke!=null }
                val frei = z.karte!!.landNachPosition.keys.first { feld ->
                    markt.ecke!!.ring(feld)<=markt.radius && k.bauten.none { it.feld==feld } && z.karte!!.geeignet(LAGER,feld)
                }
                val wahl = z.kapitelBauauswahl(KartenOrt.Feld(frei))
                assertTrue(wahl.optionen.isEmpty())
                assertTrue(wahl.hinweis.orEmpty().contains("Ertragsring"))
                assertTrue(z.kapitelBauauswahl(KartenOrt.Ecke(frei.ecken().first())).optionen.isEmpty())
                val auftrag = z.auftrag(Auftrag(Vorgang.BAU,bau=LAGER,feld=frei))
                val fehler = spiel.planungsAktionAnwenden(auftrag).exceptionOrNull()
                assertEquals(wahl.hinweis,fehler?.message)
            }
        }
    }

    @Test fun entdeckungFaerbtKohleUndEisenAberNochKeinenStahl() {
        val k = Kapitelstand()
        assertTrue(k.entdeckt(Rohstoff.GOLD))
        assertTrue(k.entdeckt(Rohstoff.GETREIDE))
        assertFalse(k.entdeckt(Rohstoff.KOHLE))
        assertFalse(k.entdeckt(Rohstoff.EISEN))
        val spaeter = k.copy(gold=k.gold.copy(entdeckt=true))
        assertTrue(spaeter.entdeckt(Rohstoff.KOHLE))
        assertTrue(spaeter.entdeckt(Rohstoff.EISEN))
        assertFalse(spaeter.entdeckt(Rohstoff.STAHL))
        assertFalse(spaeter.entdeckt(Rohstoff.DIESEL))
        assertTrue(Rohstoff.entries.all { k.copy(standard=Standard.GOLDSTANDARD).entdeckt(it) })
    }

    @Test fun stegZeigtJedeEigeneFahrtAnBeidenEndenUndNurDort() {
        val s = SpielerId("A")
        val t = SpielerId("B")
        val markt = Bau(1,s,BAHNHOF,ecke=KartenEcke(0,0))
        val steg = Bau(2,s,HAFEN,ecke=KartenEcke(6,0))
        val ziel = Bau(3,s,HAFEN,ecke=KartenEcke(-6,0))
        val fremd = ziel.copy(id=4,besitzer=t)
        val frei = mapOf(Fahrzeug.KUTSCHE to 1,Fahrzeug.SEGELBOOT to 2)
        val k = Kapitelstand(bauten=listOf(markt,steg,ziel,fremd),reiche=mapOf(s to Reich(frei)),
            fahrten=listOf(Fahrt(4,2,Fahrzeug.SEGELBOOT),Fahrt(1,2,Fahrzeug.KUTSCHE),Fahrt(2,3,Fahrzeug.SEGELBOOT)))
        val kutsche = Ringfahrzeug(Fahrzeug.KUTSCHE,1,markt)
        val boot = Ringfahrzeug(Fahrzeug.SEGELBOOT,1,ziel)
        val reserve = listOf(Ringfahrzeug(Fahrzeug.KUTSCHE,2),Ringfahrzeug(Fahrzeug.SEGELBOOT,2),
            Ringfahrzeug(Fahrzeug.SEGELBOOT,3))
        assertEquals(listOf(kutsche,reserve.first(),boot)+reserve.drop(1),k.ringfahrzeuge(steg))
        assertEquals(listOf(kutsche.copy(ziel=steg),reserve.first()),k.ringfahrzeuge(markt))
        assertEquals(listOf(boot.copy(ziel=steg)),k.ringfahrzeuge(ziel).filter { it.ziel!=null })
        assertTrue(k.copy(standard=Standard.GOLDSTANDARD).ringfahrzeuge(steg).isEmpty())
    }

    @Test fun umzugszieleBeachtenRingschutzUndRundenlimitNachDemAusbau() {
        val s=SpielerId("A")
        val t=SpielerId("B")
        val e=KartenEcke(0,0)
        val lager=mapOf(Rohstoff.BRETTER to 2,Rohstoff.ZIEGEL to 1,Rohstoff.NAHRUNG to 3)
        val markt=Bau(1,s,BAHNHOF,ecke=e,lager=lager)
        val fremd=Bau(2,t,GROSSBAHNHOF,ecke=KartenEcke(8,0))
        val hex=KartenHexagon(radius=6)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val z=SpielZustand(spieler=listOf(Spieler(s,"Anna",rohstoffe=lager),Spieler(t,"Bert")),karte=welt,
            kapitel=Kapitelstand(bauten=listOf(markt,fremd),nummer=3,reiche=mapOf(s to Reich(),t to Reich())),
            zugStatus=ZugStatus(1,s,ZugPhase.Zug),aktiverSpieler=s)
        val ausbau=KapitelRegeln.schritt(z,z.auftrag(Auftrag(Vorgang.AUSBAU,1))).zustand
        val gross=ausbau.kapitel!!.bau(1)
        assertTrue(gross.gross)
        assertEquals(mapOf(Rohstoff.NAHRUNG to 2),gross.umzugskosten)
        val ziele=ausbau.umzugsziele(gross)
        assertFalse(KartenEcke(2,0) in ziele)
        assertTrue(KartenEcke(-2,0) in ziele)
        val neu=KapitelRegeln.schritt(ausbau,ausbau.auftrag(Auftrag(Vorgang.UMZUG,1,ecke=KartenEcke(-2,0)))).zustand
        assertTrue(neu.umzugsziele(neu.kapitel!!.bau(1)).isEmpty())
    }

    @Test fun segelbootFolgtDemWasserwegAuchBeiParallelerKutsche() {
        val s=SpielerId("A")
        val start=KartenEcke(-4,0)
        val ziel=KartenEcke(4,0)
        val hex=KartenHexagon(radius=6)
        val welt=Spielkarte(id="test",name="Küste",hexagon=hex,
            gelaendefelder=hex.felder().filter { it.zeile>=0 }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val weg=requireNotNull(welt.kuerzesterWasserweg(start,ziel))
        val boot=Fahrt(1,2,Fahrzeug.SEGELBOOT,weg)
        val k=Kapitelstand(bauten=listOf(Bau(1,s,HAFEN,ecke=start),Bau(2,s,HAFEN,ecke=ziel)),
            reiche=mapOf(s to Reich()),fahrten=listOf(boot,Fahrt(1,2,Fahrzeug.KUTSCHE)))
        val z=SpielZustand(spieler=listOf(Spieler(s,"Anna")),alleinspiel=true,karte=welt,kapitel=k)
        val brett=z.kapitelbrett()
        val objekt=brett.kantenObjekte.single { it.typ.modellAsset==SpielbrettModellAsset.SEGELBOOT }
        assertEquals(weg,objekt.bewegungsRoute)
        assertEquals(start,objekt.routenStart)
        assertEquals(2,brett.kantenObjekte.mapNotNull { it.objektId }.distinct().size)
        val geo=berechneSpielbrettGeometrie(hex)
        val plan=geo.gleisplan(brett)
        val fahrt=requireNotNull(objekt.frachtschifffahrt(geo,plan))
        assertTrue(fahrt.pendelt)
        assertEquals(weg.size,fahrt.abschnitte.size)
        val linien=militaerkarte(brett,geo,plan,null,modus=PfadModus(wirtschaft = true)).linien
        assertEquals(weg.size,linien.count { it.art==LinienArt.SEEWEG })
        assertEquals(1,linien.count { it.art==LinienArt.KUTSCHE })
        val alt=z.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD,fahrten=emptyList(),erinnerungen=listOf(boot))).kapitelbrett()
        assertTrue(alt.kantenObjekte.none { it.istKapitelFahrt || it.frachtpfad()!=null })
    }

    @Test fun ritterZeigtBeideKutschenUndDenEinfachenRingBisZumMarsch() {
        val s=SpielerId("A")
        val markt=Bau(1,s,BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(Rohstoff.NAHRUNG to 4))
        val ritter=Truppe(2,s,Fahrzeug.RITTER,KartenEcke(10,0))
        val grube=Bau(3,s,GOLDMINE,feld=angrenzendeFelder(KartenEcke(18,0)).first())
        val k=Kapitelstand(bauten=listOf(markt,grube),truppen=listOf(ritter),reiche=mapOf(s to Reich()),nummer=4)
        val hex=KartenHexagon(radius=12)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        var z=SpielZustand(spieler=listOf(Spieler(s,"Anna")),karte=welt,kapitel=k,alleinspiel=true,
            zugStatus=ZugStatus(1,s,ZugPhase.Zug),aktiverSpieler=s)
        fun tue(a: Auftrag) { z=KapitelRegeln.schritt(z,z.auftrag(a)).zustand }
        assertTrue(k.hatKutschenring(ritter))
        assertFalse(k.hatKutschenring(ritter.copy(mittel=Fahrzeug.PYROMANE)))
        assertFalse(k.copy(standard=Standard.GOLDSTANDARD).hatKutschenring(ritter))
        assertEquals(listOf(1,2,3),k.ringfahrzeuge(ritter).map { it.nummer })
        val zuleitung=k.fahrtauftrag(Fahrtwahl(Fahrzeug.KUTSCHE,2),ritter,markt)
        assertEquals(Auftrag(Vorgang.VERBINDEN,1,2,fahrzeug=Fahrzeug.KUTSCHE,fahrzeugNr=2),zuleitung)
        tue(zuleitung)
        assertTrue(z.kapitel!!.hatKutschenring(ritter))
        val zweiter=markt.copy(id=4,ecke=KartenEcke(20,0))
        val beide=z.copy(kapitel=z.kapitel!!.copy(bauten=k.bauten+zweiter,nummer=5))
        val anschluss=beide.kapitel!!.fahrtauftrag(Fahrtwahl(Fahrzeug.KUTSCHE,1),zweiter,ritter)
        val netz=KapitelRegeln.schritt(beide,beide.auftrag(anschluss)).zustand
        assertEquals(setOf(1,4),netz.kapitel!!.netz(markt))
        assertFalse(netz.kapitel!!.ringfahrzeuge(zweiter).single { it.ziel==ritter }.zuleitung)
        assertEquals(2,netz.kapitelbrett().kantenObjekte.count { it.istKapitelFahrt })
        val ring=z.kapitelbrett().wirtschaftsringe.single { it.standort==ritter.ecke }
        assertEquals(1,ring.faktor)
        assertEquals(angrenzendeFelder(ritter.ecke).toSet(),ring.felder.toSet())
        tue(z.kapitel!!.fahrtauftrag(Fahrtwahl(Fahrzeug.KUTSCHE,3),ritter,grube))
        val stand=z.kapitel!!
        assertEquals(listOf(null,markt,grube),stand.ringfahrzeuge(ritter).map { it.ziel })
        assertTrue(stand.ringfahrzeuge(markt).single { it.ziel==ritter }.zuleitung)
        val fahrten=z.kapitelbrett().kantenObjekte.filter { it.istKapitelFahrt }
        assertEquals(listOf(markt.ecke,ritter.ecke),fahrten.map { it.routenStart })
        assertEquals(grube.feld!!.zu3DPosition(),fahrten.last().zielbetrieb)
        tue(Auftrag(Vorgang.MARSCH,2,ecke=KartenEcke(8,0)))
        val brett=z.kapitelbrett()
        assertTrue(brett.wirtschaftsringe.all { it.standort==markt.ecke })
        assertTrue(brett.kantenObjekte.none { it.istKapitelFahrt })
    }

    @Test fun kutschenRingVerbindetStandorteUndAussenbetriebEinmal() {
        fun Kapitelstand.freieKutschen(ort: Bau) = ringfahrzeuge(ort).count { it.mittel==Fahrzeug.KUTSCHE && it.ziel==null }
        fun Kapitelstand.kutschenziele(ort: Bau) = ringfahrzeuge(ort).mapNotNull { it.ziel }
        val s=SpielerId("A")
        val t=SpielerId("B")
        val e=KartenEcke(0,0)
        val markt=Bau(1,s,BAHNHOF,ecke=e)
        val steg=Bau(2,s,HAFEN,ecke=KartenEcke(6,0))
        val zweiter=Bau(3,s,GROSSBAHNHOF,ecke=KartenEcke(-6,0))
        val aussen=Bau(4,s,SCHREINER,feld=angrenzendeFelder(KartenEcke(0,12)).first())
        val k=Kapitelstand(bauten=listOf(markt,steg,zweiter,aussen),reiche=mapOf(s to Reich(),t to Reich()))
        val hex=KartenHexagon(radius=9)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        var z=SpielZustand(spieler=listOf(Spieler(s,"Anna"),Spieler(t,"Bert")),karte=welt,kapitel=k,
            zugStatus=ZugStatus(1,s,ZugPhase.Zug),aktiverSpieler=s)
        assertEquals(3,k.freieKutschen(markt))
        assertEquals(3,k.freieKutschen(steg))
        assertEquals(markt,k.treffer(s,KartenOrt.Ecke(e)))
        assertNull(k.treffer(t,KartenOrt.Ecke(e)))
        assertEquals(aussen,k.treffer(s,KartenOrt.Feld(aussen.feld!!)))
        for (ziel in listOf(steg,zweiter,aussen)) {
            val a=z.auftrag(Auftrag(Vorgang.VERBINDEN,markt.id,ziel.id,fahrzeug=Fahrzeug.KUTSCHE))
            z=KapitelRegeln.schritt(z,a).zustand
            assertTrue(runCatching { KapitelRegeln.schritt(z,a) }.isFailure)
            assertEquals(3-z.kapitel!!.fahrten.size,z.kapitel!!.freieKutschen(markt))
        }
        assertEquals(0,z.kapitel!!.freieKutschen(markt))
        for (ort in listOf(markt,steg,zweiter)) {
            assertTrue(z.kapitel!!.hatKutschenring(ort))
            assertEquals(0,z.kapitel!!.freieKutschen(ort))
        }
        assertFalse(z.kapitel!!.hatKutschenring(aussen))
        val verbunden = requireNotNull(z.kapitel)
        assertEquals(listOf(steg,zweiter,aussen),verbunden.kutschenziele(markt))
        assertEquals(listOf(markt),verbunden.kutschenziele(steg))
        assertTrue(verbunden.kutschenziele(aussen).isEmpty())
        val trennen = z.auftrag(Auftrag(Vorgang.KUTSCHENFAHRT_BEENDEN,steg.id,markt.id))
        val getrennt = KapitelRegeln.schritt(z,trennen).zustand
        val nachher = requireNotNull(getrennt.kapitel)
        assertEquals(listOf(zweiter,aussen),nachher.kutschenziele(markt))
        assertTrue(nachher.kutschenziele(steg).isEmpty())
        for (ort in listOf(markt,steg,zweiter)) assertEquals(1,nachher.freieKutschen(ort))
        assertEquals(2,getrennt.kapitelbrett().kantenObjekte.count { it.typ.modellAsset==SpielbrettModellAsset.KUTSCHE })
        val bestand = z.kapitel!!.bauten.map { if (it.id==markt.id) it.copy(lager=mapOf(Rohstoff.BRETTER to 1)) else it }
        val mitBrett = z.copy(kapitel=z.kapitel!!.copy(bauten=bestand))
        val kauf = mitBrett.auftrag(Auftrag(Vorgang.FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE))
        val neu = KapitelRegeln.schritt(mitBrett,kauf).zustand.kapitel!!
        for (ort in listOf(markt,steg,zweiter)) assertEquals(1,neu.freieKutschen(ort))
        val brett=z.kapitelbrett()
        val wege=brett.kantenObjekte.filter { it.typ.modellAsset==SpielbrettModellAsset.KUTSCHE }
        assertEquals(3,wege.size)
        assertTrue(wege.all { it.routenStart==e && it.position in it.bewegungsRoute })
        assertEquals(listOf(3,3),wege.filter { it.zielbetrieb==null }.map { it.bewegungsRoute.size })
        val feld=aussen.feld!!
        assertEquals(feld.ecken().minOf { e.gitterAbstand(it) }.toInt(),
            wege.single { it.zielbetrieb!=null }.bewegungsRoute.size)
        val geo=berechneSpielbrettGeometrie(hex)
        assertEquals(setOf(e,zweiter.ecke),brett.eckObjekte.filter { it.typ.zeigtSpielername }.map { it.position }.toSet())
        assertTrue(brett.eckObjekte.first { it.position==e }.typ.strategieInfos.any { it.bezeichnung=="Ertragsringe" })
        val plan = geo.gleisplan(brett)
        for (objekt in wege) {
            val fahrt = Kutschenfahrt(requireNotNull(objekt.kutschenpunkte(geo,plan)))
            val start = fahrt.position(0f)
            val mitte = fahrt.position(fahrt.fahrzeit/2f)
            val ende = fahrt.position(fahrt.fahrzeit.toFloat())
            val rueckfahrt = fahrt.position(fahrt.dauerMillis/2f)
            assertNotEquals(start.ort,mitte.ort)
            assertNotEquals(ende.ort,mitte.ort)
            assertEquals(-ende.tangente.x,rueckfahrt.tangente.x,.001f)
            assertEquals(-ende.tangente.z,rueckfahrt.tangente.z,.001f)
            assertEquals(start,fahrt.position(fahrt.dauerMillis.toFloat()))
            var vorher = start
            for (ms in 16..fahrt.dauerMillis step 16) {
                val p = fahrt.position(ms.toFloat())
                assertTrue(kotlin.math.hypot(p.ort.x-vorher.ort.x,p.ort.z-vorher.ort.z)<.1f)
                vorher = p
            }
        }
        val linien=militaerkarte(brett,geo,plan,null,modus=PfadModus(wirtschaft = true))
            .linien.filter { it.art==LinienArt.KUTSCHE }
        assertEquals(3,linien.size)
        assertTrue(linien.all { it.punkte.first()==geo.punkt(e) })
        assertTrue(linien.any { it.punkte.last() in feld.ecken().map(geo::punkt) })
        assertFalse(linien.any { it.punkte.last()==geo.dreieck(feld.zu3DPosition()).mittelpunkt })
        val sperre=KartenEcke(2,0)
        val umweg=welt.kutschenweg(e,steg,setOf(sperre))
        assertTrue(umweg.size>3)
        assertTrue(umweg.none { it.anfang==sperre || it.ende==sperre })
        assertEquals(SCHREINER,z.kapitel!!.laufgrenzen(s).single().typ)
        assertEquals(aussen.feld,z.kapitel!!.laufgrenzen(s).rezepte(1).single().feld)
    }

    private fun spiel(): SpielZustand {
        val s = SpielerId("A")
        val e = KartenEcke(0,0)
        val felder = angrenzendeFelder(e)
        val lager = mapOf(Rohstoff.NAHRUNG to 6, Rohstoff.STAMM to 2, Rohstoff.ZIEGEL to 1)
        val k = Kapitelstand(reiche=mapOf(s to Reich()), nummer=3, bauten=listOf(
            Bau(1,s,BAHNHOF,ecke=e,lager=lager), Bau(2,s,SCHREINER,feld=felder[0])))
        val welt = Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3),
            gelaendefelder=felder.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        return SpielZustand(spieler=listOf(Spieler(s,"Anna",rohstoffe=lager)),karte=welt,kapitel=k,
            zugStatus=ZugStatus(1,s,ZugPhase.Zug),aktiverSpieler=s,alleinspiel=true)
    }

    @Test fun planZentriertFelderStandorteUndZugzieleOhneDieDrehungZuAendern() {
        val z=spiel()
        val k=z.kapitel!!
        val ort=KartenOrt.Ecke(requireNotNull(k.bau(1).ecke))
        val feld=KartenOrt.Feld(requireNotNull(k.bau(2).feld))
        assertEquals(ort,Auftrag(Vorgang.STEGTAUSCH,1).kartenziel(k))
        assertEquals(feld,Auftrag(Vorgang.VERBINDEN,1,2).kartenziel(k))
        assertEquals(feld,Auftrag(Vorgang.BRAND_LEGEN,4,2).kartenziel(k))
        assertEquals(feld,Auftrag(Vorgang.BAU,feld=feld.position).kartenziel(k))
        assertEquals(ort,Auftrag(Vorgang.MARSCH,4,ecke=ort.position).kartenziel(k))
        assertNull(Auftrag(Vorgang.ANNEHMEN,1).kartenziel(k))
        val hex=KartenHexagon(KartenEcke(4,0),18)
        val start=BetrachtungsTransformation(azimutGrad=62f,neigungGrad=90f)
        val punkt=feld.brettPunkt(hex.zentrum)
        val ziel=feld.nahblick(hex,start)
        assertEquals(start.copy(zoom=6f,fokusX=punkt.x,fokusZ=punkt.z),ziel)
        assertEquals(9f,ort.nahblick(hex,start.copy(zoom=9f)).zoom)
    }

    @Test fun pyromaneTraegtDieGewaehlteFarbeAuchAnEinerBelegtenEcke() {
        val z=spiel()
        val k=z.kapitel!!
        val spieler=z.spieler.first().copy(farbe=SpielerFarbe.MAGENTA)
        val e=requireNotNull(k.bau(1).ecke)
        val einheit=Truppe(8,spieler.id,Fahrzeug.PYROMANE,e)
        val frei=einheit.copy(id=9,ecke=benachbarteEcken(e).first())
        val brett=z.copy(spieler=listOf(spieler),kapitel=k.copy(truppen=listOf(einheit,frei))).kapitelbrett()
        val farbe=SpielerPalette[SpielerFarbe.MAGENTA.ordinal]
        assertEquals(farbe,brett.eckObjekte.single { it.typ.modellAsset==SpielbrettModellAsset.PYROMANE }.typ.farbe)
        assertEquals(farbe,brett.kantenObjekte.single { it.typ.modellAsset==SpielbrettModellAsset.PYROMANE }.typ.farbe)
        assertEquals(farbe,brett.eckObjekte.single { it.typ.modellAsset==SpielbrettModellAsset.MARKTPLATZ }.typ.farbe)
    }

    @Test fun pyromaneBietetImFriedenNurDieBestaetigteBrandstiftungAn() {
        val z=spiel()
        val k=z.kapitel!!
        val gegner=SpielerId("B")
        val ziel=k.bau(2).copy(besitzer=gegner)
        val figur=Truppe(8,z.spieler.single().id,Fahrzeug.PYROMANE,requireNotNull(k.bau(1).ecke))
        val markt=Bau(9,gegner,BAHNHOF,ecke=ziel.feld!!.ecken().first { it!=figur.ecke })
        val spiel=z.copy(kapitel=k.copy(truppen=listOf(figur),bauten=listOf(k.bau(1),ziel,markt),reiche=k.reiche+(gegner to Reich())))
        val aktion=spiel.angriffe(ziel,figur).single()
        assertEquals(Vorgang.BRAND_LEGEN,aktion.art)
        assertEquals(listOf(figur),aktion.truppen)
        assertNull(aktion.hinweis)
        assertEquals(aktion,spiel.angriffe(ziel).single())
        assertTrue(spiel.angriffe(k.bau(1),figur).isEmpty())
    }

    @Test fun reichsblickUmfasstNurEigeneStandorteUndBetriebeUndBehaeltDieDrehung() {
        val anna = SpielerId("A")
        val bert = SpielerId("B")
        val hex = KartenHexagon(zentrum=KartenEcke(4,0),radius=18)
        val start = BetrachtungsTransformation(azimutGrad=45f,neigungGrad=90f)
        val markt = Bau(1,anna,BAHNHOF,ecke=KartenEcke(-4,0))
        val hafen = Bau(2,bert,HAFEN,ecke=KartenEcke(20,0))
        val k = Kapitelstand(bauten=listOf(markt,hafen))
        val a = requireNotNull(k.reichsblick(anna,hex,start))
        val b = requireNotNull(k.reichsblick(bert,hex,start))
        assertEquals(-4f*GRUNDDREIECK_SEITENLAENGE,a.fokusX,.001f)
        assertEquals(8f*GRUNDDREIECK_SEITENLAENGE,b.fokusX,.001f)
        assertEquals(start.azimutGrad,b.azimutGrad)
        assertEquals(start.neigungGrad,b.neigungGrad)
        assertNull(k.reichsblick(SpielerId("C"),hex,start))
        val feld = angrenzendeFelder(KartenEcke(-4,20)).first()
        val punkt = KartenOrt.Feld(feld).brettPunkt(hex.zentrum)
        val gross = k.copy(bauten=k.bauten+Bau(3,anna,SCHREINER,feld=feld))
        val neu = requireNotNull(gross.reichsblick(anna,hex,start))
        assertEquals((a.fokusX+punkt.x)/2,neu.fokusX,.001f)
        assertEquals(punkt.z/2,neu.fokusZ,.001f)
        assertTrue(neu.zoom<a.zoom)
    }

    @Test fun oelErscheintAufDemBrettZusammenMitDemBohrturmImBauring() {
        val z = spiel()
        val welt = requireNotNull(z.karte)
        val land = welt.gelaendefelder[1].position
        val wasser = welt.hexagon.felder().first { it !in welt.landNachPosition }
        val oel = RohstoffVorkommen(land,VorkommensArt.ROHOEL)
        val karte = welt.copy(vorkommen=listOf(oel,RohstoffVorkommen(wasser,VorkommensArt.WASSEROEL)))
        assertTrue(karte.alsVorlage().kapitelvorschau().vorkommen.isEmpty())
        for (standard in Standard.entries) {
            val k = requireNotNull(z.kapitel).copy(standard=standard,gold=Goldbilanz(entdeckt=true))
            val sicht = z.copy(karte=karte,kapitel=k).kapitelsicht(requireNotNull(z.aktiverSpieler))
            val verfuegbar = standard != Standard.ROHSTOFF
            assertEquals(if (verfuegbar) listOf(oel) else emptyList(),sicht.karte!!.vorkommen)
            val marker = sicht.kapitelbrett().feldObjekte.filter { it.typ.modellAsset?.istOelvorkommen == true }
            assertEquals(if (verfuegbar) 1 else 0,marker.size)
            val ring = sicht.kapitelBauauswahl(KartenOrt.Feld(land))
            assertEquals(verfuegbar,ring.optionen.any { it.neubau?.bau?.typ == BOHRTURM })
        }
        assertEquals(2,karte.vorkommen.size)
    }

    @Test fun schieneneckenUndZielLassenSichImEntwurfVerschieben() {
        val z = spiel()
        val k = z.kapitel!!
        val bahnhof = k.bau(1).copy(typ=HAUPTBAHNHOF,modern=true)
        val hex = KartenHexagon(radius=6)
        val land = z.karte!!.copy(hexagon=hex,gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val stand = z.copy(karte=land,kapitel=k.copy(bauten=listOf(bahnhof),standard=Standard.GOLDSTANDARD))
        val entwurf = StreckenEntwurf(stand,bahnhof)
        val ziel = KartenEcke(8,0)
        entwurf.ziel(ziel)
        assertEquals(4,entwurf.plan!!.neu)
        val verschieben = entwurf.verschiebung(2)
        verschieben(KartenEcke(3,2))
        verschieben(KartenEcke(5,2))
        assertEquals(5,entwurf.plan!!.neu)
        assertEquals(listOf(KartenEcke(5,2)),entwurf.plan!!.auftrag.via)
        assertTrue(KartenEcke(5,2) in entwurf.ecken)
        entwurf.verschiebung(entwurf.ecken.lastIndex)(KartenEcke(10,0))
        assertEquals(KartenEcke(10,0),entwurf.plan!!.auftrag.ecke)
        entwurf.direkt()
        assertTrue(entwurf.plan!!.auftrag.via.isEmpty())
        assertTrue(stand.kapitel!!.schienen().isEmpty())
        assertTrue(stand.kapitel!!.reiche.getValue(bahnhof.besitzer).zugbuch.isEmpty())
    }

    @Test fun kopfleisteZaehltAuchBretterOhneLagerplatzBisZumVerbauen() {
        val start=spiel()
        val k=start.kapitel!!
        val ich=start.aktiverSpieler!!
        val feld=angrenzendeFelder(KartenEcke(0,0))
        val lager=mapOf(Rohstoff.NAHRUNG to 6,Rohstoff.ZIEGEL to 1,Rohstoff.LEHM to 13)
        val reich=Reich(manuell=mapOf(2 to listOf(SCHREINER.rezepte.single().zutat)))
        val z=start.copy(spieler=listOf(start.spieler.single().copy(rohstoffe=lager)),
            kapitel=k.copy(nummer=5,reiche=mapOf(ich to reich),bauten=listOf(k.bau(1).copy(lager=lager),k.bau(2),
                Bau(3,ich,FOERSTER,feld=feld[1]),Bau(4,ich,FOERSTER,feld=feld[2]))))
        val plan=z.kapitelZugplan()
        assertEquals(mapOf(Rohstoff.STAMM to 1,Rohstoff.BRETTER to 2),plan.ueberschuesse[1])
        val leiste=plan.rohstoffKopfleiste(ich,1)
        assertEquals(0,leiste.phasenstart.getOrDefault(Rohstoff.BRETTER,0))
        assertEquals(2,leiste.mitPlan[Rohstoff.BRETTER])
        assertEquals(2,leiste.mitPlan[Rohstoff.STAMM])
        assertEquals(1,leiste.mitPlan[Rohstoff.ZIEGEL])
        assertEquals(2,plan.saldo()!!.haben[Rohstoff.BRETTER])
        assertEquals(2,plan.saldo()!!.haben[Rohstoff.STAMM])
        val bau=Auftrag(Vorgang.BAU,bau=VIEHHOF,feld=feld[3])
        val neu=KapitelRegeln.schritt(z,z.auftrag(bau)).zustand.kapitelZugplan()
        assertTrue(neu.ueberschuesse.isEmpty())
        assertEquals(0,neu.rohstoffKopfleiste(ich,1).mitPlan.getOrDefault(Rohstoff.BRETTER,0))
    }

    @Test fun kooperationTrenntZahlungenUndWarenAuchBeiGegenlaeufigenGeschaeften() {
        val kauf=Auftrag(Vorgang.DIREKTTAUSCH,nehmen=Rohstoff.ZIEGEL,gegenmenge=3,betrag=Geld.mark(7))
        val verkauf=Auftrag(Vorgang.ANNEHMEN,geben=Rohstoff.ZIEGEL,menge=2,betrag=Geld.mark(5))
        val posten=listOf(kauf,verkauf,kauf.copy(vorgang=Vorgang.IMPORT),verkauf.copy(vorgang=Vorgang.EXPORT),
            kauf.copy(vorgang=Vorgang.ANGEBOT),verkauf.copy(vorgang=Vorgang.STORNO),
            Auftrag(Vorgang.UMLAGERN,geben=Rohstoff.ZIEGEL,menge=5))
        assertEquals(Kooperationssummen(mapOf(Rohstoff.ZIEGEL to 4),mapOf(Rohstoff.ZIEGEL to 6),
            Geld.mark(14),Geld.mark(10)),Kapitelstand().kooperationssummen(posten))
    }

    @Test fun verarbeitungZeigtAlleZutatenUndDenTransportJeBetriebEinmal() {
        val z=spiel()
        val schreiner=z.kapitel!!.bau(2)
        val brenner=schreiner.copy(id=3,typ=ZIEGELBRENNER)
        val plan=z.kapitelZugplan().copy(
            rezepte=mapOf(2 to List(2) { SCHREINER.rezepte.single() },3 to ZIEGELBRENNER.rezepte),
            diesel=mapOf(2 to 3, 5 to 2))
        assertEquals(mapOf(Rohstoff.STAMM to 2,Rohstoff.LEHM to 1,Rohstoff.DIESEL to 3),
            plan.betriebsverbrauch(listOf(schreiner,brenner)))
        assertTrue(plan.betriebsverbrauch(emptyList()).isEmpty())
    }

    @Test fun neubauNachForstunfallVerrechnetVerplanteBretterNurEinmal() {
        val start=spiel()
        val ich=start.aktiverSpieler!!
        val k=start.kapitel!!
        val feld=angrenzendeFelder(KartenEcke(0,0))[1]
        val ruine=Bau(3,ich,FOERSTER,feld=feld,zerstoert=true,forstunfallRunde=0)
        val z=start.copy(kapitel=k.copy(nummer=4,bauten=k.bauten+ruine))
        fun SpielZustand.buche(a: Auftrag) = KapitelRegeln.schritt(this,auftrag(a)).zustand
        val ohne=Zugsaldo(mapOf(Rohstoff.NAHRUNG to 1,Rohstoff.STAMM to 2),
            mapOf(Rohstoff.BRETTER to 2),Geld.NULL)
        assertTrue(PlanBaukosten(z.kapitel!!,ich).ereignisse.isEmpty())
        assertEquals(ohne,z.kapitelZugplan().saldo())
        val neu=z.buche(Auftrag(Vorgang.REPARIEREN,3))
        val kosten=PlanBaukosten(neu.kapitel!!,ich)
        assertEquals(holzbau,kosten.ereignisse)
        assertTrue(kosten.bauplaene.isEmpty())
        assertEquals(ohne.copy(soll=ohne.soll+(Rohstoff.ZIEGEL to 1),haben=emptyMap()),neu.kapitelZugplan().saldo())
        val pause=neu.buche(Auftrag(Vorgang.BAU_PAUSIEREN,0))
        assertTrue(PlanBaukosten(pause.kapitel!!,ich).ereignisse.isEmpty())
        assertEquals(ohne,pause.kapitelZugplan().saldo())
        val weiter=pause.buche(Auftrag(Vorgang.BAU_FORTSETZEN,0))
        assertEquals(holzbau,PlanBaukosten(weiter.kapitel!!,ich).ereignisse)
        assertEquals(neu.kapitelZugplan().saldo(),weiter.kapitelZugplan().saldo())
    }

    @Test fun reparaturUndSpaetererLagerausbauHabenGetrennteKosten() {
        val start=spiel()
        val ich=start.aktiverSpieler!!
        val k=start.kapitel!!
        val lager=mapOf(Rohstoff.BRETTER to 6,Rohstoff.ZIEGEL to 3)
        val huette=k.bau(2).copy(typ=LAGER,lagerstufe=2,zerstoert=true)
        val z=start.copy(kapitel=k.copy(bauten=listOf(k.bau(1).copy(lager=lager),huette)))
        val neu=KapitelRegeln.schritt(z,z.auftrag(Auftrag(Vorgang.REPARIEREN,2))).zustand
        val ausbau=KapitelRegeln.schritt(neu,neu.auftrag(Auftrag(Vorgang.AUSBAU,2))).zustand
        val kosten=PlanBaukosten(ausbau.kapitel!!,ich)
        assertEquals(huette.baukosten(),kosten.ereignisse)
        assertEquals(holzbau,kosten.bauplaene)
        assertEquals(Zugsaldo(lager,emptyMap(),Geld.NULL),ausbau.kapitelZugplan().saldo())
        assertNull(ausbau.kapitelZugplan().copy(hinweis="Abrechnung blockiert").saldo())
    }

    @Test fun sammelreparaturZaehltNurAktiveEigeneAuftraege() {
        val start=spiel()
        val ich=start.aktiverSpieler!!
        val k=start.kapitel!!
        val markt=k.bau(1).copy(lager=mapOf(Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 2))
        val ruinen=angrenzendeFelder(KartenEcke(0,0)).take(3).mapIndexed { i,feld ->
            Bau(2+i,if (i==2) SpielerId("B") else ich,ACKERBAU,feld=feld,zerstoert=true)
        }
        val z=start.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD,nummer=5,bauten=listOf(markt)+ruinen))
        val alle=KapitelRegeln.schritt(z,z.auftrag(Auftrag(Vorgang.ALLE_REPARIEREN))).zustand
        val kosten=PlanBaukosten(alle.kapitel!!,ich)
        assertEquals(setOf(2,3),kosten.wiederaufbauten.keys)
        assertEquals(markt.lager,kosten.ereignisse)
        val pause=KapitelRegeln.schritt(alle,alle.auftrag(Auftrag(Vorgang.BAU_PAUSIEREN,0))).zustand
        assertEquals(holzbau,PlanBaukosten(pause.kapitel!!,ich).ereignisse)
    }

    @Test fun bauringNutztGeplanteBretterGenauEinmal() {
        val z = spiel()
        val feld = angrenzendeFelder(KartenEcke(0,0))
        val ring = z.kapitelBauauswahl(KartenOrt.Feld(feld[1]))
        assertEquals(mapOf(Rohstoff.BRETTER to 2,Rohstoff.ZIEGEL to 1),ring.bauvorrat)
        val bau = ring.optionen.single { it.neubau?.bau?.typ==VIEHHOF }.neubau!!
        val neu = KapitelRegeln.schritt(z,z.auftrag(bau.auftrag)).zustand
        assertEquals(0,neu.kapitelBauauswahl(KartenOrt.Feld(feld[2])).bauvorrat[Rohstoff.BRETTER])
        assertEquals(0,neu.kapitelZugplan().bestand.getOrDefault(Rohstoff.BRETTER,0))
        assertEquals("Viehhof",bau.bau.name)
        assertEquals("Viehzucht",bau.bau.copy(modern=true).name)
        val fischer = bau.bau.copy(typ=ANGLER)
        assertEquals("Fischer",fischer.name)
        assertEquals("Fischzucht",fischer.copy(modern=true).name)
    }

    @Test fun truppenFehlenAufFlaechenUndMarschKostetProLandkanteEineEinheit() {
        val z=spiel()
        val k=z.kapitel!!
        val welt=z.karte!!
        val e=KartenEcke(0,0)
        val felder=angrenzendeFelder(e)
        assertTrue(z.kapitelBauauswahl(KartenOrt.Feld(felder.first())).optionen.isEmpty())
        for (standard in Standard.entries) {
            val typ=standard.truppentyp
            val ware=if (typ==Fahrzeug.RITTER) Rohstoff.NAHRUNG else Rohstoff.DIESEL
            val t=Truppe(3,z.aktiverSpieler!!,typ,e)
            val markt=k.bau(1).copy(lager=mapOf(ware to 3),modern=standard!=Standard.ROHSTOFF)
            val start=z.copy(kapitel=k.copy(standard=standard,truppen=listOf(t),bauten=listOf(markt),nummer=4))
            val optionen=start.kapitelBauauswahl(KartenOrt.Feld(felder[1])).optionen
            assertTrue(optionen.all { it.neubau!=null && it.einheit==null })
            val ziel=t.marschziele(welt).first()
            fun marsch(z: SpielZustand, nach: KartenEcke) =
                KapitelRegeln.schritt(z,z.auftrag(Auftrag(Vorgang.MARSCH,3,ecke=nach))).zustand
            assertThrows(IllegalArgumentException::class.java) { marsch(start,KartenEcke(8,0)) }
            val neu=marsch(start,ziel)
            assertEquals(ziel,neu.kapitel!!.truppen.single().ecke)
            assertEquals(2,neu.kapitel!!.bau(1).lager[ware])
            val retour=marsch(neu,e)
            assertEquals(e,retour.kapitel!!.truppen.single().ecke)
            assertEquals(1,retour.kapitel!!.bau(1).lager[ware])
        }
    }

    @Test fun truppenringZeigtDieZumKapitelPassendeEinheitAnDerGewaehltenEcke() {
        val z = spiel()
        val k = z.kapitel!!
        val e = KartenEcke(0,0)
        val ziel = benachbarteEcken(e).last()
        assertEquals(Fahrzeug.PYROMANE,z.truppenring(ziel).optionen.single().einheit?.fahrzeug)
        val entdeckt = z.copy(kapitel=k.copy(gold=k.gold.copy(entdeckt=true)))
        val optionen = entdeckt.truppenring(ziel).optionen
        assertEquals(listOf("Berittener Ritter","Pyromane"),optionen.map { it.titel })
        val option = optionen.first()
        assertEquals("Berittener Ritter",option.titel)
        assertEquals(Auftrag(Vorgang.EINHEIT,1,ecke=ziel,fahrzeug=Fahrzeug.RITTER),option.einheit)
        for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT)) {
            val alt = z.copy(kapitel=k.copy(standard=standard))
            assertEquals(listOf("Pyromane"),alt.truppenring(ziel).optionen.map { it.titel })
            val neu = z.copy(kapitel=k.copy(standard=standard,bauten=listOf(k.bau(1).copy(modern=true))))
            assertEquals(listOf("Panzer","Pyromane"),neu.truppenring(ziel).optionen.map { it.titel })
        }
        assertTrue(entdeckt.truppenring(KartenEcke(4,0)).optionen.isEmpty())
    }

    @Test fun wirtschaftUndMilitaerTeilenSichDenRingMitDenJeweiligenVorraeten() {
        val z = spiel()
        val ort = KartenOrt.Ecke(KartenEcke(2, 0))
        val wirtschaft = KartenEbenen()
        val beide = wirtschaft.umschalten(KartenAnsicht.MILITAERISCH)
        val bau = z.kapitelBauauswahl(ort)
        val truppen = z.truppenring(ort.position)
        assertTrue(bau.optionen.isNotEmpty() && truppen.optionen.isNotEmpty())
        assertEquals(bau, z.kapitelOrtsring(ort, wirtschaft))
        assertEquals(truppen, z.kapitelOrtsring(ort, beide.umschalten(KartenAnsicht.WIRTSCHAFTLICH)))
        val ring = z.kapitelOrtsring(ort, beide)
        assertEquals(bau.optionen + truppen.optionen, ring.optionen)
        assertEquals(bau.bauvorrat, ring.vorratFuer(bau.optionen.first()))
        assertEquals(truppen.bauvorrat, ring.vorratFuer(truppen.optionen.first()))
    }

    @Test fun bankmodelleUndBauringFolgenDemGeldstandard() {
        val z=spiel()
        val feld=KartenOrt.Feld(angrenzendeFelder(KartenEcke(0,0))[1])
        fun bank(standard: Standard) = z.copy(kapitel=z.kapitel!!.copy(standard=standard))
            .kapitelBauauswahl(feld).optionen.singleOrNull { it.neubau?.bau?.typ==GESCHAEFTSBANK }?.neubau?.bau
        assertNull(Standard.ROHSTOFF.zentralbankModell)
        assertNull(bank(Standard.ROHSTOFF))
        assertEquals(SpielbrettModellAsset.MUENZPRAEGER,Standard.GOLDSTANDARD.zentralbankModell)
        val kipper=requireNotNull(bank(Standard.GOLDSTANDARD))
        assertEquals("Kipper & Wigger",kipper.name)
        assertEquals(SpielbrettModellAsset.BANK,kipper.modell())
        assertEquals(holzbau,kipper.baukosten())
        assertEquals(SpielbrettModellAsset.ZENTRALBANK,Standard.FIAT.zentralbankModell)
        val filiale=requireNotNull(bank(Standard.FIAT))
        assertEquals("Geschäftsbank",filiale.name)
        assertEquals(SpielbrettModellAsset.GESCHAEFTSBANK,filiale.modell())
        assertEquals(GESCHAEFTSBANK.kosten,filiale.baukosten())
    }

    @Test fun bauringZeigtBahnhofErstMitEigenerReichszentrale() {
        val z=spiel()
        val k=z.kapitel!!
        val ziel=KartenOrt.Ecke(KartenEcke(2,0))
        fun bahnhof(stand: Kapitelstand) = z.copy(kapitel=stand).kapitelBauauswahl(ziel)
            .optionen.singleOrNull { it.neubau?.bau?.typ==BAHNHOF }?.titel
        assertEquals("Marktplatz",bahnhof(k))
        val gold=k.copy(standard=Standard.GOLDSTANDARD)
        assertNull(bahnhof(gold))
        assertEquals("Bahnhof",bahnhof(gold.copy(bauten=listOf(k.bau(1).copy(typ=HAUPTBAHNHOF,modern=true)))))
    }

    @Test fun kriegsschiffAufSeeIstImRingAufDemBrettUndInDerMilitaerkarteErreichbar() {
        val z = spiel()
        val k = z.kapitel!!
        val welt = z.karte!!.let { karte -> karte.copy(gelaendefelder=karte.hexagon.felder()
            .filter { f -> f.ecken().all { it.y<=0 } }.map { GelaendeFeld(it,GelaendeTyp.EBENE) }) }
        val hafen = k.bau(1).copy(typ=HAFEN,modern=true,lager=Fahrzeug.KRIEGSSCHIFF.truppenkosten)
        val start = z.copy(karte=welt,kapitel=k.copy(standard=Standard.GOLDSTANDARD,bauten=listOf(hafen)))
        val see = KartenEcke(1,2)
        val option = start.truppenring(see).optionen.single()
        assertEquals("Kriegsschiff",option.titel)
        val neu = KapitelRegeln.schritt(start,start.auftrag(requireNotNull(option.einheit))).zustand
        val kante = KartenKante.zwischen(hafen.ecke!!,see)
        assertEquals(KartenOrt.Kante(kante),option.einheit!!.kartenziel(start.kapitel!!))
        val weiter = KartenEcke(3,2)
        val fahrt = Auftrag(Vorgang.MARSCH,3,ecke=weiter,via=listOf(see),fahrzeug=Fahrzeug.KRIEGSSCHIFF)
        assertEquals(KartenOrt.Kante(KartenKante.zwischen(see,weiter)),fahrt.kartenziel(neu.kapitel!!))
        assertEquals(Fahrzeug.KRIEGSSCHIFF,neu.kapitel!!.truppenorte(welt).getValue(KartenOrt.Kante(kante)).single().mittel)
        val brett = neu.kapitelbrett()
        val geo = berechneSpielbrettGeometrie(welt.hexagon)
        val plan = geo.gleisplan(brett)
        val ziel = erstelleBauwerkHoverZiele(brett,geo,plan).single { it.typ.form==SpielObjektForm.KRIEGSSCHIFF }
        assertEquals(KartenOrt.Kante(kante),ziel.kartenOrt())
        val punkt = militaerkarte(brett,geo,plan,null).standorte.single { it.truppenfarbe!=null }.ort
        assertEquals(punkt.x,ziel.infoPosition.x,.001f)
        assertEquals(punkt.z,ziel.infoPosition.z,.001f)
    }

    @Test fun truppenTrefferUndMarkierungFolgenDerEckeUndWeichenAmBauAufDieAnmarschkanteAus() {
        val z = spiel()
        val k = z.kapitel!!
        val ich = z.aktiverSpieler!!
        val welt = z.karte!!
        val geo = berechneSpielbrettGeometrie(welt.hexagon)
        val frei = KartenEcke(2,0)
        val markt = KartenEcke(0,0)
        val letzte = KartenKante.zwischen(frei,markt)
        val panzer = Truppe(3,ich,Fahrzeug.PANZER,frei,kante=letzte)
        val stapel = listOf(panzer,panzer.copy(id=4,kante=KartenKante.zwischen(frei,KartenEcke(1,1))))
        val aufEcke = k.copy(truppen=stapel)
        assertEquals(stapel,aufEcke.truppenorte(welt)[KartenOrt.Ecke(frei)])
        val brett = z.copy(kapitel=aufEcke).kapitelbrett()
        assertTrue(brett.kantenObjekte.none { it.typ.form==SpielObjektForm.PANZER })
        assertEquals(frei,brett.eckObjekte.single { it.typ.form==SpielObjektForm.PANZER }.position)
        fun pruefe(modell: Spielbrett3DModell, ort: KartenOrt, punkt: BrettPunkt) {
            val plan = geo.gleisplan(modell)
            val ziel = erstelleBauwerkHoverZiele(modell,geo,plan).single { it.typ.form==SpielObjektForm.PANZER }
            assertEquals(ort,ziel.kartenOrt())
            assertEquals(punkt.x,ziel.infoPosition.x,.001f)
            assertEquals(punkt.z,ziel.infoPosition.z,.001f)
            assertEquals(punkt,militaerkarte(modell,geo,plan,null).standorte.single { it.truppenfarbe!=null }.ort)
        }
        pruefe(brett,KartenOrt.Ecke(frei),geo.punkt(frei)!!)
        val gegner = SpielerId("B")
        val t = panzer.copy(ecke=markt,belagert=1,rest=2)
        val belagerung = k.copy(bauten=listOf(k.bau(1).copy(besitzer=gegner)),
            truppen=listOf(t),kriege=listOf(Krieg(ich,gegner)))
        assertEquals(listOf(t),belagerung.truppenorte(welt)[KartenOrt.Kante(letzte)])
        val versetzt = z.copy(spieler=z.spieler+Spieler(gegner,"Bert"),kapitel=belagerung).kapitelbrett()
        val figur = versetzt.kantenObjekte.single { it.typ.form==SpielObjektForm.PANZER }
        val punkt = figur.truppenpunkt(geo.punkt(letzte.anfang)!!,geo.punkt(letzte.ende)!!)!!
        assertNotEquals(geo.punkt(markt),punkt)
        pruefe(versetzt,KartenOrt.Kante(letzte),punkt)
        assertTrue(belagerung.blockiert(belagerung.bau(1)))
        assertTrue(versetzt.eckObjekte.any { it.position==markt && it.typ.zeigtSpielername })
    }

    @Test fun betriebsringZeigtDenZugplanUndUnterscheidetAusfaelle() {
        val z = spiel()
        val k = z.kapitel!!
        val b = k.bau(2)
        val plan = z.kapitelZugplan()
        assertEquals("Ring 1 · 1/2 Läufe",k.ringstatus(b,plan,1))
        assertEquals("Ring 1 · max. 2 Läufe",k.ringstatus(b,null,null))
        assertEquals("Produktion pausiert",k.ringstatus(b.copy(pausiert=true),plan,1))
        assertEquals("Kein Ertrag bis zur Reparatur",k.ringstatus(b.copy(zerstoert=true),plan,1))
        assertEquals("Unversorgt",k.ringstatus(b,plan.copy(versorgung=mapOf(1 to false)),1))
        assertEquals("Kein Anschluss",k.copy(bauten=listOf(b)).ringstatus(b,plan,1))
    }

    @Test fun grubenringUnterscheidetFehlendeReichweiteUndFehlendeFahrt() {
        val k = spiel().kapitel!!
        val mitte = KartenEcke(0,0)
        val felder = KartenHexagon(radius=9).felder()
        val fern = Bau(3,k.bau(1).besitzer,GOLDMINE,feld=felder.first { mitte.ring(it)==9 })
        val nah = fern.copy(feld=felder.first { mitte.ring(it)==7 })
        assertEquals("Kutsche · 2 Felder zu weit",k.ringstatus(fern,null,null))
        assertEquals("In Reichweite · Kutsche verbinden",k.ringstatus(nah,null,null))
        val angeschlossen = k.copy(bauten=k.bauten+nah,fahrten=listOf(Fahrt(1,3,Fahrzeug.KUTSCHE)))
        assertEquals("Fernanschluss · max. 1 Lauf",angeschlossen.ringstatus(nah,null,null))
    }

    @Test fun marschvorschauZaehltDieSechsGeschuetztenFelderNurNachGewonnenemKampf() {
        val z = spiel()
        val ich = z.aktiverSpieler!!
        val bert = SpielerId("B")
        val ziel = KartenEcke(2,0)
        val k = z.kapitel!!
        val markt = k.bau(1).copy(lager=mapOf(Rohstoff.NAHRUNG to 5))
        val felder = angrenzendeFelder(ziel).mapIndexed { i,f -> Bau(i+10,ich,ACKERBAU,feld=f) }
        val ritter = (3..5).map { Truppe(it,ich,Fahrzeug.RITTER,KartenEcke(0,0)) }
        val krieg = z.copy(spieler=z.spieler+Spieler(bert,"Bert"),
            kapitel=k.copy(kriege=listOf(Krieg(ich,bert)),reiche=k.reiche+(bert to Reich()),
                truppen=ritter+Truppe(6,bert,Fahrzeug.RITTER,ziel),bauten=listOf(markt)+felder))
        assertTrue(krieg.marschvorschau(ritter.first(),KartenOrt.Ecke(ziel),1).bewacht.isEmpty())
        val sieg = krieg.marschvorschau(ritter.first(),KartenOrt.Ecke(ziel))
        assertEquals("",sieg.fehler)
        assertEquals(felder,sieg.bewacht)
        assertEquals("3 gegen 1 von Bert · Übrig bleiben 3 eigene und 0 feindliche Einheiten.",sieg.kampf)
        val danach=KapitelRegeln.schritt(krieg,krieg.auftrag(sieg.auftrag!!)).zustand
        assertTrue(danach.kriegsbericht(ich).single().text.startsWith("3 gegen 1"))
        assertEquals(3,danach.kapitelbrett().eckObjekte.single { it.position==ziel }.typ.truppenanzahl)

        val frieden=krieg.copy(kapitel=krieg.kapitel!!.copy(kriege=emptyList()))
        assertEquals("Kein Kampf · 1 Ritter von Bert · Getrennte Gruppen",
            frieden.marschvorschau(ritter.first(),KartenOrt.Ecke(ziel)).kampf)
        val eigene=z.copy(kapitel=k.copy(truppen=ritter+Truppe(6,ich,Fahrzeug.RITTER,ziel)))
        assertEquals("3 + 1 = 4 eigene Ritter",eigene.marschvorschau(ritter.first(),KartenOrt.Ecke(ziel)).kampf)
    }

    @Test fun stapelAmMarktTrennenParteienUndZeigenDieAnzahlAuchBeiGleicherAnmarschkante() {
        val z=spiel()
        val ich=z.aktiverSpieler!!
        val bert=SpielerId("B")
        val k=z.kapitel!!
        val ort=k.bau(1).ecke!!
        val kante=KartenKante.zwischen(ort,KartenEcke(2,0))
        val gruppe=(3..5).map { Truppe(it,ich,Fahrzeug.RITTER,ort,kante=kante) }
        val fremd=Truppe(6,bert,Fahrzeug.RITTER,ort,kante=kante)
        val stand=z.copy(spieler=z.spieler+Spieler(bert,"Bert"),
            kapitel=k.copy(reiche=k.reiche+(bert to Reich()),truppen=gruppe+fremd))
        val wahl=stand.kapitel!!.truppenorte(z.karte!!)
        assertEquals(2,wahl.size)
        assertEquals(gruppe,wahl[KartenOrt.Kante(kante)])
        val brett=stand.kapitelbrett()
        val geo=berechneSpielbrettGeometrie(brett.hexagon)
        val figuren=erstelleBauwerkHoverZiele(brett,geo,geo.gleisplan(brett)).mapNotNull { it.typ.truppenschild(it.kartenOrt(),
            stand.spieler.associate { s -> s.id.wert to s.name }) }
        assertEquals(wahl.keys,figuren.map { it.ort }.toSet())
        assertEquals(mapOf("Anna" to 3,"Bert" to 1),figuren.associate { it.besitzer to it.typ.truppenanzahl })
        assertEquals(2,figuren.map { it.typ.farbe }.distinct().size)
    }

    @Test fun marschvorschauWarntNurVorNeuenRuinenUndStimmtMitDemBrettUeberein() {
        val z = spiel()
        val ich = z.aktiverSpieler!!
        val bert = SpielerId("B")
        val panzer = Truppe(3,ich,Fahrzeug.PANZER,KartenEcke(0,0))
        val ziel = KartenEcke(2,0)
        val felder = angrenzendeFelder(KartenKante.zwischen(panzer.ecke,ziel))
        val k = z.kapitel!!
        val markt = k.bau(1).copy(lager=mapOf(Rohstoff.DIESEL to 2))
        val krieg = z.copy(spieler=z.spieler+Spieler(bert,"Bert"),
            kapitel=k.copy(kriege=listOf(Krieg(ich,bert)),reiche=k.reiche+(bert to Reich()),truppen=listOf(panzer),
                bauten=listOf(markt,Bau(4,bert,ACKERBAU,feld=felder.first()),Bau(5,bert,BRAUEREI,feld=felder.last(),zerstoert=true))))
        val v = krieg.marschvorschau(panzer,KartenOrt.Ecke(ziel))
        assertEquals("",v.fehler)
        assertEquals(listOf(4),v.schaeden.map { it.id })
        val neu = KapitelRegeln.schritt(krieg,krieg.auftrag(requireNotNull(v.auftrag))).zustand
        assertEquals(2,neu.kapitelbrett().feldObjekte.count { it.typ.zustand==ObjektDarstellungsZustand.ZERSTOERT })
    }

    @Test fun truppenaktionenAmFremdenGebaeudeNutzenNurBerechtigteEinheiten() {
        val z = spiel()
        val ich = z.aktiverSpieler!!
        val bert = SpielerId("B")
        val feld = angrenzendeFelder(KartenEcke(2,0)).first()
        val hof = Bau(5,bert,VIEHHOF,feld=feld)
        val lager = hof.copy(typ=LAGER,lager=mapOf(Rohstoff.GOLD to 2))
        val ritter = Truppe(3,ich,Fahrzeug.RITTER,KartenEcke(2,0))
        val k = z.kapitel!!.copy(kriege=listOf(Krieg(ich,bert)),fahrten=listOf(Fahrt(6,5,Fahrzeug.KUTSCHE)),
            truppen=listOf(ritter,ritter.copy(id=4,ecke=KartenEcke(-4,0))))
        assertNull(z.angriff(hof))
        val krieg = z.copy(kapitel=k)
        assertEquals(listOf(Vorgang.EROBERN,Vorgang.ZERSTOEREN),krieg.angriffe(hof,ritter).map { it.art })
        assertEquals(listOf(Vorgang.PLUENDERN,Vorgang.ZERSTOEREN),krieg.angriffe(lager,ritter).map { it.art })
        assertTrue(krieg.angriffe(hof.copy(zerstoert=true),ritter).isEmpty())
        assertEquals("Erobern",krieg.angriff(hof)!!.titel)
        assertEquals(listOf(ritter),krieg.angriff(hof)!!.truppen)
        assertEquals("Plündern",krieg.angriff(lager)!!.titel)
        assertEquals(listOf(ritter),krieg.angriff(lager)!!.truppen)
        assertTrue(krieg.angriff(lager,ritter.copy(gepluendert=z.rundenzähler))!!.truppen.isEmpty())
        assertTrue(krieg.angriff(lager.copy(lager=emptyMap()))!!.hinweis!!.contains("leer"))
    }

    @Test fun serientippsLesenDenAktuellenWertUndBeachtenBeideGrenzen() {
        var n=1
        val plus={ mengenschritt({ n },101,true) { n=it } }
        val minus={ mengenschritt({ n },101,false) { n=it } }
        repeat(79) { plus() }
        assertEquals(80,n)
        repeat(30) { plus() }
        assertEquals(101,n)
        repeat(110) { minus() }
        assertEquals(1,n)
        mengenschritt({ Int.MAX_VALUE },Int.MAX_VALUE,true) { fail("Überlauf") }
    }

    @Test fun marktVorschauZaehltAuchDieGeplanteProduktion() {
        val z=spiel()
        val k=requireNotNull(z.kapitel)
        val w=Tauschwahl(Rohstoff.BRETTER,Rohstoff.ZIEGEL)
        val vorrat=z.planbarerVorrat(k.marktwaren(Marktart.TAUSCH).toSet())
        assertEquals(2,vorrat[w.geben])
        for (menge in listOf(1,2,3,80,10_000)) {
            val a=w.angebot(menge,15,null)
            assertEquals(z.marktFehler(a),z.marktFehler(a,vorrat))
        }
        val handel=k.copy(handel=Tauschbuch(kurse=listOf(Kurs(w.geben,Bruch.von(4),w.nehmen,Bruch.von(2)))))
        val paket=requireNotNull(handel.paket(w,1))
        for (menge in listOf(1,5,10_000,Int.MAX_VALUE)) {
            assertEquals(handel.paket(w,menge),paket.mal(menge))
        }
    }

    @Test fun handelTrenntTauschmengenStegpaketeUndGeldpreise() {
        val z = spiel()
        val k = z.kapitel!!
        val ich = z.aktiverSpieler!!
        val w = Tauschwahl(Rohstoff.BRETTER,Rohstoff.ZIEGEL)
        assertEquals(w.nehmen,w.waehle(w.geben,false).geben)
        assertNull(z.marktFehler(w.angebot(2,3,null)))
        assertNotNull(z.marktFehler(w.angebot(3,3,null)))
        val kurs = Kurs(w.geben,Bruch.von(4),w.nehmen,Bruch.von(2))
        assertEquals(25 to 10,k.copy(handel=Tauschbuch(kurse=listOf(kurs))).paket(w,5))
        assertEquals(5,w.stegauftrag(1,5).menge)
        assertEquals(listOf(Marktart.TAUSCH),k.marktarten(false))
        assertEquals(listOf(Marktart.STEG),k.marktarten(true))
        val steg=Bau(21,ich,HAFEN,ecke=KartenEcke(4,0))
        val gold=k.copy(standard=Standard.GOLDSTANDARD,bauten=k.bauten+steg)
        assertEquals(listOf(Marktart.HAFEN),gold.marktarten(true))
        assertEquals(listOf(Marktart.KAUF,Marktart.VERKAUF),gold.marktarten(false))
        assertTrue(gold.marktwaren(Marktart.TAUSCH).isEmpty())
        assertNull(gold.paket(w,1))
        val fiat=k.copy(standard=Standard.FIAT)
        assertEquals(listOf(Marktart.HAFEN),fiat.marktarten(true))
        assertEquals(listOf(Marktart.KAUF,Marktart.VERKAUF),fiat.marktarten(false))
        assertTrue(Rohstoff.GOLD in k.marktwaren(Marktart.TAUSCH))
        assertFalse(Rohstoff.GOLD in k.marktwaren(Marktart.STEG))
        assertFalse(Rohstoff.GOLD in gold.marktwaren(Marktart.STEG))
        val import = w.copy(nehmen=Rohstoff.GOLD)
        assertNull(k.paket(import,2))
        val markt = k.copy(handel=Tauschbuch(kurse=listOf(kurs.copy(b=Rohstoff.GOLD))))
        assertNull(markt.paket(import,2))
        assertNull(markt.paket(import.waehle(Rohstoff.GOLD,true),1))
        assertNull(k.copy(handel=Tauschbuch(kurse=listOf(kurs))).paket(w,Int.MAX_VALUE))
        assertFalse(Rohstoff.EISEN in k.marktwaren(Marktart.TAUSCH))
        assertFalse(Rohstoff.GOLD in fiat.marktwaren(Marktart.TAUSCH))
        assertTrue(Rohstoff.GOLD in fiat.marktwaren(Marktart.VERKAUF))
    }

    @Test fun gesperrteMengenUndGemittelteKurseBleibenGanzzahlig() {
        val kurs=Kurs(Rohstoff.BRETTER,Bruch.von(5,2),Rohstoff.ZIEGEL,Bruch.von(5,3))
        assertEquals(6 to 4,kurs.ganzeMengen(7))
        assertEquals(2 to 3,kurs.umkehren().ganzeMengen(1))
        assertEquals(9 to 6,(6 to 4).mengenAendern(false,6,true))
        assertEquals(6 to 6,(6 to 4).mengenAendern(false,6,false))
        assertEquals(3 to 2,(6 to 4).mengenAendern(true,3,true))
        assertNull(kurs.copy(x=Bruch.von(Long.MAX_VALUE)).ganzeMengen(1))
        assertEquals(1 to Int.MAX_VALUE,(1 to Int.MAX_VALUE).mengenAendern(true,2,true))
    }

    @Test fun nachGegenangebotMuessenBeideDieNeuenMengenBestaetigen() {
        val a = SpielerId("A")
        val b = SpielerId("B")
        val angebot = Tauschwahl(Rohstoff.BRETTER,Rohstoff.ZIEGEL).angebot(4,2,b)
        val ursprung = Tauschgespraech(angebot,direkt=true,ersteFreigabe="AA")
        assertTrue(ursprung.partnerAmZug)
        val gegen = ursprung.aendern().copy(entwurf=angebot.copy(menge=3))
        assertTrue(gegen.ersteFreigabe.isEmpty())
        assertTrue(gegen.partnerAmZug)
        val neu = gegen.copy(ersteFreigabe="BB")
        assertFalse(neu.partnerAmZug)
        val fertig = neu.auftrag("A2",false)
        assertEquals(Vorgang.DIREKTTAUSCH,fertig.vorgang)
        assertEquals("A2",fertig.unterschrift)
        assertEquals("BB",fertig.gegenzeichnung)
        assertEquals(3,fertig.menge)
        val g = Gebot(12,a,1,angebot.copy(unterschrift="AA"))
        val empfang = Tauschgespraech(g.gegenangebot(),bezug=g,annahme=true)
        assertEquals(Auftrag(Vorgang.ANNEHMEN,12,unterschrift="B"),empfang.auftrag("B",false))
        assertEquals(g.gegenangebot().copy(unterschrift="B"),empfang.aendern().auftrag("B",false))
    }

    @Test fun reichweiteZaehltVolleFolgerundenAbZugende() {
        val l = Versorgungsluecke(setOf(1),Rohstoff.NAHRUNG,2,1,3,2)
        assertTrue(l.reichweite(4).contains("Ab Runde 7"))
        assertTrue(l.copy(runden=0).reichweite(4).contains("nächste Runde (5)"))
        assertTrue(l.copy(runden=1).reichweite(4).contains("Ab Runde 6"))
    }

    @Test fun finanzenSindErstAbGoldstandardZugaenglich() {
        assertEquals("noch kein allgemeines Tauschmittel entdeckt",Standard.ROHSTOFF.finanzHinweis())
        assertNull(Standard.GOLDSTANDARD.finanzHinweis())
        assertNull(Standard.FIAT.finanzHinweis())
    }

    @Test fun standortZeigtRingeUndFehlendeVorkommen() {
        assertTrue(Standortbewertung(1,1,1,true).urteil().contains("Guter Standort"))
        assertTrue(Standortbewertung(null,1,1,false).urteil().contains("Kein Wald"))
        assertTrue(Standortbewertung(1,null,1,false).urteil().contains("Kein Lehm"))
        assertTrue(Standortbewertung(2,2,2,true).urteil().contains("außen"))
    }

    @Test fun vorschauZeigtBeideRingeUndNurBaubareRestgebaeude() {
        var z = erstelleSchnellspiel(42)
        val ich = z.aktiverSpieler!!
        z = z.kapitelsicht(ich)
        val platz = z.startvorschlag()!!
        val brett = z.kapitelbrett().mitStartauswahl(z,ich,platz.ecke,null)
        assertEquals(setOf(1,2),brett.wirtschaftsringe.map { it.faktor }.toSet())
        assertTrue(z.kapitel!!.bauten.isEmpty())
        val start = z.startring(KartenOrt.Ecke(platz.ecke))
        val eintraege = bauringEintraege(start.optionen)
        assertEquals(7,eintraege.size)
        assertTrue(eintraege.all { it.gruppe==null && it.option.auftrag==null && it.option.start?.anzahl==1 })
        assertEquals(6,eintraege.count { it.option.start!!.auftrag==null })
        val markt = eintraege.mapNotNull { it.option.start!!.auftrag }.single()
        assertEquals(BAHNHOF,markt.bau)
        z = KapitelRegeln.schritt(z,z.auftrag(markt)).zustand
        for ((typ,feld) in platz.felder) {
            val auswahl = z.startring(KartenOrt.Feld(feld)).optionen.map { it.start!!.auftrag!! }
            assertTrue(auswahl.all { it.bau in gruendung })
            val schritt = auswahl.single { it.bau==typ }
            z = KapitelRegeln.schritt(z,z.auftrag(schritt)).zustand
            assertTrue(z.startmenue(null,feld).auftraege.isEmpty())
            assertFalse(typ in z.rundeNullRestbestand!!.getValue(ich))
        }
        assertEquals(mapOf(Rohstoff.NAHRUNG to 6),z.spieler.first().rohstoffe)
        assertTrue(z.kapitel!!.fahrten.isEmpty())
    }
}
