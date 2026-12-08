"""Builds the CC0 MakeHuman (MPFB2) muscular male inside headless Blender (bpy).

MakeHuman base mesh, targets and rigs are CC0; MPFB's GPL code only generates the character
(generated characters carry no GPL obligation per the MakeHuman licensing FAQ).
"""
import os
import sys

import bpy

_registered = False


PKG = "bl_ext.user_default.mpfb"


def load_mpfb():
    """MPFB is a Blender extension: it must live in the user extension repo and be enabled by name."""
    global _registered
    if not _registered:
        import addon_utils
        addon_utils.enable(PKG, default_set=True)
        _registered = True


def mp(module, name):
    import importlib
    return getattr(importlib.import_module(f"{PKG}.{module}"), name)


def reset_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)


TARGETS_DIR = None

# Local MakeHuman targets that sculpt an athletic calisthenics build (all CC0 data).
ATHLETIC = {
    "torso/torso-muscle-dorsi-incr": 1.0,
    "torso/torso-muscle-pectoral-incr": 0.7,
    "torso/measure-shoulder-dist-incr": 0.35,
    "torso/measure-waist-circ-decr": 0.45,
    "stomach/stomach-tone-incr": 1.0,
    "arms/l-upperarm-shoulder-muscle-incr": 1.0, "arms/r-upperarm-shoulder-muscle-incr": 1.0,
    "arms/l-upperarm-muscle-incr": 0.9, "arms/r-upperarm-muscle-incr": 0.9,
    "arms/l-lowerarm-muscle-incr": 0.7, "arms/r-lowerarm-muscle-incr": 0.7,
    "legs/l-upperleg-muscle-incr": 0.7, "legs/r-upperleg-muscle-incr": 0.7,
    "legs/l-lowerleg-muscle-incr": 0.8, "legs/r-lowerleg-muscle-incr": 0.8,
}


def apply_athletic_targets(basemesh, TargetService):
    base = os.path.join(os.path.dirname(sys.modules[PKG].__file__), "data", "targets")
    for rel, w in ATHLETIC.items():
        path = os.path.join(base, rel + ".target.gz")
        if os.path.exists(path):
            TargetService.load_target(basemesh, path, weight=w)
        else:
            print("missing target", rel)


def create_human(gender=1.0, muscle=1.0, weight=0.5, proportions=0.85):
    load_mpfb()
    HumanService = mp("services.humanservice", "HumanService")
    HumanObjectProperties = mp("entities.objectproperties", "HumanObjectProperties")
    TargetService = mp("services.targetservice", "TargetService")

    basemesh = HumanService.create_human()
    for prop, value in (("gender", gender), ("muscle", muscle), ("weight", weight), ("proportions", proportions)):
        try:
            HumanObjectProperties.set_value(prop, value, entity_reference=basemesh)
        except Exception as exc:  # noqa: BLE001
            print(f"macro {prop} not settable: {exc}")
    TargetService.reapply_macro_details(basemesh)
    apply_athletic_targets(basemesh, TargetService)
    rig = HumanService.add_builtin_rig(basemesh, "default")
    for poly in basemesh.data.polygons:
        poly.use_smooth = True
    return basemesh, rig


if __name__ == "__main__":
    reset_scene()
    mesh, rig = create_human()
    print("mesh", mesh.name, len(mesh.data.vertices), "verts; rig", rig.name, len(rig.data.bones), "bones")
    names = [b.name for b in rig.data.bones]
    keep = [n for n in names if any(k in n.lower() for k in
            ("root", "spine", "pelvis", "clav", "shoulder", "upperarm", "lowerarm", "wrist", "hand",
             "upperleg", "lowerleg", "foot", "neck", "head", "breast"))]
    print(keep)
    print("dims", tuple(round(v, 3) for v in mesh.dimensions))
    print("vgroups sample", [g.name for g in mesh.vertex_groups][:12])
