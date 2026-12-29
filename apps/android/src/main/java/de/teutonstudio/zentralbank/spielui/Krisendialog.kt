package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.SpielbrettMaterialien
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import kotlin.math.*

@Composable
internal fun reparatursperre(z: SpielZustand, bau: Bau): String? {
    val auftrag = Auftrag(Vorgang.REPARIEREN,bau.id)
    // Dieselbe Bauprobe wie auf dem Brett berücksichtigt auch bereits verplante Vorräte.
    return remember(z,auftrag) {
        try {
            KapitelRegeln.schritt(z,z.auftrag(auftrag))
            null
        } catch (e: Rohstoffmangel) {
            e.bauhinweis(z.spieler.first { it.id==bau.besitzer }.rohstoffe.getOrDefault(e.ware,0))
        } catch (e: IllegalArgumentException) {
            e.message ?: "Ein Neubau ist in diesem Zug nicht möglich."
        }
    }
}

@Composable
internal fun Krisendialog(
    tag: String, titel: String, schliessen: () -> Unit,
    schliesstext: String = "Später",
    aktionen: @Composable RowScope.() -> Unit = {},
    inhalt: @Composable ColumnScope.() -> Unit
) {
    Dialog(schliessen,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.widthIn(max=744.dp).fillMaxWidth(.94f).testTag(tag),
            shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(horizontal=22.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(titel,style=MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    inhalt()
                }
                FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.End)) {
                    Nebentaste(schliesstext,beiKlick=schliessen)
                    aktionen()
                }
            }
        }
    }
}

@Composable
internal fun Krisenszene(
    tag: String, beschreibung: String, azimut: Float, startneigung: Float, startzoom: Float,
    hinweisOben: Boolean = false,
    inhalt: @Composable BoxWithConstraintsScope.(winkel: Float, hoehe: Float, zoom: Float, blick: Position) -> Unit
) {
    var drehung by remember { mutableFloatStateOf(0f) }
    var neigung by remember { mutableFloatStateOf(startneigung) }
    var zoom by remember(startzoom) { mutableFloatStateOf(startzoom) }
    BoxWithConstraints(Modifier.fillMaxWidth().layout { measurable, grenzen ->
        // Auf breiten Leseblättern hat die Höhenbegrenzung Vorrang vor dem Seitenverhältnis.
        val hoehe=minOf((grenzen.maxWidth/1.86f).roundToInt(),354.dp.roundToPx())
            .coerceIn(grenzen.minHeight,grenzen.maxHeight)
        val szene=measurable.measure(grenzen.copy(minHeight=hoehe,maxHeight=hoehe))
        layout(szene.width,szene.height) { szene.place(0,0) }
    }
        .clip(RoundedCornerShape(16.dp))
        .background(Brush.verticalGradient(listOf(Color(0xFF274D49),Color(0xFF112E2C))))
        .testTag(tag).semantics {
            contentDescription=beschreibung
            stateDescription="${drehung.roundToInt()%360} Grad"
        }) {
        if (LocalInspectionMode.current || maxWidth<=0.dp || maxHeight<=0.dp) return@BoxWithConstraints
        val winkel=(drehung+azimut)*PI.toFloat()/180f
        val hoehe=neigung*PI.toFloat()/180f
        val radius=8f*cos(hoehe)
        val blick=Position(radius*sin(winkel),8f*sin(hoehe),radius*cos(winkel))
        inhalt(winkel,hoehe,zoom,blick)
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            detectTransformGestures { _,weg,faktor,winkelDelta ->
                drehung=(drehung-weg.x/density*.4f+winkelDelta).mod(360f)
                neigung=(neigung-weg.y/density*.38f).coerceIn(5f,65f)
                zoom=(zoom*faktor).coerceIn(.75f,2.4f)
            }
        })
        IconButton({ drehung=0f; neigung=startneigung; zoom=startzoom },Modifier.align(Alignment.TopEnd)
            .semantics { contentDescription="Ansicht zurücksetzen" },
            colors=IconButtonDefaults.iconButtonColors(contentColor=Elfenbein)) {
            Symbol(Zeichen.LinksDrehen,20.dp)
        }
        val hinweis = if (hinweisOben) Modifier.align(Alignment.TopEnd).padding(top=14.dp,end=48.dp)
            else Modifier.align(Alignment.BottomCenter).padding(6.dp)
        Text("Zum Drehen ziehen",hinweis
            .background(Color(0xB312322E),RoundedCornerShape(6.dp)).padding(horizontal=7.dp,vertical=2.dp),
            color=Elfenbein,style=MaterialTheme.typography.labelSmall)
    }
}

