package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.JsonDateiSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.protokoll.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HandelsbuendnisNetzTest {
    @get:Rule val ordner=TemporaryFolder()

    @Test fun annahmeUndHandelslinieUeberZweiSitzungenBleibenNachNeustartErhalten() = runBlocking {
        val basis=erstelleSchnellspiel(42)
        val leute=basis.spieler.take(3).map { it.copy(steuerung=SpielerSteuerung.MENSCH) }
        val (a,b,c)=leute
        val hex=KartenHexagon(radius=9)
        val karte=Spielkarte(id="test",name="Land",hexagon=hex,gitterringe=true,nahrungskette=true,
            gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
        val k=Kapitelstand(nummer=4,reiche=leute.associate { it.id to Reich() },
            bauten=leute.mapIndexed { i,p -> Bau(i+1,p.id,BauteilTyp.BAHNHOF,ecke=KartenEcke(i*8-8,0),
                lager=mapOf(Rohstoff.NAHRUNG to 4,Rohstoff.STAMM to 3)) })
        val z=basis.copy(spieler=leute,kapitel=k,karte=karte,aktiverSpieler=a.id,zugStatus=ZugStatus(1,a.id,ZugPhase.Zug),
            spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null)
        val pfad=ordner.root.toPath()
        val ablage=JsonDateiSpielAblage(pfad)
        ablage.spielSpeichern(GespeichertesSpiel(7,z))
        var host=SpielNetzwerkDienst(ablage)
        suspend fun anmelden(p: Spieler)=host.beitreten(7,SpielBeitretenAnfrageDto(spielerName=p.name)).sessionToken
        suspend fun sicht(token: String)=requireNotNull(host.beobachten(7,token).beobachtung.kapitelspiel)
        suspend fun buche(token: String,revision: Long,aktion: Auftrag) {
            val anfrage=AktionAusfuehrenAnfrageDto(aktion=sicht(token).auftrag(aktion).zuDto(),
                commandId="handel-$revision",expectedRevision=revision)
            assertEquals(revision+1,host.aktionAusfuehren(7,token,anfrage).revision)
        }
        val anna=anmelden(a)
        val bert=anmelden(b)
        buche(anna,0,Auftrag(HANDELSBUENDNIS,partner=b.id))
        assertTrue(sicht(anmelden(c)).kapitel!!.vertraege.isEmpty())
        buche(anna,1,Auftrag(ENDE))
        buche(bert,2,sicht(bert).kapitel!!.vertraege.single().antwort(true))
        buche(bert,3,Auftrag(VERBINDEN,2,1,fahrzeug=Fahrzeug.KUTSCHE))
        host=SpielNetzwerkDienst(JsonDateiSpielAblage(pfad))
        for (p in leute) {
            val spiel=sicht(anmelden(p))
            val stand=spiel.kapitel!!
            assertEquals(if (p==c) emptyList() else listOf(if (p==a) b.id else a.id),stand.handelspartner(p.id))
            val rabatt=stand.standortkosten(p.id,welt=spiel.karte).values.single().handelsrabatt
            assertEquals(if (p==c) emptyMap() else mapOf(Rohstoff.STAMM to 1),rabatt)
        }
    }
}
