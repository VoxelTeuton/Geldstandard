package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.ArbeitsspeicherSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.angezeigteRunde
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerSteuerung
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.protokoll.AktionAusfuehrenAnfrageDto
import de.teutonstudio.zentralbank.protokoll.zuDto
import de.teutonstudio.zentralbank.protokoll.SpielBeitretenAnfrageDto
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@Serializable
internal data class ZeitZugang(
    val id: String, val platz: Int, val geraet: String, val schluessel: String,
    val codes: List<String> = emptyList(), val eintritt: String? = null,
    val titel: String = "Neue Partie", val revision: Long = -1,
    val vorschau: ZeitVorschau? = null,
    val signatur: ZeitSignatur? = null,
    val gruender: String? = null,
) {
    fun eintrag() = ZeitEintrag(id, titel, revision, platz, vorschau)

    fun einladung(nr: Int): String {
        require(platz == 0 && nr in 1..codes.size)
        val text = if (signatur == null) "GS1.$id.$nr.${codes[nr-1]}.$schluessel"
            else "GS2.$id.$nr.${codes[nr-1]}.$schluessel.${signatur.publicKey.zeitHash()}"
        return "$text.${text.zeitHash().take(10)}"
    }

    companion object {
        fun ausCode(text: String): ZeitZugang {
            val code = text.filterNot { it.isWhitespace() }
            val teile = code.split('.')
            val format = Regex("[A-Za-z0-9_-]{43}")
            val lokal = teile.first() == "GS2"
            require(((lokal && teile.size == 7 && format.matches(teile[5])) ||
                (teile.size == 6 && teile[0] == "GS1")) && zeitId.matches(teile[1]) &&
                teile[2].toIntOrNull() in 1..6 && format.matches(teile[3]) && format.matches(teile[4]) &&
                code.substringBeforeLast('.').zeitHash().take(10) == teile.last()) { "Ungültige Einladung. Bitte den ganzen Code kopieren." }
            return ZeitZugang(teile[1], teile[2].toInt(), zeitGeheimnis(), teile[4], eintritt = teile[3],
                signatur = if (lokal) ZeitSignatur.neu() else null, gruender = if (lokal) teile[5] else null)
        }
    }
}

@Serializable
internal class Entwurf(
    val basis: Long, @Contextual val spiel: GespeichertesSpiel, val uebergabe: String? = null,
    // Nur für den gerade selbst signierten und bytegleich zurückgelesenen Entwurf.
    // Nie aus der Datei übernehmen, auch nicht bei derselben Revision.
    @Transient val eigenerHash: String? = null,
) {
    @Transient var kopie = if (eigenerHash != null) Spielkopie(spiel) else null
        private set

    fun bestaetigt() {
        kopie = null
    }
}

// Die Revision der Vorschau darf der zuletzt geöffneten Partie voraus sein.
@Serializable
data class ZeitVorschau(
    val revision: Long,
    val runde: Int,
    val amZug: Int,
    val namen: List<String>,
    val uebergabeAusstehend: Boolean = false,
)

data class ZeitEintrag(
    val id: String, val titel: String, val revision: Long,
    val platz: Int = -1, val vorschau: ZeitVorschau? = null,
) {
    val meinZug get() = revision >= 0 && platz >= 0 && vorschau?.amZug == platz && !vorschau.uebergabeAusstehend
}

internal val GespeichertesSpiel.menschen get() = startzustand.spieler.filter { it.steuerung == SpielerSteuerung.MENSCH }

internal fun GespeichertesSpiel.vorschau(revision: Long, uebergabe: Boolean = false): ZeitVorschau {
    val stand = aktuellerZustand()
    val plaetze = menschen
    val zug = if (stand.ergebnis != null || plaetze.all { it.id in stand.ausgeschiedeneSpieler }) -1
    else plaetze.indexOfFirst { it.id == stand.aktiverSpieler }.also {
        check(it >= 0) { "Kein gültiger menschlicher Zug nach dem Botlauf." }
    }
    return ZeitVorschau(revision, stand.angezeigteRunde, zug, plaetze.map { it.name }, uebergabe)
}

internal fun GespeichertesSpiel.amZug() = vorschau(0).amZug

private fun File.zugang() = zeitJson.decodeFromString<ZeitZugang>(readText())
private fun File.sichern(z: ZeitZugang) = atomarSchreiben(zeitJson.encodeToString(z))

