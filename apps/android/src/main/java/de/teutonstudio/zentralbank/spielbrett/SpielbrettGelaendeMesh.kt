package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.binnenmeerFelder
import kotlin.math.abs
import kotlin.math.sqrt

internal const val GELAENDE_BEVEL_BREITE = 0.24f
internal const val GELAENDE_BEVEL_HOEHE = 0.10f
internal const val WASSER_DREIECK_HOEHE = 0.045f

internal data class GelaendeMeshVektor(
    val x: Float,
    val y: Float,
    val z: Float,
)

internal data class GelaendeMeshEcke(
    val position: GelaendeMeshVektor,
    val normale: GelaendeMeshVektor,
)

internal data class GelaendeMeshDaten(
    val ecken: List<GelaendeMeshEcke>,
    val indizes: List<Int>,
) {
    init {
        require(ecken.isNotEmpty())
        require(indizes.isNotEmpty() && indizes.size % 3 == 0)
        require(indizes.all { it in ecken.indices })
    }
}

internal data class WasserMeshes(
    val meer: GelaendeMeshDaten,
    val binnen: GelaendeMeshDaten?,
    val kueste: Kueste?,
)

/** Zwei gemeinsame Rasterflächen statt eines Scene-Nodes je Dreieck. */
internal fun erstelleBearbeitungsRasterMeshes(
    geometrie: SpielbrettGeometrie,
): List<GelaendeMeshDaten> = (0..1).mapNotNull { farbIndex ->
    erstelleFlachesDreiecksMesh(
        geometrie.dreiecke.asSequence().filterIndexed { index, _ -> index % 2 == farbIndex },
        OBERFLAECHEN_ABSTAND,
    )
}

/**
 * Erzeugt je Gelaendetyp ein gemeinsames Mesh. Nur Landauflagen werden aufgenommen;
 * Spezialauflagen behalten ihre bisherige, nicht abgeschraegte Darstellung.
 */
internal fun erstelleAbgeschraegteGelaendeMeshes(
    geometrie: SpielbrettGeometrie,
    auflagen: List<DreieckAuflage>,
    oberkante: Float = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE,
    bevelHoehe: Float = GELAENDE_BEVEL_HOEHE,
    bevelBreite: Float = GELAENDE_BEVEL_BREITE,
    geschlossenesLand: Set<DreieckPosition> = emptySet(),
): Map<DreieckTyp, GelaendeMeshDaten> = auflagen
    .asSequence()
    .filter { it.ebene == AuflagenEbene.LAND }
    .groupBy(DreieckAuflage::typ)
    .mapValues { (_, landauflagen) ->
        GelaendeMeshErsteller(
            basisY = OBERFLAECHEN_ABSTAND,
            obenY = oberkante,
            bevelBreite = bevelBreite,
            bevelHoehe = bevelHoehe,
        ).apply {
            landauflagen.forEach { auflage ->
                fuegeDreieckHinzu(geometrie.dreieck(auflage.position), geschlossenesLand)
            }
        }.baue()
    }

/** Fasst alle Wasserfelder zu einer ebenen Oberfläche zusammen. */
internal fun erstelleWasserMesh(
    geometrie: SpielbrettGeometrie,
    auflagen: List<DreieckAuflage>,
): GelaendeMeshDaten? = erstelleFlachesDreiecksMesh(wasserdreiecke(geometrie, auflagen), WASSER_DREIECK_HOEHE)

internal fun erstelleFlachesDreiecksMesh(
    dreiecke: Sequence<GrundDreieck>,
    hoehe: Float,
    kueste: List<BrettPunkt> = emptyList(),
    aussenFaktor: Float = 1f,
): GelaendeMeshDaten? {
    val ecken = mutableListOf<GelaendeMeshEcke>()
    val indizes = mutableListOf<Int>()
    val normale = GelaendeMeshVektor(0f, 1f, 0f)
    dreiecke.forEach { dreieck ->
        val basis = ecken.size
        dreieck.ecken.forEach { punkt ->
            ecken.add(GelaendeMeshEcke(GelaendeMeshVektor(punkt.x, hoehe, punkt.z), normale))
        }
        val (a, b, c) = dreieck.ecken
        val nachOben = (b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z) > 0f
        indizes += if (nachOben) listOf(basis, basis + 1, basis + 2)
            else listOf(basis, basis + 2, basis + 1)
    }
    // Das Außenmeer setzt dasselbe Mesh mit unveränderter Höhe und Normale fort.
    for (i in kueste.indices) {
        val a = kueste[i]
        val b = kueste[(i + 1) % kueste.size]
        val basis = ecken.size
        for (punkt in listOf(a, b, b * aussenFaktor, a * aussenFaktor)) {
            ecken.add(GelaendeMeshEcke(GelaendeMeshVektor(punkt.x, hoehe, punkt.z), normale))
        }
        indizes += listOf(basis, basis + 1, basis + 2, basis, basis + 2, basis + 3)
    }
    return if (indizes.isEmpty()) null else GelaendeMeshDaten(ecken, indizes)
}

