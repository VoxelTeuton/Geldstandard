package de.teutonstudio.zentralbank.spielui

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*

internal data class Reichspunkt(
    val ziel: Fahrtziel, val ort: BrettPunkt,
    val verbrauch: Map<Rohstoff,Int>, val ertrag: Map<Rohstoff,Int>,
    val handelsbruecke: Boolean,
    val zutaten: Set<Rohstoff>, val produkte: Set<Rohstoff>,
    val ausgeglichen: Boolean = false,
) {
    val bewegtWaren get() = ausgeglichen || verbrauch.isNotEmpty() || ertrag.isNotEmpty()
}

internal class Reichslinien(val kanten: Set<KartenKante>, val spruenge: Set<Uebergang>)

internal class Reichskarte(
    val raster: Ereignisraster,
    val boden: Map<KartenFeld,Color>,
    val ringe: List<Markierung>,
    val land: Reichslinien,
    val see: Reichslinien,
    val bahn: Reichslinien,
    val punkte: List<Reichspunkt>,
    private val standortJeBetrieb: Map<Int,Int>,
    val ich: SpielerId,
    val namen: Map<SpielerId,String>,
    val farben: Map<SpielerId,Color>,
) {
    val wege=land.kanten+see.kanten+bahn.kanten
    val spruenge=(land.spruenge+see.spruenge+bahn.spruenge).toList()
    val waren=buildSet {
        for (p in punkte) {
            addAll(p.zutaten)
            addAll(p.produkte)
            addAll(p.verbrauch.keys)
        }
    }

    fun wirtschaft(ware: Rohstoff?, kette: Boolean, jeStandort: Boolean=false): List<Reichspunkt> {
        if (ware==null) {
            val aktiv=punkte.filter { it.bewegtWaren }
            return if (jeStandort) standortsalden(aktiv,null) else aktiv
        }
        // Getrennt verfolgen, damit z.B. der Weg vom Getreide zur Nahrung nicht
        // rückwärts auch zum Metzger führt. Transportdiesel ist keine Rezeptzutat.
        val vorstufen=mutableSetOf(ware)
        val folgeprodukte=mutableSetOf(ware)
        if (kette) do {
            val vorher=vorstufen.size+folgeprodukte.size
            for (p in punkte) {
                if (p.produkte.any { it in vorstufen }) vorstufen.addAll(p.zutaten)
                if (p.zutaten.any { it in folgeprodukte }) folgeprodukte.addAll(p.produkte)
            }
        } while (vorstufen.size+folgeprodukte.size>vorher)
        val treffer=punkte.filter { p ->
            p.produkte.any { it in vorstufen } || p.zutaten.any { it in folgeprodukte } ||
                p.verbrauch.keys.any { it in folgeprodukte }
        }
        return if (jeStandort) standortsalden(treffer,vorstufen+folgeprodukte) else treffer
    }

    // Erst die einzelnen Rezepte verfolgen. Sonst verbindet ein gemeinsamer
    // Standort unabhängige Produktionsketten miteinander.
    private fun standortsalden(treffer: List<Reichspunkt>, filter: Set<Rohstoff>?): List<Reichspunkt> {
        val gruppen=treffer.groupBy { standortJeBetrieb[it.ziel.id] ?: it.ziel.id }
        return punkte.mapNotNull { ort ->
            val gruppe=gruppen[ort.ziel.id] ?: return@mapNotNull null
            fun summe(mengen: (Reichspunkt)->Map<Rohstoff,Int>) =
                gruppe.map(mengen).summieren().filterKeys { filter==null || it in filter }
            val verbrauch=summe { it.verbrauch }
            val ertrag=summe { it.ertrag }
            ort.copy(verbrauch=verbrauch.mehrAls(ertrag),ertrag=ertrag.mehrAls(verbrauch),
                ausgeglichen=verbrauch.isNotEmpty() && verbrauch==ertrag)
        }
    }
}

