package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal fun Iterable<Map<Rohstoff,Int>>.summieren(): Map<Rohstoff,Int> {
    val summe = linkedMapOf<Rohstoff,Int>()
    for (posten in this) for ((ware,n) in posten) summe[ware] = summe.getOrDefault(ware,0)+n
    return summe
}

internal fun Map<Rohstoff,Int>.mehrAls(vergleich: Map<Rohstoff,Int>) =
    mapValues { (ware,n) -> n - vergleich.getOrDefault(ware,0) }.filterValues { it>0 }

/** Reparaturen bleiben im Bauplan bedienbar. Ihr Material steht nur bei den Ereignissen. */
internal class PlanBaukosten(k: Kapitelstand, ich: SpielerId) {
    val wiederaufbauten: Map<Int,Bau>
    val ereignisse: Map<Rohstoff,Int>
    val bauplaene: Map<Rohstoff,Int>

    init {
        val reich = k.reiche.getValue(ich)
        val ids = reich.zugbuch.filter { it.vorgang==Vorgang.REPARIEREN }.mapTo(mutableSetOf()) { it.id }
        // Auch nach einem Ausbau oder Abriss zählt die Stufe zum Zeitpunkt der Reparatur.
        val vorher = k.bauverlauf?.anfang ?: k
        wiederaufbauten = if (ids.isEmpty()) emptyMap() else vorher.bauten
            .filter { it.besitzer==ich && it.id in ids }.associateBy { it.id }
        ereignisse = wiederaufbauten.values.map { it.baukosten() }.summieren()
        bauplaene = reich.bauaufwand.mehrAls(ereignisse)
    }
}

internal val KapitelZugplan.bestandMitUeberschuessen: Map<Rohstoff,Int>
    get() = if (ueberschuesse.isEmpty()) bestand else (listOf(bestand)+ueberschuesse.values).summieren()

internal data class Zugsaldo(val soll: Map<Rohstoff,Int>, val haben: Map<Rohstoff,Int>, val geld: Geld)

internal fun KapitelZugplan.saldo(): Zugsaldo? {
    if (hinweis!=null) return null
    val ende = bestandMitUeberschuessen
    return Zugsaldo(anfang.mehrAls(ende),ende.mehrAls(anfang),geldsaldo)
}

/** Verbrauch je geplantem Lauf, Transport je Betrieb nur einmal. */
internal fun KapitelZugplan.betriebsverbrauch(betriebe: List<Bau>): Map<Rohstoff,Int> = buildList {
    for (b in betriebe) {
        rezepte[b.id].orEmpty().mapTo(this) { it.verbrauch }
        diesel[b.id]?.let { add(mapOf(Rohstoff.DIESEL to it)) }
    }
}.summieren()

@Composable
internal fun Planhinweis(text: String) {
    Planinhalt { Spieltext(text,color=MaterialTheme.colorScheme.error) }
}

@Composable
internal fun Planinhalt(modifier: Modifier = Modifier, inhalt: @Composable RowScope.()->Unit) {
    val scroll=rememberScrollState()
    val farbe=MaterialTheme.colorScheme.primary.copy(alpha=.55f)
    // Nur bei Überbreite eine Positionsmarke unter dem verschiebbaren Inhalt anzeigen.
    Row(modifier.drawWithContent {
        drawContent()
        if (scroll.maxValue>0) {
            val mass=size.width/(size.width+scroll.maxValue)
            val start=scroll.value*mass
            val y=size.height-1.dp.toPx()
            drawLine(farbe,Offset(start,y),Offset(start+size.width*mass,y),2.dp.toPx())
        }
    }.horizontalScroll(scroll).padding(vertical=3.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp),
        content=inhalt)
}

/** Nur der Inhalt scrollt. Auch bei langen Namen bleiben die Tasten am rechten Rand. */
@Composable
internal fun Planeintrag(modifier: Modifier = Modifier, aktionen: @Composable RowScope.()->Unit = {},
                         inhalt: @Composable RowScope.()->Unit) {
    Row(modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Planinhalt(Modifier.weight(1f),inhalt)
        aktionen()
    }
}

