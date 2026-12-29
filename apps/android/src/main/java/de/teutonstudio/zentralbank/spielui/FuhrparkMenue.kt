package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Lokantrieb.titel get() = if (this == Lokantrieb.DAMPF) "Dampflok" else "Diesellok"

@Composable
internal fun FuhrparkMenue(
    v: VerwaltungsVerpflichtung, aktiv: Boolean, plan: PhasenPlan, verlauf: PlanVerlauf,
    land: () -> Map<KartenFeld, GelaendeTyp>, uebernehmen: (Standortplan) -> Unit,
) {
    val ort = v.id.ecke
    val fuhrpark = v.fuhrpark
    val vorher = plan.standortplaene.singleOrNull { it.ort == ort }
        ?: Standortplan(ort, fuhrpark.antrieb, ziele = fuhrpark.fahrten.map { it.ziel })
    var entwurf by remember(v, vorher) { mutableStateOf(vorher) }
    val grund = BauteilTyp.valueOf(v.typ.name).verbrauch
    val kohle = grund.getValue(Rohstoff.KOHLE)
    Spieltext("Lokomotive", style = MaterialTheme.typography.titleMedium)
    Spieltext("Aktuell im Zugplan · ${fuhrpark.antrieb.titel}" +
        if (vorher.abFolgezug) "\nAb nächster Runde · ${vorher.antrieb.titel}" else "")
    if (Rohstoff.SCHWEROEL in grund) Spieltext("Der Schwerölbedarf des Hafens bleibt gleich.")
    for (typ in Lokantrieb.entries) {
        val kosten = if (typ == Lokantrieb.DAMPF) "$kohle Kohle" else "${2 * kohle} Diesel"
        FilterChip(selected = entwurf.antrieb == typ, onClick = { entwurf = entwurf.copy(antrieb = typ) },
            label = { Spieltext("${typ.titel} · $kosten") }, modifier = Modifier.fillMaxWidth().testTag("lok_$typ"))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(entwurf.abFolgezug, { entwurf = entwurf.copy(abFolgezug = it) }, Modifier.testTag("lok_folgezug"))
        Spacer(Modifier.width(10.dp))
        Text(if (entwurf.abFolgezug) "Ab nächster Runde" else "Ab sofort")
    }
    HorizontalDivider()
    val bestand = fuhrpark.lastkraftwagen - v.neueLkw
    val neu = (entwurf.ziele.size - bestand).coerceAtLeast(0)
    Spieltext("Lastkraftwagen", style = MaterialTheme.typography.titleMedium)
    Text("$bestand vorhanden · ${entwurf.ziele.size} im Einsatz · $neu neu")
    Spieltext("Ein Lkw verbindet einen Betrieb mit Faktor 1. Je Landfeld 1 Diesel pro Runde, zwischen zwei Gebirgsfeldern 3 Diesel.")
    val andere = verlauf.bereiche.flatMap { it.pflichten }.filter { it.id.ecke != ort }
        .flatMap { it.fuhrpark.fahrten }.map { it.ziel }.toSet()
    val ziele = verlauf.lkwZiele.filterNot { it.feld in andere }
    val kosten by produceState<Map<KartenFeld, Int>?>(null, ort, ziele) {
        value = if (ziele.isEmpty()) emptyMap() else withContext(Dispatchers.Default) {
            lkwKosten(land(), ort, ziele.map { it.feld })
        }
    }
    val preise = kosten.orEmpty()
    val erreichbar = ziele.filter { it.feld in preise }.sortedBy { preise[it.feld] }
    fun LkwZiel.name() = "${typ.planName()} · ${feld.zeile}/${feld.spalte} ${feld.haelfte.name.lowercase()}"
    if (kosten == null) Text("Landwege werden berechnet …")
    else if (erreichbar.isEmpty()) Text("Kein freier Betrieb außerhalb der Einzugsgebiete über Land erreichbar.")
    else {
        for (ziel in erreichbar.filter { it.feld in entwurf.ziele }) {
            TextButton(onClick = { entwurf = entwurf.copy(ziele = entwurf.ziele - ziel.feld) }) {
                Spieltext("${ziel.name()} · ${preise[ziel.feld]} Diesel · Fahrt beenden")
            }
        }
        var offen by remember { mutableStateOf(false) }
        val frei = entwurf.ziele.size < bestand
        Box {
            OutlinedButton(onClick = { offen = true }, enabled = (aktiv || frei) && erreichbar.size > entwurf.ziele.size,
                modifier = Modifier.testTag("lkw_ziel")) {
                Spieltext(if (frei) "Freien Lkw einsetzen" else "Lkw bauen und einsetzen · ${Fuhrpark.STAHL_PRO_LKW} Stahl")
            }
            DropdownMenu(expanded = offen, onDismissRequest = { offen = false }) {
                for (ziel in erreichbar.filterNot { it.feld in entwurf.ziele }) {
                    DropdownMenuItem(text = { Spieltext("${ziel.name()} · ${preise[ziel.feld]} Diesel") }, onClick = {
                        entwurf = entwurf.copy(ziele = entwurf.ziele + ziel.feld)
                        offen = false
                    })
                }
            }
        }
        Spieltext("Bau einmalig · ${neu * Fuhrpark.STAHL_PRO_LKW} Stahl\nFahrten je Runde · ${entwurf.ziele.sumOf { preise[it] ?: 0 }} Diesel")
    }
    Button(onClick = { uebernehmen(entwurf) }, enabled = entwurf != vorher,
        modifier = Modifier.fillMaxWidth().testTag("fuhrpark_planen")) { Text("In den Zugplan übernehmen") }
}
