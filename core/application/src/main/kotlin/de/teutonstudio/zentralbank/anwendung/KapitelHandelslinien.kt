package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.ROHSTOFF
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

private data class Handelsweg(val von: Fahrtziel, val nach: Fahrtziel, val mittel: Fahrzeug, val abstand: Long)

/** Eine echte Linie spart laufende Standortkosten. Der Vertrag allein spart nichts.
 * Zuerst angenommene Bündnisse nutzen, dann höchstens ein neues Angebot machen. */
internal fun SpielSitzung.handelsliniePlanen(ich: SpielerId, bestand: (Rohstoff)->Int) {
    val z=zustand
    val k=requireNotNull(z.kapitel)
    val welt=requireNotNull(z.karte)
    val alt=k.standard==ROHSTOFF
    val anfragen=z.rundenzähler%5==0 && k.gegner(ich).isEmpty() && k.von(ich).none { it.zerstoert } &&
        k.vertraege.none { it.von==ich && it.art==HANDELSBUENDNIS }
    if (!anfragen && k.handelspartner(ich).isEmpty()) return
    val kosten=k.standortkosten(ich,marktpreise=z.marktpreise,welt=welt)
    val orte=k.bauten.filter { it.ecke!=null && it.versorgt && !it.imBau && !it.zerstoert && !k.blockiert(it) }
    val ziele=if (alt) orte+k.handelsbruecken.values.filter { it.standort in orte }.map { it.ritter } else orte
    val eigene=ziele.filter { it.besitzer==ich && kosten[k.handelsstandort(it)?.id]?.handelsrabatt?.isEmpty()==true }
    if (eigene.isEmpty()) return
    val partner=ziele.filter { it.besitzer!=ich }.groupBy { it.besitzer }.filterKeys { p ->
        !k.feinde(ich,p) && p !in z.ausgeschiedeneSpieler && z.handelsboykott(ich,p)==null &&
            (k.handelspartner(ich,p) || anfragen && k.vertragsoptionen(ich,p).any { it.vorgang==HANDELSBUENDNIS })
    }
    val wege=buildList {
        for (a in eigene) for (b in partner.values.flatten()) {
            val abstand=requireNotNull(a.ecke).gitterAbstand(requireNotNull(b.ecke))
            if (alt && abstand in 1L..(a.kutschenReichweite+b.kutschenReichweite-5).toLong())
                add(Handelsweg(a,b,KUTSCHE,abstand))
            if (a !is Bau || b !is Bau) continue
            if (a.hafen && b.hafen && (alt || a.modern && b.modern))
                add(Handelsweg(a,b,if (alt) SEGELBOOT else FRACHTER,abstand))
            if (!alt && b.modern && k.schienenstart(a) && abstand<=12) add(Handelsweg(a,b,BAHN,abstand))
        }
    }.sortedWith(compareByDescending<Handelsweg> { k.handelspartner(ich,it.nach.besitzer) }
        .thenBy { it.mittel==BAHN }.thenBy { it.abstand })
    for ((a,b,mittel) in wege) {
        val p=b.besitzer
        val angenommen=k.handelspartner(ich,p)
        // Die Vorschau prüft auch Wasserweg, Ritterbrücken, Blockaden und den tatsächlichen Rabatt.
        val probe=if (angenommen) k else k.copy(handelsbuendnisse=k.handelsbuendnisse+SpielerPaar.aus(ich,p))
        val gleis=if (mittel!=BAHN) null else try {
            z.copy(kapitel=probe).schienenplan(a.id,requireNotNull(b.ecke))
        } catch (_: IllegalArgumentException) { continue }
        val weg=when (mittel) {
            BAHN -> requireNotNull(gleis).weg
            FRACHTER,SEGELBOOT -> welt.kuerzesterWasserweg(requireNotNull(a.ecke),requireNotNull(b.ecke)) ?: continue
            else -> emptyList()
        }
        val fahrt=Fahrt(a.id,b.id,mittel,weg)
        val mitLinie=probe.copy(fahrten=k.fahrten+fahrt)
        val ort=requireNotNull(k.handelsstandort(a))
        val rabatt=mitLinie.standortkosten(ich,marktpreise=z.marktpreise,welt=welt).getValue(ort.id).handelsrabatt
        if (rabatt.isEmpty()) continue
        val kaufen=mittel!=BAHN && k.reiche.getValue(ich).frei.getOrDefault(mittel,0)==0
        val preis=when {
            gleis!=null -> mapOf(BRETTER to gleis.neu,STAHL to gleis.neu)
            kaufen -> mittel.fuhrparkkosten
            else -> emptyMap()
        }
        // Keine teure Fernbahn für einen kleinen Nachlass. Den nächsten Ausbau mitfinanzieren können.
        if (preis.values.sum()>8*rabatt.values.sum() || preis.any { (w,n) ->
            bestand(w)<n+when (w) { BRETTER -> if (alt) 2 else 4; STAHL -> 4; else -> 0 }
        }) continue
        if (!angenommen) {
            val angebot=k.vertragsoptionen(ich,p).first { it.vorgang==HANDELSBUENDNIS }
            if (aktionAnwenden(z.auftrag(angebot)).isSuccess) return
        } else {
            val plan=buildList {
                if (kaufen) add(Auftrag(FUHRPARK,fahrzeug=mittel))
                add(gleis?.auftrag ?: Auftrag(VERBINDEN,a.id,b.id,fahrzeug=mittel))
            }
            if (aktionenAtomarAnwenden(plan.map(z::auftrag)).isSuccess) return
        }
    }
}
