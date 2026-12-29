package de.teutonstudio.zentralbank.schnittstelle.ausgabe

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.daten.zuordnung.zuRohstoffe
import de.teutonstudio.zentralbank.fachlogik.kapitel.bezeichnung
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff

/** Exakte Bezeichnungen, damit etwa Gold, Goldgrube und Goldstandard unterscheidbar bleiben. */
private val bilder = buildMap {
    fun namen(bild: Int, vararg namen: String) {
        for (name in namen) put(name.lowercase(), bild)
    }
    for (ware in Rohstoff.entries) namen(ware.rohstoffIconPfad(), ware.zuRohstoffe().str)
    for (typ in BauteilTyp.entries) typ.bauteilIconPfadOderNull()?.let { namen(it, typ.bezeichnung()) }
    namen(Rohstoff.GOLD.rohstoffIconPfad(), "Gold", "Goldpreis", "Goldinflation", "Spielergold", "Bankgold", "Goldabbau")
    namen(Rohstoff.STAMM.rohstoffIconPfad(), "Stamm", "Stämme", "Stämmen", "Baumstamm", "Holz", "Wald")
    namen(Rohstoff.BRETTER.rohstoffIconPfad(), "Brett", "Brettern")
    namen(Rohstoff.ZIEGEL.rohstoffIconPfad(), "Ziegeln")
    namen(R.drawable.wirtschaftseinheit_feld, "Acker", "Ackers", "Ackerbau")
    namen(R.drawable.wirtschaftseinheit_schreiner, "Schreiners")
    namen(R.drawable.wirtschaftseinheit_angler, "Fischer", "Fischers")
    namen(R.drawable.wirtschaftseinheit_viehhof, "Viehhof")
    namen(R.drawable.wirtschaftseinheit_metzger, "Metzgerei")
    namen(R.drawable.wirtschaftseinheit_lager, "Lagerhalle", "Lagerhallen")
    namen(R.drawable.wirtschaftseinheit_bohrinsel, "Bohrinsel", "Bohrinseln")
    namen(R.drawable.wirtschaftseinheit_synthetik_raffinerie, "Syntheseraffinerie")
    namen(R.drawable.katalog_marktplatz, "Marktplatz", "Marktplatzes", "Marktplätze")
    namen(R.drawable.katalog_grossmarktplatz, "Großmarktplatz", "Großmarktplätze")
    namen(R.drawable.katalog_steg, "Steg", "Stegs", "Stege", "Stegen")
    namen(R.drawable.katalog_lagerhuette, "Lagerhütte", "Lagerhütten")
    namen(R.drawable.katalog_grube, "Lehmgrube", "Kohlegrube", "Eisengrube", "Goldgrube")
    namen(R.drawable.katalog_bank, "Kipper")
    namen(R.drawable.katalog_muenzpraeger, "Münzpräger", "Münzprägers")
    namen(R.drawable.katalog_zentralbank, "Zentralbank")
    namen(R.drawable.katalog_ritter, "Ritter", "Rittern")
    namen(R.drawable.katalog_pyromane, "Pyromane", "Pyromanen")
    namen(R.drawable.katalog_panzer, "Panzer", "Panzern")
    namen(R.drawable.katalog_kriegsschiff, "Kriegsschiff", "Kriegsschiffe")
    namen(R.drawable.katalog_kutsche, "Kutsche", "Kutschen", "Warenkutsche", "Warenkutschen")
    namen(R.drawable.katalog_lastkraftwagen, "Lkw", "Lastkraftwagen")
    namen(R.drawable.katalog_segelboot, "Segelboot", "Segelboote", "Segelbooten")
    namen(R.drawable.handelslinie_frachtschiff, "Frachter", "Frachtschiffe")
    namen(R.drawable.handelslinie_eisenbahnlinie, "Bahn", "Gleis", "Gleise", "Schienen", "Schienenpfad", "Lokomotive")
    namen(R.drawable.verwaltungsstandort_hafen, "Häfen", "Hafens")
    namen(R.drawable.verwaltungsstandort_bahnhof, "Bahnhöfe")
}

private val begriff = Regex("""Synthetik-(?:Kohlewerk|Raffinerie)|[\p{L}_]+""", RegexOption.IGNORE_CASE)

internal fun spielbilder(text: String) = begriff.findAll(text).mapNotNull { wort ->
    bilder[wort.value.lowercase()]?.let { wort.range.first to it }
}.toList()

/** Originaltext für Vorlesefunktion und Tests, dekorative Spielbilder direkt vor dem Wort. */
@Composable
internal fun Spieltext(
    inhalt: String, modifier: Modifier = Modifier,
    color: Color = Color.Unspecified, style: TextStyle = LocalTextStyle.current,
) {
    val treffer = remember(inhalt) { spielbilder(inhalt) }
    if (treffer.isEmpty()) {
        Text(inhalt, modifier, color = color, style = style)
        return
    }
    val zeile = remember(inhalt) {
        buildAnnotatedString {
            var start = 0
            for ((position, bild) in treffer) {
                if (position >= 2 && inhalt[position-1] == ' ' && inhalt[position-2].isDigit()) {
                    append(inhalt, start, position-1)
                    append("\u00a0\u2060")
                } else append(inhalt, start, position)
                appendInlineContent(bild.toString())
                append('\u2060') // Bild und Wort zusammen umbrechen.
                start = position
            }
            append(inhalt, start, inhalt.length)
        }
    }
    val elemente = remember(treffer) {
        treffer.map { it.second }.distinct().associate { bild ->
            bild.toString() to InlineTextContent(
                Placeholder(1.7.em, 1.5.em, PlaceholderVerticalAlign.TextCenter),
            ) {
                Image(rememberSpielIcon(bild, 28.dp), null, Modifier.fillMaxSize())
            }
        }
    }
    Text(zeile, modifier.clearAndSetSemantics { text = AnnotatedString(inhalt) },
        color = color, style = style, inlineContent = elemente)
}
