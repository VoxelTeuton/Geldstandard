package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import java.util.Locale

internal fun Goldausblick.prognosetext(): String {
    val n = rundenBisGrenze
    val ziel = if (fehlendeWaren.isEmpty()) "Goldstandard" else "Inflationsziel"
    return when {
        erschliessungOffen -> "Prognose nach der Erschließung"
        n==null && foerderungProRunde==0L -> "Keine Goldförderung"
        n==null -> "Prognose offen"
        n==1 && fehlendeWaren.isNotEmpty() -> "Inflationsziel zum Rundenende erfüllt"
        n==1 -> "Goldstandard ab nächster Runde"
        else -> "$ziel in ca. $n Runden"
    }
}

@Composable
internal fun GoldstandardKarte(ausblick: Goldausblick, kompakt: Boolean, goldOeffnen: () -> Unit) {
    val wege = grundwaren.size-ausblick.fehlendeWaren.size
    val inflation = ausblick.mittel?.let {
        "%.3f %%".format(Locale.GERMAN,100*it.z.toDouble()/it.n.toDouble())
    } ?: "${ausblick.messwerte}/5 Messwerte"
    Card(onClick=goldOeffnen,modifier=Modifier.fillMaxWidth().testTag("goldstandard-karte"),
        colors=CardDefaults.cardColors(containerColor=Tannengruen,contentColor=Elfenbein),
        border=BorderStroke(1.dp,Gold),elevation=CardDefaults.cardElevation(defaultElevation=5.dp)) {
        Column(Modifier.padding(horizontal=14.dp,vertical=if (kompakt) 6.dp else 10.dp),
            verticalArrangement=Arrangement.spacedBy(4.dp)) {
            if (!kompakt) Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Weg zum Goldstandard",Modifier.weight(1f),style=MaterialTheme.typography.labelLarge,color=Gold)
                Text("$wege/${grundwaren.size} Tauschwege",style=MaterialTheme.typography.labelMedium)
            }
            Text(ausblick.prognosetext(),style=if (kompakt) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress={ ausblick.fortschritt/100f },
                modifier=Modifier.fillMaxWidth().height(6.dp).testTag("goldstandard-fortschritt"),
                color=Gold,trackColor=Elfenbein.copy(alpha=.2f))
            if (kompakt) Text("Goldstandard · $wege/${grundwaren.size} Tauschwege · $inflation",style=MaterialTheme.typography.labelSmall)
            else Text("Goldinflation · $inflation   ·   Ziel unter 1 %",style=MaterialTheme.typography.bodySmall)
        }
    }
}
