package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlin.math.*

private const val START_BREITE = 22.0
private const val START_LAENGE = 12.0

// 0 bleibt ausgeblendeten Abschnitten vorbehalten. Positive Stufen laden
// Küste und Vegetation, die Übersicht nur die Silhouetten der Wälder und Berge.
internal const val KUGEL_UEBERSICHT = -1

internal operator fun Kugelpunkt.times(f: Double) = Kugelpunkt(x*f,y*f,z*f)
internal operator fun Kugelpunkt.minus(p: Kugelpunkt) = Kugelpunkt(x-p.x,y-p.y,z-p.z)
internal infix fun Kugelpunkt.mal(p: Kugelpunkt) = x*p.x + y*p.y + z*p.z
internal infix fun Kugelpunkt.kreuz(p: Kugelpunkt) = Kugelpunkt(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x)
internal fun Kugelpunkt.laenge() = sqrt(this mal this)
internal fun KartenOrt.kugelEcken() = when (this) {
    is KartenOrt.Feld -> position.ecken()
    is KartenOrt.Kante -> listOf(position.anfang,position.ende)
    is KartenOrt.Ecke -> listOf(position)
}.map(Kugelnetz.Companion::punkt)

internal fun KartenOrt.kugelMitte() = kugelEcken().reduce(Kugelpunkt::plus).normiert()

internal fun Kugelpunkt.kugelBlick(blick: BetrachtungsTransformation, zoom: Float): BetrachtungsTransformation {
    val lon = Math.toDegrees(atan2(x,z)) - START_LAENGE
    val lat = Math.toDegrees(asin(y.coerceIn(-1.0,1.0))) - START_BREITE
    // Der kurze Weg bleibt auch bei einer Kamerafahrt über die Datumsgrenze erhalten.
    val delta = Math.IEEEremainder(lon - blick.fokusX, 360.0)
    return blick.copy(fokusX = blick.fokusX + delta.toFloat(), fokusZ = lat.toFloat(), zoom = zoom)
}

/** Längen- und Breitengrad ersetzen den ebenen Fokus. Bei Nahsicht neigt sich die
 * Kamera um die lokale Tangente, der gewählte Bauplatz bleibt in der Bildmitte. */
internal class Kugelkamera(val blick: BetrachtungsTransformation, private val groesse: IntSize, val netz: Kugelnetz) {
    // Zwischen zwei Frames können mehrere Touch-Ereignisse eintreffen.
    fun mitBlick(neu: BetrachtungsTransformation) = if (neu==blick) this else Kugelkamera(neu,groesse,netz)
    val radius = netz.radius.toDouble()
    private val lon = Math.toRadians(START_LAENGE + blick.fokusX)
    private val lat = Math.toRadians(START_BREITE + blick.fokusZ)
    private val azimut = Math.toRadians(blick.azimutGrad.toDouble())
    val normal = Kugelpunkt(sin(lon)*cos(lat),sin(lat),cos(lon)*cos(lat))
    private val ost = Kugelpunkt(cos(lon),0.0,-sin(lon))
    private val nord = normal kreuz ost
    private val rechts = ost*cos(azimut) - nord*sin(azimut)
    private val oben = normal kreuz rechts
    private val mitte = Offset(groesse.width*.5f,groesse.height*.5f)
    private val brennweite = groesse.kurzeSeite() * BRENNWEITE_PRO_SEITE
    // Der Globus füllt bei Zoom 1 stets 89 % der kurzen Seite.
    private val hoehe = radius * (hypot(1.0, BRENNWEITE_PRO_SEITE / .445) - 1.0)
    val maxZoom = (hoehe/4.5).toFloat()
    private val zoom = blick.zoom.coerceAtMost(maxZoom)
    private val abstand = hoehe / zoom
    private val winkel = Math.toRadians((90.0-blick.neigungGrad).coerceAtMost(70.0)) *
        ((zoom-1.0)/5.0).coerceIn(0.0,1.0)
    private val achse = normal*cos(winkel) - oben*sin(winkel)
    val auf = oben*cos(winkel) + normal*sin(winkel)
    val fokus = normal*radius
    val auge = fokus + achse*abstand

