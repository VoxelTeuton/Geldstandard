package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.BotProfil.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KapitelPyromaneTest {
    private val a = SpielerId("a")
    private val b = SpielerId("b")
    private val c = SpielerId("c")
    private val hex = KartenHexagon(radius=9)
    private val welt = Spielkarte(id="brand",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private fun feld(x: Int) = angrenzendeFelder(KartenKante.zwischen(KartenEcke(x,0),KartenEcke(x+2,0))).first()
    private val lager = mapOf(BRETTER to 10,ZIEGEL to 4,NAHRUNG to 10,STAMM to 4,WOLLE to 1,EISEN to 1)
    private val brand = Auftrag(BRAND_LEGEN,9,3,bestaetigt=true)

    private fun start(profil: BotProfil, aktiv: SpielerId = a): SpielZustand {
        val k = Kapitelstand(nummer=10,reiche=listOf(a,b,c).associateWith { Reich() },
            bauten=listOf(Bau(1,a,GROSSBAHNHOF,ecke=KartenEcke(-8,0),lager=lager),
                Bau(2,b,GROSSBAHNHOF,ecke=KartenEcke(2,0),lager=lager),
                Bau(3,b,ACKERBAU,feld=feld(0)),Bau(4,a,ACKERBAU,feld=feld(-8)),
                Bau(5,c,BAHNHOF,ecke=KartenEcke(12,0))),
            truppen=if (aktiv==a) listOf(Truppe(9,a,PYROMANE,KartenEcke(0,0))) else emptyList())
        return SpielZustand(karte=welt,kapitel=k,aktiverSpieler=aktiv,rundenzähler=12,
            zugStatus=ZugStatus(1,aktiv,ZugPhase.Zug),
            spieler=listOf(Spieler(a,"Alex",rohstoffe=lager),Spieler(b,"Bot",rohstoffe=lager,
                steuerung=SpielerSteuerung.BOT,botProfil=profil),Spieler(c,"Alex")))
    }

    private fun SpielSitzung.buche(auftrag: Auftrag) {
        aktionAnwenden(zustand.auftrag(auftrag)).getOrThrow()
    }

    private fun SpielSitzung.botZieht(): Kapitelstand {
        assertTrue(kapitelBotZug())
        assertEquals(zustand,alsGespeichertesSpiel(7).aktuellerZustand())
        return requireNotNull(zustand.kapitel)
    }

    @Test fun aggressiverBotWirbtAnMarschiertUndLegtImFriedenFeuer() {
        val s = SpielSitzung(start(AGGRESSIV,b))
        val k = s.botZieht()
        val aktionen = s.fachEreignisse.filterIsInstance<KapitelGebucht>().map { it.buchung }
        assertEquals(listOf(EINHEIT,MARSCH,BRAND_LEGEN),
            aktionen.map { it.vorgang }.filter { it in listOf(EINHEIT,MARSCH,BRAND_LEGEN) })
        assertTrue(k.bau(4).zerstoert)
        assertTrue(k.truppen.isEmpty())
        assertTrue(k.kriege.isEmpty())
        assertEquals(mapOf(b to 12),k.reiche.getValue(a).brandstiftungen)
    }

    @Test fun industriellerBotNutztDieGemeinsameEckeUndSchontNeutraleImKrieg() {
        val z = start(AGGRESSIV,b)
        val mitte = KartenEcke(0,0)
        val felder = angrenzendeFelder(mitte).mapIndexed { i,f -> Bau(10+i,a,ACKERBAU,feld=f,modern=true) }
        val bahnhof = Bau(2,b,HAUPTBAHNHOF,ecke=KartenEcke(6,0),modern=true,lager=lager)
        val pyro = Truppe(9,b,PYROMANE,KartenEcke(2,0))
        val k = z.kapitel!!.copy(standard=Standard.FIAT,nummer=16,truppen=listOf(pyro),
            bauten=listOf(bahnhof,Bau(1,a,HAUPTBAHNHOF,ecke=KartenEcke(-8,0),modern=true),
                Bau(5,c,HAUPTBAHNHOF,ecke=KartenEcke(12,0),modern=true))+felder,kriege=listOf(Krieg(a,b)))
        fun einsatz(stand: Kapitelstand): Kapitelstand {
            val s = SpielSitzung(z.copy(kapitel=stand))
            s.pyromanenEinsatz(z.spieler.first { it.id==b }) { fail() }
            assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
            return s.zustand.kapitel!!
        }
        assertEquals(6,einsatz(k).bauten.count { it.zerstoert })
        val neutral = felder.first { pyro.ecke !in it.feld!!.ecken() }.copy(besitzer=c)
        val neu = einsatz(k.copy(bauten=k.bauten.map { if(it.id==neutral.id) neutral else it }))
        assertFalse(neu.bau(neutral.id).zerstoert)
        assertTrue(neu.bauten.any { it.zerstoert })
    }

    @Test fun keineAnwerbungOhneZielBeiSchutzOderImWiederaufbau() {
        val z = start(AGGRESSIV,b)
        val k = z.kapitel!!
        for (stand in listOf(
            k.copy(schutzbuendnisse=setOf(SpielerPaar.aus(a,b))),
            k.copy(truppen=listOf(Truppe(9,a,RITTER,KartenEcke(-8,0)))),
            k.copy(bauten=k.bauten+Bau(6,a,FOERSTER,feld=feld(-10),zerstoert=true)),
            k.copy(bauten=k.bauten-k.bau(1)+k.bau(1).copy(versorgt=false)),
            k.copy(reiche=k.reiche+(a to Reich(brandstiftungen=mapOf(c to 10)))),
            k.copy(reiche=k.reiche+(c to Reich(brandstiftungen=mapOf(b to 5)))),
        )) {
            val neu = SpielSitzung(z.copy(kapitel=stand)).botZieht()
            assertFalse(neu.bau(4).zerstoert)
            assertTrue(neu.truppen.none { it.mittel==PYROMANE })
        }
    }

    @Test fun etappenNutzenWolleAusDemZugplanUndLassenProviantFuerDenMarkt() {
        val z = start(AGGRESSIV,b)
        val k = z.kapitel!!
        val bestand = (lager-WOLLE)+(NAHRUNG to 4)+(STAMM to 15)+(BRETTER to 6)
        val zielVorrat = lager+(STAMM to 15)+(BRETTER to 6)
        val bauten = k.bauten.map { when (it.id) {
            1 -> it.copy(lager=zielVorrat)
            2 -> it.copy(lager=bestand)
            else -> it
        } } + listOf(
            Bau(6,b,VIEHHOF,feld=feld(4)),Bau(7,b,ANGLER,feld=feld(2)),
            Bau(8,b,METZGER,feld=angrenzendeFelder(KartenEcke(2,0)).first { it!=feld(0) && it!=feld(2) }),
            Bau(9,b,BRAUEREI,feld=feld(6)))
        val s = SpielSitzung(z.copy(kapitel=k.copy(bauten=bauten),
            spieler=z.spieler.map { when (it.id) {
                a -> it.copy(rohstoffe=zielVorrat)
                b -> it.copy(rohstoffe=bestand)
                else -> it
            } }))
        val bot = z.spieler.first { it.id==b }
        repeat(5) {
            s.pyromanenEinsatz(bot) { fail("Der Metzger steht bereits.") }
            if (it==0) {
                assertEquals(2,s.zustand.kapitel!!.bau(2).lager[NAHRUNG])
                assertTrue(7 in s.zustand.kapitel!!.reiche.getValue(b).manuell)
                assertEquals(1,s.zustand.kapitel!!.truppen.size)
            }
            s.buche(Auftrag(ENDE))
            assertTrue("Etappe $it",s.zustand.kapitel!!.bau(2).versorgt)
            assertTrue(s.zustand.kapitel!!.reiche.getValue(b).manuell.isEmpty())
            s.buche(Auftrag(ENDE))
            s.buche(Auftrag(ENDE))
        }
        val buchungen = s.fachEreignisse.filterIsInstance<KapitelGebucht>().map { it.buchung.vorgang }
        assertEquals(1,buchungen.count { it==EINHEIT })
        assertTrue(buchungen.count { it==MARSCH }>=2)
        assertEquals(1,buchungen.count { it==BRAND_LEGEN })
        assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
    }

    @Test fun friedlicheProfileWaehlenNurPassendeZiele() {
        for (profil in listOf(VORSICHTIG,WIRTSCHAFTSORIENTIERT)) {
            val z = start(profil,b)
            val k = z.kapitel!!
            assertFalse(SpielSitzung(z).botZieht().bau(4).zerstoert)
            val mine = k.bau(4).copy(typ=GOLDMINE)
            val mitMine = k.copy(bauten=k.bauten-k.bau(4)+mine)
            val s = SpielSitzung(z.copy(kapitel=mitMine))
            s.pyromanenEinsatz(z.spieler.first { it.id==b }) {}
            assertEquals(profil==WIRTSCHAFTSORIENTIERT,s.zustand.kapitel!!.bau(4).zerstoert)
            val krieg = SpielSitzung(z.copy(kapitel=k.copy(kriege=listOf(Krieg(a,b)))))
            krieg.pyromanenEinsatz(z.spieler.first { it.id==b }) {}
            assertTrue(krieg.zustand.kapitel!!.bau(4).zerstoert)
        }
    }

    @Test fun vorsichtigerBotRepariertSuchtUnbeteiligtenPartnerUndStelltWache() {
        val z = start(VORSICHTIG)
        val s = SpielSitzung(z.copy(kapitel=z.kapitel!!.copy(gold=Goldbilanz(entdeckt=true))))
        s.buche(brand)
        s.buche(Auftrag(SCHUTZBUENDNIS,partner=b))
        s.buche(Auftrag(ENDE))
        val k = s.botZieht()
        assertFalse(k.bau(3).zerstoert)
        assertTrue(k.kriege.isEmpty())
        assertEquals(Kriegsereignis.Diplomatie(12,b,a,Kriegsverlauf.KEINE_ESKALATION),
            k.reiche.getValue(a).kriegsbericht.single())
        assertTrue(k.reiche.getValue(c).kriegsbericht.isEmpty())
        assertFalse(k.verbuendet(a,b))
        assertEquals(c,k.vertraege.single { it.art==SCHUTZBUENDNIS && it.von==b }.an)
        assertTrue(k.truppen.any { it.besitzer==b && it.mittel==RITTER && it.amBau(k.bau(3)) })
    }

    @Test fun vorsichtigerBotBeschafftFehlendesEisenFuerDieWache() {
        val z = start(VORSICHTIG)
        val k = z.kapitel!!
        val bauten = k.bauten.map { if (it.id==2) it.copy(lager=lager-EISEN) else it }
        val s = SpielSitzung(z.copy(kapitel=k.copy(gold=Goldbilanz(entdeckt=true),bauten=bauten),
            spieler=z.spieler.map { if (it.id==b) it.copy(rohstoffe=lager-EISEN) else it }))
        s.buche(brand)
        s.buche(Auftrag(ENDE))
        val angebot = s.botZieht().angebote.first { it.von==b && it.angebot.nehmen==EISEN }
        s.buche(Auftrag(ENDE))
        s.buche(Auftrag(ANNEHMEN,angebot.id))
        s.buche(Auftrag(ENDE))
        val neu = s.botZieht()
        assertTrue(neu.truppen.any { it.besitzer==b && it.mittel==RITTER && it.amBau(neu.bau(3)) })
    }

    @Test fun brandwacheWaehltDieGemeinsameEckeVonSechsAussenbetrieben() {
        val z = start(VORSICHTIG)
        val k = z.kapitel!!
        val mitte = KartenEcke(0,0)
        val felder = angrenzendeFelder(mitte).filterNot { it==k.bau(3).feld }
        val hoefe = listOf(k.bau(3)) + felder.mapIndexed { i,f -> Bau(10+i,b,VIEHHOF,feld=f) }
        val markt = k.bau(2).copy(ecke=KartenEcke(8,0))
        val stand = k.copy(bauten=listOf(k.bau(1),markt,k.bau(4),k.bau(5))+hoefe,nummer=15,
            fahrten=hoefe.map { Fahrt(markt.id,it.id,KUTSCHE) },gold=Goldbilanz(entdeckt=true))
        assertTrue(hoefe.all { stand.ringOrt(it)==null })
        val s = SpielSitzung(z.copy(kapitel=stand))
        s.buche(brand)
        s.buche(Auftrag(ENDE))
        val neu = s.botZieht()
        val wache = neu.truppen.single { it.besitzer==b && it.mittel==RITTER }
        assertEquals(mitte,wache.ecke)
        assertEquals(6,neu.bewachteFelder(wache).size)
    }

    @Test fun ritterAufDemWegZumAussenbetriebWirdNichtJedeRundeNeuAngeworben() {
        val z = start(VORSICHTIG,b)
        val k = z.kapitel!!
        val hof = k.bau(3).copy(feld=feld(-12))
        val bestand = lager+(NAHRUNG to 2)
        val wache = Truppe(7,b,RITTER,KartenEcke(0,0))
        val pyro = Truppe(8,a,PYROMANE,KartenEcke(-12,0))
        val stand = k.copy(bauten=listOf(k.bau(2).copy(lager=bestand),hof),
            fahrten=listOf(Fahrt(2,3,KUTSCHE)),truppen=listOf(wache,pyro),
            kriege=listOf(Krieg(a,b)),gold=Goldbilanz(entdeckt=true))
        val s = SpielSitzung(z.copy(kapitel=stand,
            spieler=z.spieler.map { if (it.id==b) it.copy(rohstoffe=bestand) else it }))
        s.verteidigen(b) { s.aktionAnwenden(s.zustand.auftrag(it)).isSuccess }
        val unterwegs = s.zustand.kapitel!!.truppen.single { it.besitzer==b }
        assertEquals(wache.id,unterwegs.id)
        assertEquals(KartenEcke(-4,0),unterwegs.ecke)
    }

    @Test fun wirtschaftsbotSperrtNurDenTaeterFuerFuenfRunden() {
        val s = SpielSitzung(start(WIRTSCHAFTSORIENTIERT))
        val handel = Auftrag(ANGEBOT,partner=b,geben=BRETTER,nehmen=ZIEGEL)
        assertNotNull(s.zustand.botTausch(handel))
        s.buche(brand)
        val z = s.zustand
        assertNull(z.botTausch(handel))
        val gebot = Gebot(8,b,18,Auftrag(ANGEBOT,geben=ZIEGEL,nehmen=BRETTER))
        val markt = z.copy(kapitel=z.kapitel!!.copy(angebote=listOf(gebot)))
        val annahme = markt.auftrag(Auftrag(ANNEHMEN,gebot.id))
        assertThrows(IllegalArgumentException::class.java) { KapitelRegeln.schritt(markt,annahme) }
        assertTrue(KapitelRegeln.schritt(markt.copy(rundenzähler=17),annahme).zustand.kapitel!!.angebote.isEmpty())
        assertNull(z.handelsboykott(b,c))
        assertNull(z.copy(rundenzähler=16).botTausch(handel))
        assertNotNull(z.copy(rundenzähler=17).botTausch(handel))
        val wechsel = Wechsel(13,Standard.GOLDSTANDARD,0,0,Geld.mark(1))
        assertNull(z.copy(rundenzähler=13,kapitel=z.kapitel!!.copy(standard=Standard.GOLDSTANDARD,
            wechsel=listOf(wechsel))).handelsboykott(a,b))
        s.buche(handel)
        s.buche(Auftrag(ENDE))
        val k = s.botZieht()
        assertTrue(k.angebote.any { it.von==a && it.angebot==handel })
        assertTrue(k.kriege.isEmpty())
        assertFalse(k.bau(3).zerstoert)
    }

    @Test fun kriegserklaerungNurNachEchterProvokationUndOhneBuendnisrisiko() {
        val z = start(AGGRESSIV)
        val s = SpielSitzung(z.copy(spieler=z.spieler.reversed()))
        s.buche(brand)
        s.buche(Auftrag(ENDE))
        s.buche(Auftrag(ENDE))
        assertEquals(13,s.zustand.rundenzähler)
        assertEquals(setOf(a),s.zustand.neueBrandstifter(b))
        assertTrue(s.botZieht().feinde(b,a))
        s.buche(Auftrag(FRIEDENSANGEBOT,partner=b))
        s.buche(Auftrag(ENDE))
        s.buche(Auftrag(ENDE))
        assertFalse(s.botZieht().feinde(b,a))

        val mitBeistand = SpielSitzung(z.copy(kapitel=z.kapitel!!.copy(schutzbuendnisse=setOf(SpielerPaar.aus(a,c)))))
        mitBeistand.buche(brand)
        mitBeistand.buche(Auftrag(ENDE))
        assertTrue(mitBeistand.botZieht().kriege.isEmpty())
        val natur = start(AGGRESSIV,b)
        val k = natur.kapitel!!
        val schaden = Reich(letzterSchaden=Schadensbericht(12,"Waldbrand",listOf(3)))
        assertTrue(SpielSitzung(natur.copy(kapitel=k.copy(reiche=k.reiche+(b to schaden)))).botZieht().kriege.isEmpty())
    }
}
