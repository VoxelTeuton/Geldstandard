package de.teutonstudio.zentralbank.spielui

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielui.Urkundenart.*

internal fun kapitelLeistungen(
    von: String, an: String, geben: Rohstoff?, menge: Int, nehmen: Rohstoff?, gegenmenge: Int, betrag: Geld,
): List<VertragsLeistung> {
    fun leistung(wer: String, ziel: String, ware: Rohstoff?, n: Int) =
        if (ware == null) VertragsLeistung(wer, ziel, betrag, emptyMap())
        else VertragsLeistung(wer, ziel, Geld.NULL, mapOf(ware to n))
    return listOf(leistung(von, an, geben, menge), leistung(an, von, nehmen, gegenmenge))
        .sortedBy { it.waren.isEmpty() }
}

/** Wie im Zugplan steht links die eigene Abgabe. Die Urkunde behält die Reihenfolge der Unterschriften. */
internal fun KapitelHandelsbeleg.eintrag(index: Int, ich: SpielerId, namen: Map<SpielerId, String>): ArchivEintrag {
    val von = namen[spieler] ?: spieler.wert
    val an = partner?.let { namen[it] ?: it.wert } ?: "Ausland"
    val eigen = ich == spieler
    val art = when {
        partner == null && geben == null -> IMPORT
        partner == null && nehmen == null -> EXPORT
        partner == null -> STEG
        geben != null && nehmen != null -> TAUSCH
        (geben == null) == eigen -> KAUF
        else -> VERKAUF
    }
    val titel = when (art) {
        IMPORT, EXPORT -> "${art.titel} · Hafen № $ort"
        STEG -> "Stegtausch · № $ort"
        else -> "${art.titel} mit ${if (eigen) an else von}"
    }
    val abgabe = geben?.let { "$menge ${it.titel()}" } ?: betrag.anzeige(standard)
    val erhalt = nehmen?.let { "$gegenmenge ${it.titel()}" } ?: betrag.anzeige(standard)
    val tausch = if (eigen) "$abgabe → $erhalt" else "$erhalt → $abgabe"
    return ArchivEintrag("handel:$index", runde + 1, titel, tausch, art, setOfNotNull(geben, nehmen)) {
        val leistungen = kapitelLeistungen(von, an, geben, menge, nehmen, gegenmenge, betrag)
        VertragsBlatt(titel, "Runde ${runde + 1} · Zug $zug", leistungen, standard) {
            Text("Gebucht · ${standard.titel}", style = MaterialTheme.typography.titleMedium)
            if (unterschrift.isNotEmpty() || gegenzeichnung.isNotEmpty()) {
                Unterschriftszeilen(von, an, {}) { i, _ ->
                    SignaturBild(if (i == 0) unterschrift else gegenzeichnung)
                }
            }
        }
    }
}

internal fun Schuld.eintrag(namen: Map<SpielerId, String>): ArchivEintrag {
    val papier = requireNotNull(ausgabe)
    val emittent = namen[von] ?: von.wert
    val glaeubiger = an?.let { namen[it] ?: it.wert }
        ?: bank?.let { "Geschäftsbank № $it · Platz $platz" } ?: "Geschäftsbank"
    val art = when {
        papier.zahlungen.lastOrNull()?.tilgung == true -> GETILGT
        inVerzug -> VERZUG
        else -> LAUFEND
    }
    val titel = if (an == null) "Bankanleihe № $id" else "Private Anleihe № $id"
    val nennwert = if (inGold) betrag.zuMarkString().replace("ℳ", "kg Gold") else betrag.anzeige(papier.standard)
    return ArchivEintrag("anleihe:$id", papier.runde + 1, titel,
        "${art.titel} · $nennwert\n$emittent → $glaeubiger", art) {
        UrkundenPapier {
            Text(titel, style = MaterialTheme.typography.headlineSmall)
            Text("${art.titel} · Ausgabe in Runde ${papier.runde + 1} · ${papier.standard.titel}")
            HorizontalDivider()
            Text("Emittent · $emittent")
            Text("Gläubiger · $glaeubiger")
            Text("Nennwert · $nennwert", style = MaterialTheme.typography.titleMedium)
            val zins = Basispunkte(zinsBp).zuProzentString()
            Text(if (naechsterZins == null) "Zins · $zins einmalig"
                else "Zins · $zins je Runde · ${rundenzins.anzeige(papier.standard)}")
            val dauer = faellig - papier.runde
            Text("Laufzeit · $dauer ${if (dauer == 1) "Runde" else "Runden"} · Fällig in Runde ${faellig + 1}")
            HorizontalDivider()
            Text("Zahlungen", style = MaterialTheme.typography.titleMedium)
            if (papier.zahlungen.isEmpty()) Text("Noch keine Zahlungen.")
            for (p in papier.zahlungen) {
                val vorgang = if (p.tilgung) "Tilgung inkl. offener Zinsen" else "Zinsen"
                val gold = if (p.goldKg > 0) "${p.goldKg} kg Gold + " else ""
                Text("Runde ${p.runde + 1} · $vorgang · $gold${p.betrag.anzeige(p.standard)}")
            }
        }
    }
}

@Composable
internal fun KapitelAnleihenarchiv(z: SpielZustand, ich: SpielerId) {
    val k = requireNotNull(z.kapitel)
    val alle = remember(k.schulden, k.getilgteAnleihen, ich, z.spieler) {
        val namen = z.spieler.associate { it.id to it.name }
        k.anleihenarchiv(ich).map { it.eintrag(namen) }
    }
    ArchivListe(alle, listOf(ALLE, LAUFEND, VERZUG, GETILGT),
        "Du hast noch keine Anleihen ausgegeben oder gekauft.")
}
