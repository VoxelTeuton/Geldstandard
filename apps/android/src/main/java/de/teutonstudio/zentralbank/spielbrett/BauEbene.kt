package de.teutonstudio.zentralbank.spielbrett

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.bauteilIconPfadOderNull
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rohstoffIconPfad
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import kotlin.math.*
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.baukosten
import de.teutonstudio.zentralbank.fachlogik.kapitel.Auftrag
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug
import de.teutonstudio.zentralbank.fachlogik.kapitel.truppenkosten

class BauEbene internal constructor(
    internal val bau: Bauzustand,
    internal val pruefung: BauortPruefung?,
    internal val aktiv: Boolean,
    internal val freiraum: PaddingValues,
    internal val kutschen: Kutschenring? = null,
    internal val beiNeubau: ((KapitelNeubau) -> Unit)? = null,
    internal val beiEinheit: ((Auftrag) -> Unit)? = null,
    internal val marsch: MarschAuswahl? = null,
    internal val ortsring: (@Composable (Offset, PaddingValues) -> Unit)? = null,
    internal val beiRingSchliessen: () -> Unit = bau::auswahlBeenden,
    internal val beiStartbau: ((Startbau) -> Unit)? = null,
) {
    internal val ringOffen get() = !pruefung?.auswahl?.optionen.isNullOrEmpty()
}

internal val Fahrzeug.truppenbild get() = when (this) {
    Fahrzeug.PYROMANE -> R.drawable.katalog_pyromane
    Fahrzeug.RITTER -> R.drawable.katalog_ritter
    Fahrzeug.KRIEGSSCHIFF -> R.drawable.katalog_kriegsschiff
    Fahrzeug.PANZER -> R.drawable.katalog_panzer
    else -> error("Keine Truppe")
}

private fun Bauoption.icon(): Int? {
    if (einheit!=null) return requireNotNull(einheit.fahrzeug).truppenbild
    if (start!=null || neubau?.bau?.modern==false) when (werkzeug.startBauteil) {
        BauteilTyp.BAHNHOF -> return R.drawable.katalog_marktplatz
        BauteilTyp.HAFEN -> return R.drawable.katalog_steg
        BauteilTyp.LAGER -> return R.drawable.katalog_lagerhuette
        BauteilTyp.GESCHAEFTSBANK -> return R.drawable.katalog_bank
        BauteilTyp.LEHMINE, BauteilTyp.KOHLEMINE, BauteilTyp.EISENMINE, BauteilTyp.GOLDMINE ->
            return R.drawable.katalog_grube
        else -> Unit
    }
    if ((auftrag?.ereignis as? SpielEreignis.OffshoreAusgefuehrt)?.aktion is SpielAktion.Offshore.BohrinselBauen)
        return de.teutonstudio.zentralbank.R.drawable.wirtschaftseinheit_bohrinsel
    return when (val e = auftrag?.ereignis) {
        is SpielEreignis.KartenBelegungEntfernt -> BauteilTyp.EISENBAHNLINIE
        is SpielEreignis.EckGebaeudeAufgewertet -> BauteilTyp.valueOf(e.zu.name)
        is SpielEreignis.EckGebaeudeGebaut -> BauteilTyp.valueOf(e.typ.name)
        else -> werkzeug.startBauteil ?: BauteilTyp.FRACHTSCHIFF
    }.bauteilIconPfadOderNull()
}

internal fun Bauoption.gruppe() = when (werkzeug) {
    SpielKartenWerkzeug.VIEHHOF, SpielKartenWerkzeug.ANGLER, SpielKartenWerkzeug.METZGER,
    SpielKartenWerkzeug.ACKERBAU, SpielKartenWerkzeug.WINDMUEHLE, SpielKartenWerkzeug.BAECKER -> "Landwirtschaft"
    SpielKartenWerkzeug.FOERSTER, SpielKartenWerkzeug.LEHMINE, SpielKartenWerkzeug.EISENMINE, SpielKartenWerkzeug.GOLDMINE,
    SpielKartenWerkzeug.KOHLEMINE, SpielKartenWerkzeug.BOHRTURM -> "Rohstoffe"
    SpielKartenWerkzeug.SYNTHETIK_KOHLEWERK, SpielKartenWerkzeug.BRAUEREI,
    SpielKartenWerkzeug.SCHREINER, SpielKartenWerkzeug.ZIEGELBRENNER, SpielKartenWerkzeug.RAFFINERIE,
    SpielKartenWerkzeug.SYNTHETIK_RAFFINERIE, SpielKartenWerkzeug.STAHLFABRIK -> "Verarbeitung"
    else -> "Infrastruktur"
}

