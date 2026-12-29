package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.Spielabschnitt

internal val Reich.pausenliste get() = Pausenliste(pausierteBauten,pausengruppen)

/** Positionen unterscheiden auch identische Käufe. Beim Streichen oder einzelnen
 * Fortsetzen rücken nur die noch pausierten Aufträge und ihre Verweise nach. */
internal data class Pausenliste(val bauten: List<Auftrag>, val gruppen: List<List<Int>>) {
    fun dazu(neu: List<Auftrag>, gemeinsam: Boolean=false): Pausenliste {
        if (neu.isEmpty()) return this
        val alle=bauten+neu
        val gruppe=if (gemeinsam && neu.size>1) listOf((bauten.size until alle.size).toList()) else emptyList()
        return Pausenliste(alle,gruppen+gruppe)
    }

    fun ohne(entfaellt: (Int,Auftrag)->Boolean): Pausenliste {
        val positionen=mutableMapOf<Int,Int>()
        val rest=bauten.filterIndexed { i,a ->
            if (entfaellt(i,a)) false else {
                positionen[i]=positionen.size
                true
            }
        }
        if (rest.size==bauten.size) return this
        return Pausenliste(rest,gruppen.map { it.mapNotNull(positionen::get) }.filter { it.size>1 })
    }

    fun gruppe(index: Int): List<Int> {
        gruppen.firstOrNull { index in it }?.let { return it }
        // In älteren Spielständen stehen die mitpausierten Verbindungen hinter
        // dem Neubau. Früher einzeln pausierte Aufträge bleiben davon getrennt.
        val nummer=bauten[index].pausierteNummer ?: return listOf(index)
        return listOf(index)+bauten.indices.filter { i ->
            i>index && bauten[i].verweistAufBau(nummer) && gruppen.none { i in it }
        }
    }
}

data class Baufortsetzung(val einzeln: Auftrag, val gemeinsam: Auftrag?, val reihenfolge: List<Int>)

fun SpielZustand.baufortsetzung(index: Int): Baufortsetzung {
    require(spielabschnitt==Spielabschnitt.REGULAER && ergebnis==null)
    val pausen=requireNotNull(kapitel).reiche.getValue(requireNotNull(aktiverSpieler)).pausenliste
    val plan=requireNotNull(pausen.bauten.getOrNull(index)) { veraltet }
    val einzeln=Auftrag(BAU_FORTSETZEN,index,bestaetigt=plan.vorgang==BESTAETIGEN)
    val gruppe=pausen.gruppe(index)
    val gemeinsam=if (gruppe.size<2) null else {
        val freigabe=gruppe.any { pausen.bauten[it].let { a -> a.brauchtFreigabe || a.vorgang==ABRISS } }
        Auftrag(PLAN_FORTSETZEN,index,bestaetigt=true,
            planbeleg=planbeleg(PLAN_FORTSETZEN,index,freigabe,gruppe=gruppe))
    }
    return Baufortsetzung(einzeln,gemeinsam,gruppe)
}

/** Ein gemeinsamer Befehl für den Host. Jede Einzelbuchung prüft die aktuellen
 * Kosten und ersetzt alte Baunummern in den noch ausstehenden Aufträgen.
 * Schlägt eine Prüfung fehl, wird kein Zwischenstand übernommen. */
internal fun SpielZustand.gemeinsamFortsetzen(a: Auftrag): SpielZustand {
    val plan=baufortsetzung(a.id)
    require(a==plan.gemeinsam) { veraltet }
    return plan.reihenfolge.foldIndexed(this) { erledigt,stand,index ->
        val position=index-erledigt
        val auftrag=requireNotNull(stand.kapitel).reiche.getValue(requireNotNull(aktiverSpieler)).pausierteBauten[position]
        val befehl=Auftrag(BAU_FORTSETZEN,position,bestaetigt=auftrag.vorgang==BESTAETIGEN || auftrag.vorgang==ABRISS)
        KapitelRegeln.schritt(stand,stand.auftrag(befehl)).zustand
    }
}
