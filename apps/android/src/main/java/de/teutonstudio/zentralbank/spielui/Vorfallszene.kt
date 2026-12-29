package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorfallart.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.ModellSzene
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.spielbrett.*
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset as Modell
import io.github.sceneview.SceneScope
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import kotlin.math.*

internal data class Ereignisort(
    val felder: Map<KartenFeld,BrettPunkt>, val gelaende: List<Szenenmodell>, val gebaeude: List<Szenenmodell>,
    val ziele: List<BrettPunkt>, val rand: List<BrettPunkt>, val kueste: BrettPunkt?,
    val linien: List<Markierung>, val uebergaenge: List<Uebergang>, val wald: List<Landschaftsdetail>,
    val landschaft: List<Pair<Color,GelaendeMeshDaten>>,
    val flutmeer: Flutmeer?,
)

/** Erst den Bewuchs am ursprünglichen Brettplatz berechnen, dann ins Ereignisraster verschieben. */
private fun Spielkarte.ereigniswald(
    felder: Map<KartenFeld,BrettPunkt>, bauten: List<Szenenmodell>,
): List<Landschaftsdetail> {
    val wald=felder.keys.filter { landNachPosition[it]==GelaendeTyp.WALD && !istTeichfeld(it) }
    if (wald.isEmpty()) return emptyList()
    val umfeld=wald.flatMap { it.ecken() }.distinct().flatMap { angrenzendeFelder(it) }
        .filterTo(hashSetOf()) { landNachPosition[it]==GelaendeTyp.WALD }
    val geometrie=berechneSpielbrettGeometrie(hexagon)
    val auflagen=wald.map { DreieckAuflage(it.zu3DPosition(),GelaendeDarstellung.getValue(GelaendeTyp.WALD)) }
    val versatz=auflagen.associate { (position) ->
        position to (felder.getValue(position.zuKartenFeld())-geometrie.dreieck(position).mittelpunkt)
    }
    val frei=bauten.map { Bauflaeche(it.ort,hypot(it.asset.breite,it.asset.tiefe)*it.skala/2) }
    return geometrie.landschaftsdetails(auflagen,umfeld).mapNotNull { detail ->
        val pflanze=detail.copy(ort=detail.ort+versatz.getValue(detail.feld))
        pflanze.takeUnless { frei.any { flaeche -> flaeche.belegt(pflanze) } }
    }
}

@Composable
internal fun SceneScope.Ereigniswald(wald: List<Landschaftsdetail>) {
    if (wald.isEmpty()) return
    val materialien=remember(materialLoader) { SpielbrettMaterialien(materialLoader) }
    val puffer=remember(wald) { wald.vegetationsMeshes().mapValues { LandschaftsPuffer(it.value) } }
    Node(position=Position(y=-OBERFLAECHEN_ABSTAND-AUFLAGEN_HOEHE)) {
        for ((farbe,daten) in puffer) key(farbe) { LandschaftsNode(daten,materialien.landschaft(farbe)) }
    }
}

