"""Animate the pull-up and export it as a mobile-ready .glb for the app (SceneView/Filament).

The mesh carries its look in vertex colours (clay skin + shorts/hair/shoes + baked cavity shading
and an orange lats tint); the lats glow is an emissive texture so the app can pulse it in sync with
the effort phase. IK is baked to plain bone keys (glTF has no constraints).

Usage: python export_pullup.py <out.glb> [preview_dir]
"""
import math
import os
import sys

import bpy  # noqa: I001  (bpy must be imported before bmesh)
import bmesh
from mathutils import Vector

sys.path.insert(0, os.path.dirname(__file__))
import mh_human  # noqa: E402
import render_pullup as rp  # noqa: E402

OUT = sys.argv[1]
PREVIEW = sys.argv[2] if len(sys.argv) > 2 else None
FPS = 30
HANG_Z, SET_Z, TOP_Z = 0.25, 0.275, 0.66
# (frame, rig height). Must stay in sync with PullUp3d.kt (phase → glow).
KEYS = [(0, HANG_Z), (12, SET_Z), (42, TOP_Z), (54, TOP_Z), (102, SET_Z), (114, HANG_Z), (120, HANG_Z)]
CLAY_LIN = (0.40, 0.405, 0.42)
ORANGE = (0.95, 0.2, 0.02)


def cavity(mesh, iterations=2):
    """Pose-independent curvature shading: concave vertices (muscle grooves) darken."""
    bm = bmesh.new()
    bm.from_mesh(mesh.data)
    bm.verts.ensure_lookup_table()
    val = []
    for v in bm.verts:
        acc = 0.0
        for e in v.link_edges:
            o = e.other_vert(v)
            d = o.co - v.co
            if d.length > 1e-6:
                acc += v.normal.dot(d.normalized())
        val.append(acc / max(1, len(v.link_edges)))
    for _ in range(iterations):
        val = [(val[v.index] + sum(val[e.other_vert(v).index] for e in v.link_edges)) / (1 + len(v.link_edges))
               for v in bm.verts]
    bm.free()
    return [rp.smoothstep(0.0, 0.12, c) for c in val]  # 0 flat/convex .. 1 deep groove


def combine_colors(mesh):
    a = mesh.data.color_attributes
    glow, shorts, hair, shoes = (a[n].data for n in ("glow", "shorts", "hair", "shoes"))
    cav = cavity(mesh)
    col = a.new("Col", "FLOAT_COLOR", "POINT")
    for i in range(len(mesh.data.vertices)):
        g, s, h, f = glow[i].color[0], shorts[i].color[0], hair[i].color[0], shoes[i].color[0]
        c = [CLAY_LIN[k] * (1 - g) + ORANGE[k] * g for k in range(3)]
        c = [c[k] * (1 - s) + 0.03 * s for k in range(3)]
        c = [c[k] * (1 - h) + (0.035, 0.026, 0.02)[k] * h for k in range(3)]
        c = [c[k] * (1 - f) + 0.05 * f for k in range(3)]
        shade = 1.0 - 0.55 * cav[i]
        col.data[i].color = (c[0] * shade, c[1] * shade, c[2] * shade, 1.0)
    a.active_color = col


def bake_glow_texture(mesh, size=512):
    """Bake the 'glow' vertex mask into a UV texture used as the emissive map."""
    img = bpy.data.images.new("lats_glow", size, size)
    mat = bpy.data.materials.new("BakeGlow")
    mat.use_nodes = True
    nt = mat.node_tree
    nt.nodes.clear()
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    em = nt.nodes.new("ShaderNodeEmission")
    attr = nt.nodes.new("ShaderNodeAttribute")
    attr.attribute_name = "glow"
    mix = nt.nodes.new("ShaderNodeMix")
    mix.data_type = "RGBA"
    mix.inputs["A"].default_value = (0, 0, 0, 1)
    mix.inputs["B"].default_value = (*ORANGE, 1)
    nt.links.new(attr.outputs["Fac"], mix.inputs["Factor"])
    nt.links.new(mix.outputs["Result"], em.inputs["Color"])
    nt.links.new(em.outputs["Emission"], out.inputs["Surface"])
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = img
    nt.nodes.active = tex
    mesh.data.materials.clear()
    mesh.data.materials.append(mat)
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = 1
    for o in bpy.context.view_layer.objects:
        o.select_set(False)
    mesh.select_set(True)
    bpy.context.view_layer.objects.active = mesh
    bpy.ops.object.bake(type="EMIT", margin=6)
    img.file_format = "PNG"
    img.pack()
    return img


