"""Bruchstücke der Brettmodelle für Erdbeben und Flutwelle mit Bullet simulieren.

blender -b --factory-startup -noaudio --python-exit-code 1 -P tools/blender/gebaeudesturz.py
Optional einzelne Modellnamen nach -- angeben. Brecher und Erdbeben laufen 120 Bilder bei 30 fps.
"""
from pathlib import Path
from random import Random
from math import sin, cos, pi
import sys

import bpy
import bmesh
from mathutils import Vector, Matrix, Euler

sys.path.insert(0, str(Path(__file__).resolve().parent))
import baumsturz
from ereignisdetails import anteil, dunst, mass
from naturgefahren import Netz, bild, palette

MINEN = ("lehmine", "kohlemine", "eisenmine", "goldmine")
BETRIEBE = (*baumsturz.TYPEN, "foerster", "feld", "ziegelbrenner", "grube", *MINEN,
            "bohrturm", "raffinerie", "synthetik_raffinerie", "stahlfabrik", "synthetik_kohlewerk")
ENDE = 120
EINSTURZ = 32


def schornstein(obj):
    """Hohlen Schornstein an den Lagerfugen teilen und jede Bruchfläche schließen."""
    bm = bmesh.new()
    bm.from_mesh(obj.data)
    for z in (.493, .583, .673, .763):
        schnitt = bmesh.ops.bisect_plane(bm, geom=[*bm.verts, *bm.edges, *bm.faces],
            plane_co=(0,0,z), plane_no=(0,0,1), dist=.00001)
        kanten = [e for e in schnitt["geom_cut"] if isinstance(e,bmesh.types.BMEdge)]
        bmesh.ops.split_edges(bm, edges=kanten)
        for oben in (True, False):
            ringe = [e for e in bm.edges if e.is_boundary and all(abs(v.co.z-z)<.0001 for v in e.verts)
                     and (e.link_faces[0].calc_center_median().z>z)==oben]
            material = ringe[0].link_faces[0].material_index
            for f in bmesh.ops.bridge_loops(bm, edges=ringe)["faces"]:
                f.material_index = material
    bm.to_mesh(obj.data)
    bm.free()


def bauteile(typ):
    if typ in baumsturz.TYPEN or typ == "foerster":
        # Gleiche einzelne Brettlagen, Dachziegel und Eckstämme wie beim Baumsturz.
        _, fest, teile, _ = baumsturz.bausatz(typ)
        return [fest], teile
    pfad = baumsturz.ROOT / "assets/3d/spielbrett/glb" / (typ + ".glb")
    bpy.ops.import_scene.gltf(filepath=str(pfad))
    for obj in list(bpy.context.scene.objects):
        if obj.name.startswith(("Rauch", "Flamme")):
            bpy.data.objects.remove(obj, do_unlink=True)
    # glTF trennt die Vertices an harten Kanten und Materialgrenzen.
    if typ in ("huetten_2", "huetten_3"):
        bpy.context.view_layer.objects.active = bpy.context.selected_objects[0]
        bpy.ops.object.join()
        bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    bau, = bpy.context.scene.objects
    bm = bmesh.new()
    bm.from_mesh(bau.data)
    bmesh.ops.remove_doubles(bm, verts=list(bm.verts), dist=.000001)
    bm.to_mesh(bau.data)
    bm.free()
    bpy.context.view_layer.objects.active = bau
    bpy.ops.mesh.separate(type='LOOSE')
    if typ == "ziegelbrenner":
        # Der Schornstein ist das höchste durchgehende Teil des Ofens.
        schlot = max(bpy.context.scene.objects, key=lambda o: o.dimensions.z)
        bpy.ops.object.select_all(action="DESELECT")
        bpy.context.view_layer.objects.active = schlot
        schlot.select_set(True)
        schornstein(schlot)
        bpy.ops.mesh.separate(type='LOOSE')
    fest, lose = [], []
    for obj in bpy.context.scene.objects:
        material = obj.data.materials[obj.data.polygons[0].material_index].name
        sockel = max(v.co.z for v in obj.data.vertices) <= .125
        fels = typ in MINEN and material == "Fels" or typ == "grube" and material == "Granit"
        obj.name = material
        (fest if sockel or fels else lose).append(obj)
    return fest, lose


