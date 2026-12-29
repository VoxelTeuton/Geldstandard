"""Kapitel II. blender -b -noaudio --factory-startup -P tools/blender/muenzbaustelle.py"""
from math import cos, sin, tau, pi
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from ereignisdetails import kiste, anteil
from naturgefahren import Netz, fichte, boden, zufall

from baustelle import (
    arbeiter, balken, baubeginn, bilder, eiche, eisen, export, gold, gruen, holz, kalk,
    licht, nuss, objekt, platz, schnitt, schwarz, seil, seiten, spur, stahl, stein, takt, ziegel,
)

baubeginn("Münzpräger")


def platte(m, x, y, z, breite, tiefe, hoehe, ton, steigung=0):
    # Bohlen und Dachziegel mit einem längs der Y-Achse ansteigenden Profil.
    m.mantel([[m.punkt((x+u*breite/2,y+v*tiefe/2,z+h+v*tiefe*steigung/2))
               for u,v in ((-1,-1),(1,-1),(1,1),(-1,1))] for h in (0,hoehe)], [ton])


def grund():
    kontur = [(-8,-5.5),(7.7,-5.5),(9.9,-4),(10.2,2),(9.1,4.7),(6,5.4),
              (-7,5.4),(-10,4),(-10.2,-3.9)]
    platz.mantel([[platz.punkt((x*s,y*s,z)) for x,y in kontur]
                  for s,z in ((.97,-.65),(1,-.38),(1,-.14),(.986,0))],
                 ["60382B","96603B","D9A562"])
    for s in seiten:
        for i in range(5):
            fichte(platz,s*(6.3+i*.73),4.4-.2*i,zufall.uniform(2.5,5.7))
        for i in range(24):
            boden(platz,s*zufall.uniform(8.7,9.7),zufall.uniform(-3.8,3.8))
    for i in range(95):
        x,y = zufall.uniform(-8,8), zufall.uniform(-5.2,-2.5)
        platz.koerper((x,y,.002),(zufall.uniform(.04,.31),.075,.013),
                      zufall.choice(("BE864E","E4B971","965F3A")))
    for j in range(2):
        for i in range(12):
            kiste(platz,(i-5.5,1.08,.12+j*.23),(.984,5.28,.226),
                  zufall.choice(("998376","AC9786","C7AE92")))
    for x in (-4.65,3.83):
        for i in range(3):
            kiste(platz,(x+i*.41,-4.01,.116),(.392,.65,.225),ziegel[i])
            kiste(platz,(x+i*.41,-4.01,.339),(.392,.65,.194),ziegel[i+1])
    for i in range(2):
        kiste(platz,(0,-2+i*.32,.09+i*.105),(4.5-i*.36,.48,.18+i*.21),stein)


