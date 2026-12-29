package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal data class Ringfahrzeug(val mittel: Fahrzeug, val nummer: Int, val ziel: Fahrtziel? = null, val zuleitung: Boolean = false) {
    val titel get() = "${mittel.bezeichnung} $nummer"
}

private val Fahrzeug.bezeichnung get() = name.lowercase().replaceFirstChar(Char::uppercase)
private val Fahrzeug.bild get() = if (this==SEGELBOOT) R.drawable.katalog_segelboot else R.drawable.katalog_kutsche

internal class Kutschenring(
    val ort: Fahrtziel, val fahrzeuge: List<Ringfahrzeug>,
    val waehlen: (Ringfahrzeug) -> Unit, val details: () -> Unit, val senden: (Auftrag) -> Unit,
    val einheiten: List<Fahrzeug> = emptyList(),
    val aufstellen: (Fahrzeug) -> Unit = {},
    val umziehen: () -> Unit = {},
    val lager: (() -> Unit)? = null,
)

private enum class Kategorie { BAUEN, KUTSCHEN, SEGELBOOTE }

private data class Taste(
    val tag: String, val titel: String, val bild: Int? = null, val symbol: Zeichen? = null,
    val zusatz: String? = null, val kurz: String? = null,
    val kosten: Map<Rohstoff,Int> = emptyMap(), val aktiv: Boolean = true,
    val klick: () -> Unit,
)

@Composable
internal fun Truppenring(
    anker: Offset, rand: PaddingValues, figur: Truppe, anzahl: Int,
    bewegen: () -> Unit, kutschen: (() -> Unit)?, schliessen: () -> Unit,
) {
    val titel=if (figur.mittel==Fahrzeug.RITTER) "${anzahl.coerceAtLeast(1)} Ritter" else "${figur.name} № ${figur.id}"
    val tasten=buildList {
        add(Taste("truppe-bewegen","Bewegen",figur.mittel.truppenbild,Zeichen.Pfeil,
            zusatz=if (figur.mittel==Fahrzeug.RITTER) titel else "№ ${figur.id}",klick=bewegen))
        if (kutschen!=null) add(Taste("ritter-kutschen","Kutschen",KUTSCHE.bild,klick=kutschen))
    }
    Aktionsring(anker,rand,tasten.size,"truppenring",mitte={
        RingZurueck(it,"$titel schließen",schliessen)
    }) { index,platz,gross -> tasten[index].Zeichnen(platz,gross) }
}

private fun Kutschenring.hauptmenue(ort: Bau, oeffnen: (Kategorie)->Unit) = buildList {
    fun flotte(mittel: Fahrzeug, gruppe: Kategorie, titel: String) {
        val liste = fahrzeuge.filter { it.mittel==mittel }
        val frei = liste.count { it.ziel==null }
        add(Taste("markt-${gruppe.name.lowercase()}",titel,mittel.bild,zusatz="$frei von ${liste.size} frei",
            kurz="$frei/${liste.size}",aktiv=liste.isNotEmpty()) { oeffnen(gruppe) })
    }
    add(Taste("markt-bauen","Bauen",symbol=Zeichen.Neu) { oeffnen(Kategorie.BAUEN) })
    if (lager!=null) {
        val bestand="${ort.lager.values.sum()}/${ort.platz}"
        add(Taste("markt-lager","Lager",symbol=Zeichen.Lager,zusatz=bestand,kurz=bestand,klick=lager))
    }
    flotte(KUTSCHE,Kategorie.KUTSCHEN,"Kutschen")
    if (ort.hafen) flotte(SEGELBOOT,Kategorie.SEGELBOOTE,"Segelboote")
    if (ort.typ==BauteilTyp.BAHNHOF)
        add(Taste("markt-ausbau","Zum Großmarktplatz",R.drawable.katalog_grossmarktplatz,kosten=holzbau) {
            senden(Auftrag(AUSBAU,ort.id))
        })
    add(Taste("markt-umzug","Umziehen",symbol=Zeichen.Pfeil,kosten=ort.umzugskosten,klick=umziehen))
    add(Taste("markt-abriss","Abreißen",symbol=Zeichen.Abriss) { senden(Auftrag(ABRISS,ort.id,bau=ort.typ)) })
}

private fun Kutschenring.fahrzeugBauen(typ: Fahrzeug) =
    Taste("${typ.name.lowercase()}-bauen","${typ.bezeichnung} bauen",typ.bild,Zeichen.Neu,kosten=typ.fuhrparkkosten) {
        senden(Auftrag(FUHRPARK,fahrzeug=typ))
    }

private fun Kutschenring.baumenue() = buildList {
    add(fahrzeugBauen(KUTSCHE))
    if (ort is Bau && ort.hafen) add(fahrzeugBauen(SEGELBOOT))
    for (typ in einheiten) add(Taste("rekrutieren-${typ.name}",typ.truppenname,typ.truppenbild,Zeichen.Neu,
        kosten=typ.truppenkosten) { aufstellen(typ) })
}

private fun Kutschenring.flotte(mittel: Fahrzeug, anzeigen: (Ringfahrzeug)->Unit) =
    fahrzeuge.filter { it.mittel==mittel }.map { f ->
        val ziel = f.ziel
        val art = mittel.name.lowercase()
        if (ziel==null) Taste("$art:${f.nummer}",f.titel,mittel.bild,zusatz="Frei",kurz="№ ${f.nummer}") { waehlen(f) }
        else Taste("fahrt:${ziel.id}:$art",f.titel,mittel.bild,zusatz="↔ ${ziel.name} ${ziel.id}",kurz="↔ ${ziel.id}") {
            anzeigen(f)
        }
    }

