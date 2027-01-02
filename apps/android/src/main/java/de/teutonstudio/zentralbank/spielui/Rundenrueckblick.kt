package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.ablauf.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rememberSpielIcon
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.rohstoffIconPfad
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.LocalPartieKamera
import de.teutonstudio.zentralbank.spielbrett.SpielerPalette

private val Papier=Color(0xFFFAF7EB)
private val Reihe=Color(0xFFEEECDD)
private val Auswahl=Color(0xFFFFEDBE)
private val Rand=Color(0xFFBE8230)
private val Fuss=Color(0xFFE2EFE5)
private val Aktiv=Color(0xFF0D644E)
private val Linie=Color(0xFFDCDACC)
private val Leise=Color(0xFF50675E)
private val Spalten=RueckblickFilter.entries.drop(1)
private val Wappenform=GenericShape { size,_ ->
    val w=size.width
    val h=size.height
    moveTo(0f,0f); lineTo(w,0f); lineTo(w,h*.6f)
    quadraticBezierTo(w,h*.8f,w/2,h)
    quadraticBezierTo(0f,h*.8f,0f,h*.6f)
    close()
}

@Composable
internal fun KlassischerRundenwechsel(
    bericht: Rundenrueckblick?, bereit: Boolean, karte: KartenHexagon?, lokal: Boolean, aufraeumen: ()->Unit,
) {
    val kamera=LocalPartieKamera.current
    val zeigen=if (kamera!=null && karte!=null) rememberPlankamera(kamera,karte,bericht?.zugId ?: 0L) else null
    Rundenwechsel(bericht,bereit,lokal,if (zeigen==null) null else { ort -> aufraeumen(); zeigen(ort) })
}

/** Das Quittieren löst keine Spielaktion aus. Auch Polling und Phasenwechsel im selben Zug
 * dürfen den Dialog nicht neu öffnen. Der Rückgabewert reiht die übrigen Zugmeldungen ein. */
@Composable
internal fun Rundenwechsel(bericht: Rundenrueckblick?, bereit: Boolean, lokal: Boolean, zeigen: ((KartenOrt)->Unit)?): Boolean {
    var gelesen by rememberSaveable { mutableStateOf<String?>(null) }
    if (!bereit || bericht==null || bericht.zuege.isEmpty()) return false
    val kennung="${bericht.zugId}:${bericht.spieler.wert}"
    if (gelesen==kennung) return false
    BrettBeiEreignisPausieren()
    key(kennung) {
        var uebergeben by rememberSaveable { mutableStateOf(false) }
        if (lokal && !uebergeben && bericht.zuege.any { !it.bot && it.spieler!=bericht.spieler }) {
            Uebergabe(bericht) { uebergeben=true }
        } else RueckblickDialog(bericht,zeigen) { gelesen=kennung }
    }
    return true
}

@Composable
private fun Uebergabe(r: Rundenrueckblick, oeffnen: ()->Unit) {
    Dialog(onDismissRequest={},properties=DialogProperties(usePlatformDefaultWidth=false,
        dismissOnClickOutside=false,dismissOnBackPress=false)) {
        Column(Modifier.fillMaxSize().background(Tannengruen).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(14.dp,Alignment.CenterVertically)) {
            Wappen(r.name,Gold,50.dp)
            Text("Gerät an ${r.name} übergeben",color=Elfenbein,fontSize=24.sp,
                fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold)
            Text("Runde ${r.runde}",color=Gold)
            Button(oeffnen,colors=ButtonDefaults.buttonColors(Gold,Tannengruen)) { Text("Rückblick öffnen") }
        }
    }
}

