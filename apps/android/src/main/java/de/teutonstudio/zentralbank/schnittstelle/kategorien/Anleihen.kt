package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalGridApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.daten.zuordnung.zuGeld
import de.teutonstudio.zentralbank.datenbank.Anleihe
import de.teutonstudio.zentralbank.datenbank.AnleiheAnzeige
import de.teutonstudio.zentralbank.datenbank.AnleiheStatus
import de.teutonstudio.zentralbank.datenbank.Bauteil
import de.teutonstudio.zentralbank.datenbank.Runde
import de.teutonstudio.zentralbank.datenbank.Spiel
import de.teutonstudio.zentralbank.datenbank.Spieler
import de.teutonstudio.zentralbank.datenbank.TestSpiel
import de.teutonstudio.zentralbank.datenbank.Zahlungsmittel
import de.teutonstudio.zentralbank.datenbank.zuMark
import de.teutonstudio.zentralbank.datenbank.zuZinssatz
import de.teutonstudio.zentralbank.fachlogik.auswertung.AnleihenAuswertung
import de.teutonstudio.zentralbank.fachlogik.modell.KontoId
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.schnittstelle.AblaufDialog
import de.teutonstudio.zentralbank.schnittstelle.ModiPad15
import de.teutonstudio.zentralbank.schnittstelle.ModiPad5
import de.teutonstudio.zentralbank.schnittstelle.domain.rememberFachFinanzverlauf
import de.teutonstudio.zentralbank.schnittstelle.domain.zuSpielerFinanzverlaufMitLegacyFallback
import de.teutonstudio.zentralbank.schnittstelle.lesbareSchriftfarbe

internal const val GLOBAL_PLAYER = "Global"
internal val anleiheFaelligFarbe = Color(0xFFD8C28F)
internal val anleiheOffenFarbe = Color(0xFF9EB5C7)

@Composable
private fun EmptyInfoCard(text: String) {
    Card(modifier = ModiPad5) {
        Text(
            text = text,
            modifier = ModiPad5,
        )
    }
}

