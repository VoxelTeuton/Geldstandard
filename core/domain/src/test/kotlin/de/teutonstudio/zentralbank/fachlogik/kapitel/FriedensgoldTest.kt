package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FriedensgoldTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val e=KartenEcke(0,0)
    private val feld=angrenzendeFelder(e).first()
    private val abgabe=Goldauflage(b,2,2)
    private val angebot=Auftrag(FRIEDENSANGEBOT,partner=b,goldauflage=abgabe)
    private val ende=Auftrag(ENDE)
    private fun start(standard: Standard=Standard.ROHSTOFF, gold: Int=4, bank: Int=0,
                      voll: Boolean=false, reich: Reich=Reich()): SpielZustand {
        val hex=KartenHexagon(radius=6)
        val welt=Spielkarte(id="test",name="Land",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val bauten=listOf(Bau(1,a,BAHNHOF,ecke=KartenEcke(8,0),lager=if (voll) mapOf(LEHM to 20) else emptyMap()),
            Bau(2,b,BAHNHOF,ecke=e,lager=mapOf(GOLD to gold)),
            Bau(3,b,GESCHAEFTSBANK,feld=feld,einlagen=mapOf(b to bank)))
        val k=Kapitelstand(standard,reiche=mapOf(a to Reich(),b to reich),bauten=bauten,nummer=4,kriege=listOf(Krieg(a,b)))
        return SpielZustand(spieler=listOf(Spieler(a,"A"),Spieler(b,"B")),aktiverSpieler=a,
            zugStatus=ZugStatus(1,a,ZugPhase.Zug),karte=welt,kapitel=k)
    }
    private fun SpielZustand.buche(a: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(a))
        val e=schritt.ereignisse.single()
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,e))
        val k=schritt.zustand.kapitel!!
        assertEquals(k,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),k)))
        return schritt.zustand
    }
    private fun SpielZustand.vertrag(a: Auftrag=angebot): SpielZustand {
        val z=buche(a).buche(ende)
        return z.buche(z.kapitel!!.vertraege.single().antwort(true))
    }
    @Test fun nurBeiAnnahmeUndGenauZweiRatenEinschliesslichTresor() {
        for (standard in listOf(Standard.ROHSTOFF,Standard.GOLDSTANDARD)) {
            val z=start(standard,1,3).buche(angebot).buche(ende)
            val v=z.kapitel!!.vertraege.single()
            assertTrue(z.buche(v.antwort(false)).kapitel!!.lieferungen.isEmpty())
            assertThrows(IllegalArgumentException::class.java) { z.buche(v.antwort(true).copy(goldauflage=null)) }
            val frieden=z.buche(v.antwort(true))
            assertFalse(frieden.kapitel!!.feinde(a,b))
            assertEquals(2,frieden.kapitelZugplan().goldraten[v.id])
            val eins=frieden.buche(ende)
            assertEquals(2L,eins.kapitel!!.goldvorrat(a))
            assertEquals(2,eins.kapitel!!.bau(3).einlagen[b])
            assertEquals(1,eins.kapitel!!.lieferungen.single().rest)
            val zwei=eins.buche(ende).buche(ende).kapitel!!
            assertTrue(zwei.lieferungen.isEmpty())
            assertEquals(4L,zwei.goldvorrat(a))
            assertEquals(4L,zwei.spielergold())
        }
    }

    @Test fun teilzahlungUndRueckstandUeberLaufzeitDannTilgungAusFoerderung() {
        val z=start(gold=1,voll=true).vertrag().buche(ende)
        assertEquals(1,z.kapitel!!.reiche.getValue(a).ueberhang)
        assertEquals(1L,z.kapitel!!.lieferungen.single().rueckstand)
        val spaet=z.buche(Auftrag(FREIGEBEN,1,geben=LEHM,menge=4)).buche(ende).buche(ende)
        val k=spaet.kapitel!!
        assertEquals(0,k.lieferungen.single().rest)
        assertEquals(3L,k.lieferungen.single().rueckstand)
        val grube=Bau(4,b,GOLDMINE,feld=angrenzendeFelder(e).last())
        val neu=k.copy(bauten=k.bauten.map { if(it.id==2) it.copy(lager=mapOf(NAHRUNG to 2,STAMM to 2)) else it }+grube,nummer=5)
        val abbau=spaet.copy(kapitel=neu).buche(ende)
        assertEquals(2,abbau.kapitelZugplan().goldraten.values.single())
        val bezahlt=abbau.buche(ende).buche(ende).buche(ende).kapitel!!
        assertTrue(bezahlt.lieferungen.isEmpty())
        assertEquals(4L,bezahlt.goldvorrat(a))
        assertEquals(1L,bezahlt.goldvorrat(b))
    }

    @Test fun anbieterKannZahlenUndNeuerKriegBeendetLieferungen() {
        val z=start().vertrag(angebot.copy(goldauflage=abgabe.copy(zahler=a)))
        assertEquals(b,z.kapitel!!.lieferungen.single().empfaenger)
        assertEquals(0L,z.kapitel!!.faelligesGold(b))
        assertTrue(z.buche(Auftrag(KRIEG,partner=a)).kapitel!!.lieferungen.isEmpty())
    }

    @Test fun keinGoldImFiatstandardOderBeiFremdenUndUngueltigenBedingungen() {
        assertThrows(IllegalArgumentException::class.java) { start(Standard.FIAT).buche(angebot) }
        assertTrue(start(Standard.FIAT).vertrag(angebot.copy(goldauflage=null)).kapitel!!.kriege.isEmpty())
        for (rate in listOf(abgabe.copy(kg=0),abgabe.copy(runden=-1),abgabe.copy(zahler=SpielerId("C"))))
            assertThrows(IllegalArgumentException::class.java) { start().buche(angebot.copy(goldauflage=rate)) }
        assertThrows(IllegalArgumentException::class.java) { start().buche(ende.copy(goldauflage=abgabe)) }
    }

    private fun SpielZustand.mitWaren(vararg waren: Pair<Rohstoff,Int>): SpielZustand {
        val k=kapitel!!
        return copy(kapitel=k.copy(bauten=k.bauten.map { if (it.id==2) it.copy(lager=it.lager+waren) else it }))
    }

    @Test fun warenkorbOhneGoldMitTeilzahlungUndTilgungNachLaufzeit() {
        val rate=Goldauflage(b,0,2,mapOf(LEHM to 2,WOLLE to 1))
        val z=start().mitWaren(LEHM to 1,WOLLE to 2).buche(angebot.copy(goldauflage=rate)).buche(ende)
        val v=z.kapitel!!.vertraege.single()
        assertThrows(IllegalArgumentException::class.java) {
            z.buche(v.antwort(true).copy(goldauflage=rate.copy(waren=mapOf(LEHM to 1))))
        }
        val frieden=z.buche(v.antwort(true))
        assertEquals(mapOf(LEHM to 1,WOLLE to 1),frieden.kapitelZugplan().warenraten[v.id])
        val eins=frieden.buche(ende)
        assertEquals(mapOf(LEHM to 1L),eins.kapitel!!.lieferungen.single().warenrueckstand)
        val zwei=eins.buche(ende).buche(ende)
        val offen=zwei.kapitel!!.lieferungen.single()
        assertEquals(0,offen.rest)
        assertEquals(3L,offen.offen(LEHM))
        assertEquals(0L,offen.offen(WOLLE))
        val fertig=zwei.mitWaren(LEHM to 3,WOLLE to 1).buche(ende).buche(ende).kapitel!!
        assertTrue(fertig.lieferungen.isEmpty())
        assertEquals(4,fertig.bau(1).bestand(LEHM))
        assertEquals(2,fertig.bau(1).bestand(WOLLE))
        assertEquals(1,fertig.bau(2).bestand(WOLLE))
        assertEquals(4L,fertig.goldvorrat(b))
    }

    @Test fun gemischteRateBeiVollemLagerNutztWareneingangUndGoldueberhang() {
        val rate=Goldauflage(b,1,1,mapOf(LEHM to 2))
        val z=start(voll=true).mitWaren(LEHM to 2).vertrag(angebot.copy(goldauflage=rate))
        val k=z.buche(ende).kapitel!!
        assertEquals(2,k.bau(1).eingang(LEHM))
        assertEquals(0,k.bau(2).bestand(LEHM))
        assertEquals(1,k.reiche.getValue(a).ueberhang)
        assertTrue(k.lieferungen.isEmpty())
    }

    @Test fun nurVerfuegbareWarenImRohstoffstandard() {
        val rate=abgabe.copy(waren=mapOf(LEHM to 1))
        for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT))
            assertThrows(IllegalArgumentException::class.java) { start(standard).buche(angebot.copy(goldauflage=rate)) }
        for (posten in listOf(LEHM to 0,WOLLE to -1,GOLD to 1,EISEN to 1,DIESEL to 1))
            assertThrows(IllegalArgumentException::class.java) {
                start().buche(angebot.copy(goldauflage=rate.copy(waren=mapOf(posten))))
            }
    }

    @Test fun anteilNutztDurchschnittUndVorratGenauEinmal() {
        val reich=Reich(ertraege=listOf(mapOf(GOLD to 1,GETREIDE to 4),mapOf(GOLD to 3,GETREIDE to 4)))
        val z=start(gold=2,bank=2,reich=reich)
        val k=z.kapitel!!
        val kurs=Kurs(GETREIDE,Bruch.von(2),GOLD,Bruch.von(1))
        val tausch=z.copy(kapitel=k.copy(handel=Tauschbuch(kurse=listOf(kurs))))
        val last=tausch.friedenslast(abgabe)
        assertEquals(Bruch.von(6),last.ertrag)
        assertEquals(Bruch.von(4),last.goldwert)
        assertEquals(Bruch.von(100,3),last.anteil)
        val markt=start(Standard.GOLDSTANDARD,2,2,reich=reich).copy(marktpreise=mapOf(GETREIDE to Geld.cent(50)))
        assertEquals(last,markt.friedenslast(abgabe))
        assertEquals(setOf(GETREIDE),z.friedenslast(abgabe).ohneKurs)
        assertNull(start(gold=0).friedenslast(abgabe).anteil)
    }

    @Test fun fuenfZuegeOhneDoppelteZwischenprodukte() {
        val z=start(reich=Reich(ertraege=List(5) { mapOf(GOLD to it+1) })).buche(ende)
        val k=z.kapitel!!
        val bauten=k.bauten.map { if (it.id==2) it.copy(lager=mapOf(STAMM to 1)) else it }+
            Bau(4,b,ACKERBAU,feld=angrenzendeFelder(e)[1])+Bau(5,b,BRAUEREI,feld=angrenzendeFelder(e)[2])
        val ertraege=z.copy(kapitel=k.copy(bauten=bauten,nummer=6)).buche(ende).kapitel!!.reiche.getValue(b).ertraege
        assertEquals(5,ertraege.size)
        assertEquals(2,ertraege.first()[GOLD])
        assertEquals(mapOf(NAHRUNG to 1),ertraege.last())
    }
}
