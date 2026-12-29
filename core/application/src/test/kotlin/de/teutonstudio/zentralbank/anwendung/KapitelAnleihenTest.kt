package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.EISEN
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.KOHLE
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import org.junit.Assert.*
import org.junit.Test

class KapitelAnleihenTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val amt=Muenzamt(listOf(Praegung(0)),mapOf(
        a to Geldbeutel(mapOf(0 to Geld.cent(30))), b to Geldbeutel(mapOf(0 to Geld.mark(6))),
        c to Geldbeutel(mapOf(0 to Geld.cent(70)))))
    private val ids=listOf(a,b,c)
    private val z=erstelleSchnellspiel(42).copy(
        spieler=ids.map { Spieler(it,it.wert,steuerung=SpielerSteuerung.BOT,geldkonto=amt.beutel(it).wert()) },
        spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null,
        aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        marktpreise=mapOf(KOHLE to Geld.mark(1),EISEN to Geld.mark(1)),
        kapitel=Kapitelstand(Standard.GOLDSTANDARD,ids.associateWith { Reich() },
            listOf(Bau(1,a,BauteilTyp.HAFEN,ecke=KartenEcke(0,0),lager=mapOf(KOHLE to 10))),muenzamt=amt,gold=Goldbilanz(bank=7),nummer=2))

    @Test fun offeneKaufgeboteDuerfenDieRuecklageFuerBankzahlungenNichtAufbrauchen() {
        val schuld = Schuld(4,b,null,75,Geld.cent(3992),false,100,bank=2,platz=1,naechsterZins=74)
        val eisen = Auftrag(ANGEBOT,nehmen=EISEN,betrag=Geld.cent(291))
        val k = z.kapitel!!.copy(standard=Standard.FIAT,muenzamt=null,schulden=listOf(schuld),
            angebote=listOf(Gebot(5,b,76,eisen),Gebot(6,c,76,eisen)))
        val stand = z.copy(kapitel=k,rundenzähler=74,spieler=z.spieler.map {
            if (it.id==b) it.copy(geldkonto=Geld.cent(4442)) else it
        })
        // 44,42 Mark abzüglich 39,92 Tilgung, zweimal 0,40 Zinsen und 2,91 für Eisen.
        assertEquals(Geld.cent(79),stand.freiesKaufgeld(b))
        assertEquals(Geld.cent(370),stand.copy(kapitel=k.copy(angebote=emptyList())).freiesKaufgeld(b))
    }

    @Test fun botFinanziertImportMitPrivatenMuenzen() {
        val k=z.kapitel!!
        val ohneReserve=z.copy(kapitel=k.copy(bauten=listOf(k.bauten.single().copy(lager=emptyMap()))))
        assertNull(ohneReserve.importAnleihe(a,listOf(EISEN)))
        val auftrag=z.importAnleihe(a,listOf(EISEN))!!
        assertEquals(Geld.mark(1),auftrag.betrag)
        val offen=KapitelRegeln.schritt(z,z.auftrag(auftrag)).zustand
        assertNull(offen.importAnleihe(a,listOf(EISEN)))
        assertNull(offen.privateAnleiheKaufen(a))
        assertNull(offen.privateAnleiheKaufen(c))
        val kauf=offen.privateAnleiheKaufen(b)!!
        val kaeufer=offen.copy(aktiverSpieler=b,zugStatus=ZugStatus(2,b,ZugPhase.Zug))
        val neu=KapitelRegeln.schritt(kaeufer,kaeufer.auftrag(kauf)).zustand
        assertEquals(Geld.mark(5),neu.spieler[1].geldkonto)
        assertEquals(Geld.cent(130),neu.spieler.first().geldkonto)
        assertNull(neu.importAnleihe(a,listOf(EISEN)))
        val importeur=neu.copy(aktiverSpieler=a,zugStatus=ZugStatus(3,a,ZugPhase.Zug))
        val ruecklage=neu.kapitel!!.schulden.single().tilgungsbetrag(0)
        assertEquals(Geld.cent(105),ruecklage)
        val plan=importeur.importMitRuecklage(a,1,EISEN,ruecklage)
        assertEquals(listOf(Auftrag(IMPORT,1,geben=EISEN),Auftrag(EXPORT,1,geben=KOHLE,menge=2)),plan)
        val sitzung=SpielSitzung(importeur)
        sitzung.aktionenAtomarAnwenden(plan.map(importeur::auftrag)).getOrThrow()
        val einkauf=sitzung.zustand
        assertTrue(einkauf.spieler.first().geldkonto>=ruecklage)
        assertEquals(8,einkauf.kapitel!!.bau(1).bestand(KOHLE))
        assertEquals(1,einkauf.kapitel!!.bau(1).bestand(EISEN))
    }

    @Test fun importBewahrtTilgungAuchBeiKnappenVorraten() {
        val k=z.kapitel!!
        val steg=k.bau(1).copy(lager=mapOf(KOHLE to 7))
        val knapp=z.copy(kapitel=k.copy(bauten=listOf(steg)))
        assertNull(knapp.importAnleihe(a,listOf(EISEN)))
        assertNull(z.importAnleihe(a,listOf(KOHLE)))
        // 6 GM Guthaben bei B. Die letzte verkäufliche Kohle deckt genau 70 Cent.
        val hafen=steg.copy(besitzer=b)
        val bot=z.copy(kapitel=k.copy(bauten=listOf(hafen)))
        assertEquals(1,bot.importMitRuecklage(b,1,EISEN,Geld.cent(470)).size)
        assertEquals(2,bot.importMitRuecklage(b,1,EISEN,Geld.cent(540)).size)
        assertTrue(bot.importMitRuecklage(b,1,EISEN,Geld.cent(541)).isEmpty())
    }

    @Test fun ohneEigeneZinsreserveKeineImportanleihe() {
        val neu=amt.zahlen(a,b,Geld.cent(30)).first
        val leer=z.copy(spieler=z.spieler.map { it.copy(geldkonto=neu.beutel(it.id).wert()) },
            kapitel=z.kapitel!!.copy(muenzamt=neu))
        assertNull(leer.importAnleihe(a,listOf(EISEN)))
    }

    @Test fun tilgungBeruecksichtigtAuchZweitenHafen() {
        val k=z.kapitel!!
        val eins=k.bau(1)
        val zwei=eins.copy(id=2,ecke=KartenEcke(8,0))
        val bot=z.copy(kapitel=k.copy(bauten=listOf(eins.copy(lager=emptyMap()),zwei),nummer=3))
        assertEquals(2,bot.tilgungsexport(a,Geld.mark(1))!!.id)
    }

    @Test fun faelligeAnleiheVerkauftNurNoetigeUeberschuesse() {
        val k=z.kapitel!!
        fun verkauf(n: Int,betrag: Long): Auftrag? {
            val steg=k.bauten.single().copy(lager=mapOf(KOHLE to n))
            return z.copy(kapitel=k.copy(bauten=listOf(steg))).tilgungsexport(a,Geld.cent(betrag))
        }
        assertNull(verkauf(6,100))
        assertNull(verkauf(12,30))
        assertEquals(Auftrag(EXPORT,1,geben=KOHLE),verkauf(12,100))
        assertEquals(Auftrag(EXPORT,1,geben=KOHLE,menge=2),verkauf(12,101))
    }

    @Test fun privateTilgungBleibtAuchOhneHafenNachFiatwechselGedeckt() {
        // Ein aktiver Hafen ist inzwischen beabsichtigt. Den Wegfall des Stegs
        // deshalb unabhängig von der Küstenwahl der Bots nachstellen.
        val k=z.kapitel!!
        for ((nennwert,tilgung) in listOf(124L to 130L,30L to 31L)) {
            val schuld=Schuld(3,a,b,z.rundenzähler,Geld.cent(nennwert),false,500)
            val hbf=Bau(2,a,BauteilTyp.HAUPTBAHNHOF,ecke=KartenEcke(8,0),modern=true)
            val fiat=k.copy(standard=Standard.FIAT,muenzamt=null,schulden=listOf(schuld),
                bauten=k.bauten+hbf,nummer=4)
            assertEquals(0,fiat.punkte(a))
            val start=z.copy(kapitel=fiat,spieler=z.spieler.map {
                if (it.id==a) it.copy(geldkonto=Geld.cent(tilgung)) else it
            })
            val sitzung=SpielSitzung(start)
            assertTrue(BotKoordinator(sitzung).schritt())
            val nach=sitzung.zustand
            assertEquals(Geld.NULL,nach.spieler.first().geldkonto)
            assertEquals(Geld.cent(tilgung),nach.spieler[1].geldkonto-start.spieler[1].geldkonto)
            assertTrue(nach.kapitel!!.schulden.isEmpty())
        }
    }

    @Test fun botFinanziertNurKonkreteFiatimporteUndZahltMitZinsen() {
        // Ein früher Fiatwechsel kann das Zeitfenster für eine Privatanleihe auf einen Zug verkürzen.
        // Für die vollständige Tilgung den knappen Importeur mit einem versorgten Steg spielen.
        val k=requireNotNull(z.kapitel)
        val vorrat=mapOf(KOHLE to 10,Rohstoff.STAMM to 10)
        val importeur=z.copy(kapitel=k.copy(bauten=listOf(k.bau(1).copy(lager=vorrat))),
            spieler=z.spieler.map { if (it.id==a) it.copy(rohstoffe=vorrat) else it })
        assertTrue(pruefeFinanzierung(importeur,7).privateTilgungen>0)
        assertTrue(pruefeFinanzierung(erstelleSchnellspiel(9)).hafenpunkte>0)
        assertTrue(pruefeFinanzierung(erstelleSchnellspiel(3)).hafenpunkte>0)
    }

    @Test fun kohlefoerderungFinanziertEisenimportBeiKnappemGuthaben() {
        // Laufende Exporte machen einen Kredit im Schnellspiel häufig überflüssig.
        // Ein neuer Hafen, fehlendes Eisen und nur 30 Cent erzwingen hier die Entscheidung.
        val mitte=KartenEcke(0,0)
        val felder=angrenzendeFelder(mitte).toList()
        val lager=mapOf(KOHLE to 12,Rohstoff.NAHRUNG to 21,Rohstoff.SCHWEROEL to 5)
        val bauten=listOf(
            Bau(1,a,BauteilTyp.HAUPTBAHNHOF,ecke=mitte,modern=true,lager=lager),
            Bau(2,a,BauteilTyp.HAFEN,ecke=KartenEcke(8,0),modern=true),
            Bau(3,a,BauteilTyp.GESCHAEFTSBANK,feld=felder[0],modern=true),
            Bau(4,a,BauteilTyp.KOHLEMINE,feld=felder[1],modern=true))
        val sicherheit=Kreditbasis(Geld.mark(100),Geld.NULL,Geld.mark(10),Geld.cent(30))
        val k=z.kapitel!!.copy(standard=Standard.FIAT,muenzamt=null,nummer=5,bauten=bauten,
            fahrten=listOf(Fahrt(1,2,Fahrzeug.BAHN)),
            reiche=z.kapitel!!.reiche+(a to Reich(kreditbasis=sicherheit)))
        val start=z.copy(kapitel=k,marktpreise=z.marktpreise+(KOHLE to Geld.mark(3)),
            spieler=z.spieler.map { if(it.id==a) it.copy(rohstoffe=lager) else it })
        val handel=pruefeFinanzierung(start,3)
        assertTrue(handel.bankzahlungen>Geld.NULL)
        assertTrue(handel.hafenpunkte>0)
    }

    private data class Finanzierung(val privateTilgungen: Int, val bankzahlungen: Geld, val hafenpunkte: Int)

    private fun pruefeFinanzierung(basis: SpielZustand, runden: Int=80): Finanzierung {
        val sitzung=SpielSitzung(basis.copy(spieler=basis.spieler.map { it.copy(steuerung=SpielerSteuerung.BOT) }))
        val bots=BotKoordinator(sitzung)
        var erwartet=Geld.NULL
        var eingang=Geld.NULL
        var privat=0
        while (sitzung.zustand.rundenzähler<runden && sitzung.zustand.ergebnis==null) {
            val vor=sitzung.zustand
            val k=requireNotNull(vor.kapitel)
            val index=sitzung.fachEreignisse.size
            assertTrue(sitzung.botFortschritt.meldung,bots.schritt())
            val nach=sitzung.zustand
            val neu=requireNotNull(nach.kapitel)
            val banken=neu.bauten.filter { it.typ==BauteilTyp.GESCHAEFTSBANK }
            when (neu.standard) {
                Standard.ROHSTOFF -> assertTrue(banken.isEmpty())
                Standard.GOLDSTANDARD -> assertTrue(banken.all { it.kipper && !it.modern })
                Standard.FIAT -> assertTrue(banken.all { it.modern && !it.kipper })
            }
            val zug=sitzung.fachEreignisse.drop(index).map { (it as KapitelGebucht).buchung }
            if (k.schulden.any { it.von==vor.aktiverSpieler && it.bank!=null }) {
                // Goldankäufe können den Bankbestand vor der Zinsbuchung mindern.
                // Nur den tatsächlichen Zahlungseingang beim Zugabschluss zählen.
                assertEquals(ENDE,zug.last().vorgang)
                val vorAbschluss=zug.dropLast(1).fold(vor) { z,a -> KapitelRegeln.schritt(z,z.auftrag(a)).zustand }
                eingang+=nach.bankkonto-vorAbschluss.bankkonto
            }
            for (d in k.schulden) {
                val an=d.an ?: continue
                if (d.von!=vor.aktiverSpieler || d.faellig!=vor.rundenzähler || d.inGold) continue
                val gutschrift=nach.spieler.first { it.id==an }.geldkonto-vor.spieler.first { it.id==an }.geldkonto
                assertEquals(d.tilgungsbetrag(d.faellig),gutschrift)
                assertTrue(neu.schulden.none { it.id==d.id })
                val bezahlt=neu.anleihenarchiv(an).single { it.id==d.id }
                assertEquals(bezahlt,neu.anleihenarchiv(d.von).single { it.id==d.id })
                assertEquals(gutschrift,bezahlt.ausgabe!!.zahlungen.single { it.tilgung }.betrag)
                privat++
            }
            for (d in neu.schulden.filter { d -> d.bank!=null && k.schulden.none { it.id==d.id } }) {
                assertEquals(Standard.FIAT,k.standard)
                assertTrue(k.schulden.none { it.von==d.von })
                assertTrue(d.rundenzins>Geld.NULL)
                erwartet+=d.tilgungsbetrag(d.faellig)
                assertTrue(zug.zipWithNext().any { (emission,kauf) ->
                    emission.vorgang==ANLEIHE && emission.id==d.bank && kauf.vorgang==IMPORT
                })
            }
        }
        val ende=sitzung.zustand
        assertEquals(erwartet,eingang)
        assertTrue(ende.kapitel!!.schulden.isEmpty())
        assertTrue(ende.kapitel!!.reiche.values.all { it.zahlungsausfaelle==0 })
        return Finanzierung(privat,erwartet,ende.kapitel!!.punkte())
    }

    @Test fun botRespektiertAdressatZinsUndReserve() {
        val privat=Auftrag(ANLEIHE,betrag=Geld.mark(1),partner=b,zinsBp=500,laufzeit=3)
        fun kauf(x: Auftrag)=KapitelRegeln.schritt(z,z.auftrag(x)).zustand.privateAnleiheKaufen(b)
        assertNotNull(kauf(privat))
        assertNull(kauf(privat.copy(partner=c)))
        assertNull(kauf(privat.copy(zinsBp=0)))
        assertNull(kauf(privat.copy(betrag=Geld.mark(4))))
        assertNull(kauf(privat.copy(vorgang=KREDIT)))
    }
}
