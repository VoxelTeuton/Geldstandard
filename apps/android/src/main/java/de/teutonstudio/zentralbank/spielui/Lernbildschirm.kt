package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.anwendung.Lernpartie
import de.teutonstudio.zentralbank.anwendung.Lernweg
import de.teutonstudio.zentralbank.anwendung.Lernuebung
import androidx.activity.compose.BackHandler
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rememberSpielIcon
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rohstoffIconPfad
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.*

@Composable
internal fun Lernbildschirm(modell: Lernmodell, zurueck: () -> Unit, freiesSpiel: (SpielZustand) -> Unit) {
    var kapitel by rememberSaveable { mutableStateOf(false) }
    if(kapitel) {
        KapitelUebung { kapitel=false }
        return
    }
    val spiel = modell.spiel
    if (spiel == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (modell.fehler == null) CircularProgressIndicator()
            else Column {
                Spieltext(modell.fehler.orEmpty())
                Button(onClick = zurueck) { Text("Zum Menü") }
            }
        }
        return
    }
    val auftrag = spiel.auftrag
    val karte = requireNotNull(spiel.stand.karte)
    val kamera = rememberBetrachtungsTransformationsStatus(BetrachtungsTransformation(zoom = 1.65f, neigungGrad = 58f))
    val ziel = auftrag.wahlen.firstNotNullOfOrNull { it.ort }
    var markierung by remember(spiel) { mutableStateOf(ziel.takeIf { spiel.runde <= 1 || spiel.uebung != null }) }
    var hilfe by remember(spiel) { mutableStateOf(false) }
    var vertrag by remember(spiel) { mutableStateOf<Int?>(null) }
    var uebungen by remember { mutableStateOf(false) }
    BackHandler(enabled = spiel.uebung != null, onBack = modell::fortsetzen)
    var optionen by remember { mutableStateOf(false) }
    var buecher by rememberSaveable { mutableStateOf(false) }
    var neustart by remember { mutableStateOf(false) }
    var nachricht by remember(spiel) { mutableStateOf("") }

    val erklaertAnleihe = auftrag.zeigtAnleihe || spiel.uebung == Lernuebung.BANK
    var anleihe by rememberSaveable(spiel) { mutableStateOf(erklaertAnleihe) }
    // Beim Drehen wechselt das Brett zwischen Row und Column.
    val bankblick = rememberSaveable(spiel, anleihe, saver = Bankblick.Saver) { Bankblick() }
    BackHandler(enabled = anleihe) { anleihe = false }

    fun zeige(ort: KartenOrt) {
        val punkt = ort.brettPunkt(karte.hexagon.zentrum)
        kamera.setze(BetrachtungsTransformation(zoom = 3.5f, neigungGrad = 65f, fokusX = punkt.x, fokusZ = punkt.z))
        markierung = ort
        nachricht = ""
    }
    LaunchedEffect(spiel) {
        markierung?.let { zeige(it) }
        if (spiel.fertig) {
            kamera.setze(BetrachtungsTransformation(zoom = 2.45f, neigungGrad = 60f, fokusX = -3f, fokusZ = 11f))
        }
    }
    fun waehle(i: Int) {
        if (modell.rechnet) return
        if (auftrag.wahlen[i].vertrag) vertrag = i else modell.waehle(spiel, i)
    }
    fun antippen(orte: List<KartenOrt>): Boolean {
        val i = auftrag.wahlen.indexOfFirst { it.ort != null && it.ort in orte }
        if (i >= 0) waehle(i)
        else if (ziel != null) nachricht = "Hier passt der Auftrag nicht. „Ort zeigen“ markiert das Ziel."
        return i >= 0
    }

    val brett = rememberBeweglichesBrett feld@{ modifier ->
        if (anleihe) {
            Anleiheszene(modifier, bankblick) { anleihe = false }
            return@feld
        }
        val basis = remember(karte) { karte.zu3DModell(spielerReihenfolge = spiel.stand.spieler.map { it.id }) }
        Box(modifier) {
            Spielbrett3D(
                modell = remember(basis, markierung) { basis.mitKartenAuswahl(markierung) },
                modifier = Modifier.fillMaxSize().testTag("Lernkarte"),
                betrachtungsStatus = kamera,
                spielernamen = spiel.stand.spieler.associate { it.id.wert to it.name },
                spielDarstellung = true,
                eingebetteteVorschau = true,
                einfacheGrafik = true,
                beiBauwerkBeruehrt = { antippen(listOf(it)) },
                onDreieckBeruehrt = { treffer -> antippen(KartenZielModus.entries.mapNotNull { treffer.zuKartenOrt(it) }) },
            )
            Row(Modifier.align(Alignment.TopStart).padding(12.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpielTaste("Lotsenbucht", Zeichen.Karte, grund = Tannengruen.copy(alpha = .94f)) {
                    markierung = null
                    kamera.setze(BetrachtungsTransformation(zoom = 1.15f, neigungGrad = 72f))
                }
                if (erklaertAnleihe || spiel.uebung == Lernuebung.ZEIT) SpielTaste("Anleihen in 3D", Zeichen.Blatt, grund = Tannengruen) { anleihe = true }
                if (ziel != null) SpielTaste("Ort zeigen", Zeichen.Brett, grund = Tannengruen.copy(alpha = .94f)) { zeige(ziel) }
            }
            val hinweis = modell.fehler ?: nachricht.ifBlank { spiel.wirkung.takeUnless { it == auftrag.ziel }.orEmpty() }
            if (hinweis.isNotEmpty()) Surface(Modifier.align(Alignment.BottomCenter).padding(14.dp),
                color = if (modell.fehler == null) Tannengruen.copy(alpha = .94f) else MaterialTheme.colorScheme.errorContainer,
                contentColor = if (modell.fehler == null) Elfenbein else MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(8.dp)) {
                Spieltext(hinweis, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    val aufgaben: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(horizontal = 20.dp)) {
            val scroll = rememberScrollState()
            LaunchedEffect(spiel) { scroll.scrollTo(0) }
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Text(if (spiel.uebung != null) "ÜBUNG  ·  KOPIE" else if (spiel.probe) "PROBE  ·  KOPIE" else "MÜHLHEIM   /   RUNDE ${spiel.runde}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                Text(auftrag.titel, fontFamily = FontFamily.Serif, fontSize = 27.sp, lineHeight = 32.sp)
                Spieltext(auftrag.ziel, style = MaterialTheme.typography.bodyLarge)
                auftrag.wahlen.forEachIndexed { i, wahl ->
                    SpielTaste(wahl.text, if (wahl.vertrag) Zeichen.Blatt else Zeichen.Pfeil,
                        Modifier.fillMaxWidth().testTag("Lernwahl-$i"), betont = auftrag.wahlen.size == 1,
                        grund = Tafelgruen, aktiv = !modell.rechnet, menue = true) { waehle(i) }
                }
                if (spiel.fertig) {
                    Spieltext(auftrag.grund)
                    SpielTaste("Frei weiterspielen", Zeichen.Pfeil, Modifier.fillMaxWidth(), betont = true) {
                        freiesSpiel(spiel.freiesSpiel())
                    }
                    if (modell.ergebnisse.size == 2) {
                        Text("Deine beiden Überfahrten", fontWeight = FontWeight.Bold)
                        modell.ergebnisse.forEach { (weg, wert) ->
                            Text((if (weg == Lernweg.EIGEN) "Eigenproduktion" else "Handel und Anleihe") + "\n" + wert)
                        }
                    }
                    OutlinedButton(onClick = { modell.wiederholen(true) }) { Text("Anderen Weg ausprobieren") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { hilfe = !hilfe }) { Text(if (hilfe) "Hilfe schließen" else "Warum?") }
                        if (spiel.uebung == null && modell.zurueckMoeglich) TextButton(onClick = modell::zurueck, enabled = !modell.rechnet) {
                            Text("Rückgängig")
                        }
                    }
                    if (hilfe) Spieltext(auftrag.grund, color = MaterialTheme.colorScheme.primary)
                }
                if (spiel.uebung != null) {
                    OutlinedButton(onClick = modell::fortsetzen, enabled = !modell.rechnet) { Text("Zurück zur Lernpartie") }
                } else if (modell.hatAbzweig && (spiel.weg == null || spiel.fertig)) {
                    OutlinedButton(onClick = { uebungen = true }) { Text("Übungen · ${modell.geschafft.size} / ${Lernuebung.entries.size}") }
                }
                HorizontalDivider()
                Vorrat(spiel, hilfe)
            }
            if (modell.rechnet) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }

    Column(Modifier.fillMaxSize().background(Tannengruen).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SpielTaste("Menü", Zeichen.Zurueck, beiKlick = zurueck)
            SpielTaste("Drei Kapitel", Zeichen.Buch) { kapitel=true }
            Text("Die erste Überfahrt", color = Gold, fontFamily = FontFamily.Serif, fontSize = 22.sp)
            Spacer(Modifier.width(6.dp))
            Text("Häfen versorgt   ${spiel.versorgt} / 3", color = Elfenbein)
            if (spiel.uebung != null) SpielTaste("Zur Lernpartie", Zeichen.Zurueck, beiKlick = modell::fortsetzen)
            else {
                if (modell.hatAbzweig) SpielTaste("Übungen", Zeichen.Buch, aktiv = !modell.rechnet) { uebungen = true }
                SpielTaste("Optionen", Zeichen.Menue, aktiv = !modell.rechnet) { optionen = true }
            }
        }
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth > 730.dp && maxWidth > maxHeight) {
                    Row {
                        brett(Modifier.weight(1f).fillMaxHeight())
                        aufgaben(Modifier.width((this@BoxWithConstraints.maxWidth * .32f).coerceIn(340.dp, 440.dp)).fillMaxHeight())
                    }
                } else Column {
                    brett(Modifier.weight(.43f).fillMaxWidth())
                    aufgaben(Modifier.weight(.57f).fillMaxWidth())
                }
            }
        }
    }

    if (uebungen) SpielHinweis(onDismissRequest = { uebungen = false },
        title = { Text("Übungen und Spielstile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Jede Übung startet in einer Kopie mit vorbereiteten Vorräten. Deine Partie bleibt erhalten.")
                Lernuebung.entries.forEach { art ->
                    if (art == Lernuebung.RESERVE) Text("Acht Spielstile im Vergleich", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { uebungen = false; modell.ueben(art) }) {
                        Text(if (art in modell.geschafft) "✓  ${art.titel}" else art.titel)
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { uebungen = false }) { Text("Schließen") } })
    if (optionen) SpielHinweis(onDismissRequest = { optionen = false }, title = { Text("Die erste Überfahrt") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = { optionen = false; modell.wiederholen(false) }) { Text("Abschnitt wiederholen") }
                if (modell.hatAbzweig) TextButton(onClick = { optionen = false; modell.wiederholen(true) }) {
                    Text("Anderen Weg ausprobieren")
                }
                TextButton(onClick = { optionen = false; anleihe = true }) { Text("Anleihen in 3D") }
                TextButton(onClick = { optionen = false; buecher = true }) { Text("Bücher") }
                TextButton(onClick = { optionen = false; neustart = true }) { Text("Von vorn beginnen") }
            }
        }, confirmButton = { TextButton(onClick = { optionen = false }) { Text("Schließen") } })
    if (buecher) BuecherDialog { buecher = false }
    if (neustart) SpielHinweis(onDismissRequest = { neustart = false },
        title = { Text("Lernpartie zurücksetzen?") }, text = { Text("Die bisherigen Versuche dieser Lernpartie gehen verloren.") },
        confirmButton = { Button(onClick = { neustart = false; modell.neu() }) { Text("Neu beginnen") } },
        dismissButton = { TextButton(onClick = { neustart = false }) { Text("Abbrechen") } })
    vertrag?.let { i ->
        SpielHinweis(onDismissRequest = { vertrag = null }, title = { Text(auftrag.wahlen[i].text) },
            text = { Spieltext("${auftrag.ziel}\n\nKonto im Plan: ${spiel.konto.zuMarkString()}\nDie Unterschrift bindet dich für diesen Versuch.") },
            confirmButton = { Button(onClick = { vertrag = null; modell.waehle(spiel, i) }) { Text("Unterzeichnen") } },
            dismissButton = { TextButton(onClick = {
                vertrag = null
                if (spiel.probe) modell.waehle(spiel, 0) else modell.wiederholen(true)
            }) { Text(if (spiel.uebung != null) "ÜBUNG  ·  KOPIE" else if (spiel.probe) "Ablehnen" else "Ablehnen und ab Runde 4 neu planen") } })
    }
}

