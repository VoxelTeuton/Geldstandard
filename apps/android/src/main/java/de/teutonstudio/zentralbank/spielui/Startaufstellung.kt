package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import de.teutonstudio.zentralbank.schnittstelle.kategorien.BrettUndKarte
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext

import de.teutonstudio.zentralbank.schnittstelle.theme.blattFarben
import de.teutonstudio.zentralbank.schnittstelle.theme.spielvorschau
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import de.teutonstudio.zentralbank.spielbrett.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Tannengruen
import de.teutonstudio.zentralbank.schnittstelle.theme.Elfenbein
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*

internal data class Startmenue(val auftraege: List<Auftrag>, val hinweis: String?)

internal fun SpielZustand.startmenue(ecke: KartenEcke?, feld: KartenFeld?): Startmenue {
    val id = requireNotNull(aktiverSpieler)
    val markt = requireNotNull(kapitel).von(id).firstOrNull()?.ecke
    val rest = requireNotNull(rundeNullRestbestand).getValue(id)
    if (rest.isEmpty()) return Startmenue(emptyList(), "Alle Gebäude stehen. Bestätige jetzt die Aufstellung.")
    if (markt==null && ecke==null) return Startmenue(emptyList(), "Tippe eine Ecke an, um beide Ertragsringe zu sehen.")
    if (markt!=null && feld==null) return Startmenue(emptyList(), "Tippe ein freies Feld in deinen Ringen an.")
    val kandidaten = if (markt==null) listOf(Auftrag(BAU,bau=BAHNHOF,ecke=ecke))
        else gruendung.filter { it in rest }.map { Auftrag(BAU,bau=it,feld=feld) }
    var fehler: String? = null
    val moeglich = kandidaten.filter { a ->
        runCatching { KapitelRegeln.schritt(this,auftrag(a)) }
            .onFailure { fehler=it.message }.isSuccess
    }
    return Startmenue(moeglich,fehler.takeIf { moeglich.isEmpty() })
}

internal fun SpielZustand.startring(ort: KartenOrt): Bauauswahl {
    val ich = requireNotNull(aktiverSpieler)
    val rest = requireNotNull(rundeNullRestbestand).getValue(ich)
    val menue = startmenue((ort as? KartenOrt.Ecke)?.position,(ort as? KartenOrt.Feld)?.position)
    val zulaessig = menue.auftraege.associateBy { it.bau }
    val optionen = startgebaeude.mapNotNull { typ ->
        val anzahl = rest[typ] ?: return@mapNotNull null
        val auftrag = zulaessig[typ]
        if (auftrag==null && (typ==BAHNHOF || BAHNHOF !in rest)) return@mapNotNull null
        val werkzeug = SpielKartenWerkzeug.entries.first { it.startBauteil==typ }
        Bauoption(werkzeug,start=Startbau(Bau(0,ich,typ).name,anzahl,auftrag))
    }
    return Bauauswahl(optionen,hinweis=menue.hinweis)
}

