package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.spielbrett.*

internal fun Geld.anzeige(k: Kapitelstand) = anzeige(k.standard)
internal fun Geld.anzeige(standard: Standard) = zuMarkString().replace("ℳ",if(standard==FIAT) "M" else "GM")
internal fun Map<Rohstoff,Int>.mengen() = filterValues { it>0 }.entries.joinToString(" · ") { "${it.value} ${it.key.titel()}" }
internal fun Fahrtziel.titel() = "$name № $id" + if (zerstoert) " · zerstört" else ""
internal fun Schienenpfad.titel(k: Kapitelstand): String {
    val start = k.bauten.find { it.id==von }?.titel() ?: "№ $von"
    val ende = k.bauten.find { it.ecke==ziel }?.titel() ?: "Ecke ${ziel.x}, ${ziel.y}"
    return "$start → $ende"
}


internal fun Rohstoffmangel.bauhinweis(gesamt: Int): String {
    val hinweis = "${ware.titel()} · $verfuegbar von $bedarf verplanbar."
    return if (gesamt > verfuegbar) "$hinweis Prüfe die Lagerverbindungen." else hinweis
}

@Composable
internal fun <T> Auswahl(titel: String, werte: List<T>, wert: T?, label: (T)->String, waehle: (T)->Unit) {
    var offen by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ offen=true },enabled=werte.isNotEmpty()) { Spieltext(titel + (wert?.let { " · ${label(it)}" } ?: "") + " ▾") }
        DropdownMenu(offen,{ offen=false }) {
            werte.forEach { v -> DropdownMenuItem({ Spieltext(label(v)) },{ waehle(v); offen=false }) }
        }
    }
}

