package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.grafik.*

/** Geometrische Himmelsrichtungen ohne vier Rastertexturen. */
@Composable
internal fun SceneScope.Kompasszeichen(text: String, groesse: Float, position: Position, winkel: Float) {
    val muster = when (text) {
        "N" -> listOf("10001","11001","10101","10011","10001")
        "O" -> listOf("01110","10001","10001","10001","01110")
        "S" -> listOf("01111","10000","01110","00001","11110")
        else -> listOf("10001","10001","10101","10101","01010")
    }
    val material = remember(text) {
        materialLoader.createUnlitColorInstance(if (text == "N") Color(0xFFD32F2F) else Color.White)
    }
    Node(position, Rotation(y = winkel), Scale(groesse / 8f)) {
        muster.forEachIndexed { z, zeile ->
            zeile.forEachIndexed { x, pixel ->
                if (pixel == '1') CubeNode(Size(1.02f,.01f,1.02f), material, Position(x-2f,0f,z-2f))
            }
        }
    }
}
