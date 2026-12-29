package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import com.google.android.filament.View
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenFeld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenKante
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.ecken
import io.github.sceneview.math.Position
import io.github.sceneview.utils.screenToRay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal fun View.kartenStrahl(pixel: Offset): KartenHoverStrahl? =
    screenToRay(pixel.x, pixel.y)?.let {
        KartenHoverStrahl(
            GelaendeMeshVektor(it.origin.x, it.origin.y, it.origin.z),
            GelaendeMeshVektor(it.direction.x, it.direction.y, it.direction.z),
        )
    }

internal fun KartenHoverStrahl.bauwerk(ziele: List<BauwerkHoverZiel>): BauwerkHoverZiel? =
    ziele.findeTreffer(ursprung.x, ursprung.y, ursprung.z, richtung.x, richtung.y, richtung.z)

/** Schnitt mit einer waagerechten Ebene vor der Kamera. */
internal fun KartenHoverStrahl.schnittpunkt(hoehe: Float): BrettPunkt? {
    if (abs(richtung.y) < 0.0001f) return null
    val t = (hoehe - ursprung.y) / richtung.y
    if (t < 0f) return null
    return BrettPunkt(ursprung.x + t * richtung.x, ursprung.z + t * richtung.z)
}

internal fun KartenHoverStrahl.streckenEcke(
    geometrie: SpielbrettGeometrie,
    ziele: List<BauwerkHoverZiel>,
): KartenEcke? {
    bauwerk(ziele)?.ecke?.let { return it }
    val punkt = schnittpunkt(PLANUNGS_RASTER_HOEHE) ?: return null
    val treffer = geometrie.unbegrenzterTreffer(punkt) ?: return null
    return treffer.position.zuKartenFeld().ecken()[treffer.naechsteEcke]
}

private fun ObjektAbmessungen.schwebekartenUmriss(
    asset: SpielbrettModellAsset?,
    durchmesser: Float = radius * 2f,
): SchwebekartenUmriss {
    if (asset == null) return SchwebekartenUmriss(radius * 2f, radius * 2f, hoehe)
    val massstab = asset.massstabFuerGrundflaeche(durchmesser)
    return SchwebekartenUmriss(asset.breite * massstab, asset.tiefe * massstab, asset.hoehe * massstab)
}

internal data class BauwerkHoverZiel(
    val schluessel: String,
    val typ: SpielObjektTyp,
    val trefferAnfang: Position,
    val trefferEnde: Position,
    val trefferRadius: Float,
    val prioritaet: Int,
    val infoPosition: Position,
    val ecke: KartenEcke? = null,
    val kante: KartenKante? = null,
    val objektId: String? = null,
    val objektIds: List<String> = emptyList(),
    val feld: KartenFeld? = null,
    val kartenUmriss: SchwebekartenUmriss? = null,
    val trefferPfade: List<List<Position>> = emptyList(),
    val kais: List<Hafenkai> = emptyList(),
) {
    fun kartenOrt(): KartenOrt? = when {
        feld != null -> KartenOrt.Feld(feld)
        ecke != null -> KartenOrt.Ecke(ecke)
        kante != null -> KartenOrt.Kante(kante)
        else -> null
    }

    fun trefferWertung(
        ursprungX: Float,
        ursprungY: Float,
        ursprungZ: Float,
        richtungX: Float,
        richtungY: Float,
        richtungZ: Float,
    ): Float? {
        fun abstand(a: Position, b: Position) = quadratischerAbstandZwischenStrahlUndStrecke(
            ursprungX = ursprungX,
            ursprungY = ursprungY,
            ursprungZ = ursprungZ,
            richtungX = richtungX,
            richtungY = richtungY,
            richtungZ = richtungZ,
            anfang = a,
            ende = b,
        )
        val abstandQuadrat = if (trefferPfade.isEmpty()) abstand(trefferAnfang, trefferEnde)
            else trefferPfade.minOf { pfad -> (1..pfad.lastIndex).minOf { abstand(pfad[it - 1], pfad[it]) } }
        val radiusQuadrat = trefferRadius * trefferRadius
        var wert = abstandQuadrat / radiusQuadrat
        // Jeder Steg ist Teil desselben Hafens. Freie Bereiche zwischen den
        // Stegen bleiben für die Auswahl der Schienen und Schiffe zugänglich.
        for (kai in kais) {
            fun punkt(r: Float, y: Float) = Position(
                trefferAnfang.x + kai.versatz.x + kai.richtung.x * r, y,
                trefferAnfang.z + kai.versatz.z + kai.richtung.z * r,
            )
            val radius = .13f
            val innen = punkt(.50f, OBJEKT_BASIS_HOEHE)
            val aussen = punkt(kai.kopf, WASSER_DREIECK_HOEHE + .13f)
            wert = minOf(wert, abstand(innen, aussen) / (radius * radius))
            if (kai.kran) {
                val kran = punkt(kai.kranPosition, OBJEKT_BASIS_HOEHE)
                val spitze = punkt(kai.kranPosition, OBJEKT_BASIS_HOEHE + .55f)
                wert = minOf(wert, abstand(kran, spitze) / (radius * radius))
            }
        }
        return wert.takeIf { it <= 1f }
    }
}

