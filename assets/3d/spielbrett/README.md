# Prozedurale Spielbrett-Modelle mit Geometry Nodes

Das Manifest enthält 46 Spielbrett-Objekte und sechzehn Rohstoff-Motive aus
Quadern, Dreiecksprismen, Kegeln, Zylindern und facettierten Icosphären.
Alle Modelle entstehen vollständig in echten Geometry-Nodes-Bäumen aus leeren
Träger-Meshes. Flache Flächen, einfache Materialfarben, keine Texturen.
Erstellt mit Blender 5.2.2 und 5.3.0, die Dreieckszahlen stehen im Manifest.

## Dateien

- `spielbrett_geometry_nodes.blend`: alle Modelle als benannte Objekte in eigenen
  Collections, angeordnet als beschrifteter Katalog. Die Modifier sind nicht angewandt.
- `glb/`: jedes Modell einzeln als ausgewertete glTF-2.0-Binärdatei, ohne Kamera
  und Licht. Das glTF-Format enthält die fertige Geometrie; die Node-Bäume sind
  in der Blender-Datei gespeichert.
- `vorschau.png`: gerenderte Gesamtübersicht.
- `ansichten/`: die bisherigen 34 Spielbrett-Objekte aus vier Blickrichtungen.
- `rohstoffe_vorschau.png`: Detailübersicht der sechzehn Rohstoff-Modelle.
- `rohstoffe_ansichten/`: die sechzehn Rohstoffe aus vier Blickrichtungen.
- `manifest.json`: Typzuordnung, Dateipfade, Maße und Geometrieumfang.

Das Manifest deckt 27 `BauteilTyp`-Werte, beide `KriegsEinheitTyp`-Werte,
die fünf Geländearten, Wasser, Teich, vier Rohstoffvorkommen, die generische
Abbaueinheit, eine Markierung und sechzehn `Rohstoff`-Werte ab. `SpielObjektForm.SCHIENE` entspricht
`EISENBAHNLINIE`. Die Typen aus den Domänen-Enums werden beim Erzeugen abgeglichen.

## In Blender verwenden

`spielbrett_geometry_nodes.blend` öffnen. Im Outliner liegt jedes Modell unter
`SPIELBRETT_MODELLE` in seiner eigenen Collection. Die separate Collection
`PRAESENTATION_nicht_exportieren` enthält Beschriftung, Boden, Kamera und Licht.
Die sechzehn Objekte liegen in `ROHSTOFF_MODELLE`, mit Namen wie
`ROHSTOFF_STAMM` und zugehörigen Node-Bäumen wie `GN_ROHSTOFF_STAMM`.
Die zweite Szene `ROHSTOFF_VORSCHAU` zeigt ausschließlich diese Modelle.

Die Motive folgen den tatsächlich verwendeten Icons unter
`apps/android/src/main/res/drawable/rohstoff_*.webp`: Fleisch, Wollknäuel, Fisch, Getreideähren, Mehlsack, Nahrung im Korb, Lehm im Sack,
Ziegelstapel auf Palette, gebündelte Holzstämme, gestapelte Bretter, Rohöl-/Schweröl-/Dieselfässer,
Kohle in einer Kiste, Stahlbarren auf Palette und Eisenerz in einer Kiste.
Die Ölsorten unterscheiden sich durch Materialfarben und plastische Warnschilder
an Vorder- und Rückseite; der Stamm hat helle Schnittflächen an beiden Enden.
Korb- und Sackränder entstehen aus Curve Circle und Curve to Mesh.
Die Icon-Quelldateien sind im Manifest und an den Objekten als `icon_vorlage` hinterlegt.

Ein Objekt auswählen und im Modifier `Prozedurales Spielbrett-Modell` die Faktoren
`Breite`, `Tiefe`, `Hoehe` und `Drehung` verändern. Die Material-Eingabe `Spielerfarbe` steuert
die entsprechend markierten Bauteile. Modelle ohne solche Bauteile verwenden
ihre festen Materialfarben.

Im Arbeitsbereich **Geometry Nodes** den zugehörigen Baum `GN_<SPIELTYP>` bearbeiten.
Jeder Grundkörper liegt in einem beschrifteten Frame; die Frames sind in drei
Spalten angeordnet. Würfel und Kegel entstehen durch Mesh-Primitive-Nodes.
Transform Geometry, Set Material und Join Geometry setzen die Einzelteile zusammen.
Der unterste Punkt wird über Bounding Box dynamisch auf Z=0 gesetzt. Die Bäume
enthalten keine Object-Info-Verweise auf fertige Meshes.

Bahnhof und Großbahnhof nutzen die Gruppe `GN_Modul_Gebaeude_rundum`.
Dieselben Eingaben für Breite und Tiefe steuern Baukörper und Dach.
Die Fenster in der Front und an den Seiten sowie die Türen vorn und hinten
sind Öffnungen in den Wänden. Stahlstützen tragen das Vordach am Bahnsteig.
Der Großbahnhof hat ein zusätzliches Lichtband auf dem Dach. Die Kaispeicher
der beiden Häfen haben breite, gegenüberliegende Ladetore und ein Seitenfenster.

