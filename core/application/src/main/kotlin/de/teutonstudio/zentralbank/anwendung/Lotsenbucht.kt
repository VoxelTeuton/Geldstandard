package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.LagerAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleStandardSpiel
import kotlinx.serialization.json.Json

/** Die Übung hat eine eigene Karte und feste Nachbarzüge. Alle Buchungen laufen über mk3. */
internal object Lotsenbucht {
    val hbf = KartenEcke(-10, 0)
    val lehmau = KartenEcke(0, -12)
    val eisenfels = KartenEcke(10, 0)
    val pass = KartenEcke(0, 0)
    val luecke = KartenKante.zwischen(pass, KartenEcke(2, 0))
    val kai = KartenEcke(-6, 8)
    val insel = KartenEcke(0, 16)
    val innen = angrenzendeFelder(hbf)
    val aussen = KartenFeld(0, -9, DreieckHaelfte.UNTEN)
    val lehm = KartenFeld(-1, -7, DreieckHaelfte.OBEN)
    val eisen = KartenFeld(-2, -4, DreieckHaelfte.OBEN)
    val brenner = KartenFeld(-1, -6, DreieckHaelfte.UNTEN)
    val zweiteKohle = KartenFeld(-2, -5, DreieckHaelfte.OBEN)
    val schreiner = innen[5]
    val stahlwerk = KartenFeld(0, -5, DreieckHaelfte.OBEN)
    val bank = KartenFeld(-2, -4, DreieckHaelfte.UNTEN)
    val viehhof = KartenFeld(1, -5, DreieckHaelfte.UNTEN)
    val metzger = KartenFeld(1, -5, DreieckHaelfte.OBEN)
    val bohrturm = KartenFeld(0, -4, DreieckHaelfte.OBEN)
    val raffinerie = KartenFeld(0, -4, DreieckHaelfte.UNTEN)
    val lager = KartenFeld(-1, -4, DreieckHaelfte.UNTEN)
    val inseloel = angrenzendeFelder(insel)[4]
    val zumKai = (1..4).map { KartenEcke(-10 + it, it * 2) }
    val zumPass = (1..5).map { KartenEcke(-10 + 2 * it, 0) }

    fun start(): SpielSitzung {
        val text = requireNotNull(javaClass.getResourceAsStream("/karten/tutorial/lotsenbucht.json")) {
            "Die Karte Lotsenbucht fehlt."
        }.bufferedReader().use { it.readText() }
        val karte = Json.decodeFromString<KartenVorlage>(text)
        val vorrat = rohstoffe(NAHRUNG to 6, KOHLE to 6, BRETTER to 6, ZIEGEL to 8, SCHWEROEL to 7)
        val korb = rohstoffe(BRETTER to 1, ZIEGEL to 1, STAHL to 1)
        val start = erstelleStandardSpiel(listOf("Mühlheim", "Lehmau", "Eisenfels"))
        return SpielSitzung(start.copy(
            karte = karte.alsSpielkarte(), warenkorb = korb, inflationsWarenkorb = korb,
            spieler = start.spieler.map { it.copy(geldkonto = Geld.mark(40), rohstoffe = vorrat) },
        ).neuesRegelprofil())
    }

    fun istOffen(stand: SpielZustand): Boolean {
        val netz = stand.karte?.belegung ?: return false
        val ich = stand.spieler.first().id
        return netz.seewege.any { it.besitzer == ich && setOf(it.hafenA, it.hafenB) == setOf(kai, insel) } &&
            listOf(kai, insel).all { ort ->
                val hafen = netz.eckenNachPosition[ort]
                hafen?.besitzer == ich && hafen.zustand == BauwerkZustand.INTAKT &&
                    hafen.typ.frachterLiegeplaetze > 0
            } && AussenhandelsAuswertung.hafenpunkte(stand, ich) >= 2
    }
}

internal val SpielSitzung.aktiv get() = requireNotNull(zustand.aktiverSpieler)
internal fun SpielSitzung.plane(aktion: SpielAktion) {
    planungsAktionAnwenden(aktion).getOrThrow()
}

internal fun SpielSitzung.betrieb(feld: KartenFeld, typ: BauteilTyp) {
    val anlage = if (typ == GESCHAEFTSBANK) FeldAnlage.Geschaeftsbank else FeldAnlage.Wirtschaftsregion(typ)
    plane(SpielAktion.AnlageErrichten(aktiv, feld, anlage))
}

internal fun SpielSitzung.lauefe(feld: KartenFeld, anzahl: Int) {
    plane(SpielAktion.VerarbeitungAusfuehren(requireNotNull(zustand.zugStatus).zugId, feld, anzahl))
}

