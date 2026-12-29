"""Blender -b --factory-startup --python-exit-code 1 -P tools/blender/industrieszenen.py

Die intakten Brettmodelle bleiben während der einründigen Betriebsstörungen erhalten.
"""
import sys
from pathlib import Path
from math import sin, cos, pi, tau, atan2, exp
import bpy
from mathutils import Vector, Matrix

sys.path.insert(0, str(Path(__file__).parent))
from naturgefahren import Netz, bild, speichern, u, fichte
from ereignisdetails import beginn, mass, dunst, kiste, person, absperrung, anteil
from gebaeudesturz import bauteile, BETRIEBE, MINEN
from baumsturz import ROOT


def erdbeben():
    beginn("Erdbeben")
    for s in (-1,1):
        p = Vector((0,0,.002))
        for i in range(8):
            m = Netz()
            d = Vector((s*.39,u(-.33,.32),0))
            r = .083-.008*i
            m.stab((0,0,0),d,r,.7*r,"302220",5)
            if i%2:
                m.stab(d*.48,d*.67+Vector((.12,s*.57,0)),r*.77,.002,"362522",5)
            o = m.objekt("Bruchkante")
            f = 9+3*i
            bild(o,f,p,mass(0))
            bild(o,f+4,p,mass(1))
            bild(o,76,p,mass(1))
            bild(o,85,p,(1,1.08,1.12))
            if i in (3,6):
                dunst("Fugenstaub",p,(s*.28,.14,.56),.22,f+3,23)
            p += d
        for i in range(9):
            m = Netz()
            r = u(.045,.127)
            m.koerper((0,0,0),(r,r*.83,r*.89),"786253")
            o = m.objekt("Kiesel")
            x,y = s*u(.92,1.82),u(-1.3,1.3)
            for f in range(0,121,2):
                t = anteil(f,5+i,31)
                nach = anteil(f,76,15)
                h = .14*abs(sin(t*pi*4))*(.2+t)+.086*sin(nach*pi)
                bild(o,f,(x+s*(.34*t+.12*nach),y+.11*t,r+h),mass(1),(t+s*nach,t*2,.4*t))
        m = Netz()
        fichte(m,0,0,1.6)
        o = m.objekt("Schwingende Fichte")
        for f in range(0,121,2):
            pendel = .19*sin(.58*f)*sin(pi*anteil(f,7,48)) + .074*sin(.5*f)*sin(pi*anteil(f,77,22))
            bild(o,f,(s*1.94,.97,.002),mass(1),(0,pendel,0))
    speichern("erdbeben")


def einsatz(mine=False):
    # Der Arbeiter weicht zurück, holt den Bock heran und stellt ihn ab.
    y = -.94 if mine else -.79
    weg = []
    for f in range(121):
        flucht = anteil(f,26,19)
        rueckkehr = anteil(f,63,29)
        schritt = sin(.96*f) if 26<f<45 or 63<f<92 else 0
        x = -.48-.48*flucht+.64*rueckkehr
        weg.append((f,(x,y+.16*(1-flucht),0),1.23+1.93*anteil(f,25,7)-3*anteil(f,54,9)
                    +1.25*anteil(f,89,6),schritt,.47*sin(f*.27)))
    person("Bergarbeiter" if mine else "Vorarbeiter",weg,"C97D28" if mine else "367794")
    absperrung((.028,y+.07,0),80)


