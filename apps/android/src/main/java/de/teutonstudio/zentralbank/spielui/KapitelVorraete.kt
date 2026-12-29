package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.auswertung.LagerOrtBestand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.GOLD
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.kapitelfarbe
import de.teutonstudio.zentralbank.spielbrett.modell

@Composable
internal fun Wareneingang(b: Bau) {
    val waren=b.wareneingang.map { mapOf(it.ware to it.menge) }.summieren()
    Spieltext("Wareneingang · "+waren.mengen(),color=blattFarben.warnung)
}

// Nur noch zum Abholen vorhandener Einlagen aus älteren Spielständen.
internal val Bau.alteinlage get() = einlagen.getOrDefault(besitzer,0)
private val Bau.grube get() = typ==BauteilTyp.GOLDMINE
private val Bau.inhalt get() = when {
    alteinlage>0 -> mapOf(GOLD to alteinlage)
    grube -> mapOf(GOLD to grubengold)
    else -> lagerinhalt()
}
private fun Bau.beschriftung() = when {
    alteinlage>0 -> "$alteinlage kg Gold zum Abholen"
    grube -> "$grubengold kg Gold vor Ort"
    else -> "${lager.values.sum()} / $platz belegt"
}

/** Unbegrenzte Goldbestände werden in 40er-Seiten dargestellt, ohne künstliche Kapazität. */
internal fun Bau.depot(k: Kapitelstand, seite: Int): LagerOrtBestand {
    val ort=requireNotNull(kartenziel())
    val standort=k.zugang(this)?.ecke ?: ecke ?: requireNotNull(feld).ecken().first()
    val bestand=if (platz>0) inhalt else mapOf(GOLD to (inhalt.getValue(GOLD)-seite*40).coerceIn(0,40))
    return LagerOrtBestand(ort,standort,if (platz>0) platz else 40,bestand,k.zugang(this)!=null)
}

