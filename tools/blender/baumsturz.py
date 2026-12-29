"""Einstürze für das Ereignisbuch aus den Brettbauteilen und Blender Bullet backen.

blender -b --factory-startup --python-exit-code 1 -P tools/blender/baumsturz.py
Optional einzelne Modellnamen nach -- angeben. forstunfall.glb liefert Förster und Fichte.
"""
from pathlib import Path
from dataclasses import replace
import math
import runpy
import sys
import bmesh
import bpy
from mathutils.bvhtree import BVHTree
from mathutils import Vector, Matrix, Euler

sys.path.insert(0, str(Path(__file__).resolve().parent))
from fichtenkrone import FPS, FALLSTART, TREFFER, ENDE, fallwinkel, astlagen, stauche_krone, impuls

ROOT = Path(__file__).resolve().parents[2]
ZIEL = ROOT / "apps/android/src/main/assets/ereignisse"
TYPEN = ("viehhof", "angler", "metzger", "windmuehle", "baecker", "brauerei", "schreiner")


def objekt(name, mesh):
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    return obj


def brettlagen(m, teil):
    # Die Brettkränze an den Eckverbindungen und an den Überlappungen trennen.
    # Auf der Innenseite liegen die verdeckten Bruchflächen.
    seiten = teil.parameters["Sides"]
    profil = teil.parameters["Profile"]
    x,y,z = teil.position
    for i in range(0,len(profil)-2,2):
        kopf, fuss, innen = profil[i:i+3]
        for j in range(seiten):
            ringe = []
            for k in (j+1,j):
                a = (2*k+(1 if seiten == 4 else 0))*math.pi/seiten
                dx = math.cos(a)/math.cos(math.pi/seiten)
                dy = math.sin(a)/math.cos(math.pi/seiten)*teil.scale[1]
                ringe.append([(x+r*dx,y+r*dy,z+h) for r,h in (kopf,fuss,innen)])
            m["primitive"]("PROFILE", (0,0,0), {"Rings":ringe}, teil.material).baugruppe = teil.baugruppe


