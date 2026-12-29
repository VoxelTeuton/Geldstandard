package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.Laufgrenze
import de.teutonstudio.zentralbank.fachlogik.planung.Bereichsauftrag
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogZiel
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.bauteilIconPfadOderNull
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rememberSpielIcon
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rohstoffIconPfad
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import kotlin.math.roundToInt
import de.teutonstudio.zentralbank.spielui.planName
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

internal val LocalAutomatik = compositionLocalOf<((Bereichsauftrag) -> Unit)?> { null }
internal val LocalVerarbeitung = compositionLocalOf<List<Laufgrenze>?> { null }
internal val LocalEmpfehlungen = compositionLocalOf<List<KartenOrt.Ecke>> { emptyList() }

internal data class GebaeudeAnker(val mitte: Offset, val radius: Float)
internal data class Truppenschild(val ort: KartenOrt, val typ: SpielObjektTyp, val besitzer: String)

internal fun SpielObjektTyp.truppenschild(ort: KartenOrt?, namen: Map<String,String>): Truppenschild? {
    if (truppenanzahl==0 || ort==null) return null
    val id = spieler.singleOrNull() ?: return null
    return Truppenschild(ort, this, namen[id] ?: id)
}

internal fun Laufgrenze.rest() = (maximum - benutzt).coerceAtLeast(0)

