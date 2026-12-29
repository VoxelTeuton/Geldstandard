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
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.engine.SpielSchrittErgebnis

fun SpielZustand.auftrag(a: Auftrag) = SpielAktion.Kapitel(requireNotNull(aktiverSpieler),requireNotNull(zugStatus).zugId,a)

object KapitelRegeln {
    fun aktionen(z: SpielZustand, s: SpielerId): List<SpielAktion> {
        if(z.ergebnis!=null) return emptyList()
        val k=requireNotNull(z.kapitel)
        val antworten = k.reiche[s]?.aufrufe.orEmpty().flatMap { aufruf ->
            listOf(true,false).map { beitritt ->
                SpielAktion.Kapitel(s,requireNotNull(z.zugStatus).zugId,aufruf.antwort(beitritt))
            }
        }
        if(z.aktiverSpieler!=s) return antworten
        if (z.spielabschnitt==Spielabschnitt.RUNDE_NULL) {
            val platz = z.startvorschlag() ?: return listOf(z.auftrag(Auftrag(VERWERFEN)))
            return buildList {
                if (k.von(s).isEmpty()) add(z.auftrag(Auftrag(BAU,ecke=platz.ecke,bau=BAHNHOF)))
                else {
                    add(z.auftrag(Auftrag(VERWERFEN)))
                    if (platz.felder.isEmpty()) add(SpielAktion.ZugBeenden)
                    for ((typ,feld) in platz.felder) add(z.auftrag(Auftrag(BAU,bau=typ,feld=feld)))
                }
            }
        }
        return antworten + buildList {
            add(Auftrag(ENDE))
            k.muenzamt?.let { amt ->
                add(Auftrag(PRAEGEN))
                if (amt.beutel(s).restMg>=amt.aktuell.mgProCent) add(Auftrag(PRAEGEN,menge=0))
                k.kipper(s).firstOrNull()?.let { bank ->
                    for ((runde,wert) in amt.beutel(s).muenzen)
                        add(Auftrag(SCHMELZEN,bank.id,ziel=runde,betrag=wert))
                }
            }
            if (k.standard!=Standard.ROHSTOFF && k.von(s).any { it.zerstoert && it.feld!=null })
                add(Auftrag(ALLE_REPARIEREN))
            for(b in k.von(s)) {
                if (b.zerstoert) {
                    add(Auftrag(REPARIEREN,b.id))
                    continue
                }
                if(!b.modern && !b.primitiveBank) add(Auftrag(RENOVIEREN,b.id))
                if(b.ecke!=null || k.lagerAusbaubar(b)) add(Auftrag(AUSBAU,b.id))
            }
            if (k.standard==ROHSTOFF) for (fahrt in k.fahrten) {
                if (k.fahrtziel(fahrt.von)?.besitzer!=s) continue
                when (fahrt.mittel) {
                    KUTSCHE -> add(Auftrag(KUTSCHENFAHRT_BEENDEN,fahrt.von,fahrt.nach))
                    SEGELBOOT -> add(Auftrag(SEGELFAHRT_BEENDEN,fahrt.von,fahrt.nach))
                    else -> Unit
                }
            }
            if (k.kriege.any { it.beteiligt(s) } || k.truppen.any { it.besitzer==s && it.mittel==PYROMANE }) {
                val platz by lazy { z.beuteplatz() }
                for (t in k.truppen.filter { it.besitzer==s }) for ((b,art) in k.angriffsoptionen(t,z.rundenzähler)) {
                    if (art==PLUENDERN) {
                        for ((ware,n) in b.lager) if (n>0 && platz>0)
                            add(Auftrag(art,t.id,b.id,geben=ware,menge=minOf(n,platz)))
                    } else add(Auftrag(art,t.id,b.id,bestaetigt=art==ZERSTOEREN || art==BRAND_LEGEN))
                }
            }
            for (p in k.reiche.keys - s) {
                if (!k.feinde(s,p) && !k.verbuendet(s,p)) add(Auftrag(KRIEG,partner=p))
                if (k.beistand(s,p)) add(Auftrag(BUENDNIS_ENDE,partner=p))
                if (k.handelspartner(s,p)) add(Auftrag(HANDELSBUENDNIS_ENDE,partner=p))
                addAll(k.vertragsoptionen(s,p))
            }
            for (v in k.vertraege.filter { it.an==s }) {
                add(v.antwort(true))
                add(v.antwort(false))
            }
            for(g in k.angebote) add(Auftrag(if(g.von==s) STORNO else ANNEHMEN,g.id))
        }.map { if (it.vorgang == ENDE) SpielAktion.ZugBeenden else z.auftrag(it) }.filter { runCatching { schritt(z,it) }.isSuccess }
    }
    fun schritt(z: SpielZustand, a: SpielAktion): SpielSchrittErgebnis {
        val aktion = if (a == SpielAktion.ZugBeenden) z.auftrag(Auftrag(ENDE)) else a
        require(aktion is SpielAktion.Kapitel) { "Diese Aktion ist im Kapitelsystem nicht verfügbar." }
        require((aktion.auftrag.planbeleg!=null)==aktion.auftrag.vorgang.istPlanaenderung)
        require(aktion.auftrag.goldauflage==null || aktion.auftrag.vorgang in listOf(FRIEDENSANGEBOT,VERTRAGSANTWORT))
        require(aktion.auftrag.ritter.isEmpty() || aktion.auftrag.vorgang==MARSCH)
        require(aktion.auftrag.seestart==null || aktion.auftrag.vorgang==MARSCH)
        // Frühere einseitige Friedensschlüsse bleiben in gespeicherten Ereignissen abspielbar.
        require(aktion.auftrag.vorgang != FRIEDEN) { "Ein einseitiger Friedensschluss ist nicht möglich." }
        require(aktion.auftrag.vorgang!=EINLAGERN) { "Gold bleibt im Lager oder wird beim Münzpräger geprägt." }
        if (aktion.auftrag.vorgang==EINHEIT) {
            require(z.kapitel?.bauten?.none { it.id==aktion.auftrag.id && it.imBau }==true) {
                "Einheiten können hier erst ab der nächsten Runde aufgestellt werden."
            }
        }
        // Nur neue Befehle einschränken. Gebuchte Altpartien bleiben abspielbar.
        val stand = requireNotNull(z.kapitel)
        val handel = aktion.auftrag
        if (handel.vorgang==ANGEBOT || handel.vorgang==DIREKTTAUSCH)
            stand.standard.pruefeHandelsart(handel)
        if (handel.vorgang==ANNEHMEN || handel.antwortAuf!=null) {
            val id = if (handel.vorgang==ANNEHMEN) handel.id else handel.antwortAuf
            stand.angebote.firstOrNull { it.id==id && it.angebot.vorgang==ANGEBOT }
                ?.let { stand.standard.pruefeHandelsart(it.angebot) }
        }
        if (handel.vorgang==IMPORT || handel.vorgang==EXPORT)
            require(stand.standard!=ROHSTOFF) { "Import und Export sind erst ab dem Goldstandard möglich." }
        if (handel.vorgang==STEGTAUSCH) {
            require(stand.standard==ROHSTOFF) { "Stegtausch ist nur in Kapitel 1 möglich." }
            require(aktion.auftrag.geben!=GOLD && aktion.auftrag.nehmen!=GOLD) {
                "Am Steg ist kein Goldhandel möglich. Tausche Gold mit anderen Spielern."
            }
        }
        val abriss = z.abrissAuftrag(aktion.auftrag)
        if (abriss != null) {
            require(aktion.auftrag.bestaetigt) { "Bestätige zuerst den Abriss." }
        }
        if (aktion.auftrag.vorgang == ANLEIHE) {
            require(z.kapitel?.standard!=ROHSTOFF) { "Private Anleihen gibt es ab dem Goldstandard." }
            if (aktion.auftrag.bestaetigt) {
                require(z.kapitel?.standard==FIAT) { "Die Geschäftsbank kauft Anleihen erst im Fiatstandard." }
                require(aktion.auftrag.id > 0) { "Wähle einen freien Platz bei einer Geschäftsbank." }
            }
        }
        val befehl = if (aktion.auftrag.vorgang==MARSCH && aktion.auftrag.ritter.isEmpty()) {
            val k = requireNotNull(z.kapitel)
            val t = k.truppen.firstOrNull { it.id==aktion.auftrag.id && it.mittel==RITTER }
            if (t==null) aktion.auftrag else aktion.auftrag.copy(ritter=k.rittergruppe(t))
        } else aktion.auftrag
        val panzermarsch = befehl.vorgang==MARSCH && z.kapitel?.truppen?.any {
            it.id==befehl.id && it.mittel==PANZER
        }==true
        val mitNaturgefahren = befehl.vorgang==ENDE && z.spielabschnitt==Spielabschnitt.REGULAER
        val mitVorfaellen = mitNaturgefahren || befehl.vorgang==BRAND_LEGEN && z.spielabschnitt==Spielabschnitt.REGULAER
        val abfangen = befehl.vorgang==MARSCH && befehl.ziel!=0
        val ausfuehrung=if (befehl.vorgang==BAU_FORTSETZEN)
            stand.reiche[aktion.spieler]?.pausierteBauten?.getOrNull(befehl.id) ?: befehl else befehl
        val e = SpielEreignis.KapitelGebucht(aktion.spieler,aktion.zug,befehl,
            // Den Ausgangsstand auch dann sichern, wenn der Zug mit Handel oder Diplomatie beginnt.
            planbarerBau=z.spielabschnitt==Spielabschnitt.REGULAER && aktion.spieler==z.aktiverSpieler &&
                befehl.vorgang.imZugplan,
            bauZurueckgenommen=abriss != null && z.istBauruecknahme(abriss),
            aufNachbarecke=ausfuehrung.vorgang==EINHEIT && ausfuehrung.ecke!=null,
            grubenvorrat=aktion.auftrag.vorgang==ENDE && z.spielabschnitt==Spielabschnitt.REGULAER,
            eigenversorgung=z.spielabschnitt==Spielabschnitt.REGULAER,
            netzversorgung=z.spielabschnitt==Spielabschnitt.REGULAER,
            lagerpruefungAmEnde=z.spielabschnitt==Spielabschnitt.REGULAER,
            lagerImBau=z.kapitel?.bauten?.any { it.imBau && it.ecke!=null }==true,
            standortAbFolgerunde=z.spielabschnitt==Spielabschnitt.REGULAER && z.kapitel?.standard==ROHSTOFF &&
                (befehl.vorgang==BAU && befehl.ecke!=null || befehl.vorgang==BAU_FORTSETZEN),
            stammverbrauch=z.spielabschnitt==Spielabschnitt.REGULAER,
            stammverbrauchGrossmarkt=z.spielabschnitt==Spielabschnitt.REGULAER,
            betreuungskosten=z.spielabschnitt==Spielabschnitt.REGULAER && z.kapitel?.standard==ROHSTOFF,
            direkterBankbau=when (befehl.vorgang) {
                BAU -> befehl.bau==GESCHAEFTSBANK
                BAU_FORTSETZEN, RENOVIEREN -> true
                ENDE -> z.kapitel?.standard==GOLDSTANDARD && z.kapitel?.muenzamt==null
                else -> false
            },
            muenzstandard=befehl.vorgang==ENDE && z.kapitel?.standard==ROHSTOFF,
            kreditpruefung=z.kapitel?.standard==FIAT || befehl.vorgang==ENDE && z.kapitel?.standard==GOLDSTANDARD,
            naturgefahren=mitNaturgefahren, forstunfaelle=mitNaturgefahren, forstunfallAnHolzbauten=mitNaturgefahren,
            moderneStandorte=befehl.vorgang in listOf(BAU,BAU_FORTSETZEN,EINHEIT),
            doppeltesRisiko=mitNaturgefahren, gemeinsameNaturgefahren=mitNaturgefahren,
            asteroideneinschlaege=mitNaturgefahren,
            ereignisbuch=mitVorfaellen, ereignisseJeStandort=mitVorfaellen,
            konfliktbuch=mitVorfaellen || befehl.vorgang==KRIEG || abfangen && befehl.bestaetigt,
            pyromanenabwehr=abfangen,
            eigenerAngriffsbericht=when (befehl.vorgang) {
                MARSCH -> !abfangen
                EROBERN, BELAGERN, PLUENDERN, ZERSTOEREN -> true
                else -> false
            },
            brandstifterErfasst=befehl.vorgang==BRAND_LEGEN,
            gekuerzteTauschkurse=when (befehl.vorgang) {
                STEGTAUSCH -> true
                DIREKTTAUSCH -> befehl.istTausch
                ANNEHMEN -> z.kapitel?.angebote?.any { it.id==befehl.id && it.angebot.istTausch }==true
                else -> false
            },
            marschAufLinien=ausfuehrung.vorgang==MARSCH || ausfuehrung.vorgang==EINHEIT,
            eckenbrand=befehl.vorgang==BRAND_LEGEN || befehl.vorgang==ENDE && z.kapitel?.standard==ROHSTOFF &&
                z.kapitel!!.truppen.any { it.mittel==PYROMANE },
            panzerschaeden=panzermarsch,
            ritterschutz=panzermarsch,
            ringschutz=when (aktion.auftrag.vorgang) {
                BAU, BAU_FORTSETZEN, UMZUG, SCHIENEN -> true
                else -> false
            })
        val nachher = buchen(z,e)
        val beleg = if(z.kapitel?.standard!=nachher.kapitel?.standard) nachher.kapitel!!.wechsel.last() else null
        val gebucht = e.copy(wechsel=beleg,handelswechsel=beleg!=null)
        return SpielSchrittErgebnis(nachher.nachHandelswechsel(gebucht),listOf(gebucht))
    }

