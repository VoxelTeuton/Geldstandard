package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.*

internal val Kugelmeer = DreieckTyp("Meer", Color(0xFF1565A8))
internal val Kugelbinnenmeer = DreieckTyp("Binnenmeer", Color(0xFF339D96))
internal const val KUGEL_DECK = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE
internal const val KUGEL_WASSER = WASSER_DREIECK_HOEHE - KUGEL_DECK

/** Der Spielradius bleibt die Deckfläche. So liegen Auswahl, Modelle und Treffer
 * weiterhin auf derselben Höhe. Das Meer liegt wie auf der Ebene darunter. */
internal class Kugelboden(val netz: Kugelnetz, auflagen: List<DreieckAuflage>) {
    val land = auflagen.filter { it.ebene == AuflagenEbene.LAND }.associateBy { it.position.zuKartenFeld() }
    val binnen by lazy { KartenHexagon(radius = netz.seite, kugel = true).binnenmeerFelder(land.keys) }

    fun typ(f: KartenFeld) = land[f]?.mitBodenton()?.typ ?: if (f in binnen) Kugelbinnenmeer else Kugelmeer
}

internal fun Kugelpunkt.vektor() = GelaendeMeshVektor(x.toFloat(), y.toFloat(), z.toFloat())

internal const val KUGEL_GRUPPE = 12_288

private class Kugelgruppe(
    val radius: Double, val typ: DreieckTyp, val ausgeben: (DreieckTyp, GelaendeMeshDaten) -> Unit,
) {
    private var ecken = mutableListOf<GelaendeMeshEcke>()
    private var indizes = mutableListOf<Int>()
    private val grund = mutableMapOf<KartenEcke, Int>()

    fun wasser(feld: KartenFeld) {
        for (e in feld.ecken()) {
            indizes += grund.getOrPut(e) {
                val p = Kugelnetz.punkt(e)
                ecken += GelaendeMeshEcke((p * (radius + KUGEL_WASSER)).vektor(), p.vektor())
                ecken.lastIndex
            }
        }
        if (indizes.size == KUGEL_GRUPPE) abschliessen()
    }

    // Sechs Punkte statt 27 je Feld. Die geneigten Ränder teilen sich die
    // Außennormalen. Nur zur Wasserseite braucht der Sockel eine Wand.
    fun land(feld: KartenFeld, land: Set<KartenFeld>, wasserecken: BooleanArray) {
        if (indizes.size + 39 > KUGEL_GRUPPE) abschliessen()
        val basis = ecken.size
        val e = feld.ecken()
        val p = e.map(Kugelnetz.Companion::punkt)
        val mitte = (p[0] + p[1] + p[2]) * (1.0 / 3)
        val anteil = 2.0 * GELAENDE_BEVEL_BREITE / AUFLAGEN_RADIUS
        for (a in p) {
            val innen = (a + (mitte - a) * anteil).normiert()
            ecken += GelaendeMeshEcke((innen * radius).vektor(), innen.vektor())
        }
        for (a in p) {
            val n = (a + (a - mitte).normiert() * (2.0 * GELAENDE_BEVEL_HOEHE / GELAENDE_BEVEL_BREITE)).normiert()
            ecken += GelaendeMeshEcke((a * (radius - GELAENDE_BEVEL_HOEHE)).vektor(), n.vektor())
        }
        indizes.addAll(listOf(basis, basis + 1, basis + 2))
        for (i in 0..2) {
            val j = (i + 1) % 3
            val a = basis + i
            val b = basis + j
            indizes.addAll(listOf(a, a+3, b+3, a, b+3, b))
            if (!wasserecken[e[i].x] || !wasserecken[e[j].x]) continue
            if (angrenzendeFelder(KartenKante.zwischen(e[i], e[j])).all { it in land }) continue
            val unten = ecken.size
            val n = (p[j] kreuz p[i]).normiert().vektor()
            for (k in listOf(i,j)) ecken += GelaendeMeshEcke((p[k] * (radius + KUGEL_WASSER)).vektor(), n)
            indizes.addAll(listOf(a+3, unten, unten+1, a+3, unten+1, b+3))
        }
    }

    fun abschliessen() {
        if (indizes.isEmpty()) return
        ausgeben(typ, GelaendeMeshDaten(ecken, indizes))
        ecken = mutableListOf()
        indizes = mutableListOf()
        grund.clear()
    }
}

internal fun kugelLandschaft(boden: Kugelboden, ausgeben: (DreieckTyp, GelaendeMeshDaten) -> Unit) {
    val gruppen = mutableMapOf<DreieckTyp, Kugelgruppe>()
    fun gruppe(typ: DreieckTyp) = gruppen.getOrPut(typ) { Kugelgruppe(boden.netz.radius.toDouble(), typ, ausgeben) }
    val wasserecken = BooleanArray(boden.netz.eckenzahl)
    for (feld in boden.netz.felder) {
        if (feld in boden.land) continue
        gruppe(boden.typ(feld)).wasser(feld)
        for (e in feld.ecken()) wasserecken[e.x] = true
    }
    for (feld in boden.land.keys) gruppe(boden.typ(feld)).land(feld, boden.land.keys, wasserecken)
    gruppen.values.forEach { it.abschliessen() }
}

internal fun kugelErtragsringe(ringe: List<Wirtschaftsring>): Map<Color,GelaendeMeshDaten> {
    val gruppen = mutableMapOf<Color,MutableList<GelaendeMeshEcke>>()
    val belegung = mutableMapOf<KartenFeld,MutableMap<SpielerId,Wirtschaftsring>>()
    for (ring in ringe) for (feld in ring.felder) {
        val spieler = belegung.getOrPut(feld) { mutableMapOf() }
        if (ring.faktor > (spieler[ring.besitzer]?.faktor ?: 0)) spieler[ring.besitzer] = ring
    }
    for ((feld,spieler) in belegung) {
        val ort = KartenOrt.Feld(feld)
        val n = ort.kugelMitte()
        val (a,b,c) = ort.kugelEcken().map { (it*.86+n*.14)*(Kugelnetz.fuer(feld).radius+.035) }
        val farben = spieler.values.sortedBy { it.besitzer.wert }
        for ((i,ring) in farben.withIndex()) {
            val ecken = gruppen.getOrPut(ring.ton) { mutableListOf() }
            val schritt = (b-a)*(1.0/farben.size)
            for (p in listOf(a+schritt*i.toDouble(),a+schritt*(i+1.0),c))
                ecken += GelaendeMeshEcke(p.vektor(),n.vektor())
        }
    }
    return gruppen.mapValues { (_,e) -> GelaendeMeshDaten(e,e.indices.toList()) }
}

internal data class Kugelobjekt(val ort: KartenOrt, val typ: SpielObjektTyp) {
    val punkt = ort.kugelMitte()
    val vorkommen = typ.modellAsset?.istVorkommen == true
    val breite = when {
        vorkommen -> .68f
        ort is KartenOrt.Ecke -> 1.05f
        else -> .85f
    }
}

internal fun Spielbrett3DModell.kugelObjekte() = buildList {
    for (o in eckObjekte) add(Kugelobjekt(KartenOrt.Ecke(o.position),o.typ))
    for (o in feldObjekte) add(Kugelobjekt(KartenOrt.Feld(o.position.zuKartenFeld()),o.typ))
    for (o in kantenObjekte) if (o.typ.form != SpielObjektForm.SCHIENE && !o.hatKugelfahrt)
        add(Kugelobjekt(KartenOrt.Kante(o.position),o.typ))
}
