# Rust und Filament auf dem Samsung SM-X920

**Im Test mit drei gleich langen Szenen benötigte das Tablet mit Rust
31,8 % weniger Energie.** Die größte Verbesserung zeigte das Verschieben
der großen Karte. Rust lieferte dort 14,1 % mehr Bilder pro Sekunde und
senkte die elektrische Leistungsaufnahme des Tablets um 44,9 %. Bei der
Drehung des Globus blieb Filament schneller.

## Ergebnisse auf Akku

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

## Energie pro Durchlauf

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
- Beide APKs stammen aus der Spielversion `3.3.0-mk3` mit Versionscode 8.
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
Die [CSV-Datei](sm-x920/messwerte.csv) lässt sich aus dem Projektstamm
ohne Android-Gerät mit folgendem Befehl erzeugen.

```sh
python3 engine/tablet/auswerten.py
```

[`bauen.sh`](bauen.sh) exportiert beide festgelegten Commits in neue
Build-Ordner und erzeugt die Testpakete. Dafür gelten die
[Build-Voraussetzungen](../README.md) mit gesetztem `ANDROID_HOME`
und `ANDROID_NDK_HOME`. Das Skript greift auf kein Gerät zu.
Der Test heißt `de.teutonstudio.zentralbank.spielbrett.EngineVergleichTest`.
Die Laufzeit pro Phase wird über das Instrumentierungsargument
`seconds` auf `32` gesetzt. Die Zielpakete enden auf `.abfilament` bzw.
`.abrust`, die zugehörigen Testpakete zusätzlich auf `.test`.
