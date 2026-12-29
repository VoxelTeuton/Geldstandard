package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsBeobachtung
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsStand
import de.teutonstudio.zentralbank.fachlogik.modell.DreieckHaelfte
import de.teutonstudio.zentralbank.fachlogik.modell.KartenFeld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import org.junit.Test

class WirtschaftsGebaeudeKlickTest {
    private val feld = KartenFeld(0, 0, DreieckHaelfte.OBEN)
    private val ziel = BauwerkHoverZiel(
        schluessel = "fabrik",
        typ = SpielObjektTyp("Stahlwerk", Color.White, SpielObjektForm.ABBAUEINHEIT, ObjektDarstellungsZustand.VERLASSEN),
        trefferAnfang = Position(0f, 0f, 0f),
        trefferEnde = Position(0f, 0.6f, 0f),
        trefferRadius = 0.4f,
        prioritaet = 1,
        infoPosition = Position(0f, 1f, 0f),
        feld = feld,
    )

    @Test
    fun gebaeudeinfoEnthaeltAlleStandorteUndOeffnetBankenErstAufWunsch() {
        val fabrik = KartenOrt.Feld(feld)
        val bank = KartenOrt.Feld(feld.copy(haelfte = DreieckHaelfte.UNTEN))
        val bankZiel = ziel.copy(feld = bank.position, typ = SpielObjektTyp("Geschäftsbank",
            Color.White, SpielObjektForm.GESCHAEFTSBANK))
        val ziele = listOf(ziel, bankZiel).wirtschaftsGebaeudeNachOrt()
        val beobachtung = WirtschaftsBeobachtung(WirtschaftsStand(emptyList(), emptyMap()))
        val auswahl = WirtschaftsKartenAuswahl().apply {
            modus = WirtschaftsModus.GEBAEUDE
            waehle(fabrik, beobachtung)
        }
        val karten = auswahl.karten(beobachtung, emptyList(), modellkarten = ziele.mapValues { (ort, bau) ->
            bau.alsWirtschaftsModellkarte(ort)
        })
        val infos = gebaeudeInfos(karten, emptyList(), emptyMap(), ziele, emptySet())
        assertEquals(setOf(fabrik, bank), infos.keys)
        assertTrue(gebaeudeInfos(emptyList(), emptyList(), emptyMap(), ziele, emptySet()).isEmpty())
        val filter = GebaeudeFilter()
        fun sichtbar(ort: KartenOrt) = filter.zeigt(ort, infos.getValue(ort).katalog?.eintrag?.id)
        assertFalse(sichtbar(bank))
        assertTrue(sichtbar(fabrik))
        filter.umschalten(bank, sichtbar(bank))
        assertTrue(sichtbar(bank))
        filter.umschalten(BauteilTyp.GESCHAEFTSBANK.name, setOf(bank))
        filter.umschalten(BauteilTyp.GESCHAEFTSBANK.name, setOf(bank))
        assertFalse(sichtbar(bank))
        assertTrue(sichtbar(fabrik))
    }

    @Test
    fun belegtesDreieckWaehltGebaeudeOhneModelltreffer() {
        val gebaeude = listOf(ziel).wirtschaftsGebaeudeNachOrt()
        val treffer = DreieckTreffer(feld.zu3DPosition(), naechsteEcke = 0, abstandZurNaechstenEcke = 1f)

        assertEquals(ziel, gebaeude.wirtschaftsGebaeudeTreffer(null, treffer))
        assertNull(gebaeude.wirtschaftsGebaeudeTreffer(null, treffer.copy(position =
            feld.copy(haelfte = DreieckHaelfte.UNTEN).zu3DPosition())))
    }

    @Test
    fun gebaeudeOhneWirtschaftsbeobachtungZeigtNameUndZustand() {
        val ort = KartenOrt.Feld(feld)
        val inhalt = WirtschaftsBeobachtung(WirtschaftsStand(emptyList(), emptyMap()))
        val auswahl = WirtschaftsKartenAuswahl().apply {
            modus = WirtschaftsModus.GEBAEUDE
            waehle(ort, inhalt)
        }

        val karte = auswahl.karten(inhalt, emptyList(), modellkarten = mapOf(ort to ziel.alsWirtschaftsModellkarte(ort))).single()

        assertEquals(ort, karte.ort)
        assertEquals("Stahlwerk", karte.titel)
        assertEquals("Verlassen", karte.status)
        assertFalse(karte.hatErtrag || karte.hatVerbrauch)
    }
}
