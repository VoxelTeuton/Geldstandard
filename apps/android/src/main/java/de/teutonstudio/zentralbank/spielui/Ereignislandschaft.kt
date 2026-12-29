package de.teutonstudio.zentralbank.spielui

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.kapitel.Bau
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielbrett.*
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position

internal class Ereignislandschaft(
    val boden: List<Pair<Color,GelaendeMeshDaten>>,
    val bewuchs: List<Landschaftsdetail>,
)

/** Die Feldnummer eines Kugeldreiecks beschreibt weder seine Richtung noch
 * seine Form. Boden, Berge und Bewuchs verwenden die projizierten Netzecken. */
internal fun Spielkarte.kugelgelaende(
    raster: Ereignisraster, bauten: List<Bau>, linien: List<Markierung>,
    markiert: Map<KartenFeld,Color> = emptyMap(), ritter: List<KartenEcke> = emptyList(),
    mitWasser: Boolean = true,
): Ereignislandschaft? {
    if (!hexagon.kugel) return null
    val land=raster.felder.mapNotNull { feld ->
        val typ=landNachPosition[feld] ?: return@mapNotNull null
        if (istTeichfeld(feld)) return@mapNotNull null
        DreieckAuflage(feld.zu3DPosition(),GelaendeDarstellung.getValue(typ)).mitBodenton()
    }
    val farben=land.associate { it.position.zuKartenFeld() to it.typ.farbe }
    val belegt=bauten.mapNotNullTo(hashSetOf()) { it.feld }
    val ecken=bauten.mapNotNullTo(hashSetOf()) { it.ecke } + ritter
    val frei=buildList {
        for (f in belegt) add(Bauflaeche(raster.punkt(f),.68f))
        for (e in ecken) add(Bauflaeche(raster.punkt(e),.86f))
        for (l in linien) add(Bauflaeche(l.von,l.breite/2,l.bis))
    }
    val unbebaut=land.filterNot { it.position.zuKartenFeld() in belegt }
    val waldfelder=land.filter { it.typ.modellAsset==SpielbrettModellAsset.GELAENDE_WALD }
        .mapTo(hashSetOf()) { it.position.zuKartenFeld() }
    val bewuchs=raster.landschaftsdetails(land,waldfelder).filterNot { detail -> frei.any { it.belegt(detail) } }
    val kanten=raster.felder.flatMapTo(hashSetOf()) { it.kanten() }.filterTo(hashSetOf()) { k ->
        val a=raster.punkt(k.anfang)
        val b=raster.punkt(k.ende)
        linien.any { it.von==a && it.bis==b || it.von==b && it.bis==a }
    }
    val boden=buildList {
        val deck = if (mitWasser) raster.felder else farben.keys
        for ((farbe,felder) in deck.groupBy { markiert[it] ?: farben[it] ?: Kugelmeer.farbe }) {
            val mesh=GelaendeMeshErsteller(OBERFLAECHEN_ABSTAND,KUGEL_DECK,.08f,.025f)
            for (feld in felder) {
                val d=raster.dreieck(feld.zu3DPosition())
                // Die Projektion mit Norden oben kehrt den Umlaufsinn des Netzes um.
                mesh.fuegeDreieckHinzu(d.copy(ecken=d.ecken.asReversed()))
            }
            add(farbe to mesh.baue())
        }
        erstelleGebirgsMesh(raster,unbebaut,kanten,ecken)?.let { berge ->
            add(GelaendeDarstellung.getValue(GelaendeTyp.GEBIRGE).farbe to berge.fels)
            berge.schiefer?.let { add(Schieferfarbe to it) }
            berge.schnee?.let { add(Schneefarbe to it) }
        }
    }
    return Ereignislandschaft(boden,bewuchs)
}

@Composable
internal fun SceneScope.Ereignisboden(boden: List<Pair<Color,GelaendeMeshDaten>>) {
    if (boden.isEmpty()) return
    val materialien=remember(materialLoader) { SpielbrettMaterialien(materialLoader) }
    val puffer=remember(boden) { boden.map { (farbe,mesh) -> farbe to LandschaftsPuffer(mesh) } }
    Node(position=Position(y=-KUGEL_DECK)) {
        for ((farbe,daten) in puffer) key(daten) { LandschaftsNode(daten,materialien.landschaft(farbe)) }
    }
}
