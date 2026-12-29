package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.kapitel.*

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand

/** Die KI führt denselben Satz prüfbarer Aufträge aus wie der lokale Spieler. */
internal fun SpielSitzung.kapitelBotZug(): Boolean {
    val s=zustand.aktiverSpieler ?: return false
    val bot = zustand.spieler.first { it.id==s }
    if(bot.steuerung!=SpielerSteuerung.BOT) return false
    if (zustand.spielabschnitt==Spielabschnitt.RUNDE_NULL) {
        val aufstellung = zustand.kapitelsicht(s).botAufstellung()
        aktionenAtomarAnwenden(aufstellung.map(zustand::auftrag)).getOrThrow()
        return true
    }
    val taeter = zustand.neueBrandstifter(s)
    val bisherigeGegner = requireNotNull(zustand.kapitel).gegner(s)
    val provokation = taeter - bisherigeGegner
    // Kein Beistand für den Brandstifter. Ein angenommener Frieden bleibt bestehen.
    for (vertrag in requireNotNull(zustand.kapitel).vertraege.filter { it.an == s }) {
        val aktuell = requireNotNull(zustand.kapitel)
        if (vertrag !in aktuell.vertraege) continue
        val rate=vertrag.goldauflage
        val ja = when {
            rate!=null && rate.zahler==s -> aktuell.akzeptiertFriedensforderung(vertrag.von,rate)
            vertrag.art==HANDELSBUENDNIS -> vertrag.von !in taeter && zustand.handelsboykott(s,vertrag.von)==null && !aktuell.feinde(s,vertrag.von)
            else -> vertrag.art==FRIEDENSANGEBOT || vertrag.von !in taeter &&
                (vertrag.art != KRIEGSBEITRITT || aktuell.gegner(s).isEmpty())
        }
        aktionAnwenden(zustand.auftrag(vertrag.antwort(ja))).getOrThrow()
    }
    if (provokation.isNotEmpty()) reagiereAufBrand(bot,provokation)
    val sicht=zustand.kapitelsicht(s)
    val welt=requireNotNull(sicht.karte)
    val k=requireNotNull(sicht.kapitel)
    val orte=k.von(s).filter { it.ecke!=null }
    fun buche(a: Auftrag) = aktionAnwenden(zustand.auftrag(a)).isSuccess
    val alt=k.standard==ROHSTOFF
    val krieg=k.gegner(s).isNotEmpty()
    val truppenreserve=if (krieg) k.standard.truppentyp.truppenkosten else emptyMap()
    if (krieg) {
        verteidigen(s,::buche)
        zustand.friedensinitiative(s,k)?.let(::buche)
    }
    val zusagen=requireNotNull(zustand.kapitel).friedenszusagen(s)
    fun bestand(w: Rohstoff): Int {
        val stand=requireNotNull(zustand.kapitel)
        val frei=if (stand.standard==FIAT && w!=GOLD) stand.lager(s,null).sumOf { it.bestand(w) } else {
            val gesperrt=stand.bauten.sumOf { if (it.zerstoert && it.besitzer==s) it.bestand(w) else 0 }
            zustand.spieler.first { it.id==s }.rohstoffe.getOrDefault(w,0)-gesperrt
        }
        if (w==GOLD || w !in zusagen) return frei
        return (frei-zusagen.getValue(w)).coerceAtLeast(0L).toInt()
    }
    // Erst vorhandenes Grubengold abholen. Eine leere Grube bindet sonst weiter
    // Kutschen und Baustoffe und müsste für die Reform sogar renoviert werden.
    for (grube in k.von(s).filter { k.goldfeld(it)?.erschoepft==true && it.grubengold==0 }) {
        buche(Auftrag(ABRISS,grube.id,bestaetigt=true))
    }
    val gesichert=requireNotNull(zustand.kapitel)
    val goldreserve=zusagen.getOrDefault(GOLD,0L)
    fun freiesGold(): Int {
        if (goldreserve==0L) return bestand(GOLD)
        val stand=requireNotNull(zustand.kapitel)
        val frei=(stand.goldvorrat(s)-goldreserve).coerceAtLeast(0)
        val ueberhang=stand.reiche.getValue(s).ueberhang-k.faelligesGold(s)
        return minOf(bestand(GOLD).toLong(),maxOf(frei,ueberhang)).toInt()
    }
    val gefahr=zustand.bedrohteEcken(s)
    // Beim Kapitelwechsel gehen die Kutschen verloren. Ohne eigene Zentrale
    // scheidet das Reich aus, deshalb erst danach die übrigen Schäden beheben.
    val gruendung=k.standard==GOLDSTANDARD && gesichert.hauptstadt(s)==null
    val ersatz=krieg && !gruendung && gesichert.von(s).any { it.zerstoert } && kriegsersatz(s,gefahr,::bestand)
    if (k.standard==FIAT && !ersatz) lokaleVersorgungErgaenzen(s,gefahr)
    if (!krieg && !gruendung) for (b in gesichert.von(s).filter { it.zerstoert }
        .sortedByDescending { if (k.standard==FIAT) it.typ in listOf(FOERSTER,KOHLEMINE,SYNTHETIK_KOHLEWERK,
            SCHREINER,ACKERBAU,BRAUEREI,METZGER) && gesichert.ringOrt(it)?.id==gesichert.hauptstadt(s)?.id
            else it.typ in listOf(ACKERBAU,BRAUEREI,EISENMINE,VIEHHOF,STAHLFABRIK,RAFFINERIE) }) {
        // Wenn Baustoffe fehlen, haben lebenswichtige Reparaturen
        // Vorrang vor Goldförderung und bereits gedecktem Holzbedarf.
        if (k.standard==FIAT && gesichert.reparaturVerschiebbar(b) &&
            SYNTHETIK_KOHLEWERK.kosten.any { (w,n) -> bestand(w)<n+b.baukosten().getOrDefault(w,0) }) {
            beschaffeBedarf(s,SYNTHETIK_KOHLEWERK.kosten,::buche)
            continue
        }
        val reparatur = Auftrag(REPARIEREN,b.id)
        if (!buche(reparatur) && (alt || k.standard==FIAT)) {
            beschaffeBedarf(s,b.baukosten(),::buche)
            buche(reparatur)
        }
    }
    if (alt && !krieg && bot.botProfil==BotProfil.VORSICHTIG) brandwache(s,::buche)
    val vorbereiten = k.goldwechselVorbereiten
    val markt = orte.firstOrNull { !it.hafen }
    val reform = alt && k.goldwechselNaht
    val marktSparen=alt && !krieg && !vorbereiten && orte.count { !it.hafen }==1 &&
        k.von(s).any { it.typ==METZGER && !it.zerstoert }
    fun baureserve(w: Rohstoff)=if (marktSparen) marktreserve.getOrDefault(w,0) else 0
    for(g in k.angebote.sortedByDescending { k.handelspartner(s,it.von) }) {
        val a=g.angebot
        if(g.von==s || a.vorgang!=ANGEBOT || !k.standard.erlaubtWarenhandel(a) || a.nehmen==null) continue
        if (a.istTausch && a.gegenmenge>a.menge) continue
        if (!a.istTausch && a.betrag<(zustand.marktpreise[a.nehmen] ?: continue)*a.gegenmenge) continue
        if (k.standard==FIAT && a.nehmen==DIESEL && a.geben==null) continue
        if (k.feinde(s,g.von) || zustand.handelsboykott(s,g.von)!=null) continue
        val abgabe=requireNotNull(a.nehmen)
        val grenze = if (k.standard==FIAT) when (abgabe) {
            NAHRUNG,KOHLE -> 6
            BRETTER,STAMM -> 3
            ZIEGEL -> 2
            else -> 0
        } else when(abgabe) {
            NAHRUNG -> 3
            KOHLE -> if (vorbereiten) 6 else 0
            BRETTER, ZIEGEL -> if (reform && markt!=null && orte.size>1)
                markt.hauptbahnhofKosten.getValue(abgabe)+orte.size-1 else baureserve(abgabe)
            else -> 0
        }
        val frei = if (abgabe==GOLD) freiesGold() else bestand(abgabe)
        if(frei-a.gegenmenge>=maxOf(grenze,truppenreserve.getOrDefault(abgabe,0))) buche(Auftrag(ANNEHMEN,g.id))
    }
    // Ein kurzer Goldstandard kann die Kutschen schon am nächsten Rundenende stilllegen.
    // Nach der Grundversorgung das Baumaterial der weiteren Standorte zurückhalten.
    fun finanzierbar(kosten: Map<Rohstoff,Int>): Boolean {
        if (k.standard==FIAT) return SYNTHETIK_KOHLEWERK.kosten.all { (w,n) ->
            bestand(w)>=n+kosten.getOrDefault(w,0)
        }
        if (k.standard!=GOLDSTANDARD) return true
        val nebenorte=zustand.kapitel!!.von(s).count { it.ecke!=null && !it.modern }
        return nebenorte==0 || umbau.all { (w,n) -> bestand(w)>=n*nebenorte+kosten.getOrDefault(w,0) }
    }
    // Ein zusätzliches Lager am künftigen Hauptbahnhof schafft Platz für Vorräte.
    fun bauen(typ: BauteilTyp, ort: Bau, radius: Int): Boolean {
        if (!finanzierbar(typ.kosten)) {
            // Ohne die erste Kohlequelle kommt auch der Ausbau der Außenorte zum Erliegen.
            if (typ!=SYNTHETIK_KOHLEWERK || bestand(KOHLE)>=3*ort.fixkosten().getOrDefault(KOHLE,0)) return false
            val stand=requireNotNull(zustand.kapitel)
            if (stand.von(s).any { (it.typ==SYNTHETIK_KOHLEWERK || it.typ==KOHLEMINE && it.modern) &&
                !it.zerstoert && stand.zugang(it)?.id==ort.id }) return false
        }
        val e = ort.ecke!!
        val belegt = zustand.kapitel!!.belegteBaufelder(s)
        val feld = welt.landNachPosition.keys.asSequence().filter {
            it !in belegt && it.sicherVor(gefahr) && welt.geeignet(typ,it) && e.ring(it)<=radius
        }.minByOrNull { e.ring(it) } ?: return false
        val stand=requireNotNull(zustand.kapitel)
        val bau=stand.neubau(stand.nummer,s,typ,feld=feld)
        val plan=stand.betriebMitAnschluss(bau,ort)
        return aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess
    }
    if(vorbereiten && markt!=null && !markt.modern) {
        if(alt && bestand(BRETTER)>=3 && bestand(ZIEGEL)>=1) {
            if(k.von(s).none { it.typ==LAGER }) bauen(LAGER,markt,4)
        }
        if(alt && bestand(KOHLE)<6 && bestand(BRETTER)>4 && k.angebote.none { it.von==s && it.angebot.nehmen==KOHLE })
            buche(Auftrag(ANGEBOT,geben=BRETTER,nehmen=KOHLE))
    }
    if (reform && markt!=null && !krieg) marktFreistellen(markt)
    if(!alt) {
        // Wenn nach der Erschöpfung die Reserve fehlt, eigenes Gold aus alten
        // Tresoren in kleinen Mengen verkaufen. Offene Zusagen bleiben gedeckt.
        if (k.standard==GOLDSTANDARD && goldreserve==0L &&
            (k.muenzamt!=null || k.goldfelder!=null && sicht.fiatausblick()?.let { it.renoviert && it.fehlt.signum()>0 }==true)) {
            for (bank in k.von(s).filter { !it.modern && !it.zerstoert && it.typ==GESCHAEFTSBANK }) {
                val kg = bank.einlagen.getOrDefault(s,0)
                if (kg>0) buche(Auftrag(AUSLAGERN,bank.id,menge=minOf(kg,3)))
            }
        }
        val amt=k.muenzamt
        if (amt!=null && goldreserve==0L) {
            val bank=k.kipper(s).firstOrNull()
            if (bank!=null) for (p in amt.praegungen) {
                val wert=amt.beutel(s).bestand(p.runde)
                if (wert>Geld.NULL && amt.aktuell.ausbeute(p.feingold(wert))>wert)
                    buche(Auftrag(SCHMELZEN,bank.id,ziel=p.runde,betrag=wert))
            }
        }
        val kg=freiesGold()
        if (amt==null && kg>0) buche(Auftrag(VERKAUFEN,menge=kg))
        if (amt!=null && (kg>0 || zustand.kapitel!!.muenzamt!!.beutel(s).restMg>=amt.aktuell.mgProCent))
            buche(Auftrag(PRAEGEN,menge=kg))
        val schulden=k.schulden.filter { it.von==s && (!it.inGold || k.standard==FIAT) }
        val ruecklage=schulden.fold(Geld.NULL) { summe,d -> summe+zustand.vertragswert(d,d.tilgungsbetrag(d.faellig)) }
        if (ruecklage>Geld.NULL) zustand.tilgungsexport(s,ruecklage)?.let(::buche)
        if (k.hauptstadt(s)==null) hauptbahnhofPlanen(s)
        val vorImport = zustand.kapitel!!.hauptstadt(s)
        val steg=orte.firstOrNull { it.hafen && it.versorgt && !k.blockiert(it) && (it.modern || amt!=null) }
        if (k.standard==GOLDSTANDARD && steg!=null && schulden.none { it.faellig<=zustand.rundenzähler }) {
            val bedarf=listOf(KOHLE,STAMM,NAHRUNG,EISEN,ZIEGEL,BRETTER).sortedBy { w ->
                // Importe können die fehlende erste Betriebsrunde der Zentrale ermöglichen.
                if (vorImport==null && bestand(w)<HAUPTBAHNHOF.verbrauch.getOrDefault(w,0)) -1 else bestand(w)
            }
            val netz=k.netz(steg)
            val engpass=zustand.kapitelZugplan().engpaesse.filter { l -> l.runden<3 && l.standorte.any { it in netz } }
                .sortedBy { it.runden }.map { it.ware }
            val gruendungskosten=if (vorImport!=null || markt==null) emptyList() else
                markt.hauptbahnhofKosten.filter { (w,n) -> bestand(w)<n }.keys.toList()
            val knapp=(gruendungskosten+engpass+bedarf.filter { bestand(it)<6 })
                .distinct().filter { it !in k.exporte && (zustand.marktpreise[it] ?: Geld.NULL)>Geld.NULL }
            val gekauft=knapp.any { ware ->
                val plan=zustand.importMitRuecklage(s,steg.id,ware,ruecklage)
                plan.isNotEmpty() && aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess
            }
            if (!gekauft) zustand.importAnleihe(s,knapp)?.let(::buche)
            else if (vorImport==null) hauptbahnhofPlanen(s)
        }
        val hbf=zustand.kapitel!!.hauptstadt(s)
        if(hbf!=null) {
            val prioritaet = listOf(ACKERBAU,BRAUEREI,FOERSTER,KOHLEMINE)
            val ortsnetz=requireNotNull(zustand.kapitel)
            val vorOrt=ortsnetz.von(s).filter { ortsnetz.ringOrt(it)?.id==hbf.id && !it.zerstoert }
            val kohle=ortsnetz.lager(s,hbf.id).sumOf { it.bestand(KOHLE) }
            if (kohle<3*hbf.fixkosten().getValue(KOHLE) && vorOrt.none { it.typ==SYNTHETIK_KOHLEWERK } &&
                vorOrt.filter { it.typ==KOHLEMINE }.sumOf { ortsnetz.laufzahl(it) }<hbf.fixkosten().getValue(KOHLE)) {
                bauen(SYNTHETIK_KOHLEWERK,hbf,3)
            }
            val bauten = zustand.kapitel!!.von(s)
            val brauchtBaecker=vorOrt.none { it.typ==BRAUEREI || it.typ==BAECKER } &&
                vorOrt.any { it.typ==ACKERBAU } && vorOrt.any { it.typ==WINDMUEHLE }
            for (typ in prioritaet.take(3)) {
                if (!finanzierbar(umbau) && (k.standard!=FIAT || vorOrt.none { it.typ==ZIEGELBRENNER })) break
                if (gruendung && typ==ACKERBAU && brauchtBaecker) continue
                val betrieb=bauten.firstOrNull { it.typ==typ && !it.modern && !it.zerstoert } ?: continue
                buche(Auftrag(RENOVIEREN,betrieb.id))
            }
            if (bauten.none { it.typ==SYNTHETIK_KOHLEWERK } && !bauen(SYNTHETIK_KOHLEWERK,hbf,3) &&
                !krieg && vorOrt.none { it.typ==KOHLEMINE }) platzFuerKohlewerk(hbf)
            // Bei einem Außenmarkt als Zentrale können Zulieferer nach dem
            // Wegfall der Kutschen ohne ihren Verarbeiter übrig bleiben.
            if (gruendung && vorOrt.none { it.typ==BRAUEREI || it.typ==BAECKER }) {
                if (brauchtBaecker)
                    bauen(BAECKER,hbf,hbf.radius)
                else if (vorOrt.any { it.typ==VIEHHOF } && vorOrt.none { it.typ==METZGER })
                    bauen(METZGER,hbf,hbf.radius)
            }
            // Frühere Prägungen verwerten oder die spätere Finanzierung von Hafenimporten vorbereiten.
            if (amt!=null && bauten.none { it.typ==GESCHAEFTSBANK } &&
                (steg!=null || amt.beutel(s).muenzen.any { (runde,wert) ->
                    val p=amt.praegungen.first { it.runde==runde }
                    amt.aktuell.ausbeute(p.feingold(wert))>wert
                })) bauen(GESCHAEFTSBANK,hbf,hbf.radius)
            hafenPlanen(hbf,::bauen)
            nebenstandortAnschliessen(hbf)
            // Außenbetriebe brauchen vor der Renovierung einen Lkw statt der alten Kutsche.
            val reich = zustand.kapitel!!.reiche.getValue(s)
            if (reich.offen.isNotEmpty() && (k.standard==FIAT || bauten.all { it.modern || it.primitiveBank || it.id in reich.offen })) {
                val aussen = bauten.filter { it.id in reich.offen }
                val erreichbar = lkwKosten(lkwLand(welt.gelaendefelder,welt.spezialfelder),
                    requireNotNull(hbf.ecke),aussen.mapNotNull { it.feld })
                // Ohne Landweg ist die alte Kutschenverbindung nicht modernisierbar.
                for (betrieb in aussen.filterNot { it.feld in erreichbar }) {
                    buche(Auftrag(ABRISS,betrieb.id,bestaetigt=true))
                }
                val ziele = aussen.filter { it.feld in erreichbar }
                if (ziele.isNotEmpty() && bauten.none { it.typ==STAHLFABRIK }) bauen(STAHLFABRIK,hbf,hbf.radius)
                for (ziel in ziele) {
                    if (zustand.kapitel!!.reiche.getValue(s).frei.getOrDefault(LKW,0)==0 &&
                        !buche(Auftrag(FUHRPARK,fahrzeug=LKW))) break
                    buche(Auftrag(VERBINDEN,hbf.id,ziel.id,fahrzeug=LKW))
                }
            }
            for(b in zustand.kapitel!!.von(s).filterNot { it.modern || it.primitiveBank || it.ecke!=null || it.zerstoert }.sortedByDescending { it.typ in prioritaet }) {
                if (gruendung && brauchtBaecker && vorOrt.none { it.typ==SCHREINER }) break
                if (!finanzierbar(umbau) || buche(Auftrag(RENOVIEREN,b.id))) break
            }
            if (k.standard==FIAT && !ersatz) industrieAusbauen(hbf,welt,gefahr)
            val aktuell=requireNotNull(zustand.kapitel)
            for(b in bauten.filter { it.typ==SCHREINER && !it.zerstoert }) {
                val ort=aktuell.zugang(b) ?: continue
                val lager=aktuell.lager(s,ort.id)
                val bretter=lager.sumOf { it.bestand(BRETTER) }
                if(b.pausiert!=(bretter>=10 || lager.sumOf { it.bestand(KOHLE) }<10 && bretter>=3))
                    buche(Auftrag(PAUSE,b.id))
            }
        }
    }
    if (!alt) zustand.privateAnleiheKaufen(s)?.let(::buche)
    if (alt && !ersatz) rohstoffAusbau(s,k,gefahr,::bestand)
    handelsliniePlanen(s,::bestand)
    val stand=requireNotNull(zustand.kapitel)
    val holzbedarf=if (vorbereiten && markt!=null && stand.hauptstadt(s)==null)
        zustand.stammEngpass(markt,bestand(BRETTER)) else emptySet()
    val fehlend=grundwaren-k.handel.goldpreise().keys
    if (alt || (stand.muenzamt!=null && stand.hauptstadt(s)==null)) {
        for(b in k.von(s).filter { it.typ in listOf(SCHREINER,ZIEGELBRENNER,BRAUEREI) }) {
            if (!alt && b.typ!=SCHREINER) continue
            val w=b.typ.verbrauch.keys.first()
            // Wenn nur der Mehlkurs fehlt, gelegentlich Getreide für den letzten
            // Tauschweg zu Gold übrig lassen. Die eigene Versorgung hat Vorrang.
            val mehl = b.typ==BRAUEREI && fehlend==listOf(MEHL) && bestand(NAHRUNG)>=3 &&
                k.von(s).any { it.typ==WINDMUEHLE && !it.zerstoert }
            val holz=b.typ==SCHREINER && stand.zugang(b)?.id in holzbedarf
            val pausieren=holz || (mehl || w in fehlend && bestand(w)==0) && zustand.rundenzähler%4==2
            if(b.pausiert!=pausieren) buche(Auftrag(PAUSE,b.id))
        }
    }
    if (alt) {
        // Durch die frühe Metzgerei bleibt sonst keine Ware für den ersten Fleisch- oder Fischkurs.
        if (!krieg && (FLEISCH in fehlend || FISCH in fehlend) && bestand(NAHRUNG)>=4 && zustand.rundenzähler%3==0) {
            for (b in stand.von(s).filter { it.typ==METZGER && !it.zerstoert && !it.imBau }) buche(Auftrag(AUTO_AUS,b.id))
        }
        val roh=fehlend.firstOrNull { bestand(it)>maxOf(baureserve(it),truppenreserve.getOrDefault(it,0)) && (it!=NAHRUNG || bestand(it)>3) }
        val ziel=fehlend.firstOrNull { w -> sicht.spieler.any { it.id!=s && it.rohstoffe.getOrDefault(w,0)>0 } }
        if(freiesGold()>0 && ziel!=null) buche(Auftrag(ANGEBOT,geben=GOLD,nehmen=ziel,laufzeit=2))
        if(roh!=null) buche(Auftrag(ANGEBOT,geben=roh,nehmen=if(roh==BRETTER) GOLD else BRETTER,laufzeit=2))
    }
    if (k.kriege.any { it.international && it.beteiligt(s) }) allianzEinsatz(s, ::buche)
    if (alt) stegtauschPlanen(s,::bestand)
    // Unter dem Münzstandard wird ein Export mit Gold aus dem Ausland bezahlt.
    // Aufträge für die Tilgung haben Vorrang. Freie Mittel bleiben für Einfuhren verfügbar.
    if (stand.standard==GOLDSTANDARD && stand.muenzamt==null && stand.punkte(s)>0) ueberschuesseVerwerten(s)
    if (stand.standard!=FIAT) {
        // Reserviere Platz für Getreide, die nächste Förderung und den Baustoffnachschub.
        val lager = zustand.kapitel!!.von(s).filter { it.platz>0 && !it.zerstoert }
        val platz = lager.sumOf { it.platz }
        val nebenorte=lager.count { it.ecke!=null && it.id!=markt?.id && !it.modern }
        // Ein größeres Netz braucht Material für mehrere Umbauten. Bei vollen
        // Vorräten die Gruben ruhen lassen, bis ihr Ertrag wieder gebraucht wird.
        val zusaetzlich=(nebenorte-1).coerceAtLeast(0)
        // Ist der ursprüngliche Markt von Nachbarn umschlossen, muss am
        // neuen Hauptbahnhof zusätzlich ein lokaler Betrieb finanziert werden.
        val zusatz=if (reform && markt!=null && orte.count { !it.hafen }>1 && stand.bauten.any {
            it.besitzer!=s && !it.hafen && it.ecke?.gitterAbstand(markt.ecke!!) in 0L..3L
        }) SYNTHETIK_KOHLEWERK.kosten else emptyMap()
        val ziel=mapOf(NAHRUNG to (if (alt) 5+2*zusaetzlich else 9), KOHLE to (if (alt) 9+zusaetzlich else 14),
            BRETTER to 11+2*nebenorte+zusatz.getOrDefault(BRETTER,0), ZIEGEL to 8+nebenorte+zusatz.getOrDefault(ZIEGEL,0),
            EISEN to (if (alt) 2+zusaetzlich*2 else 4), STAHL to 14)
        val vorratshaltung=alt && vorbereiten && nebenorte>1 && !krieg
        for (b in stand.von(s)) {
            val ware=when (b.typ) {
                KOHLEMINE -> KOHLE
                EISENMINE -> EISEN
                LEHMINE -> ZIEGEL
                VIEHHOF -> NAHRUNG
                ANGLER -> {
                    if (vorratshaltung && bestand(FISCH)>=3) buche(Auftrag(AUTO_AUS,b.id))
                    continue
                }
                else -> continue
            }
            val pause=vorratshaltung && bestand(ware)>=ziel.getValue(ware) && (b.typ!=VIEHHOF || bestand(WOLLE)>=3)
            if (pause!=b.pausiert) buche(Auftrag(PAUSE,b.id))
        }
        val holzreserve=if (vorbereiten) stand.stammreserve(s) else emptyMap()
        for(b in lager) {
            var frei=b.platz-b.lager.values.sum()
            for((w,n) in b.lager.entries.sortedByDescending { it.value }) {
                if(frei>=7 && !vorbereiten) break
                if(w==GOLD) continue
                val minimum=when(w) { NAHRUNG -> 4; BRETTER,ZIEGEL -> 3; KOHLE -> if(alt) 1 else 3; else -> 1 }
                val reserve=ziel[w] ?: if (platz>=60) 6 else if (w==WOLLE) 1 else 0
                val schutz = truppenreserve.getOrDefault(w,0)*3
                val abgabe = if(w==STAMM && b.id in holzreserve) n-holzreserve.getValue(b.id)
                    else if(vorbereiten && platz>=40) minOf(n,bestand(w)-maxOf(schutz,reserve))
                    else minOf(n-maxOf(minimum,schutz),bestand(w)-baureserve(w))
                if(abgabe>0 && buche(Auftrag(FREIGEBEN,b.id,geben=w,menge=abgabe))) frei+=abgabe
            }
        }
    }
    if (k.gegner(s).containsAll(bisherigeGegner)) pyromanenEinsatz(bot) {
        if (alt && markt!=null) bauen(METZGER,markt,markt.radius)
    }
    // Nach einem Marsch auch die drei Rationen für den künftigen Hauptbahnhof auffüllen.
    if (alt && vorbereiten && bestand(NAHRUNG)<3 && zustand.kapitel!!.truppen.any { it.besitzer==s })
        beschaffeBedarf(s,mapOf(NAHRUNG to 3),::buche)
    if (!alt) {
        standortVorrat(s)
        hafenSichern(s)
        if (k.standard==FIAT) {
            val diesel=zustand.lkwBedarf(s)
            dieselHandeln(s,diesel)
            ueberschuesseVerwerten(s,diesel)
            hauptbahnhofSichern(s)
        }
    }
    val rest=zustand.kapitel!!.reiche.getValue(s).ueberhang
    if(alt && freiesGold()>0 && (rest>0 || freiesGold()>8)) {
        // Erst nach einer Angebotsrunde unverkauftes Gold weitergeben.
        val menge=minOf(freiesGold(),maxOf(rest,freiesGold()-6))
        if(k.reiche.getValue(s).goldAngeboten) buche(Auftrag(SCHENKEN,menge=menge))
        else buche(Auftrag(ANGEBOT,geben=GOLD,nehmen=BRETTER,menge=menge))
    }
    // Falls die üblichen Reserven nicht reichen, im betroffenen Netz gezielt Platz schaffen.
    while (true) {
        val ende = aktionAnwenden(zustand.auftrag(Auftrag(ENDE)))
        if (ende.isSuccess) break
        val offen = zustand.kapitelZugplan().ueberschuesse.entries.firstOrNull() ?: throw ende.exceptionOrNull()!!
        val stand = requireNotNull(zustand.kapitel)
        val netz = stand.netz(stand.bau(offen.key))
        val posten = stand.von(s).filter { it.platz>0 && stand.zugang(it)?.id in netz }
            .flatMap { ort -> ort.mitWareneingang().filter { (w,n) -> w!=GOLD && n>0 }.map { (w,n) ->
                Auftrag(FREIGEBEN,ort.id,geben=w,menge=minOf(n,offen.value.values.sum()))
            } }
        // Zuerst entbehrliche Waren abgeben, damit die nächste Versorgung und der Ausbau möglich bleiben.
        val reihenfolge=posten.sortedWith(compareBy<Auftrag> {
            val ware=requireNotNull(it.geben)
            ware in truppenreserve && bestand(ware)-it.menge<truppenreserve.getValue(ware)
        }.thenBy {
            when (it.geben) {
                NAHRUNG, STAMM -> 2
                KOHLE, BRETTER, ZIEGEL -> 1
                else -> 0
            }
        }.thenByDescending { it.menge })
        if (reihenfolge.none(::buche)) ende.getOrThrow()
    }
    return true
}

