package de.teutonstudio.zentralbank.netzwerk

import android.content.Context
import kotlinx.coroutines.flow.update
import de.teutonstudio.zentralbank.fachlogik.modell.BotProfil
import de.teutonstudio.zentralbank.anwendung.SpielAblage
import de.teutonstudio.zentralbank.daten.RoomSpielPersistenz
import de.teutonstudio.zentralbank.protokoll.LobbyDto
import de.teutonstudio.zentralbank.protokoll.LobbyErstellenAnfrageDto
import de.teutonstudio.zentralbank.protokoll.LobbyKonfigurationDto
import de.teutonstudio.zentralbank.protokoll.LobbySitzungDto
import de.teutonstudio.zentralbank.protokoll.LobbySpielerAendernDto
import de.teutonstudio.zentralbank.protokoll.LobbySpielerRegistrierenDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

data class WlanLobbyHostStatus(
    val lobbyId: String,
    val adresse: String,
    val port: Int,
    val hostToken: String,
)

data class WlanLobbyZustand(
    val host: WlanLobbyHostStatus? = null,
    val gefundeneLobbys: List<WlanLobbyEndpunkt> = emptyList(),
    val gefundeneSpiele: List<WlanEndpunkt> = emptyList(),
    val sucheAktiv: Boolean = false,
    val verbundenMit: WlanLobbyEndpunkt? = null,
    val sitzung: LobbySitzungDto? = null,
    val lobby: LobbyDto? = null,
    val spielEndpunkt: WlanEndpunkt? = null,
    val meldung: String? = null,
    val fehler: String? = null,
)

/** Prozessweite Android-Laufzeit für die Vor-Spiel-Lobby und gemeinsame WLAN-Suche. */
object WlanLobbyLaufzeit {
    private val _zustand = MutableStateFlow(WlanLobbyZustand())
    val zustand: StateFlow<WlanLobbyZustand> = _zustand.asStateFlow()

    private var appContext: Context? = null
    private var ablage: SpielAblage? = null
    private var lobbyDienst: MehrspielerLobbyDienst? = null
    private var spielDienst: SpielNetzwerkDienst? = null
    private var host: WlanSpielHost? = null
    internal val spielHost get() = host
    private var hostEntdeckung: WlanSpielEntdeckung? = null
    private var suchEntdeckung: WlanSpielEntdeckung? = null
    private var client: WlanLobbyClient? = null
    private var eigenerName: String = ""
    private var eigenesPasswort: String = ""

    @Synchronized
    fun initialisieren(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        ablage = RoomSpielPersistenz.oeffnen(app).spielAblage
        WlanMehrspielerLaufzeit.initialisieren(app)
    }

    suspend fun neueLobbyHosten(
        konfiguration: LobbyKonfigurationDto,
        spielerName: String,
        passwort: String,
        farbe: String,
        wlanFreigabe: Boolean = true,
    ) {
        val app = requireNotNull(appContext) { "WLAN-Lobby wurde nicht initialisiert." }
        val speicher = requireNotNull(ablage)
        runCatching {
            require(spielerName.isNotBlank()) { "Bitte einen Spielernamen angeben." }
            require(passwort.isNotBlank()) { "Für Wiederverbindungen ist ein Passwort erforderlich." }
            stoppeHost()
            WlanMehrspielerLaufzeit.stoppeHost()
            WlanMehrspielerLaufzeit.verbindungVerlassen()
            val neuerLobbyDienst = MehrspielerLobbyDienst(speicher)
            val neuerSpielDienst = SpielNetzwerkDienst(speicher, abgleich = PartieAbgleich(app.netzwerkOrdner))
            val erstellt = neuerLobbyDienst.erstellen(LobbyErstellenAnfrageDto(konfiguration = konfiguration))
            val sitzung = neuerLobbyDienst.spielerRegistrieren(
                erstellt.lobbyId,
                LobbySpielerRegistrierenDto(
                    name = spielerName.trim(),
                    passwort = passwort,
                    farbe = farbe,
                ),
            )
            val neuerHost = WlanSpielHost(
                lobbyDienst = neuerLobbyDienst,
                spielDienst = neuerSpielDienst,
                freigegebeneLobbyId = erstellt.lobbyId,
            )
            withContext(Dispatchers.IO) { neuerHost.starten(wlanFreigabe = wlanFreigabe) }
            lobbyDienst = neuerLobbyDienst
            spielDienst = neuerSpielDienst
            host = neuerHost
            eigenerName = spielerName.trim()
            eigenesPasswort = passwort
            val adresse = if (wlanFreigabe) WlanSpielHost.lokaleIpv4Adresse() ?: "WLAN" else "127.0.0.1"
            val status = WlanLobbyHostStatus(
                lobbyId = erstellt.lobbyId,
                adresse = adresse,
                port = neuerHost.port,
                hostToken = erstellt.hostToken,
            )
            val endpunkt = WlanLobbyEndpunkt(
                host = adresse,
                port = neuerHost.port,
                lobbyId = erstellt.lobbyId,
                name = konfiguration.name,
            )
            client = WlanLobbyClient(endpunkt)
            _zustand.value = WlanLobbyZustand(
                host = status,
                verbundenMit = endpunkt,
                sitzung = sitzung,
                lobby = sitzung.lobby,
                meldung = if (wlanFreigabe) "Lobby im Netzwerk geöffnet." else "Lokale Netzwerkfreigabe aus.",
            )
            if (wlanFreigabe) hostEntdeckung = WlanSpielEntdeckung(app).also { entdeckung ->
                entdeckung.lobbyVeroeffentlichen(
                    lobbyId = erstellt.lobbyId,
                    port = neuerHost.port,
                    name = konfiguration.name,
                    beiFehler = ::meldeFehler,
                )
            }
        }.onFailure { meldeFehler(it.message ?: "WLAN-Lobby konnte nicht gestartet werden.") }
    }