def werkstatt():
    # Offene Front wie beim Brettmodell. Ofen links, Spindelpresse rechts.
    kiste(platz,(0,3.28,2.4),(10,.25,3.9),kalk)
    for x in (-4.86,-2.43,0,2.43,4.86):
        kiste(platz,(x,3.09,2.52),(.32,.33,4.2),nuss)
    for x in (-3.65,-1.2,1.2,3.65):
        kiste(platz,(x,3.09,2.7),(1.38,.22,1.7),gruen)
        for i in (-1,0,1):
            kiste(platz,(x+i*.5,2.96,2.7),(.07,.1,1.75),holz)
        kiste(platz,(x,2.95,2.7),(1.44,.14,.12),holz)
    for s in seiten:
        x = s*4.86
        for y in (-1,1.1,3.08):
            kiste(platz,(x,y,2.54),(.41,.44,4.19),holz)
            for z in (.79,3.92):
                kiste(platz,(x,y,z),(.46,.48,.21),eisen)
        balken(platz,(x,-1,3.04),(x-s*1.22,-1,4.32),.25,nuss)
        kiste(platz,(0,1.1+s*2.1,4.36),(10.56,.41,.42),nuss)
        kiste(platz,(0,1.1+s*2.1,4.54),(10.7,.45,.11),schnitt)
    # Kamin mit abgesetzter Krone.
    kiste(platz,(-2.87,.9,1.79),(2.65,2.32,2.67),ziegel[2])
    for i in range(8):
        for j in range(5):
            kiste(platz,(-3.91+j*.52,-.274,.62+i*.33),(.503,.1,.303),zufall.choice(ziegel))
    kiste(platz,(-2.87,-.37,1.7),(1.8,.22,1.7),schwarz)
    kiste(platz,(-2.87,-.51,1.04),(2.54,.8,.27),stein)
    for i in range(7):
        a = i*pi/6
        balken(platz,(-2.87+.85*cos(a),-.46,1.8+.73*sin(a)),
               (-2.87+1.12*cos(a),-.46,1.8+1.01*sin(a)),.36,stein)
    for i in range(13):
        for j in seiten:
            kiste(platz,(-2.87+j*.36,1.92,3.27+i*.32),(.704,1.35,.302),zufall.choice(ziegel))
    for z,b,t in ((3.14,1.75,nuss),(6.72,1.58,ziegel[2]),(7.43,1.75,ziegel[1]),(7.56,1,schwarz)):
        kiste(platz,(-2.87,1.92,z),(b,b,.22),t)
    kiste(platz,(2.43,.2,1.02),(3,1.74,1.14),nuss)
    for i in range(6):
        kiste(platz,(1.18+i*.5,-.69,1.02),(.48,.07,1.12),holz)
    kiste(platz,(2.43,.2,1.67),(3.3,1.95,.22),schnitt)
    for s in seiten:
        kiste(platz,(2.43+s*1.07,.2,2.58),(.24,.38,1.8),eisen)
    kiste(platz,(2.43,.2,3.36),(2.9,.46,.32),stahl)
    for z,r,h,t in ((2.98,.14,1.86,eisen),(2.23,.49,.39,stahl),(1.89,.58,.21,gold)):
        platz.stab((2.43,.2,z-h/2),(2.43,.2,z+h/2),r,r,t,12)
    platz.stab((1.03,.2,3.85),(3.83,.2,3.85),.072,.072,nuss)
    for s in seiten:
        platz.koerper((2.43+s*1.4,.2,3.85),(.2,)*3,gold)


def dach():
    for s in seiten:
        for i in range(9):
            balken(platz,(-5.2+i*1.3,1.1,6.27),(-5.2+i*1.3,1.1+2.64*s,4.58),.21,eiche)
        for j in range(6):
            kiste(platz,(0,1.1+s*(.25+.46*j),6.24-.294*j),(10.83,.13,.11),holz)
        for i in range(18):
            for j in range(6):
                x,y = (i-8.5)*.604,1.1+s*(.25+.46*j)
                if s==1 and abs(x+2.87)<.78 and j<3:
                    continue
                # Die vordere Dachhälfte wird vom Traufrand zum First eingedeckt.
                neu = s<0 and i>=8 and j<4
                m = Netz() if neu else platz
                z = 6.31-.294*j
                platte(m,0 if neu else x,0 if neu else y,0 if neu else z,
                       .59,.485,.11,zufall.choice(ziegel),-s*.64)
                if neu:
                    o = objekt(m,"Dachziegel")
                    f = 13+31*(3-j)+5*(i-8)
                    spur(o,"scale",f,(.001,)*3)
                    spur(o,"scale",f+2,(1,)*3)
                    spur(o,"location",f,(x,y+.22,z+.45))
                    spur(o,"location",f+8,(x,y,z))
    platz.stab((-5.52,1.1,6.57),(5.52,1.1,6.57),.17,.17,ziegel[1],10)


