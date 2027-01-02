package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Kriegsereignis.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.kapitelfarbe

internal data class Berichtszeile(val ereignis: Kriegsereignis, val titel: String, val text: String,
                                 val szene: Kriegsmeldung?=null, val reaktion: Boolean=false)

internal fun List<Berichtszeile>.berichtstitel() =
    if (all { it.ereignis is Abgefangen }) "Pyromanenabwehr" else "Kriegsbericht"

/** Im Kriegsbericht stehen der damalige Name und die Nummer. Auch nach einem
 * Umbau oder Abriss soll das Bild zum gemeldeten Gebäude passen. */
internal fun Kapitelstand.berichtsziele(zeilen: List<Berichtszeile>): List<Bau> {
    val aktuell=bauten.associateBy { it.id }
    fun bild(titel: String, besitzer: SpielerId): Bau? {
        val id=titel.substringAfterLast(" № ").toIntOrNull() ?: return null
        val name=titel.substringBeforeLast(" № ")
        aktuell[id]?.takeIf { it.name==name }?.let { return it }
        for (typ in BauteilTyp.entries) {
            val bau=Bau(id,besitzer,typ)
            if (bau.name==name) return bau
            if (typ.bezeichnung()==name) return bau.copy(modern=true)
        }
        return null
    }
    return buildList {
        for (zeile in zeilen) {
            val m=zeile.szene
            m?.brand?.ziel?.let(::add)
            val angriff=zeile.ereignis as? Gebaeude
            if (angriff!=null) angriff.bauten.mapNotNullTo(this) { bild(it,angriff.gegen) }
            m?.schaden?.mapNotNullTo(this,aktuell::get)
        }
    }.distinctBy { it.id }
}

private fun SpielZustand.nameVon(id: SpielerId)=spieler.first { it.id==id }.name

private fun Gefecht.ergebnis(): String {
    val angreifer=gruppen.any { it.spieler==von && it.verloren<it.anzahl }
    val verteidiger=gruppen.any { it.spieler!=von && it.verloren<it.anzahl }
    return when {
        !angreifer && !verteidiger -> "Beide Seiten aufgerieben"
        !angreifer -> "Angriff abgewehrt"
        gruppen.any { it.mittel==Fahrzeug.PYROMANE && it.verloren>0 } -> "Pyromane abgefangen"
        else -> "Verteidigung durchbrochen"
    }
}

private fun SpielZustand.ortsbericht(e: Gebaeude, ich: SpielerId, szene: Kriegsmeldung?): Berichtszeile {
    val wer=if (e.von==ich) "Du" else nameVon(e.von)
    val hat=if (e.von==ich) "hast" else "hat"
    val orte=e.bauten.joinToString(", ")
    val ort=if (e.gegen==ich) orte else "$orte von ${nameVon(e.gegen)}"
    val einheit=when (e.mittel) {
        Fahrzeug.RITTER -> "Ritter"
        Fahrzeug.PANZER -> "Panzer"
        else -> e.mittel.truppenname
    }
    val (titel,text)=when (e.vorgang) {
        Gebaeudeangriff.BRAND -> "Brandstiftung" to (szene?.let(::brandtext) ?: "$wer hat $orte niedergebrannt.")
        Gebaeudeangriff.ZERSTOERUNG -> (if (e.bauten.size==1) "Gebäude zerstört" else "${e.bauten.size} Gebäude zerstört") to
            "$wer $hat mit einem $einheit $ort zerstört."
        Gebaeudeangriff.BELAGERUNG -> "Belagerung begonnen" to "$wer ${if (e.von==ich) "belagerst" else "belagert"} $ort mit einem Panzer."
        Gebaeudeangriff.BEFREIUNG -> "Belagerung aufgehoben" to "$wer hat den belagernden Panzer bei $ort besiegt."
        Gebaeudeangriff.EROBERUNG -> "Eroberung" to "$wer $hat $ort erobert."
        Gebaeudeangriff.PLUENDERUNG -> {
            val beute=e.beute.entries.joinToString { (ware,n) -> "$n ${ware.titel()}" }
            "Plünderung" to "$wer $hat $ort geplündert und $beute erbeutet."
        }
    }
    return Berichtszeile(e,titel,text,szene,reaktion=szene!=null)
}

