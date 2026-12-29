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
import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt

internal fun Buchung.ende() {
    if (s !in z.ausgeschiedeneSpieler) {
        brandreaktionenAbschliessen()
        // Die Abrechnung kann schon Meldungen für den nächsten eigenen Zug erzeugen.
        reich(reich.copy(goldmeldungen=emptyList(),brandorte=emptyMap(),kriegsbericht=emptyList(),naturmeldung=null))
        val bilanz = if (standard!=FIAT || kreditpruefung) Zugabrechnung() else null
        val vorher=gold.foerderung
        abrechnen(bilanz)
        require(ueberschuesse.isEmpty()) {
            val (ort,waren) = ueberschuesse.entries.first()
            val mengen = waren.entries.joinToString(", ") { "${it.value} ${it.key.name.lowercase().replaceFirstChar(Char::uppercase)}" }
            "Im Netz von ${k.bau(ort).name} № $ort fehlt Platz für $mengen. Baue ein Lager, schaffe Platz oder verkaufe den Überschuss."
        }
        goldbewegung(ertrag=gold.foerderung-vorher)
        if (bilanz!=null) {
            val ertrag=if (standard==FIAT) betriebsertrag(bilanz) else bilanz.nettoertrag()
            reich(reich.copy(ertraege=(reich.ertraege+ertrag).takeLast(5),kreditbasis=null))
        }
        if (naturgefahren && standard==ROHSTOFF) naturereignis()
        if (ereignisbuch && standard!=ROHSTOFF) industrieereignis()
        reich(reich.copy(expansion=if (k.fairnessModus) reich.expansion.naechsterZug() else reich.expansion,
            verdraengt=emptyList(),kriegsmeldungen=emptyList(),manuell=emptyMap(),zugbuch=emptyList(),
            zugbeginn=null,geldZuZugbeginn=null,bauaufwand=emptyMap()))
    }
    val ids=z.spieler.map { it.id }
    val aktiv=ids.filterNot { it in z.ausgeschiedeneSpieler }
    if (aktiv.isEmpty()) return
    if(aktiv.size<=1 && !z.alleinspiel) return
    val weiter=ids.drop(ids.indexOf(s)+1).firstOrNull { it in aktiv }
    k=k.copy(handelsantworten=emptyList(),handel=k.handel.aktualisieren(runde,zug,weiter==null),stegAuftraege=emptyMap(),importe=emptyMap(),exporte=emptyMap())
    if(weiter==null) rundenwechsel()
    val naechster=weiter ?: aktiv.firstOrNull { it !in z.ausgeschiedeneSpieler } ?: return
    z=z.copy(aktiverSpieler=naechster,zugStatus=ZugStatus(zug+1,naechster,ZugPhase.Zug))
    if (kreditpruefung && standard==FIAT) {
        val basis=z.copy(kapitel=k).kreditbasis(naechster)
        reich(k.reiche.getValue(naechster).copy(kreditbasis=basis),naechster)
    }
}

