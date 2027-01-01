package de.teutonstudio.zentralbank.fachlogik.ablauf

import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.ereignis.KartenAenderungsGrund
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

/** Lesemodell aus dem bestätigten Verlauf. Keine Aufträge, Lagerinhalte oder Unterschriften übertragen. */
@Serializable
data class Rundenrueckblick(
    val spieler: SpielerId, val zugId: Long, val runde: Int, val zuege: List<Zugbericht>, val name: String,
)

@Serializable
data class Zugbericht(
    val spieler: SpielerId, val name: String, val bot: Boolean, val farbe: SpielerFarbe?,
    val runde: Int, val aktionen: List<Rundenaktion>,
)

@Serializable
data class Rundenaktion(
    val art: Vorgang,
    val ort: KartenOrt? = null,
    val bau: BauteilTyp? = null,
    val modern: Boolean = true,
    val nummer: Int? = null,
    val von: KartenOrt? = null,
    val fahrzeug: Fahrzeug? = null,
    val menge: Int = 1,
    val geben: Rohstoff? = null,
    val nehmen: Rohstoff? = null,
    val gegenmenge: Int = 1,
    val betrag: Geld? = null,
    val partner: String? = null,
    val bestaetigt: Boolean = false,
    val zielnummer: Int? = null,
    val bohrinsel: Boolean = false,
)

private val SpielZustand.rundennummer get() =
    if (spielabschnitt==Spielabschnitt.RUNDE_NULL) 0 else if (kapitel!=null) rundenzähler+1 else rundenzähler

/** Die Zuggrenzen werden auch beim Laden und bei Undo neu aufgebaut. Nur die letzte Runde
 * wird gehalten. Große Spielstände werden referenziert, nicht kopiert oder erneut abgespielt. */
internal class Zugverlauf {
    private class Abschluss(val stand: SpielZustand, val beginn: Int, val ende: Int)
    private val letzte = ArrayDeque<Abschluss>()
    private var beginn=0
    private var ende=0
    private var ausgabe: Rundenrueckblick?=null

    fun kopie() = Zugverlauf().also {
        it.letzte.addAll(letzte)
        it.beginn = beginn
        it.ende = ende
    }

    fun erfasse(vorher: SpielZustand, nachher: SpielZustand) {
        ende++
        if (vorher.zugStatus?.zugId==nachher.zugStatus?.zugId && vorher.aktiverSpieler==nachher.aktiverSpieler) return
        ausgabe=null
        if (vorher.ergebnis==null && vorher.aktiverSpieler!=null) {
            letzte.addLast(Abschluss(vorher,beginn,ende))
            while (letzte.size>vorher.spieler.size) letzte.removeFirst()
        } else letzte.clear()
        beginn=ende
    }

    fun fuer(z: SpielZustand, ich: SpielerId, historie: List<SpielEreignis>): Rundenrueckblick? {
        val zug=z.zugStatus ?: return null
        if (z.ergebnis!=null || ich!=z.aktiverSpieler || letzte.isEmpty() ||
            z.spieler.none { it.id==ich && it.steuerung==SpielerSteuerung.MENSCH }) return null
        ausgabe?.let { return it }
        val ab=letzte.indexOfLast { it.stand.aktiverSpieler==ich }.coerceAtLeast(0)
        val zuege=letzte.drop(ab).mapNotNull { grenze ->
            val stand=grenze.stand
            val s=stand.spieler.find { it.id==stand.aktiverSpieler } ?: return@mapNotNull null
            val ereignisse=historie.subList(grenze.beginn,grenze.ende)
            val aktionen=if (stand.kapitel!=null) stand.kapitelaktionen(s.id,ich,ereignisse.last())
                else buildList { for (e in ereignisse) eintragen(e,s.id,ich) }
            val farbe=s.farbe ?: SpielerFarbe.entries[stand.spieler.indexOf(s).mod(SpielerFarbe.entries.size)]
            Zugbericht(s.id,s.name,s.steuerung==SpielerSteuerung.BOT,farbe,stand.rundennummer,aktionen)
        }
        return Rundenrueckblick(ich,zug.zugId,z.rundennummer,zuege,z.spieler.first { it.id==ich }.name).also { ausgabe=it }
    }
}

