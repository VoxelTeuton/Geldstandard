package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Die Kennungen entsprechen dem Attribut other.w in engine/src/shaders/path.vert.
private enum class PfadForm(val id: Float) {
    LINIE(0f), PFEIL(1f), AUSSPARUNG(2f), KREIS(3f), SCHRAFFUR(4f), AUSWAHL(5f), FAHRTRICHTUNG(6f),
}

internal fun BrettPunkt.pfadPosition(hoehe: Float) = Position(x, hoehe, z)

/** Ein Viereck je Abschnitt. Kamerafahrten ändern weder die Puffer noch die Zeichenreihenfolge. */
internal class Pfadnetz(val hatFront: Boolean = false) {
    private val schritt = 48
    private fun puffer(bytes: Int) = ByteBuffer.allocate(bytes).order(ByteOrder.nativeOrder())
    private var daten = puffer(4 * schritt * 16)
    val anzahl get() = daten.position() / (4 * schritt)

    private fun viereck(
        form: PfadForm, farbe: Color, a: Position, b: Position, radius: Float, versatz: Float,
        flaeche: List<Position>? = null,
    ) {
        if (daten.remaining() < 4 * schritt) {
            daten.flip()
            daten = puffer(daten.capacity() * 2).put(daten)
        }
        val argb = farbe.toArgb()
        for (i in 0..3) {
            val p = flaeche?.get(i) ?: a
            daten.putFloat(p.x).putFloat(p.y).putFloat(p.z)
            daten.putFloat(b.x).putFloat(b.y).putFloat(b.z).putFloat(form.id)
            daten.putFloat(if (i == 1 || i == 2) 1f else -1f).putFloat(if (i >= 2) 1f else -1f)
            daten.putFloat(radius).putFloat(versatz)
            daten.put((argb shr 16).toByte()).put((argb shr 8).toByte()).put(argb.toByte()).put((argb ushr 24).toByte())
        }
    }

    fun linie(a: Position, b: Position, farbe: Color, breite: Float, spur: Float = 0f, auswahl: Boolean = false) {
        if (a != b) viereck(if (auswahl) PfadForm.AUSWAHL else PfadForm.LINIE, farbe, a, b, breite / 2f, spur)
    }

    fun pfeil(a: Position, b: Position, farbe: Color, rand: Float, fahrt: Boolean = false) {
        if (a != b) viereck(if (fahrt) PfadForm.FAHRTRICHTUNG else PfadForm.PFEIL, farbe, a, b, rand, 0f)
    }

    /** Radius in Brettkoordinaten, Mindestgröße und Strichstärke in dp. */
    fun kreis(ort: Position, radius: Float, minimum: Float, farbe: Color = Color.Transparent, breite: Float = 0f) {
        val form = if (farbe == Color.Transparent) PfadForm.AUSSPARUNG else PfadForm.KREIS
        viereck(form, farbe, ort, Position(breite / 2f, 0f, 0f), radius, minimum)
    }

    fun schraffur(ecken: List<BrettPunkt>) {
        schraffurFlaeche(ecken.map { it.pfadPosition(LinienArt.GRENZE.hoehe) })
    }

    fun schraffurFlaeche(punkte: List<Position>) {
        viereck(PfadForm.SCHRAFFUR, Color(0x2440342C), punkte.first(), Position(), 0f, 0f, punkte)
    }

    fun knoten(material: MaterialInstance, prioritaet: Int): GeometryNode =
        GeometryNode(Geometry(kind = 5, bytes = daten.array().copyOf(daten.position())), material).apply {
            priority = prioritaet.toFloat()
        }
}

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.PfadNode(netz: Pfadnetz, material: MaterialInstance, schiff: Position? = null) {
    if (netz.anzahl == 0) return
    val node = remember(engine, netz, material) { netz.knoten(material, if (schiff != null) 6 else 7) }
    if (schiff != null) SideEffect { node.position = schiff }
    NodeLifecycle(node, content = null)
}
