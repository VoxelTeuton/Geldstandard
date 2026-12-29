package de.teutonstudio.zentralbank.spielui

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.teutonstudio.zentralbank.anwendung.Lernpartie
import de.teutonstudio.zentralbank.anwendung.Lernweg
import de.teutonstudio.zentralbank.anwendung.Lernuebung
import de.teutonstudio.zentralbank.anwendung.uebungStarten
import kotlinx.coroutines.*

/** Eigene Zwischenstände, auch beim Besuch des Hauptmenüs und beim Drehen des Geräts. */
internal class Lernmodell : ViewModel() {
    var spiel by mutableStateOf<Lernpartie?>(null)
        private set
    var rechnet by mutableStateOf(false)
        private set
    var fehler by mutableStateOf<String?>(null)
    private var beginn: Lernpartie? = null
    private var abzweig: Lernpartie? = null
    private var entwuerfe by mutableStateOf(listOf<Lernpartie>())
    var ergebnisse by mutableStateOf(mapOf<Lernweg, String>())
        private set
    val zurueckMoeglich get() = entwuerfe.isNotEmpty()
    val hatAbzweig get() = abzweig != null

    private var hauptpartie: Lernpartie? = null
    var geschafft by mutableStateOf(setOf<Lernuebung>())
        private set

    init { neu() }

    fun ueben(art: Lernuebung) {
        val vorlage = abzweig ?: return
        berechne({ vorlage.uebungStarten(art) }) { hauptpartie = spiel }
    }

    fun fortsetzen() {
        if (rechnet) return
        spiel = requireNotNull(hauptpartie)
        hauptpartie = null
        fehler = null
    }

    private fun berechne(schritt: () -> Lernpartie, uebernehmen: (Lernpartie) -> Unit) {
        if (rechnet) return
        rechnet = true
        fehler = null
        viewModelScope.launch {
            try {
                val neu = withContext(Dispatchers.Default) { schritt().also { it.auftrag } }
                uebernehmen(neu)
                spiel = neu
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fehler = e.message ?: "Der Spielzug konnte nicht ausgeführt werden."
            } finally {
                rechnet = false
            }
        }
    }

    fun neu() = berechne({ Lernpartie.neu() }) {
        beginn = it
        abzweig = null
        ergebnisse = emptyMap()
        geschafft = emptySet()
        hauptpartie = null
        entwuerfe = emptyList()
    }

    fun waehle(alt: Lernpartie, index: Int) {
        if (alt !== spiel) return
        val wahl = alt.auftrag.wahlen[index]
        berechne({ alt.waehle(index) }) { neu ->
            neu.uebung?.let {
                if (neu.auftrag.wahlen.isEmpty()) geschafft = geschafft + it
                return@berechne
            }
            val wechsel = !neu.probe && (neu.runde != beginn?.runde || neu.fertig)
            if (wechsel && !neu.fertig) beginn = neu
            if (wechsel && neu.runde == 4) abzweig = neu
            entwuerfe = if (wechsel || wahl.vertrag) emptyList() else (entwuerfe + alt).takeLast(24)
            if (neu.fertig) ergebnisse = ergebnisse + (requireNotNull(neu.weg) to
                "Runde ${neu.runde} · ${neu.konto.zuMarkString()} · ${neu.stand.anleihen.size} offene Anleihen")
        }
    }

    fun zurueck() {
        if (rechnet || entwuerfe.isEmpty()) return
        spiel = entwuerfe.last()
        entwuerfe = entwuerfe.dropLast(1)
        fehler = null
    }

    fun wiederholen(andererWeg: Boolean) {
        if (rechnet) return
        if (andererWeg) beginn = requireNotNull(abzweig)
        spiel = beginn
        entwuerfe = emptyList()
        fehler = null
    }
}
