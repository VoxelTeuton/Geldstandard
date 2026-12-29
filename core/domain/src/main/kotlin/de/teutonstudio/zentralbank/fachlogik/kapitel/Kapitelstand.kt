package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.Serializable

@Serializable
enum class Standard(val titel: String) {
    ROHSTOFF("Rohstoffstandard"), GOLDSTANDARD("Goldstandard"), FIAT("Fiatstandard")
}

@Serializable
enum class Vorgang {
    PAUSE, BAU, AUSBAU, UMZUG, RENOVIEREN, ABRISS, SCHIENEN, VERBINDEN, ANSCHLUSS, FUHRPARK,
    ANGEBOT, ANNEHMEN, DIREKTTAUSCH, STORNO, STEGTAUSCH, IMPORT, EXPORT, EINLAGERN, AUSLAGERN,
    VERKAUFEN, EINLOESEN, SCHENKEN, FREIGEBEN, UMLAGERN, KREDIT, TILGEN, ANLEIHE, KRIEG, FRIEDEN, EINHEIT,
    MARSCH, EROBERN, PLUENDERN, BELAGERN, AUFGEBEN, ENDE, WEITER, WAEHLEN, BESTAETIGEN, VERWERFEN, VERARBEITEN, LAUF_ZURUECK, AUTO_AN, AUTO_AUS, ALLIANZANTWORT,
    SCHUTZBUENDNIS, BUENDNIS_ENDE, FRIEDENSANGEBOT, KRIEGSBEITRITT, VERTRAGSANTWORT,
    BAU_PAUSIEREN, BAU_FORTSETZEN, BAU_STREICHEN, KUTSCHENFAHRT_BEENDEN, SEGELFAHRT_BEENDEN, HANDEL_ABLEHNEN,
    ZERSTOEREN, REPARIEREN, BRAND_LEGEN, ALLE_REPARIEREN, PRAEGEN, SCHMELZEN, MARSCH_ENTFERNEN, KRIEG_ENTFERNEN,
    HANDELSBUENDNIS, HANDELSBUENDNIS_ENDE,
    PLAN_ENTFERNEN, PLAN_PAUSIEREN, PLAN_STREICHEN, PLAN_FORTSETZEN,
}

@Serializable
enum class Fahrzeug { KUTSCHE, SEGELBOOT, LKW, FRACHTER, RITTER, PANZER, BAHN, PYROMANE, KRIEGSSCHIFF }

@Serializable
data class Auftrag(
    val vorgang: Vorgang,
    val id: Int = 0,
    val ziel: Int = 0,
    val feld: KartenFeld? = null,
    val ecke: KartenEcke? = null,
    val via: List<KartenEcke> = emptyList(),
    val bau: BauteilTyp? = null,
    val fahrzeug: Fahrzeug? = null,
    val partner: SpielerId? = null,
    val geben: Rohstoff? = null,
    val nehmen: Rohstoff? = null,
    val menge: Int = 1,
    val gegenmenge: Int = 1,
    val betrag: Geld = Geld.NULL,
    val laufzeit: Int = 1,
    val zinsBp: Int = 0,
    val bestaetigt: Boolean = false,
    val antwortAuf: Int? = null,
    val unterschrift: String = "",
    val gegenzeichnung: String = "",
    val gegen: SpielerId? = null,
    val schienenpfad: Schienenpfad? = null,
    val fahrzeugNr: Int? = null,
    // Ein leerer Trupp in einem alten Marschereignis behält die frühere Einzelkampfregel.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val ritter: List<Int> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val goldauflage: Goldauflage? = null,
    // Ein Schiff kann an beiden Enden seiner belegten Seekante weiterfahren.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val seestart: KartenEcke? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val planbeleg: Planbeleg? = null,
)

val grundwaren = listOf(STAMM, BRETTER, LEHM, ZIEGEL, GETREIDE, MEHL, NAHRUNG, FLEISCH, FISCH, WOLLE, KOHLE, EISEN)
val gruendung = listOf(FOERSTER, SCHREINER, LEHMINE, ZIEGELBRENNER, ACKERBAU, BRAUEREI)
val spaeteBetriebe = setOf(BOHRTURM, RAFFINERIE, STAHLFABRIK, SYNTHETIK_KOHLEWERK, SYNTHETIK_RAFFINERIE)

