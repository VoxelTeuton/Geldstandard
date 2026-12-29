package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.*

internal class LkwFahrten(felder: List<GelaendeFeld>, spezialfelder: List<Spezialfeld>) {
    private val land by lazy { lkwLand(felder, spezialfelder) }

    fun ab(
        start: KartenEcke, ziele: List<KartenFeld>, farbe: Color, kapitelfahrt: Boolean = false,
    ): List<KantenObjektAuflage> {
        if (ziele.isEmpty()) return emptyList()
        val typ = SpielObjektTyp("Lkw", farbe, SpielObjektForm.ABBAUEINHEIT,
            modellAsset = SpielbrettModellAsset.LASTKRAFTWAGEN)
        return lkwWege(land, start, ziele).mapNotNull { (ziel, uebergaenge) ->
            // Am Feldrand bleiben, damit der Lkw nicht durch Betriebe fährt.
            // Zwei aufeinanderfolgende Übergänge teilen immer eine Ecke.
            var ecke = start
            val weg = buildList {
                for ((i, kante) in uebergaenge.withIndex()) {
                    if (ecke == kante.anfang || ecke == kante.ende) continue
                    val danach = uebergaenge.getOrNull(i + 1)
                    val weiter = if (kante.ende == danach?.anfang || kante.ende == danach?.ende)
                        kante.ende else kante.anfang
                    add(KartenKante.zwischen(ecke, weiter))
                    ecke = weiter
                }
            }
            if (weg.isEmpty()) return@mapNotNull null
            KantenObjektAuflage(weg.first(), typ, objektId = "lkw:$start:$ziel",
                bewegungsRoute = weg, routenStart = start, zielbetrieb = ziel.zu3DPosition(),
                istKapitelFahrt = kapitelfahrt)
        }
    }
}
