"""Aufruf im Projektstamm mit blender -b --factory-startup -P tools/blender/kapitel.py"""
from pathlib import Path
import math
import runpy
import sys
import json
import bpy
from mathutils import Vector

out = Path(__file__).resolve().parents[2] / 'assets/3d/spielbrett'
bpy.ops.wm.read_factory_settings(use_empty=True)
nur_holz = '--nur-holz' in sys.argv
nur_praeger = '--nur-praeger' in sys.argv
nur_maerkte = '--nur-maerkte' in sys.argv
nur_gebaeude = '--nur-gebaeude' in sys.argv or nur_holz or nur_praeger or nur_maerkte
gebaeude = {'MARKTPLATZ','GROSSMARKTPLATZ','BANK','LAGERHUETTE','GRUBE','STEG'}
manifest = out/'kapitel_manifest.json'
assets = {a['id']:a for a in json.loads(manifest.read_text())['assets']} if nur_gebaeude else {}
wood, dark, tile, lime, brass, steel, blue, stone, green = range(9)
palette = []
for name, rgb in zip(['Eiche','Nuss','Zinnober','Leinen','Gold','Eisen','Indigo','Granit','Apfel'],
                     ['b46d38','542f23','c7412b','fff2cb','ffbd22','758794','23588d','8b8682','83a238']):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = [pow(int(rgb[i:i+2],16)/255,2.2) for i in [0,2,4]]+[1]
    mat.use_nodes = True
    shader = mat.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Base Color'].default_value = mat.diffuse_color
    shader.inputs['Metallic'].default_value = .46 if name == 'Gold' else .55 if name == 'Eisen' else 0
    shader.inputs['Roughness'].default_value = .32 if name == 'Gold' else .57
    palette.append(mat)

def part(c,p,d,kind='box',rot=(0,0,0)):
    if kind in ('box','brett'):
        bpy.ops.mesh.primitive_cube_add(size=1,location=p)
    elif kind=='disc':
        bpy.ops.mesh.primitive_cylinder_add(vertices=12, radius=.5, depth=1,location=p)
    else:
        bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=1, radius=.5,location=p)
    obj=bpy.context.object
    obj.scale=d
    obj.rotation_euler=rot
    obj.data.materials.append(palette[c])
    if kind=='box':
        bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
        mod=obj.modifiers.new('Kanten','BEVEL')
        mod.width=min(.016,min(d)*.13)
        mod.segments=1
        bpy.ops.object.modifier_apply(modifier=mod.name)

def save(name):
    if nur_praeger or nur_holz or nur_maerkte or (nur_gebaeude and name not in gebaeude):
        bpy.ops.object.select_all(action='SELECT')
        bpy.ops.object.delete()
        return
    bpy.ops.object.select_all(action='SELECT')
    bpy.ops.object.join()
    obj=bpy.context.object
    obj.name=name
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    lo,hi=[Vector(fn(v.co[i] for v in obj.data.vertices) for i in range(3)) for fn in (min,max)]
    for v in obj.data.vertices:
        v.co-=Vector(((hi.x+lo.x)/2,(hi.y+lo.y)/2,lo.z))
    file='glb/'+name.lower()+'.glb'
    assets[name]=dict(id=name,file=file,dimensions_blender=list(hi-lo),triangles=sum(len(p.vertices)-2 for p in obj.data.polygons))
    bpy.ops.export_scene.gltf(filepath=str(out/file),export_format='GLB',export_animations=False)
    bpy.ops.object.delete()

for i in range(9):
    x,y=.41*math.cos(i*.7),.32*math.sin(i*.7)
    part(stone,(x,y,.13),(.36,.35,.29+.11*(i%3)),'gem')
    part(brass,(x,y,.23),(.23,.24,.31+.1*(i%3)),'gem')
save('VORKOMMEN_GOLD')
for i in range(3):
    part(brass,((i-1)*.33,0,.12),(.31,.67,.24))
