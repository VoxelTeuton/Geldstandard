package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import org.junit.Assert.*
import org.junit.Test

class KapitelVerteidigungTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val ort=KartenEcke(0,0)
    private val hex=KartenHexagon(radius=9)
    private val welt=Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })

    private fun start(vorrat: Map<Rohstoff,Int>, ecke: KartenEcke?, panzer: Boolean=false, krieg: Boolean=true): SpielZustand {
        val markt=Bau(1,b,BAHNHOF,ecke=ort,lager=vorrat,modern=panzer)
        val ziel=ecke ?: KartenEcke(4,0)
        val hof=Bau(2,b,VIEHHOF,feld=angrenzendeFelder(ziel).first(),zerstoert=true)
        val truppe=Truppe(3,a,if (panzer) Fahrzeug.PANZER else Fahrzeug.RITTER,ziel,
            belagert=if (panzer) 1 else null,rest=2)
        val k=Kapitelstand(standard=if (panzer) Standard.GOLDSTANDARD else Standard.ROHSTOFF,
            nummer=5,reiche=mapOf(a to Reich(),b to Reich()),gold=Goldbilanz(entdeckt=true),
            kriege=if (krieg) listOf(Krieg(a,b)) else emptyList(),
            bauten=listOf(markt,hof,Bau(4,a,BAHNHOF,ecke=KartenEcke(14,0))),
            fahrten=if (ziel.x>4) listOf(Fahrt(1,2,Fahrzeug.KUTSCHE)) else emptyList(),
            truppen=if (ecke!=null) listOf(truppe) else emptyList())
        return SpielZustand(spieler=listOf(Spieler(b,"Bot",steuerung=SpielerSteuerung.BOT,rohstoffe=vorrat),Spieler(a,"Anna")),
            aktiverSpieler=b,zugStatus=ZugStatus(1,b,ZugPhase.Zug),karte=welt,kapitel=k)
    }

    private fun zug(vorrat: Map<Rohstoff,Int>, ecke: KartenEcke?, panzer: Boolean=false, krieg: Boolean=true): Kapitelstand {
        val sitzung=SpielSitzung(start(vorrat,ecke,panzer,krieg))
        assertTrue(sitzung.kapitelBotZug())
        return sitzung.zustand.kapitel!!
    }

    @Test fun ritterBefreienRingUndKutschenbetriebAberReparaturWartetAufFrieden() {
        for (e in listOf(KartenEcke(4,0),KartenEcke(8,0))) {
            val ende=zug(mapOf(NAHRUNG to 12,WOLLE to 2,EISEN to 2,BRETTER to 2,ZIEGEL to 1,STAMM to 1),e)
            assertEquals(b,ende.truppen.single().besitzer)
            assertEquals(e,ende.truppen.single().ecke)
            assertTrue(ende.bau(2).zerstoert)
            assertTrue(ende.von(b).any { it.typ==VIEHHOF && !it.zerstoert && ende.zugang(it)!=null })
        }
        val frieden=zug(mapOf(NAHRUNG to 5,BRETTER to 2,ZIEGEL to 1,STAMM to 1),null,krieg=false)
        assertFalse(frieden.bau(2).zerstoert)
    }
    @Test fun keineReparaturUnterFeindUndNachschubAnfordern() {
        val ende=zug(mapOf(BRETTER to 5,ZIEGEL to 4,NAHRUNG to 4,WOLLE to 1),KartenEcke(4,0))
        assertTrue(ende.bau(2).zerstoert)
        assertTrue(ende.angebote.any { it.von==b && it.angebot.nehmen==EISEN })
    }
    @Test fun ersatzLiegtJenseitsDesFeindmarschsUndBleibtAngeschlossen() {
        val lager=mapOf(BRETTER to 5,ZIEGEL to 3,NAHRUNG to 5,STAMM to 2)
        val start=start(lager,KartenEcke(2,0))
        fun mitProviant(n: Int): SpielZustand {
            val k=requireNotNull(start.kapitel)
            val proviant=mapOf(NAHRUNG to n)
            return start.copy(spieler=start.spieler.map { if (it.id==a) it.copy(rohstoffe=proviant) else it },
                kapitel=k.copy(bauten=k.bauten.map { if (it.besitzer==a) it.copy(lager=proviant) else it }))
        }
        val z=mitProviant(3)
        val gefahr=z.bedrohteEcken(b)
        assertTrue(angrenzendeFelder(ort).all { f -> f.ecken().all { it in gefahr } })
        val s=SpielSitzung(z)
        assertTrue(s.kapitelBotZug())
        val k=s.zustand.kapitel!!
        val ersatz=k.von(b).single { it.typ==VIEHHOF && !it.zerstoert }
        assertTrue(ersatz.feld!!.ecken().none { it in gefahr })
        assertEquals(1,k.zugang(ersatz)?.id)
        assertTrue(k.fahrten.any { it.nach==ersatz.id && it.mittel==Fahrzeug.KUTSCHE })
        assertTrue(k.bau(2).zerstoert)
        assertEquals(s.zustand,s.alsGespeichertesSpiel(7).aktuellerZustand())

        val eingeschlossen=SpielSitzung(mitProviant(20))
        assertTrue(eingeschlossen.kapitelBotZug())
        assertTrue(eingeschlossen.zustand.kapitel!!.von(b).none { it.id>=5 })
    }

    @Test fun unterlegenerBotBietetEigenesGoldAnUndWartetAufAnnahme() {
        val lager=mapOf(GOLD to 15,NAHRUNG to 2,STAMM to 1)
        val ende=zug(lager,KartenEcke(4,0))
        val vertrag=ende.vertraege.single()
        assertEquals(Vorgang.FRIEDENSANGEBOT,vertrag.art)
        assertEquals(a,vertrag.an)
        assertEquals(Goldauflage(b,1,5),vertrag.goldauflage)
        assertTrue(ende.feinde(a,b))
        assertTrue(ende.lieferungen.isEmpty())
        assertTrue(zug(lager,null).vertraege.isEmpty())
        assertTrue(zug(lager,KartenEcke(4,0),krieg=false).vertraege.isEmpty())
        assertEquals(Goldauflage(b,1,2),zug(mapOf(GOLD to 2),KartenEcke(4,0)).vertraege.single().goldauflage)
    }
    @Test fun botBietetOhneGoldWarenAnUndLiefertErstNachAnnahme() {
        val spiel=SpielSitzung(start(mapOf(LEHM to 8,MEHL to 8),KartenEcke(4,0)))
        assertTrue(spiel.kapitelBotZug())
        val k=spiel.zustand.kapitel!!
        val v=k.vertraege.single()
        assertEquals(Vorgang.FRIEDENSANGEBOT,v.art)
        assertEquals(b,v.von)
        assertEquals(a,v.an)
        assertEquals(Goldauflage(b,0,4,mapOf(LEHM to 1,MEHL to 1)),v.goldauflage)
        assertTrue(k.feinde(a,b))
        assertTrue(k.lieferungen.isEmpty())
        for (w in listOf(LEHM,MEHL)) {
            assertTrue(k.bau(1).bestand(w)>=4)
            assertEquals(0,k.bau(4).bestand(w))
        }
        fun buche(auftrag: Auftrag) = spiel.aktionAnwenden(spiel.zustand.auftrag(auftrag)).getOrThrow()
        buche(v.antwort(true))
        repeat(4) {
            buche(Auftrag(Vorgang.ENDE))
            assertTrue(spiel.kapitelBotZug())
            val stand=spiel.zustand.kapitel!!
            assertFalse(stand.feinde(a,b))
            assertEquals(it+1,stand.bau(4).bestand(LEHM))
            assertEquals(it+1,stand.bau(4).bestand(MEHL))
        }
        assertTrue(spiel.zustand.kapitel!!.lieferungen.isEmpty())
    }

    @Test fun warenNurImRohstoffstandardUndBeiBedrohungMitUeberschuss() {
        val lager=mapOf(LEHM to 6,MEHL to 6)
        val ziel=KartenEcke(4,0)
        assertTrue(zug(lager,null).vertraege.isEmpty())
        assertTrue(zug(lager,ziel,krieg=false).vertraege.isEmpty())
        assertTrue(zug(lager,ort,panzer=true).vertraege.isEmpty())
        assertTrue(zug(mapOf(NAHRUNG to 3,STAMM to 2,WOLLE to 1),ziel).vertraege.isEmpty())
        val rate=zug(lager+(GOLD to 1),ziel).vertraege.single().goldauflage!!
        assertEquals(Goldauflage(b,0,3,mapOf(LEHM to 1,MEHL to 1)),rate)
    }

    @Test fun botBeruecksichtigtErtraegeRueckstaendeUndOffeneAngebote() {
        val z=start(mapOf(LEHM to 5,WOLLE to 5,KOHLE to 10),KartenEcke(4,0))
        val c=SpielerId("C")
        val d=SpielerId("D")
        val reich=Reich(ertraege=List(5) { mapOf(MEHL to 2) })
        val lieferung=Friedenslieferung(5,Goldauflage(b,0,2,mapOf(LEHM to 2)),c,
            warenrueckstand=mapOf(LEHM to 1L))
        val angebot=Vertragsangebot(6,b,d,Vorgang.FRIEDENSANGEBOT,goldauflage=Goldauflage(b,0,4,mapOf(WOLLE to 1)))
        val k=z.kapitel!!.copy(reiche=mapOf(a to Reich(),b to reich,c to Reich(),d to Reich()),gold=Goldbilanz(),
            lieferungen=listOf(lieferung),vertraege=listOf(angebot),kriege=listOf(Krieg(a,b),Krieg(b,d)))
        val rate=z.copy(kapitel=k).friedensinitiative(b,k)!!.goldauflage
        assertEquals(Goldauflage(b,0,5,mapOf(MEHL to 1)),rate)
        val pause=k.copy(reiche=k.reiche+(b to reich.copy(friedensversuche=mapOf(a to z.rundenzähler))))
        assertNull(z.copy(kapitel=pause).friedensinitiative(b,pause))
    }

    private fun uebermacht(vorsprung: Int=1, waren: Map<Rohstoff,Int> = mapOf(LEHM to 6,MEHL to 6)): SpielZustand {
        val z=start(emptyMap(),null)
        val k=z.kapitel!!
        val ritter=List(vorsprung+1) { Truppe(5+it,b,Fahrzeug.RITTER,KartenEcke(12,0)) }
        val stand=k.copy(nummer=7+vorsprung,bauten=k.bauten.map { if (it.id==4) it.copy(lager=waren) else it },
            truppen=ritter+Truppe(6+vorsprung,a,Fahrzeug.RITTER,KartenEcke(14,0)))
        return z.copy(kapitel=stand,spieler=z.spieler.map { if (it.id==a) it.copy(rohstoffe=waren) else it })
    }

    @Test fun groessererRittervorsprungSteigertRateBisZurWirtschaftlichenGrenze() {
        for (vorsprung in listOf(1,2,3,4,8)) {
            val z=uebermacht(vorsprung,mapOf(LEHM to 10,MEHL to 10))
            val k=z.kapitel!!
            val ertrag=Reich(ertraege=List(5) { mapOf(LEHM to 2,MEHL to 2) })
            val stand=k.copy(reiche=k.reiche+(a to ertrag))
            val rate=z.copy(kapitel=stand).friedensinitiative(b,stand)!!.goldauflage!!
            assertEquals(5,rate.runden)
            assertEquals(minOf(vorsprung,4),rate.waren.values.sum())
            assertTrue(rate.waren.values.all { it in 1..2 })
        }
    }

    @Test fun beiKleinemKorbVerkuerztKnapperVorsprungDieLaufzeit() {
        val waren=mapOf(LEHM to 8)
        for (vorsprung in 1..4) {
            val z=uebermacht(vorsprung,waren)
            val rate=z.friedensinitiative(b,z.kapitel!!)!!.goldauflage
            assertEquals(Goldauflage(a,0,vorsprung,mapOf(LEHM to 1)),rate)
        }
    }

    @Test fun ueberlegenerBotFordertWarenUndErhaeltSieErstNachAnnahme() {
        val spiel=SpielSitzung(uebermacht(vorsprung=4))
        assertTrue(spiel.kapitelBotZug())
        val k=spiel.zustand.kapitel!!
        val v=k.vertraege.single()
        assertEquals(Vorgang.FRIEDENSANGEBOT,v.art)
        assertEquals(b,v.von)
        assertEquals(a,v.an)
        assertEquals(Goldauflage(a,0,3,mapOf(LEHM to 1,MEHL to 1)),v.goldauflage)
        assertTrue(k.feinde(a,b))
        assertTrue(k.lieferungen.isEmpty())
        assertTrue(k.friedenszusagen(b).isEmpty())
        assertTrue(k.friedenszusagen(a).isEmpty())
        fun buche(auftrag: Auftrag) = spiel.aktionAnwenden(spiel.zustand.auftrag(auftrag)).getOrThrow()
        buche(v.antwort(true))
        val frieden=spiel.zustand.kapitel!!
        assertFalse(frieden.feinde(a,b))
        assertEquals(b,frieden.lieferungen.single().empfaenger)
        assertEquals(0,frieden.bau(1).bestand(LEHM))
        repeat(3) { runde ->
            buche(Auftrag(Vorgang.ENDE))
            val stand=spiel.zustand.kapitel!!
            for (w in listOf(LEHM,MEHL)) {
                assertEquals(5-runde,stand.bau(4).bestand(w))
                assertEquals(1+runde,stand.bau(1).bestand(w))
            }
            if (runde<2) assertTrue(spiel.kapitelBotZug())
        }
        assertTrue(spiel.zustand.kapitel!!.lieferungen.isEmpty())
    }

    @Test fun abgelehnteForderungLaesstKriegBestehenUndBotWartetDreiRunden() {
        val spiel=SpielSitzung(uebermacht())
        assertTrue(spiel.kapitelBotZug())
        val v=spiel.zustand.kapitel!!.vertraege.single()
        spiel.aktionAnwenden(spiel.zustand.auftrag(v.antwort(false))).getOrThrow()
        repeat(3) { runde ->
            spiel.aktionAnwenden(spiel.zustand.auftrag(Auftrag(Vorgang.ENDE))).getOrThrow()
            assertTrue(spiel.kapitelBotZug())
            val k=spiel.zustand.kapitel!!
            assertTrue(k.feinde(a,b))
            assertTrue(k.lieferungen.isEmpty())
            assertEquals(6,k.bau(4).bestand(LEHM))
            if (runde<2) assertTrue(k.vertraege.isEmpty())
            else assertEquals(v.goldauflage,k.vertraege.single().goldauflage)
        }
    }

    @Test fun forderungNurBeiRitterueberzahlLieferbarenWarenUndZulaessigemFrieden() {
        val z=uebermacht()
        val k=z.kapitel!!
        fun pruefe(stand: Kapitelstand) = assertNull(z.copy(kapitel=stand).friedensinitiative(b,stand))
        pruefe(k.copy(truppen=k.truppen.drop(1)))
        pruefe(k.copy(truppen=k.truppen.map { if (it.id==5) it.copy(mittel=Fahrzeug.PYROMANE) else it }))
        pruefe(k.copy(truppen=k.truppen.drop(2)))
        pruefe(k.copy(bauten=k.bauten.map { it.copy(lager=mapOf(GOLD to 10,NAHRUNG to 2)) }))
        pruefe(k.copy(kriege=emptyList()))
        pruefe(k.copy(kriege=listOf(Krieg(b,a,international=true))))
        pruefe(k.copy(vertraege=listOf(Vertragsangebot(8,a,b,Vorgang.FRIEDENSANGEBOT))))
        for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT)) pruefe(k.copy(standard=standard))
    }

    @Test fun botWaehltLieferfaehigenGegnerNachVorsprungUndNaehe() {
        val z=uebermacht()
        val k=z.kapitel!!
        val c=SpielerId("C")
        val markt=Bau(8,c,BAHNHOF,ecke=KartenEcke(-12,0),lager=mapOf(LEHM to 8))
        val beide=k.copy(nummer=10,reiche=k.reiche+(c to Reich()),bauten=k.bauten+markt,
            kriege=listOf(Krieg(c,b),Krieg(a,b)))
        fun ziel(stand: Kapitelstand) = z.copy(kapitel=stand).friedensinitiative(b,stand)?.goldauflage?.zahler
        assertEquals(c,ziel(beide))
        assertEquals(a,ziel(beide.copy(bauten=k.bauten+markt.copy(lager=emptyMap()))))
        assertEquals(a,ziel(beide.copy(truppen=k.truppen+Truppe(9,c,Fahrzeug.RITTER,markt.ecke!!))))
    }

    @Test fun beiAkuterGefahrGehtEigenesAngebotTrotzRittermehrheitVor() {
        val z=uebermacht()
        val k=z.kapitel!!
        val gefahr=k.copy(truppen=k.truppen.map { if (it.besitzer==a) it.copy(ecke=ort) else it },
            bauten=k.bauten.map { if (it.besitzer==b && it.ecke!=null) it.copy(lager=mapOf(LEHM to 6)) else it })
        assertEquals(b,z.copy(kapitel=gefahr).friedensinitiative(b,gefahr)?.goldauflage?.zahler)
    }

    @Test fun mobilisiertBeiKriegserklaerungAberNichtImFrieden() {
        val lager=mapOf(NAHRUNG to 5,WOLLE to 2,EISEN to 2)
        assertEquals(Fahrzeug.RITTER,zug(lager,null).truppen.single().mittel)
        assertTrue(zug(lager,null,krieg=false).truppen.isEmpty())
    }
    @Test fun panzerEntsetztStandort() {
        val ende=zug(mapOf(STAHL to 3,DIESEL to 3),ort,panzer=true)
        assertEquals(b,ende.truppen.single().besitzer)
        assertEquals(ort,ende.truppen.single().ecke)
    }

    @Test fun eingeschlossenesEisenBleibtAuchBeiFehlenderAbwehrInDerRuine() {
        val lager=mapOf(NAHRUNG to 4,STAMM to 1,WOLLE to 1,BRETTER to 2,ZIEGEL to 2,FLEISCH to 4,FISCH to 2)
        val markt=Bau(1,b,BAHNHOF,ecke=ort,lager=lager)
        val feld=angrenzendeFelder(ort).first()
        val ruine=Bau(2,b,LAGER,feld=feld,lager=mapOf(EISEN to 2,WOLLE to 1,BRETTER to 2),zerstoert=true)
        val e=feld.ecken().first { it!=ort }
        val k=Kapitelstand(nummer=6,reiche=mapOf(a to Reich(),b to Reich()),gold=Goldbilanz(entdeckt=true),
            kriege=listOf(Krieg(a,b)),bauten=listOf(markt,ruine,Bau(3,a,BAHNHOF,ecke=KartenEcke(14,0))),
            truppen=listOf(Truppe(4,a,Fahrzeug.RITTER,e),Truppe(5,a,Fahrzeug.RITTER,KartenEcke(-4,0))))
        val spiel=SpielSitzung(SpielZustand(spieler=listOf(Spieler(b,"Bot",steuerung=SpielerSteuerung.BOT,
            rohstoffe=lager+mapOf(EISEN to 2,WOLLE to 2,BRETTER to 4)),Spieler(a,"Anna")),
            aktiverSpieler=b,zugStatus=ZugStatus(1,b,ZugPhase.Zug),karte=welt,kapitel=k))
        assertTrue(spiel.kapitelBotZug())
        val ende=spiel.zustand.kapitel!!
        assertTrue(ende.bau(2).zerstoert)
        assertEquals(2,ende.bau(2).bestand(EISEN))
        assertTrue(ende.truppen.none { it.besitzer==b })
    }

    private fun antwort(lager: Map<Rohstoff,Int>, rate: Goldauflage?, gegner: Int, eigene: Int=0,
                        feindort: KartenEcke=KartenEcke(14,0), betriebe: List<Bau> = emptyList()): Kapitelstand {
        val v=Vertragsangebot(3,a,b,Vorgang.FRIEDENSANGEBOT,goldauflage=rate)
        val truppen=List(gegner) { Truppe(4+it,a,Fahrzeug.RITTER,feindort) } +
            List(eigene) { Truppe(4+gegner+it,b,Fahrzeug.RITTER,ort) }
        val k=Kapitelstand(nummer=maxOf(4+truppen.size,1+(betriebe.maxOfOrNull { it.id } ?: 0)),
            reiche=mapOf(a to Reich(),b to Reich()),vertraege=listOf(v),
            kriege=listOf(Krieg(a,b)),bauten=listOf(Bau(1,b,BAHNHOF,ecke=ort,lager=lager),
                Bau(2,a,BAHNHOF,ecke=KartenEcke(14,0)))+betriebe,truppen=truppen,gold=Goldbilanz(entdeckt=true))
        val spiel=SpielSitzung(SpielZustand(spieler=listOf(Spieler(b,"Bot",steuerung=SpielerSteuerung.BOT,
            rohstoffe=lager),Spieler(a,"Anna")),aktiverSpieler=b,zugStatus=ZugStatus(1,b,ZugPhase.Zug),karte=welt,kapitel=k))
        assertTrue(spiel.kapitelBotZug())
        return spiel.zustand.kapitel!!
    }

    @Test fun beiGleichstandEntscheidenZerstoerungsgradUndMoeglicheVerstaerkung() {
        val lager=mapOf(GOLD to 8,BRETTER to 4,ZIEGEL to 2,STAMM to 1,NAHRUNG to 3,WOLLE to 1,EISEN to 1)
        val felder=angrenzendeFelder(ort).take(4)
        fun frieden(ruinen: Int, vorrat: Map<Rohstoff,Int>): Boolean {
            val betriebe=felder.mapIndexed { i,f -> Bau(10+i,b,LEHMINE,feld=f,zerstoert=i<ruinen) }
            val ende=antwort(vorrat,Goldauflage(b,2,1),gegner=1,eigene=1,betriebe=betriebe)
            return !ende.feinde(a,b)
        }
        assertFalse(frieden(1,lager-WOLLE))
        assertTrue(frieden(2,lager-WOLLE))
        assertFalse(frieden(2,lager))
        assertTrue(frieden(2,lager-ZIEGEL))
    }

    @Test fun stahlFuerWiederaufbauFehltBeimNaechstenPanzer() {
        fun akzeptiert(stahl: Int): Boolean {
            val lager=mapOf(GOLD to 8,STAHL to stahl,DIESEL to 2)
            val k=Kapitelstand(standard=Standard.GOLDSTANDARD,reiche=mapOf(a to Reich(),b to Reich()),
                bauten=listOf(Bau(1,b,BAHNHOF,ecke=ort,lager=lager,modern=true),
                    Bau(2,b,RAFFINERIE,feld=angrenzendeFelder(ort).first(),modern=true,zerstoert=true)),
                truppen=listOf(Truppe(3,a,Fahrzeug.PANZER,KartenEcke(4,0)),Truppe(4,b,Fahrzeug.PANZER,ort)))
            return k.akzeptiertFriedensforderung(a,Goldauflage(b,3,1))
        }
        // Fünf Stahl für die Raffinerie und drei für den Panzer.
        assertTrue(akzeptiert(7))
        assertFalse(akzeptiert(8))
    }

    @Test fun trotzUebermachtBleibenBaustoffeReserviertUndAusgefalleneErtraegeUngezaehlt() {
        val felder=angrenzendeFelder(ort)
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich(ertraege=List(5) { mapOf(BRETTER to 4) })),
            bauten=listOf(Bau(1,b,BAHNHOF,ecke=ort,lager=mapOf(BRETTER to 8,ZIEGEL to 3)),
                Bau(2,b,LAGER,feld=felder.first(),lagerstufe=2,zerstoert=true),
                Bau(3,b,SCHREINER,feld=felder.last(),zerstoert=true)),
            truppen=List(4) { Truppe(4+it,a,Fahrzeug.RITTER,KartenEcke(4,0)) })
        fun forderung(n: Int) = Goldauflage(b,0,2,mapOf(BRETTER to n))
        // Sechs Bretter für den Wiederaufbau. Der zerstörte Schreiner liefert keinen Nachschub.
        assertTrue(k.akzeptiertFriedensforderung(a,forderung(1)))
        assertFalse(k.akzeptiertFriedensforderung(a,forderung(2)))
    }

    @Test fun gleicherWarenkorbWirdErstBeiGenuegendGegnerischemVorsprungAkzeptiert() {
        val lager=mapOf(LEHM to 8,MEHL to 8)
        val rate=Goldauflage(b,0,2,mapOf(LEHM to 2,MEHL to 3))
        for (gegner in 0..6) {
            val ende=antwort(lager,rate,gegner,eigene=1)
            // Lehm braucht zwei Ritter Vorsprung, Mehl drei.
            assertEquals(gegner<4,ende.feinde(a,b))
            assertEquals(if (gegner<4) 0 else 3,ende.bau(2).bestand(MEHL))
        }
    }

    @Test fun ohneGegnerischeUebermachtNurFriedenOhneEigeneZahlung() {
        val lager=mapOf(GOLD to 12)
        assertTrue(antwort(lager,Goldauflage(b,1,1),2,2).feinde(a,b))
        assertTrue(antwort(lager,Goldauflage(b,1,1),1,2).feinde(a,b))
        assertFalse(antwort(lager,null,1,2).feinde(a,b))
        assertFalse(antwort(lager,Goldauflage(a,1,1),1,2).feinde(a,b))
    }

    @Test fun nachAbsageTrotzBedrohungKeinSofortigesEigenesZahlungsangebot() {
        val ende=antwort(mapOf(GOLD to 12),Goldauflage(b,4,1),gegner=1,feindort=KartenEcke(1,0))
        assertTrue(ende.feinde(a,b))
        assertTrue(ende.vertraege.isEmpty())
        assertTrue(ende.lieferungen.isEmpty())
    }

    @Test fun imGoldstandardZaehlenNurPanzerDerVertragspartnerUndFreieBestaende() {
        val c=SpielerId("C")
        val offen=Friedenslieferung(7,Goldauflage(b,2,2),c)
        val k=Kapitelstand(standard=Standard.GOLDSTANDARD,reiche=mapOf(a to Reich(),b to Reich(),c to Reich()),
            bauten=listOf(Bau(1,b,BAHNHOF,ecke=ort,lager=mapOf(GOLD to 12))),lieferungen=listOf(offen),
            truppen=listOf(Truppe(2,a,Fahrzeug.PANZER,ort),Truppe(3,a,Fahrzeug.RITTER,ort),
                Truppe(4,a,Fahrzeug.PYROMANE,ort),Truppe(5,c,Fahrzeug.PANZER,ort)))
        // Acht freie kg, ein Panzer Vorsprung, also zwei kg über beide Runden.
        assertTrue(k.akzeptiertFriedensforderung(a,Goldauflage(b,1,2)))
        assertFalse(k.akzeptiertFriedensforderung(a,Goldauflage(b,2,2)))
        val mehr=k.copy(truppen=k.truppen+Truppe(6,a,Fahrzeug.PANZER,ort))
        assertTrue(mehr.akzeptiertFriedensforderung(a,Goldauflage(b,2,2)))
    }

    @Test fun botPrueftJedeWareUndReserviertAuchDieZweiteRate() {
        for (menge in listOf(2,3)) {
            val rate=Goldauflage(b,0,2,mapOf(LEHM to menge,WOLLE to 5))
            val ende=antwort(mapOf(LEHM to 4,WOLLE to 10),rate,gegner=4)
            assertEquals(menge==3,ende.feinde(a,b))
            assertEquals(if (menge==2) 5 else 0,ende.bau(2).bestand(WOLLE))
            if (menge==2) assertEquals(5,ende.bau(1).bestand(WOLLE))
        }
    }

    @Test fun botAkzeptiertFinanzierbareRatenUndReserviertAuchSpaetereZahlungen() {
        for (rate in listOf(3,5)) {
            val ende=antwort(mapOf(GOLD to 12),Goldauflage(b,rate,3),gegner=4)
            assertEquals(rate==5,ende.feinde(a,b))
            assertEquals(if (rate==3) 3L else 0L,ende.goldvorrat(a))
            if (rate==3) assertEquals(6L,ende.lieferungen.single().offen)
        }
    }
}
