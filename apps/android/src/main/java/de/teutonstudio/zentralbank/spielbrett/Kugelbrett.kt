package de.teutonstudio.zentralbank.spielbrett

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.planung.Laufgrenze
import de.teutonstudio.zentralbank.spielui.spielebeneSichtbar
import io.github.sceneview.*
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun Kugelpunkt.position() = Position(x.toFloat(),y.toFloat(),z.toFloat())

@Composable
internal fun Kugelvorschau(modell: Spielbrett3DModell, blick: BetrachtungsTransformation, modifier: Modifier) {
    val netz = modell.hexagon.kugelnetz
    val boden = remember(modell) { lazy { Kugelboden(netz, modell.auflagen) } }
    Kugelbild(netz, blick, modifier, boden) { boden.value.typ(it).farbe }
}

@Composable
internal fun Kugelminiatur(karte: KartenVorlage, modifier: Modifier) {
    // In der Liste genügen Landfarben und Wasser, auch für die größte Erde.
    Kugelbild(karte.hexagon.kugelnetz, BetrachtungsTransformation(fokusZ = 15f), modifier, karte) {
        DraufsichtGelaendeFarben[karte.landNachPosition[it]] ?: Kugelmeer.farbe
    }
}

@Composable
private fun Kugelbild(
    netz: Kugelnetz, blick: BetrachtungsTransformation, modifier: Modifier,
    quelle: Any, feldfarbe: (KartenFeld) -> Color,
) {
    var groesse by remember { mutableStateOf(IntSize.Zero) }
    val format = groesse
    // Große Kugeln einmal abseits des UI-Threads zeichnen. Beim Scrollen oder
    // Überblenden der Kartenauswahl genügt danach ein einzelnes Bild.
    val vorschau by produceState<ImageBitmap?>(null, quelle, blick, format) {
        // Beim Drehen bleibt die vorige Ansicht sichtbar, bis das neue Bild fertig ist.
        if (format.width == 0 || format.height == 0) return@produceState
        value = withContext(Dispatchers.Default) {
            val bild = ImageBitmap(format.width, format.height)
            val canvas = androidx.compose.ui.graphics.Canvas(bild)
            val farbe = Paint().apply { isAntiAlias = false }
            val kamera = Kugelkamera(blick, format, netz)
            val pfad = Path()
            val licht = (kamera.normal + kamera.auf*.45).normiert()
            // Jede geteilte Ecke nur einmal projizieren, keine zweite Kopie des Netzes halten.
            val pixel = Array(netz.eckenzahl) { i ->
                kamera.projektion(netz.punkt(i))
            }
            for ((i,feld) in netz.felder.withIndex()) {
                if (i % 1024 == 0) ensureActive()
                val (ea,eb,ec) = feld.ecken()
                val a = pixel[ea.x] ?: continue
                val b = pixel[eb.x] ?: continue
                val c = pixel[ec.x] ?: continue
                if ((b.x-a.x)*(c.y-a.y) >= (b.y-a.y)*(c.x-a.x)) continue
                pfad.reset()
                pfad.moveTo(a.x,a.y)
                pfad.lineTo(b.x,b.y)
                pfad.lineTo(c.x,c.y)
                pfad.close()
                val mitte = (Kugelnetz.punkt(ea) + Kugelnetz.punkt(eb) + Kugelnetz.punkt(ec)).normiert()
                val ton = lerp(Color(0xFF04182B),feldfarbe(feld),(.48+.52*(mitte mal licht)).toFloat())
                farbe.color = ton
                canvas.drawPath(pfad, farbe)
            }
            bild
        }
    }
    Canvas(modifier.sternenhimmel().onSizeChanged { groesse = it }) {
        vorschau?.let { drawImage(it) }
    }
}

private fun DreieckTreffer.ort(): KartenOrt = when {
    abstandZurNaechstenEcke <= .37f -> KartenOrt.Ecke(position.zuKartenFeld().ecken()[naechsteEcke])
    abstandZurNaechstenKante <= .19f -> KartenOrt.Kante(position.zuKartenFeld().kanten()[naechsteKante])
    else -> KartenOrt.Feld(position.zuKartenFeld())
}

