package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.*
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.graphics.Color
import com.google.android.filament.MaterialInstance
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import kotlin.math.*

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

/** Gemeinsame Uhr für alle Brandfelder. Nur Flammen, Funken und Rauch bewegen sich. */
@Composable
internal fun SceneScope.Brandherde(orte: List<BrettPunkt>) {
    if (orte.isEmpty()) return
    val material=remember(materialLoader) { SpielbrettMaterialien(materialLoader) }
    val rot=material.unbeleuchtet(Color(0xFFF2390A))
    val orange=material.unbeleuchtet(Color(0xFFFF8416))
    val kern=material.unbeleuchtet(Color(0xFFFFE469))
    val rauch=material.landschaft(Color(0xAB544D49))
    val zeit by produceState(0f) {
        val start=withFrameNanos { it }
        while (true) withInfiniteAnimationFrameNanos { value=((it-start)%120_000_000_000L)/1e9f }
    }
    for ((i,p) in orte.withIndex()) key(i) {
        Node(position=Position(p.x,.16f,p.z)) {
            for (j in 0..4) {
                val phase=zeit*6f+j*3.7f+i
                val x=.32f*cos(j*2.4f)
                val z=.32f*sin(j*2.4f)
                val h=.78f+.16f*sin(phase)+.10f*cos(phase*2.7f)
                val wind=.08f+.065f*sin(phase*1.4f)
                Flamme(x,z,h,wind,rot,orange,kern)
            }
            repeat(5) { j ->
                val t=(zeit*.72f+j*.2f+i*.37f)%1f
                val radius=(.12f+.21f*t)*min(1f,(1f-t)*4f)
                SphereNode(radius=1f,stacks=5,slices=7,materialInstance=rauch,
                    position=Position(.14f+.53f*t+.1f*sin(4f*zeit+j),.86f+t*1.54f,.09f*cos(j*1.5f)),
                    scale=Scale(radius))
                val funke=(zeit*1.5f+.2f*j)%1f
                CubeNode(size=Size(.052f,.10f,.055f),materialInstance=kern,
                    position=Position(.38f*cos(2f*j)+.28f*funke,.64f+1.02f*funke,.37f*sin(2f*j)),
                    scale=Scale(1f-funke))
            }
        }
    }
}

@Composable
private fun SceneScope.Flamme(x: Float,z: Float,h: Float,wind: Float,
                              rot: MaterialInstance,orange: MaterialInstance,kern: MaterialInstance) {
    SphereNode(radius=1f,stacks=4,slices=6,materialInstance=rot,
        position=Position(x,h*.42f,z),scale=Scale(.205f,h*.48f,.205f))
    SphereNode(radius=1f,stacks=4,slices=6,materialInstance=orange,
        position=Position(x+wind,h*.69f,z+.03f),rotation=Rotation(z=-wind*80f),
        scale=Scale(.164f,h*.52f,.162f))
    SphereNode(radius=1f,stacks=4,slices=5,materialInstance=kern,
        position=Position(x+wind*.65f,h*.37f,z+.106f),scale=Scale(.15f,h*.38f,.154f))
}
