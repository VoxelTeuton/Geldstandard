package de.teutonstudio.zentralbank.spielbrett

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.TextButton
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielDialog
import de.teutonstudio.zentralbank.daten.karten.KartenAblage
import de.teutonstudio.zentralbank.daten.karten.KartenReferenz
import de.teutonstudio.zentralbank.daten.karten.KartenReferenzMetadaten
import de.teutonstudio.zentralbank.daten.karten.MAX_REFERENZ_BREITE
import de.teutonstudio.zentralbank.daten.karten.MIN_REFERENZ_BREITE
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenGenerator
import de.teutonstudio.zentralbank.fachlogik.kapitel.mitStartregionen
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenGeneratorKonfiguration
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenGeneratorProfil
import de.teutonstudio.zentralbank.fachlogik.generierung.VorkommensDichte
import de.teutonstudio.zentralbank.fachlogik.modell.GelaendeFeld
import de.teutonstudio.zentralbank.fachlogik.modell.GelaendeTyp
import de.teutonstudio.zentralbank.fachlogik.modell.KartenFeld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenVorlage
import de.teutonstudio.zentralbank.fachlogik.modell.kugelnetz
import de.teutonstudio.zentralbank.fachlogik.modell.KartenAusrichtung
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHimmelsmodus
import de.teutonstudio.zentralbank.fachlogik.modell.RohstoffVorkommen
import de.teutonstudio.zentralbank.fachlogik.modell.VorkommensArt
import de.teutonstudio.zentralbank.fachlogik.modell.enthaelt
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import java.util.UUID
import java.io.File
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

enum class KartenModus(val beschriftung: String) {
    BAUEN("Bauen"),
    SPIELEN("Spielen"),
}

internal enum class KartenWerkzeug(val beschriftung: String) {
    WASSER("Wasser"),
    EBENE("Ebene"),
    WALD("Wald"),
    GEBIRGE("Gebirge"),
    WUESTE("Wüste"),
    SUMPF("Sumpf"),
    EIS("Eis"),
    WASSEROEL("Wasseröl"),
    ROHOEL("Öl"),
    EISENERZ("Eisen"),
    KOHLE("Kohle"),
    GOLD("Gold"),
    LEHM("Lehm"),
    VORKOMMEN_ENTFERNEN("Vorkommen entfernen"),
    TEICH("Teich"),
    SPEZIAL_ENTFERNEN("Spezialfeld entfernen"),
}

