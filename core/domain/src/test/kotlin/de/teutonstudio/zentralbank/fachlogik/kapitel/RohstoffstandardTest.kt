package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RohstoffstandardTest {
    private val a = SpielerId("A")
    private val b = SpielerId("B")
    private val ecke = KartenEcke(0,0)
    private val steg = Bau(1,a,HAFEN,ecke=ecke,lager=mapOf(STAMM to 2,ZIEGEL to 12))
    private val markt = Bau(1,a,BAHNHOF,ecke=ecke,lager=mapOf(NAHRUNG to 1,STAMM to 1,BRETTER to 2,ZIEGEL to 1))
    private val grube = Bau(2,a,GOLDMINE,feld=angrenzendeFelder(KartenEcke(10,0)).first(),grubengold=30)
    private val handel = Auftrag(STEGTAUSCH,1,geben=ZIEGEL,nehmen=GOLD,menge=2)
    private val inland = Tauschbuch().buchen(Tausch(0,0,GOLD,1,ZIEGEL,3),true).aktualisieren(0,0,true)
    private val hex = KartenHexagon(radius=10)
    private val basis = SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),
        karte=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) }),
        zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        kapitel=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),nummer=100))
    private fun spiel(vararg bauten: Bau) = basis.copy(kapitel=basis.kapitel!!.copy(bauten=bauten.toList()))
    private fun SpielZustand.tue(auftrag: Auftrag): SpielZustand {
        val schritt = KapitelRegeln.schritt(this,this.auftrag(auftrag))
        val e = schritt.ereignisse.single() as KapitelGebucht
        val gespeichert = Json.encodeToString(KapitelGebucht.serializer(),e)
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,Json.decodeFromString(KapitelGebucht.serializer(),gespeichert)))
        return schritt.zustand
    }
    private fun SpielZustand.ausblick() = goldausblick(kapitelZugplan())!!

    private fun SpielZustand.alterSteghandel(auftrag: Auftrag): SpielZustand {
        val alt=KapitelGebucht(requireNotNull(aktiverSpieler),requireNotNull(zugStatus).zugId,auftrag,
            eigenversorgung=true,netzversorgung=true,lagerpruefungAmEnde=true,stammverbrauch=true,
            stammverbrauchGrossmarkt=true,betreuungskosten=true,doppelterGoldaufschlag=true,gekuerzteTauschkurse=true)
        val gespeichert=Json.encodeToString(KapitelGebucht.serializer(),alt)
        return KapitelRegeln.anwenden(this,Json.decodeFromString<KapitelGebucht>(gespeichert))
    }

    @Test fun stegSperrtGoldInBeidenRichtungenAuchMitInlandskursUndVorrat() {
        val ort=steg.copy(lager=steg.lager+(GOLD to 4))
        val k=basis.kapitel!!.copy(bauten=listOf(ort),handel=inland,gold=Goldbilanz(entdeckt=true))
        val z=basis.copy(kapitel=k)
        for ((von,nach) in listOf(ZIEGEL to GOLD,GOLD to ZIEGEL)) {
            assertNotNull(k.handel.kurs(von,nach))
            assertNull(k.stegpaket(von,nach,1))
            val fehler=assertThrows(IllegalArgumentException::class.java) {
                z.tue(handel.copy(geben=von,nehmen=nach,menge=1))
            }
            assertTrue(fehler.message.orEmpty().contains("Goldhandel"))
        }
    }

    @Test fun alterGoldverlaufTrenntSpielerFoerderungUndSteghandelUeberDenRundenwechsel() {
        val zweiter=steg.copy(id=3,besitzer=b,ecke=KartenEcke(-8,0),lager=mapOf(GOLD to 4,STAMM to 2))
        val z=basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg,grube,zweiter),handel=inland))
        val plan=z.ausblick()
        assertEquals(1L,plan.ausstehend[a])
        assertEquals(0L,plan.ausstehend[b])
        assertEquals(Goldwerte(bestand=30),z.goldrunden().single().spieler[a])
        val eingefuehrt=z.alterSteghandel(handel)
        assertEquals(Goldwerte(bestand=32,importiert=2),eingefuehrt.goldrunden().single().spieler[a])
        val weiter=eingefuehrt.tue(Auftrag(ENDE))
        assertEquals(Goldwerte(bestand=33,ertrag=1,importiert=2),weiter.goldrunden().single().spieler[a])
        assertNull(weiter.ausblick().ausstehend[a])
        assertEquals(0L,weiter.ausblick().ausstehend[b])
        val export=weiter.alterSteghandel(handel.copy(id=3,geben=GOLD,nehmen=ZIEGEL,menge=1))
        val werte=export.goldrunden().single().spieler
        assertEquals(Goldwerte(bestand=1,exportiert=3),werte[b])
        assertEquals(-1L,werte.values.sumOf { it.handelssaldo })
        val folge=export.tue(Auftrag(ENDE))
        assertEquals(listOf(0,1),folge.goldrunden().map { it.runde })
        assertEquals(werte,folge.goldrunden().first().spieler)
        assertEquals(Goldwerte(bestand=33),folge.goldrunden().last().spieler[a])
        assertEquals(Goldwerte(bestand=1),folge.goldrunden().last().spieler[b])
        val k=folge.kapitel!!
        assertEquals(k,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),k)))
    }

    @Test fun altbestandFuenfStegpaketeBuchenAchtzigEisenUndFuenfzehnGoldZumVerhaeltnisSechzehnZuDrei() {
        val voll=mapOf(EISEN to 20)
        val speicher=angrenzendeFelder(ecke).take(3).mapIndexed { i,f -> Bau(i+2,a,LAGER,feld=f,lager=voll) }
        val buch=Tauschbuch(kurse=listOf(Kurs(EISEN,Bruch.von(14),GOLD,Bruch.von(3))))
        val z=basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg.copy(lager=voll))+speicher,
            gold=Goldbilanz(entdeckt=true),handel=buch))
        val tausch=handel.copy(geben=EISEN,menge=5)
        val neu=z.alterSteghandel(tausch)
        val k=neu.kapitel!!
        assertEquals(tausch.copy(menge=80,gegenmenge=15),k.reiche.getValue(a).zugbuch.single())
        assertEquals(0,k.bauten.sumOf { it.lager.getOrDefault(EISEN,0) })
        assertEquals(15,k.bau(1).lager[GOLD])
        assertEquals(15L,neu.goldrunden().single().spieler.getValue(a).importiert)
        assertEquals(80L,k.handel.volumen[EISEN])
        assertEquals(80L,k.handel.goldwaren[EISEN])
        assertEquals(15L,k.handel.kilo)
        val gespeichert=Json.decodeFromString<Tauschbuch>(Json.encodeToString(Tauschbuch.serializer(),k.handel))
        assertEquals(Tausch(0,1,EISEN,16,GOLD,3,1),gespeichert.fenster.single())
        assertEquals(Kurs(EISEN,Bruch.von(16),GOLD,Bruch.von(3)),neu.tue(Auftrag(ENDE)).kapitel!!.handel.kurs(EISEN,GOLD))

        val alt=KapitelGebucht(a,1,tausch,doppelterGoldaufschlag=true)
        assertFalse("gekuerzteTauschkurse" in Json.encodeToString(KapitelGebucht.serializer(),alt))
        val frueher=KapitelRegeln.anwenden(z,alt).kapitel!!
        assertEquals(Tausch(0,1,EISEN,80,GOLD,15,1),frueher.handel.fenster.single())
        assertEquals(mapOf(GOLD to 15),k.bau(1).frischGeliefert)
        assertEquals(k.bauten.map { it.copy(frischGeliefert=emptyMap()) },frueher.bauten)
    }

    @Test fun eigenerGoldbestandEnthaeltGrubeUeberhangUndFremdverwahrteEinlagenGenauEinmal() {
        val bank=Bau(3,b,GESCHAEFTSBANK,feld=angrenzendeFelder(ecke).first(),einlagen=mapOf(a to 7,b to 1))
        val k=spiel(steg.copy(lager=mapOf(GOLD to 4)),grube,bank).kapitel!!.copy(
            reiche=mapOf(a to Reich(ueberhang=5),b to Reich()))
        val werte=k.goldrunde(3).spieler
        assertEquals(Goldwerte(bestand=46),werte[a])
        assertEquals(Goldwerte(bestand=1),werte[b])
        assertEquals(k.spielergold(),werte.values.sumOf { it.bestand })
    }

    @Test fun alterGoldhandelBehaeltSeinenPreisBeimLadenUndErlaubtKeineNeuenPakete() {
        val z=basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg),handel=inland))
        val alt=KapitelGebucht(a,1,handel)
        val gespeichert=Json.encodeToString(KapitelGebucht.serializer(),alt)
        assertFalse("doppelterGoldaufschlag" in gespeichert)
        val k=KapitelRegeln.anwenden(z,Json.decodeFromString<KapitelGebucht>(gespeichert)).kapitel!!
        assertEquals(4,k.bau(1).lager[ZIEGEL])
        assertEquals(8,k.reiche.getValue(a).zugbuch.single().menge)
        assertNull(k.stegpaket(ZIEGEL,GOLD,1))
        val kurs=Kurs(GOLD,Bruch.von(3,2),ZIEGEL,Bruch.von(3))
        assertEquals(7 to 6,kurs.steg())
        assertEquals(10 to 3,kurs.umkehren().steg())
    }

    @Test fun altbestandImportErhoehtDenBestandAbFolgerundeUndBeschleunigtDiePrognose() {
        val z = basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg,grube),gold=Goldbilanz(anfang=30),handel=inland))
        val neu = z.alterSteghandel(handel)
        val k = neu.kapitel!!
        assertEquals(mapOf(STAMM to 2,ZIEGEL to 2,GOLD to 2),k.bau(1).lager)
        assertEquals(32L,k.gesamtgold())
        assertEquals(0L,k.gold.foerderung)
        assertEquals(30L,k.gold.anfang)
        assertEquals(13L,k.handel.volumen[ZIEGEL])
        assertEquals(3L,k.handel.kilo)
        assertEquals(handel.copy(menge=10,gegenmenge=2),k.reiche.getValue(a).zugbuch.single())
        assertFalse(ZIEGEL in neu.ausblick().fehlendeWaren)
        assertEquals(z.ausblick().rundenBisGrenze!!-2,neu.ausblick().rundenBisGrenze)
        val zweiter = neu.tue(Auftrag(ENDE))
        assertEquals(neu.ausblick().rundenBisGrenze,zweiter.ausblick().rundenBisGrenze)
        val ende = zweiter.tue(Auftrag(ENDE)).kapitel!!
        assertEquals(33L,ende.gold.anfang)
        assertEquals(Bruch.von(1,30),ende.gold.proben.single())
        assertEquals(Bruch.von(1,4),ende.handel.goldpreise()[ZIEGEL])
    }

    private val ziegeltausch=Auftrag(STEGTAUSCH,1,geben=ZIEGEL,nehmen=LEHM,menge=2)
    private val lehmkurs=Tauschbuch().buchen(Tausch(0,0,LEHM,1,ZIEGEL,4),true).aktualisieren(0,0,true)

    @Test fun stegBegrenztRichtungAuftraegeVorratUndKapitel() {
        assertThrows(IllegalArgumentException::class.java) { spiel(steg).tue(ziegeltausch) }
        val z = basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg.copy(lager=mapOf(ZIEGEL to 15))),handel=lehmkurs))
        val voll = z.tue(ziegeltausch).tue(ziegeltausch.copy(menge=1))
        assertEquals(3,voll.kapitel!!.bau(1).lager[LEHM])
        assertEquals(1,voll.kapitel.stegAuftraege[1])
        assertThrows(Rohstoffmangel::class.java) { voll.tue(ziegeltausch) }
        val mangel = assertThrows(Rohstoffmangel::class.java) { z.tue(ziegeltausch.copy(geben=LEHM,nehmen=ZIEGEL)) }
        assertEquals(LEHM,mangel.ware)
        assertThrows(IllegalArgumentException::class.java) { z.tue(ziegeltausch.copy(geben=EISEN)) }
        assertThrows(IllegalArgumentException::class.java) {
            z.copy(kapitel=z.kapitel!!.copy(bauten=listOf(steg.copy(versorgt=false)))).tue(ziegeltausch)
        }
        assertThrows(IllegalArgumentException::class.java) { z.tue(ziegeltausch.copy(menge=4)) }
        val spaeter = z.copy(kapitel=z.kapitel!!.copy(standard=Standard.FIAT))
        assertThrows(IllegalArgumentException::class.java) { spaeter.tue(ziegeltausch) }
        assertNull(spaeter.kapitel!!.stegpaket(LEHM,ZIEGEL,1))
        assertNull(voll.ausblick().rundenBisGrenze)
    }

    @Test fun alleStegeTeilenPlaetzeUndWeiterePaketeBleibenAuchBeiVollbelegungMoeglich() {
        val zweiter=steg.copy(id=2,ecke=KartenEcke(4,0))
        val erster=steg.copy(lager=steg.lager+(LEHM to 1))
        val kurse=lehmkurs.buchen(Tausch(0,0,ZIEGEL,1,BRETTER,1),true).aktualisieren(0,0,true)
        val z=basis.copy(kapitel=basis.kapitel!!.copy(handel=kurse,bauten=listOf(erster,zweiter,
            steg.copy(id=3,versorgt=false),steg.copy(id=4,besitzer=b),steg.copy(id=5,modern=true),
            steg.copy(id=6,ecke=KartenEcke(8,0))),kriege=listOf(Krieg(a,b)),
            truppen=listOf(Truppe(7,b,Fahrzeug.RITTER,KartenEcke(8,0)))))
        val dritte=ziegeltausch.copy(menge=1,nehmen=BRETTER)
        val beleg=z.tue(ziegeltausch).tue(ziegeltausch.copy(geben=LEHM,nehmen=ZIEGEL,menge=1)).tue(dritte)
        assertEquals(1,beleg.kapitel!!.steghandel(a).frei)
        val voll=beleg.tue(dritte).tue(dritte.copy(geben=BRETTER,nehmen=ZIEGEL))
        assertEquals(0,voll.kapitel!!.steghandel(a).frei)
        val erweitert=voll.tue(ziegeltausch.copy(id=2))
        assertEquals(2,erweitert.kapitel!!.bau(2).lager[LEHM])
        assertEquals(4,erweitert.kapitel.steghandel(a).belegt)
        assertTrue(erweitert.tue(Auftrag(ENDE)).kapitel!!.stegAuftraege.isEmpty())
        val einzeln=z.copy(kapitel=z.kapitel!!.copy(bauten=listOf(erster))).tue(ziegeltausch)
            .tue(ziegeltausch.copy(geben=LEHM,nehmen=ZIEGEL,menge=1))
        assertThrows(IllegalArgumentException::class.java) { einzeln.tue(dritte) }
    }

    @Test fun altbestandImportUndExportZaehlenMitAufschlagJeEinmalZumTauschkurs() {
        val zweiter=steg.copy(id=3,besitzer=b,ecke=KartenEcke(-8,0),lager=mapOf(GOLD to 3,STAMM to 2))
        val z=basis.copy(rundenzähler=1,kapitel=basis.kapitel!!.copy(bauten=listOf(steg,zweiter),handel=inland))
        // Zwei Pakete im selben Auftrag ergeben einen Eintrag 5 zu 1 neben dem Inlandskurs 3 zu 1.
        val weiter=z.alterSteghandel(handel).tue(Auftrag(ENDE))
        val k=weiter.kapitel!!
        assertEquals(Kurs(ZIEGEL,Bruch.von(4),GOLD,Bruch.von(1)),k.handel.kurs(ZIEGEL,GOLD))
        assertEquals(3 to 4,k.gebuchtesStegpaket(GOLD,ZIEGEL,1,true))
        val export=weiter.alterSteghandel(handel.copy(id=3,geben=GOLD,nehmen=ZIEGEL,menge=1))
        val buch=export.tue(Auftrag(ENDE)).kapitel!!.handel
        // In gleicher Richtung gemittelt ergeben 3:1, 5:1 und 4:3 je 4 Ziegel für 5/3 kg Gold.
        assertEquals(Kurs(ZIEGEL,Bruch.von(4),GOLD,Bruch.von(5,3)),buch.kurs(ZIEGEL,GOLD))
    }

    @Test fun altbestandGoldexportVerteuertDenImportUndBeimRueckflussZaehltJedesKiloNurEinmal() {
        val export = handel.copy(geben=GOLD,nehmen=ZIEGEL,menge=1)
        val ort = steg.copy(lager=mapOf(STAMM to 2,GOLD to 3,ZIEGEL to 12))
        val z = basis.copy(rundenzähler=1,kapitel=basis.kapitel!!.copy(bauten=listOf(ort),handel=inland))
        assertEquals(3 to 3,z.kapitel!!.gebuchtesStegpaket(GOLD,ZIEGEL,1,true))
        val neu = z.alterSteghandel(export)
        val k = neu.kapitel!!
        assertEquals(15,k.bau(1).lager[ZIEGEL])
        assertEquals(0L,k.spielergold())
        assertEquals(3L,k.gold.ausland)
        assertEquals(3L,k.gesamtgold())
        assertEquals(export.copy(menge=3,gegenmenge=3),k.reiche.getValue(a).zugbuch.single())
        val folge = neu.tue(Auftrag(ENDE)).kapitel!!
        assertEquals(Bruch.von(1,3),inland.goldpreise()[ZIEGEL])
        assertEquals(Bruch.von(1,2),folge.handel.goldpreise()[ZIEGEL])
        assertEquals(3 to 2,folge.gebuchtesStegpaket(GOLD,ZIEGEL,1,true))
        val zurueck = neu.alterSteghandel(handel.copy(menge=3)).kapitel!!
        assertEquals(0L,zurueck.gold.ausland)
        assertEquals(3L,zurueck.gesamtgold())
        assertEquals(0L,zurueck.gold.foerderung)
    }

    @Test fun altbestandVorabExportierteFoerderungZaehltInDerPrognoseNurEinmal() {
        val ort = steg.copy(lager=mapOf(STAMM to 4,GOLD to 1))
        val mine = grube.copy(feld=angrenzendeFelder(ecke).first(),grubengold=0)
        val z = basis.copy(rundenzähler=1,kapitel=basis.kapitel!!.copy(bauten=listOf(ort,mine),handel=inland))
        val export = z.alterSteghandel(handel.copy(geben=GOLD,nehmen=ZIEGEL,menge=1))
        assertEquals(listOf(Ertragsbindung(1,GOLD,2)),export.kapitel!!.reiche.getValue(a).vorgemerkt)
        // 1 kg liegt schon am Steg, weitere 2 kg kommen aus der laufenden Förderung.
        assertEquals(103,z.ausblick().rundenBisGrenze)
        assertEquals(z.ausblick().rundenBisGrenze,export.ausblick().rundenBisGrenze)
        assertEquals(0L,export.ausblick().folgerunden(export.kapitel!!.spielergold()).first().bestand)
        val ende = export.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(3L,ende.kapitel!!.gold.anfang)
        assertEquals(3L,ende.kapitel.gold.ausland)
        assertEquals(Goldwerte(ertrag=2,exportiert=3),ende.goldrunden().first().spieler[a])
        assertEquals(Goldwerte(),ende.goldrunden().last().spieler[a])
        assertEquals(102,ende.ausblick().rundenBisGrenze)
    }

    @Test fun nurAbgeschlosseneInlandsgeschaefteLiefernDenErstenKurs() {
        val offen = Tauschbuch().buchen(Tausch(1,1,ZIEGEL,7,LEHM,2),true)
        val k = basis.kapitel!!.copy(handel=offen.aktualisieren(1,1,false))
        assertNull(k.stegpaket(ZIEGEL,LEHM,1))
        val festgestellt = k.copy(handel=offen.aktualisieren(1,2,true))
        assertEquals(8 to 2,festgestellt.stegpaket(ZIEGEL,LEHM,1))
        assertEquals(3 to 7,festgestellt.stegpaket(LEHM,ZIEGEL,1))
    }

    @Test fun pyromaneBleibtBeimGoldstandardErhaltenUndAlteZugbuecherLadenWeiter() {
        val buch = grundwaren.fold(Tauschbuch()) { h,w -> h.buchen(Tausch(0,1,w,3,GOLD,1),true) }
        val pyro = Truppe(3,a,Fahrzeug.PYROMANE,KartenEcke(2,0))
        val z = basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg),truppen=listOf(pyro),
            gold=Goldbilanz(proben=List(5) { Bruch.von(0) },anfang=30,entdeckt=true),
            handel=buch.aktualisieren(0,1,true))).tue(Auftrag(ENDE))
        val wechsel = KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE))).ereignisse.single() as KapitelGebucht
        val neu = z.tue(Auftrag(ENDE)).kapitel!!
        assertEquals(Standard.GOLDSTANDARD,neu.standard)
        assertEquals(listOf(pyro),neu.truppen)
        val alt = KapitelRegeln.anwenden(z,wechsel.copy(eckenbrand=false)).kapitel!!
        assertEquals(Standard.GOLDSTANDARD,alt.standard)
        assertTrue(alt.truppen.isEmpty())
    }

    @Test fun altbestandPrognoseStimmtBisZumTatsaechlichenWechselMitUndOhneImport() {
        val buch = grundwaren.fold(Tauschbuch()) { h,w -> h.buchen(Tausch(0,1,w,3,GOLD,1),true) }
        val start = basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(steg,grube),
            gold=Goldbilanz(anfang=30,entdeckt=true),handel=buch.aktualisieren(0,1,true)))
        fun bisGold(z: SpielZustand): Int {
            var stand = z
            val n = z.ausblick().rundenBisGrenze!!
            assertTrue(z.ausblick().fehlendeWaren.isEmpty())
            repeat(n) { i ->
                assertEquals(n-i,stand.ausblick().rundenBisGrenze)
                stand = stand.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
            }
            assertEquals(Standard.GOLDSTANDARD,stand.kapitel!!.standard)
            assertNull(stand.goldausblick(stand.kapitelZugplan()))
            return stand.rundenzähler
        }
        assertEquals(74,bisGold(start))
        assertEquals(72,bisGold(start.alterSteghandel(handel)))
    }

    @Test fun prognoseEntsprichtDerEchtenMessreiheAuchBeiWechselnderFoerderung() {
        var g = Goldbilanz()
        assertEquals(104,g.restlicheRunden(0,1,1))
        assertNull(g.restlicheRunden(30,0,0))
        var bestand = 0L
        repeat(120) { i ->
            val offen = i%4L
            val rate = 1L+i%5L
            var probe = g.copy(foerderung=offen).messen(bestand+offen)
            var n = 1
            while ((probe.mittel ?: goldgrenze)>=goldgrenze && n<110) {
                probe = probe.copy(foerderung=rate).messen(probe.anfang+rate)
                n++
            }
            assertEquals("Fall $i",n,g.restlicheRunden(bestand,offen,rate))
            bestand += offen
            g = g.copy(foerderung=offen).messen(bestand)
        }
        assertEquals(99,Goldausblick(goldgrenze,5,emptyList(),2,1).fortschritt)
        assertEquals(100,Goldausblick(Bruch.von(99,10000),5,emptyList(),1,1).fortschritt)
        assertNull(spiel(grube.copy(pausiert=true)).ausblick().rundenBisGrenze)
        assertEquals(105,spiel(grube.copy(imBau=true,grubengold=0)).ausblick().rundenBisGrenze)
        assertNull(basis.copy(alleinspiel=true).goldausblick(basis.kapitelZugplan()))
    }

    private fun felder(n: Int) = ringFelder(ecke).take(n).mapIndexed { i,f -> Bau(i+10,a,LAGER,feld=f) }.toList()

    @Test fun standortkostenNutzenDenTatsaechlichenAnschlussUndSteigenStufenweise() {
        fun kosten(ort: Bau,n: Int) = spiel(ort,*felder(n).toTypedArray()).kapitel!!.standortkosten(a).getValue(1)
        assertEquals(marktplatzbedarf,kosten(markt,9).bedarf)
        assertEquals(marktplatzbedarf+(BRETTER to 1),kosten(markt,10).bedarf)
        assertEquals(marktplatzbedarf+mapOf(BRETTER to 1,ZIEGEL to 1),kosten(markt,14).bedarf)
        assertEquals(grossmarktplatzbedarf+(BRETTER to 1),kosten(markt.copy(typ=GROSSBAHNHOF),10).bedarf)
        assertEquals(stegbedarf,kosten(steg,3).bedarf)
        assertEquals(stegbedarf+(BRETTER to 1),kosten(steg,4).bedarf)
        assertEquals(stegbedarf+mapOf(BRETTER to 1,ZIEGEL to 1),kosten(steg,8).bedarf)
        val netz = spiel(markt,grube,*felder(9).toTypedArray()).kapitel!!
        assertEquals(9,netz.standortkosten(a).getValue(1).gebaeude)
        val verbunden = netz.copy(fahrten=listOf(Fahrt(1,2,Fahrzeug.KUTSCHE)))
        assertEquals(10,verbunden.standortkosten(a).getValue(1).gebaeude)
        assertEquals(listOf(2)+(10..18),verbunden.standortkosten(a).getValue(1).betreut)
        assertEquals(marktplatzbedarf,verbunden.copy(standard=Standard.GOLDSTANDARD).standortkosten(a).getValue(1).bedarf)
        val zweiter = steg.copy(id=3,ecke=KartenEcke(2,0))
        val geteilt = netz.copy(bauten=netz.bauten+zweiter)
        assertEquals(9,geteilt.standortkosten(a).values.sumOf { it.gebaeude })
        assertEquals((10..18).toList(),geteilt.standortkosten(a).values.flatMap { it.betreut }.sorted())
        val spaeter=verbunden.copy(standard=Standard.GOLDSTANDARD)
        assertEquals(verbunden.standortkosten(a).getValue(1).betreut,spaeter.standortkosten(a).getValue(1).betreut)
    }

    @Test fun vorschauAbrechnungUndAlteSpielstaende() {
        val z = spiel(markt,*felder(14).toTypedArray())
        val plan = z.kapitelZugplan()
        assertEquals(mapOf(BRETTER to 1),plan.bestand)
        assertEquals(plan.bestand,z.tue(Auftrag(ENDE)).spieler.first().rohstoffe)
        val alt = KapitelGebucht(a,1,Auftrag(ENDE),stammverbrauch=true,eigenversorgung=true)
        assertEquals(mapOf(BRETTER to 2,ZIEGEL to 1),KapitelRegeln.anwenden(z,alt).spieler.first().rohstoffe)
        val knapp = spiel(markt.copy(lager=marktplatzbedarf),*felder(10).toTypedArray())
        assertEquals(0,knapp.kapitelZugplan().engpaesse.single { it.ware==BRETTER }.runden)
        assertEquals(false,knapp.kapitelZugplan().versorgung[1])
        assertEquals(marktplatzbedarf,knapp.tue(Auftrag(ENDE)).spieler.first().rohstoffe)
        val schreiner = felder(10).last().copy(typ=SCHREINER)
        val eigen = spiel(markt.copy(lager=mapOf(NAHRUNG to 1,STAMM to 2)),*felder(9).toTypedArray(),schreiner)
        assertEquals(mapOf(BRETTER to 1),eigen.kapitelZugplan().bestand)
        assertEquals(eigen.kapitelZugplan().bestand,eigen.tue(Auftrag(ENDE)).spieler.first().rohstoffe)
    }
}
