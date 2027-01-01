package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring

data class Startplatz(val ecke: KartenEcke, val felder: Map<BauteilTyp,KartenFeld>)

fun Spielkarte.kueste(e: KartenEcke) = benachbarteEcken(e).any { istKuestenkante(KartenKante.zwischen(it,e)) }

fun Spielkarte.kapitelWarnungen() = buildList {
    fun fehlt(v: VorkommensArt) = vorkommen.none { it.art == v }
    for (v in listOf(VorkommensArt.GOLD,VorkommensArt.KOHLE,VorkommensArt.EISENERZ)) {
        if (fehlt(v)) add("Nur Rohstoffstandard möglich. Für den Goldstandard im Karteneditor ein ${v.anzeigeName}vorkommen auf Land setzen.")
    }
    if (landNachPosition.keys.none { f -> f.kanten().any(::istKuestenkante) || istTeichfeld(f) })
        add("Nur Rohstoffstandard möglich. Für den Fischpreis eine Küste oder einen Teich für den Fischer anlegen.")
}

internal fun ringFelder(e: KartenEcke) =
    (benachbarteEcken(e) + e).flatMap(::angrenzendeFelder).distinct().filter { e.ring(it) <= 2 }

val startgebaeude = listOf(BAHNHOF) + gruendung
private val startnahrung = mapOf(NAHRUNG to 6)

data class Standortbewertung(val wald: Int?, val lehm: Int?, val acker: Int?, val vollstaendig: Boolean)

/** Lehm kann selbst auf Wald oder Ebene liegen. Die drei Betriebe brauchen getrennte Felder. */
fun SpielZustand.standortempfehlungen(): List<KartenEcke> {
    val k = kapitel ?: return emptyList()
    val welt = karte ?: return emptyList()
    val id = aktiverSpieler ?: return emptyList()
    if (spielabschnitt!=Spielabschnitt.RUNDE_NULL || k.von(id).isNotEmpty()) return emptyList()
    val belegt = k.bauten.belegteBaufelder(id)
    return welt.vorkommen.asSequence().filter { it.art==VorkommensArt.LEHM && it.position !in belegt }
        .flatMap { it.position.ecken() }.distinct()
        .filter { e ->
            val frei = angrenzendeFelder(e).filterNot { it in belegt }
            frei.any { lehm -> welt.geeignet(LEHMINE,lehm) &&
                frei.any { wald -> wald!=lehm && welt.geeignet(FOERSTER,wald) } &&
                frei.any { acker -> acker!=lehm && welt.geeignet(ACKERBAU,acker) } }
        }
        .filter { e -> welt.vervollstaendige(e,belegt,gruendung)!=null &&
            runCatching { KapitelRegeln.schritt(this,auftrag(Auftrag(BAU,bau=BAHNHOF,ecke=e))) }.isSuccess }
        .toList()
}

fun SpielZustand.standortbewertung(id: SpielerId): Standortbewertung? {
    val k = requireNotNull(kapitel)
    val welt = requireNotNull(karte)
    val eigene = k.von(id)
    val e = eigene.firstOrNull { it.ecke!=null }?.ecke ?: return null
    val belegt = k.bauten.belegteBaufelder(id)
    val frei = ringFelder(e).filterNot { it in belegt }
    fun besterRing(t: BauteilTyp) = eigene.firstOrNull { it.typ==t }?.feld?.let(e::ring)
        ?: frei.filter { welt.geeignet(t,it) }.minOfOrNull(e::ring)
    val fehlt = gruendung.filter { t -> eigene.none { it.typ==t } }
    return Standortbewertung(besterRing(FOERSTER),besterRing(LEHMINE),besterRing(ACKERBAU),
        welt.vervollstaendige(e,belegt,fehlt)!=null)
}

