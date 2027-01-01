package de.teutonstudio.zentralbank.schnittstelle.kategorien

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.netzwerk.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Eine Antwort kann den gesamten verschlüsselten Verlauf enthalten.
private val vorschauIO = Dispatchers.IO.limitedParallelism(2)

@Composable
internal fun AktivePartien(
    gastgeber: List<SpielstandUebersicht>,
    beiLoeschen: (Long) -> Unit,
    beiAbbruch: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var live by remember { mutableStateOf(emptyList<LiveEintrag>()) }
    var zeitspiele by remember { mutableStateOf<List<ZeitEintrag>?>(null) }
    var nurLokal by remember { mutableStateOf(emptySet<String>()) }
    var laedt by remember { mutableStateOf(false) }
    var abfrage by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycle, gastgeber) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            live = withContext(Dispatchers.IO) { NetzwerkSpeicher(context.netzwerkOrdner).livePartien(gastgeber) }
        }
    }
    LaunchedEffect(lifecycle, abfrage) {
        if (BuildConfig.ZEITSPIEL_WORKER.isBlank()) {
            zeitspiele = emptyList()
            return@LaunchedEffect
        }
        val archiv = context.zeitArchiv()
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val lokal = withContext(Dispatchers.IO) { archiv.liste() }
            zeitspiele = lokal
            val ids = lokal.filter { it.revision >= 0 }.map { it.id }
            // Ein Push aktualisiert nur seine Partie. Kein regelmäßiges Abfragen im Hintergrund.
            merge(flowOf(ids), zeitspielHinweise.map { listOf(it) }).collect { auswahl ->
                laedt = auswahl.isNotEmpty()
                try {
                    coroutineScope {
                        for (id in auswahl) launch {
                            try {
                                val neu = withContext(vorschauIO) { archiv.partie(id).vorschauAktualisieren() }
                                zeitspiele = zeitspiele.orEmpty().map { if (it.id == id) neu else it }
                                nurLokal -= id
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                nurLokal += id
                            }
                        }
                    }
                } finally {
                    laedt = false
                }
            }
        }
    }

    PartienListe(zeitspiele, live, beiAbbruch, beiLoeschen,
        zeitspielOeffnen = { id ->
            val ziel = Intent(context, ZeitspielActivity::class.java)
                .putExtra(ZeitspielActivity.AUS_AKTIVEN_PARTIEN, true)
            if (id != null) ziel.putExtra(ZeitspielActivity.PARTIE, id)
            context.startActivity(ziel)
        },
        liveOeffnen = { eintrag ->
            val ziel = if (eintrag.gastPartie == null) Intent(context, WlanMehrspielerActivity::class.java)
                .putExtra(WlanMehrspielerActivity.SPIELSTAND, eintrag.spiel.id)
            else Intent(context, WlanSpielBeitretenActivity::class.java)
                .putExtra(WlanSpielBeitretenActivity.PARTIE, eintrag.gastPartie)
            context.startActivity(ziel)
        },
        nurLokal = nurLokal, laedt = laedt, aktualisieren = { abfrage++ },
    )
}

