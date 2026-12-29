package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

@Serializable
enum class Konfliktart { BRANDSTIFTUNG, KRIEGSERKLAERUNG, KRIEGSVERZICHT }

/** Bei einem Brand ist „von“ das betroffene Reich, „an“ der Auftraggeber des Pyromanen.
 * Die Reihenfolge zwischen Schäden und Entscheidungen bleibt auch innerhalb einer Runde erhalten. */
@Serializable
data class Konflikteintrag(
    val runde: Int, val art: Konfliktart, val meldung: Kriegsmeldung,
    val bauten: List<Bau>, val vorherigeSchaeden: Int = 0,
)

/** Dieselben beiden Standorte für den aktuellen Bericht und sein späteres Kartenbild. */
fun Kapitelstand.konfliktorte(m: Kriegsmeldung): Pair<Bau,Bau>? {
    m.grenze?.let { return it.links to it.rechts }
    val gegner=m.partner?.takeIf { id -> m.anlass==Kriegsanlass.BEISTAND && von(id).any { it.ecke!=null } } ?: m.an
    val brand=m.brand!=null || m.anlass==Kriegsanlass.BRAND
    fun orte(id: SpielerId)=von(id).filter { it.ecke!=null }
    val links=m.brand?.weg?.start?.let(::listOf) ?: orte(if (brand) gegner else m.von)
    val rechts=m.brand?.markt?.let(::listOf) ?: orte(if (brand) m.von else gegner)
    val ziel=m.brand?.ziel?.feld ?: bauten.firstOrNull { it.id in m.schaden }?.feld
    return links.flatMap { a -> rechts.map { b -> a to b } }.minWithOrNull(
        compareBy<Pair<Bau,Bau>> { (_,b) -> ziel?.let { requireNotNull(b.ecke).ring(it) } ?: 0 }
            .thenBy { (a,b) -> requireNotNull(a.ecke).gitterAbstand(requireNotNull(b.ecke)) })
}

internal fun Buchung.konfliktFesthalten(art: Konfliktart, m: Kriegsmeldung) {
    if (!konfliktbuch) return
    // Keine Lager, Truppenbewegungen oder späteren Gebäude in die historische Szene übernehmen.
    val orte=k.konfliktorte(m)?.toList().orEmpty().map { it.kartenbild() }
    val ziele=if (m.schaden.isEmpty()) emptyList() else {
        val vorfall=k.reiche[m.von]?.vorfaelle?.lastOrNull {
            it.art==Vorfallart.SABOTAGE && it.betriebe.map(Bau::id)==m.schaden
        }
        val betroffen=vorfall?.betriebe ?: k.bauten.filter { it.id in m.schaden }
        betroffen.map { it.kartenbild().copy(lagerstufe=it.lagerstufe,zerstoert=true,abgebrannt=true) }
    }
    // Das Opfer hat bereits den vollständigen Schadensvorfall. Die Entscheidung sehen beide.
    val empfaenger=if (art==Konfliktart.BRANDSTIFTUNG) listOf(m.an) else listOf(m.von,m.an)
    for (id in empfaenger) {
        val r=k.reiche.getValue(id)
        val eintrag=Konflikteintrag(runde,art,m,orte+ziele,r.vorfaelle.count { it.runde==runde })
        reich(r.copy(konflikte=(r.konflikte+eintrag).takeLast(50)),id)
    }
}
