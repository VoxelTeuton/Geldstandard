package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHexagon
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import org.junit.Assert.*
import org.junit.Test

class SpielbrettProjektionTest {
    @Test fun draufsichtBeruecksichtigtDieLeistenAuchBeimDrehen() {
        val frei = Rect(200f, 0f, 1000f, 600f)
        val blick = BetrachtungsTransformation(
            neigungGrad = BetrachtungsTransformation.DRAUFSICHT_GRAD, fokusX = 1f, fokusZ = 2f,
        )
        fun kamera(winkel: Float) = berechneSpielbrettKamera(
            blick.copy(azimutGrad = winkel), 20f, IntSize(1000, 600), frei,
        )
        val gerade = kamera(0f)
        val gedreht = kamera(90f)
        assertEquals(frei.center, gerade.kartenMitte)
        assertEquals(-2.6f, gerade.fokus.x, .0001f)
        assertEquals(2f, gerade.fokus.z, .0001f)
        assertEquals(1f, gedreht.fokus.x, .0001f)
        assertEquals(5.6f, gedreht.fokus.z, .0001f)
        assertEquals(gerade.abstand, gedreht.abstand, .0001f)
    }

    @Test fun schraegblickBegrenztDenZoomUndVertraegtEinNochUngemessenesBrett() {
        val blick = BetrachtungsTransformation(zoom = 5f, fokusX = 4f, fokusZ = -2f)
        val kamera = berechneSpielbrettKamera(blick, 10f, IntSize.Zero, null)
        assertNull(kamera.welteinheitenProPixel(blick.zoom))
        assertEquals(3f * GRUNDDREIECK_SEITENLAENGE, kamera.abstand, .0001f)
        assertEquals(4f, kamera.fokus.x, .0001f)
        assertEquals(-2f, kamera.fokus.z, .0001f)
    }

    @Test fun ebenentrefferLiegtVorDerKameraUndAufDerRichtigenHoehe() {
        fun strahl(y: Float) = KartenHoverStrahl(GelaendeMeshVektor(1f, 4f, 2f), GelaendeMeshVektor(1f, y, -2f))
        assertEquals(BrettPunkt(3f, -2f), strahl(-1f).schnittpunkt(2f))
        assertEquals(BrettPunkt(5f, -6f), strahl(-1f).schnittpunkt(0f))
        assertNull(strahl(1f).schnittpunkt(0f))
        assertNull(strahl(-.00001f).schnittpunkt(0f))
    }

    @Test fun baupunkteNutzenDieHoeheDesTippsUndNurVollstaendigeUmrisse() {
        val (wasser, oel, land, rand) = berechneSpielbrettGeometrie(KartenHexagon(radius = 2))
            .dreiecke.take(4).map { KartenOrt.Feld(it.position.zuKartenFeld()) }
        val punkt = BrettPunkt(1f, 2f)
        val anker = listOf<KartenOrt>(wasser, oel, land).associateWith { listOf(punkt) } +
            (rand to listOf(punkt, BrettPunkt(-1f, 0f)))
        val tipp = KartenHoverBild(wasser, emptyList(), -.2f)
        val oelfelder = listOf(wasser, oel).associate { it.position.zu3DPosition() to .5f }
        val pixel = projiziereBaupunkte(anker, tipp, oelfelder) { p ->
            if (p.x < 0f) null else Offset(p.x, p.y)
        }
        assertEquals(listOf(Offset(1f, -.2f)), pixel[wasser])
        assertEquals(listOf(Offset(1f, .5f)), pixel[oel])
        assertEquals(listOf(Offset(1f, PLANUNGS_RASTER_HOEHE)), pixel[land])
        assertFalse(rand in pixel)
    }
}
