package de.teutonstudio.zentralbank.fachlogik.modell

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.engine.StandardSpielEngine
import de.teutonstudio.zentralbank.fachlogik.ablauf.SpielAblauf
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot

class KugelnetzTest {
    private val welt = KartenRessourcen.vorlage("kugel-erde.json").alsSpielkarte()

    @Test fun startplatzSucheLiefertDieselbenEntfernungenWieEinzelwege() {
        for (netz in Kugelnetz.entries) {
            val ziele = listOf(netz.feld(0), netz.feld(1), netz.feld(netz.anzahl / 2))
            val abstand = netz.abstandZuFeldern(ziele.asSequence())
            assertNull(netz.abstandZuFeldern(emptySequence())(netz.ecke(0)))
            for (start in listOf(netz.ecke(0), netz.ecke(15), netz.ecke(netz.eckenzahl - 1))) {
                val minimum = ziele.flatMap { it.ecken() }.minOf { start.gitterAbstand(it) }
                assertEquals(minimum.toInt(), abstand(start))
                for (radius in 1..4) {
                    val einzeln = Kugelnetz.umkreis(start, radius).associateWith(start::ring)
                    assertEquals(einzeln.entries.toList(), Kugelnetz.ringe(start, radius).entries.toList())
                }
            }
        }
    }

    @Test fun amerikaIstVerbundenUndBeideMeerengenSindAufJederKugelBefahrbar() {
        for (netz in Kugelnetz.entries) {
            val suffix = if (netz == Kugelnetz.R30) "" else "-${netz.radius}"
            val land = KartenRessourcen.vorlage("kugel-erde$suffix.json").landNachPosition.keys
            val orte = netz.felder.map { feld ->
                val e = feld.ecken()
                val p = (Kugelnetz.punkt(e[0]) + Kugelnetz.punkt(e[1]) + Kugelnetz.punkt(e[2])).normiert()
                Math.toDegrees(atan2(p.x, p.z)) to Math.toDegrees(asin(p.y))
            }
            fun ort(lon: Double, lat: Double): KartenFeld {
                val breite = kotlin.math.cos(Math.toRadians(lat))
                return netz.feld(orte.indices.minBy {
                    hypot(Math.IEEEremainder(orte[it].first - lon, 360.0) * breite, orte[it].second - lat)
                })
            }
            fun gebiet(start: KartenFeld, anLand: Boolean, ausschnitt: (Double, Double) -> Boolean): Set<KartenFeld> {
                val besucht = mutableSetOf<KartenFeld>()
                val offen = ArrayDeque<KartenFeld>().apply { add(start) }
                while (offen.isNotEmpty()) {
                    val feld = offen.removeFirst()
                    val (lon, lat) = orte[netz.index(feld)]
                    if (!ausschnitt(lon, lat) || (feld in land) != anLand || !besucht.add(feld)) continue
                    feld.kanten().forEach { offen.addAll(angrenzendeFelder(it)) }
                }
                return besucht
            }
            val amerika = gebiet(ort(-150.0, 65.0), true) { _, _ -> true }
            val europa = gebiet(ort(2.4, 48.9), true) { x, y -> x in -10.0..30.0 && y in 36.0..55.0 }
            assertTrue("$netz: Italien fehlt", ort(12.1, 41.5) in europa)
            assertTrue("$netz: Griechenland fehlt", ort(21.7, 37.9) in europa)
            assertTrue("$netz: Panama unterbrochen", ort(-79.0, 9.0) in amerika && ort(-70.0, -50.0) in amerika)
            assertFalse("$netz: Alaska mit Sibirien verbunden", ort(165.0, 65.0) in amerika)
            val bering = gebiet(ort(-170.0, 60.0), false) { x, y -> (x < -155 || x > 170) && y in 57.0..73.0 }
            assertTrue("$netz: Beringstraße gesperrt", ort(-167.0, 69.0) in bering)
            val kanal = gebiet(ort(-7.0, 49.0), false) { x, y -> x in -10.0..10.0 && y in 48.0..57.0 }
            assertTrue("$netz: Ärmelkanal gesperrt", ort(8.0, 56.0) in kanal)
            val grob = netz == Kugelnetz.R30
            val briten = gebiet(if (grob) ort(0.0, 56.0) else ort(-3.0, 54.0), true) { _, _ -> true }
            val irland = when (netz) {
                Kugelnetz.R30 -> ort(-15.0, 53.0)
                Kugelnetz.R60 -> ort(-10.0, 53.0)
                else -> ort(-8.0, 53.0)
            }
            assertTrue("$netz: Großbritannien fehlt oder hängt am Festland",
                briten.isNotEmpty() && ort(2.4, 48.9) !in briten && irland in land && irland !in briten)
            assertFalse("$netz: Kaspisches Meer fehlt", ort(51.0, 42.0) in land)
            if (!grob) {
                assertTrue("$netz: Südskandinavien fehlt", ort(10.0, 61.0) in land)
                assertFalse("$netz: Adria fehlt", ort(15.0, 43.0) in land)
                val nordinsel = gebiet(ort(175.0, -39.0), true) { _, _ -> true }
                val suedinsel = ort(170.0, -44.0)
                assertTrue("$netz: Hauptinseln Neuseelands fehlen oder sind verbunden",
                    nordinsel.isNotEmpty() && suedinsel in land && suedinsel !in nordinsel)
                val japan = gebiet(ort(138.0, 36.0), true) { _, _ -> true }
                assertTrue("$netz: Japan fehlt oder hängt am Festland",
                    japan.isNotEmpty() && ort(116.4, 39.9) !in japan)
            }
        }
    }

