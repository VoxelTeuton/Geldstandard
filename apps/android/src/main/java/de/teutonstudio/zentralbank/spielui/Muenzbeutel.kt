package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*
import java.util.Locale
import kotlin.math.*

internal fun Long.kilo() = toBigDecimal().movePointLeft(6).stripTrailingZeros()
    .toPlainString().replace('.',',')+" kg"

private fun Praegung.reinheit() = "%.2f %%".format(Locale.GERMAN,mgProCent/100.0)

@Composable
internal fun Goldmuenze(p: Praegung) {
    val schatten=Color(0xFF704111)
    val licht=Color(0xFFFFEDAB)
    Canvas(Modifier.size(96.dp).semantics {
        contentDescription="Goldmünze mit fliegendem Adler aus Runde ${p.runde+1}"
    }) {
        val r=size.minDimension*.46f
        fun punkt(winkel: Double,abstand: Float) = center+Offset(
            cos(winkel).toFloat()*r*abstand,sin(winkel).toFloat()*r*abstand)
        drawCircle(schatten,r,center+Offset(0f,r*.055f))
        drawCircle(Brush.linearGradient(listOf(licht,Color(0xFFDA9327),licht,Color(0xFF9E570B))),r)
        drawCircle(schatten,r*.93f,style=Stroke(r*.023f))
        drawCircle(schatten,r*.80f,style=Stroke(r*.013f))
        val anzahl=if (p.muster<3) 40 else 28
        repeat(anzahl) { i ->
            val w=2*PI*i/anzahl
            when (p.muster%3) {
                0 -> drawCircle(schatten,r*.024f,punkt(w,.865f))
                1 -> drawLine(schatten,punkt(w,.83f),punkt(w+.045,.90f),r*.025f)
                else -> {
                    drawLine(schatten,punkt(w-.06,.84f),punkt(w,.89f),r*.022f)
                    drawLine(schatten,punkt(w,.89f),punkt(w+.06,.84f),r*.022f)
                }
            }
        }
        // Die Gravur liegt im 100 × 100 großen Entwurfsraster der Münze.
        val einheit=size.minDimension/100f
        withTransform({
            translate(6*einheit,5*einheit)
            scale(.88f*einheit,.88f*einheit,Offset.Zero)
        }) {
            withTransform({ translate(0f,1.1f) }) {
                for (pfad in adler.take(3)) {
                    drawPath(pfad,licht)
                    drawPath(pfad,licht,style=Stroke(1.8f,join=StrokeJoin.Round))
                }
            }
            for (pfad in adler.take(3)) {
                drawPath(pfad,schatten)
                drawPath(pfad,schatten,style=Stroke(1.1f,join=StrokeJoin.Round))
            }
            drawPath(adler[3],Color(0xFFFFE59E))
            drawPath(adler[4],schatten)
            drawCircle(licht,.96f,Offset(69f,41.5f))
            drawPath(adler[5],Color(0xFFFFCF55))
            drawPath(adler[6],Color(0xFFF3BF52))
        }
    }
}

// Asymmetrischer Gleitflug mit gefächerten Handschwingen und Hakenschnabel.
private val adler by lazy {
    listOf(
        "M43 48 Q39 42 27 38 L35 38 Q25 35 20 30 Q31 34 39 34 Q29 31 23 23 Q34 29 44 29 Q36 26 30 18 Q43 26 53 24 Q43 21 40 14 Q51 20 62 20 Q66 27 61 39 L59 45 Z",
        "M40 45 Q50 39 56 39 Q65 30 74 37 L77 40 Q86 42 81 50 Q79 46 72 49 Q63 59 52 59 L39 56 L21 65 L22 61 L15 61 L19 57 L13 55 L17 52 L13 49 L19 47 L16 43 L22 43 L21 40 Z",
        "M60 51 Q55 71 39 83 Q43 75 43 70 Q37 79 29 80 Q36 73 37 67 Q31 73 23 74 Q33 65 34 59 Q29 63 22 63 Q35 54 38 46 Q45 39 55 42 Z",
        "M51 42 Q62 32 70 37 L76 41 Q71 44 73 47 Q68 48 64 53 L64 49 L58 54 L60 48 L53 50 L56 45 L49 47 Z",
        "M61 38 L75 41 Q66 47 66 40 Z",
        "M77 41 Q82 42 81 46 L75 45 Z",
        "M55 45 Q48 48 39 61 Q47 55 55 45 Z M56 49 Q50 61 42 68 Q54 61 56 49 Z M45 39 Q50 36 58 26 Q56 34 45 39 Z M51 37 L60 28 L57 35 Z M25 48 L37 50 L24 52 L30 50 Z",
    ).map { PathParser().parsePathString(it).toPath() }
}

