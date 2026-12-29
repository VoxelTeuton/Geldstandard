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

val Bau.umzugskosten get() = mapOf(NAHRUNG to if (gross) 2 else 1)

val umbau = mapOf(BRETTER to 1,ZIEGEL to 1)
val grossbahnhofUmbau = mapOf(BRETTER to 5,ZIEGEL to 4,STAHL to 2)
val Bau.hauptbahnhofKosten get() = if (gross) umbau else mapOf(BRETTER to 3,ZIEGEL to 2)

// Im ersten Kapitel bezeichnet BAHNHOF noch einen Marktplatz.
fun Kapitelstand.bahnhofFreigegeben(id: SpielerId) = standard==ROHSTOFF || hauptstadt(id)!=null

// Bauvorschau, Zugplan und Buchung verwenden dieselbe Ausbaustufe.
fun Kapitelstand.neubau(id: Int, besitzer: SpielerId, typ: BauteilTyp,
                        ecke: KartenEcke? = null, feld: KartenFeld? = null): Bau {
    val kipper = typ==GESCHAEFTSBANK && standard==GOLDSTANDARD
    return Bau(id,besitzer,typ,ecke,feld,modern=standard!=ROHSTOFF && !kipper,kipper=kipper)
}

val holzbau = mapOf(BRETTER to 2,ZIEGEL to 1)
val Bau.stufenkosten get() = if (modern) typ.kosten else if(hafen) mapOf(BRETTER to 2) else holzbau
fun Bau.baukosten() = if (lagerstufe==1) stufenkosten else stufenkosten.mapValues { it.value*lagerstufe }

fun Kapitelstand.lagerAusbaubar(b: Bau) = b.typ==LAGER && !b.zerstoert && b.lagerstufe<3 &&
    (b.modern || standard==ROHSTOFF)
val Fahrzeug.fuhrparkkosten get() = when (this) {
    KUTSCHE -> mapOf(BRETTER to 1)
    SEGELBOOT -> mapOf(BRETTER to 1, WOLLE to 1)
    LKW, FRACHTER -> mapOf(STAHL to 2)
    else -> error("Kein Fuhrparkfahrzeug")
}

/** Auch bei überlappenden Ringen bleibt jeder fremde Standort geschützt. */
fun Kapitelstand.ringsperre(spieler: SpielerId, feld: KartenFeld? = null, ecke: KartenEcke? = null): String? {
    val fremd = bauten.any { ort ->
        ort.besitzer!=spieler && ort.ecke!=null &&
            (feld!=null && ort.ecke.ring(feld)<=ort.radius || ecke!=null && ort.ecke.gitterAbstand(ecke)<=ort.radius)
    }
    if (!fremd && handelsbruecken.values.none { (t) ->
        t.besitzer!=spieler && (feld!=null && t.ecke in feld.ecken() || ecke!=null && t.ecke.gitterAbstand(ecke)<=1)
    }) return null
    val ort = if (feld!=null) "Dieses Feld" else "Diese Ecke"
    return "$ort liegt im Ertragsring eines anderen Reichs. Hier darfst du nicht bauen."
}

/** Die Suche nach freien Feldern berücksichtigt auch noch unbebaute fremde Ringe. */
internal fun List<Bau>.fremdeRingfelder(spieler: SpielerId?) = asSequence()
    .filter { it.besitzer!=spieler && it.ecke!=null }
    .flatMap { KartenHexagon(requireNotNull(it.ecke),it.radius).felder() }

fun List<Bau>.belegteBaufelder(spieler: SpielerId? = null): Set<KartenFeld> =
    fremdeRingfelder(spieler).toCollection(mapNotNullTo(mutableSetOf()) { it.feld })

internal fun Kapitelstand.fremdeRingfelder(spieler: SpielerId, ausnahme: Bau? = null) =
    (if (ausnahme==null) bauten else bauten-ausnahme).fremdeRingfelder(spieler) + handelsbruecken.values.asSequence()
        .filter { it.ritter.besitzer!=spieler }.flatMap { angrenzendeFelder(it.ritter.ecke) }

fun Kapitelstand.belegteBaufelder(spieler: SpielerId): Set<KartenFeld> =
    fremdeRingfelder(spieler).toCollection(bauten.mapNotNullTo(mutableSetOf()) { it.feld })

internal fun Buchung.pruefeBauplatz(feld: KartenFeld? = null, ecke: KartenEcke? = null) {
    if (ringschutz) k.ringsperre(s,feld,ecke)?.let { throw IllegalArgumentException(it) }
}

