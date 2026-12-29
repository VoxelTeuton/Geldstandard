package de.teutonstudio.zentralbank.schnittstelle.kategorien

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.datenbank.Anleihe
import de.teutonstudio.zentralbank.datenbank.AnleiheAblaufArt
import de.teutonstudio.zentralbank.datenbank.AnleiheAblaufEintrag
import de.teutonstudio.zentralbank.datenbank.AnleiheAnzeige
import de.teutonstudio.zentralbank.datenbank.AnleiheStatus
import de.teutonstudio.zentralbank.datenbank.Runde
import de.teutonstudio.zentralbank.datenbank.Spiel
import de.teutonstudio.zentralbank.datenbank.zuMark
import de.teutonstudio.zentralbank.schnittstelle.lesbareSchriftfarbe
import de.teutonstudio.zentralbank.schnittstelle.mitAblaufRundentrenner
import de.teutonstudio.zentralbank.schnittstelle.rememberAblaufSpaltenbreite
import java.util.Locale
import kotlin.math.abs

private val anleiheAbgelaufenFarbe = Color(0xFFC7C7C7)
private const val ZINSWERTE_ERKLAERUNG =
    "Anleihenzinssatz bei Leitzinssatz: prozentuale Abweichung"

internal data class AnleiheZinsvergleich(
    val leitzins: Double,
    val anleihenzins: Double,
    val relativeAbweichung: Double?,
)

internal fun berechneAnleiheZinsvergleich(
    anleihe: Anleihe,
    leitzins: Float,
): AnleiheZinsvergleich {
    val nennwert = anleihe.sondervermögen.toDoubleOderNull()
    val anleihenzins = if (nennwert == 0.0) {
        0.0
    } else {
        anleihe.unvermögen.toDoubleOderNull() / nennwert * 100.0
    }
    val relativeAbweichung = if (leitzins == 0f) {
        null
    } else {
        (anleihenzins / leitzins.toDouble() - 1.0) * 100.0
    }
    return AnleiheZinsvergleich(
        leitzins = leitzins.toDouble(),
        anleihenzins = anleihenzins,
        relativeAbweichung = relativeAbweichung,
    )
}

