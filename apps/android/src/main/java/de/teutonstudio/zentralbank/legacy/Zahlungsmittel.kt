/* LEGACY-ÜBERGANGSMODELL: Für neue Fachlogik core/domain/Geld verwenden. */
package de.teutonstudio.zentralbank.datenbank

import java.math.BigDecimal
import kotlin.math.pow

fun String.toZahlungsmittel(): Zahlungsmittel = Zahlungsmittel(this)

inline fun <T> Iterable<T>.summeGeld(
    transform: (T) -> Zahlungsmittel
): Zahlungsmittel {
    var summe = Zahlungsmittel()

    for (element in this) {
        summe += transform(element)
    }

    return summe
}

fun Int.toZahlungsmittel(): Zahlungsmittel {
    if (this == 0) return Zahlungsmittel()

    var rest = kotlin.math.abs(this.toLong())

    val betrag = buildList {
        while (rest > 0) {
            add((rest % BASIS).toInt())
            rest /= BASIS
        }
    }

    return Zahlungsmittel(
        negativ = this < 0,
        rohBetrag = betrag
    )
}

fun Int.times(other: Zahlungsmittel): Zahlungsmittel = other * this
fun Float.times(other: Zahlungsmittel): Zahlungsmittel = other * this

const val BASIS = 1000

data class Zahlungsmittel(
    val negativ: Boolean = false,
    val rohBetrag: List<Int> = emptyList()
) : Comparable<Zahlungsmittel> {
    init {
        require(rohBetrag == rohBetrag.dropLastWhile { it == 0 }) {
            "rohBetrag darf keine trailing Nullen enthalten"
        }
    }

    constructor(): this(false,emptyList())

    constructor(str:String): this(str.split("/").last().toBoolean(),str.split("/").dropLast(1).map { it.toInt() })

    override fun compareTo(other: Zahlungsmittel): Int {
        if (this.istNull() && other.istNull()) return 0

        if (this.istNegativ() && other.istPositiv()) return -1
        if (this.istPositiv() && other.istNegativ()) return 1

        val betragVergleich = vergleicheBetrag(this.rohBetrag, other.rohBetrag)

        return if (this.istNegativ()) {
            -betragVergleich
        } else {
            betragVergleich
        }
    }

    operator fun unaryMinus(): Zahlungsmittel {
        if (this.istNull()) return this
        return Zahlungsmittel(!negativ,rohBetrag)
    }

    operator fun plus(other: Zahlungsmittel): Zahlungsmittel {
        if (this.istNull()) return other
        if (other.istNull()) return this

        if (this.negativ == other.negativ) {
            return baueZahlungsmittel(
                negativ = this.negativ,
                betrag = addiereBetrag(this.rohBetrag, other.rohBetrag)
            )
        }

        val vergleich = vergleicheBetrag(this.rohBetrag, other.rohBetrag)

        return when {
            vergleich == 0 -> Zahlungsmittel()

            vergleich > 0 -> baueZahlungsmittel(
                negativ = this.negativ,
                betrag = subtrahiereBetrag(
                    gross = this.rohBetrag,
                    klein = other.rohBetrag
                )
            )

            else -> baueZahlungsmittel(
                negativ = other.negativ,
                betrag = subtrahiereBetrag(
                    gross = other.rohBetrag,
                    klein = this.rohBetrag
                )
            )
        }
    }

    operator fun minus(other: Zahlungsmittel): Zahlungsmittel {
        return this + (-other)
    }

    operator fun times(other: Zahlungsmittel): Zahlungsmittel {
        return throw IllegalArgumentException("produkt von zwei Währungsbeträgen nicht erwertet")
    }

    operator fun times(other: Int): Zahlungsmittel {
        return this * other.toLong()
    }

    operator fun times(other: Long): Zahlungsmittel {
        if (this.istNull() || other == 0L) return Zahlungsmittel()

        val faktorNegativ = other < 0
        val faktorAbs = absLong(other)

        return baueZahlungsmittel(
            negativ = this.istNegativ() xor faktorNegativ,
            betrag = multipliziereBetragMitLong(this.rohBetrag, faktorAbs)
        )
    }

    operator fun times(other: Float): Zahlungsmittel {
        require(other.isFinite()) {
            "Float-Faktor muss endlich sein"
        }

        if (this.istNull() || other == 0f) return Zahlungsmittel()

        val bruch = floatAlsDezimalbruch(other)

        return (this * bruch.zaehler) / bruch.nenner
    }

    operator fun div(other: Zahlungsmittel): Float {
        require(!other.istNull()) {
            "Division durch 0"
        }

        if (this.istNull()) return 0f

        val betragQuotient = teileBetragAlsFloat(
            links = this.rohBetrag,
            rechts = other.rohBetrag
        )

        return if (this.istNegativ() xor other.istNegativ()) {
            -betragQuotient
        } else {
            betragQuotient
        }
    }

    operator fun div(other: Int): Zahlungsmittel {
        return this / other.toLong()
    }

    operator fun div(other: Long): Zahlungsmittel {
        require(other != 0L) {
            "Division durch 0"
        }

        if (this.istNull()) return Zahlungsmittel()

        val divisorNegativ = other < 0
        val divisorAbs = absLong(other)

        return baueZahlungsmittel(
            negativ = this.istNegativ() xor divisorNegativ,
            betrag = dividiereBetragDurchLong(this.rohBetrag, divisorAbs)
        )
    }

    operator fun div(other: Float): Zahlungsmittel {
        require(other.isFinite()) {
            "Float-Divisor muss endlich sein"
        }

        require(other != 0f) {
            "Division durch 0"
        }

        val bruch = floatAlsDezimalbruch(other)

        return (this * bruch.nenner) / bruch.zaehler
    }

    fun istNull(): Boolean = rohBetrag.isEmpty()
    fun istNegativ(): Boolean = negativ && !istNull()
    fun istPositiv(): Boolean = !istNegativ()

    fun speichereString(): String = (rohBetrag.map { it.toString() } + negativ.toString()).joinToString("/")

    fun erhaltePreisinflation(vorher: Zahlungsmittel): Float {
        require(!vorher.istNull()) {
            "Vorheriger Preis darf nicht 0 sein"
        }
        return this / vorher - 1
    }

    fun erhalteZins(zinssatz: Float): Zahlungsmittel {
        return this * (1 + zinssatz)
    }

    fun erhalteZinssatz(zins: Zahlungsmittel): Float {
        require(!this.istNull()) {
            "Ausgangsbetrag darf nicht 0 sein"
        }
        return zins / this
    }

    fun erhalteVerzinst(laufzeit: Int, zinssatz: Float): Zahlungsmittel {
        return this.erhalteZins(zinssatz) * laufzeit + this
    }

    fun vorzeichen(): Int = if (negativ) -1 else 1

    fun toIntOderNull(): Int {
        return toDoubleOderNull().toInt()
    }

    fun toDoubleOderNull(): Double {
        return rohBetrag.mapIndexed { idx, wert -> wert * BASIS.toDouble().pow(idx.toDouble()) }.sum() * vorzeichen()
    }
}

