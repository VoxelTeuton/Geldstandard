package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.fachlogik.kapitel.brauchtFreigabe
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis
import de.teutonstudio.zentralbank.schnittstelle.eingabe.SpielerPasswortDialog
import android.content.pm.PackageManager
import android.os.Build
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import de.teutonstudio.zentralbank.schnittstelle.theme.spielVollbild
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import de.teutonstudio.zentralbank.spielui.collectAsReferenzState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.protokoll.SpielerAnmeldungDto
import de.teutonstudio.zentralbank.protokoll.zuDto
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang
import de.teutonstudio.zentralbank.fachlogik.planung.istWaffenstillstandsAntwort
import de.teutonstudio.zentralbank.schnittstelle.theme.CZBOracleRechnerTheme
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogRahmen
import de.teutonstudio.zentralbank.spielui.WlanSpielUiSitzung
import de.teutonstudio.zentralbank.spielui.WlanPartieHud
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WlanMehrspielerActivity : AppCompatActivity() {
    companion object { const val SPIELSTAND = "wlan.spielstand" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        spielVollbild()
        WlanMehrspielerLaufzeit.initialisieren(applicationContext)
        if (savedInstanceState == null && intent.hasExtra(SPIELSTAND)) {
            WlanMehrspielerLaufzeit.verbindungVerlassen()
        }
        setContent {
            CZBOracleRechnerTheme {
                val zustand by WlanMehrspielerLaufzeit.zustand.collectAsReferenzState()
                val spielstaende by remember(applicationContext) {
                    WlanMehrspielerLaufzeit.spielstaende(applicationContext)
                }.collectAsState(initial = emptyList())
                val uebergangsScope = rememberCoroutineScope()
                var vorauswahl by androidx.compose.runtime.saveable.rememberSaveable {
                    mutableStateOf(intent.getLongExtra(SPIELSTAND, -1))
                }
                LaunchedEffect(zustand.sitzung?.sessionToken) {
                    if (vorauswahl >= 0 && zustand.sitzung != null) vorauswahl = zustand.host?.spielId ?: -1
                }
                KatalogRahmen(leiste = zustand.sitzung == null) {
                    androidx.compose.runtime.key(zustand.sitzung?.sessionToken, zustand.sitzung?.spielerId) {
                        WlanMehrspielerBildschirm(zustand, spielstaende, vorauswahl, uebergangsScope, ::finish)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) WlanMehrspielerLaufzeit.sucheBeenden()
        super.onDestroy()
    }
}

@Composable
internal fun WlanMehrspielerBildschirm(
    zustand: WlanMehrspielerZustand,
    spielstaende: List<SpielstandUebersicht>,
    vorauswahl: Long,
    uebergangsScope: kotlinx.coroutines.CoroutineScope,
    beiZurueck: () -> Unit,
    zeitversetzt: Boolean = false,
    zeitspielAktualisieren: (() -> Unit)? = null,
    zeithandel: ZeitHandel? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spielUiSitzung = remember { WlanSpielUiSitzung(scope) }
    val ansicht by spielUiSitzung.ansicht.collectAsReferenzState()
    val (spielUiZustand, projiziert) = ansicht
    var spielerName by remember { mutableStateOf("") }
    var passwort by remember { mutableStateOf("") }
    var manuellerHost by remember { mutableStateOf("") }
    var manuellerPort by remember { mutableStateOf("") }
    var manuelleSpielId by remember { mutableStateOf("") }
    var berechtigungsFehler by remember { mutableStateOf<String?>(null) }
    var nachBerechtigung by remember { mutableStateOf<(() -> Unit)?>(null) }
    var passwortRevision by remember { mutableStateOf<Long?>(null) }
    var passwortAktion by remember { mutableStateOf<SpielAktion?>(null) }
    var passwortSpieler by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var passwortErgebnis by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }

    LaunchedEffect(zustand.sitzung?.sessionToken) {
        if (zustand.sitzung == null || zeitversetzt) return@LaunchedEffect
        while (isActive) {
            delay(AKTUALISIERUNGSINTERVALL_MS)
            WlanMehrspielerLaufzeit.aktualisieren()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { erlaubt ->
        val aktion = nachBerechtigung
        nachBerechtigung = null
        if (erlaubt) {
            berechtigungsFehler = null
            aktion?.invoke()
        } else {
            berechtigungsFehler = "Zugriff auf das lokale Netzwerk wurde nicht erlaubt."
        }
    }

    fun mitWlanBerechtigung(aktion: () -> Unit) {
        val bereitsErlaubt = ContextCompat.checkSelfPermission(context, WLAN_BERECHTIGUNG) ==
            PackageManager.PERMISSION_GRANTED
        if (bereitsErlaubt) {
            aktion()
        } else {
            nachBerechtigung = aktion
            permissionLauncher.launch(WLAN_BERECHTIGUNG)
        }
    }

    fun passwortFreigabeStarten(
        aktion: SpielAktion,
        ergebnis: ((Boolean) -> Unit)? = null,
    ) {
        val beobachtung = spielUiZustand.beobachtung
        val beteiligte = if ((aktion == SpielAktion.ZugBeenden || aktion is SpielAktion.Kapitel && aktion.auftrag.vorgang==Vorgang.ENDE) && beobachtung != null) {
            val aktuellerIndex = beobachtung.spieler.indexOfFirst {
                it.id == beobachtung.zug?.aktiverSpieler
            }
            val naechster = if (aktuellerIndex >= 0) {
                (1..beobachtung.spieler.size)
                    .asSequence()
                    .map { versatz ->
                        beobachtung.spieler[(aktuellerIndex + versatz) % beobachtung.spieler.size]
                    }
                    .firstOrNull { !it.ausgeschieden }
            } else null
            listOfNotNull(beobachtung.spieler.getOrNull(aktuellerIndex), naechster)
                .filter { it.id.wert in zustand.sitzung?.spielerIds.orEmpty() }
                .distinctBy { it.id }
                .map { it.id.wert to it.name }
        } else if (aktion is SpielAktion.Kapitel && aktion.auftrag.vorgang==Vorgang.DIREKTTAUSCH && beobachtung!=null) {
            beobachtung.spieler.filter { it.id.wert in zustand.sitzung?.spielerIds.orEmpty() &&
                (it.id==aktion.spieler || it.id==aktion.auftrag.partner) }.map { it.id.wert to it.name }
        } else {
            val id = zustand.sitzung?.spielerId.orEmpty()
            listOf(id to (beobachtung?.spieler?.firstOrNull { it.id.wert == id }?.name ?: id))
        }
        passwortSpieler = beteiligte
        passwortAktion = aktion
        passwortRevision = spielUiZustand.revision
        passwortErgebnis = ergebnis
    }

    fun passwortFreigabeSchliessen(erfolgreich: Boolean = false) {
        passwortErgebnis?.invoke(erfolgreich)
        passwortErgebnis = null
        passwortAktion = null
        passwortRevision = null
        passwortSpieler = emptyList()
    }

    // Die Partieansicht verwendet ausschließlich Beobachtung und die vom
    // Host konkret erlaubten Aktionen. Handel bleibt unabhängig vom Zug.
    if (zustand.sitzung != null) {
        fun verlassen() {
            WlanMehrspielerLaufzeit.verbindungVerlassen()
            if (vorauswahl < 0) beiZurueck()
        }
        androidx.activity.compose.BackHandler { verlassen() }
        if (zustand.gemeinsam && (zustand.abgleich?.bereit != true || zustand.zugVeraltet ||
                zustand.abgleich.stand != zustand.gespeichert || !zustand.abgleich.selbstBestaetigt)) {
            SpielstandAbgleich(zustand, ::verlassen)
            return
        }
        if (projiziert.sitzung?.sessionToken != zustand.sitzung.sessionToken ||
            projiziert.sitzung?.spielerId != zustand.sitzung.spielerId
        ) return
        WlanPartieHud(
            ui = spielUiZustand,
            zeitspielAktualisieren = zeitspielAktualisieren,
            zeithandel = zeithandel,
            beiAktion = { interaktion ->
                if (zustand.sitzung.spielerIds.size > 1 && interaktion.aktion.brauchtPasswort()) {
                    passwortFreigabeStarten(interaktion.aktion)
                } else {
                    val revision = spielUiZustand.revision
                    scope.launch {
                        WlanMehrspielerLaufzeit.aktionAusfuehren(interaktion.aktion.zuDto(), erwarteteRevision = revision)
                    }
                }
            },
            beiVerlassen = ::verlassen,
            modifier = Modifier.fillMaxSize(),
            geraeteSpieler = zustand.sitzung.spielerIds,
            betrachteterSpieler = zustand.sitzung.spielerId,
            beiSpielerwechsel = { uebergangsScope.launch { WlanMehrspielerLaufzeit.spielerWechseln(it) } },
            arbeitsbereichAntwort = projiziert.arbeitsbereich,
            planAntwort = projiziert.beobachtung,
            beiBereichsauftrag = { auftrag ->
                val revision = spielUiZustand.revision
                scope.launch { WlanMehrspielerLaufzeit.planAendern(null, bereich = auftrag, erwarteteRevision = revision) }
            },
            beiPlanAendern = { id, ersatz ->
                val revision = spielUiZustand.revision
                scope.launch { WlanMehrspielerLaufzeit.planAendern(id, ersatz, erwarteteRevision = revision) }
            },
            beiLegacyPreisAendern = { id, preis ->
                val revision = spielUiZustand.revision
                scope.launch { WlanMehrspielerLaufzeit.planAendern(id, legacyPreis = preis, erwarteteRevision = revision) }
            },
            beiPlanAlternativen = { id, ergebnis -> scope.launch { ergebnis(WlanMehrspielerLaufzeit.planAlternativen(id)) } },
            beiLagerbericht = { aktion, revision -> WlanMehrspielerLaufzeit.lagerbericht(aktion, revision) },
            beiBewegungskosten = WlanMehrspielerLaufzeit::bewegungskosten,
            beiBewegungsZiele = { ids, revision -> WlanMehrspielerLaufzeit.bewegungsZiele(ids, revision, mitReichweite = true) },
            beiArbeitsbereichAenderung = { arbeitsbereich ->
                scope.launch {
                    WlanMehrspielerLaufzeit.arbeitsbereichSpeichern(
                        de.teutonstudio.zentralbank.spielui.SPIEL_EVENT_SCHEMA_VERSION,
                        de.teutonstudio.zentralbank.spielui.SpielEventArbeitsbereichCodec.kodieren(arbeitsbereich),
                    )
                }
            },
            beiEntwurfAusfuehren = { interaktion, ergebnis ->
                if (zustand.sitzung.spielerIds.size > 1 && interaktion.aktion.brauchtPasswort()) {
                    passwortFreigabeStarten(interaktion.aktion, ergebnis)
                } else {
                    val revision = spielUiZustand.revision
                    scope.launch {
                        ergebnis(WlanMehrspielerLaufzeit.aktionAusfuehren(
                            interaktion.aktion.zuDto(), erwarteteRevision = revision,
                        ))
                    }
                }
            },
        )
        passwortAktion?.let { aktion ->
            val namen = passwortSpieler.toMap()
            var gesendet by remember(aktion) { mutableStateOf(false) }
            SpielerPasswortDialog(
                spielerNamen = namen.keys.toList(),
                anzeigeName = { namen.getValue(it) },
                wartetAufAntwort = gesendet,
                beiAbbruch = { if (!gesendet) passwortFreigabeSchliessen() },
                beiBestaetigen = { eingaben ->
                    if (!gesendet) {
                        gesendet = true
                        val gespeicherteRevision = passwortRevision
                        scope.launch {
                            val erfolgreich = WlanMehrspielerLaufzeit.aktionAusfuehren(
                                aktion = aktion.zuDto(),
                                spielerPasswoerter = eingaben,
                                erwarteteRevision = gespeicherteRevision,
                            )
                            passwortFreigabeSchliessen(erfolgreich)
                        }
                    }
                    true
                },
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Netzwerkpartie", style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = beiZurueck) { Text("Zurück") }
        }
        Text("Der Gastgeber speichert die Partie. Mitspieler können im WLAN oder per Spielcode beitreten.")

        berechtigungsFehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        zustand.fehler?.let { meldung ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(meldung, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = WlanMehrspielerLaufzeit::fehlerVerwerfen) {
                        Text("Meldung schließen")
                    }
                }
            }
        }
        zustand.meldung?.let { Text(it) }

        zustand.host?.let { host ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val adresse = if (host.adresse == "127.0.0.1") "Lokale Netzwerkfreigabe aus" else "${host.adresse}:${host.port}"
                    Text("Spiel ${host.spielId} · $adresse", style = MaterialTheme.typography.titleMedium)
                    WlanMehrspielerLaufzeit.spielHost?.let { InternetWege(it) }
                    Text("Dein Platz")
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        host.spieler.forEach { name ->
                            if (spielerName == name) Button(onClick = {}) { Text(name) }
                            else androidx.compose.material3.OutlinedButton(onClick = {
                                spielerName = name
                                passwort = ""
                            }) { Text(name) }
                        }
                    }
                    OutlinedTextField(passwort, { passwort = it }, singleLine = true,
                        label = { Text("Spielerpasswort, falls vergeben") },
                        visualTransformation = PasswordVisualTransformation())
                    Button(enabled = spielerName in host.spieler, onClick = {
                        uebergangsScope.launch {
                            WlanMehrspielerLaufzeit.beitreten(WlanEndpunkt("127.0.0.1", host.port, host.spielId),
                                spielerName, passwort)
                        }
                    }) { Text("Mitspielen") }
                    TextButton(onClick = WlanMehrspielerLaufzeit::stoppeHost) { Text("Host beenden") }
                }
            }
        }
        Text("Spiel hosten", style = MaterialTheme.typography.titleLarge)
        Text("Der Host verwendet einen gespeicherten Spielstand und läuft weiter, wenn diese Lobby geschlossen wird.")
        val hostbareSpiele = spielstaende.filter { it.id >= 0 && it.istLadbar }
        val defekteSpiele = spielstaende.filter { it.id >= 0 && !it.istLadbar }
        if (hostbareSpiele.isEmpty()) {
            Text(
                if (defekteSpiele.isEmpty()) {
                    "Noch kein gespeicherter Spielstand vorhanden."
                } else {
                    "Kein rekonstruierbarer Spielstand kann derzeit gehostet werden."
                },
            )
        }
        var bestaetigen by androidx.compose.runtime.saveable.rememberSaveable {
            mutableStateOf(vorauswahl.takeIf { it >= 0 && zustand.host?.spielId != it })
        }
        if (vorauswahl >= 0 && spielstaende.isNotEmpty() && hostbareSpiele.none { it.id == vorauswahl }) {
            Text("Der ausgewählte Spielstand ist nicht mehr verfügbar.", color = MaterialTheme.colorScheme.error)
        }
        hostbareSpiele.firstOrNull { it.id == bestaetigen }?.let { spiel ->
            NetzwerkSpielstandDialog(spiel, { bestaetigen = null }) { zugaenge, wlan ->
                bestaetigen = null
                spielerName = ""
                passwort = ""
                fun starten() {
                    scope.launch { WlanMehrspielerLaufzeit.hosten(spiel.id, zugaenge, wlan) }
                }
                if (wlan) mitWlanBerechtigung(::starten) else starten()
            }
        }
        hostbareSpiele.sortedByDescending { it.id == vorauswahl }.forEach { spiel ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (spiel.id == vorauswahl) Text("✓ Ausgewählt", style = MaterialTheme.typography.labelLarge)
                        Text("Spiel ${spiel.id}")
                        Text("Runde ${spiel.runde} · ${spiel.spielerNamen.joinToString()}")
                    }
                    Button(onClick = { bestaetigen = spiel.id }) { Text("Hosten") }
                }
            }
        }
        defekteSpiele.forEach { spiel ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Spiel ${spiel.id} · nicht ladbar")
                    if (spiel.spielerNamen.isNotEmpty()) {
                        Text(spiel.spielerNamen.joinToString(prefix = "Spieler: "))
                    }
                    Text(
                        spiel.ladeFehler ?: "Der Spielstand kann nicht rekonstruiert werden.",
                        color = MaterialTheme.colorScheme.error,
                    )
                    val ort = if (context.istNetzwerkspiel(spiel.id)) "Aktive Partien" else "Spielstände → Verwalten"
                    Text("Du kannst den Spielstand unter „$ort“ löschen.")
                }
            }
        }
        Text("Spiel beitreten", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = spielerName,
            onValueChange = { spielerName = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Spielernamen auf diesem Gerät (je eine Zeile)") },
            singleLine = false,
        )
        OutlinedTextField(
            value = passwort,
            onValueChange = { passwort = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Passwörter in derselben Reihenfolge (je eine Zeile)") },
            singleLine = false,
            visualTransformation = PasswordVisualTransformation(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                mitWlanBerechtigung(WlanMehrspielerLaufzeit::sucheStarten)
            }) { Text(if (zustand.sucheAktiv) "Erneut suchen" else "Spiele im WLAN suchen") }
            if (zustand.sucheAktiv) {
                TextButton(onClick = WlanMehrspielerLaufzeit::sucheBeenden) { Text("Suche stoppen") }
            }
        }
        zustand.gefundeneSpiele.forEach { fund ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(fund.name)
                        Text("Spiel ${fund.spielId} · ${fund.host}:${fund.port}")
                    }
                    Button(onClick = {
                        mitWlanBerechtigung {
                            uebergangsScope.launch {
                                WlanMehrspielerLaufzeit.beitreten(
                                    fund,
                                    anmeldungen(spielerName, passwort),
                                )
                            }
                        }
                    }) { Text("Beitreten") }
                }
            }
        }

        Text("Manuell verbinden", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = manuellerHost,
            onValueChange = { manuellerHost = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Host-IP, z. B. 192.168.178.42") },
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = manuellerPort,
                onValueChange = { manuellerPort = it.filter(Char::isDigit) },
                modifier = Modifier.weight(1f),
                label = { Text("Port") },
                singleLine = true,
            )
            OutlinedTextField(
                value = manuelleSpielId,
                onValueChange = { manuelleSpielId = it.filter(Char::isDigit) },
                modifier = Modifier.weight(1f),
                label = { Text("Spiel-ID") },
                singleLine = true,
            )
        }
        val portGueltig = manuellerPort.toIntOrNull()?.let { it in 1..65535 } == true
        Button(
            enabled = manuellerHost.isNotBlank() && portGueltig && manuelleSpielId.toLongOrNull() != null,
            onClick = {
                mitWlanBerechtigung {
                    uebergangsScope.launch {
                        WlanMehrspielerLaufzeit.beitreten(
                            WlanEndpunkt(
                                host = manuellerHost.trim(),
                                port = requireNotNull(manuellerPort.toIntOrNull()),
                                spielId = requireNotNull(manuelleSpielId.toLongOrNull()),
                                name = "Manuell ${manuellerHost.trim()}:$manuellerPort",
                            ),
                            anmeldungen(spielerName, passwort),
                        )
                    }
                }
            },
        ) { Text("Manuell beitreten") }

    }
}

