package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Tatsächliche Ergebnisse seit dem letzten eigenen Zug. Verlorene Einheiten
 * und der damalige Name eines Standorts lassen sich später nicht rekonstruieren. */
@Serializable
sealed interface Kriegsereignis {
    val runde: Int
    val von: SpielerId

    @Serializable
    @SerialName("Gefecht")
    data class Gefecht(override val runde: Int, override val von: SpielerId, val ecke: KartenEcke,
                       val gruppen: List<Kampfgruppe>) : Kriegsereignis

    @Serializable
    @SerialName("Abgefangen")
    data class Abgefangen(override val runde: Int, override val von: SpielerId, val gegen: SpielerId,
                          val pyromane: Int, val ecke: KartenEcke) : Kriegsereignis

    @Serializable
    @SerialName("Gebaeude")
    data class Gebaeude(override val runde: Int, override val von: SpielerId, val gegen: SpielerId,
                        val vorgang: Gebaeudeangriff, val bauten: List<String>, val mittel: Fahrzeug,
                        val beute: Map<Rohstoff,Int> = emptyMap()) : Kriegsereignis

    /** Verweis auf die private 3D-Meldung, ohne deren Kartendaten zu verdoppeln. */
    @Serializable
    @SerialName("Erklaerung")
    data class Erklaerung(override val runde: Int, override val von: SpielerId, val anlass: Kriegsanlass,
                          val partner: SpielerId? = null) : Kriegsereignis

    @Serializable
    @SerialName("Diplomatie")
    data class Diplomatie(override val runde: Int, override val von: SpielerId, val gegen: SpielerId,
                          val vorgang: Kriegsverlauf) : Kriegsereignis
}

@Serializable
enum class Gebaeudeangriff { ZERSTOERUNG, BRAND, EROBERUNG, BELAGERUNG, PLUENDERUNG, BEFREIUNG }

@Serializable
enum class Kriegsverlauf { BEITRITT, ALLIANZBEITRITT, FRIEDEN, AUFGABE, NIEDERLAGE, HAUPTBAHNHOF, KEINE_ESKALATION }

@Serializable
data class Kampfgruppe(val spieler: SpielerId, val mittel: Fahrzeug, val anzahl: Int, val verloren: Int)

internal fun Buchung.berichte(e: Kriegsereignis, an: Collection<SpielerId>) {
    for (id in an.distinct()) {
        val r=k.reiche[id] ?: continue
        reich(r.copy(kriegsbericht=r.kriegsbericht+e),id)
    }
}

/** Bis zum Zugende kann das betroffene Reich dem Brandstifter noch den Krieg erklären. */
internal fun Buchung.brandreaktionenAbschliessen() {
    for (reaktion in z.brandreaktionen(s)) {
        val taeter=reaktion.an
        val bericht=k.reiche.getValue(taeter).kriegsbericht
        // Ein im selben Zug geschlossener Frieden hat bereits eine eigene Meldung.
        if (bericht.any { it is Kriegsereignis.Diplomatie && it.von==s && it.vorgang==Kriegsverlauf.FRIEDEN }) continue
        berichte(Kriegsereignis.Diplomatie(runde,s,taeter,Kriegsverlauf.KEINE_ESKALATION),listOf(taeter))
        konfliktFesthalten(Konfliktart.KRIEGSVERZICHT,reaktion)
    }
}

internal fun Buchung.angriffsbericht(von: SpielerId, mittel: Fahrzeug, vorgang: Gebaeudeangriff, bauten: List<Bau>,
                                     beute: Map<Rohstoff,Int> = emptyMap(), amRundenende: Boolean=false) {
    for ((id,orte) in bauten.groupBy { it.besitzer }) {
        val ziele=orte.map { "${it.name} № ${it.id}" }
        val e=Kriegsereignis.Gebaeude(runde,von,id,vorgang,ziele,mittel,beute)
        berichte(e,if (amRundenende || eigenerAngriffsbericht) listOf(id,von) else listOf(id))
    }
}

/** Erst nach der Auflösung zählen. Auch eine erfolgreiche Abwehr ohne
 * eigene Verluste ist ein Gefecht. Ein freier Marsch erzeugt keine Meldung. */
internal fun Buchung.gefechtsbericht(angreifer: List<Truppe>, gegner: List<Truppe>, ziel: KartenEcke) {
    if (gegner.isEmpty()) return
    val uebrig=k.truppen.mapTo(hashSetOf()) { it.id }
    val gruppen=(angreifer+gegner).groupBy { it.besitzer to it.mittel }.map { (gruppe,truppen) ->
        Kampfgruppe(gruppe.first,gruppe.second,truppen.size,truppen.count { it.id !in uebrig })
    }
    val empfaenger=gegner.mapTo(mutableSetOf()) { it.besitzer }
    if (eigenerAngriffsbericht || pyromanenabwehr) empfaenger+=s
    berichte(Kriegsereignis.Gefecht(runde,s,ziel,gruppen),empfaenger)
    for (t in gegner) {
        if (t.belagert==null || t.id in uebrig) continue
        val bau=k.bau(t.belagert)
        berichte(Kriegsereignis.Gebaeude(runde,s,bau.besitzer,Gebaeudeangriff.BEFREIUNG,
            listOf("${bau.name} № ${bau.id}"),t.mittel),listOf(t.besitzer,bau.besitzer)-s)
    }
}
