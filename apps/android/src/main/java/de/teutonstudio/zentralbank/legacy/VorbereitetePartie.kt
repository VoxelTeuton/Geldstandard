package de.teutonstudio.zentralbank.datenbank

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.SpielSitzung
import de.teutonstudio.zentralbank.daten.zuordnung.zuSpiel
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand

/** Rekonstruktion und erste Vorschau können fehlschlagen. Bis beides gelingt,
 * bleibt die bisherige Partie einschließlich ihrer Bot-Steuerung aktiv. */
internal class VorbereitetePartie private constructor(
    val spiel: Spiel,
    val daten: Pair<SpielDaten, List<SpeicherDaten>>,
    val fachstand: GespeichertesSpiel,
    val sitzung: SpielSitzung,
    val vorschau: SpielZustand,
) {
    constructor(
        spiel: Spiel,
        daten: Pair<SpielDaten, List<SpeicherDaten>>,
        fachstand: GespeichertesSpiel,
        sitzung: SpielSitzung = fachstand.sitzung(),
    ) : this(spiel, daten, fachstand, sitzung, sitzung.vorschauZustand)

    init {
        require(daten.first.spielID == fachstand.id) { "Die Wirtschaftsdaten gehören zu einer anderen Partie." }
    }

    /** Room vergibt die Nummer erst beim Einfügen. Die Sitzung bleibt dieselbe. */
    fun mitSpielId(id: Long): VorbereitetePartie {
        check(fachstand.id == 0L && id > 0) { "Spielstand konnte nicht angelegt werden." }
        return VorbereitetePartie(
            spiel, daten.first.copy(spielID = id) to daten.second, fachstand.copy(id = id), sitzung, vorschau,
        )
    }

    companion object {
        fun ausSpielstand(
            fachstand: GespeichertesSpiel,
            daten: Pair<SpielDaten, List<SpeicherDaten>>,
        ): VorbereitetePartie {
            val spiel = daten.second.zuSpiel(daten.first, fachstand.startzustand.karte)
            return VorbereitetePartie(spiel, daten, fachstand)
        }
    }
}
