package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.*

@Composable
internal fun Warenwahl(waren: List<Rohstoff>, gewaehlt: Rohstoff, gibt: Boolean, vorrat: Map<Rohstoff,Int>?,
                       preise: Map<Rohstoff,Geld>, k: Kapitelstand, schliessen: ()->Unit, auswahl: (Rohstoff)->Unit) {
    AlertDialog(onDismissRequest=schliessen,containerColor=Handelsfarben.papier,
        title={ HandelsTitel(if (gibt) "Was gebe ich?" else "Was erhalte ich?") },
        confirmButton={ Nebentaste("Abbrechen",beiKlick=schliessen) },
        text={
            LazyVerticalGrid(GridCells.Adaptive(108.dp),Modifier.testTag("waren-liste"),
                verticalArrangement=Arrangement.spacedBy(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(waren,key={ it.name }) { w ->
                    Surface(onClick={ auswahl(w) },color=Handelsfarben.karte,contentColor=Handelsfarben.tinte,
                        shape=Handelsfarben.form,border=if (w==gewaehlt) BorderStroke(2.dp,Handelsfarben.aktiv)
                            else BorderStroke(1.dp,Handelsfarben.linie)) {
                        Column(Modifier.padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Image(rememberSpielIcon(w.rohstoffIconPfad(),56.dp),null,Modifier.size(56.dp))
                            Text(w.titel(),fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                            Text("Bestand ${vorrat?.getOrDefault(w,0) ?: "…"}",fontSize=12.sp,color=Handelsfarben.hinweis)
                            if (k.standard!=Standard.ROHSTOFF) Text(preise[w]?.anzeige(k) ?: "Kein Marktpreis",fontSize=12.sp)
                        }
                    }
                }
            }
        })
}

@Composable
private fun Eingabefeld(wert: String, titel: String, tag: String, modifier: Modifier, dezimal: Boolean,
                       aendern: (String)->Unit) {
    BasicTextField(wert,aendern,modifier.testTag(tag).semantics { contentDescription=titel },
        textStyle=LocalTextStyle.current.copy(fontWeight=FontWeight.Bold,fontSize=20.sp,
            color=Handelsfarben.tinte,textAlign=TextAlign.Center),
        keyboardOptions=KeyboardOptions(keyboardType=if (dezimal) KeyboardType.Decimal else KeyboardType.Number),
        singleLine=true,decorationBox={ feld ->
            Box(Modifier.fillMaxWidth().heightIn(min=44.dp),contentAlignment=Alignment.Center) { feld() }
        })
}

@Composable
internal fun HandelsMenge(tag: String, titel: String, menge: ()->Int, schritt: Int=1, setze: (Int)->Unit) {
    val n=menge()
    var leer by remember(n) { mutableStateOf(false) }
    Surface(Modifier.widthIn(max=218.dp).fillMaxWidth(),color=Handelsfarben.karte,contentColor=Handelsfarben.aktiv,
        shape=Handelsfarben.form,border=BorderStroke(1.dp,Color(0xFFC4CEC5))) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            @Composable fun Schritt(plus: Boolean) {
                val aktiv=if (plus) n<=Int.MAX_VALUE-schritt else n>schritt
                val name=if (plus) "erhöhen" else "verringern"
                Box(Modifier.widthIn(min=36.dp).heightIn(min=46.dp).testTag(if (plus) "$tag-plus" else "$tag-minus")
                    .semantics { contentDescription="$titel $name" }.clickable(enabled=aktiv,role=Role.Button) {
                        val jetzt=menge()
                        leer=false
                        if (plus && jetzt<=Int.MAX_VALUE-schritt) setze(jetzt+schritt)
                        if (!plus && jetzt>schritt) setze(jetzt-schritt)
                    },contentAlignment=Alignment.Center) {
                    Text(if (plus) "+" else "−",fontSize=22.sp,color=Handelsfarben.aktiv.copy(alpha=if (aktiv) 1f else .32f))
                }
            }
            Schritt(false)
            if (schritt==1) {
                Eingabefeld(if (leer) "" else "$n",titel,"$tag-menge",
                    Modifier.weight(1f).onFocusChanged { if (!it.isFocused) leer=false },false) {
                    leer=it.isEmpty()
                    it.toIntOrNull()?.takeIf { wert -> wert>0 }?.let(setze)
                }
            } else Text("$n",Modifier.weight(1f).testTag("$tag-menge"),textAlign=TextAlign.Center,
                color=Handelsfarben.tinte,fontWeight=FontWeight.Bold,fontSize=18.sp)
            Schritt(true)
        }
    }
}

