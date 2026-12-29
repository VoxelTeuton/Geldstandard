"""Kapitel III. blender -b --factory-startup -P tools/blender/zentralbankbaustelle.py"""
from math import cos, sin, pi, tau
from pathlib import Path
import sys
import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from baustelle import (
    arbeiter, balken, baubeginn, bilder, eiche, eisen, export, gold, holz, licht,
    nuss, objekt, platz, schnitt, seiten, spur, stahl, takt, ziegel,
)
from ereignisdetails import anteil, kiste
from naturgefahren import Netz, boden, fichte, material, zufall

baubeginn("Zentralbank")
lapis, blau, glas = "173869", "285599", "112739"
kalk, marmor, sockel = "EBDCC2", "FFF2D7", "516376"
kran, orange, seil = "FFAD18", "D55915", "38303A"
sandstein = ("D0B99F", "ECD4AE", "E2C8AB", "F2DFC5")


def block(x,y,z,b,t,h,ton):
    kiste(platz,(x,y,z),(b,t,h),ton)


def grund():
    kanten = [(-15,-8.6),(14.8,-8.6),(17.9,-6.8),(18.2,4.4),(16,7.8),
              (11,8.5),(-13.7,8.5),(-17.8,6),(-18.2,-4.8)]
    platz.mantel([[platz.punkt((x*s,y*s,z)) for x,y in kanten]
                  for s,z in ((.97,-.8),(1,-.46),(1,-.18),(.987,0))],
                 ["60382B","936044","C9955F"])
    for s in seiten:
        for i in range(7):
            fichte(platz,s*(8.9+i*1.22),7.2-.22*i,zufall.uniform(3.1,6.1))
        for i in range(48):
            boden(platz,s*zufall.uniform(16.6,17.4),zufall.uniform(-5,5))
        for i in range(3):
            for j in range(5-i):
                x = s*(14.2+j*.51)
                platz.stab((x,1.3,.24+.417*i),(x,5.1,.24+.417*i),.24,.24,holz)
        for i in range(3):
            for j in range(4-i):
                block(s*(4.15+j*.56),-6.92,.133+.265*i,.54,.44,.25,ziegel[(i+j)%4])
                block(s*(12.4+j*.79),-6.36,.21+i*.42,.77,1.22,.4,zufall.choice(sandstein))
    for i in range(150):
        x,y = zufall.uniform(-15,15),zufall.uniform(-8.14,-5.7)
        platz.koerper((x,y,.006),(zufall.uniform(.04,.31),.092,.014),
                      zufall.choice(("AE774C","E4B971","965F3A")))


def inschrift():
    text = bpy.data.curves.new("Inschrift","FONT")
    text.body = "ZENTRALBANK"
    text.align_x = text.align_y = "CENTER"
    text.space_character = 1.12
    text.size, text.extrude, text.offset = .87,.035,.012
    text.materials.append(material(licht))
    o = bpy.data.objects.new("Inschrift",text)
    bpy.context.scene.collection.objects.link(o)
    o.location, o.rotation_euler = (0,-3.96,6.16),(pi/2,0,0)
    bpy.context.view_layer.objects.active = o
    o.select_set(True)
    bpy.ops.object.convert(target="MESH")


