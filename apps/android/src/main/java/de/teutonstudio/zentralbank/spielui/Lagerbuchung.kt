package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.GOLD
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben
import kotlin.math.roundToInt

private fun Kapitelstand.freiLagernd(ich: SpielerId) = reiche.getValue(ich).ueberhang.toLong() +
    von(ich).filterNot { it.zerstoert }.sumOf { it.bestand(GOLD).toLong() }

@Composable
private fun Menge(ware: Rohstoff, maximum: Int, tag: String, loeschen: ()->Unit, aktion: @Composable (Int)->Unit) {
    var zahl by remember(ware) { mutableIntStateOf(1) }
    val max=maximum.coerceAtLeast(1)
    val n=zahl.coerceIn(1,max)
    fun setze(v: Int) { zahl=v.coerceIn(1,max); loeschen() }
    MarktMenge("Menge",ware,{ zahl.coerceIn(1,max) },tag,max,::setze)
    if (max>1) Row(verticalAlignment=Alignment.CenterVertically) {
        Slider(n.toFloat(),{ setze(it.roundToInt()) },Modifier.weight(1f),valueRange=1f..max.toFloat())
        TextButton({ setze(max) }) { Text("Alle $max") }
    }
    aktion(n)
}

@Composable
internal fun AlteEinlage(b: Bau, aktiv: Boolean, loeschen: ()->Unit, senden: (Auftrag)->Unit) {
    Spieltext("${b.alteinlage} kg Gold aus früheren Einlagen")
    if (aktiv) Menge(GOLD,b.alteinlage,"einlage",loeschen) { n ->
        Button({ senden(Auftrag(AUSLAGERN,b.id,menge=n)) }) { Spieltext("$n kg Gold abholen") }
    }
}

@Composable
internal fun GoldAbgeben(z: SpielZustand, ich: SpielerId, senden: (Auftrag)->Unit) {
    val frei=requireNotNull(z.kapitel).freiLagernd(ich).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    if (frei==0) return
    var offen by remember { mutableStateOf(false) }
    TextButton({ offen=!offen }) { Spieltext("Gold ans Ausland verschenken") }
    if (offen) Menge(GOLD,frei,"schenken",{}) { n ->
        TextButton({ senden(Auftrag(SCHENKEN,menge=n)); offen=false }) { Spieltext("$n kg Gold verschenken") }
    }
}

@Composable
internal fun Warenbestand(z: SpielZustand, b: Bau, orte: List<Bau>, aktiv: Boolean, start: Rohstoff?,
                           loeschen: ()->Unit, senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    val lager=b.mitWareneingang().filterValues { it>0 }.toSortedMap()
    Text("Bestand · ${b.platz-b.lager.values.sum()} frei",style=MaterialTheme.typography.titleMedium)
    if (lager.isEmpty()) { Text("Lager leer"); return }
    var wahl by remember { mutableStateOf(start) }
    val ware=wahl?.takeIf { it in lager } ?: lager.keys.first()
    FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        for ((w,n) in lager) FilterChip(w==ware,{ wahl=w; loeschen() },{ Text(n.toString()) },
            Modifier.testTag("lagerware-${w.name}"),leadingIcon={ WarenBild(w) })
    }
    if (z.marktpreise.isNotEmpty() && k.standard!=Standard.ROHSTOFF) LagerMarktwert(b.depot(k,0),z.marktpreise)
    if (!aktiv) return
    val erreichbar=remember(k,b) { k.zugang(b)?.let { k.lager(b.besitzer,it.id) }.orEmpty() }
    val ziele=orte.filter { it.id!=b.id && !it.zerstoert && it.platz>it.lager.values.sum() && it in erreichbar }
    var ziel by remember { mutableStateOf<Int?>(null) }
    val ort=ziele.firstOrNull { it.id==ziel } ?: ziele.firstOrNull()
    Menge(ware,lager.getValue(ware),"umlagerung",loeschen) { n ->
        if (ort!=null) {
            Auswahl("Nach",ziele,ort,{ "${it.titel()} · ${it.platz-it.lager.values.sum()} frei" },{ ziel=it.id; loeschen() })
            Button({ senden(Auftrag(UMLAGERN,b.id,ort.id,geben=ware,menge=n)) },
                Modifier.fillMaxWidth().testTag("umlagern"),enabled=ort.platz-ort.lager.values.sum()>=n) {
                Text("Umlagern")
            }
        } else Text("Kein erreichbares Lager mit freiem Platz.")
        if (ware!=GOLD) {
            var abgabe by remember(ware,n) { mutableStateOf(false) }
            TextButton({ abgabe=true }) { Spieltext("$n ${ware.titel()} abgeben") }
            if (abgabe) AlertDialog(onDismissRequest={ abgabe=false },title={ Text("Lagerplatz freigeben") },
                text={ Spieltext("$n ${ware.titel()} ohne Gegenleistung abgeben?") },
                confirmButton={ Button({ abgabe=false; senden(Auftrag(FREIGEBEN,b.id,geben=ware,menge=n)) }) { Text("Abgeben") } },
                dismissButton={ Nebentaste("Abbrechen") { abgabe=false } })
        }
    }
}
