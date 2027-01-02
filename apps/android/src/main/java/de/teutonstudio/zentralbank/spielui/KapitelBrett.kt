package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.planung.Bereichsauftrag
import de.teutonstudio.zentralbank.fachlogik.planung.PhasenRohstoffBestand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.kategorien.BrettRahmen
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielmenueBereich
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.*

internal data class Marschplan(val auftrag: Auftrag?, val fehler: String, val schaeden: List<Bau>,
                               val bedarf: Int,
                               val kampf: String? = null, val bewacht: List<Bau> = emptyList())

/** Dieselbe Gefechtsbilanz wie im Bericht. Eine fremde Figur am Ziel kann
 * auch einem neutralen Spieler gehören und bleibt dann ein eigener Stapel. */
private fun SpielZustand.marschbegegnung(t: Truppe, a: Auftrag, danach: Kapitelstand): String? {
    val k = requireNotNull(kapitel)
    val ich = t.besitzer
    val vorher = k.reiche[ich]?.kriegsbericht.orEmpty().size
    val gefecht = danach.reiche[ich]?.kriegsbericht.orEmpty().drop(vorher)
        .filterIsInstance<Kriegsereignis.Gefecht>().firstOrNull { it.von==ich }
    fun name(id: SpielerId) = spieler.firstOrNull { it.id==id }?.name ?: id.wert
    val hinweise = mutableListOf<String>()
    if (gefecht!=null) {
        val (eigene,gegner) = gefecht.gruppen.partition { it.spieler==ich }
        fun List<Kampfgruppe>.uebrig() = sumOf { it.anzahl-it.verloren }
        val wer = gegner.map { it.spieler }.distinct().joinToString { name(it) }
        val bilanz = when {
            t.mittel==Fahrzeug.KRIEGSSCHIFF -> "Beide Kriegsschiffe gehen unter."
            t.mittel==Fahrzeug.RITTER && gegner.any { it.mittel==Fahrzeug.PANZER } ->
                "Gegen Panzer gehen alle angreifenden Ritter verloren."
            else -> "Übrig bleiben ${eigene.uebrig()} eigene und ${gegner.uebrig()} feindliche Einheiten."
        }
        hinweise += "${eigene.sumOf { it.anzahl }} gegen ${gegner.sumOf { it.anzahl }} von $wer · $bilanz"
    }
    if (t.mittel!=Fahrzeug.KRIEGSSCHIFF) {
        val amZiel = k.truppen.filter { it.ecke==a.ecke && it.mittel!=Fahrzeug.KRIEGSSCHIFF }
        if (t.mittel==Fahrzeug.RITTER) {
            val ritter = a.ritter.toSet()
            val schonDort = amZiel.count { it.besitzer==ich && it.mittel==Fahrzeug.RITTER && it.id !in ritter }
            if (schonDort>0) {
                val neu = danach.truppen.count { it.id in ritter && it.ecke==a.ecke }
                if (neu>0) hinweise += "$neu + $schonDort = ${neu+schonDort} eigene Ritter"
            }
        }
        for ((wer,gruppe) in amZiel.filter { it.besitzer!=ich && !k.feinde(ich,it.besitzer) }.groupBy { it.besitzer }) {
            val figuren = gruppe.groupingBy { it.mittel }.eachCount().entries.joinToString { (typ,n) ->
                if (typ==Fahrzeug.RITTER) "$n Ritter" else "$n × ${typ.truppenname}"
            }
            hinweise += "Kein Kampf · $figuren von ${name(wer)} · Getrennte Gruppen"
        }
    }
    return hinweise.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

/** Die Vorschau zeigt nur Ruinen, die genau dieser Marsch neu verursacht. */
internal fun SpielZustand.marschvorschau(truppe: Truppe, ziel: KartenOrt, anzahl: Int = Int.MAX_VALUE): Marschplan {
    val route = runCatching {
        val a = marschauftrag(truppe,ziel)
        if (a.ritter.size>anzahl) a.copy(ritter=a.ritter.take(anzahl)) else a
    }
    val probe = route.mapCatching { KapitelRegeln.schritt(this,auftrag(it)).zustand }
    val hinweis = when (val problem=probe.exceptionOrNull()) {
        null -> ""
        is Rohstoffmangel -> "Es fehlen ${problem.bedarf-problem.verfuegbar} ${problem.ware.titel()}."
        else -> problem.message ?: "Kein Weg zum Ziel."
    }
    val schaeden = if (truppe.mittel!=Fahrzeug.PANZER || probe.isFailure) emptyList() else {
        val vorher = requireNotNull(kapitel).bauten.filter { it.zerstoert }.mapTo(hashSetOf()) { it.id }
        requireNotNull(probe.getOrThrow().kapitel).bauten.filter { it.zerstoert && it.id !in vorher }
    }
    val befehl = route.getOrNull()
    val danach = probe.getOrNull()?.kapitel
    val kampf = if (befehl!=null && danach!=null) marschbegegnung(truppe,befehl,danach) else null
    val wache = danach?.truppen?.firstOrNull { it.id==truppe.id && it.mittel==Fahrzeug.RITTER }
    val bewacht = if (wache==null) emptyList() else danach.bewachteFelder(wache)
    val bedarf=danach?.reiche?.get(truppe.besitzer)?.zugbuch?.lastOrNull()?.menge ?:
        befehl?.let { marschbedarf(truppe,it) } ?: 0
    return Marschplan(befehl,hinweis,schaeden,bedarf,kampf,bewacht)
}

@Composable
private fun marschplan(z: SpielZustand, truppe: Truppe, ziel: KartenOrt, anzahl: Int): Marschplan? =
    key(z,truppe,ziel,anzahl) {
        produceState<Marschplan?>(null) {
            value=withContext(Dispatchers.Default) { z.marschvorschau(truppe,ziel,anzahl) }
        }.value
    }

internal enum class KapitelBereich(val titel: String) {
    REICH("Reich"), HANDEL("Handel"), FINANZEN("Finanzen"), VORRAETE("Vorräte")
}

/** Nur Kutschen und Segelboote werden mit einer festen Fahrzeugnummer gebucht. */
internal data class Fahrtwahl(val mittel: Fahrzeug, val nummer: Int? = null) {
    val titel get() = mittel.verkehrsname + (nummer?.let { " $it" } ?: "")
    fun verbinden(von: Int, nach: Int) = Auftrag(VERBINDEN,von,nach,fahrzeug=mittel,fahrzeugNr=nummer)
}

internal fun SpielZustand.truppenring(ziel: KartenEcke): Bauauswahl {
    val k = requireNotNull(kapitel)
    fun hinweis(text: String) = Bauauswahl(emptyList(), hinweis=text)
    val nachbarn = benachbarteEcken(ziel)
    val orte = k.von(requireNotNull(aktiverSpieler)).filter { !it.imBau && it.ecke in nachbarn }
    val ort = orte.firstOrNull { it.modern && it.hafen } ?: orte.firstOrNull()
        ?: return hinweis("Wähle eine Ecke neben einem eigenen Standort.")
    val typen = k.truppentypenAm(ort).filter { ziel in aufstellecken(requireNotNull(ort.ecke),it) }
    if (typen.isEmpty()) return hinweis("Hier kann keine Einheit aufgestellt werden.")
    val optionen = typen.map { typ ->
        val werkzeug = if (typ==Fahrzeug.KRIEGSSCHIFF) SpielKartenWerkzeug.KRIEGSSCHIFF_BAUEN else SpielKartenWerkzeug.PANZER_BAUEN
        Bauoption(werkzeug,einheit=Auftrag(EINHEIT,ort.id,ecke=ziel,fahrzeug=typ))
    }
    return Bauauswahl(optionen,bauvorrat=planbarerVorrat(typen.flatMap { it.truppenkosten.keys }.toSet(),ort.id))
}

/** Bei überlagerten Ebenen teilen sich Bau und Aufstellung den Ring, haben aber unterschiedliche Lager. */
internal fun SpielZustand.kapitelOrtsring(ort: KartenOrt, ebenen: KartenEbenen?): Bauauswahl {
    if (ort !is KartenOrt.Ecke || ebenen?.militaerisch != true) return kapitelBauauswahl(ort)
    val truppen = truppenring(ort.position)
    if (!ebenen.wirtschaftlich || angrenzendeFelder(ort.position).none { it in requireNotNull(karte).landNachPosition }) {
        return truppen
    }
    val bau = kapitelBauauswahl(ort)
    if (bau.optionen.isEmpty()) return truppen
    if (truppen.optionen.isEmpty()) return bau
    return bau.copy(optionen = bau.optionen + truppen.optionen, truppenvorrat = truppen.bauvorrat)
}

internal fun SpielZustand.kapitelBauauswahl(ort: KartenOrt): Bauauswahl {
    val k = requireNotNull(kapitel)
    val welt = requireNotNull(karte)
    val id = requireNotNull(aktiverSpieler)
    val e = (ort as? KartenOrt.Ecke)?.position
    val f = (ort as? KartenOrt.Feld)?.position
    k.ringsperre(id,f,e)?.let { return Bauauswahl(emptyList(),hinweis=it) }
    val optionen = SpielKartenWerkzeug.entries.mapNotNull { werkzeug ->
        val t = werkzeug.startBauteil ?: return@mapNotNull null
        if (e!=null) {
            if (t!=BauteilTyp.BAHNHOF && t!=BauteilTyp.HAFEN) return@mapNotNull null
            if (t==BauteilTyp.BAHNHOF && !k.bahnhofFreigegeben(id)) return@mapNotNull null
            if (k.bauten.any { it.ecke==e } || t==BauteilTyp.HAFEN && !welt.kueste(e)) return@mapNotNull null
        } else {
            if (f==null || t.art!=BauteilArt.WIRTSCHAFTSREGION || !k.betriebFreigegeben(t) ||
                k.bauten.any { it.feld==f } || !welt.geeignet(t,f) || t==BauteilTyp.GOLDMINE && k.goldErschoepft(f)) return@mapNotNull null
        }
        val bau = k.neubau(0,id,t,ecke=e,feld=f)
        Bauoption(werkzeug,neubau=KapitelNeubau(bau,Auftrag(BAU,ecke=e,feld=f,bau=t)))
    }
    val baustoffe = optionen.flatMapTo(linkedSetOf()) { requireNotNull(it.neubau).bau.baukosten().keys }
    return Bauauswahl(optionen, bauvorrat=planbarerVorrat(baustoffe))
}

internal fun Kapitelstand.treffer(s: SpielerId, ort: KartenOrt): Bau? = von(s).firstOrNull {
    when (ort) {
        is KartenOrt.Feld -> it.feld==ort.position
        is KartenOrt.Ecke -> it.ecke==ort.position
        is KartenOrt.Kante -> false
    }
}

internal fun Kapitelstand.fremdeReiche(ich: SpielerId, ort: KartenOrt, modell: Spielbrett3DModell): List<SpielerId> {
    val besitzer = when (ort) {
        is KartenOrt.Feld -> bauten.filter { it.feld==ort.position }.map { it.besitzer }
        is KartenOrt.Ecke -> bauten.filter { it.ecke==ort.position }.map { it.besitzer } +
            modell.eckObjekte.filter { it.position==ort.position && it.typ.form==SpielObjektForm.PANZER }
                .flatMap { it.typ.spieler }.map(::SpielerId)
        is KartenOrt.Kante -> modell.kantenObjekte.filter { it.position==ort.position }
            .flatMap { it.typ.spieler }.map(::SpielerId)
    }
    return besitzer.distinct().filter { it!=ich && it in reiche }
}

private enum class Truppenaktion { RING, BEWEGEN, KUTSCHEN }

internal fun Kapitelstand.hatKutschenring(b: Fahrtziel) = standard==ROHSTOFF && when (b) {
    is Bau -> b.ecke!=null && !b.modern
    is Truppe -> b.mittel==Fahrzeug.RITTER
}

internal fun Kapitelstand.handelsziele(ich: SpielerId): List<Fahrtziel> {
    val partner=handelspartner(ich)
    if (partner.isEmpty()) return emptyList()
    val orte=bauten.filter { it.besitzer in partner && it.ecke!=null && !it.zerstoert &&
        (standard==ROHSTOFF || it.modern) }
    return if (standard==ROHSTOFF) orte+handelsbruecken.values.map { it.ritter }.filter { it.besitzer in partner }
        else orte
}

// Bei einem freien Ritter wählt man zuerst den Empfänger der Zuleitung.
internal fun Kapitelstand.fahrtauftrag(wahl: Fahrtwahl, start: Fahrtziel, ziel: Fahrtziel): Auftrag =
    if (start is Truppe && start.id !in handelsbruecken) wahl.verbinden(ziel.id,start.id)
    else wahl.verbinden(start.id,ziel.id)

internal fun Kapitelstand.ringfahrzeuge(ort: Fahrtziel): List<Ringfahrzeug> {
    if (!hatKutschenring(ort)) return emptyList()
    fun fahrzeuge(mittel: Fahrzeug) = fahrzeugplaetze(ort.besitzer,mittel).mapIndexedNotNull { i,fahrt ->
        if (fahrt==null) Ringfahrzeug(mittel,i+1)
        else fahrt.gegenstelle(ort.id)?.let {
            val ziel = requireNotNull(fahrtziel(it))
            Ringfahrzeug(mittel,i+1,ziel,zuleitung=istZuleitung(fahrt))
        }
    }
    val kutschen = fahrzeuge(Fahrzeug.KUTSCHE)
    return if (ort is Bau && ort.hafen) kutschen+fahrzeuge(Fahrzeug.SEGELBOOT) else kutschen
}

internal fun SpielZustand.umzugsziele(ort: Bau): List<KartenEcke> =
    benachbarteEcken(requireNotNull(ort.ecke)).filter { ziel ->
        try {
            KapitelRegeln.schritt(this,auftrag(Auftrag(UMZUG,ort.id,ecke=ziel)))
            true
        } catch (_: Rohstoffmangel) {
            // Der Platz ist zulässig. Beim Antippen zeigt die Buchung die fehlende Nahrung an.
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

/** Die Unterleiste kann über Planänderungen und Spielerwechsel hinweg bestehen bleiben.
 * Ihr Klick muss auch ohne erneutes Öffnen des Zugplans den aktuellen Zustand verwenden. */
@Composable
internal fun rememberZugende(plan: KapitelZugplan?, warnen: ()->Unit, senden: (Auftrag)->Unit): ()->Unit {
    val beenden by rememberUpdatedState {
        if (plan!=null && (plan.ueberschuesse.isNotEmpty() || plan.engpaesse.isNotEmpty())) warnen()
        else senden(Auftrag(ENDE))
    }
    return remember { { beenden() } }
}

/** Die Kopfzeile zählt auch unverplante Waren, für die am Zugende noch Platz fehlt. */
internal fun KapitelZugplan.rohstoffKopfleiste(ich: SpielerId, zug: Long): PhasenRohstoffBestand {
    return PhasenRohstoffBestand(ich,zug,ZugPhase.Zug,anfang,anfang,bestandMitUeberschuessen)
}

@Composable
internal fun KapitelBrett(
    z: SpielZustand, ich: SpielerId, aktiv: Boolean, modell: Spielbrett3DModell,
    plan: KapitelZugplan?, fehler: String, fehlerLoeschen: ()->Unit, senden: (Auftrag)->Unit,
    verlassen: ()->Unit, allein: (() -> Unit)?, wechseln: List<String>, wechsel: (String)->Unit,
    netzZug: NetzwerkZug?, botMenue: (@Composable (schliessen: () -> Unit) -> Unit)?,
    seiten: Spielseiten, dialoge: @Composable (zeigen: (KartenOrt) -> Unit) -> Unit,
) {
    val kartenleiste = remember { Kartenleiste() }
    val k = requireNotNull(z.kapitel)
    val s = z.spieler.first { it.id==ich }
    val r = k.reiche[ich]
    var bereich by remember(ich,z.zugStatus?.zugId,z.ergebnis) {
        val hinweis=aktiv && (r?.hinweis==true && k.standard==GOLDSTANDARD || (r?.ueberhang ?: 0)>0)
        mutableStateOf(if (z.ergebnis!=null || hinweis) KapitelBereich.REICH else null)
    }
    var reichsseite by remember(ich,z.zugStatus?.zugId,z.ergebnis) { mutableStateOf(Reichsseite.UEBERSICHT) }
    val zug = z.zugStatus?.zugId ?: 0L
    val bau = remember(ich,zug,aktiv,k.bauten.size,k.truppen.size,
        k.fahrten.count { it.mittel==Fahrzeug.BAHN },k.offeneGleise.size) { Bauzustand() }
    var handelsseite by rememberSaveable(ich.wert,zug) { mutableStateOf(Handelsseite.INNEN) }
    val aussen = handelsseite==Handelsseite.AUSSEN
    var handelspartner by rememberSaveable(ich.wert,zug) { mutableStateOf<String?>(null) }
    var lagerware by remember(ich,zug) { mutableStateOf<Rohstoff?>(null) }
    var lagerort by remember(ich,zug) { mutableStateOf<Int?>(null) }
    val marktseiten = key(ich,zug) { rememberSaveableStateHolder() }
    val eingang = k.angebote.filter { it.angebot.partner==ich && k.standard.erlaubtWarenhandel(it.angebot) && (aktiv || z.darfTauschAntworten(ich,it)) }
    var warnen by remember(ich,zug,plan) { mutableStateOf(false) }
    var strecke by remember(ich,zug,aktiv,k.bauten,k.fahrten,k.offeneGleise) { mutableStateOf<StreckenEntwurf?>(null) }
    val beenden = rememberZugende(plan,{ warnen=true },senden)
    val grenzen = remember(k,ich,aktiv) { if (aktiv && r!=null) k.laufgrenzen(ich) else emptyList() }
    val rezepte = remember(grenzen,zug) { grenzen.rezepte(zug) }
    var fahrzeug by remember(bau) { mutableStateOf<Fahrtwahl?>(null) }
    var aktion by remember(bau,k.truppen) { mutableStateOf(Truppenaktion.RING) }
    var truppenwahl by remember(bau,k.truppen) { mutableStateOf(emptyList<Truppe>()) }
    val truppenorte = remember(k,z.karte) { k.truppenorte(requireNotNull(z.karte)) }
    var angriff by remember(z,ich) { mutableStateOf<Angriff?>(null) }
    var aufstellung by remember(bau,k.standard) { mutableStateOf<Bau?>(null) }
    var umzug by remember(bau,k.bauten,k.standard) { mutableStateOf<Bau?>(null) }
    val umzugsort = umzug
    val standort = aufstellung
    val figur = truppenwahl.singleOrNull()
    val ringtruppe = figur.takeIf { aktion==Truppenaktion.RING }
    val handelsritter = figur.takeIf { aktion==Truppenaktion.KUTSCHEN }
    val zuleitung = handelsritter!=null && handelsritter.id !in k.handelsbruecken
    val truppe = figur.takeIf { aktion==Truppenaktion.BEWEGEN }
    var abfangen by remember(bau,z) { mutableStateOf<Pair<KartenOrt,Truppe>?>(null) }
    val gruppengroesse = remember(truppe,k.truppen) { truppe?.let { k.rittergruppe(it).size } ?: 0 }
    var anzahl by remember(truppe,gruppengroesse) { mutableIntStateOf(gruppengroesse.coerceAtLeast(1)) }
    var marschziel by remember(bau,truppe) { mutableStateOf<KartenOrt?>(null) }
    val zielort = marschziel
    val vorschau = if (truppe!=null && zielort!=null) marschplan(z,truppe,zielort,anzahl) else null
    val auftrag = vorschau?.auftrag
    val marschwege = remember(r?.zugbuch,truppe,auftrag,ich,s.farbe) {
        val farbe = z.kapitelfarbe(ich)
        buildList {
            for (eintrag in r?.zugbuch.orEmpty()) {
                if (eintrag.vorgang==MARSCH && eintrag.ecke!=null && eintrag.via.isNotEmpty())
                    add(Marschweg(eintrag.via+requireNotNull(eintrag.ecke),farbe,
                        kriegsschiff = eintrag.fahrzeug == Fahrzeug.KRIEGSSCHIFF))
            }
            if (truppe!=null && auftrag!=null)
                add(Marschweg(listOf(auftrag.seestart ?: truppe.ecke)+auftrag.via+requireNotNull(auftrag.ecke),Gold,
                    kriegsschiff = truppe.mittel == Fahrzeug.KRIEGSSCHIFF))
        }
    }
    val aktuellerBefehl by rememberUpdatedState(senden)
    var typ by remember(bau,k.standard) { mutableStateOf(k.truppentypen.first()) }
    val marsch = remember(truppe,standort,umzugsort,typ,z,auftrag) {
        when {
            umzugsort!=null -> MarschAuswahl(requireNotNull(umzugsort.ecke),z.umzugsziele(umzugsort),umzug=true) { ziel ->
                aktuellerBefehl(Auftrag(UMZUG,umzugsort.id,ecke=ziel))
            }
            standort!=null -> {
                val start=requireNotNull(standort.ecke)
                MarschAuswahl(start,z.aufstellecken(start,typ)) { ziel ->
                    aktuellerBefehl(Auftrag(EINHEIT,standort.id,ecke=ziel,fahrzeug=typ))
                }
            }
            truppe!=null -> MarschAuswahl(truppe.ecke,listOfNotNull(auftrag?.ecke))
            else -> null
        }
    }
    var auswahlFehler by remember(bau) { mutableStateOf("") }
    val ortswahl = bau.ort
    val eigenerBau = ortswahl?.let { k.treffer(ich,it) }
    val markt = eigenerBau?.takeIf { aktiv && k.hatKutschenring(it) }
    val start = handelsritter ?: markt ?: eigenerBau?.takeIf { fahrzeug!=null }
    val handelsziele = remember(k,ich) { k.handelsziele(ich) }
    val fahrzeuge = remember(start,k.fahrten,r?.frei,k.bauten,k.truppen) { start?.let(k::ringfahrzeuge).orEmpty() }
    val ringbau = eigenerBau?.takeIf { start==null }
    fun abbrechen() {
        abfangen=null
        strecke=null
        truppenwahl=emptyList()
        marschziel=null
        aufstellung=null
        umzug=null
        fahrzeug=null
        aktion=Truppenaktion.RING
        auswahlFehler=""
        bau.auswahlBeenden()
    }
    val ebenen = kartenleiste.steuerung?.ebenen.takeIf { aktiv && bereich == null && start == null }
    val militaer = ebenen?.militaerisch == true
    val eigenePfade = remember(k.bauten,k.fahrten,k.offeneGleise,ich,aktiv) {
        if (!aktiv) emptyList() else k.schienenpfade().filter { k.bau(it.von).besitzer==ich }
    }
    fun pfade(ort: KartenOrt?) = if (ort is KartenOrt.Kante && (!militaer || ebenen.wirtschaftlich))
        eigenePfade.filter { ort.position in it.weg } else emptyList()
    val schienen = pfade(ortswahl)
    val fremde = remember(k,modell,ortswahl,ich,aktiv) {
        if (aktiv && ortswahl!=null) k.fremdeReiche(ich,ortswahl,modell) else emptyList()
    }
    val zeit = spielzugZeitfenster(z.spieler.indexOfFirst { it.id==z.aktiverSpieler }.coerceAtLeast(0),z.spieler.size)
    val auswahl = remember(z,ortswahl,aktiv,start,fremde,schienen,ebenen,truppenwahl) {
        when {
            !aktiv || ortswahl==null || truppenwahl.isNotEmpty() || schienen.isNotEmpty() || fremde.isNotEmpty() || start!=null || ringbau!=null -> null
            ortswahl is KartenOrt.Kante -> null
            else -> z.kapitelOrtsring(ortswahl, ebenen)
        }
    }
    fun zeige(neu: KapitelBereich?) {
        abbrechen()
        fehlerLoeschen()
        handelspartner=null
        lagerware=null
        lagerort=null
        bereich = neu
    }
    fun reichOeffnen(seite: Reichsseite) {
        reichsseite=seite
        zeige(KapitelBereich.REICH)
    }
    fun gebaeudeOeffnen(b: Bau) {
        val ort=b.kartenziel() ?: return
        zeige(null)
        bau.tippen(ort)
    }
    fun lagerOeffnen(b: Bau, ware: Rohstoff?=null) {
        if (b.zerstoert || b.platz==0 && b.alteinlage==0) {
            if (b.typ==BauteilTyp.GESCHAEFTSBANK && !b.zerstoert) zeige(KapitelBereich.FINANZEN)
            else gebaeudeOeffnen(b)
            return
        }
        zeige(KapitelBereich.VORRAETE)
        lagerort=b.id
        lagerware=ware
    }
    fun aufstellen(ort: Bau, einheit: Fahrzeug) {
        zeige(null)
        typ=einheit
        aufstellung=ort
    }
    fun bewegen(t: Truppe) {
        zeige(null)
        truppenwahl=listOf(t)
        aktion=Truppenaktion.BEWEGEN
    }
    fun waehle(ort: KartenOrt, nurRing: Boolean=false, zugriff: Boolean=true) {
        val figuren = truppenorte[ort].orEmpty()
        if (zugriff && aktiv && !nurRing && umzugsort==null && aufstellung==null && fahrzeug==null && strecke==null &&
            (truppe==null || truppe.mittel==Fahrzeug.RITTER) && bereich==null) {
            val pyro=figuren.firstOrNull { it.besitzer!=ich && it.mittel==Fahrzeug.PYROMANE }
            if (pyro!=null) {
                abfangen=ort to pyro
                return
            }
        }
        if (truppe!=null) {
            fehlerLoeschen()
            val ziel = k.bauten.firstOrNull { b -> when (ort) {
                is KartenOrt.Feld -> b.feld==ort.position
                is KartenOrt.Ecke -> b.ecke==ort.position
                is KartenOrt.Kante -> false
            } }
            val optionen = ziel?.let { z.angriffe(it,truppe) }.orEmpty()
            val aktion = optionen.firstOrNull { it.truppen.isNotEmpty() } ?: optionen.firstOrNull()
            if (aktion!=null && (aktion.truppen.isNotEmpty() || truppe.amBau(aktion.ziel))) {
                angriff=aktion
                return
            }
            val position = if (truppe.mittel==Fahrzeug.KRIEGSSCHIFF) ort else
                figuren.firstOrNull { it.mittel!=Fahrzeug.KRIEGSSCHIFF }?.let { KartenOrt.Ecke(it.ecke) } ?: ort
            marschziel=position.takeUnless { it==KartenOrt.Ecke(truppe.ecke) }
            return
        }
        if (marsch!=null) {
            val ziel = (ort as? KartenOrt.Ecke)?.position
            if (ziel!=null && ziel in marsch.ziele) marsch.aufstellen?.invoke(ziel)
            else if (ziel==marsch.start) { fehlerLoeschen(); abbrechen() }
            return
        }
        if (aktiv && fahrzeug==null && bereich==null) {
            val eigene = figuren.filter { it.besitzer==ich }
            if (eigene.isNotEmpty()) {
                val gruppiert = eigene.sortedByDescending { it.id in k.handelsbruecken }
                    .distinctBy { if (it.mittel==Fahrzeug.RITTER) it.ecke else it.id }
                val schliessen=bau.ort==ort && ringtruppe!=null
                zeige(null)
                if (!schliessen) {
                    bau.tippen(ort)
                    truppenwahl=gruppiert
                }
                return
            }
        }
        val b = k.treffer(ich,ort)
        val ortsring = b!=null || pfade(ort).isNotEmpty() ||
            aktiv && k.fremdeReiche(ich,ort,modell).isNotEmpty()
        if (nurRing) {
            if (bau.ort==ort || fahrzeug!=null || bereich!=null || strecke!=null) return
            if (!ortsring) {
                if (!aktiv) return
                if (ort is KartenOrt.Kante) return
                if (!militaer && ort is KartenOrt.Ecke && angrenzendeFelder(ort.position).none { it in z.karte!!.landNachPosition }) return
                if (z.kapitelOrtsring(ort, ebenen).optionen.isEmpty()) return
            }
        }
        fehlerLoeschen()
        val wahl = fahrzeug
        if (start!=null && wahl!=null) {
            val partnerziel=if (zuleitung) null else handelsziele.firstOrNull {
                when (it) {
                    is Bau -> ort is KartenOrt.Ecke && it.ecke==ort.position
                    is Truppe -> it in figuren
                }
            }
            val gebaeude=b ?: partnerziel as? Bau
            if (wahl.mittel==Fahrzeug.LKW && b?.feld==null) {
                auswahlFehler="Wähle einen eigenen Außenbetrieb."
                return
            }
            if (wahl.mittel==Fahrzeug.FRACHTER && (gebaeude?.hafen!=true || !gebaeude.modern || gebaeude.id==start.id)) {
                auswahlFehler=if (handelsziele.isEmpty()) "Wähle einen anderen eigenen modernen Hafen."
                    else "Wähle einen anderen modernen Hafen deines Reichs oder eines Handelspartners."
                return
            }
            val ritter=figuren.filter { it.besitzer==ich && it.mittel==Fahrzeug.RITTER }
            val ziel=if (wahl.mittel!=Fahrzeug.KUTSCHE) gebaeude else b ?:
                ritter.firstOrNull { (it.id in k.handelsbruecken)==zuleitung } ?: partnerziel ?: ritter.firstOrNull()
            if (zuleitung && (ziel==null || ziel.ecke==null || ziel is Truppe && ziel.id !in k.handelsbruecken)) {
                auswahlFehler="Wähle einen eigenen Marktplatz, Steg oder angeschlossenen Ritter."
                return
            }
            if (wahl.mittel==Fahrzeug.SEGELBOOT && (gebaeude?.hafen!=true || gebaeude.id==start.id)) {
                auswahlFehler=if (handelsziele.isEmpty()) "Wähle einen anderen eigenen Steg."
                    else "Wähle einen anderen Steg deines Reichs oder eines Handelspartners."
                return
            }
            if (ziel==null || ziel.id==start.id) {
                auswahlFehler=if (handelsziele.isEmpty()) "Wähle ein eigenes Gebäude oder einen anderen eigenen Ritter."
                    else "Wähle ein eigenes Ziel. Beim Handelspartner sind Standorte und angeschlossene Ritter möglich."
                return
            }
            val auftrag=k.fahrtauftrag(wahl,start,ziel)
            val probe=runCatching { KapitelRegeln.schritt(z,z.auftrag(auftrag)) }
            auswahlFehler=probe.exceptionOrNull()?.message?.takeUnless { it=="Failed requirement." }
                ?: if (probe.isFailure) "Diese Verbindung ist nicht möglich." else ""
            if (probe.isSuccess) {
                senden(auftrag)
                abbrechen()
            }
        } else if (bereich==null && ortsring) {
            val schliessen=bau.ort==ort
            abbrechen()
            if (!schliessen) bau.tippen(ort)
        } else if (aktiv && bereich==null) {
            if (truppenwahl.isNotEmpty()) abbrechen()
            auswahlFehler=""
            bau.tippen(ort,ringOffen=true)
        } else abbrechen()
    }
    BackHandler {
        when {
            handelsritter!=null -> {
                fehlerLoeschen()
                auswahlFehler=""
                if (fahrzeug!=null) fahrzeug=null else aktion=Truppenaktion.RING
            }
            truppenwahl.isNotEmpty() || aufstellung!=null || umzugsort!=null || strecke!=null || bau.ort!=null -> { fehlerLoeschen(); abbrechen() }
            bereich!=null -> zeige(null)
            seiten.zugplan -> seiten.offen=null
            else -> verlassen()
        }
    }
    BrettRahmen(
        name=s.name,runde=z.rundenzähler+1,phase=k.standard.titel,kapitel=k,
        ereignisse={ Ereignisbuch(z,ich) },
        leitzins=if (k.standard==FIAT) z.leitzins.zuProzentString() else "–",
        geld=if (k.standard==ROHSTOFF) null else s.geldkonto.anzeige(k),
        bestand={ s.rohstoffe.getOrDefault(it,0) },zugText=netzZug?.text ?: z.aktiverSpieler?.wert.orEmpty(),zugZeitText=zeit.text,
        beiBereich={ wahl -> zeige(when (wahl) {
            SpielmenueBereich.AKTIONEN -> if (bereich==KapitelBereich.REICH) null else KapitelBereich.REICH
            SpielmenueBereich.SALDO -> if (k.standard!=ROHSTOFF) KapitelBereich.FINANZEN else null
            else -> KapitelBereich.HANDEL
        }) },
        beiZugBeenden=beenden,beiSpielBeenden=verlassen,
        modifier=Modifier.fillMaxSize().safeDrawingPadding(),kopfRechts=botMenue,
        aktiverBereich=when (bereich) {
            KapitelBereich.HANDEL -> if (aussen) SpielmenueBereich.AUSSENHANDEL else SpielmenueBereich.MARKTPLATZ
            KapitelBereich.FINANZEN -> SpielmenueBereich.SALDO
            null -> null
            else -> SpielmenueBereich.AKTIONEN
        },
        beiVorraeten={ zeige(if(bereich==KapitelBereich.VORRAETE) null else KapitelBereich.VORRAETE) },
        phasenAktion=if (aktiv) "Zug beenden" else if (z.ergebnis!=null) "Spiel beendet" else netzZug?.text ?: "Am Zug · ${z.aktiverSpieler?.wert}",
        phasenAktionAktiv=aktiv && strecke==null && netzZug?.eigenerZug != false,beiBrett={ zeige(null) },
        rohstoffPlan=plan?.takeIf { it.hinweis==null }?.rohstoffKopfleiste(ich,zug),
        planTaste=if(plan==null) null else { offen,oeffnen ->
            SpielTaste("Zugplan",Zeichen.Pruefen,Modifier.testTag("kapitel-plan-taste").semantics { selected=offen },
                betont=offen,rahmen=Gold) {
                if (offen) seiten.offen=null else oeffnen()
            }
        },
        beiReich={
            if (bereich==KapitelBereich.REICH) zeige(null)
            else reichOeffnen(if (z.ergebnis!=null || r?.wahl!=null) Reichsseite.UEBERSICHT else Reichsseite.KARTE)
        },
        laufgrenzen=grenzen,kartenleiste=kartenleiste,
        beiAutomatik={ a ->
            val b = k.von(ich).find { it.feld!=null && it.feld==a.betrieb?.feld }
            if (b!=null) senden(Auftrag(if (a.art==Bereichsauftrag.Art.AUTOMATIK_AN) AUTO_AN else AUTO_AUS,b.id))
        },
        seiten=seiten,netzZug=netzZug,anderePlaetze=wechseln.filter { it!=ich.wert },uebergeben=wechsel,
    ) { rand ->
        val kamera = LocalPartieKamera.current ?: rememberBetrachtungsTransformationsStatus()
        KameraZumReich(kamera,z,if (netzZug?.wartetImZeitspiel == true) ich else z.aktiverSpieler)
        val zeigen = rememberPlankamera(kamera,requireNotNull(z.karte).hexagon,zug)
        val ereignisZeigen: (KartenOrt)->Unit = { ziel ->
            seiten.offen=null
            zeige(null)
            zeigen(ziel)
        }
        val ausblick = if (plan!=null && seiten.zugplan) remember(z,plan) { z.goldausblick(plan) } else null
        val fiat = if (plan!=null && seiten.zugplan) remember(z) { z.fiatausblick() } else null
        var goldOffen by rememberSaveable(ich.wert,zug,seiten.zugplan) { mutableStateOf(false) }
        if (goldOffen && ausblick!=null) Goldentwicklung(z,ausblick) { goldOffen=false }
        fun verwalten(b: Bau) {
            b.kartenziel()?.let(zeigen)
            gebaeudeOeffnen(b)
        }
        BrettMitZugplan(rand,seiten,ausblick=ausblick,goldOeffnen={ goldOffen=true },fiat=fiat,
            plan=if (plan==null) null else { {
            KapitelPlan(z,s,plan,fehler,senden,zeigen,ereignisZeigen) { lager ->
                lager.kartenziel()?.let(zeigen)
                lagerOeffnen(lager)
            }
        } }) { frei ->
            LaunchedEffect(militaer) {
                if (!militaer && start==null && truppenwahl.isEmpty() && bau.ort is KartenOrt.Kante && fremde.isEmpty() && schienen.isEmpty()) {
                    bau.auswahlBeenden()
                    fehlerLoeschen()
                }
            }
            val ebene = when {
                marsch!=null -> BauEbene(bau,null,aktiv,frei,marsch=marsch)
                ringtruppe!=null -> BauEbene(bau,null,aktiv,frei,ortsring={ anker,abstand ->
                    Truppenring(anker,abstand,ringtruppe,k.rittergruppe(ringtruppe).size,
                        bewegen={ bewegen(ringtruppe) },
                        kutschen=if (k.hatKutschenring(ringtruppe)) { { aktion=Truppenaktion.KUTSCHEN } } else null,
                        schliessen=::abbrechen)
                })
                start is Truppe -> BauEbene(bau,null,aktiv,frei,kutschen=if (fahrzeug!=null) null else
                    Kutschenring(start,fahrzeuge,
                        waehlen={ fehlerLoeschen(); auswahlFehler=""; fahrzeug=Fahrtwahl(it.mittel,it.nummer) },
                        details={ fehlerLoeschen(); aktion=Truppenaktion.RING },senden={ auftrag ->
                            if (auftrag.vorgang!=FUHRPARK) abbrechen()
                            senden(auftrag)
                        }))
                schienen.isNotEmpty() -> BauEbene(bau,null,aktiv,frei,ortsring={ anker,abstand ->
                    val tasten = schienen.mapIndexed { i,pfad ->
                        val text = if (schienen.size==1) "Abreißen" else "Abreißen · ${i+1} · ${pfad.titel(k)}"
                        Ringtaste(text,Zeichen.Abriss) { senden(Auftrag(ABRISS,pfad.von,schienenpfad=pfad)) }
                    }
                    Ortsring(anker,abstand,if (schienen.size==1) "Schienenpfad" else "Pfad wählen",tasten,
                        Zeichen.Zurueck,::abbrechen)
                })
                fremde.isNotEmpty() -> BauEbene(bau,null,aktiv,frei,ortsring={ anker,abstand ->
                    key(ortswahl) {
                        Diplomatiering(anker,abstand,z,ich,fremde,ortswahl,::abbrechen,{ partner ->
                            zeige(KapitelBereich.HANDEL)
                            handelsseite=Handelsseite.INNEN
                            handelspartner=partner.wert
                        },senden,angreifen={ angriff=it })
                    }
                })
                ringbau!=null -> BauEbene(bau,null,aktiv,frei,ortsring={ anker,abstand ->
                    Gebaeudering(anker,abstand,z,ringbau,aktiv,{ ware ->
                        if (!ringbau.zerstoert && ringbau.primitiveBank && k.muenzamt!=null) zeige(KapitelBereich.FINANZEN) else lagerOeffnen(ringbau,ware)
                    },senden={ auftrag ->
                        if (auftrag.vorgang==WAEHLEN) reichOeffnen(Reichsseite.UEBERSICHT)
                        senden(auftrag)
                    },aufstellen={ aufstellen(ringbau,it) },schienen={
                        abbrechen()
                        fehlerLoeschen()
                        strecke=StreckenEntwurf(z,ringbau)
                    },schliessen=::abbrechen,plan=plan,zug=zug,
                        verbinden={ fehlerLoeschen(); auswahlFehler=""; fahrzeug=Fahrtwahl(it) },
                        umziehen={
                            // Bei historischen Stegen sucht die Spielregel selbst die nächste freie Küstenecke.
                            if (ringbau.hafen) senden(Auftrag(UMZUG,ringbau.id))
                            else { zeige(null); umzug=ringbau }
                        })
                })
                auswahl!=null -> BauEbene(bau,BauortPruefung(auswahl,emptySet()),aktiv,frei,
                    beiNeubau={ senden(it.auftrag) },beiEinheit=senden,
                    beiRingSchliessen={ fehlerLoeschen(); abbrechen() })
                markt!=null -> BauEbene(bau,null,aktiv,frei,kutschen=if (fahrzeug!=null) null else
                    Kutschenring(markt,fahrzeuge,aufstellen={ aufstellen(markt,it) },einheiten=k.truppentypenAm(markt),
                        umziehen={ zeige(null); umzug=markt },lager={ lagerOeffnen(markt) },
                        waehlen={ fehlerLoeschen(); auswahlFehler=""; fahrzeug=Fahrtwahl(it.mittel,it.nummer) },
                        details={ lagerOeffnen(markt) },senden=senden))
                else -> null
            }
            Spielbrett3D(modell,spielernamen=z.spieler.associate { it.id.wert to it.name },modifier=Modifier.fillMaxSize(),
                // Verstärkung auf derselben Ecke ändert die Stärke, auch wenn das 3D-Modell gleich bleibt.
                militaer=remember(modell,k.kriege,k.truppen,k.bauten) { MilitaerLage.kapitel(z) },
                betrachtungsStatus=kamera,
                spielDarstellung=true,zeigeAnsichtsmodi=true,zentralbankModell=k.standard.zentralbankModell,
                himmel=HimmelsDarstellung.fuerUhrzeit(zeit.beginnStunde),bauwerkInfoFreiraum=frei,
                wirtschaftsAktionen=if (LocalVerarbeitung.current!=null) rezepte else emptyList(),
                beiWirtschaftsAktion={ a ->
                    if (a is SpielAktion.VerarbeitungAusfuehren) {
                        val b=k.von(ich).firstOrNull { it.feld==a.feld }
                        if (b!=null) senden(Auftrag(VERARBEITEN,b.id,geben=a.zutat))
                    }
                },
                wirtschaftsSpieler=ich,
                beiBauwerkBeruehrt={ ort ->
                    val eigen=k.treffer(ich,ort)!=null
                    val waehlbareTruppe=aktiv && truppenorte[ort].orEmpty().any { it.besitzer==ich || it.mittel==Fahrzeug.PYROMANE }
                    val getroffen=marsch!=null ||
                        bereich==null && (eigen || waehlbareTruppe || pfade(ort).isNotEmpty() ||
                        aktiv && k.fremdeReiche(ich,ort,modell).isNotEmpty())
                    if (getroffen) waehle(ort)
                    getroffen
                },
                bauEbene=ebene,beiPlanungsOrt=if (militaer || truppe!=null) { ort -> waehle(ort) } else null,
                marschwege=marschwege,
                strecke=strecke,
                beiStifttaste=if (bereich==null && strecke==null && fahrzeug==null) { ort -> waehle(ort,nurRing=true) } else null,
                onDreieckBeruehrt={ t ->
                    val f=t.position.zuKartenFeld()
                    val e=f.ecken()[t.naechsteEcke]
                    if (bereich==null) waehle(if(t.abstandZurNaechstenEcke<=.33f) KartenOrt.Ecke(e) else KartenOrt.Feld(f))
                })
            angriff?.let { wahl ->
                Angriffsdialog(z,wahl,{ angriff=null }) {
                    angriff=null
                    abbrechen()
                    senden(it)
                }
            }
            abfangen?.let { (ort,pyro) ->
                Pyromanenabwehr(z,pyro,truppe?.id,{ abfangen=null }, {
                    zeige(null)
                    waehle(ort,zugriff=false)
                }) { auftrag -> zeige(null); senden(auftrag) }
            }
            if (truppenwahl.size>1) {
                AlertDialog(onDismissRequest=::abbrechen,title={ Text("Truppe wählen") },text={
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (t in truppenwahl) TextButton({ truppenwahl=listOf(t) }) {
                            val n=k.rittergruppe(t).size
                            Spieltext(if (n>1) "$n Ritter · № ${t.id}" else t.titel())
                        }
                    }
                },confirmButton={ Nebentaste("Abbrechen",beiKlick=::abbrechen) })
            }
            if (eingang.isNotEmpty() && bereich==null && bau.ort==null && strecke==null && marsch==null) {
                Box(Modifier.fillMaxWidth().padding(frei),contentAlignment=Alignment.TopCenter) {
                    SpielTaste("Handelsangebote (${eingang.size})",Zeichen.Handel,Modifier.testTag("tausch-eingang"),betont=true) {
                        handelsseite=Handelsseite.ANGEBOTE
                        zeige(KapitelBereich.HANDEL)
                    }
                }
            }
            if (warnen && plan!=null && plan.ueberschuesse.isNotEmpty()) {
                AlertDialog(onDismissRequest={ warnen=false },title={ Text("Lagerplatz fehlt") },
                    text={
                        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Versorgungsueberschuss(plan,k) { lager ->
                                warnen=false
                                lagerOeffnen(lager)
                            }
                        }
                    },
                    confirmButton={ Button({
                        warnen=false
                        handelsseite=Handelsseite.INNEN
                        zeige(KapitelBereich.HANDEL)
                    }) { Text("Zum Handel") } },
                    dismissButton={ Nebentaste("Zurück") { warnen=false } })
            } else if (warnen && plan!=null) FixkostenWarnung(plan,k,z.rundenzähler+1,{ warnen=false }) {
                warnen=false
                senden(Auftrag(ENDE))
            }
            val aktuell = bereich
            if (aktuell==KapitelBereich.REICH) {
                Reichsansicht(z,s,plan,aktiv,reichsseite,fehler,fehlerLoeschen,senden,allein,
                    brett=modell,
                    schliessen={ zeige(null) },zeigen=ereignisZeigen,verwalten=::verwalten,
                    angreifen={ zeige(null); angriff=it },
                    aufstellen={ ort,typ -> ort.kartenziel()?.let(zeigen); aufstellen(ort,typ) },
                    bewegen={ t ->
                        truppenorte.entries.firstOrNull { t in it.value }?.key?.let(zeigen)
                        bewegen(t)
                    })
            } else if (aktuell==KapitelBereich.VORRAETE) {
                SpielVollbildDialog(aktuell.titel,{ zeige(null) },hauptseite=true,darstellung=Darstellung.TABELLE) {
                    KapitelVorraete(z,ich,plan,lagerort,lagerware,aktiv,fehler,fehlerLoeschen,senden) { b ->
                        b.kartenziel()?.let(zeigen)
                        zeige(null)
                    }
                }
            } else if (aktuell==KapitelBereich.HANDEL || aktuell==KapitelBereich.FINANZEN) {
                val handel=aktuell==KapitelBereich.HANDEL
                // Im flachen Querformat würden Spielkopf und Bestandszeile die Mengenfelder verdrängen.
                val vollbild=handel && LocalConfiguration.current.screenHeightDp<540
                SpielVollbildDialog(aktuell.titel,{ zeige(null) },hauptseite=true,
                    mitNavigation=!vollbild,mitBestand=!vollbild,
                    darstellung=if (handel) Darstellung.DOKUMENT else Darstellung.STANDARD,
                    reiter=if (aktuell!=KapitelBereich.HANDEL) null else { {
                        Handelsseiten(handelsseite,eingang.size,k.standard,z.rundenzähler+1) { fehlerLoeschen(); handelsseite=it }
                    } }) {
                    key(aktuell,ich,zug) {
                        if (aktuell==KapitelBereich.HANDEL) {
                            val partner=handelspartner?.takeIf { handelsseite==Handelsseite.INNEN }?.let(::SpielerId)
                            val geraet=if (netzZug!=null) wechseln else null
                            marktseiten.SaveableStateProvider("${ich.wert}:$zug:${k.standard}:$handelsseite:${partner?.wert.orEmpty()}") {
                                when (handelsseite) {
                                    Handelsseite.ARCHIV -> KapitelHandelsarchiv(z,ich)
                                    Handelsseite.ANGEBOTE -> KapitelAngebote(z,ich,aktiv,fehler,geraet,senden,
                                        sofortAntworten = netzZug?.wartetImZeitspiel != true || netzZug.zeithandel != null) {
                                        handelspartner=null
                                        handelsseite=Handelsseite.INNEN
                                    }
                                    else -> KapitelMarkt(z,ich,aktiv,fehler,fehlerLoeschen,aussen,geraet,partner,
                                        angeboteOeffnen={ handelsseite=Handelsseite.ANGEBOTE },senden=senden)
                                }
                            }
                        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            if(fehler.isNotBlank()) Spieltext(fehler,color=MaterialTheme.colorScheme.error)
                            KapitelFinanzen(z,ich,senden)
                        }
                    }
                }
            } else BoxWithConstraints(Modifier.fillMaxSize().padding(frei)) {
                val entwurf = strecke
                if (marsch!=null) {
                    Surface(Modifier.align(Alignment.BottomCenter).testTag("marschleiste"),color=Tannengruen,contentColor=Elfenbein) {
                        Row(Modifier.padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            val schritte = (auftrag?.via?.size ?: 0)+1
                            val hinweis = when {
                                umzugsort!=null && umzugsort.umzug==z.rundenzähler -> "In dieser Runde schon umgezogen."
                                umzugsort!=null && k.kriege.any { it.beteiligt(ich) } -> "Umzüge sind nur im Frieden möglich."
                                umzugsort!=null && marsch.ziele.isEmpty() -> "Keine geeignete Nachbarecke."
                                umzugsort?.hafen==true -> "Wähle eine markierte Küstenecke."
                                umzugsort!=null -> "Wähle eine markierte Nachbarecke."
                                marsch.aufstellen!=null && typ==Fahrzeug.KRIEGSSCHIFF ->
                                    if (marsch.ziele.isEmpty()) "Keine freie Seekante." else "Wähle das Plus am Ende einer Seekante."
                                marsch.aufstellen!=null && marsch.ziele.isEmpty() -> "Keine erreichbare Nachbarecke."
                                marsch.aufstellen!=null -> "Tippe auf das Plus an einer benachbarten Ecke."
                                zielort==null && truppe?.mittel==Fahrzeug.KRIEGSSCHIFF -> "Seekante antippen"
                                zielort==null -> "Zielecke oder Gebäude antippen"
                                vorschau==null -> "Route wird berechnet …"
                                vorschau.fehler.isNotBlank() -> vorschau.fehler
                                schritte==1 -> "1 Kante"
                                else -> "$schritte Kanten"
                            }
                            if (gruppengroesse>1) Row(verticalAlignment=Alignment.CenterVertically) {
                                IconButton({ anzahl-- },enabled=anzahl>1) { Text("−") }
                                Spieltext("$anzahl/$gruppengroesse Ritter")
                                IconButton({ anzahl++ },enabled=anzahl<gruppengroesse) { Text("+") }
                            }
                            Column(Modifier.weight(1f).padding(vertical=5.dp)) {
                                Spieltext(fehler.ifBlank { when {
                                    umzugsort!=null -> "Umziehen · $hinweis"
                                    gruppengroesse>1 -> hinweis
                                    gruppengroesse==1 -> "1 Ritter · $hinweis"
                                    else -> "${truppe?.titel() ?: typ.truppenname} · $hinweis"
                                } })
                                if (auftrag?.ritter?.any { it in k.handelsbruecken }==true)
                                    Spieltext("Beim Marsch entfallen Handelslinie und Ritterring.",color=Gold)
                                vorschau?.kampf?.let { Spieltext(it,color=Gold,style=MaterialTheme.typography.bodyMedium) }
                                if (vorschau!=null && vorschau.bewacht.isNotEmpty())
                                    Spieltext("Am Ziel geschützt · ${vorschau.bewacht.size} von 6 Gebäuden",
                                        Modifier.testTag("marsch-wache"),color=Gold,style=MaterialTheme.typography.bodyMedium)
                                if (vorschau!=null && vorschau.schaeden.isNotEmpty()) {
                                    val anzahl = vorschau.schaeden.size
                                    Text("Kein Belagerungsgewinn · " + if (anzahl==1) "1 Gebäude wird zerstört" else "$anzahl Gebäude werden zerstört",
                                        Modifier.testTag("marsch-warnung"),color=Gold,style=MaterialTheme.typography.titleSmall)
                                    Spieltext(vorschau.schaeden.joinToString { "${it.name} № ${it.id}" },
                                        Modifier.heightIn(max=96.dp).verticalScroll(rememberScrollState()),
                                        style=MaterialTheme.typography.bodyMedium)
                                } else if (truppe?.mittel==Fahrzeug.PANZER && zielort==null) {
                                    Spieltext("Abseits der Schienen zerstört der Panzer feindliche Feldgebäude ohne Ritterwache.",
                                        color=Gold,style=MaterialTheme.typography.bodyMedium)
                                }
                            }
                            if (truppe==null) PlanWaren(umzugsort?.umzugskosten ?: typ.truppenkosten,abzug=true)
                            else if (auftrag!=null) {
                                if (vorschau.bedarf==0) Text("Kostenfrei",color=Gold)
                                else PlanWaren(mapOf(truppe.marschkosten to vorschau.bedarf),abzug=true)
                                SpielTaste("Bestätigen",Zeichen.Ende,Modifier.testTag("marsch-bestaetigen"),
                                    betont=true,aktiv=vorschau.fehler.isEmpty()) { senden(auftrag) }
                            }
                            TextButton({ fehlerLoeschen(); abbrechen() },Modifier.testTag("marsch-abbrechen")) {
                                Text(if (truppe==null) "Schließen" else "Abbrechen",color=Gold)
                            }
                        }
                    }
                } else if (entwurf!=null) {
                    Streckenleiste(entwurf,fehler,Modifier.align(Alignment.BottomCenter),
                        abbrechen={ fehlerLoeschen(); abbrechen() },senden=senden)
                } else if (start!=null) {
                    Surface(Modifier.align(Alignment.BottomCenter),color=Tannengruen,contentColor=Elfenbein) {
                        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(horizontal=10.dp)) {
                            val wahl = fahrzeug
                            val problem = fehler.ifBlank { auswahlFehler }
                            Column(Modifier.weight(1f).padding(vertical=4.dp)) {
                                if (wahl!=null) Spieltext(wahl.titel,color=Gold,style=MaterialTheme.typography.titleSmall)
                                Spieltext(problem.ifBlank { when {
                                    wahl?.mittel==Fahrzeug.LKW -> "Tippe auf einen eigenen Außenbetrieb, um ihn per Lkw anzuschließen."
                                    wahl!=null && !zuleitung && handelsziele.isNotEmpty() -> when (wahl.mittel) {
                                        Fahrzeug.SEGELBOOT -> "Wähle einen eigenen Steg oder den eines Handelspartners mit durchgehendem Seeweg."
                                        Fahrzeug.FRACHTER -> "Wähle einen eigenen modernen Hafen oder den eines Handelspartners."
                                        else -> "Wähle ein eigenes Ziel. Beim Handelspartner sind Standorte und angeschlossene Ritter möglich."
                                    }
                                    wahl?.mittel==Fahrzeug.FRACHTER -> "Tippe auf einen zweiten modernen Hafen. Der Frachter ersetzt ein vorhandenes Segelboot."
                                    wahl?.mittel==Fahrzeug.SEGELBOOT -> "Wähle einen zweiten eigenen Steg mit durchgehendem Seeweg. Kein Entfernungslimit."
                                    wahl!=null && zuleitung -> "Tippe auf einen eigenen Marktplatz, Steg oder angeschlossenen Ritter."
                                    zuleitung && fahrzeuge.isEmpty() -> "Keine freie Kutsche. Tippe auf „Kutsche bauen“."
                                    zuleitung -> "Wähle eine freie Kutsche für die Verbindung zu Ritter № ${start.id}."
                                    wahl!=null && start is Truppe -> "Tippe auf einen zweiten eigenen Marktplatz, einen Ritter oder einen Außenbetrieb."
                                    wahl!=null -> "Tippe auf einen eigenen Ritter, Steg, Marktplatz oder Außenbetrieb."
                                    start is Truppe -> "Ritter № ${start.id} · Handelsbrücke · 1 Ring mit Faktor 1"
                                    else -> "${start.titel()} · Über + baust du Fahrzeuge und stellst Truppen auf."
                                } },style=MaterialTheme.typography.bodyMedium)
                            }
                            if (wahl!=null && problem.isNotBlank() && markt?.hafen==true) {
                                TextButton({ fehlerLoeschen(); auswahlFehler=""; fahrzeug=null }) { Text("Wechseln",color=Gold) }
                            }
                            TextButton({ fehlerLoeschen(); abbrechen() }) { Text("Schließen",color=Gold) }
                        }
                    }
                } else if (fehler.isNotBlank() || auswahl!=null) {
                    Surface(Modifier.align(Alignment.BottomCenter),color=Tannengruen,contentColor=Elfenbein) {
                        when {
                            fehler.isNotBlank() -> Spieltext(fehler, Modifier.padding(8.dp))
                            auswahl?.hinweis!=null -> Spieltext(auswahl.hinweis, Modifier.padding(8.dp))
                            auswahl!=null && auswahl.bauvorrat.isNotEmpty() -> Row(
                                Modifier.testTag("bauvorrat").padding(horizontal=12.dp, vertical=6.dp),
                                horizontalArrangement=Arrangement.spacedBy(10.dp), verticalAlignment=Alignment.CenterVertically,
                            ) {
                                Text("Verplanbar", style=MaterialTheme.typography.titleSmall)
                                PlanWaren(auswahl.bauvorrat)
                            }
                            else -> Text("Hier ist kein Bau möglich.", Modifier.padding(8.dp))
                        }
                    }
                }
            }
        }
        dialoge(ereignisZeigen)
    }
}

