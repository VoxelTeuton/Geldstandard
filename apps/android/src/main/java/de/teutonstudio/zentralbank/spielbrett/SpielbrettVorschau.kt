package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHexagon
import de.teutonstudio.zentralbank.fachlogik.modell.kanten
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val WasserFarbe = Color(0xFF1565A8)

private val VorschauFarbe = Color(0xFF0B3D66)

private val GrundFarbeHell = WasserRasterHell
private val GrundFarbeDunkel = WasserRasterDunkel

/**
 * Diese Vorschau projiziert dieselbe berechnete Brettgeometrie mit Compose Canvas aus
 * [transformation] in eine schräge Ansicht. Sie wird im Inspection Mode sowie für kleine,
 * nicht interaktive Kartenvorschauen verwendet; interaktive Ansichten rendern mit SceneView.
 */
@Composable
internal fun SpielbrettVorschau(
    modell: Spielbrett3DModell,
    transformation: BetrachtungsTransformation,
    modifier: Modifier = Modifier,
) {
    if (modell.hexagon.kugel) {
        Kugelvorschau(modell, transformation, modifier)
        return
    }
    val geometrie = remember(modell.hexagon) {
        berechneSpielbrettGeometrie(modell.hexagon)
    }
    val feldOrte = remember(geometrie, modell.feldObjekte) {
        val bebaut = modell.feldObjekte.filter { it.typ.form != SpielObjektForm.MARKIERUNG }.mapTo(hashSetOf()) { it.position }
        modell.feldObjekte.map { geometrie.dreieck(it.position).platz(it.typ, it.position in bebaut).ort }
    }
    val gleisplan = rememberGleisplan(geometrie, modell)
    val binnen = remember(geometrie, modell.zeigeWasserFlaeche, modell.auflagen) {
        if (modell.zeigeWasserFlaeche) binnenmeerDreiecke(geometrie, modell.auflagen) else emptySet()
    }
    val rasterMitte = geometrie.unbegrenzterTreffer(
        BrettPunkt(transformation.fokusX, transformation.fokusZ),
    )?.position
    val rasterGeometrie = remember(geometrie, rasterMitte) {
        rasterMitte?.let { geometrie.rasterAusschnittUm(it) } ?: geometrie
    }
    val rahmenGeometrie = if (modell.unbegrenztesBearbeitungsRaster) {
        rasterGeometrie
    } else {
        geometrie
    }
    val gebirgsBinnenkanten = remember(modell.auflagen) {
        ermittleGebirgsBinnenkanten(
            modell.auflagen
                .asSequence()
                .filter { auflage ->
                    auflage.ebene == AuflagenEbene.LAND &&
                        auflage.typ.relief == DreieckRelief.GEBIRGE
                }
                .map(DreieckAuflage::position)
                .asIterable(),
        )
    }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Vorschau des 3D-Spielbretts"
        },
    ) {
        drawRect(if (modell.zeigeWasserFlaeche) WasserFarbe else VorschauFarbe)

        val rand = 24.dp.toPx()
        val nutzbareBreite = (size.width - rand * 2f).coerceAtLeast(1f)
        val nutzbareHoehe = (size.height - rand * 2f).coerceAtLeast(1f)
        val azimut = Math.toRadians(transformation.azimutGrad.toDouble())
        val neigung = Math.toRadians(transformation.neigungGrad.toDouble())
        val sinAzimut = sin(azimut).toFloat()
        val cosAzimut = cos(azimut).toFloat()
        val sinNeigung = sin(neigung).toFloat()
        val cosNeigung = cos(neigung).toFloat()

        fun unskalierteProjektion(punkt: VorschauWeltPunkt): VorschauProjektion {
            val x = punkt.x - transformation.fokusX
            val y = punkt.y
            val z = punkt.z - transformation.fokusZ
            return VorschauProjektion(
                horizontal = x * cosAzimut - z * sinAzimut,
                vertikal =
                    x * -sinNeigung * sinAzimut +
                        y * cosNeigung +
                        z * -sinNeigung * cosAzimut,
                tiefe =
                    x * sinAzimut * cosNeigung +
                        y * sinNeigung +
                        z * cosAzimut * cosNeigung,
            )
        }

        val halbeBrettBreite = rahmenGeometrie.breite / 2f + BRETT_RAND
        val halbeBrettTiefe = rahmenGeometrie.tiefe / 2f + BRETT_RAND
        val maximaleHoehe = when {
            modell.eckObjekte.isNotEmpty() -> OBJEKT_BASIS_HOEHE + 0.92f
            modell.auflagen.any { it.ebene == AuflagenEbene.SPEZIAL } ->
                AUFLAGEN_HOEHE + SPEZIAL_AUFLAGEN_HOEHE
            modell.auflagen.isNotEmpty() -> AUFLAGEN_HOEHE
            else -> 0f
        }
        val begrenzungsPunkte = buildList {
            listOf(-halbeBrettBreite, halbeBrettBreite).forEach { x ->
                listOf(-halbeBrettTiefe, halbeBrettTiefe).forEach { z ->
                    add(unskalierteProjektion(VorschauWeltPunkt(x, WASSER_DREIECK_HOEHE, z)))
                    add(unskalierteProjektion(VorschauWeltPunkt(x, maximaleHoehe, z)))
                }
            }
        }
        val projektionsBreite =
            begrenzungsPunkte.maxOf(VorschauProjektion::horizontal) -
                begrenzungsPunkte.minOf(VorschauProjektion::horizontal)
        val projektionsHoehe =
            begrenzungsPunkte.maxOf(VorschauProjektion::vertikal) -
                begrenzungsPunkte.minOf(VorschauProjektion::vertikal)
        val massstab = min(
            nutzbareBreite / projektionsBreite.coerceAtLeast(0.001f),
            nutzbareHoehe / projektionsHoehe.coerceAtLeast(0.001f),
        ) * transformation.zoom
        val ursprung = Offset(size.width / 2f, size.height / 2f)

        fun VorschauWeltPunkt.alsOffset(): Offset {
            val projektion = unskalierteProjektion(this)
            return Offset(
                x = ursprung.x + projektion.horizontal * massstab,
                y = ursprung.y - projektion.vertikal * massstab,
            )
        }

        fun pfad(punkte: List<VorschauWeltPunkt>): Path = Path().apply {
            val erster = punkte.first().alsOffset()
            moveTo(erster.x, erster.y)
            punkte.drop(1).forEach { punkt ->
                val offset = punkt.alsOffset()
                lineTo(offset.x, offset.y)
            }
            close()
        }

        for (feld in binnen) {
            val punkte = geometrie.dreieck(feld).ecken.map { VorschauWeltPunkt(it.x, WASSER_DREIECK_HOEHE, it.z) }
            drawPath(pfad(punkte), Color(0xFF2C8986))
        }

        if (modell.zeigeBearbeitungsRaster) {
            rasterGeometrie.dreiecke
                .withIndex()
                .sortedBy { (_, dreieck) ->
                    unskalierteProjektion(
                        VorschauWeltPunkt(
                            x = dreieck.mittelpunkt.x,
                            y = OBERFLAECHEN_ABSTAND,
                            z = dreieck.mittelpunkt.z,
                        ),
                    ).tiefe
                }
                .forEach { (index, dreieck) ->
                    val dreieckPfad = pfad(
                        dreieck.ecken.map { punkt ->
                            VorschauWeltPunkt(punkt.x, OBERFLAECHEN_ABSTAND, punkt.z)
                        },
                    )
                    drawPath(
                        path = dreieckPfad,
                        color = if (index % 2 == 0) GrundFarbeHell else GrundFarbeDunkel,
                    )
                    drawPath(
                        path = dreieckPfad,
                        color = Color(0xFFB0BEC5).copy(alpha = 0.48f),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
        }

        modell.auflagen
            .sortedBy { auflage ->
                val mitte = geometrie.dreieck(auflage.position).mittelpunkt
                unskalierteProjektion(
                    VorschauWeltPunkt(mitte.x, AUFLAGEN_HOEHE / 2f, mitte.z),
                ).tiefe
            }
            .forEach { auflage ->
                val grundDreieck = geometrie.dreieck(auflage.position)
                val basisHoehe = when (auflage.ebene) {
                    AuflagenEbene.LAND -> 0f
                    AuflagenEbene.SPEZIAL -> AUFLAGEN_HOEHE
                }
                val hoehe = when (auflage.ebene) {
                    AuflagenEbene.LAND -> AUFLAGEN_HOEHE
                    AuflagenEbene.SPEZIAL -> SPEZIAL_AUFLAGEN_HOEHE
                }
                val auflagenGrundEcken = grundDreieck.ecken.map { ecke ->
                    VorschauWeltPunkt(
                        x = ecke.x,
                        y = OBERFLAECHEN_ABSTAND + basisHoehe,
                        z = ecke.z,
                    )
                }
                val istLand = auflage.ebene == AuflagenEbene.LAND
                val dachHoehe = OBERFLAECHEN_ABSTAND + basisHoehe + hoehe
                val bevelBeginn = auflagenGrundEcken.map { punkt ->
                    punkt.copy(y = dachHoehe - if (istLand) GELAENDE_BEVEL_HOEHE else 0f)
                }
                val dachEcken = if (istLand) grundDreieck.eingerueckteEcken(GELAENDE_BEVEL_BREITE) else grundDreieck.ecken
                val auflagenDachEcken = dachEcken.map { punkt -> VorschauWeltPunkt(punkt.x, dachHoehe, punkt.z) }
                val seiten = buildList {
                    auflagenGrundEcken.indices.forEach { index ->
                        val naechsterIndex = (index + 1) % auflagenGrundEcken.size
                        add(listOf(
                            auflagenGrundEcken[index],
                            auflagenGrundEcken[naechsterIndex],
                            bevelBeginn[naechsterIndex],
                            bevelBeginn[index],
                        ) to auflage.typ.farbe.abgedunkelt(0.52f + index * 0.09f))
                        if (istLand) add(listOf(
                            bevelBeginn[index],
                            bevelBeginn[naechsterIndex],
                            auflagenDachEcken[naechsterIndex],
                            auflagenDachEcken[index],
                        ) to auflage.typ.farbe.abgedunkelt(0.72f + index * 0.07f))
                    }
                }
                seiten.sortedBy { (seite, _) -> seite.map { unskalierteProjektion(it).tiefe }.average() }
                    .forEach { (seite, farbe) ->
                        drawPath(pfad(seite), farbe)
                    }
                val dachPfad = pfad(auflagenDachEcken)
                drawPath(path = dachPfad, color = auflage.typ.farbe)
                grundDreieck.position.zuKartenFeld().kanten().forEachIndexed { index, kante ->
                    val naechsterIndex = (index + 1) % auflagenDachEcken.size
                    drawLine(
                        color = Color.White.copy(
                            alpha = if (kante in gebirgsBinnenkanten) 0.35f else 0.72f,
                        ),
                        start = auflagenDachEcken[index].alsOffset(),
                        end = auflagenDachEcken[naechsterIndex].alsOffset(),
                        strokeWidth = min(1.5.dp.toPx(), massstab * .09f),
                    )
                }
            }

        fun zeichneGleis(strecke: Gleisstrecke, farbe: Color, breite: Float) {
            val pfad = Path()
            strecke.punkte.forEachIndexed { index, punkt ->
                val p = VorschauWeltPunkt(punkt.ort.x, GLEIS_OBERKANTE, punkt.ort.z).alsOffset()
                if (index == 0) pfad.moveTo(p.x, p.y) else pfad.lineTo(p.x, p.y)
            }
            drawPath(pfad, farbe, style = Stroke(width = breite))
        }
        gleisplan.stationen.values.forEach { station ->
            station.kais.forEach { kai ->
                val innen = station.mitte + kai.versatz + kai.richtung * .42f
                val ende = station.mitte + kai.versatz + kai.richtung * kai.kopf
                drawLine(station.farbe,
                    VorschauWeltPunkt(innen.x, OBJEKT_BASIS_HOEHE, innen.z).alsOffset(),
                    VorschauWeltPunkt(ende.x, WASSER_DREIECK_HOEHE + 0.13f, ende.z).alsOffset(),
                    strokeWidth = if (kai.kran) 6.dp.toPx() else 3.dp.toPx())
            }
        }
        gleisplan.strecken.values.forEach { zeichneGleis(it, it.farbe, 4.dp.toPx()) }
        modell.kantenObjekte.forEach { objekt ->
            if (objekt.typ.form == SpielObjektForm.SCHIENE) return@forEach
            val strecke = gleisplan.strecken[objekt.position]
            if (strecke != null && objekt.typ.form == SpielObjektForm.MARKIERUNG) {
                zeichneGleis(strecke, objekt.typ.farbe, 6.dp.toPx())
                return@forEach
            }
            if (objekt.typ.form == SpielObjektForm.FRACHTSCHIFF) {
                val fahrt = objekt.frachtschifffahrt(geometrie, gleisplan, gesamteRoute = objekt.seewegMarkierung != null)
                if (fahrt != null) {
                    objekt.seewegMarkierung?.let { markierung ->
                        val pfad = Path()
                        val linie = objekt.routenStart?.let { gleisplan.seewegPunkte(objekt.bewegungsRoute, it) }.orEmpty()
                        linie.forEachIndexed { index, punkt ->
                            val p = VorschauWeltPunkt(punkt.ort.x, WASSER_DREIECK_HOEHE, punkt.ort.z).alsOffset()
                            if (index == 0) pfad.moveTo(p.x, p.y) else pfad.lineTo(p.x, p.y)
                        }
                        drawPath(pfad, markierung.farbe, style = Stroke(width = 2.dp.toPx()))
                    }
                    val halt = fahrt.hin.punkte.first()
                    fun rumpf(weg: Float) = halt.versetzt(weg, 0f).let {
                        VorschauWeltPunkt(it.x, WASSER_DREIECK_HOEHE + .12f, it.z).alsOffset()
                    }
                    drawLine(objekt.typ.farbe, rumpf(-FRACHTER_LAENGE / 2), rumpf(FRACHTER_LAENGE / 2),
                        strokeWidth = 4.dp.toPx())
                    return@forEach
                }
            }
            val anfang = geometrie.punkt(objekt.position.anfang) ?: return@forEach
            val ende = geometrie.punkt(objekt.position.ende) ?: return@forEach
            val figur = objekt.truppenpunkt(anfang,ende)
            if (figur!=null) {
                drawCircle(objekt.typ.farbe,6.dp.toPx(),
                    VorschauWeltPunkt(figur.x,OBJEKT_BASIS_HOEHE,figur.z).alsOffset())
                return@forEach
            }
            drawLine(
                color = objekt.typ.farbe,
                start = VorschauWeltPunkt(anfang.x, OBJEKT_BASIS_HOEHE, anfang.z).alsOffset(),
                end = VorschauWeltPunkt(ende.x, OBJEKT_BASIS_HOEHE, ende.z).alsOffset(),
                strokeWidth = if (objekt.typ.form == SpielObjektForm.MARKIERUNG) {
                    6.dp.toPx()
                } else {
                    4.dp.toPx()
                },
            )
        }
        modell.feldObjekte.forEachIndexed { index, objekt ->
            val mitte = feldOrte[index]
            // Auch auf kleinen Vorschauen soll ein Vorkommen in sein Dreieck passen.
            val markierung = objekt.typ.form == SpielObjektForm.MARKIERUNG
            drawCircle(
                color = objekt.typ.farbe,
                radius = when {
                    markierung && objekt.typ.modellAsset != null -> min(8.dp.toPx(), massstab * .36f)
                    markierung -> 8.dp.toPx()
                    else -> 6.dp.toPx()
                },
                center = VorschauWeltPunkt(mitte.x, objekt.typ.feldBasisHoehe, mitte.z).alsOffset(),
            )
        }
        modell.eckObjekte.forEach { objekt ->
            val punkt = geometrie.punkt(objekt.position) ?: return@forEach
            drawCircle(
                color = objekt.typ.farbe,
                radius = when (objekt.typ.form) {
                    SpielObjektForm.MARKIERUNG -> 9.dp.toPx()
                    SpielObjektForm.TEICH -> 11.dp.toPx()
                    else -> 7.dp.toPx()
                },
                center = VorschauWeltPunkt(punkt.x, OBJEKT_BASIS_HOEHE, punkt.z).alsOffset(),
            )
        }
    }
}

private data class VorschauWeltPunkt(
    val x: Float,
    val y: Float,
    val z: Float,
)

private data class VorschauProjektion(
    val horizontal: Float,
    val vertikal: Float,
    val tiefe: Float,
)

private fun Color.abgedunkelt(faktor: Float) = Color(
    red = red * faktor,
    green = green * faktor,
    blue = blue * faktor,
    alpha = alpha,
)

@Preview(
    name = "Dreiecks-Spielbrett",
    showBackground = true,
    backgroundColor = 0xFF263238,
    widthDp = 420,
    heightDp = 340,
)
@Composable
private fun Spielbrett3DPreview() {
    val betrachtungsStatus = rememberBetrachtungsTransformationsStatus(
        BetrachtungsTransformation(
            zoom = 0.88f,
            azimutGrad = 32f,
            neigungGrad = 34f,
        ),
    )
    Spielbrett3D(
        modell = Spielbrett3DModell(
            hexagon = KartenHexagon(radius = 6),
            auflagen = listOf(
                DreieckAuflage(
                    position = DreieckPosition(0, 0, DreieckAusrichtung.UNTEN),
                    typ = DreieckTyp("Gold", Color(0xFFFFC107), metallisch = 0.65f),
                ),
                DreieckAuflage(
                    position = DreieckPosition(0, 2, DreieckAusrichtung.OBEN),
                    typ = DreieckTyp("Wasser", Color(0xFF2196F3), rauheit = 0.3f),
                ),
                DreieckAuflage(
                    position = DreieckPosition(1, 1, DreieckAusrichtung.UNTEN),
                    typ = DreieckTyp("Wald", Color(0xFF43A047)),
                ),
                DreieckAuflage(
                    position = DreieckPosition(2, 3, DreieckAusrichtung.OBEN),
                    typ = DreieckTyp("Erz", Color(0xFFAB47BC), metallisch = 0.8f),
                ),
            ),
        ),
        modifier = Modifier.fillMaxSize(),
        betrachtungsStatus = betrachtungsStatus,
    )
}
