package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext

private val Auftrag.zeichen get() = when (vorgang) {
    HANDELSBUENDNIS,HANDELSBUENDNIS_ENDE -> Zeichen.Handel
    STEGTAUSCH,IMPORT,EXPORT,SCHENKEN -> Zeichen.Welt
    ANGEBOT -> if (antwortAuf==null) Zeichen.Handel else Zeichen.Zurueck
    STORNO -> Zeichen.Schliessen
    ANNEHMEN,DIREKTTAUSCH -> Zeichen.Ende
    EINLAGERN,AUSLAGERN,UMLAGERN,FREIGEBEN -> Zeichen.Lager
    KREDIT,ANLEIHE,TILGEN,VERKAUFEN,EINLOESEN,PRAEGEN,SCHMELZEN -> Zeichen.Finanzen
    KRIEG,FRIEDEN,PLUENDERN,BELAGERN,EROBERN,ZERSTOEREN,BRAND_LEGEN,SCHUTZBUENDNIS,BUENDNIS_ENDE,
    FRIEDENSANGEBOT,VERTRAGSANTWORT,KRIEGSBEITRITT -> Zeichen.Schild
    MARSCH -> Zeichen.Pfeil
    EINHEIT -> Zeichen.Schild
    else -> Zeichen.Blatt
}

internal val Auftrag.bezeichnung get() = when (vorgang) {
    ANGEBOT -> when {
        antwortAuf!=null -> "Gegenangebot"
        istTausch -> "Tauschangebot"
        geben==null -> "Kaufangebot"
        else -> "Verkaufsangebot"
    }
    ANNEHMEN -> "Angenommen"
    DIREKTTAUSCH -> "Direkter Tausch"
    HANDEL_ABLEHNEN -> "Handel abgelehnt · Angebot № $id"
    ALLIANZANTWORT -> if (bestaetigt) "Allianz beigetreten" else "Allianz abgelehnt"
    AUTO_AN -> "Automatik ein"
    AUTO_AUS -> "Automatik aus"
    VERARBEITEN -> "Verarbeitung"
    LAUF_ZURUECK -> "Lauf zurückgenommen"
    PAUSE -> "Betrieb umgeschaltet"
    STORNO -> "Zurückgezogen"
    STEGTAUSCH -> when {
        nehmen==Rohstoff.GOLD -> "Goldimport"
        geben==Rohstoff.GOLD -> "Goldexport"
        else -> "Stegtausch"
    }
    EINLAGERN -> "Einzahlung"
    AUSLAGERN -> "Auszahlung"
    PRAEGEN -> "Münzprägung"
    SCHMELZEN -> "Einschmelzen · Runde ${ziel+1}"
    VERKAUFEN -> "Goldverkauf"
    EINLOESEN -> "Einlösung"
    SCHENKEN -> "Schenkung"
    FREIGEBEN -> "Freigabe"
    UMLAGERN -> "Umlagerung"
    TILGEN -> "Tilgung"
    ANLEIHE -> if (bestaetigt && id>0) "Geschäftsbank № $id · Platz $ziel" else "Anleihe"
    SCHUTZBUENDNIS -> "Verteidigungsbündnis angeboten"
    HANDELSBUENDNIS -> "Handelsbündnis angeboten"
    HANDELSBUENDNIS_ENDE -> "Handelsbündnis beendet"
    BUENDNIS_ENDE -> "Verteidigungsbündnis beendet"
    FRIEDEN -> "Friedensschluss"
    FRIEDENSANGEBOT -> "Frieden angeboten"
    KRIEGSBEITRITT -> "Kriegsbeitritt angeboten"
    VERTRAGSANTWORT -> if (bestaetigt) "Vertrag angenommen" else "Vertrag abgelehnt"
    PLUENDERN -> "Plünderung · Lager № $ziel"
    EINHEIT -> "Aufstellung · ${fahrzeug?.truppenname ?: "Truppe"}"
    MARSCH -> {
        val wer = when {
            ritter.size>1 -> "${ritter.size} Ritter"
            fahrzeug==Fahrzeug.RITTER -> "1 Ritter (№ $id)"
            else -> "${fahrzeug?.truppenname ?: "Truppe"} № $id"
        }
        val art=if (fahrzeug==Fahrzeug.KRIEGSSCHIFF) "Fahrt" else "Marsch"
        if (ziel!=0) (if (bestaetigt) "Krieg erklärt · " else "")+"$wer · Pyromane № $ziel abgefangen"
        else "$art · $wer · ${if (via.size==1) "1 Kante" else "${via.size} Kanten"}"
    }
    BELAGERN -> "Belagerung · Standort № $ziel"
    ZERSTOEREN -> "Ritter № $id · Gebäude № $ziel zerstört · kein Belagerungsgewinn"
    BRAND_LEGEN -> "Pyromane № $id · Brand bei Betrieb № $ziel"
    EROBERN -> "Eroberung · Betrieb № $ziel"
    else -> vorgang.name.lowercase().replaceFirstChar(Char::uppercase)
}

