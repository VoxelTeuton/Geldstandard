package de.teutonstudio.zentralbank.spielui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorfallart.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal val buecher=listOf(DialogReiter.REGELBUCH,DialogReiter.EREIGNISBUCH,DialogReiter.STRATEGIEBUCH)

@Composable
internal fun Buchinhalt(buch: DialogReiter, standard: Standard?, ereignisse: @Composable () -> Unit) {
    when (buch) {
        DialogReiter.REGELBUCH -> key(standard) { KatalogInhalt(startPrimitiv=standard==Standard.ROHSTOFF) }
        DialogReiter.EREIGNISBUCH -> ereignisse()
        DialogReiter.STRATEGIEBUCH -> Strategiebuch()
        else -> error("Kein Buch: $buch")
    }
}

@Composable
internal fun BuecherDialog(startPrimitiv: Boolean=false, schliessen: ()->Unit) {
    var buch by rememberSaveable { mutableStateOf(DialogReiter.REGELBUCH) }
    val seiten=rememberSaveableStateHolder()
    SpielVollbildDialog("Bücher",schliessen,darstellung=Darstellung.REGELBUCH,
        reiter={ DialogReiterLeiste(buecher,buch) { buch=it } }) {
        seiten.SaveableStateProvider(buch.name) {
            Buchinhalt(buch, if (startPrimitiv) Standard.ROHSTOFF else null) {
                Ereignisbuch(startPrimitiv=startPrimitiv)
            }
        }
    }
}

internal const val fairnessRegel = "Jeder Neubau zählt einen Punkt, jedes eroberte Gebäude drei. Es zählen der aktuelle und die beiden vorigen eigenen Züge. Ab dem vierten Punkt steigt das Risiko für Naturkatastrophen um je 3 Prozentpunkte, insgesamt um höchstens 15."

internal const val standortRegel="Jeder fertige Marktplatz, Steg, Bahnhof und Hafen ermöglicht einen Vorfall pro Runde. Ausgebaute Standorte zählen einmal. Jeder gelegte Brand belegt je betroffenem Reich einen Platz. Am Zugende wird für jeden freien Platz einzeln gewürfelt."

private const val industrieRegel="Jeder fertige, aktive und intakte moderne Produktionsbetrieb an Land erhöht das Grundrisiko um zwei Prozentpunkte auf höchstens 30 % je Wurf. Bei einem Treffer durch dieses Grundrisiko fällt in 80 % der Fälle ein Betrieb für einen Zug aus. In den übrigen 20 % tritt eines der im Reich möglichen Naturereignisse ein. Diese sind untereinander gleich wahrscheinlich."

private val Vorfallart.beschreibung get()=when (this) {
    WALDBRAND -> "Das Feuer beginnt auf einem Waldfeld. Es kann auf einen eigenen Betrieb an einer gemeinsamen Kante überspringen. Jeder betroffene Betrieb braucht eine Reparatur."
    FLUTWELLE -> "Hohe Wellen treffen einen Betrieb an einer Küstenkante. Bis zum Wiederaufbau ruht die Produktion."
    FORSTUNFALL -> "Ein Förster im Wald kann beim Fällen eine Fichte auf eines deiner fertigen Holzhäuser stürzen lassen. Nur der getroffene Betrieb braucht einen Neubau."
    WERKSUNFALL -> "Menschliches Versagen legt den Betrieb für den nächsten eigenen Zug still. Danach läuft die Produktion ohne Reparatur weiter."
    MINENUNGLUECK -> "Ein Stollen bricht ein. Die Mine setzt einen eigenen Zug aus. Danach beginnt die Förderung automatisch wieder."
    ERDBEBEN -> "Der Betrieb wird zerstört. Der Wiederaufbau kostet die gleichen Baustoffe wie ein Neubau."
    ASTEROIDENEINSCHLAG -> "Ein Asteroid trifft einen deiner Betriebe. Im Krater liegt der Meteorit auf den Trümmern. Die Nachbargebäude bleiben unversehrt. Der Wiederaufbau kostet so viel wie ein Neubau."
    SABOTAGE -> "Ein Pyromane setzt unbewachte Gebäude in Brand. Ab dem Goldstandard kann er mehrere Gebäude an derselben Ecke treffen. Die Reparatur kostet jeweils den Neubaupreis."
}

