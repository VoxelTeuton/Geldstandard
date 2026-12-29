package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import kotlin.math.roundToInt

data class Marschweg(val ecken: List<KartenEcke>, val farbe: Color, val kriegsschiff: Boolean = false)

internal class MarschAuswahl(
    val start: KartenEcke, val ziele: List<KartenEcke>,
    val umzug: Boolean = false,
    val aufstellen: ((KartenEcke) -> Unit)? = null,
)

/** Beim Aufstellen markieren Pluszeichen die Zielecken, beim Marsch zwei Ringe Start und Ziel. */
@Composable
internal fun MarschAuswahl.Zeichnen(punkte: Baupunkte) {
    fun ort(e: KartenEcke) = punkte[KartenOrt.Ecke(e)]?.singleOrNull()
    val von = ort(start)
    val radius = with(LocalDensity.current) { 21.dp.toPx() }
    Canvas(Modifier.fillMaxSize()) {
        for (ziel in ziele) {
            val bis = ort(ziel) ?: continue
            if (aufstellen!=null) {
                if (von==null) continue
                drawLine(Tinte,von,bis,4.dp.toPx())
                drawLine(Gold,von,bis,2.dp.toPx())
            } else {
                drawCircle(Tinte,14.dp.toPx(),bis,style=Stroke(5.dp.toPx()))
                drawCircle(Gold,14.dp.toPx(),bis,style=Stroke(3.dp.toPx()))
            }
        }
        if (von==null) return@Canvas
        drawCircle(Tinte,11.dp.toPx(),von)
        drawCircle(Gold,9.dp.toPx(),von,style=Stroke(3.dp.toPx()))
    }
    if (aufstellen==null || von==null) return
    val aktion = if (umzug) "umziehen" else "aufstellen"
    for (ziel in ziele) {
        val position = ort(ziel) ?: continue
        Surface(onClick={ aufstellen(ziel) },shape=CircleShape,color=Gold,contentColor=Tinte,
            border=BorderStroke(2.dp,Tannengruen),shadowElevation=4.dp,
            modifier=Modifier.offset { IntOffset((position.x-radius).roundToInt(),(position.y-radius).roundToInt()) }
                .size(42.dp).testTag("$aktion:${ziel.x}:${ziel.y}")
                .semantics { contentDescription="Auf Ecke ${ziel.x}, ${ziel.y} $aktion" }) {
            Box(contentAlignment=Alignment.Center) { Symbol(if (umzug) Zeichen.Pfeil else Zeichen.Neu,26.dp) }
        }
    }
}
