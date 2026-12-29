package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.JsonDateiSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.protokoll.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class AllianzNetzTest {
    @Test fun beitrittNachNeustartImFremdenZug() = runBlocking {
        val dir = Files.createTempDirectory("allianz")
        val basis = erstelleSchnellspiel(42)
        val personen = basis.spieler.take(3).map { it.copy(steuerung=SpielerSteuerung.MENSCH) }
        val (a,b,c) = personen
        val k = Kapitelstand(standard=Standard.GOLDSTANDARD,nummer=5,
            bauten=personen.mapIndexed { i,p -> Bau(i+1,p.id,BauteilTyp.BAHNHOF,ecke=KartenEcke(i*6,0)) },
            truppen=listOf(Truppe(4,a.id,Fahrzeug.PANZER,KartenEcke(6,0),belagert=2,rest=1)),
            reiche=personen.associate { it.id to Reich() },kriege=listOf(Krieg(a.id,b.id)))
        val z = basis.copy(spieler=personen,kapitel=k,aktiverSpieler=c.id,zugStatus=ZugStatus(1,c.id,ZugPhase.Zug),
            spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null)
        val ablage = JsonDateiSpielAblage(dir)
        ablage.spielSpeichern(GespeichertesSpiel(7,z))
        val host = SpielNetzwerkDienst(ablage)
        val login = SpielBeitretenAnfrageDto(spielerName=c.name)
        host.aktionAusfuehren(7,host.beitreten(7,login).sessionToken,AktionAusfuehrenAnfrageDto(
            aktion=z.auftrag(Auftrag(Vorgang.ENDE)).zuDto(),commandId="ende",expectedRevision=0))
        val neu = SpielNetzwerkDienst(JsonDateiSpielAblage(dir))
        val token = neu.beitreten(7,login).sessionToken
        val sicht = neu.beobachten(7,token).beobachtung.kapitelspiel!!
        assertEquals(a.id,sicht.aktiverSpieler)
        val aufruf = sicht.kapitel!!.reiche.getValue(c.id).aufrufe.single()
        val antwort = AktionAusfuehrenAnfrageDto(aktion=sicht.auftrag(aufruf.antwort(true)).copy(spieler=c.id).zuDto(),
            commandId="beitritt",expectedRevision=1)
        repeat(2) { assertEquals(2L,neu.aktionAusfuehren(7,token,antwort).revision) }
        val stand = JsonDateiSpielAblage(dir).spielLaden(7)!!.aktuellerZustand()
        assertEquals(setOf(c.id),stand.kapitel!!.allianzGegen(a.id))
        assertTrue(stand.kapitel!!.reiche.getValue(c.id).aufrufe.isEmpty())
        assertEquals(sicht.zugStatus,stand.zugStatus)
    }
}
