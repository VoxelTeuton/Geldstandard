package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext

internal fun Bau.forstschadenTitel() = if (typ == BauteilTyp.FOERSTER) "Forsthaus zerstört" else "$name zerstört"

@Composable
internal fun ForstunfallDialog(z: SpielZustand, bau: Bau, schliessen: () -> Unit, senden: (Auftrag) -> Unit) {
    val sperre=reparatursperre(z,bau)
    Krisendialog("forstunfall",bau.forstschadenTitel(),schliessen,aktionen={
        Button({ schliessen(); senden(Auftrag(Vorgang.REPARIEREN,bau.id)) },enabled=sperre==null) { Text("Neu bauen") }
    }) {
        Spieltext(if (bau.typ == BauteilTyp.FOERSTER)
            "Eine gefällte Fichte ist aufs Dach gestürzt. Wenn du jetzt neu baust, liefert der Betrieb ab der nächsten Runde wieder Holz."
        else "Beim Fällen ist eine Fichte aufs Dach gestürzt. Der Betrieb ruht bis zum Wiederaufbau.")
        Vorfallszene(z,Vorfallart.FORSTUNFALL,listOf(bau))
        FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
            verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                bau.PlanBild()
                Text("${bau.name} № ${bau.id}",style=MaterialTheme.typography.titleMedium)
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Neubaukosten",style=MaterialTheme.typography.labelLarge)
                PlanWaren(bau.baukosten())
            }
        }
        if (sperre!=null) Spieltext(sperre,color=MaterialTheme.colorScheme.error)
    }
}
