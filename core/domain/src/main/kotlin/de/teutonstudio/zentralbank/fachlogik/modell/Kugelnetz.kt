package de.teutonstudio.zentralbank.fachlogik.modell

import kotlin.math.sqrt

/** Einheitsvektor. Y zeigt zum Nordpol, Z zum Nullmeridian am Äquator. */
data class Kugelpunkt(val x: Double, val y: Double, val z: Double) {
    operator fun plus(p: Kugelpunkt) = Kugelpunkt(x + p.x, y + p.y, z + p.z)
    fun normiert(): Kugelpunkt {
        val l = sqrt(x*x + y*y + z*z)
        return Kugelpunkt(x/l, y/l, z/l)
    }
}

/**
 * Die Seitenlänge des Ikosaeders steht im Kartenhexagon. Auch lose Bauaufträge
 * brauchen die Auflösung. Deshalb hat jede Stufe 20 eigene Grundflächenzeilen
 * und eine eigene gerade Eckenzeile. Die bisherigen Koordinaten bleiben erhalten.
 */
enum class Kugelnetz(val stufe: Int) {
    R30(4), R60(5), R120(6), R240(7);

    val seite = 1 shl stufe
    val radius = 30 shl (stufe - 4)
    val proFlaeche = seite * seite
    val anzahl = 20 * proFlaeche
    val eckenzahl = anzahl / 2 + 2
    private val ersteZeile = (stufe - 4) * 20
    private val eckenZeile = (stufe - 4) * 2
    private val netz by lazy { Ikosaeder(this) }
    val felder by lazy { List(anzahl, ::feld) }

    fun feld(i: Int): KartenFeld {
        require(i in 0 until anzahl)
        return KartenFeld(ersteZeile + i / proFlaeche, i % proFlaeche / 2, DreieckHaelfte.entries[i % 2], true)
    }

    internal fun index(f: KartenFeld) = (f.zeile - ersteZeile) * proFlaeche + f.spalte * 2 + f.haelfte.ordinal
    internal fun ecke(i: Int) = KartenEcke(i, eckenZeile, true)
    fun punkt(i: Int) = netz.punkte[i]
    /** Kürzester Kantenweg zur nächsten Ecke eines Zielfelds, für alle Startorte gemeinsam. */
    fun abstandZuFeldern(ziele: Sequence<KartenFeld>): (KartenEcke) -> Int? {
        val d = netz.abstaende(ziele.flatMap { feld ->
            require(feld.kugel && fuer(feld) == this)
            feld.ecken().map { it.x }
        })
        return { e ->
            require(e.kugel && fuer(e) == this)
            d[e.x].toInt().takeIf { it >= 0 }
        }
    }

    internal fun binnenmeer(land: Collection<KartenFeld>) = netz.binnenmeer(land)
    internal fun seekanten(e: KartenEcke, land: Set<KartenFeld>) = netz.seekanten(e, land)

    companion object {
        fun fuerSeite(seite: Int) = entries.first { it.seite == seite }
        fun fuer(f: KartenFeld) = entries[f.zeile / 20]
        fun fuer(e: KartenEcke) = entries[e.y / 2]
        internal fun gueltig(f: KartenFeld) = f.zeile in 0 until 20 * entries.size &&
            f.spalte in 0 until fuer(f).proFlaeche / 2
        internal fun gueltig(e: KartenEcke) = e.y in 0 until 2 * entries.size && e.y % 2 == 0 &&
            e.x in 0 until fuer(e).eckenzahl
        fun punkt(e: KartenEcke) = fuer(e).punkt(e.x)
        internal fun ecken(f: KartenFeld) = fuer(f).let { it.netz.ecken(it.index(f)) }
        internal fun felderAn(e: KartenEcke) = fuer(e).netz.felderAn(e.x)
        internal fun umkreis(e: KartenEcke, radius: Int) = fuer(e).netz.umkreis(e.x, radius)
        internal fun ringe(e: KartenEcke, radius: Int) = fuer(e).netz.ringe(e.x, radius)
        internal fun abstand(a: KartenEcke, b: KartenEcke) =
            if (a.y != b.y) Int.MAX_VALUE else fuer(a).netz.abstand(a.x, b.x)
    }
}

val KartenHexagon.kugelnetz: Kugelnetz
    get() {
        require(kugel)
        return Kugelnetz.fuerSeite(radius)
    }

