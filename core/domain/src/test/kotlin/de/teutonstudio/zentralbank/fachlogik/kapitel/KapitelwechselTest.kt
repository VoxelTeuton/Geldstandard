package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.fachlogik.ablauf.SpielAblauf
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class KapitelwechselTest {
    @Test fun letzterFischhandelBisReformMitTresorUndWiederaufbau() {
        val welt = erstelleSchnellspiel(42)
        val (rot,blau) = welt.spieler.take(2).map { it.id }
        val plaetze = welt.karte!!.startplaetze(welt.spieler.size)
        val links = plaetze.first()
        val rechts = plaetze.maxBy { it.ecke!!.gitterAbstand(links.ecke!!) }
        val inventar = mapOf(BRETTER to 4, ZIEGEL to 4, NAHRUNG to 6)
        val bauten = listOf(
            Bau(1,rot,GROSSBAHNHOF,ecke=links.ecke,lager=inventar + (GOLD to 10)),
            Bau(2,blau,GROSSBAHNHOF,ecke=rechts.ecke,lager=inventar + mapOf(GOLD to 3, FISCH to 1)),
            Bau(3,blau,GESCHAEFTSBANK,feld=angrenzendeFelder(rechts.ecke!!).first(),einlagen=mapOf(blau to 1)),
        )
        val buch = (grundwaren-FISCH).fold(Tauschbuch()) { h,w -> h.buchen(Tausch(0,1,GOLD,1,w,1),true) }
        val start = welt.copy(spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null,spieler=welt.spieler.take(2), kapitel=Kapitelstand(
            reiche=mapOf(rot to Reich(),blau to Reich()), bauten=bauten, nummer=4,
            gold=Goldbilanz(ausland=14,proben=List(5) { Bruch.von(99,10000) },entdeckt=true), handel=buch,
        ))
        val ablauf = SpielAblauf(start)
        var z = start
        fun tue(auftrag: Auftrag) {
            val result = KapitelRegeln.schritt(z,z.auftrag(auftrag))
            z = result.zustand
            ablauf.ereignisAnwenden(result.ereignisse.single()).getOrThrow()
            assertEquals(z,ablauf.zustand)
        }
        fun speichernLaden() {
            val json = Json.encodeToString(SpielZustand.serializer(),z)
            z = Json.decodeFromString(SpielZustand.serializer(),json)
            assertEquals(ablauf.zustand,z)
        }

        repeat(2) { tue(Auftrag(ENDE)) }
        assertNull(z.fiatausblick())
        assertEquals(ROHSTOFF,z.kapitel!!.standard)
        tue(Auftrag(ANGEBOT,geben=GOLD,nehmen=FISCH))
        tue(Auftrag(ENDE))
        tue(Auftrag(ANNEHMEN,4))
        assertEquals(ROHSTOFF,z.kapitel!!.standard)
        tue(Auftrag(ANGEBOT,geben=BRETTER,nehmen=ZIEGEL,laufzeit=4))
        assertTrue(z.kapitel!!.angebote.isNotEmpty())
        tue(Auftrag(ENDE))
        assertEquals(GOLDSTANDARD,z.kapitel!!.standard)
        assertTrue(z.kapitel!!.angebote.isEmpty())
        assertEquals(Geld.mark(1),z.marktpreise[FISCH])
        assertEquals(0L,z.kapitel!!.gold.bank)
        assertFalse(z.fiatausblick()!!.renoviert)
        assertEquals(Goldanteil(14*MG_PRO_KG,28*MG_PRO_KG),z.fiatausblick()!!.anteil)
        tue(Auftrag(WAEHLEN,1))
        speichernLaden()
        assertNull(z.kapitelsicht(blau).kapitel!!.reiche.getValue(rot).wahl)
        assertEquals(4,z.kapitel!!.bau(1).lager[BRETTER])
        tue(Auftrag(BESTAETIGEN))
        assertEquals(3,z.kapitel!!.bau(1).lager[BRETTER])
        assertTrue(runCatching { KapitelRegeln.schritt(z,z.auftrag(Auftrag(BESTAETIGEN))) }.isFailure)
        tue(Auftrag(PRAEGEN,menge=9))
        speichernLaden()
        assertTrue(z.kapitelsicht(blau).kapitel!!.muenzamt!!.beutel.isEmpty())
        tue(Auftrag(ENDE))
        tue(Auftrag(WAEHLEN,2))
        tue(Auftrag(BESTAETIGEN))
        tue(Auftrag(PRAEGEN,menge=4))
        assertEquals(13L,z.kapitel!!.gold.bank)
        assertEquals(1L,z.kapitel!!.spielergold())
        assertTrue(z.fiatausblick()!!.bereit)
        assertEquals(0.5,z.fiatausblick()!!.anteil!!.anteil,0.0)
        tue(Auftrag(ANGEBOT,nehmen=BRETTER,betrag=Geld.mark(1),laufzeit=4))
        assertTrue(z.kapitel!!.angebote.isNotEmpty())
        tue(Auftrag(ENDE))
        assertNull(z.fiatausblick())
        assertTrue(z.kapitel!!.angebote.isEmpty())
        speichernLaden()
        val k = z.kapitel!!
        assertEquals(listOf(GOLDSTANDARD,FIAT),k.wechsel.map { it.standard })
        assertEquals(Geld.mark(4),k.wechsel.last().importkosten)
        assertEquals(14L,k.gold.bank)
        assertEquals(Geld.mark(5),z.spieler.last().geldkonto)
        assertTrue(k.bau(3).modern && k.bau(3).einlagen.isEmpty())
        assertEquals(Geld.mark(1),z.marktpreise[GOLD])
    }

    @Test fun volleReserveAlleinReichtNichtFuerDenFiatstandard() {
        val knapp=Fiatausblick(840,160,5,true,true)
        assertEquals(1.toBigInteger(),knapp.fehlt)
        assertEquals(99,knapp.reserveProzent)
        assertFalse(knapp.bereit)
        val voll=knapp.copy(bank=841)
        assertTrue(voll.bereit)
        assertFalse(voll.copy(renoviert=false).bereit)
        assertFalse(voll.copy(preiseVollstaendig=false).bereit)
    }

    @Test fun inlandskursBleibtInnerhalbDerRundeStabil() {
        val b = Tauschbuch().buchen(Tausch(1,1,ZIEGEL,1,BRETTER,4),true)
            .buchen(Tausch(5,9,ZIEGEL,3,BRETTER,4),true).aktualisieren(5,10,true)
        assertEquals(b.kurse,b.aktualisieren(6,11,false).kurse)
        assertEquals(Bruch.von(3),b.aktualisieren(6,12,true).kurs(ZIEGEL,BRETTER)!!.x)
    }
}
