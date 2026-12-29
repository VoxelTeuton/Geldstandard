package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class EigenversorgungTest {
    private val ich = SpielerId("A")
    private val ecke = KartenEcke(0,0)
    private val innen = angrenzendeFelder(ecke)
    private val hex = KartenHexagon(radius=8)
    private val welt = Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val markt = Bau(1,ich,BAHNHOF,ecke=ecke,lager=mapOf(LEHM to 18,STAMM to 2))
    private val acker = Bau(2,ich,ACKERBAU,feld=innen[0])
    private val brauer = Bau(3,ich,BRAUEREI,feld=innen[1])
    private val foerster = Bau(5,ich,FOERSTER,feld=hex.felder().first { ecke.ring(it)==2 })
    private fun spiel(vararg bauten: Bau, reich: Reich=Reich(), fahrten: List<Fahrt> = emptyList()) =
        SpielZustand(spieler=listOf(Spieler(ich,"Anna")),karte=welt,alleinspiel=true,
            aktiverSpieler=ich,zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            kapitel=Kapitelstand(bauten=bauten.toList(),reiche=mapOf(ich to reich),fahrten=fahrten))

    private fun SpielZustand.ende(): SpielZustand {
        val schritt = KapitelRegeln.schritt(this,auftrag(Auftrag(ENDE)))
        val beleg = schritt.ereignisse.single() as KapitelGebucht
        val gespeichert = Json.encodeToString(KapitelGebucht.serializer(),beleg)
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,Json.decodeFromString<KapitelGebucht>(gespeichert)))
        assertEquals(kapitelZugplan().bestand,schritt.zustand.spieler.first().rohstoffe)
        assertTrue(schritt.zustand.kapitel!!.bauten.all { it.lager.values.sum()<=it.platz && it.lager.values.all { n -> n>=0 } })
        return schritt.zustand
    }

    @Test fun kutscheVerbindetNeuenMarktOhneDemSchreinerDenLetztenStammZuNehmen() {
        val lager=mapOf(NAHRUNG to 6,ZIEGEL to 1)
        val schreiner=Bau(2,ich,SCHREINER,feld=innen[0])
        val holz=Bau(3,ich,FOERSTER,feld=innen[1])
        val start=spiel(markt.copy(lager=lager),schreiner,holz,foerster.copy(pausiert=true))
        val z=start.copy(kapitel=start.kapitel!!.copy(nummer=10))
        fun SpielZustand.buche(a: Auftrag)=KapitelRegeln.schritt(this,auftrag(a)).zustand
        val auftrag=Auftrag(BAU,ecke=KartenEcke(8,0),bau=BAHNHOF)
        val schrittBau=KapitelRegeln.schritt(z,z.auftrag(auftrag))
        val bau=schrittBau.zustand
        val beleg=schrittBau.ereignisse.single() as KapitelGebucht
        assertTrue(beleg.standortAbFolgerunde)
        assertEquals(bau,KapitelRegeln.anwenden(z,beleg))
        val alt=KapitelRegeln.anwenden(z,beleg.copy(standortAbFolgerunde=false))
        assertFalse(alt.kapitel!!.bau(10).imBau)
        val fortgesetztBau=bau.buche(Auftrag(BAU_PAUSIEREN,0)).buche(Auftrag(BAU_FORTSETZEN,0))
        assertTrue(fortgesetztBau.kapitel!!.bauten.last().imBau)
        assertEquals(listOf(Ertragsbindung(null,BRETTER,2)),bau.kapitel!!.reiche.getValue(ich).vorgemerkt)
        for ((von,nach) in listOf(1 to 10,10 to 1)) {
            val schritt=KapitelRegeln.schritt(bau,bau.auftrag(Auftrag(VERBINDEN,von,nach,fahrzeug=Fahrzeug.KUTSCHE)))
            val verbunden=schritt.zustand
            assertEquals(verbunden,KapitelRegeln.anwenden(bau,schritt.ereignisse.single()))
            val k=verbunden.kapitel!!
            assertEquals(setOf(1),k.netz(k.bau(1)))
            assertEquals(nach,k.fahrten.single().nach)
            assertFalse(k.bau(10).versorgt)
            assertTrue(k.bau(10).imBau)
            assertEquals(20,k.bau(10).platz)
            assertEquals(listOf(1,10),k.lager(ich,1).map { it.id })
            assertEquals(listOf(10,1),k.lager(ich,10).map { it.id })
            assertTrue(k.standortkosten(ich).getValue(10).bedarf.isEmpty())
            val plan=verbunden.kapitelZugplan()
            assertEquals(mapOf(1 to true,10 to false),plan.versorgung)
            assertEquals(1,plan.rezepte[2]?.size)
            assertEquals(0,plan.bestand.getOrDefault(BRETTER,0))
            assertThrows(IllegalArgumentException::class.java) { verbunden.buche(Auftrag(PAUSE,2)) }

            val pause=verbunden.buche(Auftrag(BAU_PAUSIEREN,1))
            assertTrue(pause.kapitel!!.fahrten.isEmpty())
            val fortgesetzt=pause.buche(Auftrag(BAU_FORTSETZEN,0))
            assertEquals(plan.versorgung,fortgesetzt.kapitelZugplan().versorgung)
            val ende=fortgesetzt.ende()
            assertFalse(ende.kapitel!!.bau(10).imBau)
            assertEquals(20,ende.kapitel!!.bau(10).platz)
            assertEquals(setOf(1,10),ende.kapitel!!.netz(ende.kapitel!!.bau(1)))
            assertTrue(ende.kapitelZugplan().versorgung.values.all { it })

            val nachschub=verbunden.buche(Auftrag(PAUSE,foerster.id))
            assertEquals(mapOf(1 to true,10 to false),nachschub.kapitelZugplan().versorgung)
            nachschub.ende()
        }
    }

    @Test fun lagerAmNeuenStegIstErreichbarOhneVersorgungOderDurchfahrt() {
        val steg=markt.copy(typ=HAFEN)
        val neu=steg.copy(id=2,ecke=KartenEcke(8,0),imBau=true,versorgt=false,lager=emptyMap())
        val fern=steg.copy(id=3,ecke=KartenEcke(12,0),lager=emptyMap())
        val z=spiel(steg,neu,fern,fahrten=listOf(Fahrt(1,2,Fahrzeug.SEGELBOOT),Fahrt(2,3,Fahrzeug.KUTSCHE)))
        val k=requireNotNull(z.kapitel)
        assertEquals(listOf(1,2),k.lager(ich,1).map { it.id })
        assertEquals(listOf(1),k.lager(ich,1,lagerImBau=false).map { it.id })
        assertEquals(setOf(1),k.netz(steg))
        assertTrue(k.truppentypenAm(neu).isEmpty())
        val auftrag=Auftrag(EINHEIT,neu.id,fahrzeug=Fahrzeug.PYROMANE,ecke=KartenEcke(10,0))
        val fehler=assertThrows(IllegalArgumentException::class.java) { KapitelRegeln.schritt(z,z.auftrag(auftrag)) }
        assertTrue(fehler.message.orEmpty().contains("nächsten Runde"))
        assertEquals(listOf(neu),k.copy(fahrten=emptyList()).lager(ich,2))
        fun SpielZustand.umlagern(von: Int,nach: Int): SpielZustand {
            val schritt=KapitelRegeln.schritt(this,auftrag(Auftrag(UMLAGERN,von,nach,geben=LEHM,menge=4)))
            assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
            return schritt.zustand
        }
        val ein=z.umlagern(1,2)
        assertEquals(4,ein.kapitel!!.bau(2).bestand(LEHM))
        assertFalse(ein.kapitel!!.bau(2).versorgt)
        assertEquals(steg.lager,ein.umlagern(2,1).kapitel!!.bau(1).lager)
    }

    @Test fun marktplatzUndStegVerbrauchenIhreFixkostenNurVollstaendig() {
        val steg = markt.copy(typ=HAFEN)
        val lager = mapOf(NAHRUNG to 2, STAMM to 3)
        assertEquals(mapOf(NAHRUNG to 1, STAMM to 2),spiel(markt.copy(lager=lager)).ende().spieler.single().rohstoffe)
        assertEquals(mapOf(NAHRUNG to 2, STAMM to 1),spiel(steg.copy(lager=lager)).ende().spieler.single().rohstoffe)
        assertTrue(spiel(steg.copy(lager=mapOf(STAMM to 2))).ende().kapitel!!.bau(1).versorgt)
        for (ort in listOf(markt.copy(lager=mapOf(NAHRUNG to 1)),markt.copy(lager=mapOf(STAMM to 1)),
            steg.copy(lager=mapOf(NAHRUNG to 2,STAMM to 1)))) {
            val ende = spiel(ort).ende()
            assertFalse(ende.kapitel!!.bau(1).versorgt)
            assertEquals(ort.lager,ende.spieler.single().rohstoffe)
        }
    }

    @Test fun grossmarktplatzBrauchtZweiNahrungUndDreiStaemmeAbDemAusbau() {
        val gross = markt.copy(typ=GROSSBAHNHOF,lager=mapOf(NAHRUNG to 2,STAMM to 3))
        val z = spiel(gross)
        assertEquals(gross.lager,z.kapitelZugplan().standortkosten.getValue(gross.id).bedarf)
        val ende = z.ende()
        assertTrue(ende.kapitel!!.bau(gross.id).versorgt)
        assertTrue(ende.spieler.single().rohstoffe.isEmpty())
        for (knapp in listOf(gross.lager+(NAHRUNG to 1),gross.lager+(STAMM to 2))) {
            val ohne = spiel(gross.copy(lager=knapp)).ende()
            assertFalse(ohne.kapitel!!.bau(gross.id).versorgt)
            assertEquals(knapp,ohne.spieler.single().rohstoffe)
        }
        val alt = KapitelGebucht(ich,1,Auftrag(ENDE),eigenversorgung=true,stammverbrauch=true)
        assertEquals(mapOf(STAMM to 3),KapitelRegeln.anwenden(z,alt).spieler.single().rohstoffe)
        assertEquals(GROSSBAHNHOF.verbrauch,gross.copy(modern=true).fixkosten())
    }

    @Test fun unversorgterStegLoestKeineNahrungswarnungAmVersorgtenMarktAus() {
        val steg = Bau(4,ich,HAFEN,ecke=KartenEcke(10,0))
        val z = spiel(markt.copy(lager=emptyMap()),acker,brauer,foerster,steg,
            fahrten=listOf(Fahrt(1,4,Fahrzeug.KUTSCHE)))
        val plan = z.kapitelZugplan()
        assertEquals(mapOf(1 to true,4 to false),plan.versorgung)
        assertEquals(Versorgungsluecke(setOf(1,4),STAMM,3,1,0,0),plan.engpaesse.single())
        z.ende()
    }

    @Test fun gespeicherteZuegeOhneStammverbrauchBleibenUnveraendert() {
        for (typ in listOf(BAHNHOF,HAFEN)) {
            val z = spiel(markt.copy(typ=typ,lager=mapOf(NAHRUNG to 1,STAMM to 2)))
            val alt = KapitelGebucht(ich,1,Auftrag(ENDE),eigenversorgung=true)
            val text = Json.encodeToString(KapitelGebucht.serializer(),alt)
            assertFalse("stammverbrauch" in text)
            val ende = KapitelRegeln.anwenden(z,Json.decodeFromString<KapitelGebucht>(text))
            assertEquals(mapOf(STAMM to 2),ende.spieler.single().rohstoffe)
        }
        val z = spiel(markt.copy(lager=mapOf(NAHRUNG to 1,STAMM to 1)),Bau(2,ich,SCHREINER,feld=innen[0]))
        val kauf = Auftrag(FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)
        assertThrows(Rohstoffmangel::class.java) { KapitelRegeln.schritt(z,z.auftrag(kauf)) }
        val alt = KapitelRegeln.anwenden(z,KapitelGebucht(ich,1,kauf,planbarerBau=true,eigenversorgung=true))
        assertEquals(1,alt.kapitel!!.reiche.getValue(ich).vorgemerkt.single().menge)
        val tausch = Auftrag(ANGEBOT,geben=BRETTER,nehmen=ZIEGEL)
        assertThrows(Rohstoffmangel::class.java) { KapitelRegeln.schritt(z,z.auftrag(tausch)) }
        val angebot = KapitelRegeln.anwenden(z,KapitelGebucht(ich,1,tausch,eigenversorgung=true))
        assertEquals(tausch,angebot.kapitel!!.angebote.single().angebot)
    }

    @Test fun vollesLagerVersorgtSichOhneZwischenlagerUndOhneAnfangsration() {
        for (n in 0..1) {
            val vorrat = mapOf(LEHM to 20-n,NAHRUNG to n).filterValues { it>0 }
            val z = spiel(markt.copy(lager=vorrat),acker,brauer,foerster)
            val plan = z.kapitelZugplan()
            assertEquals(setOf(1),plan.eigenversorgung)
            assertEquals(true,plan.versorgung[1])
            assertEquals(2,plan.rezepte[2]?.size)
            assertEquals(1,plan.rezepte[3]?.size)
            assertEquals(1,plan.rezepte[foerster.id]?.size)
            assertTrue(plan.engpaesse.isEmpty())
            assertTrue(plan.lagerengpaesse.isEmpty())
            assertEquals(vorrat,plan.bestand)
            assertEquals(n,z.planbarerVorrat(setOf(NAHRUNG))[NAHRUNG])
            val ende = z.ende().ende()
            assertTrue(ende.kapitel!!.bau(1).versorgt)
            assertEquals(vorrat,ende.spieler.single().rohstoffe)
        }
    }

    @Test fun volleGetreidebestaendeVersorgenDasNetzAberKeinenIsoliertenMarkt() {
        val zweiter = markt.copy(id=4,ecke=KartenEcke(10,0),lager=mapOf(GETREIDE to 20))
        val z = spiel(markt,brauer,zweiter,fahrten=listOf(Fahrt(1,4,Fahrzeug.KUTSCHE)))
        val plan = z.kapitelZugplan()
        assertTrue(plan.versorgung.values.all { it })
        assertEquals(2,plan.rezepte[3]?.size)
        assertEquals(16,plan.bestand[GETREIDE])
        assertNull(plan.bestand[NAHRUNG])
        z.ende()
        val getrennt = spiel(markt,brauer,zweiter).kapitelZugplan()
        assertTrue(getrennt.versorgung.values.none { it })
        assertEquals(20,getrennt.bestand[GETREIDE])
    }

    @Test fun einzelnerLaufWirdNichtDoppeltVerwendetUndVersorgtNurEinenMarkt() {
        val zweiter = markt.copy(id=4,ecke=KartenEcke(10,0))
        val z = spiel(markt,acker,brauer,zweiter,fahrten=listOf(Fahrt(1,4,Fahrzeug.KUTSCHE)))
        val plan = z.kapitelZugplan()
        assertEquals(mapOf(1 to true,4 to false),plan.versorgung)
        assertEquals(1,plan.rezepte[3]?.size)
        assertEquals(2,plan.rezepte[2]?.size)
        assertEquals(1,plan.engpaesse.single { it.ware==NAHRUNG }.ertrag)
        z.ende()
    }

    @Test fun nurErlaubteLaeufeUndKeineRueckwirkendeVersorgung() {
        val z = spiel(markt,acker,brauer)
        val alt = KapitelRegeln.anwenden(z,KapitelGebucht(ich,1,Auftrag(ENDE)))
        assertFalse(alt.kapitel!!.bau(1).versorgt)
        for (b in listOf(acker.copy(zerstoert=true),acker.copy(pausiert=true),acker.copy(imBau=true),
            acker.copy(erobert=1),acker.copy(feld=hex.felder().first { ecke.ring(it)==2 }))) {
            val plan = spiel(markt,b,brauer).kapitelZugplan()
            assertEquals(false,plan.versorgung[1])
            assertTrue(plan.rezepte.isEmpty())
        }
        val aus = spiel(markt,acker,brauer,reich=Reich(manuell=mapOf(3 to emptyList())))
        assertFalse(aus.ende().kapitel!!.bau(1).versorgt)
    }

    @Test fun baeckerLiefertVollenErtragUndAlteZuegeBleibenAbspielbar() {
        val z = spiel(markt,acker,brauer.copy(typ=WINDMUEHLE),Bau(4,ich,BAECKER,feld=innen[2]),foerster)
        val plan = z.kapitelZugplan()
        assertTrue(plan.versorgung.getValue(1))
        assertEquals(6,plan.rezepte.getValue(4).sumOf { it.ertrag.getValue(NAHRUNG) })
        assertEquals(mapOf(1 to mapOf(NAHRUNG to 5)),plan.ueberschuesse)
        assertEquals(markt.lager,plan.bestand)
        assertThrows(IllegalArgumentException::class.java) { z.ende() }
        val alt = KapitelGebucht(ich,1,Auftrag(ENDE),eigenversorgung=true,stammverbrauch=true)
        assertEquals(markt.lager,KapitelRegeln.anwenden(z,alt).spieler.single().rohstoffe)
    }

    private val a = markt.copy(lager=mapOf(LEHM to 20))
    private val b = a.copy(id=4,ecke=KartenEcke(10,0))
    private val vieh = acker.copy(typ=VIEHHOF)
    private val metzger = brauer.copy(typ=METZGER,feld=angrenzendeFelder(b.ecke!!).first())
    private val holz = foerster.copy(feld=innen[1])
    private val weg = listOf(Fahrt(a.id,b.id,Fahrzeug.KUTSCHE))

    @Test fun einFreierMetzgerlaufAmNachbarortVersorgtDenViehstandortEinmal() {
        val reich = Reich(manuell=mapOf(metzger.id to listOf(FLEISCH)))
        val leer = a.copy(lager=emptyMap())
        val nachbar = b.copy(lager=emptyMap())
        val z = spiel(nachbar,leer,vieh,metzger,holz,reich=reich,fahrten=weg)
        val plan = z.kapitelZugplan()
        assertEquals(mapOf(a.id to true,b.id to false),plan.versorgung)
        assertEquals(1,plan.rezepte.getValue(metzger.id).size)
        assertTrue(z.ende().kapitel!!.bau(a.id).versorgt)
        val alt = KapitelGebucht(ich,1,Auftrag(ENDE),eigenversorgung=true,stammverbrauch=true)
        assertFalse(KapitelRegeln.anwenden(z,alt).kapitel!!.bau(a.id).versorgt)
        for (ohne in listOf(spiel(leer,nachbar,vieh,metzger,holz),
            spiel(leer,nachbar,vieh,metzger.copy(pausiert=true),holz,fahrten=weg),
            spiel(leer,nachbar,vieh,metzger,holz,fahrten=weg,reich=Reich(manuell=mapOf(metzger.id to emptyList()))))) {
            assertTrue(ohne.kapitelZugplan().versorgung.values.none { it })
        }
    }

    @Test fun volleLagerBlockierenNurDasZugendeBisDieWollePlatzHat() {
        val z = spiel(a,b,vieh,metzger,holz,fahrten=weg)
        val plan = z.kapitelZugplan()
        assertTrue(plan.versorgung.values.all { it })
        assertTrue(plan.engpaesse.isEmpty())
        assertEquals(2,plan.rezepte.getValue(metzger.id).size)
        assertEquals(mapOf(a.id to mapOf(WOLLE to 2)),plan.ueberschuesse)
        assertEquals(2,z.planbarerVorrat(setOf(WOLLE),b.id)[WOLLE])
        assertEquals(mapOf(LEHM to 40),plan.bestand)
        val fehler = assertThrows(IllegalArgumentException::class.java) { z.ende() }
        assertTrue(fehler.message.orEmpty().contains("2 Wolle"))
        val frei = KapitelRegeln.schritt(z,z.auftrag(Auftrag(FREIGEBEN,b.id,geben=LEHM,menge=2))).zustand
        assertTrue(frei.kapitelZugplan().ueberschuesse.isEmpty())
        assertEquals(mapOf(LEHM to 38,WOLLE to 2),frei.ende().spieler.single().rohstoffe)
        val lager = Bau(6,ich,LAGER,feld=innen[2])
        assertEquals(2,spiel(a,b,vieh,metzger,holz,lager,fahrten=weg).ende().kapitel!!.bau(6).lager[WOLLE])
        val baustoffe = a.copy(lager=holzbau+(LEHM to 17))
        val start = spiel(baustoffe,b,vieh,metzger,holz,fahrten=weg)
        val vorher = start.copy(kapitel=start.kapitel!!.copy(nummer=6))
        assertThrows(IllegalArgumentException::class.java) { vorher.ende() }
        val bau = Auftrag(BAU,bau=LAGER,feld=lager.feld)
        val gebaut = KapitelRegeln.schritt(vorher,vorher.auftrag(bau)).zustand
        assertTrue(gebaut.kapitelZugplan().ueberschuesse.isEmpty())
        assertEquals(2,gebaut.ende().spieler.single().rohstoffe[WOLLE])
    }

    @Test fun dieVerarbeitungErreichtDenViehstandortAuchUeberEinenZwischenhalt() {
        val mitte = a.copy(id=6,ecke=KartenEcke(5,0))
        val routen = listOf(Fahrt(b.id,mitte.id,Fahrzeug.KUTSCHE),Fahrt(mitte.id,a.id,Fahrzeug.KUTSCHE))
        fun plan(fahrten: List<Fahrt>) = spiel(b,mitte,a,vieh,metzger,holz,fahrten=fahrten,
            reich=Reich(manuell=mapOf(metzger.id to listOf(FLEISCH)))).kapitelZugplan()
        val verbunden = plan(routen)
        assertEquals(setOf(a.id),verbunden.eigenversorgung)
        assertEquals(2,verbunden.ueberschuesse.values.sumOf { it.getOrDefault(WOLLE,0) })
        for (teil in routen) {
            val getrennt = plan(listOf(teil))
            assertFalse(getrennt.versorgung.getValue(a.id))
            assertTrue(getrennt.ueberschuesse.isEmpty())
        }
    }

    @Test fun verplanteWolleGehtDirektAnDenAbnehmerUndNurImEigenenNetz() {
        val fern = a.copy(id=7,ecke=KartenEcke(-10,0))
        val z = spiel(a,b,vieh,metzger,holz,fern,fahrten=weg)
        assertEquals(0,z.planbarerVorrat(setOf(WOLLE),fern.id)[WOLLE])
        val angebot = Auftrag(ANGEBOT,geben=WOLLE,menge=2,nehmen=BRETTER)
        val offen = KapitelRegeln.schritt(z,z.auftrag(angebot)).zustand
        assertThrows(IllegalArgumentException::class.java) { offen.ende() }
        val probe = Buchung(z)
        probe.verplane(mapOf(WOLLE to 2),b.id)
        val geliefert = z.copy(kapitel=probe.k)
        assertEquals(0,geliefert.planbarerVorrat(setOf(WOLLE),a.id)[WOLLE])
        assertTrue(geliefert.kapitelZugplan().ueberschuesse.isEmpty())
        assertEquals(mapOf(LEHM to 60),geliefert.ende().spieler.single().rohstoffe)
    }

    @Test fun verkaufAusVollemLagerLiefertNurDieTatsaechlichVerkaufteWolle() {
        val partner = SpielerId("B")
        val ziel = a.copy(id=8,besitzer=partner,ecke=KartenEcke(-10,0),lager=emptyMap())
        val start = spiel(a,b,vieh,metzger,holz,ziel,fahrten=weg)
        var z = start.copy(spieler=start.spieler+Spieler(partner,"Bert",geldkonto=Geld.mark(2)),
            kapitel=start.kapitel!!.copy(standard=Standard.GOLDSTANDARD,gold=Goldbilanz(bank=2),
                reiche=mapOf(ich to Reich(),partner to Reich())))
        val verkauf = Auftrag(DIREKTTAUSCH,partner=partner,geben=WOLLE,betrag=Geld.mark(1),
            unterschrift="AA",gegenzeichnung="BB")
        for (n in 1..2) {
            val schritt = KapitelRegeln.schritt(z,z.auftrag(verkauf))
            assertEquals(schritt.zustand,KapitelRegeln.anwenden(z,schritt.ereignisse.single()))
            z = schritt.zustand
            assertEquals(n,z.kapitel!!.bau(ziel.id).lager[WOLLE])
            assertEquals(2-n,z.planbarerVorrat(setOf(WOLLE))[WOLLE])
            if (n==1) assertThrows(IllegalArgumentException::class.java) { z.ende() }
        }
        assertTrue(z.kapitelZugplan().ueberschuesse.isEmpty())
        assertEquals(mapOf(LEHM to 40),z.ende().spieler.first().rohstoffe)
    }

    @Test fun beiKnappemGetreideKannDerBaeckerBeideMaerkteVersorgen() {
        val muehle = Bau(6,ich,WINDMUEHLE,feld=innen[2])
        val baecker = metzger.copy(id=7,typ=BAECKER)
        val z = spiel(markt,b.copy(lager=emptyMap()),acker,brauer,muehle,baecker,fahrten=weg)
        assertTrue(z.ende().kapitel!!.bauten.filter { it.ecke!=null }.all { it.versorgt })
    }

    @Test fun modernerStandortVerbrauchtAlleFixkostenOderGarKeine() {
        val bahnhof = markt.copy(modern=true,lager=mapOf(LEHM to 58,GETREIDE to 2))
        val kohle = Bau(4,ich,KOHLEMINE,feld=innen[2],modern=true)
        val ohneKohle = spiel(bahnhof,brauer)
        assertEquals(false,ohneKohle.kapitelZugplan().versorgung[1])
        assertEquals(bahnhof.lager,ohneKohle.ende().spieler.single().rohstoffe)
        val mitKohle = spiel(bahnhof,brauer,kohle)
        assertTrue(mitKohle.kapitelZugplan().versorgung.getValue(1))
        assertEquals(1,mitKohle.kapitelZugplan().ueberschuesse.getValue(1)[KOHLE])
        assertThrows(IllegalArgumentException::class.java) { mitKohle.ende() }
        assertEquals(2,mitKohle.kapitelZugplan().bestand[KOHLE])
    }

    @Test fun lkwBrauchtAuchFuerEigenbedarfDieselUndBuchtIhnNurEinmal() {
        val feld = hex.felder().first { ecke.ring(it)==4 }
        val diesel = lkwKosten(welt.landNachPosition,ecke,listOf(feld)).getValue(feld)
        val fern = brauer.copy(feld=feld,modern=true)
        fun mit(n: Int) = spiel(markt.copy(lager=mapOf(LEHM to 15-n,GETREIDE to 4,DIESEL to n,STAMM to 1)),fern,
            fahrten=listOf(Fahrt(1,3,Fahrzeug.LKW)))
        assertEquals(false,mit(diesel-1).kapitelZugplan().versorgung[1])
        val z = mit(diesel)
        assertEquals(diesel,z.kapitelZugplan().diesel[3])
        assertEquals(2,z.kapitelZugplan().rezepte[3]?.size)
        assertEquals(1,z.ende().spieler.single().rohstoffe[NAHRUNG])
    }
}
