package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.schnittstelle.theme.Symbol
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen
import de.teutonstudio.zentralbank.spielui.Marktart.*

/** Ein Stand für beide Karten. Jede Änderung verwirft die Prüfung des vorigen Entwurfs. */
private data class Entwurf(
    val partner: String?, val ort: Int?=null, val kauf: Boolean=true,
    val von: Rohstoff=Rohstoff.BRETTER, val nach: Rohstoff=Rohstoff.ZIEGEL,
    val x: Int=1, val y: Int=1, val fest: Boolean=false, val pakete: Int=1,
    val preistext: String?=null, val bezug: Int=1,
) : java.io.Serializable {
    fun menge(links: Boolean, n: Int): Entwurf {
        val (a,b)=(x to y).mengenAendern(links,n,fest)
        return copy(x=a,y=b)
    }
    fun umkehren()=copy(von=nach,nach=von,x=y,y=x)
    fun mitKurs(kurs: Kurs): Entwurf {
        val mengen=kurs.ganzeMengen(x) ?: return this
        return copy(von=kurs.a,nach=kurs.b,x=mengen.first,y=mengen.second)
    }
}

@Composable
internal fun KapitelMarkt(z: SpielZustand, ich: SpielerId, aktiv: Boolean, fehler: String,
                          loeschen: ()->Unit, aussen: Boolean=false, geraet: List<String>?=null,
                          vorauswahl: SpielerId?=null, angeboteOeffnen: ()->Unit={}, senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    key(ich,z.zugStatus?.zugId,k.standard,aussen,vorauswahl) {
        MarktInhalt(z,k,ich,aktiv,fehler,loeschen,aussen,geraet,vorauswahl,angeboteOeffnen,senden)
    }
}

