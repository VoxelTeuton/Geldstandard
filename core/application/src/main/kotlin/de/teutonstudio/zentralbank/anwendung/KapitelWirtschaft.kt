package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

/** Nur Lager mit tatsächlichem Anschluss. Ein stillgelegter Steg zählt im Fiatstandard
 * weder als Reserve der Zentrale noch als Zugang zum Ausland. */
private fun Kapitelstand.imNetz(ich: SpielerId, netz: Set<Int>) =
    von(ich).filter { !it.zerstoert && zugang(it)?.id in netz }

/** Ein zusätzliches Vorhaben pro Zug. Keine Vorräte verborgener Goldfelder auslesen. */
internal fun SpielSitzung.industrieAusbauen(hbf: Bau, welt: Spielkarte, gefahr: Set<KartenEcke> = zustand.bedrohteEcken(hbf.besitzer)) {
    val ich=hbf.besitzer
    val k=requireNotNull(zustand.kapitel)
    val netz=k.netz(hbf)
    val betriebe=k.imNetz(ich,netz)
    val lager=betriebe.filter { it.platz>0 }
    fun bestand(w: Rohstoff)=lager.sumOf { it.bestand(w) }
    fun hat(t: BauteilTyp)=betriebe.any { it.typ==t }
    fun baue(a: Auftrag)=aktionAnwenden(zustand.auftrag(a)).isSuccess
    if (!hbf.versorgt) return
    val krieg=k.gegner(ich).isNotEmpty()
    val orte=betriebe.filter { it.ecke!=null && it.modern && it.versorgt && !it.imBau }
    val belegt by lazy { k.belegteBaufelder(ich) }
    val felder by lazy {
        orte.flatMap { ort -> KartenHexagon(requireNotNull(ort.ecke),ort.radius).felder().toList() }
            .distinct().filter { it !in belegt && it in welt.landNachPosition && it.sicherVor(gefahr) }
    }
    fun errichte(t: BauteilTyp): Boolean {
        val ziel=felder.asSequence().filter { welt.geeignet(t,it) && (t!=GOLDMINE || !k.goldErschoepft(it)) }
            .map { Bau(k.nummer,ich,t,feld=it,modern=true) }
            .filter { k.ringOrt(it)?.id in netz }
            .maxByOrNull { k.laufzahl(it) } ?: return false
        return baue(Auftrag(BAU,feld=ziel.feld,bau=t))
    }

    // Ohne Stahl kein Gleis zum Ersatzhafen. Bei fehlendem Erz im eigenen Ring
    // kann auch ein Binnenreich Eisen zum Marktpreis kaufen.
    val stahlziel=k.stahlFuerHafenausbau(ich)
    val stahlFehlt=hat(STAHLFABRIK) && bestand(STAHL)<stahlziel && bestand(EISEN)<3 && !hat(EISENMINE)
    val reserveBauten=if (krieg) 3 else 2
    val baustoffe=bestand(BRETTER)>=3*reserveBauten && bestand(ZIEGEL)>=2*reserveBauten
    val neubau=k.expansionsrisiko(ich)==0
    if (stahlFehlt) {
        if (baustoffe && neubau && errichte(EISENMINE)) return
        if (k.punkte(ich)==0 && k.angebote.none { it.von==ich && it.angebot.nehmen==EISEN }) {
            zustand.marktpreise[EISEN]?.takeIf { it>Geld.NULL && it<=zustand.freiesKaufgeld(ich) }?.let {
                baue(Auftrag(ANGEBOT,nehmen=EISEN,betrag=it,laufzeit=2))
            }
        }
    }
    val frei=lager.sumOf { it.platz-it.lager.values.sum() }
    // Platz für den laufenden Zug sowie für den Koppelanfall von Diesel.
    val punkte=k.punkte(ich)
    if (frei<24+12*punkte && (baustoffe || frei<12)) {
        val klein=lager.firstOrNull { k.lagerAusbaubar(it) && it.feld?.sicherVor(gefahr)==true }
        if (klein!=null && baue(Auftrag(AUSBAU,klein.id))) return
        if (neubau && lager.count { it.typ==LAGER }<2 && errichte(LAGER)) return
    }
    if (!baustoffe) return
    // Nur regelmäßige lokale Förderung für die dauerhafte Hafenlast veranschlagen.
    fun leistung(t: BauteilTyp)=betriebe.filter { it.typ==t && k.ringOrt(it)!=null && !it.werksausfall && !it.imBau }
        .sumOf { k.laufzahl(it) }
    // Drei Kohle für den Hauptbahnhof, je Hafenpunkt eine direkt und drei für Schweröl.
    val nachAusbau=if (orte.any { it.typ==HAFEN }) punkte+1 else punkte
    val kohlebedarf=3+4*maxOf(2,nachAusbau)
    val stabil=betriebe.none { it.werksausfall || it.imBau }
    val foerderung=leistung(KOHLEMINE)+minOf(leistung(FOERSTER),leistung(SYNTHETIK_KOHLEWERK))
    if (neubau) {
        if (foerderung<kohlebedarf && errichte(KOHLEMINE)) return
        if (!hat(GOLDMINE) && frei>=12 && errichte(GOLDMINE)) return
        if (!hat(EISENMINE) && hat(STAHLFABRIK) && errichte(EISENMINE)) return

        val holzbedarf=kohlebedarf-leistung(KOHLEMINE)
        if (punkte>0 && foerderung<kohlebedarf && stabil) {
            if (leistung(FOERSTER)<holzbedarf && errichte(FOERSTER)) return
            if (leistung(FOERSTER)>=holzbedarf && errichte(SYNTHETIK_KOHLEWERK)) return
        }

        val dieselreserve=if (krieg) 16 else 10
        val budget=(bestand(DIESEL)-dieselreserve)/3
        val stahlreserve=if (krieg && !stahlFehlt) 8 else 5
        if (frei>=12 && budget>0 && bestand(STAHL)>=stahlreserve && hat(SYNTHETIK_RAFFINERIE) &&
            k.reiche.getValue(ich).offen.isEmpty()) {
            val ziele=buildList {
                if (stahlFehlt) add(EISENMINE)
                if (foerderung<3+4*punkte && bestand(KOHLE)<16 && stabil) add(KOHLEMINE)
                add(GOLDMINE)
            }.filterNot { t -> betriebe.any { it.typ==t && k.ringOrt(it)==null } }
            if (ziele.isNotEmpty() && aussenmine(ich,welt,orte,ziele,budget,gefahr)) return
        }
    }

    // Ein Großhafen senkt den Mengenabschlag, benötigt jedoch dauerhaft zwei
    // Raffinerieläufe und zusätzliche Nahrung und Kohle.
    val hafen=orte.firstOrNull { it.typ==HAFEN && !k.blockiert(it) && it.ecke !in gefahr } ?: return
    if (bestand(STAHL)<stahlziel || bestand(SCHWEROEL)<2 || bestand(NAHRUNG)<10 || bestand(KOHLE)<16) return
    val plan=zustand.kapitelZugplan()
    if (plan.engpaesse.any { it.ware==NAHRUNG || it.ware==KOHLE }) return
    if (foerderung>=kohlebedarf && leistung(SYNTHETIK_RAFFINERIE)>=2)
        baue(Auftrag(AUSBAU,hafen.id))
}

