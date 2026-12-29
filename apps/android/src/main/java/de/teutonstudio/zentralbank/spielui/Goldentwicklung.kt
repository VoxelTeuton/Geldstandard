package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.kapitelfarbe
import kotlin.math.*

private enum class Goldansicht(val titel: String) {
    BESTAND("Bestand"), ERTRAG("Ertrag"), GESAMT("Gesamt"), BUCHUNGEN("Buchungen")
}

private fun Long.mitVorzeichen()=if (this>0) "+$this" else toString()

internal fun Goldrunde.summe()=Goldwerte(spieler.values.sumOf { it.bestand },spieler.values.sumOf { it.ertrag },
    spieler.values.sumOf { it.importiert },spieler.values.sumOf { it.exportiert })

/** Nur offene Züge bekommen einen Prognosepunkt. Die Tabelle bleibt bei den Buchungen. */
internal fun Goldrunde.ertragsprognose(ausstehend: Map<SpielerId,Long>): Map<SpielerId,Long> =
    ausstehend.filterKeys { it in spieler }.mapValues { (id,kg) -> spieler.getValue(id).ertrag+kg }

internal fun Goldrunde.gesamtertragsprognose(prognose: Map<SpielerId,Long>): Long? =
    if (prognose.isEmpty()) null else spieler.entries.sumOf { (id,w) -> prognose[id] ?: w.ertrag }

private data class Goldlinie(val farbe: Color, val werte: List<Long?>, val prognoseAb: Int=werte.size, val betont: Boolean=true)

internal fun List<Goldrunde>.rundennummer(i: Int) =
    (getOrNull(i)?.runde ?: (last().runde + i - lastIndex)) + 1

private fun DrawScope.prognosestil() = Stroke(width=2.6.dp.toPx(),join=StrokeJoin.Round,
    pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),3.dp.toPx())))

private fun DrawScope.prognosepunkt(bis: Offset, farbe: Color, papier: Color) {
    drawCircle(papier,4.5.dp.toPx(),bis)
    drawCircle(farbe,4.5.dp.toPx(),bis,style=Stroke(2.dp.toPx()))
}

