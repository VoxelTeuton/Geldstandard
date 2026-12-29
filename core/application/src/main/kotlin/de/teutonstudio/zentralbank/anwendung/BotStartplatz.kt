package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*

// Zwei Marktplatzringe und fünf weitere Kanten mit der Kutsche.
private const val STARTREICHWEITE = 2 + 5
private const val ABSTAND_OHNE_UEBERSCHNEIDUNG = 2L * STARTREICHWEITE
private const val AUSBAURADIUS = 4

/** Nur zusammenhängendes Bauland zählt. Ein benachbartes Ufer im selben Ring
 * ist kein Platz für eine spätere Erweiterung auf dem Landweg. */
private fun bauland(e: KartenEcke, land: Set<KartenFeld>): Set<KartenFeld> {
    val besucht = mutableSetOf<KartenFeld>()
    val offen = ArrayDeque<KartenFeld>()
    fun aufnehmen(f: KartenFeld) {
        if (f in land && f !in besucht && e.ring(f)<=STARTREICHWEITE) {
            besucht += f
            offen.add(f)
        }
    }
    angrenzendeFelder(e).forEach(::aufnehmen)
    while (offen.isNotEmpty()) {
        for (kante in offen.removeFirst().kanten()) angrenzendeFelder(kante).forEach(::aufnehmen)
    }
    return besucht
}

private enum class Platzangebot { BELEGT, KNAPP, AUSBAUBAR }

private data class Standort(
    val platz: Startplatz,
    val nahrung: Boolean,
    val bauholz: Boolean,
    val ausbau: Platzangebot,
    val abstand: Long,
    val punkte: Int,
)

private fun Spielkarte.bewerte(platz: Startplatz, land: Set<KartenFeld>, belegt: Set<KartenFeld>,
                                maerkte: List<KartenEcke>): Standort {
    val e = platz.ecke
    val frei = bauland(e,land) - belegt - platz.felder.values.toSet()
    val innen = frei.count { e.ring(it)<=2 }
    val spaeter = frei.count { e.ring(it)<=AUSBAURADIUS }
    val gold = frei.filter { vorkommenAn(it)==VorkommensArt.GOLD }.minOfOrNull(e::ring)
    // Außen verbraucht der Marktplatz den einzigen Stamm des Försters selbst.
    val bauholz = e.ring(platz.felder.getValue(FOERSTER))==1
    val abstand = maerkte.minOfOrNull(e::gitterAbstand) ?: Long.MAX_VALUE
    var punkte = 3*minOf(6,innen) + minOf(12,spaeter)
    if (e.ring(platz.felder.getValue(LEHMINE))==1) punkte += 5
    if (gold!=null) punkte += if (gold<=2) 20 else 14-gold
    if (frei.any { e.ring(it)<=2 && geeignet(VIEHHOF,it) }) punkte += 5
    if (frei.any { geeignet(ANGLER,it) }) punkte += 4
    val ausbau = when {
        innen>0 && spaeter>=4 -> Platzangebot.AUSBAUBAR
        frei.isNotEmpty() -> Platzangebot.KNAPP
        else -> Platzangebot.BELEGT
    }
    return Standort(platz,e.ring(platz.felder.getValue(ACKERBAU))==1,bauholz,ausbau,abstand,punkte)
}

/** Ergänze zur Probe jeweils den Ort mit dem größten Abstand zum nächsten
 * Markt. Bereits gesetzte Märkte zählen bei jedem Schritt mit. */
private fun Standort.gruppenabstand(optionen: List<Standort>, weitere: Int): Long {
    val abstaende = LongArray(optionen.size) { optionen[it].abstand }
    var ort = platz.ecke
    var engster = abstand
    repeat(weitere) {
        var naechster = 0
        for (i in optionen.indices) {
            abstaende[i] = minOf(abstaende[i], ort.gitterAbstand(optionen[i].platz.ecke))
            if (abstaende[i] > abstaende[naechster]) naechster = i
        }
        engster = minOf(engster, abstaende[naechster])
        ort = optionen[naechster].platz.ecke
    }
    return engster
}

/** Wenn der Favorit die Nachfolger einengt, ziehe eine besser verteilte
 * Alternative vor. Die übrigen Pläne bleiben für die Regelprüfung erhalten. */
private fun List<Standort>.mitPlatzFuerNachfolger(weitere: Int): List<Standort> {
    if (weitere <= 0) return this
    val optionen = takeWhile { it.nahrung && it.ausbau == Platzangebot.AUSBAUBAR }
    if (optionen.size <= weitere) return this
    var wahl = first()
    var besterAbstand = 0L
    for (start in optionen) {
        if (start.abstand <= besterAbstand) continue
        val engster = start.gruppenabstand(optionen, weitere)
        if (engster > besterAbstand) {
            wahl = start
            besterAbstand = engster
            if (engster >= ABSTAND_OHNE_UEBERSCHNEIDUNG) break
        }
    }
    return if (wahl == first()) this else listOf(wahl) + (this - wahl)
}

internal fun SpielZustand.botAufstellung(): List<Auftrag> {
    val welt = requireNotNull(karte)
    val k = requireNotNull(kapitel)
    val id = requireNotNull(aktiverSpieler)
    val neu = k.von(id).isEmpty()
    fun auftraege(platz: Startplatz) = buildList {
        if (neu) add(Auftrag(BAU,bau=BAHNHOF,ecke=platz.ecke))
        for ((typ,feld) in platz.felder) add(Auftrag(BAU,bau=typ,feld=feld))
        add(Auftrag(ENDE))
    }
    // Eine begonnene Aufstellung aus einem Spielstand am bisherigen Ort ergänzen.
    if (!neu) return auftraege(requireNotNull(startvorschlag()))
    val land = lkwLand(welt.gelaendefelder,welt.spezialfelder).keys
    val belegt = k.bauten.belegteBaufelder(id)
    val maerkte = k.bauten.mapNotNull { it.ecke }
    val standorte = welt.startalternativen(k.bauten)
        .map { welt.bewerte(it,land,belegt,maerkte) }
        .toList()
    // Auf großen Karten mindestens zwei Drittel des erreichbaren Abstands
    // anstreben. Erst jenseits des Ziels geben die Erträge den Ausschlag.
    val maximum = standorte.maxOfOrNull { it.abstand } ?: 0L
    val zielabstand = maxOf(ABSTAND_OHNE_UEBERSCHNEIDUNG, maximum - maximum / 3)
    val kandidaten = standorte
        .sortedWith(compareByDescending<Standort> { it.nahrung }
            .thenByDescending { it.ausbau }
            .thenByDescending { it.abstand >= 2L * AUSBAURADIUS }
            .thenByDescending { it.bauholz }
            .thenByDescending { minOf(it.abstand, zielabstand) }
            .thenByDescending { it.punkte }
            .thenByDescending { it.abstand }
            .thenBy { it.platz.ecke })
        .mitPlatzFuerNachfolger(spieler.size - maerkte.size - 1)
    for (kandidat in kandidaten) {
        val plan = auftraege(kandidat.platz)
        // Die normale Gründungsregel schützt bei jedem Schritt die Plätze aller Nachfolger.
        try {
            var probe = this
            for (a in plan) probe = KapitelRegeln.schritt(probe,probe.auftrag(a)).zustand
            return plan
        } catch (_: IllegalArgumentException) {
            continue
        }
    }
    error("Kein freier Startplatz für ${id.wert}.")
}