part(brass,(0,0,.35),(.34,.62,.22))
save('ROHSTOFF_GOLD')
for i in range(11):
    part(wood,((i-5)*.11,0,.13),(.103,.49,.07))
for x in [-.5,0,.5]:
    for y in [-.22,.22]:
        part(dark,(x,y,.14),(.09,.09,.28),'disc')
for y in (-.216,.216):
    part(dark,(0,y,.062),(1.19,.065,.074),'brett')
    for x in (-.5,.5):
        part(lime,(x,y,.255),(.101,.101,.027),'disc')
for x in (-.17,.17):
    part(wood,(x,-.231,.258),(.056,.056,.29),'brett')
part(dark,(0,-.231,.39),(.417,.044,.054),'brett')
part(blue,(0,-.241,.291),(.237,.034,.165),'brett')
part(lime,(0,-.263,.29),(.104,.104,.022),'disc',(math.pi/2,0,0))
save('STEG')
part(wood,(0,0,.12),(1.3,.52,.33),'gem')
part(dark,(0,0,.57),(.037,.037,1.06),'disc')
for i in range(9):
    part(lime,(-.05-i*.029,0,.34+i*.074),(.08+.058*(8-i),.05,.082))
part(tile,(.12,0,1.01),(.24,.05,.13))
save('SEGELBOOT')
for name in ['KUTSCHE','RITTER']:
    part(wood,(0,0,.44),(.57,.23,.27),'gem')
    part(dark,(.23,0,.58),(.14,.2,.4),'box',(0,.29,0))
    part(wood,(.34,0,.72),(.26,.17,.17))
    for side in [-1,1]:
        for x in [-.18,.18]:
            part(dark,(x,.078*side,.22),(.056,.05,.44))
        if name=='KUTSCHE':
            part(dark,(-.8,side*.23,.21),(.39,.39,.066),'disc',(math.pi/2,0,0))
            part(wood,(-.45,side*.14,.33),(.77,.054,.04))
    if name=='KUTSCHE':
        part(wood,(-.8,0,.41),(.68,.42,.29))
        part(lime,(-.8,0,.57),(.76,.56,.47),'gem')
    else:
        part(steel,(0,0,.69),(.18,.22,.36))
        part(steel,(0,0,.98),(.24,.24,.26),'gem')
        part(tile,(0,0,1.12),(.12,.06,.12))
        part(blue,(0,-.14,.65),(.34,.34,.05),'disc',(math.pi/2,0,0))
        part(brass,(.12,.13,.78),(.024,.024,1.1))
    save(name)

# Die Spielansicht ersetzt die Farbe des gesamten Gewands pro Besitzer.
gewand = len(palette)
palette.append(palette[blue].copy())
palette[gewand].name = 'Spielerfarbe'
for side in [-1,1]:
    part(dark,(side*.10,side*.075,.175),(.14,.125,.33),'box',(0,-side*.22,0))
    part(dark,(.04+side*.135,side*.075,.063),(.205,.143,.126))
part(gewand,(-.045,0,.445),(.54,.54,.52),'gem')
part(gewand,(0,0,.595),(.45,.52,.33),'gem')
part(dark,(0,0,.455),(.397,.393,.07),'disc')
part(brass,(.20,0,.455),(.05,.088,.065))
part(gewand,(-.04,0,.815),(.51,.50,.53),'gem')
part(dark,(.119,0,.808),(.235,.368,.325),'gem')
for y in [-.058,.058]:
    part(lime,(.22,y,.823),(.034,.042,.034),'gem')
part(gewand,(-.115,.195,.508),(.14,.15,.30),'box',(0,.52,0))
part(dark,(-.19,.20,.38),(.142,.147,.145),'gem')
part(gewand,(.128,-.18,.625),(.34,.15,.148),'box',(0,-.32,0))
part(wood,(.334,-.186,.782),(.063,.063,.563),'disc',(0,.21,0))
part(dark,(.31,-.18,.697),(.17,.17,.17),'gem')
part(brass,(.39,-.186,1.005),(.165,.165,.135),'disc',(0,.21,0))
part(tile,(.417,-.186,1.176),(.315,.30,.412),'gem')
part(tile,(.358,-.186,1.314),(.17,.18,.31),'gem',(0,-.46,0))
part(brass,(.471,-.261,1.163),(.198,.19,.294),'gem',(0,-.16,0))
part(lime,(.492,-.318,1.124),(.12,.115,.193),'gem')
save('PYROMANE')