    suspend fun beitreten(
        endpunkt: WlanLobbyEndpunkt,
        spielerName: String,
        passwort: String,
        farbe: String,
    ) {
        runCatching {
            require(spielerName.isNotBlank()) { "Bitte einen Spielernamen angeben." }
            require(passwort.isNotBlank()) { "Für Wiederverbindungen ist ein Passwort erforderlich." }
            val neuerClient = WlanLobbyClient(endpunkt)
            val sitzung = neuerClient.registrieren(spielerName.trim(), passwort, farbe)
            client = neuerClient
            eigenerName = spielerName.trim()
            eigenesPasswort = passwort
            _zustand.value = _zustand.value.copy(
                verbundenMit = endpunkt,
                sitzung = sitzung,
                lobby = sitzung.lobby,
                spielEndpunkt = null,
                meldung = "Lobby '${sitzung.lobby.konfiguration.name}' beigetreten.",
                fehler = null,
            )
        }.onFailure { meldeFehler(it.message ?: "Beitritt zur WLAN-Lobby fehlgeschlagen.") }
    }

    suspend fun manuellBeitreten(
        host: String,
        port: Int,
        spielerName: String,
        passwort: String,
        farbe: String,
        auswahl: String? = null,
    ): Boolean {
        return runCatching {
            _zustand.update { it.copy(meldung = "Angebot des Gastgebers wird geprüft …", fehler = null) }
            require(host.isNotBlank()) { "Bitte eine Host-IP angeben." }
            require(port in 1..65535) { "Bitte einen gültigen Port angeben." }
            val vorlaeufigerEndpunkt = WlanLobbyEndpunkt(
                host = host.trim(),
                port = port,
                lobbyId = "manuell",
                name = "Manuelle Verbindung",
            )
            val gast = WlanLobbyClient(vorlaeufigerEndpunkt)
            val spielId = gast.angebot()
            if (spielId != null) {
                return laufendemSpielBeitreten(WlanEndpunkt(host.trim(), port, spielId, "Spiel $spielId"), spielerName, passwort, auswahl)
            }
            require(auswahl == null) { "Der Gastgeber hat eine neue Lobby statt der gespeicherten Partie geöffnet." }
            val lobby = gast.lobbyAmHostLesen()
            beitreten(
                vorlaeufigerEndpunkt.copy(lobbyId = lobby.lobbyId, name = lobby.konfiguration.name),
                spielerName,
                passwort,
                farbe,
            )
            false
        }.getOrElse { meldeFehler(it.message ?: "Manueller Beitritt fehlgeschlagen."); false }
    }

