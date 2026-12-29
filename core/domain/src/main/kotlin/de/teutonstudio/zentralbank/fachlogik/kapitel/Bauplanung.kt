package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

/** Ein Ausgangsstand pro Zug, ohne Karte, Passwörter oder frühere Verläufe.
 * Auch Antworten anderer Spieler müssen beim Umplanen erhalten bleiben. */
@Serializable
data class Bauverlauf(
    val anfang: Kapitelstand,
    val konten: Map<SpielerId,Geld>,
    val bank: Geld,
    val ausland: Geld,
    val ausgeschieden: List<SpielerId>,
    val schritte: List<Bauschritt> = emptyList(),
)

@Serializable
data class Bauschritt(val nummer: Int, val ereignis: KapitelGebucht)

private fun Bauschritt.ruecknahme(index: Int): Auftrag? {
    val a = ereignis.buchung
    return when (a.vorgang) {
        MARSCH -> Auftrag(MARSCH_ENTFERNEN, index, ziel=a.id, ecke=a.ecke, via=a.via)
        KRIEG -> Auftrag(KRIEG_ENTFERNEN, index, partner=a.partner)
        else -> null
    }
}

fun SpielZustand.marschRuecknahmen() = ruecknahmen(MARSCH)
fun SpielZustand.kriegsRuecknahmen() = ruecknahmen(KRIEG)

/** Reihenfolge je Vorgang im Zugbuch. Ältere Spielstände können schon Einträge
 * vor dem ersten gespeicherten Ausgangsstand enthalten. */
private fun SpielZustand.ruecknahmen(vorgang: Vorgang): List<Auftrag?> {
    val verlauf = kapitel?.bauverlauf ?: return emptyList()
    val id = aktiverSpieler ?: return emptyList()
    val fest = verlauf.anfang.reiche[id]?.zugbuch.orEmpty().count { it.vorgang==vorgang }
    return buildList {
        repeat(fest) { add(null) }
        for ((index,schritt) in verlauf.schritte.withIndex()) {
            val e = schritt.ereignis
            if (e.spieler==id && e.zug==zugStatus?.zugId && e.buchung.vorgang==vorgang)
                add(schritt.ruecknahme(index))
        }
    }
}

private fun SpielZustand.buchePlanschritt(e: KapitelGebucht): SpielZustand {
    val b = Buchung(this,ringschutz=e.ringschutz,grubenvorrat=e.grubenvorrat,
        eigenversorgung=e.eigenversorgung,stammverbrauch=e.stammverbrauch,betreuungskosten=e.betreuungskosten,
        stammverbrauchGrossmarkt=e.stammverbrauchGrossmarkt,naturgefahren=e.naturgefahren,
        brandstifterErfasst=e.brandstifterErfasst,ritterschutz=e.ritterschutz,eckenbrand=e.eckenbrand,
        doppelterGoldaufschlag=e.doppelterGoldaufschlag,marschAufLinien=e.marschAufLinien,
        forstunfaelle=e.forstunfaelle,gekuerzteTauschkurse=e.gekuerzteTauschkurse,netzversorgung=e.netzversorgung,
        ereignisbuch=e.ereignisbuch,lagerpruefungAmEnde=e.lagerpruefungAmEnde,
        lagerImBau=e.lagerImBau,konfliktbuch=e.konfliktbuch,pyromanenabwehr=e.pyromanenabwehr,
        standortAbFolgerunde=e.standortAbFolgerunde,moderneStandorte=e.moderneStandorte,
        doppeltesRisiko=e.doppeltesRisiko,forstunfallAnHolzbauten=e.forstunfallAnHolzbauten,
        gemeinsameNaturgefahren=e.gemeinsameNaturgefahren,kreditpruefung=e.kreditpruefung,
        asteroideneinschlaege=e.asteroideneinschlaege,
        eigenerAngriffsbericht=e.eigenerAngriffsbericht,
        muenzstandard=e.muenzstandard,direkterBankbau=e.direkterBankbau,ereignisseJeStandort=e.ereignisseJeStandort)
    if (e.buchung.vorgang==HANDEL_ABLEHNEN) return b.handelsangebotAblehnen(e.spieler,e.buchung.id)
    return when {
        e.buchung.vorgang==ALLIANZANTWORT -> b.allianzantwort(e.spieler,e.buchung)
        e.spieler!=aktiverSpieler -> b.tauschantwort(e.spieler,e.buchung)
        else -> b.ausfuehren(e.buchung,e.planbarerBau,e.bauZurueckgenommen,e.aufNachbarecke,e.panzerschaeden)
    }
}

