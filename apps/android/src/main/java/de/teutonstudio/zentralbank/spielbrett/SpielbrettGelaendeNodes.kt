package de.teutonstudio.zentralbank.spielbrett

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.google.android.filament.MaterialInstance
import com.google.android.filament.VertexBuffer
import de.teutonstudio.zentralbank.fachlogik.modell.ecken
import io.github.sceneview.SceneScope
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.geometries.UvCoordinate
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.node.GeometryNode
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val TagesHimmelFarbe = Color(0xFF4A90D9)
private val DaemmerungsHimmelFarbe = Color(0xFF5B446A)
private val NachtHimmelFarbe = Color(0xFF020817)

internal fun HimmelsDarstellung.himmelsFarbe(): Color = if (nachtAnteil > 0f) {
    lerp(DaemmerungsHimmelFarbe, NachtHimmelFarbe, nachtAnteil)
} else {
    val tagesHelligkeit = sqrt((lichtHoeheGrad / 22f).coerceIn(0f, 1f))
    lerp(DaemmerungsHimmelFarbe, TagesHimmelFarbe, tagesHelligkeit)
}

internal fun erstelleSternenhimmelMesh(radius: Float): GelaendeMeshDaten {
    val ecken = mutableListOf<GelaendeMeshEcke>()
    val indizes = mutableListOf<Int>()
    repeat(72) { index ->
        val azimutAnteil = ((index + 1) * 0.61803398875f) % 1f
        val hoehenAnteil = ((index + 1) * 0.754877666f) % 1f
        val azimut = 2.0 * Math.PI * azimutAnteil
        val hoehe = Math.toRadians((12f + 68f * hoehenAnteil).toDouble())
        val cosHoehe = cos(hoehe).toFloat()
        val richtung = GelaendeMeshVektor(
            x = sin(azimut).toFloat() * cosHoehe,
            y = sin(hoehe).toFloat(),
            z = -cos(azimut).toFloat() * cosHoehe,
        )
        val rechts = GelaendeMeshVektor(
            x = cos(azimut).toFloat(),
            y = 0f,
            z = sin(azimut).toFloat(),
        )
        val oben = GelaendeMeshVektor(
            x = -sin(azimut).toFloat() * sin(hoehe).toFloat(),
            y = cosHoehe,
            z = cos(azimut).toFloat() * sin(hoehe).toFloat(),
        )
        val mitte = richtung * radius
        val groesse = radius * (0.0018f + 0.0016f * ((index * 37) % 11) / 10f)
        val basis = ecken.size
        val normale = richtung * -1f
        listOf(
            mitte - rechts * groesse - oben * groesse,
            mitte + rechts * groesse - oben * groesse,
            mitte + rechts * groesse + oben * groesse,
            mitte - rechts * groesse + oben * groesse,
        ).forEach { position -> ecken += GelaendeMeshEcke(position, normale) }
        indizes += listOf(basis, basis + 1, basis + 2, basis, basis + 2, basis + 3)
    }
    return GelaendeMeshDaten(ecken, indizes)
}

private operator fun GelaendeMeshVektor.times(faktor: Float) = GelaendeMeshVektor(
    x = x * faktor,
    y = y * faktor,
    z = z * faktor,
)

private operator fun GelaendeMeshVektor.plus(anderer: GelaendeMeshVektor) = GelaendeMeshVektor(
    x = x + anderer.x,
    y = y + anderer.y,
    z = z + anderer.z,
)

