package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import java.math.RoundingMode

private fun Bruch.dezimal() = z.toBigDecimal().divide(n.toBigDecimal(),2,RoundingMode.HALF_UP)
    .stripTrailingZeros().toPlainString().replace('.',',')

internal fun Rohstoff.liefermenge(n: Number) = if (this==Rohstoff.GOLD) "$n kg Gold" else "$n ${titel()}"

internal fun Goldauflage.ratentext() = posten.entries.joinToString(" · ") { (w,n) -> w.liefermenge(n) }

@Composable
internal fun Friedensangebot(z: SpielZustand, ich: SpielerId, an: SpielerId, zurueck: ()->Unit,
                             senden: (Goldauflage?)->Unit) {
    val name = z.spieler.first { it.id==an }.name
    val k = requireNotNull(z.kapitel)
    val auswahl = k.standard==Standard.ROHSTOFF
    var zahler by remember(ich,an) { mutableStateOf<SpielerId?>(null) }
    var warenkorb by remember(ich,an,k.standard) { mutableStateOf(false) }
    var waren by remember(ich,an) { mutableStateOf<Map<Rohstoff,Int>>(emptyMap()) }
    var kg by remember { mutableIntStateOf(1) }
    var runden by remember { mutableIntStateOf(5) }
    val rate = zahler?.let {
        if (warenkorb) Goldauflage(it,waren.getOrDefault(Rohstoff.GOLD,0),runden,waren-Rohstoff.GOLD)
        else Goldauflage(it,kg,runden)
    }
    AlertDialog(onDismissRequest=zurueck, title={ Text("Friedensvertrag · $name") },text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Bei Annahme enden euer Krieg und gegenseitige Belagerungen.")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(zahler==null,{ zahler=null },{ Spieltext("Ohne Zahlung") })
                FilterChip(zahler==an,{ zahler=an },{ Spieltext(if (auswahl) "Fordern" else "Gold fordern") },Modifier.testTag("gold-fordern"))
                FilterChip(zahler==ich,{ zahler=ich },{ Spieltext(if (auswahl) "Anbieten" else "Gold anbieten") },Modifier.testTag("gold-anbieten"))
            }
            if (rate!=null) {
                if (auswahl) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilterChip(!warenkorb,{ warenkorb=false },{ Text("Gold") })
                    FilterChip(warenkorb,{ warenkorb=true },{ Text("Warenkorb") })
                }
                if (warenkorb) {
                    Text("Wähle die Waren für jede Runde.")
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        for (w in k.handelswaren) FilterChip(w in waren,{
                            waren=if (w in waren) waren-w else waren+(w to 1)
                        },{ Spieltext(w.titel()) },Modifier.testTag("friedensware-$w"))
                    }
                    for (w in k.handelswaren.filter { it in waren }) key(w) {
                        MarktMenge(if (w==Rohstoff.GOLD) "kg je Runde" else "Je Runde",w,
                            { waren.getValue(w) },"friedensrate-$w") { waren=waren+(w to it) }
                    }
                } else MarktMenge("kg je Runde",Rohstoff.GOLD,{ kg },"friedensgold") { kg=it }
                MarktMenge("Runden",null,{ runden },"friedensdauer") { runden=it }
                if (rate.posten.isNotEmpty()) Vertragslast(z,rate,if (rate.zahler==ich) an else ich)
            }
        }
    },confirmButton={ Button({ senden(rate) },enabled=rate==null || rate.posten.isNotEmpty()) { Text("Angebot senden") } },
        dismissButton={ Nebentaste("Abbrechen",beiKlick=zurueck) })
}

@Composable
internal fun Vertragslast(z: SpielZustand, rate: Goldauflage, empfaenger: SpielerId) {
    fun name(id: SpielerId) = z.spieler.first { it.id==id }.name
    val zeit=if (rate.runden==1) "1 Runde" else "${rate.runden} Runden"
    Surface(color=MaterialTheme.colorScheme.surfaceContainerHigh,shape=MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("${name(rate.zahler)} → ${name(empfaenger)}",style=MaterialTheme.typography.titleMedium)
            if (rate.waren.isEmpty()) Goldlast(z,rate,zeit)
            else {
                val prognose=remember(z,rate) { requireNotNull(z.kapitel).lieferprognose(rate) }
                Text("Warenkorb für $zeit",style=MaterialTheme.typography.titleSmall)
                for ((w,n) in rate.posten) {
                    val gesamt=n.toLong()*rate.runden
                    Spieltext("${w.liefermenge(n)} je Runde · ${w.liefermenge(gesamt)} insgesamt")
                    val verfuegbar=prognose.getValue(w)
                    if (verfuegbar<Bruch.von(gesamt)) Spieltext("Vorrat und erwarteter Ertrag reichen nur für ${verfuegbar.dezimal()}.",
                        color=MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    Text("Zahlung am Zugende des Lieferanten. Fehlbeträge bleiben bis zur Tilgung offen. Bei erneutem Krieg oder Wechsel zum Fiatstandard endet die Vereinbarung.",
        style=MaterialTheme.typography.bodySmall)
}

@Composable
private fun Goldlast(z: SpielZustand, rate: Goldauflage, zeit: String) {
    val last=remember(z,rate) { z.friedenslast(rate) }
    val quote=last.anteil
    val gefordert=Bruch.von(rate.gesamt)
    val finanzierbar=Bruch.von(last.vorrat)+last.foerderung*Bruch.von(rate.runden.toLong())
    Spieltext("${rate.kg} kg Gold × $zeit = ${rate.gesamt} kg Gold")
    HorizontalDivider()
    Text(when {
        quote==null -> "Belastung nicht bezifferbar"
        last.ohneKurs.isNotEmpty() -> "Bis zu ${quote.dezimal()} % der Wirtschaft"
        else -> "${quote.dezimal()} % der Wirtschaft"
    },Modifier.testTag("friedenslast"),style=MaterialTheme.typography.titleLarge)
    Spieltext("Verfügbarer Vorrat · ${last.vorrat} kg Gold")
    if (last.zuege>0) {
        Spieltext("Ø aus ${last.zuege} Zügen · ${last.ertrag.dezimal()} Einheiten je Zug im Wert von ${last.goldwert.dezimal()} kg Gold")
        Spieltext("Davon Ø ${last.foerderung.dezimal()} kg Gold aus eigener Förderung")
    } else Text("Noch kein abgeschlossener Zug. Nur der Vorrat ist berücksichtigt.")
    Text("Anteil der Gesamtlieferung am Vorrat plus dem erwarteten Ertragswert für $zeit.",
        style=MaterialTheme.typography.bodySmall)
    if (last.ohneKurs.isNotEmpty()) Spieltext("Ohne Kurs nicht eingerechnet · "+last.ohneKurs.joinToString { it.titel() },
        style=MaterialTheme.typography.bodySmall)
    if (gefordert>finanzierbar) Spieltext("Vorrat und erwartete Förderung reichen nicht. Zusätzliches Gold nötig.",
        color=MaterialTheme.colorScheme.error)
}
