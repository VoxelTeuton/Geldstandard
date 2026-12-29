package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.*
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

enum class Lernuebung(val titel: String, val vergleich: Boolean = false) {
    TEICH("Fisch und Fleisch"),
    ANGEBOT("Eine Ware reservieren"),
    LAGERPLATZ("81 von 80 Plätzen"),
    PASS("Die Bank am Pass"),
    AUSLAND("Preise am Westkai"),
    OEL("Ein zweiter Frachter"),
    BANK("Die Grenze für Anleihen"),
    DIPLOMATIE("Waffenstillstand am Pass"),
    BEWEGUNG("Truppen und Nachschub"),
    ZAHLUNG("Die letzte Lieferung"),
    RESERVE("Reserve oder Ausbau", true),
    TREIBSTOFF("Treibstoff für die Küste", true),
    ZEIT("Das erste Schiff", true),
    GRENZE("Zugang zum Pass", true),
}

private val filiale = KartenFeld(0, 0, DreieckHaelfte.UNTEN)
private val wasserOel = KartenFeld(6, -1, DreieckHaelfte.OBEN)
private val fischer = KartenFeld(-4, -5, DreieckHaelfte.UNTEN)

/** Vorbereitete Aufgaben verwenden einen eigenen Satz Vorräte, niemals die laufende Planung. */
fun Lernpartie.uebungStarten(art: Lernuebung): Lernpartie {
    require(runde == 4 && weg == null && uebung == null)
    val basis = sitzung.zustand
    val ich = basis.spieler.first()
    val lager = requireNotNull(basis.lagerwirtschaft)
    val vorrat = rohstoffe(NAHRUNG to 6, KOHLE to 6, SCHWEROEL to 7, BRETTER to 12, ZIEGEL to 10,
        STAHL to 12, DIESEL to 4)
    val bestand = when (art) {
        // Zwei Häfen, Aufwertung, zwei Frachter und die Bohrinsel.
        Lernuebung.OEL -> vorrat + (STAHL to 17)
        // Eine Einheit für den Handel, zwei für den Hafen und zehn für Bohrturm und Raffinerie.
        Lernuebung.TREIBSTOFF -> vorrat + mapOf(STAHL to 13, ZIEGEL to 5, DIESEL to 1)
        Lernuebung.ZEIT -> vorrat + mapOf(STAHL to 5, ZIEGEL to 5, DIESEL to 1)
        Lernuebung.LAGERPLATZ -> vorrat + (STAMM to (81 - vorrat.values.sum() - ertrag.values.sum() + verbrauch.values.sum()))
        Lernuebung.ZAHLUNG -> emptyMap()
        else -> vorrat
    }
    val start = basis.copy(
        spieler = listOf(ich.copy(rohstoffe = bestand)) + basis.spieler.drop(1),
        lagerwirtschaft = lager.copy(hauptbestaende = lager.hauptbestaende + (ich.id to bestand)),
    )
    val probe = SpielSitzung(start)
    with(probe) {
        when (art) {
            Lernuebung.TEICH -> {
                betrieb(Lotsenbucht.viehhof, VIEHHOF)
                betrieb(Lotsenbucht.metzger, METZGER)
                betrieb(fischer, ANGLER)
                plane(SpielAktion.ZugBeenden)
                nachbarzuege()
            }
            Lernuebung.BANK, Lernuebung.AUSLAND, Lernuebung.RESERVE, Lernuebung.ZEIT, Lernuebung.TREIBSTOFF -> {
                geschaeft(1, STAHL, 1, 10, true)
                geschaeft(1, BRETTER, 3, 15)
                geschaeft(1, ZIEGEL, 2, 8)
                if (art == Lernuebung.TREIBSTOFF) geschaeft(2, SCHWEROEL, 1, 2)
                if (art == Lernuebung.BANK || art == Lernuebung.ZEIT) betrieb(Lotsenbucht.bank, GESCHAEFTSBANK)
                else plane(SpielAktion.EckGebaeudeBauen(aktiv, Lotsenbucht.kai, EckGebaeudeTyp.HAFEN))
                plane(SpielAktion.ZugBeenden)
                nachbarzuege()
            }
            Lernuebung.OEL -> {
                plane(SpielAktion.EckGebaeudeBauen(aktiv, Lotsenbucht.kai, EckGebaeudeTyp.HAFEN))
                plane(SpielAktion.FrachtschiffBauen(aktiv, Lotsenbucht.kai))
                plane(SpielAktion.ZugBeenden)
                nachbarzuege()
                plane(SpielAktion.EckGebaeudeBauen(aktiv, Lotsenbucht.insel, EckGebaeudeTyp.HAFEN,
                    Seeanschluss(Lotsenbucht.kai, zustand.flotte.single().id)))
            }
            Lernuebung.DIPLOMATIE, Lernuebung.BEWEGUNG, Lernuebung.GRENZE -> {
                plane(SpielAktion.SchieneBauen(aktiv, Lotsenbucht.luecke))
                betrieb(filiale, GESCHAEFTSBANK)
                plane(SpielAktion.ZugBeenden)
                nachbarzuege(krieg = true)
            }
            Lernuebung.ZAHLUNG -> {
                plane(SpielAktion.BelegungAbreissen(aktiv, KartenOrt.Feld(Lotsenbucht.innen[0])))
                plane(SpielAktion.BelegungAbreissen(aktiv, KartenOrt.Feld(Lotsenbucht.zweiteKohle)))
            }
            else -> Unit
        }
    }
    return Lernpartie(probe, gruendung = false, uebung = art)
}

