package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.spielbrett.foerderdauer
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.Laufgrenze
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal fun Kapitelstand.laufgrenzen(s: SpielerId): List<Laufgrenze> = von(s).mapNotNull { b ->
    if (b.imBau || b.werksausfall || b.pausiert || b.typ.produktionsArt != ProduktionsArt.VERARBEITUNG) return@mapNotNull null
    val ort = zugang(b)?.ecke ?: return@mapNotNull null
    val plan = reiche.getValue(s).manuell[b.id]
    Laufgrenze(requireNotNull(b.feld),ort,b.typ,laufzahl(b),plan?.size ?: 0,plan == null)
}

internal fun List<Laufgrenze>.rezepte(zug: Long) = flatMap { grenze ->
    grenze.typ.rezepte.map { SpielAktion.VerarbeitungAusfuehren(zug,grenze.feld,zutat=it.zutat) }
}

internal fun Auftrag.beleg(k: Kapitelstand, spieler: SpielerId, pausiert: Boolean=false): String {
    fun ortsname(n: Int): String {
        k.fahrtziel(n)?.let { return it.titel() }
        if (pausiert) {
            val plan=k.reiche[spieler]?.pausierteBauten?.find {
                it.vorgang==BAU && it.id==n || it.vorgang==EINHEIT && it.ziel==n
            }
            plan?.bau?.let { return k.neubau(n,spieler,it).titel() }
            plan?.fahrzeug?.let { return "${it.truppenname} № $n" }
        }
        return "№ $n"
    }
    val ort = ortsname(id)
    val ware = geben?.let { "$menge ${it.titel()}" }
    return when (vorgang) {
        BAU -> {
            val name = k.neubau(0,spieler,requireNotNull(bau)).name
            val platz = feld?.let { "Feld ${it.zeile}, ${it.spalte}" } ?: "Ecke ${ecke?.x}, ${ecke?.y}"
            "$name · $platz"
        }
        VERBINDEN -> {
            val name = if (fahrzeugNr!=null) "${fahrzeug?.name?.lowercase()?.replaceFirstChar(Char::uppercase)} $fahrzeugNr · " else ""
            "$name$ort → ${ortsname(ziel)}"
        }
        KUTSCHENFAHRT_BEENDEN, SEGELFAHRT_BEENDEN -> {
            val name = if (vorgang==SEGELFAHRT_BEENDEN) "Segelboot" else "Kutsche"
            "$name freigeben · $ort ↔ ${k.fahrtziel(ziel)?.titel() ?: "№ $ziel"}"
        }
        AUSBAU -> "Ausbau · $ort"
        BESTAETIGEN -> if (pausiert) "Reichszentrale gründen" else "Reichszentrale gegründet"
        RENOVIEREN -> "Renovierung · $ort"
        REPARIEREN -> if (k.bauverlauf?.anfang?.bauten?.any { it.id==id && it.forstunfallRunde!=null }==true)
            "Neubau · $ort" else "Reparatur · $ort"
        ABRISS -> {
            schienenpfad?.let { return "Abriss · Schienenpfad · ${it.titel(k)}" }
            val vorher = k.bauverlauf?.anfang?.bauten?.find { it.id==id }
            val name = vorher?.titel() ?: bau?.let { k.neubau(id,spieler,it).titel() } ?: ort
            "Abriss · $name"
        }
        UMZUG -> "Umzug · $ort"
        EINHEIT -> "${fahrzeug?.truppenname} · $ort"
        FUHRPARK -> "Fuhrpark · ${fahrzeug?.name?.lowercase()?.replaceFirstChar(Char::uppercase)}"
        SCHIENEN -> "Schienen · $ort → " + (ecke?.let { "Ecke ${it.x}, ${it.y}" } ?: "№ $ziel")
        else -> listOfNotNull(vorgang.name.lowercase().replaceFirstChar(Char::uppercase),ware,partner?.wert).joinToString(" · ")
    }
}

