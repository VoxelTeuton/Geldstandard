package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.spielbrett.truppenbild
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import de.teutonstudio.zentralbank.spielbrett.Aktionsring
import de.teutonstudio.zentralbank.spielbrett.RingTaste
import de.teutonstudio.zentralbank.spielbrett.Ringkosten
import de.teutonstudio.zentralbank.spielbrett.RingZurueck
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.spielbrett.foerderdauer
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal data class Ringtaste(
    val text: String, val zeichen: Zeichen, val ware: Rohstoff? = null,
    val aktiv: Boolean = true, val gebaeude: Bau? = null, val truppe: Fahrzeug? = null,
    val kosten: Map<Rohstoff,Int> = emptyMap(), val bild: Int? = null, val klick: () -> Unit,
)

/** Die Mitte folgt der Projektion des Bauwerks. Am Rand bleibt der ganze Ring bedienbar. */
@Composable
internal fun Ortsring(
    anker: Offset, rand: PaddingValues, titel: String, tasten: List<Ringtaste>,
    mitte: Zeichen, beiMitte: () -> Unit, gebaeude: Bau? = null,
    info: (@Composable (Modifier) -> Unit)? = null,
) {
    val dichte = LocalDensity.current
    var seite by remember(titel, tasten.size) { mutableIntStateOf(0) }
    val sichtbar = if (tasten.size <= 4) tasten else {
        val seiten = (tasten.size + 2) / 3
        tasten.drop(seite * 3).take(3) + Ringtaste("Weiter · ${seite+1}/$seiten", Zeichen.Weiter) {
            seite = (seite + 1) % seiten
        }
    }
    val zentrum = Ringtaste(titel, mitte, gebaeude=gebaeude, klick=beiMitte)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val richtung = LocalLayoutDirection.current
        val breite = maxWidth - rand.calculateLeftPadding(richtung) - rand.calculateRightPadding(richtung)
        val hoehe = maxHeight - rand.calculateTopPadding() - rand.calculateBottomPadding()
        // Bankplätze, Bestände und parallele Pfade müssen auch bei wenig Platz lesbar bleiben.
        val brauchtText = mitte == Zeichen.Bauen || tasten.count { it.zeichen == Zeichen.Abriss } > 1
        if (info!=null || mitte == Zeichen.Schliessen || brauchtText && (breite < 400.dp || hoehe < 317.dp || dichte.fontScale > 1.1f)) {
            BeschrifteterOrtsring(anker,rand,zentrum,sichtbar,info)
            return@BoxWithConstraints
        }
        Aktionsring(anker, rand, sichtbar.size, "ortsring", mitVerwaltung = mitte == Zeichen.Bauen, mitte = {
            if (mitte == Zeichen.Bauen) Ringknopf(zentrum, it, true)
            else RingZurueck(it, "$titel schließen", beiMitte)
        }) { index, platz, gross ->
            val taste = sichtbar[index]
            RingTaste(platz.semantics { contentDescription = taste.text }, gross, taste.aktiv, onClick = taste.klick) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (taste.ware != null) WarenBild(taste.ware)
                    else if (taste.truppe!=null) Row(verticalAlignment=Alignment.CenterVertically) {
                        Image(painterResource(taste.truppe.truppenbild),null,Modifier.size(if (gross) 32.dp else 22.dp))
                        Symbol(Zeichen.Neu,if (gross) 20.dp else 14.dp)
                    }
                    else Symbol(taste.zeichen, if (gross && !brauchtText) 32.dp else 24.dp)
                    if (gross) Text(taste.text, style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center)
                    if (taste.truppe!=null) Ringkosten(taste.truppe.truppenkosten,kompakt=!gross)
                    else if (taste.kosten.isNotEmpty()) Ringkosten(taste.kosten,kompakt=true)
                }
            }
        }
    }
}

