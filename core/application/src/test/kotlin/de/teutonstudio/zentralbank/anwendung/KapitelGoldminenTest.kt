package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.KUTSCHE
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KapitelGoldminenTest {
    private val ich=SpielerId("Bot")
    private val partner=SpielerId("Partner")
    private val hex=KartenHexagon(radius=12)
    private val lager=mapOf(BRETTER to 4,ZIEGEL to 2,STAMM to 5,NAHRUNG to 4)
    private val markt=Bau(1,ich,BAHNHOF,ecke=KartenEcke(0,0),lager=lager)
    private val steg=Bau(2,ich,HAFEN,ecke=KartenEcke(8,0),versorgt=false)
    private val nah=angrenzendeFelder(steg.ecke!!).first()
    private val fern=hex.felder().first { markt.ecke!!.ring(it) in 3..7 && steg.ecke!!.ring(it) in 3..7 }
    private val mine=Bau(3,ich,GOLDMINE,feld=fern)
    private fun sitzung(bauten: List<Bau>, fahrten: List<Fahrt> = emptyList()): SpielSitzung {
        val felder=listOf(nah,fern)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,if (it in felder) GelaendeTyp.GEBIRGE else GelaendeTyp.EBENE) },
            vorkommen=felder.map { RohstoffVorkommen(it,VorkommensArt.GOLD) })
        val k=Kapitelstand(nummer=20,reiche=mapOf(ich to Reich(),partner to Reich()),
            bauten=bauten,fahrten=fahrten,goldfelder=felder.map { f ->
                Goldfeld(f,12,erschlossen=bauten.any { it.feld==f })
            })
        return SpielSitzung(SpielZustand(karte=welt,kapitel=k,aktiverSpieler=ich,rundenzähler=42,
            zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            spieler=listOf(Spieler(ich,"Bot",rohstoffe=lager,steuerung=SpielerSteuerung.BOT),Spieler(partner,"Partner"))))
    }

    @Test fun prueftDieAbrechnungAuchBeiZuletztVersorgtemStandort() {
        val s=sitzung(listOf(markt,steg.copy(versorgt=true)))
        assertFalse(s.baueErsatzmine(ich,listOf(nah)))
        assertTrue(s.fachEreignisse.isEmpty())
    }

    @Test fun vierterBetriebAmStegBrauchtZusaetzlichEinBrett() {
        val lagerplaetze=angrenzendeFelder(steg.ecke!!).filter { it!=nah }.take(3)
            .mapIndexed { i,f -> Bau(5+i,ich,LAGER,feld=f) }
        for (bretter in 0..1) {
            val ort=steg.copy(versorgt=true,lager=mapOf(STAMM to 4,BRETTER to bretter))
            val s=sitzung(listOf(markt,ort)+lagerplaetze)
            assertEquals(true,s.zustand.kapitelZugplan().versorgung[ort.id])
            assertEquals(bretter==1,s.baueErsatzmine(ich,listOf(nah)))
            if (bretter==0) assertTrue(s.fachEreignisse.isEmpty())
        }
    }

    @Test fun fehlendeVersorgungBindetWederKutscheNochBaustoffe() {
        val s=sitzung(listOf(markt.copy(lager=mapOf(BRETTER to 4,ZIEGEL to 2))))
        val start=s.zustand
        assertFalse(s.baueErsatzmine(ich,listOf(fern)))
        assertEquals(start,s.zustand)
        assertTrue(s.fachEreignisse.isEmpty())
    }

    @Test fun weichtVomUnversorgtenRingAufEineErreichbareGrubeAus() {
        val s=sitzung(listOf(markt,steg))
        assertTrue(s.baueErsatzmine(ich,listOf(nah,fern)))
        val k=s.zustand.kapitel!!
        assertEquals(fern,k.bau(20).feld)
        assertEquals(markt.id,k.zugang(k.bau(20))?.id)
        assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
    }

    @Test fun leitetVorhandeneKutscheUmUndFoerdertWieder() {
        val s=sitzung(listOf(markt,steg,mine),listOf(Fahrt(steg.id,mine.id,KUTSCHE)))
        assertEquals(0L,s.zustand.kapitelZugplan().goldfoerderung)
        s.pruefeStillgelegteGruben(ich)
        assertEquals(listOf(Fahrt(markt.id,mine.id,KUTSCHE)),s.zustand.kapitel!!.fahrten)
        assertTrue(s.zustand.kapitelZugplan().goldfoerderung>0)
        assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
    }

    @Test fun versorgtDenStegDurchAnschlussAnDenMarkt() {
        val s=sitzung(listOf(markt,steg,mine.copy(feld=nah)))
        s.pruefeStillgelegteGruben(ich)
        assertTrue(steg.id in s.zustand.kapitel!!.netz(markt))
        assertTrue(s.zustand.kapitelZugplan().goldfoerderung>0)
    }

    @Test fun gibtNurUnversorgteGrubenOhneAufgelaufenesGoldAuf() {
        val ort=markt.copy(versorgt=false,lager=emptyMap())
        for (kg in listOf(0,3)) {
            val s=sitzung(listOf(ort,steg,mine.copy(feld=nah,grubengold=kg)))
            s.pruefeStillgelegteGruben(ich)
            assertEquals(kg>0,s.zustand.kapitel!!.bauten.any { it.id==mine.id })
            assertEquals(kg.toLong(),s.zustand.kapitel!!.spielergold())
        }
    }
}
