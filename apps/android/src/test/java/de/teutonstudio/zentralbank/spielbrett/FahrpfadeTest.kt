package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test

class FahrpfadeTest {
    private val hex = KartenHexagon(radius = 7)
    private val geo = berechneSpielbrettGeometrie(hex)
    private val ecken = (-5..5).map { x -> KartenEcke(x, if (x % 2 == 0) 0 else 2) }
    private val land = DreieckTyp("Land", Color.Green)

    private fun schiff(weg: List<KartenEcke>): KantenObjektAuflage {
        val route = weg.zipWithNext(KartenKante::zwischen)
        return KantenObjektAuflage(route.first(), SpielObjektTyp("Schiff", Color.Blue, SpielObjektForm.FRACHTSCHIFF),
            bewegungsRoute = route, routenStart = weg.first())
    }

    private fun pruefeVorwaertsfahrt(fahrt: Frachtschifffahrt) {
        for (spur in listOf(fahrt.hin, fahrt.zurueck)) {
            for ((a,b) in spur.punkte.zipWithNext()) {
                val d = b.ort - a.ort
                assertTrue(d.x * a.tangente.x + d.z * a.tangente.z > 0f)
            }
        }
    }

    @Test fun aufOffenerSeeVerlaufenLinieUndBeideFahrspurenGerade() {
        val hin = schiff(ecken)
        val rueck = schiff(ecken.reversed())
        val plan = geo.gleisplan(listOf(hin, rueck), emptyList(), emptyList())
        val linie = plan.seewegPunkte(hin.bewegungsRoute, ecken.first()).map { it.ort }
        assertEquals(geo.punkt(ecken.first()), linie.first())
        assertEquals(geo.punkt(ecken.last()), linie.last())
        assertEquals(linie.reversed(), plan.seewegPunkte(rueck.bewegungsRoute, ecken.last()).map { it.ort })
        val fahrt = requireNotNull(hin.frachtschifffahrt(geo, plan))
        assertEquals(hin.bewegungsRoute, fahrt.abschnitte.map { it.kante })
        for (punkte in listOf(linie, fahrt.hin.punkte.map { it.ort }, fahrt.zurueck.punkte.map { it.ort })) {
            val innen = punkte.filter { kotlin.math.abs(it.x) < 3f }
            assertTrue(innen.size >= 5)
            assertTrue(innen.maxOf { it.z } - innen.minOf { it.z } < .001f)
        }
        pruefeVorwaertsfahrt(fahrt)
    }

    @Test fun nachDerWendeAmStegFaelltDasBootNichtZurueck() {
        val boot = schiff(ecken.take(4))
        val plan = geo.gleisplan(listOf(boot), emptyList(), emptyList())
        val fahrt = requireNotNull(seeweg(geo, plan, boot.bewegungsRoute, ecken.first(), amSteg = true))
        pruefeVorwaertsfahrt(fahrt)
    }

    @Test fun pfeileAufSeeFolgenDerFahrtUndBehaltenJedenSchritt() {
        val modell = Spielbrett3DModell(hex, kantenObjekte = listOf(schiff(ecken)))
        val plan = geo.gleisplan(modell)
        val marsch = Marschweg(ecken, Color.Red)
        val bild = militaerkarte(modell, geo, plan, null, marschwege = listOf(marsch))
        val pfeile = bild.linien.single { it.art.pfeil }.punkte
        assertEquals(ecken.map { plan.fahrpunkte[it] ?: geo.punkt(it) }, pfeile)
    }

    @Test fun kuesteAbzweigUndGemeinsamerAnlegerBleibenFest() {
        val hin = schiff(ecken)
        val k = ecken[3]
        val insel = angrenzendeFelder(k).first { feld -> feld.kanten().none { it in hin.bewegungsRoute } }
        val ast = schiff(listOf(ecken[5], KartenEcke(2, 0)))
        val teil = schiff(ecken.drop(7))
        val plan = geo.gleisplan(listOf(hin, ast, teil), emptyList(), listOf(DreieckAuflage(insel.zu3DPosition(), land)))
        assertFalse(k in plan.fahrpunkte)
        assertFalse(ecken[5] in plan.fahrpunkte)
        assertFalse(ecken[7] in plan.fahrpunkte)
        assertEquals(geo.punkt(ecken[7]), plan.seewegPunkte(teil.bewegungsRoute, ecken[7]).first().ort)
        assertTrue(ecken[8] in plan.fahrpunkte)
    }

    @Test fun linieBeideFahrspurenUndMarschHaltenAbstandZurInselspitze() {
        val weg = ecken.take(2) + listOf(-3 to -2,-2 to -4,0 to -4,2 to -4,3 to -2)
            .map { KartenEcke(it.first,it.second) } + ecken.takeLast(2)
        val spitze = KartenEcke(0,-4)
        val insel = angrenzendeFelder(KartenEcke(0,0)) +
            angrenzendeFelder(spitze).single { f -> f.ecken().count { it.y == -2 } == 2 }
        val hin = schiff(weg)
        val modell = Spielbrett3DModell(hex, insel.map { DreieckAuflage(it.zu3DPosition(), land) },
            kantenObjekte = listOf(hin))
        val plan = geo.gleisplan(modell)
        val linie = plan.seewegPunkte(hin.bewegungsRoute, weg.first()).map { it.ort }
        val fahrt = requireNotNull(hin.frachtschifffahrt(geo,plan))
        val marsch = militaerkarte(modell,geo,plan,null,marschwege=listOf(Marschweg(weg, Color.Red)))
            .linien.single { it.art.pfeil }.punkte
        val kap = requireNotNull(geo.punkt(spitze))
        for (punkte in listOf(linie, marsch, fahrt.hin.punkte.map { it.ort }, fahrt.zurueck.punkte.map { it.ort })) {
            for ((a,b) in punkte.zipWithNext()) {
                for (i in 0..20) {
                    val ort = a + (b-a) * (i/20f)
                    assertTrue(geo.treffer(ort)?.position?.zuKartenFeld() !in insel)
                    assertTrue(kotlin.math.hypot(ort.x-kap.x, ort.z-kap.z) > .25f)
                }
            }
        }
        assertEquals(geo.punkt(weg.first()),linie.first())
        assertEquals(geo.punkt(weg.last()),linie.last())
    }

