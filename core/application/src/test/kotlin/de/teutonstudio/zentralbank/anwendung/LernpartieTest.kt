package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test

class LernpartieTest {
    private fun spiele(handel: Boolean): Lernpartie {
        var spiel = Lernpartie.neu()
        repeat(150) {
            if (spiel.fertig) return spiel
            val index = if (handel && spiel.auftrag.wahlen.any { it.text == "Handel und Anleihe" }) 1 else 0
            val wahl = spiel.auftrag.wahlen[index].text
            spiel = spiel.waehle(index)
            if (wahl == "Bohrturm bauen" || wahl == "Raffinerie bauen") {
                assertTrue(spiel.wirkung, spiel.wirkung.endsWith("Der Bau kostet 5 Stahl."))
            }
        }
        error("Kein Abschluss")
    }

    private fun bis(aktion: String): Lernpartie {
        var spiel = Lernpartie.neu()
        repeat(40) {
            if (spiel.auftrag.wahlen.any { it.text == aktion }) return spiel
            spiel = spiel.waehle(0)
        }
        error("Auftrag fehlt: $aktion")
    }

    @Test fun baeckerVerschiebenUndMitAndererReihenfolgeGruenden() {
        val anfang = bis("Bäckerei im Außenring")
        val aussen = anfang.waehle(1)
        assertEquals(6, aussen.bestand[Rohstoff.NAHRUNG])
        assertEquals(2, aussen.bestand[Rohstoff.GETREIDE])
        assertSame(anfang, aussen.waehle(1))
        var anders = Lernpartie.neu().waehle(0).waehle(1).waehle(0)
        repeat(4) { anders = anders.waehle(anders.auftrag.wahlen.lastIndex) }
        val innen = anders.waehle(0).waehle(0)
        assertEquals(6, innen.bestand[Rohstoff.NAHRUNG])
        assertEquals(3, innen.ertrag[Rohstoff.KOHLE])
        assertEquals(3, innen.verbrauch[Rohstoff.KOHLE])
    }

    @Test fun probebautenUndHandelVeraendernDenEntwurfNicht() {
        val frage = bis("Schiene zur Probe")
        assertSame(frage, frage.waehle(2).waehle(0))
        val entwurf = bis("Stahl zuerst ausprobieren")
        val probe = entwurf.waehle(1)
        assertEquals(0, probe.bestand[Rohstoff.ZIEGEL] ?: 0)
        val lieferung = probe.waehle(1)
        assertEquals(Geld.mark(32), lieferung.konto)
        assertSame(entwurf, lieferung.waehle(0))
        assertEquals(Geld.mark(40), entwurf.konto)
        val kohle = bis("Stahlwerk ausprobieren")
        assertEquals(4, kohle.waehle(1).bestand[Rohstoff.KOHLE])
        assertSame(kohle, kohle.waehle(1).waehle(0))
    }

    @Test fun ohneKredit() {
        val spiel = spiele(false)
        assertEquals(12, spiel.runde)
        assertEquals(Geld.mark(40), spiel.konto)
        assertTrue(spiel.stand.handelsbelege.isEmpty())
        assertEquals(2, spiel.freiesSpiel().spieler.count { it.steuerung == SpielerSteuerung.BOT })
    }

    @Test fun mitKredit() {
        val spiel = spiele(true)
        assertEquals(10, spiel.runde)
        assertEquals(Geld.cent(532), spiel.konto)
        assertTrue(spiel.stand.anleihen.isEmpty())
    }
}

class LernuebungenTest {
    @Test fun uebungenAufKopien() {
        var start = Lernpartie.neu()
        while (start.runde < 4) start = start.waehle(0)
        val fehler = mutableListOf<String>()
        fun testen(s: Lernpartie, n: Int) {
            check(n < 7)
            if (s.auftrag.wahlen.isEmpty()) {
                if (s.uebung!!.vergleich) assertEquals(2, s.vergleiche.size)
                when (s.uebung) {
                    Lernuebung.TEICH -> assertEquals(1, s.bestand[Rohstoff.WOLLE])
                    Lernuebung.OEL -> assertTrue((s.bestand[Rohstoff.ROHOEL] ?: 0) > 0)
                    Lernuebung.DIPLOMATIE -> assertTrue(s.stand.konflikte.isEmpty())
                    Lernuebung.ZAHLUNG -> assertTrue((s.bestand[Rohstoff.KOHLE] ?: 0) >= 0)
                    else -> Unit
                }
            }
            s.auftrag.wahlen.indices.forEach { testen(s.waehle(it), n + 1) }
        }
        for (art in Lernuebung.entries) {
            try { testen(start.uebungStarten(art), 0) }
            catch (e: Exception) { fehler += "$art: ${e.message}"; e.printStackTrace() }
        }
        assertEquals(Geld.mark(40), start.konto)
        assertTrue(fehler.joinToString(), fehler.isEmpty())
    }
}
