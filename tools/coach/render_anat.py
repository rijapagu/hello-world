"""Prototype of the anatomical coach renderer (mirrors what CoachAnimation.kt will draw)."""
import math
import sys
from PIL import Image, ImageDraw

sys.path.insert(0, sys.argv[3] if len(sys.argv) > 3 else ".")
import coach_author as ca  # noqa: E402

SS = 3  # supersampling for antialiasing

# Width profiles: (t along segment, front half-width, back half-width) in world units.
THIGH = [(0, .046, .058), (.18, .050, .050), (.5, .044, .038), (.82, .034, .030), (1, .027, .026)]
SHIN = [(0, .025, .027), (.22, .024, .042), (.45, .021, .034), (.8, .016, .020), (1, .015, .016)]
UPPER = [(0, .034, .034), (.2, .036, .031), (.55, .031, .028), (1, .022, .022)]
FORE = [(0, .024, .025), (.25, .027, .025), (.7, .019, .018), (1, .015, .014)]
TORSO = [(0, .050, .062), (.14, .047, .060), (.32, .043, .045), (.5, .048, .044), (.68, .062, .051),
         (.83, .064, .054), (.94, .052, .050), (1, .036, .042)]
NECK = [(0, .026, .030), (1, .022, .024)]
HAND = [(0, .016, .016), (.6, .018, .017), (1, .011, .012)]
FOOT = [(-.35, .024, .010), (0, .026, .010), (.55, .018, .010), (1, .010, .010)]

SKIN = (224, 172, 135)
SHIRT = (60, 72, 98)
SHORTS = (36, 42, 56)
SHOE = (225, 228, 235)
HAIR = (45, 36, 32)
GLOW = (255, 106, 44)
OUTLINE = (12, 12, 16)


def dark(c, k=.68):
    return tuple(int(v * k) for v in c)


def catmull(pts, n=6):
    out = []
    for i in range(len(pts) - 1):
        p0 = pts[i - 1] if i > 0 else pts[i]
        p1, p2 = pts[i], pts[i + 1]
        p3 = pts[i + 2] if i + 2 < len(pts) else pts[i + 1]
        for k in range(n):
            t = k / n
            t2, t3 = t * t, t * t * t
            out.append(tuple(.5 * ((2 * p1[j]) + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t2
                                   + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t3) for j in (0, 1)))
    out.append(pts[-1])
    return out


def outline(a, b, prof, sign, t0=None, t1=None, length=None):
    """Closed contour of a body segment from a to b with a muscle profile; sign picks the front side."""
    dx, dy = b[0] - a[0], b[1] - a[1]
    L = math.hypot(dx, dy) or 1e-6
    ux, uy = dx / L, dy / L
    if length is not None:
        L = length
    nx, ny = uy * sign, -ux * sign  # front normal
    prof = [p for p in prof if (t0 is None or p[0] >= t0 - 1e-9) and (t1 is None or p[0] <= t1 + 1e-9)]
    front = [(a[0] + ux * L * t + nx * f, a[1] + uy * L * t + ny * f) for t, f, _ in prof]
    back = [(a[0] + ux * L * t - nx * bk, a[1] + uy * L * t - ny * bk) for t, _, bk in prof]
    # Rounded caps: half-circle arcs at both ends, swept through the segment's outward direction
    # (+u at the end, -u at the start) so the contour never self-intersects.
    def cap(t, f, bk, forward):
        cx = a[0] + ux * L * t + nx * (f - bk) / 2
        cy = a[1] + uy * L * t + ny * (f - bk) / 2
        r = (f + bk) / 2
        if forward:
            start = math.atan2(ny, nx)          # from the front side…
            ox, oy = ux, uy                     # …through +u…
        else:
            start = math.atan2(-ny, -nx)        # from the back side…
            ox, oy = -ux, -uy                   # …through -u
        mid = start + math.pi / 2
        sgn = 1 if (math.cos(mid) * ox + math.sin(mid) * oy) > 0 else -1
        return [(cx + math.cos(start + sgn * math.pi * k / 8) * r, cy + math.sin(start + sgn * math.pi * k / 8) * r)
                for k in range(1, 8)]
    tE, fE, bE = prof[-1]
    tS, fS, bS = prof[0]
    return catmull(front) + cap(tE, fE, bE, True) + catmull(back[::-1]) + cap(tS, fS, bS, False)


def mix(c, g, a=.72):
    return tuple(int(c[i] * (1 - a) + g[i] * a) for i in range(3))


