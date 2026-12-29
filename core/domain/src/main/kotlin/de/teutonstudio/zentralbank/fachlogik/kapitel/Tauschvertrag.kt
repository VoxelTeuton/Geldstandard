package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

val Auftrag.brauchtFreigabe get() = planbeleg?.freigabe==true ||
    vorgang in setOf(ENDE,ANNEHMEN,HANDEL_ABLEHNEN,AUFGEBEN,BESTAETIGEN,DIREKTTAUSCH,ALLIANZANTWORT,
    KRIEG,KRIEG_ENTFERNEN,FRIEDEN,SCHUTZBUENDNIS,BUENDNIS_ENDE,HANDELSBUENDNIS,HANDELSBUENDNIS_ENDE,
    FRIEDENSANGEBOT,KRIEGSBEITRITT,VERTRAGSANTWORT) ||
    vorgang==BAU_FORTSETZEN && bestaetigt || vorgang==ANGEBOT && unterschrift.isNotEmpty()

val Auftrag.istTausch get() = vorgang in listOf(ANGEBOT,DIREKTTAUSCH) && geben!=null && nehmen!=null && betrag==Geld.NULL

val Auftrag.istWarenhandel get() = istTausch ||
    (vorgang==ANGEBOT || vorgang==DIREKTTAUSCH) && ((geben==null) != (nehmen==null)) && betrag>Geld.NULL

fun Standard.erlaubtWarenhandel(a: Auftrag) =
    a.istWarenhandel && a.istTausch == (this == Standard.ROHSTOFF)

internal fun Standard.pruefeHandelsart(a: Auftrag) {
    require(erlaubtWarenhandel(a)) {
        when (this) {
            Standard.ROHSTOFF -> "In Kapitel 1 ist nur Rohstofftausch möglich."
            Standard.GOLDSTANDARD -> "Im Goldstandard wird mit Goldmark gehandelt."
            Standard.FIAT -> "Im Fiatstandard wird mit Mark gehandelt."
        }
    }
}

val Auftrag.handelsbezug get() = when (vorgang) {
    ANNEHMEN,HANDEL_ABLEHNEN -> id
    ANGEBOT -> antwortAuf
    else -> null
}

/** Ein neuer Preis oder ein Rollentausch hebt beide Freigaben auf. */
fun Auftrag.umgekehrt(an: SpielerId) = Auftrag(ANGEBOT,partner=an,geben=nehmen,nehmen=geben,
    menge=gegenmenge,gegenmenge=menge,laufzeit=laufzeit,betrag=betrag)

fun Gebot.gegenangebot() = angebot.umgekehrt(von).copy(antwortAuf=id)

internal fun Auftrag.pruefeTausch(k: Kapitelstand) {
    require(istWarenhandel && menge>0 && gegenmenge>0 && geben!=nehmen)
    require(listOfNotNull(geben,nehmen).all { it in k.handelswaren }) { "Rohstoff noch nicht entdeckt." }
    if (istTausch) require(k.standard!=Standard.FIAT || GOLD !in listOf(geben,nehmen)) { "Gold wird nur gegen Mark gehandelt." }
    else require(k.standard!=Standard.ROHSTOFF) { "Geldhandel ist noch nicht verfügbar." }
}

/** Nur ein persönlich adressiertes Angebot wird ersetzt. Der offene Markt bleibt anderen zugänglich. */
internal fun Buchung.ersetzeAngebot(a: Auftrag, antwortender: SpielerId) {
    a.pruefeTausch(k)
    val g = k.angebote.singleOrNull { it.id==a.antwortAuf }
    require(g!=null && g.von!=antwortender && g.von==a.partner && g.angebot.istWarenhandel &&
        (g.angebot.partner==null || g.angebot.partner==antwortender)) { "Dieses Angebot ist nicht mehr verfügbar." }
    require(g.angebot.geben==a.nehmen && g.angebot.nehmen==a.geben && Unterschrift.gueltig(a.unterschrift))
    if (a.vorgang==DIREKTTAUSCH) handelsantwort(g,true)
    if (g.angebot.partner!=null || a.vorgang==DIREKTTAUSCH) k=k.copy(angebote=k.angebote-g)
}

const val BOYKOTT_RUNDEN = 5

/** Auch ein öffentliches Angebot darf den Boykott zwischen zwei Reichen nicht umgehen. */
fun SpielZustand.handelsboykott(x: SpielerId, y: SpielerId): String? {
    val k = kapitel ?: return null
    for (bot in spieler) {
        if (bot.steuerung!=SpielerSteuerung.BOT || bot.botProfil!=BotProfil.WIRTSCHAFTSORIENTIERT) continue
        val partner = when (bot.id) { x -> y; y -> x; else -> continue }
        val tat = k.reiche[bot.id]?.brandstiftungen?.get(partner) ?: continue
        if (k.wechsel.any { it.standard==Standard.GOLDSTANDARD && tat<it.abRunde }) continue
        if (rundenzähler-tat in 0 until BOYKOTT_RUNDEN)
            return "${bot.name} setzt den Handel wegen Brandstiftung bis einschließlich Runde ${tat+BOYKOTT_RUNDEN} aus."
    }
    return null
}

