package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.JsonDateiSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.protokoll.*
import kotlinx.coroutines.runBlocking
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PartieAbgleichTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun teilnahmeSchuetztAuchNachNeustartUndWartetAufAlleMenschen() = runBlocking {
        var jetzt = 0L
        val ordner = temp.newFolder()
        val ablage = JsonDateiSpielAblage(temp.newFolder().toPath())
        val basis = erstelleSchnellspiel(42)
        val personen = basis.spieler.take(2).map { it.copy(steuerung = SpielerSteuerung.MENSCH) }
        val (a, b) = personen
        val kapitel = Kapitelstand(nummer = 3, reiche = personen.associate { it.id to Reich() },
            bauten = personen.mapIndexed { i, p -> Bau(i+1, p.id, BauteilTyp.BAHNHOF, ecke = KartenEcke(i*6,0),
                lager = mapOf(Rohstoff.NAHRUNG to 5, Rohstoff.BRETTER to 4, Rohstoff.ZIEGEL to 3)) })
        val z = basis.copy(spielabschnitt = Spielabschnitt.REGULAER, rundeNullRestbestand = null,
            spieler = personen, kapitel = kapitel)
        ablage.spielSpeichern(GespeichertesSpiel(7, z))
        fun dienst() = SpielNetzwerkDienst(ablage, abgleich = PartieAbgleich(ordner) { jetzt })
        var host = dienst()
        val stand = host.netzwerkStand(7)!!
        val erster = NetzwerkBeitrittDto(stand.partie, UUID.randomUUID().toString())
        val zweiter = NetzwerkBeitrittDto(stand.partie, UUID.randomUUID().toString())
        suspend fun anmelden(name: String, daten: NetzwerkBeitrittDto?) =
            host.beitreten(7, SpielBeitretenAnfrageDto(spielerName = name, beitritt = daten)).sessionToken
        suspend fun melden(token: String, ok: Boolean = false) =
            host.standMelden(7, token, StandMeldungDto(stand, ok))
        val auftrag = AktionAusfuehrenAnfrageDto(aktion = z.auftrag(Auftrag(Vorgang.FREIGEBEN, 1,
            geben = Rohstoff.BRETTER, menge = 2)).zuDto(), commandId = "lager", expectedRevision = 0)
        assertTrue(runCatching { anmelden(a.name, null) }.isFailure)
        val eins = anmelden(a.name, erster)
        assertEquals(listOf(b.name), melden(eins, true).fehlen)
        assertTrue(runCatching { anmelden(b.name, erster) }.isFailure)
        assertTrue(runCatching { anmelden(a.name, zweiter) }.isFailure)
        assertTrue(runCatching { host.aktionAusfuehren(7, eins, auftrag) }.isFailure)
        val zwei = anmelden(b.name, zweiter)
        assertEquals(listOf(b.name), melden(eins).speichern)
        assertEquals(listOf(b.name), melden(zwei).bestaetigen)
        assertTrue(melden(zwei, true).bereit)
        jetzt += 46_000
        assertEquals(listOf(b.name), melden(eins, true).fehlen)
        assertTrue(runCatching { host.aktionAusfuehren(7, eins, auftrag) }.isFailure)
        assertTrue(melden(zwei, true).bereit)
        host.standMelden(7, zwei, StandMeldungDto(verlassen = true))
        assertEquals(listOf(b.name), melden(eins).fehlen)
        assertTrue(runCatching { melden(zwei) }.isFailure)
        val wieder = anmelden(b.name, zweiter.copy(letzterStand = stand))
        assertTrue(melden(wieder, true).bereit)
        host.aktionAusfuehren(7, eins, auftrag)
        val neu = host.netzwerkStand(7)!!
        assertEquals(1L, neu.revision)
        assertFalse(melden(wieder).bereit)
        host = dienst()
        assertEquals(neu, host.netzwerkStand(7))
        assertTrue(runCatching { anmelden(a.name, zweiter) }.isFailure)
        assertTrue(runCatching { anmelden(b.name, zweiter.copy(letzterStand = neu.copy(pruefsumme = "falsch"))) }.isFailure)
        assertTrue(runCatching { anmelden(b.name, zweiter.copy(letzterStand = neu.copy(revision = 42))) }.isFailure)
        val erneut = anmelden(b.name, zweiter.copy(letzterStand = stand))
        assertEquals(listOf(a.name), host.standMelden(7, erneut, StandMeldungDto(neu)).fehlen)
        ablage.spielSpeichern(GespeichertesSpiel(7, z))
        assertTrue(runCatching { dienst().netzwerkStand(7) }.isFailure)
    }

    @Test fun ausgeschiedeneUndBotsBlockierenNicht() {
        val basis = erstelleSchnellspiel(42)
        val spieler = basis.spieler.mapIndexed { i, p ->
            p.copy(steuerung = if (i < 2) SpielerSteuerung.MENSCH else SpielerSteuerung.BOT)
        }
        val z = basis.copy(spieler = spieler, ausgeschiedeneSpieler = setOf(spieler[1].id))
        val gruppe = PartieAbgleich(temp.newFolder())
        val stand = gruppe.oeffnen(GespeichertesSpiel(7, z), z)
        gruppe.anmelden(NetzwerkBeitrittDto(stand.partie, UUID.randomUUID().toString()), "a", setOf(spieler[0].id.wert))
        val status = gruppe.melden("a", StandMeldungDto(stand, true))
        assertEquals(listOf(spieler[0].name), status.menschen)
        assertTrue(status.bereit)
    }
}
