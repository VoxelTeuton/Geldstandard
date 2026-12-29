package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class SchuldenregisterTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val ids=listOf(a,b,c)
    private val e=KartenEcke(0,0)
    private val bank=Bau(2,a,GESCHAEFTSBANK,feld=angrenzendeFelder(e).first(),modern=true)
    private val bauten=listOf(Bau(1,a,HAUPTBAHNHOF,ecke=e,modern=true),bank,
        bank.copy(id=3,feld=angrenzendeFelder(e).last()),Bau(4,b,BAHNHOF,ecke=KartenEcke(8,0),modern=true),
        Bau(5,c,BAHNHOF,ecke=KartenEcke(16,0),modern=true))
    private fun start(schulden: List<Schuld> = emptyList(), konto: Geld = Geld.mark(1000),
                      ertrag: Int = 5, gebaeude: List<Bau> = bauten): SpielZustand {
        val k=Kapitelstand(Standard.FIAT,bauten=gebaeude,nummer=30,schulden=schulden,
            reiche=ids.associateWith { Reich(ertraege=List(5) { mapOf(BRETTER to ertrag) }) })
        return SpielZustand(spieler=ids.map { Spieler(it,it.wert,geldkonto=konto) },
            aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
            marktpreise=Rohstoff.entries.associateWith { Geld.mark(200) },
            karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=20)),kapitel=k)
    }

    private fun SpielZustand.buche(x: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(x))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }
    private fun SpielZustand.weiter() = ids.fold(this) { z,_ -> z.buche(Auftrag(ENDE)) }
    private fun SpielZustand.konto() = spieler.first { it.id==a }.geldkonto

    @Test fun privateAnleiheBleibtNachTilgungFuerBeideSeitenErhalten() {
        val angebot=Auftrag(ANLEIHE,partner=b,betrag=Geld.mark(100),laufzeit=3,zinsBp=500)
        val offen=start().buche(angebot)
        assertTrue(offen.kapitel!!.anleihenarchiv(a).isEmpty())
        val gekauft=offen.buche(Auftrag(ENDE)).buche(Auftrag(ANNEHMEN,30))
        val papier=gekauft.kapitel!!.anleihenarchiv(b).single()
        assertEquals(a,papier.von)
        assertEquals(b,papier.an)
        assertTrue(gekauft.kapitel!!.handelsarchiv.isEmpty())
        val bezahlt=gekauft.buche(Auftrag(ENDE)).buche(Auftrag(ENDE)).buche(Auftrag(TILGEN,papier.id))
        assertTrue(bezahlt.kapitel!!.schulden.isEmpty())
        for (wer in listOf(a,b)) {
            val vertrag=bezahlt.kapitelsicht(wer).kapitel!!.anleihenarchiv(wer).single()
            assertEquals(AnleiheZahlung(bezahlt.rundenzähler,Standard.FIAT,Geld.mark(105),tilgung=true),
                vertrag.ausgabe!!.zahlungen.single())
        }
        assertTrue(bezahlt.kapitelsicht(c).kapitel!!.getilgteAnleihen.isEmpty())
    }

    @Test fun alleGlaeubigerTeilenEineGrenzeUndNeueSchuldenZaehlenSofort() {
        val privat=Schuld(10,a,b,10,Geld.mark(400),false,0)
        val filialkredit=Schuld(11,a,null,10,Geld.mark(300),false,0,3,1)
        val z=start(listOf(privat,filialkredit))
        val r=z.schuldenregister(a)
        assertEquals(Geld.mark(2000),r.basis.marktwert)
        assertEquals(Geld.mark(700),r.gesamt)
        assertEquals(Geld.mark(100),r.spielraum)
        val angebot=z.bankangebot(2,1,Geld.mark(100),5)
        assertEquals(450,angebot.auftrag.zinsBp)
        assertNull(angebot.ablehnung)
        assertThrows(IllegalArgumentException::class.java) {
            z.buche(angebot.auftrag.copy(betrag=Geld.cent(10001)))
        }
        val neu=z.buche(angebot.auftrag)
        assertEquals(Geld.NULL,neu.bankangebot(3,2,Geld.cent(1),5).maximum)
        assertEquals(Geld.mark(2000),neu.schuldenregister(a).basis.marktwert)
        assertTrue(neu.kapitelsicht(c).kapitel!!.schulden.isEmpty())
        assertNull(neu.kapitelsicht(c).kapitel!!.reiche.getValue(a).kreditbasis)
        assertEquals(listOf(privat),neu.kapitelsicht(b).kapitel!!.schulden)
    }

    @Test fun keineFreienKonditionenUndAlteEreignisseBleibenAbspielbar() {
        val z=start().copy(leitzins=Basispunkte.prozent(2))
        val a5=z.bankangebot(2,1,Geld.mark(200),5)
        assertEquals(300,a5.auftrag.zinsBp)
        assertEquals(Geld.mark(6),a5.rundenzins)
        assertEquals(Geld.mark(230),a5.gesamt)
        val alt=a5.auftrag.copy(betrag=Geld.mark(1000000),laufzeit=10000,zinsBp=0)
        for (versuch in listOf(alt,a5.auftrag.copy(zinsBp=0),a5.auftrag.copy(betrag=Geld.cent(20001)),
            a5.auftrag.copy(laufzeit=16),a5.auftrag.copy(id=0))) {
            assertThrows(IllegalArgumentException::class.java) { z.buche(versuch) }
        }
        val historisch=KapitelRegeln.anwenden(z,SpielEreignis.KapitelGebucht(a,1,alt))
        assertNull(historisch.kapitel!!.schulden.single().naechsterZins)
        assertEquals(Geld.mark(1001000),historisch.konto())
        val neu=z.buche(a5.auftrag)
        assertEquals(350,neu.bankangebot(3,1,Geld.mark(100),5).auftrag.zinsBp)
        assertThrows(IllegalArgumentException::class.java) { neu.buche(a5.auftrag.copy(id=3)) }
    }

    @Test fun halberErtragUndVerfuegbareZinsenBegrenzenPfenniggenau() {
        val z=start(ertrag=0)
        assertEquals(Geld.NULL,z.bankangebot(2,1,Geld.cent(1),5).maximum)
        val arm=start(konto=Geld.cent(14))
        val angebot=arm.bankangebot(2,1,Geld.mark(3),5)
        assertEquals(Geld.mark(2),angebot.maximum)
        val neu=arm.buche(angebot.auftrag.copy(betrag=angebot.maximum))
        assertEquals(Geld.NULL,neu.bankangebot(3,1,Geld.cent(1),5).maximum)
        val knapp=start(ertrag=1)
        val grenze=knapp.bankangebot(2,1,Geld.mark(100),1).maximum
        assertTrue(grenze<Geld.mark(100))
        assertNull(knapp.bankangebot(2,1,grenze,1).ablehnung)
        assertNotNull(knapp.bankangebot(2,1,grenze+Geld.cent(1),1).ablehnung)
    }

    @Test fun privateVertraegeBleibenFreiAuchJenseitsDerBankgrenze() {
        val z=start()
        val angebot=Auftrag(KREDIT,partner=a,betrag=Geld.mark(900),laufzeit=9,zinsBp=0)
        val k=z.kapitel!!.copy(angebote=listOf(Gebot(9,b,9,angebot)))
        val neu=z.copy(kapitel=k).buche(Auftrag(ANNEHMEN,9))
        assertEquals(Geld.mark(1900),neu.konto())
        assertEquals(Geld.mark(900),neu.schuldenregister(a).privat)
        assertEquals(Geld.NULL,neu.bankangebot(2,1,Geld.mark(1),3).maximum)
        assertEquals(Geld.mark(1000),neu.buche(Auftrag(TILGEN,30)).konto())
        assertTrue(neu.buche(Auftrag(TILGEN,30)).kapitel!!.getilgteAnleihen.isEmpty())
    }

    @Test fun boniNurAufNettoforderungenUndOhneRekursiveSicherheiten() {
        val forderung=Schuld(9,b,a,10,Geld.mark(80),false,0)
        val gegenseitig=Schuld(10,a,b,10,Geld.mark(30),false,0)
        val fremd=Schuld(11,b,c,10,Geld.mark(120),false,0)
        val z=start(listOf(forderung,gegenseitig))
        assertEquals(Geld.mark(45),z.schuldenregister(a).basis.forderungswert)
        val belastet=start(listOf(forderung,gegenseitig,fremd))
        assertEquals(Geld.mark(25),belastet.schuldenregister(a).basis.forderungswert)
        assertEquals(belastet.schuldenregister(a),belastet.kapitelsicht(a).schuldenregister(a))
        assertFalse(fremd in belastet.kapitelsicht(a).kapitel!!.schulden)
        val nachher=belastet.buche(Auftrag(TILGEN,10))
        assertEquals(Geld.mark(25),nachher.kapitelsicht(a).schuldenregister(a).basis.forderungswert)
        assertEquals(Geld.NULL,start(listOf(forderung,fremd.copy(inVerzug=true))).schuldenregister(a).basis.forderungswert)
    }

    @Test fun ersteZahlungInFolgerundeUndVorzeitigeTilgungSpartNurKuenftigeZinsen() {
        val z=start()
        val auftrag=z.bankangebot(2,1,Geld.mark(100),5).auftrag
        val neu=z.buche(auftrag)
        assertEquals(z.konto(),neu.buche(Auftrag(TILGEN,30)).konto())
        val eins=neu.weiter()
        assertEquals(Geld.NULL,eins.bankkonto)
        assertEquals(Geld.mark(1),eins.schuldenregister(a).faellig)
        val zwei=eins.weiter()
        assertEquals(Geld.mark(1),zwei.bankkonto)
        assertEquals(Geld.mark(998),zwei.buche(Auftrag(TILGEN,30)).konto())
        val frueh=zwei.buche(Auftrag(TILGEN,30)).kapitel!!.anleihenarchiv(a).single()
        assertEquals(listOf(AnleiheZahlung(1,Standard.FIAT,Geld.mark(1),false),
            AnleiheZahlung(2,Standard.FIAT,Geld.mark(101),true)),frueh.ausgabe!!.zahlungen)
        val ende=(1..4).fold(zwei) { stand,_ -> stand.weiter() }
        assertEquals(Geld.mark(995),ende.konto())
        assertEquals(Geld.mark(105),ende.bankkonto)
        assertTrue(ende.kapitel!!.schulden.isEmpty())
        val getilgt=ende.kapitel!!.anleihenarchiv(a).single()
        assertEquals(2,getilgt.bank)
        assertEquals(1,getilgt.platz)
        assertEquals(5,getilgt.ausgabe!!.zahlungen.size)
        assertEquals(AnleiheZahlung(5,Standard.FIAT,Geld.mark(101),true),getilgt.ausgabe!!.zahlungen.last())
        assertTrue(ende.kapitelsicht(b).kapitel!!.getilgteAnleihen.isEmpty())
    }

    @Test fun ausfallBlockiertBankBisZurNachzahlungUndWirdNurEinmalGezaehlt() {
        val d=Schuld(9,a,null,5,Geld.mark(100),false,100,2,1,naechsterZins=0)
        val arm=start(listOf(d),Geld.NULL)
        val rueckstand=arm.weiter().weiter()
        assertTrue(rueckstand.schuldenregister(a).inVerzug)
        assertEquals(1,rueckstand.schuldenregister(a).ausfaelle)
        val erholt=rueckstand.copy(spieler=start().spieler).weiter()
        assertEquals(Geld.mark(3),erholt.bankkonto)
        assertFalse(erholt.schuldenregister(a).inVerzug)
        assertEquals(Bonitaet.GUT,erholt.schuldenregister(a).bonitaet)
    }

    @Test fun anschlussBegrenztDieLaufzeitUndEineRuineErhoehtDenMarktwertNicht() {
        for ((typ,dauer) in listOf(BAHNHOF to 5,HAFEN to 5,GROSSBAHNHOF to 8,GROSSHAFEN to 8,HAUPTBAHNHOF to 15)) {
            val z=start(gebaeude=bauten.map { if (it.id==1) it.copy(typ=typ) else it })
            assertNull(z.bankangebot(2,1,Geld.mark(1),dauer).ablehnung)
            assertNotNull(z.bankangebot(2,1,Geld.mark(1),dauer+1).ablehnung)
        }
        val z=start(gebaeude=bauten+bank.copy(id=8,zerstoert=true)+bank.copy(id=9,imBau=true))
        assertEquals(Geld.mark(2000),z.schuldenregister(a).basis.marktwert)
        assertEquals(Geld.NULL,z.bankangebot(9,1,Geld.mark(1),3).maximum)
    }

    @Test fun goldkreditImFiatstandardZumGoldpreisUndEinmalzins() {
        val d=Schuld(9,a,b,0,Geld.mark(2),true,500)
        val z=start(listOf(d))
        assertEquals(Geld.mark(400),z.schuldenregister(a).privat)
        assertEquals(Geld.mark(420),z.schuldenregister(a).faellig)
        val ende=z.weiter()
        assertEquals(Geld.mark(580),ende.konto())
        assertEquals(Geld.mark(1420),ende.spieler.first { it.id==b }.geldkonto)
        assertTrue(ende.kapitel!!.schulden.isEmpty())
    }
}
