package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import java.util.Random
import kotlinx.serialization.Serializable

@Serializable
data class Schadensbericht(val runde: Int, val meldung: String, val gebaeude: List<Int>,
    // Unabhängig vom auf 50 Einträge gekürzten Ereignisbuch.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val anzahlInRunde: Int = 1,
)

@Serializable
enum class Naturgefahr(val vorfall: Vorfallart) {
    WALDBRAND(Vorfallart.WALDBRAND), FLUTWELLE(Vorfallart.FLUTWELLE), ERDBEBEN(Vorfallart.ERDBEBEN),
    ASTEROIDENEINSCHLAG(Vorfallart.ASTEROIDENEINSCHLAG)
}

/** Reihenfolge beim Brand: Ausgangsbetrieb, dann gegebenenfalls der Nachbar. */
@Serializable
data class Naturmeldung(val art: Naturgefahr, val betriebe: List<Bau>)

internal val Bau.gefaehrdet get() = feld!=null && !modern && !zerstoert && !imBau &&
    typ.produktionsArt!=ProduktionsArt.KEINE

fun Bau.brandziel(standard: Standard) = if (standard==Standard.ROHSTOFF) gefaehrdet
    else feld!=null && !zerstoert && !imBau

/** Die Vorschau und die Buchung verwenden dieselbe Auswahl vor dem ersten Schaden. */
fun Kapitelstand.brandziele(t: Truppe, ziel: Bau, runde: Int, ereignisseJeStandort: Boolean = true): List<Bau> {
    if (angriffssperre(t,ziel,runde,Vorgang.BRAND_LEGEN,ereignisseJeStandort)!=null) return emptyList()
    if (standard==Standard.ROHSTOFF) return listOf(ziel)
    return bauten.filter { t.amBau(it) && brandsperre(t.besitzer,it,runde,ereignisseJeStandort=ereignisseJeStandort)==null }.sortedBy { it.id }
}

/** Die Rücklage reicht für sechs Holzbauten. Erst darüber steigt das Risiko. */
fun baustoffrisiko(bestand: Map<Rohstoff,Int>): Int {
    val summe = listOf(STAMM,BRETTER,ZIEGEL).sumOf { bestand.getOrDefault(it,0).toLong() }
    return schadensrisiko(summe-18)
}

private fun Spielkarte.wald(b: Bau) = landNachPosition[b.feld]==GelaendeTyp.WALD
private fun Spielkarte.kuestenbetrieb(b: Bau) = requireNotNull(b.feld).kanten().any(::istKuestenkante)

fun Kapitelstand.naturgefahr(welt: Spielkarte, id: SpielerId, runde: Int, bestand: Map<Rohstoff,Int>,
                              ereignisseJeStandort: Boolean = true): Int {
    if (standard!=Standard.ROHSTOFF || runde<1 || freieEreignisse(id,runde,ereignisseJeStandort)==0) return 0
    val risiko = baustoffrisiko(bestand) + expansionsrisiko(id)
    if (risiko==0) return 0
    return if (bauten.any { it.besitzer==id && it.gefaehrdet && (welt.wald(it) || welt.kuestenbetrieb(it)) }) risiko else 0
}

// Derselbe Wurf bei Vorschau, Laden und im Netzwerk, unabhängig von der Anzahl
// der Aktionen. Zusätzliche Umlagerungen ermöglichen keinen neuen Versuch.
internal fun Buchung.wurf(id: SpielerId, brand: Int = 0): Random {
    val basis = 31L*welt.id.hashCode()+id.wert.hashCode()
    return Random((basis*1_000_003L + runde)*2_654_435_761L + brand)
}

/** Wohn- und Werkhäuser mit einem tragenden Holzgerüst in beiden Zeitaltern. */
val forstunfallTypen = listOf(
    BauteilTyp.FOERSTER, BauteilTyp.VIEHHOF, BauteilTyp.ANGLER, BauteilTyp.WINDMUEHLE,
    BauteilTyp.METZGER, BauteilTyp.BAECKER, BauteilTyp.BRAUEREI, BauteilTyp.SCHREINER,
)

internal fun Buchung.naturereignis() {
    val risiko = zugrisiko(k.naturgefahr(welt,s,runde,vorrat(),ereignisseJeStandort))
    if (risiko==0) return
    val zufall = wurf(s)
    repeat(k.freieEreignisse(s,runde,ereignisseJeStandort)) {
        if (zufall.nextInt(100)>=risiko) return@repeat
        val kandidaten = eigene.filter { it.gefaehrdet }.sortedBy { it.id }
        if (kandidaten.none { welt.wald(it) || welt.kuestenbetrieb(it) }) return
        naturschaden(kandidaten,zufall)
    }
}

