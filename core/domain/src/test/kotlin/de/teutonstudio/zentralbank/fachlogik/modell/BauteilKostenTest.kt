package de.teutonstudio.zentralbank.fachlogik.modell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BauteilKostenTest {
    @Test
    fun wirtschaftsstandorteVerwendenDieFestgelegtenKosten() {
        val standardkosten = mapOf(Rohstoff.BRETTER to 3, Rohstoff.ZIEGEL to 2)
        val wirtschaftsstandorte = BauteilTyp.entries.filter {
            it.art == BauteilArt.WIRTSCHAFTSREGION
        }

        assertEquals(21, wirtschaftsstandorte.size)
        assertEquals(mapOf(Rohstoff.GOLD to 1), BauteilTyp.GOLDMINE.ertrag)
        val oelanlagen = setOf(BauteilTyp.BOHRTURM, BauteilTyp.RAFFINERIE, BauteilTyp.SYNTHETIK_RAFFINERIE)
        for (typ in wirtschaftsstandorte) {
            assertEquals(typ.name, if (typ in oelanlagen) mapOf(Rohstoff.STAHL to 5) else standardkosten, typ.kosten)
        }
        assertEquals(listOf(BauteilTyp.METZGER, BauteilTyp.BAECKER, BauteilTyp.BRAUEREI), wirtschaftsstandorte.filter { Rohstoff.NAHRUNG in it.ertrag })
        assertEquals(mapOf(Rohstoff.FLEISCH to 1, Rohstoff.WOLLE to 1), BauteilTyp.VIEHHOF.ertrag)
        assertEquals(mapOf(Rohstoff.WOLLE to 1), BauteilTyp.ANGLER.verbrauch)
        assertEquals(mapOf(Rohstoff.FISCH to 1), BauteilTyp.ANGLER.ertrag)
        assertEquals(listOf(mapOf(Rohstoff.FLEISCH to 1), mapOf(Rohstoff.FISCH to 1)),
            BauteilTyp.METZGER.rezepte.map { it.verbrauch })
        assertEquals(listOf(3, 6, 9), (1..3).map(BauteilTyp.METZGER::maximaleLaeufe))
        assertEquals(mapOf(Rohstoff.NAHRUNG to 1), BauteilTyp.METZGER.ertrag)
    }

    @Test
    fun verwaltungsstandorteUndHandelslinienVerwendenDieFestgelegtenKosten() {
        val erwarteteKosten = mapOf(
            BauteilTyp.HAUPTBAHNHOF to emptyMap(),
            BauteilTyp.BAHNHOF to rohstoffe(
                Rohstoff.BRETTER to 2,
                Rohstoff.STAHL to 1,
                Rohstoff.ZIEGEL to 2,
            ),
            BauteilTyp.GROSSBAHNHOF to rohstoffe(
                Rohstoff.BRETTER to 4,
                Rohstoff.STAHL to 2,
                Rohstoff.ZIEGEL to 3,
            ),
            BauteilTyp.HAFEN to rohstoffe(
                Rohstoff.BRETTER to 1,
                Rohstoff.STAHL to 2,
                Rohstoff.ZIEGEL to 2,
            ),
            BauteilTyp.GROSSHAFEN to rohstoffe(
                Rohstoff.BRETTER to 2,
                Rohstoff.STAHL to 4,
                Rohstoff.ZIEGEL to 3,
            ),
            BauteilTyp.EISENBAHNLINIE to rohstoffe(
                Rohstoff.BRETTER to 1,
                Rohstoff.STAHL to 1,
            ),
            BauteilTyp.FRACHTSCHIFF to rohstoffe(Rohstoff.STAHL to 2),
        )

        erwarteteKosten.forEach { (bauteil, kosten) ->
            assertEquals(bauteil.name, kosten, bauteil.kosten)
        }
    }

    @Test
    fun grossgebaeudeSindKeineDirektenStartplatzierungen() {
        assertFalse(BauteilTyp.GROSSBAHNHOF.istInRundeNullPlatzierbar)
        assertFalse(BauteilTyp.GROSSHAFEN.istInRundeNullPlatzierbar)
        assertTrue(BauteilTyp.BAHNHOF.istInRundeNullPlatzierbar)
        assertTrue(BauteilTyp.HAFEN.istInRundeNullPlatzierbar)
    }

    @Test
    fun kriegseinheitenBerechnenIhrenTreibstoffJeBewegterKante() {
        assertEquals(
            mapOf(Rohstoff.DIESEL to 3),
            KriegsEinheitTyp.PANZER.bewegungsKosten(3),
        )
        assertEquals(
            mapOf(Rohstoff.SCHWEROEL to 2),
            KriegsEinheitTyp.KRIEGSSCHIFF.bewegungsKosten(2),
        )
        assertTrue(KriegsEinheitTyp.PANZER.bewegungsKosten(0).isEmpty())
    }
}