def bausatz(typ):
    m = runpy.run_path(str(Path(__file__).with_name("spielbrett_modelle.py")),
                       init_globals={"LIBRARY_ONLY":True})
    auszug = m["auszug"]
    next(f for name,_,f in m["BETRIEBE"] if name.lower()==typ)()
    teile = m["parts"]
    original = teile.copy()
    teile.clear()
    for teil in original:
        if teil.kind == "BOARDS":
            brettlagen(m, teil)
        elif teil.kind=="PROFILE" and teil.baugruppe=="Wand" and teil.material in {"Holzschnitt","Sand"}:
            # Offene Brettzüge an den Gehrungen teilen. Kein Bruchstück
            # überspannt die freie Tür oder schließt beim Fallen ein Fenster.
            ringe = teil.parameters["Rings"]
            for a,b in zip(ringe,ringe[1:]):
                for i in range(0,len(a)-2,2):
                    teile.append(replace(teil, parameters={"Rings":[a[i:i+3], b[i:i+3]]},
                                         baugruppe="Brett"))
        elif typ=="foerster" and teil.baugruppe=="Dach":
            # Jede der beiden breiten Pfannen pro Reihe bricht in zwei Stücke.
            a,b = teil.parameters["Rings"]
            mitte = [((x+xx)/2+.009*math.sin(73*y+35*z),y,z) for (x,y,z),(xx,_,_) in zip(a,b)]
            for paar in ([a,mitte],[mitte,b]):
                teile.append(replace(teil, parameters={"Rings":paar}))
        elif teil.baugruppe in ("Vordach", "Theke", "Tischplatte"):
            # Die langen Bretter brechen in der Falllinie des Stamms.
            x,y,z = teil.position
            w,d,h = teil.parameters["Size"]
            for seite in (-1, 1):
                teile.append(replace(teil, position=(x+seite*w/4,y,z), parameters={"Size": (w/2,d,h)}))
        elif typ == "windmuehle" and teil.baugruppe=="Dach" and teil.material=="Holzschnitt":
            # Sechs dünne Schalungsfelder. Der Turm hat auch unter der Spitze
            # keinen massiven Kern, der die Ziegel beim Einsturz wegdrückt.
            radius = teil.parameters["Radius Bottom"]
            h = teil.parameters["Depth"]
            z = teil.position[2]-h/2
            for i in range(6):
                a, b = i*math.pi/3, (i+1)*math.pi/3
                dreieck = [(radius*math.cos(a),radius*math.sin(a),z),
                           (radius*math.cos(b),radius*math.sin(b),z), (0,0,z+h)]
                ringe = [dreieck, [(x,y,hz-.024) for x,y,hz in dreieck]]
                m["primitive"]("PROFILE", (0,0,0), {"Rings":ringe}, "Holzschnitt").baugruppe = "Dach"
        else:
            teile.append(teil)
    if typ=="foerster":
        # Nur die langen Bohlen über der Tür und an der Rückwand brechen
        # mittig. An Fenstern und Tür enden die kurzen Stücke am Rahmen.
        for teil in teile.copy():
            if teil.baugruppe not in ("Wand","Brett") or teil.kind!="PROFILE" or teil.material not in {"Sand","Holzschnitt"}:
                continue
            teil.baugruppe="Brett"
            a,b = teil.parameters["Rings"]
            if abs(a[0][0]-b[0][0])>.6:
                mitte = [((x+xx)/2+.009*math.sin(73*y+35*z),y,z) for (x,y,z),(xx,_,_) in zip(a,b)]
                teil.parameters = {"Rings":[a,mitte]}
                teile.append(replace(teil, parameters={"Rings":[mitte,b]}))
    traeger = objekt("Bausatz", bpy.data.meshes.new("Leer"))
    m["geometry_nodes"](traeger,typ,bauteilnummern=True)
    bpy.context.view_layer.update()
    mesh = bpy.data.meshes.new_from_object(traeger.evaluated_get(bpy.context.evaluated_depsgraph_get()))
    bpy.data.objects.remove(traeger,do_unlink=True)
    flaechen = [[] for _ in teile]
    for f,attr in zip(mesh.polygons,mesh.attributes["bauteil"].data):
        flaechen[attr.value].append(f)
    pfosten = [Vector(t.position) for t in teile if t.baugruppe=="Wand" and t.kind=="CONE" and t.material=="Holz"
               and t.parameters.get("Cap Material")=="Holzschnitt"]
    assert len(pfosten) in (4,6)
    mitte = sum(pfosten,Vector())/len(pfosten)
    fest, rad, lose = [], [], []
    for t,faces in zip(teile,flaechen):
        assert faces
        if t.baugruppe == "Rad":
            rad.extend(faces)
            continue
        gruppe = t.baugruppe
        if gruppe in {"Umgebung", "Schwelle", "Rind"} or gruppe.startswith("Lauf"):
            fest.extend(faces)
            continue
        name = "Ziegel" if gruppe=="Dach" and t.material in ("Dach","Ziegelrot") else gruppe
        if gruppe=="Wand" and t.material=="Eichenholz":
            name = "Rahmen"
        if t.kind=="CONE" and t.material=="Holz" and t.parameters.get("Cap Material")=="Holzschnitt":
            name = "Eckstamm"
        lose.append(objekt(name,auszug(mesh,faces,name)))
    if rad:
        lose.append(objekt("Mühlenrad",auszug(mesh,rad,"Mühlenrad")))
    boden = objekt("Schwelle" if typ=="foerster" else typ.upper(),auszug(mesh,fest,typ))
    bpy.data.meshes.remove(mesh)
    return mitte, boden, lose, m["MUEHLEN_NABE"]


