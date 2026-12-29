package de.teutonstudio.zentralbank.fachlogik.modell

/** Die drei Dreiecke mit gemeinsamer Kante. Eine gemeinsame Spitze ist keine Durchfahrt. */
private fun KartenFeld.kantennachbarn(): List<KartenFeld> {
    if (kugel) return kanten().map { k -> angrenzendeFelder(k).first { it != this } }
    val gegenueber = if (haelfte == DreieckHaelfte.UNTEN) copy(haelfte = DreieckHaelfte.OBEN)
        else copy(haelfte = DreieckHaelfte.UNTEN)
    val schritt = if (haelfte == DreieckHaelfte.UNTEN) -1 else 1
    return listOf(gegenueber, gegenueber.copy(zeile = zeile + schritt), gegenueber.copy(spalte = spalte + schritt))
}

/**
 * Vom Außenmeer durch alle offenen Randkanten fluten. Übrig bleiben die Binnenmeere.
 * Teiche auf Land sind weiterhin Spezialfelder und öffnen keinen schiffbaren Kanal.
 */
fun binnenmeerFelder(wasser: Sequence<KartenFeld>, aufKarte: (KartenFeld) -> Boolean): Set<KartenFeld> {
    val innen = hashSetOf<KartenFeld>()
    val offen = ArrayDeque<KartenFeld>()
    for (feld in wasser) {
        if (feld.kantennachbarn().all(aufKarte)) innen.add(feld) else offen.add(feld)
    }
    // Auf der randlosen Kugel ist die größte zusammenhängende Wasserfläche das Weltmeer.
    if (innen.firstOrNull()?.kugel == true) {
        val rest = innen.toMutableSet()
        var meer = emptySet<KartenFeld>()
        while (rest.isNotEmpty()) {
            val teil = mutableSetOf<KartenFeld>()
            offen.add(rest.first())
            while (offen.isNotEmpty()) {
                val feld = offen.removeFirst()
                if (rest.remove(feld)) {
                    teil.add(feld)
                    offen.addAll(feld.kantennachbarn())
                }
            }
            if (teil.size > meer.size) meer = teil
        }
        return innen - meer
    }
    while (offen.isNotEmpty()) {
        for (nachbar in offen.removeFirst().kantennachbarn()) {
            if (innen.remove(nachbar)) offen.add(nachbar)
        }
    }
    return innen
}

/**
 * Auf einem Hexagon genügt das vom Land umschlossene Rechteck mit einem freien Rand.
 * Außerhalb kann kein Binnenmeer liegen. Ein Byte und ein Warteschlangenplatz pro
 * Dreieck ersetzen die Menge aller Wasserobjekte. Nur eingeschlossene Felder bleiben.
 */
fun KartenHexagon.binnenmeerFelder(land: Collection<KartenFeld>): Set<KartenFeld> {
    if (land.isEmpty()) return emptySet()
    if (kugel) return kugelnetz.binnenmeer(land)
    val links = land.minOf { it.spalte } - 1
    val oben = land.minOf { it.zeile } - 1
    val breite = 2 * (land.maxOf { it.spalte } + 2 - links)
    val hoehe = land.maxOf { it.zeile } + 2 - oben
    val belegt = BooleanArray(Math.multiplyExact(breite, hoehe))
    for (feld in land) {
        if (!enthaelt(feld)) continue
        val paar = (feld.zeile - oben) * breite + 2 * (feld.spalte - links)
        belegt[if (feld.haelfte == DreieckHaelfte.UNTEN) paar else paar + 1] = true
    }
    val offen = IntArray(belegt.size)
    var kopf = 0
    var ende = 0
    fun fluten(i: Int) {
        if (i in belegt.indices && !belegt[i]) {
            belegt[i] = true
            offen[ende++] = i
        }
    }
    fluten(0)
    while (kopf < ende) {
        val i = offen[kopf++]
        // UNTEN und OBEN wechseln sich waagerecht ab. An den Zeilenenden
        // treffen stets zwei Felder des freien Außenrandes aufeinander.
        fluten(i - 1)
        fluten(i + 1)
        fluten(if (i % 2 == 0) i - breite + 1 else i + breite - 1)
    }
    return buildSet {
        for (i in belegt.indices) if (!belegt[i]) {
            val haelfte = if (i % 2 == 0) DreieckHaelfte.UNTEN else DreieckHaelfte.OBEN
            add(KartenFeld(oben + i / breite, links + i % breite / 2, haelfte))
        }
    }
}

/** Bei einer gültigen Hafenecke bilden die anliegenden Wasserfelder einen einzigen Abschnitt. */
class Kartengewaesser(hexagon: KartenHexagon, private val land: Set<KartenFeld>) {
    private val binnen = hexagon.binnenmeerFelder(land)

    fun istBinnenmeer(feld: KartenFeld) = feld in binnen

    // Ein Hafen unmittelbar am Brettrand kann direkt ins Außenmeer auslaufen.
    fun hatMeereszugang(ecke: KartenEcke) = angrenzendeFelder(ecke).any { it !in land && it !in binnen }
}

/** Beim Lesen eines Archivs darf nur dieser Fehler eine erneute Routenprüfung auslösen. */
class FehlenderWasserweg : IllegalArgumentException("Zwischen den Häfen existiert keine Route aus Wasser-Wasser-Kanten.")
