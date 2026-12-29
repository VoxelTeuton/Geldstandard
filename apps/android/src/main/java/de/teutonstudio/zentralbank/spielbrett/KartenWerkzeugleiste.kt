package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.bauteilIconPfadOderNull

private val militaerWerkzeuge = setOf(
    SpielKartenWerkzeug.PANZER_BAUEN, SpielKartenWerkzeug.KRIEGSSCHIFF_BAUEN,
    SpielKartenWerkzeug.TRUPPE_BEWEGEN, SpielKartenWerkzeug.TRUPPE_ENTFERNEN,
    SpielKartenWerkzeug.ECKE_BELAGERN,
)

@Composable
internal fun StartbauLeiste(
    offen: Boolean,
    umschalten: () -> Unit,
    modifier: Modifier,
    werkzeug: SpielKartenWerkzeug?,
    werkzeuge: List<SpielKartenWerkzeug>,
    beiWerkzeug: (SpielKartenWerkzeug) -> Unit,
    restbestand: Map<BauteilTyp, Int>,
    freieWirtschaft: Int,
    anzahl: Int,
    fehlermeldung: String?,
    bestaetigenAktiv: Boolean,
    beiBestaetigen: () -> Unit,
) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val pflichten = anzahl + restbestand.values.sum() + freieWirtschaft
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Startaufstellung", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = umschalten) { Text(if (offen) "Einklappen" else "Auswahl") }
        }
        if (pflichten > 0) LinearProgressIndicator(progress = { anzahl.toFloat() / pflichten }, modifier = Modifier.fillMaxWidth())
        Text("$anzahl platziert · ${restbestand.values.sum() + freieWirtschaft} offen",
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall)
        if (!offen) return@Column
        if (freieWirtschaft > 0) Text("Freie Wirtschaftsregionen: $freieWirtschaft",
            style = MaterialTheme.typography.bodySmall)
        if (werkzeug != null) {
            werkzeuge.groupBy { it.ziel }.forEach { (ort, gruppe) ->
                Text(when (ort) {
                    KartenZielModus.ECKE -> "Standorte"
                    KartenZielModus.KANTE -> "Verbindungen"
                    else -> "Wirtschaft"
                }, style = MaterialTheme.typography.labelLarge)
                WerkzeugChips(gruppe, werkzeug, beiWerkzeug, restbestand)
            }
        }
        Text("Antippen zum Bauen. Erneut antippen zum Entfernen.",
            style = MaterialTheme.typography.bodySmall)
        fehlermeldung?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Button(onClick = beiBestaetigen, enabled = bestaetigenAktiv,
            modifier = Modifier.fillMaxWidth().testTag("startaufstellung-bestaetigen")) {
            Text("Aufstellung bestätigen")
        }
    }
}

@Composable
internal fun SpielWerkzeugleiste(
    modifier: Modifier,
    werkzeug: SpielKartenWerkzeug,
    militaerAktiv: Boolean,
    beiWerkzeug: (SpielKartenWerkzeug) -> Unit,
    beiRueckgaengig: () -> Unit,
    beiWiederholen: () -> Unit,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val sichtbareWerkzeuge = if (militaerAktiv) SpielKartenWerkzeug.entries else SpielKartenWerkzeug.entries - militaerWerkzeuge
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = beiRueckgaengig) { Text("Rückgängig") }
            OutlinedButton(onClick = beiWiederholen) { Text("Wiederholen") }
        }
        Text("Ecke", style = MaterialTheme.typography.titleSmall)
        WerkzeugChips(
            werkzeuge = sichtbareWerkzeuge.filter { it.ziel == KartenZielModus.ECKE }
                .filterNot {
                    it == SpielKartenWerkzeug.HAUPTBAHNHOF ||
                        it == SpielKartenWerkzeug.AUFWERTEN
                },
            ausgewaehlt = werkzeug,
            beiWerkzeug = beiWerkzeug,
        )
        Text("Kante", style = MaterialTheme.typography.titleSmall)
        WerkzeugChips(
            werkzeuge = sichtbareWerkzeuge.filter {
                it.ziel == KartenZielModus.KANTE &&
                    it != SpielKartenWerkzeug.TRUPPE_BEWEGEN
            },
            ausgewaehlt = werkzeug,
            beiWerkzeug = beiWerkzeug,
        )
        Text("Feld", style = MaterialTheme.typography.titleSmall)
        WerkzeugChips(
            werkzeuge = sichtbareWerkzeuge.filter {
                it.ziel == KartenZielModus.FELD
            },
            ausgewaehlt = werkzeug,
            beiWerkzeug = beiWerkzeug,
        )
    }
}

@Composable
private fun WerkzeugChips(
    werkzeuge: List<SpielKartenWerkzeug>,
    ausgewaehlt: SpielKartenWerkzeug,
    beiWerkzeug: (SpielKartenWerkzeug) -> Unit,
    mengen: Map<BauteilTyp, Int> = emptyMap(),
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        werkzeuge.forEach { eintrag ->
            FilterChip(
                modifier = Modifier.heightIn(min = 48.dp),
                selected = ausgewaehlt == eintrag,
                onClick = { beiWerkzeug(eintrag) },
                leadingIcon = eintrag.startBauteil?.bauteilIconPfadOderNull()?.let { iconPfad ->
                    {
                        Image(
                            painter = painterResource(iconPfad),
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                },
                label = {
                    val menge = eintrag.startBauteil?.let { mengen[it] }
                    val beschriftung = if (menge == null) {
                        eintrag.beschriftung
                    } else {
                        "${eintrag.beschriftung} · $menge"
                    }
                    Text(beschriftung)
                },
            )
        }
    }
}