    @Test fun durchfahrtBleibtVorDerKuesteAuchWennEineAndereRouteDortAnlegt() {
        val weg = (-2..2).map { KartenEcke(2*it,0) }
        val kap = weg[2]
        val insel = angrenzendeFelder(kap).single { f -> f.ecken().count { it.y == 2 } == 2 }
        val vorbei = schiff(weg)
        val zumKap = schiff(weg.take(3))
        val plan = geo.gleisplan(listOf(vorbei,zumKap), emptyList(), listOf(DreieckAuflage(insel.zu3DPosition(),land)))
        val linie = plan.seewegPunkte(vorbei.bewegungsRoute,weg.first())
        assertTrue(linie.all { it.ort != geo.punkt(kap) })
        assertEquals(geo.punkt(kap),plan.seewegPunkte(zumKap.bewegungsRoute,weg.first()).last().ort)
        assertEquals(geo.punkt(kap),plan.seewegPunkte(zumKap.bewegungsRoute.reversed(),kap).first().ort)
    }

    @Test fun beimMarschAufDerKuestenkanteWeichtNurDasSchiffAus() {
        val weg = listOf(KartenEcke(-2,0),KartenEcke(0,0),KartenEcke(2,0))
        val land = angrenzendeFelder(weg[1]).filter { f -> f.ecken().any { it.y > 0 } }
            .map { it.zu3DPosition() }.toSet()
        fun punkte(schiff: Boolean) = Marschweg(weg, Color.Blue, kriegsschiff = schiff)
            .seemarsch(land::contains, geo::punkt, geo::pfadMitte, geo::kuestenpunkt)
        assertEquals(weg.map(geo::punkt),punkte(false))
        val wasser = punkte(true)
        assertEquals(geo.punkt(weg.first()),wasser.first())
        assertEquals(geo.punkt(weg.last()),wasser.last())
        assertTrue(wasser[1]!!.z < 0f)
    }

    @Test fun kugelWeichtAnDerInselspitzeSeewaertsAus() {
        val feld = Kugelnetz.R30.felder.first()
        val kap = feld.ecken().last()
        val frei = benachbarteEcken(kap).filter { it !in feld.ecken() }
        val weg = listOf(frei.first(), kap, frei.last())
        val modell = Spielbrett3DModell(KartenHexagon(radius = Kugelnetz.R30.seite, kugel = true),
            listOf(DreieckAuflage(feld.zu3DPosition(),land)), kantenObjekte = listOf(schiff(weg)))
        val punkte = modell.kugelFahrpunkte().see
        assertEquals(setOf(kap),punkte.keys)
        val mitte = KartenOrt.Feld(feld).kugelMitte()
        assertTrue((punkte.getValue(kap) - mitte).laenge() > (Kugelnetz.punkt(kap) - mitte).laenge())
        assertEquals(1.0,punkte.getValue(kap).laenge(),1e-10)
    }

    @Test fun kutscheNutztAnLandDieGleicheLinieWieDieKarte() {
        val kutsche = schiff(ecken).copy(typ = SpielObjektTyp("Kutsche", Color.Blue, SpielObjektForm.ABBAUEINHEIT,
            modellAsset = SpielbrettModellAsset.KUTSCHE))
        val modell = Spielbrett3DModell(hex, hex.felder().map { DreieckAuflage(it.zu3DPosition(), land) },
            kantenObjekte = listOf(kutsche))
        val plan = geo.gleisplan(modell)
        val weg = requireNotNull(kutsche.kutschenpunkte(geo, plan))
        assertEquals(weg, militaerkarte(modell, geo, plan, null).linien.single().punkte)
        assertEquals(ecken.map(geo::punkt),weg)
        assertEquals(weg,kutsche.copy(zielbetrieb=angrenzendeFelder(ecken.last()).first().zu3DPosition())
            .kutschenpunkte(geo,plan))
    }

    @Test fun kugelGlaettetAuchUeberDieGemeinsameKanteZweierDreiecke() {
        val feld = Kugelnetz.R30.felder.first()
        val (a, b, c) = feld.ecken()
        val nebenan = angrenzendeFelder(KartenKante.zwischen(b,c)).single { it != feld }
        val d = nebenan.ecken().single { it != b && it != c }
        val modell = Spielbrett3DModell(KartenHexagon(radius = Kugelnetz.R30.seite, kugel = true),
            kantenObjekte = listOf(schiff(listOf(a,b,c,d))))
        val punkte = modell.kugelFahrpunkte().see
        assertEquals(setOf(b,c), punkte.keys)
        val normale = (Kugelnetz.punkt(a) kreuz Kugelnetz.punkt(d)).normiert()
        for ((e, punkt) in punkte) {
            assertEquals(1.0, punkt.laenge(), 1e-10)
            assertTrue(kotlin.math.abs(punkt mal normale) < kotlin.math.abs(Kugelnetz.punkt(e) mal normale))
        }
    }
}