private fun SpielAktion.brauchtPasswort(): Boolean = when (this) {
    is SpielAktion.Kapitel -> auftrag.brauchtFreigabe
    is SpielAktion.KriegsurkundeBeantworten,
    SpielAktion.ZugBeenden,
    is SpielAktion.ProzugAbschliessen,
    is SpielAktion.HandelsangebotAnnehmen,
    is SpielAktion.AnleihenangebotAnnehmen -> true
    else -> istWaffenstillstandsAntwort()
}

private fun anmeldungen(namenText: String, passwoerterText: String): List<SpielerAnmeldungDto> {
    val namen = namenText.lines().map(String::trim).filter(String::isNotBlank)
    val passwoerter = passwoerterText.lines()
    require(namen.isNotEmpty()) { "Mindestens ein Spielername ist erforderlich." }
    require(passwoerter.size >= namen.size) { "Für jeden Spieler ist eine Passwortzeile erforderlich." }
    return namen.mapIndexed { index, name -> SpielerAnmeldungDto(name, passwoerter[index]) }
}

private const val WLAN_BERECHTIGUNG = "android.permission.NEARBY_WIFI_DEVICES"
private const val AKTUALISIERUNGSINTERVALL_MS = 1_500L

@Composable
private fun NetzwerkSpielstandDialog(
    spiel: SpielstandUebersicht,
    abbrechen: () -> Unit,
    starten: (Map<SpielerId, String>, Boolean) -> Unit,
) {
    val fest = LocalContext.current.istNetzwerkspiel(spiel.id)
    var wlan by remember(spiel.id) { mutableStateOf(true) }
    var plaetze by remember(spiel.id) { mutableStateOf<List<NetzwerkPlatz>>(emptyList()) }
    val neu = remember(spiel.id) { androidx.compose.runtime.mutableStateMapOf<SpielerId, String>() }
    var fehler by remember(spiel.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(spiel.id) {
        runCatching { WlanMehrspielerLaufzeit.plaetze(spiel.id) }
            .onSuccess { plaetze = it }.onFailure { fehler = it.message ?: "Spielstand fehlt." }
    }
    SpielHinweis(
        onDismissRequest = abbrechen,
        title = { Text("Spiel ${spiel.id} · Runde ${spiel.runde} fortsetzen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(wlan, { wlan = it })
                    Text("Im lokalen Netzwerk anbieten")
                }
                Text("Bestehende Passwörter bleiben gültig. Ohne Passwort kann jeder mit Zugang zur Partie den Platz übernehmen.")
                plaetze.forEach { platz ->
                    val gewaehlt = platz.id in neu
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        val art = when {
                            platz.bot && !gewaehlt -> "Bot"
                            platz.geschuetzt -> "geschützt"
                            else -> "Mensch"
                        }
                        Text("${platz.name} · $art", Modifier.weight(1f))
                        if (!fest && !platz.geschuetzt) TextButton(onClick = {
                            if (gewaehlt) neu.remove(platz.id) else neu[platz.id] = ""
                        }) {
                            Text(when {
                                gewaehlt -> "Zurücksetzen"
                                platz.bot -> "Als Mensch spielen"
                                else -> "Passwort setzen"
                            })
                        }
                    }
                    if (gewaehlt) OutlinedTextField(neu[platz.id].orEmpty(), { neu[platz.id] = it },
                        singleLine = true, label = { Text("Neues Passwort für ${platz.name}") },
                        visualTransformation = PasswordVisualTransformation())
                }
                Text(if (fest) "Die bisherigen Spieler und Geräte bleiben zugeordnet."
                    else if (neu.isEmpty()) "Nach dem Beitritt bleibt diese Partie an die Geräte gebunden. Fortsetzen ist dann nur gemeinsam möglich."
                    else "Die geänderten Plätze werden in einer neuen Kopie gespeichert.")
            }
        },
        confirmButton = {
            Button(enabled = plaetze.any { !it.bot || it.id in neu } && neu.values.none { it.isBlank() },
                onClick = { starten(neu.toMap(), wlan) }) { Text(if (neu.isEmpty()) "Host starten" else "Kopie hosten") }
        },
        dismissButton = { TextButton(onClick = abbrechen) { Text("Abbrechen") } },
    )
}