private fun SpielZustand.diplomatiebericht(e: Diplomatie, ich: SpielerId): Berichtszeile {
    val wer=nameVon(e.von)
    val gegner=nameVon(e.gegen)
    val (titel,text)=when (e.vorgang) {
        Kriegsverlauf.BEITRITT -> "Kriegsbeitritt" to "$wer kämpft jetzt an deiner Seite gegen $gegner."
        Kriegsverlauf.ALLIANZBEITRITT -> "Allianzbeitritt" to
            "$wer ist der internationalen Allianz gegen ${if (ich==e.gegen) "dich" else gegner} beigetreten."
        Kriegsverlauf.FRIEDEN -> "Friedensschluss" to "$wer hat dein Friedensangebot angenommen."
        Kriegsverlauf.KEINE_ESKALATION -> "Provokation hat nicht zur Eskalation geführt" to
            "$wer hat dir nach der Brandstiftung durch deinen Pyromanen keinen Krieg erklärt."
        Kriegsverlauf.AUFGABE -> "Aufgabe" to "$wer hat aufgegeben."
        Kriegsverlauf.NIEDERLAGE -> "Reich besiegt" to "$gegner hat den letzten Standort an $wer verloren."
        Kriegsverlauf.HAUPTBAHNHOF -> "Belagerung entschieden" to "$wer hat die Belagerung am Hauptbahnhof von $gegner gewonnen."
    }
    return Berichtszeile(e,titel,text)
}

/** Verknüpft die chronologischen Einträge mit den noch verfügbaren 3D-Szenen.
 * Auch ältere Spielstände mit einer einzelnen Meldung bleiben bedienbar. */
internal fun SpielZustand.kriegsbericht(ich: SpielerId): List<Berichtszeile> {
    val k=requireNotNull(kapitel)
    val r=k.reiche[ich] ?: return emptyList()
    val erklaerungen=r.kriegsmeldungen.filter { k.feinde(ich,it.von) }.toMutableList()
    val braende=brandreaktionen(ich,auchImKrieg=true).associateBy { it.an }.toMutableMap()
    fun erklaerung(e: Erklaerung): Berichtszeile {
        val szene=erklaerungen.firstOrNull { it.von==e.von && it.anlass==e.anlass && it.partner==e.partner }
        if (szene!=null) erklaerungen.remove(szene)
        val titel=when (e.anlass) {
            Kriegsanlass.BEITRITT -> "Kriegsbeitritt"
            Kriegsanlass.BEISTAND -> "Bündnisfall"
            Kriegsanlass.GRENZE -> "Grenzkonflikt"
            else -> "Kriegserklärung"
        }
        val m=szene ?: Kriegsmeldung(e.von,ich,e.anlass,partner=e.partner)
        return Berichtszeile(e,titel,kriegstext(m,false),szene)
    }
    val zeilen=r.kriegsbericht.map { e ->
        when (e) {
            is Erklaerung -> erklaerung(e)
            is Diplomatie -> diplomatiebericht(e,ich)
            is Abgefangen -> {
                val ort="an Ecke ${e.ecke.x}, ${e.ecke.y}"
                val text=if (ich==e.von) "Du hast den Pyromanen № ${e.pyromane} von ${nameVon(e.gegen)} $ort abgefangen."
                    else "${nameVon(e.von)} hat deinen Pyromanen № ${e.pyromane} $ort abgefangen."
                Berichtszeile(e,"Pyromane abgefangen","$text Dabei wurde kein Krieg erklärt.")
            }
            is Gebaeude -> ortsbericht(e,ich,if (e.vorgang==Gebaeudeangriff.BRAND) braende.remove(e.von) else null)
            is Gefecht -> {
                val ort=if (e.gruppen.first().mittel==Fahrzeug.KRIEGSSCHIFF) "Seegefecht" else "Gefecht"
                val angriff=e.gruppen.filter { it.spieler==e.von }.sumOf { it.anzahl }
                val abwehr=e.gruppen.sumOf { it.anzahl }-angriff
                Berichtszeile(e,e.ergebnis(),"$angriff gegen $abwehr · $ort bei Ecke ${e.ecke.x}, ${e.ecke.y}")
            }
        }
    }
    return zeilen+erklaerungen.toList().map { erklaerung(Erklaerung(rundenzähler,it.von,it.anlass,it.partner)) }+
        braende.values.map { m ->
            val e=Gebaeude(r.brandstiftungen.getValue(m.an),m.an,ich,Gebaeudeangriff.BRAND,emptyList(),Fahrzeug.PYROMANE)
            ortsbericht(e,ich,m)
        }
}

