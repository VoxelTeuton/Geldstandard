package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

val marktplatzbedarf = mapOf(Rohstoff.NAHRUNG to 1, Rohstoff.STAMM to 1)
val grossmarktplatzbedarf = mapOf(Rohstoff.NAHRUNG to 2, Rohstoff.STAMM to 3)
val stegbedarf = mapOf(Rohstoff.STAMM to 2)

fun Bau.fixkosten(stammverbrauch: Boolean = true) = when {
    imBau -> emptyMap()
    modern -> typ.verbrauch
    stammverbrauch && typ==BauteilTyp.GROSSBAHNHOF -> grossmarktplatzbedarf
    gross -> mapOf(Rohstoff.NAHRUNG to 2)
    stammverbrauch && typ==BauteilTyp.BAHNHOF -> marktplatzbedarf
    stammverbrauch && typ==BauteilTyp.HAFEN -> stegbedarf
    else -> mapOf(Rohstoff.NAHRUNG to 1)
}

data class Standortkosten(
    val bedarf: Map<Rohstoff,Int>,
    val betreut: List<Int> = emptyList(),
    val naechsteStufe: Int? = null,
    val naechsteWare: Rohstoff? = null,
    val handelsrabatt: Map<Rohstoff,Int> = emptyMap(),
) {
    val gebaeude get() = betreut.size
}

/** Wie beim Ertrag hat jedes Feld genau einen zuständigen Standort, auch im Kutschennetz.
 * Lager, Banken und pausierte Betriebe brauchen weiter Betreuung. */
fun Kapitelstand.standortkosten(spieler: SpielerId, stammverbrauch: Boolean = true,
                                betreuungskosten: Boolean = true,
                                stammverbrauchGrossmarkt: Boolean = stammverbrauch,
                                marktpreise: Map<Rohstoff,Geld> = handel.startpreise,
                                welt: Spielkarte? = null): Map<Int,Standortkosten> {
    val eigene = von(spieler)
    val gestaffelt = betreuungskosten && standard==Standard.ROHSTOFF
    val mitHandel = handelsstandorte(spieler,welt)
    // Ab dem Goldstandard kürzt sich der gemeinsame Umrechnungsfaktor in Gold heraus.
    val kurse by lazy {
        if (standard==Standard.ROHSTOFF) handel.goldpreise()
        else marktpreise.filterValues { it>Geld.NULL }.mapValues { Bruch.von(it.value.centWert) }
    }
    val zuordnung = eigene.asSequence()
        .filter { it.feld!=null && !it.imBau && !it.zerstoert }
        .groupBy({ zugang(it)?.id },{ it.id })
    return eigene.filter { it.ecke!=null }.associate { ort ->
        if (ort.imBau) return@associate ort.id to Standortkosten(emptyMap())
        val grund = ort.fixkosten(if (ort.typ==BauteilTyp.GROSSBAHNHOF) stammverbrauchGrossmarkt else stammverbrauch)
        val betreut = zuordnung[ort.id].orEmpty()
        val kosten = if (!gestaffelt || ort.modern) Standortkosten(grund,betreut) else {
            val frei = if (ort.hafen) 0 else gruendung.size
            val stufen = (betreut.size-frei).coerceAtLeast(0)/4
            val bedarf = grund + rohstoffe(Rohstoff.BRETTER to (stufen+1)/2, Rohstoff.ZIEGEL to stufen/2)
            Standortkosten(bedarf,betreut,frei+4*(stufen+1),
                if (stufen%2==0) Rohstoff.BRETTER else Rohstoff.ZIEGEL)
        }
        ort.id to if (ort.id in mitHandel) kosten.mitHandelsrabatt(kurse) else kosten
    }
}

fun Kapitelstand.laufzahl(b: Bau): Int {
    if (b.imBau || b.zerstoert || b.werksausfall) return 0
    if (b.typ==BauteilTyp.GOLDMINE) {
        val leistung = goldleistung(b)
        return goldfeld(b)?.foerderung(leistung) ?: leistung
    }
    val faktor = zugang(b)?.faktor(b) ?: return 0
    return b.typ.grundlaeufe * faktor * if (b.modern) 2 else 1
}

