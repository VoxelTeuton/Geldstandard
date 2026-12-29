package de.teutonstudio.zentralbank.vorschau

import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.schnittstelle.theme.Bestandsleiste
import de.teutonstudio.zentralbank.schnittstelle.theme.Tastenvorschau
import kotlinx.serialization.Serializable

private val farbcode = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

private fun String.farbe(): Color {
    require(matches(farbcode))
    val hex = if (length == 7) "FF" + drop(1) else drop(1)
    return Color(hex.toLong(16))
}

@Serializable
internal data class Taste(
    val sichtbar: Boolean = true,
    val text: String? = null,
    val schrift: Int? = null,
    val hoehe: Int? = null,
    val farbe: String? = null,
    val grund: String? = null,
) {
    fun stil(): Tastenvorschau {
        require(schrift == null || schrift in 9..48)
        require(hoehe == null || hoehe in 48..160)
        require(text == null || text.isNotBlank() && text.length <= 80)
        return Tastenvorschau(sichtbar, text, schrift, hoehe, farbe?.farbe(), grund?.farbe())
    }
}

private val anker = mapOf(
    "oben-links" to Alignment.TopStart, "oben" to Alignment.TopCenter, "oben-rechts" to Alignment.TopEnd,
    "links" to Alignment.CenterStart, "mitte" to Alignment.Center, "rechts" to Alignment.CenterEnd,
    "unten-links" to Alignment.BottomStart, "unten" to Alignment.BottomCenter, "unten-rechts" to Alignment.BottomEnd,
)
private val platzhalter = Regex("""\{([\w.]+)\}""")

@Serializable
internal data class Anzeige(
    val bereich: String,
    val text: String,
    val position: String = "oben-rechts",
    val x: Int = 0,
    val y: Int = 0,
    val breite: Int? = null,
    val schrift: Int = 16,
    val farbe: String = "#FFF9E5",
    val grund: String = "#DC10382D",
) {
    init {
        require(bereich in setOf("menue", "aufbau", "brett"))
        require(position in anker && x in -2000..2000 && y in -2000..2000)
        require(breite == null || breite in 48..1200)
        require(schrift in 9..64 && text.isNotBlank() && text.length <= 512)
        farbe.farbe()
        grund.farbe()
    }

    val ausrichtung get() = anker.getValue(position)
    val hintergrund get() = grund.farbe()
    val schriftfarbe get() = farbe.farbe()
    fun inhalt(werte: Map<String, String>) = platzhalter.replace(text) { werte[it.groupValues[1]] ?: "–" }
}

@Serializable
internal data class VorschauLayout(
    val anzeigen: List<Anzeige> = emptyList(),
    val tasten: Map<String, Taste> = emptyMap(),
    val bestandsleiste: Bestandsleiste = Bestandsleiste.OBEN,
    val rohstoffe: List<Rohstoff>? = null,
    val spielinfo: Boolean = true,
    val geld: Boolean = true,
) {
    init {
        require(anzeigen.size <= 32)
        require(rohstoffe == null || rohstoffe.distinct() == rohstoffe)
    }

    @kotlinx.serialization.Transient
    val stile = tasten.mapValues { it.value.stil() }
}
