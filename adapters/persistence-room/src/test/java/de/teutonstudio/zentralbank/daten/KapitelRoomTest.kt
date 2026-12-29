package de.teutonstudio.zentralbank.daten

import de.teutonstudio.zentralbank.anwendung.*
import de.teutonstudio.zentralbank.daten.zuordnung.zuEntitaet
import de.teutonstudio.zentralbank.daten.zuordnung.zuGespeichertemSpiel
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test

class KapitelRoomTest {
    @Test fun archiveWerdenBeimLadenAusDenBuchungenWiederhergestellt() {
        val sitzung = SpielSitzung(KapitelLernpartie.start())
        fun buche(a: Auftrag) { sitzung.aktionAnwenden(sitzung.zustand.auftrag(a)).getOrThrow() }
        KapitelLernpartie.schritte.flatten().forEach(::buche)
        val angebot = requireNotNull(sitzung.zustand.kapitel).nummer
        buche(Auftrag(Vorgang.ANLEIHE, betrag=Geld.mark(1), laufzeit=3, zinsBp=500))
        buche(Auftrag(Vorgang.ENDE))
        buche(Auftrag(Vorgang.ANNEHMEN, angebot))
        val vertrag = requireNotNull(sitzung.zustand.kapitel).schulden.single()
        buche(Auftrag(Vorgang.ENDE))
        buche(Auftrag(Vorgang.TILGEN, vertrag.id))

        val daten = sitzung.alsGespeichertesSpiel(7).zuEntitaet()
        val neu = daten.zuGespeichertemSpiel().fuerAktuelleRegeln().sitzung()
        assertEquals(sitzung.zustand, neu.zustand)
        val k = requireNotNull(neu.zustand.kapitel)
        assertEquals(listOf(Standard.ROHSTOFF, Standard.GOLDSTANDARD), k.handelsarchiv.map { it.standard })
        assertEquals(Geld.cent(105), k.getilgteAnleihen.single().ausgabe!!.zahlungen.single().betrag)
    }

    @Test fun unvollstaendigeStartaufstellungBleibtBearbeitbar() {
        val z = de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel(42)
        val sitzung = SpielSitzung(z)
        val ort = z.startvorschlag()!!.ecke
        sitzung.aktionAnwenden(z.auftrag(Auftrag(Vorgang.BAU,bau=BauteilTyp.BAHNHOF,ecke=ort))).getOrThrow()
        val neu = sitzung.alsGespeichertesSpiel(7).zuEntitaet().zuGespeichertemSpiel().sitzung()
        assertEquals(sitzung.zustand,neu.zustand)
        assertEquals(Spielabschnitt.RUNDE_NULL,neu.zustand.spielabschnitt)
        neu.aktionAnwenden(neu.zustand.auftrag(Auftrag(Vorgang.VERWERFEN))).getOrThrow()
        assertEquals(z.rundeNullRestbestand,neu.zustand.rundeNullRestbestand)
        assertTrue(neu.zustand.kapitel!!.bauten.isEmpty())
    }

    @Test fun pausierterBauBleibtUeberDenLokalenSpeicherwegErhalten() {
        var sitzung = SpielSitzung(KapitelLernpartie.start())
        val id = requireNotNull(sitzung.zustand.aktiverSpieler)
        val kauf = Auftrag(Vorgang.FUHRPARK,fahrzeug=Fahrzeug.KUTSCHE)
        fun schritt(auftrag: Auftrag) {
            sitzung.aktionAnwenden(sitzung.zustand.auftrag(auftrag)).getOrThrow()
            val daten = sitzung.alsGespeichertesSpiel(7).zuEntitaet()
            val geladen = daten.zuGespeichertemSpiel().fuerAktuelleRegeln().sitzung()
            assertEquals(sitzung.zustand,geladen.zustand)
            sitzung = geladen
        }
        schritt(kauf)
        schritt(Auftrag(Vorgang.BAU_PAUSIEREN))
        repeat(2) { schritt(Auftrag(Vorgang.ENDE)) }
        val reich = sitzung.zustand.kapitel!!.reiche.getValue(id)
        assertEquals(listOf(kauf),reich.pausierteBauten)
        assertEquals(3,reich.frei[Fahrzeug.KUTSCHE])
        schritt(Auftrag(Vorgang.BAU_FORTSETZEN))
        assertEquals(4,sitzung.zustand.kapitel!!.reiche.getValue(id).frei[Fahrzeug.KUTSCHE])
    }

    @Test fun entwurfUndBeideReformenUeberstehenJedenZwischenstand() {
        var sitzung = SpielSitzung(KapitelLernpartie.start())
        for ((i,auftraege) in KapitelLernpartie.schritte.withIndex()) {
            for (auftrag in auftraege) {
                val aktion = sitzung.zustand.auftrag(auftrag)
                sitzung.aktionAnwenden(aktion).getOrThrow()
                val daten = sitzung.alsGespeichertesSpiel(7).zuEntitaet()
                sitzung = daten.zuGespeichertemSpiel().sitzung()
            }
            assertEquals(KapitelLernpartie.stand(i+1),sitzung.zustand)
        }
        val z = sitzung.zustand
        assertEquals(Standard.FIAT,z.kapitel!!.standard)
        assertEquals(2,z.kapitel!!.wechsel.size)
        // Der Import bleibt mit 1,30 GM im Archiv. Im Warenkorb zählt der geglättete Preis von 1,08.
        val import = z.kapitel!!.handelsarchiv.single { it.nehmen == Rohstoff.KOHLE }
        assertEquals(Geld.cent(130),import.betrag)
        assertEquals(Geld.cent(108),z.marktpreise[Rohstoff.KOHLE])
        assertEquals(Geld.cent(101),z.marktpreise[Rohstoff.GOLD])
        assertEquals(Geld.cent(891),z.spieler.first().geldkonto)
        // 19 kg geprägt, 1 kg mit dem Import abgeflossen, 1 kg nach der Reform verkauft.
        assertEquals(19L,z.kapitel!!.gold.bank)
    }
}