/** Nach dem Risikowurf sind alle im Reich möglichen Naturereignisse gleich wahrscheinlich. */
internal fun Buchung.naturschaden(kandidaten: List<Bau>, zufall: Random) {
    val wald = kandidaten.filter(welt::wald)
    val kueste = kandidaten.filter(welt::kuestenbetrieb)
    val forst = if (forstunfaelle) wald.filter { it.typ==BauteilTyp.FOERSTER } else emptyList()
    // Jede mögliche Art bekommt ein Los. Alte Zugenden behalten Zahl und Reihenfolge ihrer Würfe.
    val anzahl = listOf(wald,kueste,forst).count { it.isNotEmpty() }
    val ueberall = if (!gemeinsameNaturgefahren) emptyList()
        else if (asteroideneinschlaege) listOf(Naturgefahr.ERDBEBEN,Naturgefahr.ASTEROIDENEINSCHLAG)
        else listOf(Naturgefahr.ERDBEBEN)
    val treffer = if (ueberall.isEmpty()) null else ueberall.getOrNull(zufall.nextInt(anzahl+ueberall.size))
    if (treffer==null && forst.isNotEmpty() && zufall.nextInt(anzahl)==0) {
        // Der Förster kann an jedem eigenen Holzhaus arbeiten. Keine zweite Schadensprobe.
        val haeuser = if (forstunfallAnHolzbauten) kandidaten.filter { it.typ in forstunfallTypen } else forst
        val betrieb = haeuser[zufall.nextInt(haeuser.size)]
        val text = if (betrieb.typ == BauteilTyp.FOERSTER) "Baum aufs Forsthaus gestürzt" else "Baum aufs Dach gestürzt"
        schaden(listOf(betrieb),Vorfallart.FORSTUNFALL,text)
        aendere(k.bau(betrieb.id).copy(forstunfallRunde=runde))
        return
    }
    val (art,ziele) = when {
        treffer!=null -> treffer to listOf(kandidaten[zufall.nextInt(kandidaten.size)])
        kueste.isEmpty() || wald.isNotEmpty() && zufall.nextBoolean() ->
            Naturgefahr.WALDBRAND to brandziele(wald[zufall.nextInt(wald.size)],zufall,kandidaten)
        else -> Naturgefahr.FLUTWELLE to listOf(kueste[zufall.nextInt(kueste.size)])
    }
    val ursache = if (art==Naturgefahr.FLUTWELLE) "Hohe Wellen" else art.vorfall.titel
    schaden(ziele,art.vorfall,ursache)
    // Eine spätere Brandstiftung kann den letzten Schadensbericht vor dem eigenen Zug ersetzen.
    reich(reich.copy(naturmeldung=Naturmeldung(art,ziele.map { it.kartenbild() })))
}

fun Kapitelstand.brandort(t: Truppe, ziel: Bau, schaden: List<Int>): Brandort {
    val standort=zugang(ziel) ?: naechsterOrt(ziel.besitzer,t.ecke)
    return Brandort(t.brandweg,standort?.kartenbild(),ziel.kartenbild(),schaden)
}

internal fun Buchung.brandLegen(t: Truppe, b: Bau) {
    val name = z.spieler.first { it.id==s }.name
    val ursache = "Brand durch einen Pyromanen von $name"
    val ziele = if (eckenbrand) k.brandziele(t,b,runde,ereignisseJeStandort) else listOf(b)
    for ((id,gruppe) in ziele.groupBy { it.besitzer }) {
        val ziel=gruppe.firstOrNull { it.id==b.id } ?: gruppe.first()
        val vorher=k
        val getroffen=if (eckenbrand) gruppe else brandziele(b,wurf(id,b.id),bewachung=true)
        schaden(getroffen,Vorfallart.SABOTAGE,ursache,name)
        if (brandstifterErfasst) {
            val opfer = k.reiche.getValue(id)
            val tat=vorher.brandort(t,ziel,requireNotNull(opfer.letzterSchaden).gebaeude)
            reich(opfer.copy(brandstiftungen=opfer.brandstiftungen+(s to runde),brandorte=opfer.brandorte+(s to tat)),id)
            angriffsbericht(s,t.mittel,Gebaeudeangriff.BRAND,tat.schaden.map(vorher::bau))
            konfliktFesthalten(Konfliktart.BRANDSTIFTUNG,Kriegsmeldung(id,s,Kriegsanlass.BRAND,
                schaden=tat.schaden,brand=tat))
        }
    }
    k=k.copy(truppen=k.truppen-t)
}

private fun Buchung.brandziele(b: Bau, zufall: Random, kandidaten: List<Bau> = k.von(b.besitzer).filter { it.gefaehrdet },
                              bewachung: Boolean=false): List<Bau> {
    val ziele = mutableListOf(b)
    if (zufall.nextBoolean()) {
        val kanten = requireNotNull(b.feld).kanten()
        val nachbarn = kandidaten.filter {
            it.id!=b.id && requireNotNull(it.feld).kanten().any(kanten::contains) &&
                (!bewachung || !k.bewacht(it))
        }.sortedBy { it.id }
        if (nachbarn.isNotEmpty()) ziele += nachbarn[zufall.nextInt(nachbarn.size)]
    }
    return ziele
}
