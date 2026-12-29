package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import de.teutonstudio.zentralbank.BuildConfig
import kotlin.math.PI
import kotlin.math.sqrt

/** Meer, Binnengewässer und Brandung teilen dieselbe, von der Spieluhr unabhängige Phase. */
internal class WasserAnimation(private val loader: MaterialLoader, kugel: Boolean = false) {
    private val rund = if (kugel) 1f else 0f
    val meer = MaterialInstance(if (kugel) Shader.OCEAN else Shader.WATER)
    val binnen = MaterialInstance(Shader.WATER, metallic = 1f, mode = rund)
    val brandung = MaterialInstance(Shader.FOAM, mode = rund)

    fun aktualisieren(nanos: Long) {
        loader.engine.phase = (nanos % 48_000_000_000L * (2 * PI / 48_000_000_000L)).toFloat()
    }

    fun beleuchten(nacht: Float) { loader.engine.night = nacht }
}

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.Brandung(kueste: Kueste, material: MaterialInstance,
    position: Position = Position(0f, 0f, 0f), kurs: Float = 0f, kugel: Kugelausschnitt? = null) {
    val node = remember(engine, kueste, material, kugel) {
        fun ort(p: BrettPunkt) = kugel?.brandung(p)?.let { Position(it.x, it.y, it.z) }
            ?: Position(p.x, BRANDUNG_HOEHE, p.z)
        val ecken = buildList {
            for ((ufer, see, fels) in kueste.brandung) {
                add(Geometry.Vertex(position = ort(ufer),
                    uvCoordinate = UvCoordinate(0f, fels)))
                add(Geometry.Vertex(position = ort(see),
                    uvCoordinate = UvCoordinate(1f, fels)))
            }
        }
        val geometrie = Geometry.mesh(ecken, kueste.indizes)
        GeometryNode(geometrie, material).apply {
            isShadowCaster = false
        }
    }
    SideEffect {
        node.position = position
        node.rotation = Rotation(y = kurs)
    }
    NodeLifecycle(node, content = null)
}

internal fun HimmelsDarstellung.fensterlicht(): Float {
    val daemmerung = (1f - lichtHoeheGrad / 16f).coerceIn(0f, 1f)
    return nachtAnteil + (1f - nachtAnteil) * .46f * daemmerung * daemmerung
}

/** Eine gemeinsame Palette für alle Gebäude, unabhängig von der Spielerfarbe. */
internal class Gebaeudelicht(private val loader: MaterialLoader) {
    private val strahl = MaterialInstance(Shader.BEAM)
    fun kegel() = strahl
    fun aktualisieren(himmel: HimmelsDarstellung) { loader.engine.darkness = himmel.fensterlicht() }
}

// Vorderfläche und optische Achse der Laterne in dampflok.glb.
internal const val LOKLICHT_FRONT = .227f
internal const val LOKLICHT_HOEHE = .128f
internal const val HAFENLICHT_GLASHOEHE = .5945f
internal const val HAFENLICHT_GEFAELLE = .25f
internal const val HAFENLICHT_AUSSENWINKEL = .19f
internal const val HAFENLICHT_VORSPRUNG = .10f

/** Drehpunkt in der Mitte des achteckigen Glases von hafen_feuer.glb. */
@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.Hafenfeuer(basis: Position, faktor: Float, licht: Gebaeudelicht, nacht: Float) {
    val ort = Position(basis.x, basis.y + HAFENLICHT_GLASHOEHE * faktor, basis.z)
    Lichtkegel(ort, licht, HAFENLICHT_VORSPRUNG * faktor, 1200f + 20_000f * nacht)
}

@Composable
internal fun SceneScope.Lokscheinwerfer(punkt: Gleispunkt, kurs: Rotation, licht: Gebaeudelicht, dunkelheit: Float) {
    val front = punkt.versetzt(LOKLICHT_FRONT, 0f)
    val ort = Position(front.x, GLEIS_OBERKANTE + LOKLICHT_HOEHE, front.z)
    Lichtkegel(ort, licht, .008f, 950f * dunkelheit, kurs)
}

/** Gemeinsame lokale +X-Achse für den sichtbaren Strahl und seine Schattenkarte. */
@SuppressLint("RestrictedApi")
@Composable
private fun SceneScope.Lichtkegel(
    ort: Position, licht: Gebaeudelicht, vorsprung: Float, staerke: Float, kurs: Rotation? = null,
) {
    val lok = kurs != null
    val dx = 1f / sqrt(1f + HAFENLICHT_GEFAELLE * HAFENLICHT_GEFAELLE)
    val richtung = Direction(dx, -HAFENLICHT_GEFAELLE * dx, 0f)
    val kegel = remember(engine, licht, lok) {
        // Der Shader berechnet den weichen Rand aus dem Radius .034 + .46 * u.
        // Für die kurze Loklaterne nur den vorderen Teil des Kegels verwenden.
        val ecken = buildList {
            for (ende in listOf(0f, 1f)) for (seite in listOf(-1f, 1f)) {
                val x = if (lok) vorsprung + ende * 1.24f else .075f + ende * 3.9f
                val u = if (lok) (.015f + .20f * ende - .034f) / .46f else ende
                val radius = (.034f + .46f * u) * seite
                add(Geometry.Vertex(position = Position(x, -HAFENLICHT_GEFAELLE * x, radius),
                    // Die beleuchtete Seite zeigt unabhängig vom Blickwinkel zur Lampe.
                    normal = -richtung,
                    uvCoordinate = UvCoordinate(u, .5f + radius)))
            }
        }
        val geometrie = Geometry.mesh(ecken, listOf(0, 1, 2, 1, 3, 2))
        GeometryNode(geometrie, licht.kegel()).apply {
            isShadowCaster = false
            if (!lok) {
                val versatz = (ort.x * 47f + ort.z * 83f) % 360f
                onFrame = { nanos ->
                    val fest = if (BuildConfig.DEBUG) Spielbrett3DInstrumentierung.festerHafenwinkelGrad else null
                    rotation = Rotation(y = fest ?: (versatz + (nanos % 5_000_000_000L) * 7.2e-8f))
                }
            }
        }
    }
    SideEffect {
        kegel.position = ort
        if (kurs != null) kegel.rotation = kurs
    }
    NodeLifecycle(kegel) {
        Spotlight(Position(vorsprung, -HAFENLICHT_GEFAELLE * vorsprung, 0f),
            range = if (lok) 1.45f else 4.8f, intensity = staerke / 900f)
    }
}

/** Gemeinsame Rumpfkontur in lokalen Koordinaten, mit dem Brandungsmaterial der Küste. */
internal val schiffssaum by lazy {
    val ring = List(32) { i ->
        val winkel = i * PI / 16
        val x = kotlin.math.cos(winkel).toFloat()
        val z = kotlin.math.sin(winkel).toFloat()
        Brandungspunkt(BrettPunkt(.313f * x, .084f * z), BrettPunkt(.395f * x, .16f * z), -1f)
    }
    Kueste(null, null, ring, ring.indices.flatMap { i ->
        val a = i * 2
        val b = (i + 1) % ring.size * 2
        listOf(a, a + 1, b, b, a + 1, b + 1)
    })
}
