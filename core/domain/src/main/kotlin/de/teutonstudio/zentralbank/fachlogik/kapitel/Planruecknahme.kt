package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Der Host ermittelt die Folgen und den Freigabebedarf selbst und vergleicht den Beleg. */
@Serializable
data class Planbeleg(val kennung: String, val freigabe: Boolean)

data class Planposten(val auftrag: Auftrag, val schritt: Int? = null, val sperre: String? = null)
data class Planfolge(val auftrag: Auftrag, val pausieren: Boolean)
data class Planvorschau(val ziel: Auftrag, val folgen: List<Planfolge>, val befehl: Auftrag)

internal val Vorgang.istPlanaenderung get() = this==PLAN_ENTFERNEN || this==PLAN_PAUSIEREN ||
    this==PLAN_STREICHEN || this==PLAN_FORTSETZEN
internal val Vorgang.imZugplan get() = when (this) {
    WAEHLEN, VERWERFEN, WEITER, ENDE, AUFGEBEN, BAU_FORTSETZEN, BAU_PAUSIEREN, BAU_STREICHEN,
    ALLE_REPARIEREN, MARSCH_ENTFERNEN, KRIEG_ENTFERNEN -> false
    else -> !istPlanaenderung
}

val Vorgang.betriebseinstellung get() = when (this) {
    AUTO_AN, AUTO_AUS, VERARBEITEN, LAUF_ZURUECK, PAUSE -> true
    else -> false
}

private const val verbindlich = "Ein anderer Spieler hat bereits zugestimmt."
private const val fremd = "Die Antwort eines anderen Spielers bleibt bestehen."
internal const val veraltet = "Der Zugplan hat sich geändert. Wähle den Eintrag erneut."
private const val altstand = "Für diese Buchung fehlt der Ausgangsstand im gespeicherten Zug."

/** Das Zugbuch enthält berechnete Beträge und Wege. Bei einer Gegenzeichnung
 * steht dort der abgeschlossene Direkttausch, im Verlauf die fremde Antwort. */
fun SpielZustand.planposten(ich: SpielerId): List<Planposten> {
    val k=requireNotNull(kapitel)
    val buch=k.reiche.getValue(ich).zugbuch
    if (ich!=aktiverSpieler) return buch.map { Planposten(it) }
    val verlauf=k.bauverlauf ?: return buch.map { Planposten(it,sperre=altstand) }
    val antworten=verlauf.schritte.mapNotNull { schritt ->
        val e=schritt.ereignis
        if (e.spieler==ich) null else e.buchung.handelsbezug?.let { it to e.buchung.vorgang }
    }.toMap()
    var pos=verlauf.anfang.reiche.getValue(ich).zugbuch.size
    return buildList {
        for (alt in buch.take(pos)) add(Planposten(alt,sperre=altstand))
        for ((i,schritt) in verlauf.schritte.withIndex()) {
            val e=schritt.ereignis
            val a=e.buchung
            if (!a.vorgang.imZugplan || (e.spieler!=ich && a.vorgang!=ANNEHMEN)) continue
            val eintrag=when {
                a.vorgang.betriebseinstellung || a.vorgang==ALLIANZANTWORT || a.vorgang==HANDEL_ABLEHNEN -> a
                else -> buch[pos++]
            }
            val sperre=when {
                a.vorgang==ANNEHMEN || a.vorgang==DIREKTTAUSCH || a.vorgang==FRIEDEN ||
                    a.vorgang==VERTRAGSANTWORT && a.bestaetigt -> verbindlich
                a.vorgang==ANGEBOT && schritt.nummer in antworten ->
                    if (antworten[schritt.nummer]==ANNEHMEN) verbindlich else fremd
                else -> null
            }
            add(Planposten(eintrag,i,sperre))
        }
    }
}

/** Vor der Bestätigung und beim Buchen gilt dieselbe Prüfung. Auch bei einer
 * gleichermaßen langen, inzwischen geänderten Liste darf kein Index verrutschen. */
