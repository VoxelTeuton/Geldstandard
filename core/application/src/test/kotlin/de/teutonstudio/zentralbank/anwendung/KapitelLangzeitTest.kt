package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import org.junit.Assert.*
import org.junit.Test

class KapitelLangzeitTest {
    private fun zugMitVersorgungspruefung(sitzung: SpielSitzung, bots: BotKoordinator, seed: Long) {
        val vorher=sitzung.zustand
        val id=requireNotNull(vorher.aktiverSpieler)
        assertTrue(sitzung.botFortschritt.meldung,bots.schritt())
        if (vorher.kapitel?.standard==Standard.FIAT) {
            val hbf=sitzung.zustand.kapitel!!.hauptstadt(id)
            assertEquals("Karte $seed, Runde ${vorher.rundenzähler+1}, $id",true,hbf?.versorgt)
        }
    }

    @Test fun hauptbahnhoefeBleibenAufVerschiedenenKartenDurchgehendVersorgt() {
        // Unterschiedliche Karten, Kriegsverläufe und Zeitpunkte des Währungswechsels.
        for (seed in listOf(2L,3L,4L,8L,9L)) {
            val basis=erstelleSchnellspiel(seed)
            val start=basis.copy(spieler=basis.spieler.map { it.copy(steuerung=SpielerSteuerung.BOT) })
            val sitzung=SpielSitzung(start)
            val bots=BotKoordinator(sitzung)
            repeat(start.spieler.size) { assertTrue(bots.schritt()) }
            repeat(120) { runde ->
                repeat(start.spieler.size) { zugMitVersorgungspruefung(sitzung,bots,seed) }
                assertEquals("Karte $seed",runde+1,sitzung.zustand.rundenzähler)
            }
            val k=sitzung.zustand.kapitel!!
            assertEquals("Karte $seed",Standard.FIAT,k.standard)
            for (bot in start.spieler) assertEquals("Karte $seed, ${bot.id}",true,k.hauptstadt(bot.id)?.versorgt)
        }
    }

    @Test fun hundertzwanzigRundenMitGespeichertemVerlauf() {
        val basis = erstelleSchnellspiel(42)
        val start = basis.copy(spieler=basis.spieler.map { it.copy(steuerung=SpielerSteuerung.BOT) })
        val sitzung = SpielSitzung(start)
        val bots = BotKoordinator(sitzung)
        var bisher = 0L
        var spaetphase = 0
        repeat(start.spieler.size) { assertTrue(sitzung.botFortschritt.meldung,bots.schritt()) }
        assertEquals(Spielabschnitt.REGULAER, sitzung.zustand.spielabschnitt)
        repeat(120) { runde ->
            repeat(sitzung.zustand.spieler.count { it.id !in sitzung.zustand.ausgeschiedeneSpieler }) {
                if (sitzung.zustand.rundenzähler==runde) zugMitVersorgungspruefung(sitzung,bots,42)
            }
            if (runde==55) spaetphase=sitzung.fachEreignisse.size
            val z = sitzung.zustand
            val k = z.kapitel!!
            val gesamt = k.spielergold() + k.gold.bank + k.gold.ausland
            assertTrue("Goldverlust in Runde ${z.rundenzähler}", gesamt>=bisher)
            bisher = gesamt
            if (z.rundenzähler % 30 == 0) println("Runde ${z.rundenzähler}, ${k.standard}, ${gesamt} kg, fehlende Preise ${grundwaren-k.handel.goldpreise().keys}")
        }
        assertEquals(120,sitzung.zustand.rundenzähler)
        assertTrue("Die volle Lagerhütte darf die Goldförderung nicht anhalten.", bisher>=100)
        assertTrue(sitzung.zustand.kapitel!!.wechsel.any { it.standard==Standard.GOLDSTANDARD })
        assertEquals(Standard.FIAT,sitzung.zustand.kapitel!!.standard)
        val spaet=sitzung.fachEreignisse.drop(spaetphase).filterIsInstance<KapitelGebucht>().map { it.buchung }
        fun menge(v: Vorgang)=spaet.filter { it.vorgang==v }.sumOf { it.menge }
        assertTrue("Ab Runde 57 sollten Exporte die Freigaben überwiegen.",menge(Vorgang.EXPORT)>menge(Vorgang.FREIGEBEN))
        assertTrue("Der Ausbau muss nach der ersten Industrialisierung weitergehen.",
            spaet.any { it.vorgang==Vorgang.BAU || it.vorgang==Vorgang.AUSBAU })
        assertEquals(sitzung.zustand,sitzung.alsGespeichertesSpiel(7).aktuellerZustand())
    }
}
