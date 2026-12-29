package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset
import de.teutonstudio.zentralbank.spielbrett.*
import org.junit.Assert.*
import org.junit.Test

class KriegslandschaftTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val start=Bau(1,a,BAHNHOF,ecke=KartenEcke(-12,0))
    private val ziel=Bau(2,b,BAHNHOF,ecke=KartenEcke(12,0))
    private val hex=KartenHexagon(radius=16)
    private val z=SpielZustand(spieler=listOf(a,b,c).map { Spieler(it,it.wert) },
        karte=Spielkarte(id="test",name="Land",hexagon=hex,gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) }),
        kapitel=Kapitelstand(bauten=listOf(start,ziel),reiche=listOf(a,b,c).associateWith { Reich() }))

    @Test fun getrennteMaerkteBehaltenInSechsRichtungenGenauEinePhantomreihe() {
        val ursprung=KartenEcke(0,0)
        var fern=KartenEcke(24,0)
        repeat(6) {
            val a=KartenHexagon(ursprung,2).felder().toSet()
            val b=KartenHexagon(fern,3).felder().toSet()
            val raster=Ereignisraster(listOf(a,b))
            assertEquals(a+b,raster.felder)
            assertFalse(raster.phantom.isEmpty())
            val links=a.flatMap { it.ecken() }.map(raster::punkt)
            val rechts=b.flatMap { it.ecken() }.map(raster::punkt)
            assertEquals(GRUNDDREIECK_SEITENLAENGE,links.minOf { x -> rechts.minOf { y ->
                kotlin.math.hypot(x.x-y.x,x.z-y.z)
            } },.001f)
            fern=KartenEcke((fern.x-3*fern.y/2)/2,fern.x+fern.y/2)
        }
    }

    @Test fun diagonalerBrandwegZeigtDieAusgelassenenKantenUndNordenBleibtOben() {
        val von=KartenEcke(-15,-6)
        val bis=KartenEcke(-63,26)
        val pfad=listOf(von,KartenEcke(-16,-4))+
            (-18 downTo -32 step 2).map { KartenEcke(it,-4) }+
            (1..13).map { KartenEcke(-32-it,-4+it*2) }+
            (-47 downTo -61 step 2).map { KartenEcke(it,22) }+KartenEcke(-62,24)
        val aussen=start.copy(ecke=von)
        val innen=ziel.copy(ecke=bis)
        val nord=KartenHexagon(von,2).felder().minBy { f -> f.ecken().sumOf { it.y } }
        val feld=Bau(3,b,ACKERBAU,feld=angrenzendeFelder(KartenKante.zwischen(pfad.last(),bis)).first())
        val brauerei=Bau(4,a,BRAUEREI,feld=nord)
        val tat=Brandort(Brandweg(aussen,pfad),innen,feld,listOf(3))
        val stand=z.copy(kapitel=z.kapitel!!.copy(bauten=listOf(aussen,innen,feld,brauerei)))
        val p=requireNotNull(stand.schauplatz(Kriegsmeldung(b,a,Kriegsanlass.BRAND,brand=tat)))
        assertEquals(31,pfad.lastIndex)
        assertTrue(p.verkuerzt)
        // Zwei Schritte am Start, einer am Ziel. Die letzte Linie zur Feldmitte zählt nicht mit.
        val u=requireNotNull(p.uebergang)
        assertEquals(28,u.kanten)
        assertEquals(GRUNDDREIECK_SEITENLAENGE,kotlin.math.hypot(u.von.x-u.bis.x,u.von.z-u.bis.z),.001f)
        assertTrue(p.weg.zipWithNext().contains(u.von to u.bis))
        val startpunkt=p.teile[0].ort
        val oben=p.teile.single { it.asset==SpielbrettModellAsset.BRAUEREI }.ort
        val soll=KartenOrt.Feld(nord).brettPunkt(von)
        assertTrue(oben.z<startpunkt.z)
        assertEquals(soll.x,oben.x-startpunkt.x,.001f)
        assertEquals(soll.z,oben.z-startpunkt.z,.001f)
    }

    @Test fun wegBleibtAuchBeiEckkontaktAufDenDreiecken() {
        val links=start.copy(ecke=KartenEcke(0,0))
        val rechts=ziel.copy(ecke=KartenEcke(16,0))
        val feld=Bau(3,b,BRAUEREI,feld=angrenzendeFelder(KartenEcke(14,0)).first())
        val pfad=listOf(KartenEcke(0,0))+(1..13 step 2).map { KartenEcke(it,2) }+KartenEcke(14,0)
        val tat=Brandort(Brandweg(links,pfad),rechts,feld,listOf(3))
        val stand=z.copy(kapitel=z.kapitel!!.copy(bauten=listOf(links,rechts,feld)))
        val p=stand.schauplatz(Kriegsmeldung(b,a,Kriegsanlass.BRAND,brand=tat))!!
        val u=requireNotNull(p.uebergang)
        assertEquals(5,u.kanten)
        assertTrue(p.weg.zipWithNext().contains(u.von to u.bis))
        assertTrue(p.teile.any { it.boden!=null && it.asset==SpielbrettModellAsset.GELAENDE_EBENE })
    }

    @Test fun entfernteMaerkteFuehrenZurWarnungUndDieBeteiligtenBehaltenIhreRollen() {
        val grund=z.kriegserklaerung(a,b)
        assertTrue(z.kriegstext(grund,true).contains("kein Kriegsgrund"))
        assertTrue(z.kriegstext(grund,false).contains("ohne Kriegsgrund"))
        val hilfe=grund.copy(an=c,anlass=Kriegsanlass.BEISTAND,partner=b)
        val text=z.kriegstext(hilfe,false)
        assertTrue(text.contains("B (Verteidiger)") && text.contains("A (Aggressor)"))
        val szene=requireNotNull(z.schauplatz(hilfe))
        assertEquals(ziel,szene.rechts)
        assertTrue(szene.truppen.isEmpty())
    }

    @Test fun friedlichesAbfangenNenntBeidenReichenDenPyromanenOhneKriegsdialog() {
        val meldung=Kriegsereignis.Abgefangen(1,a,b,23,KartenEcke(4,0))
        val k=z.kapitel!!
        val stand=z.copy(kapitel=k.copy(reiche=k.reiche.mapValues { (_,r) -> r.copy(kriegsbericht=listOf(meldung)) }))
        for (ich in listOf(a,b)) {
            val bericht=stand.kriegsbericht(ich)
            assertEquals("Pyromanenabwehr",bericht.berichtstitel())
            val zeile=bericht.single()
            assertEquals("Pyromane abgefangen",zeile.titel)
            assertTrue(zeile.text.contains(if (ich==a) "Du hast den Pyromanen № 23 von B" else "A hat deinen Pyromanen № 23"))
            assertTrue(zeile.text.contains("kein Krieg"))
            assertFalse(zeile.reaktion)
            assertNull(zeile.szene)
        }
    }

    @Test fun ausgebliebeneEskalationNenntDasBetroffeneReichUndBietetKeineKriegserklaerungAn() {
        val k=z.kapitel!!
        val meldung=Kriegsereignis.Diplomatie(1,b,a,Kriegsverlauf.KEINE_ESKALATION)
        val stand=z.copy(kapitel=k.copy(reiche=k.reiche+(a to Reich(kriegsbericht=listOf(meldung)))))
        val zeile=stand.kriegsbericht(a).single()
        assertEquals("Provokation hat nicht zur Eskalation geführt",zeile.titel)
        assertEquals("B hat dir nach der Brandstiftung durch deinen Pyromanen keinen Krieg erklärt.",zeile.text)
        assertFalse(zeile.reaktion)
        assertNull(zeile.szene)
    }

    @Test fun tatortAusserhalbDesRingsBleibtTrotzVerkuerzungMitWacheSichtbar() {
        val ort=KartenEcke(0,0)
        val brauerei=Bau(3,b,BRAUEREI,feld=angrenzendeFelder(ort).first())
        val weg=Brandweg(start,(-12..0 step 2).map { KartenEcke(it,0) })
        val tat=Brandort(weg,ziel,brauerei,listOf(3))
        val meldung=Kriegsmeldung(b,a,Kriegsanlass.BRAND,brand=tat)
        val wache=Truppe(4,b,Fahrzeug.RITTER,ort)
        val stand=z.copy(kapitel=z.kapitel!!.copy(truppen=listOf(wache)))
        val szene=requireNotNull(stand.schauplatz(meldung))
        assertTrue(szene.verkuerzt)
        assertEquals(listOf(wache),szene.truppen)
        assertEquals(listOf(szene.weg.last()),szene.feuer)
        assertEquals(szene.weg.last(),szene.teile.single { it.asset==SpielbrettModellAsset.BRAUEREI }.ort)
        assertTrue(stand.kriegstext(meldung,true).contains("an deiner Brauerei № 3"))
        assertEquals("A hat deine Brauerei № 3 niedergebrannt.",stand.brandtext(meldung))
        val werk=brauerei.copy(typ=STAHLFABRIK)
        assertEquals("A hat dein Stahlwerk № 3 niedergebrannt.",stand.brandtext(meldung.copy(brand=tat.copy(ziel=werk))))
    }

    @Test fun ueberlappendeMaerkteTeilenBodenUndTruppen() {
        val wache=Truppe(3,b,Fahrzeug.RITTER,KartenEcke(-8,0))
        val k=z.kapitel!!.copy(bauten=listOf(start,ziel.copy(ecke=KartenEcke(-6,0))),truppen=listOf(wache))
        val stand=z.copy(kapitel=k)
        val meldung=stand.kriegserklaerung(a,b)
        val szene=requireNotNull(stand.schauplatz(meldung))
        val felder=szene.teile.filter { it.asset==SpielbrettModellAsset.GELAENDE_EBENE }
        val streit=meldung.grenze!!.umstritten
        assertEquals(48-streit.size,felder.size)
        assertEquals(streit.size,felder.count { it.boden!=null })
        assertEquals(1,szene.teile.count { it.asset==SpielbrettModellAsset.RITTER })
    }
}