def bank():
    # Sockel, Säulenhalle und die abgestuften Flügel des Spielbrettmodells.
    block(0,1,.43,16.9,9.7,.86,sockel)
    block(0,1,.98,17.15,9.96,.24,kalk)
    for i in range(6):
        block(0,-5.76+.35*i,.091+i*.182,5.86-.28*i,.39,.182,kalk if i%2 else marmor)
    block(0,1,3.38,14.4,6.48,4.56,lapis)
    for s in seiten:
        y = 1+s*3.26
        block(0,y,3.19,3.6,.38,4.18,kalk)
        for j in seiten:
            block(j*.78,y+.15*s,3.09,1.52,.23,4,nuss)
            for h in (2.12,3.92):
                block(j*.78,y+.26*s,h,1.24,.07,1.54,holz)
            block(j*.2,y+.32*s,2.95,.09,.11,.73,gold)
        for x in (-5.85,-3.91,3.91,5.85):
            block(x,y,3.49,1.38,.14,3.48,glas)
            block(x,y+s*.085,3.49,.064,.08,3.48,stahl)
            block(x,y+s*.085,4.4,1.38,.08,.08,stahl)
        for x in (-6.77,-4.86,-2.77,2.77,4.86,6.77):
            cy = 1+s*4.12
            for z,h,b,ton in ((1.29,.38,1.06,kalk),(1.57,.18,.96,marmor),
                              (5.27,.19,.95,gold),(5.5,.28,1.12,marmor)):
                block(x,cy,z,b,b,h,ton)
            platz.stab((x,cy,1.65),(x,cy,5.18),.425,.37,marmor,12)
        for y in (-1.4,.22,1.84,3.46):
            block(s*7.2,y,3.34,.18,1.18,3.28,glas)
            block(s*7.33,y,3.34,.1,.09,3.28,stahl)
            block(s*7.33,y,3.94,.1,1.2,.09,stahl)
        for z,h,b,t,ton in ((7.67,1.54,3.32,7.18,blau),(8.56,.24,3.64,7.5,kalk)):
            block(s*5.91,1,z,b,t,h,ton)
        for x in (4.72,5.91,7.1):
            block(s*x,1,7.64,.25,7.32,1.51,kalk)
    for z,b,t,h,ton in ((5.78,15.92,9.42,.3,kalk),(6.16,15.63,9.12,.52,marmor),
                        (6.54,16.16,9.64,.27,kalk),(6.79,15.97,9.55,.23,gold)):
        block(0,1,z,b,t,h,ton)
    block(0,-3.73,6.16,8.43,.4,.94,lapis)
    for z in (5.73,6.59):
        block(0,-3.94,z,8.55,.1,.078,gold)
    inschrift()

def obergeschoss():
    # Die Maurer schließen das Obergeschoss lagenweise, bevor der Kran absenkt.
    for s in seiten:
        for y in (-1.84,.41,2.93):
            block(s*4.12,y,8.4,.28,.24,2.99,eisen)
        for x in (-3.95,-1.77,1.77,3.95):
            block(x,1+s*3.23,8.4,.2,.2,2.99,eisen)
        block(0,1+s*3.23,9.79,8.4,.21,.21,stahl)
        block(s*4.12,1,9.79,.21,6.6,.21,stahl)
    for i in range(6):
        m = Netz()
        z = 6.91+i*.502
        for j in range(8):
            kiste(m,((j-3.5)*1.075,1,.25),(1.064,6.84,.49),kalk if (i+j)%3 else "E5D3B7")
        for s in seiten:
            if 0<i<5:
                for x in (-3.61,-2.48,2.48,3.61):
                    kiste(m,(x,1+s*3.45,.25),(.78,.15,.502),lapis)
                    kiste(m,(x,1+s*3.56,.25),(.072,.076,.502),gold)
            if i>=4:
                for y in (-1.55,0,1.55,3.1):
                    kiste(m,(s*4.32,y,.25),(.14,.94,.502),glas)
        lage = objekt(m,"Mauerlage")
        einsetzen(lage,z,3+i*9)
    m = Netz()
    kiste(m,(0,1,.16),(9.06,7.42,.36),sockel)
    kiste(m,(0,1,.41),(9.25,7.61,.14),marmor)
    m.stab((0,1,.48),(0,1,1.12),3.49,3.49,gold,8)
    m.stab((0,1,.63),(0,1,.97),3.52,3.52,lapis,8)
    einsetzen(objekt(m,"Kuppelsockel"),9.9,59)


def einsetzen(o,z,start):
    spur(o,"scale",start,(.001,)*3)
    spur(o,"scale",start+3,(1,)*3)
    spur(o,"location",start,(0,0,z+.34))
    spur(o,"location",start+10,(0,0,z))


