package com.dailystrength.presentation.coach

/**
 * A realistic 3D demonstration clip (an animated, skinned MakeHuman athlete exported as .glb by
 * `tools/coach3d/build_clips.py`).
 *
 * @property asset path inside `src/main/assets`.
 * @property durationSec length of one loop; must match the exported animation.
 * @property yawDeg initial model rotation, so the camera starts on the most instructive side
 *   (180 = from behind, 90 = side view).
 * @property effortKeys (second, 0..1) keyframes of muscular effort through one loop; drives how
 *   strongly the target muscle glows, so the user sees *when* it works.
 */
data class Coach3dClip(
    val asset: String,
    val durationSec: Float,
    val yawDeg: Float,
    val effortKeys: List<Pair<Float, Float>>,
) {
    /** Effort (0..1) at [timeSec] within the loop, linearly interpolated between keys. */
    fun effortAt(timeSec: Float): Float {
        val t = ((timeSec % durationSec) + durationSec) % durationSec
        val next = effortKeys.indexOfFirst { it.first >= t }
        if (next <= 0) return effortKeys.first().second
        val (t0, e0) = effortKeys[next - 1]
        val (t1, e1) = effortKeys[next]
        val f = if (t1 > t0) (t - t0) / (t1 - t0) else 0f
        return e0 + (e1 - e0) * f
    }
}

/**
 * Exercises that already have a realistic 3D clip; everything else uses the anatomical 2D coach.
 * Timelines mirror `CLIPS` in tools/coach3d/build_clips.py (frames @30 fps).
 */
object Coach3dLibrary {

    /** One pull-up rep: hang → scapular set (0.4 s) → pull (1 s) → hold (0.4 s) → lower (1.6 s) → hang. */
    private fun pullRep(offset: Float = 0f) = listOf(
        0f to 0.25f, 0.4f to 0.5f, 1.4f to 1f, 1.8f to 1f, 3.4f to 0.6f, 3.8f to 0.25f, 4f to 0.25f,
    ).map { (t, e) -> (t + offset) to e }

    val pullUpWide = Coach3dClip("models/pullup_wide.glb", 4f, 180f, pullRep())

    /** Seen three-quarter from behind: lats and biceps (which faces back with arms overhead). */
    val chinUp = Coach3dClip("models/chinup.glb", 4f, 150f, pullRep())

    /** Band from the bar under the right foot; it stretches with the movement. */
    val bandPullUp = Coach3dClip("models/pullup_band.glb", 4f, 160f, pullRep())

    /** Starts on top (as after jumping), 4 s eccentric, then back up. */
    val negative = Coach3dClip(
        "models/negative_pullup.glb", 6f, 180f,
        listOf(0f to 0.6f, 0.6f to 0.7f, 4.6f to 1f, 5f to 0.3f, 5.8f to 0.5f, 6f to 0.6f),
    )

    /** Shrugged hang → shoulder blades down and together → back. Elbows stay locked. */
    val scapular = Coach3dClip(
        "models/scapular_pullup.glb", 2f, 180f,
        listOf(0f to 0.2f, 0.5f to 1f, 0.9f to 1f, 1.5f to 0.2f, 2f to 0.2f),
    )

    /** Passive hang: grip (forearms) works the whole time. */
    val deadHang = Coach3dClip("models/dead_hang.glb", 4f, 165f, listOf(0f to 0.75f, 4f to 0.75f))

    /** Passive → active (shoulders down) → hold → release. */
    val activeHang = Coach3dClip(
        "models/active_hang.glb", 5f, 180f,
        listOf(0f to 0.2f, 0.6f to 1f, 4.4f to 1f, 5f to 0.2f),
    )

    /** Bar runs front-to-back; head passes the bar on alternate sides. Side view shows it best. */
    val commando = Coach3dClip("models/commando_pullup.glb", 8f, 90f, pullRep() + pullRep(4f).drop(1))

    private val byExercise: Map<String, Coach3dClip> = mapOf(
        "wide_pullup" to pullUpWide,
        "chin_up" to chinUp,
        "assisted_pullup" to bandPullUp,
        "band_assisted_pullup" to bandPullUp,
        "negative_pullup" to negative,
        "scapular_pullup" to scapular,
        "dead_hang" to deadHang,
        "active_hang" to activeHang,
        "commando_pullup" to commando,
    )

    fun clipFor(exerciseId: String?): Coach3dClip? = exerciseId?.let(byExercise::get)

    val exerciseIds: Set<String> get() = byExercise.keys

    val clips: Set<Coach3dClip> get() = byExercise.values.toSet()
}