/** Eine Panzergruppe rückt pro Zug eine Kante vor. Bau, Marsch und Belagerung
 * verwenden dieselben Kosten und Prüfungen wie menschliche Aufträge. */
private fun SpielSitzung.allianzEinsatz(ich: SpielerId, buche: (Auftrag) -> Boolean) {
    val k = requireNotNull(zustand.kapitel)
    val gegner = k.gegner(ich).filter { k.allianzkrieg(ich,it) }
    val ziele = gegner.flatMap { id ->
        k.hauptstadt(id)?.let { listOf(it) } ?: k.von(id).filter { it.ecke != null }
    }.filterNot { ziel -> k.truppen.any { it.belagert == ziel.id } }
    if (ziele.isEmpty()) return
    val panzer = k.truppen.filter { it.besitzer == ich && it.mittel == PANZER }
    if (panzer.isEmpty()) {
        val standorte = k.von(ich).filter { PANZER in k.truppentypenAm(it) }
        for (ort in standorte) if (buche(Auftrag(EINHEIT,ort.id,fahrzeug=PANZER))) break
    }
    val bereit = requireNotNull(zustand.kapitel).truppen.filter {
        it.besitzer == ich && it.mittel == PANZER && it.belagert == null
    }
    val welt = requireNotNull(zustand.karte)
    for (t in bereit) {
        for (ziel in ziele.sortedBy { t.ecke.gitterAbstand(requireNotNull(it.ecke)) }) {
            val ort = requireNotNull(ziel.ecke)
            if (t.ecke != ort) {
                val weg = try { welt.strecke(t.ecke,ort) } catch (_: IllegalArgumentException) { continue }
                val kante = weg.first()
                val nach = if (kante.anfang == t.ecke) kante.ende else kante.anfang
                if (!buche(Auftrag(MARSCH,t.id,ecke=nach))) continue
                if (nach != ort) return
            }
            buche(Auftrag(BELAGERN,t.id,ziel.id))
            return
        }
    }
}
