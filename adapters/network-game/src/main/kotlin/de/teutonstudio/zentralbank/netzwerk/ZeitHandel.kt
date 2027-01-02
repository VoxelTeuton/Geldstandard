package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

// Die Signatur passt in die Auftragskennung und bleibt damit auch nach einem
// Neustart bei genau diesem Befehl. Die lokale Baurevision darf weiterlaufen.
internal const val HANDELSBELEG = "Handel1-"

private fun handelstext(id: String, rev: Long, platz: Int, gebot: Gebot, aktion: SpielAktion.Kapitel) =
    "GS2-Handel1/$id/$rev/$platz/" + zeitJson.encodeToString(gebot).zeitHash() + "/" +
        zeitJson.encodeToString(aktion).zeitHash()

internal fun GespeichertesSpiel.pruefeHandelsbeleg(
    id: String, rev: Long, platz: Int, key: String, befehl: ZeitBefehl,
) {
    val z = aktuellerZustand()
    val a = befehl.aktion
    require(befehl.id.startsWith(HANDELSBELEG) && befehl.id.length <= 128)
    require(a.spieler == menschen[platz].id && a.zug == z.zugStatus?.zugId)
    val bezug = requireNotNull(a.auftrag.handelsbezug)
    val g = requireNotNull(z.kapitel?.angebote?.singleOrNull { it.id == bezug })
    require(z.darfTauschAntworten(a.spieler, g))
    require(ZeitSignatur.gueltig(handelstext(id, rev, platz, g, a), befehl.id.removePrefix(HANDELSBELEG), key))
}

@Serializable
data class ZeitHandelssicht(
    val angebote: List<Gebot> = emptyList(),
    val antworten: List<Handelsantwort> = emptyList(),
)

@Serializable
private data class Handelspost(
    val sicht: ZeitHandelssicht? = null,
    val aktion: SpielAktion.Kapitel? = null,
    val beleg: String? = null,
    val gebucht: Boolean = false,
)

internal class Handelszugang(
    val z: ZeitZugang, val keys: Map<Int, String>, val nachladen: () -> Map<Int, String>,
)

/** Nur der Zugspieler schreibt den Entwurf. Die Gegenseite bekommt pro
 * Übergabestand nur ihre eigenen offenen Verträge und Rückmeldungen. */
class ZeitHandel internal constructor(
    private val zugang: Handelszugang, spiel: GespeichertesSpiel, private val zug: Int,
    private val buchen: (Int, String, String, SpielAktion.Kapitel) -> Unit,
) {
    private val z = zugang.z
    private val paket = ZeitPaket(z.id, z.schluessel)
    private val personen = spiel.menschen.map { it.id }
    private val zugId = spiel.aktuellerZustand().zugStatus?.zugId
    private val eingang = MutableStateFlow(ZeitHandelssicht())
    val sicht = eingang.asStateFlow()
    private var senden: ((String) -> Boolean)? = null
    private var ausgang = emptyMap<Int, ZeitHandelssicht>()
    private var offen: Pair<String, CompletableDeferred<Boolean>>? = null
    private val keys = zugang.keys.toMutableMap()

    init { aktualisieren(spiel) }

    @Synchronized
    fun verbinden(kanal: (String) -> Boolean) {
        senden = kanal
        if (zug != z.platz) sende(zug, Handelspost())
        else ausgang.forEach { (an, stand) -> sende(an, Handelspost(sicht = stand)) }
    }

    @Synchronized
    fun trennen() {
        senden = null
        eingang.value = ZeitHandelssicht()
        offen?.second?.complete(false)
    }

    private fun sende(an: Int, post: Handelspost): Boolean {
        val kanal = senden ?: return false
        // Ein abgebrochener Socket darf niemals die lokale Buchung zurückrollen.
        return runCatching {
            val blob = paket.handel(zeitJson.encodeToString(post), z.revision, z.platz, an)
            blob.length <= 65536 && kanal("H1:$an:$blob")
        }.getOrDefault(false)
    }

    @Synchronized
    internal fun aktualisieren(spiel: GespeichertesSpiel) {
        if (zug != z.platz) return
        val stand = spiel.aktuellerZustand()
        val k = stand.kapitel ?: return
        if (k.angebote.isEmpty() && k.handelsantworten.isEmpty() && ausgang.isEmpty()) return
        val neu = buildMap {
            personen.forEachIndexed { an, ich ->
                if (an == zug) return@forEachIndexed
                val angebote = k.angebote.filter { stand.darfTauschAntworten(ich, it) }
                val antworten = k.handelsantworten.filter { it.von == ich || it.an == ich }
                if (angebote.isNotEmpty() || antworten.isNotEmpty()) put(an, ZeitHandelssicht(angebote, antworten))
            }
        }
        val alt = ausgang
        ausgang = neu
        if (neu != alt) for (an in neu.keys + alt.keys) {
            if (neu[an] != alt[an]) sende(an, Handelspost(sicht = neu[an] ?: ZeitHandelssicht()))
        }
    }

    suspend fun antworten(auftrag: Auftrag): Boolean {
        val fertig = CompletableDeferred<Boolean>()
        val g = eingang.value.angebote.singleOrNull { it.id == auftrag.handelsbezug } ?: return false
        val aktion = SpielAktion.Kapitel(personen[z.platz], zugId ?: return false, auftrag)
        val beleg = HANDELSBELEG + requireNotNull(z.signatur).signieren(handelstext(z.id, z.revision, z.platz, g, aktion))
        try {
            synchronized(this) {
                if (offen != null || g !in eingang.value.angebote) return false
                offen = beleg to fertig
                if (!sende(zug, Handelspost(aktion = aktion, beleg = beleg))) return false
            }
            return withTimeoutOrNull(12_000) { fertig.await() } == true
        } finally {
            synchronized(this) { if (offen?.first == beleg) offen = null }
        }
    }

    /** true fordert auf dem Zuggerät eine neue lokale Beobachtung an.
     * Während einer Schlüsselabfrage bleibt die Bausitzung frei. */
    fun empfangen(text: String): Boolean {
        require(text.length <= 65541 && text.startsWith("H1:"))
        val von = text.substringBeforeLast(':').substringAfter(':').toInt()
        require(von in personen.indices && von != z.platz && (zug == z.platz || von == zug))
        val klar = paket.handelLesen(text.substringAfterLast(':'), z.revision, von, z.platz)
        val post = zeitJson.decodeFromString<Handelspost>(klar)
        if (von == zug) {
            synchronized(this) {
                val stand = requireNotNull(post.sicht)
                require(stand.angebote.all { it.von == personen[zug] && it.angebot.partner == personen[z.platz] })
                eingang.value = stand
                offen?.let { (id, ok) -> if (post.beleg == id) ok.complete(post.gebucht) }
            }
            return false
        }
        val a = post.aktion
        val gebucht = if (a == null) false else runCatching {
            require(a.spieler == personen[von] && a.auftrag.handelsbezug != null)
            val key = keys.getOrPut(von) {
                val neu = zugang.nachladen()
                check(keys.all { (i, k) -> neu[i] == k })
                neu.getValue(von)
            }
            buchen(von, key, requireNotNull(post.beleg), a)
        }.isSuccess
        synchronized(this) {
            sende(von, Handelspost(sicht = ausgang[von] ?: ZeitHandelssicht(), beleg = post.beleg, gebucht = gebucht))
        }
        return gebucht
    }
}