    suspend fun laufendemSpielBeitreten(
        endpunkt: WlanEndpunkt,
        spielerName: String,
        passwort: String,
        auswahl: String? = null,
    ): Boolean {
        return runCatching {
            _zustand.update { it.copy(meldung = "Spiel ${endpunkt.spielId} wird abgeglichen …", fehler = null) }
            require(spielerName.isNotBlank()) { "Bitte einen Spielernamen angeben." }
            check(WlanMehrspielerLaufzeit.beitreten(endpunkt, spielerName.trim(), passwort, auswahl)) {
                WlanMehrspielerLaufzeit.zustand.value.fehler ?: "Beitritt fehlgeschlagen."
            }
            _zustand.value = _zustand.value.copy(
                spielEndpunkt = endpunkt,
                meldung = null,
                fehler = null,
            )
            true
        }.getOrElse { meldeFehler(it.message ?: "Beitritt zum Spiel fehlgeschlagen."); false }
    }

    suspend fun botAendern(profil: BotProfil? = null, entfernen: String? = null) {
        val status = _zustand.value.host ?: return
        runCatching {
            val dienst = requireNotNull(lobbyDienst)
            val lobby = if (entfernen != null) dienst.botEntfernen(status.lobbyId, status.hostToken, entfernen)
                else dienst.botHinzufuegen(status.lobbyId, status.hostToken, requireNotNull(profil))
            _zustand.value = _zustand.value.copy(lobby = lobby, fehler = null)
        }.onFailure { meldeFehler(it.message ?: "Bot konnte nicht geändert werden.") }
    }

    suspend fun bereitSetzen(bereit: Boolean) {
        val sitzung = _zustand.value.sitzung ?: return
        runCatching {
            val lobby = if (_zustand.value.host != null) {
                requireNotNull(lobbyDienst).spielerAendern(
                    sitzung.lobbyId,
                    sitzung.sessionToken,
                    LobbySpielerAendernDto(bereit = bereit),
                )
            } else {
                requireNotNull(client).spielerAendern(
                    sitzung.sessionToken,
                    LobbySpielerAendernDto(bereit = bereit),
                )
            }
            _zustand.value = _zustand.value.copy(lobby = lobby, fehler = null)
        }.onFailure { meldeFehler(it.message ?: "Bereit-Status konnte nicht geändert werden.") }
    }

    suspend fun konfigurationAendern(konfiguration: LobbyKonfigurationDto) {
        val hostStatus = _zustand.value.host ?: return
        runCatching {
            val lobby = requireNotNull(lobbyDienst).konfigurationAendern(
                hostStatus.lobbyId,
                hostStatus.hostToken,
                konfiguration,
            )
            _zustand.value = _zustand.value.copy(
                lobby = lobby,
                meldung = "Spielregeln aktualisiert; Bereitschaften wurden zurückgesetzt.",
                fehler = null,
            )
        }.onFailure { meldeFehler(it.message ?: "Lobby-Konfiguration konnte nicht geändert werden.") }
    }

    suspend fun spielStarten() {
        val hostStatus = _zustand.value.host ?: return
        runCatching {
            val gestartet = withContext(Dispatchers.Default) {
                requireNotNull(lobbyDienst).starten(hostStatus.lobbyId, hostStatus.hostToken)
            }
            val spielId = gestartet.spielId.toLong()
            val spielEndpunkt = WlanEndpunkt(
                host = "127.0.0.1",
                port = hostStatus.port,
                spielId = spielId,
                name = gestartet.lobby.konfiguration.name,
            )
            hostEntdeckung?.hostVeroeffentlichen(
                spielId = spielId,
                port = hostStatus.port,
                name = gestartet.lobby.konfiguration.name,
                beiFehler = ::meldeFehler,
            )
            _zustand.value = _zustand.value.copy(
                lobby = gestartet.lobby,
                spielEndpunkt = spielEndpunkt,
                meldung = "Spiel $spielId wurde erstellt.",
                fehler = null,
            )
            zurPartie()
        }.onFailure { meldeFehler(it.message ?: "Spiel konnte nicht gestartet werden.") }
    }

    private val verbindung = kotlinx.coroutines.sync.Mutex()

    suspend fun zurPartie(): Boolean = verbindung.withLock {
        val ziel = _zustand.value.spielEndpunkt ?: return false
        val zustand = WlanMehrspielerLaufzeit.zustand.value
        if (zustand.verbundenMit == ziel && zustand.sitzung != null) return true
        val erfolg = WlanMehrspielerLaufzeit.beitreten(ziel, eigenerName, eigenesPasswort)
        if (!erfolg) meldeFehler(WlanMehrspielerLaufzeit.zustand.value.fehler ?: "Beitritt fehlgeschlagen.")
        erfolg
    }