    fun anwenden(z: SpielZustand, e: SpielEreignis): SpielZustand {
        if (e is SpielEreignis.AlleinspielBegonnen) {
            val s = requireNotNull(z.ergebnis?.gewinner)
            return z.copy(alleinspiel=true,ergebnis=null,aktiverSpieler=s,zugStatus=ZugStatus((z.zugStatus?.zugId ?: 0)+1,s,ZugPhase.Zug))
        }
        require(e is SpielEreignis.KapitelGebucht)
        val neu = buchen(z,e)
        val gewechselt = neu.kapitel?.standard!=z.kapitel?.standard
        require(gewechselt == (e.wechsel!=null) && (!gewechselt || e.wechsel==neu.kapitel!!.wechsel.last())) {
            "Der gespeicherte Kapitelwechsel passt nicht zur Rundenabrechnung."
        }
        return neu.nachHandelswechsel(e)
    }

    private fun SpielZustand.nachHandelswechsel(e: SpielEreignis.KapitelGebucht): SpielZustand {
        if (!e.handelswechsel) return this
        val k = requireNotNull(kapitel)
        return copy(kapitel=k.copy(angebote=k.angebote.filterNot { it.angebot.vorgang==ANGEBOT }))
    }

    private fun buchen(z: SpielZustand, e: SpielEreignis.KapitelGebucht): SpielZustand {
        require(z.ergebnis == null && z.zugStatus?.zugId == e.zug) { "Der Auftrag gehört nicht zum aktuellen Zug." }
        return z.mitBauplanung(e)
    }
}

