package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable
import kotlin.math.*

@Serializable
internal enum class RahmenForm(val titel: String) {
    SECHSECK("Sechseck"), RECHTECK("Rechteck"), FREIHAND("Freihand")
}

@Serializable
internal enum class RandLage(val titel: String) {
    INNEN("Innen"), MITTIG("Mittig"), AUSSEN("Außen")
}

@Serializable
internal data class Zeichenpunkt(val x: Float, val y: Float) {
    constructor(p: Offset) : this(p.x, p.y)
    fun pixel() = Offset(x, y)
}

/** Die Zeichenebene bleibt beim Bewegen der Kamera und nach einem Neustart dieselbe. */
@Serializable
internal data class Zeichenebene(
    val breite: Int, val hoehe: Int, val massstab: Float,
    val flach: DraufsichtTransformation, val blick: BetrachtungsTransformation,
) {
    fun projektion(karte: KartenHexagon) = EditorProjektion(karte, this)
}

internal class EditorProjektion(val karte: KartenHexagon, val ebene: Zeichenebene) {
    val format = IntSize(ebene.breite, ebene.hoehe)
    val kamera = if (karte.kugel) Kugelkamera(ebene.blick, format, karte.kugelnetz) else null
    private val raster = if (!karte.kugel) berechneSpielbrettGeometrie(karte.copy(radius = 1)) else null

    fun treffer(p: Offset): DreieckTreffer? = if (kamera != null) {
        kugelTreffer(kamera.auge, kamera.strahl(p), kamera.netz)
    } else requireNotNull(raster).unbegrenzterTreffer(ebene.flach.bildschirmZuBrett(p, format, ebene.massstab))

    /** Bildschirmversatz nach Zoom, Drehung oder Größenwechsel in die Zeichenebene zurückführen. */
    fun umrechnen(pixel: Offset, ziel: EditorProjektion): Offset? {
        if (ebene == ziel.ebene) return pixel
        if (kamera == null) {
            val ort = ebene.flach.bildschirmZuBrett(pixel, format, ebene.massstab)
            return ziel.ebene.flach.brettZuBildschirm(ort, ziel.format, ziel.ebene.massstab)
        }
        val f = treffer(pixel)?.position?.zuKartenFeld() ?: return null
        val d = Kugeldreieck(f)
        val strahl = kamera.strahl(pixel)
        val abstand = ((d.punkte.first() * kamera.radius - kamera.auge) mal d.normale) / (strahl mal d.normale)
        val ort = (kamera.auge + strahl * abstand) * (1.0 / kamera.radius)
        val k = requireNotNull(ziel.kamera)
        if ((d.normale mal (k.auge - d.punkte.first() * k.radius)) <= 0.0) return null
        return k.projektion(ort)
    }

    fun dreieck(f: KartenFeld): List<Offset>? {
        if (kamera == null) return grundDreieck(f.zu3DPosition(), requireNotNull(raster).ursprung)
            .ecken.map { ebene.flach.brettZuBildschirm(it, format, ebene.massstab) }
        val d = Kugeldreieck(f)
        if ((d.normale mal (kamera.auge - d.punkte.first() * kamera.radius)) <= 0.0) return null
        return d.punkte.map { kamera.projektion(it) ?: return null }
    }

    /** Dreiecke an ihren Kanten schneiden statt die Bewegung mit festen Pixelabständen abzutasten. */
    fun strich(a: Offset, b: Offset): List<DreieckTreffer> {
        val erster = treffer(a) ?: return emptyList()
        if (a == b) return listOf(erster)
        val wartend = ArrayDeque<KartenFeld>()
        wartend.add(erster.position.zuKartenFeld())
        val besucht = hashSetOf<KartenFeld>()
        val getroffen = mutableListOf<Pair<Float, DreieckTreffer>>()
        while (wartend.isNotEmpty()) {
            val f = wartend.removeFirst()
            if (!besucht.add(f)) continue
            val e = dreieck(f) ?: continue
            val schnitt = schnittIntervall(a, b, e) ?: continue
            val mitte = a + (b - a) * ((schnitt.first + schnitt.second) / 2)
            val index = e.indices.minBy { (mitte - e[it]).getDistanceSquared() }
            getroffen.add(schnitt.first to DreieckTreffer(f.zu3DPosition(), index))
            f.kanten().forEach { k -> angrenzendeFelder(k).forEach { if (it !in besucht) wartend.add(it) } }
        }
        return getroffen.sortedBy { it.first }.map { it.second }
    }
}

private infix fun Offset.kreuz2(p: Offset) = x * p.y - y * p.x

