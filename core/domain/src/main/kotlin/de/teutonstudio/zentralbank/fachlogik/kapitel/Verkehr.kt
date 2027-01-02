package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.Serializable
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand

internal fun Kapitelstand.standortring(b: Bau) = von(b.besitzer).filter { ort ->
    ort.ecke!=null && (standard!=FIAT || ort.modern) && b.feld!=null && ort.ecke.ring(b.feld)<=ort.radius
}.maxWithOrNull(compareBy<Bau> { !it.imBau }.thenBy { it.modern }.thenBy { it.faktor(b) })

fun Kapitelstand.ringOrt(b: Bau): Bau? = standortring(b) ?: ritterring(b)?.standort

fun Kapitelstand.zugang(b: Bau): Bau? = when {
    b.zerstoert -> null
    b.ecke!=null -> b
    else -> standortring(b) ?: fahrten.firstOrNull { it.nach==b.id }?.let {
        handelsbruecken[it.von]?.standort ?: bau(it.von)
    }?.takeIf { it.modern || standard!=FIAT } ?: ritterring(b)?.standort
}

fun Bau.faktor(b: Bau): Int {
    val ring = ecke!!.ring(b.feld!!)
    return when {
        ring>=radius -> 1
        !modern -> 2
        typ==HAUPTBAHNHOF -> if(ring==1) 3 else 2
        else -> radius+1-ring
    }
}

fun Kapitelstand.prognose(grubenvorrat: Boolean = true) = bauten.filter { it.typ==GOLDMINE && !it.werksausfall }.sumOf { b ->
    val faktor = zugang(b)?.faktor(b) ?: if (grubenvorrat && !b.zerstoert) 1 else 0
    val leistung = faktor * b.goldVorOrt()
    (goldfeld(b)?.foerderung(leistung) ?: leistung).toLong()
}

internal val Fahrtziel.kutschenradius get() = if (this is Bau) radius else 1

private fun Fahrtziel.fehlendeReichweite(feld: KartenFeld) = (requireNotNull(ecke).ring(feld)-kutschenradius-5).coerceAtLeast(0)

fun Kapitelstand.fehlendeKutschenreichweite(b: Bau): Int? {
    val feld = b.feld ?: return null
    if (standard!=ROHSTOFF || zugang(b)!=null) return null
    val ritter=handelsbruecken.values.map { it.ritter }.filter { it.besitzer==b.besitzer }
    return (von(b.besitzer).filter { it.ecke!=null }+ritter).minOfOrNull { it.fehlendeReichweite(feld) }
}

fun Kapitelstand.feinde(a: SpielerId,b: SpielerId) = a!=b && kriege.any { it.beteiligt(a) && it.beteiligt(b) }
fun Kapitelstand.blockiert(ort: Bau) = truppen.any { t ->
    feinde(ort.besitzer,t.besitzer) && when (t.mittel) {
        PYROMANE -> false
        KRIEGSSCHIFF -> ort.hafen && t.kante?.let { ort.ecke==it.anfang || ort.ecke==it.ende }==true
        else -> t.ecke==ort.ecke
    }
}

fun Kapitelstand.netz(start: Bau): Set<Int> = netz(start, mitBaulagern=false)

internal fun Kapitelstand.streckeGesperrt(f: Fahrt, wer: SpielerId) = f.weg.isNotEmpty() && truppen.any { t ->
    feinde(t.besitzer,wer) && when (t.mittel) {
        PYROMANE -> false
        KRIEGSSCHIFF -> f.mittel in listOf(SEGELBOOT,FRACHTER) && t.kante in f.weg
        else -> f.weg.any { t.ecke==it.anfang || t.ecke==it.ende }
    }
}