internal fun SpielZustand.mitPausen(id: SpielerId, pausen: Pausenliste): SpielZustand {
    val k = requireNotNull(kapitel)
    val reich = k.reiche.getValue(id)
    val neu=reich.copy(pausierteBauten=pausen.bauten,pausengruppen=pausen.gruppen)
    return copy(kapitel=k.copy(reiche=k.reiche+(id to neu)))
}

// Nummern anderer Aufträge (z.B. eines pausierten Neubaus) sind keine Verweise.
private val Auftrag.verbindetBauten get() = when (vorgang) {
    SCHIENEN, VERBINDEN, ANSCHLUSS, KUTSCHENFAHRT_BEENDEN, SEGELFAHRT_BEENDEN -> true
    else -> false
}

fun Auftrag.verweistAufBau(nummer: Int): Boolean = when (vorgang) {
    ABRISS, AUSBAU, UMZUG, RENOVIEREN, REPARIEREN, BESTAETIGEN, EINHEIT -> id==nummer
    else -> verbindetBauten && (id==nummer || ziel==nummer)
}

// Bei Aufstellungen bleibt id der Standort. Die bisherige Truppennummer im
// freien Zielfeld erlaubt es, eine pausierte Kutsche demselben Ritter zuzuordnen.
internal val Auftrag.pausierteNummer: Int? get() = when (vorgang) {
    BAU -> id
    EINHEIT -> ziel.takeIf { it>0 }
    else -> null
}

// Eine pausierte Verbindung darf auch nach der Neunummerierung auf denselben Bau zeigen.
private fun Auftrag.mitBauId(alt: Int, neu: Int): Auftrag {
    if (!verweistAufBau(alt)) return this
    return copy(id=if (id==alt) neu else id, ziel=if (verbindetBauten && ziel==alt) neu else ziel,
        schienenpfad=schienenpfad?.copy(von=neu))
}

private fun Kapitelstand.neubau(id: Int, besitzer: SpielerId): Bauschritt? =
    bauverlauf?.schritte?.firstOrNull {
        it.nummer == id && it.ereignis.spieler == besitzer && it.ereignis.buchung.vorgang == BAU
    }

fun SpielZustand.istBauruecknahme(abriss: Auftrag): Boolean {
    if (abriss.vorgang != ABRISS || abriss.schienenpfad != null) return false
    val spieler = aktiverSpieler ?: return false
    return spielabschnitt == Spielabschnitt.RUNDE_NULL || kapitel?.neubau(abriss.id,spieler) != null
}