/** Gebäude und Truppen erhalten ihre Nummer aus demselben Zähler. */
sealed interface Fahrtziel {
    val id: Int
    val besitzer: SpielerId
    val ecke: KartenEcke?
    val feld: KartenFeld? get() = null
    val name: String
    val zerstoert: Boolean get() = false
}

@Serializable
data class Bau(
    override val id: Int, override val besitzer: SpielerId, val typ: BauteilTyp,
    override val ecke: KartenEcke? = null, override val feld: KartenFeld? = null,
    val modern: Boolean = false, val schiene: Boolean = false,
    val umzug: Int = -1, val einlagen: Map<SpielerId, Int> = emptyMap(),
    val erobert: Long? = null, val versorgt: Boolean = true,
    val pausiert: Boolean = false,
    val lager: Map<Rohstoff, Int> = emptyMap(),
    val imBau: Boolean = false,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    override val zerstoert: Boolean = false,
    // Physisch gefördert, aber noch in keinem Lager und damit nicht verfügbar.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val grubengold: Int = 0,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val goldIntegriert: Boolean = false,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val abgebrannt: Boolean = false,
    // Die Ruine braucht auch bei späterem Wiederaufbau die Bauzeit des jeweiligen Neubaus.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val forstunfallRunde: Int? = null,
    // Ein Standort und ein Warenbestand, auch bei mehreren Hütten oder Etagen.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val lagerstufe: Int = 1,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val werksausfall: Boolean = false,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val wareneingang: List<Handelslieferung> = emptyList(),
    // Teil des Lagers, der bis zur Abrechnung dieses Zugs noch Platz freigeben kann.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val frischGeliefert: Map<Rohstoff,Int> = emptyMap(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val kipper: Boolean = false,
    // Bleibt auch nach dem Kürzen des Ereignisbuchs bis zum Wiederaufbau sichtbar.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val krater: Boolean = false,
) : Fahrtziel {
    init { require(lagerstufe in 1..3 && (typ==LAGER || lagerstufe==1)) }
    val hafen get() = typ == HAFEN || typ == GROSSHAFEN
    val gross get() = typ == GROSSBAHNHOF || typ == GROSSHAFEN
    val radius get() = if (typ == HAUPTBAHNHOF) 4 else if (gross) 3 else 2
    val platz get() = when {
        typ == HAUPTBAHNHOF -> 100
        typ == LAGER -> if (modern) 80 + (lagerstufe-1)*40 else lagerstufe*20
        ecke == null -> 0
        modern -> if (gross) 80 else 60
        gross -> 40
        else -> 20
    }
    // Ältere Spielstände kennzeichnen bereits umgebaute Münzwechsler als modern.
    val primitiveBank get() = typ==GESCHAEFTSBANK && (!modern || kipper)
    override val name get() = typ.standortname(modern && !primitiveBank)
}

fun BauteilTyp.standortname(modern: Boolean) = if (modern) bezeichnung() else when (this) {
    GESCHAEFTSBANK -> "Kipper & Wigger"
    BAHNHOF -> "Marktplatz"
    GROSSBAHNHOF -> "Großmarktplatz"
    HAFEN -> "Steg"
    LAGER -> "Lagerhütte"
    VIEHHOF -> "Viehhof"
    ANGLER -> "Fischer"
    LEHMINE -> "Lehmgrube"
    KOHLEMINE -> "Kohlegrube"
    EISENMINE -> "Eisengrube"
    GOLDMINE -> "Goldgrube"
    else -> bezeichnung()
}

