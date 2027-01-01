package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import java.io.File
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.modules.SerializersModule

/**
 * Entwurf und bestätigter Stand enthalten dasselbe Spiel in zwei verschiedenen
 * JSON-Hüllen. Nur für diese beiden Schreibvorgänge den Spielteil einmal kodieren.
 * Es werden ausschließlich selbst erzeugte JSON-Werte direkt eingesetzt.
 */
internal class Spielkopie(private val spiel: GespeichertesSpiel) :
    KSerializer<GespeichertesSpiel> by GespeichertesSpiel.serializer() {
    val json = Json(zeitJson) {
        serializersModule = SerializersModule {
            contextual(GespeichertesSpiel::class, this@Spielkopie)
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private val inhalt: JsonElement by lazy(LazyThreadSafetyMode.NONE) {
        JsonUnquotedLiteral(zeitJson.encodeToString(GespeichertesSpiel.serializer(), spiel))
    }

    override fun serialize(encoder: Encoder, value: GespeichertesSpiel) {
        check(value === spiel)
        (encoder as JsonEncoder).encodeJsonElement(inhalt)
    }
}

/**
 * Ein Eintrag je Datei der offenen Partie, unter der Sperre von ZeitPartie.
 * Auch Hintergrundaufträge dürfen die Datei ersetzen. Nur ein vollständiger
 * Bytevergleich erlaubt, das geprüfte Objekt ohne UTF-8- und JSON-Lesen zu nutzen.
 */
internal class LokaleSpieldatei<T : Any>(
    private val datei: File,
    private val format: KSerializer<T>,
    private val pruefen: (T) -> Unit = {},
) {
    private var zuletzt: Pair<ByteArray, T>? = null

    fun lesen(): T? {
        if (!datei.exists()) {
            zuletzt = null
            return null
        }
        val daten = datei.readBytes()
        zuletzt?.let { (alt, wert) -> if (alt.contentEquals(daten)) return wert }
        val wert = zeitJson.decodeFromString(format, daten.decodeToString(throwOnInvalidSequence = true))
        pruefen(wert)
        zuletzt = daten to wert
        return wert
    }

    fun speichern(wert: T, kopie: Spielkopie? = null) {
        val daten = (kopie?.json ?: zeitJson).encodeToString(format, wert).encodeToByteArray()
        datei.atomarSchreiben(daten)
        zuletzt = daten to wert
    }

    fun vergessen() {
        zuletzt = null
        check(!datei.exists() || datei.delete())
    }
}
