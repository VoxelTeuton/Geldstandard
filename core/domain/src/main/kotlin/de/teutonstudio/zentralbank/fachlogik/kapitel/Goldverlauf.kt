package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.GOLD
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import kotlinx.serialization.Serializable

@Serializable
data class Goldwerte(val bestand: Long = 0, val ertrag: Long = 0, val importiert: Long = 0, val exportiert: Long = 0) {
    val handelssaldo get() = importiert-exportiert
}

@Serializable
data class Goldrunde(val runde: Int, val spieler: Map<SpielerId,Goldwerte>)

@Serializable
data class Goldverlauf(val abgeschlossen: List<Goldrunde> = emptyList(),
                       val laufend: Map<SpielerId,Goldwerte> = emptyMap())

/** Importe und Exporte werden am Steg verbucht, die Förderung erst bei der
 * Abrechnung. Umbuchungen und abgehobenes Grubengold sind keine Förderung. */
internal fun Buchung.goldbewegung(ertrag: Long=0, importiert: Long=0, exportiert: Long=0) {
    if (standard!=Standard.ROHSTOFF || ertrag==0L && importiert==0L && exportiert==0L) return
    val verlauf=k.goldverlauf
    val alt=verlauf.laufend[s] ?: Goldwerte()
    val neu=Goldwerte(ertrag=alt.ertrag+ertrag,importiert=alt.importiert+importiert,exportiert=alt.exportiert+exportiert)
    k=k.copy(goldverlauf=verlauf.copy(laufend=verlauf.laufend+(s to neu)))
}

/** Bestände gehören dem Eigentümer, auch im fremden Tresor und ohne Anschluss. */
internal fun Kapitelstand.goldrunde(runde: Int): Goldrunde {
    val bestand=reiche.mapValues { it.value.ueberhang.toLong() }.toMutableMap()
    for (bau in bauten) {
        bestand[bau.besitzer]=bestand.getOrDefault(bau.besitzer,0L)+bau.grubengold+bau.bestand(GOLD)
        for ((wer,menge) in bau.einlagen) bestand[wer]=bestand.getOrDefault(wer,0L)+menge
    }
    val werte=(bestand.keys+goldverlauf.laufend.keys).associateWith { wer ->
        (goldverlauf.laufend[wer] ?: Goldwerte()).copy(bestand=bestand.getOrDefault(wer,0L))
    }
    return Goldrunde(runde,werte)
}

fun SpielZustand.goldrunden(): List<Goldrunde> {
    val k=requireNotNull(kapitel)
    return if (k.standard==Standard.ROHSTOFF) k.goldverlauf.abgeschlossen+k.goldrunde(rundenzähler)
        else k.goldverlauf.abgeschlossen
}
