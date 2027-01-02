package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.adapter.json.ArbeitsspeicherSpielAblage
import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.kapitel.handelsbezug
import de.teutonstudio.zentralbank.protokoll.*
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

/** Ein eigenes Schlüsselpaar je Geräteplatz. Nur der öffentliche Teil verlässt das Gerät. */
@Serializable
internal data class ZeitSignatur(val publicKey: String, val privat: String) {
    companion object {
        fun gueltig(text: String, sig: String, publicKey: String) = Signature.getInstance("SHA256withECDSA").run {
            initVerify(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicKey.bytes())))
            update(text.toByteArray())
            verify(sig.bytes())
        }

        fun neu(): ZeitSignatur {
            val paar = KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"))
            }.generateKeyPair()
            return ZeitSignatur(paar.public.encoded.kodiert(), paar.private.encoded.kodiert())
        }
    }

    fun signieren(text: String): String = Signature.getInstance("SHA256withECDSA").run {
        initSign(KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privat.bytes())))
        update(text.toByteArray())
        sign().kodiert()
    }
}

/** Voriger und neuer Hash beziehen sich auf den gemeinsamen fachlichen Zustand.
 * Lokale Ansichten, Kennwörter, Netzwerk-Tokens und Gerätebelege sind keine Zugdaten. */
@Serializable
internal data class Zugnachweis(
    val rev: Long, val slot: Int, val turn: Int, val prev: String, val hash: String,
    val blob: String, val sig: String = "", val snapshot: Boolean = false,
) {
    fun text(id: String) = "GS2/$id/$rev/$slot/$turn/$prev/$hash/$snapshot/${blob.zeitHash()}"

    fun pruefen(id: String, publicKey: String) {
        val ok = ZeitSignatur.gueltig(text(id), sig, publicKey)
        check(ok) { "Die Unterschrift der Zugübergabe ist ungültig." }
    }
}

@Serializable
internal data class ZeitBefehl(val id: String, val basis: Long, val aktion: SpielAktion.Kapitel)

private val zustandsJson = Json(zeitJson) { allowStructuredMapKeys = true; encodeDefaults = false }

// Dieselben GS2-Bytes wie ein rekursiv sortierter JSON-Baum, ohne den Baum
// zu kopieren oder für jede verschachtelte Liste einen neuen Text anzulegen.
private fun StringBuilder.geordnet(wert: JsonElement) {
    when (wert) {
        is JsonObject -> {
            append('{')
            wert.entries.sortedBy { it.key }.forEachIndexed { index, (name, inhalt) ->
                if (index != 0) append(',')
                append(JsonPrimitive(name)).append(':')
                geordnet(inhalt)
            }
            append('}')
        }
        is JsonArray -> {
            append('[')
            wert.forEachIndexed { index, inhalt ->
                if (index != 0) append(',')
                geordnet(inhalt)
            }
            append(']')
        }
        is JsonPrimitive -> append(wert)
    }
}

internal fun GespeichertesSpiel.zustandsHash(): String = hashText(aktuellerZustand()).zeitHash()

private fun GespeichertesSpiel.hashText(zustand: SpielZustand): String = buildString {
    append("GS2/$engineVersion/$seed/$revision/")
    geordnet(zustandsJson.encodeToJsonElement(SpielZustand.serializer(), zustand))
    append('/')
    val bot = arbeitsbereiche[ZeitPaket.BOT]?.inhalt
    if (bot == null) append("null") else geordnet(bot)
}

internal fun ZeitZugang.nachweis(
    spiel: GespeichertesSpiel, rev: Long, vorher: LokalerStand? = null,
): Zugnachweis {
    val ziel = spiel.amZug()
    val paket = ZeitPaket(id, schluessel)
    val inhalt = if (vorher == null) {
        paket.schreiben(spiel, rev, ziel)
    } else {
        require(vorher.revision + 1 == rev && vorher.spiel.amZug() == platz)
        val befehle = spiel.auftraege.filterKeys { it !in vorher.spiel.auftraege }.map { (id, beleg) ->
            val aktion = beleg.aktion as SpielAktion.Kapitel
            require(beleg.spieler == aktion.spieler)
            require(beleg.spieler == vorher.spiel.menschen[platz].id ||
                (id.startsWith(HANDELSBELEG) && aktion.auftrag.handelsbezug != null))
            ZeitBefehl(id, requireNotNull(beleg.basis), aktion)
        }.sortedBy { it.basis }
        require(befehle.isNotEmpty() && befehle.first().basis == vorher.spiel.revision)
        paket.befehle(befehle, rev, ziel)
    }
    val zug = Zugnachweis(rev, platz, ziel, vorher?.hash ?: "-", spiel.zustandsHash(), inhalt,
        snapshot = vorher == null)
    return zug.copy(sig = requireNotNull(signatur).signieren(zug.text(id)))
}

// Wie beim lokalen Spielen auch Eigentümer, aktive Phase, Belege und Botlauf prüfen.
// Der Absender liefert ausschließlich Befehle, niemals die zu buchenden Ergebnisse.
internal fun LokalerStand.anwenden(
    zug: Zugnachweis, befehle: List<ZeitBefehl>, partie: String, teilnehmer: Map<Int, String>,
): GespeichertesSpiel = runBlocking {
    require(zug.rev == revision + 1 && zug.prev == hash && zug.slot == spiel.amZug())
    require(befehle.isNotEmpty() && befehle.map { it.id }.distinct().size == befehle.size)
    val menschen = spiel.menschen
    val ablage = ArbeitsspeicherSpielAblage()
    ablage.spielSpeichern(spiel)
    val dienst = SpielNetzwerkDienst(ablage)
    val tokens = mutableMapOf<Int, String>()
    var stand = spiel
    for (befehl in befehle) {
        require(stand.amZug() == zug.slot)
        val platz = menschen.indexOfFirst { it.id == befehl.aktion.spieler }
        require(platz >= 0)
        if (platz != zug.slot) {
            stand.pruefeHandelsbeleg(partie, revision, platz, requireNotNull(teilnehmer[platz]), befehl)
        }
        val token = tokens.getOrPut(platz) {
            dienst.beitreten(0, SpielBeitretenAnfrageDto(spielerName = menschen[platz].name)).sessionToken
        }
        require(befehl.id.isNotBlank() && befehl.id == befehl.id.trim() && befehl.id !in stand.auftraege)
        require(befehl.basis == stand.revision)
        dienst.aktionAusfuehren(0, token, AktionAusfuehrenAnfrageDto(
            aktion = befehl.aktion.zuDto(), commandId = befehl.id, expectedRevision = befehl.basis))
        stand = requireNotNull(ablage.spielLaden(0))
    }
    check(stand.amZug() == zug.turn && zug.turn != zug.slot)
    stand
}
