package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.KUTSCHE
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KapitelStandorteTest {
    private val ich=SpielerId("Bot")
    private val partner=SpielerId("Nachbar")
    private val mitte=KartenEcke(0,0)
    private val markt=Bau(1,ich,BAHNHOF,ecke=mitte,lager=mapOf(BRETTER to 5,ZIEGEL to 4,NAHRUNG to 2,KOHLE to 3))
    private val steg=Bau(2,ich,HAFEN,ecke=KartenEcke(14,0))
    private val wald=angrenzendeFelder(mitte).first()
    private val foerster=Bau(3,ich,FOERSTER,feld=wald)
    private val welt=Spielkarte(id="insel",name="Insel",hexagon=KartenHexagon(radius=10),
        gelaendefelder=KartenHexagon(radius=7).felder().map {
            GelaendeFeld(it,if (it==wald) GelaendeTyp.WALD else GelaendeTyp.EBENE)
        })

    private fun sitzung(bauten: List<Bau>, gold: Boolean=false, frei: Int=0): SpielSitzung {
        val k=Kapitelstand(if (gold) Standard.GOLDSTANDARD else Standard.ROHSTOFF,
            mapOf(ich to Reich(frei=mapOf(KUTSCHE to frei)),partner to Reich()),bauten,nummer=20,
            muenzamt=if (gold) Muenzamt(listOf(Praegung(0))) else null)
        return SpielSitzung(SpielZustand(karte=welt,kapitel=k,aktiverSpieler=ich,
            zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            spieler=listOf(Spieler(ich,"Bot",rohstoffe=bauten.first().lager,steuerung=SpielerSteuerung.BOT),
                Spieler(partner,"Nachbar"))))
    }

    @Test fun kuesteInSiebenKantenMitFuenfBretternUndNeuerKutsche() {
        val s=sitzung(listOf(markt,foerster))
        assertTrue(s.stegAnschliessen(markt))
        val k=s.zustand.kapitel!!
        val h=k.von(ich).single { it.hafen }
        assertEquals(7L,mitte.gitterAbstand(h.ecke!!))
        assertTrue(h.imBau)
        assertFalse(h.id in k.netz(markt))
        assertEquals(Fahrt(markt.id,h.id,KUTSCHE),k.fahrten.single())
        assertEquals(2,k.bau(1).bestand(BRETTER))
        repeat(2) { s.aktionAnwenden(s.zustand.auftrag(Auftrag(Vorgang.ENDE))).getOrThrow() }
        val folge=s.zustand.kapitel!!
        assertFalse(folge.bau(h.id).imBau)
        assertTrue(h.id in folge.netz(folge.bau(1)))
    }

    @Test fun fehlendeBretterLassenWederStegNochFuhrparkZurueck() {
        val knapp=markt.copy(lager=mapOf(BRETTER to 2))
        val s=sitzung(listOf(knapp,foerster))
        val vorher=s.zustand
        assertFalse(s.stegAnschliessen(knapp))
        assertEquals(vorher,s.zustand)
        assertTrue(s.fachEreignisse.isEmpty())
    }

    @Test fun stegeTeilenStammreserveNurImSelbenNetz() {
        val ort=markt.copy(lager=mapOf(STAMM to 1))
        val h=steg.copy(lager=mapOf(STAMM to 5))
        val fern=h.copy(id=4,ecke=KartenEcke(-14,0))
        val k=sitzung(listOf(ort,h,fern)).zustand.kapitel!!
            .copy(fahrten=listOf(Fahrt(1,2,KUTSCHE)))
        assertEquals(mapOf(1 to 1,2 to 2,4 to 2),k.stammreserve(ich))
    }

    @Test fun eigenversorgungErlaubtAusbauMitZweiRationen() {
        val felder=angrenzendeFelder(mitte).filter { it!=wald }
        val s=sitzung(listOf(markt,Bau(4,ich,ACKERBAU,feld=felder[0]),
            Bau(5,ich,BRAUEREI,feld=felder[1])),gold=true)
        assertTrue(s.hauptbahnhofPlanen(ich))
        assertEquals(HAUPTBAHNHOF,s.zustand.kapitel!!.bau(1).typ)
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[1])
    }

    @Test fun unversehrterAussenmarktVersorgtDieZentraleNachWegfallDerKutsche() {
        val ziel=KartenEcke(12,0)
        val aussen=markt.copy(id=2,ecke=ziel,lager=markt.lager+(NAHRUNG to 6))
        val ring=angrenzendeFelder(ziel)
        val s=sitzung(listOf(markt,foerster.copy(zerstoert=true),aussen,
            Bau(4,ich,VIEHHOF,feld=ring[0]),Bau(5,ich,METZGER,feld=ring[1]),
            Bau(6,ich,FOERSTER,feld=ring[2])),gold=true)
        assertTrue(s.hauptbahnhofPlanen(ich))
        assertEquals(aussen.id,s.zustand.kapitel!!.hauptstadt(ich)?.id)
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[aussen.id])
    }

    @Test fun keinUmbauOhneVersorgung() {
        val s=sitzung(listOf(markt),gold=true)
        val vorher=s.zustand
        assertFalse(s.hauptbahnhofPlanen(ich))
        assertEquals(vorher,s.zustand)
        assertTrue(s.fachEreignisse.isEmpty())
    }

    @Test fun vorDemAusbauAbstandZumNachbarmarktSichern() {
        val nachbar=Bau(4,partner,BAHNHOF,ecke=KartenEcke(6,0))
        val ort=markt.copy(lager=markt.lager+(STAMM to 3))
        val s=sitzung(listOf(ort,nachbar))
        s.marktFreistellen(ort)
        val neu=s.zustand.kapitel!!.bau(1)
        assertEquals(1L,mitte.gitterAbstand(neu.ecke!!))
        assertEquals(4L,nachbar.ecke!!.gitterAbstand(neu.ecke!!))
    }

    @Test fun hafenBrauchtSchweroelUndWirdVorWegfallDerKutscheAngeschlossen() {
        val kueste=welt.landNachPosition.keys.flatMap { it.ecken() }.first { welt.kueste(it) }
        val h=steg.copy(ecke=kueste)
        val raffinerie=Bau(4,ich,SYNTHETIK_RAFFINERIE,feld=wald,modern=true,pausiert=true)
        fun plan(oel: Int): Kapitelstand {
            val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=mapOf(BRETTER to 15,ZIEGEL to 5,
                STAHL to 14,KOHLE to 10,NAHRUNG to 8,SCHWEROEL to oel))
            val z=sitzung(listOf(hbf,h,raffinerie),gold=true).zustand
            val k=z.kapitel!!.copy(fahrten=listOf(Fahrt(1,2,KUTSCHE)))
            val bots=SpielSitzung(z.copy(kapitel=k))
            bots.hafenPlanen(hbf) { _,_,_ -> false }
            return bots.zustand.kapitel!!
        }
        val ohne=plan(0)
        assertFalse(ohne.bau(2).modern)
        assertTrue(ohne.fahrten.none { it.mittel==Fahrzeug.BAHN })
        val mit=plan(2)
        assertTrue(mit.bau(2).modern)
        assertTrue(mit.fahrten.any { it.mittel==Fahrzeug.BAHN && it.gegenstelle(1)==2 })
        val fiat=mit.copy(standard=Standard.FIAT,muenzamt=null,fahrten=mit.fahrten.filterNot { it.mittel==KUTSCHE })
        assertTrue(2 in fiat.netz(fiat.bau(1)))
    }
}
