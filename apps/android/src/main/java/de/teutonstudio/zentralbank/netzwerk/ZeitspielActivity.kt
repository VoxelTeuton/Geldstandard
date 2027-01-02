package de.teutonstudio.zentralbank.netzwerk

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.SpielDienst
import de.teutonstudio.zentralbank.daten.RoomSpielPersistenz
import de.teutonstudio.zentralbank.daten.zuordnung.zuSpielZustand
import de.teutonstudio.zentralbank.fachlogik.kapitel.kapitelStart
import de.teutonstudio.zentralbank.protokoll.SpielerAnmeldungDto
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogRahmen
import de.teutonstudio.zentralbank.schnittstelle.kategorien.PartieEinrichtung
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielanlageEntwurf
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import kotlinx.coroutines.*

class ZeitspielActivity : AppCompatActivity() {
    companion object {
        const val PARTIE = "zeit.partie"
        const val AUS_AKTIVEN_PARTIEN = "zeit.ausAktivenPartien"
        const val NEU = "zeit.neu"
        const val KOPIE = "zeit.kopie"
    }

    private var anforderung by mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        anforderung = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        spielVollbild()
        WlanMehrspielerLaufzeit.initialisieren(applicationContext)
        if (savedInstanceState == null) anforderung = intent
        setContent {
            CZBOracleRechnerTheme {
                if (BuildConfig.ZEITSPIEL_WORKER.isBlank()) {
                    KatalogRahmen {
                        ZeitBlatt("Zeitversetztes Netzwerkspiel",::finish) {
                            Text("Der Spielservice ist in dieser App-Version noch nicht eingerichtet.")
                            Text("Zum Aktivieren die HTTPS-Adresse mit zeitspiel.worker in local.properties eintragen und die App neu bauen.")
                        }
                    }
                } else ZeitMenue(anforderung, { anforderung = null },
                    intent.getBooleanExtra(AUS_AKTIVEN_PARTIEN, false), ::finish)
            }
        }
    }
}