@Composable
internal fun HandelsKarten(umkehren: ()->Unit, seite: @Composable (gibt: Boolean)->Unit) {
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            for (gibt in listOf(true,false)) {
                val farben=if (gibt) listOf(Color(0xFFFAEBDD),Color(0xFFFCF6ED))
                    else listOf(Color(0xFFE2EEE4),Color(0xFFF3F7F0))
                val ton=if (gibt) Handelsfarben.rost else Handelsfarben.aktiv
                Column(Modifier.weight(1f).background(Brush.verticalGradient(farben),Handelsfarben.form)
                    .border(1.dp,ton.copy(alpha=.22f),Handelsfarben.form).padding(horizontal=8.dp,vertical=10.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(if (gibt) "↗  Ich gebe" else "↙  Ich erhalte",color=ton,fontWeight=FontWeight.Bold,fontSize=15.sp)
                    seite(gibt)
                }
            }
        }
        Surface(onClick=umkehren,modifier=Modifier.size(44.dp).testTag("handel-umkehren")
            .semantics { contentDescription="Handelsrichtung umkehren" },shape=CircleShape,
            color=Handelsfarben.karte,contentColor=Handelsfarben.tinte,shadowElevation=3.dp,
            border=BorderStroke(1.dp,Handelsfarben.linie)) {
            Box(contentAlignment=Alignment.Center) { Symbol(Zeichen.Wechsel,23.dp) }
        }
    }
}

@Composable
private fun KartenKopf(titel: String, bild: Dp, tag: String, waehlen: (()->Unit)?=null, icon: @Composable ()->Unit) {
    val klick=if (waehlen!=null) Modifier.clickable(role=Role.Button,onClick=waehlen) else Modifier
    val rahmen=Modifier.fillMaxWidth().testTag(tag).then(klick).padding(horizontal=10.dp)
    if (bild<=52.dp) {
        Row(rahmen,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            Box(Modifier.size(bild),contentAlignment=Alignment.Center) { icon() }
            Spacer(Modifier.width(6.dp))
            Text(titel,Modifier.weight(1f,fill=false),fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold,
                fontSize=17.sp,textAlign=TextAlign.Center)
            if (waehlen!=null) Box(Modifier.rotate(90f)) { Symbol(Zeichen.Weiter,18.dp) }
        }
    } else Column(rahmen,horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.size(bild),contentAlignment=Alignment.Center) { icon() }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(titel,fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,
                fontSize=if (bild<80.dp) 17.sp else 21.sp,modifier=Modifier.weight(1f,fill=false))
            if (waehlen!=null) Box(Modifier.rotate(90f)) { Symbol(Zeichen.Weiter,18.dp) }
        }
    }
}

@Composable
private fun BestandsZeile(titel: String, vorher: String, nachher: String, gibt: Boolean) {
    FlowRow(horizontalArrangement=Arrangement.Center) {
        Text("$titel  ",fontSize=13.sp,color=Handelsfarben.hinweis)
        Text("$vorher → ",fontSize=13.sp,color=Handelsfarben.hinweis)
        Text(nachher,fontWeight=FontWeight.Bold,fontSize=13.sp,color=if (gibt) Handelsfarben.rost else Handelsfarben.aktiv)
    }
}

@Composable
internal fun WarenKarte(ware: Rohstoff, gibt: Boolean, bild: Dp, bestand: Int?, anzahl: Int?,
                        waehlen: ()->Unit, eingabe: (@Composable ()->Unit)?) {
    KartenKopf(ware.titel(),bild,if (gibt) "geben" else "nehmen",waehlen) {
        Image(rememberSpielIcon(ware.rohstoffIconPfad(),bild),null,Modifier.size(bild))
    }
    if (eingabe!=null) eingabe()
    else Box(Modifier.heightIn(min=46.dp),contentAlignment=Alignment.Center) {
        Text(anzahl?.toString() ?: "–",Modifier.testTag(if (gibt) "steg-abgabe" else "steg-erhalt"),
            fontSize=23.sp,fontWeight=FontWeight.Bold)
    }
    val danach=if (bestand!=null && anzahl!=null) bestand.toLong()+(if (gibt) -anzahl else anzahl) else null
    BestandsZeile("Bestand",bestand?.toString() ?: "…",danach?.toString() ?: "–",gibt)
}

