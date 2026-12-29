package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.daten.karten.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielDialog
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

internal fun unterschiede(a: KartenVorlage, b: KartenVorlage): Set<KartenFeld> {
    val result = hashSetOf<KartenFeld>()
    fun <T> vergleiche(x: Map<KartenFeld, T>, y: Map<KartenFeld, T>) {
        for ((f, wert) in x) if (wert != y[f]) result.add(f)
        for (f in y.keys) if (f !in x) result.add(f)
    }
    vergleiche(a.landNachPosition, b.landNachPosition)
    vergleiche(a.vorkommenNachPosition, b.vorkommenNachPosition)
    val links = a.spezialfelder.toSet()
    val rechts = b.spezialfelder.toSet()
    for (t in (links - rechts) + (rechts - links)) result.addAll(t.positionen)
    return result
}

private fun java.io.File.gleicherInhalt(anderes: java.io.File): Boolean {
    if (length() != anderes.length()) return false
    inputStream().buffered().use { a ->
        anderes.inputStream().buffered().use { b ->
            val x = ByteArray(8192)
            val y = ByteArray(8192)
            while (true) {
                val n = a.read(x)
                if (b.read(y) != n || !x.contentEquals(y)) return false
                if (n < 0) return true
            }
        }
    }
}

private fun zeit(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(ms))

private data class Vergleich(
    val entwurf: EditorEntwurf,
    val original: KartenVorlage?,
    val zeit: Long?,
    val felder: Set<KartenFeld>,
    val referenzAnders: Boolean,
)

@Composable
fun KartenEditorDialog(
    ausgangsvorlage: KartenVorlage,
    ablage: KartenAblage,
    beiAbbruch: () -> Unit,
    beiGespeichert: (KartenVorlage) -> Unit,
) {
    var auswahl by remember { mutableStateOf<KartenVorlage?>(null) }
    var laden by remember { mutableStateOf<EditorEntwurf?>(null) }
    var vergleich by remember { mutableStateOf<Vergleich?>(null) }
    var dateien by remember { mutableStateOf<List<EntwurfsDatei>?>(null) }
    var entfernen by remember { mutableStateOf<EntwurfsDatei?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }
    var beschaeftigt by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(ablage) {
        val liste = withContext(Dispatchers.IO) { ablage.entwuerfe() }
        dateien = liste
        if (liste.isEmpty()) auswahl = ausgangsvorlage
    }
    val karte = auswahl
    if (karte != null) {
        EditorSitzung(laden, karte, ablage, beiAbbruch, beiGespeichert)
        return
    }
    fun oeffnen(datei: EntwurfsDatei) {
        beschaeftigt = true
        fehler = null
        scope.launch {
            try {
                vergleich = withContext(Dispatchers.IO) {
                    val e = datei.laden()
                    val id = e.karte.id
                    val original = runCatching { ablage.vergleichskarte(id) }.getOrNull()?.takeIf {
                        it.hexagon.kugel == e.karte.hexagon.kugel && (!it.hexagon.kugel || it.hexagon == e.karte.hexagon)
                    }
                    val refAnders = original != null && runCatching {
                        val ref = ablage.referenzLaden(id)
                        ref?.metadaten != e.stand.referenz || (ref != null &&
                            !ref.bildDatei.gleicherInhalt(requireNotNull(e.referenz()).bildDatei))
                    }.getOrDefault(true)
                    Vergleich(e, original, ablage.speicherzeit(id),
                        if (original == null) emptySet() else unterschiede(original, e.karte),
                        refAnders)
                }
            } catch (e: Exception) {
                fehler = e.message ?: "Entwurf konnte nicht geöffnet werden."
            } finally { beschaeftigt = false }
        }
    }
    val v = vergleich
    if (v != null) {
        VergleichDialog(v, { vergleich = null }, { vergleich = null; auswahl = v.original }, {
            vergleich = null
            laden = v.entwurf
            auswahl = v.entwurf.karte
        })
        return
    }
    val liste = dateien ?: run {
        AlertDialog(onDismissRequest = beiAbbruch, confirmButton = {},
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) })
        return
    }
    if (liste.isEmpty()) {
        LaunchedEffect(Unit) { auswahl = ausgangsvorlage }
        return
    }
    AlertDialog(
        onDismissRequest = beiAbbruch,
        title = { Text("Gesicherte Entwürfe") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (beschaeftigt) LinearProgressIndicator(Modifier.fillMaxWidth())
                fehler?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                for (d in liste) key(d.ordner) {
                    val titel by produceState("Entwurf", d) {
                        value = withContext(Dispatchers.IO) {
                            runCatching { d.titel().ifBlank { "Ohne Namen" } }.getOrDefault("Nicht lesbarer Entwurf")
                        }
                    }
                    Text(titel, style = MaterialTheme.typography.titleMedium)
                    Text(zeit(d.zeit))
                    FlowRow {
                        TextButton({ oeffnen(d) }, enabled = !beschaeftigt) { Text("Prüfen und öffnen") }
                        TextButton({ entfernen = d }, enabled = !beschaeftigt) { Text("Löschen") }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton({ auswahl = ausgangsvorlage }, enabled = !beschaeftigt) { Text("Mit „${ausgangsvorlage.name}“ fortfahren") } },
        dismissButton = { TextButton(beiAbbruch) { Text("Zurück") } },
    )
    entfernen?.let { d ->
        AlertDialog(
            onDismissRequest = { entfernen = null },
            title = { Text("Entwurf löschen?") },
            text = { Text("Nur die automatische Sicherung vom ${zeit(d.zeit)} wird gelöscht. Die gespeicherte Karte bleibt erhalten.") },
            confirmButton = { TextButton({
                entfernen = null
                beschaeftigt = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { d.loeschen() }
                        dateien = liste - d
                    } catch (e: Exception) { fehler = e.message }
                    finally { beschaeftigt = false }
                }
            }) { Text("Entwurf löschen") } },
            dismissButton = { TextButton({ entfernen = null }) { Text("Zurück") } },
        )
    }
}