@Composable
private fun BeschrifteterOrtsring(
    anker: Offset, rand: PaddingValues, zentrum: Ringtaste, sichtbar: List<Ringtaste>,
    info: (@Composable (Modifier) -> Unit)?,
) {
    val dichte = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(rand).testTag("ortsring")) {
        val breite = minOf(maxWidth, 482.dp)
        val hoehe = minOf(maxHeight, if (info!=null) 258.dp else 248.dp)
        val x = (with(dichte) { anker.x.toDp() } - rand.calculateLeftPadding(LocalLayoutDirection.current) - breite/2)
            .coerceIn(0.dp, maxWidth-breite)
        val y = (with(dichte) { anker.y.toDp() } - rand.calculateTopPadding() - hoehe/2)
            .coerceIn(0.dp, maxHeight-hoehe)
        val mitGebaeude = zentrum.gebaeude != null || info!=null
        val eng = mitGebaeude || breite < 416.dp || dichte.fontScale > 1.15f
        val kompakt = hoehe < 200.dp || breite < 300.dp || dichte.fontScale > 1.35f ||
            info!=null && (hoehe<210.dp || dichte.fontScale>1.1f)
        if (kompakt) {
            Column(Modifier.offset(x,y).size(breite,hoehe).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(4.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                if (info!=null) info(Modifier.fillMaxWidth()) else Ringknopf(zentrum, Modifier.fillMaxWidth(), true)
                sichtbar.forEach { Ringknopf(it, Modifier.fillMaxWidth()) }
            }
        } else Box(Modifier.offset(x,y).size(breite,hoehe)) {
            val positionen = when {
                sichtbar.size == 1 -> listOf(Alignment.TopCenter)
                sichtbar.size == 2 -> listOf(Alignment.TopCenter, Alignment.BottomCenter)
                sichtbar.size == 3 -> listOf(Alignment.TopCenter, Alignment.BottomStart, Alignment.BottomEnd)
                eng -> listOf(Alignment.TopStart, Alignment.TopEnd, Alignment.BottomStart, Alignment.BottomEnd)
                else -> listOf(Alignment.TopCenter, Alignment.CenterEnd, Alignment.CenterStart, Alignment.BottomCenter)
            }
            val knopf = if (eng || sichtbar.size < 4) minOf(184.dp,(breite - 6.dp)/2) else (breite - 12.dp)/3
            val mitteBreite = if (mitGebaeude) minOf(if (info!=null) 340.dp else 280.dp,breite) else knopf
            val mitteHoehe = when {
                info!=null -> 104.dp
                mitGebaeude -> 76.dp
                else -> 52.dp
            }
            val mitte = Modifier.align(Alignment.Center).width(mitteBreite).height(mitteHoehe)
            if (info!=null) info(mitte) else Ringknopf(zentrum, mitte, true)
            sichtbar.forEachIndexed { index, taste ->
                Ringknopf(taste, Modifier.align(positionen[index]).width(knopf).height(minOf(70.dp, (hoehe-mitteHoehe-10.dp)/2)))
            }
        }
    }
}

@Composable
private fun Ringknopf(taste: Ringtaste, modifier: Modifier, mitte: Boolean = false) {
    val knopf = if (taste.truppe!=null) modifier.testTag("rekrutieren-${taste.truppe.name}") else modifier
    Surface(onClick=taste.klick, enabled=taste.aktiv, modifier=knopf.heightIn(min=48.dp),
        color=if (mitte) Gold else Tannengruen, contentColor=if (mitte) Tinte else Elfenbein,
        border=BorderStroke(1.dp,Gold), shape=RoundedCornerShape(26.dp), shadowElevation=4.dp) {
        Row(Modifier.padding(horizontal=8.dp), horizontalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterHorizontally),
            verticalAlignment=Alignment.CenterVertically) {
            if (taste.gebaeude!=null) {
                taste.gebaeude.PlanBild()
                Column(Modifier.weight(1f).padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(taste.text,style=MaterialTheme.typography.labelLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(taste.gebaeude.titel(),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,
                        maxLines=2,overflow=TextOverflow.Ellipsis,textAlign=TextAlign.Center)
                }
                Symbol(Zeichen.Schliessen,18.dp)
                return@Row
            }
            if (taste.truppe!=null) {
                Image(painterResource(taste.truppe.truppenbild),null,Modifier.size(28.dp))
                Symbol(Zeichen.Neu,16.dp)
            }
            else if (taste.bild!=null) Image(painterResource(taste.bild),null,Modifier.size(28.dp))
            else if (taste.ware!=null) WarenBild(taste.ware) else Symbol(taste.zeichen,18.dp)
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Text(taste.text, style=MaterialTheme.typography.labelMedium, maxLines=3,
                    overflow=TextOverflow.Ellipsis, textAlign=TextAlign.Center)
                val kosten = taste.truppe?.truppenkosten ?: taste.kosten
                if (kosten.isNotEmpty()) Ringkosten(kosten)
            }
        }
    }
}