private fun SpielbrettSzene.tippen(t: DreieckTreffer, objekte: List<Kugelobjekt>) {
    val f = t.position.zuKartenFeld()
    val e = f.ecken()[t.naechsteEcke]
    if (strecke != null) {
        strecke.ziel(e)
        return
    }
    val ziel = t.ort()
    if (beiBauwerkBeruehrt != null) {
        val orte = listOfNotNull(
            KartenOrt.Ecke(e).takeIf { t.abstandZurNaechstenEcke < .52f },
            KartenOrt.Kante(f.kanten()[t.naechsteKante]).takeIf { t.abstandZurNaechstenKante < .32f },
            KartenOrt.Feld(f),
        )
        // Die Truppe vor einem Gebäude steht auf der Kante. In deren Mitte
        // darf die großzügige Trefferfläche des Gebäudes sie nicht verdecken.
        val truppentreffer = ziel is KartenOrt.Kante && objekte.any { it.ort==ziel && it.typ.truppenanzahl>0 }
        for (ort in if (truppentreffer) orte.sortedBy { it != ziel } else orte) {
            if (objekte.any { it.ort == ort && !it.vorkommen } && beiBauwerkBeruehrt.invoke(ort)) return
        }
    }
    if (beiPlanungsOrt != null) beiPlanungsOrt.invoke(ziel) else onDreieckBeruehrt?.invoke(t)
}

/** Auch ein kurzer App-Wechsel kann das letzte Bild der TextureView stehen lassen.
 * Beim ersten Start gibt es noch keine alte Fläche. Erst nach einer Pause erneuern. */
