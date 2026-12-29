package de.teutonstudio.zentralbank.spielbrett

import android.view.MotionEvent
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

/** Reiner Brettentwurf. Erst die Bestätigung übergibt den Auftrag an die Partie. */
class StreckenEntwurf internal constructor(private val z: SpielZustand, val von: Bau) {
    private val start = requireNotNull(von.ecke)
    var plan by mutableStateOf<Schienenplan?>(null)
        private set
    var ecken by mutableStateOf(listOf(start))
        private set
    var fehler by mutableStateOf("")
        private set

    private fun berechnen(ziel: KartenEcke, via: List<KartenEcke>) {
        try {
            val neu = z.schienenplan(von.id,ziel,via)
            val verlauf = neu.weg.runningFold(start) { punkt,kante ->
                if (kante.anfang == punkt) kante.ende else kante.anfang
            }
            require(verlauf.distinct().size == verlauf.size) { "Die Strecke würde eine Schleife bilden." }
            plan = neu
            ecken = verlauf
            fehler = ""
        } catch (e: IllegalArgumentException) {
            fehler = e.message ?: "Keine gültige Strecke."
        }
    }

    internal fun ziel(ecke: KartenEcke) = berechnen(ecke,emptyList())
    internal fun direkt() = ziel(ecken.last())

    // Während eines Zugs mit dem Finger bleiben die übrigen bewusst gesetzten Punkte fest.
    internal fun verschiebung(index: Int): (KartenEcke) -> Unit {
        val vorher = ecken
        val via = requireNotNull(plan).auftrag.via
        val links = via.filter { vorher.indexOf(it) < index }
        val rechts = via.filter { vorher.indexOf(it) > index }
        return { ecke ->
            when {
                ecke == vorher[index] -> berechnen(vorher.last(),via)
                index == vorher.lastIndex -> berechnen(ecke,via)
                else -> berechnen(vorher.last(), (links + ecke + rechts).distinct())
            }
        }
    }

    private var punkte = emptyList<Offset?>()
    private var ziehen: ((KartenEcke) -> Unit)? = null
    private var letzteEcke: KartenEcke? = null

    internal fun projizieren(projektion: (KartenEcke) -> Offset?) {
        punkte = ecken.map(projektion)
    }

    /** Abseits eines Griffs bleiben Schwenken und Zoomen beim Brett. */
    internal fun beruehren(event: MotionEvent, radius: Float, ecke: (Offset) -> KartenEcke?): Boolean {
        val punkt = Offset(event.x,event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ziehen = null
                if (punkte.size != ecken.size) return false
                fun distanz(i: Int) = punkte[i]?.let { (it-punkt).getDistance() } ?: Float.MAX_VALUE
                val i = (1..punkte.lastIndex).minByOrNull(::distanz) ?: return false
                if (distanz(i) > radius) return false
                letzteEcke = ecken[i]
                ziehen = verschiebung(i)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val verschieben = ziehen ?: return false
                val neu = ecke(punkt)
                if (neu != null && neu != letzteEcke) {
                    letzteEcke = neu
                    verschieben(neu)
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) ziehen = null
            }
            MotionEvent.ACTION_CANCEL -> {
                val aktiv = ziehen != null
                ziehen = null
                return aktiv
            }
            else -> return ziehen != null
        }
        return true
    }

    internal fun vorschau(geometrie: SpielbrettGeometrie): Pfadnetz {
        val netz = Pfadnetz()
        val p = ecken.map { geometrie.punkt(it)?.pfadPosition(PLANUNGS_RASTER_HOEHE) }
        for (i in 1..p.lastIndex) {
            val a = p[i-1] ?: continue
            val b = p[i] ?: continue
            netz.linie(a, b, Tinte, 8f, auswahl = true)
            netz.linie(a, b, Gold, 4f, auswahl = true)
        }
        p.forEachIndexed { i, punkt ->
            if (punkt == null) return@forEachIndexed
            val ende = i == 0 || i == p.lastIndex
            val radius = if (ende) 11f else 8f
            netz.kreis(punkt, 0f, radius + 2f, Tinte)
            netz.kreis(punkt, 0f, radius, if (ende) Gold else Elfenbein)
            if (i != 0) netz.kreis(punkt, 0f, radius * .48f, Tannengruen)
        }
        return netz
    }
}