    // Die Nahgrenze mitführen, damit die Tiefe bei großer Entfernung nicht
    // auf den Hintergrund gerundet wird. Reserve für Modelle und schräge Sicht.
    private val augenabstand = auge.laenge()
    val nah = max(.01, (augenabstand - radius)*.1).toFloat()
    val fern = (augenabstand + 2*radius).toFloat()

    // Sichtkegel mit Reserve für die Ausdehnung eines Abschnitts und hohe Gipfel.
    fun detailstufe(gebiet: Kugelausschnitt, bisher: Int = 0): Int {
        val radiusMitReserve = gebiet.reichweite + 2.0
        val rand = radiusMitReserve + if (bisher != 0) 3.0 else 0.0
        val zentrum = gebiet.mitte
        if ((zentrum mal auge) + rand * augenabstand / radius < radius) return 0
        // Keine temporären Kugelpunkte für jeden Abschnitt einer Kamerabewegung.
        val x = zentrum.x * radius - auge.x
        val y = zentrum.y * radius - auge.y
        val z = zentrum.z * radius - auge.z
        fun skalar(richtung: Kugelpunkt) = x*richtung.x + y*richtung.y + z*richtung.z
        val tiefe = -skalar(achse)
        if (tiefe < -rand ||
            abs(skalar(rechts)) > rand + (tiefe + rand) * mitte.x / brennweite ||
            abs(skalar(auf)) > rand + (tiefe + rand) * mitte.y / brennweite) return 0
        val entfernung = sqrt(x*x + y*y + z*z) - radiusMitReserve
        return when {
            entfernung < 36 || bisher==2 && entfernung < 43 -> 2
            entfernung < 125 || bisher>0 && entfernung < 138 -> 1
            else -> KUGEL_UEBERSICHT
        }
    }

    fun sichtbar(p: Kugelpunkt) = (p mal auge) > radius
    fun pixel(p: Kugelpunkt): Offset? {
        if (!sichtbar(p)) return null
        return projektion(p)
    }

    /** Der Außenrand liegt am Fuß der Abschrägung, Wasser auf dem Meeresspiegel. */
    fun randpixel(p: Kugelpunkt, wasser: Boolean): Offset? {
        if (!sichtbar(p)) return null
        return projektion(p,if (wasser) KUGEL_WASSER else -GELAENDE_BEVEL_HOEHE)
    }

    internal fun projektion(p: Kugelpunkt, hoehe: Float = 0f): Offset? {
        val v = p*(radius+hoehe) - auge
        val tiefe = -(v mal achse)
        if (tiefe <= 0.0) return null
        return mitte + Offset(((v mal rechts)*brennweite/tiefe).toFloat(), (-(v mal auf)*brennweite/tiefe).toFloat())
    }

    fun strahl(pixel: Offset): Kugelpunkt {
        val delta = pixel - mitte
        return (rechts*(delta.x/brennweite) - auf*(delta.y/brennweite) - achse).normiert()
    }

    /** Die Finger drehen den Globus. Das Kameraazimut läuft entgegengesetzt. */
    fun geste(delta: Offset, drehung: Float): BetrachtungsTransformation {
        val neu=schwenken(delta)
        return neu.copy(azimutGrad=neu.azimutGrad-drehung)
    }

    fun schwenken(delta: Offset): BetrachtungsTransformation {
        val weg = abstand / (brennweite*radius)
        val neu = (normal - rechts*(delta.x*weg) + oben*(delta.y*weg/cos(winkel))).normiert()
        val ziel = neu.kugelBlick(blick, blick.zoom)
        // Die Tangente entlang des Großkreises mitführen, auch beim Überqueren eines Pols.
        val ostNeu = Math.toRadians(START_LAENGE + ziel.fokusX).let { Kugelpunkt(cos(it),0.0,-sin(it)) }
        val mitgefuehrt = rechts - (normal + neu)*((rechts mal neu)/(1.0 + (normal mal neu)))
        val winkelNeu = atan2(-(mitgefuehrt mal (neu kreuz ostNeu)), mitgefuehrt mal ostNeu)
        return ziel.copy(azimutGrad = Math.toDegrees(winkelNeu).toFloat())
    }
}