/** Das Brett behält seine Kamera. Ringe und Hinweise nutzen den Platz neben der Karte. */
@Composable
internal fun BrettMitZugplan(
    rand: PaddingValues, seiten: Spielseiten, plan: (@Composable () -> Unit)?,
    ausblick: Goldausblick? = null, goldOeffnen: () -> Unit = {},
    fiat: Fiatausblick? = null,
    brett: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    var rechts by rememberSaveable { mutableStateOf(true) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val richtung = LocalLayoutDirection.current
        val amEnde = rechts == (richtung == LayoutDirection.Ltr)
        val start = rand.calculateStartPadding(richtung)
        val ende = rand.calculateEndPadding(richtung)
        val oben = rand.calculateTopPadding()
        val unten = rand.calculateBottomPadding()
        val breite = (maxWidth - start - ende).coerceAtLeast(0.dp)
        val hoehe = (maxHeight - oben - unten).coerceAtLeast(0.dp)
        val daneben = breite >= 720.dp || breite >= 560.dp && hoehe < 480.dp
        val planBreite = minOf(600.dp, if (daneben) breite*.55f else (breite-24.dp).coerceAtLeast(0.dp))
        val planHoehe = if (daneben) (hoehe - 12.dp).coerceAtLeast(0.dp) else hoehe * .45f
        val frei = if (!seiten.zugplan || plan==null) rand else PaddingValues(
            start = if (daneben && !amEnde) start + planBreite + 12.dp else start,
            top = if (daneben) oben else oben + planHoehe + 8.dp,
            end = if (daneben && amEnde) ende + planBreite + 12.dp else ende,
            bottom = unten,
        )
        brett(frei)
        seiten.Zusatzinhalt(lager=null,plan=if (plan==null) null else { schliessen ->
            val seite = if (amEnde) Alignment.TopEnd else Alignment.TopStart
            Column(Modifier.align(seite).padding(rand).padding(end=if (amEnde) 12.dp else 0.dp)
                .width(planBreite).heightIn(max=planHoehe),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                if (ausblick!=null) GoldstandardKarte(ausblick,planHoehe<260.dp,goldOeffnen)
                else if (fiat!=null) FiatstandardKarte(fiat,planHoehe<260.dp)
                Card(Modifier.fillMaxWidth().weight(1f,fill=false).testTag("zugplan-karte"),
                    colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),
                    border=BorderStroke(1.dp,Gold),elevation=CardDefaults.cardElevation(defaultElevation=6.dp)) {
                    ZugplanKopf(rechts,{ rechts=it },schliessen)
                    plan()
                }
            }
        })
    }
}