@Composable
internal fun PartienListe(
    zeitspiele: List<ZeitEintrag>?,
    live: List<LiveEintrag>,
    beiAbbruch: () -> Unit,
    beiLoeschen: (Long) -> Unit,
    zeitspielOeffnen: (String?) -> Unit,
    liveOeffnen: (LiveEintrag) -> Unit,
    nurLokal: Set<String> = emptySet(),
    laedt: Boolean = false,
    aktualisieren: () -> Unit = {},
) {
    var loeschen by remember { mutableStateOf<Long?>(null) }
    val (eigene, weitere) = zeitspiele.orEmpty().partition { it.meinZug }
    val (eigeneLive, weitereLive) = live.partition { it.meinZug }

    fun LazyListScope.zeitPartien(partien: List<ZeitEintrag>) {
        items(partien, key = { it.id }) { eintrag ->
            val stand = eintrag.vorschau
            val hinweis = when {
                stand?.uebergabeAusstehend == true -> "Übergabe ausstehend"
                eintrag.revision < 0 -> "Zum Prüfen öffnen"
                eintrag.id in nurLokal -> "Aktualisierung fehlgeschlagen · letzter bekannter Stand"
                else -> null
            }
            PartieKarte(
                titel = stand?.namen?.joinToString() ?: eintrag.titel,
                kennung = "Zeitversetzt · ${eintrag.id.take(6)}",
                runde = stand?.runde, amZug = stand?.namen?.getOrNull(stand.amZug),
                meinZug = eintrag.meinZug, beendet = stand?.amZug == -1, hinweis = hinweis,
                oeffnen = { zeitspielOeffnen(eintrag.id) },
            )
        }
    }
    fun LazyListScope.livePartien(partien: List<LiveEintrag>) {
        items(partien, key = { it.gastPartie?.let { id -> "gast-$id" } ?: "host-${it.spiel.id}" }) { eintrag ->
            val spiel = eintrag.spiel
            val gast = eintrag.gastPartie
            PartieKarte(
                titel = spiel.spielerNamen.joinToString(),
                kennung = if (gast == null) "Live · Spiel ${spiel.id} · Gastgeber"
                    else "Live · Spiel ${spiel.id} · ${gast.take(6)}",
                runde = spiel.runde, amZug = spiel.spielerAmZug, meinZug = eintrag.meinZug,
                beendet = spiel.beendet,
                hinweis = spiel.ladeFehler ?: if (gast != null) "Zuletzt bestätigter Stand" else null,
                oeffnen = if (spiel.istLadbar) ({ liveOeffnen(eintrag) }) else null,
                loeschen = if (gast == null) ({ loeschen = spiel.id }) else null,
            )
        }
    }
    Box(Modifier.fillMaxSize().background(blattFarben.grund).padding(12.dp), contentAlignment = Alignment.TopCenter) {
        Leseblatt(Modifier.widthIn(max = 880.dp).fillMaxWidth()) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text("Aktive Partien", style = MaterialTheme.typography.titleLarge)
                Row {
                    if (!zeitspiele.isNullOrEmpty()) TextButton(onClick = aktualisieren, enabled = !laedt) {
                        Text("Aktualisieren")
                    }
                    TextButton(onClick = beiAbbruch) { Text("Zurück") }
                }
            }
            if (laedt || zeitspiele == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider()
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (eigene.isNotEmpty() || eigeneLive.isNotEmpty()) {
                    item { Abschnitt("Deine Züge") }
                    zeitPartien(eigene)
                    livePartien(eigeneLive)
                }
                if (weitere.isNotEmpty() || eigene.isEmpty()) {
                    item { Abschnitt("Zeitversetzte Netzwerkspiele") }
                    if (zeitspiele?.isEmpty() == true) {
                        item { Text("Auf diesem Gerät gibt es noch keine zeitversetzten Partien.") }
                    }
                    zeitPartien(weitere)
                }
                item {
                    TextButton(onClick = { zeitspielOeffnen(null) }) { Text("Zeitversetzte Partie gründen oder beitreten") }
                }
                if (weitereLive.isNotEmpty()) {
                    item { Abschnitt("Live-Netzwerkspiele") }
                    livePartien(weitereLive)
                }
            }
        }
    }
    live.firstOrNull { it.gastPartie == null && it.spiel.id == loeschen }?.let { eintrag ->
        SpielstandLoeschen(eintrag.spiel.id, { loeschen = null }) {
            loeschen = null
            beiLoeschen(eintrag.spiel.id)
        }
    }
}

@Composable
private fun Abschnitt(titel: String) {
    Text(titel, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun PartieKarte(
    titel: String,
    kennung: String,
    runde: Int?,
    amZug: String?,
    meinZug: Boolean,
    beendet: Boolean,
    hinweis: String?,
    oeffnen: (() -> Unit)?,
    loeschen: (() -> Unit)? = null,
) {
    val farben = blattFarben
    val status = when {
        beendet -> "Partie beendet"
        meinZug -> "Du bist am Zug ($amZug)"
        amZug != null -> "$amZug ist am Zug"
        else -> "Zug noch unbekannt"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (meinZug) farben.auswahl else farben.papier,
        contentColor = farben.text,
        border = if (meinZug) BorderStroke(2.dp, farben.messing) else BorderStroke(1.dp, farben.text.copy(alpha = .24f)),
    ) {
        Column {
            Row(Modifier.fillMaxWidth().then(if (oeffnen != null) Modifier.clickable(onClick = oeffnen) else Modifier)
                .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(kennung, style = MaterialTheme.typography.labelMedium)
                    Text(listOfNotNull(runde?.let { "Runde $it" }, status).joinToString("  ·  "),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (titel.isNotBlank()) Text(titel, style = MaterialTheme.typography.bodyMedium)
                    if (hinweis != null) Text(hinweis, style = MaterialTheme.typography.labelMedium)
                }
                if (oeffnen != null) Symbol(Zeichen.Weiter)
            }
            if (loeschen != null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.End) {
                TextButton(onClick = loeschen) { Text("Löschen") }
                if (oeffnen != null) OutlinedButton(onClick = oeffnen) { Text("Hosten") }
            }
        }
    }
}
