package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import kotlinx.serialization.Serializable

/** Ein Punkt pro Neubau, drei pro erobertem Gebäude. Nur eigene Zugenden schieben das Zeitfenster weiter. */
@Serializable
data class Expansion(val aktuell: Int = 0, val letzterZug: Int = 0, val vorletzterZug: Int = 0) {
    val punkte get() = aktuell + letzterZug + vorletzterZug
    val zusatzrisiko get() = (punkte - 3).coerceIn(0, 5) * 3

    internal fun naechsterZug() = Expansion(letzterZug = aktuell, vorletzterZug = letzterZug)
}

internal fun Buchung.expandiere(id: SpielerId, neubauten: Int = 0, eroberungen: Int = 0) {
    if (!k.fairnessModus) return
    val r = k.reiche.getValue(id)
    val neu = r.expansion.aktuell + neubauten + 3 * eroberungen
    reich(r.copy(expansion = r.expansion.copy(aktuell = neu)), id)
}

fun Kapitelstand.expansionsrisiko(id: SpielerId): Int =
    if (fairnessModus) reiche[id]?.expansion?.zusatzrisiko ?: 0 else 0
