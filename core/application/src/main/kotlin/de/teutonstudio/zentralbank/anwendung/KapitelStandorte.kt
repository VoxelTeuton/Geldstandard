package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.KUTSCHE
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

/** Früh ausweichen, solange der Nachbarmarkt noch keinen Viererring hat. */
internal fun SpielSitzung.marktFreistellen(markt: Bau) {
    val ich=markt.besitzer
    val k=requireNotNull(zustand.kapitel)
    val nachbarn=k.bauten.filter { it.ecke!=null && !it.hafen && it.id!=markt.id }
    fun eng(e: KartenEcke)=nachbarn.any { e.gitterAbstand(requireNotNull(it.ecke))<4 }
    val start=requireNotNull(markt.ecke)
    if (!eng(start)) return
    val sicht=zustand.kapitelsicht(ich)
    val anschluesse=k.von(ich).filter { it.feld!=null && k.zugang(it)?.id==markt.id }
    for (ziel in benachbarteEcken(start)) {
        if (eng(ziel)) continue
        val auftrag=Auftrag(UMZUG,markt.id,ecke=ziel)
        val probe=try {
            KapitelRegeln.schritt(sicht,sicht.auftrag(auftrag)).zustand
        } catch (_: IllegalArgumentException) {
            continue
        }
        val neu=requireNotNull(probe.kapitel)
        if (anschluesse.any { neu.zugang(it)==null }) continue
        val bilanz=probe.kapitelZugplan()
        if (bilanz.versorgung[markt.id]==true && aktionAnwenden(zustand.auftrag(auftrag)).isSuccess) return
    }
}

/** Erst den Umbau samt Versorgungskette finanzieren, dann bei Holzmangel den Schreiner pausieren. */
internal fun SpielZustand.stammEngpass(markt: Bau, bretter: Int): Set<Int> {
    val k=requireNotNull(kapitel)
    val umbaukosten=markt.hauptbahnhofKosten.getValue(BRETTER)+3*umbau.getValue(BRETTER)
    val kohlewerk=if (k.von(markt.besitzer).any { it.typ==KOHLEMINE }) 0 else SYNTHETIK_KOHLEWERK.kosten.getValue(BRETTER)
    if (bretter<umbaukosten+kohlewerk || k.von(markt.besitzer).none { it.hafen }) return emptySet()
    return kapitelZugplan().engpaesse
        .filter { l -> l.ware==STAMM && l.runden==0 && l.standorte.any { k.bau(it).hafen } }
        .flatMap { k.netz(k.bau(it.standorte.first())) }.toSet()
}

/** Pro Netz genau eine Runde Holz schützen, auch wenn es auf mehrere Lager verteilt ist. */
internal fun Kapitelstand.stammreserve(ich: SpielerId): Map<Int,Int> {
    val eigene=von(ich)
    val reserve=mutableMapOf<Int,Int>()
    val besucht=mutableSetOf<Int>()
    for (steg in eigene.filter { it.hafen && !it.modern }) {
        if (steg.id in besucht) continue
        val netz=netz(steg)
        besucht+=netz
        var bedarf=eigene.filter { it.id in netz && it.ecke!=null }.sumOf { it.fixkosten().getOrDefault(STAMM,0) }
        for (lager in eigene.filter { it.platz>0 && !it.zerstoert && zugang(it)?.id in netz }) {
            val halten=minOf(bedarf,lager.bestand(STAMM))
            reserve[lager.id]=halten
            bedarf-=halten
        }
    }
    return reserve
}