    @Test fun gibraltarBleibtAufAllenErdkugelnOffen() {
        for (netz in Kugelnetz.entries) {
            val suffix = if (netz == Kugelnetz.R30) "" else "-${netz.radius}"
            val land = KartenRessourcen.vorlage("kugel-erde$suffix.json").landNachPosition.keys
            // Für die Wasserroute den gesamten Mittelmeerraum erfassen.
            val region = mutableMapOf<KartenFeld, Pair<Double, Double>>()
            for (feld in netz.felder) {
                val e = feld.ecken()
                val p = (Kugelnetz.punkt(e[0]) + Kugelnetz.punkt(e[1]) + Kugelnetz.punkt(e[2])).normiert()
                if (p.z <= 0 || p.y !in 0.45..0.80) continue
                val lon = Math.toDegrees(atan2(p.x, p.z))
                val lat = Math.toDegrees(asin(p.y))
                if (lon in -18.0..34.0 && lat in 28.0..52.0) region[feld] = lon to lat
            }
            fun ort(lon: Double, lat: Double) = region.minBy { (_, p) ->
                hypot((p.first - lon) * .8, p.second - lat)
            }.key
            fun erreichbar(start: KartenFeld, ueberLand: Boolean): Set<KartenFeld> {
                val besucht = mutableSetOf<KartenFeld>()
                val offen = ArrayDeque<KartenFeld>().apply { add(start) }
                while (offen.isNotEmpty()) {
                    val feld = offen.removeFirst()
                    val (lon, _) = region[feld] ?: continue
                    // Landwege auf Westeuropa und den Maghreb begrenzen.
                    // Im feineren Raster ist sonst der Umweg über den Sinai möglich.
                    if (ueberLand && lon > 10.0) continue
                    if ((feld in land) != ueberLand || !besucht.add(feld)) continue
                    feld.kanten().forEach { offen.addAll(angrenzendeFelder(it)) }
                }
                return besucht
            }
            val wasser = erreichbar(ort(-15.0, 36.0), false)
            for ((lon, lat) in listOf(-5.5 to 35.9, 3.0 to 38.0, 18.0 to 35.0, 30.0 to 35.0)) {
                assertTrue("$netz: Seeweg bei $lon/$lat unterbrochen", ort(lon, lat) in wasser)
            }
            val iberien = erreichbar(ort(-3.7, 40.4), true)
            assertTrue("$netz: Pyrenäen getrennt", ort(2.4, 48.9) in iberien)
            val marokko = ort(-7.9, 31.6)
            assertTrue("$netz: Marokko fehlt", marokko in land)
            assertFalse("$netz: Landbrücke über Gibraltar", marokko in iberien)
        }
    }

    @Test fun alleRadienSindUnabhaengigSpielbar() {
        val netze = Kugelnetz.entries
        val karten = netze.map { netz ->
            val datei = if (netz == Kugelnetz.R30) "kugel-erde.json" else "kugel-erde-${netz.radius}.json"
            val karte = KartenRessourcen.vorlage(datei).alsSpielkarte()
            assertEquals(netz, karte.hexagon.kugelnetz)
            assertEquals(netz.anzahl.toLong(), karte.hexagon.anzahlFelder)
            assertEquals("Radius ${netz.radius}", 7, karte.startplaetze(7).size)
            val feld = netz.felder.last()
            assertTrue(karte.enthaeltFeld(feld))
            assertTrue(feld.ecken().all { feld in angrenzendeFelder(it) })
            assertTrue(feld.kanten().all { angrenzendeFelder(it).size == 2 })
            val plan = karte.startplaetze(1).single()
            val e = Json.decodeFromString<KartenEcke>(Json.encodeToString(KartenEcke.serializer(), plan.ecke))
            assertTrue(plan.felder.values.all { karte.enthaeltFeld(it) && e.ring(it) <= 2 })
            karte
        }
        for (karte in karten) for (netz in netze) {
            assertEquals(karte.hexagon.kugelnetz == netz, karte.enthaeltFeld(netz.felder.first()))
        }
        val gross = Kugelnetz.R240
        assertEquals(128L, gross.ecke(0).gitterAbstand(gross.ecke(1)))
        assertTrue(gross.ecke(0).gitterAbstand(gross.ecke(3)) > 128)
    }