internal val Auftrag.militaerisch get() = when (vorgang) {
    EINHEIT, MARSCH, KRIEG, KRIEGSBEITRITT, ALLIANZANTWORT, PLUENDERN, BELAGERN,
    EROBERN, ZERSTOEREN, BRAND_LEGEN, BUENDNIS_ENDE -> true
    VERTRAGSANTWORT -> gegen!=null
    else -> false
}

// Beim Abfangen einer Eskorte gehören Erklärung und Marsch zum selben Auftrag.
private val Auftrag.erklaertKrieg get() = vorgang==KRIEG || vorgang==MARSCH && ziel!=0 && bestaetigt

private fun SpielZustand.kriegsanlass(gegner: SpielerId): Kriegsanlass? =
    kapitel?.reiche?.get(aktiverSpieler)?.konflikte?.lastOrNull {
        it.runde==rundenzähler && it.art==Konfliktart.KRIEGSERKLAERUNG &&
            it.meldung.von==aktiverSpieler && it.meldung.an==gegner
    }?.meldung?.anlass

/** Unterschriften und Einzelabschlüsse bleiben im Zugbuch. Nur die Anzeige summiert. */
private fun List<Planposten>.handelsgruppen(): List<List<Planposten>> {
    val gruppen=mutableListOf<MutableList<Planposten>>()
    val handel=mutableMapOf<Auftrag,MutableList<Planposten>>()
    for (p in this) {
        val a=p.auftrag
        val schluessel=when(a.vorgang) {
            STEGTAUSCH,IMPORT,EXPORT -> Auftrag(a.vorgang,geben=a.geben,nehmen=a.nehmen)
            DIREKTTAUSCH,ANNEHMEN,ANGEBOT -> if (a.geben!=null || a.nehmen!=null)
                Auftrag(a.vorgang,partner=a.partner,geben=a.geben,nehmen=a.nehmen,
                    laufzeit=a.laufzeit,antwortAuf=a.antwortAuf) else null
            else -> null
        }
        if (schluessel==null) gruppen.add(mutableListOf(p))
        else handel.getOrPut(schluessel) { mutableListOf<Planposten>().also { gruppen.add(it) } }.add(p)
    }
    return gruppen
}

internal data class Kooperationssummen(
    val soll: Map<Rohstoff,Int> = emptyMap(), val haben: Map<Rohstoff,Int> = emptyMap(),
    val geldSoll: Geld = Geld.NULL, val geldHaben: Geld = Geld.NULL,
) {
    val leer get() = soll.isEmpty() && haben.isEmpty() && geldSoll.istNull() && geldHaben.istNull()
}

/** Das Zugbuch enthält die tatsächlichen Paketmengen aus Sicht des Zugspielers.
 * Angebote, Stornos und Umlagerungen ändern den Gesamtbestand nicht. */