@Composable
private fun MarktInhalt(z: SpielZustand, k: Kapitelstand, ich: SpielerId, aktiv: Boolean, fehler: String,
                        loeschen: ()->Unit, aussen: Boolean, geraet: List<String>?, vorauswahl: SpielerId?,
                        angeboteOeffnen: ()->Unit, senden: (Auftrag)->Unit) {
    var entwurf by rememberSaveable { mutableStateOf(Entwurf(vorauswahl?.wert)) }
    val e=entwurf
    val arten=k.marktarten(aussen)
    val art=if (e.kauf) arten.first() else arten.last()
    val tausch=art==TAUSCH || art==STEG
    val spieler=z.spieler.first { it.id==ich }
    val partner=remember(z.spieler,k.reiche,ich) { z.spieler.filter { it.id!=ich && it.id in k.reiche } }
    val an=if (aussen) null else partner.firstOrNull { it.id.wert==e.partner }
    val orte=remember(k,ich,art) {
        if (!aussen) emptyList() else k.von(ich).filter {
            it.hafen && (if (art==STEG) !it.modern else it.modern || k.muenzamt!=null)
        }.sortedBy { it.zerstoert || !it.versorgt || k.blockiert(it) }
    }
    val ort=orte.firstOrNull { it.id==e.ort } ?: orte.firstOrNull()
    val steg=remember(k,ich,art) { if (art==STEG) k.steghandel(ich) else null }
    val punkte=remember(k,ich,art) { if (art==HAFEN) k.punkte(ich) else 0 }
    val waren=remember(k,art) { k.marktwaren(art) }
    val vorrat=if (!aktiv) spieler.rohstoffe else marktBerechnung(z,ort?.id,waren) {
        z.planbarerVorrat(waren.toSet(),ort?.id)
    }?.wert
    val paar=Tauschwahl(e.von,e.nach)
    val kurs=if (tausch) k.handel.kurs(e.von,e.nach) else null
    val paket=if (art==STEG) k.paket(paar,e.pakete) else null
    val x=if (art==STEG) paket?.first else e.x
    val y=if (art==STEG) paket?.second else e.y
    val markt=z.marktpreise[e.von]?.takeIf { it>Geld.NULL }
    val preis=when (art) {
        KAUF,VERKAUF -> if (e.preistext==null) markt?.times(e.x)
            else vereinbarterPreis(e.preistext,e.bezug,e.x)
        HAFEN -> markt?.takeIf { punkte>0 }?.let {
            val bisher=if (e.kauf) k.importe else k.exporte
            AussenhandelsAuswertung.gesamtpreis(it,e.x,punkte,
                if (e.kauf) AussenhandelsArt.IMPORT else AussenhandelsArt.EXPORT,bisher.getOrDefault(e.von,0L))
        }
        else -> null
    }
    val gueltig=preis?.takeIf { it>Geld.NULL }
    val auftrag=when (art) {
        TAUSCH -> paar.angebot(e.x,e.y,an?.id)
        STEG -> if (ort!=null && paket!=null) paar.stegauftrag(ort.id,e.pakete) else null
        KAUF -> gueltig?.let { Auftrag(ANGEBOT,nehmen=e.von,gegenmenge=e.x,betrag=it,partner=an?.id) }
        VERKAUF -> gueltig?.let { Auftrag(ANGEBOT,geben=e.von,menge=e.x,betrag=it,partner=an?.id) }
        HAFEN -> ort?.takeIf { gueltig!=null }?.let { Auftrag(if (e.kauf) IMPORT else EXPORT,it.id,geben=e.von,menge=e.x) }
    }
    val ziel=if (aussen) ort?.titel() ?: if (art==STEG) "Steg" else "Hafen" else an?.name ?: "Offener Markt"
    val ware=x?.let { e.von.liefermenge(it) } ?: "– ${e.von.titel()}"
    val geld=preis?.anzeige(k) ?: "–"
    val tauschtext=when {
        tausch -> "$ware  →  ${y?.let { e.nach.liefermenge(it) } ?: "– ${e.nach.titel()}"}"
        e.kauf -> "$geld  →  $ware"
        else -> "$ware  →  $geld"
    }
    var wahldialog by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var partnerdialog by rememberSaveable { mutableStateOf(false) }
    var bilanz by rememberSaveable { mutableStateOf(false) }
    var gespraech by remember { mutableStateOf<Tauschgespraech?>(null) }
    var bestaetigen by remember(z,e) { mutableStateOf(false) }
    var abgelehnt by remember(e) { mutableStateOf(false) }
    var erwartet by remember(e) { mutableStateOf<Pair<Int,Auftrag>?>(null) }
    val buch=k.reiche[ich]?.zugbuch.orEmpty()
    fun buche(a: Auftrag) {
        gespraech=null
        bestaetigen=false
        erwartet=if (a.vorgang==DIREKTTAUSCH) buch.size to a else null
        senden(a)
        if (a.vorgang==ANGEBOT) angeboteOeffnen()
    }
    LaunchedEffect(e) { loeschen() }
    wahldialog?.let { links ->
        Warenwahl(waren,if (links || !tausch) e.von else e.nach,links,vorrat,z.marktpreise,k,{ wahldialog=null }) { w ->
            val neu=paar.waehle(w,links)
            entwurf=when {
                !tausch -> if (w==e.von) e else e.copy(von=w,preistext=null)
                neu==paar -> e
                neu.geben==paar.nehmen -> e.umkehren()
                else -> e.copy(von=neu.geben,nach=neu.nehmen,fest=false,pakete=1)
            }
            wahldialog=null
        }
    }
    if (bilanz) KapitelMarktbilanz(z,art,{ bilanz=false }) {
        entwurf=if (art==STEG) e.copy(von=it.a,nach=it.b,pakete=1) else e.mitKurs(it)
        bilanz=false
    }
    val direkt=an!=null && (an.steuerung==SpielerSteuerung.BOT || geraet==null || an.id.wert in geraet)
    val bot=an?.steuerung==SpielerSteuerung.BOT
    val antwort=if (aktiv && bot && auftrag!=null) marktBerechnung(z,auftrag) { z.botTausch(auftrag) } else null
    val vorschlag=if (bot) antwort?.wert else auftrag
    val angepasst=vorschlag!=null && vorschlag!=auftrag
    val pruefung=when {
        !aktiv || vorschlag==null -> null
        aussen -> marktBerechnung(z,vorschlag) { z.marktFehler(vorschlag) }
        vorrat==null -> null
        else -> remember(z,vorschlag,vorrat) { MarktErgebnis(z.marktFehler(vorschlag,vorrat)) }
    }
    val sperre=when {
        !aktiv -> "Handeln kannst du im eigenen Zug."
        aussen && ort==null -> if (art==STEG) "Baue zuerst einen Steg." else "Du brauchst einen Hafen."
        ort!=null && (!ort.versorgt || ort.zerstoert || k.blockiert(ort)) -> "Dieser Standort ist nicht einsatzbereit."
        art==STEG && kurs==null -> "Kein Kurs vorhanden. Tauscht dieses Paar zuerst im Inland."
        art==STEG && paket==null -> "Das Tauschpaket ist zu groß."
        auftrag==null -> if (aussen) "Kein gültiger Hafenpreis." else "Gib einen positiven Preis mit bis zu zwei Nachkommastellen ein."
        antwort!=null && vorschlag==null -> z.handelsboykott(ich,requireNotNull(an).id) ?: "Der Bot lehnt dieses Angebot ab."
        else -> pruefung?.wert
    }
    val bereit=pruefung!=null && sperre==null
    val meldung=sperre ?: fehler.takeIf { it.isNotBlank() } ?: when {
        abgelehnt -> "Handel abgelehnt."
        erwartet?.let { (i,a) -> buch.getOrNull(i)==a }==true -> "Unterschrieben und abgerechnet."
        angepasst -> "Der Bot schlägt andere Konditionen vor."
        else -> null
    }
    gespraech?.let {
        Tauschvertrag(z,ich,it,aktiv && direkt,{ gespraech=null },ablehnen={
            gespraech=null
            abgelehnt=true
        },buchen=::buche)
    }
    if (bestaetigen && auftrag!=null) AlertDialog(onDismissRequest={ bestaetigen=false },
        title={ Text(if (aussen) "Außenhandel prüfen" else "Angebot prüfen") },
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(ziel)
            Text(tauschtext,style=MaterialTheme.typography.titleLarge)
            if (!aussen) Text("Alle Mitspieler können das Angebot annehmen. Es reserviert keine Waren.")
            else if (art==STEG) Text("${e.pakete} Tauschpakete einschließlich Aufschlag")
            else Text("Der Gesamtpreis enthält den Hafentarif.")
        } },
        dismissButton={ Nebentaste("Ändern") { bestaetigen=false } },
        confirmButton={ Button({ if (bestaetigen && e==entwurf) buche(auftrag) },
            Modifier.testTag("markt-bestaetigen"),enabled=bereit) {
            Text(when {
                !aussen -> "Angebot veröffentlichen"
                art==STEG -> "Jetzt tauschen"
                e.kauf -> "Importieren"
                else -> "Exportieren"
            })
        } })
    val standort=if (art==STEG) "Steg" else "Hafen"
    val bild=when (art) {
        STEG -> R.drawable.katalog_steg
        HAFEN -> R.drawable.verwaltungsstandort_hafen
        else -> R.drawable.katalog_marktplatz
    }
    val titel=if (aussen) standort else "Handelspartner"
    @Composable fun Ziele() {
        if (aussen) {
            if (orte.isEmpty()) Text("Kein $standort vorhanden.")
            for (bau in orte) {
                val status=when {
                    bau.zerstoert -> "Zerstört"
                    !bau.versorgt -> "Unversorgt"
                    k.blockiert(bau) -> "Blockiert"
                    else -> "Einsatzbereit"
                }
                HandelsZeile(bau.titel(),status,bau==ort,Modifier.fillMaxWidth(),
                    { HandelspartnerBild(z,null,bild) }) {
                    entwurf=e.copy(ort=bau.id)
                    partnerdialog=false
                }
            }
        } else {
            HandelsZeile("Offener Markt","Für alle sichtbar",an==null,Modifier.fillMaxWidth(),
                { HandelspartnerBild(z,null) }) {
                entwurf=e.copy(partner=null)
                partnerdialog=false
            }
            for (p in partner) {
                val hinweis=when {
                    p.steuerung==SpielerSteuerung.BOT -> "Bot · Antwort sofort"
                    geraet==null || p.id.wert in geraet -> "Am selben Gerät"
                    else -> "Mitspieler · WLAN"
                }
                HandelsZeile(p.name,hinweis,p==an,Modifier.fillMaxWidth().testTag("partner-${p.id.wert}"),
                    { HandelspartnerBild(z,p.id) }) {
                    entwurf=e.copy(partner=p.id.wert)
                    partnerdialog=false
                }
            }
        }
    }
    if (partnerdialog) AlertDialog(onDismissRequest={ partnerdialog=false },title={ HandelsTitel(titel) },
        containerColor=Handelsfarben.papier,textContentColor=Handelsfarben.tinte,
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) { Ziele() } },
        confirmButton={ TextButton({ partnerdialog=false }) { Text("Schließen") } })
    @Composable fun Daten(modifier: Modifier) {
        HandelsZeile("Marktdaten","",null,modifier.testTag("marktdaten"),{ Symbol(Zeichen.Diagramm) }) { bilanz=true }
    }
    Surface(Modifier.fillMaxSize(),color=Handelsfarben.papier,contentColor=Handelsfarben.tinte) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val breite=maxWidth/LocalDensity.current.fontScale
                val spalten=breite>=740.dp && maxHeight>=224.dp
                val flach=breite>=540.dp && maxHeight<340.dp
                val rand=if (breite<500.dp || maxHeight<360.dp) 10.dp else 16.dp
                val bildgroesse=when {
                    flach -> 48.dp
                    maxHeight<330.dp -> 60.dp
                    breite<430.dp || maxHeight<410.dp -> 76.dp
                    else -> 102.dp
                }
                Row(Modifier.fillMaxSize().padding(horizontal=rand),horizontalArrangement=Arrangement.spacedBy(rand)) {
                    Column(Modifier.weight(2.1f).verticalScroll(rememberScrollState()).padding(vertical=rand),
                        verticalArrangement=Arrangement.spacedBy(if (flach) 6.dp else 10.dp)) {
                        if (tausch) Box(Modifier.heightIn(min=if (flach) 28.dp else 42.dp),contentAlignment=Alignment.CenterStart) {
                            HandelsTitel(if (art==TAUSCH) "Rohstofftausch" else "Tausch am Steg")
                        } else HandelsRichtung(aussen,e.kauf) { entwurf=e.copy(kauf=it) }
                        val basis=tauschverhaeltnis(e.x,e.y)
                        HandelsKarten({ entwurf=if (tausch) e.umkehren() else e.copy(kauf=!e.kauf) }) { links ->
                            if (!tausch && links==e.kauf) {
                                val feld=e.preistext?.takeIf { e.bezug==e.x || preis==null } ?: preis?.alsEingabe().orEmpty()
                                GeldKarte(k,z.rundenzähler,links,bildgroesse,spieler.geldkonto,preis,feld,
                                    if (aussen) null else { text -> entwurf=entwurf.copy(preistext=text,bezug=entwurf.x) })
                            } else {
                                val erste=links || !tausch
                                val w=if (erste) e.von else e.nach
                                val tag=when {
                                    !tausch -> if (aussen) "hafen" else "markt"
                                    links -> "geben"
                                    else -> "nehmen"
                                }
                                WarenKarte(w,links,bildgroesse,vorrat?.getOrDefault(w,0),if (erste) x else y,
                                    { wahldialog=links },if (art==STEG) null else { {
                                        val schritt=if (!e.fest) 1 else if (erste) basis.first else basis.second
                                        HandelsMenge(tag,w.titel(),{ if (erste) entwurf.x else entwurf.y },schritt) {
                                            entwurf=entwurf.menge(erste,it)
                                        }
                                    } })
                            }
                        }
                        if (tausch) {
                            val verhaeltnis=if (x!=null && y!=null) tauschverhaeltnis(x,y) else null
                            val text=verhaeltnis?.let { "${it.first} : ${it.second}" } ?: "–"
                            val letzter=kurs?.let { "${it.x.kurz()} : ${it.y.kurz()}" } ?: "Noch keiner"
                            val gleich=kurs?.ganzeMengen(1)?.let { tauschverhaeltnis(it.first,it.second)==basis }==true
                            KursZeile(if (art==STEG) "Mit Aufschlag" else "Dein Verhältnis",text,"Letzter Kurs",letzter,true,
                                if (art==TAUSCH) e.fest else null,{ entwurf=e.copy(fest=!e.fest) },
                                if (art!=TAUSCH || kurs==null) null else if (gleich) "Gleich" else "Übernehmen",
                                !gleich && kurs?.ganzeMengen(e.x)!=null) { if (kurs!=null) entwurf=e.mitKurs(kurs) }
                            if (steg!=null) {
                                if (kurs!=null) {
                                    Row(verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Tauschpakete")
                                            Text("+${kurs.stegaufschlag} ${e.von.titel()} je Kurs",Modifier.testTag("steg-aufschlag"),fontSize=13.sp)
                                        }
                                        Box(Modifier.weight(1f)) {
                                            HandelsMenge("steg","Tauschpakete",{ entwurf.pakete }) { entwurf=entwurf.copy(pakete=it) }
                                        }
                                    }
                                }
                                Text("${steg.frei} von ${steg.plaetze} Handelsplätzen frei",Modifier.testTag("steg-plaetze"))
                                if (steg.ergaenzt(e.von,e.nach)) Text("Diese Richtung belegt keinen weiteren Platz.")
                            }
                        } else {
                            KursZeile("Markt je Einheit",markt?.anzeige(k) ?: "–","Gesamtpreis",preis?.anzeige(k) ?: "–",
                                false,aktion=if (aussen) null else "Marktpreis",aktiv=e.preistext!=null && markt!=null) {
                                entwurf=e.copy(preistext=null)
                            }
                            if (aussen && markt!=null && preis!=null) {
                                val zusatz=if (e.kauf) preis-markt*e.x else markt*e.x-preis
                                Text("$punkte Hafenpunkte · ${if (e.kauf) "Aufschlag" else "Abschlag"} ${zusatz.anzeige(k)}")
                                val amt=k.muenzamt
                                if (amt!=null && e.kauf && preis<=amt.beutel(ich).wert()) {
                                    Text("Goldabfluss · ${amt.zahlen(ich,null,preis).second.kilo()} aus deinem Geldbeutel")
                                }
                            }
                        }
                        if (!spalten) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            HandelsZeile(ziel,titel,null,Modifier.weight(1f).testTag("partner-auswahl"),
                                { HandelspartnerBild(z,an?.id,bild) }) { partnerdialog=true }
                            OutlinedButton({ bilanz=true },Modifier.testTag("marktdaten").heightIn(min=56.dp),
                                shape=Handelsfarben.form,contentPadding=PaddingValues(horizontal=10.dp),
                                colors=ButtonDefaults.outlinedButtonColors(contentColor=Handelsfarben.aktiv,
                                    containerColor=Handelsfarben.karte)) {
                                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                                    Symbol(Zeichen.Diagramm,18.dp)
                                    Text("Marktdaten",fontSize=12.sp)
                                }
                            }
                        }
                    }
                    if (spalten) {
                        VerticalDivider(Modifier.padding(vertical=rand),color=Handelsfarben.linie)
                        Column(Modifier.weight(1f).padding(vertical=rand),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.heightIn(min=42.dp),contentAlignment=Alignment.CenterStart) { HandelsTitel(titel) }
                            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                                verticalArrangement=Arrangement.spacedBy(8.dp)) { Ziele() }
                            Daten(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            HandelsFuss(ziel,tauschtext,meldung,when {
                angepasst -> "Gegenangebot prüfen"
                art==HAFEN -> if (e.kauf) "Import prüfen" else "Export prüfen"
                art==STEG -> "Tausch prüfen"
                else -> "Angebot prüfen"
            },if (direkt) "markt-direkt" else "markt-buchen",bereit) {
                if (e==entwurf && bereit && vorschlag!=null) {
                    abgelehnt=false
                    if (an==null) bestaetigen=true
                    else gespraech=Tauschgespraech(vorschlag,direkt=direkt,gegenangebot=angepasst)
                }
            }
        }
    }
}
