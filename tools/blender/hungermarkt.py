"""Leere Märkte für unversorgte Regionen. blender -b --factory-startup -noaudio -P tools/blender/hungermarkt.py"""
import json
import sys
from math import cos, pi, sin, tau
from pathlib import Path

import bpy
import bmesh

sys.path.insert(0, str(Path(__file__).resolve().parent))
from naturgefahren import Netz, start


ordner = Path(__file__).resolve().parents[2] / "assets/3d/spielbrett/glb"
haut, haar, hose, schuh = "D29971", "47312C", "484957", "33272A"


def schale(m, x, y, z):
    kreis = [(cos(tau*i/12), sin(tau*i/12)) for i in range(12)]
    m.mantel([[m.punkt((x+r*a,y+r*b,z+h)) for a,b in kreis]
              for r,h in ((.034,0),(.066,.054),(.057,.054),(.029,.013))],
             ["A46838","F2CD88","5E3B28"])


def sitzend(m, seitlich=False):
    stoff = "953D2A"
    def p(a,b,c):
        return a,b,.07+c
    for s in (-1,1):
        huefte, knie, fuss = p(.036*s,0,.055),p(.059*s,-.106,.108),p(.065*s,-.179,.025)
        if seitlich and s==1:
            knie,fuss = p(.086,-.113,.047),p(.115,-.24,.022)
        m.stab(huefte,knie,.037,.026,hose)
        m.stab(knie,fuss,.026,.017,hose)
        m.koerper(fuss,(.023,.04,.021),schuh)
        arm, ellenbogen, hand = p(s*.058,-.04,.194),p(s*.066,-.112,.125),p(s*.042,-.13,.207)
        if seitlich:
            ellenbogen,hand = (p(.12,-.033,.106),p(.162,-.05,.021)) if s==1 else (knie,p(.028,-.122,.087))
        m.stab(arm,ellenbogen,.022,.015,stoff)
        m.stab(ellenbogen,hand,.015,.013,haut)
        m.koerper(hand,(.018,.021,.022),haut)
    m.stab(p(0,0,.018),p(0,-.045,.202),.054,.064,stoff)
    if seitlich:
        m.koerper(p(.045,-.06,.245),(.06,.064,.071),haut)
        m.koerper(p(.039,-.042,.282),(.061,.067,.052),"B9AD96")
    else:
        m.koerper(p(0,-.098,.229),(.06,.064,.071),haut)
        m.koerper(p(0,-.082,.26),(.063,.067,.055),haar)
    schale(m,.035,-.278,.07)


def bettelnd(m):
    # Ein Knie am Boden, die andere Hand bietet die leere Schale an.
    def p(a,b,c):
        return a,b,.07+c
    stoff = "547588"
    for s in (-1,1):
        knie = p(s*.061,-.085,.024 if s==1 else .131)
        fuss = p(s*.06,.035 if s==1 else -.145,.021)
        m.stab(p(s*.03,0,.143),knie,.033,.026,hose)
        m.stab(knie,fuss,.026,.018,hose)
        m.koerper(fuss,(.025,.042,.022),schuh)
    m.stab(p(0,0,.117),p(-.025,-.065,.297),.065,.074,stoff)
    m.koerper(p(-.046,-.093,.353),(.061,.063,.078),haut)
    m.koerper(p(-.041,-.068,.392),(.066,.065,.059),"B6A789")
    m.stab(p(-.084,-.057,.278),p(-.126,-.17,.216),.024,.018,stoff)
    m.stab(p(-.126,-.17,.216),p(-.165,-.273,.274),.018,.014,haut)
    m.koerper(p(-.165,-.273,.274),(.03,.028,.016),haut)
    schale(m,-.165,-.273,.354)
    m.stab(p(.042,-.066,.278),p(.083,-.115,.174),.026,.018,stoff)
    m.stab(p(.083,-.115,.174),p(.016,-.138,.19),.018,.016,haut)


def kannibale(m):
    # Über dem Liegenden gebeugt. Ein Ärmel und eine Hand machen den Arm erkennbar.
    braun = "613D29"
    for s in (-1,1):
        knie = (.09*s,-.173,.186 if s==1 else .158)
        fuss = (.127*s,-.118 if s==1 else -.227,.099)
        m.stab((.038*s,-.04,.263),knie,.043,.033,hose)
        m.stab(knie,fuss,.031,.023,hose)
        m.koerper(fuss,(.035,.051,.028),schuh)
        ellenbogen = (.142*s,-.201,.28)
        hand = (.087*s,-.258,.359)
        m.stab((.08*s,-.134,.368),ellenbogen,.038,.025,braun)
        m.stab(ellenbogen,hand,.024,.022,"B8734B")
        m.koerper(hand,(.029,.03,.032),"B8734B")
    m.stab((0,-.046,.224),(0,-.137,.387),.077,.098,braun)
    m.stab((0,-.118,.361),(0,-.151,.396),.101,.086,"B93B19")
    m.koerper((0,-.197,.443),(.077,.081,.087),"B8734B")
    m.koerper((0,-.176,.484),(.085,.085,.067),"281F1B")
    for s in (-1,1):
        m.koerper((.032*s,-.266,.447),(.012,.008,.01),"271914")
    m.koerper((0,-.264,.406),(.035,.013,.024),"361B18")
    m.stab((-.14,-.25,.355),(-.048,-.273,.385),.039,.035,"796A49")
    m.stab((-.052,-.273,.385),(.148,-.272,.4),.034,.02,haut)
    m.koerper((.164,-.273,.416),(.034,.021,.036),haut)
    for i in range(4):
        m.stab((.158+i*.011,-.275,.434),(.168+i*.019,-.275,.479-.006*i),.008,.006,haut,5)
    m.stab((.153,-.277,.418),(.128,-.28,.448),.012,.007,haut)