internal fun Kapitelstand.kooperationssummen(posten: List<Auftrag>): Kooperationssummen {
    val soll=linkedMapOf<Rohstoff,Int>()
    val haben=linkedMapOf<Rohstoff,Int>()
    var geldSoll=Geld.NULL
    var geldHaben=Geld.NULL
    fun MutableMap<Rohstoff,Int>.buche(ware: Rohstoff?, menge: Int) {
        if (ware!=null && menge>0) this[ware]=getOrDefault(ware,0)+menge
    }
    for (a in posten) when (a.vorgang) {
        STEGTAUSCH,DIREKTTAUSCH,ANNEHMEN,IMPORT,EXPORT,VERKAUFEN,EINLOESEN,PRAEGEN -> {
            // Nur bei Kredit und Anleihe bleibt die Richtung des ursprünglichen Angebots erhalten.
            val vertrag=if (a.vorgang==ANNEHMEN)
                bauverlauf?.anfang?.angebote?.find { it.id==a.id }?.angebot?.vorgang else null
            when (vertrag) {
                KREDIT -> {
                    if (a.geben==null) geldHaben+=a.betrag else haben.buche(a.geben,a.menge)
                }
                ANLEIHE -> {
                    if (a.geben==null) geldSoll+=a.betrag else soll.buche(a.geben,a.menge)
                }
                else -> {
                    soll.buche(a.geben,a.menge)
                    haben.buche(a.nehmen,a.gegenmenge)
                    if (a.geben==null && a.nehmen!=null) geldSoll+=a.betrag
                    if (a.nehmen==null && a.geben!=null) geldHaben+=a.betrag
                }
            }
        }
        EINLAGERN,SCHENKEN,FREIGEBEN -> soll.buche(a.geben,a.menge)
        AUSLAGERN -> haben.buche(a.nehmen,a.gegenmenge)
        TILGEN,SCHMELZEN -> geldSoll+=a.betrag
        ANLEIHE -> if (a.bestaetigt) geldHaben+=a.betrag
        else -> Unit
    }
    return Kooperationssummen(soll,haben,geldSoll,geldHaben)
}

