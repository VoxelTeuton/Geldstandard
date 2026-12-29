# Botvergleich für erschöpfliche Goldvorkommen

Nach der Umstellung erreichten **32 von 32 Partien den Goldstandard und
30 von 32 den Fiatstandard**. Die beiden Kapitelwechsel rückten im Median
um 64 beziehungsweise 66 Runden nach vorn. Die Dauer des Goldstandards
selbst blieb im Median bei neun Runden.

| Kennzahl | Vorher | Erste Fassung mit Goldfeldern | Mit angepassten Bots |
|---|---:|---:|---:|
| Goldstandard erreicht | 26/32 | 29/32 | 32/32 |
| Median bis Goldstandard | 106 | 42 | 42 |
| Fiatstandard erreicht | 23/32 | 26/32 | 30/32 |
| Median bis Fiatstandard | 115 | 50,5 | 49 |
| Median der Runden im Goldstandard | 9 | 10,5 | 9 |

## Was sich in den Partien verändert hat

- **Startwert 3** blieb früher bis zum Ende ohne Gold. Die kleine Westeros-Karte hat jetzt vier Goldfelder. Goldstandard und Fiatstandard begannen nach 39 und 49 Runden. Beim ersten Wechsel waren die genutzten Gruben erschöpft.
- **Startwert 42** erreichte den Goldstandard nach 36 statt 106 Runden und den Fiatstandard nach 46 statt 115. Bei der Reform lagen 95 kg in der Bank und die Förderprognose betrug 0 kg.
- **Startwerte 17 und 20** blieben im ersten Versuch mit erschöpflichen Gruben trotz Förderung ohne Mehlpreis. Die Bots lassen nun bei ausreichender Nahrungsreserve Getreide für die Mühle übrig, wenn nur dieser Tauschweg fehlt. Beide Partien erreichten anschließend den Fiatstandard.
- **Startwerte 8 und 10** erreichten bis Runde 200 nur den Goldstandard. In beiden Partien fehlte unter anderem Bankgold. Bei 79 bzw. 76 kg Spielergold und jeweils 1 kg Förderprognose waren mindestens 357 bzw. 345 kg Reserve erforderlich. Die Banken hielten 135 bzw. 141 kg.
- **Startwert 24** wechselte nach 46 Runden zum Goldstandard und erst nach 181 zum Fiatstandard. Die Spanne von 7 bis 135 Runden im mittleren Kapitel zeigt, dass einzelne Partien deutlich länger dauern können.

## Messung

Je Serie spielten die Bots dieselben 32 Schnellspiele mit drei bis sieben Reichen,
jeweils 200 abgeschlossene Runden. Der Simulator besetzt auch den ersten Platz
mit einem Bot. Er prüft während des Laufs die Goldbilanz und vergleicht den
Endstand mit dem Wiederaufbau aus den Ereignissen. Die Prüfungen bestanden
in allen hier ausgewerteten Läufen.

Die erste Fassung ergänzt die Lagerstätten, begrenzt die Förderung und lässt
die Bots bei Bedarf eine erschöpfte Quelle ersetzen. Die letzte Serie enthält
zusätzlich die Räumung leerer Gruben, die Suche bei Förderstillstand,
den gezielten Tauschweg für Mehl und den Verkauf von Tresorgold bei
fehlender Reserve. Weitere Arbeiten am Spielkern liefen parallel.
Der Vergleich gilt für die getesteten Projektstände. Er isoliert den Effekt
einzelner Regeln nicht. Die Stichprobe misst keine menschliche Spielzeit.

Die Tabelle zählt abgeschlossene Runden ab Partiebeginn. Ein Strich bedeutet,
dass der Wechsel bis zum Ende der Messung ausblieb. Mediane beziehen sich
jeweils auf die Partien mit erreichtem Wechsel. Die Dauer des Goldstandards
wird für jede Partie mit beiden Wechseln getrennt berechnet.

| Startwert | Gold vorher | Gold jetzt | Fiat vorher | Fiat jetzt |
|---:|---:|---:|---:|---:|
| 1 | 106 | 32 | 117 | 42 |
| 2 | – | 40 | – | 48 |
| 3 | – | 39 | – | 49 |
| 4 | 106 | 39 | 120 | 49 |
| 5 | 107 | 53 | 115 | 61 |
| 6 | 108 | 26 | 147 | 38 |
| 7 | – | 70 | – | 84 |
| 8 | – | 80 | – | – |
| 9 | 106 | 45 | 113 | 52 |
| 10 | 107 | 69 | 117 | – |
| 11 | – | 95 | – | 103 |
| 12 | – | 33 | – | 43 |
| 13 | 106 | 60 | 115 | 70 |
| 14 | 106 | 55 | – | 65 |
| 15 | 107 | 22 | – | 43 |
| 16 | 106 | 21 | 114 | 30 |
| 17 | 106 | 55 | 114 | 63 |
| 18 | 106 | 43 | 113 | 51 |
| 19 | 106 | 38 | 117 | 47 |
| 20 | 106 | 72 | 121 | 81 |
| 21 | 107 | 45 | 117 | 55 |
| 22 | 106 | 47 | 116 | 56 |
| 23 | 109 | 55 | – | 63 |
| 24 | 105 | 46 | 129 | 181 |
| 25 | 107 | 27 | 116 | 35 |
| 26 | 107 | 41 | 114 | 48 |
| 27 | 107 | 41 | 114 | 49 |
| 28 | 106 | 37 | 113 | 44 |
| 29 | 106 | 31 | 114 | 39 |
| 30 | 107 | 44 | 121 | 54 |
| 31 | 101 | 40 | 109 | 49 |
| 42 | 106 | 36 | 115 | 46 |

## Wiederholen

Für die aktuelle Fassung lässt sich die komplette Serie vom Projektverzeichnis aus starten.

```bash
./gradlew :tools:simulation:installDist
for seed in {1..31} 42; do
    tools/simulation/build/install/simulation/bin/simulation --kapitel "$seed" 200
done
```

Der automatisierte Test `KapitelGoldTest` prüft die zuvor blockierte Partie mit Startwert 3.
