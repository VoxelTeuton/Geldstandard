# Warum fünf Partien nach 200 Runden im Goldstandard blieben

## Nachtest mit Hafenplanung und Geschäftsbankanleihen

Die fünf regulären Botpartien liefen mit `--kapitel` jeweils bis Runde 200.
Es gab keine vom Simulator vorgegebenen Bankanfragen. Die Schwelle für die
Reform blieb bei 50 % Auslandsgold.

| Startwert | Fiat vorher → jetzt | Stege umgebaut | Häfen neu | Häfen aktiv / vorhanden in R200 | Importe / Exporte in Fiat | Bankanleihen | Nennwert in M | Zinsen in M |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 8 | 89 → 88 | 2 | 1 | 1 / 3 | 27 / 20 | 5 | 45,05 | 0,68 |
| 10 | 75 → 74 | 2 | 0 | 1 / 2 | 47 / 45 | 16 | 68,78 | 1,10 |
| 14 | 56 → 52 | 3 | 1 | 2 / 4 | 37 / 64 | 9 | 22,75 | 0,38 |
| 15 | 25 → 24 | 2 | 1 | 2 / 3 | 18 / 25 | 4 | 9,51 | 0,18 |
| 31 | 60 → 57 | 0 | 1 | 1 / 1 | 5 / 3 | 1 | 2,73 | 0,04 |
| **Gesamt** | | **9** | **4** | **7 / 13** | **134 / 157** | **35** | **148,82** | **2,38** |

### Was den Handel bisher verhinderte

In der Kontrollversion hatten am Ende elf der dreizehn verbliebenen Reiche
einen freien Bankplatz. Der normale Bot fragte die Geschäftsbank nie an.
Seine Importplanung setzte ein aktives Münzamt voraus und endete mit der
Reform. Nur im gesonderten Belastungstest gab der Simulator Bankkäufe vor.

Die Bots verschoben den Stegumbau bis nach der Reform. Dann entfielen die
Kutschen. Ein Probeumbau an jedem der zwölf Stege scheiterte am fehlenden
Brett im örtlichen Lager. Drei der zwölf Gleiswege scheiterten zusätzlich
an fremden Ertragsringen oder fehlenden durchgängigen Strecken. Der Bot
wartete mit dem Stahlwerk auf den Umbau der Standorte und plante keine
Raffinerie für das Schweröl. Im Fiatstandard gab es in diesen Läufen weder
Importe noch Exporte.

### Zahlungskontrolle und verbleibende Engpässe

Bei der Prüfung der einzelnen Buchungen entsprachen die Gutschriften
der Geschäftsbanken den fälligen Beträgen von zusammen 151,20 Mark.
Die Banken verwenden Guthaben auch für Goldankäufe. Der Kontostand am
Ende zeigt daher nur den Rest. Alle 35 Bankanleihen und die beiden
privaten Anleihen in den Partien 8 und 15 wurden pünktlich bedient.
Es gab keine Zahlungsausfälle und in Runde 200 keine offenen Schulden.