@Composable
private fun kugelszeneGeneration(): Int {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var generation by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        var pausiert = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> pausiert = true
                Lifecycle.Event.ON_RESUME -> if (pausiert) {
                    pausiert = false
                    generation++
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return generation
}

@Composable
internal fun SpielbrettSzene.Kugelbrett() {
    val engine = rememberSpielbrettEngine(!einfacheGrafik)
    val context = LocalContext.current
    val generation = kugelszeneGeneration()
    val materialLoader = rememberMaterialLoader(engine)
    val material = remember(materialLoader) { SpielbrettMaterialien(materialLoader) }
    val loader = remember(engine,context) { engine.createModelLoader(context) }
    val modelle = remember(loader,materialLoader) { SpielbrettModelle(loader,materialLoader) }
    DisposableEffect(engine,loader,modelle) {
        onDispose {
            modelle.vorAssetFreigabeAufraeumen()
            engine.safeDestroyModelLoader(loader)
        }
    }
    val umgebungLoader = rememberEnvironmentLoader(engine)
    val umgebung = rememberEnvironment(umgebungLoader, isOpaque = false)
    val licht = rememberMainLightNode(engine) { intensity = 14000f; isShadowCaster = false }
    val fuellung = rememberFillLightNode(engine) { intensity = 4500f; isShadowCaster = false }
    var groesse by remember { mutableStateOf(IntSize(1,1)) }
    val netz = modell.hexagon.kugelnetz
    val transformation = betrachtungsStatus.transformation
    val blick = remember(transformation,groesse,netz) { Kugelkamera(transformation,groesse,netz) }
    val steuerung = rememberKartenSteuerung()
    val drehung = steuerung.drehung
    val ebenen = steuerung.ebenen.takeIf { zeigeAnsichtsmodi }
    val vorkommen = bauEbene != null || ebenen?.zeigtVorkommen != false
    val objekte = remember(modell.eckObjekte,modell.feldObjekte,modell.kantenObjekte,vorkommen) {
        modell.kugelObjekte().filter { vorkommen || !it.vorkommen }
    }
    val assets = remember(objekte, modell.kantenObjekte, modell.bahnfracht, spielDarstellung) {
        buildSet {
            objekte.mapNotNullTo(this) { it.typ.modellAsset }
            for (o in modell.kantenObjekte) {
                if (!o.hatKugelfahrt) continue
                if (o.typ.modellAsset == SpielbrettModellAsset.KUTSCHE) {
                    add(SpielbrettModellAsset.LASTKUTSCHE)
                    o.kutschenfracht.keys.mapTo(this) { SpielbrettModellAsset.fuerRohstoff(it) }
                } else o.typ.modellAsset?.let(::add)
            }
            if (spielDarstellung && modell.kantenObjekte.any { it.typ.form == SpielObjektForm.SCHIENE }) {
                addAll(zugmodelle)
                modell.bahnfracht.values.forEach { lager ->
                    lager.keys.mapTo(this) { SpielbrettModellAsset.fuerRohstoff(it) }
                }
            }
        }
    }
    LaunchedEffect(modelle,assets) { modelle.laden(context,assets) }
    if (!szeneAktiv) return
    val bewegteModelle = remember(assets) { assets.any { it.animiert } }
    val wasser = remember(materialLoader) { WasserAnimation(materialLoader, kugel = true).apply { beleuchten(0f) } }
    val bau = remember(modell.feldObjekte, modell.eckObjekte, modell.kantenObjekte) { KugelBau(modell) }
    val auflagen = modell.auflagen
    val landschaft by key(netz) {
        produceState<Kugellandschaft?>(null, auflagen) {
            value = withContext(Dispatchers.Default) {
                val boden = Kugelboden(netz, auflagen)
                val puffer = buildList {
                    kugelLandschaft(boden) { typ, mesh ->
                        ensureActive()
                        add(typ to LandschaftsPuffer(mesh))
                    }
                }
                Kugellandschaft(boden, puffer, boden.ausschnitte())
            }
        }
    }
    val ringe = if (zeigeErtragsringe || ebenen?.wirtschaftlich == true) modell.wirtschaftsringe else emptyList()
    val flaechen = remember(ringe) { kugelErtragsringe(ringe) }
    val position = blick.auge.position()
    val fokus = blick.fokus.position()
    val oben = blick.auf.position()
    val steuerkamera = SpielbrettKamera(position,fokus,oben,blick.maxZoom,null,kugel = blick)
    SideEffect {
        umgebung.indirectLight?.intensity = 7500f
        drehung.zoomGrenze = blick.maxZoom
        licht.lightDirection = ((blick.fokus-blick.auge).normiert() - blick.auf*.55).normiert().position()
        fuellung.lightDirection = ((blick.fokus-blick.auge).normiert() + blick.auf*.9).normiert().position()
        strecke?.projizieren { blick.randpixel(Kugelnetz.punkt(it),false) }
    }
    val aktuell by rememberUpdatedState(steuerkamera)
    val szene by rememberUpdatedState(this)
    val ziele by rememberUpdatedState(objekte)
    fun treffer(p: Offset): DreieckTreffer? {
        val k = requireNotNull(aktuell.kugel)
        val boden=landschaft?.boden ?: return null
        return boden.treffer(k.auge,k.strahl(p))
    }
    val verkehr = remember(netz) { Fahrverkehr() }
    val gesten = remember(betrachtungsStatus,drehung,generation,verkehr) {
        BetrachtungsGesten(betrachtungsStatus,drehung) { x,y ->
            if (szene.strecke == null && verkehr.tippen() != null) return@BetrachtungsGesten
            treffer(Offset(x,y))?.let { szene.tippen(it,ziele) }
        }
    }
    val stift by rememberUpdatedState(if (eingabeAktiv && beiStifttaste != null)
        rememberStifttaste { p -> treffer(p)?.let { szene.beiStifttaste?.invoke(it.ort()) } } else null)
    val dichte = LocalDensity.current.density
    val markiert = if (eingabeAktiv && bauEbene?.marsch==null)
        setOfNotNull(bauEbene?.bau?.ort,bauEbene?.bau?.von) else emptySet()
    val entwurf = strecke?.ecken.orEmpty()
    val wege = remember(landschaft, modell.eckObjekte, modell.kantenObjekte, modell.weitereFrachtpfade) {
        landschaft?.let { Kugelwege(it.boden, modell) }
    }
    val fahrten = remember(wege) { wege?.fahrten(modell.kantenObjekte).orEmpty() }
    val bahnen = remember(wege, spielDarstellung) {
        if (spielDarstellung) wege?.bahnlinien(modell).orEmpty() else emptyList()
    }
    val boden = landschaft?.boden
    val lage = militaer
    val front = if (boden != null && lage != null && lage.kriege.isNotEmpty() &&
        (lage.hatKapitelkrieg || ebenen?.militaerisch == true)) key(boden, lage) {
        produceState<List<Kugellinie>>(emptyList(), modell) {
            value = withContext(Dispatchers.Default) { boden.kugelfront(modell, lage) }
        }.value
    } else emptyList()
    val linien = remember(wege, marschwege, entwurf, markiert, ebenen, front) {
        if (wege == null || boden == null) emptyList() else front + boden.kugellinien(modell,marschwege,entwurf,markiert,wege,ebenen)
    }
    val sichtbar = linien.filter { it.sichtbar(blick.auge) }
    val pfade = remember(sichtbar) { sichtbar.pfadnetz() }
    val fahrweg = if (eingabeAktiv && strecke == null) verkehr.markiert else null
    val fahrmarkierung = remember(fahrweg, blick.auge) { fahrweg?.markierung(blick.auge) }
    val griff = with(LocalDensity.current) { 22.dp.toPx() }
    Box(modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().sternenhimmel())
        // Kamera und Renderfläche gemeinsam neu binden. Blick, Landschaftspuffer und
        // geladene Modelle bleiben erhalten, ebenso die Auswahl in der Kartenleiste.
        key(generation) {
            val view = rememberView(engine)
            val renderer = rememberRenderer(engine)
            val bildtakt = remember(renderer) { SpielbrettBildtakt() }
            val kamera = rememberSpielbrettKameraKnoten(engine)
            SideEffect {
                bildtakt.wecken()
                kamera.far = blick.fern
                kamera.near = blick.nah
                kamera.position = position
                kamera.lookAt(targetWorldPosition = fokus, upDirection = oben, smooth = false)
            }
            SceneView(
                modifier = Modifier.matchParentSize().onSizeChanged { groesse = it }.semantics {
                    contentDescription = "Drehbarer Kugelglobus mit ${netz.anzahl} Dreiecken"
                },
                surfaceType = SurfaceType.TextureSurface,
                renderer = renderer,
                isRendering = spielebeneSichtbar() && vorschauAktiv?.value != false,
                isOpaque = false,
                // Nachgeladene Gebirge dürfen den Weltursprung nicht verschieben.
                autoCenterContent = false,
                engine = engine, view = view, materialLoader = materialLoader, modelLoader = loader,
                environmentLoader = umgebungLoader, environment = umgebung,
                cameraNode = kamera, mainLightNode = licht, fillLightNode = fuellung,
                cameraManipulator = null, onGestureListener = null,
                onFrame = {
                    if (!bildtakt.bild(renderer, it, bewegteModelle || verkehr.hatVerkehr)) return@SceneView
                    verkehr.bild(it)
                    wasser.aktualisieren(if (de.teutonstudio.zentralbank.BuildConfig.DEBUG)
                        Spielbrett3DInstrumentierung.festeWasserzeitNanos ?: it else it)
                },
                onTouchEvent = { event, _ ->
                    bildtakt.wecken()
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && szene.eingabeAktiv) {
                        val k = requireNotNull(aktuell.kugel)
                        verkehr.aufsetzen(KartenHoverStrahl(k.auge.vektor(), k.strahl(Offset(event.x,event.y)).vektor()))
                    }
                    if (!szene.eingabeAktiv) false
                    else if (szene.strecke?.beruehren(event,griff) { p ->
                        treffer(p)?.let { it.position.zuKartenFeld().ecken()[it.naechsteEcke] }
                    } == true || stift?.beruehren(event) == true) true
                    else gesten.verarbeite(event,aktuell)
                },
            ) {
                landschaft?.let { welt ->
                    for ((typ, puffer) in welt.puffer) key(puffer) {
                        LandschaftsNode(puffer, when (typ) {
                            Kugelmeer -> wasser.meer
                            Kugelbinnenmeer -> wasser.binnen
                            else -> material.auflage(typ)
                        })
                    }
                    Detailgebiete(welt, blick, bau, material, wasser)
                }
                for ((farbe,mesh) in flaechen) key(farbe) {
                    AbgeschraegtesGelaendeNode(mesh,material.unbeleuchtet(farbe),false)
                }
                landschaft?.let { Kugelmodelle(objekte,modelle,material,it.boden) }
                Kugelverkehr(fahrten, bahnen, verkehr, modelle, material, modell.bahnfracht)
                if (pfade.anzahl>0 || fahrmarkierung != null) {
                    val farbe = material.pfade
                    SideEffect { farbe.setParameter("dichte", dichte) }
                    PfadNode(pfade,farbe)
                    if (fahrmarkierung != null) PfadNode(fahrmarkierung,farbe)
                }
            }
            SpielbrettRendererOptionen(view,false,einfacheGrafik)
        }
        if (pfade.hatFront) Box(Modifier.matchParentSize().semantics {
            contentDescription = "Frontlinie zwischen den Einflussgebieten"
        })
        landschaft?.let { Kugelanzeigen(blick,objekte,it.boden,Modifier.matchParentSize()) }
        if (ebenen != null && eingabeAktiv && LocalKartenleiste.current == null) {
            EigeneKartenleiste(steuerung, Modifier.align(Alignment.BottomCenter).padding(kartenOverlayFreiraum(bauwerkInfoFreiraum)))
        }
    }
}