/** Auch nach einem frei gewählten Bauplatz müssen alle übrigen Betriebe noch Platz finden. */
private fun Spielkarte.vervollstaendige(
    e: KartenEcke, belegt: Set<KartenFeld>, fehlt: List<BauteilTyp>,
): Startplatz? {
    val felder = ringFelder(e).filter { it in landNachPosition && it !in belegt && !istTeichfeld(it) }
    if (felder.size < fehlt.size) return null
    // Beide Reihenfolgen sind stabil. Bei Gleichstand entscheidet die bisherige Feldreihenfolge.
    val (normal, rohstoff) = felder.partition {
        val art = vorkommenAn(it)
        art != VorkommensArt.LEHM && art != VorkommensArt.GOLD
    }
    val frei = normal + rohstoff
    val (innen, aussen) = frei.partition { e.ring(it) <= 1 }
    val nachRing = innen + aussen
    val plan = mutableMapOf<BauteilTyp,KartenFeld>()
    val speziell = listOf(LEHMINE, ACKERBAU, FOERSTER).filter { it in fehlt }
    // Die Eignung hängt nur von der Karte ab. Beim Ausprobieren der Kombinationen
    // ändert sich nur noch, welche dieser Kandidaten gerade belegt sind.
    val kandidaten = speziell.map { typ ->
        val auswahl = if (typ == LEHMINE) frei else nachRing
        auswahl.filter { geeignet(typ, it) }.ifEmpty { return null }
    }
    fun belegen(i: Int, nurInnen: Boolean): Boolean {
        val typ = speziell.getOrNull(i) ?: return true
        for (f in kandidaten[i]) {
            if (f in plan.values) continue
            if (nurInnen && typ == ACKERBAU && f !in innen) break
            plan[typ] = f
            if (belegen(i+1, nurInnen)) return true
            plan.remove(typ)
        }
        return false
    }
    if (!belegen(0, true) && (ACKERBAU !in fehlt || !belegen(0, false))) return null
    val rest = (frei - plan.values.toSet()).iterator()
    return Startplatz(e,fehlt.associateWith { plan[it] ?: rest.next() })
}

private fun Spielkarte.marktplatzecken(belegt: Set<KartenFeld>) =
    vorkommen.asSequence().filter { it.art == VorkommensArt.LEHM && it.position !in belegt }
        .flatMap { v -> v.position.ecken().flatMap { listOf(it) + benachbarteEcken(it) } }
        .distinct().filterNot(::istSpezialfeldMittelpunkt)

/** Unabhängige Alternativen für denselben Spieler. Keine davon reserviert bereits Felder. */
fun Spielkarte.startalternativen(vorhanden: List<Bau>): Sequence<Startplatz> {
    val belegt = vorhanden.belegteBaufelder()
    val maerkte = vorhanden.mapNotNull { it.ecke }
    return marktplatzecken(belegt)
        .filter { e -> maerkte.none { it.gitterAbstand(e)<3 } }
        .mapNotNull { e -> vervollstaendige(e,belegt,gruendung) }
}

fun Spielkarte.startplaetze(anzahl: Int, vorhanden: List<Bau> = emptyList()): List<Startplatz> {
    if (anzahl<=0) return emptyList()
    val belegt = vorhanden.belegteBaufelder()
    val kandidaten = marktplatzecken(belegt)
    val maerkte = vorhanden.mapNotNull { it.ecke }
    val plan = verteile(anzahl,kandidaten,belegt,maerkte)
    if (plan.size==anzahl) return plan
    // Bei dicht liegenden Vorkommen möglichst wenig Lehm für weitere Märkte sperren.
    val sparsam = kandidaten.map { e -> e to ringFelder(e).count { it !in belegt && vorkommenAn(it)==VorkommensArt.LEHM } }
        .sortedBy { it.second }.map { it.first }
    val alternative = verteile(anzahl,sparsam,belegt,maerkte)
    return if (alternative.size>plan.size) alternative else plan
}

private fun Spielkarte.verteile(anzahl: Int, kandidaten: Sequence<KartenEcke>, gesperrt: Set<KartenFeld>,
                               vorhanden: List<KartenEcke>): List<Startplatz> {
    val plaetze = mutableListOf<Startplatz>()
    val belegt = gesperrt.toMutableSet()
    val maerkte = vorhanden.toMutableList()
    // Empfehlungen bevorzugen die Selbstversorgung. Menschen dürfen beide Ringe nutzen.
    val alternativ = mutableListOf<KartenEcke>()
    fun pruefen(e: KartenEcke, bevorzugt: Boolean) {
        if (maerkte.any { it.gitterAbstand(e) < 3 }) return
        val platz = vervollstaendige(e,belegt,gruendung) ?: return
        if (bevorzugt && e.ring(platz.felder.getValue(ACKERBAU))>1) {
            alternativ += e
            return
        }
        // Die nächste Gründung darf auch die freien Felder des neuen Markts nicht nutzen.
        belegt += ringFelder(e)
        maerkte += e
        plaetze += platz
    }
    for (e in kandidaten) {
        pruefen(e,true)
        if (plaetze.size == anzahl) return plaetze
    }
    for (e in alternativ) {
        pruefen(e,false)
        if (plaetze.size == anzahl) break
    }
    return plaetze
}