    suspend fun aktualisieren() {
        if (_zustand.value.spielEndpunkt != null) return
        val lobbyEndpunkt = _zustand.value.verbundenMit ?: return
        runCatching {
            val lobby = if (_zustand.value.host != null) {
                requireNotNull(lobbyDienst).lesen(lobbyEndpunkt.lobbyId)
            } else {
                requireNotNull(client).lesen()
            }
            if (_zustand.value.verbundenMit != lobbyEndpunkt) return
            _zustand.value = _zustand.value.copy(lobby = lobby)
            val spielId = lobby.spielId
            if (spielId != null && _zustand.value.host == null && _zustand.value.spielEndpunkt == null) {
                val spielEndpunkt = WlanEndpunkt(
                    host = lobbyEndpunkt.host,
                    port = lobbyEndpunkt.port,
                    spielId = spielId.toLong(),
                    name = lobby.konfiguration.name,
                )
                _zustand.value = _zustand.value.copy(spielEndpunkt = spielEndpunkt)
                zurPartie()
            }
        }.onFailure { meldeFehler(it.message ?: "Lobby konnte nicht aktualisiert werden.") }
    }

    fun sucheStarten() {
        val app = requireNotNull(appContext) { "WLAN-Lobby wurde nicht initialisiert." }
        suchEntdeckung?.close()
        _zustand.value = _zustand.value.copy(
            gefundeneLobbys = emptyList(),
            gefundeneSpiele = emptyList(),
            sucheAktiv = true,
            fehler = null,
        )
        suchEntdeckung = WlanSpielEntdeckung(app).also { entdeckung ->
            entdeckung.angeboteSuchen(
                beiLobbyFund = { fund ->
                    val bisher = _zustand.value.gefundeneLobbys.filterNot {
                        it.host == fund.host && it.port == fund.port && it.lobbyId == fund.lobbyId
                    }
                    _zustand.value = _zustand.value.copy(
                        gefundeneLobbys = (bisher + fund).sortedBy(WlanLobbyEndpunkt::name),
                    )
                },
                beiSpielFund = { fund ->
                    val bisher = _zustand.value.gefundeneSpiele.filterNot {
                        it.host == fund.host && it.port == fund.port && it.spielId == fund.spielId
                    }
                    _zustand.value = _zustand.value.copy(
                        gefundeneSpiele = (bisher + fund).sortedBy(WlanEndpunkt::name),
                    )
                },
                beiEntfernt = { name ->
                    _zustand.value = _zustand.value.copy(
                        gefundeneLobbys = _zustand.value.gefundeneLobbys.filterNot { it.name == name },
                        gefundeneSpiele = _zustand.value.gefundeneSpiele.filterNot { it.name == name },
                    )
                },
                beiFehler = ::meldeFehler,
            )
        }
    }

    fun sucheBeenden() {
        suchEntdeckung?.close()
        suchEntdeckung = null
        _zustand.value = _zustand.value.copy(sucheAktiv = false)
    }

    fun bluetoothFreigabe(aktiv: Boolean) {
        val laufend = requireNotNull(host) { "Zuerst eine Lobby öffnen." }
        if (aktiv) laufend.bluetoothStarten(BluetoothSpiel.adapter(requireNotNull(appContext)))
        else laufend.bluetoothBeenden()
    }

    fun stoppeHost() {
        hostEntdeckung?.close()
        hostEntdeckung = null
        host?.close()
        host = null
        lobbyDienst = null
        spielDienst = null
        if (_zustand.value.host != null) {
            _zustand.value = WlanLobbyZustand(meldung = "WLAN-Lobby beendet.")
        }
    }

    fun verlassen() {
        if (_zustand.value.verbundenMit?.host?.startsWith("direkt:") == true && !DirektNetz.zustand.value.gastgeber) {
            DirektNetz.beenden()
        }
        stoppeHost()
        sucheBeenden()
        client = null
        eigenerName = ""
        eigenesPasswort = ""
        _zustand.value = WlanLobbyZustand()
        WlanMehrspielerLaufzeit.verbindungVerlassen()
    }

    fun fehlerVerwerfen() {
        _zustand.value = _zustand.value.copy(fehler = null)
    }

    private fun meldeFehler(meldung: String) {
        _zustand.value = _zustand.value.copy(fehler = meldung, meldung = null)
    }
}
