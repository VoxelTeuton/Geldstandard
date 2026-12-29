package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*

/** Stahl für den Ausbau, eine Reparatur und im Krieg einen zusätzlichen Panzer. */
internal fun Kapitelstand.stahlFuerHafenausbau(ich: SpielerId): Int {
    val panzer=if (gegner(ich).isEmpty()) 0 else standard.truppentyp.truppenkosten.getOrDefault(STAHL,0)
    return GROSSHAFEN.kosten.getValue(STAHL)+3+panzer
}

/** Solange die Kutsche noch fährt, stehen auch die Vorräte der Zentrale für
 * den Umbau zur Verfügung. Nach der Reform muss die Bahn beide Orte versorgen. */
internal fun SpielSitzung.hafenPlanen(hbf: Bau, bauen: (BauteilTyp,Bau,Int)->Boolean) {
    val ich=hbf.besitzer
    fun stand()=requireNotNull(zustand.kapitel)
    fun eigene()=stand().von(ich)
    fun buche(a: Auftrag)=aktionAnwenden(zustand.auftrag(a)).isSuccess
    fun menge(w: Rohstoff)=stand().lager(ich,hbf.id).sumOf { it.bestand(w) }
    fun werk(typ: BauteilTyp)=eigene().firstOrNull { it.typ==typ && !it.zerstoert }
    fun leistung(typ: BauteilTyp)=eigene().filter { it.typ==typ }.sumOf { stand().laufzahl(it) }
    val haefen=eigene().filter { it.hafen && !it.zerstoert && !stand().blockiert(it) }
    // Nach dem Ende der Kutschen braucht der Steg seine Umbaukosten vor Ort.
    val steg=haefen.maxWithOrNull(compareBy<Bau> { it.modern && it.versorgt }.thenBy { it.modern }
        .thenBy { b -> umbau.all { (w,n) -> b.bestand(w)>=n } }
        .thenByDescending { hbf.ecke!!.gitterAbstand(it.ecke!!) })
    if (steg==null && stand().standard!=Standard.FIAT) return
    if (stand().standard==Standard.FIAT && werk(GESCHAEFTSBANK)==null) bauen(GESCHAEFTSBANK,hbf,hbf.radius)
    // Nur an das Netz angeschlossene Häfen können Schweröl aus der Zentrale beziehen.
    val netz=stand().netz(hbf)
    val angeschlossen=eigene().filter { it.hafen && it.modern && !it.zerstoert && it.id in netz }
    if (steg==null && eigene().any { it.hafen } && angeschlossen.isEmpty()) {
        werk(SYNTHETIK_RAFFINERIE)?.let { buche(Auftrag(AUTO_AUS,it.id)) }
        return
    }
    if (werk(STAHLFABRIK)==null) bauen(STAHLFABRIK,hbf,hbf.radius)
    if (werk(METZGER)==null && werk(VIEHHOF)!=null) bauen(METZGER,hbf,hbf.radius)
    if (werk(VIEHHOF)==null && werk(WINDMUEHLE)!=null && werk(BAECKER)==null) bauen(BAECKER,hbf,hbf.radius)
    if (menge(BRETTER)>=4 && menge(ZIEGEL)>=2 && menge(KOHLE)<10) {
        if (leistung(FOERSTER)<10 && leistung(KOHLEMINE)<4 && eigene().count { it.typ==FOERSTER }<3) bauen(FOERSTER,hbf,hbf.radius)
        if (leistung(KOHLEMINE)+leistung(SYNTHETIK_KOHLEWERK)<9 && eigene().count { it.typ==SYNTHETIK_KOHLEWERK }<3) bauen(SYNTHETIK_KOHLEWERK,hbf,hbf.radius)
    }
    // Bis zur Verbindung Stahl für die Raffinerie und sieben Gleisabschnitte
    // einplanen, danach für eine Reparatur und noch fehlende Lkw.
    val stahl=werk(STAHLFABRIK)
    val verbunden=steg!=null && stand().fahrten.any { it.mittel==Fahrzeug.BAHN && it.gegenstelle(hbf.id)==steg.id }
    val stahlziel=stand().stahlFuerHafenausbau(ich)
    if (stahl!=null) {
        val reparatur=SYNTHETIK_RAFFINERIE.kosten.getValue(STAHL)
        val lkw=Fahrzeug.LKW.fuhrparkkosten.getValue(STAHL)
        // Den Stahl für den Ausbau zusätzlich zur Reparaturreserve ansparen.
        val ausbau=when {
            !verbunden -> 7
            stand().standard!=Standard.FIAT -> 0
            haefen.any { it.typ==HAFEN } -> GROSSHAFEN.kosten.getValue(STAHL)
            else -> lkw
        }
        val militaer=if (stand().gegner(ich).isEmpty()) 0 else stand().standard.truppentyp.truppenkosten.getOrDefault(STAHL,0)
        val ziel=reparatur+ausbau+militaer+lkw*stand().reiche.getValue(ich).offen.size
        val pause=menge(STAHL)>=ziel || verbunden && menge(KOHLE)<9
        if (stahl.pausiert!=pause) buche(Auftrag(PAUSE,stahl.id))
        if (!pause && verbunden) buche(Auftrag(VERARBEITEN,stahl.id))
    }
    if (steg!=null && stand().muenzamt!=null && stand().punkte(ich)>0 && stand().schulden.none { it.von==ich } &&
        stand().angebote.none { it.von==ich && it.angebot.vorgang==ANLEIHE }) {
        val n=if (werk(SYNTHETIK_RAFFINERIE)==null) 6 else 3
        val eisen=n-menge(EISEN)-menge(STAHL)/2
        if (!verbunden && eisen>0) buche(Auftrag(IMPORT,steg.id,geben=EISEN,menge=eisen))
        if (menge(KOHLE)<4) buche(Auftrag(IMPORT,steg.id,geben=KOHLE,menge=3))
    }
    if (werk(SYNTHETIK_RAFFINERIE)==null) bauen(SYNTHETIK_RAFFINERIE,hbf,hbf.radius)
    // Ein Raffinerielauf deckt den Schwerölbedarf des Hafens.
    werk(SYNTHETIK_RAFFINERIE)?.let {
        val bedarf=angeschlossen.sumOf { h -> h.fixkosten().getOrDefault(SCHWEROEL,0) }
        val laeufe=when {
            stand().standard==Standard.FIAT && angeschlossen.isNotEmpty() ->
                (bedarf+maxOf(2,bedarf)-menge(SCHWEROEL)).coerceIn(0,stand().laufzahl(it))
            stand().punkte(ich)>=2 && menge(SCHWEROEL)<5 -> 2
            menge(SCHWEROEL)>=5 -> 0
            menge(KOHLE)>=8 && menge(SCHWEROEL)<4 -> 2
            else -> 1
        }
        if (laeufe==0) buche(Auftrag(AUTO_AUS,it.id))
        repeat(laeufe) { _ -> buche(Auftrag(VERARBEITEN,it.id)) }
    }
    val hafenFinanzierbar=hbf.versorgt && menge(STAHL)>=6 && menge(BRETTER)>=7 &&
        menge(KOHLE)>=12 && menge(NAHRUNG)>=8 && menge(SCHWEROEL)>=3
    if (steg==null) {
        if (hafenFinanzierbar && eigene().none { it.hafen }) ersatzhafen(hbf)
        return
    }
    val renovierung=listOf(Auftrag(RENOVIEREN,steg.id))
    if (!steg.modern && werk(SYNTHETIK_RAFFINERIE)!=null &&
        hafenplanAusfuehren(renovierung,hbf.id,steg.id)) {
        // Bis zur Reform kann die Kutsche den Verkehr noch übernehmen.
        if (!verbunden) buche(Auftrag(SCHIENEN,hbf.id,steg.id))
    } else if (stand().standard==Standard.FIAT && !steg.versorgt && haefen.none { it.modern && it.id!=steg.id } &&
        hafenFinanzierbar &&
        zustand.kapitelZugplan().versorgung[steg.id]!=true) {
        if (ersatzhafen(hbf)) return
    }
    if (!stand().bau(steg.id).modern) return
    // Ein stillgelegter Hafen erhält über ein neues Gleis kein Schweröl.
    // Die Bahn braucht an beiden Enden einen versorgten Standort.
    if (steg.modern && !verbunden && steg.versorgt) buche(Auftrag(SCHIENEN,hbf.id,steg.id))
    if (stand().standard!=Standard.FIAT || stand().punkte(ich)==0) return
    // Zwei Häfen, die Zentrale und zwei Raffinerieläufe brauchen elf Kohle.
    if (haefen.size==2 && menge(KOHLE)>=12 && menge(SCHWEROEL)>=3 &&
        leistung(KOHLEMINE)+minOf(leistung(FOERSTER),leistung(SYNTHETIK_KOHLEWERK))>=11) {
        val alt=haefen.firstOrNull { it.modern && !it.versorgt && it.id!=steg.id }
        if (alt!=null && stand().fahrten.none { it.gegenstelle(steg.id)==alt.id }) {
            val f=Fahrzeug.FRACHTER
            val plan=buildList {
                if (stand().reiche.getValue(ich).frei.getOrDefault(f,0)==0) add(Auftrag(FUHRPARK,fahrzeug=f))
                add(Auftrag(VERBINDEN,steg.id,alt.id,fahrzeug=f))
            }
            aktionenAtomarAnwenden(plan.map(zustand::auftrag))
        }
    }
    // Kleine Lose begrenzen den progressiven Mengenzuschlag.
    val bedarf=listOf(KOHLE to 10,NAHRUNG to 5,EISEN to 3)
    for ((w,min) in bedarf) {
        if (menge(w)>=min || w==EISEN && menge(STAHL)>=stahlziel) continue
        for (n in minOf(5,min-menge(w)) downTo 1) {
            val plan=zustand.fiatImport(ich,steg.id,w,n)
            // Keine Zinsen für das bloße Auffüllen der Reserve zahlen. Bei
            // gefährdeter Versorgung kann hafenSichern später gezielt finanzieren.
            if (plan.any { it.vorgang==ANLEIHE } && w!=EISEN) continue
            if (plan.isNotEmpty() && aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess) return
        }
    }
}

