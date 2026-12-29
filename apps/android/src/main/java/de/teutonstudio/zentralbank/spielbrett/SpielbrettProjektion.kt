package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import com.google.android.filament.View
import de.teutonstudio.zentralbank.fachlogik.modell.KartenFeld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import io.github.sceneview.utils.worldToScreen

/** Verwendet die aktuelle Kameraposition, auch während einer Geste. */
internal class SpielbrettBlick(private val view: View, private val kamera: CameraNode) {
    fun pixel(position: Position): Offset? {
        if (-kamera.getLocalPosition(position).z <= kamera.near) return null
        return bildpunkt(position)
    }

    fun bildpunkt(position: Position): Offset? =
        view.worldToScreen(position)?.let { Offset(it.x, it.y) }

    fun projiziereAnzeigen(
        geometrie: SpielbrettGeometrie,
        orte: Set<KartenOrt>,
        gebaeude: Map<KartenOrt, BauwerkHoverZiel>,
        empfehlungen: List<KartenOrt.Ecke>,
        dichte: Float,
    ): Map<KartenOrt, GebaeudeAnker> = buildMap {
        for (ort in orte) {
            val ziel = gebaeude[ort]
            val pos = if (ort is KartenOrt.Ecke && ort in empfehlungen) {
                val punkt = geometrie.punkt(ort.position) ?: continue
                Position(punkt.x, PLANUNGS_RASTER_HOEHE, punkt.z)
            } else ziel?.let { Position(it.infoPosition.x, it.trefferEnde.y, it.infoPosition.z) }
                ?: geometrie.kartenAnker(ort) ?: continue
            val mitte = pixel(pos) ?: continue
            val rand = bildpunkt(Position(pos.x + (ziel?.trefferRadius ?: .3f), pos.y, pos.z))
            val radius = rand?.let { kotlin.math.hypot(it.x - mitte.x, it.y - mitte.y) } ?: 0f
            put(ort, GebaeudeAnker(mitte, maxOf(8f * dichte, radius)))
        }
    }
}

/** Ein abgeschnittener Umriss darf nicht als vollständiges Baufeld erscheinen. */
internal inline fun projiziereBaupunkte(
    anker: Map<KartenOrt, List<BrettPunkt>>,
    letzterTipp: KartenHoverBild?,
    oelfelder: Map<DreieckPosition, Float>,
    projiziere: (Position) -> Offset?,
): Baupunkte = buildMap {
    for ((ort, punkte) in anker) {
        // Wasserflächen behalten beim Schwenken ihre tatsächliche Höhe.
        val hoehe = letzterTipp?.takeIf { it.ort == ort }?.hoehe
            ?: (ort as? KartenOrt.Feld)?.let { oelfelder[it.position.zu3DPosition()] }
            ?: PLANUNGS_RASTER_HOEHE
        val pixel = punkte.mapNotNull { p -> projiziere(Position(p.x, hoehe, p.z)) }
        if (pixel.size == punkte.size) put(ort, pixel)
    }
}

/** Projektionsdaten bleiben beim Wiederaufbau der Szene erhalten. Nur die UI-Ebenen lesen sie. */
internal class SpielbrettProjektionen {
    val anzeigen = mutableStateOf<Map<KartenOrt, GebaeudeAnker>>(emptyMap())
    val bauwerke = mutableStateOf<Map<String, SchwebekartenAnker>>(emptyMap())
    val himmelsrichtungen = mutableStateOf<List<Pair<String, Offset>>>(emptyList())

    fun aktualisiere(
        blick: SpielbrettBlick,
        infoAnker: Map<String, Pair<Position, Dp>>,
        himmelsAnker: List<Pair<String, Position>>,
    ) {
        himmelsrichtungen.value = himmelsAnker.mapNotNull { (text, welt) ->
            blick.bildpunkt(welt)?.let { text to it }
        }
        bauwerke.value = buildMap {
            for ((schluessel, daten) in infoAnker) {
                val pixel = blick.pixel(daten.first) ?: continue
                if (pixel.x.isFinite() && pixel.y.isFinite()) {
                    put(schluessel, SchwebekartenAnker(pixel, daten.second))
                }
            }
        }
    }
}

@Composable
internal fun rememberSpielbrettProjektionen(): SpielbrettProjektionen = remember { SpielbrettProjektionen() }

private fun SpielbrettGeometrie.kartenAnker(ort: KartenOrt): Position? {
    val punkt = when (ort) {
        is KartenOrt.Feld -> dreieck(ort.position.zu3DPosition()).mittelpunkt
        is KartenOrt.Ecke -> punkt(ort.position)
        is KartenOrt.Kante -> {
            val anfang = punkt(ort.position.anfang) ?: return null
            val ende = punkt(ort.position.ende) ?: return null
            BrettPunkt((anfang.x + ende.x) / 2f, (anfang.z + ende.z) / 2f)
        }
    }
    return punkt?.let { Position(it.x, OBJEKT_BASIS_HOEHE + 0.3f, it.z) }
}

@Composable
internal fun SpielbrettProjektionen.debugProjektionen(
    cameraNode: CameraNode,
    geometrie: SpielbrettGeometrie,
    wirtschaftsGebaeude: Map<KartenOrt, BauwerkHoverZiel>,
    bauwerkHoverZiele: List<BauwerkHoverZiel>,
) {
    DisposableEffect(cameraNode, geometrie, wirtschaftsGebaeude, bauwerkHoverZiele) {
        val projektion: (KartenFeld) -> Offset? = { feld ->
            val punkt = geometrie.dreieck(feld.zu3DPosition()).mittelpunkt
            cameraNode.view?.worldToScreen(Position(punkt.x, OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE, punkt.z))
                ?.let { Offset(it.x, it.y) }
        }
        val wirtschaftsProjektion: (KartenOrt) -> Offset? = { anzeigen.value[it]?.mitte }
        val bauwerkProjektion: (KartenOrt) -> Offset? = { ort ->
            val treffer = bauwerkHoverZiele.firstOrNull {
                it.typ.form==SpielObjektForm.PANZER && it.kartenOrt()==ort
            }
            (treffer ?: wirtschaftsGebaeude[ort])?.let { ziel ->
                cameraNode.view?.worldToScreen(Position(
                    ziel.infoPosition.x, (ziel.trefferAnfang.y + ziel.trefferEnde.y) / 2f, ziel.infoPosition.z,
                ))?.let { Offset(it.x, it.y) }
            }
        }
        Spielbrett3DInstrumentierung.wirtschaftsProjektion = wirtschaftsProjektion
        Spielbrett3DInstrumentierung.feldProjektion = projektion
        Spielbrett3DInstrumentierung.bauwerkProjektion = bauwerkProjektion
        onDispose {
            if (Spielbrett3DInstrumentierung.wirtschaftsProjektion === wirtschaftsProjektion) {
                Spielbrett3DInstrumentierung.wirtschaftsProjektion = null
            }
            if (Spielbrett3DInstrumentierung.feldProjektion === projektion) {
                Spielbrett3DInstrumentierung.feldProjektion = null
            }
            if (Spielbrett3DInstrumentierung.bauwerkProjektion === bauwerkProjektion) {
                Spielbrett3DInstrumentierung.bauwerkProjektion = null
            }
        }
    }
}