/** Aufrufer führen die Datei- und Netzoperationen auf einem IO-Thread aus. */
class ZeitArchiv(private val ordner: File, private val netz: ZeitTransport, private val lokalePartien: Boolean = true) {
    private fun datei(id: String): File {
        require(zeitId.matches(id))
        return File(ordner, "$id.json")
    }

    fun liste() = ordner.listFiles().orEmpty().filter { it.extension == "json" && zeitId.matches(it.nameWithoutExtension) }
        .sortedByDescending { it.lastModified() }.map { file ->
            runCatching { file.zugang().eintrag() }
                .getOrElse { ZeitEintrag(file.nameWithoutExtension,"Zugang nicht lesbar",-1) }
        }

    fun anlegen(quelle: GespeichertesSpiel): String {
        val menschen = quelle.menschen
        require(menschen.size in 2..7) { "Wähle mindestens zwei Menschen für das zeitversetzte Spiel." }
        require(quelle.startzustand.spieler.none { it.passwortHash.isNotBlank() }) {
            "Passwortgeschützte Spielstände bleiben auf diesem Gerät."
        }
        val spiel = runBlocking {
            val ablage = ArbeitsspeicherSpielAblage()
            ablage.spielSpeichern(quelle.copy(id = 0, arbeitsbereiche = quelle.arbeitsbereiche.filterKeys { it == ZeitPaket.BOT }))
            // Identischer Bot-Vorlauf wie bei einem Beitritt zum Live-Spiel.
            SpielNetzwerkDienst(ablage).beitreten(0, SpielBeitretenAnfrageDto(spielerName = menschen.first().name))
            requireNotNull(ablage.spielLaden(0))
        }
        val vorschau = spiel.vorschau(-1)
        require(vorschau.amZug >= 0) { "Die Partie ist bereits beendet." }
        val signatur = if (lokalePartien && spiel.startzustand.kapitel != null) ZeitSignatur.neu() else null
        val z = ZeitZugang(UUID.randomUUID().toString(), 0, zeitGeheimnis(), zeitGeheimnis(),
            codes = List(menschen.size-1) { zeitGeheimnis() }, titel = menschen.joinToString { it.name },
            vorschau = vorschau, signatur = signatur, gruender = signatur?.publicKey?.zeitHash())
        val partie = ZeitPartie(datei(z.id),netz)
        partie.sichern(-1, spiel)
        datei(z.id).sichern(z)
        return z.id
    }

    fun anmelden(code: String): String {
        val neu = ZeitZugang.ausCode(code)
        val datei = datei(neu.id)
        if (datei.exists()) {
            val alt = datei.zugang()
            require(alt.platz == neu.platz && alt.schluessel == neu.schluessel && alt.gruender == neu.gruender) {
                "Dieses Gerät ist in der Partie bereits einem anderen Platz zugeordnet."
            }
        } else datei.sichern(neu) // Auch bei verlorener Antwort denselben Gerätenachweis wiederverwenden.
        return neu.id
    }

    // Nur die zuletzt geöffnete Partie zwischen dem lokalen Zugende und dem Abruf behalten.
    private var letztePartie: Pair<String, ZeitPartie>? = null

    @Synchronized
    fun partie(id: String): ZeitPartie {
        letztePartie?.let { if (it.first == id) return it.second }
        return ZeitPartie(datei(id),netz).also { letztePartie = id to it }
    }

    fun tokenAktualisieren(token: String): Boolean {
        var komplett = true
        for (eintrag in liste()) if (eintrag.revision >= 0) {
            runCatching {
                val z = datei(eintrag.id).zugang()
                netz.senden(z.id,"push",z.geraet,buildJsonObject { put("token",token) })
            }.onFailure { if (it is java.io.IOException && it !is ZeitAblehnung) komplett = false }
        }
        return komplett
    }
}

class ZeitPartie internal constructor(private val datei: File, private val netz: ZeitTransport) {
    // Auch ein Android-Hintergrundauftrag kann dieselbe Partie erneut öffnen.
    private companion object { val sperren = List(32) { Any() } }
    private val sperre = sperren[datei.hashCode() and 31]
    private val lokal = LokaleSpieldatei(File(datei.parentFile, datei.nameWithoutExtension + ".zug"), Entwurf.serializer())
    private val abgleich = LokalerAbgleich(datei, netz)

    /** Der Socket nimmt den Umschlag entgegen. Erst der Abgleich übernimmt den Zug. */
    fun direktEmpfang(): DirektEmpfang? = synchronized(sperre) {
        val z = datei.zugang()
        if (z.signatur == null || z.revision < 0) null
        else DirektEmpfang(z.id, z.geraet) { text ->
            synchronized(sperre) {
                if (datei.exists()) abgleich.annehmen(text, datei.zugang().revision) else null
            }
        }
    }