/** Die Reihenfolge der Kinder gehört zum Speicherformat (tools/karten/generiere_kugel.py).
 * Flache Indexpuffer statt einer eigenen Liste und mehrerer Maps pro Dreieck und Ecke. */
private class Ikosaeder(private val groesse: Kugelnetz) {
    val punkte = ArrayList<Kugelpunkt>(groesse.eckenzahl)
    private val ecken = Array(groesse.eckenzahl, groesse::ecke)
    private val dreiecke: IntArray
    private val umlauf = IntArray(ecken.size * 6) { -1 }

    init {
        val t = (1 + sqrt(5.0)) / 2
        for (s in listOf(t, -t)) for (a in listOf(-1.0, 1.0)) punkte += Kugelpunkt(a,s,0.0).normiert()
        for (s in listOf(t, -t)) for (a in listOf(-1.0, 1.0)) punkte += Kugelpunkt(0.0,a,s).normiert()
        for (s in listOf(-t, t)) for (a in listOf(-1.0, 1.0)) punkte += Kugelpunkt(s,0.0,a).normiert()
        var netz = intArrayOf(
            0,9,5, 0,5,1, 0,1,7, 0,7,8, 0,8,9,
            1,5,11, 5,9,4, 9,8,2, 8,7,6, 7,1,10,
            3,11,4, 3,4,2, 3,2,6, 3,6,10, 3,10,11,
            4,11,5, 2,4,9, 6,2,8, 10,6,7, 11,10,1,
        )
        repeat(groesse.stufe) { netz = unterteile(netz) }
        dreiecke = netz
        for (i in netz.indices) {
            var j = netz[i] * 6
            while (umlauf[j] != -1) j++
            umlauf[j] = i
        }
        // Vom ersten Feld aus immer an der ausgehenden Kante weitergehen.
        for (e in ecken.indices) {
            val ende = 6*e + grad(e)
            for (j in 6*e + 1 until ende) {
                val ziel = nachbar(umlauf[j-1], 2)
                var k = j
                while (nachbar(umlauf[k], 1) != ziel) k++
                val tmp = umlauf[j]
                umlauf[j] = umlauf[k]
                umlauf[k] = tmp
            }
        }
    }

    private fun unterteile(netz: IntArray): IntArray {
        val kanten = HashMap<Long,Int>()
        fun mitte(i: Int, j: Int): Int {
            val key = (minOf(i,j).toLong() shl 32) or maxOf(i,j).toLong()
            return kanten.getOrPut(key) {
                punkte += (punkte[i] + punkte[j]).normiert()
                punkte.lastIndex
            }
        }
        val neu = IntArray(netz.size * 4)
        var pos = 0
        fun dreieck(a: Int, b: Int, c: Int) {
            neu[pos++] = a
            neu[pos++] = b
            neu[pos++] = c
        }
        for (i in netz.indices step 3) {
            val a = netz[i]
            val b = netz[i+1]
            val c = netz[i+2]
            val u = mitte(a,b)
            val v = mitte(b,c)
            val w = mitte(c,a)
            dreieck(a,u,w)
            dreieck(b,v,u)
            dreieck(c,w,v)
            dreieck(u,v,w)
        }
        return neu
    }

    private fun grad(e: Int) = if (e < 12) 5 else 6
    private fun nachbar(i: Int, versatz: Int) = dreiecke[i - i%3 + (i+versatz)%3]
    fun ecken(i: Int) = listOf(ecken[dreiecke[i*3]], ecken[dreiecke[i*3+1]], ecken[dreiecke[i*3+2]])
    fun felderAn(e: Int) = List(grad(e)) { groesse.felder[umlauf[e*6+it] / 3] }

    // Zwei aufeinanderfolgende Felder im Umlauf teilen eine Kante. Auf der
    // großen Kugel nur die Ausgänge des aktuellen Wegpunkts materialisieren.
    fun seekanten(e: KartenEcke, land: Set<KartenFeld>): List<KartenKante> = buildList {
        val n = grad(e.x)
        val start = e.x * 6
        for (i in 0 until n) {
            val a = umlauf[start + i]
            val b = umlauf[start + (i+1)%n]
            if (groesse.felder[a/3] !in land && groesse.felder[b/3] !in land) {
                add(KartenKante.zwischen(e, ecken[nachbar(a, 2)]))
            }
        }
    }

