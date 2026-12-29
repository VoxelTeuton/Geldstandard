package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.datenbank.AnleiheAnzeige
import de.teutonstudio.zentralbank.datenbank.Bauteil
import de.teutonstudio.zentralbank.datenbank.Runde
import de.teutonstudio.zentralbank.datenbank.Spiel
import de.teutonstudio.zentralbank.datenbank.Spieler
import de.teutonstudio.zentralbank.datenbank.Verwaltungsstandort
import de.teutonstudio.zentralbank.datenbank.Wirtschaftsregionen
import de.teutonstudio.zentralbank.schnittstelle.DiagrammLegendenEintrag
import de.teutonstudio.zentralbank.schnittstelle.ModiPad15
import de.teutonstudio.zentralbank.schnittstelle.ModiPad5
import de.teutonstudio.zentralbank.schnittstelle.UmschaltbareDiagrammLegende
import de.teutonstudio.zentralbank.schnittstelle.domain.SpielerFinanzstand
import de.teutonstudio.zentralbank.schnittstelle.domain.rememberBilanzDiagramm
import de.teutonstudio.zentralbank.schnittstelle.erhalteSpielerFarben
import de.teutonstudio.zentralbank.schnittstelle.ganzzahligerStueckAchsenItemPlacer
import de.teutonstudio.zentralbank.schnittstelle.leererDiagrammEintrag
import de.teutonstudio.zentralbank.schnittstelle.markBeschriftung
import de.teutonstudio.zentralbank.schnittstelle.rememberDiagrammLegendenStatus
import de.teutonstudio.zentralbank.schnittstelle.rememberEmissionsSaeulenMitGepunkteterAktuellerRunde
import de.teutonstudio.zentralbank.schnittstelle.rememberLinienMitGepunkteterAktuellerRunde
import de.teutonstudio.zentralbank.schnittstelle.rememberRundenachse
import de.teutonstudio.zentralbank.schnittstelle.stueckAchsenFormatter
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielAuswahlmenue
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sign

internal val BilanzDiagrammZoom = SemanticsPropertyKey<Float>("BilanzDiagrammZoom")
internal val BilanzDiagrammScroll = SemanticsPropertyKey<Float>("BilanzDiagrammScroll")
internal val BilanzDiagrammPunkte = SemanticsPropertyKey<List<Int>>("BilanzDiagrammPunkte")
internal val BilanzDiagrammSichtbareReihen = SemanticsPropertyKey<List<Int>>("BilanzDiagrammSichtbareReihen")

internal val EmissionsDiagrammBalken = SemanticsPropertyKey<Int>("EmissionsDiagrammBalken")
internal val EmissionsDiagrammLinienpunkte = SemanticsPropertyKey<List<Int>>("EmissionsDiagrammLinienpunkte")
internal val EmissionsDiagrammZoom = SemanticsPropertyKey<Float>("EmissionsDiagrammZoom")
internal val EmissionsDiagrammScroll = SemanticsPropertyKey<Float>("EmissionsDiagrammScroll")

internal val VerwaltungsDiagrammWerte = SemanticsPropertyKey<List<List<Double>>>("VerwaltungsDiagrammWerte")

private const val MAX_Y_ACHSE_EXPONENT = 5f

private enum class SchuldenGraphTab(val titel: String) {
    BILANZ("Bilanz"),
    ZINSEN_UND_EMISSIONEN("Leitzins & Emissionen"),
}

internal fun <T> List<T>.bisRundeFortgeschrieben(letzteRunde: Int): List<T> {
    if (isEmpty() || lastIndex >= letzteRunde) return this
    return this + List(letzteRunde - lastIndex) { last() }
}

private val relevanceStrings = listOf(
    "gezahlte",
    "fällige",
    "offene",
    "fällige & offene",
    "alle",
)

private val durationStrings = listOf(
    "kurzfristig",
    "mittelfristig",
    "langfristig",
    "alle",
)

fun List<Spieler>.bauSaldoZurRunde(runde: Int): Map<String, Map<Bauteil, Int>> =
    associate { spieler ->
        spieler.name to buildMap {
            putAll(spieler.erhalteBauSaldoZurRunde(runde))
        }
    }

