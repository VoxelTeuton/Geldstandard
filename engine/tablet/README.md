# Rust und Filament auf dem Samsung SM-X920

## Nachmessung der Globusdrehung

**Die Optimierung erhöht die Bildrate beim Drehen von 57,7 auf 68,3 FPS.**
Damit schrumpft der Rückstand gegenüber Filament von 17,1 auf 1,9 %.
Gegenüber dem bisherigen Rust-Stand steigt die Bildrate um 18,3 %, der
p95-Bildabstand sinkt um 24,5 %. Das Tablet benötigt beim Drehen im
Mittel 4,06 W, also 28,0 % weniger als mit Filament und 5,0 % weniger
als zuvor mit Rust.

| Globus drehen | FPS | p95 | p99 | CPU-Kerne | Leistung | Energie in 32 s |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Filament `28ada4df` | 69,6 | 24,0 ms | 28,7 ms | 1,83 | 5,64 W | 50,09 mWh |
| Rust `a4b457f8` | 57,7 | 25,0 ms | 30,9 ms | 1,43 | 4,27 W | 37,96 mWh |
| Rust `cc48309b` | 68,3 | 18,9 ms | 26,1 ms | 1,43 | 4,06 W | 36,06 mWh |

Die Kamera übernimmt die aktuelle Fingerbewegung vor jedem Bild. Bei
aktiven Gesten fordert die App auf dem SM-X920 den nächsten Bildschirmtakt
bereits während der Ausgabe an. Der Renderer verwendet bei unveränderter
Sichtbarkeit die Instanzdaten weiter und überspringt abgewandte
Meeresdreiecke. Auflösung und Detailstufen blieben gleich. Mit ruhender
Kamera wurden in beiden Läufen weiterhin 15,0 FPS gemessen.

Die [beiden neuen Läufe](sm-x920/globus-optimiert.csv) folgten nach zwei
Zwischenständen mit demselben Testcode, denselben Szenen und derselben
Fensterhelligkeit wie unten beschrieben. Die Läufe 07 und 08 ergaben
68,35 und 68,25 FPS bei der Drehung. Die Zwischenstände 05 und 06 gehen
nicht in die Mittelwerte ein. Die Vergleichswerte für Filament und das
bisherige Rust stammen aus den vier ursprünglichen Läufen. Das sind
zeitlich getrennte Stichproben auf einem Gerät. Die kleine Differenz von
1,3 FPS zu Filament sollte man entsprechend vorsichtig interpretieren.
Die Bildrate zählt Texturwechsel einschließlich der Wasseranimation.
Die Testgeste sendet etwa 60 Bewegungen pro Sekunde.

Über die drei gleich langen Szenen verbrauchte das Tablet im Mittel
109,26 mWh, 33,5 % weniger als mit Filament und 2,5 % weniger als im
ersten Rust-Test. Die Leistungsaufnahme bei ruhender Kamera stieg von
3,23 auf 3,27 W. Beim Verschieben des großen Bretts sank sie von 5,11
auf 4,97 W, die Bildrate von 68,6 auf 67,0 FPS. Der p95-Bildabstand
blieb bei 16 ms. Alle 198 neuen Stichproben meldeten Akkubetrieb ohne
Energiesparmodus und die thermische Stufe 0 bei 23,7 bis 23,8 °C.

Nach beiden Messläufen bestanden drei weitere Gerätetests in `GlobusTabletTest`.
Sie prüfen den Bildstillstand unter einem Vollbilddialog und bei pausierter
Vorschau, die sichtbare Drehung nach der Wiederaufnahme sowie Zoom und
Drehung nach einem App-Wechsel, auch bei einer Nahansicht mit Handelsweg.

## Ursprünglicher Vergleich vor der Optimierung

**Im Test mit drei gleich langen Szenen benötigte das Tablet mit Rust
31,8 % weniger Energie.** Die größte Verbesserung zeigte das Verschieben
der großen Karte. Rust lieferte dort 14,1 % mehr Bilder pro Sekunde und
senkte die elektrische Leistungsaufnahme des Tablets um 44,9 %. Bei der
Drehung des Globus blieb Filament schneller.

### Ergebnisse auf Akku