/** Der Dieselvorrat muss nach Abzug der Reserve für drei Fahrten reichen.
 * Grube, Fahrzeug und Verbindung werden zusammen gebucht. */
private fun SpielSitzung.aussenmine(ich: SpielerId, welt: Spielkarte, orte: List<Bau>,
                                    ziele: List<BauteilTyp>, budget: Int, gefahr: Set<KartenEcke>): Boolean {
    val k=requireNotNull(zustand.kapitel)
    val belegt=k.belegteBaufelder(ich)
    val land by lazy { lkwLand(welt.gelaendefelder,welt.spezialfelder) }
    for (typ in ziele) {
        val felder=welt.vorkommen.asSequence().filter { it.art==typ.benoetigtesVorkommen }
            .map { it.position }.filter { f -> f !in belegt && (typ!=GOLDMINE || !k.goldErschoepft(f)) &&
                orte.any { it.ecke!!.ring(f)<=budget } }
            .filter { f ->
                val ziel=k.neubau(k.nummer,ich,typ,feld=f)
                k.ringOrt(ziel)==null && k.aussenpostenSicher(ziel) && f.sicherVor(gefahr)
            }.toList()
        if (felder.isEmpty()) continue
        val fahrten=orte.flatMap { ort ->
            lkwKosten(land,requireNotNull(ort.ecke),felder).map { (f,n) -> Triple(ort,f,n) }
        }.filter { it.third<=budget }.sortedBy { it.third }
        for ((ort,feld) in fahrten) {
            val plan=buildList {
                if (k.reiche.getValue(ich).frei.getOrDefault(Fahrzeug.LKW,0)==0)
                    add(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.LKW))
                add(Auftrag(BAU,bau=typ,feld=feld))
                add(Auftrag(VERBINDEN,ort.id,k.nummer,fahrzeug=Fahrzeug.LKW))
            }
            if (aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess) return true
        }
    }
    return false
}