@Composable
internal fun EditorSitzung(
    geladen: EditorEntwurf?,
    ausgangsvorlage: KartenVorlage,
    ablage: KartenAblage,
    beiAbbruch: () -> Unit,
    beiGespeichert: (KartenVorlage) -> Unit,
) {
    val verlauf = remember(ausgangsvorlage) { mutableStateListOf(ausgangsvorlage) }
    var verlaufIndex by remember(ausgangsvorlage) { mutableIntStateOf(0) }
    val entwurf = verlauf[verlaufIndex]
    val start = remember { geladen?.stand ?: EditorStand(ausgangsvorlage.name) }
    var name by remember { mutableStateOf(start.name) }
    var werkzeugeOffen by remember { mutableStateOf(start.leiste) }
    var polAuswahl by remember { mutableStateOf(start.pol) }
    var werkzeug by remember { mutableStateOf(start.werkzeug) }
    var modus by remember { mutableStateOf(start.modus) }
    var rahmen by remember { mutableStateOf(start.rahmen) }
    var saat by remember { mutableStateOf(start.saat) }
    var warnung by remember { mutableStateOf(false) }
    var geaendert by remember { mutableStateOf(geladen != null || ausgangsvorlage.id.startsWith("entwurf-")) }
    val schreiber = remember {
        EntwurfsSchreiber(geladen?.datei ?: EntwurfsDatei(File(ablage.editorVerzeichnis, UUID.randomUUID().toString())))
    }
    DisposableEffect(schreiber) { onDispose { schreiber.schliessen() } }
    val vorschau = rahmenVorschau(entwurf, rahmen)
    var fehlermeldung by remember { mutableStateOf<String?>(null) }
    var wirdGespeichert by remember { mutableStateOf(false) }
    var referenzWirdGeladen by remember(ausgangsvorlage) { mutableStateOf(true) }
    var referenzBild by remember(ausgangsvorlage) { mutableStateOf<ImageBitmap?>(null) }
    var referenzAusrichten by remember { mutableStateOf(start.ausrichten) }
    var bildFehlt by remember { mutableStateOf(false) }
    val kugelkamera = rememberBetrachtungsTransformationsStatus(start.blick)
    val draufsichtStatus = rememberKartenDraufsichtStatus(start.flach)
    val blick = editorBlick(draufsichtStatus, kugelkamera)
    val referenzStatus = remember(ausgangsvorlage) { KartenReferenzEditorStatus() }
    val bauHimmel = remember { HimmelsDarstellung.fuerUhrzeit(12f) }
    val scope = rememberCoroutineScope()
    val bildAuswahl = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            referenzWirdGeladen = true
            fehlermeldung = null
            scope.launch {
                var importierteReferenz: KartenReferenz? = null
                runCatching {
                    val referenz = ablage.referenzImportieren(
                        uri = uri,
                        initialeBreiteInBrettEinheiten = entwurf.empfohleneReferenzBreite(),
                    )
                    importierteReferenz = referenz
                    referenz to referenz.bildDatei.ladeReferenzImageBitmap()
                }.onSuccess { (referenz, bild) ->
                    bildFehlt = false
                    referenzStatus.setze(referenz)
                    referenzBild = bild
                    modus = EditorModus.EINZELN
                    referenzAusrichten = true
                    referenzWirdGeladen = false
                }.onFailure { fehler ->
                    ablage.referenzEntwurfVerwerfen(importierteReferenz)
                    referenzWirdGeladen = false
                    fehlermeldung = fehler.message ?: "Referenzbild konnte nicht geladen werden."
                }
            }
        }
    }

    LaunchedEffect(ablage, ausgangsvorlage.id) {
        if (referenzStatus.initialisiert) {
            referenzWirdGeladen = false
            return@LaunchedEffect
        }
        runCatching {
            val referenz = if (geladen == null) ablage.referenzLaden(ausgangsvorlage.id) else geladen.referenz()
            referenz to referenz?.bildDatei?.ladeReferenzImageBitmap()
        }.onSuccess { (referenz, bild) ->
            referenzStatus.initialisiere(referenz)
            referenzBild = bild
            referenzWirdGeladen = false
        }.onFailure { fehler ->
            bildFehlt = true
            referenzStatus.initialisiere(null)
            referenzWirdGeladen = false
            fehlermeldung = fehler.message ?: "Referenzbild konnte nicht geladen werden."
        }
    }

    if (!referenzStatus.initialisiert || wirdGespeichert) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            text = { Text(if (wirdGespeichert) "Speichert …" else "Lädt Karte …") },
            confirmButton = { CircularProgressIndicator() },
        )
        return
    }

    fun stand() = EditorStand(name, werkzeug, modus, rahmen, saat, draufsichtStatus.transformation,
        kugelkamera.transformation, referenz = referenzStatus.referenz?.metadaten,
        ausrichten = referenzAusrichten, pol = polAuswahl, leiste = werkzeugeOffen)

    fun sichern(karte: KartenVorlage, komplett: Boolean) {
        if (wirdGespeichert) return
        geaendert = true
        if (bildFehlt) return
        schreiber.sichern(karte, stand(), referenzStatus.referenz?.bildDatei, komplett)
    }

    LaunchedEffect(referenzStatus.initialisiert, bildFehlt) {
        if (bildFehlt) return@LaunchedEffect
        var erstes = true
        snapshotFlow { stand() to referenzStatus.referenz?.bildDatei }.collect {
            if (!erstes || geaendert && geladen == null) sichern(verlauf[verlaufIndex], erstes)
            erstes = false
        }
    }

    fun abbrechen() {
        if (wirdGespeichert) return
        if (geaendert) warnung = true else beiAbbruch()
    }

    fun uebernehme(neu: KartenVorlage, strich: Boolean = false) {
        if (neu == verlauf[verlaufIndex] || wirdGespeichert) return
        while (verlauf.lastIndex > verlaufIndex) verlauf.removeAt(verlauf.lastIndex)
        verlauf += neu
        verlaufIndex = verlauf.lastIndex
        if (strich) schreiber.strichBeendet(neu, stand(), referenzStatus.referenz?.bildDatei)
        else sichern(neu, true)
    }

    fun schliessen(manuell: Boolean) {
        if (wirdGespeichert || referenzWirdGeladen || bildFehlt) return
        warnung = false
        fehlermeldung = null
        val aktuell = verlauf[verlaufIndex]
        val referenz = referenzStatus.referenz
        sichern(aktuell, true)
        wirdGespeichert = true
        scope.launch {
            try {
                schreiber.warten()
                if (manuell) {
                    val karte = ablage.eigeneKarteSpeichern(aktuell.copy(name = name.trim()), referenz)
                    withContext(Dispatchers.IO) { schreiber.datei.loeschen() }
                    beiGespeichert(karte)
                } else {
                    ablage.referenzEntwurfVerwerfen(referenz)
                    beiAbbruch()
                }
            } catch (e: Exception) {
                wirdGespeichert = false
                fehlermeldung = e.message ?: "Sicherung fehlgeschlagen."
            }
        }
    }

    val darfSpeichern = name.isNotBlank() && !wirdGespeichert && !referenzWirdGeladen &&
        !bildFehlt && rahmen.umriss == null
    if (warnung) androidx.compose.material3.AlertDialog(
        onDismissRequest = { warnung = false },
        title = { Text("Ungespeicherte Änderungen") },
        text = {
            Column {
                if (rahmen.umriss != null) Text("Die offene Vorschau bleibt im Entwurf. Vor dem manuellen Speichern bitte übernehmen oder schließen.")
                if (name.isBlank()) Text("Zum manuellen Speichern fehlt der Kartenname.")
                Button({ schliessen(true) }, Modifier.fillMaxWidth(), enabled = darfSpeichern) { Text("Speichern und schließen") }
                OutlinedButton({ schliessen(false) }, Modifier.fillMaxWidth(), enabled = !referenzWirdGeladen && !bildFehlt) {
                    Text("Entwurf behalten und schließen")
                }
            }
        },
        confirmButton = { TextButton({ warnung = false }) { Text("Weiter bearbeiten") } },
    )

    SpielDialog(
        onDismissRequest = { if (!wirdGespeichert) abbrechen() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(if (entwurf.hexagon.kugel) "Kugelglobus" else "Spielkarte – Draufsicht")
                        Text(schreiber.status, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = { werkzeugeOffen = !werkzeugeOffen }) {
                        Text(if (werkzeugeOffen) "Werkzeuge ausblenden" else "Werkzeuge · ${werkzeug.beschriftung}")
                    }
                }
                Text(
                    if (entwurf.hexagon.kugel) "Radius ${entwurf.hexagon.kugelnetz.radius} · ${entwurf.hexagon.anzahlFelder} Dreiecke"
                    else "Das Dreiecksraster ist unbegrenzt. Nicht belegte Dreiecke stellen Wasser dar.",
                    style = MaterialTheme.typography.bodySmall,
                )
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                    val breiteAnsicht = maxWidth > maxHeight && maxWidth >= 560.dp
                    val werkzeuge: @Composable (Modifier) -> Unit = { modifier ->
                        KartenWerkzeugleiste(
                            modifier = modifier,
                            modus = modus, beiModus = {
                                polAuswahl = false
                                referenzAusrichten = false
                                modus = it
                            },
                            rahmen = rahmen, beiRahmen = { rahmen = it },
                            vorschau = vorschau,
                            beiUebernahme = {
                                rahmen = rahmen.copy(umriss = null, entfernen = emptySet())
                                uebernehme(it)
                            },
                            saat = saat, beiSaat = { saat = it },
                            name = name,
                            beiName = { name = it },
                            karte = entwurf,
                            werkzeug = werkzeug,
                            beiWerkzeug = { werkzeug = it },
                            beiKarteGeneriert = { uebernehme(it) },
                            beiHimmelsmodus = { modus ->
                                polAuswahl = false
                                uebernehme(entwurf.copy(ausrichtung = KartenAusrichtung(modus,
                                    entwurf.ausrichtung.polFeld.takeUnless { modus == KartenHimmelsmodus.FEST })))
                            },
                            beiPolAuswahl = { modus = EditorModus.EINZELN; polAuswahl = true; referenzAusrichten = false },
                            beiAnsichtZuruecksetzen = {
                                if (entwurf.hexagon.kugel) kugelkamera.setze(BetrachtungsTransformation())
                                else draufsichtStatus.setze(DraufsichtTransformation())
                            },
                            referenz = referenzStatus.referenz,
                            referenzWirdGeladen = referenzWirdGeladen,
                            referenzAusrichten = referenzAusrichten,
                            beiReferenzAuswaehlen = { bildAuswahl.launch("image/*") },
                            beiReferenzAusrichten = { modus = EditorModus.EINZELN; polAuswahl = false; referenzAusrichten = it },
                            beiReferenzMetadaten = { metadaten ->
                                referenzStatus.aktualisiereMetadaten { metadaten }
                            },
                            beiReferenzEntfernen = {
                                referenzStatus.setze(null)
                                referenzBild = null
                                referenzAusrichten = false
                            },
                            kannRueckgaengig = verlaufIndex > 0,
                            kannWiederholen = verlaufIndex < verlauf.lastIndex,
                            beiRueckgaengig = { if (verlaufIndex > 0) sichern(verlauf[--verlaufIndex], true) },
                            beiWiederholen = { if (verlaufIndex < verlauf.lastIndex) sichern(verlauf[++verlaufIndex], true) },
                        )
                    }
                    val editor = rememberBeweglichesBrett { modifier ->
                        Box(modifier = modifier) {
                            if (entwurf.hexagon.kugel) {
                                Spielbrett3D(remember(entwurf) { entwurf.zu3DModell() },
                                    betrachtungsStatus = kugelkamera,
                                    onDreieckBeruehrt = { uebernehme(entwurf.wendeWerkzeugAn(it, werkzeug)) })
                            } else KartenEditorDraufsicht(
                                karte = entwurf,
                                status = draufsichtStatus,
                                referenzStatus = referenzStatus,
                                referenzBild = referenzBild,
                                referenzAusrichten = referenzAusrichten,
                                modifier = Modifier.fillMaxSize(),
                                onDreieckBeruehrt = { treffer ->
                                    fehlermeldung = null
                                    if (polAuswahl) {
                                        val feld = treffer.position.zuKartenFeld()
                                        if (entwurf.hexagon.enthaelt(feld)) {
                                            uebernehme(entwurf.copy(ausrichtung = entwurf.ausrichtung.copy(polFeld = feld)))
                                            polAuswahl = false
                                        } else fehlermeldung = "Wähle ein Feld innerhalb des gespeicherten Hexagons."
                                    } else uebernehme(entwurf.wendeWerkzeugAn(treffer, werkzeug))
                                },
                            )
                            if (modus != EditorModus.EINZELN && !polAuswahl && !referenzAusrichten &&
                                !wirdGespeichert && !referenzWirdGeladen && !bildFehlt) {
                                ZeichenFlaeche(entwurf.hexagon, blick, modus, werkzeug, rahmen, vorschau.ergebnis,
                                    beiRahmen = { rahmen = it },
                                    beiPunkten = { punkte, beginn ->
                                        if (beginn) sichern(verlauf[verlaufIndex], !geaendert)
                                        schreiber.malen(punkte, werkzeug, beginn)
                                    },
                                    beiStrich = { punkte -> uebernehme(verlauf[verlaufIndex].bemale(punkte, werkzeug), strich = true) },
                                )
                            }
                            if (!entwurf.hexagon.kugel) SpielbrettKompass(
                                himmel = bauHimmel,
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                            )
                            Text(
                                text = if (modus == EditorModus.MALEN) "Malen · Zwei Finger zum Navigieren"
                                else if (modus == EditorModus.RAHMEN) "Rahmen · Zwei Finger zum Navigieren"
                                else if (entwurf.hexagon.kugel) "Tippen zum Bearbeiten · Ziehen zum Drehen" else if (polAuswahl) "Feld für den Pol wählen" else if (referenzAusrichten) {
                                    "Referenz ausrichten · Ziehen: verschieben · Pinch: skalieren"
                                } else {
                                    "Tippen: Karte bearbeiten · Ziehen: verschieben · Pinch: zoomen"
                                },
                                modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    if (breiteAnsicht) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (werkzeugeOffen) werkzeuge(Modifier.widthIn(max = minOf(360.dp, this@BoxWithConstraints.maxWidth * .42f)).fillMaxSize())
                            editor(Modifier.weight(1f).fillMaxSize())
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            editor(Modifier.weight(1f).fillMaxWidth())
                            if (werkzeugeOffen) werkzeuge(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight * .45f))
                        }
                    }
                }
                if (bildFehlt) TextButton({
                    bildFehlt = false
                    fehlermeldung = null
                    referenzAusrichten = false
                    sichern(verlauf[verlaufIndex], true)
                }) {
                    Text("Ohne Referenzbild weiterarbeiten")
                }
                (fehlermeldung ?: schreiber.fehler)?.let { meldung ->
                    Text(meldung, color = MaterialTheme.colorScheme.error)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = ::abbrechen, enabled = !wirdGespeichert) {
                        Text("Abbrechen")
                    }
                    Button(
                        modifier = Modifier.padding(start = 8.dp),
                        enabled = darfSpeichern,
                        onClick = { schliessen(true) },
                    ) {
                        Text("Als eigene Karte speichern")
                    }
                }
            }
        }
    }
}

