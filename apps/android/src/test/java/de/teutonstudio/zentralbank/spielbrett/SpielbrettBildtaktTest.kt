package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class SpielbrettBildtaktTest {
    @Test fun gleichmaessigeDisplayintervalleUndGrenzen() {
        for (hz in listOf(60,90,120,144)) {
            for ((profil,grenzen) in listOf(
                PowerProfile.POWERED to listOf(30,60,60),
                PowerProfile.MOBILE to listOf(15,30,60),
                PowerProfile.SAVER to listOf(10,20,30),
            )) {
                grenzen.forEachIndexed { i,ziel ->
                    val ms = frameIntervalMs(profil,hz-.01f,i==2,i==1)
                    val perioden = (hz+ziel-1)/ziel
                    assertEquals(perioden * 1000L / hz, ms)
                }
            }
        }
    }

    @Test fun schnellerTaktNurBeiAktiverGlobusgesteOhneSparmodus() {
        for (profil in listOf(PowerProfile.POWERED, PowerProfile.MOBILE)) {
            for ((hz,ms) in listOf(60 to 16L,90 to 11L,120 to 8L,144 to 13L,240 to 8L)) {
                assertEquals(ms,frameIntervalMs(profil,hz.toFloat(),true,false,globeDrag=true))
            }
            assertEquals(16L,frameIntervalMs(profil,120f,true,false))
            assertEquals(frameIntervalMs(profil,120f,false,false),
                frameIntervalMs(profil,120f,false,false,globeDrag=true))
        }
        assertEquals(33L,frameIntervalMs(PowerProfile.SAVER,120f,true,true,globeDrag=true))
    }

    @Test fun brettVerteiltHundertBilderAuf120HzOhneNachholschleife() {
        val takt = DragClock()
        val start = 10_000_000_000L
        fun bild(i: Int) = takt.due(start + i * 1_000_000_000L / 120, DragRate.BOARD, 120f)
        val bilder = (0 until 120).filter(::bild)
        assertEquals(100, bilder.size)
        assertTrue(bilder.zipWithNext().all { (a,b) -> b-a in 1..2 })
        assertTrue(bild(360))
        assertFalse(bild(361))
        takt.reset()
        assertTrue(bild(361))
        assertTrue(takt.due(start,DragRate.BOARD,90f))
        assertTrue(takt.due(start,DragRate.GLOBE,120f))
    }

    @Test fun nurBeiSchnellerBrettgesteAufAkkuWirdDerPufferKleiner() {
        for (size in listOf(IntSize(2560,1600), IntSize(1600,2560), IntSize(2960,1848))) {
            assertTrue(DragRate.BOARD.enabled(PowerProfile.MOBILE, 120f, size))
            assertFalse(DragRate.BOARD.enabled(PowerProfile.SAVER, 120f, size))
            assertFalse(DragRate.BOARD.enabled(PowerProfile.MOBILE, 60f, size))
            val klein = boardBuffer(size, PowerProfile.MOBILE, true)
            assertTrue(klein.width * klein.height.toLong() * DragRate.BOARD.fps <= size.width * size.height * 60L)
            assertEquals(size.width * klein.height, size.height * klein.width)
            assertEquals(size, boardBuffer(size, PowerProfile.MOBILE, false))
            assertEquals(size, boardBuffer(size, PowerProfile.POWERED, true))
        }
        val handy = IntSize(1920,1080)
        assertFalse(DragRate.BOARD.enabled(PowerProfile.MOBILE, 120f, handy))
        assertTrue(DragRate.GLOBE.enabled(PowerProfile.MOBILE, 120f, handy))
        assertTrue(DragRate.BOARD.enabled(PowerProfile.POWERED, 120f, handy))
        assertEquals(handy, boardBuffer(handy, PowerProfile.MOBILE, true))
    }

    @Test fun fehlerhafteBildwiederholrateFaelltAuf60HzZurueck() {
        for (hz in listOf(0f,Float.NaN,Float.POSITIVE_INFINITY)) {
            assertEquals(66L,frameIntervalMs(PowerProfile.MOBILE,hz,false,false))
            assertEquals(16L,frameIntervalMs(PowerProfile.MOBILE,hz,true,false))
        }
    }
}
