package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.planung.GeplanteBewegung
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.auswertung.MilitaerAuswertung
import de.teutonstudio.zentralbank.fachlogik.beobachtung.MilitaerBeobachtung
import de.teutonstudio.zentralbank.fachlogik.beobachtung.SpielBeobachtung
import de.teutonstudio.zentralbank.fachlogik.kapitel.Kapitelstand
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.erhalteSpielerFarbe

/** Lokale und übertragene Beobachtungen verwenden denselben Zeichenweg. */
class MilitaerLage private constructor(
    private val spieler: List<SpielerId>,
    internal val kriege: Collection<Konflikt>,
    internal val belagerungen: List<Belagerung>,
    internal val runde: Int,
    internal val kapitel: Kapitelstand? = null,
    private val kapitelfarben: Map<SpielerId,Color> = emptyMap(),
    quelle: () -> MilitaerBeobachtung?,
) {
    internal val daten by lazy(quelle)
    internal val hatKapitelkrieg get() = kapitel != null && kriege.isNotEmpty()

    internal fun farbe(id: SpielerId): Color =
        kapitelfarben[id] ?: erhalteSpielerFarbe(daten?.farben?.get(id)?.ordinal ?: spieler.indexOf(id))

    companion object {
        fun kapitel(stand: SpielZustand): MilitaerLage {
            val k=requireNotNull(stand.kapitel)
            val ids=stand.spieler.map { it.id }
            return MilitaerLage(ids,k.kriege.map { Konflikt(it.a,it.b) },emptyList(),stand.rundenzähler,
                k,ids.associateWith(stand::kapitelfarbe)) { null }
        }

        fun lokal(stand: SpielZustand, karte: Spielkarte) =
            MilitaerLage(stand.spieler.map { it.id }, stand.konflikte, stand.belagerungen, stand.rundenzähler) {
                MilitaerAuswertung.fuerKarte(stand, karte)
            }

        fun beobachtet(sicht: SpielBeobachtung) =
            MilitaerLage(sicht.spieler.map { it.id }, sicht.kriege, sicht.belagerungen, sicht.runde) { sicht.militaer }
    }
}

/** Gemeinsame Abschnitte werden auch bei überlagerten Ebenen nur einmal gezeichnet. */
internal data class PfadModus(
    val militaer: Boolean = false,
    val wirtschaft: Boolean = false,
    val handelsnetz: Boolean = false,
) {
    val zeigtVerkehr get() = militaer || wirtschaft || handelsnetz
}

internal enum class LinienArt(val hoehe: Float, val pfeil: Boolean = false) {
    GRENZE(AUFLAGEN_HOEHE + OBERFLAECHEN_ABSTAND), GLEIS(GLEIS_OBERKANTE), SEEWEG(WASSER_DREIECK_HOEHE),
    KUTSCHE(OBJEKT_BASIS_HOEHE), HAFENAUSWAHL(WASSER_DREIECK_HOEHE), LANDZUG(OBJEKT_BASIS_HOEHE, true), SEEZUG(WASSER_DREIECK_HOEHE, true),
}

internal data class MilitaerLinie(
    val art: LinienArt,
    val farbe: Color,
    val punkte: List<BrettPunkt>,
    val blockiert: Boolean = false,
    val spur: Float = 0f,
)

internal data class Standort(val ort: BrettPunkt, val hoehe: Float, val radius: Float, val truppenfarbe: Color?)

internal data class Militaerkarte(
    val linien: List<MilitaerLinie>,
    val schraffur: List<List<BrettPunkt>>,
    val standorte: List<Standort>,
)