private fun wasserdreiecke(
    geometrie: SpielbrettGeometrie,
    auflagen: List<DreieckAuflage>,
): Sequence<GrundDreieck> {
    val landPositionen = auflagen.asSequence().filter { it.ebene == AuflagenEbene.LAND }
        .map(DreieckAuflage::position).toHashSet()
    return geometrie.dreiecke.asSequence().filterNot { it.position in landPositionen }
}

/** Das Gitter in geometrischer Reihenfolge durchlaufen: UNTEN, OBEN, dann
 * das nächste Paar. Die äußeren Zeilen beginnen bzw. enden mit einem halben Paar. */
internal fun SpielbrettGeometrie.zeilenweise(): Sequence<DreieckPosition> = sequence {
    val hex = requireNotNull(hexagon)
    val mitteZ = hex.zentrum.y / 2
    val mitteS = (hex.zentrum.x - mitteZ) / 2
    val r = hex.radius
    for (z in -r until r) {
        val links = 2 * maxOf(-r, -r-z) - if (z < 0) 1 else 0
        val ende = 2 * minOf(r, r-z) - if (z >= 0) 1 else 0
        for (i in links until ende) {
            val richtung = if (i % 2 == 0) DreieckAusrichtung.UNTEN else DreieckAusrichtung.OBEN
            yield(DreieckPosition(mitteZ+z, mitteS+Math.floorDiv(i,2), richtung))
        }
    }
}

private fun List<DreieckAuflage>.landPositionen() = asSequence()
    .filter { it.ebene == AuflagenEbene.LAND }.map { it.position }.toHashSet()

internal fun binnenmeerDreiecke(geometrie: SpielbrettGeometrie, auflagen: List<DreieckAuflage>) =
    geometrie.binnenmeer(auflagen.landPositionen())

private fun SpielbrettGeometrie.binnenmeer(land: Set<DreieckPosition>): Set<DreieckPosition> {
    if (land.isEmpty()) return emptySet()
    return requireNotNull(hexagon).binnenmeerFelder(land.map { it.zuKartenFeld() })
        .mapTo(hashSetOf()) { it.zu3DPosition() }
}

/** Ein gerader Wasserstreifen braucht höchstens zwei Dreiecke, unabhängig von seiner Länge.
 * Die Küstenkante und die Trennung von Binnen- und Außenmeer bleiben feldgenau. */
private fun SpielbrettGeometrie.meeresstreifen(
    land: Set<DreieckPosition>, binnen: Set<DreieckPosition>,
): Sequence<GrundDreieck> = sequence {
    var start: DreieckPosition? = null
    var ende: DreieckPosition? = null
    suspend fun SequenceScope<GrundDreieck>.abschliessen() {
        val links = start ?: return
        val rechts = requireNotNull(ende)
        val a = grundDreieck(links, ursprung).ecken
        val b = grundDreieck(rechts, ursprung).ecken
        val obenRechts = if (rechts.ausrichtung == DreieckAusrichtung.UNTEN) b[1] else b[0]
        val untenRechts = if (rechts.ausrichtung == DreieckAusrichtung.UNTEN) b[2] else b[1]
        if (obenRechts != a[0]) yield(GrundDreieck(links, listOf(a[0], obenRechts, a[2])))
        if (untenRechts != a[2]) yield(GrundDreieck(rechts, listOf(obenRechts, untenRechts, a[2])))
        start = null
    }
    for (p in zeilenweise()) {
        val wasser = p !in land && p !in binnen
        if (!wasser || p.zeile != start?.zeile) abschliessen()
        if (wasser) {
            if (start == null) start = p
            ende = p
        }
    }
    abschliessen()
}

internal fun erstelleWasserMeshes(geometrie: SpielbrettGeometrie, auflagen: List<DreieckAuflage>): WasserMeshes {
    val land = auflagen.landPositionen()
    val binnen = geometrie.binnenmeer(land)
    val meer = geometrie.meeresstreifen(land, binnen)
    return WasserMeshes(
        meer = requireNotNull(erstelleFlachesDreiecksMesh(meer, WASSER_DREIECK_HOEHE,
            geometrie.aussenKontur(), maxOf(64f, 10_000f / geometrie.tiefe))),
        binnen = erstelleFlachesDreiecksMesh(binnen.asSequence().map(geometrie::dreieck), WASSER_DREIECK_HOEHE),
        kueste = erstelleKueste(geometrie, auflagen, binnen),
    )
}

internal fun GrundDreieck.eingerueckteEcken(breite: Float): List<BrettPunkt> {
    val innenRadius = abstandZuGerade(mittelpunkt, ecken[0], ecken[1])
    val faktor = (1f - breite / innenRadius).coerceIn(0.5f, 0.95f)
    return ecken.map { ecke ->
        BrettPunkt(
            x = mittelpunkt.x + (ecke.x - mittelpunkt.x) * faktor,
            z = mittelpunkt.z + (ecke.z - mittelpunkt.z) * faktor,
        )
    }
}