    internal fun sichern(basis: Long, spiel: GespeichertesSpiel, vorschau: ZeitVorschau? = null) = synchronized(sperre) {
        val zugang = if (basis < 0) null else datei.zugang()
        check(zugang == null || zugang.revision == basis) { "Die Partie wurde bereits weitergegeben." }
        val ziel = vorschau?.amZug?.takeIf { it != zugang?.platz }
        val entwurf = when {
            ziel == null || zugang == null -> Entwurf(basis, spiel)
            zugang.signatur != null -> abgleich.verpacken(zugang, spiel)
            else -> Entwurf(basis, spiel, ZeitPaket(zugang.id,zugang.schluessel).schreiben(spiel,basis+1,ziel))
        }
        lokal.speichern(entwurf, entwurf.kopie)
        if (zugang != null && vorschau != null && zugang.vorschau != vorschau) {
            // Ein Fehler beim Zwischenspeichern der Anzeige darf den bereits gesicherten Zug nicht zurückrollen.
            runCatching { datei.sichern(zugang.copy(vorschau = vorschau.copy(uebergabeAusstehend = ziel != null))) }
        }
    }

    /** Nur lesen. Weder einen Platz belegen noch Züge senden oder Push als gesehen markieren. */
    fun vorschauAktualisieren(): ZeitEintrag {
        val vorher = synchronized(sperre) { datei.zugang() }
        if (vorher.revision < 0 || vorher.vorschau?.let { it.amZug == -1 && !it.uebergabeAusstehend } == true)
            return vorher.eintrag()
        if (vorher.signatur != null) {
            val neu = abgleich.vorschau(vorher)
            return synchronized(sperre) {
                val aktuell = datei.zugang()
                if (aktuell != vorher) return@synchronized aktuell.eintrag()
                if (neu != vorher) datei.sichern(neu)
                neu.eintrag()
            }
        }
        // Der Netzwerkaufruf darf das Öffnen der Partie nicht blockieren.
        val remote = netz.senden(vorher.id, "state", vorher.geraet, buildJsonObject {})
        val revision = remote.getValue("rev").jsonPrimitive.long
        val zug = remote.getValue("turn").jsonPrimitive.int
        val alt = vorher.vorschau
        check(revision >= maxOf(vorher.revision, alt?.revision ?: -1))
        if (alt?.revision == revision) {
            check(alt.amZug == zug || alt.uebergabeAusstehend)
            return vorher.eintrag()
        }
        val (_, cloudVorschau) = vorher.cloudSpiel(remote)
        return synchronized(sperre) {
            val z = datei.zugang()
            // In der Zwischenzeit kann die Partie geöffnet, weitergespielt oder entfernt worden sein.
            if (z != vorher) return@synchronized z.eintrag()
            val entwurf = if (revision == z.revision && zug == z.platz)
                lokal.lesen()?.takeIf { it.basis == revision }
            else null
            val vorschau = entwurf?.spiel?.vorschau(revision, entwurf.uebergabe != null) ?: cloudVorschau
            val neu = z.copy(vorschau = vorschau)
            datei.sichern(neu)
            neu.eintrag()
        }
    }

    private fun ZeitZugang.cloudSpiel(remote: JsonObject): Pair<GespeichertesSpiel, ZeitVorschau> {
        val revision = remote.getValue("rev").jsonPrimitive.long
        val zug = remote.getValue("turn").jsonPrimitive.int
        val spiel = ZeitPaket(id, schluessel).lesen(remote.getValue("blob").jsonPrimitive.content, revision, zug)
        val vorschau = spiel.vorschau(revision)
        check(vorschau.namen.size == remote.getValue("count").jsonPrimitive.int &&
            platz in vorschau.namen.indices && vorschau.amZug == zug) { "Der Spielstand passt nicht zur Übergabe." }
        return spiel to vorschau
    }

    // Ein Hintergrundjob quittiert keinen neuen Zug als vom Spieler gesehen.
    fun nachsenden() = synchronized(sperre) {
        if (!datei.exists()) return@synchronized
        val z = datei.zugang()
        val entwurf = lokal.lesen() ?: return@synchronized
        if (z.signatur != null) {
            if (entwurf.uebergabe != null && entwurf.basis == z.revision) abgleich.senden(z, entwurf)
        } else nachsenden(z, entwurf)
    }