`GN_Form_Satteldach` und `GN_Form_Turmdach` verformen einen geschlossenen Würfel
mit Set Position und Merge by Distance zu einem Satteldach bzw. einer Pyramide.
Die Dachfläche ist mittig ausgerichtet und hat exakt die Maße
`Breite + 2 × Überstand` und `Tiefe + 2 × Überstand`; der Satteldachfirst läuft
entlang der X-Achse. Es gibt keine Extrusion mit einer festen Länge mehr.
Die zusätzlichen Modifier-Parameter `Dachhoehe` und `Dachueberstand` steuern
alle Dächer eines Objekts gemeinsam. Der Überstand ist vor der globalen Skalierung
in Metern angegeben; die Dachhöhe ist ein Faktor.

Auch die anderen Formen wurden für die Rundum-Ansicht angepasst: Schiffe haben
ein geschlossenes, nach unten verjüngtes Rumpfvolumen mit passendem Deck;
Aufbauten sitzen auf dem Deck. Häfen und Minen haben räumliche Konstruktionen,
der Bohrturm Querstreben und die Bank Säulen an Vorder- und Rückseite.

Die Modelle sind in der Katalogdatei räumlich verteilt und für die Vorschau um
35° gedreht. Für den Einsatz einzeln
das gewünschte GLB importieren: dort liegt der Ursprung bereits in der Bodenmitte.
Alternativ ein Objekt aus dem Katalog duplizieren und Position sowie Rotation auf null setzen.
Die Materialfarbe `Spielerfarbe` lässt sich nach Bedarf ändern.

Blender verwendet Z als Höhenachse; die GLBs verwenden gemäß glTF Y als Höhenachse.
Längliche Modelle zeigen in Blender entlang +X. Eine Blender-Einheit entspricht
einem Meter; die Objekte sind schematische Spielfiguren und müssen für die
Spielbrett-Geometrie passend skaliert werden. Geländefelder sind gleichseitige
Dreiecke, der Teich ist ein sechseckiges Sonderfeld. Rohstoffvorkommen werden
als eigenständige Auflagen auf das Gelände gesetzt.

## Erneut erzeugen

Vom Repository-Verzeichnis aus:

```bash
blender --factory-startup --background --threads 6 --python tools/blender/spielbrett_modelle.py -- --skip-render
blender --factory-startup --background --threads 6 --python tools/blender/rohstoff_modelle.py
```

Das erste Skript erzeugt 46 Spielbrett-Modelle einschließlich der Bankvarianten. Das zweite öffnet
die bestehende Blender-Datei und ergänzt die sechzehn Rohstoff-Modelle. Bei erneutem
Aufruf ersetzt das Rohstoff-Skript die generierten Rohstoffe und ihre Vorschau.
In älteren Modellkatalogen ergänzt es fehlende Modelle für Metzgerei, Feld, Windmühle, Bäckerei und Schreiner. Die bisherigen
Spielbrett-Objekte und ihre Node-Bäume bleiben erhalten. Lager und Wasseröl
haben eigene Generatoren in `lager_modell.py` und `offshore_modelle.py`.
Manuelle Varianten der generierten Rohstoffe deshalb unter einem anderen Namen
außerhalb ihrer Collection speichern. Beim Erzeugen werden Typabdeckung,
Dreiecksbudget, geschlossene Grundkörper und Bodenausrichtung geprüft.

Mit `-- --skip-render` am Ende des Befehls lassen sich die Modelle ohne neue
Vorschaubilder erzeugen. Die gespeicherte Datei und GLBs separat prüfen:

```bash
blender --factory-startup --background --python tools/blender/pruefe_modelle.py
```

Die Prüfung kontrolliert die vollständige Abdeckung der sechzehn Rohstoffe und bei
allen 62 Modellen geschlossene Körper, nach außen
gerichtete Normalen, nicht entartete Dreiecke, Bodenausrichtung, Skalierung,
Drehung und GLB-Geometrie. Die beiden Dachgruppen werden zusätzlich mit
verschiedenen rechteckigen Grundrissen auf exakte Maße, Zentrierung und Volumen geprüft.

Die Android-Karte verwendet die Spielbrett-GLBs über SceneView/Filament in Spiel,
Editor und interaktiven Vorschauen. Gradle übernimmt die Laufzeitmodelle als
`spielbrett/*.glb` in die App. Der typisierte Katalog `SpielbrettModellAsset` enthält
Exportmaße und Typzuordnungen; seine Tests gleichen ihn mit diesem Manifest ab.
Nach einem geänderten Export gegebenenfalls die Katalogmaße aktualisieren.

### Ölanlagen und Gebäude aus Holz und Ziegeln

