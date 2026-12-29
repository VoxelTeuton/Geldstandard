package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.BotProfil.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

/** Einmal im ersten eigenen Zug nach der Tat, auch über die Rundengrenze hinweg. */
internal fun SpielZustand.neueBrandstifter(ich: SpielerId): Set<SpielerId> {
    val k = requireNotNull(kapitel)
    val reihenfolge = spieler.map { it.id }
    return k.reiche.getValue(ich).brandstiftungen.filter { (wer,runde) ->
        val schonGezogen = reihenfolge.indexOf(ich)<reihenfolge.indexOf(wer)
        wer in k.reiche && rundenzähler-runde == (if (schonGezogen) 1 else 0)
    }.keys
}

internal fun SpielSitzung.reagiereAufBrand(bot: Spieler, taeter: Set<SpielerId>) {
    val ich = bot.id
    val k = requireNotNull(zustand.kapitel)
    if (k.gegner(ich).isNotEmpty()) return
    val antwort = when (bot.botProfil) {
        VORSICHTIG -> {
            if (k.schutzbuendnisse.any { it.enthaelt(ich) }) return
            k.reiche.keys.asSequence().filter { p ->
                p!=ich && p !in taeter && k.gegner(p).isEmpty() && taeter.none { k.verbuendet(it,p) }
            }.flatMap { k.vertragsoptionen(ich,it) }.firstOrNull { it.vorgang==SCHUTZBUENDNIS }
        }
        WIRTSCHAFTSORIENTIERT -> null // Der Handelsboykott gilt schon unmittelbar nach der Tat.
        AGGRESSIV -> taeter.firstOrNull {
            !k.verbuendet(ich,it) && k.verteidiger(ich,it).isEmpty()
        }?.let { Auftrag(KRIEG,partner=it) }
    }
    if (antwort!=null) aktionAnwenden(zustand.auftrag(antwort)).getOrThrow()
}

/** Erst nach dem Wiederaufbau wird eine Wache an den betroffenen Betrieb gestellt. */
internal fun SpielSitzung.brandwache(ich: SpielerId, buche: (Auftrag)->Boolean) {
    val k = requireNotNull(zustand.kapitel)
    if (RITTER !in k.truppentypen) return
    val reich = k.reiche.getValue(ich)
    val schaden = reich.letzterSchaden ?: return
    if (schaden.runde !in reich.brandstiftungen.values || zustand.rundenzähler-schaden.runde>3) return
    // Nach einer Brandstiftung kann im selben Zug noch ein anderer Betrieb ausfallen.
    val brandziele = if (schaden.anzahlInRunde==1) schaden.gebaeude else reich.vorfaelle
        .filter { it.runde==schaden.runde && it.art==Vorfallart.SABOTAGE }
        .flatMap { it.betriebe }.map { it.id }
    val eigene = k.von(ich)
    val ziele = eigene.filter { b -> b.id in brandziele && !b.zerstoert && k.ritterwache(b).isEmpty() }
    if (ziele.isEmpty()) return
    val nahrung = zustand.spieler.first { it.id==ich }.rohstoffe.getOrDefault(NAHRUNG,0)
    val budget = nahrung-k.proviantreserve(ich)-RITTER.truppenkosten.getValue(NAHRUNG)
    // Bei mehreren erreichbaren Ecken möglichst viele bislang unbewachte Felder abdecken.
    val plaetze = eigene.filter { it.ecke!=null && it.versorgt }.flatMap { ort ->
        zustand.aufstellecken(requireNotNull(ort.ecke)).map { e -> ort.id to e }
    }
    val ecken = ziele.flatMap { requireNotNull(it.feld).ecken() }.distinct()
    val wachen = ecken.mapNotNull { ziel ->
        val (ort,e) = plaetze.minByOrNull { it.second.gitterAbstand(ziel) } ?: return@mapNotNull null
        val wache = Truppe(k.nummer,ich,RITTER,e)
        val schutz = k.bewachteFelder(wache.copy(ecke=ziel)).count { k.ritterwache(it).isEmpty() }
        val befehle = mutableListOf(Auftrag(EINHEIT,ort,ecke=e,fahrzeug=RITTER))
        if (ziel!=e) {
            val weg = try { zustand.marschauftrag(wache,KartenOrt.Ecke(ziel)) }
                catch (_: IllegalArgumentException) { return@mapNotNull null }
            befehle.add(weg.copy(ritter=listOf(wache.id)))
        }
        Wache(befehle,schutz)
    }
    val beste = wachen.filter { it.kanten<=budget }.maxWithOrNull(
        compareBy<Wache> { it.schutz }.thenByDescending { it.kanten })
    if (beste!=null && truppeAufstellen(ich,beste.befehle)) return
    val strecke = wachen.minOfOrNull { it.kanten } ?: return
    val bedarf = k.proviantreserve(ich)+RITTER.truppenkosten.getValue(NAHRUNG)+strecke
    beschaffeBedarf(ich,RITTER.truppenkosten+(NAHRUNG to bedarf),buche)
}

