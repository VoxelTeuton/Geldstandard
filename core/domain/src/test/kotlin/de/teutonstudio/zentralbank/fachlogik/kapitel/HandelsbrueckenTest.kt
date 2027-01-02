package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class HandelsbrueckenTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val hex=KartenHexagon(radius=20)
    private val welt=Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val markt=Bau(1,a,BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(NAHRUNG to 5,STAMM to 2))
    private val ritter=Truppe(2,a,RITTER,KartenEcke(12,0))
    private val weiter=ritter.copy(id=3,ecke=KartenEcke(24,0))
    private val grube=Bau(4,a,GOLDMINE,feld=angrenzendeFelder(KartenEcke(20,0)).first(),grubengold=3)
    private val fern=grube.copy(id=5,feld=angrenzendeFelder(KartenEcke(32,0)).first())
    private val acker=Bau(6,a,ACKERBAU,feld=angrenzendeFelder(ritter.ecke).first())
    private val gegner=Truppe(7,b,RITTER,KartenEcke(14,0))
    private val lager=markt.copy(id=8,besitzer=b,ecke=KartenEcke(-8,0))
    private val start=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert")),
        karte=welt,aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        kapitel=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),nummer=100,
            bauten=listOf(markt,grube,fern,acker,lager),truppen=listOf(ritter,weiter,gegner),
            kriege=listOf(Krieg(a,b))))

    private fun SpielZustand.tue(auftrag: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(auftrag))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }
    private fun SpielZustand.fahrt(von: Int,nach: Int,nr: Int) =
        tue(Auftrag(VERBINDEN,von,nach,fahrzeug=KUTSCHE,fahrzeugNr=nr))

    @Test fun zweiterMarktVerbindetBeideLagerInBeidenBuchungsrichtungen() {
        val zweiter=markt.copy(id=9,ecke=KartenEcke(24,0))
        val k=start.kapitel!!
        val z=start.copy(kapitel=k.copy(bauten=k.bauten+zweiter,truppen=listOf(ritter)))
        assertThrows(IllegalArgumentException::class.java) { z.fahrt(1,9,1) }
        val erste=z.fahrt(1,2,1)
        for (verbunden in listOf(erste.fahrt(2,9,2),erste.fahrt(9,2,2))) {
            val stand=verbunden.kapitel!!
            assertEquals(setOf(1,9),stand.netz(markt))
            assertEquals(setOf(1,9),stand.netz(zweiter))
            assertEquals(markt,stand.zugang(acker))
            assertTrue(stand.istZuleitung(stand.fahrten.first()))
            assertFalse(stand.istZuleitung(stand.fahrten.last()))
            assertThrows(IllegalArgumentException::class.java) { verbunden.fahrt(9,2,3) }
            val getrennt=verbunden.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,9,2)).kapitel!!
            assertEquals(erste.kapitel!!.fahrten,getrennt.fahrten)
            assertEquals(setOf(1),getrennt.netz(markt))
            assertEquals(2,getrennt.reiche.getValue(a).frei[KUTSCHE])
            val marsch=verbunden.tue(Auftrag(MARSCH,2,ecke=KartenEcke(10,0))).kapitel!!
            assertTrue(marsch.fahrten.isEmpty())
            assertEquals(3,marsch.reiche.getValue(a).frei[KUTSCHE])
        }
    }

    @Test fun ritterketteUndZweiGetrennteZuleitungenKoennenMaerkteVerbinden() {
        val zweiter=markt.copy(id=9,ecke=KartenEcke(36,0))
        val k=start.kapitel!!
        val z=start.copy(kapitel=k.copy(bauten=k.bauten+zweiter)).fahrt(1,2,1)
        val kette=z.fahrt(2,3,2)
        assertThrows(IllegalArgumentException::class.java) { kette.fahrt(3,1,3) }
        val lang=kette.fahrt(9,3,3).kapitel!!
        assertEquals(markt,lang.handelsbruecken.getValue(3).standort)
        assertEquals(setOf(1,9),lang.netz(markt))
        val getrennt=z.fahrt(9,3,2)
        val verbunden=getrennt.fahrt(2,3,3)
        val stand=verbunden.kapitel!!
        assertEquals(setOf(1,9),stand.netz(zweiter))
        assertEquals(zweiter,stand.handelsbruecken.getValue(3).standort)
        val geladen=Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),stand))
        assertEquals(stand.handelsbruecken,geladen.handelsbruecken)
        assertEquals(getrennt.kapitel!!.fahrten,verbunden.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,2,3)).kapitel!!.fahrten)
        val abbau=verbunden.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,1,2)).kapitel!!
        assertEquals(setOf(3),abbau.handelsbruecken.keys)
        assertEquals(setOf(9),abbau.netz(zweiter))
        assertEquals(2,abbau.reiche.getValue(a).frei[KUTSCHE])
    }

    @Test fun ringUndZweiteKutscheLiefernZumMarkt() {
        assertNull(start.kapitel!!.zugang(acker))
        assertThrows(IllegalArgumentException::class.java) { start.fahrt(1,4,1) }
        assertThrows(IllegalArgumentException::class.java) { start.fahrt(2,4,1) }
        assertThrows(IllegalArgumentException::class.java) { start.fahrt(1,7,1) }
        val erste=start.fahrt(1,2,3)
        val k=erste.kapitel!!
        assertEquals(markt,k.ringOrt(acker))
        assertEquals(1,k.laufzahl(acker))
        assertNotNull(k.ringsperre(b,feld=acker.feld))
        assertEquals(0,k.fehlendeKutschenreichweite(grube))
        assertNull(k.zugang(grube))
        assertThrows(IllegalArgumentException::class.java) { erste.fahrt(2,6,1) }
        assertThrows(IllegalArgumentException::class.java) { erste.fahrt(2,4,3) }
        val beide=erste.fahrt(2,4,1)
        val stand=beide.kapitel!!
        assertEquals(markt,stand.zugang(grube))
        assertEquals(listOf(4,null,2),stand.fahrzeugplaetze(a,KUTSCHE).map { it?.nach })
        assertEquals(setOf(1),stand.netz(markt))
        assertTrue(ritter.ecke in stand.goldanschluss(welt,grube,markt).pfad)
        assertEquals(stand,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),stand)))
        assertEquals(4,beide.kapitelZugplan().bestand[GOLD])
        val ende=beide.tue(Auftrag(ENDE)).kapitel!!
        assertEquals(4,ende.bau(1).bestand(GOLD))
        assertEquals(0,ende.bau(4).grubengold)
        assertEquals(4,ende.bau(5).grubengold)
    }

    @Test fun ketteVerliertNurAbgetrennteAbschnitte() {
        val zwei=start.fahrt(1,2,3).fahrt(2,3,2)
        assertThrows(IllegalArgumentException::class.java) { zwei.fahrt(3,2,1) }
        val z=zwei.fahrt(3,5,1)
        assertEquals(markt,z.kapitel!!.zugang(fern))
        val anschluss=z.kapitel!!.goldanschluss(welt,fern,markt)
        assertEquals(listOf(ritter.ecke,weiter.ecke),anschluss.ritter)
        val text=Json.encodeToString(Goldanschluss.serializer(),anschluss)
        assertEquals(anschluss,Json.decodeFromString(Goldanschluss.serializer(),text))
        assertTrue(KapitelRegeln.aktionen(z,a).contains(z.auftrag(Auftrag(KUTSCHENFAHRT_BEENDEN,2,3))))
        for (auftrag in listOf(Auftrag(KUTSCHENFAHRT_BEENDEN,3,2),Auftrag(MARSCH,3,ecke=KartenEcke(26,0)))) {
            val k=z.tue(auftrag).kapitel!!
            assertEquals(setOf(2),k.handelsbruecken.keys)
            assertEquals(listOf(null,null,2),k.fahrzeugplaetze(a,KUTSCHE).map { it?.nach })
            assertNull(k.zugang(fern))
            assertEquals(markt.id,k.zugang(acker)?.id)
        }
        val k=z.tue(Auftrag(MARSCH,2,ecke=KartenEcke(10,0))).kapitel!!
        assertTrue(k.handelsbruecken.isEmpty())
        assertNull(k.zugang(acker))
        assertNull(k.ringsperre(b,feld=acker.feld))
        assertEquals(3,k.reiche.getValue(a).frei[KUTSCHE])
        assertTrue(k.fahrten.isEmpty())
        assertTrue(k.erinnerungen.isEmpty())
    }

    @Test fun eineSeitenlinieBleibtBeimAusfallDesZweitenRittersErhalten() {
        val z=start.fahrt(1,2,1).fahrt(2,3,2).fahrt(2,4,3)
        val stand=z.tue(Auftrag(MARSCH,3,ecke=KartenEcke(26,0))).kapitel!!
        assertEquals(listOf(2,null,4),stand.fahrzeugplaetze(a,KUTSCHE).map { it?.nach })
        assertEquals(1,stand.zugang(grube)?.id)
        assertTrue(angrenzendeFelder(ritter.ecke).all { it in stand.belegteBaufelder(b) })
    }

    @Test fun einzelmarschEinesAnderenRittersUndFehlversucheLassenDieLinieBestehen() {
        val z=start.fahrt(1,2,1).fahrt(2,4,2)
        val k=z.kapitel!!
        val gruppe=z.copy(kapitel=k.copy(truppen=k.truppen+ritter.copy(id=9)))
        val einzeln=Auftrag(MARSCH,9,ecke=KartenEcke(10,0),ritter=listOf(9))
        val danach=gruppe.tue(einzeln)
        assertEquals(k.fahrten,danach.kapitel!!.fahrten)
        assertThrows(IllegalArgumentException::class.java) {
            danach.tue(Auftrag(MARSCH,2,ecke=KartenEcke(6,0)))
        }
        assertEquals(markt.id,danach.kapitel.zugang(grube)?.id)
        val getrennt=danach.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,2,4)).kapitel!!
        assertEquals(setOf(2),getrennt.handelsbruecken.keys)
        assertNull(getrennt.zugang(grube))
        assertEquals(2,getrennt.reiche.getValue(a).frei[KUTSCHE])
    }

    @Test fun abrissDesMarktesGibtDieGesamteKetteFrei() {
        val k=start.kapitel!!
        val zweiteStadt=lager.copy(id=9,besitzer=a)
        val z=start.copy(kapitel=k.copy(bauten=listOf(markt.copy(lager=emptyMap()),zweiteStadt,fern),
            kriege=emptyList())).fahrt(1,2,1).fahrt(2,3,2).fahrt(3,5,3)
        val stand=z.tue(Auftrag(ABRISS,1,bestaetigt=true)).kapitel!!
        assertTrue(stand.handelsbruecken.isEmpty())
        assertTrue(stand.fahrten.isEmpty())
        assertEquals(3,stand.reiche.getValue(a).frei[KUTSCHE])
    }

    @Test fun schonDerAngriffTrenntDieLinieAuchWennDieWacheSiegt() {
        val z=start.fahrt(1,2,2).fahrt(2,4,3)
        val k=z.kapitel!!
        val angriff=z.copy(aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug),
            kapitel=k.copy(truppen=k.truppen+ritter.copy(id=9),bauverlauf=null))
        val nachher=angriff.tue(Auftrag(MARSCH,7,ecke=ritter.ecke)).kapitel!!
        assertTrue(ritter in nachher.truppen)
        assertTrue(nachher.fahrten.isEmpty())
        assertNull(nachher.zugang(grube))
        assertNull(nachher.zugang(acker))
        assertEquals(3,nachher.reiche.getValue(a).frei[KUTSCHE])
        assertEquals(3,nachher.reiche.getValue(b).frei[KUTSCHE])
    }
}