def geruest():
    for s in seiten:
        for x in (5.43*s,6.56*s):
            for y in (-2.05,.44,2.93):
                kiste(platz,(x,y,2.63),(.15,.16,5.26),eiche)
                for z in (2,4.2):
                    kiste(platz,(x,y,z),(.195,.204,.2),nuss)
        for z in (2.12,4.32):
            for i in range(4):
                kiste(platz,(s*(5.51+i*.32),.45,z-.08),(.30,5.56,.16),schnitt)
            for i in range(2):
                balken(platz,(s*6.58,-2.05+i*2.49,z-2),(s*6.58,.44+i*2.49,z-.1),.14)
            balken(platz,(s*5.43,-2.05,z-2),(s*6.56,-2.05,z-.1),.14)
        kiste(platz,(s*6.56,.44,5.18),(.14,5.12,.15),eiche)
        for x in (4.11,4.84):
            balken(platz,(s*x,-3.26,0),(s*x,-1.54,4.4),.12,schnitt)
        for i in range(12):
            balken(platz,(s*4.11,-3.14+i*.14,.25+i*.36),(s*4.84,-3.14+i*.14,.25+i*.36),.105,eiche)


def hebewerk():
    # Zwei Flaschenzüge setzen das Wappenschild vor den Sturz.
    for s in seiten:
        x = s*5.38
        kiste(platz,(x,-1.92,4.56),(.24,.26,9.12),holz)
        balken(platz,(x,-1.92,7.34),(s*4,-1.92,9.1),.19,eiche)
        balken(platz,(x,-1.92,7.2),(x,1.02,4.2),.18,holz)
        kiste(platz,(x,-1.92,8.92),(.34,.34,.43),eisen)
    kiste(platz,(0,-1.92,9.14),(11.64,.25,.26),eiche)
    m = Netz()
    kiste(m,(0,0,0),(4.5,.32,1.03),nuss)
    kiste(m,(0,-.17,0),(4.38,.12,.89),gruen)
    for s in seiten:
        kiste(m,(0,-.24,s*.41),(4.38,.06,.053),gold)
        for j in range(3):
            kiste(m,(1.37*s,-.257,.19-j*.19),(1.32-.28*j,.06,.086),licht)
    for y,r,t in ((-.26,.92,nuss),(-.34,.865,gold),(-.42,.746,licht),(-.49,.674,gold)):
        m.stab((0,y+.105,0),(0,y,0),r,r,t,32)
    kiste(m,(0,-.52,0),(.18,.09,.91),"9D4F16")
    kiste(m,(0,-.52,-.4),(.53,.09,.12),"9D4F16")
    balken(m,(-.29,-.52,.23),(0,-.52,.414),.14,"9D4F16")
    schild = objekt(m,"Münzschild")
    for f in (0,116,132):
        spur(schild,"location",f,(0,-1.92,(1.32 if f==0 else 4.52 if f==116 else 4.42)))
    for s in seiten:
        x = 1.91*s
        platz.stab((x,-1.77,9.04),(x,-2.14,9.04),.26,.26,eisen,12)
        platz.stab((x,-2.14,9.04),(x,-2.19,9.04),.15,.15,gold)
        platz.stab((x,-1.81,9.24),(5.31*s,-1.81,7.12),.037,.037,seil)
        m = Netz()
        m.stab((x,-1.92,0),(x,-1.92,-1),.044,.044,seil)
        zug = objekt(m,"Flaschenzug",(0,0,9.04))
        for f,z in ((0,1.32),(116,4.52),(132,4.42),(146,4.42),(186,8.09)):
            spur(zug,"scale",f,(1,1,9.04-z-.5))


