"""Drehbare Dioramen. blender -b --factory-startup -noaudio -P tools/blender/naturgefahren.py

Blender-Z ist die Höhe. Die Betriebe setzt die App aus dem Schadensbericht ein.
Pro Bewegung entsteht ein Knoten, der Rest eines Schauplatzes ist ein einziges Netz.
"""
from math import cos, sin, tau, pi
from pathlib import Path
from random import Random

import bpy
import bmesh
from mathutils import Vector

ziel = Path(__file__).resolve().parents[2] / "apps/android/src/main/assets/ereignisse"
ziel.mkdir(parents=True, exist_ok=True)
zufall = Random(53)
u = zufall.uniform
palette = {}
glut = {"FF360C": .8, "FF820F": 1.1, "FFE851": 1.35, "FFF6AE": 1.4}


def start():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    palette.clear()
    szene = bpy.context.scene
    szene.render.fps = 30
    szene.frame_start, szene.frame_end = 0, 120


def speichern(name):
    bpy.context.scene.frame_set(0)
    bpy.ops.export_scene.gltf(filepath=str(ziel / (name + ".glb")), export_format="GLB",
        export_animation_mode="SCENE", export_anim_scene_split_object=False, export_frame_range=True,
        export_force_sampling=True, export_optimize_animation_size=True, export_texcoords=False)


def material(ton):
    if ton not in palette:
        m = bpy.data.materials.new(ton)
        m.use_nodes = True
        shader = m.node_tree.nodes.get("Principled BSDF").inputs
        farbe = [pow(v / 255, 2.2) for v in bytes.fromhex(ton)] + [1]
        shader["Base Color"].default_value = farbe
        shader["Roughness"].default_value = .83
        if ton in glut:
            shader["Emission Color"].default_value = farbe
            shader["Emission Strength"].default_value = glut[ton]
        palette[ton] = m
    return palette[ton]


kugel = bmesh.new()
bmesh.ops.create_icosphere(kugel, subdivisions=1, radius=1)
kugel.verts.index_update()


class Netz:
    def __init__(self):
        self.punkte, self.flaechen, self.farben = [], [], []

    def punkt(self, p):
        self.punkte.append(p)
        return len(self.punkte)-1

    def flaeche(self, ton, *indizes):
        self.flaechen.append(indizes)
        self.farben.append(ton)

    def koerper(self, p, mass, ton):
        x, y, z = p
        a, b, c = mass
        n = len(self.punkte)
        for v in kugel.verts:
            self.punkt((x+a*v.co.x, y+b*v.co.y, z+c*v.co.z))
        for f in kugel.faces:
            self.flaeche(ton, *(n+v.index for v in f.verts))

    def mantel(self, ringe, farben):
        # Geschlossene, übereinander liegende Querschnitte, von unten nach oben.
        n = len(ringe[0])
        self.flaeche(farben[0], *reversed(ringe[0]))
        for oben, unten, ton in zip(ringe[1:], ringe, farben):
            for i in range(n):
                self.flaeche(ton, unten[i-1], unten[i], oben[i], oben[i-1])
        self.flaeche(farben[-1], *ringe[-1])

    def stab(self, a, b, r, s, ton, n=8):
        d = (Vector(b)-Vector(a)).to_track_quat("Z", "Y")
        kreis = [d @ Vector((cos(tau*i/n), sin(tau*i/n), 0)) for i in range(n)]
        self.mantel([[self.punkt(Vector(p)+v*radius) for v in kreis] for p, radius in ((a,r),(b,s))], [ton])

    def objekt(self, name):
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata(self.punkte, [], self.flaechen)
        toene = list(dict.fromkeys(self.farben))
        for ton in toene:
            mesh.materials.append(material(ton))
        for f, ton in zip(mesh.polygons, self.farben):
            f.material_index = toene.index(ton)
        mesh.update()
        o = bpy.data.objects.new(name, mesh)
        bpy.context.scene.collection.objects.link(o)
        return o


def bild(o, frame, ort, mass, winkel=None):
    o.location = ort
    o.scale = mass
    o.keyframe_insert(data_path="location", frame=frame)
    o.keyframe_insert(data_path="scale", frame=frame)
    if winkel is not None:
        o.rotation_euler = winkel
        o.keyframe_insert(data_path="rotation_euler", frame=frame)


