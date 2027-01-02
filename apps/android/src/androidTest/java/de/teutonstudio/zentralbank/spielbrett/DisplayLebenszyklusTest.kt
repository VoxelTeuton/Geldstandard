package de.teutonstudio.zentralbank.spielbrett

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import de.teutonstudio.zentralbank.MainActivity
import de.teutonstudio.zentralbank.grafik.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DisplayLebenszyklusTest {
    @Test fun ausstehendeDisplayUpdatesNachSzenenabbauGreifenNichtAufRendererZu() {
        val generation = mutableIntStateOf(0)
        val events = List(8) { CountDownLatch(1) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val g = generation.intValue
                    key(g) {
                        val engine = remember { Engine() }
                        val camera = remember { CameraNode() }
                        val loader = remember { ModelLoader(activity) }
                        RustScene(Modifier.fillMaxSize(),engine,loader,camera,{ true },g%2 == 0,
                            onFrame = { events[g].countDown() }) {
                            CubeNode(Size(2f),MaterialInstance(Shader.LIT,Color.Red))
                        }
                    }
                }
            }
            events.forEachIndexed { index, event ->
                scenario.onActivity { generation.intValue = index }
                assertTrue(event.await(10,TimeUnit.SECONDS))
                if (index == 3) {
                    scenario.moveToState(Lifecycle.State.CREATED)
                    scenario.moveToState(Lifecycle.State.RESUMED)
                }
            }
            scenario.onActivity { assertFalse(it.isFinishing) }
        }
    }
}
