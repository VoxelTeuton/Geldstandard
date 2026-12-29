package de.teutonstudio.zentralbank.daten

import android.content.Context
import de.teutonstudio.zentralbank.anwendung.SpielAblage
import de.teutonstudio.zentralbank.datenbank.AppDatabase
import de.teutonstudio.zentralbank.datenbank.ZentralbankSpeicher

/** Kompositionswurzel des Android-Persistenzadapters; hält Room aus ViewModels heraus. */
class RoomSpielPersistenz private constructor(
    val spielAblage: SpielAblage,
    val legacyTabellenSpeicher: ZentralbankSpeicher,
) {
    companion object {
        // Menü und Netzwerk müssen dieselben Room-Änderungsmeldungen erhalten.
        @Volatile private var instanz: RoomSpielPersistenz? = null

        fun oeffnen(context: Context): RoomSpielPersistenz = instanz ?: synchronized(this) {
            instanz ?: erstellen(context).also { instanz = it }
        }

        private fun erstellen(context: Context): RoomSpielPersistenz {
            val datenbank = AppDatabase.oeffnen(context)
            return RoomSpielPersistenz(
                spielAblage = RaumSpielAblage(datenbank),
                legacyTabellenSpeicher = ZentralbankSpeicher(datenbank),
            )
        }
    }
}
