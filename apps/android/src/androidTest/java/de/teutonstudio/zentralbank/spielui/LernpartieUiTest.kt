package de.teutonstudio.zentralbank.spielui

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.lifecycle.ViewModelProvider
import de.teutonstudio.zentralbank.datenbank.GameViewModel
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.MainActivity
import org.junit.Test
import java.io.File

class LernpartieUiTest {
    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun warte(text: String): Rect {
        val frist = SystemClock.uptimeMillis() + 15_000
        fun suche(k: AccessibilityNodeInfo?): Rect? {
            if (k == null || !k.refresh()) return null
            if (k.isEnabled && k.isVisibleToUser && (k.text?.toString() == text || k.contentDescription?.toString() == text)) {
                val r = Rect().also(k::getBoundsInScreen)
                if (!r.isEmpty) return r
            }
            for (i in 0 until k.childCount) suche(k.getChild(i))?.let { return it }
            return null
        }
        while (SystemClock.uptimeMillis() < frist) {
            suche(automation.rootInActiveWindow)?.let { return it }
            SystemClock.sleep(80)
        }
        bild("fehler")
        error("Anzeige fehlt: $text")
    }

    private fun tippe(text: String) {
        val r = warte(text)
        val start = SystemClock.uptimeMillis()
        for (art in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), art, r.exactCenterX(), r.exactCenterY(), 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            try { check(automation.injectInputEvent(e, true)) } finally { e.recycle() }
        }
        SystemClock.sleep(if (text == "Spiel lernen") 900 else 150)
    }

    private fun bild(name: String) {
        if (InstrumentationRegistry.getArguments().getString("bilder") != "true") return
        val test = InstrumentationRegistry.getInstrumentation()
        Thread.sleep(800)
        val foto = test.uiAutomation.takeScreenshot() ?: return
        File(test.targetContext.filesDir, "lotsenbucht-$name.png").outputStream().use {
            foto.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        foto.recycle()
    }

    // Im linken Bildbereich steht nur die unbewegte Bank. Ohne Kamerafahrt bleibt sie gleich.
    private fun bankansicht(): List<Int> {
        SystemClock.sleep(450)
        val foto = checkNotNull(automation.takeScreenshot())
        try {
            val breite = if (foto.width > foto.height) foto.width * 2 / 3 else foto.width
            val hoehe = if (foto.width > foto.height) foto.height else foto.height * 43 / 100
            return buildList {
                for (y in hoehe * 2 / 5 until hoehe * 7 / 10 step 10) {
                    for (x in breite / 10 until breite / 4 step 10) add(foto.getPixel(x, y))
                }
            }
        } finally {
            foto.recycle()
        }
    }

    // Filament variiert auch an unbewegten Flächen die letzten Farbstufen (Dithering).
    private fun geaendertePixel(a: List<Int>, b: List<Int>) = a.indices.count { i ->
        abs(Color.red(a[i]) - Color.red(b[i])) > 4 ||
            abs(Color.green(a[i]) - Color.green(b[i])) > 4 ||
            abs(Color.blue(a[i]) - Color.blue(b[i])) > 4
    }

    private fun zweiFinger(feld: Rect, von: Float, bis: Float, schieben: Float = 0f) {
        val start = SystemClock.uptimeMillis()
        val finger = Array(2) { i -> MotionEvent.PointerProperties().apply {
            id = i
            toolType = MotionEvent.TOOL_TYPE_FINGER
        } }
        fun sende(art: Int, anzahl: Int, t: Float) {
            val radius = von + (bis - von) * t
            val punkte = Array(anzahl) { i -> MotionEvent.PointerCoords().apply {
                x = feld.left + feld.width() * (.516f + (if (i == 0) -radius else radius) + schieben * t)
                y = feld.top + feld.height() * .643f
                pressure = 1f
                size = 1f
            } }
            val e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), art, anzahl, finger, punkte,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            try { check(automation.injectInputEvent(e, true)) } finally { e.recycle() }
        }
        val index = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        sende(MotionEvent.ACTION_DOWN, 1, 0f)
        sende(MotionEvent.ACTION_POINTER_DOWN or index, 2, 0f)
        for (i in 1..12) {
            SystemClock.sleep(16)
            sende(MotionEvent.ACTION_MOVE, 2, i / 12f)
        }
        sende(MotionEvent.ACTION_POINTER_UP or index, 2, 1f)
        sende(MotionEvent.ACTION_UP, 1, 1f)
    }

    private val bankmodell = "Drucker an der Zentralbank und Bankier mit Anleihe vor der Geschäftsbank"

    private fun pruefeAnimation(name: String) {
        bild(name)
        val feld = warte(bankmodell)
        fun aufnahme(): List<Int> {
            val foto = checkNotNull(automation.takeScreenshot())
            try {
                return buildList {
                    for (y in feld.top + feld.height() / 3 until feld.bottom - feld.height() / 10 step 3) {
                        for (x in feld.centerX() - feld.width() / 6 until feld.centerX() + feld.width() / 6 step 3) {
                            add(foto.getPixel(x, y))
                        }
                    }
                }
            } finally { foto.recycle() }
        }
        val vorher = aufnahme()
        val bewegung = listOf(310L, 430L, 500L).map { pause ->
            SystemClock.sleep(pause)
            geaendertePixel(vorher, aufnahme())
        }
        android.util.Log.i("BankAnimation", "$name: $feld, Pixeländerungen $bewegung")
        if (bewegung.count { it > 30 } < 2) bild("$name-still")
        check(bewegung.count { it > 30 } >= 2) { "$name: $feld, Pixeländerungen $bewegung" }
    }

    private fun ActivityScenario<MainActivity>.formatwechsel(name: String) {
        val fenster = Rect().also(automation.rootInActiveWindow::getBoundsInScreen)
        val quer = fenster.width() > fenster.height()
        onActivity { it.requestedOrientation = if (quer) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        SystemClock.sleep(1800)
        val neu = Rect().also(automation.rootInActiveWindow::getBoundsInScreen)
        check((neu.width() > neu.height()) != quer) { "Ausrichtung ist unverändert: $neu" }
        pruefeAnimation(name)
    }

    @Test fun tutorialAnimationNachFormatwechsel() = ActivityScenario.launch(MainActivity::class.java).use {
        tippe("Spiel lernen")
        tippe("Optionen")
        tippe("Anleihen in 3D")
        zweiFinger(warte(bankmodell), .12f, .22f)
        warte("Zur Vorderansicht")
        it.formatwechsel("lernen-gedreht")
        warte("Zur Vorderansicht")
        it.formatwechsel("lernen-zurueck")
        tippe("Zur Vorderansicht")
    }

    @Test fun bankenszeneAmEndeBeiderRegelbuchartikel() = ActivityScenario.launch(MainActivity::class.java).use {
        it.onActivity { activity ->
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        tippe("Bücher")
        for (titel in listOf("Zentralbank", "Geschäftsbank")) {
            tippe(titel)
            SystemClock.sleep(600)
            val fenster = Rect().also(automation.rootInActiveWindow::getBoundsInScreen)
            fun blaettern(k: AccessibilityNodeInfo?): Boolean {
                if (k == null || !k.isVisibleToUser) return false
                val r = Rect().also(k::getBoundsInScreen)
                if (k.isScrollable && r.width() > fenster.width() / 2 && r.height() > fenster.height() / 2 &&
                    k.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true
                return (0 until k.childCount).any { blaettern(k.getChild(it)) }
            }
            var schritte = 0
            while (schritte++ < 8 && blaettern(automation.rootInActiveWindow)) SystemClock.sleep(550)
            warte(bankmodell)
            warte("Geld gegen Anleihe")
            val name = if (titel == "Zentralbank") "buch-zentralbank" else "buch-geschaeftsbank"
            pruefeAnimation(name)
            it.formatwechsel("$name-gedreht")
            it.formatwechsel("$name-zurueck")
            zweiFinger(warte(bankmodell), .08f, .29f)
            tippe("Zur Vorderansicht")
            warte("Vorderansicht")
        }
    }

    @Test fun bankenszeneDrehen() = ActivityScenario.launch(MainActivity::class.java).use {
        tippe("Spiel lernen")
        tippe("Optionen")
        tippe("Anleihen in 3D")
        warte("Vorderansicht")
        bild("presse")
        bild("schein")
        val vorher = bankansicht()
        val feld = warte(bankmodell)
        zweiFinger(feld, .064f, .32f)
        warte("Zur Vorderansicht")
        bild("nah")
        val zoom = bankansicht()
        check(geaendertePixel(vorher, zoom) > vorher.size / 3)
        zweiFinger(feld, .12f, .12f, -.23f)
        bild("verschoben")
        zweiFinger(feld, .34f, .05f)
        warte("Vorderansicht")
        bild("zurueck")
        val zurueck = bankansicht()
        check(geaendertePixel(vorher, zurueck) < vorher.size / 20)
        zweiFinger(feld, .05f, .34f)
        tippe("Zur Vorderansicht")
        warte("Vorderansicht")
        check(geaendertePixel(vorher, bankansicht()) < vorher.size / 20)
        val yMitte = feld.centerY()
        automation.executeShellCommand("input swipe ${feld.left + feld.width()/10} $yMitte ${feld.right - feld.width()/8} $yMitte 650").let {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() }
        }
        bild("rueckseite")
        tippe("Zur Vorderansicht")
        val rahmen = Rect().also(automation.rootInActiveWindow::getBoundsInScreen)
        val x = rahmen.width() / 4
        val y = rahmen.height() / 2
        fun schwenken(richtung: Int) {
            automation.executeShellCommand("input swipe $x $y ${x + richtung * x / 2} ${y - y / 6} 500").let {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() }
            }
            warte("Zur Vorderansicht")
        }
        schwenken(1)
        bild("gedreht")
        val nachher = bankansicht()
        check(geaendertePixel(vorher, nachher) > vorher.size / 12) {
            "Die Wischgeste hat den Blick auf die Bank nicht verändert."
        }
        tippe("Zur Vorderansicht")
        warte("Vorderansicht")
        schwenken(-1)
        bild("zentralbank")
        tippe("Draufsicht")
        bild("oben")
        tippe("Zur Vorderansicht")
        warte("Vorderansicht")
        bild("anleihe")
        tippe("Zur Karte")
        warte("Ort zeigen")
        Unit
    }

    @Test fun beideWegeAbHauptmenue() = ActivityScenario.launch(MainActivity::class.java).use {
        it.onActivity { activity ->
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        tippe("Spiel lernen")
        tippe("Ort zeigen")
        tippe("Warum?")
        bild("start")
        listOf("Hauptbahnhof setzen", "4 Schienen zum Westkai", "5 Schienen zum Pass",
            "Ackerbau bauen", "Windmühle bauen", "Kohlemine bauen", "Förster bauen",
            "Bäckerei im Außenring", "Bäckerei versetzen", "Bäckerei im Innenring", "Gründung bestätigen",
            "Nahrung und Kohle", "Kein Überschuss", "Schreiner bauen", "3 Stämme zu 6 Brettern",
            "Eisenmine bauen", "Lehmmine bauen").forEach(::tippe)
        warte("Abschluss prüfen")
        bild("muehlheim")
        tippe("Lotsenbucht")
        bild("karte")
        ende()
        listOf("Ziegelwerk bauen", "2 Ziegel brennen", "Kohlemine bauen").forEach(::tippe)
        ende()
        listOf("2 Ziegel brennen", "Stahlwerk bauen", "2 Eisen zu 4 Stahl").forEach(::tippe)
        ende()
        tippe("Übungen")
        tippe("Fisch und Fleisch")
        tippe("Ein Netz auswerfen")
        tippe("2 Fleisch und 1 Fisch verarbeiten")
        warte("Übung abgeschlossen")
        tippe("Zur Lernpartie")
        warte("Die Küste ruft")
        tippe("Übungen")
        tippe("Die Grenze für Anleihen")
        tippe("Zur Karte")
        tippe("Anleihen in 3D")
        warte("Vorderansicht")
        tippe("2 Zinsrunden zu 2 %")
        warte("Übung abgeschlossen")
        tippe("Zur Lernpartie")
        warte("Die Küste ruft")
        for (handel in listOf(false, true)) {
            if (handel) tippe("Anderen Weg ausprobieren")
            tippe(if (handel) "Handel und Anleihe" else "Aus eigener Kraft")
            val kai = if (handel) 6 else 8
            for (runde in 4..kai + 4) {
                tippe("2 Ziegel brennen")
                if (runde <= 8) tippe(if (runde == 8 && !handel) "1 Eisen zu 2 Stahl" else "2 Eisen zu 4 Stahl")
                if (handel && runde <= 6) {
                    if (runde == 4) vertrag("1 Stahl für 10 Mark verkaufen")
                    if (runde == 6) {
                        warte("Vorderansicht")
                        bild("finanzierung")
                        vertrag("10 Mark Anleihe zeichnen")
                    }
                    vertrag(if (runde == 6) "1 Brett für 6 Mark kaufen" else "3 Bretter für 15 Mark kaufen")
                    vertrag("2 Ziegel für 8 Mark kaufen")
                    if (runde == 5) tippe("Geschäftsbank bauen")
                }
                if (runde == 4) tippe("Viehhof bauen")
                val oel = if (handel) 5 else 6
                if (runde == oel - 1) tippe("Metzgerei bauen")
                if (runde >= 5) tippe("2 Fleisch verarbeiten")
                if (runde == oel) tippe("Bohrturm bauen")
                if (runde == oel + 1) tippe("Raffinerie bauen")
                if (runde > oel) tippe(if (runde >= kai + 3) "4 Rohöl raffinieren" else "2 Rohöl raffinieren")
                when (runde - kai) {
                    0 -> {
                        tippe("Hafen bauen")
                        tippe("Frachter bauen")
                        if (!handel) tippe("Überschuss entsorgen")
                    }
                    1 -> {
                        tippe("Ort zeigen")
                        tippe("Ölholm anschließen")
                        if (handel) tippe("Stahl exportieren") else tippe("Überschuss entsorgen")
                        warte("Abschluss prüfen")
                        bild("insel")
                    }
                    2 -> {
                        tippe("Bohrturm bauen")
                        if (handel) tippe("Stahl exportieren")
                        tippe("Überschuss entsorgen")
                    }
                    3 -> tippe("Lager bauen")
                }
                ende()
            }
            warte("Überfahrt geschafft")
            warte("Häfen versorgt   3 / 3")
            warte(if (handel) "5,32 ℳ" else "40,00 ℳ")
        }
        bild("ziel")
        tippe("Frei weiterspielen")
        val frist = SystemClock.uptimeMillis() + 15_000
        var geladen = false
        while (!geladen && SystemClock.uptimeMillis() < frist) {
            it.onActivity { activity ->
                val spiel = ViewModelProvider(activity)[GameViewModel::class.java].spielZustand.value
                geladen = spiel?.karte?.id == "tutorial-lotsenbucht" && spiel.rundenzähler >= 10 &&
                    spiel.karte?.belegung?.seewege?.size == 1
            }
            SystemClock.sleep(150)
        }
        check(geladen)
        bild("frei")
    }

    private fun ende() {
        tippe("Abschluss prüfen")
        tippe("Zug beenden")
    }

    private fun vertrag(text: String) {
        tippe(text)
        tippe("Unterzeichnen")
    }
}
