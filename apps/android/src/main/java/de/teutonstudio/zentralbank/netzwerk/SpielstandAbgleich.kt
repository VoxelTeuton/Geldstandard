package de.teutonstudio.zentralbank.netzwerk

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SpielstandAbgleich(zustand: WlanMehrspielerZustand, verlassen: () -> Unit) {
    val status = zustand.abgleich
    val scope = rememberCoroutineScope()
    var wartet by remember { mutableStateOf(false) }
    val stand = status?.stand
    val gesichert = stand != null && zustand.gespeichert == stand && !zustand.zugVeraltet
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 610.dp).fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Gemeinsam fortsetzen", style = MaterialTheme.typography.headlineSmall)
                if (stand != null) {
                    Text("Spiel ${stand.spielId} · Runde ${stand.runde} · Stand ${stand.revision}",
                        style = MaterialTheme.typography.titleLarge)
                    Text("Partie ${stand.partie.take(8)} · Prüfsumme ${stand.pruefsumme.take(10)}")
                    Text((if (zustand.gast) "Gast" else "Gastgeber") + " · " + zustand.teilnehmer.joinToString())
                    HorizontalDivider()
                    Text("Menschliche Spieler · " + status.menschen.joinToString())
                    if (status.fehlen.isNotEmpty()) Text("Noch nicht verbunden · " + status.fehlen.joinToString(),
                        style = MaterialTheme.typography.titleMedium)
                    if (status.speichern.isNotEmpty()) Text("Speicherung ausstehend · " + status.speichern.joinToString())
                    if (gesichert && status.fehlen.isEmpty() && status.speichern.isEmpty())
                        Text("Alle Geräte haben denselben Spielstand gespeichert.", style = MaterialTheme.typography.titleMedium)
                    else if (gesichert) Text("Auf diesem Gerät gespeichert.")
                    if (status.bestaetigen.isNotEmpty()) Text("Bestätigung fehlt von " + status.bestaetigen.joinToString())
                    if (!status.selbstBestaetigt) {
                        Button(enabled = gesichert && !wartet, onClick = {
                            wartet = true
                            scope.launch {
                                try { WlanMehrspielerLaufzeit.aktualisieren(fortsetzen = true) }
                                finally { wartet = false }
                            }
                        }) { Text("Diesen Spielstand fortsetzen") }
                    } else Text("Du hast bestätigt. Bis alle bereit sind, bleibt die Partie gesperrt.")
                }
                if (!gesichert && zustand.fehler == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Spielstand wird abgeglichen …")
                }
                zustand.fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!zustand.gast) (WlanMehrspielerLaufzeit.spielHost ?: WlanLobbyLaufzeit.spielHost)?.let {
                    InternetWege(it)
                }
                TextButton(onClick = verlassen) { Text("Verbindung verlassen") }
            }
        }
    }
}

@Composable
internal fun GespeicherteTeilnahmen(auswahl: Beitritt?, vorauswahl: String?, waehlen: (Beitritt?) -> Unit) {
    val context = LocalContext.current
    val spiel by WlanMehrspielerLaufzeit.zustand.collectAsState()
    var eintraege by remember { mutableStateOf(emptyList<Beitritt>()) }
    var offen by rememberSaveable { mutableStateOf(false) }
    var initial by rememberSaveable { mutableStateOf(vorauswahl) }
    LaunchedEffect(spiel.sitzung?.sessionToken) {
        if (spiel.sitzung == null) {
            eintraege = withContext(Dispatchers.IO) { NetzwerkSpeicher(context.netzwerkOrdner).gaeste() }
            (auswahl?.stand?.partie ?: initial)?.let { id ->
                waehlen(eintraege.firstOrNull { it.stand.partie == id })
                initial = null
            }
        }
    }
    if (eintraege.isEmpty()) return
    OutlinedButton(onClick = { offen = true }) {
        Text(if (auswahl == null) "Gespeicherte Teilnahmen (${eintraege.size})" else "Andere Teilnahme wählen")
    }
    if (offen) SpielHinweis(onDismissRequest = { offen = false }, title = { Text("Gemeinsame Spielstände") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Wähle deine Partie und verbinde dich mit dem aktuellen Spielcode oder über das WLAN.")
                eintraege.forEach { eintrag ->
                    val stand = eintrag.stand
                    OutlinedButton(onClick = { waehlen(eintrag); offen = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("Spiel ${stand.spielId} · Runde ${stand.runde} · Stand ${stand.revision} · ${stand.partie.take(8)}\n" +
                            "${eintrag.namen.joinToString()} · Mit ${eintrag.menschen.filterNot { it in eintrag.namen }.joinToString()}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { offen = false }) { Text("Schließen") } },
        dismissButton = { TextButton(onClick = { waehlen(null); offen = false }) { Text("Neuer Beitritt") } })
}
