package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.BuildConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.*

/** Nur während das Spielbrett sichtbar ist. Push und manueller Abruf
 * bleiben bei einem unterbrochenen oder fehlenden WebSocket verfügbar. */
internal object ZeitDirekt {
    private val http by lazy {
        OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
    }

    suspend fun zuhoeren(
        empfang: DirektEmpfang,
        adresse: String = BuildConfig.ZEITSPIEL_WORKER,
        client: OkHttpClient = http,
        bereit: () -> Unit = {},
        handel: ZeitHandel? = null,
        beiBuchung: () -> Unit = {},
        aktualisieren: () -> Unit,
    ) {
        require(adresse.startsWith("https://"))
        val anfrage = Request.Builder().url("$adresse/v1/games/${empfang.id}/live")
            .header("Authorization", "Bearer ${empfang.geraet}").build()
        var pause = 1500L
        while (currentCoroutineContext().isActive) {
            val ende = CompletableDeferred<Unit>()
            val socket = client.newWebSocket(anfrage, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    synchronized(ende) {
                        if (ende.isCompleted) return
                        handel?.verbinden { webSocket.send(it) }
                    }
                    bereit()
                    // Auch den Zeitraum zwischen letztem HTTP-Abruf und Verbindungsaufbau abdecken.
                    aktualisieren()
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.startsWith("H1:")) {
                        if (!ende.isCompleted && runCatching { handel?.empfangen(text) }.getOrNull() == true) beiBuchung()
                    } else if (text == "fertig") aktualisieren()
                    else runCatching { empfang.annehmen(text) }.getOrNull()?.let { webSocket.send(it) }
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                    ende.complete(Unit)
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    ende.complete(Unit)
                }
            })
            try {
                ende.await()
            } finally {
                synchronized(ende) {
                    ende.complete(Unit)
                    handel?.trennen()
                }
                socket.cancel()
            }
            delay(pause)
            pause = minOf(pause * 2, 60_000L)
        }
    }
}
