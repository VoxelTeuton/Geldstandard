package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.schnittstelle.theme.Elfenbein
import de.teutonstudio.zentralbank.schnittstelle.theme.Gold
import de.teutonstudio.zentralbank.schnittstelle.theme.Tannengruen
import de.teutonstudio.zentralbank.spielbrett.Spielbrett3DModell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class Reichsseite(val titel: String) {
    KARTE("Ertragsringe"), MILITAERLAGE("Militärlage"), UEBERSICHT("Übersicht"), GEBAEUDE("Gebäude"),
    VERKEHR("Verkehr"), TRUPPEN("Truppen"), DIPLOMATIE("Diplomatie")
}

@Composable
internal fun Reichsansicht(
    z: SpielZustand, s: Spieler, plan: KapitelZugplan?, aktiv: Boolean, start: Reichsseite,
    fehler: String, loeschen: ()->Unit, senden: (Auftrag)->Unit, allein: (() -> Unit)?,
    schliessen: ()->Unit, zeigen: (KartenOrt)->Unit, verwalten: (Bau)->Unit,
    angreifen: (Angriff)->Unit, aufstellen: (Bau,Fahrzeug)->Unit, bewegen: (Truppe)->Unit,
    brett: Spielbrett3DModell? = null,
) {
    val k=requireNotNull(z.kapitel)
    val reich=k.reiche[s.id]
    var seite by rememberSaveable(s.id.wert,z.zugStatus?.zugId,start,z.ergebnis) {
        mutableStateOf(start)
    }
    val seiten=Reichsseite.entries.filter { reich!=null || it==Reichsseite.UEBERSICHT || it==Reichsseite.KARTE }
    val aktuell=seite.takeIf { it in seiten } ?: Reichsseite.UEBERSICHT
    val lage = if (reich!=null && (k.kriege.isNotEmpty() || k.schutzbuendnisse.isNotEmpty())) key(s.id) {
        produceState<Reichslage?>(null,z) {
            value = null
            value = withContext(Dispatchers.Default) { z.reichslage(s.id,brett) }
        }.value
    } else Reichslage()
    val kartenstand=LocalSpielleisten.current?.seiten?.zustand ?: rememberSaveableStateHolder()
    SpielVollbildDialog("Reich · ${s.name}",schliessen,hauptseite=true,reiter={
        PrimaryScrollableTabRow(selectedTabIndex=seiten.indexOf(aktuell),edgePadding=0.dp,
            containerColor=Tannengruen,contentColor=Gold) {
            for (tab in seiten) Tab(selected=tab==aktuell,onClick={ loeschen(); seite=tab },
                modifier=Modifier.testTag("reich-${tab.name}"),unselectedContentColor=Elfenbein,
                text={ Text(if (tab==Reichsseite.UEBERSICHT && z.ergebnis!=null) "Spiel beendet" else tab.titel) })
        }
    }) {
        key(aktuell) {
            Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
                if (aktuell==Reichsseite.MILITAERLAGE) {
                    if (lage==null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else Reichsfronten(z,lage,zeigen)
                    return@Column
                }
                if (lage!=null && (lage.imKrieg || lage.partner.isNotEmpty()) &&
                    aktuell in listOf(Reichsseite.KARTE,Reichsseite.UEBERSICHT,Reichsseite.TRUPPEN)) {
                    Lageleiste(lage) { loeschen(); seite=Reichsseite.MILITAERLAGE }
                }
                if (aktuell==Reichsseite.KARTE) {
                    kartenstand.SaveableStateProvider("reichskarte") {
                        Reichsvorschau(z,s.id,plan,verwalten,zeigen)
                    }
                    return@Column
                }
                if (fehler.isNotBlank()) Spieltext(fehler,Modifier.padding(8.dp),color=MaterialTheme.colorScheme.error)
                if (aktuell==Reichsseite.GEBAEUDE) {
                    Reichsgebaeude(z,s.id,verwalten)
                    return@Column
                }
                Column(Modifier.widthIn(max=820.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    when (aktuell) {
                        Reichsseite.KARTE, Reichsseite.MILITAERLAGE, Reichsseite.GEBAEUDE -> Unit
                        Reichsseite.UEBERSICHT -> {
                            z.ergebnis?.let { ergebnis ->
                                val name=z.spieler.find { it.id==ergebnis.gewinner }?.name
                                Text(if (name==null) "Kein Gewinner" else "Sieg · $name",style=MaterialTheme.typography.headlineSmall)
                                if (allein!=null && ergebnis.gewinner!=null) {
                                    Text("Du spielst allein im aktuellen Kapitel weiter. Ein Kapitelwechsel ist nicht mehr möglich.")
                                    Button(allein) { Text("Noch eine Runde") }
                                }
                                HorizontalDivider()
                            }
                            if (reich!=null) Reichsuebersicht(z,s,reich,aktiv,senden)
                            else Text("Kein aktives Reich.")
                        }
                        Reichsseite.VERKEHR -> KapitelVerkehr(z,s.id,aktiv,senden)
                        Reichsseite.TRUPPEN -> KapitelTruppen(z,s.id,aktiv,angreifen,aufstellen,bewegen)
                        Reichsseite.DIPLOMATIE -> Reichsbeziehungen(z,s.id,aktiv,senden)
                    }
                }
            }
        }
    }
}

@Composable
private fun Reichsgebaeude(z: SpielZustand, ich: SpielerId, verwalten: (Bau)->Unit) {
    val k=requireNotNull(z.kapitel)
    val eigene=k.von(ich)
    LazyColumn(Modifier.widthIn(max=820.dp).fillMaxSize(),contentPadding=PaddingValues(12.dp),
        verticalArrangement=Arrangement.spacedBy(6.dp)) {
        if (eigene.isEmpty()) item { Text("Noch keine eigenen Gebäude.") }
        items(eigene,key={ it.id }) { b ->
            OutlinedCard(onClick={ verwalten(b) },modifier=Modifier.fillMaxWidth().testTag("reich-bau-${b.id}")) {
                Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    b.PlanBild()
                    Column(Modifier.weight(1f)) {
                        Text(b.titel(),style=MaterialTheme.typography.titleMedium)
                        val lage=b.ecke?.let { "Ecke ${it.x}, ${it.y}" } ?: b.feld?.let { feld ->
                            val boden=z.karte?.let {
                                if (k.goldErschoepft(feld)) "Goldvorkommen erschöpft"
                                else it.vorkommenAn(feld)?.anzeigeName ?: it.landNachPosition[feld]?.name
                            }
                            listOfNotNull("Feld ${feld.zeile}, ${feld.spalte}",boden,k.zugang(b)?.titel() ?: "Ohne Anschluss").joinToString(" · ")
                        }.orEmpty()
                        Text(if (b.modern) "Modernisiert" else "Historisch",style=MaterialTheme.typography.labelMedium)
                        Spieltext(lage + if (b.platz>0) " · Lager ${b.lager.values.sum()}/${b.platz}" else "")
                        if (b.wareneingang.isNotEmpty()) Wareneingang(b)
                    }
                    Text("Verwalten ›",style=MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun KapitelVerkehr(z: SpielZustand,s: SpielerId,aktiv: Boolean,senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    val eigene=k.von(s)
    val r=k.reiche.getValue(s)
    val alt=k.standard==ROHSTOFF
    val partnerziele=k.handelsziele(s)
    fun titel(ziel: Fahrtziel): String {
        if (ziel.besitzer==s) return ziel.titel()
        val name=z.spieler.first { it.id==ziel.besitzer }.name
        return "$name · ${ziel.titel()}"
    }
    val ritter=if (alt) k.truppen.filter { it.besitzer==s && it.mittel==Fahrzeug.RITTER } else emptyList()
    val orte=eigene.filter { it.ecke!=null && !it.zerstoert && (alt || it.modern) }+
        ritter.filter { it.id in k.handelsbruecken }
    Text("Freier Fuhrpark",style=MaterialTheme.typography.titleMedium)
    val mittel=if (alt) listOf(Fahrzeug.KUTSCHE,Fahrzeug.SEGELBOOT) else listOf(Fahrzeug.LKW,Fahrzeug.FRACHTER)
    for (f in mittel) {
        val titel="${r.frei[f] ?: 0} × ${f.verkehrsname}"
        if (aktiv) OutlinedButton({ senden(Auftrag(FUHRPARK,fahrzeug=f)) }) {
            Spieltext("$titel · Bauen für ${f.fuhrparkkosten.mengen()}")
        } else Text(titel)
    }
    if (r.offen.isNotEmpty()) Spieltext("Zuerst auf Lkw umstellen · "+eigene.filter { it.id in r.offen }.joinToString { it.titel() })
    if (aktiv && !alt) Text("Im Gebäudering kannst du unter „Fuhrpark“ ein Fahrzeug wählen und das Ziel direkt auf der Karte antippen.")
    if (aktiv && orte.isNotEmpty()) {
        if (partnerziele.isNotEmpty()) Spieltext("Wähle als Ziel einen Handelspartner. Beide angeschlossenen Standorte sparen Fixkosten.")
        var von by remember { mutableIntStateOf(orte.first().id) }
        val start=orte.firstOrNull { it.id==von } ?: orte.first()
        Auswahl("Von",orte,start,Fahrtziel::titel,{ von=it.id })
        var nach by remember(start.id) { mutableStateOf<Int?>(null) }
        val standort=k.handelsstandort(start)?.id
        val ziele=eigene.filter { !it.zerstoert && it.id!=start.id && when {
            start is Truppe -> it.id!=standort
            alt -> true
            it.feld!=null -> k.fahrten.none { f -> f.mittel==Fahrzeug.LKW && f.nach==it.id } && k.ringOrt(it)==null
            else -> start is Bau && start.hafen && it.modern && it.hafen
        } } + ritter.filter { it.id!=start.id && k.handelsstandort(it)?.id!=standort } + partnerziele
        val ziel=ziele.find { it.id==nach }
        Auswahl("Nach",ziele,ziel,::titel,{ nach=it.id })
        if (ziel!=null) {
            val see=start is Bau && start.hafen && ziel is Bau && ziel.hafen
            if (!alt && ziel.besitzer!=s && start is Bau && k.schienenstart(start)) {
                val plan=remember(z,start,ziel) { runCatching { z.schienenplan(start.id,requireNotNull(ziel.ecke)) } }
                plan.getOrNull()?.let { strecke ->
                    Button({ senden(strecke.auftrag) }) {
                        Spieltext("Handelslinie bauen · ${strecke.neu} Bretter und ${strecke.neu} Stahl")
                    }
                }
                plan.exceptionOrNull()?.message?.let { Spieltext(it) }
            }
            for (f in mittel.filter { when (it) {
                Fahrzeug.SEGELBOOT, Fahrzeug.FRACHTER -> see
                Fahrzeug.LKW -> ziel.feld!=null
                else -> true
            } }) Button({ senden(Auftrag(VERBINDEN,start.id,ziel.id,fahrzeug=f)) },
                enabled=(r.frei[f] ?: 0)>0) { Text("Mit ${f.verkehrsname} verbinden") }
        }
    }
    HorizontalDivider()
    Text("Verbindungen",style=MaterialTheme.typography.titleMedium)
    for (f in k.fahrten) {
        val ab=k.fahrtziel(f.von) ?: continue
        val bis=k.fahrtziel(f.nach) ?: continue
        if (ab.besitzer!=s && bis.besitzer!=s) continue
        val handel=ab.besitzer!=bis.besitzer
        val art=if (handel) "Handelslinie · " else ""
        Spieltext("$art${f.mittel.verkehrsname} · ${titel(ab)} → ${titel(bis)}")
        if (aktiv && alt && handel) {
            val ort=if (ab.besitzer==s) ab else bis
            val ende=if (f.mittel==Fahrzeug.KUTSCHE) KUTSCHENFAHRT_BEENDEN else SEGELFAHRT_BEENDEN
            TextButton({ senden(Auftrag(ende,ort.id,requireNotNull(f.gegenstelle(ort.id)))) }) {
                Text("Handelslinie lösen")
            }
        }
    }
}

@Composable
private fun KapitelTruppen(z: SpielZustand,s: SpielerId,aktiv: Boolean,angreifen: (Angriff)->Unit,
                            aufstellen: (Bau,Fahrzeug)->Unit, bewegen: (Truppe)->Unit) {
    val k=requireNotNull(z.kapitel)
    val orte=k.von(s).filter { k.truppentypenAm(it).isNotEmpty() }
    var id by remember { mutableStateOf<Int?>(null) }
    val ort=orte.firstOrNull { it.id==id } ?: orte.firstOrNull()
    if(k.standard==Standard.ROHSTOFF && !k.gold.entdeckt) {
        Spieltext("Berittene Ritter benötigen die Entdeckung von Eisen.")
    }
    if (k.standard==Standard.ROHSTOFF)
        Spieltext("Der Pyromane zieht für 1 Nahrung je Kante. Er kann einmal einen unbewachten Betrieb ohne Kriegserklärung in Brand setzen.")
    else Spieltext("Der Pyromane setzt bis zu sechs unbewachte fremde Gebäude an seiner Ecke in Brand. Kriegsschiffe fahren für 1 Schweröl je Seekante.")
    if (Fahrzeug.RITTER in k.truppentypen)
        Spieltext("Ein Ritter schützt bis zu sechs eigene Gebäude an seiner Ecke. Verbinde ihn per Kutsche mit dem Marktplatz. Über „Kutschen“ am Ritter erreichst du einen zweiten Marktplatz, weitere Ritter und Betriebe.")
    if(aktiv && ort!=null) {
        Auswahl("Aufstellen",orte,ort,Bau::titel,{ id=it.id })
        for (typ in k.truppentypenAm(ort)) Button({ aufstellen(ort,typ) },Modifier.testTag("rekrutieren-${typ.name}")) {
            Spieltext(typ.truppenname)
            Spacer(Modifier.width(8.dp))
            PlanWaren(typ.truppenkosten)
        }
    } else if (aktiv) Text("Keine eigenen Standorte zum Rekrutieren.")
    HorizontalDivider()
    Text("Eigene Truppen",style=MaterialTheme.typography.titleMedium)
    for(t in k.truppen.filter { it.besitzer==s }) {
        Spieltext("${t.titel()} · ${t.ecke.x}, ${t.ecke.y}")
        if (t.mittel==Fahrzeug.RITTER) {
            val felder = k.bewachteFelder(t)
            Spieltext("Bewacht · ${felder.size} von 6 Gebäuden")
            if (felder.isNotEmpty()) Spieltext(felder.joinToString { it.titel() },style=MaterialTheme.typography.bodySmall)
        }
        t.belagert?.let {
            val dauer = if (t.rest==1) "1 Runde" else "${t.rest} Runden"
            Spieltext("Belagerung · ${k.bau(it).titel()} · noch $dauer")
        }
        if (!aktiv) continue
        if (t.id in k.handelsbruecken) Text("Handelsbrücke · Beim Marsch entfallen die angeschlossenen Fahrten.")
        OutlinedButton({ bewegen(t) }) { Text("Bewegen") }
        val angriffe = remember(z,t) {
            k.angriffsoptionen(t,z.rundenzähler).mapNotNull { (b,art) -> z.angriff(b,t,art) }
        }
        for (aktion in angriffe) Button({ angreifen(aktion) }) {
            Spieltext("${aktion.ziel.titel()} ${aktion.titel.lowercase()}")
        }
    }
}

@Composable
private fun Reichsbeziehungen(z: SpielZustand,s: SpielerId,aktiv: Boolean,senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    fun name(id: SpielerId) = z.spieler.first { it.id==id }.name
    val gegner=k.gegner(s)
    Text(if (gegner.isEmpty()) "Im Frieden" else "Im Krieg mit ${gegner.joinToString { name(it) }}",style=MaterialTheme.typography.titleMedium)
    val partner=k.reiche.keys.filter { k.beistand(s,it) }
    if (partner.isNotEmpty()) Text("Verteidigungsbündnisse · ${partner.joinToString { name(it) }}")
    val handel=k.handelspartner(s)
    if (handel.isNotEmpty()) Text("Handelsbündnisse · ${handel.joinToString { name(it) }}")
    for (v in k.lieferungen.filter { it.auflage.zahler==s || it.empfaenger==s }) {
        var offen by remember(v.id) { mutableStateOf(false) }
        OutlinedCard(onClick={ offen=!offen },modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text("Friedensvertrag · ${name(v.auflage.zahler)} → ${name(v.empfaenger)}",style=MaterialTheme.typography.titleMedium)
                if (v.rest>0) Spieltext("Noch ${v.rest} × ${v.auflage.ratentext()}")
                for (w in v.auflage.posten.keys) {
                    if (v.offen(w)>0) Spieltext("${w.liefermenge(v.offen(w))} offen")
                    if (v.rueckstand(w)>0) Spieltext("Davon ${w.liefermenge(v.rueckstand(w))} im Rückstand",color=MaterialTheme.colorScheme.error)
                }
                if (offen) Vertragslast(z,v.auflage,v.empfaenger)
            }
        }
    }
    for (id in k.kriege.filter { it.international }.map { it.a }.distinct()) {
        Text("Allianz gegen ${name(id)} · ${k.allianzGegen(id).joinToString { name(it) }}")
        Text("Kein Anführer, kein Friedensvertrag. Jedes Mitglied muss einzeln besiegt werden.")
    }
    if (aktiv && !z.alleinspiel) {
        HorizontalDivider()
        var sicher by remember { mutableStateOf(false) }
        TextButton({ sicher=true }) { Text("Aufgeben …",color=MaterialTheme.colorScheme.error) }
        if (sicher) AlertDialog(onDismissRequest={ sicher=false },title={ Text("Partie aufgeben?") },
            text={ Text("Du scheidest mit deinem Reich aus der Partie aus.") },
            confirmButton={ Button({ sicher=false; senden(Auftrag(AUFGEBEN)) }) { Text("Endgültig aufgeben") } },
            dismissButton={ Nebentaste("Abbrechen") { sicher=false } })
    }
}