@Composable
internal fun Plantaste(titel: String, zeichen: Zeichen, kompakt: Boolean, modifier: Modifier=Modifier,
                       beiKlick: ()->Unit) {
    val farbe=if (zeichen==Zeichen.Abriss) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    if (kompakt) {
        OutlinedIconButton(beiKlick,modifier.semantics { contentDescription=titel },
            border=BorderStroke(1.dp,farbe),colors=IconButtonDefaults.outlinedIconButtonColors(contentColor=farbe)) {
            Symbol(zeichen)
        }
    } else Nebentaste(titel,modifier,zeichen,farbe,beiKlick)
}

@Composable
internal fun PlanWaren(mengen: Map<Rohstoff,Int>, abzug: Boolean=false, zahlfarbe: Color=LocalContentColor.current) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for ((art,n) in mengen) PlanWare(art,n,zahlfarbe,abzug)
    }
}

@Composable
private fun PlanWare(art: Rohstoff, n: Int, zahlfarbe: Color, abzug: Boolean=false) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Image(rememberSpielIcon(art.rohstoffIconPfad(),28.dp),art.titel(),Modifier.size(28.dp))
        Text((if (abzug) "−" else "") + n,color=zahlfarbe,style=MaterialTheme.typography.labelLarge)
    }
}

internal val sollFarbe: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface.luminance()<0.5f) Color(0xFFFFA79F) else Color(0xFFAF221D)

private val habenFarbe: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface.luminance()<0.5f) Color(0xFF85E5A8) else Color(0xFF10683A)

private val planeinzug=10.dp

@Composable
private fun Planspalten(soll: @Composable ()->Unit, haben: @Composable ()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) { soll() }
        VerticalDivider(Modifier.height(20.dp))
        Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) { haben() }
    }
}

@Composable
internal fun PlanSpaltenkopf() {
    Surface(Modifier.fillMaxWidth()) {
        Planraster(Modifier.padding(horizontal=planeinzug),spalten={
            Planspalten(
                soll={ Text("Soll",Modifier.semantics { heading() },color=sollFarbe,style=MaterialTheme.typography.labelLarge) },
                haben={ Text("Haben",Modifier.semantics { heading() },color=habenFarbe,style=MaterialTheme.typography.labelLarge) })
        })
    }
}

@Composable
private fun SollUndHaben(soll: Map<Rohstoff,Int>, haben: Map<Rohstoff,Int>,
                         geldSoll: String? = null, geldHaben: String? = null) {
    val hatSoll=soll.isNotEmpty() || geldSoll!=null
    val hatHaben=haben.isNotEmpty() || geldHaben!=null
    Planspalten(
        soll={ if (hatSoll || !hatHaben) Planspalte("Soll",soll,sollFarbe,geldSoll) },
        haben={ if (hatHaben || !hatSoll) Planspalte("Haben",haben,habenFarbe,geldHaben) })
}

@Composable
private fun Planspalte(titel: String, waren: Map<Rohstoff,Int>, farbe: Color, geld: String?) {
    FlowRow(Modifier.fillMaxWidth().testTag("plan-$titel").semantics { contentDescription=titel },
        itemVerticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(4.dp,Alignment.End)) {
        if (waren.isEmpty() && geld==null) Text("–",style=MaterialTheme.typography.labelLarge)
        for ((art,n) in waren) PlanWare(art,n,farbe)
        if (geld!=null) Text(geld,color=farbe,style=MaterialTheme.typography.labelLarge,textAlign=TextAlign.End)
    }
}

