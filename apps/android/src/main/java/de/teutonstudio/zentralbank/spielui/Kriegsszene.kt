package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.ModellSzene
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import de.teutonstudio.zentralbank.spielbrett.*
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import kotlin.math.*

@Composable
internal fun Kriegsszene(z: SpielZustand, meldung: Kriegsmeldung, hoehe: androidx.compose.ui.unit.Dp=192.dp,
                         flammen: Boolean=true) {
    val p=remember(z,meldung) { z.schauplatz(meldung) } ?: return
    val assets=remember(p) { p.teile.mapTo(mutableSetOf()) { it.asset } }
    val rand=remember(p) { p.linien.flatMap { listOf(it.von,it.bis) } }
    // Die Brettkamera umkreist die Welt. Beim festen Dialogblick dreht sich
    // stattdessen die Szene mit dem umgekehrten Winkel. Gesten bleiben lokal.
    val brettwinkel=LocalPartieKamera.current?.azimutGrad ?: LocalKartenleiste.current?.steuerung?.drehung?.winkel ?: 0f
    var versatz by remember(meldung) { mutableFloatStateOf(0f) }
    var neigung by remember(meldung) { mutableFloatStateOf(48f) }
    var zoom by remember(meldung) { mutableFloatStateOf(1f) }
    val azimut=(brettwinkel+versatz).mod(360f)
    val grad=azimut.roundToInt()%360
    val rad= -azimut*PI.toFloat()/180f
    fun bildX(ort: BrettPunkt)=ort.x*cos(rad)+ort.z*sin(rad)
    val reihenfolge=if (bildX(p.teile[0].ort)<=bildX(p.teile[1].ort)) listOf(p.links,p.rechts) else listOf(p.rechts,p.links)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        for (ort in reihenfolge) {
            Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(12.dp).background(z.kapitelfarbe(ort.besitzer),CircleShape))
                Column {
                    Text(z.spieler.first { it.id==ort.besitzer }.name,style=MaterialTheme.typography.titleSmall)
                    Spieltext(ort.titel(),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(hoehe).clip(RoundedCornerShape(16.dp))
        .background(Color(0xFF173B39)).testTag("kriegsszene")
        .semantics { contentDescription="Drehbare 3D-Szene · ${p.links.titel()} und ${p.rechts.titel()}"
            stateDescription="$grad Grad" }
        .pointerInput(meldung) {
            detectTransformGestures { _,weg,faktor,drehung ->
                versatz=(versatz-weg.x/density*.35f+drehung).mod(360f)
                neigung=(neigung-weg.y/density*.4f).coerceIn(18f,76f)
                zoom=(zoom*faktor).coerceIn(.75f,2.4f)
            }
        }) {
        if (LocalInspectionMode.current || maxWidth<=0.dp) return@BoxWithConstraints
        val kippen=neigung*PI.toFloat()/180f
        val breit=rand.maxOf { abs(bildX(it)) }+.32f
        val tief=rand.maxOf { abs(it.z*cos(rad)-it.x*sin(rad)) }
        val hoch=(tief+.24f)*sin(kippen)+.86f*cos(kippen)
        val mass=.94f*minOf((maxWidth/maxHeight)/breit,1f/hoch)*zoom
        ModellSzene(assets,maxWidth,maxHeight,Modifier.matchParentSize(),darstellung={ modelle ->
            Node(rotation=Rotation(x=neigung),scale=Scale(mass)) {
                Node(rotation=Rotation(y= -azimut),position=Position(y=-.35f)) {
                    if (flammen) Brandherde(p.feuer)
                    p.landschaft?.let {
                        Ereignisboden(it.boden)
                        Ereigniswald(it.bewuchs)
                    }
                    for ((i,teil) in p.teile.withIndex()) key(i,teil.asset) {
                        SpielbrettModellNode(modelle,teil.asset,Position(teil.ort.x,teil.hoehe,teil.ort.z),
                            Rotation(y=teil.winkel),Scale(teil.skala),teil.farbe,teil.boden)
                    }
                    Markierungen(p.linien)
                }
            }
        },vordergrund={ modelle,bereit ->
            if (!bereit) CircularProgressIndicator(Modifier.align(Alignment.Center),color=Gold)
            else if (assets.all(modelle::verfuegbar))
                Box(Modifier.matchParentSize().semantics { contentDescription="3D-Schauplatz geladen" })
            else Text("Einzelne Modelle fehlen.",Modifier.align(Alignment.TopCenter),color=Elfenbein)
        })
        p.uebergang?.let { Kantenring(it,-rad,kippen,mass,.35f) }
        TextButton({ versatz=0f; neigung=48f; zoom=1f },Modifier.align(Alignment.TopEnd)
            .semantics { contentDescription="Ansicht zurücksetzen" },
            colors=ButtonDefaults.textButtonColors(contentColor=Elfenbein)) {
            Symbol(Zeichen.LinksDrehen,18.dp)
            Spacer(Modifier.width(5.dp))
            Text("$grad°")
        }
        val gedreht=versatz.roundToInt()%360!=0
        Text(if (gedreht) "Zurücksetzen für die Brettausrichtung" else "Zum Drehen ziehen",
            Modifier.align(Alignment.BottomCenter).padding(5.dp).background(Color(0xB3173B39),RoundedCornerShape(6.dp))
                .padding(horizontal=6.dp,vertical=2.dp),
            color=Elfenbein,style=MaterialTheme.typography.labelSmall)
    }
    val weg=meldung.brand?.weg
    if (weg!=null) {
        val laenge=weg.pfad.lastIndex
        val laengentext=if (laenge==1) "1 Wegstück" else "$laenge Wegstücke"
        Spieltext("Gelb · Weg des Pyromanen · $laengentext"+(if (p.verkuerzt) " (verkürzt)" else "")+
            "    Rot · ${meldung.brand?.ziel?.titel()}",style=MaterialTheme.typography.bodySmall)
    }
    meldung.grenze?.let {
        val anzahl=it.umstritten.size
        Text(if (anzahl==1) "Rot · 1 umstrittenes Landfeld" else "Rot · $anzahl umstrittene Landfelder",
            style=MaterialTheme.typography.bodySmall)
    }
    if (p.truppen.isNotEmpty()) {
        val gruppen=p.truppen.groupingBy { it.besitzer to it.mittel }.eachCount()
        Spieltext(gruppen.entries.joinToString("    ") { (gruppe,n) ->
            val (wer,art)=gruppe
            "${z.spieler.first { it.id==wer }.name} · $n × ${art.truppenname}"
        },style=MaterialTheme.typography.bodySmall)
    }
}

private fun Bau.brandzielText(akkusativ: Boolean=false): String {
    val maennlich=if (akkusativ) "deinen" else "deinem"
    val weiblich=if (akkusativ) "deine" else "deiner"
    val saechlich=if (akkusativ) "dein" else "deinem"
    val artikel=when (typ) {
        BauteilTyp.BRAUEREI,BauteilTyp.WINDMUEHLE,BauteilTyp.LEHMINE,BauteilTyp.GOLDMINE,
        BauteilTyp.EISENMINE,BauteilTyp.KOHLEMINE,BauteilTyp.GESCHAEFTSBANK,BauteilTyp.LAGER,
        BauteilTyp.RAFFINERIE,BauteilTyp.SYNTHETIK_RAFFINERIE -> weiblich
        BauteilTyp.STAHLFABRIK,BauteilTyp.SYNTHETIK_KOHLEWERK,BauteilTyp.ZIEGELBRENNER -> saechlich
        BauteilTyp.VIEHHOF,BauteilTyp.ANGLER -> if (modern) weiblich else maennlich
        else -> maennlich
    }
    return "$artikel $name № $id"
}

private fun SpielZustand.beistandstext(m: Kriegsmeldung): String {
    val hilfe=requireNotNull(kapitel).verteidiger(m.von,m.an)
    if (hilfe.isEmpty()) return ""
    fun name(id: SpielerId)=spieler.first { it.id==id }.name
    return " ${name(m.an)} erhält Beistand von ${hilfe.joinToString { name(it) }}."
}

/** Beim Opfer ist der Verursacher der Adressat einer möglichen Kriegserklärung. */
internal fun SpielZustand.brandtext(m: Kriegsmeldung): String {
    val k=requireNotNull(kapitel)
    val wer=spieler.first { it.id==m.an }.name
    val schaden=m.schaden.ifEmpty { m.brand?.schaden.orEmpty() }
    val orte=(listOfNotNull(m.brand?.ziel)+k.bauten.filter { it.besitzer==m.von && it.id in schaden })
        .distinctBy { it.id }.map { it.brandzielText(akkusativ=true) }
    val was=when (orte.size) {
        0 -> "deinen Betrieb"
        1 -> orte.single()
        else -> orte.dropLast(1).joinToString()+ " und "+orte.last()
    }
    return "$wer hat $was niedergebrannt." + if (k.feinde(m.von,m.an)) "" else beistandstext(m)
}

internal fun SpielZustand.kriegstext(m: Kriegsmeldung, vorschau: Boolean): String {
    fun name(id: SpielerId) = spieler.first { it.id==id }.name
    val von=name(m.von)
    val an=name(m.an)
    if (vorschau) {
        val frage=when (m.anlass) {
            Kriegsanlass.BRAND -> "Nach der Brandstiftung durch $an an ${m.brand?.ziel?.brandzielText() ?: "deinem Betrieb"} kannst du Krieg führen."
            Kriegsanlass.GRENZE -> "Deine Marktplatzringe überschneiden sich mit denen von $an. Willst du $an den Krieg erklären?"
            else -> "Es liegt kein Kriegsgrund vor. Willst du $an trotzdem den Krieg erklären?"
        }
        return frage+beistandstext(m)
    }
    return when (m.anlass) {
        Kriegsanlass.BEISTAND -> {
            val partner=name(requireNotNull(m.partner))
            val brand=m.brand!=null
            val anlass=when {
                brand -> "Nach der Brandstiftung von $partner bei $von hat $von $partner den Krieg erklärt."
                m.grenze!=null -> "Wegen eines Grenzkonflikts hat $von $partner den Krieg erklärt."
                else -> "$von hat $partner ohne Kriegsgrund den Krieg erklärt."
            }
            val fuehrer=if (brand) "Aggressor" else "Verteidiger"
            val feind=if (brand) "Verteidiger" else "Aggressor"
            "$anlass Durch dein Verteidigungsbündnis mit $partner gehörst du zur Kriegsallianz. "+
                "Dein Anführer ist $partner ($fuehrer). Dein Feind ist $von ($feind)."
        }
        Kriegsanlass.BEITRITT -> "$von ist auf Einladung von ${name(requireNotNull(m.partner))} in den Krieg gegen dich eingetreten."
        Kriegsanlass.BRAND -> "Nach der Brandstiftung durch deinen Pyromanen erklärt dir $von den Krieg."
        Kriegsanlass.GRENZE -> "Eure Marktplatzringe überschneiden sich. Wegen dieses Grenzkonflikts erklärt dir $von den Krieg."
        Kriegsanlass.ERKLAERUNG -> "$von erklärt dir ohne Kriegsgrund den Krieg."
        Kriegsanlass.ALLIANZ -> "$von hat dir den Krieg erklärt."
    }
}

@Composable
internal fun Kriegserklaerung(z: SpielZustand, m: Kriegsmeldung, schliessen: ()->Unit,
                              erklaeren: (()->Unit)?=null) {
    val titel=when (m.anlass) {
        Kriegsanlass.BEISTAND -> "Bündnisfall"
        Kriegsanlass.BEITRITT -> "Kriegsbeitritt"
        Kriegsanlass.ERKLAERUNG -> "Unbegründete Kriegserklärung"
        Kriegsanlass.GRENZE -> "Grenzkonflikt"
        Kriegsanlass.BRAND -> if (erklaeren==null) "Kriegserklärung nach Brandstiftung" else "Brandstiftung"
        Kriegsanlass.ALLIANZ -> "Kriegserklärung"
    }
    Konfliktdialog(z,m,titel,z.kriegstext(m,erklaeren!=null),schliessen,erklaeren)
}

@Composable
internal fun Brandmeldung(z: SpielZustand, m: Kriegsmeldung, schliessen: ()->Unit, senden: (Auftrag)->Unit) {
    val erklaeren: (()->Unit)?=if (requireNotNull(z.kapitel).feinde(m.von,m.an)) null else ({
        schliessen()
        senden(Auftrag(Vorgang.KRIEG,partner=m.an))
    })
    Konfliktdialog(z,m,"Brandstiftung",z.brandtext(m),schliessen,erklaeren)
}

@Composable
private fun Konfliktdialog(z: SpielZustand, m: Kriegsmeldung, titel: String, text: String,
                           schliessen: ()->Unit, erklaeren: (()->Unit)?) {
    Dialog(schliessen,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.widthIn(max=760.dp).fillMaxWidth(.94f).heightIn(max=760.dp),
            shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(horizontal=22.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(titel,style=MaterialTheme.typography.headlineSmall)
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Spieltext(text)
                    Kriegsszene(z,m,296.dp)
                }
                FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp,Alignment.End)) {
                    if (erklaeren!=null) Nebentaste("Abbrechen",beiKlick=schliessen)
                    Button(erklaeren ?: schliessen) { Text(if (erklaeren==null) "Verstanden" else "Krieg erklären") }
                }
            }
        }
    }
}

