package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

/** Nur der noch nicht aus dem Lager bezahlte Teil eines Auftrags. */
@Serializable
data class Ertragsbindung(val ort: Int?, val ware: Rohstoff, val menge: Int)

internal fun Buchung.bestaende(waren: Set<Rohstoff>, ort: Int?): Map<Rohstoff,Int> {
    val lager = lager(s,ort)
    return waren.associateWith { w ->
        if (w == Rohstoff.GOLD) {
            val quellen = if (ort == null) eigene.filterNot { it.zerstoert } else lager
            quellen.sumOf { it.bestand(w) } + reich.ueberhang
        } else lager.sumOf { it.bestand(w) + (ueberschuesse[it.id]?.get(w) ?: 0) }
    }
}

private fun Buchung.probe() = Buchung(z.copy(kapitel=k),eigenversorgung=eigenversorgung,
    stammverbrauch=stammverbrauch,betreuungskosten=betreuungskosten,
    stammverbrauchGrossmarkt=stammverbrauchGrossmarkt,netzversorgung=netzversorgung,
    lagerpruefungAmEnde=lagerpruefungAmEnde,lagerImBau=lagerImBau).apply { abrechnen() }

/** Der Lagerbestand steckt schon in der Prognose. Nur der Zuwachs ist zusätzlich verplanbar. */
fun SpielZustand.planbarerVorrat(waren: Set<Rohstoff>, ort: Int? = null): Map<Rohstoff,Int> {
    if (waren.isEmpty()) return emptyMap()
    return Buchung(this).planbarerVorrat(waren,ort)
}

internal fun Buchung.planbarerVorrat(waren: Set<Rohstoff>, ort: Int? = null): Map<Rohstoff,Int> {
    val jetzt = bestaende(waren,ort)
    val ende = try {
        probe().bestaende(waren,ort)
    } catch (_: IllegalArgumentException) {
        return jetzt
    }
    return jetzt.mapValues { (w,n) -> maxOf(n,ende.getValue(w)) }
}

/** Vor dem Bau prüfen, damit ein neues Gebäude seinen eigenen Bau nicht finanzieren kann. */
internal fun Buchung.verplane(kosten: Map<Rohstoff,Int>, ort: Int? = null) {
    val jetzt = bestaende(kosten.keys,ort)
    val rest = kosten.mapValues { (w,n) -> n - jetzt.getValue(w) }.filterValues { it > 0 }
    if (rest.isNotEmpty()) {
        val ende = probe().bestaende(rest.keys,ort)
        for (w in rest.keys) {
            val verfuegbar = maxOf(jetzt.getValue(w),ende.getValue(w))
            if (verfuegbar < kosten.getValue(w)) throw Rohstoffmangel(w,kosten.getValue(w),verfuegbar)
        }
        reich(reich.copy(vorgemerkt=reich.vorgemerkt + rest.map { (w,n) -> Ertragsbindung(ort,w,n) }))
    }
    for ((w,n) in kosten) ware(w,-minOf(n,jetzt.getValue(w)),ort=ort)
}

/** Zuerst noch nicht eingelagerte Ware desselben Netzes verbrauchen. */
internal fun Buchung.entnehme(ware: Rohstoff, menge: Int, ort: Int?) {
    var rest=menge
    if (ueberschuesse.isNotEmpty()) for (lager in lager(s,ort)) {
        val offen=ueberschuesse[lager.id] ?: continue
        val vorhanden=offen[ware] ?: continue
        val direkt=minOf(rest,vorhanden)
        offen[ware]=vorhanden-direkt
        rest-=direkt
        if (rest==0) return
    }
    ware(ware,-rest,ort=ort)
}

internal fun Buchung.verrechneBindungen() {
    for (posten in reich.vorgemerkt) {
        require(posten.ort == null || eigene.any { it.id == posten.ort }) {
            "Dieser Standort wird für bereits verplante Erträge benötigt."
        }
        entnehme(posten.ware,posten.menge,posten.ort)
    }
    if (reich.vorgemerkt.isNotEmpty()) reich(reich.copy(vorgemerkt=emptyList()))
}

internal fun Buchung.pruefeBindungen() {
    try {
        probe()
    } catch (e: Rohstoffmangel) {
        throw IllegalArgumentException("Die Änderung ist nicht möglich. Die Erträge sind bereits verplant.",e)
    }
}
