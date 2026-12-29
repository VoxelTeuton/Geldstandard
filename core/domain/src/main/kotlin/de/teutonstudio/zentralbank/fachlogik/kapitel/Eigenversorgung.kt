package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.DIESEL

internal class Eigenverbrauch {
    val versorgt = mutableSetOf<Int>()
    val laeufe = mutableMapOf<Int,Int>()
}

internal fun Buchung.transportkosten(b: Bau, ort: Bau): Int? {
    if (k.fahrten.none { it.nach==b.id && it.mittel==Fahrzeug.LKW }) return 0
    val feld = requireNotNull(b.feld)
    return lkwKosten(lkwLand(welt.gelaendefelder,welt.spezialfelder),requireNotNull(ort.ecke),listOf(feld))[feld]
}

private data class Lauf(val bau: Bau, val rezept: ProduktionsRezept, val diesel: Int)
private data class Versorgung(val bestand: Map<Rohstoff,Int>, val laeufe: List<Lauf> = emptyList()) {
    fun menge(w: Rohstoff) = bestand.getOrDefault(w,0)
    fun buche(w: Rohstoff, n: Int) = copy(bestand=bestand+(w to (menge(w)+n)))
}

/** Nur für den Eigenbedarf dürfen Zwischenprodukte ohne Lagerplatz direkt zum
 * nächsten Betrieb gehen. Unvollständige Ketten lassen den Ausgangsstand unverändert. */
private class Versorgungskette(
    val buchung: Buchung, val betriebe: List<Bau>, val anschluss: Map<Int,Bau>,
) {
    private val kosten = mutableMapOf<Int,Int?>()
    private val grenzen = betriebe.associate { it.id to buchung.k.laufzahl(it) }

    fun herstellen(stand: Versorgung, ware: Rohstoff, pfad: Set<Rohstoff> = emptySet()): Versorgung? {
        if (ware in pfad) return null
        for (b in betriebe) {
            if (ware !in b.typ.ertrag) continue
            val index = stand.laeufe.count { it.bau.id==b.id }
            val manuell = buchung.reich.manuell[b.id]
            if (index>=grenzen.getValue(b.id) || manuell!=null && index>=manuell.size) continue
            val diesel = if (index>0) 0 else kosten.getOrPut(b.id) {
                buchung.transportkosten(b,anschluss.getValue(b.id))
            } ?: continue
            if (stand.menge(DIESEL)<diesel) continue
            rezepte@for (rezept in b.typ.rezepte) {
                if (manuell!=null && rezept.zutat!=manuell[index]) continue
                var neu = if (diesel==0) stand else stand.buche(DIESEL,-diesel)
                for ((w,n) in rezept.verbrauch) {
                    while (neu.menge(w)<n) neu = herstellen(neu,w,pfad+ware) ?: continue@rezepte
                    neu = neu.buche(w,-n)
                }
                for ((w,n) in rezept.ertrag) neu = neu.buche(w,n)
                return neu.copy(laeufe=neu.laeufe+Lauf(b,rezept,diesel))
            }
        }
        return null
    }
}

/** Ein freier Lauf kann auch einem Nachbarort helfen, wenn für den eigenen
 * Standort nicht alle Fixkosten gedeckt sind. Das gilt nur für den Eigenbedarf. */
