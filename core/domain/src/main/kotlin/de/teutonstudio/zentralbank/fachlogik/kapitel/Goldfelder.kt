package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.GOLDMINE
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** Im Boden verbliebenes Gold. Bereits gefördertes Grubengold gehört zum Weltbestand. */
@Serializable
data class Goldfeld(
    val feld: KartenFeld,
    val vorrat: Int?,
    val rest: Int? = vorrat,
    val erschlossen: Boolean = false,
) {
    init { require(if (vorrat==null) rest==null else vorrat>0 && rest!=null && rest in 0..vorrat) }
    val erschoepft get() = rest==0
    fun foerderung(leistung: Int) = minOf(leistung,rest ?: 1)
}

/** Vorlagen bleiben unverändert. Auch eine bewusst goldfreie Karte bleibt goldfrei. */
internal fun Spielkarte.mitGoldfeldern(plaetze: List<Startplatz>, zufall: Random): Spielkarte {
    val bisher = vorkommen.count { it.art==VorkommensArt.GOLD }
    if (bisher==0) return this
    val gesperrt = spezialfelder.flatMapTo(hashSetOf()) { it.positionen }
    fun frei(f: KartenFeld) = f in landNachPosition && f !in gesperrt && vorkommenAn(f)==null
    val neu = linkedSetOf<KartenFeld>()
    val ziel = bisher*3
    // Einen Teil in Kutschenreichweite möglicher Startmärkte verteilen.
    for (platz in plaetze) {
        if (neu.size>=ziel) break
        val innen = ringFelder(platz.ecke).toSet()
        val aussen = benachbarteEcken(platz.ecke).flatMap(::ringFelder).distinct()
            .filter { it !in innen && it !in neu && frei(it) }
        aussen.randomOrNull(zufall)?.let(neu::add)
    }
    val frei = landNachPosition.keys.filter { frei(it) && it !in neu }
    neu.addAll(frei.shuffled(zufall).take(ziel-neu.size))
    return copy(formatVersion=AKTUELLE_KARTEN_FORMAT_VERSION,
        vorkommen=vorkommen+neu.map { RohstoffVorkommen(it,VorkommensArt.GOLD) })
}

internal fun Spielkarte.goldfelder(zufall: Random): List<Goldfeld> {
    val felder = vorkommen.filter { it.art==VorkommensArt.GOLD }.shuffled(zufall)
    val dauerquellen = ((felder.size+10)/20).coerceAtLeast(if (felder.size>=2) 1 else 0)
    val adern = (felder.size*3+5)/10
    return felder.mapIndexed { i,v ->
        val kg = when {
            i<dauerquellen -> null
            i<dauerquellen+adern -> zufall.nextInt(25,41)
            else -> zufall.nextInt(10,16)
        }
        Goldfeld(v.position,kg)
    }
}

fun Kapitelstand.goldErschoepft(feld: KartenFeld) = feld in erschoepfteGoldfelder

internal fun Kapitelstand.hatErschoepfteFelder() = erschoepfteGoldfelder.isNotEmpty()

fun Kapitelstand.goldfeld(b: Bau): Goldfeld? =
    if (b.typ!=GOLDMINE || b.imBau) null else goldfelder?.find { it.erschlossen && it.feld==b.feld }

/** Volle Leistung einschließlich Ringbonus, auch für die Dauerangabe einer pausierten Grube. */
internal fun Kapitelstand.goldleistung(b: Bau): Int {
    val ort = zugang(b)?.takeUnless { it.imBau }
    return (ort?.faktor(b) ?: 1) * b.goldVorOrt()
}

fun Kapitelstand.goldfund(b: Bau) = goldfeld(b)?.let { Goldfund(it.rest, goldleistung(b)) }

internal fun Buchung.erschliesseGoldfelder(neu: List<Bau>) {
    val felder = k.goldfelder ?: return
    if (neu.isEmpty()) return
    k = k.copy(goldfelder=felder.map { f ->
        if (neu.any { it.feld==f.feld }) f.copy(erschlossen=true) else f
    })
    for (b in neu) goldmeldung(b.id,Goldereignis.ERRICHTET,b.besitzer)
}

internal fun Buchung.foerdereGold(b: Bau, kg: Int) {
    val feld = k.goldfeld(b)
    if (feld?.rest!=null) {
        val neu = feld.copy(rest=feld.rest-kg)
        k = k.copy(goldfelder=requireNotNull(k.goldfelder).map { if (it==feld) neu else it })
        if (!feld.erschoepft && neu.erschoepft) goldmeldung(b.id,Goldereignis.ERSCHOEPFT,b.besitzer)
    }
    gold(gold.copy(foerderung=gold.foerderung+kg))
}