private operator fun GelaendeMeshVektor.minus(anderer: GelaendeMeshVektor) = GelaendeMeshVektor(
    x = x - anderer.x,
    y = y - anderer.y,
    z = z - anderer.z,
)

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.SternenhimmelNode(
    meshDaten: GelaendeMeshDaten,
    materialInstance: MaterialInstance,
    position: Position,
) {
    val node = remember(engine, meshDaten, materialInstance) {
        val geometrie = Geometry.Builder()
            .vertices(
                meshDaten.ecken.map { ecke ->
                    Geometry.Vertex(
                        position = Position(
                            x = ecke.position.x,
                            y = ecke.position.y,
                            z = ecke.position.z,
                        ),
                        normal = Direction(
                            x = ecke.normale.x,
                            y = ecke.normale.y,
                            z = ecke.normale.z,
                        ),
                    )
                },
            )
            .indices(meshDaten.indizes)
            .build(engine)
        GeometryNode(engine, geometrie, materialInstance)
    }
    SideEffect { node.position = position }
    NodeLifecycle(node, content = null)
}

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.AbgeschraegtesGelaendeNode(
    meshDaten: GelaendeMeshDaten,
    materialInstance: MaterialInstance,
    schattenWerfen: Boolean = true,
) {
    val node = remember(engine, meshDaten, materialInstance, schattenWerfen) {
        // SceneViews beleuchtetes Farbmaterial verlangt auch bei einfarbigen Flächen UV0.
        val brauchtUv = VertexBuffer.VertexAttribute.UV0 in materialInstance.material.requiredAttributes
        val geometrie = Geometry.Builder()
            .vertices(
                meshDaten.ecken.map { ecke ->
                    Geometry.Vertex(
                        uvCoordinate = if (brauchtUv) UvCoordinate(ecke.position.x, ecke.position.z) else null,
                        position = Position(
                            x = ecke.position.x,
                            y = ecke.position.y,
                            z = ecke.position.z,
                        ),
                        normal = Direction(
                            x = ecke.normale.x,
                            y = ecke.normale.y,
                            z = ecke.normale.z,
                        ),
                    )
                },
            )
            .indices(meshDaten.indizes)
            .build(engine)
        GeometryNode(
            engine = engine,
            geometry = geometrie,
            materialInstance = materialInstance,
        ).apply {
            isShadowReceiver = true
            isShadowCaster = schattenWerfen
        }
    }
    NodeLifecycle(node, content = null)
}

internal class GebirgsPuffer(mesh: GebirgsMesh) {
    val fels = LandschaftsPuffer(mesh.fels)
    val schiefer = mesh.schiefer?.let(::LandschaftsPuffer)
    val schnee = mesh.schnee?.let(::LandschaftsPuffer)
}

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.LandschaftsNode(daten: LandschaftsPuffer, material: MaterialInstance) {
    val node = remember(engine, daten, material) { daten.knoten(engine, material) }
    NodeLifecycle(node, content = null)
}

// Auch auf großen Karten liegen nur zwei Gruppen gleichzeitig als Rohdaten vor.
private val vegetationsBerechnung = Dispatchers.Default.limitedParallelism(2)

/** Bei einem Bau ändern sich nur die Gruppen mit tatsächlich verdeckten Pflanzen. */
@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.VegetationsNodes(
    gruppen: List<VegetationsGruppe>, kamera: SpielbrettKamera,
    bauflaechen: Map<DreieckPosition, List<Bauflaeche>>,
    materialien: SpielbrettMaterialien,
) {
    for (gruppe in gruppen) {
        if (!gruppe.sichtbar(kamera.fokus.x, kamera.fokus.z, kamera.abstand)) continue
        key(gruppe) {
            val sichtbar = remember(bauflaechen) { gruppe.motive.ausserhalbVon(bauflaechen) }
            val puffer by produceState(emptyMap<Color, LandschaftsPuffer>(), sichtbar) {
                value = withContext(vegetationsBerechnung) {
                    sichtbar.vegetationsMeshes().mapValues {
                        ensureActive()
                        LandschaftsPuffer(it.value)
                    }
                }
            }
            puffer.forEach { (farbe, daten) ->
                key(farbe) { LandschaftsNode(daten, materialien.landschaft(farbe)) }
            }
        }
    }
}

// 27 Vertices pro Feld. Auch bei einfarbigen Kontinenten unter 65.536 bleiben.
internal const val BODEN_GRUPPE = 2048