/** Auch für pausierte Betriebe genug Treibstoff für die nächste Fahrt
 * vorhalten. Der Zugplan selbst enthält nur die bezahlbaren Fahrten. */
internal fun SpielZustand.lkwBedarf(ich: SpielerId): Map<Int,Int> {
    val k=requireNotNull(kapitel)
    val standorte=k.von(ich).filter { it.ecke!=null }.associateBy { it.id }
    val fahrten=k.fahrten.filter { it.mittel==Fahrzeug.LKW && it.von in standorte }
    if (fahrten.isEmpty()) return emptyMap()
    val welt=requireNotNull(karte)
    val land=lkwLand(welt.gelaendefelder,welt.spezialfelder)
    return buildMap {
        for ((id,wege) in fahrten.groupBy { it.von }) {
            val orte=wege.map { k.bau(it.nach) }.filterNot { it.zerstoert }
            val kosten=lkwKosten(land,requireNotNull(standorte.getValue(id).ecke),orte.mapNotNull { it.feld })
            for (ort in orte) kosten[ort.feld]?.let { put(ort.id,it) }
        }
    }
}

/** Ein erster Dieselkurs entsteht erst beim bezahlten Handel. Kein Kauf auf
 * Vorrat: höchstens die Lücke für eine rentable Goldfahrt oder die Abwehr. */
internal fun SpielSitzung.dieselHandeln(ich: SpielerId, bedarf: Map<Int,Int>) {
    val k=requireNotNull(zustand.kapitel)
    val hbf=k.hauptstadt(ich) ?: return
    val netz=k.netz(hbf)
    val bauten=k.imNetz(ich,netz)
    val lager=bauten.filter { it.platz>0 }
    val diesel=lager.sumOf { it.bestand(DIESEL) }
    val krieg=k.gegner(ich).isNotEmpty()
    val schutz=if (krieg) 3*k.standard.truppentyp.truppenkosten.getOrDefault(DIESEL,0) else 0
    val kurs=zustand.marktpreise[DIESEL] ?: zustand.marktpreise[KOHLE] ?: return
    val preis=maxOf(Geld.cent(2),kurs)
    val angebote=k.angebote.filter { g ->
        val a=g.angebot
        a.vorgang==ANGEBOT && a.geben==null && a.nehmen==DIESEL && (g.von==ich || a.partner==null || a.partner==ich)
    }
    if (angebote.any { it.von==ich } || DIESEL in k.importe) return
    val goldmine=bauten.firstOrNull { it.typ==GOLDMINE && it.id in bedarf && k.laufzahl(it)>0 }
    val fahrbedarf=bauten.sumOf { bedarf.getOrDefault(it.id,0) }
    val frei=diesel-schutz-maxOf(6,fahrbedarf*2)
    if (frei>0) {
        for (g in angebote.sortedByDescending { k.handelspartner(ich,it.von) }) {
            val a=g.angebot
            if (a.gegenmenge>frei || a.betrag<preis*a.gegenmenge || k.feinde(ich,g.von) ||
                zustand.handelsboykott(ich,g.von)!=null) continue
            if (aktionAnwenden(zustand.auftrag(Auftrag(ANNEHMEN,g.id))).isSuccess) return
        }
    }
    val goldfahrt=goldmine?.let { bedarf.getValue(it.id) } ?: 0
    val fehlt=if (diesel<schutz) schutz-diesel else schutz+goldfahrt-diesel
    if (fehlt<=0 || k.schulden.any { it.von==ich } || lager.sumOf { it.platz-it.lager.values.sum() }<fehlt+12) return
    val betrag=preis*fehlt
    if (betrag*4>zustand.freiesKaufgeld(ich)) return
    if (diesel>=schutz) {
        val ertrag=k.handel.ankauf(zustand.marktpreise) ?: return
        if (goldmine==null || ertrag*k.laufzahl(goldmine)<=betrag) return
    }
    val partner=zustand.spieler.filter { it.id!=ich && it.id !in zustand.ausgeschiedeneSpieler &&
        !k.feinde(ich,it.id) && zustand.handelsboykott(ich,it.id)==null && it.rohstoffe.getOrDefault(DIESEL,0)>=fehlt+6 }
        .maxWithOrNull(compareBy<Spieler> { k.handelspartner(ich,it.id) }.thenBy { it.rohstoffe[DIESEL] ?: 0 }) ?: return
    aktionAnwenden(zustand.auftrag(Auftrag(ANGEBOT,partner=partner.id,nehmen=DIESEL,gegenmenge=fehlt,betrag=betrag,laufzeit=1)))
}