fun Spielkarte.geeignet(t: BauteilTyp, f: KartenFeld): Boolean {
    val g=landNachPosition[f] ?: return false
    if (t!=ANGLER && istTeichfeld(f)) return false
    return when(t) {
        FOERSTER -> g==GelaendeTyp.WALD
        ACKERBAU,VIEHHOF -> g==GelaendeTyp.EBENE
        ANGLER -> istFischerstandort(f)
        else -> t.benoetigtesVorkommen?.let { vorkommenAn(f)==it } ?: true
    }
}

// Der Fischer braucht trotz seines Wolleinsatzes eine Anlaufzeit.
internal val BauteilTyp.ertragAbFolgerunde: Boolean
    get() = this==ANGLER || produktionsArt!=ProduktionsArt.KEINE && rezepte.all { it.verbrauch.isEmpty() }

/** Auch beim Fortsetzen eines pausierten Abrisses ist eine neue Bestätigung erforderlich. */
fun SpielZustand.abrissAuftrag(a: Auftrag): Auftrag? = when (a.vorgang) {
    ABRISS -> a
    BAU_FORTSETZEN -> kapitel?.reiche?.get(aktiverSpieler)?.pausierteBauten?.getOrNull(a.id)?.takeIf { it.vorgang == ABRISS }
    else -> null
}

fun SpielZustand.abrissSperre(b: Bau): String? {
    val k = requireNotNull(kapitel)
    return when {
        b.besitzer != aktiverSpieler -> "Nur eigene Gebäude können abgerissen werden."
        spielabschnitt == Spielabschnitt.RUNDE_NULL -> if (b.ecke!=null && k.von(b.besitzer).size>1)
            "Nimm zuerst die zugehörigen Startbetriebe zurück." else null
        b.typ==HAUPTBAHNHOF -> "Der Hauptbahnhof muss erhalten bleiben."
        b.ecke!=null && k.von(b.besitzer).none { it.id!=b.id && it.ecke!=null && !it.hafen } ->
            "Der letzte Hauptstandort muss erhalten bleiben."
        k.schulden.any { it.bank==b.id } -> "Tilge zuerst die Anleihen dieser Geschäftsbank."
        b.grubengold>0 -> "Schließe die Grube an und transportiere zuerst das Gold ab."
        b.einlagen.values.any { it!=0 } -> "Hole zuerst die vorhandenen Goldeinlagen ab."
        b.lager.values.any { it!=0 } || b.wareneingang.isNotEmpty() -> "Leere zuerst das Lager."
        else -> null
    }
}

fun SpielZustand.abrissErstattung(b: Bau, pfad: Schienenpfad? = null): Geld? {
    val k = requireNotNull(kapitel)
    if (k.standard == ROHSTOFF) return null
    if (b.zerstoert && pfad==null) return Geld.NULL
    val kosten = if (pfad==null) b.baukosten() else {
        val n = k.entfallendeAbschnitte(pfad)
        if (n==0) return Geld.NULL
        mapOf(BRETTER to n,STAHL to n)
    }
    if (!marktpreise.keys.containsAll(kosten.keys)) return null
    val wert = kosten.entries.fold(Geld.NULL) { sum,(w,n) -> sum+marktpreise.getValue(w)*n }
    return (wert*60).geteiltDurch(100)
}

