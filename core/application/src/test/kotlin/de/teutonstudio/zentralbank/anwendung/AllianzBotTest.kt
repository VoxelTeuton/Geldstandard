package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test

class AllianzBotTest {
    @Test fun botBautPanzerUndBelagertHauptbahnhof() {
        val a = SpielerId("A")
        val b = SpielerId("B")
        val hex = KartenHexagon(radius=4)
        val welt = Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val vorrat = mapOf(Rohstoff.STAHL to 3, Rohstoff.DIESEL to 3)
        val k = Kapitelstand(standard=Standard.GOLDSTANDARD,nummer=3,reiche=mapOf(a to Reich(),b to Reich()),
            kriege=listOf(Krieg(a,b,international=true)),
            bauten=listOf(Bau(1,a,BauteilTyp.HAUPTBAHNHOF,ecke=KartenEcke(0,0),modern=true),
                Bau(2,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(2,0),modern=true,lager=vorrat)))
        val z = SpielZustand(spieler=listOf(Spieler(b,"Bot",steuerung=SpielerSteuerung.BOT,rohstoffe=vorrat),Spieler(a,"Anna")),
            aktiverSpieler=b,zugStatus=ZugStatus(1,b,ZugPhase.Zug),karte=welt,kapitel=k)
        val sitzung = SpielSitzung(z)
        assertTrue(sitzung.kapitelBotZug())
        val neu = sitzung.zustand.kapitel!!
        assertEquals(1,neu.truppen.single().belagert)
        assertEquals(0,neu.bau(2).lager.values.sum())
        assertEquals(a,sitzung.zustand.aktiverSpieler)
    }
}
