package de.teutonstudio.zentralbank.spielbrett

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.*
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.Lifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import androidx.compose.ui.unit.IntSize
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.spielui.LocalSpielleisten
import de.teutonstudio.zentralbank.spielui.Spielebene
import de.teutonstudio.zentralbank.spielui.Spielleisten
import de.teutonstudio.zentralbank.spielui.SpielVollbildDialog
import de.teutonstudio.zentralbank.spielui.rememberSpielseiten
import java.io.File
import kotlin.math.*
import org.junit.Test

/** Echte TextureView, unveränderte Spiel-APK, keine gespeicherte Partie erforderlich. */
class GlobusTabletTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val feld = KartenFeld(21,177,DreieckHaelfte.UNTEN,true)
    private val mitte = Kugeldreieck(feld).mitte
    private fun blick(zoom: Float, neigung: Float = 60f, azimut: Float = 0f) =
        mitte.kugelBlick(BetrachtungsTransformation(neigungGrad=neigung, azimutGrad=azimut), zoom)
    private val status = BetrachtungsTransformationsStatus(blick(.6f))
    private lateinit var szene: TextureView
    private fun datei(name: String) = File(inst.targetContext.filesDir, "globus-$name")
    private fun View.textur(): TextureView? = when (this) {
        is TextureView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).textur() }
        else -> null
    }

    @Test fun globusZoomtNachAppWechselAuchOhneSperrbildschirm() {
        // Ohne Wege und Figuren kann nur der Planet selbst die Bildfläche vergrößern.
        val karte=KartenRessourcen.vorlage("kugel-erde-60.json").zu3DModell()
            .copy(feldObjekte=emptyList(),eckObjekte=emptyList(),kantenObjekte=emptyList())
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { Spielbrett3D(karte,Modifier.fillMaxSize(),status) }
            }
            // In der transparenten TextureView die Bedeckung messen. Der Sternenhimmel
            // liegt dahinter und gehört nicht zu diesem Bild.
            fun warteAufGlobus(nah: Boolean) {
                val ende=SystemClock.elapsedRealtime()+15000
                var anteil=0f
                do {
                    SystemClock.sleep(120)
                    scenario.onActivity { activity ->
                        val view=activity.window.decorView.textur() ?: return@onActivity
                        if (!view.isAvailable || !view.isShown) return@onActivity
                        val bild=view.getBitmap(96,96) ?: return@onActivity
                        val pixel=IntArray(96*96)
                        bild.getPixels(pixel,0,96,0,0,96,96)
                        bild.recycle()
                        anteil=pixel.count { (it ushr 24)>128 }.toFloat()/pixel.size
                        szene=view
                    }
                    if (if (nah) anteil>.85f else anteil in .04f.. .45f) return
                } while (SystemClock.elapsedRealtime()<ende)
                error("Globusfläche nach App-Wechsel (nah=$nah): $anteil")
            }
            for (pause in listOf(Lifecycle.State.STARTED,Lifecycle.State.CREATED,null)) {
                val vorher=blick(.6f,55f,32f)
                scenario.onActivity { status.setze(vorher) }
                warteAufGlobus(false)
                if (pause!=null) {
                    scenario.moveToState(pause)
                    scenario.moveToState(Lifecycle.State.RESUMED)
                } else {
                    appWechsel(scenario)
                }
                warteAufGlobus(false)
                scenario.onActivity { check(status.transformation==vorher) }
                pruefeDrehung()
                zoomen(true)
                warteAufGlobus(true)
                scenario.onActivity { check(status.zoom>4f) }
            }
        }
    }

    private fun appWechsel(scenario: ActivityScenario<ComponentActivity>) {
        val automation=inst.uiAutomation
        check(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME))
        val ende=SystemClock.elapsedRealtime()+5000
        while (scenario.state!=Lifecycle.State.CREATED && SystemClock.elapsedRealtime()<ende)
            SystemClock.sleep(80)
        check(scenario.state==Lifecycle.State.CREATED)
        val ziel=inst.targetContext.packageName+"/"+ComponentActivity::class.java.name
        automation.executeShellCommand("am start -W --activity-single-top -n $ziel").use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { r -> r.readText() }
        }
        check(scenario.state==Lifecycle.State.RESUMED)
    }

    @Test fun nahansichtMitHandelswegBleibtNachAppWechselDrehbar() {
        val welt=KartenRessourcen.vorlage("kugel-erde-60.json").alsSpielkarte()
        val ich=SpielerId("A")
        val markt=Bau(1,ich,BauteilTyp.BAHNHOF,ecke=feld.ecken().first())
        val ritter=Truppe(2,ich,Fahrzeug.RITTER,feld.ecken()[1])
        val k=Kapitelstand(bauten=listOf(markt),truppen=listOf(ritter),reiche=mapOf(ich to Reich()),
            fahrten=listOf(Fahrt(1,2,Fahrzeug.KUTSCHE,fahrzeugNr=1)))
        val modell=SpielZustand(spieler=listOf(Spieler(ich,"Alexander")),karte=welt,kapitel=k).kapitelbrett()
        check(modell.kantenObjekte.any { it.istKapitelFahrt })
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                status.setze(blick(3.38f,38f,359f))
                activity.setContent {
                    NavHost(rememberNavController(),"spiel") {
                        composable("spiel") {
                            Spielbrett3D(modell,Modifier.fillMaxSize(),status,spielDarstellung=true,
                                zeigeAnsichtsmodi=true,spielernamen=mapOf(ich.wert to "Alexander"))
                        }
                    }
                }
            }
            SystemClock.sleep(3500)
            repeat(2) {
                val vorher=status.transformation
                appWechsel(scenario)
                SystemClock.sleep(1200)
                scenario.onActivity {
                    szene=requireNotNull(it.window.decorView.textur())
                    check(szene.isAvailable && szene.isShown && status.transformation==vorher)
                }
                pruefeDrehung()
                scenario.onActivity { check(status.transformation!=vorher) }
            }
        }
    }

    private fun pruefeDrehung() {
        // Nur den mittleren Ausschnitt des Planeten vergleichen, ohne transparente Ränder.
        fun ausschnitt(): IntArray {
            val pixel=IntArray(64*64)
            inst.runOnMainSync {
                val bild=requireNotNull(szene.getBitmap(256,256))
                bild.getPixels(pixel,0,64,96,96,64,64)
                bild.recycle()
            }
            return pixel
        }
        val vorher=ausschnitt()
        inst.runOnMainSync {
            val start=SystemClock.uptimeMillis()
            fun finger(aktion: Int,x: Float) {
                val event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),aktion,x,szene.height/2f,0)
                try { szene.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            finger(MotionEvent.ACTION_DOWN,szene.width*.5f)
            finger(MotionEvent.ACTION_MOVE,szene.width*.75f)
            finger(MotionEvent.ACTION_UP,szene.width*.75f)
        }
        val ende=SystemClock.elapsedRealtime()+5000
        do {
            SystemClock.sleep(100)
            val danach=ausschnitt()
            val bewegt=vorher.indices.count { i ->
                abs(android.graphics.Color.red(vorher[i])-android.graphics.Color.red(danach[i]))>24
            }
            if (bewegt>vorher.size/10) return
        } while (SystemClock.elapsedRealtime()<ende)
        error("Der Planet bewegt sich nach dem Ziehen nicht")
    }

    @Test fun ruhenderGlobusSpartBilderUndBleibtNachVorschaupauseBedienbar() {
        val karte = KartenRessourcen.vorlage("kugel-erde-60.json").zu3DModell()
            .copy(feldObjekte = emptyList(), eckObjekte = emptyList(), kantenObjekte = emptyList())
        val aktiv = mutableStateOf(true)
        val dialog = mutableStateOf(false)
        val ebene = Spielebene()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val leisten = Spielleisten({}, {}, rememberSpielseiten(null), ebene)
                    CompositionLocalProvider(LocalSpielleisten provides leisten) {
                        Spielbrett3D(karte, Modifier.fillMaxSize(), status, vorschauAktiv = aktiv)
                        if (dialog.value) SpielVollbildDialog("Handel", { dialog.value = false }, hauptseite = true) {}
                    }
                }
            }
            SystemClock.sleep(5000)
            scenario.onActivity { szene = requireNotNull(it.window.decorView.textur()) }

            // Nur tatsächlich wechselnde Texturen zählen, keine UI-Callbacks.
            fun messe(phase: String, dauerMillis: Long, ruhe: Boolean = false): Double {
                val messung = ZoomMessung()
                inst.runOnMainSync { Choreographer.getInstance().postFrameCallback(messung) }
                try {
                    SystemClock.sleep(dauerMillis)
                } finally {
                    inst.runOnMainSync { Choreographer.getInstance().removeFrameCallback(messung) }
                }
                val bilder = messung.bilder
                check(bilder.size > 1)
                val wechsel = bilder.zipWithNext().count { (a, b) -> a.textur != b.textur }
                val rate = wechsel * 1e9 / (bilder.last().zeit - bilder.first().zeit)
                android.util.Log.i("UI_LASTTEST", "Globus $phase Wechsel/s=$rate Hz=${bilder.first().hz}")
                if (ruhe && bilder.all { it.hz.roundToInt() in setOf(60, 90, 120) }) {
                    check(rate <= 32.0) { "Zu viele Texturwechsel in Ruhe: $rate/s" }
                }
                return rate
            }
            val ruhe = messe("Ruhe", 2000, ruhe = true)
            pruefeDrehung()
            val nachEingabe = messe("nach Eingabe", 900)
            scenario.onActivity { dialog.value = true }
            SystemClock.sleep(800)
            scenario.onActivity { check(ebene.kinder == 1) }
            val verdeckt = messe("Vollbild", 600)
            scenario.onActivity {
                aktiv.value = false
                dialog.value = false
            }
            SystemClock.sleep(500)
            val pause = messe("Pause", 600)
            scenario.onActivity { aktiv.value = true }
            SystemClock.sleep(300)
            pruefeDrehung()
            check(ruhe > 0 && nachEingabe > 0)
            check(verdeckt == 0.0 && pause == 0.0) { "Verdeckter Globus zeichnet weiter: $verdeckt / $pause" }
        }
    }

    @Test fun kantenUndDetailwechsel() {
        val karte = KartenRessourcen.vorlage("kugel-erde-60.json").zu3DModell()
        val land = karte.auflagen.filter { it.ebene == AuflagenEbene.LAND }.map { it.position.zuKartenFeld() }.toSet()
        val typ = SpielObjektTyp("Kutsche", Color.Magenta, SpielObjektForm.ABBAUEINHEIT,
            modellAsset = SpielbrettModellAsset.KUTSCHE)
        val ecken = feld.ecken()
        val nachbarn = ecken.associateWith { e ->
            benachbarteEcken(e).filter { n ->
                n !in ecken && angrenzendeFelder(KartenKante.zwischen(e,n)).any(land::contains)
            }
        }
        // Drei durchgehende Routen mit jeweils zwei Abzweigungen auf der Testkarte.
        val routen = ecken.mapIndexed { i, a ->
            val b = ecken[(i+1)%3]
            val start = nachbarn.getValue(a).first()
            val ziel = nachbarn.getValue(b).last()
            val weg = listOf(start,a,b,ziel).zipWithNext { x,y -> KartenKante.zwischen(x,y) }
            KantenObjektAuflage(weg[1],typ,bewegungsRoute=weg,routenStart=start)
        }
        val kanten = routen.flatMap { it.bewegungsRoute }.distinct()
        val mitPfad = karte.copy(kantenObjekte=routen)
        val modell = mutableStateOf(mitPfad)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContent { Spielbrett3D(modell.value, Modifier.fillMaxSize(), status) }
            }
            SystemClock.sleep(5000)
            scenario.onActivity { activity ->
                szene = requireNotNull(activity.window.decorView.textur())
                check(szene.isAvailable && szene.isShown && szene.hasWindowFocus())
            }
            messen(kanten) { modell.value = karte }
        }
    }

    private fun aufnahme(): Bitmap {
        lateinit var bild: Bitmap
        inst.runOnMainSync { bild = requireNotNull(szene.bitmap) }
        return bild
    }

    private fun messen(kanten: List<KartenKante>, ohnePfad: () -> Unit) {
        val log = datei("messung.csv")
        log.writeText("lauf,frameNs,textureNs,zoom,hz\n")
        repeat(2) { lauf ->
            for (ein in listOf(true,false)) {
                val name = if (ein) "ein" else "aus"
                val messung = ZoomMessung()
                inst.runOnMainSync { Choreographer.getInstance().postFrameCallback(messung) }
                zoomen(ein)
                inst.runOnMainSync { Choreographer.getInstance().removeFrameCallback(messung) }
                log.appendText(messung.bilder.joinToString("") {
                    "${lauf+1}-$name,${it.zeit},${it.textur},${it.zoom},${it.hz}\n"
                })
                check(messung.bilder.map { it.textur }.distinct().size > 10) {
                    "Keine laufende Szene: ${messung.bilder.size} Frames, ${messung.bilder.lastOrNull()}"
                }
                check(messung.bilder.maxOf { it.zoom } > 4f && messung.bilder.minOf { it.zoom } < 1f) {
                    "Geste unvollständig: ${messung.bilder.first()} – ${messung.bilder.last()}"
                }
                SystemClock.sleep(800)
            }
        }
        val protokoll = datei("kanten.csv")
        protokoll.writeText("zoom,neigung,azimut,kante,anteil,x,y,versatzPx\n")
        for (pose in listOf(blick(5f,90f),blick(10f,55f,32f),blick(16f,70f,91f))) {
            inst.runOnMainSync { status.setze(pose) }
            SystemClock.sleep(2000)
            val bild = aufnahme()
            val kamera = Kugelkamera(status.transformation,IntSize(bild.width,bild.height),Kugelnetz.R60)
            for ((i,k) in kanten.withIndex()) {
                val a = requireNotNull(kamera.randpixel(Kugelnetz.punkt(k.anfang),false))
                val b = requireNotNull(kamera.randpixel(Kugelnetz.punkt(k.ende),false))
                val normal = Offset(a.y-b.y,b.x-a.x)/(b-a).getDistance()
                for (t in listOf(.25f,.5f,.75f)) {
                    val p = a+(b-a)*t
                    if (p.x !in 18f..bild.width-18f || p.y !in 18f..bild.height-18f) continue
                    val versatz = bild.pfadmitte(p,normal)
                    protokoll.appendText("${pose.zoom},${pose.neigungGrad},${pose.azimutGrad},$i,$t,${p.x},${p.y},$versatz\n")
                }
            }
            bild.sichern("pfad-${pose.zoom.toInt()}")
        }
        inst.runOnMainSync { ohnePfad() }
        SystemClock.sleep(1600)
        aufnahme().sichern("referenz")
        val abstaende = protokoll.readLines().drop(1).map { abs(it.substringAfterLast(',').toDouble()) }
        check(abstaende.size > 30 && abstaende.all { it < 1 }) {
            "Pfad weicht um bis zu ${abstaende.maxOrNull()} px ab"
        }
    }

    private fun Bitmap.sichern(name: String) {
        datei("$name.jpg").outputStream().use { compress(Bitmap.CompressFormat.JPEG,96,it) }
        recycle()
    }

    // Farbgewichteter Schwerpunkt senkrecht zur Kante vor der Bildkompression.
    private fun Bitmap.pfadmitte(p: Offset, n: Offset): Double {
        var summe = 0.0
        var gewicht = 0.0
        for (y in p.y.toInt()-16..p.y.toInt()+16) for (x in p.x.toInt()-16..p.x.toInt()+16) {
            val dx = x+.5-p.x
            val dy = y+.5-p.y
            if (abs(dx*n.y-dy*n.x)>5) continue
            val farbe = getPixel(x,y)
            val w = min(android.graphics.Color.red(farbe),android.graphics.Color.blue(farbe)) -
                android.graphics.Color.green(farbe) - 65
            if (w>0) {
                summe += w*(dx*n.x+dy*n.y)
                gewicht += w
            }
        }
        return summe/gewicht
    }

    private data class Bild(val zeit: Long, val textur: Long, val zoom: Float, val hz: Float)
    private inner class ZoomMessung : Choreographer.FrameCallback {
        val bilder = ArrayList<Bild>(500)
        override fun doFrame(frameTimeNanos: Long) {
            bilder.add(Bild(frameTimeNanos,szene.surfaceTexture!!.timestamp,status.zoom,szene.display.refreshRate))
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun zoomen(ein: Boolean) {
        val ort = IntArray(2)
        inst.runOnMainSync { szene.getLocationOnScreen(ort) }
        val finger = Array(2) { i -> MotionEvent.PointerProperties().apply {
            id = i
            toolType = MotionEvent.TOOL_TYPE_FINGER
        } }
        val automation = inst.uiAutomation
        val start = SystemClock.uptimeMillis()
        fun sende(aktion: Int, anzahl: Int, t: Float) {
            val r = min(szene.width,szene.height)*.024f*16f.pow(if (ein) t else 1f-t)
            val punkte = Array(anzahl) { i -> MotionEvent.PointerCoords().apply {
                x = ort[0]+szene.width*.5f+if (i==0) -r else r
                y = ort[1]+szene.height*.5f
                pressure = 1f
                size = 1f
            } }
            val event = MotionEvent.obtain(start,SystemClock.uptimeMillis(),aktion,anzahl,finger,punkte,
                0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
            try { check(automation.injectInputEvent(event,false)) } finally { event.recycle() }
        }
        val zweiter = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        sende(MotionEvent.ACTION_DOWN,1,0f)
        sende(MotionEvent.ACTION_POINTER_DOWN or zweiter,2,0f)
        do {
            SystemClock.sleep(8)
            val t = ((SystemClock.uptimeMillis()-start)/3000f).coerceAtMost(1f)
            sende(MotionEvent.ACTION_MOVE,2,t)
        } while (t<1f)
        sende(MotionEvent.ACTION_POINTER_UP or zweiter,2,1f)
        sende(MotionEvent.ACTION_UP,1,1f)
    }
}
