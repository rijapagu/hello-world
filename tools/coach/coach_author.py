"""Authoring tool for the Daily Strength coach animations.

Single source of truth for every exercise scene. It mirrors the Kotlin IK in CoachModel.kt,
renders contact sheets (one row per scene, one cell per keyframe) for visual review, and emits
CoachMoves.kt. Usage:  python3 -I coach_author.py <out_dir> <kotlin_out_path>
"""
import math
import sys
from PIL import Image, ImageDraw

TORSO, NECK, HEAD_R = 0.30, 0.085, 0.058
UA, FA, TH, SH, FOOT = 0.15, 0.14, 0.22, 0.21, 0.065


def d(deg):
    r = math.radians(deg)
    return (math.cos(r), math.sin(r))


def add(a, b, s=1.0):
    return (a[0] + b[0] * s, a[1] + b[1] * s)


def ik(root, target, l1, l2, bend):
    dx, dy = target[0] - root[0], target[1] - root[1]
    a = math.atan2(dy, dx)
    dist = min(max(math.hypot(dx, dy), abs(l1 - l2) + 1e-3), l1 + l2 - 1e-4)
    c = max(-1.0, min(1.0, (l1 * l1 + dist * dist - l2 * l2) / (2 * l1 * dist)))
    ang = a + bend * math.acos(c)
    return add(root, (math.cos(ang), math.sin(ang)), l1), add(root, (math.cos(a), math.sin(a)), dist)


class Pose:
    def __init__(self, hip, torso, handN, footN, handF=None, footF=None, head=None, toeN=0.0, toeF=None):
        self.hip, self.torso, self.handN, self.footN = hip, torso, handN, footN
        self.handF_explicit, self.footF_explicit, self.toeF_explicit = handF, footF, toeF
        self.handF = handF if handF else (handN[0] - 0.025, handN[1] + 0.004)
        self.footF = footF if footF else (footN[0] - 0.05, footN[1])
        self.head, self.toeN = head, toeN
        self.toeF = toeF if toeF is not None else toeN

    def with_(self, **kw):
        args = dict(hip=self.hip, torso=self.torso, handN=self.handN, footN=self.footN,
                    handF=self.handF_explicit, footF=self.footF_explicit, head=self.head,
                    toeN=self.toeN, toeF=self.toeF_explicit)
        args.update(kw)
        return Pose(**args)

    def solve(self):
        sh = add(self.hip, d(self.torso), TORSO)
        head = add(sh, d(self.head if self.head is not None else self.torso), NECK)
        eN, hN = ik(sh, self.handN, UA, FA, 1)
        eF, hF = ik(sh, self.handF, UA, FA, 1)
        kN, aN = ik(self.hip, self.footN, TH, SH, -1)
        kF, aF = ik(self.hip, self.footF, TH, SH, -1)
        return dict(hip=self.hip, sh=sh, head=head, eN=eN, hN=hN, eF=eF, hF=hF, kN=kN, aN=aN,
                    tN=add(aN, d(self.toeN), FOOT), kF=kF, aF=aF, tF=add(aF, d(self.toeF), FOOT))


class Key:
    def __init__(self, pose, move=0.9, hold=0.0):
        self.pose, self.move, self.hold = pose, move, hold


def K(pose, move=0.9, hold=0.0):
    return Key(pose, move, hold)


def P(x, y):
    return (x, y)


# --------------------------------------------------------------------------------------------
# Scenes
# --------------------------------------------------------------------------------------------
STAND = Pose(P(.50, .57), -90, P(.53, .56), P(.53, 1.0), footF=P(.47, 1.0))
SC = {}

# ---- Legs
sq_up = Pose(P(.50, .57), -90, P(.78, .30), P(.55, 1.0), footF=P(.50, 1.0))
sq_dn = Pose(P(.40, .80), -55, P(.84, .56), P(.55, 1.0), footF=P(.50, 1.0))
SC["SQUAT"] = ([K(sq_up, .9, .35), K(sq_dn, 1.1, .2)], [])
air = Pose(P(.50, .45), -90, P(.56, -.11), P(.55, .88), footF=P(.50, .88), toeN=45)
SC["JUMP_SQUAT"] = ([K(sq_up, .5, .2), K(sq_dn, .7, .1), K(air, .3, .08), K(sq_up, .3, .1)], [])