@Composable
internal fun AnleiheAblauf(
    spiel: Spiel,
    aktuelleRunde: Int,
    eintrag: AnleiheAnzeige,
) {
    val ablauf = remember(eintrag) { eintrag.erhalteAblauf() }
    var eingeklappteRunden by remember(eintrag) { mutableStateOf(emptySet<Int>()) }
    var zeigeBuchungssatz by remember(eintrag) { mutableStateOf(false) }
    val ablaufScrollState = rememberLazyListState()
    val tabellenScrollState = rememberScrollState()
    val rundenGruppen = remember(ablauf) {
        ablauf
            .groupBy { ereignis -> ereignis.runde }
            .mapValues { (_, ereignisse) ->
                ereignisse.sortedByDescending { ereignis -> ereignis.art.reihenfolge }
            }
            .toSortedMap(reverseOrder())
    }
    val alleRundenEingeklappt = rundenGruppen.isNotEmpty() &&
        rundenGruppen.keys.all(eingeklappteRunden::contains)
    val zeilen = remember(rundenGruppen, eingeklappteRunden) {
        buildList {
            rundenGruppen.entries.forEachIndexed { rundenIndex, (runde, ereignisse) ->
                if (runde in eingeklappteRunden) {
                    add(AnleiheAblaufZeile(runde, null, rundenIndex > 0))
                } else {
                    ereignisse.forEachIndexed { index, ereignis ->
                        add(AnleiheAblaufZeile(runde, ereignis, rundenIndex > 0 && index == 0))
                    }
                }
            }
        }
    }
    val beiAllenRundenKlick = {
        eingeklappteRunden = if (alleRundenEingeklappt) {
            emptySet()
        } else {
            rundenGruppen.keys
        }
    }
    val runden = spiel.rundenListe
    val aktuellerZins = spiel.aktuellerLeitzinssatz
    val leitzinsVerlauf = remember(runden, aktuellerZins) { LeitzinsVerlauf(runden, aktuellerZins) }
    val zinswertTexte = remember(ablauf, eintrag, leitzinsVerlauf) {
        // Für die Spaltenbreite genügt jeder tatsächlich verwendete Zinssatz einmal.
        ablauf.asSequence()
            .filter { it.art != AnleiheAblaufArt.HANDEL }
            .map { leitzinsVerlauf[it.runde] }
            .distinct()
            .map { leitzins ->
                formatiereAnleiheZinsvergleich(
                    berechneAnleiheZinsvergleich(anleihe = eintrag.anleihe, leitzins = leitzins)
                )
            }.toList()
    }
    val spaltenbreiten = AnleiheAblaufSpaltenbreiten(
        runde = maxOf(
            rememberAblaufSpaltenbreite(listOf("Runde"), 11.sp, 8.dp),
            rememberAblaufSpaltenbreite(rundenGruppen.keys.map(Int::toString), 12.sp, 8.dp),
        ),
        zinswerte = maxOf(
            rememberAblaufSpaltenbreite(
                listOf("Zinswerte"),
                11.sp,
                8.dp,
                FontWeight.SemiBold,
            ),
            rememberAblaufSpaltenbreite(listOf(ZINSWERTE_ERKLAERUNG), 9.sp, 8.dp),
            rememberAblaufSpaltenbreite(
                zinswertTexte,
                10.sp,
                8.dp,
                FontWeight.SemiBold,
            ),
        ),
        zahlungsempfaenger = maxOf(
            rememberAblaufSpaltenbreite(
                listOf(if (zeigeBuchungssatz) "Emittent an Halter" else "Zahlungsempfänger"),
                11.sp,
                84.dp,
            ),
            rememberAblaufSpaltenbreite(
                ablauf.map { ereignis ->
                    if (zeigeBuchungssatz) {
                        ereignis.buchungssatz
                    } else {
                        ereignis.zahlungsempfaenger.name
                    }
                } + rundenGruppen.values.map { ereignisse -> "${ereignisse.size} Zahlungen" },
                12.sp,
                16.dp,
            ),
        ),
        betrag = maxOf(
            rememberAblaufSpaltenbreite(listOf("Betrag"), 11.sp, 8.dp),
            rememberAblaufSpaltenbreite(
                ablauf.map { ereignis -> ereignis.betrag.zuMark() } + "eingeklappt",
                12.sp,
                8.dp,
            ),
        ),
    )
    val tabellenbreite = spaltenbreiten.runde + spaltenbreiten.zinswerte +
        spaltenbreiten.zahlungsempfaenger + spaltenbreiten.betrag
    LaunchedEffect(eintrag, aktuelleRunde) {
        ablaufScrollState.scrollToItem(0)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Vollständiger Ablauf bis zur Tilgung in Runde ${eintrag.faelligkeit} · " +
                "Runde antippen zum Ein-/Ausklappen\n" +
                "Für zukünftige Runden wird der aktuelle Leitzins fortgeschrieben.",
            modifier = Modifier.widthIn(max = tabellenbreite).padding(bottom = 5.dp),
            textAlign = TextAlign.Center,
        )
        Box(Modifier.weight(1f).horizontalScroll(tabellenScrollState)) {
            LazyColumn(Modifier.width(tabellenbreite).fillMaxHeight(), state = ablaufScrollState) {
                item(key = "kopf", contentType = "kopf") {
                    AnleiheAblaufTabellenzeile(
                        runde = "Runde",
                        zahlungsempfaenger = if (zeigeBuchungssatz) {
                            "Emittent an Halter"
                        } else {
                            "Zahlungsempfänger"
                        },
                        betrag = "Betrag",
                        hintergrund = MaterialTheme.colorScheme.surfaceVariant,
                        spaltenbreiten = spaltenbreiten,
                        istKopfzeile = true,
                        beiRundenKlick = beiAllenRundenKlick,
                        buchungssatzSchalterAktiv = zeigeBuchungssatz,
                        beiBuchungssatzAenderung = { zeigeBuchungssatz = it },
                    )
                }
                items(zeilen, key = { it.schluessel }, contentType = { if (it.ereignis == null) "kompakt" else "zahlung" }) { zeile ->
                    val runde = zeile.runde
                    val ereignisse = rundenGruppen.getValue(runde)
                    val istEingeklappt = runde in eingeklappteRunden
                    val rundenHintergrund = when (
                        spiel.erhalteZuggebundenenStatus(
                            ereignisRunde = runde,
                            spielerName = eintrag.schuldiger.name,
                            betrachteteRunde = aktuelleRunde,
                        )
                    ) {
                        AnleiheStatus.GEZAHLT -> anleiheAbgelaufenFarbe
                        AnleiheStatus.FAELLIG -> anleiheFaelligFarbe
                        AnleiheStatus.OFFEN -> anleiheOffenFarbe
                    }
                    val beiRundenKlick = {
                        eingeklappteRunden = if (istEingeklappt) {
                            eingeklappteRunden - runde
                        } else {
                            eingeklappteRunden + runde
                        }
                    }
                    if (istEingeklappt) {
                        AnleiheAblaufTabellenzeile(
                            runde = runde.toString(),
                            zahlungsempfaenger = "${ereignisse.size} Zahlungen",
                            betrag = "eingeklappt",
                            hintergrund = rundenHintergrund,
                            spaltenbreiten = spaltenbreiten,
                            beiRundenKlick = beiRundenKlick,
                            istKompakt = true,
                            obereRundentrennung = zeile.obereRundentrennung,
                        )
                    } else {
                        val ereignis = requireNotNull(zeile.ereignis)
                        val zahlungsempfaenger = ereignis.zahlungsempfaenger
                        val zinsvergleich = if (ereignis.art == AnleiheAblaufArt.HANDEL) {
                            null
                        } else {
                            berechneAnleiheZinsvergleich(
                                anleihe = eintrag.anleihe,
                                leitzins = leitzinsVerlauf[ereignis.runde],
                            )
                        }
                        AnleiheAblaufTabellenzeile(
                            runde = ereignis.runde.toString(),
                            zinsvergleich = zinsvergleich,
                            zahlungsempfaenger = if (zeigeBuchungssatz) {
                                ereignis.buchungssatz
                            } else {
                                zahlungsempfaenger.name
                            },
                            betrag = ereignis.betrag.zuMark(),
                            hintergrund = rundenHintergrund,
                            spaltenbreiten = spaltenbreiten,
                            beiRundenKlick = beiRundenKlick,
                            obereRundentrennung = zeile.obereRundentrennung,
                        )
                    }
                }
            }
        }
    }
}

