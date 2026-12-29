package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

/** Im Rohstoffstandard gibt es Mengen und paarweise Kurse, aber keine Geldpreise. */
@Composable
internal fun KapitelMarktbilanz(z: SpielZustand, art: Marktart,
                                zurueck: ()->Unit, paarWaehlen: (Kurs)->Unit) {
    val k = requireNotNull(z.kapitel)
    val tausch = art==Marktart.TAUSCH || art==Marktart.STEG
    val waren = k.marktwaren(art)
    val kurse = k.handel.kurse.filter { it.a in waren && it.b in waren }
    var mengen by rememberSaveable { mutableStateOf(false) }
    AlertDialog(onDismissRequest=zurueck, title={
        Column {
            Text("Marktdaten")
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(!mengen,{ mengen=false },{ Text(if (tausch) "Tauschkurse" else "Preise") })
                FilterChip(mengen,{ mengen=true },{ Text("Mengen") })
            }
        }
    }, confirmButton={
        Nebentaste("Zurück zum Handel",beiKlick=zurueck)
    },text={
        LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)) {
            if (tausch && !mengen) {
                if (kurse.isEmpty()) item { Text("Noch keine gültigen Tauschkurse.") }
                else item { Text("Tippe auf ein Warenpaar, um es zu übernehmen.") }
                items(kurse) { kurs ->
                    OutlinedButton({ paarWaehlen(kurs) },Modifier.fillMaxWidth(),enabled=kurs.ganzeMengen(1)!=null) {
                        MarktPaar(kurs.a,kurs.x.kurz(),kurs.b,kurs.y.kurz())
                    }
                }
            } else {
                item {
                    Text(when {
                        k.standard==Standard.ROHSTOFF -> "Gehandelte Mengen seit Kapitelbeginn"
                        mengen -> "Gehandelte Mengen in Runde ${z.rundenzähler+1}"
                        else -> "Marktpreis und Durchschnitt der laufenden Runde"
                    })
                }
                items(waren) { w ->
                    val umsatz = k.handel.umsaetze[w]
                    val menge = when {
                        k.standard!=Standard.ROHSTOFF -> umsatz?.menge ?: 0L
                        w==Rohstoff.GOLD -> k.handel.kilo
                        else -> k.handel.volumen.getOrDefault(w,0L)
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        WarenBild(w)
                        Text(w.titel(),Modifier.weight(1f))
                        if (mengen) Text(menge.toString(),style=MaterialTheme.typography.titleMedium)
                        else Column(horizontalAlignment=Alignment.End) {
                            Text(z.marktpreise[w]?.anzeige(k) ?: "–")
                            if (umsatz!=null) Text("Ø ${umsatz.preis().anzeige(k)}")
                        }
                    }
                }
            }
        }
    })
}