@Composable
internal fun KapitelVorraete(z: SpielZustand, ich: SpielerId, plan: KapitelZugplan?, start: Int?,
                              ware: Rohstoff?, aktiv: Boolean, fehler: String, loeschen: ()->Unit,
                              senden: (Auftrag)->Unit, zeigen: (Bau)->Unit) {
    val k=requireNotNull(z.kapitel)
    val r=k.reiche[ich] ?: return
    val planbar=plan!=null && plan.hinweis==null && plan.lagerNachPlan.isNotEmpty()
    var vorschau by rememberSaveable(ich.wert,start) { mutableStateOf(false) }
    val ende=vorschau && planbar
    val orte=remember(k,ich,plan,ende) {
        (if (ende) requireNotNull(plan).lagerNachPlan else k.von(ich))
            .filter { it.platz>0 || it.alteinlage>0 || it.grube && (it.grubengold>0 || k.zugang(it)==null) }
            .sortedBy { when { it.alteinlage>0 -> 0; it.typ==BauteilTyp.LAGER -> 1; it.grube -> 3; else -> 2 } }
    }
    var id by rememberSaveable(ich.wert,start) { mutableStateOf(start) }
    val ort=orte.firstOrNull { it.id==id } ?: orte.firstOrNull()
    if (ort==null) {
        Text("Noch kein Lagerort vorhanden.",Modifier.padding(24.dp))
        return
    }
    val ueberhang=if (ende) requireNotNull(plan).ueberhangNachPlan else r.ueberhang
    val listenzustand=rememberLazyListState(orte.indexOf(ort))
    fun waehle(b: Bau) { id=b.id; loeschen() }
    BlattBereich(Modifier.testTag("kapitel-vorraete")) { mass ->
        Leseblatt(Modifier.fillMaxSize()) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=6.dp),
                horizontalArrangement=Arrangement.spacedBy(12.dp),itemVerticalAlignment=Alignment.CenterVertically) {
                val lager=orte.filterNot { it.zerstoert }
                val gesamt=lager.sumOf { it.platz }
                val belegt=lager.sumOf { it.lager.values.sum() }
                Text("$belegt / $gesamt Lagerplätze",style=MaterialTheme.typography.titleMedium)
                if (ueberhang>0) Spieltext("$ueberhang kg Gold ohne Platz",color=blattFarben.warnung)
                if (plan!=null && plan.ueberschuesse.isNotEmpty())
                    Spieltext("Am Zugende ohne Platz · ${plan.ueberschuesse.values.summieren().mengen()}",color=blattFarben.warnung)
                if (planbar) {
                    FilterChip(!ende,{ vorschau=false },{ Text("Jetzt") })
                    FilterChip(ende,{ vorschau=true; loeschen() },{ Text("Am Zugende") },Modifier.testTag("lager-plan"))
                }
            }
            HorizontalDivider()
            if (mass.spalten) Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(mass.seite).fillMaxHeight()) {
                    Text("Lagerorte · ${orte.size}",Modifier.padding(16.dp),style=MaterialTheme.typography.titleLarge)
                    LazyColumn(state=listenzustand,modifier=Modifier.weight(1f)) {
                        items(orte,key={ it.id }) { b ->
                            Row(Modifier.fillMaxWidth().testTag("lagerort-${b.id}")
                                .background(if (b.id==ort.id) blattFarben.auswahl else blattFarben.papier)
                                .clickable { waehle(b) }.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                b.PlanBild()
                                Column(Modifier.weight(1f)) {
                                    Text(b.titel(),style=MaterialTheme.typography.titleSmall)
                                    Spieltext(b.beschriftung(),style=MaterialTheme.typography.bodyMedium)
                                    if (b.wareneingang.isNotEmpty()) Wareneingang(b)
                                    if (b.platz>0) LinearProgressIndicator(
                                        progress={ b.lager.values.sum().toFloat()/b.platz },
                                        modifier=Modifier.fillMaxWidth().padding(top=6.dp),
                                        color=blattFarben.messing,trackColor=blattFarben.grund.copy(alpha=.14f))
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                VerticalDivider()
                LagerDetail(z,ort,orte,plan,ende,aktiv,ware,fehler,loeschen,senden,zeigen)
            } else {
                Auswahl("Lagerort",orte,ort,Bau::titel,::waehle)
                LagerDetail(z,ort,orte,plan,ende,aktiv,ware,fehler,loeschen,senden,zeigen)
            }
        }
    }
}

@Composable
private fun LagerDetail(z: SpielZustand, b: Bau, orte: List<Bau>, plan: KapitelZugplan?,
                        ende: Boolean, aktiv: Boolean, startware: Rohstoff?, fehler: String,
                        loeschen: ()->Unit, senden: (Auftrag)->Unit, zeigen: (Bau)->Unit) {
    val k=requireNotNull(z.kapitel)
    val ich=b.besitzer
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            b.PlanBild()
            Column(Modifier.weight(1f)) {
                Text(b.titel(),style=MaterialTheme.typography.titleLarge)
                Spieltext(b.beschriftung(),style=MaterialTheme.typography.bodyMedium)
                if (b.wareneingang.isNotEmpty()) Wareneingang(b)
            }
            Nebentaste("Auf Karte",zeichen=Zeichen.Karte) { zeigen(b) }
        }
        HorizontalDivider()
        BoxWithConstraints(Modifier.weight(1f)) {
            val breit=maxWidth>=680.dp
            val szene: @Composable (Modifier)->Unit = { platz ->
                key(b.id) {
                    var seite by rememberSaveable { mutableIntStateOf(0) }
                    val letzte=if (b.platz>0) 0 else (b.inhalt.getValue(GOLD)-1).coerceAtLeast(0)/40
                    val aktivSeite=minOf(seite,letzte)
                    Column(platz,horizontalAlignment=Alignment.CenterHorizontally) {
                        LagerSzene(b.depot(k,aktivSeite),Modifier.weight(1f).fillMaxWidth(),b.modell(),z.kapitelfarbe(ich))
                        if (letzte>0) Row(verticalAlignment=Alignment.CenterVertically) {
                            IconButton({ seite=aktivSeite-1 },enabled=aktivSeite>0) { Symbol(Zeichen.Zurueck) }
                            Text("${aktivSeite+1} / ${letzte+1} · je 40 kg")
                            IconButton({ seite=aktivSeite+1 },enabled=aktivSeite<letzte) { Symbol(Zeichen.Pfeil) }
                        }
                        Text("Ziehen zum Drehen · Zwei Finger zum Zoomen",Modifier.padding(8.dp),
                            style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val bestand: @Composable (Modifier)->Unit = { platz ->
                key(b.id,ende) {
                    Column(platz.verticalScroll(rememberScrollState()).padding(14.dp),
                        verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        if (fehler.isNotBlank()) Spieltext(fehler,color=blattFarben.warnung)
                        if (b.zerstoert) Text("Dieser Bestand bleibt bis zur Reparatur gesperrt.",color=blattFarben.warnung)
                        if (b.imBau && b.ecke!=null) Text("Lager verfügbar · Versorgung ab nächster Runde")
                        val buchen=aktiv && !ende && !b.zerstoert
                        if (buchen) Lagerausbau(k,b,senden)
                        when {
                            b.alteinlage>0 -> AlteEinlage(b,buchen,loeschen,senden)
                            b.grube -> {
                                if (!ende) Grubenbestand(b,plan)
                                Spieltext(k.ringstatus(b,plan,z.zugStatus?.zugId))
                            }
                            else -> Warenbestand(z,b,orte,buchen,startware,loeschen,senden)
                        }
                        if (ende) Text("Vorschau nach der Abrechnung. Zum Umlagern „Jetzt“ wählen.")
                        if (buchen && k.reiche.getValue(ich).goldAngeboten && !b.grube) {
                            HorizontalDivider()
                            GoldAbgeben(z,ich,senden)
                        }
                    }
                }
            }
            if (breit) Row(Modifier.fillMaxSize()) {
                szene(Modifier.weight(1f).fillMaxHeight())
                VerticalDivider()
                bestand(Modifier.width(310.dp).fillMaxHeight())
            } else Column(Modifier.fillMaxSize()) {
                szene(Modifier.weight(1f).fillMaxWidth())
                HorizontalDivider()
                bestand(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}
