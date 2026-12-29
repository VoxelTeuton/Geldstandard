package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsBeobachtung
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben
import de.teutonstudio.zentralbank.schnittstelle.theme.Elfenbein
import de.teutonstudio.zentralbank.schnittstelle.theme.Gold
import de.teutonstudio.zentralbank.schnittstelle.theme.Symbol
import de.teutonstudio.zentralbank.schnittstelle.theme.Tinte
import de.teutonstudio.zentralbank.schnittstelle.theme.Vollbildmodus
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen
import kotlin.math.roundToInt

internal enum class KartenAnsicht(val titel: String) {
    WIRTSCHAFTLICH("Wirtschaftlich"),
    STRATEGISCH("Strategisch"),
    MILITAERISCH("Militärisch");

    val zeigtVorkommen: Boolean get() = this == STRATEGISCH

    fun zeigt(typ: SpielObjektTyp): Boolean {
        val truppe = typ.form.truppenTyp != null
        return when (this) {
            WIRTSCHAFTLICH -> typ.baukosten.values.any { it > 0 }
            STRATEGISCH -> !truppe
            MILITAERISCH -> truppe || typ.form == SpielObjektForm.HAFEN || typ.form == SpielObjektForm.GROSSHAFEN ||
                typ.zustand == ObjektDarstellungsZustand.BELAGERT ||
                typ.zustand == ObjektDarstellungsZustand.ZERSTOERT
        }
    }
}

/** Auch die leere Auswahl ist eine gültige Karte. */
internal data class KartenEbenen(val aktiv: Set<KartenAnsicht> = setOf(KartenAnsicht.WIRTSCHAFTLICH)) {
    val wirtschaftlich get() = KartenAnsicht.WIRTSCHAFTLICH in aktiv
    val strategisch get() = KartenAnsicht.STRATEGISCH in aktiv
    val militaerisch get() = KartenAnsicht.MILITAERISCH in aktiv
    val zeigtVorkommen get() = aktiv.any { it.zeigtVorkommen }

    fun zeigt(typ: SpielObjektTyp) = aktiv.any { it.zeigt(typ) }
    fun umschalten(ebene: KartenAnsicht) = KartenEbenen(if (ebene in aktiv) aktiv - ebene else aktiv + ebene)

    val titel: String get() = when (aktiv.size) {
        0 -> "Grundkarte"
        1 -> aktiv.single().titel
        else -> "${aktiv.size} Ebenen"
    }

    companion object {
        val speicher = Saver<KartenEbenen, Array<String>>(
            save = { it.aktiv.map(KartenAnsicht::name).toTypedArray() },
            restore = { KartenEbenen(it.map(KartenAnsicht::valueOf).toSet()) },
        )
    }
}

internal val SpielObjektTyp.baukosten: Map<Rohstoff, Int>
    get() = infos.firstOrNull { it.bezeichnung == "Kosten" }?.rohstoffMengen.orEmpty()

@Composable
internal fun kartenOverlayFreiraum(freiraum: PaddingValues, unten: Dp = freiraum.calculateBottomPadding()): PaddingValues {
    val richtung = LocalLayoutDirection.current
    val system = WindowInsets.safeDrawing.asPaddingValues()
    return PaddingValues(
        start = maxOf(8.dp, freiraum.calculateStartPadding(richtung), system.calculateStartPadding(richtung)),
        top = maxOf(8.dp, freiraum.calculateTopPadding(), system.calculateTopPadding()),
        end = maxOf(8.dp, freiraum.calculateEndPadding(richtung), system.calculateEndPadding(richtung)),
        bottom = maxOf(8.dp, unten, system.calculateBottomPadding()),
    )
}

/** Die interaktive Szene stellt der unteren Spielleiste ihre aktuelle Steuerung bereit. */
internal class Kartenleiste(val aufbauDrehung: KartenDrehung? = null) {
    var steuerung by mutableStateOf<KartenSteuerung?>(null)
}

internal val LocalAktionsleistenHoehe = compositionLocalOf { 0.dp }
internal val LocalKartenleiste = compositionLocalOf<Kartenleiste?> { null }

