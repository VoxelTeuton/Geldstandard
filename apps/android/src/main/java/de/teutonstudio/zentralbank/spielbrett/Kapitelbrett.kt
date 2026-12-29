package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset as Modell

internal val KantenObjektAuflage.istLandfahrt: Boolean
    get() = bewegungsRoute.isNotEmpty() && (typ.modellAsset==Modell.KUTSCHE || typ.modellAsset==Modell.LASTKRAFTWAGEN)

internal val Standard.zentralbankModell: Modell? get() = when (this) {
    Standard.ROHSTOFF -> null
    Standard.GOLDSTANDARD -> Modell.MUENZPRAEGER
    Standard.FIAT -> Modell.ZENTRALBANK
}

internal fun Bau.modell(): Modell = when {
    zerstoert && krater -> Modell.METEORITENKRATER
    zerstoert && abgebrannt -> Modell.BRANDRUINE
    lagerstufe==2 -> if (modern) Modell.LAGER_2 else Modell.HUETTEN_2
    lagerstufe==3 -> if (modern) Modell.LAGER_3 else Modell.HUETTEN_3
    modern && !primitiveBank -> Modell.fuerBauteil(typ).ohneFestesGleis()
    else -> historischesModell()
}

private fun Bau.historischesModell(): Modell = when (typ) {
    BauteilTyp.BAHNHOF -> if (versorgt) Modell.MARKTPLATZ else Modell.MARKTPLATZ_UNVERSORGT
    BauteilTyp.GROSSBAHNHOF -> if (versorgt) Modell.GROSSMARKTPLATZ else Modell.GROSSMARKTPLATZ_UNVERSORGT
    BauteilTyp.HAFEN -> Modell.STEG
    BauteilTyp.LAGER -> Modell.LAGERHUETTE
    BauteilTyp.GESCHAEFTSBANK -> Modell.BANK
    BauteilTyp.GOLDMINE, BauteilTyp.EISENMINE, BauteilTyp.LEHMINE, BauteilTyp.KOHLEMINE -> Modell.GRUBE
    else -> Modell.fuerBauteil(typ)
}

/** Ein Stapel gehört immer genau einer Partei und einer Truppengattung.
 * Am Gebäude bleibt die Ecke frei, zuerst wird die Anmarschkante belegt. */
private fun Kapitelstand.truppengruppen(welt: Spielkarte): List<Pair<KartenOrt,List<Truppe>>> = buildList {
    val belegt = bauten.mapNotNullTo(hashSetOf()) { it.ecke }
    welt.spezialfelder.mapTo(belegt) { it.mittelpunkt }
    val kanten = mutableSetOf<KartenKante>()
    val (schiffe, land) = truppen.partition { it.mittel==Fahrzeug.KRIEGSSCHIFF }
    for (t in schiffe) {
        val kante = requireNotNull(t.kante)
        kanten += kante
        add(KartenOrt.Kante(kante) to listOf(t))
    }
    for (gruppe in land.groupBy { Triple(it.ecke,it.besitzer,it.mittel) }.values) {
        val t = gruppe.first()
        val e = t.ecke
        if (gruppe.none { it.belagert!=null } && belegt.add(e)) {
            add(KartenOrt.Ecke(e) to gruppe)
            continue
        }
        val anmarsch = gruppe.mapNotNull { it.kante }.filter { e==it.anfang || e==it.ende }
        val kante = anmarsch.firstOrNull { it !in kanten }
            ?: t.marschziele(welt,this@truppengruppen).map { KartenKante.zwischen(e,it) }.firstOrNull { it !in kanten }
            ?: anmarsch.firstOrNull() ?: KartenKante.zwischen(e,benachbarteEcken(e).first())
        kanten += kante
        add(KartenOrt.Kante(kante) to gruppe)
    }
}

internal fun Kapitelstand.truppenorte(welt: Spielkarte): Map<KartenOrt,List<Truppe>> =
    truppengruppen(welt).groupBy({ it.first }, { it.second }).mapValues { it.value.flatten() }