internal fun Buchung.bauen(a: Auftrag, planbarerBau: Boolean) {
    when(a.vorgang) {
        BAU -> {
            val typ=requireNotNull(a.bau)
            require(typ.art==BauteilArt.WIRTSCHAFTSREGION || typ in listOf(BAHNHOF,HAFEN))
            require(!moderneStandorte || typ!=BAHNHOF || k.bahnhofFreigegeben(s)) {
                "Renoviere zuerst einen eigenen Marktplatz zum Hauptbahnhof."
            }
            val alterBankbau=typ==GESCHAEFTSBANK && !direkterBankbau
            require(alterBankbau || k.betriebFreigegeben(typ)) {
                when (typ) {
                    GESCHAEFTSBANK -> "Kipper & Wigger ist erst ab dem Goldstandard baubar."
                    in spaeteBetriebe -> "Industrie erst im Goldstandard."
                    else -> "Noch nicht entdeckt."
                }
            }
            val standort=standortAbFolgerunde && standard==ROHSTOFF && a.ecke!=null
            val entwurf=if (alterBankbau) Bau(nummer(),s,typ,a.ecke,a.feld,standard!=ROHSTOFF,kipper=k.muenzamt!=null)
                else k.neubau(nummer(),s,typ,a.ecke,a.feld)
            val b=entwurf.copy(versorgt=!standort,imBau=standort || planbarerBau && typ.ertragAbFolgerunde)
            if(typ.art==BauteilArt.VERWALTUNGSSTANDORT) {
                require(a.feld==null)
                abstand(b)
            } else {
                val feld=requireNotNull(a.feld)
                pruefeBauplatz(feld)
                if (typ==GOLDMINE) require(!k.goldErschoepft(feld)) {
                    "Dieses Goldvorkommen ist erschöpft."
                }
                require(a.ecke==null && welt.geeignet(typ,feld) && k.bauten.none { it.feld==feld }) { "Ungeeignetes oder belegtes Feld." }
                if(standard!=ROHSTOFF && k.ringOrt(b)==null) require(reich.offen.isEmpty()) { "Zuerst Außenbetriebe umstellen." }
            }
            verplane(b.baukosten())
            k=k.copy(bauten=k.bauten+b)
            expandiere(s, neubauten = 1)
            if (typ==GOLDMINE && k.goldfelder==null) goldmeldung(b.id,Goldereignis.ERRICHTET)
            if (b.ecke!=null) gleiseAnschliessen(b)
            ringe()
        }
        UMZUG -> {
            val b=aktuell(a.id)
            require(!b.modern && !b.schiene && b.ecke!=null) { "Dieser Standort kann nicht umziehen." }
            require(b.umzug!=runde) { "Dieser Standort ist in dieser Runde schon umgezogen." }
            require(k.kriege.none { it.beteiligt(s) }) { "Umzüge sind nur im Frieden möglich." }
            val ziel=if(b.hafen && standard!=ROHSTOFF) {
                require(k.bauten.any { it.typ==HAUPTBAHNHOF && b.ecke.gitterAbstand(it.ecke!!)<4 })
                welt.landNachPosition.keys.asSequence().flatMap { it.ecken() }.distinct()
                    .filter { welt.kueste(it) }.sortedWith(compareBy<KartenEcke> { b.ecke.gitterAbstand(it) }.thenBy { it })
                    .firstOrNull { ort -> runCatching { abstand(b.copy(ecke=ort,modern=true)) }.isSuccess &&
                        k.fahrten.filter { it.mittel==SEGELBOOT && (it.von==b.id || it.nach==b.id) }.all {
                            welt.kuerzesterWasserweg(ort,k.bau(if(it.von==b.id) it.nach else it.von).ecke!!)!=null
                        } } ?: error("Keine geeignete Küstenecke.")
            } else requireNotNull(a.ecke) { "Wähle eine benachbarte Ecke." }.also {
                require(it in benachbarteEcken(b.ecke)) { "Wähle eine benachbarte Ecke." }
            }
            abstand(b.copy(ecke=ziel))
            if (b.hafen && standard==ROHSTOFF) {
                fun ecke(id: Int) = if (id==b.id) ziel else requireNotNull(k.bau(id).ecke)
                val routen = k.fahrten.filter { it.mittel==SEGELBOOT && it.gegenstelle(b.id)!=null }.associateWith { f ->
                    val weg = requireNotNull(welt.kuerzesterWasserweg(ecke(f.von),ecke(f.nach))) {
                        "Der Umzug würde einen Seeweg unterbrechen."
                    }
                    f.copy(weg=weg)
                }
                k=k.copy(fahrten=k.fahrten.map { routen[it] ?: it },erinnerungen=k.erinnerungen.map { routen[it] ?: it })
            }
            verplane(b.umzugskosten,b.id)
            aendere(k.bau(b.id).copy(ecke=ziel,umzug=runde))
            ringe()
        }
        AUSBAU -> {
            val b=aktuell(a.id)
            if (b.typ==LAGER) {
                require(k.lagerAusbaubar(b)) {
                    if (!b.modern && standard!=ROHSTOFF) "Renoviere zuerst zur Lagerhalle."
                    else "Das Lager ist vollständig ausgebaut."
                }
                verplane(b.stufenkosten,k.zugang(b)?.id)
                aendere(k.bau(b.id).copy(lagerstufe=b.lagerstufe+1))
                return
            }
            require(b.modern || standard==ROHSTOFF) { "Neue Großmarktplätze sind nur im Rohstoffstandard möglich." }
            require(b.typ==BAHNHOF || b.hafen && !b.gross && b.modern)
            val t=if(b.hafen) GROSSHAFEN else GROSSBAHNHOF
            verplane(if(b.modern) t.kosten else holzbau,b.id)
            aendere(k.bau(b.id).copy(typ=t))
            ringe()
        }
        REPARIEREN -> {
            val b = aktuell(a.id,auchRuine=true)
            require(b.zerstoert && b.feld!=null) { "Nur zerstörte Feldgebäude lassen sich reparieren." }
            verplane(b.baukosten())
            aendere(k.bau(b.id).copy(zerstoert=false,abgebrannt=false,krater=false,forstunfallRunde=null,
                imBau=b.forstunfallRunde!=null && b.typ.ertragAbFolgerunde))
        }
        RENOVIEREN -> renovieren(a)
        SCHIENEN -> schienenBauen(a)
        ANSCHLUSS,VERBINDEN -> verbinden(a)
        FUHRPARK -> {
            val f=requireNotNull(a.fahrzeug)
            require(if(standard==ROHSTOFF) f in listOf(KUTSCHE,SEGELBOOT) else f in listOf(LKW,FRACHTER))
            verplane(f.fuhrparkkosten)
            fuhrpark(f,1)
        }
        ABRISS -> {
            a.schienenpfad?.let {
                require(a.id==it.von)
                schienenAbreissen(it)
                return
            }
            val b=aktuell(a.id,auchRuine=true)
            z.abrissSperre(b)?.let { throw IllegalArgumentException(it) }
            z.abrissErstattung(b)?.let { ausland(it) }
            if (b.ecke!=null) trenneStandort(b.id)
            val weg=k.fahrten.filter { it.von==b.id || it.nach==b.id }
            for(f in weg) if(f.mittel!=BAHN) fuhrpark(f.mittel,1)
            k=k.copy(bauten=k.bauten-b,fahrten=k.fahrten-weg.toSet(),
                erinnerungen=k.erinnerungen.filterNot { it.von==b.id || it.nach==b.id },
                offeneGleise=k.offeneGleise.filterNot { it.von==b.id },truppen=k.truppen.map { if(it.belagert==b.id) it.copy(belagert=null) else it })
            reich(reich.copy(manuell=reich.manuell-b.id,wahl=reich.wahl?.takeUnless { it==b.id }))
            ringe()
        }
        else -> error("Unbekannter Bauauftrag")
    }
}