internal fun Bau.lagerinhalt() = lager.filterValues { it>0 }.toSortedMap()

internal fun Kapitelstand.lageraktion(b: Bau, senden: (Auftrag)->Unit): Ringtaste? = when {
    b.typ!=BauteilTyp.LAGER || b.zerstoert -> null
    lagerAusbaubar(b) -> {
        val ziel = b.copy(lagerstufe=b.lagerstufe+1)
        val text = if (b.modern) "+1 Stockwerk" else "${ziel.lagerstufe}. Hütte"
        Ringtaste("$text · ${ziel.platz} Plätze",Zeichen.Bauen,kosten=b.stufenkosten) { senden(Auftrag(AUSBAU,b.id)) }
    }
    !b.modern && standard!=Standard.ROHSTOFF && hauptstadt(b.besitzer)!=null ->
        Ringtaste("Zur Lagerhalle · 80 Plätze",Zeichen.Bauen,kosten=umbau) { senden(Auftrag(RENOVIEREN,b.id)) }
    else -> null
}

@Composable
internal fun Lagerausbau(k: Kapitelstand, b: Bau, senden: (Auftrag)->Unit) {
    k.lageraktion(b,senden)?.let { aktion ->
        OutlinedButton(aktion.klick) { Spieltext("${aktion.text} · ${aktion.kosten.mengen()}") }
    }
}

internal fun Bau.abrissTaste(senden: (Auftrag) -> Unit) =
    Ringtaste("Abreißen",Zeichen.Abriss) { senden(Auftrag(ABRISS,id,bau=typ)) }

internal fun Kapitelstand.versorgungsstatus(b: Bau, ort: Bau, plan: KapitelZugplan?): String? {
    if (ort.imBau) return "Standort ab nächster Runde"
    if (plan?.versorgung?.get(ort.id)!=false) return null
    val laeufe = plan.rezepte[b.id].orEmpty().size
    if (laeufe==0 || netz(ort).none { it!=ort.id && it in plan.eigenversorgung }) return "Unversorgt"
    return when (laeufe) {
        1 -> "1 Lauf für die Versorgung im Netz"
        else -> "$laeufe Läufe für die Versorgung im Netz"
    }
}

internal fun Kapitelstand.ringstatus(b: Bau, plan: KapitelZugplan?, zug: Long?): String {
    if (b.zerstoert) return "Kein Ertrag bis zur Reparatur"
    if (b.werksausfall) return "Werksausfall bis zum Zugende"
    if (b.ecke!=null && b.imBau) return "Lager · ${b.lager.values.sum()}/${b.platz} · Versorgung ab nächster Runde"
    if (b.ecke!=null) return "Lager · ${b.lager.values.sum()}/${b.platz}"
    if (goldfeld(b)?.erschoepft==true) return "Förderung beendet"
    if (b.pausiert) return "Produktion pausiert"
    if (b.typ==BauteilTyp.GOLDMINE && zugang(b)==null) return when (val fehlt=fehlendeKutschenreichweite(b)) {
        null -> if (standard==Standard.ROHSTOFF) "Kein Anschluss" else "Lkw-Anschluss fehlt"
        0 -> "In Reichweite · Kutsche verbinden"
        1 -> "Kutsche · 1 Feld zu weit"
        else -> "Kutsche · $fehlt Felder zu weit"
    }
    if (b.imBau) return "Ertrag ab der nächsten Runde"
    val ort = zugang(b) ?: return "Kein Anschluss"
    versorgungsstatus(b,ort,plan)?.let { return it }
    if (zug!=null && b.erobert==zug) return "Ertrag ab dem nächsten Zug"
    val ring = requireNotNull(ort.ecke).ring(requireNotNull(b.feld))
    val lage = when {
        ring<=ort.radius -> "Ring $ring"
        ritterring(b)!=null && fahrten.none { it.nach==b.id } -> "Ritterring · Faktor 1"
        else -> "Fernanschluss"
    }
    if (b.typ.produktionsArt==ProduktionsArt.KEINE) return "$lage · ${if (b.modern) "Modern" else "Historisch"}"
    val max = laufzahl(b)
    if (plan==null || plan.hinweis!=null) return "$lage · max. $max ${if (max==1) "Lauf" else "Läufe"}"
    return "$lage · ${plan.rezepte[b.id].orEmpty().size}/$max ${if (max==1) "Lauf" else "Läufe"}"
}