private fun Color.abgedunkelt(anteil: Float): Color = Color(
    red = red * (1f - anteil),
    green = green * (1f - anteil),
    blue = blue * (1f - anteil),
    alpha = alpha,
)

fun fiatWoodoo(
    liste: List<Int>,
    saldodebt: List<Int>,
    maxG: Int,
): List<Int> {
    if (liste.isEmpty() || saldodebt.isEmpty()) return emptyList()

    val reversed = saldodebt.reversed()

    val sd = List(saldodebt.size) { idx ->
        when {
            idx + 2 < reversed.size ->
                abs((3 * reversed[idx] + 2 * reversed[idx + 1] + reversed[idx + 2]) / 6f).toInt()

            idx + 1 < reversed.size ->
                abs((2 * reversed[idx] + reversed[idx + 1]) / 3f).toInt()

            else ->
                abs(reversed[idx])
        }.coerceAtLeast(1)
    }.reversed()

    return liste.mapIndexed { idx, y ->
        val sdx = sd.getOrNull(idx)?.coerceAtLeast(1) ?: 1
        val max = abs(maxG.toFloat() / sdx.toFloat()).coerceAtLeast(1f)
        val rel = abs(y.toFloat() / sdx.toFloat())

        if (rel > 0.9f && max > 1f) {
            ((rel - 1f) / (3f * max - 3f) + 2f / 3f).toInt()
        } else {
            (rel * 2f / 3f).toInt()
        }
    }
}

private fun Double.vonExponentiellerAchse(
    exponent: Float,
    maximalbetrag: Double,
): Double {
    if (exponent <= 1f || maximalbetrag <= 0.0 || this == 0.0) return this
    return sign * maximalbetrag *
        (abs(this) / maximalbetrag).pow(exponent.toDouble())
}

private fun exponentiellerMarkAchsenFormatter(
    exponent: Float,
    maximalbetrag: Double,
) = CartesianValueFormatter { _, value, _ ->
    val originalwert = value.vonExponentiellerAchse(exponent, maximalbetrag)
    val gerundet = originalwert.roundToLong()
    val beschriftung = if (abs(originalwert - gerundet) < 0.0001) {
        gerundet.toString()
    } else {
        String.format(Locale.GERMANY, "%.1f", originalwert)
    }
    markBeschriftung(beschriftung)
}

@Composable
private fun SchuldenGraphTabAuswahl(
    ausgewählterTab: SchuldenGraphTab,
    onTabAuswahl: (SchuldenGraphTab) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SchuldenGraphTab.entries.forEach { tab ->
            FilterChip(
                selected = ausgewählterTab == tab,
                onClick = { onTabAuswahl(tab) },
                label = { Text(tab.titel) },
            )
        }
    }
}

