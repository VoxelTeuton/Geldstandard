package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenKante
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.ceil

internal const val FRACHTER_LAENGE = .65f
private const val HALBE_ANLEGESTRECKE = .08f
private const val BOGENRADIUS = .18f
private const val SPURABSTAND = HALBE_ANLEGESTRECKE + BOGENRADIUS
private const val LIEGEZEIT_MS = 1_200
internal const val SEE_MS_PRO_EINHEIT = 720f
private const val RAMPE_MS = 800f

internal fun List<KartenKante>.routenEnde(start: KartenEcke): KartenEcke {
    val letzte = lastOrNull() ?: return start
    val davor = getOrNull(lastIndex - 1)
    val vorwaerts = if (davor == null) letzte.anfang == start
        else letzte.anfang == davor.anfang || letzte.anfang == davor.ende
    return if (vorwaerts) letzte.ende else letzte.anfang
}

/** Zwei Frachter desselben Anlegers sollen beim Öffnen der Karte nicht übereinanderliegen. */
internal fun zeitversetzteFrachter(kanten: List<KantenObjektAuflage>): Set<String> {
    val abfahrten = mutableSetOf<Pair<KartenEcke, KartenKante>>()
    val ankuenfte = mutableSetOf<Pair<KartenEcke, KartenKante>>()
    val versetzt = mutableSetOf<String>()
    for (schiff in kanten.filter { it.typ.form == SpielObjektForm.FRACHTSCHIFF }.sortedBy { it.objektId }) {
        val id = schiff.objektId ?: continue
        val start = schiff.routenStart ?: continue
        val route = schiff.bewegungsRoute
        if (route.isEmpty() || schiff.typ.zustand == ObjektDarstellungsZustand.VERLASSEN) continue
        val ziel = route.routenEnde(start)
        val abfahrt = start to route.first()
        val ankunft = ziel to route.last()
        if (abfahrt in abfahrten || ankunft in ankuenfte) versetzt += id
        else {
            abfahrten += abfahrt
            ankuenfte += ankunft
        }
    }
    return versetzt
}

internal data class Schiffsposition(val ort: BrettPunkt, val drehung: Float, val tangente: BrettPunkt)

internal class Fahrabschnitt(
    val kante: KartenKante,
    val hin: List<Gleispunkt>,
    val zurueck: List<Gleispunkt>,
)

/** Die zurückgelegte Strecke bestimmt den Ort. Die Tangente zeigt immer zum Bug. */
internal class Fahrspur(val punkte: List<Gleispunkt>) : Zugspur {
    private val strecke = FloatArray(punkte.size).apply {
        for (i in 1 until size) {
            val delta = punkte[i].ort - punkte[i - 1].ort
            this[i] = this[i - 1] + hypot(delta.x, delta.z)
        }
    }
    override val laenge = strecke.last()

    fun punkt(abstand: Float): Gleispunkt {
        val weg = abstand.coerceIn(0f, laenge)
        val index = strecke.binarySearch(weg)
        return if (index >= 0) punkte[index] else {
            val i = -index - 1
            val a = punkte[i - 1]
            val b = punkte[i]
            val t = (weg - strecke[i - 1]) / (strecke[i] - strecke[i - 1])
            Gleispunkt(a.ort + (b.ort - a.ort) * t, a.tangente * (1f - t) + b.tangente * t)
        }
    }

    fun position(anteil: Float): Schiffsposition {
        val punkt = punkt(anteil * laenge)
        val kurs = atan2(-punkt.tangente.z, punkt.tangente.x)
        return Schiffsposition(punkt.ort, Math.toDegrees(kurs.toDouble()).toFloat(), punkt.tangente.einheit())
    }
}

internal class Frachtschifffahrt(val abschnitte: List<Fahrabschnitt>, val pendelt: Boolean, durchgehend: Boolean = false) {
    private val liegezeit = if (durchgehend) 0 else LIEGEZEIT_MS
    private val anfahrt = if (durchgehend) 0f else RAMPE_MS
    val hin = Fahrspur(abschnitte.flatMapIndexed { i, teil -> if (i == 0) teil.hin else teil.hin.drop(1) })
    val zurueck = Fahrspur(abschnitte.asReversed().flatMapIndexed { i, teil ->
        if (i == 0) teil.zurueck else teil.zurueck.drop(1)
    })
    val hinMillis = hin.dauerMitHalt()
    val dauerMillis = hinMillis + zurueck.dauerMitHalt()

    // Anfahren und Bremsen bei im Mittel halber Fahrt kosten zusammen eine Rampenzeit.
    private fun Fahrspur.dauerMitHalt(): Int {
        val marschzeit = laenge * SEE_MS_PRO_EINHEIT
        return liegezeit + ceil(marschzeit + min(anfahrt, marschzeit)).toInt()
    }

    fun position(zeitMillis: Float, zeitversetzt: Boolean = false): Schiffsposition {
        if (!pendelt) return hin.position(0f)
        val zeit = (zeitMillis + if (zeitversetzt) hinMillis else 0) % dauerMillis
        val spur = if (zeit < hinMillis) hin else zurueck
        val t = zeit - (if (zeit < hinMillis) 0 else hinMillis) - liegezeit
        if (t <= 0f) return spur.position(0f)
        val marschzeit = spur.laenge * SEE_MS_PRO_EINHEIT
        val rampe = min(anfahrt, marschzeit)
        val rest = marschzeit + rampe - t
        val wegzeit = when {
            rest <= 0f -> return spur.position(1f)
            t < rampe -> t * t / (2 * rampe)
            rest < rampe -> marschzeit - rest * rest / (2 * rampe)
            else -> t - rampe / 2
        }
        return spur.position(wegzeit / marschzeit)
    }
}