def render_pose(dr, s, T, k, glow, build):
    ow = max(2, int(.0075 * k))

    def group(parts):
        """parts: list of (pts, color). Outline pass for the whole group, then fills: only the
        silhouette edge gets a contour, joints stay seamless."""
        for pts, _ in parts:
            dr.polygon([T(p) for p in pts], fill=OUTLINE, outline=OUTLINE, width=ow)
        for pts, col in parts:
            dr.polygon([T(p) for p in pts], fill=col)

    def sc(prof, m=None):
        m = build if m is None else m
        return [(t, f * m, b * m) for t, f, b in prof]

    def front_only(prof):
        return [(t, f, -f * .05) for t, f, b in prof]

    def back_only(prof):
        return [(t, -b * .05, b) for t, f, b in prof]

    def hand_pts(el, wr):
        dx, dy = wr[0] - el[0], wr[1] - el[1]
        L = math.hypot(dx, dy) or 1e-6
        return outline(wr, (wr[0] + dx / L * .06, wr[1] + dy / L * .06), HAND, 1)

    def arm(sh, el, wr, skin, far):
        parts = [(outline(sh, el, sc(UPPER), 1), skin), (outline(el, wr, sc(FORE), 1), skin),
                 (hand_pts(el, wr), skin)]
        g = None if far else glow
        if g and "BICEPS" in g:
            parts.append((outline(sh, el, front_only(sc(UPPER)), 1, t0=.1, t1=.85), mix(skin, GLOW)))
            parts.append((outline(el, wr, front_only(sc(FORE)), 1, t1=.7), mix(skin, GLOW, .5)))
        if g and "TRICEPS" in g:
            parts.append((outline(sh, el, back_only(sc(UPPER)), 1, t0=.1, t1=.9), mix(skin, GLOW)))
        if g and "DELTS" in g:
            parts.append((outline(sh, el, sc(UPPER), 1, t1=.32), mix(skin, GLOW)))
        group(parts)

    def leg(hip, kn, an, to, skin, shorts, shoe, far):
        g = None if far else glow
        parts = [(outline(hip, kn, sc(THIGH), 1), skin), (outline(kn, an, sc(SHIN), 1), skin),
                 (outline(an, to, FOOT, -1, length=.075), shoe)]
        if g and "QUADS" in g:
            parts.append((outline(hip, kn, front_only(sc(THIGH)), 1, t0=.45), mix(skin, GLOW)))
        if g and "HAMS" in g:
            parts.append((outline(hip, kn, back_only(sc(THIGH)), 1, t0=.45), mix(skin, GLOW)))
        if g and "CALVES" in g:
            parts.append((outline(kn, an, back_only(sc(SHIN)), 1, t0=.08, t1=.7), mix(skin, GLOW)))
        parts.append((outline(hip, kn, sc(THIGH), 1, t1=.5), shorts))
        if g and "QUADS" in g:
            parts.append((outline(hip, kn, front_only(sc(THIGH)), 1, t0=.18, t1=.5), mix(shorts, GLOW, .6)))
        group(parts)
        dr.line([T(an), T(to)], fill=dark(shoe, .55), width=max(1, int(.005 * k)))

    # far side
    arm(s["sh"], s["eF"], s["hF"], dark(SKIN), True)
    leg(s["hip"], s["kF"], s["aF"], s["tF"], dark(SKIN), dark(SHORTS), dark(SHOE), True)

    # torso + neck + head as one group
    hx, hy = s["head"]
    ax, ay = hx - s["sh"][0], hy - s["sh"][1]
    L = math.hypot(ax, ay) or 1e-6
    ux, uy = ax / L, ay / L
    nx, ny = -uy, ux  # face direction
    c = (hx + ux * .012, hy + uy * .012)
    r = ca.HEAD_R

    def circ(cx, cy, rr, n=28):
        return [(cx + math.cos(i * 2 * math.pi / n) * rr, cy + math.sin(i * 2 * math.pi / n) * rr) for i in range(n)]

    chin = (c[0] + nx * r * .5 - ux * r * .55, c[1] + ny * r * .5 - uy * r * .55)
    nose = [(c[0] + nx * r * .85 + ux * r * .08, c[1] + ny * r * .85 + uy * r * .08),
            (c[0] + nx * r * 1.22 - ux * r * .12, c[1] + ny * r * 1.22 - uy * r * .12),
            (c[0] + nx * r * .85 - ux * r * .3, c[1] + ny * r * .85 - uy * r * .3)]
    torso_prof = sc(TORSO)
    parts = [(outline(s["hip"], s["sh"], torso_prof, -1), SHIRT),
             (outline(s["sh"], s["head"], NECK, -1), SKIN),
             (circ(c[0], c[1], r), SKIN), (circ(chin[0], chin[1], r * .45, 18), SKIN), (nose, SKIN)]
    if "CHEST" in glow:
        parts.append((outline(s["hip"], s["sh"], front_only(torso_prof), -1, t0=.6, t1=.94), mix(SHIRT, GLOW)))
    if "ABS" in glow:
        parts.append((outline(s["hip"], s["sh"], front_only(torso_prof), -1, t0=.28, t1=.62), mix(SHIRT, GLOW)))
    if "LATS" in glow:
        parts.append((outline(s["hip"], s["sh"], back_only(torso_prof), -1, t0=.45, t1=.9), mix(SHIRT, GLOW)))
    if "LOWBACK" in glow:
        parts.append((outline(s["hip"], s["sh"], back_only(torso_prof), -1, t0=.2, t1=.45), mix(SHIRT, GLOW)))
    parts.append((outline(s["hip"], s["sh"], torso_prof, -1, t1=.24), SHORTS))
    if "GLUTES" in glow:
        parts.append((outline(s["hip"], s["sh"], back_only(torso_prof), -1, t1=.2), mix(SHORTS, GLOW, .6)))
    group(parts)
    # hair, eye, ear
    base = math.atan2(-ny, -nx)
    hc = (c[0] - nx * r * .12 + ux * r * .16, c[1] - ny * r * .12 + uy * r * .16)
    hair = [(hc[0] + math.cos(base + a) * r * 1.02, hc[1] + math.sin(base + a) * r * 1.02)
            for a in [(-1.9 + i * .19) for i in range(21)]]
    dr.polygon([T(p) for p in hair], fill=HAIR)
    ear = (c[0] - nx * r * .05 - ux * r * .05, c[1] - ny * r * .05 - uy * r * .05)
    ex, ey = T(ear); er = .012 * k
    dr.ellipse([ex - er * .7, ey - er, ex + er * .7, ey + er], fill=dark(SKIN, .85))
    eye = (c[0] + nx * r * .55 + ux * r * .12, c[1] + ny * r * .55 + uy * r * .12)
    ex, ey = T(eye); er = .0065 * k
    dr.ellipse([ex - er, ey - er, ex + er, ey + er], fill=(30, 25, 25))

    # near side
    leg(s["hip"], s["kN"], s["aN"], s["tN"], SKIN, SHORTS, SHOE, False)
    arm(s["sh"], s["eN"], s["hN"], SKIN, False)