@Composable
private fun VergleichDialog(v: Vergleich, zurueck: () -> Unit, original: () -> Unit, fortsetzen: () -> Unit) {
    val e = v.entwurf
    val blick = editorBlick(rememberKartenDraufsichtStatus(e.stand.flach), rememberBetrachtungsTransformationsStatus(e.stand.blick))
    var markieren by remember { mutableStateOf(true) }
    var index by remember { mutableIntStateOf(0) }
    val liste = remember(v) { v.felder.toList() }
    SpielDialog(onDismissRequest = zurueck, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(12.dp)) {
                if (v.original != null) FlowRow(itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(markieren, { markieren = it })
                    Text("${liste.size} geänderte Felder markieren")
                    if (liste.isNotEmpty()) TextButton({
                        val ort = KartenOrt.Feld(liste[index])
                        index = (index + 1) % liste.size
                        if (e.karte.hexagon.kugel) {
                            blick.kugel.setze(ort.kugelMitte().kugelBlick(blick.kugel.transformation, e.karte.hexagon.kugelnetz.seite / 2f))
                        } else {
                            val m = ort.brettPunkt(e.karte.hexagon.zentrum)
                            blick.flach.setze(DraufsichtTransformation(1f, m.x, m.z))
                        }
                    }) { Text("Nächste Änderung") }
                    if (v.original.name != e.stand.name) Text("Name geändert")
                    if (v.referenzAnders) Text("Referenzbild geändert")
                    if (v.original.ausrichtung != e.karte.ausrichtung) Text("Ausrichtung geändert")
                } else Text("Keine passende gespeicherte Fassung verfügbar")
                if (e.stand.rahmen.umriss != null) Text("Offene Rahmenvorschau im Entwurf · noch nicht übernommen")
                val kugel = e.karte.hexagon.kugel
                val felder = if (markieren) v.felder else emptySet()
                Row(if (kugel) Modifier.fillMaxWidth() else Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (v.original != null) VergleichAnsicht(v.original, v.original.name,
                        v.zeit?.let { "Gespeichert · ${zeit(it)}" } ?: "Vorlage", blick, felder, Modifier.weight(1f))
                    VergleichAnsicht(e.karte, e.stand.name, "Entwurf · ${zeit(e.datei.zeit)}", blick, felder, Modifier.weight(1f))
                }
                if (kugel) Kugelvergleich(listOfNotNull(v.original, e.karte), blick, felder, Modifier.weight(1f).fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(zurueck) { Text("Zurück") }
                    if (v.original != null) OutlinedButton(original) { Text("Gespeicherte Karte öffnen") }
                    Button(fortsetzen) { Text("Entwurf fortsetzen") }
                }
            }
        }
    }
}

@Composable
private fun VergleichAnsicht(karte: KartenVorlage, name: String, zeit: String, blick: EditorBlick,
                              felder: Set<KartenFeld>, modifier: Modifier) {
    Column(modifier) {
        Text(name.ifBlank { "Ohne Namen" }, maxLines = 1, style = MaterialTheme.typography.titleMedium)
        Text(zeit, style = MaterialTheme.typography.labelSmall)
        if (!karte.hexagon.kugel) Box(Modifier.fillMaxSize().clipToBounds()) {
            KartenEditorDraufsicht(karte, blick.flach, remember { KartenReferenzEditorStatus() }, null, false,
                Modifier.fillMaxSize()) {}
            Canvas(Modifier.fillMaxSize().pointerInput(blick) {
                detectTransformGestures { mitte, pan, zoom, drehen -> blick.bewegen(karte.hexagon, size, mitte, pan, zoom, drehen) }
            }) {
                val p = blick.ebene(IntSize(size.width.toInt(), size.height.toInt())).projektion(karte.hexagon)
                for (f in felder) p.dreieck(f)?.let { feldZeichnen(it, Color.Yellow, Stroke(2.5f)) }
            }
        }
    }
}
