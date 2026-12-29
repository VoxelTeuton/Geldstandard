package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

private fun SpielZustand.importpreis(ich: SpielerId, ware: Rohstoff, menge: Int=1): Geld? {
    val k=requireNotNull(kapitel)
    val punkte=k.punkte(ich)
    val kurs=marktpreise[ware]?.takeIf { it>Geld.NULL } ?: return null
    if (punkte==0) return null
    return AussenhandelsAuswertung.gesamtpreis(kurs,menge,punkte,AussenhandelsArt.IMPORT,k.importe.getOrDefault(ware,0L))
}

/** Auch Gebote, die ein Mitspieler vor unserem nächsten Zug annehmen kann,
 * müssen neben Tilgung und allen noch ausstehenden Zinsen gedeckt sein. */
internal fun SpielZustand.freiesKaufgeld(ich: SpielerId): Geld {
    val k = requireNotNull(kapitel)
    var frei = spieler.first { it.id == ich }.geldkonto
    for (d in k.schulden) {
        if (d.von == ich && (!d.inGold || k.standard == Standard.FIAT))
            frei -= vertragswert(d, d.tilgungsbetrag(d.faellig))
    }
    for (g in k.angebote) {
        if (g.von == ich && g.angebot.vorgang == ANGEBOT && g.angebot.geben == null)
            frei -= g.angebot.betrag
    }
    return maxOf(Geld.NULL, frei)
}

/** Eine Stegverbindung kann schon am Rundenende entfallen. Die Rücklage muss
 * nach dem Einkauf in Geld verfügbar sein, selbst wenn der Vertrag erst später endet. */
internal fun SpielZustand.importMitRuecklage(ich: SpielerId, steg: Int, ware: Rohstoff, ruecklage: Geld): List<Auftrag> {
    val kauf=Auftrag(IMPORT,steg,geben=ware)
    if (ruecklage.istNull()) return listOf(kauf)
    val preis=importpreis(ich,ware) ?: return emptyList()
    val rest=spieler.first { it.id==ich }.geldkonto-preis
    if (rest<Geld.NULL) return emptyList()
    if (rest>=ruecklage) return listOf(kauf)
    val verkauf=exportFuerBetrag(ich,ruecklage-rest,teilverkauf=false,importware=ware) ?: return emptyList()
    return listOf(kauf,verkauf)
}

/** Nur die Lücke für eine benötigte Ware finanzieren. Keine Umschuldung über neue Angebote. */
internal fun SpielZustand.importAnleihe(ich: SpielerId, bedarf: List<Rohstoff>): Auftrag? {
    val k=requireNotNull(kapitel)
    if (k.standard!=Standard.GOLDSTANDARD || k.schulden.any { it.von==ich } ||
        k.angebote.any { it.von==ich && it.angebot.vorgang==ANLEIHE }) return null
    val (ware,preis)=bedarf.mapNotNull { w -> importpreis(ich,w)?.let { w to it } }
        .minByOrNull { it.second } ?: return null
    val konto=spieler.first { it.id==ich }.geldkonto
    val fehlt=preis-konto
    if (fehlt<=Geld.NULL) return null
    val angebot=Auftrag(ANLEIHE,betrag=fehlt,laufzeit=5,zinsBp=500)
    // Nach dem Import ist das Guthaben aufgebraucht. Die Rückzahlung muss
    // zum heutigen Kurs aus dem vorhandenen Überschuss finanzierbar sein.
    val rueckzahlung=fehlt.mitEinmalzins(angebot.zinsBp)
    // Auch wenn direkt nach dem Kauf die Reform kommt, reichen Erlös und Guthaben für die Tilgung.
    if (konto+fehlt<rueckzahlung) return null
    return angebot.takeIf { exportFuerBetrag(ich,rueckzahlung,teilverkauf=false,importware=ware)!=null }
}

/** Geld bleibt im Spielerkreis. Nur ein Engagement je Schuldner und mindestens die Hälfte als Reserve. */
internal fun SpielZustand.privateAnleiheKaufen(ich: SpielerId): Auftrag? {
    val k=requireNotNull(kapitel)
    if (k.standard==Standard.ROHSTOFF || k.schulden.any { it.von==ich } ||
        k.angebote.any { it.von==ich && it.angebot.vorgang==ANLEIHE }) return null
    val konto=spieler.first { it.id==ich }.geldkonto
    val forderungen=k.schulden.filter { it.an==ich }
    val angelegt=forderungen.fold(Geld.NULL) { summe,d -> summe+vertragswert(d) }
    val kauf=k.angebote.firstOrNull { g ->
        val a=g.angebot
        a.vorgang==ANLEIHE && !a.bestaetigt && a.geben==null && g.von!=ich &&
            (a.partner==null || a.partner==ich) && g.von !in ausgeschiedeneSpieler &&
            a.zinsBp>0 && a.betrag*2+angelegt<=konto &&
            forderungen.none { it.von==g.von } && handelsboykott(ich,g.von)==null
    } ?: return null
    return Auftrag(ANNEHMEN,kauf.id)
}

