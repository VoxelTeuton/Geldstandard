package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GoldfelderTest {
    private val a = SpielerId("A")
    private val b = SpielerId("B")
    private val ecke = KartenEcke(0,0)
    private val feld = angrenzendeFelder(ecke).first()
    private val hex = KartenHexagon(radius=5)
    private val markt = Bau(1,a,BAHNHOF,ecke=ecke,lager=mapOf(NAHRUNG to 5, STAMM to 5, BRETTER to 4, ZIEGEL to 2))
    private val grube = Bau(2,a,GOLDMINE,feld=feld)
    private val start = SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),
        karte=Spielkarte(id="gold",name="Gold",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.GEBIRGE) },
            vorkommen=listOf(RohstoffVorkommen(feld,VorkommensArt.GOLD))),
        zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        kapitel=Kapitelstand(bauten=listOf(markt),nummer=2,reiche=mapOf(a to Reich(),b to Reich()),
            goldfelder=listOf(Goldfeld(feld,11))))
    private val bau = Auftrag(BAU,bau=GOLDMINE,feld=feld)
    private val abriss = Auftrag(ABRISS,2,bestaetigt=true)
    private fun SpielZustand.tue(auftrag: Auftrag) = KapitelRegeln.schritt(this,auftrag(auftrag)).zustand
    private fun SpielZustand.runde() = tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
    private fun spiel(rest: Int?, mine: Bau=grube) = start.copy(kapitel=start.kapitel!!.copy(
        nummer=3,bauten=listOf(markt,mine),goldfelder=listOf(Goldfeld(feld,rest,erschlossen=true))))

    @Test fun vorlagenErhaltenBeideArtenUndKeineDoppelbelegung() {
        // Die Testkarte hat genau ein Goldvorkommen vor der Verteilung.
        val z=start.kapitelStart(generiert=true,seed=3)
        val felder=z.kapitel!!.goldfelder!!
        assertEquals(4,felder.size)
        assertEquals(1,felder.count { it.vorrat==null })
        assertTrue(felder.all { it.vorrat==null || it.vorrat in 10..15 || it.vorrat in 25..40 })
        assertEquals(felder.map { it.feld }.toSet(),z.karte!!.vorkommen.filter { it.art==VorkommensArt.GOLD }.map { it.position }.toSet())
        assertTrue(z.kapitelsicht(z.spieler.first().id).kapitel!!.goldfelder!!.isEmpty())
    }

    @Test fun fundErstNachRundenwechselUndBeiAllenGleich() {
        val plan = start.tue(bau)
        val abbruch = plan.tue(abriss).runde()
        assertTrue(abbruch.kapitel!!.reiche.values.all { it.goldmeldungen.isEmpty() })
        assertFalse(abbruch.kapitel.goldfelder!!.single().erschlossen)
        val weiter = plan.tue(Auftrag(ENDE))
        for (z in listOf(plan,weiter)) for (id in listOf(a,b)) {
            val k = z.kapitelsicht(id).kapitel!!
            assertTrue(k.goldfelder!!.isEmpty())
            assertTrue(k.bauverlauf?.anfang?.goldfelder.isNullOrEmpty())
            assertTrue(k.reiche.getValue(id).goldmeldungen.isEmpty())
            assertNull(k.goldfund(k.bau(2)))
        }
        val neu = weiter.tue(Auftrag(ENDE))
        val fund = Goldfund(11,2)
        assertEquals(6,fund.runden)
        for (r in neu.kapitel!!.reiche.values) {
            val m = r.goldmeldungen.single()
            assertEquals(1,m.runde)
            assertEquals(fund,m.fund)
        }
        val danach=neu.tue(Auftrag(ENDE))
        assertEquals(fund,danach.kapitel!!.reiche.getValue(b).goldmeldungen.first().fund)
        assertEquals(9,danach.kapitel.goldfeld(grube)!!.rest)
        val json=Json.encodeToString(SpielZustand.serializer(),danach)
        assertEquals(danach,Json.decodeFromString(SpielZustand.serializer(),json))
    }

    @Test fun pauseAbrissUndBesitzerwechselErhaltenDenRest() {
        val pause = spiel(11).tue(Auftrag(PAUSE,2)).runde()
        assertEquals(11,pause.kapitel!!.goldfeld(grube)!!.rest)
        val aktiv = pause.tue(Auftrag(PAUSE,2)).runde()
        assertEquals(9,aktiv.kapitel!!.goldfeld(grube.copy(besitzer=b))!!.rest)
        val neu=aktiv.tue(abriss).tue(bau).runde()
        assertEquals(9,neu.kapitel!!.goldfeld(neu.kapitel.bau(3))!!.rest)
        assertEquals(5,neu.kapitel.goldfund(neu.kapitel.bau(3))!!.runden)
    }

    @Test fun letzteTeilfoerderungUndAbholungZaehlenNurEinmal() {
        val z=spiel(1,grube.copy(modern=true,grubengold=2))
        assertEquals(1L,z.kapitel!!.prognose())
        assertEquals(1L,z.kapitelZugplan().goldfoerderung)
        val ende=z.runde()
        assertEquals(3L,ende.kapitel!!.spielergold())
        assertEquals(3,ende.kapitel.bau(1).bestand(GOLD))
        assertEquals(0L,ende.kapitel.prognose())
        assertEquals(0L,ende.kapitelZugplan().goldfoerderung)
        assertThrows(IllegalArgumentException::class.java) { ende.tue(abriss).tue(bau) }
        val fern=z.copy(kapitel=z.kapitel.copy(bauten=listOf(grube.copy(modern=true))))
        assertEquals(1,fern.runde().runde().kapitel!!.bau(2).grubengold)
    }

    @Test fun erschoepfungWirdBeimLetztenKiloProFeldEinmalGemeldet() {
        for (modern in listOf(false,true)) {
            val mine=grube.copy(modern=modern)
            val stand=spiel(1,mine)
            for (z in listOf(stand,stand.copy(kapitel=stand.kapitel!!.copy(bauten=listOf(mine))))) {
                val ende=z.tue(Auftrag(ENDE))
                val meldung=Goldmeldung(a,2,0,Goldereignis.ERSCHOEPFT,feld=feld)
                val geladen=Json.decodeFromString(SpielZustand.serializer(),Json.encodeToString(SpielZustand.serializer(),ende))
                assertEquals(VorkommensArt.GOLD,geladen.karte!!.vorkommenAn(feld))
                for (id in listOf(a,b)) {
                    val sicht=geladen.kapitelsicht(id)
                    assertNull(sicht.karte!!.vorkommenAn(feld))
                    val reich=sicht.kapitel!!.reiche.getValue(id)
                    assertEquals(listOf(meldung),reich.goldmeldungen.filter { it.art==Goldereignis.ERSCHOEPFT })
                }
                val danach=geladen.tue(Auftrag(ENDE)).runde()
                assertTrue(danach.kapitel!!.reiche.values.all { r -> r.goldmeldungen.none { it.art==Goldereignis.ERSCHOEPFT } })
            }
        }
        for (rest in listOf(null,3)) {
            assertTrue(spiel(rest).runde().kapitel!!.reiche.values.all { r -> r.goldmeldungen.none { it.art==Goldereignis.ERSCHOEPFT } })
        }
    }

    @Test fun tiefengoldBleibtAuchMitRingUndModernisierungBeiEinemKilo() {
        var z=spiel(null,grube.copy(modern=true))
        repeat(3) {
            assertEquals(1L,z.kapitel!!.prognose())
            assertEquals(1L,z.kapitelZugplan().goldfoerderung)
            z=z.runde()
        }
        assertEquals(3L,z.kapitel!!.spielergold())
        assertNull(z.kapitel!!.goldfund(grube)!!.runden)
    }

    @Test fun nullprobenErstNachErschoepfungUndPrognoseWieAbrechnung() {
        val z=spiel(3)
        val buch=grundwaren.fold(Tauschbuch()) { h,w -> h.buchen(Tausch(0,1,w,3,GOLD,1),true) }
        val k=z.kapitel!!.copy(bauten=listOf(grube),handel=buch.aktualisieren(0,1,true))
        var stand=z.copy(kapitel=k)
        val pause=stand.tue(Auftrag(PAUSE,2)).runde()
        assertTrue(pause.kapitel!!.gold.proben.isEmpty())
        val ausblick=stand.goldausblick(stand.kapitelZugplan())!!
        assertEquals(8,ausblick.rundenBisGrenze)
        assertEquals(listOf(1L,1L,0L,0L),ausblick.folgerunden(0).take(4).map { it.ertrag })
        repeat(8) { i ->
            assertEquals(8-i,stand.goldausblick(stand.kapitelZugplan())!!.rundenBisGrenze)
            stand=stand.runde()
        }
        assertEquals(Standard.GOLDSTANDARD,stand.kapitel!!.standard)
        assertEquals(3L,stand.kapitel!!.spielergold())
    }
}
