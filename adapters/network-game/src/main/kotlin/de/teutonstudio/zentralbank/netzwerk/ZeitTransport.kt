package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.SpielstandDatei
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HttpsURLConnection
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

internal val zeitJson = Json { encodeDefaults = true; classDiscriminator = "art" }
internal val zeitId = Regex("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")
private val zufall = SecureRandom()
internal fun ByteArray.kodiert() = Base64.getUrlEncoder().withoutPadding().encodeToString(this)
internal fun String.bytes() = Base64.getUrlDecoder().decode(this)
internal fun zeitGeheimnis() = ByteArray(32).also(zufall::nextBytes).kodiert()
internal fun String.zeitHash() = MessageDigest.getInstance("SHA-256").digest(toByteArray()).kodiert()

private fun InputStream.begrenzt(maximum: Int): ByteArray = use {
    val ausgabe = ByteArrayOutputStream()
    val puffer = ByteArray(8192)
    while (true) {
        val n = read(puffer)
        if (n < 0) break
        require(ausgabe.size() + n <= maximum) { "Die Partie ist zu groß." }
        ausgabe.write(puffer, 0, n)
    }
    ausgabe.toByteArray()
}

// Versionsnummer, Partie, Übergabe und Empfänger gehören zum authentifizierten Paket.
// Die Einladung bleibt außerhalb der URL. Der Worker erhält nie den Spielschlüssel.
internal class ZeitPaket(private val id: String, geheimnis: String) {
    private val key = SecretKeySpec(geheimnis.bytes(), "AES")

    private fun cipher(modus: Int, iv: ByteArray, revision: Long, platz: Int, format: String = "GS1") =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(modus, key, GCMParameterSpec(128, iv))
            updateAAD("$format/$id/$revision/$platz".toByteArray())
        }

    fun handel(text: String, rev: Long, von: Int, an: Int): String {
        val iv = ByteArray(12).also(zufall::nextBytes)
        val daten = cipher(Cipher.ENCRYPT_MODE, iv, rev, an, "GS2-Handel/$von").doFinal(text.toByteArray())
        return (iv + daten).kodiert()
    }

    fun handelLesen(blob: String, rev: Long, von: Int, an: Int): String {
        require(blob.length in 40..65536)
        val daten = blob.bytes()
        return cipher(Cipher.DECRYPT_MODE, daten.copyOf(12), rev, an, "GS2-Handel/$von")
            .doFinal(daten, 12, daten.size-12).decodeToString()
    }

    fun befehle(liste: List<ZeitBefehl>, rev: Long, platz: Int): String {
        val text = zeitJson.encodeToString(liste).toByteArray()
        require(text.size <= MAX_BEFEHLE)
        val komprimiert = ByteArrayOutputStream()
        GZIPOutputStream(komprimiert).use { it.write(text) }
        val iv = ByteArray(12).also(zufall::nextBytes)
        val daten = cipher(Cipher.ENCRYPT_MODE, iv, rev, platz, "GS2").doFinal(komprimiert.toByteArray())
        return (iv + daten).kodiert().also { require(it.length <= 1_800_000) }
    }

    fun befehle(zug: Zugnachweis): List<ZeitBefehl> {
        require(!zug.snapshot && zug.blob.length in 40..1_800_000)
        val daten = zug.blob.bytes()
        val klar = cipher(Cipher.DECRYPT_MODE, daten.copyOf(12), zug.rev, zug.turn, "GS2")
            .doFinal(daten, 12, daten.size-12)
        val text = GZIPInputStream(klar.inputStream()).begrenzt(MAX_BEFEHLE)
        return zeitJson.decodeFromString(text.decodeToString())
    }

    fun schreiben(spiel: GespeichertesSpiel, revision: Long, platz: Int): String {
        val ausgabe = ByteArrayOutputStream()
        GZIPOutputStream(ausgabe).use { stream ->
            // Kein Paket absenden, das der Empfänger wegen der Entpackgrenze ablehnen müsste.
            val begrenzt = object : OutputStream() {
                var groesse = 0L
                override fun write(b: Int) = write(byteArrayOf(b.toByte()),0,1)
                override fun write(b: ByteArray, off: Int, len: Int) {
                    groesse += len
                    require(groesse <= MAX_JSON) { "Die Partie überschreitet die Entpackgrenze." }
                    stream.write(b,off,len)
                }
            }
            // Private Fenster und lokale Entwürfe verbleiben auf dem jeweiligen Gerät.
            SpielstandDatei.schreiben(spiel.copy(arbeitsbereiche = spiel.arbeitsbereiche
                .filterKeys { it == BOT }), begrenzt)
        }
        val iv = ByteArray(12).also(zufall::nextBytes)
        val daten = iv + cipher(Cipher.ENCRYPT_MODE, iv, revision, platz).doFinal(ausgabe.toByteArray())
        require(daten.size <= 1_350_000) { "Der komprimierte Spielstand ist zu groß für die Übergabe." }
        return daten.kodiert()
    }

    fun lesen(blob: String, revision: Long, platz: Int): GespeichertesSpiel {
        require(blob.length in 40..1_800_000)
        val daten = blob.bytes()
        val klar = cipher(Cipher.DECRYPT_MODE, daten.copyOf(12), revision, platz)
            .doFinal(daten, 12, daten.size - 12)
        val json = GZIPInputStream(klar.inputStream()).begrenzt(MAX_JSON)
        return SpielstandDatei.lesen(json.inputStream()).also {
            require(it.arbeitsbereiche.keys.all { name -> name == BOT })
            require(it.startzustand.spieler.none { s -> s.passwortHash.isNotBlank() })
        }
    }

    companion object {
        const val BOT = "__bot_laufzeit_v1"
        private const val MAX_BEFEHLE = 8 shl 20
        private const val MAX_JSON = 64 shl 20
    }
}