# Diese Gebäude verwenden dieselben Brettprofile und Dachziegel wie die Betriebe.
def marktdach(anzahl):
    # Die Giebel schauen nach außen. Jede Ziegelreihe endet auf beiden Seiten
    # an der Winkelhalbierenden zwischen diesem und dem nächsten Stand.
    breite = .236 if anzahl == 6 else .327
    tangens = math.tan(math.pi/anzahl)

    def lage(halb, unten, oben, vorne, farbe):
        profil = [(-halb,unten),(0,oben),(halb,unten)]
        ringe = [[(-vorne,y,z) for y,z in profil], []]
        for y,z in profil:
            r = abs(y)/tangens
            ringe[1].append((-r,y,z + (vorne-r)*.155))
        primitive("PROFILE", (0,0,0), {"Rings":ringe}, farbe, math.pi/2)

    lage(breite, .485, .691, .423, "Ziegelrot")
    if anzahl == 3:
        lage(breite*.731, .552, .697, .427, "Dach")
        lage(breite*.423, .620, .723, .432, "Ziegelrot")
    else:
        lage(breite*.595, .579, .716, .432, "Dach")
    lage(.038, .691, .752, .441, "Tonrot")


def marktwaage():
    schild = modell["profilbrett"](0, .029, [(-.132,.585),(.132,.585),(.098,.426),(-.098,.426)], "Kabine")
    schild.position = (0,-.433,0)
    schild.rotation_euler.z = -math.pi/2

    # Die beiden hellen Dreiecke sind die Aufhängungen der goldenen Schalen.
    def relief(x, z, breite, hoehe, farbe):
        teil = modell["cone"]((x,-.448,z), 1, 0, .021, farbe, 3)
        teil.scale = (abs(hoehe),breite,1)
        teil.rotation_euler.x = -math.pi/2
        teil.rotation_euler.y = -math.copysign(math.pi/2,hoehe)

    relief(0,.485,.018,.079,"Signal")
    modell["profilbrett"](0,.186,[(-.462,.551),(-.448,.56),(-.442,.541)],"Signal")
    for x in (-.072, .072):
        relief(x,.517,.033,.039,"Kalk")
        relief(x,.483,.044,-.029,"Signal")


def marktauslage(gross, farbe):
    if gross:
        # Für zwölf Waren im selben Dreiecksbudget genügen Oktaeder.
        ringe = [[(-1,0,0), (0,0,-1), (0,-1,0)], [(0,1,0), (1,0,0), (0,0,1)]]
        for x in (-.09,.09):
            ware = primitive("PROFILE", (x,-.45,.339), {"Rings":ringe}, farbe, x*6)
            ware.scale = (.099,.086,.084)
            ware.rotation_euler.x = -.3
            ware.rotation_euler.y = .61
    else:
        for i,x in enumerate((-.155,0,.155)):
            ware = primitive("ICOSPHERE",(x,-.444,.333),{"Radius":.08},farbe,i*.4)
            ware.scale = (1,1,.81)


