package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.*
import de.teutonstudio.zentralbank.schnittstelle.kategorien.bestandsReihenfolge
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

private val Plus=Color(0xFFA3F3B1)
private val Minus=Color(0xFFFFB0A1)
private val Tafel=Color(0xF40C2826)
private val Landweg=Color(0xFFFFCA38)
private val Seeweg=Color(0xFF81E6FF)
private val Bahnweg=Color(0xFFE1D6FB)

private fun Offset.drehen(grad: Float): Offset {
    val w=grad*PI.toFloat()/180f
    return Offset(x*cos(w)-y*sin(w),x*sin(w)+y*cos(w))
}

@Composable
private fun Warenmenge(ware: Rohstoff, menge: String, farbe: Color) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        Image(rememberSpielIcon(ware.rohstoffIconPfad(),18.dp),ware.titel(),Modifier.size(17.dp))
        Text(menge,color=farbe,style=MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Warenzeichen(p: Reichspunkt, jeStandort: Boolean, aufKarte: Boolean=false) {
    FlowRow(itemVerticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterHorizontally),
        maxItemsInEachRow=if (jeStandort && aufKarte) 4 else Int.MAX_VALUE) {
        if (p.ausgeglichen) Text("±0",color=Elfenbein,style=MaterialTheme.typography.labelSmall)
        for ((w,n) in p.verbrauch) Warenmenge(w,"−$n",Minus)
        if (!jeStandort && p.verbrauch.isNotEmpty() && p.ertrag.isNotEmpty()) Text("→",color=Elfenbein)
        for ((w,n) in p.ertrag) Warenmenge(w,"+$n",Plus)
    }
}

@Composable
private fun Reichsfilter(titel: String, tag: String, aktiv: Boolean, umschalten: ()->Unit) {
    FilterChip(aktiv,umschalten,label={ Text(titel) },modifier=Modifier.testTag(tag),
        leadingIcon=if (aktiv) { { Symbol(Zeichen.Pruefen,18.dp) } } else null,
        colors=FilterChipDefaults.filterChipColors(labelColor=Elfenbein,
            selectedContainerColor=Gold,selectedLabelColor=Tinte,selectedLeadingIconColor=Tinte))
}

@Composable
private fun Rohstofffilter(waren: Set<Rohstoff>, ware: Rohstoff?, waehlen: (Rohstoff?)->Unit,
                           kette: Boolean, umschalten: ()->Unit) {
    var offen by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ offen=true },Modifier.testTag("reich-rohstofffilter"),
            border=BorderStroke(1.dp,Gold),colors=ButtonDefaults.outlinedButtonColors(contentColor=Elfenbein),
            contentPadding=PaddingValues(horizontal=12.dp)) {
            if (ware!=null) {
                Image(rememberSpielIcon(ware.rohstoffIconPfad(),24.dp),null,Modifier.size(24.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text((ware?.titel() ?: "Alle Rohstoffe")+" ▾")
        }
        DropdownMenu(offen,{ offen=false }) {
            DropdownMenuItem(text={ Text("Alle Rohstoffe") },onClick={ waehlen(null); offen=false },
                modifier=Modifier.testTag("reich-ware-alle"))
            for (w in bestandsReihenfolge) if (w in waren) {
                DropdownMenuItem(text={ Text(w.titel()) },onClick={ waehlen(w); offen=false },
                    modifier=Modifier.testTag("reich-ware-${w.name}").semantics { selected=w==ware },
                    leadingIcon={ Image(rememberSpielIcon(w.rohstoffIconPfad(),26.dp),null,Modifier.size(26.dp)) })
            }
        }
    }
    if (ware!=null) {
        Reichsfilter("Produktionskette","reich-produktionskette",kette,umschalten)
        IconButton({ waehlen(null) },Modifier.testTag("reich-filter-loeschen")
            .semantics { contentDescription="Rohstofffilter löschen" },
            colors=IconButtonDefaults.iconButtonColors(contentColor=Elfenbein)) {
            Symbol(Zeichen.Schliessen,20.dp)
        }
    }
}

@Composable
internal fun Reichsvorschau(z: SpielZustand, ich: SpielerId, plan: KapitelZugplan?,
                           verwalten: (Bau)->Unit, zeigen: (KartenOrt)->Unit) {
    val karte by key(ich,z,plan) {
        produceState<Reichskarte?>(null) {
            value=withContext(Dispatchers.Default) { z.reichskarte(ich,plan) }
        }
    }
    val bild=karte
    var auswahl by rememberSaveable(ich.wert,z.zugStatus?.zugId) { mutableStateOf<Rohstoff?>(null) }
    var kette by rememberSaveable(ich.wert) { mutableStateOf(true) }
    var jeStandort by rememberSaveable(ich.wert) { mutableStateOf(false) }
    val ware=auswahl?.takeIf { bild!=null && it in bild.waren }
    Column(Modifier.fillMaxSize().testTag("reichsvorschau").background(Tafel)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),
            horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            if (bild!=null && bild.namen.size>1) for ((id,name) in bild.namen) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(12.dp).background(bild.farben.getValue(id),RoundedCornerShape(50)))
                    Text(if (id==ich) "$name (du)" else name,color=Elfenbein,style=MaterialTheme.typography.labelLarge)
                }
            }
            if (bild!=null && bild.waren.isNotEmpty())
                Rohstofffilter(bild.waren,ware,{ auswahl=it },kette) { kette=!kette }
            else Text("Ertragsringe",color=Elfenbein,style=MaterialTheme.typography.titleMedium)
            if (bild!=null && bild.punkte.isNotEmpty())
                Reichsfilter("Saldo je Standort","reich-standortsaldo",jeStandort) { jeStandort=!jeStandort }
            if (plan!=null) {
                Text(if (jeStandort) "− Defizit" else "− Verbrauch",color=Minus)
                Text(if (jeStandort) "+ Überschuss" else "+ Produktion",color=Plus)
            } else Text("Mengen im eigenen Zug",color=Gold)
            if (bild!=null) {
                if (bild.land.kanten.isNotEmpty()) Text("━ Kutsche",color=Landweg)
                if (bild.see.kanten.isNotEmpty()) Text("━ Seeweg",color=Seeweg)
                if (bild.bahn.kanten.isNotEmpty()) Text("━ Bahn",color=Bahnweg)
                if (bild.spruenge.any { it.kanten>1 })
                    Text("Gestrichelt · übersprungene Kanten",color=Elfenbein,style=MaterialTheme.typography.labelMedium)
            }
        }
        when {
            bild==null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            bild.raster.rand.isEmpty() -> Text("Noch kein eigener Standort.",Modifier.padding(16.dp),color=Elfenbein)
            else -> Reichsausschnitt(bild,plan,ware,kette,jeStandort,verwalten,zeigen)
        }
    }
}

