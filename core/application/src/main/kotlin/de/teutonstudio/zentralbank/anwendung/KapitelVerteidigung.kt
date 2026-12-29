package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.MilitaerAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

private fun Bau.abstand(e: KartenEcke) = ecke?.gitterAbstand(e)
    ?: requireNotNull(feld).ecken().minOf { it.gitterAbstand(e) }

private const val VOLLER_ANTEIL_AB = 4L

/** Nur die beiden Vertragspartner zählen. Jede Ware muss über die ganze Laufzeit gedeckt sein. */
internal fun Kapitelstand.akzeptiertFriedensforderung(von: SpielerId, rate: Goldauflage): Boolean {
    val typ=standard.truppentyp
    fun staerke(id: SpielerId) = truppen.count { it.besitzer==id && it.mittel==typ }
    val ich=rate.zahler
    val vorsprung=staerke(von)-staerke(ich)
    val betriebe=von(ich).filter { it.feld!=null }
    val ruinen=betriebe.filter { it.zerstoert }
    if (vorsprung<=0 && ruinen.isEmpty()) return false

    val posten=rate.posten
    val aufbau=ruinen.map { it.baukosten() }
    val truppe=typ.truppenkosten
    val bedarf=truppe.keys+aufbau.flatMap { it.keys }
    val waren=posten.keys+bedarf
    val bestand=lieferprognose(ich,waren,0)
    val naechsterZug=lieferprognose(ich,waren,1)
    val versorgung=standortkosten(ich).values
    val bindungen=reiche.getValue(ich).vorgemerkt
    val ertrag=waren.associateWith { w ->
        val mittel=naechsterZug.getValue(w)-bestand.getValue(w)
        // Frühere Erträge ausgefallener Betriebe stehen vor der Reparatur nicht mehr zur Verfügung.
        val verfuegbar=if (ruinen.none { w in it.typ.ertrag }) mittel else {
            val maximum=betriebe.filter { !it.zerstoert && !it.pausiert && w in it.typ.ertrag }
                .sumOf { it.typ.ertrag.getValue(w).toLong()*laufzahl(it) }
            minOf(mittel,Bruch.von(maximum))
        }
        verfuegbar-Bruch.von(versorgung.sumOf { it.bedarf.getOrDefault(w,0).toLong() })
    }
    val reserve=waren.associateWith { w ->
        val reparaturen=aufbau.sumOf { it.getOrDefault(w,0).toLong() }
        val verplant=bindungen.sumOf { if (it.ware==w) it.menge.toLong() else 0L }
        Bruch.von(reparaturen+verplant)
    }
    fun frei(w: Rohstoff, runden: Int, zusagen: Map<Rohstoff,Long>) =
        bestand.getValue(w)+ertrag.getValue(w)*Bruch.von(runden.toLong())-
            reserve.getValue(w)-Bruch.von(zusagen.getOrDefault(w,0L))

    var druck=Bruch.von(vorsprung.toLong())
    if (ruinen.isNotEmpty()) {
        val faellig=friedenszusagen(ich,1)
        val verstaerkung=bedarf.all { w ->
            frei(w,1,faellig)>=Bruch.von(truppe.getOrDefault(w,0).toLong())
        }
        val zerstoerungsgrad=Bruch.von(ruinen.size.toLong(),betriebe.size.toLong())
        druck+=zerstoerungsgrad*Bruch.von(if (verstaerkung) 1L else 2L)
    }
    if (druck<=Bruch.von(0)) return false
    val anteil=minOf(Bruch.von(1),druck/Bruch.von(VOLLER_ANTEIL_AB))
    val zusagen=friedenszusagen(ich,rate.runden)
    return posten.all { (w,n) ->
        val verfuegbar=frei(w,rate.runden,zusagen)
        val gefordert=Bruch.von(n.toLong()*rate.runden)
        // Nur die Bereitschaft auf ganze Einheiten runden, niemals die Deckung.
        gefordert<=verfuegbar && gefordert<=verfuegbar*anteil+Bruch.von(1,2)
    }
}

/** Das Ausmaß der Verwüstung vor der Reparatur und die verbliebenen Angreifer
 * nach dem Abwehrversuch entscheiden, welchem Gegner wir Frieden anbieten. */