private class Kugellandschaft(
    val boden: Kugelboden,
    val puffer: List<Pair<DreieckTyp, LandschaftsPuffer>>,
    val gebiete: List<Kugelausschnitt>,
)

private class KugeldetailPuffer(val teile: List<Pair<Color, LandschaftsPuffer>>, val kueste: Kueste?,
                               val zusatz: List<Landschaftsdetail>)
private val kugelBerechnung = Dispatchers.Default.limitedParallelism(2)

/** Höchstens zwei Gebiete pro Bild wechseln. Während einer Geste zählt immer
 * die neueste Kamera, auch wenn noch Gebiete der letzten Ansicht ausstehen. */
@Composable
private fun SceneScope.Detailgebiete(
    welt: Kugellandschaft, blick: Kugelkamera, bau: KugelBau, material: SpielbrettMaterialien, wasser: WasserAnimation,
) {
    val aktuell by rememberUpdatedState(blick)
    val aktiv = remember(welt) { mutableStateMapOf<Kugelausschnitt,Int>() }
    LaunchedEffect(welt) {
        snapshotFlow { aktuell }.collect {
            do {
                val kamera = aktuell
                val wechsel = welt.gebiete.mapNotNull { gebiet ->
                    val alt = aktiv[gebiet] ?: 0
                    val neu = kamera.detailstufe(gebiet,alt)
                    if (neu==alt) null else gebiet to neu
                }.sortedByDescending { (gebiet,stufe) ->
                    if (stufe==0) -2.0 else gebiet.mitte mal kamera.normal
                }
                for ((gebiet,stufe) in wechsel.take(2)) {
                    if (stufe==0) aktiv.remove(gebiet) else aktiv[gebiet]=stufe
                }
                if (wechsel.size<=2) break
                withFrameNanos { }
            } while (true)
        }
    }
    for ((gebiet,stufe) in aktiv) key(gebiet) {
        Kugeldetails(gebiet, welt.boden, bau, stufe, material, wasser)
    }
}

