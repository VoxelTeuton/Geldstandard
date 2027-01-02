package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.schnittstelle.theme.*

private val Nacht = Color(0xFF17151B)
private val Rot = Color(0xFFFFA18C)

@Composable
internal fun Kapitelwechsel(k: Kapitelstand, ich: SpielerId, weiter: () -> Unit) {
    key(k.standard) { KapitelDialog(k,ich,weiter) }
}

@Composable
private fun KapitelDialog(k: Kapitelstand, ich: SpielerId, weiter: () -> Unit) {
    val fiat = k.standard==Standard.FIAT
    val akzent = if (fiat) Rot else Gold
    BrettBeiEreignisPausieren()
    Dialog(onDismissRequest=weiter, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        val rahmen = Modifier.widthIn(max=1120.dp).fillMaxWidth(.96f)
        Surface(rahmen.testTag("kapitelwechsel"),shape=RoundedCornerShape(22.dp),
            border=BorderStroke(1.dp,akzent),contentColor=Elfenbein,color=if (fiat) Nacht else Tannengruen) {
            BoxWithConstraints(Modifier.background(Brush.verticalGradient(listOf(
                if (fiat) Color(0xFF50232B) else Color(0xFF226048),Color.Transparent
            ))).padding(if (fiat) 20.dp else 16.dp)) {
                val nebeneinander = maxWidth >= 620.dp && (maxWidth >= 840.dp || maxHeight < 540.dp)
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                    if (nebeneinander) Box(Modifier.weight(1.6f)) { Kapitelbaustelle(fiat) }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                            verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Kapitelkopf(fiat,akzent)
                            if (!nebeneinander) Kapitelbaustelle(fiat)
                            if (fiat) FiatstandardText(k,ich,k.wechsel.lastOrNull { it.standard==Standard.FIAT })
                            else GoldstandardText(k.muenzamt?.aktuell,k.reiche[ich]?.brauchtGross==true)
                        }
                        Button(onClick=weiter,modifier=Modifier.fillMaxWidth().testTag("kapitel-weiter"),
                            colors=ButtonDefaults.buttonColors(containerColor=akzent,contentColor=Nacht)) {
                            Text(if (fiat) "Zur Kenntnis nehmen" else "Hauptbahnhof wählen")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Kapitelkopf(fiat: Boolean, akzent: Color) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        CompositionLocalProvider(LocalContentColor provides akzent) {
            Symbol(if (fiat) Zeichen.Blatt else Zeichen.Finanzen,24.dp)
            Text(if (fiat) "KAPITEL III  ·  DEKRET" else "KAPITEL II  ·  DURCHBRUCH",
                style=MaterialTheme.typography.labelLarge)
        }
    }
    Text(if (fiat) "Der Fiatstandard" else "Der Goldstandard",fontFamily=FontFamily.Serif,
        style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold)
    HorizontalDivider(color=akzent.copy(alpha=.6f))
}

@Composable
internal fun Kapitelseite(seite: Buchseite.Kapitel, ich: SpielerId?) {
    val fiat=seite.standard==Standard.FIAT
    Surface(Modifier.fillMaxSize(),color=if (fiat) Nacht else Tannengruen,contentColor=Elfenbein) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Kapitelkopf(fiat,if (fiat) Rot else Gold)
            Kapitelbaustelle(fiat)
            // Die erste Prägung ist auch nach Auflösung des Münzamts noch bestimmbar.
            if (fiat) FiatstandardText(null,ich,seite.wechsel)
            else GoldstandardText(Praegung(seite.runde ?: 0),null)
        }
    }
}

@Composable
private fun FiatstandardText(k: Kapitelstand?, ich: SpielerId?, wechsel: Wechsel?) {
    Text("Das Siegel ist echt. Das Mandat fehlt.",color=Rot,style=MaterialTheme.typography.titleMedium)
    Text("Der Münzpräger wird zur Zentralbank. Die Goldbindung endet. Jeder Kipper & Wigger wird zur Geschäftsbank.")
    Text("1 Goldmark → 1 Mark",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
    Text("Die Schalter für die Goldeinlösung bleiben geschlossen. Die Anordnung gilt in allen Reichen. Ein Veto ist ausgeschlossen.")
    if (wechsel!=null) {
        Text("Erster Goldpreis · ${wechsel.preis.anzeige(Standard.FIAT)} je kg")
        if (wechsel.banken>0) Text("Für den Umbau der Banken zahlte die Zentralbank ${wechsel.importkosten.anzeige(Standard.FIAT)}.")
        val gutschrift = wechsel.bankgutschriften[ich] ?: 0L
        if (gutschrift>0) Text("Deine bisherigen Einlagen von $gutschrift kg wurden in $gutschrift Mark umgewandelt.")
    }
    Text("Reiche ohne Hauptbahnhof scheiden mit der Reform aus.",color=Rot)
    if (k==null) return
    for (fahrt in k.reiche[ich]?.stillgelegt.orEmpty()) {
        val ziel = k.bauten.find { it.id==fahrt.nach } ?: continue
        Text("Stillgelegt · № ${fahrt.von} → ${ziel.titel()} · ${if (ziel.feld==null) "Schienen planen" else "Lkw zuweisen"}")
    }
}

@Composable
private fun GoldstandardText(praegung: Praegung?, brauchtGross: Boolean?) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        praegung?.let { Goldmuenze(it) }
        Column {
            Text("Die erste Goldmark",color=Gold,style=MaterialTheme.typography.titleMedium)
            if (praegung!=null) Text("Alle Reiche teilen sich einen Münzpräger.")
        }
    }
    Text("Auf den Märkten schreiben die Händler zum ersten Mal alle Preise in derselben Währung aus. Was gestern eine Kette von Tauschgeschäften brauchte, gelingt heute mit einer Zahlung.")
    if (praegung!=null) {
        Text("Erste Prägung · 1 kg Gold je Münze",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        Text("Unter Finanzen kannst du Gold beim gemeinsamen Münzpräger abgeben. Im Geldbeutel siehst du die Reinheit jeder Runde. Du kannst jetzt Kipper & Wigger bauen, um ältere Münzen einzuschmelzen.")
        Text("Private Anleihen kannst du jetzt Mitspielern und Bots anbieten. Geschäftsbanken kaufen sie ab dem Fiatstandard.")
        Text("Sobald am Rundenende mindestens die Hälfte des Goldes im Ausland liegt, beginnt der Fiatstandard. Reiche ohne Hauptbahnhof scheiden dann aus.",color=Gold)
    } else Text("In dieser älteren Partie kannst du jede Goldmark bei der Zentralbank gegen 1 kg Gold einlösen.")
    if (brauchtGross!=null) Text("Wähle einen ${if (brauchtGross) "Großmarktplatz" else "Marktplatz"} als Hauptbahnhof. Bis zum Umbau arbeiten deine Betriebe weiter.")
    else Text("Mit dem Goldstandard kann jedes Reich einen Marktplatz zum Hauptbahnhof ausbauen.")
}