Die Tabelle zählt Wareneinheiten. Die Umbauten schließen die Goldphase ein.
Ein aktiver Hafen ist modernisiert, versorgt und frei von Blockaden. In 697
von 705 vollständig im Fiatstandard gespielten Runden war am Rundenende
mindestens ein Hafen aktiv. Das gilt jeweils für die Partie insgesamt.
Sechs Häfen waren am Ende ohne Versorgung. Ein Steg in Partie 15 und beide
Stege in Partie 31 blieben bestehen. In Partie 31 ermöglichte erst der
Neubau den Handel. Die [Wiederholung](#wiederholen) verwendet den aktuellen
Quellstand.

## Früherer Nachtest mit Tilgungsrücklagen

Alle fünf Partien liefen erneut mit Bots bis Runde 200. Die Bots tilgten
alle drei privaten Anleihen fristgerecht. Die Gläubiger erhielten zusammen
2,20 Mark einschließlich 0,09 Mark Zinsen. Die Schwelle für die Reform
blieb bei 50 % des Goldbestands im Ausland.

| Startwert | Fiat vorher → jetzt (Runde) | Importe / Exporte im Goldstandard | Nennwert in GM | Gutschrift in Mark | Tilgungsrunde | Offen in Runde 200 vorher → jetzt |
|---:|---:|---:|---:|---:|---:|---:|
| 8 | 88 → 89 | 15 / 3 | 1,24 | 1,30 | 92 | 1 → 0 |
| 10 | 75 → 75 | 10 / 0 | – | – | – | 0 → 0 |
| 14 | 56 → 56 | 30 / 0 | 0,57 | 0,59 | 61 | 0 → 0 |
| 15 | 25 → 25 | 7 / 1 | 0,30 | 0,31 | 29 | 1 → 0 |
| 31 | 60 → 60 | 11 / 0 | – | – | – | 0 → 0 |

### Warum zwei Anleihen offen blieben

Die Bots prüften beim Angebot, ob ihre Warenüberschüsse die Rückzahlung
decken konnten. Verkaufen wollten sie erst bei Fälligkeit. Nach dem
Fiatwechsel hatten beide Schuldner nur noch einen alten Steg und damit
keinen Zugang zum Export. Trotz vorhandener Waren blieb ihr Guthaben bis
Runde 200 bei null. Die Abrechnung versuchte die Tilgung weiter.

- In Partie 8 gab Bot 3 in Runde 87 seine 0,27 GM und die geliehenen
  1,24 GM für eine Einheit Eisen aus. Im neuen Lauf verkaufte er im selben
  Zug einen Ziegel für 2,26 GM. Nach zwei weiteren Importen mit jeweils
  einem Export hatte er bei der Reform 3,06 Mark. Nach der Tilgung blieben
  ihm 1,76 Mark.
- In Partie 15 gab Bot 4 in Runde 24 seine 1,00 GM und die geliehenen
  0,30 GM für ein Brett aus. Im neuen Lauf brachte ihm der gleichzeitige
  Verkauf einer Einheit Kohle 0,70 GM ein. Nach der Tilgung blieben ihm
  0,39 Mark.

In beiden Fällen erhielt der botgesteuerte Spieler 1 die Rückzahlung.
In Partie 14 zahlte Bot 2 wie zuvor an Bot 4. Die Prüfung verglich die
Gutschriften mit den fälligen Beträgen und kontrollierte den Wiederaufbau
der Spielstände aus den Ereignissen. Der [Simulationsbefehl](#wiederholen)
verwendet den aktuellen Quellstand.

## Früherer Nachtest mit verbesserter Standortplanung

Alle fünf Partien erreichten den Fiatstandard. Die Goldphase dauerte drei
bis acht Runden, im Mittel 6,4 Runden und im Median sieben Runden.
Der Kontrolllauf mit privaten Anleihen und der neue Lauf gingen jeweils
bis zum Ende von Runde 200. Beide verwendeten dieselben Spielregeln.
Die Kontrollpartien erreichten die Reform bis dahin nie.

| Startwert | Kontrolle nach 200 | Wechsel zu Gold | Wechsel zu Fiat | Goldrunden | Ausland / gesamt beim Wechsel (kg) | Anteil | Importe | Hauptbahnhöfe |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 8 | 4,46 % | 80 | 88 | 8 | 55,981315 / 111 | 50,43 % | 12 | 2 |
| 10 | 7,66 % | 69 | 75 | 6 | 59,025408 / 110 | 53,66 % | 10 | 2 |
| 14 | 21,81 % | 48 | 56 | 8 | 63,988460 / 118 | 54,23 % | 30 | 3 |
| 15 | 19,79 % | 22 | 25 | 3 | 15,498667 / 27 | 57,40 % | 7 | 3 |
| 31 | 18,63 % | 53 | 60 | 7 | 57,554059 / 102 | 56,43 % | 11 | 3 |

Die Rundenzahlen bezeichnen abgeschlossene Runden. Importe zählen
Wareneinheiten während der Goldphase. Die letzte Spalte zählt die bei der
Reform verbliebenen Reiche mit Hauptbahnhof.

### Was sich für die Bots geändert hat

- Die Küstensuche erfasst die gesamte Kutschenreichweite und probiert bei
  einem abgelehnten Bauplatz weitere Ecken. Steg, gegebenenfalls neue
  Kutsche und Anschluss werden zusammen gebucht. Das Netz ist ab der
  Folgerunde nutzbar.
- Verbundene Lager behalten den Stammvorrat für eine Runde. Bei drohender
  Unterversorgung können Schreiner pausieren, sobald genug Bretter für den
  Ausbau vorhanden sind. Ein versorgter, freier Steg kann schon vor dem
  Hauptbahnhof importieren.
- Bots prüfen auf einer Kopie des Zuges, ob der Hauptbahnhof mit den
  laufenden Erträgen versorgt wäre. Sie prüfen bei Bedarf auch die
  Modernisierung der Betriebe und ein Synthetik-Kohlewerk. Bei zu engem
  Abstand prüfen sie im Frieden einen Umzug auf eine Nachbarecke.

### Messung und Grenzen

Die Zeile `Reform in Runde` im Simulator erfasst den Auslandsbestand vor
der Umstellung. Bei Startwert 8 waren das 55,981315 von 111 kg. Nach dem
Wechsel weist die Goldbilanz nur noch 55 volle Kilogramm im Ausland aus.
Außerdem kann das Gold ausgeschiedener Reiche erst bei der Reform ins
Ausland gelangen. Der spätere Stand ist daher für die Schwellenprüfung
ungeeignet. Die 50-Prozent-Regel blieb unverändert.

Der Simulator prüfte die Goldbilanz und den Wiederaufbau aus den Ereignissen.
Die Versorgung beim Ausbau garantiert keine durchgehende Versorgung über
200 Runden. In den Partien 8 und 15 blieb bis Runde 200 jeweils eine private
Anleihe offen, mit 1,24 bzw. 0,30 Mark Nennwert. Die Ergebnisse beziehen
sich auf die fünf ausgewählten Problemfälle.

## Ursprünglicher Münztest

Der [Lauf mit 32 Startwerten](MUENZTEST.md) erreichte in fünf Fällen keinen
Fiatstandard. Die folgende Tabelle bezieht sich auf den damaligen Simulator.
Alle Plätze einschließlich „Spieler 1“ waren botgesteuert. Alle fünf Partien
wurden bis zum Ende von Runde 200 nachgespielt und aus den Ereignissen
wiederaufgebaut.

| Startwert | Erste Goldrunde | Ausland zu Beginn (kg) | Ausland nach 200 (kg) | Gesamt (kg) | Anteil | Bis 50 % fehlten (kg) | Warenimporte |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 8 | 81 | 10 | 10 | 224 | 4,46 % | 102 | 0 |
| 10 | 70 | 18 | 18 | 235 | 7,66 % | 99,5 | 0 |
| 14 | 54 | 16 | 47,431045 | 251 | 18,90 % | 78,068955 | 18 |
| 15 | 23 | 6 | 6 | 27 | 22,22 % | 7,5 | 0 |
| 31 | 69 | 19 | 14,4 | 116 | 12,41 % | 43,6 | 0 |

Die Reform prüft am Rundenende, ob mindestens die Hälfte des bereits
geförderten Goldes im Ausland liegt. Die Fehlmenge gilt bei gleichbleibendem
Gesamtbestand. Jedes weitere im Inland geförderte Kilogramm erhöht das Ziel
um 0,5 kg. Die Auswertung nutzt `Kapitelstand.goldanteil()` einschließlich der
Milligramm in Münzen. Das frühere Konsolenprotokoll zeigte beim Ausland
nur ganze Kilogramm. Die Startbestände im Ausland stammen in allen fünf
Partien aus Schenkungen im Rohstoffstandard.

## Was die Bots am Handel hinderte

Die damalige KI plante den Steg nur kurz vor dem Ende des Rohstoffstandards.
Sie verlangte mindestens sechs Bretter und suchte nur im Umkreis des eigenen
Markts. Später prüfte sie Münzimporte erst mit einem Hauptbahnhof. Die
Spielregel erlaubt dafür bereits einen versorgten Steg ohne
Blockade. Die KI kaufte pro Zug höchstens eine Einheit einer Ware mit Bestand
unter sechs. Sie prüfte Kohle, Stämme, Nahrung, Eisen, Ziegel und Bretter.
In diesen fünf Läufen gab es weder Warenexporte noch Stegtausch. Kein
vorhandener Steg war bei den untersuchten Zuganfängen im Goldstandard blockiert.

- **8 und 10** hatten jeweils zwei per Kutsche angeschlossene Stege.
  Marktplatz und Steg brauchten zusammen drei Stämme. In Runde 200 zeigte
  die Zugabrechnung jeweils einen Stamm Ertrag und keinen Vorrat. Für den
  Hauptbahnhof warteten die Bots auf drei Nahrung, hatten aber nur zwei.
  Die Renovierung kostete tatsächlich drei Bretter und zwei Ziegel. In einer
  Kopie des jeweiligen Zugbeginns war sie an allen vier Märkten erlaubt und
  die Vorschau meldete danach für diese Runde Markt und Steg als versorgt.
  Spieler 1 besaß am Ende 191 bzw. 145 GM. In beiden Partien wuchs der
  Gesamtbestand im Goldstandard um ein Kilogramm pro Runde.
- **14** hatte zwei aktive Importeure. Bot 2 kaufte sieben und Bot 4 elf
  Einheiten, zusammen 17 Stämme und eine Nahrung in Runde 55 bis 65.
  Die bezahlten 32,15 GM enthielten 31,431045 kg Gold. Am Ende von Runde 65
  lagen 47,431045 von 116 kg im Ausland, also **40,89 %**. Danach stieg der
  Gesamtbestand um 135 kg. Den Käufern blieben 0,34 und 0,26 GM. Die
  günstigste Einheit kostete am Ende 1,30 GM. Spieler 1 hatte 200,07 GM,
  aber sein Steg war unversorgt. Die Gegenprobe für den Hauptbahnhof in
  Runde 56 und 200 scheiterte am Mindestabstand von vier Kanten.
- **15** hatte einen versorgten Steg bei Bot 4. Sein Guthaben von 1 GM
  reichte für keine der sechs Waren. Spieler 1 hatte 12 GM und einen
  Hauptbahnhof ohne Steg. Im einzigen Bauzeitfenster in Runde 22 waren
  fünf Bretter vorhanden. Die KI wartete auf sechs. Bau und Anschluss
  waren in der Gegenprobe an einer vier Kanten entfernten Küstenecke möglich.
  Bot 1 hatte 8 GM, aber wieder nur zwei Nahrung und einen unversorgten Steg.
- **31** hatte keinen Hauptbahnhof. Der einzige Steg gehörte Spieler 1,
  dem auch Kohle und Nahrung für die KI-Ausbauschwelle fehlten. Für Bot 1
  mit zuletzt 73,60 GM lieferte die Küstensuche in 42 geeigneten Zügen
  keinen Treffer. Der Filter erlaubte vier bis neun Kanten, doch die
  vorab erzeugte Feldliste enthielt die passenden Ecken nicht. In Runde 68
  gelangen Bau und Anschluss an einer sieben Kanten entfernten Ecke in der
  Gegenprobe. In Runde 81 erhielt Bot 1 für den Abriss der Goldgrube 197
  eine Erstattung von 4,60 GM aus dem Ausland. Dadurch sank das Auslandsgold
  von 19 auf 14,4 kg.

Die Gegenproben verwendeten einzelne reguläre Aufträge in Kopien der
Spielstände. Sie belegen die Machbarkeit im jeweiligen Zug. Ob der Ausbau
dauerhaft trägt und wann die Reform folgen würde, bleibt offen. Bei den
drei zahlungsarmen Importeuren in den Partien 14 und 15 scheiterten in den
letzten fünf Runden alle sechs getesteten Einzelimporte am Guthaben.

## Vergleich mit privaten Anleihen

Im späteren Arbeitsstand wurden dieselben fünf Startwerte mit und ohne
Anleiheentscheidungen der Bots bis Runde 200 gespielt. Im Kontrolllauf
waren nur die Aufrufe von `importAnleihe` und `privateAnleiheKaufen` in
`KapitelBot.kt` deaktiviert. In diesem Arbeitsstand unterscheiden sich die
Partien 14 und 31 bereits **ohne** Anleihen vom ursprünglichen Münztest.
Deshalb stehen die Kontrollwerte hier gesondert. Import und Export zählen
Wareneinheiten im Goldstandard.

| Startwert | Importe ohne → mit Anleihen | Exporte mit Anleihen | Private Käufe | Ausland ohne → mit Anleihen (kg) | Gesamt (kg) | Anteil mit Anleihen |
|---:|---:|---:|---:|---:|---:|---:|
| 8 | 0 → 0 | 0 | 0 | 10 → 10 | 224 | 4,46 % |
| 10 | 0 → 0 | 0 | 0 | 18 → 18 | 235 | 7,66 % |
| 14 | 22 → 43 | 107 | 22 | 57,526323 → 57,152003 | 262 | 21,81 % |
| 15 | 0 → 20 | 92 | 20 | 6 → 5,3437 | 27 | 19,79 % |
| 31 | 0 → 0 | 0 | 0 | 19 → 19 | 102 | 18,63 % |

Alle 42 Anleihen waren am Ende getilgt. In Partie 14 kam es dreimal zu
Verzug. Die Käufer übertragen bereits vorhandene Münzen im Inland. Bei der
Rückzahlung verkaufen die Schuldner nötigenfalls Überschüsse ins Ausland.
Damit fließt Gold zurück. In beiden Partien mit Anleihen lag dadurch trotz
zusätzlicher Importe am Ende etwas weniger Gold im Ausland als im Kontrolllauf.
In den übrigen drei Partien fehlte der Zugang für die Importstrategie.
Keiner der fünf Startwerte erreichte im Vergleichslauf die 50-Prozent-Schwelle.

Die Schwelle und die Ausbauentscheidungen blieben für diesen
Anleihenvergleich unverändert. Die Änderungen an der Standortplanung
wurden erst im Nachtest zu Beginn dieses Berichts wirksam.

### Wiederholen

Der aktuelle Simulator gibt das Auslandsgold mit Nachkommastellen, den
Anteil und die Zahl der privaten Käufe im Goldstandard aus. Der folgende
Befehl verwendet jeweils den lokalen Quellstand.

```bash
for startwert in 8 10 14 15 31
do
  ./gradlew :tools:simulation:run --args="--kapitel $startwert 200"
done
```

Der ursprüngliche Lauf verwendete die lokal erhaltene Distribution
`tools/simulation/build/muenztest/install/simulation`. Ihre SHA-256-Prüfsummen
dienen der Zuordnung zu den alten Messwerten.

```
aeaee0276ca8b489fcf0ddb295812a3d5c9dc2b85271b264fb3a440ebf6dc66b  simulation.jar
f4b3830d69ea861fa35478c85b48169e3c8289920516edcd1b6c0cc16e035900  domain.jar
a4e3d0d8b24448f94c171d6939d6327995e16bdb3a60e616c8fb7a815087742e  application.jar
```