@Composable
private fun Goldgraph(runden: List<Goldrunde>, auswahl: Int, titel: String, linien: List<Goldlinie>,
                      logarithmisch: Boolean=false, waehlen: (Int)->Unit) {
    val skala=remember(linien,logarithmisch) {
        val maximum=linien.maxOfOrNull { l -> l.werte.filterNotNull().maxOrNull() ?: 0L }
        Goldskala(maximum ?: 0L,logarithmisch)
    }
    val beschriftung=rememberTextMeasurer()
    val stil=MaterialTheme.typography.labelMedium.copy(color=MaterialTheme.colorScheme.onSurfaceVariant)
    val linie=MaterialTheme.colorScheme.outlineVariant
    val markierung=MaterialTheme.colorScheme.primary
    val papier=MaterialTheme.colorScheme.surface
    val etiketten=skala.marken.map { beschriftung.measure(if (logarithmisch) it.goldmenge() else it.toString(),stil) }
    val links=etiketten.maxOf { it.size.width }.toFloat()
    val n=linien.firstOrNull()?.werte?.lastIndex ?: runden.lastIndex
    Canvas(Modifier.fillMaxWidth().height(if (logarithmisch) 260.dp else 192.dp).testTag("goldgraph").semantics {
        contentDescription=titel
        stateDescription="Runde ${runden.rundennummer(auswahl)}" + if (auswahl>runden.lastIndex) " · Prognose" else ""
    }.pointerInput(n,links) {
        detectTapGestures { ort ->
            val start=links+12.dp.toPx()
            val breite=(size.width-start-18.dp.toPx()).coerceAtLeast(1f)
            waehlen(((ort.x-start)*n/breite).roundToInt().coerceIn(0,n))
        }
    }) {
        val x0=links+12.dp.toPx()
        val x1=size.width-18.dp.toPx()
        val oben=11.dp.toPx()
        val unten=size.height-26.dp.toPx()
        fun x(i:Int)=if (n==0) (x0+x1)/2 else x0+(x1-x0)*i/n
        fun y(kg:Long)=unten-(unten-oben)*skala.hoehe(kg)
        if (n>runden.lastIndex) {
            val heute=x(runden.lastIndex)
            drawRect(markierung.copy(alpha=.055f),Offset(heute,oben),androidx.compose.ui.geometry.Size(x1-heute,unten-oben))
            drawLine(markierung.copy(alpha=.5f),Offset(heute,oben),Offset(heute,unten),1.dp.toPx())
        }
        for ((i,kg) in skala.marken.withIndex()) {
            val h=y(kg)
            val text=etiketten[i]
            drawText(text,topLeft=Offset(links-text.size.width,h-text.size.height/2f))
            drawLine(linie,Offset(x0,h),Offset(x1,h),if (i==0) 1.4.dp.toPx() else .7.dp.toPx())
        }
        val platz=((x1-x0)/66.dp.toPx()).toInt().coerceAtLeast(1)
        val abstand=ceil(n.toDouble()/platz).toInt().coerceAtLeast(1)
        val marken=(0..n step abstand).filter { n-it>=abstand }+n
        for (index in marken) {
            val text=beschriftung.measure(runden.rundennummer(index).toString(),stil)
            drawText(text,topLeft=Offset((x(index)-text.size.width/2f).coerceIn(0f,(size.width-text.size.width).coerceAtLeast(0f)),unten+6.dp.toPx()))
        }
        drawLine(markierung,Offset(x(auswahl),oben),Offset(x(auswahl),unten),1.dp.toPx(),
            pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),3.dp.toPx())))
        for ((farbe,werte,prognoseAb,betont) in linien) {
            fun verlauf(bereich: IntRange, stil: Stroke) {
                val pfad=Path()
                var verbunden=false
                for (i in bereich) {
                    val kg=werte[i]
                    if (kg==null) { verbunden=false; continue }
                    if (verbunden) pfad.lineTo(x(i),y(kg)) else pfad.moveTo(x(i),y(kg))
                    verbunden=true
                }
                drawPath(pfad,farbe,style=stil)
            }
            verlauf(0 until prognoseAb,Stroke(width=if (betont) 2.6.dp.toPx() else 1.4.dp.toPx(),
                cap=StrokeCap.Round,join=StrokeJoin.Round))
            if (prognoseAb<=n) {
                verlauf(maxOf(0,prognoseAb-1)..n,prognosestil())
                werte[n]?.let { prognosepunkt(Offset(x(n),y(it)),farbe,papier) }
            }
            val aktuell=werte[auswahl] ?: continue
            val punkt=Offset(x(auswahl),y(aktuell))
            if (auswahl>=prognoseAb) {
                if (auswahl!=n && betont) prognosepunkt(punkt,farbe,papier)
                continue
            }
            if (betont) {
                drawCircle(papier,6.dp.toPx(),punkt)
                drawCircle(farbe,4.2.dp.toPx(),punkt)
            }
        }
    }
}

@Composable
private fun Spielergoldgraph(z: SpielZustand, runden: List<Goldrunde>, auswahl: Int, ertrag: Boolean,
                             prognose: Map<SpielerId,Long>, fokus: String?, waehlen: (Int)->Unit) {
    val linien=remember(z,runden,ertrag,prognose,fokus) {
        z.spieler.sortedBy { it.id.wert==fokus }.map { p ->
            val betont=fokus==null || p.id.wert==fokus
            val farbe=z.kapitelfarbe(p.id).copy(alpha=if (betont) 1f else .17f)
            val erwartet=prognose[p.id]
            val werte=runden.mapIndexed { i,r ->
                if (i==runden.lastIndex && erwartet!=null) erwartet
                else r.spieler[p.id]?.let { if (ertrag) it.ertrag else it.bestand }
            }
            Goldlinie(farbe,werte,if (erwartet!=null) runden.lastIndex else runden.size,betont)
        }
    }
    val titel=if (ertrag) "Ertrag" else "Bestand"
    Goldgraph(runden,auswahl,"$titel in kg Gold je Spieler und Runde",linien,waehlen=waehlen)
}

