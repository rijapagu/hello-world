"""Muscle map assets for the app: front/back hologram outline + one soft mask per MuscleGroup.

Renders the same CC0 MakeHuman athlete orthographically (rest pose) so the map matches the 3D coach.
Outputs (PNG, grayscale+alpha) into <out_dir>:
  map_base_front.png, map_base_back.png            outline + muscle definition lines
  map_<GROUP>_front.png, map_<GROUP>_back.png       mask of that MuscleGroup (white = muscle)

Usage: python muscle_map.py <out_dir>
"""
import os
import sys

import bpy  # noqa: I001
from mathutils import Vector

sys.path.insert(0, os.path.dirname(__file__))
import mh_human  # noqa: E402
import render_pullup as rp  # noqa: E402
import export_pullup as ep  # noqa: E402
import build_clips as bc  # noqa: E402

OUT = sys.argv[1]
W, H = 340, 440
sm = rp.smoothstep


def regions(mesh, rig):
    """Per-vertex 0..1 masks for every MuscleGroup (domain enum names)."""
    zs = [v.co.z for v in mesh.data.vertices]
    bottom, h = min(zs), max(zs) - min(zs)
    gw = lambda *n: rp.group_weight(mesh, n)  # noqa: E731
    upper, lower, arm = gw("upperarm"), gw("lowerarm"), gw("upperarm", "lowerarm", "wrist", "finger", "metacarpal")
    shoulder, uleg, lleg = gw("shoulder01"), gw("upperleg"), gw("lowerleg")
    foot = gw("foot")
    axes = {s: (bc.bone_axis(rig, s, "upperarm01", "lowerarm01"), bc.bone_axis(rig, s, "lowerarm01", "wrist"))
            for s in "LR"}
    names = ["LATS", "BICEPS", "FOREARMS", "UPPER_BACK", "REAR_DELTS", "CHEST", "TRICEPS", "FRONT_DELTS",
             "SHOULDERS", "QUADS", "HAMSTRINGS", "GLUTES", "CALVES", "ABS", "OBLIQUES", "LOWER_BACK", "HIPS",
             "ANKLES"]
    out = {n: [0.0] * len(mesh.data.vertices) for n in names}
    for v in mesh.data.vertices:
        i, p, n = v.index, v.co, v.normal
        x, ax = p.x, abs(p.x)
        rel = (p.z - bottom) / h
        side = "L" if x > 0 else "R"
        (s0, e0), (e1, w1) = axes[side]
        ta, tf = bc.along(p, s0, e0), bc.along(p, e1, w1)
        front, back = sm(0.05, 0.4, -n.y), sm(0.05, 0.4, n.y)
        torso = 1 - sm(0.3, 0.55, arm[i])
        # back
        e = 0.012
        up = min(0.776, 0.728 + 0.36 * max(0.0, ax - 0.03))
        low = 0.583 + 0.22 * max(0.0, ax - 0.05)
        out["LATS"][i] = (sm(low - e, low + e, rel) * (1 - sm(up - e, up + e, rel)) * sm(0.028, 0.05, ax)
                          * sm(-0.25, 0.15, n.y) * torso)
        width = 0.025 + 0.10 * max(0.0, 1 - abs(rel - 0.765) / 0.075)
        out["UPPER_BACK"][i] = (sm(0.2, 0.5, n.y) * (1 - sm(width - 0.015, width, ax)) * sm(0.006, 0.02, ax)
                                * sm(0.68, 0.70, rel) * (1 - sm(0.835, 0.85, rel)) * torso)
        out["LOWER_BACK"][i] = back * sm(0.008, 0.02, ax) * (1 - sm(0.06, 0.075, ax)) * sm(0.55, 0.565, rel) * (1 - sm(0.635, 0.65, rel))
        # shoulders / arms
        delt = sm(0.4, 0.7, shoulder[i] + upper[i]) * (1 - sm(0.25, 0.4, ta)) * sm(-0.15, 0.0, ta)
        out["SHOULDERS"][i] = delt
        out["FRONT_DELTS"][i] = delt * front
        out["REAR_DELTS"][i] = delt * sm(0.1, 0.5, n.y)
        biceps_t = sm(0.22, 0.35, ta) * (1 - sm(0.85, 0.95, ta)) * sm(0.45, 0.75, upper[i])
        out["BICEPS"][i] = biceps_t * sm(0.05, 0.45, -n.y)
        out["TRICEPS"][i] = biceps_t * sm(0.05, 0.45, n.y)
        out["FOREARMS"][i] = sm(0.45, 0.75, lower[i]) * sm(0.02, 0.12, tf) * (1 - sm(0.6, 0.75, tf))
        # front torso
        cu = 0.80 + 0.06 * sm(0.04, 0.16, ax)  # upper pec border rises towards the shoulder
        cl = 0.712 + 0.035 * sm(0.07, 0.17, ax)  # lower pec border sweeps up into the armpit
        out["CHEST"][i] = front * torso * sm(0.012, 0.025, ax) * (1 - sm(0.165, 0.185, ax)) * sm(cl, cl + 0.014, rel) * (1 - sm(cu - 0.012, cu, rel))
        out["ABS"][i] = front * sm(0.004, 0.012, ax) * (1 - sm(0.06, 0.072, ax)) * sm(0.56, 0.575, rel) * (1 - sm(0.70, 0.715, rel))
        out["OBLIQUES"][i] = (sm(0.545, 0.56, rel) * (1 - sm(0.66, 0.675, rel)) * sm(0.075, 0.09, ax)
                              * (1 - sm(0.2, 0.45, n.y)) * torso)
        # hips & legs
        out["GLUTES"][i] = back * sm(0.008, 0.02, ax) * (1 - sm(0.15, 0.17, ax)) * sm(0.455, 0.47, rel) * (1 - sm(0.545, 0.56, rel))
        thigh = sm(0.45, 0.75, uleg[i]) * sm(0.29, 0.31, rel) * (1 - sm(0.445, 0.46, rel))
        out["QUADS"][i] = thigh * sm(-0.1, 0.3, -n.y)
        out["HAMSTRINGS"][i] = thigh * sm(0.1, 0.45, n.y)
        out["HIPS"][i] = (sm(0.45, 0.47, rel) * (1 - sm(0.53, 0.545, rel)) * sm(0.05, 0.07, ax) * (1 - sm(0.15, 0.17, ax))
                          * (1 - sm(0.0, 0.3, n.y)))
        out["CALVES"][i] = sm(0.45, 0.75, lleg[i]) * back * sm(0.1, 0.12, rel) * (1 - sm(0.255, 0.27, rel))
        out["ANKLES"][i] = sm(0.025, 0.035, rel) * (1 - sm(0.065, 0.075, rel)) * (1 - sm(0.6, 0.9, foot[i]) * sm(0.0, 0.03, -rel + 0.03))
    return out


