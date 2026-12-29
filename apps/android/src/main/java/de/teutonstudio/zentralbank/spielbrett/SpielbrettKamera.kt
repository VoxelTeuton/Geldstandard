package de.teutonstudio.zentralbank.spielbrett

import android.view.MotionEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import com.google.android.filament.Engine
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private const val KAMERA_FOKUS_HOEHE = AUFLAGEN_HOEHE * 0.2f

internal fun maximalerSpielbrettZoom(kameraAbstand: Float): Float =
    (kameraAbstand / (3f * GRUNDDREIECK_SEITENLAENGE)).coerceAtLeast(BetrachtungsTransformation.MIN_ZOOM)

/**
 * 28 mm auf 24 mm Sensor an der kürzeren nutzbaren Seite. Filament bezieht die
 * Brennweite auf die volle Höhe. Beim Drehen tauschen dadurch die Bildwinkel
 * ihre Achsen, während der Maßstab am Fokus und die Zoomgrenzen gleich bleiben.
 */
private const val BRENNWEITE_MM = 28.0
internal const val BRENNWEITE_PRO_SEITE = BRENNWEITE_MM / 24.0

internal fun IntSize.kurzeSeite() = min(width, height).coerceAtLeast(1)

internal fun brennweiteMm(seitenverhaeltnis: Double, nutzbarerAnteil: Double): Double =
    BRENNWEITE_MM * min(1.0, seitenverhaeltnis) * nutzbarerAnteil

internal class SpielbrettKameraKnoten(engine: Engine) : CameraNode(engine) {
    var projektionNeu = true

    var nutzbarerAnteil = 1.0
        set(value) {
            if (value == field) return
            field = value
            updateProjection()
        }

    // SceneView meldet die tatsächliche Renderfläche unabhängig von Compose.
    // Auch nach einer Änderung der Nah- oder Ferngrenze dieselbe Optik anwenden.
    override fun updateProjection(focalLength: Double, near: Float, far: Float, aspect: Double) {
        if (aspect.isFinite() && aspect > 0.0) {
            super.updateProjection(brennweiteMm(aspect, nutzbarerAnteil), near, far, aspect)
            projektionNeu = true
        }
    }
}

@Composable
internal fun rememberSpielbrettKameraKnoten(engine: Engine): SpielbrettKameraKnoten {
    val kamera = remember(engine) { SpielbrettKameraKnoten(engine) }
    DisposableEffect(kamera) { onDispose { kamera.destroy() } }
    return kamera
}

internal data class SpielbrettKamera(
    val position: Position,
    val fokus: Position,
    val oben: Direction,
    val maximalerZoom: Float,
    val massstab: Float?,
    val kartenMitte: Offset? = null,
    val kugel: Kugelkamera? = null,
    val nutzbarerAnteil: Double = 1.0,
) {
    val abstand = hypot(position.y - fokus.y, hypot(position.x - fokus.x, position.z - fokus.z))
    fun welteinheitenProPixel(zoom: Float): Float? = massstab?.div(min(zoom, maximalerZoom))
}

@Composable
internal fun spielbrettKamera(
    blick: BetrachtungsTransformation,
    szenengroesse: Float,
    groesse: IntSize,
    freiraum: PaddingValues,
): SpielbrettKamera {
    val frei = if (blick.neigungGrad == BetrachtungsTransformation.DRAUFSICHT_GRAD) {
        val richtung = LocalLayoutDirection.current
        val ziel = with(LocalDensity.current) {
            Rect(
                freiraum.calculateLeftPadding(richtung).toPx(),
                freiraum.calculateTopPadding().toPx(),
                groesse.width - freiraum.calculateRightPadding(richtung).toPx(),
                groesse.height - freiraum.calculateBottomPadding().toPx(),
            )
        }
        // Das Seitenverhältnis folgt sofort der Renderfläche. Nur der durch die
        // Leisten geänderte Ausschnitt gleitet in die neue Lage. Die Gesten
        // verwenden in jedem Zwischenbild den gleichen Fokus und Maßstab.
        if (ziel.isEmpty) ziel else {
            val mitte = Offset(groesse.width * .5f, groesse.height * .5f)
            val versatz = animateOffsetAsState(ziel.center - mitte, tween(180), label = "Kartenmitte")
            val seite = animateFloatAsState(ziel.minDimension, tween(180), label = "Kartenausschnitt")
            Rect(center = mitte + versatz.value, radius = seite.value * .5f)
        }
    } else null
    return berechneSpielbrettKamera(blick, szenengroesse, groesse, frei)
}