internal data class BauringEintrag(val option: Bauoption, val gruppe: String? = null) {
    val titel get() = gruppe ?: option.titel
}

internal fun bauringEintraege(optionen: List<Bauoption>, gruppe: String? = null): List<BauringEintrag> {
    if (gruppe == null && optionen.size > 6 && optionen.none { it.start!=null }) {
        return optionen.groupBy { it.gruppe() }.map { (name, auswahl) ->
            BauringEintrag(auswahl.first(), name.takeIf { auswahl.size > 1 })
        }
    }
    val auswahl = if (gruppe == null) optionen else optionen.filter { it.gruppe() == gruppe }
    return auswahl.map { BauringEintrag(it) }
}

/** Nur Start und Ziel der aktuellen Auswahl werden markiert. */
internal fun BauEbene.anker(geometrie: SpielbrettGeometrie): Map<KartenOrt, List<BrettPunkt>> {
    val orte = buildSet {
        bau.ort?.let(::add)
        bau.von?.let(::add)
        marsch?.let { m ->
            add(KartenOrt.Ecke(m.start))
            m.ziele.forEach { add(KartenOrt.Ecke(it)) }
        }
    }
    return orte.associateWith { ort ->
        when (ort) {
            is KartenOrt.Feld -> geometrie.dreieck(ort.position.zu3DPosition()).ecken
            is KartenOrt.Ecke -> listOfNotNull(geometrie.punkt(ort.position))
            is KartenOrt.Kante -> listOfNotNull(geometrie.punkt(ort.position.anfang), geometrie.punkt(ort.position.ende))
        }
    }
}

internal typealias Baupunkte = Map<KartenOrt, List<Offset>>

@Composable
internal fun BauEbene.Zeichnen(punkte: State<Baupunkte>, modifier: Modifier, kantenInSzene: Boolean = false) {
    val ziel = bau.ort
    val anker = punkte.value[ziel]?.takeIf { it.isNotEmpty() }?.let { it.reduce(Offset::plus) / it.size.toFloat() }
    Box(modifier.clipToBounds()) {
        if (marsch!=null) {
            marsch.Zeichnen(punkte.value)
            return@Box
        }
        Canvas(Modifier.matchParentSize()) {
            for ((ort, p) in punkte.value) {
                if (kantenInSzene && ort !is KartenOrt.Ecke) continue
                val breite = 3.dp.toPx()
                when (ort) {
                    is KartenOrt.Feld -> {
                        val feld = Path().apply {
                            moveTo(p.first().x, p.first().y)
                            p.drop(1).forEach { lineTo(it.x, it.y) }
                            close()
                        }
                        drawPath(feld, Gold.copy(alpha = .23f))
                        drawPath(feld, Gold, style = Stroke(breite))
                    }
                    is KartenOrt.Kante -> if (p.size == 2) {
                        drawLine(Tinte, p[0], p[1], breite + 2.dp.toPx(), StrokeCap.Round)
                        drawLine(Gold, p[0], p[1], breite, StrokeCap.Round)
                    }
                    is KartenOrt.Ecke -> p.firstOrNull()?.let {
                        drawCircle(Tinte, 12.dp.toPx(), it, style = Stroke(breite + 2.dp.toPx()))
                        drawCircle(Gold, 12.dp.toPx(), it, style = Stroke(breite))
                    }
                }
            }
        }
        if (anker != null && ortsring != null) ortsring(anker,freiraum)
        else if (anker != null && kutschen != null) kutschen.Zeichnen(anker,freiraum)
        else if (anker != null && ringOffen && !bau.details) {
            val auswahl = requireNotNull(pruefung).auswahl
            if (auswahl.info != null || auswahl.optionen.any { it.auftrag?.ereignis is SpielEreignis.OffshoreAusgefuehrt }) {
                Seemenue(anker, auswahl)
            } else Bauring(anker, auswahl.optionen)
        }
    }
}

