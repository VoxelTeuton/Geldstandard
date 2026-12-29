package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.ModellSzene
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val BANK_MASSSTAB = .1f
private val bildmitte = Offset(.5f, .5f)
private const val gestenHinweis = "Ein Finger dreht · Zwei Finger zoomen und verschieben"

/** Größe des ungeschnittenen Kamerabilds in Modellkoordinaten.
 * So kann ein gewählter Bildmittelpunkt beim Formatwechsel stehen bleiben. */
internal class Bankprojektion(private val aspekt: Float, azimut: Float, hoehe: Float) {
    private val breite = 8.31f * abs(cos(azimut)) + 4.86f * abs(sin(azimut))
    private val tiefe = 8.31f * abs(sin(azimut)) + 4.86f * abs(cos(azimut))
    private val hoch = 4.83f * cos(hoehe) + tiefe * sin(hoehe)
    private val bildhoehe = 2f * maxOf(breite / (.93f * aspekt), hoch / .94f)
    private val bildbreite = bildhoehe * aspekt

    fun modellweg(anteil: Offset) = Offset(anteil.x * bildbreite, anteil.y * bildhoehe)

    fun ausschnitt(fokus: Offset, anteil: Float): Rect {
        // ModellSzene projiziert standardmäßig von -Aspekt bis +Aspekt und -1 bis +1.
        val faktor = BANK_MASSSTAB * .5f
        val mitte = bildmitte + Offset(fokus.x / aspekt, fokus.y) * faktor
        val rand = Offset(1f, 1f) * (bildhoehe * anteil * faktor * .5f)
        return Rect(mitte - rand, mitte + rand)
    }
}

internal class Bankblick {
    companion object {
        val Saver = listSaver<Bankblick, Float>(
            save = { with(it) { listOf(winkel, neigung, fokus.x, fokus.y, anteil) } },
            restore = { werte ->
                Bankblick().apply {
                    winkel = werte[0]
                    neigung = werte[1]
                    fokus = Offset(werte[2], werte[3])
                    anteil = werte[4]
                }
            },
        )
    }

    var winkel by mutableFloatStateOf(0f)
    var neigung by mutableFloatStateOf(12f)
    private var fokus by mutableStateOf(Offset.Zero)
    private var anteil by mutableFloatStateOf(1f)
    val vorne get() = winkel == 0f && neigung == 12f && anteil == 1f

    fun ausschnitt(projektion: Bankprojektion) = projektion.ausschnitt(fokus, anteil)

    fun zuruecksetzen(vonOben: Boolean = false) {
        winkel = 0f
        neigung = if (vonOben) 90f else 12f
        anteil = 1f
        fokus = Offset.Zero
    }

    fun zoomen(projektion: Bankprojektion, anker: Offset, bewegung: Offset, faktor: Float) {
        val neu = (anteil / faktor).coerceIn(1f / 6f, 1f)
        if (neu >= .999f) {
            anteil = 1f
            fokus = Offset.Zero
            return
        }
        // Der bisherige Punkt zwischen den Fingern bleibt unter der neuen Fingermitte.
        val ziel = fokus + projektion.modellweg((anker - bildmitte) * (anteil - neu) - bewegung * neu)
        val rand = projektion.modellweg(bildmitte * (1f - neu))
        fokus = Offset(ziel.x.coerceIn(-rand.x, rand.x), ziel.y.coerceIn(-rand.y, rand.y))
        anteil = neu
    }
}