Für Förster, Viehhof, Fischer, Metzgerei, Bäckerei, Brauerei und Schreiner erzeugt
`holzhaus` vier runde Eckstämme und Wände aus waagerechten Brettlagen.
Die Abstände zwischen den Stammmitten haben ein Verhältnis von 2:1.
Beim Förster misst das Haus zwischen den Stämmen 0,858 × 0,429 m.
Auch die Gießhalle des Stahlwerks und das Empfangsgebäude des
Hauptbahnhofs mit Uhrturm nutzen `holzhaus`. Die Baukosten des Stahlwerks
und der Umbau zur Hauptstadt erfordern Bretter und Ziegel. Der Hochofen,
die Leitung und der Barrenstapel gehören zur Stahlproduktion.
Die Bohlen enden an den Pfosten der Türen und Fenster. Die Rahmen bestehen
aus halbierten Stämmen auf Gehrung. Am Forsthaus tragen zwei Rundstämme
den überstehenden Türsturz. Die Schiebeflügel am Viehhof bleiben beweglich.
Alle vier Gruben verwenden die gleiche Schachtfassung mit Brettern, zwei
Rundstämmen, einer Haspel und einem auf Brettern gedeckten Ziegeldach.
Auf dem Fischersteg beträgt die Stellfläche 1,44 × 0,72 m, beim Viehhof
mit Weide 1,50 × 0,92 m und bei den übrigen Betrieben 1,50 × 0,75 m.
`ziegelhang` legt versetzte Ziegelreihen auf die geneigten
Dachbretter. Auch das Pultdach über dem Holzlager des Schreiners
nutzt diese Konstruktion. Die letzte Darstellung in der Vorschau zeigt die
Schichten mit Abstand zueinander. Im Spiel liegen sie aufeinander.

Die Windmühle steht auf einem regelmäßigen Sechseck. Zwischen den sechs
Stämmen verlaufen fünf Brettlagen. Auf der sechseckigen Dachschalung liegen
drei umlaufende Ziegelreihen und eine spitze Haube. Die vier Flügel
drehen sich in sechs Sekunden einmal um die Nabe.

Der Stall steht hinten links. Die Weide umfasst die lange Vorderseite
und den rechten Giebel. Mittig in der langen Wand öffnen sich zwei
Schiebeflügel mit einer gemeinsamen X-Verstrebung. Das Rind läuft in
zwölf Sekunden von der Weide in den Stall und zurück. Die Brauerei hat
drei Silos. Metzgerei und Bäckerei verwenden einen gemauerten Ofen mit
Ziegelbogen, Feuerraum und offenem Schornstein nach dem Vorbild des Ziegelwerks.

Die Häuser sind innen hohl. Für den Forstunfall zerlegt `baumsturz.py`
das Forsthaus an den Brettstößen und Bruchfugen. `forstunfall.py` erzeugt die
Vorlage mit Fichte und Förster. Alle acht Häuser verwenden die gleiche Fallsimulation mit Blender
Bullet aus `baumsturz.py`. Die Fichte trifft das Hauptdach bei Bild 55.
Bei der Bäckerei löst der Kontakt der Krone mit dem tieferen Vordach
dessen Bruch aus. Die vier Astlagen bedecken die oberen zwei Drittel der
Fichte. Stamm und Krone drehen sich als ein starrer Körper um den Sägeschnitt.
Die erste Astspitze am Boden bestimmt den Endwinkel. Android spielt die
vorberechnete Animation des getroffenen Hauses aus `assets/ereignisse` ab.
Im Ereignisbuch lässt sich beim Beispiel „Forstunfall“ jedes Haus auswählen.

Waldbrand und Sabotage verwenden dieselben 28 Gebäudemodelle für den
Brandschaden. Die App richtet den Funkenflug auf die gemeldeten Ziele aus.
Das erste Haus entzündet sich bei Bild 40. Der erste getroffene Nachbar
folgt 33 Bilder später. Bei Flut und Beben laufen die Umgebung und die
Trümmer des betroffenen Betriebs synchron. Für die vier Minen und 15
anderen Betriebe gibt es eigene Unfallmodelle mit Absperrung.

Für die Flutwelle unterteilt `Flutmeer.kt` die Dreiecke des Kartenausschnitts
und teilt die Punkte an den Feldkanten. `materialien/flut.mat` hebt dieses
Netz an, kippt den Kamm landeinwärts und lässt das Wasser anschließend
zurückfließen. Die Küste liegt lokal bei X = 0, die Betriebsmitte bei
X = 2/3. Bei Bild 62 erreicht die Lippe den Betrieb. `brecher.glb` enthält
nur die abgelöste Gischt. Nach einer Änderung des Wellenprofils auch den
Absprung in `brechergischt()` und den Aufprall in `gebaeudesturz.py` prüfen.

Beim Asteroideneinschlag enthält `krater.glb` den Wall, den Bauschutt und
den Auswurf. Die 20 Betriebsmodelle enthalten jeweils die Bewegung des
Meteoriten und der Bauteile. Blender berechnet die Auflage des Meteoriten
aus den Oberflächen der Trümmer nach der Simulation. Auf dem Brett steht
bis zum Wiederaufbau das gemeinsame Modell `meteoritenkrater.glb`.