/** Die beiden Schiffsaktionen brauchen auch bei wenig Platz eine sichtbare Beschriftung. */
@Composable
private fun BauEbene.Seemenue(anker: Offset, auswahl: Bauauswahl) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = freiraum.calculateTopPadding() + 6.dp,
        bottom = freiraum.calculateBottomPadding() + 82.dp, start = 8.dp, end = 8.dp)) {
        // Im flachen Querformat verdeckt die zweizeilige Bauleiste sonst die unteren Aktionen.
        if (maxHeight < 242.dp * LocalDensity.current.fontScale) {
            SpielDialog(onDismissRequest = bau::auswahlBeenden) {
                Seeoptionen(auswahl, Modifier, mitAbbrechen = true)
            }
        } else {
            val seite = if (anker.x < constraints.maxWidth / 2f) Alignment.CenterEnd else Alignment.CenterStart
            Seeoptionen(auswahl, Modifier.align(seite))
        }
    }
}

@Composable
private fun BauEbene.Seeoptionen(auswahl: Bauauswahl, modifier: Modifier, mitAbbrechen: Boolean = false) {
    val ziel = bau.ort ?: return
    val basis = bau.entwurf
    Surface(modifier.widthIn(max = 284.dp).fillMaxWidth().testTag("bau-seemenue"),
        shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Gold), shadowElevation = 4.dp,
        color = Tannengruen, contentColor = Elfenbein) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(6.dp)) {
            if (mitAbbrechen) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(ziel.anzeigeText(), Modifier.weight(1f).padding(start = 8.dp),
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = bau::auswahlBeenden, modifier = Modifier.semantics { contentDescription = "Abbrechen" }) {
                        Symbol(Zeichen.Schliessen)
                    }
                }
            }
            auswahl.info?.let {
                Text(it, Modifier.padding(8.dp), color = Gold, style = MaterialTheme.typography.bodyMedium)
            }
            for (option in auswahl.optionen) {
                val kosten = option.auftrag?.kosten
                val ereignis = option.auftrag?.ereignis
                val aktion = (ereignis as? SpielEreignis.OffshoreAusgefuehrt)?.aktion
                val loesen = ereignis is SpielEreignis.SeewegEntfernt || aktion is SpielAktion.Offshore.OelauftragEntfernen
                val kennung = when {
                    loesen -> option.titel
                    aktion is SpielAktion.Offshore.OelauftragSetzen -> "Ölauftrag:${aktion.vorhandenerFrachter}"
                    else -> option.werkzeug.name
                }
                Surface(onClick = { bau.waehlen(option, ziel, basis) }, enabled = aktiv,
                    modifier = Modifier.fillMaxWidth().testTag("bauoption:$kennung"),
                    color = if (option.auftrag == null) Gold else Tannengruen,
                    contentColor = if (option.auftrag == null) Tinte else Elfenbein,
                    shape = RoundedCornerShape(9.dp)) {
                    Row(Modifier.heightIn(min = 50.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        option.icon()?.let { Image(painterResource(it), null, Modifier.size(32.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(option.titel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            if (!kosten.isNullOrEmpty()) Text(kosten.alsKostenText(), color = Gold,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Symbol(when {
                            loesen -> Zeichen.Schliessen
                            option.auftrag == null -> Zeichen.Weiter
                            else -> Zeichen.Neu
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun BauEbene.Bauring(anker: Offset, optionen: List<Bauoption>) {
    val ziel = bau.ort ?: return
    val basis = bau.entwurf
    var gruppe by remember(ziel, optionen) { mutableStateOf<String?>(null) }
    BackHandler(enabled = gruppe != null) { gruppe = null }
    val startphase = beiStartbau!=null
    val knoepfe = remember(optionen, gruppe) { bauringEintraege(optionen, gruppe) }
    val unten = when {
        startphase -> 6.dp
        beiNeubau!=null || beiEinheit!=null -> 48.dp
        else -> 78.dp
    }
    val truppe = optionen.isNotEmpty() && optionen.all { it.einheit!=null }
    Aktionsring(anker, freiraum, knoepfe.size, "bauring", unten, truppe, mitte = { platz ->
        RingZurueck(platz, if (gruppe != null) "Zurück zu den Baugruppen" else "Bauring schließen") {
            if (gruppe != null) gruppe = null else beiRingSchliessen()
        }
    }) { index, platz, gross ->
        val eintrag = knoepfe[index]
        val option = eintrag.option
        val start = option.start
        val zweizeilig = eintrag.titel.startsWith("Synthetik-")
        val gesperrt = start!=null && start.auftrag==null
        RingTaste(platz.testTag("bauoption:${eintrag.gruppe ?: option.einheit?.fahrzeug?.name ?: option.werkzeug.name}"),
            gross, aktiv, gesperrt, onClick = {
            when {
                start!=null -> beiStartbau?.invoke(start)
                eintrag.gruppe!=null -> gruppe=eintrag.gruppe
                option.einheit!=null -> beiEinheit?.invoke(option.einheit)
                option.neubau!=null -> beiNeubau?.invoke(option.neubau)
                else -> bau.waehlen(option, ziel, basis)
            }
        }) {
            Column(Modifier.alpha(if (gesperrt) .72f else 1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                option.icon()?.let { bild ->
                    Row(verticalAlignment=Alignment.CenterVertically) {
                    Image(painterResource(bild),eintrag.titel,Modifier.size(if (zweizeilig && gross) 22.dp else if (start!=null && !gross) 24.dp else 32.dp),
                        colorFilter=if(gesperrt) androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) else null)
                    if (option.einheit!=null) Symbol(Zeichen.Neu,if (gross) 20.dp else 14.dp)
                    }
                }
                if (start!=null && !gross) Text("${start.anzahl}×",style=MaterialTheme.typography.labelSmall,
                    fontWeight=FontWeight.Bold,maxLines=1)
                if (gross || truppe) {
                    val titel = when {
                        option.werkzeug == SpielKartenWerkzeug.KANTE_ENTFERNEN -> "Abriss · 60 %"
                        zweizeilig -> eintrag.titel.replaceFirst("-", "-\n")
                        else -> eintrag.titel
                    }
                    Text(titel,style=if (zweizeilig) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        maxLines=if (zweizeilig) 2 else 1,textAlign=TextAlign.Center,fontWeight=FontWeight.Bold)
                    val kosten = option.einheit?.fahrzeug?.truppenkosten ?: option.neubau?.bau?.baukosten() ?: option.auftrag?.kosten
                    when {
                        start!=null -> Text("${start.anzahl} verfügbar",style=MaterialTheme.typography.labelSmall,
                            color=if (gesperrt) Elfenbein else Gold)
                        eintrag.gruppe != null -> Text("${optionen.count { it.gruppe() == eintrag.gruppe }} Optionen ›",
                            style = MaterialTheme.typography.labelSmall, color = Gold)
                        option.werkzeug == SpielKartenWerkzeug.KANTE_ENTFERNEN ->
                            Text("+${option.auftrag?.erloes?.zuMarkString()}", style = MaterialTheme.typography.labelSmall, color = Gold)
                        kosten == null -> Unit
                        kosten.isEmpty() -> Text("Kostenfrei", style = MaterialTheme.typography.labelSmall, color = Gold)
                        else -> Ringkosten(kosten,pruefung?.auswahl?.vorratFuer(option))
                    }
                }
            }
        }
    }
}

@Composable
internal fun Ringkosten(kosten: Map<Rohstoff,Int>, vorrat: Map<Rohstoff,Int>?=null, kompakt: Boolean=false) {
    Row(horizontalArrangement=Arrangement.spacedBy(if (kompakt) 1.dp else 3.dp),
        verticalAlignment=Alignment.CenterVertically) {
        for ((art,anzahl) in kosten) {
            val bestand = vorrat?.get(art)
            val fehlt = bestand!=null && bestand<anzahl
            val name = if (fehlt) "${art.bauName()}, $bestand verplanbar" else art.bauName()
            val paar: @Composable () -> Unit = {
                Image(painterResource(art.rohstoffIconPfad()),name,Modifier.size(if (kompakt) 14.dp else 17.dp))
                Text(anzahl.toString(),style=if (kompakt) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    color=if (fehlt) androidx.compose.ui.graphics.Color(0xFFFFB694) else Gold,
                    fontWeight=if (fehlt) FontWeight.Bold else null,maxLines=1)
            }
            if (kompakt) Column(horizontalAlignment=Alignment.CenterHorizontally) { paar() }
            else paar()
        }
    }
}

/** Gemeinsame Projektion, Randbegrenzung und Tasten für Bau und Gebäudeverwaltung. */
@Composable
internal fun Aktionsring(
    anker: Offset, freiraum: PaddingValues, anzahl: Int, tag: String,
    unten: Dp = 6.dp, truppe: Boolean = false, mitVerwaltung: Boolean = false,
    mitte: @Composable (Modifier) -> Unit,
    taste: @Composable (Int, Modifier, Boolean) -> Unit,
) {
    val dichte = LocalDensity.current
    val linksRand = freiraum.calculateLeftPadding(LocalLayoutDirection.current)
    BoxWithConstraints(Modifier.fillMaxSize().padding(freiraum).testTag(tag)
        .padding(top = 6.dp, bottom = unten, start = 6.dp, end = 6.dp)) {
        val gross = maxWidth >= 360.dp && maxHeight >= 305.dp && dichte.fontScale <= 1.25f
        val breite = if (truppe) minOf(156.dp, maxWidth) else if (gross) minOf(112.dp, maxWidth / 3.4f) else 52.dp
        val hoehe = if (gross || truppe) 88.dp else 52.dp
        val seitlich = anzahl == 2 || anzahl == 1 && maxHeight < 2 * hoehe + 48.dp
        val rx = minOf((maxWidth - breite) / 2, if (anzahl>6) 176.dp else if (gross) 154.dp else if (truppe) 108.dp else 90.dp).coerceAtLeast(0.dp)
        val ry = minOf((maxHeight - hoehe) / 2, if (anzahl>6) 140.dp else if (gross) 124.dp else 84.dp).coerceAtLeast(0.dp)
        fun begrenzen(ort: Dp, platz: Dp, rand: Dp) =
            if (platz < 2 * rand) platz / 2 else ort.coerceIn(rand, platz - rand)
        val x = begrenzen(with(dichte) { anker.x.toDp() } - linksRand - 6.dp, maxWidth, rx + breite / 2)
        val y = begrenzen(with(dichte) { anker.y.toDp() } - freiraum.calculateTopPadding() - 6.dp,
            maxHeight, ry + hoehe / 2)
        repeat(anzahl) { index ->
            val winkel = 2 * PI * index / anzahl + if (seitlich) 0.0 else -PI / 2
            val links = x + rx * cos(winkel).toFloat() - breite / 2
            val oben = y + ry * sin(winkel).toFloat() - hoehe / 2
            taste(index, Modifier.offset(links, oben).size(breite, hoehe), gross)
        }
        val mitteBreite = if (mitVerwaltung) minOf(148.dp, 2 * rx - breite - 10.dp).coerceAtLeast(40.dp) else 40.dp
        val mitteHoehe = if (mitVerwaltung) 52.dp else 40.dp
        mitte(Modifier.offset(x - mitteBreite / 2, y - mitteHoehe / 2).size(mitteBreite, mitteHoehe))
    }
}

@Composable
internal fun RingTaste(
    platz: Modifier, gross: Boolean, aktiv: Boolean = true, gesperrt: Boolean = false,
    onClick: () -> Unit, inhalt: @Composable () -> Unit,
) {
    Surface(enabled = aktiv, onClick = onClick, modifier = platz,
        shape = RoundedCornerShape(if (gross) 18.dp else 26.dp),
        color = if (gesperrt) androidx.compose.ui.graphics.Color(0xFF505556) else Tannengruen,
        border = BorderStroke(1.dp, if (gesperrt) androidx.compose.ui.graphics.Color.LightGray else Gold),
        shadowElevation = 4.dp, contentColor = Elfenbein, content = inhalt)
}

@Composable
internal fun RingZurueck(platz: Modifier, titel: String, schliessen: () -> Unit) {
    Surface(onClick = schliessen, modifier = platz.semantics { contentDescription = titel },
        shape = RoundedCornerShape(24.dp), color = Tannengruen.copy(alpha = .78f),
        border = BorderStroke(1.dp, Gold), contentColor = Elfenbein) {
        Box(contentAlignment = Alignment.Center) { Symbol(Zeichen.Zurueck) }
    }
}
