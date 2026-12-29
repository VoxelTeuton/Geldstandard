"""Prüft die gespeicherten Geometry-Nodes-Assets und ihre GLB-Exporte.

blender --factory-startup --background --python tools/blender/pruefe_modelle.py
"""

import json
import math
import re
import struct
import sys
from pathlib import Path

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "assets/3d/spielbrett"
bpy.ops.wm.open_mainfile(filepath=str(ASSETS / "spielbrett_geometry_nodes.blend"))
manifest = json.loads((ASSETS / "manifest.json").read_text())


def evaluate(obj):
    obj.update_tag()
    bpy.context.view_layer.update()
    evaluated = obj.evaluated_get(bpy.context.evaluated_depsgraph_get())
    temporary = evaluated.to_mesh()
    mesh = temporary.copy()
    evaluated.to_mesh_clear()
    mesh.calc_loop_triangles()
    return mesh


def check_kiln(mesh):
    # Der Blick durch beide Öffnungen muss ohne Feuer bis zur Rückwand
    # bzw. zum Ofenboden reichen. Mit Feuer trifft er zuerst eine Flamme.
    vertices = [v.co for v in mesh.vertices]
    fire = {"Glutrot", "Ofenfeuer", "Flammenkern"}
    for burning in (False, True):
        faces = [p for p in mesh.polygons if mesh.materials[p.material_index].name != "Rauch"
                 and (burning or mesh.materials[p.material_index].name not in fire)]
        tree = BVHTree.FromPolygons(vertices, [p.vertices[:] for p in faces])
        for origin, direction, distance in [
            ((.30, -.5, .12), (0, 1, 0), .712),
            ((.30, .065, 1.2), (0, 0, -1), 1.15),
        ]:
            _, _, index, depth = tree.ray_cast(origin, direction)
            assert index is not None, ("Brennraum offen", origin)
            if burning:
                assert mesh.materials[faces[index].material_index].name in fire, ("Feuer verdeckt", origin)
            else:
                assert math.isclose(depth, distance, abs_tol=1e-5), ("Ofenöffnung versperrt", origin, depth)


