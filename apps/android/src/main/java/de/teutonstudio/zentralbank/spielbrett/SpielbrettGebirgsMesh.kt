package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenKante
import de.teutonstudio.zentralbank.fachlogik.modell.ecken
import de.teutonstudio.zentralbank.fachlogik.modell.kanten
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

internal data class GebirgsMesh(
    val fels: GelaendeMeshDaten,
    val schiefer: GelaendeMeshDaten?,
    val schnee: GelaendeMeshDaten?,
)

private const val BERGFUSS = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE - GELAENDE_BEVEL_HOEHE
private const val SCHNEEGRENZE = BERGFUSS + .85f

/** Liefert die Rasterkanten, an die auf beiden Seiten ein Gebirgsdreieck grenzt. */
internal fun ermittleGebirgsBinnenkanten(
    gebirgsPositionen: Iterable<DreieckPosition>,
): Set<KartenKante> = gebirgsPositionen
    .flatMap { position -> position.zuKartenFeld().kanten() }
    .groupingBy { kante -> kante }
    .eachCount()
    .filterValues { anzahl -> anzahl == 2 }
    .keys

/**
 * Beide Seiten lesen dasselbe Profil in entgegengesetzter Richtung. Auch an
 * Abschnittsgrenzen des Globus hängen die Höhen nur von den anliegenden Feldern ab.
 */
private fun LandschaftsGeometrie.gratprofil(
    kante: KartenKante, a: Float, b: Float,
    start: GelaendeMeshVektor?, ende: GelaendeMeshVektor?,
    gesperrt: Set<KartenEcke>,
): List<GelaendeMeshVektor> = buildList {
    val zufall = Random(kante.hashCode())
    val links = requireNotNull(punkt(kante.anfang))
    val rechts = requireNotNull(punkt(kante.ende))
    fun profil(t: Float, hoehe: Float) {
        val p = if (this@gratprofil is Kugelausschnitt) kantenpunkt(kante.anfang, kante.ende, t)
            else links + (rechts - links) * t
        add(GelaendeMeshVektor(p.x, hoehe, p.z))
    }

    // Zwei hohe Berge teilen einen hohen Pass. Auch ein niedriger Ausläufer
    // steigt zum höheren Nachbarn an. Die Schultern verbreitern den Grat.
    val tiefer = minOf(a, b) - BERGFUSS
    val pass = BERGFUSS + tiefer * (.84f + .11f * zufall.nextFloat()) + .18f * abs(a - b)
    fun schulter(ecke: GelaendeMeshVektor?): Float {
        val basis = ecke?.y ?: BERGFUSS
        return basis + (pass - basis) * (.54f + zufall.nextFloat() * .24f)
    }
    val linksFrei = kante.anfang !in gesperrt
    val rechtsFrei = kante.ende !in gesperrt
    if (start == null) profil(if (linksFrei) .14f else .29f, BERGFUSS)
    profil((if (linksFrei) .28f else .36f) + zufall.nextFloat() * .08f, schulter(start))
    profil(.5f, pass)
    profil((if (rechtsFrei) .64f else .56f) + zufall.nextFloat() * .08f, schulter(ende))
    if (ende == null) profil(if (rechtsFrei) .86f else .71f, BERGFUSS)
}