@Composable
fun Header(
    modifierChoseLegende: Modifier = Modifier.scale(.75f),
    modifierChoseLabel: Modifier = Modifier.scale(1.1f),
    spiel: Spiel,
    finanzverlauf: List<SpielerFinanzstand>?,
    spielerBauSaldo: Map<String, Map<Bauteil, Int>>,
    ausgewählterSpieler: String,
    selectedRound: Int?,
    selectedRelevance: String,
    selectedDuration: String,
    showManagementView: Boolean,
    onChosePlayer: (String) -> Unit,
    onChoseRound: (Int) -> Unit,
    onChoseRelevance: (String) -> Unit,
    onChoseDuration: (String) -> Unit,
    onChangeView: () -> Unit,
    content: @Composable () -> Unit,
) {
    var yAchsenExponent by remember { mutableFloatStateOf(1f) }
    var graphTab by remember { mutableStateOf(SchuldenGraphTab.BILANZ) }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (showManagementView) {
            ManagementChart(
                selectedPlayer = ausgewählterSpieler,
                selectedRound = selectedRound,
                aktuelleRunde = spiel.aktuelleRunde,
                spielerBauSaldo = spielerBauSaldo,
                anleihen = spiel.anleihen,
            )
        } else {
            val globaleAnsicht = ausgewählterSpieler == GLOBAL_PLAYER
            val angezeigterGraphTab = if (globaleAnsicht) {
                graphTab
            } else {
                SchuldenGraphTab.BILANZ
            }
            val tabAuswahl: (@Composable () -> Unit)? = if (globaleAnsicht) {
                {
                    SchuldenGraphTabAuswahl(
                        ausgewählterTab = graphTab,
                        onTabAuswahl = { graphTab = it },
                    )
                }
            } else {
                null
            }

            when (angezeigterGraphTab) {
                SchuldenGraphTab.BILANZ -> if (finanzverlauf == null) {
                    SchuldenGraphHinweisCard("Finanzverlauf wird aufbereitet …", tabAuswahl)
                } else BalanceChart(
                    spiel = spiel,
                    finanzverlauf = finanzverlauf,
                    ausgewählterSpieler = ausgewählterSpieler,
                    yAchsenExponent = yAchsenExponent,
                    onYAchsenExponentChange = { yAchsenExponent = it },
                    tabAuswahl = tabAuswahl,
                )
                SchuldenGraphTab.ZINSEN_UND_EMISSIONEN -> LeitzinsEmissionenChart(
                    spiel = spiel,
                    tabAuswahl = tabAuswahl,
                )
            }
        }

        HeaderControls(
            spiel = spiel,
            modifierChoseLegende = modifierChoseLegende,
            modifierChoseLabel = modifierChoseLabel,
            selectedPlayer = ausgewählterSpieler,
            selectedRound = selectedRound,
            selectedRelevance = selectedRelevance,
            selectedDuration = selectedDuration,
            showManagementView = showManagementView,
            onChosePlayer = onChosePlayer,
            onChoseRound = onChoseRound,
            onChoseRelevance = onChoseRelevance,
            onChoseDuration = onChoseDuration,
            onChangeView = onChangeView,
        )

        content()
    }
}

@Composable
private fun SchuldenGraphHinweisCard(
    text: String,
    tabAuswahl: (@Composable () -> Unit)?,
) {
    Card(modifier = ModiPad5) {
        Column(modifier = ModiPad5) {
            tabAuswahl?.invoke()
            Text(text = text, modifier = ModiPad5)
        }
    }
}

