package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

/** Der Ritter vermittelt stets zum ursprünglichen Lager. Er hat keinen eigenen Bestand. */
data class Handelsbruecke(val ritter: Truppe, val standort: Bau, val vorher: Handelsbruecke?)

fun Kapitelstand.fahrtziel(id: Int): Fahrtziel? = bauten.find { it.id==id }
    ?: truppen.find { it.id==id && it.mittel==RITTER }

internal fun Kapitelstand.berechneHandelsbruecken(): Map<Int,Handelsbruecke> {
    if (fahrten.isEmpty() || standard==Standard.FIAT || truppen.none { it.mittel==RITTER }) return emptyMap()
    val ritter=truppen.filter { it.mittel==RITTER }.associateBy { it.id }
    // Die erste eigene Fahrt zum Ritter ist seine Zuleitung. Spätere Querverbindungen
    // dürfen weder sein Lager wechseln noch beim Lösen den ganzen Ast abtrennen.
    val linien=fahrten.filter { f ->
        val ziel=ritter[f.nach]
        f.mittel==KUTSCHE && ziel!=null && fahrtziel(f.von)?.besitzer==ziel.besitzer
    }.distinctBy { it.nach }.groupBy { it.von }
    if (linien.isEmpty()) return emptyMap()
    val offen=ArrayDeque<Handelsbruecke>()
    val aktiv=linkedMapOf<Int,Handelsbruecke>()
    fun anschliessen(standort: Bau, vorher: Handelsbruecke?) {
        val von=vorher?.ritter?.id ?: standort.id
        for (f in linien[von].orEmpty()) {
            val t=ritter.getValue(f.nach)
            if (t.besitzer!=standort.besitzer || t.id in aktiv) continue
            val bruecke=Handelsbruecke(t,standort,vorher)
            aktiv[t.id]=bruecke
            offen.add(bruecke)
        }
    }
    for (ort in bauten) if (ort.ecke!=null && ort.id in linien) anschliessen(ort,null)
    while (offen.isNotEmpty()) {
        val vorher=offen.removeFirst()
        anschliessen(vorher.standort,vorher)
    }
    return aktiv
}

fun Kapitelstand.istZuleitung(f: Fahrt): Boolean {
    val bruecke=handelsbruecken[f.nach] ?: return false
    return f.mittel==KUTSCHE && f.von==(bruecke.vorher?.ritter?.id ?: bruecke.standort.id)
}

fun Kapitelstand.ritterring(b: Bau): Handelsbruecke? = handelsbruecken.values.firstOrNull {
    it.ritter.besitzer==b.besitzer && b.feld!=null && it.ritter.ecke in b.feld.ecken()
}

/** Die Zuleitung und alle davon abhängigen Fahrten fallen gemeinsam weg.
 * Vor dem Entfernen gefallener Ritter buchen, damit die Fahrzeuge dem richtigen Reich zufallen. */
internal fun Buchung.trenneHandelsbruecken(ids: Set<Int>) {
    if (ids.isEmpty() || k.handelsbruecken.isEmpty()) return
    val getrennt=ids.intersect(k.handelsbruecken.keys).toMutableSet()
    if (getrennt.isEmpty()) return
    // Die Breitensuche liefert Eltern vor ihren Kindern.
    for ((id,bruecke) in k.handelsbruecken) {
        if (bruecke.vorher?.ritter?.id in getrennt) getrennt+=id
    }
    val (beendet,aktiv)=k.fahrten.partition { it.mittel==KUTSCHE && (it.von in getrennt || it.nach in getrennt) }
    for ((wer,fahrten) in beendet.groupBy { requireNotNull(k.fahrtziel(it.von)).besitzer }) {
        fuhrpark(KUTSCHE,fahrten.size,wer)
        val r=k.reiche.getValue(wer)
        if (r.offen.isNotEmpty()) reich(r.copy(offen=r.offen-fahrten.map { it.nach }.toSet()),wer)
    }
    k=k.copy(fahrten=aktiv)
}

internal fun Buchung.trenneStandort(id: Int) {
    trenneHandelslinien { f,_ -> f.von==id || f.nach==id }
    val angeschlossen=k.handelsbruecken.values.filter { it.standort.id==id }
    trenneHandelsbruecken(angeschlossen.mapTo(mutableSetOf()) { it.ritter.id })
}
