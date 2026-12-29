package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.spielbrett.*

@Composable internal fun Zahl(label: String, n: Int, setzen: (Int)->Unit) {
    var text by remember { mutableStateOf(n.toString()) }
    OutlinedTextField(text,{ v ->
        if(v.isEmpty() || v.toIntOrNull()?.let { it>=0 }==true) { text=v; setzen(v.toIntOrNull() ?: 0) }
    },label={ Spieltext(label) },singleLine=true,modifier=Modifier.fillMaxWidth(),
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number))
}

@Composable
internal fun KapitelFinanzen(z: SpielZustand,s: SpielerId,senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    var menge by remember { mutableIntStateOf(1) }
    var cent by remember { mutableIntStateOf(100) }
    var laufzeit by remember { mutableIntStateOf(3) }
    var zins by remember { mutableIntStateOf(5) }
    val geld=Geld.cent(cent.toLong())
    var archiv by rememberSaveable(s.wert) { mutableStateOf(false) }
    OutlinedButton({ archiv=true },Modifier.testTag("finanzen-archiv")) { Text("Anleihenarchiv") }
    if (archiv) SpielVollbildDialog("Anleihenarchiv",{ archiv=false },darstellung=Darstellung.DOKUMENT,
        rueckweg="Zurück zu Finanzen") {
        KapitelAnleihenarchiv(z,s)
    }
    k.muenzamt?.let { Muenzbeutel(z,s,it,senden) }
    if (k.standard==FIAT) {
        val r=z.schuldenregister(s)
        Spieltext("Schuldenregister · ${r.bonitaet.titel}",style=MaterialTheme.typography.titleMedium)
        Text("Schulden ${r.gesamt.anzeige(k)} · Banken ${r.banken.anzeige(k)} · Privat ${r.privat.anzeige(k)}")
        Text("Marktwert zu Zugbeginn ${r.basis.marktwert.anzeige(k)} · davon Forderungen ${r.basis.forderungswert.anzeige(k)}")
        Text("Bankzinsen je Runde ${r.rundenzins.anzeige(k)} · bis zur Schuldengrenze ${r.spielraum.anzeige(k)}")
        Text("Ø Ertrag ${r.basis.ertrag.anzeige(k)} · Zinsen und Tilgungsrücklage ${r.schuldendienst.anzeige(k)} je Runde")
        Text("Diese Runde fällig ${r.faellig.anzeige(k)} · Zahlungsausfälle ${r.ausfaelle}")
        if (r.inVerzug) Text("Begleiche die Rückstände, bevor du neue Bankanleihen ausgibst.",color=MaterialTheme.colorScheme.error)
    }
    fun name(id: SpielerId) = z.spieler.firstOrNull { it.id==id }?.name ?: id.wert
    val aktiv=s==z.aktiverSpieler
    val konto=z.spieler.first { it.id==s }.geldkonto
    for(g in k.angebote.filter { it.angebot.vorgang!=ANGEBOT &&
        (it.von==s || it.angebot.partner==null || it.angebot.partner==s) }) {
        val a=g.angebot
        val eigen=g.von==s
        val papier=a.vorgang==ANLEIHE
        val einheit=if (a.geben==null) a.betrag.anzeige(k) else "${a.menge} ${a.geben?.titel()}"
        val ziel=a.partner?.let { " für ${name(it)}" }.orEmpty()
        Spieltext("${if (papier) "Anleihe" else "Kredit"} von ${name(g.von)}$ziel · $einheit")
        Text("${a.laufzeit} Runden · ${Basispunkte(a.zinsBp).zuProzentString()} einmalig")
        if (papier && a.geben==null) Text("Rückzahlung · ${a.betrag.mitEinmalzins(a.zinsBp).anzeige(k)}")
        val gedeckt=eigen || !papier || a.geben!=null || konto>=a.betrag
        OutlinedButton({ senden(Auftrag(if(eigen) STORNO else ANNEHMEN,g.id)) },enabled=aktiv && gedeckt) {
            Text(when {
                eigen -> "Zurückziehen"
                !gedeckt -> "Guthaben reicht nicht aus"
                papier -> "Anleihe kaufen · $einheit"
                else -> "Kredit annehmen"
            })
        }
    }
    for (d in k.schulden.filter { it.von==s || it.an==s }.sortedBy { it.faellig }) {
        val partner=if (d.an==s) "Forderung an ${name(d.von)}" else
            "Schuld bei "+(d.an?.let(::name) ?: d.bank?.let { "Bank № $it" } ?: "Bank")
        val tilgung=z.vertragswert(d,d.tilgungsbetrag(z.rundenzähler))
        val summe=if (d.inGold && k.standard==GOLDSTANDARD) tilgung.zuMarkString().replace("ℳ","kg Gold") else tilgung.anzeige(k)
        Text("$partner · Runde ${d.faellig+1}"+if (d.inVerzug) " · in Verzug" else "")
        Text(Basispunkte(d.zinsBp).zuProzentString()+if (d.naechsterZins==null) " einmalig" else " · ${d.rundenzins.anzeige(k)} je Runde")
        if (d.von==s) OutlinedButton({ senden(Auftrag(TILGEN,d.id)) },enabled=s==z.aktiverSpieler) {
            Spieltext("Jetzt tilgen · $summe")
        } else Text("Rückzahlung · $summe")
    }
    if (k.standard==FIAT && s==z.aktiverSpieler) {
        var filiale by remember { mutableStateOf<Int?>(null) }
        Spieltext("Geschäftsbanken",style=MaterialTheme.typography.titleMedium)
        for (bank in k.von(s).filter { it.typ==BauteilTyp.GESCHAEFTSBANK && it.modern }) {
            val frei=k.bankplaetze(bank).firstOrNull { it.verfuegbar }
            OutlinedButton({ filiale=bank.id },enabled=frei!=null) {
                Text("Bank № ${bank.id} · "+if (frei==null) "Kein freier Platz" else "Angebot für Platz ${frei.nummer}")
            }
            if (filiale==bank.id && frei!=null) BankplatzDialog(z,bank,frei,true,{ filiale=null }) {
                filiale=null
                senden(it)
            }
        }
    }
    Spieltext("Gold und Banken",style=MaterialTheme.typography.titleMedium)
    Text("Guthaben · ${z.spieler.first { it.id==s }.geldkonto.anzeige(k)}")
    MarktMenge(if (k.muenzamt==null) "Goldkilo" else "Gold für Kredite (kg)",Rohstoff.GOLD,{ menge },"bankgold") { menge=it }
    if (k.reiche[s]?.goldAngeboten==true) TextButton({ senden(Auftrag(SCHENKEN,menge=menge)) }) {
        Text("$menge kg dem Ausland schenken")
    }
    if (k.muenzamt==null) {
        val preis=if(k.standard==FIAT) k.handel.ankauf(z.marktpreise) else Geld.mark(1)
        Text("Bankankauf · ${preis?.anzeige(k)} je kg")
        Button({ senden(Auftrag(VERKAUFEN,menge=menge)) }) { Spieltext("$menge kg an die Bank verkaufen") }
        if(k.standard==GOLDSTANDARD) OutlinedButton({ senden(Auftrag(EINLOESEN,menge=menge)) }) { Spieltext("$menge Goldmark in Gold einlösen") }
    }
    Text("Private Kredite und Anleihen",style=MaterialTheme.typography.titleMedium)
    if (k.standard==GOLDSTANDARD) Text("Mitspieler und Bots können deine Anleihen mit Goldmark kaufen. Geschäftsbanken kaufen erst im Fiatstandard.")
    var partner by remember(s) { mutableStateOf<SpielerId?>(null) }
    var offen by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ offen=true }) { Text("Anbieten an · ${partner?.let(::name) ?: "Alle Reiche"}") }
        DropdownMenu(expanded=offen,onDismissRequest={ offen=false }) {
            DropdownMenuItem(text={ Text("Alle Reiche") },onClick={ partner=null; offen=false })
            for (p in z.spieler.filter { it.id!=s && it.id in k.reiche && it.id !in z.ausgeschiedeneSpieler }) {
                DropdownMenuItem(text={ Text(p.name+if (p.steuerung==SpielerSteuerung.BOT) " (Bot)" else "") },
                    onClick={ partner=p.id; offen=false })
            }
        }
    }
    Zahl("Vertragswert in Hundertsteln · ${geld.anzeige(k)}",cent) { cent=it }
    Zahl("Laufzeit in Runden",laufzeit) { laufzeit=it }
    Zahl("Einmaliger Zins in Prozent",zins) { zins=it }
    val gueltig=laufzeit in 1..10000 && zins in 0..100
    val kredit=Auftrag(KREDIT,partner=partner,betrag=geld,laufzeit=laufzeit,zinsBp=zins.coerceAtMost(100)*100)
    if (!gueltig) Text("Wähle 1 bis 10 000 Runden und 0 bis 100 % Zins.",color=MaterialTheme.colorScheme.error)
    else if (cent>0) Text("Rückzahlung mit Zinsen · ${geld.mitEinmalzins(kredit.zinsBp).anzeige(k)}")
    Button({ senden(kredit.copy(vorgang=ANLEIHE)) },enabled=aktiv && gueltig && cent>0) {
        Text("Anleihe für ${geld.anzeige(k)} anbieten")
    }
    TextButton({ senden(kredit) },enabled=aktiv && gueltig && cent>0) { Text("Kredit über ${geld.anzeige(k)} anbieten") }
    if(k.standard==GOLDSTANDARD) TextButton({ senden(kredit.copy(geben=Rohstoff.GOLD,menge=menge)) },
        enabled=aktiv && gueltig && menge>0) { Spieltext("$menge kg Gold verleihen") }
    Text("Marktpreise",style=MaterialTheme.typography.titleMedium)
    z.marktpreise.forEach { (w,p)->Spieltext("${w.titel()} · ${p.anzeige(k)}") }
}
