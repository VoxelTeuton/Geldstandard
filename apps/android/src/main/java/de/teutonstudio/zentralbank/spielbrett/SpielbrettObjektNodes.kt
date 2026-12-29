package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
internal fun SceneScope.Landfahrzeug(
    objekt: KantenObjektAuflage, lage: Fahrzeuglage, zurueck: Boolean, modelle: SpielbrettModelle,
    material: MaterialInstance, verkehr: Fahrverkehr, weg: Fahrweg,
) {
    val asset = if (objekt.typ.modellAsset == SpielbrettModellAsset.LASTKRAFTWAGEN)
        SpielbrettModellAsset.LASTKRAFTWAGEN else SpielbrettModellAsset.LASTKUTSCHE
    val skala = asset.massstabFuerGrundflaeche(FAHRZEUG_LAENGE)
    val ware = remember(objekt.kutschenfracht, zurueck) { objekt.kutschenfracht.ladung() }
    verkehr.fahrzeug(weg, lage, asset, skala)
    if (lage.oben == null) CylinderNode(radius=.35f,height=.016f,sideCount=24,materialInstance=material,position=lage.ort)
    if (!FahrzeugModell(modelle, asset, lage, skala, objekt.typ.farbe)) {
        SphereNode(radius = .18f, stacks = 6, slices = 8, materialInstance = material, position = lage.ort)
    } else if (ware != null) {
        val gut = SpielbrettModellAsset.fuerRohstoff(ware)
        val groesse = minOf(.42f/gut.tiefe,.62f/gut.breite,.46f/gut.hoehe)
        FahrzeugModell(modelle, gut, lage, skala*groesse, ort = lage.versetzt(-.465f*skala, .555f*skala))
    }
}

@Composable
private fun SceneScope.LandfahrtNode(
    fahrt: Kutschenfahrt, objekt: KantenObjektAuflage, modelle: SpielbrettModelle, material: MaterialInstance,
    verkehr: Fahrverkehr, versatz: Float,
) {
    val weg = remember(fahrt) { Fahrweg(fahrt.punkte.map { it.pfadPosition(OBJEKT_BASIS_HOEHE) }) }
    verkehr.strecke(weg)
    val zeit = ((verkehr.millis + (versatz * fahrt.dauerMillis).toLong()) % fahrt.dauerMillis).toFloat()
    Landfahrzeug(objekt, fahrt.position(zeit).lage(OBJEKT_BASIS_HOEHE), zeit >= fahrt.dauerMillis/2,
        modelle, material, verkehr, weg)
}

@Composable
private fun SceneScope.FrachtschiffNode(
    objekt: KantenObjektAuflage,
    fahrt: Frachtschifffahrt,
    verkehr: Fahrverkehr, weg: Fahrweg?,
    pfadMaterial: MaterialInstance?,
    zeitversetzt: Boolean,
    schaum: MaterialInstance?,
    materialInstance: MaterialInstance,
    modelle: SpielbrettModelle,
) {
    val zeit = if (fahrt.pendelt) (verkehr.millis % fahrt.dauerMillis).toFloat() else 0f
    val (ort, kurs, tangente) = fahrt.position(zeit, zeitversetzt)
    if (pfadMaterial != null && objekt.objektId != null) {
        val maske = remember { Pfadnetz().apply { kreis(Position(), FRACHTER_LAENGE * .57f, 3f) } }
        PfadNode(maske, pfadMaterial, ort.pfadPosition(WASSER_DREIECK_HOEHE))
    }
    val asset = objekt.typ.modellAsset
    if (schaum != null) Brandung(schiffssaum, schaum, Position(ort.x, 0f, ort.z), kurs)
    val faktor = if (asset != null) FRACHTER_LAENGE / asset.breite else 1f
    if (weg != null && asset != null) {
        verkehr.strecke(weg)
        val lage = Fahrzeuglage(ort.pfadPosition(WASSER_DREIECK_HOEHE), tangente.pfadPosition(0f))
        verkehr.fahrzeug(weg, lage, asset, faktor)
    }
    if (!SpielbrettModellNode(
        modelle, asset,
        position = Position(ort.x, WASSER_DREIECK_HOEHE, ort.z),
        rotation = Rotation(y = kurs),
        scale = Scale(faktor), farbe = objekt.typ.farbe,
    )) {
        CubeNode(
            size = Size(x = FRACHTER_LAENGE, y = .12f, z = .16f),
            materialInstance = materialInstance,
            position = Position(ort.x, WASSER_DREIECK_HOEHE + .06f, ort.z),
            rotation = Rotation(y = kurs),
        )
    }
}