@Composable
private fun ColumnScope.Reichsausschnitt(karte: Reichskarte, plan: KapitelZugplan?,
                                        ware: Rohstoff?, kette: Boolean, jeStandort: Boolean,
                                        verwalten: (Bau)->Unit, zeigen: (KartenOrt)->Unit) {
    var zoom by remember(karte) { mutableFloatStateOf(1f) }
    var grad by remember(karte) { mutableFloatStateOf(0f) }
    var versatz by remember(karte) { mutableStateOf(Offset.Zero) }
    var wahl by remember(karte,ware,kette,jeStandort) { mutableStateOf<Reichspunkt?>(null) }
    val raster=karte.raster
    val betriebe=remember(karte,ware,kette,jeStandort) { karte.wirtschaft(ware,kette,jeStandort) }
    val wirtschaft=remember(betriebe) { betriebe.filter { it.bewegtWaren } }
    val treffer=remember(betriebe) { betriebe.associateBy { it.ziel.id } }
    val sichtbar=remember(karte,ware,treffer,jeStandort) {
        if (!jeStandort && ware==null) karte.punkte else karte.punkte.mapNotNull { p ->
            treffer[p.ziel.id] ?: p.takeIf { it.ziel.ecke!=null }
        }
    }
    val reihenfolge=remember(wirtschaft,wahl) { wirtschaft.indices.sortedByDescending { wirtschaft[it]==wahl } }
    // Ein Seeweg kann außen um die Ringe herumführen.
    val rand=remember(karte) {
        raster.rand+karte.see.spruenge.filter { it.kontrollpunkt!=null }.flatMap { u ->
            (1..7).map { u.punkt(it/8f) }
        }
    }
    val breite=remember(karte) { rand.maxOf { abs(it.x) }*2+1f }
    val tiefe=remember(karte) { rand.maxOf { abs(it.z) }*2+1f }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()
        .background(Brush.verticalGradient(listOf(Color(0xFF214747),Color(0xFF102C32))))
        .pointerInput(karte) {
            detectTransformGestures { mitte,pan,faktor,drehung ->
                val neu=(zoom*faktor).coerceIn(.6f,12f)
                val anker=mitte-Offset(size.width/2f,size.height/2f)
                versatz=anker+pan+(versatz-anker).drehen(drehung)*(neu/zoom)
                zoom=neu
                grad=(grad+drehung)%360f
            }
        }) {
        val dichte=LocalDensity.current.density
        val mass=minOf(constraints.maxWidth/breite,constraints.maxHeight/tiefe)*zoom*.94f
        val groesse=(mass/dichte*.72f).coerceIn(14f,42f).dp
        fun delta(p: BrettPunkt)=Offset(p.x,p.z).drehen(grad)*mass+versatz
        fun Modifier.an(p: BrettPunkt)=align(Alignment.Center).absoluteOffset {
            val d=delta(p)
            IntOffset(d.x.roundToInt(),d.y.roundToInt())
        }
        Canvas(Modifier.matchParentSize().testTag("reichskarte")) {
            fun pixel(p: BrettPunkt)=center+delta(p)
            for ((f,farbe) in karte.boden) {
                val e=f.ecken().map { pixel(raster.punkt(it)) }
                feldZeichnen(e,farbe)
                feldZeichnen(e,Tafel.copy(alpha=.28f),Stroke(1.dp.toPx()))
            }
            for (l in karte.ringe) {
                val a=pixel(l.von)
                val b=pixel(l.bis)
                drawLine(Tafel,a,b,3.5.dp.toPx(),StrokeCap.Round)
                val farbe=if (karte.namen.size>1) l.farbe else if (l.breite>.09f) Gold else Elfenbein
                drawLine(farbe,a,b,if (l.breite>.09f) 2.2.dp.toPx() else 1.4.dp.toPx(),StrokeCap.Round)
            }
            fun weg(a: Offset,b: Offset,farbe: Color) {
                drawLine(Tafel,a,b,5.dp.toPx(),StrokeCap.Round)
                drawLine(farbe,a,b,3.dp.toPx(),StrokeCap.Round)
            }
            val gestrichelt=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),5.dp.toPx()))
            for (u in karte.spruenge) {
                val a=pixel(u.von)
                val b=pixel(u.bis)
                val farbe=when (u) {
                    in karte.see.spruenge -> Seeweg
                    in karte.bahn.spruenge -> Bahnweg
                    else -> Landweg
                }
                if (u.kanten==1) {
                    weg(a,b,farbe)
                    continue
                }
                val pfad=Path().apply {
                    moveTo(a.x,a.y)
                    val p=u.kontrollpunkt?.let(::pixel)
                    if (p==null) lineTo(b.x,b.y) else quadraticTo(p.x,p.y,b.x,b.y)
                }
                drawPath(pfad,Tafel,style=Stroke(4.dp.toPx(),cap=StrokeCap.Round,pathEffect=gestrichelt))
                drawPath(pfad,farbe,style=Stroke(2.dp.toPx(),cap=StrokeCap.Round,pathEffect=gestrichelt))
            }
            for (kante in karte.wege)
                weg(pixel(raster.punkt(kante.anfang)),pixel(raster.punkt(kante.ende)),
                    when (kante) {
                        in karte.see.kanten -> Seeweg
                        in karte.bahn.kanten -> Bahnweg
                        else -> Landweg
                    })
            wahl?.let { drawCircle(Gold,groesse.toPx()*.68f,pixel(it.ort),style=Stroke(2.dp.toPx())) }
        }
        for (u in karte.spruenge) if (u.kanten>1) {
            val (art,farbe)=when (u) {
                in karte.see.spruenge -> "Seeweg" to Seeweg
                in karte.bahn.spruenge -> "Bahn" to Bahnweg
                else -> "Kutsche" to Landweg
            }
            Text(u.kanten.toString(),Modifier.an(u.mitte).background(Tafel,RoundedCornerShape(10.dp))
                .padding(horizontal=5.dp).semantics {
                    contentDescription="$art · ${u.kanten} Kanten abgekürzt"
                },color=farbe,style=MaterialTheme.typography.labelSmall)
        }
        for (p in sichtbar) key(p.ziel.id) {
            val ziel=p.ziel
            // Standorte und Ritter bleiben als Orientierung an den Wegen erkennbar.
            val platz=if (ware!=null && ziel.id !in treffer) Modifier.an(p.ort).alpha(.4f)
            else Modifier.an(p.ort).testTag("reich-ort-${ziel.id}").semantics {
                contentDescription=if (ziel.besitzer==karte.ich) ziel.titel()
                    else "${karte.namen.getValue(ziel.besitzer)} · ${ziel.titel()}"
            }.clickable { wahl=if (wahl==p) null else p }
            Box(platz) {
                if (ziel is Bau) ziel.PlanBild(groesse)
                else Image(rememberSpielIcon(R.drawable.katalog_ritter,40.dp),null,Modifier.size(groesse))
                if (karte.namen.size>1) Box(Modifier.align(Alignment.TopEnd).size(9.dp)
                    .background(karte.farben.getValue(ziel.besitzer),RoundedCornerShape(50))
                    .border(1.dp,Tafel,RoundedCornerShape(50)))
            }
        }
        // Die tatsächlichen Breiten hängen von Schriftgröße, Rezept und Menge ab.
        // Belegte Plätze bleiben auch nach Drehung und Zoom für Gebäude frei.
        Layout(modifier=Modifier.matchParentSize(),content={
            for (p in wirtschaft) key(p.ziel.id) {
                Box(Modifier.testTag("reich-schild-${p.ziel.id}").background(Tafel,RoundedCornerShape(6.dp))
                    .clickable { wahl=p }.padding(horizontal=4.dp,vertical=1.dp)) {
                    Warenzeichen(p,jeStandort,aufKarte=true)
                }
            }
        }) { messbar,grenzen ->
            val schilder=messbar.map { it.measure(Constraints()) }
            val breitePx=grenzen.maxWidth
            val hoehePx=grenzen.maxHeight
            layout(breitePx,hoehePx) {
                val mitte=Offset(breitePx/2f,hoehePx/2f)
                val radius=groesse.toPx()/2f
                val platz=sichtbar.mapTo(mutableListOf()) { Rect(mitte+delta(it.ort),radius) }
                for (u in karte.spruenge) if (u.kanten>1) platz.add(Rect(mitte+delta(u.mitte),11.dp.toPx()))
                val taste=48.dp.toPx()
                platz.add(Rect(breitePx-taste,0f,breitePx.toFloat(),taste))
                val abstand=radius+1.dp.toPx()
                for (nr in reihenfolge) {
                    val p=mitte+delta(wirtschaft[nr].ort)
                    val schild=schilder[nr]
                    val x=schild.width/2f
                    val y=schild.height.toFloat()
                    val unten=Rect(p.x-x,p.y+abstand,p.x+x,p.y+abstand+y)
                    val oben=unten.translate(0f,-2*abstand-y)
                    val rechts=Rect(p.x+abstand,p.y-y/2,p.x+abstand+2*x,p.y+y/2)
                    val links=rechts.translate(-2*(abstand+x),0f)
                    val ziel=listOf(unten,oben,rechts,links).firstOrNull { r ->
                        r.left>=0 && r.right<=breitePx && r.top>=0 && r.bottom<=hoehePx &&
                            platz.none { it.overlaps(r) }
                    } ?: continue
                    schild.place(ziel.left.roundToInt(),ziel.top.roundToInt())
                    platz.add(ziel.inflate(1.dp.toPx()))
                }
            }
        }
        IconButton({ zoom=1f; grad=0f; versatz=Offset.Zero; wahl=null },Modifier.align(Alignment.TopEnd)
            .semantics { contentDescription="Ansicht zurücksetzen" },
            colors=IconButtonDefaults.iconButtonColors(contentColor=Elfenbein)) { Symbol(Zeichen.LinksDrehen,22.dp) }
    }
    val p=wahl
    if (p==null && betriebe.isNotEmpty()) {
        // Auch wenn für Beschriftungen auf der Karte der Platz fehlt, bleibt jede Menge lesbar.
        LazyRow(Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=10.dp,vertical=5.dp),
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            items(betriebe,key={ it.ziel.id }) { punkt ->
                val bau=punkt.ziel as Bau
                Row(Modifier.testTag("reich-betrieb-${bau.id}").background(Color(0xFF204743),RoundedCornerShape(8.dp))
                    .clickable { wahl=punkt; zoom=1f; grad=0f; versatz=Offset.Zero }
                    .padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    bau.PlanBild(32.dp)
                    Column {
                        Text(bau.titel(),color=Elfenbein,style=MaterialTheme.typography.labelMedium)
                        if (punkt.bewegtWaren) Warenzeichen(punkt,jeStandort)
                        else if (plan!=null) Text("Kein Lauf geplant",color=Gold,style=MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).heightIn(min=48.dp).padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        if (p==null) {
            val ziel=if (jeStandort) "Standort" else "Betrieb"
            Text("$ziel antippen · Mit zwei Fingern zoomen und drehen",color=Elfenbein,style=MaterialTheme.typography.labelMedium)
        } else {
            TextButton({ wahl=null }) { Text("‹ Übersicht",color=Gold) }
            if (p.ziel.besitzer!=karte.ich) Text(karte.namen.getValue(p.ziel.besitzer),color=Gold)
            Text(p.ziel.titel(),color=Elfenbein,style=MaterialTheme.typography.titleSmall)
            if (p.ziel.besitzer==karte.ich) {
                if (p.bewegtWaren) Warenzeichen(p,jeStandort)
                else if (p.ziel is Truppe) Text(if (p.handelsbruecke) "Handelsbrücke" else "Am Kutschenweg",color=Gold)
                else if (plan!=null) Text("Keine Warenbewegung",color=Elfenbein)
                if (p.ziel is Bau) TextButton({ verwalten(p.ziel) }) { Text("Verwalten",color=Gold) }
            }
            TextButton({ p.ziel.kartenziel()?.let(zeigen) }) { Text("Auf Karte",color=Gold) }
        }
    }
}
