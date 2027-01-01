package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielui.Urkundenart.*

@Composable
private fun Handelsposten(z: SpielZustand, partner: SpielerId?, name: String, zusatz: String,
                          standard: Standard, geben: Rohstoff?, x: Int, nehmen: Rohstoff?, y: Int, geld: Geld,
                          tag: String, bild: Int=R.drawable.katalog_marktplatz, oeffnen: ()->Unit) {
    Surface(onClick=oeffnen,modifier=Modifier.fillMaxWidth().testTag(tag),shape=Handelsfarben.form,
        color=Handelsfarben.karte,contentColor=Handelsfarben.tinte,border=BorderStroke(1.dp,Handelsfarben.linie)) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            HandelspartnerBild(z,partner,bild)
            FlowRow(Modifier.weight(1f),itemVerticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(18.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Column(Modifier.widthIn(min=200.dp)) {
                    Text(name,fontWeight=FontWeight.Bold)
                    Text(zusatz,color=Handelsfarben.hinweis,fontSize=13.sp)
                }
                @Composable fun Leistung(w: Rohstoff?, n: Int) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if (w!=null) WarenBild(w) else Symbol(Zeichen.Finanzen)
                        Text(w?.liefermenge(n) ?: geld.anzeige(standard),fontWeight=FontWeight.Bold)
                    }
                }
                FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp),itemVerticalAlignment=Alignment.CenterVertically) {
                    Leistung(geben,x)
                    Symbol(Zeichen.Pfeil)
                    Leistung(nehmen,y)
                }
            }
            Symbol(Zeichen.Weiter,18.dp)
        }
    }
}

@Composable
internal fun KapitelAngebote(z: SpielZustand, ich: SpielerId, aktiv: Boolean, fehler: String,
                             geraet: List<String>?, senden: (Auftrag)->Unit, sofortAntworten: Boolean = true, neu: ()->Unit) {
    val k=requireNotNull(z.kapitel)
    val angebote=remember(k.angebote,ich,k.standard) {
        k.angebote.filter { g -> g.angebot.vorgang==ANGEBOT && k.standard.erlaubtWarenhandel(g.angebot) &&
            (g.von==ich || g.angebot.partner==null || g.angebot.partner==ich) }.asReversed()
    }
    var nummer by rememberSaveable { mutableStateOf<Int?>(null) }
    var gespraech by remember { mutableStateOf<Tauschgespraech?>(null) }
    fun name(g: Gebot): String {
        val wer=if (g.von==ich) g.angebot.partner else g.von
        val ziel=z.spieler.firstOrNull { it.id==wer }?.name ?: return "Offener Markt"
        return if (g.von==ich) "An $ziel" else "Von $ziel"
    }
    fun buche(a: Auftrag) {
        nummer=null
        gespraech=null
        senden(a)
    }
    val g=angebote.firstOrNull { it.id==nummer }
    val vertrag=gespraech
    if (vertrag!=null) {
        val gemeinsam=aktiv && (geraet==null || vertrag.entwurf.partner?.wert in geraet)
        Tauschvertrag(z,ich,vertrag,gemeinsam,{ gespraech=null },buchen=::buche)
    } else if (g!=null) {
        val eigen=g.von==ich
        val erlaubt=aktiv || sofortAntworten && !eigen && z.darfTauschAntworten(ich,g)
        val start=Tauschgespraech(g.gegenangebot(),bezug=g,annahme=true)
        val sicht=if (eigen) g.angebot else start.entwurf
        AlertDialog(onDismissRequest={ nummer=null },title={ Text(name(g)) },
            text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("Ich gebe → Ich erhalte")
                sicht.Leistungen(k)
                Text("Gültig bis Runde ${g.bis+1}")
                if (g.angebot.unterschrift.isNotEmpty())
                    Text(if (eigen) "Unterschrieben · Antwort steht aus" else "Vom Handelspartner unterschrieben")
                if (!erlaubt) Text("Handeln kannst du im eigenen Zug.")
                if (!eigen) {
                    OutlinedButton({ gespraech=start.aendern() },Modifier.fillMaxWidth().testTag("markt-gegenangebot"),
                        enabled=erlaubt) { Text("Gegenangebot") }
                    if (g.angebot.partner==ich && g.angebot.unterschrift.isNotEmpty())
                        OutlinedButton({ buche(Auftrag(HANDEL_ABLEHNEN,g.id)) },Modifier.fillMaxWidth().testTag("markt-ablehnen"),
                            enabled=erlaubt) { Text("Ablehnen") }
                }
            } },
            dismissButton={ Nebentaste("Zurück") { nummer=null } },
            confirmButton={ Button({
                if (eigen) buche(Auftrag(STORNO,g.id)) else gespraech=start
            },Modifier.testTag("markt-buchen"),enabled=erlaubt) { Text(if (eigen) "Zurückziehen" else "Unterschreiben") } })
    }
    Surface(Modifier.fillMaxSize(),color=Handelsfarben.papier,contentColor=Handelsfarben.tinte) {
        LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                    itemVerticalAlignment=Alignment.CenterVertically) {
                    HandelsTitel("Offene Angebote")
                    OutlinedButton(neu,enabled=aktiv,shape=Handelsfarben.form) { Text("+  Neues Angebot") }
                }
                if (fehler.isNotBlank()) Text(fehler,color=Handelsfarben.rost)
                Text(if (angebote.isEmpty()) "Keine offenen Angebote." else "Ich gebe → Ich erhalte",
                    color=Handelsfarben.hinweis)
            }
            for (eigen in listOf(false,true)) {
                val gruppe=angebote.filter { (it.von==ich)==eigen }
                if (gruppe.isEmpty()) continue
                item { HandelsTitel(if (eigen) "Von mir" else "Für mich",Modifier.padding(top=10.dp)) }
                items(gruppe,key={ it.id }) { gebot ->
                    val a=if (eigen) gebot.angebot else gebot.gegenangebot()
                    val art=when {
                        gebot.angebot.antwortAuf!=null -> "Gegenangebot"
                        a.istTausch -> "Tausch"
                        a.geben==null -> "Kauf"
                        else -> "Verkauf"
                    }
                    val status=when {
                        gebot.angebot.partner==null && eigen -> "Bis Runde ${gebot.bis+1}"
                        gebot.angebot.partner==null -> "Offener Markt"
                        eigen -> "Antwort steht aus"
                        else -> "Zur Prüfung"
                    }
                    Handelsposten(z,if (eigen) a.partner else gebot.von,name(gebot),"$art · $status",
                        k.standard,a.geben,a.menge,a.nehmen,a.gegenmenge,a.betrag,"angebot-${gebot.id}") { nummer=gebot.id }
                }
            }
        }
    }
}

