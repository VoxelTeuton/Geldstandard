package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import org.junit.Assert.*
import org.junit.Test

class BotStartplatzTest {
    private val inseln = listOf(KartenEcke(-14,0),KartenEcke(-6,0))
    private val festland = listOf(KartenEcke(6,0),KartenEcke(16,0))
    private val spieler = listOf("Anna","Bert").map { Spieler(SpielerId(it),it,steuerung=SpielerSteuerung.BOT) }

    @Test fun botUeberspringtFremdesGoldUndBautDieErreichbareFreieMine() {
        val lager = mapOf(Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 2,Rohstoff.NAHRUNG to 6)
        val bot = spieler.first().copy(rohstoffe=lager)
        val mensch = spieler.last().copy(steuerung=SpielerSteuerung.MENSCH)
        val mitte = KartenEcke(0,0)
        val nachbar = KartenEcke(8,0)
        val besetzt = angrenzendeFelder(nachbar).first()
        val frei = angrenzendeFelder(KartenEcke(-8,0)).first()
        val gold = listOf(besetzt,frei)
        val hex = KartenHexagon(radius=6)
        val karte = Spielkarte(id="gold",name="Gold",hexagon=hex,
            vorkommen=gold.map { RohstoffVorkommen(it,VorkommensArt.GOLD) },
            gelaendefelder=(gold + (hex.felder()-gold.toSet())).map {
                GelaendeFeld(it,if(it in gold) GelaendeTyp.GEBIRGE else GelaendeTyp.EBENE)
            })
        val k = Kapitelstand(bauten=listOf(Bau(1,bot.id,BAHNHOF,ecke=mitte,lager=lager),
            Bau(2,mensch.id,BAHNHOF,ecke=nachbar)),reiche=mapOf(bot.id to Reich(),mensch.id to Reich()),nummer=3)
        val sitzung = SpielSitzung(SpielZustand(spieler=listOf(bot,mensch),karte=karte,kapitel=k,regelprofilId=Regelprofil.MK3_ID))
        assertTrue(BotKoordinator(sitzung).schritt())
        val neu = sitzung.zustand.kapitel!!
        assertEquals(frei,neu.von(bot.id).single { it.typ==GOLDMINE }.feld)
        assertEquals(Fahrzeug.KUTSCHE,neu.fahrten.single().mittel)
    }

    private fun start(mitFestland: Boolean): SpielZustand {
        // Die zwei voll belegbaren Sechserinseln stehen zuerst in der Vorkommensliste.
        val orte = if (mitFestland) inseln + festland else inseln
        val wald = orte.map { angrenzendeFelder(it)[1] }
        val lehm = orte.map { RohstoffVorkommen(angrenzendeFelder(it)[0],VorkommensArt.LEHM) }
        val felder = orte.flatMap { KartenHexagon(it,if (it in inseln) 1 else 3).felder() }.distinct()
        val karte = Spielkarte(id="inseln",name="Zwei Inseln",hexagon=KartenHexagon(radius=12),
            formatVersion=AKTUELLE_KARTEN_FORMAT_VERSION,vorkommen=lehm,
            gelaendefelder=felder.map { GelaendeFeld(it,if (it in wald) GelaendeTyp.WALD else GelaendeTyp.EBENE) })
        return SpielZustand(spieler=spieler,karte=karte).kapitelStart()
    }

    @Test fun botsHaltenAbstandZumMenschenInEuropaUndZueinander() {
        val europa = KartenEcke(-75,-22)
        val maerkte = aufstellung("eurasien-afrika-6-kontinental-erweitert.json", europa)
        assertEquals(europa, maerkte.first())
        // Früher standen sowohl in Europa als auch in Westafrika zwei Märkte nur vier Kanten auseinander.
        assertTrue("Erste fünf Märkte: $maerkte", kleinsterAbstand(maerkte.take(5)) >= 14)
        assertTrue("Alle Märkte: $maerkte", kleinsterAbstand(maerkte) >= 10)
    }

    @Test fun auchDerLetzteBotHatAufDemKompaktenDoppelkontinentPlatzFuerVierRinge() {
        val maerkte = aufstellung("eurasien-afrika-1-kompakt.json")
        assertTrue("Sieben Märkte: $maerkte", kleinsterAbstand(maerkte) >= 8)
    }

    @Test fun siebenGruendungenHaltenAuchBeiKnappenLehmfeldernFremdeRingeFrei() {
        val teilnehmer = List(7) { i -> Spieler(SpielerId("P$i"),"P$i") }
        for (datei in listOf("westeros-4-gross.json","westeros-5-kontinental.json")) {
            val karte = KartenRessourcen.vorlage(datei).alsSpielkarte()
            val spiel = SpielSitzung(SpielZustand(spieler=teilnehmer,karte=karte).kapitelStart())
            for (s in teilnehmer) {
                val z = spiel.zustand
                val platz = requireNotNull(z.startvorschlag())
                val plan = buildList {
                    add(Auftrag(Vorgang.BAU,bau=BAHNHOF,ecke=platz.ecke))
                    for ((typ,feld) in platz.felder) {
                        assertNull(z.kapitel!!.ringsperre(s.id,feld))
                        add(Auftrag(Vorgang.BAU,bau=typ,feld=feld))
                    }
                    add(Auftrag(Vorgang.ENDE))
                }
                spiel.aktionenAtomarAnwenden(plan.map(z::auftrag)).getOrThrow()
            }
            assertEquals(Spielabschnitt.REGULAER,spiel.zustand.spielabschnitt)
        }
    }

