"""Bauteile ohne Sockel für Katalog, Baupalette und Startaufstellung rendern.

Im Projektstamm mit blender -b --factory-startup --python tools/blender/menue_icons.py starten.
"""
import sys
from pathlib import Path

import bpy
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[2]
MODELLE = ROOT / "assets/3d/spielbrett/glb"
AUSGABE = ROOT / "apps/android/src/main/res/drawable"
GRUPPEN = {
    "wirtschaftseinheit": ("bohrinsel", "bohrturm", "eisenmine", "foerster", "geschaeftsbank", "goldmine", "kohlemine",
                           "lehmmine", "raffinerie", "schreiner", "stahlfabrik", "synthetik_raffinerie",
                           "viehhof", "ziegelbrenner", "angler", "lager", "metzger", "feld",
                           "windmuehle", "brauerei", "synthetik_kohlewerk", "baecker"),
    "verwaltungsstandort": ("bahnhof", "grossbahnhof", "hafen", "grosshafen", "hauptbahnhof"),
    "handelslinie": ("eisenbahnlinie", "frachtschiff"),
    "katalog": ("mark", "panzer", "kriegsschiff", "zentralbank", "bank", "lagerhuette",
                "grube", "marktplatz", "grossmarktplatz", "steg"),
}


def rendern():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    szene = bpy.context.scene
    szene.world = bpy.data.worlds.new("Himmel")
    szene.world.color = (1.1, 1.15, 1.25)
    szene.render.engine = "CYCLES"
    szene.cycles.samples = 8
    szene.cycles.use_denoising = True
    szene.render.film_transparent = True
    szene.render.resolution_x = szene.render.resolution_y = 256
    szene.render.resolution_percentage = 100
    szene.render.image_settings.file_format = "WEBP"
    szene.render.image_settings.color_mode = "RGBA"
    szene.render.image_settings.quality = 94
    bpy.ops.object.light_add(type="SUN")
    sonne = bpy.context.object
    sonne.rotation_euler = Vector((0.6, 0.45, -1)).to_track_quat("-Z", "Y").to_euler()
    sonne.data.energy = 3.2
    sonne.data.angle = 0.15
    bpy.ops.object.light_add(type="POINT", location=(-.25, -.145, .650))
    stollenlicht = bpy.context.object
    stollenlicht.data.energy = .55
    stollenlicht.data.shadow_soft_size = .105
    bpy.ops.object.light_add(type="POINT", location=(-.23, .108, .535))
    lorenlicht = bpy.context.object
    lorenlicht.data.energy = .27
    lorenlicht.data.shadow_soft_size = .06
    bpy.ops.object.camera_add()
    kamera = szene.camera = bpy.context.object
    kamera.data.type = "ORTHO"
    auswahl = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    for gruppe, namen in GRUPPEN.items():
        for name in namen:
            if auswahl and name not in auswahl:
                continue
            modell = {"lehmmine": "lehmine", "mark": "katalog_mark"}.get(name, name)
            # Licht unter dem Dach lässt Schwellen und Gefälle auch im kleinen Symbol erkennen.
            stollenlicht.hide_render = lorenlicht.hide_render = not modell.endswith("mine")
            kamera.location = (1.1, -9, 6.4) if modell.endswith("mine") else (4, -10, 7)
            kamera.rotation_euler = (-kamera.location).to_track_quat("-Z", "Y").to_euler()
            bpy.ops.import_scene.gltf(filepath=str(MODELLE / f"{modell}.glb"))
            objekte = list(bpy.context.selected_objects)
            bpy.context.view_layer.update()
            projektion = kamera.matrix_world.inverted()
            punkte = [projektion @ obj.matrix_world @ v.co for obj in objekte
                      if obj.type == "MESH" for v in obj.data.vertices]
            links, rechts = min(p.x for p in punkte), max(p.x for p in punkte)
            unten, oben = min(p.y for p in punkte), max(p.y for p in punkte)
            kamera.data.ortho_scale = max(rechts - links, oben - unten) * 1.05
            kamera.data.shift_x = (links + rechts) / (2 * kamera.data.ortho_scale)
            kamera.data.shift_y = (unten + oben) / (2 * kamera.data.ortho_scale)
            szene.render.filepath = str(AUSGABE / f"{gruppe}_{name}.webp")
            bpy.ops.render.render(write_still=True)
            for obj in objekte:
                bpy.data.objects.remove(obj, do_unlink=True)


if __name__ == "__main__":
    rendern()
