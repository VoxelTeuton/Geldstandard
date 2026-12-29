package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.*

internal data class Standortabstand(val standort: Bau, val kanten: Long) {
    val text get() = if (kanten==1L) "1 Kante" else "$kanten Kanten"
}

internal data class Lageeintrag(
    val spieler: SpielerId, val ort: KartenOrt, val abstand: Standortabstand?,
    val truppen: List<Truppe> = emptyList(),
)

internal data class Buendnislage(
    val spieler: SpielerId, val schutzbuendnis: Boolean, val standort: Bau?,
    val abstand: Standortabstand?, val truppen: List<Lageeintrag>,
)

internal data class Reichslage(
    val fronten: List<Lageeintrag> = emptyList(), val feinde: List<Lageeintrag> = emptyList(),
    val ohneLandfront: Set<SpielerId> = emptySet(), val partner: List<Buendnislage> = emptyList(),
) {
    val staerke = feinde.sumOf { it.truppen.size }
    val imKrieg get() = fronten.isNotEmpty() || ohneLandfront.isNotEmpty()
}

/** Beide Ränder eines umkämpften Streifens gehören zum selben Abschnitt.
 * Für die Entfernung zählt nur der sichtbare Rand, nie eine Kante im Inneren. */
internal fun Frontverlauf.abschnitte(): List<Set<KartenKante>> {
    val rand = grenzen.mapTo(linkedSetOf()) { it.kante }
    val nachbarn = mutableMapOf<KartenEcke,MutableSet<KartenKante>>()
    fun verbinde(k: KartenKante) {
        nachbarn.getOrPut(k.anfang) { mutableSetOf() } += k
        nachbarn.getOrPut(k.ende) { mutableSetOf() } += k
    }
    rand.forEach(::verbinde)
    for (feld in niemandsland) feld.kanten().forEach(::verbinde)
    return buildList {
        while (rand.isNotEmpty()) {
            val teil = linkedSetOf<KartenKante>()
            val offen = ArrayDeque<KartenEcke>()
            offen.add(rand.first().anfang)
            while (offen.isNotEmpty()) {
                val e = offen.removeFirst()
                for (kante in nachbarn.remove(e).orEmpty()) {
                    if (rand.remove(kante)) teil += kante
                    offen.add(if (e==kante.anfang) kante.ende else kante.anfang)
                }
            }
            add(teil)
        }
    }
}

/** Echte Kartenecken verwenden, unabhängig von versetzten Modellen und
 * verkürzten Wegen in der Ertragsansicht. Auch auf der Kugel in Kanten messen. */