@Composable
internal fun KapitelHandelsarchiv(z: SpielZustand, ich: SpielerId) {
    val k=requireNotNull(z.kapitel)
    val belege=k.handelsarchiv
    val namen=remember(z.spieler) { z.spieler.associate { it.id to it.name } }
    val meine=remember(belege,ich) { belege.indices.reversed().filter { belege[it].spieler==ich || belege[it].partner==ich } }
    val kapitel=remember(meine,k.standard) { (listOf(k.standard)+meine.map { belege[it].standard }).distinct() }
    var zeitraum by rememberSaveable { mutableStateOf<Standard?>(k.standard) }
    key(zeitraum) {
        val alle=remember(meine,belege,zeitraum,namen) {
            meine.filter { zeitraum==null || belege[it].standard==zeitraum }.associateWith { belege[it].eintrag(it,ich,namen) }
        }
        var art by rememberSaveable { mutableStateOf<Urkundenart?>(null) }
        var ware by rememberSaveable { mutableStateOf<Rohstoff?>(null) }
        var runde by rememberSaveable { mutableStateOf<Int?>(null) }
        var offen by rememberSaveable { mutableStateOf<Int?>(null) }
        val liste=remember(alle,art,ware,runde) {
            alle.filterValues { (art==null || art==it.art) && (ware==null || ware in it.waren) &&
                (runde==null || runde==it.runde) }.keys.toList()
        }
        offen?.let { alle[it] }?.let { beleg ->
            SpielVollbildDialog(beleg.titel,{ offen=null },darstellung=Darstellung.DOKUMENT,rueckweg="Zum Archiv") {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) { beleg.dokument() }
            }
        }
        Surface(Modifier.fillMaxSize(),color=Handelsfarben.papier,contentColor=Handelsfarben.tinte) {
            LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                item {
                    HandelsTitel("Handelsarchiv")
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        if (kapitel.size>1) ArchivFilter("Kapitel","Alle Kapitel",kapitel,zeitraum,{ it.titel }) { zeitraum=it }
                        ArchivFilter("Geschäftsart","Alle Geschäftsarten",alle.values.map { it.art }.distinct(),art,
                            { it.titel }) { art=it }
                        ArchivFilter("Rohstoff","Alle Waren",alle.values.flatMap { it.waren }.distinct().sortedBy { it.titel() },
                            ware,{ it.titel() }) { ware=it }
                        ArchivFilter("Runde","Alle Runden",alle.values.map { it.runde }.distinct(),runde,
                            { "Runde $it" }) { runde=it }
                    }
                    Text(when {
                        alle.isEmpty() -> "Noch keine Abschlüsse in diesem Kapitel."
                        liste.isEmpty() -> "Keine Abschlüsse in dieser Auswahl."
                        else -> "Ich gebe → Ich erhalte"
                    },color=Handelsfarben.hinweis)
                }
                items(liste,key={ it }) { index ->
                    val b=belege[index]
                    val beleg=alle.getValue(index)
                    val eigen=b.spieler==ich
                    val partner=if (eigen) b.partner else b.spieler
                    val ort=if (beleg.art==STEG) "Steg" else "Hafen"
                    val name=partner?.let { namen[it] ?: it.wert } ?: "$ort № ${b.ort}"
                    val info="${beleg.art.titel} · Runde ${beleg.runde}"+if (zeitraum==null) " · ${b.standard.titel}" else ""
                    Handelsposten(z,partner,name,info,b.standard,if (eigen) b.geben else b.nehmen,
                        if (eigen) b.menge else b.gegenmenge,if (eigen) b.nehmen else b.geben,if (eigen) b.gegenmenge else b.menge,
                        b.betrag,beleg.key,if (beleg.art==STEG) R.drawable.katalog_steg else R.drawable.verwaltungsstandort_hafen) {
                        offen=index
                    }
                }
            }
        }
    }
}