fun BauteilTyp.bezeichnung() = when(this) {
    FOERSTER -> "Förster"
    GROSSBAHNHOF -> "Großbahnhof"
    GROSSHAFEN -> "Großhafen"
    LEHMINE -> "Lehmmine"
    GESCHAEFTSBANK -> "Geschäftsbank"
    LAGER -> "Lagerhalle"
    VIEHHOF -> "Viehzucht"
    ANGLER -> "Fischzucht"
    SYNTHETIK_KOHLEWERK -> "Synthetik-Kohlewerk"
    SYNTHETIK_RAFFINERIE -> "Synthetik-Raffinerie"
    WINDMUEHLE -> "Windmühle"
    BAECKER -> "Bäcker"
    STAHLFABRIK -> "Stahlwerk"
    ZIEGELBRENNER -> "Ziegelwerk"
    else -> name.lowercase().replaceFirstChar { it.uppercase() }
}

@Serializable
data class Fahrt(
    val von: Int, val nach: Int, val mittel: Fahrzeug, val weg: List<KartenKante> = emptyList(),
    val fahrzeugNr: Int? = null,
)

/** Die Ecke ist der Standort. Die letzte Kante dient nur zum Ausweichen im Bild. */
@Serializable
data class Truppe(override val id: Int, override val besitzer: SpielerId, val mittel: Fahrzeug, override val ecke: KartenEcke,
                  val belagert: Int? = null, val rest: Int = 0, val gepluendert: Int = -1,
                  val kante: KartenKante? = null,
                  @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
                  @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
                  val brandweg: Brandweg? = null) : Fahrtziel {
    override val name get() = mittel.truppenname
}

@Serializable
data class Allianzaufruf(val angreifer: SpielerId, val opfer: SpielerId)

// Alle internationalen Kriege mit demselben Angreifer a bilden eine Allianz der Spieler b.
@Serializable
data class Krieg(val a: SpielerId, val b: SpielerId, val international: Boolean = false) {
    fun beteiligt(s: SpielerId) = s == a || s == b
}
@Serializable
data class Gebot(val id: Int, val von: SpielerId, val bis: Int, val angebot: Auftrag)

@Serializable
data class Handelsantwort(val angebot: Int, val von: SpielerId, val an: SpielerId, val angenommen: Boolean)
@Serializable
data class Schuld(val id: Int, val von: SpielerId, val an: SpielerId?, val faellig: Int,
                  val betrag: Geld, val inGold: Boolean, val zinsBp: Int, val bank: Int? = null, val platz: Int = 0,
    // Ohne Zinstermin gelten die einmaligen Vertragszinsen (auch für alte Bankanleihen).
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val naechsterZins: Int? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val inVerzug: Boolean = false,
    // Nur ausgegebene Anleihen tragen Ausgabedaten. Private Kredite bleiben getrennt.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val ausgabe: AnleiheAusgabe? = null,
)

@Serializable
data class Reich(
    val frei: Map<Fahrzeug, Int> = mapOf(Fahrzeug.KUTSCHE to 3),
    val offen: Set<Int> = emptySet(),
    val wahl: Int? = null, val brauchtGross: Boolean = false,
    val hinweis: Boolean = false,
    val goldAngeboten: Boolean = false,
    val ueberhang: Int = 0,
    val stillgelegt: List<Fahrt> = emptyList(),
    // Kein Eintrag bedeutet Automatik. Eine leere Auswahl setzt für diesen Zug aus.
    val manuell: Map<Int, List<Rohstoff?>> = emptyMap(),
    val zugbuch: List<Auftrag> = emptyList(),
    val zugbeginn: Map<Rohstoff,Int>? = null,
    val bauaufwand: Map<Rohstoff,Int> = emptyMap(),
    val vorgemerkt: List<Ertragsbindung> = emptyList(),
    val aufrufe: List<Allianzaufruf> = emptyList(),
    val verdraengt: List<SpielerId> = emptyList(),
    val pausierteBauten: List<Auftrag> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val letzterSchaden: Schadensbericht? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val ertraege: List<Map<Rohstoff,Int>> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val kreditbasis: Kreditbasis? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val zahlungsausfaelle: Int = 0,
    // Letzte Tat je Verursacher. Ein späteres Naturereignis überschreibt sie nicht.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val brandstiftungen: Map<SpielerId,Int> = emptyMap(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val kriegsmeldungen: List<Kriegsmeldung> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val brandorte: Map<SpielerId,Brandort> = emptyMap(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val goldmeldungen: List<Goldmeldung> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val friedensversuche: Map<SpielerId,Int> = emptyMap(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val kriegsbericht: List<Kriegsereignis> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val naturmeldung: Naturmeldung? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val vorfaelle: List<Vorfall> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val expansion: Expansion = Expansion(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val konflikte: List<Konflikteintrag> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val geldZuZugbeginn: Geld? = null,
    // Positionen in pausierteBauten, in der ursprünglichen Buchungsreihenfolge.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val pausengruppen: List<List<Int>> = emptyList(),
)

