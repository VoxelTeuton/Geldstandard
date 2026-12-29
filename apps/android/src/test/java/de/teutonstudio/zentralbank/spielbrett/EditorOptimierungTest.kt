package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import de.teutonstudio.zentralbank.daten.karten.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EditorOptimierungTest {
    @get:Rule val temp = TemporaryFolder()
    private val ebene = Zeichenebene(800, 600, 12f, DraufsichtTransformation(), BetrachtungsTransformation())
    private val flach = neueEditorKarte(null)
    private fun datei() = EntwurfsDatei(File(temp.root, UUID.randomUUID().toString()))

    @Test fun wasserkugelnBehaltenAlleAufloesungen() {
        for (netz in Kugelnetz.entries) {
            val welt = neueEditorKarte(netz)
            assertTrue(welt.hexagon.kugel)
            assertEquals(netz, welt.hexagon.kugelnetz)
            assertEquals(netz.anzahl.toLong(), welt.hexagon.anzahlFelder)
            assertTrue(welt.landfelder.isEmpty() && welt.vorkommen.isEmpty() && welt.spezialfelder.isEmpty())
            val f = listOf(Malpunkt(netz.feld(1)))
            assertEquals(welt, welt.bemale(f, KartenWerkzeug.WALD).bemale(f, KartenWerkzeug.WASSER))
            val d = datei()
            d.sichern(welt, EditorStand(""), null, true)
            assertEquals(welt, d.laden().karte)
        }
    }

    @Test fun strichBeiSchnellerUndLangsamerGesteGleich() {
        for (netz in listOf(null, Kugelnetz.R30, Kugelnetz.R60, Kugelnetz.R120, Kugelnetz.R240)) {
            val p = ebene.projektion(neueEditorKarte(netz).hexagon)
            val a = Offset(229.1f, 245.27f)
            val b = Offset(552.7f, 337.9f)
            fun pfad(n: Int) = (0 until n).flatMap {
                p.strich(a + (b - a) * (it.toFloat() / n), a + (b - a) * ((it + 1f) / n))
            }.map { it.position }.toSet()
            val schnell = pfad(1)
            assertTrue(schnell.size > 5)
            assertEquals(schnell, pfad(30))
            if (netz != null) {
                assertTrue(p.strich(Offset.Zero, a).isEmpty())
                assertTrue(p.strich(a, Offset.Zero).all { p.dreieck(it.position.zuKartenFeld()) != null })
            }
        }
    }

    @Test fun alleFormenUndLagenAufBeidenGeometrien() {
        for (netz in listOf(null, Kugelnetz.R30)) {
            val karte = neueEditorKarte(netz)
            for (form in RahmenForm.entries) {
                val u = RahmenUmriss(form, ebene, listOf(Zeichenpunkt(380f, 266f),
                    Zeichenpunkt(360f, 376f), Zeichenpunkt(479f, 338f)))
                val f = u.felder(karte.hexagon)
                assertTrue(f.size > 3)
                assertEquals(f, rahmenGebiet(f, 0, RandLage.AUSSEN).innen)
                val innen = rahmenGebiet(f, 1, RandLage.INNEN)
                val aussen = rahmenGebiet(f, 1, RandLage.AUSSEN)
                val mittig = rahmenGebiet(f, 2, RandLage.MITTIG)
                assertEquals(f, innen.rand + innen.innen)
                assertEquals(f, aussen.innen)
                assertTrue(aussen.rand.intersect(f).isEmpty())
                assertEquals(aussen.rand + innen.rand, mittig.rand)
                assertEquals(innen.innen, mittig.innen)
            }
        }
    }

    @Test fun seedRespektiertGrenzeUndKopplung() {
        val generator = Bereich(Fuellung.SEED, saat = Saat("42"))
        val r = Rahmen(rand = generator, innen = generator.copy(saat = Saat("99")))
        for (netz in listOf(null, Kugelnetz.R30)) {
            val basis = neueEditorKarte(netz)
            val f = netz?.felder?.take(200)?.toSet() ?: KartenHexagon(radius = 6).felder().toSet()
            val g = rahmenGebiet(f, 2, RandLage.INNEN)
            val gleich = basis.vorschau(r, g).karte
            assertEquals(gleich, basis.vorschau(r, rahmenGebiet(f.reversed().toSet(), 1, RandLage.INNEN)).karte)
            val getrennt = basis.vorschau(r.copy(gekoppelt = false), g).karte
            assertTrue(getrennt.landNachPosition.keys.all { it in f })
            assertTrue(getrennt.vorkommen.all { it.position in f })
            assertNotEquals(gleich, getrennt)
            val klein = RahmenGebiet(emptySet(), setOf(f.first()))
            val minimal = basis.vorschau(r, klein).karte
            assertEquals(1, minimal.landfelder.size)
            assertTrue(minimal.vorkommen.isEmpty())
            assertEquals(basis.hexagon.kugel, minimal.hexagon.kugel)
            val behalten = getrennt.vorschau(r.copy(rand = Bereich()), g).karte
            assertTrue(unterschiede(getrennt, behalten).all { it in g.innen })
        }
    }

    @Test fun teichAmRandUndFuenferEcke() {
        val f = KartenFeld(0, 0, DreieckHaelfte.UNTEN)
        val mit = flach.bemale(listOf(Malpunkt(f)), KartenWerkzeug.TEICH)
        val t = mit.spezialfelder.single()
        val g = RahmenGebiet(setOf(f), emptySet())
        val v = mit.vorschau(Rahmen(), g)
        assertEquals(listOf(t), v.grenzteiche)
        assertEquals(mit, v.karte)
        val ohne = mit.vorschau(Rahmen(entfernen = setOf(t.mittelpunkt)), g).karte
        assertTrue(ohne.spezialfelder.isEmpty())
        assertEquals(5, ohne.landfelder.size)
        assertEquals(t.positionen.toSet(), unterschiede(mit, ohne))
        val kugel = neueEditorKarte(Kugelnetz.R30)
        val punkt = Kugelnetz.R30.felder.first()
        val i = punkt.ecken().indexOfFirst { angrenzendeFelder(it).size == 5 }
        assertTrue(i >= 0)
        assertEquals(kugel, kugel.bemale(listOf(Malpunkt(punkt, i)), KartenWerkzeug.TEICH))
    }

    @Test fun unterbrocheneSicherungErhaeltAlleBestaetigtenPunkteUndVorschau() {
        val d = datei()
        val bild = temp.newFile().apply { writeText("Bilddaten") }
        val rahmen = Rahmen(umriss = RahmenUmriss(RahmenForm.RECHTECK, ebene,
            listOf(Zeichenpunkt(240f, 180f), Zeichenpunkt(500f, 366f))), innen = Bereich(Fuellung.SEED))
        val s = EditorStand("Insel", werkzeug = KartenWerkzeug.WALD, rahmen = rahmen,
            referenz = KartenReferenzMetadaten(breiteInBrettEinheiten = 8f))
        d.sichern(flach, s, bild, true)
        val punkte = KartenHexagon(radius = 4).felder().map { Malpunkt(it) }
        d.malen(punkte.take(12), KartenWerkzeug.WALD, true)
        d.malen(punkte.drop(12), KartenWerkzeug.WALD, false)
        d.sichern(flach, s.copy(name = "Neu"), bild, false)
        assertTrue(bild.delete())
        File(d.ordner, "stand").appendBytes(byteArrayOf(0, 0, 1, 0, 1, 2, 3, 4, 5))
        val neu = EntwurfsDatei(d.ordner).laden()
        assertEquals(flach.bemale(punkte, KartenWerkzeug.WALD), neu.karte)
        assertEquals(s.copy(name = "Neu"), neu.stand.copy(bild = null))
        assertEquals("Bilddaten", neu.referenz()!!.bildDatei.readText())
        assertEquals(1, d.ordner.listFiles()!!.count { it.extension == "bild" })
        neu.datei.malen(punkte, KartenWerkzeug.WASSER, true)
        assertEquals(flach, neu.datei.laden().karte)
    }

    @Test fun fehlerBeiBildwechselLaesstLetztenStandLesbar() = runBlocking {
        val d = datei()
        val schreiber = EntwurfsSchreiber(d)
        val s = EditorStand("Stand")
        schreiber.sichern(flach, s, null, true)
        schreiber.warten()
        schreiber.sichern(flach, s.copy(name = "Fehler"), File(temp.root, "fehlt"), true)
        assertTrue(runCatching { schreiber.warten() }.isFailure)
        assertEquals("Stand", d.laden().stand.name)
        schreiber.sichern(flach, s.copy(name = "Erneut"), null, true)
        schreiber.warten()
        assertEquals("Erneut", d.laden().stand.name)
        schreiber.schliessen()
    }

    @Test fun manuelleKarteUndEntwurfBleibenGetrenntAuchNachImport() = runBlocking {
        val ablage = KartenAblage(temp.newFolder(), temp.newFolder()) { error("Keine Bildauswahl") }
        for (netz in listOf(null) + Kugelnetz.entries) {
            val vorlage = neueEditorKarte(netz).copy(name = "Globus – umbenannt")
            val karte = ablage.eigeneKarteSpeichern(vorlage, null)
            assertEquals(karte, ablage.vergleichskarte(karte.id))
            val bytes = java.io.ByteArrayOutputStream()
            ablage.exportieren(karte, bytes)
            val kopie = ablage.importieren(bytes.toByteArray().inputStream())
            assertNotEquals(karte.id, kopie.id)
            assertEquals(karte.copy(id = kopie.id), kopie)
            val d = EntwurfsDatei(File(ablage.editorVerzeichnis, UUID.randomUUID().toString()))
            d.sichern(karte, EditorStand(""), null, true)
            d.malen(listOf(Malpunkt(netz?.feld(100) ?: karte.hexagon.felder().first())), KartenWerkzeug.EBENE, true)
            assertEquals(1, unterschiede(d.laden().karte, requireNotNull(ablage.vergleichskarte(karte.id))).size)
            assertEquals("", d.titel())
        }
        assertEquals(5, ablage.entwuerfe().size)
        ablage.entwuerfe().first().loeschen()
        assertEquals(4, ablage.entwuerfe().size)
    }

    @Test fun langeStricheUndKameraBleibenBisZurVerdichtungErhalten() = runBlocking {
        val h = KartenHexagon(radius = 32)
        val basis = flach.copy(hexagon = h, gelaendefelder = h.felder().map { Landfeld(it, GelaendeTyp.EBENE) })
        assertEquals(6144, basis.landfelder.size)
        val punkte = h.felder().take(1050).map { Malpunkt(it) }
        val d = datei()
        val schreiber = EntwurfsSchreiber(d)
        val stand = EditorStand("Während des Strichs", modus = EditorModus.MALEN, werkzeug = KartenWerkzeug.WALD)
        schreiber.sichern(basis, stand, null, true)
        val neu = stand.copy(name = "Verschoben", flach = DraufsichtTransformation(2f, 4f, -6f))
        punkte.chunked(30).forEachIndexed { i, part ->
            schreiber.malen(part, KartenWerkzeug.WALD, i == 0)
            if (i == 21) schreiber.sichern(basis, neu, null, false)
        }
        schreiber.warten()
        assertEquals("Gesichert", schreiber.status)
        val erwartet = basis.bemale(punkte, KartenWerkzeug.WALD)
        val bisJetzt = EntwurfsDatei(d.ordner).laden()
        assertEquals(erwartet, bisJetzt.karte)
        assertEquals(neu, bisJetzt.stand)
        assertEquals(neu.name, d.titel())
        val vorher = File(d.ordner, "stand").length()
        schreiber.strichBeendet(erwartet, neu, null)
        schreiber.warten()
        assertTrue(File(d.ordner, "stand").length() < vorher)
        assertEquals(erwartet, d.laden().karte)
        schreiber.schliessen()
    }

    @Test fun polUndDatumsgrenzeVornUndHinten() {
        for (netz in Kugelnetz.entries) {
            val basis = neueEditorKarte(netz)
            for (ort in listOf(Kugelpunkt(0.0,1.0,0.0), Kugelpunkt(0.0,-1.0,0.0), Kugelpunkt(0.0,0.0,-1.0))) {
                val blick = ort.kugelBlick(BetrachtungsTransformation(), 1f)
                val p = ebene.copy(blick = blick).projektion(basis.hexagon)
                val hinten = ebene.copy(blick = (ort * -1.0).kugelBlick(blick, 1f)).projektion(basis.hexagon)
                val a = Offset(288f, 273f)
                val b = Offset(512f, 327f)
                val strich = p.strich(a, b).map { Malpunkt(it) }
                assertTrue(strich.any { it.feld == p.treffer(b)!!.position.zuKartenFeld() })
                assertTrue(strich.map { it.feld.zeile }.distinct().size > 1)
                val diff = unterschiede(basis, basis.bemale(strich, KartenWerkzeug.WALD))
                assertEquals(strich.size, diff.size)
                assertTrue(diff.all { hinten.dreieck(it) == null && p.dreieck(it) != null })
            }
        }
    }

    @Test fun schmalerRandSchuetztGebietUndRohstoffe() {
        val h = KartenHexagon(radius = 12)
        val aussen = h.felder().first()
        val basis = flach.copy(hexagon = h, gelaendefelder = listOf(Landfeld(aussen, GelaendeTyp.GEBIRGE)),
            vorkommen = listOf(RohstoffVorkommen(aussen, VorkommensArt.GOLD)))
        val g = rahmenGebiet(KartenHexagon(radius = 5).felder().toSet(), 1, RandLage.AUSSEN)
        val r = Rahmen(rand = Bereich(Fuellung.SEED))
        val v = basis.vorschau(r, g).karte
        assertTrue(unterschiede(basis, v).isNotEmpty())
        assertTrue(unterschiede(basis, v).all { it in g.rand })
        assertEquals(VorkommensArt.GOLD, v.vorkommenAn(aussen))
        val leer = flach.copy(hexagon = h)
        assertEquals(leer, leer.vorschau(Rahmen(), g).karte)
    }

    @Test fun vorschauUeberstehtAnsichtswechselUndNeustart() {
        for (netz in listOf(null) + Kugelnetz.entries) {
            val welt = neueEditorKarte(netz)
            val neu = ebene.copy(breite = 984, hoehe = 877,
                flach = DraufsichtTransformation(1.7f, 4f, -3f),
                blick = BetrachtungsTransformation(1.4f, 53f, 49f, 4f, -2f))
            val p = ebene.projektion(welt.hexagon)
            val q = neu.projektion(welt.hexagon)
            val start = Offset(381f, 319f)
            val ziel = requireNotNull(p.umrechnen(start, q))
            assertTrue((requireNotNull(q.umrechnen(ziel, p)) - start).getDistance() < .01f)
            val feld = p.treffer(start)!!.position.zuKartenFeld()
            assertEquals(feld, q.treffer(ziel)!!.position.zuKartenFeld())
            if (netz != null) {
                val (a, b, c) = requireNotNull(p.dreieck(feld))
                assertTrue((b.x - a.x) * (c.y - a.y) < (b.y - a.y) * (c.x - a.x))
            }
            val u = RahmenUmriss(RahmenForm.FREIHAND, ebene, listOf(Zeichenpunkt(333f, 267f),
                Zeichenpunkt(451f, 283f), Zeichenpunkt(404f, 366f)), .9f, 2f, 7f)
            val r = Rahmen(form = u.form, umriss = u, innen = Bereich(Fuellung.SEED),
                lage = RandLage.MITTIG, dicke = 3, gekoppelt = false)
            val stand = EditorStand("Insel", modus = EditorModus.RAHMEN, rahmen = r,
                flach = neu.flach, blick = neu.blick)
            fun ergebnis(w: KartenVorlage, rahmen: Rahmen): KartenVorlage {
                val g = rahmenGebiet(requireNotNull(rahmen.umriss).felder(w.hexagon), rahmen.dicke, rahmen.lage)
                return w.vorschau(rahmen, g).karte
            }
            val vorher = ergebnis(welt, r)
            val d = datei()
            d.sichern(welt, stand, null, true)
            val wieder = EntwurfsDatei(d.ordner).laden()
            assertEquals(welt, wieder.karte)
            assertEquals(stand, wieder.stand)
            assertEquals(vorher, ergebnis(wieder.karte, wieder.stand.rahmen))
        }
    }

    @Test fun volleAblageErhaeltKarteUndEntwurf() = runBlocking {
        val ablage = KartenAblage(temp.newFolder(), temp.newFolder()) { error("Keine Bildauswahl") }
        val original = ablage.eigeneKarteSpeichern(flach, null)
        val d = EntwurfsDatei(File(ablage.editorVerzeichnis, UUID.randomUUID().toString()))
        val s = EditorStand("Erster Entwurf")
        val karte = original.bemale(listOf(Malpunkt(original.hexagon.felder().first())), KartenWerkzeug.WALD)
        d.sichern(karte, s, null, true)
        // Verhindert einen neuen Zwischenstand unabhängig von Rechten und freiem Speicher des Testrechners.
        assertTrue(File(d.ordner, "stand.tmp").mkdir())
        assertTrue(runCatching { d.sichern(original, s.copy(name = "Zweiter"), null, true) }.isFailure)
        assertEquals(karte, EntwurfsDatei(d.ordner).laden().karte)
        assertEquals(original, ablage.vergleichskarte(original.id))
    }

    @Test fun geschlossenerRandEnthaeltAuchDreiecksspitzen() {
        val hex = KartenHexagon(radius = 6).felder().toSet()
        for (d in 1..4) {
            val kleiner = KartenHexagon(radius = 6 - d).felder().toSet()
            val groesser = KartenHexagon(radius = 6 + d).felder().toSet()
            assertEquals(hex - kleiner, rahmenGebiet(hex, d, RandLage.INNEN).rand)
            assertEquals(groesser - hex, rahmenGebiet(hex, d, RandLage.AUSSEN).rand)
        }
    }
}