internal fun Lernpartie.uebungsauftrag(art: Lernuebung): Lernauftrag = with(Lotsenbucht) {
    val ich = stand.spieler.first().id
    val ost = stand.spieler[2].id
    fun wahl(text: String, ort: KartenOrt? = null, schritt: Int = stufe + 1,
             tun: SpielSitzung.() -> Unit) = Lernwahl(text, ort) {
        val neu = kopie().apply(tun)
        Lernpartie(neu, gruendung = false, uebung = art, stufe = schritt, wirkung = text)
    }
    fun frage(ziel: String, grund: String, vararg wahl: Lernwahl) = Lernauftrag(art.titel, ziel, grund, wahl.toList())
    fun ende(text: String) = Lernauftrag("Übung abgeschlossen", text, "Deine Lernpartie ist unverändert.", emptyList())
    fun menge(ware: Rohstoff) = bestand[ware] ?: 0
    when (art) {
        Lernuebung.RESERVE, Lernuebung.ZEIT, Lernuebung.TREIBSTOFF, Lernuebung.GRENZE -> vergleich(art)
        Lernuebung.TEICH -> when (stufe) {
            0 -> frage("Gewinne aus zwei Fleisch und einem Fisch drei Nahrung.", "Der Fischer braucht eine Wolle für sein Netz.",
                wahl("Ein Netz auswerfen", KartenOrt.Feld(fischer)) { lauefe(fischer, 1) })
            1 -> frage("Verarbeite beide Zutaten in der Metzgerei.", "Fisch und Fleisch teilen sich das Laufkontingent.",
                wahl("2 Fleisch und 1 Fisch verarbeiten", KartenOrt.Feld(metzger)) {
                    lauefe(metzger, 2)
                    plane(SpielAktion.VerarbeitungAusfuehren(zustand.zugStatus!!.zugId, metzger, 1, FISCH))
                })
            else -> ende("Aus zwei Rezepten wurden ${menge(NAHRUNG) - (vorher[NAHRUNG] ?: 0)} Nahrung. Im Lager bleibt ${menge(WOLLE)} Wolle.")
        }
        Lernuebung.ANGEBOT -> when (stufe) {
            0 -> frage("Biete vier Stahl für 40 Mark öffentlich an.", "Mindestens zwei Einheiten müssen abgenommen werden.",
                wahl("Angebot einstellen") {
                    plane(SpielAktion.HandelsangebotErstellen(aktiv, angeboteneRohstoffe = mapOf(STAHL to 4),
                        geforderterGeldbetrag = Geld.mark(40), mindestabnahme = 2, kuerzel = "MH"))
                })
            1 -> frage("Vier Stahl sind reserviert. Lehmau möchte zwei kaufen.",
                "Öffentliche Angebote laufen am Rundenende ab. Die Restmenge bleibt bis dahin gebunden.",
                wahl("Zwei Stahl an Lehmau verkaufen") {
                    plane(SpielAktion.HandelsangebotAnnehmen(zustand.spieler[1].id, zustand.handelsAngebote.last().id, 2, "LA"))
                },
                wahl("Angebot zurückziehen") {
                    plane(SpielAktion.HandelsangebotZurueckziehen(aktiv, zustand.handelsAngebote.last().id))
                })
            else -> ende("Im Plan bleiben ${menge(STAHL)} Stahl und ${konto.zuMarkString()}. " +
                "Offene Angebote: ${stand.handelsAngebote.count { it.status == HandelsAngebotStatus.OFFEN }}.")
        }
        Lernuebung.LAGERPLATZ -> {
            val zuviel = LagerAuswertung.ueberschuesse(stand, ich).sumOf { it.menge }
            if (zuviel == 0) ende("Alle Vorräte finden Platz. Es bleiben ${menge(BRETTER)} Bretter und ${menge(ZIEGEL)} Ziegel.")
            else frage("$zuviel Einheit zu viel. Wie löst du den Engpass?", "Ein Lager schafft 40 Plätze. Stämme haben noch keinen Marktpreis.",
                wahl("Lager anbauen", KartenOrt.Feld(lager)) { betrieb(lager, LAGER) },
                wahl("Überschuss entsorgen") { platzSchaffen() })
        }
        Lernuebung.PASS -> when (stufe) {
            0 -> frage("Schließe die letzte Lücke nach Eisenfels.", "Die letzte Schiene kostet ein Brett und einen Stahl.",
                wahl("Gleis verbinden", KartenOrt.Kante(luecke)) { plane(SpielAktion.SchieneBauen(aktiv, luecke)) })
            1 -> frage("Teste den Bankplatz am eigenen Gleis.", "Anlagen außerhalb der Ringe brauchen einen nutzbaren Anschluss.",
                wahl("Filiale errichten", KartenOrt.Feld(filiale)) { betrieb(filiale, GESCHAEFTSBANK) })
            else -> {
                val platz = AnleihenAuswertung.bankangebote(stand, ich).single()
                ende("Mühlheim hat ${platz.frei} freien Bankplatz für höchstens ${platz.maxLaufzeit} Runden. " +
                    "Für Eisenfels sind ${AnleihenAuswertung.bankangebote(stand, ost).size} Filialen erreichbar.")
            }
        }
        Lernuebung.AUSLAND -> {
            val punkte = AussenhandelsAuswertung.hafenpunkte(stand, ich)
            fun preis(n: Int, p: Int, art: AussenhandelsArt) =
                AussenhandelsAuswertung.gesamtpreis(stand.marktpreise.getValue(ZIEGEL), n, p, art).zuMarkString()
            if (stufe == 0) frage("Ein Ziegel kostet im Inland 4 Mark. Wähle eine Einfuhr am Westkai.",
                "Ein Hafenpunkt kostet beim ersten Ziegel ${preis(1, 1, AussenhandelsArt.IMPORT)}, zwei kosten ${preis(1, 2, AussenhandelsArt.IMPORT)}. Ein Export bringt ${preis(1, punkte, AussenhandelsArt.EXPORT)}.",
                *listOf(1, 2, 4).map { n ->
                    wahl("$n Ziegel für ${preis(n, punkte, AussenhandelsArt.IMPORT)}") {
                        val art = AussenhandelsArt.IMPORT
                        plane(SpielAktion.MitAuslandHandeln(aktiv, ZIEGEL, n,
                            AussenhandelsAuswertung.gesamtpreis(vorschauZustand, aktiv, ZIEGEL, n, art), art))
                    }
                }.toTypedArray())
            else ende("Jetzt lagern ${menge(ZIEGEL)} Ziegel. Der nächste Ziegel kostet im selben Zug " +
                AussenhandelsAuswertung.gesamtpreis(stand, ich, ZIEGEL, 1, AussenhandelsArt.IMPORT).zuMarkString() + ".")
        }
        Lernuebung.OEL -> when (stufe) {
            0 -> frage("Der Frachter bedient bereits Ölholm. Erweitere den Westkai für Wasseröl.", "Ein Großhafen hat zwei Liegeplätze.",
                wahl("Großhafen und Frachter bauen", KartenOrt.Ecke(kai)) {
                    plane(SpielAktion.EckGebaeudeAufwerten(aktiv, kai, EckGebaeudeTyp.GROSSHAFEN))
                    plane(SpielAktion.FrachtschiffBauen(aktiv, kai))
                })
            1 -> frage("Baue für ${BOHRTURM.kosten.getValue(STAHL)} Stahl eine Bohrinsel und lass den neuen Frachter das Öl abholen.", "Angrenzende Bohrinseln teilen sich einen Auftrag.",
                wahl("Bohrinsel anschließen", KartenOrt.Feld(wasserOel)) {
                    plane(SpielAktion.Offshore.BohrinselBauen(aktiv, wasserOel))
                    val schiff = FlottenAuswertung.freieFrachter(vorschauZustand, aktiv).single()
                    plane(SpielAktion.Offshore.OelauftragSetzen(aktiv, wasserOel, kai, schiff.id))
                    plane(SpielAktion.ZugBeenden)
                    nachbarzuege()
                })
            else -> ende("Der Frachter hat ${menge(ROHOEL)} Rohöl geliefert. Der erste Frachter versorgt weiterhin Ölholm.")
        }
        Lernuebung.BANK -> {
            val wert = AnleihenAuswertung.bankMarktwert(stand, ich)
            val platz = AnleihenAuswertung.bankangebote(stand, ich).single()
            if (stufe == 0) frage("Marktwert ${wert.zuMarkString()}, Geldkonto ${konto.zuMarkString()}. Wähle die Laufzeit für 10 Mark.",
                "Grenze je Emission ${wert.geteiltDurch(10).zuMarkString()}. ${platz.frei} Plätze, höchstens ${platz.maxLaufzeit} Runden. Die Bank verlangt mindestens den Leitzins.",
                *listOf(2, 3).map { n -> wahl("$n Zinsrunden zu 2 %", KartenOrt.Feld(bank)) {
                    plane(SpielAktion.AnleiheEmittieren(aktiv, Geld.mark(10), 200, n, zeichnung =
                        AnleiheZeichnung("MH", AnleiheUnterschriften("MH", AnleiheUnterschriften.BANK))))
                } }.toTypedArray())
            else ende("Konto ${konto.zuMarkString()}. Die Bank erhält je Runde 0,20 Mark. Tilgung in Runde ${stand.anleihen.values.single().faelligkeitsRunde}.")
        }
        Lernuebung.DIPLOMATIE -> when (stufe) {
            0 -> frage("Eisenfels hat den Krieg erklärt. Biete einen Waffenstillstand an.", "Ein offenes Angebot sperrt den Zugabschluss.",
                wahl("Waffenstillstand anbieten", KartenOrt.Kante(luecke)) {
                    plane(SpielAktion.WaffenstillstandAnbieten(aktiv, zustand.konflikte.single().id, ost))
                })
            1 -> frage("Der Vertrag liegt Eisenfels vor. Prüfe den Abschluss.", "Erst eine Antwort gibt den Zug wieder frei.",
                wahl("Abschluss und Annahme prüfen") {
                    check(planungsAktionAnwenden(SpielAktion.ZugBeenden).isFailure)
                    plane(SpielAktion.WaffenstillstandAnnehmen(ost, zustand.konflikte.single().id, aktiv))
                    plane(SpielAktion.ZugBeenden)
                })
            else -> ende("Zunächst war der Zug gesperrt. Nach Annahme bleiben ${stand.konflikte.size} Konflikte. Niemand übernimmt die Schulden der Gegenseite.")
        }
        Lernuebung.BEWEGUNG -> {
            val kampf = MilitaerAuswertung.kampfvorschau(3, 2)
            if (stufe == 0) frage("Sichere die Zufahrt zum Pass. Ein Panzer kostet 3 Stahl und 2 Diesel.",
                "Pro Kante auf dem Gleis 1 Diesel, im Gelände 2, am Gebirge 5. Ein Kriegsschiff braucht 1 Schweröl. Bei drei gegen zwei bleiben ${kampf.angreifer.uebrig} Angreifer und ${kampf.verteidiger.uebrig} Verteidiger.",
                wahl("Panzer am Bahnhof bauen", KartenOrt.Kante(KartenKante.zwischen(hbf, zumPass.first()))) {
                    plane(SpielAktion.KriegsEinheitBauen(aktiv, KriegsEinheitTyp.PANZER, KartenKante.zwischen(hbf, zumPass.first())))
                })
            else ende("Die Einheit steht auf dem Gleis. Es bleiben ${menge(STAHL)} Stahl und ${menge(DIESEL)} Diesel. Eine freie Zufahrt kann eine Belagerung unterbrechen.")
        }
        Lernuebung.ZAHLUNG -> if (stufe == 0) frage("Was passiert, wenn der Kohlenachschub endet?", "Ein freiwilliger Bau oder Abriss rechtfertigt keinen Schuldenstrich.",
            wahl("Nächsten Zug prüfen") {
                plane(SpielAktion.ZugBeenden)
                nachbarzuege()
            })
        else if (stufe == 1) frage("Die Versorgung ist um ${-menge(KOHLE)} Kohle im Minus. Welcher Ausweg bleibt?", "Prüfe Handel und Finanzierung, bevor du aufgibst.",
            wahl("3 Kohle für 6 Mark kaufen") { geschaeft(1, KOHLE, 3, 6) })
        else ende("Die Lieferung deckt die Pflicht. Es bleiben ${konto.zuMarkString()}.")
    }
}
