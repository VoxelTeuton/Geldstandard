package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.KUTSCHE
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

internal val Kapitelstand.goldwechselVorbereiten get() = gold.entdeckt && handel.goldpreise().keys.containsAll(grundwaren)
internal val Kapitelstand.goldwechselNaht get() = goldwechselVorbereiten && (gold.mittel ?: Bruch.von(1))<=Bruch.von(2,100)

internal val Fahrtziel.kutschenReichweite get() = (if (this is Bau) radius else 1)+5

/** Ein bereits angeschlossener Ritter erschließt alle angrenzenden Felder mit einer Kutsche. */
internal fun Kapitelstand.betriebMitAnschluss(bau: Bau, ort: Fahrtziel): List<Auftrag> = buildList {
    add(Auftrag(BAU,bau=bau.typ,feld=bau.feld))
    if (ringOrt(bau)==null) {
        if (reiche.getValue(bau.besitzer).frei.getOrDefault(KUTSCHE,0)==0) add(Auftrag(FUHRPARK,fahrzeug=KUTSCHE))
        add(Auftrag(VERBINDEN,ort.id,bau.id,fahrzeug=KUTSCHE))
    }
}

// Markt und Förster mit einer Kutsche, dazu ein Ziegel als Reserve.
internal val marktreserve=mapOf(BRETTER to 5,ZIEGEL to 3)

/** Erst die laufende Versorgung aufbauen. Auch nach dem letzten Tausch bleiben
 * mehrere Runden für neue Standorte und die Bündelung von Außenbetrieben. */
