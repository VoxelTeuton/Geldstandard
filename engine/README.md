# Brett3D für Android

Die Android-App verwendet die Rust-Bibliothek `libbrett3d.so` mit OpenGL ES 3.0
für das Spielbrett, den Globus, den Editor, Vorschauen und die einzelnen
3D-Szenen der Spielkapitel. Der Spielkern und der Server können ohne NDK
gebaut werden.

## Bauen

Gradle braucht JDK 17 und das Android SDK mit API 37. Das NDK kann über
`ANDROID_NDK_HOME` oder `rust.ndk` in der lokalen `local.properties`
ausgewählt werden. Die Umgebungsvariable hat Vorrang. Getestet wurde mit
NDK r30. Das Verzeichnis mit `cargo` und `cargo-ndk` muss auch für den
Gradle-Prozess im Suchpfad liegen.

Im Projektstamm mit installiertem Rustup ausführen.

```sh
cd engine
rustup toolchain install 1.94.0 --profile minimal --component rustfmt,clippy
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
cd ..
./gradlew :apps:android:assembleDebug :apps:android:assembleDebugAndroidTest
```

Der Gradle-Task `:apps:android:rustEngine` baut mit der festen Versionsauswahl
aus `Cargo.lock` für API 33. Beide APK-Varianten verwenden optimierten
Rust-Code. Die nativen Bibliotheken für ARM64, ARMv7, x86-64 und x86 landen
in der generierten JNI-Quelle des Android-Moduls. Änderungen an Shadern
lösen denselben Build aus. Ein eigener Materialcompiler entfällt.

## Automatische Bildrate

Die Tabelle zeigt Zielwerte in Bildern pro Sekunde auf einem 60-Hz-Display.
Der Takt folgt ganzen Displayperioden. Die tatsächliche Rate hängt von Gerät,
Bildwiederholfrequenz und Szenenlast ab.

| Betrieb | Nur Wasser in Bewegung | Animation oder Verkehr | Eingabe |
| --- | ---: | ---: | ---: |
| Beim Laden | 30 | 60 | 60 |
| Auf Akku | 15 | 30 | 60 |
| Android-Energiesparmodus oder erhöhte Temperatur | 10 | 20 | 30 |

Bei aktiven Wischgesten auf dem Globus kann die Engine bis zu 120 Bilder
pro Sekunde anfordern. Bei 90 Hz ist das Ziel 90 FPS, bei 120 Hz 120 FPS.
Der schnellere Takt endet beim Loslassen oder nach 50 ms ohne weitere
Bewegung. Das Sparprofil, der Ruhetakt und andere Szenen behalten ihre
bisherigen Ziele. Vor jedem Bild übernimmt der Renderer die letzte
Kamerabewegung zusammen mit der passenden Lichtrichtung. Bei 61 bis
120 Hz merkt er während der Geste schon beim Zeichnen den nächsten
Bildschirmtakt vor. Ist die GPU noch beschäftigt, behält er nur den
Zeitpunkt und verwirft ihn nach einer Displayperiode.

Ab Androids Temperaturstufe `THERMAL_STATUS_MODERATE` hat das sparsamste
Profil Vorrang, auch am Ladegerät. Es ersetzt die mehrschichtige
Wasserberechnung durch zwei Wellenzüge mit gleicher Umlaufzeit. Bewegungen
folgen der verstrichenen Zeit. Eine ruhende Szene ohne Animation zeichnet
nach dem Aufbau erst bei Änderungen wieder. Pausierte und durch das Spiel
ausgeblendete Szenen halten den Bildtakt an.

Im Netzbetrieb kann das Brett Schatten der Sonne und von bis zu acht
sichtbaren Scheinwerfern in einer gemeinsamen Tiefentextur darstellen.
Die beiden Akkuprofile sparen den Sonnenpass ein und verwenden nur bei
sichtbaren Scheinwerfern eine kleinere Tiefentextur mit 128 × 128 Pixeln
je Lampe. So stoppen die Strahlen weiterhin am Gebirge. Fenster leuchten
direkt im Material. Ein bildschirmfüllender Bloom-Pass entfällt.

## Zuständigkeiten

- [Renderflaeche.kt](../apps/android/src/main/java/de/teutonstudio/zentralbank/grafik/Renderflaeche.kt)
  koppelt die Android-Oberfläche, EGL, App-Lebenszyklus, Eingaben,
  Temperatur und Ladezustand an den Renderer. Es ist höchstens ein Bild
  unterwegs. Nach einem Kontextverlust wird die Szene neu übertragen.
