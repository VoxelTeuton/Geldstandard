package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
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

    @Test fun fehlerhafteBildwiederholrateFaelltAuf60HzZurueck() {
        for (hz in listOf(0f,Float.NaN,Float.POSITIVE_INFINITY)) {
            assertEquals(66L,frameIntervalMs(PowerProfile.MOBILE,hz,false,false))
            assertEquals(16L,frameIntervalMs(PowerProfile.MOBILE,hz,true,false))
        }
    }
}