private fun handelsreserve(w: Rohstoff) = when(w) {
    NAHRUNG -> 10
    KOHLE -> 16
    BRETTER -> 11
    ZIEGEL -> 8
    STAHL -> 14
    EISEN -> 4
    else -> 6
}

/** Nach Bau, Reparatur und Versorgung den realen Überschuss je Netz absetzen.
 * Bei ausbleibendem Absatz zuerst die Produktion drosseln. Die letzte Freigabe
 * im Zugabschluss bleibt für tatsächlich nicht lagerbare Ware zuständig. */
internal fun SpielSitzung.ueberschuesseVerwerten(ich: SpielerId, bedarf: Map<Int,Int> = zustand.lkwBedarf(ich)) {
    val k=requireNotNull(zustand.kapitel)
    val punkte=k.punkte(ich)
    val basis=k.wechsel.lastOrNull { it.standard==Standard.FIAT }?.startpreise
        ?.takeIf { it.isNotEmpty() } ?: k.handel.startpreise
    val besucht=mutableSetOf<Int>()
    val schutz=if (k.gegner(ich).isEmpty()) emptyMap() else k.standard.truppentyp.truppenkosten
    val gold=k.standard==Standard.GOLDSTANDARD
    val zusagen=k.friedenszusagen(ich)
    val standortkosten=k.standortkosten(ich,marktpreise=zustand.marktpreise,welt=zustand.karte)
    for (ort in k.von(ich).filter { it.modern && it.ecke!=null && !it.imBau }) {
        if (ort.id in besucht) continue
        val netz=k.netz(ort)
        besucht+=netz
        val bauten=k.imNetz(ich,netz)
        val lager=bauten.filter { it.platz>0 }
        val plan=zustand.kapitelZugplan()
        if (plan.hinweis!=null) continue
        val hafen=bauten.firstOrNull {
            it.hafen && it.modern && it.versorgt && !k.blockiert(it) && plan.versorgung[it.id]==true
        }
        val ids=lager.mapTo(mutableSetOf()) { it.id }
        val danach=plan.lagerNachPlan.filter { it.id in ids }
        fun bestand(w: Rohstoff)=lager.sumOf { it.bestand(w) }
        val kosten=standortkosten.filterKeys { it in netz }.values.map { it.bedarf }
        val fahrbedarf=bauten.sumOf { bedarf.getOrDefault(it.id,0) }
        fun ziel(w: Rohstoff): Int {
            if (w==DIESEL) return maxOf(handelsreserve(w),fahrbedarf*2)+schutz.getOrDefault(w,0)*3
            val verbrauch=kosten.sumOf { it.getOrDefault(w,0) }
            return maxOf(handelsreserve(w),schutz.getOrDefault(w,0)*3,verbrauch*2)
        }
        fun buche(a: Auftrag)=aktionAnwenden(zustand.auftrag(a)).isSuccess
        if (hafen!=null && punkte>0) {
            val ueberlauf=plan.ueberschuesse.filterKeys { it in netz }.values
            var platzbedarf=ueberlauf.sumOf { it.values.sum() }
            for ((w,preis) in zustand.marktpreise) {
                if (w==GOLD || preis<=Geld.NULL || w in k.importe) continue
                val offen=ueberlauf.sumOf { it.getOrDefault(w,0) }
                val ende=danach.sumOf { it.bestand(w) }+offen
                // Keine für den laufenden Zug benötigten Zutaten verkaufen.
                // Der rabattierte Erlös fließt in den nächsten Kurs ein. Bei
                // schwacher Nachfrage nur noch drohenden Überlauf verkaufen.
                val umstellung=if (gold && (w==BRETTER || w==ZIEGEL)) bauten.count { !it.modern && !it.primitiveBank }*umbau.getOrDefault(w,0) else 0
                val frei=(minOf(bestand(w),ende)-maxOf(ziel(w),umstellung)-zusagen.getOrDefault(w,0L)).coerceAtLeast(0L).toInt()
                if (frei<=0) continue
                val bisher=requireNotNull(zustand.kapitel).exporte.getOrDefault(w,0L)
                val bezug=basis[w] ?: if (w==DIESEL) zustand.marktpreise[KOHLE] else null
                val mindestpreis=maxOf(Geld.cent(2),bezug?.geteiltDurch(4) ?: Geld.NULL)
                fun erloes(n: Int)=AussenhandelsAuswertung.gesamtpreis(preis,n,punkte,AussenhandelsArt.EXPORT,bisher)
                val los=if (preis<=mindestpreis) minOf(frei,platzbedarf) else
                    (minOf(frei,6*punkte) downTo 1).firstOrNull { erloes(it)>=mindestpreis*it } ?: minOf(frei,platzbedarf)
                if (los>0 && erloes(los)>Geld.NULL &&
                    buche(Auftrag(EXPORT,hafen.id,geben=w,menge=los))) platzbedarf-=los
            }
        }
        if (gold) continue
        // Werden Zutaten direkt verarbeitet, entscheidet der Vorrat des Endprodukts.
        // Getrennte Schwellen verhindern ständiges Anhalten und Anlaufen.
        val aktuell=requireNotNull(zustand.kapitel)
        val speicher=aktuell.von(ich).filter { it.id in ids }
        fun vorrat(w: Rohstoff)=speicher.sumOf { it.bestand(w) }
        val stoppschwelle=if (speicher.sumOf { it.platz-it.lager.values.sum() }<32) 3 else 10
        var treibstoff=vorrat(DIESEL)-schutz.getOrDefault(DIESEL,0)*3
        fun puffer(w: Rohstoff)=vorrat(w)-ziel(w)
        for (b in bauten) {
            if (b.imBau || b.werksausfall) continue
            val uebrig=when(b.typ) {
                LEHMINE -> maxOf(puffer(LEHM),puffer(ZIEGEL))
                KOHLEMINE,SYNTHETIK_KOHLEWERK -> puffer(KOHLE)
                FOERSTER -> puffer(STAMM)
                WINDMUEHLE -> puffer(MEHL)
                ANGLER -> puffer(FISCH)
                ACKERBAU -> maxOf(puffer(GETREIDE),puffer(NAHRUNG))
                // Wolle ist ein Nebenprodukt. Bei knapper Nahrung braucht der
                // Metzger weiterhin Fleisch, auch wenn die Wolle sich stapelt.
                VIEHHOF -> if (puffer(NAHRUNG)<0 && bauten.any { it.typ==METZGER && !it.pausiert })
                    puffer(FLEISCH) else maxOf(puffer(WOLLE),puffer(NAHRUNG))
                EISENMINE -> puffer(EISEN)
                GOLDMINE -> if (b.id in bedarf) 0 else continue
                else -> continue
            }
            var pause=if (b.pausiert) uebrig>0 else uebrig>=stoppschwelle
            val diesel=bedarf[b.id]
            if (!pause && diesel!=null && schutz.isNotEmpty()) {
                if (diesel>treibstoff) pause=true else treibstoff-=diesel
            }
            if (b.pausiert!=pause) buche(Auftrag(PAUSE,b.id))
        }
    }
}