internal fun Buchung.renovieren(a: Auftrag) {
    val b=aktuell(a.id)
    require(standard!=ROHSTOFF && !b.modern)
    require(!direkterBankbau || !b.primitiveBank) { "Kipper & Wigger wird im Fiatstandard automatisch zur Geschäftsbank." }
    val erstes=k.hauptstadt(s)==null
    var typ=b.typ
    var kosten=umbau
    if(erstes) {
        require(b.ecke!=null && !b.hafen && (!reich.brauchtGross || b.gross)) { "Zuerst die Reichszentrale gründen." }
        typ=HAUPTBAHNHOF
        kosten=b.hauptbahnhofKosten
    } else if(b.ecke!=null && !b.hafen) {
        require(b.schiene) { "Zuerst eine vollständige Schienenstrecke bauen." }
        if(b.gross && a.bau==GROSSBAHNHOF) kosten=grossbahnhofUmbau else typ=BAHNHOF
    } else if(b.feld!=null) {
        require(k.zugang(b)?.modern==true && (k.standortring(b)!=null || k.fahrten.any { it.nach==b.id && it.mittel==LKW })) {
            "Zuerst Standort und Transportanschluss modernisieren."
        }
    }
    if(b.ecke!=null) abstand(b.copy(typ=typ,modern=true))
    verplane(kosten,k.zugang(b)?.id)
    if(typ==GESCHAEFTSBANK) alteBankUmstellen(b)
    aendere(k.bau(b.id).copy(typ=typ,modern=true,lagerstufe=1))
    if(erstes) reich(reich.copy(wahl=null,hinweis=false))
    val bahnen=k.fahrten.filter { it.mittel==BAHN && k.bau(it.von).modern && k.bau(it.nach).modern }
    k=k.copy(fahrten=k.fahrten.filterNot { f -> f.mittel==KUTSCHE && bahnen.any { setOf(it.von,it.nach)==setOf(f.von,f.nach) } })
    ringe()
}