internal fun erstelleGebirgsMesh(
    geometrie: LandschaftsGeometrie,
    auflagen: List<DreieckAuflage>,
    schienen: Set<KartenKante> = emptySet(),
    belegteEcken: Set<KartenEcke> = emptySet(),
    uebersicht: Boolean = false,
    zeichnen: (DreieckPosition) -> Boolean = { true },
): GebirgsMesh? {
    val gipfel = mutableMapOf<DreieckPosition, GelaendeMeshVektor>()
    val nachbarn = mutableMapOf<KartenKante, MutableList<Float>>()
    val anEcke = mutableMapOf<KartenEcke, MutableList<Float>>()
    val gesperrt = belegteEcken.toMutableSet()
    for (gleis in schienen) {
        gesperrt.add(gleis.anfang)
        gesperrt.add(gleis.ende)
    }
    for ((position, typ, ebene) in auflagen) {
        if (ebene != AuflagenEbene.LAND || typ.relief != DreieckRelief.GEBIRGE) continue
        val mitte = geometrie.dreieck(position).mittelpunkt
        val zufall = position.feldZufall()
        val spitze = GelaendeMeshVektor(
            mitte.x + (zufall.nextFloat() - .5f) * .23f,
            OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE + .33f + zufall.nextFloat() * .76f,
            mitte.z + (zufall.nextFloat() - .5f) * .23f,
        )
        gipfel[position] = spitze
        val feld = position.zuKartenFeld()
        for (ecke in feld.ecken()) {
            if (ecke !in gesperrt) anEcke.getOrPut(ecke) { mutableListOf() }.add(spitze.y)
        }
        for (kante in feld.kanten()) {
            if (kante !in schienen) nachbarn.getOrPut(kante) { mutableListOf() }.add(spitze.y)
        }
    }
    if (gipfel.isEmpty()) return null

    val binnen = nachbarn.filterValues { it.size == 2 }
    val gratenden = hashSetOf<KartenEcke>()
    for (kante in binnen.keys) {
        gratenden.add(kante.anfang)
        gratenden.add(kante.ende)
    }
    val ecksaettel = mutableMapOf<KartenEcke, GelaendeMeshVektor>()
    for ((ecke, hoehen) in anEcke) {
        // Zwei direkte Nachbarn sind schon über die Kante verbunden. Im
        // Inneren eines Massivs füllt sich der Talboden mit jedem weiteren Hang.
        if (hoehen.size < 2 || hoehen.size == 2 && ecke in gratenden) continue
        val ort = requireNotNull(geometrie.punkt(ecke))
        val anteil = .46f + (hoehen.size - 2) * .09f
        val hoehe = .6f * hoehen.min() + .4f * hoehen.max()
        ecksaettel[ecke] = GelaendeMeshVektor(ort.x, BERGFUSS + (hoehe - BERGFUSS) * anteil, ort.z)
    }
    val profile = binnen.mapValues { (kante, hoehen) ->
        geometrie.gratprofil(kante, hoehen[0], hoehen[1], ecksaettel[kante.anfang], ecksaettel[kante.ende], gesperrt)
    }

    val fels = Bergflaechen()
    val schiefer = Bergflaechen()
    val schnee = Bergflaechen()
    for ((position, spitze) in gipfel) {
        if (!zeichnen(position)) continue
        val dreieck = geometrie.dreieck(position)
        val feld = position.zuKartenFeld()
        val ecken = feld.ecken()
        val zufall = position.feldZufall()
        val fuss = buildList {
            feld.kanten().forEachIndexed { i, kante ->
                val j = (i + 1) % 3
                val start = ecksaettel[ecken[i]]
                val ende = ecksaettel[ecken[j]]
                if (start != null) add(start)
                val profil = profile[kante]
                if (profil != null) {
                    addAll(if (ecken[i] == kante.anfang) profil else profil.asReversed())
                } else {
                    val a = dreieck.ecken[i]
                    val b = dreieck.ecken[j]
                    fun auslaeufer(t: Float): GelaendeMeshVektor {
                        val punkt = a + (b - a) * t
                        val abstand = if (kante in schienen) .43f else .09f + zufall.nextFloat() * .12f
                        val p = punkt + (dreieck.mittelpunkt - punkt) * abstand
                        return GelaendeMeshVektor(p.x, BERGFUSS, p.z)
                    }
                    val links = auslaeufer(if (ecken[i] in gesperrt) .29f else .17f)
                    val rechts = auslaeufer(if (ecken[j] in gesperrt) .71f else .83f)
                    add(links)
                    add(auslaeufer(.4f + zufall.nextFloat() * .2f))
                    add(rechts)
                    // Freiliegende Felswände schließen den Grat innerhalb des Bergfeldes.
                    if (start != null) fels.dreieck(start, links, start.copy(y = BERGFUSS))
                    if (ende != null) fels.dreieck(rechts, ende, ende.copy(y = BERGFUSS))
                }
            }
        }
        // Auch beim Wechsel der Detailstufe bleiben sämtliche Randpunkte gleich.
        if (uebersicht) {
            for (i in fuss.indices) fels.dreieck(fuss[i], fuss[(i + 1) % fuss.size], spitze)
            continue
        }
        // Ein unregelmäßiger Kranz bricht die geraden Flanken. An Übergängen
        // zieht er sich in Richtung des Nachbargipfels, auf der Talseite fällt er ab.
        val hoch = spitze.y > SCHNEEGRENZE
        val hang = fuss.map { p ->
            val grat = p.y > BERGFUSS
            val t = when {
                grat -> .51f + zufall.nextFloat() * .22f
                hoch -> .19f + (spitze.y - SCHNEEGRENZE) * .58f + zufall.nextFloat() * .13f
                else -> .39f + zufall.nextFloat() * .26f
            }
            val abstieg = if (grat) t * .76f else t + zufall.nextFloat() * .18f - .09f
            GelaendeMeshVektor(spitze.x + (p.x - spitze.x) * t, spitze.y + (p.y - spitze.y) * abstieg,
                spitze.z + (p.z - spitze.z) * t)
        }
        for (i in fuss.indices) {
            val j = (i + 1) % fuss.size
            val wand = if (i > 0 && zufall.nextFloat() < .24f) schiefer else fels
            val kamm = if (hoch) schnee else wand
            // Die Diagonale folgt dem höheren Felssporn. Schnee kann dadurch
            // durchgehend über einen hohen Pass bis zum nächsten Gipfel reichen.
            val a = if (fuss[i].y >= fuss[j].y) i else j
            val b = if (a == i) j else i
            wand.dreieck(fuss[a], fuss[b], hang[b])
            val grat = if (fuss[a].y > SCHNEEGRENZE) kamm else wand
            grat.dreieck(fuss[a], hang[b], hang[a])
            kamm.dreieck(hang[i], hang[j], spitze)
        }
    }
    return GebirgsMesh(fels.baueOderNull() ?: return null, schiefer.baueOderNull(), schnee.baueOderNull())
}

