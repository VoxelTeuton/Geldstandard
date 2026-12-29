package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

@Serializable
data class AnleiheAusgabe(val runde: Int, val standard: Standard, val zahlungen: List<AnleiheZahlung> = emptyList())

@Serializable
data class AnleiheZahlung(val runde: Int, val standard: Standard, val betrag: Geld, val tilgung: Boolean, val goldKg: Int = 0)

/** Laufende Verträge bleiben im Register. Nach Tilgung belegen sie keinen Bankplatz mehr. */
fun Kapitelstand.anleihenarchiv(wer: SpielerId): List<Schuld> =
    (schulden + getilgteAnleihen).filter { it.ausgabe!=null && (it.von==wer || it.an==wer) }
        .sortedByDescending { it.id }

internal fun Schuld.mitZahlung(zahlung: AnleiheZahlung): Schuld {
    val papier = ausgabe ?: return this
    return copy(ausgabe=papier.copy(zahlungen=papier.zahlungen+zahlung),inVerzug=false)
}

/** Nur die Sicherheiten werden zu Zugbeginn festgeschrieben. Verträge zählen immer live. */
@Serializable
data class Kreditbasis(val sachwert: Geld, val forderungswert: Geld, val ertrag: Geld, val guthaben: Geld) {
    val marktwert get() = sachwert + forderungswert
}

enum class Bonitaet(val titel: String, val anrechnung: Int, val aufschlagBp: Int) {
    SEHR_GUT("Sehr gut",90,50), GUT("Gut",75,100), MITTEL("Mittel",50,200),
    KRITISCH("Kritisch",20,400), GESPERRT("Gesperrt",0,0)
}

data class Schuldenregister(
    val basis: Kreditbasis, val privat: Geld, val banken: Geld, val rundenzins: Geld,
    val schuldendienst: Geld, val faellig: Geld, val zinsreserve: Geld,
    val ausfaelle: Int, val inVerzug: Boolean,
) {
    val gesamt get() = privat + banken
    val bonitaet get() = einstufung(basis.marktwert,gesamt,inVerzug,ausfaelle)
    val einzelgrenze get() = basis.marktwert.geteiltDurch(10)
    val spielraum get() = maxOf(Geld.NULL,(basis.marktwert*4).geteiltDurch(10)-gesamt)
    val budget get() = maxOf(Geld.NULL,basis.ertrag.geteiltDurch(2)-schuldendienst)
}

private fun einstufung(wert: Geld, schuld: Geld, verzug: Boolean, ausfaelle: Int): Bonitaet {
    if (verzug || wert<=Geld.NULL || schuld*10>wert*4) return Bonitaet.GESPERRT
    val stufe=when {
        schuld*10<wert -> 0
        schuld*10<wert*2 -> 1
        schuld*10<wert*3 -> 2
        else -> 3
    }
    return Bonitaet.entries[minOf(3,stufe+minOf(3,ausfaelle))]
}

internal fun Buchung.betriebsertrag(bilanz: Zugabrechnung): Map<Rohstoff,Int> {
    val waren=bilanz.nettoertrag(mitDefiziten=true).toMutableMap()
    fun abzug(w: Rohstoff, n: Int) { waren[w]=waren.getOrDefault(w,0)-n }
    for ((id,versorgt) in bilanz.versorgung) {
        if (versorgt) for ((w,n) in standortkosten.getValue(id).bedarf) abzug(w,n)
    }
    abzug(Rohstoff.DIESEL,bilanz.diesel.values.sum())
    return waren.filterValues { it!=0 }
}

private fun SpielZustand.warenwert(waren: Map<Rohstoff,Int>) =
    waren.entries.fold(Geld.NULL) { summe,(w,n) -> summe+marktpreise.getOrDefault(w,Geld.NULL)*n }

private fun SpielZustand.sachwert(id: SpielerId) = requireNotNull(kapitel).von(id)
    .filterNot { it.zerstoert || it.imBau }
    .fold(Geld.NULL) { summe,b -> summe+warenwert(b.baukosten()) }

fun SpielZustand.vertragswert(d: Schuld, betrag: Geld = d.betrag): Geld =
    if (d.inGold && kapitel?.standard==Standard.FIAT)
        Geld.cent(betrag.centWert*marktpreise.getValue(Rohstoff.GOLD).centWert/100.toBigInteger())
    else betrag

private fun SpielZustand.nennwert(vertraege: List<Schuld>) =
    vertraege.fold(Geld.NULL) { summe,d -> summe+vertragswert(d) }

