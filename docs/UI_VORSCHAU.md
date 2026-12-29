# Live-Vorschau auf dem virtuellen Tablet

Öffne **Geldstandard Live** auf dem Android-Studio-Emulator **Tablet** mit API 36.
Das Skript wählt nur diesen Emulator und die Test-App `de.teutonstudio.zentralbank.mk3test`.
Die Vorschau benötigt keine Netzwerkverbindung im Spiel.

In Runde 0 zeigt dieser Aufruf den Aufbaufortschritt oben rechts an und benennt die Kartentaste um.

```bash
bash tools/ui-live.sh - <<'JSON'
{
  "anzeigen": [
    {"bereich":"aufbau", "position":"oben-rechts", "x":-12, "y":12,
     "text":"{spieler} · Runde {runde}\n{gebaeude} von 7 Gebäuden",
     "schrift":18, "farbe":"#FFE1A8", "grund":"#E50C322C"}
  ],
  "tasten":{"Karte":{"text":"Draufsicht"}}
}
JSON
```

Jeder Aufruf ersetzt die komplette Vorschau. Mit `bash tools/ui-live.sh layout.json`
lässt sich ein gespeicherter Entwurf einspielen. `bash tools/ui-live.sh reset` stellt
das normale Layout wieder her. Die Test-App liest die private Datei beim Start und
nach jeder Änderung. Fehler meldet das Skript zurück. Während der Partie bleibt
bei Fehlern das letzte gültige Layout sichtbar. Spielstände werden durch die Vorschau
nicht verändert. Für die reguläre App werden gewünschte Änderungen separat in Compose übernommen.

## Spielsymbole und Kamera

Für Hinweise, Beschriftungen und Dialoge mit Rohstoffen, Gebäuden, Infrastruktur,
Fahrzeugen oder Truppen verwenden wir `Spieltext`. Die Vorschautexte unter `anzeigen`
nutzen dieselbe Zuordnung. Schreibe zum Beispiel „2 Bretter und 1 Ziegel“.
Das Spiel setzt die zugehörigen Symbole vor die Begriffe und behält für die
Sprachausgabe den ursprünglichen Text bei. Wo ein Symbol bereits separat
neben seinem Namen steht, genügt eine einfache Textbeschriftung.

In Runde 0 erklärt die aufklappbare Legende links die Ringboni. Sobald der
Marktplatz steht, erscheinen rechts die Standortbewertung und darunter die
Tipps zu den Wirtschaftsketten. Während der Bauauswahl ist die Fläche frei.

Die untere Leiste bietet ab Runde 0 Drehschritte von 15° und zwei Zoomtasten.
Auf dem Brett lässt sich der Blick zusätzlich zwischen 8° und 82° neigen.
Die Karte bleibt in der Draufsicht. Auf schmalen Bildschirmen lässt sich
die Tastenleiste seitlich verschieben.

## Spielwerte und Darstellung

| Bereich | Platzhalter |
| --- | --- |
| `menue` | Freier Text auf dem Hauptmenü |
| `aufbau` | `{spieler}`, `{runde}`, `{gebaeude}`, `{hinweis}` |
| `brett` | `{spieler}`, `{runde}`, `{phase}`, `{geld}`, `{leitzins}`, `{zug}`, `{zeit}`, Rohstoffwerte wie `{NAHRUNG}` und `{plan.NAHRUNG}` |

- Unter `anzeigen` stehen frei positionierte Texte. Als `position` gelten `oben-links`, `oben`, `oben-rechts`, `links`, `mitte`, `rechts`, `unten-links`, `unten` und `unten-rechts`. Positive Werte für `x` und `y` verschieben nach rechts und unten.
- `breite`, `x`, `y` und die Mindesthöhe `hoehe` der Tasten sind in dp angegeben, `schrift` in sp. `farbe` und `grund` verwenden `#RRGGBB` oder `#AARRGGBB` mit Deckkraft am Anfang.
- `tasten` gilt für alle mit `SpielTaste` gezeichneten Tasten mit dem genannten Originaltitel. Neben Farben, Höhe und Schrift sind `text` und `sichtbar` einstellbar.
- Für das Brett verschiebt `"bestandsleiste":"UNTEN"` die Bestände nach unten. Weitere Werte sind `OBEN` und `AUS`. `"rohstoffe":["LEHM","NAHRUNG"]` legt Auswahl und Reihenfolge fest. `"spielinfo":false` verbirgt den Titelblock, `"geld":false` den Betrag in der Bestandsleiste.