def check_holzbau(mesh, identifier):
    def material(face):
        return mesh.materials[face.material_index].name

    # Die oberen Stirnflächen der Rundstämme teilen sich eine Höhe.
    turm = identifier == "WINDMUEHLE"
    seiten = 6 if turm else 4
    stirnflaechen = [p for p in mesh.polygons if material(p) == "Holzschnitt"
                     and len(p.vertices) >= 5 and p.normal.z > .999]
    assert len(stirnflaechen) >= seiten, (identifier, "Eckstämme fehlen")
    traufe = max(p.center.z for p in stirnflaechen)
    ecken = [p.center for p in stirnflaechen if abs(p.center.z-traufe) < .00001]
    assert len(ecken) == seiten, (identifier, "Eckstämme unterschiedlich hoch")
    if turm:
        ecken.sort(key=lambda p: math.atan2(p.y, p.x))
        radius = math.hypot(ecken[0].x, ecken[0].y)
        for a, b in zip(ecken, ecken[1:] + ecken[:1]):
            assert abs(math.hypot(a.x, a.y)-radius) < 1e-5
            assert abs((a-b).length-radius) < 1e-5, "Kein regelmäßiges Sechseck"
        spitze = max(mesh.vertices, key=lambda v: v.co.z)
        assert math.hypot(spitze.co.x, spitze.co.y) < 1e-5, "Dachspitze außerhalb der Mitte"
        assert sum(spitze.index in p.vertices and material(p) == "Tonrot" for p in mesh.polygons) == 6
        # Der ganze Flügelkreis liegt vor der am weitesten vorstehenden Dachkante.
        dach = [mesh.vertices[v].co.y for p in mesh.polygons
                if material(p) in {"Dach", "Ziegelrot", "Tonrot"} for v in p.vertices]
        segel = [mesh.vertices[v].co.y for p in mesh.polygons if material(p) == "Kalk" for v in p.vertices]
        assert max(segel) < min(dach)-.04, "Flügel zu nah an der Traufe"
    else:
        for achse in (0, 1):
            assert len({round(p[achse], 4) for p in ecken}) == 2, (identifier, "Eckstämme versetzt")
        breite = max(p.x for p in ecken)-min(p.x for p in ecken)
        tiefe = max(p.y for p in ecken)-min(p.y for p in ecken)
        assert abs(breite/tiefe-2) < .01, (identifier, "Hausgrundriss", breite, tiefe)
        x, y, _ = spans(mesh)[2]
        stellflaeche = 1.50/.92 if identifier == "VIEHHOF" else 2
        assert abs(x/y-stellflaeche) < .01, (identifier, "Stellfläche", x, y)

    # Auch über Eck verbundene Profilbretter haben waagerechte Unterkanten.
    # Bei Profilen sind sie trianguliert, geschlossene Kränze liefern Quads.
    lagen = {}
    for p in mesh.polygons:
        if material(p) in {"Holzschnitt", "Sand"} and p.normal.z < -.999:
            z = round(p.center.z, 4)
            lagen[z] = lagen.get(z, 0) + len(p.vertices)-2
    assert sum(n >= 2*seiten for n in lagen.values()) >= (5 if turm else 3), (identifier, "Brettlagen fehlen")
    # Pro Durchbruch einen Strahl in die Hütte und zwei durch die flankierenden
    # Stammhälften schicken. Der Test umfasst auch den Bereich hinter den Rahmen.
    mitte = sum(ecken, Vector())/seiten
    pruefpunkte = {
        "BAECKER": [(3,0,.2,.095)], "METZGER": [(3,0,.2,.095)], "SCHREINER": [(3,0,.2,.095)],
        "FOERSTER": [(0,0,.16,.097),(0,-.246,.237,.0775),(0,.246,.237,.0775),
                     (1,0,.237,.085),(3,0,.237,.085)],
        "VIEHHOF": [(0,0,.25,.189),(1,0,.283,.088)],
        "ANGLER": [(0,0,.371,.1035),(3,0,.347,.08)],
        "BRAUEREI": [(0,0,.25,.1035),(3,0,.333,.091)],
        "WINDMUEHLE": [(0,0,.25,.0955),(1,0,.566,.0865),(5,0,.566,.0865)],
    }
    haus = BVHTree.FromPolygons([v.co for v in mesh.vertices], [p.vertices[:] for p in mesh.polygons])
    for j,t,z,r in pruefpunkte.get(identifier,[]):
        a = j*math.tau/seiten
        richtung = Vector((-math.sin(a),math.cos(a),0))
        entlang = Vector((math.cos(a),math.sin(a),0))
        abstand = radius*math.cos(math.pi/6) if turm else (breite if j%2 else tiefe)/2
        punkt = mitte + entlang*t - richtung*(abstand+.036)
        punkt.z = z
        for offset in (-r, -r*.46, 0, r*.46, r):
            treffer = haus.ray_cast(punkt+entlang*offset,richtung,.115)[2]
            if abs(offset)<r:
                assert treffer is None, (identifier, j, "Durchbruch versperrt", offset)
            else:
                assert treffer is not None and material(mesh.polygons[treffer])=="Eichenholz", (identifier,j,"Rahmen fehlt")
    if identifier in {"METZGER", "BAECKER"}:
        ziegelofen = [p.vertices[:] for p in mesh.polygons if p.center.x > .25]
        ofen = BVHTree.FromPolygons([v.co for v in mesh.vertices], ziegelofen)
        x, y = (.54,.104) if identifier == "METZGER" else (.489,.018)
        assert ofen.ray_cast((x,y,1.1),(0,0,-1),.86)[2] is None, "Schornstein verschlossen"
        assert ofen.ray_cast((x,-.4,.225 if identifier == "METZGER" else .26),(0,1,0),y+.4)[2] is None, "Feuerraum verschlossen"

    # Von der Unterseite jedes schrägen Ziegels aus muss die Schalung erreichbar sein.
    schalung = [p.vertices[:] for p in mesh.polygons if material(p) in {"Holz", "Holzschnitt"}
                and p.normal.z > .5 and abs(p.normal.y) > .15]
    baum = BVHTree.FromPolygons([v.co for v in mesh.vertices], schalung)
    ziegel = [p for p in mesh.polygons if material(p) in {"Dach", "Ziegelrot"}
              and p.normal.z < -.5 and abs(p.normal.y) > .15
              and (identifier not in {"METZGER","BAECKER"} or p.center.x < .25)]
    if turm:
        richtungen = {round(math.atan2(p.normal.y, p.normal.x), 4) for p in ziegel}
        assert len(richtungen) == 6 and len(ziegel) == 18, "Drei Ziegelreihen auf sechs Dachflächen erwartet"
    else:
        for seite in (-1, 1):
            assert sum(p.normal.y*seite > 0 for p in ziegel) >= 12, (identifier, "Ziegel fehlen")
    for p in ziegel:
        start = p.center.copy()
        start.z += .004
        _, _, treffer, _ = baum.ray_cast(start, (0, 0, -1), .006)
        assert treffer is not None, (identifier, "Ziegel ohne Dachbrett", p.center)


