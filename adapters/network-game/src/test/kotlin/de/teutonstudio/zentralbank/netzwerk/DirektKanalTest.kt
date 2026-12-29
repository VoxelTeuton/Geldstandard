package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.ArbeitsspeicherSpielAblage
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.modell.BotProfil
import de.teutonstudio.zentralbank.protokoll.*
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DirektKanalTest {
    private val code = DirektCode.erstellen()
    private val angebot = NetzwerkAnfrage("GET", "/api/v1/angebot")

    @Test fun codeIstPrivatUndFehlertolerant() {
        val eingabe = code.text.lowercase().replace("-", " \n")
        assertEquals(code.kennung, DirektCode.lesen(eingabe)?.kennung)
        assertFalse(code.kennung.contains(code.text))
        assertNull(DirektCode.lesen(code.kennung))
        assertNull(DirektCode.lesen(code.text.drop(1)))
        assertNull(DirektCode.lesen("0".repeat(20)))
    }

    @Test fun testDannFreigabeDannLobbyUndSpielstand() = runBlocking {
        var bestaetigungen = 0
        var route: ((NetzwerkAnfrage) -> NetzwerkAntwort)? = null
        lateinit var gast: DirektKanal
        var teile = 0
        val host = DirektKanal(code, { gast.empfangen(it) },
            { route?.invoke(it) ?: DirektKanal.nurTest() }, { bestaetigungen++ })
        gast = DirektKanal(DirektCode.lesen(code.text)!!, {
            assertFalse(it.contains("gastpasswort"))
            teile++
            host.empfangen(it)
        })
        assertTrue(gast.testen() >= 0)
        assertEquals(1, bestaetigungen)
        assertTrue(teile >= 4)
        assertEquals(409, gast.anfragen(angebot).status)
        val ablage = ArbeitsspeicherSpielAblage()
        val lobby = MehrspielerLobbyDienst(ablage)
        val config = LobbyKonfigurationDto(name = "Test", maximaleSpieler = 3,
            karte = KartenRessourcen.vorlage("amerika-1-kompakt.json"))
        val neu = lobby.erstellen(LobbyErstellenAnfrageDto(konfiguration = config))
        val id = neu.lobbyId
        route = MehrspielerLobbyRouter(lobby, SpielNetzwerkDienst(ablage), id)::bearbeiten
        assertEquals("null", gast.anfragen(angebot).inhalt)
        assertEquals(200, gast.anfragen(NetzwerkAnfrage("GET", "/api/v1/lobby")).status)
        val anmeldung = LobbySpielerRegistrierenDto(name = "Eva", passwort = "gastpasswort", farbe = "ORANGE")
        val antwort = gast.anfragen(NetzwerkAnfrage("POST", "/api/v1/lobbies/$id/players",
            inhalt = Json.encodeToString(anmeldung)))
        assertEquals(201, antwort.status)
        val sitzung = Json.decodeFromString<LobbySitzungDto>(antwort.inhalt)
        lobby.spielerAendern(id, sitzung.sessionToken, LobbySpielerAendernDto(bereit = true))
        repeat(2) { lobby.botHinzufuegen(id, neu.hostToken, BotProfil.VORSICHTIG) }
        val spielId = lobby.starten(id, neu.hostToken).spielId.toLong()
        assertEquals(spielId.toString(), gast.anfragen(angebot).inhalt)
        val login = NetzwerkAnfrage("POST", "/api/v1/games/$spielId/join", inhalt =
            Json.encodeToString(SpielBeitretenAnfrageDto(spielerName = "Eva", passwort = "gastpasswort")))
        assertEquals(200, gast.anfragen(login).status)
        route = SpielNetzwerkRouter(SpielNetzwerkDienst(ablage), spielId, false)::bearbeiten
        assertEquals(spielId.toString(), gast.anfragen(angebot).inhalt)
        assertEquals(200, gast.anfragen(login).status)
        assertFalse(gast.anfragen(login.copy(pfad = "/api/v1/games/9999/join")).status in 200..299)
    }

    @Test fun paralleleAnfragenBleibenGetrennt() {
        lateinit var gast: DirektKanal
        val host = DirektKanal(code, { gast.empfangen(it) }, { NetzwerkAntwort(200, it.inhalt) })
        gast = DirektKanal(code, host::empfangen)
        assertEquals(409, gast.anfragen(angebot).status)
        gast.testen()
        val daten = Base64.getEncoder().encodeToString(kotlin.random.Random.nextBytes(200000))
        (1..4).map { nr -> CompletableFuture.supplyAsync {
            gast.anfragen(angebot.copy(inhalt = "$nr$daten")).inhalt
        } }.forEachIndexed { index, antwort -> assertEquals("${index + 1}$daten", antwort.get(10, TimeUnit.SECONDS)) }
    }

    @Test fun fremderCodeUndUngueltigeFragmenteWerdenAbgelehnt() {
        val host = DirektKanal(code, { fail() }, { error("Keine Spielanfrage erwartet") })
        val gast = DirektKanal(DirektCode.erstellen(), host::empfangen)
        assertTrue(runCatching { gast.testen() }.isFailure)
        assertTrue(runCatching { host.empfangen("!") }.isFailure)
        assertTrue(runCatching { host.empfangen("+" + "a".repeat(12289)) }.isFailure)
    }

    @Test fun abbruchWecktWartendeAnfrage() {
        val gesendet = CountDownLatch(1)
        val gast = DirektKanal(code, { gesendet.countDown() })
        val antwort = CompletableFuture.supplyAsync { runCatching { gast.anfragen(angebot) }.isFailure }
        assertTrue(gesendet.await(3, TimeUnit.SECONDS))
        gast.close()
        assertTrue(antwort.get(2, TimeUnit.SECONDS))
    }
}