def schluessel(o, frame, *pfade):
    for pfad in pfade:
        o.keyframe_insert(pfad,frame=frame)


def lade_vorlage():
    bpy.ops.import_scene.gltf(filepath=str(ZIEL/"forstunfall.glb"))
    bpy.context.scene.frame_set(0)
    for o in list(bpy.context.selected_objects):
        if o.name not in ("Fichte","Stumpf","Förster mit Axt","Kopfschütteln","Axthieb"):
            bpy.data.objects.remove(o,do_unlink=True)
            continue
        o.animation_data_clear()
        if o.data.shape_keys:
            o.shape_key_clear()
        o.rotation_mode = "XYZ"


def waldarbeiter(wurzel):
    """Die Axt zusammen mit dem rechten Arm um die Schulter führen."""
    mann = bpy.data.objects["Förster mit Axt"]
    kopf = bpy.data.objects["Kopfschütteln"]
    axt = bpy.data.objects["Axthieb"]
    mann.rotation_euler = (0,0,0)
    mann.location = wurzel+Vector((-.211,.057,-wurzel.z))
    kopf.location = mann.location+Vector((0,0,.1981))
    for f,w in [(0,-.8),(7,-1.23),(11,-.15),(18,-1.12),(FALLSTART,-.15),(33,0)]:
        axt.rotation_euler.y = w
        schluessel(axt,f,"rotation_euler")
    for f in range(0,ENDE+1,3):
        t = min(1,max(0,(f-TREFFER)/55))
        kopf.rotation_euler = (-.2+.34*t,0,-.57+1.05*min(1,max(0,(f-FALLSTART)/FPS))+.47*math.sin(4*math.pi*t)*math.sin(math.pi*t))
        schluessel(kopf,f,"rotation_euler")


def koerper(obj, passiv=False):
    bpy.context.view_layer.objects.active = obj
    bpy.ops.rigidbody.object_add(type="PASSIVE" if passiv else "ACTIVE")
    rb = obj.rigid_body
    rb.collision_shape = "CONVEX_HULL"
    rb.use_margin = True
    rb.collision_margin = .00035
    rb.friction = .76
    rb.restitution = .065
    return rb


def kontaktprobe(baum, bauteile):
    """Schnitt zwischen der starren Fichte und den noch unbeschädigten Bauteilen."""
    punkte, flaechen = [], []
    for teil in bauteile:
        offset = len(punkte)
        punkte.extend(v.co for v in teil.data.vertices)
        flaechen.extend([offset+i for i in p.vertices] for p in teil.data.polygons)
    fest = BVHTree.FromPolygons(punkte, flaechen)
    umriss = [f.vertices[:] for f in baum.data.polygons]

    def beruehrt(wurzel, winkel):
        drehung = Matrix.Rotation(winkel, 3, 'X')
        baumpunkte = [wurzel + drehung @ v.co for v in baum.data.vertices]
        return bool(fest.overlap(BVHTree.FromPolygons(baumpunkte, umriss)))

    return beruehrt