@Composable
private fun Streckenleiste(entwurf: StreckenEntwurf, fehler: String, modifier: Modifier,
                           abbrechen: () -> Unit, senden: (Auftrag) -> Unit) {
    val plan = entwurf.plan
    val ziel = entwurf.ecken.last()
    Surface(modifier.widthIn(max=530.dp).padding(6.dp).testTag("streckenplan"),
        color=Tannengruen,contentColor=Elfenbein,shape=MaterialTheme.shapes.medium,shadowElevation=6.dp) {
        Column(Modifier.padding(horizontal=12.dp,vertical=6.dp)) {
            Spieltext("Schienenpfad · ${entwurf.von.titel()}",style=MaterialTheme.typography.titleSmall,color=Gold)
            if (plan==null) Text("Wähle eine freie Landecke, einen eigenen Standort oder einen modernen Standort eines Handelspartners.")
            else {
                Spieltext("Ziel (${ziel.x}, ${ziel.y}) · ${plan.neu} neue Abschnitte · ${plan.neu} Bretter · ${plan.neu} Stahl",
                    style=MaterialTheme.typography.bodyMedium)
                Text("Ziehe einen Punkt, um die Strecke zu ändern.",style=MaterialTheme.typography.bodySmall)
            }
            val hinweis = entwurf.fehler.ifBlank { fehler }
            if (hinweis.isNotBlank()) Spieltext(hinweis,color=Gold,style=MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
                if (plan!=null) Button({ senden(plan.auftrag) },enabled=entwurf.fehler.isBlank(),
                    modifier=Modifier.testTag("strecke-bestaetigen"),
                    colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Tinte)) { Text("Bestätigen") }
                TextButton(abbrechen,Modifier.testTag("strecke-abbrechen")) { Text("Abbrechen",color=Elfenbein) }
                if (plan!=null && (plan.auftrag.via.isNotEmpty() || entwurf.fehler.isNotBlank()))
                    TextButton(entwurf::direkt) { Text("Direkt",color=Elfenbein) }
            }
        }
    }
}