@Composable
internal fun FiatstandardKarte(blick: Fiatausblick, kompakt: Boolean) {
    var offen by remember { mutableStateOf(false) }
    val anteil=blick.anteil
    val ausland=anteil?.let { "Ausland · ${it.auslandMg.kilo()} von ${it.gesamtMg.kilo()}" }
    Card(onClick={ offen=true },modifier=Modifier.fillMaxWidth().testTag("fiatstandard-karte"),
        colors=CardDefaults.cardColors(containerColor=Nacht,contentColor=Elfenbein),border=BorderStroke(1.dp,Rot)) {
        Column(Modifier.padding(horizontal=14.dp,vertical=if (kompakt) 6.dp else 10.dp),
            verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text("Weg zum Fiatstandard",style=MaterialTheme.typography.labelLarge,color=Rot)
            if (!kompakt) Text(ausland ?: "Bankgold · ${blick.bank} von ${blick.ziel} kg",style=MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress={ anteil?.let { (2*it.anteil).toFloat().coerceAtMost(1f) } ?: (blick.reserveProzent/100f) },
                modifier=Modifier.fillMaxWidth().height(6.dp).testTag("fiatstandard-fortschritt"),
                color=Rot,trackColor=Elfenbein.copy(alpha=.2f))
            val stand = when {
                anteil!=null -> if (blick.bereit) "Reform zum Rundenende" else "Ziel 50 %"
                blick.bereit -> "Alle Bedingungen erfüllt"
                !blick.renoviert -> "Renovierung offen"
                !blick.preiseVollstaendig -> "Preise fehlen"
                else -> "Noch ${blick.fehlt} kg"
            }
            val wert=anteil?.let { "Ausland %.2f %%".format(java.util.Locale.GERMAN,it.anteil*100) } ?: "Reserve ${blick.reserveProzent} %"
            Text("$wert · $stand",style=MaterialTheme.typography.labelSmall)
        }
    }
    if (offen) AlertDialog(onDismissRequest={ offen=false },containerColor=Nacht,titleContentColor=Rot,
        textContentColor=Elfenbein,title={ Text("Weg zum Fiatstandard") },text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                if (ausland!=null) {
                    Text(ausland)
                    Text("Importe bringen den Goldgehalt der bezahlten Münzen ins Ausland. Exporte holen Gold zurück. Auch Schenkungen und neue Förderung zählen.")
                    Text("Liegen am Rundenende mindestens 50 % des geförderten Goldes im Ausland, wird der Münzpräger zur Zentralbank. Reiche ohne Hauptbahnhof scheiden aus.",color=Rot)
                } else {
                    Text("Bankgold · ${blick.bank} von ${blick.ziel} kg")
                    Text("Spielergold · ${blick.privat} kg\nFörderprognose · ${blick.foerderung} kg je Runde")
                    Text("Die Bank braucht mehr als das Vierfache der Summe aus Spielergold und zehn Runden Goldförderung.")
                    Text(if (blick.reserveProzent==100) "Die Reserve reicht aus." else "Bei den aktuellen Beständen fehlen ${blick.fehlt} kg.")
                    Text(if (blick.renoviert) "Ein Reich ist vollständig renoviert." else "Mindestens ein Reich muss alle Gebäude renovieren.")
                    Text(if (blick.preiseVollstaendig) "Alle Preise liegen vor." else "Für den Reformpreis fehlen noch Preisdaten.")
                    Text("Sind am Rundenende alle Bedingungen erfüllt, tritt die Reform automatisch in Kraft.",color=Rot)
                }
            }
        },confirmButton={ TextButton({ offen=false }) { Text("Schließen",color=Rot) } })
}
