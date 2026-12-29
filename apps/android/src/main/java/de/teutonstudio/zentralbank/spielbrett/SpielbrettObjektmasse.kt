package de.teutonstudio.zentralbank.spielbrett

import kotlin.math.hypot
import kotlin.math.max

/** Gemeinsame Maße für Darstellung, Trefferbereich und Vegetation. */
internal data class ObjektAbmessungen(
    val radius: Float,
    val hoehe: Float,
    val seiten: Int,
)

internal fun SpielbrettModellAsset.massstabFuerGrundflaeche(durchmesser: Float): Float = durchmesser / max(breite, tiefe)

internal fun SpielObjektTyp.eckAbmessungen(): ObjektAbmessungen = when (form) {
    SpielObjektForm.PANZER -> ObjektAbmessungen(FAHRZEUG_LAENGE/2f, 0.38f, 6)
    SpielObjektForm.TEICH -> ObjektAbmessungen(0.58f, 0.04f, 32)
    SpielObjektForm.HAUPTBAHNHOF -> ObjektAbmessungen(0.34f, 0.92f, 6)
    SpielObjektForm.BAHNHOF -> ObjektAbmessungen(0.28f, 0.64f, 4)
    SpielObjektForm.GROSSBAHNHOF -> ObjektAbmessungen(0.36f, 0.88f, 4)
    SpielObjektForm.HAFEN -> ObjektAbmessungen(0.30f, 0.54f, 8)
    SpielObjektForm.GROSSHAFEN -> ObjektAbmessungen(0.39f, 0.72f, 8)
    SpielObjektForm.MARKIERUNG -> ObjektAbmessungen(0.46f, 0.12f, 12)
    else -> ObjektAbmessungen(0.28f, 0.55f, 6)
}.let { abmessungen ->
    val asset = modellAsset
    if (asset == null) abmessungen else abmessungen.copy(
        hoehe = max(abmessungen.hoehe,
            asset.hoehe * asset.massstabFuerGrundflaeche(abmessungen.radius * 2f)),
    )
}

private val SpielObjektTyp.bankModellstufe: Int
    get() = if (bankBestand.modellstufe > 0) bankBestand.modellstufe else (bankStufe - 1).coerceAtLeast(0)

internal val SpielObjektTyp.feldBasisHoehe: Float
    get() = when (modellAsset) {
        SpielbrettModellAsset.BOHRINSEL, SpielbrettModellAsset.VORKOMMEN_WASSEROEL -> WASSER_DREIECK_HOEHE
        else -> OBJEKT_BASIS_HOEHE
    }

internal fun SpielObjektTyp.feldGrundflaechenDurchmesser(radius: Float): Float =
    if (modellAsset?.istVorkommen == true) 0.45f else radius * 2f

internal fun SpielObjektTyp.feldAbmessungen(): ObjektAbmessungen = when (form) {
    SpielObjektForm.ABBAUEINHEIT -> when (modellAsset) {
        SpielbrettModellAsset.METEORITENKRATER -> ObjektAbmessungen(.55f,.46f,24)
        SpielbrettModellAsset.BRANDRUINE -> ObjektAbmessungen(.48f,.46f,12)
        else -> ObjektAbmessungen(.32f,.46f,8)
    }
    SpielObjektForm.GESCHAEFTSBANK -> ObjektAbmessungen(0.30f + bankModellstufe * 0.015f, 0.58f, 4)
    SpielObjektForm.PANZER -> ObjektAbmessungen(0.34f, 0.38f, 4)
    SpielObjektForm.KRIEGSSCHIFF -> ObjektAbmessungen(0.38f, 0.30f, 3)
    SpielObjektForm.MARKIERUNG -> ObjektAbmessungen(0.50f, 0.08f, 12)
    else -> ObjektAbmessungen(0.30f, 0.44f, 6)
}.let { abmessungen ->
    val asset = modellAsset
    if (asset == null) abmessungen else abmessungen.copy(
        hoehe = max(abmessungen.hoehe,
            asset.hoehe * asset.massstabFuerGrundflaeche(abmessungen.radius * 2f)),
    )
}

internal fun SpielObjektTyp.lichtungsRadius(): Float {
    val radius = feldAbmessungen().radius
    val asset = modellAsset
    val umriss = if (asset == null) radius else
        hypot(asset.breite, asset.tiefe) / 2f * asset.massstabFuerGrundflaeche(feldGrundflaechenDurchmesser(radius))
    // Gebäude halten mindestens 20 Prozent Abstand, Vorkommen nur ihren Umriss.
    return if (asset?.istVorkommen == true) umriss else maxOf(umriss, radius * 1.2f)
}
