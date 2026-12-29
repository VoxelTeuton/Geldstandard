package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.NAHRUNG
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class MarschTest {
    private val json=Json {
        classDiscriminator="art"
        encodeDefaults=true
    }
    private val anna=SpielerId("A")
    private val bert=SpielerId("B")
    private val hex=KartenHexagon(radius=5)
    private val welt=Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val weg=(0..3).map { KartenEcke(2*it,0) }
    private val ritter=Truppe(2,anna,Fahrzeug.RITTER,weg.first(),kante=KartenKante.zwischen(weg[0],weg[1]))
    private val ziel=KartenOrt.Kante(KartenKante.zwischen(weg[2],weg[3]))
    private fun spiel(nahrung: Int=6, feinde: List<Truppe> = emptyList()): SpielZustand {
        val lager=mapOf(NAHRUNG to nahrung,Rohstoff.STAMM to 1)
        val ort=Bau(1,anna,BauteilTyp.BAHNHOF,ecke=weg.first(),lager=lager)
        return SpielZustand(spieler=listOf(Spieler(anna,"Anna",rohstoffe=lager),Spieler(bert,"Bert")),
            karte=welt,aktiverSpieler=anna,zugStatus=ZugStatus(1,anna,ZugPhase.Zug),
            kapitel=Kapitelstand(reiche=mapOf(anna to Reich(),bert to Reich()),nummer=4,
                bauten=listOf(ort),truppen=listOf(ritter)+feinde,kriege=listOf(Krieg(anna,bert))))
    }

    @Test fun fernzielBuchtEinmalUndBleibtImZugbuchMitRichtungErhalten() {
        val z=spiel()
        val a=z.marschauftrag(ritter,ziel)
        assertEquals(weg.last(),a.ecke)
        assertEquals(weg.subList(1,3),a.via)
        assertEquals(a,z.marschauftrag(ritter,KartenOrt.Ecke(weg.last())))
        val schritt=KapitelRegeln.schritt(z,z.auftrag(a))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(z,schritt.ereignisse.single()))
        val k=schritt.zustand.kapitel!!
        assertTrue(k.reiche.values.all { it.kriegsbericht.isEmpty() })
        assertEquals(3,k.bau(1).lager[NAHRUNG])
        assertEquals(ziel.position,k.truppen.single().kante)
        val beleg=k.reiche.getValue(anna).zugbuch.single()
        assertEquals(3,beleg.menge)
        assertEquals(weg,beleg.via+requireNotNull(beleg.ecke))
    }

    @Test fun keinSprungKeinTeilabzugUndKeinMarschUebersWasser() {
        val z=spiel(2)
        val a=z.marschauftrag(ritter,ziel)
        assertThrows(Rohstoffmangel::class.java) { KapitelRegeln.schritt(z,z.auftrag(a)) }
        assertThrows(IllegalArgumentException::class.java) { KapitelRegeln.schritt(z,z.auftrag(a.copy(via=emptyList()))) }
        val insel=z.copy(karte=welt.copy(gelaendefelder=emptyList()))
        assertThrows(IllegalArgumentException::class.java) { insel.marschauftrag(ritter,ziel) }
        assertThrows(IllegalArgumentException::class.java) { KapitelRegeln.schritt(insel,insel.auftrag(a)) }
        assertEquals(2,z.kapitel!!.bau(1).lager[NAHRUNG])
        assertEquals(ritter,z.kapitel!!.truppen.single())
    }

    @Test fun feindeWerdenUmgangenOderAmZielAngegriffen() {
        val feind=Truppe(3,bert,Fahrzeug.PANZER,weg[1])
        val z=spiel(feinde=listOf(feind))
        val umweg=z.marschauftrag(ritter,ziel)
        assertFalse(feind.ecke in umweg.via)
        assertEquals(ziel.position,KapitelRegeln.schritt(z,z.auftrag(umweg)).zustand.kapitel!!.truppen.single { it.id==2 }.kante)
        val sprung=spiel().marschauftrag(ritter,ziel)
        assertThrows(IllegalArgumentException::class.java) { KapitelRegeln.schritt(z,z.auftrag(sprung)) }
        val angriff=z.marschauftrag(ritter,KartenOrt.Ecke(feind.ecke))
        assertEquals(listOf(feind),KapitelRegeln.schritt(z,z.auftrag(angriff)).zustand.kapitel!!.truppen)
    }

    private fun SpielZustand.buche(a: Auftrag): SpielZustand {
        val schritt = KapitelRegeln.schritt(this,auftrag(a))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }

    @Test fun ritterMarschierenGemeinsamUndKaempfenWieImRechner() {
        for (a in 1..6) for (v in 1..4) {
            val z=spiel(15)
            val k=z.kapitel!!
            val gruppe=(1..a).map { ritter.copy(id=it+1) }
            val gegner=(1..v).map { Truppe(20+it,bert,Fahrzeug.RITTER,weg[2]) }
            val start=z.copy(kapitel=k.copy(truppen=gruppe+gegner,nummer=30))
            val befehl=start.marschauftrag(ritter,KartenOrt.Ecke(weg[2]))
            val ende=start.buche(befehl).kapitel!!
            val kampf=de.teutonstudio.zentralbank.fachlogik.auswertung.MilitaerAuswertung.kampfvorschau(a,v)
            assertEquals(kampf.angreifer.uebrig,ende.truppen.count { it.besitzer==anna })
            assertEquals(kampf.verteidiger.uebrig,ende.truppen.count { it.besitzer==bert })
            val e=ende.reiche.getValue(bert).kriegsbericht.single() as Kriegsereignis.Gefecht
            assertEquals(e,ende.reiche.getValue(anna).kriegsbericht.single())
            assertEquals(weg[2],e.ecke)
            assertEquals(listOf(Kampfgruppe(anna,Fahrzeug.RITTER,a,a-kampf.angreifer.uebrig),
                Kampfgruppe(bert,Fahrzeug.RITTER,v,v-kampf.verteidiger.uebrig)),e.gruppen)
            assertTrue(ende.truppen.all { it.ecke==weg[2] })
            assertEquals(15-a*2,ende.bau(1).lager[NAHRUNG])
            assertEquals(a*2,ende.reiche.getValue(anna).zugbuch.single().menge)
        }
    }

    @Test fun dreiGegenEinenMeldetBeidenSeitenDenVerlustUndWechseltNieDenBesitzer() {
        val verteidiger=Truppe(5,bert,Fahrzeug.RITTER,weg[1])
        val z=spiel(feinde=listOf(ritter.copy(id=3),ritter.copy(id=4),verteidiger))
        val ziel=KartenOrt.Ecke(weg[1])
        val a=z.marschauftrag(ritter,ziel)
        val schritt=KapitelRegeln.schritt(z,z.auftrag(a))
        val e=schritt.ereignisse.single() as SpielEreignis.KapitelGebucht
        val k=schritt.zustand.kapitel!!
        assertEquals(listOf(2,3,4),k.truppen.map { it.id })
        assertTrue(k.truppen.all { it.besitzer==anna && it.ecke==ziel.position })
        val bericht=Kriegsereignis.Gefecht(0,anna,ziel.position,listOf(
            Kampfgruppe(anna,Fahrzeug.RITTER,3,0),Kampfgruppe(bert,Fahrzeug.RITTER,1,1)))
        assertTrue(k.reiche.values.all { it.kriegsbericht==listOf(bericht) })
        val daten=json.encodeToString(SpielEreignis.serializer(),e)
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(z,json.decodeFromString(SpielEreignis.serializer(),daten)))
        val alt=json.encodeToString(SpielEreignis.serializer(),e.copy(eigenerAngriffsbericht=false))
        assertFalse(alt.contains("eigenerAngriffsbericht"))
        val geladen=KapitelRegeln.anwenden(z,json.decodeFromString(SpielEreignis.serializer(),alt)).kapitel!!
        assertTrue(geladen.reiche.getValue(anna).kriegsbericht.isEmpty())
        assertEquals(k.truppen,geladen.truppen)

        val frieden=z.copy(kapitel=z.kapitel!!.copy(kriege=emptyList())).buche(a).kapitel!!
        assertEquals(listOf(2,3,4),frieden.rittergruppe(frieden.truppen.single { it.id==2 }))
        assertTrue(verteidiger in frieden.truppen)
        assertTrue(frieden.reiche.values.all { it.kriegsbericht.isEmpty() })
    }

    @Test fun marschVorErstemBauLaesstSichNachLadenMitKostenUndGefechtZuruecknehmen() {
        val z=spiel(feinde=listOf(Truppe(3,bert,Fahrzeug.RITTER,weg[1])))
        val kampf=z.buche(z.marschauftrag(ritter,KartenOrt.Ecke(weg[1])))
        assertTrue(kampf.kapitel!!.truppen.isEmpty())
        val daten=json.encodeToString(SpielZustand.serializer(),kampf)
        val geladen=json.decodeFromString(SpielZustand.serializer(),daten)
        val entfernen=requireNotNull(geladen.marschRuecknahmen().single())
        assertTrue(geladen.kapitelsicht(bert).marschRuecknahmen().isEmpty())
        assertEquals(entfernen,geladen.kapitelsicht(anna).marschRuecknahmen().single())
        val neu=geladen.buche(entfernen)
        assertEquals(z.kapitel,neu.kapitel!!.copy(bauverlauf=null))
        assertTrue(neu.marschRuecknahmen().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { neu.buche(entfernen) }
        assertThrows(IllegalArgumentException::class.java) { geladen.buche(entfernen.copy(ziel=3)) }
    }

    @Test fun kriegEntfernenErfasstGefechtAberKeinenFriedlichenMarsch() {
        val z=spiel(feinde=listOf(Truppe(3,bert,Fahrzeug.RITTER,weg[1])))
        val frieden=z.copy(kapitel=z.kapitel!!.copy(kriege=emptyList()))
        val krieg=frieden.buche(Auftrag(Vorgang.KRIEG,partner=bert))
        val angriff=krieg.buche(Auftrag(Vorgang.MARSCH,ritter.id,ecke=weg[1]))
        val plan=angriff.planvorschau(Vorgang.PLAN_ENTFERNEN,0)
        assertEquals(Vorgang.MARSCH,plan.folgen.single().auftrag.vorgang)
        val neu=angriff.buche(plan.befehl)
        assertEquals(z.kapitel!!.truppen,neu.kapitel!!.truppen)
        assertTrue(neu.kapitel!!.reiche.values.all { it.kriegsbericht.isEmpty() })
        val frei=krieg.buche(Auftrag(Vorgang.MARSCH,ritter.id,ecke=KartenEcke(-2,0)))
        assertTrue(frei.planvorschau(Vorgang.PLAN_ENTFERNEN,0).folgen.isEmpty())
    }

    @Test fun alteMaerscheVorDerErstenAufzeichnungVerschiebenDenEntfernenKnopfNicht() {
        val z=spiel()
        val a=z.marschauftrag(ritter,KartenOrt.Ecke(weg[1]))
        val alt=KapitelRegeln.anwenden(z,SpielEreignis.KapitelGebucht(anna,1,a))
        assertNull(alt.kapitel!!.bauverlauf)
        val neu=alt.buche(alt.marschauftrag(alt.kapitel!!.truppen.single(),KartenOrt.Ecke(weg[2])))
        val wahl=neu.marschRuecknahmen()
        assertEquals(2,wahl.size)
        assertNull(wahl.first())
        val danach=neu.buche(requireNotNull(wahl.last()))
        assertEquals(alt.kapitel,danach.kapitel!!.copy(bauverlauf=null))
    }

    @Test fun nurDenGewaehltenMarschEntfernenUndSpaetereWegeDerGruppeSchuetzen() {
        val zweiter=ritter.copy(id=3)
        val start=spiel(feinde=listOf(zweiter))
        val hin=Auftrag(Vorgang.MARSCH,ritter.id,ecke=weg[1],ritter=listOf(ritter.id))
        val zurueck=hin.copy(ecke=weg[0])
        val getrennt=start.buche(hin).buche(hin.copy(id=zweiter.id,ritter=listOf(zweiter.id)))
        val einzeln=getrennt.buche(requireNotNull(getrennt.marschRuecknahmen().first()))
        assertEquals(weg[0],einzeln.kapitel!!.truppen.single { it.id==2 }.ecke)
        assertEquals(weg[1],einzeln.kapitel!!.truppen.single { it.id==3 }.ecke)
        assertEquals(5,einzeln.kapitel!!.bau(1).lager[NAHRUNG])
        assertEquals(3,einzeln.kapitel!!.reiche.getValue(anna).zugbuch.single().id)
        val dreimal=start.buche(hin).buche(zurueck).buche(hin)
        assertThrows(IllegalArgumentException::class.java) { dreimal.buche(requireNotNull(dreimal.marschRuecknahmen().first())) }
        val zweimal=dreimal.buche(requireNotNull(dreimal.marschRuecknahmen().last()))
        assertEquals(2,zweimal.marschRuecknahmen().size)
        assertEquals(4,zweimal.kapitel!!.bau(1).lager[NAHRUNG])
        val folge=getrennt.buche(zurueck.copy(ritter=listOf(2,3)))
        assertThrows(IllegalArgumentException::class.java) { folge.buche(requireNotNull(folge.marschRuecknahmen()[1])) }
    }

    @Test fun nurEigeneRitterDerselbenEckeUndKeineDoppelaufstellung() {
        val z=spiel(3)
        val k=z.kapitel!!
        val gruppe=listOf(ritter,ritter.copy(id=3),ritter.copy(id=4,ecke=weg[2]),
            ritter.copy(id=5,besitzer=bert),ritter.copy(id=6,mittel=Fahrzeug.PYROMANE))
        val start=z.copy(kapitel=k.copy(truppen=gruppe,nummer=7))
        val befehl=Auftrag(Vorgang.MARSCH,id=2,ecke=weg[1])
        for (falsch in listOf(2,4,5,6,99)) assertThrows(IllegalArgumentException::class.java) {
            start.buche(befehl.copy(ritter=listOf(2,falsch)))
        }
        val einzeln=start.buche(befehl.copy(ritter=listOf(2))).kapitel!!
        assertEquals(weg[0],einzeln.truppen.single { it.id==3 }.ecke)
        assertEquals(2,einzeln.bau(1).lager[NAHRUNG])
        assertEquals(1,start.buche(befehl).kapitel!!.bau(1).lager[NAHRUNG])
    }

    @Test fun wasserWasserErfordertFuerRitterEchteBrueckeOderSegelweg() {
        val z=spiel()
        val k=z.kapitel!!
        val wasser=angrenzendeFelder(ziel.position)
        val meer=welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position in wasser })
        assertTrue(meer.istSchienenkante(ziel.position))
        val insel=z.copy(karte=meer)
        val a=z.marschauftrag(ritter,ziel)
        assertThrows(IllegalArgumentException::class.java) { insel.marschauftrag(ritter,ziel) }
        assertThrows(IllegalArgumentException::class.java) { insel.buche(a) }
        val alt=de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht(anna,1,a)
        assertEquals(weg[3],KapitelRegeln.anwenden(insel,alt).kapitel!!.truppen.single().ecke)
        val gleis=Schienenpfad(1,weg[3],listOf(ziel.position))
        val steg=Bau(4,anna,BauteilTyp.HAFEN,ecke=weg[2])
        val boot=Fahrt(4,5,Fahrzeug.SEGELBOOT,listOf(ziel.position))
        for (stand in listOf(k.copy(offeneGleise=listOf(gleis)),
            k.copy(bauten=k.bauten+steg+steg.copy(id=5,ecke=weg[3]),fahrten=listOf(boot)))) {
            val frei=insel.copy(kapitel=stand)
            assertEquals(a,frei.marschauftrag(ritter,ziel))
            assertEquals(3,frei.buche(a).kapitel!!.bau(1).lager[NAHRUNG])
        }
    }

    @Test fun pyromaneNutztNurEigeneAktiveFahrtenOhneProviant() {
        val z=spiel(0)
        val pyro=ritter.copy(mittel=Fahrzeug.PYROMANE)
        val steg=Bau(4,anna,BauteilTyp.HAFEN,ecke=weg[2])
        val kutsche=Fahrt(1,4,Fahrzeug.KUTSCHE)
        val boot=Fahrt(4,5,Fahrzeug.SEGELBOOT,listOf(ziel.position))
        val k=z.kapitel!!.copy(kriege=emptyList(),truppen=listOf(pyro),nummer=6,
            bauten=z.kapitel!!.bauten+steg+steg.copy(id=5,ecke=weg[3]),
            fahrten=listOf(kutsche,boot))
        val start=z.copy(kapitel=k)
        val a=start.marschauftrag(pyro,ziel)
        assertEquals(0,start.marschbedarf(pyro,a))
        assertEquals(3,start.bezahlbareSchritte(pyro,weg.drop(1),0))
        val ende=start.buche(a).kapitel!!
        assertEquals(0,ende.reiche.getValue(anna).zugbuch.single().menge)
        assertEquals(weg[3],ende.truppen.single().ecke)
        val abbau=start.copy(kapitel=k.copy(fahrten=listOf(kutsche)))
        assertEquals(1,abbau.marschbedarf(pyro,a))
        assertThrows(Rohstoffmangel::class.java) { abbau.buche(a) }
        val fremd=start.copy(kapitel=k.copy(bauten=k.bauten.map { it.copy(besitzer=bert) }+
            Bau(6,anna,BauteilTyp.BAHNHOF,ecke=KartenEcke(-6,0))))
        assertEquals(3,fremd.marschbedarf(pyro,a))
        assertEquals(0,fremd.bezahlbareSchritte(pyro,weg.drop(1),0))
        assertThrows(Rohstoffmangel::class.java) { fremd.buche(a) }
        val nurErinnerung=start.copy(kapitel=k.copy(fahrten=emptyList(),erinnerungen=k.fahrten))
        assertEquals(3,nurErinnerung.marschbedarf(pyro,a))
    }

    private fun frieden(vararg truppen: Truppe, nahrung: Int=6): SpielZustand {
        val z=spiel(nahrung,truppen.toList())
        return z.copy(kapitel=z.kapitel!!.copy(kriege=emptyList()))
    }

    @Test fun imFriedenWirdNurDerGewaehltePyromaneEntferntUndBeidenReichenGemeldet() {
        val pyro=Truppe(3,bert,Fahrzeug.PYROMANE,weg[2])
        val cara=SpielerId("C")
        val zweiter=pyro.copy(id=4)
        val durchreise=Truppe(5,bert,Fahrzeug.RITTER,weg[1])
        val start=frieden(pyro,zweiter,durchreise)
        val k=start.kapitel!!
        val z=start.copy(spieler=start.spieler+Spieler(cara,"Cara"),kapitel=k.copy(
            reiche=k.reiche+(cara to Reich()),schutzbuendnisse=setOf(SpielerPaar.aus(bert,cara))))
        val a=z.abfangauftrag(pyro)
        assertFalse(a.bestaetigt)
        assertEquals(listOf(weg[1]),a.via)
        assertThrows(IllegalArgumentException::class.java) { z.buche(a.copy(bestaetigt=true)) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(a.copy(ziel=77)) }
        val zug=z.buche(a)
        val ende=zug.kapitel!!
        assertTrue(ende.kriege.isEmpty())
        assertEquals(z.kapitel!!.schutzbuendnisse,ende.schutzbuendnisse)
        assertTrue(ende.reiche.values.all { it.kriegsmeldungen.isEmpty() && it.konflikte.isEmpty() })
        assertEquals(listOf(zweiter,durchreise),ende.truppen.filter { it.besitzer==bert })
        assertEquals(weg[2],ende.truppen.single { it.besitzer==anna }.ecke)
        assertEquals(4,ende.bau(1).lager[NAHRUNG])
        val bericht=listOf(Kriegsereignis.Abgefangen(z.rundenzähler,anna,bert,pyro.id,pyro.ecke))
        for (id in listOf(anna,bert)) {
            assertEquals(bericht,ende.reiche.getValue(id).kriegsbericht)
            val sicht=zug.kapitelsicht(id)
            val daten=json.encodeToString(SpielZustand.serializer(),sicht)
            val gelesen=json.decodeFromString(SpielZustand.serializer(),daten).kapitel!!
            assertEquals(bericht,gelesen.reiche.getValue(id).kriegsbericht)
            assertTrue(gelesen.reiche.filterKeys { it!=id }.values.all { it.kriegsbericht.isEmpty() })
        }
        assertTrue(zug.kapitelsicht(cara).kapitel!!.reiche.values.all { it.kriegsbericht.isEmpty() })
        val weiter=zug.buche(Auftrag(Vorgang.ENDE)).kapitel!!
        assertTrue(weiter.reiche.getValue(anna).kriegsbericht.isEmpty())
        assertEquals(bericht,weiter.reiche.getValue(bert).kriegsbericht)
    }

    @Test fun abfangenImFriedenBrauchtProviantNurFuerDenWegUndSchontVerbuendete() {
        val pyro=Truppe(3,bert,Fahrzeug.PYROMANE,weg[2])
        val knapp=frieden(pyro,nahrung=1)
        assertThrows(Rohstoffmangel::class.java) { knapp.abfangauftrag(pyro) }
        assertTrue(knapp.kapitel!!.kriege.isEmpty())
        val vorOrt=pyro.copy(ecke=ritter.ecke)
        val lokal=frieden(vorOrt,nahrung=0)
        val a=lokal.abfangauftrag(vorOrt)
        val zug=lokal.buche(a).kapitel!!
        assertEquals(0,zug.reiche.getValue(anna).zugbuch.single().menge)
        assertEquals(ritter,zug.truppen.single())
        val partner=lokal.copy(kapitel=lokal.kapitel!!.copy(schutzbuendnisse=setOf(SpielerPaar.aus(anna,bert))))
        assertThrows(IllegalArgumentException::class.java) { partner.abfangauftrag(vorOrt) }
        assertThrows(IllegalArgumentException::class.java) { partner.buche(a) }
    }

    @Test fun rittereskorteErfordertBestaetigtenKriegUndEinenSiegreichenMarsch() {
        val pyro=Truppe(3,bert,Fahrzeug.PYROMANE,weg[2])
        val wache=Truppe(4,bert,Fahrzeug.RITTER,pyro.ecke)
        val z=frieden(pyro,wache,ritter.copy(id=5))
        val a=z.abfangauftrag(pyro)
        assertTrue(a.bestaetigt)
        assertEquals(listOf(2,5),a.ritter)
        assertThrows(IllegalArgumentException::class.java) { z.buche(a.copy(bestaetigt=false)) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(a.copy(ritter=listOf(2))) }
        assertTrue(z.kapitel!!.kriege.isEmpty())
        val angriff=z.buche(a)
        val k=angriff.kapitel!!
        assertTrue(k.feinde(anna,bert))
        assertEquals(2,k.bau(1).lager[NAHRUNG])
        assertEquals(ritter.id,k.truppen.single().id)
        val gefecht=k.reiche.getValue(anna).kriegsbericht.single() as Kriegsereignis.Gefecht
        assertEquals(gefecht,k.reiche.getValue(bert).kriegsbericht.last())
        assertTrue(k.reiche.getValue(bert).kriegsbericht.first() is Kriegsereignis.Erklaerung)
        val zurueck=angriff.buche(requireNotNull(angriff.marschRuecknahmen().single()))
        assertEquals(z.kapitel,zurueck.kapitel!!.copy(bauverlauf=null))
        val panzer=frieden(pyro,wache.copy(mittel=Fahrzeug.PANZER),ritter.copy(id=5))
        assertThrows(IllegalArgumentException::class.java) { panzer.abfangauftrag(pyro) }
        assertThrows(IllegalArgumentException::class.java) { panzer.buche(a) }
    }

    @Test fun nurBeistehendeFremdeRitterZaehlenAlsEskorte() {
        val cara=SpielerId("C")
        val pyro=Truppe(3,bert,Fahrzeug.PYROMANE,weg[2])
        val dritter=Truppe(4,cara,Fahrzeug.RITTER,pyro.ecke)
        val start=frieden(pyro,dritter,ritter.copy(id=5))
        val basis=start.kapitel!!
        val z=start.copy(spieler=start.spieler+Spieler(cara,"Cara"),
            kapitel=basis.copy(reiche=basis.reiche+(cara to Reich())))
        val a=z.abfangauftrag(pyro)
        assertFalse(a.bestaetigt)
        assertTrue(dritter in z.buche(a).kapitel!!.truppen)
        val hilfe=z.copy(kapitel=z.kapitel!!.copy(schutzbuendnisse=setOf(SpielerPaar.aus(bert,cara))))
        assertThrows(IllegalArgumentException::class.java) { hilfe.buche(a) }
        val angriff=hilfe.abfangauftrag(pyro)
        assertTrue(angriff.bestaetigt)
        val k=hilfe.buche(angriff).kapitel!!
        assertTrue(k.feinde(anna,bert) && k.feinde(anna,cara))
        assertTrue(k.truppen.none { it==dritter || it==pyro })
        val fremderKrieg=z.copy(kapitel=z.kapitel.copy(kriege=listOf(Krieg(anna,cara))))
        assertThrows(IllegalArgumentException::class.java) { fremderKrieg.buche(a) }
        val ende=fremderKrieg.buche(fremderKrieg.abfangauftrag(pyro)).kapitel!!
        assertFalse(ende.feinde(anna,bert))
        assertEquals(ritter.id,ende.truppen.single().id)
    }

    @Test fun laufenderKriegUndGespeicherteKriegserklaerungenBleibenErhalten() {
        val pyro=Truppe(3,bert,Fahrzeug.PYROMANE,weg[2])
        val krieg=spiel(feinde=listOf(pyro))
        val a=krieg.abfangauftrag(pyro)
        assertFalse(a.bestaetigt)
        val k=krieg.buche(a).kapitel!!
        assertEquals(krieg.kapitel!!.kriege,k.kriege)
        assertTrue(k.reiche.values.all { it.kriegsbericht.single() is Kriegsereignis.Gefecht })

        val z=frieden(pyro)
        val alt=SpielEreignis.KapitelGebucht(anna,1,a.copy(bestaetigt=true),marschAufLinien=true)
        val gespeichert=json.encodeToString(SpielEreignis.serializer(),alt)
        assertFalse(gespeichert.contains("pyromanenabwehr"))
        val geladen=KapitelRegeln.anwenden(z,json.decodeFromString(SpielEreignis.serializer(),gespeichert)).kapitel!!
        assertTrue(geladen.feinde(anna,bert))
        assertTrue(geladen.reiche.getValue(anna).kriegsbericht.isEmpty())
        val neu=KapitelRegeln.schritt(z,z.auftrag(a))
        val daten=json.encodeToString(SpielEreignis.serializer(),neu.ereignisse.single())
        assertEquals(neu.zustand,KapitelRegeln.anwenden(z,json.decodeFromString(SpielEreignis.serializer(),daten)))
    }

    @Test fun vorherigerEinzelkampfBleibtBeimLadenErhalten() {
        val start=spiel(feinde=listOf(Truppe(3,bert,Fahrzeug.RITTER,weg[1])))
        val a=Auftrag(Vorgang.MARSCH,id=2,ecke=weg[1])
        val alt=de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht(anna,1,a)
        assertEquals(anna,KapitelRegeln.anwenden(start,alt).kapitel!!.truppen.single().besitzer)
        assertTrue(start.buche(a).kapitel!!.truppen.isEmpty())
    }

    @Test fun ritterErobertKutschenbetriebAnDerZieleckeUndGibtDieKutscheFrei() {
        val z = spiel()
        val k = z.kapitel!!
        val feld = angrenzendeFelder(weg.last()).first()
        val markt = Bau(4,bert,BauteilTyp.BAHNHOF,ecke=KartenEcke(-4,0))
        val hof = Bau(5,bert,BauteilTyp.VIEHHOF,feld=feld)
        val start = z.copy(kapitel=k.copy(bauten=k.bauten+markt+hof,nummer=6),
            aktiverSpieler=bert,zugStatus=ZugStatus(1,bert,ZugPhase.Zug))
        val verbunden = start.buche(Auftrag(Vorgang.VERBINDEN,4,5,fahrzeug=Fahrzeug.KUTSCHE,fahrzeugNr=3))
            .buche(Auftrag(Vorgang.ENDE))
        val erobern = Auftrag(Vorgang.EROBERN,ritter.id,hof.id)
        assertThrows(IllegalArgumentException::class.java) { verbunden.buche(erobern) }
        val amHof = verbunden.buche(verbunden.marschauftrag(ritter,KartenOrt.Ecke(weg.last())))
        assertTrue(amHof.auftrag(erobern) in KapitelRegeln.aktionen(amHof,anna))
        val stand = amHof.kapitel!!
        val wache = Truppe(6,bert,Fahrzeug.RITTER,feld.ecken().first { it!=weg.last() })
        assertThrows(IllegalArgumentException::class.java) { amHof.copy(kapitel=stand.copy(truppen=stand.truppen+wache)).buche(erobern) }
        assertThrows(IllegalArgumentException::class.java) { amHof.copy(kapitel=stand.copy(kriege=emptyList())).buche(erobern) }
        assertThrows(IllegalArgumentException::class.java) { amHof.copy(kapitel=stand.copy(fahrten=emptyList())).buche(erobern) }
        val neu = amHof.buche(erobern).kapitel!!
        assertEquals(anna,neu.bau(5).besitzer)
        assertEquals(amHof.zugStatus!!.zugId,neu.bau(5).erobert)
        assertTrue(neu.fahrten.isEmpty() && neu.erinnerungen.isEmpty())
        assertEquals(listOf(null,null,null),neu.fahrzeugplaetze(bert,Fahrzeug.KUTSCHE))
    }

    @Test fun huetteGibtTeilmengeNurEinmalJeRundeAbUndBleibtBeimBesitzer() {
        val z = spiel(17)
        val k = z.kapitel!!
        val feld = angrenzendeFelder(weg.first()).first()
        val huette = Bau(4,bert,BauteilTyp.LAGER,feld=feld,lager=mapOf(Rohstoff.GOLD to 5))
        val start = z.copy(kapitel=k.copy(bauten=k.bauten+huette,nummer=5))
        val beute = Auftrag(Vorgang.PLUENDERN,ritter.id,4,geben=Rohstoff.GOLD,menge=2)
        assertEquals(2,start.beuteplatz())
        assertTrue(start.auftrag(beute) in KapitelRegeln.aktionen(start,anna))
        assertThrows(IllegalArgumentException::class.java) { start.buche(beute.copy(menge=3)) }
        val wache = Truppe(5,bert,Fahrzeug.RITTER,feld.ecken().first { it!=weg.first() })
        assertThrows(IllegalArgumentException::class.java) { start.copy(kapitel=start.kapitel!!.copy(truppen=listOf(ritter,wache))).buche(beute) }
        val neu = start.buche(beute)
        assertEquals(bert,neu.kapitel!!.bau(4).besitzer)
        assertEquals(3,neu.spieler.last().rohstoffe[Rohstoff.GOLD])
        assertEquals(2,neu.spieler.first().rohstoffe[Rohstoff.GOLD])
        assertEquals(0,neu.kapitel!!.truppen.single().rest)
        val weiter = neu.buche(Auftrag(Vorgang.MARSCH,ritter.id,ecke=feld.ecken().first { it!=weg.first() }))
        assertEquals(1,weiter.beuteplatz())
        assertThrows(IllegalArgumentException::class.java) { weiter.buche(beute.copy(menge=1)) }
        val runde = weiter.buche(Auftrag(Vorgang.ENDE)).buche(Auftrag(Vorgang.ENDE))
        assertEquals(1,runde.buche(beute).kapitel!!.bau(4).lager[Rohstoff.GOLD])
    }

    @Test fun halleBrauchtWeiterhinEineBelagerungUndVerlaengertSie() {
        val z = spiel()
        val k = z.kapitel!!
        val bahnhof = Bau(4,bert,BauteilTyp.BAHNHOF,ecke=weg.last(),modern=true)
        val halle = Bau(5,bert,BauteilTyp.LAGER,feld=angrenzendeFelder(weg.last()).first(),
            modern=true,lager=mapOf(NAHRUNG to 1))
        val t = ritter.copy(mittel=Fahrzeug.PANZER,ecke=weg.last(),kante=ziel.position)
        val start = z.copy(kapitel=k.copy(standard=Standard.GOLDSTANDARD,bauten=k.bauten+bahnhof+halle,truppen=listOf(t)))
        val beute = Auftrag(Vorgang.PLUENDERN,t.id,5,geben=NAHRUNG)
        assertThrows(IllegalArgumentException::class.java) { start.buche(beute) }
        val angriff = start.buche(Auftrag(Vorgang.BELAGERN,t.id,4))
        val nachher = angriff.buche(beute).kapitel!!.truppen.single()
        assertEquals(angriff.kapitel!!.truppen.single().rest+1,nachher.rest)
        assertEquals(ziel.position,nachher.kante)
        assertEquals(weg.last(),nachher.ecke)
    }
}