def export_material(mesh, glow_img):
    mat = bpy.data.materials.new("Body")
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    ca = nt.nodes.new("ShaderNodeVertexColor")
    ca.layer_name = "Col"
    nt.links.new(ca.outputs["Color"], bsdf.inputs["Base Color"])
    bsdf.inputs["Roughness"].default_value = 0.55
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = glow_img
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Emission Color"])
    bsdf.inputs["Emission Strength"].default_value = 1.0
    mat.use_backface_culling = True
    mesh.data.materials.clear()
    mesh.data.materials.append(mat)


def animate(rig):
    scene = bpy.context.scene
    scene.render.fps = FPS
    scene.frame_start, scene.frame_end = KEYS[0][0], KEYS[-1][0]
    for frame, z in KEYS:
        rig.location = (0, 0, z)
        rig.keyframe_insert("location", frame=frame)
    for fc in rig.animation_data.action.fcurves if hasattr(rig.animation_data.action, "fcurves") else []:
        for kp in fc.keyframe_points:
            kp.interpolation = "BEZIER"
            kp.easing = "EASE_IN_OUT"
    # Bake IK (+ object motion) into plain keys and drop the constraints.
    for o in bpy.context.view_layer.objects:
        o.select_set(False)
    rig.select_set(True)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.mode_set(mode="POSE")
    bpy.ops.pose.select_all(action="SELECT")
    bpy.ops.nla.bake(frame_start=scene.frame_start, frame_end=scene.frame_end, only_selected=False,
                     visual_keying=True, clear_constraints=True, use_current_action=True,
                     bake_types={"POSE", "OBJECT"})
    bpy.ops.object.mode_set(mode="OBJECT")
    rig.animation_data.action.name = "pullup"


def main():
    mh_human.reset_scene()
    mesh, rig = mh_human.create_human()
    TargetService = mh_human.mp("services.targetservice", "TargetService")
    TargetService.bake_targets(mesh)
    rp.strip_helpers(mesh)
    rp.paint_lats(mesh)
    rp.paint_regions(mesh)
    combine_colors(mesh)
    glow = bake_glow_texture(mesh)
    for n in ("glow", "shorts", "hair", "shoes"):  # only the final colour goes into the glb
        mesh.data.color_attributes.remove(mesh.data.color_attributes[n])
    mesh.data.color_attributes.active_color = mesh.data.color_attributes["Col"]
    export_material(mesh, glow)

    tl = rp.empty("HandL", (rp.GRIP_X, 0.01, rp.BAR_Z - 0.05))
    tr = rp.empty("HandR", (-rp.GRIP_X, 0.01, rp.BAR_Z - 0.05))
    pl = rp.empty("PoleL", (0.9, 0.15, 1.2))
    pr = rp.empty("PoleR", (-0.9, 0.15, 1.2))
    rp.add_ik(rig, "L", tl, pl)
    rp.add_ik(rig, "R", tr, pr)
    for side in "LR":
        pb = rig.pose.bones[f"lowerleg01.{side}"]
        pb.rotation_mode = "XYZ"
        pb.rotation_euler = (math.radians(-18), 0, 0)
    rp.curl_fingers(rig)
    animate(rig)
    rp.bar()
    bar = bpy.context.active_object
    bar.name = "Bar"

    for o in (tl, tr, pl, pr):
        bpy.data.objects.remove(o)
    for o in bpy.context.view_layer.objects:
        o.select_set(o in (mesh, rig, bar))
    os.makedirs(os.path.dirname(os.path.abspath(OUT)), exist_ok=True)
    bpy.ops.export_scene.gltf(
        filepath=OUT, export_format="GLB", use_selection=True,
        export_animations=True, export_animation_mode="ACTIONS", export_force_sampling=True,
        export_optimize_animation_size=True, export_skins=True, export_morph=False,
        export_vertex_color="MATERIAL", export_yup=True, export_apply=False,
        export_image_format="AUTO",
    )
    print("exported", OUT, os.path.getsize(OUT) // 1024, "KB")


if __name__ == "__main__":
    main()
