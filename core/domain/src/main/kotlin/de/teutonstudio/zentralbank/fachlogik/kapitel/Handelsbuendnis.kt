package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.STAMM
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.KOHLE

fun Kapitelstand.handelspartner(a: SpielerId, b: SpielerId) =
    a != b && handelsbuendnisse.isNotEmpty() && SpielerPaar.aus(a,b) in handelsbuendnisse

fun Kapitelstand.handelspartner(ich: SpielerId) = reiche.keys.filter { handelspartner(ich,it) }

/** Nur die Zuleitung eines Ritters verfolgen. Das Lagernetz hinter dem ersten Standort zählt nie mit. */
fun Kapitelstand.handelsstandort(ziel: Fahrtziel): Bau? = when (ziel) {
    is Bau -> ziel.takeIf { it.ecke!=null && !it.zerstoert }
    is Truppe -> handelsbruecken[ziel.id]?.standort
}

internal fun Kapitelstand.pruefeHandelsziel(start: Fahrtziel, ziel: Fahrtziel) {
    require(handelspartner(start.besitzer,ziel.besitzer)) { "Dafür braucht ihr ein angenommenes Handelsbündnis." }
    require(handelsstandort(start)!=null && handelsstandort(ziel)!=null) {
        "Eine Handelslinie braucht auf beiden Seiten einen Standort oder einen angeschlossenen Ritter."
    }
}

/** Das Fahrzeug gehört immer dem Reich am Start, auch beim Abbruch durch die Gegenseite. */
internal fun Buchung.trenneHandelslinien(entfernen: (Fahrt,SpielerPaar)->Boolean) {
    if (k.handelsbuendnisse.isEmpty()) return
    val beendet = k.fahrten.filter { f ->
        val von = k.fahrtziel(f.von)?.besitzer ?: return@filter false
        val nach = k.fahrtziel(f.nach)?.besitzer ?: return@filter false
        von!=nach && entfernen(f,SpielerPaar.aus(von,nach))
    }
    if (beendet.isEmpty()) return
    for (f in beendet) if (f.mittel!=BAHN) fuhrpark(f.mittel,1,requireNotNull(k.fahrtziel(f.von)).besitzer)
    k=k.copy(fahrten=k.fahrten-beendet.toSet())
}

internal fun Buchung.beendeHandelsbuendnisse(paare: Set<SpielerPaar>) {
    if (k.handelsbuendnisse.none { it in paare }) return
    trenneHandelslinien { _,paar -> paar in paare }
    k=k.copy(handelsbuendnisse=k.handelsbuendnisse-paare)
}

/** Auch der Weg zur Ritterbrücke muss noch durchgehend befahrbar sein. */
internal fun Kapitelstand.kutschenabschnitt(welt: Spielkarte?, von: Fahrtziel, nach: Fahrtziel): Boolean {
    val start = requireNotNull(von.ecke)
    val ende = requireNotNull(nach.ecke)
    if (start==ende || start.gitterAbstand(ende)>von.kutschenradius+nach.kutschenradius+5) return false
    return welt==null || kutschenpfad(welt,Fahrt(von.id,nach.id,KUTSCHE)).isNotEmpty()
}

internal fun Kapitelstand.handelsstandorte(ich: SpielerId, welt: Spielkarte?): Set<Int> {
    if (handelsbuendnisse.none { it.enthaelt(ich) }) return emptySet()
    fun erreichbar(ziel: Fahrtziel): Boolean {
        var bruecke = handelsbruecken[ziel.id]
        while (bruecke!=null) {
            val von = bruecke.vorher?.ritter ?: bruecke.standort
            if (!kutschenabschnitt(welt,von,bruecke.ritter)) return false
            bruecke=bruecke.vorher
        }
        return true
    }
    val rabatt = mutableSetOf<Int>()
    for (f in fahrten) {
        val von=fahrtziel(f.von) ?: continue
        val nach=fahrtziel(f.nach) ?: continue
        if (ich!=von.besitzer && ich!=nach.besitzer || !handelspartner(von.besitzer,nach.besitzer)) continue
        val a=handelsstandort(von) ?: continue
        val b=handelsstandort(nach) ?: continue
        val ort=if (a.besitzer==ich) a else b
        if (ort.id in rabatt || a.imBau || b.imBau || blockiert(a) || blockiert(b)) continue
        val frei = when (f.mittel) {
            KUTSCHE -> standard!=Standard.FIAT && kutschenabschnitt(welt,von,nach) && erreichbar(von) && erreichbar(nach)
            BAHN -> a.modern && b.modern && f.weg.isNotEmpty()
            SEGELBOOT, FRACHTER -> a.hafen && b.hafen && f.weg.isNotEmpty() &&
                (f.mittel==FRACHTER || standard!=Standard.FIAT)
            else -> false
        }
        if (frei && !streckeGesperrt(f,a.besitzer) && !streckeGesperrt(f,b.besitzer)) rabatt+=ort.id
    }
    return rabatt
}

internal fun Standortkosten.mitHandelsrabatt(kurse: Map<Rohstoff,Bruch>): Standortkosten {
    val rabatt = when {
        bedarf.isEmpty() -> return this
        bedarf.keys.all { it in kurse } -> viertel(bedarf,kurse)
        STAMM in bedarf -> mapOf(STAMM to 1)
        KOHLE in bedarf -> mapOf(KOHLE to 1)
        else -> return this
    }
    val rest=bedarf.mapValues { (w,n) -> n-rabatt.getOrDefault(w,0) }.filterValues { it>0 }
    return copy(bedarf=rest,handelsrabatt=rabatt)
}

/** Kleinste ganze Warenkombination im Wert von mindestens einem Viertel des Korbs.
 * Bei gleichem Wert gewinnen weniger Einheiten, dann die feste Reihenfolge der Waren. */
private fun viertel(korb: Map<Rohstoff,Int>, kurse: Map<Rohstoff,Bruch>): Map<Rohstoff,Int> {
    val waren = korb.keys.sortedBy { korb.getValue(it) }
    val gesamt = waren.fold(Bruch.von(0)) { summe,w ->
        summe + kurse.getValue(w)*Bruch.von(korb.getValue(w).toLong())
    }
    val ziel = gesamt / Bruch.von(4)
    var besterWert = gesamt
    var beste = korb
    val auswahl = mutableMapOf<Rohstoff,Int>()
    fun suche(index: Int, wert: Bruch) {
        if (wert>=ziel) {
            if (wert<besterWert || wert==besterWert && auswahl.values.sum()<beste.values.sum()) {
                besterWert=wert
                beste=auswahl.toMap()
            }
            return
        }
        if (index==waren.size) return
        val ware=waren[index]
        val preis=kurse.getValue(ware)
        var summe=wert
        for (n in 0..korb.getValue(ware)) {
            if (n>0) auswahl[ware]=n
            suche(index+1,summe)
            if (summe>=ziel) break
            summe+=preis
        }
        auswahl.remove(ware)
    }
    suche(0,Bruch.von(0))
    return beste
}