@Composable
private fun Gefechtsbilanz(z: SpielZustand, ich: SpielerId, e: Gefecht) {
    val stil=MaterialTheme.typography.bodyMedium
    for (gruppe in e.gruppen) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(14.dp).background(z.kapitelfarbe(gruppe.spieler),CircleShape))
            val wer=if (gruppe.spieler==ich) "Du" else z.nameVon(gruppe.spieler)
            Column(Modifier.weight(1f)) {
                Text("$wer · ${if (gruppe.spieler==e.von) "Angriff" else "Verteidigung"}",style=MaterialTheme.typography.titleSmall)
                Spieltext("${gruppe.anzahl} × ${gruppe.mittel.truppenname}",style=stil)
            }
            Column(horizontalAlignment=Alignment.End) {
                Text("${gruppe.anzahl-gruppe.verloren} übrig",style=MaterialTheme.typography.titleMedium)
                Text("${gruppe.verloren} verloren",style=stil,
                    color=if (gruppe.verloren>0 && gruppe.spieler==ich) MaterialTheme.colorScheme.error else LocalContentColor.current)
            }
        }
    }
}

@Composable
internal fun Kriegsbericht(z: SpielZustand, ich: SpielerId, zeilen: List<Berichtszeile>,
                           schliessen: ()->Unit, senden: (Auftrag)->Unit, zeigen: ((KartenOrt)->Unit)?=null) {
    if (zeilen.isEmpty()) return
    var auswahl by rememberSaveable(ich.wert,z.zugStatus?.zugId) { mutableIntStateOf(-1) }
    val einzeln=zeilen.size==1
    val scroll=rememberScrollState()
    val zeile=if (einzeln) zeilen.single() else zeilen.getOrNull(auswahl)
    if (zeile?.szene!=null) {
        val zurueck={ if (einzeln) schliessen() else auswahl=-1 }
        if (zeile.reaktion) Brandmeldung(z,zeile.szene,zurueck,senden)
        else Kriegserklaerung(z,zeile.szene,zurueck)
        return
    }
    BrettBeiEreignisPausieren()
    Dialog(schliessen,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.widthIn(max=680.dp).fillMaxWidth(.94f).heightIn(max=716.dp)
            .testTag("kriegsbericht"),shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column {
                Row(Modifier.fillMaxWidth().background(Tannengruen).padding(horizontal=24.dp,vertical=18.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(zeilen.berichtstitel(),style=MaterialTheme.typography.headlineSmall,color=Elfenbein)
                        Text(if (zeilen.all { it.ereignis.von==ich }) "Deine Aktionen" else "Seit deinem letzten Zug",
                            style=MaterialTheme.typography.bodyMedium,color=Gold)
                    }
                    Text(if (einzeln) "1 Ereignis" else "${zeilen.size} Ereignisse",
                        style=MaterialTheme.typography.titleMedium,color=Elfenbein)
                }
                Column(Modifier.weight(1f,fill=false).verticalScroll(scroll).padding(horizontal=24.dp)) {
                    for ((i,eintrag) in zeilen.withIndex()) {
                        val e=eintrag.ereignis
                        if (i>0) HorizontalDivider()
                        Column(Modifier.padding(vertical=14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.size(12.dp).background(z.kapitelfarbe(e.von),CircleShape))
                                Spieltext(eintrag.titel,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                                Text("Runde ${e.runde+1}",style=MaterialTheme.typography.labelLarge,
                                    color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spieltext(eintrag.text,style=MaterialTheme.typography.bodyLarge)
                            if (e is Gefecht) {
                                Gefechtsbilanz(z,ich,e)
                                if (zeigen!=null) Nebentaste("Auf der Karte zeigen",zeichen=Zeichen.Karte) {
                                    schliessen()
                                    zeigen(KartenOrt.Ecke(e.ecke))
                                }
                            }
                            if (eintrag.szene!=null) {
                                FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                    Nebentaste("Schauplatz",zeichen=Zeichen.Karte) { auswahl=i }
                                    if (eintrag.reaktion && !requireNotNull(z.kapitel).feinde(ich,e.von))
                                        Button({ senden(Auftrag(Vorgang.KRIEG,partner=e.von)) }) { Text("Krieg erklären") }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=10.dp),horizontalArrangement=Arrangement.End) {
                    Button(schliessen) { Text("Verstanden") }
                }
            }
        }
    }
}
