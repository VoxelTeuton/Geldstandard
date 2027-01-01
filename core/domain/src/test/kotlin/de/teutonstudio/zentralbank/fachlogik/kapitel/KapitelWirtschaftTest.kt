package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class KapitelWirtschaftTest {
    private val a=SpielerId("Anna")
    private val b=SpielerId("Bert")
    private val mitte=KartenEcke(0,0)
    private val hex=KartenHexagon(radius=9)
    private val welt=Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) },gitterringe=true,nahrungskette=true)
    @Test fun ackerDarfAussenStehenUndSchwacherStandortIstUmkehrbar() {
        val innen = angrenzendeFelder(mitte)
        val aussen = ringFelder(mitte).first { mitte.ring(it)==2 }
        val testwelt = welt.copy(
            vorkommen=listOf(RohstoffVorkommen(innen[0],VorkommensArt.LEHM)),
            gelaendefelder=welt.gelaendefelder.map { when(it.position) {
                innen[0] -> it.copy(gelaende=GelaendeTyp.GEBIRGE)
                innen[1] -> it.copy(gelaende=GelaendeTyp.WALD)
                else -> it
            } })
        val z = SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=testwelt,
            aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug),spielabschnitt=Spielabschnitt.RUNDE_NULL,
            rundeNullRestbestand=mapOf(b to startgebaeude.associateWith { 1 }),
            kapitel=Kapitelstand(reiche=mapOf(a to Reich(), b to Reich())))
        val markt = Auftrag(BAU,ecke=mitte,bau=BAHNHOF)
        val gut = z.tue(markt)
        assertEquals(Standortbewertung(1,1,1,true), gut.standortbewertung(b))
        val acker = gut.tue(Auftrag(BAU,feld=aussen,bau=ACKERBAU))
        assertEquals(2,acker.standortbewertung(b)!!.acker)
        assertEquals(1,acker.kapitel!!.bau(1).faktor(acker.kapitel!!.bau(2)))
        assertNotNull(acker.startvorschlag())
        val schwach = z.copy(karte=welt).tue(markt)
        assertEquals(Standortbewertung(null,null,1,false),schwach.standortbewertung(b))
        assertTrue(runCatching { schwach.tue(Auftrag(ENDE)) }.isFailure)
        assertTrue(schwach.tue(Auftrag(VERWERFEN)).kapitel!!.bauten.isEmpty())
    }

    @Test fun startvorschlagLaesstDenInnerenAckerFreiUndWeichtBeiBedarfNachAussenAus() {
        val felder = ringFelder(mitte)
        val innen = felder.first { mitte.ring(it) == 1 }
        val (wald, acker, lehm) = felder.filter { mitte.ring(it) == 2 }
        fun vorschlag(zweiterLehm: Boolean): Map<BauteilTyp, KartenFeld> {
            val karte = welt.copy(
                formatVersion = AKTUELLE_KARTEN_FORMAT_VERSION,
                gelaendefelder = felder.map {
                    GelaendeFeld(it, when (it) {
                        innen, acker -> GelaendeTyp.EBENE
                        wald -> GelaendeTyp.WALD
                        else -> GelaendeTyp.GEBIRGE
                    })
                },
                vorkommen = (if (zweiterLehm) listOf(innen, lehm) else listOf(innen))
                    .map { RohstoffVorkommen(it, VorkommensArt.LEHM) },
            )
            return karte.startalternativen(emptyList()).first { it.ecke == mitte }.felder
        }
        val bevorzugt = vorschlag(true)
        assertEquals(innen, bevorzugt[ACKERBAU])
        assertEquals(lehm, bevorzugt[LEHMINE])
        val ausweichplatz = vorschlag(false)
        assertEquals(acker, ausweichplatz[ACKERBAU])
        assertEquals(innen, ausweichplatz[LEHMINE])
        for (plan in listOf(bevorzugt, ausweichplatz)) {
            assertEquals(wald, plan[FOERSTER])
            assertEquals(gruendung.size, plan.values.toSet().size)
        }
    }

    @Test fun gruendungUndVorschlagLassenAuchFreieFelderDesNachbarmarktsAus() {
        val nachbar = KartenEcke(6,0)
        val geteilt = ringFelder(mitte).first { nachbar.ring(it)==2 }
        val innen = angrenzendeFelder(mitte)
        val karte = welt.copy(vorkommen=listOf(RohstoffVorkommen(innen[0],VorkommensArt.LEHM)),
            gelaendefelder=welt.gelaendefelder.map { when(it.position) {
                innen[0] -> it.copy(gelaende=GelaendeTyp.GEBIRGE)
                innen[1] -> it.copy(gelaende=GelaendeTyp.WALD)
                else -> it
            } })
        val fremd = Bau(1,a,BAHNHOF,ecke=nachbar)
        val z = SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),karte=karte,
            aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug),spielabschnitt=Spielabschnitt.RUNDE_NULL,
            rundeNullRestbestand=mapOf(b to startgebaeude.associateWith { 1 }),
            kapitel=Kapitelstand(bauten=listOf(fremd),nummer=2,reiche=mapOf(a to Reich(),b to Reich())))
        val start = z.tue(Auftrag(BAU,ecke=mitte,bau=BAHNHOF))
        assertTrue(start.standortbewertung(b)!!.vollstaendig)
        assertThrows(IllegalArgumentException::class.java) { start.tue(Auftrag(BAU,bau=SCHREINER,feld=geteilt)) }
        val platz = start.startvorschlag()!!
        assertTrue(platz.felder.values.all { nachbar.ring(it)>2 })
        assertTrue(karte.startalternativen(listOf(fremd)).all { it.felder.values.all { f -> nachbar.ring(f)>2 } })
        val fertig = platz.felder.entries.fold(start) { stand,(typ,f) -> stand.tue(Auftrag(BAU,bau=typ,feld=f)) }
        assertEquals(Spielabschnitt.REGULAER,fertig.tue(Auftrag(ENDE)).spielabschnitt)
    }

    private val lager=mapOf(NAHRUNG to 12, KOHLE to 12, DIESEL to 36, BRETTER to 4, ZIEGEL to 4)
    private val basis=SpielZustand(regelprofilId=Regelprofil.MK3_ID,
        spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")), karte=welt,
        zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        kapitel=Kapitelstand(standard=GOLDSTANDARD,nummer=10,
            bauten=listOf(Bau(1,a,HAUPTBAHNHOF,ecke=mitte,lager=lager,modern=true),
                Bau(2,b,HAUPTBAHNHOF,ecke=KartenEcke(10,0),lager=lager,modern=true)),
            reiche=mapOf(a to Reich(),b to Reich())))
    private fun SpielZustand.tue(a: Auftrag) = KapitelRegeln.schritt(this,auftrag(a)).zustand

    @Test fun schreinerVerarbeitetAuchBeiVollemLagerUndFinanziertDenBauImSelbenZug() {
        val felder=angrenzendeFelder(mitte)
        val markt=Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(LEHM to 17,NAHRUNG to 1,STAMM to 1,ZIEGEL to 1))
        val bauten=listOf(markt,Bau(2,a,FOERSTER,feld=felder[0]),Bau(3,a,SCHREINER,feld=felder[1]))
        val z=basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=bauten))
        val plan=z.kapitelZugplan()
        assertEquals(2,plan.rezepte.getValue(3).size)
        assertEquals(4,z.planbarerVorrat(setOf(BRETTER))[BRETTER])
        assertEquals(2,plan.ueberschuesse.getValue(1)[BRETTER])
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(ENDE)) }
        val gebaut=z.tue(Auftrag(BAU,bau=VIEHHOF,feld=felder[2]))
        assertEquals(2,gebaut.planbarerVorrat(setOf(BRETTER))[BRETTER])
        assertTrue(gebaut.kapitelZugplan().ueberschuesse.isEmpty())
        assertEquals(2,gebaut.tue(Auftrag(ENDE)).spieler.first().rohstoffe[BRETTER])
    }

    @Test fun lieferungDarfDenLetztenPlatzDerGeplantenBretterBelegen() {
        val felder=angrenzendeFelder(mitte)
        val markt=Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(LEHM to 16,NAHRUNG to 1,STAMM to 1))
        val felderAmMarkt=listOf(markt,Bau(2,a,FOERSTER,feld=felder[0]),Bau(3,a,SCHREINER,feld=felder[1]))
        val z=basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=felderAmMarkt))
        val kauf=Buchung(z).apply { liefere(ZIEGEL,3) }
        val stand=z.copy(kapitel=kauf.k)
        assertEquals(20,stand.kapitel!!.bau(1).lager.values.sum())
        assertTrue(stand.kapitelZugplan().ueberschuesse.isEmpty())
        val ende=stand.tue(Auftrag(ENDE))
        val ort=ende.kapitel!!.bau(1)
        assertEquals(4,ort.lager[BRETTER])
        assertEquals(3,ort.bestand(ZIEGEL))
        assertEquals(3,ort.wareneingang.sumOf { it.menge })
        assertTrue(ort.frischGeliefert.isEmpty())
        val folge=ende.tue(Auftrag(ENDE))
        assertEquals(3,folge.kapitelZugplan().ueberschuesse[1]?.get(ZIEGEL))
        val bau=folge.tue(Auftrag(BAU,bau=VIEHHOF,feld=felder[2]))
        assertTrue(bau.tue(Auftrag(ENDE)).kapitel!!.bau(1).wareneingang.isEmpty())
    }

    @Test fun vollerHandelspartnerDarfBisZumNaechstenEigenenZugMitDemEingangBauen() {
        val markt=Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(LEHM to 18,ZIEGEL to 2))
        val partner=Bau(2,b,BAHNHOF,ecke=KartenEcke(10,0),lager=mapOf(BRETTER to 4))
        val z=basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=listOf(markt,partner)))
        val angebot=z.tue(Auftrag(ANGEBOT,geben=ZIEGEL,nehmen=BRETTER,gegenmenge=4)).tue(Auftrag(ENDE))
        val kauf=angebot.tue(Auftrag(ANNEHMEN,10))
        assertEquals(4,kauf.spieler.first().rohstoffe[BRETTER])
        assertEquals(20,kauf.kapitel!!.bau(1).lager.values.sum())
        assertEquals(3,kauf.kapitel!!.bau(1).wareneingang.single().menge)
        val folge=kauf.tue(Auftrag(ENDE))
        assertThrows(IllegalArgumentException::class.java) { folge.tue(Auftrag(ENDE)) }
        val geladen=Json.decodeFromString<Kapitelstand>(Json.encodeToString(Kapitelstand.serializer(),folge.kapitel!!))
        val gebaut=folge.copy(kapitel=geladen).tue(Auftrag(BAU,bau=VIEHHOF,feld=angrenzendeFelder(mitte)[0]))
        assertEquals(2,gebaut.planbarerVorrat(setOf(BRETTER))[BRETTER])
        val ende=gebaut.tue(Auftrag(ENDE))
        assertTrue(ende.kapitel!!.bau(1).wareneingang.isEmpty())
        assertEquals(2,ende.spieler.first().rohstoffe[BRETTER])
    }

    @Test fun sammelreparaturIstAtomarUndBleibtEinzelnPausierbar() {
        val felder=angrenzendeFelder(mitte)
        val ruinen=listOf(a,a,b).mapIndexed { i,id -> Bau(3+i,id,ACKERBAU,feld=felder[i],zerstoert=true) }
        val k=basis.kapitel!!
        val stand=basis.copy(kapitel=k.copy(bauten=k.bauten+ruinen))
        val alle=Auftrag(ALLE_REPARIEREN)
        assertThrows(IllegalArgumentException::class.java) { stand.copy(kapitel=stand.kapitel!!.copy(standard=ROHSTOFF)).tue(alle) }
        val knapp=k.bau(1).copy(lager=holzbau)
        assertThrows(Rohstoffmangel::class.java) { stand.copy(kapitel=k.copy(bauten=listOf(knapp)+ruinen)).tue(alle) }
        val schritt=KapitelRegeln.schritt(stand,stand.auftrag(alle))
        val repariert=schritt.zustand
        assertEquals(repariert,KapitelRegeln.anwenden(stand,schritt.ereignisse.single()))
        assertEquals(listOf(false,false,true),repariert.kapitel!!.bauten.takeLast(3).map { it.zerstoert })
        assertEquals(0,repariert.kapitel!!.bau(1).lager[BRETTER])
        val pausiert=repariert.tue(Auftrag(BAU_PAUSIEREN,0))
        assertTrue(pausiert.kapitel!!.bau(3).zerstoert)
        assertFalse(pausiert.kapitel!!.bau(4).zerstoert)
        assertEquals(2,pausiert.kapitel!!.bau(1).lager[BRETTER])
    }

    @Test fun auslandLiefertNurGanzeKiloUndErhaeltRestguthaben() {
        val konto=Buchung(basis)
        konto.ausland(Geld.cent(1075))
        assertEquals(11L,konto.gold.bank)
        assertEquals(Geld.cent(25),konto.z.auslandskonto)
        assertEquals(Geld.cent(1075),konto.z.spieler.first().geldkonto)
        konto.ausland(Geld.cent(25))
        assertEquals(11L,konto.gold.bank)
        assertEquals(Geld.NULL,konto.z.auslandskonto)
        val z=konto.z.copy(kapitel=konto.k).tue(Auftrag(EINLOESEN,menge=11))
        assertEquals(0L,z.kapitel!!.gold.bank)
        assertEquals(11L,z.kapitel!!.spielergold())
        assertEquals(Geld.NULL,z.spieler.first().geldkonto)
    }

    @Test fun ruecktauschBeiVollemLagerLaesstGoldSofortWeiterverkaufen() {
        val k=basis.kapitel!!
        val z=basis.copy(spieler=basis.spieler.map { if(it.id==a) it.copy(geldkonto=Geld.mark(3)) else it },
            kapitel=k.copy(gold=Goldbilanz(bank=3),bauten=listOf(k.bau(1).copy(lager=mapOf(LEHM to 100)),k.bau(2))))
        val neu=z.tue(Auftrag(EINLOESEN,menge=3))
        assertEquals(Geld.mark(-3),neu.kapitelZugplan().geldsaldo)
        assertEquals(3L,neu.kapitel!!.spielergold())
        assertEquals(3,neu.kapitel!!.bau(1).wareneingang.single().menge)
        val verkauft=neu.tue(Auftrag(VERKAUFEN,menge=2))
        assertEquals(Geld.mark(-1),verkauft.kapitelZugplan().geldsaldo)
        assertNull(verkauft.kapitelsicht(b).kapitel!!.reiche.getValue(a).geldZuZugbeginn)
        assertEquals(2L,verkauft.kapitel!!.gold.bank)
        assertEquals(1L,verkauft.kapitel!!.spielergold())
        val folge=verkauft.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(Geld.NULL,folge.kapitelZugplan().geldsaldo)
        assertEquals(1,folge.kapitelZugplan().ueberschuesse[1]?.get(GOLD))
        assertTrue(folge.tue(Auftrag(VERKAUFEN)).tue(Auftrag(ENDE)).kapitel!!.bau(1).wareneingang.isEmpty())
    }

    @Test fun restschuldInGoldmarkUndAnschliessenderRuecktausch() {
        val k=basis.kapitel!!
        val z=basis.copy(spieler=basis.spieler.mapIndexed { i,p -> p.copy(geldkonto=Geld.cent(if(i==0) 15L else 85L)) },
            kapitel=k.copy(gold=Goldbilanz(bank=1),
                bauten=k.bauten.map { if(it.id==1) it.copy(lager=lager+(GOLD to 3)) else it },
                schulden=listOf(Schuld(4,a,b,1,Geld.mark(3),true,500))))
        assertEquals(Geld.NULL,z.kapitelZugplan().geldsaldo)
        assertEquals(Geld.cent(-15),z.copy(rundenzähler=1).kapitelZugplan().geldsaldo)
        val getilgt=z.tue(Auftrag(TILGEN,4))
        assertEquals(Geld.cent(-15),getilgt.kapitelZugplan().geldsaldo)
        assertEquals(Geld.mark(1),getilgt.spieler.last().geldkonto)
        assertEquals(3,getilgt.spieler.last().rohstoffe[GOLD])
        assertTrue(getilgt.kapitel!!.schulden.isEmpty())
        val neu=getilgt.tue(Auftrag(ENDE)).tue(Auftrag(EINLOESEN))
        assertEquals(4,neu.spieler.last().rohstoffe[GOLD])
        assertEquals(0L,neu.kapitel!!.gold.bank)
    }

    @Test fun eroberungErlaubtSofortigenLkwAberErtragErstImFolgezug() {
        val felder=welt.landNachPosition.keys.filter { mitte.ring(it) in 5..6 }
        val k=basis.kapitel!!
        val mine=Bau(3,b,GOLDMINE,feld=felder[0])
        val alt=Bau(4,a,LEHMINE,feld=felder[1])
        val fremd=Bau(5,a,LEHMINE,feld=felder[2])
        val z=basis.copy(kapitel=k.copy(
            reiche=k.reiche+(a to Reich(frei=mapOf(LKW to 2),offen=setOf(4))),
            bauten=k.bauten+listOf(mine,alt,fremd), kriege=listOf(Krieg(a,b)),
            fahrten=listOf(Fahrt(2,3,KUTSCHE),Fahrt(1,4,KUTSCHE)),
            truppen=listOf(Truppe(8,a,RITTER,felder[0].ecken().first()))))
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(VERBINDEN,1,5,fahrzeug=LKW)) }
        val neu=z.tue(Auftrag(EROBERN,8,3)).tue(Auftrag(VERBINDEN,1,3,fahrzeug=LKW))
        assertEquals(Goldereignis.EROBERT,neu.kapitel!!.reiche.getValue(b).goldmeldungen.single().art)
        assertEquals(a,neu.kapitel!!.bau(3).besitzer)
        assertEquals(setOf(4),neu.kapitel!!.reiche.getValue(a).offen)
        val erste=neu.tue(Auftrag(ENDE))
        assertEquals(0L,erste.kapitel!!.spielergold())
        val zweite=erste.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(1L,zweite.kapitel!!.spielergold())
        for (r in zweite.kapitel!!.reiche.values)
            assertEquals(Goldereignis.EROBERUNG_INTEGRIERT,r.goldmeldungen.single().art)
    }

    @Test fun stegZaehltAuftraegeUndBuchtDieTatsaechlicheMenge() {
        val k=basis.kapitel!!
        val steg=Bau(3,a,HAFEN,ecke=KartenEcke(-8,0),lager=mapOf(BRETTER to 12))
        val h=Tauschbuch().buchen(Tausch(0,0,BRETTER,1,ZIEGEL,4),true).aktualisieren(0,0,true)
        val z=basis.copy(rundenzähler=1,kapitel=k.copy(standard=ROHSTOFF,bauten=k.bauten+steg,handel=h))
        val handel=Auftrag(STEGTAUSCH,3,geben=BRETTER,nehmen=ZIEGEL)
        val neu=z.tue(handel.copy(menge=2)).tue(handel)
        assertEquals(1,neu.kapitel!!.stegAuftraege[3])
        assertEquals(12,neu.kapitel!!.bau(3).lager[ZIEGEL])
        val erweitert=neu.tue(handel).kapitel!!
        assertEquals(1,erweitert.steghandel(a).frei)
        assertEquals(16,erweitert.bau(3).lager[ZIEGEL])
        val voll=neu.tue(handel.copy(menge=3))
        assertEquals(24,voll.kapitel!!.bau(3).bestand(ZIEGEL))
        assertEquals(20,voll.kapitel!!.bau(3).lager.values.sum())
        assertEquals(4,voll.kapitel!!.bau(3).wareneingang.single().menge)
        val folge=voll.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(4,folge.kapitelZugplan().ueberschuesse.getValue(3)[ZIEGEL])
        assertThrows(IllegalArgumentException::class.java) { folge.tue(Auftrag(ENDE)) }
        val frei=folge.tue(Auftrag(FREIGEBEN,3,geben=ZIEGEL,menge=4)).tue(Auftrag(ENDE))
        assertTrue(frei.kapitel!!.bau(3).wareneingang.isEmpty())
        val kurs=neu.tue(Auftrag(ENDE)).kapitel!!.handel.kurs(BRETTER,ZIEGEL)
        assertEquals(Kurs(BRETTER,Bruch.von(1),ZIEGEL,Bruch.von(8,3)),kurs)
    }

    @Test fun fixkostenWarnenBeiUnterdeckungMitUndOhneRuecklage() {
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 4))
        fun stand(vararg bauten: Bau) = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=bauten.toList()))
        val foerster = Bau(2,a,FOERSTER,feld=angrenzendeFelder(mitte)[2])
        val knapp = stand(markt,foerster).kapitelZugplan().engpaesse.single()
        assertEquals(Versorgungsluecke(setOf(1),NAHRUNG,1,0,3,3),knapp)
        val leer = stand(markt.copy(lager=mapOf(NAHRUNG to 1)),foerster).kapitelZugplan().engpaesse.single()
        assertEquals(0,leer.runden)
        val acker = Bau(3,a,ACKERBAU,feld=angrenzendeFelder(mitte)[0])
        val brauer = Bau(4,a,BRAUEREI,feld=angrenzendeFelder(mitte)[1])
        assertTrue(stand(markt,foerster,acker,brauer).kapitelZugplan().engpaesse.isEmpty())
        val gross = markt.copy(typ=GROSSBAHNHOF,lager=markt.lager+(STAMM to 3))
        val warnungen = stand(gross,foerster,acker,brauer).kapitelZugplan().engpaesse
        assertEquals(setOf(Versorgungsluecke(setOf(1),NAHRUNG,2,1,3,2),
            Versorgungsluecke(setOf(1),STAMM,3,2,2,0)),warnungen.toSet())
        val isoliert = markt.copy(id=5,ecke=KartenEcke(10,0),lager=emptyMap())
        val luecken = stand(markt,foerster,acker,brauer,isoliert).kapitelZugplan().engpaesse
        assertEquals(setOf(NAHRUNG,STAMM),luecken.map { it.ware }.toSet())
        assertTrue(luecken.all { it.standorte==setOf(5) })
    }

    @Test fun bauWirdEinmalAbgezogenUndBeginnBleibtBisZumZugendeErhalten() {
        val start = mapOf(NAHRUNG to 5,STAMM to 3,BRETTER to 4,ZIEGEL to 2)
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=start)
        val z = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=listOf(markt)))
            .tue(Auftrag(AUSBAU,1)).tue(Auftrag(FUHRPARK,fahrzeug=KUTSCHE))
        val r = z.kapitel!!.reiche.getValue(a)
        assertEquals(mapOf(BRETTER to 3,ZIEGEL to 1),r.bauaufwand)
        assertEquals(2,r.zugbuch.count { it.istBauplan })
        val plan = z.kapitelZugplan()
        assertEquals(start,plan.anfang)
        assertEquals(mapOf(NAHRUNG to 3,BRETTER to 1,ZIEGEL to 1),plan.bestand)
        val ende = z.tue(Auftrag(ENDE))
        assertEquals(plan.bestand,ende.spieler.first().rohstoffe)
        assertNull(ende.kapitel!!.reiche.getValue(a).zugbeginn)
    }

    @Test fun nachStegbauKannDerSchreinerDieselbeRundeNochEinenViehhofFinanzieren() {
        val innen = angrenzendeFelder(mitte)
        val aussen = ringFelder(mitte).filter { mitte.ring(it)==2 }
        val bauten = listOf(
            Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 6,STAMM to 2)),
            Bau(2,a,SCHREINER,feld=aussen[0]), Bau(3,a,FOERSTER,feld=innen[0]),
            Bau(4,a,LEHMINE,feld=innen[1]), Bau(5,a,ZIEGELBRENNER,feld=aussen[1]),
            Bau(6,a,ACKERBAU,feld=innen[2]), Bau(7,a,BRAUEREI,feld=innen[3]))
        val kueste = KartenEcke(10,0)
        val wasser = angrenzendeFelder(kueste).first()
        val runde1 = basis.copy(karte=welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position==wasser }),
            kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=bauten))
        val z = runde1.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
            .tue(Auftrag(BAU,ecke=kueste,bau=HAFEN))
            .tue(Auftrag(VERBINDEN,1,10,fahrzeug=KUTSCHE))
        val plan = z.kapitelZugplan()
        assertEquals(mapOf(NAHRUNG to 6,LEHM to 1,ZIEGEL to 1,STAMM to 2,BRETTER to 2),plan.anfang)
        assertEquals(mapOf(1 to true,10 to false),plan.versorgung)
        assertTrue(plan.standortkosten.getValue(10).bedarf.isEmpty())
        assertTrue(z.kapitel!!.steghandel(a).stege.isEmpty())
        assertEquals(mapOf(NAHRUNG to 6,LEHM to 2,ZIEGEL to 2,BRETTER to 2,STAMM to 2),plan.bestand)
        assertTrue(plan.engpaesse.isEmpty())
        assertEquals(mapOf(BRETTER to 2,ZIEGEL to 2),z.planbarerVorrat(holzbau.keys))
        val gebaut = z.tue(Auftrag(BAU,feld=innen[4],bau=VIEHHOF))
        val nachher = gebaut.kapitelZugplan()
        val reich = gebaut.kapitel!!.reiche.getValue(a)
        assertEquals(mapOf(BRETTER to 4,ZIEGEL to 1),reich.bauaufwand)
        assertEquals(2,reich.vorgemerkt.single().menge)
        assertEquals(plan.anfang,nachher.anfang)
        assertEquals(0,nachher.bestand.getOrDefault(BRETTER,0))
        assertEquals(1,nachher.bestand[ZIEGEL])
        assertEquals(0,gebaut.planbarerVorrat(holzbau.keys)[BRETTER])
        assertThrows(Rohstoffmangel::class.java) { gebaut.tue(Auftrag(FUHRPARK,fahrzeug=KUTSCHE)) }
        assertThrows(IllegalArgumentException::class.java) { gebaut.tue(Auftrag(PAUSE,2)) }
        assertThrows(IllegalArgumentException::class.java) { gebaut.tue(Auftrag(AUTO_AUS,2)) }
        assertTrue(gebaut.kapitelsicht(b).kapitel!!.reiche.getValue(a).vorgemerkt.isEmpty())
        val ende = gebaut.tue(Auftrag(ENDE))
        assertEquals(nachher.bestand,ende.spieler.first().rohstoffe)
        assertTrue(ende.kapitel!!.reiche.getValue(a).vorgemerkt.isEmpty())
        assertTrue(ende.kapitel!!.bau(10).imBau)
        val folge=ende.tue(Auftrag(ENDE))
        assertEquals(10,folge.kapitel!!.steghandel(a).stege.single().id)
        assertEquals(stegbedarf,folge.kapitelZugplan().standortkosten.getValue(10).bedarf)
        assertEquals(true,folge.kapitelZugplan().versorgung[10])
    }

    @Test fun ferneGoldgrubeSammeltBisEineKutscheVomNeuenMarktSieErreicht() {
        val feld = hex.felder().first { mitte.ring(it)==8 }
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 7,STAMM to 7,BRETTER to 4,ZIEGEL to 2))
        val k = Kapitelstand(bauten=listOf(markt),nummer=2,reiche=mapOf(a to Reich(frei=mapOf(KUTSCHE to 2))))
        val z = basis.copy(kapitel=k,spieler=basis.spieler.take(1),alleinspiel=true,
            karte=welt.copy(vorkommen=listOf(RohstoffVorkommen(feld,VorkommensArt.GOLD)),
                gelaendefelder=welt.gelaendefelder.map { if(it.position==feld) it.copy(gelaende=GelaendeTyp.GEBIRGE) else it }))
        val bau = z.tue(Auftrag(BAU,bau=GOLDMINE,feld=feld))
        assertEquals(Goldereignis.ERRICHTET,bau.kapitel!!.reiche.getValue(a).goldmeldungen.single().art)
        assertEquals(0,bau.kapitelZugplan().grubengold[2])
        val start = bau.tue(Auftrag(ENDE))
        val fahrt = Auftrag(VERBINDEN,1,2,fahrzeug=KUTSCHE)
        assertThrows(IllegalArgumentException::class.java) { start.tue(fahrt) }
        assertEquals(1,start.kapitel!!.fehlendeKutschenreichweite(start.kapitel.bau(2)))
        assertEquals(1,start.kapitelZugplan().grubengold[2])
        assertNull(start.kapitelZugplan().bestand[GOLD])
        val alt = KapitelRegeln.anwenden(start,KapitelGebucht(a,start.zugStatus!!.zugId,Auftrag(ENDE)))
        assertEquals(0,alt.kapitel!!.bau(2).grubengold)
        val schritt = KapitelRegeln.schritt(start,start.auftrag(Auftrag(ENDE)))
        val ereignis = schritt.ereignisse.single() as KapitelGebucht
        val gespeichert = Json.encodeToString(KapitelGebucht.serializer(),ereignis)
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(start,Json.decodeFromString<KapitelGebucht>(gespeichert)))
        val fern = schritt.zustand.tue(Auftrag(ENDE))
        assertEquals(2,fern.kapitel!!.bau(2).grubengold)
        assertTrue(fern.kapitel!!.reiche.getValue(a).goldmeldungen.isEmpty())
        assertEquals(2L,fern.kapitel.spielergold())
        assertEquals(0,fern.planbarerVorrat(setOf(GOLD))[GOLD])
        assertNull(fern.spieler.first().rohstoffe[GOLD])
        assertNotNull(fern.abrissSperre(fern.kapitel.bau(2)))
        val nah = hex.felder().flatMap { it.ecken() }.first { mitte.gitterAbstand(it) in 3..7 && it.ring(feld) in 3..6 }
        val ausbau = fern.tue(Auftrag(BAU,bau=BAHNHOF,ecke=nah))
        assertEquals(0,ausbau.kapitel!!.fehlendeKutschenreichweite(ausbau.kapitel.bau(2)))
        assertEquals(3,ausbau.kapitelZugplan().grubengold[2])
        val verbunden = ausbau.tue(fahrt.copy(ziel=3)).tue(fahrt.copy(id=3))
        val baurunde = verbunden.kapitelZugplan()
        assertEquals(3,baurunde.grubengold[2])
        assertNull(baurunde.bestand[GOLD])
        val bereit = verbunden.tue(Auftrag(ENDE))
        assertTrue(bereit.kapitel!!.reiche.getValue(a).goldmeldungen.isEmpty())
        val plan = bereit.kapitelZugplan()
        assertEquals(0,plan.grubengold[2])
        assertEquals(4,plan.bestand[GOLD])
        val ende = bereit.tue(Auftrag(ENDE))
        assertEquals(4,ende.kapitel!!.bau(3).lager[GOLD])
        assertEquals(0,ende.kapitel.bau(2).grubengold)
        assertEquals(4L,ende.kapitel.gold.foerderung)
        assertEquals(Goldereignis.INTEGRIERT,ende.kapitel!!.reiche.getValue(a).goldmeldungen.single().art)
        val anschluss=requireNotNull(ende.kapitel!!.reiche.getValue(a).goldmeldungen.single().anschluss)
        assertEquals(nah,anschluss.pfad.first())
        assertTrue(anschluss.pfad.last() in feld.ecken())
        assertTrue(anschluss.standort.lager.isEmpty())
        // Nach der zusätzlichen Baurunde bleibt nur noch eine Ration für den ersten Markt.
        assertEquals(false,ende.kapitelZugplan().versorgung[3])
        val danach=ende.tue(Auftrag(ENDE))
        assertTrue(danach.kapitel!!.reiche.getValue(a).goldmeldungen.isEmpty())
        assertEquals(4,danach.spieler.first().rohstoffe[GOLD])
    }

    @Test fun grubengoldBleibtBeiPauseSchaedenOderPlatzmangelErhalten() {
        val ort = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 1,STAMM to 1,LEHM to 18))
        val mine = Bau(3,a,GOLDMINE,feld=angrenzendeFelder(mitte).first(),grubengold=3,pausiert=true)
        fun spiel(vararg bauten: Bau) = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=bauten.toList()))
        assertEquals(3,spiel(mine).kapitelZugplan().grubengold[3])
        assertEquals(3,spiel(ort,mine.copy(zerstoert=true,pausiert=false)).kapitelZugplan().grubengold[3])
        val z = spiel(ort,mine).tue(Auftrag(ENDE))
        assertEquals(1,z.kapitel!!.bau(3).grubengold)
        assertEquals(2,z.spieler.first().rohstoffe[GOLD])
        assertEquals(0L,z.kapitel.gold.foerderung)
        assertEquals(3L,z.kapitel.spielergold())
    }

    @Test fun beiVollemMarktLaeuftGoldWeiterUndBeideViehhofErtraegeWartenAufPlatz() {
        val innen = angrenzendeFelder(mitte)
        val aussen = ringFelder(mitte).first { mitte.ring(it)==2 }
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 6,STAMM to 1,LEHM to 10,BRETTER to 2,ZIEGEL to 1))
        val bauten = listOf(markt,
            Bau(42,a,GOLDMINE,feld=aussen),Bau(43,a,GOLDMINE,feld=innen[0]),Bau(54,a,GOLDMINE,feld=innen[1]),
            Bau(60,a,VIEHHOF,feld=innen[2]),Bau(81,a,VIEHHOF,feld=innen[3]),Bau(82,a,KOHLEMINE,feld=innen[4]))
        val z = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=bauten,nummer=90))
        val plan = z.kapitelZugplan()
        assertEquals(5,plan.bestand[GOLD])
        assertNull(plan.bestand[FLEISCH])
        assertNull(plan.bestand[WOLLE])
        assertTrue(plan.lagerengpaesse.isEmpty())
        for (id in listOf(60,81,82)) assertEquals(2,plan.rezepte.getValue(id).size)
        assertEquals(4,plan.ueberschuesse.getValue(1)[WOLLE])
        assertEquals(4,plan.ueberschuesse.getValue(1)[FLEISCH])
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(ENDE)) }
        val mitLager = z.tue(Auftrag(BAU,bau=LAGER,feld=innen[5]))
        val neu = mitLager.kapitelZugplan()
        assertTrue(neu.lagerengpaesse.isEmpty())
        assertEquals(4,neu.bestand[FLEISCH])
        assertEquals(4,neu.bestand[WOLLE])
        assertEquals(neu.bestand,mitLager.tue(Auftrag(ENDE)).spieler.first().rohstoffe)
    }

    @Test fun viehhofBrauchtProLaufZweiPlaetzeImEigenenNetz() {
        val innen = angrenzendeFelder(mitte)
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 6,LEHM to 14))
        val fern = Bau(2,a,BAHNHOF,ecke=KartenEcke(10,0),lager=mapOf(NAHRUNG to 2,STAMM to 1))
        val hof = Bau(3,a,VIEHHOF,feld=innen[0])
        val foerster = Bau(4,a,FOERSTER,feld=ringFelder(mitte).first { mitte.ring(it)==2 })
        val z = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=listOf(markt,fern,hof,foerster)))
        val plan = z.kapitelZugplan()
        assertEquals(2,plan.rezepte.getValue(3).size)
        assertEquals(3,plan.ueberschuesse.getValue(1).values.sum())
        val teilweise = z.tue(Auftrag(FREIGEBEN,1,geben=LEHM,menge=2)).kapitelZugplan()
        assertEquals(1,teilweise.ueberschuesse.getValue(1).values.sum())
        for (w in listOf(FLEISCH,WOLLE))
            assertEquals(2,teilweise.bestand.getValue(w)+teilweise.ueberschuesse.getValue(1).getOrDefault(w,0))
        val verbunden = z.tue(Auftrag(VERBINDEN,1,2,fahrzeug=KUTSCHE))
        val voll = verbunden.kapitelZugplan()
        assertEquals(2,voll.bestand[FLEISCH])
        assertEquals(2,voll.bestand[WOLLE])
        assertTrue(voll.lagerengpaesse.isEmpty())
        assertEquals(voll.bestand,verbunden.tue(Auftrag(ENDE)).spieler.first().rohstoffe)
    }

    @Test fun einheitenStehenAufDerGewaehltenEckeUndVerplanenErtraege() {
        val innen = angrenzendeFelder(mitte)
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 5,STAMM to 1))
        val bauten = listOf(markt, Bau(2,a,VIEHHOF,feld=innen[0]), Bau(3,a,EISENMINE,feld=innen[1]))
        val k = basis.kapitel!!.copy(standard=ROHSTOFF,bauten=bauten)
        val ziel = benachbarteEcken(mitte).last()
        val ritter = Auftrag(EINHEIT,1,ecke=ziel,fahrzeug=RITTER)
        assertThrows(IllegalArgumentException::class.java) { basis.copy(kapitel=k).tue(ritter) }
        val z = basis.copy(kapitel=k.copy(gold=k.gold.copy(entdeckt=true)))
        assertThrows(IllegalArgumentException::class.java) { z.tue(ritter.copy(ecke=KartenEcke(6,0))) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(ritter.copy(fahrzeug=PANZER)) }
        val schritt = KapitelRegeln.schritt(z,z.auftrag(ritter))
        val trupp = schritt.zustand
        val ereignis = schritt.ereignisse.single() as KapitelGebucht
        val format = KapitelGebucht.serializer()
        fun laden(text: String) = KapitelRegeln.anwenden(z,Json.decodeFromString(format,text))
        assertEquals(trupp,laden(Json.encodeToString(format,ereignis)))
        val alt = Json.encodeToString(format,ereignis.copy(aufNachbarecke=false))
        assertFalse("aufNachbarecke" in alt)
        assertEquals(mitte,laden(alt).kapitel!!.truppen.single().ecke)
        assertEquals(ziel,trupp.kapitel!!.truppen.single().ecke)
        assertEquals(KartenKante.zwischen(mitte,ziel),trupp.kapitel!!.truppen.single().kante)
        val feind = z.copy(kapitel=z.kapitel!!.copy(kriege=listOf(Krieg(a,b)),truppen=listOf(Truppe(8,b,RITTER,ziel))))
        assertFalse(ziel in feind.aufstellecken(mitte))
        assertThrows(IllegalArgumentException::class.java) { feind.tue(ritter) }
        assertEquals(RITTER.truppenkosten,trupp.kapitel!!.reiche.getValue(a).bauaufwand)
        assertEquals(1,trupp.tue(Auftrag(ENDE)).spieler.first().rohstoffe[WOLLE])
        val modern = markt.copy(modern=true,lager=PANZER.truppenkosten)
        val panzer = basis.copy(kapitel=k.copy(standard=GOLDSTANDARD,bauten=listOf(modern)))
            .tue(ritter.copy(fahrzeug=PANZER))
        assertEquals(PANZER,panzer.kapitel!!.truppen.single().mittel)
        assertEquals(ziel,panzer.kapitel!!.truppen.single().ecke)
        assertTrue(panzer.spieler.first().rohstoffe.isEmpty())
    }

    @Test fun tauschMitErtraegenUndKaufangebotBuchenDieRichtigenSeiten() {
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 4,STAMM to 2))
        val werk = Bau(3,a,SCHREINER,feld=angrenzendeFelder(mitte).first())
        val anderer = Bau(2,b,BAHNHOF,ecke=KartenEcke(10,0),lager=mapOf(ZIEGEL to 3))
        val k = basis.kapitel!!.copy(standard=ROHSTOFF,bauten=listOf(markt,werk,anderer))
        val z = basis.copy(kapitel=k)
        val kauf = Auftrag(ANGEBOT,nehmen=ZIEGEL,gegenmenge=2,betrag=Geld.cent(125))
        assertThrows(IllegalArgumentException::class.java) { z.tue(kauf) }
        val tausch = Auftrag(ANGEBOT,geben=BRETTER,menge=2,nehmen=ZIEGEL,gegenmenge=1)
        assertThrows(IllegalArgumentException::class.java) { z.tue(tausch.copy(nehmen=BRETTER)) }
        val getauscht = z.tue(tausch).tue(Auftrag(ENDE)).tue(Auftrag(ANNEHMEN,10))
        assertEquals(2,getauscht.spieler.last().rohstoffe[BRETTER])
        assertEquals(1,getauscht.spieler.first().rohstoffe[ZIEGEL])
        val fiat = z.copy(kapitel=k.copy(standard=FIAT),spieler=listOf(Spieler(a,"Anna",geldkonto=Geld.mark(2)),z.spieler.last()))
        val bezahlt = fiat.tue(kauf).tue(Auftrag(ENDE)).tue(Auftrag(ANNEHMEN,10))
        assertEquals(Geld.cent(125),bezahlt.kapitelZugplan().geldsaldo)
        assertEquals(Geld.cent(75),bezahlt.spieler.first().geldkonto)
        assertEquals(Geld.cent(125),bezahlt.spieler.last().geldkonto)
        assertEquals(2,bezahlt.spieler.first().rohstoffe[ZIEGEL])
        assertEquals(1,bezahlt.spieler.last().rohstoffe[ZIEGEL])
    }

    @Test fun bauvorratZaehltNurErreichbareLager() {
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(BRETTER to 1,ZIEGEL to 1))
        val anderer = Bau(2,a,BAHNHOF,ecke=KartenEcke(6,0),lager=mapOf(BRETTER to 1))
        val z = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=listOf(markt,anderer)))
        val bau = Auftrag(BAU,feld=angrenzendeFelder(mitte).first(),bau=VIEHHOF)
        assertEquals(1,z.planbarerVorrat(holzbau.keys)[BRETTER])
        assertEquals(1,assertThrows(Rohstoffmangel::class.java) { z.tue(bau) }.verfuegbar)
        val verbunden = z.tue(Auftrag(VERBINDEN,1,2,fahrzeug=KUTSCHE))
        assertEquals(2,verbunden.planbarerVorrat(holzbau.keys)[BRETTER])
        assertEquals(0,verbunden.tue(bau).planbarerVorrat(holzbau.keys)[BRETTER])
    }

    @Test fun zugplanVerarbeitetNurGewaehlteLaeufeUndWirdNachDemZugGeleert() {
        val markt = Bau(1,a,BAHNHOF,ecke=mitte,lager=mapOf(NAHRUNG to 3, STAMM to 3))
        val werk = Bau(3,a,SCHREINER,feld=angrenzendeFelder(mitte).first())
        val z = basis.copy(kapitel=basis.kapitel!!.copy(standard=ROHSTOFF,bauten=listOf(markt,werk)))
        val auftrag = Auftrag(VERARBEITEN,3,geben=SCHREINER.rezepte.single().zutat)
        val manuell = z.tue(auftrag)
        val plan = manuell.kapitelZugplan()
        assertEquals(1,plan.rezepte.getValue(3).size)
        assertEquals(mapOf(NAHRUNG to 2, STAMM to 1, BRETTER to 2),plan.bestand)
        assertEquals(markt,manuell.kapitel!!.bau(1))
        assertTrue(manuell.kapitelsicht(b).kapitel!!.reiche.getValue(a).manuell.isEmpty())
        val ende = manuell.tue(Auftrag(ENDE))
        assertEquals(plan.bestand,ende.kapitel!!.bau(1).lager.filterValues { it>0 })
        assertTrue(ende.kapitel!!.reiche.getValue(a).manuell.isEmpty())
        val aus = manuell.tue(Auftrag(LAUF_ZURUECK,3))
        assertTrue(aus.kapitelZugplan().rezepte.isEmpty())
        assertEquals(z.kapitelZugplan(),aus.tue(Auftrag(AUTO_AN,3)).kapitelZugplan())
        assertTrue(runCatching { z.tue(auftrag.copy(geben=GOLD)) }.isFailure)
        assertTrue(runCatching { z.tue(auftrag.copy(id=1)) }.isFailure)
    }
}
