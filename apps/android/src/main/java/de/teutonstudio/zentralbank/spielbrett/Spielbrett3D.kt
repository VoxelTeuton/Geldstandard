package de.teutonstudio.zentralbank.spielbrett

import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.View
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.beobachtung.WirtschaftsBeobachtung
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenFeld
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.fachlogik.planung.GeplanteBewegung
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogDialog
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogZiel
import de.teutonstudio.zentralbank.spielui.spielebeneSichtbar
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.createEngine
import io.github.sceneview.createModelLoader
import io.github.sceneview.material.setColor
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.TextNode as SceneTextNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberFillLightNode
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberView
import io.github.sceneview.safeDestroyModelLoader
import io.github.sceneview.utils.worldToScreen
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Ein Tipp sieht zusammengehörige Daten, auch wenn die Ansicht bei laufender Geste wechselt. */
private data class BrettEingabe(
    val dreieck: ((DreieckTreffer) -> Unit)?,
    val planung: ((KartenOrt) -> Unit)?,
    val bauwerk: ((KartenOrt) -> Boolean)?,
    val spieler: String?,
    val ebenen: KartenEbenen?,
    val ohneBauauswahl: Boolean,
    val wirtschaft: WirtschaftsBeobachtung?,
)

private const val HIMMELSRICHTUNG_ABSTAND_ZUM_WASSER = 0.065f
internal const val OBERFLAECHEN_ABSTAND = 0.004f
internal const val BRETT_RAND = 0.35f
internal const val OBJEKT_BASIS_HOEHE = AUFLAGEN_HOEHE + 0.03f

internal val Sandfarbe = Color(0xFFF4D28D)
internal val Klippenfarbe = Color(0xFF646269)
internal val Schieferfarbe = Color(0xFF5C626A)
internal val Schneefarbe = Color(0xFFE6F4FA)
internal val WasserRasterHell = Color(0x1A90A4AE)
internal val WasserRasterDunkel = Color(0x0D90A4AE)
private val SonnenFarbe = Color(0xFFFFD27A)
private val MondFarbe = Color(0xFFDCE8F6)

/** Beim Wechsel zwischen Row und Column zieht die bestehende SceneView mit. */
@Composable
internal fun rememberBeweglichesBrett(
    inhalt: @Composable (Modifier) -> Unit,
): @Composable (Modifier) -> Unit {
    val aktuell by rememberUpdatedState(inhalt)
    return remember { movableContentOf { modifier: Modifier -> aktuell(modifier) } }
}

/**
 * Rendert [modell] als interaktives 3D-Spielbrett mit SceneView und Google Filament.
 *
 * Die Grundflaeche besteht aus gleichseitigen Dreiecken mit der geometrischen Hoehe 2.
 * Land wird mit abgeschraegten Kanten dargestellt; Spezialauflagen liegen auf einer getrennten
 * visuellen Ebene. Ein Finger verschiebt die Karte, zwei Finger drehen und zoomen sie.
 *
 * [betrachtungsStatus] enthaelt dieselbe Transformation, die auch die Gesten veraendern. Dadurch
 * kann die Ansicht von aussen beobachtet, ueber Schaltflaechen gesteuert oder gespeichert werden.
 * Beispiel:
 * ```kotlin
 * Spielbrett3D(
 *     modell = Spielbrett3DModell(
 *         hexagon = KartenHexagon(radius = 3),
 *         auflagen = listOf(
 *             DreieckAuflage(
 *                 DreieckPosition(0, 1, DreieckAusrichtung.UNTEN),
 *                 DreieckTyp("Gold", Color(0xFFFFC107)),
 *             ),
 *         ),
 *     ),
 *     betrachtungsStatus = rememberBetrachtungsTransformationsStatus(),
 * )
 * ```
 */
