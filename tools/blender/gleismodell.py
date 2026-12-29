"""Gemeinsame Körper, Materialien und GLB-Ausgabe der beiden Hallengeneratoren."""
import math
from pathlib import Path

import bmesh
import bpy

OUT = Path(__file__).resolve().parents[2] / "assets/3d/spielbrett"
MATERIALS = {}
STEP = math.tau / 6


def vorbereiten(**zusatzfarben):
    (OUT / "glb").mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    MATERIALS.clear()
    farben = {
        "Ziegel": (.575, .148, .060), "Klinker": (.386, .077, .035),
        "Moertel": (.42, .30, .218), "Eichenholz": (.19, .069, .028),
        "Stahlblech": (.108, .213, .312), "Stehfalz": (.402, .565, .663),
        "Sandstein": (.86, .73, .51), "Gesims": (.98, .93, .77),
        "Dach": (.56, .125, .055), "Stahl": (.055, .105, .135),
        "Glas": (.085, .27, .33), "Gold": (.99, .56, .08), "Spielerfarbe": (.03, .37, .40),
    }
    farben.update(zusatzfarben)
    for name, rgb in farben.items():
        mat = bpy.data.materials.new(name)
        mat.diffuse_color = (*rgb, 1)
        mat.use_nodes = True
        shader = mat.node_tree.nodes["Principled BSDF"]
        shader.inputs["Base Color"].default_value = (*rgb, 1)
        blech = name in {"Stahlblech", "Stehfalz"}
        shader.inputs["Metallic"].default_value = .68 if blech else 0
        shader.inputs["Roughness"].default_value = .39 if blech else .73
        MATERIALS[name] = mat