private data class AnleiheAblaufZeile(
    val runde: Int,
    val ereignis: AnleiheAblaufEintrag?,
    val obereRundentrennung: Boolean,
) {
    val schluessel: String = if (ereignis == null) "runde:$runde" else "ereignis:$runde:${ereignis.art}"
}

private data class AnleiheAblaufSpaltenbreiten(
    val runde: Dp,
    val zinswerte: Dp,
    val zahlungsempfaenger: Dp,
    val betrag: Dp,
)

@Composable
private fun AnleiheAblaufTabellenzeile(
    runde: String,
    zahlungsempfaenger: String,
    betrag: String,
    hintergrund: Color,
    spaltenbreiten: AnleiheAblaufSpaltenbreiten,
    zinsvergleich: AnleiheZinsvergleich? = null,
    istKopfzeile: Boolean = false,
    beiRundenKlick: (() -> Unit)? = null,
    buchungssatzSchalterAktiv: Boolean? = null,
    beiBuchungssatzAenderung: ((Boolean) -> Unit)? = null,
    istKompakt: Boolean = false,
    obereRundentrennung: Boolean = false,
) {
    CompositionLocalProvider(LocalContentColor provides hintergrund.lesbareSchriftfarbe()) {
        Row(
            modifier = Modifier
                .height(IntrinsicSize.Min)
                .background(hintergrund)
                .mitAblaufRundentrenner(obereRundentrennung),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnleiheTabellenZelle(
                text = runde,
                modifier = Modifier.width(spaltenbreiten.runde).fillMaxHeight(),
                istKopfzeile = istKopfzeile,
                beiKlick = beiRundenKlick,
                istKompakt = istKompakt,
            )
            if (istKopfzeile) {
                AnleiheZinswerteKopfzelle(
                    erklaerung = ZINSWERTE_ERKLAERUNG,
                    modifier = Modifier.width(spaltenbreiten.zinswerte).fillMaxHeight(),
                )
            } else {
                AnleiheZinswerteZelle(
                    zinsvergleich = zinsvergleich,
                    modifier = Modifier.width(spaltenbreiten.zinswerte).fillMaxHeight(),
                    istKompakt = istKompakt,
                )
            }
            if (buchungssatzSchalterAktiv != null && beiBuchungssatzAenderung != null) {
                AnleiheBuchungssatzKopfzelle(
                    text = zahlungsempfaenger,
                    aktiv = buchungssatzSchalterAktiv,
                    beiAenderung = beiBuchungssatzAenderung,
                    modifier = Modifier.width(spaltenbreiten.zahlungsempfaenger).fillMaxHeight(),
                )
            } else {
                AnleiheTabellenZelle(
                    text = zahlungsempfaenger,
                    modifier = Modifier.width(spaltenbreiten.zahlungsempfaenger).fillMaxHeight(),
                    istKopfzeile = istKopfzeile,
                    istKompakt = istKompakt,
                )
            }
            AnleiheTabellenZelle(
                text = betrag,
                modifier = Modifier.width(spaltenbreiten.betrag).fillMaxHeight(),
                textAlign = TextAlign.End,
                istKopfzeile = istKopfzeile,
                istKompakt = istKompakt,
            )
        }
    }
}