@Serializable
data class Kapitelstand(
    val standard: Standard = Standard.ROHSTOFF,
    val reiche: Map<SpielerId, Reich> = emptyMap(),
    val bauten: List<Bau> = emptyList(),
    val fahrten: List<Fahrt> = emptyList(),
    val erinnerungen: List<Fahrt> = emptyList(),
    val truppen: List<Truppe> = emptyList(),
    val kriege: List<Krieg> = emptyList(),
    val angebote: List<Gebot> = emptyList(),
    val schulden: List<Schuld> = emptyList(),
    val nummer: Int = 1,
    val handel: Tauschbuch = Tauschbuch(),
    val gold: Goldbilanz = Goldbilanz(),
    val stegAuftraege: Map<Int,Int> = emptyMap(),
    val importe: Map<Rohstoff,Long> = emptyMap(),
    val exporte: Map<Rohstoff,Long> = emptyMap(),
    val wechsel: List<Wechsel> = emptyList(),
    val meldungen: List<String> = emptyList(),
    val schutzbuendnisse: Set<SpielerPaar> = emptySet(),
    val vertraege: List<Vertragsangebot> = emptyList(),
    val bauverlauf: Bauverlauf? = null,
    val offeneGleise: List<Schienenpfad> = emptyList(),
    val handelsantworten: List<Handelsantwort> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val lieferungen: List<Friedenslieferung> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val goldverlauf: Goldverlauf = Goldverlauf(),
    /** Ohne Feldliste behalten alte Partien ihre bisherige Förderung. */
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val goldfelder: List<Goldfeld>? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val fairnessModus: Boolean = false,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val muenzamt: Muenzamt? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val handelsarchiv: List<KapitelHandelsbeleg> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val getilgteAnleihen: List<Schuld> = emptyList(),
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val handelsbuendnisse: Set<SpielerPaar> = emptySet(),
) {
    val handelsbruecken by lazy { berechneHandelsbruecken() }
    val erschoepfteGoldfelder by lazy {
        goldfelder.orEmpty().asSequence().filter { it.erschlossen && it.erschoepft }.map { it.feld }.toSet()
    }
    fun von(s: SpielerId) = bauten.filter { it.besitzer == s }
    fun hauptstadt(s: SpielerId) = bauten.firstOrNull { it.besitzer == s && it.typ == HAUPTBAHNHOF }
    fun bau(id: Int) = bauten.first { it.id == id }
    fun spielergold() = reiche.values.sumOf { it.ueberhang.toLong() } + bauten.sumOf {
        it.bestand(GOLD).toLong() + it.grubengold + it.einlagen.values.sumOf(Int::toLong)
    }
}

@Serializable
data class Wechsel(val abRunde: Int, val standard: Standard, val bankgold: Long, val spielergold: Long,
                   val preis: Geld, val importkosten: Geld = Geld.NULL, val banken: Int = 0, val hafenpunkte: Int = 0,
                   val inflationsmittel: Bruch? = null, val prognose: Long = 0,
                   val bankgutschriften: Map<SpielerId,Long> = emptyMap(),
                   val startpreise: Map<Rohstoff,Geld> = emptyMap())


fun Kapitelstand.betriebFreigegeben(typ: BauteilTyp): Boolean = when (typ) {
    GESCHAEFTSBANK, in spaeteBetriebe -> standard != Standard.ROHSTOFF
    KOHLEMINE, EISENMINE -> gold.entdeckt
    else -> true
}