@Composable
private fun Gesamtwert(titel: String, kg: Long, detail: String?, farbe: Color, modifier: Modifier) {
    Column(modifier.background(farbe.copy(alpha=.08f),RoundedCornerShape(12.dp))
        .padding(horizontal=16.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(11.dp).background(farbe,CircleShape))
            Text(titel,style=MaterialTheme.typography.titleSmall,color=farbe)
        }
        FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp),itemVerticalAlignment=Alignment.CenterVertically) {
            Text(kg.goldmenge(),style=MaterialTheme.typography.headlineSmall,color=farbe)
            if (kg>=50) Text("$kg kg",style=MaterialTheme.typography.bodyMedium)
        }
        if (detail!=null) Text(detail,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Gesamtgoldgraph(runden: List<Goldrunde>, auswahl: Int, prognose: Map<SpielerId,Long>,
                            folge: List<Goldwerte>, waehlen: (Int)->Unit) {
    val bestand=MaterialTheme.colorScheme.tertiary
    val ertrag=MaterialTheme.colorScheme.primary
    val summen=remember(runden,folge) { runden.map { it.summe() } + folge }
    val erwartet=runden.last().gesamtertragsprognose(prognose)
    val linien=remember(summen,erwartet,bestand,ertrag) {
        val ertraege=summen.mapIndexed { i,w -> if (i==runden.lastIndex && erwartet!=null) erwartet else w.ertrag }
        listOf(Goldlinie(bestand,summen.map { it.bestand },runden.size),
            Goldlinie(ertrag,ertraege,if (erwartet!=null) runden.lastIndex else runden.size))
    }
    val zukunft=auswahl>runden.lastIndex
    val wert=summen[auswahl]
    val vorher=summen.getOrNull(auswahl-1)
    val plan=erwartet.takeIf { auswahl==runden.lastIndex }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Gesamtwert(if (zukunft) "Gesamtbestand · Prognose" else "Gesamtbestand",wert.bestand,
            if (zukunft) "Zu Rundenbeginn" else vorher?.let { "${(wert.bestand-it.bestand).mitVorzeichen()} kg gegenüber der Vorrunde" },
            bestand,Modifier.weight(1f).fillMaxHeight())
        Gesamtwert(if (plan==null && !zukunft) "Gesamtertrag" else "Gesamtertrag · erwartet",plan ?: wert.ertrag,
            when {
                zukunft -> "Bei unveränderten Gruben"
                plan!=null -> "${wert.ertrag} kg gebucht · ${plan-wert.ertrag} kg ausstehend"
                else -> "Förderung aller Spieler in dieser Runde"
            },
            ertrag,Modifier.weight(1f).fillMaxHeight())
    }
    Goldgraph(runden,auswahl,"Gesamtbestand und Gesamtertrag aller Spieler in Gold je Runde, logarithmisch",
        linien,logarithmisch=true,waehlen=waehlen)
}

