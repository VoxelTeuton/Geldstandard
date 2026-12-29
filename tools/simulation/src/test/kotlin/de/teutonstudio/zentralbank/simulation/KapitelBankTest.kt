package de.teutonstudio.zentralbank.simulation

import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard
import de.teutonstudio.zentralbank.fachlogik.kapitel.tilgungsbetrag
import de.teutonstudio.zentralbank.fachlogik.modell.Geld
import org.junit.Assert.*
import org.junit.Test

class KapitelBankTest {
    @Test fun gleicheReformUndEchteBankzahlungenImBelastungslauf() {
        val ohne=kapitelSimulation(3,80) {}
        // Außenhandel und Goldankäufe können sich zwischen den Läufen unterscheiden.
        // Die Belastung des Schuldners unmittelbar beim Zugabschluss messen.
        var zinsen=Geld.NULL
        var tilgungen=Geld.NULL
        val mit=kapitelSimulation(3,80,banktest=true,beiBankabschluss={ vor,nach ->
            val id=vor.aktiverSpieler
            val runde=vor.rundenzähler
            val kredite=vor.kapitel!!.schulden.filter { it.von==id && it.bank!=null }
            val zins=kredite.fold(Geld.NULL) { summe,d -> summe+d.tilgungsbetrag(runde)-d.betrag }
            val tilgung=kredite.filter { it.faellig<=runde }.fold(Geld.NULL) { summe,d -> summe+d.betrag }
            val belastung=vor.spieler.first { it.id==id }.geldkonto-nach.spieler.first { it.id==id }.geldkonto
            assertEquals(zins+tilgung,belastung)
            assertEquals(belastung,nach.bankkonto-vor.bankkonto)
            zinsen+=zins
            tilgungen+=tilgung
        }) {}
        val k=requireNotNull(mit.kapitel)
        assertEquals(Standard.FIAT,k.standard)
        assertEquals(ohne.kapitel!!.wechsel,k.wechsel)
        assertTrue(mit.bankkonto>ohne.bankkonto)
        assertTrue(k.schulden.isEmpty())
        assertTrue(k.reiche.values.none { it.zahlungsausfaelle>0 })
        assertTrue(zinsen>Geld.NULL)
        assertTrue(tilgungen>Geld.NULL)
    }
}