def fichte(m, x, y, h, kahl=False):
    m.stab((x,y,0), (x,y,h*.93), .05*h, .014*h, "503222")
    for j, ton in enumerate(("154737", "276534", "40883D", "70AA45")):
        z = h*(.19+j*.155)
        if kahl:
            d = j*2.7
            m.stab((x,y,z), (x+.24*h*cos(d),y+.24*h*sin(d),z+.14*h), .028*h, .008, "39251E")
        else:
            m.stab((x,y,z), (x,y,z+.36*h), h*(.219-.027*j), .012, ton, 9)


def boden(m, x, y):
    r = u(.07,.22)
    if zufall.random()<.54:
        m.koerper((x,y,.02), (r,r*.7,r*.56), zufall.choice(("807568","B69C77","76655A")))
    else:
        for i in range(4):
            m.stab((x,y,0), (x+u(-r,r),y+u(-r,r),u(.06,.22)), .034,.002,
                   zufall.choice(("EEE073","889C37","608542")), 5)


def flamme(m, x, y, h, r):
    # Die heiße Basis bleibt auch auf der Rückseite sichtbar.
    profil = ((0,.69,0),(.21,1,-.08),(.44,.8,.24),(.68,.46,.12),(.85,.26,.45),(1,.015,.83))
    m.mantel([[m.punkt((x+r*(versatz+breite*cos(tau*i/7)),y+r*breite*sin(tau*i/7),h*z))
               for i in range(7)] for z,breite,versatz in profil],
             ["FFE851","FF820F","FF820F","FF360C","FF360C"])
    for seite in (-1,1):
        m.koerper((x,y+seite*.72*r,h*.21), (.57*r,.39*r,h*.22), "FFE851")
        m.stab((x,y+seite*.89*r,h*.22), (x+.48*r,y+seite*.78*r,h*.5),.39*r,.004,"FFE851",6)


def band(m, profil, farben, seite, ton):
    # Querschnitte mit leicht versetzten Rändern ergeben eine durchgehende Wasserfläche.
    alt = None
    for i in range(25):
        t = i/12-1
        reihe = [m.punkt(seite(x,z,t)) for x,z in profil]
        if alt is None:
            m.flaeche(ton,*reversed(reihe))
        else:
            for j, farbe in enumerate(farben):
                m.flaeche(farbe, alt[j-1],alt[j],reihe[j],reihe[j-1])
        alt = reihe
    m.flaeche(ton,*alt)


def strand():
    m = Netz()

    def rand(x,z,t):
        x += .12*sin(7*t)+.06*sin(17*t) if abs(x)<1 else -.26*x*abs(t)**5
        return x, t*(2.14+.09*cos(x)), z

    band(m,[(-3.74,-.37),(-3.74,-.13),(-2.56,-.11),(-1.5,-.1),(-.74,-.09),(-.56,-.087),
            (-.13,0),(2.47,0),(3.68,.016),(3.73,-.14),(3.65,-.37)],
         ["744926","135087","146DAD","168AB8","20B9C9","9CEFE5","E7BF75","F6D38A","98AE43","8D7539","8E5C32"],
         rand,"987247")
    for x,y,h in ((2.67,1.14,1.34),(2.13,1.72,.92),(3.23,.56,1.82),(3.29,-.16,1.12)):
        fichte(m,x,y,h)
    for i in range(53):
        x,y = u(.14,3.55),u(-1.92,1.92)
        if x>2.42 or abs(y)>1.42:
            boden(m,min(x,3.54-.93*(abs(y)/2.05)**5),y)
    for i in range(32):
        x,y = u(-3.33,-.91),u(-1.95,1.95)
        m.koerper((x,y,-.101),(u(.05,.13),u(.12,.37),u(.018,.056)),
                   zufall.choice(("81D8EA","58BEDD","439ECF")))
    for i in range(45):
        y = u(-2,2)
        m.koerper((-.68+.12*sin(3.2*y)+u(-.12,.08),y,-.08),(.092,.135,u(.03,.092)),"D3F9F9")
    m.objekt("Küstenstreifen")