def mine(typ):
    beginn(typ)
    _,teile = bauteile(typ)
    # Gleisübergang und Lorenmitte aus dem Grubenprofil von spielbrett_modelle.mine.
    neigung = atan2(.451,.39)
    knick = Vector((-.23,-.225,.475))
    achse = knick + Matrix.Rotation(-neigung,3,'X') @ Vector((0,.42*(.39**2+.451**2)**.5,.058))
    wagen = []
    for o in teile:
        o.rotation_mode = "XYZ"
        ort = sum((v.co for v in o.data.vertices),Vector())/len(o.data.vertices)
        stoff = o.name.split(".")[0]
        if stoff=="Holz":
            o.data.transform(Matrix.Translation(-ort))
            o.name="Stollenstütze"
            for f in range(0,61):
                t = anteil(f,20,20)
                kipp = anteil(f,30,18)**2
                bild(o,f,ort+Vector((.044*t,-.04*t,-.16*kipp)),(1,1,1-.21*kipp),
                     (kipp*.78,.15*t*sin(.7*f),0))
        elif -.08<ort.y<.15 and .26<ort.z<.51 and stoff not in ("Metall","Eichenholz"):
            o.data.transform(Matrix.Translation(-achse))
            # Im lokalen Wagenraum liegt die Ladung über der Oberkante der Mulde.
            ladung = (Matrix.Rotation(neigung,3,'X') @ (ort-achse)).z > .106
            wagen.append((o,ladung))
    assert sum(not ladung for _,ladung in wagen)==6 and len(wagen)>=8, (typ,len(wagen))
    for o,ladung in wagen:
        o.name="Lorenfüllung" if ladung else "Lore"
        for f in range(0,76):
            anstieg = anteil(f,8,21)
            fahrt = anteil(f,29,15)
            kipp = anteil(f,44,14)
            sturz = anteil(f,50,16)
            ort = achse.lerp(knick+Vector((0,0,.058)),anstieg)
            ort.y -= .364*fahrt+.218*kipp
            ort.z -= .45*sturz**2
            ort.z += .034*sin(pi*anteil(f,66,8))
            groesse = 1-anteil(f,45,5) if ladung else 1
            bild(o,f,ort,mass(groesse),(neigung*anteil(f,25,7)+1.4*kipp,.25*sturz,0))
    ton = {"eisenmine":"A96340","goldmine":"FFBF22","lehmine":"BC5941","kohlemine":"302D33"}[typ]
    for i in range(13):
        m = Netz()
        r = u(.021,.044)
        m.koerper((0,0,0),(r,r*.88,r),ton)
        o = m.objekt("Ausgeschüttete Ladung")
        dx,dy = u(-.38,.46),u(-.43,-.26)
        for f in range(42,86):
            t = anteil(f,45+i%5,18)
            roll = anteil(f,63+i%5,14)
            z = .631*(1-t*t)+r+.068*abs(sin(2*pi*roll))*(1-roll)
            bild(o,f,(-.23+dx*(t+.32*roll),-.58+dy*t,z),mass(min(t*7,1)),(2*t,5*t+roll,0))
    for i in range(27):
        m = Netz()
        r = u(.055,.118) if i>=6 else .023
        m.koerper((0,0,0),(r,r*.96,r*.86),("57483E","877565","665447")[i%3])
        o = m.objekt("Stollenbruch" if i>=6 else "Rieselstein")
        start = 32+i%12 if i>=6 else 3+i*2
        x,y = u(-.184,.184), u(-.48,-.26)
        h = .47+.86*r+(1-abs(x)/.2)*u(.035,.28) if i>=6 else .5
        for f in range(start,start+25):
            t = anteil(f,start,16)
            bild(o,f,(-.23+x*t,-.216+(y+.216)*t,.92+(.04*sin(i))+(h-.92-.04*sin(i))*t*t+
                      .036*sin(pi*anteil(f,start+16,8))),mass(min(1,t*4)),(t*i,.76*t,0))
    for i in range(7):
        dunst("Druckwelle",(-.23,-.36,.63),(u(-.43,.43),-.68,.18),.17,33+i*2,28)
    einsatz(True)
    speichern("minenunglueck_"+typ)


def leck(ort, ventil):
    # Beweglicher Flansch am Rohrstoß bzw. an der Überdruckklappe.
    m = Netz()
    m.stab((0,0,-.021),(0,0,.021),.084,.084,"B33320",8)
    m.stab((0,0,.02),(0,0,.051),.041,.039,"544B46",6)
    deckel = m.objekt("Überdruckventil" if ventil else "Rohrbruch")
    for f in range(0,121):
        t = anteil(f,28,5)
        hub = .109*t+.037*sin(f*1.8)*sin(pi*anteil(f,33,33))
        bild(deckel,f,Vector(ort)+Vector((0,0,hub)),mass(1),(t*(.33 if ventil else 1.24),0,0))
    for i in range(13):
        dunst("Dampfstrahl",ort,(.21,-.37,.64 if ventil else .35),.126,28+3*i,22,"DFE9EB",.34)