internal fun SpielZustand.reichslage(ich: SpielerId, brett: Spielbrett3DModell? = null): Reichslage {
    val k = requireNotNull(kapitel)
    val gegner = k.gegner(ich)
    val partner = spieler.map { it.id }.filter { it !in ausgeschiedeneSpieler && k.verbuendet(ich,it) }
    if (gegner.isEmpty() && partner.isEmpty()) return Reichslage()
    val welt = requireNotNull(karte)
    val partnerorte = k.bauten.filter { it.besitzer in partner && it.ecke!=null && !it.zerstoert }
    val gruppen = k.truppen.filter { it.besitzer in gegner || it.besitzer in partner }.groupBy { t ->
        val ort = if (t.mittel==Fahrzeug.KRIEGSSCHIFF) KartenOrt.Kante(requireNotNull(t.kante)) else KartenOrt.Ecke(t.ecke)
        Triple(t.besitzer,t.mittel,ort)
    }
    val verlauf = if (gegner.isEmpty()) emptyList() else frontverlaeufe(brett ?: kapitelbrett(), gegner.map { Konflikt(ich,it) },
        rundenzähler, null, k, welt.landNachPosition.keys)
    val ziele = mutableSetOf<KartenEcke>()
    partnerorte.mapNotNullTo(ziele) { it.ecke }
    fun merke(kante: KartenKante) {
        ziele += kante.anfang
        ziele += kante.ende
    }
    for (front in verlauf) for (grenze in front.grenzen) merke(grenze.kante)
    for ((_,_,ort) in gruppen.keys) when (ort) {
        is KartenOrt.Kante -> merke(ort.position)
        is KartenOrt.Ecke -> ziele += ort.position
        is KartenOrt.Feld -> error("Keine Truppen auf Feldern")
    }
    // Das Kugelnetz berechnet alle Distanzen einer Ausgangsecke gemeinsam.
    val abstaende = mutableMapOf<KartenEcke,Standortabstand>()
    for (bau in k.von(ich).filterNot { it.zerstoert }.sortedBy { it.id }) {
        val start = bau.ecke ?: continue
        for (ziel in ziele) {
            val n = start.gitterAbstand(ziel)
            if (n < (abstaende[ziel]?.kanten ?: Long.MAX_VALUE)) abstaende[ziel] = Standortabstand(bau,n)
        }
    }
    fun abstand(kante: KartenKante) = listOfNotNull(abstaende[kante.anfang],abstaende[kante.ende]).minByOrNull { it.kanten }
    val reihenfolge = compareBy<Lageeintrag> { it.abstand?.kanten ?: Long.MAX_VALUE }.thenBy { it.spieler.wert }
    val fronten = verlauf.flatMap { front ->
        val feind = front.grenzen.firstOrNull { it.spieler!=ich }?.spieler ?: return@flatMap emptyList()
        front.abschnitte().map { teil ->
            val ziel = teil.minBy { abstand(it)?.kanten ?: Long.MAX_VALUE }
            Lageeintrag(feind,KartenOrt.Kante(ziel),abstand(ziel))
        }
    }.sortedWith(reihenfolge)
    val (feinde,verbuendete) = gruppen.map { (schluessel,truppen) ->
        val (id,_,ort) = schluessel
        val distanz = when (ort) {
            is KartenOrt.Kante -> abstand(ort.position)
            is KartenOrt.Ecke -> abstaende[ort.position]
            is KartenOrt.Feld -> error("Keine Truppen auf Feldern")
        }
        Lageeintrag(id,ort,distanz,truppen)
    }.sortedWith(reihenfolge).partition { it.spieler in gegner }
    val freunde = partner.map { id ->
        val ort = partnerorte.filter { it.besitzer==id }.minByOrNull { abstaende[it.ecke]?.kanten ?: Long.MAX_VALUE }
        Buendnislage(id,k.beistand(ich,id),ort,abstaende[ort?.ecke],verbuendete.filter { it.spieler==id })
    }.sortedBy { it.abstand?.kanten ?: Long.MAX_VALUE }
    return Reichslage(fronten,feinde,gegner-fronten.map { it.spieler }.toSet(),freunde)
}

