package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenKante
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import kotlin.math.min
import kotlin.random.Random

private val wagenarten = listOf(
    SpielbrettModellAsset.HOLZWAGEN, SpielbrettModellAsset.KOHLEWAGEN,
    SpielbrettModellAsset.GUETERWAGEN, SpielbrettModellAsset.FLACHWAGEN,
)
internal val zugmodelle = wagenarten + SpielbrettModellAsset.DAMPFLOK + SpielbrettModellAsset.DIESELLOK

/** Nur für die Darstellung. Jede vorhandene Einheit hat dieselbe Chance. */
internal fun Map<Rohstoff,Int>.ladung(zufall: Random = Random.Default): Rohstoff? {
    val gesamt = values.sumOf { it.coerceAtLeast(0).toLong() }
    if (gesamt==0L) return null
    var los = zufall.nextLong(gesamt)
    for ((ware,n) in this) {
        if (n<=0) continue
        if (los<n) return ware
        los-=n
    }
    return null
}

internal fun gueterwagen(ware: Rohstoff?) = when (ware) {
    Rohstoff.STAMM -> SpielbrettModellAsset.HOLZWAGEN
    Rohstoff.KOHLE -> SpielbrettModellAsset.KOHLEWAGEN
    else -> SpielbrettModellAsset.FLACHWAGEN
}
internal const val HALLENKERN = .30f

internal interface Zugspur { val laenge: Float }

/** Der Weg beginnt und endet in der Hallenmitte. Die Pause beginnt erst,
 * wenn auch der letzte Wagen in der Halle verschwunden ist. */
internal class Dampfzug<S : Zugspur>(
    val spur: S,
    val fahrzeuge: List<SpielbrettModellAsset>,
    val start: KartenEcke,
    pause: Float,
) {
    val tempo = .735f // Bretteinheiten pro Sekunde, unabhängig von Linie und Wagenzahl
    private val rueckstand = FloatArray(fahrzeuge.size).apply {
        for (i in 1 until size) this[i] = this[i - 1] + (fahrzeuge[i - 1].breite + fahrzeuge[i].breite) / 2
    }
    val fahrzeit = (spur.laenge + rueckstand.last()) / tempo
    val dauer = fahrzeit + pause

    fun frontlichtImFreien(zeit: Float): Boolean {
        val front = zeit * tempo + LOKLICHT_FRONT
        return front >= HALLENKERN && front <= spur.laenge - HALLENKERN
    }

    fun abstand(index: Int, zeit: Float): Float? =
        (zeit * tempo - rueckstand[index]).takeIf { it in 0f..spur.laenge }
}

internal fun Dampfzug<Fahrspur>.position(index: Int, zeit: Float): Gleispunkt? =
    abstand(index, zeit)?.let { spur.zugpunkt(index, it) }

private fun Fahrspur.zugpunkt(index: Int, s: Float): Gleispunkt {
    // Im Tor gerade fahren. Draußen richten sich beide Achsen nach dem Gleis.
    val achse = if (index == 0) .155f else .105f
    if (s < achse || s > laenge - achse) return punkt(s)
    val hinten = punkt(s - achse).ort
    val vorne = punkt(s + achse).ort
    return Gleispunkt((hinten + vorne) * .5f, (vorne - hinten).einheit())
}

internal class Zuglinie<S : Zugspur>(
    val route: List<KartenEcke>,
    val fahrten: List<Dampfzug<S>>,
    val versatz: Float,
) {
    val dauer = fahrten.sumOf { it.dauer.toDouble() }.toFloat()

    fun aktuell(millis: Long): Pair<Dampfzug<S>, Float>? {
        var zeit = ((millis / 1000.0 + versatz) % dauer).toFloat()
        for (zug in fahrten) {
            if (zeit < zug.fahrzeit) return zug to zeit
            if (zeit < zug.dauer) return null
            zeit -= zug.dauer
        }
        return fahrten.first() to 0f
    }
}

/** Die Gleise selbst können in der Halle vor der Mitte enden oder bereits
 * abbiegen. Für die Einfahrt verlängern wir die Torachse gerade bis zur Mitte. */
private fun Gleisplan.zugspur(route: List<KartenEcke>): Fahrspur {
    val start = stationen.getValue(route.first())
    val ziel = stationen.getValue(route.last())
    val abfahrt = start.anschluesse.getValue(KartenKante.zwischen(route[0], route[1]))
    val ankunft = ziel.anschluesse.getValue(KartenKante.zwischen(route.last(), route[route.lastIndex - 1])).umgekehrt()
    fun Gleispunkt.vorTor(tor: Gleispunkt): Boolean {
        val d = ort - tor.ort
        return d.x * tor.tangente.x + d.z * tor.tangente.z > .0001f
    }
    return Fahrspur(buildList {
        add(abfahrt.copy(ort = start.mitte))
        add(abfahrt)
        for (i in 1..route.lastIndex) {
            val kante = KartenKante.zwischen(route[i - 1], route[i])
            val punkte = strecken.getValue(kante).punkte
            val teil = if (kante.anfang == route[i - 1]) punkte else punkte.asReversed().map { it.umgekehrt() }
            for (p in teil) {
                if (i == 1 && !p.vorTor(abfahrt)) continue
                if (i == route.lastIndex && !p.vorTor(ankunft.umgekehrt())) continue
                if (p.ort != last().ort) add(p)
            }
        }
        add(ankunft)
        add(ankunft.copy(ort = ziel.mitte))
    })
}

