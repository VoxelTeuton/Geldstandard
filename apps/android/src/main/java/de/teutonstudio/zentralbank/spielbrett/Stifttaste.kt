package de.teutonstudio.zentralbank.spielbrett

import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView

/** Nur die Szene liefert Positionen. Über Bedienelementen und nach Verlassen des Bretts
 * gibt es deshalb kein Ziel für eine separat gemeldete Stifttaste. */
internal class Stifttaste(private val oeffnen: (Offset) -> Unit) {
    private var zeiger: Offset? = null
    private var gedrueckt = false
    private var kontakt = false
    private var mitTasteBeruehrt = false

    fun verlassen() {
        zeiger = null
        kontakt = false
        gedrueckt = false
        mitTasteBeruehrt = false
    }

    fun bewegen(punkt: Offset, taste: Boolean) {
        zeiger = punkt
        druecken(taste)
    }

    fun druecken(taste: Boolean): Boolean {
        val punkt = zeiger ?: return false
        if (taste && kontakt) mitTasteBeruehrt = true
        if (taste && !gedrueckt) oeffnen(punkt)
        gedrueckt = taste
        return true
    }

    fun beruehren(event: MotionEvent): Boolean {
        if (event.pointerCount != 1 || event.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
            verlassen()
            return false
        }
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            val verbraucht = mitTasteBeruehrt
            verlassen()
            return verbraucht
        }
        kontakt = true
        bewegen(Offset(event.x,event.y), event.buttonState and STIFTTASTEN != 0)
        val verbraucht = mitTasteBeruehrt
        if (event.actionMasked == MotionEvent.ACTION_UP) verlassen()
        return verbraucht
    }
}

private const val STIFTTASTEN = MotionEvent.BUTTON_STYLUS_PRIMARY or
    MotionEvent.BUTTON_STYLUS_SECONDARY or MotionEvent.BUTTON_SECONDARY

/** Android kann den Druck bei ruhendem Zeiger unabhängig vom Hover als Button oder Key melden. */
@Composable
internal fun rememberStifttaste(oeffnen: (Offset) -> Unit): Stifttaste {
    val view = LocalView.current
    val aktuell by rememberUpdatedState(oeffnen)
    val stift = remember(view) { Stifttaste { aktuell(it) } }
    DisposableEffect(view) {
        view.setOnGenericMotionListener { _, e ->
            e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS && when (e.actionMasked) {
                MotionEvent.ACTION_BUTTON_PRESS -> (e.actionButton or e.buttonState) and STIFTTASTEN != 0 && stift.druecken(true)
                MotionEvent.ACTION_BUTTON_RELEASE -> stift.druecken(false)
                else -> false
            }
        }
        val tasten = View.OnUnhandledKeyEventListener { _, e ->
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                (e.keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY || e.keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY) &&
                e.repeatCount == 0 && stift.druecken(e.action == KeyEvent.ACTION_DOWN)
        }
        view.addOnUnhandledKeyEventListener(tasten)
        onDispose {
            view.setOnGenericMotionListener(null)
            view.removeOnUnhandledKeyEventListener(tasten)
            stift.verlassen()
        }
    }
    return stift
}