internal fun Buchung.abrechnen(protokoll: Zugabrechnung? = null) {
    lieferungenZurueckstellen()
    if (kreditpruefung && standard!=ROHSTOFF) schuldendienst()
    else for(d in k.schulden.filter { it.von==s && it.faellig<=runde }) handeln(Auftrag(TILGEN,d.id))
    if(reich.ueberhang>0) {
        val menge=reich.ueberhang
        val frei=lager(s,null).sumOf { (it.platz-it.lager.values.sum()).coerceAtLeast(0) }
        val transfer=minOf(menge,frei)
        val angeboten=k.angebote.filter { it.von==s && it.angebot.vorgang==ANGEBOT && it.angebot.geben==GOLD }
            .sumOf { it.angebot.menge.toLong() }
        require(menge-transfer<=angeboten+k.faelligesGold(s)) {
            "Für ${menge-transfer} kg Gold fehlt Platz. Lagere es ein, biete es an oder verkaufe es."
        }
        reich(reich.copy(ueberhang=menge-transfer))
        ware(GOLD,transfer)
    }
    fun verfuegbar(ort: Int, kosten: Map<Rohstoff,Int>): Boolean {
        val lager=lager(s,ort)
        return kosten.all { (w,n)-> lager.sumOf {
            it.bestand(w) + if (lagerpruefungAmEnde) ueberschuesse[it.id]?.get(w) ?: 0 else 0
        }>=n }
    }
    val betriebe=eigene.filter { !it.imBau && !it.zerstoert && !it.werksausfall && (!it.pausiert || it.grubengold>0) && it.typ.produktionsArt!=ProduktionsArt.KEINE }
        .sortedBy { when(it.typ) {
            ACKERBAU -> 0
            BRAUEREI -> 1
            GOLDMINE -> 2
            WINDMUEHLE -> 4
            BAECKER -> 5
            else -> if(it.typ.produktionsArt==ProduktionsArt.ABBAU) 3 else 4
        } }
    val eigen = eigenverbrauch(betriebe,protokoll)
    for(b in eigene.filter { it.ecke!=null }) {
        val bedarf=fixkosten(b)
        val bezahlt=b.id in eigen.versorgt
        val aktiv=bezahlt || (!b.imBau && (b.modern || standard!=FIAT) && verfuegbar(b.id,bedarf))
        if(aktiv && !bezahlt) {
            if (lagerpruefungAmEnde) for ((w,n) in bedarf) entnehme(w,n,b.id) else zahle(bedarf,b.id)
        }
        protokoll?.versorgung?.put(b.id,aktiv)
        aendere(k.bau(b.id).copy(versorgt=aktiv))
    }
    for(b in betriebe) {
        if (b.erobert==zug) continue
        val typ=b.typ
        val ort=k.zugang(b)
        if (ort==null || ort.imBau) {
            if (grubenvorrat && typ==GOLDMINE && !b.pausiert) {
                // Ein Standort im Bau gibt der Grube noch keinen Ringbonus.
                val kg = k.laufzahl(b)
                if (kg==0) continue
                aendere(b.copy(grubengold=Math.addExact(b.grubengold,kg)))
                foerdereGold(b,kg)
            }
            continue
        }
        if (!ort.versorgt || b.grubengold==0 && k.goldfeld(b)?.erschoepft==true) continue
        val plan = reich.manuell[b.id]
        if (plan != null && plan.isEmpty()) continue
        val verbraucht = eigen.laeufe.getOrDefault(b.id,0)
        val diesel = if (verbraucht>0) 0 else transportkosten(b,ort) ?: continue
        if(diesel>0) {
            if(!verfuegbar(ort.id,mapOf(DIESEL to diesel))) continue
            if (lagerpruefungAmEnde) entnehme(DIESEL,diesel,ort.id) else ware(DIESEL,-diesel,ort=ort.id)
            protokoll?.diesel?.put(b.id,diesel)
        }
        val maximum = if (b.pausiert) 0 else k.laufzahl(b)
        var geliefert = verbraucht>0
        for (i in verbraucht until minOf(maximum, plan?.size ?: maximum)) {
            val rezept = typ.rezepte.firstOrNull {
                (plan == null || it.zutat == plan[i]) && verfuegbar(ort.id,it.verbrauch)
            } ?: break
            if (lagerpruefungAmEnde && typ!=GOLDMINE) {
                protokoll?.lauf(b,rezept)
                for ((w,n) in rezept.verbrauch) entnehme(w,n,ort.id)
                var frei=lager(s,ort.id).sumOf { it.platz-it.lager.values.sum() }
                for ((w,n) in rezept.ertrag) {
                    val passt=minOf(n,frei)
                    if (passt>0) ware(w,passt,ort=ort.id)
                    frei-=passt
                    if (passt<n) {
                        val rest=ueberschuesse.getOrPut(ort.id) { mutableMapOf() }
                        rest[w]=rest.getOrDefault(w,0)+n-passt
                    }
                }
                continue
            }
            val speicher = lager(s,ort.id)
            if (typ==GOLDMINE) geliefert=true // Auch der Überhang steht dem Reich zur Verfügung.
            val platz = speicher.sumOf { it.platz-it.lager.values.sum() }
            val bedarf = rezept.ertrag.values.sum()-rezept.verbrauch.values.sum()
            if (platz<bedarf) {
                if(typ==GOLDMINE) {
                    protokoll?.lauf(b,rezept)
                    val kg=rezept.ertrag.getValue(GOLD)
                    reich(reich.copy(ueberhang=Math.addExact(reich.ueberhang,kg)))
                    foerdereGold(b,kg)
                    continue
                }
                protokoll?.lagerengpaesse?.put(b.id,Lagerengpass(platz,bedarf,speicher.map { it.id }))
                meldung("${b.name} benötigt freien Lagerplatz.")
                break
            }
            protokoll?.lauf(b,rezept)
            zahle(rezept.verbrauch,ort.id)
            for((w,n) in rezept.ertrag) {
                ware(w,n,ort=ort.id)
                if(w==GOLD) foerdereGold(b,n)
            }
        }
        // Nur freie Plätze im angeschlossenen Netz nutzen. Die Förderung wurde schon gezählt.
        if (b.grubengold>0) {
            val frei = lager(s,ort.id).sumOf { (it.platz-it.lager.values.sum()).coerceAtLeast(0) }
            val menge = minOf(frei,b.grubengold)
            if (menge>0) {
                ware(GOLD,menge,ort=ort.id)
                aendere(b.copy(grubengold=b.grubengold-menge))
                geliefert=true
            }
        }
        if (typ==GOLDMINE && geliefert && !b.goldIntegriert) {
            aendere(k.bau(b.id).copy(goldIntegriert=true))
            goldmeldung(b.id,if (b.erobert==null) Goldereignis.INTEGRIERT else Goldereignis.EROBERUNG_INTEGRIERT,ort=ort)
        }
    }
    verrechneBindungen()
    friedensraten(protokoll)
    ueberschuesseEinlagern()
    wareneingangEinlagern()
}