def marktplatz(gross):
    anzahl = 6 if gross else 3
    cyl((0,0,.035), .8,.07,"Granit",6)
    if gross:
        # Sechs Seiten auf einer umlaufenden Holztheke. Je zwei Stände teilen
        # sich den Pfosten in ihrer gemeinsamen Ecke.
        cyl((0,0,.16),.566,.18,"Holz",6)
        cyl((0,0,.268),.602,.036,"Holzschnitt",6)
        modell["cone"]((0,0,.839),.113,0,.162,"Signal",6,math.pi/6)

    for i in range(anzahl):
        anfang = len(modell["parts"])
        if gross:
            cyl((.218,-.218*math.sqrt(3),.389),.045,.209,"Eichenholz",3)
        else:
            for x in (-.264,.264):
                box((x,-.316,.289), (.05,.057,.438), "Eichenholz")
            modell["profilbrett"](0,.567,[(-.503,.07),(-.307,.07),(-.307,.25),
                                            (-.503,.25),(-.503,.166),(-.492,.157),(-.503,.148)],"Holz")
            box((0,-.405,.268),(.613,.232,.036),"Holzschnitt")
        marktdach(anzahl)
        marktwaage()
        marktauslage(gross, ("Zinnober","Apfel","Brot")[i%3])

        # Den ganzen Stand samt Dach und Schild um die Platzmitte drehen.
        winkel = i*math.tau/anzahl
        c,s = math.cos(winkel),math.sin(winkel)
        for teil in modell["parts"][anfang:]:
            x,y,z = teil.position
            teil.position = (c*x-s*y, s*x+c*y, z)
            teil.rotation_euler.z += winkel


def grube():
    for i in range(9):
        x,y=.41*math.cos(i*.7),.32*math.sin(i*.7)
        stein = primitive("ICOSPHERE",(x,y,.13),{"Radius":.5},"Granit")
        stein.scale = (.36,.35,.29+.11*(i%3))
    # Offener Förderschacht mit überstehenden Bohlen und zwei Stämmen.
    for s in (-1,1):
        for i in range(2):
            box((0,s*.205,.246+i*.07),(.636,.044,.066),"Holzschnitt" if i else "Sand")
            box((s*.283,0,.246+i*.07),(.052,.37,.066),"Sand" if i else "Holzschnitt")
        pfosten = cyl((s*.278,0,.495),.063,.88,"Holz",6)
        pfosten.parameters["Cap Material"]="Holzschnitt"
        for ende in (-1,1):
            strebe = cyl((s*.278,ende*.127,.494),.032,.402,"Eichenholz",3)
            strebe.rotation_euler.x=ende*.51
        modell["ziegelhang"](0,0,.952,.88,.308,.67,s,spalten=2,reihen=3,bretter=1)
    modell["profilbrett"](0,.896,[(-.039,.96),(0,1.012),(.039,.96)],"Tonrot")
    # Haspel mit Handkurbel, Seil und hölzernem Förderkübel.
    cyl((0,0,.631),.044,.796,"Eichenholz",6).rotation_euler.y=math.pi/2
    cyl((0,0,.631),.093,.326,"Holzschnitt",6).rotation_euler.y=math.pi/2
    cyl((0,0,.631),.096,.082,"Metall",6).rotation_euler.y=math.pi/2
    cyl((0,-.089,.498),.012,.263,"Eichenholz",4)
    modell["cone"]((0,-.089,.347),.074,.095,.135,"Holz",6)
    box((.392,0,.541),(.048,.051,.212),"Holz")
    cyl((.445,0,.442),.026,.144,"Eichenholz",5).rotation_euler.y=math.pi/2