@Composable
private fun SceneScope.Kugeldetails(
    gebiet: Kugelausschnitt, boden: Kugelboden, bau: KugelBau, stufe: Int,
    material: SpielbrettMaterialien, wasser: WasserAnimation,
) {
    val uebersicht = stufe == KUGEL_UEBERSICHT
    val details by produceState<KugeldetailPuffer?>(null, gebiet, boden, bau, uebersicht) {
        value = withContext(kugelBerechnung) {
            val puffer = mutableListOf<Pair<Color, LandschaftsPuffer>>()
            val zusatz = mutableListOf<Landschaftsdetail>()
            val kueste = gebiet.details(boden, bau, nah = false, zusatz = zusatz, uebersicht = uebersicht) { farbe, mesh ->
                ensureActive()
                puffer.add(farbe to LandschaftsPuffer(mesh))
            }
            // Sand und Klippen sind bereits gepackt. Nur den Schaumstreifen behalten.
            KugeldetailPuffer(puffer, kueste?.let { Kueste(null, null, it.brandung, it.indizes) }, zusatz)
        }
    }
    details?.let {
        for ((farbe, puffer) in it.teile) key(puffer) { LandschaftsNode(puffer, material.landschaft(farbe)) }
        it.kueste?.let { rand -> Brandung(rand, wasser.brandung, kugel = gebiet) }
        // Nur den zusätzlichen Bewuchs hochladen. Küste, Fels und die ersten
        // Bäume bleiben bei jedem Wechsel der Nahstufe in der Szene.
        if (stufe == 2 && it.zusatz.isNotEmpty()) key(it) {
            val zusatz = it.zusatz
            val nahpuffer by produceState(emptyList<Pair<Color,LandschaftsPuffer>>()) {
                value = withContext(kugelBerechnung) {
                    zusatz.vegetationsMeshes().map { (farbe,mesh) ->
                        ensureActive()
                        farbe to LandschaftsPuffer(gebiet.woelben(mesh))
                    }
                }
            }
            for ((farbe,puffer) in nahpuffer) key(puffer) {
                LandschaftsNode(puffer, material.landschaft(farbe))
            }
        }
    }
}