@Composable
internal fun Anleiheszene(
    modifier: Modifier,
    blick: Bankblick = rememberSaveable(saver = Bankblick.Saver) { Bankblick() },
    zurKarte: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.background(Brush.verticalGradient(listOf(
        Color(0xFFB4CDC4), Color(0xFFF9EBCB), Color(0xFFE2CEAA)
    )))) {
        val kompakt = maxHeight < 380.dp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(10.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (zurKarte != null) {
                    SpielTaste("Zur Karte", Zeichen.Karte, grund = Tannengruen, beiKlick = zurKarte)
                }
                SpielTaste("Draufsicht", Zeichen.Brett, grund = Tannengruen) {
                    blick.zuruecksetzen(vonOben = true)
                }
                SpielTaste(if (blick.vorne) "Vorderansicht" else "Zur Vorderansicht", Zeichen.Brett, grund = Tannengruen) {
                    blick.zuruecksetzen()
                }
            }
            Bankmodell(Modifier.fillMaxWidth().weight(1f), blick)
            if (kompakt) {
                Text(gestenHinweis, Modifier.padding(4.dp),
                    style = MaterialTheme.typography.labelSmall, color = Tannengruen)
            } else {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Geld gegen Anleihe", fontFamily = FontFamily.Serif, fontSize = 24.sp, color = Tannengruen)
                    Text("Die Zentralbank schafft neues Geld. Die Geschäftsbank kauft dir die Anleihe für 10 Mark ab. " +
                        "Du zahlst ihr Zinsen und am Ende die 10 Mark zurück.",
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = Tinte)
                    Text(gestenHinweis, style = MaterialTheme.typography.labelLarge, color = Tannengruen)
                }
            }
        }
    }
}

@Composable
private fun Bankmodell(modifier: Modifier, ansicht: Bankblick) {
    BoxWithConstraints(modifier) {
        // Beim Wiederherstellen des Dialogs kann die Liste schon vor dem ersten
        // sichtbaren Frame gemessen werden. Die Textur erst im aktiven Fenster anlegen.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var bereit by remember(lifecycle) { mutableStateOf(false) }
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                withFrameNanos { }
                bereit = true
            }
        }
        if (!bereit) return@BoxWithConstraints
        val seitenverhaeltnis = (maxWidth / maxHeight).takeIf { it.isFinite() && it > 0f } ?: 1f
        val azimut = Math.toRadians(ansicht.winkel.toDouble()).toFloat()
        val hoehe = Math.toRadians(ansicht.neigung.toDouble()).toFloat()
        val radius = 8f * cos(hoehe)
        val blick = Position(-radius * sin(azimut), 8f * sin(hoehe), radius * cos(azimut))
        // Bei genau 90° ist die Weltachse parallel zur Blickrichtung.
        val oben = Position(sin(hoehe) * sin(azimut), cos(hoehe), -sin(hoehe) * cos(azimut))
        val projektion = Bankprojektion(seitenverhaeltnis, azimut, hoehe)
        val aktuell by rememberUpdatedState(projektion)
        ModellSzene(emptySet(), maxWidth, maxHeight, Modifier.fillMaxSize(), blickVon = blick, blickOben = oben,
            ausschnitt = ansicht.ausschnitt(projektion),
            darstellung = {
                val szene = remember(modelLoader) { modelLoader.createModelInstance("tutorial/anleihe.glb") }
                ModelNode(szene, position = Position(y = -4.29f * BANK_MASSSTAB), scale = Scale(BANK_MASSSTAB),
                    autoAnimate = true, animationLoop = true)
            }, vordergrund = { _, _ -> })
        Box(Modifier.fillMaxSize().semantics {
            contentDescription = "Drucker an der Zentralbank und Bankier mit Anleihe vor der Geschäftsbank"
        }.pointerInput(ansicht) {
            awaitEachGesture {
                val start = awaitFirstDown()
                var mehrere = false
                var drehen = false
                do {
                    val ereignis = awaitPointerEvent()
                    val finger = ereignis.changes
                    if (finger.size > 1) mehrere = true
                    if (finger.count { it.pressed && it.previousPressed } >= 2) {
                        fun normiert(p: Offset) = Offset(p.x / size.width, p.y / size.height)
                        ansicht.zoomen(
                            aktuell,
                            normiert(ereignis.calculateCentroid(useCurrent = false)),
                            normiert(ereignis.calculatePan()),
                            ereignis.calculateZoom(),
                        )
                    } else if (!mehrere) {
                        val punkt = finger.first()
                        if ((punkt.position - start.position).getDistance() > viewConfiguration.touchSlop) drehen = true
                        if (drehen) {
                            val weg = punkt.position - punkt.previousPosition
                            ansicht.winkel = (ansicht.winkel + weg.x * 240f / size.width) % 360f
                            ansicht.neigung = (ansicht.neigung - weg.y * 85f / size.height).coerceIn(2f, 90f)
                        }
                    }
                    if (mehrere || drehen) finger.forEach { it.consume() }
                } while (finger.any { it.pressed })
            }
        })
    }
}