@Composable
internal fun KapitelSpiel(z: SpielZustand, ich: SpielerId, senden: (SpielAktion)->Unit, verlassen: ()->Unit,
                          allein: (() -> Unit)? = null, wechseln: List<String> = emptyList(), wechsel: (String)->Unit = {},
                          rueckblick: de.teutonstudio.zentralbank.fachlogik.ablauf.Rundenrueckblick?=null,
                          netzZug: NetzwerkZug?=null, botMenue: (@Composable (schliessen: () -> Unit) -> Unit)?=null) {
    val wlan = netzZug != null
    val wartet = netzZug?.wartetImZeitspiel == true
    val k = requireNotNull(z.kapitel)
    val s = z.spieler.first { it.id==ich }
    val aufbau = z.spielabschnitt==Spielabschnitt.RUNDE_NULL
    val aktiv = ich==z.aktiverSpieler && s.steuerung==SpielerSteuerung.MENSCH && z.ergebnis==null
    val plan = remember(z,aktiv) { if (!aufbau && aktiv && ich in k.reiche) z.kapitelZugplan() else null }
    var fehler by remember(ich,z.zugStatus?.zugId) { mutableStateOf("") }
    val modell = remember(z.karte,z.zugStatus?.zugId,z.spieler.map { Triple(it.id,it.farbe,it.rohstoffe) },k.bauten,k.fahrten,k.offeneGleise,k.truppen,k.standard,k.kriege,k.erinnerungen,k.goldfelder) { z.kapitelbrett() }
    var abriss by remember(ich,z.zugStatus?.zugId,aktiv,k.bauten,k.reiche[ich]?.pausierteBauten,k.fahrten,k.offeneGleise) { mutableStateOf<Auftrag?>(null) }
    val handel = netzZug?.zeithandel?.takeIf { wartet }
    val ansicht = handel?.ansicht(z, ich) ?: z
    val antworten = handel?.antwortfunktion()
    val buchen: (Auftrag)->Unit = { a ->
        if (antworten != null && a.handelsbezug != null) {
            antworten(a)
        } else if (!aktiv && wlan && !wartet && k.angebote.any { g -> z.darfTauschAntworten(ich,g) &&
                a.handelsbezug==g.id }) {
            // Der Host kennt auch die verbindlich geplanten Erträge des Gegenübers.
            senden(SpielAktion.Kapitel(ich,requireNotNull(z.zugStatus).zugId,a))
        } else if(aktiv) {
            val befehl=z.auftrag(a)
            val probe=runCatching { KapitelRegeln.schritt(z,befehl) }
            val problem = probe.exceptionOrNull()
            fehler = if (problem is Rohstoffmangel) {
                problem.bauhinweis(s.rohstoffe.getOrDefault(problem.ware, 0))
            } else if (problem==null) "" else problem.message?.takeIf { it.isNotBlank() }
                ?: if (a.vorgang==ENDE) "Der Zug konnte nicht beendet werden." else "Der Auftrag konnte nicht ausgeführt werden."
            if(probe.isSuccess) senden(befehl)
        }
    }
    val ausfuehren: (Auftrag)->Unit = { a ->
        if (aktiv && z.abrissAuftrag(a)!=null) abriss=a else buchen(a)
    }
    abriss?.let { a ->
        val plan = z.abrissAuftrag(a)
        val bau = k.von(ich).find { it.id==plan?.id }
        if (bau!=null) AbrissDialog(z,bau,plan?.schienenpfad,{ abriss=null }) {
            abriss=null
            buchen(a.copy(bestaetigt=true))
        }
    }
    if (aufbau) {
        Startaufstellung(z,ich,aktiv,modell,fehler,ausfuehren,verlassen,wechseln,wechsel,botMenue,netzZug,rueckblick)
        return
    }
    val seiten = rememberSpielseiten(ich,z.zugStatus?.zugId)
    val nahrung = remember(plan) { plan?.nahrungsluecken().orEmpty() }
    // Beim lokalen Spielerwechsel bleiben die bestätigten Warnungen der anderen Reiche erhalten.
    var bestaetigt by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val prefix = "${ich.wert.length}:${ich.wert}:"
    val meldungen = nahrung.flatMap { it.warnstufen(prefix) }
    if (plan!=null && plan.hinweis==null) LaunchedEffect(meldungen,prefix) {
        bestaetigt=bestaetigt.filter { !it.startsWith(prefix) || it in meldungen }
    }
    KapitelBrett(ansicht,ich,aktiv,modell,plan,fehler,{ fehler="" },ausfuehren,verlassen,allein,wechseln,wechsel,netzZug,botMenue,seiten) { zeigen ->
        if (Rundenwechsel(rueckblick, aktiv && (netzZug==null || netzZug.eigenerZug),
                lokal=netzZug==null, zeigen=zeigen)) return@KapitelBrett
        // Die Reform kann die Partie unmittelbar beenden. Dann gibt es keinen Zug
        // mehr, in dem das Reich den Hinweis mit WEITER quittieren könnte.
        var dekretGelesen by rememberSaveable(ich.wert,k.standard) { mutableStateOf(false) }
        if (k.standard==FIAT && k.wechsel.lastOrNull()?.abRunde==z.rundenzähler &&
            (z.ergebnis!=null || ich in z.ausgeschiedeneSpieler) && k.reiche[ich]?.hinweis!=false && !dekretGelesen) {
            Kapitelwechsel(k,ich) { dekretGelesen=true }
            return@KapitelBrett
        }
        if (s.steuerung != SpielerSteuerung.MENSCH) return@KapitelBrett
        if (aktiv && z.ergebnis==null) {
            val reich=k.reiche.getValue(ich)
            if (reich.hinweis && k.standard!=ROHSTOFF) {
                if (dekretGelesen) LaunchedEffect(ich) { ausfuehren(Auftrag(WEITER)) }
                else Kapitelwechsel(k,ich) { ausfuehren(Auftrag(WEITER)) }
                return@KapitelBrett
            }
            val zug=z.zugStatus?.zugId
            var gelesen by rememberSaveable(ich.wert,zug) { mutableIntStateOf(0) }
            val bericht=remember(z,ich) {
                z.kriegsbericht(ich).filterNot {
                    k.standard!=ROHSTOFF && (it.ereignis as? Kriegsereignis.Gebaeude)?.vorgang==Gebaeudeangriff.BRAND
                }
            }
            // Ein zurückgenommener Marsch entfernt auch seine Meldungen. Der nächste
            // Angriff soll sofort erscheinen, ohne alle alten Berichte erneut zu öffnen.
            if (bericht.size<gelesen) SideEffect { gelesen=bericht.size }
            if (bericht.size>gelesen) {
                Kriegsbericht(z,ich,bericht.drop(gelesen),{ gelesen=bericht.size },ausfuehren,zeigen)
                return@KapitelBrett
            }
            var geleseneKrisen by rememberSaveable(ich.wert,zug) { mutableStateOf(emptyList<String>()) }
            if (k.standard==ROHSTOFF) {
                val krisen=remember(z,ich) { z.zugvorfaelle(ich).mitKennungen() }
                for ((id,v) in krisen) {
                    if (id in geleseneKrisen || v.art==Vorfallart.SABOTAGE || v.art.ausfall) continue
                    val bau=k.bauten.firstOrNull { b -> b.zerstoert && b.besitzer==ich && v.betriebe.any { it.id==b.id } }
                        ?: continue
                    val schliessen={ geleseneKrisen=geleseneKrisen+id }
                    key(id) {
                        if (v.art==Vorfallart.FORSTUNFALL) ForstunfallDialog(z,bau,schliessen,ausfuehren)
                        else {
                            val art=Naturgefahr.entries.first { it.vorfall==v.art }
                            NaturgefahrenDialog(z,Naturmeldung(art,v.betriebe),schliessen,ausfuehren)
                        }
                    }
                    return@KapitelBrett
                }
            }
            var gesehen by rememberSaveable(ich.wert,zug) { mutableStateOf(emptyList<String>()) }
            val offen=reich.goldmeldungen.filter { it.kennung() !in gesehen }
            val (erschoepft,gold)=offen.partition { it.art==Goldereignis.ERSCHOEPFT }
            val gruppe=gold.ifEmpty { erschoepft }
            if (gruppe.isNotEmpty()) {
                key(gruppe.first().kennung()) {
                    Goldnachrichten(z,gruppe,zeigen) { gesehen=gesehen+gruppe.map { it.kennung() } }
                }
                return@KapitelBrett
            }
            if (plan!=null && meldungen.any { it !in bestaetigt }) {
                Nahrungsdialog(z,plan,nahrung,{ bestaetigt=(bestaetigt+meldungen).distinct() }) {
                    seiten.offen=Zusatzseite.ZUGPLAN
                }
                return@KapitelBrett
            }
        }
        if (wartet) {
            if (handel != null) Handelsdialog(ansicht, ich, emptyList(), ausfuehren)
            return@KapitelBrett
        }
        if (wlan && z.ergebnis==null) Handelsdialog(z,ich,wechseln,ausfuehren)
        val angebot=k.vertraege.firstOrNull { it.an==ich }
        if (aktiv && angebot!=null && k.reiche[ich]?.aufrufe.isNullOrEmpty()) Vertragsdialog(z,angebot,ausfuehren)
        else AllianzDialog(z,ich) { antwort ->
            senden(SpielAktion.Kapitel(ich,requireNotNull(z.zugStatus).zugId,antwort))
        }
    }
}

