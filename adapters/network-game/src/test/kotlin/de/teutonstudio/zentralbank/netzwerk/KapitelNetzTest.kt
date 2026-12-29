package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.JsonDateiSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.protokoll.*
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class KapitelNetzTest {
    private fun tauschpartie(): SpielZustand {
        val basis=erstelleSchnellspiel(42)
        val personen=basis.spieler.take(2).map { it.copy(steuerung=SpielerSteuerung.MENSCH) }
        val k=Kapitelstand(nummer=3,reiche=personen.associate { it.id to Reich() },
            bauten=personen.mapIndexed { i,p -> Bau(i+1,p.id,BauteilTyp.BAHNHOF,ecke=KartenEcke(i*6,0),
                lager=mapOf(NAHRUNG to 5,BRETTER to 4,ZIEGEL to 3)) })
        return basis.copy(spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null,spieler=personen,kapitel=k)
    }

    @Test fun rueckblickFolgtDemAktivenSitzNachHostNeustart() = runBlocking {
        val dir=Files.createTempDirectory("rueckblick")
        val ablage=JsonDateiSpielAblage(dir)
        val z=tauschpartie()
        val (a,b)=z.spieler
        ablage.spielSpeichern(GespeichertesSpiel(7,z))
        val host=SpielNetzwerkDienst(ablage)
        val token=host.beitreten(7,SpielBeitretenAnfrageDto(spielerName=a.name)).sessionToken
        val auftrag=Auftrag(FREIGEBEN,1,geben=BRETTER,menge=2)
        for ((i,aktion) in listOf(auftrag,Auftrag(ENDE)).withIndex()) {
            host.aktionAusfuehren(7,token,AktionAusfuehrenAnfrageDto(aktion=z.auftrag(aktion).zuDto(),
                commandId="blick-$i",expectedRevision=i.toLong()))
            assertNull(host.beobachten(7,token,mitRueckblick=true).beobachtung.rueckblick)
        }
        val neu=SpielNetzwerkDienst(JsonDateiSpielAblage(dir))
        val zwei=neu.beitreten(7,SpielBeitretenAnfrageDto(spielerName=b.name)).sessionToken
        assertNull(neu.beobachten(7,zwei).beobachtung.rueckblick)
        val blick=neu.beobachten(7,zwei,mitRueckblick=true).beobachtung.rueckblick!!
        assertEquals(b.id,blick.spieler)
        assertEquals(a.id,blick.zuege.single().spieler)
        val aktion=blick.zuege.single().aktionen.single()
        assertEquals(FREIGEBEN,aktion.art)
        assertEquals(BRETTER,aktion.geben)
        assertEquals(2,aktion.menge)
        val router=SpielNetzwerkRouter(neu)
        fun abrufen(query: String): String {
            val antwort=router.bearbeiten(NetzwerkAnfrage("GET","/api/v1/games/7/observation$query",
                mapOf("Authorization" to "Bearer $zwei")))
            assertEquals(antwort.inhalt,200,antwort.status)
            return antwort.inhalt
        }
        assertFalse(abrufen("").contains("\"rueckblick\""))
        val json=kotlinx.serialization.json.Json { classDiscriminator="art" }
        val antwort=json.decodeFromString<SpielBeobachtungAntwortDto>(abrufen("?lagerplan=1&rueckblick=1"))
        assertEquals(blick,antwort.beobachtung.rueckblick)
    }

    @Test fun gemeinsamesGeraetErfordertBeideFreigabenVorDerBuchung() = runBlocking {
        val ablage=JsonDateiSpielAblage(Files.createTempDirectory("tausch-gemeinsam"))
        val z=tauschpartie()
        val (a,b)=z.spieler
        val kennwoerter=mapOf(a.id.wert to "anna-pw",b.id.wert to "bert-pw")
        val personen=z.spieler.map { it.copy(passwortHash=hasheSpielerPasswort(kennwoerter.getValue(it.id.wert))) }
        ablage.spielSpeichern(GespeichertesSpiel(7,z.copy(spieler=personen)))
        val host=SpielNetzwerkDienst(ablage)
        val gemeinsam=host.beitreten(7,SpielBeitretenAnfrageDto(anmeldungen=personen.map {
            SpielerAnmeldungDto(it.name,kennwoerter.getValue(it.id.wert))
        }))
        val tausch=Auftrag(DIREKTTAUSCH,partner=b.id,geben=BRETTER,nehmen=ZIEGEL,menge=2,
            unterschrift="AA",gegenzeichnung="BB")
        val anfrage=AktionAusfuehrenAnfrageDto(aktion=z.auftrag(tausch).zuDto(),commandId="direkt",
            expectedRevision=gemeinsam.revision,spielerPasswoerter=kennwoerter)
        for (person in personen) {
            val fehlt=anfrage.copy(spielerPasswoerter=kennwoerter-person.id.wert)
            assertTrue(runCatching { host.aktionAusfuehren(7,gemeinsam.sessionToken,fehlt) }.exceptionOrNull() is IllegalArgumentException)
            assertEquals(0L,ablage.spielLaden(7)!!.revision)
        }
        host.aktionAusfuehren(7,gemeinsam.sessionToken,anfrage)
        assertEquals(1,ablage.spielLaden(7)!!.aktuellerZustand().kapitel!!.handel.fenster.size)
    }

    @Test fun getrennteGeraeteZeichnenImSelbenZugEinzelnGegen() = runBlocking {
        val ablage=JsonDateiSpielAblage(Files.createTempDirectory("tausch"))
        val z=tauschpartie()
        val (a,b)=z.spieler
        ablage.spielSpeichern(GespeichertesSpiel(7,z))
        val host=SpielNetzwerkDienst(ablage)
        val eins=host.beitreten(7,SpielBeitretenAnfrageDto(spielerName=a.name)).sessionToken
        val zwei=host.beitreten(7,SpielBeitretenAnfrageDto(spielerName=b.name)).sessionToken
        val angebot=Auftrag(ANGEBOT,partner=b.id,geben=BRETTER,nehmen=ZIEGEL,menge=2,unterschrift="AA")
        fun anfrage(wer: SpielerId, auftrag: Auftrag, id: String, revision: Long) =
            AktionAusfuehrenAnfrageDto(aktion=z.auftrag(auftrag).copy(spieler=wer).zuDto(),commandId=id,expectedRevision=revision)
        val direkt=angebot.copy(vorgang=DIREKTTAUSCH,gegenzeichnung="BB")
        assertTrue(runCatching { host.aktionAusfuehren(7,eins,anfrage(a.id,direkt,"direkt",0)) }.isFailure)
        host.aktionAusfuehren(7,eins,anfrage(a.id,angebot,"angebot",0))
        val gebot=host.beobachten(7,zwei).beobachtung.kapitelspiel!!.kapitel!!.angebote.single()
        host.aktionAusfuehren(7,zwei,anfrage(b.id,gebot.gegenangebot().copy(menge=2,unterschrift="BB"),"gegen",1))
        val gegen=host.beobachten(7,eins).beobachtung.kapitelspiel!!.kapitel!!.angebote.single()
        host.aktionAusfuehren(7,eins,anfrage(a.id,Auftrag(ANNEHMEN,gegen.id,unterschrift="AA"),"schluss",2))
        host.aktionAusfuehren(7,eins,anfrage(a.id,angebot,"zweites",3))
        val neu=host.beobachten(7,zwei).beobachtung.kapitelspiel!!.kapitel!!.angebote.single()
        val antwort=anfrage(b.id,Auftrag(ANNEHMEN,neu.id,unterschrift="BB"),"annahme",4)
        repeat(2) { assertEquals(5L,host.aktionAusfuehren(7,zwei,antwort).revision) }
        val stand=ablage.spielLaden(7)!!.aktuellerZustand()
        assertEquals(2,stand.kapitel!!.handel.fenster.size)
        val belege=stand.kapitel!!.handelsarchiv
        assertEquals(listOf("BB" to "AA", "AA" to "BB"),belege.map { it.unterschrift to it.gegenzeichnung })
        assertEquals(a.id,stand.aktiverSpieler)
        assertEquals(6,stand.kapitel!!.bau(1).lager[ZIEGEL])
        host.aktionAusfuehren(7,eins,anfrage(a.id,angebot.copy(geben=NAHRUNG,menge=1),"drittes",5))
        val offen=host.beobachten(7,zwei).beobachtung.kapitelspiel!!.kapitel!!.angebote.single()
        val nein=anfrage(b.id,Auftrag(HANDEL_ABLEHNEN,offen.id),"nein",6)
        repeat(2) { assertEquals(7L,host.aktionAusfuehren(7,zwei,nein).revision) }
        for (session in listOf(eins,zwei)) {
            val jetzt=host.beobachten(7,session).beobachtung.kapitelspiel!!
            assertEquals(stand.aktiverSpieler,jetzt.aktiverSpieler)
            assertEquals(stand.kapitel!!.bauten,jetzt.kapitel!!.bauten)
            assertEquals(belege,jetzt.kapitel!!.handelsarchiv)
            assertTrue(jetzt.kapitel!!.angebote.isEmpty())
            assertFalse(jetzt.kapitel!!.handelsantworten.single { it.angebot==offen.id }.angenommen)
        }
    }

    @Test fun beideWechselSindLokalUndNachHostNeustartIdentisch() = runBlocking {
        val dir = Files.createTempDirectory("kapitel-grenzen")
        val basis = erstelleSchnellspiel(42)
        val personen = basis.spieler.take(2).map { it.copy(steuerung=SpielerSteuerung.MENSCH) }
        val bau = basis.karte!!.startplaetze(basis.spieler.size)
        val ort = listOf(bau.first(), bau.maxBy { it.ecke!!.gitterAbstand(bau.first().ecke!!) })
        val bauten = personen.mapIndexed { i,p ->
            Bau(i+1,p.id,BauteilTyp.GROSSBAHNHOF,ecke=ort[i].ecke,
                lager=mapOf(NAHRUNG to 7, KOHLE to 5, BRETTER to 4, ZIEGEL to 4, GOLD to 5))
        }
        val handel = grundwaren.fold(Tauschbuch()) { h,w -> h.buchen(Tausch(0,1,GOLD,1,w,1),true) }
        val k = Kapitelstand(bauten=bauten,nummer=4,handel=handel,reiche=personen.associate { it.id to Reich() },
            gold=Goldbilanz(ausland=10,proben=List(5) { Bruch.von(99,10000) },entdeckt=true))
        var lokal = basis.copy(spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null,spieler=personen,kapitel=k)
        JsonDateiSpielAblage(dir).spielSpeichern(GespeichertesSpiel(7,lokal))
        val befehle = listOf(Auftrag(ENDE),Auftrag(ENDE),Auftrag(WAEHLEN,1),Auftrag(VERWERFEN),
            Auftrag(WAEHLEN,1),Auftrag(BESTAETIGEN),Auftrag(PRAEGEN,menge=5),Auftrag(ENDE),
            Auftrag(WAEHLEN,2),Auftrag(BESTAETIGEN),Auftrag(PRAEGEN,menge=5),Auftrag(ENDE))
        for((i,auftrag) in befehle.withIndex()) {
            val ablage = JsonDateiSpielAblage(dir)
            val host = SpielNetzwerkDienst(ablage)
            val name = lokal.spieler.single { it.id==lokal.aktiverSpieler }.name
            val token = host.beitreten(7,SpielBeitretenAnfrageDto(spielerName=name)).sessionToken
            val aktion = lokal.auftrag(auftrag)
            val request = AktionAusfuehrenAnfrageDto(aktion=aktion.zuDto(),commandId="grenze-$i",
                expectedRevision=ablage.spielLaden(7)!!.revision)
            val antwort = host.aktionAusfuehren(7,token,request)
            assertEquals(antwort.revision,host.aktionAusfuehren(7,token,request).revision)
            lokal = KapitelRegeln.schritt(lokal,aktion).zustand
            assertEquals("Auftrag $i",lokal,ablage.spielLaden(7)!!.aktuellerZustand())
            val sicht = host.beobachten(7,token).beobachtung.kapitelspiel!!
            val oel = lokal.karte!!.vorkommen.filter { it.art == VorkommensArt.ROHOEL }
            assertTrue(oel.isNotEmpty())
            assertEquals(if (lokal.kapitel!!.standard == Standard.ROHSTOFF) emptyList() else oel,
                sicht.karte!!.vorkommen.filter { it.art == VorkommensArt.ROHOEL })
        }
        assertEquals(listOf(Standard.GOLDSTANDARD,Standard.FIAT),lokal.kapitel!!.wechsel.map { it.standard })
        assertEquals(10L,lokal.kapitel!!.gold.bank)
        assertTrue(lokal.spieler.all { it.geldkonto==Geld.mark(5) })
    }

    @Test fun gleicherAuftragAuchNachNeuverbindungNurEinmal() = runBlocking {
        val dir = Files.createTempDirectory("kapitel-netz")
        val ablage = JsonDateiSpielAblage(dir)
        val start = erstelleSchnellspiel(42)
        ablage.spielSpeichern(GespeichertesSpiel(7,start))
        val dienst = SpielNetzwerkDienst(ablage)
        val login = SpielBeitretenAnfrageDto(spielerName=start.spieler.first().name)
        val token = dienst.beitreten(7,login).sessionToken
        val sicht = dienst.beobachten(7,token).beobachtung.kapitelspiel!!
        assertFalse(sicht.karte!!.vorkommen.any { it.art == VorkommensArt.KOHLE })
        val befehl = start.auftrag(Auftrag(BAU,ecke=start.startvorschlag()!!.ecke,bau=BauteilTyp.BAHNHOF))
        val anfrage = AktionAusfuehrenAnfrageDto(aktion=befehl.zuDto(), commandId="k1", expectedRevision=0L)
        assertTrue(runCatching { dienst.aktionAusfuehren(7,token,anfrage.copy(expectedRevision=null)) }.isFailure)
        val lokal = KapitelRegeln.schritt(start,befehl).zustand
        val antwort = dienst.aktionAusfuehren(7,token,anfrage)
        val neu = JsonDateiSpielAblage(dir)
        val host = SpielNetzwerkDienst(neu)
        val wieder = host.beitreten(7,login).sessionToken
        val erneut = host.aktionAusfuehren(7,wieder,anfrage)
        assertEquals(antwort.revision, erneut.revision)
        assertEquals(1L,erneut.revision)
        assertEquals(lokal,neu.spielLaden(7)!!.aktuellerZustand())
        assertTrue(runCatching { host.aktionAusfuehren(7,wieder,anfrage.copy(commandId="k2")) }.isFailure)
    }
}