def welle():
    m = Netz()

    def kamm(x,z,t):
        return x+.17*sin(5*t)-.26*t*t, 1.96*t, z*(1-.22*t*t-.21*t**6+.052*sin(16*t))

    # Die Lippe rollt sich vor der steilen, konkaven Wellenwand nach unten ein.
    band(m,[(-1.6,0),(-1.19,.32),(-.85,1.27),(-.66,2.07),(-.32,2.54),(.09,2.65),
            (.55,2.43),(.84,1.92),(.5,2.09),(.22,1.85),(.16,1.36),(.29,.82),(.62,.27),(1.31,0)],
         ["0669A2","0A6BA8","0B83C3","10A1CE","57D1DF","C4F6F7","F7FFFF","D7FBFF","81E6E6",
          "2AC4D7","0B96C1","097CBB","0D8DC7","4BCCDB"], kamm,"188FC4")
    for i in range(130):
        t = u(-.975,.975)
        x,z = zufall.choice(((.77,2.02),(.58,2.33),(.18,2.59),(-.15,2.55),(.78,.19)))
        r = u(.065,.195)
        m.koerper(kamm(x+u(-.09,.09),z+u(-.085,.085),t),(r,r*1.38,r*.89),
                   zufall.choice(("FAFFFF","CAF5F9","9AE8FA")))
    for i in range(24):
        t = u(-.88,.88)
        m.koerper(kamm(.18,1.35,t),(.054,u(.01,.033),u(.15,.39)),"29CBE2")
    for seite in (-1,1):
        for i in range(27):
            r = u(.076,.19)
            x = u(-.14,.64)
            t = seite*u(.85,.99)
            m.koerper(kamm(x,2.52-.82*x+u(-.14,.14),t),(r,r,r*1.3),
                       zufall.choice(("FAFFFF","CAF5F9","9AE8FA")))
    o = m.objekt("Brecher")
    # Vom offenen Meer über den Betrieb, dann bricht der Kamm vor dem Rücklauf zusammen.
    for f,x,breite,hoehe in ((0,-2.36,.63,.03),(17,-2.02,.86,.54),(34,-1.47,1,.97),(45,-.76,1,1),
                             (57,.22,1,.92),(66,1.05,1.12,.75),(74,1.75,1.03,.31),(85,1.92,.94,.096),
                             (98,1.16,.83,.048),(110,-.68,.78,.024),(120,-2.36,.63,.03)):
        bild(o,f,(x,0,-.106),(breite,.89,hoehe))


def auslauf():
    m = Netz()
    m.koerper((.49,0,0),(.51,2.06,.1),"26B8D3")
    for i in range(56):
        y = u(-1.84,1.84)
        x = .87+.08*sin(y*5)-.08*y*y
        m.koerper((x,y,.04),(u(.043,.115),u(.14,.29),u(.07,.18)),
                   zufall.choice(("65D8E9","B6F0F6","F7FFFF")))
    o = m.objekt("Auflauf und Rückstrom")
    for f,r,h in ((0,.12,.38),(41,.18,.52),(60,1.69,1.24),(77,4.52,1.72),(88,4.55,1.01),
                  (101,2.65,.78),(115,.25,.45),(120,.12,.38)):
        bild(o,f,(-.85,0,-.115+.084*h),(r,1,h))
    for i in range(10):
        m = Netz()
        for j in range(7):
            r = u(.03,.106)
            m.koerper((u(-.45,.45),u(-.39,.39),u(-.25,.25)),(r,r,r*1.45),
                       zufall.choice(("F3FFFF","9CEBFA","55CBEE")))
        o = m.objekt("Gischt")
        beginn = 40+3*i
        y = u(-1.32,1.32)
        h = u(.62,1.24)
        for f in range(beginn,beginn+23):
            t = (f-beginn)/22
            r = .001+sin(pi*t)**.53
            bild(o,f,(-.62+.086*i+1.49*t,y*(1+.19*t),1.85*(1-t)+4*h*t*(1-t)),(r,r,r))


def brechergischt():
    """Nur abgelöste Tropfen. Wellenkörper, Schaum und Rückstrom entstehen in flut.mat."""
    start()

    def rampe(a, b, f):
        t = min(1, max(0, (f-a)/(b-a)))
        return t*t*(3-2*t)

    for i in range(24):
        m = Netz()
        for j in range(5):
            r = u(.009, .029)
            m.koerper((u(-.061,.061),u(-.096,.096),u(-.048,.048)),(r,r,1.32*r),
                       zufall.choice(("F3FFFF","DDF9FF","A5E8F2")))
        o = m.objekt("Kammgischt")
        f = 36 + round(30*i/23)
        t = tau*f/120
        z = u(-.87,.87)
        quer = z + .045*sin(5*z+t)
        breite = 1-rampe(.28,1.86,abs(quer))
        # Die Lippe läuft wie im Shader in Richtung +X. Blender-Y entspricht -Z.
        x = -1.52+f*(.0165+.000218*f)-.115*quer**2+.043*sin(4.3*z+t)+.017*sin(11.7*z-t)
        x += .409*breite*rampe(21,51,f)*(1-rampe(55,77,f))
        h = breite*(1.08*rampe(1,42,f)*(1-rampe(51,79,f))+.15*rampe(40,76,f))-.04
        vx, vy, vh = u(.91,1.52), u(-.31,.31), u(.56,1.76)
        # Beim Eintauchen in den Schwall lösen sich die Tropfen wieder auf.
        dauer = (vh+(vh*vh+2*9.81*(h-.10))**.5)/9.81
        bilder = round(dauer*30)
        for j in range(bilder+1):
            dt = j*dauer/bilder
            r = .001+sin(pi*j/bilder)**.48
            bild(o,f+j,(x+vx*dt,-z+vy*dt,h+vh*dt-4.905*dt*dt),(r,r,r))
    speichern("brecher")