internal class KartenSteuerung(
    private val auswahl: MutableState<KartenEbenen>,
    private val beobachtung: WirtschaftsBeobachtung?,
    val wirtschaftsAuswahl: WirtschaftsKartenAuswahl,
    val drehung: KartenDrehung,
) {
    val ebenen by auswahl
    val wirtschaft get() = beobachtung.takeIf { ebenen.wirtschaftlich }

    fun umschalten(ebene: KartenAnsicht) {
        auswahl.value = ebenen.umschalten(ebene)
        if (ebene == KartenAnsicht.WIRTSCHAFTLICH && !ebenen.wirtschaftlich) wirtschaftsAuswahl.modus = null
    }
}

@Composable
internal fun SpielbrettSzene.rememberKartenSteuerung(): KartenSteuerung {
    val leiste = LocalKartenleiste.current
    val drehung = leiste?.aufbauDrehung ?: rememberKartenDrehung(betrachtungsStatus)
    val ebenen = rememberSaveable(stateSaver = KartenEbenen.speicher) { mutableStateOf(KartenEbenen()) }
    val auswahl = rememberSaveable(modell.hexagon, saver = wirtschaftsAuswahlSpeicher) { WirtschaftsKartenAuswahl() }
    val steuerung = remember(ebenen, wirtschaft, auswahl, drehung) {
        KartenSteuerung(ebenen, wirtschaft, auswahl, drehung)
    }
    if (leiste != null && zeigeAnsichtsmodi && eingabeAktiv && szeneAktiv) {
        DisposableEffect(steuerung, leiste) {
            leiste.steuerung = steuerung
            onDispose { if (leiste.steuerung === steuerung) leiste.steuerung = null }
        }
    }
    return steuerung
}

/** Ein einzeln eingebettetes Brett hat keinen Spielrahmen. */
@Composable
internal fun EigeneKartenleiste(steuerung: KartenSteuerung, modifier: Modifier) {
    KartenUnterleiste(steuerung, modifier) { kartentasten ->
        Row(Modifier.fillMaxWidth().background(blattFarben.kopf)
            .horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
            kartentasten()
        }
    }
}

/** Die Auswahl sitzt am oberen Rand der gesamten Leiste, unabhängig von der Position der Taste. */
private object UeberUnterleiste : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ) = IntOffset(anchorBounds.left, anchorBounds.top - popupContentSize.height)
}

@Composable
internal fun KartenUnterleiste(
    steuerung: KartenSteuerung?,
    modifier: Modifier = Modifier,
    beiBedienung: () -> Unit = {},
    inhalt: @Composable BoxWithConstraintsScope.(kartentasten: @Composable () -> Unit) -> Unit,
) {
    var offen by remember(steuerung?.drehung) { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        inhalt {
            if (steuerung != null) {
                CompositionLocalProvider(LocalContentColor provides Elfenbein) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        steuerung.AnsichtsTaste(offen) { offen = !offen }
                        Kameratasten(steuerung.drehung, beiBedienung)
                    }
                }
            }
        }
        if (offen && steuerung != null) {
            // Der Fokus fängt auch Zurück und den ersten Klick auf die 3D-Fläche ab.
            val breite = maxWidth
            Popup(popupPositionProvider = UeberUnterleiste, onDismissRequest = { offen = false },
                properties = PopupProperties(focusable = true)) {
                Vollbildmodus()
                Column(Modifier.width(breite).background(blattFarben.kopf).testTag("karten-ansichtsleiste")) {
                    HorizontalDivider(color = Gold.copy(alpha = .4f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        steuerung.Ansichten(Modifier.weight(1f), beiBedienung) { offen = false }
                        IconButton(onClick = { offen = false },
                            modifier = Modifier.semantics { contentDescription = "Kartenebenen schließen" }) {
                            CompositionLocalProvider(LocalContentColor provides Elfenbein) { Symbol(Zeichen.Schliessen) }
                        }
                    }
                    HorizontalDivider(color = Gold.copy(alpha = .4f))
                }
            }
        }
    }
}