@Composable
internal fun AbrissDialog(z: SpielZustand, bau: Bau, pfad: Schienenpfad?, schliessen: () -> Unit, bestaetigen: () -> Unit) {
    val k = requireNotNull(z.kapitel)
    val sperre = when {
        pfad==null -> z.abrissSperre(bau)
        pfad !in k.schienenpfade() -> "Dieser Schienenpfad besteht nicht mehr."
        else -> null
    }
    val ruecknahme = z.istBauruecknahme(Auftrag(ABRISS,bau.id,schienenpfad=pfad))
    val erstattung = if (ruecknahme) null else z.abrissErstattung(bau,pfad)
    AlertDialog(onDismissRequest=schliessen, title={
        Spieltext(when {
            ruecknahme -> "Bau zurücknehmen · ${bau.titel()}?"
            pfad==null -> "${bau.titel()} abreißen?"
            else -> "Gesamten Schienenpfad abreißen?"
        })
    }, text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if (sperre!=null) Spieltext(sperre)
            else if (z.spielabschnitt==Spielabschnitt.RUNDE_NULL) {
                Text("Das Gebäude kommt zurück in die Startauswahl.")
            } else if (ruecknahme) {
                Text("Der Bau entfällt im Zugplan. Die dafür eingesetzten Rohstoffe stehen wieder zur Verfügung.")
                if (k.reiche.getValue(bau.besitzer).pausierteBauten.any { it.verweistAufBau(bau.id) })
                    Text("Pausierte Baupläne für dieses Gebäude entfallen ebenfalls.")
            } else {
                Text("Der Abriss wird in deinen Bauplan aufgenommen.")
                if (pfad!=null) {
                    Spieltext(pfad.titel(k))
                    val alle = pfad.weg.toSet().size
                    val weg = k.entfallendeAbschnitte(pfad)
                    Text("Entfernte Abschnitte · $weg von $alle")
                    if (weg<alle) Spieltext("Gemeinsam genutzte Gleise bleiben liegen.")
                } else if (k.fahrten.any { it.von==bau.id || it.nach==bau.id } || k.offeneGleise.any { it.von==bau.id }) {
                    Text("Die zugehörigen Verbindungen entfallen.")
                }
                Spieltext(when {
                    erstattung!=null -> "Erstattung · ${erstattung.anzeige(k)}"
                    k.standard==ROHSTOFF -> "Im Rohstoffstandard gibt es keine Erstattung."
                    else -> "Es fehlen Marktpreise. Du erhältst keine Erstattung."
                })
            }
        }
    },confirmButton={
        if (sperre==null) Button(bestaetigen) { Text(if (ruecknahme) "Bau zurücknehmen" else "Abriss bestätigen") }
    },dismissButton={ Nebentaste(if (sperre==null) "Abbrechen" else "Schließen",beiKlick=schliessen) })
}

