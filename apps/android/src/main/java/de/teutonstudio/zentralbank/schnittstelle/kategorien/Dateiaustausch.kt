package de.teutonstudio.zentralbank.schnittstelle.kategorien

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import de.teutonstudio.zentralbank.schnittstelle.theme.SpielHinweis
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException

/** Android-Dokumentauswahl ohne Zugriff auf andere Dateien des Geräts. */
@Composable
internal fun <T> Dateiaustausch(
    typ: String,
    exportId: String?,
    dateiname: String,
    aktiv: Boolean,
    exportHinweis: String?,
    importieren: suspend (InputStream) -> T,
    exportieren: suspend (String, OutputStream) -> Unit,
    nachImport: (T) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zielId by rememberSaveable { mutableStateOf<String?>(null) }
    var warnen by rememberSaveable { mutableStateOf(false) }
    var vorgang by remember { mutableStateOf<String?>(null) }
    var fehler by remember { mutableStateOf<String?>(null) }

    fun ausfuehren(name: String, aktion: suspend () -> Unit) {
        vorgang = name
        scope.launch {
            try {
                aktion()
                Toast.makeText(context, "$name erfolgreich.", Toast.LENGTH_SHORT).show()
            } catch (abbruch: CancellationException) {
                throw abbruch
            } catch (e: Exception) {
                fehler = when (e) {
                    is SerializationException -> "Die Datei enthält keinen gültigen $typ."
                    is IllegalArgumentException -> e.message?.take(180) ?: "Ungültige Datei."
                    else -> "Die Datei konnte nicht gelesen oder geschrieben werden."
                }
            } finally {
                vorgang = null
            }
        }
    }

    val oeffnen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) ausfuehren("Import") {
            val ergebnis = withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openInputStream(uri)) { "Datei nicht lesbar." }
                    .use { importieren(BegrenzteEingabe(it)) }
            }
            nachImport(ergebnis)
        }
    }
    val speichern = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val id = zielId
        zielId = null
        if (uri != null && id != null) ausfuehren("Export") {
            withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "Datei nicht beschreibbar." }
                    .use { exportieren(id, it) }
            }
        }
    }
    fun speichernUnter() {
        zielId = exportId
        speichern.launch(dateiname)
    }

    TextButton(enabled = aktiv, onClick = {
        oeffnen.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
    }) { Text("Importieren") }
    TextButton(enabled = aktiv && exportId != null, onClick = {
        if (exportHinweis == null) speichernUnter() else warnen = true
    }) { Text("Exportieren") }

    if (warnen) SpielHinweis(
        onDismissRequest = { warnen = false },
        title = { Text("$typ exportieren?") },
        text = { Text(exportHinweis.orEmpty()) },
        confirmButton = {
            TextButton(enabled = exportId != null, onClick = { warnen = false; speichernUnter() }) { Text("Speichern unter …") }
        },
        dismissButton = { TextButton(onClick = { warnen = false }) { Text("Abbrechen") } },
    )
    vorgang?.let {
        SpielHinweis(onDismissRequest = {}, title = { Text("$it läuft …") },
            text = { CircularProgressIndicator() }, confirmButton = {})
    }
    fehler?.let {
        SpielHinweis(onDismissRequest = { fehler = null }, title = { Text("Dateifehler") },
            text = { Text(it) }, confirmButton = { TextButton(onClick = { fehler = null }) { Text("OK") } })
    }
}

/** Auch für Cloud-Dokumente ohne Größenangabe gilt die Grenze beim Lesen. */
internal class BegrenzteEingabe(quelle: InputStream) : FilterInputStream(quelle) {
    private var rest = 32 * 1024 * 1024
    private fun zaehle(n: Int) {
        rest -= n
        require(rest >= 0) { "Die Datei ist größer als 32 MiB." }
    }
    override fun read(): Int = super.read().also { if (it >= 0) zaehle(1) }
    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, minOf(len, rest + 1)).also { if (it > 0) zaehle(it) }
}