/** Solange die Kutschen noch fahren, braucht jeder spätere Bahnhof Material
 * für den Umbau und eine erste Betriebsrunde im eigenen Lager. */
internal fun SpielSitzung.standortVorrat(ich: SpielerId) {
    val k=requireNotNull(zustand.kapitel)
    val hbf=k.hauptstadt(ich) ?: return
    val netz=k.netz(hbf)
    val orte=k.von(ich).filter { it.id in netz && it.id!=hbf.id && (it.hafen || !it.modern) }
    if (orte.isEmpty()) return
    // Nach Ende der Kutschen können abseits gelegene Schreinereien und
    // Ziegeleien keine Reparaturen der Zentrale mehr finanzieren.
    val lager=k.lager(ich,hbf.id)
    val lokal=k.von(ich).filter { !it.zerstoert && k.ringOrt(it)?.id==hbf.id }.map { it.typ }.toSet()
    val reserve=when {
        k.standard!=Standard.GOLDSTANDARD -> 0
        SCHREINER !in lokal && SYNTHETIK_KOHLEWERK in lokal -> 3
        ZIEGELBRENNER !in lokal || LEHMINE !in lokal -> 2
        else -> 1
    }
    val rationen=if (reserve>0 && orte.size>1) 2 else 1
    // Bei einer verlegten Zentrale müssen Verarbeiter und Schreiner erst
    // vor Ort aufgebaut werden. Auch diesen Bedarf vor der Trennung decken.
    val fehlt=if (reserve==3 && BRAUEREI !in lokal && BAECKER !in lokal && WINDMUEHLE in lokal && ACKERBAU in lokal)
        BAECKER.kosten else emptyMap()
    val material=SYNTHETIK_KOHLEWERK.kosten.mapValues { (w,n) -> n*reserve+fehlt.getOrDefault(w,0) }
    val zentralbedarf=hbf.fixkosten().mapValues { it.value*rationen } + material
    // Ohne Schreiner zuerst die Baukosten der Zentrale decken. Außenmärkte
    // behalten ihre erste Ration und bekommen den Umbau aus dem Überschuss.
    val aussen=if (reserve<3) umbau else umbau.filter { (w,n) ->
        lager.sumOf { it.bestand(w) }>=material.getValue(w)+n*orte.size
    }
    val ziel=orte.associate { ort ->
        ort.id to when {
            ort.modern -> ort.fixkosten().mapValues { it.value*5 }
            ort.hafen -> aussen+HAFEN.verbrauch
            // Der Marktplatz verbraucht eine Ration noch vor dem Wechsel.
            else -> aussen+BAHNHOF.verbrauch+mapOf(NAHRUNG to 2)
        }
    } + (hbf.id to zentralbedarf)
    fun verschieben(von: Int, nach: Int, w: Rohstoff, menge: Int) {
        val stand=requireNotNull(zustand.kapitel)
        val quelle=stand.bau(von)
        val ort=stand.bau(nach)
        val frei=quelle.bestand(w)-(ziel[von]?.get(w) ?: 0)
        val n=minOf(menge,frei,ort.platz-ort.lager.values.sum())
        if (n>0) aktionAnwenden(zustand.auftrag(Auftrag(UMLAGERN,von,nach,geben=w,menge=n)))
    }
    if (k.standard==Standard.GOLDSTANDARD) {
        // Für den Gleisbau überschüssige Baustoffe und Eisen ins Hauptnetz holen.
        val zentral=lager.filter { it.id==hbf.id || it.typ==LAGER && k.zugang(it)?.id==hbf.id }
        for (ort in orte) for (w in listOf(EISEN,BRETTER,ZIEGEL,NAHRUNG,KOHLE)) {
            if (ort.bestand(w)==0) continue
            for (zielort in zentral) verschieben(ort.id,zielort.id,w,ort.bestand(w))
        }
    }
    // Der Hauptbahnhof rechnet zuerst ab. Sein Verbrauch soll die örtlichen
    // Vorräte für den Neustart der Außenmärkte nicht schmälern.
    for (ort in listOf(hbf)+orte.sortedBy { it.hafen }) for ((w,n) in ziel.getValue(ort.id)) {
        for (quelle in lager) {
            val fehlt=n-zustand.kapitel!!.bau(ort.id).bestand(w)
            if (fehlt<=0) break
            if (quelle.id!=ort.id) verschieben(quelle.id,ort.id,w,fehlt)
        }
    }
}

