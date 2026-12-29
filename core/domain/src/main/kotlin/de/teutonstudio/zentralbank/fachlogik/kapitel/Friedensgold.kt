package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.GOLD
import kotlinx.serialization.Serializable

/** Gold steht für bestehende Spielstände separat in kg. Alle Mengen gelten je Runde. */
@Serializable
data class Goldauflage(
    val zahler: SpielerId, val kg: Int, val runden: Int,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val waren: Map<Rohstoff,Int> = emptyMap(),
) {
    val gesamt get() = kg.toLong()*runden
    val posten get() = if (kg>0) waren+(GOLD to kg) else waren
}

@Serializable
data class Friedenslieferung(
    val id: Int, val auflage: Goldauflage, val empfaenger: SpielerId,
    val rest: Int = auflage.runden, val rueckstand: Long = 0,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val warenrueckstand: Map<Rohstoff,Long> = emptyMap(),
) {
    fun rueckstand(w: Rohstoff) = if (w==GOLD) rueckstand else warenrueckstand.getOrDefault(w,0L)
    fun offen(w: Rohstoff, runden: Int=rest): Long {
        val rate = if (w==GOLD) auflage.kg else auflage.waren.getOrDefault(w,0)
        return rueckstand(w)+minOf(rest,runden).toLong()*rate
    }
    val faellig get() = offen(GOLD,1)
    val offen get() = offen(GOLD)
}

/** Kein doppelter Ansatz für Zwischenprodukte, keine Lagerbewegungen oder Tauschgeschäfte. */
internal fun Zugabrechnung.nettoertrag(mitDefiziten: Boolean = false): Map<Rohstoff,Int> {
    val bilanz = mutableMapOf<Rohstoff,Int>()
    for (laeufe in rezepte.values) for (lauf in laeufe) {
        for ((w,n) in lauf.ertrag) bilanz[w]=bilanz.getOrDefault(w,0)+n
        for ((w,n) in lauf.verbrauch) bilanz[w]=bilanz.getOrDefault(w,0)-n
    }
    return if (mitDefiziten) bilanz else bilanz.filterValues { it>0 }
}

private fun Bau.tresorgold(id: SpielerId) =
    if (!zerstoert && !modern && typ==BauteilTyp.GESCHAEFTSBANK) einlagen.getOrDefault(id,0) else 0

fun Kapitelstand.goldvorrat(id: SpielerId): Long = reiche.getValue(id).ueberhang.toLong() +
    bauten.sumOf { b ->
        val lager = if (b.besitzer==id && !b.zerstoert) b.bestand(GOLD) else 0
        lager.toLong()+b.tresorgold(id)
    }

data class Friedenslast(
    val zuege: Int, val vorrat: Long, val ertrag: Bruch, val goldwert: Bruch,
    val foerderung: Bruch, val ohneKurs: Set<Rohstoff>, val anteil: Bruch?,
)

/** Der Vorrat steht über die Laufzeit genau einmal zur Verfügung. 1 Goldmark entspricht 1 kg. */
fun SpielZustand.friedenslast(rate: Goldauflage): Friedenslast {
    val k = requireNotNull(kapitel)
    val ertraege = k.reiche.getValue(rate.zahler).ertraege
    val kurse = if (k.standard==Standard.ROHSTOFF) k.handel.goldpreise()
        else marktpreise.filterValues { it>Geld.NULL }.mapValues { Bruch.von(it.value.centWert,100.toBigInteger()) } +
            (GOLD to Bruch.von(1))
    val vorrat = k.goldvorrat(rate.zahler)
    val teiler = Bruch.von(ertraege.size.coerceAtLeast(1).toLong())
    val offen = linkedSetOf<Rohstoff>()
    var wert = Bruch.von(0)
    var menge = 0L
    var gold = 0L
    for (runde in ertraege) for ((w,n) in runde) {
        menge+=n
        if (w==GOLD) gold+=n
        val kurs = kurse[w]
        if (kurs==null) offen+=w else wert+=kurs*Bruch.von(n.toLong())
    }
    val mittel = wert/teiler
    val basis = Bruch.von(vorrat)+mittel*Bruch.von(rate.runden.toLong())
    val anteil = if (basis>Bruch.von(0)) Bruch.von(rate.gesamt)*Bruch.von(100)/basis else null
    return Friedenslast(ertraege.size,vorrat,Bruch.von(menge)/teiler,mittel,Bruch.von(gold)/teiler,offen,anteil)
}