internal fun SpielZustand.kreditbasis(id: SpielerId): Kreditbasis {
    val k=requireNotNull(kapitel)
    k.bauverlauf?.anfang?.let { return copy(kapitel=it).kreditbasis(id) }
    val ertraege=k.reiche.getValue(id).ertraege.takeLast(5)
    val ertrag=ertraege.fold(Geld.NULL) { summe,waren -> summe+warenwert(waren) }
        .geteiltDurch(maxOf(1,ertraege.size))
    var wert=Geld.NULL
    // Keine rekursive Besicherung durch Forderungsketten. Für das Gegenüber zählt nur Sachvermögen.
    for ((partner,ansprueche) in k.schulden.filter { it.an==id }.groupBy { it.von }) {
        if (partner in ausgeschiedeneSpieler) continue
        val reich=k.reiche[partner] ?: continue
        val netto=nennwert(ansprueche)-nennwert(k.schulden.filter { it.von==id && it.an==partner })
        if (netto<=Geld.NULL) continue
        val schulden=k.schulden.filter { it.von==partner }
        val stufe=einstufung(sachwert(partner),nennwert(schulden),schulden.any { it.inVerzug },reich.zahlungsausfaelle)
        wert+=(netto*stufe.anrechnung).geteiltDurch(100)
    }
    return Kreditbasis(sachwert(id),wert,ertrag,spieler.first { it.id==id }.geldkonto)
}

internal fun Geld.aufgerundet(teiler: Int) = (this+Geld.cent(teiler-1L)).geteiltDurch(teiler)
internal fun Geld.zins(bp: Int) = (this*bp).aufgerundet(10000)
val Schuld.rundenzins get() = if (naechsterZins==null) Geld.NULL else betrag.zins(zinsBp)

private fun Schuld.offeneZinsen(runde: Int): Geld {
    val ab=naechsterZins ?: return Geld.NULL
    return rundenzins*maxOf(0,minOf(runde,faellig)-ab+1)
}

fun Geld.mitEinmalzins(zinsBp: Int) = (this*(10000+zinsBp)).geteiltDurch(10000)

/** Vertragseinheit, bei alten Goldkrediten kg in Hundertsteln. Nur künftige Zinsen entfallen. */
fun Schuld.tilgungsbetrag(runde: Int) = if (naechsterZins==null) betrag.mitEinmalzins(zinsBp)
    else betrag+offeneZinsen(runde)

fun SpielZustand.schuldenregister(id: SpielerId): Schuldenregister {
    val k=requireNotNull(kapitel)
    val reich=k.reiche.getValue(id)
    val basis=reich.kreditbasis ?: kreditbasis(id)
    val alle=k.schulden.filter { it.von==id }
    val (privat,banken)=alle.partition { it.an!=null }
    var dienst=Geld.NULL
    var faellig=Geld.NULL
    // Neue Auszahlungen im selben Zug erhöhen die Zinsreserve nicht.
    var reserve=minOf(basis.guthaben,spieler.first { it.id==id }.geldkonto)
    var zins=Geld.NULL
    for (d in alle) {
        val tilgung=vertragswert(d,d.tilgungsbetrag(rundenzähler))
        val rest=maxOf(1,d.faellig-rundenzähler)
        zins+=d.rundenzins
        // Rücklage für die endfällige Tilgung. Private Einmalzinsen sind Teil des Endbetrags.
        dienst+=if (d.faellig<=rundenzähler) tilgung
            else if (d.naechsterZins==null) tilgung.aufgerundet(rest)
            else d.betrag.aufgerundet(rest)+d.rundenzins
        val jetzt=if (d.faellig<=rundenzähler) tilgung else d.offeneZinsen(rundenzähler)
        faellig+=jetzt
        reserve-=jetzt
        if (d.faellig>rundenzähler) {
            reserve-=if (d.naechsterZins==null) tilgung-vertragswert(d) else d.rundenzins*rest
        }
    }
    return Schuldenregister(basis,nennwert(privat),nennwert(banken),zins,dienst,faellig,maxOf(Geld.NULL,reserve),
        reich.zahlungsausfaelle,alle.any { it.inVerzug })
}

/** Nur die tatsächliche Abrechnung vermerkt Ausfälle. Der Vertrag bleibt bis zur Zahlung bestehen. */
internal fun Buchung.schuldendienst() {
    val eigene=k.schulden.filter { it.von==s }
    // Im Goldstandard die bisherige Buchungsreihenfolge und Sachkredite beibehalten.
    for (d in if (standard==Standard.FIAT) eigene.sortedBy { it.faellig } else eigene) {
        val ende=d.faellig<=runde
        if (standard==Standard.GOLDSTANDARD && d.inGold) {
            if (ende) handeln(Auftrag(Vorgang.TILGEN,d.id))
            continue
        }
        val betrag=if (ende) z.vertragswert(d,d.tilgungsbetrag(runde)) else d.offeneZinsen(runde)
        if (!ende && betrag.istNull()) continue
        if (z.spieler.first { it.id==s }.geldkonto<betrag) {
            if (!d.inVerzug) {
                reich(reich.copy(zahlungsausfaelle=reich.zahlungsausfaelle+1))
                k=k.copy(schulden=k.schulden.map { if (it==d) d.copy(inVerzug=true) else it })
            }
        } else if (ende) handeln(Auftrag(Vorgang.TILGEN,d.id))
        else {
            geld(s,-betrag)
            z=z.copy(bankkonto=z.bankkonto+betrag)
            val bezahlt=d.copy(naechsterZins=runde+1,inVerzug=false)
                .mitZahlung(AnleiheZahlung(runde,standard,betrag,tilgung=false))
            k=k.copy(schulden=k.schulden.map { if (it==d) bezahlt else it })
        }
    }
}
