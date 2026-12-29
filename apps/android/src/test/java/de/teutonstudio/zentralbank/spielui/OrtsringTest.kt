package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import org.junit.Assert.*
import org.junit.Test

class OrtsringTest {
    private val a=SpielerId("Anna")
    private val b=SpielerId("Bert")
    private val c=SpielerId("Cara")
    private val d=SpielerId("Dirk")
    private val ids=listOf(a,b,c,d)
    private val ort=KartenEcke(0,0)
    private val feld=angrenzendeFelder(ort).first()
    private val kante=feld.kanten().first()
    private val lager=Bau(2,b,BauteilTyp.LAGER,feld=feld,lager=mapOf(Rohstoff.GOLD to 3,Rohstoff.LEHM to 0))
    private val k=Kapitelstand(reiche=ids.associateWith { Reich() },bauten=listOf(Bau(1,b,BauteilTyp.BAHNHOF,ecke=ort),lager),
        truppen=listOf(Truppe(3,b,Fahrzeug.RITTER,ort,kante=kante)))
    private val z=SpielZustand(spieler=ids.map { Spieler(it,it.wert) },kapitel=k,
        karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=3)))

    @Test fun standortringFuehrtVonDerHauptbahnhofwahlZumLkw() {
        val markt=k.bau(1)
        val auftraege=mutableListOf<Auftrag>()
        val gold=k.copy(standard=Standard.GOLDSTANDARD)
        assertTrue(k.standortBau(markt,auftraege::add).isEmpty())
        gold.standortBau(markt,auftraege::add).single().klick()
        val hbf=markt.copy(typ=BauteilTyp.HAUPTBAHNHOF,modern=true)
        val neu=gold.copy(bauten=listOf(hbf))
        for (typ in listOf(BauteilTyp.HAUPTBAHNHOF,BauteilTyp.BAHNHOF,BauteilTyp.GROSSBAHNHOF)) {
            val lkw=neu.fuhrparkTasten(hbf.copy(typ=typ),auftraege::add) { fail() }.single { it.text=="Lkw bauen" }
            assertEquals(mapOf(Rohstoff.STAHL to 2),lkw.kosten)
            lkw.klick()
        }
        val gross=markt.copy(id=3,typ=BauteilTyp.GROSSBAHNHOF)
        neu.standortBau(gross,auftraege::add).forEach { it.klick() }
        neu.standortBau(markt.copy(id=4,typ=BauteilTyp.HAFEN),auftraege::add).single().klick()
        assertEquals(listOf(Auftrag(WAEHLEN,1)) + List(3) { Auftrag(FUHRPARK,fahrzeug=Fahrzeug.LKW) } +
            listOf(Auftrag(RENOVIEREN,3),Auftrag(RENOVIEREN,3,bau=BauteilTyp.GROSSBAHNHOF),Auftrag(RENOVIEREN,4)),auftraege)
    }

    @Test fun moderneStandorteBauenFahrzeugeUndErweiternNurDieKleineStufe() {
        for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT)) {
            val neu=k.copy(standard=standard)
            fun bau(typ: BauteilTyp): List<Auftrag> {
                val auftraege=mutableListOf<Auftrag>()
                val ort=k.bau(1).copy(typ=typ,modern=true)
                neu.fuhrparkTasten(ort,auftraege::add) { fail() }.filter { it.aktiv }.forEach { it.klick() }
                neu.standortBau(ort,auftraege::add).forEach { it.klick() }
                return auftraege
            }
            val lkw=Auftrag(FUHRPARK,fahrzeug=Fahrzeug.LKW)
            val frachter=Auftrag(FUHRPARK,fahrzeug=Fahrzeug.FRACHTER)
            assertEquals(listOf(lkw,Auftrag(AUSBAU,1)),bau(BauteilTyp.BAHNHOF))
            assertEquals(listOf(lkw,frachter,Auftrag(AUSBAU,1)),bau(BauteilTyp.HAFEN))
            assertEquals(listOf(lkw,frachter),bau(BauteilTyp.GROSSHAFEN))
            assertEquals(listOf(lkw),bau(BauteilTyp.GROSSBAHNHOF))
            assertEquals(listOf(lkw),bau(BauteilTyp.HAUPTBAHNHOF))
        }
    }

    @Test fun freieFahrzeugeLassenSichNurAmPassendenStandortEinsetzen() {
        val reich=Reich(frei=mapOf(Fahrzeug.LKW to 1,Fahrzeug.FRACHTER to 2))
        val neu=k.copy(standard=Standard.GOLDSTANDARD,reiche=mapOf(b to reich))
        val ort=k.bau(1).copy(modern=true)
        val ziele=mutableListOf<Fahrzeug>()
        fun einsetzen(bau: Bau) {
            neu.fuhrparkTasten(bau,{ fail() },ziele::add).filter { it.aktiv && it.kosten.isEmpty() }.forEach { it.klick() }
        }
        einsetzen(ort.copy(modern=false))
        einsetzen(lager.copy(modern=true))
        einsetzen(ort)
        einsetzen(ort.copy(typ=BauteilTyp.HAFEN))
        assertEquals(listOf(Fahrzeug.LKW,Fahrzeug.LKW,Fahrzeug.FRACHTER),ziele)
    }

    @Test fun frachterAusDemHafenringErsetztNurDasSegelboot() {
        val hex=KartenHexagon(radius=6)
        val welt=Spielkarte(id="test",name="Küste",hexagon=hex,gitterringe=true,nahrungskette=true,
            gelaendefelder=hex.felder().filter { it.zeile>=0 }.map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val hafen=Bau(1,a,BauteilTyp.HAFEN,ecke=KartenEcke(4,0),modern=true)
        val ziel=hafen.copy(id=2,ecke=KartenEcke(-4,0))
        val kutsche=Fahrt(1,2,Fahrzeug.KUTSCHE,fahrzeugNr=1)
        val boot=Fahrt(2,1,Fahrzeug.SEGELBOOT,fahrzeugNr=1)
        val stand=Kapitelstand(Standard.GOLDSTANDARD,bauten=listOf(hafen,ziel),nummer=3,
            reiche=mapOf(a to Reich(frei=mapOf(Fahrzeug.FRACHTER to 1)),b to Reich()),fahrten=listOf(kutsche,boot))
        val spiel=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=welt,
            aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),kapitel=stand)
        var wahl: Fahrtwahl?=null
        stand.fuhrparkTasten(hafen,{ fail() }) { wahl=Fahrtwahl(it) }
            .single { it.aktiv && it.kosten.isEmpty() }.klick()
        val auftrag=requireNotNull(wahl).verbinden(hafen.id,ziel.id)
        val neu=KapitelRegeln.schritt(spiel,spiel.auftrag(auftrag)).zustand.kapitel!!
        assertEquals(2,neu.fahrten.size)
        assertTrue(kutsche in neu.fahrten)
        assertTrue(neu.fahrten.single { it.mittel==Fahrzeug.FRACHTER }.weg.isNotEmpty())
        assertEquals(0,neu.reiche.getValue(a).frei.getOrDefault(Fahrzeug.FRACHTER,0))
    }

    @Test fun nurHistorischeFahrtenVerwendenNummeriertePlaetze() {
        for (f in listOf(Fahrzeug.LKW,Fahrzeug.FRACHTER))
            assertEquals(Auftrag(VERBINDEN,3,7,fahrzeug=f),Fahrtwahl(f).verbinden(3,7))
        for (f in listOf(Fahrzeug.KUTSCHE,Fahrzeug.SEGELBOOT))
            assertEquals(Auftrag(VERBINDEN,3,7,fahrzeug=f,fahrzeugNr=2),Fahrtwahl(f,2).verbinden(3,7))
    }

    @Test fun alleDreiOrteLiefernDenBesitzerUndLagerNurPositiveMengen() {
        val brett=z.kapitelbrett()
        for (ziel in listOf(KartenOrt.Ecke(ort),KartenOrt.Feld(feld),KartenOrt.Kante(kante))) {
            assertEquals(listOf(b),k.fremdeReiche(a,ziel,brett))
            assertTrue(k.fremdeReiche(b,ziel,brett).isEmpty())
        }
        assertEquals(mapOf(Rohstoff.GOLD to 3),lager.lagerinhalt())
        assertEquals("Marktplatz № 1",k.treffer(b,KartenOrt.Ecke(ort))?.titel())
        assertEquals("Lagerhütte № 2",k.treffer(b,KartenOrt.Feld(feld))?.titel())
        assertNull(k.treffer(b,KartenOrt.Kante(kante)))
        assertNull(k.treffer(a,KartenOrt.Feld(feld)))
    }

    @Test fun ringWechseltZwischenHandelFriedenUndEinladungProGegner() {
        var handel=false
        val auftraege=mutableListOf<Auftrag>()
        val frieden=z.diplomatietasten(a,b,{ handel=true },auftraege::add)
        frieden.forEach { it.klick() }
        assertTrue(handel)
        assertEquals(listOf(KRIEG,HANDELSBUENDNIS,SCHUTZBUENDNIS),auftraege.map { it.vorgang })
        auftraege.clear()
        val krieg=z.copy(kapitel=k.copy(kriege=listOf(Krieg(a,c),Krieg(d,a))))
        val neutral=krieg.diplomatietasten(a,b,{ fail() },auftraege::add)
        neutral.forEach { it.klick() }
        assertEquals(listOf("Krieg erklären","Kriegsbeitritt gegen Cara anbieten","Kriegsbeitritt gegen Dirk anbieten"),neutral.map { it.text })
        assertEquals(listOf(c,d),auftraege.filter { it.vorgang==KRIEGSBEITRITT }.map { it.gegen })
        krieg.diplomatietasten(a,c,{ fail() },auftraege::add).single().klick()
        assertEquals(Auftrag(FRIEDENSANGEBOT,partner=c),auftraege.last())
        assertTrue(krieg.diplomatietasten(a,a,{ fail() },auftraege::add).isEmpty())
    }

    @Test fun allianzkriegHatAufBeidenSeitenKeinenFriedensOderAustrittsknopf() {
        val krieg = z.copy(kapitel=k.copy(kriege=listOf(Krieg(a,b,international=true))))
        for ((wer,gegner) in listOf(a to b,b to a)) {
            val hinweis = krieg.diplomatietasten(wer,gegner,{ fail() },{ fail() }).single()
            assertFalse(hinweis.aktiv)
            assertEquals("Allianzkrieg · kein Frieden",hinweis.text)
        }
    }

    @Test fun handelszieleErstNachAnnahmeUndNurStandorteOderAngeschlosseneRitter() {
        assertTrue(k.handelsziele(a).isEmpty())
        val stand=k.copy(handelsbuendnisse=setOf(SpielerPaar.aus(a,b)),
            truppen=k.truppen+Truppe(4,b,Fahrzeug.RITTER,KartenEcke(4,0)),
            fahrten=listOf(Fahrt(1,4,Fahrzeug.KUTSCHE)))
        assertEquals(listOf(1,4),stand.handelsziele(a).map { it.id })
        assertTrue(stand.handelsziele(c).isEmpty())
        val auftraege=mutableListOf<Auftrag>()
        val ring=z.copy(kapitel=stand).diplomatietasten(a,b,{},auftraege::add)
        ring.single { it.text=="Handelsbündnis beenden" }.klick()
        assertEquals(Auftrag(HANDELSBUENDNIS_ENDE,partner=b),auftraege.single())
        assertTrue(ring.any { it.text=="Verteidigungsbündnis anbieten" })
    }
}