internal fun SpielZustand.friedensinitiative(ich: SpielerId, vorher: Kapitelstand): Auftrag? {
    val k=requireNotNull(kapitel)
    val bauten=vorher.von(ich)
    val ruinen=bauten.count { it.zerstoert }
    val heimatschutz=k.truppen.filter { it.besitzer==ich && it.mittel!=PYROMANE && it.belagert==null }
    fun eindringlinge(stand: Kapitelstand, wer: SpielerId) = stand.truppen.filter { t ->
        t.besitzer==wer && t.mittel!=PYROMANE && bauten.any { it.abstand(t.ecke)<=3 }
    }
    val reich=k.reiche.getValue(ich)
    val optionen=k.gegner(ich).mapNotNull { wer ->
        // Nach einer Absage nicht im selben Zug selbst eine Zahlung anbieten.
        if (reich.zugbuch.any { it.vorgang==VERTRAGSANTWORT && !it.bestaetigt &&
                it.partner==wer && it.goldauflage?.zahler==ich }) return@mapNotNull null
        val zuletzt=reich.friedensversuche[wer]
        if (zuletzt!=null && rundenzähler-zuletzt<3) return@mapNotNull null
        val angebot=k.vertragsoptionen(ich,wer).firstOrNull { it.vorgang==FRIEDENSANGEBOT } ?: return@mapNotNull null
        wer to angebot
    }
    // Nach dem Ende der Kutschen kann ein zerstörter Kernbetrieb das
    // gesamte Bahnnetz stilllegen. Nur einen zulässigen Frieden anbieten.
    if ((k.standard==Standard.FIAT || k.standard==Standard.ROHSTOFF && k.goldwechselNaht && ruinen>=3) && bauten.any { it.zerstoert &&
            it.typ in listOf(BauteilTyp.FOERSTER,BauteilTyp.ACKERBAU,BauteilTyp.BRAUEREI,BauteilTyp.METZGER,
                BauteilTyp.SYNTHETIK_KOHLEWERK,BauteilTyp.KOHLEMINE) }) {
        return optionen.firstOrNull()?.second
    }
    if (k.standard==Standard.FIAT) return null
    val gefahr=optionen.mapNotNull { (wer,angebot) ->
        val angriff=eindringlinge(k,wer)
        val belagert=angriff.any { t -> t.belagert!=null && bauten.any { it.id==t.belagert } }
        val wachen=heimatschutz.count { t -> angriff.any { it.ecke.gitterAbstand(t.ecke)<=5 &&
            (it.mittel!=PANZER || t.mittel==PANZER) } }
        val verwuestet=ruinen>=2 && ruinen*4>=bauten.count { it.feld!=null } && eindringlinge(vorher,wer).isNotEmpty()
        val unterlegen=angriff.size>wachen && (ruinen>0 || angriff.size>=2 ||
            angriff.any { t -> bauten.any { it.ecke!=null && it.abstand(t.ecke)<=1 } })
        if (!belagert && !verwuestet && !unterlegen) return@mapNotNull null
        angebot to (angriff.size + if (belagert) 100 else 0)
    }.maxByOrNull { it.second }?.first
    if (gefahr==null) return k.friedensforderung(ich,optionen,vorher)
    val gebunden=k.friedenszusagen(ich)
    val deckung=k.lieferprognose(ich,listOf(GOLD),5).getValue(GOLD)-Bruch.von(gebunden.getOrDefault(GOLD,0L))
    // Ein Drittel der Deckung anbieten. Bei knappen Mitteln die Laufzeit verkürzen.
    val gold=if (deckung<Bruch.von(1)) null else {
        val budget=(deckung.z/deckung.n).min(Int.MAX_VALUE.toBigInteger()).toInt()
        val dauer=minOf(5,budget)
        Goldauflage(ich,maxOf(1,budget/3/dauer),dauer)
    }
    val korb=if (k.standard==Standard.ROHSTOFF) k.friedenskorb(ich,gebunden) else null
    val rate=if (korb!=null && (gold==null || korb.runden>=gold.runden)) korb else gold
    return rate?.let { gefahr.copy(goldauflage=it) }
}

