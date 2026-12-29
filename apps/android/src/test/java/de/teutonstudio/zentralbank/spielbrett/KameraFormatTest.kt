package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelnetz
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.atan

class KameraFormatTest {
    private val quer = IntSize(1600, 900)
    private val hoch = IntSize(900, 1600)
    private val blick = BetrachtungsTransformation(zoom = 2.4f, azimutGrad = 37f, fokusX = 7f, fokusZ = -4f)

    // Filament verwendet die gesamte Sensorhöhe, auch wenn Leisten das Brett überdecken.
    private fun IntSize.brennweitePixel(anteil: Double = 1.0) =
        height * brennweiteMm(width.toDouble() / height, anteil) / 24.0

    @Test fun beimDrehenTauschenNurDieBildwinkelDieAchsen() {
        for (format in listOf(quer, IntSize(900, 900), IntSize(1920, 800))) {
            val gedreht = IntSize(format.height, format.width)
            fun winkel(breite: Int, bild: IntSize) = 2 * atan(breite / (2 * bild.brennweitePixel()))
            assertEquals(28.0, brennweiteMm(format.width.toDouble() / format.height, 1.0), 1e-10)
            assertEquals(winkel(format.width, format), winkel(gedreht.height, gedreht), 1e-10)
            assertEquals(winkel(format.height, format), winkel(gedreht.width, gedreht), 1e-10)
        }
    }

    @Test fun schraegblickBehaeltPoseZoomUndGestenmassstab() {
        val start = berechneSpielbrettKamera(blick, 20f, quer, null)
        for (format in listOf(hoch, IntSize(900, 900), quer)) {
            val kamera = berechneSpielbrettKamera(blick, 20f, format, null)
            assertEquals(start, kamera)
            val erwartet = kamera.abstand / format.brennweitePixel()
            assertEquals(erwartet.toFloat(), kamera.welteinheitenProPixel(blick.zoom)!!, 1e-6f)
        }
    }

    @Test fun draufsichtKorrigiertLeistenOhneNeueZoomgrenze() {
        val karte = blick.copy(neigungGrad = 90f, zoom = 10f)
        val links = Rect(140f, 60f, 1600f, 860f)
        val unten = Rect(100f, 80f, 850f, 1340f)
        val start = berechneSpielbrettKamera(karte, 20f, quer, links)
        for ((format, frei) in listOf(hoch to unten, quer to links)) {
            val kamera = berechneSpielbrettKamera(karte, 20f, format, frei)
            assertEquals(start.maximalerZoom, kamera.maximalerZoom, 0f)
            assertEquals(start.abstand, kamera.abstand, 0f)
            assertEquals(frei.center, kamera.kartenMitte)
            val massstab = kamera.abstand / format.brennweitePixel(kamera.nutzbarerAnteil)
            assertEquals(massstab.toFloat(), kamera.welteinheitenProPixel(karte.zoom)!!, 1e-6f)
            assertEquals(21.6, massstab * frei.minDimension * kamera.maximalerZoom, 1e-4)
            if (format == quer) assertEquals(start, kamera)
        }
    }

    @Test fun globusBehaeltBeiFormatwechselAuchAbseitsDerMitteDenTreffer() {
        val netz = Kugelnetz.R30
        val feld = Kugeldreieck(netz.felder.first())
        val ziel = feld.mitte.kugelBlick(blick, 6f)
        val punkt = (feld.mitte + feld.punkte.first()).normiert()
        val start = Kugelkamera(ziel, quer, netz)
        val delta = requireNotNull(start.pixel(punkt)) - Offset(800f, 450f)
        for (format in listOf(hoch, quer)) {
            val kamera = Kugelkamera(ziel, format, netz)
            assertEquals(start.auge, kamera.auge)
            assertEquals(start.maxZoom, kamera.maxZoom, 0f)
            val pixel = Offset(format.width / 2f, format.height / 2f) + delta
            assertEquals(pixel.x, kamera.pixel(punkt)!!.x, .001f)
            assertEquals(pixel.y, kamera.pixel(punkt)!!.y, .001f)
            assertEquals(feld.feld, kugelTreffer(kamera.auge, kamera.strahl(pixel), netz)?.position?.zuKartenFeld())
            assertEquals(start.schwenken(delta), kamera.schwenken(delta))
        }
    }
}
