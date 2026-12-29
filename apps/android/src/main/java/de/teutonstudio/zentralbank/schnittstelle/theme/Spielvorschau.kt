package de.teutonstudio.zentralbank.schnittstelle.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff

/** Nur die separate Geräteprobe stellt eine Vorschau bereit. */
internal val spielvorschau: Spielvorschau?
    @Composable get() = LocalContext.current.applicationContext as? Spielvorschau

internal data class Tastenvorschau(
    val sichtbar: Boolean,
    val text: String?,
    val schrift: Int?,
    val hoehe: Int?,
    val farbe: Color?,
    val grund: Color?,
)

internal interface Spielvorschau {
    fun taste(titel: String): Tastenvorschau?
    val rohstoffe: List<Rohstoff>?
    val bestandsleiste: Bestandsleiste
    val spielinfoSichtbar: Boolean
    val geldSichtbar: Boolean

    @Composable
    fun Anzeigen(bereich: String, modifier: Modifier, werte: () -> Map<String, String>)
}

internal enum class Bestandsleiste { OBEN, UNTEN, AUS }
