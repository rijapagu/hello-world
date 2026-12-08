"""Build every bar exercise clip (.glb) from one declarative table.

Each clip: grip (width, orientation), keyframes (rig height / scapular elevation / lateral shift),
glowing muscle regions and optional props (resistance band). Straight-arm keys solve the body
height so the elbows stay locked (hangs, scapular pull-ups).

Usage: python build_clips.py <assets_models_dir> [clip ...]
Keep durations/effort in sync with Coach3dLibrary.kt.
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
import export_pullup as ep  # noqa: E402

OUT_DIR = sys.argv[1]
ONLY = set(sys.argv[2:])
BAR_Z = rp.BAR_Z
HAND_DROP = 0.05  # wrist sits just under the bar so the fist wraps it
TOP_Z = 0.66
S = "straight"  # marker: solve height for locked elbows

# key = (frame, z or S, clavicle elevation deg (+ shrug / - depressed), lateral x shift)
PULL_KEYS = [(0, S, 12, 0), (12, S, -6, 0), (42, TOP_Z, -8, 0), (54, TOP_Z, -8, 0),
             (102, S, -6, 0), (114, S, 12, 0), (120, S, 12, 0)]

CLIPS = {
    "pullup_wide": dict(grip_x=0.40, grip="pronated", keys=PULL_KEYS, glow=("lats", "upper_back")),
    "chinup": dict(grip_x=0.20, grip="supinated", keys=PULL_KEYS, glow=("biceps", "lats")),
    "pullup_band": dict(grip_x=0.27, grip="pronated", keys=PULL_KEYS, glow=("lats",), band=True),
    "negative_pullup": dict(grip_x=0.30, grip="pronated", glow=("lats", "biceps"),
                            keys=[(0, TOP_Z, -8, 0), (18, TOP_Z, -8, 0), (138, S, -6, 0),
                                  (150, S, 10, 0), (174, TOP_Z, -8, 0), (180, TOP_Z, -8, 0)]),
    "scapular_pullup": dict(grip_x=0.27, grip="pronated", glow=("upper_back", "rear_delts", "lats"),
                            keys=[(0, S, 22, 0), (15, S, -8, 0), (27, S, -8, 0), (45, S, 22, 0),
                                  (60, S, 22, 0)]),
    "dead_hang": dict(grip_x=0.25, grip="pronated", glow=("forearms",), sway=True,
                      keys=[(0, S, 24, 0), (60, S, 24, 0), (120, S, 24, 0)]),
    "active_hang": dict(grip_x=0.25, grip="pronated", glow=("lats", "upper_back"),
                        keys=[(0, S, 24, 0), (18, S, -8, 0), (132, S, -8, 0), (150, S, 24, 0)]),
    "commando_pullup": dict(grip="commando", glow=("lats", "biceps", "obliques"),
                            keys=[(0, S, 10, 0), (12, S, -6, 0), (42, TOP_Z, -8, 0.11),
                                  (54, TOP_Z, -8, 0.11), (102, S, -6, 0), (120, S, 10, 0),
                                  (132, S, -6, 0), (162, TOP_Z, -8, -0.11), (174, TOP_Z, -8, -0.11),
                                  (222, S, -6, 0), (240, S, 10, 0)]),
}


# ───────────────────────────── glow regions ─────────────────────────────
def bone_axis(rig, side, a, b):
    bones = rig.data.bones
    return bones[f"{a}.{side}"].head_local.copy(), bones[f"{b}.{side}"].head_local.copy()


def along(p, a, b):
    ab = b - a
    return (p - a).dot(ab) / ab.length_squared


def paint_glow(mesh, rig, regions):
    sm = rp.smoothstep
    zs = [v.co.z for v in mesh.data.vertices]
    bottom, h = min(zs), max(zs) - min(zs)
    upper = rp.group_weight(mesh, ("upperarm",))
    lower = rp.group_weight(mesh, ("lowerarm",))
    arm = rp.group_weight(mesh, ("upperarm", "lowerarm", "wrist", "finger", "metacarpal"))
    shoulder = rp.group_weight(mesh, ("shoulder01",))
    attr = mesh.data.color_attributes.new("glow", "FLOAT_COLOR", "POINT")
    axes = {s: (bone_axis(rig, s, "upperarm01", "lowerarm01"), bone_axis(rig, s, "lowerarm01", "wrist"))
            for s in "LR"}
    for v in mesh.data.vertices:
        i = v.index
        x, ax, n, p = v.co.x, abs(v.co.x), v.normal, v.co
        rel = (v.co.z - bottom) / h
        side = "L" if x > 0 else "R"
        (s0, e0), (e1, w1) = axes[side]
        k = 0.0
        if "lats" in regions:
            e = 0.012
            up = min(0.776, 0.728 + 0.36 * max(0.0, ax - 0.03))
            low = 0.583 + 0.22 * max(0.0, ax - 0.05)
            lk = (sm(low - e, low + e, rel) * (1 - sm(up - e, up + e, rel)) * sm(0.028, 0.05, ax)
                  * sm(-0.25, 0.15, n.y) * (1 - sm(0.3, 0.55, arm[i])))
            k = max(k, lk * (0.7 + 0.3 * sm(low, low + 0.05, rel) * (1 - sm(up - 0.04, up, rel))))
        if "upper_back" in regions:  # mid/lower trapezius + rhomboids: diamond between the scapulae
            width = 0.025 + 0.10 * max(0.0, 1 - abs(rel - 0.765) / 0.075)
            k = max(k, sm(0.2, 0.5, n.y) * (1 - sm(width - 0.015, width, ax)) * sm(0.006, 0.02, ax)
                    * sm(0.68, 0.70, rel) * (1 - sm(0.835, 0.85, rel)) * (1 - sm(0.3, 0.5, arm[i])))
        if "rear_delts" in regions:
            t = along(p, s0, e0)
            k = max(k, sm(0.4, 0.7, shoulder[i] + upper[i]) * sm(0.1, 0.5, n.y)
                    * (1 - sm(0.25, 0.4, t)) * sm(-0.15, 0.0, t))
        if "biceps" in regions:
            t = along(p, s0, e0)
            k = max(k, sm(0.45, 0.75, upper[i]) * sm(0.05, 0.45, -n.y) * sm(0.22, 0.35, t) * (1 - sm(0.85, 0.95, t)))
        if "forearms" in regions:
            t = along(p, e1, w1)
            k = max(k, sm(0.45, 0.75, lower[i]) * sm(0.02, 0.12, t) * (1 - sm(0.6, 0.75, t)))
        if "obliques" in regions:
            k = max(k, sm(0.545, 0.56, rel) * (1 - sm(0.655, 0.67, rel)) * sm(0.35, 0.6, abs(n.x))
                    * sm(0.08, 0.1, ax) * (1 - sm(0.2, 0.45, n.y)) * (1 - sm(0.2, 0.4, arm[i])))
        attr.data[i].color = (k, k, k, 1.0)


def holo_colors(mesh):
    """Data for the app's hologram material, packed in COLOR_0:
    R = muscle-definition lines (cavity), G = target-muscle mask, B = unused."""
    cav = ep.cavity(mesh)
    glow = mesh.data.color_attributes["glow"].data
    col = mesh.data.color_attributes.new("Col", "FLOAT_COLOR", "POINT")
    for i, c in enumerate(cav):
        col.data[i].color = (c, glow[i].color[0], 0.0, 1.0)
    mesh.data.color_attributes.remove(mesh.data.color_attributes["glow"])
    mesh.data.color_attributes.active_color = mesh.data.color_attributes["Col"]
    mat = bpy.data.materials.new("Body")
    mat.use_nodes = True
    nt = mat.node_tree
    vc = nt.nodes.new("ShaderNodeVertexColor")
    vc.layer_name = "Col"
    nt.links.new(vc.outputs["Color"], nt.nodes["Principled BSDF"].inputs["Base Color"])
    mat.use_backface_culling = True
    mesh.data.materials.clear()
    mesh.data.materials.append(mat)


# ───────────────────────────── rig helpers ─────────────────────────────
def elevate(rig, deg):
    for side, sign in (("L", 1), ("R", -1)):
        pb = rig.pose.bones[f"clavicle.{side}"]
        pb.rotation_mode = "XYZ"
        pb.rotation_euler = (0, 0, math.radians(deg) * sign)


def arm_length(rig, side):
    return sum(rig.data.bones[f"{b}.{side}"].length for b in ("upperarm01", "upperarm02", "lowerarm01", "lowerarm02"))


def solve_straight_z(rig, targets, elev, xoff):
    """Rig height at which the arms are just short of fully straight (elbows locked)."""
    rig.location = (xoff, 0, 0)
    elevate(rig, elev)
    bpy.context.view_layer.update()
    zs = []
    for side, tgt in targets.items():
        sh = rig.matrix_world @ rig.pose.bones[f"upperarm01.{side}"].head
        reach = arm_length(rig, side) * 0.975
        dxy = math.hypot(tgt.x - sh.x, tgt.y - sh.y)
        zs.append(tgt.z - math.sqrt(max(reach * reach - dxy * dxy, 0.0)) - sh.z)
    return max(zs)


def twist_forearms(rig, deg):
    """Supination for the chin-up (palms facing the athlete)."""
    for side, sign in (("L", 1), ("R", -1)):
        for b in ("lowerarm01", "lowerarm02"):
            pb = rig.pose.bones[f"{b}.{side}"]
            pb.rotation_mode = "XYZ"
            pb.rotation_euler = (0, math.radians(deg / 2) * sign, 0)


def make_bar(along_y=False):
    rot = (math.radians(90), 0, 0) if along_y else (0, math.radians(90), 0)
    bpy.ops.mesh.primitive_cylinder_add(radius=0.016, depth=1.4, location=(0, 0, BAR_Z), rotation=rot)
    b = bpy.context.active_object
    b.name = "Bar"
    m = bpy.data.materials.new("Steel")
    bs = m.node_tree.nodes["Principled BSDF"] if m.node_tree else None
    if bs is None:
        m.use_nodes = True
        bs = m.node_tree.nodes["Principled BSDF"]
    bs.inputs["Base Color"].default_value = (0.6, 0.62, 0.65, 1)
    bs.inputs["Metallic"].default_value = 1.0
    bs.inputs["Roughness"].default_value = 0.3
    b.data.materials.append(m)
    return b


# ───────────────────────────── band prop ─────────────────────────────
def make_band(mesh, rig, z_hang, z_top):
    """Loop band from the bar under the right foot. A morph target stretches it from the hang
    shape (weight 0) to the top shape (weight 1): the loop moves rigidly with the foot, the strands
    stretch linearly — exact, because the body only moves vertically."""
    rig.location = (0, 0, z_hang)
    bpy.context.view_layer.update()
    dg = bpy.context.evaluated_depsgraph_get()
    ev = mesh.evaluated_get(dg)
    em = ev.to_mesh()
    foot = rp.group_weight(mesh, ("foot.R",))
    pts = [ev.matrix_world @ v.co for v in em.vertices if foot[v.index] > 0.5]
    ev.to_mesh_clear()
    sole = min(p.z for p in pts) - 0.012
    fx = sum(p.x for p in pts) / len(pts)
    fy = sum(p.y for p in pts) / len(pts)
    loop_top = sole + 0.05
    half = 0.045
    path = [Vector((fx - half * 0.5, 0, BAR_Z)), Vector((fx - half, fy, loop_top)),
            Vector((fx - half, fy, sole + 0.01)), Vector((fx - half * 0.6, fy, sole)),
            Vector((fx + half * 0.6, fy, sole)), Vector((fx + half, fy, sole + 0.01)),
            Vector((fx + half, fy, loop_top)), Vector((fx + half * 0.5, 0, BAR_Z))]
    bm = bmesh.new()
    ring = 6
    w, t = 0.011, 0.0035  # flat band cross-section
    prev = None
    samples = []
    for a, b in zip(path, path[1:]):
        steps = max(2, int((b - a).length / 0.03))
        for s in range(steps):
            samples.append(a.lerp(b, s / steps))
    samples.append(path[-1])
    for idx, c in enumerate(samples):
        d = (samples[min(idx + 1, len(samples) - 1)] - samples[max(idx - 1, 0)]).normalized()
        side = d.cross(Vector((0, 1, 0)))
        if side.length < 1e-4:
            side = Vector((1, 0, 0))
        side.normalize()
        nrm = d.cross(side).normalized()
        cur = []
        for r in range(ring):
            ang = 2 * math.pi * r / ring
            cur.append(bm.verts.new(c + side * math.cos(ang) * w + nrm * math.sin(ang) * t))
        if prev:
            for r in range(ring):
                bm.faces.new((prev[r], prev[(r + 1) % ring], cur[(r + 1) % ring], cur[r]))
        prev = cur
    me = bpy.data.meshes.new("Band")
    bm.to_mesh(me)
    bm.free()
    band = bpy.data.objects.new("Band", me)
    bpy.context.scene.collection.objects.link(band)
    for poly in me.polygons:
        poly.use_smooth = True
    mat = bpy.data.materials.new("BandMat")
    mat.use_nodes = True
    bs = mat.node_tree.nodes["Principled BSDF"]
    bs.inputs["Base Color"].default_value = (0.55, 0.06, 0.05, 1)
    bs.inputs["Roughness"].default_value = 0.6
    me.materials.append(mat)
    band.shape_key_add(name="Basis")
    top = band.shape_key_add(name="Top", from_mix=False)
    dz = z_top - z_hang
    for i, v in enumerate(me.vertices):
        z = v.co.z
        if z <= loop_top + 1e-4:
            nz = z + dz
        else:
            nz = z + dz * (BAR_Z - z) / (BAR_Z - loop_top)
        top.data[i].co = Vector((v.co.x, v.co.y, nz))
    return band, top


# ───────────────────────────── build ─────────────────────────────
def build(name, spec):
    mh_human.reset_scene()
    mesh, rig = mh_human.create_human()
    mh_human.mp("services.targetservice", "TargetService").bake_targets(mesh)
    rp.strip_helpers(mesh)
    paint_glow(mesh, rig, spec["glow"])
    holo_colors(mesh)

    grip = spec["grip"]
    if grip == "commando":  # bar runs front-to-back; hands in line, left in front
        targets = {"L": Vector((0.035, -0.07, BAR_Z - HAND_DROP)), "R": Vector((-0.035, 0.07, BAR_Z - HAND_DROP))}
        poles = {"L": (0.3, -0.9, 1.25), "R": (-0.3, 0.9, 1.25)}
    else:
        gx = spec["grip_x"]
        targets = {"L": Vector((gx, 0.01, BAR_Z - HAND_DROP)), "R": Vector((-gx, 0.01, BAR_Z - HAND_DROP))}
        if grip == "supinated":  # elbows travel forward, in front of the body
            poles = {"L": (0.35, -0.9, 1.2), "R": (-0.35, -0.9, 1.2)}
        else:
            poles = {"L": (0.9, 0.15, 1.2), "R": (-0.9, 0.15, 1.2)}
    empties = []
    for side in "LR":
        t = rp.empty(f"Hand{side}", tuple(targets[side]))
        p = rp.empty(f"Pole{side}", poles[side])
        rp.add_ik(rig, side, t, p)
        empties += [t, p]
    for side in "LR":
        pb = rig.pose.bones[f"lowerleg01.{side}"]
        pb.rotation_mode = "XYZ"
        pb.rotation_euler = (math.radians(-18), 0, 0)
    rp.curl_fingers(rig)
    if grip == "supinated":
        twist_forearms(rig, 150)

    # resolve heights, then keyframe
    keys = []
    for frame, z, elev, xoff in spec["keys"]:
        if z == S:
            z = solve_straight_z(rig, targets, elev, xoff)
        keys.append((frame, z, elev, xoff))
    scene = bpy.context.scene
    scene.render.fps = ep.FPS
    scene.frame_start, scene.frame_end = keys[0][0], keys[-1][0]
    period = keys[-1][0]
    for frame, z, elev, xoff in keys:
        sway = 0.012 * math.sin(2 * math.pi * frame / period) if spec.get("sway") else 0.0
        rig.location = (xoff, sway, z)
        rig.keyframe_insert("location", frame=frame)
        elevate(rig, elev)
        for side in "LR":
            rig.pose.bones[f"clavicle.{side}"].keyframe_insert("rotation_euler", frame=frame)
    if spec.get("sway"):  # extra in-between sway keys for a smooth pendulum
        for frame in range(0, period, 15):
            zf = keys[0][1]
            rig.location = (0, 0.012 * math.sin(2 * math.pi * frame / period), zf)
            rig.keyframe_insert("location", frame=frame)

    band = None
    if spec.get("band"):
        zs = [k[1] for k in keys]
        z_hang, z_top = min(zs), max(zs)
        band, top = make_band(mesh, rig, z_hang, z_top)
        for frame, z, _, _ in keys:
            top.value = (z - z_hang) / (z_top - z_hang)
            top.keyframe_insert("value", frame=frame)
        band.data.shape_keys.animation_data.action.name = name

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
    rig.animation_data.action.name = name
    for e in empties:
        bpy.data.objects.remove(e)

    bar = make_bar(along_y=grip == "commando")
    keep = [mesh, rig, bar] + ([band] if band else [])
    for o in bpy.context.view_layer.objects:
        o.select_set(o in keep)
    out = os.path.join(OUT_DIR, f"{name}.glb")
    bpy.ops.export_scene.gltf(
        filepath=out, export_format="GLB", use_selection=True,
        export_animations=True, export_animation_mode="ACTIVE_ACTIONS", export_force_sampling=True,
        export_optimize_animation_size=True, export_skins=True, export_morph=bool(band),
        export_morph_normal=False, export_vertex_color="MATERIAL", export_yup=True, export_apply=False,
    )
    print("exported", name, os.path.getsize(out) // 1024, "KB", "duration", period / ep.FPS, "s")


if __name__ == "__main__":
    os.makedirs(OUT_DIR, exist_ok=True)
    for clip_name, clip_spec in CLIPS.items():
        if not ONLY or clip_name in ONLY:
            build(clip_name, clip_spec)
