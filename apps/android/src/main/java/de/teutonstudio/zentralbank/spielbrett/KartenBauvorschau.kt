package de.teutonstudio.zentralbank.spielbrett

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.WirtschaftsAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.EckGebaeudeTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Geld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.RohstoffKostenGrafik
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis
import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben

@Composable
internal fun Bauvorschau(
    ort: KartenOrt,
    ereignis: SpielEreignis?,
    kosten: Map<Rohstoff, Int>,
    fehlt: Map<Rohstoff, Int>,
    vorschau: SpielZustand?,
) {
    Text(ort.anzeigeText(), style = MaterialTheme.typography.bodySmall)
    if (ereignis.istBinnenhafenbau(vorschau?.karte)) Text(BINNENHAFEN_WARNUNG, color = blattFarben.warnung)
    if (ereignis is SpielEreignis.SeewegEingerichtet) {
        Text("${ereignis.id} · (${ereignis.hafenA.x}, ${ereignis.hafenA.y}) ↔ (${ereignis.hafenB.x}, ${ereignis.hafenB.y})")
    }
    val oel = (ereignis as? SpielEreignis.OffshoreAusgefuehrt)?.aktion
    if (oel is SpielAktion.Offshore.OelauftragSetzen)
        Text("${oel.vorhandenerFrachter} · Rohöl ab dem nächsten Zug abholen")
    if (ereignis is SpielEreignis.EckGebaeudeGebaut && ereignis.typ == EckGebaeudeTyp.HAFEN) {
        Text(ereignis.seeanschluss?.let {
            "Anschluss über See · ${it.frachter} · Gegenhafen (${it.gegenhafen.x}, ${it.gegenhafen.y})"
        } ?: "Anschluss über Schiene")
    }
    if (kosten.isNotEmpty()) {
        Text("Baukosten · ${kosten.alsKostenText()}", style = MaterialTheme.typography.bodySmall)
        RohstoffKostenGrafik(kosten)
    }
    if (fehlt.isNotEmpty()) Text("Es fehlen ${fehlt.alsKostenText()}", color = blattFarben.warnung)
    if (ereignis is SpielEreignis.EckGebaeudeAufgewertet && vorschau != null) {
        AusbauErtraege(vorschau, ereignis)
    }
}

@Composable
internal fun AusbauErtraege(stand: SpielZustand, ausbau: SpielEreignis.EckGebaeudeAufgewertet) {
    val zone by androidx.compose.runtime.produceState<de.teutonstudio.zentralbank.fachlogik.beobachtung.ZonenBeobachtung?>(
        null, stand, ausbau,
    ) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val wirtschaft = WirtschaftsAuswertung.fuerSpieler(stand, ausbau.spieler)
            (wirtschaft?.naechsterProzug ?: wirtschaft?.aktuell)?.zonen?.find { it.standort == ausbau.ecke }
        }
    }
    zone?.let { standort ->
        Text("Nach dem Ausbau · Standort", style = MaterialTheme.typography.titleSmall)
        standort.gebaeude.forEach { gebaeude ->
            val karte = gebaeude.alsKarte(standort)
            Text(listOfNotNull(karte.titel, karte.status).joinToString(" · "))
            if (gebaeude.minus.isNotEmpty()) {
                Text("Verbrauch", style = MaterialTheme.typography.labelSmall)
                AbrechnungsSymbole("Verbrauch", gebaeude.minus)
            }
            Text("Ertrag", style = MaterialTheme.typography.labelSmall)
            AbrechnungsSymbole("Ertrag", gebaeude.plus)
        }
    }
}

