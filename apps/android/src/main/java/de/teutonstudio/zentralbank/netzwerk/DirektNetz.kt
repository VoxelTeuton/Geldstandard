package de.teutonstudio.zentralbank.netzwerk

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.webkit.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class DirektStatus(
    val code: DirektCode? = null,
    val gastgeber: Boolean = false,
    val bereit: Boolean = false,
    val freigegeben: Boolean = false,
    val gaeste: Int = 0,
    val messzeit: Long? = null,
    val fehler: String? = null,
)

internal val DirektNetz = DirektVerbindung()

/** Der Test überlebt den Wechsel vom Hauptmenü zur Lobby. Nur der explizit gewählte
 * Host darf Spielanfragen erhalten. Die WebView und ihre Ports laufen auf dem UI-Thread. */
internal class DirektVerbindung {
    private val status = MutableStateFlow(DirektStatus())
    val zustand = status.asStateFlow()
    @Volatile private var lauf: Lauf? = null

    fun starten(context: Context, gastCode: DirektCode? = null, host: WlanSpielHost? = null) {
        beenden()
        val code = gastCode ?: DirektCode.erstellen()
        status.value = DirektStatus(code, gastCode == null, freigegeben = host != null)
        val neu = Lauf(code, gastCode == null, host)
        lauf = neu
        runCatching { neu.starten(context.applicationContext) }.onFailure {
            fehler("WebRTC konnte nicht starten. Bitte Android System WebView aktualisieren.")
        }
    }

    fun freigeben(host: WlanSpielHost) {
        val aktiv = lauf ?: return
        if (!aktiv.gastgeber || aktiv.host != null) return
        aktiv.host = host
        status.value = status.value.copy(freigegeben = true)
    }

    fun hostBeendet(host: WlanSpielHost) {
        val aktiv = lauf ?: return
        if (aktiv.host === host) aktiv.scope.launch {
            if (lauf === aktiv) beenden()
        }
    }

    fun beenden() {
        val alt = lauf
        lauf = null
        alt?.schliessen()
        status.value = DirektStatus()
    }

    private fun fehler(text: String) {
        beenden()
        status.value = DirektStatus(fehler = text)
    }

    fun anfragen(ziel: String, anfrage: NetzwerkAnfrage): NetzwerkAntwort {
        val aktiv = lauf
        val kanal = aktiv?.gastKanal
        check(aktiv != null && kanal != null && ziel == "direkt:" + aktiv.code.kennung) {
            "Direktverbindung getrennt. Bitte unter „Spiel beitreten“ erneut verbinden."
        }
        aktiv.letzteNutzung = SystemClock.elapsedRealtime()
        return kanal.anfragen(anfrage)
    }

    private inner class Lauf(val code: DirektCode, val gastgeber: Boolean, @Volatile var host: WlanSpielHost?) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        @Volatile var gastKanal: DirektKanal? = null
        @Volatile var letzteNutzung = SystemClock.elapsedRealtime()
        private var web: WebView? = null
        private var port: WebMessagePort? = null
        private val kanaele = mutableMapOf<String, Verbindung>()
        private val bestaetigt = mutableSetOf<String>()