GLOW_BY_SCENE = {"PUSH_UP": {"CHEST", "TRICEPS", "DELTS"}, "PULL_UP": {"LATS", "BICEPS"},
                 "SQUAT": {"QUADS", "GLUTES"}, "PLANK": {"ABS"}, "DEAD_HANG": {"BICEPS", "LATS"},
                 "ACTIVE_HANG": {"LATS"}, "DIP": {"TRICEPS", "CHEST"}, "REVERSE_LUNGE": {"QUADS", "GLUTES"},
                 "GLUTE_BRIDGE": {"GLUTES", "HAMS"}, "AB_WHEEL": {"ABS", "LATS"}, "CALF_RAISE": {"CALVES"},
                 "HOLLOW": {"ABS"}}


def render(name, keys, props, cell=300, build=1.0):
    x0, y0, x1, y1 = ca.bounds(keys, props)
    n = len(keys)
    W, H = cell * n * SS, (cell + 20) * SS
    img = Image.new("RGB", (W, H), (26, 28, 36))
    dr = ImageDraw.Draw(img)
    scale = min(cell / (x1 - x0), cell / (y1 - y0)) * .95 * SS
    glow = GLOW_BY_SCENE.get(name, set())
    for i, kf in enumerate(keys):
        ox = i * cell * SS + (cell * SS - (x1 - x0) * scale) / 2
        T = lambda p, ox=ox: (ox + (p[0] - x0) * scale, 20 * SS + (p[1] - y0) * scale)  # noqa: E731
        dr.line([T((x0, 1.0)), T((x1, 1.0))], fill=(70, 74, 90), width=2 * SS)
        for pr in props:
            if pr[0] == "Bar":
                for xx in (pr[2], pr[3]):
                    dr.line([T((xx, pr[1])), T((xx, 1.0))], fill=(90, 96, 112), width=4 * SS)
                dr.line([T((pr[2] - .02, pr[1])), T((pr[3] + .02, pr[1]))], fill=(160, 168, 185), width=7 * SS)
            elif pr[0] == "Bench":
                dr.rectangle([T((pr[1], pr[3])), T((pr[2], pr[3] + .05))], fill=(70, 74, 90))
        render_pose(dr, kf.pose.solve(), T, scale, glow, build)
        for pr in props:
            if pr[0] == "Wheel":
                s = kf.pose.solve()
                cx, cy = T((s["hN"][0] + .02, s["hN"][1] + .035)); r = .045 * scale
                dr.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(160, 168, 185), width=4 * SS)
    return img.resize((cell * n, cell + 20), Image.LANCZOS)


if __name__ == "__main__":
    out = sys.argv[1]
    names = sys.argv[2].split(",")
    rows = [render(nm, *ca.SC[nm]) for nm in names]
    W = max(r.width for r in rows)
    sheet = Image.new("RGB", (W, sum(r.height for r in rows)), (26, 28, 36))
    y = 0
    for r in rows:
        sheet.paste(r, (0, y)); y += r.height
    sheet.save(out)
