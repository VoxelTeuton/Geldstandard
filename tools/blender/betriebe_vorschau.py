"""Orthografische Vorschau der GLBs. Optionen nach --: oel, hof, holz, hinten, oben."""
from pathlib import Path
import math
import runpy
import sys
import bpy
from mathutils import Vector

root = Path(__file__).resolve().parents[2]
(root/'output').mkdir(exist_ok=True)
oel = [('bohrturm','Bohrturm'),('bohrinsel','Bohrinsel'),('raffinerie','Raffinerie'),
       ('synthetik_raffinerie','Synthetik-Raffinerie')]
hof = [('viehhof','Viehhof'),('angler','Fischer'),('feld','Ackerbau'),('windmuehle','Windmühle'),
       ('metzger','Metzgerei'),('baecker','Bäckerei'),('brauerei','Brauerei'),('schreiner','Schreiner'),
       ('foerster','Förster'),('ziegelbrenner','Ziegelwerk'),('synthetik_kohlewerk','Kohlewerk'),('stahlfabrik','Stahlwerk'),
       ('lehmine','Lehmmine'),('kohlemine','Kohlemine'),('eisenmine','Eisenmine'),('goldmine','Goldmine'),
       ('bank','Bank'),('geschaeftsbank','Geschäftsbank'),('lagerhuette','Lagerhütte'),('lager','Lagerhalle'),
       ('marktplatz','Marktplatz'),('grossmarktplatz','Großmarktplatz'),('steg','Steg'),('grube','Grube')]
szene = 'Oelanlagen' if 'oel' in sys.argv else 'Holz-und-Ziegel'
modelle = oel if szene == 'Oelanlagen' else hof
if "holz" in sys.argv:
    szene = "Holzbauten-Forst"
    modelle = [m for m in hof if m[0] in {
        "viehhof", "angler", "windmuehle", "metzger", "baecker", "brauerei", "schreiner"
    }]
    modelle.append((None, "Dachaufbau"))
spalten = 2 if modelle == oel else 4
zeilen = len(modelle)//spalten
bpy.ops.wm.read_factory_settings(use_empty=True)
s = bpy.context.scene
s.world = bpy.data.worlds.new('Tageslicht')
s.world.color = (.53,.59,.70)
s.render.engine = 'CYCLES'
s.cycles.samples = 18
s.cycles.use_denoising = True
s.view_settings.view_transform = 'AgX'
s.view_settings.look = 'AgX - Medium High Contrast'
s.render.resolution_x = 1600 if spalten == 2 else 2080
s.render.resolution_y = int(s.render.resolution_x*zeilen/spalten*.88)
s.render.resolution_percentage = 100
s.render.image_settings.file_format='PNG'
draufsicht = 'oben' in sys.argv
ansicht = '-Grundrisse' if draufsicht else '-Rueckseite' if 'hinten' in sys.argv else ''
s.render.filepath=str(root/'output'/(szene+ansicht+'.png'))
bpy.ops.object.light_add(type='SUN')
sonne=bpy.context.object
sonne.rotation_euler=Vector((.48,.5,-1)).to_track_quat('-Z','Y').to_euler()
sonne.data.energy=3
sonne.data.angle=.21
sonne.data.color=(1,.855,.69)
bpy.ops.object.light_add(type='SUN')
saum=bpy.context.object
saum.rotation_euler=Vector((-.5,-.88,-.75)).to_track_quat('-Z','Y').to_euler()
saum.data.energy=1.65
saum.data.angle=.39
bpy.ops.object.camera_add(location=(0,0,24) if draufsicht else (0,-24,16))
cam=s.camera=bpy.context.object
cam.rotation_euler=(0,0,0) if draufsicht else (-cam.location).to_track_quat('-Z','Y').to_euler()
cam.data.type='ORTHO'
cam.data.ortho_scale=2.48*max(spalten, zeilen*.88)
bpy.ops.mesh.primitive_plane_add(size=70,location=(0,0,-.002))
grund=bpy.data.materials.new('Kalkstein')
grund.diffuse_color=(.66,.69,.67,1)
bpy.context.object.data.materials.append(grund)
schrift=bpy.data.materials.new('Schrift')
schrift.use_nodes=True
ink=schrift.node_tree.nodes.new('ShaderNodeEmission')
ink.inputs['Color'].default_value=(.010,.029,.045,1)
schrift.node_tree.links.new(ink.outputs[0],schrift.node_tree.nodes.get('Material Output').inputs[0])
font = Path('/usr/share/fonts/dejavu-sans-fonts/DejaVuSans-Bold.ttf')