@Composable
private fun ZeitMenue(
    anforderung: Intent?,
    angenommen: () -> Unit,
    ausAktivenPartien: Boolean,
    schliessen: () -> Unit,
) {
    val context = LocalContext.current
    val archiv = remember { context.zeitArchiv() }
    val scope = rememberCoroutineScope()
    var id by rememberSaveable { mutableStateOf<String?>(null) }
    var blick by remember { mutableStateOf<ZeitBlick?>(null) }
    var brett by remember { mutableStateOf<ZeitSitzung?>(null) }
    var entwurf by remember { mutableStateOf<SpielanlageEntwurf?>(null) }
    var kopie by remember { mutableStateOf<Long?>(null) }
    var code by remember { mutableStateOf("") }
    var arbeitet by remember { mutableStateOf<String?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var hinweis by remember { mutableStateOf<String?>(null) }
    var entfernen by remember { mutableStateOf(false) }
    var push by remember { mutableStateOf(context.benachrichtigungenErlaubt()) }
    val lauf = WlanMehrspielerLaufzeit

    fun ausfuehren(text: String, arbeit: suspend () -> Unit) {
        if (arbeitet != null) return
        arbeitet = text
        fehler = null
        hinweis = null
        scope.launch {
            try {
                arbeit()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                entwurf?.abgeschlossen(false)
                fehler = e.message?.take(220) ?: "Die Partie konnte nicht geöffnet werden."
                if (brett != null) Toast.makeText(context,"Stand unverändert. Aktualisierung fehlgeschlagen.",Toast.LENGTH_SHORT).show()
            } finally {
                arbeitet = null
            }
        }
    }

    fun brettSchliessen() {
        if (lauf.zustand.value.verbundenMit?.host == "zeit:$id") lauf.verbindungVerlassen()
        brett = null
    }

    suspend fun brettOeffnen(stand: ZeitBlick) {
        check(lauf.zustand.value.sitzung == null) { "Bitte zuerst die andere Netzwerkpartie verlassen." }
        val lokal = stand.spielen { ZeitAuftrag.planen(context.applicationContext,stand.id) }
        val ok = lauf.beitreten(WlanEndpunkt("zeit:${stand.id}",0,0),
            listOf(SpielerAnmeldungDto(stand.name,"")),zeitspiel=lokal)
        if (!ok || lauf.zustand.value.beobachtung == null) {
            val grund = lauf.zustand.value.fehler
            lauf.verbindungVerlassen()
            error(grund ?: "Das Spielbrett konnte nicht geladen werden.")
        }
        brett = lokal
    }

    suspend fun abrufen(kennung: String): ZeitBlick {
        val token = withContext(Dispatchers.IO) { context.zeitToken() }
        val stand = withContext(Dispatchers.IO) { archiv.partie(kennung).abrufen(token) }
        context.getSystemService(NotificationManager::class.java).cancel(kennung,1)
        if (stand.push && push && token.isNullOrEmpty()) {
            hinweis = "Push ist gerade nicht erreichbar. Du kannst die Partie jederzeit manuell aktualisieren."
            if (ZeitPushDienst.vorhanden) ZeitAuftrag.planen(context)
        }
        return stand
    }

    suspend fun laden(kennung: String, wartebrett: Boolean = true) {
        id = kennung
        blick = null
        val stand = abrufen(kennung)
        blick = stand
        if (wartebrett && stand.wartet) brettOeffnen(stand)
    }

    fun wartezugAktualisieren(session: ZeitSitzung, manuell: Boolean = false) {
        val alt = blick ?: return
        if (brett !== session || !alt.wartet) return
        ausfuehren("Spielstand laden …") {
            val neu = abrufen(alt.id)
            if (brett !== session) return@ausfuehren
            blick = neu
            if (neu.revision != alt.revision) {
                brettSchliessen()
                brettOeffnen(neu)
            } else if (manuell) {
                Toast.makeText(context,"Spielstand ist aktuell.",Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun aktualisieren(kennung: String) = ausfuehren("Spielstand laden …") { laden(kennung) }

    fun zurUebersicht() {
        if (ausAktivenPartien || id == null) schliessen()
        else {
            id = null
            blick = null
            fehler = null
            hinweis = null
        }
    }

    fun zurueck() {
        if (arbeitet == null) zurUebersicht()
    }

    fun pushFreigabe(erlaubt: Boolean) {
        push = erlaubt
        if (erlaubt) {
            ZeitAuftrag.planen(context)
            id?.let { aktualisieren(it) }
        } else hinweis = "Du kannst den Zugstatus auch ohne Benachrichtigungen abrufen."
    }
    val erlaubnis = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), ::pushFreigabe)

    LaunchedEffect(anforderung,brett == null,arbeitet == null,entwurf == null) {
        if (arbeitet != null || entwurf != null) return@LaunchedEffect
        val offen = brett
        if (offen != null) {
            if (anforderung?.getStringExtra(ZeitspielActivity.PARTIE) == id) {
                angenommen()
                wartezugAktualisieren(offen)
            }
            return@LaunchedEffect
        }
        if (anforderung != null) {
            angenommen()
            when {
                anforderung.hasExtra(ZeitspielActivity.PARTIE) ->
                    anforderung.getStringExtra(ZeitspielActivity.PARTIE)?.let { aktualisieren(it) }
                anforderung.hasExtra(ZeitspielActivity.KOPIE) -> kopie = anforderung.getLongExtra(ZeitspielActivity.KOPIE,-1)
                anforderung.getBooleanExtra(ZeitspielActivity.NEU,false) -> entwurf = SpielanlageEntwurf(zeitversetzt = true)
            }
        }
    }
    LaunchedEffect(id) {
        val kennung = id ?: return@LaunchedEffect
        if (blick == null && arbeitet == null && fehler == null) aktualisieren(kennung)
    }
    BackHandler { zurueck() }

    val session = brett
    if (session != null) {
        val status by lauf.zustand.collectAsState()
        val wechsel by session.uebergabe.collectAsState()
        val kennung = requireNotNull(id)
        val wartet = blick?.wartet == true
        DisposableEffect(session) {
            onDispose { if (brett === session) brettSchliessen() }
        }
        if (wechsel) {
            LaunchedEffect(session) {
                brettSchliessen()
                ausfuehren("Zug übergeben …") {
                    laden(kennung)
                    if (brett == null) hinweis = "Zug erfolgreich übergeben."
                    else Toast.makeText(context,"Zug erfolgreich übergeben.",Toast.LENGTH_SHORT).show()
                }
            }
        } else if (status.sitzung != null && status.verbundenMit?.host == "zeit:$kennung") {
            if (session.handel != null || wartet) {
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                LaunchedEffect(session,lifecycle) {
                    // Beim Öffnen wurde der Stand gerade abgerufen. Danach reichen Rückkehr und Push.
                    var neuGeoeffnet = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        launch(Dispatchers.IO) {
                            val empfang = archiv.partie(kennung).direktEmpfang() ?: return@launch
                            ZeitDirekt.zuhoeren(empfang, handel = session.handel, beiBuchung = {
                                launch { if (lauf.zustand.value.verbundenMit?.host == "zeit:$kennung") lauf.aktualisieren() }
                            }) { if (wartet) zeitspielHinweise.tryEmit(kennung) }
                        }
                        if (!wartet) return@repeatOnLifecycle
                        if (!neuGeoeffnet) wartezugAktualisieren(session)
                        neuGeoeffnet = false
                        zeitspielHinweise.collect { if (it == kennung) wartezugAktualisieren(session) }
                    }
                }
            }
            KatalogRahmen(leiste = false) {
                WlanMehrspielerBildschirm(status,emptyList(),-1,scope,{
                    brettSchliessen()
                    if (!wartet) zurUebersicht()
                },zeitversetzt = true,
                    zeithandel = session.handel,
                    zeitspielAktualisieren = if (wartet) ({ wartezugAktualisieren(session,manuell=true) }) else null)
            }
        }
        return
    }

    KatalogRahmen {
        val neu = entwurf
        if (neu != null) {
            PartieEinrichtung(neu,{ entwurf=null; fehler=null },fehler) { karte ->
                ausfuehren("Partie anlegen …") {
                    val daten = neu.spielDaten(karte)
                    val kennung = withContext(Dispatchers.Default) {
                        val seed = kotlin.random.Random.nextLong()
                        val start = daten.zuSpielZustand().kapitelStart(seed=seed,fairnessModus=daten.fairnessModus)
                        archiv.anlegen(GespeichertesSpiel(0,start,seed=seed))
                    }
                    entwurf = null
                    laden(kennung)
                }
            }
            return@KatalogRahmen
        }
        val kennung = id
        val stand = blick
        ZeitBlatt("Zeitversetztes Netzwerkspiel", ::zurueck) {
            val text = arbeitet
            if (text != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(text)
                return@ZeitBlatt
            }
            fehler?.let { Text(it,color = MaterialTheme.colorScheme.error) }
            hinweis?.let { Text(it) }
            when {
                !ZeitPushDienst.vorhanden -> Text("Diese App-Version hat keine Push-Konfiguration. Du kannst den Stand manuell abrufen.")
                !push -> OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        erlaubnis.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                        context.zugmeldungenAktivieren()
                        pushFreigabe(true)
                    } else {
                        hinweis = "Bitte erlaube Benachrichtigungen für diese App in den Android-Einstellungen."
                    }
                }) {
                    Text("Bei meinem Zug benachrichtigen")
                }
                stand?.push == false -> Text("Der Spielservice hat noch keine FCM-Versandberechtigung.")
            }
            if (kennung == null) {
                Text("Ihr spielt nacheinander. Sind beide Spielbretter online geöffnet, könnt ihr persönliche Handelsangebote sofort beantworten. Sonst bleiben sie für die Zugübergabe gespeichert.")
                Button(onClick = { entwurf = SpielanlageEntwurf(zeitversetzt = true); fehler = null }) {
                    Text("Neue Partie gründen")
                }
                HorizontalDivider()
                OutlinedTextField(code,{code=it.take(300)},label={Text("Persönliche Einladung einfügen")},
                    modifier=Modifier.fillMaxWidth(),maxLines=3)
                OutlinedButton(enabled=code.isNotBlank(),onClick={
                    ausfuehren("Platz übernehmen …") {
                        val spiel = withContext(Dispatchers.IO) { archiv.anmelden(code) }
                        code = ""
                        laden(spiel)
                    }
                }) { Text("Mitspielen") }
                Text("Deine Partien findest du im Hauptmenü unter „Aktive Partien“.")
            } else if (stand == null) {
                Text("Lokale Züge bleiben gespeichert. Beim Öffnen wird eine ausstehende Übergabe erneut versucht.")
                Button(onClick={aktualisieren(kennung)}) { Text("Erneut versuchen") }
                TextButton(onClick={entfernen=true}) { Text("Lokalen Zugang entfernen") }
            } else {
                Text("Runde ${stand.runde}  ·  ${stand.id.take(6)}  ·  Du spielst als ${stand.name}")
                Text(when(stand.amZug) {
                    -1 -> "Partie beendet"
                    stand.platz -> "Du bist am Zug"
                    else -> "${stand.namen[stand.amZug]} ist am Zug"
                },style=MaterialTheme.typography.headlineSmall)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Button(onClick={
                        ausfuehren("Spielbrett öffnen …") {
                            // Auch in der Spielerübersicht kann inzwischen ein Zug eingetroffen sein.
                            if (stand.wartet) laden(kennung,wartebrett=false)
                            brettOeffnen(requireNotNull(blick))
                        }
                    }) { Text(when {
                        stand.amZug < 0 -> "Endstand ansehen"
                        stand.wartet -> "Spielbrett ansehen"
                        else -> "Zug spielen"
                    }) }
                    OutlinedButton(onClick={aktualisieren(kennung)}) { Text("Aktualisieren") }
                }
                HorizontalDivider()
                Text("Spieler",style=MaterialTheme.typography.titleLarge)
                stand.namen.forEachIndexed { index,name ->
                    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                        val belegt = index in stand.angemeldet
                        Text(name + when { index==stand.platz -> " · Du"; belegt -> " · dabei"; else -> " · offen" },Modifier.weight(1f))
                        if (stand.platz == 0 && !belegt) {
                            TextButton(onClick={context.einladungKopieren(stand.einladung(index))}) { Text("Einladung kopieren") }
                        }
                    }
                }
                if (stand.platz == 0) {
                    Text("Teile jede Einladung nur mit der vorgesehenen Person. Wer sie zuerst einlöst, belegt den Platz mit seinem Gerät.")
                    TextButton(onClick={entfernen=true}) { Text("Partie für alle löschen") }
                }
            }
        }
        kopie?.let { quelle ->
            SpielHinweis(onDismissRequest={kopie=null},title={Text("Zeitversetzte Kopie anlegen?")},
                text={Text("Du übernimmst den ersten menschlichen Platz. Die Kopie enthält den Spielverlauf. Private Entwürfe bleiben auf deinem Gerät.")},
                dismissButton={TextButton(onClick={kopie=null}){Text("Abbrechen")}},
                confirmButton={ Button(onClick={
                    kopie=null
                    ausfuehren("Kopie anlegen …") {
                        val spiel = withContext(Dispatchers.IO) {
                            check(!context.istNetzwerkspiel(quelle)) { "Gemeinsame Partien bleiben an ihre Geräte gebunden." }
                            val ablage = RoomSpielPersistenz.oeffnen(context.applicationContext).spielAblage
                            archiv.anlegen(requireNotNull(SpielDienst(ablage).spielLaden(quelle)))
                        }
                        laden(spiel,wartebrett=false)
                    }
                }) {Text("Kopie anlegen")} })
        }
        if (entfernen && kennung != null) {
            val alle = stand?.platz == 0
            SpielHinweis(onDismissRequest={entfernen=false},
                title={Text(if (alle) "Partie für alle löschen?" else "Lokalen Zugang entfernen?")},
                text={Text(if (alle) "Niemand kann diese Partie danach fortsetzen." else
                    "Ohne den Geräteschlüssel kommst du nicht mehr auf deinen Platz. Ausstehende Züge gehen verloren.")},
                dismissButton={TextButton(onClick={entfernen=false}){Text("Abbrechen")}},
                confirmButton={TextButton(onClick={
                    entfernen=false
                    ausfuehren("Entfernen …") {
                        withContext(Dispatchers.IO) {
                            val partie=archiv.partie(kennung)
                            if (alle) partie.loeschen() else partie.vergessen()
                        }
                        zurUebersicht()
                    }
                }) {Text("Löschen")}})
        }
    }
}

@Composable
private fun ZeitBlatt(titel: String, zurueck: () -> Unit, inhalt: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(blattFarben.grund).padding(14.dp),contentAlignment=Alignment.TopCenter) {
        Leseblatt(Modifier.widthIn(max=760.dp).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(18.dp),
                verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(titel,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    TextButton(onClick=zurueck) { Text("Zurück") }
                }
                inhalt()
            }
        }
    }
}

private fun Context.einladungKopieren(text: String) {
    privatKopieren("Private Spieleinladung", text)
    Toast.makeText(this,"Persönliche Einladung kopiert",Toast.LENGTH_SHORT).show()
}