private fun bodenPuffer(
    geometrie: SpielbrettGeometrie, auflagen: List<DreieckAuflage>, pruefen: () -> Unit,
): Map<DreieckTyp,List<LandschaftsPuffer>> = auflagen.asSequence()
    .filter { it.ebene == AuflagenEbene.LAND }.map { it.mitBodenton() }.groupBy { it.typ }
    .mapValues { (typ, felder) ->
        felder.chunked(BODEN_GRUPPE) { gruppe ->
            pruefen()
            LandschaftsPuffer(erstelleAbgeschraegteGelaendeMeshes(geometrie, gruppe).getValue(typ))
        }
    }

@SuppressLint("RestrictedApi")
@Composable
internal fun SceneScope.BodenNodes(
    boden: Map<DreieckTyp,List<LandschaftsPuffer>>, materialien: SpielbrettMaterialien,
) {
    boden.forEach { (typ, gruppen) ->
        val material = materialien.auflage(typ)
        gruppen.forEach { daten ->
            key(daten) { LandschaftsNode(daten, material) }
        }
    }
}

@Composable
internal fun rememberGelaende(
    geometrie: SpielbrettGeometrie, modell: Spielbrett3DModell, modelle: SpielbrettModelle,
    abgeschraegtesGelaende: Boolean, gebuendeltesLand: Boolean,
): BrettGelaende? {
    // Verfügbarkeit ist Snapshot-State: neue Assets invalidieren die Aufteilung, Kameragesten nicht.
    val landModelleVerarbeitet by remember(modelle, modell.auflagen, abgeschraegtesGelaende, gebuendeltesLand) {
        derivedStateOf {
            gebuendeltesLand || modell.auflagen.all {
                modelle.verarbeitet(it.typ.landmodell(abgeschraegtesGelaende))
            }
        }
    }
    val gelaende by key(geometrie, modelle, abgeschraegtesGelaende) {
        produceState<BrettGelaende?>(null, modell.auflagen, modell.zeigeWasserFlaeche,
            landModelleVerarbeitet, gebuendeltesLand) {
            if (!landModelleVerarbeitet) return@produceState
            val (glbAuflagen, ersatzAuflagen) =
                if (gebuendeltesLand) emptyList<DreieckAuflage>() to modell.auflagen
                else modell.auflagen.partition { modelle.verfuegbar(it.typ.landmodell(abgeschraegtesGelaende)) }
            // Ein neues Mesh ersetzt das sichtbare Gelände erst nach abgeschlossener Berechnung.
            value = withContext(Dispatchers.Default) {
                val gebirgsAuflagen = ersatzAuflagen.filter {
                    it.ebene == AuflagenEbene.LAND && it.typ.relief == DreieckRelief.GEBIRGE
                }
                BrettGelaende(
                    auflagen = modell.auflagen,
                    boden = bodenPuffer(geometrie, ersatzAuflagen) { ensureActive() },
                    sockel = erstelleAbgeschraegteGelaendeMeshes(geometrie, glbAuflagen,
                        oberkante = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE -
                            MODELL_BODEN_DICKE * gelaendeModellSkalierung + 0.001f, bevelHoehe = 0f),
                    wasser = if (modell.zeigeWasserFlaeche) {
                        erstelleWasserMeshes(geometrie, modell.auflagen)
                    } else null,
                    gebirgsAuflagen = gebirgsAuflagen,
                    details = geometrie.landschaftsdetails(ersatzAuflagen).vegetationsGruppen(),
                )
            }
        }
    }
    LaunchedEffect(gelaende) {
        if (gelaende != null) Spielbrett3DInstrumentierung.gelaendeErzeugt()
    }
    return gelaende
}

internal class BrettGelaende(
    val auflagen: List<DreieckAuflage>,
    val boden: Map<DreieckTyp, List<LandschaftsPuffer>>,
    val sockel: Map<DreieckTyp, GelaendeMeshDaten>,
    val wasser: WasserMeshes?,
    val gebirgsAuflagen: List<DreieckAuflage>,
    val details: List<VegetationsGruppe>,
) {
    val gebirgsEcken = gebirgsAuflagen.flatMapTo(hashSetOf()) { it.position.zuKartenFeld().ecken() }
}
