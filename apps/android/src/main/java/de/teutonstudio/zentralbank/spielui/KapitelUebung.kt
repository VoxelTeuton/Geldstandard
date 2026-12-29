package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.anwendung.KapitelLernpartie
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Aufgabe(val titel: String, val anleitung: String, val aktion: String)
private val aufgaben = listOf(
    Aufgabe("Der letzte Tauschweg", "Du spielst Anna. Die Goldinflation liegt bei 0,99 %. Nur für Fisch fehlt noch ein Preis. Biete Bert 1 kg Gold für einen Fisch an.", "Tausch anbieten und Zug beenden"),
    Aufgabe("Berts Zug", "Bert besitzt den fehlenden Fisch. Nimmt er an, gibt es für alle zwölf Waren einen Tauschweg zu Gold. Erst der Rundenwechsel macht die neuen Preise wirksam.", "Annehmen und Runde abschließen"),
    Aufgabe("Deine Reichszentrale", "Der Goldstandard beginnt. Ein Fisch kostet jetzt eine Goldmark. Wähle deinen Großmarktplatz für die erste Renovierung aus.", "Großmarktplatz auswählen"),
    Aufgabe("Umbau prüfen", "Die Auswahl hat noch keine Baustoffe verbraucht. Ein Brett und ein Ziegel machen den Großmarktplatz zum Hauptbahnhof. Der Lagerplatz wächst von 40 auf 100.", "Renovierung bestätigen"),
    Aufgabe("Beim Münzpräger", "Die erste Prägung besteht aus reinem Gold. Behalte ein Kilogramm für das Angebot der späteren Zentralbank.", "8 Münzen prägen und Zug beenden"),
    Aufgabe("Die zweite Schwelle", "Bert renoviert, prägt 11 Münzen und importiert Kohle für 1,30 Goldmark. Dann liegen 19,30 von 38 kg Gold im Ausland. Damit ist die Hälfte überschritten.", "Berts Zug spielen und Reform auslösen"),
    Aufgabe("Zwei Preise für Gold", "Eine Goldmark ist jetzt eine Mark. Der Marktpreis gilt für bestehende Goldverträge. Die Bank bietet 90 % des historischen Tauschwerts, berechnet mit den heutigen Warenpreisen.", "Letztes Kilogramm an die Bank verkaufen"),
    Aufgabe("Der Marktpreis bleibt bestehen", "Die Bank hat den Kaufpreis gutgeschrieben. Nur Goldkäufe unter Spielern ändern den Marktpreis zur nächsten Runde.", "Übung abschließen"),
)

@Composable
internal fun KapitelUebung(schliessen: () -> Unit) {
    var schritt by rememberSaveable { mutableIntStateOf(0) }
    BackHandler { if(schritt>0) schritt-- else schliessen() }
    val stand by produceState<SpielZustand?>(null,schritt) {
        value=null
        value=withContext(Dispatchers.Default) { KapitelLernpartie.stand(schritt) }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            TextButton(schliessen) { Text("Zur Lernpartie") }
            LinearProgressIndicator(progress={ (schritt+1f)/aufgaben.size },modifier=Modifier.fillMaxWidth())
            val aufgabe=aufgaben[schritt]
            val z=stand
            if (z==null) CircularProgressIndicator() else {
                val k=requireNotNull(z.kapitel)
                Text("${k.standard.titel} · Runde ${z.rundenzähler+1}",style=MaterialTheme.typography.labelLarge)
                Spieltext(aufgabe.titel,style=MaterialTheme.typography.headlineSmall)
                Spieltext(aufgabe.anleitung)
                val anna=z.spieler.first()
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Spieltext("Anna · ${k.bau(1).name}",style=MaterialTheme.typography.titleMedium)
                        Spieltext(anna.rohstoffe.mengen())
                        if(k.standard!=Standard.ROHSTOFF) {
                            Text("Guthaben · ${anna.geldkonto.anzeige(k)}")
                            if (k.muenzamt!=null) Spieltext("Ausland · ${k.goldanteil().auslandMg.kilo()} Gold")
                        }
                        if(k.standard==Standard.FIAT) {
                            Text("Marktpreis · ${z.marktpreise.getValue(Rohstoff.GOLD).anzeige(k)} je kg")
                            Text("Bankangebot · ${k.handel.ankauf(z.marktpreise)!!.anzeige(k)} je kg")
                        }
                    }
                }
                Button({ if(schritt==aufgaben.lastIndex) schliessen() else schritt++ }) { Spieltext(aufgabe.aktion) }
                if(schritt>0) TextButton({ schritt-- }) { Text("Einen Schritt zurück") }
            }
        }
    }
}
