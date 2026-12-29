package de.teutonstudio.zentralbank.netzwerk

import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.daten.RoomSpielPersistenz
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Nur mit expliziter Online-Option. Verwendet zwei echte Android-WebViews im Testpaket. */
class DirektVerbindungTest {
    @Test fun probeUndSpielstand() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName.endsWith(".mk3test") &&
            InstrumentationRegistry.getArguments().getString("transport") == "direkt")
        val host = DirektVerbindung()
        val ablage = RoomSpielPersistenz.oeffnen(context).spielAblage
        val id = System.currentTimeMillis()
        try {
            withTimeout(90_000) {
                withContext(Dispatchers.Main) { host.starten(context) }
                val start = host.zustand.first { it.bereit || it.fehler != null }
                val code = requireNotNull(start.code) { start.fehler.orEmpty() }
                withContext(Dispatchers.Main) { DirektNetz.starten(context, gastCode = code) }
                val gast = DirektNetz.zustand.first { it.messzeit != null || it.fehler != null }
                assertNull(gast.fehler)
                assertEquals(1, host.zustand.value.gaeste)
                val ziel = "direkt:" + code.kennung
                val client = WlanLobbyClient(WlanLobbyEndpunkt(ziel, 1, "manuell"))
                assertTrue(runCatching { client.angebot() }.exceptionOrNull()?.message?.contains("freigeben") == true)
                ablage.spielSpeichern(GespeichertesSpiel(id, Kuestenprobe.start(), seed = 12))
                WlanSpielHost(SpielNetzwerkDienst(ablage), id).use { server ->
                    server.starten(wlanFreigabe = false)
                    withContext(Dispatchers.Main) { host.freigeben(server) }
                    assertEquals(id, client.angebot())
                    val spiel = WlanSpielClient(WlanEndpunkt(ziel, 1, id))
                    val token = spiel.beitreten("Bruno").sessionToken
                    assertEquals(0L, spiel.beobachten(token).revision)
                }
            }
        } finally {
            withContext(Dispatchers.Main) {
                DirektNetz.beenden()
                host.beenden()
            }
            ablage.spielLoeschen(id)
        }
    }
}
