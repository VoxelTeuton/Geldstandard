package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.AnleihenAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerStil.*

internal data class Stilversuch(
    val stil: SpielerStil, val titel: String, val spielen: SpielSitzung.() -> Unit,
)

private fun SpielSitzung.naechsteRunde() {
    platzSchaffen()
    plane(SpielAktion.ZugBeenden)
    nachbarzuege()
}

private fun SpielSitzung.ausland(ware: Rohstoff, menge: Int, art: AussenhandelsArt) {
    val preis = AussenhandelsAuswertung.gesamtpreis(vorschauZustand, aktiv, ware, menge, art)
    plane(SpielAktion.MitAuslandHandeln(aktiv, ware, menge, preis, art))
}

private fun SpielSitzung.westkai() {
    plane(SpielAktion.EckGebaeudeBauen(aktiv, Lotsenbucht.kai, EckGebaeudeTyp.HAFEN))
    plane(SpielAktion.FrachtschiffBauen(aktiv, Lotsenbucht.kai))
}

private fun versuche(art: Lernuebung) = with(Lotsenbucht) {
    when (art) {
        Lernuebung.RESERVE -> listOf(
            Stilversuch(VORSICHTIG, "Nahrung für morgen sichern") { geschaeft(1, NAHRUNG, 2, 4) },
            Stilversuch(EXPANSIONISTISCH, "Einen Bahnhof am Pass bauen") {
                plane(SpielAktion.EckGebaeudeBauen(aktiv, pass, EckGebaeudeTyp.BAHNHOF))
            },
        )
        Lernuebung.TREIBSTOFF -> listOf(
            Stilversuch(PRODUKTIONSORIENTIERT, "Bohrturm und Raffinerie bauen") {
                betrieb(bohrturm, BauteilTyp.BOHRTURM)
                betrieb(raffinerie, BauteilTyp.RAFFINERIE)
                repeat(2) { naechsteRunde(); lauefe(raffinerie, 1) }
            },
            Stilversuch(HANDELSORIENTIERT, "Bretter ausführen und Schweröl kaufen") {
                repeat(3) { i ->
                    if (i > 0) naechsteRunde()
                    ausland(BRETTER, 1, AussenhandelsArt.EXPORT)
                    ausland(SCHWEROEL, 1, AussenhandelsArt.IMPORT)
                }
            },
        )
        Lernuebung.ZEIT -> listOf(
            Stilversuch(SCHULDENFINANZIERT, "Anleihe zeichnen und sofort auslaufen") {
                plane(SpielAktion.AnleiheEmittieren(aktiv, Geld.mark(10), 200, 2, zeichnung =
                    AnleiheZeichnung("MH", AnleiheUnterschriften("MH", AnleiheUnterschriften.BANK))))
                westkai()
                repeat(3) { naechsteRunde() }
            },
            Stilversuch(OPPORTUNISTISCH, "Bretter verkaufen und einen Zug warten") {
                geschaeft(2, BRETTER, 2, 10, true)
                naechsteRunde()
                westkai()
                repeat(2) { naechsteRunde() }
            },
        )
        Lernuebung.GRENZE -> listOf(
            Stilversuch(AGGRESSIV, "Panzer für den Pass aufstellen") {
                plane(SpielAktion.KriegsEinheitBauen(aktiv, KriegsEinheitTyp.PANZER, KartenKante.zwischen(hbf, zumPass.first())))
            },
            Stilversuch(DEFENSIVE_DOMINANZ, "Eine zweite Zufahrt sichern") {
                plane(SpielAktion.EckGebaeudeBauen(aktiv, pass, EckGebaeudeTyp.BAHNHOF))
                gleise((-9..-1 step 2).map { KartenEcke(it, -2) } + pass)
            },
        )
        else -> error("Kein Vergleich")
    }
}

private fun Lernpartie.bilanz(art: Lernuebung): String {
    fun menge(ware: Rohstoff) = bestand[ware] ?: 0
    val netz = requireNotNull(stand.karte).belegung
    val ich = stand.spieler.first().id
    val geld = konto.zuMarkString()
    return when (art) {
        Lernuebung.RESERVE -> "${netz.ecken.count { it.besitzer == ich }} Standorte, ${menge(NAHRUNG)} Nahrung, ${menge(KOHLE)} Kohle, $geld"
        Lernuebung.TREIBSTOFF -> "${menge(SCHWEROEL)} Schweröl, ${menge(BRETTER)} Bretter, ${menge(STAHL)} Stahl, $geld"
        Lernuebung.ZEIT -> "Westkai ab Runde ${netz.eckenNachPosition.getValue(Lotsenbucht.kai).gebautInRunde}, $geld nach Tilgungstermin"
        else -> "${AnleihenAuswertung.bankangebote(stand, ich).sumOf { it.frei }} erreichbare Bankplätze, ${menge(STAHL)} Stahl, ${menge(BRETTER)} Bretter, ${menge(DIESEL)} Diesel"
    }
}

internal fun Lernpartie.vergleich(art: Lernuebung): Lernauftrag {
    val auswahl = versuche(art)
    val ursprung = vorlage ?: this
    val ergebnisse = vergleiche.entries.joinToString("\n\n") { (stil, bilanz) ->
        if (vergleiche.size < 2) bilanz else stil.name.split('_').joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) } + "\n" + bilanz
    }
    val ziel = when (art) {
        Lernuebung.RESERVE -> "Vergleiche, was nach einem weiteren Zug ohne Lieferungen übrig bleibt."
        Lernuebung.TREIBSTOFF -> "Versorge den Westkai für drei Züge. Was kosten dich Treibstoff und Baustoffe?"
        Lernuebung.ZEIT -> "Vergleiche den Hafenbau und das Konto am Fälligkeitstag."
        else -> "Sichere die Bank am Pass. Welcher Weg schont welche Vorräte?"
    }
    return Lernauftrag(art.titel, ergebnisse.ifBlank { ziel },
        "Beide Versuche starten mit identischen Vorräten. Die Spielstile siehst du nach dem zweiten Versuch.",
        auswahl.filter { it.stil !in vergleiche }.map { versuch ->
            Lernwahl(versuch.titel) {
                val probe = ursprung.kopie().apply(versuch.spielen)
                if (art == Lernuebung.RESERVE) probe.naechsteRunde()
                probe.platzSchaffen()
                val wert = Lernpartie(probe, gruendung = false).bilanz(art)
                probe.plane(SpielAktion.ZugBeenden)
                Lernpartie(probe, gruendung = false, uebung = art, vorlage = ursprung,
                    vergleiche = vergleiche + (versuch.stil to wert), wirkung = versuch.titel)
            }
        })
}