/** Nur bei belegter Ecke rückt die Figur ein Stück auf der Anmarschkante zurück. */
internal fun KantenObjektAuflage.truppenpunkt(anfang: BrettPunkt, ende: BrettPunkt): BrettPunkt? {
    val ecke = truppenEcke ?: return null
    val anteil = if (ecke==position.anfang) .33f else .67f
    return anfang + (ende-anfang)*anteil
}

internal fun SpielZustand.kapitelfarbe(id: SpielerId): androidx.compose.ui.graphics.Color {
    val platz = spieler.indexOfFirst { it.id==id }
    return SpielerPalette[(spieler.getOrNull(platz)?.farbe?.ordinal ?: platz).mod(SpielerPalette.size)]
}

internal fun Kapitelstand.foerderdauer(b: Bau) = goldfund(b)?.foerderdauer()

internal fun Goldfund.foerderdauer(): String {
    if (rest==0) return "Goldvorkommen erschöpft"
    val dauer = runden ?: return "Unerschöpflich · 1 kg je Runde"
    val zeit = if (dauer==1) "1 Förderrunde" else "$dauer Förderrunden"
    return "$zeit · $rest kg bei bis zu $leistung kg je Runde"
}

internal fun SpielZustand.kapitelbrett(): Spielbrett3DModell {
    val k = requireNotNull(kapitel)
    val welt = requireNotNull(karte)
    val grund = welt.zu3DModell()
    fun farbe(id: SpielerId) = kapitelfarbe(id)
    fun Bau.objekt() = if (zerstoert) SpielObjektTyp(
        "$name · "+when {
            krater -> Vorfallart.ASTEROIDENEINSCHLAG.titel
            abgebrannt -> "abgebrannt"
            else -> "zerstört"
        }, ZerstoertFarbe, SpielObjektForm.ABBAUEINHEIT,
        abgebrannt=abgebrannt,
        zustand=ObjektDarstellungsZustand.ZERSTOERT, spieler=setOf(besitzer.wert),
        modellAsset=if (krater || abgebrannt) modell() else null,
        infos=listOf(if (forstunfallRunde!=null) SpielObjektInfoEintrag("Forstunfall","Neubau erforderlich")
            else SpielObjektInfoEintrag("Reparatur","Zum Neubaupreis"),
            SpielObjektInfoEintrag("Kosten","",baukosten())),
    ) else SpielObjektTyp(name,farbe(besitzer),
        if (modern && ecke!=null) SpielObjektForm.valueOf(typ.name) else SpielObjektForm.ABBAUEINHEIT,
        spieler=setOf(besitzer.wert), modellAsset=modell(),
        infos=buildList {
            if (ecke!=null) {
                add(SpielObjektInfoEintrag("Ertragsringe",radius.toString()))
                add(SpielObjektInfoEintrag("Versorgung",if (imBau) "Ab nächster Runde" else if (versorgt) "Gedeckt" else "Ausgefallen"))
                if (k.blockiert(this@objekt)) add(SpielObjektInfoEintrag("Blockade","Feindliche Truppen"))
            } else {
                val ort = k.zugang(this@objekt)
                if (typ==BauteilTyp.LAGER) add(SpielObjektInfoEintrag("Lager", "${lager.values.sum()} / $platz"))
                add(SpielObjektInfoEintrag("Anschluss",ort?.let { "${it.name} № ${it.id}" } ?: "Kein Anschluss"))
                k.foerderdauer(this@objekt)?.let { add(SpielObjektInfoEintrag("Vorkommen",it)) }
                if (grubengold>0) add(SpielObjektInfoEintrag("Vor Ort","",mapOf(Rohstoff.GOLD to grubengold)))
                if (typ.produktionsArt!=ProduktionsArt.KEINE) {
                    val status = when {
                        imBau || erobert!=null && erobert==zugStatus?.zugId -> "Ab nächster Runde"
                        k.goldfeld(this@objekt)?.erschoepft==true -> "Erschöpft"
                        werksausfall -> "Werksausfall bis zum Zugende"
                        pausiert -> "Pausiert"
                        ort==null && typ==BauteilTyp.GOLDMINE -> "Förderung vor Ort"
                        ort?.versorgt!=true -> "Unversorgt"
                        else -> "Bis zu ${k.laufzahl(this@objekt)} Läufe"
                    }
                    add(SpielObjektInfoEintrag("Produktion",status))
                }
            }
        })
    val standorte = k.bauten.filter { it.ecke!=null }
    val vorrat = spieler.associate { it.id to it.rohstoffe.filterValues { n -> n>0 } }
    val felder = k.bauten.mapNotNull { b -> b.feld?.let { FeldObjektAuflage(it.zu3DPosition(),b.objekt()) } }
    val belegt = felder.mapTo(hashSetOf()) { it.position }
    // Auch nach einem Abriss darf der Marker der Kartenvorlage nicht wieder erscheinen.
    k.erschoepfteGoldfelder.mapTo(belegt) { it.zu3DPosition() }
    val kanten = k.schienen().map { (kante,besitzer) ->
        KantenObjektAuflage(kante,SpielObjektTyp("Schiene",farbe(besitzer),SpielObjektForm.SCHIENE,
            spieler=setOf(besitzer.wert)))
    }
    val lkw = LkwFahrten(welt.gelaendefelder,welt.spezialfelder)
    val lastwagen = k.fahrten.filter { it.mittel==Fahrzeug.LKW }.groupBy { it.von }.flatMap { (id,fahrten) ->
        val start = k.bau(id)
        if (start.zerstoert) return@flatMap emptyList()
        val ziele = fahrten.mapNotNull { k.bau(it.nach).takeUnless { b -> b.zerstoert }?.feld }
        lkw.ab(requireNotNull(start.ecke),ziele,farbe(start.besitzer), kapitelfahrt = true)
    }
    val dekor = k.erinnerungen.filter { f ->
        k.standard != Standard.ROHSTOFF && f !in k.fahrten &&
            k.bauten.any { it.id==f.von } && k.bauten.any { it.id==f.nach }
    }
    val fahrzeuge = (k.fahrten+dekor).mapNotNull { f ->
        val asset = when(f.mittel) {
            Fahrzeug.KUTSCHE -> Modell.KUTSCHE
            Fahrzeug.SEGELBOOT -> Modell.SEGELBOOT
            Fahrzeug.FRACHTER -> Modell.FRACHTSCHIFF
            else -> return@mapNotNull null
        }
        val von = k.fahrtziel(f.von) ?: return@mapNotNull null
        val ziel = k.fahrtziel(f.nach) ?: return@mapNotNull null
        if (von.zerstoert || ziel.zerstoert) return@mapNotNull null
        val weg = if (f.mittel==Fahrzeug.KUTSCHE) k.kutschenpfad(welt,f) else f.weg
        val kante = weg.getOrNull(weg.size/2) ?: return@mapNotNull null
        val titel = if(f in dekor) "Erinnerung · ${f.mittel.name}" else f.mittel.name
        val form = if (asset==Modell.KUTSCHE) SpielObjektForm.ABBAUEINHEIT else SpielObjektForm.FRACHTSCHIFF
        KantenObjektAuflage(kante,SpielObjektTyp(titel,farbe(von.besitzer),form,
            spieler=if (f in dekor) emptySet() else setOf(von.besitzer.wert),modellAsset=asset),
            objektId="${f.mittel.name.lowercase()}:${f.von}:${f.nach}",
            bewegungsRoute=weg,routenStart=von.ecke,istKapitelFahrt=f !in dekor,erinnerung=f in dekor,
            kutschenfracht=if (asset==Modell.KUTSCHE && f !in dekor) vorrat[von.besitzer].orEmpty() else emptyMap(),
            zielbetrieb=ziel.feld?.zu3DPosition())
    }
    val ecktruppen = mutableListOf<EckObjektAuflage>()
    val versetzt = mutableListOf<KantenObjektAuflage>()
    for ((ort,gruppe) in k.truppengruppen(welt)) {
        val t = gruppe.first()
        val form = if (t.mittel==Fahrzeug.KRIEGSSCHIFF) SpielObjektForm.KRIEGSSCHIFF else SpielObjektForm.PANZER
        val typ = SpielObjektTyp(t.mittel.truppenname,farbe(t.besitzer),form,
            spieler=setOf(t.besitzer.wert), truppenanzahl=gruppe.size,
            infos=if (gruppe.any { it.id in k.handelsbruecken })
                listOf(SpielObjektInfoEintrag("Handelsbrücke","1 Ertragsring · Faktor 1")) else emptyList(),
            modellAsset=when (t.mittel) {
                Fahrzeug.PYROMANE -> Modell.PYROMANE
                Fahrzeug.RITTER -> Modell.RITTER
                Fahrzeug.KRIEGSSCHIFF -> Modell.KRIEGSSCHIFF
                else -> Modell.PANZER
            })
        when (ort) {
            is KartenOrt.Ecke -> ecktruppen += EckObjektAuflage(ort.position,typ)
            is KartenOrt.Kante -> versetzt += KantenObjektAuflage(ort.position,typ,
                objektId="truppe:${t.id}",objektIds=gruppe.map { "truppe:${it.id}" },
                truppenEcke=t.ecke.takeUnless { t.mittel==Fahrzeug.KRIEGSSCHIFF })
            is KartenOrt.Feld -> error("Keine Truppen auf Feldern")
        }
    }
    return grund.copy(
        eckObjekte=grund.eckObjekte + standorte.map { EckObjektAuflage(it.ecke!!,it.objekt()) } + ecktruppen,
        feldObjekte=grund.feldObjekte.filterNot { it.position in belegt } + felder,
        kantenObjekte=kanten + fahrzeuge + lastwagen + versetzt,
        bahnfracht=standorte.filter { it.modern }.associate { it.ecke!! to vorrat[it.besitzer].orEmpty() },
        wirtschaftsringe=standorte.flatMap { b ->
            val e=requireNotNull(b.ecke)
            wirtschaftsringe(e,b.besitzer,farbe(b.besitzer),welt.landNachPosition.keys.filter { e.ring(it)<=b.radius }
                .associateWith { b.faktor(Bau(0,b.besitzer,BauteilTyp.ACKERBAU,feld=it)) })
        } + k.handelsbruecken.values.map { (t) ->
            Wirtschaftsring(t.ecke,t.besitzer,farbe(t.besitzer),1,
                angrenzendeFelder(t.ecke).filter { it in welt.landNachPosition })
        })
}


/** Eine Auswahl verändert ausschließlich die farbigen Flächen der Ansicht. */
internal fun Spielbrett3DModell.mitStartauswahl(
    z: SpielZustand, ich: SpielerId, ecke: KartenEcke?, feld: KartenFeld?,
): Spielbrett3DModell {
    val markt = requireNotNull(z.kapitel).von(ich).firstOrNull()?.ecke
    val land = requireNotNull(z.karte).landNachPosition
    val vorschau = when {
        markt==null && ecke!=null -> {
            val farbe = z.kapitelfarbe(ich)
            val felder = land.keys.filter { ecke.ring(it)<=2 }
            wirtschaftsringe(ecke,ich,farbe,felder.associateWith { if (ecke.ring(it)==1) 2 else 1 })
        }
        markt!=null && feld!=null && feld in land ->
            listOf(Wirtschaftsring(markt,ich,androidx.compose.ui.graphics.Color(0xFFFFC246),3,listOf(feld)))
        else -> return this
    }
    return copy(wirtschaftsringe=wirtschaftsringe+vorschau)
}