internal fun SpielZustand.mitBauplanung(e: KapitelGebucht): SpielZustand {
    val k = requireNotNull(kapitel)
    val a = e.buchung
    if (a.vorgang.istPlanaenderung) {
        require(e.spieler==aktiverSpieler && spielabschnitt==Spielabschnitt.REGULAER)
        return planAendern(a)
    }
    if (spielabschnitt==Spielabschnitt.RUNDE_NULL) return buchePlanschritt(e)
    if (e.spieler==aktiverSpieler) {
        val pausen = k.reiche.getValue(e.spieler).pausenliste
        when (a.vorgang) {
            ALLE_REPARIEREN -> {
                require(k.standard!=Standard.ROHSTOFF) { "Sammelreparaturen sind ab dem Goldstandard möglich." }
                val ruinen=k.von(e.spieler).filter { it.zerstoert && it.feld!=null }
                require(ruinen.isNotEmpty()) { "Keine zerstörten Betriebe." }
                // Ein Befehl für das Netzwerk. Im Bauplan bleibt jede Reparatur einzeln änderbar.
                return ruinen.fold(this) { stand,bau ->
                    stand.mitBauplanung(e.copy(buchung=Auftrag(REPARIEREN,bau.id),planbarerBau=true))
                }
            }
            ABRISS -> if (e.bauZurueckgenommen) {
                require(a.schienenpfad == null && a.bestaetigt)
                val bau = requireNotNull(k.neubau(a.id,e.spieler))
                val ziel = k.bau(a.id)
                abrissSperre(ziel)?.let { throw IllegalArgumentException(it) }
                // Ein gestrichener Bau erhält später keine neue Nummer. Keine verwaisten
                // Verbindungen oder Ausbauten in der Pausenliste hinterlassen.
                val uebrig = pausen.ohne { _,plan -> plan.verweistAufBau(a.id) }
                return ohneBauschritt(e.spieler,bau,uebrig,pausieren=false)
            }
            MARSCH_ENTFERNEN, KRIEG_ENTFERNEN -> {
                val schritte = k.bauverlauf?.schritte.orEmpty()
                val schritt = schritte.getOrNull(a.id)
                require(schritt!=null && schritt.ereignis.spieler==e.spieler && schritt.ereignis.zug==e.zug &&
                    schritt.ruecknahme(a.id)==a) {
                    if (a.vorgang==KRIEG_ENTFERNEN) "Diese Kriegserklärung ist nicht mehr im Zugplan."
                    else "Dieser Marsch ist nicht mehr im Zugplan."
                }
                if (a.vorgang==MARSCH_ENTFERNEN) {
                    // Ein späterer Marsch könnte auch von der alten Ecke aus gültig sein,
                    // würde dann aber eine andere Strecke zurücklegen.
                    val truppen = schritt.ereignis.buchung.let { it.ritter.toSet() + it.id }
                    require(schritte.drop(a.id+1).none { spaeter ->
                        val b = spaeter.ereignis.buchung
                        b.vorgang==MARSCH && (b.id in truppen || b.ritter.any { it in truppen })
                    }) { "Entferne zuerst den späteren Marsch dieser Truppe." }
                }
                return ohneBauschritt(e.spieler,schritt,pausen,pausieren=false)
            }
            BAU_PAUSIEREN -> return pausiere(e.spieler,a.id,pausen)
            BAU_FORTSETZEN, BAU_STREICHEN -> {
                val plan = requireNotNull(pausen.bauten.getOrNull(a.id)) { "Der Bauplan ist nicht mehr pausiert." }
                require(plan.istBauplan)
                val rest = pausen.ohne { i,_ -> i==a.id }
                if (a.vorgang==BAU_STREICHEN) return mitPausen(e.spieler,rest)
                val nummer=plan.pausierteNummer
                val neu = mitPausen(e.spieler,if (nummer==null) rest else
                    rest.copy(bauten=rest.bauten.map { it.mitBauId(nummer,k.nummer) }))
                if (plan.vorgang==BESTAETIGEN) require(a.bestaetigt && k.reiche.getValue(e.spieler).wahl==plan.id) {
                    "Wähle zuerst wieder den geplanten Standort der Reichszentrale."
                }
                val auftrag = when (plan.vorgang) {
                    BAU -> plan.copy(id=0)
                    EINHEIT -> plan.copy(ziel=0)
                    else -> plan
                }
                return neu.mitBauplanung(e.copy(buchung=auftrag,planbarerBau=true))
            }
            ENDE, AUFGEBEN -> return copy(kapitel=k.copy(bauverlauf=null)).buchePlanschritt(e)
            else -> Unit
        }
    }
    val neu = buchePlanschritt(e)
    val verlauf = k.bauverlauf ?: if (e.planbarerBau) {
        Bauverlauf(k,spieler.associate { it.id to it.geldkonto },bankkonto,auslandskonto,ausscheidensReihenfolge)
    } else return neu
    val schritt = Bauschritt(k.nummer,e)
    return neu.copy(kapitel=requireNotNull(neu.kapitel).copy(bauverlauf=verlauf.copy(schritte=verlauf.schritte+schritt)))
}

/** Das Zugbuch zeigt bereits gebuchte Bauten. Nur die übrigen Schritte erneut buchen,
 * damit Kosten, Ertragsbindungen und Netzänderungen gemeinsam zurückgenommen werden.
 * Vergebene Nummern dürfen dabei nie auf andere Gebäude oder Angebote zeigen. */