@Composable
internal fun AllianzDialog(z: SpielZustand, ich: SpielerId, senden: (Auftrag) -> Unit) {
    val k = requireNotNull(z.kapitel)
    val reich = k.reiche[ich] ?: return
    fun name(id: SpielerId) = z.spieler.first { it.id == id }.name
    var gelesen by rememberSaveable(ich.wert, reich.verdraengt) { mutableStateOf(false) }
    if (!gelesen && reich.verdraengt.isNotEmpty()) {
        val mitglieder = k.allianzGegen(ich)
        BrettBeiEreignisPausieren()
        AlertDialog(
            onDismissRequest = { gelesen = true },
            title = { Text("Die Internationale Gemeinschaft ist entsetzt über deinen Genozid") },
            text = {
                val folge = when {
                    z.ergebnis != null -> "Die Partie ist beendet."
                    mitglieder.isEmpty() -> "Die übrigen Spieler können sich gegen dich verbünden."
                    else -> "${mitglieder.joinToString { name(it) }} ${if (mitglieder.size==1) "kämpft" else "kämpfen"} gegen dich. Die Allianz hat keinen Anführer. Du musst jedes Mitglied einzeln besiegen. Frieden ist ausgeschlossen."
                }
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Spieltext("Deine Panzer haben ${reich.verdraengt.joinToString { name(it) }} verdrängt. $folge")
                    mitglieder.firstOrNull()?.let { Kriegsszene(z,Kriegsmeldung(ich,it,Kriegsanlass.ALLIANZ)) }
                }
            },
            confirmButton = { TextButton({ gelesen = true }) { Text("Verstanden") } },
        )
        return
    }
    val aufruf = reich.aufrufe.firstOrNull() ?: return
    if (z.ergebnis != null) return
    val gegner = name(aufruf.angreifer)
    val partner = k.allianzGegen(aufruf.angreifer).filter { k.feinde(ich,it) && !k.allianzkrieg(ich,it) }
    BrettBeiEreignisPausieren()
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Allianz gegen $gegner") },
        text = {
            val frieden = if (partner.isEmpty()) "" else
                " Mit deinem Beitritt endet der Krieg mit ${partner.joinToString { name(it) }}."
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Spieltext("$gegner hat ${name(aufruf.opfer)} mit Panzern verdrängt. Willst du dich am Krieg gegen $gegner beteiligen? Die Allianz hat keinen Anführer. Nach dem Beitritt sind Austritt und Frieden ausgeschlossen.$frieden")
                Kriegsszene(z,Kriegsmeldung(aufruf.angreifer,ich,Kriegsanlass.ALLIANZ,aufruf.opfer))
            }
        },
        confirmButton = { Button({ senden(aufruf.antwort(true)) }) { Text("Allianz beitreten") } },
        dismissButton = { Nebentaste("Ablehnen") { senden(aufruf.antwort(false)) } },
    )
}