split_top = Pose(P(.48, .60), -90, P(.54, .59), P(.66, 1.0), footF=P(.30, 1.0), toeF=60)
split_bot = Pose(P(.48, .76), -88, P(.54, .75), P(.66, 1.0), footF=P(.30, 1.0), toeF=60)
SC["SPLIT_SQUAT"] = ([K(split_top, .9, .3), K(split_bot, 1.0, .2)], [])
bulg_top = Pose(P(.50, .60), -90, P(.56, .59), P(.72, 1.0), footF=P(.24, .76), toeF=0)
bulg_bot = Pose(P(.50, .79), -82, P(.58, .76), P(.72, 1.0), footF=P(.24, .76), toeF=0)
SC["BULGARIAN"] = ([K(bulg_top, .9, .3), K(bulg_bot, 1.1, .2)], [("Bench", .10, .30, .80)])
rl_top = Pose(P(.50, .57), -90, P(.55, .56), P(.55, 1.0), footF=P(.50, 1.0))
rl_bot = Pose(P(.46, .77), -88, P(.52, .76), P(.63, 1.0), footF=P(.27, 1.0), toeF=60)
SC["REVERSE_LUNGE"] = ([K(rl_top, .9, .3), K(rl_bot, 1.0, .2)], [])
ws = Pose(P(.36, .78), -90, P(.56, .76), P(.58, 1.0), footF=P(.55, 1.0))
SC["WALL_SIT"] = ([K(ws, 1.6), K(ws.with_(hip=P(.36, .773)), 1.6)], [("Wall", .30)])
cos_top = Pose(P(.52, .57), -90, P(.62, .42), P(.42, 1.0), footF=P(.64, 1.0))
cos_bot = Pose(P(.40, .84), -68, P(.74, .62), P(.46, 1.0), footF=P(.86, .97), toeF=-60)
SC["COSSACK"] = ([K(cos_top, 1.0, .3), K(cos_bot, 1.2, .3)], [])
gb_dn = Pose(P(.50, .94), 180, P(.48, .99), P(.66, 1.0), handF=P(.46, .99), footF=P(.84, .64), head=180, toeF=-60)
gb_up = Pose(P(.46, .80), 148, P(.48, .99), P(.66, 1.0), handF=P(.46, .99), footF=P(.86, .52), head=172, toeF=-60)
SC["GLUTE_BRIDGE"] = ([K(gb_dn, .9, .3), K(gb_up, .9, .4)], [])
SC["CALF_RAISE"] = ([K(STAND, .7, .3),
                     K(STAND.with_(hip=P(.50, .53), handN=P(.53, .52), footN=P(.53, .96), footF=P(.47, .96),
                                   toeN=40, toeF=40), .7, .4)], [])

# ---- Push
pu_up = Pose(P(.504, .813), -20, P(.786, 1.0), P(.10, .96), handF=P(.76, 1.0), footF=P(.07, .96), toeN=110)
pu_dn = pu_up.with_(hip=P(.527, .913), torso=-6.3)
SC["PUSH_UP"] = ([K(pu_up, .9, .3), K(pu_dn, 1.0, .15)], [])
kp_up = Pose(P(.56, .82), -22, P(.84, 1.0), P(.22, .88), handF=P(.82, 1.0), footF=P(.19, .88), toeN=170)
kp_dn = kp_up.with_(hip=P(.57, .88), torso=-8)
SC["KNEE_PUSH_UP"] = ([K(kp_up, .9, .3), K(kp_dn, 1.0, .15)], [])
ip_up = Pose(P(.383, .636), -48.9, P(.58, .70), P(.10, .96), handF=P(.56, .70), footF=P(.07, .96), toeN=110)
ip_dn = ip_up.with_(hip=P(.467, .736), torso=-31.4)
SC["INCLINE_PUSH_UP"] = ([K(ip_up, .9, .3), K(ip_dn, 1.0, .15)], [("Bench", .48, .72, .70)])
pk_up = Pose(P(.42, .50), 60.8, P(.70, 1.0), P(.22, .90), handF=P(.68, 1.0), footF=P(.19, .90), toeN=110)
pk_dn = pk_up.with_(hip=P(.45, .52), torso=75)
SC["PIKE_PUSH_UP"] = ([K(pk_up, .9, .3), K(pk_dn, 1.0, .15)], [])
dip_up = Pose(P(.524, .559), -85, P(.55, .55), P(.40, .90), handF=P(.53, .55), footF=P(.37, .90), toeN=120)
dip_dn = dip_up.with_(hip=P(.467, .732), torso=-70, footN=P(.32, .86), footF=P(.29, .86))
SC["DIP"] = ([K(dip_up, .9, .3), K(dip_dn, 1.1, .15)], [("Bar", .55, .40, .70)])
bd_up = Pose(P(.38, .74), -90, P(.37, .72), P(.82, .97), handF=P(.35, .72), footF=P(.79, .97), toeN=-70)
bd_dn = bd_up.with_(hip=P(.394, .879), torso=-85)
SC["BENCH_DIP"] = ([K(bd_up, .9, .3), K(bd_dn, 1.0, .15)], [("Bench", .16, .40, .72)])

