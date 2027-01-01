package de.teutonstudio.zentralbank.netzwerk

import android.content.Context
import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.protokoll.*
import java.io.File
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal val Context.netzwerkOrdner get() = File(noBackupFilesDir, "netzwerk")

internal fun Context.istNetzwerkspiel(id: Long) = id >= 0 && PartieAbgleich.datei(netzwerkOrdner, id).exists()

@Serializable
internal data class Beitritt(
    val stand: NetzwerkStandDto,
    val namen: List<String>,
    val gast: Boolean,
    val menschen: List<String>,
)

internal data class LiveEintrag(
    val spiel: SpielstandUebersicht,
    val eigeneNamen: List<String>,
    val gastPartie: String? = null,
) {
    val meinZug get() = spiel.istLadbar && !spiel.beendet && spiel.spielerAmZug in eigeneNamen
}

@Serializable
private data class NetzwerkSicherung(
    val beitritt: Beitritt,
    val sicht: SpielBeobachtungAntwortDto,
    val arbeitsbereich: ArbeitsbereichAntwortDto,
)

/** Getrennt von lokalen Spielnummern. Hier gibt es keinen Weg zum Einzelspiel oder zum Export. */
internal class NetzwerkSpeicher(private val ordner: File) {
    private val json = Json { classDiscriminator = "art"; encodeDefaults = true }

    fun spielstaende(spiele: List<SpielstandUebersicht>, netzwerk: Boolean): List<SpielstandUebersicht> {
        // Auch ein beschädigter Host-Spielstand bleibt an die gemeinsame Partie gebunden.
        val dateien = ordner.list().orEmpty().toHashSet()
        return spiele.filter { spiel ->
            val gebunden = spiel.id >= 0 && PartieAbgleich.datei(ordner, spiel.id).name in dateien
            gebunden == netzwerk
        }
    }

    private fun datei(partie: String): File {
        require(UUID.fromString(partie).toString() == partie) { "Ungültige Partiekennung." }
        return File(ordner, "beitritt-$partie.json")
    }

    private fun lesen(datei: File): NetzwerkSicherung {
        val daten = json.decodeFromString<NetzwerkSicherung>(datei.readText())
        val stand = daten.beitritt.stand
        check(datei == datei(stand.partie) && daten.sicht.spielId == stand.spielId.toString() &&
            daten.sicht.revision == stand.revision && daten.arbeitsbereich.spieler == daten.sicht.spieler) {
            "Gespeicherte Teilnahme passt nicht zum Spielstand."
        }
        return daten
    }

    private fun teilnahmen() = ordner.listFiles().orEmpty().filter {
        it.name.startsWith("beitritt-") && it.extension == "json"
    }

    private fun gast(datei: File) = runCatching { lesen(datei).beitritt }.getOrNull()?.takeIf { it.gast }

    fun gaeste() = teilnahmen().sortedByDescending { it.lastModified() }.mapNotNull(::gast)

    fun livePartien(gastgeber: List<SpielstandUebersicht>): List<LiveEintrag> {
        val plaetze = mutableMapOf<String, List<String>>()
        val gaeste = mutableListOf<LiveEintrag>()
        for (datei in teilnahmen().sortedByDescending { it.lastModified() }) {
            val daten = runCatching { lesen(datei) }.getOrNull() ?: continue
            val eintrag = daten.beitritt
            if (!eintrag.gast) {
                plaetze[eintrag.stand.partie] = eintrag.namen
                continue
            }
            val sicht = daten.sicht.beobachtung
            val aktiv = sicht.spieler.firstOrNull { it.id == sicht.zug?.aktiverSpieler || it.amZug }
            val spiel = SpielstandUebersicht(eintrag.stand.spielId, sicht.spieler.map { it.name },
                eintrag.stand.runde, spielerAmZug = aktiv?.name, beendet = sicht.ergebnis != null)
            gaeste += LiveEintrag(spiel, eintrag.namen, eintrag.stand.partie)
        }
        return gastgeber.map { spiel ->
            // Spielnummern sind nur auf genau einem Gastgeber eindeutig und können wiederverwendet werden.
            val partie = runCatching { PartieAbgleich.partienkennung(ordner, spiel.id) }.getOrNull()
            LiveEintrag(spiel, plaetze[partie].orEmpty())
        } + gaeste
    }

    @Synchronized
    fun anmelden(angebot: NetzwerkStandDto, namen: List<String>, auswahl: String?): NetzwerkBeitrittDto {
        require(auswahl == null || auswahl == angebot.partie) {
            "Der Gastgeber bietet eine andere Partie an. Bitte den Spielcode prüfen."
        }
        val datei = datei(angebot.partie)
        val alt = if (datei.exists()) lesen(datei).beitritt else null
        require(alt == null || alt.namen.toSet() == namen.toSet()) {
            "Dieser Platz ist fest vergeben. Bitte als ${alt?.namen?.joinToString()} fortsetzen."
        }
        require(alt == null || alt.stand == angebot || (alt.stand.spielId == angebot.spielId &&
            alt.stand.revision < angebot.revision)) { "Der eigene Spielstand ist neuer oder weicht ab." }
        // Pro Partie ein eigener Zugang. Weder Einladung noch Passwort oder Sitzungstoken speichern.
        val schluessel = File(ordner, "zugang-${angebot.partie}")
        if (!schluessel.exists()) schluessel.atomarSchreiben(UUID.randomUUID().toString())
        return NetzwerkBeitrittDto(angebot.partie, schluessel.readText(), alt?.stand)
    }

    @Synchronized
    fun sichern(beitritt: Beitritt, sicht: SpielBeobachtungAntwortDto, bereich: ArbeitsbereichAntwortDto) {
        val stand = beitritt.stand
        check(stand.revision == sicht.revision && stand.spielId.toString() == sicht.spielId &&
            bereich.spielId == sicht.spielId && bereich.spieler == sicht.spieler)
        val datei = datei(stand.partie)
        if (datei.exists()) {
            val alt = lesen(datei)
            check(alt.beitritt.stand == stand || alt.beitritt.stand.revision < stand.revision) {
                "Der gespeicherte Spielstand ist neuer oder weicht ab."
            }
            if (alt.beitritt == beitritt && alt.sicht.spieler == sicht.spieler &&
                alt.arbeitsbereich.revision >= bereich.revision) return
        }
        datei.atomarSchreiben(json.encodeToString(NetzwerkSicherung(beitritt, sicht, bereich)))
    }
}
