package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.protokoll.SpielerAnmeldungDto
import de.teutonstudio.zentralbank.protokoll.zuDto
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZeitspielAndroidTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun startaufstellungMitBotUndLokalerAndroidSitzung() = runBlocking {
        var stand: JsonObject? = null
        var revision = 0
        val transport = ZeitTransport { _,op,_,daten ->
            when (op) {
                "create","turn" -> {
                    if (op == "turn") revision++
                    stand = buildJsonObject {
                        put("rev",revision)
                        put("blob",daten.getValue("blob"))
                        put("turn",daten.getValue("turn"))
                        put("count",2)
                        putJsonArray("joined") { add(0) }
                        put("push",false)
                    }
                    buildJsonObject { put("ok",true) }
                }
                "state" -> requireNotNull(stand)
                else -> error(op)
            }
        }
        val archiv = ZeitArchiv(temp.root,transport, lokalePartien = false)
        val basis = erstelleSchnellspiel(42)
        val start = basis.copy(spieler=basis.spieler.mapIndexed { i,s ->
            if (i==2) s.copy(steuerung=SpielerSteuerung.MENSCH) else s
        })
        val id = archiv.anlegen(GespeichertesSpiel(1,start))
        val blick = archiv.partie(id).abrufen()
        val lokal = blick.spielen()
        val lauf = WlanMehrspielerLaufzeit
        try {
            assertTrue(lauf.beitreten(WlanEndpunkt("zeit:$id",0,0),
                listOf(SpielerAnmeldungDto(blick.name,"")),zeitspiel=lokal))
            assertNull(lauf.zustand.value.fehler)
            assertFalse(lauf.zustand.value.gemeinsam)
            val aktiv = requireNotNull(lauf.zustand.value.beobachtung).beobachtung
            assertNull(aktiv.karte)
            assertNotNull(aktiv.kapitelspiel?.karte)
            val platz = start.startvorschlag()!!
            val schritte = listOf(Auftrag(Vorgang.BAU,bau=BauteilTyp.BAHNHOF,ecke=platz.ecke)) +
                platz.felder.map { (typ,feld) -> Auftrag(Vorgang.BAU,bau=typ,feld=feld) } + Auftrag(Vorgang.ENDE)
            for (auftrag in schritte) {
                assertTrue(lauf.aktionAusfuehren(start.auftrag(auftrag).zuDto()))
                assertNull(lauf.zustand.value.fehler)
            }
            assertTrue(lokal.uebergabe.value)
            assertEquals(0,revision)
            // App-Neustart, Hintergrundauftrag sendet die fertige Übergabe.
            val partie = ZeitArchiv(temp.root,transport).partie(id)
            partie.nachsenden()
            val uebergeben = partie.abrufen()
            assertEquals(1,uebergeben.amZug)
            assertTrue(uebergeben.wartet)
            assertEquals(1L,uebergeben.revision)
            lauf.verbindungVerlassen()
            val warten = uebergeben.spielen()
            assertTrue(warten.nurLesen)
            assertTrue(lauf.beitreten(WlanEndpunkt("zeit:$id",0,0),
                listOf(SpielerAnmeldungDto(uebergeben.name,"")),zeitspiel=warten))
            val sichtbar = lauf.zustand.value
            val sicht = requireNotNull(sichtbar.beobachtung).beobachtung
            assertEquals(blick.name, sicht.betrachtenderSpieler.wert)
            assertEquals(uebergeben.namen[1], sicht.kapitelspiel!!.aktiverSpieler!!.wert)
            assertNotNull(sicht.kapitelspiel!!.karte)
            assertNull(sicht.karte)
            assertTrue(sichtbar.erlaubteAktionen!!.aktionen.isEmpty())
            assertFalse(lauf.aktionAusfuehren(start.auftrag(Auftrag(Vorgang.ENDE)).zuDto()))
            lauf.arbeitsbereichSpeichern(1, JsonNull)
            assertNull(lauf.zustand.value.fehler)
            assertFalse(warten.uebergabe.value)
            partie.nachsenden()
            assertEquals(1,revision)
        } finally { lauf.verbindungVerlassen() }
    }
}
