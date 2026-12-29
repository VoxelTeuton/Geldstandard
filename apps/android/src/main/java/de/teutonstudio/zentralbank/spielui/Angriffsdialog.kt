package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste

internal data class Angriff(val ziel: Bau, val art: Vorgang, val truppen: List<Truppe>, val hinweis: String?) {
    val titel get() = when (art) {
        EROBERN -> "Erobern"
        PLUENDERN -> "Plündern"
        BELAGERN -> "Belagern"
        ZERSTOEREN -> "Zerstören"
        BRAND_LEGEN -> "Brand legen"
        else -> error("Kein Angriff")
    }
}

internal fun SpielZustand.angriff(ziel: Bau, figur: Truppe? = null, art: Vorgang? = kapitel?.angriffsart(ziel)): Angriff? {
    val k = requireNotNull(kapitel)
    val ich = aktiverSpieler ?: return null
    if (figur!=null && figur.besitzer!=ich || ziel.besitzer==ich) return null
    val brand = art==BRAND_LEGEN
    if (brand) {
        if (k.verbuendet(ich,ziel.besitzer) || !ziel.brandziel(k.standard)) return null
    } else if (!k.feinde(ich,ziel.besitzer)) return null
    if (ziel.zerstoert || art==null || art==ZERSTOEREN && ziel.feld==null) return null
    val eigene = (if (figur==null) k.truppen.filter { it.besitzer==ich } else listOf(figur))
        .filter { it.mittel!=Fahrzeug.KRIEGSSCHIFF && (it.mittel==Fahrzeug.PYROMANE)==brand }
    if (eigene.isEmpty() && (brand || figur!=null)) return null
    val truppen = eigene.filter { k.angriffssperre(it,ziel,rundenzähler,art)==null }
    val hinweis = if (truppen.isNotEmpty()) null else {
        val vorOrt = eigene.firstOrNull { it.amBau(ziel) }
        (vorOrt ?: eigene.firstOrNull())?.let { k.angriffssperre(it,ziel,rundenzähler,art) }
            ?: "Stelle zuerst eine Truppe auf."
    }
    return Angriff(ziel,art,truppen,hinweis)
}

internal fun SpielZustand.angriffe(ziel: Bau, figur: Truppe? = null): List<Angriff> = buildList {
    angriff(ziel,figur)?.let(::add)
    if (figur==null || figur.mittel==Fahrzeug.RITTER) angriff(ziel,figur,ZERSTOEREN)?.let(::add)
    if (figur==null || figur.mittel==Fahrzeug.PYROMANE) angriff(ziel,figur,BRAND_LEGEN)?.let(::add)
}