internal class Kugeldreieck(val feld: KartenFeld) {
    val punkte = feld.ecken().map(Kugelnetz.Companion::punkt)
    val mitte = punkte.reduce(Kugelpunkt::plus).normiert()
    val normale = ((punkte[1]-punkte[0]) kreuz (punkte[2]-punkte[0])).normiert()

    fun treffer(p: Kugelpunkt): DreieckTreffer {
        val radius = Kugelnetz.fuer(feld).radius.toDouble()
        val e = punkte.indices.minBy { (punkte[it]-p).laenge() }
        fun distanz(i: Int): Double {
            val a = punkte[i]
            val ab = punkte[(i+1)%3] - a
            val t = (((p-a) mal ab)/(ab mal ab)).coerceIn(0.0,1.0)
            return (p-a-ab*t).laenge() * radius
        }
        val k = punkte.indices.minBy(::distanz)
        return DreieckTreffer(feld.zu3DPosition(), e, k,
            ((punkte[e]-p).laenge()*radius).toFloat(), distanz(k).toFloat())
    }
}

/** Das Kugelnetz speichert die vier Kinder jeder Fläche hintereinander.
 * Jeweils die erste Ecke der ersten drei Kinder ist eine Ecke des Eltern-Dreiecks.
 * Eine Hüllkugel um diese drei Richtungen enthält auch die normierten Mittelpunkte.
 * Dadurch braucht ein Tipp weder ein zweites vollständiges Netz noch einen linearen Scan. */
internal fun kugelTreffer(auge: Kugelpunkt, richtung: Kugelpunkt, netz: Kugelnetz, hoehe: Float = 0f): DreieckTreffer? {
    val radius = netz.radius.toDouble()+hoehe
    val start = auge * (1.0 / radius)
    fun ecke(i: Int) = Kugelnetz.punkt(netz.felder[i].ecken().first())

    fun suche(von: Int, anzahl: Int): DreieckTreffer? {
        if (anzahl > 4) {
            val teil = anzahl / 4
            val a = ecke(von)
            val b = ecke(von + teil)
            val c = ecke(von + 2*teil)
            val mitte = (a+b+c).normiert()
            val radius2 = 2.0 * (1.0 - minOf(mitte mal a, mitte mal b, mitte mal c))
            val v = mitte - start
            val lot = v - richtung*(v mal richtung)
            if ((lot mal lot) > radius2 + 1e-9) return null
            for (i in 0..3) suche(von + i*teil, teil)?.let { return it }
            return null
        }
        // Exakter Strahltest auf den sichtbaren Facetten der letzten Stufe.
        for (i in von until von + anzahl) {
            val f = Kugeldreieck(netz.felder[i])
            val d = f.normale mal richtung
            if (d >= -1e-9) continue
            val (a,b,c) = f.punkte
            val t = ((a-start) mal f.normale)/d
            if (t <= 0) continue
            val p = start + richtung*t
            if (((b-a) kreuz (p-a)) mal f.normale < -1e-9) continue
            if (((c-b) kreuz (p-b)) mal f.normale < -1e-9) continue
            if (((a-c) kreuz (p-c)) mal f.normale < -1e-9) continue
            return f.treffer(p)
        }
        return null
    }
    val proFlaeche = netz.proFlaeche
    for (von in netz.felder.indices step proFlaeche) {
        suche(von, proFlaeche)?.let { return it }
    }
    return null
}

/** Beim schrägen Blick unterscheiden sich Feldrand, Deck und Meeresspiegel
 * merklich. Die erste sichtbare Landkante liegt vor dem Meer. */
internal fun Kugelboden.treffer(auge: Kugelpunkt, richtung: Kugelpunkt): DreieckTreffer? {
    val rand=kugelTreffer(auge,richtung,netz,-GELAENDE_BEVEL_HOEHE) ?: return null
    if (rand.position.zuKartenFeld() in land) return rand
    val meer=kugelTreffer(auge,richtung,netz,KUGEL_WASSER) ?: return null
    return if (meer.position.zuKartenFeld() in land) rand else meer
}