def spans(mesh):
    minimum = [min(v.co[axis] for v in mesh.vertices) for axis in range(3)]
    maximum = [max(v.co[axis] for v in mesh.vertices) for axis in range(3)]
    return minimum, maximum, [b-a for a, b in zip(minimum, maximum)]


def set_input(obj, name, value):
    modifier = obj.modifiers[0]
    interface = modifier.node_group.interface
    item = next(s for s in interface.items_tree if s.item_type == "SOCKET" and s.in_out == "INPUT" and s.name == name)
    # Blender 5.2 verwendet typisierte Modifier-Inputs; ältere Versionen ID-Properties.
    if hasattr(modifier, "properties"):
        getattr(modifier.properties.inputs, item.identifier).value = value
    else:
        modifier[item.identifier] = value


def check_solid(mesh, identifier):
    uses = {}
    directions = {}
    parents = list(range(len(mesh.vertices)))

    def find(index):
        while parents[index] != index:
            parents[index] = parents[parents[index]]
            index = parents[index]
        return index

    for face in mesh.polygons:
        vertices = list(face.vertices)
        for a, b in zip(vertices, vertices[1:]+vertices[:1]):
            edge = tuple(sorted((a, b)))
            uses[edge] = uses.get(edge, 0)+1
            directions[edge] = directions.get(edge, 0)+(1 if a < b else -1)
            parents[find(a)] = find(b)
    assert uses and all(n == 2 for n in uses.values()), (identifier, "offene oder nicht-mannigfaltige Kante")
    assert all(n == 0 for n in directions.values()), (identifier, "inkonsistente Flächennormalen")
    volumes = {}
    for triangle in mesh.loop_triangles:
        assert triangle.area > 1e-10, (identifier, "degenerierte Fläche")
        a, b, c = [mesh.vertices[i].co for i in triangle.vertices]
        component = find(triangle.vertices[0])
        volumes[component] = volumes.get(component, 0) + a.dot(b.cross(c))/6
    assert all(volume > 1e-10 for volume in volumes.values()), (identifier, "umgedrehte Normalen oder flacher Körper", volumes)


source = (ROOT/"core/domain/src/main/kotlin/de/teutonstudio/zentralbank/fachlogik/modell/SpielZustand.kt").read_text()
body = re.search(r"enum class Rohstoff\s*\{([^}]+)", source).group(1)
expected_resources = {"ROHSTOFF_"+("WEIZEN" if name == "GETREIDE" else name) for name in re.findall(r"^    ([A-Z][A-Z_]+),", body, re.M)}
actual_resources = {a["id"] for a in manifest["assets"] if a["category"] == "Rohstoff"}
kapitel = json.loads((ASSETS / "kapitel_manifest.json").read_text())
kapitel_resources = {a["id"] for a in kapitel["assets"] if a["id"].startswith("ROHSTOFF_")}
assert actual_resources | kapitel_resources == expected_resources
bank_varianten = {asset["id"] for asset in manifest["assets"] if asset["category"] == "BankDarstellung"}
assert bank_varianten == {
    "GESCHAEFTSBANK_EINE_ANLEIHE", "GESCHAEFTSBANK_ZWEI_ANLEIHEN",
    "GESCHAEFTSBANK_VIELE_ANLEIHEN", "ZENTRALBANK",
}
assets = manifest["assets"]
if "--nur-fassaden" in sys.argv:
    namen = {"BAHNHOF", "GROSSBAHNHOF", "HAUPTBAHNHOF", "HAFEN", "GROSSHAFEN"}
    assets = [a for a in assets if a["id"] in namen]
    assert {a["id"] for a in assets} == namen
