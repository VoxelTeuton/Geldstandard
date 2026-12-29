package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import android.content.Context
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelpunkt
import dev.romainguy.kotlin.math.Quaternion
import android.util.Log
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ältere Truppenmodelle haben noch die Materialnamen aus dem Blender-Export. */
internal fun SpielbrettModellAsset.nutztSpielerfarbe(material: String): Boolean =
    material == "Spielerfarbe" || when (this) {
        SpielbrettModellAsset.RITTER -> material == "Indigo" || material == "Zinnober" || material == "Eisen"
        SpielbrettModellAsset.PANZER, SpielbrettModellAsset.KRIEGSSCHIFF -> material == "Militaer"
        else -> false
    }

internal val SpielbrettModellAsset.animiert: Boolean
    get() = this == SpielbrettModellAsset.ZIEGELBRENNER || this == SpielbrettModellAsset.BRANDRUINE ||
        this == SpielbrettModellAsset.WINDMUEHLE || this == SpielbrettModellAsset.VIEHHOF

/** Die rohen GLBs erlauben nach Displaywechsel einen Neuaufbau des GL-Kontexts.
 * Eine Geometrie pro Datei. Instanzen und Materialvarianten verwaltet Rust. */
internal class SpielbrettModelle(materialLoader: MaterialLoader) {
    val licht = Gebaeudelicht(materialLoader)
    val assets = mutableStateMapOf<SpielbrettModellAsset, Geometry?>()
    private var vorkommen = 0

    fun verfuegbar(asset: SpielbrettModellAsset?) = asset != null && assets[asset] != null
    fun verarbeitet(asset: SpielbrettModellAsset?) = asset == null || assets.containsKey(asset)
    fun anzahlAktiverVorkommen() = vorkommen
    fun vorkommen(delta: Int) { vorkommen += delta }

    suspend fun laden(context: Context, auswahl: Set<SpielbrettModellAsset>) {
        assets.keys.retainAll(auswahl)
        for (asset in auswahl) {
            if (assets.containsKey(asset)) continue
            val rolle = when (asset) {
                SpielbrettModellAsset.RITTER -> 1
                SpielbrettModellAsset.PANZER, SpielbrettModellAsset.KRIEGSSCHIFF -> 2
                else -> 0
            }
            assets[asset] = try {
                withContext(Dispatchers.IO) {
                    Geometry(1, rolle, bytes = context.assets.open(asset.assetPfad).use { it.readBytes() })
                }
            } catch (e: java.io.IOException) {
                Log.e("SpielbrettModelle", "Asset fehlt: ${asset.assetPfad}", e)
                null
            }
        }
    }
}

/** true, wenn das GLB dargestellt wird; andernfalls zeichnet der Aufrufer seine Ersatzgeometrie. */
@Composable
internal fun SceneScope.SpielbrettModellNode(
    modelle: SpielbrettModelle,
    asset: SpielbrettModellAsset?,
    position: Position,
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    farbe: Color = Color.White,
    bodenFarbe: Color? = null,
    turmdrehung: Float = 0f,
    kugelNormal: Kugelpunkt? = null,
    ausrichtung: Quaternion? = null,
): Boolean {
    val geometry = asset?.let { modelle.assets[it] } ?: return false
    val node = remember(geometry) {
        GeometryNode(geometry, MaterialInstance(Shader.MODEL)).apply {
            time = if (asset.animiert) -1f else 0f
        }
    }
    if (asset.istVorkommen) DisposableEffect(modelle, node) {
        modelle.vorkommen(1)
        onDispose { modelle.vorkommen(-1) }
    }
    SideEffect {
        val orientierung = ausrichtung ?: kugelNormal?.let { n ->
            // Kürzeste Drehung von +Y auf die Oberflächennormale, Sonderfall Südpol.
            val l = kotlin.math.sqrt(2.0*(1.0+n.y))
            if (l < 1e-6) Quaternion(1f,0f,0f,0f)
                else Quaternion((n.z/l).toFloat(),0f,(-n.x/l).toFloat(),(l/2).toFloat())
        }
        node.position = position
        node.rotation = rotation
        node.orientation = orientierung
        node.scale = scale
        node.turret = turmdrehung
        val boden = asset == SpielbrettModellAsset.GELAENDE_EBENE || asset == SpielbrettModellAsset.SPIEL_GELAENDE_EBENE
        node.tint = if (boden) bodenFarbe else farbe
        node.mode = if (!boden) 1f else if (bodenFarbe != null) 2f else 0f
    }
    NodeLifecycle(node, content = null)
    return true
}
