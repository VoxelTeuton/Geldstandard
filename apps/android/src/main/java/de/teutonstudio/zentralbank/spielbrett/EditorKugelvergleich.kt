package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate

/** Beide Hälften nutzen dieselben projizierten Ecken und wechseln das Bild gemeinsam. */
@Composable
internal fun Kugelvergleich(
    karten: List<KartenVorlage>, blick: EditorBlick, markiert: Set<KartenFeld>, modifier: Modifier,
) {
    var groesse by remember { mutableStateOf(IntSize.Zero) }
    val aktuell by rememberUpdatedState(markiert)
    val bild by produceState<ImageBitmap?>(null, karten, groesse) {
        val format = groesse
        if (format.width < karten.size || format.height == 0) return@produceState
        val teiche = karten.map { k -> k.spezialfelder.flatMap { it.positionen }.toHashSet() }
        // Beim schnellen Drehen bleibt das letzte vollständige Bild sichtbar.
        snapshotFlow { blick.kugel.transformation to aktuell }.conflate().collect { (kamera, felder) ->
            value = withContext(Dispatchers.Default) { zeichneVergleich(karten, teiche, format, kamera, felder) }
        }
    }
    Canvas(modifier.sternenhimmel().onSizeChanged { groesse = it }
        .semantics { contentDescription = "Kugelvergleich" }
        .pointerInput(blick) {
            detectTransformGestures { mitte, pan, zoom, drehen ->
                blick.bewegen(karten.first().hexagon, IntSize(size.width / karten.size, size.height), mitte, pan, zoom, drehen)
            }
        }) {
        bild?.let { drawImage(it) }
    }
}

private suspend fun zeichneVergleich(
    karten: List<KartenVorlage>, teiche: List<Set<KartenFeld>>, format: IntSize,
    blick: BetrachtungsTransformation, markiert: Set<KartenFeld>,
): ImageBitmap {
    val netz = karten.first().hexagon.kugelnetz
    val breite = format.width / karten.size
    val kamera = Kugelkamera(blick, IntSize(breite, format.height), netz)
    val bild = ImageBitmap(format.width, format.height)
    val canvas = androidx.compose.ui.graphics.Canvas(bild)
    val farbe = Paint().apply { isAntiAlias = false }
    val rand = Paint().apply { color = Color.Yellow; style = PaintingStyle.Stroke; strokeWidth = 2.5f }
    val pfad = Path()
    val licht = (kamera.normal + kamera.auf * .45).normiert()
    val pixel = Array(netz.eckenzahl) { i -> kamera.projektion(netz.punkt(i)) }
    val kontext = currentCoroutineContext()
    for ((i, f) in netz.felder.withIndex()) {
        if (i % 1024 == 0) kontext.ensureActive()
        val (ea, eb, ec) = f.ecken()
        val a = pixel[ea.x] ?: continue
        val b = pixel[eb.x] ?: continue
        val c = pixel[ec.x] ?: continue
        if ((b.x - a.x) * (c.y - a.y) >= (b.y - a.y) * (c.x - a.x)) continue
        if (maxOf(a.x, b.x, c.x) < 0 || minOf(a.x, b.x, c.x) >= breite ||
            maxOf(a.y, b.y, c.y) < 0 || minOf(a.y, b.y, c.y) >= format.height) continue
        val hell = (.48 + .52 * (netz.punkt(ea.x) mal licht)).toFloat().coerceIn(.24f, 1f)
        for ((seite, karte) in karten.withIndex()) {
            val x = (breite * seite).toFloat()
            val clip = minOf(a.x, b.x, c.x) < 0 || maxOf(a.x, b.x, c.x) >= breite
            if (clip) {
                canvas.save()
                canvas.clipRect(x, 0f, x + breite, format.height.toFloat())
            }
            pfad.reset()
            pfad.moveTo(a.x + x, a.y)
            pfad.lineTo(b.x + x, b.y)
            pfad.lineTo(c.x + x, c.y)
            pfad.close()
            val grund = if (f in teiche[seite]) Color(0xff48c9da)
                else DraufsichtGelaendeFarben[karte.landNachPosition[f]] ?: Color(0xff1565a8)
            farbe.color = lerp(Color(0xff04182b), grund, hell)
            canvas.drawPath(pfad, farbe)
            karte.vorkommenAn(f)?.let {
                farbe.color = VorkommensDarstellung.getValue(it)
                canvas.drawCircle((a + b + c) / 3f + Offset(x, 0f), 3f, farbe)
            }
            if (f in markiert) canvas.drawPath(pfad, rand)
            if (clip) canvas.restore()
        }
    }
    return bild
}