// Kantenfolge wie in grundDreieck: (a,b,c) unten und (b,d,c) oben.
private fun DreieckPosition.nachbar(kante: Int): DreieckPosition {
    return if (ausrichtung == DreieckAusrichtung.UNTEN) {
        DreieckPosition(if (kante == 0) zeile - 1 else zeile,
            if (kante == 2) spalte - 1 else spalte, DreieckAusrichtung.OBEN)
    } else {
        DreieckPosition(if (kante == 1) zeile + 1 else zeile,
            if (kante == 0) spalte + 1 else spalte, DreieckAusrichtung.UNTEN)
    }
}

internal class GelaendeMeshErsteller(
    private val basisY: Float,
    private val obenY: Float,
    private val bevelBreite: Float,
    private val bevelHoehe: Float,
) {
    private val ecken = mutableListOf<GelaendeMeshEcke>()
    private val indizes = mutableListOf<Int>()

    fun fuegeDreieckHinzu(dreieck: GrundDreieck, geschlossenesLand: Set<DreieckPosition> = emptySet()) {
        val aussen = dreieck.ecken
        val innen = dreieck.eingerueckteEcken(bevelBreite)
        val bevelBeginnY = obenY - bevelHoehe
        val geschlossen = dreieck.position in geschlossenesLand

        fuegeDreiecksflaecheHinzu(
            punkte = innen.map { punkt -> GelaendeMeshVektor(punkt.x, obenY, punkt.z) },
            normale = GelaendeMeshVektor(0f, 1f, 0f),
        )

        aussen.indices.forEach { index ->
            val naechsterIndex = (index + 1) % aussen.size
            val a = aussen[index]
            val b = aussen[naechsterIndex]
            val innenA = innen[index]
            val innenB = innen[naechsterIndex]
            val deltaX = b.x - a.x
            val deltaZ = b.z - a.z
            val aussenNormale = normalisiere(deltaZ, 0f, -deltaX)

            // Nur die senkrechten, von gleich hohem Land verdeckten
            // Innenflächen entfallen. Die Schrägen bleiben erhalten.
            if (!geschlossen || dreieck.position.nachbar(index) !in geschlossenesLand) fuegeViereckHinzu(
                punkte = listOf(
                    GelaendeMeshVektor(a.x, basisY, a.z),
                    GelaendeMeshVektor(b.x, basisY, b.z),
                    GelaendeMeshVektor(b.x, bevelBeginnY, b.z),
                    GelaendeMeshVektor(a.x, bevelBeginnY, a.z),
                ),
                normale = aussenNormale,
            )

            fuegeViereckHinzu(
                punkte = listOf(
                    GelaendeMeshVektor(a.x, bevelBeginnY, a.z),
                    GelaendeMeshVektor(b.x, bevelBeginnY, b.z),
                    GelaendeMeshVektor(innenB.x, obenY, innenB.z),
                    GelaendeMeshVektor(innenA.x, obenY, innenA.z),
                ),
                normale = normalisiere(
                    x = aussenNormale.x * bevelHoehe,
                    y = bevelBreite,
                    z = aussenNormale.z * bevelHoehe,
                ),
            )
        }
    }

    fun baue(): GelaendeMeshDaten = GelaendeMeshDaten(
        ecken = ecken.toList(),
        indizes = indizes.toList(),
    )

    private fun fuegeDreiecksflaecheHinzu(
        punkte: List<GelaendeMeshVektor>,
        normale: GelaendeMeshVektor,
    ) {
        require(punkte.size == 3)
        val ersterIndex = fuegeEckenHinzu(punkte, normale)
        // Die Grunddreiecke laufen in der XZ-Ebene im Uhrzeigersinn; umgekehrt zeigt die
        // Deckflaeche nach oben.
        indizes += listOf(ersterIndex, ersterIndex + 2, ersterIndex + 1)
    }

    private fun fuegeViereckHinzu(
        punkte: List<GelaendeMeshVektor>,
        normale: GelaendeMeshVektor,
    ) {
        require(punkte.size == 4)
        val ersterIndex = fuegeEckenHinzu(punkte, normale)
        indizes += listOf(
            ersterIndex,
            ersterIndex + 2,
            ersterIndex + 1,
            ersterIndex,
            ersterIndex + 3,
            ersterIndex + 2,
        )
    }

    private fun fuegeEckenHinzu(
        punkte: List<GelaendeMeshVektor>,
        normale: GelaendeMeshVektor,
    ): Int = ecken.size.also {
        punkte.forEach { punkt -> ecken += GelaendeMeshEcke(punkt, normale) }
    }
}

private fun abstandZuGerade(
    punkt: BrettPunkt,
    a: BrettPunkt,
    b: BrettPunkt,
): Float {
    val deltaX = b.x - a.x
    val deltaZ = b.z - a.z
    val laenge = sqrt(deltaX * deltaX + deltaZ * deltaZ)
    return abs(deltaZ * punkt.x - deltaX * punkt.z + b.x * a.z - b.z * a.x) / laenge
}

private fun normalisiere(
    x: Float,
    y: Float,
    z: Float,
): GelaendeMeshVektor {
    val laenge = sqrt(x * x + y * y + z * z)
    require(laenge > 0f)
    return GelaendeMeshVektor(x / laenge, y / laenge, z / laenge)
}
