"""Proof of concept: realistic MakeHuman athlete doing a pull-up, rendered from behind with the
lats highlighted. Usage: python render_pullup.py <out_dir> [samples]"""
import math
import os
import sys

import bpy  # noqa: I001  (bpy must be imported before bmesh)
import bmesh
from mathutils import Vector

sys.path.insert(0, os.path.dirname(__file__))
import mh_human  # noqa: E402

OUT = sys.argv[1] if len(sys.argv) > 1 and __name__ == "__main__" else "/tmp/out"
SAMPLES = int(sys.argv[2]) if len(sys.argv) > 2 and __name__ == "__main__" else 48
BAR_Z = 2.25
CLAY = (0.34, 0.345, 0.36, 1)
GRIP_X = 0.34

HELPER = ("HelperGeometry", "JointCubes")


def strip_helpers(mesh):
    kill = {g.index for g in mesh.vertex_groups if g.name in HELPER or g.name.startswith("helper")}
    doomed = [v.index for v in mesh.data.vertices if any(ge.group in kill and ge.weight > 0.5 for ge in v.groups)]
    bm = bmesh.new()
    bm.from_mesh(mesh.data)
    bm.verts.ensure_lookup_table()
    bmesh.ops.delete(bm, geom=[bm.verts[i] for i in doomed], context="VERTS")
    bm.to_mesh(mesh.data)
    bm.free()


def smoothstep(a, b, x):
    t = max(0.0, min(1.0, (x - a) / (b - a)))
    return t * t * (3 - 2 * t)


def group_weight(mesh, names):
    """Per-vertex summed weight of the vertex groups whose name contains any of `names`."""
    idx = {g.index for g in mesh.vertex_groups if any(n in g.name for n in names)}
    return [sum(ge.weight for ge in v.groups if ge.group in idx) for v in mesh.data.vertices]


def paint_lats(mesh):
    """Latissimus dorsi mask, anatomically shaped: the upper border climbs diagonally from the mid
    spine (T7) to the armpit, the lower border follows the lumbar fascia, it wraps round the flank
    and stops short of the arm. Soft edges + stronger belly so it reads as muscle, not a sticker."""
    attr = mesh.data.color_attributes.new("glow", "FLOAT_COLOR", "POINT")
    zs = [v.co.z for v in mesh.data.vertices]
    bottom, h = min(zs), max(zs) - min(zs)
    arm = group_weight(mesh, ("upperarm", "lowerarm", "wrist", "finger", "metacarpal"))
    for v in mesh.data.vertices:
        ax = abs(v.co.x)
        n = v.normal
        rel = (v.co.z - bottom) / h
        e = 0.012
        up = min(0.776, 0.728 + 0.36 * max(0.0, ax - 0.03))
        low = 0.583 + 0.22 * max(0.0, ax - 0.05)
        k = (smoothstep(low - e, low + e, rel) * (1 - smoothstep(up - e, up + e, rel))
             * smoothstep(0.028, 0.05, ax)                      # spine groove stays clear
             * smoothstep(-0.25, 0.15, n.y)                     # back + flank, not the front
             * (1 - smoothstep(0.3, 0.55, arm[v.index])))      # stop at the arm
        belly = smoothstep(low, low + 0.05, rel) * (1 - smoothstep(up - 0.04, up, rel))
        k *= 0.7 + 0.3 * belly
        attr.data[v.index].color = (k, k, k, 1.0)
    mesh.data.color_attributes.active_color = attr


def paint_regions(mesh):
    """Soft vertex masks for shorts, hair (scalp group) and shoes (foot groups)."""
    zs = [v.co.z for v in mesh.data.vertices]
    bottom, h = min(zs), max(zs) - min(zs)
    scalp = group_weight(mesh, ("scalp",))
    feet = group_weight(mesh, ("foot",))
    shorts = mesh.data.color_attributes.new("shorts", "FLOAT_COLOR", "POINT")
    hair = mesh.data.color_attributes.new("hair", "FLOAT_COLOR", "POINT")
    shoes = mesh.data.color_attributes.new("shoes", "FLOAT_COLOR", "POINT")
    for v in mesh.data.vertices:
        rel = (v.co.z - bottom) / h
        k = smoothstep(0.352, 0.362, rel) * (1 - smoothstep(0.528, 0.538, rel))
        shorts.data[v.index].color = (k, k, k, 1)
        n = v.normal
        top_back = max(n.z, 0.0) * 1.2 + max(n.y, 0.0) * 0.9 - max(-n.y, 0.0) * 1.4
        hk = max(smoothstep(0.3, 0.7, scalp[v.index]), smoothstep(0.9, 0.915, rel) * smoothstep(0.15, 0.45, top_back))
        hair.data[v.index].color = (hk, hk, hk, 1)
        sk = max(smoothstep(0.25, 0.6, feet[v.index]), 1 - smoothstep(0.045, 0.055, rel))
        shoes.data[v.index].color = (sk, sk, sk, 1)


