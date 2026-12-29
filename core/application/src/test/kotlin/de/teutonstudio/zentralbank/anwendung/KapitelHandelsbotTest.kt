package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KapitelHandelsbotTest {
    private val ich=SpielerId("Bot")
    private val nachbar=SpielerId("Nachbar")
    private val hex=KartenHexagon(radius=9)
    private val welt=Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val lager=mapOf(NAHRUNG to 5,STAMM to 3)
    private val markt=Bau(1,ich,BAHNHOF,ecke=KartenEcke(-6,0),lager=lager)
    private val anderer=markt.copy(id=2,besitzer=nachbar,ecke=KartenEcke(6,0))
    private val basis=Kapitelstand(reiche=mapOf(ich to Reich(),nachbar to Reich()),nummer=10,bauten=listOf(markt,anderer))

    private fun sitzung(k: Kapitelstand=basis, steuerung: SpielerSteuerung=SpielerSteuerung.MENSCH): SpielSitzung {
        val spieler=listOf(Spieler(ich,"Bot",steuerung=SpielerSteuerung.BOT),Spieler(nachbar,"Nachbar",steuerung=steuerung))
        return SpielSitzung(SpielZustand(karte=welt,kapitel=k,aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            spieler=spieler.map { p -> p.copy(rohstoffe=Rohstoff.entries.associateWith { w ->
                k.von(p.id).sumOf { it.bestand(w) }
            }.filterValues { it>0 }) }))
    }

    @Test fun anfrageAnSpielerOderBotErstNachZustimmungMitLinieUndRabatt() {
        for (steuerung in SpielerSteuerung.entries) {
            val s=sitzung(steuerung=steuerung)
            assertTrue(s.kapitelBotZug())
            val offen=s.zustand.kapitel!!
            val vertrag=offen.vertraege.single()
            assertEquals(HANDELSBUENDNIS,vertrag.art)
            assertEquals(nachbar,vertrag.an)
            assertFalse(offen.handelspartner(ich,nachbar))
            assertTrue(offen.fahrten.isEmpty())
            if (steuerung==SpielerSteuerung.BOT) assertTrue(s.kapitelBotZug()) else {
                s.aktionAnwenden(s.zustand.auftrag(vertrag.antwort(true))).getOrThrow()
                s.aktionAnwenden(s.zustand.auftrag(Auftrag(ENDE))).getOrThrow()
            }
            assertTrue(s.kapitelBotZug())
            val k=s.zustand.kapitel!!
            assertTrue(k.handelspartner(ich,nachbar))
            assertEquals(KUTSCHE,k.fahrten.single().mittel)
            for (ort in listOf(markt,anderer)) {
                val kosten=k.standortkosten(ort.besitzer,welt=welt).getValue(ort.id)
                assertEquals(mapOf(STAMM to 1),kosten.handelsrabatt)
                assertEquals(setOf(ort.id),k.netz(ort))
            }
            assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())
        }
    }

    @Test fun nachAblehnungKeineFahrtUndKeineSofortigeNeuanfrage() {
        val s=sitzung()
        assertTrue(s.kapitelBotZug())
        val anfrage=s.zustand.kapitel!!.vertraege.single()
        s.aktionAnwenden(s.zustand.auftrag(anfrage.antwort(false))).getOrThrow()
        s.aktionAnwenden(s.zustand.auftrag(Auftrag(ENDE))).getOrThrow()
        assertTrue(s.kapitelBotZug())
        assertTrue(s.zustand.kapitel!!.fahrten.isEmpty())
        assertTrue(s.zustand.kapitel!!.vertraege.isEmpty())
    }

    @Test fun keinHandelsangebotOhneErreichbarenPartner() {
        val s=sitzung(basis.copy(bauten=listOf(markt,anderer.copy(ecke=KartenEcke(16,0)))))
        assertTrue(s.kapitelBotZug())
        assertTrue(s.zustand.kapitel!!.vertraege.isEmpty())
    }

    @Test fun stegTauschtNurUeberschuesseFuerEinenEchtenEngpass() {
        fun handel(ziegel: Int, staemme: Int, kurs: Boolean): Kapitelstand {
            val steg=markt.copy(typ=HAFEN,lager=mapOf(ZIEGEL to ziegel,STAMM to staemme,NAHRUNG to 5))
            val buch=if (kurs) Tauschbuch(kurse=listOf(Kurs(ZIEGEL,Bruch.von(1),STAMM,Bruch.von(1)))) else Tauschbuch()
            val s=sitzung(basis.copy(bauten=listOf(steg,anderer),handel=buch))
            s.stegtauschPlanen(ich) { s.zustand.spieler.first().rohstoffe.getOrDefault(it,0) }
            return s.zustand.kapitel!!
        }
        val beleg=handel(8,1,true).handelsarchiv.single()
        assertNull(beleg.partner)
        assertEquals(ZIEGEL,beleg.geben)
        assertEquals(STAMM,beleg.nehmen)
        assertEquals(2,beleg.menge)
        assertTrue(handel(4,1,true).handelsarchiv.isEmpty())
        assertTrue(handel(8,1,false).handelsarchiv.isEmpty())
        assertTrue(handel(8,12,true).handelsarchiv.isEmpty())
    }
}