- [Szene.kt](../apps/android/src/main/java/de/teutonstudio/zentralbank/grafik/Szene.kt)
  verwaltet die Referenzen der Compose-Ansichten. Geländedaten, Fahrwege
  und Spielzustand kommen aus Kotlin. Geometrie wird beim ersten Nutzer
  hochgeladen und beim letzten freigegeben. Ein direkter Puffer enthält
  je geändertem Knoten 96 Byte in nativer Bytefolge.
- [lib.rs](src/lib.rs) verbindet die App über JNI mit dem Renderer des
  jeweiligen Grafikthreads. [scene.rs](src/scene.rs) berechnet Projektion,
  inverse Kameramatrix, Transformationen, Sichtbarkeit und Sichtvolumen.
- [model.rs](src/model.rs) verarbeitet die GLB-Exporte des Spiels.
  Statische Teilbäume werden zusammengefasst. Bewegte Teile und die
  Morph-Ziele der Ereignisse werden zur Laufzeit ausgewertet.
  [particles.rs](src/particles.rs) erzeugt Feuer und Belagerungseffekte.
- [gpu.rs](src/gpu.rs) bündelt gleiche Geometrien mit individuellen
  Transformationen und Farben zu instanzierten Zeichenaufrufen. Bei einer
  Kamerabewegung prüft der Renderer die Begrenzungskugeln aller statischen
  Teile, auch der ausgeblendeten. Solange sich die Sichtbarkeit und die
  Szene nicht ändern, verwendet er den Instanzpuffer weiter. Laufende
  Modellanimationen, Partikel und Scheinwerfer werden neu ausgewertet.
  Beim Ozean auf dem Globus überspringt die GPU abgewandte Dreiecke.
  Der [Wassershader](src/shaders/kugelmeer.frag) projiziert die Neigung
  direkt auf die Tangentialebene und überspringt vollständig ausgeblendete
  Wellen. Die Shader werden pro Kontext bei der ersten Verwendung kompiliert.

## Prüfen

Unter Linux benötigt der Grafiktest EGL, OpenGL ES und einen Mesa-Treiber.
Die Tests prüfen unter anderem alle GLB-Dateien, die Projektion, die
Szenenhierarchie sowie echte Pixel eines gerenderten Bahnhofs und zweier
unterschiedlich gefärbter Instanzen.

```sh
cd engine
cargo fmt --check
cargo clippy --locked --all-targets -- -D warnings
EGL_PLATFORM=surfaceless LIBGL_ALWAYS_SOFTWARE=1 cargo test --locked -- --include-ignored
cd ..
./gradlew architekturPruefen :apps:android:testDebugUnitTest :apps:android:assembleRelease
```

Auf Android prüfen unter anderem `SpielbrettModelleRenderTest`,
`DisplayLebenszyklusTest`, `GlobusTabletTest`, `WasserlichtTest` und
`KapitelSzenenTest` die Integration. Der Globustest protokolliert unter
`UI_LASTTEST` die Zahl der Texturwechsel pro Sekunde.

### Messergebnis im Android-Emulator

Der Test `ruhenderGlobusSpartBilderUndBleibtNachVorschaupauseBedienbar`
lief mit `kugel-erde-60.json` ohne Gebäude und Verkehr, x86-64, 1280 × 800
Pixel, 60 Hz und dem Debug-Build. Die Oberfläche bleibt bei ruhender Kamera
durch die Wellen animiert.

| Messphase | Simulierter Akkubetrieb | Android-Energiesparmodus |
| --- | ---: | ---: |
| Ruhende Kamera, 2 s | 14,6/s | 10,1/s |
| Nach einer Drehgeste, 0,9 s | 19,2/s | 15,8/s |
| Vollbilddialog über dem Brett, 0,6 s | 0/s | 0/s |
| Pausierte Vorschau, 0,6 s | 0/s | 0/s |

Die kurze Messung nach der Drehgeste enthält auch die Rückkehr zum Ruhetakt.
Diese Stichprobe prüft die Bildsteuerung. Der [Vergleich auf dem Samsung
SM-X920](tablet/README.md) dokumentiert Bildraten, CPU-Zeit und den
gemessenen Energiebedarf mit Filament und Rust auf echter Hardware.