internal fun Kapitelstand.reparaturVerschiebbar(b: Bau): Boolean {
    if (b.typ!=GOLDMINE && b.typ!=FOERSTER) return false
    val hbf=hauptstadt(b.besitzer) ?: return false
    val werke=imNetz(b.besitzer,netz(hbf))
    if (werke.any { it.typ==SCHREINER } && werke.any { it.typ==LEHMINE } &&
        werke.any { it.typ==ZIEGELBRENNER }) return false
    // Ein einmaliger Werksausfall senkt die dauerhafte Leistung nicht.
    val staemme=werke.filter { it.typ==FOERSTER }.sumOf {
        laufzahl(it.copy(werksausfall=false))
    }
    return b.typ==GOLDMINE || staemme>hbf.fixkosten().getValue(KOHLE)
}

/** Nach Stilllegung der Kutschen fehlen am Außenmarkt manchmal der
 * Verarbeiter der eigenen Ernte oder die Bretter für spätere Reparaturen. */
internal fun SpielSitzung.lokaleVersorgungErgaenzen(ich: SpielerId, gefahr: Set<KartenEcke>) {
    val k=requireNotNull(zustand.kapitel)
    val hbf=k.hauptstadt(ich) ?: return
    val eigene=k.von(ich)
    val netz=k.netz(hbf)
    if (!hbf.versorgt) return
    val betriebe=k.imNetz(ich,netz)
    val werke=betriebe.map { it.typ }.toSet()
    // Ein Viehhof liefert sowohl Fleisch als auch Wolle für die Fischerei.
    // Wenn beide Wege den Metzger versorgen, genügt oft der günstigere Umbau.
    val fischerei=ANGLER in werke && VIEHHOF in werke && METZGER in werke
    if (fischerei && BRAUEREI !in werke && BAECKER !in werke) {
        val hof=betriebe.firstOrNull { it.typ==VIEHHOF && !it.modern && k.laufzahl(it)*2<hbf.fixkosten().getValue(NAHRUNG) }
        if (hof!=null && aktionAnwenden(zustand.auftrag(Auftrag(RENOVIEREN,hof.id))).isSuccess) return
    }
    val typ=when {
        !fischerei && ACKERBAU in werke && WINDMUEHLE in werke && BAECKER !in werke && BRAUEREI !in werke -> BAECKER
        VIEHHOF in werke && METZGER !in werke && BRAUEREI !in werke && BAECKER !in werke -> METZGER
        FOERSTER in werke && (SYNTHETIK_KOHLEWERK in werke || KOHLEMINE in werke) && SCHREINER !in werke &&
            eigene.any { it.typ==SCHREINER } -> SCHREINER
        else -> return
    }
    if (eigene.any { it.typ==typ && k.ringOrt(it)?.id in netz }) return
    val lager=k.lager(ich,hbf.id)
    if (lager.sumOf { it.bestand(KOHLE) }<6 || typ.kosten.any { (w,n) -> lager.sumOf { it.bestand(w) }<n }) return
    // Ohne Ziegelei muss auch nach dem Neubau noch eine Reparatur möglich sein.
    if (typ==SCHREINER && (LEHMINE !in werke || ZIEGELBRENNER !in werke) &&
        lager.sumOf { it.bestand(ZIEGEL) }<typ.kosten.getValue(ZIEGEL)+SYNTHETIK_KOHLEWERK.kosten.getValue(ZIEGEL)) return
    val welt=requireNotNull(zustand.karte)
    val belegt=k.belegteBaufelder(ich)
    val ziel=KartenHexagon(requireNotNull(hbf.ecke),hbf.radius).felder().filter {
        it !in belegt && it.sicherVor(gefahr) && welt.geeignet(typ,it)
    }.minByOrNull { hbf.ecke!!.ring(it) } ?: return
    aktionAnwenden(zustand.auftrag(Auftrag(BAU,bau=typ,feld=ziel)))
}

