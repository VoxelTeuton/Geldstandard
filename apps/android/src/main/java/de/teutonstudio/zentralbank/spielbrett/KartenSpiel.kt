package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.AktionsAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.WirtschaftsAuswertung
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsBeobachtung
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilArt
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.EckGebaeudeTyp
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.ProzugStatus
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.Spielabschnitt
import de.teutonstudio.zentralbank.fachlogik.modell.ZugPhase
import de.teutonstudio.zentralbank.fachlogik.planung.GeplanteBewegung
import de.teutonstudio.zentralbank.fachlogik.planung.geplanteBewegung
import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben
import de.teutonstudio.zentralbank.spielui.SpielUiReferenz
import kotlinx.serialization.json.Json

private val kartenEntwurfJson = Json { classDiscriminator = "art"; ignoreUnknownKeys = true }

private fun KartenOrt?.alsEntwurfText(): String? = this?.let {
    kartenEntwurfJson.encodeToString(KartenOrt.serializer(), it)
}

private fun entwurfOrt(text: String?): KartenOrt? = text?.let {
    runCatching { kartenEntwurfJson.decodeFromString(KartenOrt.serializer(), it) }.getOrNull()
}

private val KompakteKopfleistenHoehe = 146.dp

@Composable
fun KartenSpielBildschirm(
    zustand: SpielZustand,
    beiEreignis: (SpielEreignis) -> Unit,
    beiRueckgaengig: () -> Unit,
    beiWiederholen: () -> Unit,
    modifier: Modifier = Modifier,
    kompakteZentrale: Boolean = false,
    vorgewaehltesBauteil: BauteilTyp? = null,
    beiBauauftragBeendet: () -> Unit = {},
    beiBauAusFinanzmitteln: ((SpielEreignis, Map<Rohstoff, Int>) -> Boolean)? = null,
    beiBauplanAusLager: ((List<List<SpielEreignis>>) -> Boolean)? = null,
    beiBauplanAusFinanzmitteln: ((List<List<SpielEreignis>>, Map<Rohstoff, Int>) -> Boolean)? = null,
    vorgewaehltesWerkzeug: String? = null,
    entwurfErsterOrt: String? = null,
    entwurfZielOrt: String? = null,
    entwurfTruppen: List<String> = emptyList(),
    beiKartenWerkzeugAusgewaehlt: (String, BauteilTyp?) -> Unit = { _, _ -> },
    beiKartenTeilzustandAenderung: (String?, String?, List<String>) -> Unit = { _, _, _ -> },
    nachtFortschritt: androidx.compose.runtime.State<Float>? = null,
    szeneAktiv: Boolean = true,
    bestaetigterProzug: ProzugStatus? = null,
    beiWirtschaftsAktion: (SpielAktion) -> Unit = {},
    pflichtFokus: Pair<Int, KartenEcke>? = null,
    spielrandFreiraum: PaddingValues = PaddingValues(),
    beiAnleihenregisterOeffnen: (() -> Unit)? = null,
    startaufstellungAktiv: Boolean = true,
    startleisteOffen: Boolean = true,
    startaufstellungFehler: String? = null,
    beiBeschaffung: ((Rohstoff, Int) -> Unit)? = null,
    bauhandel: Bauhandel? = null,
    geplanteBewegungen: List<GeplanteBewegung> = emptyList(),
    bau: Bauzustand = remember(zustand.aktiverSpieler, zustand.zugStatus?.zugId, zustand.zugStatus?.phase) { Bauzustand() },
) {
    val karte = zustand.karte
    if (karte == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Dieser ältere Spielstand enthält noch keine Spielkarte.")
        }
        return
    }
    val aktiverSpieler = zustand.aktiverSpieler ?: zustand.ergebnis?.gewinner
    if (aktiverSpieler == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Es ist kein aktiver Spieler vorhanden.")
        }
        return
    }
    val rundeNull = zustand.spielabschnitt == Spielabschnitt.RUNDE_NULL
    // Ein neuer autoritativer Stand ersetzt den Entwurf, etwa beim Spielerwechsel.
    var startaufstellung by remember(zustand.takeIf { rundeNull }) { mutableStateOf(Startaufstellung(zustand)) }
    var startbauFehler by remember(zustand.takeIf { rundeNull }) { mutableStateOf<String?>(null) }
    val startbestandZustand = startaufstellung.zustand
    val wirtschaftsAntwort = androidx.compose.runtime.produceState<
        Triple<SpielZustand, WirtschaftsBeobachtung?, List<SpielAktion>>?
    >(null, zustand, aktiverSpieler, bestaetigterProzug) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            Triple(
                zustand,
                WirtschaftsAuswertung.fuerSpieler(zustand, aktiverSpieler, bestaetigterProzug),
                AktionsAuswertung.wirtschaftsAktionen(zustand, aktiverSpieler),
            )
        }
    }.value?.takeIf { it.first === zustand }
    val wirtschaft = wirtschaftsAntwort?.second
    val wirtschaftsAktionen = wirtschaftsAntwort?.third.orEmpty()
    val aktiverSpielerIndex = zustand.spieler.indexOfFirst { it.id == aktiverSpieler }
        .coerceAtLeast(0)
    val zeitfenster = spielzugZeitfenster(
        spielerIndex = aktiverSpielerIndex,
        spielerAnzahl = zustand.spieler.size.coerceAtLeast(1),
    )
    val himmel = HimmelsDarstellung.fuerSpielzug(zeitfenster)
    val betrachtungsStatus = LocalPartieKamera.current ?: rememberBetrachtungsTransformationsStatus()
    val nachtAnsicht = rememberBetrachtungsTransformationsStatus()
    val nachtFlug = nachtFortschritt?.takeUnless { betrachtungsStatus.istDraufsicht }
    if (nachtFlug != null) {
        val nacht = nachtFlug.value
        val blick = betrachtungsStatus.transformation
        val uebergang = (minOf(nacht, 1f - nacht) * 5f).coerceIn(0f, 1f)
        SideEffect {
            nachtAnsicht.setze(blick.copy(
                zoom = blick.zoom + (0.82f - blick.zoom) * uebergang,
                azimutGrad = blick.azimutGrad + 20f * uebergang,
                neigungGrad = blick.neigungGrad + (42f - blick.neigungGrad) * uebergang,
            ))
        }
    }

    LaunchedEffect(pflichtFokus) {
        val ecke = pflichtFokus?.second ?: return@LaunchedEffect
        val hexagon = zustand.karte?.hexagon ?: return@LaunchedEffect
        berechneSpielbrettGeometrie(hexagon).punkt(ecke)?.let { punkt ->
            betrachtungsStatus.setzeFokus(punkt.x, punkt.z)
        }
    }

    var wirtschaftOffen by remember { mutableStateOf(false) }
    val kopfleistenFreiraum = maxOf(KompakteKopfleistenHoehe, spielrandFreiraum.calculateTopPadding())
    val seitenleistenFreiraum = spielrandFreiraum.calculateStartPadding(LocalLayoutDirection.current)
    val rundeNullRestbestand = if (rundeNull && startbestandZustand.aktiverSpieler == aktiverSpieler &&
        startbestandZustand.spielabschnitt == Spielabschnitt.RUNDE_NULL
    ) {
        startbestandZustand.rundeNullRestbestand?.let { it[aktiverSpieler].orEmpty() }
            ?: mapOf(BauteilTyp.HAUPTBAHNHOF to 1)
    } else {
        emptyMap()
    }
    val freieWirtschaft = if (rundeNull) startbestandZustand.rundeNullFreieWirtschaftseinheiten.getOrDefault(aktiverSpieler, 0) else 0
    val rundeNullWerkzeuge = SpielKartenWerkzeug.entries.filter { eintrag ->
        val bauteil = eintrag.startBauteil
        bauteil != null && bauteil != BauteilTyp.LAGER &&
            (!bauteil.benoetigtNahrungskette || startbestandZustand.karte?.nahrungskette == true) &&
            (rundeNullRestbestand.getOrDefault(bauteil, 0) > 0 ||
            (freieWirtschaft > 0 && bauteil.art == BauteilArt.WIRTSCHAFTSREGION))
    }
    var werkzeug by remember(
        zustand.spielabschnitt,
        aktiverSpieler,
    ) {
        mutableStateOf(
            if (zustand.spielabschnitt == Spielabschnitt.RUNDE_NULL) {
                rundeNullWerkzeuge.firstOrNull() ?: SpielKartenWerkzeug.HAUPTBAHNHOF
            } else {
                SpielKartenWerkzeug.BAHNHOF
            },
        )
    }
    val startWerkzeug = werkzeug.takeIf { it in rundeNullWerkzeuge } ?: rundeNullWerkzeuge.firstOrNull()
    val startaufstellungFertig = rundeNull && startaufstellung.platzierungen.isNotEmpty() &&
        (startbestandZustand.spielabschnitt != Spielabschnitt.RUNDE_NULL ||
            startbestandZustand.aktiverSpieler != aktiverSpieler)
    val startbauEntfernen: (KartenOrt) -> Boolean = { ort ->
        if (startaufstellung.platzierungen.none { it.ort == ort }) false else {
            val vorher = startaufstellung.platzierungen.size
            startaufstellung = startaufstellung.ohne(zustand, ort)
            val abhaengig = vorher - startaufstellung.platzierungen.size - 1
            startbauFehler = if (abhaengig > 0) "Abhängige Startbauten wurden ebenfalls entfernt ($abhaengig)." else null
            true
        }
    }
    var ausgewaehltesZiel by remember { mutableStateOf<KartenOrt?>(null) }
    var seewegStart by remember { mutableStateOf<KartenOrt.Ecke?>(null) }
    var seewegBearbeitungId by remember { mutableStateOf<String?>(null) }
    var aktiverSeewegId by remember { mutableStateOf<String?>(null) }
    var truppenStart by remember { mutableStateOf<KartenOrt.Kante?>(null) }
    var ausgewaehlteTruppenIds by remember { mutableStateOf(emptyList<String>()) }
    var werkzeugVorTruppenbewegung by remember { mutableStateOf<SpielKartenWerkzeug?>(null) }
    var werkzeugVorHoverAufwertung by remember { mutableStateOf<SpielKartenWerkzeug?>(null) }
    val planungsmodus = bau.offen && !rundeNull && zustand.ergebnis == null
    val geplanteBauten = bau.auftraege
    val kartenleiste = LocalKartenleiste.current
    val militaerAnsicht = kartenleiste?.steuerung?.ebenen?.militaerisch == true
    val einheitenAktiv = militaerAnsicht && !planungsmodus && !rundeNull &&
        zustand.zugStatus?.phase in listOf(ZugPhase.Zug, ZugPhase.Epizug) && zustand.ergebnis == null
    var einheit by remember(einheitenAktiv) { mutableStateOf<SpielKartenWerkzeug?>(null) }

    val bauplanQuelle = BauplanQuelle(zustand, geplanteBauten)
    val bauplanPruefung = rememberBauplanPruefung(bauplanQuelle)
    val bauplanAktuell = bauplanPruefung?.istAktuell(bauplanQuelle) == true
    val planungsErgebnis = bauplanPruefung?.projektion ?: Result.success(zustand)
    val planungsZustand = planungsErgebnis.getOrElse { zustand }
    val aktuell = bauplanPruefung?.takeIf { bauplanAktuell }
    val angezeigteKarte = when {
        rundeNull -> startbestandZustand.karte ?: karte
        planungsmodus -> planungsZustand.karte ?: karte
        else -> karte
    }
    val hervorgehobeneRoute = rememberHervorgehobeneSeewegRoute(angezeigteKarte, aktiverSeewegId)
    val bankZinsenJeAnleihe = remember(zustand.bankAnleihen, zustand.anleihen, zustand.rundenzähler) {
        zustand.bankZinsenJeAnleihe()
    }
    val festeBankBestaende = remember(zustand.bankUndOffshoreRegelnAktiv, zustand.anleiheBankstandorte,
        zustand.anleihen, zustand.rundenzähler) {
        if (zustand.bankUndOffshoreRegelnAktiv) zustand.bankBestaendeNachStandort() else null
    }
    val modellQuelle = KartenModellQuelle(angezeigteKarte, zustand.spieler.map { it.id },
        if (planungsmodus) null else ausgewaehltesZiel ?: seewegStart ?: truppenStart,
        hervorgehobeneRoute, zustand.konflikte,
        bankZinsenJeAnleihe, festeBankBestaende,
        zustand.spieler.mapNotNull { s -> s.farbe?.let { s.id to it } }.toMap())
    val militaer = remember(SpielUiReferenz(angezeigteKarte), zustand.konflikte, zustand.belagerungen, zustand.rundenzähler,
        zustand.letzteLandschlachten, zustand.spieler.map { it.id to it.farbe }, zustand.zugStatus?.prozug?.oelabholungen) {
        MilitaerLage.lokal(zustand, angezeigteKarte)
    }
    val vorbereitet by rememberKartenSpielModell(modellQuelle)
    val brettModell = vorbereitet?.modell
    val kartenDatenAktuell = (!planungsmodus || bauplanAktuell) && vorbereitet?.eingabenAktuell(modellQuelle) == true
    val bauAktiv = planungsmodus && kartenDatenAktuell && szeneAktiv && nachtFortschritt == null
    val pruefung = pruefeBauort(aktuell?.projektion?.getOrNull()?.takeIf { bauAktiv && !bau.details }, bau)
    val ebene = if (planungsmodus) BauEbene(bau, pruefung, bauAktiv, spielrandFreiraum) else null
    LaunchedEffect(vorbereitet) {
        if (vorbereitet?.neuBerechnet == true) Spielbrett3DInstrumentierung.modellErzeugt()
    }

    val beendeTruppenbewegung: () -> Unit = {
        truppenStart = null
        ausgewaehlteTruppenIds = emptyList()
        werkzeugVorTruppenbewegung?.let { vorher -> werkzeug = vorher }
        werkzeugVorTruppenbewegung = null
    }

    LaunchedEffect(planungsmodus) {
        if (planungsmodus) {
            beendeTruppenbewegung()
            ausgewaehltesZiel = null
            seewegStart = null
            seewegBearbeitungId = null
            werkzeugVorHoverAufwertung = null
        }
    }

    LaunchedEffect(
        rundeNull,
        vorgewaehltesBauteil,
        vorgewaehltesWerkzeug,
        entwurfErsterOrt,
        entwurfZielOrt,
        entwurfTruppen,
    ) {
        if (rundeNull) return@LaunchedEffect
        val externesWerkzeug = vorgewaehltesWerkzeug
            ?.let { name -> SpielKartenWerkzeug.entries.firstOrNull { it.name == name } }
            ?: vorgewaehltesBauteil?.let { bauteil ->
                SpielKartenWerkzeug.entries.firstOrNull { eintrag -> eintrag.startBauteil == bauteil }
            }
        externesWerkzeug?.let {
            bau.minimieren()
            werkzeug = it
            werkzeugVorHoverAufwertung = null
            ausgewaehltesZiel = entwurfOrt(entwurfZielOrt)
            seewegStart = entwurfOrt(entwurfErsterOrt) as? KartenOrt.Ecke
            truppenStart = entwurfOrt(entwurfErsterOrt) as? KartenOrt.Kante
            ausgewaehlteTruppenIds = entwurfTruppen
            seewegBearbeitungId = null
        } ?: run {
            if (zustand.spielabschnitt == Spielabschnitt.REGULAER) {
                werkzeug = SpielKartenWerkzeug.BAHNHOF
                ausgewaehltesZiel = null
                seewegStart = null
                truppenStart = null
                ausgewaehlteTruppenIds = emptyList()
                seewegBearbeitungId = null
            }
        }
    }

    LaunchedEffect(rundeNull, ausgewaehltesZiel, seewegStart, truppenStart, ausgewaehlteTruppenIds) {
        if (rundeNull || planungsmodus || einheit != null) return@LaunchedEffect
        beiKartenTeilzustandAenderung(
            (seewegStart ?: truppenStart).alsEntwurfText(),
            ausgewaehltesZiel.alsEntwurfText(),
            ausgewaehlteTruppenIds,
        )
    }

    val aufwertungAusHover: (KartenEcke) -> Unit = aufwerten@ { ecke ->
        val ort = KartenOrt.Ecke(ecke)
        val ausbau = when (angezeigteKarte.belegung.eckenNachPosition[ecke]?.typ) {
            EckGebaeudeTyp.BAHNHOF -> BauteilTyp.GROSSBAHNHOF
            EckGebaeudeTyp.HAFEN -> BauteilTyp.GROSSHAFEN
            else -> return@aufwerten
        }
        if (planungsmodus || kompakteZentrale && !rundeNull && beiBauplanAusLager != null) {
            bau.oeffnen(ausbau)
            bau.tippen(ort)
            return@aufwerten
        }
        werkzeugVorHoverAufwertung = werkzeug
        werkzeug = SpielKartenWerkzeug.AUFWERTEN
        ausgewaehltesZiel = ort
    }
    val beendeHoverAufwertung: () -> Unit = {
        werkzeugVorHoverAufwertung?.let { vorher -> werkzeug = vorher }
        werkzeugVorHoverAufwertung = null
    }
    val aktionsZiel = ausgewaehltesZiel.takeIf { !planungsmodus && !rundeNull && nachtFortschritt == null && szeneAktiv && zustand.ergebnis == null }
    val aktionsPruefung = if (aktionsZiel != null) rememberKartenAktionsPruefung(
        KartenAktionsQuelle(zustand, werkzeug, aktionsZiel,
            seewegStart, seewegBearbeitungId, truppenStart, ausgewaehlteTruppenIds),
    ) else null
    val bewegungen = remember(geplanteBewegungen, aktionsPruefung) {
        val entwurf = aktionsPruefung?.lager?.getOrNull()?.let { zustand.geplanteBewegung(it) }
        if (entwurf == null) geplanteBewegungen else geplanteBewegungen + entwurf
    }
    val baukostenVorschau = remember(aktionsZiel, aktionsPruefung) {
        buildMap {
            if (aktionsZiel != null && aktionsPruefung?.bauteil != null) {
                put(aktionsZiel, aktionsPruefung.bauteil.kosten)
            }
        }
    }
    val aktionSchliesst: () -> Unit = {
        einheit = null
        ausgewaehltesZiel = null
        seewegStart = null
        seewegBearbeitungId = null
        beendeTruppenbewegung()
        beendeHoverAufwertung()
    }
    val baubestaetigung = aktionsZiel != null && zustand.spielabschnitt == Spielabschnitt.REGULAER &&
        (aktionsPruefung?.bauteil != null || aktionsPruefung == null &&
            (werkzeug.startBauteil != null || werkzeug == SpielKartenWerkzeug.AUFWERTEN))
    val bestaetigen: @Composable (Modifier) -> Unit = { bestaetigungsModifier ->
        val ziel = requireNotNull(aktionsZiel)
        KartenAktionBestaetigung(
            titel = werkzeug.beschriftung,
            ziel = ziel,
            pruefung = aktionsPruefung,
            kartenDatenAktuell = kartenDatenAktuell,
            bauAufDerKarte = baubestaetigung,
            beiAbbrechen = aktionSchliesst,
            beiBestaetigen = { ereignis ->
                beiEreignis(ereignis)
                aktionSchliesst()
                beiBauauftragBeendet()
            },
            beiFinanziertBauen = beiBauAusFinanzmitteln?.let { bauen ->
                { ereignis, fehlend ->
                    if (bauen(ereignis, fehlend)) {
                        aktionSchliesst()
                        beiBauauftragBeendet()
                    }
                }
            },
            modifier = bestaetigungsModifier,
        )
    }

    Column(
        modifier = modifier.fillMaxSize().padding(if (kompakteZentrale) 0.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!kompakteZentrale) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Spielkarte", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        if (zustand.spielabschnitt == Spielabschnitt.RUNDE_NULL) {
                            "Runde 0 · ${aktiverSpieler.wert} platziert Startbauwerke " +
                                "(${rundeNullRestbestand.values.sum() + freieWirtschaft} verbleibend)"
                        } else {
                            "Aktiver Spieler: ${aktiverSpieler.wert}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = planungsmodus,
                        enabled = zustand.spielabschnitt == Spielabschnitt.REGULAER &&
                            vorgewaehltesBauteil == null,
                        onClick = { bau.oeffnen() },
                        label = { Text("Planen") },
                    )
                    FilterChip(
                        selected = !planungsmodus,
                        onClick = { bau.minimieren() },
                        label = { Text("Spielen") },
                    )
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val breiteAnsicht = maxWidth >= 840.dp
            var auswahlOffen by rememberSaveable(aktiverSpieler.wert) { mutableStateOf(true) }
            val startUnten = maxWidth <= maxHeight
            val startBreite = minOf(320.dp, maxWidth * .46f)
            val planRandUnten = spielrandFreiraum.calculateBottomPadding() + 8.dp
            val werkzeugleiste: @Composable (Modifier) -> Unit = { leistenModifier ->
                if (rundeNull) StartbauLeiste(
                    offen = auswahlOffen,
                    umschalten = { auswahlOffen = !auswahlOffen },
                    modifier = leistenModifier,
                    werkzeug = startWerkzeug,
                    werkzeuge = rundeNullWerkzeuge,
                    beiWerkzeug = { werkzeug = it; startbauFehler = null },
                    restbestand = rundeNullRestbestand,
                    freieWirtschaft = freieWirtschaft,
                    anzahl = startaufstellung.platzierungen.size,
                    fehlermeldung = startbauFehler ?: startaufstellungFehler,
                    bestaetigenAktiv = startaufstellungFertig && nachtFortschritt == null &&
                        szeneAktiv && startaufstellungAktiv && beiBauplanAusLager != null,
                    beiBestaetigen = {
                        if (beiBauplanAusLager?.invoke(startaufstellung.platzierungen.map { listOf(it.ereignis) }) == true) {
                            startaufstellung = Startaufstellung(zustand)
                            beiBauauftragBeendet()
                        }
                    },
                ) else SpielWerkzeugleiste(
                    modifier = leistenModifier,
                    werkzeug = werkzeug,
                    militaerAktiv = einheitenAktiv,
                    beiWerkzeug = { neu ->
                        beendeTruppenbewegung()
                        werkzeug = neu
                        beiKartenWerkzeugAusgewaehlt(neu.name, neu.startBauteil)
                        ausgewaehltesZiel = null
                        seewegStart = null
                        seewegBearbeitungId = null
                    },
                    beiRueckgaengig = beiRueckgaengig,
                    beiWiederholen = beiWiederholen,
                )
            }
            val brett = rememberBeweglichesBrett { brettModifier ->
                val epizugAktiv = zustand.zugStatus?.phase in listOf(ZugPhase.Zug, ZugPhase.Epizug)
                val berechtigungen = rememberKartenDetailBerechtigungen(angezeigteKarte.belegung,
                    aktiverSpieler, planungsmodus, epizugAktiv, ausgewaehlteTruppenIds.isNotEmpty())
                val aufwertbareEcken = berechtigungen.aufwertbareEcken
                val aenderbareSeewege = berechtigungen.aenderbareSeewege
                val beweglicheTruppen = berechtigungen.beweglicheTruppen
                val direkteAuswahlAktiv = direkteKartenAuswahlAktiv(
                    spielabschnitt = zustand.spielabschnitt,
                    kompakteZentrale = kompakteZentrale,
                    planungsmodus = planungsmodus,
                    bauteilVorgewaehlt = vorgewaehltesBauteil != null || einheit != null,
                    seewegWirdBearbeitet = seewegBearbeitungId != null,
                    truppenWerdenBewegt = ausgewaehlteTruppenIds.isNotEmpty(),
                )
                val inseln = if (planungsmodus) planungsZustand.bohrinseln else zustand.bohrinseln
                val offshoreBrett = remember(brettModell, inseln, wirtschaft?.handelswege) {
                    brettModell?.mitOffshore(wirtschaft, inseln)
                }
                Box(modifier = brettModifier) {
                    if (offshoreBrett != null) Spielbrett3D(
                        modell = offshoreBrett,
                        spielernamen = zustand.spieler.associate { it.id.wert to it.name },
                        letzterZug = aktiverSpielerIndex == zustand.spieler.lastIndex,
                        militaer = militaer.takeIf { kartenDatenAktuell },
                        geplanteBewegungen = bewegungen,
                        wirtschaft = wirtschaft.takeUnless { direkteAuswahlAktiv },
                        wirtschaftsSpieler = aktiverSpieler,
                        wirtschaftsAktionen = wirtschaftsAktionen,
                        beiWirtschaftsAktion = beiWirtschaftsAktion,
                        beiWirtschaftAktiv = { wirtschaftOffen = it },
                        spielDarstellung = true,
                        zentralbankModell = SpielbrettModellAsset.ZENTRALBANK,
                        zeigeAnsichtsmodi = true,
                        vorgemerkteBaukosten = baukostenVorschau,
                        beiAnleihenregisterOeffnen = beiAnleihenregisterOeffnen.takeUnless { direkteAuswahlAktiv },
                        beiBankOeffnen = if (zustand.bankUndOffshoreRegelnAktiv && !direkteAuswahlAktiv)
                            rememberBankauswahl(zustand, beiAnleihenregisterOeffnen, zustand::bankdetails) else null,
                        modifier = Modifier.fillMaxSize(),
                        betrachtungsStatus = if (nachtFlug == null) betrachtungsStatus else nachtAnsicht,
                        himmel = nachtFortschritt?.value?.let { HimmelsDarstellung.fuerNachtFortschritt(it) } ?: himmel,
                        eingabeAktiv = nachtFortschritt == null && zustand.ergebnis == null &&
                            (!rundeNull || startaufstellungAktiv),
                        szeneAktiv = szeneAktiv,
                        kameraRandUnten = if (kompakteZentrale) spielrandFreiraum.calculateBottomPadding() else 56.dp,
                        bauwerkInfoFreiraum = if (kompakteZentrale) {
                            PaddingValues(
                                start = seitenleistenFreiraum,
                                top = kopfleistenFreiraum,
                                end = 0.dp,
                                bottom = spielrandFreiraum.calculateBottomPadding() + when {
                                    planungsmodus || vorgewaehltesBauteil != null -> 56.dp
                                    else -> 0.dp
                                },
                            )
                        } else {
                            PaddingValues(bottom = 56.dp)
                        },
                        aufwertbareEcken = if (kartenDatenAktuell) aufwertbareEcken else emptySet(),
                        aenderbareSeewege = if (kartenDatenAktuell) aenderbareSeewege else emptySet(),
                        beweglicheTruppen = if (kartenDatenAktuell) beweglicheTruppen else emptySet(),
                        beiEckgebaeudeAufwerten = if (kartenDatenAktuell) aufwertungAusHover else null,
                        beiSeewegRouteAendern = route@ { id ->
                            if (!kartenDatenAktuell) return@route
                            werkzeug = SpielKartenWerkzeug.FRACHTSCHIFF
                            seewegBearbeitungId = id
                            seewegStart = null
                            ausgewaehltesZiel = null
                        },
                        beiAktivemSeeweg = { id -> if (kartenDatenAktuell) aktiverSeewegId = id },
                        beiTruppenBewegen = truppen@ { ids ->
                            if (!kartenDatenAktuell) return@truppen
                            val start = truppenBewegungsStart(angezeigteKarte.belegung.kriegseinheiten, ids, aktiverSpieler)
                                ?: return@truppen
                            werkzeugVorTruppenbewegung = werkzeug
                            werkzeug = SpielKartenWerkzeug.TRUPPE_BEWEGEN
                            truppenStart = KartenOrt.Kante(start)
                            ausgewaehlteTruppenIds = ids
                            ausgewaehltesZiel = null
                        },
                        beiBauwerkBeruehrt = if (rundeNull && startleisteOffen) {
                            { ort -> kartenDatenAktuell && startbauEntfernen(ort) }
                        } else null,
                        bauEbene = ebene,
                        beiPlanungsOrt = if (planungsmodus) { ort ->
                            if (bauAktiv) bau.tippen(ort, ebene?.ringOffen == true)
                        } else null,
                        onDreieckBeruehrt = beruehrung@ { treffer ->
                            if (!kartenDatenAktuell) return@beruehrung
                            if (rundeNull) {
                                if (!startleisteOffen) return@beruehrung
                                val werkzeug = startWerkzeug ?: return@beruehrung
                                val ziel = treffer.zuKartenOrt(werkzeug.ziel) ?: return@beruehrung
                                if (!startbauEntfernen(ziel)) startaufstellung.platziere(werkzeug, ziel).fold(
                                    onSuccess = {
                                        startaufstellung = it
                                        startbauFehler = null
                                    },
                                    onFailure = { startbauFehler = it.message ?: "Hier ist keine Startplatzierung möglich." },
                                )
                                return@beruehrung
                            }
                            if (direkteAuswahlAktiv) {
                                val ziel = treffer.zuKartenOrt(werkzeug.ziel)
                                    ?: return@beruehrung
                                if (werkzeug == SpielKartenWerkzeug.FRACHTSCHIFF) {
                                    val hafen = ziel as KartenOrt.Ecke
                                    val freieEcke = zustand.mk3 && seewegBearbeitungId == null &&
                                        zustand.karte?.belegung?.eckenNachPosition?.get(hafen.position) == null
                                    if (seewegStart == null && !freieEcke) {
                                        ausgewaehltesZiel = null
                                        seewegStart = hafen
                                    } else {
                                        ausgewaehltesZiel = hafen
                                    }
                                } else if (
                                    werkzeug == SpielKartenWerkzeug.TRUPPE_BEWEGEN &&
                                    ausgewaehlteTruppenIds.isNotEmpty()
                                ) {
                                    val kante = ziel as KartenOrt.Kante
                                    ausgewaehltesZiel = kante
                                } else {
                                    ausgewaehltesZiel = ziel
                                }
                            }
                        },
                    )
                    if (!kartenDatenAktuell) Surface(modifier = Modifier.align(Alignment.Center),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
                        Text(vorbereitet?.takeIf { it.quelle == modellQuelle }?.fehler ?: "Spielbrett wird vorbereitet …", Modifier.padding(12.dp))
                    }
                    if (direkteAuswahlAktiv && !rundeNull && !planungsmodus && !baubestaetigung) {
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = planRandUnten).padding(horizontal = 8.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                        ) {
                            if (einheit != null) {
                                TextButton(onClick = aktionSchliesst) { Text("Kante wählen · Abbrechen") }
                            } else if (vorgewaehltesBauteil != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        if (werkzeug == SpielKartenWerkzeug.FRACHTSCHIFF) {
                                            if (zustand.mk3 && seewegBearbeitungId == null)
                                                "Freie Küste für einen neuen Hafen, eigenen Hafen für eine Route oder denselben Hafen zum Schiffbau wählen"
                                            else "Frachtschiff: ${if (seewegStart == null) "ersten" else "zweiten"} Hafen wählen"
                                        } else {
                                            "${werkzeug.beschriftung}: ${werkzeug.ziel.name.lowercase()} auf der Karte wählen"
                                        },
                                        modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    TextButton(onClick = {
                                        ausgewaehltesZiel = null
                                        seewegStart = null
                                        beiBauauftragBeendet()
                                    }) {
                                        Text("Auftrag abbrechen")
                                    }
                                }
                            } else if (seewegBearbeitungId != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        "Route ändern: ${if (seewegStart == null) "ersten" else "zweiten"} Hafen wählen",
                                        modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    TextButton(onClick = {
                                        ausgewaehltesZiel = null
                                        seewegStart = null
                                        seewegBearbeitungId = null
                                    }) {
                                        Text("Abbrechen")
                                    }
                                }
                            } else {
                                if (ausgewaehlteTruppenIds.isNotEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            "${ausgewaehlteTruppenIds.size} Truppen bewegen: " +
                                                "Zielkante wählen · günstigste Route wird berechnet",
                                            modifier = Modifier.padding(
                                                start = 10.dp,
                                                top = 6.dp,
                                                bottom = 6.dp,
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                        TextButton(onClick = beendeTruppenbewegung) {
                                            Text("Abbrechen")
                                        }
                                    }
                                } else {
                                    Text(
                                        "Tippen: ${werkzeug.ziel.name.lowercase()} wählen · " +
                                            "Ein Finger: verschieben · Zwei Finger: drehen/zoomen",
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                    if (baubestaetigung) {
                        bestaetigen(Modifier.align(Alignment.BottomCenter).padding(bottom = planRandUnten).padding(horizontal = 8.dp)
                            .widthIn(max = 420.dp).fillMaxWidth())
                    }
                }
            }
            if (kompakteZentrale) {
                // Die freie Fläche ist der 3D-Viewport. Den vom Spieler gesetzten Zoom und Fokus nie überschreiben.
                val rechts = when {
                    rundeNull && startleisteOffen && auswahlOffen && !startUnten -> startBreite + 12.dp
                    else -> 0.dp
                }
                val untenFrei = when {
                    rundeNull && startleisteOffen && auswahlOffen && startUnten -> maxHeight * .35f
                    else -> 0.dp
                }
                brett(Modifier.fillMaxSize().background(blattFarben.grund).padding(end = rechts, bottom = untenFrei))
            } else if (breiteAnsicht) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!planungsmodus) werkzeugleiste(Modifier.widthIn(max = 360.dp).fillMaxSize())
                    brett(Modifier.weight(1f).fillMaxSize())
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!planungsmodus) werkzeugleiste(Modifier.fillMaxWidth().heightIn(max = 300.dp))
                    brett(Modifier.weight(1f).fillMaxWidth())
                }
            }
            if (kompakteZentrale && rundeNull && startleisteOffen) {
                val startRand = Modifier
                    .align(if (startUnten) Alignment.BottomCenter else Alignment.TopEnd)
                    .padding(top = kopfleistenFreiraum, end = 8.dp, bottom = planRandUnten)
                Surface(
                    modifier = if (startUnten) {
                        startRand.padding(start = 8.dp).widthIn(max = 640.dp)
                            .heightIn(max = maxHeight * .45f).fillMaxWidth()
                    } else {
                        startRand.widthIn(max = startBreite).fillMaxWidth()
                    },
                    shape = MaterialTheme.shapes.large,
                    tonalElevation = 6.dp,
                ) {
                    werkzeugleiste(Modifier.padding(10.dp))
                }
            }
            val rand = Modifier.align(Alignment.BottomCenter).padding(bottom = planRandUnten, start = 8.dp, end = 8.dp)
            if (ebene != null) {
                Bauleiste(ebene, aktuell, zustand,
                    beiBeschaffung, bauhandel, beiBauplanAusLager, beiBauplanAusFinanzmitteln, rand,
                    schmal = maxWidth < 700.dp, kamera = betrachtungsStatus)
            } else if (kompakteZentrale && !rundeNull && kartenleiste == null && !wirtschaftOffen) {
                Button(onClick = { bau.oeffnen() }, modifier = rand) { Text("Bauen") }
            } else if (einheitenAktiv && einheit == null && aktionsZiel == null &&
                ausgewaehlteTruppenIds.isEmpty() && vorgewaehltesBauteil == null) {
                EinheitenAuswahl(rand) { neu ->
                    werkzeug = neu
                    einheit = neu
                }
            }
        }
    }

    if (aktionsZiel != null && !baubestaetigung) bestaetigen(Modifier)
}
