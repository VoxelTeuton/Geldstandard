package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*

data class Bankplatz(val nummer: Int, val anleihe: Schuld?, val verfuegbar: Boolean, val laufzeit: Int = 0)

/** Platzanzahl und Laufzeit können von verschiedenen Standorten kommen. */
fun Kapitelstand.bankplaetze(bank: Bau): List<Bankplatz> {
    require(bank.typ == GESCHAEFTSBANK && bank.modern)
    val feld = requireNotNull(bank.feld)
    val anschluesse = von(bank.besitzer).filter {
        it.ecke!=null && it.modern && it.versorgt && !it.imBau && !it.zerstoert && !blockiert(it)
    }
    val ring = anschluesse.filter { it.ecke!!.ring(feld)<=it.radius }
    val gleis = ring.isEmpty() && schienenpfade().any { pfad ->
        bau(pfad.von).besitzer==bank.besitzer && anschluesse.any { it.id==pfad.von || it.ecke==pfad.ziel } &&
            pfad.weg.any { it in feld.kanten() } && truppen.none { t ->
                t.mittel==Fahrzeug.PANZER && feinde(bank.besitzer,t.besitzer) &&
                    pfad.weg.any { t.ecke==it.anfang || t.ecke==it.ende }
            }
    }
    val anzahl = if (bank.zerstoert || bank.imBau) 0 else ring.maxOfOrNull { it.faktor(bank) } ?: if (gleis) 1 else 0
    val laufzeit = ring.maxOfOrNull { when {
        it.typ==HAUPTBAHNHOF -> 15
        it.gross -> 8
        else -> 5
    } } ?: if (gleis) 2 else 0
    val belegt = schulden.filter { it.bank == bank.id }.associateBy { it.platz }
    return (1..maxOf(1, anzahl, belegt.keys.maxOrNull() ?: 0)).map { nr ->
        Bankplatz(nr, belegt[nr], standard == Standard.FIAT && nr <= anzahl && nr !in belegt && belegt.size < anzahl,laufzeit)
    }
}

data class Bankangebot(
    val auftrag: Auftrag, val maxLaufzeit: Int, val maximum: Geld, val ablehnung: String?,
) {
    val rundenzins get() = auftrag.betrag.zins(auftrag.zinsBp)
    val gesamt get() = auftrag.betrag+rundenzins*auftrag.laufzeit
}

// Zwei separat aufgerundete Beträge. Die größte zulässige Pfennigzahl exakt bestimmen.
private fun Geld.finanzierbar(budget: Geld, laufzeit: Int, bp: Int): Geld {
    var unten=Geld.NULL
    var oben=this
    while (oben>unten) {
        val n=(unten+oben).aufgerundet(2)
        if (n.aufgerundet(laufzeit)+n.zins(bp)<=budget) unten=n else oben=n-Geld.cent(1)
    }
    return unten
}

fun SpielZustand.bankangebot(bankId: Int, platz: Int, betrag: Geld, laufzeit: Int): Bankangebot {
    val k=requireNotNull(kapitel)
    val id=requireNotNull(aktiverSpieler)
    val bank=k.bau(bankId)
    require(bank.besitzer==id && bank.typ==GESCHAEFTSBANK && bank.modern) { "Wähle eine eigene Geschäftsbank." }
    val slot=k.bankplaetze(bank).find { it.nummer==platz }
    val dauer=slot?.laufzeit ?: 0
    val register=schuldenregister(id)
    val bp=(maxOf(0,leitzins.wert).toLong()+register.bonitaet.aufschlagBp+10*laufzeit.coerceIn(1,15))
        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val sperre=when {
        k.standard!=Standard.FIAT -> "Bankanleihen gibt es erst im Fiatstandard."
        slot?.verfuegbar!=true -> "Dieser Bankplatz ist belegt oder nicht angeschlossen."
        laufzeit !in 1..dauer -> "Wähle eine Laufzeit von 1 bis $dauer Runden."
        register.inVerzug -> "Begleiche zuerst die Zahlungsrückstände."
        register.basis.marktwert<=Geld.NULL -> "Es fehlen bewertbare Sicherheiten."
        register.spielraum.istNull() -> "Die Gesamtschulden erreichen bereits 40 % des Marktwerts."
        bp>10000 -> "Der Bankzins übersteigt 100 %."
        else -> null
    }
    val grenze=minOf(register.einzelgrenze,register.spielraum)
    val tragbar=if (sperre!=null) Geld.NULL else grenze.finanzierbar(register.budget,laufzeit,bp)
    val gedeckt=if (sperre!=null) Geld.NULL else (register.zinsreserve.geteiltDurch(laufzeit)*10000).geteiltDurch(bp)
    val maximum=minOf(tragbar,gedeckt)
    val grund=sperre ?: when {
        betrag<=Geld.NULL -> "Wähle einen positiven Nennwert."
        betrag>register.einzelgrenze -> "Je Anleihe sind höchstens 10 % des Marktwerts erlaubt."
        betrag>register.spielraum -> "Die Gesamtschulden würden 40 % des Marktwerts übersteigen."
        betrag>gedeckt -> "Das freie Guthaben reicht nicht für alle Zinsen dieser Laufzeit."
        betrag>tragbar -> "Zinsen und Tilgungsrücklage würden 50 % des mittleren Ertrags übersteigen."
        else -> null
    }
    return Bankangebot(Auftrag(Vorgang.ANLEIHE,bankId,platz,betrag=betrag,laufzeit=laufzeit,
        zinsBp=bp,bestaetigt=true),dauer,maximum,grund)
}

internal fun Buchung.bankanleihe(a: Auftrag) {
    require(standard == Standard.FIAT) { "Die Geschäftsbank kauft Anleihen erst im Fiatstandard." }
    val bank = aktuell(a.id)
    require(bank.typ == GESCHAEFTSBANK && bank.modern && a.partner == null) { "Wähle eine eigene Geschäftsbank." }
    if (kreditpruefung) {
        val angebot=z.copy(kapitel=k).bankangebot(a.id,a.ziel,a.betrag,a.laufzeit)
        require(angebot.ablehnung==null) { requireNotNull(angebot.ablehnung) }
        require(a==angebot.auftrag) { "Das Bankangebot hat sich geändert. Prüfe die Konditionen erneut." }
    } else {
        // Historische Buchungen verwendeten auch Straßenanschlüsse und frei gewählte Zinsen.
        val feld=requireNotNull(bank.feld)
        val orte=eigene.filter { it.ecke!=null && it.modern && it.versorgt && !k.blockiert(it) }
        val plaetze=orte.filter { it.ecke!!.ring(feld)<=it.radius }.maxOfOrNull { it.faktor(bank) }
            ?: if (k.zugang(bank) in orte) 1 else 0
        val belegt=k.schulden.filter { it.bank==bank.id }
        require(a.ziel in 1..plaetze && belegt.size<plaetze && belegt.none { it.platz==a.ziel })
    }
    geld(s, a.betrag)
    val schuld = Schuld(nummer(), s, null, runde + a.laufzeit, a.betrag, false, a.zinsBp, bank.id, a.ziel,
        naechsterZins=if (kreditpruefung) runde+1 else null, ausgabe=AnleiheAusgabe(runde,standard))
    k = k.copy(schulden = k.schulden + schuld)
}