# ---- Pull
BAR_HI = ("Bar", -.10, .30, .72)
hang = Pose(P(.50, .49), -90, P(.50, -.10), P(.51, .90), handF=P(.47, -.10), footF=P(.48, .90), toeN=60)
SC["DEAD_HANG"] = ([K(hang, 1.5), K(hang.with_(hip=P(.506, .495)), 1.5)], [BAR_HI])
scap = hang.with_(hip=P(.50, .465), footN=P(.51, .875), footF=P(.48, .875))
SC["SCAPULAR"] = ([K(hang, .7, .4), K(scap, .7, .5)], [BAR_HI])
SC["ACTIVE_HANG"] = ([K(scap, 1.5), K(scap.with_(hip=P(.504, .47)), 1.5)], [BAR_HI])
pull_up = hang.with_(hip=P(.506, .30), torso=-95, footN=P(.47, .70), footF=P(.44, .70))
SC["PULL_UP"] = ([K(hang, 1.0, .4), K(pull_up, 1.1, .3)], [BAR_HI])
SC["NEGATIVE_PULL_UP"] = ([K(pull_up, .8, .6), K(hang, 3.0, .4)], [BAR_HI])
SC["ASSISTED_PULL_UP"] = ([K(hang, 1.0, .4), K(pull_up, 1.1, .3)], [BAR_HI, ("Band", P(.50, -.10), "KNEE_N")])
kr_up = hang.with_(hip=P(.50, .47), footN=P(.66, .56), footF=P(.63, .56), toeN=0)
SC["KNEE_RAISE"] = ([K(hang, .9, .3), K(kr_up, .9, .3)], [BAR_HI])
row_out = Pose(P(.48, .58), -85, P(.76, .42), P(.52, 1.0), handF=P(.74, .43), footF=P(.46, 1.0))
row_in = row_out.with_(handN=P(.56, .42), handF=P(.54, .43))
SC["BAND_ROW"] = ([K(row_out, .9, .3), K(row_in, .8, .3)], [("Band", P(.98, .48), "HAND_N")])

# ---- Core
pl = Pose(P(.522, .878), -11, P(.95, .98), P(.10, .96), handF=P(.93, .98), footF=P(.07, .96), toeN=110)
SC["PLANK"] = ([K(pl, 1.6), K(pl.with_(hip=P(.522, .871)), 1.6)], [])
sp = Pose(P(.50, .82), -20, P(.785, 1.02), P(.10, .97), handF=P(.80, .43), footF=P(.10, .95), toeN=90)
SC["SIDE_PLANK"] = ([K(sp, 1.6), K(sp.with_(hip=P(.50, .812)), 1.6)], [])
ho = Pose(P(.50, .96), 200, P(-.05, .80), P(.92, .86), handF=P(-.07, .81), footF=P(.92, .87), head=205, toeN=-10)
SC["HOLLOW"] = ([K(ho, 1.5), K(ho.with_(footN=P(.92, .875), footF=P(.92, .885)), 1.5)], [])
ls = Pose(P(.48, .88), -90, P(.50, .89), P(.91, .86), handF=P(.48, .89), footF=P(.91, .87), toeN=-45)
SC["L_SIT"] = ([K(ls, 1.4), K(ls.with_(hip=P(.48, .874)), 1.4)], [("Blocks", .49, .89)])
db = Pose(P(.55, .95), 180, P(.25, .66), P(.76, .73), handF=P(.23, .66), footF=P(.74, .73), head=180)
SC["DEAD_BUG"] = ([K(db, .8, .2), K(db.with_(handF=P(-.03, .92), footN=P(.98, .90)), 1.0, .3),
                   K(db, .8, .2), K(db.with_(handN=P(-.03, .92), footF=P(.98, .90)), 1.0, .3)], [])
