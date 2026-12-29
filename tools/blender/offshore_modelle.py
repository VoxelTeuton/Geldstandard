"""Export the offshore platform and deposit marker for the Android game board."""

import json
import runpy
import sys
from pathlib import Path

import bpy
from mathutils import Vector

OUTPUT = Path(__file__).resolve().parents[2] / "assets/3d/spielbrett/glb"


def material(name, color):
    result = bpy.data.materials.new(name)
    result.diffuse_color = (*color, 1)
    result.use_nodes = True
    result.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (*color, 1)
    return result


def export(name, title, category):
    bpy.ops.export_scene.gltf(
        filepath=str(OUTPUT / f"{name}.glb"),
        export_format="GLB",
        export_animations=False,
    )
    corners = [
        obj.matrix_world @ Vector(corner)
        for obj in bpy.context.scene.objects
        if obj.type == "MESH"
        for corner in obj.bound_box
    ]
    return {
        "id": name.upper(),
        "name": title,
        "category": category,
        "file": f"glb/{name}.glb",
        "dimensions_blender": [
            round(max(p[axis] for p in corners) - min(p[axis] for p in corners), 6)
            for axis in range(3)
        ],
    }


bpy.ops.wm.read_factory_settings(use_empty=True)
katalog = runpy.run_path(str(Path(__file__).with_name("spielbrett_modelle.py")),
                         init_globals={"LIBRARY_ONLY": True})
platform = katalog["add"]("BOHRINSEL", "Bohrinsel", "Offshore", katalog["offshore"])
manifest = OUTPUT.parent / "offshore_manifest.json"
if "--nur-bohrinsel" in sys.argv:
    deposit = next(a for a in json.loads(manifest.read_text())["assets"] if a["id"] == "VORKOMMEN_WASSEROEL")
else:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    blue = material("Wasseröl", (0.045, 0.30, 0.43))
    orange = material("Boje", (0.98, 0.38, 0.08))
    bpy.ops.mesh.primitive_cylinder_add(vertices=10, radius=0.22, depth=0.08, location=(0, 0, 0.04))
    bpy.context.object.data.materials.append(blue)
    bpy.ops.mesh.primitive_cone_add(vertices=8, radius1=0.105, radius2=0.045, depth=0.22, location=(0, 0, 0.18))
    bpy.context.object.data.materials.append(orange)
    deposit = export("vorkommen_wasseroel", "Wasseröl", "Vorkommen")
manifest.write_text(
    json.dumps({"assets": [platform, deposit]}, ensure_ascii=False, indent=2) + "\n",
    encoding="utf-8",
)
