package de.teutonstudio.zentralbank.spielbrett

import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ActivityScenario
import de.teutonstudio.zentralbank.MainActivity
import de.teutonstudio.zentralbank.grafik.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class BrettPufferTest {
    private fun View.flaeche(): SurfaceView? {
        if (this is SurfaceView && holder.surface.isValid) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).flaeche()?.let { return it }
        return null
    }

    @Test fun schnelleGesteBelaesstKameraImLayoutUndStelltPufferWiederHer() {
        val kamera = CameraNode()
        val bereit = CountDownLatch(1)
        ActivityScenario.launch(MainActivity::class.java).use { szene ->
            szene.onActivity { a ->
                a.setContent {
                    val engine = remember { Engine() }
                    val loader = remember { ModelLoader(a) }
                    RustScene(Modifier.fillMaxSize(), engine, loader, kamera, { true }, false,
                        dragRate = DragRate.BOARD, onTouchEvent = { true }, onFrame = { bereit.countDown() }) {
                        CubeNode(Size(2f), MaterialInstance(Shader.LIT, Color.Red))
                    }
                }
            }
            assertTrue(bereit.await(10, TimeUnit.SECONDS))
            lateinit var view: SurfaceView
            var mobil = false
            var layout = IntSize.Zero
            szene.onActivity { a ->
                view = requireNotNull(a.window.decorView.flaeche())
                val pm = a.getSystemService(PowerManager::class.java)
                mobil = !a.getSystemService(BatteryManager::class.java).isCharging &&
                    !pm.isPowerSaveMode && pm.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE &&
                    view.display.refreshRate.roundToInt() in 61..120
                layout = IntSize(view.width, view.height)
            }
            val klein = boardBuffer(layout, PowerProfile.MOBILE, true)
            assumeTrue("Großes Display mit hoher Bildrate im Akkubetrieb erforderlich", mobil && klein != layout)
            var start = 0L
            fun finger(aktion: Int, x: Float) {
                val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), aktion, x, 200f, 0)
                try { view.dispatchTouchEvent(e) } finally { e.recycle() }
            }
            fun warteAuf(ziel: IntSize, bewegen: Boolean) {
                var passt = false
                repeat(100) { i ->
                    SystemClock.sleep(16)
                    szene.onActivity {
                        if (bewegen) finger(MotionEvent.ACTION_MOVE, 201f + i)
                        val puffer = view.holder.surfaceFrame
                        assertEquals(layout, kamera.viewport)
                        passt = IntSize(puffer.width(), puffer.height()) == ziel
                    }
                    if (passt) return
                }
                fail("Puffergröße $ziel nicht erreicht")
            }
            for (ende in listOf(MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)) {
                szene.onActivity {
                    start = SystemClock.uptimeMillis()
                    finger(MotionEvent.ACTION_DOWN, 200f)
                }
                warteAuf(klein, true)
                szene.onActivity { finger(ende, 300f) }
                warteAuf(layout, false)
            }
        }
    }
}
