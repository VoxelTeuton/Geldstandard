package de.teutonstudio.zentralbank.simulation

import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard
import org.junit.Assert.*
import org.junit.Test

class KapitelGoldTest {
    @Test fun botsErreichenBeideWechselAuchBeiErschoepfterFoerderung() {
        // Auf der kleinen Westeros-Karte lag die einzige alte Quelle außer Reichweite.
        val stand = kapitelSimulation(3, 80) {}
        val k = requireNotNull(stand.kapitel)
        assertTrue(k.goldfelder.orEmpty().any { it.erschoepft })
        assertEquals(listOf(Standard.GOLDSTANDARD,Standard.FIAT), k.wechsel.map { it.standard })
        assertTrue(k.gold.bank>0)
    }
}