@Composable
internal fun Buchungsgruppe(z: SpielZustand, eintraege: List<Planposten>, militaer: Boolean,
                            zeigen: (KartenOrt)->Unit = {}, senden: ((Auftrag)->Unit)? = null, fehler: String = "") {
    val k = requireNotNull(z.kapitel)
    val gruppen=eintraege.handelsgruppen()
    val posten=eintraege.map { it.auftrag }
    val summen=if (militaer) Kooperationssummen() else k.kooperationssummen(posten)
    fun name(id: SpielerId) = z.spieler.firstOrNull { it.id==id }?.name ?: id.wert
    val gegner=posten.filter { it.erklaertKrieg }.mapNotNull { it.partner }
    val kurztext=if (gegner.isEmpty()) null else "Krieg erklärt · "+gegner.joinToString { name(it) }
    PlanZeile(if (militaer) "Konfrontation" else "Kooperation",if (militaer) Zeichen.Schild else Zeichen.Handel,
        summen.soll,gruppen.size,haben=summen.haben,
        geldSoll=summen.geldSoll.takeUnless { it.istNull() }?.anzeige(k),
        geldHaben=summen.geldHaben.takeUnless { it.istNull() }?.anzeige(k),
        kurztext=kurztext,vorschau={
            if (summen.leer) {
                val waren=if (militaer) posten.flatMap { listOfNotNull(it.geben,it.nehmen) }.distinct() else emptyList()
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                    if (waren.isEmpty()) {
                        for (symbol in posten.map { it.zeichen }.distinct().filterNot { it==Zeichen.Schild }.take(3)) Symbol(symbol)
                    } else {
                        for (w in waren.take(3)) WarenBild(w)
                        if (waren.size>3) Text("+${waren.size-3}")
                    }
                }
            }
        }) { kompakt ->
        if (fehler.isNotBlank()) Planhinweis(fehler)
        for ((i,zeilen) in gruppen.withIndex()) {
            val gruppe=zeilen.map { it.auftrag }
            val a=gruppe.first()
            var einzeln by remember(zeilen) { mutableStateOf(false) }
            val tag=if (militaer) "konfrontation" else "buchung"
            if (i>0) HorizontalDivider()
            Planeintrag(Modifier.testTag("$tag-$i").kartensprung(a.kartenziel(k),zeigen),aktionen={
                if (senden!=null && zeilen.size>1) {
                    Plantaste(if (einzeln) "Gesamt" else "Einzelposten",Zeichen.Ebenen,kompakt,
                        Modifier.testTag("einzelposten-$i")) { einzeln=!einzeln }
                } else if (senden!=null) {
                    val art=when(a.vorgang) { KRIEG -> "krieg"; MARSCH -> "marsch"; else -> tag }
                    Planaenderung(z,zeilen.single(),PLAN_ENTFERNEN,kompakt,"$art-entfernen-$i",senden)
                }
            }) {
                Symbol(a.zeichen,22.dp)
                if (a.vorgang==KRIEG) Text("Krieg gegen ${name(requireNotNull(a.partner))}",style=MaterialTheme.typography.titleSmall)
                else Spieltext(a.bezeichnung,style=MaterialTheme.typography.titleSmall)
                if (a.vorgang==MARSCH) {
                    val start=a.via.firstOrNull()
                    val ziel=a.ecke
                    if (start!=null && ziel!=null)
                        Text("(${start.x}, ${start.y}) → (${ziel.x}, ${ziel.y})",style=MaterialTheme.typography.bodyMedium)
                }
                if (a.vorgang in setOf(IMPORT,EXPORT,STEGTAUSCH,EINLAGERN,AUSLAGERN,UMLAGERN,FREIGEBEN,EINHEIT)) {
                    for (id in gruppe.map { it.id }.distinct()) {
                        k.bauten.find { it.id==id }?.let { ort ->
                            Row(Modifier.kartensprung(ort.kartenziel(),zeigen),verticalAlignment=Alignment.CenterVertically) {
                                ort.PlanBild()
                                Text("№ $id",style=MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (a.vorgang==UMLAGERN) {
                            Symbol(Zeichen.Pfeil)
                            k.bauten.find { it.id==a.ziel }?.PlanBild()
                        }
                    }
                }
                a.partner?.let { id ->
                    if (a.vorgang!=KRIEG) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                        Symbol(Zeichen.Spieler,18.dp)
                        Text(name(id))
                    }
                    if (a.erklaertKrieg) when (z.kriegsanlass(id)) {
                        Kriegsanlass.BRAND -> Text("Nach Brandstiftung",style=MaterialTheme.typography.bodySmall)
                        Kriegsanlass.GRENZE -> Text("Grenzkonflikt",style=MaterialTheme.typography.bodySmall)
                        else -> Unit
                    }
                }
                a.gegen?.let { id -> Text("gegen "+name(id)) }
                val gibt=a.geben
                a.goldauflage?.let { rate ->
                    val zahler=z.spieler.first { it.id==rate.zahler }.name
                    Spieltext("$zahler · ${rate.runden} × ${rate.ratentext()}")
                }
                val nimmt=a.nehmen
                val betrag=gruppe.fold(Geld.NULL) { sum,p -> sum+p.betrag }.takeIf { it>Geld.NULL }?.anzeige(k)
                val menge=gruppe.sumOf { it.menge.toLong() }
                val gegenmenge=gruppe.sumOf { it.gegenmenge.toLong() }
                when {
                    a.vorgang==MARSCH && menge==0L -> Text("Kostenfrei")
                    gibt!=null && nimmt!=null || betrag!=null && (gibt!=null || nimmt!=null) &&
                        a.vorgang!=KREDIT && a.vorgang!=ANLEIHE ->
                        MarktPaar(gibt,if (gibt==null) betrag.orEmpty() else menge.toString(),
                            nimmt,if (nimmt==null) betrag.orEmpty() else gegenmenge.toString())
                    gibt!=null && gruppe.size>1 -> Spieltext("−$menge ${gibt.titel()}")
                    nimmt!=null && gruppe.size>1 -> Spieltext("+$gegenmenge ${nimmt.titel()}")
                    gibt!=null -> PlanWaren(mapOf(gibt to a.menge),a.vorgang in setOf(MARSCH,FREIGEBEN,EINLAGERN,EXPORT,SCHENKEN,VERKAUFEN,PRAEGEN))
                    nimmt!=null -> PlanWaren(mapOf(nimmt to a.gegenmenge))
                    betrag!=null -> {
                        Symbol(Zeichen.Finanzen)
                        Text(betrag)
                    }
                }
            }
            if (einzeln && senden!=null) for ((j,p) in zeilen.withIndex()) {
                Planeintrag(Modifier.padding(start=12.dp).kartensprung(p.auftrag.kartenziel(k),zeigen),aktionen={
                    Planaenderung(z,p,PLAN_ENTFERNEN,kompakt,"$tag-entfernen-$i-$j",senden)
                }) {
                    Text("${j+1}.",style=MaterialTheme.typography.labelLarge)
                    Spieltext(p.auftrag.plantext(z),style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