def kran():
    x,y = -7.52,-.75
    kiste(platz,(-9,y,3.57),(.38,.41,7.14),holz)
    kiste(platz,(-8.24,y,6.76),(2.57,.32,.32),eiche)
    balken(platz,(-9,y,4.86),(-7.74,y,6.7),.24)
    for s in seiten:
        balken(platz,(-9,y,3.12),(-9,y+1.52*s,.03),.2)
    platz.stab((x,y-.23,6.62),(x,y+.23,6.62),.32,.32,eisen,12)
    platz.stab((x,y-.24,6.62),(x,y-.26,6.62),.19,.19,gold)
    platz.stab((x,y,6.89),(-8.82,y,6.89),.044,.044,seil)
    platz.stab((-8.82,y,6.89),(-8.82,y,1.36),.044,.044,seil)
    m = Netz()
    for i in range(4):
        kiste(m,(0,(i-1.5)*.29,0),(1.29,.274,.14),eiche)
    for s in seiten:
        for j in seiten:
            m.stab((s*.58,j*.49,.04),(0,0,1.32),.036,.036,seil)
    korb = objekt(m,"Lastenaufzug")
    m = Netz()
    for i in range(3):
        for j in seiten:
            kiste(m,(.238*j,0,.172+i*.196),(.457,.8,.178),ziegel[i])
    last = objekt(m,"Ziegellieferung",parent=korb)
    m = Netz()
    m.stab((0,0,0),(0,0,-1),.05,.05,seil)
    tauwerk = objekt(m,"Kranseil",(x,y,6.61))
    m = Netz()
    for i in range(10):
        a,b = i*tau/10,(i+1)*tau/10
        p = (.86*sin(a),0,.86*cos(a))
        m.stab((0,0,0),p,.051,.051,schnitt)
        m.stab(p,(.86*sin(b),0,.86*cos(b)),.112,.112,nuss)
    m.stab((0,-.21,0),(0,.88,0),.18,.18,eisen)
    rad = objekt(m,"Seilwinde",(-9,y-.81,1.36))
    for f in bilder:
        t = f%takt
        hub = .5-.5*cos(pi*(anteil(t,5,71)-anteil(t,105,66)))
        z = .18+4.16*hub
        spur(korb,"location",f,(x,y,z))
        spur(tauwerk,"scale",f,(1,1,6.61-z-1.32))
        spur(rad,"rotation_euler",f,(0,-hub*tau*2,0))
        # Die Lieferung geht auf den Gerüstboden, die leere Plattform fährt zurück.
        a = anteil(t,79,20)
        spur(last,"location",f,(1.06*(a-anteil(t,110,15)),0,.16*sin(pi*a)))
        spur(last,"scale",f,(max(.001,1-anteil(t,102,5)+anteil(t,175,10)),)*3)


def kolonnen():
    nr = 0
    for s in seiten:
        # Seitenflügel, beide Gerüstebenen und Dach.
        for z in (2.12,4.32):
            for y in (-1.24,.44,2.29):
                arbeiter(s*6.05,y,z,pi if s>0 else 0,nr,anschlag=.27 if z>3 else -.31)
                nr += 1
        for x,y in ((1.04,.061),(3.54,-.54)):
            kiste(platz,(s*x,y,6.57-.64*(1.1-y)),(1.22,.47,.21),eiche)
            for dx in (-.43,.43):
                kiste(platz,(s*x+dx,y,6.31-.64*(1.1-y)),(.14,.28,.37),nuss)
            arbeiter(s*x,y,6.675-.64*(1.1-y),-pi/2+s*1.14,nr,anschlag=.72)
            nr += 1
        arbeiter(3.67*s,-1.1,.45,pi/2,nr,anschlag=-.54)
        nr += 1
        # Sägeböcke und Werkbank.
        x = 6.93*s
        y = -3.76
        for dx in (-.87,.87):
            for dy in seiten:
                balken(platz,(x+dx,y+dy*.39,0),(x+dx,y,.71),.134)
        kiste(platz,(x,y,.729),(3.23,.38,.2),schnitt)
        for dx in (-.77,.72):
            arbeiter(x+dx,y+.95,0,-pi/2,nr)
            nr += 1
        for i in range(4):
            for j in range(3-i):
                kiste(platz,(s*7+j*.52*s,-4.54,.114+i*.222),(.49,.54,.211),ziegel[(i+j)%4])
    for i in range(4):
        arbeiter(0,-3.93,0,0,i,True)
    for x,y,w in ((-8.06,-2.08,pi*.82),(6.91,1.38,0),(9.03,.81,pi)):
        arbeiter(x,y,0,w,nr)
        nr += 1
    for i in range(3):
        for j in range(3-i):
            platz.stab((7.64+j*.38,-1.82,.21+i*.33),(7.64+j*.38,2.49,.21+i*.33),.2,.2,holz)


grund()
werkstatt()
dach()
geruest()
hebewerk()
kran()
kolonnen()
objekt(platz,"Münzpräger im Bau")
export("muenzbaustelle.glb")