/** Am Zugende zählen die tatsächlich erreichbaren Vorräte. Reicht die Kohle
 * nach dem nächsten Zug nicht mehr, zuerst entbehrliche Veredelung aussetzen. */
internal fun SpielSitzung.hauptbahnhofSichern(ich: SpielerId) {
    val k=requireNotNull(zustand.kapitel)
    val hbf=k.hauptstadt(ich) ?: return
    val ids=k.lager(ich,hbf.id).mapTo(mutableSetOf()) { it.id }
    val reserve=2*hbf.fixkosten().getValue(KOHLE)
    fun kohle(plan: KapitelZugplan)=plan.lagerNachPlan.filter { it.id in ids }.sumOf { it.bestand(KOHLE) }
    var plan=zustand.kapitelZugplan()
    if (kohle(plan)>=reserve && plan.versorgung[hbf.id]==true) return
    val betriebe=k.imNetz(ich,k.netz(hbf))
    for (typ in listOf(STAHLFABRIK,SCHREINER,SYNTHETIK_RAFFINERIE)) {
        for (b in betriebe.filter { it.typ==typ && !it.pausiert }) {
            if (plan.rezepte[b.id].isNullOrEmpty()) continue
            val a=zustand.auftrag(Auftrag(AUTO_AUS,b.id))
            val probe=try { KapitelRegeln.schritt(zustand,a).zustand.kapitelZugplan() }
                catch (_: IllegalArgumentException) { continue }
            val gerettet=plan.versorgung[hbf.id]!=true && probe.versorgung[hbf.id]==true
            if (!gerettet && kohle(probe)<=kohle(plan)) continue
            if (probe.hinweis!=null || plan.versorgung.any { (id,ok) -> ok && probe.versorgung[id]!=true }) continue
            if (aktionAnwenden(a).isSuccess) plan=probe
            if (kohle(plan)>=reserve && plan.versorgung[hbf.id]==true) return
        }
    }
}

