package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class HandelsbuendnisTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val paar=SpielerPaar.aus(a,b)
    private val hex=KartenHexagon(radius=18)
    private val welt=Spielkarte(id="test",name="Land",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    private val markt=Bau(1,a,BAHNHOF,ecke=KartenEcke(-6,0),lager=mapOf(NAHRUNG to 5,STAMM to 3))
    private val partner=markt.copy(id=2,besitzer=b,ecke=KartenEcke(6,0))
    private val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich(),c to Reich()),nummer=100,
        bauten=listOf(markt,partner),handelsbuendnisse=setOf(paar))
    private val angebot=Auftrag(HANDELSBUENDNIS,partner=b)
    private fun start(stand: Kapitelstand=k, wer: SpielerId=a)=SpielZustand(
        spieler=stand.reiche.keys.map { Spieler(it,it.wert) },aktiverSpieler=wer,
        zugStatus=ZugStatus(1,wer,ZugPhase.Zug),karte=welt,kapitel=stand)

    private fun SpielZustand.tue(a: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(a))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }

    private fun SpielZustand.fahrt(von: Int,nach: Int,mittel: Fahrzeug=KUTSCHE,nr: Int?=null) =
        tue(Auftrag(VERBINDEN,von,nach,fahrzeug=mittel,fahrzeugNr=nr))

    @Test fun erstAnnahmeErlaubtBeidenSeitenHandelOhneBeistandOderLagerzugriff() {
        val z=start(k.copy(handelsbuendnisse=emptySet()))
        assertTrue(z.auftrag(angebot) in KapitelRegeln.aktionen(z,a))
        val offen=z.tue(angebot)
        val v=offen.kapitel!!.vertraege.single()
        assertTrue(offen.kapitelsicht(c).kapitel!!.vertraege.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { offen.tue(angebot) }
        assertThrows(IllegalArgumentException::class.java) { offen.tue(v.antwort(true)) }
        assertThrows(IllegalArgumentException::class.java) { offen.fahrt(1,2) }
        val weiter=offen.tue(Auftrag(ENDE))
        assertThrows(IllegalArgumentException::class.java) { weiter.tue(v.antwort(false)).fahrt(2,1) }
        val ja=weiter.tue(v.antwort(true))
        assertTrue(ja.kapitel!!.handelspartner(b,a))
        assertFalse(ja.kapitel.verbuendet(b,a))
        assertThrows(IllegalArgumentException::class.java) { ja.tue(v.antwort(true)) }
        assertThrows(IllegalArgumentException::class.java) { ja.fahrt(1,2) }
        assertThrows(IllegalArgumentException::class.java) { ja.tue(Auftrag(HANDELSBUENDNIS,partner=a)) }
        assertTrue(ja.kapitelZugplan().standortkosten.getValue(2).handelsrabatt.isEmpty())
        val verbunden=ja.fahrt(2,1,nr=3)
        val stand=verbunden.kapitel!!
        assertEquals(stand,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),stand)))
        assertEquals(listOf(null,null,1),stand.fahrzeugplaetze(b,KUTSCHE).map { it?.nach })
        assertEquals(listOf(null,null,null),stand.fahrzeugplaetze(a,KUTSCHE))
        assertEquals(setOf(1),stand.netz(markt))
        assertEquals(listOf(2),stand.lager(b,2).map { it.id })
        assertEquals(mapOf(NAHRUNG to 1),verbunden.kapitelZugplan().standortkosten.getValue(2).bedarf)
        val beiAnna=verbunden.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(3,beiAnna.kapitel!!.bau(2).bestand(STAMM))
        assertEquals(mapOf(STAMM to 1),beiAnna.kapitelZugplan().standortkosten.getValue(1).handelsrabatt)
        val geloest=beiAnna.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,1,2))
        assertEquals(3,geloest.kapitel!!.reiche.getValue(b).frei[KUTSCHE])
        assertEquals(marktplatzbedarf,geloest.kapitelZugplan().standortkosten.getValue(1).bedarf)
        assertEquals(1,geloest.fahrt(1,2).kapitel!!.fahrten.single().von)
    }

    @Test fun mehrereLinienSparenEinmalUndKeineInlandsverbindungReichtDenRabattWeiter() {
        val marktplatz=markt.copy(id=3,ecke=KartenEcke(-14,0))
        val steg=markt.copy(id=4,typ=HAFEN,ecke=KartenEcke(-22,0))
        val fremd=partner.copy(id=5,typ=HAFEN,ecke=KartenEcke(4,8))
        val feld=Bau(6,b,FOERSTER,feld=angrenzendeFelder(partner.ecke!!).first())
        val z=start(k.copy(bauten=k.bauten+listOf(marktplatz,steg,fremd,feld),
            reiche=k.reiche+(a to Reich(frei=mapOf(KUTSCHE to 4)))))
        assertThrows(IllegalArgumentException::class.java) { z.fahrt(1,6) }
        val mitLinien=z.fahrt(4,3).fahrt(3,1).fahrt(1,2).fahrt(1,5)
        val kosten=mitLinien.kapitelZugplan().standortkosten
        assertEquals(mapOf(STAMM to 1),kosten.getValue(1).handelsrabatt)
        assertEquals(marktplatzbedarf,kosten.getValue(3).bedarf)
        assertEquals(stegbedarf,kosten.getValue(4).bedarf)
        assertEquals(setOf(2,5),mitLinien.kapitel!!.handelsstandorte(b,welt))
        val eine=mitLinien.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,1,2))
        assertEquals(setOf(1),eine.kapitel!!.handelsstandorte(a,welt))
        assertEquals(setOf(5),eine.kapitel.handelsstandorte(b,welt))
        for (art in listOf(HANDELSBUENDNIS_ENDE,KRIEG)) {
            val ende=mitLinien.tue(Auftrag(art,partner=b)).kapitel!!
            assertFalse(ende.handelspartner(a,b))
            assertEquals(2,ende.fahrten.size)
            assertEquals(2,ende.reiche.getValue(a).frei[KUTSCHE])
            assertEquals(marktplatzbedarf,ende.standortkosten(a).getValue(1).bedarf)
        }
    }

    @Test fun ritterAufBeidenSeitenBehaltenEigeneZuleitungenBisZumMarsch() {
        val truppen=listOf(Truppe(3,a,RITTER,KartenEcke(-12,0)),Truppe(4,a,RITTER,KartenEcke(0,0)),
            Truppe(5,b,RITTER,KartenEcke(12,0)))
        val stand=k.copy(bauten=listOf(markt.copy(ecke=KartenEcke(-24,0)),partner.copy(ecke=KartenEcke(24,0))),
            truppen=truppen)
        val anna=start(stand).fahrt(1,3).fahrt(3,4)
        assertThrows(IllegalArgumentException::class.java) { anna.fahrt(4,5) }
        assertThrows(IllegalArgumentException::class.java) { anna.fahrt(4,2) }
        val beide=anna.tue(Auftrag(ENDE)).fahrt(2,5).fahrt(5,4)
        val aktiv=beide.kapitel!!
        assertEquals(setOf(1),aktiv.handelsstandorte(a,welt))
        assertEquals(setOf(2),aktiv.handelsstandorte(b,welt))
        assertEquals(1,aktiv.handelsbruecken.getValue(4).standort.id)
        assertEquals(2,aktiv.handelsbruecken.getValue(5).standort.id)
        val ab=beide.tue(Auftrag(KUTSCHENFAHRT_BEENDEN,5,4)).kapitel!!
        assertEquals(setOf(3,4,5),ab.handelsbruecken.keys)
        assertTrue(ab.handelsstandorte(a,welt).isEmpty())
        val marsch=beide.tue(Auftrag(ENDE)).tue(Auftrag(ENDE)).tue(Auftrag(MARSCH,3,ecke=KartenEcke(-10,0)))
        val danach=marsch.kapitel!!
        assertEquals(setOf(5),danach.handelsbruecken.keys)
        assertEquals(2,danach.reiche.getValue(b).frei[KUTSCHE])
        assertTrue(danach.handelsstandorte(b,welt).isEmpty())
    }

    @Test fun ausscheidenUndAbrissGebenDasFahrzeugDesPartnersFrei() {
        val zweite=partner.copy(id=3,ecke=KartenEcke(10,8))
        val z=start(k.copy(bauten=listOf(markt,partner.copy(lager=emptyMap()),zweite)))
            .fahrt(1,2,nr=3).tue(Auftrag(ENDE))
        for (auftrag in listOf(Auftrag(AUFGEBEN),Auftrag(ABRISS,2,bestaetigt=true))) {
            val stand=z.tue(auftrag).kapitel!!
            assertTrue(stand.fahrten.isEmpty())
            assertEquals(3,stand.reiche.getValue(a).frei[KUTSCHE])
            assertEquals(auftrag.vorgang==ABRISS,stand.handelspartner(a,b))
            assertEquals(marktplatzbedarf,stand.standortkosten(a).getValue(1).bedarf)
        }
    }

    @Test fun baustelleUndMehrerePartnerWirkenJeStandortNurEinmalEinschliesslichBetreuung() {
        val baustelle=partner.copy(imBau=true)
        val dritte=partner.copy(id=3,besitzer=c,ecke=KartenEcke(-6,12))
        val betriebe=KartenHexagon(markt.ecke!!,2).felder().take(10).mapIndexed { i,f ->
            Bau(10+i,a,LAGER,feld=f)
        }
        val kurse=listOf(NAHRUNG to 5L, STAMM to 1L, BRETTER to 2L).map { (w,wert) ->
            Kurs(GOLD,Bruch.von(wert),w,Bruch.von(1))
        }
        val stand=k.copy(bauten=listOf(markt,baustelle,dritte)+betriebe,handel=Tauschbuch(kurse=kurse),
            handelsbuendnisse=setOf(paar,SpielerPaar.aus(a,c)))
        val erste=start(stand).fahrt(1,2)
        assertTrue(erste.kapitelZugplan().standortkosten.getValue(1).handelsrabatt.isEmpty())
        val zweite=erste.fahrt(1,3)
        val fertig=zweite.tue(Auftrag(ENDE)).tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        for (z in listOf(zweite,fertig,fertig.tue(Auftrag(HANDELSBUENDNIS_ENDE,partner=c)))) {
            val kosten=z.kapitelZugplan().standortkosten.getValue(1)
            assertEquals(10,kosten.gebaeude)
            assertEquals(mapOf(BRETTER to 1),kosten.handelsrabatt)
            assertEquals(marktplatzbedarf,kosten.bedarf)
        }
    }

    @Test fun rabattTrifftEinViertelGenauOderDieNaechstTeurereKombination() {
        val ware=mapOf(NAHRUNG to Bruch.von(5,3), STAMM to Bruch.von(2,3))
        // 2 × 5 + 3 × 2 = 16 Drittel. Zwei Stämme treffen 4 Drittel genau.
        val exakt=Standortkosten(grossmarktplatzbedarf).mitHandelsrabatt(ware)
        assertEquals(mapOf(STAMM to 2),exakt.handelsrabatt)
        assertEquals(mapOf(STAMM to 1,NAHRUNG to 2),exakt.bedarf)
        val gemischt=Standortkosten(mapOf(NAHRUNG to 4,STAMM to 4)).mitHandelsrabatt(ware)
        assertEquals(mapOf(STAMM to 1,NAHRUNG to 1),gemischt.handelsrabatt)
        // 2 × 6 + 3 × 2 = 18. Vier wären näher, aber zu wenig.
        val aufgerundet=Standortkosten(grossmarktplatzbedarf).mitHandelsrabatt(ware+(NAHRUNG to Bruch.von(6,3)))
        assertEquals(mapOf(NAHRUNG to 1),aufgerundet.handelsrabatt)
        val kurse=listOf(Kurs(GOLD,Bruch.von(5),NAHRUNG,Bruch.von(3)),Kurs(GOLD,Bruch.von(2),STAMM,Bruch.von(3)))
        val gross=k.copy(bauten=listOf(markt.copy(typ=GROSSBAHNHOF),partner),handel=Tauschbuch(kurse=kurse))
        val z=start(gross).fahrt(1,2)
        assertEquals(exakt.bedarf,z.kapitelZugplan().standortkosten.getValue(1).bedarf)
        assertEquals(2,z.tue(Auftrag(ENDE)).kapitel!!.bau(1).bestand(STAMM))
    }

    @Test fun seewegUndSchienePruefenPartnerBlockadeUndAktuellePreise() {
        val hafen=markt.copy(typ=HAFEN,ecke=KartenEcke(-4,0))
        val ziel=hafen.copy(id=2,besitzer=b,ecke=KartenEcke(4,0))
        val kueste=welt.copy(gelaendefelder=welt.gelaendefelder.filter { it.position.zeile>=0 })
        for (modern in listOf(false,true)) {
            val mittel=if (modern) FRACHTER else SEGELBOOT
            val stand=k.copy(standard=if (modern) Standard.FIAT else Standard.ROHSTOFF,
                bauten=listOf(hafen.copy(modern=modern),ziel.copy(modern=modern)),
                reiche=k.reiche+(a to Reich(frei=mapOf(mittel to 1))))
            val z=start(stand).copy(karte=kueste).fahrt(1,2,mittel)
            val rabatt=if (modern) KOHLE else STAMM
            assertEquals(mapOf(rabatt to 1),z.kapitelZugplan().standortkosten.getValue(1).handelsrabatt)
            val neu=z.kapitel!!
            assertEquals(mapOf(rabatt to 1),neu.standortkosten(b).getValue(2).handelsrabatt)
            val kante=neu.fahrten.single().weg.first()
            val blockiert=neu.copy(kriege=listOf(Krieg(b,c)),
                truppen=listOf(Truppe(5,c,KRIEGSSCHIFF,kante.anfang,kante=kante)))
            assertTrue(blockiert.handelsstandorte(a,kueste).isEmpty())
            assertTrue(blockiert.handelsstandorte(b,kueste).isEmpty())
        }
        val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true,lager=mapOf(BRETTER to 12,STAHL to 12))
        val stand=k.copy(standard=Standard.FIAT,bauten=listOf(hbf,partner.copy(modern=true)))
        val preise=mapOf(NAHRUNG to Geld.cent(1),KOHLE to Geld.cent(3))
        val z=start(stand).copy(marktpreise=preise)
        val plan=z.schienenplan(1,partner.ecke!!)
        assertThrows(IllegalArgumentException::class.java) { start(stand.copy(handelsbuendnisse=emptySet())).tue(plan.auftrag) }
        val bahn=z.tue(plan.auftrag)
        assertEquals(mapOf(KOHLE to 1),bahn.kapitelZugplan().standortkosten.getValue(1).handelsrabatt)
        assertEquals(mapOf(NAHRUNG to 1),bahn.copy(marktpreise=mapOf(NAHRUNG to Geld.cent(3),KOHLE to Geld.cent(1)))
            .kapitelZugplan().standortkosten.getValue(1).handelsrabatt)
        assertEquals(setOf(1),bahn.kapitel!!.netz(hbf))
        assertFalse(bahn.kapitel.bau(2).schiene)
        assertTrue(bahn.tue(Auftrag(BAU_PAUSIEREN,0)).kapitelZugplan().standortkosten.getValue(1).handelsrabatt.isEmpty())
    }
}