def clay_material(mesh):
    mat = bpy.data.materials.new("Clay")
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    bsdf.inputs["Base Color"].default_value = CLAY
    bsdf.inputs["Roughness"].default_value = 0.5
    if "Subsurface Weight" in bsdf.inputs:
        bsdf.inputs["Subsurface Weight"].default_value = 0.08
    attr = nt.nodes.new("ShaderNodeAttribute")
    attr.attribute_name = "glow"
    mix = nt.nodes.new("ShaderNodeMix")
    mix.data_type = "RGBA"
    mix.inputs["A"].default_value = CLAY
    mix.inputs["B"].default_value = (0.95, 0.2, 0.02, 1)
    nt.links.new(attr.outputs["Fac"], mix.inputs["Factor"])
    # shorts and hair layered on top of skin/glow
    sh = nt.nodes.new("ShaderNodeAttribute"); sh.attribute_name = "shorts"
    mix2 = nt.nodes.new("ShaderNodeMix"); mix2.data_type = "RGBA"
    mix2.inputs["B"].default_value = (0.025, 0.025, 0.03, 1)
    nt.links.new(mix.outputs["Result"], mix2.inputs["A"])
    nt.links.new(sh.outputs["Fac"], mix2.inputs["Factor"])
    hr = nt.nodes.new("ShaderNodeAttribute"); hr.attribute_name = "hair"
    mix3 = nt.nodes.new("ShaderNodeMix"); mix3.data_type = "RGBA"
    mix3.inputs["B"].default_value = (0.03, 0.022, 0.018, 1)
    nt.links.new(mix2.outputs["Result"], mix3.inputs["A"])
    nt.links.new(hr.outputs["Fac"], mix3.inputs["Factor"])
    so = nt.nodes.new("ShaderNodeAttribute"); so.attribute_name = "shoes"
    mix4 = nt.nodes.new("ShaderNodeMix"); mix4.data_type = "RGBA"
    mix4.inputs["B"].default_value = (0.045, 0.047, 0.055, 1)
    nt.links.new(mix3.outputs["Result"], mix4.inputs["A"])
    nt.links.new(so.outputs["Fac"], mix4.inputs["Factor"])
    ao = nt.nodes.new("ShaderNodeAmbientOcclusion")
    ao.inputs["Distance"].default_value = 0.06
    ao.samples = 8
    cav = nt.nodes.new("ShaderNodeMix"); cav.data_type = "RGBA"; cav.blend_type = "MULTIPLY"
    cav.inputs["Factor"].default_value = 0.55
    nt.links.new(mix4.outputs["Result"], cav.inputs["A"])
    nt.links.new(ao.outputs["AO"], cav.inputs["B"])
    nt.links.new(cav.outputs["Result"], bsdf.inputs["Base Color"])
    noise = nt.nodes.new("ShaderNodeTexNoise")
    noise.inputs["Scale"].default_value = 900.0
    noise.inputs["Detail"].default_value = 4.0
    bump = nt.nodes.new("ShaderNodeBump")
    bump.inputs["Strength"].default_value = 0.08
    bump.inputs["Distance"].default_value = 0.0005
    nt.links.new(noise.outputs["Fac"], bump.inputs["Height"])
    nt.links.new(bump.outputs["Normal"], bsdf.inputs["Normal"])
    # roughness up on fabric/hair
    rough = nt.nodes.new("ShaderNodeMath"); rough.operation = "MAXIMUM"
    nt.links.new(sh.outputs["Fac"], rough.inputs[0]); rough.inputs[1].default_value = 0.5
    nt.links.new(rough.outputs[0], bsdf.inputs["Roughness"])
    em = nt.nodes.new("ShaderNodeMath")
    em.operation = "MULTIPLY"
    em.inputs[1].default_value = 0.45
    nt.links.new(attr.outputs["Fac"], em.inputs[0])
    bsdf.inputs["Emission Color"].default_value = (1.0, 0.35, 0.05, 1)
    nt.links.new(em.outputs[0], bsdf.inputs["Emission Strength"])
    mesh.data.materials.clear()
    mesh.data.materials.append(mat)


def add_ik(rig, side, target, pole):
    pb = rig.pose.bones[f"lowerarm02.{side}"]
    c = pb.constraints.new("IK")
    c.target = target
    c.pole_target = pole
    c.pole_angle = math.radians(-90)
    c.chain_count = 4