@Composable
internal fun KartenAktionBestaetigung(
    titel: String,
    ziel: KartenOrt,
    pruefung: GepruefteKartenAktion?,
    kartenDatenAktuell: Boolean,
    bauAufDerKarte: Boolean,
    beiAbbrechen: () -> Unit,
    beiBestaetigen: (SpielEreignis) -> Unit,
    beiFinanziertBauen: ((SpielEreignis, Map<Rohstoff, Int>) -> Unit)?,
    modifier: Modifier,
) {
    val lagerEreignis = pruefung?.lager?.getOrNull()
    val finanziertesEreignis = pruefung?.finanziert?.getOrNull()
    val bewegung = pruefung?.bewegung
    if (bewegung != null) {
        BewegungsDialog(bewegung, if (bewegung.anzahl == 1) titel else "Truppen bewegen", "Bestätigen",
            aktiv = kartenDatenAktuell && lagerEreignis != null,
            fehler = pruefung.lager.exceptionOrNull()?.message,
            beiAbbrechen = beiAbbrechen,
            beiBestaetigen = { lagerEreignis?.let(beiBestaetigen) })
        return
    }
    val statusText: @Composable () -> Unit = {
        val hinweis = when {
            pruefung == null -> "Aktion wird geprüft …"
            lagerEreignis != null -> pruefung.hinweis
            else -> pruefung.lager.exceptionOrNull()?.message ?: "Die Aktion ist nicht erlaubt."
        }
        Text(hinweis, color = if (pruefung != null && lagerEreignis == null) {
            MaterialTheme.colorScheme.error
        } else MaterialTheme.colorScheme.onSurface)
    }
    if (bauAufDerKarte) {
        BackHandler(onBack = beiAbbrechen)
        Surface(modifier, shape = MaterialTheme.shapes.large, tonalElevation = 6.dp, shadowElevation = 4.dp) {
            Column(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(titel, style = MaterialTheme.typography.titleMedium)
                val ereignis = lagerEreignis ?: finanziertesEreignis
                Bauvorschau(ziel, ereignis, pruefung?.bauteil?.kosten.orEmpty(), pruefung?.fehlende.orEmpty(),
                    pruefung?.ausbau ?: pruefung?.quelle?.zustand)
                if (ereignis !is SpielEreignis.EckGebaeudeGebaut || lagerEreignis == null) statusText()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = beiAbbrechen) { Text("Abbrechen") }
                    OutlinedButton(
                        enabled = kartenDatenAktuell && lagerEreignis != null,
                        onClick = { lagerEreignis?.let(beiBestaetigen) },
                    ) { Text("Aus dem Lager bauen") }
                    Button(
                        enabled = kartenDatenAktuell && finanziertesEreignis != null && beiFinanziertBauen != null,
                        onClick = {
                            if (finanziertesEreignis != null) {
                                beiFinanziertBauen?.invoke(finanziertesEreignis, pruefung.fehlende)
                            }
                        },
                    ) { Text("Aus Finanzmitteln bauen") }
                }
            }
        }
    } else {
        SpielHinweis(
            onDismissRequest = beiAbbrechen,
            title = { Text(titel) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(ziel.anzeigeText())
                    if (lagerEreignis.istBinnenhafenbau(pruefung?.quelle?.zustand?.karte))
                        Text(BINNENHAFEN_WARNUNG, color = blattFarben.warnung)
                    statusText()
                }
            },
            dismissButton = { TextButton(onClick = beiAbbrechen) { Text("Abbrechen") } },
            confirmButton = {
                TextButton(
                    enabled = kartenDatenAktuell && lagerEreignis != null,
                    onClick = { lagerEreignis?.let(beiBestaetigen) },
                ) { Text("Bestätigen") }
            },
        )
    }
}

internal fun fehlendeBauRohstoffe(
    zustand: SpielZustand,
    bauteil: BauteilTyp,
): Map<Rohstoff, Int> = fehlendeBauRohstoffe(zustand, bauteil.kosten)

internal fun fehlendeBauRohstoffe(
    zustand: SpielZustand,
    kosten: Map<Rohstoff, Int>,
): Map<Rohstoff, Int> {
    val aktiverSpieler = zustand.spieler.firstOrNull { spieler ->
        spieler.id == zustand.aktiverSpieler
    } ?: return kosten
    return kosten.mapNotNull { (rohstoff, menge) ->
        val fehlen = menge - aktiverSpieler.rohstoffe.getOrDefault(rohstoff, 0)
        if (fehlen > 0) rohstoff to fehlen else null
    }.toMap()
}

internal fun bauRohstoffKosten(bauteile: Iterable<BauteilTyp>): Map<Rohstoff, Int> =
    summiereRohstoffKosten(bauteile.map(BauteilTyp::kosten))

internal fun summiereRohstoffKosten(
    kosten: Iterable<Map<Rohstoff, Int>>,
): Map<Rohstoff, Int> =
    kosten
        .flatMap(Map<Rohstoff, Int>::entries)
        .groupingBy { eintrag -> eintrag.key }
        .fold(0) { summe, eintrag -> summe + eintrag.value }
        .toSortedMap(compareBy(Rohstoff::ordinal))

internal fun marktpreisSumme(
    kosten: Map<Rohstoff, Int>,
    marktpreise: Map<Rohstoff, Geld>,
): Geld? {
    if (kosten.any { (rohstoff, menge) -> menge > 0 && rohstoff !in marktpreise }) return null
    return kosten.entries.fold(Geld.NULL) { summe, (rohstoff, menge) ->
        summe + (marktpreise[rohstoff] ?: Geld.NULL) * menge
    }
}

internal fun SpielZustand.mitZusaetzlichenRohstoffen(
    mengen: Map<Rohstoff, Int>,
): SpielZustand {
    if (mengen.isEmpty()) return this
    val aktiver = aktiverSpieler ?: return this
    return copy(
        spieler = spieler.map { bestand ->
            if (bestand.id != aktiver) {
                bestand
            } else {
                bestand.copy(
                    rohstoffe = (bestand.rohstoffe.keys + mengen.keys).associateWith { rohstoff ->
                        bestand.rohstoffe.getOrDefault(rohstoff, 0) + mengen.getOrDefault(rohstoff, 0)
                    }.filterValues { menge -> menge > 0 },
                )
            }
        },
    )
}

internal fun Rohstoff.bauName(): String = kartenName()

internal fun Map<Rohstoff, Int>.alsKostenText(): String = if (isEmpty()) {
    "keine"
} else {
    entries.joinToString { (rohstoff, menge) -> "$menge × ${rohstoff.bauName()}" }
}

internal fun Geld?.alsPreisText(): String = this?.zuMarkString() ?: "nicht verfügbar"