def flutwelle():
    # Eigenständiges Blender-Diorama ohne Kartenraster.
    start()
    strand()
    welle()
    auslauf()
    speichern("flutwelle")


def warteschlangen(auf_karte=False):
    """Der Marktplatz steht bei (0, 1.05), die drei Ausgaben liegen auf seiner Südseite."""
    start()
    m = Netz()
    rand = [(3.85*cos(tau*i/48), 2.54*sin(tau*i/48)) for i in range(48)]
    m.mantel([[m.punkt((x*r,y*r,z)) for x,y in rand]
              for r,z in ((.95,-.31),(1,-.12),(.994,0))], ["684634","A78F71"])
    for seite in (-1, 1):
        for i in range(3):
            fichte(m, seite*(2.22+.56*i), 1.3-.47*i, 1.13+.32*(i%2))
        for i in range(16):
            boden(m, seite*u(2.7,3.54), u(-.58,.16))
    if not auf_karte:
        m.objekt("Dorfplatz")
    for reihe in (-1,0,1):
        for i in range(12):
            t = i/11
            x = reihe*(1.02+1.26*t*t)+.09*sin(6*t+reihe)
            y = .84-2.95*t+.52*abs(reihe)*t*t
            h = max(0, min(.163, .163*(y+.17)/.32))
            m = Netz()
            farbe = zufall.choice(("B43E29","C09939","305175","396557","963856","E4CEA9"))
            haut = zufall.choice(("E9AA76","985C3F","C78454","F4C297"))
            haar = zufall.choice(("492D21","332924","AF7041","DBB66A","B9B2A7"))
            for s in (-1,1):
                m.stab((.047*s,.012*s,0),(.04*s,0,.235),.028,.036,"343443",6)
                m.koerper((.047*s,.019+.012*s,.022),(.041,.065,.03),"39251E")
                m.stab((s*.092,0,.363),(s*.127,.028,.218),.035,.026,farbe,6)
                m.koerper((s*.127,.028,.212),(.029,.03,.035),haut)
            m.stab((0,0,.15 if i%3 else .07),(0,0,.38),.106 if i%3 else .135,.085,farbe)
            m.stab((0,0,.24),(0,0,.267),.103,.101,"503327")
            m.koerper((0,.012,.457),(.081,.079,.102),haut)
            m.koerper((0,-.01,.493),(.092,.087,.08),haar)
            if i%3==0:
                m.stab((0,0,.51),(0,0,.528),.133,.13,"DFB560")
                m.stab((0,0,.528),(0,0,.593),.087,.058,"D4A04A")
            elif i%3==1:
                m.koerper((0,-.07,.445),(.067,.064,.083),haar)
            if i%4==0:
                m.stab((.15,.058,.081),(.15,.058,.18),.057,.083,"975A32")
                m.stab((.15,.058,.172),(.15,.058,.193),.088,.09,"DFB560")
            person = m.objekt("Am Markt")
            mass = u(.79,1.08)
            winkel = reihe*.79*t+u(-.16,.16)
            for f in range(0,121,15):
                a = sin(tau*f/120+i*1.7)
                bild(person,f,(x,y,h),(mass,)*3,(.025*a,.028*a,winkel+.09*a))
    speichern("wartende" if auf_karte else "warteschlangen")


if __name__ == "__main__":
    import sys
    if "--brecher" in sys.argv:
        brechergischt()
    elif "--karte" in sys.argv:
        brechergischt()
        warteschlangen(True)
    elif "--markt" in sys.argv:
        warteschlangen()
    else:
        flutwelle()
