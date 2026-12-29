package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import de.teutonstudio.zentralbank.spielbrett.kapitelfarbe

internal object Handelsfarben {
    val papier = Color(0xFFF8F6EE)
    val karte = Color(0xFFFFFEF9)
    val linie = Color(0xFFDCDCD0)
    val tinte = Color(0xFF143932)
    val hinweis = Color(0xFF506860)
    val gruen = Color(0xFF103A33)
    val aktiv = Color(0xFF12654F)
    val gold = Color(0xFFFFDB89)
    val rost = Color(0xFFA7411B)
    val form = RoundedCornerShape(12.dp)
}

internal enum class Handelsseite(val titel: String, val zeichen: Zeichen, val tag: String) {
    INNEN("Inland",Zeichen.Handel,"handel-innen"), AUSSEN("Ausland",Zeichen.Welt,"handel-aussen"),
    ANGEBOTE("Angebote",Zeichen.Blatt,"handel-angebote"), ARCHIV("Archiv",Zeichen.Buch,"handel-archiv")
}

@Composable
internal fun Handelsseiten(aktuell: Handelsseite, eingang: Int, standard: Standard, runde: Int,
                           wechseln: (Handelsseite)->Unit) {
    val gold=Handelsfarben.gold
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val platz=maxWidth / LocalDensity.current.fontScale
        val klein=platz<580.dp
        val symbole=platz>=800.dp
        @Composable fun Marke() {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                if (symbole) Box(Modifier.size(42.dp).border(1.dp,gold,CircleShape),contentAlignment=Alignment.Center) {
                    CompositionLocalProvider(LocalContentColor provides gold) { Symbol(Zeichen.Waage,28.dp) }
                }
                Column {
                    Text("Handel",Modifier.semantics { heading() },fontFamily=FontFamily.Serif,
                        fontWeight=FontWeight.Bold,fontSize=if (klein) 20.sp else 25.sp,color=Elfenbein)
                    Text("Runde $runde",fontSize=12.sp,color=gold)
                }
            }
        }
        @Composable fun Kapitel() {
            Column(Modifier.border(1.dp,gold.copy(alpha=.65f),Handelsfarben.form).padding(horizontal=10.dp,vertical=4.dp)) {
                Text("Kapitel ${standard.ordinal+1}",fontSize=11.sp,color=gold)
                Text(standard.titel,fontSize=13.sp,fontWeight=FontWeight.Bold,color=Elfenbein)
            }
        }
        @Composable fun Reiter() {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (seite in Handelsseite.entries) {
                    val aktiv=seite==aktuell
                    val farbe=if (aktiv) gold else Elfenbein
                    Box(Modifier.testTag(seite.tag).selectable(aktiv,role=Role.Tab) { wechseln(seite) }
                        .background(if (aktiv) Color.White.copy(alpha=.06f) else Color.Transparent)) {
                        Row(Modifier.heightIn(min=if(klein) 46.dp else 60.dp)
                            .padding(horizontal=if (symbole) 13.dp else if (klein) 6.dp else 9.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                            if (symbole) CompositionLocalProvider(LocalContentColor provides farbe) { Symbol(seite.zeichen,18.dp) }
                            Text(seite.titel,fontSize=if (klein) 12.sp else 15.sp,color=farbe,
                                fontWeight=if (aktiv) FontWeight.Bold else FontWeight.Medium)
                            if (seite==Handelsseite.ANGEBOTE && eingang>0)
                                Text("$eingang",Modifier.background(gold,CircleShape).padding(horizontal=6.dp,vertical=1.dp),
                                    fontSize=12.sp,color=Handelsfarben.gruen,fontWeight=FontWeight.Bold)
                        }
                        if (aktiv) Spacer(Modifier.matchParentSize().wrapContentHeight(Alignment.Bottom)
                            .height(3.dp).background(gold))
                    }
                }
            }
        }
        if (klein && LocalConfiguration.current.screenHeightDp<540) Row(Modifier.fillMaxWidth(),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
            Box(Modifier.weight(1f)) { Reiter() }
            if (platz>=425.dp) Kapitel()
        } else if (klein) Column {
            Row(Modifier.fillMaxWidth().padding(top=6.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.SpaceBetween) { Marke(); Kapitel() }
            Reiter()
        } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
            verticalAlignment=Alignment.CenterVertically) {
            Marke()
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center) { Reiter() }
            Kapitel()
        }
    }
}

@Composable
internal fun HandelsTitel(text: String, modifier: Modifier=Modifier) {
    Text(text,modifier.semantics { heading() },fontSize=21.sp,fontWeight=FontWeight.Bold,
        fontFamily=FontFamily.Serif,color=Handelsfarben.tinte)
}

