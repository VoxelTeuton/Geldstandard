package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import java.io.File
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@Serializable
internal data class LokalerStand(
    val revision: Long, val hash: String, @Contextual val spiel: GespeichertesSpiel, val keys: Map<Int, String>,
)

@Serializable
internal data class PostStatus(
    val rev: Long, val turn: Int, val count: Int, val hash: String, val keys: Map<Int, String>,
    val push: Boolean, val round: Int, val digest: String? = null, val post: String? = null,
    val hilfe: Boolean = false, val quittieren: Boolean = false, val rettung: Boolean = false,
)

private val statusJson = Json(zeitJson) { ignoreUnknownKeys = true }

class DirektEmpfang internal constructor(
    val id: String, val geraet: String, val annehmen: (String) -> String?,
)

/** Die .stand-Datei ist der letzte geprüfte gemeinsame Stand. Die .zug-Datei
 * bleibt der private, auch nach einem Absturz erneut sendbare Arbeitsstand. */
internal class LokalerAbgleich(private val datei: File, private val netz: ZeitTransport) {
    private val standDatei = LokaleSpieldatei(
        File(datei.parentFile, datei.nameWithoutExtension + ".stand"), LokalerStand.serializer(),
    ) { stand ->
        check(stand.hash == stand.spiel.zustandsHash()) { "Lokaler Spielstand stimmt nicht mit dem Hash überein." }
    }
    private val eingang = File(datei.parentFile, datei.nameWithoutExtension + ".post")

    // Transportquittung erst nach fsync. Für den fachlichen Stand zählt
    // anschließend nur das vom Worker atomar gewählte Paket.
    fun annehmen(text: String, revision: Long): String? {
        if (text.length > 1_820_000) return null
        val angebot = zeitJson.parseToJsonElement(text).jsonObject
        val post = angebot.getValue("post").jsonPrimitive.content
        val digest = post.zeitHash()
        if (digest != angebot.getValue("digest").jsonPrimitive.content) return null
        val zug = zeitJson.decodeFromString<Zugnachweis>(post)
        if (zug.rev != revision + 1 || zug.snapshot) return null
        if (eingang.exists()) {
            val alt = eingang.readText()
            if (alt != post && zeitJson.decodeFromString<Zugnachweis>(alt).rev > revision) return null
        }
        eingang.atomarSchreiben(post)
        return digest
    }

    fun vergessen() {
        standDatei.vergessen()
        check(!eingang.exists() || eingang.delete())
    }

    fun verpacken(z: ZeitZugang, spiel: GespeichertesSpiel): Entwurf {
        val basis = requireNotNull(standDatei.lesen())
        check(z.revision == basis.revision) { "Die Partie wurde bereits weitergegeben." }
        val zug = z.nachweis(spiel, z.revision + 1, basis)
        return Entwurf(z.revision, spiel, zeitJson.encodeToString(zug), zug.hash)
    }

    private fun ZeitZugang.status(op: String, daten: JsonObjectBuilder.() -> Unit = {}): PostStatus {
        val antwort = netz.senden(id, op, geraet, buildJsonObject(daten))
        val s = statusJson.decodeFromJsonElement(PostStatus.serializer(), antwort)
        check(s.rev >= maxOf(0L, revision, vorschau?.revision ?: -1L))
        check(s.keys[platz] == signatur?.publicKey && s.keys[0]?.zeitHash() == gruender)
        check(s.count in 2..7 && s.keys.keys.all { it in 0 until s.count } && s.turn in -1 until s.count)
        return s
    }

    // Ein Mitspieler kann erst nach dem Öffnen des Zugbretts beitreten.
    fun teilnehmer(z: ZeitZugang): Map<Int, String> = z.status("abgleich").also {
        check(it.rev == z.revision && it.turn == z.platz)
    }.keys

    fun vorschau(z: ZeitZugang): ZeitZugang {
        val s = z.status("abgleich")
        val alt = requireNotNull(z.vorschau)
        if (s.rev == alt.revision) return z
        return z.copy(vorschau = ZeitVorschau(s.rev, s.round, s.turn, alt.namen))
    }

    fun senden(z: ZeitZugang, entwurf: Entwurf) {
        senden(z, entwurf, null, requireNotNull(standDatei.lesen()))
    }

    // Der Abruf hält die Partiensperre bereits vom Lesen bis zum atomaren Speichern.
    private fun senden(
        z: ZeitZugang, entwurf: Entwurf, token: String?, basis: LokalerStand,
    ): Pair<PostStatus, LokalerStand> {
        val post = requireNotNull(entwurf.uebergabe)
        val zug = zeitJson.decodeFromString<Zugnachweis>(post)
        check(zug.slot == z.platz && zug.rev == entwurf.basis + 1 && !zug.snapshot)
        zug.pruefen(z.id, requireNotNull(z.signatur).publicKey)
        check(zug.hash == (entwurf.eigenerHash ?: entwurf.spiel.zustandsHash()))
        check((basis.revision == entwurf.basis && basis.hash == zug.prev) ||
            (basis.revision == zug.rev && basis.hash == zug.hash))
        val s = z.status("zug") {
            put("post", post)
            put("round", entwurf.spiel.vorschau(zug.rev).runde)
            token?.let { put("token", it) }
        }
        check(s.rev >= zug.rev && (s.rev != zug.rev || s.hash == zug.hash && s.turn == zug.turn))
        check(basis.keys.all { (i, key) -> s.keys[i] == key })
        val bestaetigt = if (basis.revision < zug.rev) {
            LokalerStand(zug.rev, zug.hash, entwurf.spiel, s.keys).also { standDatei.speichern(it, entwurf.kopie) }
        } else basis
        entwurf.bestaetigt()
        return s to bestaetigt
    }

