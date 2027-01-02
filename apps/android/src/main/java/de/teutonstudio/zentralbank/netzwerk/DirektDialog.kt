package de.teutonstudio.zentralbank.netzwerk

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis

internal fun Context.privatKopieren(titel: String, text: String) {
    val clip = ClipData.newPlainText(titel, text)
    // ClipDescription.EXTRA_IS_SENSITIVE ist erst ab API 33 als Konstante verfügbar.
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

@Composable
internal fun InternetWege(host: WlanSpielHost) {
    var offen by remember { mutableStateOf(false) }
    val status by DirektNetz.zustand.collectAsState()
    Button(onClick = { offen = true }) {
        Text(when {
            status.freigegeben -> "Spielcode · ${status.gaeste} verbunden"
            status.gastgeber -> "Spielcode freigeben"
            else -> "Spielcode erstellen"
        })
    }
    if (offen) DirektDialog(host = host) { offen = false }
    InternetEinladung(host.internet)
}

@Composable
internal fun DirektBeitritt(profilVollstaendig: Boolean, beitreten: (String) -> Unit) {
    var offen by remember { mutableStateOf(false) }
    val status by DirektNetz.zustand.collectAsState()
    Button(onClick = { offen = true }) {
        Text(if (status.messzeit != null) "Getestete Verbindung nutzen" else "Mit Spielcode beitreten")
    }
    if (offen) DirektDialog(beitreten = beitreten, profilVollstaendig = profilVollstaendig) { offen = false }
}

@Composable
internal fun DirektDialog(
    host: WlanSpielHost? = null,
    beitreten: ((String) -> Unit)? = null,
    profilVollstaendig: Boolean = true,
    schliessen: () -> Unit,
) {
    val context = LocalContext.current
    val status by DirektNetz.zustand.collectAsState()
    val code = status.code
    var eingabe by remember { mutableStateOf(if (status.gastgeber) "" else code?.text.orEmpty()) }
    var kopiert by remember(code) { mutableStateOf(false) }
    val test = host == null && beitreten == null
    SpielHinweis(
        onDismissRequest = schliessen,
        title = { Text(if (test) "Verbindung testen" else "Direkt per Spielcode") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (code == null) {
                    status.fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (test) Text("Ihr könnt beide Richtungen prüfen, bevor ihr eine Partie gründet. Einer erstellt den Code, der andere gibt ihn ein.")
                    Text("Für den Verbindungsaufbau sehen PeerJS und Cloudflare STUN eure IP-Adressen. Spieldaten laufen verschlüsselt direkt zwischen euren Geräten.")
                    if (beitreten == null) {
                        Button(onClick = { DirektNetz.starten(context, host = host) }) {
                            Text(if (test) "Testcode erstellen" else "Spielcode erstellen")
                        }
                    }
                    if (host == null) {
                        val gelesen = DirektCode.lesen(eingabe)
                        OutlinedTextField(eingabe, { eingabe = it.take(64) }, singleLine = true,
                            label = { Text("Code des Gastgebers") },
                            supportingText = { Text("5 Gruppen mit je 4 Zeichen") })
                        Button(enabled = gelesen != null, onClick = {
                            DirektNetz.starten(context, gastCode = requireNotNull(gelesen))
                        }) { Text("Verbindung testen") }
                    }
                } else {
                    if (!status.bereit) Text("Kontakt zu PeerJS wird aufgebaut …")
                    if (status.gastgeber) {
                        if (status.bereit || status.gaeste > 0) {
                            Text(code.text, fontFamily = FontFamily.Monospace)
                            OutlinedButton(onClick = {
                                context.privatKopieren("Spielcode", code.text)
                                kopiert = true
                            }) { Text(if (kopiert) "Kopiert" else "Code kopieren") }
                            Text("Gib den Code nur privat weiter. Lass das Spiel geöffnet.")
                            Text(if (status.gaeste == 0) "Warte auf den ersten erfolgreichen Test …"
                                else if (status.gaeste == 1) "Test erfolgreich · 1 Gerät verbunden"
                                else "Test erfolgreich · ${status.gaeste} Geräte verbunden",
                                style = MaterialTheme.typography.titleMedium)
                        }
                        when {
                            status.freigegeben -> Text("Die Partie ist für diesen Code freigegeben.")
                            host != null -> Button(onClick = { DirektNetz.freigeben(host) }) {
                                Text("Für diese Partie freigeben")
                            }
                            test -> Text("Schließe den Dialog und eröffne eine Netzwerkpartie oder lade einen Spielstand. Wähle dort „Spielcode freigeben“.")
                            else -> Text("Du bist Gastgeber. Beende den Test, um einem anderen Spiel beizutreten.")
                        }
                    } else {
                        val zeit = status.messzeit
                        if (zeit != null) {
                            Text("Test erfolgreich", style = MaterialTheme.typography.titleMedium)
                            Text("24 KiB wurden in $zeit ms hin und zurück übertragen.")
                            when {
                                test -> Text("Sobald der Gastgeber die Partie freigibt, wähle „Spiel beitreten“ und „Getestete Verbindung nutzen“.")
                                beitreten == null -> Text("Du bist Gast. Beende den Test, um selbst einen Code zu erstellen.")
                                !profilVollstaendig -> Text("Trage zuerst deinen Spielernamen unter „Spiel beitreten“ ein.")
                                else -> Button(onClick = {
                                    schliessen()
                                    beitreten("direkt:" + code.kennung)
                                }) { Text("Mitspielen") }
                            }
                        } else if (status.bereit) Text("Teste den Datenaustausch mit dem Gastgeber …")
                    }
                    if (!status.freigegeben && test) Text("Nach 10 Minuten ohne Nutzung endet der Test automatisch.")
                    TextButton(onClick = { eingabe = ""; DirektNetz.beenden() }) {
                        Text(if (status.freigegeben) "Spielcode deaktivieren" else "Verbindung beenden")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = schliessen) { Text("Schließen") } },
    )
}