/** Die Truppen zählen nach der Abwehr. Für fremde Vorräte und Erträge gilt die Sicht des Bots. */
private fun Kapitelstand.friedensforderung(
    ich: SpielerId, optionen: List<Pair<SpielerId,Auftrag>>, sicht: Kapitelstand,
): Auftrag? {
    if (standard!=Standard.ROHSTOFF || optionen.isEmpty()) return null
    val ritter=truppen.filter { it.mittel==RITTER }
    val eigene=ritter.filter { it.besitzer==ich }
    if (eigene.isEmpty()) return null
    val staerke=ritter.groupingBy { it.besitzer }.eachCount()
    // Bei gleichem Vorsprung zuerst den Gegner wählen, vor dessen Bauten die eigenen Ritter stehen.
    val ziele=optionen.filter { (wer,_) -> eigene.size>staerke.getOrDefault(wer,0) }
        .sortedWith(compareBy<Pair<SpielerId,Auftrag>> { (wer,_) -> staerke.getOrDefault(wer,0) }
            .thenByDescending { (wer,_) ->
                val bauten=von(wer).filterNot { it.zerstoert }
                eigene.count { t -> bauten.any { it.abstand(t.ecke)<=3 } }
            })
    for ((wer,angebot) in ziele) {
        val korb=sicht.friedenskorb(wer,sicht.friedenszusagen(wer)) ?: continue
        val vorsprung=eigene.size-staerke.getOrDefault(wer,0)
        return angebot.copy(goldauflage=korb.nachRittervorsprung(vorsprung))
    }
    return null
}

/** Erst den lieferbaren Korb festlegen, damit ein größerer Vorsprung keine Ware verdrängt. */
private fun Goldauflage.nachRittervorsprung(vorsprung: Int): Goldauflage {
    if (vorsprung>=VOLLER_ANTEIL_AB) return this
    val anteile=waren.values.sumOf { it.toLong() }*vorsprung
    fun gerundet(n: Long) = maxOf(1L,(n+VOLLER_ANTEIL_AB/2)/VOLLER_ANTEIL_AB)
    val jeRunde=gerundet(anteile)
    // Unter einer Einheit je Runde stattdessen die Laufzeit kürzen.
    val dauer=if (anteile<VOLLER_ANTEIL_AB) gerundet(runden*anteile).toInt() else runden
    val posten=waren.entries.sortedByDescending { it.value }
    val zweite=posten.getOrNull(1)
    val anteil=minOf(zweite?.value?.toLong() ?: 0L,jeRunde/2)
    val korb=buildMap {
        put(posten.first().key,(jeRunde-anteil).toInt())
        if (zweite!=null && anteil>0) put(zweite.key,anteil.toInt())
    }
    return copy(waren=korb,runden=dauer)
}

/** Auch eigene, noch unbeantwortete Angebote binden den Vorrat für die Botplanung. */
internal fun Kapitelstand.friedenszusagen(ich: SpielerId, runden: Int=Int.MAX_VALUE): Map<Rohstoff,Long> = buildMap {
    fun reserviere(w: Rohstoff, n: Long) {
        if (n>0) put(w,getOrDefault(w,0L).coerceAtMost(Long.MAX_VALUE-n)+n)
    }
    for (v in lieferungen) if (v.auflage.zahler==ich)
        for (w in v.auflage.posten.keys) reserviere(w,v.offen(w,runden))
    for (v in vertraege) {
        val rate=v.goldauflage ?: continue
        if (v.von==ich && rate.zahler==ich) for ((w,n) in rate.posten)
            reserviere(w,n.toLong()*minOf(rate.runden,runden))
    }
}