internal class Bergflaechen {
    private val ecken = mutableListOf<GelaendeMeshEcke>()
    private val indizes = mutableListOf<Int>()

    fun dreieck(
        a: GelaendeMeshVektor,
        b: GelaendeMeshVektor,
        c: GelaendeMeshVektor,
    ) {
        var punkte = listOf(a, b, c)
        var normale = punkte.flaechenNormale()
        if (normale.y < 0f) {
            punkte = listOf(a, c, b)
            normale = punkte.flaechenNormale()
        }
        val ersterIndex = ecken.size
        punkte.forEach { punkt -> ecken += GelaendeMeshEcke(punkt, normale) }
        indizes += listOf(ersterIndex, ersterIndex + 1, ersterIndex + 2)
    }

    fun baueOderNull(): GelaendeMeshDaten? = if (ecken.isEmpty()) {
        null
    } else {
        GelaendeMeshDaten(ecken.toList(), indizes.toList())
    }
}

private fun List<GelaendeMeshVektor>.flaechenNormale(): GelaendeMeshVektor {
    val kreuzprodukt = (this[1] - this[0]).kreuz(this[2] - this[0])
    val laenge = sqrt(
        kreuzprodukt.x * kreuzprodukt.x +
            kreuzprodukt.y * kreuzprodukt.y +
            kreuzprodukt.z * kreuzprodukt.z,
    )
    require(laenge > 0.0001f) { "Eine Gebirgsfläche darf nicht entartet sein." }
    return GelaendeMeshVektor(
        kreuzprodukt.x / laenge,
        kreuzprodukt.y / laenge,
        kreuzprodukt.z / laenge,
    )
}

private operator fun GelaendeMeshVektor.minus(anderer: GelaendeMeshVektor) =
    GelaendeMeshVektor(x - anderer.x, y - anderer.y, z - anderer.z)

private fun GelaendeMeshVektor.kreuz(anderer: GelaendeMeshVektor) = GelaendeMeshVektor(
    x = y * anderer.z - z * anderer.y,
    y = z * anderer.x - x * anderer.z,
    z = x * anderer.y - y * anderer.x,
)