@Composable
fun Spielbrett3D(
    modell: Spielbrett3DModell,
    modifier: Modifier = Modifier,
    betrachtungsStatus: BetrachtungsTransformationsStatus =
        rememberBetrachtungsTransformationsStatus(),
    onDreieckBeruehrt: ((DreieckTreffer) -> Unit)? = null,
    spielernamen: Map<String, String> = emptyMap(),
    letzterZug: Boolean = false,
    statischeVorschau: Boolean = false,
    himmel: HimmelsDarstellung = HimmelsDarstellung.fuerUhrzeit(12f),
    eingabeAktiv: Boolean = true,
    bauwerkInfoFreiraum: PaddingValues = PaddingValues(),
    aufwertbareEcken: Set<KartenEcke> = emptySet(),
    aenderbareSeewege: Set<String> = emptySet(),
    beweglicheTruppen: Set<String> = emptySet(),
    beiEckgebaeudeAufwerten: ((KartenEcke) -> Unit)? = null,
    beiSeewegRouteAendern: ((String) -> Unit)? = null,
    beiTruppenBewegen: ((List<String>) -> Unit)? = null,
    beiAktivemSeeweg: ((String?) -> Unit)? = null,
    spielDarstellung: Boolean = false,
    szeneAktiv: Boolean = true,
    wirtschaft: WirtschaftsBeobachtung? = null,
    wirtschaftsAktionen: List<SpielAktion> = emptyList(),
    beiWirtschaftsAktion: (SpielAktion) -> Unit = {},
    beiWirtschaftAktiv: (Boolean) -> Unit = {},
    zentralbankModell: SpielbrettModellAsset? = null,
    zeigeAnsichtsmodi: Boolean = false,
    vorgemerkteBaukosten: Map<KartenOrt, Map<Rohstoff, Int>> = emptyMap(),
    beiAnleihenregisterOeffnen: (() -> Unit)? = null,
    wirtschaftsSpieler: SpielerId? = null,
    beiBauwerkBeruehrt: ((KartenOrt) -> Boolean)? = null,
    eingebetteteVorschau: Boolean = false,
    einfacheGrafik: Boolean = false,
    beiPlanungsOrt: ((KartenOrt) -> Unit)? = null,
    bauEbene: BauEbene? = null,
    beiBankOeffnen: ((KartenFeld) -> Unit)? = null,
    militaer: MilitaerLage? = null,
    geplanteBewegungen: List<GeplanteBewegung> = emptyList(),
    vorschauAktiv: State<Boolean>? = null,
    kameraRandUnten: Dp = bauwerkInfoFreiraum.calculateBottomPadding(),
    zeigeErtragsringe: Boolean = false,
    beiStifttaste: ((KartenOrt) -> Unit)? = null,
    strecke: StreckenEntwurf? = null,
    marschwege: List<Marschweg> = emptyList(),
) {
    if (LocalInspectionMode.current || statischeVorschau) {
        SpielbrettVorschau(
            modell = modell,
            transformation = betrachtungsStatus.transformation,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    SpielbrettSzene(
        modell, modifier, betrachtungsStatus, onDreieckBeruehrt, spielernamen, letzterZug, himmel,
        eingabeAktiv, bauwerkInfoFreiraum, aufwertbareEcken, aenderbareSeewege, beweglicheTruppen,
        beiEckgebaeudeAufwerten, beiSeewegRouteAendern, beiTruppenBewegen, beiAktivemSeeweg,
        spielDarstellung, szeneAktiv, wirtschaft, wirtschaftsAktionen, beiWirtschaftsAktion,
        beiWirtschaftAktiv, zentralbankModell, zeigeAnsichtsmodi, vorgemerkteBaukosten,
        beiAnleihenregisterOeffnen, wirtschaftsSpieler, beiBauwerkBeruehrt, eingebetteteVorschau,
        einfacheGrafik, beiPlanungsOrt, bauEbene, beiBankOeffnen, militaer, geplanteBewegungen,
        vorschauAktiv, kameraRandUnten, zeigeErtragsringe, beiStifttaste, strecke, marschwege,
    ).Zeichnen()
}

// Die vielen optionalen Parameter der öffentlichen Funktion und die Komposition der
// interaktiven Szene brauchen auf Android getrennte DEX-Methoden (Registergrenze).
internal class SpielbrettSzene(
    val modell: Spielbrett3DModell,
    val modifier: Modifier,
    val betrachtungsStatus: BetrachtungsTransformationsStatus,
    val onDreieckBeruehrt: ((DreieckTreffer) -> Unit)?,
    val spielernamen: Map<String, String>,
    val letzterZug: Boolean,
    val himmel: HimmelsDarstellung,
    val eingabeAktiv: Boolean,
    val bauwerkInfoFreiraum: PaddingValues,
    val aufwertbareEcken: Set<KartenEcke>,
    val aenderbareSeewege: Set<String>,
    val beweglicheTruppen: Set<String>,
    val beiEckgebaeudeAufwerten: ((KartenEcke) -> Unit)?,
    val beiSeewegRouteAendern: ((String) -> Unit)?,
    val beiTruppenBewegen: ((List<String>) -> Unit)?,
    val beiAktivemSeeweg: ((String?) -> Unit)?,
    val spielDarstellung: Boolean,
    val szeneAktiv: Boolean,
    val wirtschaft: WirtschaftsBeobachtung?,
    val wirtschaftsAktionen: List<SpielAktion>,
    val beiWirtschaftsAktion: (SpielAktion) -> Unit,
    val beiWirtschaftAktiv: (Boolean) -> Unit,
    val zentralbankModell: SpielbrettModellAsset?,
    val zeigeAnsichtsmodi: Boolean,
    val vorgemerkteBaukosten: Map<KartenOrt, Map<Rohstoff, Int>>,
    val beiAnleihenregisterOeffnen: (() -> Unit)?,
    val wirtschaftsSpieler: SpielerId?,
    val beiBauwerkBeruehrt: ((KartenOrt) -> Boolean)?,
    val eingebetteteVorschau: Boolean,
    val einfacheGrafik: Boolean,
    val beiPlanungsOrt: ((KartenOrt) -> Unit)?,
    val bauEbene: BauEbene?,
    val beiBankOeffnen: ((KartenFeld) -> Unit)?,
    val militaer: MilitaerLage?,
    val geplanteBewegungen: List<GeplanteBewegung>,
    val vorschauAktiv: State<Boolean>?,
    val kameraRandUnten: Dp,
    val zeigeErtragsringe: Boolean,
    val beiStifttaste: ((KartenOrt) -> Unit)?,
    val strecke: StreckenEntwurf?,
    val marschwege: List<Marschweg>,
)

@Composable
private fun SpielbrettSzene.Zeichnen() {
    if (modell.hexagon.kugel) {
        Kugelbrett()
        return
    }
    val projektionen = rememberSpielbrettProjektionen()
    val geometrie = remember(modell.hexagon) {
        berechneSpielbrettGeometrie(modell.hexagon)
    }
    val szenengroesse = max(
        max(geometrie.breite, geometrie.tiefe),
        if (modell.unbegrenztesBearbeitungsRaster) 24f else 0f,
    )
    val transformation = betrachtungsStatus.transformation
    val rasterMitte = if (modell.unbegrenztesBearbeitungsRaster) {
        geometrie.unbegrenzterTreffer(
            BrettPunkt(transformation.fokusX, transformation.fokusZ),
        )?.position
    } else {
        null
    }
    val rasterGeometrie = remember(geometrie, rasterMitte) {
        rasterMitte?.let { geometrie.rasterAusschnittUm(it) } ?: geometrie
    }
    val hoverZeiger = remember(geometrie) { KartenHoverZeiger() }
    val letzterBautipp = remember(geometrie) { mutableStateOf<KartenHoverBild?>(null) }
    val hoverBild = remember(geometrie) { mutableStateOf<KartenHoverBild?>(null) }
    val dichte = LocalDensity.current.density
    val hoverProjektion = remember(geometrie, modell.auflagen, modell.zeigeWasserFlaeche, spielDarstellung, dichte) {
        if (spielDarstellung) KartenHoverProjektion(
            KartenHoverGeometrie(geometrie, modell.auflagen, modell.zeigeWasserFlaeche), dichte,
        ) else null
    }
    SideEffect {
        if (!spielDarstellung || !eingabeAktiv) {
            hoverZeiger.entfernen()
            hoverBild.value = null
        }
    }
    val gleisplan = rememberGleisplan(geometrie, modell)
    val verkehr = remember(geometrie) { Fahrverkehr() }
    val zuglinien = remember(spielDarstellung, gleisplan.strecken, gleisplan.stationen) {
        if (spielDarstellung) gleisplan.zuglinien() else emptyList()
    }
    val gleisMeshes by produceState(emptyMap<Gleismaterial, GelaendeMeshDaten>(), gleisplan) {
        value = withContext(Dispatchers.Default) { gleisplan.meshes { ensureActive() } }
    }
    val bauwerkHoverZiele = remember(modell, geometrie, gleisplan) {
        erstelleBauwerkHoverZiele(modell, geometrie, gleisplan)
    }
    val bauwerkIndex = remember(bauwerkHoverZiele) {
        buildMap {
            bauwerkHoverZiele.forEach { ziel ->
                if (ziel.schluessel !in this) put(ziel.schluessel, ziel)
            }
        }
    }
    val steuerung = rememberKartenSteuerung()
    val ebenen = steuerung.ebenen.takeIf { zeigeAnsichtsmodi }
    val wirtschaftsAuswahl = steuerung.wirtschaftsAuswahl
    var katalogZiel by remember { mutableStateOf<KatalogZiel?>(null) }
    var abrechnungsOrt by remember(geometrie) { mutableStateOf<KartenOrt.Ecke?>(null) }
    val vorkommenSichtbar = bauEbene != null || ebenen?.zeigtVorkommen != false
    val wirtschaftsInhalt = wirtschaft.takeIf { ebenen?.wirtschaftlich != false }
    val wirtschaftOffen = wirtschaftsInhalt != null && wirtschaftsAuswahl.modus != null
    val wirtschaftsModus = wirtschaftsAuswahl.modus.takeIf { wirtschaftOffen }
    SideEffect { beiWirtschaftAktiv(wirtschaftOffen) }
    val wirtschaftsGebaeude = remember(bauwerkHoverZiele) { bauwerkHoverZiele.wirtschaftsGebaeudeNachOrt() }
    val wirtschaftsModellkarten = remember(wirtschaftsGebaeude) {
        wirtschaftsGebaeude.mapValues { (ort, ziel) -> ziel.alsWirtschaftsModellkarte(ort) }
    }
    val abrechnungsStand = wirtschaft?.let(wirtschaftsAuswahl::stand)
    val wirtschaftsStand = abrechnungsStand.takeIf { wirtschaftsInhalt != null }
    val abrechnungsOrte = remember(abrechnungsStand?.zonen, wirtschaftsGebaeude) {
        buildMap<KartenOrt.Ecke, String> {
            wirtschaftsGebaeude.forEach { (ort, ziel) ->
                if (ort is KartenOrt.Ecke) put(ort, ziel.typ.name)
            }
            abrechnungsStand?.zonen.orEmpty().forEach { zone ->
                put(KartenOrt.Ecke(zone.standort), zone.typ.kartenName())
            }
        }
    }
    val gebaeudekarten = remember(wirtschaftsStand, wirtschaftsModellkarten) {
        wirtschaftsModellkarten + wirtschaftsStand?.gebaeudekarten().orEmpty()
    }
    val bankBestaende = remember(modell.feldObjekte, zeigeAnsichtsmodi) {
        if (!zeigeAnsichtsmodi) emptyMap() else buildMap<KartenOrt, GeschaeftsbankBestand> {
            modell.feldObjekte.forEach { objekt ->
                if (objekt.typ.form == SpielObjektForm.GESCHAEFTSBANK) {
                    put(KartenOrt.Feld(objekt.position.zuKartenFeld()), objekt.typ.bankBestand)
                }
            }
        }
    }
    fun sichtbarInAnsicht(ziel: BauwerkHoverZiel): Boolean =
        ebenen?.zeigt(ziel.typ) != false ||
            ebenen.wirtschaftlich && ziel.kartenOrt() in gebaeudekarten
    val auswahlZiele = remember(bauwerkHoverZiele, ebenen, gebaeudekarten, bankBestaende) {
        bauwerkHoverZiele.filter { sichtbarInAnsicht(it) || it.kartenOrt() in bankBestaende }
    }
    val bausperren = wirtschaftsInhalt?.bohrinselBausperren.orEmpty()
    val offeneBaufelder = remember(wirtschaftsAktionen, bausperren) {
        wirtschaftsAktionen.filterIsInstance<SpielAktion.Offshore.BohrinselBauen>().map { it.feld } + bausperren
    }
    val schwebekarten = remember(wirtschaftsInhalt, wirtschaftsModus, wirtschaftsAuswahl.ort,
        wirtschaftsAuswahl.vorschau, offeneBaufelder, wirtschaftsSpieler, wirtschaftsModellkarten) {
        wirtschaftsInhalt?.let { wirtschaftsAuswahl.karten(it, offeneBaufelder, wirtschaftsSpieler, wirtschaftsModellkarten) }.orEmpty()
    }
    val kartenFilter = remember(geometrie, wirtschaftsModus) { GebaeudeFilter() }
    val aktiverWirtschaftsweg = wirtschaftsInhalt?.let(wirtschaftsAuswahl::weg).orEmpty()
    val wasserweg = wirtschaftsInhalt?.let(wirtschaftsAuswahl::handelsweg)?.takeUnless { it.schienenweg }
    val wasserfahrt = remember(wasserweg, gleisplan) {
        wasserweg?.takeIf { it.kanten.isNotEmpty() }?.let { weg ->
            gleisplan.seewegPunkte(weg.kanten, weg.seewegStart()).takeIf { it.isNotEmpty() }?.let(::Fahrspur)
        }
    }
    val wegSegmente = remember(aktiverWirtschaftsweg, wasserfahrt, gleisplan, geometrie) {
        if (wasserfahrt != null) return@remember wasserfahrt.punkte
            .positionen(WASSER_DREIECK_HOEHE).zipWithNext()
        aktiverWirtschaftsweg.flatMap { kante ->
            val gleis = gleisplan.strecken[kante]
            if (gleis != null) {
                gleis.positionen().zipWithNext()
            } else if (kante in gleisplan.seewege) {
                // Auch der gemischte Weg einer Zone folgt auf See derselben Mittellinie.
                gleisplan.seewege.getValue(kante).positionen(WASSER_DREIECK_HOEHE).zipWithNext()
            } else {
                val a = geometrie.punkt(kante.anfang) ?: return@flatMap emptyList()
                val b = geometrie.punkt(kante.ende) ?: return@flatMap emptyList()
                val hoehe = OBJEKT_BASIS_HOEHE
                listOf(Position(a.x, hoehe, a.z) to Position(b.x, hoehe, b.z))
            }
        }
    }
    var bauwerkUnterZeiger by remember(geometrie) {
        mutableStateOf<BauwerkHoverZiel?>(null)
    }
    var angehefteteBauwerke by remember(geometrie) {
        mutableStateOf<List<BauwerkHoverZiel>>(emptyList())
    }
    // Remote-Revisionen ersetzen das Modell, nicht aber lokale Kamera-, Hover-
    // oder Pin-Entscheidungen. Existiert ein Objekt weiter, erhält das Fenster
    // dabei seine neuen autoritativen Informationen; verschwindet es, schließt es.
    SideEffect {
        fun aktualisieren(vorher: BauwerkHoverZiel) =
            bauwerkIndex[vorher.schluessel]?.takeIf { sichtbarInAnsicht(it) || it.kartenOrt() in bankBestaende }
        bauwerkUnterZeiger = bauwerkUnterZeiger?.let(::aktualisieren)
        val aktualisiert = angehefteteBauwerke.mapNotNull(::aktualisieren)
        if (aktualisiert != angehefteteBauwerke) angehefteteBauwerke = aktualisiert
    }
    val engine = rememberSpielbrettEngine(!einfacheGrafik)
    val view = rememberView(engine)
    val context = LocalContext.current
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = remember(engine, context) { engine.createModelLoader(context) }
    val modelle = remember(modelLoader, materialLoader) { SpielbrettModelle(modelLoader, materialLoader) }
    DisposableEffect(engine, modelLoader, modelle) {
        onDispose {
            modelle.vorAssetFreigabeAufraeumen()
            engine.safeDestroyModelLoader(modelLoader)
        }
    }
    // Spiel und interaktive Kartenvorschau teilen dieselbe Landschaft. Nur die
    // Katalogbeispiele und kleine Editor-Karten verwenden auch feste GLB-Motive.
    val gebuendeltesLand = spielDarstellung || modell.auflagen.size > BODEN_GRUPPE || (eingebetteteVorschau && modell.wirtschaftsringe.isNotEmpty()) ||
        (!eingebetteteVorschau && !modell.zeigeBearbeitungsRaster)
    val abgeschraegtesGelaende = spielDarstellung || modell.zeigeWasserFlaeche
    val benoetigteModelle = remember(modell, abgeschraegtesGelaende, gebuendeltesLand, zentralbankModell, zuglinien) {
        val landModelle = if (gebuendeltesLand) emptyList() else
            listOf(SpielbrettModellAsset.GELAENDE_EBENE.fuerDarstellung(abgeschraegtesGelaende)) +
                modell.auflagen.mapNotNull { it.typ.landmodell(abgeschraegtesGelaende) }
        val bahnModelle = if (zuglinien.isEmpty()) emptyList() else zugmodelle
        val kutschen = modell.kantenObjekte.filter { it.typ.modellAsset==SpielbrettModellAsset.KUTSCHE && it.bewegungsRoute.isNotEmpty() }
        val waren = buildSet {
            if (zuglinien.isNotEmpty()) modell.bahnfracht.values.forEach { addAll(it.keys) }
            kutschen.forEach { addAll(it.kutschenfracht.keys) }
        }
        (landModelle + modell.eckObjekte.flatMap { it.benoetigteModelle(gleisplan) } +
            bahnModelle + waren.map { SpielbrettModellAsset.fuerRohstoff(it) } +
            listOfNotNull(SpielbrettModellAsset.LASTKUTSCHE.takeIf { kutschen.isNotEmpty() }) +
            modell.kantenObjekte.filterNot { it.typ.form == SpielObjektForm.SCHIENE }.mapNotNull { it.typ.modellAsset } +
            modell.feldObjekte.mapNotNull { it.typ.modellAsset } +
            listOfNotNull(zentralbankModell)).toSet()
    }
    LaunchedEffect(modelle, benoetigteModelle) { modelle.laden(context, benoetigteModelle) }
    val environmentLoader = rememberEnvironmentLoader(engine)
    val environment = rememberEnvironment(environmentLoader)
    val cameraNode = rememberSpielbrettKameraKnoten(engine)
    // Detach the SceneView subtree before releasing the loaders when the board is closed.
    if (!szeneAktiv) return
    if (de.teutonstudio.zentralbank.BuildConfig.DEBUG && spielDarstellung) {
        projektionen.debugProjektionen(cameraNode, geometrie, wirtschaftsGebaeude, bauwerkHoverZiele)
    }
    if (letzterZug) LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { HimmelsDarstellung.nachtVorbereiten() }
    }
    val lichtVektor = himmel.richtung
    val sonnenHoehenAnteil = (himmel.lichtHoeheGrad / 58f).coerceIn(0f, 1f)
    val himmelsFarbe = himmel.himmelsFarbe()
    val lichtFarbe = if (himmel.mondSichtbarkeit > himmel.sonnenSichtbarkeit) {
        colorOf(Color(0xFF9CB9E8))
    } else {
        colorOf(lerp(Color(0xFFFFA45B), Color.White, sqrt(sonnenHoehenAnteil)))
    }
    val tageslicht = 1_500f + 11_500f * sonnenHoehenAnteil * himmel.sonnenSichtbarkeit
    val hauptlichtIntensitaet = tageslicht + (145f - tageslicht) * himmel.nachtAnteil
    val mainLightNode = rememberMainLightNode(engine) {
        intensity = hauptlichtIntensitaet
        lightDirection = Direction(-lichtVektor.x, -lichtVektor.y, -lichtVektor.z)
        color = lichtFarbe
        isShadowCaster = true
    }
    val fillLightNode = rememberFillLightNode(engine) {
        isShadowCaster = false
        val tag = 700f + 1_300f * sonnenHoehenAnteil
        intensity = tag + (45f - tag) * himmel.nachtAnteil
        lightDirection = Direction(
            lichtVektor.x * 0.6f,
            -max(lichtVektor.y, 0.25f),
            lichtVektor.z * 0.6f,
        )
    }
    var ansichtsGroesse by remember { mutableStateOf(IntSize.Zero) }
    val ortUnterZeiger = rememberUpdatedState<(Offset) -> KartenHoverBild?> { pixel ->
        val ansicht = cameraNode.view
        val strahl = ansicht?.kartenStrahl(pixel)
        hoverProjektion?.bild(pixel, strahl, ansichtsGroesse) { punkt ->
            ansicht?.worldToScreen(Position(punkt.x, punkt.y, punkt.z))?.let { Offset(it.x, it.y) }
        }
    }
    val stift = if (eingabeAktiv && beiStifttaste != null) rememberStifttaste { pixel ->
        val strahl = cameraNode.view?.kartenStrahl(pixel) ?: return@rememberStifttaste
        val ziele = if (beiBauwerkBeruehrt != null) bauwerkHoverZiele else auswahlZiele
        val objekt = strahl.bauwerk(ziele)?.kartenOrt()
        val treffer = ortUnterZeiger.value(pixel)
        val ort = objekt ?: treffer?.ort ?: return@rememberStifttaste
        letzterBautipp.value = treffer?.takeIf { it.ort == ort }
        beiStifttaste(ort)
    } else null
    val aktuelleStrecke = rememberUpdatedState(strecke)
    fun streckenEcke(pixel: Offset, mitGebaeude: Boolean) =
        cameraNode.view?.kartenStrahl(pixel)?.streckenEcke(geometrie, if (mitGebaeude) bauwerkHoverZiele else emptyList())
    val eingabe = rememberUpdatedState(BrettEingabe(onDreieckBeruehrt, beiPlanungsOrt, beiBauwerkBeruehrt,
        wirtschaftsSpieler?.wert, ebenen, bauEbene == null, wirtschaftsInhalt.takeIf { wirtschaftOffen }))
    val aktuellerSeewegEmpfaenger = rememberUpdatedState(beiAktivemSeeweg)
    val hoverKarte = bauwerkUnterZeiger?.kartenOrt().takeIf {
        eingabeAktiv && !wirtschaftOffen && angehefteteBauwerke.isEmpty() && it !in kartenFilter.einzeln && it !in bankBestaende
    }
    val einzelkarten = remember(kartenFilter.einzeln, hoverKarte, gebaeudekarten, ebenen?.wirtschaftlich, bankBestaende) {
        (kartenFilter.einzeln.filterValues { it }.keys + listOfNotNull(hoverKarte))
            .filter { ebenen?.wirtschaftlich != false || it in bankBestaende }
            .mapNotNull(gebaeudekarten::get)
    }
    val baukosten = remember(eingabeAktiv, einzelkarten, wirtschaftsGebaeude, ebenen?.wirtschaftlich, vorgemerkteBaukosten) {
        if (!eingabeAktiv) emptyMap() else buildMap {
            vorgemerkteBaukosten.forEach { (ort, mengen) ->
                if (mengen.values.any { it > 0 }) put(ort, mengen)
            }
            if (ebenen?.wirtschaftlich == true) {
                einzelkarten.forEach { karte ->
                    val typ = wirtschaftsGebaeude[karte.ort]?.typ
                    if (typ != null && typ.form != SpielObjektForm.HAUPTBAHNHOF && karte.ort !in this &&
                        typ.baukosten.values.any { it > 0 }) {
                        put(karte.ort, typ.baukosten)
                    }
                }
            }
        }
    }
    val laeufe = LocalVerarbeitung.current?.takeIf { spielDarstellung && eingabeAktiv }
    val grenzen = remember(laeufe) {
        laeufe.orEmpty().associateBy<de.teutonstudio.zentralbank.fachlogik.planung.Laufgrenze, KartenOrt> { KartenOrt.Feld(it.feld) }
    }
    val karten = remember(schwebekarten, einzelkarten, baukosten, wirtschaftsGebaeude, abrechnungsOrte, laeufe != null, eingabeAktiv) {
        if (laeufe != null || !eingabeAktiv) emptyMap() else
            gebaeudeInfos(schwebekarten, einzelkarten, baukosten, wirtschaftsGebaeude, abrechnungsOrte.keys)
    }
    val sichtbar = remember(karten, kartenFilter.einzeln, kartenFilter.verborgen) {
        karten.filter { (ort, karte) -> kartenFilter.zeigt(ort, karte.katalog?.eintrag?.id) }
    }
    val sichtbareOrte = rememberUpdatedState(sichtbar.keys)
    val kartenKlick = rememberWeltkartenKlick(eingabeAktiv, wirtschaftsInhalt, wirtschaftsAuswahl,
        wirtschaftOffen, sichtbar.keys, bankBestaende, beiBankOeffnen, beiAnleihenregisterOeffnen,
        abrechnungsOrte.keys, { abrechnungsOrt = it })
    val leiste = LocalKartenleiste.current
    val drehung = steuerung.drehung
    val betrachtungsGesten = remember(
        betrachtungsStatus,
        drehung,
        cameraNode,
        geometrie,
        modell.hexagon,
        modell.unbegrenztesBearbeitungsRaster,
        bauwerkHoverZiele,
        auswahlZiele,
        kartenFilter,
        wirtschaftsGebaeude,
    ) {
        BetrachtungsGesten(betrachtungsStatus, drehung) { x, y ->
            aktuelleStrecke.value?.let { entwurf ->
                streckenEcke(Offset(x,y),true)?.let(entwurf::ziel)
                return@BetrachtungsGesten
            }
            val tipp = eingabe.value
            verkehr.tippen()?.let {
                val id = verkehr.markiert?.seewegId
                val schiff = id?.let { bauwerkHoverZiele.firstOrNull { ziel -> ziel.objektId == id } }
                angehefteteBauwerke = listOfNotNull(schiff)
                aktuellerSeewegEmpfaenger.value?.invoke(schiff?.objektId)
                if (schiff != null && tipp.wirtschaft != null) schiff.kartenOrt()?.let { ort ->
                    wirtschaftsAuswahl.waehle(ort, tipp.wirtschaft, id)
                }
                return@BetrachtungsGesten
            }
            // Ohne Bauauswahl bleibt der Tipp bis zur nächsten Geste sichtbar.
            if (tipp.planung == null) hoverZeiger.aktualisieren(Offset(x, y), schwebend = true)
            val strahl = cameraNode.view?.kartenStrahl(Offset(x, y)) ?: return@BetrachtungsGesten
            val bauwerkKlick = tipp.bauwerk
            val trefferZiele = if (tipp.wirtschaft != null || bauwerkKlick != null) bauwerkHoverZiele else auswahlZiele
            val strahlTreffer = strahl.bauwerk(trefferZiele)
            // Auch das feindliche Ziel muss in der Militäransicht vor dem Raster erreichbar sein.
            val objekt = strahlTreffer?.kartenOrt()
            if ((objekt is KartenOrt.Ecke || objekt is KartenOrt.Feld ||
                    objekt is KartenOrt.Kante && strahlTreffer.objektId?.startsWith("truppe:")==true) &&
                (tipp.spieler in strahlTreffer.typ.spieler || tipp.planung!=null && strahlTreffer.typ.spieler.isNotEmpty()) &&
                bauwerkKlick?.invoke(objekt) == true) {
                angehefteteBauwerke = emptyList()
                return@BetrachtungsGesten
            }
            tipp.planung?.let { waehleOrt ->
                val treffer = ortUnterZeiger.value(Offset(x, y))
                letzterBautipp.value = treffer
                treffer?.let {
                    waehleOrt(it.ort)
                    return@BetrachtungsGesten
                }
                // Ein Tipp knapp außerhalb des Kartenrandes kann eine äußere Kante treffen.
                strahl.schnittpunkt(PLANUNGS_RASTER_HOEHE)?.let { punkt ->
                    geometrie.planungsOrt(punkt, modell.hexagon)?.let(waehleOrt)
                }
                return@BetrachtungsGesten
            }
            val bodenTreffer by lazy(LazyThreadSafetyMode.NONE) {
                strahl.schnittpunkt(0f)?.let { punkt ->
                    if (modell.unbegrenztesBearbeitungsRaster) geometrie.unbegrenzterTreffer(punkt)
                    else geometrie.treffer(punkt)
                }
            }
            val auswahlWirtschaft = tipp.wirtschaft
            val wirtschaftsGebaeudeWaehlen = bauwerkKlick == null && if (auswahlWirtschaft == null) {
                tipp.ebenen?.wirtschaftlich == true
            } else {
                wirtschaftsAuswahl.modus == WirtschaftsModus.GEBAEUDE
            }
            // Ein direkter Treffer einer weiteren Ebene hat Vorrang vor der Suche im Bodenraster.
            val angeklicktesBauwerk = if (wirtschaftsGebaeudeWaehlen && strahlTreffer == null) {
                wirtschaftsGebaeude.wirtschaftsGebaeudeTreffer(strahlTreffer, bodenTreffer)
            } else strahlTreffer
            val objektOrt = angeklicktesBauwerk?.kartenOrt()
            if (objektOrt != null && bauwerkKlick?.invoke(objektOrt) == true) {
                return@BetrachtungsGesten
            }
            if (objektOrt != null && objektOrt in wirtschaftsGebaeude &&
                (tipp.ebenen?.wirtschaftlich != false || angeklicktesBauwerk.typ.form == SpielObjektForm.GESCHAEFTSBANK)) {
                kartenFilter.umschalten(objektOrt, objektOrt in sichtbareOrte.value)
                // Das Bankgebäude schaltet die Tafel um. Nur die Tafel öffnet die Filialdetails.
                if (angeklicktesBauwerk.typ.form == SpielObjektForm.GESCHAEFTSBANK) return@BetrachtungsGesten
            }
            if (angeklicktesBauwerk != null) {
                val typ = angeklicktesBauwerk.typ
                val strategie = tipp.ebenen?.strategisch == true && tipp.ohneBauauswahl &&
                    KartenAnsicht.STRATEGISCH.zeigt(typ) && typ.strategieInfos.isNotEmpty()
                val wirtschaftstreffer = auswahlWirtschaft != null && objektOrt != null
                if (wirtschaftstreffer && !(tipp.ebenen?.militaerisch == true && typ.form.truppenTyp != null)) {
                    wirtschaftsAuswahl.waehle(objektOrt, auswahlWirtschaft, angeklicktesBauwerk.objektId)
                }
                if (strategie || wirtschaftstreffer && tipp.ebenen?.militaerisch == true) {
                    angehefteteBauwerke = if (angehefteteBauwerke.firstOrNull() == angeklicktesBauwerk) emptyList()
                        else listOf(angeklicktesBauwerk)
                }
                if (strategie || wirtschaftstreffer) return@BetrachtungsGesten
            }
            angehefteteBauwerke = angeklicktesBauwerk
                ?.let { ziel -> bauwerkHoverZiele.angehefteteZieleFuer(ziel) }
                .orEmpty()
            aktuellerSeewegEmpfaenger.value?.invoke(angeklicktesBauwerk?.objektId)
            bodenTreffer?.let {
                if (auswahlWirtschaft == null) {
                    tipp.dreieck?.invoke(it)
                } else {
                    val zielmodus = if (wirtschaftsAuswahl.modus == WirtschaftsModus.HANDELSWEG) KartenZielModus.KANTE
                        else KartenZielModus.FELD
                    it.zuKartenOrt(zielmodus)?.let { ort -> wirtschaftsAuswahl.waehle(ort, auswahlWirtschaft) }
                }
            }
        }
    }
    val aktuelleGesten = rememberUpdatedState(betrachtungsGesten.takeIf { eingabeAktiv })

    val wasser = remember(materialLoader, modell.zeigeWasserFlaeche) {
        if (modell.zeigeWasserFlaeche) WasserAnimation(materialLoader) else null
    }
    val sternenMaterial = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(Color.White.copy(alpha = 0.001f)).apply {
            setCullingMode(Material.CullingMode.NONE)
        }
    }
    val sonnenMaterial = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(SonnenFarbe)
    }
    val mondMaterial = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(MondFarbe)
    }
    val grundMaterialien = remember(materialLoader) {
        listOf(
            materialLoader.doppelseitigesMaterial(WasserRasterHell, rauheit = 0.32f),
            materialLoader.doppelseitigesMaterial(WasserRasterDunkel, rauheit = 0.38f),
        )
    }
    val brettMaterialien = remember(materialLoader) { SpielbrettMaterialien(materialLoader) }
    val objektDarstellung = remember(modell.eckObjekte, modell.kantenObjekte, modell.feldObjekte) {
        modell.objektDarstellung()
    }
    val sichtbareObjekte = remember(objektDarstellung, vorkommenSichtbar, zeigeAnsichtsmodi) {
        if (ebenen == null) objektDarstellung else objektDarstellung.copy(
            felder = objektDarstellung.felder.filterNot {
                val asset = it.typ.modellAsset
                asset?.istVorkommen == true && (!vorkommenSichtbar || asset.istOelvorkommen)
            },
        )
    }
    val panzerZiele = remember(geometrie, objektDarstellung.kanten, objektDarstellung.ecken, militaer?.kriege, militaer?.belagerungen) {
        geometrie.panzerZiele(objektDarstellung, militaer?.kriege.orEmpty(), militaer?.belagerungen.orEmpty())
    }
    val bewegteEffekte = remember(benoetigteModelle, panzerZiele) {
        benoetigteModelle.any { it.animiert || it == SpielbrettModellAsset.HAFEN_FEUER } ||
            panzerZiele.values.any { it.belagerung != null }
    }
    val oelfelder = remember(modell.feldObjekte) {
        modell.feldObjekte.mapNotNull { objekt ->
            if (objekt.typ.modellAsset?.istOelvorkommen != true) return@mapNotNull null
            objekt.position to (objekt.typ.feldBasisHoehe + 0.015f)
        }.toMap()
    }
    val oelflaeche = remember(geometrie, oelfelder, vorkommenSichtbar, zeigeAnsichtsmodi) {
        if (zeigeAnsichtsmodi && vorkommenSichtbar) erstelleOelflaechenMesh(geometrie, oelfelder) else null
    }
    val oelMaterial = remember(materialLoader) {
        materialLoader.doppelseitigesMaterial(Color(0xFF292238), rauheit = 0.22f)
    }
    val belegteFelder = remember(objektDarstellung.felder) {
        objektDarstellung.felder.filter {
            it.typ.form != SpielObjektForm.MARKIERUNG || it.typ.modellAsset?.istVorkommen == true
        }.map { it.position }.toSet()
    }
    val gelaende = rememberGelaende(geometrie, modell, modelle, abgeschraegtesGelaende, gebuendeltesLand)
    val sichtbareAuflagen = gelaende?.auflagen ?: modell.auflagen
    val auflagenMaterialien = remember(brettMaterialien, sichtbareAuflagen) {
        sichtbareAuflagen.map(DreieckAuflage::typ).distinct().associateWith(brettMaterialien::auflage)
    }
    val gebirgsTyp = remember(sichtbareAuflagen) {
        sichtbareAuflagen.firstOrNull { auflage ->
            auflage.ebene == AuflagenEbene.LAND && auflage.typ.relief == DreieckRelief.GEBIRGE
        }?.typ
    }
    val verwendeteObjektTypen = remember(objektDarstellung) {
        (objektDarstellung.ecken.map(EckObjektAuflage::typ) +
            objektDarstellung.kanten.map(KantenObjektAuflage::typ) +
            objektDarstellung.felder.map(FeldObjektAuflage::typ)).distinct()
    }
    val landNachPosition = remember(sichtbareAuflagen) {
        sichtbareAuflagen.filter { it.ebene == AuflagenEbene.LAND }.associateBy { it.position }
    }
    val spezialAuflagen = remember(sichtbareAuflagen) {
        sichtbareAuflagen.filter { it.ebene == AuflagenEbene.SPEZIAL }
    }
    val bebauteFelder = remember(objektDarstellung) {
        objektDarstellung.felder.filter { it.typ.form != SpielObjektForm.MARKIERUNG }
            .map { it.position }.toSet()
    }
    val sichtbarerZentralbankStandort = remember(zentralbankModell, geometrie, gelaende?.auflagen, belegteFelder) {
        gelaende?.auflagen?.takeIf { zentralbankModell != null }?.let { zentralbankStandort(geometrie, it, belegteFelder) }
    }
    val freizuhaltendeFelder = remember(belegteFelder, sichtbarerZentralbankStandort) {
        sichtbarerZentralbankStandort?.let { belegteFelder + it.position } ?: belegteFelder
    }
    val freieBerge = remember(gelaende, freizuhaltendeFelder) {
        gelaende?.gebirgsAuflagen.orEmpty().filterNot { it.position in freizuhaltendeFelder }
    }
    val wegeImGebirge = remember(gelaende, gleisplan.strecken.keys, gleisplan.landwege) {
        val ecken = gelaende?.gebirgsEcken.orEmpty()
        (gleisplan.strecken.keys + gleisplan.landwege).filterTo(hashSetOf()) { it.anfang in ecken || it.ende in ecken }
    }
    val bebauteGebirgsecken = remember(gelaende, objektDarstellung.ecken) {
        val ecken = gelaende?.gebirgsEcken.orEmpty()
        objektDarstellung.ecken.asSequence()
            .filter { it.typ.form != SpielObjektForm.MARKIERUNG && it.position in ecken }
            .mapTo(hashSetOf()) { it.position }
    }
    val gebirge by produceState<GebirgsPuffer?>(null, geometrie, freieBerge, wegeImGebirge, bebauteGebirgsecken) {
        value = withContext(Dispatchers.Default) {
            erstelleGebirgsMesh(geometrie, freieBerge, wegeImGebirge, bebauteGebirgsecken)?.let(::GebirgsPuffer)
        }
    }
    val bauflaechen = remember(geometrie, objektDarstellung, sichtbarerZentralbankStandort, gleisplan) {
        geometrie.bauflaechen(objektDarstellung, bebauteFelder, sichtbarerZentralbankStandort, gleisplan)
    }
    val rasterMeshes = remember(rasterGeometrie, modell.zeigeBearbeitungsRaster) {
        if (modell.zeigeBearbeitungsRaster) erstelleBearbeitungsRasterMeshes(rasterGeometrie)
        else emptyList()
    }
    val objektMaterialien = remember(materialLoader, verwendeteObjektTypen) {
        verwendeteObjektTypen.associateWith(brettMaterialien::objekt)
    }
    val verwaltungsKernMaterialien = remember(materialLoader, verwendeteObjektTypen) {
        verwendeteObjektTypen
            .filter(SpielObjektTyp::istVerwaltungsstandort)
            .associateWith(brettMaterialien::kern)
    }

    SideEffect {
        environment.skybox?.setColor(colorOf(himmelsFarbe).toFloatArray())
        // Auch im Schatten und bei flachem Licht um 6 Uhr bleibt das Gelände lesbar.
        // Der erste und letzte Frame der Nacht schließen ohne Helligkeitssprung an.
        val streulicht = max(4_000f, 3_000f + 7_000f * sonnenHoehenAnteil)
        environment.indirectLight?.intensity = streulicht + (235f - streulicht) * himmel.nachtAnteil
        wasser?.beleuchten(himmel.nachtAnteil)
        modelle.licht.aktualisieren(himmel)
        sternenMaterial.setColor(Color.White.copy(alpha = 0.92f * himmel.sterneSichtbarkeit))
    }

    val richtungsGroesse = (szenengroesse * 0.08f).coerceIn(0.75f, 1.25f)
    val richtungsAbstand = richtungsGroesse * 0.65f + BRETT_RAND
    val brettMaxX = geometrie.breite / 2
    val brettMaxZ = geometrie.tiefe / 2
    val brettMinX = -brettMaxX
    val brettMinZ = -brettMaxZ
    val brettMitteX = (brettMinX + brettMaxX) / 2f
    val brettMitteZ = (brettMinZ + brettMaxZ) / 2f
    val richtungsPositionen = remember(
        brettMinX,
        brettMaxX,
        brettMinZ,
        brettMaxZ,
        richtungsAbstand,
    ) {
        listOf(
            "N" to Position(x = brettMitteX, z = brettMinZ - richtungsAbstand),
            "O" to Position(x = brettMaxX + richtungsAbstand, z = brettMitteZ),
            "S" to Position(x = brettMitteX, z = brettMaxZ + richtungsAbstand),
            "W" to Position(x = brettMinX - richtungsAbstand, z = brettMitteZ),
        )
    }
    val richtungsBitmaps = remember {
        listOf("N", "O", "S", "W").associateWith { richtung ->
            SceneTextNode.renderTextBitmap(
                text = richtung,
                fontSize = 176f,
                textColor = if (richtung == "N") {
                    0xFFD32F2F.toInt()
                } else {
                    android.graphics.Color.WHITE
                },
                backgroundColor = android.graphics.Color.TRANSPARENT,
                bitmapWidth = 256,
                bitmapHeight = 256,
            )
        }
    }
    val himmelsRadius = max(szenengroesse * 3.2f, 32f)
    val sternenMesh = remember(himmelsRadius) {
        erstelleSternenhimmelMesh(himmelsRadius)
    }
    val sichererFreiraum = kartenOverlayFreiraum(bauwerkInfoFreiraum)
    // Aufklappbare Leisten verschieben nur die Infokarten. Für die Draufsicht und
    // ihre Gesten bleibt der Ausschnitt zwischen Kopf und fester Fußzeile gleich.
    val kameraFreiraum = if (spielDarstellung && betrachtungsStatus.istDraufsicht) {
        kartenOverlayFreiraum(bauwerkInfoFreiraum, kameraRandUnten - LocalAktionsleistenHoehe.current)
    } else sichererFreiraum
    val kamera = spielbrettKamera(
        transformation, szenengroesse, ansichtsGroesse, kameraFreiraum,
    )
    // SceneView bindet den Touch-Listener einmalig, noch vor der ersten Größenmessung.
    val aktuelleKamera = rememberUpdatedState(kamera)
    val fokusPosition = kamera.fokus
    val himmelskoerperPosition = Position(
        x = fokusPosition.x + lichtVektor.x * himmelsRadius * 0.88f,
        y = fokusPosition.y + lichtVektor.y * himmelsRadius * 0.88f,
        z = fokusPosition.z + lichtVektor.z * himmelsRadius * 0.88f,
    )
    val objektAuswahl = if (!eingabeAktiv || wirtschaftOffen && ebenen == null) emptyList() else angehefteteBauwerke
        .ifEmpty { listOfNotNull(bauwerkUnterZeiger) }
        .filter { sichtbarInAnsicht(it) && it.kartenOrt() !in bankBestaende }
    val sichtbareBauwerkInfos = objektAuswahl.filter { ziel ->
        val strategie = ebenen?.strategisch == true && KartenAnsicht.STRATEGISCH.zeigt(ziel.typ)
        val truppen = ebenen?.militaerisch == true && KartenAnsicht.MILITAERISCH.zeigt(ziel.typ)
        bauEbene == null && (
            (strategie || !spielDarstellung && ebenen == null) && ziel.typ.strategieInfos.isNotEmpty() ||
            (strategie || truppen || ebenen == null) && (ziel.ecke in aufwertbareEcken ||
                ziel.objektId in aenderbareSeewege || ziel.objektIds.any { it in beweglicheTruppen }))
    }
    val namen = remember(modell.eckObjekte, spielernamen) {
        modell.eckObjekte.mapNotNull { objekt ->
            if (!objekt.typ.zeigtSpielername) return@mapNotNull null
            val name = spielernamen[objekt.typ.spieler.singleOrNull()] ?: return@mapNotNull null
            KartenOrt.Ecke(objekt.position) to (name to objekt.typ.farbe)
        }.toMap()
    }
    val truppenziele = remember(bauwerkHoverZiele) { bauwerkHoverZiele.filter { it.typ.truppenanzahl>0 } }
    val truppen = remember(truppenziele, spielernamen) {
        truppenziele.mapNotNull { it.typ.truppenschild(it.kartenOrt(), spielernamen) }
    }
    val anzeigeZiele = remember(wirtschaftsGebaeude, truppenziele) {
        if (truppenziele.isEmpty()) wirtschaftsGebaeude
        else wirtschaftsGebaeude + truppenziele.associateBy { requireNotNull(it.kartenOrt()) }
    }
    val empfehlungen = LocalEmpfehlungen.current
    val anzeigeOrte = remember(grenzen, sichtbar, namen, empfehlungen, truppen) {
        grenzen.keys + sichtbar.keys + namen.keys + empfehlungen + truppen.map { it.ort }
    }
    val infosAmRand = sichtbareBauwerkInfos.any { it.kartenOrt() in wirtschaftsGebaeude }
    val infoAnker = rememberBauwerkInfoAnker(sichtbareBauwerkInfos, infosAmRand)
    val himmelsAnker = remember(geometrie, modell.himmelsausrichtung, modell.zeigeWasserFlaeche, spielDarstellung) {
        if (modell.zeigeWasserFlaeche && spielDarstellung) himmelsAnker(
            modell.himmelsausrichtung, geometrie.ursprung, geometrie.breite / 2f, geometrie.tiefe / 2f,
        ) else emptyList()
    }

    val auswahlEcke = when {
        !eingabeAktiv -> null
        bauEbene != null -> (bauEbene.bau.von ?: bauEbene.bau.ort) as? KartenOrt.Ecke
        wirtschaftOffen -> (wirtschaftsAuswahl.ort as? KartenOrt.Ecke)?.takeIf { wirtschaftsAuswahl.schiff == null }
        else -> angehefteteBauwerke.firstOrNull()?.kartenOrt() as? KartenOrt.Ecke
    }
    val hafen = auswahlEcke?.position?.takeIf { gleisplan.stationen[it]?.hafen == true }
    val hatFrachtwege = remember(modell.kantenObjekte, modell.weitereFrachtpfade) {
        modell.weitereFrachtpfade.isNotEmpty() || modell.kantenObjekte.any {
            it.typ.form == SpielObjektForm.FRACHTSCHIFF && it.bewegungsRoute.isNotEmpty()
        }
    }
    val hatKapitelwege = remember(modell.kantenObjekte) {
        modell.kantenObjekte.any { it.istKapitelFahrt }
    }
    val pfadModus = PfadModus(
        militaer = ebenen?.militaerisch == true,
        wirtschaft = ebenen?.wirtschaftlich == true && hatFrachtwege || ebenen?.wirtschaftlich != false && hatKapitelwege,
        handelsnetz = wirtschaftsModus == WirtschaftsModus.HANDELSWEG,
    )
    val pfadkarte = if (pfadModus.zeigtVerkehr ||
        hafen != null && hatFrachtwege || marschwege.isNotEmpty() || militaer?.hatKapitelkrieg == true) {
        vorbereitetePfadkarte(modell, geometrie, gleisplan, militaer,
            if (pfadModus.militaer) geplanteBewegungen else emptyList(), pfadModus, hafen, marschwege)
    } else null
    val auswahlWeg = if (wirtschaftsInhalt != null && eingabeAktiv && wegSegmente.isNotEmpty()) {
        val zustand = wirtschaftsAuswahl.handelsweg(wirtschaftsInhalt)?.zustand
        remember(wegSegmente, wasserfahrt, zustand) {
            val farbe = when (zustand) {
                de.teutonstudio.zentralbank.fachlogik.beobachtung.HandelswegZustand.BLOCKIERT,
                de.teutonstudio.zentralbank.fachlogik.beobachtung.HandelswegZustand.UNTERBROCHEN -> Color(0xFFFF6559)
                de.teutonstudio.zentralbank.fachlogik.beobachtung.HandelswegZustand.OELABHOLUNG -> Color(0xFFFFC45B)
                else -> Color(0xFF63DDE1)
            }
            Pfadnetz().apply {
                for ((a, b) in wegSegmente) linie(a, b, farbe, 3f, auswahl = true)
                if (wasserfahrt != null) {
                    val a = wasserfahrt.position(.70f).ort.pfadPosition(WASSER_DREIECK_HOEHE)
                    val b = wasserfahrt.position(.71f).ort.pfadPosition(WASSER_DREIECK_HOEHE)
                    pfeil(a, b, farbe, 0f, fahrt = true)
                }
            }
        }
    } else null
    val entwurf = if (eingabeAktiv && strecke != null) remember(geometrie, strecke.ecken) {
        strecke.vorschau(geometrie)
    } else null
    val fahrweg = if (eingabeAktiv && strecke == null) verkehr.markiert else null
    val fahrmarkierung = remember(fahrweg) { fahrweg?.markierung() }
    val pfadMaterial = if (pfadkarte != null || auswahlWeg != null || entwurf != null || fahrmarkierung != null) {
        brettMaterialien.pfade.also { SideEffect { it.setParameter("dichte", dichte) } }
    } else null

    val bauAnker = remember(geometrie, bauEbene?.bau?.ort, bauEbene?.bau?.von, bauEbene?.marsch) {
        bauEbene?.anker(geometrie).orEmpty()
    }
    val bauPunkte = remember(bauAnker) { mutableStateOf<Baupunkte>(emptyMap()) }
    val ringe = if (zeigeErtragsringe || ebenen?.wirtschaftlich == true || eingebetteteVorschau)
        modell.wirtschaftsringe else emptyList()
    val flaechenSchluessel = remember(geometrie, ringe) { Any() }
    val einzugsgebiete by key(flaechenSchluessel) {
        produceState(WirtschaftsFlaechen()) {
            if (ringe.isNotEmpty()) value = withContext(Dispatchers.Default) { wirtschaftsflaechen(ringe, geometrie) }
        }
    }
    val ringblick = if (ringe.isNotEmpty()) remember(view) { mutableStateOf<PfadBlick?>(null) } else null

    val bildtakt = remember(view) { SpielbrettBildtakt() }
    val blick = remember(view, cameraNode) { SpielbrettBlick(view, cameraNode) }
    val bautipp = if (bauAnker.isNotEmpty()) letzterBautipp.value else null
    fun projiziereKarten() {
        cameraNode.projektionNeu = false
        if (ringblick != null) ringblick.value = view.pfadBlick()
        aktuelleStrecke.value?.projizieren { ecke ->
            geometrie.punkt(ecke)?.let { blick.pixel(Position(it.x, PLANUNGS_RASTER_HOEHE, it.z)) }
        }
        if (bauAnker.isNotEmpty()) {
            bauPunkte.value = projiziereBaupunkte(bauAnker, bautipp, oelfelder, blick::pixel)
        }
        projektionen.anzeigen.value = blick.projiziereAnzeigen(
            geometrie, anzeigeOrte, anzeigeZiele, empfehlungen, dichte,
        )
        projektionen.aktualisiere(blick, infoAnker, himmelsAnker)
    }

    SideEffect {
        bildtakt.wecken()
        // Bei sehr großen Karten muss auch die vom Betrachter abgewandte Küste sichtbar bleiben.
        drehung.zoomGrenze = kamera.maximalerZoom
        val sichtweite = kamera.abstand + szenengroesse
        if (sichtweite >= cameraNode.far) cameraNode.far = sichtweite * 1.25f
        cameraNode.nutzbarerAnteil = kamera.nutzbarerAnteil
        cameraNode.position = kamera.position
        cameraNode.lookAt(targetWorldPosition = fokusPosition, upDirection = kamera.oben, smooth = false)
        projiziereKarten()
    }

    var eigeneLeistenHoehe by remember { mutableIntStateOf(0) }
    val dichteEinheit = LocalDensity.current
    val layoutRichtung = LocalLayoutDirection.current
    val overlayFreiraum = if (leiste != null || ebenen == null || !eingabeAktiv) sichererFreiraum else PaddingValues(
        start = sichererFreiraum.calculateStartPadding(layoutRichtung),
        top = sichererFreiraum.calculateTopPadding(),
        end = sichererFreiraum.calculateEndPadding(layoutRichtung),
        bottom = sichererFreiraum.calculateBottomPadding() + with(dichteEinheit) { eigeneLeistenHoehe.toDp() } + 4.dp,
    )
    // Nur beim ersten Laden auf die vollständige Vorschau warten. Beim Blättern muss
    // die SceneView erhalten bleiben, solange Filament die Texturen der Richtungszeichen bindet.
    val vorschauBereit = !eingebetteteVorschau || (gelaende != null && benoetigteModelle.all(modelle::verarbeitet))
    var vorschauGezeigt by remember(engine) { mutableStateOf(false) }
    if (!vorschauBereit && !vorschauGezeigt) {
        if (vorschauAktiv != null) {
            SpielbrettVorschau(modell, transformation, modifier.fillMaxSize())
            return
        }
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    if (eingebetteteVorschau && !vorschauGezeigt) SideEffect { vorschauGezeigt = true }
    SpielbrettEbenen(modifier) {
        // Die Textur kann auch nach dem ersten onFrame noch durchsichtig sein.
        // Die statische Karte bleibt darunter, bis die 3D-Ansicht sie verdeckt.
        if (vorschauAktiv != null) SpielbrettVorschau(modell, transformation, Modifier.matchParentSize())
        val renderer = rememberRenderer(engine)
        SceneView(
            renderer = renderer,
            surfaceType = if (eingebetteteVorschau) SurfaceType.TextureSurface else SurfaceType.Surface,
            isRendering = spielebeneSichtbar() && vorschauBereit && vorschauAktiv?.value != false,
            modifier = Modifier
                .matchParentSize()
                .onSizeChanged { groesse -> ansichtsGroesse = groesse }
                .pointerInput(auswahlZiele, cameraNode, hoverZeiger, spielDarstellung, eingabeAktiv, stift, bildtakt) {
                    awaitPointerEventScope {
                        while (true) {
                            val ereignis = awaitPointerEvent(PointerEventPass.Initial)
                            val aenderung = ereignis.changes.firstOrNull()
                            val schwebt = spielDarstellung && eingabeAktiv && aenderung != null &&
                                (aenderung.type == PointerType.Mouse || aenderung.type == PointerType.Stylus) &&
                                ereignis.changes.none { it.pressed } &&
                                (ereignis.type == PointerEventType.Enter || ereignis.type == PointerEventType.Move)
                            if (schwebt && aenderung.type == PointerType.Stylus) {
                                stift?.bewegen(aenderung.position, ereignis.buttons.isPrimaryPressed || ereignis.buttons.isSecondaryPressed)
                            } else if (ereignis.type == PointerEventType.Exit || aenderung?.type != PointerType.Stylus) {
                                stift?.verlassen()
                            }
                            if (aenderung != null && schwebt) {
                                bildtakt.wecken()
                                hoverZeiger.aktualisieren(aenderung.position, schwebend = true)
                            } else {
                                hoverZeiger.entfernen()
                                hoverBild.value = null
                            }
                            when (ereignis.type) {
                                PointerEventType.Exit -> {
                                    bauwerkUnterZeiger = null
                                    if (angehefteteBauwerke.isEmpty()) {
                                        aktuellerSeewegEmpfaenger.value?.invoke(null)
                                    }
                                }
                                PointerEventType.Enter,
                                PointerEventType.Move -> if (
                                    eingabeAktiv && ereignis.changes.none { it.pressed } &&
                                    (aenderung?.type == PointerType.Mouse || aenderung?.type == PointerType.Stylus)
                                ) {
                                    bauwerkUnterZeiger = cameraNode.view?.kartenStrahl(aenderung.position)?.bauwerk(auswahlZiele)
                                    if (angehefteteBauwerke.isEmpty()) {
                                        aktuellerSeewegEmpfaenger.value
                                            ?.invoke(bauwerkUnterZeiger?.objektId)
                                    }
                                }
                            }
                        }
                    }
                }
                .semantics {
                    contentDescription =
                        "Hexagonales 3D-Spielbrett mit ${modell.hexagon.anzahlFelder} " +
                            "Dreiecken und ${modell.auflagen.size} Auflagen" +
                            if (betrachtungsStatus.istDraufsicht) " in der Draufsicht" else ""
                },
            engine = engine,
            view = view,
            materialLoader = materialLoader,
            modelLoader = modelLoader,
            environmentLoader = environmentLoader,
            environment = environment,
            mainLightNode = mainLightNode,
            fillLightNode = fillLightNode,
            cameraNode = cameraNode,
            cameraManipulator = null,
            onGestureListener = null,
            onTouchEvent = { ereignis, _ ->
                bildtakt.wecken()
                if (ereignis.actionMasked == MotionEvent.ACTION_DOWN && aktuelleGesten.value != null) {
                    verkehr.aufsetzen(cameraNode.view?.kartenStrahl(Offset(ereignis.x, ereignis.y)))
                }
                when (ereignis.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE,
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        hoverZeiger.entfernen()
                        hoverBild.value = null
                    }
                }
                if (aktuelleStrecke.value?.beruehren(ereignis,22f*dichte) { streckenEcke(it,false) } == true) true
                else if (stift?.beruehren(ereignis) == true) true
                else aktuelleGesten.value?.verarbeite(ereignis, aktuelleKamera.value) ?: !eingebetteteVorschau
            },
            onFrame = {
                // Ein Surface-Resize kann nach dem SideEffect eintreffen. Alle
                // anderen Ankeränderungen sind bereits bei der Komposition erfasst.
                if (cameraNode.projektionNeu) {
                    bildtakt.wecken()
                    projiziereKarten()
                }
                if (!bildtakt.bild(renderer, it, bewegteEffekte || verkehr.hatVerkehr)) return@SceneView
                verkehr.bild(it)
                if (ebenen != null && de.teutonstudio.zentralbank.BuildConfig.BUILD_TYPE != "release") {
                    Spielbrett3DInstrumentierung.beiKartenbild?.invoke(ebenen, modelle.anzahlAktiverVorkommen())
                }
                wasser?.aktualisieren(if (de.teutonstudio.zentralbank.BuildConfig.DEBUG)
                    Spielbrett3DInstrumentierung.festeWasserzeitNanos ?: it else it)
                val neuesHoverBild = hoverZeiger.position.takeIf { spielDarstellung && eingabeAktiv }
                    ?.let(ortUnterZeiger.value)
                if (hoverBild.value != neuesHoverBild) hoverBild.value = neuesHoverBild
            },
            autoCenterContent = false,
        ) {
            if (!betrachtungsStatus.istDraufsicht) SternenhimmelNode(
                meshDaten = sternenMesh,
                materialInstance = sternenMaterial,
                position = Position(x = fokusPosition.x, z = fokusPosition.z),
            )
            if (!betrachtungsStatus.istDraufsicht && himmel.sonnenSichtbarkeit > 0.01f) {
                SphereNode(
                    radius = himmelsRadius * 0.022f,
                    stacks = 10,
                    slices = 14,
                    materialInstance = sonnenMaterial,
                    position = himmelskoerperPosition,
                )
            }
            if (!betrachtungsStatus.istDraufsicht && himmel.mondSichtbarkeit > 0.01f) {
                SphereNode(
                    radius = himmelsRadius * 0.018f,
                    stacks = 10,
                    slices = 14,
                    materialInstance = mondMaterial,
                    position = himmelskoerperPosition,
                )
            }

            if (wasser != null) {
                gelaende?.wasser?.let { flaechen ->
                    AbgeschraegtesGelaendeNode(flaechen.meer, wasser.meer, schattenWerfen = false)
                    flaechen.binnen?.let { AbgeschraegtesGelaendeNode(it, wasser.binnen, schattenWerfen = false) }
                    flaechen.kueste?.let { kueste ->
                        kueste.sand?.let {
                            AbgeschraegtesGelaendeNode(it, brettMaterialien.landschaft(Sandfarbe), false)
                        }
                        kueste.felsen?.let {
                            AbgeschraegtesGelaendeNode(it, brettMaterialien.landschaft(Klippenfarbe), false)
                        }
                        Brandung(kueste, wasser.brandung)
                    }
                }
                richtungsPositionen.forEach { (richtung, position) ->
                    key("himmelsrichtung", richtung) {
                        ImageNode(
                            bitmap = richtungsBitmaps.getValue(richtung),
                            size = Size(x = richtungsGroesse, z = richtungsGroesse),
                            normal = Direction(y = 1f),
                            position = position.copy(
                                y = WASSER_DREIECK_HOEHE + HIMMELSRICHTUNG_ABSTAND_ZUM_WASSER,
                            ),
                            rotation = Rotation(y = transformation.azimutGrad),
                        ) {
                            // Die Textur bleibt gebunden. Auf der Karte reichen die projizierten Richtungsmarken.
                            SideEffect { parentNode.isVisible = !betrachtungsStatus.istDraufsicht }
                        }
                    }
                }
            }

            if (sichtbarerZentralbankStandort != null && zentralbankModell != null) {
                val asset = zentralbankModell
                SpielbrettModellNode(
                    modelle, asset,
                    position = Position(
                        x = sichtbarerZentralbankStandort.mittelpunkt.x,
                        y = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE,
                        z = sichtbarerZentralbankStandort.mittelpunkt.z,
                    ),
                    scale = Scale((2f * ZENTRALBANK_RADIUS) /
                        sqrt(asset.breite * asset.breite + asset.tiefe * asset.tiefe)),
                )
            }

            rasterMeshes.forEachIndexed { index, mesh ->
                key("bearbeitungsraster", index) {
                    AbgeschraegtesGelaendeNode(mesh, grundMaterialien[index])
                }
            }

            if (!gebuendeltesLand) {
                LandModellNodes(geometrie, landNachPosition, freizuhaltendeFelder, modelle, gelaendeModellSkalierung, abgeschraegtesGelaende)
            }

            gelaende?.sockel.orEmpty().forEach { (typ, meshDaten) ->
                key("gelaende-sockel", typ) {
                    AbgeschraegtesGelaendeNode(meshDaten, auflagenMaterialien.getValue(typ))
                }
            }
            BodenNodes(gelaende?.boden.orEmpty(), brettMaterialien)

            gebirge?.let { mesh ->
                if (gebirgsTyp != null) {
                    LandschaftsNode(mesh.fels, auflagenMaterialien.getValue(gebirgsTyp))
                    mesh.schiefer?.let { LandschaftsNode(it, brettMaterialien.landschaft(Schieferfarbe)) }
                    mesh.schnee?.let { LandschaftsNode(it, brettMaterialien.landschaft(Schneefarbe)) }
                }
            }
            VegetationsNodes(gelaende?.details.orEmpty(), kamera, bauflaechen, brettMaterialien)

            spezialAuflagen.forEach { auflage ->
                key(auflage.position, auflage.ebene) {
                    val grundDreieck = geometrie.dreieck(auflage.position)
                    CylinderNode(
                        radius = AUFLAGEN_RADIUS,
                        height = SPEZIAL_AUFLAGEN_HOEHE,
                        sideCount = 3,
                        materialInstance = auflagenMaterialien.getValue(auflage.typ),
                        position = Position(
                            x = grundDreieck.mittelpunkt.x,
                            y = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE +
                                SPEZIAL_AUFLAGEN_HOEHE / 2f,
                            z = grundDreieck.mittelpunkt.z,
                        ),
                        rotation = Rotation(
                            y = when (auflage.position.ausrichtung) {
                                DreieckAusrichtung.OBEN -> 90f
                                DreieckAusrichtung.UNTEN -> -90f
                            },
                        ),
                    )
                }
            }

            if (oelflaeche != null) {
                key("oelvorkommen") { AbgeschraegtesGelaendeNode(oelflaeche, oelMaterial) }
            }
            einzugsgebiete.meshes.forEach { (farbe, mesh) ->
                key("einzugsgebiet", farbe) {
                    val ton = if (eingebetteteVorschau) farbe.copy(alpha = .68f) else farbe
                    AbgeschraegtesGelaendeNode(mesh, brettMaterialien.unbeleuchtet(ton), schattenWerfen = false)
                }
            }
            gleisMeshes.forEach { (material, mesh) ->
                key("gleis", material) { AbgeschraegtesGelaendeNode(mesh, brettMaterialien.gleis(material)) }
            }
            if (zuglinien.isNotEmpty() && gleisMeshes.isNotEmpty()) {
                Zugverkehr(zuglinien, verkehr, gleisplan, modelle, brettMaterialien, himmel.fensterlicht(),modell.bahnfracht)
            }
            BrettObjektNodes(sichtbareObjekte, geometrie, modelle, objektMaterialien, bebauteFelder, panzerZiele,
                himmel.nachtAnteil, himmel.uhrzeitStunde, verwaltungsKernMaterialien, gleisplan, brettMaterialien, pfadMaterial?.takeIf { pfadkarte != null }, wasser?.brandung, letzterZug || himmel.nachtAnteil > 0f || himmel.sonnenSichtbarkeit == 0f, verkehr)
            if (pfadMaterial != null) {
                if (pfadkarte != null) PfadNode(pfadkarte, pfadMaterial)
                if (auswahlWeg != null) PfadNode(auswahlWeg, pfadMaterial)
                if (entwurf != null) PfadNode(entwurf, pfadMaterial)
                if (fahrmarkierung != null) PfadNode(fahrmarkierung, pfadMaterial)
            }
        }
        if (ringblick != null && einzugsgebiete.meshes.isNotEmpty()) {
            WirtschaftsFaktoren(einzugsgebiete, freizuhaltendeFelder, ringblick, Modifier.matchParentSize(),
                vorschau = eingebetteteVorschau)
        }
        if (pfadkarte != null) {
            Box(Modifier.matchParentSize().semantics {
                if (pfadkarte.hatFront) contentDescription = "Frontlinie zwischen den Einflussgebieten"
            })
            if (pfadModus.militaer) Box(Modifier.matchParentSize().testTag("militaerkarte"))
            if (pfadModus.handelsnetz) Box(Modifier.matchParentSize().testTag("handelsnetz"))
            if (pfadModus.wirtschaft || !pfadModus.militaer && !pfadModus.handelsnetz)
                Box(Modifier.matchParentSize().testTag("frachtwege"))
        }
        if (spielDarstellung && eingabeAktiv) KartenHoverEbene(hoverBild, Modifier.matchParentSize())
        SpielbrettRendererOptionen(view, himmel.fensterlicht() > .02f, einfacheGrafik)
        if (wirtschaftsInhalt != null && eingabeAktiv) {
            if (ebenen == null || wirtschaftOffen) {
                WirtschaftsKartenEbene(wirtschaftsInhalt, wirtschaftsAuswahl, overlayFreiraum,
                    wirtschaftsAktionen, beiWirtschaftsAktion, Modifier.matchParentSize(),
                    zeigeAuswahl = ebenen == null)
            }
        }
        if (modell.zeigeWasserFlaeche && spielDarstellung) {
            HimmelsrichtungenEbene(projektionen.himmelsrichtungen, ansichtsGroesse, Modifier.matchParentSize())
        }
        if (anzeigeOrte.isNotEmpty() || karten.isNotEmpty()) {
            GebaeudeAnzeigen(projektionen.anzeigen, overlayFreiraum, grenzen, sichtbar, namen,
                wirtschaftsAktionen, beiWirtschaftsAktion,
                { ort -> kartenKlick[ort]?.invoke() == true },
                { ziel -> katalogZiel = ziel }, Modifier.matchParentSize(),
                filter = kartenFilter, filterKarten = if (wirtschaftOffen) karten else emptyMap(), truppen = truppen)
        }
        BauwerkInfoEbene(
            ziele = sichtbareBauwerkInfos,
            positionen = projektionen.bauwerke,
            ansichtsGroesse = ansichtsGroesse,
            freiraum = overlayFreiraum,
            aufwertbareEcken = aufwertbareEcken,
            aenderbareSeewege = aenderbareSeewege,
            beweglicheTruppen = beweglicheTruppen,
            beiEckgebaeudeAufwerten = beiEckgebaeudeAufwerten,
            beiSeewegRouteAendern = beiSeewegRouteAendern,
            beiTruppenBewegen = beiTruppenBewegen?.let { empfaenger ->
                { ids ->
                    angehefteteBauwerke = emptyList()
                    bauwerkUnterZeiger = null
                    empfaenger(ids)
                }
            },
            beiSchliessen = { angehefteteBauwerke = emptyList(); bauwerkUnterZeiger = null },
            modifier = Modifier.matchParentSize(),
            zeigeStrategie = ebenen?.strategisch != false,
            nurRandliste = infosAmRand,
        )
        if (eingabeAktiv) bauEbene?.Zeichnen(bauPunkte, Modifier.matchParentSize())
        if (entwurf != null) Box(Modifier.matchParentSize().testTag("schienen-vorschau"))
        if (ebenen != null && eingabeAktiv && leiste == null) {
            EigeneKartenleiste(steuerung, Modifier.align(Alignment.BottomCenter).padding(sichererFreiraum)
                .onSizeChanged { eigeneLeistenHoehe = it.height })
        }
    }
    katalogZiel?.let { ziel -> KatalogDialog(startZiel = ziel) { katalogZiel = null } }
    abrechnungsOrt?.let { ort ->
        val titel = abrechnungsOrte[ort]
        if (titel != null) {
            StandortAbrechnungDialog(
                titel = titel,
                zone = abrechnungsStand?.zonen?.firstOrNull { it.standort == ort.position },
                vorschau = wirtschaftsAuswahl.vorschau && wirtschaft?.naechsterProzug != null,
                stand = abrechnungsStand,
                aktionen = wirtschaftsAktionen,
                beiAktion = beiWirtschaftsAktion,
                beiSchliessen = { abrechnungsOrt = null },
                beiGebaeude = if (wirtschaftsModus == WirtschaftsModus.BAHNHOF && wirtschaftsInhalt != null) {
                    { gebaeude ->
                        wirtschaftsAuswahl.modus = WirtschaftsModus.GEBAEUDE
                        wirtschaftsAuswahl.waehle(gebaeude, wirtschaftsInhalt)
                        abrechnungsOrt = null
                    }
                } else null,
            )
        }
    }
}

