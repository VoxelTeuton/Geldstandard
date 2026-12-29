package de.teutonstudio.zentralbank.server

import de.teutonstudio.zentralbank.netzwerk.*
import de.teutonstudio.zentralbank.adapter.json.ArbeitsspeicherSpielAblage
import de.teutonstudio.zentralbank.protokoll.*
import de.teutonstudio.zentralbank.fachlogik.modell.BotProfil
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PartieRelayTest {
    @Test fun falscherZugangUndUnverschluesselteFremdadresseWerdenAbgelehnt() = runBlocking {
        PartieRelay(0, "test".repeat(8)).use { relay ->
            relay.starten()
            for (adresse in listOf("http://127.0.0.1:${relay.port}", "http://example.org")) {
                InternetFreigabe { error("Keine Freigabe") }.use { host ->
                    host.starten(adresse, "nein".repeat(8))
                    val status = withTimeout(5000) { host.zustand.first {
                        it.meldung?.let { text -> "abgelehnt" in text || "HTTPS" in text } == true
                    } }
                    assertNull(status.einladung)
                }
            }
        }
    }

    @Test fun gaesteErreichenNurFreigegebenePartieUeberAusgehendeVerbindungen() = runBlocking {
        val ablage = ArbeitsspeicherSpielAblage()
        val lobby = MehrspielerLobbyDienst(ablage)
        val neu = lobby.erstellen(LobbyErstellenAnfrageDto(konfiguration = LobbyKonfigurationDto(
            name = "Fernspiel", maximaleSpieler = 3,
            karte = KartenRessourcen.vorlage("amerika-1-kompakt.json"),
        )))
        val id = neu.lobbyId
        val router = MehrspielerLobbyRouter(lobby, SpielNetzwerkDienst(ablage), id)
        val key = "test".repeat(8)
        PartieRelay(0, key).use { relay ->
            relay.starten()
            InternetFreigabe(router::bearbeiten).use { host ->
                val adresse = "http://127.0.0.1:${relay.port}"
                host.starten(adresse, key)
                val code = withTimeout(5000) { host.zustand.first { it.einladung != null } }.einladung!!
                assertFalse(code.contains(key))
                fun senden(pfad: String, methode: String = "GET", json: String = "", token: String = "") =
                    InternetGast.anfragen(code, NetzwerkAnfrage(methode, "/api/v1/$pfad",
                        mapOf("Authorization" to "Bearer $token"), json))
                assertEquals("null", senden("angebot").inhalt)
                val anna = lobby.spielerRegistrieren(id, LobbySpielerRegistrierenDto(name="Anna", passwort="a", farbe="GRUEN"))
                lobby.spielerAendern(id, anna.sessionToken, LobbySpielerAendernDto(bereit=true))
                val gast = senden("lobbies/$id/players", "POST", Json.encodeToString(
                    LobbySpielerRegistrierenDto(name="Bert", passwort="b", farbe="BLAU")))
                val token = Json.decodeFromString<LobbySitzungDto>(gast.inhalt).sessionToken
                assertEquals(200, senden("lobbies/$id/players/me","PATCH","{\"bereit\":true}",token).status)
                lobby.botHinzufuegen(id, neu.hostToken, BotProfil.VORSICHTIG)
                val spiel = lobby.starten(id, neu.hostToken).spielId
                assertEquals(spiel, senden("angebot").inhalt)
                assertEquals(404, senden("games/999/join", "POST").status)
                val login = senden("games/$spiel/join", "POST", Json.encodeToString(
                    SpielBeitretenAnfrageDto(spielerName="Bert", passwort="b")))
                val gastToken = Json.decodeFromString<SpielSitzungDto>(login.inhalt).sessionToken
                listOf("observation","workspace","actions").map { route ->
                    async(Dispatchers.IO) { senden("games/$spiel/$route",token=gastToken).status }
                }.awaitAll().forEach { assertEquals(200, it) }
                withTimeout(5000) { host.beenden()?.join() }
                assertNull(host.zustand.value.einladung)
                val fehler = runCatching { senden("angebot") }.exceptionOrNull()
                assertTrue(fehler?.message?.contains("abgelaufen") == true)
            }
        }
    }
}
