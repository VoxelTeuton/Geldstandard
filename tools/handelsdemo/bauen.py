"""Erstellt die Vorschau und eine portable Offline-Demo mit den Original-Spielgrafiken."""
import base64
import json
import subprocess
from pathlib import Path

hier = Path(__file__).resolve().parent
projekt = hier.parents[1]
res = projekt / "apps/android/src/main/res"
ausgabe = projekt / "output"
vorschau = ausgabe / "ui-entwuerfe"
vorschau.mkdir(exist_ok=True, parents=True)


def bild(pfad, breite=288):
    webp = subprocess.check_output([
        "magick", pfad, "-resize", f"{breite}x>", "-strip", "-quality", "88", "webp:-"
    ])
    return "data:image/webp;base64," + base64.b64encode(webp).decode()


bilder = {p.stem[9:]: bild(p) for p in sorted((res / "drawable").glob("rohstoff_*.webp"))}
for id_, datei in {
    "markt": "katalog_marktplatz", "steg": "katalog_steg", "mark": "katalog_mark",
    "hafen": "verwaltungsstandort_hafen", "gross": "verwaltungsstandort_grosshafen",
}.items():
    bilder[id_] = bild(res / f"drawable/{datei}.webp")
bilder["kueste"] = bild(res / "drawable-nodpi/kuestenland.webp", 1100)
muenze = ausgabe / "Goldstandard-Adlermuenze.svg"
if muenze.is_file():
    bilder["goldmark"] = "data:image/svg+xml;base64," + base64.b64encode(muenze.read_bytes()).decode()
else:
    bilder["goldmark"] = bilder["gold"]

inhalt = (hier / "handelsdemo.html").read_text()
inhalt = inhalt.replace("/* STIL */", (hier / "handel.css").read_text())
inhalt = inhalt.replace("/* SPIELBILDER */ {}", json.dumps(bilder, separators=(",", ":")))
inhalt = inhalt.replace("  /* INTERAKTION */", (hier / "handel.js").read_text())
(vorschau / "geldstandard-handel.html").write_text(inhalt)
(ausgabe / "Handel-Demo.html").write_text((hier / "offline.html").read_text().replace("<!-- HANDEL -->", inhalt))
