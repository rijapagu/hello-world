package com.dailystrength.presentation.coach

/**
 * A realistic 3D demonstration clip (an animated, skinned MakeHuman athlete exported as .glb by
 * `tools/coach3d/export_pullup.py`).
 *
 * @property asset path inside `src/main/assets`.
 * @property durationSec length of one loop; must match the exported animation.
 * @property yawDeg initial model rotation, so the camera starts on the most instructive side
 *   (e.g. from behind for a pull-up, where the lats work).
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

/** Exercises that already have a realistic 3D clip; everything else uses the anatomical 2D coach. */
object Coach3dLibrary {

    /**
     * Pull-up seen from behind. Timeline (frames @30 fps in export_pullup.py): active hang →
     * scapular set (0.4 s) → pull (1.0 s) → chin over bar hold (0.4 s) → slow, controlled
     * lowering (1.6 s) → dead hang (0.6 s).
     */
    val pullUp = Coach3dClip(
        asset = "models/pullup.glb",
        durationSec = 4f,
        yawDeg = 180f,
        effortKeys = listOf(
            0f to 0.25f,
            0.4f to 0.5f,
            1.4f to 1f,
            1.8f to 1f,
            3.4f to 0.6f,
            3.8f to 0.25f,
            4f to 0.25f,
        ),
    )

    private val byExercise: Map<String, Coach3dClip> = mapOf(
        "wide_pullup" to pullUp,
    )

    fun clipFor(exerciseId: String?): Coach3dClip? = exerciseId?.let(byExercise::get)

    val exerciseIds: Set<String> get() = byExercise.keys
}