Die Werte sind Mittel aus zwei Durchläufen je Engine. Die Differenz bezieht
sich auf die Leistungsaufnahme mit Filament. Jede Szene lief pro Durchgang
32 Sekunden.

| Szene | Filament FPS | Rust FPS | Filament Watt | Rust Watt | Änderung |
| --- | ---: | ---: | ---: | ---: | ---: |
| Globus, ruhende Kamera | 30,0 | 15,0 | 3,58 | 3,23 | −9,8 % |
| Globus drehen | 69,6 | 57,7 | 5,64 | 4,27 | −24,2 % |
| Großes Brett verschieben | 60,1 | 68,6 | 9,28 | 5,11 | −44,9 % |

| Szene | p95 Filament | p95 Rust | CPU-Kerne Filament | CPU-Kerne Rust |
| --- | ---: | ---: | ---: | ---: |
| Globus, ruhende Kamera | 35,6 ms | 69,0 ms | 1,00 | 0,43 |
| Globus drehen | 24,0 ms | 25,0 ms | 1,83 | 1,43 |
| Großes Brett verschieben | 25 ms | 16 ms | 1,77 | 0,86 |

Bei ruhender Kamera zeichnet das Akkuprofil die Wasseranimation bewusst mit
15 FPS. Beim Drehen des Globus lag die Bildrate von Rust 17,1 % niedriger.
Der p95-Bildabstand stieg dabei um rund 1 ms. Beim Verschieben des Bretts übertraf
Rust den Zielwert von 60 FPS in beiden Läufen (67,6 und 69,6 FPS). Die
Bildsteuerung setzt auf diesem 120-Hz-Display damit keine harte Obergrenze.
Die CPU-Zeit der App über alle drei Szenen sank um 40,8 %.

### Energie pro Durchlauf

Die Werte umfassen die drei Messfenster mit zusammen rund 96 Sekunden.

| Reihenfolge | Engine | Energie | Entnommene Ladung | Ø Leistung |
| ---: | --- | ---: | ---: | ---: |
| 1 | Filament | 169,37 mWh | 43,41 mAh | 6,35 W |
| 2 | Rust | 111,68 mWh | 29,11 mAh | 4,19 W |
| 3 | Rust | 112,49 mWh | 29,06 mAh | 4,22 W |
| 4 | Filament | 159,29 mWh | 41,21 mAh | 5,97 W |

Im Mittel sank der Verbrauch von **164,33 auf 112,08 mWh** und die
entnommene Ladung von 42,31 auf 29,09 mAh. In allen 396 Stichproben
meldete das Tablet Akkubetrieb ohne Energiesparmodus und die thermische
Stufe 0. Die gemeldete Akkutemperatur lag zwischen 23,3 und 23,7 °C.
Der Mittelwert des Momentanstroms wich je Messfenster um höchstens 2,2 %
vom separat gemeldeten geglätteten Strom ab.

## Messbedingungen

- Physisches Samsung SM-X920 mit Android API 37. Die App nutzte 2.960 × 1.848
  Pixel bei gemeldeten 120 Hz. Die Helligkeit des Testfensters war auf 32 %
  festgelegt. Die systemweite Einstellung blieb erhalten.
- Die beiden ursprünglichen APKs stammen aus der Spielversion `3.3.0-mk3` mit Versionscode 8.
  Filament wurde aus `28ada4df` gebaut, Rust aus `a4b457f8`. Beide liefen
  als Variante `lasttest` mit Release-Einstellungen und deaktiviertem Debugging. Nur die Paketnamen der Testinstallationen und
  die zusätzliche Instrumentierung weichen vom jeweiligen Commit ab.
- Die Messung erfolgte über WLAN bei abgezogenem Kabel. Die beiden kurzen
  Probeläufe, das Laden der Modelle und die Abstände zwischen den Tests sind
  von der Auswertung ausgeschlossen. Die Reihenfolge der vier Hauptläufe
  war Filament, Rust, Rust, Filament. Das hilft, zeitliche Einflüsse wie
  die Erwärmung des Geräts in beiden Richtungen zu erfassen.
