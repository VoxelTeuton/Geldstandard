package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import de.teutonstudio.zentralbank.netzwerk.ZeitHandel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

/** Auf dem Wartebrett bleiben Karte und Zugplan beim letzten bestätigten Stand.
 * Nur die persönlichen Handelsnachrichten werden live aktualisiert. */
@Composable
internal fun ZeitHandel.ansicht(z: SpielZustand, ich: SpielerId): SpielZustand {
    val stand by sicht.collectAsState()
    return remember(z, stand, ich) {
        val k = requireNotNull(z.kapitel)
        val uebrige = k.angebote.filterNot { z.darfTauschAntworten(ich, it) }
        z.copy(kapitel = k.copy(angebote = uebrige + stand.angebote, handelsantworten = stand.antworten))
    }
}

@Composable
internal fun ZeitHandel.antwortfunktion(): (Auftrag) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sendet by remember(this) { mutableStateOf(false) }
    if (sendet) {
        BrettBeiEreignisPausieren()
        AlertDialog(onDismissRequest = {}, title = { Text("Handelsantwort wird bestätigt …") },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) }, confirmButton = {})
    }
    return { a ->
        if (!sendet) {
            sendet = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { antworten(a) }
                sendet = false
                if (!ok) {
                    Toast.makeText(context, "Antwort nicht bestätigt. Bitte unter Handelsangebote prüfen.", Toast.LENGTH_LONG).show()
                } else if (a.vorgang == ANGEBOT) {
                    Toast.makeText(context, "Gegenangebot übermittelt.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

/** Ein signiertes Angebot öffnet sich auch auf dem gerade wartenden Gerät. */
@Composable
internal fun Handelsdialog(z: SpielZustand, ich: SpielerId, geraet: List<String>, senden: (Auftrag)->Unit) {
    val k = requireNotNull(z.kapitel)
    val zug = z.zugStatus?.zugId
    var gesehen by rememberSaveable(ich.wert,zug) { mutableStateOf(emptyList<Int>()) }
    var quittiert by rememberSaveable(ich.wert,zug) { mutableStateOf(emptyList<Int>()) }
    val antwort = k.handelsantworten.firstOrNull { it.angebot !in quittiert && (it.von==ich || it.an==ich) }
    if (antwort!=null) {
        val partner = if (antwort.von==ich) antwort.an else antwort.von
        val name = z.spieler.first { it.id==partner }.name
        val ok = { quittiert=quittiert+antwort.angebot }
        BrettBeiEreignisPausieren()
        AlertDialog(onDismissRequest=ok,title={ Text("Handel mit $name") },
            text={ Text(if (antwort.angenommen) "Unterschrieben und abgerechnet." else "Handel abgelehnt.") },
            confirmButton={ TextButton(ok) { Text("OK") } })
        return
    }
    val g = k.angebote.firstOrNull { it.id !in gesehen && it.angebot.partner==ich && k.standard.erlaubtWarenhandel(it.angebot) &&
        it.angebot.unterschrift.isNotEmpty() && (z.aktiverSpieler==ich || z.darfTauschAntworten(ich,it)) } ?: return
    val name = z.spieler.first { it.id==g.von }.name
    val start = Tauschgespraech(g.gegenangebot(),bezug=g,annahme=true)
    var vertrag by remember(g.id) { mutableStateOf<Tauschgespraech?>(null) }
    fun beantworten(a: Auftrag) {
        gesehen=gesehen+g.id
        senden(a)
    }
    val blatt = vertrag
    if (blatt!=null) {
        Tauschvertrag(z,ich,blatt,z.aktiverSpieler==ich && g.von.wert in geraet,{ vertrag=null },buchen=::beantworten)
        return
    }
    BrettBeiEreignisPausieren()
    AlertDialog(onDismissRequest={ gesehen=gesehen+g.id },
        title={ Text(if (g.angebot.antwortAuf==null) "Handelsangebot von $name" else "Gegenangebot von $name") },
        text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("Ich gebe → Ich erhalte")
            start.entwurf.Leistungen(k)
        } },
        confirmButton={ Button({ vertrag=start },Modifier.testTag("handel-annehmen")) { Text("Unterschreiben") } },
        dismissButton={
            Nebentaste("Gegenangebot",Modifier.testTag("handel-gegenangebot")) { vertrag=start.aendern() }
            Nebentaste("Ablehnen",Modifier.testTag("handel-ablehnen")) { beantworten(Auftrag(HANDEL_ABLEHNEN,g.id)) }
        })
}

/** Die Mengen bleiben aus Sicht des Zugspielers bzw. des antwortenden Geräts gespeichert. */
internal data class Tauschgespraech(
    val entwurf: Auftrag,
    val direkt: Boolean=false,
    val bezug: Gebot?=null,
    val annahme: Boolean=false,
    val gegenangebot: Boolean=false,
    val partnerBeginnt: Boolean=false,
    val ersteFreigabe: String="",
) {
    val partnerAmZug get() = partnerBeginnt != ersteFreigabe.isNotEmpty()

    fun aendern() = copy(annahme=false,gegenangebot=true,partnerBeginnt=partnerAmZug,ersteFreigabe="",
        entwurf=entwurf.copy(antwortAuf=bezug?.id,unterschrift="",gegenzeichnung=""))

    fun auftrag(zeichen: String, bot: Boolean): Auftrag = when {
        annahme -> Auftrag(ANNEHMEN,requireNotNull(bezug).id,unterschrift=zeichen)
        !direkt -> entwurf.copy(unterschrift=zeichen)
        bot -> entwurf.copy(vorgang=DIREKTTAUSCH,unterschrift=zeichen,gegenzeichnung="Bot")
        else -> entwurf.copy(vorgang=DIREKTTAUSCH,
            unterschrift=if (partnerBeginnt) zeichen else ersteFreigabe,
            gegenzeichnung=if (partnerBeginnt) ersteFreigabe else zeichen)
    }
}

@Composable
internal fun Tauschvertrag(z: SpielZustand, ich: SpielerId, start: Tauschgespraech,
                          gemeinsam: Boolean, schliessen: ()->Unit, ablehnen: ()->Unit=schliessen, buchen: (Auftrag)->Unit) {
    var runde by remember(start) { mutableStateOf(start) }
    var zeichen by remember(runde) { mutableStateOf("") }
    val a = runde.entwurf
    val partner = z.spieler.firstOrNull { it.id==a.partner }
    val bot = partner?.steuerung==SpielerSteuerung.BOT
    val name = z.spieler.first { it.id==ich }.name
    val anderer = partner?.name.orEmpty()
    val erste = if (runde.partnerBeginnt) anderer else name
    val zweite = if (runde.partnerBeginnt) name else anderer
    val uebergeben = runde.direkt && !bot && runde.ersteFreigabe.isEmpty()
    val verhandeln = runde.gegenangebot && !runde.direkt
    val aktuell = if (runde.ersteFreigabe.isEmpty()) 0 else 1
    val wer = if (aktuell==0) erste else zweite
    val k = requireNotNull(z.kapitel)
    val geldhandel = !a.istTausch
    var preis by remember(runde.partnerBeginnt,runde.gegenangebot,aktuell) { mutableStateOf(a.betrag.alsEingabe()) }
    val bereit = Unterschrift.gueltig(zeichen) && (!geldhandel || a.betrag>Geld.NULL)
    val unterschrieben = when {
        runde.annahme -> runde.bezug?.angebot?.unterschrift.orEmpty()
        bot && runde.direkt -> "Bot"
        else -> ""
    }
    val auftrag = runde.auftrag(zeichen,bot)
    val fehlt = partner==null || runde.bezug!=null && runde.bezug !in k.angebote
    val pruefen = !fehlt && bereit && !uebergeben && z.aktiverSpieler==ich
    val pruefung = if (pruefen) marktBerechnung(z,runde,bot) { z.marktFehler(auftrag) } else null
    val problem = if (fehlt) "Dieses Angebot ist nicht mehr verfügbar." else pruefung?.wert
    val freigegeben = bereit && problem==null && (!pruefen || pruefung!=null)
    fun nochAktuell() = runde.auftrag(zeichen,bot)==auftrag
    val titel = when {
        runde.annahme -> "Handel annehmen"
        runde.gegenangebot && bot && runde.direkt -> "Gegenangebot von $anderer"
        runde.gegenangebot -> "Gegenangebot"
        geldhandel -> "Handelsvertrag"
        runde.direkt -> "Direkter Tausch"
        else -> "Tauschangebot"
    }
    SpielVollbildDialog(titel,schliessen,mitNavigation=false,mitBestand=false,
        darstellung=Darstellung.DOKUMENT,rueckweg="Abbrechen") {
        DokumentBereich(dokument={
            val leistungen=kapitelLeistungen(name,anderer,a.geben,a.menge,a.nehmen,a.gegenmenge,a.betrag)
            VertragsBlatt(titel,"Runde ${z.rundenzähler+1}",leistungen,k.standard) {
                key(runde.partnerBeginnt,aktuell,runde.annahme) {
                    VertragsUnterschriften(erste,if (runde.annahme && unterschrieben.isEmpty()) null else zweite,
                        aktuell,zeichen,erstesZeichen=runde.ersteFreigabe,zweitesZeichen=unterschrieben) { zeichen=it }
                }
            }
        }) {
            Text("Unterschrift · $wer",style=MaterialTheme.typography.titleLarge)
            if (runde.gegenangebot && aktuell==0 && !(bot && runde.direkt)) {
                Leseblatt(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        @Composable
                        fun Vertragsmenge(titel: String, tag: String, abgabe: Boolean) {
                            MarktMenge(titel,if (abgabe) a.geben else a.nehmen,
                                { if (abgabe) runde.entwurf.menge else runde.entwurf.gegenmenge },tag) { n ->
                                val jetzt=runde.entwurf
                                runde=runde.copy(entwurf=if (abgabe) jetzt.copy(menge=n) else jetzt.copy(gegenmenge=n))
                            }
                        }
                        if (geldhandel) {
                            val verkauf = a.geben!=null
                            Vertragsmenge(if (verkauf!=runde.partnerAmZug) "Ich gebe" else "Ich erhalte","gegen-ware",verkauf)
                            OutlinedTextField(preis,{ eingabe ->
                                preis=eingabe
                                val wert=runCatching { vereinbarterPreis(eingabe,1,1) }.getOrNull()
                                runde=runde.copy(entwurf=runde.entwurf.copy(betrag=wert ?: Geld.NULL))
                            },Modifier.fillMaxWidth().testTag("gegen-preis"),singleLine=true,
                                label={ Text(if (k.standard==Standard.FIAT) "Gesamtpreis in Mark" else "Gesamtpreis in Goldmark") })
                        } else {
                            Vertragsmenge("Ich gebe","gegen-geben",!runde.partnerAmZug)
                            Vertragsmenge("Ich erhalte","gegen-nehmen",runde.partnerAmZug)
                        }
                    }
                }
            } else {
                Text("$wer gibt")
                val sicht = if (runde.partnerAmZug) a.umgekehrt(ich) else a
                sicht.Leistungen(k)
            }
            if (problem!=null) Spieltext(problem)
            else if (geldhandel && a.betrag<=Geld.NULL) Text("Gib einen positiven Gesamtpreis ein.")
            else if (!bereit) Text("Unterschreibe im Vertrag mit dem Stift oder gib dein Kürzel ein.")
            else if (uebergeben) Text("Gib das Gerät zur Prüfung an $zweite weiter.")
            val knopf = when {
                uebergeben -> "Weiter zu $zweite"
                runde.direkt || runde.annahme -> "Handel abschließen"
                runde.gegenangebot -> "Gegenangebot senden"
                else -> "Angebot senden"
            }
            if (!verhandeln || !gemeinsam && !bot) SpielTaste(knopf,Zeichen.Ende,Modifier.fillMaxWidth().testTag("tausch-unterschreiben"),
                betont=true,aktiv=freigegeben) {
                if (nochAktuell()) {
                    if (uebergeben) runde=runde.copy(ersteFreigabe=zeichen) else buchen(auftrag)
                }
            }
            if (verhandeln && gemeinsam && !bot) {
                SpielTaste("Direkt unterschreiben",Zeichen.Blatt,Modifier.fillMaxWidth().testTag("gegen-direkt"),
                    rahmen=Gold,grund=blattFarben.kopf,aktiv=freigegeben) {
                    if (nochAktuell()) runde=runde.copy(direkt=true,ersteFreigabe=zeichen)
                }
            }
            if (verhandeln && bot) {
                val antwort=marktBerechnung(z,a) { z.botTausch(a) }
                val botAntwort=antwort?.wert
                if (antwort!=null && botAntwort==null) Text(z.handelsboykott(ich,partner.id) ?: "Handel abgelehnt.")
                SpielTaste("Bot direkt fragen",Zeichen.Spieler,Modifier.fillMaxWidth(),
                    rahmen=Gold,grund=blattFarben.kopf,aktiv=botAntwort!=null) {
                    if (botAntwort!=null && runde.entwurf==a)
                        runde=runde.copy(direkt=true,entwurf=botAntwort,gegenangebot=botAntwort!=a)
                }
            }
            if (aktuell==1 || bot && runde.direkt && runde.gegenangebot) {
                SpielTaste("Ablehnen",Zeichen.Schliessen,Modifier.fillMaxWidth().testTag("vertrag-ablehnen")) { ablehnen() }
            }
            if (runde.annahme || aktuell==1 || bot && runde.direkt) {
                SpielTaste("Gegenangebot",Zeichen.Zurueck,Modifier.fillMaxWidth().testTag("vertrag-gegenangebot"),
                    rahmen=Gold,grund=blattFarben.kopf) {
                    runde=runde.aendern().copy(direkt=runde.direkt && !bot)
                }
            }
        }
    }
}
