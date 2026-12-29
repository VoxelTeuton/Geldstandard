# Wie verändern mehrere Ereignisse die Kapiteldauer?

**Die Kapitelwechsel verschoben sich in keinem der 32 Schnellspiele.**
Der Goldstandard begann im Median nach 40,5 abgeschlossenen Runden,
der Fiatstandard nach 42. Die Zahl der Schadensereignisse stieg um 149 %.
Fast alle zusätzlichen Schäden traten erst nach der Umstellung auf Fiat auf.

| Messwert für 32 Schnellspiele | Bisher | Je Standort |
|---|---:|---:|
| Runden bis Gold, Mittelwert | 46,53 | 46,53 |
| Runden im Goldstandard, Mittelwert | 1,03 | 1,03 |
| Runden bis Fiat, Mittelwert | 47,56 | 47,56 |
| Vorfälle bis einschließlich der Umstellung auf Fiat | 109 | 117 |
| Vorfälle im Fiatstandard bis Runde 200 | 3.941 | 9.970 |
| Vorfälle insgesamt | 4.050 | 10.087 |
| Fälle mit mehreren Vorfällen im selben Reich und derselben Runde | 0 | 1.645 |
| Siege bis Runde 200 | 0 | 0 |

**Die Dauer bis zum Sieg bleibt offen.** Auch bei den Startwerten 1, 2, 3 und 42
endete unter beiden Regeln keine Partie innerhalb von 500 Runden. Das Erreichen
des Fiatstandards beendet die Partie nicht. Die Messung erfasst Runden,
keine Bedienzeit für Schadensmeldungen und Reparaturen.

## Zweierpartien

Auf denselben 32 Karten wurden die ersten beiden Botprofile mit einer neuen
Startaufstellung für zwei Reiche getestet. Hier genügt das Ausscheiden eines
Reichs zum Sieg. In beiden Varianten erreichten 29 Partien den Fiatstandard
im Median nach 42 Runden. Keine wechselte früher oder später. Die Startwerte
2, 7 und 14 blieben bis Runde 200 im Rohstoffstandard. Nur bei Startwert 8
gab es einen Sieger, beide Male nach 24 Runden und ohne Schadensereignis.
Die übrigen 31 Partien waren bei Testende noch offen.

## Versuchsaufbau

Pro Startwert kamen dieselbe Karte, Zugfolge und Botbesetzung zum Einsatz.
Die regulären Schnellspiele hatten drei bis sieben Reiche. Der Fairness-Modus
war aus. Die Vergleichsbasis war der lokale Spielkern unmittelbar vor der
Änderung. Zuvor gab es höchstens einen Vorfall je Reich und Runde.
Die neue Regel würfelt mit der bisherigen Wahrscheinlichkeit für jeden
fertigen Standort, soweit dessen Platz noch frei ist. Sabotage zählt dazu.
Ein Brand über mehrere Gebäude zählt als ein Vorfall je betroffenem Reich.
Die Zählung verwendet die nach jedem Botzug noch vorhandenen Reichsberichte.
Die Simulation prüft auch den Wiederaufbau des Spielstands aus dem Verlauf.

Die beiden Befehle wiederholen die Messung mit der aktuell eingebauten Regel.

```bash
./gradlew :tools:simulation:run --args="--goldstandard 200 $(seq -s ' ' 1 31) 42"
./gradlew :tools:simulation:run --args="--kapitel-duell 200 $(seq -s ' ' 1 31) 42"
```

## Einzelwerte der Schnellspiele

Die Spalten Gold und Fiat gelten für beide Regeln. Die letzte Spalte zählt,
wie oft ein Reich in einer Runde mindestens zwei Vorfälle hatte.

| Startwert | Gold | Fiat | Bis Fiat alt | Bis Fiat neu | Gesamt alt | Gesamt neu | Mehrfach neu |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 32 | 33 | 1 | 1 | 95 | 242 | 52 |
| 2 | 40 | 41 | 1 | 2 | 79 | 171 | 9 |
| 3 | 40 | 41 | 5 | 5 | 95 | 250 | 38 |
| 4 | 39 | 40 | 3 | 3 | 146 | 370 | 62 |
| 5 | 43 | 44 | 7 | 7 | 149 | 273 | 24 |
| 6 | 26 | 27 | 1 | 1 | 116 | 251 | 40 |
| 7 | 70 | 71 | 9 | 9 | 69 | 138 | 22 |
| 8 | 80 | 81 | 2 | 2 | 60 | 159 | 32 |
| 9 | 45 | 46 | 5 | 6 | 197 | 589 | 92 |
| 10 | 69 | 70 | 4 | 4 | 54 | 123 | 23 |
| 11 | 95 | 96 | 0 | 0 | 58 | 140 | 31 |
| 12 | 33 | 34 | 0 | 1 | 63 | 129 | 10 |
| 13 | 45 | 46 | 2 | 2 | 141 | 353 | 53 |
| 14 | 78 | 79 | 10 | 10 | 67 | 151 | 27 |
| 15 | 22 | 23 | 3 | 4 | 109 | 249 | 35 |
| 16 | 21 | 22 | 0 | 0 | 127 | 227 | 21 |
| 17 | 56 | 57 | 4 | 4 | 123 | 324 | 57 |
| 18 | 43 | 44 | 5 | 5 | 253 | 612 | 110 |
| 19 | 38 | 39 | 6 | 7 | 200 | 502 | 92 |
| 20 | 72 | 73 | 0 | 1 | 85 | 270 | 57 |
| 21 | 45 | 46 | 3 | 3 | 176 | 411 | 63 |
| 22 | 38 | 39 | 4 | 4 | 137 | 346 | 67 |
| 23 | 39 | 40 | 6 | 6 | 205 | 448 | 60 |
| 24 | 70 | 71 | 9 | 9 | 68 | 169 | 19 |
| 25 | 27 | 28 | 0 | 0 | 133 | 295 | 53 |
| 26 | 40 | 42 | 2 | 3 | 191 | 546 | 91 |
| 27 | 41 | 42 | 2 | 2 | 117 | 372 | 54 |
| 28 | 37 | 38 | 7 | 8 | 201 | 603 | 109 |
| 29 | 31 | 32 | 1 | 1 | 180 | 439 | 74 |
| 30 | 44 | 45 | 1 | 1 | 116 | 327 | 73 |
| 31 | 54 | 55 | 5 | 5 | 75 | 133 | 9 |
| 42 | 36 | 37 | 1 | 1 | 165 | 475 | 86 |
