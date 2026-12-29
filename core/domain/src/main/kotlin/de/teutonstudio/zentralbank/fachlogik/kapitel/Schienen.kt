package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

/** Die vollständige Kantenfolge unterscheidet auch Pfade mit gleichen Endpunkten. */
@Serializable
data class Schienenpfad(val von: Int, val ziel: KartenEcke, val weg: List<KartenKante>)

data class Schienenplan(val auftrag: Auftrag, val weg: List<KartenKante>, val neu: Int)

fun Kapitelstand.schienenstart(ort: Bau) = standard != Standard.ROHSTOFF && ort.modern &&
    ort.ecke != null && hauptstadt(ort.besitzer) != null

fun Kapitelstand.schienenpfade(): List<Schienenpfad> = fahrten.filter { it.mittel==Fahrzeug.BAHN }.map {
    Schienenpfad(it.von,requireNotNull(bau(it.nach).ecke),it.weg)
} + offeneGleise

fun Kapitelstand.schienen(): Map<KartenKante,SpielerId> = buildMap {
    for (pfad in schienenpfade()) {
        val besitzer = bau(pfad.von).besitzer
        pfad.weg.forEach { putIfAbsent(it,besitzer) }
    }
}

fun Kapitelstand.entfallendeAbschnitte(pfad: Schienenpfad): Int {
    val uebrig = schienenpfade().filterNot { it==pfad }.flatMapTo(mutableSetOf()) { it.weg }
    return pfad.weg.toSet().count { it !in uebrig }
}

internal fun Buchung.schienenAbreissen(pfad: Schienenpfad) {
    val start = aktuell(pfad.von)
    require(pfad in k.schienenpfade()) { "Dieser Schienenpfad besteht nicht mehr." }
    z.abrissErstattung(start,pfad)?.let { ausland(it) }
    val fahrten = k.fahrten.filterNot {
        it.mittel==Fahrzeug.BAHN && it.von==pfad.von && it.weg==pfad.weg && k.bau(it.nach).ecke==pfad.ziel
    }
    k = k.copy(fahrten=fahrten,offeneGleise=k.offeneGleise-pfad)
    val ziel = eigene.find { it.ecke==pfad.ziel }
    if (ziel!=null && fahrten.none { it.mittel==Fahrzeug.BAHN && (it.von==ziel.id || it.nach==ziel.id) })
        aendere(ziel.copy(schiene=false))
}

/** Vorschau und verbindliche Buchung prüfen denselben Weg, auch nach einer Änderung im WLAN. */
fun SpielZustand.schienenplan(von: Int, ziel: KartenEcke, via: List<KartenEcke> = emptyList()): Schienenplan {
    val standort = requireNotNull(kapitel).bauten.firstOrNull { it.ecke == ziel }
    val auftrag = Auftrag(Vorgang.SCHIENEN,id=von,ziel=standort?.id ?: 0,ecke=ziel.takeIf { standort==null },via=via)
    return Buchung(this).pruefeSchienen(auftrag)
}

private fun Buchung.pruefeSchienen(a: Auftrag): Schienenplan {
    val von = aktuell(a.id)
    require(k.schienenstart(von)) { "Starte an einem eigenen Bahnhof oder Hafen." }
    val start = requireNotNull(von.ecke)
    val partnerziel = k.bauten.find { it.id==a.ziel && it.besitzer!=s }
    val ende = if (a.ziel == 0) {
        val e = requireNotNull(a.ecke)
        require(k.bauten.none { it.ecke == e }) { "Die Zielecke ist bereits belegt." }
        require(angrenzendeFelder(e).any { it in welt.landNachPosition } && !welt.istSpezialfeldMittelpunkt(e)) {
            "Wähle eine freie Landecke."
        }
        e
    } else {
        val ziel = partnerziel ?: aktuell(a.ziel)
        if (partnerziel!=null) {
            k.pruefeHandelsziel(von,ziel)
            require(ziel.modern) { "Wähle einen modernen Bahnhof oder Hafen des Handelspartners." }
        }
        require(von.id != ziel.id) { "Wähle eine andere Zielecke." }
        require(k.fahrten.none { it.mittel==Fahrzeug.BAHN && setOf(it.von,it.nach)==setOf(von.id,ziel.id) }) {
            "Die Standorte sind bereits durch Schienen verbunden."
        }
        if (partnerziel==null) abstand(ziel.copy(schiene=true))
        requireNotNull(ziel.ecke)
    }
    require(a.via.size <= 128) { "Zu viele Zwischenpunkte." }
    // Nur für die Verbindung selbst ist die Einfahrt in den Zielring erlaubt.
    val gesperrt = if (ringschutz) k.fremdeRingfelder(s,partnerziel).flatMap { it.ecken() }.toSet() else emptySet()
    require(ende !in gesperrt && a.via.none { it in gesperrt }) {
        "Wähle die Schienenstrecke außerhalb fremder Ertragsringe."
    }
    val weg = welt.strecke(start,ende,a.via,gesperrt)
    val neu = (weg.toSet() - k.schienen().keys).size
    require(a.ziel != 0 || neu > 0) { "Diese Schienen liegen bereits." }
    return Schienenplan(a,weg,neu)
}

internal fun Buchung.schienenBauen(a: Auftrag) {
    val plan = pruefeSchienen(a)
    verplane(mapOf(Rohstoff.BRETTER to plan.neu, Rohstoff.STAHL to plan.neu),a.id)
    if (a.ziel == 0) {
        k = k.copy(offeneGleise=k.offeneGleise + Schienenpfad(a.id,requireNotNull(a.ecke),plan.weg))
    } else {
        val ziel=k.bau(a.ziel)
        if (ziel.besitzer==s) aendere(ziel.copy(schiene=true))
        k = k.copy(fahrten=k.fahrten + Fahrt(a.id,a.ziel,Fahrzeug.BAHN,plan.weg))
    }
}

internal fun Buchung.gleiseAnschliessen(ort: Bau) {
    val anschluesse = k.offeneGleise.filter { it.ziel==ort.ecke && k.bau(it.von).besitzer==ort.besitzer }
    if (anschluesse.isEmpty()) return
    aendere(ort.copy(schiene=true))
    k = k.copy(offeneGleise=k.offeneGleise-anschluesse.toSet(),
        fahrten=k.fahrten + anschluesse.map { Fahrt(it.von,ort.id,Fahrzeug.BAHN,it.weg) })
}