    @Test fun geschlossenesNetzMitZwoelfFuenferEcken() {
        val felder = welt.hexagon.felder()
        assertEquals(5120, felder.distinct().size)
        val kanten = felder.flatMap { it.kanten() }.groupingBy { it }.eachCount()
        assertEquals(7680, kanten.size)
        assertTrue(kanten.all { (kante, n) -> n == 2 && angrenzendeFelder(kante).size == 2 })
        val ecken = felder.flatMap { it.ecken() }.toSet()
        assertEquals(2562, ecken.size)
        assertEquals(mapOf(5 to 12, 6 to 2550), ecken.groupingBy { benachbarteEcken(it).size }.eachCount())
        for (e in ecken) {
            val p = Kugelnetz.punkt(e)
            assertEquals(1.0, p.x*p.x + p.y*p.y + p.z*p.z, 1e-10)
            assertTrue(benachbarteEcken(e).all { e.gitterAbstand(it) == 1L })
        }
        for (e in ecken.take(15)) {
            val kreis = KartenHexagon(e, 4)
            assertEquals(felder.filter { e.ring(it) <= 4 }.toSet(), kreis.felder().toSet())
        }
    }

    @Test fun spielstandUndFlacheKartenBleibenGetrennt() {
        val laden = Json.decodeFromString<Spielkarte>(Json.encodeToString(Spielkarte.serializer(), welt))
        assertEquals(welt, laden)
        assertEquals(7, laden.startplaetze(7).size)
        val flach = KartenHexagon(radius = 16)
        assertFalse(flach.enthaelt(welt.hexagon.felder().first()))
        assertFalse(welt.hexagon.enthaelt(flach.felder().first()))
        assertFalse(Json { encodeDefaults = true }.encodeToString(KartenHexagon.serializer(), flach).contains("kugel"))
    }

    @Test fun siebenGruendungenLassenSichSpeichernUndNachspielen() {
        val spieler = List(7) { i -> Spieler(SpielerId("S$i"), "S$i", farbe = SpielerFarbe.entries[i]) }
        var stand = SpielZustand(spieler = spieler, karte = welt).kapitelStart()
        val engine = StandardSpielEngine()
        val replay = SpielAblauf(stand)
        fun buchen(a: Auftrag) {
            val ergebnis = engine.anwenden(stand,stand.auftrag(a)).getOrThrow()
            stand = ergebnis.zustand
            replay.ereignisAnwenden(ergebnis.ereignisse.single()).getOrThrow()
        }
        repeat(7) {
            val plan = requireNotNull(stand.startvorschlag())
            buchen(Auftrag(Vorgang.BAU, bau = BauteilTyp.BAHNHOF, ecke = plan.ecke))
            for ((typ,feld) in plan.felder) buchen(Auftrag(Vorgang.BAU, bau = typ, feld = feld))
            buchen(Auftrag(Vorgang.ENDE))
        }
        assertEquals(Spielabschnitt.REGULAER,stand.spielabschnitt)
        assertEquals(stand,replay.zustand)
        val text = Json.encodeToString(SpielZustand.serializer(),stand)
        assertEquals(stand,Json.decodeFromString<SpielZustand>(text))
    }

    @Test fun wasserwegeUndBinnenmeereStimmenMitVollstaendigemNetzUeberein() {
        val land = welt.landNachPosition.keys
        val wasser = welt.hexagon.felder().asSequence().filterNot(land::contains)
        assertEquals(binnenmeerFelder(wasser, welt.hexagon::enthaelt), welt.hexagon.binnenmeerFelder(land))
        val netz = welt.hexagon.kugelnetz
        val kanten = netz.felder.flatMap { it.ecken() }.distinct().flatMap { netz.seekanten(it, land) }
        assertEquals(welt.wasserKanten(), kanten.toSet())
        assertEquals(2 * welt.wasserKanten().size, kanten.size)
    }

    @Test fun seewegUeberDatumsgrenze() {
        val wasser = welt.wasserKanten()
        val naht = wasser.first {
            val a = Kugelnetz.punkt(it.anfang)
            val b = Kugelnetz.punkt(it.ende)
            a.z < 0 && b.z < 0 && a.x < 0 && b.x >= 0
        }
        assertEquals(listOf(naht), welt.kuerzesterWasserweg(naht.anfang, naht.ende))
    }
}
