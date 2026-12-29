package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlin.math.*

internal class EditorBlick(
    val flach: KartenDraufsichtStatus,
    val kugel: BetrachtungsTransformationsStatus,
    val massstab: Float,
) {
    fun ebene(size: IntSize) = Zeichenebene(size.width, size.height, massstab, flach.transformation, kugel.transformation)

    fun bewegen(karte: KartenHexagon, size: IntSize, mitte: Offset, pan: Offset, zoom: Float, drehen: Float) {
        if (karte.kugel) {
            val kamera = Kugelkamera(kugel.transformation, size, karte.kugelnetz)
            val neu = kamera.geste(pan,drehen)
            kugel.setze(neu.copy(
                zoom = (neu.zoom * zoom).coerceIn(.35f, kamera.maxZoom),
            ))
        } else flach.verarbeiteGeste(mitte, pan, zoom, size, massstab)
    }
}

@Composable
internal fun editorBlick(flach: KartenDraufsichtStatus, kugel: BetrachtungsTransformationsStatus): EditorBlick {
    val massstab = with(LocalDensity.current) { DREIECK_HOEHE_AUF_BILDSCHIRM.toPx() / GRUNDDREIECK_HOEHE }
    return remember(flach, kugel, massstab) { EditorBlick(flach, kugel, massstab) }
}

internal fun DrawScope.feldZeichnen(
    e: List<Offset>, farbe: Color, stil: DrawStyle = Fill,
) {
    if (e.all { it.x < 0 } || e.all { it.y < 0 } || e.all { it.x > size.width } || e.all { it.y > size.height }) return
    val pfad = Path()
    pfad.moveTo(e[0].x, e[0].y)
    pfad.lineTo(e[1].x, e[1].y)
    pfad.lineTo(e[2].x, e[2].y)
    pfad.close()
    drawPath(pfad, farbe, style = stil)
}

private fun DrawScope.rahmenZeichnen(p: EditorProjektion, v: RahmenErgebnis, r: Rahmen) {
    fun zeichnen(f: KartenFeld, rand: Boolean) {
        val e = p.dreieck(f) ?: return
        val farbe = DraufsichtGelaendeFarben[v.karte.landNachPosition[f]] ?: Color(0xff126598)
        val aktiv = (if (rand) r.rand else r.innen).art != Fuellung.LASSEN
        if (aktiv) feldZeichnen(e, farbe.copy(alpha = .94f))
        feldZeichnen(e, if (rand) Color(0xffffdc54) else Color(0x99a3f2ff), Stroke(if (rand) 2f else 1f))
        if (aktiv) v.karte.vorkommenAn(f)?.let {
            drawCircle(VorkommensDarstellung.getValue(it), 4f, e.reduce(Offset::plus) / 3f)
        }
    }
    v.gebiet.innen.forEach { zeichnen(it, false) }
    v.gebiet.rand.forEach { zeichnen(it, true) }
    v.grenzteiche.forEachIndexed { index, t ->
        val farbe = if (t.mittelpunkt in r.entfernen) Color(0xffff5555) else Color(0xff47ffce)
        val ecken = t.positionen.mapNotNull { p.dreieck(it) }
        ecken.forEach { feldZeichnen(it, farbe.copy(alpha = .65f)) }
        val punkte = ecken.flatten()
        if (punkte.isNotEmpty()) {
            val m = punkte.reduce(Offset::plus) / punkte.size.toFloat()
            val schrift = android.graphics.Paint().apply {
                textSize = 14f * density
                textAlign = android.graphics.Paint.Align.CENTER
                color = android.graphics.Color.BLACK
            }
            drawCircle(farbe, 12f * density, m)
            drawContext.canvas.nativeCanvas.drawText((index + 1).toString(), m.x, m.y + 5f * density, schrift)
        }
    }
}

