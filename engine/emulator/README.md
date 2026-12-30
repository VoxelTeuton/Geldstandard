# Globus und großes Brett im Android-Emulator

## Ergebnisse

Im Mittel der zwei Läufe mit der 100-FPS-Grenze zeichnet Rust beim
Drehen **16,8 % mehr Bilder pro Sekunde** als Filament.
Das Brett erreicht **4,8 % mehr FPS** als Filament und
**67,0 % mehr FPS** als der vorherige Rust-Stand. Die Messung
erfasst die 3D-Fläche mit der für den Akkubetrieb vorgesehenen Qualität.
Nur beim schnellen Verschieben des Bretts sinkt die interne Auflösung
von 2560 × 1600 auf 1920 × 1200 und der Wassershader wird vereinfacht.
Der Globus behält seine volle Auflösung und Wasserqualität.

| Variante | Ruhe FPS | Drehen FPS | Drehen p95 | Brett FPS | Brett p95 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Filament | 30,0 | 102,7 | 16,67 ms | 95,4 | 16 ms |
| Rust vorher | 15,0 | 62,4 | 16,81 ms | 59,9 | 16 ms |
| Rust mit 90-FPS-Grenze | 15,0 | 120,0 | 8,40 ms | 90,0 | 16 ms |
| Rust mit 100-FPS-Grenze | 15,0 | 120,0 | 8,40 ms | 100,0 | 16 ms |

Die Tabelle zeigt Mittelwerte der beiden Läufe, auch für das 95. Perzentil
der Bildabstände. Die 90-FPS-Zwischenversion verbesserte die Bildrate des
Bretts, blieb aber hinter Filament. Mit 100 FPS passen fünf Bilder in
sechs Displaytakte. Der p95-Wert auf dem Brett blieb bei 16 ms.

## Rechenaufwand und Grenzen der Akkuaussage

Die CPU-Spalten zeigen, wie viele Kerne die App im Mittel belegt hat.
Die GPU-Spalten geben die Grafikzeit des Emulatorprozesses in Millisekunden
pro Sekunde an. Die letzte Spalte mittelt die Leistung
der Host-Grafikkarte über alle drei gleich langen Szenen.

| Variante | Drehen CPU | Drehen GPU | Brett CPU | Brett GPU | Host-Karte |
| --- | ---: | ---: | ---: | ---: | ---: |
| Filament | 0,646 | 154,3 | 1,851 | 185,3 | 37,76 W |
| Rust vorher | 0,376 | 128,8 | 0,099 | 59,6 | 30,52 W |
| Rust mit 90-FPS-Grenze | 0,376 | 128,3 | 0,111 | 67,4 | 28,85 W |
| Rust mit 100-FPS-Grenze | 0,394 | 131,7 | 0,113 | 77,0 | 28,08 W |

Beim Verschieben sinkt der GPU-Aufwand pro Bild gegenüber dem
vorherigen Rust-Stand von 0,995 auf 0,770 ms.
Durch die höhere Bildrate steigen dort die Grafikzeit pro Sekunde um
29,3 % und die App-CPU-Zeit pro Sekunde um 13,8 %.
Beide liegen unter Filament. Die Leistung der Grafikkarte allein
lässt keinen Rückschluss auf den Gesamtverbrauch des Rechners oder
eines Mobilgeräts zu. **Ein unveränderter
Akkuverbrauch des Tablets ist damit nicht belegt.** Die früheren
[Messungen am SM-X920](../tablet/README.md) gelten für die dort
genannten älteren Versionen. Zwei kurze Durchläufe und die nachträgliche
Messung der 100-FPS-Variante begrenzen die Vergleichbarkeit.

## Versuchsaufbau

Die ersten sechs Läufe vergleichen drei Varianten in der Reihenfolge
A–B–C–C–B–A. Danach folgten zwei Läufe mit der auf 100 FPS angehobenen
Brettgrenze. Die Dateinamen beginnen mit der zeitlichen Reihenfolge.
In allen acht Läufen lief derselbe [Instrumentierungstest](../tablet/EngineVergleichTest.kt)
in der Variante `lasttest` ohne Debug-Modus.

| Version | Quellstand | Läufe |
| --- | --- | --- |
| Rust mit 90-FPS-Grenze | `cf755a5d` | a1 und a6 |
| Filament | `28ada4df` | a2 und a5 |
| Rust vor dieser Änderung | `99132bc2` mit Engine aus `cc48309b` | a3 und a4 |
| Rust mit 100-FPS-Grenze | `2b0a795d` | a7 und a8 |

- Android Emulator 37.3.10, Android 15 (API 35, Google Play Tablet x86-64,
  Revision 9), vier virtuelle Kerne, 4096 MiB RAM, 2560 × 1600 Pixel,
  320 dpi und 120 Hz. Host-Grafik auf einer Radeon RX 7900 XT, Vulkan
  im Emulator deaktiviert. Alle Messungen liefen lokal.
- Android meldete 65 % Akku ohne Netzteil, keinen Energiesparmodus und
  Temperaturstufe 0. Das aktiviert das normale Akkuprofil.
  Die Messwerte des simulierten Akkus blieben bei 900000 µA, 5000 mV und
  10000 µAh Ladungszähler. Daraus lässt sich kein Geräteverbrauch bestimmen.
