package de.teutonstudio.zentralbank.fachlogik.regelwerk

import de.teutonstudio.zentralbank.fachlogik.ablauf.SpielAblauf
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.KartenAuswertung
import de.teutonstudio.zentralbank.fachlogik.engine.StandardSpielEngine
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.planung.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FuhrparkTest {
    private val id = SpielerId("Anna")
    private val ort = KartenEcke(0, 0)
    private val engine = StandardSpielEngine(false)
    private val plan = PhasenPlan(id, 1, ZugPhase.Zug, 0)
    private val weg = (0..8).map { KartenFeld(0, it / 2, if (it % 2 == 0) DreieckHaelfte.UNTEN else DreieckHaelfte.OBEN) }
    private val ziel = weg.last()

    private fun start(typ: BauteilTyp = BauteilTyp.FOERSTER): SpielZustand {
        val karte = Spielkarte(id = "land", name = "Landweg", hexagon = KartenHexagon(radius = 6),
            gitterringe = true, nahrungskette = true,
            gelaendefelder = weg.mapIndexed { i, feld ->
                GelaendeFeld(feld, when (i) {
                    2, 3 -> GelaendeTyp.GEBIRGE
                    8 -> GelaendeTyp.WALD
                    else -> GelaendeTyp.EBENE
                })
            },
            belegung = KartenBelegung(ecken = listOf(EckBelegung(ort, EckGebaeudeTyp.HAUPTBAHNHOF, id)),
                felder = listOf(FeldBelegung(ziel, FeldAnlage.Wirtschaftsregion(typ)))))
        return SpielZustand(spieler = listOf(Spieler(id, "Anna", rohstoffe = rohstoffe(
            NAHRUNG to 6, KOHLE to 6, DIESEL to 25, STAHL to 2, GETREIDE to 2)), Spieler(SpielerId("B"), "B")),
            karte = karte, zonenwirtschaftAktiv = true, lagerwirtschaft = Lagerwirtschaft(),
            zugStatus = ZugStatus(1, id, ZugPhase.Zug)).neuesRegelprofil()
    }

    private fun auswerten(s: SpielZustand, einstellung: Standortplan, vorlage: PhasenPlan = plan) =
        Einzelzug.auswerten(s, vorlage.copy(standortplaene = listOf(einstellung)), engine)

    private fun buchen(s: SpielZustand, auswertung: PlanAuswertung): SpielZustand {
        assertTrue(auswertung.konflikte.toString(), auswertung.konflikte.isEmpty())
        val historie = Json.decodeFromString<List<SpielEreignis>>(Json.encodeToString(auswertung.ereignisse))
        return SpielAblauf(s, historie).zustand
    }

    @Test fun antriebAbSofortOderErstAbFolgezugUndRueckwechsel() {
        val s = start()
        for (spaeter in listOf(false, true)) {
            val a = auswerten(s, Standortplan(ort, Lokantrieb.DIESEL, spaeter))
            val v = a.verlauf!!.bereiche.single().pflichten.single()
            assertEquals(if (spaeter) rohstoffe(NAHRUNG to 3, KOHLE to 3) else rohstoffe(NAHRUNG to 3, DIESEL to 6), v.bedarf)
            val gebucht = buchen(s, a)
            assertEquals(if (spaeter) 25 else 19, gebucht.spieler.first().rohstoffe[DIESEL])
            assertEquals(6, KartenAuswertung.verwaltungsStandorte(gebucht.karte!!, id).single().bedarf[DIESEL])
            val folge = gebucht.copy(zugStatus = ZugStatus(1, id, ZugPhase.Zug))
            val rueck = auswerten(folge, Standortplan(ort, Lokantrieb.DAMPF))
            assertEquals(3, rueck.verlauf!!.bereiche.single().pflichten.single().bedarf[KOHLE])
        }
    }

    @Test fun alleStandorteBehaltenNahrungUndHafenSchweroel() {
        for (typ in EckGebaeudeTyp.entries) {
            val grund = BauteilTyp.valueOf(typ.name).verbrauch
            assertEquals(grund - KOHLE + (DIESEL to 2 * grund.getValue(KOHLE)), Fuhrpark(Lokantrieb.DIESEL).bedarf(grund))
        }
    }

    @Test fun bergkanteZaehltDreiUndWasserUnterbrichtDieFahrt() {
        val land = start().karte!!.landNachPosition
        assertEquals(11, lkwKosten(land, ort, listOf(ziel))[ziel])
        assertTrue(lkwKosten(land - weg[4], ort, listOf(ziel)).isEmpty())
        val umweg = KartenHexagon(radius = 6).felder().associateWith { GelaendeTyp.EBENE } +
            weg.associateWith { GelaendeTyp.GEBIRGE }
        assertTrue(lkwKosten(umweg, ort, listOf(ziel)).getValue(ziel) < 1 + 8 * 3)
    }

    @Test fun lkwKostetEinmalStahlUndJeZugDieselUndKannWiederverwendetWerden() {
        val s = start()
        val fahrt = Standortplan(ort, Lokantrieb.DAMPF, ziele = listOf(ziel))
        val a = auswerten(s, fahrt)
        assertTrue(a.konflikte.toString(), a.konflikte.isEmpty())
        val gebucht = buchen(s, a)
        val bestand = gebucht.spieler.first().rohstoffe
        assertEquals(1, bestand[STAMM])
        assertEquals(14, bestand[DIESEL])
        assertNull(bestand[STAHL])
        assertEquals(1, KartenAuswertung.anschlussStaerke(gebucht.karte!!, ziel)[id])
        val folge = gebucht.copy(zugStatus = ZugStatus(1, id, ZugPhase.Zug))
        val zweiter = buchen(folge, Einzelzug.auswerten(folge, plan, engine))
        assertEquals(3, zweiter.spieler.first().rohstoffe[DIESEL])
        assertEquals(2, zweiter.spieler.first().rohstoffe[STAMM])
        val pause = buchen(folge, auswerten(folge, fahrt.copy(ziele = emptyList())))
        assertEquals(14, pause.spieler.first().rohstoffe[DIESEL])
        val erneut = auswerten(pause.copy(zugStatus = ZugStatus(1, id, ZugPhase.Zug)), fahrt)
        assertEquals(0, erneut.verlauf!!.bereiche.single().pflichten.single().neueLkw)
        assertTrue(auswerten(s, fahrt.copy(ziele = listOf(ziel, ziel))).konflikte.isNotEmpty())
        assertTrue(auswerten(s, fahrt.copy(ziele = listOf(weg.first()))).konflikte.isNotEmpty())
        assertTrue(auswerten(s, fahrt, plan.copy(unversorgt = setOf(ort))).konflikte.isNotEmpty())
        val ruht = Einzelzug.auswerten(folge, plan.copy(unversorgt = setOf(ort)), engine)
        assertEquals(bestand, buchen(folge, ruht).spieler.first().rohstoffe)
    }

    @Test fun brauereiAmLkwHatGenauEinenLauf() {
        val s = start(BauteilTyp.BRAUEREI)
        val fahrt = Standortplan(ort, Lokantrieb.DIESEL, ziele = listOf(ziel))
        val lauf = PlanEintrag("brauen", SpielAktion.VerarbeitungAusfuehren(1, ziel, 1))
        val a = auswerten(s, fahrt, plan.copy(eintraege = listOf(lauf)))
        val bestand = buchen(s, a).spieler.first().rohstoffe
        assertEquals(4, bestand[NAHRUNG])
        assertNull(bestand[GETREIDE])
        assertEquals(8, bestand[DIESEL])
        assertEquals(1, a.verlauf!!.bereiche.single().laufgrenzen.single().maximum)
    }
}
