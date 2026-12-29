package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelnetz
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelpunkt
import de.teutonstudio.zentralbank.spielbrett.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Bei einem Küstenumweg kann die direkte Abkürzung quer durch einen Ring laufen.
 * Für jede Feldmitte die seitliche Sperrzone in Höhe der quadratischen Kurve
 * bestimmen. Unter gleich freien Bögen gewinnt der flachste. */
internal fun Uebergang.seebogen(hindernisse: List<BrettPunkt>): Uebergang {
    val d=bis-von
    val laenge=hypot(d.x,d.z)
    if (kanten<=1 || laenge<GRUNDDREIECK_SEITENLAENGE) return this
    val quer=d.quer()*(1f/laenge)
    val abstand=GRUNDDREIECK_SEITENLAENGE*.64f
    val sperren=hindernisse.mapNotNull { p ->
        val v=p-von
        val t=(v.x*d.x+v.z*d.z)/(laenge*laenge)
        // An Austritt und Eintritt berührt der Weg zwangsläufig den Ring.
        if (t<=.04f || t>=.96f) return@mapNotNull null
        val seite=v.x*quer.x+v.z*quer.z
        val faktor=4*t*(1-t)
        (seite-abstand)/faktor..(seite+abstand)/faktor
    }
    val schritt=minOf(laenge/16f,GRUNDDREIECK_SEITENLAENGE*.5f)
    var treffer=sperren.count { 0f in it }
    var hoehe=0f
    for (i in 1..16) {
        if (treffer==0) break
        for (h in floatArrayOf(i*schritt,-i*schritt)) {
            val n=sperren.count { h in it }
            if (n<treffer) {
                hoehe=h
                treffer=n
            }
        }
    }
    return if (hoehe==0f) this else copy(kontrollpunkt=mitte+quer*(2*hoehe))
}

/** Ringe und Außenbetriebe behalten ihre Lage zueinander. Nur unbebaute
 * Zwischenräume entlang einer Fahrt dürfen kleiner werden. */
internal class Reichswege(teile: List<Set<KartenEcke>>, pfade: List<List<KartenEcke>>) {
    private val teil=mutableMapOf<KartenEcke,Int>()
    init { teile.forEachIndexed { i,ecken -> for (e in ecken) teil[e]=i } }
    private data class Luecke(val von: KartenEcke, val bis: KartenEcke, val laenge: Int)
    private val luecken=buildSet {
        for (pfad in pfade) {
            var start=0
            for (i in 1..pfad.lastIndex) {
                val b=pfad[i]
                if (b !in teil) continue
                val a=pfad[start]
                if (a in teil && teil[a]!=teil[b]) {
                    add(if (a<b) Luecke(a,b,i-start) else Luecke(b,a,i-start))
                }
                start=i
            }
        }
    }

    /** Eine einzelne Kante darf auch auf dem Globus nicht auseinandergezogen werden.
     * Längere Übergänge verbinden die Regionen nur für die gemeinsame Anordnung. */
    fun verbinden(inseln: MutableList<MutableSet<KartenEcke>>) {
        fun verbinden(a: KartenEcke, b: KartenEcke) {
            val links=inseln.first { a in it }
            if (b in links) return
            val rechts=inseln.first { b in it }
            links.addAll(rechts)
            inseln.remove(rechts)
        }
        for ((a,b,n) in luecken) if (n==1) verbinden(a,b)
        inseln.forEachIndexed { i,ecken -> for (e in ecken) teil[e]=i }
        for ((a,b,n) in luecken) if (n>1) verbinden(a,b)
    }

    fun regionen(insel: Set<KartenEcke>)=insel.groupBy { teil.getValue(it) }.values