private fun Ereignisraster.linien(
    pfade: List<List<KartenEcke>>, land: Reichslinien?=null,
): Reichslinien {
    val kanten=linkedSetOf<KartenKante>()
    val spruenge=linkedSetOf<Uebergang>()
    for (pfad in pfade) {
        spruenge+=kurzweg(pfad) { a,b -> kanten+=KartenKante.zwischen(a,b) }
    }
    if (land==null || spruenge.isEmpty()) return Reichslinien(kanten,spruenge)
    val belegt=felder.mapTo(mutableListOf(),::punkt)
    land.spruenge.mapTo(belegt) { it.mitte }
    return Reichslinien(kanten,spruenge.mapTo(linkedSetOf()) { u ->
        u.seebogen(belegt).also { belegt+=it.mitte }
    })
}

/** Auch unmittelbar außerhalb eines Rings zeigt jede Küstenkante ihr Wasserdreieck. */
private fun Spielkarte.mitKuestenwasser(felder: List<KartenFeld>): Set<KartenFeld> {
    val sichtbar=felder.toMutableSet()
    fun wasser(feld: KartenFeld) = feld !in landNachPosition || istTeichfeld(feld)
    fun wasserNeben(feld: KartenFeld) = feld.kanten().flatMap(::angrenzendeFelder).filter {
        it !in sichtbar && enthaeltFeld(it) && wasser(it)
    }
    val kueste=felder.filterNot(::wasser).flatMapTo(linkedSetOf(),::wasserNeben)
    sichtbar+=kueste
    // Bei gerader Küste berühren sich die äußeren Dreiecke nur an einer Spitze.
    // Die Lücke dazwischen schließen, wenn auch sie tatsächlich Wasser ist.
    val nachbarn=kueste.flatMap(::wasserNeben).groupingBy { it }.eachCount()
    for ((feld,n) in nachbarn) if (n>=2) sichtbar+=feld
    return sichtbar
}