- Je 12 Sekunden ruhender Globus mit Wasser, horizontales Drehen derselben
  Erde und Verschieben eines Bretts mit Radius 32, 6144 Feldern und
  1024 Objekten. Der Test wartet 7,5 Sekunden nach dem Laden des Globus,
  9 Sekunden nach dem Wechsel zum Brett und 3,5 Sekunden vor jeder Messung.
  Die App behielt in jeder Phase den Fokus. Die Kamera änderte sich bei
  beiden Gesten. Die Bewegungsereignisse werden alle 16 ms angefordert.
  Die Bildrate enthält auch Wasseranimation und entspricht keiner Messung
  der Eingabeverzögerung oder der Anzahl verschiedener Kamerapositionen.
- Auf dem Globus zählen Änderungen des Zeitstempels in der TextureView.
  Beim Brett zählen die von SurfaceFlinger erfassten Bilder der SurfaceView.
  Vor jedem Lauf wurden die Zeitstatistiken geleert. FPS sind jeweils
  Bilder geteilt durch die Dauer der Phase. Die Perzentile des Bretts
  basieren auf den Millisekundenklassen des SurfaceFlinger-Histogramms.
- Die App-CPU-Zeit stammt aus `Process.getElapsedCpuTime()`. Der
  [Host-Monitor](messen.py) erfasst im Abstand von 200 ms zusätzlich die
  CPU-Zeit von QEMU, die Grafikzeit des beobachteten DRM-Clients
  (`drm-engine-gfx`) und die Leistung der gesamten Grafikkarte
  (`power1_average`). Die Phasenmeldung markiert das Ende
  des Zeitfensters. An beiden Rändern entfallen 0,5 Sekunden. GPU-Takt, andere Programme
  und Desktop beeinflussen diese Werte. Die CPU-Angaben für App und Host
  dürfen nicht addiert werden.

## Nachvollziehen

Die [Protokolle](laeufe) enthalten die Test- und Hostmessungen für alle Phasen
sowie den Erfolg des Tests. Leerzeilen und die Ausgabe des Testrunners
zur Gesamtdauer sind weggelassen. Folgender Aufruf reproduziert die
[Einzelmessungen](messwerte.csv) ohne laufenden Emulator.

```sh
python3 engine/tablet/auswerten.py --emulator engine/emulator/laeufe \
    a1-rust a2-filament a3-rust a4-rust a5-filament a6-rust a7-rust a8-rust
```

[Build-Voraussetzungen](../README.md) verwenden und `ANDROID_HOME`
sowie `ANDROID_NDK_HOME` setzen. Das Bauskript exportiert den jeweiligen
Stand in einen eigenen Ordner unter `build`. Es baut zusätzlich jeweils
Filament vom selben Referenzstand.

```sh
bash engine/tablet/bauen.sh --revision 99132bc2
bash engine/tablet/bauen.sh --revision cf755a5d
bash engine/tablet/bauen.sh --revision 2b0a795d
```

Für die Messung einen separaten, leeren AVD mit den obigen Einstellungen
verwenden. Bei diesem Vergleich lief er mit `-no-window -no-snapshot
-port 5678 -gpu host -feature -Vulkan -vsync-rate 120` und dem lokalen
ADB-Server auf Port 5518. Die folgenden Bash-Befehle setzen den simulierten
Akkubetrieb und die Bildfrequenz nur in diesem Emulator.

```sh
set -e
geraet=(adb -P 5518 -s emulator-5678)
test "$("${geraet[@]}" shell getprop ro.kernel.qemu)" = 1
"${geraet[@]}" shell 'dumpsys battery unplug; dumpsys battery set status 3; dumpsys battery set level 65'
"${geraet[@]}" shell 'settings put system peak_refresh_rate 120.0; settings put system min_refresh_rate 120.0'
"${geraet[@]}" shell 'settings put secure immersive_mode_confirmations confirmed; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard'
```

Für jeden Lauf `BAU` auf das vom Bauskript ausgegebene Verzeichnis
und `PID` auf die Prozessnummer des zugehörigen lokalen QEMU-Prozesses
setzen. Die drei Rust-Versionen teilen sich den Paketnamen und werden
nacheinander installiert. Beispiel für den ersten Lauf im Projektstamm
mit den Variablen `BAU` und `PID` in derselben Bash-Sitzung.

```sh
engine=rust
apk="$BAU/$engine/apps/android/build/outputs/apk"
"${geraet[@]}" install -t -r "$apk/lasttest/android-lasttest.apk"
"${geraet[@]}" install -t -r "$apk/androidTest/lasttest/android-lasttest-androidTest.apk"
python3 engine/emulator/messen.py "$engine" build/a1-rust.txt \
    --seconds 12 --serial emulator-5678 --port 5518 --pid "$PID"
```

Die optionalen Argumente `--gpu /proc/$PID/fdinfo/$FD` und
`--power /sys/class/drm/$KARTE/device/hwmon/$SENSOR/power1_average`
ergänzen die Linux-Grafikmessungen. Die Pfade hängen vom Prozess und
dem Treiber ab. Für Filament `engine=filament` setzen und je Lauf einen
neuen Dateinamen verwenden. Der Monitor prüft den Emulatortyp und
überschreibt keine vorhandenen Protokolle.