@Composable
fun AnleihenRegister(
    spiel: Spiel,
    rundenZustaende: List<SpielZustand> = emptyList(),
    spielerBauSaldo: Map<String, Map<Bauteil, Int>>,
    runden: List<Runde>,
    onDelete: (AnleiheAnzeige) -> Unit = {},
    onNew: (Anleihe) -> Unit = {},
    beiEmission: (() -> Unit)? = {},
    neuverschuldung: (@Composable () -> Unit)? = null,
    fachzustand: SpielZustand? = null,
) {
    val anleihen = spiel.anleihen
    val finanzverlauf = if (rundenZustaende.size > 1 || spiel.aktuelleRunde <= 1) {
        rememberFachFinanzverlauf(rundenZustaende).value
    } else {
        remember(spiel, spiel.aktuelleRunde, anleihen, rundenZustaende) {
            rundenZustaende.zuSpielerFinanzverlaufMitLegacyFallback(spiel)
        }
    }
    var eingabeSpieler by remember(spiel.spielerStringListe) { mutableStateOf(GLOBAL_PLAYER) }
    var eingabeRunde by remember(spiel.aktuelleRunde) {
        mutableIntStateOf((spiel.aktuelleRunde - 1).coerceAtLeast(0))
    }
    var eingabeRelevanz by remember { mutableStateOf("alle") }
    var eingabeLaufzeit by remember { mutableStateOf("alle") }
    var zeigeVerwaltung by remember { mutableStateOf(false) }
    var geoeffneteAnleihe by remember(spiel) { mutableStateOf<AnleiheAnzeige?>(null) }

    fun passt(status: AnleiheStatus, laufzeit: Int, name: String): Boolean {
        val relevant = when (eingabeRelevanz) {
            "gezahlte" -> status == AnleiheStatus.GEZAHLT
            "fällige" -> status == AnleiheStatus.FAELLIG
            "offene" -> status == AnleiheStatus.OFFEN
            "fällige & offene" -> status != AnleiheStatus.GEZAHLT
            else -> true
        }
        val dauer = when (eingabeLaufzeit) {
            "kurzfristig" -> laufzeit <= 2
            "mittelfristig" -> laufzeit in 3..6
            "langfristig" -> laufzeit >= 7
            else -> true
        }
        return relevant && dauer && (eingabeSpieler == GLOBAL_PLAYER || name == eingabeSpieler)
    }
    val filteredDebt = remember(anleihen, spiel.aktuellerZeitpunkt, eingabeRunde, eingabeRelevanz, eingabeLaufzeit, eingabeSpieler) {
        anleihen.withIndex().filter { (_, a) ->
            passt(spiel.erhalteAnleiheStatus(a, eingabeRunde), a.laufzeit, a.schuldiger.name)
        }
    }
    // Der Zugplan enthält auch Emissionen, die das alte Handelsregister nicht kennt.
    val stand = if (eingabeRunde == spiel.aktuelleRunde - 1) fachzustand
        else rundenZustaende.lastOrNull { it.rundenzähler == eingabeRunde }
    val namen = stand?.spieler.orEmpty().associate { it.id to it.name }
    val offenePapiere = remember(stand?.anleihen, stand?.rundenzähler, namen, filteredDebt, eingabeRelevanz, eingabeLaufzeit, eingabeSpieler) {
        // Ältere Tabellen identifizieren Anleihen über ihre Konditionen. Bei identischen
        // Emissionen darf jeder Tabelleneintrag nur ein Papier abdecken.
        val vorhanden = filteredDebt.groupingBy { (_, a) ->
            listOf(a.emittiert, a.schuldiger.name, a.sondervermoegen.zuGeld(), a.laufzeit)
        }.eachCount().toMutableMap()
        stand?.anleihen?.values.orEmpty().filter { a ->
            val name = namen[a.emittent] ?: a.emittent.wert
            val status = if (a.faelligkeitsRunde <= requireNotNull(stand).rundenzähler)
                AnleiheStatus.FAELLIG else AnleiheStatus.OFFEN
            val schluessel = listOf(a.emissionsRunde, name, a.nennwert, a.laufzeitRunden)
            val anzahl = vorhanden.getOrDefault(schluessel, 0)
            if (anzahl > 0) vorhanden[schluessel] = anzahl - 1
            anzahl == 0 && passt(status, a.laufzeitRunden, name)
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(220.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "kopf", span = { GridItemSpan(maxLineSpan) }, contentType = "kopf") {
            Header(
                spiel = spiel,
                finanzverlauf = finanzverlauf,
                spielerBauSaldo = spielerBauSaldo,
                ausgewählterSpieler = eingabeSpieler,
                selectedRound = eingabeRunde,
                selectedRelevance = eingabeRelevanz,
                selectedDuration = eingabeLaufzeit,
                showManagementView = zeigeVerwaltung,
                onChosePlayer = {
                    eingabeSpieler = it
                    geoeffneteAnleihe = null
                },
                onChoseRound = {
                    eingabeRunde = it
                    geoeffneteAnleihe = null
                },
                onChoseRelevance = {
                    eingabeRelevanz = it
                    geoeffneteAnleihe = null
                },
                onChoseDuration = {
                    eingabeLaufzeit = it
                    geoeffneteAnleihe = null
                },
                onChangeView = {
                    zeigeVerwaltung = !zeigeVerwaltung
                    geoeffneteAnleihe = null
                },
            ) {}
        }
        neuverschuldung?.let { inhalt ->
            item(key = "neuverschuldung", span = { GridItemSpan(maxLineSpan) }) { inhalt() }
        }
        if (zeigeVerwaltung) {
            item(key = "verwaltung", span = { GridItemSpan(maxLineSpan) }) {
                Card(modifier = ModiPad5) {
                    Text("Für Emission, Neuverschuldung und Rückkauf oben „Zur Übersicht“ wählen.", modifier = ModiPad5)
                }
            }
        } else {
            if (beiEmission != null) item(key = "emission", contentType = "emission") {
                AnleiheEmissionKarte(modifier = ModiPad5.height(220.dp), beiKlick = beiEmission)
            }
            items(offenePapiere, key = { "papier:${it.id.wert}" }) { papier ->
                val inhaber = when (val konto = AnleihenAuswertung.besitzer(requireNotNull(stand), papier.id)) {
                    KontoId.Bank -> "Geschäftsbank"
                    is KontoId.Spieler -> namen[konto.id] ?: konto.id.wert
                    KontoId.Ausland -> "Ausland"
                    null -> "–"
                }
                Card(Modifier.padding(5.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(namen[papier.emittent] ?: papier.emittent.wert, style = MaterialTheme.typography.titleLarge)
                        Text(papier.nennwert.zuMarkString(), style = MaterialTheme.typography.headlineSmall)
                        Text("Gläubiger · $inhaber")
                        Text("Zins je Runde · ${AnleihenAuswertung.zinszahlung(papier).zuMarkString()}")
                        Text("Tilgung · Runde ${papier.faelligkeitsRunde}")
                    }
                }
            }
            if (filteredDebt.isEmpty() && offenePapiere.isEmpty()) item(key = "keine-anleihen") {
                Text(if (anleihen.isEmpty() && stand?.anleihen.isNullOrEmpty()) "Noch keine Anleihen ausgegeben."
                    else "Keine Anleihen für diese Auswahl.", ModiPad15)
            }
            items(filteredDebt, key = { "anleihe:${it.index}" }, contentType = { "anleihe" }) { (_, eintrag) ->
                AnleiheCard(
                    modifier = ModiPad5,
                    eintrag = eintrag,
                    offeneZinsen = spiel.offeneZinsen(eintrag, eingabeRunde),
                    status = spiel.erhalteAnleiheStatus(eintrag, eingabeRunde),
                    onShowAblauf = { geoeffneteAnleihe = eintrag },
                    onDelete = onDelete,
                )
            }
        }
    }
    geoeffneteAnleihe?.let { eintrag ->
        AblaufDialog(
            titel = "Anleihenablauf · ${eintrag.schuldiger.name} · " +
                eintrag.sondervermoegen.zuMark(),
            breitenAnteil = 0.72f,
            onDismiss = { geoeffneteAnleihe = null },
        ) {
            AnleiheAblauf(
                spiel = spiel,
                aktuelleRunde = eingabeRunde,
                eintrag = eintrag,
            )
        }
    }
}

@Composable
private fun AnleiheEmissionKarte(
    modifier: Modifier,
    beiKlick: () -> Unit,
) {
    Card(
        modifier = modifier,
        onClick = beiKlick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "+",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Light,
            )
            Text(
                text = "Neue Anleihe emittieren",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Der aktive Spieler übernimmt die Rolle des Emittenten.",
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}


@OptIn(ExperimentalGridApi::class)
internal fun Spiel.offeneZinsen(eintrag: AnleiheAnzeige, runde: Int): Zahlungsmittel {
    // Zinsrunden beginnen nach der Emission und enden vor dem Rückkauf.
    val schonGezahlt = erhalteZuggebundenenStatus(runde, eintrag.schuldiger.name, runde) == AnleiheStatus.GEZAHLT
    val ersteOffene = maxOf(eintrag.emittiert + 1, if (schonGezahlt) runde + 1 else runde)
    return eintrag.unvermoegen * (eintrag.faelligkeit - ersteOffene).coerceAtLeast(0)
}

@Composable
private fun AnleiheCard(
    offeneZinsen: Zahlungsmittel,
    modifier: Modifier,
    eintrag: AnleiheAnzeige,
    status: AnleiheStatus,
    onShowAblauf: () -> Unit,
    onDelete: (AnleiheAnzeige) -> Unit,
) {
    val (statusText, statusFarbe) = when (status) {
        AnleiheStatus.GEZAHLT -> "gezahlt" to Color(0xFFA9C2A5)
        AnleiheStatus.FAELLIG -> "fällig" to anleiheFaelligFarbe
        AnleiheStatus.OFFEN -> "offen" to anleiheOffenFarbe
    }

    Card(
        modifier = modifier,
        onClick = onShowAblauf,
        colors = CardDefaults.cardColors(
            containerColor = statusFarbe,
            contentColor = statusFarbe.lesbareSchriftfarbe(),
        ),
    ) {
        Column(ModiPad15, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(eintrag.schuldiger.name, style = MaterialTheme.typography.titleMedium)
            Text("Halter · ${eintrag.aktuellerBesitzer.name}")
            Text("Runde ${eintrag.faelligkeit} · $statusText")
            Text("Tilgung · ${eintrag.sondervermoegen.zuMark()}", style = MaterialTheme.typography.titleMedium)
            Text("Zins je Runde · ${eintrag.unvermoegen.zuMark()} (${eintrag.anleihe.erhalteZinssatz().zuZinssatz()})")
            Text("Ausstehende Zinsen · ${offeneZinsen.zuMark()}")
            Text("Ablauf anzeigen", style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { onDelete(eintrag) }) { Text("löschen") }
        }
    }
}

@Preview(
    widthDp = 1920/2,
    heightDp = 1080
)
@Composable
private fun AnleihenRegisterPreview() {
    val spiel = remember { TestSpiel }
    Column() {
        AnleihenRegister(
            spiel = spiel,
            spielerBauSaldo = emptyMap(),
            runden = emptyList(),
            onDelete = {},
            onNew = {},
        )
    }
}