/** Markt und Bahn gemeinsam umstellen. Weitere Stege können auch über den
 * ersten modernisierten Hafen mit einem Frachter versorgt werden. */
internal fun SpielSitzung.nebenstandortAnschliessen(hbf: Bau) {
    val k=requireNotNull(zustand.kapitel)
    val ich=hbf.besitzer
    val netz=k.netz(hbf)
    val eigene=k.von(ich)
    val hafen=eigene.firstOrNull { it.hafen && it.modern && it.versorgt && it.id in netz && !k.blockiert(it) }
    val ziele=eigene.filter { !it.modern && it.ecke!=null && !k.blockiert(it) && (!it.hafen || hafen!=null) }
    if (ziele.isEmpty()) return
    val lager=k.lager(ich,hbf.id)
    fun menge(w: Rohstoff)=lager.sumOf { it.bestand(w) }
    if (menge(STAHL)<2 || menge(KOHLE)<8 || menge(NAHRUNG)<5) return
    for (ziel in ziele.sortedBy { hbf.ecke!!.gitterAbstand(it.ecke!!) }) {
        if (k.standard==Standard.FIAT && umbau.any { (w,n) -> ziel.bestand(w)<n }) continue
        if (ziel.hafen) {
            if (hafen==null || menge(SCHWEROEL)<2 || menge(KOHLE)<12) continue
            val plan=buildList {
                add(Auftrag(RENOVIEREN,ziel.id))
                if (k.reiche.getValue(ich).frei.getOrDefault(Fahrzeug.FRACHTER,0)==0)
                    add(Auftrag(FUHRPARK,fahrzeug=Fahrzeug.FRACHTER))
                add(Auftrag(VERBINDEN,hafen.id,ziel.id,fahrzeug=Fahrzeug.FRACHTER))
            }
            if (hafenplanAusfuehren(plan,hbf.id,ziel.id)) return
        }
        val plan=buildList {
            if (!ziel.schiene) add(Auftrag(SCHIENEN,hbf.id,ziel.id))
            add(Auftrag(RENOVIEREN,ziel.id))
        }
        if (hafenplanAusfuehren(plan,hbf.id,ziel.id)) return
    }
}

