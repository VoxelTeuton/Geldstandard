package de.teutonstudio.zentralbank.adapter.json

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/** Dasselbe Archivformat wie die Dateiablage. Der Aufrufer verwaltet die Streams. */
@OptIn(ExperimentalSerializationApi::class)
object SpielstandDatei {
    private val json = Json(spielstandJson) { prettyPrint = false }

    fun schreiben(spiel: GespeichertesSpiel, ziel: OutputStream) {
        spiel.kompatibilitaetsFehler()?.let { throw IllegalArgumentException(it) }
        json.encodeToStream(spiel.zuJsonFormat(), ziel)
    }

    fun lesen(quelle: InputStream): GespeichertesSpiel {
        val spiel = json.decodeFromStream<GespeichertesSpielFormat>(quelle)
            .zuGespeichertemSpiel().fuerAktuelleRegeln().copy(id = 0L)
        spiel.kompatibilitaetsFehler()?.let { throw IllegalArgumentException(it) }
        val start = spiel.startzustand
        val sitze = start.spieler.map { it.id }.toSet()
        require(sitze.isNotEmpty() && sitze.size == start.spieler.size && start.spieler.none { it.name.isBlank() }) {
            "Die Spieler des Spielstands sind unvollständig oder doppelt."
        }
        require(start.rundenzähler >= 0 && spiel.planungsRevision in 0..Long.MAX_VALUE - spiel.ereignisse.size) {
            "Ungültige Runde oder Revision."
        }
        // Vor dem Speichern auch Ereignisse, Pläne und den Bot-Fortschritt rekonstruieren.
        val stand = spiel.sitzung().zustand
        if (stand.kapitel != null) {
            require(stand.karte != null && stand.aktiverSpieler in sitze && stand.zugStatus?.spieler == stand.aktiverSpieler) {
                "Die Karte oder der aktuelle Zug fehlt."
            }
        }
        return spiel
    }
}
