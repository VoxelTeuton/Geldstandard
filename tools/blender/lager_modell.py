"""Erzeugt alle drei Ausbaustufen der Lagerhalle als Brettmodelle."""
import math
import json
import runpy
from pathlib import Path

import bpy

bpy.ops.wm.read_factory_settings(use_empty=True)
modell = runpy.run_path(str(Path(__file__).with_name("spielbrett_modelle.py")),
                        init_globals={"LIBRARY_ONLY": True})
box, wandfeld, roof = (modell[name] for name in ("box", "wandfeld", "roof"))


def halle(stufe):
    traufe = .585 + .305 * (stufe - 1)
    box((0, 0, .04), (1.36, 1.02, .08), "Fels")
    # Beide Ladebuchten führen bis auf die gemeinsame Bodenplatte.
    box((0,.4,(traufe+.08)/2),(1.18,.03,traufe-.08),"Dach")
    for s in (-1,1):
        wandfeld(s*.295,-.305,0,.59,.08,.505,"Dach",.78,True,.037)
        wandfeld(s*.59,.055,s*math.pi/2,.66,.08,.505,"Dach",.39)
    box((0, -.393, .511), (1.24, .219, .038), "Baustahl").rotation_euler.x = .18
    for x, z, breite in ((.477, .154, .147), (.335, .139, .117), (.486, .28, .105)):
        box((x, -.431, z), (breite, breite, breite), "Holzschnitt")
        box((x, -.431, z), (.026, breite+.006, breite+.006), "Eichenholz")
    for ebene in range(stufe-1):
        z = .585 + .305*ebene
        box((0, .055, z), (1.235, .789, .059), "Kalk")
        for s in (-1,1):
            box((.575*s,.055,z+.1525),(.03,.66,.305),"Dach")
        wandfeld(0,-.305,0,1.18,z,.305,"Dach",.52,radius=.037)
    box((0, .055, traufe), (1.245, .79, .062), "Eichenholz")
    roof(0, .055, traufe+.03, 1.225, .775, .224, "Tonrot")
    box((0, .055, traufe+.25), (1.306, .057, .045), "Dach")


manifest = modell["OUT"] / "lager_manifest.json"
daten = json.loads(manifest.read_text())
eintraege = {a["id"]: a for a in daten["assets"]}
for stufe in (1, 2, 3):
    name = "LAGER" if stufe == 1 else f"LAGER_{stufe}"
    asset = modell["add"](name, "Lagerhalle", "Wirtschaftsregion", lambda: halle(stufe))
    eintraege[name]["dimensions_blender"] = [round(v, 6) for v in asset["dimensions_blender"]]
manifest.write_text(json.dumps(daten, indent=2) + "\n")
