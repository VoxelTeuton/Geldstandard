package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class NaturgefahrenTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val hex=KartenHexagon(radius=6)
    private val e=KartenEcke(0,0)
    private val nachbar=KartenEcke(2,0)
    private val felder=angrenzendeFelder(KartenKante.zwischen(e,nachbar))
    private val welt=Spielkarte(id="wald",name="Land",hexagon=hex,gelaendefelder=hex.felder().map {
        GelaendeFeld(it,if (it==felder[0]) GelaendeTyp.WALD else GelaendeTyp.EBENE)
    })
    private val vorrat=mapOf(BRETTER to 20,ZIEGEL to 15)
    private val markt=Bau(1,a,GROSSBAHNHOF,ecke=e,lager=vorrat)
    private val wald=Bau(2,a,FOERSTER,feld=felder[0])
    private val acker=Bau(3,a,ACKERBAU,feld=felder[1])
    private val basis=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),
        karte=welt,rundenzähler=1,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        kapitel=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),nummer=10,bauten=listOf(markt,wald,acker)))

    private fun SpielZustand.buche(a: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(a))
        val e=schritt.ereignisse.single() as KapitelGebucht
        val kopie=Json.decodeFromString(KapitelGebucht.serializer(),Json.encodeToString(KapitelGebucht.serializer(),e))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,kopie))
        return schritt.zustand
    }

    @Test fun fairnessErhoehtNurDasEigeneRisikoAuchUnterDerReserve() {
        fun stand(punkte: Int) = basis.kapitel!!.copy(fairnessModus=true,
            reiche=mapOf(a to Reich(expansion=Expansion(punkte)), b to Reich()))
        val k = stand(9)
        assertEquals(0,stand(3).naturgefahr(welt,a,1,emptyMap()))
        assertEquals(3,stand(4).naturgefahr(welt,a,1,emptyMap()))
        assertEquals(15,k.naturgefahr(welt,a,1,emptyMap()))
        assertEquals(45,k.naturgefahr(welt,a,1,vorrat))
        assertEquals(0,k.expansionsrisiko(b))
        assertEquals(0,k.naturgefahr(welt,a,0,vorrat))
        assertEquals(0,k.copy(bauten=listOf(markt,acker)).naturgefahr(welt,a,1,vorrat))
        assertEquals(30,k.copy(fairnessModus=false).naturgefahr(welt,a,1,vorrat))
        val z = (1..200).asSequence().map { basis.copy(rundenzähler=it,
            kapitel=k.copy(bauten=listOf(markt.copy(lager=emptyMap()),wald,acker))) }
            .first { Buchung(it).wurf(a).nextInt(100)<15 }
        val ende = z.buche(Auftrag(ENDE)).kapitel!!
        assertNotNull(ende.reiche.getValue(a).letzterSchaden)
        assertEquals(0,ende.naturgefahr(welt,a,z.rundenzähler,vorrat))
    }

    @Test fun jederFertigeStandortZaehltEinmalAuchNachDemAusbau() {
        val orte = listOf(BAHNHOF,GROSSBAHNHOF,HAFEN,BAHNHOF,GROSSBAHNHOF,HAUPTBAHNHOF,HAFEN,GROSSHAFEN)
            .mapIndexed { i,typ -> Bau(10+i,a,typ,ecke=KartenEcke(i*2,0),modern=i>=3) }
        val stand = basis.kapitel!!.copy(bauten=orte+listOf(wald,acker,markt.copy(imBau=true),
            markt.copy(id=4,besitzer=b),markt.copy(id=5,zerstoert=true),acker.copy(id=6,typ=LAGER)))
        assertEquals(8,stand.freieEreignisse(a,1))
        assertEquals(1,stand.freieEreignisse(b,1))
        val ohne=stand.copy(bauten=listOf(wald,acker))
        assertEquals(0,ohne.naturgefahr(welt,a,1,vorrat))
        assertNotNull(ohne.brandsperre(b,wald,1))
    }

    @Test fun zweiNaturereignisseBleibenImBuchUndAlteZuegeBehaltenEinenWurf() {
        val steg=Bau(4,a,HAFEN,ecke=nachbar)
        val start=basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(markt,steg,wald,acker)))
        val z=(1..500).asSequence().map { start.copy(rundenzähler=it) }.first {
            KapitelRegeln.schritt(it,it.auftrag(Auftrag(ENDE))).zustand.kapitel!!.reiche.getValue(a).vorfaelle.size==2
        }
        val k=z.buche(Auftrag(ENDE)).kapitel!!
        val r=k.reiche.getValue(a)
        assertEquals(2,r.letzterSchaden!!.anzahlInRunde)
        assertEquals(setOf(2,3),r.vorfaelle.map { it.betriebe.single().id }.toSet())
        assertEquals(0,k.freieEreignisse(a,z.rundenzähler))
        assertEquals(2,k.freieEreignisse(a,z.rundenzähler+1))
        val e=KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE))).ereignisse.single() as KapitelGebucht
        val alt=KapitelRegeln.anwenden(z,e.copy(ereignisseJeStandort=false)).kapitel!!
        assertEquals(r.vorfaelle.take(1),alt.reiche.getValue(a).vorfaelle)
    }

    @Test fun alteZugendenBehaltenIhrenRisikowurf() {
        val z=(1..100).asSequence().map { basis.copy(rundenzähler=it) }
            .first { Buchung(it).wurf(a).nextInt(100) in 15..29 }
        val schritt=KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE)))
        val e=schritt.ereignisse.single() as KapitelGebucht
        assertNotNull(schritt.zustand.kapitel!!.reiche.getValue(a).letzterSchaden)
        assertNull(KapitelRegeln.anwenden(z,e.copy(doppeltesRisiko=false)).kapitel!!.reiche.getValue(a).letzterSchaden)
    }

    @Test fun risikoSteigtErstOberhalbDerReserveUndNurAnGefaehrdetenStandorten() {
        val k=basis.kapitel!!
        assertEquals(0,baustoffrisiko(mapOf(STAMM to 6,BRETTER to 6,ZIEGEL to 6,GOLD to 60)))
        assertEquals(2,baustoffrisiko(mapOf(BRETTER to 10,ZIEGEL to 9)))
        assertEquals(20,baustoffrisiko(mapOf(STAMM to 18,ZIEGEL to 10)))
        assertEquals(30,k.naturgefahr(welt,a,1,vorrat))
        assertEquals(0,k.naturgefahr(welt,a,0,vorrat))
        assertEquals(0,k.copy(standard=Standard.GOLDSTANDARD).naturgefahr(welt,a,3,vorrat))
        assertEquals(0,k.copy(bauten=listOf(markt,acker,wald.copy(imBau=true))).naturgefahr(welt,a,3,vorrat))
    }

    @Test fun waldbrandSpringtEinmalUeberUndReparaturVerbrauchtBaustoffe() {
        val start=(1..300).asSequence().map { basis.copy(rundenzähler=it) }.first { z ->
            val neu=KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE))).zustand
            neu.kapitel!!.bauten.count { it.zerstoert }==2
        }
        val ende=start.buche(Auftrag(ENDE))
        val k=ende.kapitel!!
        assertEquals(vorrat,k.bau(1).lager)
        assertEquals(listOf(2,3),k.reiche.getValue(a).letzterSchaden!!.gebaeude)
        assertTrue(k.meldungen.last().contains("Waldbrand"))
        val meldung=Naturmeldung(Naturgefahr.WALDBRAND,listOf(wald.kartenbild(),acker.kartenbild()))
        assertEquals(meldung,k.reiche.getValue(a).naturmeldung)
        assertNull(ende.kapitelsicht(b).kapitel!!.reiche.getValue(a).naturmeldung)
        assertEquals(0,k.naturgefahr(welt,a,start.rundenzähler,vorrat))
        val alt=KapitelRegeln.anwenden(start,KapitelGebucht(a,1,Auftrag(ENDE)))
        assertFalse(alt.kapitel!!.bauten.any { it.zerstoert })
        val repariert=ende.buche(Auftrag(ENDE)).buche(Auftrag(REPARIEREN,2)).buche(Auftrag(REPARIEREN,3))
        assertEquals(mapOf(BRETTER to 16,ZIEGEL to 13),repariert.kapitel!!.bau(1).lager)
        assertFalse(repariert.kapitel.bauten.any { it.zerstoert })
        assertFalse(repariert.kapitel.bauten.any { it.abgebrannt })
        assertEquals(meldung,repariert.kapitel.reiche.getValue(a).naturmeldung)
        val arm=repariert.copy(kapitel=repariert.kapitel.copy(bauten=listOf(markt.copy(lager=emptyMap()),wald,acker)))
        assertNull(arm.buche(Auftrag(ENDE)).kapitel!!.reiche.getValue(a).naturmeldung)
    }

    @Test fun forstunfallVerschontDenAckerUndDerWiederaufbauKostetDenNeubaupreis() {
        val start=(1..300).asSequence().map { basis.copy(rundenzähler=it) }.first { z ->
            val neu=KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE))).zustand
            neu.kapitel!!.bau(wald.id).forstunfallRunde==z.rundenzähler
        }
        val ende=start.buche(Auftrag(ENDE))
        val k=ende.kapitel!!
        val reich=k.reiche.getValue(a)
        assertEquals(listOf(wald.id),reich.letzterSchaden!!.gebaeude)
        assertEquals(listOf(wald.id),k.bauten.filter { it.zerstoert }.map { it.id })
        assertFalse(k.bau(wald.id).abgebrannt)
        assertTrue(reich.brandstiftungen.isEmpty() && reich.kriegsbericht.isEmpty())
        assertNull(reich.naturmeldung)
        assertEquals(0,k.naturgefahr(welt,a,start.rundenzähler,vorrat))
        assertEquals(start.rundenzähler,ende.kapitelsicht(a).kapitel!!.bau(wald.id).forstunfallRunde)
        val zug=ende.buche(Auftrag(ENDE))
        assertEquals(start.rundenzähler,zug.kapitel!!.bau(wald.id).forstunfallRunde)
        val neubau=zug.buche(Auftrag(REPARIEREN,wald.id))
        val neu=neubau.kapitel!!
        assertFalse(neu.bau(wald.id).zerstoert)
        assertNull(neu.bau(wald.id).forstunfallRunde)
        assertTrue(neu.bau(wald.id).imBau)
        assertEquals(0,neu.laufzahl(neu.bau(wald.id)))
        val fertig=neubau.buche(Auftrag(ENDE)).buche(Auftrag(ENDE)).kapitel!!
        assertFalse(fertig.bau(wald.id).imBau)
        assertTrue(fertig.laufzahl(fertig.bau(wald.id))>0)
        val spaeter=zug.buche(Auftrag(ENDE)).buche(Auftrag(ENDE)).buche(Auftrag(REPARIEREN,wald.id))
        assertTrue(spaeter.kapitel!!.bau(wald.id).imBau)
        assertEquals(mapOf(BRETTER to 18,ZIEGEL to 14),neu.bau(markt.id).lager)

        val ereignis=KapitelRegeln.schritt(start,start.auftrag(Auftrag(ENDE))).ereignisse.single() as KapitelGebucht
        val alt=KapitelRegeln.anwenden(start,ereignis.copy(forstunfaelle=false,gemeinsameNaturgefahren=false)).kapitel!!
        assertNull(alt.bau(wald.id).forstunfallRunde)
        assertTrue(alt.bau(wald.id).abgebrannt)
    }

    @Test fun gefaellteFichteKannJedesEigeneFertigeHolzhausTreffen() {
        val kandidaten = listOf(VIEHHOF, ANGLER, WINDMUEHLE, METZGER, BAECKER, BRAUEREI, SCHREINER)
        assertEquals((kandidaten + FOERSTER).toSet(), forstunfallTypen.toSet())
        for (typ in kandidaten) {
            val haus = acker.copy(typ=typ)
            val bauten = listOf(markt,wald,haus)
            val stand = basis.copy(kapitel=basis.kapitel!!.copy(bauten=bauten))
            val z = (1..500).asSequence().map { stand.copy(rundenzähler=it) }.first {
                val k = KapitelRegeln.schritt(it,it.auftrag(Auftrag(ENDE))).zustand.kapitel!!
                k.bau(haus.id).forstunfallRunde == it.rundenzähler
            }
            val ende = z.buche(Auftrag(ENDE))
            val k = ende.kapitel!!
            assertEquals(listOf(haus.id),k.bauten.filter { it.zerstoert }.map { it.id })
            val vorfall = k.reiche.getValue(a).vorfaelle.last()
            assertEquals(Vorfallart.FORSTUNFALL,vorfall.art)
            assertEquals(typ,vorfall.betriebe.single().typ)
            val erneuert = ende.buche(Auftrag(ENDE)).buche(Auftrag(REPARIEREN,haus.id)).kapitel!!.bau(haus.id)
            assertFalse(erneuert.zerstoert)
            assertNull(erneuert.forstunfallRunde)
            val e = KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE))).ereignisse.single() as KapitelGebucht
            val alt = KapitelRegeln.anwenden(z,e.copy(forstunfallAnHolzbauten=false)).kapitel!!
            assertEquals(z.rundenzähler,alt.bau(wald.id).forstunfallRunde)
            assertFalse(alt.bau(haus.id).zerstoert)
            for (ausnahme in listOf(haus.copy(besitzer=b),haus.copy(imBau=true),haus.copy(modern=true),
                                     haus.copy(zerstoert=true),acker)) {
                val ohne = z.copy(kapitel=z.kapitel!!.copy(bauten=listOf(markt,wald,ausnahme)))
                val neu = KapitelRegeln.anwenden(ohne,e).kapitel!!
                assertEquals(z.rundenzähler,neu.bau(wald.id).forstunfallRunde)
                assertNull(neu.bau(haus.id).forstunfallRunde)
            }
        }
    }

    @Test fun keinForstunfallBeiAnderenWaldbetriebenOderBetriebenImBau() {
        val k=basis.kapitel!!
        val start=basis.copy(kapitel=k.copy(bauten=listOf(markt,wald.copy(typ=SCHREINER),
            wald.copy(id=4,imBau=true,feld=acker.feld))))
        for (runde in 1..100) {
            val z=start.copy(rundenzähler=runde)
            val schritt=KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE)))
            val e=schritt.ereignisse.single() as KapitelGebucht
            assertNull(schritt.zustand.kapitel!!.bau(wald.id).forstunfallRunde)
            assertEquals(KapitelRegeln.anwenden(z,e.copy(forstunfaelle=false)),schritt.zustand)
        }
    }

    @Test fun hoheWellenTreffenNurEinenKuestenbetrieb() {
        val see=welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position==wald.feld })
        val innen=acker.copy(id=4,feld=angrenzendeFelder(KartenEcke(6,0)).first())
        val z=basis.copy(karte=see,kapitel=basis.kapitel!!.copy(bauten=listOf(markt,acker,innen)))
        val stand=(1..200).asSequence().map { z.copy(rundenzähler=it).buche(Auftrag(ENDE)).kapitel!! }
            .first { it.reiche.getValue(a).naturmeldung?.art==Naturgefahr.FLUTWELLE }
        assertTrue(stand.meldungen.last().contains("Hohe Wellen"))
        assertEquals(Naturmeldung(Naturgefahr.FLUTWELLE,listOf(acker.kartenbild())),stand.reiche.getValue(a).naturmeldung)
        assertFalse(stand.bau(4).zerstoert)
        assertFalse(stand.bau(3).abgebrannt)
        assertFalse(stand.bau(1).zerstoert)
    }

    @Test fun fuenfNaturereignisseTeilenSichDenBisherigenRisikowurfInBeidenZeitaltern() {
        val kueste=welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position==acker.feld })
        val natur=setOf(Vorfallart.WALDBRAND,Vorfallart.FLUTWELLE,Vorfallart.FORSTUNFALL,Vorfallart.ERDBEBEN,
            Vorfallart.ASTEROIDENEINSCHLAG)
        for (standard in Standard.entries) {
            val modern=standard!=Standard.ROHSTOFF
            val betrieb=wald.copy(modern=modern)
            val stand=basis.copy(karte=kueste,kapitel=basis.kapitel!!.copy(standard=standard,
                bauten=listOf(markt.copy(modern=modern),betrieb)))
            val arten=mutableSetOf<Vorfallart>()
            val risiko=if (modern) 2 else 30
            for (runde in 1..20000) {
                val z=stand.copy(rundenzähler=runde)
                val treffer=Buchung(z).wurf(a).nextInt(100)<risiko
                if (!treffer && runde>100) continue
                val schritt=KapitelRegeln.schritt(z,z.auftrag(Auftrag(ENDE)))
                val e=schritt.ereignisse.single() as KapitelGebucht
                val k=schritt.zustand.kapitel!!
                val buch=k.reiche.getValue(a).vorfaelle
                assertEquals(if (treffer) 1 else 0,buch.size)
                val alt=KapitelRegeln.anwenden(z,e.copy(gemeinsameNaturgefahren=false)).kapitel!!
                val frueher=alt.reiche.getValue(a).vorfaelle.singleOrNull()?.art
                assertEquals(treffer,frueher!=null)
                if (!treffer) continue
                val art=buch.single().art
                if (modern) assertEquals(frueher==Vorfallart.ERDBEBEN,art in natur)
                else assertNotEquals(Vorfallart.ERDBEBEN,frueher)
                assertEquals(art in natur,k.bau(betrieb.id).zerstoert)
                assertEquals(art==Vorfallart.ASTEROIDENEINSCHLAG,k.bau(betrieb.id).krater)
                if (art==Vorfallart.ASTEROIDENEINSCHLAG) {
                    val altOhneAsteroid=e.copy(asteroideneinschlaege=false)
                    val json=Json.encodeToString(KapitelGebucht.serializer(),altOhneAsteroid)
                    assertFalse(json.contains("asteroideneinschlaege"))
                    val vorher=KapitelRegeln.anwenden(z,Json.decodeFromString(KapitelGebucht.serializer(),json)).kapitel!!
                    assertTrue(vorher.reiche.getValue(a).vorfaelle.single().art in natur-Vorfallart.ASTEROIDENEINSCHLAG)
                }
                assertEquals(art==Vorfallart.FORSTUNFALL,k.bau(betrieb.id).forstunfallRunde==runde)
                if (arten.add(art)) assertEquals(schritt.zustand,z.buche(Auftrag(ENDE)))
                if (arten.containsAll(natur) && runde>=100) break
            }
            assertEquals(standard.name,natur,arten.intersect(natur))
        }
    }

    private val brand=Auftrag(BRAND_LEGEN,10,2,bestaetigt=true)
    private val rekrut=Auftrag(EINHEIT,1,ecke=KartenEcke(-2,0),fahrzeug=PYROMANE)
    private val provokation=basis.copy(kapitel=basis.kapitel!!.copy(bauten=listOf(
        markt.copy(ecke=KartenEcke(-4,0),lager=mapOf(BRETTER to 2,WOLLE to 1,NAHRUNG to 3)),
        wald.copy(besitzer=b),acker.copy(besitzer=b),Bau(4,b,BAHNHOF,ecke=nachbar,lager=holzbau))))

    @Test fun einheitEntfernenErfasstMarschUndBrandAberKeineUnabhaengigeAktion() {
        val marsch=Auftrag(MARSCH,10,ecke=e)
        val z=provokation.buche(rekrut).buche(marsch).buche(brand).buche(Auftrag(KRIEG,partner=b))
        val v=z.planvorschau(PLAN_ENTFERNEN,0)
        assertEquals(listOf(MARSCH,BRAND_LEGEN),v.folgen.map { it.auftrag.vorgang })
        val neu=z.buche(v.befehl)
        assertEquals(listOf(KRIEG),neu.planposten(a).map { it.auftrag.vorgang })
        assertFalse(neu.kapitel!!.bau(2).zerstoert)
        assertTrue(neu.kapitel!!.truppen.isEmpty())
        val pausiert=z.buche(z.planvorschau(PLAN_PAUSIEREN,0).befehl)
        val aufgestellt=pausiert.buche(Auftrag(BAU_FORTSETZEN))
        assertEquals(rekrut.ecke,aufgestellt.kapitel!!.truppen.single().ecke)
        val ohneBrand=z.buche(z.planvorschau(PLAN_ENTFERNEN,2).befehl)
        assertEquals(e,ohneBrand.kapitel!!.truppen.single().ecke)
        assertFalse(ohneBrand.kapitel!!.bau(2).zerstoert)
    }

    @Test fun sabotageVerbrauchtEinenPlatzJeReichUndSperrtErstNachDemZweitenBrand() {
        val k=provokation.kapitel!!
        val pyro=Truppe(10,a,PYROMANE,e)
        val start=provokation.copy(kapitel=k.copy(bauten=k.bauten+Bau(5,b,HAFEN,ecke=KartenEcke(4,0)),
            truppen=listOf(pyro,pyro.copy(id=11)),nummer=12))
        val erster=start.buche(brand)
        val nachher=erster.kapitel!!
        assertEquals(1,nachher.freieEreignisse(b,1))
        assertEquals(1,nachher.freieEreignisse(a,1))
        assertNull(nachher.brandsperre(a,acker.copy(besitzer=b),1))
        assertNotNull(nachher.brandsperre(a,acker.copy(besitzer=b),1,ereignisseJeStandort=false))
        val zweiter=erster.buche(brand.copy(id=11,ziel=3)).kapitel!!
        assertEquals(0,zweiter.freieEreignisse(b,1))
        assertNotNull(zweiter.brandsperre(a,wald.copy(besitzer=b),1))
        assertEquals(2,zweiter.reiche.getValue(b).vorfaelle.size)
    }

    @Test fun brandUndEntscheidungBleibenNachReparaturUndBerichtImPrivatenBuch() {
        val start=provokation.buche(rekrut).buche(Auftrag(MARSCH,10,ecke=e))
        val tat=start.buche(brand)
        val eintrag=tat.kapitel!!.reiche.getValue(a).konflikte.single()
        assertEquals(Konfliktart.BRANDSTIFTUNG,eintrag.art)
        assertEquals(b,eintrag.meldung.von)
        assertEquals(a,eintrag.meldung.an)
        assertTrue(eintrag.bauten.all { it.lager.isEmpty() && it.einlagen.isEmpty() })
        assertTrue(eintrag.bauten.single { it.id==2 }.abgebrannt)
        assertTrue(tat.kapitel!!.reiche.getValue(b).konflikte.isEmpty())
        assertEquals(1,tat.kapitel!!.reiche.getValue(b).vorfaelle.size)
        assertTrue(tat.kapitelsicht(b).kapitel!!.reiche.getValue(a).konflikte.isEmpty())
        val zug=tat.buche(Auftrag(ENDE)).buche(Auftrag(REPARIEREN,2))
        assertFalse(zug.kapitel!!.bau(2).abgebrannt)
        for (erklaeren in listOf(false,true)) {
            val entscheidung=if (erklaeren) zug.buche(Auftrag(KRIEG,partner=a)) else zug
            val danach=entscheidung.buche(Auftrag(ENDE)).buche(Auftrag(ENDE))
            val reich=danach.kapitel!!.reiche.getValue(a)
            assertTrue(reich.kriegsbericht.isEmpty())
            val folge=reich.konflikte.last()
            assertEquals(listOf(eintrag,folge),reich.konflikte)
            assertEquals(if (erklaeren) Konfliktart.KRIEGSERKLAERUNG else Konfliktart.KRIEGSVERZICHT,folge.art)
            assertEquals(Kriegsanlass.BRAND,folge.meldung.anlass)
            assertEquals(eintrag.bauten,folge.bauten)
            val beimOpfer=danach.kapitel!!.reiche.getValue(b).konflikte.single()
            assertEquals(folge.copy(vorherigeSchaeden=1),beimOpfer)
            assertEquals(reich,Json.decodeFromString(Reich.serializer(),Json.encodeToString(Reich.serializer(),reich)))
        }
    }

    @Test fun unbegruendeteErklaerungWirdFuerBeideSeitenOhneNeueSchadenswuerfeAufbewahrt() {
        val k=provokation.kapitel!!
        val z=provokation.copy(kapitel=k.copy(bauten=listOf(k.bau(1).copy(typ=HAFEN),k.bau(4))))
        val auftrag=Auftrag(KRIEG,partner=b)
        val stand=z.buche(auftrag).kapitel!!
        val e=stand.reiche.getValue(a).konflikte.single()
        assertEquals(Kriegsanlass.ERKLAERUNG,e.meldung.anlass)
        assertEquals(e,stand.reiche.getValue(b).konflikte.single())
        assertEquals(listOf(1,4),e.bauten.map { it.id })
        assertTrue(e.bauten.all { it.lager.isEmpty() })
        for (wer in listOf(a,b)) assertEquals(k.freieEreignisse(wer,1),stand.freieEreignisse(wer,1))
        val alt=KapitelRegeln.anwenden(z,KapitelGebucht(a,1,auftrag)).kapitel!!
        assertTrue(alt.reiche.values.all { it.konflikte.isEmpty() })
        assertEquals(stand.kriege,alt.kriege)
    }

    @Test fun kriegNachBrandEntfernenBewahrtSchadenUndSpaetereReparatur() {
        val zug=provokation.buche(rekrut).buche(Auftrag(MARSCH,10,ecke=e)).buche(brand).buche(Auftrag(ENDE))
        val reaktion=zug.brandreaktionen(b).single()
        val krieg=zug.buche(Auftrag(KRIEG,partner=a)).buche(Auftrag(REPARIEREN,2))
        val neu=krieg.buche(requireNotNull(krieg.kriegsRuecknahmen().single()))
        assertEquals(zug.buche(Auftrag(REPARIEREN,2)),neu)
        assertEquals(reaktion,neu.brandreaktionen(b).single())
        assertTrue(neu.kriegsRuecknahmen().isEmpty())
        val danach=neu.buche(Auftrag(ENDE)).kapitel!!.reiche.getValue(a)
        assertEquals(Konfliktart.KRIEGSVERZICHT,danach.konflikte.last().art)
        assertTrue(danach.kriegsmeldungen.isEmpty())
    }

    @Test fun brandstifterErfaehrtErstAmZugendeEinmaligVomVerzichtAufKrieg() {
        val start=provokation.copy(spieler=provokation.spieler.reversed())
        val zug=start.buche(rekrut).buche(Auftrag(MARSCH,10,ecke=e)).buche(brand)
            .buche(Auftrag(ENDE)).buche(Auftrag(REPARIEREN,2))
        assertEquals(start.rundenzähler+1,zug.rundenzähler)
        assertTrue(zug.kapitel!!.reiche.getValue(a).kriegsbericht.isEmpty())

        val weiter=zug.buche(Auftrag(ENDE))
        val meldung=Kriegsereignis.Diplomatie(zug.rundenzähler,b,a,Kriegsverlauf.KEINE_ESKALATION)
        assertEquals(listOf(meldung),weiter.kapitelsicht(a).kapitel!!.reiche.getValue(a).kriegsbericht)
        assertTrue(weiter.kapitelsicht(b).kapitel!!.reiche.values.all { it.kriegsbericht.isEmpty() })
        assertTrue(weiter.kapitel!!.kriege.isEmpty())
        val danach=weiter.buche(Auftrag(ENDE)).buche(Auftrag(ENDE))
        assertTrue(danach.kapitel!!.reiche.getValue(a).kriegsbericht.isEmpty())

        val krieg=zug.buche(Auftrag(KRIEG,partner=a)).buche(Auftrag(ENDE))
        assertEquals(listOf(Kriegsereignis.Erklaerung(zug.rundenzähler,b,Kriegsanlass.BRAND)),
            krieg.kapitel!!.reiche.getValue(a).kriegsbericht)
    }

    @Test fun brandImKriegMeldetAuchBeiFriedensschlussKeinenKriegsverzicht() {
        val start=provokation.copy(kapitel=provokation.kapitel!!.copy(kriege=listOf(Krieg(a,b))))
        val zug=start.buche(rekrut).buche(Auftrag(MARSCH,10,ecke=e)).buche(brand)
            .buche(Auftrag(FRIEDENSANGEBOT,partner=b)).buche(Auftrag(ENDE))
        assertTrue(zug.buche(Auftrag(ENDE)).kapitel!!.reiche.getValue(a).kriegsbericht.isEmpty())
        val frieden=zug.buche(zug.kapitel!!.vertraege.single().antwort(true)).buche(Auftrag(ENDE))
        assertEquals(listOf(Kriegsereignis.Diplomatie(zug.rundenzähler,b,a,Kriegsverlauf.FRIEDEN)),
            frieden.kapitel!!.reiche.getValue(a).kriegsbericht)
    }

    @Test fun ohneBrandortZaehltNurDerAktuelleBrandstifter() {
        val c=SpielerId("C")
        val k=provokation.kapitel!!
        val opfer=Reich(brandstiftungen=mapOf(a to provokation.rundenzähler,c to 0))
        val zug=provokation.copy(spieler=listOf(Spieler(c,"Cara"))+provokation.spieler,
            aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug),
            kapitel=k.copy(reiche=k.reiche+(b to opfer)+(c to Reich())))
        val weiter=zug.buche(Auftrag(ENDE)).kapitel!!
        assertEquals(listOf(Kriegsereignis.Diplomatie(zug.rundenzähler,b,a,Kriegsverlauf.KEINE_ESKALATION)),
            weiter.reiche.getValue(a).kriegsbericht)
        assertTrue(weiter.reiche.getValue(c).kriegsbericht.isEmpty())
    }

    @Test fun brandstiftungUeberschreibtDenNaturberichtNicht() {
        val k=provokation.kapitel!!
        val welle=Naturmeldung(Naturgefahr.FLUTWELLE,listOf(k.bau(3).kartenbild()))
        val stand=provokation.copy(kapitel=k.copy(
            bauten=k.bauten.map { if(it.id==3) it.copy(zerstoert=true) else it },
            reiche=k.reiche+(b to Reich(naturmeldung=welle))))
        val nachher=stand.buche(rekrut).buche(Auftrag(MARSCH,10,ecke=e)).buche(brand).buche(Auftrag(ENDE))
        val reich=nachher.kapitelsicht(b).kapitel!!.reiche.getValue(b)
        assertEquals(listOf(2),reich.letzterSchaden!!.gebaeude)
        assertEquals(welle,reich.naturmeldung)
        assertEquals(welle,Json.decodeFromString<Naturmeldung>(Json.encodeToString(Naturmeldung.serializer(),welle)))
    }

    @Test fun brandVerdraengtGrenzkonfliktUndBleibtNachReparaturAuchBeimVerbuendetenErhalten() {
        val c=SpielerId("Cara")
        val k=provokation.kapitel!!
        val start=provokation.copy(spieler=provokation.spieler+Spieler(c,"Cara"),
            kapitel=k.copy(reiche=k.reiche+(c to Reich()),schutzbuendnisse=setOf(SpielerPaar.aus(a,c))))
        val grenze=start.kriegserklaerung(b,a)
        assertEquals(Kriegsanlass.GRENZE,grenze.anlass)
        assertTrue(grenze.grenze!!.umstritten.isNotEmpty())
        val trupp=start.buche(rekrut)
        assertNull(trupp.kapitelsicht(b).kapitel!!.truppen.single().brandweg)
        val zug=trupp.buche(Auftrag(MARSCH,10,ecke=e)).buche(brand).buche(Auftrag(ENDE))
        assertNull(zug.kapitel!!.reiche.getValue(b).naturmeldung)
        val reaktion=zug.brandreaktionen(b).single()
        val tat=requireNotNull(reaktion.brand)
        assertEquals(Kriegsanlass.BRAND,reaktion.anlass)
        assertNull(reaktion.grenze)
        assertEquals(listOf(KartenEcke(-4,0),rekrut.ecke,e),tat.weg!!.pfad)
        assertTrue(tat.weg.start.lager.isEmpty())
        assertEquals(4,tat.markt!!.id)
        assertEquals(2,tat.ziel.id)
        val repariert=zug.buche(Auftrag(REPARIEREN,2))
        val krieg=repariert.buche(Auftrag(KRIEG,partner=a))
        assertTrue(krieg.brandreaktionen(b).isEmpty())
        assertEquals(reaktion,krieg.brandreaktionen(b,auchImKrieg=true).single())
        val reiche=krieg.kapitel!!.reiche
        assertEquals(reaktion,reiche.getValue(a).kriegsmeldungen.single())
        val hilfe=reiche.getValue(c).kriegsmeldungen.single()
        assertEquals(reaktion.copy(an=c,anlass=Kriegsanlass.BEISTAND,partner=a),hilfe)
        assertEquals(hilfe,Json.decodeFromString<Kriegsmeldung>(Json.encodeToString(Kriegsmeldung.serializer(),hilfe)))
        assertTrue(krieg.kapitelsicht(c).kapitel!!.reiche.getValue(b).brandorte.isEmpty())
        assertEquals(repariert,krieg.buche(requireNotNull(krieg.kriegsRuecknahmen().single())))
    }

    @Test fun getrennteMaerkteUndStegeSindKeinGrenzkonflikt() {
        val k=provokation.kapitel!!
        for (ort in listOf(k.bau(1).copy(typ=HAFEN),k.bau(1).copy(ecke=KartenEcke(-8,0)))) {
            val z=provokation.copy(kapitel=k.copy(bauten=listOf(ort,k.bau(4))))
            assertEquals(Kriegsanlass.ERKLAERUNG,z.kriegserklaerung(b,a).anlass)
        }
    }

    @Test fun pyromaneMarschiertSchonVorEisenUndLoestOhneKriegEinmalFeuerAus() {
        val trupp=provokation.buche(rekrut)
        assertThrows(IllegalArgumentException::class.java) { trupp.buche(brand) }
        val nah=trupp.buche(Auftrag(MARSCH,10,ecke=e))
        assertEquals(1,nah.kapitel!!.bau(1).lager[NAHRUNG])
        assertTrue(nah.auftrag(brand) in KapitelRegeln.aktionen(nah,a))
        assertThrows(IllegalArgumentException::class.java) { nah.buche(brand.copy(bestaetigt=false)) }
        val ende=nah.buche(brand)
        val k=ende.kapitel!!
        assertTrue(k.truppen.isEmpty())
        assertTrue(k.kriege.isEmpty())
        assertTrue(k.bau(2).zerstoert)
        assertTrue(k.bau(2).abgebrannt)
        assertEquals(b,k.bau(2).besitzer)
        assertEquals(mapOf(a to nah.rundenzähler),k.reiche.getValue(b).brandstiftungen)
        val tat=k.reiche.getValue(b).kriegsbericht.single() as Kriegsereignis.Gebaeude
        assertEquals(Gebaeudeangriff.BRAND,tat.vorgang)
        assertEquals(a,tat.von)
        assertEquals(listOf("${k.bau(2).name} № 2"),tat.bauten)
        assertTrue(k.reiche.getValue(b).letzterSchaden!!.meldung.contains("Anna"))
        assertNull(k.reiche.getValue(b).naturmeldung)
        assertThrows(IllegalArgumentException::class.java) { ende.buche(brand) }
        assertFalse(ende.buche(Auftrag(ENDE)).buche(Auftrag(REPARIEREN,2)).kapitel!!.bau(2).zerstoert)
    }

    @Test fun alteEreignisseErzeugenKeinenNachtraeglichenBoykott() {
        val z = provokation.copy(kapitel=provokation.kapitel!!.copy(truppen=listOf(Truppe(10,a,PYROMANE,e))))
        val alt = KapitelGebucht(a,1,brand)
        val k = KapitelRegeln.anwenden(z,alt).kapitel!!
        assertTrue(k.bau(2).zerstoert)
        assertTrue(k.reiche.getValue(b).brandstiftungen.isEmpty())
    }

    @Test fun bewachungUndBuendnisseSchuetzenVorBrandstiftung() {
        val pyro=Truppe(10,a,PYROMANE,e)
        val k=provokation.kapitel!!.copy(truppen=listOf(pyro),nummer=11)
        for (stand in listOf(k.copy(truppen=listOf(pyro,Truppe(11,b,RITTER,nachbar))),
            k.copy(schutzbuendnisse=setOf(SpielerPaar.aus(a,b))),
            k.copy(truppen=listOf(pyro.copy(mittel=RITTER))),k.copy(bauten=listOf(markt,wald)))) {
            assertThrows(IllegalArgumentException::class.java) { provokation.copy(kapitel=stand).buche(brand) }
        }
        assertEquals(PYROMANE,provokation.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD))
            .buche(rekrut).kapitel!!.truppen.last().mittel)
        val krieg=k.copy(kriege=listOf(Krieg(a,b)))
        assertThrows(IllegalArgumentException::class.java) {
            provokation.copy(kapitel=krieg).buche(brand.copy(vorgang=ZERSTOEREN))
        }
    }

    @Test fun gezieltesFeuerTrifftPrimitivEinFeldUndIndustriellAlleSechsAnDerEcke() {
        val pyro = Truppe(10,a,PYROMANE,e)
        val ring = angrenzendeFelder(e).mapIndexed { i,f ->
            Bau(2+i,b,if (i==5) LAGER else ACKERBAU,feld=f)
        }
        val k = provokation.kapitel!!.copy(truppen=listOf(pyro),bauten=listOf(markt,Bau(8,b,BAHNHOF,ecke=nachbar))+ring,nummer=11)
        for (standard in Standard.entries) {
            val stand = k.copy(standard=standard,bauten=k.bauten.map { it.copy(modern=standard!=Standard.ROHSTOFF) })
            val erwartet = if (standard==Standard.ROHSTOFF) listOf(2) else (2..7).toList()
            val z = provokation.copy(kapitel=stand)
            assertEquals(erwartet,stand.brandziele(pyro,stand.bau(2),z.rundenzähler).map { it.id })
            val neu = z.buche(brand).kapitel!!
            assertEquals(erwartet,neu.bauten.filter { it.zerstoert }.map { it.id })
            assertEquals(erwartet,neu.reiche.getValue(b).letzterSchaden!!.gebaeude)
            val vorfall=neu.reiche.getValue(b).vorfaelle.single()
            assertEquals(Vorfallart.SABOTAGE,vorfall.art)
            assertEquals("Anna",vorfall.verursacher)
            assertEquals(erwartet,vorfall.betriebe.map { it.id })
            assertTrue(neu.truppen.isEmpty())
            assertTrue(neu.kriege.isEmpty())
        }
        val alt = KapitelGebucht(a,1,brand,brandstifterErfasst=true)
        assertTrue((1..100).any { runde ->
            val z = provokation.copy(kapitel=k,rundenzähler=runde)
            KapitelRegeln.anwenden(z,alt).kapitel!!.bauten.count { it.zerstoert }==2 &&
                z.buche(brand).kapitel!!.bauten.count { it.zerstoert }==1
        })
    }

    @Test fun industriebrandPrueftJedesReichUndJedeWacheEinzeln() {
        val c = SpielerId("C")
        val d = SpielerId("D")
        val pyro = Truppe(10,a,PYROMANE,e)
        val ring = angrenzendeFelder(e).zip(listOf(b,c,a,d,b,b)).mapIndexed { i,(feld,id) ->
            Bau(2+i,id,ACKERBAU,feld=feld,modern=true)
        }
        val ecke = ring.last().feld!!.ecken().first { it!=e && it !in ring.first().feld!!.ecken() }
        val wache = Truppe(11,b,PANZER,ecke)
        val k = Kapitelstand(standard=Standard.FIAT,reiche=listOf(a,b,c,d).associateWith { Reich() },
            truppen=listOf(pyro,wache),bauten=ring+listOf(Bau(8,b,BAHNHOF,ecke=nachbar,modern=true),
                Bau(9,c,HAFEN,ecke=KartenEcke(-2,0),modern=true)),nummer=12,schutzbuendnisse=setOf(SpielerPaar.aus(a,d)))
        val z = provokation.copy(kapitel=k,spieler=provokation.spieler+Spieler(c,"Cara")+Spieler(d,"Dirk"))
        val neu = z.buche(brand).kapitel!!
        assertTrue(neu.bau(2).zerstoert && neu.bau(3).zerstoert)
        assertFalse(neu.bau(4).zerstoert || neu.bau(5).zerstoert || neu.bau(7).zerstoert)
        assertEquals(setOf(b,c),neu.reiche.filterValues { it.brandstiftungen[a]==z.rundenzähler }.keys)
        assertEquals(listOf(wache),neu.truppen)
    }
}