bdg = Pose(P(.40, .77), -10, P(.72, 1.0), P(.20, .99), handF=P(.70, 1.0), footF=P(.17, .99), toeN=180)
SC["BIRD_DOG"] = ([K(bdg, .8, .2), K(bdg.with_(handN=P(1.0, .66), footF=P(-.02, .74)), 1.0, .4),
                   K(bdg, .8, .2), K(bdg.with_(handF=P(1.0, .66), footN=P(-.02, .74)), 1.0, .4)], [])
rt = Pose(P(.45, .95), -110, P(.62, .72), P(.80, .80), handF=P(.58, .74), footF=P(.78, .80), head=-95)
SC["RUSSIAN_TWIST"] = ([K(rt, .7, .1), K(rt.with_(handN=P(.50, .80), handF=P(.46, .82)), .7, .1)], [])
aw_in = Pose(P(.29, .80), -30, P(.62, .92), P(.10, .93), handF=P(.60, .92), footF=P(.08, .93), toeN=170)
aw_out = aw_in.with_(hip=P(.45, .90), torso=-8, handN=P(1.02, .92), handF=P(1.00, .92))
SC["AB_WHEEL"] = ([K(aw_in, 1.0, .3), K(aw_out, 1.6, .3)], [("Wheel",)])

# ---- Mobility
circle = []
for k, ang in enumerate([0, -45, -90, -135, 180, 135, 90, 45]):
    hand = add(P(.50, .27), d(ang), .29)
    circle.append(K(STAND.with_(handN=hand, handF=add(hand, (-.02, .004))), .38))
SC["SHOULDER_CIRCLES"] = (circle, [])
hipm = Pose(P(.50, .57), -90, P(.54, .57), P(.80, .80), footF=P(.49, 1.0))
SC["HIP_SWINGS"] = ([K(hipm, .8), K(hipm.with_(footN=P(.30, .93)), .8)], [])
ank = Pose(P(.44, .76), -90, P(.52, .74), P(.64, 1.0), footF=P(.25, .99), toeF=180)
SC["ANKLE"] = ([K(ank, 1.0, .3), K(ank.with_(hip=P(.50, .76)), 1.0, .5)], [])
SC["THORACIC"] = ([K(bdg, .9, .2), K(bdg.with_(handN=P(.66, .42), head=-100), 1.2, .4),
                   K(bdg, .9, .1), K(bdg.with_(handN=P(.42, .98), head=150), 1.2, .4)], [])
SC["WRIST_ROCK"] = ([K(bdg.with_(hip=P(.45, .77)), 1.1, .3), K(bdg.with_(hip=P(.35, .77)), 1.1, .3)], [])
dsq = Pose(P(.42, .86), -72, P(.64, .66), P(.55, 1.0), handF=P(.63, .67), footF=P(.50, 1.0))
SC["DEEP_SQUAT_HOLD"] = ([K(dsq, 1.6), K(dsq.with_(hip=P(.42, .855)), 1.6)], [])

# ---- Recovery
reach = STAND.with_(handN=P(.53, -.03), handF=P(.51, -.03))
fold = Pose(P(.45, .57), 70, P(.62, 1.0), P(.53, 1.0), handF=P(.60, 1.0), footF=P(.47, 1.0))
SC["STRETCH_FLOW"] = ([K(STAND, .9, .4), K(reach, 1.2, .8), K(fold, 1.6, 1.2)], [])
roll = Pose(P(.60, .80), 170, P(.22, .80), P(.85, 1.0), handF=P(.20, .80), footF=P(.82, 1.0), head=200)
SC["FOAM_ROLL"] = ([K(roll, 1.3), K(roll.with_(hip=P(.66, .80)), 1.3)], [("Roller", P(.38, .92), .055)])
sit = Pose(P(.50, .92), -90, P(.66, .74), P(.74, .98), handF=P(.64, .75), footF=P(.70, .98))
SC["BREATHING"] = ([K(sit, 2.0), K(sit.with_(hip=P(.50, .91), torso=-92), 2.0)], [])
SC["NECK"] = ([K(STAND, 1.0, .3), K(STAND.with_(head=-55), 1.2, .8), K(STAND, 1.0, .3),
               K(STAND.with_(head=-125), 1.2, .8)], [])