fun Kapitelstand.faelligesGold(id: SpielerId) = lieferungen.filter { it.auflage.zahler==id }.sumOf { it.faellig }

/** Vorrat und mittlerer Ertrag je Ware, unabhängig von verfügbaren Tauschkursen. */
fun Kapitelstand.lieferprognose(rate: Goldauflage) = lieferprognose(rate.zahler,rate.posten.keys,rate.runden)

fun Kapitelstand.lieferprognose(zahler: SpielerId, waren: Collection<Rohstoff>, runden: Int): Map<Rohstoff,Bruch> {
    val ertraege=reiche.getValue(zahler).ertraege
    val lager=lager(zahler,null)
    return waren.associateWith { w ->
        val bestand=if (w==GOLD) goldvorrat(zahler) else lager.sumOf { it.bestand(w).toLong() }
        val ertrag=ertraege.sumOf { it.getOrDefault(w,0).toLong() }
        Bruch.von(bestand)+Bruch.von(ertrag,ertraege.size.coerceAtLeast(1).toLong())*Bruch.von(runden.toLong())
    }
}

private fun Buchung.liefereWaren(v: Friedenslieferung): Map<Rohstoff,Int> {
    if (v.auflage.waren.isEmpty()) return emptyMap()
    val vorrat=bestaende(v.auflage.waren.keys,null)
    // Feste Reihenfolge, auch wenn ein Spielstand die Schlüssel anders sortiert.
    return v.auflage.waren.keys.sorted().associateWith { w ->
        val ziel=lager(v.empfaenger,null)
        val platz=when {
            ziel.isEmpty() -> 0
            lagerpruefungAmEnde -> Int.MAX_VALUE-k.von(v.empfaenger).sumOf { it.bestand(w) }
            else -> ziel.sumOf { it.platz-it.lager.values.sum() }
        }
        val n=minOf(v.offen(w,1),vorrat.getValue(w).toLong(),platz.toLong()).toInt()
        if (n>0) {
            entnehme(w,n,null)
            liefere(w,n,v.empfaenger)
        }
        n
    }
}

/** Nach den bereits gebundenen Erträgen abrechnen. Kein Kredit und kein Gold aus unverbundenen Gruben. */
internal fun Buchung.friedensraten(protokoll: Zugabrechnung?) {
    if (k.lieferungen.isEmpty() || standard==Standard.FIAT) return
    val weiter = k.lieferungen.mapNotNull { v ->
        if (v.auflage.zahler!=s) return@mapNotNull v
        val kg = minOf(v.faellig,k.goldvorrat(s),Int.MAX_VALUE.toLong()).toInt()
        protokoll?.goldraten?.put(v.id,kg)
        if (kg>0) {
            val frei = reich.ueberhang.toLong() + eigene.filterNot { it.zerstoert }.sumOf { it.bestand(GOLD).toLong() }
            val ausLager = minOf(frei,kg.toLong()).toInt()
            if (ausLager>0) ware(GOLD,-ausLager)
            var rest=kg-ausLager
            for (b in k.bauten) {
                if (rest==0) break
                val n=minOf(rest,b.tresorgold(s))
                if (n==0) continue
                aendere(b.copy(einlagen=b.einlagen+(s to b.tresorgold(s)-n)))
                rest-=n
            }
            check(rest==0)
            val platz = lager(v.empfaenger,null).sumOf { (it.platz-it.lager.values.sum()).coerceAtLeast(0) }
            val transfer = minOf(kg,platz)
            if (transfer>0) ware(GOLD,transfer,v.empfaenger)
            if (transfer<kg) {
                val r = k.reiche.getValue(v.empfaenger)
                reich(r.copy(ueberhang=Math.addExact(r.ueberhang,kg-transfer)),v.empfaenger)
            }
        }
        val geliefert=liefereWaren(v)
        if (geliefert.isNotEmpty()) protokoll?.warenraten?.put(v.id,geliefert)
        val rest=geliefert.mapValues { (w,n) -> v.offen(w,1)-n }.filterValues { it>0 }
        val neu = v.copy(rest=(v.rest-1).coerceAtLeast(0),rueckstand=v.faellig-kg,warenrueckstand=rest)
        neu.takeIf { it.rest>0 || it.rueckstand>0 || rest.isNotEmpty() }
    }
    k=k.copy(lieferungen=weiter)
}