/** Direkte Handelspartner teilen die Geometrie, nur der Betrachter liefert Wirtschaftsdaten. */
internal fun SpielZustand.reichskarte(ich: SpielerId, plan: KapitelZugplan?): Reichskarte {
    val k=requireNotNull(kapitel)
    val welt=requireNotNull(karte)
    val sichtbar=setOf(ich)+k.handelspartner(ich)
    val bauten=k.bauten.filter { it.besitzer in sichtbar }
    val orte=bauten.filter { it.ecke!=null && !it.zerstoert && (it.modern || k.standard!=Standard.FIAT) }
    val ritter=k.handelsbruecken.values.filter { it.standort in orte }.map { it.ritter }
    val ziele=(orte+ritter).associateByTo(linkedMapOf()) { it.id }
    val standortJeBetrieb=mutableMapOf<Int,Int>()
    for (betrieb in bauten) {
        if (betrieb.feld==null) continue
        val ort=k.zugang(betrieb) ?: continue
        if (ort !in orte) continue
        if (betrieb.besitzer==ich) standortJeBetrieb[betrieb.id]=ort.id
        ziele[betrieb.id]=betrieb
    }
    val land=mutableListOf<List<KartenEcke>>()
    val see=mutableListOf<List<KartenEcke>>()
    val bahn=mutableListOf<List<KartenEcke>>()
    for (f in k.fahrten) {
        val von=ziele[f.von] ?: continue
        val start=von.ecke ?: continue
        val ziel=ziele[f.nach] ?: continue
        if (von.besitzer!=ziel.besitzer && von.besitzer!=ich && ziel.besitzer!=ich) continue
        val weg=when (f.mittel) {
            Fahrzeug.KUTSCHE -> k.kutschenpfad(welt,f)
            Fahrzeug.BAHN -> if (von.besitzer!=ziel.besitzer) f.weg else continue
            // Der gespeicherte Weg folgt der Küste und kann erheblich länger als die Luftlinie sein.
            Fahrzeug.SEGELBOOT, Fahrzeug.FRACHTER -> f.weg
            else -> continue
        }
        if (weg.isEmpty()) continue
        val pfad=weg.runningFold(start) { e,kante -> if (kante.anfang==e) kante.ende else kante.anfang }
        when {
            f.mittel==Fahrzeug.KUTSCHE -> land+=pfad
            pfad.last()!=ziel.ecke -> continue
            f.mittel==Fahrzeug.BAHN -> bahn+=pfad
            else -> see+=pfad
        }
    }
    // Ein Ritter auf dem Weg bleibt beim Kürzen sichtbar. Ohne eigene Zuleitung
    // erhält er dadurch weder einen Ertragsring noch eine neue Fahrt.
    val unterwegs=k.truppen.filter { it.besitzer in sichtbar && it.mittel==Fahrzeug.RITTER }.associateBy { it.ecke }
    for (pfad in land) for (i in 1 until pfad.lastIndex) {
        val t=unterwegs[pfad[i]] ?: continue
        ziele[t.id]=t
    }
    val gruppen=ziele.values.map { ziel ->
        val e=ziel.ecke
        val felder=if (e==null) listOf(requireNotNull(ziel.feld))
        else KartenHexagon(e,(ziel as? Bau)?.radius ?: 1).felder().filter(welt::enthaeltFeld)
        welt.mitKuestenwasser(felder)
    }
    val raster=Ereignisraster(gruppen,kompakt=true,fahrwege=land+see+bahn)
    val boden=raster.felder.associateWith { feld ->
        val typ=welt.landNachPosition[feld]
        if (typ==null || welt.istTeichfeld(feld)) Kugelmeer.farbe
        else DreieckAuflage(feld.zu3DPosition(),GelaendeDarstellung.getValue(typ)).mitBodenton().typ.farbe
    }
    val ringe=mutableListOf<Markierung>()
    val farben=sichtbar.associateWith(::kapitelfarbe)
    val namen=sichtbar.associateWith { id -> spieler.firstOrNull { it.id==id }?.name ?: id.wert }
    val punkte=ziele.values.map { ziel ->
        val e=ziel.ecke
        val ort=if (e!=null) {
            if (ziel is Bau || ziel.id in k.handelsbruecken)
                ringe.ringe(raster,e,(ziel as? Bau)?.radius ?: 1,farben.getValue(ziel.besitzer))
            raster.punkt(e)
        } else raster.punkt(requireNotNull(ziel.feld))
        if (ziel.besitzer!=ich) {
            val bild=when(ziel) {
                is Bau -> ziel.kartenbild()
                is Truppe -> Truppe(ziel.id,ziel.besitzer,ziel.mittel,ziel.ecke)
            }
            return@map Reichspunkt(bild,ort,emptyMap(),emptyMap(),ziel.id in k.handelsbruecken,emptySet(),emptySet())
        }
        val verbrauch=when {
            plan==null || ziel !is Bau -> emptyMap()
            e==null -> plan.betriebsverbrauch(listOf(ziel))
            plan.versorgung[ziel.id]==true -> plan.standortkosten[ziel.id]?.bedarf.orEmpty()
            else -> emptyMap()
        }
        val laeufe=plan?.rezepte?.get(ziel.id).orEmpty()
        val ertrag=laeufe.map { it.ertrag }.summieren()
        // Ohne Lauf bleibt der Betrieb über seine möglichen Rezepte auffindbar.
        // Mengen stammen dagegen immer aus dem Zugplan.
        val rezepte=laeufe.ifEmpty { if (ziel is Bau && e==null) ziel.typ.rezepte else emptyList() }
        Reichspunkt(ziel,ort,verbrauch,ertrag,ziel.id in k.handelsbruecken,
            rezepte.flatMapTo(mutableSetOf()) { it.verbrauch.keys },
            rezepte.flatMapTo(mutableSetOf()) { it.ertrag.keys })
    }
    val kutschen=raster.linien(land)
    return Reichskarte(raster,boden,ringe,kutschen,raster.linien(see,kutschen),raster.linien(bahn),
        punkte,standortJeBetrieb,ich,namen,farben)
}
