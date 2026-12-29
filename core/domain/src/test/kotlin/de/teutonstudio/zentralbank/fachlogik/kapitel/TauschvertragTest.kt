package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import org.junit.Assert.*
import org.junit.Test

class TauschvertragTest {
    private val a=SpielerId("anna")
    private val b=SpielerId("bert")
    private val c=SpielerId("cara")
    private val start=SpielZustand(spieler=listOf(Spieler(a,"Anna"),Spieler(b,"Bert"),Spieler(c,"Cara")),
        aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=9)),
        kapitel=Kapitelstand(nummer=4,reiche=listOf(a,b,c).associateWith { Reich() },
            bauten=listOf(Bau(1,a,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(BRETTER to 4,NAHRUNG to 5)),
                Bau(2,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(6,0),lager=mapOf(ZIEGEL to 3,NAHRUNG to 4)))))
    private val angebot=Auftrag(ANGEBOT,partner=b,geben=BRETTER,menge=2,nehmen=ZIEGEL,gegenmenge=3,unterschrift="AA")
    private val direkt=angebot.copy(vorgang=DIREKTTAUSCH,gegenzeichnung="BB")
    private fun SpielZustand.buche(x: Auftrag, wer: SpielerId=a): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,SpielAktion.Kapitel(wer,1L,x))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        return schritt.zustand
    }

    @Test fun archivBewahrtEinzelabschluesseNurFuerBeteiligteUeberDasZugende() {
        val offen=start.buche(angebot)
        assertTrue(offen.kapitel!!.handelsarchiv.isEmpty())
        assertTrue(offen.buche(Auftrag(STORNO,4)).kapitel!!.handelsarchiv.isEmpty())
        assertTrue(offen.buche(Auftrag(HANDEL_ABLEHNEN,4),b).kapitel!!.handelsarchiv.isEmpty())
        val abgeschlossen=offen.buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b)
        val beleg=KapitelHandelsbeleg(start.rundenzähler,1,Standard.ROHSTOFF,a,BRETTER,2,ZIEGEL,3,
            partner=b,unterschrift="AA",gegenzeichnung="BB")
        assertEquals(listOf(beleg),abgeschlossen.kapitel!!.handelsarchiv)
        assertEquals(listOf(beleg),start.buche(direkt).kapitel!!.handelsarchiv)
        val weiter=abgeschlossen.buche(Auftrag(ENDE))
        assertTrue(weiter.kapitel!!.reiche.getValue(a).zugbuch.isEmpty())
        for (wer in listOf(a,b)) assertEquals(listOf(beleg),weiter.kapitelsicht(wer).kapitel!!.handelsarchiv)
        assertTrue(weiter.kapitelsicht(c).kapitel!!.handelsarchiv.isEmpty())
    }

    @Test fun angebotUndStornoSindGemeinsamEntfernbarAberFremdeZusagenBleibenVerbindlich() {
        val offen=start.buche(angebot)
        val v=offen.planvorschau(PLAN_ENTFERNEN,0)
        assertTrue(v.folgen.isEmpty())
        assertTrue(v.befehl.brauchtFreigabe)
        assertTrue(offen.buche(v.befehl).kapitel!!.angebote.isEmpty())
        val storniert=offen.buche(Auftrag(STORNO,4))
        assertThrows(IllegalArgumentException::class.java) { storniert.buche(v.befehl) }
        val beide=storniert.planvorschau(PLAN_ENTFERNEN,0)
        assertEquals(STORNO,beide.folgen.single().auftrag.vorgang)
        assertTrue(storniert.buche(beide.befehl).planposten(a).isEmpty())
        assertEquals(offen.kapitel,storniert.buche(storniert.planvorschau(PLAN_ENTFERNEN,1).befehl).kapitel)
        val ja=offen.buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b)
        assertEquals(listOf(ANGEBOT,DIREKTTAUSCH),ja.planposten(a).map { it.auftrag.vorgang })
        assertTrue(ja.planposten(a).all { it.sperre!=null })
        for (i in 0..1) assertThrows(IllegalArgumentException::class.java) { ja.planvorschau(PLAN_ENTFERNEN,i) }
        assertThrows(IllegalArgumentException::class.java) { ja.buche(v.befehl) }
        assertThrows(IllegalArgumentException::class.java) { offen.buche(v.befehl,b) }
        assertThrows(IllegalArgumentException::class.java) { start.buche(direkt).planvorschau(PLAN_ENTFERNEN,0) }
    }

    @Test fun bestaetigterHandelSperrtAuchDieRuecknahmeSeinerVoraussetzung() {
        val gebot=angebot.copy(menge=1,gegenmenge=1)
        val k=start.kapitel!!
        val steg=k.bau(1).copy(typ=BauteilTyp.HAFEN,lager=mapOf(NAHRUNG to 12))
        val kurs=Kurs(NAHRUNG,Bruch.von(1),BRETTER,Bruch.von(1))
        val z=start.copy(kapitel=k.copy(bauten=listOf(steg,k.bau(2)),handel=Tauschbuch(kurse=listOf(kurs))))
        val tausch=Auftrag(STEGTAUSCH,1,geben=NAHRUNG,nehmen=BRETTER,menge=1)
        val markt=z.buche(tausch)
        val neu=markt.buche(gebot.copy(vorgang=DIREKTTAUSCH,gegenzeichnung="BB"))
        assertThrows(IllegalArgumentException::class.java) { neu.planvorschau(PLAN_ENTFERNEN,0) }
        val unabhaengig=start.buche(Auftrag(FREIGEBEN,1,geben=NAHRUNG)).buche(direkt)
        val frei=unabhaengig.buche(unabhaengig.planvorschau(PLAN_ENTFERNEN,0).befehl)
        assertEquals(start.buche(direkt),frei)
    }

    @Test fun gleicheAbschluesseAmOffenenMarktBleibenEinzeln() {
        val gebot=Gebot(3,b,1,angebot.umgekehrt(a).copy(partner=null,menge=1,gegenmenge=1))
        val z=start.copy(kapitel=start.kapitel!!.copy(angebote=listOf(gebot,gebot.copy(id=2))))
        val archiv=z.buche(Auftrag(ANNEHMEN,3)).buche(Auftrag(ANNEHMEN,2)).kapitel!!.handelsarchiv
        assertEquals(2,archiv.size)
        assertEquals(archiv.first(),archiv.last())
        assertEquals(b,archiv.first().spieler)
        assertEquals(a,archiv.first().partner)
    }
    @Test fun angebotsvorschauUndBuchungHabenDieselbenGrenzen() {
        val z=start.copy(kapitel=start.kapitel!!.copy(standard=Standard.FIAT),
            spieler=start.spieler.map { it.copy(geldkonto=Geld.mark(10)) })
        val k=requireNotNull(z.kapitel)
        val vorrat=z.planbarerVorrat(k.handelswaren.toSet())
        val tausch=angebot.copy(unterschrift="",partner=null,menge=4,gegenmenge=15000)
        val kauf=tausch.copy(geben=null,betrag=Geld.mark(10))
        val verkauf=tausch.copy(nehmen=null,betrag=Geld.mark(10))
        fun pruefen(a: Auftrag, erlaubt: Boolean) {
            val vorschau=runCatching { k.pruefeMarktangebot(a,z.spieler.first(),vorrat::getValue) }
            val buchung=runCatching { KapitelRegeln.schritt(z,z.auftrag(a)) }
            assertEquals(erlaubt,vorschau.isSuccess)
            assertEquals(erlaubt,buchung.isSuccess)
            assertEquals(buchung.exceptionOrNull()?.message,vorschau.exceptionOrNull()?.message)
        }
        pruefen(tausch,false)
        pruefen(tausch.copy(menge=5),false)
        pruefen(tausch.copy(menge=Int.MAX_VALUE),false)
        pruefen(tausch.copy(nehmen=GOLD),false)
        pruefen(kauf,true)
        pruefen(kauf.copy(betrag=Geld.cent(1001)),false)
        pruefen(verkauf,true)
        pruefen(verkauf.copy(menge=5),false)
    }

    @Test fun nurKapitelEinsErlaubtWarentauschAuchBeiAltangebotenUndDirekthandel() {
        val verkauf=angebot.copy(nehmen=null,betrag=Geld.mark(1))
        assertThrows(IllegalArgumentException::class.java) { start.buche(verkauf) }
        val offen=start.buche(angebot)
        for (standard in listOf(Standard.GOLDSTANDARD,Standard.FIAT)) {
            val z=offen.copy(kapitel=offen.kapitel!!.copy(standard=standard))
            for (auftrag in listOf(angebot,direkt,Auftrag(STEGTAUSCH,1,geben=BRETTER,nehmen=ZIEGEL)))
                assertThrows(IllegalArgumentException::class.java) { z.buche(auftrag) }
            assertThrows(IllegalArgumentException::class.java) { z.buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b) }
            assertEquals(verkauf,z.buche(verkauf).kapitel!!.angebote.last().angebot)
            // Ein damals gültiger Abschluss aus dem Ereignisprotokoll bleibt lesbar.
            val alt=de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht(a,1L,direkt)
            assertEquals(standard,KapitelRegeln.anwenden(z,alt).kapitel!!.handelsarchiv.single().standard)
        }
    }

    @Test fun goldBleibtImRohstoffstandardDirektUndPerAngebotHandelbar() {
        val k=start.kapitel!!
        val z=start.copy(kapitel=k.copy(bauten=listOf(k.bau(1).copy(lager=mapOf(GOLD to 2)),k.bau(2))))
        val tausch=angebot.copy(geben=GOLD)
        val angenommen=z.buche(tausch).buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b).kapitel!!
        val sofort=z.buche(direkt.copy(geben=GOLD)).kapitel!!
        assertEquals(sofort.bauten,angenommen.bauten)
        assertEquals(2,angenommen.bau(2).lager[GOLD])
        assertEquals(3,angenommen.bau(1).lager[ZIEGEL])
        assertEquals(2L,angenommen.spielergold())
        assertEquals(2L,angenommen.handel.kilo)
    }

    @Test fun direktMitBeidenZeichenUndIdentischerAbrechnungBeiGetrenntenGeraeten() {
        assertThrows(IllegalArgumentException::class.java) { start.buche(direkt.copy(gegenzeichnung="")) }
        assertThrows(IllegalArgumentException::class.java) { start.buche(direkt.copy(unterschrift="")) }
        val z=start.buche(angebot)
        assertTrue(z.kapitelsicht(c).kapitel!!.angebote.isEmpty())
        val annahme=Auftrag(ANNEHMEN,4,unterschrift="BB")
        assertThrows(IllegalArgumentException::class.java) { z.buche(annahme,c) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(annahme.copy(unterschrift=""),b) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(Auftrag(ENDE,antwortAuf=4,unterschrift="BB"),b) }
        val fertig=z.buche(annahme,b)
        assertEquals(a,fertig.aktiverSpieler)
        val k=fertig.kapitel!!
        assertEquals(start.buche(direkt).kapitel!!.bauten,k.bauten)
        assertEquals(2,k.bau(2).lager[BRETTER])
        assertEquals(3,k.bau(1).lager[ZIEGEL])
        assertEquals(direkt,k.reiche.getValue(a).zugbuch.last())
        assertEquals(1,k.handel.fenster.size)
        assertTrue(k.angebote.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { fertig.buche(annahme,b) }
    }
    @Test fun direkterUndGegengezeichneterTauschBehaltenDieVollenLiefermengen() {
        val vierZuZwei=angebot.copy(menge=4,gegenmenge=2)
        val sofort=start.buche(vierZuZwei.copy(vorgang=DIREKTTAUSCH,gegenzeichnung="BB"))
        val bestaetigt=start.buche(vierZuZwei).buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b)
        for (z in listOf(sofort,bestaetigt)) {
            val k=z.kapitel!!
            assertEquals(4,k.bau(2).lager[BRETTER])
            assertEquals(2,k.bau(1).lager[ZIEGEL])
            assertEquals(4,k.reiche.getValue(a).zugbuch.last().menge)
            assertEquals(2,k.reiche.getValue(a).zugbuch.last().gegenmenge)
            val kurs=k.handel.aktualisieren(z.rundenzähler,1,true).kurs(BRETTER,ZIEGEL)
            assertEquals(Kurs(BRETTER,Bruch.von(2),ZIEGEL,Bruch.von(1)),kurs)
        }
    }

    @Test fun oeffentlichesGebotBleibtBeiPersoenlichemGegenvorschlagOffen() {
        val oeffentlich=angebot.umgekehrt(a).copy(partner=null)
        val gebot=Gebot(3,b,1,oeffentlich)
        val z=start.copy(kapitel=start.kapitel!!.copy(angebote=listOf(gebot)))
        val neu=gebot.gegenangebot().copy(unterschrift="AA",menge=1)
        val offen=z.buche(neu)
        assertEquals(2,offen.kapitel!!.angebote.size)
        assertEquals(listOf(gebot),offen.kapitelsicht(c).kapitel!!.angebote)
        assertTrue(offen.kapitel!!.handel.fenster.isEmpty())
    }

    @Test fun stegpaketeStehenMitBeidenGesamtmengenImPlan() {
        val k=start.kapitel!!
        val kurs=Kurs(BRETTER,Bruch.von(4),ZIEGEL,Bruch.von(2))
        val steg=k.bau(1).copy(typ=BauteilTyp.HAFEN,lager=mapOf(BRETTER to 12))
        val z=start.copy(kapitel=k.copy(bauten=listOf(steg,k.bau(2)),handel=Tauschbuch(kurse=listOf(kurs))))
        val ende=z.buche(Auftrag(STEGTAUSCH,1,geben=BRETTER,nehmen=ZIEGEL,menge=2)).kapitel!!
        val beleg=ende.reiche.getValue(a).zugbuch.single()
        assertEquals(10,beleg.menge)
        assertEquals(4,beleg.gegenmenge)
        assertEquals(1,ende.stegAuftraege[1])
        assertEquals(KapitelHandelsbeleg(z.rundenzähler,1,Standard.ROHSTOFF,a,BRETTER,10,ZIEGEL,4,ort=1),
            ende.handelsarchiv.single())
    }

    @Test fun gegenangebotBindetNurNeueMengenUndZugplanMerktSichBeideSeiten() {
        val z=start.buche(angebot)
        val antwort=z.kapitel!!.angebote.single().gegenangebot()
        assertTrue(antwort.unterschrift.isEmpty())
        assertEquals(ZIEGEL,antwort.geben)
        val neu=antwort.copy(menge=1,unterschrift="BB")
        assertThrows(IllegalArgumentException::class.java) { z.buche(neu.copy(menge=4),b) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(neu.copy(partner=c),b) }
        val offen=z.buche(neu,b)
        assertEquals(neu,offen.kapitel!!.angebote.single().angebot)
        assertTrue(offen.kapitel!!.handel.fenster.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { offen.buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b) }
        assertThrows(IllegalArgumentException::class.java) { offen.buche(Auftrag(ANNEHMEN,5)) }
        val k=offen.buche(Auftrag(ANNEHMEN,5,unterschrift="AA")).kapitel!!
        val beleg=k.reiche.getValue(a).zugbuch.last()
        assertEquals(BRETTER,beleg.geben)
        assertEquals(2,beleg.menge)
        assertEquals(ZIEGEL,beleg.nehmen)
        assertEquals(1,beleg.gegenmenge)
        assertEquals(1,k.bau(1).lager[ZIEGEL])
        assertEquals("BB",beleg.gegenzeichnung)
    }
    @Test fun nurEmpfaengerDarfDirektAblehnenUndNurBeideSehenDasErgebnis() {
        val offen=start.buche(angebot)
        val nein=Auftrag(HANDEL_ABLEHNEN,4)
        for (falsch in listOf(a,c)) assertThrows(IllegalArgumentException::class.java) { offen.buche(nein,falsch) }
        val abgelehnt=offen.buche(nein,b)
        assertEquals(offen.aktiverSpieler,abgelehnt.aktiverSpieler)
        assertEquals(offen.zugStatus,abgelehnt.zugStatus)
        assertEquals(offen.kapitel!!.bauten,abgelehnt.kapitel!!.bauten)
        assertTrue(abgelehnt.kapitel!!.angebote.isEmpty())
        assertTrue(abgelehnt.kapitel!!.handel.fenster.isEmpty())
        for (wer in listOf(a,b)) assertEquals(Handelsantwort(4,b,a,false),
            abgelehnt.kapitelsicht(wer).kapitel!!.handelsantworten.single())
        assertTrue(abgelehnt.kapitelsicht(c).kapitel!!.handelsantworten.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { abgelehnt.buche(nein,b) }
        assertThrows(IllegalArgumentException::class.java) { abgelehnt.buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b) }
        val markt=start.buche(angebot.copy(partner=null,unterschrift=""))
        assertThrows(IllegalArgumentException::class.java) { markt.buche(nein,b) }
        val neu=offen.buche(offen.kapitel!!.angebote.single().gegenangebot().copy(unterschrift="BB"),b)
        val ende=neu.buche(Auftrag(HANDEL_ABLEHNEN,5))
        assertEquals(Handelsantwort(5,a,b,false),ende.kapitel!!.handelsantworten.single())
        assertTrue(ende.kapitel!!.angebote.isEmpty())
    }

    @Test fun geldhandelBuchtErstNachZweiterUnterschriftDenNeuenPreis() {
        val z=start.copy(kapitel=start.kapitel!!.copy(standard=Standard.FIAT),
            spieler=start.spieler.map { it.copy(geldkonto=Geld.mark(5)) })
        val kauf=Auftrag(ANGEBOT,partner=b,nehmen=ZIEGEL,gegenmenge=2,betrag=Geld.mark(2),unterschrift="AA")
        val angebot=z.buche(kauf)
        val v=angebot.kapitel!!.angebote.single().gegenangebot()
        assertEquals(Geld.mark(2),v.betrag)
        assertEquals(ZIEGEL,v.geben)
        val gegen=angebot.buche(v.copy(betrag=Geld.mark(3),unterschrift="BB"),b)
        assertEquals(z.kapitel!!.bauten,gegen.kapitel!!.bauten)
        assertThrows(IllegalArgumentException::class.java) { gegen.buche(Auftrag(ANNEHMEN,5)) }
        val ende=gegen.buche(Auftrag(ANNEHMEN,5,unterschrift="AA"))
        assertEquals(Geld.mark(2),ende.spieler[0].geldkonto)
        assertEquals(Geld.mark(8),ende.spieler[1].geldkonto)
        assertEquals(2,ende.kapitel!!.bau(1).lager[ZIEGEL])
        assertEquals(1,ende.kapitel!!.bau(2).lager[ZIEGEL])
        assertEquals(Handelsantwort(5,a,b,true),ende.kapitel!!.handelsantworten.single())
        assertEquals(KapitelHandelsbeleg(z.rundenzähler,1,Standard.FIAT,b,geben=ZIEGEL,menge=2,
            betrag=Geld.mark(3),partner=a,unterschrift="BB",gegenzeichnung="AA"),ende.kapitel!!.handelsarchiv.single())
        val angenommen=angebot.buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b)
        assertEquals(Geld.mark(3),angenommen.spieler[0].geldkonto)
        assertEquals(2,angenommen.kapitel!!.bau(1).lager[ZIEGEL])
        val verkauf=kauf.copy(geben=BRETTER,nehmen=null,menge=2)
        val bezahlt=z.buche(verkauf).buche(Auftrag(ANNEHMEN,4,unterschrift="BB"),b)
        assertEquals(Geld.mark(7),bezahlt.spieler[0].geldkonto)
        assertEquals(2,bezahlt.kapitel!!.bau(2).lager[BRETTER])
    }

    @Test fun botPrueftDenGesamtpreisUndLehntFehlendeWareSofortAb() {
        val z=start.copy(kapitel=start.kapitel!!.copy(standard=Standard.FIAT),
            marktpreise=mapOf(ZIEGEL to Geld.mark(2)),spieler=start.spieler.map {
                if (it.id==b) it.copy(steuerung=SpielerSteuerung.BOT) else it.copy(geldkonto=Geld.mark(10))
            })
        val kauf=Auftrag(ANGEBOT,partner=b,nehmen=ZIEGEL,gegenmenge=2,betrag=Geld.mark(1))
        assertNull(z.botTausch(kauf.copy(gegenmenge=4)))
        val vorschlag=requireNotNull(z.botTausch(kauf))
        assertEquals(Geld.mark(4),vorschlag.betrag)
        val vertrag=vorschlag.copy(vorgang=DIREKTTAUSCH,unterschrift="AA",gegenzeichnung="Bot")
        assertThrows(IllegalArgumentException::class.java) { z.buche(vertrag.copy(betrag=Geld.mark(1))) }
        val ende=z.buche(vertrag)
        assertEquals(Geld.mark(6),ende.spieler.first().geldkonto)
        assertEquals(2,ende.kapitel!!.bau(1).lager[ZIEGEL])
        assertTrue(ende.kapitel!!.angebote.isEmpty())
    }

    @Test fun botMachtEinBezahlbaresGegenangebot() {
        val z=start.copy(spieler=start.spieler.map { if(it.id==b) it.copy(steuerung=SpielerSteuerung.BOT) else it })
        val antwort=z.botTausch(angebot.copy(gegenmenge=5))!!
        assertEquals(3,antwort.menge)
        assertEquals(3,antwort.gegenmenge)
        assertThrows(IllegalArgumentException::class.java) { z.buche(direkt) }
        assertEquals(3,z.buche(direkt.copy(menge=3)).kapitel!!.bau(2).lager[BRETTER])
    }
}