internal fun SpielZustand.ereignisort(
    ziele: List<Bau>, umgebung: List<Bau>?=null, anschluss: Goldanschluss?=null,
    flut: Boolean=false,
): Ereignisort {
    val welt=requireNotNull(karte)
    val standort=anschluss?.standort
    val ritter=anschluss?.ritter.orEmpty()
    val gruppen=buildList {
        if (standort!=null) add(KartenHexagon(requireNotNull(standort.ecke),standort.radius).felder().toSet())
        for (e in ritter) add(angrenzendeFelder(e).filter(welt::enthaeltFeld))
        for (ziel in ziele) add(welt.ereignisfelder(listOf(ziel)))
        if (anschluss!=null) {
            var start=0
            for ((i,e) in anschluss.pfad.withIndex()) {
                if (e in ritter || i==anschluss.pfad.lastIndex) {
                    // Kurze Wege auf dem echten Boden lassen, längere pro Etappe kürzen.
                    if (i-start<=6) add(welt.wegfelder(anschluss.pfad.subList(start,i+1)))
                    start=i
                }
            }
        }
    }
    val mitte=if (standort!=null || welt.hexagon.kugel) null else ziele.map {
        requireNotNull(it.kartenziel()).brettPunkt(KartenEcke(0,0))
    }.reduce(BrettPunkt::plus)*(1f/ziele.size)
    // Auch bei ausgelassenen Kanten müssen Steg, Ritter und Grube wie in der
    // Reichsübersicht vor dem Kürzen gemeinsam projiziert werden.
    val raster=Ereignisraster(gruppen,zentrum=mitte,kompakt=anschluss!=null,
        fahrwege=listOfNotNull(anschluss?.pfad))
    fun Bau.position()=feld?.let(raster::punkt) ?: raster.punkt(requireNotNull(ecke))
    val felder=raster.felder.associateWith(raster::punkt)
    val kueste=ziele.first().feld?.kanten()?.firstOrNull(welt::istKuestenkante)?.let {
        (raster.punkt(it.anfang)+raster.punkt(it.ende))*.5f
    }
    // Bei Goldanschlüssen umfasst das Raster auch die vollständigen Ertragsringe.
    // Historische Vorfälle behalten dagegen ihr gespeichertes Kartenbild.
    val nachbarn=(umgebung ?: kapitel?.bauten.orEmpty()).filter(raster::enthaelt)
    val bauten=(ziele+listOfNotNull(standort)+nachbarn).distinctBy { it.id }
    val linien=mutableListOf<Markierung>()
    if (standort!=null) {
        val farbe=kapitelfarbe(standort.besitzer)
        linien.ringe(raster,requireNotNull(standort.ecke),standort.radius,farbe)
        for (e in ritter) linien.ringe(raster,e,1,farbe)
    }
    val uebergaenge=raster.kurzweg(anschluss?.pfad.orEmpty()) { a,b ->
        linien.wegkante(raster.punkt(a),raster.punkt(b))
    }
    val belegt=bauten.mapNotNull { it.feld }.toSet()
    val gebaeude=bauten.map { bau ->
        val ziel=bau in ziele || bau==standort
        val modell=bau.modell()
        val breite=when {
            ziel -> if (bau.ecke!=null) 1.55f else 1.17f
            bau.zerstoert && !bau.abgebrannt -> .48f
            else -> .86f
        }
        Szenenmodell(modell,bau.position(),.01f,0f,modell.massstabFuerGrundflaeche(breite),
            if (!ziel && bau.zerstoert) Color.DarkGray else kapitelfarbe(bau.besitzer))
    }
    val figuren=ritter.map { e ->
        Szenenmodell(Modell.RITTER,raster.punkt(e),.02f,-30f,.85f,kapitelfarbe(requireNotNull(standort).besitzer))
    }
    val meer=if (flut && kueste!=null) welt.flutmeer(raster,kueste,ziele.first().position()) else null
    val gelaende=if (welt.hexagon.kugel) emptyList() else buildList {
        raster.phantomreihe(this,linien)
        for ((feld,punkt) in felder) {
            val typ=welt.landNachPosition[feld]
            val boden=when {
                typ==null || welt.istTeichfeld(feld) -> if (meer==null) Modell.GELAENDE_WASSER else continue
                typ==GelaendeTyp.WALD -> Modell.SPIEL_GELAENDE_EBENE
                feld in belegt -> Modell.GELAENDE_EBENE
                else -> Modell.fuerGelaende(typ)
            }
            // Der abgeschrägte Waldboden trägt die prozeduralen Bäume des Spielbretts.
            val farbe=when {
                boden==Modell.SPIEL_GELAENDE_EBENE -> DreieckAuflage(feld.zu3DPosition(),
                    GelaendeDarstellung.getValue(GelaendeTyp.WALD)).mitBodenton().typ.farbe
                feld !in belegt -> null
                typ==GelaendeTyp.GEBIRGE -> Color(0xFF85817B)
                typ==GelaendeTyp.WUESTE -> Color(0xFFDBB570)
                typ==GelaendeTyp.EIS -> Color(0xFFCEF1FA)
                typ==GelaendeTyp.SUMPF -> Color(0xFF617D48)
                else -> null
            }
            add(Szenenmodell(boden,punkt,-.08f*gelaendeModellSkalierung,
                gelaendeModellDrehung(feld.zu3DPosition().ausrichtung),gelaendeModellSkalierung,boden=farbe))
        }
    }
    val landschaft=welt.kugelgelaende(raster,bauten,linien,ritter=ritter,mitWasser=meer==null)
    return Ereignisort(felder,gelaende,gebaeude+figuren,ziele.map { it.position() },raster.rand,kueste,linien,uebergaenge,
        landschaft?.bewuchs ?: welt.ereigniswald(felder,gebaeude+figuren),landschaft?.boden.orEmpty(),meer)
}