private fun Kapitelstand.sichtbareVorkommen(alle: List<RohstoffVorkommen>) = alle.filter {
    when (it.art) {
        VorkommensArt.ROHOEL -> betriebFreigegeben(BOHRTURM)
        VorkommensArt.WASSEROEL -> false // Im Kapitelspiel gibt es keine Bohrinseln.
        VorkommensArt.KOHLE -> betriebFreigegeben(KOHLEMINE)
        VorkommensArt.EISENERZ -> betriebFreigegeben(EISENMINE)
        VorkommensArt.GOLD -> !goldErschoepft(it.position)
        VorkommensArt.LEHM -> true
    }
}

fun KartenVorlage.kapitelvorschau() = copy(vorkommen = Kapitelstand().sichtbareVorkommen(vorkommen))

/** Eine Projektion pro Spieler, keine verborgenen Lagerstätten oder fremden Entwürfe im WLAN. */
fun SpielZustand.kapitelsicht(id: SpielerId): SpielZustand {
    val k = requireNotNull(kapitel)
    val welt = requireNotNull(karte)
    val sichtbar = k.sichtbareVorkommen(welt.vorkommen)
    // Altstände ohne Basis brauchen den bewerteten Betrag vor dem Ausblenden fremder Verträge.
    val basis=if (k.standard==Standard.FIAT && k.reiche[id]?.kreditbasis==null &&
        id in k.reiche && k.schulden.any { it.an==id }) kreditbasis(id) else null
    return copy(
        spieler = spieler.map { it.copy(passwortHash="") },
        karte = if (sichtbar.size == welt.vorkommen.size) welt else welt.copy(vorkommen = sichtbar),
        kapitel = k.copy(
            goldfelder = k.goldfelder?.filter { it.erschlossen },
            muenzamt = k.muenzamt?.let { amt -> amt.copy(beutel=amt.beutel.filterKeys { it==id },sicht=id) },
            bauverlauf = k.bauverlauf?.takeIf { id==aktiverSpieler }?.let { verlauf ->
                verlauf.copy(anfang=requireNotNull(copy(kapitel=verlauf.anfang).kapitelsicht(id).kapitel))
            },
            truppen=k.truppen.map { if(it.besitzer==id || it.brandweg==null) it else it.copy(brandweg=null) },
            reiche=k.reiche.mapValues { (spieler,r) -> if (spieler==id) {
                if (basis==null) r else r.copy(kreditbasis=basis)
            } else r.copy(kreditbasis=null,zahlungsausfaelle=0,pausierteBauten=emptyList(),pausengruppen=emptyList(),wahl=null,aufrufe=emptyList(),verdraengt=emptyList(),manuell=emptyMap(),zugbuch=emptyList(),zugbeginn=null,geldZuZugbeginn=null,bauaufwand=emptyMap(),vorgemerkt=emptyList(),kriegsmeldungen=emptyList(),friedensversuche=emptyMap(),brandorte=emptyMap(),goldmeldungen=emptyList(),kriegsbericht=emptyList(),naturmeldung=null,vorfaelle=emptyList(),konflikte=emptyList(),expansion=Expansion()) },
            wechsel=k.wechsel.map { it.copy(bankgutschriften=it.bankgutschriften.filterKeys { inhaber -> inhaber==id }) },
            vertraege=k.vertraege.filter { it.von==id || it.an==id },
            lieferungen=k.lieferungen.filter { it.auflage.zahler==id || it.empfaenger==id },
            handelsantworten=k.handelsantworten.filter { it.von==id || it.an==id },
            handelsarchiv=k.handelsarchiv.filter { it.spieler==id || it.partner==id },
            getilgteAnleihen=k.getilgteAnleihen.filter { it.von==id || it.an==id },
            angebote=k.angebote.filter { it.von==id || it.angebot.partner==null || it.angebot.partner==id },
            schulden=k.schulden.filter { it.von==id || it.an==id })
    )
}
