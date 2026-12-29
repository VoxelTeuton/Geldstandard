package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.GOLD
import kotlinx.serialization.Serializable
import java.math.BigInteger

const val MG_PRO_KG = 1_000_000L
private const val REIN = 10_000L // Milligramm pro Hundertstel Goldmark

@Serializable
data class Praegung(val runde: Int, val mgProCent: Long = REIN) {
    init { require(mgProCent in 1..REIN) }
    val muster get() = runde % 6
    fun feingold(betrag: Geld) = Math.multiplyExact(betrag.cent, mgProCent)
    fun ausbeute(mg: Long) = Geld.cent(mg / mgProCent)
}

@Serializable
data class Geldbeutel(val muenzen: Map<Int,Geld> = emptyMap(), val restMg: Long = 0) {
    fun bestand(runde: Int) = muenzen[runde] ?: Geld.NULL
    fun buchen(runde: Int, delta: Geld): Geldbeutel {
        val neu = bestand(runde) + delta
        require(neu >= Geld.NULL) { "Zu wenige Münzen aus dieser Runde." }
        return copy(muenzen=if (neu.istNull()) muenzen-runde else muenzen+(runde to neu))
    }
    fun praegen(p: Praegung, kg: Long): Geldbeutel {
        val mg = Math.addExact(restMg, Math.multiplyExact(kg,MG_PRO_KG))
        return buchen(p.runde,p.ausbeute(mg)).copy(restMg=mg % p.mgProCent)
    }
    fun wert() = muenzen.values.fold(Geld.NULL,Geld::plus)
}

@Serializable
data class Muenzamt(
    val praegungen: List<Praegung>,
    val beutel: Map<SpielerId,Geldbeutel> = emptyMap(),
    val ausland: Geldbeutel = Geldbeutel(),
    // Volle kg stehen in Goldbilanz.ausland. Der Bruchteil steckt noch in Goldbilanz.bank.
    val auslandRestMg: Long = 0,
    // Die WLAN-Vorschau kennt nur den eigenen Beutel. Der Host bucht stets mit allen Prägungen.
    val sicht: SpielerId? = null,
) {
    val aktuell get() = praegungen.last()
    fun beutel(id: SpielerId?) = if (id==null) ausland else beutel[id] ?: Geldbeutel()
    fun mitBeutel(id: SpielerId?, neu: Geldbeutel) =
        if (id==null) copy(ausland=neu) else copy(beutel=beutel+(id to neu))

    fun feingold(beutel: Geldbeutel) = beutel.muenzen.entries.fold(beutel.restMg) { summe,(runde,wert) ->
        Math.addExact(summe,praegungen.first { it.runde==runde }.feingold(wert))
    }

    /** Neueste Stücke zuerst. Auch das Wechselgeld behält seine Prägung. */
    fun zahlen(von: SpielerId?, an: SpielerId?, betrag: Geld): Pair<Muenzamt,Long> {
        require(von!=an && betrag>=Geld.NULL)
        var quelle = beutel(von)
        var ziel = beutel(an)
        var offen = betrag
        var mg = 0L
        for (runde in quelle.muenzen.keys.sortedDescending()) {
            if (offen.istNull()) break
            val teil = minOf(offen,quelle.bestand(runde))
            quelle = quelle.buchen(runde,-teil)
            ziel = ziel.buchen(runde,teil)
            mg = Math.addExact(mg,praegungen.first { it.runde==runde }.feingold(teil))
            offen -= teil
        }
        require(offen.istNull()) { "Guthaben reicht nicht aus." }
        return mitBeutel(von,quelle).mitBeutel(an,ziel) to mg
    }

    /** Ziel ist der ursprüngliche Feingoldpreis des festen Warenkorbs.
     * Bei fallenden Preisen bleibt der bisherige Feingehalt bestehen. */
    fun folgerunde(runde: Int, buch: Tauschbuch, preise: Map<Rohstoff,Geld>): Muenzamt {
        fun kosten(kurse: Map<Rohstoff,Geld>) = buch.volumen.entries.fold(BigInteger.ZERO) { summe,(w,n) ->
            summe + (kurse[w]?.centWert ?: BigInteger.ZERO)*n.toBigInteger()
        }
        val basis = kosten(buch.startpreise)
        val heute = kosten(preise)
        val bisher = aktuell.mgProCent
        val ziel = if (heute.signum()>0 && basis.signum()>0)
            ((basis*REIN.toBigInteger()+heute/2.toBigInteger())/heute)
                .coerceIn(BigInteger.ONE,bisher.toBigInteger()).toLong() else bisher
        return copy(praegungen=praegungen+Praegung(runde,ziel))
    }
}