@Composable
internal fun ZeichenFlaeche(
    form: KartenHexagon, blick: EditorBlick, modus: EditorModus, werkzeug: KartenWerkzeug,
    rahmen: Rahmen, vorschau: RahmenErgebnis?, beiRahmen: (Rahmen) -> Unit,
    beiPunkten: (List<Malpunkt>, Boolean) -> Unit, beiStrich: (List<Malpunkt>) -> Unit,
) {
    val aktuell by rememberUpdatedState(rahmen)
    val setzen by rememberUpdatedState(beiRahmen)
    val sichern by rememberUpdatedState(beiPunkten)
    val abschliessen by rememberUpdatedState(beiStrich)
    val spur = remember { mutableStateListOf<Offset>() }
    val felder = remember { mutableStateMapOf<KartenFeld, Malpunkt>() }
    Canvas(Modifier.fillMaxSize().semantics {
        contentDescription = if (modus == EditorModus.MALEN) "Malfläche" else "Rahmen zeichnen"
    }.pointerInput(modus, werkzeug, blick, form) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val start = down.position
            val ebene = blick.ebene(size)
            val p = ebene.projektion(form)
            val vorher = aktuell
            val auswahl = vorher.umriss
            val ursprung = auswahl?.ebene?.projektion(form)
            val anker = ursprung?.let { p.umrechnen(start, it) }
            var navigation = false
            var gezogen = false
            var letzte = start
            // Bei einem beginnenden Pinch bleibt der erste Finger ohne Farbspur.
            val anlauf = mutableListOf<Offset>()
            val punkte = linkedMapOf<KartenFeld, Malpunkt>()
            fun male(ziel: Offset) {
                val neu = mutableListOf<Malpunkt>()
                for (treffer in p.strich(letzte, ziel)) {
                    val punkt = Malpunkt(treffer)
                    if (punkte.putIfAbsent(punkt.feld, punkt) == null) neu += punkt
                }
                if (neu.isNotEmpty()) {
                    sichern(neu, punkte.size == neu.size)
                    neu.forEach { felder[it.feld] = it }
                }
            }
            fun umriss(delta: Offset): RahmenUmriss {
                if (auswahl != null) {
                    val versatz = if (anker == null) delta
                        else p.umrechnen(start + delta, ursprung)?.minus(anker) ?: delta
                    return auswahl.copy(dx = auswahl.dx + versatz.x, dy = auswahl.dy + versatz.y)
                }
                val linie = if (vorher.form == RahmenForm.FREIHAND) spur.toList() else listOf(start, start + delta)
                return RahmenUmriss(vorher.form, ebene, linie.map(::Zeichenpunkt))
            }
            try {
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1) navigation = true
                    if (navigation) {
                        if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                            blick.bewegen(form, size, event.calculateCentroid(false), event.calculatePan(),
                                event.calculateZoom(), event.calculateRotation())
                        }
                    } else {
                        val change = event.changes.first()
                        val ziel = change.position
                        if (!gezogen && (ziel - start).getDistance() >= viewConfiguration.touchSlop) {
                            gezogen = true
                            spur.add(start)
                        }
                        if (!gezogen && change.pressed) anlauf.add(ziel)
                        if (gezogen || !change.pressed) {
                            if (modus == EditorModus.MALEN) {
                                for (punkt in anlauf) {
                                    male(punkt)
                                    letzte = punkt
                                }
                                anlauf.clear()
                                male(ziel)
                            } else if (gezogen) {
                                if (vorher.form == RahmenForm.FREIHAND && auswahl == null) {
                                    for (punkt in anlauf) if ((punkt - spur.last()).getDistance() > 2f) spur.add(punkt)
                                    anlauf.clear()
                                    if ((ziel - spur.last()).getDistance() > 2f) spur.add(ziel)
                                } else {
                                    val u = umriss(ziel - start)
                                    spur.clear()
                                    val kontur = u.kontur()
                                    if (ursprung == null || ursprung.ebene == ebene) spur.addAll(kontur)
                                    else spur.addAll(kontur.mapNotNull { ursprung.umrechnen(it, p) })
                                }
                            }
                            letzte = ziel
                        }
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                if (!navigation && modus == EditorModus.RAHMEN && gezogen) {
                    setzen(vorher.copy(umriss = umriss(letzte - start), entfernen = emptySet()))
                }
            } finally {
                if (punkte.isNotEmpty()) abschliessen(punkte.values.toList())
                spur.clear()
                felder.clear()
            }
        }
    }) {
        val p = blick.ebene(IntSize(size.width.toInt(), size.height.toInt())).projektion(form)
        if (modus == EditorModus.MALEN) {
            val farbe = DraufsichtGelaendeFarben[werkzeug.gelaendeOderNull()]
                ?: VorkommensDarstellung[werkzeug.vorkommenOderNull()]
                ?: if (werkzeug == KartenWerkzeug.WASSER) Color(0xff175993) else Color.Yellow
            felder.keys.forEach { f -> p.dreieck(f)?.let { feldZeichnen(it, farbe) } }
        } else {
            if (vorschau != null) rahmenZeichnen(p, vorschau, rahmen)
            if (spur.size > 1) {
                for (i in spur.indices) drawLine(Color.Yellow, spur[i], spur[(i + 1) % spur.size], 3f)
            }
        }
    }
}
