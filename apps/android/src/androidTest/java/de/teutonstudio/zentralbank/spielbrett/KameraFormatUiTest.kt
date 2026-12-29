package de.teutonstudio.zentralbank.spielbrett

import android.content.pm.ActivityInfo
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ActivityScenario
import de.teutonstudio.zentralbank.MainActivity
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHexagon
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBOracleRechnerTheme
import org.junit.Assert.*
import org.junit.Test

class KameraFormatUiTest {
    @Test fun drehenBehaeltActivityKameraUndGelaende() {
        val modell = Spielbrett3DModell(KartenHexagon(radius = 4))
        val feld = berechneSpielbrettGeometrie(modell.hexagon).dreiecke.first().position.zuKartenFeld()
        val messung = Spielbrett3DInstrumentierung
        val vorher = messung.anzahlGelaendeAufbauten()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var start: MainActivity
            var format = IntSize.Zero
            scenario.onActivity { activity ->
                start = activity
                activity.setContent {
                    CZBOracleRechnerTheme {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val brett = rememberBeweglichesBrett { platz ->
                                Spielbrett3D(modell, platz.onSizeChanged { format = it }, spielDarstellung = true)
                            }
                            if (maxWidth > maxHeight) Row { brett(Modifier.fillMaxSize()) }
                            else Column { brett(Modifier.fillMaxSize()) }
                        }
                    }
                }
            }

            // Auf ein projiziertes Bild in der neuen Größe warten, auch bei langsamer GPU.
            fun bild(quer: Boolean?, erwartet: Offset? = null): Offset {
                val frist = SystemClock.uptimeMillis() + 20000
                while (SystemClock.uptimeMillis() < frist) {
                    var punkt: Offset? = null
                    scenario.onActivity {
                        assertSame(start, it)
                        if (format.width <= 0 || format.height <= 0 ||
                            quer != null && (format.width > format.height) != quer ||
                            messung.anzahlGelaendeAufbauten() <= vorher) return@onActivity
                        val pixel = messung.feldProjektion?.invoke(feld) ?: return@onActivity
                        val mitte = Offset(format.width / 2f, format.height / 2f)
                        val normiert = (pixel - mitte) / format.kurzeSeite().toFloat()
                        if (normiert.x.isFinite() && normiert.y.isFinite() && normiert.getDistance() > .01f &&
                            (erwartet == null || (normiert - erwartet).getDistance() < .002f)) punkt = normiert
                    }
                    punkt?.let { return it }
                    SystemClock.sleep(50)
                }
                error("Keine passende Projektion für Querformat=$quer bei $format")
            }

            val referenz = bild(null)
            val quer = format.width > format.height
            val projektion = messung.feldProjektion
            val aufbauten = messung.anzahlGelaendeAufbauten()
            for (ziel in listOf(!quer, quer)) {
                scenario.onActivity {
                    it.requestedOrientation = if (ziel) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                bild(ziel, referenz)
                assertSame(projektion, messung.feldProjektion)
                assertEquals(aufbauten, messung.anzahlGelaendeAufbauten())
            }
        }
    }
}