@Composable
private fun ZugplanKopf(rechts: Boolean, ausrichten: (Boolean)->Unit, schliessen: ()->Unit) {
    Surface(color=Tannengruen,contentColor=Elfenbein) {
        Row(Modifier.fillMaxWidth().padding(start=14.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("Zugplan",Modifier.weight(1f).horizontalScroll(rememberScrollState()).semantics { heading() },
                style=MaterialTheme.typography.titleMedium)
            for (nachRechts in listOf(false,true)) {
                val aktiv = rechts==nachRechts
                val label = if (nachRechts) "Zugplan rechtsbündig" else "Zugplan linksbündig"
                IconButton(onClick={ ausrichten(nachRechts) },modifier=Modifier.semantics {
                    contentDescription=label
                    selected=aktiv
                },colors=IconButtonDefaults.iconButtonColors(
                    containerColor=if (aktiv) Gold else Color.Transparent,
                    contentColor=if (aktiv) Tinte else Elfenbein)) {
                    Symbol(if (nachRechts) Zeichen.Rechtsbuendig else Zeichen.Linksbuendig)
                }
            }
            IconButton(onClick=schliessen,modifier=Modifier.semantics { contentDescription="Zugplan schließen" }) {
                Symbol(Zeichen.Schliessen)
            }
        }
    }
}

@Composable
internal fun Versorgungsueberschuss(plan: KapitelZugplan, k: Kapitelstand, imPlan: Boolean=false, lagerOeffnen: (Bau)->Unit) {
    if (imPlan) Planinhalt { Text("Bis Zugende verwenden oder Platz schaffen.",style=MaterialTheme.typography.labelLarge) }
    else Spieltext("Diese Waren haben noch keinen Lagerplatz. Verarbeite, verbaue oder verkaufe sie vor dem Zugende oder schaffe Platz.")
    for ((id,waren) in plan.ueberschuesse) {
        val ort = k.bau(id)
        val lager = k.lager(ort.besitzer,ort.id)
        val oeffnen: @Composable ()->Unit = {
            if (lager.size>1) {
                Auswahl("Lager öffnen",lager,null,{ "${it.titel()} · ${it.lager.values.sum()}/${it.platz}" },lagerOeffnen)
            } else Nebentaste("Lager öffnen") { lagerOeffnen(ort) }
        }
        val inhalt: @Composable ()->Unit = {
            Spieltext("Lagernetz · ${ort.titel()}",style=MaterialTheme.typography.titleSmall)
            Spieltext("Kein Platz für ${waren.mengen()}",color=MaterialTheme.colorScheme.error)
        }
        if (imPlan) Planeintrag(aktionen={ oeffnen() }) { inhalt() }
        else {
            inhalt()
            oeffnen()
        }
    }
}

@Composable
internal fun KapitelPlan(z: SpielZustand, s: Spieler, plan: KapitelZugplan, fehler: String,
                         senden: (Auftrag)->Unit, zeigen: (KartenOrt)->Unit = {},
                         ereignisZeigen: (KartenOrt)->Unit = zeigen, lagerOeffnen: (Bau)->Unit) {
    val k = requireNotNull(z.kapitel)
    val reich = k.reiche.getValue(s.id)
    val eigene = k.von(s.id)
    val orte = eigene.filter { it.ecke!=null }
    val kosten = plan.standortkosten.ifEmpty { k.standortkosten(s.id,marktpreise=z.marktpreise,welt=z.karte) }
    val baukosten = remember(k,s.id) { PlanBaukosten(k,s.id) }
    val posten=remember(z,s.id) { z.planposten(s.id) }
    val bau=posten.filter { it.auftrag.istBauplan }
    LazyColumn(Modifier.fillMaxWidth().testTag("kapitel-zugplan"),contentPadding=PaddingValues(10.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if (plan.ueberschuesse.isNotEmpty()) item("versorgungsueberschuss") {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Versorgungsueberschuss(plan,k,imPlan=true,lagerOeffnen=lagerOeffnen)
                }
            }
        }
        val eingang=if (plan.hinweis==null) plan.lagerNachPlan else eigene
        for (ort in eingang.filter { it.wareneingang.isNotEmpty() }) item("eingang-${ort.id}") {
            val bau=k.bau(ort.id)
            OutlinedCard(onClick={ lagerOeffnen(bau) }) {
                for ((neu,posten) in ort.wareneingang.groupBy { it.zug==z.zugStatus?.zugId }) {
                    Planinhalt(Modifier.padding(horizontal=10.dp).heightIn(min=48.dp)) {
                        Spieltext("Wareneingang · ${bau.titel()}",style=MaterialTheme.typography.titleSmall)
                        PlanWaren(posten.map { mapOf(it.ware to it.menge) }.summieren())
                        Text(if (neu) "Bis Ende deines nächsten Zugs einlagern oder verwenden."
                            else "Bis Zugende einlagern oder verwenden.",style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item("bestand") {
            if (fehler.isNotBlank()) Planhinweis(fehler)
            if (plan.hinweis != null) Planhinweis(plan.hinweis.orEmpty())
            else {
                Planinhalt {
                    Text("Am Zugende",style=MaterialTheme.typography.titleMedium)
                    if (plan.bestand.isEmpty()) Text("Lager leer") else PlanWaren(plan.bestand)
                }
                if (z.karte != null && (k.standard == Standard.ROHSTOFF || k.fairnessModus)) {
                    val welt = requireNotNull(z.karte)
                    val rohstoff = k.standard == Standard.ROHSTOFF
                    val risiko = if (rohstoff) k.naturgefahr(welt,s.id,z.rundenzähler,plan.bestand)
                        else k.industrierisiko(welt,s.id,z.rundenzähler)
                    val titel = if (rohstoff) "Katastrophenrisiko am Zugende" else "Höhere Gewalt am Zugende"
                    val wuerfe=k.freieEreignisse(s.id,z.rundenzähler)
                    if (risiko > 0) Planinhalt {
                        Text("$titel · $wuerfe × $risiko %", color=MaterialTheme.colorScheme.error,
                            style=MaterialTheme.typography.labelLarge)
                    }
                    if (k.fairnessModus) {
                        val punkte = reich.expansion.punkte
                        val wert = if (punkte == 1) "1 Punkt" else "$punkte Punkte"
                        val zusatz = k.expansionsrisiko(s.id)
                        val hinweis = when {
                            risiko == 0 -> "In diesem Zug droht kein Zufallsschaden."
                            zusatz == 0 -> "Bis 3 Punkte bleibt das Grundrisiko unverändert."
                            else -> "Grundrisiko ${risiko - zusatz} % + $zusatz Prozentpunkte für Naturkatastrophen"
                        }
                        Planinhalt {
                            Text("Fairness-Modus · $wert in 3 eigenen Zügen", style=MaterialTheme.typography.labelLarge)
                            Text(hinweis, style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (reich.vorgemerkt.isNotEmpty()) Planinhalt {
                    Text("Bereits verplante Erträge",style=MaterialTheme.typography.titleSmall)
                    PlanWaren(reich.vorgemerkt.map { mapOf(it.ware to it.menge) }.summieren(),zahlfarbe=sollFarbe)
                }
            }
        }
        for (v in k.lieferungen.filter { it.auflage.zahler==s.id }) {
            item("friedensrate-${v.id}") {
                val ziel=z.spieler.first { it.id==v.empfaenger }.name
                for (w in v.auflage.posten.keys) {
                    val faellig=v.offen(w,1)
                    if (faellig==0L) continue
                    val n=if (w==Rohstoff.GOLD) plan.goldraten[v.id] else plan.warenraten[v.id]?.get(w)
                    Planinhalt {
                        Text("Friedensvertrag mit $ziel",style=MaterialTheme.typography.titleSmall)
                        Spieltext("Fällig · ${w.liefermenge(faellig)}" + if (n==null) "" else " · Lieferung ${w.liefermenge(n)}")
                        if (n!=null && n<faellig) Spieltext("Rückstand danach · ${w.liefermenge(faellig-n)}",
                            color=MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        for (d in plan.doppelverbindungen) item("doppelt:${d.von}:${d.nach}") {
            Surface(Modifier.fillMaxWidth().testTag("doppelverbindung:${d.von}:${d.nach}"),
                shape=MaterialTheme.shapes.medium,color=Gold.copy(alpha=.22f),border=BorderStroke(1.dp,Gold)) {
                Planinhalt(Modifier.padding(horizontal=10.dp)) {
                    Text("⚠ Doppelverbindung",style=MaterialTheme.typography.titleMedium)
                    for (id in listOf(d.von,d.nach)) {
                        if (id==d.nach) Text("↔")
                        val ort = k.bau(id)
                        Spieltext(ort.titel(),Modifier.kartensprung(ort.kartenziel(),zeigen)
                            .padding(vertical=10.dp),style=MaterialTheme.typography.titleSmall)
                    }
                    Spieltext("Kutsche ${d.kutsche} und Segelboot ${d.segelboot}",
                        style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
        stickyHeader("spaltenkopf") { PlanSpaltenkopf() }
        item("fixkosten") {
            PlanZeile("Fixkosten",Zeichen.Pruefen,kosten.values.map { it.bedarf }.summieren(),orte.count { !it.imBau },
                warnung=plan.engpaesse.isNotEmpty()) {
                for (ort in orte) key(ort.id) {
                    PlanStandort(ort,kosten.getValue(ort.id),k,plan,zeigen)
                    HorizontalDivider()
                }
                for (l in plan.engpaesse) {
                    Planinhalt {
                        Spieltext(l.reichweite(z.rundenzähler+1),style=MaterialTheme.typography.bodySmall)
                        for (id in l.standorte) {
                            val ort=k.bau(id)
                            Text(ort.titel(),Modifier.kartensprung(ort.kartenziel(),zeigen).padding(10.dp),
                                style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        item("bauplaene") {
            val pausen = reich.pausierteBauten
            PlanZeile("Baupläne",Zeichen.Bauen,baukosten.bauplaene,bau.size+pausen.size,vorschau={
                if (pausen.isNotEmpty()) Text("${pausen.size} pausiert",style=MaterialTheme.typography.labelLarge)
            }) { kompakt ->
                if (fehler.isNotBlank()) Planhinweis(fehler)
                for ((index,p) in bau.withIndex()) {
                    val a=p.auftrag
                    Planeintrag(Modifier.testTag("bauplan-$index").kartensprung(a.kartenziel(k),zeigen),aktionen={
                        if (p.schritt!=null) {
                            Planaenderung(z,p,PLAN_PAUSIEREN,kompakt,"bau-pausieren-$index",senden)
                        }
                        Planaenderung(z,p,PLAN_ENTFERNEN,kompakt,"bau-entfernen-$index",senden)
                    }) {
                        val b = if (a.vorgang==BAU) eigene.find { it.feld==a.feld && it.ecke==a.ecke }
                            else eigene.find { it.id==a.id }
                        if (a.schienenpfad!=null || a.vorgang==SCHIENEN) Symbol(Zeichen.Schienen,24.dp)
                        else if (b!=null) b.PlanBild(if (kompakt) 32.dp else 40.dp) else Symbol(Zeichen.Bauen,24.dp)
                        Text(a.beleg(k,s.id),style=MaterialTheme.typography.titleSmall)
                    }
                }
                if (bau.isNotEmpty() && pausen.isNotEmpty()) HorizontalDivider()
                for ((index,a) in pausen.withIndex()) {
                    Planeintrag(Modifier.testTag("pausiert-$index").kartensprung(a.kartenziel(k),zeigen),aktionen={
                        BauFortsetzen(z,index,kompakt,senden)
                        Planaenderung(z,Planposten(a,index),PLAN_STREICHEN,kompakt,"bau-streichen-$index",senden)
                    }) {
                        Symbol(Zeichen.Pause,18.dp)
                        Spieltext(a.beleg(k,s.id,pausiert=true),style=MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        for (art in listOf(ProduktionsArt.ABBAU,ProduktionsArt.VERARBEITUNG)) {
            val abbau = art==ProduktionsArt.ABBAU
            val titel = if (abbau) "Erträge" else "Verarbeitung"
            val betriebe = eigene.filter { it.typ.produktionsArt==art }
            val ertrag = betriebe.flatMap { plan.rezepte[it.id].orEmpty() }.map { it.ertrag }.summieren()
            val verbrauch = plan.betriebsverbrauch(betriebe)
            item(titel) {
                PlanZeile(titel,if (abbau) Zeichen.Lager else Zeichen.Ebenen,verbrauch,betriebe.size,
                    haben=ertrag) { kompakt ->
                    for (b in betriebe) key(b.id) {
                        PlanBetrieb(b,z,k,plan,reich,kompakt,senden,lagerOeffnen,zeigen)
                    }
                }
            }
        }
        val betrieb=posten.filter { it.auftrag.vorgang.betriebseinstellung }
        if (betrieb.isNotEmpty()) item("betriebsauftraege") {
            PlanZeile("Betriebsaufträge",Zeichen.Ebenen,emptyMap(),betrieb.size) { kompakt ->
                for ((i,p) in betrieb.withIndex()) {
                    Planeintrag(Modifier.kartensprung(p.auftrag.kartenziel(k),zeigen),aktionen={
                        Planaenderung(z,p,PLAN_ENTFERNEN,kompakt,"betrieb-entfernen-$i",senden)
                    }) { Spieltext(p.auftrag.plantext(z),style=MaterialTheme.typography.titleSmall) }
                }
            }
        }
        val kooperation=posten.filterNot { it.auftrag.istBauplan || it.auftrag.militaerisch || it.auftrag.vorgang.betriebseinstellung }
        val militaer=posten.filter { it.auftrag.militaerisch }
        if (kooperation.isNotEmpty()) item("kooperation") {
            Buchungsgruppe(z,kooperation,false,zeigen,senden,fehler)
        }
        if (militaer.isNotEmpty()) item("konfrontation") {
            Buchungsgruppe(z,militaer,true,zeigen,senden,fehler)
        }
        item("ereignisse") {
            Zugereignisse(z,s.id,plan,senden,ereignisZeigen,zeigen,lagerOeffnen,baukosten)
        }
        item("saldo") { Saldozeile(plan.saldo(),k.standard) }
    }
}

@Composable
private fun PlanBetrieb(b: Bau, z: SpielZustand, k: Kapitelstand, plan: KapitelZugplan,
                        reich: Reich, kompakt: Boolean, senden: (Auftrag)->Unit, lagerOeffnen: (Bau)->Unit, zeigen: (KartenOrt)->Unit) {
    val laeufe = plan.rezepte[b.id].orEmpty()
    val manuell = reich.manuell[b.id]
    val max = k.laufzahl(b)
    val ziel = k.zugang(b)
    val versorgung = ziel?.let { k.versorgungsstatus(b,it,plan) }
    val grund = when {
        b.forstunfallRunde!=null -> "Kein Ertrag bis zum Neubau"
        b.zerstoert -> "Kein Ertrag bis zur Reparatur"
        b.werksausfall -> "Werksausfall bis zum Zugende"
        k.goldfeld(b)?.erschoepft==true -> "Förderung beendet"
        b.typ==BauteilTyp.GOLDMINE && ziel==null -> k.ringstatus(b,plan,z.zugStatus?.zugId)
        b.imBau -> "Ertrag ab der nächsten Runde"
        b.pausiert -> "Pausiert"
        ziel==null -> "Kein Anschluss"
        versorgung!=null -> versorgung
        b.erobert==z.zugStatus?.zugId -> "Ab nächstem Zug"
        manuell!=null && laeufe.size<manuell.size -> "${laeufe.size}/${manuell.size} geplant"
        else -> "${laeufe.size}/$max"
    }
    ElevatedCard(Modifier.fillMaxWidth().testTag("betrieb-${b.id}").kartensprung(b.kartenziel(),zeigen)) {
        Planeintrag(Modifier.padding(horizontal=8.dp),aktionen={
            if (b.zerstoert) Plantaste(if (b.forstunfallRunde!=null) "Neubau" else "Reparatur",Zeichen.Bauen,kompakt) {
                lagerOeffnen(b)
            } else if (!b.imBau && !b.werksausfall && k.goldfeld(b)?.erschoepft!=true)
                Plantaste(if (b.pausiert) "Start" else "Pause",if (b.pausiert) Zeichen.Start else Zeichen.Pause,kompakt) {
                    senden(Auftrag(PAUSE,b.id))
                }
        }) {
            b.PlanBild()
            Text(b.titel(),style=MaterialTheme.typography.titleSmall)
            Spieltext(grund,style=MaterialTheme.typography.bodySmall)
            k.foerderdauer(b)?.let { Spieltext(it,style=MaterialTheme.typography.bodySmall) }
            if (b.typ==BauteilTyp.GOLDMINE && (b.grubengold>0 || ziel==null)) Grubenbestand(b,plan)
            if (b.typ.produktionsArt==ProduktionsArt.VERARBEITUNG && !b.zerstoert && !b.imBau && !b.werksausfall && !b.pausiert) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    FilterChip(manuell==null,{ senden(Auftrag(if(manuell==null) AUTO_AUS else AUTO_AN,b.id)) },{ Text("Auto") })
                    for (rezept in b.typ.rezepte) OutlinedButton({
                        senden(Auftrag(VERARBEITEN,b.id,geben=rezept.zutat))
                    },enabled=manuell.orEmpty().size<max,contentPadding=PaddingValues(horizontal=10.dp)) {
                        Symbol(Zeichen.Neu,16.dp)
                        PlanWaren(rezept.verbrauch)
                        Symbol(Zeichen.Pfeil,18.dp)
                        PlanWaren(rezept.ertrag)
                    }
                    if (!manuell.isNullOrEmpty()) TextButton({ senden(Auftrag(LAUF_ZURUECK,b.id)) }) {
                        Symbol(Zeichen.Zurueck,18.dp)
                        Text("1 Lauf")
                    }
                }
            }
        }
        if (laeufe.isNotEmpty() || b.id in plan.diesel) {
            Betriebssummen(plan.betriebsverbrauch(listOf(b)),laeufe.map { it.ertrag }.summieren())
        }
    }
}
