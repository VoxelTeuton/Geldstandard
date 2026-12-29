package de.teutonstudio.zentralbank.spielui

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.Bau
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

/** Kurze Wege mit dem Gelände auf beiden Seiten zeigen. Entfernte Orte
 * behalten die getrennten Ausschnitte mit Entfernungsangabe. */
internal fun Spielkarte.wegfelder(pfad: List<KartenEcke>): Set<KartenFeld> {
    if (pfad.lastIndex !in 1..12) return emptySet()
    return pfad.zipWithNext().flatMapTo(linkedSetOf()) { (a,b) ->
        angrenzendeFelder(KartenKante.zwischen(a,b)).filter(::enthaeltFeld)
    }
}

internal data class Uebergang(
    val von: BrettPunkt, val bis: BrettPunkt, val kanten: Int, val kontrollpunkt: BrettPunkt?=null,
) {
    val mitte get() = punkt(.5f)
    fun punkt(t: Float): BrettPunkt {
        val p=kontrollpunkt ?: return von*(1-t)+bis*t
        return von*((1-t)*(1-t))+p*(2*t*(1-t))+bis*(t*t)
    }
}

private operator fun KartenEcke.plus(e: KartenEcke) = KartenEcke(x+e.x,y+e.y)
private operator fun KartenEcke.minus(e: KartenEcke) = KartenEcke(x-e.x,y-e.y)

// Eine der sechs Seiten des Dreiecksrasters als Trennlinie wählen. Die Drehung
// dient nur der Berechnung. Die Landschaften selbst werden ausschließlich verschoben.
private fun KartenEcke.drehen(schritte: Int): KartenEcke {
    var p=this
    repeat(schritte) { p=KartenEcke((p.x-3*p.y/2)/2,p.x+p.y/2) }
    return p
}

private data class Schnitt(
    val verschiebung: KartenEcke, val von: KartenEcke, val bis: KartenEcke,
    val reihe: Set<KartenFeld>, val abstand: Int, val umweg: Long,
)

private fun schnitt(a: Set<KartenEcke>, b: Set<KartenEcke>, austritt: KartenEcke?, eintritt: KartenEcke?): Schnitt {
    return (0..5).map { d ->
        val links=a.map { it.drehen(d) }
        val rechts=b.map { it.drehen(d) }
        val oben=links.maxOf { it.y }
        val unten=rechts.minOf { it.y }
        val randA=links.filter { it.y==oben }
        val randB=rechts.filter { it.y==unten }
        fun anker(rand: List<KartenEcke>, ziel: KartenEcke?) = if (ziel!=null)
            rand.minBy { it.gitterAbstand(ziel.drehen(d)) }
        else rand.minBy { abs(it.x-rand.map { p -> p.x }.average()) }
        val von=anker(randA,austritt)
        val nach=anker(randB,eintritt)
        val bis=KartenEcke(von.x+if (nach.x>=von.x) 1 else -1,oben+2)
        val delta=bis-nach
        val rand=randA+randB.map { it+delta }
        val x=rand.minOf { it.x }..rand.maxOf { it.x }
        val reihe=rand.flatMap { angrenzendeFelder(it.drehen(6-d)) }.filterTo(linkedSetOf()) { feld ->
            feld.ecken().all { e -> e.drehen(d).let { it.y in oben..oben+2 && it.x in x.first-1..x.last+1 } }
        }
        val umweg=(austritt?.drehen(d)?.gitterAbstand(von) ?: 0L)+(eintritt?.drehen(d)?.gitterAbstand(nach) ?: 0L)
        Schnitt(delta.drehen(6-d),von.drehen(6-d),bis.drehen(6-d),reihe,unten-oben,umweg)
    }.minWith(compareBy<Schnitt> { it.abstand<=0 }.thenBy { it.umweg }.thenByDescending { it.abstand })
}

/** Zusammenhängende Orte teilen die echten Ecken. Die Phantomreihe existiert
 * ausschließlich in der Vorschau und kann kein Karten- oder Bauziel werden. */
