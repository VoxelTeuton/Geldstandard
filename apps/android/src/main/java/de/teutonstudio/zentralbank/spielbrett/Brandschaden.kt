package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color

/** Verkohlter Dachstuhl, eingebrochene Außenwand und ausgeglühter Schornstein. */
@Composable
internal fun SceneScope.Brandruine(p: BrettPunkt, boden: Float, material: SpielbrettMaterialien) {
    val asche=material.landschaft(Color(0xFF585150))
    val balken=material.landschaft(Color(0xFF2D2221))
    val ziegel=material.landschaft(Color(0xFF8A4936))
    val glut=material.unbeleuchtet(Color(0xFFE95C20))
    Node(position=Position(p.x,boden+.024f,p.z),rotation=Rotation(y=18f)) {
        CubeNode(size=Size(.88f,.055f,.64f),position=Position(y=.03f),materialInstance=asche)
        CubeNode(size=Size(.69f,.04f,.46f),position=Position(y=.068f),materialInstance=balken)
        CubeNode(size=Size(.54f,.24f,.09f),position=Position(-.13f,.15f,-.25f),materialInstance=asche)
        CubeNode(size=Size(.09f,.18f,.39f),position=Position(-.36f,.12f,-.04f),materialInstance=ziegel)
        CubeNode(size=Size(.17f,.49f,.16f),position=Position(.26f,.27f,-.18f),materialInstance=ziegel)
        CubeNode(size=Size(.21f,.07f,.20f),position=Position(.26f,.52f,-.18f),materialInstance=balken)
        for (i in 0..2) {
            CubeNode(size=Size(.075f,.32f+i*.054f,.075f),position=Position(-.28f+i*.18f,.25f,-.23f),
                rotation=Rotation(z=15f-i*12f),materialInstance=balken)
            CubeNode(size=Size(.13f,.023f,.038f),position=Position(-.21f+i*.17f,.101f,.07f-i*.04f),
                rotation=Rotation(y=32f-i*46f),materialInstance=glut)
        }
        CubeNode(size=Size(.71f,.07f,.09f),position=Position(-.04f,.16f,.12f),
            rotation=Rotation(y=32f,z=-13f),materialInstance=balken)
        CubeNode(size=Size(.44f,.07f,.09f),position=Position(.17f,.17f,.08f),
            rotation=Rotation(y=-36f,z=16f),materialInstance=balken)
    }
}

/** Ein Emitter je Brand. Die Rust-Engine bewegt Flammen, Funken und Rauch. */
@Composable
internal fun SceneScope.Brandherde(orte: List<BrettPunkt>) {
    orte.forEachIndexed { i, p ->
        key(p) { Particles(Shader.FIRE, Position(p.x, .16f, p.z), phase = i.toFloat()) }
    }
}
