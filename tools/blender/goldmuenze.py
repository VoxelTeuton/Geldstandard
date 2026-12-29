"""blender -b --factory-startup -P tools/blender/goldmuenze.py -- 1
Die sichtbare Rundennummer wählt das gleiche Randmuster wie im Geldbeutel.
"""
from pathlib import Path
import math
import re
import sys
import bpy

root = Path(__file__).resolve().parents[2]
runde = int(sys.argv[sys.argv.index("--") + 1]) if "--" in sys.argv else 1
assert runde >= 1
muster = (runde - 1) % 6
bpy.ops.wm.read_factory_settings(use_empty=True)


def metall(name, rgb, rauheit):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*rgb, 1)
    mat.use_nodes = True
    shader = mat.node_tree.nodes["Principled BSDF"]
    shader.inputs["Base Color"].default_value = mat.diffuse_color
    shader.inputs["Metallic"].default_value = .83
    shader.inputs["Roughness"].default_value = rauheit
    return mat


gold = metall("Münzgold", (1, .53, .09), .31)
patina = metall("Vertiefung", (.29, .095, .014), .39)
glanz = metall("Politur", (1, .71, .24), .22)


def teil(name, mat, fase=0):
    obj = bpy.context.object
    obj.name = name
    obj.data.materials.append(mat)
    if fase:
        mod = obj.modifiers.new("Fase", "BEVEL")
        mod.width = fase
        mod.segments = 3
        bpy.ops.object.modifier_apply(modifier=mod.name)
    return obj


def scheibe(name, x, y, z, radius, hoehe, material, n=24):
    bpy.ops.mesh.primitive_cylinder_add(vertices=n, radius=radius, depth=hoehe, location=(x,y,z))
    teil(name, material, min(hoehe*.22, .018))


scheibe("Schrötling", 0, 0, 0, 1, .125, gold, 128)
for seite in [-1, 1]:
    for radius, dicke in [(.94, .016), (.80, .009)]:
        bpy.ops.mesh.primitive_torus_add(major_radius=radius, minor_radius=dicke,
            major_segments=128, minor_segments=8, location=(0, 0, seite*.0625))
        teil("Rand", glanz)

# Wechselbarer Prägestempel. Die Rückseite trägt die Stückelung.
anzahl = 40 if muster < 3 else 28
for i in range(anzahl):
    w = math.tau*i/anzahl
    if muster % 3 == 0:
        scheibe("Perle", .866*math.cos(w), .866*math.sin(w), .065, .024, .023, glanz, 12)
    else:
        for richtung in ([1] if muster % 3 == 1 else [-1, 1]):
            phi = w if muster % 3 == 1 else w+.03*richtung
            bpy.ops.mesh.primitive_cube_add(size=1, location=(.866*math.cos(phi), .866*math.sin(phi), .066))
            stab = bpy.context.object
            stab.scale = (.082, .022, .021)
            stab.rotation_euler.z = phi - richtung*(.5 if muster % 3 == 1 else .8)
            bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
            teil("Kerbe", glanz, .004)


def relief(name, punkte, oben, material):
    kurve = bpy.data.curves.new(name, "CURVE")
    kurve.dimensions = "2D"
    kurve.fill_mode = "BOTH"
    linie = kurve.splines.new("POLY")
    linie.points.add(len(punkte)-1)
    for p, wert in zip(linie.points, punkte):
        p.co = ((6+.88*wert.real-50)/46, (45-.88*wert.imag)/46, 0, 1)
    linie.use_cyclic_u = True
    kurve.extrude = (oben-.061)/2
    obj = bpy.data.objects.new(name, kurve)
    obj.location.z = oben-kurve.extrude
    bpy.context.collection.objects.link(obj)
    kurve.materials.append(material)


# Die sieben Konturen sind dieselben quadratischen Bézierkurven wie in Compose.
quelle = root/"apps/android/src/main/java/de/teutonstudio/zentralbank/spielui/Muenzbeutel.kt"
pfade = re.findall(r'"(M[0-9 MLQZ]+)"', quelle.read_text())
assert len(pfade) == 7
for i, pfad in enumerate(pfade):
    tokens = iter(re.findall(r"[MLQZ]|[0-9]+", pfad))
    def punkt():
        return complex(int(next(tokens)), int(next(tokens)))
    for art in tokens:
        if art == "M":
            kontur = [punkt()]
        elif art == "L":
            kontur.append(punkt())
        elif art == "Q":
            a, b, c = kontur[-1], punkt(), punkt()
            for j in range(1, 9):
                t = j/8
                kontur.append((1-t)**2*a+2*t*(1-t)*b+t*t*c)
        else:
            relief("Adler", kontur, .076+i*.002, [patina,patina,patina,glanz,patina,gold,gold][i])
scheibe("Auge", (6+.88*69-50)/46, (45-.88*41.5)/46, .086, .018, .008, glanz)
bpy.ops.object.text_add(location=(0, 0, -.063), rotation=(math.pi, 0, 0))
zahl = bpy.context.object
zahl.data.body = "1"
zahl.data.size = 1.65
zahl.data.align_x = "CENTER"
zahl.data.align_y = "CENTER"
zahl.data.extrude = .017
zahl.data.bevel_depth = .005
teil("Eine Goldmark", glanz)
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.convert(target="MESH")
bpy.ops.object.join()
obj = bpy.context.object
obj.name = "Adlermünze"
obj["Praegungsrunde"] = runde
obj["Randmuster"] = muster
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
bpy.ops.export_scene.gltf(filepath=str(root/f"output/Goldmuenze-Runde-{runde}.glb"),
    export_format="GLB", export_extras=True, export_animations=False)
