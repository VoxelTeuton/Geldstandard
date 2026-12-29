"""Erzeugt Hüttengruppen und offene Ladeflächen aus den exportierten Brettmodellen."""
import json
import struct
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2] / "assets/3d/spielbrett"
manifest = root / "lager_manifest.json"
assets = json.loads(manifest.read_text())["assets"]


def variante(quelle, name, masse, anpassen):
    glb = (root / "glb" / (quelle + ".glb")).read_bytes()
    ende = 20 + struct.unpack_from("<I", glb, 12)[0]
    daten = json.loads(glb[20:ende])
    anpassen(daten)
    daten["scenes"][0]["nodes"] = list(range(len(daten["nodes"])))
    block = json.dumps(daten, separators=(",", ":")).encode()
    block += b" " * (-len(block) % 4)
    rest = glb[ende:]
    kopf = struct.pack("<4sIII4s", b"glTF", 2, 20 + len(block) + len(rest), len(block), b"JSON")
    (root / "glb" / (name.lower() + ".glb")).write_bytes(kopf + block + rest)
    eintrag = dict(id=name, dimensions_blender=masse)
    for i, asset in enumerate(assets):
        if asset["id"] == name:
            assets[i] = eintrag
            break
    else:
        assets.append(eintrag)


def huetten(d):
    orte = [(-.285, 0), (.285, 0)] if stufe == 2 else [(-.285, .215), (.285, .215), (0, -.215)]
    d["nodes"] = [dict(mesh=0, translation=[x, 0, z], scale=[.49]*3) for x, z in orte]


def offen(d):
    teile = d["meshes"][0]["primitives"]
    teile[:] = [p for p in teile if d["materials"][p["material"]]["name"] not in ("Leinen", "Rinde", "Sandstein")]


kapitel = json.loads((root / "kapitel_manifest.json").read_text())["assets"]
breite, tiefe, hoehe = next(a["dimensions_blender"] for a in kapitel if a["id"] == "LAGERHUETTE")
for stufe in (2, 3):
    masse = [.57 + .49*breite, (.43 if stufe == 3 else 0) + .49*tiefe, .49*hoehe]
    variante("lagerhuette", f"HUETTEN_{stufe}", [round(v, 6) for v in masse], huetten)
if "--nur-huetten" not in sys.argv:
    variante("kutsche", "LASTKUTSCHE", [1.61, .526, .805], offen)
    variante("holzwagen", "FLACHWAGEN", [.384, .16, .159], offen)
manifest.write_text(json.dumps(dict(assets=assets), indent=2) + "\n")