@Composable
internal fun SceneScope.Markierungen(linien: List<Markierung>) {
    val farben=remember(materialLoader,linien) { linien.map { it.farbe }.distinct()
        .associateWith { materialLoader.createColorInstance(it) } }
    for (linie in linien) {
        val d=linie.bis-linie.von
        val mitte=(linie.von+linie.bis)*.5f
        CubeNode(size=Size(hypot(d.x,d.z),.002f,linie.breite),
            position=Position(mitte.x,linie.hoehe,mitte.z),
            rotation=Rotation(y=-atan2(d.z,d.x)*180f/PI.toFloat()),
            materialInstance=farben.getValue(linie.farbe))
    }
}

/** Orthografische Projektion wie in ModellSzene. Die Zahl bleibt auch beim Drehen aufrecht. */
@Composable
internal fun BoxWithConstraintsScope.Kantenring(u: Uebergang, winkel: Float, neigung: Float, mass: Float, senkung: Float) {
    val p=u.mitte
    val x=p.x*cos(winkel)-p.z*sin(winkel)
    val y=(p.x*sin(winkel)+p.z*cos(winkel))*sin(neigung)+(senkung-WEGHOEHE)*cos(neigung)
    val einheit=maxHeight*(mass/2)
    Box(Modifier.align(Alignment.Center).absoluteOffset(einheit*x,einheit*y)
        .size(if (u.kanten<100) 28.dp else 36.dp).background(Tannengruen,CircleShape)
        .border(2.dp,Gold,CircleShape).semantics {
            contentDescription=if (u.kanten==1) "Übergang über 1 Kante" else "Übergang über ${u.kanten} Kanten"
        },contentAlignment=Alignment.Center) {
        Text(u.kanten.toString(),color=Elfenbein,style=MaterialTheme.typography.labelMedium,maxLines=1)
    }
}
