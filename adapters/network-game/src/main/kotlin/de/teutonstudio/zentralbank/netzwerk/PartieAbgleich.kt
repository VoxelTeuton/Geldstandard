package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.angezeigteRunde
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerSteuerung
import de.teutonstudio.zentralbank.protokoll.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Ein Host führt genau eine Partie. Nur die Platzbindung überlebt den Neustart, keine Sitzung. */
class PartieAbgleich(private val ordner: File, private val zeit: () -> Long = { System.nanoTime() / 1_000_000L }) {
    @Serializable
    private data class Bindung(val stand: NetzwerkStandDto, val plaetze: Map<String, String> = emptyMap())
    private data class Teilnahme(
        val ids: Set<String>, var zuletzt: Long, var gespeichert: NetzwerkStandDto? = null, var bereit: Boolean = false,
    )

    private var bindung: Bindung? = null
    private var menschen = mapOf<String, String>()
    private val angemeldet = mutableMapOf<String, Teilnahme>()
    private val json = Json { classDiscriminator = "art"; encodeDefaults = true }

    private fun summe(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun stand(spiel: GespeichertesSpiel, zustand: SpielZustand, partie: String): NetzwerkStandDto {
        menschen = zustand.spieler.filter { it.steuerung == SpielerSteuerung.MENSCH && it.id !in zustand.ausgeschiedeneSpieler }
            .associate { it.id.wert to it.name }
        // Private Fenster und lokale Entwürfe ändern den gemeinsamen Spielstand nicht.
        val inhalt = json.encodeToString(spiel.copy(arbeitsbereiche = emptyMap()))
        return NetzwerkStandDto(partie, spiel.id, zustand.angezeigteRunde, spiel.revision, summe(inhalt))
    }

    @Synchronized
    fun oeffnen(spiel: GespeichertesSpiel, zustand: SpielZustand): NetzwerkStandDto {
        bindung?.let {
            check(it.stand.spielId == spiel.id)
            return it.stand
        }
        val datei = datei(ordner, spiel.id)
        val alt = if (datei.exists()) json.decodeFromString<Bindung>(datei.readText()) else null
        val aktuell = stand(spiel, zustand, alt?.stand?.partie ?: UUID.randomUUID().toString())
        check(alt == null || alt.stand == aktuell) {
            "Der gespeicherte Netzwerkstand weicht ab. Bitte das gemeinsame Original öffnen."
        }
        bindung = alt ?: Bindung(aktuell)
        return aktuell
    }

    private fun sichern(neu: Bindung) {
        datei(ordner, neu.stand.spielId).atomarSchreiben(json.encodeToString(neu))
        bindung = neu
    }

    @Synchronized
    fun anmelden(angabe: NetzwerkBeitrittDto?, token: String, ids: Set<String>) {
        val alt = checkNotNull(bindung)
        require(angabe != null && angabe.partie == alt.stand.partie && angabe.geraet.length in 32..128) {
            "Bitte auf beiden Geräten dieselbe Version und dieselbe Netzwerkpartie öffnen."
        }
        val vorher = angabe.letzterStand
        require(vorher == null || vorher.partie == angabe.partie && vorher.spielId == alt.stand.spielId &&
            (vorher.revision < alt.stand.revision || vorher == alt.stand)) {
            "Der Spielstand weicht ab oder ist auf diesem Gerät neuer. Der lokale Stand bleibt erhalten."
        }
        val geraet = summe(angabe.geraet)
        val eigene = alt.plaetze.filterValues { it == geraet }.keys
        require((eigene.isEmpty() || eigene == ids) && ids.all { alt.plaetze[it] in listOf(null, geraet) }) {
            "Die Spielerplätze dieser Partie sind fest an die bisherigen Geräte gebunden."
        }
        if (eigene.isEmpty()) sichern(alt.copy(plaetze = alt.plaetze + ids.associateWith { geraet }))
        angemeldet.entries.removeAll { (_, t) -> t.ids.any { it in ids } }
        angemeldet[token] = Teilnahme(ids, zeit())
    }

    @Synchronized
    fun fortschritt(spiel: GespeichertesSpiel, zustand: SpielZustand) {
        val alt = checkNotNull(bindung)
        val neu = stand(spiel, zustand, alt.stand.partie)
        if (alt.stand != neu) sichern(alt.copy(stand = neu))
    }

    @Synchronized
    fun melden(token: String, meldung: StandMeldungDto): StandAbgleichDto {
        val teilnahme = angemeldet[token] ?: throw UngueltigeSpielSitzung()
        val stand = checkNotNull(bindung).stand
        if (meldung.verlassen) angemeldet.remove(token)
        else {
            if (zeit() - teilnahme.zuletzt > FRIST) teilnahme.bereit = false
            teilnahme.zuletzt = zeit()
            if (meldung.gespeichert == stand) {
                teilnahme.gespeichert = stand
                if (meldung.fortsetzen) teilnahme.bereit = true
            }
        }
        return status(token)
    }

    private fun status(token: String): StandAbgleichDto {
        val stand = checkNotNull(bindung).stand
        val fehlen = mutableListOf<String>()
        val speichern = mutableListOf<String>()
        val bestaetigen = mutableListOf<String>()
        val jetzt = zeit()
        for ((id, name) in menschen) {
            val t = angemeldet.values.find { id in it.ids }
            when {
                t == null || jetzt - t.zuletzt > FRIST -> fehlen.add(name)
                t.gespeichert != stand -> speichern.add(name)
                !t.bereit -> bestaetigen.add(name)
            }
        }
        return StandAbgleichDto(stand, menschen.values.toList(), fehlen, speichern, bestaetigen, angemeldet[token]?.bereit == true)
    }

    @Synchronized
    fun pruefeFreigabe(token: String, revision: Long) {
        val t = angemeldet[token] ?: throw UngueltigeSpielSitzung()
        check(t.bereit && zeit() - t.zuletzt <= FRIST && status(token).bereit && bindung?.stand?.revision == revision) {
            "Bitte warten, bis alle menschlichen Spieler denselben Stand gespeichert und bestätigt haben."
        }
    }

    companion object {
        private const val FRIST = 45_000L
        fun datei(ordner: File, spielId: Long) = File(ordner, "host-$spielId.json")
        fun partienkennung(ordner: File, spielId: Long): String {
            val stand = Json.decodeFromString<Bindung>(datei(ordner, spielId).readText()).stand
            check(stand.spielId == spielId)
            return stand.partie
        }
    }
}

fun File.atomarSchreiben(text: String) = atomarSchreiben(text.toByteArray())

internal fun File.atomarSchreiben(daten: ByteArray) {
    val ordner = requireNotNull(parentFile)
    ordner.mkdirs()
    val tmp = File.createTempFile("stand-", ".tmp", ordner)
    try {
        tmp.outputStream().use { it.write(daten); it.fd.sync() }
        Files.move(tmp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        tmp.delete()
    }
}