@Composable
private fun Goldzeile(name: String, farbe: Color?, wert: Goldwerte?, vorher: Long?, geplant: Long?,
                      mitSteghandel: Boolean, aktiv: Boolean=false, klick: (()->Unit)?=null) {
    val kopf=wert==null
    val stil=if (kopf) MaterialTheme.typography.labelLarge else if (farbe==null) MaterialTheme.typography.titleSmall
        else MaterialTheme.typography.bodyMedium
    val grund=when {
        aktiv -> MaterialTheme.colorScheme.secondaryContainer
        kopf -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> Color.Transparent
    }
    Row(Modifier.fillMaxWidth().background(grund,RoundedCornerShape(6.dp))
        .then(if (klick==null) Modifier else Modifier.clickable(onClick=klick))
        .heightIn(min=36.dp).padding(horizontal=10.dp,vertical=5.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
        @Composable fun Zelle(text: String, gewicht: Float=1f) {
            Text(text,Modifier.weight(gewicht),style=stil,textAlign=TextAlign.End)
        }
        Row(Modifier.weight(1.7f),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if (farbe!=null) Box(Modifier.size(11.dp).background(farbe,CircleShape))
            Text(name,style=stil)
        }
        Zelle(if (kopf) "Bestand" else wert.bestand.toString())
        Zelle(if (kopf) "Änderung" else if (vorher==null) "–" else (wert.bestand-vorher).mitVorzeichen())
        Zelle(if (kopf) "Ertrag" else wert.ertrag.toString())
        if (geplant!=null) Zelle(if (kopf) "Ausstehend" else geplant.toString(),1.25f)
        if (mitSteghandel) {
            Zelle(if (kopf) "Import" else wert.importiert.toString())
            Zelle(if (kopf) "Export" else wert.exportiert.toString())
            Zelle(if (kopf) "Handelssaldo" else wert.handelssaldo.mitVorzeichen(),1.35f)
        }
    }
}

private val Goldwerte.mitSteghandel get() = importiert!=0L || exportiert!=0L

internal fun List<Goldrunde>.buchungsrunden(spieler: List<Spieler>) = indices.reversed().filter { i ->
    spieler.any { p ->
        val w=this[i].spieler[p.id]
        w!=null && (w.ertrag!=0L || w.mitSteghandel)
    }
}

@Composable
private fun Buchungspaar(spieler: Spieler, farbe: Color, runde: Goldrunde?, modifier: Modifier) {
    val kopf=runde==null
    val wert=runde?.spieler?.get(spieler.id)
    val grund=if (kopf) Modifier.background(farbe.copy(alpha=.17f),RoundedCornerShape(topStart=8.dp,topEnd=8.dp))
        else Modifier.background(farbe.copy(alpha=.06f))
    Column(modifier.then(grund).padding(horizontal=4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        if (kopf) {
            Row(Modifier.padding(top=6.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(9.dp).background(farbe,CircleShape))
                Text(spieler.name,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.widthIn(max=with(LocalDensity.current) { 116.sp.toDp() }).fillMaxWidth()
            .heightIn(min=if (kopf) 28.dp else 36.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            @Composable fun Zelle(zeichen: String, titel: String, kg: Long?) {
                if (kopf) {
                    Text(zeichen,Modifier.weight(1f).semantics { contentDescription=titel },
                        textAlign=TextAlign.Center,style=MaterialTheme.typography.titleMedium)
                } else {
                    Text(kg?.toString() ?: "–",Modifier.weight(1f),textAlign=TextAlign.Center,
                        style=MaterialTheme.typography.bodyMedium,
                        color=if (kg==null || kg==0L) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current)
                }
            }
            Zelle("∑","Bestand",wert?.bestand)
            Zelle("Δ","Ertrag der Runde",wert?.ertrag)
        }
        if (wert!=null && wert.mitSteghandel) {
            Text("Import ${wert.importiert} · Export ${wert.exportiert} · Saldo ${wert.handelssaldo.mitVorzeichen()}",
                Modifier.padding(bottom=5.dp),textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Goldbuchungen(z: SpielZustand, runden: List<Goldrunde>, waehlen: (Int)->Unit) {
    val zeilen=remember(runden,z.spieler) { runden.buchungsrunden(z.spieler) }
    val mitSteghandel=remember(runden,z.spieler) {
        zeilen.any { i -> z.spieler.any { runden[i].spieler[it.id]?.mitSteghandel==true } }
    }
    if (zeilen.isEmpty()) {
        Spieltext("Noch keine Goldförderung.")
        return
    }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(24.dp),itemVerticalAlignment=Alignment.CenterVertically) {
        Text(if (mitSteghandel) "Förderung und Steghandel je Runde in kg" else "Förderung je Runde in kg",
            style=MaterialTheme.typography.titleMedium)
        Text("∑ = Bestand",style=MaterialTheme.typography.labelLarge)
        Text("Δ = Ertrag der Runde",style=MaterialTheme.typography.labelLarge)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scroll=rememberScrollState()
        val abstand=16.dp
        val anzahl=z.spieler.size
        val rundenbreite=with(LocalDensity.current) { 48.sp.toDp()+20.dp }
        val paarbreite=maxOf(with(LocalDensity.current) { 80.sp.toDp()+10.dp },
            (maxWidth-rundenbreite-abstand*(anzahl-1))/anzahl)
        @Composable fun Zeile(runde: Goldrunde?, modifier: Modifier=Modifier) {
            Row(modifier.fillMaxWidth(),verticalAlignment=if (runde==null) Alignment.CenterVertically else Alignment.Top) {
                Box(Modifier.width(rundenbreite).heightIn(min=36.dp),contentAlignment=Alignment.Center) {
                    Text(if (runde==null) "Runde" else (runde.runde+1).toString(),style=MaterialTheme.typography.titleSmall)
                }
                Row(Modifier.horizontalScroll(scroll).height(IntrinsicSize.Min),
                    horizontalArrangement=Arrangement.spacedBy(abstand)) {
                    for (p in z.spieler) {
                        Buchungspaar(p,z.kapitelfarbe(p.id),runde,Modifier.width(paarbreite).fillMaxHeight())
                    }
                }
            }
        }
        Column {
            Zeile(null)
            LazyColumn(Modifier.heightIn(max=414.dp).testTag("goldbuchungen")) {
                itemsIndexed(zeilen) { index,i ->
                    if (index>0) HorizontalDivider()
                    Zeile(runden[i],Modifier.clickable { waehlen(i) })
                }
            }
        }
    }
    Text("Tippe auf eine Runde, um ihre Details zu sehen.",style=MaterialTheme.typography.bodySmall)
}

@Composable
internal fun Goldentwicklung(z: SpielZustand, ausblick: Goldausblick, schliessen: ()->Unit) {
    val runden=remember(z) { z.goldrunden() }
    var ansicht by rememberSaveable { mutableStateOf(Goldansicht.BESTAND) }
    val gesamt=ansicht==Goldansicht.GESAMT
    val folge=remember(runden,ausblick) { ausblick.folgerunden(runden.last().summe().bestand) }
    val ende=runden.lastIndex + if (gesamt) folge.size else 0
    var gewaehlt by rememberSaveable(runden.size) { mutableIntStateOf(runden.lastIndex) }
    val index=gewaehlt.coerceIn(0,ende)
    val aktuell=index==runden.lastIndex
    val zukunft=index>runden.lastIndex
    val ziel=if (ausblick.fehlendeWaren.isEmpty()) "Goldstandard" else "Inflationsziel"
    var fokus by rememberSaveable { mutableStateOf<String?>(null) }
    val plan=ausblick.ausstehend.takeIf { aktuell && it.isNotEmpty() }
    val prognose=remember(runden,ansicht,ausblick.ausstehend) {
        if (ansicht==Goldansicht.ERTRAG || gesamt) runden.last().ertragsprognose(ausblick.ausstehend) else emptyMap()
    }
    Dialog(schliessen,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.widthIn(max=1000.dp).fillMaxWidth(.96f).fillMaxHeight(.93f).wrapContentHeight()
            .testTag("goldentwicklung"),shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.surface) {
            Column {
                Row(Modifier.fillMaxWidth().background(Tannengruen).padding(horizontal=22.dp,vertical=12.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Weg zum Goldstandard",style=MaterialTheme.typography.headlineSmall,color=Elfenbein)
                        Text("${ausblick.prognosetext()}  ·  ${grundwaren.size-ausblick.fehlendeWaren.size}/${grundwaren.size} Tauschwege",
                            style=MaterialTheme.typography.bodyMedium,color=Gold)
                    }
                    TextButton(schliessen,colors=ButtonDefaults.textButtonColors(contentColor=Elfenbein)) {
                        Symbol(Zeichen.Schliessen)
                        Spacer(Modifier.width(6.dp))
                        Text("Schließen")
                    }
                }
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())
                    .padding(horizontal=22.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                        for (a in Goldansicht.entries) FilterChip(ansicht==a,{
                            if (a!=Goldansicht.GESAMT && zukunft) gewaehlt=runden.lastIndex
                            ansicht=a
                        },{ Text(a.titel) },
                            Modifier.testTag("gold-${a.name}"))
                        Spieltext(if (gesamt) "Gold aller Spieler" else "Gold in kg",style=MaterialTheme.typography.labelLarge)
                        if (prognose.isNotEmpty() || gesamt && folge.isNotEmpty()) {
                            val farbe=MaterialTheme.colorScheme.primary
                            val papier=MaterialTheme.colorScheme.surface
                            Canvas(Modifier.size(38.dp,16.dp)) {
                                val bis=Offset(size.width-6.dp.toPx(),center.y)
                                val stil=prognosestil()
                                drawLine(farbe,Offset(0f,center.y),bis,stil.width,pathEffect=stil.pathEffect)
                                prognosepunkt(bis,farbe,papier)
                            }
                            Text(if (gesamt && folge.isNotEmpty()) "Prognose bis Runde ${runden.rundennummer(ende)}"
                                else "Erwarteter Ertrag · Runde ${runden.last().runde+1}",
                                style=MaterialTheme.typography.labelLarge,color=farbe)
                        }
                    }
                    if (ansicht==Goldansicht.BUCHUNGEN) {
                        Goldbuchungen(z,runden) { gewaehlt=it; ansicht=Goldansicht.BESTAND }
                    } else {
                        if (gesamt) Gesamtgoldgraph(runden,index,prognose,folge) { gewaehlt=it }
                        else Spielergoldgraph(z,runden,index,ansicht==Goldansicht.ERTRAG,prognose,fokus) { gewaehlt=it }
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            IconButton({ gewaehlt=index-1 },enabled=index>0,modifier=Modifier.semantics { contentDescription="Vorherige Runde" }) {
                                Symbol(Zeichen.Zurueck)
                            }
                            val zusatz=when {
                                aktuell -> " · aktuell"
                                zukunft && index==ende -> " · Prognose · $ziel"
                                zukunft -> " · Prognose"
                                else -> ""
                            }
                            Text("Runde ${runden.rundennummer(index)}$zusatz",style=MaterialTheme.typography.titleMedium)
                            IconButton({ gewaehlt=index+1 },enabled=index<ende,modifier=Modifier.semantics { contentDescription="Nächste Runde" }) {
                                Symbol(Zeichen.Pfeil)
                            }
                            if (!aktuell) TextButton({ gewaehlt=runden.lastIndex }) { Text("Aktuelle Runde") }
                            if (gesamt && folge.isNotEmpty() && index<ende) {
                                TextButton({ gewaehlt=ende },Modifier.testTag("gold-zielrunde")) {
                                    Text("$ziel · Runde ${runden.rundennummer(ende)}")
                                }
                            }
                            if (!gesamt && fokus!=null) TextButton({ fokus=null }) { Text("Alle Spieler") }
                        }
                        if (gesamt) {
                            Text("Logarithmische Skala ab 1 kg · 0 kg auf eigener Linie",style=MaterialTheme.typography.labelLarge)
                            Text("1 Zentner (Ztr.) = 50 kg    ·    1 Tonne (t) = 1.000 kg",
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val r=runden[index]
                            val davor=runden.getOrNull(index-1)
                            val summe=r.summe()
                            val mitSteghandel=summe.mitSteghandel
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val breite=maxOf(maxWidth,(if (mitSteghandel) 690.dp else 420.dp) + if (plan==null) 0.dp else 90.dp)
                                Column(Modifier.horizontalScroll(rememberScrollState()).width(breite)) {
                                    Goldzeile("Spieler",null,null,null,plan?.let { 0L },mitSteghandel)
                                    for (p in z.spieler) {
                                        val w=r.spieler[p.id] ?: continue
                                        Goldzeile(p.name,z.kapitelfarbe(p.id),w,davor?.spieler?.get(p.id)?.bestand,
                                            plan?.getOrDefault(p.id,0L),mitSteghandel,aktiv=fokus==p.id.wert,
                                            klick={ fokus=if (fokus==p.id.wert) null else p.id.wert })
                                    }
                                    HorizontalDivider()
                                    Goldzeile("Gesamt",null,summe,davor?.summe()?.bestand,plan?.values?.sum(),mitSteghandel)
                                }
                            }
                            Text("Ertrag ist die gebuchte Förderung. "+(if (plan!=null) "Ausstehend ist die für diese Runde noch erwartete Förderung. " else "")+
                                (if (mitSteghandel) "Der Handelssaldo ist Import minus Export. " else "")+
                                "Tippe auf einen Spieler, um seine Linie hervorzuheben.",
                                style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (ausblick.fehlendeWaren.isNotEmpty()) Spieltext("Fehlende Tauschwege · "+
                        ausblick.fehlendeWaren.joinToString { it.titel() },style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
