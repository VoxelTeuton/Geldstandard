package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.protokoll.FehlerAntwortDto
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Nur die öffentliche Kennung geht an die Vermittlung. Den Code tauschen die Spieler privat aus. */
class DirektCode private constructor(val text: String) {
    private fun ableiten(zweck: String) = MessageDigest.getInstance("SHA-256")
        .digest("geldstandard-1/$zweck/$text".toByteArray())

    val kennung = "gs1-" + ableiten("peer").take(16).joinToString("") { "%02x".format(it) }
    internal val paket = PartiePaket(ableiten("paket"))

    companion object {
        private const val ZEICHEN = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val zufall = SecureRandom()

        fun erstellen() = DirektCode(List(5) {
            (1..4).map { ZEICHEN[zufall.nextInt(ZEICHEN.length)] }.joinToString("")
        }.joinToString("-"))

        fun lesen(code: String): DirektCode? {
            val text = code.uppercase().filterNot { it.isWhitespace() || it == '-' }
            if (text.length != 20 || text.any { it !in ZEICHEN }) return null
            return DirektCode(text.chunked(4).joinToString("-"))
        }
    }
}

/**
 * Eine geordnete WebRTC-Verbindung zu einem Gegenüber. Die Übertragung ist in kleine
 * Teile zerlegt, damit auch Karten und Beobachtungen die Kanalgrenze einhalten.
 * empfangen läuft sequenziell, anfragen darf parallel auf IO-Threads warten.
 */
class DirektKanal(
    code: DirektCode,
    private val senden: (String) -> Unit,
    private val host: ((NetzwerkAnfrage) -> NetzwerkAntwort)? = null,
    private val bestaetigt: () -> Unit = {},
) : AutoCloseable {
    private val paket = code.paket
    private val offen = ConcurrentHashMap<String, CompletableFuture<NetzwerkAntwort>>()
    private val puffer = StringBuilder()
    private val ausgabe = Any()
    @Volatile private var beendet = false
    private var probeGesendet = false
    private var geprueft = false

    private fun kennung(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes.copyOf(12))

    private fun schreiben(bytes: ByteArray) = synchronized(ausgabe) {
        check(!beendet) { "Die Direktverbindung wurde beendet." }
        val text = Base64.getEncoder().encodeToString(bytes)
        require(text.length <= if (host == null) MAX_ANFRAGE else MAX_ANTWORT) { "Spielnachricht zu groß." }
        for (start in text.indices step TEIL) {
            val ende = minOf(text.length, start + TEIL)
            senden((if (ende == text.length) "." else "+") + text.substring(start, ende))
        }
    }

    fun anfragen(anfrage: NetzwerkAnfrage, sekunden: Long = 45): NetzwerkAntwort {
        check(host == null)
        val daten = paket.verpacken(Json.encodeToString(anfrage))
        val id = kennung(daten)
        val antwort = CompletableFuture<NetzwerkAntwort>()
        offen[id] = antwort
        try {
            schreiben(daten)
            return antwort.get(sekunden, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            throw IOException("Der Gastgeber antwortet nicht. Bitte die Verbindung erneut testen.")
        } finally {
            offen.remove(id)
        }
    }

    fun empfangen(teil: String) {
        require(!beendet && teil.length in 2..TEIL + 1 && teil.first() in "+.")
        require(puffer.length + teil.length - 1 <= if (host == null) MAX_ANTWORT else MAX_ANFRAGE)
        puffer.append(teil, 1, teil.length)
        if (teil.first() == '+') return
        val daten = Base64.getDecoder().decode(puffer.toString())
        puffer.setLength(0)
        require(daten.size >= 28)
        val bezug = daten.copyOf(12)
        if (host == null) {
            val antwort = offen[kennung(daten)] ?: return
            val text = paket.lesen(daten.copyOfRange(12, daten.size), 64 shl 20, bezug)
            antwort.complete(Json.decodeFromString<NetzwerkAntwort>(text))
        } else {
            val anfrage = Json.decodeFromString<NetzwerkAnfrage>(paket.lesen(daten, 2 shl 20))
            val antwort = when (anfrage.methode) {
                "PROBE" -> {
                    require(anfrage.inhalt.length == 32768)
                    probeGesendet = true
                    NetzwerkAntwort(200, anfrage.inhalt)
                }
                "BESTAETIGT" -> {
                    require(probeGesendet)
                    probeGesendet = false
                    geprueft = true
                    bestaetigt()
                    NetzwerkAntwort(200, "ok")
                }
                else -> if (geprueft) host(anfrage) else nurTest()
            }
            schreiben(bezug + paket.verpacken(Json.encodeToString(antwort), bezug))
        }
    }

    /** Testet den gleichen Datenweg wie eine Partie, einschließlich Fragmentierung und Rückweg. */
    fun testen(): Long {
        val probe = Base64.getEncoder().encodeToString(ByteArray(24576).also { SecureRandom().nextBytes(it) })
        val start = System.nanoTime()
        val antwort = anfragen(NetzwerkAnfrage("PROBE", "/", inhalt = probe), 12)
        check(antwort.status == 200 && antwort.inhalt == probe) { "Die Testdaten sind unvollständig." }
        val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
        check(anfragen(NetzwerkAnfrage("BESTAETIGT", "/"), 8).status == 200)
        return ms
    }

    override fun close() {
        beendet = true
        offen.values.forEach { it.completeExceptionally(IOException("Direktverbindung getrennt.")) }
    }

    companion object {
        private const val TEIL = 12288
        private const val MAX_ANFRAGE = 3 shl 20
        private const val MAX_ANTWORT = 24 shl 20

        fun nurTest() = NetzwerkAntwort(409, Json.encodeToString(FehlerAntwortDto(
            code = "NUR_TEST", meldung = "Der Gastgeber muss die Partie noch für diesen Code freigeben.",
        )))
    }
}