@Composable
private fun RueckblickDialog(r: Rundenrueckblick, zeigen: ((KartenOrt)->Unit)?, fertig: ()->Unit) {
    var index by rememberSaveable { mutableIntStateOf(-1) }
    var filter by rememberSaveable { mutableStateOf(RueckblickFilter.ALLE) }
    val zug=r.zuege.getOrNull(index)
    val gruppen=remember(zug) { zug?.aktionen.orEmpty().groupingBy { it.filter }.eachCount() }
    val gesamt=zug?.aktionen?.size ?: r.zuege.sumOf { it.aktionen.size }
    val treffer=gruppen[filter]?.let { "$it von " }.orEmpty()
    val hinweis=if (zug!=null) "${zug.name} · Runde ${zug.runde} · $treffer"
        else (if (r.zuege.first().spieler==r.spieler) "Seit deinem letzten Zug" else "Seit Spielbeginn")+
            " · ${r.zuege.size} "+if (r.zuege.size==1) "Zug · " else "Züge · "
    val zurueck={ index=-1; filter=RueckblickFilter.ALLE }
    val ortZeigen: ((KartenOrt)->Unit)?=zeigen?.let { kamera -> { ort -> fertig(); kamera(ort) } }
    val vergleich=rememberLazyListState()
    SpielDialog(onDismissRequest={ if (zug==null) fertig() else zurueck() },
        properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,dismissOnClickOutside=false)) {
        // Das Fenster bleibt bildschirmfüllend. Sonst kann die Tabellenhöhe beim
        // Nachmessen selbst den Wechsel zwischen kompakter und hoher Ansicht auslösen.
        Surface(Modifier.fillMaxSize().safeDrawingPadding().wrapContentSize()
            .padding(8.dp).widthIn(max=930.dp).fillMaxWidth().testTag("rueckblick"),
            shape=RoundedCornerShape(19.dp),color=Papier,contentColor=Tannengruen) {
            BoxWithConstraints {
                val fensterbreite=maxWidth
                val schmal=maxWidth<530.dp
                val flach=maxHeight<480.dp
                val rand=if (schmal) 6.dp else 16.dp
                Column {
                    Row(Modifier.fillMaxWidth().background(Tannengruen).padding(if (flach) 7.dp else 14.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (zug==null) "Rundenrückblick" else "Einzelzüge",color=Elfenbein,
                                fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold,
                                fontSize=if (schmal || flach) 19.sp else 27.sp)
                            Text(hinweis+gesamt+if(gesamt==1) " Aktion" else " Aktionen",
                                color=Gold,fontSize=if (schmal) 11.sp else 13.sp,lineHeight=16.sp)
                        }
                        if (!schmal) Wappen(r.name,Gold,32.dp)
                        Column(Modifier.widthIn(max=if(schmal) 95.dp else 200.dp)) {
                            Text(r.name,color=Elfenbein,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text("Am Zug · Runde ${r.runde}",color=Gold,fontSize=12.sp,lineHeight=14.sp)
                        }
                    }
                    if (zug==null) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=rand).height(if (flach) 28.dp else 42.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            if (!schmal) Text("Spieler",Modifier.weight(1.45f),color=Leise,fontSize=13.sp)
                            for (f in Spalten) Row(Modifier.weight(f.breite),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterHorizontally)) {
                                if (fensterbreite>620.dp) Symbol(f.symbol,17.dp)
                                Text(f.titel,color=Leise,fontSize=if (schmal) 11.sp else 13.sp,fontWeight=FontWeight.SemiBold)
                            }
                        }
                        LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false).padding(horizontal=rand),state=vergleich) {
                            itemsIndexed(r.zuege) { i,z ->
                                HorizontalDivider(color=Linie)
                                fun oeffnen(f: RueckblickFilter) { index=i; filter=f }
                                if (schmal) Person(z,z.spieler==r.spieler,Modifier.fillMaxWidth(),true) { oeffnen(RueckblickFilter.ALLE) }
                                Row(Modifier.fillMaxWidth().heightIn(min=if(schmal || flach) 48.dp else 70.dp),
                                    verticalAlignment=Alignment.CenterVertically) {
                                    if (!schmal) Person(z,z.spieler==r.spieler,Modifier.weight(1.45f),false) { oeffnen(RueckblickFilter.ALLE) }
                                    for (f in Spalten) {
                                        val aktionen=remember(z,f) { z.aktionen.filter { it.filter==f } }
                                        Zelle(aktionen,Modifier.weight(f.breite).testTag("rueckblick-$i-${f.name}"),
                                            f,ortZeigen) { oeffnen(f) }
                                    }
                                }
                            }
                        }
                    } else {
                        val rollen=rememberScrollState()
                        val breite=maxOf(if (schmal) 91.dp else 122.dp,(fensterbreite-rand*2)/r.zuege.size)
                        LaunchedEffect(index,breite) {
                            if (rollen.maxValue>0 && r.zuege.size>1) rollen.scrollTo(
                                (rollen.maxValue.toLong()*index/(r.zuege.size-1)).toInt())
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal=rand,vertical=if (flach) 2.dp else 9.dp)
                            .horizontalScroll(rollen)) {
                            r.zuege.forEachIndexed { i,z ->
                                Person(z,z.spieler==r.spieler,Modifier.width(breite).testTag("rueckblick-spieler-$i"),
                                    false,i==index) {
                                    index=i
                                    if (z.aktionen.none { it.filter==filter }) filter=RueckblickFilter.ALLE
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal=rand).padding(bottom=if (flach) 3.dp else 9.dp),
                            horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            for (f in RueckblickFilter.entries) {
                                val n=if (f==RueckblickFilter.ALLE) gesamt else gruppen[f] ?: 0
                                Filtertaste(f,n,filter==f,Modifier.weight(f.breite),fensterbreite<650.dp) { filter=f }
                            }
                        }
                        HorizontalDivider(color=Linie)
                        key(index,filter) {
                            val sichtbar=remember(zug,filter) { zug.aktionen.withIndex().filter {
                                filter==RueckblickFilter.ALLE || it.value.filter==filter
                            } }
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max=if(schmal) 350.dp else 332.dp)
                                .weight(1f,fill=false).padding(horizontal=rand).testTag("rueckblick-liste")) {
                                if (sichtbar.isEmpty()) item {
                                    Text("Keine öffentlichen Aktionen",Modifier.padding(20.dp),color=Leise)
                                }
                                itemsIndexed(sichtbar) { i,schritt ->
                                    if (i>0) HorizontalDivider(color=Linie)
                                    Schritt(schritt.index+1,schritt.value,fensterbreite<630.dp,ortZeigen)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().background(Fuss).padding(horizontal=rand,vertical=if(flach) 2.dp else 9.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        if (zug!=null) {
                            TextButton(zurueck,colors=ButtonDefaults.textButtonColors(contentColor=Aktiv)) {
                                Symbol(Zeichen.Zurueck,18.dp); Spacer(Modifier.width(4.dp)); Text("Vergleich")
                            }
                            Spacer(Modifier.weight(1f))
                        } else Text(if (zeigen!=null && r.zuege.any { z -> z.aktionen.any { it.bau!=null && it.ort!=null } })
                            "Gebäude antippen für Kartenansicht" else "Spieler oder Aktion antippen",Modifier.weight(1f),color=Leise,
                            fontSize=if(schmal) 12.sp else 14.sp,lineHeight=16.sp)
                        Button(fertig,Modifier.heightIn(min=46.dp),colors=ButtonDefaults.buttonColors(Aktiv,Elfenbein)) {
                            Text("Zum Zug"); Spacer(Modifier.width(6.dp)); Symbol(Zeichen.Pfeil)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Wappen(name: String, farbe: Color, groesse: Dp) {
    Box(Modifier.size(groesse,groesse*1.14f).background(farbe,Wappenform).padding(bottom=3.dp),
        contentAlignment=Alignment.Center) {
        Text(name.take(1).uppercase(),fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,
            color=if (farbe==Gold) Tannengruen else Elfenbein,fontSize=(groesse.value*.58f).sp)
    }
}

@Composable
private fun Person(z: Zugbericht,ich: Boolean,modifier: Modifier,zeile: Boolean,aktiv: Boolean?=null,klick: ()->Unit) {
    val rahmen=RoundedCornerShape(10.dp)
    Row(modifier.padding(horizontal=2.dp).clip(rahmen)
        .then(if (aktiv==true) Modifier.background(Auswahl).border(1.dp,Rand,rahmen) else Modifier)
        .semantics { if (aktiv!=null) selected=aktiv }.clickable(role=Role.Button,onClick=klick)
        .heightIn(min=if (zeile) 44.dp else 54.dp).padding(horizontal=4.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        Wappen(z.name,SpielerPalette[(z.farbe?.ordinal ?: z.spieler.wert.hashCode()).mod(SpielerPalette.size)],if(zeile) 21.dp else 26.dp)
        Column(Modifier.weight(1f,fill=false)) {
            Text(z.name,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=14.sp,fontWeight=FontWeight.Bold)
            if (!zeile) Text((if(ich) "Du · " else "")+"Runde ${z.runde}",color=Leise,fontSize=11.sp,lineHeight=13.sp)
        }
        if (zeile) Text((if(ich) "Du · " else "")+"Runde ${z.runde}",color=Leise,fontSize=12.sp)
        if (z.bot) Box(Modifier.semantics { contentDescription="Bot" }) { Symbol(Zeichen.Roboter,16.dp) }
        if (zeile) { Spacer(Modifier.weight(1f)); Symbol(Zeichen.Weiter,16.dp) }
    }
}

@Composable
private fun Filtertaste(f: RueckblickFilter,n: Int,aktiv: Boolean,modifier: Modifier,kompakt: Boolean,klick: ()->Unit) {
    val text=when { aktiv -> Elfenbein; n==0 -> Leise; else -> Tannengruen }
    val hintergrund=when { aktiv -> Aktiv; n==0 -> Papier; else -> Reihe }
    val zahl: @Composable ()->Unit={
        Box(Modifier.size(21.dp).background(if(aktiv) Gold else Papier,CircleShape),contentAlignment=Alignment.Center) {
            Text("$n",fontSize=11.sp,color=Tannengruen,fontWeight=FontWeight.Bold,maxLines=1)
        }
    }
    CompositionLocalProvider(LocalContentColor provides text) {
        Column(modifier.testTag("rueckblick-filter-${f.name}").clip(RoundedCornerShape(10.dp)).background(hintergrund)
            .semantics { selected=aktiv }.clickable(n>0,role=Role.Button,onClick=klick)
            .heightIn(min=46.dp).padding(vertical=3.dp),horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.Center) {
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
                Symbol(f.symbol,17.dp)
                if (!kompakt) Text(f.titel,fontSize=13.sp,fontWeight=FontWeight.SemiBold,maxLines=1)
                zahl()
            }
            if (kompakt) Text(f.titel,fontSize=11.sp,lineHeight=14.sp,maxLines=1)
        }
    }
}

/** Eine Aktion bleibt immer als Ganzes sichtbar. Bei Überlauf erhält der Rest seinen
 * eigenen Zähler neben dem letzten passenden Symbol, auch bei größerer Systemschrift. */
@Composable
private fun Zelle(
    aktionen: List<Rundenaktion>, modifier: Modifier, f: RueckblickFilter,
    zeigen: ((KartenOrt)->Unit)?, oeffnen: ()->Unit,
) {
    if (aktionen.isEmpty()) {
        Box(modifier,contentAlignment=Alignment.Center) { Text("–",color=Leise) }
        return
    }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(8.dp)).clickable(
        onClickLabel="${f.titel} · ${aktionen.size} anzeigen",role=Role.Button,onClick=oeffnen)
        .heightIn(min=48.dp),contentAlignment=Alignment.Center) {
        val platz=maxWidth
        val knapp=platz<100.dp
        androidx.compose.ui.layout.SubcomposeLayout { grenzen ->
            val frei=Constraints()
            val elemente=mutableListOf<androidx.compose.ui.layout.Placeable>()
            var breite=0
            val luecke=3.dp.roundToPx()
            val reserve=if(aktionen.size>1) 32.dp.roundToPx() else 0
            for ((i,a) in aktionen.withIndex()) {
                val bild=subcompose(i) { Piktogramm(a,if (knapp) 29.dp else 36.dp,false,zeigen) }
                    .single().measure(frei)
                if (breite+bild.width>grenzen.maxWidth) break
                elemente+=bild
                breite+=bild.width+luecke
            }
            if (elemente.size<aktionen.size) {
                while (elemente.size>1 && breite+reserve>grenzen.maxWidth)
                    breite-=elemente.removeAt(elemente.lastIndex).width+luecke
                if (elemente.isEmpty() || breite+reserve>grenzen.maxWidth) {
                    elemente.clear()
                    val kompakt=subcompose("kurz") { Piktogramm(aktionen.first(),26.dp,true,zeigen) }
                        .single().measure(Constraints(maxWidth=(grenzen.maxWidth-reserve).coerceAtLeast(1)))
                    elemente+=kompakt
                    breite=kompakt.width+luecke
                }
                val weitere=aktionen.size-elemente.size
                if (weitere>0) {
                    val zahl=subcompose("mehr") {
                        Box(Modifier.widthIn(min=28.dp).height(28.dp).background(Auswahl,RoundedCornerShape(9.dp))
                            .border(1.dp,Rand,RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center) {
                            Text("+$weitere",fontSize=12.sp,fontWeight=FontWeight.Bold,maxLines=1)
                        }
                    }.single().measure(Constraints(maxWidth=(grenzen.maxWidth-breite).coerceAtLeast(1)))
                    elemente+=zahl
                }
            }
            val h=elemente.maxOf { it.height }
            layout(elemente.sumOf { it.width }+luecke*(elemente.size-1),h) {
                var x=0
                for (e in elemente) { e.placeRelative(x,(h-e.height)/2); x+=e.width+luecke }
            }
        }
    }
}

@Composable
private fun Piktogramm(a: Rundenaktion, groesse: Dp, kurz: Boolean, zeigen: ((KartenOrt)->Unit)?, detail: Boolean=false) {
    val ort=a.ort
    val bild=if (a.bohrinsel) R.drawable.wirtschaftseinheit_bohrinsel else a.bau?.planbild(a.modern)
    @Composable fun bildchen(id: Int) {
        Image(rememberSpielIcon(id,groesse),null,Modifier.size(groesse))
    }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center,
        modifier=Modifier.semantics { contentDescription=a.beschreibung() }) {
        when {
            bild!=null || a.bau!=null || a.filter==RueckblickFilter.BAUTEN -> {
                if (!kurz) Symbol(when(a.art) {
                    Vorgang.BAU -> Zeichen.Neu
                    Vorgang.ABRISS,Vorgang.ZERSTOEREN -> Zeichen.Abriss
                    Vorgang.UMZUG -> Zeichen.Wechsel
                    Vorgang.SCHIENEN -> Zeichen.Schienen
                    else -> Zeichen.Hammer
                },16.dp)
                val sprung=if (ort!=null && zeigen!=null) Modifier.testTag("rueckblick-wo")
                    .clickable(onClickLabel="Wo?",role=Role.Button) { zeigen(ort) } else Modifier
                Row(sprung,verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(if(kurz) groesse else 44.dp),contentAlignment=Alignment.Center) {
                        if (bild!=null) bildchen(bild) else Symbol(if(a.art==Vorgang.SCHIENEN) Zeichen.Schienen else Zeichen.Bauen,groesse)
                    }
                    if (detail && ort!=null && zeigen!=null) {
                        Symbol(Zeichen.Standort,18.dp)
                        a.nummer?.let { Text("$it",fontSize=13.sp) }
                    }
                }
            }
            a.fahrzeug!=null -> {
                if (!kurz && a.art==Vorgang.MARSCH) Text("${a.menge}",fontWeight=FontWeight.Bold)
                bildchen(requireNotNull(a.fahrzeug).rueckblickBild)
                if (!kurz && ort!=null) { Symbol(Zeichen.Pfeil,16.dp); Symbol(Zeichen.Standort,17.dp); a.zielnummer?.let { Text("$it",fontSize=13.sp) } }
            }
            a.geben!=null || a.nehmen!=null -> {
                a.geben?.let {
                    if (!kurz) Text("${a.menge}",fontWeight=FontWeight.Bold,maxLines=1)
                    bildchen(it.rohstoffIconPfad())
                }
                if (!kurz && a.geben!=null && a.nehmen!=null) Symbol(Zeichen.Wechsel,16.dp)
                if (!kurz || a.geben==null) a.nehmen?.let {
                    if (!kurz) Text("${a.gegenmenge}",fontWeight=FontWeight.Bold,maxLines=1)
                    bildchen(it.rohstoffIconPfad())
                }
                if (!kurz && a.filter==RueckblickFilter.TRANSPORT) { Symbol(Zeichen.Pfeil,16.dp); Symbol(Zeichen.Lager,18.dp); a.zielnummer?.let { Text("$it",fontSize=13.sp) } }
            }
            else -> Symbol(if(a.betrag!=null) Zeichen.Finanzen else a.filter.symbol,groesse*.75f)
        }
    }
}

@Composable
private fun Schritt(nr: Int, a: Rundenaktion, schmal: Boolean, zeigen: ((KartenOrt)->Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min=76.dp).padding(vertical=7.dp),
        horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
        Text("$nr",Modifier.width(22.dp),color=Leise,fontSize=13.sp)
        Column(Modifier.width(63.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Symbol(a.filter.symbol)
            Text(a.filter.titel,fontSize=11.sp,color=Leise)
        }
        val symbole: @Composable ()->Unit={
            Box(Modifier.fillMaxWidth().heightIn(min=54.dp).background(Reihe,RoundedCornerShape(11.dp)),
                contentAlignment=Alignment.Center) {
                Piktogramm(a,if (schmal) 30.dp else 40.dp,false,zeigen,detail=true)
            }
        }
        val text=a.beschreibung()
        if (schmal) Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
            symbole()
            Text(text,fontSize=13.sp,lineHeight=17.sp)
        } else {
            Box(Modifier.weight(1.1f)) { symbole() }
            Text(text,Modifier.weight(1f),fontSize=14.sp,lineHeight=19.sp)
        }
    }
}