/** Dieselben Spaltenkanten für Überschrift, Gruppen, Betriebsdetails und Saldo. */
@Composable
private fun Planraster(modifier: Modifier=Modifier, offen: Boolean?=null, spalten: (@Composable ()->Unit)?,
                       titel: (@Composable RowScope.()->Unit)?=null) {
    val zeile=if (titel==null) modifier else modifier.padding(horizontal=planeinzug).heightIn(min=48.dp)
    Row(zeile.fillMaxWidth().padding(vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val skala=LocalDensity.current.fontScale
            if (spalten==null || maxWidth < 400.dp * skala) {
                Column {
                    if (titel!=null) Planinhalt(inhalt=titel)
                    spalten?.invoke()
                }
            } else {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    val platz=Modifier.width(172.dp * skala)
                    if (titel==null) Spacer(platz) else Planinhalt(platz,titel)
                    spalten()
                }
            }
        }
        Box(Modifier.width(16.dp),contentAlignment=Alignment.Center) {
            if (offen!=null) Text(if (offen) "▴" else "▾")
        }
    }
}

@Composable
internal fun Betriebssummen(soll: Map<Rohstoff,Int>, haben: Map<Rohstoff,Int>) {
    Planraster(spalten={ SollUndHaben(soll,haben) })
}

@Composable
internal fun Saldozeile(saldo: Zugsaldo?, standard: Standard) {
    OutlinedCard(Modifier.fillMaxWidth().testTag("plan-Saldo"),border=BorderStroke(1.dp,Gold)) {
        Planraster(spalten=if (saldo==null) null else ({
            SollUndHaben(saldo.soll,saldo.haben,
                geldSoll=if (saldo.geld<Geld.NULL) (-saldo.geld).anzeige(standard) else null,
                geldHaben=if (saldo.geld>Geld.NULL) saldo.geld.anzeige(standard) else null)
        })) {
            Symbol(Zeichen.Finanzen,24.dp)
            Text("Saldo",Modifier.semantics { heading() },style=MaterialTheme.typography.titleMedium)
            if (saldo==null) Text("Abrechnung noch nicht möglich.",style=MaterialTheme.typography.bodySmall)
        }
    }
}

internal val Bau.planbild: Int?
    get() = typ.planbild(modern && !primitiveBank)

internal fun BauteilTyp.planbild(modern: Boolean): Int? =
    if (modern) bauteilIconPfadOderNull() else when (this) {
        BauteilTyp.BAHNHOF -> R.drawable.katalog_marktplatz
        BauteilTyp.GROSSBAHNHOF -> R.drawable.katalog_grossmarktplatz
        BauteilTyp.HAFEN -> R.drawable.katalog_steg
        BauteilTyp.GESCHAEFTSBANK -> R.drawable.katalog_bank
        BauteilTyp.LAGER -> R.drawable.katalog_lagerhuette
        BauteilTyp.LEHMINE, BauteilTyp.KOHLEMINE, BauteilTyp.EISENMINE, BauteilTyp.GOLDMINE -> R.drawable.katalog_grube
        else -> bauteilIconPfadOderNull()
    }

@Composable
internal fun Bau.PlanBild(groesse: androidx.compose.ui.unit.Dp = 40.dp, modifier: Modifier = Modifier) {
    planbild?.let { Image(rememberSpielIcon(it,groesse),null,modifier.size(groesse)) }
}

