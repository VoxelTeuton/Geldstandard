package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Gold

/** Die Enden liegen auf den gleichen Weltkoordinaten wie die Randvertices im Geländepuffer.
 * Der Pfadshader übernimmt die Projektion im selben Frame wie die Landschaft. */
internal data class Kugellinie(
    val a: Kugelpunkt, val b: Kugelpunkt, val farbe: Color, val breite: Float,
    val auswahl: Boolean = false,
    val truppenring: Boolean = false,
    val front: Boolean = false,
) {
    fun sichtbar(auge: Kugelpunkt) = (a mal auge) > (a mal a) && (b mal auge) > (b mal b)
}

/** Linien, bewegte Modelle und Auswahl verwenden dieselben Küstenkorrekturen. */
internal class Kugelwege(private val boden: Kugelboden, modell: Spielbrett3DModell) {
    val radius = boden.netz.radius.toDouble()
    private val punkte = mutableMapOf<KartenEcke, Kugelpunkt>()
    private val see by lazy { modell.kugelFahrpunkte().see }

    fun punkt(e: KartenEcke) = punkte.getOrPut(e) {
        Kugelnetz.punkt(e) * (radius + if (angrenzendeFelder(e).any { it in boden.land }) -GELAENDE_BEVEL_HOEHE else KUGEL_WASSER)
    }

    fun route(ecken: List<KartenEcke>, schiff: Boolean): List<Kugelpunkt> = ecken.mapIndexed { i, e ->
        if (schiff && i != 0 && i != ecken.lastIndex)
            see[e]?.let { it * (radius + KUGEL_WASSER) } ?: punkt(e) else punkt(e)
    }
}

internal fun Kugelboden.kugellinien(
    modell: Spielbrett3DModell, maersche: List<Marschweg>, entwurf: List<KartenEcke>, markiert: Set<KartenOrt>,
    wege: Kugelwege = Kugelwege(this, modell),
    ebenen: KartenEbenen? = null,
): List<Kugellinie> = buildList {
    val radius = wege.radius
    fun punkt(e: KartenEcke) = wege.punkt(e)
    fun route(kanten: List<KartenKante>, start: KartenEcke?, farbe: Color, schiff: Boolean) {
        val ecken = kanten.routenEcken(start) ?: return
        wege.route(ecken, schiff).zipWithNext { a,b -> add(Kugellinie(a,b,farbe,2f)) }
    }
    for (o in modell.kantenObjekte) {
        if (o.erinnerung) continue
        if (o.typ.form==SpielObjektForm.SCHIENE)
            add(Kugellinie(punkt(o.position.anfang),punkt(o.position.ende),o.typ.farbe,3f))
        if (ebenen?.wirtschaftlich != false || ebenen.militaerisch)
            route(o.bewegungsRoute,o.routenStart,o.typ.farbe,o.typ.form==SpielObjektForm.FRACHTSCHIFF)
    }
    if (ebenen?.wirtschaftlich != false) for (f in modell.weitereFrachtpfade) route(f.kanten,f.start,f.farbe,true)
    if (ebenen?.militaerisch == true) {
        fun truppe(ort: KartenOrt, farbe: Color) {
            val mitte = ort.kugelMitte() * radius
            add(Kugellinie(mitte, mitte, farbe, 5f, truppenring = true))
        }
        for (o in modell.eckObjekte) if (o.typ.form.truppenTyp != null)
            truppe(KartenOrt.Ecke(o.position), o.typ.farbe)
        for (o in modell.kantenObjekte) if (o.typ.form.truppenTyp != null)
            truppe(KartenOrt.Kante(o.position), o.typ.farbe)
    }
    for (m in maersche) {
        val weg=m.seemarsch({ it.zuKartenFeld() in land },Kugelnetz.Companion::punkt,::kugelPfadMitte,::kugelKuestenpunkt)
        val orte=weg.mapIndexed { i,p ->
            val e=m.ecken[i]
            if (p==Kugelnetz.punkt(e)) punkt(e) else p*(radius+KUGEL_WASSER)
        }
        orte.zipWithNext { a,b -> add(Kugellinie(a,b,m.farbe,3f)) }
    }
    val gelb=Color(0xFFFFC246)
    entwurf.zipWithNext { a,b -> add(Kugellinie(punkt(a),punkt(b),gelb,4f,true)) }
    for (e in entwurf) add(Kugellinie(punkt(e),punkt(e),gelb,7f,true))
    for (ort in markiert) {
        val wasser=when (ort) {
            is KartenOrt.Feld -> ort.position !in land
            is KartenOrt.Kante -> angrenzendeFelder(ort.position).none { it in land }
            is KartenOrt.Ecke -> continue
        }
        val e=ort.kugelEcken().map { it * (radius + if (wasser) KUGEL_WASSER else -GELAENDE_BEVEL_HOEHE) }
        if (e.size==2) add(Kugellinie(e[0],e[1],Gold,3f,true))
        else for (i in e.indices) add(Kugellinie(e[i],e[(i+1)%e.size],Gold,3f,true))
    }
}

internal fun List<Kugellinie>.pfadnetz(
    schraffur: List<Kugelschraffur> = emptyList(),
) = Pfadnetz(hatFront = schraffur.isNotEmpty() || any { it.front }).apply {
    for ((mitte, rand) in schraffur) {
        val m = mitte.position()
        var a = rand.last().position()
        for (punkt in rand) {
            val b = punkt.position()
            schraffurFlaeche(listOf(m,a,b,m))
            a = b
        }
    }
    for (rand in listOf(true,false)) for (l in this@pfadnetz) {
        if (l.front) {
            if (rand) {
                linie(l.a.position(), l.b.position(), Color(0xDD151E25), l.breite + 3f)
                linie(l.a.position(), l.b.position(), Color(0xEEFFF9DF), l.breite + 1.5f)
            } else linie(l.a.position(), l.b.position(), l.farbe, l.breite)
        } else if (l.truppenring) {
            if (!rand) {
                kreis(l.a.position(), .41f, l.breite, Color(0xDDFFF9DF), 3.9f)
                kreis(l.a.position(), .41f, l.breite, l.farbe, 2.5f)
            }
        } else if (l.a==l.b) {
            if (!rand) kreis(l.a.position(),0f,l.breite,l.farbe)
        } else linie(l.a.position(),l.b.position(),if (rand) Color(0xBB092335) else l.farbe,
            l.breite + if (rand) 2f else 0f,auswahl=l.auswahl)
    }
}