// Eigene Kompositionsgrenze für Szene und Einblendungen. Andernfalls übersteigt
// die gemeinsame Methode auf Android die zuverlässig nutzbaren DEX-Register.
@Composable
private fun SpielbrettEbenen(modifier: Modifier, inhalt: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize(), content = inhalt)
}

@Composable
internal fun SpielbrettRendererOptionen(view: View, lichtschein: Boolean, einfach: Boolean) {
    // Nach SceneView anwenden, da dessen initiales Profil die Optionen überschreibt.
    LaunchedEffect(view) {
        view.setShadowingEnabled(!einfach)
        if (einfach) view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = false }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false }
    }
    LaunchedEffect(view, lichtschein) {
        view.bloomOptions = view.bloomOptions.apply {
            enabled = lichtschein
            strength = .38f
            levels = 5
            threshold = true
        }
    }
}

@Composable
internal fun rememberGleisplan(geometrie: SpielbrettGeometrie, modell: Spielbrett3DModell): Gleisplan =
    remember(geometrie, modell.kantenObjekte, modell.eckObjekte, modell.auflagen, modell.weitereFrachtpfade) {
        geometrie.gleisplan(modell)
    }

/** Gleiche GLB-Geometrie und feste Materialien dürfen in einem Draw-Aufruf zusammengefasst werden. */
@Composable
internal fun rememberSpielbrettEngine(instancing: Boolean = true) = rememberEngine(engineCreator = { egl ->
    createEngine(egl).apply { isAutomaticInstancingEnabled = instancing }
})


private fun io.github.sceneview.loaders.MaterialLoader.doppelseitigesMaterial(
    farbe: Color,
    rauheit: Float,
): MaterialInstance = createColorInstance(
    color = farbe,
    metallic = 0f,
    roughness = rauheit,
).apply {
    // Das Farbmaterial unterstützt keine doppelseitige Beleuchtung, aber sichtbare Rückseiten.
    setCullingMode(Material.CullingMode.NONE)
}
