package de.teutonstudio.zentralbank.spielui

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset as Modell
import kotlin.math.*

internal data class Szenenmodell(val asset: Modell, val ort: BrettPunkt, val hoehe: Float, val winkel: Float,
    val skala: Float, val farbe: Color=Color.White, val boden: Color?=null)

internal data class Markierung(val von: BrettPunkt, val bis: BrettPunkt, val hoehe: Float, val breite: Float, val farbe: Color)

internal data class Schauplatz(val links: Bau, val rechts: Bau, val teile: List<Szenenmodell>,
    val linien: List<Markierung>, val truppen: List<Truppe>, val weg: List<BrettPunkt>, val verkuerzt: Boolean,
    val feuer: List<BrettPunkt>, val uebergang: Uebergang?, val landschaft: Ereignislandschaft?)

private fun BrettPunkt.drehen(grad: Float): BrettPunkt {
    val w=grad*PI.toFloat()/180f
    return BrettPunkt(x*cos(w)+z*sin(w),z*cos(w)-x*sin(w))
}

internal fun MutableList<Markierung>.ringe(raster: Ereignisraster, e: KartenEcke, radius: Int, farbe: Color) {
    for (ring in 1..radius) {
        val breite = if (ring==radius) .105f else .065f
        val rand = KartenHexagon(e,ring).felder().filter { it in raster.felder }
            .flatMap { it.kanten() }.groupingBy { it }.eachCount()
        for ((kante,n) in rand) if (n==1)
            add(Markierung(raster.punkt(kante.anfang),raster.punkt(kante.ende),.004f,breite,farbe))
    }
}

internal const val WEGHOEHE = .014f

internal fun MutableList<Markierung>.wegkante(x: BrettPunkt, y: BrettPunkt) {
    add(Markierung(x,y,.010f,.235f,Color(0xFF482511)))
    add(Markierung(x,y,WEGHOEHE,.145f,Color(0xFFFFCD35)))
}

internal fun MutableList<Markierung>.pfad(raster: Ereignisraster) {
    val kanten = raster.felder.flatMapTo(hashSetOf()) { it.kanten() }.mapTo(hashSetOf()) {
        raster.punkt(it.anfang) to raster.punkt(it.ende)
    }
    raster.weg.zipWithNext { x,y ->
        if (x to y in kanten || y to x in kanten || raster.phantom.isNotEmpty() &&
            x==raster.uebergang?.von && y==raster.uebergang.bis) {
            wegkante(x,y)
        }
    }
}

/** Die beiden Randstücke des echten Wegs bleiben erhalten. Nur die Strecke zwischen
 * den Ringen wird übersprungen. Überlappende Märkte teilen sich das echte Raster. */
