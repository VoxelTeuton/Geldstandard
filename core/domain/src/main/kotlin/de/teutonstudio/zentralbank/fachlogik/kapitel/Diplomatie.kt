package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

@Serializable
enum class Kriegsanlass { ERKLAERUNG, BRAND, BEISTAND, BEITRITT, ALLIANZ, GRENZE }

/** Nur die für die Miniatur nötigen Daten, ohne Lager, Einlagen oder Produktionsplan. */
fun Bau.kartenbild() = Bau(id,besitzer,typ,ecke,feld,modern)

@Serializable
data class Brandweg(val start: Bau, val pfad: List<KartenEcke>)

@Serializable
data class Brandort(val weg: Brandweg?, val markt: Bau?, val ziel: Bau, val schaden: List<Int>)

@Serializable
data class Grenzkonflikt(val links: Bau, val rechts: Bau, val umstritten: List<KartenFeld>)

internal fun Kapitelstand.naechsterOrt(wer: SpielerId, ecke: KartenEcke) =
    von(wer).filter { it.ecke!=null }.minByOrNull { ecke.gitterAbstand(requireNotNull(it.ecke)) }

/** Eine Berührung an einer Kante allein beansprucht noch kein gemeinsames Land. */
private fun SpielZustand.grenzkonflikt(von: SpielerId, an: SpielerId): Grenzkonflikt? {
    val k=requireNotNull(kapitel)
    val land=karte?.landNachPosition ?: return null
    fun maerkte(id: SpielerId) = k.von(id).filter { it.ecke!=null && !it.modern && !it.hafen }.sortedBy { it.id }
    val gegner=maerkte(an)
    var konflikt: Grenzkonflikt?=null
    for (a in maerkte(von)) for (b in gegner) {
        val links=requireNotNull(a.ecke)
        val rechts=requireNotNull(b.ecke)
        if (links.gitterAbstand(rechts)>=a.radius+b.radius) continue
        val gemeinsam=KartenHexagon(links,a.radius).felder().filter { it in land && rechts.ring(it)<=b.radius }
        if (gemeinsam.size>(konflikt?.umstritten?.size ?: 0))
            konflikt=Grenzkonflikt(a.kartenbild(),b.kartenbild(),gemeinsam)
    }
    return konflikt
}

@Serializable
data class Kriegsmeldung(val von: SpielerId, val an: SpielerId, val anlass: Kriegsanlass,
                        val partner: SpielerId? = null, val schaden: List<Int> = emptyList(),
                        val brand: Brandort? = null, val grenze: Grenzkonflikt? = null)

/** Die Reaktion auf einen Brand gehört zum ersten eigenen Zug nach der Tat. */
private fun SpielZustand.brandreaktion(von: SpielerId, an: SpielerId): Kriegsmeldung? {
    val reich=requireNotNull(kapitel).reiche.getValue(von)
    val runde=reich.brandstiftungen[an] ?: return null
    val vorher=spieler.indexOfFirst { it.id==von } < spieler.indexOfFirst { it.id==an }
    if (runde!=rundenzähler-(if (vorher) 1 else 0)) return null
    val brand=reich.brandorte[an]
    return Kriegsmeldung(von,an,Kriegsanlass.BRAND,brand=brand,
        schaden=brand?.schaden ?: reich.letzterSchaden?.takeIf { it.runde==runde }?.gebaeude.orEmpty())
}

fun SpielZustand.kriegserklaerung(von: SpielerId, an: SpielerId): Kriegsmeldung {
    brandreaktion(von,an)?.let { return it }
    val grenze=grenzkonflikt(von,an)
    return if (grenze!=null) Kriegsmeldung(von,an,Kriegsanlass.GRENZE,grenze=grenze)
        else Kriegsmeldung(von,an,Kriegsanlass.ERKLAERUNG)
}

