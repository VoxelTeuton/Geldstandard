package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Die Kanten des Ikosaedernetzes haben unterschiedliche Längen. Gemessen
 * wird der Bogen auf der Kugel, auch über Pole und die Datumsgrenze hinweg. */
internal class Kugelspur(val punkte: List<Kugelpunkt>, val radius: Double) : Zugspur {
    private val richtungen = punkte.map { it.normiert() }
    private val strecke: DoubleArray = DoubleArray(punkte.size).apply {
        for (i in 1 until size) {
            val a = richtungen[i-1]
            val b = richtungen[i]
            this[i] = this[i-1] + radius * atan2((a kreuz b).laenge(), a mal b)
        }
    }
    override val laenge: Float = strecke.last().toFloat()

    fun normal(abstand: Float): Kugelpunkt {
        if (abstand <= 0f) return richtungen.first()
        if (abstand >= laenge) return richtungen.last()
        val s = abstand.toDouble()
        val index = strecke.binarySearch(s)
        if (index >= 0) return richtungen[index]
        val i = -index - 1
        val a = sin((strecke[i] - s) / radius)
        val b = sin((s - strecke[i-1]) / radius)
        return (richtungen[i-1] * a + richtungen[i] * b).normiert()
    }

    fun lage(s: Float, hoehe: Float, zurueck: Boolean = false, winkel: Float = 0f, spur: Float = 0f): Fahrzeuglage {
        val n = normal(s)
        // Die beiden Achsen richten sich schon beim Einlenken nach der nächsten Kante.
        val delta = normal(s + .24f) - normal(s - .24f)
        val quer = delta kreuz n
        val seite = if (quer.laenge() > 1e-10) quer.normiert() else ((n - normal(s - .24f)) kreuz n).normiert()
        val vor = (n kreuz seite) * cos(winkel.toDouble()) - seite * sin(winkel.toDouble())
        val richtung = if (zurueck) vor * -1.0 else vor
        val ort = (n * (radius + hoehe) + (richtung kreuz n) * spur.toDouble())
        return Fahrzeuglage(ort.position(), richtung.position(), n.position())
    }
}

internal val KantenObjektAuflage.hatKugelfahrt: Boolean
    get() = routenStart != null && bewegungsRoute.isNotEmpty() &&
        (istLandfahrt || typ.form == SpielObjektForm.FRACHTSCHIFF)

internal class Kugelfahrt(
    val objekt: KantenObjektAuflage, val spur: Kugelspur, versatz: Float,
) {
    val schiff = objekt.typ.form == SpielObjektForm.FRACHTSCHIFF
    private val abstand = minOf(.84f, spur.laenge * .30f)
    val pendel = Pendelfahrt(spur.laenge - 2*abstand, if (schiff) SEE_MS_PRO_EINHEIT else LAND_MS_PRO_EINHEIT)
    private val zeitversatz = (versatz * pendel.dauerMillis).toLong()
    val weg = Fahrweg(spur.punkte.map { it.position() }, objekt.objektId.takeIf { schiff })
    val aktiv = objekt.typ.zustand != ObjektDarstellungsZustand.VERLASSEN

    fun position(millis: Long): Pendelposition =
        pendel.position(if (aktiv) ((millis + zeitversatz) % pendel.dauerMillis).toFloat() else 0f)

    fun lage(p: Pendelposition) = spur.lage(abstand + p.abstand, if (schiff) KUGEL_WASSER else .02f,
        p.zurueck, p.winkel, if (schiff) .18f else LANDSPUR)
}

internal fun Kugelwege.fahrten(kanten: List<KantenObjektAuflage>): List<Kugelfahrt> {
    val versetzt = zeitversetzteFrachter(kanten)
    val abfahrten = landversatz(kanten)
    return kanten.mapNotNull { o ->
        if (!o.hatKugelfahrt) return@mapNotNull null
        val ecken = o.bewegungsRoute.routenEcken(o.routenStart) ?: return@mapNotNull null
        val punkte = route(ecken, o.typ.form == SpielObjektForm.FRACHTSCHIFF)
        val versatz = if (o.objektId in versetzt) .5f else abfahrten[o.objektId] ?: 0f
        Kugelfahrt(o, Kugelspur(punkte, radius), versatz)
    }
}

internal fun Kugelwege.bahnlinien(modell: Spielbrett3DModell, zufall: Random = Random.Default): List<Zuglinie<Kugelspur>> {
    val stationen = modell.eckObjekte.filter {
        when (it.typ.form) {
            SpielObjektForm.BAHNHOF, SpielObjektForm.GROSSBAHNHOF, SpielObjektForm.HAUPTBAHNHOF,
            SpielObjektForm.HAFEN, SpielObjektForm.GROSSHAFEN -> true
            else -> false
        }
    }.associateBy { it.position }
    val gleise = modell.kantenObjekte.filter {
        it.typ.form == SpielObjektForm.SCHIENE && it.typ.zustand != ObjektDarstellungsZustand.ZERSTOERT &&
            it.typ.zustand != ObjektDarstellungsZustand.VERLASSEN
    }.map { it.position }
    return zuglinien(stationen.keys, gleise, zufall,
        diesel = { stationen.getValue(it).typ.fuhrpark?.antrieb == Lokantrieb.DIESEL }) { route ->
        val punkte = route.map(::punkt)
        Kugelspur(punkte, radius) to Kugelspur(punkte.asReversed(), radius)
    }
}

@Composable
internal fun SceneScope.Kugelverkehr(
    fahrten: List<Kugelfahrt>, linien: List<Zuglinie<Kugelspur>>, verkehr: Fahrverkehr,
    modelle: SpielbrettModelle, material: SpielbrettMaterialien, vorrat: Map<KartenEcke, Map<Rohstoff, Int>>,
) {
    for (fahrt in fahrten) key(fahrt.objekt.objektId, fahrt.objekt.position) {
        val objekt = fahrt.objekt
        val p = fahrt.position(verkehr.millis)
        val lage = fahrt.lage(p)
        verkehr.strecke(fahrt.weg)
        if (fahrt.schiff) {
            val asset = objekt.typ.modellAsset ?: SpielbrettModellAsset.FRACHTSCHIFF
            val faktor = FRACHTER_LAENGE / asset.breite
            if (fahrt.aktiv) verkehr.fahrzeug(fahrt.weg, lage, asset, faktor)
            if (!FahrzeugModell(modelle, asset, lage, faktor, objekt.typ.farbe)) {
                SphereNode(radius = .18f, stacks = 6, slices = 8, materialInstance = material.objekt(objekt.typ),
                    position = lage.ort)
            }
        } else Landfahrzeug(objekt, lage, p.zurueck, modelle, material.objekt(objekt.typ), verkehr, fahrt.weg)
    }
    if (linien.isEmpty() || !zugmodelle.all(modelle::verfuegbar)) return
    for (linie in linien) key(linie) {
        val weg = remember(linie) { Fahrweg(linie.fahrten.first().spur.punkte.map { it.position() }) }
        verkehr.strecke(weg)
        val fahrt = linie.aktuell(verkehr.millis)
        if (fahrt != null) {
            val (zug, zeit) = fahrt
            Zugmodelle(zug, zeit, modelle, vorrat[zug.start], verkehr, weg) { _, s ->
                zug.spur.lage(s, .02f)
            }
        }
    }
}