internal fun EckObjektAuflage.station(plan: Gleisplan) = when (typ.form) {
    SpielObjektForm.MARKIERUNG, SpielObjektForm.TEICH -> null
    else -> plan.stationen[position]
}

internal fun List<Gleispunkt>.positionen(hoehe: Float) = map { Position(it.ort.x, hoehe, it.ort.z) }
internal fun Gleisstrecke.positionen() = punkte.positionen(GLEIS_OBERKANTE)

internal fun erstelleBauwerkHoverZiele(
    modell: Spielbrett3DModell,
    geometrie: SpielbrettGeometrie,
    gleisplan: Gleisplan,
): List<BauwerkHoverZiel> = buildList {
    modell.kantenObjekte
        .filter { objekt -> objekt.typ.hatHoverInfo && !objekt.istLandfahrt && !objekt.istKapitelFahrt && !objekt.erinnerung }
        .forEach { objekt ->
            val schiff = objekt.typ.form == SpielObjektForm.FRACHTSCHIFF
            val fahrt = if (schiff) objekt.frachtschifffahrt(geometrie, gleisplan) else null
            val hoverKanten = if (fahrt?.pendelt == true) fahrt.abschnitte.map { it.kante } else listOf(objekt.position)
            hoverKanten.forEachIndexed route@ { index, kante ->
                val teil = fahrt?.abschnitte?.get(index)
                val anfang = teil?.hin?.first()?.ort ?: geometrie.punkt(kante.anfang) ?: return@route
                val ende = if (fahrt?.pendelt == false) anfang
                    else teil?.hin?.last()?.ort ?: geometrie.punkt(kante.ende) ?: return@route
                val hoehe = if (schiff) WASSER_DREIECK_HOEHE + .12f else OBJEKT_BASIS_HOEHE + .12f
                val figur = objekt.truppenpunkt(anfang,ende)
                val mitteX = figur?.x ?: ((anfang.x + ende.x) / 2f)
                val mitteZ = figur?.z ?: ((anfang.z + ende.z) / 2f)
                val laenge = hypot(ende.x - anfang.x, ende.z - anfang.z)
                val asset = objekt.typ.modellAsset
                val gleis = if (objekt.typ.form == SpielObjektForm.SCHIENE) {
                    gleisplan.strecken.getValue(kante).positionen()
                } else null
                val kartenUmriss = when {
                    gleis != null -> SchwebekartenUmriss(laenge, 0.28f, GLEIS_OBERKANTE - OBJEKT_BASIS_HOEHE)
                    asset == null -> SchwebekartenUmriss(laenge, 0.12f, 0.16f)
                    else -> {
                        val massstab = asset.massstabFuerGrundflaeche(0.65f)
                        SchwebekartenUmriss(asset.breite * massstab, asset.tiefe * massstab, asset.hoehe * massstab)
                    }
                }
                add(
                    BauwerkHoverZiel(
                        schluessel = "kante:$kante:${objekt.typ.name}:${objekt.objektIds.joinToString()}",
                        typ = objekt.typ,
                        trefferPfade = when {
                            gleis != null -> listOf(gleis)
                            teil != null && fahrt.pendelt -> listOf(gleisplan.seewege.getValue(kante).positionen(hoehe))
                            else -> emptyList()
                        },
                        trefferAnfang = figur?.let { Position(it.x,hoehe,it.z) } ?: gleis?.first() ?: Position(
                            x = anfang.x,
                            y = hoehe,
                            z = anfang.z,
                        ),
                        trefferEnde = figur?.let { Position(it.x,hoehe+.26f,it.z) } ?: gleis?.last() ?: Position(
                            x = ende.x,
                            y = hoehe,
                            z = ende.z,
                        ),
                        trefferRadius = if (figur!=null) .45f else .30f,
                        prioritaet = when {
                            figur!=null -> 0 // Bei Überlappung mit einem Standort zählt der nähere Treffer.
                            objekt.typ.form==SpielObjektForm.PANZER || objekt.typ.form==SpielObjektForm.KRIEGSSCHIFF -> 1
                            else -> 2
                        },
                        infoPosition = Position(
                            x = mitteX,
                            y = OBJEKT_BASIS_HOEHE + 0.78f,
                            z = mitteZ,
                        ),
                        kante = objekt.position,
                        objektId = objekt.objektId,
                        objektIds = objekt.objektIds,
                        kartenUmriss = kartenUmriss,
                    ),
                )
            }
        }

    modell.feldObjekte
        .filter { objekt -> objekt.typ.hatHoverInfo }
        .forEach { objekt ->
            val mitte = geometrie.dreieck(objekt.position).platz(objekt.typ).ort
            val abmessungen = objekt.typ.feldAbmessungen()
            add(
                BauwerkHoverZiel(
                    schluessel = "feld:${objekt.position}:${objekt.typ.name}",
                    typ = objekt.typ,
                    feld = objekt.position.zuKartenFeld(),
                    trefferAnfang = Position(
                        x = mitte.x,
                        y = objekt.typ.feldBasisHoehe,
                        z = mitte.z,
                    ),
                    trefferEnde = Position(
                        x = mitte.x,
                        y = objekt.typ.feldBasisHoehe + abmessungen.hoehe,
                        z = mitte.z,
                    ),
                    trefferRadius = max(abmessungen.radius * 1.35f, 0.44f),
                    prioritaet = 1,
                    infoPosition = Position(
                        x = mitte.x,
                        y = objekt.typ.feldBasisHoehe + abmessungen.hoehe + 0.42f,
                        z = mitte.z,
                    ),
                    kartenUmriss = objekt.typ.feldKartenUmriss(abmessungen),
                ),
            )
        }

    modell.eckObjekte
        .filter { objekt -> objekt.typ.hatHoverInfo }
        .forEach { objekt ->
            val punkt = geometrie.punkt(objekt.position) ?: return@forEach
            val abmessungen = objekt.typ.eckAbmessungen()
            val station = objekt.station(gleisplan)
            val halle = station?.halle
            val hoehe = if (halle == null) abmessungen.hoehe else max(
                (halle.modell.hoehe + (halle.aufsatz?.hoehe ?: 0f)) * halle.massstab,
                if (station.kais.isEmpty()) 0f else 0.65f,
            )
            add(
                BauwerkHoverZiel(
                    schluessel = "ecke:${objekt.position}:${objekt.typ.name}",
                    typ = objekt.typ,
                    trefferAnfang = Position(
                        x = punkt.x,
                        y = OBJEKT_BASIS_HOEHE,
                        z = punkt.z,
                    ),
                    ecke = objekt.position,
                    trefferEnde = Position(
                        x = punkt.x,
                        y = OBJEKT_BASIS_HOEHE + hoehe,
                        z = punkt.z,
                    ),
                    kais = station?.kais.orEmpty(),
                    trefferRadius = if (station?.hafen == true) station.radius + 0.04f
                        else halle?.torAbstand ?: max(abmessungen.radius * 1.55f, 0.48f),
                    prioritaet = 0,
                    infoPosition = Position(
                        x = punkt.x,
                        y = OBJEKT_BASIS_HOEHE + hoehe + 0.42f,
                        z = punkt.z,
                    ),
                    kartenUmriss = if (halle == null) abmessungen.schwebekartenUmriss(objekt.typ.modellAsset)
                        else SchwebekartenUmriss(halle.modell.breite * halle.massstab,
                            halle.modell.tiefe * halle.massstab, hoehe),
                ),
            )
        }
}