internal fun EckObjektAuflage.benoetigteModelle(plan: Gleisplan): List<SpielbrettModellAsset> {
    val station = station(plan)
    val halle = station?.halle ?: return listOfNotNull(typ.modellAsset?.ohneFestesGleis())
    return listOfNotNull(halle.modell, halle.aufsatz) + station.kais.map { it.modell }
}

/** Die Markierung liegt unter dem Schiff. Punkte verbinden die letzte befahrbare
 * Ecke mit der Plattform, ohne eine weitere Wasserkante vorzutäuschen. */
@Composable
private fun SceneScope.SeewegLinie(punkte: List<Gleispunkt>, insel: BrettPunkt?, material: MaterialInstance) {
    if (punkte.isEmpty()) return
    val hoehe = WASSER_DREIECK_HOEHE + .018f
    val band = remember(punkte) { punkte.seewegMarkierung() }
    AbgeschraegtesGelaendeNode(band, material, schattenWerfen = false)
    if (insel != null) {
        val ende = punkte.last().ort
        for (i in 1..5) {
            val p = ende + (insel - ende) * (i / 6f)
            CylinderNode(radius = .052f, height = .014f, sideCount = 10, materialInstance = material,
                position = Position(p.x, hoehe, p.z))
        }
    }
}

@Composable
private fun SceneScope.Ruine(punkt: BrettPunkt, stein: MaterialInstance) {
    CubeNode(
        size = Size(0.52f, 0.13f, 0.39f), materialInstance = stein,
        position = Position(punkt.x, OBJEKT_BASIS_HOEHE + 0.06f, punkt.z),
    )
    CubeNode(
        size = Size(0.44f, 0.27f, 0.12f), materialInstance = stein,
        position = Position(punkt.x - 0.07f, OBJEKT_BASIS_HOEHE + 0.13f, punkt.z - 0.09f),
        rotation = Rotation(y = 24f),
    )
    CubeNode(
        size = Size(0.14f, 0.18f, 0.31f), materialInstance = stein,
        position = Position(punkt.x + 0.15f, OBJEKT_BASIS_HOEHE + 0.08f, punkt.z + 0.06f),
        rotation = Rotation(y = -18f),
    )
}