fun SpielZustand.planvorschau(art: Vorgang, index: Int): Planvorschau = berechnePlan(art,index).first

internal fun SpielZustand.planAendern(a: Auftrag): SpielZustand {
    if (a.vorgang==PLAN_FORTSETZEN) return gemeinsamFortsetzen(a)
    val (vorschau,neu)=berechnePlan(a.vorgang,a.id)
    require(a==vorschau.befehl) { veraltet }
    return neu
}

internal fun SpielZustand.planbeleg(art: Vorgang, index: Int, freigabe: Boolean,
                                    folgen: List<Planfolge> = emptyList(), gruppe: List<Int> = emptyList()): Planbeleg {
    val k=requireNotNull(kapitel)
    val beleg=MessageDigest.getInstance("SHA-256")
    fun merke(text: String) = beleg.update(text.toByteArray())
    merke("${zugStatus?.zugId}:$art:$index:")
    merke(Json.encodeToString(k.bauverlauf?.schritte.orEmpty()))
    merke(Json.encodeToString(k.reiche.getValue(requireNotNull(aktiverSpieler)).pausierteBauten))
    if (gruppe.isNotEmpty()) merke(Json.encodeToString(gruppe))
    for (folge in folgen) {
        merke(if (folge.pausieren) "P" else "E")
        merke(Json.encodeToString(folge.auftrag))
    }
    return Planbeleg(beleg.digest().toHexString(),freigabe)
}

// Auch ein weiterhin zulässiger Marsch darf kein Gefecht verlieren oder neu auslösen.
private fun SpielZustand.neueBerichte(vorher: SpielZustand, ich: SpielerId): List<Kriegsereignis> {
    val alt=requireNotNull(vorher.kapitel).reiche.getValue(ich).kriegsbericht
    return requireNotNull(kapitel).reiche.getValue(ich).kriegsbericht.drop(alt.size)
}

// „Lauf zurück“ muss immer genau den damals letzten Lauf treffen, auch bei gleichen Rezepten.
private fun List<Bauschritt>.laufpaare(): Map<Int,Int> {
    val offen=mutableMapOf<Int,MutableList<Int>>()
    return buildMap {
        for ((i,schritt) in this@laufpaare.withIndex()) {
            val a=schritt.ereignis.buchung
            when (a.vorgang) {
                AUTO_AN, AUTO_AUS -> offen.remove(a.id)
                VERARBEITEN -> offen.getOrPut(a.id) { mutableListOf() }.add(i)
                LAUF_ZURUECK -> offen[a.id]?.removeLastOrNull()?.let { put(it,i) }
                else -> Unit
            }
        }
    }
}

