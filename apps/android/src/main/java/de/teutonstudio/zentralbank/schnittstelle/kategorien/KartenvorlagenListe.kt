package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis
import androidx.compose.material3.Card
import java.text.NumberFormat
import java.util.Locale
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.daten.karten.KartenEintrag
import de.teutonstudio.zentralbank.daten.karten.KartenQuelle
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenFamilie
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenKatalog
import de.teutonstudio.zentralbank.fachlogik.modell.VorkommensArt

internal data class KartenOrdner(
    val schluessel: String,
    val titel: String,
    val familie: KartenFamilie?,
    val eintraege: List<KartenEintrag>,
) {
    val istPlanet: Boolean get() = familie?.istKugel ?: eintraege.single().vorlage.hexagon.kugel
}

internal fun gruppiereKartenvorlagen(eintraege: List<KartenEintrag>): List<KartenOrdner> =
    eintraege.groupBy { eintrag ->
        val familie = if (eintrag.quelle == KartenQuelle.VORLAGE)
            KartenKatalog.familie(eintrag.vorlage.id) else null
        familie?.id ?: "${eintrag.quelle}:${eintrag.vorlage.id}"
    }.map { (schluessel, inhalt) ->
        val familie = if (inhalt.first().quelle == KartenQuelle.VORLAGE)
            KartenKatalog.familie(inhalt.first().vorlage.id) else null
        KartenOrdner(schluessel, familie?.titel ?: inhalt.first().vorlage.name,
            familie, inhalt.sortedBy { it.vorlage.hexagon.radius })
    }.sortedWith(compareBy<KartenOrdner> { if (it.familie != null) 0 else 1 }
        .thenBy { KartenKatalog.familien.indexOf(it.familie).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
        .thenBy { it.titel })

/** Gemeinsame Ordnerauswahl für lokale Partien, WLAN/Server und Kartenverwaltung. */
@Composable
internal fun KartenvorlagenListe(
    eintraege: List<KartenEintrag>,
    ausgewaehlteId: String?,
    beiAuswahl: (KartenEintrag) -> Unit,
    modifier: Modifier = Modifier,
    mitKategorien: Boolean = false,
) {
    val ordner = remember(eintraege) { gruppiereKartenvorlagen(eintraege) }
    var geoeffnet by rememberSaveable { mutableStateOf<String?>(null) }

    fun LazyListScope.zeigeOrdner(gruppen: List<KartenOrdner>) {
        items(gruppen, key = { it.schluessel }) { gruppe ->
            val ausgewaehlt = gruppe.eintraege.firstOrNull { it.vorlage.id == ausgewaehlteId }
            Card(
                onClick = {
                    if (gruppe.familie != null) geoeffnet = gruppe.schluessel
                    else beiAuswahl(gruppe.eintraege.single())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = if (ausgewaehlt != null) CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ) else CardDefaults.cardColors(),
            ) {
                MitMiniatur(ausgewaehlt ?: gruppe.eintraege.first(), gruppe) {
                    Text(gruppe.titel, style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        gruppe.familie == null -> if (gruppe.istPlanet) "Eigener Planet" else "Eigene Karte"
                        gruppe.familie.istKugel -> "Radius 30, 60, 120 oder 240 ›"
                        gruppe.eintraege.size == 1 -> "1 Auflösung ›"
                        else -> "${gruppe.eintraege.size} Auflösungen ›"
                    }, style = MaterialTheme.typography.labelMedium)
                    ausgewaehlt?.let {
                        Text("Gewählt: ${KartenKatalog.aufloesung(it.vorlage.id)?.titel ?: it.vorlage.name}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    if (mitKategorien) {
        val (planeten, karten) = remember(ordner) { ordner.partition { it.istPlanet } }
        var planetenOffen by rememberSaveable {
            mutableStateOf(planeten.any { gruppe -> gruppe.eintraege.any { it.vorlage.id == ausgewaehlteId } })
        }
        var kartenOffen by rememberSaveable { mutableStateOf(!planetenOffen) }
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "planeten") {
                KategorieKopf("Planeten", planeten.size, planetenOffen) { planetenOffen = !planetenOffen }
            }
            if (planetenOffen) zeigeOrdner(planeten)
            item(key = "karten") {
                KategorieKopf("Karten", karten.size, kartenOffen) { kartenOffen = !kartenOffen }
            }
            if (kartenOffen) zeigeOrdner(karten)
        }
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) { zeigeOrdner(ordner) }
    }

    ordner.firstOrNull { it.schluessel == geoeffnet }?.let { gruppe ->
        val kugel = gruppe.familie?.istKugel == true
        val zahlen = remember { NumberFormat.getIntegerInstance(Locale.GERMANY) }
        SpielHinweis(
            onDismissRequest = { geoeffnet = null },
            title = { Text(if (kugel) "${gruppe.titel} · Planetenradius" else "${gruppe.titel} · Auflösung") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(gruppe.familie?.beschreibung.orEmpty())
                        if (!kugel) Text("Alle Auflösungen erlauben 3–7 Spieler. Die Empfehlung berücksichtigt " +
                            "den verfügbaren Raum. Größere Karten bedeuten längere Wege und Partien.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    items(gruppe.eintraege, key = { it.vorlage.id }) { eintrag ->
                        val karte = eintrag.vorlage
                        val stufe = KartenKatalog.aufloesung(karte.id)
                        val gold = karte.vorkommen.count { it.art == VorkommensArt.GOLD }
                        Card(
                            onClick = { beiAuswahl(eintrag); geoeffnet = null },
                            modifier = Modifier.fillMaxWidth(),
                            colors = if (karte.id == ausgewaehlteId) CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                            ) else CardDefaults.cardColors(),
                        ) {
                            MitMiniatur(eintrag, gruppe) {
                                Text(stufe?.titel ?: karte.name, style = MaterialTheme.typography.titleMedium)
                                if (kugel) {
                                    Text("${zahlen.format(karte.hexagon.anzahlFelder)} Dreiecke · " +
                                        "${zahlen.format(karte.landfelder.size)} Landfelder",
                                        style = MaterialTheme.typography.bodyMedium)
                                } else {
                                    Text(stufe?.empfehlung.orEmpty(), style = MaterialTheme.typography.labelLarge)
                                    Text("Radius ${karte.hexagon.radius} · ${karte.hexagon.anzahlFelder} Dreiecke · " +
                                        "${karte.gelaendefelder.size} Landfelder · bis zu ${gold*4} Goldvorkommen",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    item { Text(gruppe.familie?.quelle.orEmpty(), style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(onClick = { geoeffnet = null }) { Text("Schließen") } },
        )
    }
}

@Composable
private fun MitMiniatur(eintrag: KartenEintrag, gruppe: KartenOrdner, inhalt: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // Nur die Fankarte unterteilt in jeder Größe dasselbe Grundnetz.
        val basis = if (gruppe.familie?.id == "kugel-got") gruppe.eintraege.first() else eintrag
        KartenMiniatur(basis.vorlage, eintrag.vorlage.name)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { inhalt() }
    }
}

@Composable
private fun KategorieKopf(titel: String, anzahl: Int, offen: Boolean, umschalten: () -> Unit) {
    Surface(
        onClick = umschalten,
        modifier = Modifier.fillMaxWidth().semantics {
            heading()
            stateDescription = if (offen) "Ausgeklappt" else "Eingeklappt"
        },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (offen) "▾" else "▸", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
            Text(titel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(anzahl.toString(), style = MaterialTheme.typography.labelLarge)
        }
    }
}
