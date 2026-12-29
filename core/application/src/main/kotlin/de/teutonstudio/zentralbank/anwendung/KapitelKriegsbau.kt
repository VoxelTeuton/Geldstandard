package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.DIESEL

internal fun KartenFeld.sicherVor(gefahr: Set<KartenEcke>) = gefahr.isEmpty() || ecken().none { it in gefahr }

/** Eine ausgefallene Produktionskette wieder in Gang bringen. Die Ruine und ihr
 * gesperrter Inhalt bleiben bis zum Frieden erhalten. Ein laufender Ersatz genügt. */
internal fun SpielSitzung.kriegsersatz(ich: SpielerId, gefahr: Set<KartenEcke>, bestand: (Rohstoff)->Int): Boolean {
    val sicht=zustand.kapitelsicht(ich)
    val k=requireNotNull(sicht.kapitel)
    val welt=requireNotNull(sicht.karte)
    val eigene=k.von(ich)
    val orte=eigene.filter { it.ecke!=null && it.versorgt && !it.imBau && !k.blockiert(it) &&
        (k.standard==Standard.ROHSTOFF || it.modern) }
    if (orte.isEmpty()) return false
    val fehlt=eigene.filter { it.zerstoert && it.feld!=null }.map { it.typ }.distinct()
        .filter { t -> k.betriebFreigegeben(t) && eigene.none { it.typ==t && !it.zerstoert &&
            (it.imBau || k.zugang(it) in orte) && k.goldfeld(it)?.erschoepft!=true } }
        .sortedByDescending { it in listOf(ACKERBAU,BRAUEREI,FOERSTER,VIEHHOF,METZGER,EISENMINE,STAHLFABRIK,RAFFINERIE) }
    if (fehlt.isEmpty()) return false
    val belegt=k.belegteBaufelder(ich)
    val alt=k.standard==Standard.ROHSTOFF
    val mittel=if (alt) KUTSCHE else LKW
    val kaufen=k.reiche.getValue(ich).frei.getOrDefault(mittel,0)==0
    val land by lazy { lkwLand(welt.gelaendefelder,welt.spezialfelder) }
    val felder=orte.flatMap { KartenHexagon(requireNotNull(it.ecke),it.kutschenReichweite).felder() }
        .distinct().filter { it !in belegt && it in welt.landNachPosition && it.sicherVor(gefahr) }
    for (typ in fehlt) {
        val kosten=k.neubau(k.nummer,ich,typ).baukosten()
        if (kosten.any { (w,n) -> bestand(w)<n }) continue
        if (alt && k.goldwechselNaht) {
            // Ersatz auf einem Außenfeld kann schon im nächsten Kapitel
            // abgeschnitten sein. Die Zentrale und ihre Kohlequelle sichern.
            val markt=orte.firstOrNull { !it.hafen } ?: return false
            val vorrat=markt.hauptbahnhofKosten
            if (vorrat.any { (w,n) -> bestand(w)<n+SYNTHETIK_KOHLEWERK.kosten.getValue(w)+kosten.getOrDefault(w,0) })
                continue
        }
        val kandidaten=felder.filter { welt.geeignet(typ,it) && (typ!=GOLDMINE || !k.goldErschoepft(it)) }
        val innen=kandidaten.map { k.neubau(k.nummer,ich,typ,feld=it) }.filter { k.ringOrt(it) in orte }
            .sortedWith(compareBy<Bau> { k.ringOrt(it)?.ecke in gefahr }
                .thenBy { typ.benoetigtesVorkommen==null && welt.vorkommenAn(requireNotNull(it.feld))!=null }
                .thenByDescending { k.laufzahl(it) })
        for (bau in innen) if (aktionAnwenden(zustand.auftrag(Auftrag(BAU,bau=typ,feld=bau.feld))).isSuccess) return true
        if (kaufen && mittel.fuhrparkkosten.any { (w,n) -> bestand(w)<n+kosten.getOrDefault(w,0) }) continue
        val aussen=kandidaten.filter { k.ringOrt(k.neubau(k.nummer,ich,typ,feld=it))==null }
        if (aussen.isEmpty()) continue
        for (ort in orte.sortedBy { it.ecke in gefahr }) {
            val e=requireNotNull(ort.ecke)
            val wege=if (alt) aussen.associateWith { e.ring(it) }.filterValues { it<=ort.kutschenReichweite }
                else lkwKosten(land,e,aussen).filterValues { it<=bestand(DIESEL)/3 }
            for (feld in wege.keys.sortedBy { wege.getValue(it) }) {
                val bau=k.neubau(k.nummer,ich,typ,feld=feld)
                if (alt && k.copy(bauten=k.bauten+bau).kutschenpfad(welt,Fahrt(ort.id,bau.id,KUTSCHE)).isEmpty()) continue
                val plan=buildList {
                    add(Auftrag(BAU,bau=typ,feld=feld))
                    if (kaufen) add(Auftrag(FUHRPARK,fahrzeug=mittel))
                    add(Auftrag(VERBINDEN,ort.id,bau.id,fahrzeug=mittel))
                }
                if (aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess) return true
            }
        }
    }
    return false
}
