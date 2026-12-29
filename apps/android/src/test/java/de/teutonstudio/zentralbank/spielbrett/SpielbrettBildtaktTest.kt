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

    @Test fun fehlerhafteBildwiederholrateFaelltAuf60HzZurueck() {
        for (hz in listOf(0f,Float.NaN,Float.POSITIVE_INFINITY)) {
            assertEquals(66L,frameIntervalMs(PowerProfile.MOBILE,hz,false,false))
            assertEquals(16L,frameIntervalMs(PowerProfile.MOBILE,hz,true,false))
        }
    }
}
