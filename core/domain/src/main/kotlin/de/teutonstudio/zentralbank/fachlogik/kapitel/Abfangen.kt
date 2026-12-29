package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.MilitaerAuswertung
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

/** Nur Landtruppen, die bei einer Kriegserklärung tatsächlich mitkämpfen würden, bilden eine Eskorte. */
private fun Kapitelstand.kriegZumAbfangen(ich: SpielerId, ziel: Truppe): Boolean {
    val wer=ziel.besitzer
    require(!verbuendet(ich,wer)) { "Du kannst keine Pyromanen von Verbündeten abfangen." }
    if (feinde(ich,wer)) return false
    val hilfe=verteidiger(ich,wer)
    return truppen.any { it.ecke==ziel.ecke && (it.mittel==RITTER || it.mittel==PANZER) &&
        (it.besitzer==wer || it.besitzer in hilfe) }
}

/** Nur beim Angriff auf eine Eskorte kommen für die Wegsuche neue Feinde und Sperren hinzu. */
fun SpielZustand.abfangauftrag(ziel: Truppe, ritterId: Int?=null): Auftrag {
    val ich=requireNotNull(aktiverSpieler)
    val k=requireNotNull(kapitel)
    val wer=ziel.besitzer
    require(ziel in k.truppen && ziel.mittel==PYROMANE && wer!=ich) { "Wähle einen fremden Pyromanen." }
    val krieg=k.kriegZumAbfangen(ich,ziel)
    val ritter=k.truppen.filter { it.mittel==RITTER && it.besitzer==ich && (ritterId==null || it.id==ritterId) }
        .distinctBy { it.ecke }
    require(ritter.isNotEmpty()) { "Stelle zuerst einen berittenen Ritter auf." }
    val plan=if (krieg) KapitelRegeln.schritt(this,auftrag(Auftrag(KRIEG,partner=wer))).zustand else this
    val danach=requireNotNull(plan.kapitel)
    val gegner=danach.truppen.filter { it.ecke==ziel.ecke && danach.feinde(ich,it.besitzer) }
    require(gegner.none { it.mittel==PANZER }) { "Ein Panzer schützt den Pyromanen." }
    val wachen=gegner.count { it.mittel==RITTER }
    val gruppen=ritter.associateWith { danach.rittergruppe(it) }
    val bedarf=if (wachen==0) 1 else (1..gruppen.values.maxOf { it.size }).firstOrNull {
        MilitaerAuswertung.kampfvorschau(it,wachen).angreifer.uebrig>0
    } ?: throw IllegalArgumentException("Die gegnerische Ritterwache ist zu stark.")
    val befehl=gruppen.mapNotNull { (t,gruppe) ->
        if (gruppe.size<bedarf) return@mapNotNull null
        val weg=if (t.ecke==ziel.ecke) Auftrag(MARSCH,t.id,ecke=t.ecke) else try {
            plan.marschauftrag(t,KartenOrt.Ecke(ziel.ecke))
        } catch (_: IllegalArgumentException) { return@mapNotNull null }
        val kanten=if (t.ecke==ziel.ecke) 0 else weg.via.size+1
        kanten to weg.copy(ziel=ziel.id,partner=wer,bestaetigt=krieg,ritter=gruppe.take(bedarf))
    }.minWithOrNull(compareBy({ it.first },{ it.second.id }))?.second
        ?: throw IllegalArgumentException("Kein erreichbarer Ritter findet einen freien Weg zum Pyromanen.")
    KapitelRegeln.schritt(this,auftrag(befehl))
    return befehl
}

/** Auch für direkt übermittelte Aufträge die Eskorte vor dem Marsch erneut prüfen. */
internal fun Buchung.abfangen(t: Truppe, a: Auftrag) {
    val ziel=k.truppen.singleOrNull { it.id==a.ziel && it.mittel==PYROMANE && it.ecke==a.ecke }
    require(ziel!=null && ziel.besitzer==a.partner && ziel.besitzer!=s) { "Der Pyromane steht nicht mehr dort." }
    require(t.mittel==RITTER && a.ritter.isNotEmpty()) { "Zum Abfangen benötigst du einen Ritter." }
    val krieg=if (pyromanenabwehr) k.kriegZumAbfangen(s,ziel) else !k.feinde(s,ziel.besitzer)
    if (krieg) {
        require(a.bestaetigt) { "Bestätige die Kriegserklärung vor dem Angriff auf die Eskorte." }
        militaer(Auftrag(KRIEG,partner=ziel.besitzer),false,false)
    } else if (pyromanenabwehr) {
        require(!a.bestaetigt) { "Keine Kriegserklärung nötig. Wähle den Pyromanen erneut." }
    }
    marsch(t,a,panzerschaeden=false)
    if (k.feinde(s,ziel.besitzer)) {
        require(k.truppen.none { it.id==ziel.id }) { "Die gegnerische Wache verhindert den Zugriff." }
    } else {
        // An derselben Ecke kann ein Gefecht mit einem anderen Kriegsgegner stattfinden.
        require(k.truppen.any { it.id==t.id }) { "Kein Ritter erreicht den Pyromanen." }
        k=k.copy(truppen=k.truppen-ziel)
        berichte(Kriegsereignis.Abgefangen(runde,s,ziel.besitzer,ziel.id,ziel.ecke),listOf(s,ziel.besitzer))
    }
}