internal fun SpielSitzung.rohstoffAusbau(ich: SpielerId, anfang: Kapitelstand, gefahr: Set<KartenEcke> = zustand.bedrohteEcken(ich), bestand: (Rohstoff)->Int) {
    val vorbereiten=anfang.goldwechselVorbereiten
    val reform=anfang.goldwechselNaht
    // Entscheidend ist die tatsächliche Förderung, auch wenn eine unversorgte
    // fremde Grube in der Prognose noch Ertrag verspricht.
    val stillstand=vorbereiten && anfang.goldfelder!=null && anfang.prognose()>0 &&
        anfang.goldverlauf.abgeschlossen.takeLast(2).let { runden ->
            runden.size==2 && runden.all { r -> r.spieler.values.all { it.ertrag==0L } }
        }
    val ersatz=anfang.goldfelder.orEmpty().any { it.erschlossen && it.erschoepft }
    if (ersatz && stillstand) pruefeStillgelegteGruben(ich)
    val sicht=zustand.kapitelsicht(ich)
    val k=requireNotNull(sicht.kapitel)
    val welt=requireNotNull(sicht.karte)
    val eigene=k.von(ich)
    val orte=eigene.filter { it.ecke!=null && !it.imBau }
    val markt=orte.firstOrNull { !it.hafen } ?: return
    val netz=k.netz(markt)
    val aktiv=orte.filter { it.id in netz && it.versorgt && !k.blockiert(it) }
    val krieg=k.gegner(ich).isNotEmpty()
    val betriebe=eigene.filter { it.feld!=null && !it.zerstoert && k.zugang(it)?.id in netz }
    val bruecken=k.handelsbruecken.values.filter { it.standort in aktiv }.map { it.ritter }
    val zubringer=aktiv+bruecken
    // Nach einem Marsch oder dem Verlust einer Handelsbrücke bleiben die
    // Betriebe stehen. Frei gewordene Kutschen können sie wieder anbinden.
    if (!krieg && k.reiche.getValue(ich).frei.getOrDefault(KUTSCHE,0)>0) {
        for (bau in eigene) {
            val feld=bau.feld ?: continue
            if (bau.zerstoert || k.zugang(bau)!=null || k.goldfeld(bau)?.erschoepft==true) continue
            val ort=zubringer.filter { it.ecke!!.ring(feld)<=it.kutschenReichweite }
                .minByOrNull { it.ecke!!.ring(feld) } ?: continue
            val anschluss=Auftrag(VERBINDEN,ort.id,bau.id,fahrzeug=KUTSCHE)
            if (aktionAnwenden(zustand.auftrag(anschluss)).isSuccess) return
        }
    }
    if (bestand(BRETTER)<2 || bestand(ZIEGEL)<1 && (!reform || orte.any { it.hafen })) return
    val belegt=k.belegteBaufelder(ich)
    val nah by lazy {
        ((if (krieg) aktiv else orte.filter { it.id in netz }).flatMap { KartenHexagon(requireNotNull(it.ecke),it.radius).felder() } +
            bruecken.flatMap { angrenzendeFelder(it.ecke) }).distinct().filter { it !in belegt && it in welt.landNachPosition }
    }
    val fern by lazy {
        zubringer.flatMap {
            KartenHexagon(requireNotNull(it.ecke),it.kutschenReichweite).felder()
        }.distinct().filter { it !in belegt && it in welt.landNachPosition }
    }
    fun hat(typ: BauteilTyp)=eigene.any { it.typ==typ && !it.zerstoert && k.goldfeld(it)?.erschoepft!=true }
    fun leistung(typ: BauteilTyp)=betriebe.filter { it.typ==typ && !it.pausiert }.sumOf { k.laufzahl(it) }
    fun baue(t: BauteilTyp): Boolean {
        fun geeignet(f: KartenFeld)=f.sicherVor(gefahr) && welt.geeignet(t,f) && (t!=GOLDMINE || !k.goldErschoepft(f))
        if (t==GOLDMINE && ersatz) {
            // In diesem Zug aufgegebene Gruben nicht sofort wieder errichten.
            if (anfang.von(ich).any { it.typ==GOLDMINE && anfang.goldfeld(it)?.erschoepft!=true }) return false
            return baueErsatzmine(ich,fern.filter(::geeignet))
        }
        // Sichtbare Lagerstätten für ihre Gruben frei halten, den Innenring für Erzeuger nutzen.
        val feld=nah.asSequence().filter(::geeignet)
            .minWithOrNull(compareBy<KartenFeld> { t.benoetigtesVorkommen==null && welt.vorkommenAn(it)!=null }
                .thenBy { f -> orte.minOf { it.ecke!!.ring(f) } })
        if (feld!=null) return aktionAnwenden(zustand.auftrag(Auftrag(BAU,feld=feld,bau=t))).isSuccess
        if (t.benoetigtesVorkommen==null && t !in listOf(ANGLER,FOERSTER,ACKERBAU,VIEHHOF)) return false
        val kandidaten=fern.filter(::geeignet)
        val (ort,ziel)=zubringer.mapNotNull { ort ->
            val start=requireNotNull(ort.ecke)
            val f=kandidaten.minByOrNull { start.ring(it) } ?: return@mapNotNull null
            if (start.ring(f)<=ort.kutschenReichweite) ort to f else null
        }.minByOrNull { (ort,f) -> ort.ecke!!.ring(f) } ?: return false
        val bau=k.neubau(k.nummer,ich,t,feld=ziel)
        return aktionenAtomarAnwenden(k.betriebMitAnschluss(bau,ort).map(zustand::auftrag)).isSuccess
    }
    val bedarf=k.standortkosten(ich,marktpreise=sicht.marktpreise,welt=welt).filterKeys { it in netz }.values
    fun kosten(w: Rohstoff)=bedarf.sumOf { it.bedarf.getOrDefault(w,0) }
    val holz=leistung(FOERSTER)-kosten(STAMM)
    val vieh=leistung(VIEHHOF)
    val nahrung=minOf(leistung(ACKERBAU)/2,leistung(BRAUEREI))+minOf(vieh,leistung(METZGER))
    val knapp=nahrung<kosten(NAHRUNG)
    val ziegel=minOf(leistung(LEHMINE),leistung(ZIEGELBRENNER))-kosten(ZIEGEL)
    val ausbau by lazy { Rohstoffnetz(sicht,ich,aktiv,betriebe,belegt,bestand,gefahr) }

    // Ein Markt entlastet den ersten vor der nächsten Betreuungsstufe.
    // Weitere Stege lohnen sich mit zusätzlichen Betrieben und Handelsplätzen.
    val maerkte=orte.count { !it.hafen }
    val stege=orte.size-maerkte
    // Die für den Eigenverbrauch der Standorte gebauten Förster sind kein neuer Absatzmarkt.
    val wirtschaft=betriebe.count { it.typ!=FOERSTER }
    val mehrMarkt=wirtschaft>=8*maerkte ||
        maerkte>=2 && stege>0 && wirtschaft>=6*maerkte && ausbau.aussen.isNotEmpty()
    val mehrSteg=stege==0 || stege<maerkte && wirtschaft>=6*(stege+1)
    val bereit=markt in aktiv && k.expansionsrisiko(ich)==0 && eigene.none { it.imBau }
    val schaden=eigene.any { it.zerstoert }
    val ausbaubar=bereit && !krieg && !schaden
    val zweiterMarkt=(ausbaubar || bereit && krieg && schaden) && maerkte==1 && !reform && !stillstand && wirtschaft>=7
    if (!krieg) {
        if (leistung(ACKERBAU)<2 && hat(BRAUEREI) && baue(ACKERBAU)) return
        if (holz<1 && hat(SCHREINER) && baue(FOERSTER)) return
        if ((knapp || zweiterMarkt) && vieh>0 && !hat(METZGER) && baue(METZGER)) return
    }
    // Vor der nächsten Betreuungsstufe zuerst den zweiten Markt versorgen.
    // Bis zur Gründung das Baumaterial nicht für weitere Nebenbetriebe ausgeben.
    if (zweiterMarkt && nahrung>kosten(NAHRUNG)) {
        if (ausbau.gruenden(this,BAHNHOF,holz)) return
        // Mit Gold im vollen Startlager wird sonst der Baustoffnachschub am Zugende verworfen.
        if (!hat(LAGER) && markt.platz-markt.lager.values.sum()<4 && baue(LAGER)) return
        if (!vorbereiten && marktreserve.any { (w,n) -> bestand(w)<n }) return
    }
    if (!vorbereiten || krieg || stillstand) {
        val ziele=buildList {
            if (krieg && k.gold.entdeckt) {
                if (bestand(EISEN)==0) add(EISENMINE)
                if (bestand(WOLLE)==0) add(VIEHHOF)
            }
            add(GOLDMINE)
            if (stillstand && !krieg) return@buildList
            if (k.gold.entdeckt) { add(KOHLEMINE); add(EISENMINE) }
            addAll(listOf(VIEHHOF,ANGLER,WINDMUEHLE,LAGER))
        }
        for (t in ziele) if (!hat(t) && baue(t)) return
    }
    if (!ausbaubar) return
    val kurse=k.handel.goldpreise()
    if (reform && orte.any { it.hafen } && (bestand(BRETTER)<9 || bestand(ZIEGEL)<7)) return
    if (vieh>0 && !hat(METZGER) && (FLEISCH in kurse && FISCH in kurse || bestand(NAHRUNG)<3) && baue(METZGER)) return
    if (reform && stege==0 && holz>=2 && bestand(BRETTER)>=markt.hauptbahnhofKosten.getValue(BRETTER)+2 &&
        stegAnschliessen(markt)) return
    if (!zweiterMarkt && mehrMarkt && nahrung>kosten(NAHRUNG) && ausbau.gruenden(this,BAHNHOF,holz)) return
    if (mehrSteg && wirtschaft>=8 && ausbau.gruenden(this,HAFEN,holz)) return
    if (vorbereiten && !reform && orte.size>1 && !hat(GOLDMINE) && ausbau.bezahlbar(3,1) && baue(GOLDMINE)) return
    if (ausbau.ritteranschluss(this)) return
    if (vorbereiten && !ausbau.bezahlbar(2,1)) return
    if (mehrMarkt && nahrung<=kosten(NAHRUNG) && vieh<3 && hat(METZGER) &&
        betriebe.none { it.typ==VIEHHOF && it.pausiert } && baue(VIEHHOF)) return
    if (ziegel>0 && holz<2 && mehrMarkt && ausbau.aussen.isNotEmpty() && baue(FOERSTER)) return
    if (ziegel>0 && k.gold.entdeckt && !hat(EISENMINE) && baue(EISENMINE)) return
    if (ziegel>0 && k.gold.entdeckt && !hat(KOHLEMINE) && baue(KOHLEMINE)) return
}

