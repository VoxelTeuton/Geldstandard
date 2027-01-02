package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.Serializable
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.generierung.*
import de.teutonstudio.zentralbank.fachlogik.engine.StandardSpielEngine
import de.teutonstudio.zentralbank.fachlogik.ablauf.SpielAblauf
import de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.Json

class KapitelTest {
    @Test fun schwellen() {
        var g=Goldbilanz()
        for(i in 1..104) {
            g=g.copy(foerderung=10).messen(10L*i)
            assertEquals(i>=7,g.entdeckt)
            assertEquals(i>=104,(g.mittel ?: Bruch.von(1))<Bruch.von(1,100))
            assertEquals(g,g.messen(10L*i))
        }
        assertFalse(g.copy(bank=840).fiatFaellig(160,5))
        assertTrue(g.copy(bank=841).fiatFaellig(159,5))
    }

    @Test fun tausch() {
        val b=Tauschbuch().buchen(Tausch(1,1,BRETTER,2,ZIEGEL,4),true).aktualisieren(1,1,true)
        assertEquals(3 to 1,b.kurs(ZIEGEL,BRETTER)!!.steg())
        val neu=b.buchen(Tausch(2,2,ZIEGEL,16,BRETTER,8),true)
        assertEquals(b.kurse,neu.aktualisieren(2,2,true).kurse)
        assertEquals(b.kurse,b.aktualisieren(9,12,true).kurse)
        val c=Tauschbuch().buchen(Tausch(1,1,BRETTER,1,ZIEGEL,4),true)
            .buchen(Tausch(2,2,BRETTER,2,ZIEGEL,4,3),true).aktualisieren(2,2,false)
        assertEquals(2 to 3,c.kurs(BRETTER,ZIEGEL)!!.steg())
        assertEquals(c.kurse,c.aktualisieren(2,2,true).kurse)
    }

    @Test fun tauschkuerztAlleGemeinsamenFaktorenUnabhaengigVonDerRichtung() {
        assertEquals(16 to 3,tauschverhaeltnis(80,15))
        assertEquals(3 to 16,tauschverhaeltnis(15,80))
        assertEquals(2 to 3,tauschverhaeltnis(72,108))
        assertEquals(1 to 1,tauschverhaeltnis(Int.MAX_VALUE,Int.MAX_VALUE))
        assertEquals(17 to 5,tauschverhaeltnis(17,5))
        val buch=Tauschbuch().buchen(Tausch(1,1,EISEN,80,GOLD,15),true)
            .buchen(Tausch(2,2,GOLD,6,EISEN,32),true).aktualisieren(2,2,true)
        assertEquals(Kurs(EISEN,Bruch.von(16),GOLD,Bruch.von(3)),buch.kurs(EISEN,GOLD))
        assertEquals(18 to 3,buch.kurs(EISEN,GOLD)!!.steg())
        assertEquals(5 to 16,buch.kurs(GOLD,EISEN)!!.steg())
        assertEquals(112L,buch.volumen[EISEN])
        assertEquals(21L,buch.kilo)
    }

    @Test fun preise() {
        var b=Tauschbuch()
        for((i,w) in listOf(BRETTER,NAHRUNG,WOLLE).withIndex()) {
            b=b.buchen(Tausch(1,1,GOLD,listOf(20,30,25)[i],w,100),true)
                .buchen(Tausch(1,1,w,1,ZIEGEL,1),true)
        }
        assertEquals(Bruch.von(1,4),b.aktualisieren(1,1,true).goldpreise()[ZIEGEL])
        val buch=Tauschbuch(volumen=mapOf(BRETTER to 120L,ZIEGEL to 90L,NAHRUNG to 30L))
        assertEquals(listOf(4L,3L,1L),buch.korb().values.toList())
        val gold=Tauschbuch(goldwaren=mapOf(BRETTER to 8L,ZIEGEL to 6L),kilo=5)
        assertEquals(Geld.cent(180),gold.ankauf(mapOf(BRETTER to Geld.cent(50), ZIEGEL to Geld.mark(1))))
        assertEquals(Geld.cent(216),gold.ankauf(mapOf(BRETTER to Geld.cent(75), ZIEGEL to Geld.mark(1))))
    }

    @Test fun karten() {
        val fehler=mutableListOf<String>()
        for(f in KartenKatalog.familien) for(a in f.aufloesungen) {
            val k=KartenRessourcen.vorlage(a.dateiname).alsSpielkarte()
            val n=k.startplaetze(a.empfohleneSpieler.last).size
            if(n<a.empfohleneSpieler.last) fehler+="$n ${a.dateiname}"
            assertTrue(k.kapitelWarnungen().isEmpty())
        }
        assertEquals(emptyList<String>(),fehler)
    }

    @Test fun replay() {
        val start=erstelleSchnellspiel(42)
        val s=start.spieler.first().id
        val voll=BeobachtungsAuswertung.fuerSpieler(start,s)
        assertNotNull(voll.karte)
        assertEquals(voll.copy(karte=null), BeobachtungsAuswertung.fuerSpieler(start,s,mitKartenbeobachtung=false))
        val sicht=voll.kapitelspiel!!
        assertFalse(sicht.karte!!.vorkommen.any { it.art in setOf(VorkommensArt.KOHLE,VorkommensArt.EISENERZ) })
        val engine=StandardSpielEngine()
        var z=start
        val ablauf=SpielAblauf(start)
        fun setzen(a: Auftrag) {
            val result=engine.anwenden(z,z.auftrag(a)).getOrThrow()
            z=result.zustand
            ablauf.ereignisAnwenden(result.ereignisse.single()).getOrThrow()
            assertEquals(z,ablauf.zustand)
        }
        repeat(z.spieler.size) {
            val plan=z.startvorschlag()!!
            val markt=Auftrag(BAU,bau=BAHNHOF,ecke=plan.ecke)
            assertTrue(engine.anwenden(z,z.auftrag(Auftrag(ENDE))).isFailure)
            assertTrue(engine.anwenden(z,z.auftrag(Auftrag(BAU,bau=FOERSTER,feld=plan.felder[FOERSTER]))).isFailure)
            setzen(markt)
            assertTrue(engine.anwenden(z,z.auftrag(markt)).isFailure)
            setzen(Auftrag(VERWERFEN))
            assertEquals(7,z.rundeNullRestbestand!!.getValue(z.aktiverSpieler!!).size)
            setzen(markt)
            for ((typ,feld) in plan.felder) setzen(Auftrag(BAU,bau=typ,feld=feld))
            assertTrue(z.rundeNullRestbestand!!.getValue(z.aktiverSpieler!!).isEmpty())
            setzen(Auftrag(ENDE))
        }
        assertEquals(Spielabschnitt.REGULAER,z.spielabschnitt)
        assertEquals(0,z.rundenzähler)
        assertTrue(z.kapitel!!.reiche.values.all { it.frei[Fahrzeug.KUTSCHE]==3 })
        assertTrue(z.spieler.all { it.rohstoffe==mapOf(NAHRUNG to 6) })
        repeat(z.spieler.size) {
            val schritt=engine.anwenden(z,z.auftrag(Auftrag(ENDE))).getOrThrow()
            z=schritt.zustand
            ablauf.ereignisAnwenden(schritt.ereignisse.single()).getOrThrow()
        }
        assertEquals(1,z.rundenzähler)
        assertEquals(6,z.spieler.first().rohstoffe[NAHRUNG])
        assertEquals(z,ablauf.zustand)
        assertEquals(z,Json.decodeFromString(SpielZustand.serializer(),Json.encodeToString(SpielZustand.serializer(),z)))
    }
}
