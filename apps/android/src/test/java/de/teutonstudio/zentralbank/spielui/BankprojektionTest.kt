package de.teutonstudio.zentralbank.spielui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class BankprojektionTest {
    @Test fun orthografischeKameraPasstDasFesteModellInBeideFormateEin() {
        val hoehe = Math.toRadians(12.0).toFloat()
        for (aspekt in listOf(.5f, 1f, 2f)) {
            val fenster = Bankblick().ausschnitt(Bankprojektion(aspekt, 0f, hoehe))
            val mass = minOf(aspekt * .93f / 8.31f, .94f / (4.83f * cos(hoehe) + 4.86f * sin(hoehe)))
            assertEquals(0f, (fenster.center - Offset(.5f, .5f)).getDistance(), .000001f)
            assertEquals(mass, .1f / fenster.width, .00001f)
            assertEquals(fenster.width, fenster.height, .00001f)
        }
    }

    @Test fun verschobenerZoomBleibtAufDemselbenModellpunkt() {
        val blick = Bankblick()
        fun projektion(aspekt: Float) = Bankprojektion(aspekt, .3f, .7f)
        val quer = projektion(1.7f)
        val hoch = projektion(1f / 1.7f)
        val anker = Offset(.6f, .4f)
        val bewegung = Offset(.04f, .02f)
        val anfang = blick.ausschnitt(quer)
        blick.zoomen(quer, anker, bewegung, 2f)
        val zoom = blick.ausschnitt(quer)
        fun Rect.punkt(p: Offset) = topLeft + p * width
        assertEquals(0f, (anfang.punkt(anker) - zoom.punkt(anker + bewegung)).getDistance(), .00001f)
        val gedreht = blick.ausschnitt(hoch)
        assertEquals((zoom.center.x - .5f) * 1.7f, (gedreht.center.x - .5f) / 1.7f, .00001f)
        assertEquals(zoom.center.y, gedreht.center.y, .00001f)
        assertEquals(.5f, gedreht.width / Bankblick().ausschnitt(hoch).width, .00001f)
        assertEquals(zoom, blick.ausschnitt(quer))
    }
}