private fun SpielZustand.pausiere(id: SpielerId, index: Int, pausen: Pausenliste): SpielZustand {
    val k = requireNotNull(kapitel)
    val verlauf = requireNotNull(k.bauverlauf) { "Dieser Bau ist bereits abgeschlossen." }
    val offset = verlauf.anfang.reiche.getValue(id).zugbuch.count { it.istBauplan }
    val bau = requireNotNull(verlauf.schritte.filter { it.ereignis.buchung.istBauplan }.getOrNull(index-offset)) {
        "Dieser Bauplan ist nicht mehr aktiv."
    }
    return ohneBauschritt(id,bau,pausen,pausieren=true)
}

private fun SpielZustand.ohneBauschritt(
    id: SpielerId, bau: Bauschritt, pausen: Pausenliste, pausieren: Boolean,
): SpielZustand {
    val k = requireNotNull(kapitel)
    val verlauf = requireNotNull(k.bauverlauf)
    val auftrag = bau.ereignis.buchung
    val rest = verlauf.schritte.filterNot { schritt ->
        val a = schritt.ereignis.buchung
        schritt===bau || auftrag.vorgang==BAU && a.id==bau.nummer &&
            a.vorgang in setOf(AUTO_AN,AUTO_AUS,VERARBEITEN,LAUF_ZURUECK,PAUSE)
    }
    var neu = plananfang(verlauf)
    try {
        for (schritt in rest) neu=neu.wiederhole(schritt)
    } catch (e: RuntimeException) {
        if (auftrag.vorgang==KRIEG)
            throw IllegalArgumentException("Eine spätere Aktion benötigt diese Kriegserklärung. Der Zugplan bleibt unverändert.",e)
        if (auftrag.vorgang==MARSCH)
            throw IllegalArgumentException("Eine spätere Aktion benötigt diesen Marsch. Der Zugplan bleibt unverändert.",e)
        throw IllegalArgumentException("Eine spätere Aktion benötigt diesen Bau. Pausiere zuerst abhängige Baupläne.",e)
    }
    val stand = requireNotNull(neu.kapitel).copy(nummer=k.nummer,bauverlauf=verlauf.copy(schritte=rest))
    val ergebnis = neu.copy(kapitel=stand)
    if (!pausieren) return ergebnis.mitPausen(id,pausen)
    return ergebnis.mitPausen(id,pausen.dazu(listOf(bau.pausenauftrag(neu))))
}

internal fun SpielZustand.plananfang(verlauf: Bauverlauf): SpielZustand {
    val anfang = verlauf.anfang
    return copy(kapitel=anfang,bankkonto=verlauf.bank,auslandskonto=verlauf.ausland,
        ausgeschiedeneSpieler=verlauf.ausgeschieden.toSet(),ausscheidensReihenfolge=verlauf.ausgeschieden,
        spieler=spieler.map { p ->
            val orte = anfang.von(p.id)
            val bestand = Rohstoff.entries.associateWith { w ->
                orte.sumOf { it.bestand(w) } + if (w==Rohstoff.GOLD) anfang.reiche[p.id]?.ueberhang ?: 0 else 0
            }.filterValues { it>0 }
            p.copy(geldkonto=verlauf.konten.getValue(p.id),rohstoffe=bestand,bauteile=orte.groupingBy { it.typ }.eachCount())
        })
}

internal fun SpielZustand.wiederhole(schritt: Bauschritt): SpielZustand =
    copy(kapitel=requireNotNull(kapitel).copy(nummer=schritt.nummer)).buchePlanschritt(schritt.ereignis)

internal fun Bauschritt.pausenauftrag(z: SpielZustand): Auftrag {
    val auftrag=ereignis.buchung
    return when (auftrag.vorgang) {
        BAU -> auftrag.copy(id=nummer)
        EINHEIT -> auftrag.copy(ziel=nummer)
        BESTAETIGEN -> auftrag.copy(id=requireNotNull(z.kapitel).reiche.getValue(ereignis.spieler).wahl ?: 0)
        else -> auftrag
    }
}