class Rohstoffmangel(val ware: Rohstoff, val bedarf: Int, val verfuegbar: Int) :
    IllegalArgumentException("Es fehlen ${bedarf - verfuegbar} $ware.")

fun Kapitelstand.lager(id: SpielerId, ort: Int?, lagerImBau: Boolean = true): List<Bau> {
    val standorte = von(id)
    val start = ort?.let { bau(it) } ?: hauptstadt(id) ?: standorte.firstOrNull { it.ecke!=null }
    if(start==null) return emptyList()
    require(start.besitzer==id)
    if (!lagerImBau && start.imBau && start.ecke!=null) return emptyList()
    val erreichbar=netz(start, mitBaulagern=lagerImBau)
    return standorte.filter { b -> b.platz>0 && (b.id in erreichbar ||
        b.typ==LAGER && zugang(b)?.let { !it.imBau && it.id in erreichbar }==true) }
        .sortedBy { it.id!=start.id }
}

/** Eine Buchung arbeitet nur auf lokalen Kopien. Scheitert eine Prüfung, wird nichts übernommen. */
internal class Buchung(var z: SpielZustand, val ringschutz: Boolean = true, val grubenvorrat: Boolean = true,
                       val eigenversorgung: Boolean = true, val stammverbrauch: Boolean = true,
                       val betreuungskosten: Boolean = true, val stammverbrauchGrossmarkt: Boolean = stammverbrauch,
                       val naturgefahren: Boolean = true, val brandstifterErfasst: Boolean = true,
                       val ritterschutz: Boolean = true, val eckenbrand: Boolean = true,
                       val doppelterGoldaufschlag: Boolean = true, val marschAufLinien: Boolean=true,
                       val forstunfaelle: Boolean = true, val gekuerzteTauschkurse: Boolean = true,
                       val netzversorgung: Boolean = true, val ereignisbuch: Boolean = true,
                       val lagerpruefungAmEnde: Boolean = true, val standortAbFolgerunde: Boolean = true,
                       val moderneStandorte: Boolean = true, val doppeltesRisiko: Boolean = true,
                       val forstunfallAnHolzbauten: Boolean = true, val gemeinsameNaturgefahren: Boolean = true,
                       val kreditpruefung: Boolean = true, val muenzstandard: Boolean = true,
                       val direkterBankbau: Boolean = true, val ereignisseJeStandort: Boolean = true,
                       val lagerImBau: Boolean = true, val konfliktbuch: Boolean = true,
                       val pyromanenabwehr: Boolean = false, val asteroideneinschlaege: Boolean = true,
                       val eigenerAngriffsbericht: Boolean = false) {
    // Nur während einer Abrechnung, niemals als überfüllter Lagerbestand im Spielstand.
    val ueberschuesse = mutableMapOf<Int,MutableMap<Rohstoff,Int>>()
    var k = requireNotNull(z.kapitel)
    val welt = requireNotNull(z.karte)
    private var netz: Marschwege?=null
    fun marschwege(t: Truppe): Marschwege = netz?.takeIf { it.mittel==t.mittel && it.besitzer==t.besitzer }
        ?: Marschwege(welt,k,t.mittel,t.besitzer,marschAufLinien).also { netz=it }
    val s = requireNotNull(z.aktiverSpieler)
    val zug = requireNotNull(z.zugStatus).zugId
    val runde get() = z.rundenzähler
    val standard get() = k.standard
    val reich get() = k.reiche.getValue(s)
    val eigene get() = k.von(s)
    // Erst bei der Abrechnung auswerten, nachdem alle Bauten und Fahrten feststehen.
    val standortkosten by lazy {
        k.standortkosten(s,stammverbrauch,betreuungskosten,stammverbrauchGrossmarkt,z.marktpreise,welt)
    }
    fun fixkosten(ort: Bau) = standortkosten.getValue(ort.id).bedarf
    val gold get() = k.gold
    fun gold(g: Goldbilanz) { k=k.copy(gold=g) }
    fun reich(r: Reich, id: SpielerId=s) { k=k.copy(reiche=k.reiche+(id to r)) }
    fun aktuell(id: Int, auchRuine: Boolean = false) = requireNotNull(k.bauten.find { it.id==id }) {
        "Das Gebäude fehlt. Setze zuerst den zugehörigen Bauplan fort."
    }.also {
        require(it.besitzer==s) { "Fremdes Gebäude." }
        require(auchRuine || !it.zerstoert) { "Repariere zuerst das zerstörte Gebäude." }
    }
    fun aendere(b: Bau) { k=k.copy(bauten=k.bauten.map { if(it.id==b.id) b else it }) }
    fun nummer(): Int = k.nummer.also { k=k.copy(nummer=Math.incrementExact(it)) }
    fun meldung(text: String) { k=k.copy(meldungen=(k.meldungen+text).takeLast(10)) }
    fun fuhrpark(f: Fahrzeug, delta: Int, id: SpielerId=s) {
        val r=k.reiche.getValue(id)
        val n=Math.addExact(r.frei.getOrDefault(f,0),delta)
        require(n>=0) { "Kein freies Fahrzeug ($f)." }
        reich(r.copy(frei=r.frei+(f to n)),id)
    }
    fun geld(id: SpielerId, delta: Geld) {
        require(z.spieler.any { it.id==id })
        z=z.copy(spieler=z.spieler.map {
            if(it.id!=id) it else it.copy(geldkonto=(it.geldkonto+delta).also { saldo ->
                require(saldo>=Geld.NULL) { "Guthaben reicht nicht aus." }
            })
        })
    }

    fun lager(id: SpielerId, ort: Int?) = k.lager(id,ort,lagerImBau)
    fun ware(w: Rohstoff, delta: Int, id: SpielerId=s, ort: Int?=null, verlust: Boolean=false, lieferung: Boolean=false) {
        var rest=delta
        if(w==GOLD && delta<0) {
            val r=k.reiche.getValue(id)
            val uebertrag=minOf(r.ueberhang,-delta)
            if(uebertrag>0) {
                reich(r.copy(ueberhang=r.ueberhang-uebertrag),id)
                rest+=uebertrag
            }
        }
        val speicher = if(w==GOLD && ort==null && delta<0) k.von(id).filterNot { it.zerstoert } else lager(id,ort)
        if (rest<0) for (b in speicher) {
            if (rest==0) break
            val n=minOf(-rest,b.eingang(w))
            if (n>0) {
                aendere(b.entnehmeEingang(w,n))
                rest+=n
            }
        }
        for(ort in speicher) {
            if(rest==0) break
            val b=if (ort.wareneingang.isEmpty()) ort else k.bau(ort.id)
            val alt=b.lager.getOrDefault(w,0)
            val a=if(rest<0) maxOf(-alt,rest) else minOf(rest,(b.platz-b.lager.values.sum()).coerceAtLeast(0))
            if(a!=0) aendere(b.aendereLager(w,a,lieferung))
            rest-=a
        }
        if (rest < 0) throw Rohstoffmangel(w, -delta, rest - delta)
        require(rest == 0 || verlust && w != GOLD) {
            "Zu wenig Lagerplatz für $w. Erst Platz schaffen oder Gold verkaufen."
        }
    }
    fun zahle(kosten: Map<Rohstoff,Int>,ort: Int?=null) = kosten.forEach { (w,n)-> ware(w,-n,ort=ort) }
    fun ausfuehren(a: Auftrag, planbarerBau: Boolean = true, bauZurueckgenommen: Boolean = false,
                   aufNachbarecke: Boolean = a.vorgang==EINHEIT && a.ecke!=null,
                   panzerschaeden: Boolean = true): SpielZustand {
        require((a.menge>0 || a.vorgang==PRAEGEN && a.menge==0) && a.gegenmenge>0 && a.betrag>=Geld.NULL && a.via.size<=128)
        val imZug = z.spielabschnitt!=Spielabschnitt.RUNDE_NULL && a.vorgang!=ENDE && s in k.reiche
        // Auch beim Weiterspielen eines alten Stands die Basis vor dem ersten neuen Auftrag sichern.
        if (imZug && kreditpruefung && standard==FIAT && reich.kreditbasis==null) {
            reich(reich.copy(kreditbasis=z.kreditbasis(s)))
        }
        val posten = if (imZug) planposten(a) else a
        val startguthaben = if (imZug && standard!=ROHSTOFF)
            reich.geldZuZugbeginn ?: z.spieler.first { it.id==s }.geldkonto else null
        val konto = if (imZug && a.vorgang in setOf(IMPORT,EXPORT,VERKAUFEN,EINLOESEN,TILGEN,PRAEGEN,SCHMELZEN))
            z.spieler.first { it.id==s }.geldkonto else null
        val gebunden = if (imZug) reich.vorgemerkt.size else 0
        val vorher = if (imZug && (reich.zugbeginn==null || a.istBauplan)) vorrat() else emptyMap()
        if (z.spielabschnitt==Spielabschnitt.RUNDE_NULL) aufstellen(a,bauZurueckgenommen)
        else when(a.vorgang) {
            ENDE -> ende()
            VERARBEITEN, LAUF_ZURUECK, AUTO_AN, AUTO_AUS -> verarbeitung(a)
            PAUSE -> {
                val b=aktuell(a.id)
                require(!b.imBau) { "Ertrag erst ab der nächsten Runde." }
                require(b.typ.produktionsArt!=ProduktionsArt.KEINE)
                aendere(b.copy(pausiert=!b.pausiert))
            }
            WAEHLEN -> {
                require(standard==GOLDSTANDARD && k.hauptstadt(s)==null)
                val kandidat=aktuell(a.id)
                require(!kandidat.modern && kandidat.ecke!=null && !kandidat.hafen)
                require(!reich.brauchtGross || kandidat.gross) { "Wähle einen Großmarktplatz." }
                reich(reich.copy(wahl=a.id))
            }
            BESTAETIGEN -> renovieren(Auftrag(RENOVIEREN,requireNotNull(reich.wahl)))
            VERWERFEN -> reich(reich.copy(wahl=null))
            WEITER -> reich(reich.copy(hinweis=false,stillgelegt=emptyList()))
            KUTSCHENFAHRT_BEENDEN -> fahrtBeenden(a,KUTSCHE)
            SEGELFAHRT_BEENDEN -> fahrtBeenden(a,SEGELBOOT)
            BAU,AUSBAU,UMZUG,RENOVIEREN,REPARIEREN,ABRISS,SCHIENEN,VERBINDEN,ANSCHLUSS,FUHRPARK -> bauen(a,planbarerBau)
            SCHUTZBUENDNIS,BUENDNIS_ENDE,HANDELSBUENDNIS,HANDELSBUENDNIS_ENDE,
            FRIEDENSANGEBOT,KRIEGSBEITRITT,VERTRAGSANTWORT -> diplomatie(a)
            KRIEG,FRIEDEN,EINHEIT,MARSCH,EROBERN,PLUENDERN,BELAGERN,ZERSTOEREN,BRAND_LEGEN,AUFGEBEN ->
                militaer(a,aufNachbarecke,panzerschaeden)
            else -> handeln(a)
        }
        if (imZug && s in k.reiche) {
            // Auch nach einer Pause, einem Verkauf oder einer Netzänderung muss der Zug abrechenbar bleiben.
            if (reich.vorgemerkt.isNotEmpty()) pruefeBindungen()
            val buch = when (a.vorgang) {
                AUFGEBEN, WEITER, WAEHLEN, VERWERFEN, VERARBEITEN, LAUF_ZURUECK, AUTO_AN, AUTO_AUS, PAUSE -> reich.zugbuch
                else -> reich.zugbuch + if (konto==null) posten else {
                    val zahlung = z.spieler.first { it.id==s }.geldkonto - konto
                    posten.copy(betrag=if (zahlung.istNegativ()) -zahlung else zahlung)
                }
            }
            val bau = if (a.istBauplan) {
                // Die Kosten sind schon gebucht. Die Vorschau darf sie kein zweites Mal abziehen.
                val nachher = vorrat()
                val summen = reich.bauaufwand.toMutableMap()
                for ((w,n) in vorher) {
                    val verbrauch = n - nachher.getOrDefault(w,0)
                    if (verbrauch>0) summen[w] = Math.addExact(summen.getOrDefault(w,0),verbrauch)
                }
                for (posten in reich.vorgemerkt.drop(gebunden)) {
                    summen[posten.ware] = Math.addExact(summen.getOrDefault(posten.ware,0),posten.menge)
                }
                summen
            } else reich.bauaufwand
            reich(reich.copy(zugbeginn=reich.zugbeginn ?: vorher,geldZuZugbeginn=startguthaben,
                zugbuch=buch,bauaufwand=bau))
        }
        if (standard==GOLDSTANDARD) {
            val amt=k.muenzamt
            if (amt==null) check(z.spieler.fold(z.auslandskonto+z.bankkonto) { sum,p->sum+p.geldkonto } <= Geld.mark(gold.bank))
            else {
                check(amt.ausland.wert()==z.auslandskonto)
                if (amt.sicht==null) {
                    check(z.spieler.all { amt.beutel(it.id).wert()==it.geldkonto })
                    check(amt.beutel.values.sumOf { amt.feingold(it) }+amt.auslandRestMg==gold.bank*MG_PRO_KG)
                }
            }
        }
        val leute=z.spieler.map { p ->
            val orte=k.von(p.id)
            if (z.spielabschnitt==Spielabschnitt.RUNDE_NULL && orte.isEmpty()) return@map p.copy(bauteile=emptyMap())
            val bestand=Rohstoff.entries.associateWith { w -> orte.sumOf { it.bestand(w) } }.filterValues { it>0 }
            val rest = k.reiche[p.id]?.ueberhang ?: 0
            val vorrat = if(rest==0) bestand else bestand+(GOLD to Math.addExact(rest,bestand.getOrDefault(GOLD,0)))
            p.copy(rohstoffe=vorrat,bauteile=orte.groupingBy { it.typ }.eachCount())
        }
        val aktiv=leute.map { it.id }.filterNot { it in z.ausgeschiedeneSpieler }
        if(aktiv.size<=1 && !z.alleinspiel) {
            z=z.copy(ergebnis=SpielErgebnis(aktiv.singleOrNull(),aktiv+z.ausscheidensReihenfolge.reversed(),
                z.ausgeschiedeneSpieler,SpielEndeGrund.LETZTER_SPIELFAEHIGER_SPIELER,runde))
        }
        return z.copy(kapitel=k,spieler=leute)
    }
}

