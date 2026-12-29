package de.teutonstudio.zentralbank.fachlogik.generierung

import de.teutonstudio.zentralbank.fachlogik.engine.SeedZufallsquelle
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlin.math.roundToInt

/** Für den Editor: kein globaler Spielbarkeitstest, keine Mindestzahl je Rohstoff. */
class TeilflaechenGenerator(
    felder: Set<KartenFeld>,
    seed: Long,
    profil: KartenGeneratorProfil,
    private val dichte: VorkommensDichte,
) {
    private val zufall = SeedZufallsquelle(seed)
    private val parameter = profil.parameter()
    private val gebiet = felder.sortedWith(compareBy(KartenFeld::zeile, KartenFeld::spalte, KartenFeld::haelfte))
    private fun anzahl(n: Int, prozent: Int) = (n * prozent / 100.0).roundToInt()

    // Nur die Front erweitern. Eine vollständige Nachbarschaftssuche pro Feld
    // würde bei großen Planeten quadratisch mit der Auswahl wachsen.
    private fun region(frei: Set<KartenFeld>, ziel: Int, keime: Int): Set<KartenFeld> {
        if (ziel == 0 || frei.isEmpty()) return emptySet()
        val reihenfolge = frei.toList().zufaelligeReihenfolge(zufall).iterator()
        val land = linkedSetOf<KartenFeld>()
        val front = arrayListOf<KartenFeld>()
        val bekannt = hashSetOf<KartenFeld>()
        fun aufnehmen(f: KartenFeld) {
            if (!land.add(f)) return
            for (nachbar in feldNachbarn(f)) {
                if (nachbar in frei && nachbar !in land && bekannt.add(nachbar)) front.add(nachbar)
            }
        }
        repeat(minOf(keime, ziel, frei.size)) { aufnehmen(reihenfolge.next()) }
        while (land.size < minOf(ziel, frei.size)) {
            if (front.isEmpty()) {
                aufnehmen(reihenfolge.next())
            } else {
                val index = zufall.naechsteGanzzahl(front.size)
                val kandidat = front[index]
                front[index] = front.last()
                front.removeAt(front.lastIndex)
                aufnehmen(kandidat)
            }
        }
        return land
    }

    fun gelaende(): Map<KartenFeld, GelaendeTyp> {
        if (gebiet.isEmpty()) return emptyMap()
        val land = region(gebiet.toSet(), maxOf(1, anzahl(gebiet.size, parameter.landProzent)), parameter.landKeime)
        val frei = land.toMutableSet()
        return buildMap {
            fun verteile(typ: GelaendeTyp, prozent: Int, groesse: Int) {
                val ziel = anzahl(land.size, prozent)
                for (f in region(frei, ziel, maxOf(1, ziel / groesse))) {
                    put(f, typ)
                    frei.remove(f)
                }
            }
            verteile(GelaendeTyp.GEBIRGE, parameter.gebirgeProzent, 7)
            verteile(GelaendeTyp.WALD, parameter.waldProzent, 8)
            verteile(GelaendeTyp.WUESTE, parameter.wuesteProzent, 10)
            verteile(GelaendeTyp.SUMPF, parameter.sumpfProzent, 10)
            frei.forEach { put(it, GelaendeTyp.EBENE) }
        }
    }

    /** Erst aufrufen, wenn auch das benachbarte Gelände endgültig feststeht. */
    fun vorkommen(land: Map<KartenFeld, GelaendeTyp>, hexagon: KartenHexagon): List<RohstoffVorkommen> {
        val faktor = parameter.rohstoffFaktorProzent * when (dichte) {
            VorkommensDichte.SELTEN -> .65
            VorkommensDichte.NORMAL -> 1.0
            VorkommensDichte.REICH -> 1.5
        }
        val berge = gebiet.filter { land[it] == GelaendeTyp.GEBIRGE }
        val kueste = gebiet.filter { f ->
            f !in land && hexagon.enthaelt(f) &&
                f.ecken().any { e -> angrenzendeFelder(e).any(land::containsKey) } &&
                feldNachbarn(f).any { it !in land && hexagon.enthaelt(it) }
        }
        val belegt = hashSetOf<KartenFeld>()
        return buildList {
            fun verteile(art: VorkommensArt, erlaubt: List<KartenFeld>, prozent: Int) {
                val ziel = (erlaubt.size * prozent * faktor / 10000.0).roundToInt()
                if (ziel == 0) return
                for (f in region(erlaubt.toSet() - belegt, ziel, maxOf(1, ziel / 3))) {
                    add(RohstoffVorkommen(f, art))
                    belegt += f
                }
            }
            verteile(VorkommensArt.EISENERZ, berge, 8)
            verteile(VorkommensArt.KOHLE, berge, 8)
            verteile(VorkommensArt.LEHM, berge, 8)
            verteile(VorkommensArt.ROHOEL, gebiet.filter(land::containsKey), 4)
            verteile(VorkommensArt.WASSEROEL, kueste, 2)
            verteile(VorkommensArt.GOLD, berge, 4)
        }
    }
}