internal fun militaerkarte(
    modell: Spielbrett3DModell,
    geometrie: SpielbrettGeometrie,
    plan: Gleisplan,
    lage: MilitaerLage?,
    bewegungen: List<GeplanteBewegung> = emptyList(),
    modus: PfadModus = PfadModus(militaer = true),
    hafen: KartenEcke? = null,
    marschwege: List<Marschweg> = emptyList(),
): Militaerkarte {
    val daten = lage?.daten
    val linien = mutableListOf<MilitaerLinie>()
    val schraffur = mutableListOf<List<BrettPunkt>>()
    // Die Front gehört im Kapitel auch zum normalen Brett. Truppenringe und
    // militärische Befehle bleiben der Militäransicht vorbehalten.
    if (lage != null && (modus.militaer || lage.hatKapitelkrieg)) {
        for (front in frontverlaeufe(modell, lage.kriege, lage.runde, daten,lage.kapitel)) {
            val rand = mutableMapOf<KartenKante, List<BrettPunkt>>()
            val farben = mutableMapOf<KartenKante, Color>()
            for ((id, kanten) in front.grenzen.groupBy { it.spieler }) {
                val pfade = grenzlinien(geometrie, kanten)
                val farbe = lage.farbe(id)
                for (kante in kanten) {
                    val punkte = pfade.getValue(kante.kante)
                    linien += MilitaerLinie(LinienArt.GRENZE, farbe, punkte)
                    if (!kante.kontakt) {
                        rand[kante.kante] = punkte
                        farben[kante.kante] = farbe
                    }
                }
            }
            schraffur += frontSchraffur(geometrie, front.niemandsland, rand) { kante, punkte ->
                linien += MilitaerLinie(LinienArt.GRENZE, farben.getValue(kante), punkte)
            }
        }
    }
    val mitGleisen = modus.militaer || modus.handelsnetz
    val anschluesse = if (mitGleisen) daten?.schienen.orEmpty().associateBy { it.kante } else emptyMap()
    if (mitGleisen) for (objekt in modell.kantenObjekte) {
        if (objekt.typ.form != SpielObjektForm.SCHIENE) continue
        val gleis = plan.strecken[objekt.position] ?: continue
        val punkte = gleis.punkte.map { it.ort }
        val netz = anschluesse[objekt.position]
        if (objekt.typ.zustand == ObjektDarstellungsZustand.ZERSTOERT || lage == null || netz == null || netz.spieler.isEmpty()) {
            linien += MilitaerLinie(LinienArt.GLEIS, objekt.typ.farbe, punkte)
        } else {
            netz.spieler.forEachIndexed { index, id ->
                linien += MilitaerLinie(LinienArt.GLEIS, lage.farbe(id), punkte, id in netz.blockiertFuer,
                    index - (netz.spieler.size - 1) / 2f)
            }
        }
    }
    if (modus.zeigtVerkehr) for (objekt in modell.kantenObjekte) {
        if (objekt.erinnerung) continue
        val punkte = objekt.kutschenpunkte(geometrie, plan) ?: continue
        linien += MilitaerLinie(LinienArt.KUTSCHE,objekt.typ.farbe,punkte)
    }
    linien += frachtlinien(modell, geometrie, plan, lage, modus, hafen)
    if (modus.militaer && lage != null) for (bewegung in bewegungen) {
        val art = if (bewegung.typ == KriegsEinheitTyp.PANZER) LinienArt.LANDZUG else LinienArt.SEEZUG
        val punkte = (listOf(bewegung.start) + bewegung.weg).mapNotNull { kante ->
            val start = geometrie.punkt(kante.anfang) ?: return@mapNotNull null
            val ende = geometrie.punkt(kante.ende) ?: return@mapNotNull null
            (start + ende) * .5f
        }
        if (punkte.size == bewegung.weg.size + 1 && punkte.size > 1) {
            linien += MilitaerLinie(art, lage.farbe(bewegung.spieler), punkte)
        }
    }
    // Kapiteltruppen ziehen von Ecke zu Ecke. Die gleiche Pfeilprojektion wie im
    // klassischen Panzermodus folgt auf Brett und Karte jeder Kamerabewegung.
    val land by lazy { modell.auflagen.pfadLand() }
    for (marsch in marschwege) {
        val punkte = marsch.seemarsch({ it in land }, geometrie::punkt, geometrie::pfadMitte, geometrie::kuestenpunkt).filterNotNull()
        if (punkte.size==marsch.ecken.size && punkte.size>1)
            linien += MilitaerLinie(LinienArt.LANDZUG,marsch.farbe,punkte)
    }
    val standorte = plan.stationen.values.mapTo(mutableListOf()) {
        Standort(it.mitte, OBJEKT_BASIS_HOEHE, it.radius, null)
    }
    for (objekt in modell.kantenObjekte) {
        if (!objekt.istLandfahrt || objekt.erinnerung) continue
        objekt.routenStart?.let { geometrie.punkt(it) }?.let {
            standorte += Standort(it,OBJEKT_BASIS_HOEHE,.45f,null)
        }
        objekt.zielbetrieb?.let {
            standorte += Standort(geometrie.dreieck(it).mittelpunkt,OBJEKT_BASIS_HOEHE,.24f,null)
        }
    }
    for (feld in modell.feldObjekte) {
        if (feld.typ.modellAsset == SpielbrettModellAsset.BOHRINSEL) {
            standorte += Standort(geometrie.dreieck(feld.position).mittelpunkt, WASSER_DREIECK_HOEHE, .32f, null)
        }
    }
    for (gruppe in modell.eckObjekte) {
        if (gruppe.typ.form!=SpielObjektForm.PANZER) continue
        val punkt = geometrie.punkt(gruppe.position) ?: continue
        standorte += Standort(punkt,OBJEKT_BASIS_HOEHE,.41f,gruppe.typ.farbe.takeIf { modus.militaer })
    }
    for (gruppe in modell.kantenObjekte) {
        val hoehe = when (gruppe.typ.form) {
            SpielObjektForm.PANZER -> OBJEKT_BASIS_HOEHE
            SpielObjektForm.KRIEGSSCHIFF -> WASSER_DREIECK_HOEHE
            else -> continue
        }
        val a = geometrie.punkt(gruppe.position.anfang) ?: continue
        val b = geometrie.punkt(gruppe.position.ende) ?: continue
        // Auch im Handelsnetz Platz für die Modelle lassen, dort aber keine Truppen markieren.
        val farbe = if (!modus.militaer) null else
            gruppe.typ.spieler.singleOrNull()?.let { lage?.farbe(SpielerId(it)) } ?: gruppe.typ.farbe
        standorte += Standort(gruppe.truppenpunkt(a,b) ?: ((a + b) * .5f), hoehe, .41f, farbe)
    }
    return Militaerkarte(linien, schraffur, standorte)
}