@Composable
private fun BalanceChart(
    spiel: Spiel,
    finanzverlauf: List<SpielerFinanzstand>,
    ausgewählterSpieler: String,
    yAchsenExponent: Float,
    onYAchsenExponentChange: (Float) -> Unit,
    tabAuswahl: (@Composable () -> Unit)?,
) {
    if (finanzverlauf.isEmpty()) {
        SchuldenGraphHinweisCard(
            "Noch keine Bilanzdaten vorhanden.",
            tabAuswahl,
        )
        return
    }

    if (ausgewählterSpieler == GLOBAL_PLAYER) {
        GlobalBalanceChart(
            spiel = spiel,
            finanzverlauf = finanzverlauf,
            yAchsenExponent = yAchsenExponent,
            onYAchsenExponentChange = onYAchsenExponentChange,
            tabAuswahl = tabAuswahl,
        )
        return
    }

    val zeitpunkt = spiel.aktuellerZeitpunkt
    val spieler = spiel.spielerListe.firstOrNull { it.name == ausgewählterSpieler }
    val spielerFarbe = erhalteSpielerFarben(spiel.spielerListe)[spieler] ?: Color.LightGray
    val legende = listOf(
        DiagrammLegendenEintrag(
            id = "bilanz-barvermoegen",
            bezeichnung = "Barvermögen",
            symbol = R.drawable.katalog_mark,
            farbe = spielerFarbe,
        ),
        DiagrammLegendenEintrag(
            id = "bilanz-marktwert",
            bezeichnung = "Marktwert",
            symbol = R.drawable.market,
            farbe = spielerFarbe.abgedunkelt(0.2f),
        ),
        DiagrammLegendenEintrag(
            id = "bilanz-schulden",
            bezeichnung = "Schulden",
            symbol = R.drawable.debt,
            farbe = spielerFarbe.abgedunkelt(0.45f),
        ),
        DiagrammLegendenEintrag(
            id = "bilanz-bankschulden",
            bezeichnung = "Bankschulden",
            symbol = R.drawable.wirtschaftseinheit_geschaeftsbank,
            farbe = spielerFarbe.abgedunkelt(0.65f),
        ),
    )
    val legendenStatus = rememberDiagrammLegendenStatus(legende)
    val sichtbareReihen = legende.indices.filter { legendenStatus.istSichtbar(legende[it].id) }
    val diagrammEintraege = sichtbareReihen.map { legende[it] }.ifEmpty { listOf(leererDiagrammEintrag) }
    val aufbereitung = rememberBilanzDiagramm(finanzverlauf, ausgewählterSpieler,
        sichtbareReihen, zeitpunkt, yAchsenExponent).value
    val scrollState = rememberVicoScrollState()
    val zoomState = rememberVicoZoomState(initialZoom = remember { Zoom.Content })

    Card(modifier = ModiPad5.testTag("bilanz-diagramm").semantics {
        this[BilanzDiagrammZoom] = zoomState.value
        this[BilanzDiagrammScroll] = scrollState.value
        this[BilanzDiagrammSichtbareReihen] = sichtbareReihen
        this[BilanzDiagrammPunkte] = (aufbereitung?.modell?.models?.singleOrNull() as? LineCartesianLayerModel)
            ?.series?.map { it.size }.orEmpty()
    }) {
        Column(modifier = ModiPad5) {
            tabAuswahl?.invoke()
            if (aufbereitung == null) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    Text("Diagramm wird aufbereitet …")
                }
            } else CartesianChartHost(
                modifier = ModiPad5.testTag("bilanz-plot"),
                chart = rememberCartesianChart(
                    rememberLineCartesianLayer(
                        lineProvider = LineCartesianLayer.LineProvider.series(
                            rememberLinienMitGepunkteterAktuellerRunde(
                                eintraege = diagrammEintraege,
                            )
                        ),
                    ),
                    endAxis = VerticalAxis.rememberEnd(
                        valueFormatter = exponentiellerMarkAchsenFormatter(
                            exponent = yAchsenExponent,
                            maximalbetrag = aufbereitung.maximalbetrag,
                        ),
                    ),
                    bottomAxis = rememberRundenachse(zeitpunkt),
                ),
                model = aufbereitung.modell,
                scrollState = scrollState,
                zoomState = zoomState,
            )

            SchuldenLegendenZeile(
                yAchsenExponent = yAchsenExponent,
                onYAchsenExponentChange = onYAchsenExponentChange,
                legende = legende,
                legendenStatus = legendenStatus,
            )
        }
    }
}