def anstoss(obj, ort, flut, zufall):
    u = zufall.uniform
    if flut:
        # Brecher aus flut.mat: Die Vorderkante passiert die Feldmitte
        # bei Bild 62. Das Wasser trifft die Seeseite zuerst und schiebt nach +X.
        beginn = round(62 + ort.x * 17)
        schub = Vector((u(.13,.185), u(-.036,.036), u(.02,.07)))
        kippen = Euler((u(-.16,.16), u(.10,.24), u(-.15,.15)))
    else:
        # Nur das Gelände in Vorfallszene bebt. Die Auflager geben zuerst nach,
        # die höheren Bauteile sacken kurz darauf unter ihrem Eigengewicht ab.
        beginn = EINSTURZ + round(ort.z * 6 + u(0,3))
        schub = Vector((u(-.055,.055), u(-.045,.045), -u(.02,.045)))
        kippen = Euler((u(-.18,.18), u(-.18,.18), u(-.18,.18)))
    start = obj.location.copy()
    for i in range(5):
        t = i/4
        obj.location = start + schub*t
        obj.rotation_quaternion = Euler(tuple(w*t for w in kippen)).to_quaternion()
        baumsturz.schluessel(obj, beginn+i, "location", "rotation_quaternion")
    rb = obj.rigid_body
    rb.kinematic = True
    rb.keyframe_insert("kinematic", frame=beginn+4)
    rb.kinematic = False
    rb.keyframe_insert("kinematic", frame=beginn+5)


def aufschlag(teile, spuren, flut):
    """Die Trefferorte aus der Simulation ablesen. In jedem Abschnitt nur die stärksten Kontakte zeigen."""
    kontakte = {}
    for obj in teile:
        spur = spuren[obj]
        start = spur[0].translation
        if flut:
            bildnr = round(62+start.x*17)
            punkt = Vector((start.x,start.y,min(.37,start.z)))
            staerke = obj.dimensions.length - start.x
            zelle = (round(start.y*5),)
        else:
            bildnr = max(range(38,89), key=lambda f:
                          spur[f-1].translation.z - 2*spur[f].translation.z + spur[f+1].translation.z)
            punkt = spur[bildnr].translation
            staerke = (spur[bildnr-1].translation.z-punkt.z)*obj.dimensions.length
            zelle = (round(punkt.x*3), round(punkt.y*3))
        if staerke > kontakte.get(zelle,(0,))[0]:
            kontakte[zelle] = (staerke,bildnr,punkt)
    for nr,(_,f,p) in enumerate(sorted(kontakte.values(),key=lambda k:-k[0])[:8]):
        seite = 1 if p.y>0 else -1
        if flut:
            m = Netz()
            for i in range(13):
                r = .019+.006*(i%4)
                m.koerper((.086*sin(i*3),.15*cos(i),i*.022),(r,r,1.55*r),
                           ("DBFAFF","FFFFFF","74D7F2")[i%3])
            o = m.objekt("Aufprallgischt")
            for j in range(22):
                t = j/21
                ort = (p.x+.41*t,p.y+seite*.48*t,p.z*(1-t)+1.9*t*(1-t))
                bild(o,f+j,ort,mass(sin(pi*t)**.62),(-seite*t,.7*t,0))
        else:
            dunst("Bruchstaub",p,(p.x*.37,seite*.18,.24),.135,f,24)


def nachlauf(obj, spur, flut, nr):
    """Schwimmendes Holz folgt dem Rückstrom. Schwere Teile setzen sich nach dem Nachstoß."""
    material = obj.data.materials[obj.data.polygons[0].material_index].name
    holz = material.startswith(("Holz","Sand","Eichenholz")) or obj.name.startswith(("Brett","Eckstamm","Vordach"))
    if flut and not holz:
        return
    for f in range(73, ENDE+1):
        p = spur[f].translation
        if flut:
            t = anteil(f,73,36)
            hub = sin(pi*t)
            p.x += .13*hub-(.15+.035*(nr%4))*t*t*(3-2*t)
            p.y += .065*hub*sin(nr)
            p.z += hub*(.125+.04*sin(nr+f*.42))
            spur[f] @= Matrix.Rotation(.23*hub*cos(nr),4,'Z')
        elif nr%3 == 0:
            t = anteil(f,76,15)
            p.x += .032*t*cos(nr)
            p.y += .029*t*sin(nr)
            p.z += .036*sin(pi*t)
            spur[f] @= Matrix.Rotation(.091*t*sin(nr),4,'Y')
        spur[f].translation = p