def emission_material(mesh, attr_name, base=False):
    mat = bpy.data.materials.new("M")
    mat.use_nodes = True
    nt = mat.node_tree
    nt.nodes.clear()
    o = nt.nodes.new("ShaderNodeOutputMaterial")
    em = nt.nodes.new("ShaderNodeEmission")
    a = nt.nodes.new("ShaderNodeAttribute")
    a.attribute_name = attr_name
    if base:  # rim (fresnel) + definition lines
        lw = nt.nodes.new("ShaderNodeLayerWeight")
        lw.inputs["Blend"].default_value = 0.3
        pw = nt.nodes.new("ShaderNodeMath"); pw.operation = "POWER"; pw.inputs[1].default_value = 2.0
        nt.links.new(lw.outputs["Facing"], pw.inputs[0])
        ad = nt.nodes.new("ShaderNodeMath"); ad.operation = "MULTIPLY_ADD"; ad.inputs[1].default_value = 0.55
        nt.links.new(a.outputs["Fac"], ad.inputs[0]); nt.links.new(pw.outputs[0], ad.inputs[2])
        ad2 = nt.nodes.new("ShaderNodeMath"); ad2.operation = "ADD"; ad2.inputs[1].default_value = 0.06
        nt.links.new(ad.outputs[0], ad2.inputs[0])
        nt.links.new(ad2.outputs[0], em.inputs["Strength"])
    else:
        nt.links.new(a.outputs["Fac"], em.inputs["Strength"])
    em.inputs["Color"].default_value = (1, 1, 1, 1)
    nt.links.new(em.outputs[0], o.inputs["Surface"])
    mesh.data.materials.clear()
    mesh.data.materials.append(mat)


def main():
    mh_human.reset_scene()
    mesh, rig = mh_human.create_human()
    mh_human.mp("services.targetservice", "TargetService").bake_targets(mesh)
    rp.strip_helpers(mesh)
    masks = regions(mesh, rig)
    cav = ep.cavity(mesh)
    attrs = {"cav": cav, **masks}
    for name, vals in attrs.items():
        a = mesh.data.color_attributes.new(name, "FLOAT_COLOR", "POINT")
        for i, val in enumerate(vals):
            a.data[i].color = (val, val, val, 1)
    sub = mesh.modifiers.new("S", "SUBSURF"); sub.levels = sub.render_levels = 1

    scene = bpy.context.scene
    scene.render.engine = "CYCLES"; scene.cycles.device = "CPU"; scene.cycles.samples = 12
    scene.cycles.use_denoising = False
    scene.render.film_transparent = True
    scene.render.resolution_x, scene.render.resolution_y = W, H
    scene.view_settings.view_transform = "Standard"
    scene.render.image_settings.color_mode = "RGBA"
    w = bpy.data.worlds.new("W"); w.use_nodes = True
    w.node_tree.nodes["Background"].inputs["Strength"].default_value = 0.0
    scene.world = w
    cd = bpy.data.cameras.new("C"); cd.type = "ORTHO"; cd.ortho_scale = 1.82
    cam = bpy.data.objects.new("C", cd); scene.collection.objects.link(cam); scene.camera = cam
    os.makedirs(OUT, exist_ok=True)
    for view, y in (("front", -4.0), ("back", 4.0)):
        cam.location = (0, y, 0.86)
        cam.rotation_euler = (Vector((0, 0, 0.86)) - cam.location).to_track_quat("-Z", "Y").to_euler()
        emission_material(mesh, "cav", base=True)
        scene.render.filepath = os.path.join(OUT, f"map_base_{view}.png")
        bpy.ops.render.render(write_still=True)
        for name in masks:
            emission_material(mesh, name)
            scene.render.filepath = os.path.join(OUT, f"map_{name}_{view}.png")
            bpy.ops.render.render(write_still=True)
        print("rendered", view)


if __name__ == "__main__":
    main()