@Composable
private fun SceneScope.Kugelmodelle(
    objekte: List<Kugelobjekt>, modelle: SpielbrettModelle, material: SpielbrettMaterialien, boden: Kugelboden,
) {
    for (o in objekte) key(o.ort,o.typ.modellAsset,o.typ.name,o.typ.spieler) {
        val asset = o.typ.modellAsset
        val breite = o.breite
        val faktor = asset?.massstabFuerGrundflaeche(breite) ?: 1f
        val basis = remember(o.ort, boden) {
            val land = when (val ort = o.ort) {
                is KartenOrt.Feld -> ort.position in boden.land
                is KartenOrt.Ecke -> angrenzendeFelder(ort.position).any { it in boden.land }
                is KartenOrt.Kante -> angrenzendeFelder(ort.position).any { it in boden.land }
            }
            val hoehe = if (!land) KUGEL_WASSER else if (o.ort is KartenOrt.Feld) 0f else -GELAENDE_BEVEL_HOEHE
            (o.punkt * (boden.netz.radius + hoehe + .025)).position()
        }
        if (!SpielbrettModellNode(modelle,asset,basis,scale = Scale(faktor),farbe = o.typ.farbe,kugelNormal = o.punkt)) {
            SphereNode(radius = breite*.28f,stacks = 6,slices = 8,materialInstance = material.objekt(o.typ),position = basis)
        }
    }
}

@Composable
private fun SpielbrettSzene.Kugelanzeigen(blick: Kugelkamera, objekte: List<Kugelobjekt>, boden: Kugelboden, flaeche: Modifier) {
    if (!eingabeAktiv) return
    val bau = bauEbene
    if (bau != null) {
        val orte = buildSet {
            bau.bau.ort?.let(::add)
            bau.bau.von?.let(::add)
            bau.marsch?.let { m ->
                add(KartenOrt.Ecke(m.start))
                m.ziele.forEach { add(KartenOrt.Ecke(it)) }
            }
        }
        val punkte = orte.mapNotNull { ort ->
            val e = ort.kugelEcken()
            val wasser = when (ort) {
                is KartenOrt.Feld -> ort.position !in boden.land
                is KartenOrt.Kante -> angrenzendeFelder(ort.position).none { it in boden.land }
                is KartenOrt.Ecke -> angrenzendeFelder(ort.position).none { it in boden.land }
            }
            val p = e.mapNotNull { blick.randpixel(it,wasser) }
            if (p.size == e.size) ort to p else null
        }.toMap()
        bau.Zeichnen(rememberUpdatedState(punkte),flaeche,kantenInSzene=true)
    }
    val grenzen = LocalVerarbeitung.current.orEmpty().associateBy<Laufgrenze,KartenOrt> { KartenOrt.Feld(it.feld) }
    val namen = remember(objekte,spielernamen) {
        objekte.mapNotNull { o ->
            if (!o.typ.zeigtSpielername || o.ort !is KartenOrt.Ecke) return@mapNotNull null
            val name = spielernamen[o.typ.spieler.singleOrNull()] ?: return@mapNotNull null
            o.ort to (name to o.typ.farbe)
        }.toMap()
    }
    val truppen = remember(objekte,spielernamen) {
        objekte.mapNotNull { it.typ.truppenschild(it.ort, spielernamen) }
    }
    val orte = grenzen.keys + namen.keys + LocalEmpfehlungen.current + truppen.map { it.ort }
    val anker = orte.mapNotNull { ort ->
        blick.pixel(ort.kugelMitte())?.let { ort to GebaeudeAnker(it,12f) }
    }.toMap()
    if (orte.isNotEmpty()) GebaeudeAnzeigen(rememberUpdatedState(anker),bauwerkInfoFreiraum,grenzen,
        emptyMap(),namen,wirtschaftsAktionen,beiWirtschaftsAktion,{ false },{},flaeche,truppen=truppen)
}