def dachaufbau():
    """Zeigt Wand, Dachbretter und Ziegel auseinandergezogen, nur in der Vorschau."""
    katalog = runpy.run_path(str(Path(__file__).with_name("spielbrett_modelle.py")),
                             init_globals={"LIBRARY_ONLY": True})
    katalog["holzhaus"](0, 0, .88, .46, 0)
    for teil in katalog["parts"]:
        if teil.kind != "PROFILE":
            continue
        if teil.material in {"Dach", "Ziegelrot", "Tonrot"}:
            teil.position = (0, 0, .42)
        elif len(teil.parameters["Rings"][0]) == 4:
            teil.position = (0, 0, .19)
    bpy.ops.object.select_all(action="DESELECT")
    obj = bpy.data.objects.new("Dachaufbau", bpy.data.meshes.new("Haus"))
    s.collection.objects.link(obj)
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    katalog["geometry_nodes"](obj, "Dachaufbau")
    bpy.ops.object.convert(target="MESH")


for i,(datei,titel) in enumerate(modelle):
    if datei is None:
        dachaufbau()
    else:
        bpy.ops.import_scene.gltf(filepath=str(root/'assets/3d/spielbrett/glb'/(datei+'.glb')))
    objekte=list(bpy.context.selected_objects)
    bpy.ops.object.empty_add()
    gruppe=bpy.context.object
    gruppe.name=titel
    for obj in objekte:
        if not obj.parent:
            obj.parent=gruppe
    gruppe.rotation_euler.z=0 if draufsicht else math.radians(205 if 'hinten' in sys.argv else 24)
    s.frame_set(9)
    bpy.context.view_layer.update()
    inv=cam.matrix_world.inverted()
    p=[inv @ obj.matrix_world @ v.co for obj in objekte if obj.type=='MESH' for v in obj.data.vertices]
    links,rechts=min(v.x for v in p),max(v.x for v in p)
    unten,oben=min(v.y for v in p),max(v.y for v in p)
    faktor=min(1.96/(rechts-links),1.69/(oben-unten),1.32)
    gruppe.scale=(faktor,)*3
    x=(i%spalten-(spalten-1)/2)*2.48
    y=((zeilen-1)/2-i//spalten)*2.48*.88
    gruppe.location=(x-faktor*(links+rechts)/2,(y+.123-faktor*(oben+unten)/2)/inv[1][1],0)
    # Beschriftung parallel zum Sensor, fern von den Schlagschatten auf der Grundfläche.
    bpy.ops.object.text_add(location=cam.matrix_world @ Vector((x,y-.863,-9)))
    label=bpy.context.object
    label.rotation_euler=cam.rotation_euler
    label.visible_shadow=False
    label.visible_diffuse=False
    label.data.body=titel
    label.data.align_x='CENTER'
    label.data.align_y='CENTER'
    label.data.size=.168
    if font.is_file():
        label.data.font=bpy.data.fonts.get('DejaVu Sans Bold') or bpy.data.fonts.load(str(font),check_existing=True)
    label.data.materials.append(schrift)
if not ansicht:
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(root/'output'/(szene+'.blend')))
bpy.ops.render.render(write_still=True)