private fun SpielZustand.berechnePlan(art: Vorgang, index: Int): Pair<Planvorschau,SpielZustand> {
    val ich=requireNotNull(aktiverSpieler)
    val k=requireNotNull(kapitel)
    require(art.istPlanaenderung && art!=PLAN_FORTSETZEN && spielabschnitt==Spielabschnitt.REGULAER && ergebnis==null)
    val pausen=k.reiche.getValue(ich).pausenliste
    val folgen=mutableListOf<Planfolge>()
    val schritte=k.bauverlauf?.schritte.orEmpty()
    fun ergebnis(ziel: Auftrag, neu: SpielZustand): Pair<Planvorschau,SpielZustand> {
        val freigabe=ziel.brauchtFreigabe || folgen.any { it.auftrag.brauchtFreigabe }
        val befehl=Auftrag(art,index,bestaetigt=folgen.isNotEmpty(),planbeleg=planbeleg(art,index,freigabe,folgen))
        return Planvorschau(ziel,folgen,befehl) to neu
    }
    if (art==PLAN_STREICHEN) {
        val ziel=requireNotNull(pausen.bauten.getOrNull(index)) { veraltet }
        val rest=pausen.ohne { i,a ->
            val abhaengig=i!=index && ziel.pausierteNummer?.let(a::verweistAufBau)==true
            if (abhaengig) folgen.add(Planfolge(a,false))
            i==index || abhaengig
        }
        return ergebnis(ziel,mitPausen(ich,rest))
    }

    val verlauf=requireNotNull(k.bauverlauf) { veraltet }
    val posten=planposten(ich).associateBy { it.schritt }
    val ziel=requireNotNull(posten[index]) { veraltet }
    require(art!=PLAN_PAUSIEREN || ziel.auftrag.istBauplan)
    val rest=mutableListOf<Bauschritt>()
    val pausiert=mutableListOf<Auftrag>()
    val verschoben=mutableSetOf<Int>()
    val gestrichen=mutableSetOf<Int>()
    val laufpaare=schritte.laufpaare()
    val ohneLauf=mutableSetOf<Int>()
    val umgeschaltet=mutableSetOf<Int>()
    val letzterMarsch=schritte.indexOfLast { it.ereignis.buchung.vorgang==MARSCH }
    var neu=plananfang(verlauf)
    var original=neu
    for ((i,schritt) in schritte.withIndex()) {
        val e=schritt.ereignis
        val a=e.buchung
        if (i==index) original=neu
        val vorher=original
        if (i in index..letzterMarsch) original=try {
            original.wiederhole(schritt)
        } catch (fehler: RuntimeException) {
            throw IllegalArgumentException("Der bisherige Zugplan konnte nicht geprüft werden.",fehler)
        }
        // Ein Folgemarsch derselben Truppe könnte von der alten Ecke aus
        // ebenfalls gültig sein, würde aber einen anderen Weg zurücklegen.
        val folgemarsch=a.vorgang==MARSCH && (a.id in verschoben || a.ritter.any { it in verschoben })
        val folgeschalter=a.vorgang==PAUSE && a.id in umgeschaltet
        if (i!=index && !folgemarsch && !folgeschalter && i !in ohneLauf) {
            val versuch=try {
                neu.wiederhole(schritt)
            } catch (fehler: RuntimeException) {
                if (i<index || fehler !is IllegalArgumentException && fehler !is NoSuchElementException)
                    throw IllegalArgumentException("Der bisherige Zugplan konnte nicht geprüft werden.",fehler)
                null
            }
            if (versuch!=null && (i<index || a.vorgang!=MARSCH ||
                    versuch.neueBerichte(neu,ich)==original.neueBerichte(vorher,ich))) {
                neu=versuch
                rest.add(schritt)
                continue
            }
        }
        require(e.spieler==ich && e.zug==zugStatus?.zugId) { fremd }
        val eintrag=requireNotNull(posten[i]) { "Diese Änderung ist im laufenden Zug nicht möglich." }
        require(eintrag.sperre==null) { eintrag.sperre ?: verbindlich }
        val pause=if (i==index) art==PLAN_PAUSIEREN else a.istBauplan && gestrichen.none(a::verweistAufBau)
        if (i!=index) folgen.add(Planfolge(eintrag.auftrag,pause))
        if (pause) pausiert.add(schritt.pausenauftrag(neu))
        else if (a.vorgang==BAU || a.vorgang==EINHEIT) gestrichen.add(schritt.nummer)
        laufpaare[i]?.let(ohneLauf::add)
        if (a.vorgang==PAUSE && !umgeschaltet.add(a.id)) umgeschaltet.remove(a.id)
        if (a.vorgang==MARSCH) {
            verschoben.add(a.id)
            verschoben.addAll(a.ritter)
        }
    }
    val behalten=pausen.dazu(pausiert,gemeinsam=art==PLAN_PAUSIEREN).ohne { _,plan ->
        val verwaist=gestrichen.any(plan::verweistAufBau)
        if (verwaist) folgen.add(Planfolge(plan,false))
        verwaist
    }
    val stand=requireNotNull(neu.kapitel).copy(nummer=k.nummer,bauverlauf=verlauf.copy(schritte=rest))
    return ergebnis(ziel.auftrag,neu.copy(kapitel=stand).mitPausen(ich,behalten))
}