/** Letzte Prüfung nach Bauten und Lagerfreigaben, bevor eine Unterversorgung die Bahn trennt. */
internal fun SpielSitzung.hafenSichern(ich: SpielerId) {
    val k=requireNotNull(zustand.kapitel)
    val hbf=k.hauptstadt(ich) ?: return
    val hafen=k.von(ich).firstOrNull { it.modern && it.hafen && it.versorgt && !k.blockiert(it) } ?: return
    if (hafen.id !in k.netz(hbf)) return
    val bilanz=zustand.kapitelZugplan()
    if (bilanz.versorgung[hbf.id]==true && bilanz.versorgung[hafen.id]==true) return
    if (k.schulden.any { it.von==ich }) return
    val oel=hafen.fixkosten().getOrDefault(SCHWEROEL,0)
    val kosten=hafen.fixkosten().getValue(KOHLE)+hbf.fixkosten().getValue(KOHLE)+
        oel*SYNTHETIK_RAFFINERIE.verbrauch.getValue(KOHLE)
    val nahrung=hafen.fixkosten().getValue(NAHRUNG)+hbf.fixkosten().getValue(NAHRUNG)
    val p=zustand.spieler.first { it.id==ich }
    for (w in listOf(KOHLE,NAHRUNG)) {
        val n=(if (w==KOHLE) kosten else nahrung)-p.rohstoffe.getOrDefault(w,0)
        if (n<=0) continue
        for (menge in n downTo 1) {
            val plan=if (k.standard==Standard.FIAT) zustand.fiatImport(ich,hafen.id,w,menge)
                else listOf(Auftrag(IMPORT,hafen.id,geben=w,menge=menge))
            if (plan.isEmpty()) continue
            if (hafenplanAusfuehren(plan,hbf.id,hafen.id)) return
        }
    }
}