@Composable
private fun AnleiheZinswerteZelle(
    zinsvergleich: AnleiheZinsvergleich?,
    modifier: Modifier,
    istKompakt: Boolean,
) {
    val schriftgroesse = if (istKompakt) 9.sp else 10.sp
    val abweichung = zinsvergleich?.relativeAbweichung
    val abweichungsfarbe = when {
        abweichung == null || abs(abweichung) < 0.05 -> LocalContentColor.current
        abweichung > 0.0 -> Color(0xFF2E7D32)
        else -> Color(0xFFB3261E)
    }
    Text(
        text = zinsvergleich?.let(::formatiereAnleiheZinsvergleich).orEmpty(),
        modifier = modifier
            .border(0.5.dp, Color(0xFF8D8D8D))
            .padding(horizontal = 3.dp, vertical = if (istKompakt) 1.dp else 3.dp),
        color = abweichungsfarbe,
        fontSize = schriftgroesse,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

@Composable
private fun AnleiheZinswerteKopfzelle(
    erklaerung: String,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .border(0.5.dp, Color(0xFF8D8D8D))
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Zinswerte",
            modifier = Modifier.fillMaxWidth(),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Text(
            text = erklaerung,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

internal fun formatiereAnleiheZinsvergleich(zinsvergleich: AnleiheZinsvergleich): String =
    "${zinsvergleich.anleihenzins.alsProzentwert()} bei " +
        "${zinsvergleich.leitzins.alsProzentwert()}: " +
        (zinsvergleich.relativeAbweichung?.alsAbweichung() ?: "–")

private fun Double.alsProzentwert(): String =
    String.format(Locale.GERMANY, "%.1f %%", this)

private fun Double.alsAbweichung(): String {
    val normalisiert = if (abs(this) < 0.05) 0.0 else this
    return if (normalisiert == 0.0) {
        "0,0 %"
    } else {
        String.format(Locale.GERMANY, "%+.1f %%", normalisiert)
    }
}

@Composable
private fun AnleiheBuchungssatzKopfzelle(
    text: String,
    aktiv: Boolean,
    beiAenderung: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val hintergrund = if (aktiv) Color(0xFFB8D8B2) else Color.Transparent
    val inhaltFarbe = if (aktiv) hintergrund.lesbareSchriftfarbe() else LocalContentColor.current
    CompositionLocalProvider(LocalContentColor provides inhaltFarbe) {
        Row(
            modifier = modifier
                .background(hintergrund)
                .border(0.5.dp, Color(0xFF8D8D8D))
                .padding(horizontal = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Switch(
                checked = aktiv,
                onCheckedChange = beiAenderung,
                modifier = Modifier.scale(0.65f),
            )
        }
    }
}

@Composable
private fun AnleiheTabellenZelle(
    text: String,
    modifier: Modifier,
    textAlign: TextAlign = TextAlign.Center,
    istKopfzeile: Boolean = false,
    beiKlick: (() -> Unit)? = null,
    istKompakt: Boolean = false,
) {
    val zellenModifier = if (beiKlick == null) modifier else modifier.clickable(onClick = beiKlick)
    Text(
        text = text,
        modifier = zellenModifier
            .border(0.5.dp, Color(0xFF8D8D8D))
            .padding(
                horizontal = 3.dp,
                vertical = when {
                    istKopfzeile -> 5.dp
                    istKompakt -> 1.dp
                    else -> 4.dp
                },
            ),
        fontSize = when {
            istKopfzeile -> 11.sp
            istKompakt -> 10.sp
            else -> 12.sp
        },
        textAlign = textAlign,
    )
}