fun SpielZustand.brandreaktionen(ich: SpielerId, auchImKrieg: Boolean=false): List<Kriegsmeldung> {
    val k=requireNotNull(kapitel)
    return k.reiche.getValue(ich).brandstiftungen.keys.filter {
        it in k.reiche && it !in ausgeschiedeneSpieler && (auchImKrieg || !k.feinde(ich,it)) && !k.verbuendet(ich,it)
    }.mapNotNull { brandreaktion(ich,it) }
}

internal fun Buchung.verkunden(m: Kriegsmeldung) {
    val ziel=k.reiche.getValue(m.an)
    reich(ziel.copy(kriegsmeldungen=ziel.kriegsmeldungen+m),m.an)
    berichte(Kriegsereignis.Erklaerung(runde,m.von,m.anlass,m.partner),listOf(m.an))
}

@Serializable
data class Vertragsangebot(
    val id: Int, val von: SpielerId, val an: SpielerId, val art: Vorgang, val gegen: SpielerId? = null,
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val goldauflage: Goldauflage? = null,
) {
    fun antwort(ja: Boolean) = Auftrag(VERTRAGSANTWORT, id, partner = von, gegen = gegen, bestaetigt = ja,
        goldauflage=goldauflage)
}

fun Kapitelstand.gegner(wer: SpielerId): Set<SpielerId> = kriege.mapNotNullTo(linkedSetOf()) {
    when (wer) {
        it.a -> it.b
        it.b -> it.a
        else -> null
    }
}

fun Kapitelstand.beistand(x: SpielerId, y: SpielerId) =
    x != y && SpielerPaar.aus(x, y) in schutzbuendnisse

/** Eine Einladung gilt nur für den bezeichneten Gegner und nur solange der Krieg läuft. */
private fun Kapitelstand.zulaessig(von: SpielerId, an: SpielerId, art: Vorgang, gegen: SpielerId?): Boolean {
    if (von == an || von !in reiche || an !in reiche) return false
    return when (art) {
        FRIEDENSANGEBOT -> gegen == null && feinde(von, an) && !allianzkrieg(von, an)
        SCHUTZBUENDNIS -> gegen == null && gegner(von).isEmpty() && !verbuendet(von, an)
        HANDELSBUENDNIS -> gegen == null && gegner(von).isEmpty() && !handelspartner(von, an)
        KRIEGSBEITRITT -> gegen != null && feinde(von, gegen) && !allianzkrieg(von, gegen) && !feinde(von, an) &&
            an != gegen && !feinde(an, gegen) && !verbuendet(an, gegen)
        else -> false
    }
}

fun Kapitelstand.vertragsoptionen(von: SpielerId, an: SpielerId): List<Auftrag> = buildList {
    fun anbieten(art: Vorgang, gegen: SpielerId? = null) {
        if (!zulaessig(von, an, art, gegen)) return
        if (vertraege.any { it.art == art && it.gegen == gegen &&
                (it.von == von && it.an == an || it.von == an && it.an == von) }) return
        add(Auftrag(art, partner = an, gegen = gegen))
    }
    anbieten(FRIEDENSANGEBOT)
    anbieten(SCHUTZBUENDNIS)
    anbieten(HANDELSBUENDNIS)
    for (gegner in gegner(von)) anbieten(KRIEGSBEITRITT, gegner)
}

internal fun Kapitelstand.ohneUeberholteAngebote() = if (vertraege.isEmpty()) this else
    copy(vertraege = vertraege.filter { zulaessig(it.von, it.an, it.art, it.gegen) })