internal fun Buchung.tauschen(a: Auftrag) {
    val partner = requireNotNull(a.partner)
    z.handelsboykott(s,partner)?.let { throw IllegalArgumentException(it) }
    if (!a.istTausch) {
        val verkauf = a.geben!=null
        val artikel = requireNotNull(a.geben ?: a.nehmen)
        val anzahl = if (verkauf) a.menge else a.gegenmenge
        val preis = a.betrag
        val kaeufer = if (verkauf) partner else s
        val verkaeufer = if (verkauf) s else partner
        if (!verkauf) ware(artikel,-anzahl,partner)
        ueberweise(kaeufer,verkaeufer,preis)
        if (verkauf) verplane(mapOf(artikel to anzahl))
        liefere(artikel,anzahl,kaeufer)
        if (artikel!=GOLD || standard==Standard.FIAT) k=k.copy(handel=k.handel.umsatz(artikel,anzahl,preis))
        return
    }
    val gibt = requireNotNull(a.geben)
    val nimmt = requireNotNull(a.nehmen)
    // Erst beide Lieferungen entnehmen, damit auch zwei volle Lager tauschen können.
    ware(nimmt,-a.gegenmenge,partner)
    verplane(mapOf(gibt to a.menge))
    liefere(gibt,a.menge,partner)
    liefere(nimmt,a.gegenmenge)
    var buch = k.handel.buchen(Tausch(runde,zug,gibt,a.menge,nimmt,a.gegenmenge),
        standard==Standard.ROHSTOFF,gekuerzteTauschkurse)
    if (standard==Standard.GOLDSTANDARD) {
        val kurs = z.marktpreise[GOLD] ?: Geld.mark(1)
        if (gibt==GOLD) buch=buch.umsatz(nimmt,a.gegenmenge,kurs*a.menge)
        if (nimmt==GOLD) buch=buch.umsatz(gibt,a.menge,kurs*a.gegenmenge)
    }
    k=k.copy(handel=buch)
}

/** Kurs aus Sicht des Anfragenden. Ohne bisherigen Handel gilt die bisherige 1:1-Grenze der Bots. */
fun SpielZustand.botTausch(a: Auftrag): Auftrag? =
    if (kapitel?.standard?.erlaubtWarenhandel(a)==true) botAntwort(a) else null

internal fun SpielZustand.botAntwort(a: Auftrag): Auftrag? {
    val k = requireNotNull(kapitel)
    val bot = spieler.firstOrNull { it.id==a.partner && it.steuerung==SpielerSteuerung.BOT } ?: return null
    if (aktiverSpieler?.let { handelsboykott(it,bot.id) }!=null) return null
    if (!a.istWarenhandel || a.menge<=0 || a.gegenmenge<=0) return null
    if (!a.istTausch) {
        val ware = requireNotNull(a.geben ?: a.nehmen)
        val n = if (a.geben!=null) a.menge else a.gegenmenge
        val wert = marktpreise[ware]?.takeIf { it>Geld.NULL }?.times(n) ?: return null
        val preis = if (a.geben!=null) minOf(wert,a.betrag) else maxOf(wert,a.betrag)
        if (a.geben!=null && bot.geldkonto<preis) return null
        if (a.nehmen!=null && Buchung(this).lager(bot.id,null).sumOf { it.bestand(ware) }<n) return null
        return a.copy(betrag=preis,unterschrift="",gegenzeichnung="")
    }
    val gibt = requireNotNull(a.geben)
    val nimmt = requireNotNull(a.nehmen)
    val reserve = when (nimmt) {
        NAHRUNG -> 3
        KOHLE -> if (k.handel.goldpreise().keys.containsAll(grundwaren)) 6 else 0
        else -> 0
    }
    val lager = Buchung(this).lager(bot.id,null)
    val bestand = if (nimmt==GOLD) bot.rohstoffe.getOrDefault(GOLD,0) else lager.sumOf { it.bestand(nimmt) }
    val lieferung = minOf(a.gegenmenge,bestand-reserve)
    if (lieferung<=0) return null
    val kurs = k.handel.kurs(gibt,nimmt)
    val wert = if (kurs==null) Bruch.von(lieferung.toLong()) else kurs.x * Bruch.von(lieferung.toLong()) / kurs.y
    val minimum = (wert.z+wert.n-java.math.BigInteger.ONE)/wert.n
    if (minimum.bitLength()>31) return null
    val preis = if (lieferung==a.gegenmenge) maxOf(a.menge,minimum.toInt()) else minimum.toInt()
    return a.copy(menge=preis,gegenmenge=lieferung,unterschrift="",gegenzeichnung="")
}

/** Eine Antwort außerhalb des eigenen Zuges ist nur auf ein signiertes Angebot des Zugspielers möglich. */
fun SpielZustand.darfTauschAntworten(ich: SpielerId, g: Gebot): Boolean =
    ich!=aktiverSpieler && g.von==aktiverSpieler && g.angebot.partner==ich && g.angebot.istWarenhandel &&
        Unterschrift.gueltig(g.angebot.unterschrift) && ich in requireNotNull(kapitel).reiche &&
        spielabschnitt==Spielabschnitt.REGULAER && ergebnis==null

