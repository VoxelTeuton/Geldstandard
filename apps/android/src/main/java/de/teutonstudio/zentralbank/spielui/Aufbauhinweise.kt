package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.ringfarbe

internal data class Kettentipp(val titel: String, val grund: String)

internal fun Standortbewertung.kettentipps(bauten: List<Bau>): List<Kettentipp> {
    if (!vollstaendig) return listOf(Kettentipp("Marktplatz neu setzen",
        "Suche eine Ecke mit Wald, Lehm und einer freien Ebene. Halte innen Platz für Acker und Förster frei."))
    val markt = bauten.firstOrNull { it.ecke != null }?.ecke
    fun ring(typ: BauteilTyp) = bauten.firstOrNull { it.typ == typ }?.feld?.let { markt?.ring(it) }
    val bedarf = BRAUEREI.verbrauch.getValue(GETREIDE)
    val ernte = ACKERBAU.ertrag.getValue(GETREIDE)
    val nahrung = when {
        acker == 2 -> Kettentipp("Acker außen · Ernte ansparen",
            "Außen wächst nur $ernte Getreide pro Runde. Die Brauerei braucht $bedarf für 1 Nahrung. Ohne Zukauf reicht das nur jede zweite Runde.")
        ring(BRAUEREI) == 1 -> Kettentipp("Brauerei nach außen",
            "Ein Acker innen liefert ${2*ernte} Getreide. Das reicht für 1 Nahrung. Für den zweiten Lauf innen fehlt Getreide.")
        else -> Kettentipp("Acker innen · Brauerei außen",
            "Innen erntest du ${2*ernte} Getreide, außen nur $ernte. Für 1 Nahrung brauchst du $bedarf Getreide. Der zweite Lauf der Brauerei bliebe innen ungenutzt.")
    }
    val kosten = "Ein Holzbau kostet ${holzbau.getValue(BRETTER)} Bretter und ${holzbau.getValue(ZIEGEL)} Ziegel."
    val holz = if (wald == 2) Kettentipp("Förster nach innen",
        "Außen liefert der Förster nur 1 Stamm. Den verbraucht der Marktplatz. Ohne weiteres Holz fehlen dir Bretter für den Bau.")
    else Kettentipp("Förster innen · Schreiner außen",
        "Innen liefert der Förster 2 Stämme. Einer versorgt den Marktplatz. Aus dem anderen macht der Schreiner ${SCHREINER.ertrag.getValue(BRETTER)} Bretter. $kosten")
    return listOf(nahrung, holz)
}

@Composable
internal fun Aufbauhinweise(
    stand: Standortbewertung?, bauten: List<Bau>, farbe: Color, auswahlOffen: Boolean,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp)) {
        val kompakt = maxWidth < 680.dp || maxHeight < 380.dp
        val breite = minOf(264.dp, (maxWidth - 10.dp) / 2)
        // Die Karten haben unabhängige Klappzustände. Beim Bauen bleiben die Felder bedienbar.
        if (!auswahlOffen) {
            Column(Modifier.align(Alignment.TopStart).width(breite).verticalScroll(rememberScrollState())) {
                Hinweiskarte("Ringboni pro Runde", "ringlegende", !kompakt) {
                    Ringzeile("Innerer Ring", farbe, 2)
                    Text("Doppelter Ertrag oder bis zu 2 Verarbeitungsläufe.", style = MaterialTheme.typography.bodyMedium)
                    HorizontalDivider()
                    Ringzeile("Äußerer Ring", farbe, 1)
                    Text("Einfacher Ertrag oder 1 Verarbeitungslauf.", style = MaterialTheme.typography.bodyMedium)
                    Text("Jeder Lauf braucht alle Zutaten.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (stand != null) {
                val tipps = remember(stand, bauten) { stand.kettentipps(bauten) }
                Column(Modifier.align(Alignment.TopEnd).width(breite).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Hinweiskarte("Standortbewertung", "standortbewertung", !kompakt) {
                        val farben = blattFarben
                        Spieltext(stand.urteil(), style = MaterialTheme.typography.bodyMedium,
                            color = if (stand.vollstaendig) farben.text else farben.warnung)
                        HorizontalDivider()
                        for ((name,ring) in listOf("Wald" to stand.wald,"Lehm" to stand.lehm,"Acker" to stand.acker)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Spieltext(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                Text(when (ring) { 1 -> "Innen · 2×"; 2 -> "Außen · 1×"; else -> "Fehlt" },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (ring == 1) farben.messing else farben.warnung)
                            }
                        }
                    }
                    Hinweiskarte("Wirtschaftsketten optimieren", "kettentipps", !kompakt) {
                        tipps.forEachIndexed { index, tipp ->
                            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 3.dp))
                            Spieltext(tipp.titel, style = MaterialTheme.typography.labelLarge, color = blattFarben.messing)
                            Spieltext(tipp.grund, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hinweiskarte(titel: String, tag: String, anfangsOffen: Boolean, inhalt: @Composable () -> Unit) {
    var offen by rememberSaveable { mutableStateOf(anfangsOffen) }
    val farben = blattFarben
    Surface(onClick = { offen = !offen }, modifier = Modifier.fillMaxWidth().testTag(tag),
        shape = MaterialTheme.shapes.medium, shadowElevation = 5.dp, border = BorderStroke(1.dp,Gold),
        color = farben.papier, contentColor = farben.text) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titel, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(if (offen) "▴" else "▾")
            }
            if (offen) inhalt()
        }
    }
}

@Composable
private fun Ringzeile(titel: String, farbe: Color, faktor: Int) {
    val ton = ringfarbe(farbe, faktor)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(16.dp).background(ton, CircleShape).border(1.dp, farbe, CircleShape))
        Text(titel, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Text("${faktor}×", style = MaterialTheme.typography.titleMedium, color = blattFarben.messing)
    }
}
