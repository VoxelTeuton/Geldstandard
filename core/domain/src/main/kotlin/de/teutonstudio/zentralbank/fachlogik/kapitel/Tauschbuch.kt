package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.Serializable
import java.math.BigInteger

/** Brüche bleiben bis zur tatsächlichen Zahlung exakt. */
@Serializable
class Bruch private constructor(private val oben: String, private val unten: String) : Comparable<Bruch> {
    val z get() = oben.toBigInteger()
    val n get() = unten.toBigInteger()
    operator fun plus(b: Bruch) = von(z*b.n + n*b.z, n*b.n)
    operator fun minus(b: Bruch) = von(z*b.n - n*b.z, n*b.n)
    operator fun times(b: Bruch) = von(z*b.z, n*b.n)
    operator fun div(b: Bruch) = von(z*b.n, n*b.z)
    override fun compareTo(other: Bruch) = (z*other.n).compareTo(n*other.z)
    override fun equals(other: Any?) = other is Bruch && oben == other.oben && unten == other.unten
    override fun hashCode() = 31*oben.hashCode()+unten.hashCode()
    override fun toString() = "$oben/$unten"
    fun cent() = Geld.cent((z + n/2.toBigInteger()) / n)
    companion object {
        fun von(z: Long, n: Long = 1) = von(z.toBigInteger(), n.toBigInteger())
        fun von(z: BigInteger, n: BigInteger = BigInteger.ONE): Bruch {
            require(n.signum() > 0)
            val teiler = z.gcd(n)
            return Bruch((z/teiler).toString(),(n/teiler).toString())
        }
    }
}

@Serializable
data class Tausch(val runde: Int, val zug: Long, val a: Rohstoff, val x: Int,
                  val b: Rohstoff, val y: Int, val steg: Int? = null)

/** Kleinste ganze Mengen in der gewählten Tauschrichtung. */
fun tauschverhaeltnis(abgabe: Int, erhalt: Int): Pair<Int,Int> {
    require(abgabe>0 && erhalt>0)
    var teiler = abgabe
    var rest = erhalt
    while (rest!=0) {
        val naechster = teiler % rest
        teiler = rest
        rest = naechster
    }
    return abgabe/teiler to erhalt/teiler
}

@Serializable
data class Kurs(val a: Rohstoff, val x: Bruch, val b: Rohstoff, val y: Bruch) {
    fun umkehren() = Kurs(b,y,a,x)
    val stegaufschlag get() = if (a==GOLD || b==GOLD) 2L else 1L
    fun steg(doppelterGoldaufschlag: Boolean=true): Pair<Int,Int> {
        val angebot = x + Bruch.von(if (doppelterGoldaufschlag) stegaufschlag else 1L)
        val faktor = angebot.n / angebot.n.gcd(y.n) * y.n
        return (angebot.z * (faktor/angebot.n)).intValueExact() to (y.z * (faktor/y.n)).intValueExact()
    }
}

@Serializable
data class Umsatz(val menge: Long, val wert: Geld) {
    fun preis() = Bruch.von(wert.centWert, menge.toBigInteger()).cent()
}

