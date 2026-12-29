package de.teutonstudio.zentralbank.spielbrett

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Kartenlinie und Fahrzeug folgen denselben Kanten, auch bei einer Umleitung. */
internal fun KantenObjektAuflage.kutschenpunkte(geometrie: SpielbrettGeometrie, plan: Gleisplan): List<BrettPunkt>? {
    if (!istLandfahrt) return null
    return bewegungsRoute.routenEcken(routenStart)?.map { ecke ->
        plan.fahrpunkte[ecke] ?: geometrie.punkt(ecke) ?: return null
    }
}

internal const val LANDSPUR = .14f
internal const val LANDWEG_HALBBREITE = LANDSPUR + .12f
private const val WENDE_MS = 1100
internal const val LAND_MS_PRO_EINHEIT = 680f

/** Kutschen und Lkw mit derselben Ausfahrt auf den Umlauf verteilen.
 * Insbesondere kann eine alte Kutsche dieselbe Strecke wie ihr Nachfolger nutzen. */
internal fun landversatz(kanten: List<KantenObjektAuflage>): Map<String, Float> = buildMap {
    val gruppen = kanten.filter { it.istLandfahrt && it.objektId != null }
        .groupBy { it.routenStart to it.bewegungsRoute.first() }
    for (gruppe in gruppen.values) {
        if (gruppe.size < 2) continue
        gruppe.sortedBy { it.objektId }.forEachIndexed { i, objekt ->
            put(requireNotNull(objekt.objektId), i.toFloat() / gruppe.size)
        }
    }
}

internal class Pendelposition(val abstand: Float, val zurueck: Boolean, val winkel: Float)

/** Gleiche Reisegeschwindigkeit in beiden Richtungen. Die Rampe darf auch auf
 * einer sehr kurzen Fahrt nicht länger sein als die eigentliche Fahrzeit. */
internal class Pendelfahrt(private val laenge: Float, msProEinheit: Float) {
    private val fahrt = (laenge * msProEinheit).toInt().coerceAtLeast(1)
    private val rampe = minOf(400, fahrt)
    val fahrzeit = fahrt + rampe
    val dauerMillis = 2 * (fahrzeit + WENDE_MS)

    fun position(millis: Float): Pendelposition {
        val zeit = millis % dauerMillis
        val zurueck = zeit >= dauerMillis / 2
        val t = if (zurueck) zeit - dauerMillis / 2 else zeit
        val rest = (fahrzeit - t).coerceAtLeast(0f)
        val anteil = when {
            t < rampe -> t*t / (2f * rampe)
            rest < rampe -> fahrt - rest*rest / (2f * rampe)
            else -> t - rampe/2f
        } / fahrt
        val u = ((t-fahrzeit)/WENDE_MS).coerceIn(0f,1f)
        return Pendelposition(laenge * (if (zurueck) 1f-anteil else anteil), zurueck, PI.toFloat()*u*u*(3f-2f*u))
    }
}

/** Die Enden bleiben vor den Gebäuden frei. Auf dem Rückweg fährt das Gespann
 * auf der anderen Seite der Linie. Ein Halbkreis verbindet beide Spuren. */
internal class Kutschenfahrt(val punkte: List<BrettPunkt>) {
    private val weg = Fahrspur(buildList {
        val start = (punkte[1]-punkte.first()).einheit()
        val ziel = (punkte.last()-punkte[punkte.lastIndex-1]).einheit()
        add(Gleispunkt(punkte.first()+start*.94f,start))
        for (i in 1 until punkte.lastIndex) {
            addAll(bezierBogen(punkte[i-1],punkte[i],punkte[i+1],.38f))
        }
        add(Gleispunkt(punkte.last()-ziel*.88f,ziel))
    })
    private val pendel = Pendelfahrt(weg.laenge, LAND_MS_PRO_EINHEIT)
    val fahrzeit get() = pendel.fahrzeit
    val dauerMillis get() = pendel.dauerMillis

    fun position(millis: Float): Gleispunkt {
        val stand = pendel.position(millis)
        val p = weg.punkt(stand.abstand)
        val vor = p.tangente.einheit() * if (stand.zurueck) -1f else 1f
        val winkel = stand.winkel
        val richtung = vor*cos(winkel)-vor.quer()*sin(winkel)
        return Gleispunkt(p.ort+richtung.quer()*LANDSPUR,richtung)
    }
}