elif "--nur-betriebe" in sys.argv:
    # Die Wirtschaft separat prüfen, auch wenn gerade eine neue Geländevorlage exportiert wird.
    import runpy
    katalog = runpy.run_path(str(Path(__file__).with_name("spielbrett_modelle.py")),
                             init_globals={"LIBRARY_ONLY": True})
    ids = {i for i, _, _ in katalog["BETRIEBE"]} | (bank_varianten - {"ZENTRALBANK"})
    assets = [a for a in assets if a["id"] in ids]
    assert len(assets) == len(ids) and {a["id"] for a in assets} == ids
else:
    assert len(manifest["assets"]) == 42 + len(actual_resources) + len(bank_varianten)
if "--nur-ziegelwerk" in sys.argv:
    assets = [a for a in assets if a["id"] == "ZIEGELBRENNER"]
    assert len(assets) == 1
elif "--nur-minen" in sys.argv:
    minen = {"LEHMINE", "KOHLEMINE", "EISENMINE", "GOLDMINE"}
    assets = [a for a in assets if a["id"] in minen]
    assert {a["id"] for a in assets} == minen
positions = {tuple(round(v, 2) for v in bpy.data.objects[a["id"]].location) for a in assets}
assert len(positions) == len(assets), "Mehrere Katalogmodelle am selben Platz"
for asset in assets:
    identifier = asset["id"]
    obj = bpy.data.objects[identifier]
    assert len(obj.data.vertices) == 0, (identifier, "kein leeres Träger-Mesh")
    assert len(obj.modifiers) == 1 and obj.modifiers[0].type == "NODES"
    assert obj.modifiers[0].node_group.name == asset["node_group"]
    if asset["category"] == "Rohstoff":
        assert (ROOT/asset["source_icon"]).is_file()
        assert obj["icon_vorlage"] == asset["source_icon"]
    mesh = evaluate(obj)
    low, high, dimensions = spans(mesh)
    assert abs(low[2]) < 1e-5, (identifier, "schwebender Boden")
    assert len(mesh.loop_triangles) == asset["triangles"] <= 600
    check_solid(mesh, identifier)
    if identifier == "ZIEGELBRENNER":
        check_kiln(mesh)
    if identifier in {"FOERSTER", "VIEHHOF", "ANGLER", "WINDMUEHLE", "METZGER", "BAECKER", "BRAUEREI", "SCHREINER"}:
        check_holzbau(mesh, identifier)
    bpy.data.meshes.remove(mesh)

    for name, axis, factor in [("Breite", 0, 1.6), ("Tiefe", 1, .7), ("Hoehe", 2, 1.8)]:
        set_input(obj, name, factor)
        mesh = evaluate(obj)
        low2, _, dimensions2 = spans(mesh)
        assert abs(low2[2]) < 1e-5
        for i in range(3):
            expected = dimensions[i] * (factor if i == axis else 1)
            assert math.isclose(dimensions2[i], expected, abs_tol=1e-5), (identifier, name, dimensions2, expected)
        bpy.data.meshes.remove(mesh)
        set_input(obj, name, 1)
    set_input(obj, "Drehung", math.pi/2)
    mesh = evaluate(obj)
    rotated = spans(mesh)[2]
    assert math.isclose(rotated[0], dimensions[1], abs_tol=1e-5)
    assert math.isclose(rotated[1], dimensions[0], abs_tol=1e-5)
    check_solid(mesh, identifier)
    bpy.data.meshes.remove(mesh)
    set_input(obj, "Drehung", 0)

    data = (ASSETS / asset["file"]).read_bytes()
    magic, version, total = struct.unpack_from("<III", data)
    assert magic == 0x46546C67 and version == 2 and total == len(data)
    length, kind = struct.unpack_from("<II", data, 12)
    assert kind == 0x4E4F534A
    gltf = json.loads(data[20:20+length])
    triangles = sum(gltf["accessors"][part["indices"]]["count"]//3
                    for mesh in gltf["meshes"] for part in mesh["primitives"])
    assert triangles == asset["triangles"], (identifier, "GLB-Geometrie abweichend")
    assert not gltf.get("cameras") and not gltf.get("textures")

