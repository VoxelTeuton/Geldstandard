package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

/** Die erste erreichte Zielecke hat die kleinste Kantenzahl. Gleichstände bleiben deterministisch. */
fun Spielkarte.kutschenweg(start: KartenEcke, ziel: Fahrtziel, gesperrt: Set<KartenEcke>): List<KartenKante> {
    val enden = ziel.ecke?.let { setOf(it) } ?: requireNotNull(ziel.feld).ecken().toSet()
    val davor = mutableMapOf(start to start)
    val offen = ArrayDeque(listOf(start))
    while (offen.isNotEmpty()) {
        val e = offen.removeFirst()
        if (e in enden) {
            val weg = mutableListOf<KartenKante>()
            var ort = e
            while (ort!=start) {
                val von = davor.getValue(ort)
                weg += KartenKante.zwischen(von,ort)
                ort = von
            }
            return weg.asReversed()
        }
        for (n in benachbarteEcken(e).sorted()) {
            if (n in davor || n in gesperrt || istSpezialfeldMittelpunkt(n)) continue
            val kante = KartenKante.zwischen(e,n)
            if (istSpezialfeldInnenkante(kante) || angrenzendeFelder(kante).none { it in landNachPosition }) continue
            davor[n] = e
            offen.add(n)
        }
    }
    return emptyList()
}


fun Kapitelstand.kutschenpfad(welt: Spielkarte, f: Fahrt): List<KartenKante> {
    val von=fahrtziel(f.von) ?: return emptyList()
    val ziel=fahrtziel(f.nach) ?: return emptyList()
    if (ziel.zerstoert || von.zerstoert) return emptyList()
    val handel=von.besitzer!=ziel.besitzer
    if (handel && !handelspartner(von.besitzer,ziel.besitzer)) return emptyList()
    val gesperrt=truppen.filter { feinde(it.besitzer,von.besitzer) || handel && feinde(it.besitzer,ziel.besitzer) }
        .mapTo(hashSetOf()) { it.ecke }
    return welt.kutschenweg(requireNotNull(von.ecke),ziel,gesperrt)
}

private fun Kapitelstand.frei(f: Fahrt): Boolean {
    val von=bau(f.von)
    val nach=bau(f.nach)
    return !von.zerstoert && !nach.zerstoert && von.besitzer==nach.besitzer &&
        !blockiert(von) && !blockiert(nach) && truppen.none { t ->
            feinde(von.besitzer,t.besitzer) && when (t.mittel) {
                PYROMANE -> false
                KRIEGSSCHIFF -> t.kante in f.weg
                else -> f.weg.any { t.ecke==it.anfang || t.ecke==it.ende }
            }
        }
}

/** Gebaute Brücken und aktive Linien, ohne die dekorativen Fahrten früherer Kapitel. */
internal class Marschwege(private val welt: Spielkarte, k: Kapitelstand, val mittel: Fahrzeug,
                          val besitzer: SpielerId, private val neu: Boolean=true) {
    private val bruecken=if (neu && mittel==RITTER) k.schienen().keys else emptySet()
    private val linien=buildSet {
        if (neu && (mittel==RITTER || mittel==PYROMANE)) for (fahrt in k.fahrten) {
            if (mittel==PYROMANE && (k.fahrtziel(fahrt.von)?.besitzer!=besitzer ||
                    k.fahrtziel(fahrt.nach)?.besitzer!=besitzer)) continue
            when {
                fahrt.mittel==SEGELBOOT && k.frei(fahrt) -> addAll(fahrt.weg)
                fahrt.mittel==KUTSCHE && mittel==PYROMANE && k.standard!=Standard.FIAT ->
                    addAll(k.kutschenpfad(welt,fahrt))
            }
        }
    }
    val mitFreifahrt=mittel==PYROMANE && linien.isNotEmpty()

    fun begehbar(kante: KartenKante): Boolean = when {
        kante in linien || kante in bruecken -> true
        !welt.istSchienenkante(kante) -> false
        neu && mittel==RITTER -> angrenzendeFelder(kante).any { it in welt.landNachPosition }
        else -> true
    }

    fun kosten(kante: KartenKante) = if (mitFreifahrt && kante in linien) 0 else 1

    fun bedarf(t: Truppe, a: Auftrag): Int {
        if (neu && a.ziel>0 && a.ecke==t.ecke && a.via.isEmpty()) return 0
        if (!mitFreifahrt) return a.marschbedarf
        val weg=listOf(t.ecke)+a.via+requireNotNull(a.ecke)
        return weg.zipWithNext { x,y -> kosten(KartenKante.zwischen(x,y)) }.sum()
    }
}

