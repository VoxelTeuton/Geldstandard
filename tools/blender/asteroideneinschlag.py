"""blender -b --factory-startup -noaudio --python-exit-code 1 -P tools/blender/asteroideneinschlag.py

Optional Betriebe nach -- angeben. Krater und Auswurf sind für alle Häuser gleich.
Der Meteorit gehört zum jeweiligen Einsturz, da seine Auflage vom Bruchbild abhängt.
"""
import json
import sys
from math import cos, sin, pi, tau
from pathlib import Path
from random import Random

import bmesh
import bpy
from mathutils import Euler, Matrix, Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, str(Path(__file__).resolve().parent))
import baumsturz
from ereignisdetails import anteil, dunst, kiste, mass
from gebaeudesturz import BETRIEBE, ENDE, bauteile
from naturgefahren import Netz, bild, speichern, start

TREFFER = 42
MITTE = (0, 0, 0)


def krater():
    """Unregelmäßiger Wall mit steiler, angesengter Innenseite und flachem Auswurf."""
    m = Netz()
    rng = Random(134)
    n = 48
    mitte = m.punkt((0, 0, .006))
    ringe = []
    for i in range(n):
        a = tau*i/n
        r = 1+.034*sin(5*a)+.019*sin(11*a)+rng.uniform(-.022,.022)
        h = .245+.031*sin(4*a)+rng.uniform(-.061,.061)
        profil = [(.40,.009),(.51,.034),(.594,h*rng.uniform(.39,.66)),(.675,h),(.731,h*.87),
                  (.812,h*rng.uniform(.25,.51)),(.914,h*.085),(rng.uniform(.941,1.05),0)]
        ringe.append([m.punkt((r*x*cos(a), r*x*sin(a), z)) for x,z in profil])
    for i, b in enumerate(ringe):
        a = ringe[i-1]
        m.flaeche("30232A",mitte,a[0],b[0])
        # Helle Bruchkante über der angeschmolzenen Innenwand.
        seite = ("30232A","473132","75483A","D99A64","A76940","714532","46302E")
        for j,ton in enumerate(seite):
            farbe = rng.choice((ton,ton,seite[max(0,j-1)]))
            m.flaeche(farbe,a[j],a[j+1],b[j+1])
            m.flaeche(ton,a[j],b[j+1],b[j])
        if rng.random()<.36:
            x,y,z = m.punkte[a[3]]
            m.koerper((x,y,z),(.064,.046,rng.uniform(.023,.097)),rng.choice(seite[2:5]))
        if rng.random()<.3:
            # Auslaufende Bruchlinien an der Außenseite des Walls.
            x,y,z = m.punkte[a[-1]]
            ende = m.punkt((x*1.14,y*1.14,.001))
            m.flaeche("30232A",a[5],ende,b[6])
            m.flaeche("30232A",a[5],b[6],b[5])
            for j in range(3):
                r = rng.uniform(.015,.056)
                m.koerper((x+.05*sin(i+j),y+.08*cos(i+j),r*.32),(r*1.18,r,r*.79),rng.choice(seite[1:5]))
    return m.objekt("Kraterwall")


def schutt():
    """Unter den losen Bauteilen liegen die zerborstenen Fundamente."""
    m = Netz()
    rng = Random(167)
    for i in range(55):
        a = 2.4*i
        r = .415*(i/55)**.5
        x,y = r*cos(a),r*sin(a)
        z = .084-.119*r+rng.uniform(-.018,.012)
        ton = rng.choice(("796758","D6BCA3","A5442C","99745D","D27548"))
        start = len(m.punkte)
        kiste(m,MITTE,(rng.uniform(.094,.16),.078,.06),ton)
        d = Euler((rng.uniform(-.6,.6),rng.uniform(-.4,.4),a*3)).to_matrix()
        for j in range(start,len(m.punkte)):
            m.punkte[j] = Vector((x,y,z))+d @ Vector(m.punkte[j])
    return m.objekt("Bauschutt")