private fun Buchung.rundenwechsel() {
    belagerungen()
    if (standard==ROHSTOFF && !z.alleinspiel) {
        k=k.copy(goldverlauf=Goldverlauf(k.goldverlauf.abgeschlossen+k.goldrunde(runde)))
    }
    val preise=z.marktpreise+k.handel.umsaetze.mapValues { (ware,umsatz) ->
        val alt=z.marktpreise[ware]
        // Im Goldstandard zählt die neue Preisbeobachtung ein Viertel.
        if (k.muenzamt==null || alt==null) umsatz.preis()
        else Bruch.von((alt*3+umsatz.preis()).centWert,4.toBigInteger()).cent()
    }
    z=z.copy(rundenzähler=runde+1,marktpreise=preise,rundenStartMarktpreise=preise)
    val neueGruben = k.bauten.filter { it.imBau && it.typ==GOLDMINE }
    k=k.copy(bauten=k.bauten.map { if (it.imBau) it.copy(imBau=false,versorgt=it.ecke!=null || it.versorgt) else it },
        angebote=k.angebote.filter { it.bis>=runde },handel=k.handel.copy(umsaetze=emptyMap()))
    erschliesseGoldfelder(neueGruben)
    if(z.alleinspiel || k.reiche.size<2) return
    when(standard) {
        ROHSTOFF -> {
            val gruben = k.bauten.filter { it.typ==GOLDMINE }
            val erschoepft = k.hatErschoepfteFelder() && gruben.all { k.goldfeld(it)?.erschoepft==true }
            gold(gold.messen(k.gesamtgold(),erschoepft))
            if((gold.mittel ?: return)>=goldgrenze) return
            val kurse=k.handel.goldpreise()
            if(!grundwaren.all { it in kurse }) return
            val start=kurse.mapValues { (_,p) -> (p*Bruch.von(100)).cent() }
            val korb=k.handel.korb().mapValues { Math.toIntExact(it.value) }
            z=z.copy(marktpreise=start,rundenStartMarktpreise=start,warenkorb=korb,inflationsWarenkorb=korb)
            k=k.copy(standard=GOLDSTANDARD,handel=k.handel.copy(startpreise=start),
                muenzamt=if (muenzstandard) Muenzamt(listOf(Praegung(runde))) else null,
                truppen=if (eckenbrand) k.truppen else k.truppen.filterNot { it.mittel==PYROMANE },
                reiche=k.reiche.mapValues { (id,r) ->
                    val offen=k.fahrten.filter { it.mittel==KUTSCHE && k.fahrtziel(it.von)?.besitzer==id && k.fahrtziel(it.nach)?.feld!=null }
                    r.copy(hinweis=true,brauchtGross=k.von(id).any { it.typ==GROSSBAHNHOF },
                        offen=offen.mapTo(mutableSetOf()) { it.nach })
                },wechsel=k.wechsel+Wechsel(runde,GOLDSTANDARD,0,k.spielergold(),Geld.mark(1),
                    inflationsmittel=gold.mittel,startpreise=start))
        }
        GOLDSTANDARD -> {
            k.muenzamt?.let { amt ->
                if (k.goldanteil().bereit) {
                    reform(k.handel.reformpreis(preise) ?: preise.getValue(GOLD))
                } else {
                    val neu=amt.folgerunde(runde,k.handel,preise)
                    k=k.copy(muenzamt=neu)
                    val kurse=preise+(GOLD to neu.aktuell.ausbeute(MG_PRO_KG))
                    z=z.copy(marktpreise=kurse,rundenStartMarktpreise=kurse)
                }
                return
            }
            if(!k.reichRenoviert(direkterBankbau)) return
            if(!gold.fiatFaellig(k.spielergold(),k.prognose(grubenvorrat))) return
            reform(k.handel.reformpreis(preise) ?: return)
        }
        FIAT -> Unit
    }
}