@Composable
internal fun Kameratasten(drehung: KartenDrehung, beiBedienung: () -> Unit = {}) {
    val ziel = if (drehung.draufsicht) "Karte" else "Brett"
    @Composable fun taste(icon: Zeichen, titel: String, aktiv: Boolean = true, klick: () -> Unit) {
        IconButton(onClick = { beiBedienung(); klick() }, enabled = aktiv,
            modifier = Modifier.semantics { contentDescription = titel }) {
            Symbol(icon)
        }
    }
    @Composable fun wert(text: String) {
        Text(text, Modifier.widthIn(min = 40.dp), color = Gold, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
    Row(Modifier.testTag("kameratasten"), verticalAlignment = Alignment.CenterVertically) {
        taste(Zeichen.LinksDrehen, "$ziel um $DREHSCHRITT° nach links drehen") { drehung.schritt(false) }
        wert("${drehung.winkel.roundToInt() % 360}°")
        taste(Zeichen.RechtsDrehen, "$ziel um $DREHSCHRITT° nach rechts drehen") { drehung.schritt(true) }
        if (!drehung.draufsicht) {
            VerticalDivider(Modifier.height(24.dp), color = Gold.copy(alpha = .4f))
            taste(Zeichen.Flacher, "Brett flacher betrachten",
                drehung.neigung > BetrachtungsTransformation.MIN_NEIGUNG_GRAD) { drehung.neige(false) }
            wert("${drehung.neigung.roundToInt()}°")
            taste(Zeichen.Steiler, "Brett steiler betrachten",
                drehung.neigung < BetrachtungsTransformation.MAX_NEIGUNG_GRAD) { drehung.neige(true) }
        }
        VerticalDivider(Modifier.height(24.dp), color = Gold.copy(alpha = .4f))
        taste(Zeichen.Verkleinern, "$ziel verkleinern",
            drehung.zoom > BetrachtungsTransformation.MIN_ZOOM) { drehung.zoome(false) }
        wert("${(100*drehung.zoom).roundToInt()} %")
        taste(Zeichen.Vergroessern, "$ziel vergrößern", drehung.zoom < drehung.zoomGrenze) { drehung.zoome(true) }
    }
}

@Composable
private fun KartenSteuerung.AnsichtsTaste(offen: Boolean, umschalten: () -> Unit) {
    val modus = wirtschaftsAuswahl.modus.takeIf { wirtschaft != null }
    val vorschau = modus != null && wirtschaftsAuswahl.vorschau && wirtschaft?.naechsterProzug != null
    val titel = if (ebenen.aktiv.size == 1 && modus != null) modus.titel else ebenen.titel
    Surface(onClick = umschalten, modifier = Modifier.testTag("karten-ansichtsmodus").semantics {
        if (ebenen.aktiv.size > 1) stateDescription = ebenen.aktiv.joinToString { it.titel }
    },
        shape = RoundedCornerShape(9.dp), border = BorderStroke(1.dp, Gold),
        color = Color.Transparent, contentColor = Elfenbein) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Symbol(Zeichen.Karte)
            Text(if (vorschau) "$titel · Vorschau" else titel, style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.rotate(if (offen) 90f else -90f)) { Symbol(Zeichen.Weiter, 15.dp) }
        }
    }
}

@Composable
private fun KartenSteuerung.Ansichten(modifier: Modifier, beiBedienung: () -> Unit, schliessen: () -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        KartenAnsicht.entries.forEach { eintrag ->
            val aktiv = eintrag in ebenen.aktiv
            Surface(checked = aktiv, onCheckedChange = {
                umschalten(eintrag)
                beiBedienung()
            }, shape = RoundedCornerShape(9.dp),
                modifier = Modifier.testTag("kartenebene:${eintrag.name}").semantics { role = Role.Checkbox },
                color = if (aktiv) Gold else Color.Transparent, contentColor = if (aktiv) Tinte else Elfenbein) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(aktiv, onCheckedChange = null, colors = CheckboxDefaults.colors(
                        checkedColor = Tinte, checkmarkColor = Gold, uncheckedColor = Elfenbein))
                    Text(eintrag.titel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        wirtschaft?.let { inhalt ->
            VerticalDivider(Modifier.padding(horizontal = 6.dp).height(28.dp), color = Gold.copy(alpha = .4f))
            WirtschaftsEintraege(inhalt, wirtschaftsAuswahl) { titel, aktiv, waehlen ->
                AnsichtsEintrag(titel, aktiv) {
                    waehlen()
                    beiBedienung()
                    schliessen()
                }
            }
        }
    }
}

@Composable
private fun AnsichtsEintrag(titel: String, aktiv: Boolean, beiKlick: () -> Unit) {
    Surface(onClick = beiKlick, shape = RoundedCornerShape(9.dp),
        modifier = Modifier.semantics { selected = aktiv },
        color = if (aktiv) Gold else Color.Transparent,
        contentColor = if (aktiv) Tinte else Elfenbein) {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center) {
            Text(titel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
