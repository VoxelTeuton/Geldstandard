"""blender -b --factory-startup --python-exit-code 1 -P tools/blender/brandruine.py"""
import json
import sys
from math import sin, tau, pi
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from naturgefahren import Netz, bild, material, start
from ereignisdetails import kiste, mass


def brandruine():
    start()
    m = Netz()
    ruß, kohle, asche, mauer, ziegel = "161517", "372B28", "726A65", "A09588", "803F2B"

    # Unregelmäßiger Brandfleck mit hellem Aschesaum, ebener Oberseite und dunklem Kern.
    rand = [( .75, .02),(.58,.36),(.24,.50),(-.28,.47),(-.62,.39),(-.75,-.03),
            (-.66,-.32),(-.28,-.50),(.12,-.46),(.48,-.50),(.71,-.26)]
    m.mantel([[m.punkt((x*r,y*r,h)) for x,y in rand]
              for r,h in [(1,0),(.93,.021),(.79,.037)]], [asche,ruß])

    # Mauerreste und ausgebrannte Fensteröffnung an der hinteren Wand.
    for x,b,h in [(-.45,.16,.42),(-.215,.31,.16),(.025,.17,.45),(.19,.16,.24)]:
        kiste(m,(x,.254,.034+h/2),(b,.092,h),asche)
        kiste(m,(x,.254,.054+h),(b,.096,.042),kohle)
    kiste(m,(-.225,.25,.426),(.34,.107,.079),ruß)
    for i in range(3):
        kiste(m,(-.479,.14-.158*i,.036+.048*(3-i)),(.113,.158,.096*(3-i)),mauer if i==1 else asche)
    for x in (-.445,.383):
        kiste(m,(x,-.263,.08),(.226,.107,.12),ziegel)
    # Der Schlot ist oben offen. Unterschiedliche Schichten zeigen den verrußten Rand.
    for z,b,h,ton in [(.195,.232,.32,ziegel),(.386,.203,.062,kohle),(.51,.196,.194,ziegel),
                      (.646,.196,.08,kohle),(.73,.245,.09,asche)]:
        kiste(m,(.404,.197,z),(b,b,h),ton)
    for seite in (-1,1):
        kiste(m,(.404+seite*.088,.197,.798),(.064,.236,.065),kohle)
        kiste(m,(.404,.197+seite*.086,.798),(.112,.064,.065),ruß)
    kiste(m,(.404,.197,.781),(.12,.12,.02),ruß)

    # Ein Giebel steht noch. Die gebrochenen Sparren kippen in die Glut.
    for a,b,r in [
        ((-.45,-.26,.105),(-.50,-.27,.46),.065),
        ((-.50,-.28,.43),(-.412,.02,.714),.064),
        ((-.412,.02,.714),(-.447,.29,.45),.059),
        ((-.45,.02,.696),(-.17,.022,.612),.058),
        ((-.50,-.27,.425),(-.05,-.252,.092),.061),
        (( .03,.253,.454),(.21,-.293,.086),.063),
        (( .42,-.266,.091),(.541,-.309,.284),.058),
        ((-.18,.14,.114),(.352,-.35,.143),.054),
        ((-.39,-.09,.11),(.32,.08,.092),.050),
    ]:
        m.stab(a,b,r,r*.79,ruß,4)
    # Helle Bruchkanten, verstreute Dachziegel und Glutnester, von oben erkennbar.
    for i,(x,y) in enumerate([(-.58,-.06),(-.32,-.328),(-.17,.12),(.01,.057),(.55,.05),
                              (.481,-.151),(-.14,-.38),(.23,.36),(.594,-.09),(-.333,.06)]):
        m.stab((x-.05,y,.062),(x+.045,y+.035*sin(3*i),.065),.049,.06,(asche,ziegel,kohle)[i%3],4)
    for i,(x,y,w) in enumerate([(-.28,-.16,.124),(-.07,-.12,.148),(.183,.138,.082),(.333,-.087,.10),
                                (.067,-.295,.055),(-.59,.204,.047),(.399,-.352,.068)]):
        m.koerper((x,y,.061),(w,.056,.031),"FF360C")
        m.stab((x-w*.72,y,.085),(x+w*.57,y+.018,.09),.017,.012,"FF820F",4)
    ruine = m.objekt("Brandruine")

    # Kleine, versetzte Rauchfahnen. Beim Rücksprung ist die jeweilige Wolke unsichtbar.
    ton = "544F50"
    rauch = material(ton)
    rauch.surface_render_method = "BLENDED"
    rauch.node_tree.nodes["Principled BSDF"].inputs["Alpha"].default_value = .46
    for i in range(5):
        partikel = Netz()
        partikel.koerper((0,0,0),(1,.89,1.14),ton)
        wolke = partikel.objekt("Rauch_%d" % i)
        for f in range(121):
            t = (f/120+i/5)%1
            x,y = (-.19,-.12) if i%2 else (.29,.01)
            r = (.081+.122*t)*sin(pi*t)**.54
            bild(wolke,f,(x+.264*t+.055*sin(t*tau+i),y+.08*t,.124+t*.92),mass(r))
    bpy.context.scene.frame_set(0)
    out = Path(__file__).resolve().parents[2] / "assets/3d/spielbrett"
    datei = "glb/brandruine.glb"
    bpy.ops.export_scene.gltf(filepath=str(out/datei),export_format="GLB",
        export_animation_mode="SCENE",export_anim_scene_split_object=False,export_frame_range=True,
        export_force_sampling=True,export_optimize_animation_size=True,export_texcoords=False)
    # Die Trefferfläche richtet sich nach dem Mauerwerk, ohne beweglichen Rauch.
    return dict(id="BRANDRUINE",file=datei,dimensions_blender=list(ruine.dimensions),
                triangles=sum(len(p.vertices)-2 for o in bpy.context.scene.objects for p in o.data.polygons))


if __name__ == "__main__":
    pfad = Path(__file__).resolve().parents[2] / "assets/3d/spielbrett/kapitel_manifest.json"
    assets = {a["id"]:a for a in json.loads(pfad.read_text())["assets"]}
    assets["BRANDRUINE"] = brandruine()
    pfad.write_text(json.dumps({"assets":list(assets.values())},indent=2)+"\n")