@Composable
internal fun Grubenbestand(b: Bau, plan: KapitelZugplan?) {
    val ende = plan?.takeIf { it.hinweis==null }?.grubengold?.get(b.id) ?: b.grubengold
    val text = when {
        b.imBau -> "Förderung ab nächster Runde"
        ende>b.grubengold -> "Vor Ort · ${b.grubengold} kg Gold · +${ende-b.grubengold} kg"
        ende<b.grubengold -> "Vor Ort · ${b.grubengold} kg Gold · Abholung ${b.grubengold-ende} kg"
        else -> "Vor Ort · ${b.grubengold} kg Gold"
    }
    Spieltext(text,style=MaterialTheme.typography.labelMedium)
}

@Composable
internal fun Gebaeudeinfo(modifier: Modifier, k: Kapitelstand, b: Bau, plan: KapitelZugplan?, zug: Long?, schliessen: () -> Unit) {
    val laeufe = plan?.takeIf { it.hinweis==null }?.rezepte?.get(b.id).orEmpty()
    Surface(onClick=schliessen,modifier=modifier.testTag("gebaeudeinfo-${b.id}"),
        shape=RoundedCornerShape(22.dp),color=Gold,contentColor=Tinte,shadowElevation=4.dp) {
        Row(Modifier.padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            b.PlanBild()
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.Center) {
                Text(b.titel(),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                Spieltext(k.ringstatus(b,plan,zug),style=MaterialTheme.typography.bodySmall)
                k.foerderdauer(b)?.let { Spieltext(it,style=MaterialTheme.typography.bodySmall) }
                val wache = k.ritterwache(b)
                if (wache.isNotEmpty()) Spieltext("Geschützt durch Ritter " + wache.joinToString { "№ ${it.id}" },
                    style=MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),itemVerticalAlignment=Alignment.CenterVertically) {
                    if (b.zerstoert) {
                        Text("Reparatur",style=MaterialTheme.typography.labelMedium)
                        PlanWaren(b.baukosten())
                    } else if (b.typ==BauteilTyp.GOLDMINE && (b.grubengold>0 || k.zugang(b)==null)) {
                        Grubenbestand(b,plan)
                    } else if (b.ecke!=null) {
                        Text("Fixkosten",style=MaterialTheme.typography.labelMedium)
                        val kosten = plan?.standortkosten?.get(b.id) ?: k.standortkosten(b.besitzer).getValue(b.id)
                        PlanWaren(kosten.bedarf)
                    } else if (b.typ.produktionsArt!=ProduktionsArt.KEINE && k.goldfeld(b)?.erschoepft!=true) {
                        val geplant = laeufe.isNotEmpty()
                        Text(if (geplant) "Plan" else "Je Lauf",style=MaterialTheme.typography.labelMedium)
                        val verbrauch = if (geplant) laeufe.map { it.verbrauch }.summieren() else b.typ.verbrauch
                        if (verbrauch.isNotEmpty()) {
                            PlanWaren(verbrauch)
                            Symbol(Zeichen.Pfeil,16.dp)
                        }
                        PlanWaren(if (geplant) laeufe.map { it.ertrag }.summieren() else b.typ.ertrag)
                    }
                }
            }
            Symbol(Zeichen.Schliessen,18.dp)
        }
    }
}

