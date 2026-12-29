"""Blender -b --factory-startup --python-exit-code 1 -P tools/blender/brandszenen.py"""
import sys
from pathlib import Path
from math import sin, cos, pi, tau
from mathutils import Vector, Matrix, Euler

sys.path.insert(0, str(Path(__file__).resolve().parent))
from gebaeudesturz import bauteile, BETRIEBE, MINEN
from naturgefahren import Netz, bild, speichern, flamme, u
from ereignisdetails import beginn, mass, sichtbar, dunst, gras, anteil, person


def brandherd(ort, h, start, ende):
    m = Netz()
    flamme(m,0,0,1,.21)
    flamme(m,.17,.08,.54,.12)
    flamme(m,-.18,-.07,.72,.16)
    o = m.objekt("Flammenfront")
    for f in range(start,ende+1):
        t = (f-start)/(ende-start)
        r = max(.0001,h*min(1,t*5,(1-t)*4))
        bild(o,f,ort,(r,r,r*(1+.14*sin(.87*f)+.09*sin(1.63*f))),
             (.12*cos(f*.6),.17+.12*sin(f*.38),.28*sin(f*.7)))
    for f in range(start+4,ende-6,13):
        dunst("Brandrauch",Vector(ort)+Vector((.04,0,h*.53)),(.32,.08,h*1.17),
              h*.24,f,min(29,120-f),"514945",.32)


def funken(name, von, bis, start, dauer, hoehe):
    m = Netz()
    for i in range(13):
        m.koerper((u(-.045,.045),u(-.075,.075),u(-.059,.059)),(.008,.007,u(.012,.024)),
                   ("FF820F","FFE851","FF360C")[i%3])
    o = m.objekt(name)
    for f in range(start,start+dauer+1):
        t = (f-start)/dauer
        p = Vector(von).lerp(Vector(bis),t)
        p.z += 4*t*(1-t)*hoehe
        bild(o,f,p,mass(sin(pi*t)**.4),(t*2,0,t*3))


def waldbrand():
    beginn("Waldbrand")
    for i,(x,y,h) in enumerate([(-.09,.20,.75),(.07,-.12,.93),(.18,.12,.63)]):
        start = 8+8*i
        m = Netz()
        for j in range(8):
            a = tau*j/8
            m.stab((0,0,.063),(.105*cos(a),.105*sin(a),.009),.032,.012,"653C21",5)
            m.koerper((.086*cos(a),.085*sin(a),.018),(.021,.017,.015),"FF820F")
        m.koerper((0,0,.009),(.213,.168,.013),"41322C")
        m.stab((0,0,0),(0,0,h*.26),.049,.039,"2A211E",7)
        sichtbar(m.objekt("Glutnest"),(x,y,0),start+26)
        m = Netz()
        m.stab((0,0,0),(0,0,h*.96),.046,.011,"694026",7)
        sichtbar(m.objekt("Stamm"),(x,y,0),0,start+56)
        m = Netz()
        m.stab((0,0,0),(0,0,h*.75),.032,.009,"302524",6)
        o = m.objekt("Verkohlter Stamm")
        for f in range(start+56,start+74):
            t = (f-start-56)/17
            bild(o,f,(x,y,h*.21),mass(1 if t else 0),(0,(pi/2+.24)*t*t,.47+i*2.2))
        brandherd((x-.04,y-.045,.024),.34,start,start+42)
        for j,ton in enumerate(("194B33","276637","408339","629D40")):
            z = (.21+.15*j)*h
            r = (.243-.029*j)*h
            zuendung = start+9+6*j
            for farbe,von,bis,label in [(ton,0,zuendung,"Nadeln"),("975026",zuendung+1,zuendung+10,"Versengt"),
                                         ("2D2724",zuendung+11,zuendung+24,"Verkohlt")]:
                m = Netz()
                m.stab((0,0,0),(0,0,h*.36),r,.003,farbe,7)
                o = m.objekt(label)
                sichtbar(o,(x,y,z),von,bis)
                if label=="Verkohlt":
                    bild(o,bis-10,(x,y,z),mass(1))
                    bild(o,bis,(x,y,z),mass(.11))
            if j%2==0:
                brandherd((x+.05,y-r*.61,z),.38,zuendung-3,zuendung+34)
            m = Netz()
            m.stab((0,0,0),(r,.02,.04),.019,.011,"382924",5)
            m.koerper((r,.02,.04),(.022,.015,.013),"FF820F")
            ast = m.objekt("Glühender Ast")
            a = i*1.4+j*2.5
            for f in range(zuendung+8,zuendung+33):
                t = (f-zuendung-8)/24
                fall = max(0,z*(1-(t/.72)**2))
                sprung = .035*sin(pi*anteil(t,.72,.28))
                bild(ast,f,(x+.18*t*cos(a),y+.18*t*sin(a),.021+fall+sprung),
                     mass(min(1,t*10)),(.9*t,-.55*sin(pi*t),a+t))
        funken("Kronenfunken",(x,y,h*.55),(x+.47,y-.12,h*1.21),start+18,26,.17)
    for i in range(5):
        x = -.24+.12*i
        gras(x,-.26,2+3*i)
        brandherd((x,-.26,.012),.21,1+3*i,23+3*i)
    speichern("waldbrand")