def siegel():
    # Das Medaillon fährt von der Terrasse vor die Mitte des Obergeschosses.
    m = Netz()
    for y,r,ton in ((0,1.55,sockel),(-.11,1.47,gold),(-.2,1.26,licht),(-.26,1.13,lapis)):
        m.stab((0,y+.13,0),(0,y,0),r,r,ton,8)
    for s in seiten:
        kiste(m,(s*.566,-.29,0),(.21,.12,1.21),gold)
        balken(m,(s*.55,-.29,.56),(0,-.29,-.13),.225,licht)
    o = objekt(m,"Banksiegel")
    for f,z in ((0,6.91),(62,6.91),(144,8.49)):
        spur(o,"location",f,(0,-2.59,z))
    for f,r in ((0,.001),(62,.001),(144,1)):
        spur(o,"scale",f,(r,)*3)


def turm(x,y,h):
    block(x,y,.38,2.88,2.84,.76,sockel)
    for s in seiten:
        for j in seiten:
            block(x+s*.95,y+j*.95,h/2,.22,.22,h,kran)
        for i in range(round((h-.7)/2)):
            z = .72+i*2
            d = (-1)**i*.94
            balken(platz,(x+d,y+s*.95,z),(x-d,y+s*.95,z+1.94),.16,orange)
            balken(platz,(x+s*.95,y+d,z),(x+s*.95,y-d,z+1.94),.16,orange)
            block(x,y+s*.95,z,2,.19,.17,kran)
            block(x+s*.95,y,z,.19,2,.17,kran)
    block(x,y,h,2.62,2.62,.39,eisen)


def ausleger(x,y,z,felder):
    b = 1.5*felder
    for s in seiten:
        for h in (0,.86):
            block(x+b/2,y+s*.46,z+h,b,.18,.18,kran)
        for i in range(felder):
            a = x+i*1.5
            balken(platz,(a,y+s*.46,z+.86*(i%2)),
                   (a+1.5,y+s*.46,z+.86*(1-i%2)),.145,orange)
    for i in range(felder+1):
        block(x+i*1.5,y,z,.12,.98,.12,kran)


def kuppelkran():
    turm(-12.4,1,16.7)
    ausleger(-16.9,1,17,14)
    block(-15.63,1,16.24,2.31,1.58,1.4,sockel)
    for i in range(3):
        block(-16.4+i*.77,1,16.36,.18,1.65,1.46,eisen)
    block(-10.59,1,15.87,1.62,1.82,1.85,kran)
    block(-10.56,1,16.12,1.71,1.91,.99,glas)
    for s in seiten:
        block(-10.55+s*.73,.045,16.1,.09,.13,1.1,kran)
        balken(platz,(-12.4+s*1.2,1,17.82),(-12.4,1,19.65),.23,kran)
    for x in (-16.75,-4,3.98):
        platz.stab((-12.4,1,19.61),(x,1,17.86),.066,.066,seil)
    platz.koerper((-12.4,1,19.76),(.2,)*3,"F33D21")

    # Acht Lapisfelder mit goldenen Rippen, Laterne und Spitze als gemeinsame Last.
    m = Netz()
    m.stab((0,0,0),(0,0,.19),3.57,3.57,licht,8)
    m.stab((0,0,.19),(0,0,2.33),3.52,1.54,blau,8)
    m.stab((0,0,2.33),(0,0,2.57),1.63,1.63,gold,8)
    m.stab((0,0,2.57),(0,0,2.82),.75,.54,lapis,8)
    m.stab((0,0,2.82),(0,0,3.45),.34,.04,licht,8)
    for i in range(8):
        x,y = cos(i*pi/4),sin(i*pi/4)
        m.stab((3.53*x,3.53*y,.15),(1.54*x,1.54*y,2.36),.065,.054,gold)
    dach = objekt(m,"Bankkuppel")
    m = Netz()
    for s in seiten:
        for j in seiten:
            m.stab((s*1.14,j*1.14,2.49),(0,0,3.96),.047,.047,seil)
    gurte = objekt(m,"Anschlagseile",parent=dach)
    m = Netz()
    kiste(m,(0,0,0),(1.28,1.38,.42),eisen)
    for s in seiten:
        m.stab((.39*s,-.69,0),(.39*s,-.77,0),.24,.24,kran,10)
    katze = objekt(m,"Laufkatze")
    m = Netz()
    m.stab((0,0,0),(0,0,-1),.072,.072,seil)
    zug = objekt(m,"Hubseil",parent=katze)
    m = Netz()
    kiste(m,(0,0,0),(.53,.43,.51),orange)
    kiste(m,(0,0,.08),(.54,.44,.14),eisen)
    haken = objekt(m,"Kranhaken",parent=katze)
    # Erst über den Tambour fahren, dann ablassen und ohne Last zurückfahren.
    for f in bilder:
        x = -6.86*(.5+.5*cos(pi*anteil(f,6,78)))
        z = 12.02+.46*anteil(f,0,24)-1.46*(.5-.5*cos(pi*anteil(f,84,48)))
        spur(dach,"location",f,(x,1,z))
        geloest = anteil(f,134,9)
        spur(gurte,"scale",f,(max(.001,1-geloest),)*3)
        spur(gurte,"location",f,(0,0,3.96*geloest))
        rueckweg = .5-.5*cos(pi*anteil(f,152,40))
        spur(katze,"location",f,(x-8.3*rueckweg,1,16.94))
        laenge = (16.94-z-3.96)*(1-anteil(f,142,15))+.6*anteil(f,142,15)
        spur(zug,"scale",f,(1,1,laenge))
        spur(haken,"location",f,(0,0,-laenge))


