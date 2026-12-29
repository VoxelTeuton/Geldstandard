package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/** Die Sterne bleiben im Bildschirmraum. Auch beim Drehen ändert sich ihr Muster nicht. */
internal fun Modifier.sternenhimmel() = drawWithCache {
    val zufall = Random(1977)
    val mass = (size.minDimension / 320f).coerceIn(.75f, 1.dp.toPx())
    val anzahl = (size.width * size.height / (mass * mass * 780f)).toInt().coerceIn(24, 1800)
    val himmel = Brush.linearGradient(listOf(Color(0xFF030815), Color(0xFF11213B), Color(0xFF040C19)))
    val licht = listOf(Color(0xFFBCD9FF), Color(0xFFE6F4FF), Color(0xFFFFE6CC))
    val sterne = List(anzahl) {
        val punkt = Offset(zufall.nextFloat()*size.width, zufall.nextFloat()*size.height)
        val leuchten = zufall.nextFloat()
        val radius = mass * (.38f + .8f*leuchten*leuchten)
        Triple(punkt, radius, licht.random(zufall).copy(alpha=.27f+.73f*leuchten))
    }
    onDrawBehind {
        drawRect(himmel)
        for ((p,r,farbe) in sterne) {
            if (r > mass) {
                drawCircle(farbe.copy(alpha=.06f), 4*r, p)
                drawCircle(farbe.copy(alpha=.16f), 2*r, p)
            }
            drawCircle(farbe, r, p)
        }
    }
}
