"""Forstunfall im Ereignisbuch. Nach Änderungen an foerster.glb neu exportieren:
blender -b --factory-startup --python-exit-code 1 -P tools/blender/forstunfall.py
"""
from math import hypot, pi, sin
from random import Random
from pathlib import Path
import sys

import bmesh
import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from baumsturz import bausatz, simuliere
from fichtenkrone import TREFFER


projekt = Path(__file__).resolve().parents[2]
bpy.ops.wm.read_factory_settings(use_empty=True)
szene = bpy.context.scene

# Die zusätzliche Fallfichte wird aus der Fichte des Brettmodells gewonnen.
bpy.ops.import_scene.gltf(filepath=str(projekt / "assets/3d/spielbrett/glb/foerster.glb"))
haus = bpy.data.objects["FOERSTER"]
haus.name = "Vorlage"


def teilmodell(name, auswahl, ursprung, normale=None):
    """Originalflächen kopieren. Nur der gefällte Baum wird am Stumpf abgetrennt."""
    daten = haus.data.copy()
    mesh = bmesh.new()
    mesh.from_mesh(daten)
    rest = [f for f in mesh.faces if not auswahl(daten.materials[f.material_index].name, f.calc_center_median())]
    bmesh.ops.delete(mesh, geom=rest, context="FACES")
    if normale:
        # Der GLB-Export trennt die Vertices an harten Kanten.
        bmesh.ops.remove_doubles(mesh, verts=list(mesh.verts), dist=.00001)
        schnitt = bmesh.ops.bisect_plane(mesh, geom=list(mesh.verts)+list(mesh.edges)+list(mesh.faces),
            plane_co=ursprung, plane_no=normale, clear_inner=True, dist=.00001)
        rand = [e for e in schnitt["geom_cut"] if isinstance(e, bmesh.types.BMEdge) and e.is_boundary]
        for f in bmesh.ops.holes_fill(mesh, edges=rand)["faces"]:
            f.material_index = daten.materials.find("Holzschnitt")
    for v in mesh.verts:
        v.co -= ursprung
    mesh.to_mesh(daten)
    mesh.free()
    assert len(daten.polygons), name
    o = bpy.data.objects.new(name, daten)
    szene.collection.objects.link(o)
    o.location = ursprung
    return o


def baum(m, p):
    return m == "Wald" or (m == "Holz" and p.x > .3 and p.y > 0)


# Stammzentrum aus den Stirnflächen der stehenden Fichte. Die Brettgeometrie
# der Hütte liefert derselbe Bausatz wie bei den anderen Holzbauten.
fuss = [v.co for v in haus.data.vertices if v.co.x>.3 and v.co.y>0 and v.co.z<.001]
wurzel = sum(fuss,Vector())/len(fuss)
mitte, fundament, bruchstuecke, _ = bausatz("foerster")

# Die genaue Stammlänge wird in der Simulation an das jeweilige Dach angepasst.
# Nach der Vierteldrehung liegt die vordere Stammkante auf dem Boden.
radius = max(p.x - wurzel.x for p in fuss)
schnitt = wurzel + Vector((0, 0, radius))
stumpf = teilmodell("Stumpf", baum, schnitt, (0, 0, -1))
fichte = teilmodell("Fichte", baum, schnitt, (0, 0, 1))
bpy.data.objects.remove(haus, do_unlink=True)
ansatz = 1.13


def baumkrone():
    # Vier überlappende Astquirle aus dem Kronenprofil der Brettfichte.
    mesh = bmesh.new()
    mesh.from_mesh(fichte.data)
    wald = fichte.data.materials.find("Wald")
    flaechen = [f for f in mesh.faces if f.material_index == wald]
    profil = {v for f in flaechen for v in f.verts}
    unten = min(v.co.z for v in profil)
    hoehe = max(v.co.z for v in profil)-unten
    radius = max(hypot(v.co.x, v.co.y) for v in profil)
    for v in mesh.verts:
        if v not in profil and v.co.z > .001:
            v.co.z += ansatz-unten
    for z, r, h, winkel in [(-.39, .419, .92, -.28), (.29, .279, .64, .48),
                            (.56, .198, .50, .17), (0, .341, .71, 0)]:
        if z:
            kopie = bmesh.ops.duplicate(mesh, geom=flaechen)["geom"]
            ring = [v for v in kopie if isinstance(v, bmesh.types.BMVert)]
        else:
            ring = profil
        drehen = Matrix.Rotation(winkel, 3, 'Z')
        for v in ring:
            x, y, alt = v.co
            v.co = drehen @ Vector((x*r/radius, y*r/radius, ansatz+z+(alt-unten)*h/hoehe))
    mesh.to_mesh(fichte.data)
    mesh.free()