private fun Buchung.reform(preis: Geld) {
    val punkte=k.punkte()
    val anzahl=k.bauten.count { it.typ==GESCHAEFTSBANK }
    val wechsel=Wechsel(runde,FIAT,gold.bank,k.spielergold(),preis,banken=anzahl,hafenpunkte=punkte,
        prognose=k.prognose(grubenvorrat),startpreise=z.marktpreise+(GOLD to preis))
    for(id in k.reiche.keys.filter { k.hauptstadt(it)==null }) ausscheiden(id,null)
    val altbanken=k.bauten.filter { it.primitiveBank && it.einlagen.isNotEmpty() }
    val gutschriften=altbanken.flatMap { it.einlagen.entries }.groupBy { it.key }
        .mapValues { (_,einlagen) -> einlagen.sumOf { it.value.toLong() } }
    // Auch eingeschmolzenes Feingold unter einem kg wird zum letzten Prägesatz abgerechnet.
    k.muenzamt?.let { amt ->
        for ((wer,beutel) in amt.beutel) {
            val rest=Bruch.von(beutel.restMg,amt.aktuell.mgProCent).cent()
            if (rest>Geld.NULL) geld(wer,rest)
        }
    }
    // Frühere Spielstände können noch Einlagen enthalten. Einmalig zum alten Kurs auszahlen.
    k=k.copy(muenzamt=null,bauten=k.bauten.map {
        if (it.primitiveBank) it.copy(modern=true,kipper=false) else it
    })
    altbanken.forEach { alteBankUmstellen(it) }
    var kosten=Geld.NULL
    var buch=k.handel
    if(anzahl>0) for(w in listOf(BRETTER,ZIEGEL)) {
        val markt=z.marktpreise.getValue(w)
        val wert=if(punkte==0) markt*anzahl*2 else AussenhandelsAuswertung.gesamtpreis(markt,anzahl,punkte,AussenhandelsArt.IMPORT)
        kosten+=wert
        buch=buch.umsatz(w,anzahl,wert)
    }
    val preise=z.marktpreise+(GOLD to preis)
    z=z.copy(auslandskonto=z.auslandskonto+kosten,marktpreise=preise,rundenStartMarktpreise=preise)
    k=k.copy(standard=FIAT,handel=buch,wechsel=k.wechsel+wechsel.copy(importkosten=kosten,bankgutschriften=gutschriften),
        vertraege=k.vertraege.filter { it.goldauflage==null },lieferungen=emptyList(),
        angebote=k.angebote.filter { g ->
            val a = g.angebot
            if (a.vorgang==ANGEBOT) a.geben==null || a.nehmen==null || GOLD !in listOf(a.geben,a.nehmen)
            else a.geben!=GOLD
        },
        reiche=k.reiche.mapValues { (id,r) -> r.copy(hinweis=true,wahl=null,
            stillgelegt=k.fahrten.filter { it.mittel==KUTSCHE && k.fahrtziel(it.von)?.besitzer==id },
            frei=r.frei-KUTSCHE-SEGELBOOT) },
        fahrten=k.fahrten.filterNot { it.mittel==KUTSCHE || it.mittel==SEGELBOOT },
        truppen=k.truppen.filterNot { it.mittel==RITTER })
}

