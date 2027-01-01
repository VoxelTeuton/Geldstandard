package de.teutonstudio.zentralbank.schnittstelle.kategorien

import android.content.Intent
import de.teutonstudio.zentralbank.netzwerk.DirektDialog
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.netzwerk.istNetzwerkspiel
import de.teutonstudio.zentralbank.netzwerk.WlanMehrspielerActivity
import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.netzwerk.WlanSpielBeitretenActivity
import de.teutonstudio.zentralbank.netzwerk.WlanSpielErstellenActivity
import de.teutonstudio.zentralbank.netzwerk.ZeitspielActivity
import de.teutonstudio.zentralbank.spielui.BuecherDialog
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal fun letztePartie(spielstaende: List<SpielstandUebersicht>) =
    spielstaende.filter { it.id >= 0 && it.istLadbar }.maxByOrNull { it.id }

private enum class Auswahl { GRUENDEN, BUECHER, TEST }

@Composable
fun Hauptmenü(
    beiNeu: () -> Unit,
    beiLade: () -> Unit,
    beiLebensraeume: () -> Unit,
    beiJetztSpielen: () -> Unit,
    spielstartLaeuft: Boolean = false,
    letzte: SpielstandUebersicht? = null,
    beiFortsetzen: (Long) -> Unit = {},
    beiVorlagen: () -> Unit = beiLebensraeume,
    beiLernen: () -> Unit = {},
    beiAktivePartien: () -> Unit = {},
) {
    val context = LocalContext.current
    var auswahl by rememberSaveable { mutableStateOf<Auswahl?>(null) }
    val aktiv = !spielstartLaeuft
    Column(Modifier.fillMaxSize().background(Tannengruen)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val breit = maxWidth >= 760.dp
            val kompakt = maxHeight < 560.dp
            val rand = maxWidth * .06f
            val titelMax = (if (kompakt) 46f else 62f) / LocalDensity.current.fontScale
            // Der Uhrturm liegt bei 72 % der Bildbreite, auch im Hochformat rechts der Tasten.
            Image(painterResource(R.drawable.kuestenland), null, Modifier.matchParentSize(),
                alignment = BiasAbsoluteAlignment(.44f, 0f), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(
                Brush.horizontalGradient(0f to Tannengruen, .15f to Tannengruen.copy(alpha = .94f),
                    .45f to Tannengruen.copy(alpha = if (breit) .53f else .78f),
                    1f to Tannengruen.copy(alpha = if (breit) .12f else .46f)),
            ).background(Brush.verticalGradient(.67f to Color.Transparent, 1f to Tannengruen.copy(alpha = .86f))))
            Column(
                Modifier.fillMaxHeight().padding(horizontal = rand).widthIn(max = 374.dp)
                    .fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    MarkSiegel(klein = kompakt)
                    Text("SPIELMENÜ", color = Gold, style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 2.4.sp, fontWeight = FontWeight.Bold)
                    HorizontalDivider(Modifier.weight(1f), color = Gold.copy(alpha = .55f))
                }
                Spacer(Modifier.height(if (kompakt) 8.dp else 15.dp))
                BasicText(stringResource(R.string.app_name), Modifier.fillMaxWidth().semantics { heading() },
                    style = androidx.compose.ui.text.TextStyle(color = Elfenbein, fontFamily = FontFamily.Serif,
                        letterSpacing = (-.015).em),
                    maxLines = 1, softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = 1.sp, maxFontSize = titelMax.sp))
                Text("Version ${BuildConfig.VERSION_NAME}  ·  Build ${BuildConfig.VERSION_CODE}",
                    color = Elfenbein, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(if (kompakt) 10.dp else 20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (letzte != null) {
                        SpielTaste("Fortsetzen", Zeichen.Pfeil, Modifier.fillMaxWidth(), aktiv = aktiv,
                            rahmen = Gold, grund = Tannengruen.copy(alpha = .91f), menue = true,
                            hinweis = "Partie ${letzte.id}  ·  Runde ${letzte.runde}\n${letzte.spielerNamen.joinToString()}") {
                            if (context.istNetzwerkspiel(letzte.id)) {
                                context.startActivity(Intent(context, WlanMehrspielerActivity::class.java)
                                    .putExtra(WlanMehrspielerActivity.SPIELSTAND, letzte.id))
                            } else beiFortsetzen(letzte.id)
                        }
                    }
                    SpielTaste("Partie gründen", Zeichen.Neu, Modifier.fillMaxWidth(), betont = true,
                        aktiv = aktiv, menue = true) { auswahl = Auswahl.GRUENDEN }
                    SpielTaste("Spiel lernen", Zeichen.Buch, Modifier.fillMaxWidth(), aktiv = aktiv,
                        menue = true, rahmen = Gold, grund = Tannengruen.copy(alpha = .8f), beiKlick = beiLernen)
                    SpielTaste("Schnellspiel", Zeichen.Spieler,
                        Modifier.fillMaxWidth(), aktiv = aktiv, menue = true, rahmen = Elfenbein.copy(alpha = .44f),
                        grund = Elfenbein.copy(alpha = .09f), beiKlick = beiJetztSpielen)
                    SpielTaste("Spiel beitreten", Zeichen.Welt, Modifier.fillMaxWidth(), aktiv = aktiv, menue = true) {
                        context.startActivity(Intent(context, WlanSpielBeitretenActivity::class.java))
                    }
                    SpielTaste("Zeitversetztes Netzwerkspiel", Zeichen.Welt, Modifier.fillMaxWidth(), aktiv = aktiv, menue = true) {
                        context.startActivity(Intent(context, ZeitspielActivity::class.java))
                    }
                    SpielTaste("Verbindung testen", Zeichen.Welt, Modifier.fillMaxWidth(), aktiv = aktiv, menue = true) {
                        auswahl = Auswahl.TEST
                    }
                }
            }
            if (!aktiv) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                color = Gold, trackColor = Tannengruen)
            if (breit && !kompakt) Row(Modifier.align(Alignment.BottomEnd).padding(end = rand, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CompositionLocalProvider(LocalContentColor provides Elfenbein) {
                    Symbol(Zeichen.Karte, 23.dp)
                    Text("Küstenland", fontFamily = FontFamily.Serif, fontSize = 22.sp, fontStyle = FontStyle.Italic)
                }
            }
            spielvorschau?.Anzeigen("menue", Modifier.fillMaxSize()) { emptyMap() }
        }
        HorizontalDivider(color = Gold.copy(alpha = .8f))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val breite = maxWidth.value / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val ziele = listOf(
                Triple("Spielstände", Zeichen.Blatt, beiLade),
                Triple("Aktive Partien", Zeichen.Wechsel, beiAktivePartien),
                Triple("Lebensräume", Zeichen.Karte, beiLebensraeume),
                Triple("Vorlagen", Zeichen.Ebenen, beiVorlagen),
                Triple("Bücher", Zeichen.Buch, { auswahl = Auswahl.BUECHER }),
            )
            if (breite < 730f) {
                val zeilen = if (breite < 450f) ziele.chunked(2) else listOf(ziele.take(2), ziele.drop(2))
                Column {
                    zeilen.forEach { zeile ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            zeile.forEach { (titel, symbol, aktion) ->
                                SpielTaste(titel, symbol, Modifier.weight(1f), aktiv = aktiv, beiKlick = aktion)
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceAround) {
                    ziele.forEach { (titel, symbol, aktion) ->
                        SpielTaste(titel, symbol, aktiv = aktiv, beiKlick = aktion)
                    }
                }
            }
        }
    }

    when (auswahl) {
        Auswahl.TEST -> DirektDialog { auswahl = null }
        Auswahl.GRUENDEN -> SpielHinweis(
            onDismissRequest = { auswahl = null },
            title = { Text("Partie gründen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Wo möchtet ihr spielen?")
                    Button(onClick = { auswahl = null; beiNeu() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Auf diesem Gerät")
                    }
                    OutlinedButton(onClick = {
                        auswahl = null
                        context.startActivity(Intent(context, WlanSpielErstellenActivity::class.java))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Netzwerkpartie") }
                    OutlinedButton(onClick = {
                        auswahl = null
                        context.startActivity(Intent(context, ZeitspielActivity::class.java)
                            .putExtra(ZeitspielActivity.NEU, true))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Zeitversetztes Netzwerkspiel") }
                }
            },
            confirmButton = { TextButton(onClick = { auswahl = null }) { Text("Abbrechen") } },
        )
        Auswahl.BUECHER -> BuecherDialog { auswahl = null }
        null -> Unit
    }
}
