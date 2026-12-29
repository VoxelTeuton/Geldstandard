package de.teutonstudio.zentralbank.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Separater, nur lokal gebundener Dienst hinter dem HTTPS-Proxy. Keine Spiel- oder Verwaltungs-API. */
class PartieRelay(port: Int, private val zugang: String) : AutoCloseable {
    private class Auftrag(val daten: ByteArray) {
        val id = UUID.randomUUID().toString()
        val antwort = CompletableFuture<ByteArray>()
    }

    private class Raum(val host: String) {
        val schlange = ArrayBlockingQueue<Auftrag>(24)
        val offen = ConcurrentHashMap<String, Auftrag>()
        @Volatile var kontakt = System.nanoTime()
        fun beenden() {
            offen.values.forEach { it.antwort.cancel(false) }
            schlange.clear()
            // Leere Pakete sind für Gäste unzulässig und beenden wartende Polls.
            repeat(3) { schlange.offer(Auftrag(byteArrayOf())) }
        }
    }

    private val raeume = ConcurrentHashMap<String, Raum>()
    // Reserviert auch unter Last Threads für Weiterleitung und Antworten.
    private val gastPlaetze = java.util.concurrent.Semaphore(32)
    private val pool = Executors.newFixedThreadPool(64)
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", port), 32).apply {
        executor = pool
        createContext("/relay/") { anfrage ->
            anfrage.use {
                try {
                    vermitteln(it)
                } catch (_: TimeoutException) {
                    it.senden(504)
                } catch (_: java.util.concurrent.CancellationException) {
                    it.senden(410)
                } catch (_: IllegalArgumentException) {
                    it.senden(400)
                }
            }
        }
    }

    val port: Int get() = server.address.port
    fun starten() = server.start()
    override fun close() {
        server.stop(0)
        pool.shutdownNow()
        raeume.values.forEach { it.beenden() }
    }

    private fun vermitteln(http: HttpExchange) {
        if (http.requestMethod != "POST") return http.senden(405)
        val aktion = http.requestURI.path.removePrefix("/relay/")
        val token = http.requestHeaders.getFirst("Authorization") ?: return http.senden(401)
        val jetzt = System.nanoTime()
        for ((id, raum) in raeume) {
            if (jetzt - raum.kontakt > TimeUnit.SECONDS.toNanos(90) && raeume.remove(id, raum)) raum.beenden()
        }
        if (aktion == "open") {
            if (token != "Bearer $zugang") return http.senden(403)
            if (raeume.size >= 8) return http.senden(503)
            val id = UUID.randomUUID().toString()
            val host = UUID.randomUUID().toString()
            raeume[id] = Raum(host)
            return http.senden(201, "$id $host".toByteArray())
        }
        val id = http.requestHeaders.getFirst("X-Room") ?: return http.senden(400)
        val raum = raeume[id] ?: return http.senden(410)
        if (aktion == "send") {
            if (token != "Bearer $id") return http.senden(403)
            if (!gastPlaetze.tryAcquire()) return http.senden(503)
            try {
                val auftrag = Auftrag(http.lesen(2 shl 20))
                raum.offen[auftrag.id] = auftrag
                try {
                    if (!raum.schlange.offer(auftrag)) return http.senden(503)
                    http.senden(200, auftrag.antwort.get(40, TimeUnit.SECONDS))
                } finally {
                    raum.schlange.remove(auftrag)
                    raum.offen.remove(auftrag.id)
                }
            } finally {
                gastPlaetze.release()
            }
            return
        }
        if (token != "Bearer ${raum.host}") return http.senden(403)
        raum.kontakt = jetzt
        when (aktion) {
            "poll" -> {
                val auftrag = raum.schlange.poll(15, TimeUnit.SECONDS) ?: return http.senden(204)
                if (auftrag.daten.isEmpty()) return http.senden(410)
                http.responseHeaders.set("X-Job", auftrag.id)
                http.senden(200, auftrag.daten)
            }
            "reply" -> {
                val job = http.requestHeaders.getFirst("X-Job") ?: return http.senden(400)
                val auftrag = raum.offen[job] ?: return http.senden(404)
                auftrag.antwort.complete(http.lesen(16 shl 20))
                http.senden(204)
            }
            "close" -> {
                raeume.remove(id, raum)
                raum.beenden()
                http.senden(204)
            }
            else -> http.senden(404)
        }
    }

    private fun HttpExchange.lesen(limit: Int) = requestBody.readNBytes(limit + 1).also {
        require(it.size in 1..limit)
    }

    private fun HttpExchange.senden(status: Int, daten: ByteArray = byteArrayOf()) {
        responseHeaders.set("Cache-Control", "no-store")
        sendResponseHeaders(status, if (daten.isEmpty()) -1L else daten.size.toLong())
        if (daten.isNotEmpty()) responseBody.write(daten)
    }
}