private data class Wache(val befehle: List<Auftrag>, val schutz: Int) {
    val kanten = befehle.firstOrNull { it.vorgang==MARSCH }?.marschbedarf ?: 0
}

private fun Kapitelstand.proviantreserve(ich: SpielerId) =
    maxOf(2,standortkosten(ich).values.sumOf { it.bedarf.getOrDefault(NAHRUNG,0) })

/** Nur bei erfolgreicher Anwerbung verzichtet der Fischer einmal auf Wolle. */
private fun SpielSitzung.truppeAufstellen(ich: SpielerId, befehle: List<Auftrag>): Boolean {
    val fehler = aktionenAtomarAnwenden(befehle.map(zustand::auftrag)).exceptionOrNull() ?: return true
    if (fehler !is Rohstoffmangel || fehler.ware!=WOLLE) return false
    val pause = requireNotNull(zustand.kapitel).von(ich).filter {
        it.typ==ANGLER && !it.pausiert && !it.zerstoert && !it.imBau
    }.map { Auftrag(AUTO_AUS,it.id) }
    return pause.isNotEmpty() && aktionenAtomarAnwenden((pause+befehle).map(zustand::auftrag)).isSuccess
}

private val bergwerke = setOf(GOLDMINE,EISENMINE,KOHLEMINE)

/** Der Weg wird vor der Anwerbung geprüft und in jedem Zug neu bewertet.
 * Bei Blockaden, Bündnissen und zwischenzeitlichen Schäden kann das Ziel wechseln. */