def steinkran():
    # Laufende Anlieferung an den rechten Gerüstturm, auch nach dem Richtfest.
    x,y = 11,-2.62
    turm(14.36,y,10.7)
    ausleger(9.86,y,11,5)
    for ende in (10.02,17.12):
        balken(platz,(14.36,y,13.07),(ende,y,11.86),.105,seil)
    block(14.36,y,12.41,.2,.2,1.38,kran)
    block(16.46,y,10.44,1.5,1.39,1.08,sockel)
    platz.stab((x,y-.63,10.88),(x,y+.63,10.88),.48,.48,eisen,12)
    m = Netz()
    m.stab((0,0,0),(0,-.08,0),.41,.41,kran,12)
    for i in range(4):
        a = i*pi/2
        m.stab((0,-.1,0),(.38*cos(a),-.1,.38*sin(a)),.067,.067,eisen)
    winde = objekt(m,"Seilwinde",(x,y-.64,10.88))
    m = Netz()
    m.stab((0,0,0),(0,0,-1),.069,.069,seil)
    zug = objekt(m,"Lastseil",(x,y,10.93))
    m = Netz()
    for s in seiten:
        kiste(m,(s*.75,0,0),(.22,1.87,.2),nuss)
        for j in seiten:
            m.stab((s*1.08,j*.81,.09),(0,0,2.24),.049,.049,seil)
    for i in range(5):
        kiste(m,(0,(i-2)*.36,.15),(2.32,.34,.15),eiche)
    palette = objekt(m,"Steinpalette")
    m = Netz()
    for i in range(3):
        for j in seiten:
            kiste(m,(j*.42,0,.417+i*.398),(.82,1.09,.38),sandstein[i])
    last = objekt(m,"Quader",parent=palette)
    for f in bilder:
        t = f%takt
        hub = .5-.5*cos(pi*(anteil(t,3,68)-anteil(t,111,66)))
        z = .12+6.59*hub
        spur(palette,"location",f,(x,y,z))
        spur(winde,"rotation_euler",f,(0,-z/.48,0))
        spur(zug,"scale",f,(1,1,10.93-z-2.24))
        a = anteil(t,72,23)
        spur(last,"location",f,(-2.2*(a-anteil(t,109,14)),0,.19*sin(pi*a)))
        spur(last,"scale",f,(max(.001,1-anteil(t,97,9)+anteil(t,178,11)),)*3)


