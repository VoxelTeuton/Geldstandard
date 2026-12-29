package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

/** Bereits bezahlte Ware am empfangenden Standort, fällig zum nächsten eigenen Zugende. */
@Serializable
data class Handelslieferung(val zug: Long, val ware: Rohstoff, val menge: Int)

internal fun Bau.eingang(w: Rohstoff) = wareneingang.sumOf { if (it.ware==w) it.menge else 0 }
fun Bau.bestand(w: Rohstoff) = Math.addExact(lager.getOrDefault(w,0),eingang(w))
fun Bau.mitWareneingang(): Map<Rohstoff,Int> = if (wareneingang.isEmpty()) lager
    else (lager.keys+wareneingang.map { it.ware }).associateWith(::bestand)

internal fun Bau.entnehmeEingang(w: Rohstoff, n: Int): Bau {
    if (n==0) return this
    var rest=n
    val offen=wareneingang.mapNotNull { p ->
        if (p.ware!=w || rest==0) p else {
            val menge=minOf(p.menge,rest)
            rest-=menge
            if (menge==p.menge) null else p.copy(menge=p.menge-menge)
        }
    }
    require(rest==0)
    return copy(wareneingang=offen)
}

internal fun Buchung.liefere(w: Rohstoff, n: Int, id: SpielerId=s, ort: Int?=null) {
    val speicher=lager(id,ort)
    if (!lagerpruefungAmEnde) return ware(w,n,id,ort)
    require(n>0 && k.von(id).sumOf { it.bestand(w).toLong() } + n <= Int.MAX_VALUE)
    val frei=speicher.sumOf { it.platz-it.lager.values.sum() }
    if (frei>0) ware(w,minOf(n,frei),id,ort,lieferung=id==s)
    if (n<=frei) return
    val ziel=k.bau(requireNotNull(speicher.firstOrNull()) { "Kein Standort für die Lieferung." }.id)
    val posten=Handelslieferung(zug,w,n-frei)
    aendere(ziel.copy(wareneingang=ziel.wareneingang+posten))
}

internal fun Bau.aendereLager(w: Rohstoff, delta: Int, lieferung: Boolean=false): Bau {
    val frisch=frischGeliefert.getOrDefault(w,0)
    val neu=when {
        lieferung -> frischGeliefert+(w to frisch+delta)
        delta>=0 || frisch==0 -> frischGeliefert
        frisch<=-delta -> frischGeliefert-w
        else -> frischGeliefert+(w to frisch+delta)
    }
    return copy(lager=lager+(w to lager.getOrDefault(w,0)+delta),frischGeliefert=neu)
}

/** Bereits einsortierte Lieferungen dürfen der Produktion und älteren Eingängen
 * keinen Platz wegnehmen. Nur die noch nicht verbrauchte Menge erneut zuordnen. */
internal fun Buchung.lieferungenZurueckstellen() {
    for (lager in eigene.filter { it.frischGeliefert.isNotEmpty() }) {
        val ort=k.zugang(lager)
        val neu=k.bau(lager.id).copy(frischGeliefert=emptyMap())
        if (ort==null) {
            aendere(neu)
            continue
        }
        aendere(neu.copy(lager=neu.lager.mapValues { (w,n) -> n-lager.frischGeliefert.getOrDefault(w,0) }))
        val ziel=k.bau(ort.id)
        val posten=lager.frischGeliefert.map { (w,n) -> Handelslieferung(zug,w,n) }
        aendere(ziel.copy(wareneingang=ziel.wareneingang+posten))
    }
}

internal fun Buchung.wareneingangEinlagern() {
    // Erst alle fälligen Eingänge im Netz versorgen, auch bei mehreren Standorten.
    val orte=eigene.filter { it.wareneingang.isNotEmpty() }
    if (orte.isEmpty()) return
    for (ort in orte) aendere(ort.copy(wareneingang=emptyList()))
    val posten=orte.flatMap { ort -> ort.wareneingang.map { ort.id to it } }
    for ((id,p) in posten.sortedBy { it.second.zug }) {
        val frei=lager(s,id).sumOf { it.platz-it.lager.values.sum() }
        val menge=minOf(frei,p.menge)
        if (menge>0) ware(p.ware,menge,ort=id)
        val rest=p.menge-menge
        if (rest==0) continue
        if (p.zug==zug) {
            val ort=k.bau(id)
            aendere(ort.copy(wareneingang=ort.wareneingang+p.copy(menge=rest)))
        } else {
            val waren=ueberschuesse.getOrPut(id) { mutableMapOf() }
            waren[p.ware]=Math.addExact(waren.getOrDefault(p.ware,0),rest)
        }
    }
}
