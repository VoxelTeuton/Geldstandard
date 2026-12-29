package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KriegsschaedenTest {
    private val a = SpielerId("A")
    private val b = SpielerId("B")
    private val c = SpielerId("C")
    private val hex = KartenHexagon(radius=6)
    private val welt = Spielkarte(id="feld",name="Feld",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val weg = (0..3).map { KartenEcke(2*it,0) }
    private val kanten = weg.zipWithNext(KartenKante::zwischen)
    private val felder = kanten.flatMap(::angrenzendeFelder)
    private val marsch = Auftrag(MARSCH,3,ecke=weg.last(),via=weg.subList(1,3))
    private val ritter = Auftrag(ZERSTOEREN,3,4,bestaetigt=true)
    private val reparatur = Auftrag(REPARIEREN,4)

    private fun spiel(mittel: Fahrzeug=PANZER, modern: Boolean=false, vorrat: Map<Rohstoff,Int> = holzbau): SpielZustand {
        val lager = mapOf(DIESEL to 4, NAHRUNG to 5)
        val bauten = listOf(Bau(1,a,BAHNHOF,ecke=KartenEcke(-4,0),lager=lager),
            Bau(2,b,BAHNHOF,ecke=weg.last(),lager=vorrat)) +
            felder.mapIndexed { i,f -> Bau(i+4,b,ACKERBAU,feld=f,modern=modern) }
        return SpielZustand(spieler=listOf(Spieler(a,"Anna",rohstoffe=lager),Spieler(b,"Bert",rohstoffe=vorrat),
            Spieler(c,"Clara")),karte=welt,aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
            kapitel=Kapitelstand(reiche=mapOf(a to Reich(), b to Reich(), c to Reich()),nummer=10,bauten=bauten,
                truppen=listOf(Truppe(3,a,mittel,weg.first())),kriege=listOf(Krieg(a,b))))
    }
    private fun SpielZustand.buche(a: Auftrag): SpielZustand {
        val ergebnis = KapitelRegeln.schritt(this,auftrag(a))
        assertEquals(ergebnis.zustand,KapitelRegeln.anwenden(this,ergebnis.ereignisse.single()))
        return ergebnis.zustand
    }
    private fun SpielZustand.schaden() = kapitel!!.bauten.filter { it.zerstoert }.map { it.id }

    @Test fun berichtBleibtBisZumEigenenZugendeUndEnthaeltNurDieBetroffenen() {
        val angriff=spiel().buche(marsch)
        val ruecknahme=requireNotNull(angriff.marschRuecknahmen().single())
        assertEquals(spiel().kapitel,angriff.buche(ruecknahme).kapitel!!.copy(bauverlauf=null))
        val belagerung=angriff.buche(Auftrag(BELAGERN,3,2))
        assertThrows(IllegalArgumentException::class.java) { belagerung.buche(ruecknahme) }
        val weiter=belagerung.buche(Auftrag(ENDE))
        assertTrue(weiter.marschRuecknahmen().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { weiter.buche(ruecknahme) }
        val k=weiter.kapitel!!
        assertEquals(b,weiter.aktiverSpieler)
        val bericht=k.reiche.getValue(b).kriegsbericht
        assertEquals(bericht,belagerung.kapitel!!.reiche.getValue(a).kriegsbericht)
        assertEquals(listOf(
            Kriegsereignis.Gebaeude(0,a,b,Gebaeudeangriff.ZERSTOERUNG,(4..9).map { "Ackerbau № $it" },PANZER),
            Kriegsereignis.Gebaeude(0,a,b,Gebaeudeangriff.BELAGERUNG,listOf("Marktplatz № 2"),PANZER)
        ),bericht)
        assertTrue(k.reiche.getValue(a).kriegsbericht.isEmpty())
        assertTrue(k.reiche.getValue(c).kriegsbericht.isEmpty())
        assertTrue(weiter.kapitelsicht(c).kapitel!!.reiche.getValue(b).kriegsbericht.isEmpty())
        assertEquals(bericht,weiter.kapitelsicht(b).kapitel!!.reiche.getValue(b).kriegsbericht)
        val neu=weiter.buche(Auftrag(ENDE))
        assertTrue(neu.kapitel!!.reiche.getValue(b).kriegsbericht.isEmpty())
    }

    @Test fun niedergerissenerBetriebBleibtNachReparaturImBericht() {
        val stand=spiel(RITTER).buche(ritter).buche(Auftrag(ENDE)).buche(reparatur)
        val e=stand.kapitel!!.reiche.getValue(b).kriegsbericht.single()
        assertEquals(Kriegsereignis.Gebaeude(0,a,b,Gebaeudeangriff.ZERSTOERUNG,listOf("Ackerbau № 4"),RITTER),e)
        assertFalse(stand.kapitel!!.bau(4).zerstoert)
    }

    @Test fun einRitterSchuetztAlleSechsAussenbetriebeBisZumVerlorenenKampf() {
        val z = spiel(RITTER)
        val k = z.kapitel!!
        val mitte = weg.first()
        val hoefe = angrenzendeFelder(mitte).mapIndexed { i,f -> Bau(i+4,b,VIEHHOF,feld=f) }
        val wache = Truppe(10,b,RITTER,mitte)
        val feinde = (11..13).map { Truppe(it,a,RITTER,weg[1]) }
        val stand = k.copy(bauten=k.bauten.take(2)+hoefe,truppen=feinde+wache,nummer=14,
            fahrten=hoefe.map { Fahrt(2,it.id,KUTSCHE) })
        assertEquals(6,hoefe.size)
        assertTrue(hoefe.all { stand.ringOrt(it)==null })
        assertEquals(hoefe,stand.bewachteFelder(wache))
        assertTrue(stand.bewachteFelder(wache.copy(besitzer=c)).isEmpty())
        assertTrue(stand.bewachteFelder(wache.copy(mittel=PYROMANE)).isEmpty())
        for (hof in hoefe) {
            val andereEcke = hof.feld!!.ecken().first { it!=mitte }
            val vorOrt = feinde.first().copy(ecke=andereEcke)
            val versuch = z.copy(kapitel=stand.copy(truppen=listOf(vorOrt,wache)))
            for (art in listOf(EROBERN,ZERSTOEREN)) {
                val a = Auftrag(art,vorOrt.id,hof.id,bestaetigt=true)
                assertThrows(IllegalArgumentException::class.java) { versuch.buche(a) }
                assertFalse(hof to art in stand.angriffsoptionen(vorOrt,0))
            }
        }
        val sieg = z.copy(kapitel=stand).buche(Auftrag(MARSCH,11,ecke=mitte))
        assertFalse(wache in sieg.kapitel!!.truppen)
        val fair = sieg.copy(kapitel=sieg.kapitel!!.copy(fairnessModus=true))
        val erobert = fair.buche(Auftrag(EROBERN,11,hoefe.first().id)).kapitel!!
        assertEquals(Expansion(3),erobert.reiche.getValue(a).expansion)
        assertEquals(Expansion(),erobert.reiche.getValue(b).expansion)
        for (hof in hoefe) {
            val stand=sieg.buche(Auftrag(EROBERN,11,hof.id)).kapitel!!
            assertEquals(a,stand.bau(hof.id).besitzer)
            val ereignisse=stand.reiche.getValue(b).kriegsbericht
            assertTrue(ereignisse.first() is Kriegsereignis.Gefecht)
            assertEquals(Kriegsereignis.Gebaeude(0,a,b,Gebaeudeangriff.EROBERUNG,listOf("Viehhof № ${hof.id}"),RITTER),
                ereignisse.last())
            assertTrue(sieg.buche(Auftrag(ZERSTOEREN,11,hof.id,bestaetigt=true)).kapitel!!.bau(hof.id).zerstoert)
        }
    }

    @Test fun panzermarschBeruecksichtigtDieWacheAnDerDrittenEckeUndDasKampfergebnis() {
        val z = spiel()
        val k = z.kapitel!!
        val wache = Truppe(10,b,RITTER,felder[0].ecken().first { it !in weg })
        val start = z.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD,truppen=k.truppen+wache,nummer=11))
        val neu = start.buche(marsch)
        assertFalse(neu.kapitel!!.bau(4).zerstoert)
        assertTrue(neu.kapitel!!.bau(5).zerstoert)
        val alt = KapitelGebucht(a,1,marsch,panzerschaeden=true)
        assertTrue(KapitelRegeln.anwenden(start,alt).kapitel!!.bau(4).zerstoert)
        val kampf = z.copy(kapitel=k.copy(truppen=k.truppen+wache.copy(ecke=weg[1]),nummer=11))
            .buche(Auftrag(MARSCH,3,ecke=weg[1]))
        assertTrue(kampf.kapitel!!.truppen.none { it.id==wache.id })
        assertEquals(listOf(4,5),kampf.schaden())
    }

    @Test fun panzerTrifftBeideSeitenJederFreienKanteAberKeinenStandort() {
        val z = spiel()
        val neu = z.buche(marsch)
        assertEquals(listOf(4,5,6,7,8,9),neu.schaden())
        assertEquals(1,neu.kapitel!!.bau(1).lager[DIESEL])
        assertEquals(holzbau,neu.kapitel!!.bau(2).lager)
        assertTrue(neu.kapitel!!.bauten.filter { it.zerstoert }.all { it.besitzer==b })
        assertEquals(2,neu.buche(Auftrag(BELAGERN,3,2)).kapitel!!.truppen.single().belagert)
        val alt = KapitelRegeln.anwenden(z,KapitelGebucht(a,1,marsch))
        assertTrue(alt.schaden().isEmpty())
    }

    @Test fun offenesUndVerbundenesGleisSchuetzenNurIhreEigenenAbschnitte() {
        val z = spiel()
        val k = z.kapitel!!
        val gleise = k.copy(offeneGleise=listOf(Schienenpfad(1,weg[1],listOf(kanten[0]))),
            fahrten=listOf(Fahrt(1,2,BAHN,listOf(kanten[2]))))
        assertEquals(listOf(6,7),z.copy(kapitel=gleise).buche(marsch).schaden())
        assertTrue(z.copy(kapitel=k.copy(kriege=emptyList())).buche(marsch).schaden().isEmpty())
        val gemischt = k.copy(bauten=k.bauten.map { when(it.id) {
            4 -> it.copy(besitzer=a)
            5 -> it.copy(besitzer=c)
            else -> it
        } })
        assertEquals(listOf(6,7,8,9),z.copy(kapitel=gemischt).buche(marsch).schaden())
    }

    @Test fun ritterMussManuellBestaetigenUndDarfKeineEckgebaeudeZerstoeren() {
        val z = spiel(RITTER)
        assertTrue(z.buche(marsch).schaden().isEmpty())
        assertTrue(z.auftrag(ritter) in KapitelRegeln.aktionen(z,a))
        val neu = z.buche(ritter)
        assertEquals(listOf(4),neu.schaden())
        assertEquals(z.spieler.first().rohstoffe,neu.spieler.first().rohstoffe)
        assertThrows(IllegalArgumentException::class.java) { neu.buche(ritter) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(ritter.copy(bestaetigt=false)) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(ritter.copy(ziel=8)) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(marsch).buche(ritter.copy(ziel=2)) }
        assertThrows(IllegalArgumentException::class.java) { spiel().buche(ritter) }
        assertThrows(IllegalArgumentException::class.java) { z.copy(kapitel=z.kapitel!!.copy(kriege=emptyList())).buche(ritter) }
        val wache = Truppe(11,b,RITTER,weg[1])
        assertThrows(IllegalArgumentException::class.java) { z.copy(kapitel=z.kapitel!!.copy(truppen=z.kapitel!!.truppen+wache)).buche(ritter) }
    }

    @Test fun reparaturBuchtExaktDenJeweiligenNeubaupreisUndLaesstSichPausieren() {
        for (modern in listOf(false,true)) {
            val kosten = if (modern) ACKERBAU.kosten else holzbau
            val z = spiel(RITTER,modern,kosten).buche(ritter)
            assertThrows(IllegalArgumentException::class.java) { z.buche(reparatur) }
            val besitzer = z.buche(Auftrag(ENDE))
            assertTrue(besitzer.auftrag(reparatur) in KapitelRegeln.aktionen(besitzer,b))
            val neu = besitzer.buche(reparatur)
            assertTrue(neu.schaden().isEmpty())
            assertEquals(kosten,neu.kapitel!!.reiche.getValue(b).bauaufwand)
            assertTrue(neu.kapitel!!.bau(2).lager.values.all { it==0 })
            assertThrows(IllegalArgumentException::class.java) { neu.buche(reparatur) }
            val pause = neu.buche(Auftrag(BAU_PAUSIEREN,0))
            assertEquals(listOf(4),pause.schaden())
            assertEquals(kosten,pause.kapitel!!.bau(2).lager)
            assertTrue(pause.buche(Auftrag(BAU_FORTSETZEN,0)).schaden().isEmpty())
        }
        val arm = spiel(RITTER,vorrat=mapOf(BRETTER to 2)).buche(ritter).buche(Auftrag(ENDE))
        assertThrows(Rohstoffmangel::class.java) { arm.buche(reparatur) }
        assertEquals(2,arm.kapitel!!.bau(2).lager[BRETTER])
    }

    @Test fun ruineErzeugtKeinenErtragUndKannNichtErobertOderGepluendertWerden() {
        val z = spiel(RITTER,vorrat=holzbau+(NAHRUNG to 3)+(STAMM to 1))
        val k = z.kapitel!!
        val nah = z.copy(kapitel=k.copy(bauten=k.bauten.map { if(it.id==2) it.copy(ecke=weg[1]) else it },
            fahrten=listOf(Fahrt(2,4,KUTSCHE))))
        val neu = nah.buche(ritter)
        assertThrows(IllegalArgumentException::class.java) { neu.buche(Auftrag(EROBERN,3,4)) }
        val besitzer = neu.buche(Auftrag(ENDE))
        assertNull(besitzer.kapitel!!.zugang(besitzer.kapitel!!.bau(4)))
        assertNull(besitzer.kapitelZugplan().rezepte[4])
        assertThrows(IllegalArgumentException::class.java) { besitzer.buche(Auftrag(PAUSE,4)) }
        assertTrue(besitzer.buche(reparatur).kapitelZugplan().rezepte[4].orEmpty().isNotEmpty())
        val lager = nah.copy(kapitel=nah.kapitel!!.copy(bauten=nah.kapitel!!.bauten.map {
            if (it.id==4) it.copy(typ=LAGER,lager=mapOf(GOLD to 1)) else it
        })).buche(ritter)
        assertThrows(IllegalArgumentException::class.java) { lager.buche(Auftrag(PLUENDERN,3,4,geben=GOLD)) }
        assertEquals(1,lager.kapitel!!.bau(4).lager[GOLD])
    }
}