/** Steg und Zubringer gemeinsam buchen. Eine abgelehnte Ecke verbraucht kein Baumaterial. */
internal fun SpielSitzung.stegAnschliessen(markt: Bau): Boolean {
    val k=requireNotNull(zustand.kapitel)
    val welt=requireNotNull(zustand.karte)
    val ich=markt.besitzer
    val start=requireNotNull(markt.ecke)
    val kutsche=k.reiche.getValue(ich).frei.getOrDefault(KUTSCHE,0)==0
    val steg=Bau(k.nummer,ich,HAFEN)
    val kosten=steg.baukosten().getValue(BRETTER)+if (kutsche) KUTSCHE.fuhrparkkosten.getValue(BRETTER) else 0
    val bretter=zustand.spieler.first { it.id==ich }.rohstoffe.getOrDefault(BRETTER,0)
    if (bretter<kosten) return false
    // Ohne Holzüberschuss können fehlende Bretter für den Hauptbahnhof nicht nachwachsen.
    if (bretter-kosten<markt.hauptbahnhofKosten.getValue(BRETTER)) {
        val netz=k.netz(markt)
        val holz=k.von(ich).filter { it.typ==FOERSTER && !it.pausiert && k.zugang(it)?.id in netz }.sumOf { k.laufzahl(it) }
        if (holz<=markt.fixkosten().getOrDefault(STAMM,0)) return false
    }
    val radius=markt.radius+steg.radius+5
    val ecken=KartenHexagon(start,radius).felder().asSequence().flatMap { it.ecken() }.distinct()
        .filter { e -> start.gitterAbstand(e) in 4L..radius.toLong() && welt.kueste(e) &&
            k.ringsperre(ich,ecke=e)==null && k.bauten.none { it.ecke?.gitterAbstand(e) in 0L..2L } }
        .sortedBy { start.gitterAbstand(it) }
    // Für die spätere Bahn muss es einen Weg außerhalb fremder Ertragsringe geben.
    val gesperrt=k.bauten.asSequence().filter { it.besitzer!=ich && it.ecke!=null }
        .flatMap { KartenHexagon(requireNotNull(it.ecke),it.radius).felder() }.flatMap { it.ecken() }.toSet()
    val kueste=ecken.toList()
    val erreichbar=kueste.firstOrNull { ziel ->
        ziel !in gesperrt && try {
            welt.strecke(start,ziel,gesperrt=gesperrt).isNotEmpty()
        } catch (_: IllegalArgumentException) {
            false
        }
    }
    for (ecke in listOfNotNull(erreichbar)+kueste.filterNot { it==erreichbar }) {
        val plan=buildList {
            add(Auftrag(BAU,ecke=ecke,bau=HAFEN))
            if (kutsche) add(Auftrag(FUHRPARK,fahrzeug=KUTSCHE))
            add(Auftrag(VERBINDEN,markt.id,steg.id,fahrzeug=KUTSCHE))
        }
        if (aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess) return true
    }
    return false
}

/** Ein Marktplatz darf bei einem Abstandskonflikt vor dem Ausbau eine Ecke weiterziehen. */
internal fun SpielSitzung.hauptbahnhofPlanen(ich: SpielerId): Boolean {
    val sicht=zustand.kapitelsicht(ich)
    val k=requireNotNull(sicht.kapitel)
    val eigene=k.von(ich)
    val maerkte=eigene.filter { it.ecke!=null && !it.modern && !it.hafen &&
        (!k.reiche.getValue(ich).brauchtGross || it.gross) }.sortedByDescending { it.gross }
    // Nach der Reform zählen nur noch Betriebe im künftigen Ring. Besonders
    // nach einem Krieg kann der Außenmarkt die bessere Zentrale sein.
    if (maerkte.isEmpty()) return false
    val holzknapp=k.lager(ich,null).sumOf { it.bestand(BRETTER) }<
        maerkte.minOf { it.hauptbahnhofKosten.getValue(BRETTER) }+SYNTHETIK_KOHLEWERK.kosten.getValue(BRETTER)
    val belegt=k.belegteBaufelder(ich)
    val welt=requireNotNull(sicht.karte)
    fun eigenversorgung(markt: Bau): Int {
        val hbf=markt.copy(typ=HAUPTBAHNHOF,modern=true)
        val ort=requireNotNull(hbf.ecke)
        val werke=eigene.filter { b -> !b.zerstoert && b.feld?.let { ort.ring(it)<=hbf.radius }==true }
            .map { it.typ }.toSet()
        val nahrung=ACKERBAU in werke && (BRAUEREI in werke || WINDMUEHLE in werke && BAECKER in werke) ||
            METZGER in werke && (VIEHHOF in werke || ANGLER in werke)
        // Bei knappen Brettern ist kein neues Kohlewerk finanzierbar.
        val kohle=KOHLEMINE in werke || FOERSTER in werke && KartenHexagon(ort,hbf.radius-1).felder().any {
            it !in belegt && welt.geeignet(SYNTHETIK_KOHLEWERK,it)
        }
        if (nahrung && kohle) return 3
        if (nahrung && FOERSTER in werke) return 2
        return if (KOHLEMINE in werke || holzknapp && SCHREINER in werke && FOERSTER in werke) 1 else 0
    }
    // Ein Umzug kann auch den Ertrag des Schreiners erhöhen und dadurch
    // noch im selben Zug die fehlenden Bretter für den Umbau liefern.
    data class Standort(val markt: Bau,val ziel: KartenEcke,val versorgung: Int)
    val ziele=maerkte.flatMap { markt ->
        val ort=requireNotNull(markt.ecke)
        (listOf(ort)+benachbarteEcken(ort)).map { e -> Standort(markt,e,eigenversorgung(markt.copy(ecke=e))) }
    }.sortedWith(compareByDescending<Standort> { it.versorgung }.thenBy { it.markt.ecke!=it.ziel })
    for ((markt,ziel) in ziele) {
        val plan=sicht.ausbauplan(markt,ziel) ?: continue
        if (aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess) return true
    }
    return false
}

