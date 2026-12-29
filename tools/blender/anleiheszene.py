"""Drehbares Lehrmodell. Aufruf: blender -b --factory-startup -P tools/blender/anleiheszene.py"""
from math import atan2, cos, sin, tau, pi
from pathlib import Path
import bpy
from mathutils import Matrix, Vector

wurzel = Path(__file__).resolve().parents[2]
katalog = wurzel / "assets/3d/spielbrett/glb"
ziel = wurzel / "apps/android/src/main/assets/tutorial/anleihe.glb"
ziel.parent.mkdir(parents=True, exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
szene = bpy.context.scene
szene.render.fps = 24
szene.frame_start, szene.frame_end = 0, 144
schrift = bpy.data.fonts.load("/usr/share/fonts/liberation-serif-fonts/LiberationSerif-Bold.ttf")
materialien = {}
teile = []
gold, messing, weiss, stein, sand = "FFBD45", "B86328", "FFF3D2", "E4C798", "C09663"
blau, dunkel, gruen, rot, holz = "213756", "13202A", "10695C", "BC3525", "733D27"
haut, bart, gras = "F6A46A", "482123", "47814C"
stahl, chrom = "788C9B", "D6E4E6"
vorn = (pi/2, 0, 0)


def material(farbe):
    if farbe not in materialien:
        m = bpy.data.materials.new(farbe)
        m.use_nodes = True
        shader = m.node_tree.nodes.get("Principled BSDF").inputs
        shader["Base Color"].default_value = [pow(i / 255, 2.2) for i in bytes.fromhex(farbe)] + [1]
        shader["Metallic"].default_value = .55 if farbe in (stahl, chrom) else .32 if farbe in (gold, messing) else 0
        shader["Roughness"].default_value = .5 if farbe in (gold, messing) else .82
        materialien[farbe] = m
    return materialien[farbe]


def teil(farbe, mass):
    o = bpy.context.object
    o.scale = mass
    o.data.materials.append(material(farbe))
    teile.append(o)
    return o


def block(p, mass, farbe, rund=0, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cube_add(size=1, location=p, rotation=rot)
    o = teil(farbe, mass)
    if rund:
        bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
        b = o.modifiers.new("Kante", "BEVEL")
        b.width, b.segments = rund, 2
        bpy.ops.object.modifier_apply(modifier=b.name)
    return o


def rund(p, r, h, farbe, r2=None, rot=(0, 0, 0), n=20):
    bpy.ops.mesh.primitive_cone_add(vertices=n, radius1=r, radius2=r if r2 is None else r2,
                                    depth=h, location=p, rotation=rot)
    return teil(farbe, (1, 1, 1))


def kugel(p, mass, farbe, fein=2):
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=fein, location=p)
    return teil(farbe, mass)


def stab(a, b, r, farbe, r2=None):
    a, b = Vector(a), Vector(b)
    return rund((a+b)/2, r, (b-a).length, farbe, r2, (b-a).to_track_quat("Z", "Y").to_euler(), 12)


def text(p, wort, breite, farbe):
    bpy.ops.object.text_add(location=p, rotation=vorn)
    o = bpy.context.object
    o.data.body, o.data.font = wort, schrift
    o.data.align_x, o.data.align_y = 'CENTER', 'CENTER'
    o.data.resolution_u = 3
    bpy.ops.object.convert(target="MESH")
    f = breite / o.dimensions.x
    teil(farbe, (f, f, f))


def gruppe(name, ursprung=(0, 0, 0)):
    """Bewegliche Baugruppen mit lokalem Drehpunkt, feste Teile gemeinsam exportieren."""
    bpy.ops.object.select_all(action="DESELECT")
    for t in teile:
        t.select_set(True)
    bpy.context.view_layer.objects.active = teile[0]
    if len(teile) > 1:
        bpy.ops.object.join()
    teile.clear()
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
    szene.cursor.location = ursprung
    bpy.ops.object.origin_set(type='ORIGIN_CURSOR')
    o = bpy.context.object
    o.name = name
    # Importierte GLBs verwenden Quaternionen. Die Keyframes und die Ausrichtung
    # aller Baugruppen werden in diesem Skript als Eulerwinkel gesetzt.
    o.rotation_mode = "XYZ"
    return o


def regelbuch(modell, ort, skala, neigung=0):
    """Übernehme Geometrie, Materialien und lokale Transformationen aus dem Katalog."""
    bpy.ops.import_scene.gltf(filepath=str(katalog / (modell + ".glb")))
    matrix = Matrix.Translation(ort) @ Matrix.Rotation(neigung, 4, 'X') @ Matrix.Diagonal((*skala, 1))
    for o in bpy.context.selected_objects:
        if o.type == "MESH":
            o.matrix_world = matrix @ o.matrix_world
            teile.append(o)


def schild(x, y, z, breite, titel, farbe):
    block((x, y, z), (breite, .095, .56), gold, .033)
    block((x, y-.053, z), (breite-.044, .035, .512), farbe, .015)
    text((x, y-.075, z+.01), titel, breite-.154, weiss)


def eingang(y, breite, unten, oben):
    """Doppeltür vor der Glasfläche. Beide Flügel und Griffe liegen auf der Platzseite."""
    h = oben-unten
    z = unten+h/2
    block((0, y, z), (breite+.12, .09, h+.045), gold, .018)
    for seite in (-1, 1):
        x = seite * breite/4
        block((x, y-.058, z), (breite*.49, .067, h), holz, .018)
        block((x, y-.098, z+.10*h), (breite*.35, .02, h*.61), dunkel, .01)
        stab((seite*.069, y-.144, z-.12), (seite*.069, y-.144, z+.12), .024, gold)
    block((0, y-.064, oben), (breite+.24, .26, .08), weiss, .014)


def bankmodell(modell, massstab, schwelle, gesims, geschosshoehe):
    """Alle drei Achsen im gleichen Maßstab, nur Geschossgrenzen an Türen anpassen."""
    regelbuch(modell, (0, 0, 0), (massstab,)*3)
    o = teile[-1]
    o.data.transform(o.matrix_world)
    o.matrix_world = Matrix.Identity(4)
    # Der Anteil des Erdgeschosses an der festen Gesamthöhe muss für den
    # Durchgang reichen. Grundriss und Dachspitze bleiben am skalierten Ort.
    spitze = max(v.co.z for v in o.data.vertices)
    unten, oben = schwelle * massstab, gesims * massstab
    aufschlag = geschosshoehe - (oben - unten)
    for punkt in o.data.vertices:
        z = punkt.co.z
        anteil = min((z-unten)/(oben-unten), (spitze-z)/(spitze-oben))
        punkt.co.z += aufschlag * max(0, anteil)
    o.data.update()
    return unten, unten+geschosshoehe


def bankbau(zentral):
    # Die Regelbuchgebäude schauen lokal in Richtung -Y.
    if zentral:
        k = mass_zentral
        unten, oben = bankmodell("zentralbank", k, .32, .67, 3.35)
        eingang(-.465*k-.025, 2.12, unten, unten+2.96)
        schild(0, -.595*k-.026, oben+.21, 4.65, "ZENTRALBANK", blau)
        for i in range(3):
            block((0, -.765*k-.196+.20*i, .10+.098*i), (1.96, .24, .20+.196*i), stein, .018)
        name, ort, drehung = "Zentralbank", (links, 0, huegel), pi/2
    else:
        k = mass_filiale
        unten, oben = bankmodell("geschaeftsbank", k, .156, .71, 3.40)
        eingang(-.36*k-.021, 1.59, unten, unten+3.00)
        schild(0, -.45*k-.026, oben+.19, 3.86, "GESCHÄFTSBANK", gruen)
        for i in range(2):
            block((0, -.535*k-.22+.204*i, .086+.086*i), (1.58, .24, .172+.172*i), stein, .012)
        name, ort, drehung = "Geschäftsbank", (rechts, 0, 0), -pi/2
    # Seitenpfeiler in lokalen Bankkoordinaten, damit sie an der Fassade bleiben.
    wand = k*(.71 if zentral else .525)
    basis = k*(.22 if zentral else .156)
    for seite in (-1, 1):
        for abstand in ((-.40, -.27, .27, .40) if zentral else (-.32, .32)):
            block((seite*wand, abstand*k, (basis+oben)/2),
                  (.056*k, .067*k, oben-basis), "E2E9DD")
        if zentral:
            # Beide Inschriften nach außen drehen, damit das M lesbar bleibt.
            rund((seite*(wand+.018), 0, 2.81), .67, .069, gold, rot=(0, pi/2, 0), n=8)
            text((seite*(wand+.058), 0, 2.81), "M", .864, blau)
            teile[-1].rotation_euler.z = seite*pi/2
    haus = gruppe(name)
    haus.location = ort
    haus.rotation_euler.z = drehung


def grasberg():
    # Plateau für Gebäude und Pult, nach rechts abfallende grasbewachsene Böschung.
    kanten = [(-8.40, -4.11), (-8.13, -4.38), (-1.79, -4.38), (-.61, -2.55),
              (.18, -1.96), (.34, -.81), (.34, .81), (.27, 1.75), (-.62, 2.64),
              (-1.79, 4.38), (-8.13, 4.38), (-8.40, 4.11)]
    punkte, flaechen = [], []
    n = len(kanten)
    for j, (z, dx, dy) in enumerate(((0, 1.15, 1.06), (.28, .85, 1.046),
                                     (.76, .25, 1.025), (.96, .025, 1.01), (1, 0, 1))):
        for i, (x, y) in enumerate(kanten):
            punkte.append((x+dx*min(1, (x+8.40)/6), y*dy, z*huegel))
            if j:
                a = (j-1)*n+i
                b = (j-1)*n+(i+1)%n
                flaechen.append((a, b, b+n, a+n))
    flaechen.append(tuple(range(4*n, 5*n)))
    mesh = bpy.data.meshes.new("Bankhügel")
    mesh.from_pydata(punkte, [], flaechen)
    for farbe in ("685139", "4F7837", "629443", "85AF50", "96BC60"):
        mesh.materials.append(material(farbe))
    for f in mesh.polygons:
        f.material_index = f.index//n
    berg = bpy.data.objects.new("Anhöhe", mesh)
    szene.collection.objects.link(berg)
    teile.append(berg)


huegel = 1.30
# Beide Häuser wachsen von der Treppe aus nach hinten. Die freie Fläche
# zwischen den Bankern bleibt so unabhängig vom Gebäudemaßstab erhalten.
mass_zentral, mass_filiale = 4.12, 3.43
links = -1.86 - .765*mass_zentral
rechts = 3.56 + .535*mass_filiale
platzmitte = -.5
for z, w, d, h, f in ((-.36, 16.56, 9.66, .34, dunkel), (-.18, 16.62, 9.72, .085, gold),
                      (-.078, 16.54, 9.63, .138, gruen)):
    block((platzmitte, 0, z), (w, d, h), f, h*.44)
for i in range(-8, 8):
    for j in range(-5, 5):
        block((platzmitte+i+.5, (j+.5)*.92, -.046), (.995, .914, .09),
              "D1B388" if (i+j)%2 else stein, .024)
grasberg()
for i in range(8):
    z = huegel*(8-i)/8
    block((.49+.168*i, 0, z/2), (.184, 1.54, z), sand, .014)
    block((.49+.168*i, 0, z-.022), (.192, 1.57, .047), weiss, .01)
for x, y, z in ((-1.48, -1.94, huegel), (-1.46, 1.94, huegel), (6.51, -3.09, 0),
                (6.51, 3.09, 0), (4.11, 3.09, 0)):
    if y < 0:
        for i in range(3):
            kugel((x+.26*(i if x < 0 else i-1), y, z+.15), (.24, .24, .19), gras)
        continue
    rund((x, y, z+.15), .22, .3, holz, .26)
    rund((x, y, z+.3), .28, .07, messing)
    rund((x, y, z+.46), .07, .42, holz)
    kugel((x, y, z+1.02), (.32, .32, .59), gras)
    if x < 0:
        continue
    for j in range(2):
        kugel((x-.38-j*.31, y, z+.166), (.26, .26, .25), "6D993F")

gruppe("Bankplatz")
bankbau(True)
bankbau(False)


def platzieren(name, objekte, p):
    wurzelobjekt = bpy.data.objects.new(name, None)
    szene.collection.objects.link(wurzelobjekt)
    wurzelobjekt.location = p
    for o in objekte:
        o.parent = wurzelobjekt


# Gemeinsame lokale Koordinaten für beide Figuren und ihre beweglichen Teile.
fest = set(szene.objects)
kugel((-1.98, -1.43, .006), (.59, .46, .018), "638F42")
# Seitlich auf dem flachen Plateau, außerhalb von Treppe und Kurbelbahn.
# Die Banderole der Katalogbündel reicht in lokalen Koordinaten bis z = 0.
for x, y in ((-1.48, -2.37), (-1.69, -2.76)):
    regelbuch("katalog_mark", (x, y, 0), (2.4,)*3)

gruppe("Markbündel und Standfläche")
# Das Pult zeigt nach +X. Die Walzen und die Kurbel bleiben auf den Drucker ausgerichtet.
for z, w, h, f in ((.08, 1.12, .16, dunkel), (.55, 1.02, .87, blau),
                    (.99, 1.13, .07, gold), (1.065, 1.16, .092, holz)):
    block((-1.02, -1.22, z), (w, .91, h), f, .025)
for r, y, f in ((.271, -1.69, gold), (.223, -1.714, blau)):
    rund((-1.02, y, .554), r, .038, f, rot=vorn, n=32)
text((-1.02, -1.74, .55), "M", .296, gold)
tisch = gruppe("Druckertisch", (-1.02, -1.22, 0))
tisch.rotation_euler.z = pi/2
for y in (-1.59, -.85):
    block((-1.064, y, 1.4), (.48, .094, .6), stahl, .044)
    for z in (1.293, 1.637):
        rund((-1.064, y, z), .215, .13, chrom, rot=vorn)
        rund((-1.064, y, z), .128, .15, dunkel, rot=vorn)
        rund((-1.064, y, z), .062, .19, gold, rot=vorn)
block((-.85, -1.22, 1.449), (.406, .5, .012), "94ED83")
block((-.604, -1.22, 1.414), (.361, .65, .041), stahl, .013)
gruppe("Walzenlager")

walzen = []
for i in range(2):
    rund((0, 0, 0), .165, .673, stahl, rot=vorn, n=32)
    for y in (-.297, .297):
        rund((0, y, 0), .169, .052, chrom, rot=vorn, n=32)
    for j in range(4):
        a = j*pi/2
        stab((.16*cos(a), -.274, .16*sin(a)), (.16*cos(a), .274, .16*sin(a)), .011, chrom)
    walzen.append(gruppe("Druckwalze"))

# Die Hand sitzt auf dem Griff der unteren Walze.
kurbel = .251
rund((0, 0, 0), .081, .134, messing, rot=vorn)
block((-kurbel/2, -.06, 0), (kurbel+.065, .065, .077), chrom, .021)
rund((-kurbel, -.181, 0), .053, .255, holz, rot=vorn)
rad = gruppe("Handkurbel")


def mann(s, jacke, haar, hemd):
    # Der Drucker greift mit dem vorderen Arm zur Kurbel. Der Bankier hält
    # die Urkunde mit dem hinteren Arm, damit der Text sichtbar bleibt.
    for d in (-1, 1):
        block((.21*d, -.094, .117), (.32, .56, .215), dunkel, .092)
        stab((.21*d, 0, .17), (.157*d, 0, 1.01), .145, blau, .184)
    kugel((0, 0, .94), (.361, .232, .214), blau)
    rund((0, 0, 1.318), .369, .76, jacke, .417).scale.y = .68
    rund((0, 0, 1.62), .242, .24, weiss, .299).scale.y = .98
    for d in (-1, 1):
        stab((d*.241, -.174, 1.685), (d*.06, -.27, 1.316), .073, jacke, .027)
    stab((0, -.289, 1.644), (0, -.304, 1.411), .055, rot, .082)
    for i in range(3):
        kugel((0, -.265, 1.037+i*.124), (.035, .024, .035), gold)
    rund((0, 0, 1.765), .159, .25, haut)
    schulter = (.339, 0, 1.551)
    if s == 1:
        ellbogen, hand = (.505, 0, 1.20), (.47, -.203, 1.147)
        ansatz = Vector((-.324, -.182, 1.55))
    else:
        ellbogen, hand = (.565, .074, 1.175), (.382, -.27, 1.035)
        ansatz = Vector((-.36, 0, 1.55))
    stab(schulter, ellbogen, .158, hemd, .131)
    kugel(schulter, (.16,)*3, hemd)
    kugel(ellbogen, (.13,)*3, hemd)
    stab(ellbogen, hand, .124, hemd, .091)
    kugel(hand, (.122, .12, .14), haut)
    kugel(ansatz, (.167,)*3, hemd)
    koerper = gruppe("Drucker" if s == 1 else "Bankier")
    koerper.location = (-s*1.98, -1.43 if s == 1 else -1.23, 0)
    koerper.rotation_euler.z = .95 if s == 1 else -.63
    start = koerper.location + koerper.rotation_euler.to_matrix() @ ansatz
    kugel((0, 0, 0), (.428, .401, .489), haut, 3)
    kugel((0, .118, .14), (.455, .402, .414), haar)
    for d in (-1, 1):
        kugel((d*.409, .002, -.036), (.081, .085, .116), haut)
        kugel((d*.355, -.11, .13), (.077, .105, .208), haar)
        kugel((d*.165, -.37, .007), (.044, .029, .069), dunkel)
        kugel((d*.154, -.395, .026), (.015,)*3, weiss)
        kugel((d*.161, -.36, .132), (.091, .022, .025), haar)
        if s == 1:
            kugel((d*.091, -.391, -.156), (.118, .063, .056), haar).rotation_euler.y = d*.29
        else:
            stab((0, -.373, -.193), (.1*d, -.354, -.164), .012, bart)
    kugel((0, -.401, -.078), (.08, .08, .073), "E98756")
    if s == 1:
        kugel((0, -.115, .267), (.5, .493, .073), dunkel)
        kugel((0, .003, .349), (.476, .442, .227), gruen)
        rund((0, 0, .261), .45, .053, gold)
    else:
        rund((0, 0, .299), .548, .076, dunkel)
        rund((0, 0, .515), .415, .399, blau, .457)
        rund((0, 0, .389), .431, .1, rot)
        rund((0, 0, .722), .463, .036, dunkel)
    kopf = gruppe("Kopf")
    kopf.location = (-s*1.98, -1.43 if s == 1 else -1.23, 2.19)
    rund((0, 0, .5), .153, 1, hemd, .113)
    oben = gruppe("Oberarm")
    rund((0, 0, .5), .105, 1, haut if s == 1 else jacke, .085)
    rund((0, 0, .12 if s == 1 else .84), .125, .19, weiss)
    unten = gruppe("Unterarm")
    kugel((0, 0, 0), (.12,)*3, hemd)
    gelenk = gruppe("Ellenbogen")
    kugel((0, 0, 0), (.135, .119, .137), haut)
    kugel((-.081*s, -.06, .063), (.065, .072, .077), haut)
    faust = gruppe("Hand")
    return kopf, oben, unten, gelenk, faust, start


drucker = mann(1, gruen, bart, weiss)
platzieren("Druckerei", set(szene.objects)-fest, (.82, 1.43, huegel))
fest = set(szene.objects)
kugel((1.98, -1.23, .006), (.59, .46, .018), sand)
gruppe("Schatten Bankier")
bankier = mann(-1, blau, "74635B", blau)
regelbuch("katalog_anleihe", (0, 0, 0), (1.174,)*3, pi/2)
# Die stilisierte Titelzeile des Katalogs trägt hier zusätzlich den lesbaren Namen.
block((0, -.070, .339), (.739, .016, .158), gruen)
text((0, -.083, .34), "ANLEIHE", .679, weiss)
urkunde = gruppe("Anleihe")
platzieren("Bankier mit Urkunde", set(szene.objects)-fest, (.82, 1.23, 0))


def banknote():
    """Grüne Banknote mit gebogenen Enden und beidseitig lesbarer Schrift."""
    mesh = bpy.data.meshes.new("Druckbogen")
    spalten = [(-.39, .061), (-.36, .043), (-.316, .015), (-.264, 0),
               (.264, 0), (.316, -.015), (.36, -.043), (.39, -.061)]
    punkte = [(x, y, z) for x, z in spalten for y in (-.192, -.16, .16, .192)]
    mesh.from_pydata(punkte, [], [(j, j+4, j+5, j+1) for j in range(len(punkte)-4) if j%4 != 3])
    for farbe in (gruen, "94ED83", "2AB95B"):
        mesh.materials.append(material(farbe))
    for f in mesh.polygons:
        i, k = divmod(f.index, 3)
        f.material_index = 0 if i in (0, len(spalten)-2) or k != 1 else 2 if i in (1, 5) else 1
    o = bpy.data.objects.new("Geldschein", mesh)
    szene.collection.objects.link(o)
    teile.append(o)
    for seite in (1, -1):
        text((0, 0, seite*.004), "Mark", .518, "062D1F")
        teile[-1].rotation_euler.x = 0 if seite == 1 else pi
    return gruppe("Geldschein")


# Zwanzig statt zehn Scheine je Serie, alle mit demselben Netz und Aufdruck.
scheine_pro_serie = 20
muster = banknote()
scheine = [muster]
for _ in range(scheine_pro_serie-1):
    kopie = muster.copy()
    szene.collection.objects.link(kopie)
    scheine.append(kopie)


def bild(o, p, winkel=(0, 0, 0), mass=None):
    o.location, o.rotation_euler = p, winkel
    o.keyframe_insert(data_path="location", frame=frame)
    o.keyframe_insert(data_path="rotation_euler", frame=frame)
    if mass is not None:
        o.scale = mass
        o.keyframe_insert(data_path="scale", frame=frame)


def arm(person, s, hand):
    kopf, oben, unten, gelenk, faust, start = person
    # Der Höhenunterschied bestimmt die Blickrichtung der beiden Männer.
    blick = atan2(huegel, 3.96)
    bild(kopf, kopf.location, (s*blick+.052*sin(tau*t+s), 0, s*(1.18+.08*cos(tau*t))))
    ende = Vector(hand)
    # Feste Segmentlängen. Die Beugeebene zeigt beim Kurbeln vor das Pult,
    # beim Vorzeigen nach außen hinter die Urkunde. Beide Ellenbogen hängen tief.
    if s == 1:
        oberarm, unterarm = .63, .65
        pol = Vector((0, -.52, -1))
    else:
        oberarm, unterarm = .52, .56
        pol = Vector((-.65, .4, -1))
    abstand = (ende-start).length
    assert abs(oberarm-unterarm) < abstand < oberarm+unterarm, "Griff außerhalb der Reichweite"
    richtung = (ende-start)/abstand
    quer = (pol - richtung*pol.dot(richtung)).normalized()
    entlang = (abstand**2 + oberarm**2 - unterarm**2) / (2*abstand)
    mitte = start + richtung*entlang + quer*(oberarm**2 - entlang**2)**.5
    for o, a, b in ((oben, start, mitte), (unten, mitte, ende)):
        bild(o, a, (b-a).to_track_quat("Z", "Y").to_euler(), (1, 1, (b-a).length))
    bild(gelenk, mitte)
    bild(faust, ende)


for frame in range(145):
    t = frame/144
    a = 9*tau*t
    for i, walze in enumerate(walzen):
        bild(walze, (-1.064, -1.22, 1.293+i*.344), (0, a if i == 0 else -a, 0))
    bild(rad, (-1.064, -1.731, 1.293), (0, a, 0))
    arm(drucker, 1, (-1.064-kurbel*cos(a), -1.908, 1.293+kurbel*sin(a)))
    u = .5-.5*cos(tau*t)
    # Vorderseite der Urkunde (-Y) auf den Kopf des Zentralbankers ausrichten.
    ort = Vector((1.15-.27*u, -1.34, 1.48+.24*u))
    zielpunkt = drucker[0].location + drucker[0].parent.location - urkunde.parent.location
    blickachse = zielpunkt - ort
    winkel = -atan2(blickachse.z, blickachse.xy.length)
    bild(urkunde, ort, (winkel, 0, atan2(blickachse.x, -blickachse.y)))
    griff = urkunde.rotation_euler.to_matrix() @ Vector((-.471, -.045, -.07))
    arm(bankier, -1, ort + griff)
    # Zwei Druckserien pro Schleife. Unterschiedlicher Auftrieb und seitliche Drift
    # verteilen die Blätter hinter der Urkunde, ohne die Schrift zu verdecken.
    for i, schein in enumerate(scheine):
        phase = i*2.4
        zeit = (frame-i*3) % 72
        f = min(zeit/41, 1)
        schub = (2.08+.43*cos(phase)) * (1-(1-f)**2)
        flug = huegel+1.46+(1.47+.93*sin(phase))*4*f*(1-f) - (huegel+1.406)*f*f
        quer = -1.22+(1.02+.72*cos(phase))*f+.55*sin(phase+f*8)*sin(pi*f)
        flatter = min(1, f*6)
        faktor = max(.001, min(1, zeit/4, (49-zeit)/6))
        bild(schein, (.05+schub, quer+1.43, flug),
             (flatter*(pi/2+phase % pi+f*tau*.84), -.76*sin(2*pi*f), .44*sin(phase+9*f)*flatter),
             (faktor,)*3)

platzieren("Diorama", [o for o in szene.objects if o.parent is None], (-platzmitte, 0, 0))
szene.frame_set(0)
bpy.ops.export_scene.gltf(filepath=str(ziel), export_format="GLB", export_animation_mode="SCENE",
                          export_anim_scene_split_object=False, export_frame_range=True, export_force_sampling=True, export_optimize_animation_size=True)