@Composable
internal fun Startaufstellung(
    z: SpielZustand, ich: SpielerId, aktiv: Boolean, grund: Spielbrett3DModell,
    fehler: String, senden: (Auftrag)->Unit, verlassen: ()->Unit,
    wechseln: List<String>, wechsel: (String)->Unit,
    botMenue: (@Composable (schliessen: () -> Unit) -> Unit)? = null,
    netzZug: NetzwerkZug? = null,
    rueckblick: de.teutonstudio.zentralbank.fachlogik.ablauf.Rundenrueckblick? = null,
) {
    val kameras = rememberPartieKameras()
    val kamera = kameras.aktiv
    val zeigen = rememberPlankamera(kamera, grund.hexagon, requireNotNull(z.zugStatus).zugId)
    Rundenwechsel(rueckblick, aktiv && (netzZug==null || netzZug.eigenerZug), lokal=netzZug==null, zeigen=zeigen)
    val drehung = rememberKartenDrehung(kamera)
    val kartenleiste = remember(drehung) { Kartenleiste(drehung) }
    var bots by remember { mutableStateOf(false) }
    var buecher by rememberSaveable { mutableStateOf(false) }
    if (buecher) BuecherDialog(startPrimitiv=true) { buecher=false }
    if (bots && botMenue!=null) {
        AlertDialog(onDismissRequest={ bots=false }, confirmButton={
            TextButton({ bots=false }) { Text("Schließen") }
        }, text={
            CompositionLocalProvider(LocalPartieKamera provides kamera) { botMenue { bots=false } }
        })
    }
    val eigene = requireNotNull(z.kapitel).von(ich)
    val markt = eigene.firstOrNull()?.ecke
    val empfehlungen by produceState(emptyList<KartenOrt.Ecke>(),z,aktiv) {
        value = if (aktiv && markt==null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            z.standortempfehlungen().map { KartenOrt.Ecke(it) }
        } else emptyList()
    }
    val bewertung = remember(z,ich) { z.standortbewertung(ich) }
    val fertig = z.rundeNullRestbestand?.get(ich)?.isEmpty()==true
    val bau = remember(ich,z.zugStatus?.zugId,eigene.size) { Bauzustand().apply { oeffnen() } }
    val ort = bau.ort
    val ecke = (ort as? KartenOrt.Ecke)?.position
    val feld = (ort as? KartenOrt.Feld)?.position
    val getroffen = ort?.let { z.kapitel?.treffer(ich,it) }
    val ring = remember(z,ort,aktiv) { if (aktiv && ort!=null && getroffen==null) z.startring(ort) else null }
    val modell = remember(grund,ort,ich) { grund.mitStartauswahl(z,ich,ecke,feld) }
    val ebene = if (getroffen!=null && aktiv) BauEbene(bau,null,true,PaddingValues(0.dp),ortsring={ anker,rand ->
        Ortsring(anker,rand,getroffen.titel(),listOf(getroffen.abrissTaste(senden)),Zeichen.Zurueck,bau::auswahlBeenden,
            info={ Gebaeudeinfo(it,requireNotNull(z.kapitel),getroffen,null,null,bau::auswahlBeenden) })
    }) else BauEbene(bau,ring?.let { BauortPruefung(it,emptySet()) },aktiv,PaddingValues(0.dp)) { start ->
        if (start.auftrag==null) bau.fehler="Baue zuerst den Marktplatz."
        else senden(start.auftrag)
    }
    val hinweis = when {
        !aktiv -> netzZug?.text ?: "Am Zug · ${z.aktiverSpieler?.wert}"
        fehler.isNotBlank() -> fehler
        bau.fehler!=null -> bau.fehler.orEmpty()
        getroffen?.ecke!=null -> "Kutschen stehen ab Runde 1 zur Verfügung."
        fertig -> "Alle sieben Gebäude stehen."
        bewertung?.vollstaendig==false -> "Hier fehlen Bauplätze. Nimm den Marktplatz zurück und wähle eine andere Ecke."
        ring?.hinweis!=null -> ring.hinweis.orEmpty()
        markt==null && ecke==null -> "Tippe eine Ecke für den Marktplatz an."
        markt==null -> "Marktplatz setzen · innen 2×, außen 1×"
        feld==null -> "Tippe ein freies Feld im Ertragsring an."
        markt.ring(feld)==1 -> "Innerer Ring · doppelter Ertrag oder bis zu 2 Läufe"
        else -> "Äußerer Ring · einfacher Ertrag oder 1 Lauf"
    }
    BackHandler { if (bau.ort!=null) bau.auswahlBeenden() else verlassen() }
    Surface(Modifier.fillMaxSize(),color=Tannengruen,contentColor=Elfenbein) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal=10.dp, vertical=4.dp),
                horizontalArrangement=Arrangement.spacedBy(6.dp), verticalAlignment=Alignment.CenterVertically) {
                netzZug?.let { Zuganzeige(it, Modifier.widthIn(max = 220.dp)) }
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement=Arrangement.spacedBy(6.dp), verticalAlignment=Alignment.CenterVertically) {
                    Text("Runde 0 · ${z.spieler.first { it.id==ich }.name} · ${eigene.size}/7",
                        Modifier.widthIn(max=230.dp),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    BrettUndKarte(kameras.draufsicht, waehle=kameras::waehle)
                    TextButton({ buecher=true }) { Text("Bücher",color=Elfenbein) }
                    if (wechseln.size>1) Auswahl("Ansicht",wechseln,ich.wert,{it},wechsel)
                    if (botMenue!=null) TextButton({ bots=true }) { Text("Bots",color=Elfenbein) }
                    TextButton(verlassen) { Text("Speichern & zurück",color=Elfenbein) }
                }
            }
            CompositionLocalProvider(LocalKartenleiste provides kartenleiste,
                LocalEmpfehlungen provides if (aktiv && markt==null && !ebene.ringOffen) empfehlungen else emptyList()) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Spielbrett3D(modell,betrachtungsStatus=kamera,spielernamen=z.spieler.associate { it.id.wert to it.name }, modifier=Modifier.fillMaxSize(),spielDarstellung=true,
                        zeigeErtragsringe=true,bauEbene=ebene,
                        beiBauwerkBeruehrt={ ziel ->
                            val eigen = aktiv && z.kapitel?.treffer(ich,ziel)!=null
                            if (eigen) bau.tippen(ziel,ringOffen=true)
                            eigen
                        },
                        beiStifttaste=if (!aktiv) null else { ziel ->
                            if (z.kapitel?.treffer(ich,ziel)!=null ||
                                !fertig && z.startring(ziel).optionen.any { it.start?.auftrag!=null }) bau.tippen(ziel)
                        },
                        onDreieckBeruehrt={ t ->
                            if (aktiv && !fertig) {
                                val f = t.position.zuKartenFeld()
                                val ziel = if (markt==null) KartenOrt.Ecke(f.ecken()[t.naechsteEcke]) else KartenOrt.Feld(f)
                                bau.tippen(ziel,ebene.ringOffen)
                            }
                        })
                    if (aktiv) {
                        Aufbauhinweise(
                            bewertung, eigene, SpielerPalette[z.spieler.indexOfFirst { it.id==ich }.mod(SpielerPalette.size)],
                            auswahlOffen = ebene.ringOffen || getroffen != null,
                        )
                    }
                    spielvorschau?.Anzeigen("aufbau", Modifier.fillMaxSize()) {
                        mapOf("spieler" to z.spieler.first { it.id==ich }.name, "runde" to "0",
                            "gebaeude" to eigene.size.toString(), "hinweis" to hinweis)
                    }
                }
            }
            Surface(Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.surface) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val zweizeilig = maxWidth < 900.dp
                    val kameratasten: @Composable () -> Unit = {
                        Surface(shape=MaterialTheme.shapes.medium,color=blattFarben.kopf,contentColor=Elfenbein) {
                            Row(Modifier.horizontalScroll(rememberScrollState())) { Kameratasten(drehung) }
                        }
                    }
                    Column(Modifier.padding(horizontal=10.dp, vertical=4.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                        if (zweizeilig) kameratasten()
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Spieltext(hinweis,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                            if (!zweizeilig) kameratasten()
                            if (aktiv && eigene.isNotEmpty()) TextButton({
                                senden(Auftrag(ABRISS,eigene.last().id,bau=eigene.last().typ))
                            }) { Text("Zurück") }
                            if (aktiv && fertig) Button({ senden(Auftrag(ENDE)) }) { Text("Bestätigen") }
                            else if (aktiv && bewertung?.vollstaendig!=false) TextButton({
                                z.startvorschlag()?.let { plan ->
                                    val ziel = if (markt==null) KartenOrt.Ecke(plan.ecke) else KartenOrt.Feld(plan.felder.values.first())
                                    if (grund.hexagon.kugel) kamera.setze(ziel.nahblick(grund.hexagon,kamera.transformation))
                                    bau.tippen(ziel)
                                }
                            }) { Text("Vorschlag") }
                        }
                    }
                }
            }
        }
    }
}

internal fun Standortbewertung.urteil() = when {
    wald==null && lehm==null -> "Wald und Lehm fehlen. Das könnte schwer werden."
    wald==null -> "Kein Wald in Reichweite. Das könnte schwer werden."
    lehm==null -> "Kein Lehm in Reichweite. Das könnte schwer werden."
    !vollstaendig -> "Zu wenig geeignete Felder für die sechs Betriebe."
    wald==1 && lehm==1 -> "Guter Standort. Wald und Lehm liegen im inneren Ring."
    wald==2 && lehm==2 -> "Wald und Lehm liegen außen. Der Aufbau dauert länger."
    wald==2 -> "Wald liegt außen. Du bekommst weniger Holz."
    else -> "Lehm liegt außen. Du bekommst weniger Lehm."
}