/** Stege tauschen erst zu einem bekannten Inlandskurs. Ein Paket für einen
 * Engpass geht vor dem Auffüllen der Bau- und Umstellungsreserve. */
internal fun SpielSitzung.stegtauschPlanen(ich: SpielerId, bestand: (Rohstoff)->Int) {
    val k=requireNotNull(zustand.kapitel)
    val handel=k.steghandel(ich)
    if (handel.stege.isEmpty() || k.standard!=Standard.ROHSTOFF) return
    val plan=zustand.kapitelZugplan()
    if (plan.hinweis!=null) return
    val kosten=k.standortkosten(ich,marktpreise=zustand.marktpreise,welt=zustand.karte)
    val besucht=mutableSetOf<Int>()
    val schutz=if (k.gegner(ich).isEmpty()) emptyMap() else k.standard.truppentyp.truppenkosten
    for (steg in handel.stege) {
        if (steg.id in besucht) continue
        val netz=k.netz(steg)
        besucht+=netz
        val lager=k.imNetz(ich,netz).filter { it.platz>0 }
        val danach=plan.lagerNachPlan.filter { b -> lager.any { it.id==b.id } }
        fun jetzt(w: Rohstoff)=minOf(bestand(w),lager.sumOf { it.bestand(w) })
        fun ende(w: Rohstoff)=danach.sumOf { it.bestand(w) }
        fun reserve(w: Rohstoff): Int {
            val unterhalt=kosten.filterKeys { it in netz }.values.sumOf { it.bedarf.getOrDefault(w,0) }
            val bau=when (w) {
                NAHRUNG -> 4
                KOHLE -> if (k.goldwechselVorbereiten) 6 else 2
                BRETTER,ZIEGEL -> if (k.goldwechselVorbereiten) handelsreserve(w) else marktreserve.getValue(w)
                else -> 1
            }
            return maxOf(bau,2*unterhalt,schutz.getOrDefault(w,0))
        }
        val luecken=plan.engpaesse.filter { l -> l.runden<3 && l.standorte.any { it in netz } }.sortedBy { it.runden }
        val bedarf=luecken.map { it.ware }+listOf(NAHRUNG,BRETTER,ZIEGEL,KOHLE,EISEN).filter {
            ende(it)<reserve(it) && ende(it)<=jetzt(it)
        }
        for (ziel in bedarf.distinct()) {
            if (handel.paare.any { it.first==ziel }) continue
            val angebote=grundwaren.mapNotNull { ware ->
                if (ware in bedarf || handel.paare.any { it.second==ware } ||
                    handel.frei==0 && !handel.ergaenzt(ware,ziel)) return@mapNotNull null
                val (preis,menge)=k.stegpaket(ware,ziel,1) ?: return@mapNotNull null
                if (minOf(jetzt(ware),ende(ware))-preis<reserve(ware)) return@mapNotNull null
                val fehlt=maxOf(1,reserve(ziel)-ende(ziel))
                if (preis>3L*minOf(menge,fehlt)) return@mapNotNull null
                ware to preis.toDouble()/minOf(menge,fehlt)
            }
            for ((ware,_) in angebote.sortedBy { it.second }) {
                val a=Auftrag(STEGTAUSCH,steg.id,geben=ware,nehmen=ziel)
                if (aktionAnwenden(zustand.auftrag(a)).isSuccess) return
            }
        }
    }
}