@Composable
internal fun Angriffsdialog(z: SpielZustand, start: Angriff, schliessen: ()->Unit, senden: (Auftrag)->Unit) {
    var wahl by remember(start) { mutableStateOf(start) }
    val b = wahl.ziel
    var truppe by remember(wahl) { mutableStateOf(wahl.truppen.firstOrNull()) }
    val beute = wahl.art==PLUENDERN
    val waren = if (beute) b.lagerinhalt() else emptyMap()
    val frei = remember(z,beute) { if (beute) z.beuteplatz() else 0 }
    var ware by remember(wahl) { mutableStateOf(waren.keys.firstOrNull()) }
    val maximum = minOf(frei,waren[ware] ?: 0)
    var menge by remember(wahl,ware) { mutableIntStateOf(if (beute) maximum else 1) }
    val hinweis = wahl.hinweis ?: if (beute && frei==0) "Schaffe zuerst Platz in deinem Lager." else null
    AlertDialog(onDismissRequest=schliessen, title={ Spieltext(b.titel()) }, text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            if (start.art!=ZERSTOEREN && start.art!=BRAND_LEGEN && start.ziel.feld!=null) {
                val ritter = truppe?.takeIf { it.mittel==Fahrzeug.RITTER }
                val abriss = z.angriff(b,ritter,ZERSTOEREN)
                if (abriss!=null && abriss.truppen.isNotEmpty()) {
                    Auswahl("Aktion",listOf(start,abriss),wahl,Angriff::titel) { wahl=it }
                }
            }
            if (hinweis!=null) {
                Spieltext(hinweis)
                return@Column
            }
            if (wahl.truppen.size>1) Auswahl("Truppe",wahl.truppen,truppe,Truppe::titel) { truppe=it }
            else Spieltext(requireNotNull(truppe).titel())
            when (wahl.art) {
                BRAND_LEGEN -> {
                    Text("Provokation ohne Kriegserklärung",style=MaterialTheme.typography.titleMedium)
                    val k = requireNotNull(z.kapitel)
                    val pyro=requireNotNull(truppe)
                    val ziele = k.brandziele(pyro,b,z.rundenzähler)
                    Spieltext(if (k.standard==Standard.ROHSTOFF) "Der Pyromane zerstört nur den ausgewählten Betrieb."
                        else "An dieser Ecke brennen alle unbewachten fremden Feldgebäude, außer denen deiner Verbündeten.")
                    Spieltext("Der Pyromane wird verbraucht. Die betroffenen Reiche erfahren, wer ihn geschickt hat.")
                    val schaden=ziele.map { it.id }
                    val meldung=Kriegsmeldung(b.besitzer,pyro.besitzer,Kriegsanlass.BRAND,
                        schaden=schaden,brand=k.brandort(pyro,b,schaden))
                    // Die Szene zeichnet den Pyromanen schon am Ende seines Weges.
                    val stand=remember(z,pyro) { z.copy(kapitel=k.copy(truppen=k.truppen-pyro)) }
                    Kriegsszene(stand,meldung)
                    for ((id,felder) in ziele.groupBy { it.besitzer }) {
                        val opfer = z.spieler.first { it.id==id }
                        Text("${opfer.name} · ${felder.size} Gebäude",style=MaterialTheme.typography.titleSmall)
                        Spieltext(felder.joinToString { it.titel() })
                        Spieltext("Wiederaufbau gesamt")
                        PlanWaren(felder.map { it.baukosten() }.summieren())
                        if (opfer.steuerung!=SpielerSteuerung.BOT) continue
                        when (opfer.botProfil) {
                            BotProfil.VORSICHTIG -> Spieltext("${opfer.name} kann Schutz bei einem anderen Reich suchen.")
                            BotProfil.WIRTSCHAFTSORIENTIERT -> Spieltext("${opfer.name} setzt den Handel mit dir für $BOYKOTT_RUNDEN Runden aus.")
                            BotProfil.AGGRESSIV -> if (k.gegner(opfer.id).isEmpty())
                                Spieltext("${opfer.name} kann dir im nächsten Zug den Krieg erklären.",color=MaterialTheme.colorScheme.error)
                        }
                    }
                }
                ZERSTOEREN -> {
                    Text("Kein Belagerungsgewinn",style=MaterialTheme.typography.titleMedium,
                        color=MaterialTheme.colorScheme.error,modifier=Modifier.testTag("zerstoerung-warnung"))
                    Spieltext("Der Ritter zerstört das Gebäude. Du erhältst weder das Gebäude noch Beute. Der Besitzer kann es zum Neubaupreis reparieren.")
                    PlanWaren(b.baukosten())
                }
                EROBERN -> Text("Der Betrieb gehört danach dir. Das Fahrzeug geht an das andere Reich zurück. Ertrag ist frühestens ab der nächsten Runde mit eigenem Anschluss möglich.")
                BELAGERN -> Spieltext("Die Belagerung endet, wenn dein Panzer den Standort verlässt.")
                PLUENDERN -> {
                    Text("Pro Truppe und Runde kannst du eine Ware plündern.")
                    if (b.modern) Text("Die Belagerung verlängert sich um eine Runde.")
                    Auswahl("Beute",waren.keys.toList(),ware,{ "${waren[it]} × ${it.titel()}" }) { ware=it }
                    key(ware) { Zahl("Menge · bis $maximum",menge) { menge=it } }
                }
                else -> Unit
            }
        }
    }, confirmButton={
        if (hinweis==null) Button({
            senden(Auftrag(wahl.art,requireNotNull(truppe).id,b.id,geben=ware,menge=menge,
                bestaetigt=wahl.art==ZERSTOEREN || wahl.art==BRAND_LEGEN))
        },enabled=!beute || menge in 1..maximum,modifier=Modifier.testTag("angriff-bestaetigen")) { Text(wahl.titel) }
    }, dismissButton={
        Nebentaste(if (hinweis==null) "Abbrechen" else "Schließen",beiKlick=schliessen)
    })
}
