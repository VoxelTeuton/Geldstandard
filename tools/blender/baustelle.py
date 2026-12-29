"""Gemeinsame Figuren und Animationsspur für die Baustellen der Kapitel II und III."""
from math import atan2, cos, sin, tau, pi
from pathlib import Path

import bpy
from mathutils import Euler, Vector
from ereignisdetails import beginn, kiste
from naturgefahren import Netz, material

fps = 24
takt = 8*fps
bilder = range(0, 2*takt+1, 3)
holz, eiche, schnitt, nuss = "A35C30", "CE8746", "F2B769", "583326"
schwarz, eisen, stahl, seil = "292332", "384455", "82919A", "EBC184"
kalk, stein, gold, licht = "FFE8BB", "A2978A", "FFB415", "FFE377"
ziegel = ("C94326", "E66031", "AD3628", "D64A24")
gruen = "095653"
seiten = (-1, 1)
platz = Netz()


def objekt(m, name, ort=(0,0,0), parent=None):
    o = m.objekt(name)
    # Eine Zeichenoperation pro beweglichem Teil, auch bei mehrfarbigen Figuren.
    mesh = o.data
    if len(mesh.materials)>1:
        farben = mesh.color_attributes.new(name="Farbe",type="BYTE_COLOR",domain="CORNER")
        for poly,ton in zip(mesh.polygons,m.farben):
            rgb = [v/255 for v in bytes.fromhex(ton)] + [1]
            for i in poly.loop_indices:
                farben.data[i].color_srgb = rgb
        mesh.materials.clear()
        mesh.materials.append(material("FFFFFF"))
    o.parent, o.location = parent, ort
    return o


def spur(o, feld, f, wert):
    setattr(o, feld, wert)
    o.keyframe_insert(data_path=feld, frame=f)


def balken(m, a, b, d, ton=holz):
    m.stab(a,b,d*.707,d*.707,ton,4)


def arbeiter(x,y,z,winkel,nummer,traeger=False,anschlag=-.16,*,helm=False):
    """Lokaler Blick nach +X. Oberkörper kippt um die Hüfte, Hammer um die Schulter."""
    hemd = ("248680","C43928","275483","F7E5BC","E49128")[nummer%5]
    hut = ("F1B449","743E2D","EDCB8B","AB3923")[nummer%4]
    haut = ("EFAD70","C87C52","F2B281","A55D40")[nummer%4]
    m = Netz()
    m.stab((0,0,0),(0,0,.46),.195,.25,hemd)
    m.stab((0,0,.04),(0,0,.135),.21,.215,nuss)
    kiste(m,(.214,0,.09),(.046,.12,.073),gold)
    m.koerper((.043,0,.667),(.225,.216,.239),haut)
    m.koerper((-.054,0,.721),(.206,.22,.21),schwarz)
    if nummer%3==1:
        m.koerper((.132,0,.551),(.147,.189,.126),nuss)
    for s in seiten:
        m.koerper((.228,s*.087,.692),(.026,.026,.032),schwarz)
    if helm:
        farbe = "FFEECF" if nummer%5==0 else "FFBC19"
        m.stab((.039,0,.79),(.039,0,.841),.294,.282,farbe,10)
        m.stab((0,0,.83),(0,0,.968),.245,.167,farbe,10)
        kiste(m,(0,0,.972),(.27,.071,.044),farbe)
    else:
        m.stab((.012,0,.794),(.012,0,.84),.321,.31,hut,10)
        m.stab((0,0,.83),(0,0,.981),.232,.189,hut,10)
        m.stab((0,0,.842),(0,0,.885),.235,.228,nuss,10)
    for s in seiten if traeger else (1,):
        hand = (.39,s*.25,.214) if traeger else (.31,s*.246,.007)
        m.stab((0,s*.207,.39),(.15,s*.287,.17),.099,.075,hemd)
        m.stab((.15,s*.287,.17),hand,.078,.062,haut)
        m.koerper(hand,(.094,)*3,haut)
    if traeger:
        for i in range(2):
            kiste(m,(.38,0,.267+i*.18),(.31,.44,.173),ziegel[i])
    rumpf = objekt(m,"Träger" if traeger else "Handwerker",(x,y,z+.666))
    phase = nummer*2.39
    beine = []
    for s in seiten:
        m = Netz()
        m.stab((0,s*.107,0),(.026,s*.141,-.53),.115,.088,eisen,6)
        kiste(m,(.069,s*.144,-.576),(.313,.18,.18),schwarz)
        if traeger:
            beine.append(objekt(m,"Stiefel",parent=rumpf))
        else:
            drehung = Euler((0,0,winkel)).to_matrix()
            n = len(platz.punkte)
            for p in m.punkte:
                platz.punkt(drehung @ Vector(p) + rumpf.location)
            for ton,indices in zip(m.farben,m.flaechen):
                platz.flaeche(ton,*(i+n for i in indices))
    if not traeger:
        m = Netz()
        m.stab((0,0,0),(.234,-.048,-.17),.109,.08,hemd)
        m.stab((.234,-.048,-.17),(.49,0,-.14),.081,.059,haut)
        m.koerper((.49,0,-.14),(.1,)*3,haut)
        balken(m,(.406,0,-.174),(.872,0,-.008),.078,schnitt)
        kiste(m,(.84,0,-.037),(.166,.153,.334),eisen)
        hammer = objekt(m,"Hammerschlag",(0,-.22,.39),rumpf)
    for f in bilder:
        if traeger:
            a = tau*f/takt+nummer*pi/2+.63
            # Zwei Wege um das Ziegellager. Die Beine schwingen gegenläufig.
            ort = (x+2.86*cos(a),y+.79*sin(a),z+.666+.032*cos(16*a))
            richtung = atan2(.79*cos(a),-2.86*sin(a))
            spur(rumpf,"location",f,ort)
            # Winkel über den Übergang von +π zu -π hinweg stetig halten.
            richtung += tau*round((a+pi/2-richtung)/tau)
            spur(rumpf,"rotation_euler",f,(0,.054,richtung))
            for s,bein in zip(seiten,beine):
                spur(bein,"rotation_euler",f,(0,s*.411*cos(8*a),0))
        else:
            a = tau*(7+nummer%4)*f/takt+phase
            hub = ((1+cos(a))/2)**1.5
            spur(rumpf,"rotation_euler",f,(0,.36-.28*hub,winkel))
            spur(hammer,"rotation_euler",f,(0,anschlag-(anschlag+1.43)*hub,0))



def baubeginn(name):
    beginn(name)
    szene = bpy.context.scene
    szene.render.fps = fps
    szene.frame_end = takt*2


def export(datei):
    bpy.context.scene.frame_set(0)
    ziel = Path(__file__).resolve().parents[2] / "apps/android/src/main/assets/tutorial" / datei
    ziel.parent.mkdir(parents=True,exist_ok=True)
    bpy.ops.export_scene.gltf(filepath=str(ziel),export_format="GLB",export_animation_mode="SCENE",
        export_anim_scene_split_object=False,export_force_sampling=True,export_frame_range=True,
        export_vertex_color="ACTIVE",export_frame_step=2,export_optimize_animation_size=True,export_texcoords=False)