internal fun SpielSitzung.gleise(weg: List<KartenEcke>) {
    (listOf(Lotsenbucht.hbf) + weg).zipWithNext { a, b -> plane(SpielAktion.SchieneBauen(aktiv, KartenKante.zwischen(a, b))) }
}

internal fun SpielSitzung.nachbarnGruenden() = with(Lotsenbucht) {
    fun aufbau(ort: KartenEcke, anlagen: List<BauteilTyp?>, vararg wege: List<KartenEcke>) {
        val id = aktiv
        val plaetze = angrenzendeFelder(ort)
        plane(SpielAktion.StartaufstellungBestaetigen(id, buildList {
            add(SpielAktion.HauptbahnhofPlatzieren(id, ort))
            for (weg in wege) (listOf(ort) + weg).zipWithNext { a, b ->
                add(SpielAktion.SchieneBauen(id, KartenKante.zwischen(a, b)))
            }
            anlagen.forEachIndexed { i, typ ->
                if (typ != null) add(SpielAktion.AnlageErrichten(id, plaetze[i], FeldAnlage.Wirtschaftsregion(typ)))
            }
        }))
    }
    aufbau(lehmau, listOf(KOHLEMINE, METZGER, VIEHHOF, ZIEGELBRENNER, null, LEHMINE),
        (1..4).map { KartenEcke(-2 * it, -12) }, (1..5).map { KartenEcke(2 * it, -12) })
    aufbau(eisenfels, listOf(KOHLEMINE, METZGER, VIEHHOF, STAHLFABRIK, null, EISENMINE),
        (1..4).map { KartenEcke(10 - 2 * it, 0) }, (1..4).map { KartenEcke(10 - it, it * 2) },
        listOf(KartenEcke(12, 0)))
}

internal fun SpielSitzung.nachbarzuege(krieg: Boolean = false) = with(Lotsenbucht) {
    val runde = zustand.rundenzähler
    for (ort in listOf(lehmau, eisenfels)) {
        val felder = angrenzendeFelder(ort)
        if (runde == 1) betrieb(felder[4], if (ort == eisenfels) SCHREINER else LAGER)
        if (runde == 2 && ort == eisenfels) betrieb(KartenFeld(2, 5, DreieckHaelfte.UNTEN), FOERSTER)
        if (runde in 3..4 && ort == eisenfels) lauefe(felder[4], 2)
        if (runde == 4 && ort == eisenfels) betrieb(KartenFeld(0, 5, DreieckHaelfte.OBEN), LAGER)
        if (runde <= 3) lauefe(felder[3], if (ort == lehmau) 2 else 1)
        if (krieg && ort == eisenfels) plane(SpielAktion.KriegErklaeren(aktiv, zustand.spieler.first().id))
        plane(SpielAktion.ZugBeenden)
    }
    check(aktiv == zustand.spieler.first().id)
}

internal fun SpielSitzung.geschaeft(partner: Int, ware: Rohstoff, menge: Int, mark: Long, verkauf: Boolean = false) {
    val nummer = HandelsAngebotId(zustand.naechsteAngebotsNummer)
    val angebot = SpielAktion.HandelsangebotErstellen(zustand.spieler[partner].id, aktiv,
        kuerzel = if (partner == 1) "LA" else "EF")
    plane(if (verkauf) angebot.copy(geforderteRohstoffe = mapOf(ware to menge), angebotenerGeldbetrag = Geld.mark(mark))
        else angebot.copy(angeboteneRohstoffe = mapOf(ware to menge), geforderterGeldbetrag = Geld.mark(mark)))
    plane(SpielAktion.HandelsangebotAnnehmen(aktiv, nummer, kuerzel = "MH"))
}

internal fun SpielSitzung.stahlexport() {
    val art = AussenhandelsArt.EXPORT
    val preis = AussenhandelsAuswertung.gesamtpreis(vorschauZustand, aktiv, STAHL, 1, art)
    plane(SpielAktion.MitAuslandHandeln(aktiv, STAHL, 1, preis, art))
}

internal fun SpielSitzung.platzSchaffen() {
    for (rest in LagerAuswertung.ueberschuesse(vorschauZustand, aktiv)) {
        val getreide = minOf(rest.menge,rest.bestand.getOrDefault(GETREIDE,0))
        val entsorgen = rohstoffe(GETREIDE to getreide, STAMM to rest.menge-getreide)
        plane(SpielAktion.LagerAktion.UeberschussBehandeln(aktiv, rest.standort, emptyMap(), entsorgen))
    }
}