/** Ein Neubau kann Waren aufnehmen und abgeben, aber noch keine Netze verbinden. */
internal fun Kapitelstand.netz(start: Bau, mitBaulagern: Boolean): Set<Int> {
    val erreichbar=mutableSetOf(start.id)
    var vorher: Int
    do {
        vorher=erreichbar.size
        for(f in fahrten) {
            if(f.mittel==KUTSCHE && standard==FIAT) continue
            // Ein Ritter vermittelt zu seinem Markt. Zuleitungen bleiben damit
            // am selben Ort, erst die Fahrt zum zweiten Markt verbindet Lager.
            val von=handelsbruecken[f.von]?.standort?.id ?: f.von
            val nach=handelsbruecken[f.nach]?.standort?.id ?: f.nach
            if (von==nach || von !in erreichbar && nach !in erreichbar) continue
            val a=bau(von)
            val b=bau(nach)
            if(b.ecke==null || a.besitzer!=start.besitzer || b.besitzer!=start.besitzer) continue
            // Die Kutsche kann zuletzt über Geländefelder ausweichen.
            if (a.imBau || b.imBau) {
                if (!mitBaulagern) continue
                if (a.imBau && a.id!=start.id && b.id !in erreichbar ||
                    b.imBau && b.id!=start.id && a.id !in erreichbar) continue
            }
            if(f.mittel==BAHN && (!a.modern || !b.modern || !a.versorgt || !b.versorgt)) continue
            if(f.mittel!=KUTSCHE && (blockiert(a) || blockiert(b) || streckeGesperrt(f,a.besitzer))) continue
            erreichbar+=a.id
            erreichbar+=b.id
        }
    } while (erreichbar.size!=vorher)
    return erreichbar
}

fun Spielkarte.strecke(start: KartenEcke, ziel: KartenEcke, via: List<KartenEcke> = emptyList(),
                       gesperrt: Set<KartenEcke> = emptySet()): List<KartenKante> {
    val weg=mutableListOf<KartenKante>()
    for ((von,nach) in (listOf(start)+via+ziel).zipWithNext()) {
        val prev=mutableMapOf(von to von)
        val offen=ArrayDeque(listOf(von))
        while(offen.isNotEmpty() && nach !in prev) {
            val e=offen.removeFirst()
            for(n in benachbarteEcken(e).sorted()) {
                if(n in prev || n in gesperrt || istSpezialfeldMittelpunkt(n)) continue
                val kante=KartenKante.zwischen(e,n)
                if(!istSchienenkante(kante) || istSpezialfeldInnenkante(kante)) continue
                prev[n]=e
                offen.add(n)
            }
        }
        require(nach in prev) { "Keine durchgehende Strecke." }
        var e=nach
        val teil=mutableListOf<KartenKante>()
        while(e!=von) {
            val v=prev.getValue(e)
            teil+=KartenKante.zwischen(v,e)
            e=v
        }
        weg+=teil.reversed()
    }
    return weg
}

internal fun Buchung.abstand(b: Bau) {
    val e=requireNotNull(b.ecke)
    // Beim Ausbau eines bestehenden Standorts bleibt sein Bauplatz erhalten.
    if (k.bauten.none { it.id==b.id && it.ecke==e }) pruefeBauplatz(ecke=e)
    require(angrenzendeFelder(e).any { it in welt.landNachPosition } && !welt.istSpezialfeldMittelpunkt(e))
    if(b.hafen) require(welt.kueste(e)) { "Nur an einer Küstenecke möglich." }
    for (x in k.bauten.filter { it.id!=b.id && it.ecke!=null }) {
        val vier=(b.typ==HAUPTBAHNHOF && (x.modern || x.schiene)) || (x.typ==HAUPTBAHNHOF && (b.modern || b.schiene))
        val min=if(vier) 4 else 3
        require(e.gitterAbstand(x.ecke!!)>=min) { "Mindestens $min Kanten Abstand erforderlich." }
    }
}

internal fun Buchung.ringe() {
    val beendet=k.fahrten.filter { f ->
        if (f.mittel!=KUTSCHE && f.mittel!=LKW) return@filter false
        val ziel=k.fahrtziel(f.nach) as? Bau ?: return@filter false
        ziel.feld!=null && (k.standortring(ziel)!=null || f.mittel==KUTSCHE && k.ritterring(ziel)!=null)
    }
    for(f in beendet) if(f.mittel==LKW || standard==ROHSTOFF) fuhrpark(f.mittel,1,k.bau(f.nach).besitzer)
    k=k.copy(fahrten=k.fahrten-beendet.toSet())
    reich(reich.copy(offen=reich.offen.filterTo(mutableSetOf()) { id -> eigene.any { it.id==id && k.ringOrt(it)==null } }))
}

/** Auch nach dem Umstieg auf Lkw oder Frachter behalten die übrigen Fahrzeuge
 * ihre Nummer. Alte Fahrten ohne Nummer belegen die ersten Lücken in Buchungsfolge. */
