package de.teutonstudio.zentralbank.schnittstelle.ausgabe

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import de.teutonstudio.zentralbank.schnittstelle.theme.BlattFarben
import kotlin.math.sign

internal class WirtschaftsFarben(val blatt: BlattFarben) {
    private val dunkel = blatt.papier.luminance() < .5f
    val ertrag = if (dunkel) Color(0xFF72D7AA) else Color(0xFF167050)
    val einsatz = if (dunkel) Color(0xFF8FCAFF) else Color(0xFF235E97)
    val versorgung = if (dunkel) Color(0xFFFFAB54) else Color(0xFFBD5300)
}

private val gestrichelt = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
private val schrift = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
private val planDichte = Density(1f)

/** Der Schaft überlappt nur die breite Basis. So bleibt die Spitze auch bei runden Linienenden frei. */
internal class WirtschaftsPfeilkopf(val spitze: Offset, nachLinks: Boolean = false, skala: Float = 1f) {
    private val richtung = if (nachLinks) -skala else skala
    val schaftende = spitze - Offset(8f * richtung, 0f)
    val dreieck = Path().apply {
        val basisX = spitze.x - 9f * richtung
        moveTo(spitze.x, spitze.y)
        lineTo(basisX, spitze.y - 5f * skala)
        lineTo(basisX, spitze.y + 5f * skala)
        close()
    }
}