internal val Fahrzeug.verkehrsname get() = name.lowercase().replaceFirstChar { it.uppercase() }

internal fun Kapitelstand.fuhrparkTasten(b: Bau, senden: (Auftrag)->Unit, verbinden: (Fahrzeug)->Unit): List<Ringtaste> = buildList {
    if (standard==Standard.ROHSTOFF || !b.modern || b.ecke==null || b.zerstoert) return@buildList
    for (f in listOfNotNull(Fahrzeug.LKW,Fahrzeug.FRACHTER.takeIf { b.hafen })) {
        val bild=if (f==Fahrzeug.LKW) R.drawable.katalog_lastkraftwagen else R.drawable.handelslinie_frachtschiff
        add(Ringtaste("${f.verkehrsname} bauen",Zeichen.Neu,kosten=f.fuhrparkkosten,bild=bild) {
            senden(Auftrag(FUHRPARK,fahrzeug=f))
        })
        val frei=reiche[b.besitzer]?.frei?.get(f) ?: 0
        add(Ringtaste("${f.verkehrsname} einsetzen · $frei frei",Zeichen.Pfeil,aktiv=frei>0) { verbinden(f) })
    }
}

internal fun Kapitelstand.standortBau(b: Bau, senden: (Auftrag)->Unit): List<Ringtaste> = buildList {
    if (standard==Standard.ROHSTOFF || b.ecke==null || b.zerstoert) return@buildList
    if (b.modern) {
        if (!b.gross && b.typ!=BauteilTyp.HAUPTBAHNHOF) {
            val ziel=if (b.hafen) BauteilTyp.GROSSHAFEN else BauteilTyp.GROSSBAHNHOF
            add(Ringtaste(if (b.hafen) "Zum Großhafen" else "Zum Großbahnhof",Zeichen.Bauen,kosten=ziel.kosten) {
                senden(Auftrag(AUSBAU,b.id))
            })
        }
    } else if (hauptstadt(b.besitzer)==null) {
        if (standard==Standard.GOLDSTANDARD && !b.hafen && (b.gross || reiche[b.besitzer]?.brauchtGross!=true))
            add(Ringtaste("Zum Hauptbahnhof renovieren",Zeichen.Bauen,kosten=b.hauptbahnhofKosten) {
                senden(Auftrag(WAEHLEN,b.id))
            })
    } else {
        add(Ringtaste("Renovieren",Zeichen.Bauen,kosten=umbau) { senden(Auftrag(RENOVIEREN,b.id)) })
        if (b.gross && !b.hafen) add(Ringtaste("Zum Großbahnhof",Zeichen.Bauen,kosten=grossbahnhofUmbau) {
            senden(Auftrag(RENOVIEREN,b.id,bau=BauteilTyp.GROSSBAHNHOF))
        })
    }
}

