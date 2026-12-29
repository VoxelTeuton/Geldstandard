package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.ArbeitsspeicherSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NetzwerkFortsetzungTest {
    @Test fun manuellMitUndOhneSpielerpasswortInGespeichertePartie() = runBlocking {
        val ablage = ArbeitsspeicherSpielAblage()
        val basis = GespeichertesSpiel(1, erstelleSchnellspiel(42))
        val gast = basis.startzustand.spieler[1]
        ablage.spielSpeichern(basis.netzwerkKopie(17, mapOf(gast.id to "test")))
        WlanSpielHost(SpielNetzwerkDienst(ablage), 17).use { host ->
            host.starten(wlanFreigabe = false)
            suspend fun verbinden(name: String, passwort: String) =
                WlanLobbyLaufzeit.manuellBeitreten("127.0.0.1", host.port, name, passwort, "BLAU")
            try {
                assertTrue(verbinden(basis.startzustand.spieler.first().name, ""))
                val spiel = WlanMehrspielerLaufzeit.zustand.value
                assertNull(spiel.fehler)
                assertEquals("17", spiel.beobachtung!!.spielId)
                assertFalse(verbinden(gast.name, "falsch"))
                assertNull(WlanMehrspielerLaufzeit.zustand.value.sitzung)
                assertNotNull(WlanLobbyLaufzeit.zustand.value.fehler)
                assertTrue(verbinden(gast.name, "test"))
                assertEquals(gast.id.wert, WlanMehrspielerLaufzeit.zustand.value.sitzung!!.spielerId)
            } finally {
                WlanLobbyLaufzeit.verlassen()
            }
        }
    }
}
