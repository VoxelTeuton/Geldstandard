package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class MuenzamtTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val rein=Praegung(10)
    private val halb=Praegung(11,5000)

    @Test fun kaufkraftUndAltePraegungenBleibenErhalten() {
        val start=mapOf(BRETTER to Geld.mark(2),ZIEGEL to Geld.mark(1))
        val buch=Tauschbuch(volumen=mapOf(BRETTER to 1L,ZIEGEL to 2L),startpreise=start)
        val neu=start+(BRETTER to Geld.mark(6))
        val amt=Muenzamt(listOf(rein)).folgerunde(11,buch,neu)
        assertEquals(listOf(rein,halb),amt.praegungen)
        assertNotEquals(rein.muster,halb.muster)
        assertEquals(Geld.mark(4),rein.ausbeute(4*MG_PRO_KG))
        assertEquals(Geld.mark(8),amt.aktuell.ausbeute(4*MG_PRO_KG))
        assertEquals(5000L,amt.folgerunde(12,buch,start).aktuell.mgProCent)
    }

    @Test fun geteilterAuftragMitRestErhaeltJedesMilligramm() {
        val p=Praegung(2,7341)
        val stuecke=Geldbeutel().praegen(p,1).praegen(p,2)
        assertEquals(Geldbeutel().praegen(p,3),stuecke)
        assertEquals(3*MG_PRO_KG,p.feingold(stuecke.wert())+stuecke.restMg)
    }

    private fun start(): SpielZustand {
        val hex=KartenHexagon(radius=14)
        val karte=Spielkarte(id="bank",name="Bank",hexagon=hex,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val ort=KartenEcke(0,0)
        val lager=mapOf(GOLD to 4,NAHRUNG to 5,KOHLE to 5,BRETTER to 3,ZIEGEL to 3)
        val preise=(grundwaren+GOLD).associateWith { Geld.mark(1) }
        val buch=Tauschbuch(startpreise=preise,volumen=mapOf(KOHLE to 1L))
        val bauten=listOf(
            Bau(1,a,HAUPTBAHNHOF,ecke=ort,modern=true,lager=lager),
            Bau(2,b,HAUPTBAHNHOF,ecke=KartenEcke(18,0),modern=true,lager=lager-GOLD),
            Bau(4,a,HAFEN,ecke=KartenEcke(9,0),lager=mapOf(STAMM to 8))
        )
        return SpielZustand(karte=karte,spieler=listOf(Spieler(a,"A"),Spieler(b,"B")),rundenzähler=10,
            spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null,
            aktiverSpieler=a,zugStatus=ZugStatus(20,a,ZugPhase.Zug),marktpreise=preise,
            kapitel=Kapitelstand(Standard.GOLDSTANDARD,mapOf(a to Reich(),b to Reich()),bauten,
                handel=buch,muenzamt=Muenzamt(listOf(rein)),nummer=5))
    }

    private fun SpielZustand.tue(auftrag: Auftrag): SpielZustand {
        val ergebnis=KapitelRegeln.schritt(this,auftrag(auftrag))
        assertEquals(ergebnis.zustand,KapitelRegeln.anwenden(this,ergebnis.ereignisse.single()))
        return ergebnis.zustand
    }

    private fun SpielZustand.bankbau(): Auftrag {
        val ort=kapitel!!.bau(1).ecke!!
        val feld=KartenHexagon(ort,4).felder().first { karte!!.geeignet(GESCHAEFTSBANK,it) }
        return Auftrag(BAU,bau=GESCHAEFTSBANK,feld=feld)
    }

    @Test fun bankbauErstAbGoldUndAlteBuchungenBleibenLesbar() {
        val z=start()
        val roh=z.copy(kapitel=z.kapitel!!.copy(standard=Standard.ROHSTOFF,muenzamt=null))
        val bau=roh.bankbau()
        assertFalse(roh.kapitel!!.betriebFreigegeben(GESCHAEFTSBANK))
        assertThrows(IllegalArgumentException::class.java) { roh.tue(bau) }
        val pausiert=roh.kapitel!!.reiche.getValue(a).copy(pausierteBauten=listOf(bau))
        val offen=roh.copy(kapitel=roh.kapitel!!.copy(reiche=roh.kapitel!!.reiche+(a to pausiert)))
        assertThrows(IllegalArgumentException::class.java) { offen.tue(Auftrag(BAU_FORTSETZEN,0)) }
        val alt=de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht(a,20,bau)
        val frueher=KapitelRegeln.anwenden(roh,alt)
        val einlage=Auftrag(EINLAGERN,5)
        assertThrows(IllegalArgumentException::class.java) { frueher.tue(einlage) }
        val gespeichert=KapitelRegeln.anwenden(frueher,alt.copy(buchung=einlage))
        assertEquals(1,gespeichert.kapitel!!.bau(5).einlagen[a])
        assertEquals(0,gespeichert.tue(Auftrag(AUSLAGERN,5)).kapitel!!.bau(5).einlagen[a])
    }

    @Test fun praegungMitAbhaengigemImportNimmtAuchAuslandskontoUndHandelsbuchZurueck() {
        val anfang=start()
        val geld=anfang.tue(Auftrag(PRAEGEN,menge=4))
        val kauf=geld.tue(Auftrag(IMPORT,4,geben=KOHLE))
        val v=kauf.planvorschau(PLAN_ENTFERNEN,0)
        assertEquals(v,kauf.kapitelsicht(a).planvorschau(PLAN_ENTFERNEN,0))
        assertEquals(IMPORT,v.folgen.single().auftrag.vorgang)
        val neu=kauf.tue(v.befehl)
        assertEquals(anfang.kapitel,neu.kapitel!!.copy(bauverlauf=null))
        assertEquals(anfang.auslandskonto,neu.auslandskonto)
        assertEquals(anfang.spieler.first().geldkonto,neu.spieler.first().geldkonto)
        assertEquals(geld,kauf.tue(kauf.planvorschau(PLAN_ENTFERNEN,1).befehl))
    }

    @Test fun importDirektbauSchmelzenUndNeupraegungBisFiat() {
        val start=start()
        val z=start.tue(Auftrag(PRAEGEN,menge=4))
        val schmelzen=Auftrag(SCHMELZEN,5,ziel=10,betrag=Geld.mark(2))
        assertThrows(IllegalArgumentException::class.java) { z.tue(schmelzen) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(EINLOESEN)) }
        assertThrows(IllegalArgumentException::class.java) { z.tue(Auftrag(PRAEGEN)) }
        val bezahlt=z.tue(Auftrag(IMPORT,4,geben=KOHLE))
        assertEquals(Goldanteil(1_300_000,4_000_000),bezahlt.kapitel!!.goldanteil())
        assertFalse(bezahlt.fiatausblick()!!.bereit)
        val folge=bezahlt.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(Geld.cent(108),folge.marktpreise[KOHLE])
        val p=folge.kapitel!!.muenzamt!!.aktuell
        assertEquals(9259L,p.mgProCent)
        val bank=folge.tue(folge.bankbau())
        val kipper=bank.kapitel!!.bau(5)
        assertEquals("Kipper & Wigger",kipper.name)
        assertFalse(kipper.modern)
        assertEquals(holzbau,kipper.baukosten())
        val pause=bank.tue(Auftrag(BAU_PAUSIEREN,0))
        assertTrue(pause.kapitel!!.kipper(a).isEmpty())
        val fortgesetzt=pause.tue(Auftrag(BAU_FORTSETZEN,0))
        assertEquals(kipper.feld,fortgesetzt.kapitel!!.kipper(a).single().feld)
        assertThrows(IllegalArgumentException::class.java) { bank.tue(Auftrag(RENOVIEREN,5)) }
        assertThrows(IllegalArgumentException::class.java) { bank.tue(Auftrag(EINLAGERN,5)) }
        val gold=bank.tue(schmelzen)
        assertEquals(2,gold.spieler.first().rohstoffe[GOLD])
        val neu=gold.tue(Auftrag(PRAEGEN,menge=2))
        assertEquals(Geld.cent(286),neu.spieler.first().geldkonto)
        assertEquals(Geld.cent(70),neu.kapitel!!.muenzamt!!.beutel(a).bestand(10))
        assertThrows(IllegalArgumentException::class.java) { neu.tue(schmelzen) }
        val json=Json.encodeToString(SpielZustand.serializer(),neu)
        val geladen=Json.decodeFromString(SpielZustand.serializer(),json)
        assertEquals(neu,geladen)
        val kauf=geladen.tue(Auftrag(IMPORT,4,geben=KOHLE))
        assertEquals(1_300_000+141*9259L,kauf.kapitel!!.goldanteil().auslandMg)
        assertTrue(kauf.fiatausblick()!!.bereit)
        val reform=kauf.tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(Standard.FIAT,reform.kapitel!!.standard)
        assertNull(reform.kapitel!!.muenzamt)
        val filiale=reform.kapitel!!.bau(5)
        assertEquals("Geschäftsbank",filiale.name)
        assertEquals(kipper.feld,filiale.feld)
        assertTrue(filiale.modern && !filiale.kipper)
        assertEquals(GESCHAEFTSBANK.kosten,filiale.baukosten())
        assertFalse(reform.kapitel!!.neubau(6,a,GESCHAEFTSBANK).primitiveBank)
        assertEquals(kauf.spieler.first().geldkonto,reform.spieler.first().geldkonto)
        assertThrows(IllegalArgumentException::class.java) { reform.tue(schmelzen) }
    }

    @Test fun gemischteZahlungenUndRueckfluss() {
        val beutel=Geldbeutel().praegen(rein,1).praegen(halb,1)
        val amt=Muenzamt(listOf(rein,halb),mapOf(a to beutel))
        val (neu,mg)=amt.zahlen(a,b,Geld.cent(250))
        assertEquals(1_500_000L,mg)
        assertEquals(Geld.cent(50),neu.beutel(a).bestand(10))
        assertEquals(Geld.mark(2),neu.beutel(b).bestand(11))
        val z=start().tue(Auftrag(PRAEGEN,menge=4))
            .tue(Auftrag(IMPORT,4,geben=KOHLE)).tue(Auftrag(EXPORT,4,geben=KOHLE))
        assertEquals(Goldanteil(600_000,4_000_000),z.kapitel!!.goldanteil())
        assertEquals(Geld.cent(340),z.spieler.first().geldkonto)
        assertEquals(listOf(
            KapitelHandelsbeleg(10,20,Standard.GOLDSTANDARD,a,nehmen=KOHLE,gegenmenge=1,betrag=Geld.cent(130),ort=4),
            KapitelHandelsbeleg(10,20,Standard.GOLDSTANDARD,a,geben=KOHLE,menge=1,betrag=Geld.cent(70),ort=4)
        ),z.kapitelsicht(a).kapitel!!.handelsarchiv)
        assertTrue(z.kapitelsicht(b).kapitel!!.handelsarchiv.isEmpty())
    }

    @Test fun privateAnleiheAbGoldUndBankErstAbFiat() {
        val angebot=Auftrag(ANLEIHE,partner=a,betrag=Geld.mark(1),laufzeit=3,zinsBp=500)
        val roh=start().let { it.copy(kapitel=it.kapitel!!.copy(standard=Standard.ROHSTOFF,muenzamt=null)) }
        assertThrows(IllegalArgumentException::class.java) { roh.tue(angebot.copy(partner=b)) }
        val z=start().tue(Auftrag(PRAEGEN,menge=4))
        val bank=angebot.copy(id=3,ziel=1,partner=null,bestaetigt=true)
        assertThrows(IllegalArgumentException::class.java) { z.tue(bank) }
        val offen=z.tue(Auftrag(ENDE)).tue(angebot)
        assertTrue(offen.kapitel!!.schulden.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { offen.tue(Auftrag(ANNEHMEN,5)) }
        val gekauft=offen.tue(Auftrag(ENDE)).tue(Auftrag(ANNEHMEN,5))
        val k=gekauft.kapitel!!
        val vertrag=k.schulden.single()
        assertEquals(b,vertrag.von)
        assertEquals(a,vertrag.an)
        assertNull(vertrag.bank)
        assertEquals(Geld.cent(105),vertrag.tilgungsbetrag(gekauft.rundenzähler))
        assertEquals(Geld.mark(1),k.muenzamt!!.beutel(b).bestand(10))
        assertEquals(Geld.mark(3),k.muenzamt!!.beutel(a).bestand(10))
        assertEquals(z.kapitel!!.goldanteil(),k.goldanteil())
        val fiat=gekauft.tue(Auftrag(IMPORT,4,geben=KOHLE,menge=2)).tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        assertEquals(Standard.FIAT,fiat.kapitel!!.standard)
        assertEquals(vertrag,fiat.kapitel!!.schulden.single())
        assertEquals(Standard.GOLDSTANDARD,fiat.kapitel!!.anleihenarchiv(a).single().ausgabe!!.standard)
        assertEquals(Standard.GOLDSTANDARD,fiat.kapitel!!.handelsarchiv.single().standard)
        assertEquals(Geld.mark(1),fiat.spieler.last().geldkonto)
    }

    @Test fun fehlendeZinsenBlockierenKeineGoldrundeUndSpaetereTilgungUebertraegtPraegungen() {
        val z=start().tue(Auftrag(PRAEGEN,menge=4)).tue(Auftrag(ENDE))
            .tue(Auftrag(ANLEIHE,betrag=Geld.mark(1),laufzeit=1,zinsBp=500))
            .tue(Auftrag(ENDE)).tue(Auftrag(ANNEHMEN,5))
        fun SpielZustand.weiter()=tue(Auftrag(ENDE)).tue(Auftrag(ENDE))
        val knapp=z.weiter().weiter().weiter()
        assertTrue(knapp.kapitel!!.schulden.single().inVerzug)
        assertEquals(1,knapp.kapitel!!.reiche.getValue(b).zahlungsausfaelle)
        val bezahlt=knapp.tue(Auftrag(KREDIT,betrag=Geld.cent(5),laufzeit=3))
            .tue(Auftrag(ENDE)).tue(Auftrag(ANNEHMEN,7)).tue(Auftrag(ENDE))
        assertEquals(Geld.cent(5),bezahlt.kapitel!!.schulden.single().betrag)
        assertEquals(Geld.mark(4),bezahlt.kapitel!!.muenzamt!!.beutel(a).bestand(10))
        assertEquals(Geld.NULL,bezahlt.spieler.last().geldkonto)
    }

    @Test fun schwelleOhneRundungsfehler() {
        assertFalse(Goldanteil(0,0).bereit)
        assertFalse(Goldanteil(499_999,MG_PRO_KG).bereit)
        assertTrue(Goldanteil(500_000,MG_PRO_KG).bereit)
        assertTrue(Goldanteil(500_001,MG_PRO_KG).bereit)
    }
}