private fun Kapitelstand.friedenskorb(ich: SpielerId, gebunden: Map<Rohstoff,Long>): Goldauflage? {
    val waren=handelswaren-GOLD
    val kosten=standortkosten(ich).values
    val bindungen=reiche.getValue(ich).vorgemerkt
    val reserve=waren.associateWith { w ->
        val verplant=bindungen.sumOf { if (it.ware==w) it.menge.toLong() else 0L }
        Bruch.von(gebunden.getOrDefault(w,0L))+Bruch.von(verplant+RITTER.truppenkosten.getOrDefault(w,0))
    }
    val bedarf=waren.associateWith { w -> kosten.sumOf { it.bedarf.getOrDefault(w,0).toLong() } }
    // Jede Zwischenrate muss gedeckt sein. Vom Überschuss bleibt mindestens die Hälfte im Reich.
    val raten=waren.associateWith { Int.MAX_VALUE }.toMutableMap()
    var angebot: Goldauflage?=null
    for (dauer in 1..5) {
        val prognose=lieferprognose(ich,raten.keys,dauer)
        for ((w,menge) in prognose) {
            // Auch der laufende Zug vor der Annahme verbraucht eine Standortversorgung.
            val frei=menge-reserve.getValue(w)-Bruch.von(bedarf.getValue(w)*(dauer+1))
            val rate=frei/Bruch.von(2L*dauer)
            if (rate<Bruch.von(1)) raten.remove(w)
            else raten[w]=minOf(raten.getValue(w).toBigInteger(),rate.z/rate.n).toInt()
        }
        if (raten.isEmpty()) break
        val korb=raten.entries.sortedByDescending { it.value }.take(2).associate { it.key to it.value }
        angebot=Goldauflage(ich,0,dauer,korb)
    }
    return angebot
}

private const val ABWEHRRADIUS = 5L

/** Eine neue Außenmine darf keinen zusätzlichen Verteidigungseinsatz auslösen. */
internal fun Kapitelstand.aussenpostenSicher(b: Bau) = truppen.none {
    it.mittel!=KRIEGSSCHIFF && feinde(b.besitzer,it.besitzer) && b.abstand(it.ecke)<=ABWEHRRADIUS
}