Die folgenden Befehle erzeugen die Ereignisse aus den Brettmodellen.
Jede GLB enthält eine gemeinsame Animation mit 120 Bildintervallen bei
30 Bildern pro Sekunde. Die zweisekündige Pause vor der Wiederholung steuert
die App nach Ende der letzten Teilanimation.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/brandszenen.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/naturgefahren.py -- --brecher
blender -b --factory-startup --python-exit-code 1 -P tools/blender/gebaeudesturz.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/asteroideneinschlag.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/industrieszenen.py
```

Mit diesen Befehlen lassen sich die Holzgebäude und Fassaden erneuern,
die Konstruktion prüfen und die Android-Symbole sowie drei Ansichten erzeugen.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/spielbrett_modelle.py -- --nur-holzbauten
blender -b --factory-startup --python-exit-code 1 -P tools/blender/spielbrett_modelle.py -- --nur-fassaden
blender -b --factory-startup --python-exit-code 1 -P tools/blender/spielbrett_modelle.py -- --nur-empfangsgebaeude
blender -b --factory-startup --python-exit-code 1 -P tools/blender/kapitel.py -- --nur-holz
blender -b --factory-startup --python-exit-code 1 -P tools/blender/lager_modell.py
python3 tools/blender/lagervarianten.py --nur-huetten
blender -b --factory-startup --python-exit-code 1 -P tools/blender/pruefe_modelle.py -- --nur-betriebe
blender -b --factory-startup --python-exit-code 1 -P tools/blender/pruefe_modelle.py -- --nur-fassaden
blender -b --factory-startup --python-exit-code 1 -P tools/blender/forstunfall.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/baumsturz.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/gebaeudesturz.py -- foerster viehhof angler windmuehle metzger baecker brauerei schreiner grube stahlfabrik raffinerie
blender -b --factory-startup --python-exit-code 1 -P tools/blender/menue_icons.py -- foerster viehhof angler windmuehle metzger baecker brauerei schreiner grube bank lagerhuette lager stahlfabrik raffinerie bahnhof grossbahnhof hauptbahnhof hafen grosshafen
blender -b --factory-startup --python-exit-code 1 -P tools/blender/betriebe_vorschau.py -- holz
blender -b --factory-startup --python-exit-code 1 -P tools/blender/betriebe_vorschau.py -- holz hinten
blender -b --factory-startup --python-exit-code 1 -P tools/blender/betriebe_vorschau.py -- holz oben
```

Bohrturm und Bohrinsel teilen sich den Gittermast. Die Raffinerie hat zwei
unterschiedlich hohe Kolonnen und einen Tank. Bei der Synthetik-Raffinerie
führen die Förderanlage und der Kohlebunker zu zwei grünen Reaktoren.
Jede dieser vier Anlagen hat höchstens 600 Dreiecke.

Die folgenden Befehle aktualisieren die Betriebe im bestehenden Katalog,
die separat exportierte Bohrinsel und die Gebäude der frühen Kapitel.
Die Hüttengruppen und leeren Märkte verwenden die GLBs aus `kapitel.py`.
`lager_modell.py` baut alle drei Hallenstufen direkt aus den Grundkörpern.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/spielbrett_modelle.py -- --nur-betriebe
blender -b --factory-startup --python-exit-code 1 -P tools/blender/offshore_modelle.py -- --nur-bohrinsel
blender -b --factory-startup --python-exit-code 1 -P tools/blender/kapitel.py -- --nur-gebaeude
blender -b --factory-startup --python-exit-code 1 -P tools/blender/hungermarkt.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/lager_modell.py
python3 tools/blender/lagervarianten.py --nur-huetten
blender -b --factory-startup --python-exit-code 1 -P tools/blender/pruefe_modelle.py -- --nur-betriebe
```

Die Vorschauen unter `output/` zeigen die exportierten Spielmodelle.
Für die Android-Symbole übernimmt `menue_icons.py` die Namen nach `--`.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/betriebe_vorschau.py -- oel
blender -b --factory-startup --python-exit-code 1 -P tools/blender/betriebe_vorschau.py -- hof
blender -b --factory-startup --python-exit-code 1 -P tools/blender/menue_icons.py -- bohrturm bohrinsel raffinerie synthetik_raffinerie
```

### Marktplätze

Der Marktplatz hat drei offene Stände im Abstand von 120°. Zwischen den
Theken führen drei Zugänge zur Mitte. Beim Großmarktplatz bilden sechs
Stände im Abstand von 60° eine durchgehende Theke mit gemeinsamen Eckpfosten.
Jeder Giebel trägt ein Waagenschild über der nach außen gerichteten Auslage.
Die Dachfirste treffen sich in der Mitte. Holz und Tonziegel verwenden die
Farben des Forsthauses. Der sechseckige Granitsockel misst bei beiden
Modellen 1,60 m von Ecke zu Ecke.

