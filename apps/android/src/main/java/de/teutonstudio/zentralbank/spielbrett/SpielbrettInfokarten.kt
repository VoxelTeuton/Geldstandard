package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsBeobachtung
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenFeld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHimmelsmodus
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.gebaeudeKatalogziel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_VERANKERTE_INFOKARTEN = 6

@Composable
internal fun BauwerkInfoEbene(
    ziele: List<BauwerkHoverZiel>,
    positionen: State<Map<String, SchwebekartenAnker>>,
    ansichtsGroesse: IntSize,
    freiraum: PaddingValues,
    aufwertbareEcken: Set<KartenEcke>,
    aenderbareSeewege: Set<String>,
    beweglicheTruppen: Set<String>,
    beiEckgebaeudeAufwerten: ((KartenEcke) -> Unit)?,
    beiSeewegRouteAendern: ((String) -> Unit)?,
    beiTruppenBewegen: ((List<String>) -> Unit)?,
    beiSchliessen: () -> Unit,
    modifier: Modifier = Modifier,
    zeigeStrategie: Boolean = true,
    nurRandliste: Boolean = false,
) {
    val dichte = LocalDensity.current
    val layoutRichtung = LocalLayoutDirection.current
    val systemFreiraum = WindowInsets.safeDrawing.asPaddingValues()
    val randPixel = with(dichte) { 8.dp.toPx() }
    val sicherheitsBereich = BauwerkInfoSicherheitsBereich(
        links = max(
            randPixel,
            max(
                with(dichte) { freiraum.calculateLeftPadding(layoutRichtung).toPx() },
                with(dichte) { systemFreiraum.calculateLeftPadding(layoutRichtung).toPx() },
            ),
        ),
        oben = max(
            randPixel,
            max(
                with(dichte) { freiraum.calculateTopPadding().toPx() },
                with(dichte) { systemFreiraum.calculateTopPadding().toPx() },
            ),
        ),
        rechts = max(
            randPixel,
            max(
                with(dichte) { freiraum.calculateRightPadding(layoutRichtung).toPx() },
                with(dichte) { systemFreiraum.calculateRightPadding(layoutRichtung).toPx() },
            ),
        ),
        unten = max(
            randPixel,
            max(
                with(dichte) { freiraum.calculateBottomPadding().toPx() },
                with(dichte) { systemFreiraum.calculateBottomPadding().toPx() },
            ),
        ),
    )
    val verfuegbareBreitePixel = (
        ansichtsGroesse.width - sicherheitsBereich.links - sicherheitsBereich.rechts
        ).coerceAtLeast(0f)
    val verfuegbareHoehePixel = (
        ansichtsGroesse.height - sicherheitsBereich.oben - sicherheitsBereich.unten
        ).coerceAtLeast(0f)
    val listenBreitePixel = min(
        with(dichte) { 300.dp.toPx() },
        verfuegbareBreitePixel,
    )
    var kartenHoehen by remember {
        mutableStateOf<Map<String, Int>>(emptyMap())
    }
    if (listenBreitePixel <= 0f || verfuegbareHoehePixel <= 0f) return
    val listenBreite = with(dichte) { listenBreitePixel.toDp() }
    val maximaleKartenHoehe = with(dichte) { verfuegbareHoehePixel.toDp() }

    val zustand = rememberSaveableStateHolder()
    val zieleNachSchluessel = remember(ziele) { ziele.associateBy { it.schluessel } }
    val beweglicheIdsNachZiel = rememberBeweglicheTruppenNachZiel(zieleNachSchluessel, beweglicheTruppen)
    val schluessel = zieleNachSchluessel.keys
    val truppenAuswahlen = remember { mutableStateMapOf<String, TruppenInfoAuswahl>() }
    var letzteSchluessel by remember { mutableStateOf(emptySet<String>()) }
    SideEffect {
        truppenAuswahlen.entries.removeAll { (key, auswahl) ->
            auswahl.ids != beweglicheIdsNachZiel[key]
        }
        if (letzteSchluessel != schluessel) {
            (letzteSchluessel - schluessel).forEach(zustand::removeState)
            kartenHoehen = kartenHoehen.filterKeys { it in schluessel }
            letzteSchluessel = schluessel
        }
    }
    val anker = positionen.value
    val angezeigt = if (ziele.size > MAX_VERANKERTE_INFOKARTEN) emptyList() else ziele.filter { it.schluessel in anker }
    val kartenBreiten = remember(ziele, listenBreite) {
        val verfuegbareKartenBreite = (listenBreite - 16.dp).coerceAtLeast(1.dp)
        ziele.associate { ziel ->
            ziel.schluessel to (ziel.kartenBreite() + 64.dp).coerceAtMost(verfuegbareKartenBreite)
        }
    }
    val rahmen = Rect(sicherheitsBereich.links, sicherheitsBereich.oben,
        ansichtsGroesse.width - sicherheitsBereich.rechts, ansichtsGroesse.height - sicherheitsBereich.unten)
    val platziert = buildMap {
        val belegt = mutableListOf<Rect>()
        for (ziel in angezeigt) {
            val hoehe = kartenHoehen[ziel.schluessel] ?: continue
            val groesse = IntSize(with(dichte) { kartenBreiten.getValue(ziel.schluessel).roundToPx() },
                hoehe.coerceAtMost(rahmen.height.toInt()))
            val platz = karteAmAnker(anker.getValue(ziel.schluessel).position, groesse)
            if (platz.overlaps(rahmen) && belegt.none(platz::overlaps)) {
                put(ziel.schluessel, platz)
                belegt.add(platz)
            }
        }
    }
    val ueberlauf = angezeigt.any { it.schluessel in kartenHoehen && it.schluessel !in platziert }
    if (nurRandliste || ziele.size > MAX_VERANKERTE_INFOKARTEN || ueberlauf) {
        val liste = rememberLazyListState()
        LaunchedEffect(ziele.firstOrNull()?.schluessel) { liste.scrollToItem(0) }
        Box(modifier = modifier) {
            Surface(modifier = Modifier.width(listenBreite).heightIn(max = maximaleKartenHoehe)
                .offset { IntOffset((ansichtsGroesse.width - sicherheitsBereich.rechts - listenBreitePixel).roundToInt(),
                    sicherheitsBereich.oben.roundToInt()) },
                shape = MaterialTheme.shapes.medium, shadowElevation = 10.dp) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${ziele.size} Strategiehinweise", modifier = Modifier.weight(1f))
                        TextButton(onClick = beiSchliessen) { Text("Schließen") }
                    }
                    LazyColumn(state = liste, modifier = Modifier.weight(1f)
                        .semantics { contentDescription = "Angeheftete Strategiehinweise" },
                        contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ziele, key = { it.schluessel }) { ziel ->
                            zustand.SaveableStateProvider(ziel.schluessel) {
                                BauwerkInfoKarte(
                                    ziel, aufwertbareEcken, aenderbareSeewege, beweglicheIdsNachZiel.getValue(ziel.schluessel),
                                    beiEckgebaeudeAufwerten, beiSeewegRouteAendern, beiTruppenBewegen,
                                    Modifier.width(kartenBreiten.getValue(ziel.schluessel)).heightIn(max = maximaleKartenHoehe),
                                    truppenAuswahlen[ziel.schluessel],
                                    { truppenAuswahlen[ziel.schluessel] = it }, zeigeStrategie)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    Box(modifier = modifier) {
        angezeigt.forEach { ziel ->
            val position = platziert[ziel.schluessel]
            key("bauwerk-info-karte", ziel.schluessel) {
                zustand.SaveableStateProvider(ziel.schluessel) {
                    BauwerkInfoKarte(
                        ziel = ziel, aufwertbareEcken = aufwertbareEcken,
                        aenderbareSeewege = aenderbareSeewege, beweglicheIds = beweglicheIdsNachZiel.getValue(ziel.schluessel),
                        beiEckgebaeudeAufwerten = beiEckgebaeudeAufwerten,
                        beiSeewegRouteAendern = beiSeewegRouteAendern, beiTruppenBewegen = beiTruppenBewegen,
                        truppenAuswahl = truppenAuswahlen[ziel.schluessel],
                        beiTruppenAuswahl = { truppenAuswahlen[ziel.schluessel] = it },
                        zeigeStrategie = zeigeStrategie,
                        modifier = Modifier
                            .width(kartenBreiten.getValue(ziel.schluessel))
                            .heightIn(max = maximaleKartenHoehe)
                            .onSizeChanged { neueGroesse ->
                                if (kartenHoehen[ziel.schluessel] != neueGroesse.height) {
                                    kartenHoehen = kartenHoehen + (ziel.schluessel to neueGroesse.height)
                                }
                            }
                            .alpha(if (position == null) 0f else 1f)
                            .offset { IntOffset(position?.left?.roundToInt() ?: 0, position?.top?.roundToInt() ?: 0) },
                    )
                }
            }
        }
    }
}

internal fun gebaeudeInfos(
    schwebekarten: List<WirtschaftsSchwebekarte>,
    einzelkarten: List<WirtschaftsSchwebekarte>,
    baukosten: Map<KartenOrt, Map<Rohstoff, Int>>,
    gebaeude: Map<KartenOrt, BauwerkHoverZiel>,
    abrechnungsOrte: Set<KartenOrt.Ecke>,
): Map<KartenOrt, WeltkartenInhalt> = buildMap {
    val wirtschaftskarten = einzelkarten.associateBy { it.ort } + schwebekarten.associateBy { it.ort }
    for (ort in wirtschaftskarten.keys + baukosten.keys) {
        val ziel = gebaeude[ort]
        val wirtschaft = wirtschaftskarten[ort] ?: ziel?.alsWirtschaftsModellkarte(ort)
        val bank = ziel?.typ?.takeIf { it.form == SpielObjektForm.GESCHAEFTSBANK }?.bankBestand
        val katalog = when {
            bank != null -> gebaeudeKatalogziel(null, "Geschäftsbank")
            wirtschaft?.titel == "Bohrinsel-Bauplatz" -> gebaeudeKatalogziel(null, "Bohrinsel")
            else -> gebaeudeKatalogziel(ziel?.typ?.modellAsset, ziel?.typ?.name ?: wirtschaft?.titel.orEmpty())
        }
        put(ort, WeltkartenInhalt(
            wirtschaft, if (bank == null) baukosten[ort].orEmpty() else emptyMap(), bank, katalog,
            abrechnung = ort in abrechnungsOrte,
        ))
    }
}

@Composable
internal fun rememberWeltkartenKlick(
    eingabeAktiv: Boolean,
    beobachtung: WirtschaftsBeobachtung?,
    auswahl: WirtschaftsKartenAuswahl,
    wirtschaftOffen: Boolean,
    kartenOrte: Set<KartenOrt>,
    bankkarten: Map<KartenOrt, GeschaeftsbankBestand>,
    beiBankOeffnen: ((KartenFeld) -> Unit)?,
    beiAnleihenregisterOeffnen: (() -> Unit)?,
    abrechnungsOrte: Set<KartenOrt.Ecke>,
    beiAbrechnung: (KartenOrt.Ecke) -> Unit,
): Map<KartenOrt, () -> Boolean> = remember(eingabeAktiv, beobachtung, auswahl, wirtschaftOffen,
    kartenOrte, bankkarten, beiBankOeffnen, beiAnleihenregisterOeffnen, abrechnungsOrte, beiAbrechnung) {
    if (!eingabeAktiv) return@remember emptyMap()
    buildMap {
        if (wirtschaftOffen && beobachtung != null) {
            kartenOrte.forEach { ort -> put(ort) { auswahl.waehle(ort, beobachtung); true } }
        }
        for (ort in bankkarten.keys) {
            if (beiBankOeffnen != null && ort is KartenOrt.Feld) {
                put(ort) { beiBankOeffnen(ort.position); true }
            } else if (beiAnleihenregisterOeffnen != null) {
                put(ort) { beiAnleihenregisterOeffnen(); true }
            }
        }
        abrechnungsOrte.forEach { ort ->
            put(ort) {
                if (beobachtung != null && auswahl.modus in setOf(WirtschaftsModus.BAHNHOF, WirtschaftsModus.ZONEN)) {
                    auswahl.waehle(ort, beobachtung)
                }
                beiAbrechnung(ort)
                true
            }
        }
    }
}

@Composable
internal fun rememberBauwerkInfoAnker(sichtbareInfos: List<BauwerkHoverZiel>, nurRandliste: Boolean): Map<String, Pair<Position, Dp>> =
    remember(sichtbareInfos, nurRandliste) {
        if (nurRandliste || sichtbareInfos.size > MAX_VERANKERTE_INFOKARTEN) emptyMap() else {
            sichtbareInfos.associate { ziel ->
                ziel.schluessel to (ziel.infoPosition to ziel.kartenBreite())
            }
        }
    }

internal fun himmelsAnker(
    ausrichtung: de.teutonstudio.zentralbank.fachlogik.modell.KartenAusrichtung,
    ursprung: BrettPunkt,
    halbBreit: Float,
    halbTief: Float,
): List<Pair<String, Position>> {
    val rand = 0.32f
    fun marke(text: String, x: Float, z: Float) = text to Position(x, 0.025f, z)
    if (ausrichtung.modus == KartenHimmelsmodus.FEST) return listOf(
        marke("N", 0f, -halbTief - rand), marke("O", halbBreit + rand, 0f),
        marke("S", 0f, halbTief + rand), marke("W", -halbBreit - rand, 0f),
    )
    val nord = ausrichtung.modus == KartenHimmelsmodus.NORDPOL
    val pol = ausrichtung.polFeld?.let { grundDreieck(it.zu3DPosition(), ursprung).mittelpunkt }
        ?: BrettPunkt(0f, 0f)
    val randText = if (nord) "S" else "N"
    val links = if (nord) "O ↺" else "W ↺"
    val rechts = if (nord) "W ↻" else "O ↻"
    return listOf(
        (if (nord) "Nordpol" else "Südpol") to Position(pol.x, OBJEKT_BASIS_HOEHE, pol.z),
        marke("$randText · $links", -halbBreit - rand, 0f),
        marke("$randText · $rechts", halbBreit + rand, 0f),
        marke(randText, -halbBreit * 0.48f, -halbTief - rand),
        marke(randText, halbBreit * 0.48f, -halbTief - rand),
        marke(randText, -halbBreit * 0.48f, halbTief + rand),
        marke(randText, halbBreit * 0.48f, halbTief + rand),
    )
}

@Composable
internal fun HimmelsrichtungenEbene(
    positionen: androidx.compose.runtime.State<List<Pair<String, Offset>>>,
    groesse: IntSize,
    modifier: Modifier,
) {
    Box(modifier) {
        positionen.value.forEach { (text, punkt) ->
            if (punkt.x.isFinite() && punkt.y.isFinite() && punkt.x in 15f..(groesse.width - 35f) &&
                punkt.y in 10f..(groesse.height - 20f)
            ) {
                Surface(
                    modifier = Modifier.offset { IntOffset(punkt.x.roundToInt() - 10, punkt.y.roundToInt() - 8) },
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(text, Modifier.padding(horizontal = 5.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}


private data class TruppenInfoAuswahl(val ids: List<String>, val anzahl: Int)

@Composable
private fun BauwerkInfoKarte(
    ziel: BauwerkHoverZiel,
    aufwertbareEcken: Set<KartenEcke>,
    aenderbareSeewege: Set<String>,
    beweglicheIds: List<String>,
    beiEckgebaeudeAufwerten: ((KartenEcke) -> Unit)?,
    beiSeewegRouteAendern: ((String) -> Unit)?,
    beiTruppenBewegen: ((List<String>) -> Unit)?,
    modifier: Modifier,
    truppenAuswahl: TruppenInfoAuswahl?,
    beiTruppenAuswahl: (TruppenInfoAuswahl) -> Unit,
    zeigeStrategie: Boolean,
) {
    val scrollStatus = rememberScrollState()
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = ziel.typ.farbe.copy(alpha = 0.96f),
        contentColor = if (ziel.typ.farbe.luminance() > 0.48f) {
            Color.Black
        } else {
            Color.White
        },
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(scrollStatus)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Spieltext(ziel.typ.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            val siege = de.teutonstudio.zentralbank.spielui.LocalBelagerungen.current
            ziel.ecke?.let { siege[it] }?.let { Text(it, fontWeight = FontWeight.Bold) }
            val infos = if (zeigeStrategie) ziel.typ.strategieInfos else emptyList()
            infos.forEach { info ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = info.bezeichnung,
                        modifier = Modifier.weight(0.42f),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spieltext(info.wert, modifier = Modifier.weight(0.58f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            ziel.ecke?.takeIf { ecke -> ecke in aufwertbareEcken }?.let { ecke ->
                Button(
                    onClick = { beiEckgebaeudeAufwerten?.invoke(ecke) },
                    enabled = beiEckgebaeudeAufwerten != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Aufwerten")
                }
            }
            ziel.objektId?.takeIf { id -> id in aenderbareSeewege }?.let { id ->
                Button(
                    onClick = { beiSeewegRouteAendern?.invoke(id) },
                    enabled = beiSeewegRouteAendern != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Route ändern")
                }
            }
            val anzahl = if (beweglicheIds.isEmpty()) ziel.objektIds.size.coerceAtLeast(1)
                else truppenAuswahl?.takeIf { it.ids == beweglicheIds }?.anzahl
                    ?.coerceIn(1, beweglicheIds.size) ?: beweglicheIds.size
            ziel.typ.form.truppenTyp?.let { KostenJeKante(it, anzahl) }
            if (beweglicheIds.isNotEmpty() && beiTruppenBewegen != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { beiTruppenAuswahl(TruppenInfoAuswahl(beweglicheIds, anzahl - 1)) },
                        enabled = anzahl > 1,
                    ) { Text("−") }
                    Text("$anzahl von ${beweglicheIds.size}", Modifier.weight(1f), textAlign = TextAlign.Center)
                    TextButton(
                        onClick = { beiTruppenAuswahl(TruppenInfoAuswahl(beweglicheIds, anzahl + 1)) },
                        enabled = anzahl < beweglicheIds.size,
                    ) { Text("+") }
                }
                Button(
                    onClick = { beiTruppenBewegen(beweglicheIds.take(anzahl)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (anzahl == 1) "1 Truppe bewegen" else "$anzahl Truppen bewegen")
                }
            }
        }
    }
}

internal data class BauwerkInfoSicherheitsBereich(
    val links: Float,
    val oben: Float,
    val rechts: Float,
    val unten: Float,
)

internal fun begrenzeBauwerkInfoPosition(
    anker: Offset,
    kartenGroesse: IntSize,
    ansichtsGroesse: IntSize,
    sicherheitsBereich: BauwerkInfoSicherheitsBereich,
): IntOffset {
    val maximaleXPosition = (
        ansichtsGroesse.width - kartenGroesse.width - sicherheitsBereich.rechts
        ).coerceAtLeast(sicherheitsBereich.links)
    val maximaleYPosition = (
        ansichtsGroesse.height - kartenGroesse.height - sicherheitsBereich.unten
        ).coerceAtLeast(sicherheitsBereich.oben)
    return IntOffset(
        x = (anker.x - kartenGroesse.width / 2f)
            .coerceIn(sicherheitsBereich.links, maximaleXPosition)
            .roundToInt(),
        y = (anker.y - kartenGroesse.height - 8f)
            .coerceIn(sicherheitsBereich.oben, maximaleYPosition)
            .roundToInt(),
    )
}

private fun BauwerkHoverZiel?.kartenBreite() = this?.kartenUmriss?.kartenBreite() ?: 116.dp

internal val SpielObjektTyp.zeigtSpielername: Boolean
    get() = form==SpielObjektForm.HAUPTBAHNHOF || modellAsset==SpielbrettModellAsset.MARKTPLATZ ||
        modellAsset==SpielbrettModellAsset.MARKTPLATZ_UNVERSORGT ||
        modellAsset==SpielbrettModellAsset.GROSSMARKTPLATZ_UNVERSORGT ||
        modellAsset==SpielbrettModellAsset.GROSSMARKTPLATZ || modellAsset==SpielbrettModellAsset.SPIEL_HAUPTBAHNHOF

private val strategischeAngaben = setOf("Ertragsringe","Versorgung","Blockade","Anschluss","Produktion","Vorkommen",
    "Route","Betrieb","Hafen","Truppen","Fahrt","Stand")
internal val SpielObjektTyp.strategieInfos get() = infos.filter { it.bezeichnung in strategischeAngaben }