/** Die nächste erreichbare Halle beendet die Fahrt. Ein Rundkurs darf
 * über ein anderes Tor zur Ausgangshalle zurückführen. */
internal fun <S : Zugspur> zuglinien(
    stationen: Set<KartenEcke>, kanten: Collection<KartenKante>, zufall: Random,
    diesel: (KartenEcke) -> Boolean, spuren: (List<KartenEcke>) -> Pair<S, S>,
): List<Zuglinie<S>> {
    val nachbarn = mutableMapOf<KartenEcke, MutableList<KartenEcke>>()
    for (kante in kanten) {
        val (a, b) = kante
        nachbarn.getOrPut(a) { mutableListOf() }.add(b)
        nachbarn.getOrPut(b) { mutableListOf() }.add(a)
    }
    val belegt = mutableSetOf<KartenEcke>()
    val benutzt = mutableSetOf<KartenKante>()
    fun suche(start: KartenEcke, erster: KartenEcke): List<KartenEcke>? {
        val vorgaenger = mutableMapOf(erster to start)
        val offen = ArrayDeque<KartenEcke>()
        offen.add(erster)
        while (offen.isNotEmpty()) {
            val ort = offen.removeFirst()
            if (ort in stationen) {
                val weg = mutableListOf(ort)
                do { weg.add(vorgaenger.getValue(weg.last())) } while (weg.last() != start)
                return weg.asReversed()
            }
            for (ziel in nachbarn.getValue(ort).shuffled(zufall)) {
                if (ziel == vorgaenger[ort] || ziel in belegt || ziel in vorgaenger ||
                    KartenKante.zwischen(ort, ziel) in benutzt) continue
                vorgaenger[ziel] = ort
                offen.add(ziel)
            }
        }
        return null
    }

    val linien = mutableListOf<Zuglinie<S>>()
    // Jede der fünf möglichen Wagenzahlen startet auf höchstens einer Linie.
    val laengen = (3..7).shuffled(zufall)
    for (start in stationen.shuffled(zufall)) {
        for (erster in nachbarn[start].orEmpty().shuffled(zufall)) {
            if (erster in belegt || KartenKante.zwischen(start, erster) in benutzt) continue
            val route = suche(start, erster) ?: continue
            // Verschiedene Hallentore dürfen parallel verkehren, freie Weichen nicht.
            belegt.addAll(route.drop(1).dropLast(1))
            benutzt.addAll(route.zipWithNext(KartenKante::zwischen))
            val (hin, rueck) = spuren(route)
            val fahrten = List(laengen.size) { i ->
                val anzahl = laengen[(i + linien.size) % laengen.size]
                val wagen = List(anzahl) { wagenarten.random(zufall) }
                val hinfahrt = i == 0 || zufall.nextBoolean()
                val abfahrt = if (hinfahrt) route.first() else route.last()
                val lok = if (diesel(abfahrt)) SpielbrettModellAsset.DIESELLOK else SpielbrettModellAsset.DAMPFLOK
                Dampfzug(if (hinfahrt) hin else rueck, listOf(lok) + wagen, abfahrt,
                    pause = 1f + zufall.nextFloat() * 2f)
            }
            linien.add(Zuglinie(route, fahrten, fahrten.first().fahrzeit * (.25f + zufall.nextFloat() * .5f)))
            if (linien.size == laengen.size) return linien
        }
    }
    return linien
}

internal fun Gleisplan.zuglinien(zufall: Random = Random.Default): List<Zuglinie<Fahrspur>> =
    zuglinien(stationen.keys, strecken.filterValues { it.befahrbar }.keys, zufall,
        diesel = { stationen.getValue(it).diesel }) { route ->
        val hin = zugspur(route)
        hin to Fahrspur(hin.punkte.asReversed().map { it.umgekehrt() })
    }

