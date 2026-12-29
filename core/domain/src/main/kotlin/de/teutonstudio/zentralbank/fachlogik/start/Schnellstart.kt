package de.teutonstudio.zentralbank.fachlogik.start

import de.teutonstudio.zentralbank.fachlogik.kapitel.kapitelStart
import de.teutonstudio.zentralbank.fachlogik.engine.SeedZufallsquelle
import de.teutonstudio.zentralbank.fachlogik.generierung.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

/** Ein Seed bestimmt die komplette Einrichtung. Alle Plätze erhalten dieselbe Ausstattung. */
fun erstelleSchnellspiel(seed: Long): SpielZustand {
    val zufall = SeedZufallsquelle(seed)
    val anzahl = 3 + zufall.naechsteGanzzahl(5)
    val familien = KartenKatalog.familien
    val familie = familien.getOrNull(zufall.naechsteGanzzahl(familien.size + 1))
    val vorlage = if (familie != null) {
        val passend = familie.aufloesungen.filter { anzahl in it.empfohleneSpieler }.take(2)
        KartenRessourcen.vorlage(passend[zufall.naechsteGanzzahl(passend.size)].dateiname)
    } else {
        val profile = listOf(KartenGeneratorProfil.AUSGEWOGEN, KartenGeneratorProfil.KONTINENT,
            KartenGeneratorProfil.ROHSTOFFREICH)
        val ergebnis = KartenGenerator().generiere(seed, KartenGeneratorKonfiguration(
            radius = anzahl + 3,
            profil = profile[zufall.naechsteGanzzahl(profile.size)],
            vorkommensDichte = VorkommensDichte.REICH,
        ))
        check(ergebnis.qualitaet.spielbar) { "Es konnte keine spielbare Schnellstartkarte erzeugt werden." }
        ergebnis.vorlage.copy(name = "Generierte Welt")
    }
    require(vorlage.landfelder.isNotEmpty())
    val profilVersatz = zufall.naechsteGanzzahl(BotProfil.entries.size)
    val spieler = (0 until anzahl).map { index ->
        val name = if (index == 0) "Spieler 1" else "Bot $index"
        Spieler(
            id = SpielerId(name), name = name,
            steuerung = if (index == 0) SpielerSteuerung.MENSCH else SpielerSteuerung.BOT,
            botProfil = BotProfil.entries[(index - 1 + profilVersatz).mod(BotProfil.entries.size)],
            farbe = SpielerFarbe.entries[index],
        )
    }
    return SpielZustand(spieler = spieler, karte = vorlage.alsSpielkarte("schnellstart-$seed"))
        .kapitelStart(generiert = true, seed = seed)
}