def meteorit():
    """Eisenkruste mit Vertiefungen und verzweigten Glutfugen entlang der Bruchkanten."""
    rng = Random(81)
    m = Netz()
    bm = bmesh.new()
    bmesh.ops.create_icosphere(bm,subdivisions=2,radius=1)
    bm.verts.index_update()
    for v in bm.verts:
        x,y,z = v.co
        m.punkt(Vector((.236*x,.212*y,.204*z))*rng.uniform(.89,1.11))
    for f in bm.faces:
        a,b,c = (v.index for v in f.verts)
        ton = rng.choice(("22212C","353646","434453","242532","545565"))
        if rng.random()<.14:
            p = (m.punkte[a]+m.punkte[b]+m.punkte[c])/3
            mitte = m.punkt(.86*p)
            for u,v in ((a,b),(b,c),(c,a)):
                m.flaeche("171622",u,v,mitte)
        else:
            m.flaeche(ton,a,b,c)
    # Kurze, unterschiedlich breite Risse. Die Kruste bleibt zwischen ihnen sichtbar.
    for e in bm.edges:
        a,b = (m.punkte[v.index] for v in e.verts)
        if rng.random()>.29:
            continue
        p = (a+b)*.508 + a.cross(b).normalized()*rng.uniform(-.008,.008)
        r = rng.uniform(.003,.008)
        m.stab(a*1.003,p,.002,r,"FF360C",4)
        m.stab(p,b*1.003,r,.001,"FF820F",4)
    bm.free()
    return m.objekt("Meteorit")


def flug(f):
    t = TREFFER-f
    return Vector((-.059*t,.006*t,.30+.079*t-.00042*t*t))


def schweif():
    # Mehrere ineinanderliegende Flammenzungen zeigen entgegen der Flugrichtung.
    m = Netz()
    rng = Random(77)
    for i in range(15):
        a = 2.4*i
        r = .14 if i else 0
        x,y = r*cos(a),r*sin(a)
        h = rng.uniform(.55,1.18) if i else 1.48
        ringe = []
        for z,breite in ((.09,.051),(.26,.084),(.52,.05),(1,.002)):
            ringe.append([m.punkt((x*(1-z)+breite*cos(tau*j/6),y*(1-z)+breite*sin(tau*j/6),h*z))
                          for j in range(6)])
        m.mantel(ringe,["FFF6AE","FFE851","FF820F" if i%3 else "FF360C"])
    o = m.objekt("Feuerschweif")
    for f in range(TREFFER+3):
        p = flug(f)
        d = (flug(f-1)-p).to_track_quat("Z","Y")
        bild(o,f,p,mass((1+.068*sin(1.7*f))*(1-anteil(f,TREFFER-4,6))),d.to_euler())
    for i in range(8):
        f = 13+3*i
        dunst("Rauchspur",flug(f),(-.08,.04,.18),.18,f,22,"65524D",.28)


def auswurf():
    rng = Random(27)
    for i in range(12):
        a = tau*i/12
        x,y = cos(a),sin(a)
        dunst("Einschlagstaub",(.19*x,.19*y,.12),(.72*x,.72*y,rng.uniform(.29,.64)),
              rng.uniform(.18,.31),TREFFER-2+i%4,rng.randrange(26,45),"AB8261",.43)
        m = Netz()
        for j in range(6):
            r = rng.uniform(.014,.053)
            m.koerper((rng.uniform(-.14,.14),rng.uniform(-.11,.11),rng.uniform(-.18,.18)),
                      (r,r*.75,r*1.42),("FF820F","39292A","865440")[j%3])
        o = m.objekt("Auswurf")
        dauer = rng.randrange(19,34)
        ende = rng.uniform(.84,1.37)
        for j in range(dauer+1):
            t = j/dauer
            r = .21+ende*t
            z = .18*(1-t)+.5*8*(dauer/30)**2*t*(1-t)
            bild(o,TREFFER-3+i%4+j,(x*r,y*r,z),mass(min(t*5,1,(1-t)*4)),(a,4*t,7*t))
    m = Netz()
    m.koerper(MITTE,(.58,.58,.41),"FFF6AE")
    for i in range(15):
        a = tau*i/15
        m.stab(MITTE,(.85*cos(a),.85*sin(a),rng.uniform(.04,.86)),.12,.001,"FFE851",5)
    o = m.objekt("Aufblitzen")
    for f in range(9):
        bild(o,TREFFER-5+f,(0,0,.24),mass(sin(f*pi/8)))


def umgebung():
    start()
    for o in (krater(),schutt()):
        for f in range(15):
            r = 1-(1-anteil(f,0,10))**2
            bild(o,TREFFER-3+f,MITTE,(max(r,.0001),)*2+(max(.0001,r+.14*sin(pi*f/14)),))
    schweif()
    auswurf()
    speichern("krater")