@Composable
private fun GlobalBalanceChart(
    spiel: Spiel,
    finanzverlauf: List<SpielerFinanzstand>,
    yAchsenExponent: Float,
    onYAchsenExponentChange: (Float) -> Unit,
    tabAuswahl: (@Composable () -> Unit)?,
) {
    val zeitpunkt = spiel.aktuellerZeitpunkt
    val legende = listOf(
        DiagrammLegendenEintrag(
            id = "spieler-barvermoegen",
            bezeichnung = "Spieler-Barvermögen",
            symbol = R.drawable.siedler,
            farbe = Color(0xFF90A4AE),
        ),
        DiagrammLegendenEintrag(
            id = "global-barvermoegen",
            bezeichnung = "Globales Barvermögen",
            symbol = R.drawable.katalog_mark,
            farbe = Color(0xFF607D8B),
        ),
        DiagrammLegendenEintrag(
            id = "global-schulden",
            bezeichnung = "Globale Schulden",
            symbol = R.drawable.debt,
            farbe = Color(0xFF9A6B5A),
        ),
        DiagrammLegendenEintrag(
            id = "global-zinsgewinne",
            bezeichnung = "Bankkonto",
            symbol = R.drawable.wirtschaftseinheit_geschaeftsbank,
            farbe = Color(0xFF8A7552),
        ),
    )
    val legendenStatus = rememberDiagrammLegendenStatus(legende)
    val sichtbareReihen = legende.indices.filter { legendenStatus.istSichtbar(legende[it].id) }
    val diagrammEintraege = sichtbareReihen.map { legende[it] }.ifEmpty { listOf(leererDiagrammEintrag) }
    val aufbereitung = rememberBilanzDiagramm(finanzverlauf, null,
        sichtbareReihen, zeitpunkt, yAchsenExponent).value
    val scrollState = rememberVicoScrollState()
    val zoomState = rememberVicoZoomState(initialZoom = remember { Zoom.Content })

    Card(modifier = ModiPad5.testTag("bilanz-diagramm").semantics {
        this[BilanzDiagrammZoom] = zoomState.value
        this[BilanzDiagrammScroll] = scrollState.value
        this[BilanzDiagrammSichtbareReihen] = sichtbareReihen
        this[BilanzDiagrammPunkte] = (aufbereitung?.modell?.models?.singleOrNull() as? LineCartesianLayerModel)
            ?.series?.map { it.size }.orEmpty()
    }) {
        Column(modifier = ModiPad5) {
            tabAuswahl?.invoke()
            if (aufbereitung == null) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    Text("Diagramm wird aufbereitet …")
                }
            } else CartesianChartHost(
                modifier = ModiPad5.testTag("bilanz-plot"),
                chart = rememberCartesianChart(
                    rememberLineCartesianLayer(
                        lineProvider = LineCartesianLayer.LineProvider.series(
                            rememberLinienMitGepunkteterAktuellerRunde(
                                eintraege = diagrammEintraege,
                            )
                        ),
                    ),
                    endAxis = VerticalAxis.rememberEnd(
                        valueFormatter = exponentiellerMarkAchsenFormatter(
                            exponent = yAchsenExponent,
                            maximalbetrag = aufbereitung.maximalbetrag,
                        ),
                    ),
                    bottomAxis = rememberRundenachse(zeitpunkt),
                ),
                model = aufbereitung.modell,
                scrollState = scrollState,
                zoomState = zoomState,
            )

            SchuldenLegendenZeile(
                yAchsenExponent = yAchsenExponent,
                onYAchsenExponentChange = onYAchsenExponentChange,
                legende = legende,
                legendenStatus = legendenStatus,
            )
        }
    }
}