@Composable
internal fun SceneScope.Zugverkehr(
    linien: List<Zuglinie<Fahrspur>>, verkehr: Fahrverkehr, plan: Gleisplan, modelle: SpielbrettModelle, materialien: SpielbrettMaterialien,
    dunkelheit: Float, vorrat: Map<KartenEcke,Map<Rohstoff,Int>>,
) {
    val endpunkte = remember(linien) {
        linien.flatMap { listOf(it.route.first(), it.route.last()) }.distinct()
    }
    if (!zugmodelle.all(modelle::verfuegbar) ||
        !endpunkte.all { modelle.verfuegbar(plan.stationen.getValue(it).halle?.modell) }) return

    val innen = materialien.unbeleuchtet(Color(0xFF17191D))
    for (ecke in endpunkte) key("halleninneres", ecke) {
        val ort = plan.stationen.getValue(ecke).mitte
        // Unter dem Dach verbirgt der dunkle Innenraum die Fahrzeuge auch beim Blick durchs Tor.
        CylinderNode(radius = HALLENKERN, height = .294f, sideCount = 16, materialInstance = innen,
            position = Position(ort.x, GLEIS_OBERKANTE + .076f, ort.z))
    }
    for (linie in linien) key(linie) { ZuglinieNode(linie, verkehr, modelle, materialien, dunkelheit, vorrat) }
}

@Composable
private fun SceneScope.ZuglinieNode(
    linie: Zuglinie<Fahrspur>, verkehr: Fahrverkehr, modelle: SpielbrettModelle,
    materialien: SpielbrettMaterialien, dunkelheit: Float, vorrat: Map<KartenEcke,Map<Rohstoff,Int>>,
) {
    val weg = remember(linie) { Fahrweg(linie.fahrten.first().spur.punkte.positionen(GLEIS_OBERKANTE)) }
    verkehr.strecke(weg)
    val (zug, zeit) = linie.aktuell(verkehr.millis) ?: return
    Zugmodelle(zug, zeit, modelle, vorrat[zug.start], verkehr, weg) { i, s ->
        zug.spur.zugpunkt(i, s).lage(GLEIS_OBERKANTE)
    }
    if (dunkelheit > 0f && zug.frontlichtImFreien(zeit)) {
        zug.position(0, zeit)?.let { punkt ->
            Lokscheinwerfer(punkt, punkt.lage(GLEIS_OBERKANTE).drehung, modelle.licht, dunkelheit)
        }
    }

    if (zug.fahrzeuge.first() != SpielbrettModellAsset.DAMPFLOK) return
    // Keine neuen Dampfwolken unter dem Dach. Bereits ausgestoßener Dampf steigt weiter auf.
    val dampf = materialien.landschaft(Color(0xBBDDE3DF))
    repeat(4) { i ->
        val alter = zeit % .29f + i * .29f
        val ausstoss = zeit - alter
        val s = ausstoss * zug.tempo + .12f
        if (s < .7f || s > zug.spur.laenge - .7f) return@repeat
        val t = alter / 1.16f
        val schlot = zug.position(0, ausstoss)?.versetzt(.12f, 0f) ?: return@repeat
        val radius = (.018f + .105f * t) * min(1f, (1f - t) * 2.5f)
        SphereNode(radius = 1f, stacks = 5, slices = 7, materialInstance = dampf,
            position = Position(schlot.x + .05f * t, GLEIS_OBERKANTE + .218f + .36f * t, schlot.z),
            scale = Scale(radius))
    }
}

@Composable
internal fun SceneScope.Zugmodelle(
    zug: Dampfzug<*>, zeit: Float, modelle: SpielbrettModelle, vorrat: Map<Rohstoff, Int>?,
    verkehr: Fahrverkehr, weg: Fahrweg, position: (Int, Float) -> Fahrzeuglage,
) {
    // Nur ausgeloste Flachwagen erhalten eine Ladung aus dem Vorrat. Die anderen
    // Wagen bleiben auch bei einem leeren oder einseitig bestückten Lager erhalten.
    val fracht = remember(zug, vorrat) {
        zug.fahrzeuge.map { if (it == SpielbrettModellAsset.FLACHWAGEN) vorrat?.ladung() else null }
    }
    zug.fahrzeuge.forEachIndexed { i, standard ->
        val s = zug.abstand(i, zeit) ?: return@forEachIndexed
        val lage = position(i, s)
        val ware = fracht[i]
        val asset = if (ware == null) standard else gueterwagen(ware)
        key(i) {
            val sichtbar = FahrzeugModell(modelle, asset, lage)
            // Im Inneren der Halle muss der Bahnhof anklickbar bleiben.
            if (sichtbar && s in HALLENKERN..(zug.spur.laenge - HALLENKERN)) verkehr.fahrzeug(weg, lage, asset)
            if (sichtbar && ware != null && asset == SpielbrettModellAsset.FLACHWAGEN) {
                val gut = SpielbrettModellAsset.fuerRohstoff(ware)
                val skala = minOf(.14f/gut.tiefe, .14f/gut.hoehe, .28f/gut.breite)
                val doppelt = gut.breite*skala <= .145f
                repeat(if (doppelt) 2 else 1) { n ->
                    val versatz = if (!doppelt) 0f else if (n == 0) -.075f else .075f
                    FahrzeugModell(modelle, gut, lage, skala, ort = lage.versetzt(versatz, .07f))
                }
            }
        }
    }
}
