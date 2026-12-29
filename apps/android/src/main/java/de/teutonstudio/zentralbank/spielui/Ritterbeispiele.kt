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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rememberSpielIcon
import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben

@Composable
private fun Ritterbeispiel(bild: @Composable () -> Unit, inhalt: @Composable ColumnScope.() -> Unit) {
    Surface(color = blattFarben.urkunde, contentColor = blattFarben.text, shape = MaterialTheme.shapes.medium) {
        FlowRow(Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(302.dp), contentAlignment = Alignment.Center) { bild() }
            Column(Modifier.width(374.dp), content = inhalt)
        }
    }
}

@Composable
internal fun Erschliessungsbeispiel() {
    var weg by rememberSaveable { mutableStateOf(Kutschenweg.DIREKT) }
    var abgezogen by rememberSaveable(weg) { mutableStateOf(false) }
    val netz = remember(weg, abgezogen) { Ritteruebungen.erschliessen(weg, abgezogen) }
    Ritterbeispiel({ Kutschenplan(netz, abgezogen) }) {
        Text("Wie erreichst du alle drei Betriebe?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (wahl in Kutschenweg.entries) {
                FilterChip(weg == wahl, { weg = wahl }, { Text(wahl.titel) })
            }
        }
        val fahrten = if (netz.kutschen == 1) "1 Kutsche" else "${netz.kutschen} Kutschen"
        Text("${netz.betriebe.size} von 3 angeschlossen · $fahrten",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
        Text(when {
            abgezogen && weg == Kutschenweg.DIREKT -> "Die Kutsche fährt weiter zum Förster. Für diese direkte Verbindung brauchst du den Ritter nicht."
            abgezogen && weg == Kutschenweg.ECKE -> "Der Ertragsring verschwindet. Beide Betriebe verlieren den Anschluss und die Kutsche wird frei."
            abgezogen -> "Mit dem Ritter verschwinden sein Ring und beide Fahrten. Beide Kutschen sind wieder frei."
            weg == Kutschenweg.DIREKT -> "Nur der Förster liefert zum Markt. Was passiert, wenn die Kutsche zum Ritter fährt?"
            weg == Kutschenweg.ECKE -> "Förster und Ackerbau liegen im Ring des Ritters. Beide liefern mit derselben Kutsche zum Markt."
            else -> "Die zweite Kutsche fährt vom Ritter zur Goldgrube. Jetzt liefern alle drei Betriebe zum Markt."
        }, minLines = 3, style = MaterialTheme.typography.bodyMedium)
        FilledTonalButton({ abgezogen = !abgezogen }) {
            Text(if (abgezogen) "Zurück zum Plan" else "Ritter abziehen")
        }
    }
}

@Composable
private fun Kutschenplan(netz: Anschluss, abgezogen: Boolean) {
    val farben = blattFarben
    val direkt = FOERSTER in netz.betriebe && !netz.ritterring
    val weiter = GOLDMINE in netz.betriebe
    BoxWithConstraints(Modifier.fillMaxWidth().height(222.dp), contentAlignment = Alignment.Center) {
        val x = maxWidth / 2 - 36.dp
        val y = 80.dp
        Canvas(Modifier.matchParentSize()) {
            val mitte = center - Offset(0f, 9.dp.toPx())
            val rechts = Offset(x.toPx(), 0f)
            val unten = Offset(0f, y.toPx())
            if (direkt) drawLine(farben.messing, mitte - rechts, mitte - unten, 3.dp.toPx())
            if (netz.ritterring) {
                drawLine(farben.messing, mitte - rechts, mitte, 3.dp.toPx())
                drawLine(farben.messing, mitte - unten, mitte + unten, 2.dp.toPx())
            }
            if (weiter) drawLine(farben.messing, mitte, mitte + rechts, 3.dp.toPx())
        }
        @Composable fun ort(name: String, bild: Int, aktiv: Boolean, modifier: Modifier) {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                Image(rememberSpielIcon(bild, 40.dp), null, Modifier.background(
                    if (aktiv) farben.auswahl else farben.papier, CircleShape
                ).padding(3.dp).size(40.dp).alpha(if (aktiv) 1f else .45f))
                Text(name, Modifier.background(farben.urkunde), style = MaterialTheme.typography.labelMedium)
            }
        }
        ort("Markt", R.drawable.katalog_marktplatz, true, Modifier.offset(x = -x))
        ort("Förster", R.drawable.wirtschaftseinheit_foerster, FOERSTER in netz.betriebe, Modifier.offset(y = -y))
        ort("Ackerbau", R.drawable.wirtschaftseinheit_feld, ACKERBAU in netz.betriebe, Modifier.offset(y = y))
        ort("Goldgrube", R.drawable.katalog_grube, weiter, Modifier.offset(x = x))
        if (!abgezogen) ort("Ritter", R.drawable.katalog_ritter, netz.ritterring, Modifier)
        if (netz.kutschen > 0) {
            val kutsche = rememberSpielIcon(R.drawable.katalog_kutsche, 32.dp)
            Image(kutsche, null, Modifier.offset(-x / 2, -9.dp - if (direkt) y / 2 else 0.dp).size(32.dp))
            if (weiter) Image(kutsche, null, Modifier.offset(x / 2, -9.dp).size(32.dp))
        }
    }
}