/** Mehrere betroffene Gebäude gehören zu einem Ereignis und öffnen dieselbe Meldung. */
@Composable
internal fun Planereignis(
    kennung: String, titel: String, bauten: List<Bau>, oeffnen: ()->Unit,
    symbol: Zeichen = Zeichen.Buch, bezahlt: (Bau)->Bau? = { null },
    aktionen: @Composable RowScope.(Bau)->Unit = {},
) {
    Column(Modifier.fillMaxWidth().testTag(kennung).clickable(role=androidx.compose.ui.semantics.Role.Button,
        onClick=oeffnen)) {
        repeat(maxOf(1,bauten.size)) { i ->
            val bau=bauten.getOrNull(i)
            val reparatur=bau?.let(bezahlt)
            Planeintrag(aktionen={
                if (bau!=null && reparatur==null) aktionen(bau)
                Symbol(Zeichen.Weiter,18.dp)
            }) {
                if (bau!=null) bau.PlanBild(modifier=Modifier.testTag("$kennung-bild-${bau.id}"))
                else Box(Modifier.size(40.dp),contentAlignment=Alignment.Center) { Symbol(symbol,24.dp) }
                if (i==0) Text(titel,style=MaterialTheme.typography.titleSmall)
                if (bau!=null) Text(bau.titel(),style=MaterialTheme.typography.bodyMedium)
                if (reparatur!=null) Box(Modifier.testTag("ereigniskosten-${reparatur.id}")) {
                    PlanWaren(reparatur.baukosten(),zahlfarbe=sollFarbe)
                }
            }
        }
    }
}

@Composable
internal fun PlanZeile(titel: String, symbol: Zeichen, soll: Map<Rohstoff,Int>, anzahl: Int,
                       warnung: Boolean=false, haben: Map<Rohstoff,Int> = emptyMap(),
                       geldSoll: String?=null, geldHaben: String?=null,
                       detailsBeiNull: Boolean=false, vorschau: (@Composable ()->Unit)?=null, kurztext: String?=null,
                       details: @Composable ColumnScope.(kompakt: Boolean)->Unit) {
    var offen by rememberSaveable { mutableStateOf(false) }
    val belegt=soll.isNotEmpty() || haben.isNotEmpty() || geldSoll!=null || geldHaben!=null
    ElevatedCard(modifier=Modifier.fillMaxWidth()) {
        Planraster(Modifier.testTag("plan-$titel").clickable { offen=!offen },offen,
            spalten=if (!belegt) null else ({ SollUndHaben(soll,haben,geldSoll,geldHaben) })) {
            Symbol(symbol,24.dp)
            Text("$titel ($anzahl)",style=MaterialTheme.typography.titleMedium,
                color=if (warnung) MaterialTheme.colorScheme.error else LocalContentColor.current)
            if (!offen && kurztext!=null) Text(kurztext,style=MaterialTheme.typography.titleSmall)
            else vorschau?.invoke()
        }
        if (offen && (anzahl>0 || detailsBeiNull)) {
            HorizontalDivider()
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=planeinzug,vertical=4.dp)) {
                val kompakt=maxWidth < 460.dp * LocalDensity.current.fontScale
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { details(kompakt) }
            }
        }
    }
}

internal fun Modifier.kartensprung(ziel: KartenOrt?, zeigen: (KartenOrt)->Unit): Modifier =
    if (ziel==null) this else clickable(onClickLabel="Auf der Karte zeigen") { zeigen(ziel) }

