package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset as Modell
import org.junit.Assert.*
import org.junit.Test

class BuchverlaufTest {
    @Test fun zugplanBehaeltBilderVonUmgebautenUndAbgerissenenGebaeuden() {
        val (stand,m)=Konfliktmotiv.BRANDSTIFTUNG.beispiel()
        val markt=Bau(2,m.von,BauteilTyp.BAHNHOF)
        val bahnhof=markt.copy(modern=true)
        val huette=Bau(5,m.von,BauteilTyp.LAGER)
        val k=requireNotNull(stand.kapitel).copy(bauten=listOf(bahnhof))
        val angriff=Kriegsereignis.Gebaeude(0,m.an,m.von,Gebaeudeangriff.ZERSTOERUNG,
            listOf(markt.titel(),huette.titel()),Fahrzeug.PANZER)
        val bericht=listOf(Berichtszeile(angriff,"",""),Berichtszeile(angriff,"",""))
        val ziele=k.berichtsziele(bericht)
        assertEquals(listOf(markt,huette),ziele)
        assertNotNull(ziele.last().planbild)
        assertNotEquals(bahnhof.planbild,ziele.first().planbild)
        val gold=Goldmeldung(m.von,6,0,Goldereignis.ERSCHOEPFT)
        val grube=k.gemeldeteGruben(listOf(gold,gold)).single()
        assertEquals(BauteilTyp.GOLDMINE,grube.typ)
        assertNotNull(grube.planbild)
        assertNull(grube.kartenziel())
    }

    @Test fun kapitelUndMehrereMeldungenEinerRundeBleibenGetrennt() {
        val (z,m)=Konfliktmotiv.PROVOZIERT.beispiel()
        val k=requireNotNull(z.kapitel)
        val tat=requireNotNull(m.brand)
        val brand=Vorfall(4,Vorfallart.SABOTAGE,listOf(tat.ziel),"Westreich")
        val unfall=Vorfall(4,Vorfallart.WERKSUNFALL,listOf(tat.ziel.copy(id=5)))
        val krieg=Konflikteintrag(4,Konfliktart.KRIEGSERKLAERUNG,m,k.bauten,1)
        val reich=Reich(vorfaelle=listOf(brand,unfall),konflikte=listOf(krieg))
        val wechsel=listOf(Wechsel(4,Standard.GOLDSTANDARD,0,50,Geld.mark(1)),
            Wechsel(12,Standard.FIAT,0,87,Geld.mark(7)))
        val stand=z.copy(kapitel=k.copy(standard=Standard.FIAT,wechsel=wechsel,reiche=k.reiche+(m.von to reich),
            bauten=emptyList()),rundenzähler=19)
        val buch=stand.buchverlauf(m.von)
        assertEquals(listOf("Bau des Münzprägers","Brandstiftung durch Westreich","Provozierter Krieg",
            "Werksunfall · ${unfall.betriebe.single().name}","Bau der Zentralbank"),buch.values.map { it.titel })
        assertEquals(wechsel,buch.values.filterIsInstance<Buchseite.Kapitel>().map { it.wechsel })
        assertEquals(wechsel,stand.buchverlauf(m.an).values.filterIsInstance<Buchseite.Kapitel>().map { it.wechsel })
        assertEquals(listOf("4","4-2"),buch.filterValues { it is Buchseite.Schaden }.keys.toList())
        assertTrue(stand.zugvorfaelle(m.von).isEmpty())
        assertTrue(stand.kriegsbericht(m.von).isEmpty())
    }

    @Test fun konfliktbeispieleZeigenJeweilsDenPassendenSchauplatz() {
        for (motiv in Konfliktmotiv.entries) {
            val (stand,m)=motiv.beispiel()
            val ort=requireNotNull(stand.schauplatz(m))
            val art=when (motiv) {
                Konfliktmotiv.BRANDSTIFTUNG -> Konfliktart.BRANDSTIFTUNG
                Konfliktmotiv.UNTERLASSEN -> Konfliktart.KRIEGSVERZICHT
                else -> Konfliktart.KRIEGSERKLAERUNG
            }
            assertEquals(motiv,Konflikteintrag(0,art,m,emptyList()).motiv)
            assertEquals(motiv==Konfliktmotiv.GRENZE,m.grenze!=null)
            val brand=motiv!=Konfliktmotiv.UNPROVOZIERT && motiv!=Konfliktmotiv.GRENZE
            assertEquals(brand,ort.feuer.isNotEmpty())
            assertEquals(brand,ort.teile.any { it.asset==Modell.BRANDRUINE })
        }
    }

    @Test fun brandruineBleibtAufBrettGlobusUndNebenAnderenVorfaellenBisZurReparatur() {
        val (stand,m)=Konfliktmotiv.BRANDSTIFTUNG.beispiel()
        val k=requireNotNull(stand.kapitel)
        val b=k.bau(3)
        val brett=stand.kapitelbrett()
        val feld=brett.feldObjekte.single { it.position==b.feld!!.zu3DPosition() }
        assertEquals(Modell.BRANDRUINE,feld.typ.modellAsset)
        assertEquals(ObjektDarstellungsZustand.ZERSTOERT,feld.typ.zustand)
        val netz=Kugelnetz.R30
        val kugelbau=b.copy(feld=netz.feld(0))
        val kugel=Spielkarte(id="kugel",name="Kugel",hexagon=KartenHexagon(radius=netz.seite,kugel=true),
            gelaendefelder=listOf(GelaendeFeld(netz.feld(0),GelaendeTyp.EBENE)))
        val globus=stand.copy(karte=kugel,kapitel=k.copy(bauten=listOf(kugelbau))).kapitelbrett()
        assertEquals(Modell.BRANDRUINE,globus.kugelObjekte().single { it.ort==kugelbau.kartenziel() }.typ.modellAsset)
        val standorte=listOf(m.brand!!.markt!!)
        val umgebung=stand.karte!!.ereignisumgebung(standorte,listOf(b))
        assertEquals(Modell.BRANDRUINE,umgebung.single().modell())
        assertEquals(Modell.SCHREINER,b.copy(abgebrannt=false,zerstoert=false).modell())
        assertNotEquals(Modell.BRANDRUINE,b.copy(abgebrannt=false).modell())
        assertTrue(brandton("Holz").red<brandton("Kalk").red)
    }
}