/** Bei einer Unterdeckung auch Teilbeträge für die Tilgung zurücklegen. */
internal fun SpielZustand.tilgungsexport(ich: SpielerId, ruecklage: Geld): Auftrag? {
    val fehlt=ruecklage-spieler.first { it.id==ich }.geldkonto
    return if (fehlt>Geld.NULL) exportFuerBetrag(ich,fehlt,teilverkauf=true) else null
}

private fun SpielZustand.exportFuerBetrag(
    ich: SpielerId, fehlt: Geld, teilverkauf: Boolean, importware: Rohstoff?=null,
): Auftrag? {
    val k=requireNotNull(kapitel)
    val punkte=k.punkte(ich)
    if (punkte==0) return null
    val eigene=k.von(ich)
    val waren=listOf(Rohstoff.BRETTER,Rohstoff.ZIEGEL,Rohstoff.KOHLE)
        .filterNot { it==importware }.sortedByDescending { marktpreise[it] }
    val besucht=mutableSetOf<Int>()
    var rest: Auftrag?=null
    for (steg in eigene) {
        if (!steg.hafen || (!steg.modern && k.muenzamt==null) || !steg.versorgt ||
            k.blockiert(steg) || steg.id in besucht) continue
        val netz=k.netz(steg)
        besucht+=netz
        val lager=eigene.filter { !it.zerstoert && it.platz>0 && (it.id in netz ||
            it.typ==BauteilTyp.LAGER && k.zugang(it)?.id in netz) }
        for (w in waren) {
            val frei=lager.sumOf { it.bestand(w) }-6
            if (frei<=0) continue
            val kurs=marktpreise[w]?.takeIf { it>Geld.NULL } ?: continue
            fun erloes(n: Int)=AussenhandelsAuswertung.gesamtpreis(kurs,n,punkte,
                AussenhandelsArt.EXPORT,k.exporte.getOrDefault(w,0L))
            val n=(1..frei).firstOrNull { erloes(it)>=fehlt }
            if (n!=null) return Auftrag(EXPORT,steg.id,geben=w,menge=n)
            if (teilverkauf && rest==null && erloes(frei)>Geld.NULL)
                rest=Auftrag(EXPORT,steg.id,geben=w,menge=frei)
        }
    }
    return rest
}

/** Eine kurzfristige Finanzierung nur für einen konkreten Import. Die Bank prüft
 * Bonität, Zinsreserve und Ertrag. Keine neue Schuld, solange eine alte läuft. */
internal fun SpielZustand.fiatImport(ich: SpielerId, hafen: Int, ware: Rohstoff, menge: Int): List<Auftrag> {
    val k=requireNotNull(kapitel)
    if (k.standard!=Standard.FIAT || ich!=aktiverSpieler || menge<=0 || k.von(ich).none {
        it.id==hafen && it.hafen && it.modern && it.versorgt && !k.blockiert(it)
    }) return emptyList()
    val preis=importpreis(ich,ware,menge) ?: return emptyList()
    val bot=spieler.first { it.id==ich }
    val konto=bot.geldkonto
    val kauf=Auftrag(IMPORT,hafen,geben=ware,menge=menge)
    val frei=freiesKaufgeld(ich)
    if (frei>=preis) return listOf(kauf)
    if (frei<konto || k.schulden.any { it.von==ich }) return emptyList()

    val fehlt=preis-konto
    val verkauf=exportFuerBetrag(ich,fehlt,teilverkauf=false,importware=ware)
    val eigenmittel=verkauf?.let { listOf(it,kauf) }.orEmpty()
    if (konto.istNull() || k.angebote.any { it.von==ich && it.angebot.vorgang==ANLEIHE }) return eigenmittel
    // Bis zur nächsten Produktion überbrücken. Den heutigen Lagerbestand erst
    // angreifen, wenn der Zuwachs den Schuldendienst nicht tragen kann.
    val prognose=kapitelZugplan()
    val hbf=k.hauptstadt(ich) ?: return eigenmittel
    if (prognose.hinweis!=null || prognose.versorgung[hafen]!=true || prognose.versorgung[hbf.id]!=true ||
        hafen !in k.netz(hbf)) return eigenmittel
    val lager=prognose.lagerNachPlan.associateBy { it.id }
    val danach=copy(kapitel=k.copy(bauten=k.bauten.map { lager[it.id] ?: it }))
    for (bank in k.von(ich).filter { it.typ==BauteilTyp.GESCHAEFTSBANK && it.modern }) {
        val platz=k.bankplaetze(bank).firstOrNull { it.verfuegbar } ?: continue
        for (dauer in 2..platz.laufzeit) {
            // Das Los finanzieren, damit die eigenen Mittel für die Zinsen bleiben.
            val angebot=bankangebot(bank.id,platz.nummer,preis,dauer)
            if (angebot.ablehnung!=null) continue
            val rueckzahlung=angebot.gesamt-konto
            // Puffer für fallende Exportpreise und mindestens eine Runde bis zur Tilgung.
            val export=danach.exportFuerBetrag(ich,rueckzahlung*2,false,ware) ?: break
            val w=requireNotNull(export.geben)
            if (prognose.bestand.getOrDefault(w,0)<=bot.rohstoffe.getOrDefault(w,0)) break
            return listOf(angebot.auftrag,kauf)
        }
    }
    return eigenmittel
}