private fun schnittIntervall(a: Offset, b: Offset, e: List<Offset>): Pair<Float, Float>? {
    var von = 0f
    var bis = 1f
    val seite = sign((e[1] - e[0]) kreuz2 (e[2] - e[0]))
    if (seite == 0f) return null
    for (i in 0..2) {
        val k = e[(i + 1) % 3] - e[i]
        val da = seite * (k kreuz2 (a - e[i]))
        val db = seite * (k kreuz2 (b - e[i]))
        if (da < 0 && db < 0) return null
        if (da < 0) von = max(von, da / (da - db))
        if (db < 0) bis = min(bis, da / (da - db))
        if (von > bis + 1e-6f) return null
    }
    return von to bis
}

@Serializable
internal data class RahmenUmriss(
    val form: RahmenForm,
    val ebene: Zeichenebene,
    val punkte: List<Zeichenpunkt>,
    val faktor: Float = 1f,
    val dx: Float = 0f,
    val dy: Float = 0f,
) {
    fun kontur(): List<Offset> {
        val a = punkte.first().pixel()
        val b = punkte.last().pixel()
        val polygon = when (form) {
            RahmenForm.FREIHAND -> punkte.map { it.pixel() }
            RahmenForm.RECHTECK -> listOf(a, Offset(b.x, a.y), b, Offset(a.x, b.y))
            RahmenForm.SECHSECK -> List(6) { i ->
                val winkel = i * PI / 3
                a + Offset(cos(winkel).toFloat(), sin(winkel).toFloat()) * (b - a).getDistance()
            }
        }
        val zentrum = polygon.reduce(Offset::plus) / polygon.size.toFloat()
        return polygon.map { zentrum + (it - zentrum) * faktor + Offset(dx, dy) }
    }

    fun felder(karte: KartenHexagon): Set<KartenFeld> {
        val p = ebene.projektion(karte)
        val poly = kontur()
        require(poly.size >= 3 && poly.distinct().size >= 3) { "Ziehe eine größere Fläche auf." }
        require(poly.all { p.treffer(it) != null }) { "Der Rahmen reicht über den Horizont. Verkleinere oder verschiebe ihn." }
        // Der Rand liefert Startfelder auch für getrennte Teile einer Freihandfigur.
        val auswahl = linkedSetOf<KartenFeld>()
        for (i in poly.indices) {
            p.strich(poly[i], poly[(i + 1) % poly.size]).forEach { auswahl += it.position.zuKartenFeld() }
        }
        val offen = ArrayDeque(auswahl)
        val gesehen = auswahl.toMutableSet()
        while (offen.isNotEmpty()) {
            val f = offen.removeFirst()
            for (nachbar in f.nachbarn()) {
                if (!gesehen.add(nachbar)) continue
                val e = p.dreieck(nachbar) ?: continue
                val m = (e[0] + e[1] + e[2]) / 3f
                if (poly.umschliesst(m)) {
                    auswahl.add(nachbar)
                    offen.add(nachbar)
                }
            }
        }
        return auswahl
    }
}

private fun List<Offset>.umschliesst(p: Offset): Boolean {
    var innen = false
    var a = last()
    for (b in this) {
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) innen = !innen
        a = b
    }
    return innen
}

private fun KartenFeld.nachbarn() = kanten().flatMap { angrenzendeFelder(it) }.filter { it != this }

internal data class RahmenGebiet(val rand: Set<KartenFeld>, val innen: Set<KartenFeld>)

internal fun rahmenGebiet(felder: Set<KartenFeld>, dicke: Int, lage: RandLage): RahmenGebiet {
    require(dicke >= 0)
    val innenDicke = when (lage) {
        RandLage.INNEN -> dicke
        RandLage.MITTIG -> (dicke + 1) / 2
        RandLage.AUSSEN -> 0
    }
    if (dicke == 0) return RahmenGebiet(emptySet(), felder)
    // An einer geraden Gitterkante berührt jedes zweite Dreieck die Linie nur an
    // der Spitze. Die vollständige Reihe umfasst daher auch diese Dreiecke.
    val grenze = felder.flatMapTo(hashSetOf()) { it.ecken() }
    grenze.removeAll { e -> angrenzendeFelder(e).all { it in felder } }
    val innen = felder.toMutableSet()
    val gesamt = felder.toMutableSet()
    fun erweitern(anzahl: Int, aufnehmen: (KartenFeld) -> Boolean) {
        var front: Set<KartenEcke> = grenze
        repeat(anzahl) {
            if (front.isEmpty()) return
            val weiter = hashSetOf<KartenEcke>()
            for (e in front) for (f in angrenzendeFelder(e)) {
                if (aufnehmen(f)) weiter.addAll(f.ecken())
            }
            weiter.removeAll(front)
            front = weiter
        }
    }
    erweitern(innenDicke, innen::remove)
    erweitern(dicke - innenDicke, gesamt::add)
    return RahmenGebiet(gesamt - innen, innen)
}
