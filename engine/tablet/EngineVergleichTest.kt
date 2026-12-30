package de.teutonstudio.zentralbank.spielbrett

import android.content.Intent
import android.content.IntentFilter
import android.graphics.SurfaceTexture
import android.os.*
import android.view.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.MainActivity
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Test
import kotlin.math.*

/** Identischer Instrumentierungstest für die beiden isolierten lasttest-APKs. */
class EngineVergleichTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val args = InstrumentationRegistry.getArguments()
    private val seconds = args.getString("seconds", "36").toInt().coerceIn(5, 120)
    private fun report(s: String) {
        inst.sendStatus(2, Bundle().apply { putString("stream", "\nAB $s\n") })
    }

    private fun sample(start: Long): String {
        val intent = requireNotNull(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        fun extra(key: String) = intent.getIntExtra(key, -1)
        fun value(key: Int) = battery.getLongProperty(key)
        return listOf(
            SystemClock.elapsedRealtime() - start, value(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW),
            value(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE), value(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
            extra(BatteryManager.EXTRA_VOLTAGE), extra(BatteryManager.EXTRA_TEMPERATURE),
            extra(BatteryManager.EXTRA_LEVEL), extra(BatteryManager.EXTRA_PLUGGED),
            power.currentThermalStatus, power.isPowerSaveMode, battery.isCharging,
        ).joinToString(",")
    }

    private fun surfaceStats(action: String) = ParcelFileDescriptor.AutoCloseInputStream(
        inst.uiAutomation.executeShellCommand("dumpsys SurfaceFlinger --timestats $action")
    ).bufferedReader().use { it.readText() }

    private fun View.renderView(globe: Boolean): View? {
        if (globe && this is TextureView && isAvailable) return this
        if (!globe && this is SurfaceView && holder.surface.isValid) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).renderView(globe)?.let { return it }
        return null
    }

    private fun board(): Spielbrett3DModell {
        val hexagon = KartenHexagon(radius = 32)
        val fields = berechneSpielbrettGeometrie(hexagon).dreiecke
        return Spielbrett3DModell(
            hexagon = hexagon,
            auflagen = fields.mapIndexed { i, d ->
                val typ = GelaendeTyp.entries[i % GelaendeTyp.entries.size]
                DreieckAuflage(d.position, DreieckTyp(typ.name, Color.Green,
                    modellAsset = SpielbrettModellAsset.fuerGelaende(typ)))
            },
            feldObjekte = fields.filterIndexed { i, _ -> i % 6 == 0 }.mapIndexed { i, d ->
                val asset = if (i % 2 == 0) SpielbrettModellAsset.fuerBauteil(BauteilTyp.entries[i % BauteilTyp.entries.size])
                    else SpielbrettModellAsset.fuerVorkommen(VorkommensArt.entries[i % VorkommensArt.entries.size])
                FeldObjektAuflage(d.position, SpielObjektTyp("Objekt $i", Color.Red,
                    SpielObjektForm.ABBAUEINHEIT, modellAsset = asset))
            },
        )
    }

    @Test fun vergleich() {
        check(!BuildConfig.DEBUG && BuildConfig.BUILD_TYPE == "lasttest")
        check(context.packageName.endsWith(".abfilament") || context.packageName.endsWith(".abrust"))
        report("app " + context.packageName)
        val globe = KartenRessourcen.vorlage("kugel-erde-60.json").zu3DModell()
            .copy(feldObjekte = emptyList(), eckObjekte = emptyList(), kantenObjekte = emptyList())
        val center = Kugeldreieck(KartenFeld(21, 177, DreieckHaelfte.UNTEN, true)).mitte
        val camera = BetrachtungsTransformationsStatus(center.kugelBlick(BetrachtungsTransformation(neigungGrad=60f), .6f))
        val board = board()
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            activity.onActivity { a ->
                a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                a.window.attributes = a.window.attributes.apply { screenBrightness = .32f }
                a.setContent { Spielbrett3D(globe, Modifier.fillMaxSize(), camera) }
            }
            SystemClock.sleep(7500)
            measure(activity, camera, "globus", true, false)
            measure(activity, camera, "drehen", true, true)
            val focus = BetrachtungsTransformationsStatus(BetrachtungsTransformation())
            activity.onActivity { a ->
                a.setContent { androidx.compose.runtime.key("brett") {
                    Spielbrett3D(board, Modifier.fillMaxSize(), focus)
                } }
            }
            SystemClock.sleep(9000)
            measure(activity, focus, "brett", false, true)
        }
    }

    private fun measure(activity: ActivityScenario<MainActivity>, camera: BetrachtungsTransformationsStatus,
                        phase: String, globe: Boolean, move: Boolean) {
        lateinit var view: View
        var previous: TextureView.SurfaceTextureListener? = null
        val frames = ArrayList<Long>(seconds*120)
        var lastStamp = Long.MIN_VALUE
        var hz = 0f
        var changed = false
        val startPose = camera.transformation
        var down = 0L
        var active = true
        var focused = true
        var inputs = 0
        fun touch(action: Int) {
            val t = SystemClock.uptimeMillis()
            val x = view.width * .5f + sin((t-down) * PI / 2000).toFloat() * min(view.width,view.height) * .10f
            val e = MotionEvent.obtain(down, t, action, x, view.height * .5f, 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            try { view.rootView.dispatchTouchEvent(e) } finally { e.recycle() }
        }
        val swipe = object : Runnable {
            override fun run() {
                if (!active) return
                if (!view.hasWindowFocus()) focused = false
                touch(MotionEvent.ACTION_MOVE)
                inputs++
                changed = changed || camera.transformation != startPose
                view.postDelayed(this, 16)
            }
        }
        activity.onActivity { a ->
            view = requireNotNull(a.window.decorView.renderView(globe))
            check(view.isShown && view.hasWindowFocus())
            hz = view.display.refreshRate
            if (move) {
                down = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN)
                view.post(swipe)
            }
        }
        SystemClock.sleep(3500)
        if (!globe) surfaceStats("-enable")
        val samples = mutableListOf<String>()
        val cpu = Process.getElapsedCpuTime()
        val start = SystemClock.elapsedRealtime()
        var duration = 0L
        var cpuTime = 0L
        var stats = ""
        try {
            activity.onActivity {
                val texture = view as? TextureView ?: return@onActivity
                val original = requireNotNull(texture.surfaceTextureListener)
                previous = original
                texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener by original {
                    override fun onSurfaceTextureUpdated(s: SurfaceTexture) {
                        original.onSurfaceTextureUpdated(s)
                        if (lastStamp != s.timestamp) {
                            frames.add(System.nanoTime())
                            lastStamp = s.timestamp
                        }
                        if (!texture.hasWindowFocus()) focused = false
                    }
                }
            }
            for (i in 0..seconds) {
                val wait = start + i * 1000L - SystemClock.elapsedRealtime()
                if (wait > 0) SystemClock.sleep(wait)
                samples += sample(start)
            }
            duration = SystemClock.elapsedRealtime() - start
            cpuTime = Process.getElapsedCpuTime() - cpu
        } finally {
            activity.onActivity {
                active = false
                view.removeCallbacks(swipe)
                if (move) touch(MotionEvent.ACTION_UP)
                previous?.let { (view as TextureView).surfaceTextureListener = it }
                focused = focused && view.hasWindowFocus() && view.isShown
            }
            if (!globe) stats = surfaceStats("-dump -disable")
        }
        report("phase $phase elapsed=$duration cpu=$cpuTime width=${view.width} height=${view.height} hz=$hz focus=$focused moved=$changed inputs=$inputs")
        samples.forEach { report("sample $phase $it") }
        if (globe) {
            check(frames.size > 2)
            val intervals = frames.zipWithNext { a,b -> ((b-a)/1000L).toString() }
            intervals.chunked(160).forEach { report("dt_us $phase " + it.joinToString(",")) }
        } else {
            val layer = stats.split("layerName = ").drop(1).firstOrNull {
                it.substringBefore('\n').contains("SurfaceView[${context.packageName}/")
            }
            checkNotNull(layer) { "Keine SurfaceFlinger-Statistik für die Brettfläche" }
            val hist = layer.substringAfter("present2present histogram is as below:").trimStart().substringBefore('\n')
            val count = Regex("totalFrames = ([0-9]+)").find(layer)?.groupValues?.get(1)
            val fps = Regex("averageFPS = ([0-9.]+)").find(layer)?.groupValues?.get(1)
            report("surface $phase frames=$count fps=$fps $hist")
        }
        check(focused && (!move || changed))
        report("end $phase")
    }
}