@Composable
internal fun Kutschenring.Zeichnen(anker: Offset, rand: PaddingValues) {
    var gruppe by remember(ort.id) { mutableStateOf<Kategorie?>(null) }
    BackHandler(enabled=gruppe!=null) { gruppe=null }
    var seite by remember(ort.id,gruppe,fahrzeuge) { mutableIntStateOf(0) }
    var auswahl by remember(ort.id,fahrzeuge) { mutableStateOf<Ringfahrzeug?>(null) }
    auswahl?.let { f ->
        val ziel = requireNotNull(f.ziel)
        val schliessen = { auswahl=null }
        AlertDialog(onDismissRequest=schliessen, title={ Spieltext(f.titel) },
            text={
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Spieltext("${ort.name} № ${ort.id} ↔ ${ziel.name} № ${ziel.id}",style=MaterialTheme.typography.titleMedium)
                    Spieltext(if (f.mittel==SEGELBOOT) "Das Segelboot wird sofort wieder frei."
                        else "Die Kutsche wird sofort wieder frei.")
                    if (f.zuleitung) Text("Der Ritter verliert seinen Ring. Alle abhängigen Fahrten enden ebenfalls.")
                    if (ziel.feld!=null) Text("Der Betrieb verliert seinen Anschluss.")
                }
            },
            confirmButton={
                Button(onClick={
                    schliessen()
                    val vorgang = if (f.mittel==SEGELBOOT) SEGELFAHRT_BEENDEN else KUTSCHENFAHRT_BEENDEN
                    senden(Auftrag(vorgang,ort.id,ziel.id))
                },modifier=Modifier.testTag("fahrt-beenden:${ziel.id}:${f.mittel.name.lowercase()}")) { Text("Fahrt beenden") }
            },
            dismissButton={ Nebentaste("Schließen",beiKlick=schliessen) })
    }

    val markt=ort as? Bau
    val tasten = if (markt==null) flotte(KUTSCHE) { auswahl=it } else when (gruppe) {
        null -> hauptmenue(markt) { gruppe=it }
        Kategorie.BAUEN -> baumenue()
        Kategorie.KUTSCHEN -> flotte(KUTSCHE) { auswahl=it }
        Kategorie.SEGELBOOTE -> flotte(SEGELBOOT) { auswahl=it }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val richtung = LocalLayoutDirection.current
        val breite = maxWidth - rand.calculateLeftPadding(richtung) - rand.calculateRightPadding(richtung)
        val hoehe = maxHeight - rand.calculateTopPadding() - rand.calculateBottomPadding()
        // Beim Ritter bleibt der Neubau auch ohne freie Kutsche und auf jeder Seite erreichbar.
        val plaetze = if (breite>=480.dp && hoehe>=440.dp) 8 else 6
        val platz = if (markt==null) plaetze-1 else plaetze
        val proSeite = if (tasten.size>platz) platz-1 else platz
        val seiten = ((tasten.size+proSeite-1)/proSeite).coerceAtLeast(1)
        val aktuell = seite.coerceAtMost(seiten-1)
        val sichtbar = tasten.drop(aktuell*proSeite).take(proSeite).toMutableList()
        if (markt==null) sichtbar.add(0,fahrzeugBauen(KUTSCHE))
        if (seiten>1) sichtbar.add(Taste("kutschen-weiter","Mehr · ${aktuell+1}/$seiten",symbol=Zeichen.Weiter) {
            seite=(aktuell+1)%seiten
        })
        Aktionsring(anker,rand,sichtbar.size,"kutschenring",unten=56.dp,mitte={ mitte ->
            if (markt==null) RingZurueck(mitte,"Zurück zum Ritter",details)
            else if (gruppe!=null) RingZurueck(mitte.testTag("markt-zurueck"),"Zurück zum Standort") { gruppe=null }
            else Surface(onClick=details,modifier=mitte.testTag("markt-details"),
                color=Gold,contentColor=Tinte,shape=CircleShape,shadowElevation=4.dp) {
                val bild = when {
                    markt.hafen -> R.drawable.katalog_steg
                    markt.gross -> R.drawable.katalog_grossmarktplatz
                    else -> R.drawable.katalog_marktplatz
                }
                Box(contentAlignment=Alignment.Center) { Image(painterResource(bild),"${ort.name} verwalten",Modifier.size(32.dp)) }
            }
        }) { index, position, gross ->
            sichtbar[index].Zeichnen(position,gross)
        }
    }
}

@Composable
private fun Taste.Zeichnen(platz: Modifier, gross: Boolean) {
    val beschreibung = listOfNotNull(titel,zusatz).joinToString(" · ")
    RingTaste(platz.testTag(tag).semantics { contentDescription=beschreibung },gross,aktiv,gesperrt=!aktiv,onClick=klick) {
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            val groesse = when {
                gross && kosten.isNotEmpty() -> 26.dp
                gross -> 32.dp
                kosten.isNotEmpty() -> 19.dp
                else -> 24.dp
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                if (bild!=null) Image(painterResource(bild),null,Modifier.size(groesse))
                if (symbol!=null) Symbol(symbol,if (bild==null) groesse else if (gross) 20.dp else 14.dp)
            }
            if (gross) Text(titel,style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,
                textAlign=TextAlign.Center,maxLines=2)
            val info = if (gross) zusatz else kurz
            if (info!=null) Text(info,style=MaterialTheme.typography.labelSmall,color=Gold,
                textAlign=TextAlign.Center,maxLines=if (gross) 2 else 1,overflow=TextOverflow.Ellipsis)
            if (kosten.isNotEmpty()) Ringkosten(kosten,kompakt=!gross)
        }
    }
}
