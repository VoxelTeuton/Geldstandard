package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.planung.GeplanteBewegung
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.google.android.filament.View
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.utils.cullingProjectionTransform
import io.github.sceneview.utils.viewTransform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun vorbereitetePfadkarte(
    modell: Spielbrett3DModell,
    geometrie: SpielbrettGeometrie,
    plan: Gleisplan,
    lage: MilitaerLage?,
    bewegungen: List<GeplanteBewegung>,
    modus: PfadModus,
    hafen: KartenEcke?,
    marschwege: List<Marschweg>,
): Pfadnetz? = key(remember(modell, geometrie, plan, lage, bewegungen, modus, hafen, marschwege) { Any() }) {
    produceState<Pfadnetz?>(null) {
        value = withContext(Dispatchers.Default) {
            militaerkarte(modell, geometrie, plan, lage, bewegungen, modus, hafen, marschwege).pfadnetz()
        }
    }.value
}

/** Dieselbe perspektivische Projektion wie SceneView.worldToScreen, einmal pro Bild ausgelesen. */
internal data class PfadBlick(val matrix: Transform, val breite: Int, val hoehe: Int, val nahgrenze: Float) {
    fun punkt(p: BrettPunkt, y: Float): Offset? = punkt(Float4(p.x, y, p.z, 1f))
    fun punkt(p: Position): Offset? = punkt(Float4(p, 1f))

    private fun punkt(welt: Float4): Offset? {
        val clip = matrix * welt
        if (clip.w <= nahgrenze) return null
        val x = (.5f + .5f * clip.x / clip.w) * breite
        val oben = (.5f - .5f * clip.y / clip.w) * hoehe
        return if (x.isFinite() && oben.isFinite()) Offset(x, oben) else null
    }
}

internal fun View.pfadBlick(): PfadBlick? {
    val ausschnitt = viewport
    if (ausschnitt.width <= 0 || ausschnitt.height <= 0) return null
    val kamera = camera ?: return null
    return PfadBlick(kamera.cullingProjectionTransform * kamera.viewTransform,
        ausschnitt.width, ausschnitt.height, kamera.near)
}

internal fun Militaerkarte.pfadnetz(): Pfadnetz {
    val netz = Pfadnetz(linien.any { it.art == LinienArt.GRENZE })
    if (linien.isEmpty() && schraffur.isEmpty() && standorte.none { it.truppenfarbe != null }) return netz
    for ((ort, y, radius, farbe) in standorte) {
        netz.kreis(ort.pfadPosition(y), radius, if (farbe == null) 1f else 5f)
    }
    schraffurStreifen(schraffur, netz::schraffur)
    // Erst alle Einfassungen, damit auch an Farbübergängen keine dunklen Nähte entstehen.
    val nachArt = linien.groupBy { it.art }
    for (art in LinienArt.entries) {
        val gruppe = nachArt[art] ?: continue
        val breite = if (art == LinienArt.GRENZE || art == LinienArt.HAFENAUSWAHL || art.pfeil) 4f else 2.4f
        for (schicht in 0..2) for (linie in gruppe) {
            val farbe = when (schicht) {
                0 -> Color(0xDD151E25)
                1 -> Color(0xEEFFF9DF)
                else -> linie.farbe
            }
            val ton = if (linie.blockiert) farbe.copy(alpha = farbe.alpha * .36f) else farbe
            linie.abschnitte { a, b -> netz.linie(a, b, ton, breite + (2 - schicht) * 1.35f, linie.spur * 3.7f) }
        }
    }
    for (linie in linien) if (linie.art.pfeil) linie.abschnitte { a, b ->
        netz.pfeil(a, b, Color(0xFF151E25), 2f)
        netz.pfeil(a, b, Color(0xFFFFF9DF), 1f)
        netz.pfeil(a, b, linie.farbe, 0f)
    }
    for ((ort, y, radius, farbe) in standorte) if (farbe != null) {
        netz.kreis(ort.pfadPosition(y), radius, 5f, Color(0xDDFFF9DF), 3.9f)
        netz.kreis(ort.pfadPosition(y), radius, 5f, farbe, 2.5f)
    }
    return netz
}

private inline fun MilitaerLinie.abschnitte(zeichne: (Position, Position) -> Unit) {
    var a = punkte.firstOrNull()?.pfadPosition(art.hoehe) ?: return
    for (i in 1..punkte.lastIndex) {
        val b = punkte[i].pfadPosition(art.hoehe)
        zeichne(a, b)
        a = b
    }
}

/** Zerlegt die geglätteten Frontkonturen einmal in Trapeze. Die Umlaufrichtung spart Inseln aus. */
internal fun schraffurStreifen(konturen: List<List<BrettPunkt>>, zeichne: (List<BrettPunkt>) -> Unit) {
    if (konturen.isEmpty()) return
    class Rand(val a: BrettPunkt, val b: BrettPunkt) {
        val start = minOf(a.z, b.z)
        val ende = maxOf(a.z, b.z)
        fun x(z: Float) = a.x + (b.x - a.x) * ((z - a.z) / (b.z - a.z))
    }
    val start = mutableMapOf<Float, MutableList<Rand>>()
    val hoehen = sortedSetOf<Float>()
    for (kontur in konturen) for (i in kontur.indices) {
        val rand = Rand(kontur[i], kontur[(i + 1) % kontur.size])
        if (rand.start == rand.ende) continue
        start.getOrPut(rand.start) { mutableListOf() } += rand
        hoehen += rand.start
        hoehen += rand.ende
    }
    val aktiv = mutableListOf<Rand>()
    hoehen.zipWithNext { oben, unten ->
        aktiv.removeAll { it.ende <= oben }
        aktiv.addAll(start[oben].orEmpty())
        aktiv.sortBy { it.x((oben + unten) * .5f) }
        var umlauf = 0
        var links: Rand? = null
        for (rand in aktiv) {
            if (umlauf == 0) links = rand
            umlauf += if (rand.a.z < rand.b.z) 1 else -1
            if (umlauf == 0 && links != null) {
                zeichne(listOf(BrettPunkt(links.x(oben), oben), BrettPunkt(rand.x(oben), oben),
                    BrettPunkt(rand.x(unten), unten), BrettPunkt(links.x(unten), unten)))
            }
        }
    }
}