private fun Fahrtziel.ort() = ecke?.let { KartenOrt.Ecke(it) } ?: feld?.let { KartenOrt.Feld(it) }

private fun SpielZustand.kapitelaktionen(id: SpielerId, ich: SpielerId, ende: SpielEreignis): List<Rundenaktion> {
    val k=requireNotNull(kapitel)
    if (spielabschnitt==Spielabschnitt.RUNDE_NULL) return k.von(id).map {
        Rundenaktion(BAU,it.ort(),it.typ,it.modern,it.id)
    }
    if (id !in k.reiche) return emptyList()
    val vorher=k.bauverlauf?.anfang
    fun ort(n: Int)=(k.fahrtziel(n) ?: vorher?.fahrtziel(n))?.ort()
    // Die wirksamen Planposten enthalten die abgerechneten Mengen und Wege. Entfernte
    // und pausierte Pläne kommen im Gegensatz zum rohen Befehlsverlauf nicht mehr vor.
    val posten=planposten(id)
    return buildList {
        for (p in posten) {
            val a=p.auftrag
            val art=a.vorgang
            if (ich!=id) {
                if (art==BRAND_LEGEN || a.fahrzeug==Fahrzeug.PYROMANE || art==HANDEL_ABLEHNEN ||
                    art==ALLIANZANTWORT || art.betriebseinstellung) continue
                if (a.partner!=ich && art in setOf(ANGEBOT,ANNEHMEN,DIREKTTAUSCH,STORNO,KREDIT,TILGEN,
                    ANLEIHE,SCHENKEN,FRIEDENSANGEBOT,SCHUTZBUENDNIS,HANDELSBUENDNIS,KRIEGSBEITRITT,VERTRAGSANTWORT)) {
                    if (art==ANNEHMEN || art==DIREKTTAUSCH) add(Rundenaktion(DIREKTTAUSCH))
                    continue
                }
            }
            val schritt=p.schritt?.let { k.bauverlauf?.schritte?.getOrNull(it) }
            val nr=when (art) {
                BAU -> schritt?.nummer
                BESTAETIGEN -> k.hauptstadt(id)?.id
                EROBERN,PLUENDERN,BELAGERN,ZERSTOEREN,BRAND_LEGEN -> a.ziel
                AUSBAU,UMZUG,RENOVIEREN,REPARIEREN,ABRISS,PAUSE,VERARBEITEN,AUTO_AN,AUTO_AUS,LAUF_ZURUECK -> a.id
                else -> null
            }
            val platz=a.feld?.let { KartenOrt.Feld(it) } ?: a.ecke?.let { KartenOrt.Ecke(it) }
            val b=nr?.let { n -> (k.fahrtziel(n) ?: vorher?.fahrtziel(n)) as? Bau }
                ?: if (art==BAU && platz!=null) k.bauten.find { it.ort()==platz } else null
            val verbindung=art in setOf(VERBINDEN,ANSCHLUSS,UMLAGERN,SCHIENEN,KUTSCHENFAHRT_BEENDEN,SEGELFAHRT_BEENDEN)
            val ziel=when {
                art==MARSCH || art==EINHEIT || art==UMZUG || art==BAU -> platz ?: b?.ort()
                verbindung -> platz ?: ort(a.ziel)
                else -> b?.ort()
            }
            val start=when {
                verbindung -> ort(a.id)
                art==MARSCH -> a.via.firstOrNull()?.let { KartenOrt.Ecke(it) }
                art==UMZUG -> vorher?.fahrtziel(a.id)?.ort()
                else -> null
            }
            add(Rundenaktion(art,ziel,if (art==BAU) a.bau ?: b?.typ else b?.typ,
                b?.let { it.modern && !it.primitiveBank } ?: (k.standard!=Standard.ROHSTOFF),b?.id,
                start,a.fahrzeug,if (art==MARSCH) a.ritter.size.coerceAtLeast(1) else a.menge,
                a.geben.takeUnless { art==MARSCH },a.nehmen,a.gegenmenge,a.betrag.takeUnless { it.istNull() },
                a.partner?.let { partner -> spieler.find { it.id==partner }?.name },a.bestaetigt,
                zielnummer=a.ziel.takeIf { verbindung && it>0 && ziel!=null && art!=SCHIENEN }))
        }
        if ((ende as? KapitelGebucht)?.buchung?.vorgang==AUFGEBEN) add(Rundenaktion(AUFGEBEN))
    }
}