@Composable
internal fun LeitzinsEmissionenChart(
    spiel: Spiel,
    tabAuswahl: (@Composable () -> Unit)?,
) {
    val zeitpunkt = spiel.aktuellerZeitpunkt
    val runden = spiel.rundenListe
    val aktuellerZins = spiel.aktuellerLeitzinssatz
    val anleihen = spiel.anleihen
    val emissionsWerte = remember(anleihen) {
        anleihen.map { EmissionsAnleihe(it.emittiert, it.schuldiger.name, it.sondervermoegen, it.unvermoegen) }
    }
    val aufbereitung = rememberEmissionsDiagramm(emissionsWerte, runden, spiel.spielerStringListe,
        aktuellerZins, spiel.letzteSchuldenProjektionsrunde, zeitpunkt).value
    val scrollState = rememberVicoScrollState()
    val zoomState = rememberVicoZoomState(initialZoom = remember { Zoom.Content })
    val spielerFarben = erhalteSpielerFarben(spiel.spielerListe)
    val spielerLegende = spiel.spielerListe.associate { spieler ->
        spieler.name to DiagrammLegendenEintrag(
            id = "emissionszins:${spieler.name}",
            bezeichnung = spieler.name,
            symbol = R.drawable.siedler,
            farbe = spielerFarben[spieler] ?: Color.Gray,
        )
    }
    val emissionsBalken = aufbereitung?.balken.orEmpty()
    val saeulenLegende = remember(emissionsBalken, spielerLegende) {
        emissionsBalken.map { spielerLegende.getValue(it.schuldiger) }
    }
    val leitzinsLegende = DiagrammLegendenEintrag(
        id = "leitzins",
        bezeichnung = "Leitzins",
        symbol = R.drawable.katalog_mark,
        farbe = Color(0xFF37474F),
    )
    val emissionsLegende = spiel.spielerListe.mapNotNull { spieler ->
        spielerLegende[spieler.name]?.takeIf { eintrag ->
            spieler.name in aufbereitung?.emittenten.orEmpty()
        }
    }
    val legende = listOf(leitzinsLegende) + emissionsLegende
    val legendenStatus = rememberDiagrammLegendenStatus(legende)
    val linienLayer = rememberLineCartesianLayer(
        lineProvider = LineCartesianLayer.LineProvider.series(
            rememberLinienMitGepunkteterAktuellerRunde(
                eintraege = listOf(leitzinsLegende),
            )
        )
    )
    val prozentFormatter = remember {
        CartesianValueFormatter { _, value, _ ->
            String.format(Locale.GERMANY, "%.1f %%", value)
        }
    }
    val endAchse = VerticalAxis.rememberEnd(valueFormatter = prozentFormatter)
    val rundenAchse = rememberRundenachse(zeitpunkt)
    val chart = if (emissionsBalken.isEmpty()) {
        rememberCartesianChart(
            linienLayer,
            endAxis = endAchse,
            bottomAxis = rundenAchse,
        )
    } else {
        rememberCartesianChart(
            rememberEmissionsSaeulenMitGepunkteterAktuellerRunde(
                eintraege = saeulenLegende,
                prognoseAbX = zeitpunkt.prognoseAbX,
            ),
            linienLayer,
            endAxis = endAchse,
            bottomAxis = rundenAchse,
        )
    }

    Card(modifier = ModiPad5.testTag("emissions-diagramm").semantics {
        this[EmissionsDiagrammBalken] = emissionsBalken.size
        this[EmissionsDiagrammLinienpunkte] = (aufbereitung?.modell?.models?.lastOrNull() as? LineCartesianLayerModel)
            ?.series?.map { it.size }.orEmpty()
        this[EmissionsDiagrammZoom] = zoomState.value
        this[EmissionsDiagrammScroll] = scrollState.value
    }) {
        Column(modifier = ModiPad5) {
            tabAuswahl?.invoke()
            Text(
                text = "Leitzins und Anleihenzins bei Emission",
                fontSize = 18.sp,
                modifier = ModiPad5,
            )
            if (aufbereitung == null) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    Text("Emissionsdiagramm wird aufbereitet …")
                }
            } else CartesianChartHost(
                modifier = ModiPad5.testTag("emissions-plot"),
                chart = chart,
                model = aufbereitung.modell,
                scrollState = scrollState,
                zoomState = zoomState,
            )
            UmschaltbareDiagrammLegende(
                eintraege = legende,
                status = legendenStatus,
                interaktiv = false,
            )
        }
    }
}

