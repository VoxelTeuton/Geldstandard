package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.spielbrett.Kugelmeer
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset
import de.teutonstudio.zentralbank.spielbrett.GRUNDDREIECK_SEITENLAENGE
import de.teutonstudio.zentralbank.spielbrett.minus
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Test

class ReichskarteTest {
    private val a=SpielerId("A")
    private val hex=KartenHexagon(radius=18)
    private val welt=Spielkarte(id="test",name="Test",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val markt=Bau(1,a,BAHNHOF,ecke=KartenEcke(0,0))
    private val ritter=Truppe(2,a,Fahrzeug.RITTER,KartenEcke(12,0))
    private val werk=Bau(3,a,SCHREINER,feld=angrenzendeFelder(KartenEcke(24,0)).first())
    private val k=Kapitelstand(reiche=mapOf(a to Reich()),truppen=listOf(ritter),
        bauten=listOf(markt,werk,werk.copy(id=4,feld=angrenzendeFelder(KartenEcke(-12,0)).first()),
            markt.copy(id=5,besitzer=SpielerId("B"),ecke=KartenEcke(-24,0))),
        fahrten=listOf(Fahrt(1,2,Fahrzeug.KUTSCHE),Fahrt(2,3,Fahrzeug.KUTSCHE)))
    private val z=SpielZustand(spieler=listOf(Spieler(a,"Anna")),karte=welt,kapitel=k)

    @Test fun handelspartnerTeilenDieKarteAberKeineLagerRezepteOderSalden() {
        val b=SpielerId("B")
        val c=SpielerId("C")
        val partner=markt.copy(id=5,besitzer=b,ecke=KartenEcke(-12,0),lager=mapOf(Rohstoff.GOLD to 9))
        val mine=Bau(6,b,EISENMINE,feld=angrenzendeFelder(partner.ecke!!).first(),pausiert=true)
        val dritte=markt.copy(id=7,besitzer=c,ecke=KartenEcke(-24,0))
        val stand=k.copy(bauten=listOf(markt,werk,partner,mine,dritte),
            reiche=listOf(a,b,c).associateWith { Reich() },
            handelsbuendnisse=setOf(SpielerPaar.aus(a,b),SpielerPaar.aus(b,c)),
            fahrten=k.fahrten+Fahrt(1,5,Fahrzeug.KUTSCHE))
        val spiel=z.copy(kapitel=stand,spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"),Spieler(c,"Cara")))
        val vorDerLinie=spiel.copy(kapitel=stand.copy(fahrten=k.fahrten))
        assertEquals(setOf(a,b),vorDerLinie.reichskarte(a,null).punkte.map { it.ziel.besitzer }.toSet())
        val plan=KapitelZugplan(mapOf(1 to true,5 to true),emptyMap(),
            mapOf(3 to SCHREINER.rezepte,6 to EISENMINE.rezepte),emptyMap(),emptyMap(),emptyList(),null,
            standortkosten=stand.standortkosten(a)+stand.standortkosten(b))
        for (ich in listOf(a,b)) {
            val karte=spiel.kapitelsicht(ich).reichskarte(ich,plan)
            assertEquals(if (ich==a) setOf(a,b) else setOf(a,b,c),karte.punkte.map { it.ziel.besitzer }.toSet())
            assertTrue(karte.punkte.filter { it.ziel.besitzer!=ich }.all {
                !it.bewegtWaren && it.produkte.isEmpty() && it.zutaten.isEmpty() && (it.ziel as? Bau)?.lager.isNullOrEmpty()
            })
            assertTrue(karte.ringe.map { it.farbe }.distinct().size>=2)
            for (saldo in listOf(false,true)) for (ware in listOf(null,Rohstoff.EISEN,Rohstoff.BRETTER)) {
                assertTrue(karte.wirtschaft(ware,true,saldo).all { it.ziel.besitzer==ich })
            }
            assertEquals(ich==b,Rohstoff.EISEN in karte.waren)
            assertEquals(ich==a,Rohstoff.BRETTER in karte.waren)
            assertTrue(karte.wirtschaft(null,true).isNotEmpty())
        }
        val ohne=spiel.copy(kapitel=stand.copy(handelsbuendnisse=emptySet(),fahrten=k.fahrten,
            schutzbuendnisse=setOf(SpielerPaar.aus(a,b)),vertraege=listOf(Vertragsangebot(10,a,b,Vorgang.HANDELSBUENDNIS))))
        assertTrue(ohne.reichskarte(a,plan).punkte.all { it.ziel.besitzer==a })
    }

    @Test fun nurEigeneRingeRitterUndAngeschlosseneFelderMitZweiAbkuerzungen() {
        val karte=z.reichskarte(a,null)
        val felder=KartenHexagon(markt.ecke!!,2).felder().toSet()+angrenzendeFelder(ritter.ecke)+werk.feld!!
        assertEquals(felder,karte.boden.keys)
        assertEquals(setOf(1,2,3),karte.punkte.map { it.ziel.id }.toSet())
        assertTrue(karte.punkte.all { it.verbrauch.isEmpty() && it.ertrag.isEmpty() })
        assertEquals(karte.raster.punkt(ritter.ecke),karte.punkte.single { it.ziel==ritter }.ort)
        assertEquals(2,karte.spruenge.size)
        assertTrue(karte.wege.isNotEmpty())
        assertTrue(karte.raster.kanten.containsAll(karte.wege))
        assertEquals(k.fahrten.sumOf { k.kutschenpfad(welt,it).size },
            karte.wege.size+karte.spruenge.sumOf { it.kanten })
    }

    @Test fun kuesteZeigtEinenGeschlossenenWasserstreifenOhneDenRingZuVergroessern() {
        val stand=k.copy(bauten=listOf(markt),truppen=emptyList(),fahrten=emptyList())
        val kueste=welt.copy(gelaendefelder=welt.gelaendefelder.filter { it.position.zeile>=-2 })
        val ring=KartenHexagon(markt.ecke!!,markt.radius).felder().toSet()
        val mitte=KartenFeld(-3,1,DreieckHaelfte.UNTEN)
        val wasser=setOf(KartenFeld(-3,0,DreieckHaelfte.OBEN),mitte,KartenFeld(-3,1,DreieckHaelfte.OBEN))
        val bild=z.copy(karte=kueste,kapitel=stand).reichskarte(a,null)
        assertEquals(ring+wasser,bild.boden.keys)
        assertEquals(wasser,bild.boden.filterValues { it==Kugelmeer.farbe }.keys)
        assertEquals(18,bild.ringe.size)
        assertEquals(listOf(markt),bild.punkte.map { it.ziel })
        val insel=kueste.copy(gelaendefelder=kueste.gelaendefelder+GelaendeFeld(mitte,GelaendeTyp.WALD))
        assertEquals(ring+wasser-mitte,z.copy(karte=insel,kapitel=stand).reichskarte(a,null).boden.keys)
        val rand=kueste.copy(hexagon=KartenHexagon(radius=2),gelaendefelder=kueste.gelaendefelder.filter { it.position in ring })
        assertEquals(ring,z.copy(karte=rand,kapitel=stand).reichskarte(a,null).boden.keys)
    }

    @Test fun wasserNebenDemAussenbetriebLiegtAuchAufDemGlobusAnSeinerEchtenKante() {
        val ecke=KartenEcke(0,0,true)
        val land=KartenHexagon(ecke,5).felder()
        val feld=land.first { it.ecken().minOf { e -> e.gitterAbstand(ecke) }==3L }
        val wasser=feld.kanten().flatMap(::angrenzendeFelder).first { it!=feld }
        val kugel=Spielkarte(id="r30",name="R30",hexagon=KartenHexagon(radius=Kugelnetz.R30.seite,kugel=true),
            gelaendefelder=(land-wasser).map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val stand=k.copy(bauten=listOf(markt.copy(ecke=ecke),werk.copy(feld=feld)),truppen=emptyList(),
            fahrten=listOf(Fahrt(1,3,Fahrzeug.KUTSCHE)))
        val bild=z.copy(karte=kugel,kapitel=stand).reichskarte(a,null)
        assertEquals(KartenHexagon(ecke,2).felder().toSet()+feld+wasser,bild.boden.keys)
        assertEquals(Kugelmeer.farbe,bild.boden[wasser])
        assertEquals(2,feld.ecken().map(bild.raster::punkt).intersect(wasser.ecken().map(bild.raster::punkt).toSet()).size)
    }

    @Test fun kettenGehenVomRohstoffInBeideRichtungenOhneFremdeZweigeOderTransport() {
        val felder=KartenHexagon(markt.ecke!!,2).felder()
        val betriebe=listOf(BAECKER,WINDMUEHLE,ACKERBAU,METZGER,ANGLER,VIEHHOF,RAFFINERIE,FOERSTER)
            .mapIndexed { i,typ -> Bau(i+2,a,typ,feld=felder[i]) }
        val stand=k.copy(bauten=listOf(markt)+betriebe,fahrten=emptyList(),truppen=emptyList())
        val plan=KapitelZugplan(mapOf(1 to true),mapOf(3 to 1),
            betriebe.associate { it.id to listOf(it.typ.rezepte.last()) },
            emptyMap(),emptyMap(),emptyList(),null,standortkosten=mapOf(1 to Standortkosten(marktplatzbedarf)))
        val bild=z.copy(kapitel=stand).reichskarte(a,plan)
        fun ids(w: Rohstoff,kette: Boolean=true)=bild.wirtschaft(w,kette).map { it.ziel.id }.toSet()
        assertEquals(setOf(2,3),ids(Rohstoff.MEHL,false))
        assertEquals(setOf(1,2,3,4),ids(Rohstoff.MEHL))
        assertEquals(setOf(1,2,3,4,5,6,7),ids(Rohstoff.NAHRUNG))
        assertEquals(setOf(1,5,6,7),ids(Rohstoff.FISCH))
        assertEquals(setOf(7),ids(Rohstoff.FLEISCH))
        assertEquals(setOf(3,8),ids(Rohstoff.DIESEL))
        assertEquals(setOf(1,9),ids(Rohstoff.STAMM))
        assertEquals((1..9).toList(),bild.wirtschaft(null,true).map { it.ziel.id })

        val mehl=bild.wirtschaft(Rohstoff.MEHL,true,jeStandort=true).single()
        assertEquals(markt,mehl.ziel)
        assertEquals(mapOf(Rohstoff.NAHRUNG to 2),mehl.ertrag)
        assertTrue(mehl.verbrauch.isEmpty())
        val direkt=bild.wirtschaft(Rohstoff.MEHL,false,jeStandort=true).single()
        assertTrue(direkt.ausgeglichen)
        assertTrue(direkt.bewegtWaren)
        assertTrue(direkt.ertrag.isEmpty() && direkt.verbrauch.isEmpty())
    }

    @Test fun ohneLaufBleibtDasRezeptAuffindbarAberOhneErfundeneMengen() {
        val bild=z.reichskarte(a,null)
        assertEquals(setOf(Rohstoff.STAMM,Rohstoff.BRETTER),bild.waren)
        assertTrue(bild.wirtschaft(null,false).isEmpty())
        val punkt=bild.wirtschaft(Rohstoff.STAMM,true).single()
        assertEquals(werk,punkt.ziel)
        assertFalse(punkt.bewegtWaren)
        val ort=bild.wirtschaft(Rohstoff.STAMM,true,jeStandort=true).single()
        assertEquals(markt,ort.ziel)
        assertFalse(ort.bewegtWaren)
        assertFalse(ort.ausgeglichen)
        assertTrue(bild.wirtschaft(null,true,jeStandort=true).isEmpty())
    }

    @Test fun standortsaldoZaehltRitterringAussenbetriebVersorgungUndTransportJeEinmal() {
        val forst=Bau(6,a,FOERSTER,feld=angrenzendeFelder(ritter.ecke).first())
        val stand=k.copy(bauten=k.bauten+forst)
        val plan=KapitelZugplan(mapOf(1 to true),mapOf(3 to 1),
            mapOf(3 to SCHREINER.rezepte+SCHREINER.rezepte,6 to List(3) { FOERSTER.rezepte.single() }),
            emptyMap(),emptyMap(),emptyList(),null,standortkosten=stand.standortkosten(a))
        val bild=z.copy(kapitel=stand).reichskarte(a,plan)
        val saldo=bild.wirtschaft(null,true,jeStandort=true).single()
        assertEquals(markt,saldo.ziel)
        assertEquals(bild.raster.punkt(markt.ecke!!),saldo.ort)
        assertEquals(mapOf(Rohstoff.NAHRUNG to 1,Rohstoff.DIESEL to 1),saldo.verbrauch)
        assertEquals(mapOf(Rohstoff.BRETTER to 4),saldo.ertrag)
        assertTrue(bild.wirtschaft(Rohstoff.STAMM,false,jeStandort=true).single().ausgeglichen)
        assertEquals(listOf(1,3,6),bild.wirtschaft(null,true).map { it.ziel.id })
    }

    @Test fun verbundeneStandorteBehaltenEigeneSaldenAuchBeiUeberlappendenRingen() {
        val kueste=KartenEcke(6,0)
        val gemeinsam=KartenHexagon(markt.ecke!!,2).felder().first { it in KartenHexagon(kueste,2).felder() }
        val forst=Bau(3,a,FOERSTER,feld=gemeinsam)
        val grube=Bau(4,a,LEHMINE,feld=angrenzendeFelder(kueste).first())
        for (modern in listOf(false,true)) {
            val bahnhof=markt.copy(modern=modern)
            val hafen=Bau(2,a,HAFEN,ecke=kueste,modern=modern)
            val stand=k.copy(bauten=listOf(bahnhof,hafen,forst,grube),truppen=emptyList(),
                fahrten=listOf(Fahrt(1,2,if (modern) Fahrzeug.BAHN else Fahrzeug.KUTSCHE)),
                standard=if (modern) Standard.FIAT else Standard.ROHSTOFF)
            assertEquals(bahnhof,stand.zugang(forst))
            val plan=KapitelZugplan(mapOf(1 to true,2 to false),emptyMap(),
                mapOf(3 to FOERSTER.rezepte,4 to LEHMINE.rezepte),emptyMap(),emptyMap(),emptyList(),null,
                standortkosten=stand.standortkosten(a))
            val salden=z.copy(kapitel=stand).reichskarte(a,plan).wirtschaft(null,true,jeStandort=true)
            assertEquals(listOf(bahnhof,hafen),salden.map { it.ziel })
            assertEquals(if (modern) BAHNHOF.verbrauch else mapOf(Rohstoff.NAHRUNG to 1),salden[0].verbrauch)
            assertEquals(if (modern) FOERSTER.ertrag else emptyMap(),salden[0].ertrag)
            assertTrue(salden[1].verbrauch.isEmpty())
            assertEquals(LEHMINE.ertrag,salden[1].ertrag)
        }
    }

    @Test fun zweiStandorteMitRitterZeigenDenRitterZwischenBeidenRingen() {
        val steg=Bau(3,a,HAFEN,ecke=KartenEcke(18,0))
        val stand=k.copy(bauten=listOf(markt,steg),fahrten=listOf(Fahrt(1,3,Fahrzeug.KUTSCHE)),
            truppen=listOf(ritter.copy(ecke=KartenEcke(8,0))))
        val karte=z.copy(kapitel=stand).reichskarte(a,null)
        val stellen=karte.punkte.associate { it.ziel.id to it.ort.x }
        assertTrue(stellen.getValue(1)<stellen.getValue(2))
        assertTrue(stellen.getValue(2)<stellen.getValue(3))
        assertEquals(2,karte.spruenge.size)
        assertFalse(karte.punkte.single { it.ziel.id==2 }.handelsbruecke)
        assertEquals(36,karte.ringe.size)
    }

    @Test fun goldvorschauKuerztBeideEtappenUndZeigtDenRitterAufEigenemGelaende() {
        val grube=Bau(3,a,GOLDMINE,feld=angrenzendeFelder(KartenEcke(32,0)).first())
        val mitte=ritter.copy(ecke=KartenEcke(16,0))
        val stand=k.copy(bauten=listOf(markt,grube),truppen=listOf(mitte))
        val weg=stand.goldanschluss(welt,grube,markt)
        val ort=z.copy(kapitel=stand).ereignisort(listOf(grube),anschluss=weg)
        assertEquals(2,ort.uebergaenge.size)
        assertEquals(weg.pfad.lastIndex,ort.uebergaenge.sumOf { it.kanten }+ort.linien.count { it.hoehe==WEGHOEHE })
        val figur=ort.gebaeude.single { it.asset==SpielbrettModellAsset.RITTER }
        assertTrue(ort.uebergaenge.first().mitte.x<figur.ort.x)
        assertTrue(ort.uebergaenge.last().mitte.x>figur.ort.x)
        assertTrue(ort.felder.keys.containsAll(angrenzendeFelder(mitte.ecke)))
    }

    @Test fun betriebeBleibenAufIhrerWegseiteUndEineKanteBleibtEineKante() {
        val rechts=werk.copy(feld=angrenzendeFelder(KartenEcke(6,0)).first { f -> f.ecken().all { it.x>=6 } })
        val links=werk.copy(id=4,feld=angrenzendeFelder(KartenEcke(-12,0)).first { f -> f.ecken().all { it.x<=-12 } })
        val steg=Bau(5,a,HAFEN,ecke=KartenEcke(5,10))
        val stand=k.copy(bauten=listOf(markt,rechts,links,steg),truppen=emptyList(),
            fahrten=listOf(5,4,3).map { Fahrt(1,it,Fahrzeug.KUTSCHE) })
        val karte=z.copy(kapitel=stand).reichskarte(a,null)
        val orte=karte.punkte.associate { it.ziel.id to it.ort }
        val start=orte.getValue(1)
        assertTrue(orte.getValue(3).x>start.x)
        assertTrue(orte.getValue(4).x<start.x)
        assertTrue(orte.getValue(5).z>start.z)
        assertTrue(karte.spruenge.any { it.kanten==1 })
        for (u in karte.spruenge) {
            val d=u.bis-u.von
            val einheiten=hypot(d.x,d.z)/GRUNDDREIECK_SEITENLAENGE
            if (u.kanten==1) assertEquals(1f,einheiten,.001f)
            else assertTrue(einheiten<=1.36f)
        }
    }

    @Test fun aussenbetriebAufGlobusTeiltDieProjektionDesStandorts() {
        val netz=Kugelnetz.R60
        val feld=KartenFeld(39,483,DreieckHaelfte.OBEN,true)
        val mitte=KartenHexagon(feld.ecken().first(),4).felder().flatMap { it.ecken() }
            .first { e -> feld.ecken().minOf { it.gitterAbstand(e) }==3L }
        val land=KartenHexagon(mitte,5).felder().map { GelaendeFeld(it,GelaendeTyp.WALD) }
        val kugel=Spielkarte(id="r60",name="R60",hexagon=KartenHexagon(radius=netz.seite,kugel=true),gelaendefelder=land)
        val stand=k.copy(bauten=listOf(markt.copy(ecke=mitte),werk.copy(feld=feld)),truppen=emptyList(),
            fahrten=listOf(Fahrt(1,3,Fahrzeug.KUTSCHE)))
        val bild=z.copy(karte=kugel,kapitel=stand).reichskarte(a,null)
        val u=bild.spruenge.single()
        assertEquals(1,u.kanten)
        assertEquals(2,bild.wege.size)
        val ende=stand.kutschenpfad(kugel,stand.fahrten.single()).last()
        assertEquals(setOf(u.von,u.bis),setOf(bild.raster.punkt(ende.anfang),bild.raster.punkt(ende.ende)))
        val d=u.von-u.bis
        assertTrue(hypot(d.x,d.z) in 1.5f..3f)
    }

    @Test fun entfernteStegeZeigenDenGespeichertenSeewegMitBeidenErtragsringen() {
        val links=Bau(1,a,HAFEN,ecke=KartenEcke(-24,0))
        val rechts=Bau(2,a,HAFEN,ecke=KartenEcke(24,0))
        val meer=welt.copy(gelaendefelder=listOf(links,rechts).map { b ->
            GelaendeFeld(angrenzendeFelder(b.ecke!!).first(),GelaendeTyp.EBENE)
        })
        val weg=requireNotNull(meer.kuerzesterWasserweg(rechts.ecke!!,links.ecke!!))
        val fahrt=Fahrt(2,1,Fahrzeug.SEGELBOOT,weg)
        val stand=k.copy(bauten=listOf(rechts,links),truppen=listOf(ritter.copy(id=3)),fahrten=listOf(fahrt))
        val bild=z.copy(karte=meer,kapitel=stand).reichskarte(a,null)
        assertEquals(weg.filter { it in bild.raster.kanten }.toSet(),bild.see.kanten)
        assertEquals(weg.size-bild.see.kanten.size,bild.see.spruenge.single().kanten)
        assertTrue(bild.land.kanten.isEmpty())
        assertEquals(48,bild.boden.size)
        assertEquals(2,bild.punkte.size)
        assertTrue(bild.raster.punkt(links.ecke!!).x<bild.raster.punkt(rechts.ecke!!).x)
    }

    @Test fun paralleleKutscheUndSchiffBleibenGetrenntUndNurEigeneFahrtenErscheinen() {
        val kueste=welt.copy(gelaendefelder=welt.gelaendefelder.filter { f -> f.position.ecken().all { it.y>=0 } })
        val links=KartenEcke(-8,0)
        val rechts=KartenEcke(8,0)
        val stege=listOf(Bau(1,a,HAFEN,ecke=links),Bau(2,a,HAFEN,ecke=rechts))
        val fremd=stege.map { it.copy(id=it.id+2,besitzer=SpielerId("B"),ecke=KartenEcke(it.ecke!!.x+24,0)) }
        val schiff=Fahrt(1,2,Fahrzeug.SEGELBOOT,kueste.kuerzesterWasserweg(links,rechts)!!)
        val gegner=Fahrt(3,4,Fahrzeug.SEGELBOOT,kueste.kuerzesterWasserweg(fremd[0].ecke!!,fremd[1].ecke!!)!!)
        val kutsche=Fahrt(1,2,Fahrzeug.KUTSCHE)
        val stand=k.copy(bauten=stege+fremd,truppen=emptyList(),fahrten=listOf(kutsche,schiff,gegner))
        fun bild(k: Kapitelstand)=z.copy(karte=kueste,kapitel=k).reichskarte(a,null)
        val beide=bild(stand)
        assertEquals(stege,beide.punkte.map { it.ziel })
        assertEquals(schiff.weg.size,beide.see.kanten.size+beide.see.spruenge.single().kanten)
        assertEquals(stand.kutschenpfad(kueste,kutsche).size,beide.land.kanten.size+beide.land.spruenge.single().kanten)
        assertTrue(beide.see.kanten.intersect(beide.land.kanten).isEmpty())
        val modern=stand.copy(bauten=stege.map { it.copy(modern=true) },standard=Standard.FIAT,
            fahrten=listOf(schiff.copy(mittel=Fahrzeug.FRACHTER)),erinnerungen=listOf(kutsche,schiff))
        assertEquals(beide.see.kanten,bild(modern).wege)
        assertTrue(bild(modern.copy(fahrten=emptyList())).wege.isEmpty())
    }

    @Test fun rundfahrtAufDerErdeBleibtKompaktUndZeigtAlleDreiSeewege() {
        val erde=KartenRessourcen.vorlage("kugel-erde-60.json").alsSpielkarte()
        val stege=listOf(5356,3792,1628).mapIndexed { i,x -> Bau(i+1,a,HAFEN,ecke=KartenEcke(x,2,true)) }
        val fahrten=(stege+stege.first()).zipWithNext { von,nach ->
            Fahrt(von.id,nach.id,Fahrzeug.SEGELBOOT,erde.kuerzesterWasserweg(von.ecke!!,nach.ecke!!)!!)
        }
        val stand=k.copy(bauten=stege,truppen=emptyList(),fahrten=fahrten)
        val bild=z.copy(karte=erde,kapitel=stand).reichskarte(a,null)
        // An jedem Ende liegen zwei sichtbare Kanten im Ertragsring.
        assertEquals(fahrten.map { it.weg.size-4 }.sorted(),bild.see.spruenge.map { it.kanten }.sorted())
        assertTrue(bild.raster.rand.all { hypot(it.x,it.z)<30f })
        for (u in bild.see.spruenge) {
            assertEquals(u.von,u.punkt(0f))
            assertEquals(u.bis,u.punkt(1f))
            assertTrue(bild.punkte.all { p -> hypot(p.ort.x-u.mitte.x,p.ort.z-u.mitte.z)>2f })
        }
    }

    @Test fun gegenueberliegendeStegeAufDerKugelBleibenKompaktUndUnverzerrt() {
        val netz=Kugelnetz.R30
        val orte=listOf(0,3).map { i -> Bau(i+1,a,HAFEN,ecke=KartenEcke(i,0,true)) }
        val kugel=Spielkarte(id="r30",name="R30",hexagon=KartenHexagon(radius=netz.seite,kugel=true),
            gelaendefelder=orte.map { GelaendeFeld(angrenzendeFelder(it.ecke!!).first(),GelaendeTyp.EBENE) })
        val weg=requireNotNull(kugel.kuerzesterWasserweg(orte.first().ecke!!,orte.last().ecke!!))
        val stand=k.copy(bauten=orte,truppen=emptyList(),fahrten=listOf(Fahrt(1,4,Fahrzeug.SEGELBOOT,weg)))
        val bild=z.copy(karte=kugel,kapitel=stand).reichskarte(a,null)
        assertEquals(weg.size,bild.wege.size+bild.spruenge.single().kanten)
        for ((a,b) in bild.raster.kanten) {
            val d=bild.raster.punkt(a)-bild.raster.punkt(b)
            assertTrue("Kante $a – $b: $d",hypot(d.x,d.z) in 1.9f..2.6f)
        }
        fun ring(ort: Bau)=KartenHexagon(ort.ecke!!,ort.radius).felder().flatMap { it.ecken() }
            .distinct().map(bild.raster::punkt)
        val links=ring(orte.first())
        val rechts=ring(orte.last())
        val abstand=links.minOf { p -> rechts.minOf { q -> hypot(p.x-q.x,p.z-q.z) } }
        assertTrue("Freiraum zwischen den Ringen $abstand",abstand in 1.7f..5f)
    }

    @Test fun verarbeitungZaehltJedenLaufUndDenTransportNurEinmal() {
        val rezept=ProduktionsRezept(ProduktionsArt.VERARBEITUNG,mapOf(Rohstoff.BRETTER to 2),mapOf(Rohstoff.STAMM to 1))
        val plan=KapitelZugplan(versorgung=mapOf(1 to true),diesel=mapOf(3 to 1),
            rezepte=mapOf(3 to listOf(rezept,rezept)),anfang=emptyMap(),bestand=emptyMap(),engpaesse=emptyList(),hinweis=null)
        val punkt=z.reichskarte(a,plan).punkte.single { it.ziel==werk }
        assertEquals(mapOf(Rohstoff.STAMM to 2,Rohstoff.DIESEL to 1),punkt.verbrauch)
        assertEquals(mapOf(Rohstoff.BRETTER to 4),punkt.ertrag)
    }
}