    fun kuerzen(punkte: MutableMap<KartenEcke,BrettPunkt>) {
        val wege=luecken.filter { it.von in punkte }
        // Auch bei Rundfahrten können ganze Meere zwischen den Standorten liegen.
        // Nur Streifen entfernen, die breiter als jede einzelne Feldkante sind.
        if (wege.any { it.laenge>1 }) {
            fun streifen(achse: (BrettPunkt)->Float, richtung: BrettPunkt) {
                var vorher=Float.POSITIVE_INFINITY
                var versatz=0f
                for ((e,p) in punkte.entries.sortedBy { achse(it.value) }) {
                    val ort=achse(p)
                    versatz+=(ort-vorher-2*GRUNDDREIECK_SEITENLAENGE).coerceAtLeast(0f)
                    if (versatz>0f) punkte[e]=p-richtung*versatz
                    vorher=ort
                }
            }
            streifen({ it.x },BrettPunkt(1f,0f))
            streifen({ it.z },BrettPunkt(0f,1f))
        }
        for (weg in wege) {
            if (weg.laenge<=1) continue
            // Hinter dem Schnitt gemeinsam verschieben. Bei einem Rundweg
            // würde das andere Ende mitwandern.
            val seite=mutableSetOf(teil.getValue(weg.bis))
            do {
                val vorher=seite.size
                for (kante in wege) {
                    if (kante==weg) continue
                    val a=teil.getValue(kante.von)
                    val b=teil.getValue(kante.bis)
                    if (a in seite) seite.add(b)
                    if (b in seite) seite.add(a)
                }
            } while (seite.size>vorher)
            if (teil.getValue(weg.von) in seite) continue
            val richtung=punkte.getValue(weg.von)-punkte.getValue(weg.bis)
            val laenge=hypot(richtung.x,richtung.z)
            val abstand=GRUNDDREIECK_SEITENLAENGE*1.35f
            if (laenge<=abstand) continue
            val (beweglich,fest)=punkte.keys.partition { teil.getValue(it) in seite }
            val delta=richtung*((1f-abstand/laenge)/8f)
            // Schrittweise bis an die nächste Region heranschieben. Eine
            // parallele Strecke oder ein anderer Ring darf nie überdeckt werden.
            val grenze=GRUNDDREIECK_SEITENLAENGE*.76f
            for (schritt in 1..8) {
                if (beweglich.any { e ->
                    val p=punkte.getValue(e)+delta
                    fest.any { f ->
                        val q=punkte.getValue(f)
                        val x=q.x-p.x
                        val z=q.z-p.z
                        x*x+z*z<grenze*grenze
                    }
                }) break
                for (e in beweglich) punkte[e]=punkte.getValue(e)+delta
            }
        }
    }
}

/** Die Lage folgt der Richtung und Bogenlänge vom Kartenmittelpunkt aus.
 * Jede Region erhält ihre eigene Tangentialebene, damit auch die Rückseite
 * des Globus weder gespiegelt noch auf eine Linie gestaucht wird. */
internal fun kugelAusschnitt(insel: Set<KartenEcke>, netz: Reichswege?): MutableMap<KartenEcke,BrettPunkt> {
    val radius=Kugelnetz.fuer(insel.first()).radius.toDouble()
    fun normale(ecken: Collection<KartenEcke>): Kugelpunkt {
        val summe=ecken.map(Kugelnetz.Companion::punkt).reduce(Kugelpunkt::plus)
        return if (summe.laenge()<1e-8) Kugelnetz.punkt(ecken.first()) else summe.normiert()
    }
    val n=normale(insel)
    val achse=if (abs(n.y)<.95) Kugelpunkt(0.0,1.0,0.0) else Kugelpunkt(1.0,0.0,0.0)
    val rechts=(achse kreuz n).normiert()
    val unten=rechts kreuz n
    val bild=linkedMapOf<KartenEcke,BrettPunkt>()
    for (region in netz?.regionen(insel) ?: listOf(insel)) {
        val ort=if (region.size==insel.size) n else normale(region)
        val x=ort mal rechts
        val z=ort mal unten
        val sinus=hypot(x,z)
        val cosinus=ort mal n
        val winkel=atan2(sinus,cosinus)
        val dx=if (sinus<1e-8) winkel else winkel*x/sinus
        val dz=if (sinus<1e-8) 0.0 else winkel*z/sinus
        // Die Achsen wie bei der Globuskamera entlang des Großkreises mitführen.
        val ost=if (1+cosinus<1e-8) rechts*(-1.0) else rechts-(n+ort)*(x/(1+cosinus))
        val sued=ost kreuz ort
        for (e in region) {
            val p=Kugelnetz.punkt(e)
            bild[e]=BrettPunkt(((dx+(p mal ost))*radius).toFloat(),((dz+(p mal sued))*radius).toFloat())
        }
    }
    return bild
}
