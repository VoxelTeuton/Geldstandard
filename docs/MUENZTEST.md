# Dauer des Goldstandards mit Adlermünzen

**27 von 32 Partien** wechselten innerhalb von 200 Runden zum Fiatstandard.
Alle 32 erreichten den Goldstandard. In den 27 abgeschlossenen Goldphasen
lag der Median bei **7 Runden**, die Spanne bei **2 bis 20 Runden**.

Die Bots nutzen die regulären Spielaufträge. Sie versuchen vor der Umstellung
einen Steg anzuschließen. Im Goldstandard prägen sie verfügbares Gold und
importieren bei Bedarf Waren. Die Simulation prüft die Goldbilanz und den
Wiederaufbau aus den Ereignissen. Die Dauer ist die Differenz der gespeicherten
Rundenzähler. Sie zählen abgeschlossene Runden ab Partiebeginn.

Die fünf offenen Partien blieben mindestens 120, 131, 147, 178 bzw. 132 Runden
im Goldstandard. Sie sind im Median nicht enthalten. Die Messung erlaubt
keine Aussage über die durchschnittliche Dauer bei menschlichen Spielern.
Die [Analyse der fünf offenen Partien](AUSLANDSHANDEL_MUENZTEST.md) enthält die exakten Auslandsbestände und die Gegenproben für die Bots.

| Startwert | Bis Gold | Bis Fiat | Runden in Gold |
|---:|---:|---:|---:|
| 1 | 32 | 36 | 4 |
| 2 | 40 | 43 | 3 |
| 3 | 39 | 45 | 6 |
| 4 | 39 | 47 | 8 |
| 5 | 48 | 57 | 9 |
| 6 | 26 | 31 | 5 |
| 7 | 70 | 77 | 7 |
| 8 | 80 | – | ≥ 120 |
| 9 | 45 | 55 | 10 |
| 10 | 69 | – | ≥ 131 |
| 11 | 95 | 115 | 20 |
| 12 | 33 | 36 | 3 |
| 13 | 45 | 54 | 9 |
| 14 | 53 | – | ≥ 147 |
| 15 | 22 | – | ≥ 178 |
| 16 | 21 | 24 | 3 |
| 17 | 55 | 62 | 7 |
| 18 | 43 | 47 | 4 |
| 19 | 38 | 46 | 8 |
| 20 | 72 | 78 | 6 |
| 21 | 45 | 54 | 9 |
| 22 | 45 | 53 | 8 |
| 23 | 39 | 49 | 10 |
| 24 | 50 | 69 | 19 |
| 25 | 27 | 29 | 2 |
| 26 | 41 | 46 | 5 |
| 27 | 41 | 45 | 4 |
| 28 | 36 | 44 | 8 |
| 29 | 31 | 34 | 3 |
| 30 | 44 | 53 | 9 |
| 31 | 68 | – | ≥ 132 |
| 42 | 31 | 34 | 3 |

## Wiederholen

```bash
./gradlew :tools:simulation:run --args="--goldstandard 200 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25 26 27 28 29 30 31 42"
```

Der Abschlusslauf wurde in zwei Gruppen ausgeführt, Startwerte 1 bis 16
und 17 bis 31 plus 42. Eine frühere Fassung ergab bei denselben Startwerten
28 Wechsel, einen Median von 7,5 Runden und eine Partie ohne Goldstandard.
Zwischen den Läufen änderten sich auch andere Spielregeln im gemeinsamen
Arbeitsverzeichnis. Die Unterschiede lassen sich keiner einzelnen Änderung
zuordnen.

## Modell

Die [Vektoransicht](../output/Goldstandard-Adlermuenze.svg) zeigt das Motiv
der ersten Runde. Das [3D-Modell](../output/Goldmuenze-Runde-1.glb) trägt
auf der Rückseite die Stückelung 1. Für andere Randmuster kann die sichtbare
Rundennummer im folgenden Aufruf geändert werden.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/goldmuenze.py -- 1
```
