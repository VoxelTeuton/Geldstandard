package de.teutonstudio.zentralbank.spielui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.ModellSzene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Dach oder Kuppel bleiben nach dem einmaligen Aufbau an ihrem Platz.
// Anschließend laufen nur die Arbeiten der zweiten Hälfte in Schleife.
internal fun bauzeit(sekunden: Float, dauer: Float): Float {
    val aufbau = dauer / 2f
    return if (sekunden < aufbau) sekunden else aufbau + (sekunden - aufbau) % aufbau
}

@Composable
internal fun Kapitelbaustelle(fiat: Boolean) {
    val modell = if (fiat) "zentralbankbaustelle" else "muenzbaustelle"
    val beschreibung = if (fiat) {
        "Arbeiter errichten die Zentralbank. Ein Turmkran setzt die blaue Kuppel auf, " +
            "ein zweiter Kran liefert Steinblöcke. Auf drei Gerüstebenen arbeiten Handwerker."
    } else {
        "Arbeiter errichten den Münzpräger. Ein Kran hebt Ziegel aufs Gerüst, " +
            "Dachdecker schließen das Dach und zwei Flaschenzüge heben das Münzschild an die Fassade."
    }
    // Vor der Zentralbank laufen die Träger direkt am unteren Bildrand entlang.
    Krisenszene(modell, beschreibung, azimut = 8f, startneigung = if (fiat) 18f else 21f,
        startzoom = 1f, hinweisOben = fiat
    ) { winkel, hoehe, zoom, blick ->
        val x = if (fiat) 18.2f else 10.2f
        val z = if (fiat) 8.6f else 5.5f
        val quer = abs(cos(winkel))
        val laengs = abs(sin(winkel))
        val breite = x * quer + z * laengs
        val tiefe = x * laengs + z * quer
        val hoch: Float
        val mitte: Float
        if (fiat) {
            // Bei steilem Blick bestimmt der Platz den Ausschnitt, sonst die Kranspitze.
            val unten = .8f * cos(hoehe) + tiefe * sin(hoehe)
            val oben = maxOf(
                11f * cos(hoehe) + tiefe * sin(hoehe),
                20f * cos(hoehe) + (17.6f * laengs + 2.5f * quer) * sin(hoehe)
            )
            hoch = (oben + unten) / 2f
            mitte = (oben - unten) / (2f * cos(hoehe))
        } else {
            hoch = 4.65f * cos(hoehe) + tiefe * sin(hoehe)
            mitte = 3.48f
        }
        val skala = minOf((maxWidth / maxHeight) / breite, 1f / hoch) * .97f * zoom
        ModellSzene(emptySet(), maxWidth, maxHeight, Modifier.matchParentSize(), blickVon = blick,
            darstellung = {
                val bau = remember(modelLoader, modell) { modelLoader.createModelInstance("tutorial/$modell.glb") }
                ModelNode(bau, position = Position(y = -mitte * skala), scale = Scale(skala),
                    autoAnimate = false, apply = {
                        val dauer = animator.getAnimationDuration(0)
                        var start: Long? = null
                        onFrame = { jetzt ->
                            val beginn = start ?: jetzt.also { start = it }
                            animator.applyAnimation(0, bauzeit((jetzt - beginn) / 1e9f, dauer))
                        }
                    })
            }, vordergrund = { _, _ -> })
    }
}
