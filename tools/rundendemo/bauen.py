"""Eigenständige Vorschau mit den lokalen Symbolen der Android-App."""
from pathlib import Path
import base64
import json
import subprocess

hier = Path(__file__).resolve().parent
projekt = hier.parents[1]
res = projekt / "apps/android/src/main/res/drawable"
ausgabe = projekt / "output"
vorschau = ausgabe / "ui-entwuerfe"
vorschau.mkdir(exist_ok=True, parents=True)
quellen = {
    "lager":"wirtschaftseinheit_lager", "foerster":"wirtschaftseinheit_foerster",
    "schreiner":"wirtschaftseinheit_schreiner", "ziegelwerk":"wirtschaftseinheit_ziegelbrenner",
    "hof":"wirtschaftseinheit_viehhof", "kutsche":"katalog_kutsche", "ritter":"katalog_ritter",
}
for ware in ("bretter","stamm","ziegel","lehm","weizen","nahrung","stahl"):
    quellen[ware] = "rohstoff_" + ware
bilder = {}
for key, datei in quellen.items():
    daten = subprocess.check_output(["magick",res / (datei+".webp"),"-resize","144x144>","-strip","-quality","88","webp:-"])
    bilder[key] = "data:image/webp;base64," + base64.b64encode(daten).decode("ascii")

demo = (hier / "dialog.html").read_text().replace("/* STIL */", (hier / "rueckblick.css").read_text())
demo = demo.replace("/* BILDER */ {}",json.dumps(bilder,separators=(",",":"))).replace("  /* LOGIK */", (hier / "rueckblick.js").read_text())
(vorschau / "rundenvergleich.html").write_text(demo)
(ausgabe / "Rundenvergleich-Demo.html").write_text((hier/"offline.html").read_text().replace("<!-- DIALOG -->",demo))
