package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

internal enum class Kutschenweg(val titel: String) {
    DIREKT("Zum Förster"), ECKE("Zum Ritter"), KETTE("Bis zur Grube")
}

internal enum class Eskorte(val titel: String, val mittel: Fahrzeug?) {
    KEINE("Ohne Eskorte", null), WACHE("Wachritter", RITTER), PANZERWACHE("Panzer", PANZER)
}

internal data class Anschluss(val betriebe: Set<BauteilTyp>, val kutschen: Int, val ritterring: Boolean)
internal data class Zugriff(val ritter: Int, val nahrung: Int, val krieg: Boolean, val verluste: Int)

/** Beide Übungen starten im Frieden und buchen nur auf einer eigenen kleinen Karte. */
internal object Ritteruebungen {
    private val ich = SpielerId("A")
    private val nachbar = SpielerId("B")
    private val ritter = Truppe(2, ich, RITTER, KartenEcke(0, 0))
    private val felder = angrenzendeFelder(ritter.ecke)
    private val foerster = Bau(3, ich, FOERSTER, feld = felder[1])
    private val acker = Bau(4, ich, ACKERBAU, feld = felder[4])
    private val grube = Bau(5, ich, GOLDMINE, feld = angrenzendeFelder(KartenEcke(10, 0)).first(), grubengold = 3)
    private val lager = mapOf(NAHRUNG to 10, STAMM to 2)
    private val markt = Bau(1, ich, BAHNHOF, ecke = KartenEcke(-10, 0), lager = lager)
    private val hex = KartenHexagon(radius = 8)
    private val welt = Spielkarte(id = "uebung", name = "Strategiebuch", hexagon = hex,
        gelaendefelder = hex.felder().map { GelaendeFeld(it, if (it == foerster.feld) GelaendeTyp.WALD else GelaendeTyp.EBENE) })

    private fun start(bauten: List<Bau>, truppen: List<Truppe>, standard: Standard) = SpielZustand(
        spieler = listOf(Spieler(ich, "Anna", rohstoffe = lager), Spieler(nachbar, "Bert")),
        karte = welt, aktiverSpieler = ich, zugStatus = ZugStatus(1, ich, ZugPhase.Zug),
        kapitel = Kapitelstand(standard = standard, nummer = 10, bauten = bauten, truppen = truppen,
            reiche = mapOf(ich to Reich(frei = mapOf(KUTSCHE to 2)), nachbar to Reich()))
    )

    private fun SpielZustand.buche(a: Auftrag) = KapitelRegeln.schritt(this, auftrag(a)).zustand

    fun erschliessen(weg: Kutschenweg, abziehen: Boolean = false): Anschluss {
        val betriebe = listOf(foerster, acker, grube)
        val ziel = if (weg == Kutschenweg.DIREKT) foerster.id else ritter.id
        var zug = start(betriebe + markt, listOf(ritter), Standard.ROHSTOFF)
            .buche(Auftrag(Vorgang.VERBINDEN, markt.id, ziel, fahrzeug = KUTSCHE, fahrzeugNr = 1))
        if (weg == Kutschenweg.KETTE) {
            zug = zug.buche(Auftrag(Vorgang.VERBINDEN, ritter.id, grube.id, fahrzeug = KUTSCHE, fahrzeugNr = 2))
        }
        if (abziehen) {
            zug = zug.buche(Auftrag(Vorgang.MARSCH, ritter.id, ecke = KartenEcke(2, 0)))
        }
        val stand = requireNotNull(zug.kapitel)
        val verbunden = betriebe.filter { stand.zugang(it)?.id == markt.id }.map { it.typ }.toSet()
        return Anschluss(verbunden, stand.fahrten.size, ritter.id in stand.handelsbruecken)
    }

    fun abfangen(eskorte: Eskorte, kanten: Int): Zugriff? {
        val pyro = Truppe(4, nachbar, PYROMANE, KartenEcke(2 * kanten, 0))
        val truppen = listOfNotNull(ritter, ritter.copy(id = 3), pyro, eskorte.mittel?.let { Truppe(5, nachbar, it, pyro.ecke) })
        val zug = start(listOf(markt), truppen, Standard.GOLDSTANDARD)
        val auftrag = try {
            zug.abfangauftrag(pyro)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val stand = requireNotNull(zug.buche(auftrag).kapitel)
        val marsch = stand.reiche.getValue(ich).zugbuch.last()
        val ueberlebende = stand.truppen.count { it.id in auftrag.ritter }
        return Zugriff(auftrag.ritter.size, marsch.menge, stand.feinde(ich, nachbar), auftrag.ritter.size - ueberlebende)
    }
}