/** Erst den Belagerer, dann Truppen an Außenbetrieben oder im Ring abfangen. */
internal fun SpielSitzung.verteidigen(ich: SpielerId, buche: (Auftrag)->Boolean) {
    fun stand() = requireNotNull(zustand.kapitel)
    val k = stand()
    val typ = k.standard.truppentyp
    if (typ !in k.truppentypen) return
    val eigene = k.von(ich)
    val orte = eigene.filter { it.ecke!=null }
    if (orte.isEmpty()) return
    val feinde = k.truppen.filter { it.mittel!=KRIEGSSCHIFF && k.feinde(ich,it.besitzer) }
    val ziele = feinde.groupBy { it.ecke }.keys.filter { e -> eigene.any { it.abstand(e)<=ABWEHRRADIUS } }
        .sortedWith(compareByDescending<KartenEcke> { e -> feinde.any { it.ecke==e && it.belagert!=null } }
            .thenBy { e -> eigene.minOf { it.abstand(e) } }
            .thenBy { e -> orte.minOf { it.abstand(e) } }
            .thenByDescending { e -> eigene.count { it.abstand(e)<=1 } })
    if (ziele.isEmpty() && k.gegner(ich).all { k.allianzkrieg(ich,it) }) return
    val bedroht = ziele.firstOrNull()
    val gegner = feinde.count { it.ecke==bedroht && it.mittel==RITTER }
    val zielstaerke = if (typ==RITTER && gegner>0) MilitaerAuswertung.verlustlosAb(gegner) else 1
    val bestand = k.truppen.filter { it.besitzer==ich && it.mittel==typ && it.belagert==null }
    val sammelpunkt = bestand.groupBy { it.ecke }.maxByOrNull { it.value.size }?.key
    val plaetze = orte.filter { typ in k.truppentypenAm(it) }.flatMap { ort ->
        zustand.aufstellecken(requireNotNull(ort.ecke)).map { ort to it }
    }.sortedWith(compareBy<Pair<Bau,KartenEcke>> { (_,e) -> bedroht?.gitterAbstand(e) ?: 0L }
        .thenByDescending { (_,e) -> e==sammelpunkt }
        .thenByDescending { (_,e) -> eigene.count { it.abstand(e)==0L } })
    // Bei entfernten Außenbetrieben zählen auch Truppen auf dem Anmarsch.
    // Ein neuer Ritter würde am nächsten Standort genau so weit entfernt starten.
    val startabstand = bedroht?.let { plaetze.firstOrNull()?.second?.gitterAbstand(it) } ?: 0L
    val bereit = bestand.count { bedroht==null || it.ecke.gitterAbstand(bedroht)<=maxOf(5L,startabstand) }
    // Nach dem Verlust des Ackers können Fleisch und Fisch noch im Bauzug Proviant liefern.
    fun proviant() {
        if (typ!=RITTER || bedroht==null) return
        val bauten=stand().von(ich)
        if (bauten.any { it.typ==BauteilTyp.METZGER && !it.zerstoert } ||
            bauten.none { !it.zerstoert && (it.bestand(FLEISCH)>0 || it.bestand(FISCH)>0) }) return
        if (zustand.planbarerVorrat(setOf(NAHRUNG)).getValue(NAHRUNG)>=zielstaerke*3) return
        val welt=requireNotNull(zustand.karte)
        val belegt=stand().belegteBaufelder(ich)
        val gefahr=zustand.bedrohteEcken(ich)
        for (ort in orte.sortedBy { it.abstand(bedroht) }) {
            val e=requireNotNull(ort.ecke)
            val feld=KartenHexagon(e,ort.radius).felder().filter {
                it !in belegt && welt.geeignet(BauteilTyp.METZGER,it) && it.sicherVor(gefahr)
            }.minByOrNull { e.ring(it) } ?: continue
            if (buche(Auftrag(BAU,bau=BauteilTyp.METZGER,feld=feld))) return
        }
    }
    if (bereit<zielstaerke) {
        val start = plaetze.distinctBy { it.first.id }.map { (ort,e) ->
            Auftrag(EINHEIT,ort.id,ecke=e,fahrzeug=typ)
        }
        fun aufstellen(): Boolean {
            if (start.any(buche)) return true
            if (typ==RITTER && zustand.planbarerVorrat(setOf(WOLLE)).getValue(WOLLE)<typ.truppenkosten.getValue(WOLLE)) {
                val pause=stand().von(ich).filter { it.typ==BauteilTyp.ANGLER && !it.pausiert && !it.zerstoert && !it.imBau }
                    .map { Auftrag(AUTO_AUS,it.id) }
                if (pause.isNotEmpty() && start.any { aktionenAtomarAnwenden((pause+it).map(zustand::auftrag)).isSuccess }) return true
            }
            return false
        }
        for (i in bereit until zielstaerke) {
            if (i>0) proviant()
            // Der letzte verfügbare Proviant soll auch noch bis zum Angreifer reichen.
            if (i>0 && typ==RITTER && zustand.planbarerVorrat(setOf(NAHRUNG)).getValue(NAHRUNG)<2+startabstand*(i+1)) break
            if (!aufstellen()) {
                proviant()
                beschaffeBedarf(ich,typ.truppenkosten,buche)
                if (!aufstellen()) break
            }
        }
    }
    proviant()
    for (ziel in ziele) {
        val wache = stand().truppen.filter { it.mittel!=KRIEGSSCHIFF && it.ecke==ziel && stand().feinde(ich,it.besitzer) }
        if (wache.isEmpty() || typ==RITTER && wache.any { it.mittel==PANZER }) continue
        val verteidiger = wache.count { it.mittel==RITTER }
        val gruppen = stand().truppen.filter { it.besitzer==ich && it.mittel in listOf(RITTER,PANZER) && it.belagert==null }
            .groupBy { it.ecke to it.mittel }.values.sortedWith(compareByDescending<List<Truppe>> { it.first().mittel==PANZER }
                .thenByDescending { it.size }.thenBy { it.first().ecke.gitterAbstand(ziel) })
        for (gruppe in gruppen) {
            val t=gruppe.first()
            if (t.mittel==RITTER && (wache.any { it.mittel==PANZER } || gruppe.size<verteidiger)) continue
            val route=try { zustand.marschauftrag(t,KartenOrt.Ecke(ziel)) } catch (_: IllegalArgumentException) { continue }
            // Nur bei unmittelbarer Gefahr die Raffinerie für einen langen
            // Marsch vorab binden. Sonst aus dem vorhandenen Vorrat vorrücken.
            if (typ==PANZER && t.mittel==PANZER && k.standard==Standard.FIAT &&
                eigene.none { it.abstand(ziel)<=1 }) {
                val diesel=stand().von(ich).filterNot { it.zerstoert }.sumOf { it.bestand(DIESEL) }
                val weg=route.via+ziel
                val n=zustand.bezahlbareSchritte(t,weg,diesel-PANZER.truppenkosten.getValue(DIESEL))
                if (n>0 && buche(route.copy(ecke=weg[n-1],via=weg.take(n-1)))) break
                continue
            }
            val verfuegbar=zustand.planbarerVorrat(setOf(t.marschkosten)).getValue(t.marschkosten)
            val jeEinheit=route.via.size+1
            val anzahl=if (t.mittel==PANZER) 1 else minOf(gruppe.size,verfuegbar/jeEinheit,
                if (verteidiger==0) 1 else MilitaerAuswertung.verlustlosAb(verteidiger))
            if (anzahl>=1 && (t.mittel==PANZER || anzahl>verteidiger ||
                    anzahl==verteidiger && eigene.any { it.abstand(ziel)<=1 })) {
                if (buche(route.copy(ritter=route.ritter.take(anzahl)))) break
            }
            // Bei einem entfernten Kutschenbetrieb in bezahlbaren Etappen heranrücken.
            if (route.via.isNotEmpty() && gruppe.size>verteidiger) {
                val n=if (t.mittel==PANZER) 1 else minOf(gruppe.size,verteidiger+1)
                val schritte=minOf(route.via.size,verfuegbar/n)
                if (schritte>0 && buche(route.copy(ritter=route.ritter.take(n),ecke=route.via[schritte-1],
                        via=route.via.take(schritte-1)))) break
            }
        }
    }
}

