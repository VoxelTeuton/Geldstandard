package de.teutonstudio.zentralbank.spielbrett

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpielbrettBildtaktTest {
    @Test fun ruheUndVerkehrVerwendenGleichmaessigeDisplayintervalle() {
        for ((hz, ruhe, verkehr) in listOf(
            Triple(60, 30, 60), Triple(90, 30, 90), Triple(120, 30, 60), Triple(144, 36, 72),
        )) {
            for (bewegt in listOf(false, true)) {
                val takt = SpielbrettBildtakt()
                val bilder = (0 until 3 * hz).filter { i ->
                    takt.zeichnen(i * 1_000_000_000L / hz, hz - .01f, bewegt)
                }
                assertEquals(hz, bilder.count { it < hz })
                val nachRuhe = bilder.filter { it >= 2 * hz }
                val ziel = if (bewegt) verkehr else ruhe
                assertEquals(ziel, nachRuhe.size)
                assertTrue(nachRuhe.zipWithNext().all { (a, b) -> b - a == hz / ziel })
            }
        }
    }

    @Test fun eingabeUndWiederaufnahmeGebenSchonDasNaechsteBildFrei() {
        val takt = SpielbrettBildtakt()
        fun bild(ms: Long) = takt.zeichnen(ms * 1_000_000L, 120f, false)
        for (ms in 0L..1600L step 40L) assertTrue(bild(ms))
        assertFalse(bild(1608))
        takt.wecken()
        assertTrue(bild(1616))
        assertTrue(bild(1624))
        for (ms in 1664L..3264L step 40L) assertTrue(bild(ms))
        assertFalse(bild(3272))
        assertTrue(bild(8000))
        assertTrue(bild(8008))
    }

    @Test fun langsameBilderUndWechselDerBildwiederholrateErzeugenKeineWarteschlange() {
        val takt = SpielbrettBildtakt()
        fun bild(ms: Long, hz: Float) = takt.zeichnen(ms * 1_000_000L, hz, false)
        for (ms in 0L..2000L step 50L) assertTrue(bild(ms, 120f))
        assertFalse(bild(2008, 120f))
        assertTrue(bild(2033, 60f))
        assertTrue(bild(2083, 20f))
        assertTrue(bild(2100, 0f))
        assertTrue(bild(2117, Float.NaN))
    }
}
