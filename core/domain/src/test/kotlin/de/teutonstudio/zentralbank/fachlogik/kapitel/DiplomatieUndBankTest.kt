package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DiplomatieUndBankTest {
    private val a=SpielerId("A")
    private val b=SpielerId("B")
    private val c=SpielerId("C")
    private val d=SpielerId("D")
    private val ids=listOf(a,b,c,d)
    private val ecke=KartenEcke(0,0)
    private val bank=Bau(5,a,GESCHAEFTSBANK,feld=angrenzendeFelder(ecke).first(),modern=true)
    private val k=Kapitelstand(Standard.FIAT,reiche=ids.associateWith { Reich() },nummer=10,
        bauten=ids.mapIndexed { i,id -> Bau(i+1,id,HAUPTBAHNHOF,ecke=KartenEcke(i*8,0),modern=true) } + bank)
    private fun start(stand: Kapitelstand=k) = SpielZustand(spieler=ids.map { Spieler(it,it.wert) },
        aktiverSpieler=a,zugStatus=ZugStatus(1,a,ZugPhase.Zug),
        karte=Spielkarte(id="test",name="Land",hexagon=KartenHexagon(radius=15)),kapitel=stand)
    private fun SpielZustand.buche(x: Auftrag): SpielZustand {
        val schritt=KapitelRegeln.schritt(this,auftrag(x))
        assertEquals(schritt.zustand,KapitelRegeln.anwenden(this,schritt.ereignisse.single()))
        val stand=schritt.zustand.kapitel!!
        assertEquals(stand,Json.decodeFromString(Kapitelstand.serializer(),Json.encodeToString(Kapitelstand.serializer(),stand)))
        return schritt.zustand
    }

    @Test fun buendnisErfordertAnnahmeUndGiltNurZurVerteidigung() {
        val z=start().buche(Auftrag(SCHUTZBUENDNIS,partner=b))
        val v=z.kapitel!!.vertraege.single()
        assertTrue(z.kapitelsicht(c).kapitel!!.vertraege.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { z.buche(v.antwort(true)) }
        assertFalse(z.kapitel!!.verbuendet(a,b))
        val weiter=z.buche(Auftrag(ENDE))
        assertFalse(weiter.buche(v.antwort(false)).kapitel!!.verbuendet(a,b))
        val ja=weiter.buche(v.antwort(true))
        assertTrue(ja.kapitel!!.verbuendet(a,b))
        assertThrows(IllegalArgumentException::class.java) { ja.buche(Auftrag(KRIEG,partner=a)) }
        assertFalse(ja.buche(Auftrag(KRIEG,partner=c)).kapitel!!.feinde(a,c))
        val angriff=ja.buche(Auftrag(ENDE)).buche(Auftrag(KRIEG,partner=a))
        assertEquals(setOf(a,b),angriff.kapitel!!.gegner(c))
        assertEquals(Kriegsmeldung(c,a,Kriegsanlass.ERKLAERUNG),angriff.kapitel!!.reiche.getValue(a).kriegsmeldungen.single())
        assertEquals(Kriegsmeldung(c,b,Kriegsanlass.BEISTAND,a),angriff.kapitel!!.reiche.getValue(b).kriegsmeldungen.single())
        assertTrue(angriff.kapitelsicht(c).kapitel!!.reiche.getValue(a).kriegsmeldungen.isEmpty())
        val gelesen=angriff.buche(Auftrag(ENDE)).buche(Auftrag(ENDE)).buche(Auftrag(ENDE))
        assertTrue(gelesen.kapitel!!.reiche.getValue(a).kriegsmeldungen.isEmpty())
        assertTrue(gelesen.kapitel!!.reiche.getValue(b).kriegsmeldungen.isNotEmpty())
    }

    @Test fun einzelneErklaerungNachLadenEntfernenBewahrtAndereKriegeUndPrueftAbhaengigkeiten() {
        val start=start(k.copy(kriege=listOf(Krieg(c,d))))
        val erklaert=start.buche(Auftrag(KRIEG,partner=b)).buche(Auftrag(KRIEG,partner=c))
        val daten=Json.encodeToString(SpielZustand.serializer(),erklaert)
        val geladen=Json.decodeFromString(SpielZustand.serializer(),daten)
        val entfernen=requireNotNull(geladen.kriegsRuecknahmen().first())
        assertEquals(Auftrag(KRIEG_ENTFERNEN,0,partner=b),entfernen)
        assertTrue(entfernen.brauchtFreigabe)
        assertEquals(entfernen,geladen.kapitelsicht(a).kriegsRuecknahmen().first())
        assertTrue(geladen.kapitelsicht(b).kriegsRuecknahmen().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { geladen.buche(entfernen.copy(partner=c)) }
        val neu=geladen.buche(entfernen)
        assertEquals(start.buche(Auftrag(KRIEG,partner=c)),neu)
        assertThrows(IllegalArgumentException::class.java) { neu.buche(entfernen) }
        val angebot=neu.buche(Auftrag(FRIEDENSANGEBOT,partner=c))
        val zweiter=requireNotNull(angebot.kriegsRuecknahmen().single())
        val fehler=assertThrows(IllegalArgumentException::class.java) { angebot.buche(zweiter) }
        assertTrue(fehler.message.orEmpty().contains("Kriegserklärung"))
        val weiter=neu.buche(Auftrag(ENDE))
        assertTrue(weiter.kriegsRuecknahmen().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { weiter.buche(zweiter) }
    }

    @Test fun aeltereErklaerungVorDemGespeichertenVerlaufBleibtBeimEntfernenErhalten() {
        val alt=KapitelRegeln.anwenden(start(),KapitelGebucht(a,1,Auftrag(KRIEG,partner=b)))
        val neu=alt.buche(Auftrag(KRIEG,partner=c))
        val entfernen=Auftrag(KRIEG_ENTFERNEN,0,partner=c)
        assertEquals(listOf(null,entfernen),neu.kriegsRuecknahmen())
        val danach=neu.buche(entfernen)
        assertEquals(alt.kapitel,danach.kapitel!!.copy(bauverlauf=null))
        assertEquals(listOf(null),danach.kriegsRuecknahmen())
    }

    @Test fun jeGegnerNurEineEinladungUndKeinBeitrittNachFrieden() {
        val z=start(k.copy(kriege=listOf(Krieg(c,a),Krieg(a,d))))
        val optionen=z.kapitel!!.vertragsoptionen(a,b)
        assertEquals(listOf(c,d),optionen.map { it.gegen })
        val angebot=z.buche(optionen.first())
        assertThrows(IllegalArgumentException::class.java) { angebot.buche(optionen.first()) }
        val v=angebot.kapitel!!.vertraege.single()
        val neu=angebot.buche(Auftrag(ENDE)).buche(v.antwort(true))
        assertEquals(setOf(c),neu.kapitel!!.gegner(b))
        assertEquals(Kriegsmeldung(b,c,Kriegsanlass.BEITRITT,a),neu.kapitel!!.reiche.getValue(c).kriegsmeldungen.single())
        assertEquals(Kriegsereignis.Erklaerung(0,b,Kriegsanlass.BEITRITT,a),neu.kapitel!!.reiche.getValue(c).kriegsbericht.single())
        assertEquals(Kriegsereignis.Diplomatie(0,b,c,Kriegsverlauf.BEITRITT),neu.kapitel!!.reiche.getValue(a).kriegsbericht.single())
        assertTrue(neu.kapitel!!.reiche.getValue(d).kriegsbericht.isEmpty())
        assertTrue(neu.kapitel!!.vertragsoptionen(a,b).single().gegen==d)
        assertThrows(IllegalArgumentException::class.java) { neu.buche(v.antwort(true)) }
        val frieden=angebot.buche(Auftrag(FRIEDENSANGEBOT,partner=c))
        val vertrag=frieden.kapitel!!.vertraege.last()
        val nachher=frieden.buche(Auftrag(ENDE)).buche(Auftrag(ENDE)).buche(vertrag.antwort(true))
        assertTrue(nachher.kapitel!!.vertraege.isEmpty())
        assertEquals(setOf(d),nachher.kapitel!!.gegner(a))
    }

    @Test fun erstAnnahmeBeendetKriegUndBelagerung() {
        val z=start(k.copy(kriege=listOf(Krieg(a,b)),
            truppen=listOf(Truppe(8,a,Fahrzeug.PANZER,k.bau(2).ecke!!,belagert=2,rest=3))))
        assertThrows(IllegalArgumentException::class.java) { z.buche(Auftrag(FRIEDEN,partner=b)) }
        val weiter=z.buche(Auftrag(FRIEDENSANGEBOT,partner=b)).buche(Auftrag(ENDE))
        val v=weiter.kapitel!!.vertraege.single()
        assertTrue(weiter.buche(v.antwort(false)).kapitel!!.feinde(a,b))
        val ja=weiter.buche(v.antwort(true))
        assertFalse(ja.kapitel!!.feinde(a,b))
        assertEquals(Kriegsereignis.Diplomatie(0,b,a,Kriegsverlauf.FRIEDEN),ja.kapitel!!.reiche.getValue(a).kriegsbericht.single())
        assertNull(ja.kapitel!!.truppen.single().belagert)
    }

    @Test fun bankplaetzeSindFilialgebundenUndNachTilgungWiederFrei() {
        val zweite=bank.copy(id=6,feld=angrenzendeFelder(ecke).last())
        val reich=Reich(ertraege=listOf(mapOf(Rohstoff.BRETTER to 1)))
        val z=start(k.copy(bauten=k.bauten+zweite,reiche=k.reiche+(a to reich)))
            .copy(marktpreise=Rohstoff.entries.associateWith { Geld.mark(10) },
                spieler=ids.map { Spieler(it,it.wert,geldkonto=Geld.mark(1)) })
        val ausgabe=z.bankangebot(bank.id,2,Geld.mark(2),3).auftrag
        assertEquals(3,k.bankplaetze(bank).size)
        assertThrows(IllegalArgumentException::class.java) { z.buche(ausgabe.copy(ziel=4)) }
        assertThrows(IllegalArgumentException::class.java) { z.buche(ausgabe.copy(id=0)) }
        val neu=z.buche(ausgabe)
        val schuld=neu.kapitel!!.bankplaetze(bank)[1].anleihe!!
        assertEquals(2,schuld.platz)
        assertTrue(neu.kapitel!!.bankplaetze(zweite).all { it.verfuegbar })
        assertThrows(IllegalArgumentException::class.java) { neu.buche(ausgabe) }
        assertThrows(IllegalArgumentException::class.java) { neu.buche(Auftrag(ABRISS,bank.id,bestaetigt=true)) }
        val ausfall=neu.kapitel!!.copy(bauten=k.bauten.map { it.copy(versorgt=false) })
        assertEquals(schuld,ausfall.bankplaetze(bank)[1].anleihe)
        assertFalse(ausfall.bankplaetze(bank).any { it.verfuegbar })
        assertTrue(neu.buche(Auftrag(TILGEN,schuld.id)).kapitel!!.bankplaetze(bank).all { it.verfuegbar })
    }
}
