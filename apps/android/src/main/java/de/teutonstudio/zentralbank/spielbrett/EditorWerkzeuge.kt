package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.generierung.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.coroutines.*

internal data class VorschauStatus(val ergebnis: RahmenErgebnis? = null, val meldung: String? = null)

@Composable
internal fun rahmenVorschau(karte: KartenVorlage, rahmen: Rahmen): VorschauStatus {
    val umriss = rahmen.umriss ?: return VorschauStatus()
    // Die Kontur ist unabhängig von Seed, Stärke und Teichentscheidungen.
    val felder = remember(umriss, karte.hexagon) { lazy { umriss.felder(karte.hexagon) } }
    val gebiet = remember(felder, rahmen.dicke, rahmen.lage) {
        lazy { rahmenGebiet(felder.value, rahmen.dicke, rahmen.lage) }
    }
    var status by remember(karte, rahmen) { mutableStateOf(VorschauStatus(meldung = "Berechne Vorschau …")) }
    LaunchedEffect(karte, rahmen) {
        status = withContext(Dispatchers.Default) {
            try {
                VorschauStatus(karte.vorschau(rahmen, gebiet.value))
            } catch (e: IllegalArgumentException) {
                VorschauStatus(meldung = e.message ?: "Rahmen nicht verfügbar")
            }
        }
    }
    return status
}

@Composable
private fun <T> Auswahl(werte: List<T>, wert: T, titel: (T) -> String, waehlen: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (v in werte) FilterChip(v == wert, { waehlen(v) }, { Text(titel(v)) })
    }
}

@Composable
private fun SaatWahl(s: Saat, aendern: (Saat) -> Unit) {
    OutlinedTextField(s.seed, { aendern(s.copy(seed = it)) }, Modifier.fillMaxWidth(),
        label = { Text("Seed") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Auswahl(KartenGeneratorProfil.entries, s.profil, { it.name.lowercase().replaceFirstChar(Char::uppercase) }) {
        aendern(s.copy(profil = it))
    }
    Text("Vorkommensdichte", style = MaterialTheme.typography.labelMedium)
    Auswahl(VorkommensDichte.entries, s.dichte, { it.name.lowercase().replaceFirstChar(Char::uppercase) }) {
        aendern(s.copy(dichte = it))
    }
}

@Composable
private fun BereichWahl(titel: String, b: Bereich, einzeln: Boolean, aendern: (Bereich) -> Unit) {
    Text(titel, style = MaterialTheme.typography.titleSmall)
    Auswahl(Fuellung.entries, b.art, { it.titel }) { aendern(b.copy(art = it)) }
    when (b.art) {
        Fuellung.FELD -> Auswahl(KartenWerkzeug.entries.filter { it == KartenWerkzeug.WASSER || it.gelaendeOderNull() != null },
            b.feld, { it.beschriftung }) { aendern(b.copy(feld = it)) }
        Fuellung.SEED -> if (einzeln) SaatWahl(b.saat) { aendern(b.copy(saat = it)) }
        Fuellung.LASSEN -> Unit
    }
}

@Composable
internal fun RahmenLeiste(
    r: Rahmen, status: VorschauStatus, aendern: (Rahmen) -> Unit, anwenden: (KartenVorlage) -> Unit,
) {
    Auswahl(RahmenForm.entries, r.form, { it.titel }) {
        if (it != r.form) aendern(r.copy(form = it, umriss = null, entfernen = emptySet()))
    }
    val u = r.umriss
    if (u == null) {
        Text(if (r.form == RahmenForm.SECHSECK) "Vom Mittelpunkt nach außen ziehen." else "Rahmen auf der Karte zeichnen.")
    } else {
        Text("Vorschau · Größe ${(u.faktor * 100).toInt()} %")
        Slider(u.faktor, { aendern(r.copy(umriss = u.copy(faktor = it), entfernen = emptySet())) },
            valueRange = .15f..2.5f)
        Text("Zum Verschieben den Rahmen ziehen. Mit zwei Fingern navigieren.", style = MaterialTheme.typography.bodySmall)
        status.meldung?.let { Text(it) }
        val ergebnis = status.ergebnis
        if (ergebnis != null) {
            Text("Rand ${ergebnis.gebiet.rand.size} · Innen ${ergebnis.gebiet.innen.size} Felder")
            ergebnis.grenzteiche.forEachIndexed { index, teich ->
                val m = teich.mittelpunkt
                val entfernen = m in r.entfernen
                Text("Teich ${index + 1} an der Grenze · ${if (entfernen) "ganz entfernen, auch außerhalb" else "vollständig erhalten"}")
                OutlinedButton({
                    aendern(r.copy(entfernen = if (entfernen) r.entfernen - m else r.entfernen + m))
                }) { Text(if (entfernen) "Teich erhalten" else "Ganzen Teich entfernen") }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button({ ergebnis?.let { anwenden(it.karte) } }, enabled = ergebnis != null) { Text("Übernehmen") }
            OutlinedButton({ aendern(r.copy(umriss = null, entfernen = emptySet())) }) { Text("Neu zeichnen") }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        OutlinedButton({ aendern(r.copy(dicke = r.dicke - 1, entfernen = emptySet())) }, enabled = r.dicke > 0) { Text("−") }
        Text("Dicke · ${r.dicke}")
        OutlinedButton({ aendern(r.copy(dicke = r.dicke + 1, entfernen = emptySet())) }) { Text("+") }
    }
    Auswahl(RandLage.entries, r.lage, { it.titel }) { aendern(r.copy(lage = it, entfernen = emptySet())) }
    val beide = r.rand.art == Fuellung.SEED && r.innen.art == Fuellung.SEED
    val einzeln = !beide || !r.gekoppelt
    BereichWahl("Rand", r.rand, einzeln) {
        aendern(r.copy(rand = it, entfernen = if (it.art == r.rand.art) r.entfernen else emptySet()))
    }
    BereichWahl("Innenfläche", r.innen, einzeln) {
        aendern(r.copy(innen = it, entfernen = if (it.art == r.innen.art) r.entfernen else emptySet()))
    }
    if (beide) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(r.gekoppelt, { aendern(r.copy(gekoppelt = it)) })
            Text("Generatoren koppeln")
        }
        if (r.gekoppelt) SaatWahl(r.rand.saat) { aendern(r.copy(rand = r.rand.copy(saat = it))) }
    }
}