def curl_fingers(rig):
    """Close the hands around the bar (overhand grip)."""
    for side in "LR":
        for f in range(2, 6):
            for seg, ang in ((1, 55), (2, 70), (3, 55)):
                pb = rig.pose.bones[f"finger{f}-{seg}.{side}"]
                pb.rotation_mode = "XYZ"
                pb.rotation_euler = (math.radians(ang), 0, 0)
        for seg, ang in ((1, 15), (2, 40), (3, 45)):
            pb = rig.pose.bones[f"finger1-{seg}.{side}"]
            pb.rotation_mode = "XYZ"
            pb.rotation_euler = (math.radians(ang), 0, 0)


def empty(name, loc):
    e = bpy.data.objects.new(name, None)
    e.location = loc
    bpy.context.scene.collection.objects.link(e)
    return e


def bar():
    bpy.ops.mesh.primitive_cylinder_add(radius=0.016, depth=1.4, location=(0, 0, BAR_Z), rotation=(0, math.radians(90), 0))
    b = bpy.context.active_object
    m = bpy.data.materials.new("Steel")
    m.use_nodes = True
    bs = m.node_tree.nodes["Principled BSDF"]
    bs.inputs["Base Color"].default_value = (0.6, 0.62, 0.65, 1)
    bs.inputs["Metallic"].default_value = 1.0
    bs.inputs["Roughness"].default_value = 0.3
    b.data.materials.append(m)


def lights_camera():
    scene = bpy.context.scene
    world = bpy.data.worlds.new("W")
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs["Color"].default_value = (0.012, 0.013, 0.016, 1)
    scene.world = world
    for name, loc, energy, size in (("Key", (3.4, 1.1, 2.6), 380, 1.0), ("Rim", (-3.2, 0.4, 3.2), 220, 0.8),
                                    ("Fill", (0.4, 4.0, 1.4), 30, 3.0), ("Top", (0, 1.0, 4.2), 120, 1.0)):
        ld = bpy.data.lights.new(name, "AREA")
        ld.energy = energy
        ld.size = size
        lo = bpy.data.objects.new(name, ld)
        lo.location = loc
        direction = Vector((0, 0, 1.5)) - Vector(loc)
        lo.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
        scene.collection.objects.link(lo)
    cd = bpy.data.cameras.new("Cam")
    cd.lens = 62
    cam = bpy.data.objects.new("Cam", cd)
    cam.location = (0, 3.9, 1.32)
    direction = Vector((0, 0, 1.32)) - cam.location
    cam.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    scene.collection.objects.link(cam)
    scene.camera = cam
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.samples = SAMPLES
    scene.cycles.use_denoising = True
    scene.render.resolution_x = 720
    scene.render.resolution_y = 1000
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Punchy"


def main():
    mh_human.reset_scene()
    mesh, rig = mh_human.create_human()
    strip_helpers(mesh)
    paint_lats(mesh)
    clay_material(mesh)
    paint_regions(mesh)
    sub = mesh.modifiers.new("Smooth", "SUBSURF")
    sub.levels = sub.render_levels = 1

    tl = empty("HandL", (GRIP_X, 0.01, BAR_Z - 0.05))
    tr = empty("HandR", (-GRIP_X, 0.01, BAR_Z - 0.05))
    pl = empty("PoleL", (0.9, 0.15, 1.2))
    pr = empty("PoleR", (-0.9, 0.15, 1.2))
    add_ik(rig, "L", tl, pl)
    add_ik(rig, "R", tr, pr)
    for side in "LR":  # relaxed legs: slight knee bend, feet together
        rig.pose.bones[f"lowerleg01.{side}"].rotation_mode = "XYZ"
        rig.pose.bones[f"lowerleg01.{side}"].rotation_euler = (math.radians(-18), 0, 0)
    curl_fingers(rig)
    bar()
    lights_camera()

    os.makedirs(OUT, exist_ok=True)
    cam = bpy.context.scene.camera
    for name, z in (("hang", 0.25), ("top", 0.66)):
        rig.location = (0, 0, z)
        cz = 1.25 + z * 0.55  # keep bar and body in frame
        cam.location = (0, 4.3, cz)
        cam.rotation_euler = (Vector((0, 0, cz)) - cam.location).to_track_quat("-Z", "Y").to_euler()
        bpy.context.view_layer.update()
        bpy.context.scene.render.filepath = os.path.join(OUT, f"pullup_{name}.png")
        bpy.ops.render.render(write_still=True)
        print("rendered", name)


if __name__ == "__main__":
    main()