/** Ist das alte Lager dauerhaft abgeschnitten, einen zweiten Zugang mit eigenem
 * Gleis suchen. Niemals einen unverbundenen Hafen auf Verdacht bauen. */
private fun SpielSitzung.ersatzhafen(hbf: Bau): Boolean {
    val k=requireNotNull(zustand.kapitel)
    val welt=requireNotNull(zustand.karte)
    val start=requireNotNull(hbf.ecke)
    val neu=k.nummer
    val gefahr=zustand.bedrohteEcken(hbf.besitzer)
    val ecken=KartenHexagon(start,8).felder().asSequence().flatMap { it.ecken() }.distinct()
        .filter { e -> e !in gefahr && start.gitterAbstand(e) in 4L..8L && welt.kueste(e) &&
            k.ringsperre(hbf.besitzer,ecke=e)==null && k.bauten.none { it.ecke?.gitterAbstand(e) in 0L..2L } }
        .sortedBy { start.gitterAbstand(it) }
    for (e in ecken) {
        val plan=listOf(Auftrag(BAU,ecke=e,bau=HAFEN),Auftrag(SCHIENEN,hbf.id,neu))
        if (hafenplanAusfuehren(plan,hbf.id,neu)) return true
    }
    // Wenn die Küste voll ist, kann nur der Platz eines stillgelegten Stegs übrig sein.
    // Ohne Schweröl würde die Renovierung die Bahn nicht in Betrieb nehmen. Nur kleine,
    // unerreichbare Restvorräte aufgeben und den ganzen Ersatz vorab durchspielen.
    if (k.standard!=Standard.FIAT || k.gegner(hbf.besitzer).isNotEmpty()) return false
    val stege=k.von(hbf.besitzer).filter { b ->
        b.hafen && !b.gross && !b.versorgt && !b.zerstoert && !k.blockiert(b) && b.bestand(SCHWEROEL)==0 &&
            b.bestand(GOLD)==0 && b.lager.values.sum()<=8 && b.wareneingang.isEmpty() &&
            k.fahrten.none { it.von==b.id || it.nach==b.id }
    }.sortedBy { start.gitterAbstand(requireNotNull(it.ecke)) }
    for (steg in stege) {
        val plan=buildList {
            for ((w,n) in steg.lager) if (n>0) add(Auftrag(FREIGEBEN,steg.id,geben=w,menge=n))
            add(Auftrag(ABRISS,steg.id,bestaetigt=true))
            add(Auftrag(BAU,ecke=steg.ecke,bau=HAFEN))
            add(Auftrag(SCHIENEN,hbf.id,neu))
        }
        if (hafenplanAusfuehren(plan,hbf.id,neu)) return true
    }
    return false
}

/** Nur buchen, wenn beide Standorte nach allen Schritten versorgt sind. */
private fun SpielSitzung.hafenplanAusfuehren(plan: List<Auftrag>, hbf: Int, hafen: Int): Boolean {
    val probe=try {
        plan.fold(zustand) { z,a -> KapitelRegeln.schritt(z,z.auftrag(a)).zustand }
    } catch (_: IllegalArgumentException) {
        return false
    }
    val test=probe.kapitelZugplan()
    if (test.hinweis!=null || test.versorgung[hafen]!=true || test.versorgung[hbf]!=true) return false
    return aktionenAtomarAnwenden(plan.map(zustand::auftrag)).isSuccess
}