def fluss(quelle, ziel, bier=False):
    # Überlappende Tropfenpaare folgen dem gekrümmten Strahl bis zur Lache.
    ton = "E8A536" if bier else "FF820F"
    for i in range(13):
        m = Netz()
        m.koerper((0,0,0),(.035,.049,.067),ton)
        m.koerper((.028,.011,.036),(.021,.019,.032),"FFE6B7" if bier else "FFE851")
        o = m.objekt("Bierschwall" if bier else "Stahlstrom")
        for j in range(16):
            t = j/15
            p = Vector(quelle).lerp(Vector(ziel),t)
            p.z = quelle[2]+(ziel[2]-quelle[2])*t*t
            bild(o,31+i*2+j,p,mass(min(1,6*t,6*(1-t))),(t,0,0))
    for i in range(5):
        m = Netz()
        m.koerper((0,0,0),(.16,.095,.017),ton if bier else "66544E")
        ort = Vector(ziel)+Vector((.124*cos(i*2.4),.072*sin(i*2.4),0))
        o = m.objekt("Bierlache" if bier else "Erstarrter Stahl")
        bild(o,43+i*2,ort,mass(0))
        bild(o,59+i*2,ort,mass(1))
        m = Netz()
        m.koerper((0,0,0),(.153,.09,.019),"FFEFCC" if bier else "FF360C")
        o = m.objekt("Schaum" if bier else "Glühende Schmelze")
        for f,r in [(43,0),(55+i,1),(69+i,1),(104+i,0)]:
            bild(o,f,ort+Vector((0,0,.006)),mass(r))
        dunst("Dünste",ort,(.09,.04,.32),.072,45+i*6,23,"EBDFCB")


def giesserei():
    m = Netz()
    m.stab((0,0,-.105),(0,0,.075),.091,.139,"433E3B",9)
    m.stab((0,0,.075),(0,0,.084),.122,.12,"FF820F",9)
    o = m.objekt("Gießpfanne")
    for f in range(121):
        t = anteil(f,23,11)
        bild(o,f,(.347,-.36,.354),mass(1),(1.24*t+.065*sin(f)*sin(pi*anteil(f,34,27)),0,0))
    fluss((.347,-.493,.281),(.329,-.705,.018))


def fassbruch():
    for i in range(9):
        a = i*tau/9
        m = Netz()
        kiste(m,(0,0,0),(.062,.021,.205),"A76636" if i%2 else "BC8445")
        o = m.objekt("Fassdaube")
        for f in range(121):
            t = anteil(f,28,18)
            r = .09+.165*t
            bild(o,f,(.187+r*sin(a),-.436+r*cos(a),.111*(1-t)+.031*t+.17*sin(pi*t)),
                 mass(1),(t*1.57,0,-a))
    fluss((.187,-.47,.15),(.175,-.711,.016),True)


def ofen():
    m = Netz()
    kiste(m,(0,0,.103),(.255,.026,.206),"4F453D")
    kiste(m,(0,-.025,.156),(.129,.025,.031),"C28D4A")
    tuer = m.objekt("Ofentür")
    for f in range(121):
        t = anteil(f,23,9)
        bild(tuer,f,(.3,-.351,.051),mass(1),(t*1.56-.25*sin(pi*anteil(f,32,8)),0,0))
    for i in range(7):
        m = Netz()
        kiste(m,(0,0,0),(.092,.066,.048),"FF360C" if i%2 else "FF820F")
        o = m.objekt("Heißer Ziegel")
        for f in range(29+i*2,68+i*2):
            t = anteil(f,29+i*2,25)
            bild(o,f,(.3+.135*sin(i)*t,-.309-(.34+.08*cos(i))*t,
                      .17*(1-t)+.148*sin(pi*t)+.046),mass(min(1,6*t)),(t*pi,t*.53,t*i))
    for j in range(4):
        dunst("Ofendampf",(.3,-.328,.212),(.14,-.27,.39),.104,27+j*7,27)


def gestange():
    m = Netz()
    m.stab((0,0,-.42),(0,0,.36),.033,.033,"AAB2B3",7)
    kiste(m,(0,0,0),(.17,.14,.13),"EDAC24")
    o = m.objekt("Klemmendes Gestänge")
    for f in range(121):
        t = max(0,f-32)
        z = .71+.105*sin(.29*min(32,f))
        bild(o,f,(-.18,-.087,z),mass(1),(0,.22*sin(t*.71)*exp(-t*.081),0))
    for j in range(5):
        dunst("Reibrauch",(-.18,-.087,.78),(-.28,-.19,.39),.105,32+j*5,25)