@Serializable
data class Tauschbuch(
    val fenster: List<Tausch> = emptyList(),
    val kurse: List<Kurs> = emptyList(),
    val volumen: Map<Rohstoff,Long> = emptyMap(),
    val goldwaren: Map<Rohstoff,Long> = emptyMap(),
    val kilo: Long = 0,
    val startpreise: Map<Rohstoff,Geld> = emptyMap(),
    val umsaetze: Map<Rohstoff,Umsatz> = emptyMap(),
) {
    fun buchen(t: Tausch, erstesKapitel: Boolean, gekuerzteTauschkurse: Boolean = true): Tauschbuch {
        require(t.x > 0 && t.y > 0 && t.a != t.b)
        // Nur das Kursfenster speichert das Verhältnis. Warenkorb und Goldbilanz zählen jede Einheit.
        val (x,y) = if (gekuerzteTauschkurse) tauschverhaeltnis(t.x,t.y) else t.x to t.y
        val eintrag = if (t.a < t.b) t.copy(x=x,y=y) else t.copy(a=t.b,x=y,b=t.a,y=x)
        val paar = mapOf(t.a to t.x, t.b to t.y)
        fun Map<Rohstoff,Long>.addiere() = toMutableMap().apply {
            for ((ware, menge) in paar) if (ware != GOLD) put(ware, Math.addExact(getOrDefault(ware,0L),menge.toLong()))
        }
        val kg = paar[GOLD] ?: 0
        return copy(fenster = fenster + eintrag,
            volumen = if (erstesKapitel) volumen.addiere() else volumen,
            goldwaren = if (kg > 0) goldwaren.addiere() else goldwaren,
            kilo = Math.addExact(kilo,kg.toLong()))
    }

    fun aktualisieren(runde: Int, zug: Long, rundenende: Boolean): Tauschbuch {
        val aktiv = fenster.filter { it.runde >= runde - 4 }
        val sichtbar = aktiv.filter { rundenende || it.runde < runde || it.steg != null && it.zug <= zug }
        val neu = kurse.associateBy { it.a to it.b }.toMutableMap()
        for ((paar,liste) in sichtbar.groupBy { it.a to it.b }) {
            // Inlandskurse ändern sich erst am Rundenende. Nur neue Stegaufträge wirken sofort.
            if (!rundenende && liste.none { it.steg != null && it.zug == zug }) continue
            val n = liste.size.toLong()
            neu[paar] = Kurs(paar.first, Bruch.von(liste.sumOf { it.x.toLong() },n),
                paar.second,Bruch.von(liste.sumOf { it.y.toLong() },n))
        }
        return copy(fenster = aktiv, kurse = neu.values.toList())
    }

    fun kurs(a: Rohstoff,b: Rohstoff) = kurse.firstOrNull { it.a == a && it.b == b }
        ?: kurse.firstOrNull { it.a == b && it.b == a }?.umkehren()

    /** Ebenenweise summieren, damit alle kürzesten Wege dasselbe Gewicht besitzen. */
    fun goldpreise(): Map<Rohstoff,Bruch> {
        val preise = mutableMapOf(GOLD to Bruch.von(1))
        var ebene = mapOf(GOLD to 1L)
        val kanten = kurse.flatMap { listOf(it,it.umkehren()) }
        while (ebene.isNotEmpty()) {
            val naechste = mutableMapOf<Rohstoff,Long>()
            val summen = mutableMapOf<Rohstoff,Bruch>()
            for (k in kanten) {
                val anzahl = ebene[k.a] ?: continue
                if (k.b in preise) continue
                naechste[k.b] = naechste.getOrDefault(k.b,0L) + anzahl
                val wert = preise.getValue(k.a) * k.x / k.y * Bruch.von(anzahl)
                summen[k.b] = (summen[k.b] ?: Bruch.von(0)) + wert
            }
            for ((ware,n) in naechste) preise[ware] = summen.getValue(ware) / Bruch.von(n)
            ebene = naechste
        }
        return preise
    }

    fun korb(): Map<Rohstoff,Long> {
        val teiler = volumen.values.fold(BigInteger.ZERO) { a,v -> a.gcd(v.toBigInteger()) }.longValueExact()
        return volumen.mapValues { it.value / teiler }
    }

    private fun wert(waren: Map<Rohstoff, Long>, preise: Map<Rohstoff,Geld>): BigInteger? {
        var summe = BigInteger.ZERO
        for ((ware,n) in waren) summe += (preise[ware] ?: return null).centWert * n.toBigInteger()
        return summe
    }
    fun historisch(preise: Map<Rohstoff,Geld>): Bruch? {
        if (kilo == 0L) return null
        return Bruch.von(wert(goldwaren,preise) ?: return null,kilo.toBigInteger())
    }
    fun ankauf(preise: Map<Rohstoff,Geld>) = historisch(preise)?.let { (it * Bruch.von(9,10)).cent() }
    fun reformpreis(preise: Map<Rohstoff,Geld>): Geld? {
        val korb = korb()
        if (!grundwaren.all { it in korb }) return null
        val basis = wert(korb,startpreise)?.takeIf { it.signum() > 0 } ?: return null
        val heute = wert(korb,preise) ?: return null
        val tausch = historisch(preise) ?: return null
        return ((tausch + Bruch.von(heute * 100.toBigInteger(),basis)) / Bruch.von(2)).cent()
    }

    fun umsatz(ware: Rohstoff, menge: Int, betrag: Geld): Tauschbuch {
        val alt = umsaetze[ware] ?: Umsatz(0,Geld.NULL)
        return copy(umsaetze=umsaetze + (ware to Umsatz(Math.addExact(alt.menge,menge.toLong()),alt.wert + betrag)))
    }
}

val goldgrenze = Bruch.von(1,100)

@Serializable
data class Goldbilanz(
    val anfang: Long = 0, val foerderung: Long = 0, val bank: Long = 0, val ausland: Long = 0,
    val proben: List<Bruch> = emptyList(), val basis: Bruch? = null, val entdeckt: Boolean = false,
) {
    val mittel get() = proben.takeIf { it.size == 5 }?.reduce(Bruch::plus)?.div(Bruch.von(5))
    val schwelle get() = basis?.let { it - (it - goldgrenze) / Bruch.von(3) }
    fun messen(gesamt: Long, erschoepft: Boolean = false): Goldbilanz {
        val liste = if (anfang > 0 && (foerderung > 0 || erschoepft)) (proben + Bruch.von(foerderung,anfang)).takeLast(5) else proben
        val neu = copy(anfang=gesamt,foerderung=0,proben=liste)
        val schnitt = neu.mittel ?: return neu
        val mitBasis = neu.copy(basis=basis ?: schnitt)
        return mitBasis.copy(entdeckt = entdeckt || schnitt <= mitBasis.schwelle!!)
    }
    fun fiatFaellig(privat: Long, prognose: Long) = bank.toBigInteger() >= mindestreserve(privat,prognose)
}

// Bei Gleichstand fehlt noch ein ganzes Kilogramm.
internal fun mindestreserve(privat: Long, prognose: Long) =
    (privat.toBigInteger() + prognose.toBigInteger()*BigInteger.TEN)*4.toBigInteger() + BigInteger.ONE

