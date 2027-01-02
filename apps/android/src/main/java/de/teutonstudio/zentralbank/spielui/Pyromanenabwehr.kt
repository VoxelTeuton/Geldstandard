package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun Pyromanenabwehr(z: SpielZustand, pyro: Truppe, ritter: Int?, schliessen: ()->Unit,
                             ort: ()->Unit, senden: (Auftrag)->Unit) = key(z,pyro,ritter) {
    val k=requireNotNull(z.kapitel)
    val ich=requireNotNull(z.aktiverSpieler)
    val name=z.spieler.first { it.id==pyro.besitzer }.name
    val plan by produceState<Result<Auftrag>?>(null) {
        value=withContext(Dispatchers.Default) { runCatching { z.abfangauftrag(pyro,ritter) } }
    }
    val a=plan?.getOrNull()
    val m=remember(z,pyro,a?.bestaetigt) {
        if (a?.bestaetigt==true) z.kriegserklaerung(ich,pyro.besitzer)
        else Kriegsmeldung(ich,pyro.besitzer,Kriegsanlass.ERKLAERUNG)
    }
    BrettBeiEreignisPausieren()
    Dialog(schliessen,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.widthIn(max=760.dp).fillMaxWidth(.94f).heightIn(max=760.dp),
            shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(horizontal=22.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Spieltext("Pyromane № ${pyro.id} von $name",style=MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    when {
                        plan==null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        a==null -> Spieltext(plan?.exceptionOrNull()?.message ?: "Kein Zugriff möglich.")
                        else -> {
                            when {
                                a.bestaetigt -> {
                                    Spieltext("Eine Ritterwache schützt den Pyromanen. Ein Angriff auf die Eskorte bedeutet Krieg.")
                                    Spieltext(z.kriegstext(m,true))
                                }
                                k.feinde(ich,pyro.besitzer) -> Spieltext("Du bist bereits mit $name im Krieg.")
                                else -> Spieltext("Du kannst den Pyromanen ohne Kriegserklärung abfangen. Der Frieden mit $name bleibt bestehen.")
                            }
                            val t=k.truppen.single { it.id==a.id }
                            val anzahl=a.ritter.size
                            val wer=if (anzahl==1) "Ritter № ${a.id}" else "$anzahl Ritter"
                            val n=if (t.ecke==a.ecke) 0 else a.via.size+1
                            val weg=when (n) { 0 -> "vor Ort"; 1 -> "1 Kante"; else -> "$n Kanten" }
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                Spieltext("$wer · $weg")
                                if (n>0) PlanWaren(mapOf(t.marschkosten to n*anzahl),abzug=true)
                                else Text("Kostenfrei")
                            }
                            if (anzahl>1) {
                                val danach=KapitelRegeln.schritt(z,z.auftrag(a)).zustand.kapitel!!
                                val verluste=anzahl-danach.truppen.count { it.id in a.ritter }
                                if (verluste>0) Spieltext("Du verlierst dabei $verluste Ritter.",color=MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Kriegsszene(z,m,246.dp)
                }
                FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp,Alignment.End)) {
                    Nebentaste("Ort wählen",zeichen=Zeichen.Karte,beiKlick=ort)
                    Nebentaste("Abbrechen",beiKlick=schliessen)
                    if (a!=null) Button({ senden(a) },Modifier.testTag("pyromane-abfangen")) {
                        Text(if (a.bestaetigt) "Krieg erklären und abfangen" else "Abfangen")
                    }
                }
            }
        }
    }
}