/** Klassische Partien speichern je nach Regelversion einzelne Ereignisse oder einen Zugplan. */
private fun MutableList<Rundenaktion>.eintragen(e: SpielEreignis, id: SpielerId, ich: SpielerId) {
    fun eckbau(art: Vorgang, ecke: KartenEcke, typ: EckGebaeudeTyp) =
        add(Rundenaktion(art,KartenOrt.Ecke(ecke),BauteilTyp.valueOf(typ.name)))
    when (e) {
        is ZugplanGebucht -> e.posten.forEach { eintragen(it.ereignis,id,ich) }
        is HauptbahnhofPlatziert -> eckbau(BAU,e.ecke,EckGebaeudeTyp.HAUPTBAHNHOF)
        is EckGebaeudeGebaut -> eckbau(BAU,e.ecke,e.typ)
        is EckGebaeudeAufgewertet -> eckbau(AUSBAU,e.ecke,e.zu)
        is SchieneGebaut -> add(Rundenaktion(SCHIENEN,KartenOrt.Kante(e.kante)))
        is NeutraleAnlageErrichtet -> add(Rundenaktion(BAU,KartenOrt.Feld(e.feld),
            (e.anlage as? FeldAnlage.Wirtschaftsregion)?.bauteil,nehmen=(e.anlage as? FeldAnlage.Abbaueinheit)?.rohstoff))
        is SpielEreignis.Expansion -> add(Rundenaktion(BAU,bau=e.bauteil))
        is KartenBelegungEntfernt -> if(e.grund==KartenAenderungsGrund.SPIELERAKTION) add(Rundenaktion(ABRISS,e.ort))
        is VerwaltungsruineRepariert -> add(Rundenaktion(REPARIEREN,KartenOrt.Ecke(e.ecke)))
        is VerwaltungsruineAbgerissen -> add(Rundenaktion(ABRISS,KartenOrt.Ecke(e.ecke)))
        is VerarbeitungAusgefuehrt -> add(Rundenaktion(VERARBEITEN,KartenOrt.Feld(e.feld),menge=e.laeufe))
        is FrachtschiffGebaut -> add(Rundenaktion(FUHRPARK,KartenOrt.Ecke(e.hafen),fahrzeug=Fahrzeug.FRACHTER))
        is SeewegEingerichtet -> add(Rundenaktion(VERBINDEN,KartenOrt.Ecke(e.hafenB),von=KartenOrt.Ecke(e.hafenA),fahrzeug=Fahrzeug.FRACHTER))
        is SeewegRouteGeaendert -> add(Rundenaktion(VERBINDEN,KartenOrt.Ecke(e.hafenB),von=KartenOrt.Ecke(e.hafenA),fahrzeug=Fahrzeug.FRACHTER))
        is SeewegEntfernt -> add(Rundenaktion(SEGELFAHRT_BEENDEN))
        is OffshoreAusgefuehrt -> {
            val feld=KartenOrt.Feld(e.aktion.feld)
            add(when(val a=e.aktion) {
                is SpielAktion.Offshore.BohrinselBauen -> Rundenaktion(BAU,feld,bohrinsel=true)
                is SpielAktion.Offshore.BohrinselUeberfallen -> Rundenaktion(PLUENDERN,feld,bohrinsel=true)
                is SpielAktion.Offshore.OelauftragSetzen -> Rundenaktion(VERBINDEN,KartenOrt.Ecke(a.hafen),von=feld,fahrzeug=Fahrzeug.FRACHTER)
                is SpielAktion.Offshore.OelauftragEntfernen -> Rundenaktion(SEGELFAHRT_BEENDEN,feld)
            })
        }
        is LagerAktionAusgefuehrt -> when (val a=e.aktion) {
            is SpielAktion.LagerAktion.Verlagern -> a.mengen.forEach { (w,n) ->
                if (n>0) add(Rundenaktion(UMLAGERN,a.nach,von=a.von,geben=w,menge=n))
            }
            is SpielAktion.LagerAktion.Pluendern -> a.mengen.forEach { (w,n) ->
                if (n>0) add(Rundenaktion(PLUENDERN,a.lager,nehmen=w,gegenmenge=n))
            }
            is SpielAktion.LagerAktion.UeberschussBehandeln -> {
                val ort=a.standort?.let { KartenOrt.Ecke(it) }
                a.exportieren.forEach { (w,n) -> if (n>0) add(Rundenaktion(EXPORT,ort,geben=w,menge=n)) }
                a.entsorgen.forEach { (w,n) -> if (n>0) add(Rundenaktion(FREIGEBEN,ort,geben=w,menge=n)) }
            }
        }
        is AuslandsHandel -> add(if (e.art==AussenhandelsArt.IMPORT)
            Rundenaktion(IMPORT,nehmen=e.rohstoff,gegenmenge=e.menge,betrag=e.preis)
            else Rundenaktion(EXPORT,geben=e.rohstoff,menge=e.menge,betrag=e.preis))
        is RohstoffHandel -> add(when(ich) {
            e.kaeufer,e.verkaeufer -> if (id==e.kaeufer) Rundenaktion(DIREKTTAUSCH,nehmen=e.rohstoff,gegenmenge=e.menge,betrag=e.preis)
                else Rundenaktion(DIREKTTAUSCH,geben=e.rohstoff,menge=e.menge,betrag=e.preis)
            else -> Rundenaktion(DIREKTTAUSCH)
        })
        is HandelsangebotErstellt -> if (id==ich) add(Rundenaktion(ANGEBOT))
        is HandelsangebotAngenommen -> add(Rundenaktion(ANNEHMEN))
        is HandelsangebotAbgelehnt -> if (id==ich) add(Rundenaktion(HANDEL_ABLEHNEN))
        is HandelsangebotZurueckgezogen -> if (id==ich) add(Rundenaktion(STORNO))
        is AnleihenangebotErstellt,is AnleiheEmittiert,is AnleiheGekauft,is AnleiheVerkauft,
        is AnleihenangebotAngenommen,is AnleiheAufgestockt -> if (id==ich) add(Rundenaktion(ANLEIHE))
        is AnleiheFreiwilligZurueckgekauft -> if (id==ich) add(Rundenaktion(TILGEN))
        is KriegsEinheitGebaut -> add(Rundenaktion(EINHEIT,KartenOrt.Kante(e.kante),fahrzeug=Fahrzeug.valueOf(e.typ.name)))
        is KriegsEinheitEingesetzt -> add(Rundenaktion(EINHEIT,e.ort,fahrzeug=Fahrzeug.valueOf(e.typ.name)))
        is KriegsEinheitBewegt -> add(Rundenaktion(MARSCH,e.weg.lastOrNull()?.let { KartenOrt.Kante(it) }))
        is KriegsEinheitenBewegt -> add(Rundenaktion(MARSCH,e.weg.lastOrNull()?.let { KartenOrt.Kante(it) },menge=e.ids.size))
        is KriegErklaert -> add(Rundenaktion(KRIEG))
        is KriegsAllianzBeigetreten -> add(Rundenaktion(KRIEGSBEITRITT))
        is AllianzVerlassen -> add(Rundenaktion(BUENDNIS_ENDE))
        is WaffenstillstandAngeboten,is FriedensvertragVorgeschlagen -> add(Rundenaktion(FRIEDENSANGEBOT))
        is WaffenstillstandGeschlossen,is FriedensvertragAbgeschlossen -> add(Rundenaktion(FRIEDEN))
        is KriegKapituliert -> add(Rundenaktion(AUFGEBEN))
        else -> Unit // automatische Abrechnung, Vorschau und Phasenwechsel
    }
}