ham_up = Pose(P(.35, .94), -90, P(.56, .90), P(.80, .98), handF=P(.54, .90), footF=P(.80, .97), toeN=-70)
ham_dn = ham_up.with_(torso=-22, handN=P(.84, .96), handF=P(.82, .96))
SC["HAMSTRING"] = ([K(ham_up, 1.0, .4), K(ham_dn, 1.5, 1.4)], [])
door_a = Pose(P(.50, .57), -90, P(.40, .18), P(.54, 1.0), handF=P(.53, .55), footF=P(.48, 1.0))
door_b = door_a.with_(hip=P(.58, .57), torso=-78, footN=P(.62, 1.0), footF=P(.50, 1.0))
SC["CHEST_DOOR"] = ([K(door_a, 1.0, .4), K(door_b, 1.3, 1.2)], [("Wall", .40)])
hf_a = Pose(P(.44, .76), -90, P(.47, .02), P(.66, 1.0), handF=P(.50, .74), footF=P(.25, .99), toeF=180)
hf_b = hf_a.with_(hip=P(.51, .78), torso=-97)
SC["HIP_FLEXOR"] = ([K(hf_a, 1.0, .4), K(hf_b, 1.3, 1.2)], [])

# ---- Avatar showcase (idle + flex)
flex = STAND.with_(handN=P(.56, .10), handF=P(.46, .10))
SC["IDLE"] = ([K(STAND, 1.4, 1.0), K(STAND.with_(hip=P(.50, .566)), 1.4, .6), K(flex, .6, 1.2)], [])

EXERCISE_SCENES = {
    "assisted_pullup": "ASSISTED_PULL_UP", "negative_pullup": "NEGATIVE_PULL_UP", "dead_hang": "DEAD_HANG",
    "active_hang": "ACTIVE_HANG", "chin_up": "PULL_UP", "scapular_pullup": "SCAPULAR",
    "resistance_band_row": "BAND_ROW", "wide_pullup": "PULL_UP", "commando_pullup": "PULL_UP",
    "band_assisted_pullup": "ASSISTED_PULL_UP",
    "push_up": "PUSH_UP", "incline_push_up": "INCLINE_PUSH_UP", "knee_push_up": "KNEE_PUSH_UP", "dip": "DIP",
    "bench_dip": "BENCH_DIP", "pike_push_up": "PIKE_PUSH_UP", "diamond_push_up": "PUSH_UP",
    "archer_push_up": "PUSH_UP", "pseudo_planche_push_up": "PUSH_UP",
    "squat": "SQUAT", "split_squat": "SPLIT_SQUAT", "bulgarian_split_squat": "BULGARIAN",
    "reverse_lunge": "REVERSE_LUNGE", "wall_sit": "WALL_SIT", "jump_squat": "JUMP_SQUAT",
    "cossack_squat": "COSSACK", "single_leg_glute_bridge": "GLUTE_BRIDGE", "calf_raise": "CALF_RAISE",
    "ab_wheel_rollout": "AB_WHEEL", "plank": "PLANK", "side_plank": "SIDE_PLANK", "hollow_hold": "HOLLOW",
    "knee_raise": "KNEE_RAISE", "l_sit_hold": "L_SIT", "dead_bug": "DEAD_BUG", "bird_dog": "BIRD_DOG",
    "russian_twist": "RUSSIAN_TWIST",
    "shoulder_mobility": "SHOULDER_CIRCLES", "hip_mobility": "HIP_SWINGS", "ankle_mobility": "ANKLE",
    "thoracic_rotation": "THORACIC", "wrist_mobility": "WRIST_ROCK", "deep_squat_hold": "DEEP_SQUAT_HOLD",
    "stretching_sequence": "STRETCH_FLOW", "foam_roll_sequence": "FOAM_ROLL",
    "cooldown_breathing": "BREATHING", "neck_release": "NECK", "hamstring_stretch": "HAMSTRING",
    "chest_doorway_stretch": "CHEST_DOOR", "hip_flexor_stretch": "HIP_FLEXOR",
}
CATEGORY_SCENES = {"PULL": "PULL_UP", "PUSH": "PUSH_UP", "LEGS": "SQUAT", "CORE": "PLANK",
                   "MOBILITY": "SHOULDER_CIRCLES", "RECOVERY": "STRETCH_FLOW"}

# --------------------------------------------------------------------------------------------
# Rendering (review contact sheets)
# --------------------------------------------------------------------------------------------
W = dict(torso=.12, neck=.045, ua=.058, fa=.048, th=.085, sh=.06, foot=.045)