internal fun Buchung.verarbeitung(a: Auftrag) {
    val b = aktuell(a.id)
    require(!b.werksausfall) { "Werksausfall bis zum Zugende." }
    require(!b.imBau) { "Ertrag erst ab der nächsten Runde." }
    require(b.typ.produktionsArt == ProduktionsArt.VERARBEITUNG) { "Kein Verarbeitungsbetrieb." }
    val plan = reich.manuell
    val bisher = plan[b.id].orEmpty()
    val neu = when (a.vorgang) {
        AUTO_AN -> plan - b.id
        AUTO_AUS -> plan + (b.id to emptyList())
        LAUF_ZURUECK -> {
            require(bisher.isNotEmpty()) { "Kein Lauf zum Zurücknehmen." }
            plan + (b.id to bisher.dropLast(1))
        }
        VERARBEITEN -> {
            require(!b.pausiert) { "Starte zuerst die Produktion." }
            require(b.typ.rezepte.any { it.zutat == a.geben }) { "Dieses Rezept ist hier nicht möglich." }
            require(bisher.size < k.laufzahl(b)) { "Keine weiteren Läufe verfügbar." }
            plan + (b.id to (bisher + a.geben))
        }
        else -> error("Kein Verarbeitungsauftrag")
    }
    reich(reich.copy(manuell=neu))
}

/** Freie Plätze im erreichbaren Lagernetz unmittelbar vor dem ersten blockierten Lauf.
 * Der Bedarf berücksichtigt den Platz, den verbrauchte Zutaten freigeben. */
data class Lagerengpass(val frei: Int, val bedarf: Int, val lager: List<Int>)

internal class Zugabrechnung {
    val goldraten = mutableMapOf<Int,Int>()
    val warenraten = mutableMapOf<Int,Map<Rohstoff,Int>>()
    val lagerengpaesse = mutableMapOf<Int,Lagerengpass>()
    val eigenversorgung = mutableSetOf<Int>()
    val versorgung = mutableMapOf<Int,Boolean>()
    val diesel = mutableMapOf<Int,Int>()
    val rezepte = mutableMapOf<Int,MutableList<ProduktionsRezept>>()
    fun lauf(b: Bau, rezept: ProduktionsRezept) {
        rezepte.getOrPut(b.id) { mutableListOf() }.add(rezept)
    }
}

val Auftrag.istBauplan get() = when (vorgang) {
    BAU, AUSBAU, UMZUG, RENOVIEREN, REPARIEREN, BESTAETIGEN, ABRISS, SCHIENEN, VERBINDEN, ANSCHLUSS,
    KUTSCHENFAHRT_BEENDEN, SEGELFAHRT_BEENDEN, FUHRPARK, EINHEIT -> true
    else -> false
}

internal fun Buchung.vorrat(): Map<Rohstoff,Int> {
    val orte = eigene
    return Rohstoff.entries.associateWith { w ->
        orte.sumOf { it.bestand(w) } + if (w == Rohstoff.GOLD) reich.ueberhang else 0
    }.filterValues { it>0 }
}

data class Versorgungsluecke(
    val standorte: Set<Int>, val ware: Rohstoff, val kosten: Int, val ertrag: Int,
    val lager: Int, val runden: Int,
)

/** Auch unmittelbar verbrauchte Erträge decken die Fixkosten des Lagernetzes. */
internal fun Buchung.engpaesse(protokoll: Zugabrechnung): List<Versorgungsluecke> = buildList {
    val betriebe = eigene
    val besucht = mutableSetOf<Int>()
    for (ort in betriebe.filter { it.ecke!=null && (it.modern || standard!=Standard.FIAT) }) {
        if (ort.id in besucht) continue
        val netz = k.netz(ort)
        besucht.addAll(netz)
        val standorte = betriebe.filter { it.id in netz && it.ecke!=null && (it.modern || standard!=Standard.FIAT) }
        val speicher = lager(s,ort.id)
        val angeschlossen = betriebe.filter { it.feld!=null && k.zugang(it)?.id in netz }
        val bedarf = standorte.associate { it.id to fixkosten(it) }
        for (w in bedarf.values.flatMap { it.keys }.distinct()) {
            val verbraucher = bedarf.filterValues { w in it }
            val kosten = verbraucher.values.sumOf { it.getValue(w) }
            val ertrag = angeschlossen.sumOf { b ->
                protokoll.rezepte[b.id].orEmpty().sumOf { it.ertrag.getOrDefault(w,0) - it.verbrauch.getOrDefault(w,0) }
            }
            val lager = speicher.sumOf { it.bestand(w) }
            if (ertrag>=kosten && verbraucher.keys.all { protokoll.versorgung[it]==true }) continue
            val runden = if (lager<kosten || ertrag>=kosten) 0 else 1 + (lager-kosten)/(kosten-ertrag)
            add(Versorgungsluecke(verbraucher.keys,w,kosten,ertrag,lager,runden))
        }
    }
}

