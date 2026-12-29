package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlin.math.abs

/** Kartenkanten sind ungerichtet. Den Verlauf einmal ab dem tatsächlichen Start auflösen. */
internal fun List<KartenKante>.routenEcken(start: KartenEcke?): List<KartenEcke>? {
    if (start == null || isEmpty()) return null
    return runningFold(start) { ort, kante ->
        when (ort) {
            kante.anfang -> kante.ende
            kante.ende -> kante.anfang
            else -> return null
        }
    }
}

internal fun List<KantenObjektAuflage>.landwege() = asSequence().filter { it.istLandfahrt }
    .flatMapTo(hashSetOf()) { it.bewegungsRoute }

/** Ein gemeinsamer Stützpunkt pro Ecke, auch bei Gegenverkehr. Die Kanten der Partie bleiben erhalten. */
internal class Fahrpfade(
    kanten: List<KantenObjektAuflage>,
    weitere: List<Frachtpfad>,
    haefen: Set<KartenEcke>,
) {
    val enden = haefen.toMutableSet()
    val seewege = mutableSetOf<KartenKante>()
    val landwege = kanten.landwege()
    private val durchfahrt = mutableSetOf<KartenEcke>()
    private val fest = mutableSetOf<KartenEcke>()
    private val nachbarn: Map<KartenEcke, List<KartenEcke>>

    init {
        fun seeweg(route: List<KartenKante>) {
            seewege.addAll(route)
            for (i in 1..route.lastIndex) {
                val (a, b) = route[i - 1]
                val k = route[i]
                durchfahrt += if (a == k.anfang || a == k.ende) a else b
            }
        }
        for (objekt in kanten) {
            val route = objekt.bewegungsRoute
            when {
                objekt.typ.form == SpielObjektForm.SCHIENE -> {
                    fest += objekt.position.anfang
                    fest += objekt.position.ende
                }
                objekt.typ.form == SpielObjektForm.FRACHTSCHIFF -> seeweg(route.ifEmpty { listOf(objekt.position) })
            }
            if (route.isNotEmpty()) objekt.routenStart?.let {
                enden += it
                enden += route.routenEnde(it)
            }
        }
        for (pfad in weitere) {
            seeweg(pfad.kanten)
            enden += pfad.start
            enden += pfad.ziel
        }
        nachbarn = (seewege + landwege).anschluesse()
        // Vor einem Kai muss die Anfahrt in der Achse des Stegs bleiben.
        for (hafen in haefen) fest.addAll(nachbarn[hafen].orEmpty())
    }

    /** Ein Zwischenhalt einer fremden Linie ist für die durchfahrenden Schiffe weiterhin Küste. */
    fun <P> kuestenpunkte(
        istLand: (DreieckPosition) -> Boolean,
        versatz: (KartenEcke, KartenEcke, KartenEcke) -> P,
    ): Map<KartenEcke, P> = buildMap {
        for (e in durchfahrt) {
            val (a, b) = seeseite(e, istLand) ?: continue
            put(e, versatz(a, e, b))
        }
    }

    /** Nur auf offener See begradigen. An Land folgt jede Linie den Feldkanten. */
    fun <P> begradigen(
        istLand: (DreieckPosition) -> Boolean,
        mittel: (KartenEcke, KartenEcke, KartenEcke) -> P,
    ): Map<KartenEcke, P> = buildMap {
        for ((e, arme) in nachbarn) {
            if (arme.size != 2 || e in enden || e in fest) continue
            val (a, b) = arme
            fun weiter(n: KartenEcke) = nachbarn[n]?.singleOrNull { it != e }
            if (!zickzack(weiter(a), a, e, b, weiter(b))) continue
            if (KartenKante.zwischen(a,e) !in seewege || KartenKante.zwischen(e,b) !in seewege) continue
            if (angrenzendeFelder(e).any { istLand(it.zu3DPosition()) }) continue
            put(e, mittel(a, e, b))
        }
    }
}

/**
 * Die Mitte des zusammenhängenden Wasserfächers zeigt von der Küste weg.
 * Nur Kanten mit Wasser auf beiden Seiten zählen. Bei drei oder vier
 * Ausfahrten liegen die beiden äußeren direkt neben dem Land.
 */
private fun seeseite(
    e: KartenEcke,
    istLand: (DreieckPosition) -> Boolean,
    von: KartenEcke? = null,
    nach: KartenEcke? = null,
    kriegsschiff: Boolean = false,
): Pair<KartenEcke, KartenEcke>? {
    val felder = angrenzendeFelder(e)
    val wasser = felder.filterNot { istLand(it.zu3DPosition()) }
    if (wasser.size == felder.size) return null
    val paare = wasser.map { it.ecken().filterNot { n -> n == e } }
    fun doppelt(kanten: List<List<KartenEcke>>) =
        kanten.flatten().groupingBy { it }.eachCount().filterValues { it == 2 }.keys
    val frei = doppelt(paare)
    // Kriegsschiffe dürfen auch direkt auf einer Küstenkante fahren.
    // Bei gemischten Märschen bleiben die Landung und der Landweg unverändert.
    if (!kriegsschiff && von != null && (von !in frei || nach !in frei)) return null
    if (frei.isEmpty()) {
        val bucht = paare.singleOrNull() ?: return null
        return bucht.first() to bucht.last()
    }
    val mitte = if (frei.size <= 2) frei else doppelt(paare.filter { frei.containsAll(it) })
    if (mitte.isEmpty()) return null
    return mitte.first() to mitte.last()
}