internal fun Kapitelstand.nummerierteFahrten(s: SpielerId, mittel: Fahrzeug): Map<Int,Fahrt> {
    val eigene = von(s).mapTo(hashSetOf()) { it.id }
    if (mittel==KUTSCHE) handelsbruecken.values.filter { it.ritter.besitzer==s }.mapTo(eigene) { it.ritter.id }
    val belegt = fahrten.filter { it.mittel==mittel && it.von in eigene }
    val nummern = mutableMapOf<Int,Fahrt>()
    for (fahrt in belegt) {
        val nr = fahrt.fahrzeugNr ?: continue
        require(nr>0 && nr !in nummern) { "Ungültige Fahrzeugnummer." }
        nummern[nr] = fahrt
    }
    var nr = 1
    for (fahrt in belegt) if (fahrt.fahrzeugNr==null) {
        while (nr in nummern) nr++
        nummern[nr] = fahrt
    }
    return nummern
}

/** Platz 1 steht an Index 0. Null bedeutet frei. */
fun Kapitelstand.fahrzeugplaetze(s: SpielerId, mittel: Fahrzeug): List<Fahrt?> {
    val nummern = nummerierteFahrten(s,mittel)
    val anzahl = nummern.size + (reiche[s]?.frei?.get(mittel) ?: 0)
    require(nummern.keys.all { it<=anzahl }) { "Ungültige Fahrzeugnummer." }
    return List(anzahl) { nummern[it+1] }
}

/** Die Fahrt kann von beiden verbundenen Standorten aus verwaltet werden. */
fun Fahrt.gegenstelle(ort: Int): Int? = when {
    von==ort -> nach
    nach==ort -> von
    else -> null
}

internal fun Buchung.fahrtBeenden(a: Auftrag, mittel: Fahrzeug) {
    require(standard==ROHSTOFF) { "Kutschen und Segelboote sind nur im Rohstoffstandard frei einsetzbar." }
    val ort = eigenesFahrtziel(a.id,mittel)
    val ziel = requireNotNull(k.fahrtziel(a.ziel)) { "Dieses Ziel gibt es nicht mehr." }
    require(ort.ecke!=null && (ort !is Bau || !ort.modern) && ort.id!=ziel.id)
    fun passt(fahrt: Fahrt) = fahrt.mittel==mittel && fahrt.gegenstelle(ort.id)==ziel.id
    val fahrt = requireNotNull(k.fahrten.singleOrNull(::passt)) {
        "Diese Verbindung besteht nicht mehr."
    }
    if (ziel.besitzer!=s) return trenneHandelslinien { f,_ -> f==fahrt }
    if (k.istZuleitung(fahrt)) return trenneHandelsbruecken(setOf(fahrt.nach))
    k = k.copy(fahrten=k.fahrten-fahrt,erinnerungen=k.erinnerungen.filterNot(::passt))
    fuhrpark(mittel,1)
}

private fun Buchung.eigenesFahrtziel(id: Int, mittel: Fahrzeug): Fahrtziel {
    if (mittel==KUTSCHE && standard==ROHSTOFF) {
        val ziel=k.fahrtziel(id)
        if (ziel is Truppe) {
            require(ziel.besitzer==s) { "Wähle einen eigenen Ritter." }
            return ziel
        }
    }
    return aktuell(id)
}

