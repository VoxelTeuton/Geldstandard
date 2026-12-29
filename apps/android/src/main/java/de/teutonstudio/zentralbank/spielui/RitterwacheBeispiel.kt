package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rememberSpielIcon
import de.teutonstudio.zentralbank.schnittstelle.theme.Tafelgruen
import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben

private val mitte = KartenEcke(0, 0)
private val rand = KartenEcke(2, 0)
private val reich = SpielerId("Beispiel")
private val siedlung = Kapitelstand(bauten = angrenzendeFelder(mitte).mapIndexed { i, feld ->
    Bau(i + 1, reich, gruendung[i], feld = feld)
})

@Composable
internal fun RitterwacheBeispiel() {
    var zentral by rememberSaveable { mutableStateOf(false) }
    val ecke = if (zentral) mitte else rand
    val wache = Truppe(7, reich, Fahrzeug.RITTER, ecke)
    val geschuetzt = siedlung.bewachteFelder(wache)
    val farben = blattFarben
    Surface(color = farben.urkunde, contentColor = farben.text, shape = MaterialTheme.shapes.medium) {
        FlowRow(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.widthIn(max = 248.dp).fillMaxWidth().aspectRatio(1.4f),
                contentAlignment = Alignment.Center) {
                val schritt = maxHeight / 4
                fun punkt(e: KartenEcke) = Offset(e.x.toFloat(), e.y * .8660254f)
                fun Modifier.am(p: Offset) = offset(schritt * p.x, schritt * p.y)
                for (bau in siedlung.bauten) {
                    val ecken = requireNotNull(bau.feld).ecken().map(::punkt)
                    val aktiv = bau in geschuetzt
                    Canvas(Modifier.matchParentSize()) {
                        val pfad = Path().apply {
                            for ((i, ort) in ecken.withIndex()) {
                                val p = center + ort * schritt.toPx()
                                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                            }
                            close()
                        }
                        drawPath(pfad, if (aktiv) Tafelgruen else farben.papier)
                        drawPath(pfad, farben.messing, style = Stroke(1.dp.toPx()))
                    }
                    bau.PlanBild(schritt, Modifier.am(ecken.reduce(Offset::plus) / 3f))
                }
                Image(rememberSpielIcon(R.drawable.katalog_ritter, schritt), null,
                    Modifier.am(punkt(ecke)).size(schritt).background(farben.auswahl, CircleShape))
            }
            // Beim Wechsel soll die Karte trotz der längeren Gebäudeliste am selben Platz bleiben.
            Column(Modifier.width(320.dp)) {
                Text("Wo soll der Ritter stehen?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!zentral, { zentral = false }, { Text("Am Rand") })
                    FilterChip(zentral, { zentral = true }, { Text("In der Mitte") })
                }
                Text("${geschuetzt.size} von ${siedlung.bauten.size} Gebäuden geschützt",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
                Text(geschuetzt.joinToString { it.name }, minLines = 2, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