private fun frachtlinien(
    modell: Spielbrett3DModell,
    geometrie: SpielbrettGeometrie,
    plan: Gleisplan,
    lage: MilitaerLage?,
    modus: PfadModus,
    hafen: KartenEcke?,
): List<MilitaerLinie> = buildList {
    // Ölaufträge existieren auch zwischen zwei Abholungen. Das animierte Schiff nicht doppelt zählen.
    val weitere = modell.weitereFrachtpfade
    val ids = weitere.mapNotNullTo(hashSetOf()) { it.id }
    val schiffe = modell.kantenObjekte.asSequence().filterNot { it.objektId in ids }.mapNotNull { it.frachtpfad() }
    val routen = (schiffe + weitere).filter { pfad ->
        modus.wirtschaft || modus.handelsnetz || modus.militaer && pfad.insel == null || pfad.amHafen(hafen)
    }
    // Auf einem gemeinsamen Abschnitt hat die Hafenauswahl Vorrang, danach eine offene Route.
    fun gesperrt(pfad: Frachtpfad) = pfad.blockiert || pfad.id in lage?.daten?.inaktiveSeewege.orEmpty()
    val gezeichnet = hashSetOf<KartenKante>()
    val anleger = hashSetOf<Pair<KartenEcke, DreieckPosition>>()
    val zufahrten = hashSetOf<KartenEcke>()
    for (route in routen.sortedWith(compareBy({ !it.amHafen(hafen) }, { gesperrt(it) }, { it.id }))) {
        val gewaehlt = route.amHafen(hafen)
        val art = if (gewaehlt) LinienArt.HAFENAUSWAHL else LinienArt.SEEWEG
        val blockiert = gesperrt(route)
        val farbe = when {
            gewaehlt && blockiert -> Color(0xFFFF6559)
            route.insel != null -> route.farbe
            gewaehlt -> Color(0xFF63DDE1)
            else -> route.besitzer?.let { lage?.farbe(it) } ?: route.farbe
        }
        for (kante in route.kanten) {
            if (!gezeichnet.add(kante)) continue
            val punkte = plan.seewege.getValue(kante)
            add(MilitaerLinie(art, farbe, punkte.map { it.ort }, blockiert))
        }
        if (plan.anleger.isNotEmpty()) for (e in listOf(route.start, route.ziel)) {
            val ufer = plan.anleger[e] ?: continue
            if (zufahrten.add(e)) add(MilitaerLinie(art, farbe, listOf(ufer, plan.seepunkte.getValue(e)), blockiert))
        }
        if (route.insel != null && anleger.add(route.ziel to route.insel)) {
            val ende = geometrie.punkt(route.ziel) ?: continue
            add(MilitaerLinie(art, farbe, listOf(ende, geometrie.dreieck(route.insel).mittelpunkt), blockiert))
        }
    }
}

