package de.teutonstudio.zentralbank.fachlogik.generierung

import de.teutonstudio.zentralbank.fachlogik.modell.Kugelnetz

/** Katalogmetadaten gehören zur Vorlage, nicht zu den eingebetteten Karten alter Partien. */
data class KartenAufloesung(
    val dateiname: String,
    val titel: String,
    val empfohleneSpieler: IntRange,
    val kugelnetz: Kugelnetz? = null,
) {
    val vorlagenId: String get() = "vorlage-${dateiname.removeSuffix(".json")}"
    val empfehlung: String get() = "Empfohlen: ${empfohleneSpieler.first}–${empfohleneSpieler.last} Spieler"
}

data class KartenFamilie(
    val id: String,
    val titel: String,
    val beschreibung: String,
    val aufloesungen: List<KartenAufloesung>,
    val quelle: String,
) {
    val istKugel: Boolean get() = aufloesungen.first().kugelnetz != null
}

object KartenKatalog {
    private data class Stufe(val kennung: String, val titel: String, val spieler: IntRange)

    private val bisherigeStufen = listOf(
        Stufe("1-kompakt", "Kompakt", 3..4),
        Stufe("2-klein", "Klein", 3..5),
        Stufe("3-mittel", "Mittel", 4..6),
        Stufe("4-gross", "Groß", 5..7),
        Stufe("5-kontinental", "Kontinental", 6..7),
    )
    private val stufen = bisherigeStufen + Stufe("6-kontinental-erweitert", "Kontinental erweitert", 6..7)
    private const val erdkartenQuelle = "Küsten: Natural Earth (Public Domain). " +
        "Gelände und Rohstoffregionen sind für das Spiel vereinfacht."

    private fun aufloesungen(praefix: String) = stufen.map { stufe ->
        KartenAufloesung("$praefix-${stufe.kennung}.json", stufe.titel, stufe.spieler)
    }

    private const val gotQuelle =
        "Fan-Karte zu Game of Thrones. Welt und Orte © George R. R. Martin. " +
        "Küsten von Tear und theMountainGoat, aufbereitet von cadaei für mapbox/GOT-Inspired-Map. " +
        "Für das Spiel gerastert und um Gelände und Rohstoffe ergänzt. " +
        "Kartendaten unter CC BY-NC-SA 3.0 (https://creativecommons.org/licenses/by-nc-sa/3.0/)."
    private const val gotWelt = "Westeros, Essos, Sothoryos und Ulthos. " +
        "Die Küsten im fernen Osten, Norden und Süden sind frei ergänzt."

    private fun kugelstufen(welt: String) = Kugelnetz.entries.map { netz ->
        val suffix = if (netz == Kugelnetz.R30) "" else "-${netz.radius}"
        KartenAufloesung("kugel-$welt$suffix.json", "Radius ${netz.radius}", 3..7, netz)
    }

    internal val historischeDateien = bisherigeStufen.map { "europa-${it.kennung}.json" } + "inselreich.json"

    val familien = listOf(
        KartenFamilie(
            "globus", "Globus",
            "Der Nordpol liegt in der Mitte, Europa darunter. Durch Gibraltar geht es vom Atlantik " +
                "ins Mittelmeer und weiter in die Adria. Die Karte endet bei 60° Süd.",
            aufloesungen("globus"),
            erdkartenQuelle,
        ),
        KartenFamilie(
            "europa", "Europa",
            "Von Island bis zum Schwarzen Meer, mit Skandinavien und der nordafrikanischen Küste. " +
                "Norden liegt oben. Am Kartenrand bleibt ein Seeweg frei.",
            aufloesungen("europa-regional"),
            erdkartenQuelle,
        ),
        KartenFamilie(
            "amerika", "Amerikanischer Doppelkontinent",
            "Nord- und Südamerika mit Mittelamerika, der Karibik und Grönland. Norden liegt oben.",
            aufloesungen("amerika"),
            erdkartenQuelle,
        ),
        KartenFamilie(
            "eurasien-afrika", "Eurasisch-afrikanischer Doppelkontinent",
            "Europa, Asien und ganz Afrika, einschließlich Madagaskar und der südostasiatischen Inseln. " +
                "Norden liegt oben.",
            aufloesungen("eurasien-afrika"),
            erdkartenQuelle,
        ),
        KartenFamilie(
            "westeros", "Westeros",
            "Von den Gebieten jenseits der Mauer bis nach Dorne. Vor der Küste liegen die Bäreninsel, " +
                "die Eiseninseln und Drachenstein. Norden liegt oben.",
            aufloesungen("westeros"),
            gotQuelle,
        ),
        KartenFamilie(
            "kugel", "Kugelglobus",
            "Drehbare Erde mit beiden Polen für 3–7 Spieler. Größere Radien zeigen feinere Küsten und Inseln. " +
                "Auf größeren Globen sind die Wege länger und der Speicherbedarf steigt.",
            kugelstufen("erde"),
            erdkartenQuelle,
        ),
        KartenFamilie(
            "got-welt", "GoT · Weltkarte",
            "Flache Weltkarte mit Norden oben. $gotWelt",
            aufloesungen("got-welt"), gotQuelle,
        ),
        KartenFamilie(
            "got-nordpol", "GoT · Nordpol",
            "Der Nordpol liegt im Eis von Westeros. Die Kontinente behalten ihre Form, die Seewege werden länger. $gotWelt",
            aufloesungen("got-nordpol"), gotQuelle,
        ),
        KartenFamilie(
            "kugel-got", "GoT · Kugelglobus",
            "Drehbarer Globus für 3–7 Spieler. $gotWelt Größere Radien benötigen mehr Speicher.",
            kugelstufen("got"), gotQuelle,
        ),
    )

    fun familie(vorlagenId: String): KartenFamilie? = familien.firstOrNull { familie ->
        familie.aufloesungen.any { it.vorlagenId == vorlagenId }
    }

    fun aufloesung(vorlagenId: String): KartenAufloesung? = familien
        .flatMap { it.aufloesungen }.firstOrNull { it.vorlagenId == vorlagenId }
}