/** Die Rückmeldung ist nur für die zwei Beteiligten im aktuellen Zug sichtbar. */
internal fun Buchung.handelsantwort(g: Gebot, angenommen: Boolean) {
    val an = g.angebot.partner ?: return
    if (!g.angebot.istWarenhandel || g.angebot.unterschrift.isEmpty()) return
    val antwort = Handelsantwort(g.id,an,g.von,angenommen)
    k=k.copy(handelsantworten=k.handelsantworten+antwort)
}

internal fun Buchung.handelsangebotAblehnen(ich: SpielerId, id: Int): SpielZustand {
    val g = k.angebote.singleOrNull { it.id==id }
    require(g!=null && g.angebot.partner==ich && g.angebot.istWarenhandel &&
        Unterschrift.gueltig(g.angebot.unterschrift) && (ich==s || z.darfTauschAntworten(ich,g))) {
        "Dieses Angebot kannst du nicht ablehnen."
    }
    handelsantwort(g,false)
    return z.copy(kapitel=k.copy(angebote=k.angebote-g))
}

internal fun Buchung.tauschantwort(ich: SpielerId, a: Auftrag): SpielZustand {
    val id = a.handelsbezug
    val g = k.angebote.singleOrNull { it.id==id }
    require(g!=null && z.darfTauschAntworten(ich,g) && Unterschrift.gueltig(a.unterschrift)) {
        "Dieses Angebot kann nicht direkt beantwortet werden."
    }
    if (a.vorgang==ANNEHMEN) {
        handelsantwort(g,true)
        k=k.copy(angebote=k.angebote-g)
        return ausfuehren(g.angebot.copy(vorgang=DIREKTTAUSCH,antwortAuf=null,gegenzeichnung=a.unterschrift))
    }
    require(a.vorgang==ANGEBOT && a.gegenzeichnung.isEmpty() && a.via.isEmpty())
    ersetzeAngebot(a,ich)
    val w = a.geben
    val spieler = z.spieler.first { it.id==ich }
    if (w==null) require(spieler.geldkonto>=a.betrag) { "Guthaben reicht nicht aus." }
    else {
        val bestand = if (w==GOLD) spieler.rohstoffe.getOrDefault(w,0)
            else lager(ich,null).sumOf { it.bestand(w) }
        if (a.menge>bestand) throw Rohstoffmangel(w,a.menge,bestand)
    }
    val gegenangebot = Gebot(nummer(),ich,runde+a.laufzeit.coerceIn(1,10000),a)
    return z.copy(kapitel=k.copy(angebote=k.angebote+gegenangebot))
}

/** Im Zugplan bleiben die ausgeführten Mengen auch nach dem Entfernen eines Angebots lesbar. */
internal fun Buchung.planposten(a: Auftrag): Auftrag = when(a.vorgang) {
    ANNEHMEN,STORNO -> {
        val gebot = requireNotNull(k.angebote.singleOrNull { it.id==a.id }) { "Dieses Angebot ist nicht mehr verfügbar." }
        val v = gebot.angebot
        val leistung = if (a.vorgang==ANNEHMEN && v.vorgang==ANGEBOT) v.umgekehrt(gebot.von)
            else v.copy(partner=if (a.vorgang==STORNO) v.partner else gebot.von)
        leistung.copy(vorgang=a.vorgang,id=a.id,unterschrift=a.unterschrift,gegenzeichnung=v.unterschrift)
    }
    STEGTAUSCH -> {
        k.gebuchtesStegpaket(requireNotNull(a.geben),requireNotNull(a.nehmen),a.menge,doppelterGoldaufschlag)?.let { (x,y) ->
            a.copy(menge=x,gegenmenge=y)
        } ?: a
    }
    MARSCH -> {
        val t=k.truppen.single { it.id==a.id }
        // Im Zugbuch ist auch der Ausgangspunkt für die Richtungspfeile festgehalten.
        // Beim Angriff auf eine Eskorte kann die Kriegserklärung das Liniennetz ändern.
        val kosten=if (marschAufLinien && a.ziel!=0) {
            if (t.ecke==a.ecke && a.via.isEmpty()) 0 else a.marschbedarf
        } else marschwege(t).bedarf(t,a)
        a.copy(menge=kosten,geben=t.marschkosten,via=listOf(a.seestart ?: t.ecke)+a.via,fahrzeug=t.mittel)
    }
    EINLAGERN,SCHENKEN,VERKAUFEN,PRAEGEN -> a.copy(geben=GOLD)
    AUSLAGERN,EINLOESEN -> a.copy(nehmen=GOLD,gegenmenge=a.menge)
    IMPORT,PLUENDERN -> a.copy(nehmen=a.geben,geben=null,gegenmenge=a.menge)
    TILGEN -> k.schulden.firstOrNull { it.id==a.id }?.let { a.copy(partner=it.an) } ?: a
    else -> a
}