def bruchstuecke(o):
    """Lange Träger, Dächer und Tanks an einer schrägen Bruchfläche trennen."""
    achse = max(range(3),key=lambda i:o.dimensions[i])
    if o.dimensions[achse]<.49:
        return [o]
    normal = Vector((.064,-.12,.09))
    normal[achse] = 1
    mitte = sum((Vector(v) for v in o.bound_box),Vector())/8
    teile = [o,o.copy()]
    teile[1].data = o.data.copy()
    bpy.context.scene.collection.objects.link(teile[1])
    for i,teil in enumerate(teile):
        bm = bmesh.new()
        bm.from_mesh(teil.data)
        schnitt = bmesh.ops.bisect_plane(bm,geom=[*bm.verts,*bm.edges,*bm.faces],
            plane_co=mitte,plane_no=normal,clear_inner=i==0,clear_outer=i==1)
        kanten = [e for e in schnitt["geom_cut"] if isinstance(e,bmesh.types.BMEdge) and e.is_boundary]
        bmesh.ops.holes_fill(bm,edges=kanten)
        bm.to_mesh(teil.data)
        bm.free()
    return teile


def impuls(o, rng):
    """Der Stoß läuft vom Dach zum Fundament und radial nach außen."""
    p = sum((v.co for v in o.data.vertices),Vector())/len(o.data.vertices)
    o.data.transform(Matrix.Translation(-p))
    o.rotation_mode = "QUATERNION"
    rb = baumsturz.koerper(o)
    rb.mass = max(.14,o.dimensions.length**2*2)
    rb.linear_damping,rb.angular_damping = .964,.79
    o.scale = (.82,)*3
    r = p.xy.length
    a = rng.uniform(0,tau)
    richtung = Vector((p.x+.12*cos(a),p.y+.12*sin(a),0)).normalized()
    schub = richtung*rng.uniform(.019,.066)
    schub.z = rng.uniform(.035,.117) if r>.23 and rb.mass<.24 else -.19*p.z
    drehung = Vector(tuple(rng.uniform(-.27,.27) for _ in range(3)))
    beginn = TREFFER + round(5*r-12*p.z)
    for i in range(4):
        o.location = p + schub*(i/3)
        o.rotation_quaternion = Euler(drehung*(i/3)).to_quaternion()
        baumsturz.schluessel(o,beginn+i,"location","rotation_quaternion")
    rb.kinematic = True
    rb.keyframe_insert("kinematic",frame=beginn+3)
    rb.kinematic = False
    rb.keyframe_insert("kinematic",frame=beginn+4)


def einsturz(typ, teile, boden):
    szene = bpy.context.scene
    for o in boden:
        baumsturz.koerper(o,True).collision_shape = "MESH"
    # Hinter dem Wall landen ausgeworfene Splitter wieder auf der Karte.
    bpy.ops.mesh.primitive_cube_add(size=1,location=(0,0,-.05))
    ebene = bpy.context.object
    ebene.scale = (16,16,.10)
    baumsturz.koerper(ebene,True).collision_shape = "BOX"
    welt = szene.rigidbody_world
    welt.substeps_per_frame = 5
    welt.solver_iterations = 24
    welt.point_cache.frame_start,welt.point_cache.frame_end = 0,ENDE
    szene.gravity.z = -7.5
    rng = Random(typ)
    for o in teile:
        impuls(o,rng)
    spuren = {o:[] for o in teile}
    for f in range(ENDE+1):
        szene.frame_set(f)
        for o in teile:
            spuren[o].append(o.matrix_world.copy())
    bpy.ops.rigidbody.world_remove()
    bpy.data.objects.remove(ebene,do_unlink=True)
    for o,spur in spuren.items():
        o.animation_data_clear()
        o.scale = (1,1,1)
        alt = None
        for f,matrix in enumerate(spur):
            q = matrix.to_quaternion()
            if alt and q.dot(alt)<0:
                q.negate()
            alt = q
            o.rotation_quaternion = q
            o.location = matrix.translation
            o.location.z = max(o.location.z,-min((q @ v.co).z for v in o.data.vertices))
            baumsturz.schluessel(o,f,"location","rotation_quaternion")
    szene.frame_set(ENDE)


def oberflaeche(objekte):
    punkte, flaechen = [], []
    for o in objekte:
        n = len(punkte)
        punkte.extend(o.matrix_world @ v.co for v in o.data.vertices)
        flaechen.extend([n+i for i in f.vertices] for f in o.data.polygons)
    return BVHTree.FromPolygons(punkte,flaechen)


def auflage(stein, teile):
    """Höchster Kontakt der beiden Oberflächen im Fußabdruck des Meteoriten."""
    bpy.context.view_layer.update()
    unten = oberflaeche([stein])
    oben = oberflaeche(teile)
    hoehe = 0
    for i in range(-30,31):
        for j in range(-30,31):
            x,y = i*.008,j*.008
            fuss = unten.ray_cast((x,y,-1),(0,0,1))[0]
            if fuss is not None:
                p = oben.ray_cast((x,y,2),(0,0,-1))[0]
                if p is not None:
                    hoehe = max(hoehe,p.z-fuss.z)
    return hoehe