@Composable
private fun KartenWerkzeugleiste(
    modus: EditorModus,
    beiModus: (EditorModus) -> Unit,
    rahmen: Rahmen,
    beiRahmen: (Rahmen) -> Unit,
    vorschau: VorschauStatus,
    beiUebernahme: (KartenVorlage) -> Unit,
    saat: Saat,
    beiSaat: (Saat) -> Unit,
    modifier: Modifier,
    name: String,
    beiName: (String) -> Unit,
    karte: KartenVorlage,
    werkzeug: KartenWerkzeug,
    beiWerkzeug: (KartenWerkzeug) -> Unit,
    beiKarteGeneriert: (KartenVorlage) -> Unit,
    beiHimmelsmodus: (KartenHimmelsmodus) -> Unit,
    beiPolAuswahl: () -> Unit,
    beiAnsichtZuruecksetzen: () -> Unit,
    referenz: KartenReferenz?,
    referenzWirdGeladen: Boolean,
    referenzAusrichten: Boolean,
    beiReferenzAuswaehlen: () -> Unit,
    beiReferenzAusrichten: (Boolean) -> Unit,
    beiReferenzMetadaten: (KartenReferenzMetadaten) -> Unit,
    beiReferenzEntfernen: () -> Unit,
    kannRueckgaengig: Boolean,
    kannWiederholen: Boolean,
    beiRueckgaengig: () -> Unit,
    beiWiederholen: () -> Unit,
) {
    val generatorSeed = saat.seed
    val generatorProfil = saat.profil
    val generatorDichte = saat.dichte
    val generator = remember { KartenGenerator() }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = beiName,
            label = { Text("Kartenname") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = beiRueckgaengig, enabled = kannRueckgaengig) {
                Text("Rückgängig")
            }
            OutlinedButton(onClick = beiWiederholen, enabled = kannWiederholen) {
                Text("Wiederholen")
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((m, text) in listOf(EditorModus.EINZELN to "Einzeln", EditorModus.MALEN to "Malen", EditorModus.RAHMEN to "Rahmen")) {
                FilterChip(modus == m, { beiModus(m) }, { Text(text) }, enabled = rahmen.umriss == null)
            }
        }
        if (modus == EditorModus.RAHMEN) {
            RahmenLeiste(rahmen, vorschau, beiRahmen, beiUebernahme)
            return@Column
        }
        if (karte.hexagon.kugel) {
            Text("Planetenradius ${karte.hexagon.kugelnetz.radius} · ${karte.hexagon.anzahlFelder} Dreiecke")
            OutlinedButton(onClick = beiAnsichtZuruecksetzen) { Text("Zentrieren") }
        } else {
            Text(
                "Gespeichertes Hexagon: Radius ${karte.hexagon.radius} · " +
                    "${karte.hexagon.anzahlFelder} Dreiecke",
                style = MaterialTheme.typography.bodySmall,
            )
            Text("Himmelsrichtungen", style = MaterialTheme.typography.titleSmall)
            KartenHimmelsmodus.entries.forEach { modus ->
                FilterChip(selected = modus == karte.ausrichtung.modus, onClick = { beiHimmelsmodus(modus) },
                    label = { Text(when (modus) {
                        KartenHimmelsmodus.FEST -> "Norden oben"
                        KartenHimmelsmodus.NORDPOL -> "Nordpol"
                        KartenHimmelsmodus.SUEDPOL -> "Südpol"
                    }) })
            }
            if (karte.ausrichtung.modus != KartenHimmelsmodus.FEST) {
                OutlinedButton(onClick = beiPolAuswahl) { Text("Pol auf Karte wählen") }
            }
            Text("Ansicht", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = beiAnsichtZuruecksetzen) {
                Text("Zentrieren")
            }
            Text("Referenzbild", style = MaterialTheme.typography.titleSmall)
            when {
                referenzWirdGeladen -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Text("Referenzbild wird geladen …")
                }
                referenz == null -> {
                    OutlinedButton(onClick = beiReferenzAuswaehlen) {
                        Text("Referenzbild auswählen")
                    }
                    Text(
                        "Das Bild wird nur als lokale Hilfe im Baumodus verwendet.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                else -> ReferenzWerkzeuge(
                    referenz = referenz,
                    karte = karte,
                    ausrichten = referenzAusrichten,
                    beiAuswaehlen = beiReferenzAuswaehlen,
                    beiAusrichten = beiReferenzAusrichten,
                    beiMetadaten = beiReferenzMetadaten,
                    beiEntfernen = beiReferenzEntfernen,
                )
            }
        }
        Text("Gelände", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            KartenWerkzeug.entries.filter(KartenWerkzeug::istGelaendeWerkzeug).forEach { eintrag ->
                FilterChip(
                    selected = werkzeug == eintrag,
                    onClick = { beiWerkzeug(eintrag) },
                    label = { Text(eintrag.beschriftung) },
                )
            }
        }
        Text("Vorkommen", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            KartenWerkzeug.entries.filter(KartenWerkzeug::istVorkommensWerkzeug).forEach { eintrag ->
                FilterChip(
                    selected = werkzeug == eintrag,
                    onClick = { beiWerkzeug(eintrag) },
                    label = { Text(eintrag.beschriftung) },
                )
            }
        }
        Text("Spezialfelder", style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            KartenWerkzeug.entries
                .filter { eintrag -> !eintrag.istGelaendeWerkzeug() && !eintrag.istVorkommensWerkzeug() }
                .forEach { eintrag ->
                    FilterChip(
                        selected = werkzeug == eintrag,
                        onClick = { beiWerkzeug(eintrag) },
                        label = { Text(eintrag.beschriftung) },
                    )
                }
        }
        Text("Kartengenerator", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = generatorSeed,
            onValueChange = { beiSaat(saat.copy(seed = it)) },
            label = { Text("Seed") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            KartenGeneratorProfil.entries.forEach { profil ->
                FilterChip(
                    selected = generatorProfil == profil,
                    onClick = { beiSaat(saat.copy(profil = profil)) },
                    label = { Text(profil.name.lowercase().replaceFirstChar(Char::uppercase)) },
                )
            }
        }
        Text("Vorkommensdichte", style = MaterialTheme.typography.labelMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VorkommensDichte.entries.forEach { dichte ->
                FilterChip(
                    selected = generatorDichte == dichte,
                    onClick = { beiSaat(saat.copy(dichte = dichte)) },
                    label = { Text(dichte.name.lowercase().replaceFirstChar(Char::uppercase)) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!karte.hexagon.kugel) OutlinedButton(
                enabled = generatorSeed.toLongOrNull() != null,
                onClick = {
                    val seed = generatorSeed.toLongOrNull() ?: return@OutlinedButton
                    val ergebnis = generator.generiere(
                        seed = seed,
                        konfiguration = KartenGeneratorKonfiguration(
                            radius = karte.hexagon.radius.coerceAtLeast(4),
                            profil = generatorProfil,
                            vorkommensDichte = generatorDichte,
                            maximaleVersuche = 16,
                        ),
                    )
                    beiKarteGeneriert(
                        ergebnis.vorlage.alsSpielkarte().mitStartregionen(7).alsVorlage().copy(
                            id = karte.id,
                            name = karte.name,
                        ),
                    )
                },
            ) {
                Text("Karte generieren")
            }
            OutlinedButton(
                enabled = generatorSeed.toLongOrNull() != null && karte.gelaendefelder.isNotEmpty(),
                onClick = {
                    val seed = generatorSeed.toLongOrNull() ?: return@OutlinedButton
                    beiKarteGeneriert(
                        generator.verteileVorkommenNeu(
                            vorlage = karte,
                            seed = seed,
                            dichte = generatorDichte,
                        ),
                    )
                },
            ) {
                Text("Vorkommen neu")
            }
        }
        Text(
            "Wasseröl lässt sich auf Wasser innerhalb der Karte setzen. Ein Teich entfernt vorhandene Vorkommen. " +
                if (VorkommensArt.LEHM.erlaubtAuf(GelaendeTyp.EBENE, karte.formatVersion)) {
                    "Rohstoffvorkommen lassen sich auf jedem Landgelände setzen."
                } else {
                    "Eisenerz, Kohle und Lehm gehören ins Gebirge. Öl ist auf jedem Landgelände möglich."
                },
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            "${karte.gelaendefelder.size} Geländedreiecke · " +
                "${karte.spezialfelder.size} Spezialfelder · ${karte.vorkommen.size} Vorkommen",
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

internal fun KartenVorlage.wendeWerkzeugAn(
    treffer: DreieckTreffer,
    werkzeug: KartenWerkzeug,
): KartenVorlage {
    return bemale(listOf(Malpunkt(treffer)), werkzeug)
}

internal fun KartenWerkzeug.gelaendeOderNull(): GelaendeTyp? = when (this) {
    KartenWerkzeug.WASSER -> null
    KartenWerkzeug.EBENE -> GelaendeTyp.EBENE
    KartenWerkzeug.WALD -> GelaendeTyp.WALD
    KartenWerkzeug.GEBIRGE -> GelaendeTyp.GEBIRGE
    KartenWerkzeug.WUESTE -> GelaendeTyp.WUESTE
    KartenWerkzeug.SUMPF -> GelaendeTyp.SUMPF
    KartenWerkzeug.EIS -> GelaendeTyp.EIS
    KartenWerkzeug.ROHOEL,
    KartenWerkzeug.WASSEROEL,
    KartenWerkzeug.EISENERZ,
    KartenWerkzeug.KOHLE,
    KartenWerkzeug.GOLD,
    KartenWerkzeug.LEHM,
    KartenWerkzeug.VORKOMMEN_ENTFERNEN,
    KartenWerkzeug.TEICH,
    KartenWerkzeug.SPEZIAL_ENTFERNEN -> null
}

internal fun KartenWerkzeug.vorkommenOderNull(): VorkommensArt? = when (this) {
    KartenWerkzeug.WASSEROEL -> VorkommensArt.WASSEROEL
    KartenWerkzeug.ROHOEL -> VorkommensArt.ROHOEL
    KartenWerkzeug.EISENERZ -> VorkommensArt.EISENERZ
    KartenWerkzeug.KOHLE -> VorkommensArt.KOHLE
    KartenWerkzeug.GOLD -> VorkommensArt.GOLD
    KartenWerkzeug.LEHM -> VorkommensArt.LEHM
    else -> null
}

private fun KartenWerkzeug.istGelaendeWerkzeug(): Boolean = when (this) {
    KartenWerkzeug.WASSER,
    KartenWerkzeug.EBENE,
    KartenWerkzeug.WALD,
    KartenWerkzeug.GEBIRGE,
    KartenWerkzeug.WUESTE,
    KartenWerkzeug.SUMPF,
    KartenWerkzeug.EIS -> true
    else -> false
}

private fun KartenWerkzeug.istVorkommensWerkzeug(): Boolean = when (this) {
    KartenWerkzeug.ROHOEL,
    KartenWerkzeug.WASSEROEL,
    KartenWerkzeug.EISENERZ,
    KartenWerkzeug.KOHLE,
    KartenWerkzeug.GOLD,
    KartenWerkzeug.LEHM,
    KartenWerkzeug.VORKOMMEN_ENTFERNEN -> true
    else -> false
}

@Composable
private fun ReferenzWerkzeuge(
    referenz: KartenReferenz,
    karte: KartenVorlage,
    ausrichten: Boolean,
    beiAuswaehlen: () -> Unit,
    beiAusrichten: (Boolean) -> Unit,
    beiMetadaten: (KartenReferenzMetadaten) -> Unit,
    beiEntfernen: () -> Unit,
) {
    val metadaten = referenz.metadaten
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Anzeigen")
        Switch(
            checked = metadaten.sichtbar,
            onCheckedChange = { sichtbar ->
                beiMetadaten(metadaten.copy(sichtbar = sichtbar))
                if (!sichtbar) beiAusrichten(false)
            },
        )
    }
    FilterChip(
        selected = ausrichten,
        enabled = metadaten.sichtbar,
        onClick = { beiAusrichten(!ausrichten) },
        label = { Text("Bild ausrichten") },
    )
    Text(
        "Breite: ${metadaten.breiteInBrettEinheiten.anzeigeWert()} Brett-Einheiten",
        style = MaterialTheme.typography.bodySmall,
    )
    Slider(
        value = metadaten.breiteInBrettEinheiten.zuReferenzRegler(),
        onValueChange = { wert ->
            beiMetadaten(
                metadaten.copy(breiteInBrettEinheiten = wert.ausReferenzRegler()),
            )
        },
        valueRange = 0f..1f,
    )
    Text(
        "Deckkraft: ${(metadaten.deckkraft * 100).roundToInt()} %",
        style = MaterialTheme.typography.bodySmall,
    )
    Slider(
        value = metadaten.deckkraft,
        onValueChange = { deckkraft ->
            beiMetadaten(metadaten.copy(deckkraft = deckkraft))
        },
        valueRange = 0f..1f,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        OutlinedButton(
            onClick = {
                beiMetadaten(
                    metadaten.copy(
                        zentrumX = 0f,
                        zentrumZ = 0f,
                        breiteInBrettEinheiten = karte.empfohleneReferenzBreite(),
                    ),
                )
            },
        ) {
            Text("Auf Karte einpassen")
        }
        OutlinedButton(
            onClick = {
                beiMetadaten(metadaten.copy(zentrumX = 0f, zentrumZ = 0f))
            },
        ) {
            Text("Zentrieren")
        }
        OutlinedButton(onClick = beiAuswaehlen) {
            Text("Ersetzen")
        }
        OutlinedButton(onClick = beiEntfernen) {
            Text("Entfernen")
        }
    }
}

private fun KartenVorlage.empfohleneReferenzBreite(): Float =
    (hexagon.radius * 2f * GRUNDDREIECK_SEITENLAENGE)
        .coerceAtLeast(12f)
        .coerceIn(MIN_REFERENZ_BREITE, MAX_REFERENZ_BREITE)

private fun Float.zuReferenzRegler(): Float {
    val minimum = ln(MIN_REFERENZ_BREITE)
    val maximum = ln(MAX_REFERENZ_BREITE)
    return ((ln(coerceIn(MIN_REFERENZ_BREITE, MAX_REFERENZ_BREITE)) - minimum) /
        (maximum - minimum)).coerceIn(0f, 1f)
}

private fun Float.ausReferenzRegler(): Float {
    val minimum = ln(MIN_REFERENZ_BREITE)
    val maximum = ln(MAX_REFERENZ_BREITE)
    return exp(minimum + coerceIn(0f, 1f) * (maximum - minimum))
        .coerceIn(MIN_REFERENZ_BREITE, MAX_REFERENZ_BREITE)
}

private fun Float.anzeigeWert(): String = when {
    this >= 1_000f -> roundToInt().toString()
    this >= 10f -> ((this * 10).roundToInt() / 10f).toString()
    else -> ((this * 100).roundToInt() / 100f).toString()
}

internal fun Map<KartenFeld, GelaendeTyp>.zuSortiertenGelaendefeldern(): List<GelaendeFeld> =
    entries
        .sortedWith(
            compareBy<Map.Entry<KartenFeld, GelaendeTyp>> { it.key.zeile }
                .thenBy { it.key.spalte }
                .thenBy { it.key.haelfte.ordinal },
        )
        .map { (position, gelaende) -> GelaendeFeld(position, gelaende) }

internal fun List<RohstoffVorkommen>.zuSortiertenVorkommen(): List<RohstoffVorkommen> =
    sortedWith(
        compareBy<RohstoffVorkommen> { it.position.zeile }
            .thenBy { it.position.spalte }
            .thenBy { it.position.haelfte.ordinal }
            .thenBy { it.art.ordinal },
    )
