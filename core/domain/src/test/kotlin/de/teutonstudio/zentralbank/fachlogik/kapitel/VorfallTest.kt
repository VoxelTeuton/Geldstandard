package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorfallart.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class VorfallTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val e=KartenEcke(0,0)
    private val hex=KartenHexagon(radius=5)
    private val feld=angrenzendeFelder(e).first()
    private val welt=Spielkarte(id="industrie",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,if (it==feld) GelaendeTyp.GEBIRGE else GelaendeTyp.EBENE) })
    private val bahnhof=Bau(1,a,BAHNHOF,ecke=e,modern=true,lager=mapOf(
        NAHRUNG to 8,KOHLE to 8,BRETTER to 5,ZIEGEL to 5,EISEN to 10))
    private val mine=Bau(2,a,EISENMINE,feld=feld,modern=true)
    private val k=Kapitelstand(Standard.FIAT,mapOf(a to Reich(),b to Reich()),listOf(bahnhof,mine),nummer=20)
    private val z=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=welt,kapitel=k,
        aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),rundenzähler=1)

    private fun SpielZustand.buche(befehl: Auftrag=Auftrag(ENDE)) =
        KapitelRegeln.schritt(this,auftrag(befehl)).zustand

    private fun start(art: Vorfallart, stand: Kapitelstand=k): SpielZustand =
        (1..5000).asSequence().map { z.copy(kapitel=stand,rundenzähler=it) }.first {
            it.buche().kapitel!!.reiche.getValue(a).vorfaelle.singleOrNull()?.art==art
        }

    @Test fun fairnessFuegtNurNaturereignisseHinzuUndLaesstDenGrundwurfUnveraendert() {
        val fair = k.copy(fairnessModus=true,reiche=k.reiche+(a to Reich(expansion=Expansion(2,3,3))))
        assertEquals(17,fair.industrierisiko(welt,a,1))
        assertEquals(0,fair.copy(bauten=listOf(bahnhof,mine.copy(pausiert=true))).industrierisiko(welt,a,1))
        val vorher = start(MINENUNGLUECK)
        assertEquals(MINENUNGLUECK,vorher.copy(kapitel=fair).buche().kapitel!!.reiche.getValue(a).vorfaelle.single().art)
        for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT)) {
            val stand = fair.copy(standard=standard)
            val zug = (1..200).asSequence().map { z.copy(kapitel=stand,rundenzähler=it) }
                .first { Buchung(it).wurf(a).nextInt(100) in 2..16 }
            val schritt = KapitelRegeln.schritt(zug,zug.auftrag(Auftrag(ENDE)))
            assertEquals(schritt.zustand,KapitelRegeln.anwenden(zug,schritt.ereignisse.single()))
            val ende = schritt.zustand.kapitel!!
            assertTrue(ende.reiche.getValue(a).vorfaelle.single().art in setOf(ERDBEBEN,ASTEROIDENEINSCHLAG))
            assertEquals(0,ende.industrierisiko(welt,a,zug.rundenzähler))
            val normal = zug.copy(kapitel=stand.copy(fairnessModus=false)).buche()
            assertTrue(normal.kapitel!!.reiche.getValue(a).vorfaelle.isEmpty())
        }
    }

    @Test fun nurFertigeAktiveIndustrieAufLandZaehltBisZurObergrenze() {
        for (standard in Standard.entries) {
            assertEquals(if (standard==Standard.ROHSTOFF) 0 else 2,k.copy(standard=standard).industrierisiko(welt,a,1))
        }
        assertEquals(0,k.industrierisiko(welt,a,0))
        val ohne=k.copy(bauten=listOf(bahnhof,mine.copy(imBau=true),mine.copy(modern=false),mine.copy(zerstoert=true),
            mine.copy(werksausfall=true),mine.copy(pausiert=true),mine.copy(typ=LAGER),mine.copy(besitzer=b)))
        assertEquals(0,ohne.industrierisiko(welt,a,1))
        assertEquals(0,k.industrierisiko(welt.copy(gelaendefelder=emptyList()),a,1))
        val viele=k.copy(bauten=listOf(bahnhof)+hex.felder().take(30).mapIndexed { i,f -> mine.copy(id=i+2,feld=f) })
        assertEquals(30,viele.industrierisiko(welt,a,1))
    }

    @Test fun mehrereIndustrieunfaelleTreffenVerschiedeneBetriebeUndAlteAusfaelleEnden() {
        val betriebe=hex.felder().take(17).mapIndexed { i,f -> mine.copy(id=i+2,feld=f,werksausfall=i==0) }
        val stand=k.copy(bauten=listOf(bahnhof,Bau(19,a,GROSSHAFEN,ecke=KartenEcke(2,0),modern=true))+betriebe)
        val vorher=(1..500).asSequence().map { z.copy(kapitel=stand,rundenzähler=it) }.first {
            val buch=it.buche().kapitel!!.reiche.getValue(a).vorfaelle
            buch.size==2 && buch.all { v -> v.art.ausfall }
        }
        val neu=vorher.buche().kapitel!!
        assertFalse(neu.bau(2).werksausfall)
        assertEquals(2,neu.bauten.count { it.werksausfall })
        assertEquals(0,neu.industrierisiko(welt,a,vorher.rundenzähler))
        assertEquals(30,neu.industrierisiko(welt,a,vorher.rundenzähler+1))
        assertEquals(neu,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),neu)))
    }

    @Test fun unglueckKostetGenauEineEigeneProduktionUndBleibtPrivatNachspielbar() {
        val vorher=start(MINENUNGLUECK)
        val schritt=KapitelRegeln.schritt(vorher,vorher.auftrag(Auftrag(ENDE)))
        val event=schritt.ereignisse.single() as KapitelGebucht
        val ende=schritt.zustand
        val stand=ende.kapitel!!
        val eintrag=stand.reiche.getValue(a).vorfaelle.single()
        assertTrue(stand.bau(2).werksausfall)
        assertFalse(stand.bau(2).zerstoert)
        assertEquals(listOf(1),eintrag.umgebung.map { it.id })
        assertTrue(eintrag.umgebung.single().lager.isEmpty())
        assertEquals(listOf(mine),eintrag.betriebe)
        assertEquals(stand,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),stand)))
        assertEquals(ende,KapitelRegeln.anwenden(vorher,event))
        assertFalse(KapitelRegeln.anwenden(vorher,event.copy(ereignisbuch=false)).kapitel!!.bau(2).werksausfall)
        assertTrue(ende.kapitelsicht(b).kapitel!!.reiche.getValue(a).vorfaelle.isEmpty())
        val zug=ende.buche()
        assertTrue(zug.kapitelZugplan().rezepte[2].isNullOrEmpty())
        assertThrows(IllegalArgumentException::class.java) { zug.buche(Auftrag(REPARIEREN,2)) }
        val danach=zug.buche().buche()
        assertEquals(stand.bau(1).lager[EISEN],danach.kapitel!!.bau(1).lager[EISEN])
        assertTrue(danach.kapitelZugplan().rezepte.getValue(2).isNotEmpty())
        assertEquals(eintrag,danach.kapitel!!.reiche.getValue(a).vorfaelle.single())
    }

    @Test fun werksausfallBlockiertAuchManuelleVerarbeitung() {
        val stand=k.copy(bauten=listOf(bahnhof,mine.copy(typ=STAHLFABRIK)))
        val zug=start(WERKSUNFALL,stand).buche().buche()
        assertEquals(0,zug.kapitel!!.laufzahl(zug.kapitel!!.bau(2)))
        assertThrows(IllegalArgumentException::class.java) { zug.buche(Auftrag(AUTO_AN,2)) }
    }

    @Test fun einschlagHinterlaesstBisZurReparaturEinenKraterUndLaesstDenStandortStehen() {
        val vorher=start(ASTEROIDENEINSCHLAG)
        val schritt=KapitelRegeln.schritt(vorher,vorher.auftrag(Auftrag(ENDE)))
        val alt=(schritt.ereignisse.single() as KapitelGebucht).copy(asteroideneinschlaege=false)
        assertEquals(ERDBEBEN,KapitelRegeln.anwenden(vorher,alt).kapitel!!.reiche.getValue(a).vorfaelle.single().art)
        val ende=schritt.zustand
        val stand=ende.kapitel!!
        assertEquals(mine.copy(zerstoert=true,krater=true),stand.bau(2))
        assertFalse(stand.bau(1).zerstoert)
        assertEquals(stand,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),stand)))
        val reich=stand.reiche.getValue(a)
        assertEquals(Naturmeldung(Naturgefahr.ASTEROIDENEINSCHLAG,listOf(mine)),reich.naturmeldung)
        assertEquals(listOf(mine),reich.vorfaelle.single().betriebe)
        assertTrue(welt.ereignisumgebung(listOf(bahnhof),stand.bauten).single().krater)
        val neu=ende.buche().buche(Auftrag(ALLE_REPARIEREN)).kapitel!!
        assertEquals(mine,neu.bau(2))
        assertEquals(reich.vorfaelle,neu.reiche.getValue(a).vorfaelle)
    }

    @Test fun erdbebenSperrtWeitereSchaedenUndWiederaufbauKostetEinmal() {
        val ende=start(ERDBEBEN).buche()
        val stand=ende.kapitel!!
        assertTrue(stand.bau(2).zerstoert)
        assertFalse(stand.bau(2).abgebrannt)
        assertEquals(0,stand.industrierisiko(welt,a,ende.rundenzähler))
        val reparatur=Auftrag(REPARIEREN,2)
        val neu=ende.buche().buche(reparatur)
        assertFalse(neu.kapitel!!.bau(2).zerstoert)
        for ((w,n) in mine.baukosten()) assertEquals(bahnhof.lager.getValue(w)-n,neu.kapitel!!.bau(1).lager[w])
        assertThrows(IllegalArgumentException::class.java) { neu.buche(reparatur) }
        assertEquals(stand.reiche.getValue(a).vorfaelle,neu.kapitel!!.reiche.getValue(a).vorfaelle)
    }
}