internal class Ereignisraster(
    gruppen: List<Collection<KartenFeld>>, pfad: List<KartenEcke> = emptyList(),
    zentrum: BrettPunkt? = null, kompakt: Boolean = false,
    fahrwege: List<List<KartenEcke>> = emptyList(),
) : LandschaftsGeometrie {
    val felder=gruppen.flatten().toSet()
    private val versatz=mutableMapOf<KartenEcke,KartenEcke>()
    private val mitte: BrettPunkt
    val phantom=linkedSetOf<KartenFeld>()
    val weg: List<BrettPunkt>
    val uebergang: Uebergang?
    val rand: List<BrettPunkt>
    private val nullpunkt=KartenEcke(0,0)
    private fun bild(e: KartenEcke)=KartenOrt.Ecke(e).brettPunkt(nullpunkt)-mitte
    private val bildpunkte = mutableMapOf<KartenEcke,BrettPunkt>()
    override fun punkt(ecke: KartenEcke) = if (ecke in bildpunkte) bildpunkte.getValue(ecke)-mitte
        else bild(ecke+versatz.getValue(ecke))
    override fun dreieck(position: DreieckPosition): GrundDreieck =
        GrundDreieck(position,position.zuKartenFeld().ecken().map(::punkt))
    fun enthaelt(b: Bau) = b.feld in felder || b.ecke in versatz
    fun punkt(f: KartenFeld): BrettPunkt = if (f.kugel || bildpunkte.isNotEmpty()) dreieck(f.zu3DPosition()).mittelpunkt
        else KartenOrt.Feld(f).brettPunkt(nullpunkt)+
        KartenOrt.Ecke(versatz.getValue(f.ecken().first())).brettPunkt(nullpunkt)-mitte

    init {
        val inseln=mutableListOf<MutableSet<KartenEcke>>()
        for (gruppe in gruppen) {
            val ecken=gruppe.flatMapTo(linkedSetOf()) { it.ecken() }
            if (ecken.isEmpty()) continue
            val beruehrt=inseln.filter { it.any(ecken::contains) }
            if (beruehrt.isEmpty()) inseln.add(ecken) else {
                beruehrt.first().addAll(ecken)
                for (rest in beruehrt.drop(1)) {
                    beruehrt.first().addAll(rest)
                    inseln.remove(rest)
                }
            }
        }
        val netz=if (fahrwege.isEmpty()) null else Reichswege(inseln,fahrwege)
        netz?.verbinden(inseln)
        val sichtbar=linkedSetOf<KartenEcke>()
        var bruecke: Schnitt?=null
        val anfang=pfad.takeWhile { it in inseln.firstOrNull().orEmpty() }
        val ende=pfad.takeLastWhile { it in inseln.getOrNull(1).orEmpty() }
        // Nur nicht zusammenhängende Gebiete verschieben. Geteilte Ecken bleiben identisch.
        val spalten=if (kompakt) ceil(sqrt(inseln.size*1.6)).toInt().coerceAtLeast(1) else inseln.size
        var links=0f
        var oben=0f
        var untenRand=0f
        for ((i,insel) in inseln.withIndex()) {
            if (insel.first().kugel || kompakt) {
                val lokal=if (insel.first().kugel) kugelAusschnitt(insel,netz)
                    else insel.associateWithTo(linkedMapOf()) { KartenOrt.Ecke(it).brettPunkt(insel.first()) }
                netz?.kuerzen(lokal)
                if (i%spalten==0) {
                    links=0f
                    oben=untenRand
                }
                val delta=BrettPunkt(links-lokal.values.minOf { it.x },oben-lokal.values.minOf { it.z })
                for ((e,p) in lokal) {
                    bildpunkte[e] = p + delta
                    versatz[e] = nullpunkt
                }
                links=lokal.values.maxOf { it.x }+delta.x+GRUNDDREIECK_SEITENLAENGE
                untenRand=maxOf(untenRand,lokal.values.maxOf { it.z }+delta.z+GRUNDDREIECK_SEITENLAENGE)
                continue
            }
            val delta=if (i==0) nullpunkt else {
                val mitWeg=i==1 && anfang.isNotEmpty() && ende.isNotEmpty()
                val schnitt=schnitt(sichtbar,insel,if (mitWeg) anfang.last() else null,if (mitWeg) ende.first() else null)
                if (mitWeg) bruecke=schnitt
                phantom.addAll(schnitt.reihe)
                sichtbar.addAll(schnitt.reihe.flatMap { it.ecken() })
                schnitt.verschiebung
            }
            for (e in insel) {
                versatz[e]=delta
                sichtbar+=e+delta
            }
        }
        val punkte=sichtbar.map { KartenOrt.Ecke(it).brettPunkt(nullpunkt) } + bildpunkte.values
        mitte=when {
            punkte.isEmpty() -> BrettPunkt(0f,0f)
            bildpunkte.isEmpty() && inseln.size==1 && zentrum!=null -> zentrum
            else -> BrettPunkt((punkte.minOf { it.x }+punkte.maxOf { it.x })/2,
                (punkte.minOf { it.z }+punkte.maxOf { it.z })/2)
        }
        rand=punkte.map { it-mitte }
        val ausgelassen=pfad.size+1-anfang.size-ende.size
        uebergang=when {
            bruecke!=null -> Uebergang(bild(bruecke.von),bild(bruecke.bis),ausgelassen)
            bildpunkte.isNotEmpty() && anfang.isNotEmpty() && ende.isNotEmpty() && ausgelassen>0 ->
                Uebergang(punkt(anfang.last()),punkt(ende.first()),ausgelassen)
            else -> null
        }
        weg=if (uebergang==null) pfad.filter { it in versatz }.map(::punkt) else buildList {
            anfang.mapTo(this,::punkt)
            if (last()!=uebergang.von) add(uebergang.von)
            if (punkt(ende.first())!=uebergang.bis) add(uebergang.bis)
            ende.mapTo(this,::punkt)
        }
    }

    val kanten by lazy { felder.flatMapTo(hashSetOf()) { it.kanten() } }

    /** Nur echte Kanten zeichnen. Jeder fehlende Abschnitt erhält seine eigene Länge. */
    fun kurzweg(pfad: List<KartenEcke>, linie: (KartenEcke,KartenEcke)->Unit): List<Uebergang> = buildList {
        var letzter=0
        for (i in 1..pfad.lastIndex) {
            val a=pfad[i-1]
            val b=pfad[i]
            val kante=KartenKante.zwischen(a,b)
            if (kante in kanten) linie(a,b)
            else if (b !in versatz) continue
            else add(Uebergang(punkt(pfad[letzter]),punkt(b),i-letzter))
            letzter=i
        }
    }

    fun phantomreihe(teile: MutableList<Szenenmodell>, linien: MutableList<Markierung>) {
        for (f in phantom) {
            val p=KartenOrt.Feld(f).brettPunkt(nullpunkt)-mitte
            teile+=Szenenmodell(SpielbrettModellAsset.GELAENDE_EBENE,p,-.08f*gelaendeModellSkalierung,
                gelaendeModellDrehung(f.zu3DPosition().ausrichtung),gelaendeModellSkalierung,boden=Color(0xFF375557))
        }
        for (kante in phantom.flatMap { it.kanten() }.distinct())
            linien+=Markierung(bild(kante.anfang),bild(kante.ende),.04f,.04f,Color(0xFF93B9B3))
    }
}