def muenzpraeger():
    # Offene Prägewerkstatt, links der Schmelzofen, rechts die Spindelpresse.
    box((0,0,.048),(1.24,.90,.096),"Granit")
    box((0,.24,.397),(1.05,.10,.605),"Kalk")
    for x in (-.51,.51):
        for y in (-.19,.25):
            box((x,y,.411),(.079,.079,.634),"Eichenholz")
    box((0,-.19,.69),(1.13,.09,.095),"Holz")
    for s in (-1,1):
        modell["ziegelhang"](0,.03,.976,1.204,.332,.74,s,spalten=2,reihen=2,bretter=1)
    modell["profilbrett"](0,1.22,[(-.014,.978),(.03,1.035),(.074,.978)],"Tonrot")
    box((-.32,.095,.651),(.191,.18,1.11),"Ziegelrot")
    box((-.32,.095,1.18),(.242,.23,.069),"Tonrot")
    box((-.32,.095,1.217),(.133,.12,.012),"Dunkel")
    box((-.30,-.032,.322),(.33,.378,.452),"Ziegelrot")
    box((-.30,-.223,.342),(.222,.02,.205),"Dunkel")
    box((-.30,-.228,.294),(.165,.026,.082),"Kranlack")
    box((-.30,-.27,.206),(.37,.21,.062),"Granit")
    # Stempel, Pressentisch, Handspindel und gestapelte Goldstücke.
    box((.165,-.16,.19),(.50,.37,.19),"Eichenholz")
    box((.165,-.16,.302),(.54,.405,.055),"Holzschnitt")
    for x in (.006,.324):
        box((x,-.127,.46),(.05,.07,.29),"Metall")
    box((.165,-.127,.58),(.406,.08,.063),"Baustahl")
    cyl((.165,-.127,.51),.027,.255,"Metall",6)
    cyl((.165,-.127,.409),.074,.069,"Baustahl",8)
    cyl((.165,-.127,.344),.082,.031,"Gold",8)
    for x,n in ((.04,2),(.253,3)):
        for j in range(n):
            cyl((x,-.285,.348+j*.042),.075,.036,"Gold",8)
    cyl((.126,-.314,.707),.111,.044,"Gold",12).rotation_euler.x=math.pi/2
    box((.126,-.339,.707),(.085,.012,.085),"Kupfer").rotation_euler.y=math.pi/4


def huette(bank):
    box((0,0,.044),(1,.70,.088),"Granit")
    start = len(modell["parts"])
    modell["holzhaus"](0,0,.955,.408,.088,.208,lagen=3,spalten=2,
                       oeffnungen=[(0,0,.215 if bank else .348,0,2),
                                   (0,-.30,.158,1,2),(0,.30,.158,1,2),
                                   (1,0,.17,1,2),(3,0,.17,1,2)])
    for teil in modell["parts"][start:]:
        if teil.material in {"Holzschnitt","Sand"} and teil.baugruppe=="Wand":
            teil.material = "Kalk" if bank else "Holz"
        if not bank and teil.material in {"Tonrot","Dach","Ziegelrot"}:
            teil.material = "Eichenholz"
    if bank:
        cyl((0,-.278,.441),.078,.041,"Gold",10).rotation_euler.x=math.pi/2
    else:
        for x,y,z in [(.29,-.175,.15),(.155,-.175,.15),(.25,-.175,.274)]:
            box((x,y,z),(.124,.117,.124),"Holzschnitt")
            box((x,y,z),(.025,.121,.129),"Eichenholz")


modell = runpy.run_path(str(Path(__file__).with_name("spielbrett_modelle.py")),
                        init_globals={"LIBRARY_ONLY":True})
box,cyl,primitive = (modell[key] for key in ("box","cyl","primitive"))
modell["M"].update(Granit=palette[stone], Gold=palette[brass], Zinnober=palette[tile],
                   Apfel=palette[green],
                   Brot=modell["material"]("Brot", (.67, .35, .10)))
auswahl = []
if not (nur_praeger or nur_holz):
    auswahl += [("MARKTPLATZ", lambda: marktplatz(False)), ("GROSSMARKTPLATZ", lambda: marktplatz(True))]
if not (nur_praeger or nur_maerkte):
    auswahl += [("BANK", lambda: huette(True)), ("LAGERHUETTE", lambda: huette(False)), ("GRUBE", grube)]
if not nur_maerkte:
    auswahl.append(("MUENZPRAEGER", muenzpraeger))
for name, build in auswahl:
    eintrag = modell["add"](name,name,"Kapitel",build)
    assets[name] = {k:eintrag[k] for k in ("id","file","dimensions_blender","triangles")}

if not nur_gebaeude:
    assets["BRANDRUINE"] = runpy.run_path(str(Path(__file__).with_name("brandruine.py")))["brandruine"]()
    assets["METEORITENKRATER"] = runpy.run_path(str(Path(__file__).with_name("asteroideneinschlag.py")))["brettkrater"]()
manifest.write_text(json.dumps({'assets':list(assets.values())},indent=2)+'\n')
