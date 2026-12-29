package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.modell.*

/** Ein zusammenhängendes Teildreieck des Ikosaeders. Die Projektion auf die
 * Tangentialebene hält Großkreise gerade. So können Wald, Gebirge und Küste
 * dieselben Erzeuger wie das ebene Brett verwenden, auch über den Polen. */
internal class Kugelausschnitt(val felder: List<KartenFeld>) : LandschaftsGeometrie {
    private val radius = Kugelnetz.fuer(felder.first()).radius.toDouble()
    private val ecken = List(3) { Kugelnetz.punkt(felder[it * (felder.size / 4)].ecken().first()) }
    val mitte = ecken.reduce(Kugelpunkt::plus).normiert()
    val reichweite = ecken.maxOf { (it - mitte).laenge() } * radius
    private val x = ((ecken[1] - ecken[0]) kreuz mitte).normiert()
    private val z = mitte kreuz x

    override fun punkt(ecke: KartenEcke) = projizieren(Kugelnetz.punkt(ecke))

    private fun projizieren(p: Kugelpunkt): BrettPunkt {
        val faktor = radius / (p mal mitte)
        return BrettPunkt(((p mal x) * faktor).toFloat(), ((p mal z) * faktor).toFloat())
    }

    // Winkelhalbierende und Sättel direkt auf der Kugel berechnen. In
    // benachbarten Projektionen hätten sie sonst leicht verschiedene Enden.
    fun uferanschluss(ecke: KartenEcke, a: Uferkante, b: Uferkante, fels: Float, breite: Float): Brandungspunkt {
        fun Uferkante.raus() = (Kugelnetz.punkt(this.b) kreuz Kugelnetz.punkt(this.a)).normiert()
        val p = Kugelnetz.punkt(ecke) * radius
        val richtung = (a.raus() + b.raus()).normiert()
        return Brandungspunkt(projizieren(p + richtung * breite.toDouble()), projizieren(p + richtung * .92), fels)
    }

    fun kantenpunkt(a: KartenEcke, b: KartenEcke, t: Float) =
        projizieren(Kugelnetz.punkt(a) * (1.0 - t) + Kugelnetz.punkt(b) * t.toDouble())

    override fun dreieck(position: DreieckPosition) =
        GrundDreieck(position, position.zuKartenFeld().ecken().map(::punkt))

    private fun radial(px: Float, pz: Float) =
        (mitte * radius + x * px.toDouble() + z * pz.toDouble()).normiert()

    fun brandung(p: BrettPunkt) = (radial(p.x, p.z) * (radius + BRANDUNG_HOEHE - KUGEL_DECK)).vektor()

    fun woelben(mesh: GelaendeMeshDaten): GelaendeMeshDaten {
        val punkte = mesh.ecken.map { (p,n) ->
            val hoch = radial(p.x, p.z)
            val ort = hoch * (radius + p.y - KUGEL_DECK)
            val quer = (z kreuz hoch).normiert()
            val normale = quer * n.x.toDouble() + hoch * n.y.toDouble() + (hoch kreuz quer) * n.z.toDouble()
            GelaendeMeshEcke(ort.vektor(), normale.vektor())
        }
        // Das Netz zählt die Ecken von außen gegen den Uhrzeigersinn,
        // das ebene Brett in der Gegenrichtung.
        return GelaendeMeshDaten(punkte, mesh.indizes.asReversed())
    }
}

internal fun Kugelboden.ausschnitte(): List<Kugelausschnitt> {
    val anzahl = if (netz == Kugelnetz.R30) 64 else 256
    return buildList {
        for (i in netz.felder.indices step anzahl) {
            val felder = netz.felder.subList(i, i + anzahl)
            if (felder.any(land::containsKey)) add(Kugelausschnitt(felder))
        }
    }
}

internal class KugelBau(modell: Spielbrett3DModell) {
    val felder = buildMap {
        for ((position, typ) in modell.feldObjekte) {
            if (typ.form == SpielObjektForm.MARKIERUNG && typ.modellAsset?.istVorkommen != true) continue
            val radius = if (typ.modellAsset?.istVorkommen == true) .38f else .51f
            put(position, maxOf(get(position) ?: 0f, radius))
        }
    }
    val ecken = modell.eckObjekte.filter { it.typ.form != SpielObjektForm.MARKIERUNG }
        .mapTo(hashSetOf()) { it.position }
    val landwege = modell.kantenObjekte.landwege()
    val wege = modell.kantenObjekte.filter { it.typ.form == SpielObjektForm.SCHIENE }
        .mapTo(hashSetOf()) { it.position } + landwege
}