internal fun Modell.forstszene() = if (this == Modell.FOERSTER) "forstunfall" else "forstunfall_"+datei.removeSuffix(".glb")

/** Flut und Trümmer laufen im lokalen System nach +X, auf der Karte landeinwärts. */
internal fun Ereignisort.wellenwinkel(): Float {
    val d=ziele.first()-(kueste ?: return 0f)
    return -atan2(d.z,d.x)*180f/PI.toFloat()
}

internal fun Ereignisort.sturzmodell(teil: Szenenmodell, art: Vorfallart?, ziel: Bau): String? {
    // Baugleiche Nachbarn bleiben stehen.
    if (teil.ort!=ziele.first() || teil.asset!=ziel.modell()) return null
    return when (art) {
        FORSTUNFALL -> teil.asset.forstszene()
        ERDBEBEN, FLUTWELLE, ASTEROIDENEINSCHLAG -> art.name.lowercase()+"_"+teil.asset.datei.removeSuffix(".glb")
        else -> null
    }
}

internal fun Ereignisort.vorfallmodelle(art: Vorfallart?, betriebe: List<Bau>): List<String?> =
    gebaeude.mapIndexed { i, teil ->
        // Zielbauten stehen vor den unveränderten Nachbarn. Gleichartige Nachbarn bleiben intakt.
        val bau = betriebe.getOrNull(i) ?: return@mapIndexed null
        val datei = teil.asset.datei.removeSuffix(".glb")
        when (art) {
            WALDBRAND, SABOTAGE -> if (bau.feld!=null) "brand_$datei" else null
            MINENUNGLUECK, WERKSUNFALL -> "${art.name.lowercase()}_$datei"
            else -> sturzmodell(teil,art,betriebe.first())
        }
    }

internal fun brandverzug(index: Int) = if (index==0) 0f else 1.1f+.24f*(index-1)

/** Die Waldgruppe ersetzt Bewuchs am betroffenen Ort. Der Funkenflug endet an der ersten Flamme. */
internal fun Ereignisort.brandherd(feld: KartenFeld): BrettPunkt {
    val p = ziele.first()
    val bevorzugt = p + BrettPunkt(-.76f,-.05f)
    val nachbarn = gebaeude.drop(1)
    fun frei(q: BrettPunkt) = nachbarn.none { hypot(it.ort.x-q.x,it.ort.z-q.z)<.76f }
    val baum = wald.asSequence().filter { it.feld.zuKartenFeld()==feld && (it.motiv==Motiv.TANNE || it.motiv==Motiv.LAUBBAUM) }
        .map { it.ort }.filter { q -> hypot(q.x-p.x,q.z-p.z) in .72f..1.07f && frei(q) }
        .minByOrNull { hypot(it.x-bevorzugt.x,it.z-bevorzugt.z) }
    if (baum!=null) return baum
    return (0..11).map { i ->
        val winkel=i*PI.toFloat()/6f
        p+BrettPunkt(.76f*cos(winkel),.76f*sin(winkel))
    }.filter(::frei).minByOrNull { hypot(it.x-bevorzugt.x,it.z-bevorzugt.z) } ?: bevorzugt
}

