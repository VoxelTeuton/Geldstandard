package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.teutonstudio.zentralbank.fachlogik.modell.*
import java.util.UUID

internal fun neueEditorKarte(netz: Kugelnetz?, name: String = "Neue Karte") = KartenVorlage(
    id = "entwurf-" + UUID.randomUUID(),
    name = if (netz == null) name else "Wasserkugel · ${netz.radius}",
    hexagon = if (netz == null) KartenHexagon() else KartenHexagon(radius = netz.seite, kugel = true),
)

@Composable
internal fun KartenNeuanlage(name: String, abbrechen: () -> Unit, anlegen: (KartenVorlage) -> Unit) {
    AlertDialog(
        onDismissRequest = abbrechen,
        title = { Text("Neue Spielkarte") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Button({ anlegen(neueEditorKarte(null, name)) }, Modifier.fillMaxWidth()) { Text("Flache Karte") }
                Text("Leere Wasserkugel", style = MaterialTheme.typography.titleMedium)
                Text("Planetenradius wählen und die erste Insel zeichnen.")
                Kugelnetz.entries.forEach { netz ->
                    OutlinedButton({ anlegen(neueEditorKarte(netz)) }, Modifier.fillMaxWidth()) {
                        Text("Radius ${netz.radius} · ${netz.anzahl} Felder")
                    }
                }
            }
        },
        confirmButton = { TextButton(abbrechen) { Text("Zurück") } },
    )
}