@Composable
private fun Vorrat(spiel: Lernpartie, details: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Zugplan", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(spiel.konto.zuMarkString(), fontWeight = FontWeight.Bold)
    }
    val waren = listOf(NAHRUNG, KOHLE, BRETTER, ZIEGEL, STAHL, SCHWEROEL) +
        listOf(STAMM, LEHM, EISEN, FLEISCH, WOLLE, FISCH, ROHOEL, DIESEL, GETREIDE, MEHL).filter {
            (spiel.vorher[it] ?: 0) != 0 || (spiel.bestand[it] ?: 0) != 0
        }
    var kette by remember(spiel) { mutableStateOf<Rohstoff?>(null) }
    if (details) Text("Vorrat + Ertrag − Unterhalt ± Plan = Rest", style = MaterialTheme.typography.labelMedium)
    waren.chunked(if (details) 1 else 2).forEach { zeile ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            zeile.forEach { ware ->
                val rest = spiel.bestand[ware] ?: 0
                Row(Modifier.weight(1f).heightIn(min = 40.dp).clickable { kette = if (kette == ware) null else ware },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Image(rememberSpielIcon(ware.rohstoffIconPfad(), 30.dp), null, Modifier.size(30.dp))
                    Text(ware.bauName(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    if (details) {
                        val vor = spiel.vorher[ware] ?: 0
                        val plus = spiel.ertrag[ware] ?: 0
                        val minus = spiel.verbrauch[ware] ?: 0
                        val plan = rest - vor - plus + minus
                        Text("$vor + $plus − $minus ${if (plan < 0) "− ${-plan}" else "+ $plan"} =")
                    }
                    Text("$rest", fontWeight = FontWeight.Bold, color = if (rest < 0) MaterialTheme.colorScheme.error else LocalContentColor.current)
                }
            }
            if (!details && zeile.size == 1) Spacer(Modifier.weight(1f))
        }
        if (kette in zeile) Text(when (kette) {
            NAHRUNG, GETREIDE, MEHL -> "Ackerbau → Windmühle → Bäckerei → Nahrung"
            BRETTER, STAMM -> "Förster → Schreiner → Bretter"
            LEHM, ZIEGEL -> "Lehmmine → Brennerei → Ziegel"
            KOHLE -> "Kohlemine → Bahnhof, Häfen und Stahlwerk"
            STAHL, EISEN -> "Eisenmine + Kohlemine → Stahlwerk → Stahl"
            WOLLE, FLEISCH, FISCH -> "Viehhof → Fleisch für die Metzgerei und Wolle für den Fischer"
            else -> "Bohrturm → Raffinerie → Schweröl und Diesel"
        }, color = MaterialTheme.colorScheme.primary)
    }
}