internal fun Vorfall.titel()=when (art) {
    SABOTAGE -> verursacher?.let { "Brandstiftung durch $it" } ?: art.titel
    WERKSUNFALL, MINENUNGLUECK -> "${art.titel} · ${betriebe.first().name}"
    else -> art.titel
}

/** Ältere Spielstände enthalten nur die noch offenen Meldungen des laufenden Zugs. */
internal fun SpielZustand.schadensverlauf(ich: SpielerId): List<Vorfall> {
    val k=kapitel ?: return emptyList()
    val welt=karte ?: return emptyList()
    val r=k.reiche[ich] ?: return emptyList()
    if (r.vorfaelle.isNotEmpty()) return r.vorfaelle
    val eigene=k.von(ich)
    return buildList {
        fun meldung(runde: Int, art: Vorfallart, ziele: List<Bau>, name: String?=null) {
            if (ziele.isEmpty()) return
            val bilder=ziele.map { Bau(it.id,ich,it.typ,feld=it.feld,modern=it.modern,lagerstufe=it.lagerstufe) }
            add(Vorfall(runde,art,bilder,name,welt.ereignisumgebung(bilder,k.bauten)))
        }
        r.naturmeldung?.let {
            meldung(rundenzähler-1,it.art.vorfall,it.betriebe)
        }
        for (bau in eigene) bau.forstunfallRunde?.let { meldung(it,FORSTUNFALL,listOf(bau)) }
        for ((wer,tat) in r.brandorte) {
            val runde=r.brandstiftungen[wer] ?: continue
            val ziele=(listOf(tat.ziel)+eigene.filter { it.id in tat.schaden }).distinctBy { it.id }
            meldung(runde,SABOTAGE,ziele,spieler.find { it.id==wer }?.name)
        }
    }.distinctBy { it.runde }.sortedBy { it.runde }
}

internal val beispielZeilen = Ereignisbeispiel.entries.groupBy { it.art }.values.map { zeile ->
    val layout=when {
        zeile.first().beideZeitalter -> KatalogZeilenart.DURCHGEHEND
        zeile.size==2 -> KatalogZeilenart.PAAR
        else -> KatalogZeilenart.RECHTS
    }
    layout to zeile
}

/** Eine Runde kann mehrere Einträge haben, auch bei wiederholter Sabotage am selben Ort. */
internal fun List<Vorfall>.mitKennungen(): Map<String,Vorfall> {
    val nummern=mutableMapOf<Int,Int>()
    return associateBy { v ->
        val nr=nummern.getOrDefault(v.runde,0)+1
        nummern[v.runde]=nr
        if (nr==1) v.runde.toString() else "${v.runde}-$nr"
    }
}