private fun BrettPunkt.raum() = Kugelpunkt(x.toDouble(), 0.0, z.toDouble())

internal fun grenzlinien(
    geometrie: SpielbrettGeometrie,
    kanten: List<FrontKante>,
): Map<KartenKante, List<BrettPunkt>> = frontboegen(kanten, GRUNDDREIECK_SEITENLAENGE.toDouble(),
    { requireNotNull(geometrie.punkt(it)).raum() },
    { geometrie.dreieck(it.zu3DPosition()).mittelpunkt.raum() },
).mapValues { (_, pfad) -> pfad.map { BrettPunkt(it.x.toFloat(), it.z.toFloat()) } }

/** Eine Ecke mit zwei Nachbarn liegt auf einer durchgehenden Front. Drei Mittelungen
 * unterdrücken das Gittermuster, Enden und Verzweigungen bleiben an ihrem Ort. */
internal fun frontboegen(
    kanten: List<FrontKante>,
    seite: Double,
    ort: (KartenEcke) -> Kugelpunkt,
    zentrum: (KartenFeld) -> Kugelpunkt,
): Map<KartenKante, List<Kugelpunkt>> {
    val anschluss = mutableMapOf<KartenEcke, MutableList<FrontKante>>()
    fun FrontKante.gegenueber(ecke: KartenEcke) = if (kante.anfang == ecke) kante.ende else kante.anfang
    val versatz = kanten.associateWith { rand ->
        val (a, b) = rand.kante
        anschluss.getOrPut(a) { mutableListOf() } += rand
        anschluss.getOrPut(b) { mutableListOf() } += rand
        val mitte = (ort(a) + ort(b)) * .5
        val innen = zentrum(rand.innen)
        (innen - mitte) * if (rand.kontakt) .21 else .045
    }
    var punkte = anschluss.keys.associateWith(ort)
    repeat(3) {
        punkte = anschluss.mapValues { (ecke, arme) ->
            val p = punkte.getValue(ecke)
            if (arme.size != 2) p else {
                val a = punkte.getValue(arme[0].gegenueber(ecke))
                val b = punkte.getValue(arme[1].gegenueber(ecke))
                p * .5 + (a + b) * .25
            }
        }
    }
    val knoten = anschluss.mapValues { (ecke, arme) ->
        val p = ort(ecke)
        val delta = punkte.getValue(ecke) - p
        // Auch sehr kleine eingeschlossene Gebiete müssen sichtbar bleiben.
        val grenze = seite * .42
        val mitte = p + delta * (grenze / maxOf(grenze, delta.laenge()))
        val abstand = when (arme.size) {
            1 -> if (arme[0].kontakt) versatz.getValue(arme[0]) else Kugelpunkt(0.0,0.0,0.0)
            2 -> (versatz.getValue(arme[0]) + versatz.getValue(arme[1])) * .5
            else -> Kugelpunkt(0.0,0.0,0.0)
        }
        mitte + abstand
    }
    // Die Bögen treffen einander tangential in der Mitte zweier geglätteter Stützpunkte.
    fun halb(rand: FrontKante, ecke: KartenEcke, mitMitte: Boolean): List<Kugelpunkt> {
        val p = knoten.getValue(ecke)
        val nachbar = anschluss.getValue(ecke).singleOrNull { it != rand } ?: return listOf(p)
        val q = (p + knoten.getValue(nachbar.gegenueber(ecke))) * .5
        val r = (p + knoten.getValue(rand.gegenueber(ecke))) * .5
        val schritte = if (mitMitte) 4 else 3
        return (0..schritte).map { i ->
            val t = .5 + i / 8.0
            val u = 1.0 - t
            (q * (u * u) + r * (t * t)) + p * (2 * t * u)
        }
    }
    return kanten.associate { rand ->
        val (a, b) = rand.kante
        rand.kante to (halb(rand, a, mitMitte = true) + halb(rand, b, mitMitte = false).asReversed())
    }
}

