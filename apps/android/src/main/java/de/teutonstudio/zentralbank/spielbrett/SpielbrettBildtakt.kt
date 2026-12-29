package de.teutonstudio.zentralbank.spielbrett

import com.google.android.filament.Renderer
import kotlin.math.roundToInt

/** Nur auf dem UI-Thread. Die Zeit kommt wie bei Wasser und Verkehr von SceneView. */
internal class SpielbrettBildtakt {
    private var aktiv = true
    private var letzteAktion = 0L
    private var letztesBild = 0L

    fun wecken() {
        aktiv = true
    }

    fun zeichnen(nanos: Long, hz: Float, bewegt: Boolean): Boolean {
        val abstand = nanos - letztesBild
        // Auch beim Wiederöffnen und nach einem Wechsel der Renderfläche sofort zeichnen.
        if (aktiv || abstand !in 1L..250_000_000L) {
            letzteAktion = nanos
            aktiv = false
        } else if (nanos - letzteAktion >= 1_500_000_000L && hz.isFinite() && hz > 0f) {
            // Nur ganze Displayperioden auslassen. So bleiben z.B. 90 Hz bei Verkehr
            // unangetastet, während Wasser allein auf 60/90/120 Hz mit 30 Hz läuft.
            val teiler = hz.roundToInt() / if (bewegt) 60 else 30
            if (teiler > 1 && abstand < (teiler - 0.25) * 1e9 / hz) return false
        }
        letztesBild = nanos
        return true
    }

    /** SceneView 4.30 führt onFrame unmittelbar vor beginFrame aus. Immer nur den
     * aktuellen Durchlauf auslassen, damit die nächste Eingabe nie warten muss. */
    fun bild(renderer: Renderer, nanos: Long, bewegt: Boolean): Boolean {
        if (zeichnen(nanos, renderer.displayInfo.refreshRate, bewegt)) return true
        renderer.skipNextFrames(1)
        return false
    }
}