@Composable
private fun SceneScope.Funkenflug(von: BrettPunkt, nach: BrettPunkt, uhr: Ereignisuhr, versatz: Float) {
    val d=nach-von
    Node(position=Position(von.x,0f,von.z),rotation=Rotation(y=-atan2(d.z,d.x)*180f/PI.toFloat())) {
        Krisenmodell("funkenflug",scale=Scale(hypot(d.x,d.z),1f,1f),uhr=uhr,verzoegerung=versatz)
    }
}

internal fun bodenversatz(sekunden: Float): Position {
    // Bei 30 Bildern/s geben ab Bild 32 die Auflager nach (gebaeudesturz.py).
    val bild=sekunden*30f
    val staerke=maxOf(minOf((bild-4f)/20f,1f,(42f-bild)/10f),
        .35f*minOf((bild-76f)/5f,1f,(91f-bild)/10f))
    if (staerke<=0f) return Position(0f)
    return Position(
        x=staerke*(.072f*sin(1.47f*bild)+.024f*sin(2.16f*bild)),
        z=staerke*.055f*sin(1.13f*bild),
    )
}

/** Meldungen ohne Schaden betreffen einen Standort mit Warteschlange oder eine Goldgrube. */
@Composable
internal fun Vorfallszene(z: SpielZustand, art: Vorfallart?, betriebe: List<Bau>, umgebung: List<Bau>?=null,
                         anschluss: Goldanschluss?=null) {
    val welt=z.karte ?: return
    val ort=remember(z,art,betriebe,umgebung,anschluss) {
        val bilder=umgebung ?: z.kapitel?.reiche?.get(betriebe.first().besitzer)?.vorfaelle?.lastOrNull {
            it.art==art && it.betriebe.map(Bau::id)==betriebe.map(Bau::id)
        }?.umgebung
        // Im Rückblick beginnt der Brand vor der Zerstörung, benachbarte Ruinen bleiben liegen.
        val vorher=if (art==WALDBRAND || art==SABOTAGE) betriebe.map {
            if (it.abgebrannt) it.copy(zerstoert=false,abgebrannt=false) else it
        } else betriebe
        z.ereignisort(vorher,bilder,anschluss,flut=art==FLUTWELLE)
    }
    if (ort.rand.isEmpty()) return
    val sturz=remember(ort,art,betriebe) { ort.vorfallmodelle(art,betriebe) }
    val herd=remember(ort,art) {
        if (art==WALDBRAND) betriebe.first().feld?.let { ort.brandherd(it) } else null
    }
    val bewuchs=remember(ort,herd,art) {
        when {
            art==ASTEROIDENEINSCHLAG -> ort.wald.filterNot(Bauflaeche(ort.ziele.first(),.93f)::belegt)
            herd!=null -> ort.wald.filterNot { hypot(it.ort.x-herd.x,it.ort.z-herd.z)<.43f }
            else -> ort.wald
        }
    }
    val uhr=remember(ort,art) {
        // Vier Sekunden Bewegung, danach das Ergebnis zwei Sekunden stehen lassen.
        // Der fünfsekündige Forstunfall hat bereits eine Ruhephase.
        Ereignisuhr(when (art) {
            FORSTUNFALL -> 5f
            WALDBRAND, SABOTAGE -> 6f+brandverzug(ort.ziele.lastIndex)
            else -> 6f
        })
    }
    val assets=remember(ort,sturz) {
        val boden=ort.gelaende.mapTo(mutableSetOf()) { it.asset }
        ort.gebaeude.filterIndexed { i,_ -> sturz[i]==null }.mapTo(boden) { it.asset }
    }
    val wellenwinkel=if (art==FLUTWELLE) ort.wellenwinkel() else 0f
    val gold=art==null && betriebe.first().typ==BauteilTyp.GOLDMINE
    val tag=when (art) {
        null -> if (gold) "goldgrubenszene" else "markt-warteschlangen"
        FORSTUNFALL -> "forstszene"
        else -> art.name.lowercase()+"szene"
    }
    val feld=betriebe.first().feld
    if (feld!=null) {
        val landschaft=welt.landNachPosition[feld]?.let { when (it) {
            GelaendeTyp.WALD -> "Wald"
            GelaendeTyp.GEBIRGE -> "Gebirge"
            GelaendeTyp.WUESTE -> "Wüste"
            GelaendeTyp.SUMPF -> "Sumpf"
            GelaendeTyp.EIS -> "Eis"
            GelaendeTyp.EBENE -> "Ebene"
        } }
        val lage=listOfNotNull(landschaft,if (ort.kueste!=null) "Küste" else null).joinToString(" · ")
        Text("Feld ${feld.zeile}, ${feld.spalte} · ${feld.haelfte.name.lowercase()}"+if (lage.isBlank()) "" else " · $lage",
            style=MaterialTheme.typography.labelLarge)
    }
    val beschreibung="${art?.titel ?: if (gold) "Goldabbau" else "Warteschlangen"} · ${welt.name} · "+betriebe.joinToString { it.titel() }
    if (anschluss!=null) {
        val n=anschluss.pfad.lastIndex
        val weg=when (n) {
            -1 -> "Kein befahrbarer Kantenweg"
            0 -> "Direkt am Standort"
            1 -> "Gelber Weg · 1 Kante"
            else -> "Gelber Weg · $n Kanten"
        }
        val ueber=if (anschluss.ritter.isEmpty()) "" else " · über ${anschluss.ritter.size} Ritter"
        val kurz=if (ort.uebergaenge.isEmpty()) "" else " (verkürzt)"
        Spieltext("Ertragsringe · ${anschluss.standort.titel()}$ueber · $weg$kurz",style=MaterialTheme.typography.labelLarge)
    }
    // Schräg zum First bleiben beim Aufprall Stamm, Krone und Stumpf sichtbar.
    val azimut=when (art) {
        FORSTUNFALL -> -106f
        FLUTWELLE -> wellenwinkel+20f // Vom Land aus bleiben Vorderkante und Aufprall sichtbar.
        else -> -18f
    }
    val neigung=when {
        anschluss!=null -> 52f
        art==ASTEROIDENEINSCHLAG -> 48f
        art==FORSTUNFALL -> 42f
        art==FLUTWELLE -> 30f
        else -> 36f
    }
    val startzoom=when {
        art==null || art==FORSTUNFALL -> 1f
        art==ASTEROIDENEINSCHLAG -> 2.3f
        betriebe.size>2 -> 1.35f
        betriebe.size==2 || art==FLUTWELLE -> 1.65f
        else -> 1.9f
    }
    Krisenszene(tag,beschreibung,azimut,neigung,startzoom) { winkel,hoehe,zoom,blick ->
        val breite=ort.rand.maxOf { abs(it.x*cos(winkel)-it.z*sin(winkel)) }
        val tiefe=ort.rand.maxOf { abs(it.x*sin(winkel)+it.z*cos(winkel)) }
        val faktor=.94f*minOf((maxWidth/maxHeight)/breite,1f/(tiefe*sin(hoehe)+.65f*cos(hoehe)))*zoom
        ModellSzene(assets,maxWidth,maxHeight,Modifier.matchParentSize(),blickVon=blick,
            darstellung={ modelle ->
                key(uhr) {
                    Node(position=Position(y=-.38f*faktor),scale=Scale(faktor)) {
                        Node {
                            for ((i,teil) in ort.gelaende.withIndex()) key(i,teil.asset) {
                                SpielbrettModellNode(modelle,teil.asset,Position(teil.ort.x,teil.hoehe,teil.ort.z),
                                    Rotation(y=teil.winkel),Scale(teil.skala),teil.farbe,teil.boden)
                            }
                            Ereignisboden(ort.landschaft)
                            if (ort.flutmeer!=null) {
                                val kante=ort.flutmeer.ursprung
                                Node(position=Position(kante.x,0f,kante.z),rotation=Rotation(y=wellenwinkel),
                                    scale=Scale(ort.flutmeer.laengsmass,1f,1f)) {
                                    Flutwasser(ort.flutmeer,uhr)
                                    Krisenmodell("brecher",uhr=uhr)
                                }
                            }
                            Ereigniswald(bewuchs)
                            if (art==ERDBEBEN) {
                                val p=ort.ziele.first()
                                Krisenmodell("erdbeben",Position(p.x,.002f,p.z),Scale(.39f),uhr=uhr) { sekunden ->
                                    parentNode.position=bodenversatz(sekunden)
                                }
                            }
                        }
                        for ((i,teil) in ort.gebaeude.withIndex()) key(i,teil.asset) {
                            val datei=sturz[i]
                            // Die liegende Fichte berührt im Modell direkt die Geländeoberfläche.
                            val bodenhoehe=if (art==FORSTUNFALL && datei!=null) 0f else teil.hoehe
                            val pos=Position(teil.ort.x,bodenhoehe,teil.ort.z)
                            if (datei!=null) Node(position=pos,rotation=Rotation(y=wellenwinkel)) {
                                // Beim Einschlag sind alle Gebäude schon beim Export auf dieselbe Kratergröße skaliert.
                                val skala=if (art==ASTEROIDENEINSCHLAG) 1f else teil.skala
                                if (art==ASTEROIDENEINSCHLAG) Krisenmodell("krater",uhr=uhr)
                                Krisenmodell(datei,scale=Scale(skala),spielerfarbe=teil.farbe,uhr=uhr,
                                    verzoegerung=if (art==WALDBRAND || art==SABOTAGE) brandverzug(i) else 0f)
                            }
                            else SpielbrettModellNode(modelle,teil.asset,pos,
                                Rotation(y=teil.winkel),Scale(teil.skala),teil.farbe,teil.boden)
                        }
                        Markierungen(ort.linien)
                        for ((i,p) in ort.ziele.withIndex()) key(i,art) {
                            val pos=Position(p.x,.02f,p.z)
                            when (art) {
                                null -> if (!gold) Krisenmodell("wartende",Position(p.x,.02f,p.z+.49f),Scale(.47f))
                                FORSTUNFALL, ERDBEBEN, FLUTWELLE, ASTEROIDENEINSCHLAG, WERKSUNFALL, MINENUNGLUECK -> Unit
                                WALDBRAND, SABOTAGE -> {
                                    val verzug=brandverzug(i)
                                    val wand=p+BrettPunkt(-.20f,.30f)
                                    if (i==0 && herd!=null) {
                                        Krisenmodell("waldbrand",Position(herd.x,.002f,herd.z),uhr=uhr)
                                        Funkenflug(herd,wand,uhr,.72f)
                                    }
                                    if (i==0 && art==SABOTAGE) Krisenmodell("sabotage",pos,uhr=uhr)
                                    if (i>0) Funkenflug(ort.ziele.first(),wand,uhr,.72f+verzug)
                                    Krisenmodell("feuer",pos,uhr=uhr,verzoegerung=verzug)
                                }
                            }
                        }
                    }
                }
            },vordergrund={ _,bereit ->
                if (!bereit) CircularProgressIndicator(Modifier.align(Alignment.Center))
            })
        for (u in ort.uebergaenge) Kantenring(u,winkel,hoehe,faktor,.38f)
    }
}