def gerueste():
    nr = 0

    def handwerker(x,y,z,winkel,anschlag=-.16):
        nonlocal nr
        arbeiter(x,y,z,winkel,nr,anschlag=anschlag,helm=True)
        nr += 1

    for s in seiten:
        # Drei Laufbühnen mit Kopfstreben, Bohlen und Leitern.
        for x in (8.22,9.64):
            for y in (-4.65,-1.47,1.71,4.89):
                block(s*x,y,3.98,.16,.17,7.96,eisen)
                for z in (2.31,4.62,6.93):
                    block(s*x,y,z-.18,.23,.26,.31,kran)
        for z in (2.31,4.62,6.93):
            for i in range(5):
                block(s*(8.23+.35*i),.12,z-.094,.334,9.84,.188,schnitt)
            for i in range(3):
                y = -4.65+i*3.18
                balken(platz,(s*9.64,y,z-2.28),(s*9.64,y+3.18,z-.18),.102,stahl)
            if z>6 and s==1:
                # Öffnung für die Übergabe der Quader am Lastenkran.
                block(s*9.64,-4.18,z+.87,.116,.94,.12,eisen)
                block(s*9.64,1.71,z+.87,.116,6.36,.12,eisen)
            else:
                block(s*9.64,.12,z+.87,.116,9.54,.12,eisen)
            balken(platz,(s*8.22,-4.65,z-2.28),(s*9.64,-4.65,z-.16),.14,holz)
            for y in (-3.54,-.54,2.38,4.07):
                if z>6 and y==-3.54:
                    continue
                handwerker(s*8.81,y,z,pi if s>0 else 0,-.18 if z<6 else -.52)
        # Arbeitsböcke am Rand des Portikus und auf den Seitenflügeln.
        for i in range(4):
            block(s*6.04,-3.99-i*.29,6.82,4.32,.27,.18,schnitt)
        for x in (4.28,6.39):
            balken(platz,(s*x,-3.42,5.31),(s*x,-4.76,6.75),.18,holz)
            block(s*x,-3.43,7.24,1.89,.44,.68,sockel)
            handwerker(s*(x+.48),-4.39,6.91,pi/2+s*.55)
        for y in (-1.84,.41,2.93):
            handwerker(s*5.29,y,8.68,pi if s>0 else 0,-.48)
        for x in (7.11,7.88):
            balken(platz,(s*x,-5.58,0),(s*x,-3.76,6.96),.148,eiche)
        for i in range(18):
            y,z = -5.49+i*.101,.29+i*.379
            balken(platz,(s*7.11,y,z),(s*7.88,y,z),.128,schnitt)
        for x in (3.53,5.51):
            handwerker(s*x,-3.54,1.1,pi/2,-.25)
            block(s*(x+.18),-2.61,1.49,1.28,.6,.78,kalk)
        for y in (1,3.52):
            handwerker(s*8.87,y,0,pi if s>0 else 0)
        # Steinmetze am Boden, Träger auf zwei Wegen um die Ziegellager.
        for x in (9.21,11.67):
            for dy in seiten:
                balken(platz,(s*x,-5.99+dy*.43,0),(s*x,-5.99,.63),.18,holz)
        block(s*10.44,-5.99,.67,3.44,.73,.18,nuss)
        for i in range(3):
            block(s*(9.31+i*1.11),-5.99,.914,1.07,.62,.31,kalk)
            handwerker(s*(9.31+i*1.11),-4.98,0,-pi/2,-.39)
        for i in range(4):
            arbeiter(s*5.01,-7.16,0,0,nr,traeger=True,helm=True)
            nr += 1


grund()
bank()
obergeschoss()
siegel()
kuppelkran()
steinkran()
gerueste()
objekt(platz,"Zentralbank im Bau")
export("zentralbankbaustelle.glb")