    // Beide Aufrufer halten dieselbe Partiensperre. Beim Abruf ist der Entwurf schon eingelesen.
    private fun nachsenden(z: ZeitZugang, entwurf: Entwurf) {
        val paket = entwurf.uebergabe ?: return
        if (entwurf.basis != z.revision) return
        netz.senden(z.id,"turn",z.geraet,buildJsonObject {
            put("rev",entwurf.basis)
            put("turn",entwurf.spiel.amZug())
            put("blob",paket)
        })
    }

    fun loeschen() = synchronized(sperre) {
        val z = datei.zugang()
        require(z.platz == 0)
        netz.senden(z.id,"delete",z.geraet,buildJsonObject {})
        vergessen()
    }

    fun vergessen() = synchronized(sperre) {
        abgleich.vergessen()
        lokal.vergessen()
        check(datei.delete())
    }

    /** Die Cloud-Revision zählt nur Übergaben. Die Engine hat zusätzlich lokale Zwischenrevisionen. */
    fun abrufen(token: String? = null): ZeitBlick = synchronized(sperre) {
        val z = datei.zugang()
        val entwurf = lokal.lesen()
        if (z.signatur != null) {
            val (neu, spiel, status) = abgleich.laden(z, entwurf, token)
            datei.sichern(neu)
            val vorschau = requireNotNull(neu.vorschau)
            return@synchronized ZeitBlick(this, neu, spiel, vorschau.namen,
                vorschau.amZug, status.keys.keys.sorted(), status.push,
                if (vorschau.amZug < 0) null else Handelszugang(neu, status.keys) { abgleich.teilnehmer(neu) })
        }
        fun senden(op: String, daten: JsonObjectBuilder.() -> Unit = {}) =
            netz.senden(z.id,op,z.geraet,buildJsonObject {
                token?.let { put("token",it) }
                daten()
            })
        if (z.revision < 0 && z.platz == 0) {
            val spiel = requireNotNull(entwurf).spiel
            val platz = spiel.amZug()
            senden("create") {
                put("turn",platz)
                put("blob",ZeitPaket(z.id,z.schluessel).schreiben(spiel,0,platz))
                putJsonArray("invites") { z.codes.forEach { add(it.zeitHash()) } }
            }
        }
        var remote = if (z.eintritt == null) senden("state") else senden("join") {
            put("slot",z.platz)
            put("invite",z.eintritt)
        }
        fun revision() = remote.getValue("rev").jsonPrimitive.long
        fun zug() = remote.getValue("turn").jsonPrimitive.int
        check(revision() >= maxOf(0,z.revision,entwurf?.basis ?: -1,z.vorschau?.revision ?: -1)) {
            "Der Cloud-Stand ist älter als der lokale Stand."
        }

        // Nach Prozessende oder Netzabbruch nur übertragen, wenn der Worker noch auf
        // genau diese Übergabe wartet. Eine verlorene Bestätigung braucht keinen zweiten Zug.
        if (entwurf?.uebergabe != null && entwurf.basis == revision() && zug() == z.platz) {
            nachsenden(z, entwurf)
            remote = senden("state")
            check(revision() > entwurf.basis)
        }
        val (cloud, vorschau) = z.cloudSpiel(remote)
        val spiel = if (entwurf?.basis == revision() && zug() == z.platz) entwurf.spiel else
            cloud.mitMetadaten(arbeitsbereiche = cloud.arbeitsbereiche +
                entwurf?.spiel?.arbeitsbereiche.orEmpty().filterKeys { it != ZeitPaket.BOT })
        val namen = vorschau.namen
        val neu = z.copy(titel = "${namen[z.platz]} · ${namen.joinToString()}", revision = revision(), eintritt = null,
            vorschau = if (spiel === entwurf?.spiel) spiel.vorschau(revision()) else vorschau)
        datei.sichern(neu)
        ZeitBlick(this,neu,spiel,namen,zug(),remote.getValue("joined").jsonArray.map { it.jsonPrimitive.int },
            remote.getValue("push").jsonPrimitive.boolean)
    }
}