private fun Kugelausschnitt.freihalten(
    nachbarn: List<DreieckAuflage>, bau: KugelBau,
): Map<DreieckPosition, List<Bauflaeche>> {
    val flaechen = mutableMapOf<DreieckPosition, MutableList<Bauflaeche>>()
    fun sperre(feld: KartenFeld, flaeche: Bauflaeche) {
        flaechen.getOrPut(feld.zu3DPosition()) { mutableListOf() }.add(flaeche)
    }
    // Eine Krone auf der gemeinsamen Schräge kann in den Umriss des
    // Nachbargebäudes ragen, auch wenn dieses im nächsten Abschnitt steht.
    for ((position) in nachbarn) {
        val radius = bau.felder[position] ?: continue
        val feld = position.zuKartenFeld()
        val haus = Bauflaeche(dreieck(position).mittelpunkt, radius)
        sperre(feld, haus)
        for (kante in feld.kanten()) {
            for (nebenan in angrenzendeFelder(kante)) if (nebenan != feld) sperre(nebenan, haus)
        }
    }
    if (bau.ecken.isEmpty() && bau.wege.isEmpty()) return flaechen
    for (feld in felder) {
        for (e in feld.ecken()) if (e in bau.ecken) sperre(feld, Bauflaeche(punkt(e), .60f))
        for (k in feld.kanten()) if (k in bau.wege) {
            val breite = if (k in bau.landwege) LANDWEG_HALBBREITE else GLEIS_HALBBREITE
            sperre(feld, Bauflaeche(punkt(k.anfang), breite, punkt(k.ende)))
        }
    }
    return flaechen
}

/** Die Nachbarreihe bestimmt gemeinsame Sättel, Waldkanten und Strandenden.
 * Nur die Felder des eigenen Abschnitts geben Dreiecke aus. */
internal fun Kugelausschnitt.details(
    boden: Kugelboden, bau: KugelBau, nah: Boolean,
    zusatz: MutableList<Landschaftsdetail>? = null,
    uebersicht: Boolean = false,
    ausgeben: (Color, GelaendeMeshDaten) -> Unit,
): Kueste? {
    val land = felder.mapNotNull { feld ->
        val f = boden.land[feld] ?: return@mapNotNull null
        if (uebersicht && f.typ.relief != DreieckRelief.GEBIRGE &&
            f.typ.modellAsset != SpielbrettModellAsset.GELAENDE_WALD) null else f
    }
    if (land.isEmpty()) return null
    val eigene = land.mapTo(hashSetOf()) { it.position }
    val umfeld = land.flatMapTo(hashSetOf()) { it.position.zuKartenFeld().ecken() }
        .flatMapTo(hashSetOf()) { angrenzendeFelder(it) }
    val nachbarn = umfeld.mapNotNull(boden.land::get)
    val kueste = if (uebersicht) null else {
        val binnen = umfeld.filter { it in boden.binnen }.mapTo(hashSetOf()) { it.zu3DPosition() }
        erstelleKueste(this, nachbarn, binnen, eigene::contains)
    }
    fun zeichnen(farbe: Color, mesh: GelaendeMeshDaten?) {
        if (mesh != null) ausgeben(farbe, woelben(mesh))
    }
    zeichnen(Sandfarbe, kueste?.sand)
    zeichnen(Klippenfarbe, kueste?.felsen)
    val berge = erstelleGebirgsMesh(this, nachbarn.filterNot { it.position in bau.felder },
        bau.wege, bau.ecken, uebersicht = uebersicht, zeichnen = eigene::contains)
    zeichnen(GelaendeDarstellung.getValue(GelaendeTyp.GEBIRGE).farbe, berge?.fels)
    zeichnen(Schieferfarbe, berge?.schiefer)
    zeichnen(Schneefarbe, berge?.schnee)
    val wald = if (uebersicht) emptySet() else nachbarn.filter { it.typ.modellAsset == SpielbrettModellAsset.GELAENDE_WALD }
        .mapTo(hashSetOf()) { it.position.zuKartenFeld() }
    val pflanzen = landschaftsdetails(land, wald).ausserhalbVon(freihalten(nachbarn, bau))
    if (uebersicht) {
        zeichnen(Kronenfarbe, pflanzen.kronendach())
        return null
    }
    val motive = if (nah) pflanzen else pflanzen.filter {
        if (!it.fernSichtbar) zusatz?.add(it)
        it.fernSichtbar
    }
    for ((farbe, mesh) in motive.vegetationsMeshes()) zeichnen(farbe, mesh)
    return kueste
}