def landung(o, hoehe):
    # Auf dem Geröll federt der Stein kurz zurück und rollt in seine Endlage.
    for f in range(ENDE+1):
        if f<=TREFFER:
            p = flug(f)
            p.z += (hoehe-.30)*anteil(f,TREFFER-4,4)**2
            winkel = (f-TREFFER)*.076-.46
        else:
            t = anteil(f,TREFFER,12)
            u = anteil(f,TREFFER+12,6)
            p = (.041*t*t,0,hoehe+.362*t*(1-t)+.073*u*(1-u))
            winkel = -.46*(1-t)**2+.07*sin(pi*u)
        bild(o,f,p,mass(1),(winkel*.46,winkel,0))


def einschlag(typ):
    start()
    fest,teile = bauteile(typ)
    bpy.context.view_layer.update()
    breite = max(abs(v.co.x) for o in fest+teile for v in o.data.vertices)*2
    for o in fest+teile:
        o.data.transform(Matrix.Scale(1.04/breite,4))
    bpy.context.view_layer.update()
    teile = [teil for o in teile for teil in bruchstuecke(o)]
    # Fundamente, Stollen und die unmittelbare Umgebung brechen unter dem Wall weg.
    for o in fest:
        bild(o,TREFFER-3,MITTE,mass(1))
        bild(o,TREFFER+4,(0,0,-.08),mass(0))
    boden = [krater(),schutt()]
    einsturz(typ,teile,boden)
    stein = meteorit()
    stein.location.x = .041
    hoehe = auflage(stein,teile+[boden[1]])
    print("AUFLAGE",typ,len(teile),round(hoehe,4),flush=True)
    assert .20<hoehe<.85, typ
    landung(stein,hoehe)
    for o in boden:
        bpy.data.objects.remove(o,do_unlink=True)
    bpy.context.scene.frame_set(0)
    bpy.ops.export_scene.gltf(filepath=str(baumsturz.ZIEL / ("asteroideneinschlag_"+typ+".glb")),
        export_format="GLB",export_animation_mode="SCENE",export_anim_scene_split_object=False,
        export_frame_range=True,export_force_sampling=True,export_frame_step=2,
        export_optimize_animation_size=True,export_texcoords=False)


def brettkrater():
    """Statisches Brettmodell. Balken und Mauerreste bleiben auch von oben lesbar."""
    start()
    wall = krater()
    grund = schutt()
    m = Netz()
    for i in range(3):
        for j in range(3-i):
            kiste(m,(-.31+.154*j+.077*(i%2),.27,.086+.082*i),(.15,.102,.079),"B84D30")
    for a,b in [((-.48,-.10,.046),(-.28,.32,.38)),((-.33,.26,.31),(.26,-.32,.092)),
                ((-.40,-.31,.082),(.38,.09,.13)),((.49,.08,.094),(.12,.38,.16))]:
        m.stab(a,b,.061,.044,"CE8B4F",4)
    reste = m.objekt("Gebäudereste")
    stein = meteorit()
    stein.location.x = .041
    stein.location.z = auflage(stein,[grund,reste])
    bpy.context.view_layer.objects.active = wall
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.join()
    # Der Ursprung des Brettmodells ist der Bodenmittelpunkt.
    for v in wall.data.vertices:
        v.co.z = max(0,v.co.z)
    wall.data.update()
    bpy.context.view_layer.update()
    datei = "glb/meteoritenkrater.glb"
    bpy.ops.export_scene.gltf(filepath=str(baumsturz.ROOT/"assets/3d/spielbrett"/datei),export_format="GLB",
                              export_animations=False,export_texcoords=False)
    return dict(id="METEORITENKRATER",file=datei,dimensions_blender=list(wall.dimensions),
                triangles=sum(len(p.vertices)-2 for p in wall.data.polygons))


if __name__=="__main__":
    eintrag = brettkrater()
    pfad = baumsturz.ROOT/"assets/3d/spielbrett/kapitel_manifest.json"
    assets = {a["id"]:a for a in json.loads(pfad.read_text())["assets"]}
    assets[eintrag["id"]] = eintrag
    pfad.write_text(json.dumps({"assets":list(assets.values())},indent=2)+"\n")
    umgebung()
    for typ in (sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else BETRIEBE):
        assert typ in BETRIEBE
        einschlag(typ)