@Composable
internal fun Reichsuebersicht(z: SpielZustand,s: Spieler,r: Reich,aktiv: Boolean,senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    val eigene=k.von(s.id)
    Text("${s.name} · ${k.standard.titel}",style=MaterialTheme.typography.titleLarge)
    if(r.ueberhang>0) Spieltext("${r.ueberhang} kg Gold warten auf Lagerplatz. Schaffe Platz oder öffne den Handel.", color=MaterialTheme.colorScheme.error)
    if(aktiv && k.standard==GOLDSTANDARD && k.hauptstadt(s.id)==null) {
        Text("Reichszentrale wählen",style=MaterialTheme.typography.titleMedium)
        Text(if (r.brauchtGross) "Wähle einen Großmarktplatz für den Hauptbahnhof." else "Wähle einen Marktplatz für den Hauptbahnhof.")
        for(b in eigene.filter { !it.modern && it.ecke!=null && !it.hafen && (!r.brauchtGross || it.gross) }) {
            FilterChip(b.id==r.wahl,{ senden(Auftrag(WAEHLEN,b.id)) },{ Spieltext("${b.titel()} · ${b.ecke?.x}, ${b.ecke?.y} · ${b.hauptbahnhofKosten.mengen()}") })
        }
        if(r.wahl!=null) {
            val vorschau=remember(z) { runCatching { KapitelRegeln.schritt(z,z.auftrag(Auftrag(BESTAETIGEN))).zustand } }
            vorschau.getOrNull()?.let { neu ->
                val danach=requireNotNull(neu.kapitel)
                val ort=requireNotNull(danach.hauptstadt(s.id))
                val bedarf=danach.standortkosten(s.id,marktpreise=neu.marktpreise,welt=neu.karte).getValue(ort.id).bedarf
                Spieltext("Nach der Renovierung · ${ort.lager.mengen().ifEmpty { "Lager leer" }} · Lagerplatz ${ort.platz}")
                Spieltext("Bedarf pro Runde · ${bedarf.mengen().ifEmpty { "Keine Kosten" }}")
            }
            vorschau.exceptionOrNull()?.let { Spieltext(it.message.orEmpty(),color=MaterialTheme.colorScheme.error) }
            Button({ senden(Auftrag(BESTAETIGEN)) },enabled=vorschau.isSuccess) { Text("Reichszentrale bestätigen") }
            TextButton({ senden(Auftrag(VERWERFEN)) }) { Text("Auswahl zurücknehmen") }
        }
    }
    if(z.alleinspiel) Text("Alleinspiel · Kapitel bleibt bestehen.")
    if (k.meldungen.isNotEmpty() || r.letzterSchaden!=null) {
        HorizontalDivider()
        Text("Letzte Meldungen",style=MaterialTheme.typography.titleMedium)
        r.letzterSchaden?.let { Spieltext("Runde ${it.runde+1} · ${it.meldung}") }
        k.meldungen.takeLast(3).forEach { Spieltext(it) }
    }
    HorizontalDivider()
    Text("Wirtschaft",style=MaterialTheme.typography.titleMedium)
    if(k.standard==ROHSTOFF) {
        val prozent=k.gold.mittel?.let { "%.4f %%".format(100*it.z.toDouble()/it.n.toDouble()) }
        val fehlt=z.fehlendeGoldkurse()
        Spieltext("Goldinflation · ${prozent ?: "${k.gold.proben.size} von 5 Förderrunden"}")
        Spieltext(if(fehlt.isEmpty()) "Zum Rundenende liegen alle zwölf Preise vor." else "Ohne Tauschweg zu Gold · ${fehlt.joinToString { it.titel() }}")
        Spieltext("Für den Goldstandard muss der Durchschnitt der letzten fünf Messwerte unter 1 % liegen. Die Prognose berücksichtigt die Restvorräte der Gruben.")
        Spieltext(if(eigene.any { it.gross }) "Du solltest 5 Ziegel und 5 Bretter als Rücklage bilden." else "Du solltest 6 Ziegel und 7 Bretter als Rücklage bilden.")
        if(eigene.none { it.hafen }) Spieltext("Du solltest dir einen Zugang zum Auslandshandel sichern. Baue rechtzeitig einen Steg.")
        Spieltext("Tippe für den Bauring auf ein freies Feld oder eine freie Ecke. Auf Feldern baust du Betriebe, an Ecken Standorte. Erschließe Gold und tausche jede Ware direkt oder indirekt gegen Gold.")
        Spieltext("Gold kannst du nur mit anderen Spielern tauschen. Wähle dafür „Handel → Inland“.")
    } else {
        if (k.muenzamt!=null) Text("Ungeprägtes Gold der Reiche · ${k.spielergold()} kg")
        else Text("Spielergold ${k.spielergold()} kg · Bankgold ${k.gold.bank} kg")
        if(k.standard==GOLDSTANDARD) {
            Text("Förderprognose ${k.prognose()} kg · ${eigene.count { !it.modern && !it.primitiveBank }} Gebäude zu renovieren")
            z.fiatausblick()?.let { FiatstandardKarte(it,kompakt=false) }
        }
        Spieltext("Offene Lkw-Anschlüsse · ${r.offen.size}")
    }
    HorizontalDivider()
    Text("Schutz und Risiken",style=MaterialTheme.typography.titleMedium)
    if (k.fairnessModus) Spieltext("Fairness-Modus aktiv. $fairnessRegel")
    Spieltext(standortRegel)
    if (k.standard==ROHSTOFF) {
        Spieltext("Jeder Stamm, jedes Brett und jeder Ziegel über der gemeinsamen Reserve von 18 erhöht das Grundrisiko für Waldbrand, Flutwelle, Erdbeben, Asteroideneinschlag oder Forstunfall um zwei Prozentpunkte bis auf 30 %. Der Zugplan zeigt das Risiko nach der Produktion.")
        Spieltext("Ein Ritter schützt alle sechs angrenzenden Felder deines Reichs vor Brandstiftung, Eroberung und Zerstörung. Das gilt auch für Außenbetriebe.")
    }
}
