package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class KapitelWirtschaftTest {
    private val ich=SpielerId("Bot")
    private val partner=SpielerId("Nachbar")
    private val mitte=KartenEcke(0,0)
    private val feld=angrenzendeFelder(mitte).first()
    private val welt=Spielkarte(id="insel",name="Insel",hexagon=KartenHexagon(radius=10),
        gelaendefelder=KartenHexagon(radius=7).felder().map { GelaendeFeld(it,if (it==feld) GelaendeTyp.GEBIRGE else GelaendeTyp.EBENE) },
        vorkommen=listOf(RohstoffVorkommen(feld,VorkommensArt.GOLD)))
    private val hbf=Bau(1,ich,HAUPTBAHNHOF,ecke=mitte,modern=true,
        lager=mapOf(BRETTER to 12,ZIEGEL to 16,NAHRUNG to 12,KOHLE to 18))
    private val hafen=Bau(2,ich,HAFEN,ecke=KartenEcke(14,0),modern=true,
        lager=mapOf(NAHRUNG to 11,KOHLE to 6,SCHWEROEL to 5,ZIEGEL to 14,DIESEL to 14))

    private fun sitzung(vararg bauten: Bau, importe: Map<Rohstoff,Long> = emptyMap(), guthaben: Geld=Geld.NULL): SpielSitzung {
        val k=Kapitelstand(Standard.FIAT,mapOf(ich to Reich(),partner to Reich()),
            bauten.toList(),nummer=20,importe=importe)
        val bestand=bauten.flatMap { it.lager.keys }.distinct().associateWith { w -> bauten.sumOf { it.bestand(w) } }
        return SpielSitzung(SpielZustand(karte=welt,kapitel=k,aktiverSpieler=ich,
            zugStatus=ZugStatus(1,ich,ZugPhase.Zug),
            marktpreise=mapOf(ZIEGEL to Geld.mark(1),NAHRUNG to Geld.mark(1),KOHLE to Geld.mark(1)),
            spieler=listOf(Spieler(ich,"Bot",rohstoffe=bestand,geldkonto=guthaben,steuerung=SpielerSteuerung.BOT),
                Spieler(partner,"Nachbar"))))
    }

    @Test fun nahrungsmangelStartetDenViehhofTrotzWollueberschuss() {
        val felder=angrenzendeFelder(mitte)
        val hof=Bau(3,ich,VIEHHOF,feld=felder[1],modern=true,pausiert=true)
        val metzger=Bau(4,ich,METZGER,feld=felder[2],modern=true)
        val ausfall=Bau(5,ich,ACKERBAU,feld=felder[3],modern=true,werksausfall=true)
        val s=sitzung(hbf.copy(lager=mapOf(KOHLE to 8,WOLLE to 30)),hof,metzger,ausfall)
        assertEquals(false,s.zustand.kapitelZugplan().versorgung[hbf.id])
        s.ueberschuesseVerwerten(ich)
        assertFalse(s.zustand.kapitel!!.bau(hof.id).pausiert)
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[hbf.id])
    }

    @Test fun raffinerieDarfDieLetzteKohleDerZentraleNichtVerbrauchen() {
        val raffinerie=Bau(3,ich,SYNTHETIK_RAFFINERIE,feld=feld,modern=true)
        val zentral=hbf.copy(lager=mapOf(KOHLE to 9,NAHRUNG to 9))
        val s=sitzung(zentral,raffinerie,hafen)
        fun rest()=s.zustand.kapitelZugplan().lagerNachPlan.single { it.id==hbf.id }.bestand(KOHLE)
        assertTrue(rest()<6)
        s.hauptbahnhofSichern(ich)
        assertEquals(6,rest())
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[hbf.id])
        val voll=sitzung(hbf.copy(lager=hbf.lager+(KOHLE to 30)),raffinerie)
        voll.hauptbahnhofSichern(ich)
        assertTrue(voll.fachEreignisse.isEmpty())
    }

    @Test fun nachStilllegungDerKutscheBrauchtDasKohlewerkWiederEinenLokalenSchreiner() {
        val felder=angrenzendeFelder(mitte)
        val s=sitzung(hbf,Bau(3,ich,FOERSTER,feld=felder[1],modern=true),
            Bau(4,ich,SYNTHETIK_KOHLEWERK,feld=felder[2],modern=true),
            Bau(5,ich,SCHREINER,feld=angrenzendeFelder(KartenEcke(12,0)).first()))
        assertNull(s.zustand.kapitel!!.zugang(s.zustand.kapitel!!.bau(5)))
        repeat(2) { s.lokaleVersorgungErgaenzen(ich,emptySet()) }
        val k=s.zustand.kapitel!!
        assertEquals(1,k.von(ich).count { it.typ==SCHREINER && k.zugang(it)?.id==hbf.id })
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[hbf.id])
    }

    @Test fun abgetrennteBrauereiWirdDurchBaeckerAnDerMuehleErsetzt() {
        val felder=angrenzendeFelder(mitte)
        val s=sitzung(hbf.copy(lager=hbf.lager-NAHRUNG),
            Bau(3,ich,ACKERBAU,feld=felder[1],modern=true),
            Bau(4,ich,WINDMUEHLE,feld=felder[2],modern=true),
            Bau(5,ich,BRAUEREI,feld=angrenzendeFelder(KartenEcke(12,0)).first()))
        assertEquals(false,s.zustand.kapitelZugplan().versorgung[hbf.id])
        s.lokaleVersorgungErgaenzen(ich,emptySet())
        val k=s.zustand.kapitel!!
        assertEquals(1,k.von(ich).count { it.typ==BAECKER && k.zugang(it)?.id==hbf.id })
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[hbf.id])
    }

    @Test fun beiKohlemangelBleibtEinSchreinerOhneKonkurrenzUmStaemmeAktiv() {
        val s=sitzung(hbf.copy(lager=hbf.lager+mapOf(STAMM to 4,KOHLE to 5)),Bau(3,ich,SCHREINER,feld=feld,modern=true))
        assertFalse(s.zustand.kapitelZugplan().rezepte[3].isNullOrEmpty())
        s.hauptbahnhofSichern(ich)
        assertTrue(s.fachEreignisse.isEmpty())
    }

    @Test fun viehhofVersorgtDenMetzgerMitFleischUndDenAnglerMitWolle() {
        val felder=angrenzendeFelder(mitte)
        val rand=KartenHexagon(mitte,hbf.radius).felder().first {
            mitte.ring(it)==hbf.radius && welt.geeignet(VIEHHOF,it)
        }
        val s=sitzung(hbf.copy(lager=hbf.lager-NAHRUNG),Bau(3,ich,VIEHHOF,feld=rand),
            Bau(4,ich,ANGLER,feld=felder[1]),Bau(5,ich,METZGER,feld=felder[2]))
        assertEquals(false,s.zustand.kapitelZugplan().versorgung[hbf.id])
        s.lokaleVersorgungErgaenzen(ich,emptySet())
        assertTrue(s.zustand.kapitel!!.bau(3).modern)
        assertEquals(true,s.zustand.kapitelZugplan().versorgung[hbf.id])
        assertEquals(1,s.fachEreignisse.filterIsInstance<KapitelGebucht>().size)
    }

    @Test fun exportNutztNurDenUeberschussImHafennetzNachVersorgung() {
        val s=sitzung(hbf,hafen)
        s.ueberschuesseVerwerten(ich)
        val aktionen=s.fachEreignisse.map { (it as KapitelGebucht).buchung }
        assertEquals(listOf(Auftrag(EXPORT,hafen.id,geben=ZIEGEL,menge=6)),aktionen)
        assertTrue(s.zustand.spieler.first().geldkonto>Geld.NULL)
        assertEquals(hbf.lager,s.zustand.kapitel!!.bau(1).lager)
        assertEquals(14,s.zustand.kapitel!!.bau(2).bestand(DIESEL))
        assertEquals(10,s.zustand.kapitelZugplan().lagerNachPlan.single { it.id==2 }.bestand(NAHRUNG))
    }

    @Test fun keinWiederverkaufVonImportenUndKeinExportUeberEinenStillgelegtenSteg() {
        val import=sitzung(hbf,hafen,importe=mapOf(ZIEGEL to 2L))
        val steg=sitzung(hbf,hafen.copy(modern=false,lager=mapOf(ZIEGEL to 14)))
        for (s in listOf(import,steg)) {
            s.ueberschuesseVerwerten(ich)
            assertTrue(s.fachEreignisse.isEmpty())
        }
    }

    @Test fun ohneAbsatzPausiertDieMineBisDieReserveAngebrochenWird() {
        val mine=Bau(3,ich,KOHLEMINE,feld=feld,modern=true)
        fun pausiert(vorrat: Int, pause: Boolean): Boolean {
            val s=sitzung(hbf.copy(lager=hbf.lager+(KOHLE to vorrat)),mine.copy(pausiert=pause))
            s.ueberschuesseVerwerten(ich)
            return s.zustand.kapitel!!.bau(mine.id).pausiert
        }
        assertTrue(pausiert(30,false))
        assertTrue(pausiert(20,true))
        assertFalse(pausiert(20,false))
        assertFalse(pausiert(10,true))
    }

    @Test fun beiZerstoerterZiegeleiOhneHafenFehlendeZiegelGegenMarkKaufen() {
        val zentral=hbf.copy(lager=hbf.lager-ZIEGEL)
        val ruine=Bau(3,ich,ZIEGELBRENNER,feld=feld,modern=true,zerstoert=true)
        val ohneGeld=sitzung(zentral,ruine)
        assertTrue(BotKoordinator(ohneGeld).schritt())
        assertTrue(ohneGeld.zustand.kapitel!!.angebote.none { it.von==ich && it.angebot.vorgang==ANGEBOT })
        val s=sitzung(zentral,ruine,guthaben=Geld.mark(2))
        assertTrue(BotKoordinator(s).schritt())
        val angebot=s.zustand.kapitel!!.angebote.single { it.von==ich }.angebot
        assertEquals(ANGEBOT,angebot.vorgang)
        assertEquals(ZIEGEL,angebot.nehmen)
        assertNull(angebot.geben)
        assertEquals(Geld.mark(1),angebot.betrag)
    }

    @Test fun investiertBeiBaustoffreserveInEineErschliessbareGrube() {
        val s=sitzung(hbf)
        s.industrieAusbauen(hbf,welt)
        val mine=s.zustand.kapitel!!.bauten.single { it.typ==GOLDMINE }
        assertEquals(feld,mine.feld)
        assertEquals(hbf.id,s.zustand.kapitel!!.zugang(mine)?.id)
        val knapp=hbf.copy(lager=hbf.lager-BRETTER)
        val ohne=sitzung(knapp)
        ohne.industrieAusbauen(knapp,welt)
        assertTrue(ohne.fachEreignisse.isEmpty())
    }

    @Test fun nettoerloesStattListenpreisEntscheidetUeberDenExport() {
        val z=sitzung(hbf,hafen).zustand
        val reform=Wechsel(1,Standard.FIAT,0,0,Geld.mark(1),startpreise=mapOf(ZIEGEL to Geld.mark(1)))
        fun export(preis: Long): Int {
            val s=SpielSitzung(z.copy(kapitel=z.kapitel!!.copy(wechsel=listOf(reform)),
                marktpreise=mapOf(ZIEGEL to Geld.cent(preis))))
            s.ueberschuesseVerwerten(ich)
            return s.fachEreignisse.map { (it as KapitelGebucht).buchung }.filter { it.vorgang==EXPORT }.sumOf { it.menge }
        }
        assertEquals(0,export(1))
        assertEquals(0,export(30))
        assertTrue(export(40) in 1..5)
        assertEquals(6,export(100))
    }

    @Test fun imKriegBleibtDerLagerausbauTrotzEntfernterRuineMoeglich() {
        val voll=hbf.copy(lager=hbf.lager+(DIESEL to 40))
        val lager=Bau(3,ich,LAGER,feld=feld,modern=true,lager=mapOf(DIESEL to 78))
        val ruine=Bau(4,ich,LEHMINE,feld=angrenzendeFelder(hafen.ecke!!).first(),modern=true,zerstoert=true)
        val werke=listOf(GESCHAEFTSBANK,STAHLFABRIK,SYNTHETIK_KOHLEWERK,SYNTHETIK_RAFFINERIE)
            .zip(KartenHexagon(mitte,3).felder().filter { it!=feld }.toList())
            .mapIndexed { i,(t,f) -> Bau(6+i,ich,t,feld=f,modern=true) }
        val z=sitzung(voll,lager,ruine,*werke.toTypedArray()).zustand
        val k=z.kapitel!!.copy(kriege=listOf(Krieg(ich,partner)),
            truppen=listOf(Truppe(5,partner,Fahrzeug.PANZER,ruine.feld!!.ecken().first())))
        val s=SpielSitzung(z.copy(kapitel=k))
        s.industrieAusbauen(voll,welt)
        assertEquals(2,s.zustand.kapitel!!.bau(3).lagerstufe)
        val bot=SpielSitzung(z.copy(kapitel=k))
        assertTrue(BotKoordinator(bot).schritt())
        assertEquals(2,bot.zustand.kapitel!!.bau(3).lagerstufe)
        val gefahr=SpielSitzung(z.copy(kapitel=k.copy(truppen=listOf(Truppe(5,partner,Fahrzeug.PANZER,mitte)))))
        gefahr.industrieAusbauen(voll,welt)
        assertEquals(1,gefahr.zustand.kapitel!!.bau(3).lagerstufe)
    }

    @Test fun bahnanschlussStopptDieStahlproduktionNichtVorDemHafenausbau() {
        val zentral=hbf.copy(lager=hbf.lager+mapOf(STAHL to 5,EISEN to 3))
        val stahl=Bau(3,ich,STAHLFABRIK,feld=feld,modern=true,pausiert=true)
        val raffinerie=Bau(4,ich,SYNTHETIK_RAFFINERIE,feld=angrenzendeFelder(mitte).last(),modern=true)
        val z=sitzung(zentral,hafen,stahl,raffinerie).zustand
        val s=SpielSitzung(z.copy(kapitel=z.kapitel!!.copy(fahrten=listOf(Fahrt(1,2,Fahrzeug.BAHN)))))
        s.hafenPlanen(zentral) { _,_,_ -> false }
        val k=s.zustand.kapitel!!
        assertFalse(k.bau(3).pausiert)
        assertEquals(1,k.reiche.getValue(ich).manuell.getValue(3).size)
        assertTrue(k.reiche.getValue(ich).manuell.getValue(4).isEmpty())
    }

    @Test fun dieselErhaeltErstDurchBezahlteLieferungEinenKurs() {
        val voll=hbf.copy(lager=hbf.lager+(DIESEL to 24))
        val nachbar=hafen.copy(besitzer=partner,lager=emptyMap())
        val z=sitzung(voll,nachbar).zustand
        fun handeln(krieg: Boolean, preis: Long): Kapitelstand {
            val kauf=Auftrag(ANGEBOT,nehmen=DIESEL,gegenmenge=4,betrag=Geld.mark(preis))
            val k=z.kapitel!!.copy(angebote=listOf(Gebot(6,partner,2,kauf)),
                kriege=if (krieg) listOf(Krieg(ich,partner)) else emptyList())
            val s=SpielSitzung(z.copy(kapitel=k,spieler=listOf(z.spieler.first(),z.spieler.last().copy(geldkonto=Geld.mark(10)))))
            s.dieselHandeln(ich,emptyMap())
            return s.zustand.kapitel!!
        }
        assertNull(handeln(true,4).handel.umsaetze[DIESEL])
        assertNull(handeln(false,1).handel.umsaetze[DIESEL])
        val k=handeln(false,4)
        assertEquals(20,k.bau(1).bestand(DIESEL))
        assertEquals(Geld.mark(1),k.handel.umsaetze.getValue(DIESEL).preis())
    }

    @Test fun kriegsreserveBleibtAuchBeiPausierterLkwFahrtVorDemExportGeschuetzt() {
        val aussen=welt.gelaendefelder.last().position
        val mine=Bau(3,ich,GOLDMINE,feld=aussen,modern=true)
        fun fahrt(diesel: Int, pausiert: Boolean): SpielSitzung {
            val zentral=hbf.copy(lager=hbf.lager+(DIESEL to diesel))
            val z=sitzung(zentral,hafen.copy(lager=hafen.lager-DIESEL),mine.copy(pausiert=pausiert)).zustand
            val k=z.kapitel!!.copy(kriege=listOf(Krieg(ich,partner)),
                fahrten=listOf(Fahrt(1,2,Fahrzeug.BAHN),Fahrt(1,3,Fahrzeug.LKW)))
            val s=SpielSitzung(z.copy(kapitel=k,marktpreise=mapOf(DIESEL to Geld.mark(1))))
            s.ueberschuesseVerwerten(ich)
            return s
        }
        val knapp=fahrt(6,false)
        assertTrue(knapp.zustand.kapitel!!.bau(3).pausiert)
        val kosten=knapp.zustand.lkwBedarf(ich).getValue(3)
        val genug=fahrt(6+kosten,true)
        assertTrue(genug.zustand.kapitel!!.exporte.isEmpty())
        assertFalse(genug.zustand.kapitel!!.bau(3).pausiert)
    }

    @Test fun dieselFuerDieAbwehrWirdNurBeiNeutralemLieferantenBestellt() {
        val feind=SpielerId("Feind")
        val z=sitzung(hbf).zustand
        val k=z.kapitel!!.copy(kriege=listOf(Krieg(ich,feind)),reiche=z.kapitel!!.reiche+(feind to Reich()))
        val s=SpielSitzung(z.copy(kapitel=k,spieler=listOf(z.spieler.first().copy(geldkonto=Geld.mark(40)),
            z.spieler.last().copy(rohstoffe=mapOf(DIESEL to 18)),Spieler(feind,"Feind",rohstoffe=mapOf(DIESEL to 100)))))
        repeat(2) { s.dieselHandeln(ich,emptyMap()) }
        val kauf=s.zustand.kapitel!!.angebote.single().angebot
        assertEquals(partner,kauf.partner)
        assertEquals(DIESEL,kauf.nehmen)
        assertEquals(6,kauf.gegenmenge)
        assertEquals(Geld.mark(6),kauf.betrag)
        assertNull(s.zustand.marktpreise[DIESEL])
    }
}