/** Eine Entscheidung aus der Sicht des aktiven Bots. Die nächste Suche beginnt
 * nach jeder Buchung mit einem neuen Stand, einschließlich frei gewordener Kutschen. */
private class Rohstoffnetz(
    private val sicht: SpielZustand, private val ich: SpielerId, private val orte: List<Bau>, private val betriebe: List<Bau>,
    private val belegt: Set<KartenFeld>, private val bestand: (Rohstoff)->Int, private val gefahr: Set<KartenEcke>,
) {
    private val k=requireNotNull(sicht.kapitel)
    private val welt=requireNotNull(sicht.karte)
    private val reich=k.reiche.getValue(ich)
    private val markt=orte.first { !it.hafen }
    val aussen=betriebe.filter { k.ringOrt(it)==null }.associateBy { requireNotNull(it.feld) }
    private val ringe by lazy {
        orte.flatMap { KartenHexagon(requireNotNull(it.ecke),it.radius).felder() }.toSet() +
            k.handelsbruecken.values.filter { it.standort in orte }.flatMap { angrenzendeFelder(it.ritter.ecke) }
    }
    private val frei=reich.frei.getOrDefault(KUTSCHE,0)
    private val reserve=when {
        k.goldwechselNaht -> markt.hauptbahnhofKosten.mapValues { (w,n) -> n+3*umbau.getValue(w) }
        k.goldwechselVorbereiten -> markt.hauptbahnhofKosten.mapValues { (w,n) -> n+umbau.getValue(w) }
        else -> mapOf(ZIEGEL to 1)
    }

    fun bezahlbar(bretter: Int, ziegel: Int)=
        bestand(BRETTER)>=bretter+reserve.getOrDefault(BRETTER,0) && bestand(ZIEGEL)>=ziegel+reserve.getOrDefault(ZIEGEL,0)

    /** Während der Bauphase entfällt der Unterhalt. Vor der Buchung beide
     * Zustände prüfen, einschließlich der neuen Betreuungsstufe. */
    private fun umsetzen(sitzung: SpielSitzung, plan: List<Auftrag>): Boolean {
        if (k.fairnessModus && reich.expansion.punkte+plan.count { it.vorgang==BAU }>3) return false
        val probe=try {
            plan.fold(sicht) { z,a -> KapitelRegeln.schritt(z,z.auftrag(a)).zustand }
        } catch (_: IllegalArgumentException) {
            return false
        }
        val stand=requireNotNull(probe.kapitel)
        val jetzt=probe.kapitelZugplan()
        if (jetzt.hinweis!=null || orte.any { jetzt.versorgung[it.id]!=true }) return false
        val fertig=stand.copy(bauten=stand.bauten.map {
            if (it.besitzer==ich && it.imBau) it.copy(imBau=false,versorgt=true) else it
        })
        val netz=fertig.netz(markt)
        if (gefahr.isNotEmpty() && fertig.fahrten.any { f -> f.mittel==KUTSCHE && f.nach>=k.nummer &&
                fertig.kutschenpfad(welt,f).isEmpty() }) return false
        if (fertig.von(ich).any { it.id>=k.nummer && fertig.zugang(it)?.id !in netz }) return false
        val bilanz=probe.copy(kapitel=fertig).kapitelZugplan()
        if (bilanz.hinweis!=null || netz.any { bilanz.versorgung[it]!=true } ||
            bilanz.engpaesse.any { l -> l.standorte.any { it in netz } && l.runden<3 }) return false
        return sitzung.aktionenAtomarAnwenden(plan.map(sitzung.zustand::auftrag)).isSuccess
    }

    private data class Platz(val ort: Bau, val ecke: KartenEcke, val betrieb: Auftrag?, val punkte: Int, val entfernung: Long)

    fun gruenden(sitzung: SpielSitzung, typ: BauteilTyp, holz: Int): Boolean {
        val neu=k.neubau(k.nummer,ich,typ)
        val kosten=neu.baukosten()
        // Einen Stamm pro Runde für den Schreiner übrig lassen.
        val fehlt=neu.fixkosten().getValue(STAMM)+1-holz
        val bretter=kosten.getValue(BRETTER)+if (fehlt>0) holzbau.getValue(BRETTER) else 0
        val ziegel=kosten.getOrDefault(ZIEGEL,0)+if (fehlt>0) holzbau.getValue(ZIEGEL) else 0
        if (fehlt>2 || !bezahlbar(bretter,ziegel)) return false
        val sperre=k.bauten.filter { it.ecke!=null }.flatMapTo(hashSetOf()) { b ->
            // Vier Kanten zur künftigen Zentrale, damit der spätere Bahnanschluss möglich bleibt.
            KartenHexagon(requireNotNull(b.ecke),if (b.id==markt.id) 3 else 2).felder().flatMap { it.ecken() }
        }
        val plaetze=mutableListOf<Platz>()
        val zentrum=requireNotNull(markt.ecke)
        val gruben=listOf(GOLDMINE,KOHLEMINE,EISENMINE).filter { typ ->
            k.betriebFreigegeben(typ) && betriebe.none { it.typ==typ && k.goldfeld(it)?.erschoepft!=true }
        }
        for (ort in orte) {
            val start=requireNotNull(ort.ecke)
            val reichweite=ort.kutschenReichweite+neu.radius
            val ecken=KartenHexagon(start,reichweite).felder().asSequence().filter { it in welt.landNachPosition }
                .flatMap { it.ecken() }.distinct()
            for (e in ecken) {
                if (!sperre.add(e) || e in gefahr || welt.istSpezialfeldMittelpunkt(e) || neu.hafen && !welt.kueste(e)) continue
                val innen=angrenzendeFelder(e)
                val felder=KartenHexagon(e,neu.radius).felder().filter {
                    it !in ringe && it in welt.landNachPosition && it.sicherVor(gefahr) && (it !in belegt || it in aussen)
                }
                val wald=if (fehlt>0) felder.filter { it !in belegt && welt.geeignet(FOERSTER,it) && (it in innen || fehlt==1) }
                    .minByOrNull { (if (it in innen) 0 else 1) + (if (welt.vorkommenAn(it)!=null) 2 else 0) }
                    ?: continue else null
                val entlastung=felder.count { it in aussen }
                val kutsche=frei==0 && entlastung==0
                if (kutsche && !bezahlbar(bretter+KUTSCHE.fuhrparkkosten.getValue(BRETTER),ziegel)) continue
                val vorkommen=felder.filter { it!=wald && it !in belegt && !k.goldErschoepft(it) &&
                    welt.vorkommenAn(it) in listOf(VorkommensArt.GOLD,VorkommensArt.KOHLE,VorkommensArt.EISENERZ) }
                if (entlastung==0 && vorkommen.isEmpty() && felder.size<gruendung.size) continue
                val betrieb=when {
                    wald!=null -> Auftrag(BAU,feld=wald,bau=FOERSTER)
                    entlastung>0 || neu.hafen -> null
                    else -> {
                        // Bei ausreichendem Holzertrag gleich die erste Grube erschließen.
                        val wagen=if (kutsche) KUTSCHE.fuhrparkkosten.getValue(BRETTER) else 0
                        if (!bezahlbar(bretter+holzbau.getValue(BRETTER)+wagen,ziegel+holzbau.getValue(ZIEGEL))) null
                        else gruben.firstNotNullOfOrNull { t ->
                            vorkommen.firstOrNull { welt.geeignet(t,it) }?.let { Auftrag(BAU,feld=it,bau=t) }
                        }
                    }
                }
                // Ein freier Produktionsring lohnt sich auch ohne neue Lagerstätte.
                if (!neu.hafen && betrieb==null && entlastung==0 && felder.size<gruendung.size) continue
                val entfernung=zentrum.gitterAbstand(e)
                val punkte=(if (betrieb?.bau in gruben) 12 else 0)+12*entlastung+6*vorkommen.size+minOf(felder.size,12)+
                    (if (wald in innen) 4 else 0)-2*entfernung.toInt()
                plaetze+=Platz(ort,e,betrieb,punkte,entfernung)
            }
        }
        // Auf engen Karten muss wenigstens ein Markt auch nach dem Ausbau
        // der Nachbarreiche noch Platz für den Hauptbahnhof haben.
        val nachbarn=k.bauten.filter { it.besitzer!=ich && !it.hafen }.mapNotNull { it.ecke }
        fun ausbaubar(e: KartenEcke)=nachbarn.none { it.gitterAbstand(e)<4 }
        val ausweichen=!neu.hafen && orte.none { !it.hafen && (ausbaubar(it.ecke!!) ||
            benachbarteEcken(it.ecke!!).any(::ausbaubar)) }
        val sortiert=plaetze.sortedWith(compareByDescending<Platz> { ausweichen && ausbaubar(it.ecke) }
            .thenByDescending { it.punkte }.thenBy { it.entfernung }.thenBy { it.ecke })
        for ((ort,e,betrieb) in sortiert.asSequence().filter { k.ringsperre(ich,ecke=it.ecke)==null }.take(8)) {
            val plan=buildList {
                add(Auftrag(BAU,ecke=e,bau=typ))
                // Beim Bauen enden alte Einzelfahrten innerhalb des neuen Rings automatisch.
                if (frei==0 && aussen.keys.none { e.ring(it)<=neu.radius }) add(Auftrag(FUHRPARK,fahrzeug=KUTSCHE))
                add(Auftrag(VERBINDEN,ort.id,neu.id,fahrzeug=KUTSCHE))
                if (betrieb!=null) add(betrieb)
            }
            if (umsetzen(sitzung,plan)) return true
        }
        return false
    }

    private data class Posten(val ecke: KartenEcke, val ort: Bau, val ritter: Truppe?,
                              val fahrten: List<Fahrt>, val neu: List<Auftrag>, val abstand: Long)

    /** Eine einzige Zuleitung kann mehrere bisherige Einzelfahrten ersetzen.
     * Wachen bleiben an ihrer Ecke. Neue Ritter nur für einen gemeinsamen Ring anwerben. */
    fun ritteranschluss(sitzung: SpielSitzung): Boolean {
        val wachen=k.truppen.filter { it.besitzer==ich && it.mittel==Fahrzeug.RITTER &&
            it.id !in k.handelsbruecken && it.belagert==null }.associateBy { it.ecke }
        val proviant=bestand(NAHRUNG)-maxOf(2,orte.sumOf { it.fixkosten().getOrDefault(NAHRUNG,0) })
        val kosten=Fahrzeug.RITTER.truppenkosten
        val werben=Fahrzeug.RITTER in k.truppentypen && bestand(EISEN)>=kosten.getValue(EISEN) &&
            proviant>kosten.getValue(NAHRUNG) && k.handelsbruecken.values.count { it.ritter.besitzer==ich }<orte.count { !it.hafen }
        if (!werben && wachen.isEmpty()) return false
        val ziele=buildList {
            if (betriebe.none { it.typ==EISENMINE }) add(EISENMINE)
            if (betriebe.none { it.typ==KOHLEMINE }) add(KOHLEMINE)
            if (betriebe.count { it.typ==FOERSTER }<orte.size+1) add(FOERSTER)
            if (betriebe.count { it.typ==VIEHHOF }<2) add(VIEHHOF)
        }
        val ecken=(wachen.keys+aussen.keys.flatMap { it.ecken() }).toMutableSet()
        val erze=ziele.mapNotNull { it.benoetigtesVorkommen }
        if (werben && erze.isNotEmpty()) for (ort in orte) {
            val felder=KartenHexagon(requireNotNull(ort.ecke),ort.kutschenReichweite+2).felder()
            for (feld in felder) if (feld !in belegt && welt.vorkommenAn(feld) in erze) ecken.addAll(feld.ecken())
        }
        val plaetze=ecken.mapNotNull { e ->
            val wache=wachen[e]
            if (wache==null && !werben) return@mapNotNull null
            val ort=orte.minBy { it.ecke!!.gitterAbstand(e) }
            val abstand=ort.ecke!!.gitterAbstand(e)
            if (abstand !in 1L..(ort.kutschenReichweite+1).toLong() || wache==null && abstand-1+kosten.getValue(NAHRUNG)>proviant)
                return@mapNotNull null
            val felder=angrenzendeFelder(e).filterNot { it in ringe }
            val fahrten=felder.mapNotNull { f -> aussen[f]?.let { b -> k.fahrten.find { it.nach==b.id && it.mittel==KUTSCHE } } }
            val neu=mutableListOf<Auftrag>()
            for (typ in ziele) {
                if (fahrten.size+neu.size>=2) break
                val feld=felder.firstOrNull { f -> f !in belegt && neu.none { it.feld==f } && welt.geeignet(typ,f) &&
                    (typ.benoetigtesVorkommen!=null || welt.vorkommenAn(f)==null) } ?: continue
                neu+=Auftrag(BAU,feld=feld,bau=typ)
            }
            if (fahrten.size+neu.size<2 && (wache==null || neu.isEmpty())) return@mapNotNull null
            val wagen=if (fahrten.isEmpty() && frei==0) KUTSCHE.fuhrparkkosten.getValue(BRETTER) else 0
            if (!bezahlbar(neu.size*holzbau.getValue(BRETTER)+wagen,neu.size*holzbau.getValue(ZIEGEL))) return@mapNotNull null
            Posten(e,ort,wache,fahrten,neu,abstand)
        }.sortedWith(compareByDescending<Posten> { it.ritter!=null }.thenByDescending { it.fahrten.size }
            .thenBy { it.abstand }.thenBy { it.ecke })
        for ((ziel,ort,wache,fahrten,neu) in plaetze.asSequence().filter { k.ringsperre(ich,ecke=it.ecke)==null }.take(8)) {
            val plan=mutableListOf<Auftrag>()
            if (wache==null) {
                val start=sicht.aufstellecken(requireNotNull(ort.ecke)).minByOrNull { it.gitterAbstand(ziel) } ?: continue
                if (bestand(WOLLE)==0) {
                    for (b in betriebe.filter { it.typ==ANGLER && !it.pausiert }) plan+=Auftrag(AUTO_AUS,b.id)
                }
                plan+=Auftrag(EINHEIT,ort.id,ecke=start,fahrzeug=Fahrzeug.RITTER)
                if (start!=ziel) {
                    val t=Truppe(k.nummer,ich,Fahrzeug.RITTER,start)
                    val weg=try { sicht.marschauftrag(t,KartenOrt.Ecke(ziel)) } catch (_: IllegalArgumentException) { continue }
                    val marsch=weg.copy(ritter=listOf(t.id))
                    if (sicht.marschbedarf(t,marsch)+kosten.getValue(NAHRUNG)>proviant) continue
                    plan+=marsch
                }
            }
            if (frei==0) {
                val f=fahrten.firstOrNull()
                plan+=if (f==null) Auftrag(FUHRPARK,fahrzeug=KUTSCHE) else Auftrag(KUTSCHENFAHRT_BEENDEN,f.von,f.nach)
            }
            plan+=Auftrag(VERBINDEN,ort.id,wache?.id ?: k.nummer,fahrzeug=KUTSCHE)
            plan+=neu
            if (umsetzen(sitzung,plan)) return true
        }
        return false
    }
}
