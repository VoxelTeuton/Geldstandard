"""Prozedurale Geometry-Nodes-Assets. blender --background --python <diese Datei>.

Keine Add-ons, Texturen oder Fremd-Assets erforderlich. Alle Exporte werden relativ
zu dieser Datei unter assets/3d/spielbrett erzeugt. Blender Z-up, glTF Y-up.
"""

import json
import math
import re
import sys
from dataclasses import dataclass, field, replace
from pathlib import Path

import bpy
from mathutils import Euler, Vector

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "assets/3d/spielbrett"
OUT.mkdir(parents=True, exist_ok=True)
(OUT / "glb").mkdir(exist_ok=True)
LIBRARY_ONLY = globals().get("LIBRARY_ONLY", False)
NUR_BANKEN = not LIBRARY_ONLY and "--nur-banken" in sys.argv
NUR_ZIEGELWERK = not LIBRARY_ONLY and "--nur-ziegelwerk" in sys.argv
NUR_FOERSTER = not LIBRARY_ONLY and "--nur-foerster" in sys.argv
NUR_MINEN = not LIBRARY_ONLY and "--nur-minen" in sys.argv
NUR_BETRIEBE = not LIBRARY_ONLY and "--nur-betriebe" in sys.argv
NUR_FASSADEN = not LIBRARY_ONLY and "--nur-fassaden" in sys.argv
NUR_HOLZBAUTEN = not LIBRARY_ONLY and "--nur-holzbauten" in sys.argv
if NUR_FASSADEN or NUR_HOLZBAUTEN or NUR_BETRIEBE or NUR_BANKEN or NUR_ZIEGELWERK or NUR_FOERSTER or NUR_MINEN:
    bpy.ops.wm.open_mainfile(filepath=str(OUT / "spielbrett_geometry_nodes.blend"))
elif not LIBRARY_ONLY:
    bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.unit_settings.system = "METRIC"
bpy.context.preferences.filepaths.save_version = 0


def material(name, rgb):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*rgb, 1)
    mat.use_nodes = True
    mat.use_backface_culling = True
    shader = mat.node_tree.nodes.get("Principled BSDF")
    shader.inputs["Base Color"].default_value = (*rgb, 1)
    shader.inputs["Roughness"].default_value = 0.85
    return mat


M = {name: bpy.data.materials.get(name) or material(name, color) for name, color in {
    "Ziegelrot": (.575, .172, .085),
    "Baustahl": (.052,.103,.155), "Stahlblech": (.389,.52,.588),
    "Kranlack": (1,.45,.018), "Warnrot": (.786,.052,.022),
    "Kabine": (.024,.093,.132), "Seeglas": (.019,.267,.273),
    "Kalk": (.925,.86,.687), "Kupfer": (.802,.259,.07),
    "Eichenholz": (.19,.069,.028), "Tonrot": (.50,.098,.039),
    "Roggen": (.86,.461,.065), "Wiese": (.265,.402,.104),
    "Beton": (.66, .70, .68), "Spielerfarbe": (.19, .40, .52),
    "Dach": (.68, .27, .16), "Holz": (.43, .26, .12), "Holzschnitt": (.73, .53, .29),
    "Metall": (.21, .26, .29), "Dunkel": (.055, .075, .08), "Fenster": (.055, .075, .08),
    "Wasser": (.11, .48, .62), "Ebene": (.49, .67, .28),
    "Wald": (.14, .36, .17), "Fels": (.43, .47, .48),
    "Eis": (.63, .88, .97), "Firn": (.91, .98, 1), "Gletschereis": (.30, .68, .87),
    "Sand": (.79, .61, .33), "Sumpf": (.31, .40, .15),
    "Signal": (.96, .66, .17), "Erz": (.52, .26, .14),
    "Eisenerz": (.12, .43, .76), "Erzkante": (.55, .86, 1.0),
    "Lehm": (.91, .29, .045), "Lehmschicht": (.48, .105, .025),
    "Papier": (.91, .87, .73), "Militaer": (.30, .39, .24),
}.items()}
parts = []


@dataclass
class Primitive:
    kind: str
    position: tuple
    parameters: dict
    material: str
    rotation_euler: Euler = field(default_factory=lambda: Euler((0, 0, 0)))
    scale: tuple = (1, 1, 1)
    baugruppe: str = "Umgebung"


def primitive(kind, pos, params, mat, rot=0):
    part = Primitive(kind, tuple(pos), params, mat, Euler((0, 0, rot)))
    parts.append(part)
    return part


def box(pos, size, mat="Beton", rot=0):
    return primitive("CUBE", pos, {"Size": size}, mat, rot)


def cone(pos, r1, r2, depth, mat, sides=6, rot=0):
    return primitive("CONE", pos, {"Vertices": sides, "Radius Bottom": r1,
                                  "Radius Top": r2, "Depth": depth}, mat, rot)


def cyl(pos, radius, depth, mat, sides=8):
    return cone(pos, radius, radius, depth, mat, sides)


def beam(a, b, width=.06, mat="Metall"):
    mid = (Vector(a) + Vector(b)) / 2
    obj = box(mid, (width, width, (Vector(b) - Vector(a)).length), mat)
    obj.rotation_euler = (Vector(b) - Vector(a)).to_track_quat("Z", "Y").to_euler()



def roof(x, y, z, w, d, h, mat="Dach", pyramid=False):
    return primitive("PYRAMID" if pyramid else "ROOF", (x, y, z),
                     {"width": w, "depth": d, "height": h}, mat)


def socket(group, name, kind="NodeSocketFloat", value=None, output=False):
    s = group.interface.new_socket(name=name, in_out="OUTPUT" if output else "INPUT", socket_type=kind)
    if value is not None:
        s.default_value = value
    return s


def new_group(name):
    g = bpy.data.node_groups.new(name, "GeometryNodeTree")
    socket(g, "Geometry", "NodeSocketGeometry", output=True)
    return g


def node(g, kind, x=0, y=0, label="", parent=None):
    n = g.nodes.new(kind)
    n.parent = parent
    n.location = (x, y)
    n.label = label
    n.width = 175
    return n


def link(g, source, target):
    g.links.new(source, target)


def math_node(g, operation, a, b, x, y):
    n = node(g, "ShaderNodeMath", x, y)
    n.operation = operation
    for i, value in enumerate([a, b]):
        if isinstance(value, (float, int)):
            n.inputs[i].default_value = value
        else:
            link(g, value, n.inputs[i])
    return n.outputs[0]


def vector_node(g, values, x, y):
    n = node(g, "ShaderNodeCombineXYZ", x, y)
    for axis, value in zip("XYZ", values):
        if isinstance(value, (float, int)):
            n.inputs[axis].default_value = value
        else:
            link(g, value, n.inputs[axis])
    return n.outputs["Vector"]


def assign_material(g, geometry, material, x, y):
    n = node(g, "GeometryNodeSetMaterial", x, y)
    link(g, geometry, n.inputs["Geometry"])
    if isinstance(material, str):
        n.inputs["Material"].default_value = M[material]
    else:
        link(g, material, n.inputs["Material"])
    return n.outputs["Geometry"]


def transform_geometry(g, geometry, translation, x, y, rotation=None, scale=None):
    n = node(g, "GeometryNodeTransform", x, y)
    link(g, geometry, n.inputs["Geometry"])
    for name, value in [("Translation", translation), ("Rotation", rotation), ("Scale", scale)]:
        if value is None:
            continue
        if isinstance(value, (tuple, list, Vector, Euler)):
            n.inputs[name].default_value = value
        else:
            link(g, value, n.inputs[name])
    return n.outputs["Geometry"]


def roof_group(pyramid=False):
    g = new_group("GN_Form_Turmdach" if pyramid else "GN_Form_Satteldach")
    for name, value in [("Breite", .65), ("Tiefe", .5), ("Dachhoehe", .2), ("Ueberstand", .035)]:
        s = socket(g, name, value=value)
        s.min_value = 0 if name == "Ueberstand" else .01
    controls = node(g, "NodeGroupInput", -1000, 200)
    cube = node(g, "GeometryNodeMeshCube", -1000, -100, "Geschlossener Würfel als Dachkörper")
    cube.inputs["Size"].default_value = (1, 1, 1)
    for axis in "XYZ":
        cube.inputs["Vertices "+axis].default_value = 2
    position = node(g, "GeometryNodeInputPosition", -1000, -400)
    separate = node(g, "ShaderNodeSeparateXYZ", -790, -400)
    link(g, position.outputs["Position"], separate.inputs["Vector"])
    top = math_node(g, "GREATER_THAN", separate.outputs["Z"], 0, -580, -400)
    ridge = node(g, "ShaderNodeVectorMath", -790, -650, "Oberkante zum First / zur Spitze")
    ridge.operation = "MULTIPLY"
    link(g, position.outputs["Position"], ridge.inputs[0])
    ridge.inputs[1].default_value = (0, 0, 1) if pyramid else (1, 0, 1)
    deform = node(g, "GeometryNodeSetPosition", -350, -100, "First entlang der Gebäude-Längsachse")
    link(g, cube.outputs["Mesh"], deform.inputs["Geometry"])
    link(g, top, deform.inputs["Selection"])
    link(g, ridge.outputs["Vector"], deform.inputs["Position"])
    weld = node(g, "GeometryNodeMergeByDistance", -100, -100, "Geschlossene Firstkante")
    weld.inputs["Distance"].default_value = .00001
    link(g, deform.outputs["Geometry"], weld.inputs["Geometry"])
    twice = math_node(g, "MULTIPLY", controls.outputs["Ueberstand"], 2, -790, 220)
    w = math_node(g, "ADD", controls.outputs["Breite"], twice, -560, 300)
    d = math_node(g, "ADD", controls.outputs["Tiefe"], twice, -560, 100)
    dims = vector_node(g, (w, d, controls.outputs["Dachhoehe"]), -100, 300)
    half = math_node(g, "MULTIPLY", controls.outputs["Dachhoehe"], .5, -100, 520)
    offset = vector_node(g, (0, 0, half), 140, 450)
    geo = transform_geometry(g, weld.outputs["Geometry"], offset, 380, 100, scale=dims)
    out = node(g, "NodeGroupOutput", 630, 100)
    link(g, geo, out.inputs["Geometry"])
    return g


ROOF_GROUP = bpy.data.node_groups.get("GN_Form_Satteldach") or roof_group()
TOWER_ROOF_GROUP = bpy.data.node_groups.get("GN_Form_Turmdach") or roof_group(True)


def building_group():
    g = new_group("GN_Modul_Gebaeude_rundum")
    for name, value in [("Breite", .65), ("Tiefe", .5), ("Wandhoehe", .4),
                         ("Dachhoehe", .2), ("Ueberstand", .035)]:
        socket(g, name, value=value)
    socket(g, "Fassade", "NodeSocketMaterial", M["Beton"])
    socket(g, "Dach", "NodeSocketMaterial", M["Dach"])
    socket(g, "Dach aktiv", "NodeSocketBool", True)
    inputs = node(g, "NodeGroupInput", -1200, 300)
    w, d, h = [inputs.outputs[n] for n in ["Breite", "Tiefe", "Wandhoehe"]]
    wand = node(g, "GeometryNodeGroup", -450, 340, "Offene Türen und Fenster")
    wand.node_tree = empfangswaende()
    for key, value in [("Breite", w), ("Tiefe", d), ("Hoehe", h), ("Spielerfarbe", inputs.outputs["Fassade"])]:
        link(g, value, wand.inputs[key])
    walls = wand.outputs["Geometry"]
    roof_node = node(g, "GeometryNodeGroup", -700, 800, "Dachmaße aus demselben Grundriss")
    roof_node.node_tree = ROOF_GROUP
    for name in ["Breite", "Tiefe", "Dachhoehe", "Ueberstand"]:
        link(g, inputs.outputs[name], roof_node.inputs[name])
    roof_offset = vector_node(g, (0, 0, h), -700, 1040)
    roof_geo = transform_geometry(g, roof_node.outputs["Geometry"], roof_offset, -450, 800)
    roof_geo = assign_material(g, roof_geo, inputs.outputs["Dach"], -190, 800)
    join = node(g, "GeometryNodeJoinGeometry", 1050, 500, "Vier gestaltete Fassaden + passendes Dach")
    link(g, walls, join.inputs["Geometry"])
    roof_switch = node(g, "GeometryNodeSwitch", 550, 800, "Optionaler Dachkörper")
    roof_switch.input_type = "GEOMETRY"
    link(g, inputs.outputs["Dach aktiv"], roof_switch.inputs["Switch"])
    link(g, roof_geo, roof_switch.inputs["True"])
    link(g, roof_switch.outputs["Output"], join.inputs["Geometry"])
    output = node(g, "NodeGroupOutput", 1310, 500)
    link(g, join.outputs["Geometry"], output.inputs["Geometry"])
    return g