/** Alle Teile eines Vorfalls starten und wiederholen sich gemeinsam, auch bei verzögertem Übergreifen. */
internal class Ereignisuhr(dauer: Float) {
    private val periode = (dauer * 1_000_000).roundToLong() * 1_000L
    private var start: Long? = null

    fun zeit(jetzt: Long, verzoegerung: Float, laenge: Float): Float {
        val beginn = start ?: jetzt.also { start = it }
        return (((jetzt-beginn) % periode)/1e9f - verzoegerung).coerceIn(0f,laenge)
    }
}

@Composable
internal fun SceneScope.Krisenmodell(
    datei: String, position: Position = Position(0f), scale: Scale = Scale(1f),
    uhr: Ereignisuhr? = null, verzoegerung: Float = 0f,
    spielerfarbe: Color? = null, beiAnimationszeit: ((Float) -> Unit)? = null,
) {
    val szene=remember(modelLoader,datei) { modelLoader.createModelInstance("ereignisse/$datei.glb") }
    val brandfarben=if (datei.startsWith("brand_")) remember(materialLoader) {
        SpielbrettMaterialien(materialLoader)
    } else null
    ModelNode(szene,position=position,scale=scale,autoAnimate=false,apply={
        if (spielerfarbe!=null) {
            for (material in materialInstances.flatten()) {
                if (material.name=="Spielerfarbe" && material.material.hasParameter("baseColorFactor")) {
                    material.setParameter("baseColorFactor",com.google.android.filament.Colors.RgbaType.SRGB,
                        spielerfarbe.red,spielerfarbe.green,spielerfarbe.blue,spielerfarbe.alpha)
                }
            }
        }
        // Die Animationsuhr beginnt beim ersten sichtbaren Bild und läuft beim Drehen weiter.
        if (animator.animationCount>0) {
            val dauer=animator.getAnimationDuration(0)
            val ablauf=uhr ?: Ereignisuhr(dauer)
            // Nur die betroffene Instanz umschalten. Beim Neustart der Szene sind auch
            // die ursprünglichen Dächer, Fassaden und Spielerfarben wieder da.
            val original=if (brandfarben!=null) materialInstances else emptyList()
            val verkohlt=brandfarben?.let { farben ->
                original.map { gruppe -> gruppe.map { material ->
                    farben.landschaft(brandton(material.name))
                } }
            }
            var verrusst=false
            onFrame={ jetzt ->
                val sekunden=ablauf.zeit(jetzt,verzoegerung,dauer)
                // Kurz vor dem Einsturz verdecken Flammen und Rauch die Farbgrenze.
                if (verkohlt!=null && verrusst!=(sekunden>=2.3f)) {
                    verrusst=sekunden>=2.3f
                    materialInstances=if (verrusst) verkohlt else original
                }
                // Einige Renderer springen bei exakt der Cliplänge zum ersten Bild zurück.
                animator.applyAnimation(0,minOf(sekunden,(dauer-.001f).coerceAtLeast(0f)))
                beiAnimationszeit?.invoke(sekunden)
            }
        }
    })
}

internal fun brandton(material: String) = when (material) {
    "Granit","Beton","Fels","Erz","Lehmschicht","Kalk","Bank_Kalkstein" -> Color(0xFF736964)
    "Dach","Ziegelrot","Tonrot","Lehm","Kupfer" -> Color(0xFF512E24)
    "Metall","Baustahl","Stahlblech","Erzkante","Eisenerz" -> Color(0xFF3D3838)
    "Holz","Eiche","Holzschnitt","Eichenholz" -> Color(0xFF291E1B)
    else -> Color(0xFF161517)
}
