package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.aussen
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.bank
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.bohrturm
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.brenner
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.eisen
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.hbf
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.innen
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.insel
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.inseloel
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.kai
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.lager
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.lehm
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.luecke
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.metzger
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.raffinerie
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.schreiner
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.stahlwerk
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.viehhof
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.zumKai
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.zumPass
import de.teutonstudio.zentralbank.anwendung.Lotsenbucht.zweiteKohle
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.LagerAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.start.VorlagenKarten

enum class Lernweg { EIGEN, HANDEL }

internal enum class Lernziel { UNTERHALT, UEBERSCHUSS, GEPRUEFT }

class Lernwahl internal constructor(
    val text: String,
    val ort: KartenOrt? = null,
    val vertrag: Boolean = false,
    internal val ausfuehren: () -> Lernpartie,
)

data class Lernauftrag(
    val titel: String,
    val ziel: String,
    val grund: String,
    val wahlen: List<Lernwahl>,
    val zeigtAnleihe: Boolean = false,
)

/** Ein Schritt wird auf einer neuen Planung geprüft. Eine abgelehnte Aktion lässt die Vorlage intakt. */
class Lernpartie internal constructor(
    internal val sitzung: SpielSitzung = Lotsenbucht.start(),
    val weg: Lernweg? = null,
    val versorgt: Int = 0,
    private val erledigt: Set<Lernziel> = emptySet(),
    val wirkung: String = "",
    private val gruendung: Boolean = true,
    private val rueckkehr: Lernpartie? = null,
    val uebung: Lernuebung? = null,
    internal val stufe: Int = 0,
    internal val vorlage: Lernpartie? = null,
    internal val vergleiche: Map<SpielerStil, String> = emptyMap(),
) {
    companion object { fun neu() = Lernpartie() }

    val stand = if (fertig) sitzung.zustand else sitzung.vorschauZustand
    val runde = if (gruendung) 0 else sitzung.zustand.rundenzähler
    val fertig get() = versorgt == 3
    val konto = stand.spieler.first().geldkonto
    val bestand = stand.spieler.first().rohstoffe
    val vorher = sitzung.zustand.spieler.first().rohstoffe
    private val ich = stand.spieler.first().id
    private val netz = requireNotNull(stand.karte).belegung
    private val auswertung = if (fertig) null else sitzung.planAuswertung(ich)
    private val pflichten = auswertung?.verlauf?.bereiche.orEmpty().flatMap { it.pflichten }
    val ertrag = Rohstoff.entries.associateWith { typ ->
        pflichten.sumOf { (it.eigenversorgung[typ] ?: 0) + (it.auszahlbarerErtrag[typ] ?: 0) }
    }
    val verbrauch = Rohstoff.entries.associateWith { typ ->
        pflichten.sumOf { (it.eigenversorgung[typ] ?: 0) + (it.bedarf[typ] ?: 0) }
    }
    val auftrag by lazy { if (uebung == null) auftragErmitteln() else uebungsauftrag(uebung) }
    val probe get() = rueckkehr != null && !gruendung


    fun waehle(index: Int) = auftrag.wahlen[index].ausfuehren()
    fun freiesSpiel(): SpielZustand {
        check(fertig)
        val basis = sitzung.zustand
        return basis.copy(spieler = basis.spieler.map {
            if (it.id == ich) it else it.copy(steuerung = SpielerSteuerung.BOT)
        })
    }

    internal fun kopie() = SpielSitzung(sitzung.zustand, planungen = sitzung.planungen,
        einigungen = sitzung.einigungen, planungsRevision = sitzung.planungsRevision)

    private fun wahl(text: String, ort: KartenOrt? = null, effekt: String = text,
                     vertrag: Boolean = false, test: Boolean = false, neuerWeg: Lernweg? = weg,
                     lernziel: Lernziel? = null, aktion: SpielSitzung.() -> Unit = {}) = Lernwahl(text, ort, vertrag) {
        val neu = kopie().apply(aktion)
        Lernpartie(neu, neuerWeg, versorgt, if (lernziel == null) erledigt else erledigt + lernziel,
            effekt, gruendung, if (test) this else rueckkehr)
    }

    private fun bau(feld: KartenFeld, typ: BauteilTyp, test: Boolean = false): Lernwahl {
        val name = when (typ) {
            GESCHAEFTSBANK -> "Geschäftsbank"
            LEHMINE -> "Lehmmine"
            else -> VorlagenKarten.fuer(typ).titel
        }
        val kosten = typ.kosten.entries.joinToString(" und ") { (ware, menge) ->
            "$menge ${ware.name.lowercase().replaceFirstChar { it.uppercase() }}"
        }
        return wahl("$name bauen", KartenOrt.Feld(feld), if (gruendung) "$name steht im ersten Ring."
            else "$name eingeplant. Der Bau kostet $kosten.", test = test) { betrieb(feld, typ) }
    }

    private fun laufe(feld: KartenFeld, n: Int, text: String) =
        wahl(text, KartenOrt.Feld(feld), "$text · im Zugplan") { lauefe(feld, n) }

    private fun auftragErmitteln(): Lernauftrag {
        if (fertig) return Lernauftrag("Überfahrt geschafft", "Beide Häfen sind drei Züge in Folge versorgt.",
            "Erreicht in Runde $runde mit ${konto.zuMarkString()} und ${stand.anleihen.size} offenen Anleihen. " +
                if (weg == Lernweg.HANDEL) "Welchen Spielraum hattest du bei der Tilgung?" else "Die gesamte Strecke ist aus eigener Produktion entstanden.", emptyList())
        if (gruendung) return aufbau()
        if (probe) return versuch()
        if (runde <= 3) return eigenversorgung()
        if (weg == null) return Lernauftrag("Die Küste ruft",
            "Deine Betriebe tragen sich selbst. Willst du für eine frühere Überfahrt Handel treiben?",
            "Die eigene Produktion kostet Zeit. Verträge binden Vorräte und die Anleihe muss auch bei fallenden Preisen bedient werden.",
            listOf(wahl("Aus eigener Kraft", neuerWeg = Lernweg.EIGEN),
                wahl("Handel und Anleihe", neuerWeg = Lernweg.HANDEL)))
        return kueste()
    }

    private fun aufbau(): Lernauftrag {
        if (netz.ecken.isEmpty()) return Lernauftrag("Mühlheim gründen",
            "Versorge Mühlheim und verbinde später zwei Häfen für drei Züge. Setze zuerst den Hauptbahnhof.",
            "An dieser Ecke findest du Kohle, Ebene und Wald. Tippe auf die Markierung oder nutze die Bautaste.",
            listOf(wahl("Hauptbahnhof setzen", KartenOrt.Ecke(hbf), "Mühlheim steht. Neun Schienen sind frei.") {
                plane(SpielAktion.HauptbahnhofPlatzieren(aktiv, hbf))
            }))
        val wege = listOf("Westkai" to zumKai, "Pass" to zumPass).filter { (_, weg) ->
            netz.kanten.none { it.position.ende == weg.last() }
        }
        if (wege.isNotEmpty()) return Lernauftrag("Die Bahn ans Meer", "Verbinde den Westkai und den Pass mit Mühlheim.",
            "Vier Schienen führen zur Küste, fünf nach Osten. Die Lücke zu Eisenfels bleibt offen.",
            wege.map { (ziel, weg) -> wahl("${weg.size} Schienen zum $ziel", KartenOrt.Ecke(weg.last()),
                "$ziel ist an die Bahn angeschlossen.") { gleise(weg) } })
        val frei = listOf(2 to ACKERBAU, 1 to WINDMUEHLE, 0 to KOHLEMINE, 4 to FOERSTER)
            .filter { innen[it.first] !in netz.felderNachPosition }
        if (frei.isNotEmpty()) return Lernauftrag("Vom Korn zum Brot",
            "Setze Ackerbau, Mühle, Kohlemine und Förster rund um den Bahnhof. Ein Platz bleibt für die Bäckerei.",
            "Die vier Ringe liefern das Dreifache, Doppelte, Doppelte und Einfache. Der Bahnhof verbraucht jeden Zug 3 Nahrung und 3 Kohle.",
            frei.map { (i, typ) -> bau(innen[i], typ) })
        if (rueckkehr == null) return Lernauftrag("Wo soll die Bäckerei stehen?",
            "Drei Brote braucht dein Bahnhof. Vergleiche die Standorte in der Vorschau für Runde 1.",
            "Ein Getreide ergibt 2 Mehl. Daraus backst du 3 Brote. Im Innenring bleiben mehr Läufe für weitere Brote frei.",
            listOf(innen[3] to "Innenring", aussen to "Außenring").map { (feld, ring) ->
                wahl("Bäckerei im $ring", KartenOrt.Feld(feld), "Vorschau für den ersten Zug", test = true) {
                    betrieb(feld, BAECKER)
                    nachbarnGruenden()
                }
            })
        val baecker = auswertung!!.verlauf!!.bereiche.single().laufgrenzen.single { it.typ == BAECKER }
        val brote = baecker.benutzt * BAECKER.ertrag.getValue(NAHRUNG)
        val rest = bestand[NAHRUNG] ?: 0
        return Lernauftrag("Vorschau für Runde 1", "$brote ${if (brote == 1) "Brot" else "Brote"} aus eigener Produktion. " +
            "Von 6 Nahrung bleiben $rest im Lager.", "6 + $brote − 3 = $rest. Die Bäckerei nutzt ${baecker.benutzt} von ${baecker.maximum} möglichen Läufen.",
            buildList {
                if (rest >= 6) add(Lernwahl("Gründung bestätigen") {
                    Lernpartie(sitzung, gruendung = false, wirkung = "Lehmau und Eisenfels haben gegründet.")
                })
                add(Lernwahl("Bäckerei versetzen") { rueckkehr })
            })
    }

    private fun versuch(): Lernauftrag {
        val zurueck = Lernwahl("Zurück zum Entwurf") { requireNotNull(rueckkehr) }
        return when {
            runde == 1 && stahlwerk in netz.felderNachPosition -> Lernauftrag("Lehmau entscheidet",
                "Ohne Lieferung fehlen dir zwei Ziegel für die Lehmmine. Was passiert, wenn Lehmau ablehnt?",
                "Kein Hafen, kein Import. Das Angebot kostet 8 Mark. Probiere es in dieser Kopie.",
                if (konto == Geld.mark(40)) listOf(zurueck, wahl("2 Ziegel für 8 Mark kaufen", vertrag = true) {
                    plane(SpielAktion.ZugBeenden)
                    nachbarzuege()
                    geschaeft(1, ZIEGEL, 2, 8)
                    betrieb(lehm, LEHMINE)
                }) else listOf(zurueck))
            runde == 2 && lehm in netz.felderNachPosition && stahlwerk in netz.felderNachPosition ->
                Lernauftrag("Lieferung gesichert", "Die Lehmmine ist bezahlt. Es bleiben ${konto.zuMarkString()}.",
                    "Die Lieferung hat den Engpass behoben. Die Hauptpartie bleibt unverändert.", listOf(zurueck))
            runde == 2 -> Lernauftrag("Stahl auf Vorrat", "Vier Stahl sind fertig, aber nur noch ${bestand[KOHLE]} Kohle übrig.",
                "Ohne die zweite Mine kostet dich jeder weitere Doppel-Lauf zwei Kohle aus dem Lager.", listOf(zurueck))
            else -> Lernauftrag("Die Probeschiene", "Eine Schiene kostet ein Brett und einen Stahl. Der Stahl fehlt noch.",
                "Im Stahlwerk werden ein Eisen und eine Kohle zu zwei Stahl. Kohle versorgt auch deinen Bahnhof.", listOf(zurueck))
        }
    }

    private fun eigenversorgung(): Lernauftrag {
        fun fehlt(f: KartenFeld) = f !in netz.felderNachPosition
        if (runde == 1) {
            if (Lernziel.UNTERHALT !in erledigt) return Lernauftrag("Was kostet jeder Zug?",
                "Welche beiden Vorräte verbraucht der Hauptbahnhof laufend?",
                "Ackerbau → Windmühle → Bäckerei. Dazu kommt die Kohlemine. Der Lehmabbau braucht einmalig Baustoffe.",
                listOf(wahl("Nahrung und Kohle", KartenOrt.Ecke(hbf), "Richtig. Der Bahnhof braucht je 3 pro Zug.", lernziel = Lernziel.UNTERHALT),
                    wahl("Bretter und Ziegel", KartenOrt.Feld(lehm), "Das sind Baukosten. Was verbraucht der Bahnhof?")))
            if (Lernziel.UEBERSCHUSS !in erledigt) return Lernauftrag("Vorrat oder Überschuss?",
                "Im Lager liegen ${bestand[KOHLE]} Kohle. Wie viel hat die Mine zusätzlich zum Verbrauch geliefert?",
                "Vor dem Zug 6, Förderung 3, Verbrauch 3. Der Lagerbestand bleibt gleich.",
                listOf(wahl("Kein Überschuss", effekt = "Genau. Die Mine deckt gerade den Verbrauch.", lernziel = Lernziel.UEBERSCHUSS),
                    wahl("3 Kohle", effekt = "Drei Kohle gehen direkt an den Bahnhof. Rechne noch einmal."),
                    wahl("Schiene zur Probe", KartenOrt.Kante(luecke), test = true) { plane(SpielAktion.SchieneBauen(aktiv, luecke)) }))
            if (fehlt(schreiner)) return Lernauftrag("Aus Stämmen werden Bretter", "Besetze das letzte freie Feld am Bahnhof.",
                "Der Bau kostet 3 Bretter und 2 Ziegel. Der Förster stellt drei Stämme bereit.", listOf(bau(schreiner, SCHREINER)))
            if (!verarbeitet(schreiner)) return Lernauftrag("Der erste Auftrag", "Stelle sechs Bretter her.",
                "Ein Stamm ergibt zwei Bretter. Der Schreiner kann bereits im Bauzug arbeiten.",
                listOf(laufe(schreiner, 3, "3 Stämme zu 6 Brettern")))
            val minen = buildList {
                if (fehlt(eisen)) add(bau(eisen, EISENMINE))
                if (fehlt(lehm)) add(bau(lehm, LEHMINE))
                if (!fehlt(eisen) && fehlt(lehm)) add(wahl("Stahl zuerst ausprobieren", KartenOrt.Feld(stahlwerk),
                    "Alle Ziegel sind verbaut.", test = true) { betrieb(zweiteKohle, KOHLEMINE); betrieb(stahlwerk, STAHLFABRIK) })
            }
            if (minen.isNotEmpty()) return Lernauftrag("Baustoffe für morgen", "Sichere Eisen und Lehm für den nächsten Zug.",
                "Zwei Ziegel brauchst du noch für die Brennerei. Was bleibt, wenn du stattdessen gleich auf Stahl setzt?", minen)
        } else {
            if (fehlt(brenner)) return Lernauftrag("Die letzten Ziegel", "Wie stellst du die nächsten Ziegel selbst her?",
                "Minen fördern erst ab dem Folgezug. Die Brennerei kann den frischen Lehm sofort verarbeiten.",
                listOf(bau(brenner, ZIEGELBRENNER)))
            if (!verarbeitet(brenner)) return ziegel()
            if (fehlt(zweiteKohle)) return Lernauftrag("Stahl oder Reserve?", "Sichere zwei weitere Kohle pro Zug.",
                "Deine erste Mine deckt nur den Bahnhof. Was kostet es, Stahl schon heute herzustellen?",
                listOf(bau(zweiteKohle, KOHLEMINE), wahl("Stahlwerk ausprobieren", KartenOrt.Feld(stahlwerk),
                    "Zwei Läufe verbrauchen zwei Kohle.", test = true) { betrieb(stahlwerk, STAHLFABRIK); lauefe(stahlwerk, 2) }))
            if (runde == 3 && fehlt(stahlwerk)) return Lernauftrag("Vier Stahl aus eigener Kraft",
                "Behalte je sechs Nahrung und Kohle. Was fehlt für den Stahl?", "3 Kohle gehen an den Bahnhof, 2 ins Stahlwerk.",
                listOf(bau(stahlwerk, STAHLFABRIK)))
            if (runde == 3 && !verarbeitet(stahlwerk)) return stahl(2)
        }
        return abschluss()
    }

    private fun verarbeitet(feld: KartenFeld) = auswertung?.verlauf?.bereiche.orEmpty()
        .flatMap { it.laufgrenzen }.any { it.feld == feld && it.benutzt > 0 }

    private fun ziegel() = Lernauftrag("Nachschub sichern", "Lege zwei Ziegel für den weiteren Ausbau bereit.",
        "Die Brennerei verarbeitet zwei Lehm zu zwei Ziegeln.", listOf(laufe(brenner, 2, "2 Ziegel brennen")))

    private fun stahl(n: Int) = Lernauftrag("Stahl herstellen", "Erzeuge ${2*n} Stahl.",
        "Je Lauf brauchst du ein Eisen und eine Kohle.", listOf(laufe(stahlwerk, n, "$n Eisen zu ${2*n} Stahl")))

    private fun kueste(): Lernauftrag {
        val handel = weg == Lernweg.HANDEL
        val hafenrunde = if (handel) 6 else 8
        val abstand = runde - hafenrunde
        val oelstart = if (handel) 5 else 6
        // Bekannte Betriebe dürfen unabhängig voneinander in den Zugplan.
        if (abstand >= 2) {
            val n = if (abstand >= 3) 2 else 1
            val offen = buildList {
                if (!verarbeitet(brenner)) add(laufe(brenner, 2, "2 Ziegel brennen"))
                if (!verarbeitet(metzger)) add(laufe(metzger, 2, "2 Fleisch verarbeiten"))
                if (!verarbeitet(raffinerie)) add(laufe(raffinerie, n, "${2*n} Rohöl raffinieren"))
            }
            if (offen.isNotEmpty()) return Lernauftrag("Beide Häfen versorgen",
                "Halte den Seeweg offen. Plane selbst, in welcher Reihenfolge die Betriebe arbeiten.",
                "Jeder Hafen braucht eine Nahrung, eine Kohle und ein Schweröl. Das Ziegelwerk sichert den nächsten Bau.", offen)
        }
        if (!verarbeitet(brenner)) return ziegel()
        // Zwei Bohrtürme und eine Raffinerie brauchen zusammen 15 Stahl zusätzlich zum Hafenbau.
        if (runde <= 8 && !verarbeitet(stahlwerk)) return stahl(if (runde == 8 && !handel) 1 else 2)
        if (handel && runde <= 6) {
            val angebote = buildList {
                if (runde == 4) add(wahl("1 Stahl für 10 Mark verkaufen", vertrag = true) { geschaeft(1, STAHL, 1, 10, true) })
                if (runde == 6) add(wahl("10 Mark Anleihe zeichnen", KartenOrt.Feld(bank), "Zweimal 0,20 Mark Zinsen. Tilgung in Runde 9.", true) {
                    plane(SpielAktion.AnleiheEmittieren(aktiv, Geld.mark(10), 200, 2, zeichnung =
                        AnleiheZeichnung("MH", AnleiheUnterschriften("MH", AnleiheUnterschriften.BANK))))
                })
                if (runde == 6) add(wahl("1 Brett für 6 Mark kaufen", vertrag = true) { geschaeft(2, BRETTER, 1, 6) })
                else add(wahl("3 Bretter für 15 Mark kaufen", vertrag = true) { geschaeft(if (runde == 4) 1 else 2, BRETTER, 3, 15) })
                add(wahl("2 Ziegel für 8 Mark kaufen", vertrag = true) { geschaeft(1, ZIEGEL, 2, 8) })
            }
            val unterschrieben = sitzung.planFuer(ich)!!.eintraege.count {
                it.aktion is SpielAktion.HandelsangebotAnnehmen || it.aktion is SpielAktion.AnleiheEmittieren
            }
            val angebot = angebote.getOrNull(unterschrieben)
            if (angebot != null) return Lernauftrag(if (angebot.ort != null) "Finanzierung" else "Handelsangebot",
                when {
                    angebot.ort != null -> "Die Bank zahlt 10 Mark. Du schuldest zweimal 0,20 Mark Zinsen und in Runde 9 die 10 Mark."
                    runde >= 5 && unterschrieben == angebote.size - 2 -> "Eisenfels bietet dir Bretter an. Prüfe den Preis vor der Unterschrift."
                    else -> "Lehmau bietet ein Geschäft an. Prüfe dein Konto vor der Unterschrift."
                }, "Ein Vertrag ist im Zugplan bindend. Wenn du ablehnst, kannst du ab Runde 4 ohne Zukauf weiterspielen.",
                listOf(angebot), zeigtAnleihe = angebot.ort != null)
            if (runde == 5 && bank !in netz.felderNachPosition) return Lernauftrag("Ein Platz bei der Bank",
                "Bereite die Finanzierung des Westkais vor.", "Für die Emission brauchst du eine angeschlossene Bank.",
                listOf(bau(bank, GESCHAEFTSBANK)))
        }
        if (viehhof !in netz.felderNachPosition) return Lernauftrag("Nahrung für die Küste", "Zwei Häfen brauchen zwei zusätzliche Nahrung.",
            "Der Viehhof liefert ab morgen Fleisch und Wolle.", listOf(bau(viehhof, VIEHHOF)))
        if (runde >= oelstart - 1 && metzger !in netz.felderNachPosition) return Lernauftrag("Fleisch verarbeiten",
            "Ergänze die Nahrungskette.", "Die Metzgerei macht aus zwei Fleisch zwei Nahrung.", listOf(bau(metzger, METZGER)))
        if (runde >= 5 && !verarbeitet(metzger)) return Lernauftrag("Vorräte für zwei Häfen",
            "Erzeuge zwei zusätzliche Nahrung.", "Der Bahnhof verbraucht das gesamte Brot.",
            listOf(laufe(metzger, 2, "2 Fleisch verarbeiten")))
        if (runde >= oelstart && bohrturm !in netz.felderNachPosition) return Lernauftrag("Treibstoff vorbereiten",
            "Erschließe die Ölquelle auf dem Festland.", "Der Bohrturm liefert ab dem nächsten Zug Rohöl.",
            listOf(bau(bohrturm, BOHRTURM)))
        if (runde > oelstart) {
            if (raffinerie !in netz.felderNachPosition) return Lernauftrag("Vom Rohöl zum Schweröl",
                "Baue eine Raffinerie.", "Zwei Rohöl ergeben ein Schweröl und zwei Diesel.", listOf(bau(raffinerie, RAFFINERIE)))
            if (!verarbeitet(raffinerie)) {
                val n = if (abstand >= 3) 2 else 1
                return Lernauftrag("Treibstoff für die Route", "Stelle $n Schweröl her.",
                    "Jeder Hafen braucht ab dem nächsten Zug ein Schweröl.",
                    listOf(laufe(raffinerie, n, "${2*n} Rohöl raffinieren")))
            }
        }
        if (abstand == 0) {
            if (kai !in netz.eckenNachPosition) return Lernauftrag("Westkai eröffnen", "Baue den Hafen am Gleisende.",
                "Einmal 1 Brett, 2 Ziegel und 2 Stahl. Danach je Zug 1 Nahrung, 1 Kohle und 1 Schweröl.",
                listOf(wahl("Hafen bauen", KartenOrt.Ecke(kai)) { plane(SpielAktion.EckGebaeudeBauen(aktiv, kai, EckGebaeudeTyp.HAFEN)) }))
            if (stand.flotte.isEmpty()) return Lernauftrag("Ein Schiff für die Bucht", "Baue einen Frachter am Westkai.",
                "Der Frachter kostet zwei Stahl und bindet auf der Strecke je einen Liegeplatz.",
                listOf(wahl("Frachter bauen", KartenOrt.Ecke(kai)) { plane(SpielAktion.FrachtschiffBauen(aktiv, kai)) }))
        }
        if (abstand == 1 && insel !in netz.eckenNachPosition) return Lernauftrag("Die erste Überfahrt",
            "Weise den Frachter der Strecke vom Westkai zur freien Küste auf Ölholm zu.",
            if (handel) "Mit einem Hafenpunkt kostet ein importierter Ziegel ${importpreis()}." else "Der Inselhafen kostet dieselben Baustoffe wie der Westkai.",
            listOf(wahl("Ölholm anschließen", KartenOrt.Ecke(insel), "Der Seeweg ist offen. Der Unterhalt beginnt morgen.") {
                val anschluss = Seeanschluss(kai, zustand.flotte.single().id)
                plane(SpielAktion.EckGebaeudeBauen(aktiv, insel, EckGebaeudeTyp.HAFEN, anschluss))
            }))
        if (abstand == 2 && inseloel !in netz.felderNachPosition) return Lernauftrag("Ölholm fördern lassen",
            "Erschließe die zweite Ölquelle.", "Sie liefert ab morgen genug Rohöl für einen weiteren Lauf.",
            listOf(bau(inseloel, BOHRTURM)))
        if (handel && abstand in 1..2 && sitzung.planFuer(ich)!!.eintraege.none { it.aktion is SpielAktion.MitAuslandHandeln }) {
            val erloes = AussenhandelsAuswertung.gesamtpreis(stand, ich, STAHL, 1, AussenhandelsArt.EXPORT)
            return Lernauftrag("Zins und Tilgung", "Ein Stahl bringt ${erloes.zuMarkString()}. Decke die nächste Zahlung.",
                "Mit zwei Hafenpunkten kostet ein Ziegel ${importpreis()}. Der Export drückt den nächsten Stahlpreis.",
                listOf(wahl("Stahl exportieren", effekt = "Erlös ${erloes.zuMarkString()}") { stahlexport() }))
        }
        if (abstand == 3 && lager !in netz.felderNachPosition) return Lernauftrag("Mehr Platz für Vorräte",
            "Erweitere das Lager um 40 Plätze.", "Auch unverarbeitete Stämme belegen Lagerraum.", listOf(bau(lager, LAGER)))
        val rest = LagerAuswertung.ueberschuesse(stand, ich).sumOf { it.menge }
        if (rest > 0) return Lernauftrag("Das Lager ist voll", "Schaffe $rest Plätze für den Abschluss.",
            "Entsorge zuerst überschüssiges Getreide und bei Bedarf Stämme.",
            listOf(wahl("Überschuss entsorgen") { platzSchaffen() }))
        return abschluss()
    }

    private fun importpreis() = AussenhandelsAuswertung.gesamtpreis(stand, ich, ZIEGEL, 1, AussenhandelsArt.IMPORT).zuMarkString()

    private fun abschluss(): Lernauftrag {
        val geprueft = Lernziel.GEPRUEFT in erledigt
        val ziel = when {
            geprueft -> wirkung
            runde <= 3 -> "Kannst du morgen ohne fremde Lieferungen weiterbauen?"
            Lotsenbucht.istOffen(sitzung.zustand) -> "Prüfe die Versorgung beider Häfen. Bisher $versorgt von 3 Zügen."
            else -> "Prüfe den Zugplan und die Vorräte für morgen."
        }
        return Lernauftrag(if (geprueft) "Zug bereit" else "Bilanz ziehen", ziel,
            "Beim Abschluss prüft das Spiel die Bestände in jedem Bereich, Pflichten, Lager und Vereinbarungen.",
            listOf(if (!geprueft) Lernwahl("Abschluss prüfen") {
                val test = kopie()
                test.plane(SpielAktion.ZugBeenden)
                val meldung = if (runde == 3) {
                    test.nachbarzuege()
                    test.lauefe(schreiner, 2)
                    test.lauefe(brenner, 2)
                    test.lauefe(stahlwerk, 2)
                    val morgen = test.vorschauZustand.spieler.first().rohstoffe
                    test.plane(SpielAktion.ZugBeenden)
                    check(listOf(NAHRUNG, KOHLE).all { (bestand[it] ?: 0) >= 6 && (morgen[it] ?: 0) >= 6 } &&
                        (bestand[STAHL] ?: 0) >= 4 && (morgen[BRETTER] ?: 0) >= 3 && (morgen[ZIEGEL] ?: 0) >= 2)
                    "Morgen hast du ohne Handel ${morgen[BRETTER]} Bretter, ${morgen[ZIEGEL]} Ziegel und ${morgen[STAHL]} Stahl. Die Reserven bleiben erhalten."
                } else "Alle Pflichten sind gedeckt. Der Plan kann gebucht werden."
                Lernpartie(sitzung, weg, versorgt, erledigt + Lernziel.GEPRUEFT, meldung, false)
            } else Lernwahl("Zug beenden") {
                val neu = kopie()
                neu.plane(SpielAktion.ZugBeenden)
                val folge = if (Lotsenbucht.istOffen(sitzung.zustand) && Lotsenbucht.istOffen(neu.zustand)) versorgt + 1 else 0
                val effekt = if (folge == 3) "Die Inselroute ist gesichert." else {
                    neu.nachbarzuege()
                    val n = if (neu.zustand.rundenzähler % 2 == 0) 2 else 1
                    neu.lauefe(schreiner, n)
                    "Runde $runde gebucht. Der Schreiner plant ${2*n} Bretter."
                }
                Lernpartie(neu, weg, folge, wirkung = effekt, gruendung = false)
            }))
    }
}
