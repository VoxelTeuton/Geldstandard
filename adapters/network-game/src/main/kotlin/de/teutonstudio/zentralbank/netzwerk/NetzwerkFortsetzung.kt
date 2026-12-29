package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.Herkunft
import de.teutonstudio.zentralbank.anwendung.angezeigteRunde
import de.teutonstudio.zentralbank.fachlogik.modell.Spieler
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerSteuerung
import de.teutonstudio.zentralbank.fachlogik.modell.hasheSpielerPasswort

/** Nur bisher freie oder computergesteuerte Plätze erhalten einen neuen Zugang. */
fun GespeichertesSpiel.netzwerkKopie(neueId: Long, zugaenge: Map<SpielerId, String>): GespeichertesSpiel {
    require(neueId >= 0 && neueId != id)
    val stand = aktuellerZustand()
    require(zugaenge.keys.all { id -> stand.spieler.any { it.id == id && it.passwortHash.isBlank() } }) {
        "Bestehende Passwörter können nicht überschrieben werden."
    }
    fun Spieler.besetzen() = zugaenge[id]?.let {
        copy(steuerung = SpielerSteuerung.MENSCH, passwortHash = hasheSpielerPasswort(it))
    } ?: this
    val kopie = copy(
        id = neueId,
        startzustand = startzustand.copy(spieler = startzustand.spieler.map { it.besetzen() }),
        herkunft = Herkunft(id, stand.angezeigteRunde, ereignisse.size),
    )
    val ziel = stand.copy(spieler = stand.spieler.map { it.besetzen() })
    if (runCatching { kopie.aktuellerZustand() }.getOrNull() == ziel) return kopie
    // Alte Bot-Gegenzeichnungen hängen von der damaligen Steuerung ab. Hat der Wechsel
    // Rückwirkungen auf den Verlauf, beginnt die Kopie am exakten aktuellen Stand.
    return kopie.copy(
        startzustand = ziel, ereignisse = emptyList(), auftraege = emptyMap(), planungsRevision = revision,
    )
}
