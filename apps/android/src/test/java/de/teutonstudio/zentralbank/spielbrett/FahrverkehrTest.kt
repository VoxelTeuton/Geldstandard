package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlin.math.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class FahrverkehrTest {
    private val spieler = SpielerId("A")
    private val hex = KartenHexagon(radius = 8)
    private val geo = berechneSpielbrettGeometrie(hex)

    @Test fun imKapitelNutzenFrachterLkwUndBahnDieVorhandenenWege() {
        val start = KartenEcke(-4, 0)
        val ziel = KartenEcke(4, 0)
        val welt = Spielkarte(id = "test", name = "Küste", hexagon = hex,
            gelaendefelder = hex.felder().filter { it.zeile >= 0 }.map { GelaendeFeld(it, GelaendeTyp.EBENE) })
        val feld = welt.gelaendefelder.last().position
        val wasser = requireNotNull(welt.kuerzesterWasserweg(start, ziel))
        val schienen = welt.strecke(ziel, start, listOf(KartenEcke(0, 4)))
        val stand = Kapitelstand(standard = Standard.GOLDSTANDARD, reiche = mapOf(spieler to Reich()),
            bauten = listOf(Bau(1, spieler, BauteilTyp.HAFEN, ecke = start, modern = true),
                Bau(2, spieler, BauteilTyp.HAFEN, ecke = ziel, modern = true),
                Bau(3, spieler, BauteilTyp.SCHREINER, feld = feld)),
            fahrten = listOf(Fahrt(1, 2, Fahrzeug.FRACHTER, wasser), Fahrt(2, 1, Fahrzeug.BAHN, schienen),
                Fahrt(1, 3, Fahrzeug.LKW)),
            erinnerungen = listOf(Fahrt(1, 2, Fahrzeug.SEGELBOOT, wasser), Fahrt(1, 2, Fahrzeug.KUTSCHE)))
        val brett = SpielZustand(spieler = listOf(Spieler(spieler, "Anna")), karte = welt, kapitel = stand).kapitelbrett()
        val plan = geo.gleisplan(brett)
        val frachter = brett.kantenObjekte.single { it.typ.modellAsset == SpielbrettModellAsset.FRACHTSCHIFF }
        assertEquals(wasser, frachter.bewegungsRoute)
        val fahrt = requireNotNull(frachter.frachtschifffahrt(geo, plan, durchgehend = true))
        assertNotEquals(fahrt.position(0f), fahrt.position(500f))
        assertEquals(fahrt.position(0f), fahrt.position(fahrt.dauerMillis.toFloat()))
        val erinnerungen = brett.kantenObjekte.filter { it.erinnerung }
        assertEquals(2, erinnerungen.size)
        assertTrue(erinnerungen.all { it.bewegungsRoute.isNotEmpty() && it.frachtpfad() == null && !it.istKapitelFahrt })
        val lkw = brett.kantenObjekte.single { it.typ.modellAsset == SpielbrettModellAsset.LASTKRAFTWAGEN }
        assertEquals(start, lkw.routenStart)
        assertTrue(lkw.istKapitelFahrt && frachter.istKapitelFahrt)
        assertTrue(plan.landwege.containsAll(lkw.bewegungsRoute))
        assertTrue(lkw.bewegungsRoute.routenEnde(start) in feld.ecken())
        assertNotNull(lkw.kutschenpunkte(geo, plan))
        val linie = plan.zuglinien(Random(1)).single()
        assertEquals(setOf(start, ziel), setOf(linie.route.first(), linie.route.last()))
        assertEquals(schienen.toSet(), linie.route.zipWithNext(KartenKante::zwischen).toSet())
        assertTrue(KartenEcke(0, 4) in linie.route)
    }

    @Test fun lkwDesFuhrparksNutztNurDieFeldraenderDesLandwegs() {
        val start = KartenEcke(0, 0)
        val land = (0..8).map { KartenFeld(0, it/2, if (it%2 == 0) DreieckHaelfte.UNTEN else DreieckHaelfte.OBEN) }
        val ziel = land.last()
        val ort = EckBelegung(start, EckGebaeudeTyp.HAUPTBAHNHOF, spieler,
            fuhrpark = Fuhrpark(lastkraftwagen = 1, fahrten = listOf(LkwFahrt(ziel, 9))))
        val welt = Spielkarte(id = "test", name = "Landweg", hexagon = hex,
            gelaendefelder = land.map { GelaendeFeld(it, GelaendeTyp.EBENE) },
            belegung = KartenBelegung(ecken = listOf(ort)))
        val brett = welt.zu3DModell()
        val lkw = brett.kantenObjekte.single()
        assertFalse(lkw.istKapitelFahrt)
        val weg = requireNotNull(lkw.bewegungsRoute.routenEcken(start))
        assertTrue(weg.last() in ziel.ecken())
        assertTrue(lkw.bewegungsRoute.all { k -> land.any { k in it.kanten() } })
        assertTrue(lkwWege(welt.landNachPosition - land[4], start, listOf(ziel)).isEmpty())
    }

    @Test fun zuglinienMischenWagenRichtungUndLaengeUndPausierenInDerHalle() {
        val mitte = KartenEcke(0, 0)
        val ziele = benachbarteEcken(mitte)
        val bahnhoefe = (ziele + mitte).map { EckObjektAuflage(it,
            SpielObjektTyp("Bahnhof", Color.Red, SpielObjektForm.BAHNHOF)) }
        val gleise = ziele.map { KantenObjektAuflage(KartenKante.zwischen(mitte, it),
            SpielObjektTyp("Schiene", Color.Red, SpielObjektForm.SCHIENE)) }
        val plan = geo.gleisplan(gleise, bahnhoefe, emptyList())
        val linien = plan.zuglinien(Random(3))
        assertEquals(5, linien.size)
        assertEquals((3..7).toSet(), linien.map { it.fahrten.first().fahrzeuge.lastIndex }.toSet())
        val folgen = linien.flatMap { it.fahrten.zipWithNext() }
        assertTrue(folgen.any { (a,b) -> a.start == b.start })
        assertTrue(folgen.any { (a,b) -> a.start != b.start })
        val wagen = linien.flatMap { it.fahrten }.flatMap { it.fahrzeuge.drop(1) }.toSet()
        assertEquals(setOf(SpielbrettModellAsset.HOLZWAGEN, SpielbrettModellAsset.KOHLEWAGEN,
            SpielbrettModellAsset.GUETERWAGEN, SpielbrettModellAsset.FLACHWAGEN), wagen)
        for (linie in linien) {
            assertEquals((3..7).toSet(), linie.fahrten.map { it.fahrzeuge.lastIndex }.toSet())
            var zeit = -linie.versatz
            for (zug in linie.fahrten) {
                assertEquals(geo.punkt(zug.start), zug.spur.punkte.first().ort)
                assertTrue(zug.dauer - zug.fahrzeit in 1f..3f)
                assertSame(zug, linie.aktuell(((zeit + zug.fahrzeit - .1f)*1000).roundToLong())?.first)
                assertNull(linie.aktuell(((zeit + zug.fahrzeit + .1f)*1000).roundToLong()))
                zeit += zug.dauer
            }
            assertSame(linie.fahrten.first(), linie.aktuell((zeit*1000).roundToLong()+2)?.first)
        }
    }

    @Test fun kapitelZuegeKoennenAnEinerWeicheAuchZwischenZweiZielenFahren() {
        val mitte = KartenEcke(0, 0)
        val (a, b, c) = benachbarteEcken(mitte).take(3)
        val welt = Spielkarte(id = "test", name = "Weiche", hexagon = hex,
            gelaendefelder = hex.felder().map { GelaendeFeld(it, GelaendeTyp.EBENE) })
        val stand = Kapitelstand(standard = Standard.GOLDSTANDARD, reiche = mapOf(spieler to Reich()),
            bauten = listOf(a,b,c).mapIndexed { i, e ->
                Bau(i+1, spieler, BauteilTyp.BAHNHOF, ecke = e, modern = true)
            },
            fahrten = listOf(b,c).mapIndexed { i, ziel ->
                Fahrt(1, i+2, Fahrzeug.BAHN, listOf(a,mitte,ziel).zipWithNext(KartenKante::zwischen))
            })
        val brett = SpielZustand(spieler = listOf(Spieler(spieler, "Anna")), karte = welt, kapitel = stand).kapitelbrett()
        val plan = geo.gleisplan(brett)
        val paare = (0..30).map { seed ->
            val route = plan.zuglinien(Random(seed)).single().route
            assertEquals(mitte, route[1])
            assertTrue(route.zipWithNext(KartenKante::zwischen).all { it in plan.strecken })
            setOf(route.first(), route.last())
        }
        assertEquals(setOf(setOf(a,b), setOf(a,c), setOf(b,c)), paare.toSet())
    }

    @Test fun kugelZeigtAlleFahrzeugeBewegtUndNurEinmal() {
        val netz = Kugelnetz.R30
        val (a, b, c) = netz.feld(103).ecken()
        val route = listOf(a,b,c)
        val kanten = route.zipWithNext(KartenKante::zwischen)
        val fahrzeuge = listOf(SpielbrettModellAsset.KUTSCHE, SpielbrettModellAsset.LASTKRAFTWAGEN,
            SpielbrettModellAsset.SEGELBOOT, SpielbrettModellAsset.FRACHTSCHIFF).mapIndexed { i, asset ->
            val form = if (i < 2) SpielObjektForm.ABBAUEINHEIT else SpielObjektForm.FRACHTSCHIFF
            KantenObjektAuflage(kanten.first(), SpielObjektTyp(asset.name, Color.Blue, form, modellAsset = asset),
                bewegungsRoute = kanten, routenStart = a)
        }
        val d = benachbarteEcken(b).first { it != a && it != c }
        val ziele = listOf(a, c, d)
        val bahnhoefe = ziele.map { EckObjektAuflage(it,
            SpielObjektTyp("Bahnhof", Color.Red, SpielObjektForm.BAHNHOF)) }
        val gleise = ziele.map { KantenObjektAuflage(KartenKante.zwischen(b, it),
            SpielObjektTyp("Schiene", Color.Red, SpielObjektForm.SCHIENE)) }
        val brett = Spielbrett3DModell(KartenHexagon(radius = netz.seite, kugel = true),
            kantenObjekte = fahrzeuge + gleise, eckObjekte = bahnhoefe)
        assertEquals(ziele.map { KartenOrt.Ecke(it) }, brett.kugelObjekte().map { it.ort })
        val wege = Kugelwege(Kugelboden(netz, emptyList()), brett)
        val fahrten = wege.fahrten(fahrzeuge)
        assertEquals(4, fahrten.size)
        for (f in fahrten) {
            fun ort(t: Long) = f.lage(f.position(t))
            val dauer = f.pendel.dauerMillis.toLong()
            assertNotEquals(ort(0).ort, ort(dauer/4).ort)
            assertNotEquals(ort(0).ort, ort(dauer/2).ort)
            assertEquals(ort(0).ort, ort(dauer).ort)
            assertFalse(f.position(0).zurueck)
            assertTrue(f.position(dauer/2).zurueck)
            for (i in 0..24) {
                val lage = ort(dauer * i / 24)
                val q = requireNotNull(lage.ausrichtung)
                // Die lokale X-Achse des gedrehten Modells zeigt in Fahrtrichtung.
                assertEquals(lage.vor.x, 1f - 2f*(q.y*q.y + q.z*q.z), .00001f)
                assertEquals(lage.vor.y, 2f*(q.x*q.y + q.z*q.w), .00001f)
                assertEquals(lage.vor.z, 2f*(q.x*q.z - q.y*q.w), .00001f)
            }
            val auge = Kugelnetz.punkt(a)*80.0
            assertEquals(6, f.weg.markierung(auge).anzahl)
            assertEquals(0, f.weg.markierung(auge * -1.0).anzahl)
        }
        val routen = (0..30).map { seed ->
            val bahn = wege.bahnlinien(brett, Random(seed)).single()
            val punkte = bahn.route.map(wege::punkt)
            for (zug in bahn.fahrten) {
                assertEquals(if (zug.start == bahn.route.first()) punkte else punkte.reversed(), zug.spur.punkte)
                assertTrue(requireNotNull(zug.abstand(0, 1f)) > requireNotNull(zug.abstand(1, 1f)))
            }
            bahn.route.toSet()
        }
        assertEquals(3, routen.distinct().size)
    }

    @Test fun kutscheUndLkwAufDemselbenWegVerdeckenSichNichtDauerhaft() {
        val netz = Kugelnetz.R30
        val (a, b, c) = netz.feld(103).ecken()
        val weg = listOf(a,b,c).zipWithNext(KartenKante::zwischen)
        val fahrzeuge = listOf(SpielbrettModellAsset.LASTKRAFTWAGEN, SpielbrettModellAsset.KUTSCHE).map {
            KantenObjektAuflage(weg.first(), SpielObjektTyp(it.name, Color.Blue, SpielObjektForm.ABBAUEINHEIT,
                modellAsset = it), objektId = it.name, bewegungsRoute = weg, routenStart = a)
        }
        assertEquals(landversatz(fahrzeuge), landversatz(fahrzeuge.reversed()))
        val brett = Spielbrett3DModell(KartenHexagon(radius = netz.seite, kugel = true), kantenObjekte = fahrzeuge)
        val (lkw, kutsche) = Kugelwege(Kugelboden(netz, emptyList()), brett).fahrten(fahrzeuge)
        assertNotEquals(lkw.position(0).zurueck, kutsche.position(0).zurueck)
        assertNotEquals(lkw.position(0).abstand, kutsche.position(0).abstand)
    }

    @Test fun gleichesReisetempoAufKurzenUndLangenStreckenAuchUeberDieDatumsgrenze() {
        for (laenge in listOf(6f, 60f, 600f)) {
            val land = Kutschenfahrt(listOf(BrettPunkt(0f,0f), BrettPunkt(laenge,0f)))
            for (start in listOf(0f, land.dauerMillis/2f)) {
                val a = land.position(start + 500).ort
                val b = land.position(start + 1500).ort
                assertEquals(1000f / LAND_MS_PRO_EINHEIT, abs(b.x-a.x), .002f)
            }
        }
        val radius = 30.0
        fun punkt(s: Double) = Kugelpunkt(sin(s/radius), 0.0, -cos(s/radius))
        for (ende in listOf(4.0, 40.0)) {
            val spur = Kugelspur(listOf(-3.0, -.2, .5, 3.0, ende).map(::punkt), radius)
            assertEquals(ende+3.0, spur.laenge.toDouble(), .0001)
            for (i in 0..60) assertEquals(0.0, (punkt(-3.0 + i*.1) - spur.normal(i*.1f)).laenge(), .00001)
            val pendel = Pendelfahrt(spur.laenge, SEE_MS_PRO_EINHEIT)
            assertEquals(1000f / SEE_MS_PRO_EINHEIT,
                pendel.position(1500f).abstand - pendel.position(500f).abstand, .002f)
        }
    }

    @Test fun tippMerktSichDenWagenBeimAufsetzenUndMarkiertDieGanzeLinie() {
        fun lage(x: Float) = Fahrzeuglage(Position(x = x), Position(x = 1f))
        fun strahl(x: Float) = KartenHoverStrahl(GelaendeMeshVektor(x,10f,0f), GelaendeMeshVektor(0f,-1f,0f))
        val verkehr = Fahrverkehr()
        val weg = Fahrweg(listOf(Position(), Position(x = 2f), Position(x = 8f)))
        val wagen = Fahrziel(weg, lage(2f), SpielbrettModellAsset.KOHLEWAGEN)
        val abmelden = verkehr.anmelden(wagen)
        verkehr.bild(3_000_000_000L)
        verkehr.aufsetzen(strahl(2f))
        verkehr.bild(3_340_000_000L)
        assertEquals(340L, verkehr.millis)
        wagen.lage = lage(2.4f)
        assertSame(weg, verkehr.tippen())
        assertEquals(6, verkehr.markiert?.markierung()?.anzahl)
        verkehr.aufsetzen(strahl(2.4f))
        assertSame(weg, verkehr.tippen())
        assertNull(verkehr.markiert)
        verkehr.aufsetzen(strahl(2f))
        assertNull(verkehr.tippen())
        verkehr.aufsetzen(strahl(2.4f))
        verkehr.tippen()
        verkehr.aufsetzen(strahl(7f))
        assertNull(verkehr.tippen())
        assertNull(verkehr.markiert)
        abmelden()
        verkehr.aufsetzen(strahl(2.4f))
        assertNull(verkehr.tippen())
    }

    @Test fun trefferFolgtDemFahrzeugUndSchliesstDieRueckseiteAus() {
        val lage = Fahrzeuglage(Position(2f,30f,0f), Position(x = 1f), Position(y = 1f))
        fun strahl(x: Float, y: Float) = KartenHoverStrahl(GelaendeMeshVektor(x,y,0f),
            GelaendeMeshVektor(0f, -sign(y), 0f))
        assertNotNull(lage.treffer(strahl(2.26f,50f), .65f,.2f,.3f))
        assertNull(lage.treffer(strahl(3f,50f), .65f,.2f,.3f))
        assertNull(lage.treffer(strahl(2f,-50f), .65f,.2f,.3f))
    }
}
