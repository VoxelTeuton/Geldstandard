package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.KUTSCHE
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.GOLDMINE

/** Bau und Anfahrt nur zusammen buchen. Die fertige Grube kann am Standort
 * eine zusätzliche Betreuungsstufe auslösen. Verborgene Vorräte bleiben unbekannt. */
private fun SpielSitzung.grubenplan(sicht: SpielZustand, id: Int, plan: List<Auftrag>): Boolean {
    var probe=sicht
    try {
        for (a in plan) probe=KapitelRegeln.schritt(probe,probe.auftrag(a)).zustand
    } catch (_: IllegalArgumentException) {
        return false
    }
    val k=requireNotNull(probe.kapitel)
    val grube=k.bau(id)
    val fertig=if (grube.imBau) k.copy(bauten=k.bauten.map { if (it.id==id) it.copy(imBau=false) else it }) else k
    val ort=fertig.zugang(fertig.bau(id)) ?: return false
    if (ort.imBau || grube.imBau && !ort.versorgt) return false
    val bilanz=probe.copy(kapitel=fertig).kapitelZugplan()
    if (bilanz.versorgung[ort.id]!=true || bilanz.hinweis!=null) return false
    return aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess
}

internal fun SpielSitzung.baueErsatzmine(ich: SpielerId, felder: List<KartenFeld>): Boolean {
    val sicht=zustand.kapitelsicht(ich)
    val k=requireNotNull(sicht.kapitel)
    val orte=k.von(ich).filter { it.ecke!=null && !it.imBau && it.versorgt }
    val bruecken=k.handelsbruecken.values.filter { it.standort in orte }.map { it.ritter }
    val (nah,fern)=felder.partition { k.ringOrt(Bau(k.nummer,ich,GOLDMINE,feld=it))!=null }
    for (feld in nah) {
        if (grubenplan(sicht,k.nummer,listOf(Auftrag(BAU,feld=feld,bau=GOLDMINE)))) return true
    }
    val zubringer=orte+bruecken
    for (feld in fern) for (ort in zubringer) {
        if (ort.ecke!!.ring(feld)>ort.kutschenReichweite) continue
        val bau=k.neubau(k.nummer,ich,GOLDMINE,feld=feld)
        if (grubenplan(sicht,bau.id,k.betriebMitAnschluss(bau,ort))) return true
    }
    return false
}

/** Nach zwei Runden ohne Förderung zuerst die Kutsche umlenken oder das Netz
 * verbinden. Noch abzuholendes Gold und vorübergehende Ausfälle schützen. */
internal fun SpielSitzung.pruefeStillgelegteGruben(ich: SpielerId) {
    for (grube in requireNotNull(zustand.kapitel).von(ich)) {
        if (grube.typ!=GOLDMINE || grube.imBau || grube.zerstoert || grube.werksausfall || grube.pausiert) continue
        val sicht=zustand.kapitelsicht(ich)
        val k=requireNotNull(sicht.kapitel)
        val ort=k.zugang(grube) ?: continue
        if (ort.versorgt || ort.imBau || k.goldfeld(grube)?.erschoepft!=false) continue
        val bilanz=sicht.kapitelZugplan()
        if (bilanz.versorgung[ort.id]!=false || bilanz.hinweis!=null) continue
        val fahrt=k.fahrten.firstOrNull { it.nach==grube.id && it.mittel==KUTSCHE }
        val netz=k.netz(ort)
        val alternativen=k.von(ich).filter { it.ecke!=null && it.versorgt && !it.imBau }
        val gerettet=alternativen.any { ziel ->
            if (fahrt!=null && grubenplan(sicht,grube.id,listOf(
                Auftrag(KUTSCHENFAHRT_BEENDEN,fahrt.von,grube.id),
                Auftrag(VERBINDEN,ziel.id,grube.id,fahrzeug=KUTSCHE)))) return@any true
            if (ziel.id in netz) return@any false
            val plan=buildList {
                if (k.reiche.getValue(ich).frei.getOrDefault(KUTSCHE,0)==0) add(Auftrag(FUHRPARK,fahrzeug=KUTSCHE))
                add(Auftrag(VERBINDEN,ziel.id,ort.id,fahrzeug=KUTSCHE))
            }
            grubenplan(sicht,grube.id,plan)
        }
        if (gerettet || grube.grubengold>0 || k.reiche.getValue(ich).goldmeldungen.any { it.grube==grube.id }) continue
        aktionAnwenden(zustand.auftrag(Auftrag(ABRISS,grube.id,bestaetigt=true)))
    }
}