baumkrone()
# Eine Mantellinie des fünfeckigen Stamms zeigt genau auf die Firstmitte.
for teil in (stumpf, fichte):
    teil.data.transform(Matrix.Rotation(-pi/2, 4, 'Z'))
palette = {}
teile = []
rinde, kern, schnitt = "613826", "DB8B43", "FFCF81"
balken, eisen, stahl, licht = "452925", "30343D", "77919C", "DEEFF0"
gold, dunkel = "F6AB39", "21242B"


def teil(farbe, mass=(1, 1, 1)):
    if farbe not in palette:
        m = bpy.data.materials.new(farbe)
        m.use_nodes = True
        bsdf = m.node_tree.nodes.get("Principled BSDF").inputs
        bsdf["Base Color"].default_value = [pow(v / 255, 2.2) for v in bytes.fromhex(farbe)] + [1]
        bsdf["Metallic"].default_value = .38 if farbe in (eisen, stahl, licht) else 0
        bsdf["Roughness"].default_value = .44 if farbe in (eisen, stahl, licht) else .83
        palette[farbe] = m
    o = bpy.context.object
    o.scale = mass
    o.data.materials.append(palette[farbe])
    teile.append(o)
    return o


def block(p, mass, farbe, winkel=(0, 0, 0), kante=0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=p, rotation=winkel)
    o = teil(farbe, mass)
    if kante:
        bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
        b = o.modifiers.new("Fase", "BEVEL")
        b.width, b.segments = kante, 1
        bpy.ops.object.modifier_apply(modifier=b.name)
    return o


def stab(a, b, r, farbe, spitze=None, n=10):
    a, b = Vector(a), Vector(b)
    bpy.ops.mesh.primitive_cone_add(vertices=n, radius1=r, radius2=spitze if spitze is not None else r,
        depth=(b-a).length, location=(a+b)/2, rotation=(b-a).to_track_quat("Z", "Y").to_euler())
    return teil(farbe)


def rund(p, mass, farbe, fein=2):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=fein, location=p)
    return teil(farbe, mass)


def gruppe(name, ursprung=(0, 0, 0)):
    bpy.ops.object.select_all(action="DESELECT")
    for t in teile:
        t.select_set(True)
    bpy.context.view_layer.objects.active = teile[0]
    bpy.ops.object.join()
    teile.clear()
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
    szene.cursor.location = ursprung
    bpy.ops.object.origin_set(type='ORIGIN_CURSOR')
    o = bpy.context.object
    o.name = name
    return o


# Splitter folgen kurzen Wurfparabeln. Vor dem Aufprall sind sie im First verborgen.
zufall = Random(23)
for i in range(12):
    span = block((0, 0, 0), (1, 1, 1), kern if i%2 else rinde)
    span.name = "Holzsplitter"
    dauer = zufall.randint(12, 22)
    delta = Vector((zufall.uniform(-.45, .45), (-1)**i * zufall.uniform(.35, .56), 0))
    drall = zufall.uniform(-8, 8)
    for frame in range(dauer+1):
        t = frame/dauer
        span.location = mitte + t*delta
        span.location.z = mitte.z*(1-t) + .009*t + 1.8*t*(1-t)*(dauer/22)**2
        span.rotation_euler = (drall*(1-t), 0, drall*t)
        span.scale = (.065, .018, .016) if frame else (.001,)*3
        for pfad in ("location", "rotation_euler", "scale"):
            span.keyframe_insert(data_path=pfad, frame=TREFFER+frame)
teile.clear()

# Lokale Blickrichtung -Y. Der linke Arm hält die Axt am Schaft, die freie Hand stützt die Hüfte.
haut, bart, haar = "F3A26A", "843D20", "BD5625"
jacke, kragen, hose = "26684D", "E95024", "2B4352"
leder, stiefel = "9F532B", "482B23"
massstab = .14
for s in (-1, 1):
    x = s*.192
    block((x, -.054, .081), (.24, .385, .119), dunkel, (0, 0, .13*s), .04)
    block((x, -.065, .153), (.23, .372, .156), stiefel, (0, 0, .13*s), .049)
    stab((x, 0, .16), (x, 0, .38), .108, stiefel, .131)
    stab((x, 0, .33), (x, 0, .39), .143, leder)
    stab((x, 0, .37), (s*.137, 0, .861), .101, hose, .152)