internal fun Buchung.verbinden(a: Auftrag) {
    val mittel=requireNotNull(a.fahrzeug)
    val ort=eigenesFahrtziel(a.id,mittel)
    val partnerziel=k.fahrtziel(a.ziel)?.takeIf { it.besitzer!=s }
    val ziel=partnerziel ?: eigenesFahrtziel(a.ziel,mittel)
    if (partnerziel!=null) k.pruefeHandelsziel(ort,ziel)
    val e=requireNotNull(ort.ecke)
    require(ort.id!=ziel.id)
    require(standard!=FIAT || ort is Bau && ort.modern)
    if (ort is Truppe) {
        require(ort.id in k.handelsbruecken) { "Verbinde den Ritter zuerst mit einem Marktplatz oder einem angeschlossenen Ritter." }
    }
    var weg=emptyList<KartenKante>()
    val ersatz: Fahrt?
    if(ziel is Bau && ziel.feld!=null) {
        ersatz=k.fahrten.firstOrNull { it.nach==ziel.id }
        require(k.standortring(ziel)==null && (mittel!=KUTSCHE || k.ritterring(ziel)==null)) { "Der Betrieb liegt bereits im Ertragsring." }
        if(standard==ROHSTOFF) {
            require(mittel==KUTSCHE && ersatz==null) { "Der Betrieb hat bereits eine Verbindung." }
            require(ort.fehlendeReichweite(ziel.feld)==0) { "Das Gebäude liegt mehr als fünf Kanten außerhalb des Ertragsrings." }
        } else {
            require(mittel==LKW && ort is Bau && ort.modern && ersatz?.mittel!=LKW)
            require(ziel.feld in lkwKosten(lkwLand(welt.gelaendefelder,welt.spezialfelder),e,listOf(ziel.feld))) { "Kein Landweg zum Ziel." }
            require(reich.offen.isEmpty() || ziel.id in reich.offen || standard==GOLDSTANDARD && ziel.erobert!=null) {
                "Stelle zuerst alle bisherigen Außenbetriebe auf Lkw um."
            }
            reich(reich.copy(offen=reich.offen-ziel.id))
        }
    } else {
        if (ort is Truppe || ziel is Truppe) {
            require(ziel.ecke!=e) { "Wähle ein Ziel auf einer anderen Ecke." }
            require(partnerziel!=null || k.handelsstandort(ort)?.id!=k.handelsstandort(ziel)?.id) {
                "Der Ritter ist bereits mit diesem Standort verbunden."
            }
        }
        val beideHaefen=ort is Bau && ziel is Bau && ort.hafen && ziel.hafen
        val vorhanden = k.fahrten.filter { it.gegenstelle(ort.id)==ziel.id }
        // Beim Umstieg auf einen Frachter bleibt die parallele Kutsche erhalten.
        ersatz = if (mittel==FRACHTER) vorhanden.singleOrNull { it.mittel==SEGELBOOT } else null
        val parallel = when (mittel) {
            KUTSCHE -> SEGELBOOT
            SEGELBOOT -> KUTSCHE
            FRACHTER -> if (ersatz!=null) KUTSCHE else null
            else -> null
        }
        require(vorhanden.all { it==ersatz || beideHaefen && it.mittel==parallel }) {
            "Die Standorte sind bereits verbunden."
        }
        val end=requireNotNull(ziel.ecke)
        if (mittel==KUTSCHE) {
            require(standard==ROHSTOFF) { "Kutschen sind nur im Rohstoffstandard frei einsetzbar." }
            require(e.gitterAbstand(end)<=ort.kutschenradius+ziel.kutschenradius+5) {
                if (beideHaefen) "Außer Reichweite. Ein Segelboot fährt bei durchgehendem Seeweg beliebig weit."
                else "Die Standorte liegen für eine Kutsche zu weit auseinander."
            }
            if (partnerziel!=null) require(k.kutschenabschnitt(welt,ort,ziel)) {
                "Kein freier Landweg zum Handelspartner."
            }
        } else {
            require(ort is Bau && ziel is Bau && beideHaefen && (mittel==SEGELBOOT && standard==ROHSTOFF ||
                mittel==FRACHTER && ort.modern && ziel.modern))
            weg=requireNotNull(welt.kuerzesterWasserweg(e,end)) {
                if (mittel==SEGELBOOT) "Zwischen diesen Stegen gibt es keinen durchgehenden Seeweg." else "Kein Seeweg."
            }
        }
    }
    if (a.fahrzeugNr!=null) {
        require(mittel==KUTSCHE || mittel==SEGELBOOT)
        val plaetze = k.fahrzeugplaetze(s,mittel)
        require(a.fahrzeugNr in 1..plaetze.size && plaetze[a.fahrzeugNr-1]==null) {
            "Dieses Fahrzeug ist nicht mehr frei."
        }
    }
    fuhrpark(mittel,-1)
    val f=Fahrt(ort.id,ziel.id,mittel,weg,a.fahrzeugNr)
    val historisch=if(partnerziel==null && ort is Bau && ziel is Bau && (mittel==KUTSCHE || mittel==SEGELBOOT))
        (k.erinnerungen+f).distinct() else k.erinnerungen
    k=k.copy(fahrten=k.fahrten.filterNot { it==ersatz }+f,erinnerungen=historisch)
    if (ziel is Truppe && partnerziel==null) ringe()
}