Mit diesen Befehlen lassen sich beide Märkte, die unversorgten Varianten und
die Android-Symbole einzeln aktualisieren. `hungermarkt.py` ersetzt die Waren
an jedem Stand durch eine leere Schale, tönt die Ziegel ab und platziert
die Figuren auf den freien Flächen des Sockels.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/kapitel.py -- --nur-maerkte
blender -b --factory-startup --python-exit-code 1 -P tools/blender/hungermarkt.py
blender -b --factory-startup --python-exit-code 1 -P tools/blender/menue_icons.py -- marktplatz grossmarktplatz
```

### Minen

Bei Eisen-, Lehm-, Kohle- und Goldmine bilden Stollenwände, Decke und Berg
ein geschlossenes Felsmodell. Die Querschnitte führen vom tiefsten Punkt des
Stollens über die Öffnung bis zur Rückseite des Berges. Nur der Eingang hat
einen Ziegelbogen mit kurzem Bretterdach. Die Schienen verlaufen vom
Felsvorsprung waagerecht durch das Portal. Hinter dem letzten Ziegel fallen
sie um rund 49° unter den Gipfel ab. Zwei Rahmen aus Baumstämmen stützen
die Felsdecke. Die senkrechten Stämme stehen beidseits der Schwellen und
tragen je einen quer zum Gleis liegenden Stamm. Die Stämme übernehmen das
sechseckige Profil und die hellen Schnittflächen des Rohstoffs Stamm.
Nur die Mantelflächen der Stämme sind glatt schattiert.

Vier dunkle Eichenschwellen liegen auf dem waagerechten Abschnitt,
vier weitere folgen dem Gefälle. Die beladene Lore steht mit allen vier
Rädern auf der Schräge, rund 42 Prozent der Strecke ab dem Knick.
Die Goldmine gehört zum Hauptkatalog. Goldbarren und Goldvorkommen
bleiben in `kapitel.py`.

Mit diesen Befehlen lassen sich die vier Modelle im vorhandenen Katalog
aktualisieren, die GLBs prüfen und die Android-Symbole rendern.

```bash
blender -b --factory-startup --python-exit-code 1 -P tools/blender/spielbrett_modelle.py -- --nur-minen
blender -b --factory-startup --python-exit-code 1 -P tools/blender/pruefe_modelle.py -- --nur-betriebe --nur-minen
blender -b --factory-startup --python-exit-code 1 -P tools/blender/menue_icons.py -- eisenmine lehmmine kohlemine goldmine
```

### Ziegelwerk und Banken

Das Ziegelwerk (`ZIEGELBRENNER`) verwendet die Materialien der Rohstoffmodelle
für Ziegel, Bretter und Stämme. Vier Stämme mit hellen Schnittflächen tragen
das Bretterdach. Hinter dem offenen Ziegelbogen liegt der Brennraum. Ein
durchgehender quadratischer Schacht gibt von oben den Blick auf das Feuer frei.
Der Blender-Katalog zeigt das Standbild. Im GLB flackern acht Flammen im Ofen
und im Schacht. Fünf halbtransparente Rauchschwaden teilen sich ein Mesh.
Spielbrett und 3D-Katalog spielen die Animation in einer Schleife ab.

Mit diesen Befehlen lässt sich das Ziegelwerk einzeln erzeugen, prüfen und als
Menüsymbol rendern. Die Prüfung kontrolliert beide Sichtachsen zum Feuer.

```bash
blender --factory-startup --background --python tools/blender/spielbrett_modelle.py -- --nur-ziegelwerk
blender --factory-startup --background --python-exit-code 1 --python tools/blender/pruefe_modelle.py -- --nur-ziegelwerk
blender --factory-startup --background --python-exit-code 1 --python tools/blender/menue_icons.py -- ziegelbrenner
```

Die Zentralbank hat auf dem 3D-Spielbrett einen eigenen Sockel am Südrand.
Geschäftsbanken wachsen über vier visuelle Stufen. Die Stufen entsprechen
0, 1, 2 und ab 3 gehaltenen Anleihen. Pro Emittent wird der gemeinsame
Bankbestand für die Darstellung gleichmäßig auf seine aktiven Geschäftsbanken
verteilt. Der folgende Befehl erneuert die Bankmodelle im bestehenden Katalog
und die zugehörigen GLBs.

```bash
blender --factory-startup --background --python tools/blender/spielbrett_modelle.py -- --nur-banken
```

Das 3D-Spielbrett und die interaktive Kartenvorschau erzeugen die Landschaft
für alle Kartengrößen aus den Feldkoordinaten. Im Bearbeitungsraster und in
eingebetteten Katalogbeispielen bleiben die festen GLB-Motive erhalten.
Vorkommen werden neben gleichzeitig vorhandenen Anlagen dargestellt.
Modellgeometrie und Instanz-Pools gelten je Szene; nur `Spielerfarbe` wird bei
Spielobjekten individuell eingefärbt. Feste Materialfarben bleiben erhalten;
Bodenmarkierungen zeigen Besitzer und Zustand auch bei Modellen ohne Spielerfarbflächen.
Frachtschiffe folgen ihren Routen. Bei nicht ladbaren Assets bleibt die bisherige
Ersatzgeometrie sichtbar. Statische Compose-Vorschauen bleiben vereinfacht.
Web-Integration und Schadensanimationen sind nicht enthalten.
Die Rohstoffmodelle werden für die folgenden Android-Icon-Renders verwendet.

## Android-Icons und Render-Cache

Die Android-App verwendet transparente 512×512-Renders der sechzehn Rohstoff-GLBs.
Die PNGs liegen dauerhaft unter `rohstoff_icons/`; verlustfrei codierte WebPs
ersetzen die bisherigen Android-Drawables unter denselben Ressourcennamen.
Für die Codierung wird `python3` mit Pillow benötigt.

```bash
ALSOFT_DRIVERS=null SDL_AUDIODRIVER=dummy blender -noaudio --factory-startup --background --threads 6 --python tools/blender/rohstoff_icons.py
python3 -m unittest discover -s tools/blender -p 'test_*.py'
```

Der Renderlauf importiert die exportierten GLBs und verwendet eine gemeinsame
orthografische Kamera, weiche Beleuchtung und einen transparenten Hintergrund.
`rohstoff_icons/manifest.json` enthält Hashes der GLBs, der Renderkonfiguration,
des Render-Skripts, der Blender-Version und der erzeugten Bilder. Unveränderte
Bilder werden wiederverwendet; fehlende oder beschädigte Cache-Bilder werden
neu gerendert. Fehlende oder veränderte Android-Drawables werden aus dem Cache
wiederhergestellt. Nach Änderungen an den Geometry Nodes zuerst die GLBs mit
den oben beschriebenen Modellskripten exportieren, anschließend die Icons erzeugen.

Kosten-Cards verwenden dieselben Bilder: Jede positive Kosteneinheit wird durch
ein 28-dp-Modellbild dargestellt. Die Reihen umbrechen; die Textangaben bleiben erhalten.

## Dynamische Gleise, Bahnhöfe und Häfen

Im Spiel und im 3D-Editor entsteht das Gleisnetz aus den belegten Kartenkanten.
An freien Ecken verbindet `Gleisplan.kt` die beiden Strecken mit einem kubischen
Bézierbogen. Jede Kante behält ihre eigene Farbe und bleibt einzeln auswählbar.
`GleisMesh.kt` erzeugt das Gleisbett, die beiden Schienen und die quer zur
Fahrtrichtung verteilten Schwellen. Flächen mit demselben Material teilen ein Mesh.

An einem Bahnhof führt jede belegte Kante durch ein offenes Tor in die Halle.
Ein einzelnes Gleis reicht bis hinter die Mitte. Zwei Gleise treffen sich in
der Halle gerade oder in einem Bogen. Ab drei Zufahrten enden die einzelnen
Gleise innerhalb der Halle. Eine Weichensimulation ist nicht enthalten.
Großbahnhöfe tragen eine Glaskuppel, Hauptbahnhöfe einen Uhrturm.
Ohne Anschluss bleibt das Empfangsgebäude ohne Gleis sichtbar.

Alle 13 Gleishallen und 14 Hafenspeicher nutzen `stahldach` und `ziegelwand`
aus `gleismodell.py`. Erhabene Stehfalze teilen jede Dachfläche in drei
Blechbahnen. Die Ziegel liegen im Halbsteinverband vor zurückgesetzten
Mörtelfugen. Auch die Seiten der Bahnportale haben Ziegelwände und die
Vordächer eigene Blechfalze. Zwischen den Stahlstützen lässt `fensterband`
auf jeder Seite ohne Tor drei Oberlichter offen.

Die sechs Bits der Anschlussmaske beginnen bei +X und folgen in 60°-Schritten
in Richtung −Z auf der Karte. Drehen auf die kleinste Maske ergibt für die 63
nichtleeren Belegungen 13 verschiedene Hallen. Die Gegenrotation im Spiel
richtet die Tore an den Kartenkanten aus. Die Zahl in `halle_09.glb` ist etwa
die Dezimalmaske 9 für die gegenüberliegenden Seiten 0 und 3.
Der Ursprung jeder Halle ist die Kartenecke am Hallenboden.

### Hafen und Großhafen

Hafen und Großhafen brauchen an den sechs Feldern um die Ecke je einen
zusammenhängenden Abschnitt aus zwei bis vier Wasserfeldern und aus zwei bis
vier Landfeldern. Auch das erste und letzte Feld im Umlauf sind benachbart.
Der Bau über einen Seeanschluss bleibt ohne Gleis möglich.

Eine Wasserkante zwischen zwei Ecken mit je einer anschließenden Landkante
trägt eine Eisenbahnbrücke. `GleisMesh.kt` erzeugt die beiden Fachwerkbögen,
den Überbau und die seitlichen Betonpfeiler entlang der Gleisachse. Die
Zufahrten gehen vor den Pfeilern in die Gerade über. Bei einer Hafeneinfahrt
liegen die Stege weiter außen. Kräne weichen auf freie Fahrspuren aus.

Die Güterhallen folgen derselben Drehregel wie die Bahnhöfe. Die Spielregeln
lassen bis zu zwei Gleisrichtungen zu. Der Generator kann auch andere
Belegungen für Bestandsdaten darstellen. Der Großhafen trägt ein rot-weißes
Molenfeuer und bis zu zwei Kräne, der normale Hafen höchstens einen Kran. Kräne stehen
bevorzugt an den von Frachtern genutzten Kanten. Bei einer einzigen
Zufahrt stehen die beiden Kräne des Großhafens einander versetzt gegenüber.
Weitere Stege erhöhen die Kapazität des Hafens nicht.

Die gemeinsame Standortprüfung in KartenAuswertung gilt beim Start, beim
Neubau und beim Aufwerten sowie für die Kaianlagen im Spielbrett. Bei
ungültigen Küstenformen in alten Spielständen bleibt die Halle ohne
Kaianlagen sichtbar. Von den 64 getesteten Land-Wasser-Mustern sind
einschließlich aller Drehungen 18 als Hafenküste geeignet.

#### Feldgebäude und Panzer

Feldgebäude erhalten aus der Dreiecksposition einen festen Versatz und eine
Drehung. Die Besitzerfarbe, die Lichtung und das Trefferziel folgen dem Gebäude.
Ein vorhandenes Rohstoffsymbol rückt in eine andere Ecke des Felds.

Im Laufzeitmodell `panzer.glb` sind `Fahrgestell` und `Panzerturm` getrennt.
Der Turm dreht um seine lokale Y-Achse, das Rohr zeigt in Richtung +X.
Der Einzelexport lässt die Katalogszene unverändert.

```bash
blender -noaudio --factory-startup --background --python-exit-code 1 --python tools/blender/spielbrett_modelle.py -- --nur-panzer
```

Bei Änderungen an Drehpunkt oder Rohrlänge die Maße in `PanzerAusrichtung.kt`
und `Belagerungsfeuer.kt` mit dem Export abgleichen. Der Test
`panzerrohrEndetAmStartDerSchussbahn` prüft die Mündung am GLB.

#### Binnenmeer und Außenmeer

Ein Wasserfeld gehört zum offenen Meer, wenn es über gemeinsame Dreieckskanten
eine Außenkante des Bretts erreicht. Das Wasser außerhalb des Bretts und die
offenen Wasserfelder bilden eine ebene Fläche mit durchlaufender Dünung.
An flachen Küsten gehen Sandstrände in türkisfarbenes Flachwasser über.
An Gebirgskanten brechen die Wellen vor Felsen. Das Material `brandung.mat`
bewegt den Schaum auf einem Streifen entlang der Meeresküste. Die erste
UV-Koordinate misst den Abstand vom Ufer, die zweite den Felsanteil.
Ortsfestes Rauschen bestimmt, wo sich breite Gischt bildet. Zwei bewegte
Rauschfelder lösen den Schaum in Wirbel und Flocken auf. Am Schiffsrumpf
kennzeichnet eine zweite UV-Koordinate von −1 den separaten Schaumsaum.
Binnenmeere haben ruhigeres, grünliches Wasser mit einzelnen Wellenringen.
Ihre Häfen behalten ihre Liegeplätze für Frachter und bringen keine
Hafenpunkte für Import oder Export.

Bei Dämmerung werden die Glasflächen von innen beleuchtet. Das Material
`Fenster` trennt die Scheiben von Türen und anderen dunklen Flächen.
Der Lichtschein entsteht durch Bloom auf den leuchtenden Modellflächen.
Gebäude ohne Fenster erhalten kein pauschales Punktlicht.
Der Scheinwerfer der Dampflok sitzt auf der Vorderseite der Laterne
und folgt der Lok auch in Kurven. Im verdeckten Hallenkern erlischt
der Lichtkegel, sobald die Laterne die Halle erreicht.
Ein Lichtkegel am Molenfeuer und der zugehörige Scheinwerfer drehen sich
gemeinsam alle fünf Sekunden einmal um den Turm. Die Schattenkarte des
Scheinwerfers begrenzt sowohl den sichtbaren Strahl als auch den Lichtfleck
auf dem Brett. So werfen Berge und Gebäude auch im Lichtkegel Schatten.
Die Laterne sitzt so hoch, dass auch der untere Rand des Lichtkegels
bei jeder Drehung über den beiden Kranauslegern des Großhafens bleibt.

Die Filament-Materialien liegen in `materialien/`. Nach einer Änderung
die Android-Dateien vom Projektstamm aus mit `matc` in der Filament-Version
aus `gradle/libs.versions.toml` erzeugen.

```bash
for datei in assets/3d/spielbrett/materialien/*.mat; do
    name=$(basename "$datei" .mat)
    matc -p mobile -a opengl -a vulkan -V skinning,stereo,ssr,vsm,fog \
        -o "apps/android/src/main/assets/licht/$name.filamat" "$datei"
done
```

#### Stege und Liegeplätze

Jede gemeinsame Kante zweier Wasserfelder auf der Karte bildet eine
Fahrspur. Je angrenzendem Wasserfeld mit einer solchen Kante wird ein Steg
platziert. Die lokale +X-Achse zeigt vom Hafen über die Kante zur nächsten
Kartenecke. Der gemeinsame Modellursprung liegt auf Höhe des Hallenbodens.
In Blender liegt der Steg links der Spur bei +Y, die Variante mit der
Endung `_rechts` bei −Y. Die Fender halten beidseits mindestens 0,124
Weltmeter Abstand von der Spurmitte.

Der Frachter legt mit der Breitseite vor den Stegköpfen an. Nach
1,2 Sekunden Liegezeit fährt er mit demselben Kurs weiter. Halbkreise
verbinden die Hin- und Rückspur. Wo sich zwei Häfen eine Kante teilen
oder eine Brücke an den Hafen anschließt, sind die genutzten Stege kürzer.
Die Bögen an den Kartenecken folgen derselben Bézier-Konstruktion wie
die Schienen. Animation, Pfadanzeige und Trefferprüfung verwenden dieselben
Stützpunkte. Blockierte Schiffe bleiben am Startsteg.
Die Animation versetzt zwei Fahrten mit gemeinsamer Abfahrt oder Ankunft
um eine halbe Periode. Die Spielregeln und die Wasserwege bleiben gleich.

### Erzeugen und prüfen

Die ersten beiden Befehle erzeugen die Modelle und Manifeste für die
Bahnhofs- und Hafenanlagen. Beide verwenden das gemeinsame Modul
`gleismodell.py`. Der dritte erzeugt die drei freistehenden Empfangsgebäude.

```bash
ALSOFT_DRIVERS=null SDL_AUDIODRIVER=dummy blender -noaudio --factory-startup --background --python-exit-code 1 --python tools/blender/bahnhofshallen.py
ALSOFT_DRIVERS=null SDL_AUDIODRIVER=dummy blender -noaudio --factory-startup --background --python-exit-code 1 --python tools/blender/hafenanlagen.py
ALSOFT_DRIVERS=null SDL_AUDIODRIVER=dummy blender -noaudio --factory-startup --background --python-exit-code 1 --python tools/blender/spielbrett_modelle.py -- --nur-empfangsgebaeude
./gradlew :apps:android:testDebugUnitTest --tests '*GleisplanTest' --tests '*FrachtschifffahrtTest' --tests '*SpielbrettModellAssetTest'
```

## Küstenland im Hauptmenü

`Kuestenland.kt` im Android-Testquellbaum legt die Beispielkarte fest. Der Export
nutzt die Gleise, Bahnsteige, Hallen, Kais und die Geländegeometrie des Spiels.
Blender ergänzt die GLBs, Licht und Kamera. Die App lädt das fertige Bild
`apps/android/src/main/res/drawable-nodpi/kuestenland.webp` mit 1920 × 1000 Pixeln.

Nach Änderungen an den Modellen oder der Geometrie im Projektverzeichnis ausführen

```bash
./gradlew :apps:android:kuestenlandSzene
blender -noaudio --factory-startup --background --python-exit-code 1 --python tools/blender/kuestenland.py
```

Mit `-- --vorschau` am Ende des Blender-Befehls entsteht nur eine verkleinerte
Vorschau unter `apps/android/build/kuestenland.png`. Der Bildausschnitt im
Hauptmenü ist auf den Uhrturm bei 72 % der Bildbreite ausgerichtet.

## Gelände im Spiel

Die Feldposition bestimmt Bodenton, Bewuchs und Gipfelhöhe. Im Inneren eines
freien Waldfelds stehen zehn bis dreizehn unterschiedlich hohe Laubbäume und
Tannen in sieben Grüntönen. An jeder gemeinsamen Waldkante stehen fünf weitere
Bäume versetzt auf beiden Schrägen. Wo sechs Waldfelder zusammentreffen,
steht ein Baum auf der gemeinsamen Ecke. Ebenen tragen Gras und Sträucher,
Sumpffelder haben Tümpel und Schilf, Wüsten Dünen und Trockengras.

Benachbarte Gebirgsfelder teilen ein Profil aus Pass, zwei seitlichen
Felsschultern und den beiden Enden. Seine Höhe hängt von beiden Gipfeln ab.
Wo mehrere Hänge zusammentreffen, hebt sich der gemeinsame Sattel mit der
Anzahl der Gebirgsfelder. Die Flanken bleiben innerhalb der Gebirgsfelder.
Gleise, Landwege und Bauwerke unterbrechen den Grat. Hohe Gipfel und Pässe
tragen Schnee. Beim Zoomen bleiben Gipfel und Randpunkte am selben Ort,
auch über die Abschnittsgrenzen des Globus hinweg.

Die Fernansicht zeigt sieben Bäume je freiem Waldfeld und einen weiteren
Baum je gemeinsamer Waldkante. Bei einer Lichtung in der Mitte können die
drei Randbäume stehen bleiben. Die Nahansicht ergänzt den übrigen Bewuchs.
In der weitesten Globusansicht bestehen die Kronen aus je vier Dreiecken
und die Berghänge verbinden die Gipfel direkt mit dem gemeinsamen Profil.

`SpielbrettLandschaft.kt` prüft die Ausdehnung jedes Motivs gegen die Bauflächen
auf dem Feld, an den angrenzenden Ecken und entlang der Gleisverläufe.
Der Abstand zum Gleis berücksichtigt die Baumhöhe bei etwa 34° Kameraneigung
und bleibt beim Drehen der Karte gleich.
Beim Entfernen einer Anlage kehren die verdeckten Motive an ihre bisherigen
Positionen zurück. Die Anordnung benötigt keine Daten im Spielstand.
`SpielbrettVegetationsMesh.kt` bündelt die Motive gruppenweise nach Farbe.

Die fünf `spiel_gelaende_*.glb` werden mit
`blender --background --factory-startup --python tools/blender/spiel_gelaende_modelle.py`
aus den vorhandenen Gelände-GLBs erzeugt. Nach einem neuen Modellkatalog diesen
Schritt erneut ausführen. Die Spielvarianten behalten Dekoration, Farben und Höhe;
ihr Boden erhält dieselbe Abschrägung wie das Spielbrett (0,24 Weltmeter breit, 0,10 tief).
`spiel_gelaende_manifest.json` beschreibt diese zusätzlichen Laufzeitmodelle.
Auch kleine 3D-Vorschauen erzeugen Wald und Gebirge aus den Kartendaten.
Für die übrigen Geländetypen können sie weiterhin die GLBs verwenden.