data class Doppelverbindung(val von: Int, val nach: Int, val kutsche: Int, val segelboot: Int)

/** Reihenfolge und Fahrtrichtung sind für die Doppelbelegung unerheblich. */
private fun Kapitelstand.doppelverbindungen(s: SpielerId): List<Doppelverbindung> {
    if (fahrten.none { it.mittel==Fahrzeug.SEGELBOOT }) return emptyList()
    fun Fahrt.strecke() = minOf(von,nach) to maxOf(von,nach)
    val kutschen = nummerierteFahrten(s,Fahrzeug.KUTSCHE).entries.associate { (nr,f) -> f.strecke() to nr }
    if (kutschen.isEmpty()) return emptyList()
    return nummerierteFahrten(s,Fahrzeug.SEGELBOOT).mapNotNull { (nr,f) ->
        val paar = f.strecke()
        val kutsche = kutschen[paar] ?: return@mapNotNull null
        Doppelverbindung(paar.first,paar.second,kutsche,nr)
    }
}

data class KapitelZugplan(
    val versorgung: Map<Int,Boolean>,
    val diesel: Map<Int,Int>,
    val rezepte: Map<Int,List<ProduktionsRezept>>,
    val anfang: Map<Rohstoff,Int>,
    val bestand: Map<Rohstoff,Int>,
    val engpaesse: List<Versorgungsluecke>,
    val hinweis: String?,
    val lagerengpaesse: Map<Int,Lagerengpass> = emptyMap(),
    val doppelverbindungen: List<Doppelverbindung> = emptyList(),
    val grubengold: Map<Int,Int> = emptyMap(),
    val eigenversorgung: Set<Int> = emptySet(),
    val standortkosten: Map<Int,Standortkosten> = emptyMap(),
    val goldfoerderung: Long = 0,
    val goldraten: Map<Int,Int> = emptyMap(),
    val lagerNachPlan: List<Bau> = emptyList(),
    val ueberhangNachPlan: Int = 0,
    /** Erträge und fällige Lieferungen je Lagernetz, die das Zugende sperren. */
    val ueberschuesse: Map<Int,Map<Rohstoff,Int>> = emptyMap(),
    val goldreste: Map<Int,Int> = emptyMap(),
    val warenraten: Map<Int,Map<Rohstoff,Int>> = emptyMap(),
    val geldsaldo: Geld = Geld.NULL,
)

/** Gleiche Abrechnung wie beim Zugende, auf einer Kopie ohne Spieler- oder Kapitelwechsel. */
fun SpielZustand.kapitelZugplan(): KapitelZugplan {
    val probe = Buchung(this)
    val doppelt = probe.k.doppelverbindungen(probe.s)
    val anfang = probe.reich.zugbeginn ?: probe.vorrat()
    val startguthaben = probe.reich.geldZuZugbeginn ?: spieler.first { it.id==probe.s }.geldkonto
    val protokoll = Zugabrechnung()
    val hinweis = try {
        probe.abrechnen(protokoll)
        null
    } catch (e: IllegalArgumentException) {
        e.message ?: "Zugende derzeit nicht möglich."
    }
    return KapitelZugplan(protokoll.versorgung, protokoll.diesel, protokoll.rezepte, anfang, probe.vorrat(),
        if (hinweis==null) probe.engpaesse(protokoll) else emptyList(),hinweis,protokoll.lagerengpaesse,doppelt,
        probe.eigene.filter { it.typ==BauteilTyp.GOLDMINE }.associate { it.id to it.grubengold },
        protokoll.eigenversorgung,probe.standortkosten,probe.gold.foerderung-requireNotNull(kapitel).gold.foerderung,
        protokoll.goldraten,probe.eigene,probe.reich.ueberhang,probe.ueberschuesse,
        probe.eigene.mapNotNull { b -> probe.k.goldfeld(b)?.rest?.let { b.id to it } }.toMap(),
        protokoll.warenraten,probe.z.spieler.first { it.id==probe.s }.geldkonto-startguthaben)
}