@Composable
private fun SchuldenLegendenZeile(
    yAchsenExponent: Float,
    onYAchsenExponentChange: (Float) -> Unit,
    legende: List<DiagrammLegendenEintrag>,
    legendenStatus: de.teutonstudio.zentralbank.schnittstelle.DiagrammLegendenStatus,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.width(150.dp).padding(start = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (yAchsenExponent <= 1f) {
                    "Y-Achse: linear"
                } else {
                    "Y-Exponent: ${String.format(Locale.GERMANY, "%.1f", yAchsenExponent)}"
                },
                fontSize = 10.sp,
            )
            Slider(
                value = yAchsenExponent,
                onValueChange = onYAchsenExponentChange,
                valueRange = 1f..MAX_Y_ACHSE_EXPONENT,
            )
        }
        UmschaltbareDiagrammLegende(
            eintraege = legende,
            status = legendenStatus,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun ManagementChart(
    selectedPlayer: String,
    selectedRound: Int?,
    aktuelleRunde: Int,
    spielerBauSaldo: Map<String, Map<Bauteil, Int>>,
    anleihen: Set<AnleiheAnzeige>,
) {
    val currentRound = selectedRound ?: aktuelleRunde
    val spielerAusgewaehlt = selectedPlayer != GLOBAL_PLAYER

    val bauSaldo = spielerBauSaldo[selectedPlayer].orEmpty()

    val indexWerte = remember(anleihen) {
        anleihen.map { VerwaltungsAnleihe(it.schuldiger.name, it.laufzeit, it.faelligkeit) }
    }
    val index = rememberVerwaltungsAnleihenIndex(indexWerte).value
    val anleihenSortiert = remember(index, selectedPlayer, currentRound) {
        index?.anzahl(selectedPlayer, currentRound) ?: listOf(0, 0, 0)
    }
    val bereit = !spielerAusgewaehlt || index != null

    val verwaltungsLimit = listOf(
        bauSaldo.sumOf(Verwaltungsstandort.BAHNHOF, Verwaltungsstandort.HAFEN),
        bauSaldo.sumOf(Verwaltungsstandort.GROSSBAHNHOF, Verwaltungsstandort.GROSSHAFEN),
        bauSaldo[Wirtschaftsregionen.GESCHÄFTSBANK] ?: 0,
    )

    val legende = listOf(
        DiagrammLegendenEintrag(
            id = "verwaltung-anleihen",
            bezeichnung = "Anleihen",
            symbol = R.drawable.anleihe,
            farbe = Color(0xFF607D8B),
        ),
        DiagrammLegendenEintrag(
            id = "verwaltung-standorte",
            bezeichnung = "Standorte / Banken",
            symbol = R.drawable.verwaltungsstandort_bahnhof,
            farbe = Color(0xFF8A7552),
        ),
    )
    val reihen = listOf(
        legende[0] to anleihenSortiert,
        legende[1] to verwaltungsLimit,
    )
    val legendenStatus = rememberDiagrammLegendenStatus(legende)
    val sichtbareReihen = reihen.filter { (eintrag, _) ->
        spielerAusgewaehlt && legendenStatus.istSichtbar(eintrag.id)
    }
    val diagrammEintraege = sichtbareReihen
        .map { (eintrag, _) -> eintrag }
        .ifEmpty { listOf(leererDiagrammEintrag) }

    // Nur sechs Zahlen: synchrones Modell verhindert alte Werte nach Rundenwechsel.
    val modell = remember(sichtbareReihen, bereit) {
        CartesianChartModel(ColumnCartesianLayerModel.build {
            if (!bereit || sichtbareReihen.isEmpty()) series(listOf(0, 0, 0))
            else sichtbareReihen.forEach { (_, werte) -> series(werte) }
        })
    }
    val scrollState = rememberVicoScrollState()
    val zoomState = rememberVicoZoomState(initialZoom = remember { Zoom.Content })

    val labels = listOf(
        "kurzfristig",
        "mittelfristig",
        "langfristig",
    )

    Card(modifier = ModiPad5.testTag("verwaltungs-diagramm").semantics {
        this[VerwaltungsDiagrammWerte] = (modell.models.single() as ColumnCartesianLayerModel)
            .series.map { reihe -> reihe.map { it.y } }
    }) {
        Column(modifier = ModiPad5) {
            if (!bereit) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    Text("Anleihenbestand wird aufbereitet …")
                }
            } else CartesianChartHost(
                modifier = ModiPad5.testTag("verwaltungs-plot"),
                chart = rememberCartesianChart(
                    rememberColumnCartesianLayer(
                        columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                            diagrammEintraege.map { eintrag ->
                                rememberLineComponent(
                                    fill = Fill(eintrag.farbe),
                                    thickness = 8.dp,
                                )
                            }
                        )
                    ),
                    endAxis = VerticalAxis.rememberEnd(
                        valueFormatter = stueckAchsenFormatter,
                        itemPlacer = ganzzahligerStueckAchsenItemPlacer,
                    ),
                    bottomAxis = HorizontalAxis.rememberBottom(
                        valueFormatter = CartesianValueFormatter { _, value, _ ->
                            labels.getOrNull(value.toInt()) ?: ""
                        }
                    ),
                ),
                model = modell,
                scrollState = scrollState,
                zoomState = zoomState,
            )

            UmschaltbareDiagrammLegende(
                eintraege = legende,
                status = legendenStatus,
            )
        }
    }
}