def liegend(m):
    m.koerper((-.213,-.39,.135),(.071,.061,.063),haut)
    m.koerper((-.24,-.38,.146),(.057,.063,.063),haar)
    m.stab((-.151,-.38,.134),(.062,-.36,.121),.071,.048,"796A49")
    for s in (-1,1):
        knie = (.154,-.317+.041*s,.119)
        fuss = (.267,-.35+.042*s,.094)
        m.stab((.032,-.36+.027*s,.12),knie,.032,.024,hose)
        m.stab(knie,fuss,.024,.016,hose)
        m.koerper(fuss,(.03,.026,.022),schuh)
        if s==1:
            continue
        ellenbogen = (-.075,-.374+.091*s,.101)
        m.stab((-.138,-.38+.05*s,.13),ellenbogen,.025,.016,"796A49")
        m.stab(ellenbogen,(.036,-.38+.104*s,.092),.016,.013,haut)


def markt(quelle, ziel, gross):
    start()
    bpy.ops.import_scene.gltf(filepath=str(ordner / (quelle + ".glb")))
    stand = bpy.context.selected_objects[0]
    netz = bmesh.new()
    netz.from_mesh(stand.data)
    # Waren haben eigene Materialien. Die Theken und Waagenschilder bleiben
    # auch bei leeren Ständen erhalten.
    auslage = {"Zinnober", "Apfel", "Brot"}
    waren = [f for f in netz.faces if stand.data.materials[f.material_index].name in auslage]
    assert waren
    bmesh.ops.delete(netz, geom=waren, context="FACES")
    netz.to_mesh(stand.data)
    netz.free()
    # Bei ausgefallener Versorgung sind die Tonziegel auch von oben blasser.
    for mat in stand.data.materials:
        if mat.name in {"Dach", "Ziegelrot", "Tonrot"}:
            farbe = mat.node_tree.nodes.get("Principled BSDF").inputs["Base Color"]
            r,g,b,_ = farbe.default_value
            farbe.default_value = (.42*r, .68*g, .8*b, 1)
    m = Netz()

    def gruppe(x, y, winkel, faktor, *figuren):
        anfang = len(m.punkte)
        for figur in figuren:
            figur(m)
        c,s = faktor*cos(winkel),faktor*sin(winkel)
        for i in range(anfang, len(m.punkte)):
            a,b,z = m.punkte[i]
            m.punkte[i] = (x+c*a-s*b, y+s*a+c*b, .07+faktor*(z-.07))

    if gross:
        # Am umlaufenden Tresen bleibt ein schmaler Streifen Pflaster.
        gruppe(.10,-.58,-pi/2,.59,lambda m: sitzend(m, seitlich=True))
        gruppe(.075,.573,-pi/2,.51,bettelnd)
    else:
        # Die drei Zugänge zwischen den Theken weisen nach außen.
        gruppe(-.34,-.196,-pi/3,.78,sitzend)
        gruppe(.34,-.196,pi/3,.78,bettelnd)
        gruppe(0,.333,pi,.69,kannibale,liegend)
    anzahl = 6 if gross else 3
    for i in range(anzahl):
        winkel = i*tau/anzahl
        schale(m,.444*sin(winkel),-.444*cos(winkel),.286)
    m.objekt("Am leeren Stand")
    bpy.ops.object.select_all(action="SELECT")
    bpy.context.view_layer.objects.active = stand
    bpy.ops.object.join()
    stand.name = ziel.upper()
    bpy.context.view_layer.update()
    bpy.ops.export_scene.gltf(filepath=str(ordner / (ziel+".glb")),export_format="GLB",export_animations=False)
    return [round(v, 6) for v in stand.dimensions]


manifest = ordner.parent / "lager_manifest.json"
daten = json.loads(manifest.read_text())
for eintrag in daten["assets"]:
    ziel = eintrag["id"].lower()
    if ziel in ("marktplatz_unversorgt", "grossmarktplatz_unversorgt"):
        eintrag["dimensions_blender"] = markt(ziel.removesuffix("_unversorgt"), ziel, ziel.startswith("gross"))
manifest.write_text(json.dumps(daten, indent=2) + "\n")