internal fun SpielSitzung.pyromanenEinsatz(bot: Spieler, proviantBeschaffen: () -> Unit) {
    val ich = bot.id
    val z = zustand.kapitelsicht(ich)
    val k = requireNotNull(z.kapitel)
    val runde = z.rundenzähler
    val truppe = k.truppen.firstOrNull { it.besitzer==ich && it.mittel==PYROMANE }
    val industrie = k.standard!=Standard.ROHSTOFF
    if (industrie && k.hauptstadt(ich)==null) return
    val feinde = k.gegner(ich)
    if (bot.botProfil==VORSICHTIG && feinde.isEmpty()) return
    val vorrat = z.spieler.first { it.id==ich }.rohstoffe
    fun bestand(w: Rohstoff) = vorrat.getOrDefault(w,0)
    val eigene = k.von(ich)
    val reserve = maxOf(k.proviantreserve(ich),if (industrie) 3 else 0)
    if (truppe==null) {
        val pause = if (bot.botProfil==WIRTSCHAFTSORIENTIERT) 20 else 12
        if (k.reiche.values.any { reich -> reich.brandstiftungen[ich]?.let { runde-it<pause }==true }) return
        if (eigene.any { it.zerstoert || it.ecke!=null && !it.versorgt }) return
        if (feinde.isEmpty() && runde<10) return
        val bretter = if (industrie || bot.botProfil==WIRTSCHAFTSORIENTIERT) 8 else 4
        if (bestand(BRETTER)<bretter ||
            bestand(NAHRUNG)<=reserve || bestand(WOLLE)==0 && eigene.none { it.typ==VIEHHOF }) return
    }
    val taeter = k.reiche.getValue(ich).brandstiftungen.filterValues { runde-it<20 }
    val partner = k.handelspartner(ich)+k.vertraege.filter { it.von==ich && it.art==HANDELSBUENDNIS }.map { it.an }
    val geschont = k.bauten.filter { it.zerstoert || it.ecke!=null && !it.versorgt }.map { it.besitzer }.toSet()
    val ziele = k.bauten.filter { b ->
        b.besitzer !in geschont && b.besitzer !in partner && k.brandsperre(ich,b,runde)==null &&
            (if (feinde.isNotEmpty()) b.besitzer in feinde else bot.botProfil==AGGRESSIV || b.typ in bergwerke) &&
            k.reiche.getValue(b.besitzer).brandstiftungen.values.none { runde-it<8 }
    }
    if (ziele.isEmpty()) return
    val gegner = ziele.mapTo(mutableSetOf()) { it.besitzer }
    val orte = eigene.filter { it.ecke!=null && it.versorgt && !k.blockiert(it) }
    val start = if (truppe!=null) listOf(truppe.ecke to null) else orte.flatMap { ort ->
        z.aufstellecken(requireNotNull(ort.ecke),PYROMANE).map { it to ort.id }
    }
    val auswahl = ziele.flatMap { b ->
        val ecken = requireNotNull(b.feld).ecken()
        start.map { (e,ort) -> Brandziel(b,e,ort,ecken.minOf(e::gitterAbstand)) }
    }.sortedWith(compareByDescending<Brandziel> { taeter[it.bau.besitzer] ?: -1 }
        .thenBy { it.abstand }.thenByDescending { it.bau.typ in bergwerke }.thenBy { it.bau.id })
    val budget = bestand(NAHRUNG)-reserve-(if (truppe==null) PYROMANE.truppenkosten.getValue(NAHRUNG) else 0)
    for (ziel in auswahl) {
        val t = truppe ?: Truppe(k.nummer,ich,PYROMANE,ziel.start)
        fun treffer(e: KartenEcke) = k.brandziele(t.copy(ecke=e),ziel.bau,runde)
            .takeIf { felder -> felder.all { it.besitzer in gegner } }?.size ?: 0
        val weg = if (industrie && ziel.abstand<=1) {
            val ecken = requireNotNull(ziel.bau.feld).ecken()
            val nachbarn = t.marschziele(requireNotNull(z.karte),k)
            val moeglich = ecken.filter { e -> e==t.ecke || e in nachbarn && z.bezahlbareSchritte(t,listOf(e),budget)>0 &&
                k.truppen.none { it.ecke==e && it.mittel!=KRIEGSSCHIFF && it.besitzer in feinde } }
            val beste = moeglich.sortedBy { it!=t.ecke }.maxByOrNull(::treffer) ?: continue
            if (beste==t.ecke) emptyList() else listOf(beste)
        } else if (t.amBau(ziel.bau)) emptyList() else {
            if (ziel.abstand>129) continue
            val feld = KartenOrt.Feld(requireNotNull(ziel.bau.feld))
            val marsch = try { z.marschauftrag(t,feld) } catch (_: IllegalArgumentException) { continue }
            marsch.via + requireNotNull(marsch.ecke)
        }
        if (industrie && treffer(weg.lastOrNull() ?: t.ecke)==0) continue
        val schritte=z.bezahlbareSchritte(t,weg,budget)
        if (schritte<weg.size && eigene.none { it.typ==METZGER } &&
            eigene.any { it.typ==VIEHHOF } && bestand(BRETTER)>=6 && bestand(ZIEGEL)>=2) {
            proviantBeschaffen()
        }
        val id = truppe?.id ?: requireNotNull(zustand.kapitel).nummer
        val befehle = buildList {
            if (truppe==null) add(Auftrag(EINHEIT,requireNotNull(ziel.ort),ecke=t.ecke,fahrzeug=PYROMANE))
            if (schritte>0) add(Auftrag(MARSCH,id,ecke=weg[schritte-1],via=weg.take(schritte-1)))
            if (schritte==weg.size) add(Auftrag(BRAND_LEGEN,id,ziel.bau.id,bestaetigt=true))
        }
        if (befehle.isEmpty()) return
        if (truppe==null) truppeAufstellen(ich,befehle)
        else aktionenAtomarAnwenden(befehle.map(zustand::auftrag))
        return
    }
}

private data class Brandziel(val bau: Bau, val start: KartenEcke, val ort: Int?, val abstand: Long)
