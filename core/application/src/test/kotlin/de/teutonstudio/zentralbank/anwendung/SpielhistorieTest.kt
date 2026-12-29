package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import org.junit.Assert.*
import org.junit.Test

class SpielhistorieTest {
    @Test fun startaufstellungUndErsteWirtschaftsrundeSindGetrennteLadepunkte() {
        val basis = erstelleSchnellspiel(42)
        val start = basis.copy(spieler = basis.spieler.map { it.copy(steuerung = SpielerSteuerung.BOT) })
        val sitzung = SpielSitzung(start)
        val bots = BotKoordinator(sitzung)
        repeat(start.spieler.size) { assertTrue(bots.schritt()) }
        val erste = sitzung.zustand
        assertEquals(Spielabschnitt.REGULAER, erste.spielabschnitt)
        assertFalse(erste.istNeustartbasis)
        repeat(start.spieler.size) { assertTrue(bots.schritt()) }
        val original = sitzung.alsGespeichertesSpiel(19)
        val verlauf = Rundenverlauf(original)
        assertEquals(listOf(2, 1, 0), verlauf.runden)
        assertEquals(2, original.zuUebersicht().runde)
        assertEquals(start, verlauf.abRunde(0).aktuellerZustand())
        val neu = verlauf.abRunde(1).sitzung()
        assertEquals(erste, neu.zustand)
        assertTrue(BotKoordinator(neu).schritt())
        assertEquals(2, original.aktuellerZustand().angezeigteRunde)
    }

    @Test fun zurueckspulenErhaeltFruehereRundenUndEntferntSpaetereEntwuerfe() {
        val sitzung = SpielSitzung(KapitelLernpartie.start())
        for (auftrag in KapitelLernpartie.schritte.flatten()) {
            sitzung.aktionAnwenden(sitzung.zustand.auftrag(auftrag)).getOrThrow()
        }
        val original = sitzung.alsGespeichertesSpiel(7, 42,
            mapOf("Anna" to SpielerArbeitsbereichDatensatz(3))).copy(planungsRevision = 8)
        val verlauf = Rundenverlauf(original)
        assertEquals(106, original.zuUebersicht().runde)
        assertEquals(listOf(106, 105, 104), verlauf.runden)
        assertThrows(IllegalArgumentException::class.java) { verlauf.abRunde(103) }
        assertThrows(IllegalArgumentException::class.java) { verlauf.abRunde(107) }
        val neu = verlauf.abRunde(105)
        assertEquals(KapitelLernpartie.stand(2), neu.sitzung().zustand)
        assertEquals(Herkunft(7, 105, 4), neu.herkunft)
        assertEquals(42L, neu.seed)
        assertEquals(4L, neu.revision)
        assertTrue(neu.arbeitsbereiche.isEmpty())
        assertEquals(original.startzustand, Rundenverlauf(neu).abRunde(104).aktuellerZustand())
        assertEquals(KapitelLernpartie.stand(6), verlauf.abRunde(106).aktuellerZustand())
        assertEquals(sitzung.zustand, original.aktuellerZustand())
    }

    @Test fun neustartKopiertDieOriginalkarteMitBesetzungVorDemErstenZug() {
        val basis = erstelleSchnellspiel(2L)
        val start = basis.copy(spieler = basis.spieler.mapIndexed { i, p ->
            if (i == 0) p.copy(name = "Eigener Name", passwortHash = hasheSpielerPasswort("Zugang1")) else p
        })
        val original = GespeichertesSpiel(17, start, seed = 2L,
            ereignisse = listOf(SpielEreignis.KapitelGebucht(start.spieler.first().id, 1,
                Auftrag(Vorgang.BAU,bau=BauteilTyp.BAHNHOF,ecke=start.startvorschlag()!!.ecke))),
            arbeitsbereiche = mapOf("Spieler 1" to SpielerArbeitsbereichDatensatz(3)), planungsRevision = 4)
        val neu = original.neustart()
        assertEquals(neu, Rundenverlauf(original).abRunde(0))
        assertTrue(original.zuUebersicht().hatRundeNull)
        assertEquals(start, neu.sitzung().zustand)
        assertEquals(Spielabschnitt.RUNDE_NULL, neu.aktuellerZustand().spielabschnitt)
        assertEquals(2L, neu.seed)
        assertEquals(Herkunft(17, 0, 0), neu.herkunft)
        assertEquals(0L, neu.revision)
        assertTrue(neu.arbeitsbereiche.isEmpty() && neu.planungen.isEmpty() && neu.einigungen.isEmpty())
        assertEquals(1, original.aktuellerZustand().kapitel!!.bauten.size)
    }

    @Test fun fehlendeRundeNullWirdNichtDurchEineSpaetereMomentaufnahmeErsetzt() {
        val spaet = GespeichertesSpiel(15, Kuestenprobe.start())
        assertFalse(spaet.zuUebersicht().hatRundeNull)
        assertThrows(IllegalArgumentException::class.java) { spaet.neustart() }
    }

    @Test fun vertragBleibtFestUndJournalFindetDoppelbuchung() = with(Kuestenprobe) {
        val sitzung = SpielSitzung(start())
        fun schritt(aktion: SpielAktion) = sitzung.planungsAktionAnwenden(aktion).getOrThrow()
        schritt(angebot)
        assertEquals(Geld.mark(71), sitzung.vorschauZustand.frei(bruno).geld)
        schritt(annahme)
        schritt(bau)
        sitzung.planZuruecksetzen(bruno).getOrThrow()
        val fest = sitzung.planFuer(bruno)!!.eintraege.single()
        assertTrue(fest.fest)
        assertTrue(sitzung.planEintragAendern(bruno, fest.id).isFailure)
        schritt(bau)
        schritt(SpielAktion.ZugBeenden)
        val original = sitzung.alsGespeichertesSpiel(17, 12, mapOf("Bruno" to SpielerArbeitsbereichDatensatz()))
        val verlauf = original.historie()
        assertEquals(sitzung.zustand, verlauf.schluss)
        val handel = verlauf.journal.filter { it.urkunde == "H-12-03" }
        assertEquals(2, handel.size)
        val gegenbuchung = handel.single { it.spieler == clara }
        assertEquals(Geld.mark(20), gegenbuchung.betrag)
        assertEquals(mapOf(Rohstoff.STAHL to -2), gegenbuchung.rohstoffe)
        assertEquals(listOf(gegenbuchung), verlauf.abgleichen(verlauf.journal + gegenbuchung))
        assertTrue(verlauf.abgleichen(verlauf.journal).isEmpty())
        val falschZugeordnet = verlauf.journal - gegenbuchung + gegenbuchung.copy(urkunde = null)
        assertEquals(2, verlauf.abgleichen(falschZugeordnet).size)
        val kopie = original.rundenkopie(18, 12, mapOf(bruno to "Zugang1", clara to "Zugang2"), setOf(SpielerId("Anna")))
        assertEquals(Herkunft(17, 12, 0), kopie.herkunft)
        assertTrue(kopie.arbeitsbereiche.isEmpty() && kopie.ereignisse.isEmpty() && kopie.planungen.isEmpty())
        assertTrue(kopie.startzustand.spieler.first().pruefePasswort("Zugang1"))
        assertEquals(SpielerSteuerung.BOT, kopie.startzustand.spieler.last().steuerung)
        assertTrue(kopie.startzustand.handelsbelege.isEmpty())
        assertEquals(1, original.aktuellerZustand().handelsbelege.size)
    }
}