class ZeitBlick internal constructor(
    private val partie: ZeitPartie, private val zugang: ZeitZugang,
    private val spiel: GespeichertesSpiel, val namen: List<String>,
    val amZug: Int, val angemeldet: List<Int>, val push: Boolean,
    private val handel: Handelszugang? = null,
) {
    val id get() = zugang.id
    val revision get() = zugang.revision
    val platz get() = zugang.platz
    val wartet get() = amZug >= 0 && amZug != platz
    val name get() = namen[platz]
    val runde = requireNotNull(zugang.vorschau).runde
    fun einladung(nr: Int) = zugang.einladung(nr)
    fun spielen(beiUebergabe: () -> Unit = {}) = ZeitSitzung(spiel,platz,amZug,zugang.revision,handel) { neu,vorschau ->
        partie.sichern(zugang.revision,neu,vorschau)
        if (vorschau != null && vorschau.amZug != platz) beiUebergabe()
    }
}

/** Lokaler Router für genau einen Spieler, ohne offenen Port und ohne Anwesenheitsabgleich. */
class ZeitSitzung internal constructor(
    spiel: GespeichertesSpiel, private val platz: Int, private val zug: Int,
    private val basis: Long = 0,
    private val handelszugang: Handelszugang? = null,
    private val sichern: (GespeichertesSpiel,ZeitVorschau?) -> Unit,
) {
    private val ablage = ArbeitsspeicherSpielAblage()
    // Der lokale Client zeichnet Kapitel aus der gefilterten Kapitelsicht.
    // Die zweite Karte braucht er nur in klassischen Partien.
    private val router = SpielNetzwerkRouter(SpielNetzwerkDienst(ablage, nurKapitelkarte = true),0,false)
    private val fertig = MutableStateFlow(false)
    val uebergabe = fertig.asStateFlow()
    val nurLesen get() = platz != zug || fertig.value
    private val name = spiel.menschen[platz].name

    init { runBlocking { ablage.spielSpeichern(spiel) } }

    val handel = handelszugang?.let { ZeitHandel(it, spiel, zug, ::handelsantwort) }

    @Synchronized
    private fun handelsantwort(von: Int, key: String, id: String, aktion: SpielAktion.Kapitel) {
        check(!nurLesen)
        runBlocking {
            val alt = requireNotNull(ablage.spielLaden(0))
            val befehl = ZeitBefehl(id, alt.revision, aktion)
            alt.pruefeHandelsbeleg(requireNotNull(handelszugang).z.id, basis, von, key, befehl)
            require(id !in alt.auftraege)
            // Getrennte Sitzung für die Gegenpartei. Erst nach erfolgreichem
            // Speichern wird die Buchung auch im laufenden Spiel sichtbar.
            val probe = ArbeitsspeicherSpielAblage()
            probe.spielSpeichern(alt)
            val dienst = SpielNetzwerkDienst(probe, nurKapitelkarte = true)
            val token = dienst.beitreten(0, SpielBeitretenAnfrageDto(spielerName = alt.menschen[von].name))
            dienst.aktionAusfuehren(0, token.sessionToken, AktionAusfuehrenAnfrageDto(
                aktion = aktion.zuDto(), commandId = id, expectedRevision = alt.revision))
            val neu = requireNotNull(probe.spielLaden(0))
            check(neu.amZug() == platz)
            sichern(neu, neu.vorschau(basis))
            ablage.spielSpeichern(neu)
            handel?.aktualisieren(neu)
        }
    }

    @Synchronized
    fun bearbeiten(anfrage: NetzwerkAnfrage): NetzwerkAntwort {
        val ziel = anfrage.pfad.substringBefore('?').substringAfterLast('/')
        if (ziel == "join") {
            val dto = zeitJson.decodeFromString<SpielBeitretenAnfrageDto>(anfrage.inhalt)
            require((dto.anmeldungen.singleOrNull()?.spielerName ?: dto.spielerName) == name && dto.anmeldungen.size <= 1)
        }
        val schreibt = anfrage.methode != "GET" && ziel in setOf("actions","plan","workspace")
        if (!schreibt) return router.bearbeiten(anfrage)
        if (nurLesen) return NetzwerkAntwort(409,"{}")
        val vorher = runBlocking { requireNotNull(ablage.spielLaden(0)) }
        try {
            val antwort = router.bearbeiten(anfrage)
            if (antwort.status !in 200..299) {
                runBlocking { ablage.spielSpeichern(vorher) }
                return antwort
            }
            val neu = runBlocking { requireNotNull(ablage.spielLaden(0)) }
            val vorschau = if (ziel == "actions") neu.vorschau(basis) else null
            sichern(neu,vorschau)
            if (vorschau != null && vorschau.amZug != platz) fertig.value = true
            else if (vorschau != null) handel?.aktualisieren(neu)
            return antwort
        } catch (e: Exception) {
            runBlocking { ablage.spielSpeichern(vorher) }
            throw e
        }
    }
}
