package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorfallart.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.Serializable

@Serializable
enum class Vorfallart(val titel: String, val ausfall: Boolean = false) {
    WALDBRAND("Waldbrand"), FLUTWELLE("Flutwelle"), FORSTUNFALL("Forstunfall"),
    WERKSUNFALL("Werksunfall",true), MINENUNGLUECK("Minenunglück",true),
    ERDBEBEN("Erdbeben"), SABOTAGE("Brandstiftung"), ASTEROIDENEINSCHLAG("Asteroideneinschlag")
}

/** Ein Eintrag je Vorfall, auch wenn mehrere Gebäude betroffen sind. Das Kartenbild überlebt Abriss, Reparatur und Besitzerwechsel. */
@Serializable
data class Vorfall(val runde: Int, val art: Vorfallart, val betriebe: List<Bau>, val verursacher: String? = null,
                   val umgebung: List<Bau> = emptyList())

/** Dreiecke mit einer gemeinsamen Ecke, am Kartenrand auf das Spielfeld begrenzt. */
fun Spielkarte.ereignisfelder(ziele: List<Bau>): Set<KartenFeld> {
    val ecken=ziele.flatMap { it.feld?.ecken() ?: listOfNotNull(it.ecke) }.toSet()
    return ecken.flatMap { angrenzendeFelder(it) }.filterTo(linkedSetOf(),::enthaeltFeld)
}

fun Spielkarte.ereignisumgebung(ziele: List<Bau>, bauten: List<Bau>, mitBrandruinen: Boolean=true): List<Bau> {
    val felder=ereignisfelder(ziele)
    val ecken=felder.flatMapTo(hashSetOf()) { it.ecken() }
    return bauten.filter { b ->
        (b.feld in felder || b.ecke in ecken) && ziele.none { it.id==b.id }
    }.map { it.kartenbild().copy(lagerstufe=it.lagerstufe,zerstoert=it.zerstoert,
        abgebrannt=mitBrandruinen && it.abgebrannt,krater=it.krater) }
}

private fun Bau.industrieziel(welt: Spielkarte) = modern && feld in welt.landNachPosition && !imBau && !zerstoert && !werksausfall &&
    !pausiert && typ.produktionsArt!=ProduktionsArt.KEINE

internal fun schadensrisiko(einheiten: Long) = einheiten.coerceIn(0,15).toInt()*2

internal fun Buchung.zugrisiko(prozent: Int) = if (doppeltesRisiko) prozent else prozent/2

fun Reich.schadenszahl(runde: Int) = letzterSchaden?.takeIf { it.runde==runde }?.anzahlInRunde ?: 0

/** Marktplatz und Steg sind die frühen Bauformen von Bahnhof und Hafen. */
fun Kapitelstand.freieEreignisse(id: SpielerId, runde: Int, ereignisseJeStandort: Boolean = true): Int {
    val reich = reiche[id] ?: return 0
    val grenze = if (ereignisseJeStandort) bauten.count {
        it.besitzer==id && it.ecke!=null && !it.imBau && !it.zerstoert
    } else 1
    return (grenze-reich.schadenszahl(runde)).coerceAtLeast(0)
}

fun Kapitelstand.industrierisiko(welt: Spielkarte, id: SpielerId, runde: Int,
                                  ereignisseJeStandort: Boolean = true): Int {
    if (standard==Standard.ROHSTOFF || runde<1 || freieEreignisse(id,runde,ereignisseJeStandort)==0) return 0
    val basis = schadensrisiko(von(id).count { it.industrieziel(welt) }.toLong())
    return if (basis == 0) 0 else basis + expansionsrisiko(id)
}

internal fun Buchung.industrieereignis() {
    // Die letzte Störung ist in dieser Abrechnung wirksam und kann sich nicht direkt wiederholen.
    val risiko=zugrisiko(k.industrierisiko(welt,s,runde,ereignisseJeStandort))
    val ausfaelle=eigene.filter { it.werksausfall }
    if (risiko>0) {
        val zufall=wurf(s)
        val grundrisiko=risiko-zugrisiko(k.expansionsrisiko(s))
        repeat(k.freieEreignisse(s,runde,ereignisseJeStandort)) {
            val probe=zufall.nextInt(100)
            if (probe>=risiko) return@repeat
            val kandidaten=eigene.filter { it.industrieziel(welt) }.sortedBy { it.id }
            if (kandidaten.isNotEmpty()) industrieschaden(kandidaten,zufall,probe>=grundrisiko)
        }
    }
    for (b in ausfaelle) aendere(b.copy(werksausfall=false))
}

private fun Buchung.industrieschaden(kandidaten: List<Bau>, zufall: java.util.Random, expansion: Boolean) {
    val ziel=kandidaten[zufall.nextInt(kandidaten.size)]
    // Nur der zusätzliche Bereich des gleichen Wurfs löst immer eine Naturkatastrophe aus.
    // Im Grundrisiko bleiben Zufallsfolge und Ausfallwahrscheinlichkeit unverändert.
    val natur=expansion || zufall.nextInt(5)==0
    if (natur && gemeinsameNaturgefahren) {
        naturschaden(kandidaten,zufall)
        return
    }
    val art=when {
        natur -> ERDBEBEN
        ziel.typ in listOf(LEHMINE,KOHLEMINE,EISENMINE,GOLDMINE) -> MINENUNGLUECK
        else -> WERKSUNFALL
    }
    schaden(listOf(ziel),art,art.titel)
}

internal fun Buchung.schaden(ziele: List<Bau>, art: Vorfallart, ursache: String, verursacher: String?=null) {
    val id=ziele.first().besitzer
    val name=z.spieler.first { it.id==id }.name
    val folge=if (art.ausfall) " · Ausfall im nächsten Zug" else " zerstört"
    val text="$ursache bei $name · " + ziele.joinToString(" und ") { "${it.name} № ${it.id}" } + folge
    if (art.ausfall) {
        aendere(ziele.single().copy(werksausfall=true))
        meldung(text)
    } else zerstoere(ziele,text,art)
    val r=k.reiche.getValue(id)
    val buch=if (!ereignisbuch) r.vorfaelle else {
        val bilder=ziele.map { it.kartenbild().copy(lagerstufe=it.lagerstufe) }
        (r.vorfaelle+Vorfall(runde,art,bilder,verursacher,welt.ereignisumgebung(ziele,k.bauten,konfliktbuch))).takeLast(50)
    }
    reich(r.copy(letzterSchaden=Schadensbericht(runde,text,ziele.map { it.id },r.schadenszahl(runde)+1),vorfaelle=buch),id)
}