stab((0, 0, .68), (0, 0, 1.196), .239, jacke, .304, 12).scale.y = .82
rund((0, 0, 1.195), (.315, .245, .189), jacke)
stab((0, 0, .789), (0, 0, .896), .283, stiefel, n=12).scale.y = .824
block((0, -.224, .844), (.139, .04, .102), gold, kante=.013)
for i in range(3):
    rund((0, -.24, .964+i*.102), (.026, .019, .026), gold, 1)
for s in (-1, 1):
    stab((s*.19, -.187, 1.253), (s*.135, -.201, .89), .04, leder, n=6)
    rund((s*.147, -.231, 1.028), (.029, .019, .029), gold, 1)
stab((0, 0, 1.231), (0, 0, 1.489), .149, haut)
stab((0, 0, 1.288), (0, 0, 1.403), .229, kragen, .219, 12)
block((.133, -.218, 1.22), (.112, .067, .263), kragen, (.1, -.28, .23), .015)
for s, elle, hand in [(-1, (-.49, .01, .98), (-.284, -.133, .877)),
                       (1, (.442, 0, .959), (.448, -.303, .824))]:
    if s == 1:
        koerper = gruppe("Förster mit Axt")
        koerper.scale *= massstab
    schulter = (s*.234, 0, 1.197)
    rund(schulter, (.137, .133, .138), jacke)
    stab(schulter, elle, .143, jacke, .108)
    rund(elle, (.113, .118, .122), jacke)
    stab(elle, hand, .116, jacke, .077)
    stab(Vector(elle).lerp(Vector(hand), .573), hand, .105, leder, .081)
    rund(hand, (.11, .129, .105), "D78538")
    rund((hand[0]-.05, hand[1]-.079, hand[2]+.051), (.067, .062, .069), kern)
# Geschmiedeter, keilförmiger Axtkopf mit heller Schneide, direkt über dem Boden.
griff = Vector((.45, -.31, .825))
schaft = Vector((.37, -.19, -.58))
stab(griff-schaft*.35, griff+schaft*1.14, .042, "E1A05A", .05)
stab(griff-schaft*.36, griff-schaft*.29, .049, rinde)
kopf = griff+schaft
block(kopf, (.183, .175, .194), eisen, (.01, -.31, .53), .018)
for i, ton in enumerate((stahl, licht)):
    p = kopf+Vector((.125+.143*i, .072+.083*i, -.008))
    block(p, (.23 if i == 0 else .078, .094 if i == 0 else .055, .255+i*.054), ton,
          (.03, -.09, .53), .012)
axt = gruppe("Axthieb", schulter)
axt.parent = koerper

# Beweglicher Kopf mit eigenem Drehpunkt am Hals, zusammen mit Hut, Bart und Feder.
rund((0, 0, .307), (.336, .316, .364), haut, 3)
rund((0, .097, .355), (.357, .29, .347), bart)
rund((0, -.076, .124), (.323, .292, .217), bart)
for s in (-1, 1):
    rund((s*.324, -.019, .308), (.07, .065, .099), haut)
    rund((s*.286, -.097, .23), (.056, .076, .123), haar)
    rund((s*.129, -.298, .341), (.042, .025, .053), dunkel)
    rund((s*.129-.012, -.321, .354), (.012, .008, .015), licht, 1)
    block((s*.134, -.284, .425), (.151, .048, .042), balken, (0, s*.24, s*.26), .009)
    rund((s*.121, -.326, .181), (.154, .086, .071), haar).rotation_euler.y = s*.25
rund((0, -.332, .265), (.1, .109, .084), "FF9455")
rund((0, -.355, .104), (.066, .017, .026), balken)
stab((0, 0, .482), (0, 0, .534), .463, "174437", .445, 16).scale.y = 1.09
stab((0, 0, .518), (0, .025, .783), .359, "2F7752", .261, 12)
stab((0, 0, .536), (0, .008, .621), .361, leder, .339, 12)
stab((.31, -.062, .588), (.434, .169, .977), .014, schnitt, .004, 6)
stab((.344, -.007, .673), (.435, .169, .978), .069, "FFE5A2", .006, 6)
rund((.338, -.065, .574), (.038, .074, .072), gold)
gesicht = gruppe("Kopfschütteln")
gesicht.scale *= massstab

simuliere("foerster", mitte, fundament, bruchstuecke)