class Modell:
    def __init__(self):
        self.vertices, self.faces, self.colors = [], [], []
        self.angle = 0

    def punkte(self, koordinaten):
        i = len(self.vertices)
        c, s = math.cos(self.angle), math.sin(self.angle)
        self.vertices.extend((c*x - s*y, s*x + c*y, z) for x, y, z in koordinaten)
        return i

    def ringe(self, a, b, farbe):
        """Zwei gleich aufgebaute Polygone zu einem geschlossenen Körper verbinden."""
        i = self.punkte(a + b)
        n = len(a)
        self.faces += [list(range(i, i+n)), list(range(i+n, i+2*n))]
        for j in range(n):
            k = (j+1) % n
            self.faces.append((i+j, i+k, i+k+n, i+j+n))
        self.colors.extend([farbe] * (n+2))

    def profil(self, start, ende, yz, farbe):
        self.ringe([(start, y, z) for y, z in yz], [(ende, y, z) for y, z in yz], farbe)

    def quader(self, x, y, z, lang, breit, hoch, farbe):
        a, b = y-breit/2, y+breit/2
        u, v = z-hoch/2, z+hoch/2
        self.profil(x-lang/2, x+lang/2, [(a, u), (b, u), (b, v), (a, v)], farbe)

    def ziegelwand(self, x, breite, unten, oben, lagen, spalten, y=0):
        """Halbsteinverband mit zurückliegenden Fugen auf der lokalen +X-Seite."""
        self.quader(x-.003, y, (unten+oben)/2, .036, breite, oben-unten, "Moertel")
        hoehe = (oben-unten)/lagen
        for reihe in range(lagen):
            z = unten + (reihe+.5)*hoehe
            for i in range(spalten + reihe % 2):
                a = (i-.5*(reihe % 2))/spalten
                links = (max(0, a)-.5)*breite
                rechts = (min(1, a+1/spalten)-.5)*breite
                ton = "Klinker" if (i+2*reihe) % 4 == 1 else "Ziegel"
                # Die Rückseite liegt im Mörtel. Ein gemeinsamer innerer Punkt
                # schließt die vier Flanken mit sechs Dreiecken je Sichtziegel.
                a, b = y+links+.0025, y+rechts-.0025
                dz = (hoehe-.005)/2
                front = x+.0215
                v = self.punkte([(front,a,z-dz), (front,b,z-dz), (front,b,z+dz),
                                 (front,a,z+dz), (x, (a+b)/2, z)])
                self.faces.append((v, v+1, v+2, v+3))
                self.faces.extend((v+j, v+(j+1)%4, v+4) for j in range(4))
                self.colors.extend([ton]*5)

    def fensterband(self, x, breite, oben):
        """Ziegelsockel mit drei offenen Oberlichtern zwischen den Stahlstützen."""
        self.quader(x+.004, 0, .018, .054, breite, .036, "Spielerfarbe")
        self.ziegelwand(x, breite-.026, .035, .182, 4, 5)
        self.quader(x+.004, 0, .187, .063, breite, .018, "Eichenholz")
        for seite in (-1, 1):
            self.quader(x, seite*(breite/2-.036), .233, .042, .072, .102, "Ziegel")
            self.quader(x+.006, seite*.158, .235, .056, .025, .108, "Stahl")
            self.quader(x, seite*.053, .235, .042, .016, .108, "Eichenholz")
        self.quader(x+.002, 0, (oben+.278)/2, .049, breite, oben-.278, "Spielerfarbe")
        self.quader(x+.004, 0, .278, .059, breite, .018, "Eichenholz")

    def stahldach(self, traufe, first, aussen, innen):
        """Sechs geneigte Stahlflächen mit erhabenen Falzen vom First zur Traufe."""
        self.dach(traufe, first, aussen, innen, "Stahlblech")
        # Die beiden inneren Falze teilen jedes Trapez in drei Blechbahnen.
        # Am Grat teilen sich zwei Nachbarflächen einen einzigen Falz.
        def falz(r, z, quer):
            x = r*math.cos(STEP/2)
            y = r*quer
            return [(x, y-.009, z-.005), (x, y+.009, z-.005),
                    (x, y+.004, z+.012), (x, y-.004, z+.012)]

        for i in range(6):
            self.angle = i * STEP
            for quer in (-1/6, 1/6, .5):
                self.ringe(falz(aussen-.006, traufe+.002, quer),
                           falz(innen, first, quer), "Stehfalz")
        self.angle = 0

    def dach(self, unten, oben, r1, r2, farbe, seiten=6):
        def ring(r, z):
            return [(r*math.cos(t), r*math.sin(t), z)
                    for t in ((j+.5)*math.tau/seiten for j in range(seiten))]
        self.ringe(ring(r1, unten), ring(r2, oben), farbe)

    def export(self, kennung):
        mesh = bpy.data.meshes.new(kennung)
        mesh.from_pydata(self.vertices, [], self.faces)
        for name in dict.fromkeys(self.colors):
            mesh.materials.append(MATERIALS[name])
        for face, color in zip(mesh.polygons, self.colors):
            face.material_index = mesh.materials.find(color)
        bm = bmesh.new()
        bm.from_mesh(mesh)
        assert all(e.is_manifold for e in bm.edges)
        bmesh.ops.recalc_face_normals(bm, faces=list(bm.faces))
        bm.to_mesh(mesh)
        bm.free()
        mesh.calc_loop_triangles()
        assert all(t.area > 1e-8 for t in mesh.loop_triangles)
        obj = bpy.data.objects.new(kennung, mesh)
        bpy.context.scene.collection.objects.link(obj)
        obj.select_set(True)
        bpy.context.view_layer.objects.active = obj
        bpy.context.view_layer.update()
        datei = "glb/" + kennung.lower() + ".glb"
        bpy.ops.export_scene.gltf(filepath=str(OUT / datei), use_selection=True,
                                  export_format="GLB", export_yup=True, export_cameras=False)
        obj.select_set(False)
        return dict(id=kennung, file=datei, dimensions_blender=list(obj.dimensions),
                    triangles=len(mesh.loop_triangles))
