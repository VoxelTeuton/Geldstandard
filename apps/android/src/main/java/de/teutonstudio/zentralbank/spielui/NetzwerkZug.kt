package de.teutonstudio.zentralbank.spielui

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.beobachtung.SpielBeobachtung
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.fachlogik.planung.PhasenPlan
import de.teutonstudio.zentralbank.schnittstelle.theme.Elfenbein
import de.teutonstudio.zentralbank.schnittstelle.theme.Gold
import de.teutonstudio.zentralbank.schnittstelle.theme.Tannengruen

internal data class NetzwerkZug(
    val text: String,
    val spieler: SpielerId? = null,
    val zugId: Long? = null,
    val eigenerZug: Boolean = false,
)

/** Eine geplante Übergabe kann in der Vorschau schon den nächsten Spieler zeigen.
 * Der Host liefert nur dem tatsächlich aktiven Spieler seinen eigenen Phasenplan. */
internal fun SpielBeobachtung.netzwerkZug(plan: PhasenPlan? = null, veraltet: Boolean = false): NetzwerkZug {
    if (veraltet) return NetzwerkZug("Zugstatus nicht aktuell")
    val eigenerPlan = plan?.takeIf { kapitelspiel == null && it.spieler == betrachtenderSpieler }
    if (eigenerPlan == null && (ergebnis != null || kapitelspiel?.ergebnis != null)) {
        return NetzwerkZug("Spiel beendet")
    }
    val id = if (kapitelspiel != null) kapitelspiel?.aktiverSpieler else eigenerPlan?.spieler ?: zug?.aktiverSpieler
    val name = spieler.firstOrNull { it.id == id }?.name ?: return NetzwerkZug("Warte auf Zugstatus")
    val selbst = id == betrachtenderSpieler
    return NetzwerkZug(
        if (selbst) "Du bist am Zug" else "$name ist am Zug",
        id, kapitelspiel?.zugStatus?.zugId ?: eigenerPlan?.zugId ?: zug?.zugId, selbst,
    )
}

@Composable
internal fun Zuganzeige(zug: NetzwerkZug, modifier: Modifier = Modifier) {
    Surface(
        modifier.widthIn(max = 280.dp),
        shape = MaterialTheme.shapes.small,
        color = if (zug.eigenerZug) Gold else Elfenbein.copy(alpha = .12f),
        contentColor = if (zug.eigenerZug) Tannengruen else Elfenbein,
    ) {
        Text(zug.text, Modifier.testTag("netzwerk-zug").semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Beim Einstieg reicht die feste Anzeige. Auch bei geöffnetem Dialog einen Wechsel melden. */
@Composable
internal fun ZugwechselHinweis(zug: NetzwerkZug, ansicht: SpielerId) {
    val context = LocalContext.current
    var zuletzt by remember(ansicht) { mutableStateOf<NetzwerkZug?>(null) }
    DisposableEffect(ansicht, zug.spieler, zug.zugId) {
        val vorher = zuletzt
        val wechsel = zug.spieler != null && vorher != null &&
            (vorher.spieler != zug.spieler || vorher.zugId != zug.zugId)
        if (zug.spieler != null) zuletzt = zug
        val hinweis = if (wechsel) Toast.makeText(context, zug.text, Toast.LENGTH_SHORT).also { it.show() } else null
        onDispose { hinweis?.cancel() }
    }
}