@Composable
internal fun HandelspartnerBild(z: SpielZustand, id: SpielerId?, bild: Int=R.drawable.katalog_marktplatz) {
    if (id==null) Image(painterResource(bild),null,Modifier.size(40.dp))
    else {
        val farbe=z.kapitelfarbe(id)
        Box(Modifier.size(40.dp),
            contentAlignment=Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val w=size.width
                val h=size.height
                val schild=androidx.compose.ui.graphics.Path().apply {
                    moveTo(.5f*w,.04f*h)
                    lineTo(.90f*w,.12f*h)
                    cubicTo(.91f*w,.64f*h,.88f*w,.72f*h,.50f*w,.96f*h)
                    cubicTo(.12f*w,.72f*h,.09f*w,.64f*h,.10f*w,.12f*h)
                    close()
                }
                drawPath(schild,farbe)
                drawPath(schild,Color(0xFFA27535),style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                drawPath(schild,Handelsfarben.gold,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            val name=z.spieler.firstOrNull { it.id==id }?.name ?: id.wert
            Text(name.take(1).uppercase(),Modifier.offset(y=(-2).dp),fontWeight=FontWeight.Bold,fontFamily=FontFamily.Serif,
                color=if (farbe.red*.3f+farbe.green*.6f+farbe.blue*.1f>.6f) Color.Black else Color.White,fontSize=20.sp)
        }
    }
}

@Composable
internal fun HandelsZeile(titel: String, zusatz: String, gewaehlt: Boolean?, modifier: Modifier=Modifier,
                          bild: @Composable ()->Unit, klicken: ()->Unit) {
    val markiert=gewaehlt==true
    Surface(onClick=klicken,modifier=modifier,shape=Handelsfarben.form,
        color=if (markiert) Color(0xFFE5EFE6) else Handelsfarben.karte,contentColor=Handelsfarben.tinte,
        border=if (markiert) BorderStroke(2.dp,Handelsfarben.aktiv) else BorderStroke(1.dp,Handelsfarben.linie)) {
        Row(Modifier.heightIn(min=56.dp).padding(horizontal=12.dp,vertical=8.dp),
            horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
            bild()
            Column(Modifier.weight(1f)) {
                Text(titel,fontSize=16.sp,fontWeight=FontWeight.Bold)
                if (zusatz.isNotBlank()) Text(zusatz,fontSize=13.sp,color=Handelsfarben.hinweis)
            }
            when (gewaehlt) {
                null -> Symbol(Zeichen.Weiter,16.dp)
                true -> Box(Modifier.size(20.dp).background(Handelsfarben.aktiv,CircleShape),contentAlignment=Alignment.Center) {
                    Text("✓",fontWeight=FontWeight.Bold,fontSize=14.sp,color=Color.White)
                }
                false -> Spacer(Modifier.size(20.dp).border(1.dp,Handelsfarben.linie,CircleShape))
            }
        }
    }
}

@Composable
internal fun HandelsFuss(ziel: String, zusammenfassung: String, meldung: String?, taste: String,
                         tag: String, aktiv: Boolean, pruefen: ()->Unit) {
    val grund=Handelsfarben.gruen
    val gold=Handelsfarben.gold
    BoxWithConstraints(Modifier.fillMaxWidth().background(grund)) {
        val schmal=maxWidth<510.dp*LocalDensity.current.fontScale
        Image(painterResource(R.drawable.kuestenland),null,Modifier.matchParentSize(),contentScale=ContentScale.Crop)
        Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(grund,grund,
            grund.copy(alpha=if (schmal) .78f else .38f),grund))))
        HorizontalDivider(color=gold)
        @Composable fun Inhalt(modifier: Modifier) {
            Column(modifier) {
                Text(ziel,fontSize=13.sp,color=gold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(zusammenfassung,color=Elfenbein,fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold,
                    fontSize=if (schmal) 17.sp else 20.sp)
                if (meldung!=null) Text(meldung,color=gold,fontSize=13.sp)
            }
        }
        @Composable fun Taste(modifier: Modifier) {
            Button(pruefen,modifier.heightIn(min=48.dp).testTag(tag),enabled=aktiv,shape=Handelsfarben.form,
                colors=ButtonDefaults.buttonColors(containerColor=gold,contentColor=grund,
                    disabledContainerColor=Color(0xFFB5B9A5),disabledContentColor=grund)) {
                Text(taste,fontWeight=FontWeight.Bold,fontSize=16.sp)
                Spacer(Modifier.width(10.dp))
                Symbol(Zeichen.Pfeil)
            }
        }
        if (schmal) Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Inhalt(Modifier.fillMaxWidth())
            Taste(Modifier.fillMaxWidth())
        } else Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Inhalt(Modifier.weight(1f))
            Taste(Modifier.widthIn(max=this@BoxWithConstraints.maxWidth*.45f))
        }
    }
}