private val SpielObjektTyp.hatHoverInfo: Boolean
    get() = when (form) {
        SpielObjektForm.TEICH,
        SpielObjektForm.MARKIERUNG -> false
        else -> true
    }

internal fun List<BauwerkHoverZiel>.findeTreffer(
    ursprungX: Float,
    ursprungY: Float,
    ursprungZ: Float,
    richtungX: Float,
    richtungY: Float,
    richtungZ: Float,
): BauwerkHoverZiel? = mapNotNull { ziel ->
    ziel.trefferWertung(
        ursprungX = ursprungX,
        ursprungY = ursprungY,
        ursprungZ = ursprungZ,
        richtungX = richtungX,
        richtungY = richtungY,
        richtungZ = richtungZ,
    )?.let { wertung -> ziel to wertung }
}.minWithOrNull(
    compareBy<Pair<BauwerkHoverZiel, Float>> { (ziel, _) -> ziel.prioritaet }
        .thenBy { (_, wertung) -> wertung },
)?.first

internal fun List<BauwerkHoverZiel>.angehefteteZieleFuer(
    ziel: BauwerkHoverZiel,
): List<BauwerkHoverZiel> {
    if (ziel.typ.form != SpielObjektForm.HAUPTBAHNHOF) return listOf(ziel)
    val spieler = ziel.typ.spieler.singleOrNull() ?: return listOf(ziel)
    return filter { kandidat ->
        spieler in kandidat.typ.spieler && kandidat.typ.form != SpielObjektForm.SCHIENE
    }
        .distinctBy(BauwerkHoverZiel::schluessel)
        .sortedBy { if (it.schluessel == ziel.schluessel) 0 else 1 }
}