private fun Buchung.versorgeNetz(orte: List<Bau>, betriebe: List<Bau>, anschluss: Map<Int,Bau>,
                                 verbrauch: Eigenverbrauch, protokoll: Zugabrechnung?) {
    val start = orte.first()
    val lager = lager(s,start.id)
    val frei = lager.sumOf { it.platz-it.lager.values.sum() }
    val anfang = lager.flatMap { it.mitWareneingang().entries }.groupingBy { it.key }.fold(0) { n,posten -> n+posten.value }
    var rest = Versorgung(anfang)
    val gedeckt = orte.filter { ort ->
        val bedarf = fixkosten(ort)
        if (bedarf.any { (w,n) -> rest.menge(w)<n }) false else {
            for ((w,n) in bedarf) rest = rest.buche(w,-n)
            true
        }
    }
    if (frei>0 && gedeckt.size==orte.size) return

    fun versuchen(standorte: List<Bau>, aktiv: List<Bau>): Versorgung? {
        val kette = Versorgungskette(this,aktiv,anschluss)
        val bedarf = standorte.flatMap { fixkosten(it).entries }.groupingBy { it.key }.fold(0) { n,p -> n+p.value }
        var plan = Versorgung(anfang)
        for ((w,n) in bedarf) plan = plan.buche(w,-n)
        for (w in bedarf.keys) {
            while (plan.menge(w)<0) plan = kette.herstellen(plan,w) ?: return null
        }
        // Auch die letzte eingelagerte Ration soll ersetzbar sein, wenn z.B.
        // die zwei Getreide der Brauerei nicht gleichzeitig ins Lager passen.
        if (frei==0) for (w in bedarf.keys) {
            while (plan.menge(w)<anfang.getOrDefault(w,0)) plan = kette.herstellen(plan,w) ?: break
        }
        return plan
    }

    fun planen(standorte: List<Bau>): Versorgung? {
        if (!netzversorgung) {
            val ids = standorte.mapTo(mutableSetOf()) { it.id }
            return versuchen(standorte,betriebe.filter { anschluss[it.id]?.id in ids })
        }
        versuchen(standorte,betriebe)?.let { return it }
        // Wenn die Brauerei das knappe Getreide verbraucht, zuerst über Mühle und Bäcker planen.
        if (betriebe.none { it.typ==BauteilTyp.BAECKER } || betriebe.none { it.typ==BauteilTyp.BRAUEREI }) return null
        return versuchen(standorte,betriebe.sortedBy { it.typ==BauteilTyp.BRAUEREI })
    }

    var bezahlt = orte
    var plan = planen(orte)
    if (plan==null) {
        bezahlt = gedeckt
        val offen = orte-gedeckt.toSet()
        // Bei nur einem freien Lauf zuerst den Standort der Zutaten berücksichtigen.
        val quellen = betriebe.filter { it.typ==BauteilTyp.VIEHHOF || it.typ==BauteilTyp.ACKERBAU || it.typ==BauteilTyp.ANGLER }
            .mapTo(mutableSetOf()) { anschluss.getValue(it.id).id }
        for (ort in if (netzversorgung) offen.sortedBy { it.id !in quellen } else offen) {
            val probe = planen(bezahlt+ort) ?: continue
            bezahlt = bezahlt+ort
            plan = probe
        }
        if (plan==null) plan = planen(bezahlt)
    }
    val ergebnis = plan ?: return
    if (ergebnis.laeufe.isEmpty()) return
    val delta = ergebnis.bestand.mapValues { (w,n) -> n-anfang.getOrDefault(w,0) }
    for ((w,n) in delta) if (n<0) ware(w,n,ort=start.id)
    // Verbrauch aus dem Wareneingang schafft keinen freien Lagerplatz.
    var platz = lager(s,start.id).sumOf { it.platz-it.lager.values.sum() }
    // Was noch nicht passt, kann direkt an bereits geplante Abnehmer gehen.
    val uebrig = mutableMapOf<Rohstoff,Int>()
    for ((w,n) in delta) if (n>0) {
        val einlagern = minOf(n,platz)
        if (einlagern>0) ware(w,einlagern,ort=start.id)
        platz-=einlagern
        if (n>einlagern) uebrig[w]=n-einlagern
    }
    if (netzversorgung && uebrig.isNotEmpty()) ueberschuesse[start.id] = uebrig
    for (ort in bezahlt) verbrauch.versorgt+=ort.id
    for ((b,rezept,diesel) in ergebnis.laeufe) {
        verbrauch.laeufe[b.id]=verbrauch.laeufe.getOrDefault(b.id,0)+1
        if (protokoll==null) continue
        if (diesel>0) protokoll.diesel[b.id]=diesel
        if (netzversorgung || uebrig.isEmpty()) {
            protokoll.lauf(b,rezept)
            continue
        }
        // Alte Spielstände rechneten nur den tatsächlich eingelagerten Ertrag an.
        val ertrag = rezept.ertrag.mapValues { (w,n) ->
            val entfaellt = minOf(n,uebrig.getOrDefault(w,0))
            if (entfaellt>0) uebrig[w]=uebrig.getValue(w)-entfaellt
            n-entfaellt
        }.filterValues { it>0 }
        protokoll.lauf(b,rezept.copy(ertrag=ertrag))
    }
}

internal fun Buchung.eigenverbrauch(betriebe: List<Bau>, protokoll: Zugabrechnung?): Eigenverbrauch {
    val verbrauch = Eigenverbrauch()
    if (!eigenversorgung) return verbrauch
    val aktiv = betriebe.filter { !it.pausiert && it.erobert!=zug }
    val anschluss = aktiv.mapNotNull { b -> k.zugang(b)?.takeUnless { it.imBau }?.let { b.id to it } }.toMap()
    val orte = eigene.filter { it.ecke!=null && !it.imBau && (it.modern || standard!=Standard.FIAT) }
    val besucht = mutableSetOf<Int>()
    for (ort in orte) {
        if (ort.id in besucht) continue
        val netz = k.netz(ort)
        besucht.addAll(netz)
        versorgeNetz(orte.filter { it.id in netz },aktiv.filter { anschluss[it.id]?.id in netz },
            anschluss,verbrauch,protokoll)
    }
    protokoll?.eigenversorgung?.addAll(verbrauch.versorgt)
    return verbrauch
}

/** Nach Verarbeitung und Lieferungen können wieder Plätze frei sein. */
internal fun Buchung.ueberschuesseEinlagern() {
    for ((ort,waren) in ueberschuesse) {
        var frei = lager(s,ort).sumOf { (it.platz-it.lager.values.sum()).coerceAtLeast(0) }
        for ((w,n) in waren) {
            val menge = minOf(n,frei)
            if (menge>0) ware(w,menge,ort=ort)
            waren[w] = n-menge
            frei -= menge
        }
        waren.values.removeAll { it==0 }
    }
    ueberschuesse.values.removeAll { it.isEmpty() }
}