internal fun berechneSpielbrettKamera(
    blick: BetrachtungsTransformation,
    szenengroesse: Float,
    groesse: IntSize,
    freierBereich: Rect?,
): SpielbrettKamera {
    if (blick.neigungGrad == BetrachtungsTransformation.DRAUFSICHT_GRAD) {
        val frei = requireNotNull(freierBereich).takeUnless { it.isEmpty }
            ?: Rect(0f, 0f, groesse.width.toFloat(), groesse.height.toFloat())
        // Den Kartenmittelpunkt zwischen die Leisten rücken, ohne den gespeicherten Fokus zu ändern.
        // Der Umkreis hält alle sechs Ecken bei jeder Drehung im Bild, ohne Zoomwechsel.
        val seite = frei.minDimension.coerceAtLeast(1f)
        val durchmesser = 1.08f * szenengroesse
        val massstab = durchmesser / seite
        val abstand = durchmesser * BRENNWEITE_PRO_SEITE.toFloat()
        val maximalerZoom = maximalerSpielbrettZoom(abstand)
        val zoom = min(blick.zoom, maximalerZoom)
        val versatz = kartenVersatz(
            (groesse.width * .5f - frei.center.x) * massstab / zoom,
            (groesse.height * .5f - frei.center.y) * massstab / zoom,
            blick.azimutGrad,
        )
        val fokus = Position(
            x = blick.fokusX + versatz.x,
            y = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE,
            z = blick.fokusZ + versatz.z,
        )
        // Bei senkrechtem Blick wäre die übliche Y-Achse parallel zur Blickrichtung.
        val oben = kartenVersatz(0f, -1f, blick.azimutGrad)
        return SpielbrettKamera(fokus.copy(y = fokus.y + abstand / zoom), fokus,
            Direction(x = oben.x, z = oben.z), maximalerZoom, massstab, frei.center,
            nutzbarerAnteil = seite.toDouble() / groesse.kurzeSeite())
    }

    val abstand = szenengroesse * 1.15f + AUFLAGEN_HOEHE * 2f
    val maximalerZoom = maximalerSpielbrettZoom(abstand)
    val zoom = min(blick.zoom, maximalerZoom)
    val distanz = abstand / zoom
    val azimut = Math.toRadians(blick.azimutGrad.toDouble())
    val neigung = Math.toRadians(blick.neigungGrad.toDouble())
    val horizontal = distanz * cos(neigung).toFloat()
    val fokus = Position(blick.fokusX, KAMERA_FOKUS_HOEHE, blick.fokusZ)
    val position = Position(
        x = fokus.x + horizontal * sin(azimut).toFloat(),
        y = fokus.y + distanz * sin(neigung).toFloat(),
        z = fokus.z + horizontal * cos(azimut).toFloat(),
    )
    val brennweitePixel = groesse.kurzeSeite() * BRENNWEITE_PRO_SEITE
    return SpielbrettKamera(position, fokus, Direction(y = 1f), maximalerZoom,
        if (groesse.width > 0 && groesse.height > 0) (abstand / brennweitePixel).toFloat() else null)
}