/** Eine kostenlose Teilstrecke ist auch ohne Nahrung erreichbar. */
fun SpielZustand.bezahlbareSchritte(t: Truppe, weg: List<KartenEcke>, budget: Int): Int {
    val netz=Marschwege(requireNotNull(karte),requireNotNull(kapitel),t.mittel,t.besitzer)
    var rest=budget.coerceAtLeast(0)
    var von=t.ecke
    for ((i,nach) in weg.withIndex()) {
        rest-=netz.kosten(KartenKante.zwischen(von,nach))
        if (rest<0) return i
        von=nach
    }
    return weg.size
}

/** Reichweite pro Gegner und Einheitentyp, jeweils für einen möglichen Angriff.
 * Die Vorräte werden nicht auf mehrere Angriffe verteilt. Auch eine neu aufgestellte
 * Einheit kann im selben Zug marschieren. Kriegsschiffe greifen keine Felder an. */
fun SpielZustand.bedrohteEcken(ich: SpielerId): Set<KartenEcke> {
    val k=requireNotNull(kapitel)
    val gegner=k.gegner(ich)
    if (gegner.isEmpty()) return emptySet()
    val welt=requireNotNull(karte)
    val gefahr=mutableSetOf<KartenEcke>()
    for (wer in gegner) {
        val lager=spieler.firstOrNull { it.id==wer }?.rohstoffe.orEmpty()
        val bauten=k.von(wer)
        fun frei(w: Rohstoff)=(lager.getOrDefault(w,0)-bauten.sumOf { if (it.zerstoert) it.bestand(w) else 0 }).coerceAtLeast(0)
        val sperren=k.truppen.filter { it.mittel!=KRIEGSSCHIFF && k.feinde(wer,it.besitzer) }.mapTo(hashSetOf()) { it.ecke }
        for (typ in listOf(RITTER,PANZER,PYROMANE)) {
            val truppen=k.truppen.filter { it.besitzer==wer && it.mittel==typ }
            val kosten=typ.truppenkosten
            val werben=typ in k.truppentypen && kosten.all { (w,n) -> frei(w)>=n }
            if (truppen.isEmpty() && !werben) continue
            val wege=Marschwege(welt,k,typ,wer)
            val ware=if (typ==PANZER) Rohstoff.DIESEL else Rohstoff.NAHRUNG
            val budget=frei(ware)
            val rest=mutableMapOf<KartenEcke,Int>()
            val offen=ArrayDeque<KartenEcke>()
            fun eintragen(e: KartenEcke, vorrat: Int) {
                if (vorrat<=rest.getOrDefault(e,-1)) return
                rest[e]=vorrat
                // Auf einer gegnerischen Wache endet der Marsch mit einem Gefecht.
                if (e !in sperren) offen.addLast(e)
            }
            // Eine Kante Puffer für Nachschub bis zum nächsten Zug.
            for (t in truppen) eintragen(t.ecke,maxOf(1,budget))
            if (werben) for (ort in bauten.filter { typ in k.truppentypenAm(it) }) {
                val start=requireNotNull(ort.ecke)
                for (e in benachbarteEcken(start)) if (e !in sperren && wege.begehbar(KartenKante.zwischen(start,e)))
                    eintragen(e,budget-kosten.getValue(ware))
            }
            while (offen.isNotEmpty()) {
                val e=offen.removeFirst()
                for (nach in benachbarteEcken(e)) {
                    val kante=KartenKante.zwischen(e,nach)
                    if (wege.begehbar(kante)) eintragen(nach,rest.getValue(e)-wege.kosten(kante))
                }
            }
            gefahr+=rest.keys
        }
    }
    return gefahr
}