@Composable
internal fun Ereignisbuch(z: SpielZustand?=null, ich: SpielerId?=null,
                           startPrimitiv: Boolean=z?.kapitel?.standard==Standard.ROHSTOFF) {
    val eintraege=remember(z,ich) { if (z!=null && ich!=null) z.buchverlauf(ich) else emptyMap() }
    var auswahl by rememberSaveable(ich?.wert) { mutableStateOf(eintraege.keys.lastOrNull()) }
    var beispiel by rememberSaveable(ich?.wert) {
        mutableStateOf(if (startPrimitiv) Ereignisbeispiel.Waldbrand else Ereignisbeispiel.Werksunfall)
    }
    val seite=eintraege[auswahl] ?: kapitelbeispiele[auswahl] ?: konfliktbeispiele[auswahl]
    val liste=rememberLazyListState()
    var artikelOffen by rememberSaveable { mutableStateOf(false) }
    BlattBereich(Modifier.background(blattFarben.kopf)) { mass ->
        BackHandler(!mass.spalten && artikelOffen) { artikelOffen=false }
        Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(mass.rand)) {
            if (mass.spalten || !artikelOffen) KatalogNavigation(mass) { spalten ->
                LazyColumn(Modifier.fillMaxSize().selectableGroup().testTag("ereignis-legende"),state=liste,
                    verticalArrangement=Arrangement.spacedBy(2.dp)) {
                    if (ich!=null) {
                        item { Buchabschnitt("In deinem Reich",eintraege.size) }
                        if (eintraege.isEmpty()) item {
                            Text("Noch keine Ereignisse.",Modifier.padding(10.dp),color=Elfenbein)
                        }
                        items(eintraege.keys.toList().asReversed(),key={ "runde-$it" }) { id ->
                            Buchzeile(requireNotNull(z),eintraege.getValue(id),id,id==auswahl) {
                                auswahl=id
                                artikelOffen=true
                            }
                        }
                    }
                    item { Buchabschnitt("Ursachen und Folgen") }
                    items(beispielZeilen) { (layout,zeile) ->
                        KatalogZeilenlayout(spalten,layout,historisch=true) { index,feld,masse,epoche ->
                            val eintrag=zeile[index]
                            val art=eintrag.art
                            val ziel=KatalogEintrag(eintrag.name,art.titel,art.beschreibung,eintrag.bild)
                            val tag=if (eintrag==Ereignisbeispiel.Brandstiftung) "beispiel-SABOTAGE-primitiv"
                                else "beispiel-${art.name}"
                            KatalogFeld(ziel,seite==null && beispiel==eintrag,feld,masse,epoche,tag) {
                                beispiel=eintrag
                                auswahl=null
                                artikelOffen=true
                            }
                        }
                    }
                    for ((titel,gruppe) in listOf("Kapitelwechsel" to kapitelbeispiele,"Krieg und Frieden" to konfliktbeispiele)) {
                        item { Buchabschnitt(titel) }
                        items(gruppe.keys.toList(),key={ it }) { id ->
                            val thema=gruppe.getValue(id)
                            val ziel=KatalogEintrag(id,thema.titel,"",thema.bild)
                            KatalogFeld(ziel,id==auswahl,Modifier.fillMaxWidth().padding(start=10.dp),tag=id) {
                                auswahl=id
                                artikelOffen=true
                            }
                        }
                    }
                    item {
                        Text("$standortRegel Das Buch bewahrt die Kapitelwechsel sowie die letzten 50 Schäden und 50 Konfliktereignisse deines Reichs auf.",
                            Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall,color=Elfenbein)
                    }
                }
            }
            if (mass.spalten || artikelOffen) Leseblatt(Modifier.weight(1f).fillMaxHeight().testTag("ereignis-detail")) {
                val modern=beispiel.modern(startPrimitiv)
                var typ by rememberSaveable(beispiel,modern) { mutableStateOf(beispiel.typ) }
                val quelle=when {
                    seite?.runde!=null -> "Runde ${seite.runde+1} · ${z?.karte?.name}"
                    seite is Buchseite.Kapitel -> "Beispiel · Kapitelwechsel"
                    seite is Buchseite.Konflikt -> "Beispiel · Krieg und Frieden"
                    beispiel.beideZeitalter -> "Beispiel · Beide Zeitalter"
                    modern -> "Beispiel · Industriell"
                    else -> "Beispiel · Primitiv"
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).heightIn(min=40.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    if (!mass.spalten) TextButton({ artikelOffen=false }) {
                        Symbol(Zeichen.Zurueck)
                        Text("Zur Liste")
                    }
                    Text(quelle,Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                }
                HorizontalDivider()
                key(auswahl,beispiel) {
                    when (seite) {
                        is Buchseite.Kapitel -> Kapitelseite(seite,ich)
                        is Buchseite.Konflikt -> Konfliktseite(seite,z)
                        is Buchseite.Schaden -> Ereignisseite(requireNotNull(z),seite.vorfall,null) {}
                        null -> {
                            val (karte,v)=remember(beispiel,typ,modern) { beispiel.beispiel(typ,modern) }
                            Ereignisseite(karte,v,beispiel) { typ=it }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Buchabschnitt(titel: String, anzahl: Int?=null) {
    Surface(Modifier.fillMaxWidth(),color=blattFarben.grund,contentColor=Gold,shape=MaterialTheme.shapes.small) {
        Row(Modifier.heightIn(min=48.dp).padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(titel,Modifier.weight(1f).semantics { heading() },style=MaterialTheme.typography.titleMedium)
            if (anzahl!=null) Text(anzahl.toString(),style=MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun Buchzeile(z: SpielZustand, v: Buchseite, id: String, aktiv: Boolean, waehlen: ()->Unit) {
    Surface(Modifier.fillMaxWidth().padding(start=10.dp),shape=MaterialTheme.shapes.small,
        color=if (aktiv) blattFarben.auswahl else Color.Transparent,
        contentColor=if (aktiv) blattFarben.text else Elfenbein) {
        Row(Modifier.selectable(aktiv,role=Role.RadioButton,onClick=waehlen).testTag("buch-runde-$id")
            .heightIn(min=60.dp).padding(8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if (v is Buchseite.Schaden) v.vorfall.betriebe.first().PlanBild()
            else KatalogSymbol(KatalogEintrag(id,v.titel,"",v.bild),40.dp)
            Column(Modifier.weight(1f)) {
                Text("Runde ${requireNotNull(v.runde)+1} · ${v.titel}",style=MaterialTheme.typography.titleMedium)
                Text(v.untertitel(z),style=MaterialTheme.typography.bodySmall)
            }
            if (aktiv) Symbol(Zeichen.Ende,18.dp)
        }
    }
}

@Composable
private fun Konfliktseite(seite: Buchseite.Konflikt, z: SpielZustand?) {
    val (stand,m)=remember(seite,z) {
        val e=seite.eintrag
        if (e==null) seite.motiv.beispiel()
        else requireNotNull(z).copy(kapitel=Kapitelstand(bauten=e.bauten)) to e.meldung
    }
    val von=stand.spieler.first { it.id==m.von }.name
    val an=stand.spieler.first { it.id==m.an }.name
    val text=when (seite.motiv) {
        Konfliktmotiv.BRANDSTIFTUNG -> "$an hat einen Pyromanen geschickt. Er hat bei $von Feuer gelegt."
        Konfliktmotiv.PROVOZIERT -> "$an hat bei $von Feuer legen lassen. Daraufhin hat $von $an den Krieg erklärt."
        Konfliktmotiv.UNPROVOZIERT -> "$von hat $an ohne Kriegsgrund den Krieg erklärt."
        Konfliktmotiv.UNTERLASSEN -> "$an hat bei $von Feuer legen lassen. $von hat auf eine Kriegserklärung verzichtet."
        Konfliktmotiv.GRENZE -> "$von hat $an wegen eines Grenzkonflikts den Krieg erklärt. Die Ertragsringe der Marktplätze überschneiden sich."
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(seite.titel,Modifier.semantics { heading() },style=MaterialTheme.typography.headlineSmall)
        Spieltext(text)
        Kriegsszene(stand,m,280.dp,flammen=seite.motiv==Konfliktmotiv.BRANDSTIFTUNG)
        val ziele=stand.kapitel?.bauten.orEmpty().filter { it.id in m.schaden }
        if (ziele.isNotEmpty()) Spieltext("Niedergebrannt · "+ziele.joinToString { "${it.name} № ${it.id}" })
        HorizontalDivider()
        Spieltext(when (seite.motiv) {
            Konfliktmotiv.BRANDSTIFTUNG -> "Der Pyromane wird beim Angriff verbraucht. Das betroffene Reich erfährt, wer ihn geschickt hat. Der Brand allein löst keinen Krieg aus."
            Konfliktmotiv.PROVOZIERT -> "Bis zum Ende des ersten eigenen Zugs nach dem Brand gilt die Tat als Kriegsgrund. Das gilt auch dann, wenn der Betrieb schon repariert wurde."
            Konfliktmotiv.UNPROVOZIERT -> "Wer ohne aktuellen Brand und ohne Grenzkonflikt den Krieg erklärt, gilt als Angreifer. Schutzbündnisse können weitere Reiche in den Krieg ziehen."
            Konfliktmotiv.UNTERLASSEN -> "Erst am Zugende erfährt der Brandstifter, dass die Provokation ohne Krieg geblieben ist. Danach gilt dieser Brand nicht mehr als Kriegsgrund."
            Konfliktmotiv.GRENZE -> "Mindestens ein gemeinsames Landfeld muss in beiden Ertragsringen liegen. Eine aktuelle Brandstiftung hat als Kriegsgrund Vorrang."
        })
    }
}

@Composable
private fun Ereignisseite(z: SpielZustand, v: Vorfall, beispiel: Ereignisbeispiel?, waehlen: (BauteilTyp)->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rand=if (maxWidth>=600.dp) 24.dp else 12.dp
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(rand),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(if (beispiel!=null) v.art.titel else v.titel(),Modifier.semantics { heading() },
                style=MaterialTheme.typography.headlineSmall)
            val typen=beispiel?.betriebstypen(v.betriebe.first().modern).orEmpty()
            if (typen.isNotEmpty()) {
                val haus=v.betriebe.single()
                Auswahl(if (v.art==FORSTUNFALL) "Getroffenes Haus" else "Getroffener Betrieb",
                    typen,haus.typ,{ haus.copy(typ=it).name },waehlen)
            }
            key(v.betriebe) { Vorfallszene(z,v.art,v.betriebe,v.umgebung) }
            Spieltext(v.art.beschreibung)
            for (ziel in v.betriebe) {
                FlowRow(horizontalArrangement=Arrangement.spacedBy(16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Spieltext(ziel.titel(),style=MaterialTheme.typography.titleMedium)
                    if (!v.art.ausfall) {
                        val kostenTitel=when {
                            beispiel?.beideZeitalter!=true -> "Wiederaufbau"
                            ziel.modern -> "Wiederaufbau · Industriell"
                            else -> "Wiederaufbau · Primitiv"
                        }
                        Text(kostenTitel,style=MaterialTheme.typography.labelLarge)
                        PlanWaren(ziel.baukosten())
                    }
                }
            }
            HorizontalDivider()
            if (v.art==SABOTAGE) {
                Text("Brandstiftung in allen Standards",style=MaterialTheme.typography.titleMedium)
                Spieltext("Im Rohstoffstandard trifft der Pyromane einen Betrieb. Ab dem Goldstandard kann er bis zu sechs unbewachte Gebäude an derselben Ecke treffen. Bewachte Gebäude bleiben verschont.")
            } else {
                if (!v.art.ausfall) {
                    Text("Risiko im Rohstoffstandard",style=MaterialTheme.typography.titleMedium)
                    Spieltext("Mit einem Betrieb im Wald oder an der Küste zählt dein Baustoffvorrat. Die ersten 18 Stämme, Bretter und Ziegel zusammen sind frei. Jede weitere Einheit erhöht das Grundrisiko um zwei Prozentpunkte bis auf 30 %. Alle im Reich möglichen Naturereignisse sind gleich wahrscheinlich.")
                }
                Text("Höhere Gewalt ab dem Goldstandard",style=MaterialTheme.typography.titleMedium)
                Spieltext(industrieRegel)
                Text("Optionaler Fairness-Modus", style=MaterialTheme.typography.titleMedium)
                Spieltext(fairnessRegel)
            }
        }
    }
}

/** Das Buch behält die Historie. Im Zugplan stehen nur die neu gemeldeten Vorfälle. */
internal fun SpielZustand.zugvorfaelle(ich: SpielerId): List<Vorfall> {
    val r=kapitel?.reiche?.get(ich) ?: return emptyList()
    return schadensverlauf(ich).filter { v ->
        v.runde==rundenzähler || v.runde==rundenzähler-1 && (v.art!=SABOTAGE ||
            r.brandorte.values.any { tat -> v.betriebe.any { it.id in tat.schaden } } ||
            r.kriegsbericht.any { it is Kriegsereignis.Gebaeude && it.vorgang==Gebaeudeangriff.BRAND && it.runde==v.runde })
    }
}

@Composable
internal fun Zugereignisse(z: SpielZustand, ich: SpielerId, plan: KapitelZugplan,
                           senden: (Auftrag)->Unit, ereignisZeigen: (KartenOrt)->Unit,
                           zeigen: (KartenOrt)->Unit, lagerOeffnen: (Bau)->Unit,
                           kosten: PlanBaukosten = PlanBaukosten(requireNotNull(z.kapitel),ich)) {
    val k=requireNotNull(z.kapitel)
    val reich=k.reiche.getValue(ich)
    val buch=remember(z,ich) { z.zugvorfaelle(ich).mitKennungen() }
    val bericht=remember(z,ich) { z.kriegsbericht(ich) }
    val (erschoepft,gold)=reich.goldmeldungen.partition { it.art==Goldereignis.ERSCHOEPFT }
    val nahrung=plan.nahrungsluecken()
    val industrie=k.standard!=Standard.ROHSTOFF
    val eigene=k.von(ich)
    val ruinen=eigene.filter { it.zerstoert && it.feld!=null }
    var offen by rememberSaveable(ich.wert,z.zugStatus?.zugId) { mutableStateOf<String?>(null) }
    val schliessen={ offen=null }
    val schaden=reich.letzterSchaden?.takeIf { schaden ->
        z.rundenzähler-schaden.runde<=1 && buch.values.none { it.runde==schaden.runde }
    }
    // Bei mehreren Meldungen zum gleichen Gebäude gehört die Buchung nur zur jüngsten.
    val meldungJeBau=buildMap {
        for ((id,v) in buch) if (!v.art.ausfall) for (bau in v.betriebe) put(bau.id,id)
    }
    // Eine Ruine kann auch erst in einem späteren Zug wiederaufgebaut werden.
    val nachgeholt=kosten.wiederaufbauten.values.filterNot { bau ->
        bau.id in meldungJeBau || schaden!=null && bau.id in schaden.gebaeude
    }
    val anzahl=buch.size+bericht.size+reich.goldmeldungen.size+nachgeholt.size+
        (if (nahrung.isEmpty()) 0 else 1)+(if (schaden!=null) 1 else 0)
    PlanZeile("Ereignisse",Zeichen.Buch,kosten.ereignisse,anzahl,detailsBeiNull=true) { kompakt ->
        if (anzahl==0) Planinhalt { Text("Keine Ereignisse in diesem Zug.",style=MaterialTheme.typography.bodySmall) }
        val reparatur: @Composable RowScope.(Bau)->Unit = { bild ->
            val bau=ruinen.find { it.id==bild.id }
            if (bau!=null) {
                bau.kartenziel()?.let { ziel ->
                    IconButton({ zeigen(ziel) },Modifier.semantics {
                        contentDescription="Auf der Karte zeigen · ${bau.titel()}"
                    }) { Symbol(Zeichen.Karte,18.dp) }
                }
                Plantaste(if (bau.forstunfallRunde!=null) "Neubau" else "Reparatur",Zeichen.Bauen,kompakt) {
                    lagerOeffnen(bau)
                }
            }
        }
        for ((id,v) in buch.entries.toList().asReversed()) {
            val titel=if (v.art==SABOTAGE) v.titel() else v.art.titel
            Planereignis("vorfall-$id",titel,v.betriebe,{ offen="vorfall-$id" },
                bezahlt={ if (meldungJeBau[it.id]==id) kosten.wiederaufbauten[it.id] else null }) { bild ->
                if (meldungJeBau[bild.id]==id) reparatur(bild)
            }
        }
        if (schaden!=null) {
            val betroffen=schaden.gebaeude.mapNotNull { id -> eigene.find { it.id==id } ?: kosten.wiederaufbauten[id]?.copy(zerstoert=false) }
            Planereignis("letzter-schaden",schaden.meldung,betroffen,{ offen="schaden" },
                bezahlt={ if (it.id !in meldungJeBau) kosten.wiederaufbauten[it.id] else null }) { bild ->
                if (bild.id !in meldungJeBau) reparatur(bild)
            }
        }
        for (bau in nachgeholt) {
            val titel=if (bau.forstunfallRunde!=null) "Neubau" else "Reparatur"
            Planereignis("wiederaufbau-${bau.id}",titel,listOf(bau.copy(zerstoert=false)),
                { bau.kartenziel()?.let(zeigen) },bezahlt={ bau })
        }
        if (gold.isNotEmpty()) Planereignis("gold","Goldabbau (${gold.size})",k.gemeldeteGruben(gold),
            { offen="gold" },Zeichen.Finanzen)
        if (erschoepft.isNotEmpty()) Planereignis("erschoepft","Erschöpfte Goldvorkommen (${erschoepft.size})",
            k.gemeldeteGruben(erschoepft),{ offen="erschoepft" },Zeichen.Finanzen)
        if (bericht.isNotEmpty()) {
            val ziele=remember(bericht,k.bauten) { k.berichtsziele(bericht) }
            Planereignis("krieg","${bericht.berichtstitel()} (${bericht.size})",ziele,{ offen="krieg" },Zeichen.Schild)
        }
        if (nahrung.isNotEmpty()) Planereignis("nahrung","Nahrungswarnung",
            nahrung.flatMap { it.standorte }.distinct().map(k::bau),{ offen="nahrung" },Zeichen.Lager)
        if (industrie) {
            val risiko=k.industrierisiko(requireNotNull(z.karte),ich,z.rundenzähler)
            val wuerfe=k.freieEreignisse(ich,z.rundenzähler)
            Planereignis("risiko","Höhere Gewalt · Risiko $wuerfe × $risiko %",emptyList(),{ offen="risiko" },Zeichen.Pruefen)
            if (ruinen.isNotEmpty()) {
                HorizontalDivider()
                val alle=Auftrag(Vorgang.ALLE_REPARIEREN)
                val sperre=remember(z) {
                    try {
                        KapitelRegeln.schritt(z,z.auftrag(alle))
                        null
                    } catch (e: Rohstoffmangel) {
                        "Es fehlen ${e.bedarf-e.verfuegbar} ${e.ware.titel()}. Du kannst einzeln reparieren."
                    } catch (e: IllegalArgumentException) {
                        e.message ?: "Reparatur derzeit nicht möglich."
                    }
                }
                Planeintrag(aktionen={
                    Button({ senden(alle) },enabled=sperre==null) { Text("Alle reparieren") }
                }) { Spieltext("Noch beschädigt · "+ruinen.joinToString { it.titel() }) }
                if (sperre!=null) Planhinweis(sperre)
            }
        }
    }
    when (offen) {
        "schaden" -> if (schaden!=null) Krisendialog("schaden","Schadensbericht",schliessen,"Schließen") {
            Spieltext(schaden.meldung)
        }
        "gold" -> if (gold.isNotEmpty()) Goldnachrichten(z,gold,ereignisZeigen,schliessen)
        "erschoepft" -> if (erschoepft.isNotEmpty()) Goldnachrichten(z,erschoepft,ereignisZeigen,schliessen)
        "krieg" -> Kriegsbericht(z,ich,bericht,schliessen,senden,ereignisZeigen)
        "nahrung" -> if (nahrung.isNotEmpty()) Nahrungsdialog(z,plan,nahrung,schliessen,{})
        "risiko" -> Krisendialog("risiko","Höhere Gewalt",schliessen,"Schließen") {
            Spieltext(standortRegel)
            Spieltext(industrieRegel)
            if (k.fairnessModus) Spieltext(fairnessRegel)
        }
        else -> buch[offen?.removePrefix("vorfall-")]?.let { Vorfalldialog(z,it,schliessen,senden) }
    }
}

@Composable
private fun Vorfalldialog(z: SpielZustand, v: Vorfall, schliessen: ()->Unit,
                          senden: ((Auftrag)->Unit)?=null) {
    Krisendialog("vorfall",v.titel(),schliessen,"Schließen") {
        Text("Runde ${v.runde+1} · ${z.karte?.name}",style=MaterialTheme.typography.labelLarge)
        Spieltext(v.art.beschreibung)
        Vorfallszene(z,v.art,v.betriebe,v.umgebung)
        for (ziel in v.betriebe) {
            Spieltext(ziel.titel(),style=MaterialTheme.typography.titleMedium)
            if (!v.art.ausfall) {
                Text("Wiederaufbau",style=MaterialTheme.typography.labelLarge)
                PlanWaren(ziel.baukosten())
                val bau=z.kapitel?.bauten?.find { it.id==ziel.id && it.besitzer==ziel.besitzer }
                if (senden!=null && bau?.zerstoert==true) {
                    val sperre=reparatursperre(z,bau)
                    Button({ senden(Auftrag(Vorgang.REPARIEREN,bau.id)) },enabled=sperre==null) { Text("Wiederaufbauen") }
                    if (sperre!=null) Spieltext(sperre,color=MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