/** Unveränderte Anlagen und Vorkommen werden durch eine Kamerageste nicht erneut komponiert. */
@Composable
internal fun SceneScope.BrettObjektNodes(
    darstellung: SpielbrettObjektDarstellung,
    geometrie: SpielbrettGeometrie,
    modelle: SpielbrettModelle,
    objektMaterialien: Map<SpielObjektTyp, MaterialInstance>,
    bebauteFelder: Set<DreieckPosition>,
    panzerZiele: Map<KantenObjektAuflage, PanzerZiel>,
    nachtAnteil: Float,
    stunde: Float,
    verwaltungsKernMaterialien: Map<SpielObjektTyp, MaterialInstance>,
    gleisplan: Gleisplan,
    brettMaterialien: SpielbrettMaterialien,
    pfadMaterial: MaterialInstance?,
    schaum: MaterialInstance?,
    lichtBereit: Boolean,
    verkehr: Fahrverkehr,
) {
    val bahnsteigMaterial = brettMaterialien.gleis(bahnsteigBeton)
    val versetzt = remember(darstellung.kanten) { zeitversetzteFrachter(darstellung.kanten) }
    val abfahrten = remember(darstellung.kanten) { landversatz(darstellung.kanten) }
    darstellung.kanten.forEach { objekt ->
        if (objekt.typ.form == SpielObjektForm.SCHIENE) return@forEach
        if (objekt.istLandfahrt) {
            val fahrt = remember(objekt.bewegungsRoute, objekt.routenStart, geometrie, gleisplan.fahrpunkte) {
                objekt.kutschenpunkte(geometrie, gleisplan)?.let(::Kutschenfahrt)
            }
            if (fahrt!=null) {
                key(objekt.objektId) {
                    LandfahrtNode(fahrt, objekt, modelle, objektMaterialien.getValue(objekt.typ), verkehr,
                        abfahrten[objekt.objektId] ?: 0f)
                }
                return@forEach
            }
        }
        val strecke = gleisplan.strecken[objekt.position]
        if (strecke != null && objekt.typ.form == SpielObjektForm.MARKIERUNG) {
            val auswahl = remember(strecke) { strecke.markierung() }
            AbgeschraegtesGelaendeNode(auswahl, objektMaterialien.getValue(objekt.typ))
            return@forEach
        }
        val anfang = geometrie.punkt(objekt.position.anfang)
        val ende = geometrie.punkt(objekt.position.ende)
        if (anfang != null && ende != null) {
            key(objekt.position, objekt.typ.modellAsset, objekt.typ.name, objekt.typ.zustand, objekt.truppenEcke, objekt.objektId) {
                val deltaX = ende.x - anfang.x
                val deltaZ = ende.z - anfang.z
                val laenge = hypot(deltaX, deltaZ)
                val markierung = objekt.typ.form == SpielObjektForm.MARKIERUNG
                val seeweg = objekt.typ.form == SpielObjektForm.FRACHTSCHIFF
                val fahrt = if (seeweg) remember(objekt, geometrie, gleisplan) {
                    objekt.frachtschifffahrt(geometrie, gleisplan, gesamteRoute = objekt.seewegMarkierung != null, durchgehend = true)
                } else null
                if (fahrt != null) {
                    objekt.seewegMarkierung?.let { markierung ->
                        val linie = remember(objekt, gleisplan) {
                            objekt.routenStart?.let { gleisplan.seewegPunkte(objekt.bewegungsRoute, it) }.orEmpty()
                        }
                        SeewegLinie(linie, markierung.insel?.let { geometrie.dreieck(it).mittelpunkt },
                            brettMaterialien.unbeleuchtet(markierung.farbe))
                    }
                    val weg = if (!fahrt.pendelt) null else remember(objekt.bewegungsRoute, objekt.routenStart, gleisplan) {
                        val linie = objekt.routenStart?.let { gleisplan.seewegPunkte(objekt.bewegungsRoute, it) }.orEmpty()
                        Fahrweg(linie.ifEmpty { fahrt.hin.punkte }.positionen(WASSER_DREIECK_HOEHE), objekt.objektId)
                    }
                    FrachtschiffNode(
                        objekt = objekt,
                        fahrt = fahrt, verkehr = verkehr, weg = weg,
                        pfadMaterial = pfadMaterial,
                        zeitversetzt = objekt.objektId in versetzt,
                        schaum = schaum,
                        materialInstance = objektMaterialien.getValue(objekt.typ),
                        modelle = modelle,
                    )
                } else {
                    val basisHoehe = when {
                        seeweg || objekt.typ.form == SpielObjektForm.KRIEGSSCHIFF -> WASSER_DREIECK_HOEHE
                        objekt.typ.form == SpielObjektForm.PANZER &&
                            gleisplan.strecken[objekt.position]?.brueckenmitte != null -> GLEIS_OBERKANTE
                        else -> OBJEKT_BASIS_HOEHE
                    }
                    val asset = objekt.typ.modellAsset
                    val faktor = asset?.massstabFuerGrundflaeche(if (markierung) 0.3f else FAHRZEUG_LAENGE) ?: 1f
                    if (schaum != null && (seeweg || objekt.typ.form == SpielObjektForm.KRIEGSSCHIFF)) {
                        Brandung(schiffssaum, schaum, Position((anfang.x + ende.x) / 2f, .004f, (anfang.z + ende.z) / 2f),
                            -Math.toDegrees(atan2(deltaZ, deltaX).toDouble()).toFloat())
                    }
                    val figur = objekt.truppenpunkt(anfang,ende)
                    val position = Position(figur?.x ?: ((anfang.x + ende.x) / 2f), basisHoehe,
                        figur?.z ?: ((anfang.z + ende.z) / 2f))
                    // Auch GLBs ohne Spielerfarbe-Material behalten eine sichtbare
                    // Besitzer-/Zustandsmarkierung, ohne ihre festen Farben zu verändern.
                    if (!markierung && (objekt.typ.spieler.isNotEmpty() || objekt.typ.zustand != ObjektDarstellungsZustand.INTAKT)) {
                        CylinderNode(radius = 0.38f, height = 0.018f, sideCount = 24,
                            materialInstance = objektMaterialien.getValue(objekt.typ),
                            position = position)
                    }
                    val ziel = panzerZiele[objekt]
                    val modellSichtbar = SpielbrettModellNode(
                        modelle, asset,
                        position = position,
                        rotation = Rotation(y = -Math.toDegrees(atan2(deltaZ, deltaX).toDouble()).toFloat()),
                        scale = Scale(faktor),
                        farbe = objekt.typ.farbe,
                        turmdrehung = ziel?.turmdrehung ?: 0f,
                    )
                    if (modellSichtbar && ziel?.belagerung != null) {
                        val standort = ziel.belagerung
                        val halle = gleisplan.stationen[standort]?.halle
                        Belagerungsfeuer(anfang, ende, standort == objekt.position.anfang,
                            basisHoehe, faktor, halle?.torAbstand ?: .42f, brettMaterialien)
                    }
                    if (markierung || !modellSichtbar) {
                        CubeNode(
                            size = Size(
                                x = laenge,
                                y = if (markierung) 0.10f else 0.16f,
                                z = if (markierung) 0.16f else 0.12f,
                            ),
                            materialInstance = objektMaterialien.getValue(objekt.typ),
                            position = Position(
                                x = (anfang.x + ende.x) / 2f,
                                y = basisHoehe + if (markierung) 0.08f else 0.12f,
                                z = (anfang.z + ende.z) / 2f,
                            ),
                            rotation = Rotation(
                                y = -Math.toDegrees(atan2(deltaZ, deltaX).toDouble()).toFloat(),
                            ),
                        )
                    }
                }
            }
        }
    }

    darstellung.felder.forEach { objekt ->
        key(objekt.position, objekt.typ.modellAsset, objekt.typ.name, objekt.typ.zustand) {
            val (mitte, drehung) = remember(geometrie, objekt, objekt.position in bebauteFelder) {
                geometrie.dreieck(objekt.position).platz(objekt.typ, objekt.position in bebauteFelder)
            }
            val (radius, hoehe, seiten) = objekt.typ.feldAbmessungen()
            val asset = objekt.typ.modellAsset
            val faktor = asset?.massstabFuerGrundflaeche(objekt.typ.feldGrundflaechenDurchmesser(radius)) ?: 1f
            if (!objekt.typ.abgebrannt && asset != SpielbrettModellAsset.METEORITENKRATER &&
                (objekt.typ.spieler.isNotEmpty() || objekt.typ.zustand != ObjektDarstellungsZustand.INTAKT)) {
                CylinderNode(radius = radius * 1.2f, height = 0.025f, sideCount = 24,
                    materialInstance = objektMaterialien.getValue(objekt.typ),
                    position = Position(mitte.x, objekt.typ.feldBasisHoehe, mitte.z))
            }
            if (objekt.typ.abgebrannt && !modelle.verfuegbar(asset)) {
                Brandruine(mitte,objekt.typ.feldBasisHoehe,brettMaterialien)
            } else if (asset == null && objekt.typ.zustand == ObjektDarstellungsZustand.ZERSTOERT) {
                Ruine(mitte, objektMaterialien.getValue(objekt.typ))
            } else if (!SpielbrettModellNode(
                modelle, asset,
                position = Position(mitte.x, objekt.typ.feldBasisHoehe, mitte.z),
                rotation = Rotation(y = drehung),
                scale = Scale(faktor),
                farbe = objekt.typ.farbe,
            )) {
                CylinderNode(
                    radius = radius,
                    height = hoehe,
                    sideCount = seiten,
                    rotation = Rotation(y = drehung),
                    materialInstance = objektMaterialien.getValue(objekt.typ),
                    position = Position(
                        x = mitte.x,
                        y = objekt.typ.feldBasisHoehe + hoehe / 2f,
                        z = mitte.z,
                    ),
                )
            }
        }
    }

    darstellung.ecken.forEach { objekt ->
        val punkt = geometrie.punkt(objekt.position)
        if (punkt != null) {
            key(objekt.position, objekt.typ.modellAsset, objekt.typ.name, objekt.typ.zustand) {
                val (radius, hoehe, seiten) = objekt.typ.eckAbmessungen()
                val leuchtet =
                    objekt.typ.istVerwaltungsstandort && lichtBereit && objekt.typ.zustand != ObjektDarstellungsZustand.ZERSTOERT
                val station = objekt.station(gleisplan)
                val halle = station?.halle
                val asset = halle?.modell ?: objekt.typ.modellAsset?.ohneFestesGleis()
                val faktor = halle?.massstab ?: asset?.massstabFuerGrundflaeche(radius * 2f) ?: 1f
                val boden = halle?.boden ?: if (station == null) OBJEKT_BASIS_HOEHE else BAHNSTEIG_HOEHE - 0.002f
                if (station != null || objekt.typ.spieler.isNotEmpty() || objekt.typ.zustand != ObjektDarstellungsZustand.INTAKT) {
                    val kaiDicke = 0.022f
                    val hoeheSockel = when {
                        station == null -> 0.025f
                        station.hafen -> boden - WASSER_DREIECK_HOEHE - kaiDicke
                        else -> 0.14f
                    }
                    val mitteY = when {
                        station == null -> OBJEKT_BASIS_HOEHE
                        station.hafen -> WASSER_DREIECK_HOEHE + hoeheSockel / 2
                        else -> (halle?.boden ?: OBJEKT_BASIS_HOEHE) - hoeheSockel / 2
                    }
                    CylinderNode(radius = station?.let { it.radius + 0.04f } ?: (radius * 1.2f),
                        height = hoeheSockel, sideCount = 24, materialInstance = objektMaterialien.getValue(objekt.typ),
                        position = Position(punkt.x, mitteY, punkt.z))
                    if (station?.hafen == true) {
                        CylinderNode(radius = station.radius + 0.04f, height = kaiDicke, sideCount = 24,
                            materialInstance = bahnsteigMaterial,
                            position = Position(punkt.x, boden - kaiDicke / 2f, punkt.z))
                        station.kais.forEach { kai ->
                            key(kai.kante, kai.rechts, kai.modell) {
                                val ort = punkt + kai.modellVersatz
                                SpielbrettModellNode(modelle, kai.modell, Position(ort.x, boden, ort.z),
                                    Rotation(y = kai.drehung), Scale(kai.laengsfaktor, 1f, 1f), objekt.typ.farbe)
                            }
                        }
                    } else if (station != null && halle == null) {
                        CylinderNode(radius = station.radius, height = boden - OBJEKT_BASIS_HOEHE, sideCount = 24,
                            materialInstance = bahnsteigMaterial,
                            position = Position(punkt.x, (OBJEKT_BASIS_HOEHE + boden) / 2, punkt.z))
                    }
                }
                if (halle != null) {
                    val drehung = Rotation(y = halle.drehung)
                    val sichtbar = SpielbrettModellNode(
                        modelle, halle.modell, Position(punkt.x, boden, punkt.z),
                        drehung, Scale(faktor), objekt.typ.farbe,
                    )
                    if (!sichtbar) {
                        // Auch während des Ladens darf kein massiver Sockel die Schienen verdecken.
                        CylinderNode(radius = station.radius, height = 0.06f, sideCount = 6,
                            materialInstance = objektMaterialien.getValue(objekt.typ),
                            position = Position(punkt.x, boden + 0.37f * faktor, punkt.z))
                    } else if (halle.aufsatz != null) {
                        val basis = Position(punkt.x, boden + halle.modell.hoehe * faktor, punkt.z)
                        val bereit = SpielbrettModellNode(
                            modelle, halle.aufsatz, basis, drehung, Scale(faktor), objekt.typ.farbe,
                        )
                        if (bereit && halle.aufsatz == SpielbrettModellAsset.HAFEN_FEUER &&
                            objekt.typ.zustand != ObjektDarstellungsZustand.ZERSTOERT) {
                            Hafenfeuer(basis, faktor, modelle.licht, nachtAnteil)
                        }
                        if (bereit && halle.aufsatz == SpielbrettModellAsset.HALLE_UHRTURM) {
                            Bahnhofsuhr(Position(basis.x, basis.y + .123f * faktor, basis.z), faktor, stunde, halle.drehung)
                        }
                    }
                } else if (asset == null && objekt.typ.zustand == ObjektDarstellungsZustand.ZERSTOERT) {
                    Ruine(punkt, objektMaterialien.getValue(objekt.typ))
                } else if (!SpielbrettModellNode(
                    modelle, asset, position = Position(punkt.x, boden, punkt.z),
                    scale = Scale(faktor), farbe = objekt.typ.farbe,
                )) {
                    CylinderNode(
                        radius = radius,
                        height = hoehe,
                        sideCount = seiten,
                        materialInstance = if (leuchtet) {
                            verwaltungsKernMaterialien.getValue(objekt.typ)
                        } else {
                            objektMaterialien.getValue(objekt.typ)
                        },
                        position = Position(
                            x = punkt.x,
                            y = OBJEKT_BASIS_HOEHE + hoehe / 2f,
                            z = punkt.z,
                        ),
                    )
                } else if (asset == SpielbrettModellAsset.SPIEL_GROSSBAHNHOF ||
                    asset == SpielbrettModellAsset.SPIEL_HAUPTBAHNHOF) {
                    // Freistehende Stationen verwenden die viereckigen Zifferblätter aus station().
                    Bahnhofsuhr(Position(punkt.x - .42f * faktor, boden + .88f * faktor, punkt.z - .14f * faktor),
                        faktor, stunde, rechteckig = true)
                }
            }
        }
    }
}