@Composable
internal fun Abfangbeispiel() {
    var eskorte by rememberSaveable { mutableStateOf(Eskorte.KEINE) }
    var kanten by rememberSaveable { mutableIntStateOf(2) }
    var ausgefuehrt by rememberSaveable(eskorte, kanten) { mutableStateOf(false) }
    val plan = remember(eskorte, kanten) { Ritteruebungen.abfangen(eskorte, kanten) }
    val farben = blattFarben
    Ritterbeispiel({
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ausgefuehrt && plan != null) {
                Image(rememberSpielIcon(R.drawable.katalog_ritter, 56.dp), null, Modifier.size(56.dp))
                Text("Pyromane abgefangen", style = MaterialTheme.typography.titleMedium)
            } else {
                Abfangweg(eskorte, kanten, plan?.ritter)
            }
            if (plan != null) {
                Spieltext("${plan.ritter} Ritter · ${plan.nahrung} Nahrung", style = MaterialTheme.typography.titleMedium)
            }
            val folge = when {
                plan == null -> "Kein Zugriff möglich"
                plan.krieg && ausgefuehrt -> "Krieg · ${plan.verluste} Ritter verloren"
                plan.krieg -> "Du würdest Krieg erklären"
                else -> "Der Frieden bleibt bestehen"
            }
            Text(folge, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.Bold,
                color = if (plan?.krieg == false) farben.text else farben.warnung)
        }
    }) {
        Text("Was kostet das Abfangen?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (wahl in Eskorte.entries) {
                FilterChip(eskorte == wahl, { eskorte = wahl }, { Text(wahl.titel) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in 0..3) {
                val weg = when (n) {
                    0 -> "Vor Ort"
                    1 -> "1 Kante"
                    else -> "$n Kanten"
                }
                FilterChip(kanten == n, { kanten = n }, { Text(weg) })
            }
        }
        Text(when {
            plan == null -> "Der Panzer schützt den Pyromanen. Bewache die bedrohten Gebäude mit deinen Rittern."
            ausgefuehrt && plan.krieg -> "Ein Ritter fällt im Kampf gegen die Wache. Der zweite fängt den Pyromanen ab."
            ausgefuehrt -> "Ein Ritter hat den Pyromanen abgefangen. Dein zweiter Ritter bleibt als Wache zurück."
            kanten == 0 -> "Deine Ritter stehen schon an der Zielecke. Der Zugriff kostet keine Nahrung."
            plan.krieg -> "Beide Ritter reiten von derselben Ecke los. Pro Kante verbrauchen sie zusammen 2 Nahrung."
            else -> "Ein Ritter reicht. Für jede Kante bis zur Zielecke braucht er eine Nahrung."
        }, minLines = 2, style = MaterialTheme.typography.bodyMedium)
        if (plan != null) {
            FilledTonalButton({ ausgefuehrt = !ausgefuehrt }) {
                Text(if (ausgefuehrt) "Zurück zum Plan" else "Abfangen üben")
            }
        }
    }
}

@Composable
private fun Abfangweg(eskorte: Eskorte, kanten: Int, ritter: Int?) {
    val farben = blattFarben
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val reiter = rememberSpielIcon(R.drawable.katalog_ritter, 36.dp)
        Row(Modifier.background(farben.auswahl, MaterialTheme.shapes.medium).padding(4.dp)) {
            repeat(ritter ?: 2) { Image(reiter, null, Modifier.size(36.dp)) }
        }
        if (kanten == 0) Spacer(Modifier.width(4.dp)) else {
            Canvas(Modifier.weight(1f).padding(horizontal = 8.dp).height(16.dp)) {
                val farbe = if (ritter == null) farben.warnung else farben.messing
                drawLine(farbe, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
                for (i in 0..kanten) drawCircle(farbe, 4.dp.toPx(), Offset(size.width * i / kanten, center.y))
            }
        }
        Row(Modifier.background(farben.warnung.copy(alpha = .12f), MaterialTheme.shapes.medium).padding(4.dp)) {
            Image(rememberSpielIcon(R.drawable.katalog_pyromane, 36.dp), null, Modifier.size(36.dp))
            when (eskorte) {
                Eskorte.KEINE -> Unit
                Eskorte.WACHE -> Image(reiter, null, Modifier.size(36.dp))
                Eskorte.PANZERWACHE -> Image(rememberSpielIcon(R.drawable.katalog_panzer, 36.dp), null, Modifier.size(36.dp))
            }
        }
    }
}