internal fun Buchung.diplomatie(a: Auftrag) {
    val p = requireNotNull(a.partner)
    require(p != s && p in k.reiche)
    when (a.vorgang) {
        HANDELSBUENDNIS_ENDE -> {
            require(k.handelspartner(s,p)) { "Ihr habt kein Handelsbündnis." }
            beendeHandelsbuendnisse(setOf(SpielerPaar.aus(s,p)))
        }
        BUENDNIS_ENDE -> {
            require(k.beistand(s, p))
            k = k.copy(schutzbuendnisse = k.schutzbuendnisse - SpielerPaar.aus(s, p))
        }
        VERTRAGSANTWORT -> {
            val v = requireNotNull(k.vertraege.singleOrNull { it.id == a.id && it.an == s }) {
                "Dieses Angebot ist nicht mehr offen."
            }
            require(a == v.antwort(a.bestaetigt) && k.zulaessig(p, s, v.art, v.gegen))
            k = k.copy(vertraege = k.vertraege - v)
            if (!a.bestaetigt) return
            when (v.art) {
                HANDELSBUENDNIS -> k = k.copy(handelsbuendnisse = k.handelsbuendnisse + SpielerPaar.aus(s,p))
                    .ohneUeberholteAngebote()
                SCHUTZBUENDNIS -> k = k.copy(schutzbuendnisse = k.schutzbuendnisse + SpielerPaar.aus(s, p))
                    .ohneUeberholteAngebote()
                FRIEDENSANGEBOT -> {
                    kriegeSetzen(k.kriege.filterNot { it.beteiligt(s) && it.beteiligt(p) })
                    berichte(Kriegsereignis.Diplomatie(runde,s,p,Kriegsverlauf.FRIEDEN),listOf(p))
                    v.goldauflage?.let { rate ->
                        require(standard!=Standard.FIAT)
                        val empfaenger = if (rate.zahler==s) p else s
                        k=k.copy(lieferungen=k.lieferungen+Friedenslieferung(v.id,rate,empfaenger))
                    }
                }
                KRIEGSBEITRITT -> {
                    val gegner = requireNotNull(v.gegen)
                    val krieg = k.kriege.first { it.beteiligt(p) && it.beteiligt(gegner) }
                    val beitritt = if (krieg.a == p) Krieg(s, gegner) else Krieg(gegner, s)
                    kriegeSetzen(k.kriege + beitritt)
                    verkunden(Kriegsmeldung(s,gegner,Kriegsanlass.BEITRITT,p))
                    berichte(Kriegsereignis.Diplomatie(runde,s,gegner,Kriegsverlauf.BEITRITT),listOf(p))
                }
                else -> error("Unbekanntes Vertragsangebot")
            }
        }
        else -> {
            require(a.copy(goldauflage=null) in k.vertragsoptionen(s, p)) { "Dieses Angebot ist nicht möglich oder bereits offen." }
            a.goldauflage?.let { rate ->
                require(a.vorgang==FRIEDENSANGEBOT && standard!=Standard.FIAT) { "Hier ist keine Lieferung möglich." }
                require(rate.zahler==s || rate.zahler==p) { "Nur ein Vertragspartner kann die Lieferung übernehmen." }
                require(rate.runden>0 && rate.kg>=0 && (rate.kg>0 || rate.waren.isNotEmpty())) {
                    "Wähle eine positive Rate und Laufzeit."
                }
                require(rate.waren.isEmpty() || standard==Standard.ROHSTOFF && rate.waren.all { (w,n) ->
                    w!=Rohstoff.GOLD && w in k.handelswaren && n>0
                }) { "Wähle verfügbare Waren des Rohstoffstandards und positive Mengen." }
            }
            val v = Vertragsangebot(nummer(), s, p, a.vorgang, a.gegen, a.goldauflage)
            k = k.copy(vertraege = k.vertraege + v)
            // Auch nach einer Forderung soll der Bot dem Gegner eine Verhandlungspause lassen.
            if (a.vorgang==FRIEDENSANGEBOT && a.goldauflage!=null &&
                (a.goldauflage.zahler==s || z.spieler.first { it.id==s }.steuerung==SpielerSteuerung.BOT))
                reich(reich.copy(friedensversuche=reich.friedensversuche+(p to runde)))
        }
    }
}

/** Nur direkte Partner des angegriffenen Reichs leisten Beistand, ohne Kettenreaktion. */
fun Kapitelstand.verteidiger(angreifer: SpielerId, ziel: SpielerId) = reiche.keys.filter {
    beistand(ziel, it) && !feinde(angreifer, it) && !verbuendet(angreifer, it)
}
