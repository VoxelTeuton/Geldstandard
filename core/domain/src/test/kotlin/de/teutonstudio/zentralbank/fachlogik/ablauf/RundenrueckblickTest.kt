package de.teutonstudio.zentralbank.fachlogik.ablauf

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RundenrueckblickTest {
    private fun SpielAblauf.buchen(a: Auftrag) {
        KapitelRegeln.schritt(zustand,zustand.auftrag(a)).ereignisse.forEach { ereignisAnwenden(it).getOrThrow() }
    }

    @Test fun vonDerLetztenEigenenAufstellungBisVorDenNeuenZug() {
        val basis=erstelleSchnellspiel(42)
        val start=basis.copy(spieler=basis.spieler.mapIndexed { i,s ->
            s.copy(steuerung=if (i==1) SpielerSteuerung.BOT else SpielerSteuerung.MENSCH)
        })
        val spiel=SpielAblauf(start)
        val ids=start.spieler.map { it.id }
        assertNull(spiel.rueckblickFuer(ids.first()))
        for ((i,id) in ids.withIndex()) {
            val plan=spiel.zustand.startvorschlag()!!
            val markt=Auftrag(BAU,bau=BauteilTyp.BAHNHOF,ecke=plan.ecke)
            spiel.buchen(markt)
            spiel.buchen(Auftrag(VERWERFEN))
            spiel.buchen(markt)
            for ((typ,feld) in plan.felder) spiel.buchen(Auftrag(BAU,bau=typ,feld=feld))
            spiel.buchen(Auftrag(ENDE))
            assertNull(spiel.rueckblickFuer(id))
            if (i==0) assertNull(spiel.rueckblickFuer(ids[1]))
            if (i==1) assertEquals(ids.take(2),spiel.rueckblickFuer(ids[2])!!.zuege.map { it.spieler })
        }
        val erste=spiel.rueckblickFuer(ids.first())!!
        assertEquals(1,erste.runde)
        assertEquals(ids,erste.zuege.map { it.spieler })
        assertTrue(erste.zuege[1].bot)
        for (z in erste.zuege) {
            assertEquals(7,z.aktionen.size)
            assertTrue(z.aktionen.first().ort is KartenOrt.Ecke)
            assertTrue(z.aktionen.drop(1).all { it.ort is KartenOrt.Feld })
        }
        spiel.buchen(Auftrag(ENDE))
        spiel.buchen(Auftrag(ENDE))
        val jetzt=spiel.rueckblickFuer(ids[2])!!
        assertEquals(ids.drop(2)+ids.take(2),jetzt.zuege.map { it.spieler })
        assertTrue(jetzt.zuege.takeLast(2).all { it.runde==1 && it.aktionen.isEmpty() })
        assertEquals(jetzt,Json.decodeFromString(Rundenrueckblick.serializer(),Json.encodeToString(Rundenrueckblick.serializer(),jetzt)))
        val geladen=SpielAblauf(start,spiel.ereignisVerlauf.angewandteEreignisse)
        assertEquals(jetzt,geladen.rueckblickFuer(ids[2]))
        geladen.rueckgaengig()
        assertNull(geladen.rueckblickFuer(ids[2]))
        geladen.wiederholen().getOrThrow()
        assertEquals(jetzt,geladen.rueckblickFuer(ids[2]))
    }

    @Test fun einzelspielerWechseltAuchBeiGleichemNamenDieZugnummer() {
        val basis=erstelleSchnellspiel(42)
        val s=basis.spieler.first().copy(steuerung=SpielerSteuerung.MENSCH)
        val k=Kapitelstand(nummer=2,reiche=mapOf(s.id to Reich()),
            bauten=listOf(Bau(1,s.id,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(Rohstoff.NAHRUNG to 8))))
        val spiel=SpielAblauf(basis.copy(alleinspiel=true,spieler=listOf(s),kapitel=k,
            spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null))
        repeat(2) { i ->
            spiel.buchen(Auftrag(ENDE))
            val blick=spiel.rueckblickFuer(s.id)!!
            assertEquals(i+1,blick.zuege.single().runde)
            assertEquals(i+2,blick.runde)
        }
    }

    @Test fun klassischerProzugUndEpizugGehoerenZusammen() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val spiel=SpielAblauf(SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"))))
        spiel.ereignisAnwenden(ProzugBegonnen(1)).getOrThrow()
        spiel.ereignisAnwenden(ProzugErfolgreichAbgeschlossen(1)).getOrThrow()
        assertNull(spiel.rueckblickFuer(a))
        spiel.ereignisAnwenden(ZugBeendet).getOrThrow()
        assertNull(spiel.rueckblickFuer(a))
        val blick=spiel.rueckblickFuer(b)!!
        assertEquals(a,blick.zuege.single().spieler)
        spiel.ereignisAnwenden(ProzugBegonnen(2)).getOrThrow()
        assertEquals(blick,spiel.rueckblickFuer(b))
    }

    @Test fun nurDerVerbliebeneLagerbauZeigtAufSeinFeld() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val hex=KartenHexagon(radius=9)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) },gitterringe=true,nahrungskette=true)
        val ecke=KartenEcke(0,0)
        val orte=angrenzendeFelder(ecke)
        val markt=Bau(1,a,BauteilTyp.BAHNHOF,ecke=ecke,lager=mapOf(
            Rohstoff.NAHRUNG to 6,Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 3,Rohstoff.STAMM to 2))
        val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=welt,
            zugStatus=ZugStatus(1,a,ZugPhase.Zug),kapitel=Kapitelstand(nummer=3,reiche=mapOf(a to Reich(),b to Reich()),
                bauten=listOf(markt,Bau(2,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(6,0)))))
        val spiel=SpielAblauf(z)
        spiel.buchen(Auftrag(BAU,bau=BauteilTyp.LAGER,feld=orte.first()))
        spiel.buchen(Auftrag(ABRISS,3,bestaetigt=true))
        spiel.buchen(Auftrag(BAU,bau=BauteilTyp.LAGER,feld=orte.last()))
        spiel.buchen(Auftrag(ENDE))
        val bau=spiel.rueckblickFuer(b)!!.zuege.single().aktionen.single()
        assertEquals(BauteilTyp.LAGER,bau.bau)
        assertEquals(KartenOrt.Feld(orte.last()),bau.ort)
        assertEquals(4,bau.nummer)
    }
}