/** Nur für generierte Karten. Freie Dreiecke sichern fehlende Gründungsplätze ab. */
fun Spielkarte.mitStartregionen(anzahl: Int): Spielkarte {
    var karte = this
    val kandidaten = landNachPosition.keys.flatMap { it.ecken() }.distinct()
    for (i in 1..anzahl) {
        val plaetze = karte.startplaetze(anzahl)
        if (plaetze.size >= anzahl) break
        val e = kandidaten.firstOrNull { e ->
            plaetze.all { it.ecke.gitterAbstand(e) >= 5 } && !istSpezialfeldMittelpunkt(e) &&
                angrenzendeFelder(e).count { it in landNachPosition && karte.vorkommenAn(it) == null } >= 3 &&
                ringFelder(e).count { it in landNachPosition } >= 6
        } ?: break
        val (acker,wald,lehm) = angrenzendeFelder(e).filter { it in landNachPosition && karte.vorkommenAn(it) == null }
        karte = karte.copy(formatVersion=AKTUELLE_KARTEN_FORMAT_VERSION, gelaendefelder=karte.gelaendefelder.map {
            when(it.position) { acker -> it.copy(gelaende=GelaendeTyp.EBENE); wald -> it.copy(gelaende=GelaendeTyp.WALD); else -> it }
        },vorkommen=karte.vorkommen + RohstoffVorkommen(lehm,VorkommensArt.LEHM))
    }
    if (karte.vorkommen.none { it.art == VorkommensArt.GOLD }) {
        val frei = karte.landNachPosition.keys.filter { karte.vorkommenAn(it) == null }
        val gold = frei.filterIndexed { i,_ -> i % (frei.size / anzahl).coerceAtLeast(1) == 0 }.take(anzahl)
        karte = karte.copy(formatVersion=AKTUELLE_KARTEN_FORMAT_VERSION,vorkommen=karte.vorkommen + gold.map { RohstoffVorkommen(it,VorkommensArt.GOLD) })
    }
    return karte
}

fun SpielZustand.kapitelStart(generiert: Boolean = false, seed: Long = 0L, fairnessModus: Boolean = false): SpielZustand {
    require(spieler.size >= 2 && spieler.map { it.id }.distinct().size == spieler.size)
    val welt = requireNotNull(karte) { "Die Partie braucht eine Karte." }
    val k = if (generiert) welt.mitStartregionen(spieler.size) else welt
    val plaetze = k.startplaetze(spieler.size)
    require(plaetze.size == spieler.size) { "Nur ${plaetze.size} gemeinsame Startplätze. Im Karteneditor Ebene, Wald und Lehm innerhalb der Marktplatzringe ergänzen." }
    val zufall = kotlin.random.Random(seed)
    val karteMitGold = k.mitGoldfeldern(plaetze,zufall)
    val korb = grundwaren.associateWith { 1 }
    return SpielZustand(
        spieler=spieler.map { it.copy(rohstoffe=startnahrung, geldkonto=Geld.NULL, bauteile=emptyMap(),anleihen=emptyList()) },
        karte=karteMitGold.copy(gitterringe=true,nahrungskette=true,belegung=KartenBelegung()),
        regelprofilId=Regelprofil.MK3_ID,
        warenkorb=korb, inflationsWarenkorb=korb,
        spielabschnitt=Spielabschnitt.RUNDE_NULL,
        rundeNullRestbestand=spieler.associate { it.id to startgebaeude.associateWith { 1 } },
        kapitel=Kapitelstand(fairnessModus=fairnessModus,goldfelder=karteMitGold.goldfelder(zufall),reiche=spieler.associate { it.id to Reich(frei=emptyMap()) }),
        zugStatus=ZugStatus(1L,spieler.first().id,ZugPhase.Zug),
    )
}


fun SpielZustand.startvorschlag(): Startplatz? {
    val k = requireNotNull(kapitel)
    val welt = requireNotNull(karte)
    val id = requireNotNull(aktiverSpieler)
    val markt = k.von(id).firstOrNull()?.ecke
    if (markt==null) {
        val verbleibend = spieler.size-spieler.indexOfFirst { it.id==id }
        return welt.startplaetze(verbleibend,k.bauten).firstOrNull()
    }
    val offen = requireNotNull(rundeNullRestbestand).getValue(id)
    return welt.vervollstaendige(markt,k.bauten.belegteBaufelder(id),gruendung.filter { it in offen })
}