@Composable
internal fun Gebaeudering(
    anker: Offset, rand: PaddingValues, z: SpielZustand, b: Bau, aktiv: Boolean,
    verwalten: (Rohstoff?) -> Unit, senden: (Auftrag) -> Unit,
    schienen: (() -> Unit)? = null, aufstellen: ((Fahrzeug) -> Unit)? = null, schliessen: () -> Unit = {},
    plan: KapitelZugplan? = null, zug: Long? = null,
    verbinden: ((Fahrzeug)->Unit)? = null, umziehen: (() -> Unit)? = null,
) {
    val k=requireNotNull(z.kapitel)
    val abriss = if (aktiv && b.typ!=BauteilTyp.HAUPTBAHNHOF) listOf(b.abrissTaste(senden)) else emptyList()
    if (b.zerstoert || b.typ!=BauteilTyp.LAGER && b.typ!=BauteilTyp.GESCHAEFTSBANK) {
        var fuhrpark by remember(b.id,b.modern) { mutableStateOf(false) }
        val mitFuhrpark=aktiv && b.modern && b.ecke!=null && !b.zerstoert && verbinden!=null
        if (mitFuhrpark && fuhrpark) {
            val zurueck={ fuhrpark=false }
            androidx.activity.compose.BackHandler(onBack=zurueck)
            Ortsring(anker,rand,"Fuhrpark",k.fuhrparkTasten(b,senden,requireNotNull(verbinden)),
                Zeichen.Zurueck,zurueck,info={ platz ->
                    Surface(onClick=zurueck,modifier=platz,shape=RoundedCornerShape(22.dp),color=Gold,contentColor=Tinte) {
                        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Symbol(Zeichen.Zurueck,20.dp)
                            b.PlanBild()
                            Text(b.titel(),style=MaterialTheme.typography.titleMedium)
                        }
                    }
                })
            return
        }
        val tasten = buildList {
            if (b.zerstoert) {
                if (aktiv) add(Ringtaste(if (b.forstunfallRunde!=null) "Neu bauen" else "Reparieren",Zeichen.Bauen) { senden(Auftrag(REPARIEREN,b.id)) })
            } else if (b.ecke!=null) {
                if (k.schienenstart(b) && schienen!=null)
                    add(Ringtaste("Schienenpfad bauen",Zeichen.Schienen,aktiv=aktiv,klick=schienen))
                if (mitFuhrpark) {
                    add(Ringtaste("Fuhrpark",Zeichen.Handel) { fuhrpark=true })
                    addAll(abriss)
                }
                if (aufstellen!=null && aktiv) for (typ in k.truppentypenAm(b))
                    add(Ringtaste(typ.truppenname,Zeichen.Schild,truppe=typ) { aufstellen(typ) })
                if (aktiv) addAll(k.standortBau(b,senden))
                if (aktiv && !b.modern && !b.schiene && umziehen!=null)
                    add(Ringtaste("Umziehen",Zeichen.Pfeil,kosten=b.umzugskosten,klick=umziehen))
                add(Ringtaste("Vorräte",Zeichen.Lager) { verwalten(null) })
            } else if (aktiv) {
                if (!b.imBau && !b.werksausfall && b.typ.produktionsArt!=ProduktionsArt.KEINE && k.goldfeld(b)?.erschoepft!=true) {
                    add(Ringtaste(if (b.pausiert) "Produktion starten" else "Produktion pausieren",
                        if (b.pausiert) Zeichen.Start else Zeichen.Pause) { senden(Auftrag(PAUSE,b.id)) })
                }
                if (!b.modern && k.standard!=Standard.ROHSTOFF && k.hauptstadt(b.besitzer)!=null)
                    add(Ringtaste("Renovieren",
                        Zeichen.Bauen,kosten=umbau) { senden(Auftrag(RENOVIEREN,b.id)) })
            }
            if (!mitFuhrpark) addAll(abriss)
        }
        Ortsring(anker,rand,b.titel(),tasten,Zeichen.Zurueck,schliessen,
            info={ Gebaeudeinfo(it,k,b,plan,zug,schliessen) })
        return
    }
    var platzNr by remember(b.id) { mutableStateOf<Int?>(null) }
    val tasten = if (b.typ == BauteilTyp.LAGER) {
        b.lagerinhalt().map { (ware,n) ->
            Ringtaste("$n × ${ware.titel()}", Zeichen.Lager, ware) { verwalten(ware) }
        }.ifEmpty { listOf(Ringtaste("Lager leer", Zeichen.Lager) { verwalten(null) }) } +
            listOfNotNull(if (aktiv) k.lageraktion(b,senden) else null)
    } else if (b.primitiveBank) {
        if (k.muenzamt!=null) listOf(Ringtaste("Münzen einschmelzen",Zeichen.Finanzen,aktiv=aktiv) { verwalten(Rohstoff.GOLD) })
        else if (b.alteinlage>0) listOf(Ringtaste("Gold abholen",Zeichen.Lager) { verwalten(Rohstoff.GOLD) })
        else emptyList()
    } else {
        val plaetze = k.bankplaetze(b)
        plaetze.firstOrNull { it.nummer == platzNr }?.let { platz ->
            BankplatzDialog(z,b,platz,aktiv,{ platzNr=null }) { platzNr=null; senden(it) }
        }
        plaetze.map { platz ->
            val schuld = platz.anleihe
            val info = when {
                schuld != null -> "Anleihe № ${schuld.id} · ${schuld.betrag.anzeige(k)}"
                k.standard != Standard.FIAT -> "Ab Fiatstandard"
                !platz.verfuegbar -> "Nicht verfügbar"
                else -> "Neue Anleihe ausgeben"
            }
            Ringtaste("Platz ${platz.nummer}\n$info", Zeichen.Finanzen, aktiv=schuld!=null || aktiv && platz.verfuegbar) {
                platzNr=platz.nummer
            }
        }
    }
    Ortsring(anker,rand,if (b.typ==BauteilTyp.LAGER) "${b.name} · ${b.lager.values.sum()}/${b.platz}" else b.titel(),
        tasten+abriss,Zeichen.Bauen,beiMitte={ verwalten(null) })
}