def bounds(keys, props):
    xs, ys = [], [1.0]
    for k in keys:
        s = k.pose.solve()
        for v in s.values():
            xs.append(v[0]); ys.append(v[1])
    for pr in props:
        if pr[0] == "Bar":
            xs += [pr[2], pr[3]]; ys.append(pr[1])
        elif pr[0] == "Bench":
            xs += [pr[1], pr[2]]; ys.append(pr[3])
    pad = 0.09
    return min(xs) - pad, min(ys) - pad, max(xs) + pad, max(ys) + 0.04


def render(name, keys, props, cell=230):
    x0, y0, x1, y1 = bounds(keys, props)
    n = len(keys)
    img = Image.new("RGB", (cell * n, cell + 24), (11, 11, 15))
    dr = ImageDraw.Draw(img)
    scale = min(cell / (x1 - x0), cell / (y1 - y0)) * 0.95
    for i, k in enumerate(keys):
        ox = i * cell + (cell - (x1 - x0) * scale) / 2

        def T(pt):
            return (ox + (pt[0] - x0) * scale, 24 + (pt[1] - y0) * scale)

        def seg(a, b, w, col):
            dr.line([T(a), T(b)], fill=col, width=max(1, int(w * scale)))
            r = w * scale / 2
            for q in (a, b):
                cx, cy = T(q)
                dr.ellipse([cx - r, cy - r, cx + r, cy + r], fill=col)

        dr.line([T((x0, 1.0)), T((x1, 1.0))], fill=(60, 60, 75), width=2)
        for pr in props:
            if pr[0] == "Bar":
                dr.line([T((pr[2], pr[1])), T((pr[3], pr[1]))], fill=(150, 160, 180), width=5)
                for xx in (pr[2], pr[3]):
                    dr.line([T((xx, pr[1])), T((xx, 1.0))], fill=(90, 95, 110), width=3)
            elif pr[0] == "Bench":
                dr.rectangle([T((pr[1], pr[3])), T((pr[2], pr[3] + .05))], fill=(60, 64, 80))
                dr.line([T((pr[1] + .02, pr[3])), T((pr[1] + .02, 1.0))], fill=(60, 64, 80), width=3)
                dr.line([T((pr[2] - .02, pr[3])), T((pr[2] - .02, 1.0))], fill=(60, 64, 80), width=3)
            elif pr[0] == "Wall":
                dr.rectangle([T((pr[1] - .05, y0)), T((pr[1], 1.0))], fill=(36, 40, 51))
            elif pr[0] == "Blocks":
                dr.rectangle([T((pr[1] - .06, pr[2])), T((pr[1] + .06, 1.0))], fill=(60, 64, 80))
            elif pr[0] == "Roller":
                cx, cy = T(pr[1]); r = pr[2] * scale
                dr.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(58, 110, 165))
        s = k.pose.solve()
        far, near = (125, 132, 150), (232, 235, 242)
        seg(s["sh"], s["eF"], W["ua"], far); seg(s["eF"], s["hF"], W["fa"], far)
        seg(s["hip"], s["kF"], W["th"], far); seg(s["kF"], s["aF"], W["sh"], far); seg(s["aF"], s["tF"], W["foot"], far)
        seg(s["hip"], s["sh"], W["torso"], near)
        seg(s["sh"], s["head"], W["neck"], near)
        cx, cy = T(s["head"]); r = HEAD_R * scale
        dr.ellipse([cx - r, cy - r, cx + r, cy + r], fill=near)
        seg(s["hip"], s["kN"], W["th"], near); seg(s["kN"], s["aN"], W["sh"], near); seg(s["aN"], s["tN"], W["foot"], near)
        seg(s["sh"], s["eN"], W["ua"], (255, 106, 44)); seg(s["eN"], s["hN"], W["fa"], (255, 106, 44))
        for pr in props:
            if pr[0] == "Wheel":
                cx, cy = T((s["hN"][0], s["hN"][1] + .035)); r = .045 * scale
                dr.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(150, 160, 180), width=4)
            elif pr[0] == "Band":
                end = s["hN"] if pr[2] == "HAND_N" else s["kN"]
                dr.line([T(pr[1]), T(end)], fill=(53, 199, 122), width=3)
        dr.text((i * cell + 6, 4), f"{name} k{i}", fill=(200, 200, 200))
    return img