private fun addiereBetrag(
    links: List<Int>,
    rechts: List<Int>
): List<Int> {
    val maxSize = maxOf(links.size, rechts.size)
    val ergebnis = MutableList(maxSize) { 0 }
    var carry = 0L

    for (k in 0 until maxSize) {
        val summe =
            (links.getOrNull(k) ?: 0).toLong() +
                    (rechts.getOrNull(k) ?: 0).toLong() +
                    carry

        ergebnis[k] = (summe % BASIS).toInt()
        carry = summe / BASIS
    }

    while (carry > 0) {
        ergebnis += (carry % BASIS).toInt()
        carry /= BASIS
    }

    return ergebnis.dropLastWhile { it == 0 }
}
private fun subtrahiereBetrag(
    gross: List<Int>,
    klein: List<Int>
): List<Int> {
    require(vergleicheBetrag(gross, klein) >= 0) {
        "gross muss größer oder gleich klein sein"
    }

    val ergebnis = MutableList(gross.size) { 0 }
    var borrow = 0

    for (k in gross.indices) {
        var differenz =
            gross[k] -
                    (klein.getOrNull(k) ?: 0) -
                    borrow

        if (differenz < 0) {
            differenz += BASIS
            borrow = 1
        } else {
            borrow = 0
        }

        ergebnis[k] = differenz
    }

    require(borrow == 0) {
        "Interner Fehler: negativer Betrag bei subtrahiereBetrag"
    }

    return ergebnis.dropLastWhile { it == 0 }
}
private fun multipliziereBetrag(
    links: List<Int>,
    rechts: List<Int>
): List<Int> {
    if (links.isEmpty() || rechts.isEmpty()) {
        return emptyList()
    }

    val letzterIndex = links.lastIndex + rechts.lastIndex
    val ergebnis = MutableList(letzterIndex + 1) { 0 }
    var carry = 0L

    for (k in 0..letzterIndex) {
        var summe = carry

        val iMin = maxOf(0, k - rechts.lastIndex)
        val iMax = minOf(k, links.lastIndex)

        for (i in iMin..iMax) {
            val j = k - i
            summe += links[i].toLong() * rechts[j].toLong()
        }

        ergebnis[k] = (summe % BASIS).toInt()
        carry = summe / BASIS
    }

    while (carry > 0) {
        ergebnis += (carry % BASIS).toInt()
        carry /= BASIS
    }

    return ergebnis.dropLastWhile { it == 0 }
}
private fun multipliziereBetragMitLong(
    betrag: List<Int>,
    faktor: Long
): List<Int> {
    if (betrag.isEmpty() || faktor == 0L) {
        return emptyList()
    }

    require(faktor > 0) {
        "faktor muss positiv sein"
    }

    require(faktor <= Long.MAX_VALUE / BASIS) {
        "faktor ist zu groß"
    }

    val ergebnis = MutableList(betrag.size) { 0 }
    var carry = 0L

    for (k in betrag.indices) {
        val produkt = betrag[k].toLong() * faktor + carry

        ergebnis[k] = (produkt % BASIS).toInt()
        carry = produkt / BASIS
    }

    while (carry > 0) {
        ergebnis += (carry % BASIS).toInt()
        carry /= BASIS
    }

    return ergebnis.dropLastWhile { it == 0 }
}
private fun dividiereBetragDurchLong(
    betrag: List<Int>,
    divisor: Long
): List<Int> {
    require(divisor > 0) {
        "divisor muss positiv sein"
    }

    require(divisor <= Long.MAX_VALUE / BASIS) {
        "divisor ist zu groß"
    }

    if (betrag.isEmpty()) {
        return emptyList()
    }

    val ergebnis = MutableList(betrag.size) { 0 }
    var rest = 0L

    for (k in betrag.lastIndex downTo 0) {
        val wert = rest * BASIS + betrag[k]

        ergebnis[k] = (wert / divisor).toInt()
        rest = wert % divisor
    }

    return ergebnis.dropLastWhile { it == 0 }
}
private fun teileBetragAlsFloat(
    links: List<Int>,
    rechts: List<Int>
): Float {
    require(rechts.isNotEmpty()) {
        "Division durch 0"
    }

    if (links.isEmpty()) return 0f

    val linksMantisse = fuehrendeMantisse(links)
    val rechtsMantisse = fuehrendeMantisse(rechts)

    val quotient =
        linksMantisse.mantisse /
                rechtsMantisse.mantisse *
                Math.pow(
                    BASIS.toDouble(),
                    (linksMantisse.exponent - rechtsMantisse.exponent).toDouble()
                )

    return quotient.toFloat()
}