    private fun empfangen(z: ZeitZugang, alt: LokalerStand?, s: PostStatus): LokalerStand {
        val digest = requireNotNull(s.digest)
        val post = s.post ?: eingang.readText()
        check(post.zeitHash() == digest)
        val zug = zeitJson.decodeFromString<Zugnachweis>(post)
        check(alt == null || alt.keys.all { (i, key) -> s.keys[i] == key })
        zug.pruefen(z.id, s.keys.getValue(zug.slot))
        val paket = ZeitPaket(z.id, z.schluessel)
        val spiel = if (zug.snapshot) {
            require(zug.prev == "-" && ((alt == null && zug.rev == 0L && zug.slot == 0) ||
                (s.rettung && zug.rev == s.rev && zug.hash == s.hash)))
            paket.lesen(zug.blob, zug.rev, zug.turn)
        } else {
            requireNotNull(alt).anwenden(zug, paket.befehle(zug), z.id, s.keys)
        }
        check(spiel.menschen.size == s.count && spiel.amZug() == zug.turn && zug.rev <= s.rev)
        check(spiel.zustandsHash() == zug.hash) { "Die Berechnung des empfangenen Zugs weicht ab." }
        if (zug.rev == s.rev) check(zug.hash == s.hash && zug.turn == s.turn)
        val stand = LokalerStand(zug.rev, zug.hash, spiel, s.keys)
        standDatei.speichern(stand)
        if (eingang.exists()) eingang.delete()
        return stand
    }

    fun laden(z: ZeitZugang, entwurf: Entwurf?, token: String?): Triple<ZeitZugang, GespeichertesSpiel, PostStatus> {
        val key = requireNotNull(z.signatur).publicKey
        var stand = standDatei.lesen()
        val neu = z.revision < 0 && z.platz == 0 && stand == null
        val ausgang = entwurf?.takeIf { it.basis >= 0 && it.uebergabe != null && it.basis == z.revision }
        var s = when {
            neu -> {
                val spiel = requireNotNull(entwurf).spiel
                val start = z.nachweis(spiel, 0)
                val status = z.status("lokal") {
                    put("key", key)
                    put("post", zeitJson.encodeToString(start))
                    put("round", spiel.vorschau(0).runde)
                    putJsonArray("invites") { z.codes.forEach { add(it.zeitHash()) } }
                    token?.let { put("token", it) }
                }
                check(status.rev == 0L && status.hash == start.hash)
                stand = LokalerStand(0, start.hash, spiel, status.keys).also(standDatei::speichern)
                status
            }
            ausgang != null && stand?.revision == ausgang.basis -> {
                val (status, bestaetigt) = senden(z, ausgang, token, stand)
                stand = bestaetigt
                status
            }
            else -> z.status(if (z.eintritt == null) "abgleich" else "beitritt") {
                if (z.eintritt != null) {
                    put("invite", z.eintritt)
                    put("slot", z.platz)
                    put("key", key)
                }
                token?.let { put("token", it) }
                put("after", stand?.revision ?: -1L)
            }
        }
        while ((stand?.revision ?: -1L) < s.rev) {
            val alt = stand
            if (s.digest == null && ausgang != null && alt != null) {
                s = z.status("abgleich") { put("after", alt.revision) }
            }
            if (s.digest == null || (s.post == null && (!eingang.exists() || eingang.readText().zeitHash() != s.digest))) {
                netz.senden(z.id, "hilfe", z.geraet, buildJsonObject {})
                error("Ein lokaler Stand fehlt. Ein anderes Gerät muss die Partie öffnen und den Stand bereitstellen.")
            }
            stand = empfangen(z, alt, s)
            if (stand.revision < s.rev) {
                val nach = stand.revision
                s = z.status("abgleich") { put("after", nach) }
            }
        }
        val lokal = requireNotNull(stand)
        check(lokal.revision == s.rev && lokal.hash == s.hash && lokal.spiel.amZug() == s.turn)
        check(lokal.keys.all { (i, k) -> s.keys[i] == k })
        // Erst nach atomarer Speicherung quittieren. Auch nach verlorener Antwort wiederholbar.
        if (s.quittieren || s.rettung) {
            netz.senden(z.id, "quittung", z.geraet, buildJsonObject {
                put("rev", lokal.revision)
                put("hash", lokal.hash)
            })
        }
        if (s.hilfe) {
            val kopie = z.nachweis(lokal.spiel, lokal.revision)
            netz.senden(z.id, "rettung", z.geraet, buildJsonObject { put("post", zeitJson.encodeToString(kopie)) })
        }
        val spiel = if (entwurf?.basis == lokal.revision && s.turn == z.platz) entwurf.spiel else {
            val privat = entwurf?.spiel?.arbeitsbereiche.orEmpty().filterKeys { it != ZeitPaket.BOT }
            lokal.spiel.mitMetadaten(arbeitsbereiche = lokal.spiel.arbeitsbereiche + privat)
        }
        val v = spiel.vorschau(lokal.revision)
        val zugang = z.copy(revision = lokal.revision, eintritt = null, vorschau = v,
            titel = "${v.namen[z.platz]} · ${v.namen.joinToString()}")
        return Triple(zugang, spiel, s)
    }
}