def transport(typ):
    # Die Ladung rutscht vor dem Betrieb vom Bock. Nur die Ware rollt weiter.
    m = Netz()
    for x in (-.185,.185):
        for s in (-1,1):
            m.stab((x,s*.112,0),(x,0,.225),.024,.019,"774428",5)
    kiste(m,(0,0,.211),(.524,.222,.036),"CA9452")
    bock = m.objekt("Kippender Bock")
    for f in range(121):
        t = anteil(f,24,17)
        bild(bock,f,(.092,-.54-.055*t,0),mass(1),(1.06*t,0,0))
    ton = {"angler":"88B9C9","metzger":"B54B34","baecker":"F6B752","viehhof":"DFB642",
           "feld":"C69948","foerster":"966339","schreiner":"D8AB68"}.get(typ,"D1BD91")
    for i in range(4):
        m = Netz()
        if typ in ("foerster","schreiner"):
            m.stab((-.19,0,0),(.19,0,0),.049,.049,ton,6)
        elif typ=="angler":
            m.koerper((0,0,0),(.091,.027,.039),ton)
            m.stab((.063,0,0),(.11,0,0),.012,.042,"578FA5",3)
        elif typ in ("feld","viehhof"):
            kiste(m,(0,0,0),(.115,.151,.12),ton)
            kiste(m,(0,0,0),(.028,.155,.122),"99673C")
        else:
            m.koerper((0,0,0),(.064,.046,.048),ton)
        o = m.objekt("Rutschende Ladung")
        for f in range(121):
            t = anteil(f,25+i*2,22)
            r = anteil(f,47+i*2,17)
            x = .09 if typ in ("foerster","schreiner") else -.09+i*.129
            h = .28+.1*(i//2) if typ in ("foerster","schreiner") else .28
            bild(o,f,(x+.115*t*sin(2*i),-.49-.092*(i%2)-(.24+.066*i)*t,
                      h*(1-t*t)+.06*t+.066*sin(pi*r)),mass(1),(4*t+2*r,0,t*.32*sin(i)))
    for i in range(4):
        dunst("Staubwolke",(.095,-.69,.09),(.22,-.13,.37),.117,39+i*5,25,
              "F6E5CB" if typ=="baecker" else "BAA27F")


def werk(typ):
    beginn(typ)
    pfad = ROOT/"assets/3d/spielbrett/glb"/(typ+".glb")
    bpy.ops.import_scene.gltf(filepath=str(pfad))
    for obj in list(bpy.context.scene.objects):
        if obj.name.startswith(("Rauch","Flamme")):
            bpy.data.objects.remove(obj,do_unlink=True)
        elif obj.name=="Mühlenrad":
            obj.animation_data_clear()
            obj.rotation_mode = "XYZ"
            for f in range(121):
                t = max(0,f-32)
                obj.rotation_euler.y = min(32,f)*.042+.13*exp(-.094*t)*sin(.49*t)
                obj.keyframe_insert("rotation_euler",frame=f)
        elif obj.animation_data:
            bpy.context.scene.frame_set(26)
            obj.animation_data_clear()
    if typ=="stahlfabrik":
        giesserei()
    elif typ=="ziegelbrenner":
        ofen()
    elif typ=="brauerei":
        fassbruch()
    elif typ=="bohrturm":
        gestange()
    elif typ in ("raffinerie","synthetik_raffinerie","synthetik_kohlewerk"):
        ort = {"raffinerie":(-.04,.10,.78),"synthetik_raffinerie":(.025,.16,1.254),
               "synthetik_kohlewerk":(.32,.1,.989)}[typ]
        leck(ort,typ!="raffinerie")
    elif typ=="windmuehle":
        for i in range(5):
            dunst("Lagerschaden",(0,-.52,.858),(.135,-.12,.42),.095,30+i*4,24)
    else:
        transport(typ)
    einsatz()
    speichern("werksunfall_"+typ)


if __name__=="__main__":
    for typ in (sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else ("erdbeben",*BETRIEBE)):
        if typ=="erdbeben":
            erdbeben()
        elif typ in MINEN:
            mine(typ)
        elif typ!="grube":
            werk(typ)

