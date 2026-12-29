package de.teutonstudio.zentralbank.netzwerk

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private fun serverAdresse(text: String): String {
    val url = URI(text.trim().trimEnd('/'))
    require(url.host != null && url.userInfo == null && url.path.isEmpty() && url.query == null &&
        url.fragment == null && (url.scheme == "https" || url.scheme == "http" && url.host == "127.0.0.1")) {
        "Bitte die HTTPS-Adresse des Partie-Relays angeben."
    }
    return url.toASCIIString()
}

private fun InputStream.begrenzt(limit: Int): ByteArray = use {
    val puffer = ByteArray(8192)
    val ausgabe = ByteArrayOutputStream()
    while (true) {
        val n = read(puffer)
        if (n < 0) break
        require(ausgabe.size() + n <= limit) { "Die Nachricht ist zu groß." }
        ausgabe.write(puffer, 0, n)
    }
    ausgabe.toByteArray()
}

private class RelayFehler(val status: Int) : IOException(when (status) {
    410 -> "Die Einladung ist abgelaufen. Bitte eine neue Einladung anfordern."
    403 -> "Der Relay-Zugang wurde abgelehnt."
    504 -> "Der Gastgeber antwortet nicht."
    else -> "Relay nicht verfügbar (HTTP $status)."
})

private fun senden(
    server: String, aktion: String, token: String, raum: String? = null,
    daten: ByteArray = byteArrayOf(), auftrag: String? = null,
): Pair<String?, ByteArray> {
    val http = URI("$server/relay/$aktion").toURL().openConnection() as HttpURLConnection
    try {
        http.instanceFollowRedirects = false
        http.connectTimeout = 8000
        http.readTimeout = if (aktion == "send") 45000 else 22000
        http.requestMethod = "POST"
        http.doOutput = true
        http.setFixedLengthStreamingMode(daten.size)
        http.setRequestProperty("Content-Type", "application/octet-stream")
        http.setRequestProperty("Authorization", "Bearer $token")
        raum?.let { http.setRequestProperty("X-Room", it) }
        auftrag?.let { http.setRequestProperty("X-Job", it) }
        http.outputStream.use { it.write(daten) }
        if (http.responseCode !in 200..299) throw RelayFehler(http.responseCode)
        return http.getHeaderField("X-Job") to http.inputStream.begrenzt(16 shl 20)
    } finally {
        http.disconnect()
    }
}

// Nur die Teilnehmer kennen den Schlüssel aus dem Einladungsfragment. Die Antwort ist an
// die zufällige Nonce der jeweiligen Anfrage gebunden, auch bei parallelen Abrufen.
private class Raum(val server: String, val id: String, val schluessel: ByteArray) {
    val einladung get() = "$server#partie=$id.${Base64.getUrlEncoder().withoutPadding().encodeToString(schluessel)}"
    val paket = PartiePaket(schluessel)
}

internal class PartiePaket(schluessel: ByteArray) {
    private val zufall = SecureRandom()
    private val key = SecretKeySpec(schluessel, "AES")

    fun verpacken(text: String, bezug: ByteArray = byteArrayOf()): ByteArray {
        val daten = ByteArrayOutputStream()
        GZIPOutputStream(daten).use { it.write(text.toByteArray()) }
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE, key, zufall)
        aes.updateAAD(bezug)
        return aes.iv + aes.doFinal(daten.toByteArray())
    }

    fun lesen(daten: ByteArray, limit: Int, bezug: ByteArray = byteArrayOf()): String {
        require(daten.size >= 28)
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, daten, 0, 12))
        aes.updateAAD(bezug)
        val klar = aes.doFinal(daten, 12, daten.size - 12)
        return GZIPInputStream(klar.inputStream()).begrenzt(limit).toString(Charsets.UTF_8)
    }
}

object InternetGast {
    fun anfragen(einladung: String, anfrage: NetzwerkAnfrage): NetzwerkAntwort {
        val server = serverAdresse(einladung.substringBefore('#'))
        val code = einladung.substringAfter("#partie=", "")
        require(code.matches(Regex("[a-f0-9-]{36}[.][A-Za-z0-9_-]{43}"))) { "Die Einladung ist unvollständig." }
        val id = UUID.fromString(code.substringBefore('.')).toString()
        val raum = Raum(server, id, Base64.getUrlDecoder().decode(code.substringAfter('.')))
        val daten = raum.paket.verpacken(Json.encodeToString(anfrage))
        val antwort = senden(server, "send", id, id, daten).second
        return Json.decodeFromString(raum.paket.lesen(antwort, 64 shl 20, daten.copyOf(12)))
    }
}

/** Ausgehende HTTPS-Verbindungen, auch wenn am Gastgeber kein eingehender Port erreichbar ist. */
class InternetFreigabe(private val bearbeiten: (NetzwerkAnfrage) -> NetzwerkAntwort) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val status = MutableStateFlow(Status())
    val zustand = status.asStateFlow()
    data class Status(val einladung: String? = null, val meldung: String? = null)
    private var lauf: Job? = null

    @Synchronized
    fun starten(adresse: String, zugang: String) {
        if (lauf?.isActive == true) return
        status.value = Status(meldung = "Verbinde mit Relay …")
        lauf = scope.launch {
            try {
                val server = serverAdresse(adresse)
                require(zugang.matches(Regex("[A-Za-z0-9_-]{24,128}"))) { "Bitte den Relay-Zugang prüfen." }
                val (id, host) = senden(server, "open", zugang).second.toString(Charsets.UTF_8).split(' ')
                val raum = Raum(server, id, ByteArray(32).also { SecureRandom().nextBytes(it) })
                coroutineScope {
                    try {
                        ensureActive()
                        status.value = Status(raum.einladung)
                        repeat(3) { launch { bedienen(raum, host) } }
                        awaitCancellation()
                    } finally {
                        // Eine Abmeldung weckt auch die noch wartenden Abfragen.
                        runCatching { senden(server, "close", host, id) }
                    }
                }
            } catch (e: Exception) {
                if (isActive) status.value = Status(meldung = e.message ?: "Relay nicht erreichbar.")
            }
        }
    }

    private suspend fun bedienen(raum: Raum, host: String) {
        while (currentCoroutineContext().isActive) {
            try {
                val (job, daten) = senden(raum.server, "poll", host, raum.id)
                currentCoroutineContext().ensureActive()
                status.value = Status(raum.einladung)
                if (job == null) continue
                val anfrage = runCatching {
                    Json.decodeFromString<NetzwerkAnfrage>(raum.paket.lesen(daten, 2 shl 20))
                }.getOrNull() ?: continue
                val antwort = bearbeiten(anfrage)
                val paket = raum.paket.verpacken(Json.encodeToString(antwort), daten.copyOf(12))
                senden(raum.server, "reply", host, raum.id, paket, job)
            } catch (e: IOException) {
                if (e is RelayFehler && e.status in listOf(403, 410)) throw e
                currentCoroutineContext().ensureActive()
                status.value = Status(raum.einladung, "Verbindung zum Relay wird erneuert …")
                delay(2000)
            }
        }
    }

    @Synchronized
    fun beenden(): Job? {
        val bisher = lauf
        bisher?.cancel()
        lauf = null
        status.value = Status()
        return bisher
    }

    override fun close() {
        beenden()
        scope.cancel()
    }
}