internal class BetrachtungsGesten(
    private val status: BetrachtungsTransformationsStatus,
    private val drehung: KartenDrehung,
    private val beiTippen: (x: Float, y: Float) -> Unit,
) {
    private var letzteMitte = Offset.Zero
    private var letzteAchse = Offset.Zero
    private var ersterZeiger = -1
    private var wurdeBewegt = false

    fun verarbeite(ereignis: MotionEvent, kamera: SpielbrettKamera): Boolean {
        when (ereignis.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                letzteMitte = ereignis.punkt(0)
                wurdeBewegt = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                wurdeBewegt = true
                if (ereignis.pointerCount == 2) {
                    drehung.unterbrechen()
                    merkeFinger(ereignis, 0, 1)
                }
            }
            MotionEvent.ACTION_MOVE -> when (ereignis.pointerCount) {
                1 -> ziehe(ereignis, kamera)
                2 -> zweiFinger(ereignis, kamera)
            }
            MotionEvent.ACTION_POINTER_UP -> when (ereignis.pointerCount) {
                3 -> {
                    val uebrig = (0..2).filter { it != ereignis.actionIndex }
                    merkeFinger(ereignis, uebrig[0], uebrig[1])
                }
                2 -> {
                    drehung.einrasten()
                    letzteMitte = ereignis.punkt(1 - ereignis.actionIndex)
                }
            }
            MotionEvent.ACTION_UP -> {
                ziehe(ereignis, kamera)
                if (!wurdeBewegt) beiTippen(ereignis.x, ereignis.y)
            }
            MotionEvent.ACTION_CANCEL -> if (ereignis.pointerCount >= 2) drehung.einrasten()
        }
        return true
    }

    private fun ziehe(ereignis: MotionEvent, kamera: SpielbrettKamera) {
        val punkt = ereignis.punkt(0)
        val delta = punkt - letzteMitte
        val schwelle = if (ereignis.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) 2f else 12f
        if (!wurdeBewegt && delta.getDistance() < schwelle) return
        wurdeBewegt = true
        letzteMitte = punkt
        if (kamera.kugel != null) {
            status.setze(kamera.kugel.mitBlick(status.transformation).schwenken(delta))
            return
        }
        val massstab = kamera.welteinheitenProPixel(status.zoom) ?: return
        status.verschiebeDurchBildschirmgeste(delta.x, delta.y, massstab)
    }

    private fun merkeFinger(ereignis: MotionEvent, erster: Int, zweiter: Int) {
        ersterZeiger = ereignis.getPointerId(erster)
        letzteMitte = (ereignis.punkt(erster) + ereignis.punkt(zweiter)) / 2f
        letzteAchse = ereignis.punkt(zweiter) - ereignis.punkt(erster)
    }

    private fun zweiFinger(ereignis: MotionEvent, kamera: SpielbrettKamera) {
        val erster = ereignis.findPointerIndex(ersterZeiger)
        if (erster < 0) return
        val vorher = letzteAchse
        val von = letzteMitte
        merkeFinger(ereignis, erster, 1 - erster)
        val alt = vorher.getDistance()
        val neu = letzteAchse.getDistance()
        if (alt < 1f || neu < 1f) return

        val mitte = kamera.kartenMitte
        if (kamera.kugel != null) {
            val aktuell = kamera.kugel.mitBlick(status.transformation)
            status.setze(aktuell.geste(letzteMitte - von,drehwinkel(vorher,letzteAchse)))
            status.zoome(neu / alt, kamera.maximalerZoom)
        } else if (mitte == null) {
            val delta = letzteMitte - von
            status.zoome(neu / alt, kamera.maximalerZoom)
            status.dreheUmFokus(-delta.x * .3f, -delta.y * .24f)
        } else {
            // Der Kartenpunkt zwischen den Fingern bleibt beim Drehen und Zoomen unter ihnen.
            fun versatz(punkt: Offset): BrettPunkt {
                val abstand = (punkt - mitte) * requireNotNull(kamera.welteinheitenProPixel(status.zoom))
                return kartenVersatz(abstand.x, abstand.y, status.azimutGrad)
            }
            val anker = versatz(von)
            status.zoome(neu / alt, kamera.maximalerZoom)
            status.dreheUmFokus(drehwinkel(vorher, letzteAchse), 0f)
            val danach = versatz(letzteMitte)
            status.setzeFokus(status.fokusX + anker.x - danach.x, status.fokusZ + anker.z - danach.z)
        }
    }

    private fun MotionEvent.punkt(index: Int) = Offset(getX(index), getY(index))
}
