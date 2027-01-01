package de.teutonstudio.zentralbank.spielui

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.util.lerp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import kotlin.math.hypot
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun Fahrtziel.kartenziel(): KartenOrt? = ecke?.let { KartenOrt.Ecke(it) } ?: feld?.let { KartenOrt.Feld(it) }

/** Vertrags-, Truppen- und Gebäudenummern bezeichnen unterschiedliche Ziele. */
internal fun Auftrag.kartenziel(k: Kapitelstand): KartenOrt? {
    fun ort(n: Int) = (k.fahrtziel(n) ?: k.bauverlauf?.anfang?.fahrtziel(n))?.kartenziel()
    if (fahrzeug==Fahrzeug.KRIEGSSCHIFF && ecke!=null) {
        val von = if (vorgang==MARSCH) via.lastOrNull() ?: seestart else (ort(id) as? KartenOrt.Ecke)?.position
        if (von!=null && von!=ecke) return KartenOrt.Kante(KartenKante.zwischen(von,requireNotNull(ecke)))
    }
    return when (vorgang) {
        BAU, UMZUG, EINHEIT, MARSCH -> feld?.let { KartenOrt.Feld(it) } ?: ecke?.let { KartenOrt.Ecke(it) }
            ?: if (vorgang==MARSCH) null else ort(id)
        ABRISS -> schienenpfad?.let { KartenOrt.Ecke(it.ziel) } ?: ort(id)
        SCHIENEN -> ecke?.let { KartenOrt.Ecke(it) } ?: ort(ziel) ?: ort(id)
        ANSCHLUSS, VERBINDEN, SEGELFAHRT_BEENDEN, KUTSCHENFAHRT_BEENDEN, UMLAGERN -> ort(ziel) ?: ort(id)
        BRAND_LEGEN, EROBERN, PLUENDERN, BELAGERN, ZERSTOEREN -> ort(ziel)
        AUSBAU, BESTAETIGEN, RENOVIEREN, REPARIEREN, STEGTAUSCH, IMPORT, EXPORT,
        EINLAGERN, AUSLAGERN, FREIGEBEN, VERKAUFEN -> ort(id)
        ANLEIHE -> if (bestaetigt) ort(id) else null
        else -> null
    }
}

internal fun KartenOrt.nahblick(hexagon: KartenHexagon, blick: BetrachtungsTransformation): BetrachtungsTransformation {
    if (hexagon.kugel) return kugelMitte().kugelBlick(blick, maxOf(hexagon.kugelnetz.seite/2f, blick.zoom))
    val punkt = brettPunkt(hexagon.zentrum)
    return blick.copy(fokusX=punkt.x,fokusZ=punkt.z,zoom=maxOf(blick.zoom,hexagon.radius/3f,1f))
}

@Composable
internal fun rememberPlankamera(kamera: BetrachtungsTransformationsStatus, hexagon: KartenHexagon, zug: Long): (KartenOrt)->Unit {
    val scope = rememberCoroutineScope()
    var fahrt by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(kamera,zug,hexagon) { onDispose { fahrt?.cancel() } }
    return remember(kamera,hexagon,scope) {
        { ort ->
            fahrt?.cancel()
            fahrt=scope.launch { kamera.fahreZu(ort.nahblick(hexagon,kamera.transformation)) }
        }
    }
}

private suspend fun BetrachtungsTransformationsStatus.fahreZu(ziel: BetrachtungsTransformation): Unit = kamerafahrt.mutate {
    val start = transformation
    if (start==ziel) return@mutate
    var letzterBlick = start
    AnimationState(0f).animateTo(1f,tween(450)) {
        // Schwenken, Zoomen oder Drehen von Hand übernimmt sofort die Kamera.
        if (transformation!=letzterBlick) {
            cancelAnimation()
            return@animateTo
        }
        setze(start.copy(fokusX=lerp(start.fokusX,ziel.fokusX,value),
            fokusZ=lerp(start.fokusZ,ziel.fokusZ,value),zoom=lerp(start.zoom,ziel.zoom,value)))
        letzterBlick = transformation
    }
}

/** Standorte und Betriebe des Spielers, auch wenn sie in getrennten Siedlungen liegen. */
internal fun Kapitelstand.reichsblick(
    spieler: SpielerId, hexagon: KartenHexagon, blick: BetrachtungsTransformation,
): BetrachtungsTransformation? {
    if (hexagon.kugel) {
        val orte = von(spieler).mapNotNull { it.kartenziel()?.kugelMitte() }
        val summe = orte.reduceOrNull(Kugelpunkt::plus) ?: return null
        val mitte = if (summe.laenge() < 1e-6) orte.first() else summe.normiert()
        val radius = orte.maxOf { (it - mitte).laenge() }
        return mitte.kugelBlick(blick, (0.50 / maxOf(1.0 / hexagon.kugelnetz.seite, radius)).coerceAtLeast(1.0).toFloat())
    }
    val punkte = von(spieler).mapNotNull { it.kartenziel()?.brettPunkt(hexagon.zentrum) }
    if (punkte.isEmpty()) return null
    val x = (punkte.minOf { it.x } + punkte.maxOf { it.x }) / 2f
    val z = (punkte.minOf { it.z } + punkte.maxOf { it.z }) / 2f
    // Mindestens vier Feldseiten um die Mitte. Bei großen Reichen Platz für den Rand lassen.
    val radius = punkte.maxOf { hypot(it.x-x,it.z-z) } / GRUNDDREIECK_SEITENLAENGE
    val zoom = hexagon.radius / maxOf(4f,1.4f * (radius + 1f))
    return blick.copy(fokusX=x,fokusZ=z,zoom=zoom.coerceAtLeast(1f))
}

@Composable
internal fun KameraZumReich(kamera: BetrachtungsTransformationsStatus, z: SpielZustand, spieler: SpielerId? = z.aktiverSpieler) {
    if (spieler == null) return
    val zug = z.zugStatus?.zugId ?: return
    if (z.ergebnis!=null) return

    // Beim Ansichtswechsel hat der übernommene Ausschnitt Vorrang vor dem Reichsblick.
    var letzterZug by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(kamera,zug,spieler) {
        val vorher = letzterZug
        if (vorher==zug) return@LaunchedEffect
        val start = kamera.transformation
        val ziel = z.kapitel?.reichsblick(spieler,requireNotNull(z.karte).hexagon,start) ?: return@LaunchedEffect
        letzterZug=zug
        if (vorher==null || start==ziel) kamera.setze(ziel)
        else kamera.fahreZu(ziel)
    }
}
