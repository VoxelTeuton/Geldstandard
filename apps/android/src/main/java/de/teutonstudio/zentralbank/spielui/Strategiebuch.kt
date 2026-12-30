package de.teutonstudio.zentralbank.spielui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.holzbau
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.SCHREINER
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogEintrag
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogFeld
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rememberSpielIcon
import de.teutonstudio.zentralbank.schnittstelle.theme.*

private val strategien = Strategie.entries.groupBy { it.gruppe }

@Composable
internal fun Strategiebuch() {
    var auswahl by rememberSaveable { mutableStateOf(Strategie.BAUFOLGE) }
    var offen by rememberSaveable { mutableStateOf(false) }
    val liste = rememberScrollState()
    BlattBereich(Modifier.background(blattFarben.kopf)) { mass ->
        BackHandler(!mass.spalten && offen) { offen = false }
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(mass.rand)) {
            if (mass.spalten || !offen) {
                val breite = if (mass.spalten) Modifier.width(mass.seite) else Modifier.fillMaxWidth()
                Column(breite.verticalScroll(liste).selectableGroup().testTag("strategie-liste"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for ((gruppe, seiten) in strategien) {
                        Buchabschnitt(gruppe, seiten.size)
                        for (seite in seiten) {
                            val eintrag = KatalogEintrag(seite.name, seite.titel, seite.antwort, seite.schritte.first().bild)
                            KatalogFeld(eintrag, seite == auswahl, Modifier.fillMaxWidth().padding(start = 10.dp),
                                tag = "strategie-${seite.name}") {
                                auswahl = seite
                                offen = true
                            }
                        }
                    }
                }
            }
            if (mass.spalten || offen) {
                Leseblatt(Modifier.weight(1f).fillMaxHeight().testTag("strategie-detail")) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!mass.spalten) TextButton({ offen = false }) {
                            Symbol(Zeichen.Zurueck)
                            Text("Zur Liste")
                        }
                        val zeitraum = when (auswahl) {
                            Strategie.WACHE, Strategie.ABFANGEN -> "Rohstoff- und Goldstandard"
                            Strategie.ANNEKTION -> "Industrieszenario"
                            Strategie.GENOZID -> "Kapitelspiel · Goldstandard"
                            else -> "Rohstoffstandard"
                        }
                        Text(zeitraum, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text("${auswahl.ordinal + 1} von ${Strategie.entries.size}", style = MaterialTheme.typography.labelLarge)
                    }
                    HorizontalDivider()
                    key(auswahl) { Strategieseite(auswahl) }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Strategieseite(seite: Strategie) {
    Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 840.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(seite.frage, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Text(seite.antwort, style = MaterialTheme.typography.bodyLarge)
        HorizontalDivider(color = blattFarben.messing)
        for ((index, schritt) in seite.schritte.withIndex()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(rememberSpielIcon(schritt.bild, 56.dp), null, Modifier.size(56.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(schritt.titel, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold)
                    Text(schritt.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (index == 0) when (seite) {
                Strategie.BONUS -> Schreinerbeispiel()
                Strategie.ERSCHLIESSUNG -> Erschliessungsbeispiel()
                Strategie.WACHE -> RitterwacheBeispiel()
                Strategie.ABFANGEN -> Abfangbeispiel()
                else -> Unit
            }
        }
        seite.vergleich?.let { Fallvergleich(it) }
        Surface(color = blattFarben.auswahl, contentColor = blattFarben.text, shape = MaterialTheme.shapes.small) {
            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Symbol(Zeichen.Pruefen)
                Text(seite.tipp, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Fallvergleich(vergleich: Strategievergleich) {
    var auswahl by rememberSaveable { mutableIntStateOf(0) }
    Surface(color = blattFarben.urkunde, contentColor = blattFarben.text, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(vergleich.frage, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                vergleich.faelle.forEachIndexed { index, (titel, _) ->
                    FilterChip(auswahl == index, { auswahl = index }, { Text(titel) })
                }
            }
            Text(vergleich.faelle[auswahl].second, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Freie Stämme nach Versorgung und anderen Aufträgen. Der Schreiner ist bereits bezahlt. */
internal fun schreinerBeispiel(staemme: Int, innen: Boolean): Int {
    val laeufe = minOf(SCHREINER.maximaleLaeufe(if (innen) 2 else 1), staemme / SCHREINER.verbrauch.getValue(STAMM))
    return laeufe * SCHREINER.ertrag.getValue(BRETTER)
}

@Composable
private fun Schreinerbeispiel() {
    var innen by rememberSaveable { mutableStateOf(true) }
    var staemme by rememberSaveable { mutableIntStateOf(2) }
    val bretter = schreinerBeispiel(staemme, innen)
    val weitere = minOf(bretter / holzbau.getValue(BRETTER), 2 / holzbau.getValue(ZIEGEL))
    Surface(color = blattFarben.urkunde, contentColor = blattFarben.text, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Bauplatz und Vorrat ausprobieren", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(innen, { innen = true }, { Text("Innerer Ring") })
                FilterChip(!innen, { innen = false }, { Text("Äußerer Ring") })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Freie Baumstämme", style = MaterialTheme.typography.labelLarge)
                for (n in 0..2) FilterChip(staemme == n, { staemme = n }, { Text(n.toString()) })
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val ergebnis = when (weitere) {
                0 -> "Kein weiterer Bau"
                1 -> "Ein weiterer Bau"
                else -> "$weitere weitere Bauten"
            }
            Spieltext("$bretter Bretter und 2 Ziegel · $ergebnis",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("strategie-ergebnis"),
                style = MaterialTheme.typography.titleMedium)
        }
    }
}
