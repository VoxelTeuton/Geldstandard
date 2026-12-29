"""Gemeinsame Details für die 3D-Ereignisse. 30 Bilder/s, Z nach oben, Vorderseite -Y."""
from math import sin, cos, pi, tau
from mathutils import Vector
from naturgefahren import Netz, bild, material, start, zufall


def beginn(name):
    start()
    zufall.seed(name)


def mass(r):
    return (max(.0001, r),)*3


def anteil(f, start, dauer):
    return min(1, max(0, (f-start)/dauer))


def sichtbar(o, ort, von=0, bis=120, skala=1, winkel=None):
    for f in (von-1, von, bis, bis+1):
        if 0 <= f <= 120:
            bild(o, f, ort, mass(skala if von <= f <= bis else 0), winkel)


def kiste(m, ort, groesse, ton):
    x,y,z = ort
    a,b,c = (v/2 for v in groesse)
    m.mantel([[m.punkt((x+dx,y+dy,z+h)) for dx,dy in ((-a,-b),(a,-b),(a,b),(-a,b))]
              for h in (-c,c)], [ton]*3)


def dunst(name, ort, richtung, radius, beginn, dauer, ton="A69986", alpha=.22):
    farbe = material(ton)
    farbe.surface_render_method = "BLENDED"
    farbe.node_tree.nodes["Principled BSDF"].inputs["Alpha"].default_value = alpha
    m = Netz()
    for x,y,z,r in [(0,0,0,1),(.64,.27,.54,.73),(-.56,-.39,.24,.68),(.29,-.61,.76,.44)]:
        m.koerper((x,y,z),(r,.91*r,r),ton)
    o = m.objekt(name)
    for f in range(beginn, beginn+dauer+1):
        t = (f-beginn)/dauer
        p = Vector(ort) + Vector(richtung)*t
        p.x += radius*.42*sin(tau*t)
        r = radius*sin(pi*t)**.72
        bild(o, f, p, mass(r), (0,.25*t,t))


def gras(x, y, start):
    m = Netz()
    for i in range(7):
        a = i*2.4
        m.stab((.03*cos(a),.03*sin(a),0),(.09*cos(a),.09*sin(a),.12+.05*sin(3*a)),
               .023,.002,("84973F","ACAF4C","5C762F")[i%3],4)
    o = m.objekt("Grasbüschel")
    for f in range(0,121,2):
        t = anteil(f,start,23)
        bild(o,f,(x,y,0),mass(1-t),(0,sin(t*3*pi)*(1-t),0))
    m = Netz()
    m.koerper((0,0,.005),(.082,.069,.009),"372C27")
    sichtbar(m.objekt("Brandspur"),(x,y,0),start+8)


def person(name, weg, farbe="2E6377", kapuze=False, fackel=None):
    """Weg enthält Bild, Bodenpunkt, Blickrichtung, Schrittphase und Kopfdrehung."""
    m = Netz()
    m.stab((0,0,.108),(0,0,.216),.061,.068,farbe,7)
    m.stab((0,0,.12),(0,0,.137),.063,.063,"563E32",7)
    kiste(m,(.061,0,.128),(.011,.026,.015),"E9BD51")
    for s in (-1,1):
        hand = (.109,-.061,.213) if s<0 and kapuze else (.028,s*.083,.13)
        m.stab((0,s*.054,.201),hand,.026,.018,farbe,6)
        m.koerper(hand,(.019,)*3,"AC6642")
    rumpf = m.objekt(name)
    m = Netz()
    m.koerper((0,0,.051),(.059,.055,.064),farbe if kapuze else "D89260")
    if kapuze:
        m.koerper((.043,0,.049),(.029,.044,.043),"221E25")
    else:
        m.stab((0,0,.081),(0,0,.112),.06,.042,"E9A538",8)
        m.stab((.014,0,.078),(.014,0,.085),.068,.068,"FFCA55",8)
    for s in (-1,1):
        m.koerper((.07 if kapuze else .055,s*.019,.054),(.006,.006,.008),"FFDC83" if kapuze else "241F22")
    kopf = m.objekt(name+" Blick")
    kopf.parent = rumpf
    beine = []
    for s in (-1,1):
        m = Netz()
        m.stab((0,0,0),(0,0,-.091),.024,.019,"2F3544",6)
        kiste(m,(.013,0,-.095),(.064,.044,.037),"493221")
        bein = m.objekt(name+" Stiefel")
        bein.parent = rumpf
        beine.append((s,bein))
    if fackel:
        fackel.parent = rumpf
    for f, ort, richtung, schritt, blick in weg:
        bild(rumpf,f,Vector(ort)+Vector((0,0,.009*abs(schritt))),mass(1),(0,.08*abs(schritt),richtung))
        bild(kopf,f,(0,0,.213),mass(1),(0,0,blick))
        for s,bein in beine:
            bild(bein,f,(0,s*.028,.115),mass(1),(0,s*.49*schritt,0))
    return rumpf


def absperrung(ort, frame, breite=.57):
    m = Netz()
    for s in (-1,1):
        x = s*breite*.39
        for d in (-1,1):
            m.stab((x,d*.071,0),(x,0,.206),.014,.012,"554331",5)
        m.stab((x,0,.206),(x,0,.238),.016,.016,"FF820F",6)
    for i in range(10):
        kiste(m,(((i+.5)/10-.5)*breite,0,.161),(breite/10,.027,.063),("FFEDD2","BC3925")[i%2])
    o = m.objekt("Absperrbock")
    bild(o,frame-1,ort,mass(0))
    for f in range(frame,frame+13):
        t = (f-frame)/12
        bild(o,f,Vector(ort)+Vector((.21*(t-1),0,.14*(1-t))),mass(1),(0,.21*(1-t),0))

