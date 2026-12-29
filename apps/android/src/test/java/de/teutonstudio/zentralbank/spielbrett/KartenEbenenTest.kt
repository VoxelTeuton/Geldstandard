package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsBeobachtung
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsStand
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.spielbrett.KartenAnsicht.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Test

class KartenEbenenTest {
    @Test fun jedeKombinationLaesstSichUmschaltenUndWiederherstellen() {
        assertEquals(setOf(WIRTSCHAFTLICH), KartenEbenen().aktiv)
        val scope = SaverScope { true }
        val bahnhof = SpielObjektTyp("Bahnhof", Color.White, SpielObjektForm.BAHNHOF,
            infos = listOf(SpielObjektInfoEintrag("Kosten", "", mapOf(Rohstoff.BRETTER to 2))))
        val truppe = SpielObjektTyp("Panzer", Color.White, SpielObjektForm.PANZER)
        for (maske in 0..7) {
            val aktiv = KartenAnsicht.entries.filterIndexed { i, _ -> maske and (1 shl i) != 0 }.toSet()
            val ebenen = KartenEbenen(aktiv)
            assertEquals(WIRTSCHAFTLICH in aktiv, ebenen.wirtschaftlich)
            assertEquals(STRATEGISCH in aktiv, ebenen.strategisch)
            assertEquals(STRATEGISCH in aktiv, ebenen.zeigtVorkommen)
            assertEquals(MILITAERISCH in aktiv, ebenen.militaerisch)
            assertEquals(ebenen.wirtschaftlich || ebenen.strategisch, ebenen.zeigt(bahnhof))
            assertEquals(ebenen.militaerisch, ebenen.zeigt(truppe))
            val gespeichert = with(KartenEbenen.speicher) { scope.save(ebenen) }
            assertEquals(ebenen, KartenEbenen.speicher.restore(requireNotNull(gespeichert)))
            for (eintrag in KartenAnsicht.entries) {
                val neu = ebenen.umschalten(eintrag)
                assertEquals(aktiv - eintrag, neu.aktiv - eintrag)
                assertEquals(eintrag !in aktiv, eintrag in neu.aktiv)
                assertEquals(ebenen, neu.umschalten(eintrag))
            }
        }
    }

    @Test fun zusaetzlicheEbenenErhaltenDieHandelsweginfo() {
        val auswahl = WirtschaftsKartenAuswahl().apply { modus = WirtschaftsModus.HANDELSWEG }
        val wirtschaft = WirtschaftsBeobachtung(WirtschaftsStand(emptyList(), emptyMap()))
        val drehung = KartenDrehung(BetrachtungsTransformationsStatus(), CoroutineScope(Dispatchers.Unconfined))
        val steuerung = KartenSteuerung(mutableStateOf(KartenEbenen()), wirtschaft, auswahl, drehung)
        assertEquals("Wirtschaftlich", steuerung.ebenen.titel)
        steuerung.umschalten(STRATEGISCH)
        steuerung.umschalten(MILITAERISCH)
        assertEquals("3 Ebenen", steuerung.ebenen.titel)
        assertSame(wirtschaft, steuerung.wirtschaft)
        assertEquals(WirtschaftsModus.HANDELSWEG, auswahl.modus)
        steuerung.umschalten(WIRTSCHAFTLICH)
        assertEquals("2 Ebenen", steuerung.ebenen.titel)
        assertNull(steuerung.wirtschaft)
        assertNull(auswahl.modus)
        steuerung.umschalten(STRATEGISCH)
        assertEquals("Militärisch", steuerung.ebenen.titel)
        steuerung.umschalten(MILITAERISCH)
        assertEquals("Grundkarte", steuerung.ebenen.titel)
    }
}