    /** Die größte zusammenhängende Wasserfläche ist das Weltmeer. Nur
     * Komponentennummern und die Warteschlange brauchen Platz pro Feld. */
    fun binnenmeer(land: Collection<KartenFeld>): Set<KartenFeld> {
        val gebiet = IntArray(groesse.anzahl)
        for (f in land) gebiet[groesse.index(f)] = -1
        val queue = IntArray(gebiet.size)
        var nummer = 0
        var meer = 0
        var groesstes = 0
        for (start in gebiet.indices) {
            if (gebiet[start] != 0) continue
            queue[0] = start
            gebiet[start] = ++nummer
            var kopf = 0
            var ende = 1
            while (kopf < ende) {
                val pos = 3 * queue[kopf++]
                for (i in pos..pos+2) {
                    val e = dreiecke[i]
                    val basis = e * 6
                    var j = 0
                    while (umlauf[basis+j] != i) j++
                    val ziel = umlauf[basis + (j+1)%grad(e)] / 3
                    if (gebiet[ziel] == 0) {
                        gebiet[ziel] = nummer
                        queue[ende++] = ziel
                    }
                }
            }
            if (ende > groesstes) {
                meer = nummer
                groesstes = ende
            }
        }
        return buildSet {
            for (i in gebiet.indices) if (gebiet[i] > 0 && gebiet[i] != meer) add(groesse.felder[i])
        }
    }

    // Kurze Wege in Gründungsringen direkt prüfen. Für längere Strecken reicht
    // ein begrenzter Cache. Bei Stufe 7 passen Entfernungen nicht mehr in Byte.
    private val wege = LinkedHashMap<Int,ShortArray>(16, .75f, true)
    private fun direkt(a: Int, b: Int): Boolean {
        for (j in 0 until grad(a)) if (nachbar(umlauf[6*a+j], 1) == b) return true
        return false
    }

    fun abstand(a: Int, b: Int): Int {
        if (a == b) return 0
        if (direkt(a,b)) return 1
        for (j in 0 until grad(a)) if (direkt(nachbar(umlauf[6*a+j], 1), b)) return 2
        synchronized(wege) {
            wege[a]?.let { return it[b].toInt() }
            wege[b]?.let { return it[a].toInt() }
            val d = abstaende(sequenceOf(a))
            if (wege.size >= 16) wege.remove(wege.keys.first())
            wege[a] = d
            return d[b].toInt()
        }
    }

    fun abstaende(starts: Sequence<Int>): ShortArray {
        val d = ShortArray(ecken.size) { -1 }
        val queue = IntArray(ecken.size)
        var ende = 0
        var kopf = 0
        for (start in starts) if (d[start] < 0) {
            d[start] = 0
            queue[ende++] = start
        }
        while (kopf < ende) {
            val i = queue[kopf++]
            for (j in 0 until grad(i)) {
                val n = nachbar(umlauf[6*i+j], 1)
                if (d[n] < 0) {
                    d[n] = (d[i]+1).toShort()
                    queue[ende++] = n
                }
            }
        }
        return d
    }

    private fun eckenImUmkreis(start: Int, radius: Int): Map<Int, Int> {
        val erreicht = linkedMapOf(start to 0)
        var rand = listOf(start)
        for (r in 1 until radius) {
            if (rand.isEmpty()) break
            rand = buildList {
                for (i in rand) for (j in 0 until grad(i)) {
                    val n = nachbar(umlauf[6*i+j], 1)
                    if (erreicht.putIfAbsent(n, r) == null) add(n)
                }
            }
        }
        return erreicht
    }

    fun umkreis(start: Int, radius: Int) =
        eckenImUmkreis(start, radius).keys.flatMap(::felderAn).distinct()

    fun ringe(start: Int, radius: Int): Map<KartenFeld, Int> {
        val d = eckenImUmkreis(start, radius)
        // Jedes angrenzende Dreieck hat mindestens eine erreichte Ecke.
        // Alle noch unbekannten Ecken liegen daher genau im äußersten Ring.
        val aussen = maxOf(1, radius)
        return buildMap {
            for (i in d.keys) for (feld in felderAn(i)) {
                if (feld !in this) put(feld, feld.ecken().maxOf { d[it.x] ?: aussen })
            }
        }
    }
}
