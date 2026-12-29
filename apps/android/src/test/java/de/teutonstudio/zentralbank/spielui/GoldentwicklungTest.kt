package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.Goldausblick
import de.teutonstudio.zentralbank.fachlogik.kapitel.Goldrunde
import de.teutonstudio.zentralbank.fachlogik.kapitel.Goldwerte
import de.teutonstudio.zentralbank.fachlogik.modell.Spieler
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import org.junit.Assert.*
import org.junit.Test

class GoldentwicklungTest {
    @Test fun buchungenZeigenJedeRundeMitFoerderungOderSteghandelEinmalUndDieNeuesteZuerst() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"))
        val runden=listOf(
            Goldrunde(12,mapOf(a to Goldwerte(7,7),b to Goldwerte(9,1))),
            Goldrunde(13,mapOf(a to Goldwerte(bestand=7),b to Goldwerte(bestand=9))),
            Goldrunde(14,mapOf(b to Goldwerte(bestand=8,exportiert=1))),
            Goldrunde(15,mapOf(a to Goldwerte(bestand=8,importiert=1))),
            Goldrunde(16,emptyMap())
        )
        val zeilen=runden.buchungsrunden(spieler)
        assertEquals(listOf(3,2,0),zeilen)
        assertEquals(listOf(16,15,13),zeilen.map { runden.rundennummer(it) })
        assertTrue(listOf(runden[1],runden[4]).buchungsrunden(spieler).isEmpty())
    }

    @Test fun gesamtZaehltJedenSpielerEinmalAuchBeiTeilweiseGebuchterFoerderung() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val runde=Goldrunde(34,mapOf(a to Goldwerte(167,3,7),b to Goldwerte(72,1,0,2)))
        val prognose=runde.ertragsprognose(mapOf(b to 1L,SpielerId("unbekannt") to 100L))
        assertEquals(Goldwerte(239,4,7,2),runde.summe())
        assertEquals(5L,runde.gesamtertragsprognose(prognose))
        assertNull(runde.gesamtertragsprognose(emptyMap()))
        assertEquals(4L,runde.summe().ertrag)
    }

    @Test fun gesamtprognoseReichtVonRunde57BisZumBeginnVonRunde119() {
        val a=SpielerId("A")
        val verlauf=listOf(Goldrunde(56,mapOf(a to Goldwerte(bestand=581))))
        val ausblick=Goldausblick(null,5,emptyList(),62,14,mapOf(a to 14L))
        val folge=ausblick.folgerunden(verlauf.last().summe().bestand)
        assertEquals(62,folge.size)
        assertEquals(57,verlauf.rundennummer(0))
        assertEquals(119,verlauf.rundennummer(verlauf.lastIndex+folge.size))
        assertEquals(Goldwerte(595,14),folge.first())
        assertEquals(Goldwerte(1449,14),folge.last())
        assertEquals(581L,verlauf.single().summe().bestand)
    }

    @Test fun nurDerOffeneTeilDerLaufendenRundeErhoehtDenErstenPrognosebestand() {
        val a=SpielerId("A")
        val ausblick=Goldausblick(null,5,emptyList(),1,9,mapOf(a to 3L))
        assertEquals(listOf(Goldwerte(103,9)),ausblick.folgerunden(100))
        assertEquals(listOf(Goldwerte(103,9),Goldwerte(112,9)),ausblick.copy(rundenBisGrenze=2).folgerunden(100))
        assertTrue(ausblick.copy(rundenBisGrenze=null).folgerunden(100).isEmpty())
    }

    @Test fun skalaWechseltEinheitenOhneKiloZuVerlieren() {
        assertEquals("0 kg",0L.goldmenge())
        assertEquals("49 kg",49L.goldmenge())
        assertEquals("1 Ztr.",50L.goldmenge())
        assertEquals("4,78 Ztr.",239L.goldmenge())
        assertEquals("19,98 Ztr.",999L.goldmenge())
        assertEquals("1 t",1000L.goldmenge())
        assertEquals("1,001 t",1001L.goldmenge())
        assertEquals("1.234,567 t",1234567L.goldmenge())
    }

    @Test fun logarithmischeSkalaHatGleicheAbstaendeFuerGleicheFaktorenUndSeparateNull() {
        for (maximum in listOf(0L,1L,5L,239L,1000L,1234567L,Long.MAX_VALUE)) {
            val s=Goldskala(maximum,true)
            assertEquals(0f,s.hoehe(0),0f)
            assertTrue(s.hoehe(1)>0)
            assertTrue(s.marken.last()>=maximum)
            assertEquals(1f,s.hoehe(s.marken.last()),.0001f)
            assertTrue(s.marken.zipWithNext().all { (a,b) -> s.hoehe(a)<s.hoehe(b) })
        }
        val s=Goldskala(1000,true)
        assertEquals(s.hoehe(10)-s.hoehe(1),s.hoehe(1000)-s.hoehe(100),.0001f)
        assertEquals(.5f,Goldskala(1000,false).hoehe(500),.0001f)
    }

    @Test fun prognoseEnthaeltNurOffeneSpielerUndVeraendertKeineBuchungen() {
        val a=SpielerId("A")
        val b=SpielerId("B")
        val c=SpielerId("C")
        val runde=Goldrunde(34,mapOf(a to Goldwerte(ertrag=5),b to Goldwerte(bestand=12,importiert=3),c to Goldwerte()))
        assertEquals(mapOf(b to 7L,c to 0L),runde.ertragsprognose(mapOf(b to 7L,c to 0L)))
        assertTrue(runde.ertragsprognose(emptyMap()).isEmpty())
        assertEquals(0L,runde.spieler.getValue(b).ertrag)
        assertEquals(5L,runde.spieler.getValue(a).ertrag)
    }
}