/** Folge am Endpunkt der Kante dem nächsten Rand desselben Landstücks.
 * So bleiben auch zwei Abschnitte mit einer gemeinsamen Ecke getrennt. */
internal fun randwege(felder: Set<KartenFeld>): List<List<Pair<KartenEcke,KartenEcke>>> = buildList {
    val weiter = mutableMapOf<Pair<KartenEcke,KartenEcke>, KartenEcke>()
    for (feld in felder) {
        val ecken = feld.ecken()
        for (i in ecken.indices) weiter[ecken[i] to ecken[(i+1)%3]] = ecken[(i+2)%3]
    }
    val rand = weiter.keys.filterTo(linkedSetOf()) { (a,b) -> (b to a) !in weiter }
    while (rand.isNotEmpty()) {
        val start = rand.first()
        val weg = mutableListOf<Pair<KartenEcke,KartenEcke>>()
        var kante = start
        do {
            rand.remove(kante)
            weg += kante
            val bis = kante.second
            var nach = weiter.getValue(kante)
            while ((nach to bis) in weiter) nach = weiter.getValue(nach to bis)
            kante = bis to nach
        } while (kante != start)
        add(weg)
    }
}

/** Eine gemeinsame Kontur für Linien und Schraffur. An der Küste und am
 * neutralen Rand schließen sich die Farben in der Mitte der freien Strecke. */
internal fun frontSchraffur(
    geometrie: SpielbrettGeometrie,
    felder: Set<KartenFeld>,
    rand: Map<KartenKante, List<BrettPunkt>>,
    abschluss: (KartenKante, List<BrettPunkt>) -> Unit = { _, _ -> },
): List<List<BrettPunkt>> = randwege(felder).map { weg ->
    val kanten = weg.map { (a,b) -> KartenKante.zwischen(a,b) }
    val start = kanten.indexOfFirst { it in rand }
    if (start < 0) {
        // Ein geschlossenes Binnenufer hat keine farbigen Endpunkte. Für jede
        // Uferkante die Farbe der nächstgelegenen Frontlinie übernehmen.
        val ufer = weg.map { requireNotNull(geometrie.punkt(it.first)) }
        for (i in ufer.indices) {
            val a = ufer[i]
            val b = ufer[(i + 1) % ufer.size]
            val mitte = (a + b) * .5f
            val seite = rand.minByOrNull { (_, linie) ->
                val d = (linie.first() + linie.last()) * .5f - mitte
                d.x * d.x + d.z * d.z
            }
            if (seite != null) abschluss(seite.key, listOf(a,b))
        }
        return@map ufer
    }
    val kontur = mutableListOf<BrettPunkt>()
    // Ein zusätzlicher Besuch der Startkante schließt auch eine Lücke über den Listenanfang.
    var letzte = start
    for (i in start..start + weg.size) {
        val index = i % weg.size
        val kante = kanten[index]
        val punkte = rand[kante] ?: continue
        val linie = if (weg[index].first == kante.anfang) punkte else punkte.asReversed()
        if (i > start && (i > letzte + 1 || kontur.last() != linie.first())) {
            val luecke = mutableListOf(kontur.last())
            for (j in letzte+2 until i) luecke += requireNotNull(geometrie.punkt(weg[j % weg.size].first))
            luecke += linie.first()
            val mitte = luecke.size / 2
            if (luecke.size % 2 == 0) luecke.add(mitte, (luecke[mitte-1] + luecke[mitte]) * .5f)
            abschluss(kanten[letzte % weg.size], luecke.take(mitte+1))
            abschluss(kante, luecke.drop(mitte))
            kontur += luecke.subList(1, luecke.lastIndex)
        }
        if (i < start + weg.size) kontur += linie
        letzte = i
    }
    kontur
}