def sturz(typ, flut):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    palette.clear()
    szene = bpy.context.scene
    szene.render.fps = 30
    szene.frame_start, szene.frame_end = 0, ENDE
    fest, teile = bauteile(typ)
    for obj in fest:
        baumsturz.koerper(obj, True).collision_shape = "MESH"
    bpy.ops.mesh.primitive_cube_add(size=1, location=(0,0,-.05))
    grund = bpy.context.object
    grund.scale = (30,30,.1)
    baumsturz.koerper(grund, True).collision_shape = "BOX"
    welt = szene.rigidbody_world
    welt.substeps_per_frame = 4
    welt.solver_iterations = 24
    welt.point_cache.frame_start, welt.point_cache.frame_end = 0, ENDE
    szene.gravity.z = -9.81/2
    zufall = Random(typ)
    for obj in teile:
        ort = sum((v.co for v in obj.data.vertices), Vector()) / len(obj.data.vertices)
        obj.data.transform(Matrix.Translation(-ort))
        obj.location = ort
        obj.rotation_mode = "QUATERNION"
        rb = baumsturz.koerper(obj)
        rb.mass = max(.2, obj.dimensions.length**2 * 2)
        rb.linear_damping, rb.angular_damping = .974, .77
        # Wie beim Baumsturz nur die Kollisionshüllen verkleinern.
        obj.scale = (.72,)*3
        anstoss(obj, ort, flut, zufall)

    spuren = {o: [] for o in teile}
    for f in range(ENDE+1):
        szene.frame_set(f)
        for obj in teile:
            spuren[obj].append(obj.matrix_world.copy())
    bpy.ops.rigidbody.world_remove()
    bpy.data.objects.remove(grund, do_unlink=True)
    # Den Schub vor dem Rückstrom prüfen.
    name = ("flutwelle_" if flut else "erdbeben_") + typ
    wege = [spur[-1].translation-spur[0].translation for spur in spuren.values()]
    print("STURZ", name, len(wege), "Fall", round(-min(v.z for v in wege),3),
          "Schub", round(sum(v.x for v in wege)/len(wege),3),
          "Streuung", round(max(v.length for v in wege),3), flush=True)
    assert min(v.z for v in wege) < -.25 and max(v.length for v in wege) < 2, name
    if flut:
        assert sum(v.x for v in wege) > .15*len(wege), name
        assert all((spur[0].translation-spur[44].translation).length < .001 for spur in spuren.values()), name
    else:
        assert all(m == spur[0] for spur in spuren.values() for m in spur[:EINSTURZ+1]), name
    aufschlag(teile,spuren,flut)
    for nr,(obj, spur) in enumerate(spuren.items()):
        nachlauf(obj,spur,flut,nr)
        obj.animation_data_clear()
        obj.scale = (1,1,1)
        alt = None
        for f, matrix in enumerate(spur):
            q = matrix.to_quaternion()
            # Der Schlot pendelt über dem Sockel. Einzelne Ziegel lösen sich schon vor dem Einsturz.
            if not flut and f < 44:
                w = sin(pi*anteil(f,5,35))*sin(f*.86)
                if obj.name.startswith(("Ziegel","Dach")) and nr%4==0:
                    r = anteil(f,19+nr%6,14)*(1-anteil(f,34,10))
                    matrix.translation += Vector((.035*sin(nr), .066*cos(nr), -.07))*r*r
                    q = Euler((.32*r,.15*r,0)).to_quaternion() @ q
                elif obj.name.startswith(("Dach","Tonrot","Metall","Baustahl")):
                    matrix.translation.x += w*matrix.translation.z*.044
                    q = Euler((0,.044*w,0)).to_quaternion() @ q
            if alt and q.dot(alt) < 0:
                q.negate()
            alt = q
            obj.rotation_quaternion = q
            obj.location = matrix.translation
            obj.location.z = max(obj.location.z, -min((q @ v.co).z for v in obj.data.vertices))
            baumsturz.schluessel(obj, f, "location", "rotation_quaternion")
    szene.frame_set(0)
    baumsturz.ZIEL.mkdir(parents=True, exist_ok=True)
    bpy.ops.export_scene.gltf(filepath=str(baumsturz.ZIEL / (name+".glb")), export_format="GLB",
        export_animation_mode="SCENE", export_anim_scene_split_object=False, export_frame_range=True,
        export_force_sampling=True, export_frame_step=2, export_optimize_animation_size=True, export_texcoords=False)


if __name__ == "__main__":
    for typ in (sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else BETRIEBE):
        assert typ in BETRIEBE
        sturz(typ, False)
        sturz(typ, True)
