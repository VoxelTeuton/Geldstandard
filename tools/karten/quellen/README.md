# Kartenquellen und Reproduktion

## Aktuelle Erdvorlagen

`python3 tools/karten/generiere_erdkarten.py` erzeugt die 24 flachen Erdvorlagen
offline aus `erdkarten-land.json` und `erdkarten-regionen.json`. Das Skript
benötigt Shapely 2.1 oder neuer, NumPy und Pillow. Mit `--vorschau tools/karten/build` erzeugt es
zusätzlich Kontrollbilder. Die Vorlagen werden gemeinsam von Android und der
Simulation geladen.

Die Küsten stammen aus den [Natural-Earth-Länderpolygonen 1:10m](https://github.com/nvkelso/natural-earth-vector/blob/v5.1.2/geojson/ne_10m_admin_0_countries.geojson)
([Public Domain](https://www.naturalearthdata.com/about/terms-of-use/)).
`--natural-earth /pfad/zu/ne_10m_admin_0_countries.geojson` baut die lokale
Küstenquelle neu auf. Staatsgrenzen sind aufgelöst. Die Kontur wurde mit 0,11°
Toleranz vereinfacht und ausgewählte große Binnenseen wurden angenähert.
Kleine Inseln und Meerengen werden im Dreiecksraster vereinfacht.
Jedes Landdreieck teilt mindestens eine Kante mit einem anderen
Landdreieck. Bei Einzeldreiecken wird die Küste um ein benachbartes
Dreieck ergänzt, wenn es zu mindestens einem Viertel von derselben
Landmasse bedeckt ist. Bei wichtigen Inselankern reicht die Nähe zur
Quellküste. Blockiert eine Meerenge die Ergänzung direkt am Anker, kann
die Insel als Dreieckspaar leicht versetzt werden. Fehlt eine passende
Lage, wird das Einzeldreieck entfernt.

Anschließend wird die Küstenlinie an den Gitterecken geglättet. An einer
Küstenecke bilden die sechs Dreiecke genau einen Land- und einen
Wassersektor mit je zwei bis vier Feldern. Damit erfüllt jede Küstenecke
die Geländevoraussetzung für einen Hafen. Im Landesinneren liegen sechs
Landfelder an einer Ecke. Die Glättung erhält die Landwege über Panama, den Sinai und
die Pyrenäen. Auf Globus, Eurasien-Afrika und allen Europakarten
bleibt eine durchgehende Kette von Wasserfeldern mit gemeinsamen Kanten
vom Atlantik durch die Straße von Gibraltar und die Straße von Sizilien
bis ins östliche Mittelmeer frei. Kleine benannte Inseln erhalten bei genügend
Platz mindestens ein Hexagon. Für Feuerland bleibt dabei ein Wasserrand
zum Festland frei.

- **Globus** zeigt die Erde vom Nordpol in der Brettmitte bis 60° Süd.
  Das Gradnetz lässt in den Ozeanen mehr Verzerrung zu, damit die
  Kontinente ihre Proportionen weitgehend behalten. Antarktis und Südpol
  entfallen. Am äußeren Rand des Hexagons liegt Wasser.
- **Europa** zeigt einen Ausschnitt mit Mittelpunkt bei 14° Ost und 52° Nord.
  Ein Wasserstreifen umgibt den Ausschnitt. Die Kennung `europa-regional`
  hält die historischen Eurasien-Vorlagen mit Präfix `europa-` verfügbar.
  Europa, Globus und die Erdkugel verwenden zusätzliche Gelände- und
  Rohstoffregionen aus `erdkarten-regionen.json`.
- **Amerikanischer Doppelkontinent** reicht von Alaska und Grönland über
  Mittelamerika und die Karibik bis nach Feuerland. Norden liegt oben.
- **Eurasisch-afrikanischer Doppelkontinent** umfasst Europa, Asien und ganz
  Afrika sowie Madagaskar und südostasiatische Inseln bis Neuguinea. Norden
  liegt oben.

| Auflösung | Globus-Radius | Europa-Radius | Amerika-Radius | Eurasien-Afrika-Radius |
|---|---:|---:|---:|---:|
| Kompakt | 46 | 22 | 25 | 28 |
| Klein | 56 | 28 | 31 | 34 |
| Mittel | 65 | 34 | 37 | 40 |
| Groß | 75 | 40 | 43 | 46 |
| Kontinental | 84 | 46 | 49 | 52 |
| Kontinental erweitert | 145 | 80 | 85 | 90 |

Die Fläche wächst mit dem Quadrat des Radius. Für die erweiterte Größe
wird der bisherige Maßstab mit √3 multipliziert und auf ganze Kanten
gerundet. Beim Globus erfolgt die Rundung vor dem Zuschlag für die Ozeane.

Mit diesen Befehlen lassen sich nur die fünf erweiterten Karten einschließlich
Westeros neu erzeugen. Der letzte Schritt ergänzt Gold auf den jeweils freien
Landfeldern nahe den festen Ankern und lässt Karten mit Gold unverändert.

```sh
python3 tools/karten/generiere_erdkarten.py --aufloesung kontinental-erweitert
python3 tools/karten/generiere_vorlagen.py --aufloesung kontinental-erweitert
python3 tools/karten/goldvorkommen.py
```

Zu den bisherigen Goldregionen kommen auf dem erweiterten Globus je ein
Vorkommen in Amerika, Eurasien-Afrika und Ozeanien hinzu. Damit enthält er
15 Goldfelder. Die drei erweiterten Regionalkarten enthalten jeweils sechs.

Für Europa, Globus und den Planeten Erde in allen Größen genügen diese Befehle.

```sh
python3 tools/karten/generiere_erdkarten.py --familie europa-regional --familie globus
python3 tools/karten/goldvorkommen.py
python3 tools/karten/generiere_kugel.py
```

### Projektion des Globus

Für den Globus wächst der Brettradius gegenüber dem bisherigen Maßstab
um 35 %, auf ganze Kanten aufgerundet. Das Ausgangsnetz verwendet im
Norden die Lambert-Azimutalprojektion. Ab 30° Nord haben die Breitenkreise
bis zum südlichen Rand gleichmäßige Abstände. So bleibt von innen nach
außen Platz für Patagonien und das südliche Afrika.

`globusprojektion.py` passt dieses Netz in 5°-Zellen an. Es schätzt den
Landanteil pro Zelle an 100 Punkten und gewichtet auch schmale Küsten
und Inseln. An Land zählen die örtlichen Längenverhältnisse und Winkel
besonders stark. Auf See kann das Netz dafür größere Abstände zulassen.
Nur die Polarkappe ab 75° Nord und der äußere Ring bleiben fest. So lässt
sich auch Europa anpassen. Die Projektion bleibt eine Annäherung.
Hin- und Rückrechnung verwenden dieselben Dreiecke, damit Küsten, Gelände
und Rohstoffregionen zusammenpassen.

`python3 tools/karten/test_globusprojektion.py` prüft die Rückrechnung,
den Übergang an der Datumsgrenze und das Verhältnis der Maßstäbe entlang
und quer zu Nordamerika, Südamerika, Europa, Afrika, Asien und Australien
vor der Rasterung. Der Vergleich gilt für die ausgewählten Messstrecken.

### Meerengen und Landbrücken

`python3 tools/karten/generiere_kugel.py` erzeugt vier eigenständige Erdkugeln.
Bei Radius 30 korrigieren geografische Stützpunkte nach dem Glätten die Landbrücke
über Mexiko und Panama sowie beide Ufer mehrerer Meerengen. Kleine Inseln
brauchen mindestens einen vollständigen Dreiecksring. Großbritannien liegt
deshalb etwas weiter nördlich, Irland weiter westlich und Feuerland weiter
südlich. Das Kaspische Meer und die Großen Seen belegen je einen Ring.

Für Radius 60, 120 und 240 wertet `erdkugel.py` sieben Punkte je Dreieck
direkt auf der Kugel aus. Das Netz läuft über die Datumsgrenze hinweg.
Die Küstenglättung erhält die Landbrücken und Schifffahrtswege. Die zwölf
ursprünglichen Ikosaederecken haben fünf Nachbarn, alle anderen sechs.
Bei Radius 60 sind Irland und Taiwan etwas versetzt. Die Geländearten und
Rohstoffregionen werden für jeden Radius neu zugeordnet.

`erdkugel-regionen.json` enthält vereinfachte Flächen aus den
[physischen Vektordaten von Natural Earth](https://www.naturalearthdata.com/downloads/10m-physical-vectors/)
(Public Domain). Zur Reproduktion die drei Dateien
`ne_10m_geography_regions_polys.geojson`, `ne_10m_glaciated_areas.geojson`
und `ne_10m_lakes.geojson` aus [Version 5.1.2](https://github.com/nvkelso/natural-earth-vector/tree/v5.1.2/geojson)
zusammen ablegen und `python3 tools/karten/erdkugel_quellen.py /pfad/zum/ordner`
ausführen. Gebirgszüge, Hochland, Wüsten und Feuchtgebiete dienen als
Spielregionen. Wald- und Sumpfgürtel bleiben schematisch. Für Sibirien und
Südostasien ersetzen regionale Verläufe die Rechtecke der alten Eurasienkarte.

Für Europa und die Nordpolkarte reserviert `generiere_erdkarten.py` Wasserwege
zur Adria, zur Ostsee und ins Schwarze Meer. Die Nordpolkarte erhält außerdem
Zufahrten zum Roten Meer und zum Persischen Golf. Bei der kleinsten
Größe weichen die Britischen Inseln gemeinsam nach Westen aus.

`python3 -B -m unittest discover -s tools/karten` prüft unter anderem die
ausgelieferten Raster. `test_meerengen.py` sucht in lokalen Korridoren
zusammenhängende Wasserwege durch 22 Passagen und einen Landweg über
Mittelamerika. Zwei Felder müssen dazu eine Kante teilen. `KugelnetzTest`
prüft zusätzlich alle vier Kugelgrößen im Spielmodell, darunter die
Beringstraße, den Ärmelkanal, Gibraltar und die Verbindung von Alaska
über Panama bis nach Patagonien.

### Rohstoffregionen

Die Liste der Rohstoffregionen verwendet geografische Mittelpunkte und
angenäherte Ausdehnungen. Pro Region wird ein geeignetes Rasterfeld in der
Nähe reserviert. Größere Regionen belegen in feineren Auflösungen mehrere
Felder. Die jeweilige Ressource ist auf Land abbaubar, auch im Tiefland
(Kartenformat 5).

- Eisenerz orientiert sich an bekannten Lagerstätten wie dem Labrador Trough,
  Carajás und dem Pilbara. [Geological Survey of Canada](https://publications.gc.ca/collections/collection_2016/rncan-nrcan/M40-49-8-8-eng.pdf)
- Kohle folgt Förderregionen wie den Appalachen und dem Powder River Basin.
  [U.S. Energy Information Administration](https://www.eia.gov/energyexplained/coal/where-our-coal-comes-from.php),
  [USGS World Coal Quality Inventory](https://www.usgs.gov/centers/geology-energy-and-minerals-science-center/science/world-coal-quality-inventory)
- Rohöl liegt in ausgewählten Förderbecken an Land, unter anderem im
  Orinoco-Gürtel und in Westsibirien. [EIA Venezuela](https://www.eia.gov/international/analysis/country/VEN),
  [EIA Russland](https://www.eia.gov/international/content/analysis/countries_long/russia/)
- Lehm liegt vor allem in Flussauen, Lössregionen und glazialen Tiefländern.
  [USGS zu Lehm und Ziegelton](https://pubs.usgs.gov/bul/0624/report.pdf)

Für Bohrinseln setzt der Generator in jeder Größe sechs Wasserölvorkommen
auf Amerika und acht auf Eurasien-Afrika. Der Globus vereint diese Orte mit
zwei weiteren vor Australien. Der Generator wählt jeweils ein küstennahes
Wasserfeld mit Verbindung zum offenen Meer.

Gelände und Rohstoffmengen sind für das Spiel abstrahiert. Die Gebiete
sind keine vollständigen Vegetations-, Förder- oder Reservenkarten.

## Westeros und historische Kartenvorlagen

Westeros ist mit sechs Größen im Kartenkatalog verfügbar. Die bisherigen
Ressourcen-IDs bleiben erhalten. Europa / Eurasien und Inselreich sind
weiterhin über ältere Verweise ladbar. Gespeicherte Spielstände enthalten
ihre eigene Karte.

`python3 tools/karten/generiere_vorlagen.py` erzeugt die sechs Westeros- und
fünf Europa-Vorlagen offline aus den hier gespeicherten Geometrien.
Benötigt Python 3, Shapely 2 und Pillow.
Ausgabe: `core/domain/src/main/resources/karten/vorlagen/`. Prüfabbildungen und
Regionsanker: `tools/karten/build/` (nicht versionierte Bauartefakte).

### Europa / Eurasien

Quelle: [Natural Earth 5.1.2, Länderpolygone 1:10m](https://github.com/nvkelso/natural-earth-vector/blob/v5.1.2/geojson/ne_10m_admin_0_countries.geojson).
Die Daten sind [Public Domain](https://www.naturalearthdata.com/about/terms-of-use/).
Die Länderpolygone dienen ausschließlich der Auswahl des geografischen Raums;
politische Grenzen werden nicht dargestellt.

Auswahl: Europa und Asien, zusätzlich Afrika nördlich 18° N für den historischen
byzantinischen Mittelmeerraum (einschließlich Nordafrika und Levante).
Ausschnitt: 26° W bis 191° O, 11° S bis 84° N. Russische Polygone westlich des
Datumswechsels werden um 360° verschoben: Tschukotka bleibt neben Sibirien.
Der Ausschnitt umfasst das gesamte heutige Russland einschließlich seiner
arktischen Inseln; kleine Inseln können im groben Raster entfallen.
Ausgangspolygone werden mit 0,035° Toleranz topologieerhaltend vereinfacht.

Darstellung: equirektangulär, horizontaler Faktor cos(40°), gleichmäßiger Maßstab
für beide Brettachsen, 10 % Randreserve. **Norden liegt bei negativen Zeilen bzw.
negativem Brett-Z**; Osten bei positivem Brett-X. Der Kartenausschnitt passt
vollständig ins Hexagon. Es werden keine Landesgebiete am Hexagonrand abgeschnitten.
Gelände ist eine dokumentierte spielerische Annäherung (Gebirgszüge, Waldgürtel,
Wüsten und Sümpfe in `europa.json`), keine vollständige Vegetationskarte.

### Westeros

Quelle: [mapbox/GOT-Inspired-Map, GoTRelease](https://github.com/mapbox/GOT-Inspired-Map/tree/master/GoTRelease),
Layer `got_continents`, `got_islands` und `got_regions`; abgerufen am 19.09.2026.
Küstenautoren: **Tear**, **theMountainGoat**, GIS-Aufbereitung **cadaei**.
Welt und Orte © **George R. R. Martin**.
[Quellen- und Lizenzbeschreibung](https://github.com/triestpa/Atlas-Of-Thrones/blob/master/attribution.md).

Die Quelldaten sowie die daraus abgeleiteten Westeros-Kartendaten in diesem
Repository stehen unter **[CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/)**:
Namensnennung, nichtkommerziell, Weitergabe unter gleichen Bedingungen.
Diese Lizenz betrifft die Westeros-Kartendaten, nicht den übrigen Programmcode.
Die Quellenangabe erscheint auch im Auflösungsdialog.

Änderungen: auf Westeros und zugehörige Inseln beschränkt (ohne Sommerinseln),
Polygone mit 0,025 Einheiten Toleranz vereinfacht, auf sechs Dreiecksraster
übertragen, Berge/Wüsten/Sümpfe spielerisch ergänzt. Der äußerste Norden ist in
der Fan-Geometrie spekulativ und keine Behauptung einer vollständig bekannten
offiziellen Weltkarte. Enthalten sind u. a. Bäreninsel, Skagos, Eiseninseln,
Arbor, Drachenstein und Tarth. Die Küstenglättung erhält den Landweg von
Norden bis Dorne und den Seeweg aus der Bucht nördlich von Dorne ins
offene Meer. Jede der sechs Inselgruppen erhält mindestens ein
Hexagon mit freiem Wasserrand. Great Wyk und Pyke können sich ein Hexagon teilen.

Die Westeros-Vorlagen enthalten feste Rohstoffvorkommen im Kartenformat 5.
Die Abbaugebiete sind für das Spiel gesetzt. Die Mittelpunkte bleiben in
allen Größen gleich, größere Raster bilden jedes Gebiet mit mehr Feldern
ab. Die Eiseninseln enthalten Eisenerz. Bohrinseln sind an fünf Stellen
im küstennahen Meer möglich. Kontinental erweitert enthält zwei Goldfelder.
Klein, Kontinental und Kontinental erweitert enthalten zusätzlich Lehm am
Waldrand, damit nach der Vereisung im Norden genug Startplätze bleiben.

## GoT-Weltkarten

`python3 tools/karten/generiere_got.py` erzeugt offline aus `got-welt.json`
die Weltkarte und die Nordpolkarte in je sechs Größen sowie den Kugelglobus
mit Radius 30. Für Radius 60, 120 und 240 unterteilt die Spiellogik jedes
Dreieck der jeweiligen Basiskugel. Die größeren Radien erhöhen die Zahl der
Spielfelder, die geographischen Details stammen weiterhin aus dem Grundraster.

Die Welt und die Orte stammen von © George R. R. Martin. Die Fan-Geometrie
von Tear und theMountainGoat beruht teilweise auf Wertheads Entwurf.
cadaei bereitete die GIS-Daten auf. Quelle ist die
[Speculative World Map von 2015](https://github.com/mapbox/GOT-Inspired-Map/tree/master/GoTRelease).
Für `got-welt.json` wurden die Polygone aus `got_continents`, `got_islands`,
`got_landscape` und die Rote Wüste aus `got_regions` auf 0,09 Einheiten
vereinfacht, auf drei Nachkommastellen gerundet und Kleinstflächen ausgelassen.
Für die Quelldaten und die abgeleiteten GoT-Spielkarten gilt
[CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/).
Eine Weitergabe erfordert Namensnennung, nichtkommerzielle Nutzung und
dieselbe Lizenz. Siehe auch die [Lizenz der Quelle](https://github.com/mapbox/GOT-Inspired-Map/blob/master/GoTRelease/LICENSE.md).

Die Fan-Karte bricht an den Blatträndern ab. Die Küsten im hohen Norden,
im Osten von Essos und im Süden von Sothoryos sowie Ulthos, Groß-Moraq und
Leng sind freie Spielentwürfe. Der Generator verschiebt Sothoryos fünf
Karteneinheiten nach Süden, damit die Meerenge vor Qarth offen bleibt.
Die Ausdehnung des [Eislands jenseits der Mauer](https://awoiaf.westeros.org/index.php/Lands_of_Always_Winter)
ist eine Spielannahme. Die Weltkarten und die Regionalvorlage Westeros
verwenden dieselbe nördliche Küste und Eisgrenze. Der Regionalausschnitt
endet weiterhin am bisherigen Blattrand.

Auf der Nordpolkarte liegt der Pol im Eis von Westeros. Der Generator
dreht und verschiebt jede Landmasse als Ganzes und verwendet für alle
denselben Maßstab. So entstehen längere Seewege. Kleine Unterschiede
der Küsten entstehen beim Einpassen in das Dreiecksraster. Das Gradnetz
der Kugel und die Lage des Pols sind frei gewählt.

## Eis auf den Erdkarten

Die Eisregionen in `erdkarten-regionen.json` approximieren das Inlandeis
Grönlands, arktische Inseln und einzelne Hochgebirgsgletscher.
Nur bereits vorhandene Landdreiecke in diesen Regionen erhalten Eis.
Die Erdkugel nutzt die oben beschriebenen Gletscherflächen.
`python3 tools/karten/generiere_kugel.py` ergänzt dort
die Antarktis aus `antarktis.json`. Die Küste südlich von 60° Süd stammt aus
[Natural Earth 1:110m, Version 5.1.2](https://github.com/nvkelso/natural-earth-vector/blob/v5.1.2/geojson/ne_110m_land.geojson)
(Public Domain), vereinfacht auf 0,25°. Die ehemalige Europakarte und
Inselreich bleiben als historische Vorlagen unverändert.

### Rastertopologie und Auflösungen

Alle Größen derselben Familie nutzen dieselbe Geometrie und Projektion.
Rasterzentren bestimmen zunächst Land/Wasser. Benannte Regionsanker verhindern,
dass wichtige kleine Regionen zwischen Rasterzentren verschwinden. Inselanker
dürfen bei geringer Auflösung um höchstens 1,6 Kantenlängen versetzt werden.
Zwischen unterschiedlichen Inseln und dem Festland bleiben Wasserfelder.
Schmale Festlandverbindungen werden über einen gewichteten, küstennahen Pfad
erhalten (höchstens 1,5 Kantenlängen Abstand von der Originalkontur).
Dadurch verändert sich die Küste lokal um einzelne Dreiecke; es werden keine
symmetrischen Fantasiekontinente oder zufälligen Landbrücken erzeugt.

| Auflösung | Eurasien-Radius | Westeros-Radius | Spielerempfehlung |
|---|---:|---:|---|
| Kompakt | 22 | 13 | 3–4 |
| Klein | 28 | 17 | 3–5 |
| Mittel | 34 | 21 | 4–6 |
| Groß | 40 | 25 | 5–7 |
| Kontinental | 46 | 29 | 6–7 |
| Kontinental erweitert | – | 50 | 6–7 |

Alle Größen erlauben weiterhin 3–7 Spieler. Empfehlungen beziehen sich auf
Raum und Weglängen, nicht auf eine gemessene Balancegarantie. Historische
Europa-Ressourcen-IDs bleiben stabil. Bereits gespeicherte Partien behalten
ihre eingebettete Karte. Android und Simulation nutzen denselben Katalog;
die veralteten Android-Assetkopien wurden entfernt.
