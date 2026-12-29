package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*

internal fun Kapitelstand.gesamtgold() = spielergold() + gold.ausland + gold.bank

internal fun Bau.goldVorOrt() = typ.ertrag.getValue(Rohstoff.GOLD) * if (modern) 2 else 1

fun SpielZustand.fehlendeGoldkurse(): List<Rohstoff> {
    val buch = requireNotNull(kapitel).handel
    val kurse = buch.aktualisieren(rundenzähler,zugStatus?.zugId ?: 0L,true).goldpreise()
    return grundwaren-kurse.keys
}

data class Goldausblick(
    val mittel: Bruch?,
    val messwerte: Int,
    val fehlendeWaren: List<Rohstoff>,
    val rundenBisGrenze: Int?,
    val foerderungProRunde: Long,
    val ausstehend: Map<SpielerId,Long> = emptyMap(),
    val vorabGeliefert: Long = 0,
    val foerderverlauf: List<Long> = emptyList(),
    val erschliessungOffen: Boolean = false,
) {
    /** Bestand zu Beginn jeder Folgerunde bis einschließlich der Zielrunde.
     * Der aktuelle Bestand enthält bereits gebuchte Erträge und alle Steggeschäfte. */
    fun folgerunden(bestand: Long): List<Goldwerte> {
        val anzahl = rundenBisGrenze ?: return emptyList()
        var anfang = bestand + ausstehend.values.sum() - vorabGeliefert
        return List(anzahl) { i ->
            val kg = foerderverlauf.getOrElse(i) { foerderungProRunde }
            Goldwerte(anfang,kg).also { anfang += kg }
        }
    }

    // Bei genau 1 % ist das Ziel noch nicht erreicht.
    val fortschritt: Int get() = when {
        mittel==null -> 0
        mittel<goldgrenze -> 100
        else -> (goldgrenze / mittel * Bruch.von(100)).let { (it.z / it.n).toInt().coerceAtMost(99) }
    }
}

/** Die laufende Runde zählt mit. Gebuchte Importe stecken bereits im Bestand,
 * zukünftige Geschäfte und neue Gruben werden nicht unterstellt. */
fun SpielZustand.goldausblick(plan: KapitelZugplan): Goldausblick? {
    val k = kapitel ?: return null
    if (k.standard!=Standard.ROHSTOFF || alleinspiel || k.reiche.size<2 ||
        spielabschnitt!=Spielabschnitt.REGULAER || ergebnis!=null) return null
    val aktiv = requireNotNull(aktiverSpieler)
    val danach = spieler.dropWhile { it.id!=aktiv }.drop(1).map { it.id }.toSet()
    // Eine noch ausstehende Nullförderung ist ebenfalls eine Prognose.
    val ausstehend = danach.filter { it in k.reiche }.associateWith { 0L }.toMutableMap()
    ausstehend[aktiv] = plan.goldfoerderung
    val quellen = mutableListOf<Foerderplan>()
    val gruben = k.bauten.count { it.typ==BauteilTyp.GOLDMINE && k.goldfeld(it)?.erschoepft!=true }
    var offenBisErschliessung = false
    for (b in k.bauten) {
        if (b.typ!=BauteilTyp.GOLDMINE || k.goldfeld(b)?.erschoepft==true || b.zerstoert || b.pausiert || b.besitzer !in k.reiche) continue
        if (b.imBau && k.goldfelder!=null) {
            offenBisErschliessung = true
            continue
        }
        val ort = k.zugang(b)
        if (ort!=null && !ort.imBau && !(plan.versorgung[ort.id] ?: ort.versorgt)) continue
        // Auch die unverbundene Goldgrube fördert. Ein Neubau startet erst nächste Runde.
        val kg = k.laufzahl(if (b.imBau) b.copy(imBau=false) else b).toLong()
        val feld = k.goldfeld(b)
        if (!b.imBau && b.besitzer in danach)
            ausstehend[b.besitzer] = ausstehend.getOrDefault(b.besitzer,0L)+kg
        // Für frühere Spieler ist die Förderung schon vom Feld abgebucht.
        val rest = when (b.besitzer) {
            aktiv -> plan.goldreste[b.id] ?: feld?.rest
            in danach -> feld?.rest?.minus(kg.toInt())
            else -> feld?.rest
        }
        quellen.add(Foerderplan(kg,rest))
    }
    // Eine Lieferung aus der laufenden Förderung steht beim Empfänger bereits
    // im Bestand. Beim Zugende wird diese Bindung aus dem Ertrag bezahlt.
    val geliefert = k.reiche.getValue(aktiv).vorgemerkt.filter { it.ware==Rohstoff.GOLD }.sumOf { it.menge.toLong() }
    val verlauf = mutableListOf<Long>()
    val kuenftig = quellen.sumOf { it.ertrag(0) }
    val alleErfasst = if (gruben==0) k.hatErschoepfteFelder() else quellen.size==gruben
    val rest = when {
        plan.hinweis!=null || offenBisErschliessung -> null
        k.goldfelder==null -> k.gold.restlicheRunden(k.gesamtgold()-geliefert,ausstehend.values.sum(),kuenftig)
        else -> k.gold.bisGold(k.gesamtgold()-geliefert,ausstehend.values.sum(),quellen,alleErfasst,verlauf)
    }
    return Goldausblick(k.gold.mittel,k.gold.proben.size,fehlendeGoldkurse(),rest,kuenftig,
        if (plan.hinweis==null) ausstehend else emptyMap(),vorabGeliefert=geliefert,
        foerderverlauf=verlauf,erschliessungOffen=offenBisErschliessung)
}