fun Kapitelstand.kipper(id: SpielerId) = von(id).filter {
    it.primitiveBank && !it.zerstoert && !it.imBau && zugang(it)?.versorgt==true
}

internal fun Buchung.praegen(id: SpielerId, kg: Long) {
    val amt = requireNotNull(k.muenzamt)
    require(standard==Standard.GOLDSTANDARD && kg>=0)
    val alt = amt.beutel(id)
    val neu = alt.praegen(amt.aktuell,kg)
    val betrag = neu.wert()-alt.wert()
    require(betrag>Geld.NULL) { "Zu wenig Feingold für ein Hundertstel." }
    gold(gold.copy(bank=Math.addExact(gold.bank,kg)))
    k=k.copy(muenzamt=amt.mitBeutel(id,neu))
    geld(id,betrag)
}

internal fun Buchung.schmelzen(a: Auftrag) {
    val amt = requireNotNull(k.muenzamt)
    require(standard==Standard.GOLDSTANDARD && k.kipper(s).any { it.id==a.id }) {
        "Du brauchst einen angeschlossenen Kipper & Wigger."
    }
    val p = amt.praegungen.single { it.runde==a.ziel }
    require(a.betrag>Geld.NULL)
    val neu = amt.beutel(s).buchen(p.runde,-a.betrag)
    val mg = Math.addExact(neu.restMg,p.feingold(a.betrag))
    val kg = Math.toIntExact(mg/MG_PRO_KG)
    geld(s,-a.betrag)
    k=k.copy(muenzamt=amt.mitBeutel(s,neu.copy(restMg=mg%MG_PRO_KG)))
    gold(gold.copy(bank=gold.bank-kg))
    if (kg>0) liefere(GOLD,kg)
}

internal fun Buchung.ueberweise(von: SpielerId, an: SpielerId, betrag: Geld) {
    k.muenzamt?.let { amt ->
        // Fremde Zahlungseingänge werden erst in der Host-Antwort nach Prägung aufgeteilt.
        if (amt.sicht==null || amt.sicht==von) k=k.copy(muenzamt=amt.zahlen(von,an,betrag).first)
    }
    geld(von,-betrag)
    geld(an,betrag)
}

internal fun Buchung.muenzhandel(wert: Geld) {
    var amt = requireNotNull(k.muenzamt)
    val fehlt = wert-z.auslandskonto
    if (fehlt>Geld.NULL) {
        // Wie im bisherigen Außenhandel liefert das Ausland fehlende Deckung in ganzen kg.
        val mg = amt.aktuell.feingold(fehlt)-amt.ausland.restMg
        val kg = if (mg>0) (mg-1)/MG_PRO_KG+1 else 0L
        val neu = amt.ausland.praegen(amt.aktuell,kg)
        val umlauf = amt.feingold(amt.ausland)
        val lose = gold.ausland-umlauf/MG_PRO_KG
        if (kg>lose) gold(gold.copy(ausland=Math.addExact(gold.ausland,kg-lose)))
        z=z.copy(auslandskonto=z.auslandskonto+(neu.wert()-amt.ausland.wert()))
        amt=amt.copy(ausland=neu)
    }
    val import = wert<Geld.NULL
    val (neu,mg) = if (import) amt.zahlen(s,null,-wert) else amt.zahlen(null,s,wert)
    val saldo = amt.auslandRestMg + if (import) mg else -mg
    val kg = Math.floorDiv(saldo,MG_PRO_KG)
    gold(gold.copy(bank=gold.bank-kg,ausland=gold.ausland+kg))
    k=k.copy(muenzamt=neu.copy(auslandRestMg=Math.floorMod(saldo,MG_PRO_KG)))
    z=z.copy(auslandskonto=z.auslandskonto-wert)
    geld(s,wert)
}