        @SuppressLint("SetJavaScriptEnabled")
        fun starten(context: Context) {
            val ansicht = WebView(context)
            web = ansicht
            ansicht.settings.apply {
                javaScriptEnabled = true
                allowFileAccess = false
                allowContentAccess = false
            }
            val ursprung = "https://appassets.androidplatform.net"
            ansicht.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    if (lauf === this@Lauf) fehler("Android hat die Direktverbindung beendet. Bitte erneut testen.")
                    return true
                }
                override fun onPageFinished(view: WebView, url: String) {
                    if (lauf !== this@Lauf || port != null || url != "$ursprung/") return
                    val (hier, dort) = view.createWebMessageChannel()
                    port = hier
                    hier.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                        override fun onMessage(port: WebMessagePort, message: WebMessage) {
                            if (lauf === this@Lauf) message.data?.let(::empfangen)
                        }
                    })
                    val id = code.kennung
                    val start = if (gastgeber) "host|$id|$id" else "gast|$id|g-${UUID.randomUUID()}"
                    view.postWebMessage(WebMessage(start, arrayOf(dort)), Uri.parse(ursprung))
                }
            }
            fun skript(name: String) = context.assets.open("direkt/$name").bufferedReader().use { it.readText() }
            val html = """<!doctype html>
                <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; connect-src wss://0.peerjs.com">
                <script>${skript("peerjs.min.js")}
                </script><script>${skript("direkt.js")}</script>"""
            ansicht.loadDataWithBaseURL("$ursprung/", html, "text/html", "UTF-8", null)
            scope.launch {
                delay(35_000)
                if (!status.value.bereit && kanaele.isEmpty()) fehler("PeerJS nicht erreichbar. Internetverbindung prüfen.")
                else if (!gastgeber && gastKanal == null) fehler(KEIN_WEG)
                while (isActive && host == null) {
                    delay(30_000)
                    if (host == null && SystemClock.elapsedRealtime() - letzteNutzung >= 600_000) {
                        fehler("Der ungenutzte Test ist abgelaufen. Bitte erneut verbinden.")
                    }
                }
            }
        }

        private fun empfangen(text: String) {
            val teile = text.split('|', limit = 3)
            if (teile.size != 3) return
            val (art, id, wert) = teile
            val alt = status.value
            when (art) {
                "bereit" -> status.value = alt.copy(bereit = true)
                "getrennt" -> status.value = alt.copy(bereit = false)
                "offen" -> if (id !in kanaele) {
                    val verbindung = Verbindung(id)
                    kanaele[id] = verbindung
                    verbindung.starten()
                }
                "daten" -> if (kanaele[id]?.eingang?.trySend(wert)?.isFailure == true) trennen(id)
                "ende" -> trennen(id)
                "fehler" -> when {
                    wert == "peer-unavailable" && !gastgeber -> fehler("Code nicht gefunden. Prüfe den Code und ob der Gastgeber noch online ist.")
                    wert == "browser-incompatible" -> fehler("WebRTC fehlt. Bitte Android System WebView aktualisieren.")
                    wert == "unavailable-id" && kanaele.isEmpty() -> fehler("Kennung bereits in Gebrauch. Bitte erneut versuchen.")
                    !alt.bereit && kanaele.isEmpty() && wert != "network" -> fehler("Verbindungsdienst nicht erreichbar. Bitte erneut versuchen.")
                }
            }
        }

        private fun trennen(id: String) {
            val kanal = kanaele.remove(id)
            kanal?.schliessen()
            if (gastgeber) {
                bestaetigt.remove(id)
                status.value = status.value.copy(gaeste = bestaetigt.size)
            } else fehler(if (gastKanal == null) KEIN_WEG else "Verbindung zum Gastgeber getrennt. Bitte erneut testen.")
        }

        fun schliessen() {
            scope.cancel()
            kanaele.values.forEach { it.schliessen() }
            kanaele.clear()
            gastKanal = null
            runCatching { port?.close() }
            web?.destroy()
            web = null
            port = null
        }

        private inner class Verbindung(val id: String) {
            val eingang = Channel<String>(2048)
            private fun senden(teil: String) {
                scope.launch {
                    if (kanaele[id] === this@Verbindung) port?.postMessage(WebMessage("$id|$teil"))
                }
            }
            val kanal = DirektKanal(code, ::senden,
                host = if (gastgeber) ({ anfrage -> host?.direktBearbeiten(anfrage) ?: DirektKanal.nurTest() }) else null,
                bestaetigt = {
                    scope.launch {
                        if (id in kanaele) {
                            letzteNutzung = SystemClock.elapsedRealtime()
                            bestaetigt.add(id)
                            status.value = status.value.copy(gaeste = bestaetigt.size)
                        }
                    }
                },
            )

            fun starten() {
                scope.launch(Dispatchers.IO) {
                    try {
                        for (teil in eingang) kanal.empfangen(teil)
                    } catch (_: Exception) {
                        scope.launch { trennen(id) }
                    }
                }
                if (gastgeber) {
                    scope.launch {
                        delay(25_000)
                        if (id in kanaele && id !in bestaetigt) trennen(id)
                    }
                } else scope.launch {
                    val zeit = runCatching { withContext(Dispatchers.IO) { kanal.testen() } }.getOrNull()
                    if (lauf !== this@Lauf) return@launch
                    if (zeit == null) fehler(KEIN_WEG)
                    else {
                        letzteNutzung = SystemClock.elapsedRealtime()
                        gastKanal = kanal
                        status.value = status.value.copy(messzeit = zeit)
                    }
                }
            }
            fun schliessen() {
                eingang.cancel()
                kanal.close()
                if (lauf === this@Lauf) port?.postMessage(WebMessage("$id|"))
            }
        }
    }

    private companion object {
        const val KEIN_WEG = "Kein Datenaustausch möglich. Lasst beide das Spiel offen und probiert ein anderes WLAN oder mobile Daten. Manche Netze blockieren Direktverbindungen."
    }
}
