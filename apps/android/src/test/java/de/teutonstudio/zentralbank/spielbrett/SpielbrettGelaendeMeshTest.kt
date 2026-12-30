package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHexagon
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.felder
import de.teutonstudio.zentralbank.fachlogik.modell.kanten
import de.teutonstudio.zentralbank.fachlogik.modell.angrenzendeFelder
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpielbrettGelaendeMeshTest {
    private val geometrie = berechneSpielbrettGeometrie(KartenHexagon(radius = 2))
    private val typ = DreieckTyp("Ebene", Color.Green)

    @Test fun verschobeneZeilenUndTrefferStimmenMitDerKartentopologieUeberein() {
        for (zentrum in listOf(KartenEcke(0,0), KartenEcke(5,-6), KartenEcke(-6,4))) {
            for (r in 1..6) {
                val hex = KartenHexagon(zentrum,r)
                val g = berechneSpielbrettGeometrie(hex)
                val positionen = g.zeilenweise().toList()
                assertEquals(hex.anzahlFelder,positionen.size.toLong())
                assertEquals(hex.felder().toSet(),positionen.map { it.zuKartenFeld() }.toSet())
                for (p in positionen) assertEquals(p,g.treffer(g.dreieck(p).mittelpunkt)?.position)
            }
        }
    }

    @Test fun meeresstreifenBedeckenGenauDieFreienFelderAuchAnEinzelnenLandspitzen() {
        val hex = KartenHexagon(KartenEcke(5,-6),9)
        val g = berechneSpielbrettGeometrie(hex)
        val zufall = kotlin.random.Random(38)
        for (dichte in 0..10) {
            val land = g.zeilenweise().filter { zufall.nextInt(10) < dichte }.map { DreieckAuflage(it,typ) }.toList()
            val m = erstelleWasserMeshes(g,land)
            // Die letzten zwölf Dreiecke schließen erst außerhalb der Karte an.
            val flaeche = m.meer.indizes.dropLast(36).chunked(3).sumOf { indizes ->
                val (a,b,c) = indizes.map { m.meer.ecken[it].position }
                val wert = b.minus(a).kreuz(c.minus(a)).y / 2
                assertTrue(wert > 0)
                wert.toDouble()
            }
            val aussen = hex.anzahlFelder - land.size - binnenmeerDreiecke(g,land).size
            assertEquals(aussen * GRUNDDREIECK_SEITENLAENGE.toDouble() * GRUNDDREIECK_HOEHE / 2, flaeche, .001)
        }
    }

    @Test fun innenwaendeEntfallenUeberPuffergrenzenAberJedeKuesteBleibt() {
        val hex = KartenHexagon(KartenEcke(5,-6), 7)
        val g = berechneSpielbrettGeometrie(hex)
        val land = hex.felder().filterIndexed { i, _ -> i % 7 != 0 }.toSet()
        val positionen = land.mapTo(hashSetOf()) { it.zu3DPosition() }
        for (f in land) {
            val p = f.zu3DPosition()
            val auflagen = listOf(DreieckAuflage(p,typ))
            val vorher = erstelleAbgeschraegteGelaendeMeshes(g,auflagen).getValue(typ)
            val danach = erstelleAbgeschraegteGelaendeMeshes(g,auflagen,geschlossenesLand = positionen).getValue(typ)
            assertEquals(vorher.ecken.filter { it.normale.y > 0f }, danach.ecken.filter { it.normale.y > 0f })
            val rand = f.kanten().indices.filter { k -> angrenzendeFelder(f.kanten()[k]).any { it !in land } }
            val waende = vorher.ecken.filter { it.normale.y == 0f }.chunked(4)
            assertEquals(rand.flatMap { waende[it] }, danach.ecken.filter { it.normale.y == 0f })
            assertEquals(21 + 6 * rand.size, danach.indizes.size)
        }
    }

    @Test fun globusBrauchtNurEinenBruchteilDerWasserdreiecke() {
        val welt = KartenRessourcen.vorlage("globus-6-kontinental-erweitert.json").alsSpielkarte()
        val g = berechneSpielbrettGeometrie(welt.hexagon)
        val m = erstelleWasserMeshes(g,welt.zu3DModell().auflagen)
        val wasser = welt.hexagon.anzahlFelder - welt.gelaendefelder.size
        val dreiecke = (m.meer.indizes.size + (m.binnen?.indizes?.size ?: 0)) / 3
        assertTrue("$dreiecke Dreiecke für $wasser Wasserfelder",dreiecke < wasser / 5)
    }

    @Test
    fun `Landdreieck erhaelt Deckflaeche Seiten und drei Bevel-Flaechen`() {
        val mesh = erstelleAbgeschraegteGelaendeMeshes(
            geometrie = geometrie,
            auflagen = listOf(
                DreieckAuflage(
                    position = geometrie.dreiecke.first().position,
                    typ = typ,
                ),
            ),
        ).getValue(typ)

        assertEquals(27, mesh.ecken.size)
        assertEquals(39, mesh.indizes.size)
        assertEquals(3, mesh.ecken.count { it.normale.y == 1f })
        assertEquals(12, mesh.ecken.count { it.normale.y == 0f })
        assertEquals(12, mesh.ecken.count { it.normale.y in 0.01f..0.99f })
    }

    @Test
    fun `Bevel zieht die Deckflaeche nach innen und hebt sie an`() {
        val dreieck = geometrie.dreiecke.first()
        val mesh = erstelleAbgeschraegteGelaendeMeshes(
            geometrie = geometrie,
            auflagen = listOf(DreieckAuflage(dreieck.position, typ)),
        ).getValue(typ)
        val deckEcken = mesh.ecken.take(3).map(GelaendeMeshEcke::position)

        deckEcken.forEachIndexed { index, ecke ->
            val aussen = dreieck.ecken[index]
            val aussenAbstand = abstand(aussen, dreieck.mittelpunkt)
            val innenAbstand = abstand(BrettPunkt(ecke.x, ecke.z), dreieck.mittelpunkt)
            assertTrue(innenAbstand < aussenAbstand)
            assertEquals(
                OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE,
                ecke.y,
                0.0001f,
            )
        }
        val ersterBevelBeginn = mesh.ecken[7].position
        assertEquals(
            OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE - GELAENDE_BEVEL_HOEHE,
            ersterBevelBeginn.y,
            0.0001f,
        )
    }

    @Test
    fun `alle Beleuchtungsnormalen sind normiert`() {
        val mesh = erstelleAbgeschraegteGelaendeMeshes(
            geometrie = geometrie,
            auflagen = listOf(DreieckAuflage(geometrie.dreiecke.first().position, typ)),
        ).getValue(typ)

        mesh.ecken.forEach { ecke ->
            val normale = ecke.normale
            val laenge = sqrt(
                normale.x * normale.x +
                    normale.y * normale.y +
                    normale.z * normale.z,
            )
            assertEquals(1f, laenge, 0.0001f)
        }
    }

    @Test
    fun `Flaechenwicklung zeigt in Richtung der Beleuchtungsnormalen`() {
        val mesh = erstelleAbgeschraegteGelaendeMeshes(
            geometrie = geometrie,
            auflagen = listOf(DreieckAuflage(geometrie.dreiecke.first().position, typ)),
        ).getValue(typ)

        mesh.indizes.chunked(3).forEach { dreieck ->
            val a = mesh.ecken[dreieck[0]]
            val b = mesh.ecken[dreieck[1]]
            val c = mesh.ecken[dreieck[2]]
            val ab = b.position.minus(a.position)
            val ac = c.position.minus(a.position)
            val flaechenNormale = ab.kreuz(ac)
            val skalarprodukt = flaechenNormale.skalarprodukt(a.normale)

            assertTrue("Dreieck zeigt entgegen seiner Normale: $dreieck", skalarprodukt > 0f)
        }
    }

    @Test
    fun `mehrere Landdreiecke eines Typs werden in einem Mesh gebuendelt`() {
        val positionen = geometrie.dreiecke.take(2).map(GrundDreieck::position)

        val meshes = erstelleAbgeschraegteGelaendeMeshes(
            geometrie = geometrie,
            auflagen = positionen.map { position -> DreieckAuflage(position, typ) },
        )

        assertEquals(1, meshes.size)
        assertEquals(54, meshes.getValue(typ).ecken.size)
        assertEquals(78, meshes.getValue(typ).indizes.size)
    }

    @Test
    fun `Wasserdreiecke werden ohne Landfelder in einem Mesh gebuendelt`() {
        val landPosition = geometrie.dreiecke.first().position
        val mesh = requireNotNull(
            erstelleWasserMesh(
                geometrie = geometrie,
                auflagen = listOf(DreieckAuflage(landPosition, typ)),
            ),
        )
        val wasserAnzahl = geometrie.dreiecke.size - 1

        assertEquals(wasserAnzahl * 3, mesh.ecken.size)
        assertEquals(wasserAnzahl * 3, mesh.indizes.size)
        assertEquals(WASSER_DREIECK_HOEHE, mesh.ecken.first().position.y, 0.0001f)
    }

    @Test
    fun `vollstaendig belegte Karte benoetigt kein Wasser-Mesh`() {
        val auflagen = geometrie.dreiecke.map { dreieck ->
            DreieckAuflage(dreieck.position, typ)
        }

        assertEquals(null, erstelleWasserMesh(geometrie, auflagen))
    }

    @Test
    fun `die Wasserflaeche laesst die Landdreiecke frei`() {
        val land = geometrie.dreiecke.filterIndexed { index, _ -> index % 3 == 0 }
        val auflagen = land.map { DreieckAuflage(it.position, typ) }
        val mesh = requireNotNull(erstelleWasserMesh(geometrie, auflagen))
        val wasser = geometrie.dreiecke - land.toSet()

        assertTrue(mesh.ecken.all { it.position.y == WASSER_DREIECK_HOEHE })
        assertEquals(wasser.map(GrundDreieck::ecken), mesh.ecken.chunked(3).map { dreieck ->
            dreieck.map { BrettPunkt(it.position.x, it.position.z) }
        })
    }

    @Test
    fun `Aussenmeer und offene Felder sind eine ebene nach oben gerichtete Flaeche`() {
        val mesh = erstelleWasserMeshes(geometrie, emptyList())
        assertEquals(null, mesh.binnen)
        assertEquals(4 * geometrie.hexagon!!.radius * 3 + geometrie.aussenKontur().size * 6, mesh.meer.indizes.size)
        assertTrue(mesh.meer.ecken.all { it.position.y == WASSER_DREIECK_HOEHE && it.normale.y == 1f })
        mesh.meer.indizes.chunked(3).forEach { dreieck ->
            val (a, b, c) = dreieck.map { mesh.meer.ecken[it].position }
            assertTrue(b.minus(a).kreuz(c.minus(a)).y > 0f)
        }
    }

    @Test fun `Binnenmeer bekommt nur die eingeschlossenen Wasserfelder`() {
        val innen = berechneSpielbrettGeometrie(KartenHexagon(radius = 1)).dreiecke.map { it.position }.toSet()
        val land = geometrie.dreiecke.filterNot { it.position in innen }.map { DreieckAuflage(it.position, typ) }
        val wasser = erstelleWasserMeshes(geometrie, land)
        assertEquals(innen.size * 3, wasser.binnen?.indizes?.size)
        assertEquals(geometrie.aussenKontur().size * 6, wasser.meer.indizes.size)
        assertEquals(innen, binnenmeerDreiecke(geometrie, land))
    }

    @Test
    fun `Spezialauflagen werden nicht abgeschraegt`() {
        val meshes = erstelleAbgeschraegteGelaendeMeshes(
            geometrie = geometrie,
            auflagen = listOf(
                DreieckAuflage(
                    position = geometrie.dreiecke.first().position,
                    typ = DreieckTyp("Markierung", Color.Yellow),
                    ebene = AuflagenEbene.SPEZIAL,
                ),
            ),
        )

        assertTrue(meshes.isEmpty())
    }

    private fun abstand(a: BrettPunkt, b: BrettPunkt): Float = sqrt(
        (a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z),
    )

    private fun GelaendeMeshVektor.minus(anderer: GelaendeMeshVektor) = GelaendeMeshVektor(
        x = x - anderer.x,
        y = y - anderer.y,
        z = z - anderer.z,
    )

    private fun GelaendeMeshVektor.kreuz(anderer: GelaendeMeshVektor) = GelaendeMeshVektor(
        x = y * anderer.z - z * anderer.y,
        y = z * anderer.x - x * anderer.z,
        z = x * anderer.y - y * anderer.x,
    )

    private fun GelaendeMeshVektor.skalarprodukt(anderer: GelaendeMeshVektor): Float =
        x * anderer.x + y * anderer.y + z * anderer.z
}