/** Ein Rezept entspricht genau einer Schaltfläche, auch bei mehreren Zutaten. */
@Composable
private fun LaufAnzeige(grenze: Laufgrenze, aktionen: List<SpielAktion.VerarbeitungAusfuehren>,
    ausfuehren: (SpielAktion) -> Unit) {
    val rest = grenze.rest()
    val umstellen = LocalAutomatik.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        val einzelnesRezept = grenze.typ.rezepte.singleOrNull()
        val lauf = aktionen.firstOrNull { einzelnesRezept != null && it.zutat == einzelnesRezept.zutat && it.laeufe == 1 }
        // Bei genau einem Rezept ist auch die Restzahl ein eindeutiges Klickziel.
        val zahl = if (lauf == null || rest == 0) Modifier else Modifier.clickable { ausfuehren(lauf) }
        Box(zahl.fillMaxHeight().weight(1f).alpha(if (rest == 0) .6f else 1f), contentAlignment = Alignment.Center) {
            Text("${rest}×", style = MaterialTheme.typography.titleMedium, color = Gold, maxLines = 1)
        }
        for (rezept in grenze.typ.rezepte) {
            val aktion = aktionen.firstOrNull { it.zutat == rezept.zutat && it.laeufe == 1 }
            val aktiv = rest > 0 && aktion != null
            val verbrauch = rezept.verbrauch.entries.joinToString(" und ") { "${it.value} ${it.key.kartenName()}" }
            Row(Modifier.height(48.dp).widthIn(min = 48.dp)
                .testTag("rezept:${grenze.feld}:${rezept.zutat ?: grenze.typ}")
                .semantics { contentDescription = "$verbrauch verarbeiten, $rest Läufe übrig" }
                .clickable(enabled = aktiv) { aktion?.let(ausfuehren) }
                .background(Elfenbein.copy(alpha = if (aktiv) .13f else .04f)),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                rezept.verbrauch.entries.forEachIndexed { index, (ware, n) ->
                    if (index != 0) Text("+")
                    if (n > 1) Text("$n", style = MaterialTheme.typography.labelSmall)
                    Image(rememberSpielIcon(ware.rohstoffIconPfad(), 32.dp), null, Modifier.size(32.dp))
                }
            }
            if (grenze.typ.rezepte.size > 1 && rezept != grenze.typ.rezepte.last()) {
                VerticalDivider(Modifier.height(34.dp), color = Gold)
            }
        }
        if (umstellen != null) {
            Box(Modifier.size(50.dp).testTag("automatik:${grenze.feld}")
                .semantics { contentDescription = "Automatisch verarbeiten" }
                .toggleable(grenze.automatik, role = Role.Switch) { aktiv ->
                    val art = if (aktiv) Bereichsauftrag.Art.AUTOMATIK_AN else Bereichsauftrag.Art.AUTOMATIK_AUS
                    umstellen(Bereichsauftrag(art, betrieb = AutomatikBetrieb(grenze.feld, grenze.typ)))
                }.background(if (grenze.automatik) Gold else Tannengruen),
                contentAlignment = Alignment.Center) {
                Text("Auto", color = if (grenze.automatik) Tannengruen else Elfenbein,
                    style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** Erst oberhalb, dann seitlich versetzt platzieren. Die Linie hält die Zuordnung beim Zoomen sichtbar. */
internal fun anzeigeRechteck(anker: GebaeudeAnker, raum: Rect, groesse: Size, abstand: Float,
    belegt: List<Rect>): Rect {
    val breite = groesse.width
    val hoehe = groesse.height
    val oben = anker.mitte.y - anker.radius - hoehe - abstand
    val unten = anker.mitte.y + anker.radius + abstand
    fun rect(x: Float, y: Float) = Rect(Offset(
        (x - breite / 2).coerceIn(raum.left, maxOf(raum.left, raum.right - breite)),
        y.coerceIn(raum.top, maxOf(raum.top, raum.bottom - hoehe))), groesse)
    val x = anker.mitte.x
    val y = if (oben >= raum.top) oben else unten
    val kandidaten = listOf(rect(x, y), rect(x, if (y == oben) unten else oben),
        rect(x - breite - abstand, y), rect(x + breite + abstand, y),
        rect(x, y - hoehe - abstand), rect(x, unten + hoehe + abstand))
    fun frei(r: Rect) = !r.contains(anker.mitte) && belegt.none { it.overlaps(r) }
    kandidaten.firstOrNull(::frei)?.let { return it }
    // Bei dicht bebauten Orten außerhalb der bevorzugten Plätze weitersuchen.
    val schrittX = breite + abstand
    val schrittY = hoehe + abstand
    val spalten = (raum.width / schrittX).toInt() + 1
    val zeilen = (raum.height / schrittY).toInt() + 1
    for (ring in 1..maxOf(spalten, zeilen)) {
        for (dy in -minOf(ring, zeilen)..minOf(ring, zeilen)) {
            for (dx in -minOf(ring, spalten)..minOf(ring, spalten)) {
                if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != ring) continue
                val r = rect(x + dx * schrittX, y + dy * schrittY)
                if (frei(r)) return r
            }
        }
    }
    return kandidaten.first()
}

@Composable
internal fun GebaeudeAnzeigen(
    anker: State<Map<KartenOrt, GebaeudeAnker>>, freiraum: PaddingValues,
    grenzen: Map<KartenOrt, Laufgrenze>, karten: Map<KartenOrt, WeltkartenInhalt>,
    namen: Map<KartenOrt.Ecke, Pair<String, Color>>,
    aktionen: List<SpielAktion>, ausfuehren: (SpielAktion) -> Unit,
    beiKarte: (KartenOrt) -> Boolean, katalog: (KatalogZiel) -> Unit,
    modifier: Modifier,
    filter: GebaeudeFilter = remember { GebaeudeFilter() },
    filterKarten: Map<KartenOrt, WeltkartenInhalt> = emptyMap(),
    truppen: List<Truppenschild> = emptyList(),
) {
    val verarbeitung = remember { GebaeudeFilter() }
    val aktiv = if (grenzen.isEmpty()) filter else verarbeitung
    val arten = remember(grenzen, filterKarten) {
        if (grenzen.isEmpty()) filterKarten.mapNotNull { (ort, karte) ->
            val eintrag = karte.katalog?.eintrag ?: return@mapNotNull null
            val symbol = eintrag.symbol ?: return@mapNotNull null
            ort to AnzeigeArt(eintrag.id, eintrag.titel, symbol)
        }.toMap() else grenzen.mapValues { (_, grenze) ->
            val typ = grenze.typ
            AnzeigeArt(typ.name, typ.planName(), requireNotNull(typ.bauteilIconPfadOderNull()))
        }
    }
    val laeufe = remember(aktionen) { aktionen.filterIsInstance<SpielAktion.VerarbeitungAusfuehren>().groupBy { it.feld } }
    var details by remember { mutableStateOf<KartenOrt?>(null) }
    val dichte = LocalDensity.current
    BoxWithConstraints(modifier) {
        val raum = with(dichte) { Rect(4.dp.toPx(), freiraum.calculateTopPadding().toPx() + 4.dp.toPx(),
            constraints.maxWidth - 4.dp.toPx(), constraints.maxHeight - freiraum.calculateBottomPadding().toPx() - 4.dp.toPx()) }
        val belegt = mutableListOf<Rect>()
        val linien = mutableListOf<Pair<Offset, Offset>>()
        val ecken = mutableListOf<Offset>()
        Canvas(Modifier.matchParentSize()) {
            for ((von, nach) in linien) {
                drawLine(Tannengruen, von, nach, 3.dp.toPx())
                drawLine(Gold, von, nach, 1.dp.toPx())
            }
            for (p in ecken) {
                drawCircle(Tannengruen, 6.dp.toPx(), p)
                drawCircle(Gold, 4.dp.toPx(), p)
            }
        }
        for ((ort, beschriftung) in namen) {
            val punkt = anker.value[ort] ?: continue
            if (!raum.contains(punkt.mitte)) continue
            val (name, farbe) = beschriftung
            val r = with(dichte) { anzeigeRechteck(punkt, raum, Size(144.dp.toPx(), 28.dp.toPx()), 4.dp.toPx(), belegt) }
            belegt += r
            val pos = IntOffset(r.left.roundToInt(), r.top.roundToInt())
            Box(Modifier.offset { pos }.width(144.dp), contentAlignment = Alignment.Center) {
                Row(Modifier.background(Tannengruen, RoundedCornerShape(8.dp))
                    .border(1.dp, farbe, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(farbe, RoundedCornerShape(3.dp)))
                    Text(name, Modifier.padding(start = 5.dp), color = Elfenbein, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        for ((ort, typ, besitzer) in truppen) {
            val punkt = anker.value[ort] ?: continue
            if (!raum.contains(punkt.mitte)) continue
            val zahl = typ.truppenanzahl.toString()
            val breite = (24 + 7 * (zahl.length - 1)).dp
            val r = with(dichte) { anzeigeRechteck(punkt, raum, Size(breite.toPx(), 22.dp.toPx()), 3.dp.toPx(), belegt) }
            belegt += r
            linien += punkt.mitte to r.center
            val pos = IntOffset(r.left.roundToInt(), r.top.roundToInt())
            val form = RoundedCornerShape(50)
            val kontrast = if (typ.farbe.luminance() > .18f) Color.Black else Color.White
            Box(Modifier.offset { pos }.size(breite, 22.dp).background(typ.farbe, form)
                .border(1.dp, kontrast, form).semantics { contentDescription = "$besitzer · $zahl × ${typ.name}" },
                contentAlignment = Alignment.Center) {
                Text(zahl, color = kontrast, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        val punkte = LocalEmpfehlungen.current.mapNotNull { anker.value[it] }.filter { raum.contains(it.mitte) }
        val sperren = punkte.map { Rect(it.mitte,with(dichte) { 7.dp.toPx() }) }
        for (punkt in punkte) {
            ecken += punkt.mitte
            val r = with(dichte) { anzeigeRechteck(punkt, raum, Size(112.dp.toPx(), 44.dp.toPx()), 6.dp.toPx(), belegt+sperren) }
            if (belegt.any { it.overlaps(r) } || sperren.any { it.overlaps(r) }) continue
            linien += punkt.mitte to r.center
            belegt += r
            Box(Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }.size(112.dp,44.dp)
                .background(Tannengruen,RoundedCornerShape(8.dp)).border(1.dp,Gold,RoundedCornerShape(8.dp)),
                contentAlignment=Alignment.Center) {
                Text("Standort\nEmpfehlung",color=Elfenbein,style=MaterialTheme.typography.labelLarge,
                    textAlign=androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        if (arten.isNotEmpty()) {
            AnzeigenLegende(arten, aktiv, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).zIndex(1f))
        }
        for ((ort, punkt) in anker.value) {
            if (!raum.contains(punkt.mitte)) continue
            val grenze = grenzen[ort]
            if (grenze != null && grenze.typ.name in verarbeitung.verborgen) continue
            val karte = karten[ort]
            if (grenze == null && karte == null) continue
            val breite = if (grenze == null) 182.dp else
                (if (grenze.typ.rezepte.size > 1) 146.dp else if (grenze.typ.verbrauch.size > 1) 124.dp else 94.dp) +
                    (if (LocalAutomatik.current == null) 0.dp else 50.dp)
            val hoehe = if (grenze == null && karte?.bank != null) 64.dp else 50.dp
            val r = with(dichte) { anzeigeRechteck(punkt, raum, Size(breite.toPx(), hoehe.toPx()), 6.dp.toPx(), belegt) }
            belegt += r
            linien += punkt.mitte to r.center
            key(ort) {
                Surface(Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }.size(breite, hoehe),
                    shape = RoundedCornerShape(10.dp), color = Tannengruen, contentColor = Elfenbein,
                    border = BorderStroke(1.dp, Gold), shadowElevation = 3.dp) {
                    if (grenze != null) {
                        LaufAnzeige(grenze, laeufe[grenze.feld].orEmpty(), ausfuehren)
                    } else if (karte != null) {
                        GebaeudeSchild(ort, karte, katalog) {
                            val geoeffnet = beiKarte(ort)
                            if (!geoeffnet || (karte.bank == null && !karte.abrechnung && karte.abschnitte.isNotEmpty())) {
                                details = ort
                            }
                        }
                    }
                }
            }
        }
    }
    details?.let { ort ->
        val inhalt = karten[ort] ?: return@let
        val context = LocalContext.current
        val bild = remember(inhalt, context) { inhalt.zeichneWeltkarte(context).asImageBitmap() }
        SpielHinweis(onDismissRequest = { details = null }, text = {
            Image(bild, inhalt.titel, Modifier.fillMaxWidth().aspectRatio(bild.width.toFloat() / bild.height))
        }, confirmButton = { TextButton(onClick = { details = null }) { Text("Schließen") } },
            dismissButton = { inhalt.katalog?.let { ziel ->
                TextButton(onClick = { details = null; katalog(ziel) }) { Text("Katalog") }
            } })
    }
}

/** Ein Gebäudetipp gilt nur für diesen Ort. Die nächste Typauswahl gilt wieder für alle Standorte. */
internal class GebaeudeFilter {
    var verborgen by mutableStateOf(setOf(BauteilTyp.GESCHAEFTSBANK.name))
        private set
    var einzeln by mutableStateOf<Map<KartenOrt, Boolean>>(emptyMap())
        private set

    fun zeigt(ort: KartenOrt, art: String?): Boolean = einzeln[ort] ?: (art !in verborgen)

    fun umschalten(ort: KartenOrt, sichtbar: Boolean) {
        einzeln = einzeln + (ort to !sichtbar)
    }

    fun umschalten(art: String, orte: Set<KartenOrt>) {
        verborgen = if (art in verborgen) verborgen - art else verborgen + art
        einzeln = einzeln - orte
    }
}

private data class AnzeigeArt(val id: String, val titel: String, val symbol: Int)

@Composable
private fun AnzeigenLegende(arten: Map<KartenOrt, AnzeigeArt>, filter: GebaeudeFilter, modifier: Modifier) {
    val gruppen = remember(arten) { arten.values.distinct().sortedBy { it.titel } }
    var offen by remember(filter) { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(onClick = { offen = true }, modifier = Modifier.testTag("anzeigen-filter")) {
            Text("Anzeigen · ${gruppen.count { it.id !in filter.verborgen }}/${gruppen.size}")
        }
        SpielAuswahlmenue(expanded = offen, onDismissRequest = { offen = false }) {
            for (art in gruppen) DropdownMenuItem(
                text = { Text(art.titel) },
                leadingIcon = {
                    Image(rememberSpielIcon(art.symbol, 32.dp), null,
                        Modifier.size(32.dp).testTag("anzeigen-symbol:${art.id}"))
                },
                trailingIcon = { Checkbox(art.id !in filter.verborgen, onCheckedChange = null) },
                onClick = { filter.umschalten(art.id, arten.filterValues { it == art }.keys) },
            )
        }
    }
}

@Composable
private fun GebaeudeSchild(ort: KartenOrt, karte: WeltkartenInhalt, katalog: (KatalogZiel) -> Unit, oeffnen: () -> Unit) {
    val bank = karte.bank
    val beschreibung = remember(karte) { karte.beschreibung() }
    Row(Modifier.fillMaxSize().testTag("karteninfo:$ort"), verticalAlignment = Alignment.CenterVertically) {
        karte.katalog?.let { ziel ->
            Box(Modifier.size(48.dp).testTag("weltkarte-katalog")
                .clickable(role = Role.Button, onClickLabel = "Katalog öffnen") { katalog(ziel) }
                .semantics { contentDescription = "Katalog: ${karte.titel}" }, contentAlignment = Alignment.Center) {
                ziel.eintrag.symbol?.let { Image(rememberSpielIcon(it, 36.dp), null, Modifier.size(36.dp)) }
                    ?: Text("›", color = Gold)
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().testTag(if (bank == null) "weltkarte" else "bank-anleihen")
            .clickable(role = Role.Button, onClick = oeffnen)
            .semantics { contentDescription = beschreibung }
            .padding(horizontal = 4.dp), verticalArrangement = Arrangement.Center) {
            Text(karte.titel, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (bank != null) {
                Text(bank.anleihenText(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text("Zinsen · ${bank.rundenzinsen.zuMarkString()}", color = Gold, style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (karte.abschnitte.isNotEmpty()) {
                MengenZeile(karte)
            } else if (karte.status.isNotBlank()) {
                Text(karte.status, color = Gold, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MengenZeile(karte: WeltkartenInhalt) {
    val mengen = remember(karte) {
        karte.abschnitte.flatMap { abschnitt ->
            val zeichen = when (abschnitt.titel) {
                "Ertrag" -> "+"
                "Verbrauch" -> "−"
                else -> ""
            }
            abschnitt.zeilen.flatten().map { (art, anzahl) -> art to "$zeichen$anzahl" }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((art, zahl) in mengen.take(3)) {
            Text(zahl, color = Gold, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Image(rememberSpielIcon(art.rohstoffIconPfad(), 18.dp), null, Modifier.size(18.dp))
        }
        if (mengen.size > 3) Text("…")
    }
}

private fun GeschaeftsbankBestand.anleihenText() = if (anleihen == 1) "1 Anleihe" else "$anleihen Anleihen"

private fun WeltkartenInhalt.beschreibung(): String = buildList {
    add(titel)
    if (bank != null) {
        add(bank.anleihenText())
        add("Rundenzinsen: ${bank.rundenzinsen.zuMarkString()}")
    } else {
        wirtschaft?.status?.let(::add)
        wirtschaft?.bezugszeit?.let(::add)
        wirtschaft?.plus?.mengenBeschreibung("Ertrag · ")?.let(::add)
        wirtschaft?.minus?.mengenBeschreibung("Verbrauch · ")?.let(::add)
        kosten.mengenBeschreibung("Rohstoffkosten: ", faktor = " × ")?.let(::add)
    }
}.joinToString("\n")

private fun Map<Rohstoff, Int>.mengenBeschreibung(prefix: String, faktor: String = " "): String? =
    entries.filter { it.value > 0 }.takeIf { it.isNotEmpty() }?.joinToString(prefix = prefix) {
        "${it.value}$faktor${it.key.kartenName()}"
    }
