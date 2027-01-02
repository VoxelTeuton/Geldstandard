package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.MainActivity
import de.teutonstudio.zentralbank.fachlogik.modell.*
import androidx.compose.foundation.layout.fillMaxSize
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class SpielbrettModelleRenderTest {
    @Test
    fun aenderungenUndEntfernenBetreffenNurDieEigeneInstanz() {
        val engine = Engine()
        val asset = Geometry(kind = 2)
        val a = GeometryNode(asset, MaterialInstance(Shader.MODEL))
        val b = GeometryNode(asset, MaterialInstance(Shader.MODEL))
        engine.attach(a, 0)
        engine.attach(b, 0)
        val packet = Packet()
        engine.prepare(0, packet)
        assertEquals(1, packet.add.size)
        assertEquals(2 * GeometryNode.STRIDE, packet.commands.position())
        engine.prepare(1, packet)
        assertEquals(0, packet.commands.position())
        a.tint = Color.Red
        a.turret = 45f
        a.position = Position(3f, 4f, 5f)
        engine.changed(a)
        engine.prepare(2, packet)
        assertEquals(GeometryNode.STRIDE, packet.commands.position())
        assertEquals(a.id, packet.commands.getInt(0))
        assertEquals(45f, packet.commands.getFloat(28))
        assertEquals(1f, packet.commands.getFloat(64))
        assertEquals(0f, packet.commands.getFloat(68))
        engine.detach(a)
        engine.prepare(3, packet)
        assertTrue(packet.remove.isEmpty())
        assertEquals(-1, packet.commands.getInt(12))
        engine.detach(b)
        engine.prepare(4, packet)
        assertEquals(listOf(asset.id), packet.remove)
    }

    @Test
    fun alleGlbsRendernMitGetrenntenSpielerfarbenNachDreiSzenenwechseln() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertEquals(SpielbrettModellAsset.entries.size, context.assets.list("spielbrett")!!.size)
        val generation = mutableIntStateOf(0)
        val fertig = AtomicInteger(-1)
        val pool = AtomicReference<SpielbrettModelle>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    key(generation.intValue) {
                        val nummer = generation.intValue
                        val engine = rememberSpielbrettEngine()
                        val loader = remember { ModelLoader(context) }
                        val modelle = remember { SpielbrettModelle(engine.materialLoader) }
                        val kamera = remember { CameraNode().apply {
                            position = Position(0f, 48f, 24f)
                            lookAt(Position(), Direction(y = 1f))
                        } }
                        LaunchedEffect(modelle) { modelle.laden(context, SpielbrettModellAsset.entries.toSet()) }
                        val geladen = SpielbrettModellAsset.entries.all { modelle.verfuegbar(it) }
                        RustScene(androidx.compose.ui.Modifier.fillMaxSize(), engine, loader, kamera, { true }, true,
                            onFrame = { if (geladen) fertig.set(nummer) }) {
                            SpielbrettModellAsset.entries.forEachIndexed { index, asset ->
                                key(asset) {
                                    SpielbrettModellNode(modelle, asset,
                                        position = Position((index % 12 - 6) * 2.7f, 0f, (index / 12 - 5) * 2.7f),
                                        scale = Scale(1.2f), farbe = Color.Red)
                                }
                            }
                            SpielbrettModellNode(modelle, SpielbrettModellAsset.HAUPTBAHNHOF,
                                position = Position(8.1f, 0f, 5.4f), scale = Scale(1.2f), farbe = Color.Blue)
                            SideEffect {
                                if (geladen) {
                                    pool.set(modelle)
                                }
                            }
                        }
                    }
                }
            }
            repeat(3) { nummer ->
                if (nummer > 0) scenario.onActivity { generation.intValue = nummer }
                val ende = SystemClock.uptimeMillis() + 20_000
                while (fertig.get() != nummer && SystemClock.uptimeMillis() < ende) SystemClock.sleep(100)
                assertEquals("Alle Modelle in Szene $nummer", nummer, fertig.get())
                scenario.onActivity { activity ->
                    android.util.Log.i("SpielbrettRenderTest", "Szene $nummer: Native-Heap ${android.os.Debug.getNativeHeapAllocatedSize()}")
                    assertFalse(activity.isFinishing)
                    val modelle = pool.get()
                    assertTrue(SpielbrettModellAsset.entries.all(modelle::verfuegbar))
                    assertEquals(SpielbrettModellAsset.entries.size, modelle.assets.values.toSet().size)
                }
            }
            SystemClock.sleep(700)
            instrumentation.uiAutomation.takeScreenshot()?.let { bild ->
                File(requireNotNull(context.getExternalFilesDir("ui-lasttest")), "spielbrett-modelle.png").outputStream().use {
                    bild.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bild.recycle()
            }
        }
    }

    @Test
    fun grosseKarteMitGelaendeVorkommenUndAnlagenBleibtBedienbar() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val hexagon = KartenHexagon(radius = 12)
        val geometrie = berechneSpielbrettGeometrie(hexagon)
        val typen = GelaendeTyp.entries
        val modell = Spielbrett3DModell(
            hexagon = hexagon,
            auflagen = geometrie.dreiecke.filterIndexed { index, _ -> index % 7 != 0 }.mapIndexed { index, dreieck ->
                DreieckAuflage(dreieck.position, DreieckTyp(typen[index % typen.size].name, Color.Green,
                    modellAsset = SpielbrettModellAsset.fuerGelaende(typen[index % typen.size])))
            },
            kantenObjekte = listOf(
                KantenObjektAuflage(geometrie.dreiecke[0].position.zuKartenFeld().kanten().first(),
                    SpielObjektTyp("Frachtschiff", Color.Red, SpielObjektForm.FRACHTSCHIFF),
                    objektId = "render-schiff",
                    bewegungsRoute = listOf(geometrie.dreiecke[0].position.zuKartenFeld().kanten().first())),
                KantenObjektAuflage(geometrie.dreiecke[4].position.zuKartenFeld().kanten().first(),
                    SpielObjektTyp("Schiene", Color.Red, SpielObjektForm.SCHIENE)),
            ),
            feldObjekte = BauteilTyp.entries.mapIndexed { index, bauteil ->
                FeldObjektAuflage(geometrie.dreiecke[index * 7 + 1].position,
                    SpielObjektTyp(bauteil.name, Color.Red, SpielObjektForm.ABBAUEINHEIT,
                        modellAsset = SpielbrettModellAsset.fuerBauteil(bauteil)))
            } + VorkommensArt.entries.mapIndexed { index, art ->
                FeldObjektAuflage(geometrie.dreiecke[index * 7 + 1].position,
                    SpielObjektTyp(art.name, Color.Gray, SpielObjektForm.MARKIERUNG,
                        modellAsset = SpielbrettModellAsset.fuerVorkommen(art)))
            },
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { Spielbrett3D(modell) } }
            SystemClock.sleep(5_000)
            scenario.onActivity { assertFalse(it.isFinishing) }
            instrumentation.uiAutomation.takeScreenshot()?.let { bild ->
                File(instrumentation.targetContext.cacheDir, "spielbrett-grosse-karte.png").outputStream().use {
                    bild.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bild.recycle()
            }
        }
    }
}