/** Die Platzierung wird einzeln gespeichert. Erst nach der letzten Bestätigung läuft die Wirtschaft. */
internal fun Buchung.aufstellen(a: Auftrag, bauZurueckgenommen: Boolean) {
    val bestand = requireNotNull(z.rundeNullRestbestand)
    val offen = bestand.getValue(s)
    val markt = eigene.firstOrNull()?.ecke
    when (a.vorgang) {
        BAU -> {
            val typ = requireNotNull(a.bau)
            require(typ in offen) { "Dieses Gebäude ist in der Startaufstellung nicht mehr verfügbar." }
            val bau = if (typ==BAHNHOF) {
                val e = requireNotNull(a.ecke) { "Tippe eine Ecke für den Marktplatz an." }
                require(a.feld==null && markt==null)
                Bau(nummer(),s,BAHNHOF,ecke=e,lager=startnahrung).also { abstand(it) }
            } else {
                requireNotNull(markt) { "Baue zuerst den Marktplatz." }
                val feld = requireNotNull(a.feld) { "Tippe ein Feld in den Marktplatzringen an." }
                pruefeBauplatz(feld)
                require(a.ecke==null && feld in ringFelder(markt)) { "Wähle ein Feld in den beiden Marktplatzringen." }
                require(k.bauten.none { it.feld==feld } && welt.geeignet(typ,feld)) { "Das Feld ist belegt oder ungeeignet." }
                Bau(nummer(),s,typ,feld=feld)
            }
            k=k.copy(bauten=k.bauten+bau)
            z=z.copy(rundeNullRestbestand=bestand+(s to (offen-typ)),kapitel=k)
            // Für alte, bereits bestätigte Ereignisse keine neuen Startplätze voraussetzen.
            if (!ringschutz) return
            val plan = z.startvorschlag()
            // Ein ungünstiger Marktplatz lässt sich vor der ersten Betriebswahl prüfen und zurücknehmen.
            if (typ==BAHNHOF && plan==null) return
            requireNotNull(plan) { "Hier bleibt kein Platz für alle Startbetriebe. Halte Wald, Lehm und eine Ebene frei." }
            val weitere = z.spieler.size-z.spieler.indexOfFirst { it.id==s }-1
            if (weitere>0) {
                require(welt.startplaetze(weitere,k.bauten).size==weitere) {
                    "Dieser Bauplatz würde einen Startplatz für die Mitspieler blockieren."
                }
            }
        }
        ABRISS -> {
            require(a.schienenpfad==null)
            val bau = aktuell(a.id)
            z.abrissSperre(bau)?.let { throw IllegalArgumentException(it) }
            k = k.copy(bauten=k.bauten-bau)
            if (!bauZurueckgenommen) reich(reich.copy(zugbuch=reich.zugbuch+a.copy(bau=bau.typ)))
            z = z.copy(rundeNullRestbestand=bestand+(s to (offen+(bau.typ to 1))))
        }
        VERWERFEN -> {
            val letzter = requireNotNull(eigene.lastOrNull()) { "Noch kein Gebäude gesetzt." }
            k=k.copy(bauten=k.bauten-letzter)
            z=z.copy(rundeNullRestbestand=bestand+(s to (offen+(letzter.typ to 1))))
        }
        ENDE -> {
            require(offen.isEmpty()) { "Setze zuerst alle sieben Startgebäude." }
            reich(reich.copy(zugbuch=emptyList()))
            val folge = z.spieler.getOrNull(z.spieler.indexOfFirst { it.id==s }+1)
            val naechster = folge?.id ?: z.spieler.first().id
            if (folge==null) {
                k=k.copy(reiche=k.reiche.mapValues { (_,r) -> r.copy(frei=mapOf(Fahrzeug.KUTSCHE to 3)) })
                z=z.copy(spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null)
            }
            z=z.copy(aktiverSpieler=naechster,zugStatus=ZugStatus(zug+1,naechster,ZugPhase.Zug))
        }
        else -> error("In Runde 0 ist nur die kostenlose Startaufstellung möglich.")
    }
}
