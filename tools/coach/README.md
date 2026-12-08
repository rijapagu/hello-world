# Coach animation authoring

`coach_author.py` is the single source of truth for the animated coach's exercise demonstrations.
It mirrors the IK in `CoachModel.kt`, renders review contact sheets and **generates**
`app/src/main/java/com/dailystrength/presentation/coach/CoachMoves.kt`.

```bash
python3 -m venv .venv && .venv/bin/pip install pillow
.venv/bin/python tools/coach/coach_author.py /tmp/coach_sheets \
  app/src/main/java/com/dailystrength/presentation/coach/CoachMoves.kt
```

Poses use a side view: floor at `y = 1`, figure facing `+x`, hip position + torso angle + hand/ankle
targets; elbows and knees are solved with two-bone IK. Review the PNG sheets after any change.

`render_anat.py` previews the anatomical figure (same muscle profiles as `CoachAnimation.kt`):

```bash
.venv/bin/python tools/coach/render_anat.py /tmp/anat.png PUSH_UP,SQUAT,PULL_UP tools/coach
```