- Pro Durchlauf gab es drei Messfenster von je 32 Sekunden. Vor der ersten
  Messung wartete der Test 7,5 Sekunden auf den Globus, vor der Brettmessung
  9 Sekunden auf die Modelle und jeweils weitere 3,5 Sekunden auf die laufende
  Szene. Die aktive Geste folgte einer Sinusbewegung über 10 % der kurzen
  Bildseite in beide Richtungen mit 4 Sekunden Periodendauer. Das Testprogramm
  schickte die Ereignisse an das eigene Fenster und prüfte, dass die Kamera
  tatsächlich reagierte.
- Für den Globus kam die Vorlage `kugel-erde-60.json` mit bewegtem Wasser
  ohne Gebäude und Verkehr zum Einsatz. Die ebene Karte mit Radius 32 enthielt
  6.144 Geländeauflagen und 1.024 abwechselnd erzeugte Gebäude und Vorkommen
  aus dem vorhandenen Spielbrett-Lasttest.

## Messgrößen und Grenzen

**Bildrate.** Beim Globus zählt der Test geänderte Texturzeitstempel im
`TextureView`-Callback. Beim Spielbrett zählt er die von SurfaceFlinger für
die `SurfaceView` des Testpakets gemeldeten Bilder. In beiden Fällen teilt
er die Zahl durch die gemessene Zeit. Das vermeidet einen Rundungsfehler
beim Umrechnen der Millisekundenklassen von SurfaceFlinger in FPS. Die
Bildabstände des Bretts sind Klassenwerte, die des Globus Zeitabstände
zwischen Callbacks. Die Szenen sind jeweils zwischen den Engines vergleichbar.
Der p95-Wert bezeichnet den Bildabstand, den 95 % der beobachteten Intervalle
nicht überschreiten. Er misst keine Eingabelatenz.

**Strom und Energie.** Einmal pro Sekunde erfasste der Test den momentanen
Akkustrom über `BatteryManager` und die zuletzt gemeldete Akkuspannung.
Die Auswertung integriert deren Produkt mit der Trapezregel über die
tatsächlichen Zeitabstände. Die Messwerte schließen Display, WLAN, Android
und Testcode ein. Der Ladungszähler des Tablets springt in groben Schritten
und steht nur zur Kontrolle in der CSV. Die CPU-Zeit stammt aus
`Process.getElapsedCpuTime()`, geteilt durch die Dauer des Messfensters.
Ein Wert von 1 entspricht der Rechenzeit eines vollständig ausgelasteten
Kerns einschließlich der Messlogik im App-Prozess.

**Aussagekraft.** Zwei Läufe pro Engine auf einem Gerät zeigen Tendenzen.
Die Werte geben keine Akkulaufzeit in Stunden an. Rust reduziert auf Akku
die Bildrate der Wasseranimation und deaktiviert die Sonnenschatten.
Der Vergleich gilt für die ausgelieferten Darstellungsprofile. Er isoliert
weder den Einfluss der Programmiersprache noch die Kosten eines einzelnen
Shaders. Eine vollständige Spielpartie kann eine andere Mischung enthalten.

## Nachvollziehen

[`EngineVergleichTest.kt`](EngineVergleichTest.kt) ist der für beide Engines
identische Messcode. Die [Protokolle](sm-x920) enthalten die Einzelmessungen.
Die folgenden Befehle geben aus dem Projektstamm die [ursprünglichen
Messwerte](sm-x920/messwerte.csv) und die [Nachmessung](sm-x920/globus-optimiert.csv)
als CSV aus. Dafür ist kein Android-Gerät erforderlich.

```sh
python3 engine/tablet/auswerten.py
python3 engine/tablet/auswerten.py engine/tablet/sm-x920 07-rust 08-rust
```

[`bauen.sh`](bauen.sh) baut standardmäßig den ursprünglichen Vergleich.
Mit `bash engine/tablet/bauen.sh --optimiert` baut es Filament und die
optimierte Rust-Version `cc48309b` in separaten Ordnern. Dafür gelten die
[Build-Voraussetzungen](../README.md) mit gesetztem `ANDROID_HOME`
und `ANDROID_NDK_HOME`. Das Skript greift auf kein Gerät zu.
Der Test heißt `de.teutonstudio.zentralbank.spielbrett.EngineVergleichTest`.
Die Laufzeit pro Phase wird über das Instrumentierungsargument
`seconds` auf `32` gesetzt. Die Zielpakete enden auf `.abfilament` bzw.
`.abrust`, die zugehörigen Testpakete zusätzlich auf `.test`.
