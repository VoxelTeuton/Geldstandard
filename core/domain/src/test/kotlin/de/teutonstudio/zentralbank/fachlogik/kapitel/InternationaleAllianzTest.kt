package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class InternationaleAllianzTest {
    private val a = SpielerId("A")
    private val b = SpielerId("B")
    private val c = SpielerId("C")
    private val d = SpielerId("D")
    private val e = SpielerId("E")
    private val ids = listOf(a,b,c,d,e)
    private val ziel = KartenEcke(6,0)
    private val basis = Kapitelstand(standard = Standard.GOLDSTANDARD, nummer = 10,
        reiche = ids.associateWith { Reich() },
        bauten = ids.mapIndexed { i,id -> Bau(i+1,id,BAHNHOF,ecke=KartenEcke(6*i,0)) },
        truppen = listOf(Truppe(7,a,PANZER,ziel,belagert=2,rest=1)),
        kriege = listOf(Krieg(a,b),Krieg(c,d),Krieg(c,a)))
    private fun start(k: Kapitelstand = basis) = SpielZustand(
        spieler = ids.map { Spieler(it,it.wert,steuerung=if (it==c || it==d) SpielerSteuerung.BOT else SpielerSteuerung.MENSCH) },
        aktiverSpieler=e, zugStatus=ZugStatus(1,e,ZugPhase.Zug),
        karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=9)), kapitel=k)

    private fun SpielZustand.buche(auftrag: Auftrag, wer: SpielerId = aktiverSpieler!!): SpielZustand {
        val schritt = KapitelRegeln.schritt(this,SpielAktion.Kapitel(wer,zugStatus!!.zugId,auftrag))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }

    @Test fun fairnessZaehltBeiErfolgreicherBelagerungAlleUebernommenenGebaeudeBeimSieger() {
        val mine = Bau(8,b,GOLDMINE,feld=angrenzendeFelder(ziel).first())
        val k = start(basis.copy(fairnessModus=true,bauten=basis.bauten+mine)).buche(Auftrag(ENDE)).kapitel!!
        assertEquals(Expansion(6),k.reiche.getValue(a).expansion)
        assertEquals(9,k.expansionsrisiko(a))
        assertEquals(0,k.expansionsrisiko(e))
    }

    @Test fun eroberungDesLetztenStandortsMeldetDieGrubenMitDemSiegerAlsBesitzer() {
        val mine=Bau(8,b,GOLDMINE,feld=angrenzendeFelder(ziel).first(),goldIntegriert=true)
        val k=start(basis.copy(bauten=basis.bauten+mine)).buche(Auftrag(ENDE)).kapitel!!
        assertFalse(k.bau(8).goldIntegriert)
        assertEquals(a,k.bau(8).besitzer)
        val bericht=k.reiche.getValue(a).kriegsbericht
        val sieg=bericht.first() as Kriegsereignis.Gebaeude
        assertEquals(Gebaeudeangriff.EROBERUNG,sieg.vorgang)
        assertEquals(listOf("Marktplatz № 2","Goldgrube № 8"),sieg.bauten)
        assertEquals(listOf(c,d),bericht.filterIsInstance<Kriegsereignis.Diplomatie>()
            .filter { it.vorgang==Kriegsverlauf.ALLIANZBEITRITT }.map { it.von })
        for (r in k.reiche.values) assertEquals(Goldmeldung(a,8,0,Goldereignis.EROBERT,feld=mine.feld),r.goldmeldungen.single())
    }

    @Test fun letzterStandortLoestGenauEineAllianzAus() {
        val ohneBelagerung = basis.copy(truppen=listOf(Truppe(7,a,PANZER,ziel)))
        var z = start(ohneBelagerung).copy(aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug))
        z = z.buche(Auftrag(BELAGERN,7,2))
        assertTrue(z.ausgeschiedeneSpieler.isEmpty())
        repeat(ids.size) { z = z.buche(Auftrag(ENDE)) }
        assertEquals(listOf(b),z.ausscheidensReihenfolge)
        val k = z.kapitel!!
        assertEquals(a,k.bau(2).besitzer)
        assertFalse(b in k.reiche)
        assertEquals(listOf(b),k.reiche.getValue(a).verdraengt)
        assertEquals(setOf(c,d),k.allianzGegen(a))
        assertEquals(2,k.kriege.size)
        assertTrue(k.feinde(c,a) && k.feinde(a,d) && k.verbuendet(c,d))
        assertFalse(k.feinde(c,d) || k.feinde(e,a))
        assertThrows(IllegalArgumentException::class.java) { z.buche(Auftrag(FRIEDEN,partner=c)) }
        val weiter = z.buche(Auftrag(ENDE))
        assertEquals(c,weiter.aktiverSpieler)
        assertTrue(weiter.kapitel!!.reiche.getValue(a).verdraengt.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { weiter.buche(Auftrag(KRIEG,partner=d)) }
    }

    @Test fun antwortBleibtPrivatUndWirdNurEinmalGebucht() {
        val z = start().buche(Auftrag(ENDE))
        val k = z.kapitel!!
        val aufruf = k.reiche.getValue(e).aufrufe.single()
        assertEquals(Allianzaufruf(a,b),aufruf)
        assertEquals(k,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),k)))
        assertTrue(z.kapitelsicht(a).kapitel!!.reiche.getValue(e).aufrufe.isEmpty())
        assertEquals(2,KapitelRegeln.aktionen(z,e).size)
        for (falsch in listOf(a,b,c,d)) {
            assertThrows(IllegalArgumentException::class.java) { z.buche(aufruf.antwort(true),falsch) }
        }
        for (ja in listOf(false,true)) {
            val neu = z.buche(aufruf.antwort(ja),e)
            assertEquals(z.zugStatus,neu.zugStatus)
            assertEquals(ja,neu.kapitel!!.feinde(a,e))
            assertEquals(ja,neu.kapitel.verbuendet(e,c))
            assertThrows(IllegalArgumentException::class.java) { neu.buche(aufruf.antwort(!ja),e) }
        }
        val aus = z.buche(Auftrag(AUFGEBEN))
        assertTrue(aus.kapitel!!.reiche.getValue(e).aufrufe.isEmpty())
    }

    @Test fun hauptbahnhofFriedenRitterUndWeitereStandorteSchuetzen() {
        val hbf = basis.bau(2).copy(typ=HAUPTBAHNHOF,modern=true)
        val truppe = basis.truppen.single()
        for (k in listOf(
            basis.copy(bauten=basis.bauten.map { if(it.id==2) hbf else it }),
            basis.copy(kriege=emptyList()),
            basis.copy(truppen=listOf(truppe.copy(mittel=RITTER))),
            basis.copy(truppen=listOf(truppe.copy(rest=2))),
        )) {
            val z = start(k).buche(Auftrag(ENDE))
            assertEquals(b,z.kapitel!!.bau(2).besitzer)
            assertTrue(z.ausgeschiedeneSpieler.isEmpty())
            assertTrue(z.kapitel.allianzGegen(a).isEmpty())
        }
        for (typ in listOf(HAUPTBAHNHOF,HAFEN,BAHNHOF)) {
            val neu = start(basis.copy(bauten=basis.bauten+hbf.copy(id=8,typ=typ,ecke=KartenEcke(0,6)))).buche(Auftrag(ENDE))
            assertEquals(a,neu.kapitel!!.bau(2).besitzer)
            assertTrue(neu.ausgeschiedeneSpieler.isEmpty())
            assertTrue(neu.kapitel.reiche.getValue(e).aufrufe.isEmpty())
        }
    }

    @Test fun ausgeschiedeneUndNeueVerbuendeteBelagernNichtWeiter() {
        val k = basis.copy(truppen=basis.truppen + listOf(
            Truppe(8,b,PANZER,KartenEcke(0,0),belagert=1,rest=1),
            Truppe(9,c,PANZER,KartenEcke(18,0),belagert=4,rest=1)))
        val neu = start(k).buche(Auftrag(ENDE))
        assertEquals(setOf(b),neu.ausgeschiedeneSpieler)
        assertEquals(d,neu.kapitel!!.bau(4).besitzer)
        assertTrue(neu.kapitel.truppen.all { it.belagert==null })
    }

    @Test fun wederSeparatfriedenNochAustrittOderVertragUeberDritte() {
        val alt = Vertragsangebot(10,a,c,FRIEDENSANGEBOT)
        val z = start(basis.copy(vertraege=listOf(alt))).buche(Auftrag(ENDE))
        assertTrue(z.kapitel!!.vertraege.isEmpty())
        for ((wer,gegner) in listOf(a to c,c to a)) {
            val zug = z.copy(aktiverSpieler=wer,zugStatus=ZugStatus(3,wer,ZugPhase.Zug))
            for (aktion in listOf(Auftrag(FRIEDEN,partner=gegner),Auftrag(FRIEDENSANGEBOT,partner=gegner),
                Auftrag(KRIEGSBEITRITT,partner=e,gegen=gegner),alt.antwort(true))) {
                assertThrows(IllegalArgumentException::class.java) { zug.buche(aktion) }
            }
            assertTrue(zug.kapitel!!.vertragsoptionen(wer,gegner).isEmpty())
            assertFalse(KapitelRegeln.aktionen(zug,wer).filterIsInstance<SpielAktion.Kapitel>()
                .any { it.auftrag.vorgang in setOf(FRIEDEN,FRIEDENSANGEBOT,KRIEGSBEITRITT) })
        }
    }

    private val krieg = basis.copy(kriege=listOf(Krieg(a,c,true),Krieg(a,d,true),Krieg(c,e)),
        bauten=basis.bauten.map { it.copy(typ=HAUPTBAHNHOF,modern=true) })

    @Test fun jedesMitgliedEinzelnBesiegenOhnePartieausscheiden() {
        val k = krieg.copy(truppen=listOf(
            Truppe(7,a,PANZER,KartenEcke(12,0),belagert=3,rest=1),
            Truppe(8,a,PANZER,KartenEcke(18,0),belagert=4,rest=2),
            Truppe(9,c,PANZER,KartenEcke(0,0),belagert=1,rest=1)))
        val z = start(k).buche(Auftrag(ENDE))
        val nachher = z.kapitel!!
        assertEquals(setOf(d),nachher.allianzGegen(a))
        assertTrue(nachher.feinde(c,e))
        assertNull(nachher.truppen.single { it.id==9 }.belagert)
        assertEquals(c,nachher.hauptstadt(c)?.besitzer)
        val ende = start(nachher).buche(Auftrag(ENDE))
        assertEquals(listOf(Krieg(c,e)),ende.kapitel!!.kriege)
        assertTrue(ende.ausgeschiedeneSpieler.isEmpty())
        assertEquals(krieg.hauptstadt(c),ende.kapitel.hauptstadt(c))
        assertEquals(krieg.hauptstadt(d),ende.kapitel.hauptstadt(d))
    }

    @Test fun angriffAufDenAngreiferBeendetNurSeinenAllianzkrieg() {
        val k = krieg.copy(truppen=listOf(Truppe(7,d,PANZER,KartenEcke(0,0),belagert=1,rest=1)),
            reiche=krieg.reiche + (e to Reich(aufrufe=listOf(Allianzaufruf(a,b)))))
        val z = start(k).buche(Auftrag(ENDE))
        assertEquals(listOf(Krieg(c,e)),z.kapitel!!.kriege)
        assertTrue(z.kapitel.reiche.getValue(e).aufrufe.isEmpty())
        assertTrue(z.ausgeschiedeneSpieler.isEmpty())
        assertEquals(a,z.kapitel.hauptstadt(a)?.besitzer)
    }

    @Test fun eigenerAllianzkriegDesBesiegtenBleibtUnberuehrt() {
        val k = krieg.copy(kriege=listOf(Krieg(a,c,true),Krieg(c,d,true)),
            truppen=listOf(Truppe(7,a,PANZER,KartenEcke(12,0),belagert=3,rest=1)),
            reiche=krieg.reiche + (e to Reich(aufrufe=listOf(Allianzaufruf(a,b)))))
        val z = start(k).buche(Auftrag(ENDE))
        assertEquals(listOf(Krieg(c,d,true)),z.kapitel!!.kriege)
        assertTrue(z.kapitel.reiche.getValue(e).aufrufe.isEmpty())
    }

    @Test fun letztesMitgliedOhneHauptbahnhofRuftBesiegteNichtZurueck() {
        val k = basis.copy(kriege=listOf(Krieg(a,b,true)))
        val z = start(k).buche(Auftrag(ENDE))
        assertEquals(setOf(b),z.ausgeschiedeneSpieler)
        assertTrue(z.kapitel!!.kriege.isEmpty())
        assertEquals(listOf(b),z.kapitel.reiche.getValue(a).verdraengt)
    }

    @Test fun zweiterAllianzkriegLoestDenErstenNichtAuf() {
        val z = start(basis.copy(kriege=basis.kriege+Krieg(c,d,true))).buche(Auftrag(ENDE))
        assertTrue(z.kapitel!!.allianzkrieg(c,d))
        assertEquals(setOf(c,d),z.kapitel.allianzGegen(a))
        assertFalse(z.kapitel.verbuendet(c,d))
    }
}