/** Die Gerade vor dem Stegkopf verbindet zwei Viertelkreise. In ihrer Mitte
 * hält der Frachter und fährt anschließend mit unverändertem Kurs weiter. */
private fun abfahrt(ort: BrettPunkt, richtung: BrettPunkt, seite: Float, mittig: Boolean): List<Gleispunkt> {
    val quer = richtung.quer() * seite
    val start = ort + quer * HALBE_ANLEGESTRECKE
    val mitte = ort + richtung * BOGENRADIUS
    val ende = mitte + quer * SPURABSTAND
    val hebel = BOGENRADIUS * .552285f
    val bogen = listOf(Gleispunkt(ort, quer)) +
        bezierKurve(start, start + quer * hebel, ende - richtung * hebel, ende, 10)
    if (!mittig) return bogen
    // Vor dem nächsten Pfeiler muss auch der Bug wieder in der Durchfahrt liegen.
    val ziel = mitte + richtung * .32f
    return bogen + bezierKurve(ende, ende + richtung * .12f, ziel - richtung * .12f, ziel, 16).drop(1)
}

internal fun KantenObjektAuflage.frachtschifffahrt(
    geometrie: SpielbrettGeometrie,
    plan: Gleisplan,
    gesamteRoute: Boolean = false,
    durchgehend: Boolean = false,
): Frachtschifffahrt? {
    fun kai(ecke: KartenEcke, kante: KartenKante) =
        plan.stationen[ecke]?.kais?.firstOrNull { it.kante == kante }

    val route = bewegungsRoute.ifEmpty { listOf(position) }
    val start = routenStart ?: when {
        kai(position.anfang, position) != null -> position.anfang
        kai(position.ende, position) != null -> position.ende
        else -> return null
    }
    val pendelt = bewegungsRoute.isNotEmpty() && typ.zustand != ObjektDarstellungsZustand.VERLASSEN
    if (!pendelt && !gesamteRoute && kai(start, route.first()) == null) return null
    return seeweg(geometrie, plan, route, start, pendelt, amSteg = typ.modellAsset == SpielbrettModellAsset.SEGELBOOT,
        durchgehend = durchgehend)
}

internal fun seeweg(
    geometrie: SpielbrettGeometrie,
    plan: Gleisplan,
    route: List<KartenKante>,
    start: KartenEcke,
    pendelt: Boolean = true,
    amSteg: Boolean = false,
    durchgehend: Boolean = false,
): Frachtschifffahrt? {
    if (route.isEmpty()) return null
    var ecke = start
    val orte = mutableListOf(geometrie.punkt(start) ?: return null)
    for ((index, kante) in route.withIndex()) {
        ecke = when (ecke) {
            kante.anfang -> kante.ende
            kante.ende -> kante.anfang
            else -> return null
        }
        val innen = if (index == route.lastIndex) null else plan.seepunkte[ecke]
        orte += innen ?: geometrie.punkt(ecke) ?: return null
    }
    fun anleger(ecke: KartenEcke, kante: KartenKante, punkt: BrettPunkt): BrettPunkt {
        // Am einfachen Steg fehlt ein Kai. Das Boot wendet noch auf der Wasserkante.
        if (amSteg) {
            val richtpunkt = if (ecke == start) orte[1] else orte[orte.lastIndex - 1]
            return punkt + (richtpunkt - punkt).einheit() * .9f
        }
        val kai = plan.stationen[ecke]?.kais?.firstOrNull { it.kante == kante } ?: return punkt
        return punkt + kai.richtung * kai.liegeabstand
    }
    orte[0] = anleger(start, route.first(), orte.first())
    orte[orte.lastIndex] = anleger(ecke, route.last(), orte.last())
    val mittig = route.size > 1 && route.any { plan.strecken[it]?.brueckenmitte != null }

    // Beide Kanten erhalten je eine Hälfte desselben Gleisbogens.
    fun spur(p: List<BrettPunkt>): List<List<Gleispunkt>> {
        val teile = mutableListOf<List<Gleispunkt>>()
        var anfang = abfahrt(p.first(), (p[1] - p.first()).einheit(), 1f, mittig)
        for (i in 1 until p.lastIndex) {
            val richtung = (p[i] - p[i - 1]).einheit()
            fun platz(j: Int): Float {
                if (j != 0 && j != p.lastIndex) return bogenPlatz(p[i], p[j])
                // Am Anleger beansprucht nur das Wendemanöver den restlichen Abschnitt.
                val d = p[i] - p[j]
                return hypot(d.x, d.z) - BOGENRADIUS - (if (mittig) .32f else 0f) - .01f
            }
            val abstand = minOf(if (mittig) .32f else .68f, platz(i - 1), platz(i + 1))
            val bogen = bezierBogen(p[i - 1], p[i], p[i + 1], abstand)
                .ifEmpty { listOf(Gleispunkt(p[i], richtung)) }
            val kurve = if (mittig) bogen else bogen.map { it.copy(ort = it.versetzt(0f, SPURABSTAND)) }
            val halb = kurve.size / 2
            teile += anfang + kurve.take(halb + 1)
            anfang = kurve.drop(halb)
        }
        val ziel = abfahrt(p.last(), (p[p.lastIndex - 1] - p.last()).einheit(), -1f, mittig)
        teile += anfang + ziel.asReversed().map { it.umgekehrt() }
        return teile
    }
    val hin = spur(orte)
    val zurueck = spur(orte.asReversed()).asReversed()
    return Frachtschifffahrt(route.mapIndexed { i, k -> Fahrabschnitt(k, hin[i], zurueck[i]) }, pendelt, durchgehend)
}
