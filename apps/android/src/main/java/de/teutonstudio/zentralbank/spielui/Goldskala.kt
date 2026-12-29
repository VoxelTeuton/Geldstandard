package de.teutonstudio.zentralbank.spielui

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.*

/** Volle Kilo bleiben auch bei größeren Einheiten genau ablesbar. */
internal fun Long.goldmenge(): String {
    val (teiler,einheit)=when {
        this>=1000 -> 1000L to "t"
        this>=50 -> 50L to "Ztr."
        else -> return "$this kg"
    }
    val menge=toBigDecimal().divide(teiler.toBigDecimal())
    return NumberFormat.getNumberInstance(Locale.GERMAN).format(menge)+" $einheit"
}

internal class Goldskala(maximum: Long, val logarithmisch: Boolean) {
    val marken=if (logarithmisch) logarithmischeMarken(maximum) else {
        val schritt=ceil(maximum/4.0).toLong().coerceAtLeast(1)
        val stufen=ceil(maximum.toDouble()/schritt).toInt().coerceIn(2,4)
        (0..stufen).map { it*schritt }
    }
    private val oben=marken.last().toDouble()

    // Ab 1 kg sind gleiche Faktoren gleich weit voneinander entfernt.
    // Unter der 1 bleibt ein eigener Streifen für Runden ohne Gold.
    fun hoehe(kg: Long): Float=when {
        kg<=0L -> 0f
        logarithmisch -> (.12+.88*ln(kg.toDouble())/ln(oben)).toFloat()
        else -> (kg/oben).toFloat()
    }

    private fun logarithmischeMarken(maximum: Long): List<Long> {
        val kandidaten=generateSequence(1L) { if (it<=Long.MAX_VALUE/10) it*10 else null }
            .flatMap { sequenceOf(it,2*it,5*it) } + Long.MAX_VALUE
        val oben=kandidaten.first { it>=maxOf(2L,maximum) }
        // Bei großen Beständen dünnen wir Zwischenmarken zugunsten der Lesbarkeit aus.
        val limit=ln(oben.toDouble())
        val abstand=limit/9
        val marken=mutableListOf(0L,1L)
        for (kg in kandidaten.drop(1).takeWhile { it<oben }) {
            val h=ln(kg.toDouble())
            if (h-ln(marken.last().toDouble())>=abstand && limit-h>=abstand) marken+=kg
        }
        return marken+oben
    }
}
