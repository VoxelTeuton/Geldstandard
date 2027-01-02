package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.*

internal data class Kugelfront(
    val linien: List<Kugellinie> = emptyList(),
    val schraffur: List<Kugelschraffur> = emptyList(),
)

internal data class Kugelschraffur(val mitte: Kugelpunkt, val rand: List<Kugelpunkt>) {
    fun sichtbar(auge: Kugelpunkt) = rand.all { (it mal auge) > (it mal it) }
}

/** Die gleichen Bögen wie auf dem ebenen Brett, in Weltkoordinaten geglättet und
 * auf den Globus zurückgelegt. So gibt es an Polen und Kartennähten keinen Sprung. */
internal fun Kugelboden.kugelfront(modell: Spielbrett3DModell, lage: MilitaerLage): Kugelfront {
    val radius = netz.radius.toDouble()
    val linien = mutableListOf<Kugellinie>()
    val schraffur = mutableListOf<Kugelschraffur>()
    fun ort(e: KartenEcke) = Kugelnetz.punkt(e) * radius
    fun linie(a: Kugelpunkt, b: Kugelpunkt, farbe: Color) {
        linien += Kugellinie(a, b, farbe, 4f, front = true)
    }
    for (front in frontverlaeufe(modell, lage.kriege, lage.runde, lage.daten, lage.kapitel, land.keys)) {
        val rand = mutableMapOf<KartenKante, List<Kugelpunkt>>()
        val farben = mutableMapOf<KartenKante, Color>()
        val ecken = mutableMapOf<KartenEcke, MutableSet<Kugelpunkt>>()
        for ((spieler, kanten) in front.grenzen.groupBy { it.spieler }) {
            val farbe = lage.farbe(spieler)
            val seite = kanten.first().kante.let { (ort(it.anfang) - ort(it.ende)).laenge() }
            val boegen = frontboegen(kanten, seite, ::ort,
                { KartenOrt.Feld(it).kugelMitte() * radius })
            for ((kante, _, _, kontakt) in kanten) {
                val pfad = boegen.getValue(kante).map { it.normiert() * radius }
                pfad.zipWithNext { a,b -> linie(a,b,farbe) }
                if (!kontakt) {
                    rand[kante] = pfad
                    farben[kante] = farbe
                    ecken.getOrPut(kante.anfang) { mutableSetOf() } += pfad.first()
                    ecken.getOrPut(kante.ende) { mutableSetOf() } += pfad.last()
                }
            }
        }
        // Die Schraffur folgt den verschobenen Ecken und exakt denselben Bögen.
        // Ein Fächer je Dreieck lässt Inseln und Meere auch bei langen Fronten frei.
        val knoten = ecken.mapValues { (_,punkte) ->
            punkte.singleOrNull() ?: (punkte.reduce(Kugelpunkt::plus).normiert() * radius)
        }
        fun punkt(e: KartenEcke) = knoten[e] ?: ort(e)
        for (feld in front.niemandsland) {
            val e = feld.ecken()
            // Treffen sich die beiden Farben an einer Gitterecke, haben sie nach
            // dem Glätten zwei verschiedene Enden. Beide gehören zum Umriss.
            val umriss = buildSet {
                for (i in e.indices) {
                    val a = e[i]
                    val b = e[(i+1)%3]
                    val kante = KartenKante.zwischen(a,b)
                    val pfad = rand[kante]
                    if (pfad == null) {
                        add(punkt(a))
                        add(punkt(b))
                    } else addAll(if (kante.anfang == a) pfad else pfad.asReversed())
                }
            }.toList()
            val mitte = e.map(::punkt).reduce(Kugelpunkt::plus).normiert() * radius
            schraffur += Kugelschraffur(mitte, umriss)
        }
        // Freie Ufer zwischen zwei Frontenden teilen sich deren Farben.
        for (weg in randwege(front.niemandsland)) {
            val farbe = weg.map { (a,b) -> farben[KartenKante.zwischen(a,b)] }
            val start = farbe.indexOfFirst { it != null }
            if (start < 0) {
                for ((a,b) in weg) {
                    val mitte = (punkt(a)+punkt(b))*.5
                    val kante = rand.minByOrNull { (_,pfad) -> ((pfad.first()+pfad.last())*.5-mitte).laenge() }
                    if (kante != null) linie(punkt(a),punkt(b),farben.getValue(kante.key))
                }
                continue
            }
            var vorher = start
            for (i in start+1..start+weg.size) {
                val rechts = farbe[i%weg.size] ?: continue
                val links = requireNotNull(farbe[vorher%weg.size])
                for (j in vorher+1 until i) {
                    val (von,nach) = weg[j%weg.size]
                    val a = punkt(von)
                    val b = punkt(nach)
                    if (2*j == vorher+i && links != rechts) {
                        val mitte = (a+b).normiert() * radius
                        linie(a,mitte,links)
                        linie(mitte,b,rechts)
                    } else linie(a,b,if (2*j < vorher+i) links else rechts)
                }
                vorher = i
            }
        }
    }
    return Kugelfront(linien,schraffur)
}
