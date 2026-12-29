package de.teutonstudio.zentralbank.netzwerk

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis

@Composable
internal fun InternetEinladung(freigabe: InternetFreigabe) {
    val context = LocalContext.current
    val status by freigabe.zustand.collectAsState()
    var offen by remember { mutableStateOf(false) }
    val code = status.einladung
    OutlinedButton(onClick = { offen = true }) {
        Text(if (code == null) "Eigenes Relay" else "Relay-Einladung anzeigen")
    }
    if (!offen) return
    var adresse by remember { mutableStateOf("") }
    var zugang by remember { mutableStateOf("") }
    var kopiert by remember { mutableStateOf(false) }
    SpielHinweis(
        onDismissRequest = { offen = false },
        title = { Text("Eigenes Relay verwenden") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (code == null) {
                    Text("Du brauchst einen erreichbaren Partie-Relay. Nur der Gastgeber braucht dessen Zugang.")
                    OutlinedTextField(adresse, { adresse = it.trim() }, singleLine = true,
                        label = { Text("Relay-Adresse (https://…)") })
                    OutlinedTextField(zugang, { zugang = it.trim() }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), label = { Text("Relay-Zugang") })
                } else {
                    Text("Teile die Einladung nur mit deinen Mitspielern. Sie fügen sie unter „Spiel beitreten“ ein. Lass das Spiel geöffnet.")
                    Text(code)
                    OutlinedButton(onClick = {
                        val ablage = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        ablage.setPrimaryClip(ClipData.newPlainText("Partie", code))
                        kopiert = true
                    }) { Text(if (kopiert) "Kopiert" else "Einladung kopieren") }
                    TextButton(onClick = { freigabe.beenden(); kopiert = false }) { Text("Relay-Freigabe beenden") }
                }
                status.meldung?.let { Text(it) }
            }
        },
        confirmButton = {
            if (code == null) Button(enabled = adresse.isNotBlank() && zugang.isNotBlank(),
                onClick = { freigabe.starten(adresse, zugang) }) { Text("Einladung erstellen") }
        },
        dismissButton = { TextButton(onClick = { offen = false }) { Text("Schließen") } },
    )
}
