package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

@Serializable
enum class Goldereignis { ERRICHTET, INTEGRIERT, EROBERT, EROBERUNG_INTEGRIERT, ERSCHOEPFT }

@Serializable
data class Goldmeldung(val spieler: SpielerId, val grube: Int, val runde: Int, val art: Goldereignis,
                       val anschluss: Goldanschluss? = null, val feld: KartenFeld? = null,
                       @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
                       @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
                       val fund: Goldfund? = null)

/** Alle Reiche erhalten dieselbe Erstmeldung, auch nach dem ersten Förderzug des Besitzers. */
@Serializable
data class Goldfund(val rest: Int?, val leistung: Int) {
    val runden get() = rest?.let { (it+leistung-1)/leistung }
}

/** Wie bei Brandwegen nur die sichtbaren Gebäude und den damaligen Weg festhalten. */
@Serializable
data class Goldanschluss(val standort: Bau, val grube: Bau, val pfad: List<KartenEcke>,
    // Nur die tatsächlich vermittelnden Ritter, auch nach einem späteren Marsch.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val ritter: List<KartenEcke> = emptyList())

fun Kapitelstand.goldanschluss(welt: Spielkarte, grube: Bau, ort: Bau): Goldanschluss {
    val start=requireNotNull(ort.ecke)
    val fahrt=fahrten.find { it.nach==grube.id }
    val bruecke=when {
        standortring(grube)!=null -> null
        fahrt!=null -> handelsbruecken[fahrt.von]
        else -> ritterring(grube)
    }
    val etappen=generateSequence(bruecke) { it.vorher }.map { it.ritter }.toList().asReversed()
    val pfad=mutableListOf(start)
    for (ziel in etappen+grube) {
        val von=pfad.last()
        val teil=fahrten.find { it.nach==ziel.id && it.mittel==Fahrzeug.KUTSCHE && fahrtziel(it.von)?.besitzer==grube.besitzer }
        val weg=if (teil!=null) kutschenpfad(welt,teil) else welt.kutschenweg(von,ziel,emptySet())
        for (kante in weg) pfad+=if (kante.anfang==pfad.last()) kante.ende else kante.anfang
        if (ziel is Truppe && pfad.last()!=ziel.ecke) {
            pfad.clear()
            break
        }
    }
    val weg=pfad.takeIf { it.lastOrNull() in requireNotNull(grube.feld).ecken() }.orEmpty()
    return Goldanschluss(ort.kartenbild(),grube.kartenbild(),weg,etappen.map { it.ecke }.filter { it in weg })
}

internal fun Buchung.goldmeldung(grube: Int, art: Goldereignis, besitzer: SpielerId=s, ort: Bau?=null) {
    val bau=k.bau(grube)
    val fund = if (art==Goldereignis.ERRICHTET) k.goldfund(bau) else null
    val bericht=Goldmeldung(besitzer,grube,runde,art,ort?.let { k.goldanschluss(welt,bau,it) },bau.feld,fund)
    k=k.copy(reiche=k.reiche.mapValues { (_,r) -> r.copy(goldmeldungen=r.goldmeldungen+bericht) })
}