@Composable
internal fun BankplatzDialog(
    z: SpielZustand, bank: Bau, platz: Bankplatz, aktiv: Boolean, schliessen: () -> Unit, senden: (Auftrag) -> Unit,
) {
    val k=requireNotNull(z.kapitel)
    val schuld = platz.anleihe
    var cent by remember { mutableIntStateOf(100) }
    var laufzeit by remember { mutableIntStateOf(minOf(3,platz.laufzeit)) }
    val angebot=if (schuld==null && z.aktiverSpieler==bank.besitzer)
        z.bankangebot(bank.id,platz.nummer,Geld.cent(cent.toLong()),laufzeit) else null
    AlertDialog(onDismissRequest=schliessen, title={ Text("${bank.titel()} · Platz ${platz.nummer}") },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if (angebot!=null) {
                    val register=z.schuldenregister(bank.besitzer)
                    Text("Bonität · ${register.bonitaet.titel}   ·   Schulden ${register.gesamt.anzeige(k)}")
                    Text("Frei für Zinsen · ${register.zinsreserve.anzeige(k)}")
                    Zahl("Nennwert in Pfennig",cent) { cent=it }
                    Zahl("Laufzeit in Runden · bis ${angebot.maxLaufzeit}",laufzeit) { laufzeit=it }
                    Text("Maximal ${angebot.maximum.anzeige(k)} bei dieser Laufzeit")
                    val grund=angebot.ablehnung
                    if (grund!=null) Text(grund,color=MaterialTheme.colorScheme.error)
                    else {
                        Text("Auszahlung · ${angebot.auftrag.betrag.anzeige(k)}",style=MaterialTheme.typography.titleMedium)
                        Text("Ab Runde ${z.rundenzähler+2} je ${angebot.rundenzins.anzeige(k)} Zinsen " +
                            "(${Basispunkte(angebot.auftrag.zinsBp).zuProzentString()} pro Runde)")
                        Text("Tilgung in Runde ${z.rundenzähler+1+laufzeit} · insgesamt ${angebot.gesamt.anzeige(k)} inkl. Zinsen")
                    }
                } else if (schuld!=null) {
                    Text("Anleihe № ${schuld.id} · ${schuld.betrag.anzeige(k)}")
                    Text("Zins · ${Basispunkte(schuld.zinsBp).zuProzentString()} " +
                        if (schuld.naechsterZins==null) "einmalig" else "· ${schuld.rundenzins.anzeige(k)} pro Runde")
                    Text("Fällig in Runde ${schuld.faellig+1}")
                    Text("Heute tilgen · ${schuld.tilgungsbetrag(z.rundenzähler).anzeige(k)}")
                    if (schuld.inVerzug) Text("Im Zahlungsverzug",color=MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton={
            if (schuld!=null) Button({ senden(Auftrag(TILGEN,schuld.id)) },enabled=aktiv && schuld.von==bank.besitzer) {
                Text("Jetzt tilgen")
            } else if (angebot!=null) Button({ senden(angebot.auftrag) },enabled=aktiv && angebot.ablehnung==null) {
                Text("Anleihe ausgeben")
            }
        }, dismissButton={ Nebentaste("Schließen",beiKlick=schliessen) })
}
