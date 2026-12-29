"""Setzt und prüft die eigenständige PDF-Ausgabe der Verfassung.

Aufruf: python3 tools/regelwerk_erzeugen.py
Benötigt pdflatex und pypdf. --pruefen prüft ausschließlich vorhandene Ergebnisse.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess

from pypdf import PdfReader
from pypdf.generic import ArrayObject, Destination, Fit, TextStringObject

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / "docs"
BUILD = ROOT / "build/regelwerk"
OUTPUT = ROOT / "output/pdf/fiatstandard-verfassung-des-lebensraums.pdf"


def pruefen(pdf: Path = OUTPUT):
    reader = PdfReader(pdf)
    names = reader.named_destinations

    def seite(dest):
        if isinstance(dest, (str, TextStringObject)):
            dest = names[str(dest)]
        elif isinstance(dest, ArrayObject):
            dest = Destination("Verweis", dest[0], Fit(str(dest[1]), tuple(dest[2:])))
        page = reader.get_destination_page_number(dest)
        assert page is not None and 0 <= page < len(reader.pages), dest
        return page

    quelle = (DOCS / "verfassung-artikel.tex").read_text()
    artikel = re.findall(r"\\artikel\{([^}]+)\}\{([^}]+)\}", quelle)
    assert artikel, "Keine Artikel gefunden"
    for nummer, (kennung, _) in enumerate(artikel, 1):
        ziel = seite(names[f"artikel.{nummer}"])
        assert f"Artikel {nummer}" in reader.pages[ziel].extract_text(), kennung

    verweise = 0
    for page in reader.pages:
        for ref in page.get("/Annots", []):
            annotation = ref.get_object()
            if annotation.get("/Subtype") != "/Link":
                continue
            action = annotation.get("/A", {})
            dest = action["/D"] if action.get("/S") == "/GoTo" else annotation.get("/Dest")
            if dest is None:
                raise ValueError("Nicht unterstützter Verweis im Regelwerk")
            seite(dest)
            verweise += 1
    pruefe_gitter()
    print(f"Geprüft: {len(reader.pages)} Seiten, {len(artikel)} Artikel, {verweise} Verweise.")


def pruefe_gitter():
    def ecken(i, j, t):
        return {(i + 1, j), (i, j + 1), (i + 1, j + 1) if t else (i, j)}
    dreiecke = {(i, j, t): ecken(i, j, t) for i in range(-5, 6) for j in range(-5, 6) for t in (0, 1)}
    quelle = (DOCS / "regelwerk-einzugsfelder.tex").read_text()
    for stufe, name in enumerate(("i", "ii", "iii")):
        erwartet = {k for k, e in dreiecke.items()
                    if max(max(abs(q), abs(r), abs(q + r)) for q, r in e) <= stufe + 2}
        macro = re.search(r"\\newcommand\{\\einzugsfelder" + name + r"\}\{%(.*?)(?=\\newcommand|\Z)", quelle, re.S).group(1)
        felder = [tuple(map(int, gruppe)) for gruppe in re.findall(r"\\gitterdreieck\{(-?\d+)\}\{(-?\d+)\}\{([01])\}", macro)]
        assert len(felder) == len(set(felder)) == (24, 54, 96)[stufe]
        assert set(felder) == erwartet, f"Falsche Feldmenge in Einzugsstufe {stufe + 1}"


def erzeugen():
    BUILD.mkdir(parents=True, exist_ok=True)
    env = dict(os.environ, SOURCE_DATE_EPOCH="1789776000", FORCE_SOURCE_DATE="1", TZ="UTC")
    # Konvergenzprüfung erfasst Inhaltsverzeichnis und sämtliche Querverweise.
    previous = None
    for _ in range(5):
        result = subprocess.run(["pdflatex", "-interaction=nonstopmode", "-halt-on-error",
                                 f"-output-directory={BUILD}", "handbuch.tex"],
                                cwd=DOCS, env=env, capture_output=True, text=True, errors="replace")
        if result.returncode:
            raise RuntimeError(result.stdout[-6000:])
        current = (BUILD / "handbuch.aux").read_bytes()
        if current == previous:
            break
        previous = current
    else:
        raise RuntimeError("Querverweise erreichen keinen stabilen Stand")
    log = (BUILD / "handbuch.log").read_text(errors="replace")
    for bad in ["undefined references", "multiply defined", "Overfull", "has been referenced but does not exist", "destination with the same identifier"]:
        if bad in log:
            raise RuntimeError(f"Satzprüfung fehlgeschlagen: {bad}")
    pdf = BUILD / "handbuch.pdf"
    pruefen(pdf)
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(pdf, OUTPUT)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pruefen", action="store_true")
    args = parser.parse_args()
    pruefen() if args.pruefen else erzeugen()