/** Auf sehr engen Karten liefert der vierte Ring nur zwei Kohle. Einen
 * entbehrlichen Betrieb nur zusammen mit einem gesicherten Neubau ersetzen. */
internal fun SpielSitzung.platzFuerKohlewerk(hbf: Bau) {
    val k=requireNotNull(zustand.kapitel)
    val ich=hbf.besitzer
    val welt=requireNotNull(zustand.karte)
    val ort=requireNotNull(hbf.ecke)
    val belegt=k.belegteBaufelder(ich)
    fun geeignet(f: KartenFeld)=ort.ring(f)<hbf.radius && welt.geeignet(SYNTHETIK_KOHLEWERK,f)
    if (KartenHexagon(ort,hbf.radius-1).felder().any { it !in belegt && geeignet(it) }) return
    val lokal=k.von(ich).filter { k.ringOrt(it)?.id==hbf.id && !it.zerstoert }
    if (lokal.none { it.typ==FOERSTER }) return
    val ersetzbar=lokal.filter { b -> when (b.typ) {
        WINDMUEHLE -> lokal.none { it.typ==BAECKER }
        FOERSTER -> lokal.any { it.typ==FOERSTER && it.id!=b.id && k.laufzahl(it)>=3 }
        ANGLER -> lokal.any { it.typ==VIEHHOF } && lokal.any { it.typ==BRAUEREI }
        else -> false
    } }
    val vorher=zustand.kapitelZugplan()
    for (alt in ersetzbar.sortedBy { k.laufzahl(it) }) {
        val feld=requireNotNull(alt.feld)
        if (!geeignet(feld) || k.ringsperre(ich,feld)!=null) continue
        val plan=listOf(Auftrag(ABRISS,alt.id,bestaetigt=true),Auftrag(BAU,feld=feld,bau=SYNTHETIK_KOHLEWERK))
        val probe=try { plan.fold(zustand) { z,a -> KapitelRegeln.schritt(z,z.auftrag(a)).zustand } }
            catch (_: IllegalArgumentException) { continue }
        val nachher=probe.kapitelZugplan()
        if (nachher.hinweis!=null || nachher.versorgung[hbf.id]!=true ||
            vorher.versorgung.any { (id,ok) -> ok && nachher.versorgung[id]!=true }) continue
        if (aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess) return
    }
}

private fun SpielZustand.ausbauplan(markt: Bau, ziel: KartenEcke): List<Auftrag>? {
    var probe=this
    val plan=mutableListOf<Auftrag>()
    fun versuche(a: Auftrag): Boolean {
        try {
            probe=KapitelRegeln.schritt(probe,probe.auftrag(a)).zustand
        } catch (_: IllegalArgumentException) {
            return false
        }
        plan+=a
        return true
    }
    if (ziel!=markt.ecke && !versuche(Auftrag(UMZUG,markt.id,ecke=ziel))) return null
    if (!versuche(Auftrag(RENOVIEREN,markt.id))) return null
    val ich=markt.besitzer
    val k=requireNotNull(probe.kapitel)
    val netz=k.netz(k.bau(markt.id))
    val betriebe=k.von(ich).filter { it.feld!=null && k.zugang(it)?.id in netz && !it.zerstoert }
    fun versorgt(): Boolean {
        val bilanz=probe.kapitelZugplan()
        return bilanz.hinweis==null && bilanz.versorgung[markt.id]==true
    }
    if (versorgt()) return plan
    // Eigenversorgung nutzt auch Erträge desselben Zuges.
    for (typ in listOf(ACKERBAU,BRAUEREI,FOERSTER,KOHLEMINE)) {
        betriebe.firstOrNull { it.typ==typ && !it.modern }?.let { versuche(Auftrag(RENOVIEREN,it.id)) }
    }
    if (versorgt()) return plan
    if (betriebe.none { it.typ==SYNTHETIK_KOHLEWERK }) {
        val welt=requireNotNull(karte)
        val belegt=k.belegteBaufelder(ich)
        val gefahr=probe.bedrohteEcken(ich)
        val feld=KartenHexagon(ziel,3).felder().filter {
            it !in belegt && it.sicherVor(gefahr) && it in welt.landNachPosition && welt.geeignet(SYNTHETIK_KOHLEWERK,it)
        }.minByOrNull { ziel.ring(it) }
        if (feld!=null && versuche(Auftrag(BAU,feld=feld,bau=SYNTHETIK_KOHLEWERK)) && versorgt()) return plan
    }
    return null
}
