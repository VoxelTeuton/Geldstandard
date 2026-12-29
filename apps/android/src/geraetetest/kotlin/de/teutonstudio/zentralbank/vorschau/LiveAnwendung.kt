package de.teutonstudio.zentralbank.vorschau

import android.app.Application
import android.os.FileObserver
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.schnittstelle.theme.Spielvorschau
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json

/** Nur in der mk3test-APK. Die App beobachtet eine private Datei für die Dauer des Prozesses. */
internal class LiveAnwendung : Application(), Spielvorschau {
    private var layout by mutableStateOf(VorschauLayout())
    private lateinit var beobachter: FileObserver

    override fun onCreate() {
        super.onCreate()
        val datei = noBackupFilesDir.resolve("ui-vorschau.json")
        val status = cacheDir.resolve("ui-vorschau.status")
        val neuLaden = Channel<Unit>(Channel.CONFLATED)
        beobachter = object : FileObserver(noBackupFilesDir, MOVED_TO or CLOSE_WRITE or DELETE) {
            override fun onEvent(event: Int, path: String?) {
                if (path == datei.name) neuLaden.trySend(Unit)
            }
        }
        beobachter.startWatching()
        neuLaden.trySend(Unit)
        CoroutineScope(Dispatchers.IO).launch {
            for (signal in neuLaden) {
                val ergebnis = runCatching {
                    if (!datei.exists()) VorschauLayout() else {
                        require(datei.length() <= 32768)
                        Json.decodeFromString<VorschauLayout>(datei.readText())
                    }
                }
                ergebnis.onSuccess { layout = it }
                    .onFailure { Log.w("Spielvorschau", "Letzte gültige Vorschau bleibt bestehen.", it) }
                runCatching { status.writeText(if (ergebnis.isSuccess) "OK" else "Fehler") }
                    .onFailure { Log.w("Spielvorschau", "Keine Rückmeldung möglich.", it) }
            }
        }
    }

    override fun taste(titel: String) = layout.stile[titel]
    override val bestandsleiste get() = layout.bestandsleiste
    override val rohstoffe get() = layout.rohstoffe
    override val spielinfoSichtbar get() = layout.spielinfo
    override val geldSichtbar get() = layout.geld

    @Composable
    override fun Anzeigen(bereich: String, modifier: Modifier, werte: () -> Map<String, String>) {
        val anzeigen = layout.anzeigen.filter { it.bereich == bereich }
        if (anzeigen.isEmpty()) return
        val daten = werte()
        Box(modifier.padding(12.dp)) {
            for (a in anzeigen) {
                val block = Modifier.align(a.ausrichtung).offset(a.x.dp, a.y.dp)
                Spieltext(
                    a.inhalt(daten),
                    (a.breite?.let { block.width(it.dp) } ?: block)
                        .background(a.hintergrund, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    color = a.schriftfarbe,
                    style = LocalTextStyle.current.copy(fontSize = a.schrift.sp, lineHeight = (a.schrift * 1.25f).sp),
                )
            }
        }
    }
}