internal fun SpielbrettGeometrie.kuestenpunkt(a: KartenEcke, e: KartenEcke, b: KartenEcke) =
    requireNotNull(punkt(e)) * .3f + pfadMitte(a, e, b) * .7f

internal fun kugelKuestenpunkt(a: KartenEcke, e: KartenEcke, b: KartenEcke) =
    (Kugelnetz.punkt(e) * .3 + kugelPfadMitte(a, e, b) * .7).normiert()

private fun zickzack(vor: KartenEcke?, a: KartenEcke, e: KartenEcke, b: KartenEcke, nach: KartenEcke?): Boolean {
    val kurve = richtungswechsel(a, e, b)
    return kurve != 0 && (vor != null && richtungswechsel(vor, a, e) == -kurve ||
        nach != null && richtungswechsel(e, b, nach) == -kurve)
}

private fun richtungswechsel(a: KartenEcke, e: KartenEcke, b: KartenEcke): Int {
    if (!e.kugel) {
        val kreuz = (e.x-a.x)*(b.y-e.y) - (e.y-a.y)*(b.x-e.x)
        return kreuz.compareTo(0)
    }
    // Auf der Kugel in der lokalen Tangentialebene messen. Die Dreiecke sind
    // leicht verzerrt, daher kleine Abweichungen von der Geraden ignorieren.
    val p = Kugelnetz.punkt(e)
    val ein = p - Kugelnetz.punkt(a)
    val aus = Kugelnetz.punkt(b) - p
    val sinus = ((ein kreuz aus) mal p) / (ein.laenge() * aus.laenge())
    return if (abs(sinus) < .4) 0 else sinus.compareTo(0.0)
}

// Das Mittel der beiden angrenzenden Kantenmitten hebt den seitlichen
// Ausschlag eines regelmäßigen Zickzacks in einem Schritt auf.
internal fun SpielbrettGeometrie.pfadMitte(a: KartenEcke, e: KartenEcke, b: KartenEcke): BrettPunkt =
    requireNotNull(punkt(e)) * .5f + (requireNotNull(punkt(a)) + requireNotNull(punkt(b))) * .25f

internal fun kugelPfadMitte(a: KartenEcke, e: KartenEcke, b: KartenEcke): Kugelpunkt =
    (Kugelnetz.punkt(e) * 2.0 + (Kugelnetz.punkt(a) + Kugelnetz.punkt(b))).normiert()

internal fun List<DreieckAuflage>.pfadLand() = asSequence().filter { it.ebene == AuflagenEbene.LAND }
    .mapTo(hashSetOf()) { it.position }

internal data class KugelFahrpunkte(val land: Map<KartenEcke, Kugelpunkt>, val see: Map<KartenEcke, Kugelpunkt>)

internal fun Spielbrett3DModell.kugelFahrpunkte(): KugelFahrpunkte {
    val haefen = eckObjekte.filter { it.typ.form == SpielObjektForm.HAFEN || it.typ.form == SpielObjektForm.GROSSHAFEN }
        .mapTo(hashSetOf()) { it.position }
    val land by lazy { auflagen.pfadLand() }
    val pfade = Fahrpfade(kantenObjekte, weitereFrachtpfade, haefen)
    val punkte = pfade.begradigen({ it in land }, ::kugelPfadMitte)
    val kueste = pfade.kuestenpunkte({ it in land }, ::kugelKuestenpunkt)
    return KugelFahrpunkte(punkte, if (kueste.isEmpty()) punkte else punkte + kueste)
}

/** Befehle behalten jeden Schritt und beide Zielpunkte. Auf offener See
 * sind die Pfeile zwischen den Schritten wie die Schiffsroute ausgerichtet. */
internal fun <P> Marschweg.seemarsch(
    istLand: (DreieckPosition) -> Boolean,
    punkt: (KartenEcke) -> P,
    mittel: (KartenEcke, KartenEcke, KartenEcke) -> P,
    kueste: (KartenEcke, KartenEcke, KartenEcke) -> P,
): List<P> = ecken.mapIndexed { i, e ->
    if (i == 0 || i == ecken.lastIndex) return@mapIndexed punkt(e)
    val a = ecken[i - 1]
    val b = ecken[i + 1]
    val ausfahrt = seeseite(e, istLand, a, b, kriegsschiff)
    if (ausfahrt != null) return@mapIndexed kueste(ausfahrt.first, e, ausfahrt.second)
    if (zickzack(ecken.getOrNull(i - 2), a, e, b, ecken.getOrNull(i + 2)) &&
        angrenzendeFelder(e).none { istLand(it.zu3DPosition()) }) mittel(a, e, b) else punkt(e)
}