private data class Foerderplan(val leistung: Long, val rest: Int?) {
    fun ertrag(i: Int) = if (rest==null) leistung else (rest-i*leistung).coerceIn(0L,leistung)
}

private fun Goldbilanz.bisGold(bestand: Long, offen: Long, quellen: List<Foerderplan>,
                              alleErfasst: Boolean, verlauf: MutableList<Long>): Int? {
    // Pausen und Ausfälle dürfen keine Nullproben erzeugen.
    val endlich = alleErfasst && quellen.all { it.rest!=null && (it.rest==0 || it.leistung>0) }
    var bilanz = copy(foerderung=foerderung+offen).messen(bestand+offen,endlich && quellen.all { it.rest==0 })
    while (true) {
        val kg = quellen.sumOf { it.ertrag(verlauf.size) }
        verlauf.add(kg)
        if ((bilanz.mittel ?: goldgrenze)<goldgrenze) return verlauf.size
        if (kg==0L && (!endlich || bilanz.anfang==0L)) return null
        bilanz = bilanz.copy(foerderung=kg).messen(bilanz.anfang+kg,endlich && kg==0L)
    }
}

internal fun Goldbilanz.restlicheRunden(bestand: Long, offen: Long, kuenftig: Long): Int? {
    var bilanz = copy(foerderung=foerderung+offen).messen(bestand+offen)
    var runden = 1
    // Zunächst die alten Messwerte mit derselben Rechnung wie am Rundenende verdrängen.
    while (bilanz.mittel?.let { it<goldgrenze }!=true) {
        if (kuenftig==0L) return null
        if (runden==6) {
            // Nun stammen alle fünf Proben aus der konstanten Förderung. Solange selbst
            // die jüngste Probe >= 1 % ist, kann auch der Mittelwert nicht darunter liegen.
            val sprung = (100L-bilanz.anfang/kuenftig).coerceAtLeast(0).toInt()
            if (sprung>5) {
                bilanz = bilanz.copy(anfang=bilanz.anfang+(sprung-5)*kuenftig,proben=emptyList())
                runden += sprung-5
            }
        }
        bilanz = bilanz.copy(foerderung=kuenftig).messen(bilanz.anfang+kuenftig)
        runden++
    }
    return runden
}
