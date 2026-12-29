package de.teutonstudio.zentralbank.schnittstelle.kategorien

import de.teutonstudio.zentralbank.daten.karten.KartenEintrag
import de.teutonstudio.zentralbank.daten.karten.KartenQuelle
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenKatalog
import de.teutonstudio.zentralbank.fachlogik.modell.KartenHexagon
import de.teutonstudio.zentralbank.fachlogik.modell.KartenVorlage
import de.teutonstudio.zentralbank.fachlogik.modell.Kugelnetz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KartenvorlagenListeTest {
    @Test
    fun planetenEnthaltenNurKugelfamilienUndEigeneKugeln() {
        val vorlagen = KartenKatalog.familien.map { familie ->
            val stufe = familie.aufloesungen.first()
            KartenEintrag(KartenVorlage(id = stufe.vorlagenId, name = stufe.titel), KartenQuelle.VORLAGE)
        }
        val planet = KartenVorlage(id = "eigene-1", name = "Mond",
            hexagon = KartenHexagon(radius = Kugelnetz.R30.seite, kugel = true))
        val karte = KartenVorlage(id = "eigene-2", name = "Insel")
        val eigene = listOf(planet, karte).map { KartenEintrag(it, KartenQuelle.EIGENE_KARTE) }
        val (planeten, karten) = gruppiereKartenvorlagen(vorlagen + eigene).partition { it.istPlanet }

        assertEquals(listOf("Kugelglobus", "GoT · Kugelglobus", "Mond"), planeten.map { it.titel })
        assertEquals("Globus", karten.first().titel)
        assertEquals("Insel", karten.last().titel)
    }

    @Test
    fun jedeFamilieErzeugtEinenOrdnerUndEigeneKopienBleibenSeparat() {
        val vorlagen = KartenKatalog.familien.flatMap { familie ->
            familie.aufloesungen.mapIndexed { index, stufe ->
                KartenEintrag(KartenVorlage(id = stufe.vorlagenId, name = stufe.titel,
                    hexagon = KartenHexagon(radius = index + 1)), KartenQuelle.VORLAGE)
            }
        }
        val eigene = KartenEintrag(KartenVorlage(id = "eigene-europa-kopie", name = "Europa Kopie"),
            KartenQuelle.EIGENE_KARTE)
        val ordner = gruppiereKartenvorlagen((vorlagen + eigene).reversed())
        assertEquals(
            listOf("Globus", "Europa", "Amerikanischer Doppelkontinent", "Eurasisch-afrikanischer Doppelkontinent",
                "Westeros", "Kugelglobus", "GoT · Weltkarte", "GoT · Nordpol", "GoT · Kugelglobus", "Europa Kopie"),
            ordner.map { it.titel },
        )
        assertEquals(listOf(6, 6, 6, 6, 6, 4, 6, 6, 4, 1), ordner.map { it.eintraege.size })
        ordner.filter { it.familie != null }.forEach { gruppe ->
            assertEquals((1..gruppe.familie!!.aufloesungen.size).toList(), gruppe.eintraege.map { it.vorlage.hexagon.radius })
        }
        assertNull(ordner.last().familie)
    }
}
