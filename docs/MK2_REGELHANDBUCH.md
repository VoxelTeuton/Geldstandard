# Der Fiatstandard – Regelwerk mk2

Das verbindliche Regelwerk des Regelprofils `fiatstandard-mk2` ist die
[Verfassung des gemeinsamen Lebensraums](handbuch.tex).

Die eigenständige PDF-Fassung wird aus dieser
LaTeX-Quelle und den eingebundenen TikZ-Grafiken in
[`regelwerk-grafiken.tex`](regelwerk-grafiken.tex) erzeugt. Dieses Dokument
enthält bewusst keine zweite Abschrift der Regeln, damit Wortlaut, Abbildungen
und Anwendung nicht auseinanderfallen.

Der vollständige Artikeltext steht in [verfassung-artikel.tex](verfassung-artikel.tex).
Die [fertige PDF-Fassung](../output/pdf/fiatstandard-verfassung-des-lebensraums.pdf)
umfasst Normtext, Erläuterungen, Rechenbeispiele und geometrische Abbildungen.
Bekannte Abweichungen der Fachlogik werden im [Abgleich](REGELWERK_ABGLEICH.md)
ausdrücklich festgehalten; die redaktionelle Überarbeitung behebt sie nicht.

## Herstellung und Prüfung

Voraussetzungen: Python mit `pypdf`, eine vollständige LaTeX-Installation mit
`pdflatex`, KOMA-Script, TikZ, `tcolorbox` und den in `handbuch.tex` genannten Paketen.

```sh
python3 tools/regelwerk_erzeugen.py
python3 tools/regelwerk_erzeugen.py --pruefen
```

Der erste Aufruf setzt das Dokument bis zum stabilen Querverweisstand und prüft
Sprungziele und Seitenumbrüche. Das PDF liegt unter `output/pdf/`.
Der zweite Aufruf prüft die dort erzeugte Datei.
Zwischenprodukte liegen unter `build/regelwerk/`.

In der Android-App öffnet **Regelbuch** direkt den interaktiven Katalog.
Das PDF bleibt außerhalb der App.

## Kartenherkunft

Globus, der amerikanische Doppelkontinent und der eurasisch-afrikanische
Doppelkontinent beruhen auf Natural Earth. Die Westeros-Kartendaten
unterliegen CC BY-NC-SA 3.0. Das Quellenverzeichnis beschreibt Projektionen,
Rohstoffregionen und Herstellung. [Kartenquellen](../tools/karten/quellen/README.md)
