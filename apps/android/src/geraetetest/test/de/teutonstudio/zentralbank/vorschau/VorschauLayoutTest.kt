package de.teutonstudio.zentralbank.vorschau

import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.schnittstelle.theme.Bestandsleiste
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class VorschauLayoutTest {
    @Test fun leeresObjektSetztDieDarstellungZurueck() {
        val layout = Json.decodeFromString<VorschauLayout>("{}")
        assertTrue(layout.anzeigen.isEmpty() && layout.stile.isEmpty())
        assertNull(layout.rohstoffe)
        assertEquals(Bestandsleiste.OBEN, layout.bestandsleiste)
        assertTrue(layout.spielinfo && layout.geld)
    }

    @Test fun ersetztNurSpielwerteUndBehaeltReihenfolge() {
        val layout = Json.decodeFromString<VorschauLayout>("""{
            "bestandsleiste":"UNTEN", "rohstoffe":["LEHM","NAHRUNG"],
            "tasten":{"Bauen":{"text":"Bau","grund":"#99335566","schrift":22}},
            "anzeigen":[{"bereich":"brett","text":"{spieler} · {LEHM} → {plan.LEHM} · {geld}"}]
        }""")
        assertEquals(Bestandsleiste.UNTEN, layout.bestandsleiste)
        assertEquals(listOf(Rohstoff.LEHM, Rohstoff.NAHRUNG), layout.rohstoffe)
        assertEquals("Bau", layout.stile.getValue("Bauen").text)
        val werte = mapOf("spieler" to "Alex {geld}", "LEHM" to "3", "plan.LEHM" to "5")
        assertEquals("Alex {geld} · 3 → 5 · –", layout.anzeigen.single().inhalt(werte))
    }

    @Test fun verwirftUngueltigeLayoutsVollstaendig() {
        for (eingabe in listOf(
            """{"anzeigen":[{"bereich":"aufbau","text":"Test","position":"fern"}]}""",
            """{"anzeigen":[{"bereich":"brett","text":"Test","schrift":-20}]}""",
            """{"tasten":{"Reich":{"farbe":"rot"}}}""",
            """{"rohstoffe":["LEHM","LEHM"]}""",
            """{"unbekannt":true}""",
        )) assertThrows(IllegalArgumentException::class.java) {
            Json.decodeFromString<VorschauLayout>(eingabe)
        }
    }
}