internal fun SpielSitzung.beschaffeBedarf(ich: SpielerId, kosten: Map<Rohstoff,Int>, buche: (Auftrag)->Boolean) {
    fun stand() = requireNotNull(zustand.kapitel)
    fun bestand(w: Rohstoff) = stand().lager(ich,null).sumOf { it.bestand(w) }
    val haefen = stand().lager(ich,null).filter { it.hafen && it.versorgt && !stand().blockiert(it) }
    val vorrat = zustand.planbarerVorrat(kosten.keys)
    for ((w,n) in kosten) {
        if (vorrat.getValue(w)>=n) continue
        val tausch = (listOf(ZIEGEL,BRETTER,GETREIDE,FLEISCH,FISCH)-w).sortedByDescending { bestand(it) }
        for (ort in haefen) {
            if (bestand(w)>=n) break
            if (stand().standard==Standard.FIAT) {
                // Auch beim Wiederaufbau die Rücklage für fällige Anleihen schützen.
                val plan=zustand.fiatImport(ich,ort.id,w,n-bestand(w))
                if (plan.isNotEmpty()) aktionenAtomarAnwenden(plan.map(zustand::auftrag))
            } else if (stand().standard==Standard.GOLDSTANDARD) {
                if (ort.modern || stand().muenzamt!=null)
                    buche(Auftrag(IMPORT,ort.id,geben=w,menge=n-bestand(w)))
            } else for (ware in tausch) {
                val (preis,_) = stand().stegpaket(ware,w,1) ?: continue
                if (bestand(ware)>preis+2 && buche(Auftrag(STEGTAUSCH,ort.id,geben=ware,nehmen=w))) break
            }
        }
        if (bestand(w)>=n || stand().angebote.any { it.von==ich && it.angebot.nehmen==w }) continue
        if (stand().standard==Standard.ROHSTOFF) {
            val abgabe = tausch.firstOrNull { bestand(it)>3 } ?: continue
            buche(Auftrag(ANGEBOT,geben=abgabe,nehmen=w,laufzeit=2))
        } else zustand.marktpreise[w]?.takeIf { it>Geld.NULL && it<=zustand.freiesKaufgeld(ich) }?.let {
            buche(Auftrag(ANGEBOT,nehmen=w,betrag=it,laufzeit=2))
        }
    }
}
