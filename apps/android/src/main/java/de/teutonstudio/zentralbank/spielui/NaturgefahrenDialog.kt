package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext

@Composable
internal fun NaturgefahrenDialog(
    z: SpielZustand, meldung: Naturmeldung, schliessen: () -> Unit, senden: (Auftrag) -> Unit
) {
    val art=meldung.art.vorfall
    Krisendialog(art.name.lowercase(),art.titel,schliessen) {
        Spieltext(when (meldung.art) {
            Naturgefahr.FLUTWELLE -> "Eine Flutwelle hat deinen Küstenbetrieb zerstört. Bis zur Reparatur ruht die Produktion."
            Naturgefahr.ERDBEBEN -> "Ein Erdbeben hat deinen Betrieb zerstört. Bis zur Reparatur ruht die Produktion."
            Naturgefahr.ASTEROIDENEINSCHLAG -> "Ein Asteroid hat deinen Betrieb zerstört. Der Meteorit liegt auf dem Schutt im Krater. Mit dem Wiederaufbau beginnt die Produktion wieder."
            Naturgefahr.WALDBRAND -> if (meldung.betriebe.size>1)
                "Das Feuer ist auf den Nachbarbetrieb übergesprungen. Du kannst beide Betriebe einzeln reparieren."
            else "Der Waldbrand hat deinen Betrieb zerstört. Bis zur Reparatur ruht die Produktion."
        })
        Vorfallszene(z,art,meldung.betriebe)
        // Die Szene zeigt den Schadenszeitpunkt. Für die Buchung zählt der aktuelle Zustand.
        for (ziel in meldung.betriebe) key(ziel.id) {
            val bau=requireNotNull(z.kapitel).bauten.find { it.id==ziel.id && it.besitzer==ziel.besitzer }
            val sperre=if (bau?.zerstoert==true) reparatursperre(z,bau) else null
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Row(Modifier.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    ziel.PlanBild()
                    Text("${ziel.name} № ${ziel.id}",style=MaterialTheme.typography.titleMedium)
                }
                Row(Modifier.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    when {
                        bau==null -> Text("Nicht mehr in deinem Besitz")
                        !bau.zerstoert -> Text("Repariert",color=MaterialTheme.colorScheme.primary)
                        else -> {
                            PlanWaren(bau.baukosten())
                            Button({ senden(Auftrag(Vorgang.REPARIEREN,bau.id)) },
                                Modifier.testTag("krise-reparieren-${bau.id}"),enabled=sperre==null) {
                                Text("Reparieren")
                            }
                        }
                    }
                }
            }
            if (sperre!=null) Spieltext(sperre,color=MaterialTheme.colorScheme.error)
        }
    }
}