def flug():
    # Die App richtet +X jeweils auf das nächste tatsächlich getroffene Gebäude.
    beginn("Funkenflug")
    for i in range(4):
        funken("Windfunken",(0,0,.53), (1,0,.21), i*2, 15, .16+i*.038)
    speichern("funkenflug")


def brand():
    beginn("Gebäudebrand")
    for i,(x,y,z,h) in enumerate([(-.2,-.30,.09,.43),(-.32,-.17,.23,.55),
            (-.08,-.24,.33,.62),(.16,-.18,.24,.53),(.34,.04,.08,.48),(-.25,.18,.11,.44)]):
        brandherd((x,y,z),h,40+i*5,94+i*2)
        funken("Dachfunken",(x,y,z+.09),(x+.25,y-.06,z+h*1.31),54+i*5,23,.16)
        m = Netz()
        for j in range(9):
            m.koerper((u(-.096,.096),u(-.063,.063),.008),(.023,.017,.012),
                       ("FF820F","42302D","FF360C")[j%3])
        sichtbar(m.objekt("Glut"),(x,y,.011),82+i*3)
    speichern("feuer")


def gebaeudebrand(typ):
    beginn(typ)
    _,teile = bauteile(typ)
    for o in teile:
        o.rotation_mode = "XYZ"
        # Der Tragstuhl knickt zuerst ein. Ziegel rutschen zur jeweiligen Traufe ab.
        zentrum = sum((v.co for v in o.data.vertices), Vector())/len(o.data.vertices)
        o.data.transform(Matrix.Translation(-zentrum))
        if typ in (*MINEN, "grube"):
            # Das Portal bricht ein, der Fels und die Schienen bleiben erhalten.
            if o.name.startswith(("Metall","Eichenholz","Dunkel","Gold","Erz","Lehm","Eisenerz")):
                o.location = zentrum
                continue
        if typ in ("bohrturm","raffinerie","synthetik_raffinerie"):
            # Stahlgerüst und Rohre verziehen sich mit zunehmender Höhe gemeinsam.
            for f in range(66,106):
                t = anteil(f,66,39)**2
                knick = t*max(0,zentrum.z-.17)
                bild(o,f,zentrum+Vector((.29*knick*knick,0,-.31*knick)),(1,1,1-.21*t),(0,.48*knick,0))
            continue
        dach = o.name.startswith(("Dach","Ziegel","Vordach","Mühlenrad"))
        ziegel = o.name.startswith("Ziegel")
        start = (81 if dach else 69)+int((zentrum.x+.5)*7 + u(0,5))
        seite = 1 if zentrum.y > 0 else -1
        sockel = .475 if typ in MINEN and zentrum.y < -.22 else 0
        ende = Vector((zentrum.x+u(-.085,.085),zentrum.y+seite*(u(.13,.25) if ziegel else u(.02,.09)),
                       sockel+(u(.075,.16) if dach else u(.012,.053))))
        neigung = Euler((seite*u(.27,.65) if dach else seite*1.32,u(-.31,.31),u(-.28,.28)))
        if o.name.startswith("Eckstamm"):
            neigung.x = seite*u(.88,1.52)
        for f in range(start,start+17):
            t = ((f-start)/16)**2
            q = Euler(tuple(v*t for v in neigung))
            p = zentrum.lerp(ende,t)
            matrix = q.to_matrix()
            p.z = max(p.z,sockel-min((matrix@v.co).z for v in o.data.vertices))
            bild(o,f,p,mass(1),q)
    speichern("brand_"+typ)


def sabotage():
    beginn("Brandstiftung")
    m = Netz()
    m.stab((0,0,0),(0,0,.169),.011,.016,"804828")
    m.stab((0,0,.15),(0,0,.19),.022,.024,"CA9440")
    stock = m.objekt("Fackel")
    m = Netz()
    flamme(m,0,0,.13,.033)
    fl = m.objekt("Fackelflamme")
    fl.parent = stock
    weg = []
    for f in range(0,121):
        hin = anteil(f,0,26)
        wegzeit = anteil(f,47,38)
        drehung = anteil(f,43,9)
        schritt = sin(.87*f) if f<26 or 47<f<85 else 0
        weg.append((f,(-.95+.56*hin-.67*wegzeit,-.54+.19*hin-.35*wegzeit,0),
                    .34+pi*drehung,schritt,.92*sin((f-24)*.46) if 23<=f<=35 else 0))
        neigung = .1+.93*(anteil(f,32,8)-anteil(f,42,6))
        bild(stock,f,(.109,-.061,.213),mass(1),(0,neigung,0))
        bild(fl,f,(0,0,.176),mass(anteil(f,28,5)*(.92+.14*sin(f))),(0,-neigung,0))
    person("Pyromane",weg,"812B38",True,stock)
    speichern("sabotage")


if __name__=="__main__":
    waldbrand()
    flug()
    brand()
    sabotage()
    for typ in (*BETRIEBE, "lagerhuette", "huetten_2", "huetten_3", "lager", "lager_2", "lager_3",
                "bank", "geschaeftsbank"):
        gebaeudebrand(typ)