# Unabhängige Maßprüfung: Gerade ungleiche Breite/Tiefe deckt die alte
# fehlerhafte Extrusion mit konstanter Länge auf. Beide Dächer müssen mittig sitzen.
for name, volume_factor in [("GN_Form_Satteldach", .5), ("GN_Form_Turmdach", 1/3)]:
    probe = bpy.data.objects.new("Dach_Pruefung", bpy.data.meshes.new("Leer"))
    bpy.context.scene.collection.objects.link(probe)
    modifier = probe.modifiers.new("Pruefung", "NODES")
    modifier.node_group = bpy.data.node_groups[name]
    for w, d, h, overhang in [(1.30, .45, .23, .04), (.41, .88, .39, .08)]:
        for key, value in [("Breite", w), ("Tiefe", d), ("Dachhoehe", h), ("Ueberstand", overhang)]:
            set_input(probe, key, value)
        mesh = evaluate(probe)
        low, high, dims = spans(mesh)
        expected = (w+2*overhang, d+2*overhang, h)
        assert all(math.isclose(a, b, abs_tol=1e-5) for a, b in zip(dims, expected)), (name, dims, expected)
        assert abs(low[0]+high[0]) < 1e-5 and abs(low[1]+high[1]) < 1e-5
        assert abs(low[2]) < 1e-5
        check_solid(mesh, name)
        volume = sum(mesh.vertices[t.vertices[0]].co.dot(
            mesh.vertices[t.vertices[1]].co.cross(mesh.vertices[t.vertices[2]].co))/6
            for t in mesh.loop_triangles)
        assert math.isclose(volume, expected[0]*expected[1]*h*volume_factor, abs_tol=1e-6)
        bpy.data.meshes.remove(mesh)
    bpy.data.objects.remove(probe, do_unlink=True)

# Gebäude: Ein geänderter Grundriss muss das sichtbare Dach tatsächlich mitnehmen.
probe = bpy.data.objects.new("Gebaeude_Pruefung", bpy.data.meshes.new("Leer"))
bpy.context.scene.collection.objects.link(probe)
probe.modifiers.new("Pruefung", "NODES").node_group = bpy.data.node_groups["GN_Modul_Gebaeude_rundum"]
for w, d, h, roof_h, eave in [(1.30, .50, .60, .23, .04), (.46, .72, .38, .31, .07)]:
    for key, value in [("Breite", w), ("Tiefe", d), ("Wandhoehe", h),
                       ("Dachhoehe", roof_h), ("Ueberstand", eave)]:
        set_input(probe, key, value)
    mesh = evaluate(probe)
    roof_vertices = {i for poly in mesh.polygons
                     if mesh.materials[poly.material_index].name == "Dach"
                     for i in poly.vertices}
    low = [min(mesh.vertices[i].co[axis] for i in roof_vertices) for axis in range(3)]
    high = [max(mesh.vertices[i].co[axis] for i in roof_vertices) for axis in range(3)]
    expected_low = (-w/2-eave, -d/2-eave, h)
    expected_high = (w/2+eave, d/2+eave, h+roof_h)
    assert all(math.isclose(a, b, abs_tol=1e-5) for a, b in zip(low, expected_low)), ("Dachunterkante", low)
    assert all(math.isclose(a, b, abs_tol=1e-5) for a, b in zip(high, expected_high)), ("Dachoberkante", high)
    check_solid(mesh, "Gebaeude mit geändertem Grundriss")
    bpy.data.meshes.remove(mesh)
bpy.data.objects.remove(probe, do_unlink=True)

for group in bpy.data.node_groups:
    if group.bl_idname == "GeometryNodeTree":
        assert not any(n.bl_idname == "GeometryNodeObjectInfo" for n in group.nodes), group.name

