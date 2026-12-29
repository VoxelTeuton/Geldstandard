package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class LadungTest {
    @Test fun gewichtetNachPositivemVorrat() {
        val zufall=Random(87)
        val waren=mapOf(NAHRUNG to 100,LEHM to 10,STAMM to 0,KOHLE to -1)
        val ladungen=List(110000) { waren.ladung(zufall) }
        assertEquals(setOf(NAHRUNG,LEHM),ladungen.toSet())
        assertEquals(100000.0,ladungen.count { it==NAHRUNG }.toDouble(),500.0)
        assertNull(mapOf(STAMM to 0).ladung())
        assertEquals(SpielbrettModellAsset.FLACHWAGEN,gueterwagen(null))
        assertEquals(SpielbrettModellAsset.HOLZWAGEN,gueterwagen(STAMM))
        assertEquals(SpielbrettModellAsset.KOHLEWAGEN,gueterwagen(KOHLE))
        assertEquals(SpielbrettModellAsset.FLACHWAGEN,gueterwagen(LEHM))
    }
}