private fun Map<Bauteil, Int>.sumOf(vararg bauteile: Bauteil): Int {
    return bauteile.sumOf { this[it] ?: 0 }
}

@Composable
private fun HeaderControls(
    spiel: Spiel,
    modifierChoseLegende: Modifier,
    modifierChoseLabel: Modifier,
    selectedPlayer: String,
    selectedRound: Int?,
    selectedRelevance: String,
    selectedDuration: String,
    showManagementView: Boolean,
    onChosePlayer: (String) -> Unit,
    onChoseRound: (Int) -> Unit,
    onChoseRelevance: (String) -> Unit,
    onChoseDuration: (String) -> Unit,
    onChangeView: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
        HeaderDropdownCard(
            title = "Siedler:",
            value = selectedPlayer,
            liste = spiel.spielerStringListe + GLOBAL_PLAYER,
            modifierChoseLegende = modifierChoseLegende,
            modifierChoseLabel = modifierChoseLabel,
            beiAuswahl = onChosePlayer,
        )
        HeaderDropdownCard(
            title = "Dauer:",
            value = selectedDuration,
            liste = durationStrings,
            modifierChoseLegende = modifierChoseLegende,
            modifierChoseLabel = modifierChoseLabel,
            beiAuswahl = onChoseDuration,
        )

        if (showManagementView) {
            HeaderDropdownCard(
                title = "Runde:",
                value = selectedRound?.toString() ?: "–",
                liste = remember(spiel.aktuelleRunde) { List(spiel.aktuelleRunde) { it.toString() }.reversed() },
                modifierChoseLegende = modifierChoseLegende,
                modifierChoseLabel = modifierChoseLabel,
                beiAuswahl = { onChoseRound(it.toInt()) }
            )
        } else {
            HeaderDropdownCard(
                title = "Relevanz:",
                value = selectedRelevance,
                liste = relevanceStrings,
                modifierChoseLegende = modifierChoseLegende,
                modifierChoseLabel = modifierChoseLabel,
                centerValue = true,
                beiAuswahl = onChoseRelevance,
            )
        }

        Card(
            modifier = ModiPad5,
            onClick = onChangeView,
        ) {
            Column(modifier = Modifier.padding(15.dp)) {
                Text(
                    text = "Ansicht:",
                    modifier = modifierChoseLegende,
                )
                Text(
                    text = if (showManagementView) "Verwaltung" else "Kreditwürdigkeit",
                    fontSize = 25.sp,
                    modifier = modifierChoseLabel,
                )
            }
        }
        }
    }
}


@Composable
internal fun HeaderDropdownCard(
    title: String, value: String,
    liste: List<String>,
    modifierChoseLegende: Modifier,
    modifierChoseLabel: Modifier,
    centerValue: Boolean = false,
    beiAuswahl: (String) -> Unit,
) {
    var ausgeklappt by remember { mutableStateOf(false) }
    Card(modifier = ModiPad5, onClick = { ausgeklappt = !ausgeklappt }) {
        Column(modifier = ModiPad15) {
            Text(text = title, modifier = modifierChoseLegende)
            Text(
                text = value,
                fontSize = 25.sp,
                modifier = if (centerValue) {
                    modifierChoseLabel.align(Alignment.CenterHorizontally)
                } else {
                    modifierChoseLabel
                },
            )
        }
        SpielAuswahlmenue(expanded = ausgeklappt, onDismissRequest = { ausgeklappt = false }) {
            LazyColumn(Modifier.width(360.dp).height(minOf(400.dp, (liste.size * 48f).dp))
                .testTag("anleihen-filter:$title")) {
                itemsIndexed(liste, key = { index, _ -> index }, contentType = { _, _ -> "filteroption" }) { _, option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = {
                        beiAuswahl(option)
                        ausgeklappt = false
                    })
                }
            }
        }
    }
}