@Composable
internal fun GeldKarte(k: Kapitelstand, runde: Int, gibt: Boolean, bild: Dp, konto: Geld, preis: Geld?,
                       eingabe: String, aendern: ((String)->Unit)?) {
    val gold=k.standard==Standard.GOLDSTANDARD
    val waehrung=if (gold) "Goldmark" else "Mark"
    KartenKopf(waehrung,bild,"geld-${k.standard}") {
        if (gold) Goldmuenze(k.muenzamt?.aktuell ?: Praegung(runde))
        else Image(painterResource(R.drawable.katalog_mark),null,Modifier.size(bild))
    }
    if (aendern!=null) Surface(Modifier.widthIn(max=218.dp).fillMaxWidth(),color=Handelsfarben.karte,
        shape=Handelsfarben.form,border=BorderStroke(1.dp,Color(0xFFC4CEC5))) {
        Eingabefeld(eingabe,"Gesamtpreis in $waehrung","markt:gesamtpreis",Modifier.heightIn(min=46.dp),true,aendern)
    } else Box(Modifier.heightIn(min=46.dp),contentAlignment=Alignment.Center) {
        Text(preis?.alsEingabe() ?: "–",fontWeight=FontWeight.Bold,fontSize=20.sp)
    }
    val danach=preis?.let { if (gibt) konto-it else konto+it }
    BestandsZeile("Guthaben",konto.alsEingabe(),danach?.anzeige(k) ?: "–",gibt)
}

@Composable
internal fun HandelsRichtung(aussen: Boolean, kauf: Boolean, wechseln: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFFEBE9DF),Handelsfarben.form).padding(4.dp)) {
        for (eingang in listOf(true,false)) {
            val aktiv=eingang==kauf
            val text=if (aussen) { if (eingang) "Import" else "Export" } else if (eingang) "Kaufen" else "Verkaufen"
            Surface(onClick={ wechseln(eingang) },modifier=Modifier.weight(1f)
                .testTag(if (aussen) "markt-$text" else if (eingang) "markt-KAUF" else "markt-VERKAUF")
                .semantics { selected=aktiv },shape=Handelsfarben.form,
                color=if (aktiv) Handelsfarben.gruen else Color.Transparent,
                contentColor=if (aktiv) Elfenbein else Handelsfarben.hinweis) {
                Box(Modifier.heightIn(min=42.dp),contentAlignment=Alignment.Center) {
                    Text(text,fontSize=15.sp,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun KursZeile(links: String, wert: String, rechts: String, vergleich: String, tausch: Boolean,
                       fest: Boolean?=null, sperren: ()->Unit={}, aktion: String?=null, aktiv: Boolean=true,
                       anwenden: ()->Unit={}) {
    Surface(Modifier.fillMaxWidth(),color=Handelsfarben.karte,contentColor=Handelsfarben.tinte,
        shape=Handelsfarben.form,border=BorderStroke(1.dp,Handelsfarben.linie)) {
        Row(Modifier.padding(6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            @Composable fun Wert(label: String, text: String, tag: Modifier=Modifier) {
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(label,color=Handelsfarben.hinweis,textAlign=TextAlign.Center,fontSize=12.sp)
                    Text(text,tag,fontWeight=FontWeight.Bold,fontSize=17.sp,textAlign=TextAlign.Center)
                }
            }
            Wert(links,wert,if (tausch) Modifier.testTag("tauschverhaeltnis") else Modifier)
            if (fest!=null) IconToggleButton(fest,{ sperren() },Modifier.testTag("kurs-sperren")
                .semantics { contentDescription=if (fest) "Verhältnis lösen" else "Verhältnis fixieren" }) {
                Canvas(Modifier.size(22.dp)) {
                    val farbe=if (fest) Handelsfarben.aktiv else Handelsfarben.hinweis
                    val linie=androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx())
                    drawRoundRect(farbe,androidx.compose.ui.geometry.Offset(size.width*.16f,size.height*.43f),
                        androidx.compose.ui.geometry.Size(size.width*.68f,size.height*.48f),
                        androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),style=linie)
                    drawArc(farbe,if (fest) 180f else 210f,if (fest) 180f else 150f,false,
                        androidx.compose.ui.geometry.Offset(size.width*.31f,size.height*(if(fest) .13f else .03f)),
                        androidx.compose.ui.geometry.Size(size.width*.38f,size.height*.61f),style=linie)
                    drawCircle(farbe,1.7.dp.toPx(),center.copy(y=size.height*.67f))
                }
            }
            VerticalDivider(Modifier.height(36.dp),color=Handelsfarben.linie)
            Wert(rechts,vergleich)
            if (aktion!=null) OutlinedButton(anwenden,enabled=aktiv,shape=Handelsfarben.form,
                contentPadding=PaddingValues(horizontal=8.dp),colors=ButtonDefaults.outlinedButtonColors(contentColor=Handelsfarben.aktiv)) {
                Text(aktion,fontSize=13.sp)
            }
        }
    }
}
