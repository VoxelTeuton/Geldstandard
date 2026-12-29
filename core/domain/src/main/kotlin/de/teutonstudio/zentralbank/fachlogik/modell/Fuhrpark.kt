package de.teutonstudio.zentralbank.fachlogik.modell

import java.util.PriorityQueue
import kotlinx.serialization.Serializable

@Serializable
enum class Lokantrieb { DAMPF, DIESEL }

@Serializable
data class LkwFahrt(val ziel: KartenFeld, val diesel: Int)

@Serializable
data class Fuhrpark(
    val antrieb: Lokantrieb = Lokantrieb.DAMPF,
    val lastkraftwagen: Int = 0,
    val fahrten: List<LkwFahrt> = emptyList(),
) {
    companion object {
        const val STAHL_PRO_LKW = 2
    }

    fun bedarf(grund: Map<Rohstoff, Int>): Map<Rohstoff, Int> {
        if (antrieb == Lokantrieb.DAMPF && fahrten.isEmpty()) return grund
        val mengen = grund.toMutableMap()
        val lok = if (antrieb == Lokantrieb.DIESEL) 2 * (mengen.remove(Rohstoff.KOHLE) ?: 0) else 0
        val diesel = lok + fahrten.sumOf { it.diesel }
        if (diesel > 0) mengen[Rohstoff.DIESEL] = diesel
        return mengen
    }
}

/** Ein Auftrag enthält nur Ziele. Die Kosten ermittelt der Host aus der Karte. */
@Serializable
data class Standortplan(
    val ort: KartenEcke,
    val antrieb: Lokantrieb,
    val abFolgezug: Boolean = false,
    val ziele: List<KartenFeld> = emptyList(),
)

@Serializable
data class LkwZiel(val feld: KartenFeld, val typ: BauteilTyp)

/** Die erste Landfläche zählt mit. Jede weitere kostet einen Diesel, eine
 * gemeinsame Kante zweier Gebirgsfelder stattdessen drei. */
fun lkwKosten(
    land: Map<KartenFeld, GelaendeTyp>, start: KartenEcke, ziele: Collection<KartenFeld>,
): Map<KartenFeld, Int> = lkwSuche(land, start, ziele, null)

/** Die Darstellung folgt den Übergängen derselben günstigsten Landroute wie die Dieselabrechnung. */
fun lkwWege(
    land: Map<KartenFeld, GelaendeTyp>, start: KartenEcke, ziele: Collection<KartenFeld>,
): Map<KartenFeld, List<KartenKante>> {
    val davor = mutableMapOf<KartenFeld, KartenFeld>()
    val erreichbar = lkwSuche(land, start, ziele, davor)
    return erreichbar.keys.associateWith { ziel ->
        generateSequence(ziel) { davor[it] }.toList().asReversed().zipWithNext { a, b ->
            a.kanten().first { it in b.kanten() }
        }
    }
}

private fun lkwSuche(
    land: Map<KartenFeld, GelaendeTyp>, start: KartenEcke, ziele: Collection<KartenFeld>,
    davor: MutableMap<KartenFeld, KartenFeld>?,
): Map<KartenFeld, Int> {
    val offen = ziele.toMutableSet()
    if (offen.isEmpty()) return emptyMap()
    val kosten = mutableMapOf<KartenFeld, Int>()
    val rand = PriorityQueue(compareBy<LkwFahrt> { it.diesel })
    fun besuche(feld: KartenFeld, diesel: Int, von: KartenFeld? = null) {
        if (diesel >= (kosten[feld] ?: Int.MAX_VALUE)) return
        kosten[feld] = diesel
        if (von != null) davor?.put(feld, von)
        rand.add(LkwFahrt(feld, diesel))
    }
    angrenzendeFelder(start).filter { it in land }.forEach { besuche(it, 1) }
    while (rand.isNotEmpty()) {
        val (feld, diesel) = rand.remove()
        if (kosten[feld] != diesel) continue
        if (offen.remove(feld) && offen.isEmpty()) break
        val berg = land[feld] == GelaendeTyp.GEBIRGE
        for (kante in feld.kanten()) for (nachbar in angrenzendeFelder(kante)) {
            if (nachbar == feld) continue
            val art = land[nachbar] ?: continue
            besuche(nachbar, diesel + if (berg && art == GelaendeTyp.GEBIRGE) 3 else 1, feld)
        }
    }
    return ziele.mapNotNull { feld -> kosten[feld]?.let { feld to it } }.toMap()
}

fun lkwLand(felder: List<GelaendeFeld>, spezialfelder: List<Spezialfeld>): Map<KartenFeld, GelaendeTyp> {
    val teiche = spezialfelder.filter { it.typ == SpezialfeldTyp.TEICH }.flatMap { it.positionen }.toSet()
    return felder.filterNot { it.position in teiche }.associate { it.position to it.gelaende }
}