/** Kameraänderungen lassen die vollständige, unveränderte Landmenge in ihrer eigenen Komposition. */
@Composable
internal fun SceneScope.LandModellNodes(
    geometrie: SpielbrettGeometrie,
    landNachPosition: Map<DreieckPosition, DreieckAuflage>,
    belegteFelder: Set<DreieckPosition>,
    modelle: SpielbrettModelle,
    gelaendeModellSkalierung: Float,
    abgeschraegtesGelaende: Boolean,
) {
    // Wasser ist bereits ein gemeinsames Mesh; nur Land benötigt GLB-Instanzen.
    landNachPosition.forEach { (position, auflage) ->
        val dreieck = geometrie.dreieck(position)
        val asset = auflage.typ.landmodell(abgeschraegtesGelaende)
        if (!modelle.verfuegbar(asset)) return@forEach
        val ebenenAsset = SpielbrettModellAsset.GELAENDE_EBENE.fuerDarstellung(abgeschraegtesGelaende)
        // Die vorhandenen Motive haben Dekoration in der Feldmitte. Bebautes Gelände
        // erhält den ebenen GLB-Boden, damit Anlagen und Vorkommen frei sichtbar bleiben.
        val freiAsset = if (asset != null && dreieck.position in belegteFelder &&
            modelle.verfuegbar(ebenenAsset)) ebenenAsset else asset
        key("gelaende-glb", dreieck.position, freiAsset) {
            SpielbrettModellNode(
                modelle = modelle,
                asset = freiAsset,
                position = Position(dreieck.mittelpunkt.x,
                    OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE - MODELL_BODEN_DICKE * gelaendeModellSkalierung,
                    dreieck.mittelpunkt.z),
                rotation = Rotation(y = gelaendeModellDrehung(dreieck.position.ausrichtung)),
                scale = Scale(gelaendeModellSkalierung),
                bodenFarbe = if (freiAsset != asset) auflage.typ.farbe else null,
            )
        }
    }
}
