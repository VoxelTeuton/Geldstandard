package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelpunkt
import dev.romainguy.kotlin.math.Mat4
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import kotlin.math.atan2

internal class Fahrweg(val punkte: List<Position>, val seewegId: String? = null) {
    fun markierung(auge: Kugelpunkt? = null) = Pfadnetz().apply {
        fun sichtbar(p: Position) = auge == null ||
            p.x * auge.x + p.y * auge.y + p.z * auge.z > p.x*p.x + p.y*p.y + p.z*p.z
        for (rand in listOf(true, false)) {
            val farbe = if (rand) Color(0xFF152C3C) else Color(0xFFFFCA46)
            for (i in 1..punkte.lastIndex) {
                val a = punkte[i-1]
                val b = punkte[i]
                if (sichtbar(a) && sichtbar(b)) linie(a, b, farbe, if (rand) 7f else 4f, auswahl = true)
            }
        }
        for (p in listOf(punkte.first(), punkte.last())) {
            if (sichtbar(p)) kreis(p, .42f, 6f, Color(0xFFFFCA46), 2f)
        }
    }
}

/** +X des Modells zeigt in Fahrtrichtung, +Y aus dem Boden heraus. */
internal class Fahrzeuglage(val ort: Position, val vor: Position, val oben: Position? = null) {
    val drehung get() = if (oben == null) Rotation(y = Math.toDegrees(atan2(-vor.z, vor.x).toDouble()).toFloat())
        else Rotation()
    val ausrichtung get() = oben?.let { n ->
        val quer = Position(vor.y*n.z - vor.z*n.y, vor.z*n.x - vor.x*n.z, vor.x*n.y - vor.y*n.x)
        Mat4(vor, n, quer).toQuaternion()
    }

    fun versetzt(laengs: Float, hoehe: Float) = Position(
        ort.x + vor.x*laengs + (oben?.x ?: 0f)*hoehe,
        ort.y + vor.y*laengs + (oben?.y ?: 1f)*hoehe,
        ort.z + vor.z*laengs + (oben?.z ?: 0f)*hoehe,
    )

    fun treffer(strahl: KartenHoverStrahl, laenge: Float, breite: Float, hoehe: Float): Float? {
        val (u, r) = strahl
        if (oben != null && oben.x*(u.x-ort.x) + oben.y*(u.y-ort.y) + oben.z*(u.z-ort.z) <= 0f) return null
        fun abstand(a: Position, b: Position) = quadratischerAbstandZwischenStrahlUndStrecke(
            u.x, u.y, u.z, r.x, r.y, r.z, a, b)
        val radius = maxOf(.16f, breite * .65f)
        val achse = laenge * .38f
        // Der Rumpf liegt längs zur Spur. Bei hohen Aufbauten zählt auch der Mast.
        val rumpf = abstand(versetzt(-achse, breite/2), versetzt(achse, breite/2))
        val aufbau = abstand(ort, versetzt(0f, hoehe * .9f))
        return minOf(rumpf, aufbau).takeIf { it <= radius * radius }
    }
}

internal fun Gleispunkt.lage(hoehe: Float) = Fahrzeuglage(ort.pfadPosition(hoehe), tangente.einheit().pfadPosition(0f))

@Composable
internal fun SceneScope.FahrzeugModell(
    modelle: SpielbrettModelle, asset: SpielbrettModellAsset, lage: Fahrzeuglage,
    skala: Float = 1f, farbe: Color = Color.White, ort: Position = lage.ort,
) = SpielbrettModellNode(modelle, asset, ort, lage.drehung, Scale(skala), farbe,
    ausrichtung = lage.ausrichtung)

internal class Fahrziel(val weg: Fahrweg, var lage: Fahrzeuglage, asset: SpielbrettModellAsset, skala: Float = 1f) {
    private val laenge = asset.breite * skala
    private val breite = asset.tiefe * skala
    private val hoehe = asset.hoehe * skala

    fun treffer(strahl: KartenHoverStrahl) = lage.treffer(strahl, laenge, breite, hoehe)
}

/** Die Uhr gehört der Szene. Nur die Fahrzeugknoten lesen die Zeit. Treffer werden
 * mit derselben Lage wie die Modelle aktualisiert, ohne die Karte neu aufzubauen. */
internal class Fahrverkehr {
    private var start: Long? = null
    var millis by mutableLongStateOf(0L)
        private set
    private val ziele = mutableSetOf<Fahrziel>()
    private var anzahlWege = 0
    private var gedrueckt: Fahrweg? = null
    var markiert by mutableStateOf<Fahrweg?>(null)
        private set
    val hatVerkehr get() = anzahlWege > 0 || ziele.isNotEmpty()

    fun bild(nanos: Long) {
        val seit = start ?: nanos.also { start = it }
        if (hatVerkehr) millis = (nanos - seit) / 1_000_000L
    }

    // Eine Linie bleibt auch ausgewählt, während alle Wagen in der Halle sind.
    @Composable
    fun strecke(weg: Fahrweg) {
        DisposableEffect(this, weg) {
            anzahlWege++
            onDispose {
                anzahlWege--
                if (gedrueckt === weg) gedrueckt = null
                if (markiert === weg) markiert = null
            }
        }
    }

    @Composable
    fun fahrzeug(weg: Fahrweg, lage: Fahrzeuglage, asset: SpielbrettModellAsset, skala: Float = 1f) {
        val ziel = remember(weg, asset, skala) { Fahrziel(weg, lage, asset, skala) }
        DisposableEffect(this, ziel) { onDispose(anmelden(ziel)) }
        SideEffect { ziel.lage = lage }
    }

    fun anmelden(ziel: Fahrziel): () -> Unit {
        ziele.add(ziel)
        return { ziele.remove(ziel) }
    }

    fun aufsetzen(strahl: KartenHoverStrahl?) {
        gedrueckt = if (strahl == null) null else ziele.mapNotNull { ziel ->
            ziel.treffer(strahl)?.let { it to ziel.weg }
        }.minByOrNull { it.first }?.second
    }

    fun tippen(): Fahrweg? {
        val weg = gedrueckt
        gedrueckt = null
        markiert = weg.takeUnless { it === markiert }
        return weg
    }
}