private data class Mantisse(
    val mantisse: Double,
    val exponent: Int
)

private fun fuehrendeMantisse(
    betrag: List<Int>
): Mantisse {
    val letzter = betrag.lastIndex

    /*
     * 5 Basis-1000-Blöcke entsprechen bis zu 15 Dezimalstellen.
     * Für Float ist das mehr als genug, weil Float selbst nur ungefähr
     * 7 Dezimalstellen sinnvoll trägt.
     */
    val ersterBenutzter = maxOf(0, letzter - 4)

    var mantisse = 0.0

    for (k in letzter downTo ersterBenutzter) {
        mantisse = mantisse * BASIS + betrag[k]
    }

    return Mantisse(
        mantisse = mantisse,
        exponent = ersterBenutzter
    )
}
private fun vergleicheBetrag(
    links: List<Int>,
    rechts: List<Int>
): Int {
    if (links.size != rechts.size) {
        return links.size.compareTo(rechts.size)
    }

    for (k in links.lastIndex downTo 0) {
        if (links[k] != rechts[k]) {
            return links[k].compareTo(rechts[k])
        }
    }

    return 0
}
private data class Dezimalbruch(
    val zaehler: Long,
    val nenner: Long
)

private fun floatAlsDezimalbruch(
    wert: Float
): Dezimalbruch {
    require(wert.isFinite()) {
        "Float muss endlich sein"
    }

    val decimal = BigDecimal(wert.toString()).stripTrailingZeros()
    val scale = maxOf(0, decimal.scale())

    val nenner = zehnHoch(scale)
    val zaehler = decimal.movePointRight(scale).longValueExact()

    val teiler = ggT(absLong(zaehler), nenner)

    return Dezimalbruch(
        zaehler = zaehler / teiler,
        nenner = nenner / teiler
    )
}
private fun zehnHoch(exponent: Int): Long {
    require(exponent >= 0) {
        "Exponent darf nicht negativ sein"
    }

    var ergebnis = 1L

    repeat(exponent) {
        require(ergebnis <= Long.MAX_VALUE / 10L) {
            "10^$exponent passt nicht in Long"
        }

        ergebnis *= 10L
    }

    return ergebnis
}

private fun ggT(
    aStart: Long,
    bStart: Long
): Long {
    var a = aStart
    var b = bStart

    while (b != 0L) {
        val rest = a % b
        a = b
        b = rest
    }

    return if (a == 0L) 1L else a
}

private fun absLong(value: Long): Long {
    require(value != Long.MIN_VALUE) {
        "Long.MIN_VALUE kann nicht positiv dargestellt werden"
    }

    return if (value < 0) -value else value
}
private fun baueZahlungsmittel(
    negativ: Boolean,
    betrag: List<Int>
): Zahlungsmittel {
    val normalisiert = betrag.dropLastWhile { it == 0 }

    return if (normalisiert.isEmpty()) {
        Zahlungsmittel()
    } else {
        Zahlungsmittel(negativ, normalisiert)
    }
}