@Composable
internal fun PlanStandort(ort: Bau, kosten: Standortkosten, k: Kapitelstand, plan: KapitelZugplan,
                          zeigen: (KartenOrt)->Unit) {
    var offen by rememberSaveable(ort.id) { mutableStateOf(false) }
    Planeintrag(Modifier.testTag("standort-${ort.id}").kartensprung(ort.kartenziel(),zeigen),
        aktionen={ Symbol(Zeichen.Karte,18.dp) }) {
        ort.PlanBild()
        Text(ort.titel(),style=MaterialTheme.typography.titleSmall)
        if (kosten.bedarf.isNotEmpty()) PlanWaren(kosten.bedarf,zahlfarbe=sollFarbe)
        if (ort.imBau) Text("Im Bau · Versorgung ab nächster Runde",style=MaterialTheme.typography.bodySmall)
        else if (plan.versorgung[ort.id]==false) {
            Text("Unversorgt",color=MaterialTheme.colorScheme.error)
            if (k.standard==Standard.ROHSTOFF && k.netz(ort).size==1 && k.von(ort.besitzer).any { it.ecke!=null && it.id!=ort.id && !it.imBau })
                Text("Keine Verbindung zu einem anderen Standort. Prüfe die Kutschenfahrten.",
                    style=MaterialTheme.typography.bodySmall)
        } else if (ort.id in plan.eigenversorgung) Text("Versorgt durch Eigenproduktion",style=MaterialTheme.typography.bodySmall)
    }
    if (ort.imBau) return
    if (kosten.handelsrabatt.isNotEmpty()) Planeintrag(Modifier.testTag("handelsrabatt-${ort.id}")) {
        Symbol(Zeichen.Handel,18.dp)
        Text("Durch Handelslinie gespart",style=MaterialTheme.typography.labelLarge)
        PlanWaren(kosten.handelsrabatt)
    }
    val anzahl = kosten.gebaeude
    val stufe = kosten.naechsteStufe
    Planeintrag(Modifier.testTag("betreuung-${ort.id}").semantics {
        stateDescription=if (offen) "Ausgeklappt" else "Eingeklappt"
    }.clickable(enabled=anzahl>0) { offen=!offen },
        aktionen={ if (anzahl>0) Text(if (offen) "▴" else "▾") }) {
        Text("$anzahl Gebäude betreut",style=MaterialTheme.typography.labelLarge)
        if (stufe!=null) {
            val ware = if (kosten.naechsteWare==Rohstoff.BRETTER) "Brett" else "Ziegel"
            Spieltext("Ab $stufe zusätzlich 1 $ware",style=MaterialTheme.typography.bodySmall)
        }
    }
    if (offen) for (id in kosten.betreut) {
        val b = k.bau(id)
        Planeintrag(Modifier.testTag("betreut-$id").kartensprung(b.kartenziel(),zeigen).padding(start=12.dp),
            aktionen={ Symbol(Zeichen.Karte,18.dp) }) {
            b.PlanBild()
            Text(b.titel(),style=MaterialTheme.typography.bodyMedium)
            if (b.pausiert) Text("Pausiert",style=MaterialTheme.typography.labelSmall)
        }
    }
}

internal fun Versorgungsluecke.reichweite(runde: Int): String = when (runden) {
    0 -> "Der Vorrat reicht für die nächste Runde (${runde+1}) nicht aus."
    1 -> "Der Vorrat reicht noch 1 Runde. Ab Runde ${runde+2} fehlt ${ware.titel()}."
    else -> "Der Vorrat reicht noch $runden Runden. Ab Runde ${runde+1+runden} fehlt ${ware.titel()}."
}

@Composable
internal fun FixkostenWarnung(plan: KapitelZugplan, k: Kapitelstand, runde: Int,
                             weiter: ()->Unit, beenden: ()->Unit) {
    AlertDialog(onDismissRequest=weiter,modifier=Modifier.testTag("fixkosten-warnung"),
        title={ Text("Erträge decken die Fixkosten nicht") },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                for (l in plan.engpaesse.sortedBy { it.runden }) {
                    HorizontalDivider()
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Image(rememberSpielIcon(l.ware.rohstoffIconPfad(),32.dp),null,Modifier.size(32.dp))
                        Text(l.ware.titel(),style=MaterialTheme.typography.titleMedium)
                    }
                    Spieltext(l.standorte.joinToString { k.bau(it).titel() },style=MaterialTheme.typography.bodySmall)
                    Text("Je Runde ${l.kosten} Bedarf · ${l.ertrag} Nettoertrag")
                    Text("Lager nach diesem Zug · ${l.lager}")
                    if (l.standorte.any { plan.versorgung[it]==false }) Text("Die Versorgung fällt bereits in diesem Zug aus.")
                    Spieltext(l.reichweite(runde),style=MaterialTheme.typography.titleSmall)
                }
                Text("Prognose bei gleichbleibendem Verbrauch und Ertrag.",style=MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton={ Nebentaste("Weiterplanen",beiKlick=weiter) },
        confirmButton={ Button(beenden) { Text("Trotzdem beenden") } })
}