def pruefe_weidegang():
    # Alle Körper in Weltkoordinaten prüfen, einschließlich der Torbewegung.
    bpy.ops.wm.read_factory_settings(use_empty=True)
    szene = bpy.context.scene
    szene.render.fps = 24
    bpy.ops.import_scene.gltf(filepath=str(ASSETS/"glb/viehhof.glb"))

    def koerper(name):
        obj = szene.objects[name]
        mesh = obj.data
        return BVHTree.FromPolygons([obj.matrix_world @ v.co for v in mesh.vertices],
            [p.vertices[:] for p in mesh.polygons if mesh.materials[p.material_index].name != "Wiese"])

    hof = koerper("Viehhof")
    for frame in range(12*szene.render.fps+1):
        szene.frame_set(frame)
        hindernisse = [hof, koerper("Tor links"), koerper("Tor rechts")]
        for name in ("Rind", "Lauf0", "Lauf1", "Lauf2", "Lauf3"):
            tier = koerper(name)
            assert not any(tier.overlap(h) for h in hindernisse), ("Kollision beim Weidegang", name, frame)


def pruefe_oeffnungen():
    """Durch Türen und Fenster bis hinter die Wand der ausgelieferten GLBs schauen."""
    innen = (0,1,0)
    seitlich = (1,0,0)
    huette = [((0,-.32,.19),innen), ((-.3,-.32,.29),innen), ((-.55,0,.29),seitlich)]
    lager = [((s*.295,-.37,.29),innen) for s in (-1,1)] + [((-.655,.055,.33),seitlich)]
    proben = {
        "bank": huette, "lagerhuette": huette,
        "lager": lager, "lager_2": lager + [((0,-.36,.74),innen)],
        "lager_3": lager + [((0,-.36,1.04),innen)],
        "stahlfabrik": [((-.275,-.18,.24),innen), ((-.675,.111,.285),seitlich)],
        "raffinerie": [((.27,-.355,.252),innen)],
        "foerster": [((-.25,-.35,.17),innen), ((-.496,-.35,.237),innen)],
        "grube": [((.13,-.41,.532),innen)],
    }
    for name in ("bahnhof","grossbahnhof","hauptbahnhof"):
        h = .31 if name=="bahnhof" else .36
        x = .78 if name=="bahnhof" else 1.05
        proben[name] = proben["spiel_"+name] = [((0,-.32,.24),innen), ((x*.334,-.32,h),innen)]
    for name in ("hafen","grosshafen"):
        proben[name] = [((-.302,-.118,.2),innen), ((-.65,.131,.28),seitlich)]
    for name, strahlen in proben.items():
        bpy.ops.wm.read_factory_settings(use_empty=True)
        bpy.ops.import_scene.gltf(filepath=str(ASSETS/"glb"/(name+".glb")))
        obj, = bpy.context.selected_objects
        mesh = obj.data
        materialien = {m.name for m in mesh.materials}
        if name == "grube":
            assert {"Holz","Holzschnitt","Sand","Dach","Ziegelrot"} <= materialien
        else:
            assert "Eichenholz" in materialien, name
        if name in {"hauptbahnhof","spiel_hauptbahnhof","stahlfabrik"}:
            assert {"Holz","Holzschnitt","Sand","Dach","Ziegelrot"} <= materialien, name
        if name in {"bahnhof","grossbahnhof","spiel_bahnhof","spiel_grossbahnhof","hafen","grosshafen"}:
            assert {"Baustahl","Ziegelrot","Spielerfarbe"} <= materialien, name
        assert "Fenster" not in materialien and len(mesh.polygons)<=600, name
        baum = BVHTree.FromPolygons([obj.matrix_world @ v.co for v in mesh.vertices],
                                    [p.vertices[:] for p in mesh.polygons])
        for ort,richtung in strahlen:
            assert baum.ray_cast(ort,richtung,.145)[2] is None, (name,ort,"Durchbruch versperrt")


if "--nur-fassaden" in sys.argv or "--" not in sys.argv:
    pruefe_oeffnungen()
if any(a["id"] == "VIEHHOF" for a in assets):
    pruefe_weidegang()
print(f"VERIFIZIERT: {len(assets)} prozedurale Modelle,")
print("geschlossene Körper, äußere Normalen, Skalierung, Drehung, passende Dächer und GLB-Exporte.")
