# coach3d — realistic 3D exercise clips

Generates the animated `.glb` demos in `app/src/main/assets/models/` with headless Blender + MPFB2
(MakeHuman). The human (base mesh, targets, rig) is **CC0**; MPFB's GPL code only *generates* the
character, so the exported model carries no GPL obligation.

## Setup (once)
```bash
uv venv -p 3.13 bvenv && uv pip install -p bvenv bpy==5.1.2
git clone --depth 1 -b v2.0.18 https://github.com/makehumancommunity/mpfb2
mkdir -p ~/.config/blender/5.1/extensions/user_default
cp -r mpfb2/src/mpfb ~/.config/blender/5.1/extensions/user_default/mpfb
```

## Files
- `mh_human.py` — builds the muscular male (macros + athletic local targets: lats, delts, arms…).
- `render_pullup.py` — still Cycles renders (from behind, lats highlighted) to review the look.
  `bvenv/bin/python render_pullup.py out/ 64`
- `build_clips.py` — **the main entry point**: one table (`CLIPS`) declares every bar exercise
  (grip, keyframes with height / scapular elevation / lateral shift, glowing muscles, band prop)
  and exports them all. Straight-arm keys solve the body height so elbows stay locked.
  `bvenv/bin/python build_clips.py ../../app/src/main/assets/models [clip ...]`
- `export_pullup.py` — shared helpers (cavity shading, colour baking, glow texture). Its own
  entry point is the first prototype: animates the pull-up (IK on the bar, baked to bone keys), bakes the look
  into vertex colours (clay skin, shorts, hair, shoes, cavity shading) and the lats mask into an
  emissive texture, and exports the `.glb`.
  `bvenv/bin/python export_pullup.py ../../app/src/main/assets/models/pullup.glb`

## Hologram look
- `materials/holo.mat` — Filament material (unlit, additive): fresnel rim, definition lines and
  white-hot target muscle pulsing with `effort`; also draws the mirrored floor reflection.
  Compile with the matc of the Filament version SceneView uses (1.52.0):
  `matc -p mobile -a opengl -a vulkan -o app/src/main/assets/materials/holo.filamat holo.mat`
  It needs `requires: [color, tangents]` — unlit materials only get normals through tangents.
- Clips pack the hologram data in COLOR_0: R = muscle-definition lines (cavity), G = target muscle.
- `muscle_map.py` — renders the front/back hologram outline and one soft mask per MuscleGroup
  (then converted to white+alpha PNGs in `res/drawable-nodpi/map_*.png`).

## App contract
`presentation/coach/Coach3dLibrary.kt` maps exercise ids → clips. Keep `durationSec` and
`effortKeys` in sync with `CLIPS` in build_clips.py: the app drives the clock itself and feeds the
effort curve to the hologram material, so the target muscle glows when it
works. Exercises without a clip (or if 3D fails) use the anatomical 2D coach.