def aststaub(baum, ringe, winkelspur, stauchungen, abloesung):
    """Beim Zusammendrücken tritt Staub entlang der beiden Kronenränder aus."""
    staub = bpy.data.materials.new("Aststaub")
    staub.use_nodes = True
    staub.surface_render_method = "BLENDED"
    shader = staub.node_tree.nodes["Principled BSDF"].inputs
    shader["Base Color"].default_value = (.78, .57, .34, 1)
    shader["Alpha"].default_value = .14
    shader["Roughness"].default_value = 1
    mesh = bpy.data.meshes.new("Aststaub")
    mesh.materials.append(staub)
    bm = bmesh.new()
    # Überlappende, zum Astende dünner werdende Schwaden auf der lokalen Y-Achse.
    for x, y, z, r in [(0,-.38,0,.81), (.26,-.21,.18,1), (-.2,-.04,.46,.74),
                       (.13,.10,.08,.91), (-.19,.28,.31,.71), (.06,.44,.03,.53),
                       (.54,-.27,1.05,.35), (-.3,.12,1.27,.26)]:
        form = Matrix.Translation((x,y,z)) @ Matrix.Diagonal((1,.25,1,1))
        bmesh.ops.create_icosphere(bm, subdivisions=1, radius=r, matrix=form)
    bm.to_mesh(mesh)
    bm.free()
    formen = baum.data.shape_keys.key_blocks
    basis = formen[0].data
    spitze = max(v.co.z for v in basis)
    for seite in (-1, 1):
        rand = [max(ring, key=lambda j: seite*basis[j].co.x) for _,ring in ringe]

        def astpunkt(i, f):
            if i == len(rand):
                return Vector((0,0,spitze))
            j = rand[i]
            return basis[j].co.lerp(formen[i+1].data[j].co, stauchungen[i][f])

        for i, spur in enumerate(stauchungen):
            start = next(f for f, wert in enumerate(spur) if wert > 0)
            wolke = objekt(f"Aststaub_{i+1}_{'L' if seite < 0 else 'R'}", mesh)
            wolke.rotation_mode = "QUATERNION"
            dauer = 30 - 2*i + seite
            for f in range(dauer+1):
                t = f/dauer
                weg = 1-(1-t)**2
                # Bis zum Ablösen folgen die Schwaden der fallenden, gestauchten Krone.
                bild = min(start+f, abloesung)
                drehung = Matrix.Rotation(winkelspur[bild], 3, 'X')
                a = drehung @ astpunkt(i, bild)
                b = drehung @ astpunkt(i+1, bild)
                wolke.rotation_quaternion = (b-a).to_track_quat('Y', 'Z')
                wolke.location = baum.location + (a+b)/2 + Vector((seite*.26, -.04, .17))*weg
                # Auch die Länge ausblenden, damit keine dünnen Linien stehen bleiben.
                staerke = impuls(t)
                radius = max(.0001, (.111-.012*i)*staerke)
                laenge = max(.0001, (b-a).length * 1.15 * min(1, 1.7*staerke))
                wolke.scale = (radius, laenge, radius)
                schluessel(wolke, start+f, "location", "rotation_quaternion", "scale")


