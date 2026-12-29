package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.Spielabschnitt
import java.math.BigInteger

internal fun Kapitelstand.reichRenoviert(direkterBankbau: Boolean = true) = reiche.keys.any { id ->
    hauptstadt(id)!=null && von(id).all { it.modern || direkterBankbau && it.primitiveBank }
}

data class Goldanteil(val auslandMg: Long, val gesamtMg: Long) {
    val bereit get() = gesamtMg>0 && auslandMg >= gesamtMg-auslandMg
    val anteil get() = if (gesamtMg==0L) 0.0 else auslandMg.toDouble()/gesamtMg
}

fun Kapitelstand.goldanteil() = Goldanteil(
    Math.addExact(Math.multiplyExact(gold.ausland,MG_PRO_KG),muenzamt?.auslandRestMg ?: 0L),
    Math.multiplyExact(gesamtgold(),MG_PRO_KG)
)

data class Fiatausblick(
    val bank: Long, val privat: Long, val foerderung: Long,
    val renoviert: Boolean, val preiseVollstaendig: Boolean,
    val anteil: Goldanteil? = null,
) {
    val ziel = mindestreserve(privat,foerderung)
    val fehlt = (ziel - bank.toBigInteger()).max(BigInteger.ZERO)
    val reserveProzent = (bank.toBigInteger()*100.toBigInteger()/ziel).min(100.toBigInteger()).toInt()
    val bereit get() = anteil?.bereit ?: (fehlt==BigInteger.ZERO && renoviert && preiseVollstaendig)
}

/** Momentaufnahme mit den bisher gebuchten Umsätzen der laufenden Runde. */
fun SpielZustand.fiatausblick(): Fiatausblick? {
    val k = kapitel ?: return null
    if (k.standard!=Standard.GOLDSTANDARD || alleinspiel || k.reiche.size<2 ||
        spielabschnitt!=Spielabschnitt.REGULAER || ergebnis!=null) return null
    val preise = marktpreise + k.handel.umsaetze.mapValues { it.value.preis() }
    return Fiatausblick(k.gold.bank,k.spielergold(),k.prognose(),k.reichRenoviert(),k.handel.reformpreis(preise)!=null,
        k.muenzamt?.let { k.goldanteil() })
}