internal fun quadratischerAbstandZwischenStrahlUndStrecke(
    ursprungX: Float,
    ursprungY: Float,
    ursprungZ: Float,
    richtungX: Float,
    richtungY: Float,
    richtungZ: Float,
    anfang: Position,
    ende: Position,
): Float {
    val segmentX = ende.x - anfang.x
    val segmentY = ende.y - anfang.y
    val segmentZ = ende.z - anfang.z
    val strahlLaengeQuadrat =
        richtungX * richtungX + richtungY * richtungY + richtungZ * richtungZ
    val segmentLaengeQuadrat =
        segmentX * segmentX + segmentY * segmentY + segmentZ * segmentZ
    if (strahlLaengeQuadrat <= 0.000001f) return Float.POSITIVE_INFINITY

    fun abstandQuadrat(strahlAnteil: Float, segmentAnteil: Float): Float {
        val strahlX = ursprungX + richtungX * strahlAnteil
        val strahlY = ursprungY + richtungY * strahlAnteil
        val strahlZ = ursprungZ + richtungZ * strahlAnteil
        val segmentPunktX = anfang.x + segmentX * segmentAnteil
        val segmentPunktY = anfang.y + segmentY * segmentAnteil
        val segmentPunktZ = anfang.z + segmentZ * segmentAnteil
        val deltaX = strahlX - segmentPunktX
        val deltaY = strahlY - segmentPunktY
        val deltaZ = strahlZ - segmentPunktZ
        return deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ
    }

    fun strahlAnteilZu(punkt: Position): Float = (
        ((punkt.x - ursprungX) * richtungX +
            (punkt.y - ursprungY) * richtungY +
            (punkt.z - ursprungZ) * richtungZ) /
            strahlLaengeQuadrat
        ).coerceAtLeast(0f)

    var minimum = abstandQuadrat(strahlAnteilZu(anfang), 0f)
    minimum = min(minimum, abstandQuadrat(strahlAnteilZu(ende), 1f))
    if (segmentLaengeQuadrat <= 0.000001f) return minimum

    val segmentAnteilAmUrsprung = (
        ((ursprungX - anfang.x) * segmentX +
            (ursprungY - anfang.y) * segmentY +
            (ursprungZ - anfang.z) * segmentZ) /
            segmentLaengeQuadrat
        ).coerceIn(0f, 1f)
    minimum = min(minimum, abstandQuadrat(0f, segmentAnteilAmUrsprung))

    val ursprungZuAnfangX = ursprungX - anfang.x
    val ursprungZuAnfangY = ursprungY - anfang.y
    val ursprungZuAnfangZ = ursprungZ - anfang.z
    val richtungMalSegment =
        richtungX * segmentX + richtungY * segmentY + richtungZ * segmentZ
    val richtungMalUrsprung =
        richtungX * ursprungZuAnfangX +
            richtungY * ursprungZuAnfangY +
            richtungZ * ursprungZuAnfangZ
    val segmentMalUrsprung =
        segmentX * ursprungZuAnfangX +
            segmentY * ursprungZuAnfangY +
            segmentZ * ursprungZuAnfangZ
    val nenner = strahlLaengeQuadrat * segmentLaengeQuadrat -
        richtungMalSegment * richtungMalSegment
    if (abs(nenner) > 0.000001f) {
        val strahlAnteil = (
            richtungMalSegment * segmentMalUrsprung -
                segmentLaengeQuadrat * richtungMalUrsprung
            ) / nenner
        val segmentAnteil = (
            strahlLaengeQuadrat * segmentMalUrsprung -
                richtungMalSegment * richtungMalUrsprung
            ) / nenner
        if (strahlAnteil >= 0f && segmentAnteil in 0f..1f) {
            minimum = min(minimum, abstandQuadrat(strahlAnteil, segmentAnteil))
        }
    }
    return minimum
}

private fun SpielObjektTyp.feldKartenUmriss(abmessungen: ObjektAbmessungen): SchwebekartenUmriss {
    if (form == SpielObjektForm.GESCHAEFTSBANK) {
        // Die lesbare Tafelbreite bleibt unabhängig von der Größe und Stufe der Bank.
        return abmessungen.schwebekartenUmriss(SpielbrettModellAsset.GESCHAEFTSBANK, durchmesser = 0.94f)
    }
    return abmessungen.schwebekartenUmriss(modellAsset, feldGrundflaechenDurchmesser(abmessungen.radius))
}