# --------------------------------------------------------------------------------------------
# Kotlin emission
# --------------------------------------------------------------------------------------------
def f(v):
    return f"{v:.4g}f".replace("e", "E")


def kp(pt):
    return f"P({f(pt[0])}, {f(pt[1])})"


def kpose(ps):
    parts = [f"hip = {kp(ps.hip)}", f"torso = {f(ps.torso)}", f"handN = {kp(ps.handN)}", f"footN = {kp(ps.footN)}"]
    if ps.handF_explicit: parts.append(f"handF = {kp(ps.handF_explicit)}")
    if ps.footF_explicit: parts.append(f"footF = {kp(ps.footF_explicit)}")
    if ps.head is not None: parts.append(f"head = {f(ps.head)}")
    if ps.toeN: parts.append(f"toeN = {f(ps.toeN)}")
    if ps.toeF_explicit is not None: parts.append(f"toeF = {f(ps.toeF_explicit)}")
    return "Pose(" + ", ".join(parts) + ")"


def kprop(pr):
    t = pr[0]
    if t == "Bar": return f"Prop.Bar({f(pr[1])}, {f(pr[2])}, {f(pr[3])})"
    if t == "Bench": return f"Prop.Bench({f(pr[1])}, {f(pr[2])}, {f(pr[3])})"
    if t == "Wall": return f"Prop.Wall({f(pr[1])})"
    if t == "Blocks": return f"Prop.Blocks({f(pr[1])}, {f(pr[2])})"
    if t == "Wheel": return "Prop.Wheel"
    if t == "Band": return f"Prop.Band({kp(pr[1])}, Joint.{pr[2]})"
    if t == "Roller": return f"Prop.Roller({kp(pr[1])}, {f(pr[2])})"
    raise ValueError(t)


def emit_kotlin():
    out = ["// GENERATED by coach_author.py — edit the authoring script, not this file.",
           "package com.dailystrength.presentation.coach", "",
           "import com.dailystrength.domain.model.ExerciseCategory", "",
           "/** Exercise demonstration scenes for the animated coach (one per movement pattern). */",
           "object CoachMoves {", ""]
    for name, (keys, props) in SC.items():
        out.append(f"    private val {name} = Scene(")
        out.append("        keys = listOf(")
        for k in keys:
            out.append(f"            Key({kpose(k.pose)}, move = {f(k.move)}, hold = {f(k.hold)}),")
        out.append("        ),")
        out.append("        props = listOf(" + ", ".join(kprop(p) for p in props) + "),")
        out.append("    )")
        out.append("")
    out.append("    private val byExercise: Map<String, Scene> = mapOf(")
    for ex, sc in EXERCISE_SCENES.items():
        out.append(f"        \"{ex}\" to {sc},")
    out.append("    )")
    out.append("")
    out.append("    /** Idle/flex pose used for the avatar showcase. */")
    out.append("    val idle: Scene = IDLE")
    out.append("")
    out.append("    /** Scene for an exercise; falls back to its category's signature move, then idle. */")
    out.append("    fun sceneFor(exerciseId: String?, category: ExerciseCategory?): Scene =")
    out.append("        exerciseId?.let { byExercise[it] } ?: when (category) {")
    for cat, sc in CATEGORY_SCENES.items():
        out.append(f"            ExerciseCategory.{cat} -> {sc}")
    out.append("            null -> IDLE")
    out.append("        }")
    out.append("}")
    return "\n".join(out) + "\n"


if __name__ == "__main__":
    out_dir, kt_path = sys.argv[1], sys.argv[2]
    names = list(SC.keys())
    rows = [render(n, *SC[n]) for n in names]
    # Group rows into sheets of 8 for review.
    for s in range(0, len(rows), 8):
        chunk = rows[s:s + 8]
        wmax = max(r.width for r in chunk)
        sheet = Image.new("RGB", (wmax, sum(r.height for r in chunk)), (11, 11, 15))
        y = 0
        for r in chunk:
            sheet.paste(r, (0, y)); y += r.height
        sheet.save(f"{out_dir}/sheet_{s // 8}.png")
    with open(kt_path, "w") as fh:
        fh.write(emit_kotlin())
    missing = set(EXERCISE_SCENES.values()) - set(SC)
    print("scenes:", len(SC), "exercises mapped:", len(EXERCISE_SCENES), "missing:", missing)