internal fun SpielZustand.schauplatz(m: Kriegsmeldung): Schauplatz? {
    val welt=karte ?: return null
    val k=requireNotNull(kapitel)
    val (a,b)=k.konfliktorte(m) ?: return null
    val pfad=m.brand?.weg?.pfad.orEmpty()
    val ziel=m.brand?.ziel
    val brandfeld=ziel?.feld
    val orte=listOf(a,b)
    val ringe=orte.map { KartenHexagon(requireNotNull(it.ecke),it.radius).felder().toSet() }
    val aussen=brandfeld!=null && ringe.none { brandfeld in it }
    // Bei einem Außenbetrieb endet der Marsch an der Grube oder dem Werk, nicht am Markt.
    val gruppen=if (aussen) listOf(ringe.first(),setOf(brandfeld),ringe.last()) else ringe
    val raster=Ereignisraster(if (welt.hexagon.kugel) gruppen+listOf(welt.wegfelder(pfad)) else gruppen,pfad)
    val linien=mutableListOf<Markierung>()
    val teile=mutableListOf<Szenenmodell>()
    val feuer=mutableListOf<BrettPunkt>()
    val bauten=k.bauten.filter { it.feld!=null }.associateBy { it.feld }
    val rot=Color(0xFFFF491F)
    val markiert=mutableMapOf<KartenFeld,Color>()
    for (ort in orte) {
        linien.ringe(raster,requireNotNull(ort.ecke),ort.radius,kapitelfarbe(ort.besitzer))
        teile+=Szenenmodell(ort.modell(),raster.punkt(requireNotNull(ort.ecke)),0f,-15f,1.14f,kapitelfarbe(ort.besitzer))
    }
    raster.phantomreihe(teile,linien)
    for (f in raster.felder) {
        // Vor dem Angriff brennt noch das intakte Haus. Im Bericht steht bereits seine Ruine.
        val bau=if (f==brandfeld && bauten[f]?.abgebrannt!=true) ziel else bauten[f]
        val umstritten=m.grenze?.umstritten?.contains(f)==true
        val getroffen=f==brandfeld || bau?.id in m.schaden
        val punkt=raster.punkt(f)
        if (getroffen) feuer+=punkt
        val typ=welt.landNachPosition[f]
        val boden=when {
            bau!=null || umstritten -> Modell.GELAENDE_EBENE
            typ==null -> Modell.GELAENDE_WASSER
            else -> Modell.fuerGelaende(typ)
        }
        if (getroffen || umstritten) markiert[f]=rot
        if (!f.kugel) teile+=Szenenmodell(boden,punkt,-.08f*gelaendeModellSkalierung,
            gelaendeModellDrehung(f.zu3DPosition().ausrichtung),gelaendeModellSkalierung,
            boden=if (getroffen || umstritten) rot else null)
        if (getroffen || umstritten) for (kante in f.kanten())
            linien+=Markierung(raster.punkt(kante.anfang),raster.punkt(kante.ende),.007f,.12f,rot)
        if (bau!=null) {
            val modell=bau.modell()
            teile+=Szenenmodell(modell,punkt,0f,-10f,(if (bau.zerstoert && !bau.abgebrannt) .60f else 1.08f)/maxOf(modell.breite,modell.tiefe),
                if (bau.zerstoert) Color.DarkGray else kapitelfarbe(bau.besitzer))
        }
    }

    val route=raster.weg.toMutableList()
    val tatort=brandfeld?.let(raster::punkt)
    if (tatort!=null) route+=tatort
    linien.pfad(raster)
    val landschaft=welt.kugelgelaende(raster,k.bauten.filter(raster::enthaelt),linien,markiert)
    if (tatort!=null) {
        val ort=raster.weg.lastOrNull() ?: (tatort+BrettPunkt(.3f,.5f))
        teile+=Szenenmodell(Modell.PYROMANE,ort,.28f,-20f,1.12f,kapitelfarbe(a.besitzer))
    }
    // Eine Figur je Einheit, bei gemeinsamen Ringen und gestapelten Armeen nur einmal.
    val truppen=k.truppen.filter { t -> orte.any { t.ecke.gitterAbstand(requireNotNull(it.ecke))<=it.radius } ||
        brandfeld?.ecken()?.contains(t.ecke)==true }
    for ((e,gruppe) in truppen.groupBy { it.ecke }) {
        for ((i,t) in gruppe.withIndex()) {
            val modell=when (t.mittel) {
                Fahrzeug.PYROMANE -> Modell.PYROMANE
                Fahrzeug.RITTER -> Modell.RITTER
                Fahrzeug.KRIEGSSCHIFF -> Modell.KRIEGSSCHIFF
                else -> Modell.PANZER
            }
            val kante=t.kante
            val punkt=if (t.mittel==Fahrzeug.KRIEGSSCHIFF && kante!=null && !e.kugel)
                raster.punkt(e)+(KartenOrt.Kante(kante).brettPunkt(e))
            else raster.punkt(e)
            val radius=when {
                orte.any { it.ecke==e } -> 1.08f
                gruppe.size>1 || e==pfad.lastOrNull() -> .52f
                else -> 0f
            }
            val platz=punkt+BrettPunkt(radius,0f).drehen(360f*i/gruppe.size)
            val farbe=kapitelfarbe(t.besitzer)
            linien+=Markierung(platz-BrettPunkt(.39f,0f),platz+BrettPunkt(.39f,0f),.16f,.74f,farbe)
            teile+=Szenenmodell(modell,platz,.19f,-30f,if (gruppe.size>3) .72f else 1f,farbe)
        }
    }
    return Schauplatz(a,b,teile,linien,truppen,route,(raster.uebergang?.kanten ?: 0)>1,feuer,raster.uebergang,landschaft)
}