/** Alle Maße einschließlich der Schrift liegen im selben Koordinatensystem wie die Modellplätze. */
internal fun DrawScope.zeichneWirtschaftsPlan(farben: WirtschaftsFarben, messer: TextMeasurer, primitiv: Boolean = false) {
    val plan = WirtschaftsGraph
    val papier = farben.blatt.papier
    fun text(wort: String, mitte: Offset, farbe: Color, stil: TextStyle = schrift) {
        val layout = messer.measure(wort, stil, density = planDichte)
        drawText(layout, farbe, mitte - Offset(layout.size.width / 2f, layout.size.height / 2f))
    }
    fun karte(rechteck: Rect, grund: Color, rand: Color) {
        val rundung = CornerRadius(10f)
        drawRoundRect(grund, rechteck.topLeft, rechteck.size, rundung)
        drawRoundRect(rand, rechteck.topLeft, rechteck.size, rundung, style = Stroke(1.3f))
    }
    fun menge(punkt: Offset, menge: Int?, farbe: Color) {
        if (menge == null) return
        drawCircle(papier, 11f, punkt)
        drawCircle(farbe, 10.5f, punkt, style = Stroke(1.4f))
        text(menge.toString(), punkt, farbe)
    }

    fun zeichneWeg(weg: Path, farbe: Color) {
        drawPath(weg, papier, style = Stroke(6f))
        drawPath(weg, farbe, style = Stroke(2.6f, cap = StrokeCap.Round))
    }

    val orange = farben.versorgung
    fun leitung(weg: Path) {
        // An Kreuzungen bleibt die darunterliegende Leitung optisch getrennt.
        drawPath(weg, papier, style = Stroke(8f))
        drawPath(weg, orange, style = Stroke(2.5f, pathEffect = gestrichelt))
    }
    // Jeder Bogen beginnt und endet tangential auf den angrenzenden Geraden.
    fun Path.rund(punkte: List<Offset>) {
        moveTo(punkte.first().x, punkte.first().y)
        for (i in 1 until punkte.lastIndex) {
            val ecke = punkte[i]
            val davor = punkte[i - 1] - ecke
            val danach = punkte[i + 1] - ecke
            val radius = minOf(12f, davor.getDistance() / 2f, danach.getDistance() / 2f)
            if (radius == 0f) continue
            val anfang = ecke + davor * (radius / davor.getDistance())
            val ende = ecke + danach * (radius / danach.getDistance())
            lineTo(anfang.x, anfang.y)
            quadraticTo(ecke.x, ecke.y, ende.x, ende.y)
        }
        lineTo(punkte.last().x, punkte.last().y)
    }

    val knoten = if (primitiv) PrimitiverWirtschaftsgraph.knoten else plan.alleKnoten
    if (primitiv) {
        val titelStil = schrift.copy(fontSize=19.sp)
        text("Nahrung und Versorgung",Offset(190f,32f),farben.blatt.text,titelStil)
        text("Baustoffe",Offset(106f,350f),farben.blatt.text,titelStil)
        text("Bodenschätze",Offset(106f,587f),farben.blatt.text,titelStil)
        text("Transport",Offset(1160f,391f),farben.blatt.text,titelStil)
        text("Lager und Verteidigung",Offset(1160f,617f),farben.blatt.text,titelStil)
        text("Kohle und Eisen werden im Spiel entdeckt.",Offset(293f,920f),farben.blatt.text)
        for (pfeil in PrimitiverWirtschaftsgraph.versorgung) {
            val holz = pfeil.von.id=="STAMM"
            val abzweig = knoten.getValue("NAHRUNG").rahmen.right + if (holz) 98f else 56f
            val versatz = if (pfeil.nach.id=="STEG") 0f else if (holz) 15f else -15f
            val kopf = WirtschaftsPfeilkopf(pfeil.nach.rahmen.centerLeft + Offset(-2f,versatz))
            val ende = kopf.schaftende
            leitung(Path().apply {
                if (holz) {
                    // Über dem Schreiner bleibt die Leitung zum Steg und zu beiden Märkten frei.
                    val start = pfeil.von.rahmen.topCenter
                    rund(listOf(start,Offset(start.x,345f),Offset(abzweig,345f),Offset(abzweig,ende.y),ende))
                } else {
                    val start = pfeil.von.rahmen.centerRight
                    rund(listOf(start,Offset(abzweig,start.y),Offset(abzweig,ende.y),ende))
                }
            })
            drawPath(kopf.dreieck,orange)
            menge(ende-Offset(26f,0f),pfeil.menge,orange)
        }
        text("Ab Goldstandard",Offset(583f,583f),farben.blatt.text,titelStil)
        text("Goldmark",Offset(583f,632f),farben.ertrag)
        val start = knoten.getValue("KIPPER_WIGGER").rahmen.bottomCenter
        val ziel = WirtschaftsPfeilkopf(knoten.getValue("GOLD").rahmen.centerRight + Offset(2f,19f),nachLinks=true)
        val ende = ziel.schaftende
        zeichneWeg(Path().apply {
            rund(listOf(start,Offset(start.x,742f),Offset(381f,742f),Offset(381f,ende.y),ende))
        },farben.ertrag)
        drawPath(ziel.dreieck,farben.ertrag)
        text("Einschmelzen",Offset(545f,726f),farben.ertrag)
    } else {
        // Die gestrichelten Wege teilen sich den Anfang und verzweigen sich in weichen Bögen.
        for ((ware, abstand) in listOf("NAHRUNG" to 59f, "KOHLE" to 78f, "SCHWEROEL" to 96f)) {
            val x = plan.nahrung.mitte.x - abstand
            val quelle = plan.knoten.getValue(ware).rahmen
            val koepfe = plan.koerbe.mapNotNull { korb ->
                val index = korb.modelle.indexOfFirst { it.id == ware }
                if (index < 0) null else WirtschaftsPfeilkopf(korb.rahmen.centerLeft +
                    Offset(-2f, (index - (korb.modelle.size - 1) / 2f) * 23f))
            }
            val start = when (ware) {
                "NAHRUNG" -> quelle.bottomCenter
                "SCHWEROEL" -> quelle.topCenter
                else -> quelle.centerRight
            }
            leitung(Path().apply {
                for (kopf in koepfe) {
                    val ende = kopf.schaftende
                    if (ware == "KOHLE") {
                        rund(listOf(start, Offset(x, start.y), Offset(x, ende.y), ende))
                    } else {
                        val y = start.y + if (ware == "NAHRUNG") 20f else -20f
                        rund(listOf(start, Offset(start.x, y), Offset(x, y), Offset(x, ende.y), ende))
                    }
                }
            })
            for (kopf in koepfe) drawPath(kopf.dreieck, orange)
        }
        for ((korb, pfeile) in plan.versorgung) {
            val start = korb.rahmen.centerRight
            val x = start.x + 22f
            val ausgaenge = pfeile.map { WirtschaftsPfeilkopf(it.nach.rahmen.centerLeft - Offset(2f, 0f)) to it.menge }
            leitung(Path().apply {
                for ((kopf, _) in ausgaenge) {
                    val ende = kopf.schaftende
                    if (start.y == ende.y) rund(listOf(start, ende))
                    else rund(listOf(start, Offset(x, start.y), Offset(x, ende.y), ende))
                }
            })
            for ((kopf, anzahl) in ausgaenge) {
                drawPath(kopf.dreieck, orange)
                menge(Offset((x + kopf.spitze.x) / 2f, kopf.spitze.y), anzahl, orange)
            }
        }

        // Der Stamm verlässt seine Karte unten und erreicht das Kohlewerk von links.
        with(plan.holzzufuhr) {
            val start = von.rahmen.bottomCenter + Offset(0f, 2f)
            val kopf = WirtschaftsPfeilkopf(nach.rahmen.centerLeft - Offset(2f, 0f))
            val ende = kopf.schaftende
            val links = nach.rahmen.left - 32f
            val unten = plan.groesse.height - 16f
            zeichneWeg(Path().apply {
                rund(listOf(start, Offset(start.x, unten), Offset(links, unten), Offset(links, ende.y), ende))
            }, farben.einsatz)
            drawPath(kopf.dreieck, farben.einsatz)
            menge(Offset(links, (unten + ende.y) / 2f), menge, farben.einsatz)
        }
    }

    val produktion = if (primitiv) PrimitiverWirtschaftsgraph.produktion else plan.produktion
    for (pfeil in produktion) {
        val von = pfeil.von
        val nach = pfeil.nach
        val farbe = if (pfeil.art == WirtschaftsFluss.ERTRAG) farben.ertrag else farben.einsatz
        val versatz = (nach.mitte.y - von.mitte.y).sign * 15f
        val start = von.rahmen.centerRight + Offset(2f, versatz)
        val eingang = when {
            von.id == "EISEN" -> -15f
            nach.id == "NAHRUNG" -> -versatz * 1.6f
            else -> -versatz
        }
        val ende = nach.rahmen.centerLeft + Offset(-2f, eingang)
        val kopf = WirtschaftsPfeilkopf(ende)
        if (nach.id == "BRAUEREI") {
            // Über dem Fleischweg bleibt eine eigene Spur für Getreide zur Brauerei.
            val x = (start.x + plan.knoten.getValue("WINDMUEHLE").rahmen.left) / 2f
            zeichneWeg(Path().apply {
                moveTo(start.x, start.y)
                cubicTo(x, start.y, x, ende.y, x + 36f, ende.y)
                lineTo(kopf.schaftende.x, ende.y)
            }, farbe)
            drawPath(kopf.dreieck, farbe)
            menge(ende - Offset(24f, 0f), pfeil.menge, farbe)
            continue
        }
        val lang = ende.x - start.x > 100f
        val bogenEnde = if (lang) ende.x - 38f else kopf.schaftende.x
        // Kurze Bögen bleiben unter der mittigen Mengenangabe symmetrisch.
        val bogenStart = if (lang) maxOf(start.x, bogenEnde - 72f) else start.x + (ende.x - bogenEnde)
        val mitteX = (bogenStart + bogenEnde) / 2f
        val weg = Path().apply {
            moveTo(start.x, start.y)
            lineTo(bogenStart, start.y)
            cubicTo(mitteX, start.y, mitteX, ende.y, bogenEnde, ende.y)
            if (lang) lineTo(kopf.schaftende.x, ende.y)
        }
        val label = if (lang) Offset(ende.x - 24f, ende.y) else (start + ende) / 2f
        zeichneWeg(weg, farbe)
        drawPath(kopf.dreieck, farbe)
        menge(label, pfeil.menge, farbe)
    }

    fun Sammelpfeil.zeichnen(farbe: Color) {
        val koepfe = ziele.map { (ziel, anzahl) ->
            WirtschaftsPfeilkopf(ziel.rahmen.centerLeft - Offset(2f, 0f)) to anzahl
        }
        val weg = Path().apply {
            if (verbindung != null) {
                val (oben, unten) = verbindung
                // Die Kurven verlassen die Karten senkrecht und treffen die gemeinsame Linie tangential.
                val ende = oben.x + 10f
                for (start in listOf(oben, unten)) {
                    moveTo(start.x, start.y)
                    cubicTo(start.x, start.y + (mitteY - start.y) * .68f, ende - 6f, mitteY, ende, mitteY)
                }
                lineTo(abzweigX, mitteY)
            } else {
                val startX = quellen.maxOf { it.rahmen.right } + 2f
                val mitteX = (startX + abzweigX) / 2f
                for (quelle in quellen) {
                    val startY = quelle.mitte.y + (mitteY - quelle.mitte.y).sign * 15f
                    moveTo(quelle.rahmen.right + 2f, startY)
                    lineTo(startX, startY)
                    cubicTo(mitteX, startY, mitteX, mitteY, abzweigX, mitteY)
                }
            }
            for ((kopf, _) in koepfe) {
                val ende = kopf.schaftende
                moveTo(abzweigX, mitteY)
                if (ende.y != mitteY) {
                    val x = (abzweigX + geradeAbX) / 2f
                    cubicTo(x, mitteY, x, ende.y, geradeAbX, ende.y)
                }
                lineTo(ende.x, ende.y)
            }
        }
        zeichneWeg(weg, farbe)
        for ((kopf, anzahl) in koepfe) {
            drawPath(kopf.dreieck, farbe)
            menge(kopf.spitze - Offset(24f, 0f), anzahl, farbe)
        }
    }
    if (primitiv) PrimitiverWirtschaftsgraph.metzgerEingang.zeichnen(farben.einsatz)
    else {
        plan.metzgerEingang.zeichnen(farben.einsatz)
        plan.kohleEingang.zeichnen(farben.ertrag)
        plan.raffinerieAusgang.zeichnen(farben.ertrag)
    }

    for (knoten in knoten.values) {
        if (knoten.warenkorb) {
            val r = knoten.rahmen
            drawRoundRect(orange.copy(alpha = .07f), r.topLeft, r.size, CornerRadius(10f))
            drawRoundRect(orange, r.topLeft, r.size, CornerRadius(10f),
                style = Stroke(2.6f, pathEffect = gestrichelt))
        } else karte(knoten.rahmen,
            if (knoten.istGebaeude) farben.blatt.urkunde else farben.blatt.auswahl,
            if (knoten.istGebaeude) farben.blatt.text.copy(alpha = .35f) else farben.ertrag.copy(alpha = .64f))
        val beschriftung = knoten.mitte + Offset(0f, 22f)
        if (knoten.modelle.size > 1) {
            val breite = knoten.rahmen.width / knoten.modelle.size
            for ((index, modell) in knoten.modelle.withIndex()) {
                val x = knoten.rahmen.left + (index + .5f) * breite
                text(modell.titel, Offset(x, beschriftung.y), farben.blatt.text, schrift.copy(fontSize = 12.sp))
            }
        } else if (knoten.id == "SYNTHETIK_RAFFINERIE" || knoten.id == "SYNTHETIK_KOHLEWERK") {
            text("Synthetik-", beschriftung - Offset(0f, 7f), farben.blatt.text, schrift.copy(fontSize = 14.sp))
            text(knoten.modelle.single().titel.substringAfter('-'), beschriftung + Offset(0f, 7f),
                farben.blatt.text, schrift.copy(fontSize = 14.sp))
        } else {
            val titel = knoten.modelle.single().titel
            text(titel, beschriftung, farben.blatt.text, when { titel.length >= 14 -> schrift.copy(fontSize = 12.sp); titel.length >= 12 -> schrift.copy(fontSize = 14.sp); else -> schrift })
        }
    }
}