def simuliere(typ, mitte, fest, teile, nabe=None):
    s = bpy.context.scene
    s.render.fps = FPS
    s.frame_start, s.frame_end = 0, ENDE
    forsthaus = typ == "foerster"
    turm = typ=="windmuehle"
    if not forsthaus:
        lade_vorlage()
    baum = bpy.data.objects["Fichte"]
    wurzel = Vector((mitte.x, mitte.y+(1.04 if turm else .79), baum.location.z))
    # Der erste Kontakt ist die Tangente zwischen Stamm und Dachquerschnitt.
    r = max(-v.co.y for v in baum.data.vertices if v.co.z<.15)
    assert abs(r-wurzel.z) < .00001
    wurzel.y += r
    dach = [v.co for o in teile if o.name.startswith(("Dach","Ziegel")) for v in o.data.vertices]
    if forsthaus:
        # Abstand aus dem aktuellen Dachprofil für rund 45 Grad Fallwinkel.
        wurzel.y = max(p.y + p.z - wurzel.z for p in dach) + math.sqrt(2)*r
    baum.location = wurzel
    def winkel(p):
        dy, dz = wurzel.y-p.y, p.z-wurzel.z
        return math.atan2(dy,dz)-math.asin(r/math.hypot(dy,dz))
    kontakt = min(dach,key=winkel)
    aufprall = winkel(kontakt)
    reichweite = (kontakt-wurzel).length
    # Der zweite Astquirl reicht über die Aufschlagstelle hinaus.
    laenge = max(1.13,reichweite+.12)
    # Beim erneuten Import enthält die Vorlage schon die Stammlänge des Forsthauses.
    lagen = sorted({v.co.z for v in baum.data.vertices if math.hypot(v.co.x, v.co.y) > .15})
    for v in baum.data.vertices:
        if v.co.z>.4:
            v.co.z += laenge-lagen[1]
    ringe = astlagen(baum, laenge)
    # Den Ansatz am Boden so weit zurücksetzen, dass die ausladenden
    # Zweige erst im gemeinsamen Trefferbild auf das Hauptdach treffen.
    dachkontakt = kontaktprobe(baum, [o for o in teile if o.name.startswith(("Dach","Ziegel"))])
    nah, fern = wurzel.y - .01, wurzel.y + 1
    for _ in range(18):
        wurzel.y = (nah+fern)/2
        if dachkontakt(wurzel, aufprall):
            nah = wurzel.y
        else:
            fern = wurzel.y
    wurzel.y = nah
    baum.location = bpy.data.objects["Stumpf"].location = wurzel
    waldarbeiter(wurzel)
    bodenkontakt = TREFFER + (32 if turm else 24)
    winkelspur = [fallwinkel(f, aufprall, bodenkontakt) for f in range(ENDE+1)]
    assert next(f for f,a in enumerate(winkelspur) if dachkontakt(wurzel,a)) == TREFFER
    vordach = [o for o in teile if o.name.startswith("Vordach")]
    if vordach:
        beruehrt = kontaktprobe(baum, vordach)
        treffer_vordach = next(f for f,a in enumerate(winkelspur) if beruehrt(wurzel,a))
        assert treffer_vordach > TREFFER
    # Der Kollisionskörper umfasst dieselben festen Astlagen wie das sichtbare Modell.
    druck = objekt("Fichtendruck", baum.data)
    druck.location = wurzel
    rb = koerper(druck)
    rb.collision_shape = "MESH"
    rb.kinematic = True
    for f,a in enumerate(winkelspur):
        baum.rotation_euler.x = a
        schluessel(baum,f,"rotation_euler")
        # Den Druck vor dem letzten Absenken begrenzen, damit die
        # Bruchstücke zwischen Krone und Boden ausrollen können.
        druck.rotation_euler.x = min(a, math.radians(60))
        schluessel(druck,f,"rotation_euler")
    rb = koerper(fest,True)
    rb.collision_shape = "MESH"
    bpy.ops.mesh.primitive_cube_add(size=1,location=(0,0,-.045))
    grund = bpy.context.object
    grund.scale = (30,30,.09)
    koerper(grund,True).collision_shape = "BOX"
    welt = s.rigidbody_world
    welt.substeps_per_frame = 12
    welt.solver_iterations = 28
    welt.point_cache.frame_start, welt.point_cache.frame_end = 0, ENDE
    # Ein Brettmeter entspricht zwei Metern im Ereignis. Die Geometrie bleibt
    # in den Spielkoordinaten, die Fallbeschleunigung wird entsprechend umgerechnet.
    s.gravity.z = -9.81/2
    for obj in teile:
        rad = obj.name=="Mühlenrad"
        zentrum = nabe if rad else sum((v.co for v in obj.data.vertices),Vector())/len(obj.data.vertices)
        obj.data.transform(Matrix.Translation(-zentrum))
        obj.location = zentrum
        obj.rotation_mode = "QUATERNION"
        rb = koerper(obj)
        rb.mass = 3.2 if rad else 1.7 if obj.name.startswith("Eckstamm") else .23 if obj.name.startswith("Ziegel") else .68
        if obj.name.startswith("Theke"):
            rb.mass = 3.5
        if obj.name.startswith("Vordach"):
            # Beide Hälften sollen seitlich vom Stamm abgleiten.
            rb.friction = .45
        rb.linear_damping, rb.angular_damping = .955, .73
        # Schlanke Kollisionshüllen lassen die ineinandergesteckten Enden aus
        # den Eckverbindungen gleiten, ohne einen künstlichen Sprengimpuls.
        obj.scale = (.82,)*3 if not rad else (.92,)*3
        zeit = TREFFER if obj.name.startswith(("Ziegel","Dach")) else TREFFER+2
        if typ == "baecker" and obj.name.startswith(("Vordach","Stütze","Blende","Theke","Tischplatte","Brot")):
            zeit = treffer_vordach
            # Das kurze Vordach wird von den äußeren Ästen erfasst.
            # Die Kollisionshüllen müssen bis zu den Brettenden reichen.
            obj.scale = (1,)*3
        if rad:
            for f in range(0,zeit,2):
                obj.rotation_quaternion = Euler((0,math.tau*f/(6*FPS),0)).to_quaternion()
                schluessel(obj,f,"rotation_quaternion")
        rb.kinematic = True
        rb.keyframe_insert("kinematic",frame=zeit-1)
        rb.kinematic = False
        rb.keyframe_insert("kinematic",frame=zeit)
    spuren = {o:[] for o in teile}
    for f in range(ENDE+1):
        s.frame_set(f)
        for o in teile:
            spuren[o].append(o.matrix_world.copy())
    bpy.ops.rigidbody.world_remove()
    for o in (druck,grund):
        bpy.data.objects.remove(o,do_unlink=True)
    stauchungen = stauche_krone(baum, ringe, winkelspur)
    aststaub(baum, ringe, winkelspur, stauchungen, bodenkontakt)
    for obj, spur in spuren.items():
        obj.animation_data_clear()
        obj.scale = (1,1,1)
        alt = None
        for f, matrix in enumerate(spur):
            q = matrix.to_quaternion()
            if alt and q.dot(alt)<0:
                q.negate()
            alt = q
            obj.rotation_quaternion = q
            obj.location = matrix.translation
            # Die sichtbaren Außenkanten dürfen nie durch das Gelände ragen.
            obj.location.z = max(obj.location.z,-min((q@v.co).z for v in obj.data.vertices))
            schluessel(obj,f,"location","rotation_quaternion")
    s.frame_set(0)
    ziele = [spur for o,spur in spuren.items() if o.name.startswith(("Dach","Ziegel"))]
    fall = [spur[0].translation.z-spur[-1].translation.z for spur in ziele]
    streuung = max((m.translation-mats[0].translation).length for mats in spuren.values() for m in mats)
    print("STURZ",typ, len(teile), "Dachfall", sum(fall)/len(fall), "Streuung",streuung,flush=True)
    assert min(min(m.translation.z for m in spur) for spur in spuren.values())>-.03
    assert sum(fall)>.12*len(fall) and streuung<3
    assert all((spur[0].translation-spur[TREFFER-1].translation).length<.001 for spur in ziele)
    if vordach:
        for obj, spur in spuren.items():
            if obj.name.startswith("Vordach"):
                print(obj.name, treffer_vordach, spur[0].translation, spur[-1].translation)
                assert (spur[0].translation-spur[treffer_vordach-1].translation).length < .001
                assert spur[0].translation.z-spur[-1].translation.z > .1
    ZIEL.mkdir(parents=True, exist_ok=True)
    datei = "forstunfall.glb" if forsthaus else f"forstunfall_{typ}.glb"
    bpy.ops.export_scene.gltf(filepath=str(ZIEL/datei),export_format="GLB",
        export_animation_mode="SCENE",export_anim_scene_split_object=False,export_frame_range=True,
        export_force_sampling=True,export_optimize_animation_size=True,export_texcoords=False,
        export_try_sparse_sk=False)


if __name__=="__main__":
    for typ in (sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else TYPEN):
        assert typ in TYPEN
        bpy.ops.wm.read_factory_settings(use_empty=True)
        simuliere(typ, *bausatz(typ))