fun interface ZeitTransport {
    fun senden(id: String, aktion: String, geraet: String, daten: JsonObject): JsonObject
}

class ZeitAblehnung(text: String) : IOException(text)

class ZeitHttp(adresse: String) : ZeitTransport {
    private val basis = URI(adresse.trim().trimEnd('/')).also {
        require(it.scheme == "https" && it.host != null && it.userInfo == null &&
            it.path.isEmpty() && it.query == null && it.fragment == null) { "Ungültige Worker-Adresse." }
    }

    override fun senden(id: String, aktion: String, geraet: String, daten: JsonObject): JsonObject {
        require(zeitId.matches(id) && aktion.matches(Regex("[a-z]+")))
        val http = basis.resolve("/v1/games/$id/$aktion").toURL().openConnection() as HttpsURLConnection
        try {
            val text = daten.toString().toByteArray()
            http.apply {
                requestMethod = "POST"
                instanceFollowRedirects = false
                useCaches = false
                readTimeout = 30_000
                connectTimeout = 10_000
                doOutput = true
                setFixedLengthStreamingMode(text.size)
                setRequestProperty("Content-Type","application/json")
                setRequestProperty("Authorization","Bearer $geraet")
                outputStream.use { it.write(text) }
            }
            val status = http.responseCode
            if (status in 400..499) throw ZeitAblehnung(when (status) {
                404 -> if (aktion == "lokal" || aktion == "beitritt") "Der Spielservice benötigt das Update für lokale Zeitpartien (GS2)."
                    else "Partie nicht gefunden."
                403 -> "Partie nicht gefunden oder dieser Platz ist bereits vergeben."
                409 -> "Der Stand hat sich geändert. Bitte erneut öffnen."
                413 -> "Der Spielstand ist zu groß."
                429 -> "Zu viele neue Partien. Bitte später erneut versuchen."
                else -> "Spielservice nicht verfügbar (HTTP $status)."
            })
            if (status !in 200..299) throw IOException("Spielservice nicht verfügbar (HTTP $status).")
            return zeitJson.parseToJsonElement(http.inputStream.begrenzt(2_000_000).decodeToString()).jsonObject
        } catch (e: java.net.UnknownHostException) {
            throw IOException("Spielservice nicht erreichbar. Bitte die Verbindung prüfen.", e)
        } finally { http.disconnect() }
    }
}
