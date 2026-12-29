package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.modell.KartenVorlage
import de.teutonstudio.zentralbank.fachlogik.modell.ecken
import de.teutonstudio.zentralbank.spielbrett.DraufsichtGelaendeFarben
import de.teutonstudio.zentralbank.spielbrett.Kugelminiatur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
internal fun KartenMiniatur(karte: KartenVorlage, beschreibung: String) {
    Box(Modifier.size(84.dp, 72.dp).clip(MaterialTheme.shapes.small).semantics {
        contentDescription = "Kartenvorschau $beschreibung"
    }) {
        key(karte.id) {
            if (karte.hexagon.kugel) {
                Kugelminiatur(karte, Modifier.fillMaxSize())
            } else {
                val bild by produceState<ImageBitmap?>(null, karte) { value = miniatur(karte) }
                bild?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
            }
        }
    }
}

// Feste Bildgröße unabhängig vom Kartenradius. Die Liste braucht weder ein
// vollständiges Wasserraster noch die im Spiel nach und nach sichtbaren Rohstoffe.
private suspend fun miniatur(karte: KartenVorlage) = withContext(Dispatchers.Default) {
    val bild = ImageBitmap(336, 288)
    val canvas = Canvas(bild)
    val wasser = Paint().apply { color = Color(0xFF1565A8) }
    val rand = Path().apply {
        moveTo(2f, 144f)
        lineTo(85f, 0f)
        lineTo(251f, 0f)
        lineTo(334f, 144f)
        lineTo(251f, 288f)
        lineTo(85f, 288f)
        close()
    }
    canvas.drawPath(rand, wasser)
    val mitte = karte.hexagon.zentrum
    val faktor = 83f / karte.hexagon.radius
    val farbe = Paint().apply { isAntiAlias = false }
    val pfad = Path()
    for ((i, feld) in karte.landfelder.withIndex()) {
        if (i % 512 == 0) ensureActive()
        pfad.reset()
        feld.position.ecken().forEachIndexed { index, ecke ->
            val x = 168f + (ecke.x - mitte.x) * faktor
            val y = 144f + (ecke.y - mitte.y) * faktor * .8660254f
            if (index == 0) pfad.moveTo(x, y) else pfad.lineTo(x, y)
        }
        pfad.close()
        farbe.color = DraufsichtGelaendeFarben.getValue(feld.gelaende)
        canvas.drawPath(pfad, farbe)
    }
    bild
}