@Composable
internal fun Muenzbeutel(z: SpielZustand, ich: SpielerId, amt: Muenzamt, senden: (Auftrag)->Unit) {
    val k=requireNotNull(z.kapitel)
    val beutel=amt.beutel(ich)
    val p=amt.aktuell
    val verfuegbar=z.spieler.first { it.id==ich }.rohstoffe.getOrDefault(Rohstoff.GOLD,0)-
        k.von(ich).filter { it.zerstoert }.sumOf { it.bestand(Rohstoff.GOLD) }
    val aktiv=z.aktiverSpieler==ich
    var kilo by remember(ich,verfuegbar) { mutableIntStateOf(1) }
    var runde by remember(ich,p.runde) { mutableIntStateOf(p.runde) }
    val auswahl=amt.praegungen.firstOrNull { it.runde==runde } ?: p
    val bestand=beutel.bestand(auswahl.runde)
    val bank=k.kipper(ich).firstOrNull()
    val ausgabe=p.ausbeute(kilo*MG_PRO_KG+beutel.restMg)
    Card(colors=CardDefaults.cardColors(containerColor=Tannengruen,contentColor=Elfenbein)) {
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Geldbeutel",color=Gold,style=MaterialTheme.typography.titleMedium)
            Text(beutel.wert().anzeige(k),style=MaterialTheme.typography.headlineMedium)
            Text("Prägerunden · neueste zuerst",style=MaterialTheme.typography.labelLarge)
            LazyRow(Modifier.fillMaxWidth().testTag("muenz-zeitstrahl"),
                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(amt.praegungen.asReversed(),key={ it.runde }) { stempel ->
                    val gewaehlt=stempel==auswahl
                    Surface(onClick={ runde=stempel.runde },shape=RoundedCornerShape(14.dp),
                        border=if (gewaehlt) BorderStroke(1.dp,Gold) else null,
                        color=if (gewaehlt) Color(0xFF17151B) else Elfenbein.copy(alpha=.08f),contentColor=Elfenbein) {
                        Column(Modifier.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Text("Runde ${stempel.runde+1}",style=MaterialTheme.typography.labelMedium)
                            Goldmuenze(stempel)
                            Text(beutel.bestand(stempel.runde).anzeige(k),fontWeight=FontWeight.Bold)
                            Text(stempel.reinheit(),color=Gold,style=MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            Text("Runde ${auswahl.runde+1} · ${auswahl.feingold(Geld.mark(1)).kilo()} Gold je Münze")
            z.marktpreise[Rohstoff.KOHLE]?.let { preis ->
                Text("1 Kohle · ${preis.anzeige(k)} · ${auswahl.feingold(preis).kilo()} Gold dieser Prägung")
            }
            Text("1 Münze = 1 GM. Du zahlst zuerst mit den neuesten Münzen.",style=MaterialTheme.typography.bodySmall)
            if (bestand>Geld.NULL) {
                val mg=auswahl.feingold(bestand)
                Text("${bestand.anzeige(k)} enthalten ${mg.kilo()} Gold. Heute ergibt das ${p.ausbeute(mg).anzeige(k)}.")
                if (bank==null) Text("Baue Kipper & Wigger auf einem freien Feld und versorge den angeschlossenen Standort.")
                else {
                    val ganze=(bestand.cent/100).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    var n by remember(auswahl,ganze) { mutableIntStateOf(1) }
                    if (ganze>0 && bestand>Geld.mark(1)) {
                        MarktMenge("Münzen",null,{ n },"schmelzen",ganze) { n=it }
                        val teil=Geld.mark(n.toLong())
                        Button({ senden(Auftrag(SCHMELZEN,bank.id,ziel=auswahl.runde,betrag=teil)) },enabled=aktiv) {
                            Text("${teil.anzeige(k)} einschmelzen · ${auswahl.feingold(teil).kilo()}")
                        }
                    }
                    Button({ senden(Auftrag(SCHMELZEN,bank.id,ziel=auswahl.runde,betrag=bestand)) },
                        enabled=aktiv,modifier=Modifier.testTag("muenz-schmelzen")) {
                        Text("Ganze Prägung einschmelzen · ${mg.kilo()}")
                    }
                }
            }
        }
    }
    Text("Münzpräger · Runde ${p.runde+1}",style=MaterialTheme.typography.titleMedium)
    Text("${p.reinheit()} Feingold · ${p.ausbeute(MG_PRO_KG).anzeige(k)} je kg")
    Text("Vorrat $verfuegbar kg · Feingoldrest ${beutel.restMg.kilo()}")
    MarktMenge("Goldkilo",Rohstoff.GOLD,{ kilo },"praegen",maxOf(1,verfuegbar)) { kilo=it }
    Button({ senden(Auftrag(PRAEGEN,menge=kilo)) },enabled=aktiv && kilo<=verfuegbar,
        modifier=Modifier.testTag("muenz-praegen")) {
        Text("$kilo kg mit Rest prägen · ${ausgabe.anzeige(k)}")
    }
    if (beutel.restMg>=p.mgProCent) OutlinedButton({ senden(Auftrag(PRAEGEN,menge=0)) },enabled=aktiv) {
        Text("Nur Rest prägen · ${p.ausbeute(beutel.restMg).anzeige(k)}")
    }
    Text("Steigt der Preis des Warenkorbs, enthalten künftige Münzen weniger Gold. Frühere Prägungen behalten ihren Goldgehalt.")
    HorizontalDivider()
}