    private fun kleinsterAbstand(orte: List<KartenEcke>) = orte.indices.drop(1).minOf { i ->
        orte.take(i).minOf(orte[i]::gitterAbstand)
    }

    private fun aufstellung(datei: String, mensch: KartenEcke? = null): List<KartenEcke> {
        val karte = KartenRessourcen.vorlage(datei).alsSpielkarte()
        val teilnehmer = List(7) { i ->
            val steuerung = if (i == 0 && mensch != null) SpielerSteuerung.MENSCH else SpielerSteuerung.BOT
            Spieler(SpielerId("P$i"), "P$i", steuerung = steuerung)
        }
        val z = SpielZustand(spieler = teilnehmer, karte = karte).kapitelStart()
        val sitzung = SpielSitzung(z)
        if (mensch != null) {
            val platz = karte.startalternativen(emptyList()).first { it.ecke == mensch }
            val plan = buildList {
                add(Auftrag(Vorgang.BAU, bau = BAHNHOF, ecke = mensch))
                for ((typ, feld) in platz.felder) add(Auftrag(Vorgang.BAU, bau = typ, feld = feld))
                add(Auftrag(Vorgang.ENDE))
            }
            sitzung.aktionenAtomarAnwenden(plan.map(z::auftrag)).getOrThrow()
        }
        val bots = BotKoordinator(sitzung)
        repeat(teilnehmer.count { it.steuerung == SpielerSteuerung.BOT }) { assertTrue(bots.schritt()) }
        assertEquals(Spielabschnitt.REGULAER, sitzung.zustand.spielabschnitt)
        val k = requireNotNull(sitzung.zustand.kapitel)
        return teilnehmer.map { s ->
            val bauten = k.von(s.id)
            val ort = bauten.single { it.typ == BAHNHOF }.ecke!!
            if (s.steuerung == SpielerSteuerung.BOT) {
                assertEquals(1, ort.ring(bauten.single { it.typ == ACKERBAU }.feld!!))
            }
            ort
        }
    }

    @Test fun beideBotsLassenVolleInselnFreiUndKoennenWachsen() {
        val z = start(true)
        assertEquals(angrenzendeFelder(inseln.first()).toSet(),z.startvorschlag()!!.felder.values.toSet())
        val sitzung = SpielSitzung(z)
        val bots = BotKoordinator(sitzung)
        repeat(2) { assertTrue(bots.schritt()) }
        val k = sitzung.zustand.kapitel!!
        for (s in spieler) {
            val bauten = k.von(s.id)
            val markt = bauten.single { it.typ==BAHNHOF }.ecke!!
            assertTrue(festland.any { e -> angrenzendeFelder(e).any { markt.ring(it)<=2 } })
            assertEquals(1,markt.ring(bauten.single { it.typ==ACKERBAU }.feld!!))
            assertEquals(1,markt.ring(bauten.single { it.typ==FOERSTER }.feld!!))
        }
        repeat(8) { assertTrue(bots.schritt()) }
        for (s in spieler) assertTrue(sitzung.zustand.kapitel!!.von(s.id).size>7)
        assertEquals(sitzung.zustand,sitzung.alsGespeichertesSpiel(1).aktuellerZustand())
    }

    @Test fun beiGleicherVersorgungZaehltSchonEinZusaetzlicherBauplatz() {
        val z = start(false)
        val welt = requireNotNull(z.karte)
        val groessereInsel = angrenzendeFelder(inseln.last())
        val zusaetzlich = groessereInsel.first().kanten().flatMap(::angrenzendeFelder)
            .first { it !in welt.landNachPosition }
        val erweitert = welt.copy(gelaendefelder=welt.gelaendefelder + GelaendeFeld(zusaetzlich,GelaendeTyp.EBENE))
        val sitzung = SpielSitzung(z.copy(karte=erweitert))
        val bots = BotKoordinator(sitzung)
        assertTrue(bots.schritt())
        val felder = sitzung.zustand.kapitel!!.von(spieler.first().id).mapNotNull { it.feld }
        assertTrue(felder.all { it in groessereInsel || it==zusaetzlich })
        assertTrue(bots.schritt())
        assertEquals(Spielabschnitt.REGULAER,sitzung.zustand.spielabschnitt)
    }

    @Test fun reineInselkarteBleibtSpielbarUndBegonnenerMarktBleibtErhalten() {
        val z = start(false)
        val sitzung = SpielSitzung(z)
        val ort = z.startvorschlag()!!.ecke
        sitzung.aktionAnwenden(z.auftrag(Auftrag(Vorgang.BAU,bau=BAHNHOF,ecke=ort))).getOrThrow()
        val geladen = sitzung.alsGespeichertesSpiel(1).sitzung()
        val bots = BotKoordinator(geladen)
        repeat(2) { assertTrue(bots.schritt()) }
        assertEquals(Spielabschnitt.REGULAER,geladen.zustand.spielabschnitt)
        assertEquals(ort,geladen.zustand.kapitel!!.von(spieler.first().id).single { it.typ==BAHNHOF }.ecke)
        assertEquals(14,geladen.zustand.kapitel!!.bauten.size)
    }
}
