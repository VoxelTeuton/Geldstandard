package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.JsonDateiSpielAblage
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.protokoll.*
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NetzwerkBotsTest {
    @Test fun hostBesetztPlaetzeUndBotsSpielenNachDemNeustart() = runBlocking {
        val dir = Files.createTempDirectory("netz-bots")
        val ablage = JsonDateiSpielAblage(dir)
        val lobby = MehrspielerLobbyDienst(ablage)
        val config = LobbyKonfigurationDto(name = "Netz", maximaleSpieler = 3,
            karte = KartenRessourcen.vorlage("amerika-1-kompakt.json"))
        val neu = lobby.erstellen(LobbyErstellenAnfrageDto(konfiguration = config))
        val id = neu.lobbyId
        val host = neu.hostToken
        val anna = lobby.spielerRegistrieren(id, LobbySpielerRegistrierenDto(name="Anna", passwort="a", farbe="ORANGE"))
        val profil = BotProfil.AGGRESSIV
        assertTrue(runCatching { lobby.botHinzufuegen(id, anna.sessionToken, profil) }.isFailure)
        val bot = lobby.botHinzufuegen(id, host, profil).spieler.last()
        assertTrue(runCatching { lobby.botEntfernen(id, host, anna.spielerId) }.isFailure)
        assertEquals(1, lobby.botEntfernen(id, host, bot.id).spieler.size)
        lobby.botHinzufuegen(id, host, profil)
        lobby.botHinzufuegen(id, host, BotProfil.VORSICHTIG)
        assertTrue(runCatching { lobby.botHinzufuegen(id, host, profil) }.isFailure)
        val plaetze = lobby.konfigurationAendern(id, host, config).spieler
        assertEquals(3, plaetze.map { it.farbe }.distinct().size)
        assertTrue(plaetze.drop(1).all { it.bereit && it.botProfil != null })
        lobby.spielerAendern(id, anna.sessionToken, LobbySpielerAendernDto(bereit=true))
        val spiel = lobby.starten(id, host).spielId.toLong()
        assertTrue(runCatching { lobby.botEntfernen(id, host, plaetze.last().id) }.isFailure)
        val start = ablage.spielLaden(spiel)!!.aktuellerZustand()
        val mensch = start.spieler.first()
        val ersterBot = start.spieler[1]
        assertEquals(profil, ersterBot.botProfil)
        val dienst = SpielNetzwerkDienst(ablage)
        assertTrue(runCatching { dienst.beitreten(spiel, SpielBeitretenAnfrageDto(spielerName=ersterBot.name)) }.isFailure)
        val login = SpielBeitretenAnfrageDto(spielerName="Anna", passwort="a")
        val token = dienst.beitreten(spiel, login).sessionToken
        val platz = start.startvorschlag()!!
        val aufstellung = listOf(Auftrag(Vorgang.BAU, bau=BauteilTyp.BAHNHOF, ecke=platz.ecke)) +
            platz.felder.map { (typ,feld) -> Auftrag(Vorgang.BAU, bau=typ, feld=feld) }
        fun anfrage(auftrag: Auftrag, revision: Long, stand: SpielZustand = start) = AktionAusfuehrenAnfrageDto(
            aktion = stand.auftrag(auftrag).zuDto(), expectedRevision = revision, commandId = "zug-$revision")
        var revision = 0L
        for (bau in aufstellung) {
            revision = dienst.aktionAusfuehren(spiel, token, anfrage(bau, revision)).revision
        }
        val ende = anfrage(Auftrag(Vorgang.ENDE), revision)
        val beleg = dienst.aktionAusfuehren(spiel, token, ende)
        val nachher = ablage.spielLaden(spiel)!!
        assertTrue(nachher.revision > beleg.revision)
        assertEquals(mensch.id, nachher.aktuellerZustand().aktiverSpieler)
        assertEquals(Spielabschnitt.REGULAER, nachher.aktuellerZustand().spielabschnitt)
        assertEquals(21, nachher.aktuellerZustand().kapitel!!.bauten.size)
        assertEquals(beleg.revision, dienst.aktionAusfuehren(spiel, token, ende).revision)
        assertEquals(nachher, ablage.spielLaden(spiel))
        val kopie = nachher.netzwerkKopie(99, mapOf(ersterBot.id to "gast"))
        ablage.spielSpeichern(kopie)
        val gast = SpielBeitretenAnfrageDto(spielerName=ersterBot.name, passwort="gast")
        assertTrue(runCatching { dienst.beitreten(99, gast.copy(passwort="")) }.isFailure)
        assertEquals(ersterBot.id.wert, dienst.beitreten(99, gast).spielerId)
        assertEquals(nachher.ereignisse, kopie.ereignisse)
        assertEquals(SpielerSteuerung.BOT, ablage.spielLaden(spiel)!!.aktuellerZustand().spieler[1].steuerung)
        // Unterbrechung genau nach dem menschlichen Zug, bevor die Bots ziehen konnten.
        val unterbrochen = nachher.copy(ereignisse=nachher.ereignisse.take(beleg.revision.toInt()))
        ablage.spielSpeichern(unterbrochen)
        val neuGestartet = SpielNetzwerkDienst(JsonDateiSpielAblage(dir))
        val sitzung = neuGestartet.beitreten(spiel, login)
        assertEquals(nachher.revision, sitzung.revision)
        assertEquals(nachher.aktuellerZustand(), ablage.spielLaden(spiel)!!.aktuellerZustand())
        neuGestartet.aktionAusfuehren(spiel, sitzung.sessionToken, anfrage(Auftrag(Vorgang.ENDE), sitzung.revision, nachher.aktuellerZustand()))
        assertEquals(mensch.id, ablage.spielLaden(spiel)!!.aktuellerZustand().aktiverSpieler)
        assertEquals(1, ablage.spielLaden(spiel)!!.aktuellerZustand().rundenzähler)
    }
}