def geometry_nodes(obj, identifier, primitives=None, bauteilnummern=False):
    if primitives is None:
        primitives = parts
    group = new_group("GN_"+identifier)
    group.is_modifier = True
    for name in ["Breite", "Tiefe", "Hoehe"]:
        s = socket(group, name, value=1)
        s.min_value, s.max_value = .1, 5
        s.description = "Skalierungsfaktor; alle Bauteile bleiben zusammenpassend"
    angle = socket(group, "Drehung", value=0)
    angle.subtype = "ANGLE"
    socket(group, "Spielerfarbe", "NodeSocketMaterial", M["Spielerfarbe"])
    has_roof = any(p.kind in {"ROOF", "PYRAMID", "BUILDING"} for p in primitives)
    if has_roof:
        socket(group, "Dachhoehe", value=1).min_value = .1
        s = socket(group, "Dachueberstand", value=.035)
        s.min_value, s.max_value = 0, .15
    controls = node(group, "NodeGroupInput", -450, 400, "Gemeinsame Parameter")
    join = node(group, "GeometryNodeJoinGeometry", 2700, 100, "Alle geschlossenen Bauteile")
    for bauteil_id, part in enumerate(primitives):
        frame = node(group, "NodeFrame", (bauteil_id % 3)*900, -(bauteil_id//3)*800)
        frame.label = f"{bauteil_id+1:02d} / {part.kind} / {part.material}"
        def n(kind, x, y=0, label=""):
            return node(group, kind, x, y, label, frame)
        if part.kind in {"ROOF", "PYRAMID", "BUILDING"}:
            source = n("GeometryNodeGroup", 0, label="Grundriss und Dach gekoppelt")
            source.node_tree = BUILDING_GROUP if part.kind == "BUILDING" else (TOWER_ROOF_GROUP if part.kind == "PYRAMID" else ROOF_GROUP)
            for name, key in [("Breite", "width"), ("Tiefe", "depth")]:
                source.inputs[name].default_value = part.parameters[key]
            if part.kind == "BUILDING":
                source.inputs["Wandhoehe"].default_value = part.parameters["height"]
                source.inputs["Fassade"].default_value = M[part.material]
                source.inputs["Dach"].default_value = M[part.parameters["roof_material"]]
                source.inputs["Dach aktiv"].default_value = part.parameters.get("roof_enabled", True)
                if part.material == "Spielerfarbe":
                    link(group, controls.outputs["Spielerfarbe"], source.inputs["Fassade"])
                rh = part.parameters["roof_height"]
            else:
                rh = part.parameters["height"]
            height = n("ShaderNodeMath", 0, -430, "Dachneigung")
            height.operation = "MULTIPLY"
            height.inputs[1].default_value = rh
            link(group, controls.outputs["Dachhoehe"], height.inputs[0])
            link(group, height.outputs[0], source.inputs["Dachhoehe"])
            link(group, controls.outputs["Dachueberstand"], source.inputs["Ueberstand"])
            geometry = source.outputs["Geometry"]
        elif part.kind == "ICOSPHERE":
            source = n("GeometryNodeMeshIcoSphere", 0, label="Facettierter Rohstoffkörper")
            source.inputs["Radius"].default_value = part.parameters["Radius"]
            source.inputs["Subdivisions"].default_value = 1
            geometry = source.outputs["Mesh"]
        elif part.kind in {"MOUNTAIN", "PROFILE"}:
            # Die Ringe des Kegels bilden die Querschnitte und beide Abschlussflächen.
            rings = part.parameters["Rings"]
            count = len(rings[0])
            assert all(len(r) == count for r in rings)
            source = n("GeometryNodeMeshCone", -490, label="Querschnitte")
            source.fill_type = "NGON"
            source.inputs["Vertices"].default_value = count
            source.inputs["Side Segments"].default_value = len(rings)-1
            source.inputs["Radius Top"].default_value = 1
            index = n("GeometryNodeInputIndex", -730, -440)
            coords = n("GeometryNodeIndexSwitch", -490, -440, "Punkte der Querschnitte")
            coords.data_type = "VECTOR"
            link(group, index.outputs[0], coords.inputs["Index"])
            for i, point in enumerate(p for ring in rings for p in ring):
                if i >= len(coords.index_switch_items):
                    coords.index_switch_items.new()
                coords.inputs[i+1].default_value = point
            shape = n("GeometryNodeSetPosition", -240, 0)
            link(group, source.outputs["Mesh"], shape.inputs["Geometry"])
            link(group, coords.outputs[0], shape.inputs["Position"])
            facets = n("GeometryNodeTriangulate", 0, label="Flächen des Profils")
            link(group, shape.outputs[0], facets.inputs["Mesh"])
            geometry = facets.outputs["Mesh"]
        elif part.kind in {"CHIMNEY", "BOARDS", "RAHMEN"}:
            # Das geschlossene Wandprofil entlang des Grundrisses führen.
            # Profil-X folgt der äußeren Diagonale, Profil-Y zeigt nach unten.
            outline = part.parameters["Profile"]
            sides = part.parameters.get("Sides", 4)
            path = n("GeometryNodeCurvePrimitiveCircle", -240, 0, f"Grundriss mit {sides} Ecken")
            path.inputs["Resolution"].default_value = sides
            path.inputs["Radius"].default_value = .2
            profile = n("GeometryNodeCurvePrimitiveCircle", -510, -240)
            profile.inputs["Resolution"].default_value = len(outline)
            index = n("GeometryNodeInputIndex", -750, -460)
            points = n("GeometryNodeIndexSwitch", -510, -460, "Wand, Fugen und Innenkante")
            points.data_type = "VECTOR"
            link(group, index.outputs[0], points.inputs["Index"])
            for i, (radius, z) in enumerate(outline):
                if i >= len(points.index_switch_items):
                    points.index_switch_items.new()
                points.inputs[i+1].default_value = (radius/math.cos(math.pi/sides) - .2, -z, 0)
            shape = n("GeometryNodeSetPosition", -240, -240)
            link(group, profile.outputs["Curve"], shape.inputs["Geometry"])
            link(group, points.outputs[0], shape.inputs["Position"])
            source = n("GeometryNodeCurveToMesh", 0, -180)
            link(group, path.outputs["Curve"], source.inputs["Curve"])
            link(group, shape.outputs[0], source.inputs["Profile Curve"])
            geometry = source.outputs["Mesh"]
            if part.kind in {"BOARDS","RAHMEN"} and sides == 4:
                # Die vier Ecken vor dem Skalieren auf die Gebäudediagonalen drehen.
                turn = n("GeometryNodeTransform", 210, -180, "Ecken an den Stämmen")
                turn.inputs["Rotation"].default_value = (0, 0, math.pi/4)
                link(group, geometry, turn.inputs["Geometry"])
                geometry = turn.outputs["Geometry"]
        elif part.kind == "TORUS":
            path = n("GeometryNodeCurvePrimitiveCircle", 0, label="Geschlossener Rand")
            path.inputs["Resolution"].default_value = 8
            path.inputs["Radius"].default_value = part.parameters["Radius"]
            profile = n("GeometryNodeCurvePrimitiveCircle", 0, -240, "Vierseitiger Randquerschnitt")
            profile.inputs["Resolution"].default_value = 4
            profile.inputs["Radius"].default_value = part.parameters["Thickness"]
            source = n("GeometryNodeCurveToMesh", 250, -240)
            source.inputs["Fill Caps"].default_value = True
            link(group, path.outputs["Curve"], source.inputs["Curve"])
            link(group, profile.outputs["Curve"], source.inputs["Profile Curve"])
            geometry = source.outputs["Mesh"]
        else:
            source = n("GeometryNodeMeshCube" if part.kind == "CUBE" else "GeometryNodeMeshCone", 0)
            for name, value in part.parameters.items():
                if name != "Cap Material":
                    source.inputs[name].default_value = value
            if part.kind == "CUBE":
                for axis in "XYZ":
                    source.inputs["Vertices "+axis].default_value = 2
                geometry = source.outputs["Mesh"]
            else:
                source.fill_type = "NGON"
                source.inputs["Side Segments"].default_value = 1
                source.inputs["Fill Segments"].default_value = 1
                center = n("GeometryNodeTransform", 230, -300, "Kegel um lokale Mitte zentrieren")
                center.inputs["Translation"].default_value = (0, 0, -part.parameters["Depth"]/2)
                link(group, source.outputs["Mesh"], center.inputs["Geometry"])
                geometry = center.outputs["Geometry"]
        transform = n("GeometryNodeTransform", 260, 70, "Bauteil im dreidimensionalen Modell")
        transform.inputs["Translation"].default_value = part.position
        transform.inputs["Rotation"].default_value = tuple(part.rotation_euler)
        transform.inputs["Scale"].default_value = part.scale
        link(group, geometry, transform.inputs["Geometry"])
        geometry = transform.outputs["Geometry"]
        if part.kind != "BUILDING":
            mat = n("GeometryNodeSetMaterial", 490, 70, part.material)
            mat.inputs["Material"].default_value = M[part.material]
            if part.material == "Spielerfarbe":
                link(group, controls.outputs["Spielerfarbe"], mat.inputs["Material"])
            link(group, geometry, mat.inputs["Geometry"])
            geometry = mat.outputs["Geometry"]
            if "Cap Material" in part.parameters:
                caps = n("FunctionNodeBooleanMath", 490, -230, "Beide Stirnflächen")
                caps.operation = "OR"
                link(group, source.outputs["Top"], caps.inputs[0])
                link(group, source.outputs["Bottom"], caps.inputs[1])
                end_material = n("GeometryNodeSetMaterial", 710, 70, "Helles Stirnholz auf beiden Seiten")
                end_material.inputs["Material"].default_value = M[part.parameters["Cap Material"]]
                link(group, geometry, end_material.inputs["Geometry"])
                link(group, caps.outputs[0], end_material.inputs["Selection"])
                geometry = end_material.outputs["Geometry"]
        if bauteilnummern:
            merkmal = n("GeometryNodeStoreNamedAttribute", 940, 70, "Bruchteil")
            merkmal.domain = "FACE"
            merkmal.data_type = "INT"
            merkmal.inputs["Name"].default_value = "bauteil"
            merkmal.inputs["Value"].default_value = bauteil_id
            link(group, geometry, merkmal.inputs["Geometry"])
            geometry = merkmal.outputs["Geometry"]
        link(group, geometry, join.inputs["Geometry"])
    bounds = node(group, "GeometryNodeBoundBox", 2950, -220)
    link(group, join.outputs["Geometry"], bounds.inputs["Geometry"])
    split = node(group, "ShaderNodeSeparateXYZ", 3170, -220)
    link(group, bounds.outputs["Min"], split.inputs["Vector"])
    low = math_node(group, "MULTIPLY", split.outputs["Z"], -1, 3390, -220)
    offset = vector_node(group, (0, 0, low), 3610, -220)
    geometry = transform_geometry(group, join.outputs["Geometry"], offset, 3830, 100)
    scale = vector_node(group, tuple(controls.outputs[k] for k in ["Breite", "Tiefe", "Hoehe"]), 3610, 450)
    rot = vector_node(group, (0, 0, controls.outputs["Drehung"]), 3830, 450)
    geometry = transform_geometry(group, geometry, (0, 0, 0), 4060, 100, rotation=rot, scale=scale)
    flat = node(group, "GeometryNodeSetShadeSmooth", 4300, 100, "Lesbare Flächen aus allen Richtungen")
    flat.domain = "FACE"
    flat.inputs["Shade Smooth"].default_value = False
    link(group, geometry, flat.inputs["Geometry"])
    if identifier.endswith("MINE"):
        # Nur die Rinde der Stollenstützen runden. Die hellen Schnittflächen
        # behalten ihre eigenen Normalen an den Stirnkanten.
        bark = node(group, "GeometryNodeMaterialSelection", 4070, -180, "Rinde der Stämme")
        bark.inputs["Material"].default_value = M["Holz"]
        link(group, bark.outputs["Selection"], flat.inputs["Shade Smooth"])
    output = node(group, "NodeGroupOutput", 4540, 100)
    link(group, flat.outputs["Geometry"], output.inputs["Geometry"])
    if obj is not None:
        modifier = obj.modifiers.new("Prozedurales Spielbrett-Modell", "NODES")
        modifier.node_group = group
    return group


def house(x=0, y=0, w=.65, d=.5, h=.4, mat="Beton", base=0, roof_material="Dach"):
    return primitive("BUILDING", (x, y, base),
                     {"width": w, "depth": d, "height": h,
                      "roof_height": min(w, d)*.38, "roof_material": roof_material}, mat)


def tree(x, y, scale=1):
    cyl((x, y, .16*scale), .055*scale, .32*scale, "Holz", 5)
    cone((x, y, .49*scale), .25*scale, 0, .58*scale, "Wald", 5)


def rail(y=0, length=1.4):
    for i in range(6):
        box((-length/2 + length*(i+.5)/6, y, .035), (.09, .42, .07), "Holz")
    for offset in [-.14, .14]:
        box((0, y+offset, .09), (length, .045, .055), "Metall")


def station(kind, mit_gleis=True):
    box((0, .04, .055), (1.35, .77, .11))
    if mit_gleis:
        rail(-.60, 1.5)
    if kind == 2:
        # Der Hauptstadtumbau braucht nur Bretter und Ziegel.
        holzhaus(0, 0, 1.05, .50, .11, .206, lagen=3, spalten=2, dachbretter=1, dachreihen=2,
                 oeffnungen=[(0,0,.224,0,2), (0,-.344,.204,1,2), (0,.344,.204,1,2),
                             (3,0,.204,1,2)])
        box((0,0,.882),(.304,.304,.394),"Spielerfarbe")
        box((0,0,1.076),(.35,.35,.046),"Holz")
        roof(0,0,1.099,.294,.294,.201,"Tonrot",pyramid=True)
        zifferblatt(0,-.16,.957)
        return
    # Empfangshalle mit Ziegelfeldern, Stahlstützen und Vordach am Gleis.
    w, h = (.78,.40) if kind == 0 else (1.05,.50)
    traufe = .11+h
    house(w=w, d=.50, h=h, base=.11, mat="Ziegelrot", roof_material="Baustahl")
    for s in (-1,1):
        for y in (-.25,.25):
            box((s*w/2,y,.11+h/2),(.052,.052,h),"Baustahl")
        beam((s*w*.46,-.255,traufe-.156),(s*w*.46,-.35,traufe-.055),.031,"Baustahl")
    box((0,-.303,traufe-.033),(w+.083,.124,.044),"Spielerfarbe")
    box((0,-.308,traufe-.005),(w+.096,.132,.022),"Stahlblech")
    if kind == 1:
        box((0,0,traufe+.19),(.855,.164,.10),"Seeglas")
        roof(0,0,traufe+.24,.848,.155,.069,"Stahlblech")
    else:
        for x in (-.21,.21):
            roof(x,0,traufe,.001,.51,.198,"Stahlblech")


def zifferblatt(x, y, z):
    uhr = cyl((x,y,z),.102,.022,"Papier",8)
    uhr.rotation_euler.x = math.pi/2
    for dx,dz in ((.048,.052),(-.041,.014)):
        winkelprofil((x,y-.017,z),(x+dx,y-.017,z+dz),.015,"Dunkel")


def crane(x, y, h):
    # Schwenkkran mit Gegengewicht, schrägem Ausleger und frei hängendem Haken.
    box((x,y,.345),(.104,.11,.45),"Baustahl")
    box((x,y,.57),(.256,.157,.093),"Kranlack")
    box((x-.071,y,.663),(.113,.149,.108),"Kabine")
    ende = x+.41
    beam((x+.056,y,.582),(ende,y,h),.063,"Kranlack")
    winkelprofil((x-.105,y,.593),(x+.012,y,h+.068),.042,"Kranlack")
    winkelprofil((x+.012,y,h+.068),(ende,y,h),.019,"Baustahl")
    beam((ende,y,h),(ende,y,h-.317),.016,"Baustahl")
    box((ende,y,h-.325),(.057,.054,.072),"Kranlack")


def harbor(big=False):
    box((0,0,.06),(1.30,.85,.12))
    # Durchfahrbarer Kaispeicher mit stahlblauem Blechdach.
    x, y = -.302, .131
    wandfeld(x,-.074,0,.59,.12,.327,"Ziegelrot",.60,True)
    wandfeld(x,.336,math.pi,.59,.12,.327,"Ziegelrot",.60,True)
    wandfeld(x-.295,y,-math.pi/2,.36,.12,.327,"Ziegelrot",.52)
    box((x+.28,y,.2835),(.03,.36,.327),"Ziegelrot")
    for seite in (-1,1):
        for ende in (-1,1):
            box((x+seite*.295,y+ende*.205,.2835),(.048,.048,.327),"Baustahl")
    roof(x,y,.447,.59,.41,.122,"Baustahl")
    box((x,-.088,.428),(.667,.082,.046),"Spielerfarbe")
    crane(.226,.194,.874)
    for u in (-.45,.35):
        for v in (-.067,0,.067):
            box((u+v,-.615,.065),(.063,.38,.13),"Holzschnitt" if v else "Holz")
        for v in (-.50,-.74):
            cyl((u,v,.16),.035,.11,"Baustahl",4)
    if big:
        crane(-.52,-.30,.785)
        box((.392,-.174,.236),(.355,.24,.232),"Spielerfarbe")
        for u in (.273,.511):
            box((u,-.174,.239),(.027,.25,.24),"Baustahl")
    else:
        for u in (-.463,-.302,-.141):
            roof(u,y,.447,.003,.417,.131,"Stahlblech")
        for u in (.12,.30):
            box((u,-.195,.191),(.158,.157,.142),"Holz")


def ship(war=False):
    # Sechseckiger Rumpf mit flachem Deck, nach unten schmaler; Aufbauten sitzen auf.
    hull = cone((0, 0, .12), .46, .64, .24, "Militaer" if war else "Spielerfarbe", 6)
    hull.scale = (1.30, .52, 1)
    deck = cyl((0, 0, .255), .64, .03, "Metall", 6)
    deck.scale = (1.30, .52, 1)
    box((-.34, 0, .395), (.27, .27, .25), "Beton")
    for y in [-.142, .142]:
        box((-.34, y, .44), (.18, .016, .065), "Dunkel")
    cyl((-.38, 0, .59), .06, .14, "Dunkel", 6)
    if war:
        cyl((.22, 0, .36), .15, .18, "Militaer", 6)
        beam((.22, 0, .41), (.68, 0, .45), .065)
        beam((-.11, 0, .27), (-.11, 0, .76), .035)
    else:
        for x, mat in [(-.02, "Dach"), (.30, "Signal")]:
            box((x, 0, .37), (.27, .28, .20), mat)


def bank_materialien():
    for name, color in {
        "Bank_Kalkstein": (.76, .82, .79),
        "Bank_Glas": (.025, .24, .24),
        "Bank_Gold": (.94, .53, .13),
        "Bank_Mint": (.16, .83, .39),
        "Bank_Banderole": (.98, .93, .66),
        "Zentralbank_Lapis": (.05, .13, .32),
        "Zentralbank_Sockel": (.23, .32, .39),
    }.items():
        M[name] = bpy.data.materials.get(name) or material(name, color)


def bank_medaillon(x, y, z, radius):
    sign = cyl((x, y, z), radius, .033, "Bank_Gold", 8)
    sign.rotation_euler.x = math.pi / 2


def geldbuendel(x, y, basis, lagen, winkel):
    hoehe = .071 * lagen
    z = basis + hoehe / 2
    box((x, y, z), (.21, .134, hoehe), "Bank_Mint", winkel)
    box((x, y, z), (.054, .142, hoehe + .004), "Bank_Banderole", winkel)
    if lagen == 3:
        box((x, y, basis + .071), (.209, .135, .009), "Bank_Glas", winkel)


def bank(fuellstand=0):
    bank_materialien()
    stein, glas, gold = "Bank_Kalkstein", "Bank_Glas", "Bank_Gold"
    box((0, 0, .055), (1.34, 1.07, .11), "Metall")
    box((0, 0, .133), (1.25, 1.00, .046), stein)
    box((0, 0, .44), (1.05, .72, .57), glas)
    box((0, 0, .75), (1.22, .90, .08), "Tonrot")
    box((0, 0, .805), (1.16, .86, .032), gold)
    box((0, 0, 1.015), (.57, .47, .39), glas)
    roof(0,0,1.204,.605,.49,.089,"Tonrot",pyramid=True)
    box((0, 0, 1.296), (.252, .204, .072), "Spielerfarbe")
    for y in (-.356, .356):
        for x in (-.49, -.28, .28, .49):
            box((x, y, .44), (.086, .104, .57), stein if abs(x) < .4 else "Dach")
        bank_medaillon(0, y * .72, 1.05, .102)
    for x in (-.525, .525):
        box((x, 0, .48), (.026, .74, .040), gold)
    for x in (-.288, .288):
        box((x, 0, 1.02), (.04, .48, .39), "Spielerfarbe")

    # Zuerst die beiden Dachterrassen, danach Stapel an den Eingängen.
    stapel = [
        (-.42, -.15, .821, 2, -.19), (.42, .15, .821, 2, -.19),
        (.40, -.21, .821, 3, .18), (-.40, .21, .821, 3, .18),
        (-.25, -.435, .156, 2, .14), (.25, .435, .156, 2, .14),
        (.33, -.44, .156, 3, -.20), (-.33, .44, .156, 3, -.20),
        (.04, -.344, .821, 2, -.09), (-.04, .344, .821, 2, -.09),
    ]
    for eintrag in stapel[:(0, 2, 4, 10)[fuellstand]]:
        geldbuendel(*eintrag)


def zentralbank():
    bank_materialien()
    stein, blau, gold = "Bank_Kalkstein", "Zentralbank_Lapis", "Bank_Gold"
    sockel = "Zentralbank_Sockel"
    box((0, 0, .07), (1.94, 1.53, .14), sockel)
    box((0, 0, .18), (1.82, 1.42, .08), stein)
    box((0, 0, .46), (1.42, .93, .48), blau)
    box((0, 0, .72), (1.63, 1.19, .10), stein)
    box((0, 0, .79), (1.57, 1.14, .04), gold)
    box((0, 0, 1.02), (.97, .80, .42), stein)
    box((0, 0, 1.25), (1.06, .87, .07), sockel)
    cyl((0, 0, 1.36), .40, .16, gold, 8)
    cone((0, 0, 1.58), .40, .185, .29, blau, 8)
    cyl((0, 0, 1.73), .188, .048, gold, 8)
    cone((0, 0, 1.825), .055, .0, .14, gold, 8)
    for x in (-.61, .61):
        box((x, 0, .91), (.34, .86, .20), blau)
        box((x, 0, 1.02), (.38, .90, .038), stein)
    for y in (-.51, .51):
        for x in (-.64, -.42, .42, .64):
            box((x, y, .46), (.083, .117, .48), stein)
        bank_medaillon(0, y * .80, 1.04, .17)
        box((0, y * 1.09, .27), (.46, .22, .10), sockel)
        box((0, y * 1.14, .235), (.53, .25, .054), stein)


BANK_VARIANTEN = [
    ("GESCHAEFTSBANK_EINE_ANLEIHE", "Geschäftsbank · Stufe 2", lambda: bank(1)),
    ("GESCHAEFTSBANK_ZWEI_ANLEIHEN", "Geschäftsbank · Stufe 3", lambda: bank(2)),
    ("GESCHAEFTSBANK_VIELE_ANLEIHEN", "Geschäftsbank · Stufe 4", lambda: bank(3)),
    ("ZENTRALBANK", "Zentralbank", zentralbank),
]


def profilbrett(x, breite, querschnitt, farbe):
    """Geschlossenes Profil zwischen zwei Stirnflächen entlang der X-Achse."""
    # Die Punkte im YZ-Schnitt müssen von +X aus im Uhrzeigersinn laufen.
    (a, b), (c, d), (e, f) = querschnitt[:3]
    if (c-a)*(f-b) > (d-b)*(e-a):
        querschnitt = querschnitt[::-1]
    ringe = [[(x+ende*breite/2, y, z) for y, z in querschnitt] for ende in (-1, 1)]
    return primitive("PROFILE", (0, 0, 0), {"Rings": ringe}, farbe)


def ziegelhang(x, y, first, breite, tiefe, gefaelle, seite, spalten=3, reihen=3, bretter=2):
    """Zwei Dachbretter und versetzte, keilförmige Tonziegel auf derselben Schräge."""
    def punkt(abstand, hoehe):
        return y + seite*abstand, first - gefaelle*abstand + hoehe

    for i in range(bretter):
        a, b = i*tiefe/bretter, (i+1)*tiefe/bretter - .003
        profilbrett(x, breite, [punkt(a, 0), punkt(b, 0), punkt(b, .029), punkt(a, .029)],
                    "Holz" if i == 0 else "Holzschnitt")
    for reihe in range(reihen):
        anfang = reihe*tiefe/reihen
        ende = (reihe+1)*tiefe/reihen + .012
        schnitt = [punkt(anfang, .028), punkt(ende, .028), punkt(ende, .066)]
        # Der Stoß sitzt in jeder zweiten Reihe um ein Drittel des Ziegels versetzt.
        fugen = [0] + [(i-.33*(reihe % 2))/spalten for i in range(1, spalten)] + [1]
        for i, (links, rechts) in enumerate(zip(fugen, fugen[1:])):
            farbe = "Dach" if (i+reihe) % 3 else "Ziegelrot"
            profilbrett(x + breite*(links+rechts-1)/2, breite*(rechts-links)-.008, schnitt, farbe)


def stammrahmen(x, y, winkel, breite, unten, oben, radius=.028, tuer=False, rund=False):
    """Geschnittene Rundhölzer auf Gehrung. Die lichte Fläche bleibt vollständig frei."""
    # Halbe Sechskantstämme mit flacher Auflage auf der Wand. Der Eingang
    # reicht ohne unteren Querbalken bis zum Boden.
    r = radius
    profil = [(-r, -.009), (-.5*r, .866*r+.003), (.5*r, .866*r+.003), (r, -.009)]
    if rund:
        # Am Forsthaus ragt der unbesäumte Sturz über beide Stämme hinaus.
        for s in (-1,1):
            cyl((x+s*breite/2,y-.009,(oben+unten)/2),r,oben-unten,"Eichenholz",5)
        sturz = cyl((x,y-.009,oben),r*1.12,breite+3.6*r,"Eichenholz",5)
        sturz.rotation_euler.y = math.pi/2
        sturz.parameters["Cap Material"] = "Holzschnitt"
    elif not tuer:
        halb = breite/2
        ring = primitive("RAHMEN", (x,y,(oben+unten)/2),
                         {"Profile": [(halb+u,v) for u,v in profil], "Sides":4}, "Eichenholz")
        ring.rotation_euler = Euler((math.pi/2, 0, winkel))
        ring.scale = (1, (oben-unten)/breite, 1)
    else:
        ringe = []
        for s, z in [(-1,unten),(-1,oben),(1,oben),(1,unten)]:
            ringe.append([(s*(breite/2+u), -v, z+(u if z==oben else 0))
                          for u,v in profil])
        primitive("PROFILE", (x,y,0), {"Rings":ringe}, "Eichenholz", winkel)


def wandfeld(x, y, winkel, breite, basis, hoehe, material, anteil=.5, eingang=False, radius=.025):
    """Wandfeld mit freiem Querschnitt. Der lokale Außenraum liegt vor der Wand (−Y)."""
    halb = breite/2
    licht = halb*anteil
    if eingang:
        sturz = hoehe*.72
        pfad = [(-halb,0),(-halb,hoehe),(halb,hoehe),(halb,0),
                (licht,0),(licht,sturz),(-licht,sturz),(-licht,0)]
        ringe = [[(u,v,z) for u,z in pfad] for v in (.03,0)]
        primitive("PROFILE",(x,y,basis),{"Rings":ringe},material,winkel)
        stammrahmen(x,y,winkel,licht*2,basis,basis+sturz,radius,True)
    else:
        # Geschlossene, drei Zentimeter tiefe Fensterlaibung.
        profil = [(licht,-.03),(licht,0),(halb,0),(halb,-.03)]
        wand = primitive("RAHMEN",(x,y,basis+hoehe/2),{"Profile":profil},material)
        wand.rotation_euler = Euler((math.pi/2,0,winkel))
        wand.scale = (1,hoehe/breite,1)
        rand = hoehe*(1-anteil)/2
        stammrahmen(x,y,winkel,licht*2,basis+rand,basis+hoehe-rand,radius)


def empfangswaende():
    # Normierter hohler Baukörper. Dieselben Breiten- und Tiefeneingaben
    # skalieren unten die Wandfelder und oben die Dachgruppe.
    for s in (-1,1):
        wandfeld(.5*s,0,s*math.pi/2,.94,0,1,"Spielerfarbe",.34,radius=.042)
        wandfeld(.334*s,-.5,0,.332,0,1,"Spielerfarbe",.49,radius=.019)
    wandfeld(0,-.5,0,.336,0,1,"Spielerfarbe",.59,True,.033)
    wandfeld(0,.5,math.pi,1,0,1,"Spielerfarbe",.20,True,.033)
    gruppe = geometry_nodes(None,"Empfangswaende")
    parts.clear()
    return gruppe


def holzwaende(x, y, basis, breite, tiefe, hoehe, lagen, oeffnungen, seiten=4, rundtuer=False):
    """Lagen an Tür- und Fensterpfosten enden lassen, über Eck auf Gehrung führen.

    Öffnung = Wand (ab Front gegen Uhrzeigersinn), Mitte, Breite, erste und
    letzte ausgesparte Lage. Lage 0 kennzeichnet einen ebenerdigen Eingang.
    """
    stufe = hoehe/lagen
    halbe = breite/2
    abstand = tiefe/2 if seiten==4 else halbe/math.tan(math.pi/seiten)
    def punkt(j, t, aussen=0):
        a = j*math.tau/seiten
        r = halbe if seiten==4 and j%2 else abstand
        return (x+t*math.cos(a)+(r+aussen)*math.sin(a),
                y+t*math.sin(a)-(r+aussen)*math.cos(a))

    for j, t, b, von, bis in oeffnungen:
        stammrahmen(*punkt(j,t), j*math.tau/seiten, b, basis+von*stufe,
                    basis+bis*stufe-(.024 if bis==lagen else 0), min(.029, b*.16), von==0, rundtuer and von==0)
    i = 0
    while i < lagen:
        z = basis+i*stufe
        farbe = "Sand" if i%2 else "Holzschnitt"
        def aussparungen(lage):
            return sorted((j,t-b/2,t+b/2) for j,t,b,von,bis in oeffnungen if von<=lage<bis)
        luecken = aussparungen(i)
        # Gleicher Verlauf in benachbarten Turmlagen: ein gemeinsames Innenprofil.
        n = 1
        while seiten==6 and i+n<lagen and aussparungen(i+n)==luecken:
            n += 1
        i += n
        umriss = [(r,j*stufe) for j in range(n) for r in (-.006,.014)]
        # Beim doppelten Profil bleibt eine durchgehende Innenwand hinter
        # dem Falz. Sonst lägen drei Stirnpunkte auf derselben Geraden.
        innen = -.013 if n>1 else -.006
        umriss[0] = (innen, 0)
        umriss.append((innen,n*stufe+.004))
        if not luecken:
            profil = [(halbe+r,h) if seiten==4 else (abstand+r,h) for r,h in reversed(umriss)]
            kranz = primitive("BOARDS", (x,y,z), {"Profile":profil, "Sides":seiten}, farbe)
            if seiten == 4:
                kranz.scale = (1,tiefe/breite,1)
            continue

        def schnitt(j, t=None):
            # Am rechten Ende der Wand verläuft der Schnitt auf der Winkelhalbierenden.
            ecke = abstand if seiten==4 and j%2 else halbe
            def punkt3d(q,h):
                ort = t if t is not None else ecke+q*math.tan(math.pi/seiten)
                return (*punkt(j, ort, q), z+h)
            return [punkt3d(q,h) for q,h in umriss]

        for k, (j, _, ende) in enumerate(luecken):
            ziel, anfang, _ = luecken[(k+1)%len(luecken)]
            if k==len(luecken)-1:
                ziel += seiten
            ringe = [schnitt(j, ende), *(schnitt(a) for a in range(j,ziel)), schnitt(ziel,anfang)]
            primitive("PROFILE", (0,0,0), {"Rings":ringe}, farbe)


def holzhaus(x, y, w, h, basis, giebel=.205, lagen=4, spalten=3, oeffnungen=(), dachbretter=2, rundtuer=False, dachreihen=3):
    """Vier Rundstämme, überlappende Bretter, geschlossene Giebel und gedecktes Satteldach."""
    anfang = len(parts)
    d = w/2  # Achsabstand der Eckstämme im Verhältnis 2:1.
    oben = basis+h
    radius = .046
    gefaelle = 2*giebel/d
    giebelrand = d/2+.012/gefaelle
    for seite in (-1, 1):
        for ende in (-1, 1):
            stamm = cyl((x+seite*w/2, y+ende*d/2, basis+h/2), radius, h, "Holz", 5)
            stamm.parameters["Cap Material"] = "Holzschnitt"
        profilbrett(x+seite*w/2, .034, [(y-giebelrand, oben-.012), (y, oben+giebel),
                                        (y+giebelrand, oben-.012)], "Holz")
    holzwaende(x, y, basis, w, d, h, lagen, oeffnungen, rundtuer=rundtuer)
    dach = len(parts)
    first = oben + giebel
    breite = w+.126
    for seite in (-1, 1):
        ziegelhang(x, y, first, breite, d/2+.042, gefaelle, seite, spalten, reihen=dachreihen, bretter=dachbretter)
    profilbrett(x, breite+.012, [(y-.039, first+.006), (y, first+.059),
                                 (y+.039, first+.006)], "Tonrot")
    for index in range(anfang, len(parts)):
        parts[index].baugruppe = "Dach" if index >= dach else "Wand"


STALL_X, STALL_Y = -.265, .19
WEIDE = Vector((.44, .025, .06))
TORFLUEGEL = {"Tor links": -1, "Tor rechts": 1}


def farm():
    box((0,0,.03),(1.50,.92,.06),"Wiese")
    x, y = STALL_X, STALL_Y
    w = .82
    vorne, hinten = y-w/4, y+w/4
    links, rechts = x-w/2, x+w/2
    holzhaus(x,y,w,.446,.06,.215,lagen=3,spalten=2,dachbretter=1,
             oeffnungen=[(0,0,.378,0,3),(1,0,.176,1,2)])
    # Geschlossen bilden die vier Streben das Kreuz des alten Scheunentors.
    for name, seite in TORFLUEGEL.items():
        box((x+seite*.085,vorne-.057,.242),(.166,.038,.356),"Eichenholz")
        for ende in (-1, 1):
            winkelprofil((x+seite*.006,vorne-.085,.242),
                         (x+seite*.152,vorne-.085,.242+ende*.152),.032,"Holzschnitt")
        for teil in parts[-3:]:
            teil.baugruppe = name
    # Vom linken vorderen zum rechten hinteren Eckstamm um die ganze Weide.
    zaun = [(links,vorne),(links,-.414),(.695,-.414),(.695,hinten),(rechts,hinten)]
    for px,py in zaun[1:-1]:
        winkelprofil((px,py,.06),(px,py,.312),.055,"Holz")
    for a,b in zip(zaun,zaun[1:]):
        winkelprofil((*a,.205),(*b,.205),.052,"Holzschnitt")
    heu = cyl((.416,.302,.141),.081,.221,"Roggen",5)
    heu.rotation_euler.y=math.pi/2
    heu.parameters["Cap Material"]="Sand"

    # Das Rind steht rechts auf der Weide und blickt zum vorderen Zaun.
    for i,(dx,dy) in enumerate([(-.05,.088),(.05,.088),(-.05,-.039),(.05,-.039)]):
        winkelprofil(WEIDE+Vector((dx,dy,0)),WEIDE+Vector((dx,dy,.111)),.036,"Dunkel")
        parts[-1].baugruppe = f"Lauf{i}"
    box(WEIDE+Vector((0,.012,.14)),(.134,.22,.13),"Kalk")
    box(WEIDE+Vector((0,-.018,.142)),(.14,.081,.133),"Dunkel")
    box(WEIDE+Vector((0,-.085,.168)),(.104,.100,.109),"Dunkel")
    box(WEIDE+Vector((0,-.132,.143)),(.088,.050,.055),"Dach")
    winkelprofil(WEIDE+Vector((-.095,-.066,.21)),WEIDE+Vector((.095,-.066,.21)),.033,"Eichenholz")
    for teil in parts[-5:]:
        teil.baugruppe = "Rind"


def fisher():
    # Landungssteg, Reusenhaus und zum Trocknen aufgehängter Fang.
    for x in (-.65,.65):
        for y in (-.293,.293):
            cyl((x,y,.105),.052,.21,"Holz",4).parameters["Cap Material"]="Holzschnitt"
    for i in range(4):
        box(((i-1.5)*.361,0,.143),(.357,.72,.065),"Holzschnitt" if i%2 else "Sand")
    holzhaus(-.252,.103,.779,.343,.175,.18,lagen=3,spalten=2,dachbretter=1,
             oeffnungen=[(0,0,.207,1,2),(3,0,.16,1,2)])
    for x in (.267,.633):
        winkelprofil((x,.128,.175),(x,.128,.751),.051,"Holz")
    winkelprofil((.209,.128,.744),(.697,.128,.744),.053,"Eichenholz")
    for x in (.334,.54):
        fisch = primitive("ICOSPHERE",(x,.128,.489),{"Radius":1},"Stahlblech")
        fisch.scale = (.083,.054,.151)
        schwanz = cone((x,.128,.664),.012,.084,.144,"Kabine",3)
        schwanz.scale=(1,.46,1)
    rumpf=cone((-.112,-.239,.255),.17,.23,.152,"Spielerfarbe",6)
    rumpf.scale=(2.29,.532,1)
    innen=cyl((-.112,-.239,.334),.188,.013,"Kabine",6)
    innen.scale=(2.32,.5,1)
    for x in (-.24,.054):
        box((x,-.239,.351),(.072,.24,.028),"Holzschnitt")


def ziegelofen(x, y, basis, mass, hoehe):
    """Offener Feuerraum mit Wangen, fünf Bogensteinen und hohlem Schornstein."""
    start = len(parts)
    box((0,.176,.162),(.428,.086,.324),"Ziegelrot")
    for seite in (-1, 1):
        box((seite*.16,-.036,.162),(.108,.34,.324),"Dach")
    # Der Bogen sitzt vor dem Feuerraum. Der gesimsartige Absatz trennt die Ziegellagen.
    for i in range(-2,3):
        a = i*math.pi/5
        stein = cone((.147*math.sin(a),-.213,.132+.147*math.cos(a)),
                     .048,.082,.084,"Tonrot" if i%2 else "Ziegelrot",4,math.pi/4)
        stein.rotation_euler.rotate(Euler((0,a,0)))
    profil = [(.064,hoehe/mass), (.064,.314), (.22,.314), (.123,.402),
              (.123,hoehe/mass-.066), (.151,hoehe/mass)]
    primitive("CHIMNEY", (0,0,0), {"Profile": profil[::-1]}, "Dach", math.pi/4)
    for teil in parts[start:]:
        teil.position = tuple(Vector((x,y,basis))+Vector(teil.position)*mass)
        teil.scale = (mass,)*3
    cone((x,y-.142*mass,basis+.081*mass),.085*mass,0,.162*mass,"Kranlack",4)


def butcher():
    M["Eiche"] = bpy.data.materials.get("Eiche") or material("Eiche", (.21, .095, .04))
    M["Schinken"] = bpy.data.materials.get("Schinken") or material("Schinken", (.49, .055, .035))

    box((0, 0, .025), (1.50, .75, .05), "Fels")
    holzhaus(-.242, .1, .866, .46, .05, .223, lagen=3, spalten=2, dachbretter=1,
             oeffnungen=[(3,0,.19,0,2)])

    ziegelofen(.54, .104, .05, .86, .87)

    # Zwei Schinken am Querbalken im Hof.
    for x in (-.112, .438):
        winkelprofil((x,-.223,.05),(x,-.223,.576),.062,"Eiche")
    box((.163, -.223, .56), (.636, .08, .065), "Holz")
    for x, z in ((.036, .29), (.294, .245)):
        winkelprofil((x,-.223,z),(x,-.223,.54),.036,"Papier")
        keule = cone((x,-.223,z),.115,.097,.16,"Schinken",5)
        keule.rotation_euler.x = 1.27
        keule.parameters["Cap Material"] = "Dach"

    # Hackklotz mit heller Schnittfläche und schräg eingeschlagenem Beil.
    klotz = cyl((-.431, -.243, .155), .119, .21, "Holz", 4)
    klotz.parameters["Cap Material"] = "Papier"
    box((-.431, -.243, .30), (.16, .027, .14), "Metall").rotation_euler.y = -.48
    beam((-.391, -.243, .378), (-.211, -.243, .472), .04, "Eiche")


def wheat_field():
    # Vier parallele Getreidebahnen, eine halb abgeerntet.
    box((0,0,.038),(1.24,.963,.076),"Eichenholz")
    for reihe in range(4):
        x=-.444+reihe*.296
        box((x,0,.097),(.262,.90,.044),"Wiese")
        for i in range(5 if reihe<3 else 2):
            h=.203+.023*((i+reihe)%3)
            bund=cone((x,.34-i*.171,.106+h/2),.093,.142,h,
                      "Roggen" if (i+reihe)%2 else "Signal",4,math.pi/4)
            bund.scale=(1.21,.814,1)
            bund.parameters["Cap Material"]="Sand" if i%2 else "Signal"
    for y in (-.43,.43):
        for x in (-.59,.59):
            box((x,y,.166),(.054,.058,.317),"Holz")
        box((0,y,.205),(1.238,.034,.057),"Holzschnitt")
    # Vogelscheuche mit Strohhut und ausgebreiteten Ärmeln.
    box((.438,-.163,.347),(.044,.045,.58),"Holz")
    box((.438,-.163,.512),(.353,.069,.061),"Spielerfarbe")
    cone((.438,-.163,.437),.105,.075,.198,"Spielerfarbe",5)
    cyl((.438,-.163,.622),.079,.145,"Holzschnitt",6)
    cyl((.438,-.163,.702),.133,.033,"Tonrot",7)
    cone((.438,-.163,.752),.086,.053,.074,"Roggen",6)


MUEHLEN_NABE = Vector((0, -.501, .858))


def windmill():
    # Die vordere Turmwand steht parallel zur Flügelebene. Radius bis zur
    # Stammmitte, Apothem bis zur Mitte jedes der sechs Bretter.
    radius, sockel, traufe = .345, .094, 1.037
    apothem = radius * math.cos(math.pi/6)
    cyl((0, 0, sockel/2), .401, sockel, "Fels", 6)
    for i in range(6):
        winkel = i*math.pi/3
        mitte = (radius*math.cos(winkel), radius*math.sin(winkel), (sockel+traufe)/2)
        stamm = cyl(mitte, .043, traufe-sockel, "Holz", 5)
        stamm.parameters["Cap Material"] = "Holzschnitt"
    holzwaende(0,0,sockel,radius,2*apothem,traufe-sockel,5,
               [(0,0,.191,0,2),(1,0,.173,2,3),(5,0,.173,2,3)], seiten=6)

    # Sechs Dachflächen laufen in einem Punkt zusammen. Jede Ziegelreihe
    # liegt auf der Holzschalung und ragt über die nächsttiefere Reihe.
    dach = len(parts)
    dachradius, hoehe = .444, .536
    cone((0, 0, traufe+hoehe/2), dachradius, 0, hoehe, "Holzschnitt", 6)
    innen = dachradius*math.cos(math.pi/6)
    # Durchlaufende Pfannenreihen folgen den sechs Dachflächen ohne
    # doppelte Stirnflächen an den Graten.
    for i in range(3):
        unten, oben = innen*(1-i/4), innen*(1-(i+1)/4)
        profil = [(oben,(i+1)*hoehe/4),(unten+.034,i*hoehe/4),(unten-.001,i*hoehe/4)]
        primitive("BOARDS", (0,0,traufe), {"Profile": profil,"Sides":6},
                  "Dach" if i%2 else "Ziegelrot")
    cone((0, 0, traufe+hoehe*.875+.013), dachradius/4+.037, 0, hoehe/4+.026, "Tonrot", 6)

    # Welle über die Traufkante hinausführen, damit die vier Flügel frei bleiben.
    rad = len(parts)
    nabe, front = MUEHLEN_NABE.z, MUEHLEN_NABE.y
    cyl((0, -.40, nabe), .06, .315, "Holz", 4).rotation_euler.x = math.pi/2
    for i in range(4):
        angle = math.radians(35 + i * 90)
        x, z = math.sin(angle), math.cos(angle)
        if i < 2:
            winkelprofil((-x*.72,front,nabe-z*.72),(x*.72,front,nabe+z*.72),.06,"Holz")
        # Leicht zulaufendes Tuch mit schmaler Hinterkante.
        segel = primitive("PROFILE", (x*.46+z*.08,front,nabe+z*.46-x*.08),
                          {"Rings":[[(-.07,-.0135,h),(-.07,.0135,h),(.07,0,h)]
                                    for h in (-.225,.225)]}, "Kalk")
        segel.rotation_euler.y=angle
    cyl((0,front-.041,nabe),.09,.065,"Spielerfarbe",5).rotation_euler.x=math.pi/2
    for index in range(1, len(parts)):
        parts[index].baugruppe = "Rad" if index >= rad else "Dach" if index >= dach else "Wand"


def bakery():
    # Backstube mit gemauertem Ofen und Brotauslage unter dem Vordach.
    box((0, 0, .035), (1.50, .75, .07), "Beton")
    holzhaus(-.247,.1,.858,.49,.07,lagen=3,spalten=2,dachbretter=1,
             oeffnungen=[(3,0,.19,0,2)])
    for x in (-.449,-.045):
        box((x,-.357,.441),(.167,.032,.096),"Kalk").baugruppe = "Blende"
    for x in (-.617,.124):
        winkelprofil((x,-.303,.219),(x,-.303,.481),.041,"Holz")
        parts[-1].baugruppe = "Stütze"
    ziegelofen(.489,.018,.07,1.08,.914)
    vordach = box((-.247, -.239, .49), (.89, .246, .046), "Spielerfarbe")
    vordach.rotation_euler.x = .27
    vordach.baugruppe = "Vordach"
    box((-.247, -.246, .155), (.82, .227, .17), "Holz").baugruppe = "Theke"
    box((-.247, -.246, .25), (.86, .243, .035), "Papier").baugruppe = "Tischplatte"
    for i in range(3):
        loaf = cone((-.517+i*.27,-.248,.307),.11,.067,.095,"Signal",4,math.pi/4)
        loaf.scale = (1,1.24,1)
        loaf.baugruppe = "Brot"


BROT_KETTE = [("FELD", "Ackerbau", wheat_field), ("WINDMUEHLE", "Windmühle", windmill),
              ("BAECKER", "Bäckerei", bakery)]


def brewery():
    box((0, 0, .035), (1.50, .75, .07))
    holzhaus(-.269,.104,.818,.526,.07,.203,lagen=3,spalten=2,dachbretter=1,
             oeffnungen=[(0,0,.207,0,2),(3,0,.182,1,2)])
    for x, y, h in ((.338,.194,.664), (.606,.179,.592), (.434,-.143,.437)):
        cyl((x,y,.07+h/2),.129,h,"Kupfer",5)
        cyl((x,y,.05+h),.137,.041,"Signal",4)
        cone((x,y,.138+h),.137,.038,.136,"Kupfer",5)
        cyl((x,y,.251+h),.036,.092,"Metall",4)
    for x in (-.511, -.032):
        cyl((x,-.239,.19), .105,.24,"Holz",4).parameters["Cap Material"]="Holzschnitt"
        cyl((x,-.239,.209),.113,.052,"Dunkel",4)


def charcoal():
    box((0, 0, .035), (1.28, .96, .07))
    for x in (-.32, .32):
        cyl((x, .10, .31), .28, .48, "Dach", 7)
        cone((x, .10, .65), .29, .095, .20, "Metall", 7)
        cyl((x, .10, .85), .085, .21, "Dunkel")
        cyl((x, .10, .96), .11, .055, "Metall")
        for z in (.154,.478):
            cyl((x,.10,z),.296,.035,"Baustahl",7)
        for dx in (-.114,.114):
            box((x+dx,-.175,.244),(.044,.074,.235),"Tonrot")
        box((x,-.175,.381),(.293,.068,.052),"Tonrot")
        box((x, -.172, .25), (.25, .055, .27), "Dunkel")
        box((x, -.205, .29), (.16, .025, .04), "Lehm")
    for y, z in ((-.30, .125), (-.41, .125), (-.355, .22)):
        log=cyl((-.29,y,z),.055,.54,"Holz",6)
        log.rotation_euler.y=math.pi/2
        log.parameters["Cap Material"]="Holzschnitt"
    for i in range(4):
        cone((.10 + i*.12, -.34, .14), .108, .05, .14, "Dunkel", 5)


CHIMNEY = (.30, .065, .92)
# X, Y, Fuß, Radius, Höhe, Material. Die Flammen im hinteren Teil der
# Brennkammer steigen bis in den Zug, dort flackert die helle Spitze.
FLAMES = [
    (.235, -.207, .041, .063, .121, "Ofenfeuer"),
    (.366, -.195, .041, .064, .14, "Ofenfeuer"),
    (.30, -.217, .041, .067, .163, "Flammenkern"),
    (.254, -.086, .041, .09, .216, "Glutrot"),
    (.35, -.074, .041, .089, .18, "Ofenfeuer"),
    (.263, .097, .041, .106, .709, "Glutrot"),
    (.342, .101, .041, .108, .728, "Ofenfeuer"),
    (.303, .057, .50, .09, .338, "Flammenkern"),
]
FIRE_COLORS = {"Glutrot": (1, .028, .003), "Ofenfeuer": (1, .136, .008), "Flammenkern": (1, .59, .055)}


def brickworks():
    brickworks_body()
    for name, rgb in FIRE_COLORS.items():
        M[name] = bpy.data.materials.get(name) or material(name, rgb)
        shader = M[name].node_tree.nodes["Principled BSDF"]
        shader.inputs["Emission Color"].default_value = (*rgb, 1)
        shader.inputs["Emission Strength"].default_value = 1.1 if name == "Flammenkern" else .62
    M["Rauch"] = bpy.data.materials.get("Rauch") or material("Rauch", (.34, .33, .32))
    M["Rauch"].surface_render_method = "BLENDED"
    M["Rauch"].node_tree.nodes["Principled BSDF"].inputs["Alpha"].default_value = .23
    for i, (x, y, base, radius, height, name) in enumerate(FLAMES):
        cone((x, y, base + height/2), radius, 0, height, name, 3, math.pi/2 + i*.27)
    primitive("ICOSPHERE", (*CHIMNEY[:2], CHIMNEY[2] + .07), {"Radius": .06}, "Rauch")


def brickworks_body():
    x, y, top = CHIMNEY
    # Boden, Rückwand und seitliche Wangen lassen die Ofentür frei.
    box((x, -.035, .025), (.55, .70, .05), "Erz")
    box((x, .276, .216), (.55, .128, .332), "Dach")
    for side in (-1, 1):
        box((x + side*.204, -.014, .216), (.142, .452, .332), "Dach")
    box((x, -.177, .326), (.27, .126, .112), "Dach")

    # Ofendecke und vier verjüngte Ziegellagen mit durchgehendem,
    # 22 cm breitem Schacht. Die Einkerbungen bilden die Lagerfugen.
    profile = [(.11, .85), (.11, .38), (.2975, .38), (.2975, .49)]
    for i in range(4):
        r = .16 - .007*i
        z = .49 + .09*i
        if i:
            profile.append((r - .014, z))
        profile.extend([(r, z + (.007 if i else 0)), (r, z + (.083 if i < 3 else .09))])
    primitive("CHIMNEY", (x, y, 0), {"Profile": profile[::-1]}, "Dach", math.pi/4)
    for side in (-1, 1):
        box((x, y + side*.14, top - .035), (.34, .06, .07), "Tonrot")
        box((x + side*.14, y, top - .035), (.06, .212, .07), "Tonrot")

    # Die Bogensteine reichen bis in den Brennraum.
    for side in (-1, 1):
        box((x + side*.162, -.26, .105), (.076, .132, .11), "Dach")
    for i in range(-2, 3):
        angle = i * math.pi/5
        stone = cone((x + .162*math.sin(angle), -.279 if i == 0 else -.27, .16 + .162*math.cos(angle)),
                     .053, .089, .082, "Tonrot" if i else "Holzschnitt", 4, math.pi/4)
        stone.rotation_euler.rotate(Euler((0, angle, 0)))

    # Offener Trockenschuppen mit den hellen, versetzten Brettern des Rohstoffs.
    # Die Bretter überlappen sich wie bei einer Stülpschalung.
    slope = .48
    pitch = math.atan(.36)
    # Die Außenkante des letzten Bretts liegt bei y = ±0,385.
    width, thickness = .154, .034
    spacing = (.77 - width*math.cos(pitch) - thickness*math.sin(pitch)) / 5
    for side in (-1, 1):
        for post in (-.548, -.036):
            # Sechskant und helles Stirnholz wie bei ROHSTOFF_STAMM.
            log = cyl((post, side*.285, .207), .046, .414, "Holz", 6)
            log.rotation_euler.z = math.pi/6
            log.parameters["Cap Material"] = "Holzschnitt"
        for row in range(3):
            y = (row + .5)*spacing
            plank = box((-.29 + .006*(row % 2), side*y, .56 - slope*y),
                        (.615, width, thickness), "Sand" if row % 2 else "Holzschnitt")
            plank.rotation_euler.x = -side*pitch
    box((-.29, 0, .56), (.61, .068, .059), "Holz")

    # Gebündelte Ziegel auf einer Holzpalette wie bei ROHSTOFF_ZIEGEL.
    box((-.29, -.094, .026), (.41, .36, .052), "Holzschnitt")
    box((-.29, -.094, .095), (.359, .31, .086), "Dach")
    for col in (-1, 1):
        box((-.29 + col*.092, -.094, .189), (.175, .31, .086), "Dach")
    for strap in (-.39, -.19):
        box((strap, -.094, .145), (.019, .324, .19), "Dunkel")


def auszug(mesh, faces, name):
    """Feste Zuordnung der Originalpolygone einschließlich aller Materialgrenzen."""
    daten = bpy.data.meshes.new(name)
    indizes = sorted({i for f in faces for i in f.vertices})
    lokal = {v: i for i,v in enumerate(indizes)}
    daten.from_pydata([mesh.vertices[v].co for v in indizes], [],
                      [[lokal[v] for v in f.vertices] for f in faces])
    materialien = sorted({f.material_index for f in faces})
    for i in materialien:
        daten.materials.append(mesh.materials[i])
    for f, original in zip(daten.polygons, faces):
        f.material_index = materialien.index(original.material_index)
        f.use_smooth = original.use_smooth
    daten.update()
    return daten


def hofweg(t):
    """Von der seitlichen Weide in zwei Viertelkreisen zum Tor der Längsseite."""
    r, y = .12, -.235
    if t < .6:
        return WEIDE.x, WEIDE.y+(y+r-WEIDE.y)*t/.6, 0
    if t < 1.2:
        a = (t-.6)/.6*math.pi/2
        return WEIDE.x-r+r*math.cos(a), y+r-r*math.sin(a), -a
    if t < 2.5:
        return WEIDE.x-r+(STALL_X+2*r-WEIDE.x)*(t-1.2)/1.3, y, -math.pi/2
    if t < 3.1:
        a = (t-2.5)/.6*math.pi/2
        return STALL_X+r-r*math.sin(a), y+r-r*math.cos(a), -math.pi/2-a
    return STALL_X, y+r+(STALL_Y-y-r)*(t-3.1)/.9, -math.pi


def weidegang(nodes):
    rind = nodes["Rind"]
    for v in rind.data.vertices:
        v.co -= WEIDE
    beine = [nodes[f"Lauf{i}"] for i in range(4)]
    for bein in beine:
        gelenk = sum((v.co for v in bein.data.vertices), Vector())/len(bein.data.vertices)
        gelenk.z = .166
        for v in bein.data.vertices:
            v.co -= gelenk
        bein.parent = rind
        bein.location = gelenk-WEIDE

    def weich(t):
        t = min(1,max(0,t))
        return t*t*(3-2*t)

    for f in range(scene.frame_end+1):
        zeit = 12*f/scene.frame_end
        weg = min(4,max(0,min(zeit-.6,10.2-zeit)))
        x,y,winkel = hofweg(weg)
        wenden = weich((zeit-4.8)/1.2) - weich((zeit-10.4)/1.2)
        rind.location = (x,y,WEIDE.z)
        rind.rotation_euler.z = winkel-math.pi*wenden
        for pfad in ("location","rotation_euler"):
            rind.keyframe_insert(pfad,frame=f)
        amplitude = .34 if 0 < weg < 4 else .16*math.sin(math.pi*wenden)
        schritt = amplitude*math.sin((zeit-.6)*math.tau/.8)
        for i, bein in enumerate(beine):
            bein.rotation_euler.x = schritt*(1 if i in (0,3) else -1)
            bein.keyframe_insert("rotation_euler",frame=f)
        for name, seite in TORFLUEGEL.items():
            tor = nodes[name]
            tor.location.x = seite*.178*weich((weg-1.65)/.75)
            tor.keyframe_insert("location",frame=f)


def export_bewegt(obj, collection, path, muehle):
    """Trenne bewegliche Baugruppen am tatsächlichen Drehpunkt."""
    mesh = bpy.data.meshes.new_from_object(obj.evaluated_get(bpy.context.evaluated_depsgraph_get()))
    gruppen = {}
    for face, attr in zip(mesh.polygons,mesh.attributes["bauteil"].data):
        name = parts[attr.value].baugruppe
        if name == "Rad":
            name = "Mühlenrad"
        elif not name.startswith("Lauf") and name!="Rind" and name not in TORFLUEGEL:
            name = "Windmühle" if muehle else "Viehhof"
        gruppen.setdefault(name,[]).append(face)
    bpy.ops.object.select_all(action="DESELECT")
    nodes = {}
    start, end, frame = scene.frame_start, scene.frame_end, scene.frame_current
    scene.frame_start, scene.frame_end = 0, round((6 if muehle else 12)*scene.render.fps/scene.render.fps_base)
    try:
        for name, faces in gruppen.items():
            node = bpy.data.objects.new(name,auszug(mesh,faces,name))
            nodes[name] = node
            collection.objects.link(node)
            node.select_set(True)
        if muehle:
            rad = nodes["Mühlenrad"]
            for v in rad.data.vertices:
                v.co -= MUEHLEN_NABE
            rad.location = MUEHLEN_NABE
            for f in range(scene.frame_end+1):
                rad.rotation_euler.y = math.tau*f/scene.frame_end
                rad.keyframe_insert("rotation_euler",frame=f)
        else:
            weidegang(nodes)
        scene.frame_set(0)
        bpy.ops.export_scene.gltf(filepath=str(path), export_format="GLB", use_selection=True, use_active_scene=True,
            export_animation_mode="SCENE", export_anim_scene_split_object=False,
            export_frame_range=True, export_force_sampling=True)
    finally:
        for node in nodes.values():
            if node.animation_data:
                bpy.data.actions.remove(node.animation_data.action)
            bpy.data.meshes.remove(node.data, do_unlink=True)
        bpy.data.meshes.remove(mesh)
        scene.frame_start, scene.frame_end = start, end
        scene.frame_set(frame)
        obj.select_set(True)


def export_brickworks(collection, path):
    # Der Katalog behält einen einzigen editierbaren Baum. Für glTF die
    # beweglichen Teile an ihren eigenen lokalen Drehpunkten auswerten.
    objects = []
    meshes = []

    def bake(name, primitives):
        carrier = bpy.data.objects.new(name, bpy.data.meshes.new(name))
        collection.objects.link(carrier)
        group = geometry_nodes(carrier, name, primitives)
        deps = bpy.context.evaluated_depsgraph_get()
        mesh = bpy.data.meshes.new_from_object(carrier.evaluated_get(deps))
        bpy.data.meshes.remove(carrier.data, do_unlink=True)
        bpy.data.node_groups.remove(group)
        meshes.append(mesh)
        return mesh

    def instance(name, mesh):
        node = bpy.data.objects.new(name, mesh)
        collection.objects.link(node)
        node.select_set(True)
        objects.append(node)
        return node

    bpy.ops.object.select_all(action="DESELECT")
    start, end, frame = scene.frame_start, scene.frame_end, scene.frame_current
    # Ein kompletter Umlauf mit fünf zeitversetzten Rauchschwaden.
    frames, count = 60, 5
    scene.frame_start, scene.frame_end = 0, frames
    try:
        body = [p for p in parts if p.material not in FIRE_COLORS and p.material != "Rauch"]
        flames = [p for p in parts if p.material in FIRE_COLORS]
        smoke = next(p for p in parts if p.material == "Rauch")
        instance("Ziegelwerk", bake("Ofen", body))
        for i, flame in enumerate(flames):
            x, y, z = flame.position
            node = instance(f"Flamme_{i}", bake("Flamme", [replace(flame, position=(0, 0, 0))]))
            node.location = (x, y, z - flame.parameters["Depth"]/2)
            for f in range(frames + 1):
                a = math.tau * f / frames
                h = .95 + .19*math.sin(7*a + 2*i) + .13*math.cos(13*a - i) + .09*math.sin(3*a + i)
                if y > 0:
                    h = 1 + .50*(h - .95)
                node.scale = (1.3 - .32*h, 1, h)
                node.rotation_euler.y = (.065 if y > 0 else .19) * (math.sin(5*a + i) + .4*math.sin(11*a - i))
                node.keyframe_insert("scale", frame=f)
                node.keyframe_insert("rotation_euler", frame=f)

        # Ein gemeinsames Mesh. Am Schleifenübergang ist die Schwade
        # verschwunden, bevor sie wieder an der Kaminöffnung ansetzt.
        cloud = bake("Schwade", [replace(smoke, position=(0, 0, 0))])
        for v in cloud.vertices:
            v.co.z -= smoke.parameters["Radius"]
        for i in range(count):
            node = instance(f"Rauch_{i}", cloud)
            for f in range(frames + 1):
                t = (f + i*frames//count) % frames / frames
                radius = (.78 + 1.65*t)*max(.001, min(1, t*10, (1-t-1/frames)*4))
                node.scale = (radius*1.12, radius, radius*.86)
                node.location = (CHIMNEY[0] - .27*t*t + .04*t*math.sin(9*t + i),
                                 CHIMNEY[1] + .07*t*math.cos(7*t + i),
                                 CHIMNEY[2] + .59*t)
                node.keyframe_insert("location", frame=f)
                node.keyframe_insert("scale", frame=f)
        scene.frame_set(0)
        bpy.ops.export_scene.gltf(filepath=str(path), export_format="GLB", use_selection=True, use_active_scene=True,
                                  export_animation_mode="SCENE", export_anim_scene_split_object=False,
                                  export_frame_range=True, export_force_sampling=True)
    finally:
        for node in objects:
            if node.animation_data:
                bpy.data.actions.remove(node.animation_data.action)
            bpy.data.objects.remove(node, do_unlink=True)
        for mesh in meshes:
            bpy.data.meshes.remove(mesh)
        scene.frame_start, scene.frame_end = start, end
        scene.frame_set(frame)


def steelworks():
    # Die Gießhalle wird vor dem ersten Abstich aus Brettern und Ziegeln gebaut.
    box((0,0,.034),(1.32,.956,.068),"Fels")
    holzhaus(-.275,.111,.636,.447,.068,.15,lagen=3,spalten=2,dachbretter=1,dachreihen=2,
             oeffnungen=[(0,0,.277,0,2),(3,0,.146,1,2)])
    box((-.275,.126,.177),(.19,.035,.205),"Kranlack")
    for x in (-.48,-.148):
        cyl((x,.249,.849),.079,.716,"Tonrot",4)
        cyl((x,.249,1.215),.096,.092,"Metall",4).parameters["Cap Material"]="Dunkel"
    cyl((.347,.151,.353),.236,.574,"Baustahl",5)
    cone((.347,.151,.823),.252,.103,.38,"Dach",5)
    cyl((.347,.151,.616),.261,.059,"Dunkel",5)
    cyl((.347,.151,1.079),.115,.15,"Baustahl",5)
    leitung((.347,.151,1.14),(.347,.151,1.28),(.128,.151,1.28),(.128,.151,.404),
            staerke=.079,farbe="Metall")
    box((.347,-.119,.192),(.252,.135,.211),"Dunkel")
    box((.347,-.191,.191),(.16,.018,.14),"Kranlack")
    for x in (.229,.465):
        box((x,-.298,.122),(.034,.32,.11),"Metall")
    box((.347,-.296,.116),(.211,.312,.093),"Kranlack")
    for x in (-.574,-.451):
        box((x,-.32,.122),(.113,.236,.108),"Stahlblech")
    box((-.512,-.32,.221),(.115,.238,.091),"Metall")


def mine(kind):
    x = -.23
    front, portal, lip, end = -.585, -.361, -.225, .165
    level, bottom = .475, .024

    # Ein durchgehender Felskörper mit einem blinden Stollen. Alle Profile
    # laufen von links unten über den Boden und die rechte Wand zum Scheitel.
    def tunnel(y, z):
        return [(x+dx, y, z+dz) for dx, dz in (
            (-.181, 0), (.181, 0), (.186, .142), (.181, .340), (.145, .485),
            (0, .510), (-.145, .485), (-.181, .340), (-.186, .142),
        )]

    primitive("MOUNTAIN", (0, 0, 0), {"Rings": [
        tunnel(end, bottom), tunnel(lip, level),
        # Felswand um das Portal.
        [(-.704, -.298, 0), (.590, -.508, 0), (.530, -.430, .525),
         (.153, -.292, .764), (.067, -.255, 1.014), (-.208, -.236, 1.14),
         (-.445, -.259, 1.028), (-.627, -.338, .829), (-.697, -.394, .422)],
        # Der Hauptgipfel sitzt über dem Stollen, rechts folgt ein niedrigerer Grat.
        [(-.75, .234, 0), (.733, .155, 0), (.662, .122, .65),
         (.409, .158, 1.237), (.088, .215, 1.073), (-.177, .079, 1.556),
         (-.426, .162, 1.412), (-.670, .043, 1.027), (-.773, -.035, .675)],
        # Abgeschrägte Rückseite.
        [(px, .685 - .30*pz, pz) for px, pz in (
            (-.538, 0), (.472, 0), (.50, .366), (.353, .803), (.102, .674),
            (-.121, .983), (-.314, .775), (-.456, .584), (-.59, .259),
        )],
    ]}, "Fels")

    # Nur die Oberseite des Felsvorsprungs muss für das Gleis eben sein.
    # Seine Rückkante schließt bündig an den Stollenboden an.
    primitive("MOUNTAIN", (0, 0, 0), {"Rings": [
        [(px, py, level) for px, py in (
            (-.682, lip), (-.504, -.613), (.440, -.644), (.674, -.511), (.666, lip),
        )],
        [(-.774, -.365, 0), (-.352, -.774, 0),
         (.349, -.682, 0), (.787, -.447, 0), (.65, -.023, 0)],
    ]}, "Fels")

    # Ziegelpfeiler und fünf radial gesetzte Bogensteine mit schmalen Fugen.
    for side in (-1, 1):
        for row in range(2):
            box((x + side*.224, portal, level + .060 + row*.126), (.105, .112, .120), "Tonrot" if row else "Dach")
    for i in range(-2, 3):
        angle = i * math.pi/5
        stone = cone((x + .224*math.sin(angle), portal if i else portal-.014,
                      level + .252 + .224*math.cos(angle)), .074, .122, .105, "Dach" if i else "Kalk", 4, math.pi/4)
        stone.rotation_euler.rotate(Euler((0, angle, 0)))

    # Kurzes Schutzdach nur über dem gemauerten Bogen.
    for side in (-1, 1):
        plank = box((x + side*.165, portal+.01, level+.50), (.376, .198, .042), "Holzschnitt")
        plank.rotation_euler.y = side*math.atan(.48)
    box((x, portal-.02, level+.586), (.071, .255, .052), "Sand")

    # Der Knick liegt hinter der innersten Ziegelkante. In +Y geht es bergab.
    run = end - lip
    drop = level - bottom
    pitch = math.atan2(drop, run)
    length = math.hypot(run, drop)

    # Zwei Rahmen aus Rundholz. Die Füße greifen neben den Schwellen
    # in den geneigten Boden, die Querhölzer in die Felsdecke.
    for y in (-.154, .065):
        floor = level - (y - lip)*drop/run
        foot, top = floor - .039, floor + .438
        for side in (-1, 1):
            post = cyl((x + side*.149, y, (foot+top)/2), .035, top-foot, "Holz", 6)
            post.rotation_euler.z = math.pi/6
            post.parameters["Cap Material"] = "Holzschnitt"
        lintel = cyl((x, y, floor+.455), .044, .364, "Holz", 6)
        lintel.rotation_euler.y = math.pi/2
        lintel.rotation_euler.rotate_axis("Z", math.pi/6)
        lintel.parameters["Cap Material"] = "Holzschnitt"

    # Längsposition und Höhe über dem geneigten Stollenboden.
    def track(distance, height):
        return (lip + distance*math.cos(pitch) + height*math.sin(pitch),
                level - distance*math.sin(pitch) + height*math.cos(pitch))

    # Die Schwellen zeigen eine volle Brettoberseite. Der keilförmige
    # Unterbau verschwindet im Fels und spart je Brett vier Dreiecke.
    sleeper_height, rail_height, gauge = .028, .058, .182
    profile = [(-.024, sleeper_height), (.024, sleeper_height), (-.024, -.036)]
    for i in range(4):
        y = front + (i+.5)*(lip-front)/4
        profilbrett(x, .318, [(y+dy, level+h) for dy, h in profile], "Eichenholz")
    for distance in (.055, .167, .306, .451):
        profilbrett(x, .236, [track(distance+dy, h) for dy, h in profile], "Eichenholz")

    # Durchgehende Schienen mit einem gemeinsamen Knick für beide Strecken.
    def rail_edge(h):
        return [(front, level+h), (lip + h*math.tan(pitch/2), level+h), track(length, h)]

    section = rail_edge(rail_height) + rail_edge(sleeper_height)[::-1]
    for side in (-1, 1):
        profilbrett(x + side*gauge/2, .032, section, "Metall")

    # Die ganze Lore im Koordinatensystem des Gleises aufbauen. So bleiben
    # die vier Radaufstandspunkte auch bei geänderter Neigung auf dem Stahl.
    cart = len(parts)
    radius = .025
    for side in (-1, 1):
        for dy in (-.046, .046):
            wheel = cyl((side*gauge/2, dy, radius), radius, .030, "Dunkel", 5)
            wheel.rotation_euler.y = math.pi/2
            wheel.parameters["Cap Material"] = "Baustahl"
    primitive("PROFILE", (0, 0, 0), {"Rings": [
        [(-w, -d, z), (-w, d, z), (w, d, z), (w, -d, z)]
        for w, d, z in ((.093, .058, .038), (.106, .072, .097))
    ]}, "Holzschnitt")
    box((0, 0, .100), (.223, .155, .020), "Dunkel")
    load_z = .105

    # Die Ladung übernimmt Form und Farbe des jeweiligen Kartenvorkommens.
    if kind == "GOLDMINE":
        # Wie das Goldvorkommen in kapitel.py (Farbton #ffbd22).
        M["Gold"] = bpy.data.materials.get("Gold") or material("Gold", (1, (189/255)**2.2, (34/255)**2.2))
        shader = M["Gold"].node_tree.nodes["Principled BSDF"]
        shader.inputs["Metallic"].default_value = .46
        shader.inputs["Roughness"].default_value = .32
        for dx, dy, size in [(-.041, .006, .060), (.046, -.010, .053)]:
            nugget = primitive("ICOSPHERE", (dx, dy, load_z + size*.41), {"Radius": size}, "Gold")
            nugget.scale = (1, .95, .96)
    else:
        start = len(parts)
        deposit({"LEHMINE": "LEHM", "KOHLEMINE": "KOHLE", "EISENMINE": "EISENERZ"}[kind], pieces=2)
        center_y = 0 if kind == "LEHMINE" else .08
        for part in parts[start:]:
            dx, dy, dz = part.position
            if kind == "LEHMINE":
                part.parameters["Vertices"] = 4
            elif part.material == "Erzkante":
                part.parameters["Radius Top"] = 0
            part.scale = (.25, .17, .197)
            part.position = (dx*.25, (dy - center_y)*.17, load_z + dz*.197)

    distance = .42*length
    rotation = Euler((-pitch, 0, 0))
    for part in parts[cart:]:
        dx, dy, dz = part.position
        part.position = (x+dx, *track(distance+dy, rail_height+dz))
        part.rotation_euler.rotate(rotation)


MINEN = [
    ("LEHMINE", "Lehmine", lambda: mine("LEHMINE")),
    ("KOHLEMINE", "Kohlemine", lambda: mine("KOHLEMINE")),
    ("EISENMINE", "Eisenmine", lambda: mine("EISENMINE")),
    ("GOLDMINE", "Goldmine", lambda: mine("GOLDMINE")),
]


def carpenter():
    # Werkstatt mit offenem Holzlager, gestapelten Brettern und einem Sägebock.
    box((0, 0, .035), (1.50, .75, .07), "Beton")
    holzhaus(-.27,.112,.808,.48,.07,.205,lagen=3,spalten=2,dachbretter=1,
             oeffnungen=[(3,0,.19,0,2)])
    # Kreissäge und Anschlag vor dem offenen Gestell.
    cyl((-.254,-.198,.363),.148,.024,"Stahlblech",7).rotation_euler.x=math.pi/2
    for i in range(5):
        a=(i+1)*math.pi/6
        zahn=cone((-.254+.149*math.cos(a),-.198,.363+.149*math.sin(a)),.03,0,.052,"Metall",3)
        zahn.rotation_euler.y=math.pi/2-a+.55
    box((-.28,-.238,.301),(.728,.231,.049),"Holzschnitt")
    # Das Holzlager bekommt ein eigenes Pultdach mit derselben Schalung.
    for x in (.277,.661):
        for y in (-.173,.285):
            h = .537 - (.342-y)*.226 - .07
            cyl((x,y,.07+h/2),.032,h,"Holz",5)
    ziegelhang(.468,.342,.537,.503,.596,.226,-1,spalten=2,reihen=2)
    for i in range(3):
        box((.469,.005,.12+i*.096),(.312,.619,.082),"Sand" if i%2 else "Holzschnitt")

    for x in [-.513, -.047]:
        for sign in [-1, 1]:
            winkelprofil((x,-.238-sign*.082,.07),(x,-.238+sign*.082,.284),.045,"Holz")
    log = cyl((-.28, -.302, .377), .054, .72, "Holz", 5)
    log.rotation_euler.y = math.pi / 2
    log.parameters["Cap Material"] = "Sand"


def forester():
    # Dieselben Wand- und Dachmaße wie bei den übrigen Betrieben.
    box((-.25,-.054,.009),(.856,.425,.018),"Eichenholz").baugruppe = "Schwelle"
    holzhaus(-.25, -.054, .858, .474, 0, .207, lagen=3, spalten=2, rundtuer=True,
             oeffnungen=[(0,0,.194,0,2),(0,-.246,.155,1,2),(0,.246,.155,1,2),
                         (1,0,.17,1,2),(3,0,.17,1,2)])
    tree(.4995, .134858, 1.01)
    for x in (.385, .545):
        log = cyl((x,-.185,.071), .071, .38, "Holz", 5)
        log.rotation_euler.x = math.pi/2
        log.parameters["Cap Material"] = "Holzschnitt"


def winkelprofil(a, b, breite, farbe):
    # Dreikantprofil statt Vollbalken für die dünnen Diagonalen.
    v = Vector(b)-Vector(a)
    stab = cyl((Vector(a)+Vector(b))*.5, breite*.79, v.length, farbe, 3)
    stab.rotation_euler = v.to_track_quat("Z", "Y").to_euler()


def fachwerk_mast(x, y, z, r, h):
    # Schräge Eckgurte mit drei sich verjüngenden Gefachen. Auf den
    # Breitseiten kreuzen sich die Streben, seitlich laufen sie im Zickzack.
    def punkt(i, j, t):
        a = r*(1-.76*t)
        return x+i*a, y+j*a, z+h*t

    for i in (-1, 1):
        for j in (-1, 1):
            beam(punkt(i,j,0), punkt(i,j,1), .042, "Kranlack")
    for n, (a, b) in enumerate(((0,.39),(.39,.73),(.73,1))):
        for s in (-1, 1):
            for i in (-1,1):
                winkelprofil(punkt(i,s,a), punkt(-i,s,b), .023, "Kranlack")
            i = (-1)**n
            winkelprofil(punkt(s,i,a), punkt(s,-i,b), .023, "Kranlack")
        w = 2*r*(1-.76*b)+.10
        box((x,y,z+b*h),(w,w,.036),"Baustahl")
    cyl((x,y,z+h*.5),.033,h,"Dunkel",4)
    box((x,y,z+h+.044),(.105,.092,.064),"Warnrot")


def derrick():
    # Landanlage mit Bohrgestänge, Spülpumpe, Lagertank und Rohrbrücke.
    box((0,0,.032),(1.15,.85,.064),"Fels")
    box((-.18,.04,.119),(.71,.70,.11),"Baustahl")
    fachwerk_mast(-.18,.04,.174,.275,1.14)
    cyl((.35,.17,.285),.185,.442,"Stahlblech",8)
    for z in (.12,.443):
        cyl((.35,.17,z),.193,.044,"Warnrot",8)
    cone((.35,.17,.532),.19,.065,.065,"Kalk",8)
    box((.35,-.203,.163),(.33,.24,.198),"Baustahl")
    cyl((.35,-.204,.304),.094,.25,"Warnrot",6).rotation_euler.y=math.pi/2
    for x in (.12,.55):
        beam((x,-.204,.302),(x,-.204,.099),.044,"Kranlack")
    beam((.12,-.204,.302),(.55,-.204,.302),.044,"Kranlack")
    leitung((.35,.17,.55),(.35,.17,.669),(.35,-.204,.669),(.35,-.204,.343),farbe="Baustahl")
    for x in (-.475,.081):
        box((x,-.366,.155),(.042,.095,.173),"Kranlack")
    for i in range(3):
        cyl((-.195,-.363,.10+i*.067),.034,.66,"Stahlblech",5).rotation_euler.y=math.pi/2


def offshore():
    # Vier Beine und Diagonalverbände lassen den Wasserspiegel sichtbar.
    for i in (-1, 1):
        for j in (-1, 1):
            box((.48*i,.34*j,.235),(.095,.095,.47),"Baustahl")
            box((.48*i,.34*j,.072),(.13,.13,.144),"Kranlack")
            winkelprofil((.48*i,.34*j,.12),(-.48*i,.34*j,.44),.034,"Baustahl")
        winkelprofil((.48*i,-.34*i,.095),(.48*i,.34*i,.45),.035,"Baustahl")
    box((0,0,.475),(1.22,.93,.10),"Baustahl")
    box((0,0,.529),(1.23,.94,.037),"Kranlack")
    fachwerk_mast(.245,.075,.547,.213,.84)
    box((-.30,.115,.68),(.48,.43,.27),"Kalk")
    box((-.30,.115,.729),(.491,.445,.069),"Kabine")
    # Helideck mit umlaufender Markierung und eingelassenem Landezeichen.
    cyl((-.30,.115,.815),.315,.039,"Papier",8)
    cyl((-.30,.115,.839),.282,.018,"Seeglas",8)
    for dx in (-.08,.08):
        box((-.30+dx,.115,.854),(.044,.27,.014),"Papier")
    box((-.30,.115,.854),(.12,.044,.014),"Papier")
    box((-.38,-.29,.625),(.18,.16,.156),"Baustahl")
    beam((-.38,-.29,.69),(.18,-.29,1.07),.065,"Warnrot")
    beam((-.38,-.29,.69),(-.38,-.29,.90),.036,"Warnrot")
    winkelprofil((-.38,-.29,.90),(.18,-.29,1.07),.016,"Dunkel")
    winkelprofil((.18,-.29,1.07),(.18,-.29,.788),.017,"Dunkel")
    box((.18,-.29,.77),(.065,.054,.074),"Warnrot")


def leitung(*punkte, staerke=.048, farbe="Kranlack"):
    for a,b in zip(punkte,punkte[1:]):
        v = (Vector(b)-Vector(a)).normalized()*(staerke*.48)
        beam(Vector(a)-v,Vector(b)+v,staerke,farbe)


def refinery(synthetic=False):
    box((0,0,.04),(1.30,.92,.08),"Baustahl")
    box((0,0,.087),(1.26,.88,.025),"Stahlblech")
    if synthetic:
        # Gedeckeltes Reaktorpaar mit isolierten Leitungen und Kohlebunker.
        for x in (.025,.414):
            cyl((x,.16,.567),.164,.94,"Seeglas",8)
            cone((x,.16,1.091),.165,.079,.114,"Stahlblech",8)
            for z in (.255,.866):
                cyl((x,.16,z),.179,.066,"Kupfer",8)
            leitung((x,.16,.55),(x,-.18,.55),(x,-.18,.145),farbe="Kupfer")
        leitung((.025,.16,1.12),(.025,.16,1.254),(.414,.16,1.254),(.414,.16,1.12),staerke=.074)
        box((-.39,-.07,.23),(.403,.52,.264),"Baustahl")
        box((-.39,-.07,.368),(.445,.55,.06),"Kupfer")
        for i,(x,y) in enumerate(((-.48,-.226),(-.32,-.24),(-.40,-.12),(-.49,.018),(-.277,-.043),(-.31,.086))):
            cone((x,y,.423),.122,.046,.16+.049*(i%3),"Dunkel",5,i*.62)
        for t in (.44,.75):
            box((-.40,.022+.30*t,.372+.562*t),(.175,.04,.034),"Stahlblech").rotation_euler.x=-.493
        for x in (-.495,-.306):
            winkelprofil((x,.045,.36),(x,.345,.922),.036,"Kranlack")
        band=box((-.40,.195,.64),(.165,.049,.65),"Dunkel")
        band.rotation_euler.x=-.493
        leitung((-.40,.34,.90),(.025,.34,.90),(.025,.16,.90),staerke=.079,farbe="Baustahl")
    else:
        # Lagertank, zwei unterschiedlich hohe Kolonnen und Arbeitsbühnen.
        cyl((-.36,.102,.342),.24,.49,"Kalk",6)
        cyl((-.36,.102,.416),.244,.079,"Warnrot",6)
        cone((-.36,.102,.625),.246,.065,.08,"Stahlblech",6)
        for x,y,r,h in ((.058,.203,.126,1.20),(.425,.073,.12,.87)):
            cyl((x,y,.10+h/2),r,h,"Stahlblech",6)
            cone((x,y,.139+h),r,.048,.083,"Kalk",6)
            for t in (.34,.90):
                cyl((x,y,.10+h*t),r+.034,.046,"Baustahl",5)
            cyl((x,y,.1+h*.80),r+.004,.12,"Warnrot",6)
            leitung((x,y,.13+h),(x,y,.24+h),(x-.177,y,.24+h),(x-.177,y,.10+h*.61),(x,y,.10+h*.61))
        leitung((-.36,.10,.65),(-.36,.10,.78),(-.04,.10,.78),(-.04,.10,.43),(.425,.10,.43),farbe="Warnrot")
        wandfeld(.27,-.313,0,.54,.097,.27,"Kalk",.58,radius=.022)
        box((.27,-.148,.232),(.54,.03,.27),"Kalk")
        for x in (.015,.525):
            box((x,-.223,.232),(.03,.12,.27),"Kalk")
        box((.27,-.223,.377),(.596,.216,.047),"Baustahl")
    for y in (-.39,-.32):
        leitung((-.533,y,.10),(-.533,y,.20),(.525,y,.20),(.525,y,.10),
                farbe="Kranlack" if y==-.39 else "Baustahl")


def tank_hull():
    for y in [-.25, .25]:
        box((0, y, .15), (.97, .17, .30), "Dunkel")
    box((0, 0, .26), (.86, .43, .24), "Militaer")
    box((-.31, 0, .40), (.21, .28, .05), "Metall")


TURRET_BASE = (-.06, 0, .355)


def tank_turret(origin=TURRET_BASE):
    x, y, z = origin
    cyl((x, y, z + .105), .22, .21, "Militaer", 6)
    beam((x + .08, y, z + .125), (x + .76, y, z + .125), .085, "Militaer")


def tank():
    tank_hull()
    tank_turret()


def tank_export_nodes(collection):
    # Der Katalog behält ein gemeinsames Modell. Im GLB dreht sich der Turm
    # samt Rohr um seine eigene lokale Hochachse, unabhängig von den Ketten.
    for name, build, base in [
        ("Fahrgestell", tank_hull, (0, 0, 0)),
        ("Panzerturm", lambda: tank_turret((0, 0, 0)), TURRET_BASE),
    ]:
        parts.clear()
        build()
        node = bpy.data.objects.new(name, bpy.data.meshes.new(name))
        collection.objects.link(node)
        node.location = base
        geometry_nodes(node, name)
        node.select_set(True)
        yield node


def extractor():
    box((0, 0, .09), (.65, .5, .18), "Metall")
    box((-.18, 0, .32), (.19, .33, .36), "Signal")
    beam((-.17, 0, .47), (.27, 0, .68), .095, "Signal")
    beam((.27, 0, .68), (.46, 0, .30), .075, "Signal")
    box((.47, 0, .23), (.22, .29, .16), "Metall")
    for y in [-.19, .19]:
        beam((-.27, y, .18), (-.10, y, .45), .045, "Signal")


def marker():
    cyl((0, 0, .045), .36, .09, "Signal", 12)
    beam((0, 0, .08), (0, 0, .69), .04)
    box((.18, 0, .56), (.36, .045, .22), "Spielerfarbe")


def terrain(kind):
    color = {"EBENE": "Ebene", "WALD": "Wald", "GEBIRGE": "Fels",
             "EIS": "Eis", "WUESTE": "Sand", "SUMPF": "Sumpf", "WASSER": "Wasser"}[kind]
    cone((0, 0, .04), .86, .86, .08, color, 3)
    if kind == "WALD":
        tree(-.20, -.16, .75)
        tree(.22, -.14, .60)
        tree(0, .28, .80)
    elif kind == "GEBIRGE":
        cone((-.13, .08, .33), .28, 0, .50, "Fels", 5)
        cone((.23, -.13, .24), .23, 0, .32, "Beton", 4)
    elif kind == "EIS":
        cone((-.09, .04, .20), .18, .07, .24, "Gletschereis", 5)
        cone((-.09, .04, .335), .07, .02, .03, "Firn", 5)
        cone((.16, -.09, .15), .12, .05, .14, "Firn", 4)
    elif kind == "WUESTE":
        cone((-.11, .12, .16), .30, 0, .16, "Sand", 4)
    elif kind == "SUMPF":
        cyl((0, -.10, .085), .22, .012, "Wasser", 8)
        for x in [-.24, -.16, .29]:
            beam((x, .10, .08), (x, .10, .30), .024, "Wald")


def pond():
    cyl((0, 0, .04), .87, .08, "Ebene", 6)
    cyl((0, 0, .085), .57, .012, "Wasser", 12)


def deposit(kind, pieces=3):
    # Auch senkrecht von oben sollen sich Erzspitzen und Lehmschichten unterscheiden.
    if kind == "EISENERZ":
        for x, y, radius, height in [(-.16, .08, .235, .42), (.16, .08, .21, .29), (.015, -.16, .195, .23)][:pieces]:
            cone((x, y, height*.35), radius, radius*.77, height*.70, "Eisenerz", 4)
            cone((x, y, height*.85), radius*.77, radius*.10, height*.30, "Erzkante", 4)
        return
    if kind == "LEHM":
        cone((0, 0, .055), .39, .355, .11, "Lehm", 9)
        cone((-.025, .02, .135), .32, .30, .05, "Lehmschicht", 9)
        cone((-.045, .045, .195), .285, .245, .07, "Lehm", 9)
        return
    color = "Dunkel"
    if kind == "ROHOEL":
        cyl((0, 0, .018), .34, .036, color, 8)
        cone((.05, .05, .13), .09, .04, .20, color, 6)
    else:
        for x, y, radius, height in [(-.18, .06, .22, .24), (.15, .10, .20, .32), (0, -.18, .18, .19)][:pieces]:
            cone((x, y, height/2), radius, radius*.35, height, color, 5)


if NUR_FASSADEN:
    for name in ("GN_Modul_Gebaeude_rundum","GN_Empfangswaende"):
        if name in bpy.data.node_groups:
            bpy.data.node_groups.remove(bpy.data.node_groups[name])
BUILDING_GROUP = bpy.data.node_groups.get("GN_Modul_Gebaeude_rundum") or building_group()

assets = []
library = bpy.data.collections.get("SPIELBRETT_MODELLE")
if library is None:
    library = bpy.data.collections.new("SPIELBRETT_MODELLE")
    scene.collection.children.link(library)


def add(identifier, label, category, build, parent=None, position=None):
    parts.clear()
    build()
    bpy.ops.object.select_all(action="DESELECT")
    # Leeres Träger-Mesh: sämtliche sichtbare Geometrie entsteht erst im Node-Baum.
    obj = bpy.data.objects.new(identifier, bpy.data.meshes.new(identifier+"_Leer"))
    collection = bpy.data.collections.new(identifier)
    (parent or library).children.link(collection)
    collection.objects.link(obj)
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bewegt = identifier in {"WINDMUEHLE","VIEHHOF"}
    group = geometry_nodes(obj, identifier, bauteilnummern=bewegt)
    obj["spiel_typ"] = identifier
    obj["bezeichnung"] = label
    obj["kategorie"] = category
    bpy.context.view_layer.update()
    evaluated = obj.evaluated_get(bpy.context.evaluated_depsgraph_get())
    mesh = evaluated.to_mesh()
    mesh.calc_loop_triangles()
    triangles, vertices = len(mesh.loop_triangles), len(mesh.vertices)
    assert 0 < triangles <= 600, (identifier, triangles)
    assert abs(min(v.co.z for v in mesh.vertices)) < 1e-5, identifier
    # Alle Grundkörper sind geschlossene Volumen, ohne offene Dachunterseiten.
    uses = {}
    for poly in mesh.polygons:
        for a, b in poly.edge_keys:
            edge = tuple(sorted((a, b)))
            uses[edge] = uses.get(edge, 0)+1
    assert all(n == 2 for n in uses.values()), (identifier, "offene Geometrie")
    evaluated.to_mesh_clear()
    temporary = []
    if identifier == "PANZER":
        obj.select_set(False)
        temporary = list(tank_export_nodes(collection))
        bpy.context.view_layer.update()
    path = OUT / "glb" / (identifier.lower()+".glb")
    if identifier == "ZIEGELBRENNER":
        export_brickworks(collection, path)
    elif bewegt:
        export_bewegt(obj, collection, path, identifier=="WINDMUEHLE")
    else:
        bpy.ops.export_scene.gltf(filepath=str(path),
                                  export_format="GLB", use_selection=True, use_active_scene=True, export_yup=True,
                                  export_cameras=False, export_lights=False, export_apply=True)
    for node in temporary:
        data, nodes = node.data, node.modifiers[0].node_group
        bpy.data.objects.remove(node, do_unlink=True)
        bpy.data.meshes.remove(data)
        bpy.data.node_groups.remove(nodes)
    assets.append({"id": identifier, "name": label, "category": category,
                   "file": "glb/"+identifier.lower()+".glb",
                   "node_group": group.name, "nodes": len(group.nodes),
                   "vertices": vertices, "triangles": triangles,
                   "dimensions_blender": list(obj.dimensions)})
    # Nur in der Blender-Katalogansicht verteilt; die GLBs bleiben am Ursprung.
    index = len(assets)-1
    obj.location = position if position is not None else ((index % 6 - 2.5)*2.5, -(index//6)*3.6, 0)
    return assets[-1]


BETRIEBE = [
        ("GESCHAEFTSBANK", "Geschäftsbank", bank),
        ("VIEHHOF", "Viehhof", farm),
        ("ANGLER", "Fischer", fisher),
        ("METZGER", "Metzgerei", butcher),
        *BROT_KETTE,
        ("BRAUEREI", "Brauerei", brewery),
        ("SYNTHETIK_KOHLEWERK", "Synthetik-Kohlewerk", charcoal),
        ("ZIEGELBRENNER", "Ziegelwerk", brickworks),
        *MINEN,
        ("FOERSTER", "Förster", forester),
        ("SCHREINER", "Schreiner", carpenter),
        ("BOHRTURM", "Bohrturm", derrick),
        ("RAFFINERIE", "Raffinerie", refinery),
        ("SYNTHETIK_RAFFINERIE", "Synthetik-Raffinerie", lambda: refinery(True)),
        ("STAHLFABRIK", "Stahlwerk", steelworks),
    ]


def build_catalog():
    for identifier, label, build in [
        ("HAUPTBAHNHOF", "Hauptbahnhof", lambda: station(2)),
        ("BAHNHOF", "Bahnhof", lambda: station(0)),
        ("GROSSBAHNHOF", "Großbahnhof", lambda: station(1)),
        ("HAFEN", "Hafen", lambda: harbor(False)),
        ("GROSSHAFEN", "Großhafen", lambda: harbor(True)),
        ("EISENBAHNLINIE", "Eisenbahnlinie", rail),
        ("FRACHTSCHIFF", "Frachtschiff", ship),
        *BETRIEBE,
    ]:
        add(identifier, label, "BauteilTyp", build)
    add("PANZER", "Panzer", "KriegsEinheitTyp", tank)
    add("KRIEGSSCHIFF", "Kriegsschiff", "KriegsEinheitTyp", lambda: ship(True))
    add("ABBAUEINHEIT", "Abbaueinheit", "SpielObjektForm", extractor)
    add("MARKIERUNG", "Markierung", "SpielObjektForm", marker)
    add("TEICH", "Teich · Sonderfeld", "SpezialfeldTyp", pond)
    for kind, label in [("EBENE", "Ebene"), ("WALD", "Wald"), ("GEBIRGE", "Gebirge"),
                        ("WUESTE", "Wüste"), ("SUMPF", "Sumpf"), ("EIS", "Eis"), ("WASSER", "Wasser")]:
        add("GELAENDE_"+kind, label, "GelaendeTyp" if kind != "WASSER" else "Wasser", lambda k=kind: terrain(k))
    for kind, label in [("ROHOEL", "Rohöl"), ("EISENERZ", "Eisenerz"), ("KOHLE", "Kohle"), ("LEHM", "Lehm")]:
        add("VORKOMMEN_"+kind, label+" · Vorkommen", "VorkommensArt", lambda k=kind: deposit(k))
    for identifier, label, build in BANK_VARIANTEN:
        add(identifier, label, "BankDarstellung", build)

    # Abgleich mit den tatsächlichen Domänen-Enums statt einer zweiten Typenliste.
    for filename, enum, category, prefix in [
        ("Bauteile.kt", "BauteilTyp", "BauteilTyp", ""),
        ("KartenBelegung.kt", "KriegsEinheitTyp", "KriegsEinheitTyp", ""),
        ("Spielkarte.kt", "GelaendeTyp", "GelaendeTyp", "GELAENDE_"),
        ("Spielkarte.kt", "VorkommensArt", "VorkommensArt", "VORKOMMEN_"),
        ("Spielkarte.kt", "SpezialfeldTyp", "SpezialfeldTyp", ""),
    ]:
        path = ROOT / "core/domain/src/main/kotlin/de/teutonstudio/zentralbank/fachlogik/modell" / filename
        source = path.read_text()
        body = re.search(r"enum class " + enum + r"\b[^{}]*\{([^}]+)", source).group(1)
        expected = {prefix + name for name in re.findall(r"^    ([A-Z][A-Z_]+)\s*[,\(]", body, re.M)}
        if enum == "BauteilTyp":
            expected = {"FELD" if name == "ACKERBAU" else name for name in expected}
        # Separate Exporte in lager_modell.py, offshore_modelle.py und kapitel.py.
        expected -= {"LAGER", "VORKOMMEN_WASSEROEL", "VORKOMMEN_GOLD"}
        actual = {a["id"] for a in assets if a["category"] == category}
        assert expected and expected == actual, (enum, expected, actual)

    manifest = {"format": 3, "revision": "Rundum-Ansicht und gekoppelte Dachgrundrisse", "procedural": "Geometry Nodes", "blender_up": "Z", "gltf_up": "Y", "forward_blender": "+X",
                "origin": "Bodenmitte", "units": "meter", "aliases": {"SCHIENE": "EISENBAHNLINIE"},
                "assets": assets}
    (OUT / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2)+"\n")

    # Präsentationshilfen sind separat und gelangen nicht in die Einzel-Exporte.
    presentation = bpy.data.collections.new("PRAESENTATION_nicht_exportieren")
    scene.collection.children.link(presentation)


    def present(obj):
        for old in list(obj.users_collection):
            old.objects.unlink(obj)
        presentation.objects.link(obj)
        return obj


    ink = material("Beschriftung", (.025, .04, .05))
    background = material("Hintergrund", (.76, .80, .77))
    for i, asset in enumerate(assets):
        x, y = ((i % 6 - 2.5)*2.5, -(i//6)*3.6)
        bpy.ops.object.text_add(location=(x, y-1.20, .015))
        label = present(bpy.context.object)
        label.name = "Label_"+asset["id"]
        label.data.body = asset["name"]
        label.data.align_x = "CENTER"
        label.data.size = .18 if len(asset["name"]) < 19 else .145
        label.data.materials.append(ink)
        bpy.ops.object.text_add(location=(x, y-1.43, .015))
        stat = present(bpy.context.object)
        stat.name = "Stats_"+asset["id"]
        stat.data.body = str(asset["triangles"])+" Dreiecke"
        stat.data.size = .105
        stat.data.align_x = "CENTER"
        stat.data.materials.append(ink)

    bpy.ops.object.text_add(location=(0, 1.9, .015))
    title = present(bpy.context.object)
    title.data.body = "FIATSTANDARD / SPIELBRETT"
    title.data.size = .43
    title.data.align_x = "CENTER"
    title.data.materials.append(ink)
    bpy.ops.object.text_add(location=(0, 1.42, .015))
    subtitle = present(bpy.context.object)
    subtitle.data.body = f"{len(assets)} Geometry-Nodes-Modelle  /  prozedural  /  keine Texturen"
    subtitle.data.size = .18
    subtitle.data.align_x = "CENTER"
    subtitle.data.materials.append(ink)

    bpy.ops.mesh.primitive_plane_add(size=200, location=(0, -8.7, -.025))
    plane = present(bpy.context.object)
    plane.name = "Katalog_Hintergrund"
    plane.data.materials.append(background)
    bpy.ops.object.camera_add(location=(0, -34, 25))
    camera = present(bpy.context.object)
    target = Vector((0, -8.7, 0))
    camera.rotation_euler = (target-camera.location).to_track_quat("-Z", "Y").to_euler()
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = 20.5
    scene.camera = camera
    for location, energy, size in [((-6, -3, 14), 900, 9), ((8, -1, 10), 600, 8)]:
        bpy.ops.object.light_add(type="AREA", location=location)
        light = present(bpy.context.object)
        light.data.energy = energy
        light.data.shape = "DISK"
        light.data.size = size
    scene.world = bpy.data.worlds.new("Studio")
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs["Color"].default_value = (.76, .80, .82, 1)
    scene.world.node_tree.nodes["Background"].inputs["Strength"].default_value = .35
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 24
    scene.cycles.use_denoising = True
    scene.render.resolution_x = 2400
    scene.render.resolution_y = 2200
    scene.render.resolution_percentage = 100
    scene.view_settings.view_transform = "Standard"
    scene.render.image_settings.file_format = "PNG"
    scene.render.filepath = str(OUT / "vorschau.png")
    for asset in assets:
        bpy.data.objects[asset["id"]].rotation_euler.z = math.radians(35)
    # Startansicht in Blender zeigt die Modelle mit ihren Materialfarben.
    bpy.ops.object.select_all(action="DESELECT")
    selected = bpy.data.objects["HAUPTBAHNHOF"]
    selected.select_set(True)
    bpy.context.view_layer.objects.active = selected
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                area.spaces.active.shading.type = "MATERIAL"
                area.spaces.active.region_3d.view_perspective = "CAMERA"
    bpy.ops.wm.save_as_mainfile(filepath=str(OUT / "spielbrett_geometry_nodes.blend"))
    if "--skip-render" not in sys.argv:
        bpy.ops.render.render(write_still=True)
        (OUT / "ansichten").mkdir(exist_ok=True)
        for label, angle in [("vorne_links", 35), ("hinten_links", 125),
                             ("hinten_rechts", 215), ("vorne_rechts", 305)]:
            if angle == 35:
                (OUT / "ansichten" / (label+".png")).write_bytes((OUT / "vorschau.png").read_bytes())
                continue
            for asset in assets:
                bpy.data.objects[asset["id"]].rotation_euler.z = math.radians(angle)
            scene.render.filepath = str(OUT / "ansichten" / (label+".png"))
            bpy.ops.render.render(write_still=True)
    print("FERTIG:", len(assets), "Modelle, maximal", max(a["triangles"] for a in assets), "Dreiecke.")


def aktualisiere_modelle(modelle):
    manifest_path = OUT / "manifest.json"
    manifest = json.loads(manifest_path.read_text())
    alte_asset_daten = {asset["id"]: asset for asset in manifest["assets"]}
    presentation = bpy.data.collections["PRAESENTATION_nicht_exportieren"]
    for identifier, label, build in modelle:
        alt = bpy.data.objects.get(identifier)
        # Auch nachträglich ergänzte Modelle wie Brauerei und Kohlewerk
        # brauchen eigene Plätze. Bereits freie Originalplätze beibehalten.
        belegt = {(round(o.location.x, 2), round(o.location.y, 2))
                  for o in library.all_objects if o != alt and o.type == "MESH"}
        if alt and (round(alt.location.x, 2), round(alt.location.y, 2)) not in belegt:
            position = alt.location.copy()
        else:
            index = 0
            while ((index % 6 - 2.5)*2.5, round(-(index//6)*3.6, 2)) in belegt:
                index += 1
            position = ((index % 6 - 2.5)*2.5, -(index//6)*3.6, 0)
        if alt:
            collection = alt.users_collection[0]
            group = alt.modifiers[0].node_group
            mesh = alt.data
            bpy.data.objects.remove(alt, do_unlink=True)
            bpy.data.collections.remove(collection)
            bpy.data.node_groups.remove(group)
            bpy.data.meshes.remove(mesh)
        category = "BankDarstellung" if identifier in {name for name, _, _ in BANK_VARIANTEN} else "BauteilTyp"
        asset = add(identifier, label, category, build, position=position)
        alte_asset_daten[identifier] = asset
        bpy.data.objects[identifier].rotation_euler.z = math.radians(35)
        for prefix, text, y, size in [
            ("Label_", label, -1.20, .145),
            ("Stats_", f"{asset['triangles']} Dreiecke", -1.43, .105),
        ]:
            name = prefix + identifier
            obj = bpy.data.objects.get(name)
            label_position = Vector((position[0], position[1] + y, .015))
            if obj is None and prefix == "Stats_":
                obj = next((o for o in presentation.objects if o.type == "FONT"
                            and (o.location - label_position).length < .001), None)
            if obj is None:
                obj = bpy.data.objects.new(name, bpy.data.curves.new(name, "FONT"))
                presentation.objects.link(obj)
                obj.data.materials.append(bpy.data.materials["Beschriftung"])
            obj.name = name
            obj.location = label_position
            obj.data.body, obj.data.align_x, obj.data.size = text, "CENTER", size
    manifest["assets"] = list(alte_asset_daten.values())
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n")
    bpy.ops.wm.save_as_mainfile(filepath=str(OUT / "spielbrett_geometry_nodes.blend"))


if NUR_FASSADEN:
    aktualisiere_modelle([("STAHLFABRIK","Stahlwerk",steelworks),("RAFFINERIE","Raffinerie",refinery),
                          ("BAHNHOF", "Bahnhof", lambda: station(0)),
                          ("GROSSBAHNHOF", "Großbahnhof", lambda: station(1)),
                          ("HAUPTBAHNHOF", "Hauptbahnhof", lambda: station(2)),
                          ("HAFEN", "Hafen", harbor), ("GROSSHAFEN","Großhafen",lambda: harbor(True))])
elif NUR_HOLZBAUTEN:
    holzbauten = {"FOERSTER", "VIEHHOF", "ANGLER", "WINDMUEHLE", "METZGER", "BAECKER", "BRAUEREI", "SCHREINER"}
    aktualisiere_modelle([modell for modell in BETRIEBE if modell[0] in holzbauten])
elif NUR_BETRIEBE:
    aktualisiere_modelle([*BETRIEBE, *BANK_VARIANTEN[:-1]])
elif NUR_BANKEN:
    aktualisiere_modelle([("GESCHAEFTSBANK", "Geschäftsbank", bank), *BANK_VARIANTEN])
elif NUR_ZIEGELWERK:
    aktualisiere_modelle([("ZIEGELBRENNER", "Ziegelwerk", brickworks)])
elif not LIBRARY_ONLY and "--nur-eis" in sys.argv:
    path = OUT / "manifest.json"
    manifest = json.loads(path.read_text())
    katalog = {a["id"]: a for a in manifest["assets"]}
    katalog["GELAENDE_EIS"] = add("GELAENDE_EIS", "Eis", "GelaendeTyp", lambda: terrain("EIS"))
    manifest["assets"] = list(katalog.values())
    path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n")
elif not LIBRARY_ONLY and "--nur-panzer" in sys.argv:
    add("PANZER", "Panzer", "KriegsEinheitTyp", tank)
elif NUR_MINEN:
    aktualisiere_modelle(MINEN)
elif NUR_FOERSTER:
    aktualisiere_modelle([("FOERSTER", "Förster", forester)])
elif not LIBRARY_ONLY and "--nur-vorkommen" in sys.argv:
    # Einzelne Exporte aktualisieren, ohne die bearbeitbare Katalogszene zu überschreiben.
    manifest_path = OUT / "manifest.json"
    manifest = json.loads(manifest_path.read_text())
    for i, eintrag in enumerate(manifest["assets"]):
        if eintrag["id"] in {"VORKOMMEN_EISENERZ", "VORKOMMEN_LEHM"}:
            kind = eintrag["id"].removeprefix("VORKOMMEN_")
            manifest["assets"][i] = add(eintrag["id"], eintrag["name"], eintrag["category"],
                                        lambda k=kind: deposit(k))
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n")
elif not LIBRARY_ONLY and "--nur-empfangsgebaeude" in sys.argv:
    # Die Gleise und Bahnsteige entstehen auf dem Brett aus den belegten Kanten.
    for stufe, (kennung, name) in enumerate([
        ("BAHNHOF", "Bahnhof"), ("GROSSBAHNHOF", "Großbahnhof"), ("HAUPTBAHNHOF", "Hauptbahnhof"),
    ]):
        add("SPIEL_" + kennung, name, "Empfangsgebaeude", lambda: station(stufe, mit_gleis=False))
    (OUT / "empfangsgebaeude_manifest.json").write_text(
        json.dumps({"assets": assets}, ensure_ascii=False, indent=2) + "\n")
elif not LIBRARY_ONLY:
    build_catalog()