@Composable
internal fun Lageleiste(lage: Reichslage, oeffnen: ()->Unit) {
    Row(Modifier.fillMaxWidth().background(Tannengruen).testTag("reich-lage").clickable(onClick=oeffnen)
        .padding(horizontal=16.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        CompositionLocalProvider(LocalContentColor provides Gold) { Symbol(Zeichen.Schild,22.dp) }
        fun naechste(liste: List<Lageeintrag>) = liste.firstOrNull()?.abstand?.let { " · ${it.text}" }.orEmpty()
        if (lage.imKrieg) {
            Text("Kriegsfronten (${lage.fronten.size})${naechste(lage.fronten)}",Modifier.weight(1f),
                color=Elfenbein,style=MaterialTheme.typography.titleSmall)
            Text("Feindliche Truppen (${lage.staerke})${naechste(lage.feinde)}",Modifier.weight(1f),
                color=Elfenbein,style=MaterialTheme.typography.titleSmall)
        }
        if (lage.partner.isNotEmpty()) {
            val nah = lage.partner.first().abstand?.let { " · ${it.text}" }.orEmpty()
            Text("Bündnispartner (${lage.partner.size})$nah",Modifier.weight(1f),
                color=Elfenbein,style=MaterialTheme.typography.titleSmall)
        }
        Text("Details ›",color=Gold,style=MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun Reichsfronten(z: SpielZustand, lage: Reichslage, zeigen: (KartenOrt)->Unit) {
    fun name(id: SpielerId) = z.spieler.firstOrNull { it.id==id }?.name ?: id.wert
    @Composable fun zeile(e: Lageeintrag, tag: String) {
        val typ = e.truppen.firstOrNull()?.mittel
        val n = e.truppen.size
        val titel = when (typ) {
            null -> "Front gegen ${name(e.spieler)}"
            Fahrzeug.RITTER -> "${name(e.spieler)} · $n Ritter"
            else -> "${name(e.spieler)} · $n × ${typ.truppenname}"
        }
        OutlinedCard(onClick={ zeigen(e.ort) },modifier=Modifier.fillMaxWidth().testTag(tag)) {
            Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                if (typ==null) Symbol(Zeichen.Schild,32.dp)
                else Image(painterResource(typ.truppenbild),null,Modifier.size(36.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(12.dp).background(z.kapitelfarbe(e.spieler),CircleShape))
                        Text(titel,style=MaterialTheme.typography.titleMedium)
                    }
                    Text(e.abstand?.let { "Nächster Standort · ${it.standort.titel()}" } ?: "Kein eigener Standort",
                        style=MaterialTheme.typography.bodyMedium)
                }
                Column(horizontalAlignment=Alignment.End) {
                    e.abstand?.let { Text(it.text,style=MaterialTheme.typography.titleMedium) }
                    Text("Zur Karte ›",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    LazyColumn(Modifier.widthIn(max=820.dp).fillMaxSize().testTag("reich-frontliste"),contentPadding=PaddingValues(16.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        item {
            Text(if (lage.imKrieg) "Kriegsfronten (${lage.fronten.size})" else "Dein Reich ist im Frieden.",
                style=MaterialTheme.typography.titleLarge)
            Text("Kürzeste Entfernung zum nächsten eigenen Standort in Kartenkanten, auch über Wasser.",
                style=MaterialTheme.typography.bodyMedium)
        }
        itemsIndexed(lage.fronten) { i,e -> zeile(e,"reich-front-$i") }
        if (lage.ohneLandfront.isNotEmpty()) item {
            Text("Im Krieg ohne gemeinsame Landfront · ${lage.ohneLandfront.joinToString { name(it) }}")
        }
        if (lage.imKrieg) item {
            Text("Feindliche Truppen (${lage.staerke})",Modifier.padding(top=10.dp),style=MaterialTheme.typography.titleLarge)
            if (lage.feinde.isEmpty()) Text("Keine feindlichen Truppen auf der Karte.")
        }
        itemsIndexed(lage.feinde) { i,e -> zeile(e,"reich-feind-$i") }
        item {
            Text("Bündnispartner (${lage.partner.size})",Modifier.padding(top=10.dp),style=MaterialTheme.typography.titleLarge)
            if (lage.partner.isEmpty()) Text("Keine aktiven Bündnisse.")
        }
        for ((i,p) in lage.partner.withIndex()) {
            item {
                val ziel = p.standort?.kartenziel()
                val art = if (p.schutzbuendnis) "Schutzbündnis" else "Internationale Allianz"
                Surface(onClick={ ziel?.let(zeigen) },enabled=ziel!=null,modifier=Modifier.fillMaxWidth()
                    .testTag("reich-partner-$i"),shape=MaterialTheme.shapes.medium,color=Tannengruen,contentColor=Elfenbein) {
                    Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(16.dp).background(z.kapitelfarbe(p.spieler),CircleShape))
                        Column(Modifier.weight(1f)) {
                            Text("${name(p.spieler)} · $art",style=MaterialTheme.typography.titleMedium)
                            val ort = p.standort?.titel() ?: "Kein Standort"
                            Text(p.abstand?.let { "$ort ↔ ${it.standort.titel()}" } ?: ort,style=MaterialTheme.typography.bodyMedium)
                            Text("Verbündete Truppen (${p.truppen.sumOf { it.truppen.size }})",style=MaterialTheme.typography.labelLarge)
                        }
                        Column(horizontalAlignment=Alignment.End) {
                            p.abstand?.let { Text(it.text,style=MaterialTheme.typography.titleMedium) }
                            if (ziel!=null) Text("Zur Karte ›",color=Gold,style=MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            itemsIndexed(p.truppen) { j,e -> zeile(e,"reich-verbuendet-$i-$j") }
        }
    }
}
